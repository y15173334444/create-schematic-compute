package io.github.y15173334444.create_schematic_compute.client.editor;

import java.util.Objects;

/**
 * 运镜路径的纯函数数学：给定一段章节与归一化进度 {@code progress ∈ [0,1]}，返回缩放与
 * 归一化平移偏移。零状态、零 MC 依赖、不读时钟——UI 每帧用它驱动相机（缩放连续推拉 +
 * 相机沿节点海持续平移），无头单测可逐点断言。
 *
 * <p><b>为什么用三角波而不是正弦</b>：本功能面向观看 / 录屏，画面<b>不能有静止段</b>。正弦
 * 曲线在波峰 / 波谷附近速度趋近 0（长时间几乎不动），三角波则是恒定速度（只在折返点瞬时
 * 反向），整段运镜的位移率是常数——这正是「游戏内置 benchmark 运镜」想要的手感。</p>
 *
 * <p><b>缩放</b>：{@link #zoomAt} 用 smoothstep {@code 3p² − 2p³} 在起点 / 终点之间插值：
 * 端点精确命中、两端导数为 0（推拉起止不生硬）、中点恰为区间中点。{@code progress} 夹到
 * [0,1]。</p>
 *
 * <p><b>平移</b>：{@link #panAt} 返回 {@code {fx, fy}}（均 ∈ [-1,1] 的归一化偏移，UI 再乘
 * 屏幕尺寸 / 缩放换算成世界坐标）。横向每章 2 个完整往返（周期 0.5），纵向同频但相位错开
 * 0.37、幅度 0.72，形成斜向漂移；每章再按 {@code index × 0.23} 加相位偏移，使 4 段运镜彼此
 * 不同。{@code progress} 夹到 [0,1]，且 p=0 与 p=1 的取值连续（周期数正好是整数）。</p>
 *
 * <h2>Pure camera-path maths: given a chapter and a normalised progress, return the zoom and the
 * normalised pan offset. Stateless, MC-free and clock-free — the UI drives the camera per frame
 * (continuous zoom push/pull plus a camera that keeps panning over the node sea) and the headless
 * tests can assert every sample point.</h2>
 *
 * <p><b>Why a triangle wave instead of a sine</b>: this feature is for watching/recording; there
 * must be <b>no still segment</b>. A sine has near-zero velocity around its peaks (long stretches
 * that barely move), while a triangle wave has constant speed (it only reverses at the fold
 * points) — exactly the in-game-benchmark camera feel.</p>
 *
 * <p><b>Zoom</b>: {@link #zoomAt} interpolates start → end with the smoothstep
 * {@code 3p² − 2p³}: the endpoints are hit exactly, the derivative is 0 at both ends (soft
 * push-in/pull-out) and the midpoint is exactly the range midpoint. {@code progress} is clamped
 * to [0,1].</p>
 *
 * <p><b>Pan</b>: {@link #panAt} returns {@code {fx, fy}} (normalised offsets in [-1,1]; the UI
 * multiplies them by screen size / zoom to get world units). The horizontal axis makes 2 full
 * round trips per chapter (period 0.5); the vertical axis shares the frequency but is phase-shifted
 * by 0.37 and scaled to 0.72 for a diagonal drift; each chapter adds {@code index × 0.23} of phase
 * offset so the four shots differ. {@code progress} is clamped to [0,1] and p=0 / p=1 are
 * continuous (the cycle count is an exact integer).</p>
 */
final class PerfCameraPath {

    /** 横向每章完整往返次数（2 个往返 = 2 个三角波周期）。 / Horizontal round trips per
     *  chapter (2 round trips = 2 triangle periods). */
    private static final float HORIZONTAL_CYCLES = 2f;

    /** 纵向与横向的相位差（错开 0.37 个周期 → 斜向漂移而不是纯水平扫）。 / Vertical phase
     *  offset (0.37 of a cycle → diagonal drift instead of a pure horizontal sweep). */
    private static final float VERTICAL_PHASE = 0.37f;

    /** 纵向幅度（相对单位包络；横向满幅为 1）。 / Vertical amplitude (unit envelope; the
     *  horizontal axis uses the full ±1). */
    private static final float VERTICAL_AMPLITUDE = 0.72f;

    /** 每章递增的相位偏移（让 4 段运镜的相位互不相同）。 / Per-chapter phase step (makes the
     *  four shots start at different phases). */
    private static final float CHAPTER_PHASE_STEP = 0.23f;

