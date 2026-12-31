package io.github.y15173334444.create_schematic_compute.client.editor;

import com.mojang.logging.LogUtils;
import com.sun.jna.CallbackReference;
import com.sun.jna.Library;
import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.Structure;
import com.sun.jna.win32.StdCallLibrary;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFWNativeWin32;
import org.lwjgl.system.Platform;
import org.slf4j.Logger;

/**
 * GZ-2 触屏/触摸板捏合通道（Win32 手势钩子，docs/graph-editor-gesture-zoom-plan.md +
 * docs/high-precision-gesture-zoom-brief.md）：实测 Windows 把捏合**降级成滚轮刻度**投给
 * 不处理手势的窗口——官方 Legacy Support 机制是「未处理的 WM_GESTURE 冒泡到 DefWindowProc
 * 后映射成 WM_MOUSEWHEEL+MK_CONTROL」，也有驱动层直接注入滚轮的路径。故双通道：
 * <ol>
 * <li><b>主通道</b>：SetGestureConfig 申领 GID_ZOOM，读手势帧**手指间距比** 1:1 直驱；</li>
 * <li><b>稳健回退</b>：在 WndProc 拦截**带 MK_CONTROL 且物理 Ctrl 未按**的滚轮消息
 *     （= 捏合合成，消息级 Ctrl 而 GLFW 层看不到）按细刻度映射——覆盖不走 WM_GESTURE 的
 *     驱动合成路径。</li>
 * </ol>
 * 两通道 300ms 去重（手势通道优先）；GID_PAN 不申领，两指平移继续走滚轮合成给 GZ-1。
 * 捏合滚轮与真滚轮在 GLFW 层不可区分（MK_CONTROL 被丢弃），但本钩子在 GLFW 之前看得到。
 * GZ-2 touch/trackpad pinch channel (Win32 gesture hook): Windows degrades pinch to
 * wheel notches for windows that do not handle gestures — the official Legacy Support
 * mechanism maps unhandled WM_GESTURE to WM_MOUSEWHEEL+MK_CONTROL at DefWindowProc, and
 * some driver stacks inject wheel input directly. Hence two channels: (1) primary —
 * claim GID_ZOOM and drive zoom 1:1 from the finger-distance ratio; (2) robust fallback
 * — intercept wheel messages carrying MK_CONTROL while physical Ctrl is up (synthesized
 * pinch; message-level Ctrl is invisible at the GLFW layer) and map them on a fine notch.
 * The channels dedupe over 300ms (gesture wins). GID_PAN stays unclaimed so two-finger
 * pan keeps feeding GZ-1 as wheel scroll.
 *
 * <p>实测语义（本机 Win11 build 26300，与经典文档不同）：WM_GESTURE 的 wParam=手势 ID
 * （GID_*）、lParam=HGESTUREINFO；GESTUREINFO 56B 但**距离字段在偏移 40**（@32 恒 0）；
 * ptsLocation=质心屏幕坐标。锚点=pts−窗口原点（GetWindowRect 算术；**窗口查询必须用真
 * HWND**——`Window.getWindow()` 是 GLFW 指针不是 HWND，拿它查窗必 false）。LWJGL 3.3.3
 * 的 User32 绑定没有手势三件套，raw Win32 走 JNA（MC 自带同版 5.14.0）。仅 Windows；
 * 非 Windows / 缺 JNA 静默停用；钩子内任何失败都不碰渲染线。诊断轨迹有界（每会话首几条
 * + 5s 通道计数），发布前可裁。
 * Measured semantics on this Win11 build (deviating from classic docs): WM_GESTURE's
 * wParam is the gesture id (GID_*), lParam is the HGESTUREINFO; GESTUREINFO is 56B but
 * the finger distance lives at offset 40 (@32 reads zero); ptsLocation is the centroid
 * in screen coords. The anchor is pts minus the window origin (GetWindowRect arithmetic;
 * window queries need the real HWND — `Window.getWindow()` is the GLFW pointer, not an
 * HWND, and querying with it always fails). LWJGL 3.3.3 lacks the gesture trio, raw
 * Win32 goes through JNA (MC ships the same 5.14.0). Windows only, dormant elsewhere;
 * hook failures never touch the render thread. Diagnostics are bounded (first few per
 * session + 5s channel counts) and release-trimmable.</p>
 *
 * <p>合成 Ctrl 残留自愈：Windows 把捏合模拟成「真 Ctrl 按下 + 滚轮 + 真 Ctrl 抬起」，焦点
 * 切换或本钩子接管手势流时抬起消息可能丢失，系统级 Ctrl 会一直按住（其他应用也当 Ctrl 在
 * 按），直到用户手动补按一次 Ctrl。钩子只观察 Ctrl 键消息（不消费），按「注入 cookie 或
 * 紧贴缩放手势流前缘」认定合成按下；keyup 未配对时于焦点丢失 / 手势空闲超时补发一次
 * keyup（等价用户手动补按），并清 GLFW 侧可能滞留的按键状态。
 * Synthetic-Ctrl residue self-heal: Windows emulates a pinch as a real Ctrl keydown + wheel
 * + keyup; a focus switch or this hook taking over the gesture stream can lose the keyup, so
 * the system-wide Ctrl stays latched (other apps treat it as held) until the user taps Ctrl.
 * The hook only observes Ctrl key messages (never consumes them) and classifies a keydown as
 * synthetic when it carries an injection cookie or hugs the zoom stream's leading edge; an
 * unpaired keyup is then complemented on focus loss / gesture idle timeout (the programmatic
 * equivalent of the manual tap), which also clears any key state latched on the GLFW side.</p>
 */
