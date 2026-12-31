package io.github.y15173334444.create_schematic_compute.client.editor;

import com.mojang.logging.LogUtils;
import com.sun.jna.Callback;
import com.sun.jna.CallbackReference;
import com.sun.jna.Function;
import com.sun.jna.Memory;
import com.sun.jna.NativeLibrary;
import com.sun.jna.Pointer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.lwjgl.glfw.GLFWNativeCocoa;
import org.lwjgl.system.Platform;
import org.slf4j.Logger;

/**
 * GZ-5 macOS 捏合通道（docs/graph-editor-gesture-zoom-plan.md、简报 §5.2）：Win32GestureZoom 的
 * macOS 同构实现——不碰 GLFW，直接在 AppKit 事件层截获 `NSEventTypeMagnify`。
 *
 * <p>路由（实测依据见简报）：GLFW 3.4 cocoa 后端只处理 scrollWheel，magnify 一律忽略；macOS 27
 * 起触屏输入在不装手势识别器的应用里也会被 AppKit 模拟成 magnify + rotate（简报 §5.2.1），
 * 所以本通道一份同时覆盖触控板与触屏捏合。实现不走 `addLocalMonitorForEventsMatchingMask:`
 * （block ABI 在 JNA 里易错），而是把 `-[NSWindow sendEvent:]` 的 IMP 换成 JNA 回调：只观察
 * 事件类型/所属窗口/惯性相位，随后原样转交原 IMP——对输入语义零改动。
 *
 * <p>语义：`NSEvent.magnification` 是**每事件增量**（加到当前 scale 上），每事件比例 =
 * 1 + magnification（{@link ScreenTransform#magnificationFactor}，含非法值/单帧野值过滤）；
 * 事件按帧攒进 {@link #pendingScale}，由 {@link #drain} 在渲染线程一次性乘进相机——与
 * Win32 的 1:1 捏合同一套下游（{@link GraphEditor#applyGestureZoom}）。锚点用本帧鼠标
 * 坐标（macOS 捏合没有「光标下不动点」的官方语义，触屏质心读取需要 struct 返回，v1 先按
 * 光标锚定；见方案文档的已知限制）。惯性段（momentumPhase != None）默认丢弃（GZ-3 精度
 * 优先）；rotate 事件忽略。
 *
 * <p>平台门：仅 macOS；其余平台整体静默停用（{@link Platform} 判断在装钩前）。钩子/回调
 * 内任何失败只吞不炸，绝不从原生回调向 JVM 抛异常；诊断计数有界（每会话首几条 + 5s 计数）。
 * 本机（Windows 开发环境）无法实机验证 macOS 路径，待真机冒烟（见方案文档 GZ-5 验收项）。
 *
 * GZ-5 macOS pinch channel: the macOS counterpart of Win32GestureZoom — no GLFW involvement,
 * `NSEventTypeMagnify` is intercepted at the AppKit event layer. GLFW 3.4's cocoa backend
 * handles scrollWheel only and drops magnify; since macOS 27 even touchscreen input is
 * emulated as magnify + rotate for apps without gesture recognizers (brief §5.2.1), one
 * channel covers both the trackpad and the touchscreen. Instead of a block-based
 * `addLocalMonitorForEventsMatchingMask:` (block ABI is error-prone through JNA), the
 * `-[NSWindow sendEvent:]` IMP is swapped for a JNA callback that observes the event type,
 * owning window and momentum phase and then forwards every event to the original IMP — input
 * semantics are untouched. `NSEvent.magnification` is a per-event increment, so each event's
 * factor is 1 + magnification (invalid/outlier values filtered); events accumulate into
 * {@link #pendingScale} and {@link #drain} multiplies them into the camera once per render
 * frame, reusing the same downstream as the Win32 1:1 pinch. The anchor is the frame's mouse
 * position (macOS has no official pinch-anchor semantics; reading the touch centroid needs a
 * struct return — v1 anchors at the cursor, see the plan doc's known limitation). Momentum
 * events are dropped by default (precision first) and rotate events are ignored. macOS only;
 * dormant elsewhere; nothing inside the callback can throw into native code; diagnostics are
 * bounded. The macOS path cannot be live-verified on this Windows dev box — a hardware smoke
 * test is the remaining acceptance item.
 */
