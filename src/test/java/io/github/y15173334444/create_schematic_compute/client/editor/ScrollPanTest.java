package io.github.y15173334444.create_schematic_compute.client.editor;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.function.LongSupplier;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link ScrollPan} 分类器契约：按灵敏度归一后的「整数刻度」区分鼠标滚轮与触控板——快滑首帧
 * （0.5 / −0.8 / 1.2 刻度）不得误判成滚轮而缩放一档，整格 / 多格鼠标行为保留，粘滞只认高精度
 * 证据，(0,0) 与非有限值在连续手势内不污染状态，设备确证可把整刻度形态的触控板帧认出来。
 * <p>{@link ScrollPan} classifier contracts: a mouse wheel and a trackpad are told apart by
 * whether the delta is a <b>whole notch once normalized by the sensitivity</b> — fast first
 * frames (0.5 / −0.8 / 1.2 notches) must never read as a wheel notch (which would zoom one
 * step), whole / multiple wheel notches keep their behaviour, stickiness only follows
 * high-precision evidence, (0,0) and non-finite values inside a running gesture never pollute
 * the state, and device evidence recognises whole-notch-shaped trackpad frames.</p>
 */
class ScrollPanTest {

    /** 可拨动的纳秒时钟。 / A settable nanosecond clock. */
    private static final class Clock implements LongSupplier {
        long now = 1_000_000_000L;
        @Override public long getAsLong() { return now; }
        void advanceMs(long ms) { now += ms * 1_000_000L; }
    }

    /** 设备确证时间戳（−1 = 无）。 / Device-evidence timestamp (−1 = none). */
    private static final class Evidence implements LongSupplier {
        long t = -1L;
        @Override public long getAsLong() { return t; }
    }

    /** Windows 精密触摸板一帧：WM_MOUSEWHEEL delta=1 → GLFW 1/120 刻度。
     *  One Windows precision-touchpad frame: WM_MOUSEWHEEL delta=1 → GLFW 1/120 notch. */
    private static final double FRAME = 1.0 / 120.0;
    private static final long MS = 1_000_000L;

    private static ScrollPan pan(double notch, Clock clock) {
        return new ScrollPan(() -> notch, clock);
    }

    private static ScrollPan pan(double notch, Clock clock, Evidence ev) {
        return new ScrollPan(() -> notch, clock, ev);
    }

    // ══════════════ 首帧即非整数刻度 / first frame on a fractional notch ══════════════

    @Test
    @DisplayName("新手势第一条 (0, 0.5×灵敏度) 是触控板，不当滚轮缩放 / a fresh gesture opening at (0, 0.5 notch) is trackpad")
    void firstFrameHalfNotchIsTrackpad() {
        assertTrue(pan(1.0, new Clock()).isTrackpad(0, 0.5), "半格 = 触控板 / half a notch = trackpad");
    }

    @Test
    @DisplayName("新手势第一条 (0, −0.8×灵敏度) 是触控板 / a fresh gesture opening at (0, −0.8 notch) is trackpad")
    void firstFrameMinusZeroPointEightIsTrackpad() {
        assertTrue(pan(1.0, new Clock()).isTrackpad(0, -0.8));
    }

    @Test
    @DisplayName("新手势第一条 (0, 1.2×灵敏度) 是触控板，不当多格滚轮 / a fresh gesture opening at (0, 1.2 notch) is trackpad, not a multi-notch wheel")
    void firstFrameOnePointTwoIsTrackpad() {
        assertTrue(pan(1.0, new Clock()).isTrackpad(0, 1.2));
    }

    @Test
    @DisplayName("首帧判定与灵敏度无关：0.5 / −0.8 / 1.2 倍刻度在任意灵敏度下都是触控板 / first-frame verdicts hold at any sensitivity")
    void firstFramesSurviveAnySensitivity() {
        for (double n : new double[]{0.7, 1.0, 2.5, 0.01}) {
            ScrollPan p = pan(n, new Clock());
            assertTrue(p.isTrackpad(0, 0.5 * n), "notch " + n + ": 0.5");
            assertTrue(p.isTrackpad(0, -0.8 * n), "notch " + n + ": -0.8");
            assertTrue(p.isTrackpad(0, 1.2 * n), "notch " + n + ": 1.2");
        }
    }