final class Win32GestureZoom {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static final int WM_GESTURE = 0x0119;
    private static final int WM_MOUSEWHEEL = 0x020A;
    private static final int WM_KEYDOWN = 0x0100;
    private static final int WM_KEYUP = 0x0101;
    private static final int WM_SYSKEYDOWN = 0x0104;
    private static final int WM_SYSKEYUP = 0x0105;
    private static final int WM_KILLFOCUS = 0x0008;
    private static final int GID_BEGIN = 1;
    private static final int GID_END = 2;
    private static final int GID_ZOOM = 3;
    private static final int GID_PRESSANDTAP = 7;
    private static final int GC_ZOOM = 0x0001;
    private static final int GWLP_WNDPROC = -4;
    private static final int MK_CONTROL = 0x0008;
    private static final int VK_CONTROL = 0x11;
    private static final int KEYEVENTF_KEYUP = 0x0002;

    /** 注入消息的 extra-info cookie（GetMessageExtraInfo 低 8 位为标志）：SendInput / mouse_event /
     *  keybd_event 一族为 0xFF515700，触摸/指针注入为 0xFFC3D44F——合成 Ctrl 键消息靠它认。
     *  Extra-info cookies of injected messages (the low byte is a flag): the SendInput /
     *  mouse_event / keybd_event family uses 0xFF515700 and touch/pointer injection 0xFFC3D44F
     *  — this is how synthesized Ctrl key messages are recognized. */
    private static final long INJECTED_COOKIE = 0xFF515700L;
    private static final long TOUCH_COOKIE = 0xFFC3D400L;
    /** 本类自愈注入的 keyup 标记（"CLZG"），回读时只当普通释放处理。
     *  Marker on our own heal keyup ("CLZG"); read back as a plain release. */
    private static final long HEAL_COOKIE = 0x475A4C43L;
    /** 合成 Ctrl 的判定窗：系统在捏合流前缘按下 Ctrl（可略早于首个手势/滚轮帧），
     *  手势流后缘再宽一点；空闲超过 GESTURE_STREAM_GAP_MS 视为新流。
     *  Synthetic-Ctrl windows: the system presses Ctrl at the pinch stream's leading edge
     *  (slightly before the first gesture/wheel frame), with a wider trailing edge; a gap
     *  over GESTURE_STREAM_GAP_MS starts a new stream. */
    private static final long SYNTH_CTRL_LEAD_MS = 150;
    private static final long SYNTH_CTRL_TAIL_MS = 500;
    private static final long SYNTH_CTRL_IDLE_MS = 1500;
    private static final long GESTURE_STREAM_GAP_MS = 800;

    /** 捏合合成滚轮的每刻度增益（实测调参；比 GZ-1 的 1.12 细，因为合成流是高频整刻度）。
     *  Per-notch gain for synthesized pinch wheel (tuned live; finer than GZ-1's 1.12
     *  because the synthesized stream is high-rate whole notches). */
    private static final double PINCH_NOTCH = 1.05;

    private static boolean attempted;
    private static boolean available;
    private static boolean gestureClaimed; // SetGestureConfig 成功才消化手势流 / consume gesture streams only when claimed
    private static long hookedHwnd;
    private static long oldWndProc;
    /** 强引用：原生回调被 GC 会炸 / strong ref: a collected native callback crashes */
    private static WndProc hookProc;

    private static long lastDist = -1;
    /** GESTUREINFO 尺寸：x64 标准 56，未解析时**每条消息只试一个候选**旋转探测（GetGestureInfo
     *  疑似一手一读——同一 handle 连读会废，第一读后其余全失败）；读通即缓存。候选覆盖 8 字节
     *  步进（新系统可能扩展了结构体）。/ GESTUREINFO size: 56 is the x64 standard. While
     *  unresolved, probe ONE candidate per message and rotate (GetGestureInfo looks
     *  single-read-per-handle — back-to-back reads on one handle die after the first);
     *  cache whichever works. Candidates step by 8 bytes (newer builds may extend the
     *  struct). */
    private static int giSize = -1;
    private static boolean giGaveUp;
    private static int giProbeIdx;
    /** 句柄源：0=wParam（经典语义），1=lParam（新系统疑似换位——实测 wParam=0x3=GID_ZOOM）。
     *  Handle source: 0=wParam (classic), 1=lParam (new builds may have swapped roles —
     *  measured wParam=0x3=GID_ZOOM). */
    private static int giHandleSource = -1;
    private static final int[] GI_SIZE_PROBES = {56, 80, 64, 88, 48, 72, 96, 104, 40, 112, 120, 128, 32};
    private static int diagMsgDumps;