    /** 纯函数工具类：不实例化。 / Pure-function utility: not instantiable. */
    private PerfCameraPath() {
    }

    /**
     * 本章在归一化进度 {@code progress} 处的缩放：起点→终点的 smoothstep 插值
     * {@code zoomStart + (zoomEnd − zoomStart) × (3p² − 2p³)}。端点精确（直接返回起点 / 终点），
     * 中点 = 区间中点，{@code progress} 夹到 [0,1]。
     *
     * <p>The zoom at normalised {@code progress}: the start→end smoothstep interpolation
     * {@code zoomStart + (zoomEnd − zoomStart) × (3p² − 2p³)}. Endpoints are exact (returned
     * directly), the midpoint is the range midpoint, {@code progress} is clamped to [0,1].</p>
     *
     * @param chapter  章节（含缩放区间） / the chapter (with its zoom range)
     * @param progress 归一化进度（夹到 [0,1]） / normalised progress (clamped to [0,1])
     * @return 缩放 / the zoom
     */
    static float zoomAt(PerfBenchmark.Chapter chapter, float progress) {
        Objects.requireNonNull(chapter, "chapter");
        if (progress <= 0f) return chapter.zoomStart();
        if (progress >= 1f) return chapter.zoomEnd();
        float p = progress;
        // smoothstep：3p² − 2p³（端点导数 0、中点 0.5）/ smoothstep: 3p² − 2p³.
        float s = p * p * (3f - 2f * p);
        return chapter.zoomStart() + (chapter.zoomEnd() - chapter.zoomStart()) * s;
    }

    /**
     * 本章在归一化进度 {@code progress} 处的运镜偏移 {@code {fx, fy}}：两个分量都是恒定速度的
     * 三角波（不是正弦——避免长时间零速度），横向每章 2 个完整往返，纵向同频、相位错开 0.37、
     * 幅度 0.72；每章按 {@code index × 0.23} 加相位偏移。{@code progress} 夹到 [0,1]，
     * p=0 与 p=1 连续。
     *
     * <p>The pan offset {@code {fx, fy}} at normalised {@code progress}: both components are
     * constant-speed triangle waves (not sines — no long zero-velocity stretches), the horizontal
     * axis makes 2 full round trips per chapter, the vertical axis shares the frequency with a
     * 0.37 phase offset and 0.72 amplitude, and each chapter adds {@code index × 0.23} of phase.
     * {@code progress} is clamped to [0,1]; p=0 and p=1 are continuous.</p>
     *
     * @param chapter  章节（index 参与相位偏移） / the chapter (its index feeds the phase)
     * @param progress 归一化进度（夹到 [0,1]） / normalised progress (clamped to [0,1])
     * @return {@code {fx, fy}}，均为 [-1,1] 的归一化偏移 / normalised offsets in [-1,1]
     */
    static float[] panAt(PerfBenchmark.Chapter chapter, float progress) {
        Objects.requireNonNull(chapter, "chapter");
        float p = clamp01(progress);
        // t 以「三角波周期」为单位：p∈[0,1] 扫过 HORIZONTAL_CYCLES 个周期，再加章节相位。
        // t is in triangle-period units: p∈[0,1] sweeps HORIZONTAL_CYCLES periods plus the
        // chapter phase.
        float t = p * HORIZONTAL_CYCLES + chapter.index() * CHAPTER_PHASE_STEP;
        return new float[] {
            triangle(t),
            VERTICAL_AMPLITUDE * triangle(t + VERTICAL_PHASE)
        };
    }

    /**
     * 单位三角波：周期 1、恒定斜率 ±4、值域 [-1,1]，{@code t=0} 从 -1 起升、{@code t=0.5}
     * 到 +1、{@code t=1} 回到 -1。只做取小数部分，因此对任意实数都有定义且连续。
     *
     * <p>Unit triangle wave: period 1, constant slope ±4, range [-1,1] — starts at -1 at
     * {@code t=0}, peaks at +1 at {@code t=0.5} and returns to -1 at {@code t=1}. Only the
     * fractional part is used, so it is defined and continuous for every real t.</p>
     */
    private static float triangle(float t) {
        float u = t - (float) Math.floor(t); // 小数部分 [0,1) / fractional part
        return u < 0.5f ? (4f * u - 1f) : (3f - 4f * u);
    }

    private static float clamp01(float v) {
        if (v < 0f) return 0f;
        if (v > 1f) return 1f;
        return v;
    }
}