    @Test
    @DisplayName("先 Y 后 X 的快滑全程都是触控板：没有一帧落到滚轮 / a fast Y-then-X slide stays trackpad on every frame")
    void yThenXFastSlideNeverMisreads() {
        ScrollPan p = pan(1.0, new Clock());
        assertTrue(p.isTrackpad(0, 1.2), "首帧纵向 1.2 / first frame, vertical 1.2");
        assertTrue(p.isTrackpad(0.8, 0), "次帧横向 0.8 / next frame, horizontal 0.8");
        assertTrue(p.isTrackpad(0, -0.9), "反向纵向 / reversed vertical");
        assertTrue(p.isTrackpad(-0.7, 0), "反向横向 / reversed horizontal");
        assertTrue(p.isTrackpad(0.6, -0.6), "合并斜向 / merged diagonal");
    }

    // ══════════════ 整格 / 多格鼠标保留 / whole & multiple mouse notches kept ══════════════

    @Test
    @DisplayName("无手势时整格 ±1、多格 ±2 / ±3 都是鼠标滚轮 / whole ±1 and multi ±2/±3 notches are the wheel when no gesture runs")
    void wholeNotchesStayWheel() {
        ScrollPan p = pan(1.0, new Clock());
        for (double d : new double[]{1.0, -1.0, 2.0, -2.0, 3.0, -3.0}) {
            assertFalse(p.isTrackpad(0, d), "整刻度 " + d + " 应为鼠标 / whole notch " + d + " should be the wheel");
        }
    }

    @Test
    @DisplayName("分数灵敏度下鼠标整格 / 多格仍按整数刻度识别为滚轮 / whole & multiple notches are the wheel at a fractional sensitivity")
    void wholeNotchesStayWheelAtAnySensitivity() {
        for (double n : new double[]{0.7, 2.5}) {
            ScrollPan p = pan(n, new Clock());
            assertFalse(p.isTrackpad(0, n), "notch " + n + ": one detent");
            assertFalse(p.isTrackpad(0, -n), "notch " + n + ": one detent, down");
            assertFalse(p.isTrackpad(0, 2 * n), "notch " + n + ": two detents");
            assertFalse(p.isTrackpad(0, -3 * n), "notch " + n + ": three detents, down");
        }
    }

    @Test
    @DisplayName("整数刻度判定带浮点容差：× 灵敏度 ÷ 灵敏度的往返误差不误判 / the whole-notch test tolerates the sensitivity round trip")
    void wholeNotchToleranceAbsorbsRoundTrip() {
        double n = 0.7;
        assertTrue(ScrollPan.wholeNotch(1.4, n), "两格 2×0.7 / two detents");
        assertTrue(ScrollPan.wholeNotch(n * (1 + 1e-9), n), "一格带 1e-9 误差 / one detent with a 1e-9 error");
        assertFalse(ScrollPan.wholeNotch(n * 1.5, n), "半格偏移 / half a notch off");
        assertFalse(ScrollPan.wholeNotch(119.0 / 120.0 * n, n), "触控板 119/120 不算整格 / 119/120 is not whole");
        assertFalse(ScrollPan.wholeNotch(FRAME * n, n), "触控板 1/120 不算整格 / 1/120 is not whole");
        assertTrue(ScrollPan.wholeNotch(0.3, 0), "刻度不可用 → 保守视为整数 / unusable notch counts as whole");
        assertTrue(ScrollPan.wholeNotch(0.3, Double.NaN));
        assertTrue(ScrollPan.wholeNotch(0.0, n), "零增量是整数刻度 / zero is a whole notch");
    }

    // ══════════════ 高精度流 / precision stream ══════════════