    // 待消化的捏合缩放（渲染线单产单销）。锚点=质心换算（GetWindowRect 手算客户区；两种
    // 坐标系候选按窗口范围择一），换算失败回退 drain 帧鼠标坐标（指针模拟=最后单点触摸）。
    // Pending pinch zoom, render-thread single producer/consumer. The anchor is the
    // centroid conversion (GetWindowRect arithmetic; two coordinate-space candidates
    // chosen by window bounds), falling back to the drain frame's mouse coords (pointer
    // emulation = the last single touch) when the conversion fails.
    private static double pendingScale = 1.0;
    private static double pendingX, pendingY;
    private static boolean pendingAnchorValid;
    private static int diagCentroidDumps;

    // 通道去重与诊断 / channel dedupe + diagnostics
    private static long lastGestureZoomMs;
    private static long lastGestureMsgMs;
    private static long lastWheelZoomMs;
    private static int diagGestureMsgs, diagGiFails, diagWheelPinches, diagCfgFails, diagGiFailErr;
    private static long diagRaw0, diagRaw8;
    private static int diagGiOk, diagStructDumps, diagZoomTraces;
    private static long lastDiagMs;

    // 合成 Ctrl 残留自愈（Windows 把捏合模拟成「真 Ctrl 按下 + 滚轮 + 真 Ctrl 抬起」，
    // 焦点切换/应用接管手势流时键抬起可能丢失，系统级 Ctrl 就一直按住，需真按一次 Ctrl
    // 才复原）。状态：Ctrl 键消息未配对、是否注入 cookie、是否已判为合成；活动时间戳
    // 用于回判（键按下紧邻手势流前缘 = 合成）与超时自愈。
    // Synthetic-Ctrl residue self-heal (Windows emulates pinch as a real Ctrl keydown + wheel
    // + keyup; a focus switch or our taking over the gesture stream can drop the keyup, and
    // the system-wide Ctrl stays latched until a real Ctrl press). State: unpaired Ctrl key
    // message, whether it carried an injection cookie, whether it has been classified as
    // synthetic; activity timestamps drive both the classification (a keydown hugging the
    // gesture stream's leading edge is synthetic) and the idle-timeout heal.
    private static long ctrlDownMsgMs;
    private static boolean ctrlDownPending;
    private static boolean ctrlDownInjected;
    private static boolean synthCtrlPending;
    private static long lastActivityMs;
    private static long streamStartMs;
    private static int diagCtrlMsgs, diagCtrlHeals;

    private Win32GestureZoom() {}

    /** user32 的最小 FFI 面（仅本类用；x64）。 / The minimal user32 FFI face (this class
     *  only; x64). */
    interface U32 extends Library {
        U32 INSTANCE = Native.load("user32", U32.class);

        long SetWindowLongPtrW(Pointer hWnd, int nIndex, long dwNewLong);
        long CallWindowProcW(long lpPrevWndFunc, Pointer hWnd, int Msg, long wParam, long lParam);
        boolean GetWindowRect(Pointer hWnd, RECT lpRect);
        boolean SetGestureConfig(Pointer hwnd, int dwReserved, int cIDs, GESTURECONFIG pGestureConfig, int cbSize);
        boolean GetGestureInfo(Pointer hGestureInfo, Pointer pGestureInfo);
        boolean CloseGestureInfoHandle(Pointer hGestureInfo);
        short GetAsyncKeyState(int vKey);
        long GetMessageExtraInfo();
        void keybd_event(byte bVk, byte bScan, int dwFlags, long dwExtraInfo);
    }

    @Structure.FieldOrder({"left", "top", "right", "bottom"})
    public static class RECT extends Structure {
        public int left, top, right, bottom;
    }

    /** kernel32：GetLastError（GetGestureInfo 失败原因诊断）。 / kernel32: GetLastError
     *  (diagnosing GetGestureInfo failures). */
    interface K32 extends Library {
        K32 INSTANCE = Native.load("kernel32", K32.class);
        int GetLastError();
    }

    /** x64 GESTUREINFO（Win32 自然对齐：ptsLocation 后 4 字节垫到 8，共 56B）。 / x64
     *  GESTUREINFO (Win32 natural alignment, 56 bytes). */
    @Structure.FieldOrder({"dwID", "dwWant", "dwBlock"})
    public static class GESTURECONFIG extends Structure {
        public int dwID, dwWant, dwBlock;
    }

    /** WndProc 回调（x64 调用约定统一；StdCallCallback 兼顾 32 位 ABI）。 / WndProc callback
     *  (uniform x64 calling convention; StdCallCallback keeps the 32-bit ABI honest). */
    interface WndProc extends StdCallLibrary.StdCallCallback {
        long invoke(Pointer hWnd, int msg, long wParam, long lParam);
    }

