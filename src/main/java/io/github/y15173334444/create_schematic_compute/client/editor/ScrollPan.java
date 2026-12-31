package io.github.y15173334444.create_schematic_compute.client.editor;

import net.minecraft.client.Minecraft;

import java.util.function.DoubleSupplier;
import java.util.function.LongSupplier;

/**
 * 触控板双指平移的输入分类与像素换算（图 / 像素 / NBS 三个编辑器共用）。
 * <p>GLFW 的滚轮回调不报设备类型，能看到的只有刻度增量。{@code MouseHandler.onScroll} 把 GLFW 偏移
 * 乘上滚轮灵敏度后逐事件转投 {@code Screen.mouseScrolled(mx, my, sx, sy)}——鼠标滚轮每格恒为
 * <b>整数刻度</b>（一格 ±1、快速滚动一条消息带两三格则 ±2/±3），而触控板两指滑动给的是<b>非整数刻度</b>：
 * Windows 精密触摸板每帧 1/120、macOS 精密增量 ×0.1（含 0.5 / 0.8 / 1.2 这类快滑首帧）。据此按
 * <b>按灵敏度归一后是否整数刻度</b>分流，普通滚轮的缩放 / 滚动语义不被劫持：
 * <ol>
 * <li>任一轴为非整数刻度 → 触控板，并作为手势证据开启 / 续期粘滞窗口；</li>
 * <li>横向整刻度（{@code sx≠0}，倾斜滚轮形态）→ 平移，但不算手势证据——普通滚轮没有横向；</li>
 * <li>纵向整刻度 → 鼠标滚轮；仅当落在粘滞窗口内才沿用触控板判定（快滑 / 惯性段单帧可能恰好攒成
 *     整刻度，不得中途退化成缩放），且不续期——鼠标连滚会在窗口过后自然脱离。</li>
 * </ol>
 * 两轴按值同时消费，不锁轴：Windows 把斜滑拆成 {@code WM_MOUSEHWHEEL} / {@code WM_MOUSEWHEEL}
 * 两条分轴消息，macOS 合并成一条；两种到达形态下横向都走时间轴、纵向都走音高 / 层。
 * <p>设备确证（可选注入口）：macOS 的 {@code -[NSWindow sendEvent:]} 钩子（{@link MacGestureZoom}）在
 * {@code hasPreciseScrollingDeltas=YES} 的 scrollWheel 事件上打时间戳，窗口内的任何增量形态（含
 * 整刻度）都按触控板处理——覆盖 macOS 快滑首帧恰为整刻度与 {@code discreteMouseScroll} 符号化两种
 * 形态判据失效的场景。Windows 没有等价通道（见下）。
 * <p>确实无法区分的情况（平台识别限制，均退化为原有滚轮语义，不会误改作品）：
 * <ul>
 * <li>无设备确证时，手势<b>首帧</b>恰为整数刻度（macOS 快滑、Windows 触控板被设为 standard 精度档）→
 *     这一帧按鼠标滚轮处理（图 / 像素 = 缩放一档，NBS = 时间轴滚一格），后续非整数帧自会开启手势；</li>
 * <li>{@code discreteMouseScroll} 开启时所有增量被符号化为 ±1 × 灵敏度 = 整数刻度——纯竖向两指滑动
 *     与鼠标滚轮完全同形，无法区分（横向 / 斜滑仍可靠 {@code sx≠0} 平移）；</li>
 * <li>驱动层注入平滑分数滚轮的高分辨率鼠标会被认作触控板（平移而非缩放）。</li>
 * </ul>
 * <p>Input classification and pixel conversion for two-finger trackpad panning, shared by the
 * graph / pixel / NBS editors. GLFW's scroll callback reports no device type, only notch deltas:
 * {@code MouseHandler.onScroll} multiplies the GLFW offsets by the wheel sensitivity and forwards
 * each event to {@code Screen.mouseScrolled(mx, my, sx, sy)} — a mouse wheel yields <b>whole
 * notches</b> (±1 per detent, ±2/±3 when one message carries several), a two-finger trackpad
 * slide yields <b>fractional notches</b> (1/120 per frame on Windows precision touchpads, precise
 * deltas ×0.1 on macOS — including fast first frames like 0.5 / 0.8 / 1.2). Routing follows whether
 * the delta is a <b>whole notch once normalized by the sensitivity</b>, so the plain wheel keeps its
 * zoom / scroll semantics:
 * <ol>
 * <li>any axis on a fractional notch → trackpad, and it counts as gesture evidence (opens / extends
 *     the sticky window);</li>
 * <li>a horizontal whole notch ({@code sx≠0}, the tilted-wheel shape) → pan, but not evidence — a
 *     plain wheel has no horizontal axis;</li>
 * <li>a vertical whole notch → mouse wheel; treated as trackpad only inside the sticky window
 *     (a fast slide / momentum frame can add up to exactly one notch and must not degrade into
 *     zooming mid-gesture), without extending it — a wheel rolled repeatedly leaves the window
 *     on its own.</li>
 * </ol>
 * Both axes are consumed by value, never axis-gated: Windows splits a diagonal slide into separate
 * {@code WM_MOUSEHWHEEL} / {@code WM_MOUSEWHEEL} messages and macOS merges them into one; under
 * either arrival shape horizontal maps to the time axis and vertical to pitch / layers.
 * <p>Device evidence (an optional inlet): the macOS {@code -[NSWindow sendEvent:]} hook
 * ({@link MacGestureZoom}) timestamps scrollWheel events with
 * {@code hasPreciseScrollingDeltas == YES}; inside that window every delta shape (whole notches
 * included) is trackpad — covering the macOS fast first frame that lands on a whole notch and the
 * {@code discreteMouseScroll} sign-flattening that defeats the shape test. Windows has no
 * equivalent channel (see below).
 * <p>Genuinely indistinguishable cases (device-identification limits; all degrade to the legacy
 * wheel semantics and never touch the work):
 * <ul>
 * <li>without device evidence, a gesture <b>first frame</b> that is exactly a whole notch (a fast
 *     macOS flick, a Windows touchpad set to the standard precision tier) → that one frame is
 *     treated as a wheel notch (graph / pixel zoom one step, NBS scrolls one notch of time); later
 *     fractional frames open the gesture as usual;</li>
 * <li>with {@code discreteMouseScroll} on, every delta is signed to ±1 × sensitivity = a whole
 *     notch — a purely vertical two-finger slide is identical to a wheel (horizontal / diagonal
 *     slides still pan via {@code sx≠0});</li>
 * <li>a high-resolution mouse whose driver injects smooth fractional wheels is taken for a trackpad
 *     (it pans instead of zooming).</li>
 * </ul>
 */