final class MacGestureZoom {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** `NSEventTypeMagnify`（AppKit 枚举值）。rotate=18 不处理；scrollWheel=22 只读设备精度打一条
     *  确证时间戳（{@link #lastPreciseScrollNanos}），事件本身仍原样交 GLFW。
     *  `NSEventTypeMagnify` (the AppKit enum value). rotate=18 is untouched; scrollWheel=22 only
     *  yields a device-evidence timestamp ({@link #lastPreciseScrollNanos}) and still goes to GLFW. */
    private static final long NS_EVENT_TYPE_MAGNIFY = 30L;
    private static final long NS_EVENT_TYPE_SCROLL_WHEEL = 22L;
    /** `NSEventPhaseNone`：`momentumPhase` 非 0 = 惯性段（默认丢弃，GZ-3 精度优先）。
     *  `NSEventPhaseNone`: a non-zero `momentumPhase` marks the inertia tail (dropped by
     *  default, precision first). */
    private static final long NSEVENT_PHASE_NONE = 0L;

    private static boolean attempted;
    private static boolean available;
    private static boolean swizzled;
    /** 自己的 NSWindow 指针（GLFW cocoa window）；事件只认这一个窗口。
     *  Our NSWindow pointer (the GLFW cocoa window); only events of this window count. */
    private static long cocoaWindow;
    private static Function originalSendEvent;
    /** 强引用：原生回调被 GC 会炸 / strong ref: a collected native callback crashes */
    private static SendEventCallback impCallback;
    private static Function objcMsgSend;
    private static NativeLibrary objcLibrary;

    // 选择器缓存（装钩时注册一次）/ selector cache (registered at install time)
    private static Pointer selSendEvent, selType, selMagnification, selMomentumPhase, selWindow;
    /** 只供确证读取：注册失败不拖垮捏合（不计入 available）。 / Evidence read only: a failed
     *  registration never disables the pinch (not part of the availability test). */
    private static Pointer selHasPrecise;
    /** 最近一次 hasPreciseScrollingDeltas=YES 的 scrollWheel 事件（纳秒；−1 = 无）。供
     *  {@link ScrollPan} 作设备确证；/ Latest scrollWheel event with hasPreciseScrollingDeltas==YES
     *  (nanos; −1 = none), consumed by {@link ScrollPan} as device evidence. */
    private static volatile long lastPreciseScrollNanos = -1L;

    // 待消化比例（渲染线单产单销）/ pending factor (single producer/consumer on the render line)
    private static double pendingScale = 1.0;
    private static int diagEvents, diagApplied, diagLogs;
    private static long lastDiagMs;

    private MacGestureZoom() {}

    /** WndProc 等价物：`-[NSWindow sendEvent:]` 的替换实现 / the `-[NSWindow sendEvent:]`
     *  replacement. */
    interface SendEventCallback extends Callback {
        void invoke(Pointer self, Pointer cmd, Pointer event);
    }

    /** 幂等装钩：窗口句柄变了（全屏切换重建窗口等）就更新过滤指针；IMP 只换一次。
     *  Idempotent install: refresh the filter pointer when the window changes; swap the IMP
     *  only once. */
    static void ensureInstalled() {
        if (!attempted) {
            attempted = true;
            try {
                tryInit();
            } catch (Throwable t) {
                available = false;
                LOGGER.warn("[GZ-5] macOS gesture hook disabled: {}", t.toString());
                return;
            }
        }
        if (!available) return;
        try {
            long window = GLFWNativeCocoa.glfwGetCocoaWindow(Minecraft.getInstance().getWindow().getWindow());
            if (window != 0) cocoaWindow = window;
            if (!swizzled) install();
        } catch (Throwable t) {
            available = false;
            LOGGER.warn("[GZ-5] macOS gesture hook disabled: {}", t.toString());
        }
    }

    static void discardPending() {
        pendingScale = 1.0;
    }

    /** 设备确证时间戳（见字段注释）。 / The device-evidence timestamp (see the field doc). */
    static long lastPreciseScrollNanos() {
        return lastPreciseScrollNanos;
    }

    /** 每帧消化攒下的捏合比例（无手势时近乎零开销）。
     *  Consume the accumulated pinch factor once per frame (near-zero cost without a gesture). */
    static void drain(GraphEditor ed, double mx, double my) {
        double scale = pendingScale;
        if (scale != 1.0) {
            pendingScale = 1.0;
            ed.applyGestureZoom(scale, mx, my);
            diagApplied++;
        }
        long now = System.currentTimeMillis();
        if (now - lastDiagMs > 5000) {
            if (diagEvents + diagApplied > 0) {
                LOGGER.info("[GZ-5] channels(5s): magnifyEvents={} applied={}", diagEvents, diagApplied);
                diagEvents = diagApplied = 0;
            }
            lastDiagMs = now;
        }
    }

    private static void tryInit() throws Exception {
        if (Platform.get() != Platform.MACOSX) return;
        Class.forName("com.sun.jna.Native"); // 缺 JNA 整体停用 / dormant without JNA
        objcLibrary = NativeLibrary.getInstance("objc");
        objcMsgSend = objcLibrary.getFunction("objc_msgSend");
        Function objcGetClass = objcLibrary.getFunction("objc_getClass");
        Function selRegister = objcLibrary.getFunction("sel_registerName");
        selSendEvent = registerSelector(selRegister, "sendEvent:");
        selType = registerSelector(selRegister, "type");
        selMagnification = registerSelector(selRegister, "magnification");
        selMomentumPhase = registerSelector(selRegister, "momentumPhase");
        selWindow = registerSelector(selRegister, "window");
        selHasPrecise = registerSelector(selRegister, "hasPreciseScrollingDeltas");
        available = objcMsgSend != null && objcGetClass != null
            && selSendEvent != null && selType != null && selMagnification != null
            && selMomentumPhase != null && selWindow != null;
    }

    /** `-[NSWindow sendEvent:]` 换 IMP：先取原实现并建好转发包装，再换 IMP——任一步失败都还没
     *  装上钩子，事件流不受影响；换装返回值与预取不一致（别的钩子同刻在换）时以返回值为准，
     *  返回 0 则回滚并停用。
     *  Swap the `-[NSWindow sendEvent:]` IMP: capture the original and build the forwarder
     *  BEFORE swapping, so any failure leaves the hook uninstalled and event dispatch
     *  untouched. If the swap's returned IMP differs from the pre-read one (another hook
     *  raced us), trust the returned value; a null return rolls back and disables. */
    private static void install() {
        Function objcGetClass = objcLibrary.getFunction("objc_getClass");
        Function classGetInstanceMethod = objcLibrary.getFunction("class_getInstanceMethod");
        Function methodGetImplementation = objcLibrary.getFunction("method_getImplementation");
        Function methodSetImplementation = objcLibrary.getFunction("method_setImplementation");
        Memory className = cString("NSWindow");
        Pointer nsWindow = objcGetClass.invokePointer(new Object[]{className});
        if (nsWindow == null || Pointer.nativeValue(nsWindow) == 0) {
            available = false;
            LOGGER.warn("[GZ-5] NSWindow class not found");
            return;
        }
        Pointer method = classGetInstanceMethod.invokePointer(new Object[]{nsWindow, selSendEvent});
        if (method == null || Pointer.nativeValue(method) == 0) {
            available = false;
            LOGGER.warn("[GZ-5] -[NSWindow sendEvent:] not found");
            return;
        }
        Pointer previousPointer = methodGetImplementation.invokePointer(new Object[]{method});
        long previousImp = previousPointer == null ? 0 : Pointer.nativeValue(previousPointer);
        if (previousImp == 0) {
            available = false;
            LOGGER.warn("[GZ-5] -[NSWindow sendEvent:] has a null IMP");
            return;
        }
        Function previousFunction;
        try {
            previousFunction = Function.getFunction(Pointer.createConstant(previousImp));
        } catch (Throwable t) {
            available = false;
            LOGGER.warn("[GZ-5] cannot wrap the original IMP: {}", t.toString());
            return;
        }
        impCallback = (self, cmd, event) -> {
            try {
                onEvent(event);
            } catch (Throwable ignored) {
                // 单条事件异常只吞不炸 / swallow per-event failures
            }
            try {
                originalSendEvent.invokeVoid(new Object[]{self, cmd, event});
            } catch (Throwable ignored) {
                // 原实现失败也绝不从原生回调往外抛 / never throw out of a native callback
            }
        };
        long ours = Pointer.nativeValue(CallbackReference.getFunctionPointer(impCallback));
        Pointer installed = methodSetImplementation.invokePointer(
            new Object[]{method, Pointer.createConstant(ours)});
        long installedPrev = installed == null ? 0 : Pointer.nativeValue(installed);
        if (installedPrev != previousImp) {
            if (installedPrev == 0) {
                // 极端竞态：换装失败——把原实现装回去再停用 / roll back and disable
                methodSetImplementation.invokePointer(
                    new Object[]{method, Pointer.createConstant(previousImp)});
                available = false;
                LOGGER.warn("[GZ-5] swizzle returned a null IMP; rolled back");
                return;
            }
            previousFunction = Function.getFunction(Pointer.createConstant(installedPrev));
        }
        originalSendEvent = previousFunction;
        swizzled = true;
        LOGGER.info("[GZ-5] swizzled -[NSWindow sendEvent:] (prev=0x{}, installedPrev=0x{}, ours=0x{})",
            Long.toHexString(previousImp), Long.toHexString(installedPrev), Long.toHexString(ours));
    }

    /** 观察 magnify 事件与 scrollWheel 的设备精度：窗口过滤 → 类型 →（scrollWheel：打确证时间戳后
     *  返回 / magnify：惯性相位 → 编辑器在屏 → 增量过滤 → 攒比例）。
     *  Observe magnify events and the scrollWheel device precision: window filter → type →
     *  (scrollWheel: timestamp and return / magnify: momentum phase → editor open → increment
     *  filter → accumulate). */
    private static void onEvent(Pointer event) {
        if (!available || event == null || Pointer.nativeValue(event) == 0) return;
        if (cocoaWindow != 0) {
            Pointer window = objcMsgSend.invokePointer(new Object[]{event, selWindow});
            // 只排除「明确属于别的窗口」的事件；window=nil 的手势事件交由屏幕判定兜底。
            // Only reject events that clearly belong to another window; nil-window gesture
            // events fall through to the screen check.
            if (window != null && Pointer.nativeValue(window) != 0
                    && Pointer.nativeValue(window) != cocoaWindow) return;
        }
        long type = objcMsgSend.invokeLong(new Object[]{event, selType});
        if (type == NS_EVENT_TYPE_SCROLL_WHEEL) {
            // 设备确证：hasPreciseScrollingDeltas=YES 即触控板 / Magic Mouse 的高精度滚动（普通滚轮
            // 鼠标为 NO）。只打时间戳，事件原样交 GLFW；ScrollPan 据此把整数刻度形态的触控板帧也认出来。
            // Device evidence: hasPreciseScrollingDeltas==YES marks a trackpad / Magic Mouse precise
            // scroll (a plain wheel mouse says NO). Timestamp only — the event still goes to GLFW;
            // ScrollPan uses it to recognise whole-notch-shaped trackpad frames as well.
            if (selHasPrecise != null && objcMsgSend.invokeInt(new Object[]{event, selHasPrecise}) != 0) {
                lastPreciseScrollNanos = System.nanoTime();
            }
            return;
        }
        if (type != NS_EVENT_TYPE_MAGNIFY) return;
        // 惯性段默认丢弃：松手后继续缩放不跟手（GZ-3 默认关）/ momentum tail dropped:
        // zooming on after the fingers lift does not track the fingers.
        if (objcMsgSend.invokeLong(new Object[]{event, selMomentumPhase}) != NSEVENT_PHASE_NONE) return;
        // 只在自己的图编辑器界面里攒；界面关了就把没消化的比例丢掉（防下次打开跳变）。
        // Accumulate only while a graph editor screen is up; drop any pending factor when it
        // is not (prevents a jump the next time one opens).
        if (!editorScreenOpen()) {
            pendingScale = 1.0;
            return;
        }
        double magnification = objcMsgSend.invokeDouble(new Object[]{event, selMagnification});
        double factor = ScreenTransform.magnificationFactor(magnification);
        if (factor == 1.0) return;
        pendingScale *= factor;
        diagEvents++;
        if (diagLogs < 5) {
            diagLogs++;
            LOGGER.info("[GZ-5] magnify event: magnification={} pending={}", magnification, pendingScale);
        }
    }

    /** 图编辑器族界面是否在屏（含便携终端包装层）。
     *  Whether a graph-editor-family screen is up (the portable-terminal wrapper included). */
    private static boolean editorScreenOpen() {
        Screen screen = Minecraft.getInstance().screen;
        if (screen instanceof AbstractGraphScreen) return true;
        if (screen instanceof io.github.y15173334444.create_schematic_compute.client.PortableTerminalScreen.HostWrapper wrapper) {
            return wrapper.getInnerScreen() instanceof AbstractGraphScreen;
        }
        return false;
    }

    /** 注册一个 ObjC 选择器（名字必须活到调用结束）。 / Register an ObjC selector
     *  (the name buffer must outlive the call). */
    private static Pointer registerSelector(Function selRegister, String name) {
        Memory mem = cString(name);
        return selRegister.invokePointer(new Object[]{mem});
    }

    /** NUL 结尾的 UTF-8 缓冲（JNA Function 不做 String→char* 的自动翻译时更稳）。
     *  A NUL-terminated UTF-8 buffer (more predictable than relying on String→char*
     *  translation in raw JNA Function calls). */
    private static Memory cString(String value) {
        byte[] bytes = value.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        Memory mem = new Memory(bytes.length + 1L);
        mem.write(0, bytes, 0, bytes.length);
        mem.setByte(bytes.length, (byte) 0);
        return mem;
    }
}