    /** 幂等装钩：窗口句柄变了（全屏切换重建窗口）就重挂。 / Idempotent install: re-hooks
     *  when the window handle changes (fullscreen toggles recreate the GLFW window). */
    static void ensureInstalled() {
        try {
            if (!attempted) {
                if (Platform.get() != Platform.WINDOWS) { attempted = true; return; }
                Class.forName("com.sun.jna.Native"); // 缺 JNA 整体停用 / dormant without JNA
                attempted = true;
                available = true;
            }
            if (!available) return;
            long hwnd = GLFWNativeWin32.glfwGetWin32Window(Minecraft.getInstance().getWindow().getWindow());
            if (hwnd == 0 || hwnd == hookedHwnd) return;
            installOn(Pointer.createConstant(hwnd));
            hookedHwnd = hwnd;
        } catch (Throwable t) {
            available = false; // 钩子失败绝不炸渲染线 / never break the render thread
            LOGGER.warn("[GZ-2] gesture hook disabled: {}", t.toString());
        }
    }

    private static void installOn(Pointer hwnd) {
        GESTURECONFIG cfg = new GESTURECONFIG();
        cfg.dwID = GID_ZOOM;
        cfg.dwWant = GC_ZOOM;
        cfg.dwBlock = 0;
        gestureClaimed = U32.INSTANCE.SetGestureConfig(hwnd, 0, 1, cfg, cfg.size());
        if (!gestureClaimed) diagCfgFails++;
        if (hookProc == null) {
            hookProc = (h, msg, wParam, lParam) -> {
                try {
                    // 合成 Ctrl 的记账与自愈：键消息只观察不消费（GLFW 仍需收到），焦点丢失走
                    // 一次残留清理；其余消息顺带做空闲超时自愈（无残留时近零开销）。
                    // Synthetic-Ctrl bookkeeping/heal: key messages are observed, never consumed
                    // (GLFW still needs them); focus loss runs the residue sweep; any other message
                    // opportunistically runs the idle-timeout heal (near-zero cost without residue).
                    if (msg == WM_KEYDOWN || msg == WM_SYSKEYDOWN) {
                        if (((int) wParam & 0xFFFF) == VK_CONTROL) onCtrlKeyMessage(true);
                    } else if (msg == WM_KEYUP || msg == WM_SYSKEYUP) {
                        if (((int) wParam & 0xFFFF) == VK_CONTROL) onCtrlKeyMessage(false);
                    } else if (msg == WM_KILLFOCUS) {
                        healSyntheticCtrlOnFocusLoss();
                    }
                    healSyntheticCtrlByTimeout();
                    if (msg == WM_GESTURE) {
                        // 读得出=消化（手势通道）；读不出=放行到滚轮合成保底；未申领=放行
                        // （防吞两指平移）。/ Consumed when a gesture was read; falls through
                        // on read failure (wheel-synthesis floor) or when unclaimed.
                        boolean handled = onGesture(wParam, lParam);
                        return (gestureClaimed && handled) ? 0L
                            : U32.INSTANCE.CallWindowProcW(oldWndProc, h, msg, wParam, lParam);
                    }
                    if (msg == WM_MOUSEWHEEL && onSynthWheel(wParam, lParam)) return 0L;
                } catch (Throwable ignored) {
                    // 单条消息异常只吞不炸 / swallow per-message failures
                }
                return U32.INSTANCE.CallWindowProcW(oldWndProc, h, msg, wParam, lParam);
            };
        }
        oldWndProc = U32.INSTANCE.SetWindowLongPtrW(hwnd, GWLP_WNDPROC, Pointer.nativeValue(CallbackReference.getFunctionPointer(hookProc)));
        LOGGER.info("[GZ-2] gesture hook installed: hwnd=0x{}, SetGestureConfig={}, prevWndProc={}",
            Long.toHexString(Pointer.nativeValue(hwnd)), gestureClaimed, oldWndProc != 0);
    }