public final class ScrollPan {

    /** 一个滚轮刻度折算的屏幕像素：与 NBS 既有滚轮手感一致（24px×2）。
     *  Screen pixels per wheel notch: the same feel as the NBS wheel (24px × 2). */
    public static final float PX_PER_NOTCH = 48f;

    /** 整数刻度判定的浮点容差（归一化 δ/notch 与最近整数的距离）：吸收 GLFW float 刻度 × 灵敏度
     *  ÷ 灵敏度的往返误差；触控板最小粒度 1/120 距整数 ≥ 1/120，不会误入。
     *  Float tolerance of the whole-notch test (distance from δ/notch to the nearest integer):
     *  absorbs the GLFW float notch × sensitivity ÷ sensitivity round trip; the finest trackpad
     *  quantum 1/120 sits ≥ 1/120 away from any integer, so it never slips in. */
    static final double NOTCH_EPSILON = 1e-6;

    /** 证据窗口：手势粘滞与设备确证共用 150ms——触控板事件间隔 ≤ 17ms 的近十倍，而从触控板换到
     *  鼠标滚轮远超此值。 / Evidence window: 150 ms shared by the sticky gesture and the device
     *  evidence — nearly 10× the ≤17 ms trackpad event gap, far shorter than switching devices. */
    static final long WINDOW_NANOS = 150_000_000L;

    private final DoubleSupplier notch;
    private final LongSupplier nanos;
    /** 设备确证时间戳（纳秒；负数 = 无）。 / device-evidence timestamp in nanos (negative = none). */
    private final LongSupplier deviceEvidenceNanos;
    /** 粘滞截止时刻（纳秒）；{@code Long.MIN_VALUE} = 无进行中的手势。
     *  Sticky deadline in nanos; {@code Long.MIN_VALUE} = no gesture in progress. */
    private long stickyUntil = Long.MIN_VALUE;

    /** @param notch 当前环境下一个鼠标刻度的 |δ|（= 滚轮灵敏度）/ |δ| of one mouse notch
     *                (= the wheel sensitivity)
     *  @param nanos 单调纳秒时钟（注入以便无头测试）/ monotonic nanos (injected for tests) */
    public ScrollPan(DoubleSupplier notch, LongSupplier nanos) {
        this(notch, nanos, () -> -1L);
    }