    @Test
    @DisplayName("Windows 精密触摸板逐帧 1/120 全是触控板 / a 1/120-per-frame precision stream is trackpad throughout")
    void precisionStreamIsTrackpad() {
        ScrollPan p = pan(1.0, new Clock());
        for (int i = 0; i < 24; i++) {
            assertTrue(p.isTrackpad(0, FRAME), "frame " + i);
            assertTrue(p.isTrackpad(0, -FRAME), "frame " + i + " (down)");
        }
    }

    // ══════════════ 分轴 / 合并 / 反向 / split axes, merged, reversed ══════════════

    @Test
    @DisplayName("Windows 分轴：横向帧与纵向帧交替到达，两轴都平移、不锁轴 / Windows split axes: alternating x-only and y-only frames both pan")
    void splitAxesBothPanned() {
        ScrollPan p = pan(1.0, new Clock());
        for (int i = 0; i < 10; i++) {
            assertTrue(p.isTrackpad(0.3, 0), "x frame " + i);
            assertTrue(p.isTrackpad(0, 0.3), "y frame " + i);
        }
    }

    @Test
    @DisplayName("macOS 合并事件：一条同时带两轴的非整数刻度 / a merged macOS event carrying both fractional axes")
    void mergedDiagonalIsTrackpad() {
        assertTrue(pan(1.0, new Clock()).isTrackpad(0.3, -0.4));
    }

    @Test
    @DisplayName("反向：负向横 / 纵 / 斜都是触控板 / reversed deltas are trackpad")
    void negativeDeltasAreTrackpad() {
        ScrollPan p = pan(1.0, new Clock());
        assertTrue(p.isTrackpad(-0.3, 0));
        assertTrue(p.isTrackpad(0, -0.3));
        assertTrue(p.isTrackpad(-0.3, -0.3));
    }

    // ══════════════ 粘滞窗口 / sticky window ══════════════

    @Test
    @DisplayName("手势中段恰为整刻度的帧沿用触控板，不中途退化成缩放 / a whole-notch frame mid-gesture stays trackpad")
    void wholeNotchInsideStickyWindowIsTrackpad() {
        Clock c = new Clock();
        ScrollPan p = pan(1.0, c);
        assertTrue(p.isTrackpad(0, FRAME));
        c.advanceMs(100);
        assertTrue(p.isTrackpad(0, 1.0), "100ms 后的整刻度仍在手势内 / whole notch 100ms later is still in the gesture");
    }

    @Test
    @DisplayName("粘滞窗口过后整刻度回到鼠标滚轮 / whole notches return to the wheel once the window has passed")
    void stickyWindowExpires() {
        Clock c = new Clock();
        ScrollPan p = pan(1.0, c);
        assertTrue(p.isTrackpad(0, FRAME));
        c.advanceMs(151);
        assertFalse(p.isTrackpad(0, 1.0));
    }

    @Test
    @DisplayName("整刻度帧不续期：鼠标连滚会在窗口后自然脱离 / whole-notch frames never extend the window — a rolled wheel leaves it on its own")
    void stickyWindowIsNotExtendedByWholeNotches() {
        Clock c = new Clock();
        ScrollPan p = pan(1.0, c);
        assertTrue(p.isTrackpad(0, FRAME));
        c.advanceMs(100);
        assertTrue(p.isTrackpad(0, 1.0));
        c.advanceMs(60);                      // 距最后一条高精度帧 160ms / 160ms after the last fine frame
        assertFalse(p.isTrackpad(0, 1.0));
    }

    @Test
    @DisplayName("横向整刻度（倾斜滚轮）平移但不算手势证据 / a horizontal whole notch (tilted wheel) pans but is no evidence")
    void horizontalWholeNotchPansButIsNotEvidence() {
        Clock c = new Clock();
        ScrollPan p = pan(1.0, c);
        assertTrue(p.isTrackpad(1.0, 0), "横向整刻度仍平移 / horizontal whole notch still pans");
        c.advanceMs(10);
        assertFalse(p.isTrackpad(0, 1.0), "紧随其后的竖向整格是滚轮 / the vertical notch right after is the wheel");
    }