    /** 主通道：GID_ZOOM 手指间距比 1:1 直驱。读法用 raw 缓冲（偏移：dwID@8、pts@24/26、
     *  ullArguments@32）——绕开 JNA 结构体对齐变量；以 dwID 合法性验收；读不出**放行**到
     *  DefWindowProc 的滚轮合成（体验保底：最差回「滚轮级」，绝不「完全不缩放」）。
     *  Primary channel: GID_ZOOM finger-distance ratio, direct 1:1. Raw-buffer reads
     *  (dwID@8, pts@24/26, ullArguments@32) sidestep JNA struct-alignment variables; dwID
     *  plausibility decides; on read failure the message falls through to DefWindowProc's
     *  wheel synthesis (graceful: worst case is wheel-level zoom, never a dead pinch). */
    private static boolean onGesture(long wParam, long lParam) {
        diagGestureMsgs++;
        lastGestureMsgMs = System.currentTimeMillis();
        // 前三条消息原始参数转储（语义审计：实测 wParam=0x3=GID_ZOOM，疑似 wParam=手势 ID、
        // lParam=句柄/数据）。/ Raw dump of the first messages (semantics audit: measured
        // wParam=0x3=GID_ZOOM — wParam looks like the gesture id, lParam the handle/data).
        if (diagMsgDumps < 10) {
            diagMsgDumps++;
            LOGGER.info("[GZ-2] raw gesture msg #{}: wParam=0x{} lParam=0x{}", diagMsgDumps,
                Long.toHexString(wParam), Long.toHexString(lParam));
        }
        Memory mem = new Memory(128);
        int id = -1;
        if (giSize > 0) {
            id = tryReadGesture(mem, giHandleSource == 1 ? lParam : wParam, giSize);
        } else if (!giGaveUp) {
            // 每条消息只试一个 (句柄源, 尺寸) 组合（一手一读嫌疑）；轮换 2×13 档，60Hz 下
            // 约半秒扫完。/ One (handle source, size) pair per message (single-read-per-handle
            // suspicion); 2×13 combos sweep in about half a second at 60Hz.
            int slot = giProbeIdx++ % (2 * GI_SIZE_PROBES.length);
            int source = slot / GI_SIZE_PROBES.length;
            int size = GI_SIZE_PROBES[slot % GI_SIZE_PROBES.length];
            id = tryReadGesture(mem, source == 1 ? lParam : wParam, size);
            if (id >= 0) {
                giSize = size;
                giHandleSource = source;
                LOGGER.info("[GZ-2] GESTUREINFO resolved: size={} handleSource={} (x64 standard is 56/wParam)",
                    size, source == 1 ? "lParam" : "wParam");
            } else if (giProbeIdx >= 2 * GI_SIZE_PROBES.length) {
                giGaveUp = true;
                diagGiFailErr = K32.INSTANCE.GetLastError();
                diagRaw0 = mem.getLong(0);
                diagRaw8 = mem.getLong(8);
                LOGGER.warn("[GZ-2] GESTUREINFO unresolved after full rotation (wParam=0x{}, lParam=0x{}, lastErr={}, raw0=0x{}, raw8=0x{}) - association channel is the floor",
                    Long.toHexString(wParam), Long.toHexString(lParam), diagGiFailErr,
                    Long.toHexString(diagRaw0), Long.toHexString(diagRaw8));
            }
        }
        if (id < 0) {
            diagGiFails++;
            diagGiFailErr = K32.INSTANCE.GetLastError();
            diagRaw0 = mem.getLong(0);
            diagRaw8 = mem.getLong(8);
            U32.INSTANCE.CloseGestureInfoHandle(Pointer.createConstant(giHandleSource == 1 ? lParam : wParam));
            return false; // 放行 → 滚轮合成保底 / fall through to wheel synthesis as the floor
        }
        diagGiOk++;
        if (diagStructDumps < 3) {
            // 成功读的整块转储：找距离字段的真实偏移（32 偏移读出常量=偏移错）。
            // Full-struct dump of successful reads: find where the distance really lives
            // (a constant at offset 32 means the offset is wrong).
            diagStructDumps++;
            LOGGER.info("[GZ-2] GESTUREINFO dump #{} (id={}): 0x{} 0x{} 0x{} 0x{} 0x{} 0x{} 0x{}",
                diagStructDumps, id,
                Long.toHexString(mem.getLong(0)), Long.toHexString(mem.getLong(8)),
                Long.toHexString(mem.getLong(16)), Long.toHexString(mem.getLong(24)),
                Long.toHexString(mem.getLong(32)), Long.toHexString(mem.getLong(40)),
                Long.toHexString(mem.getLong(48)));
        }
        try {
            if (id == GID_ZOOM) {
                // 只有缩放帧算手势活动（按压/轻触等 GID_* 不算）：Ctrl 回判靠的就是捏合流。
                // Only zoom frames count as gesture activity (press/light-touch GID_* do not):
                // the Ctrl classification rides the pinch stream.
                noteGestureActivity();
                // 距离字段=偏移 40（实测转储：@40=973→959→947 逐帧递减=捏合中的两指间距；
                // @32 恒 0）。32 留兜底（经典布局在此系统之外）。/ The distance lives at
                // offset 40 (measured dumps: 973→959→947 shrinking per frame = the finger
                // distance mid-pinch; offset 32 reads zero). 32 stays as the fallback for
                // classic layouts elsewhere.
                long dist = mem.getLong(40);
                if (dist == 0) dist = mem.getLong(32);
                boolean moved = lastDist > 0 && dist > 0 && dist != lastDist;
                if (diagZoomTraces++ < 5) {
                    // 无条件轨迹：内层块疑似从未执行，这行定真凶（moved/scale/pts 全量）。
                    // Unconditional trace: the inner block looks like it never ran - this
                    // line names the culprit (moved/scale/pts in full).
                    LOGGER.info("[GZ-2] zoom frame: dist={} lastDist={} moved={} scale={} pts=({}, {})",
                        dist, lastDist, moved,
                        lastDist > 0 ? (double) dist / lastDist : -1.0,
                        mem.getShort(24), mem.getShort(26));
                }
                if (moved) {
                    double scale = (double) dist / lastDist;
                    // 钳掉单帧野值（丢帧/误触），正常捏合比例贴近 1 / clamp single-frame outliers
                    if (scale > 0.2 && scale < 5.0) {
                        pendingScale *= scale;
                        rememberCentroid(mem.getShort(24), mem.getShort(26));
                        lastGestureZoomMs = System.currentTimeMillis();
                    }
                }
                lastDist = dist;
                // 产出缩放才消化；无变化/读不出=放行回滚轮保底（绝不死捏合）。
                // Consume only when zoom was produced; no motion/read falls through to the
                // wheel floor (never a dead pinch).
                return moved;
            } else if (id == GID_BEGIN || id == GID_END) {
                lastDist = -1;
                return false; // 无数据可产，放行无碍 / nothing to produce; harmless to fall through
            }
            return true;
        } finally {
            U32.INSTANCE.CloseGestureInfoHandle(Pointer.createConstant(giHandleSource == 1 ? lParam : wParam));
        }
    }