    /** @param deviceEvidenceNanos 最近一次设备确证的时间戳（纳秒，负数 = 无；见类注释）/
     *                timestamp of the latest device evidence (nanos, negative = none; see class doc) */
    public ScrollPan(DoubleSupplier notch, LongSupplier nanos, LongSupplier deviceEvidenceNanos) {
        this.notch = notch;
        this.nanos = nanos;
        this.deviceEvidenceNanos = deviceEvidenceNanos;
    }

    /** 生产实例：刻度 = 当前滚轮灵敏度，时钟 = {@link System#nanoTime}，设备确证 = macOS 钩子的
     *  precise scrollWheel 时间戳。顺带幂等装上该钩子——像素 / NBS 编辑器不经图编辑器渲染也拿得到确证。
     *  Production instance: notch = the wheel sensitivity, clock = {@link System#nanoTime},
     *  device evidence = the macOS hook's precise-scrollWheel timestamp. Also installs that hook
     *  idempotently, so the pixel / NBS editors get evidence without a graph-editor render. */
    public static ScrollPan forMinecraft() {
        MacGestureZoom.ensureInstalled();
        return new ScrollPan(() -> Minecraft.getInstance().options.mouseWheelSensitivity().get(),
            System::nanoTime, MacGestureZoom::lastPreciseScrollNanos);
    }

    /** 退化增量：全零或非有限。滚轮入口应直接吞掉——零增量不得被任何「sy&gt;0 ? +1 : −1」式的
     *  符号化分支当成负向一步，非有限值不得进入视口 / 缩放算术。
     *  Degenerate delta: all-zero or non-finite. Scroll entries should swallow it outright — a
     *  zero delta must not be taken as a downward step by any {@code sy>0 ? +1 : -1} sign
     *  branch, and a non-finite value must never reach viewport / zoom arithmetic. */
    public static boolean degenerate(double sx, double sy) {
        return !(Double.isFinite(sx) && Double.isFinite(sy)) || (sx == 0.0 && sy == 0.0);
    }

    /** 这条滚动增量是否属于触控板双指平移（并维护手势粘滞）。退化增量恒为否且不动状态。
     *  Whether this scroll delta belongs to a two-finger pan (maintains the sticky window).
     *  Degenerate deltas are never trackpad and leave the state untouched. */
    public boolean isTrackpad(double sx, double sy) {
        if (degenerate(sx, sy)) return false;
        long now = nanos.getAsLong();
        double n = notch.getAsDouble();
        if (!wholeNotch(sx, n) || !wholeNotch(sy, n) || evidenced(now)) {
            stickyUntil = now + WINDOW_NANOS;
            return true;
        }
        if (sx != 0.0) return true;        // 横向整刻度：平移，不续期 / horizontal whole notch: pan, no extension
        return now < stickyUntil;          // 纵向整刻度：仅粘滞期内沿用 / vertical whole notch: sticky only
    }

    /** 归一化后是否整数刻度（鼠标一格 ±1、多格 ±2…）。刻度不可用（≤0 / 非有限）时保守视为整数——
     *  宁可漏判触控板，不可把鼠标当触控板。
     *  Whole notch once normalized (±1 per mouse detent, ±2 for several)? An unusable notch
     *  (≤0 / non-finite) counts as whole — miss a trackpad rather than mistake a mouse for one. */
    static boolean wholeNotch(double delta, double notch) {
        if (!(notch > 0.0) || !Double.isFinite(notch)) return true;
        double r = delta / notch;
        return Math.abs(r - Math.rint(r)) <= NOTCH_EPSILON;
    }

    /** 设备确证窗口内？时间戳为负或在「未来」都无效。 / Inside the device-evidence window?
     *  A negative or "future" timestamp never counts. */
    private boolean evidenced(long now) {
        long t = deviceEvidenceNanos.getAsLong();
        return t >= 0 && now >= t && now - t < WINDOW_NANOS;
    }

    /** 符号化行步（面板 / 列表 / 翻层 / 微调共用）：向上滚 = −1、向下 = +1、<b>零或 NaN = 0</b>——
     *  纯横向触控板事件（sy=0）不得被当成「向下」一步。
     *  Signed row step (panels / lists / layer flips / nudges): scroll up = −1, down = +1,
     *  <b>zero or NaN = 0</b> — a purely horizontal trackpad event must never read as "down one". */
    public static int rowStep(double sy) {
        if (sy == 0.0 || Double.isNaN(sy)) return 0;
        return sy > 0 ? -1 : 1;
    }

    /** 滚动增量 → 屏幕像素（带符号，小数保留）。
     *  Scroll delta → signed screen pixels, fractions preserved. */
    public static float px(double delta) {
        return (float) (delta * PX_PER_NOTCH);
    }
}