    // ══════════════ 退化输入 / degenerate input ══════════════

    @Test
    @DisplayName("(0,0) 不是触控板；degenerate 识别全零与非有限 / (0,0) is not trackpad; degenerate catches zero and non-finite")
    void zeroZeroNeverTrackpad() {
        ScrollPan p = pan(1.0, new Clock());
        assertFalse(p.isTrackpad(0, 0));
        assertTrue(ScrollPan.degenerate(0, 0));
        assertTrue(ScrollPan.degenerate(Double.NaN, 1));
        assertTrue(ScrollPan.degenerate(1, Double.POSITIVE_INFINITY));
        assertTrue(ScrollPan.degenerate(Double.NEGATIVE_INFINITY, Double.NaN));
        assertFalse(ScrollPan.degenerate(0.3, 0));
        assertFalse(ScrollPan.degenerate(0, -FRAME));
    }

    @Test
    @DisplayName("手势内的 (0,0) 不续期 / (0,0) inside a gesture does not extend it")
    void zeroZeroInsideGestureDoesNotExtend() {
        Clock c = new Clock();
        ScrollPan p = pan(1.0, c);
        assertTrue(p.isTrackpad(0, FRAME));
        c.advanceMs(100);
        assertFalse(p.isTrackpad(0, 0));
        c.advanceMs(60);                      // 距首帧 160ms：若 (0,0) 续过期这里会是 true / 160ms after the first frame
        assertFalse(p.isTrackpad(0, 1.0));
    }

    @Test
    @DisplayName("手势内的 (0,0) 也不打断手势 / (0,0) inside a gesture does not break it either")
    void zeroZeroInsideGestureDoesNotBreak() {
        Clock c = new Clock();
        ScrollPan p = pan(1.0, c);
        assertTrue(p.isTrackpad(0, FRAME));
        c.advanceMs(100);
        assertFalse(p.isTrackpad(0, 0));
        c.advanceMs(40);
        assertTrue(p.isTrackpad(0, 1.0), "原窗口仍有效 / the original window still holds");
    }

    @Test
    @DisplayName("非有限值恒为否，且在连续手势内既不续期也不打断 / non-finite values are never trackpad and leave a running gesture intact")
    void nonFiniteNeverTrackpadAndLeavesGestureIntact() {
        Clock c = new Clock();
        ScrollPan p = pan(1.0, c);
        assertFalse(p.isTrackpad(Double.NaN, 0));
        assertFalse(p.isTrackpad(0, Double.NaN));
        assertFalse(p.isTrackpad(Double.POSITIVE_INFINITY, 0));
        assertFalse(p.isTrackpad(0, Double.NEGATIVE_INFINITY));
        assertFalse(p.isTrackpad(Double.NaN, Double.NaN));
        assertTrue(p.isTrackpad(0, FRAME));
        c.advanceMs(100);
        assertFalse(p.isTrackpad(Double.NaN, 0));
        assertFalse(p.isTrackpad(0, Double.POSITIVE_INFINITY));
        c.advanceMs(20);
        assertTrue(p.isTrackpad(0, 1.0), "120ms：窗口未被非有限值污染 / 120ms: the window is intact");
        c.advanceMs(40);
        assertFalse(p.isTrackpad(0, 1.0), "160ms：窗口也未被延长 / 160ms: the window was not extended either");
    }

    @Test
    @DisplayName("全新实例没有进行中的手势 / a fresh instance carries no gesture")
    void freshInstanceHasNoGesture() {
        assertFalse(pan(1.0, new Clock()).isTrackpad(0, 1.0));
    }

    // ══════════════ 设备确证 / device evidence ══════════════