    /** 按给定句柄与 cbSize 试读一次手势；dwID 合法才认（cbSize 不匹配时 API 直接 FALSE 且
     *  不写缓冲）。 / One read attempt at the given handle and cbSize; accepted only when
     *  dwID is plausible (on a cbSize mismatch the API returns FALSE without writing). */
    private static int tryReadGesture(Memory mem, long handle, int size) {
        mem.clear(128);
        mem.setInt(0, size);
        U32.INSTANCE.GetGestureInfo(Pointer.createConstant(handle), mem);
        int id = mem.getInt(8);
        return (id >= GID_BEGIN && id <= GID_PRESSANDTAP) ? id : -1;
    }

    /** 回退通道：捏合合成滚轮的认定 = **消息级 MK_CONTROL**（官方 Legacy 形态）**或**
     *  手势流后 400ms 内的滚轮（实测合成滚轮不带 MK_CONTROL——按关联性认定；两指平移不产生
     *  WM_GESTURE（GID_PAN 未申领），真滚动/真滚轮不会被误吞）。按细刻度映射、整条消化。
     *  Fallback channel: pinch-synthesized wheel = message-level MK_CONTROL (the official
     *  Legacy shape) OR a wheel within 400ms of gesture traffic (measured: synthesized
     *  wheels carry no MK_CONTROL — associate instead; two-finger pan produces no
     *  WM_GESTURE since GID_PAN is unclaimed, so real scroll never gets eaten). Mapped on
     *  a fine notch and consumed. */
    private static boolean onSynthWheel(long wParam, long lParam) {
        int keys = (int) (wParam & 0xFFFF);
        boolean ctrlFlagged = (keys & MK_CONTROL) != 0;
        boolean recentGesture = System.currentTimeMillis() - lastGestureMsgMs < 400;
        if (!ctrlFlagged && !recentGesture) return false; // 真滚轮 / real wheel passes through
        if ((U32.INSTANCE.GetAsyncKeyState(VK_CONTROL) & 0x8000) != 0) return false; // 物理 Ctrl=用户在按 / physical Ctrl held
        // 过了物理 Ctrl 守卫的滚轮＝捏合合成流（含去重让位段），记为手势活动供 Ctrl 回判。
        // A wheel past the physical-Ctrl guard is a pinch-synthesized stream (dedupe deferral
        // included); record it as gesture activity for the Ctrl classification.
        noteGestureActivity();
        // 手势通道活着时让位（双通道去重，GID_ZOOM 1:1 更准）/ defer to the live gesture channel
        if (System.currentTimeMillis() - lastGestureZoomMs < 300) return true;
        short delta = (short) ((wParam >>> 16) & 0xFFFF); // HIWORD=带符号滚轮增量 / signed wheel delta
        if (delta == 0) return true;
        pendingScale *= ScreenTransform.wheelNotchFactor(delta, PINCH_NOTCH);
        lastWheelZoomMs = System.currentTimeMillis();
        diagWheelPinches++;
        return true;
    }

    /** 记录一次手势活动（手势帧或已认定是合成的滚轮）：流首帧开新流；Ctrl 按下若紧贴流前缘
     *  （系统在捏合前缘按下 Ctrl，允许略早于首帧）或消息本身带注入 cookie，回判为合成按下。
     *  Records one gesture-activity tick (a gesture frame or a wheel already classified as
     *  synthesized): the first frame of a stream starts a new stream; a pending Ctrl keydown
     *  hugging the stream's leading edge (the system presses Ctrl at the pinch's leading edge,
     *  possibly slightly before the first frame) or carrying an injection cookie is classified
     *  as synthetic. */
    private static void noteGestureActivity() {
        long now = System.currentTimeMillis();
        if (now - lastActivityMs > GESTURE_STREAM_GAP_MS) streamStartMs = now;
        lastActivityMs = now;
        if (!ctrlDownPending) return;
        boolean huggingEdge = ctrlDownMsgMs >= streamStartMs - SYNTH_CTRL_LEAD_MS
            && ctrlDownMsgMs <= streamStartMs + SYNTH_CTRL_TAIL_MS;
        if (ctrlDownInjected || huggingEdge) synthCtrlPending = true;
    }

    /** Ctrl 键消息记账（只观察，不消费）。正常配对的 keyup 到达即清账；没配对的留待焦点丢失 /
     *  空闲超时自愈。
     *  Ctrl key-message bookkeeping (observe only, never consume). A normally paired keyup
     *  settles the account; an unpaired one waits for the focus-loss / idle-timeout heal. */
    private static void onCtrlKeyMessage(boolean down) {
        long now = System.currentTimeMillis();
        diagCtrlMsgs++;
        if (down) {
            // 新一轮按下接管旧账：无论它是用户补按（抬起会正常配对）还是新捏合的合成按下
            // （随后的手势活动会重新判定），都不在这一次按下头上补发抬起——否则会把刚按下的
            // Ctrl 立刻放掉。
            // A fresh keydown takes over the books: whether the user is manually resetting the
            // residue (their release will pair normally) or a new pinch synthesizes one (the
            // following activity re-classifies it), never inject a keyup on top of this press —
            // that would release the Ctrl the user just pressed.
            synthCtrlPending = false;
            ctrlDownPending = true;
            ctrlDownMsgMs = now;
            ctrlDownInjected = injectedMessage();
            if (diagCtrlMsgs <= 5) {
                LOGGER.info("[GZ-2] ctrl keydown (injected={}, pending stream activity={}ms ago)",
                    ctrlDownInjected, now - lastActivityMs);
            }
        } else {
            if (ctrlDownPending && diagCtrlMsgs <= 5) {
                LOGGER.info("[GZ-2] ctrl keyup (synthetic pending={})", synthCtrlPending);
            }
            ctrlDownPending = false;
            ctrlDownInjected = false;
            synthCtrlPending = false; // 正常配对，无残留 / paired normally, no residue
        }
    }

    /** 当前消息是否由 SendInput/mouse_event/keybd_event 或触摸注入产生（合成 Ctrl 的认定）。
     *  Whether the current message came from SendInput/mouse_event/keybd_event or touch
     *  injection (the synthetic-Ctrl signature). */
    private static boolean injectedMessage() {
        long masked = U32.INSTANCE.GetMessageExtraInfo() & 0xFFFFFF00L;
        return masked == INJECTED_COOKIE || masked == TOUCH_COOKIE;
    }

    /** 焦点丢失时的残留清扫：①已判合成而 keyup 未到 → 自愈；②系统根本没投键消息、但手势流
     *  刚结束时 Ctrl 仍报按下（驱动/手势栈直接置位的残留）→ 自愈。物理长按有本窗口的
     *  keydown 记账（ctrlDownPending），不会被误清。
     *  Residue sweep on focus loss: (1) classified synthetic with no keyup → heal; (2) no key
     *  message at all but Ctrl still reads down right after a gesture stream (driver/gesture
     *  stack set the state directly) → heal. A physical hold has its keydown on the books
     *  (ctrlDownPending), so it is never swept by mistake. */
    private static void healSyntheticCtrlOnFocusLoss() {
        if (synthCtrlPending) {
            healSyntheticCtrl("focus lost");
            return;
        }
        long now = System.currentTimeMillis();
        boolean osDown = (U32.INSTANCE.GetAsyncKeyState(VK_CONTROL) & 0x8000) != 0;
        if (!ctrlDownPending && osDown && now - lastActivityMs < SYNTH_CTRL_IDLE_MS) {
            U32.INSTANCE.keybd_event((byte) VK_CONTROL, (byte) 0, KEYEVENTF_KEYUP, HEAL_COOKIE);
            diagCtrlHeals++;
            LOGGER.info("[GZ-2] healed OS-only synthetic Ctrl residue (focus lost)");
        }
    }

    /** 空闲超时自愈：已判合成、手势流停止超过 SYNTH_CTRL_IDLE_MS 而 keyup 仍未配对 → 释放。
     *  Idle-timeout heal: classified synthetic, gesture traffic stopped for
     *  SYNTH_CTRL_IDLE_MS and no keyup has paired → release. */
    private static void healSyntheticCtrlByTimeout() {
        if (!synthCtrlPending) return;
        if (System.currentTimeMillis() - lastActivityMs < SYNTH_CTRL_IDLE_MS) return;
        healSyntheticCtrl("idle timeout");
    }