    @Test
    @DisplayName("macOS 设备确证让整刻度形态的触控板帧也被认出 / device evidence recognises a whole-notch-shaped trackpad frame")
    void deviceEvidenceMakesWholeNotchTrackpad() {
        Clock c = new Clock();
        Evidence ev = new Evidence();
        ev.t = c.now;
        ScrollPan p = pan(1.0, c, ev);
        assertTrue(p.isTrackpad(0, 1.0), "discreteMouseScroll 符号化后的触控板帧 / a trackpad frame signed to ±1 by discreteMouseScroll");
    }

    @Test
    @DisplayName("设备确证过期后整刻度回到滚轮 / whole notches return to the wheel once the evidence has expired")
    void deviceEvidenceExpires() {
        Clock c = new Clock();
        Evidence ev = new Evidence();
        ev.t = c.now;
        ScrollPan p = pan(1.0, c, ev);
        c.advanceMs(151);
        assertFalse(p.isTrackpad(0, 1.0));
    }

    @Test
    @DisplayName("负数或「未来」的确证时间戳无效 / a negative or future evidence timestamp never counts")
    void negativeOrFutureEvidenceIsIgnored() {
        Clock c = new Clock();
        assertFalse(pan(1.0, c).isTrackpad(0, 1.0), "无确证 / no evidence");
        Evidence future = new Evidence();
        future.t = c.now + 1_000_000_000L;
        assertFalse(pan(1.0, c, future).isTrackpad(0, 1.0), "未来时间戳 / a future timestamp");
    }

    @Test
    @DisplayName("确证窗口内每帧都续期，确证过期后由最后一帧开的粘滞窗口自然过期 / every frame inside the evidence window extends it; once evidence lapses the last frame's sticky window expires on its own")
    void deviceEvidenceTracksItsOwnWindow() {
        Clock c = new Clock();
        Evidence ev = new Evidence();
        ev.t = c.now;
        ScrollPan p = pan(1.0, c, ev);
        assertTrue(p.isTrackpad(0, 1.0));
        c.advanceMs(100);
        assertTrue(p.isTrackpad(0, 1.0), "100ms：确证仍有效 / 100ms: evidence still valid");
        c.advanceMs(60);
        assertTrue(p.isTrackpad(0, 1.0), "160ms：确证已过期，但上一帧续开的粘滞窗口还在 / 160ms: evidence lapsed, the previous frame's sticky window still holds");
        c.advanceMs(100);
        assertFalse(p.isTrackpad(0, 1.0), "260ms：都过期了 / 260ms: both lapsed");
    }

    // ══════════════ 实例隔离 / instance isolation ══════════════

    @Test
    @DisplayName("各编辑器的实例互不串手势 / instances never share a gesture")
    void instancesDoNotShareGesture() {
        Clock c = new Clock();
        ScrollPan graph = pan(1.0, c), pixel = pan(1.0, c);
        assertTrue(graph.isTrackpad(0, FRAME));
        assertFalse(pixel.isTrackpad(0, 1.0), "像素编辑器的实例没有手势 / the pixel editor's instance has none");
    }

    // ══════════════ rowStep / px ══════════════

    @Test
    @DisplayName("rowStep：零与 NaN 为 0 步，正负各一步 / rowStep: zero and NaN are 0 steps, signs map to ∓1")
    void rowStepIsZeroOnZeroAndNaN() {
        assertEquals(0, ScrollPan.rowStep(0));
        assertEquals(0, ScrollPan.rowStep(-0.0));
        assertEquals(0, ScrollPan.rowStep(Double.NaN));
        assertEquals(-1, ScrollPan.rowStep(0.3));
        assertEquals(1, ScrollPan.rowStep(-0.3));
        assertEquals(-1, ScrollPan.rowStep(1.0));
    }

    @Test
    @DisplayName("px：带符号、保留小数 / px: signed, fractions preserved")
    void pxKeepsFractions() {
        assertEquals(48f, ScrollPan.px(1.0), 0f);
        assertEquals(24f, ScrollPan.px(0.5), 0f);
        assertEquals(-0.4f, ScrollPan.px(-FRAME), 1e-5f);
        assertEquals(0f, ScrollPan.px(0), 0f);
    }
}