    /** 释放未配对的合成 Ctrl（等价用户手动补按一次 Ctrl）。即使 OS 侧状态已回抬也照发：
     *  它同时清掉 GLFW 侧可能滞留的按键状态。
     *  Releases an unpaired synthetic Ctrl (the programmatic equivalent of the user's manual
     *  Ctrl tap). Sent even when the OS state already reads up: it also clears any key state
     *  latched on the GLFW side. */
    private static void healSyntheticCtrl(String why) {
        if (!synthCtrlPending) return;
        synthCtrlPending = false;
        ctrlDownPending = false;
        ctrlDownInjected = false;
        boolean osDown = (U32.INSTANCE.GetAsyncKeyState(VK_CONTROL) & 0x8000) != 0;
        U32.INSTANCE.keybd_event((byte) VK_CONTROL, (byte) 0, KEYEVENTF_KEYUP, HEAL_COOKIE);
        diagCtrlHeals++;
        LOGGER.info("[GZ-2] healed orphaned synthetic Ctrl ({}): osDown={}", why, osDown);
    }

    /** 质心换算（自闭环）：客户区 = pts − 窗口原点（GetWindowRect 手算，不再依赖会静默失败的
     *  ScreenToClient）；桌面系与「已是客户区系」两种候选按窗口范围择一；全程留据，失败回退
     *  鼠标锚点。 / Centroid conversion (self-contained): client = pts − window origin
     *  (GetWindowRect arithmetic, no silently-failing ScreenToClient); desktop-space and
     *  already-client candidates chosen by window bounds; fully logged, mouse-anchor
     *  fallback on failure. */
    private static void rememberCentroid(short ptsX, short ptsY) {
        if (diagCentroidDumps < 3) {
            diagCentroidDumps++;
            LOGGER.info("[GZ-2] centroid ENTER pts=({}, {}) (pre-conversion trace)", ptsX, ptsY);
        }
        try {
            var win = Minecraft.getInstance().getWindow();
            RECT r = new RECT();
            // 用装钩时拿到的真 HWND——win.getWindow() 是 GLFW 指针不是 HWND（拿它查窗口
            // 矩形必 false，v9 之前 ScreenToClient 静默失败同根）。
            // Use the real HWND from install — win.getWindow() is the GLFW pointer, not an
            // HWND (querying the window rect with it always fails; the same root cause as
            // the silently-failing ScreenToClient before v9).
            if (!U32.INSTANCE.GetWindowRect(Pointer.createConstant(hookedHwnd), r)) {
                pendingAnchorValid = false;
                LOGGER.info("[GZ-2] centroid: GetWindowRect returned false");
                return;
            }
            double cx = ptsX - r.left, cy = ptsY - r.top;
            int w = win.getScreenWidth(), h = win.getScreenHeight();
            if (cx < -w || cx > 2 * w || cy < -h || cy > 2 * h) {
                cx = ptsX; // 原始值更像客户区/屏幕系 / raw values look client-space already
                cy = ptsY;
            }
            pendingX = cx * win.getGuiScaledWidth() / w;
            pendingY = cy * win.getGuiScaledHeight() / h;
            pendingAnchorValid = true;
            if (diagCentroidDumps < 3) {
                diagCentroidDumps++;
                LOGGER.info("[GZ-2] centroid: pts=({},{}) rect=({},{})->({},{}) -> gui=({}, {})",
                    ptsX, ptsY, r.left, r.top, r.right, r.bottom, pendingX, pendingY);
            }
        } catch (Throwable t) {
            pendingAnchorValid = false;
            LOGGER.warn("[GZ-2] centroid conversion failed: {}", t.toString());
        }
    }

    static void discardPending() {
        pendingScale = 1.0;
        pendingAnchorValid = false;
        lastDist = -1;
    }

    /** 每帧消化攒下的捏合比例（无捏合时近乎零开销）。锚点优先质心换算，失败回退本帧鼠标坐标。
     *  Consume the accumulated pinch ratio once per frame (near-zero cost with no gesture).
     *  The anchor prefers the converted centroid, falling back to the frame's mouse coords. */
    static void drain(GraphEditor ed, double mx, double my) {
        healSyntheticCtrlByTimeout();
        double s = pendingScale;
        if (s != 1.0) {
            pendingScale = 1.0;
            ed.applyGestureZoom(s, pendingAnchorValid ? pendingX : mx, pendingAnchorValid ? pendingY : my);
        }
        long now = System.currentTimeMillis();
        if (now - lastDiagMs > 5000) {
            if (diagGestureMsgs + diagGiFails + diagGiOk + diagWheelPinches + diagCfgFails
                    + diagCtrlHeals > 0) {
                LOGGER.info("[GZ-2] channels(5s): msgs={} ok={} fails(lastErr={} raw0=0x{} raw8=0x{}) wheelPinches={} cfgFails={} ctrlHeals={}",
                    diagGestureMsgs, diagGiOk, diagGiFailErr,
                    Long.toHexString(diagRaw0), Long.toHexString(diagRaw8),
                    diagWheelPinches, diagCfgFails, diagCtrlHeals);
                diagGestureMsgs = diagGiOk = diagGiFails = diagWheelPinches = diagCfgFails = diagCtrlHeals = 0;
            }
            lastDiagMs = now;
        }
    }
}
