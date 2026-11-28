package io.github.y15173334444.create_schematic_compute.client.editor;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * 运镜版性能测试（PerfBenchmark）的纯逻辑核心：章节时间线（预热 / 测量 / 过渡换场）/
 * 每章帧时间统计（avg、p95、max、FPS）/ canvas 耗时统计 / 整轮汇总 / 中止 / TSV 导出。
 * 相机路径数学在 {@link PerfCameraPath}（同包纯函数）。
 *
 * <p><b>零 MC 依赖 + 时钟注入</b>：本类只有 {@code java.*} 依赖，所有墙钟读数由调用方以
 * {@code nowNs} 注入，<b>不读任何系统时钟</b>——同一份实现既被侧栏「性能测试」的渲染循环
 * 驱动（无头单测覆盖不到渲染层），也能被 headless JUnit 用假时间戳逐帧喂入复现。</p>
 *
 * <p><b>章节时间线</b>：每章 = {@code WARMUP(warmupNs) → MEASURE(measureNs) →
 * TRANSITION(transitionNs)}；过渡段在<b>中点换场</b>（淡出到全黑时把临时图换成下一章、
 * {@link #chapterIndex()} 指向下一章，{@link #transitionSwapped()} 转 true），过渡结束进入
 * 下一章的预热。相机侧按中点分两段：中点前 {@link #cameraProgress(long)}=1（冻结旧章终点）、
 * 中点后 =0（立即按新章起点应用）——新场景在仍全黑的换场帧就位，全亮时不再有硬跳。<b>最后一章
 * MEASURE 结束即整轮结束</b>（不播收尾过渡，避免约 40 秒的录像以半秒黑场收尾）。因此协议总时长 =
 * {@code 4 × (1.2s + 8s + 0.6s) − 0.6s = 38.6s}（≈40 秒目标；若把收尾过渡也算上是 39.2s，
 * 本实现选择不播）。整轮进度 / 剩余时间是「已消耗时间」的补集，见 {@link #remainingNs(long)}
 * ——{@code start} 之后任意时刻 {@code remainingNs(startNow)} 就是整轮总时长，UI 可直接
 * 用它算出全轮进度条。</p>
 *
 * <p><b>调用顺序</b>：{@link #start(long)} 起始第 0 章 → 每帧渲染前
 * {@link #takeChapterToBuild(long)}（需要（重新）建场时返回该章，UI 据此换临时图 / 对准相机；
 * 不重设阶段时钟）→ 渲染后 {@link #frame(long, long, long)} 喂入本帧墙钟与帧 / canvas 耗时。
 * {@link #cancel()} 可随时中止（Esc / 关屏 / resize）。</p>
 *
 * <p><b>采样口径</b>：{@code frameNs > 0} 才计入 30 帧活率环（WARMUP / MEASURE / TRANSITION
 * 都算，供 HUD 实时 FPS）；<b>结果统计只在 MEASURE 阶段</b>——到达时 {@code elapsed <
 * measureNs} 的帧才计入本章 {@link Result}，把阶段推进到下一段的「跨界帧」不计入。canvas
 * 样本要求 {@code canvasNs >= 0}，同样只在 MEASURE 阶段累计。avg = 算术平均；p95 = 最近秩法
 * {@code sorted[ceil(n*0.95)-1]}（夹到 n-1）；max = 最大；fps = 1e9 / 平均帧耗时；零样本时
 * 各值全 0（不产生 NaN / Infinity）。</p>
 *
 * <p><b>帧率走势（HUD 条形图数据）</b>：{@code frameNs > 0} 的帧除进活率环 / 帧时间历史环外，
 * 还按注入的 {@code nowNs} 累计成 {@value #HIST_SLOTS} 格 × {@value #HIST_SAMPLE_NS} ns
 * （46 × 250ms ≈ 11.5s）的滚动走势——每满一个窗口落一格，该格的值 = 窗口内样本的平均帧耗时
 * 取倒数（{@link #fpsHistoryFps(int)}，0 = 最旧）；窗口内没有样本的格不落（时间线压缩，不
 * 产生空槽）。满格刻度见 {@link #fpsHistogramCap(double)}（与侧栏性能监视器同款阶梯）。
 * start / cancel 清空走势。</p>
 *
 * <p><b>1% low</b>：所有「1% low」读面统一定义为——取最差 {@code max(1, ceil(n × 1%))} 个帧
 * 的<b>平均帧耗时</b>，再取倒数（{@code 1e9 / 平均帧耗时}）。<b>不是</b>「第 99 百分位单帧」：
 * 先把最差 1% 的帧耗时平均、再取倒数，反映持续掉帧时的体验下限（单帧尖峰不会被单独放大）。
 * 逐章读 {@link Result#low1Fps()}（该章 MEASURE 样本）、整轮读 {@link Summary#low1Fps()}
 * （全局 MEASURE 样本）、实时读 {@link #liveLow1Fps()}（480 帧实时历史环）；样本为空 < 2 时
 * 对应读面为 0（不产生 NaN / Infinity）。</p>
 *
 * <h2>Pure logic core of the cinematic performance test: chapter timeline (warmup / measure /
 * transition), per-chapter frame-time statistics (avg / p95 / max / FPS), canvas statistics,
 * round summary, abort and TSV export. Camera-path maths lives in {@link PerfCameraPath}.</h2>
 *
 * <p><b>Zero MC dependencies + clock injection</b>: the class depends on {@code java.*} only,
 * and every wall-clock reading is injected by the caller through {@code nowNs} — it
 * <b>never reads a system clock</b>. The same implementation drives the sidebar benchmark's
 * render loop (whose render layer is not unit-tested) and is reproduced headlessly in JUnit
 * with fake timestamps.</p>
 *
 * <p><b>Chapter timeline</b>: each chapter = {@code WARMUP(warmupNs) → MEASURE(measureNs) →
 * TRANSITION(transitionNs)}; the transition <b>swaps the scene at its midpoint</b> (while the
 * screen is fully faded to black {@link #chapterIndex()} advances to the next chapter and
 * {@link #transitionSwapped()} turns true), and its end enters the next chapter's warmup. The
 * camera side splits at that midpoint: {@link #cameraProgress(long)}=1 before it (frozen at the
 * old chapter's end) and 0 after it (the new chapter's start is applied at once) — the new scene
 * is in place on the still-black swap frame, so there is no hard jump at full brightness.
 * <b>The last chapter finishes right after its MEASURE</b>
 * (no trailing transition — a ~40 s showcase should not end in half a second of black).
 * Protocol total = {@code 4 × (1.2s + 8s + 0.6s) − 0.6s = 38.6s} (≈40 s target; counting the
 * trailing transition would be 39.2s, deliberately not played). Whole-round progress / remaining
 * is the complement of consumed time, see {@link #remainingNs(long)} — after {@code start},
 * {@code remainingNs(startNow)} equals the full round duration, so the UI can derive the global
 * progress bar from it directly.</p>
 *
 * <p><b>Call order</b>: {@link #start(long)} begins chapter 0 → before each render,
 * {@link #takeChapterToBuild(long)} (returns the chapter when a (re)build is due — the UI swaps
 * the scratch graph / aims the camera; it does not re-stamp the phase clock) → after the render,
 * {@link #frame(long, long, long)} feeds the wall clock plus frame/canvas durations.
 * {@link #cancel()} aborts at any point (Esc / screen close / window resize).</p>
 *
 * <p><b>Sampling</b>: {@code frameNs > 0} feeds the 30-frame live-FPS ring (WARMUP / MEASURE /
 * TRANSITION alike, for the HUD); <b>result statistics are sampled in MEASURE only</b> — a frame
 * whose arrival-time {@code elapsed < measureNs} is counted into the chapter {@link Result}, while
 * the crossing frame that advances the phase is not. A canvas sample needs
 * {@code canvasNs >= 0}, also MEASURE only. avg is the arithmetic mean, p95 the nearest-rank
 * {@code sorted[ceil(n*0.95)-1]} (clamped to n-1), max the largest sample, and
 * fps = 1e9 / avg frame duration; a zero-sample chapter reports all zeros (never NaN/Infinity).</p>
 *
 * <p><b>FPS trend (HUD bar chart data)</b>: besides the live ring / frame-time history ring, a
 * {@code frameNs > 0} sample also accumulates into a rolling {@value #HIST_SLOTS}-slot ×
 * {@value #HIST_SAMPLE_NS} ns (46 × 250ms ≈ 11.5s) trend keyed off the injected {@code nowNs} —
 * one slot lands per full window, valued as the reciprocal of the window's mean frame duration
 * ({@link #fpsHistoryFps(int)}, 0 = oldest); windows without samples do not land (the timeline is
 * compressed, no empty slots). The full-scale cap is {@link #fpsHistogramCap(double)} (the same
 * ladder as the sidebar performance monitor). start / cancel reset the trend.</p>
 *
 * <p><b>1% low</b>: every "1% low" reading is defined the same way — take the worst
 * {@code max(1, ceil(n × 1%))} frames' <b>mean frame duration</b> and invert it
 * ({@code 1e9 / mean duration}). It is <b>not</b> the 99th-percentile single frame: averaging the
 * worst 1% first and then inverting reflects the sustained-hitching floor (a lone spike is not
 * over-weighted). Per chapter read {@link Result#low1Fps()} (that chapter's MEASURE samples),
 * per round read {@link Summary#low1Fps()} (global MEASURE samples), live read
 * {@link #liveLow1Fps()} (the 480-frame live ring); fewer than 2 samples reports 0 (never
 * NaN/Infinity).</p>
 *
 * <p><b>线程约定</b>：非线程安全——供渲染线程单线程调用（所有状态都是普通字段）。
 * <b>Threading</b>: not thread-safe — intended for single-threaded use from the render thread
 * (all state lives in plain fields).</p>
 */
public final class PerfBenchmark {

    /** 默认预热时长 1.2s（运镜版协议：短于它 JIT / 场景重建的尖峰会漏进样本，长于它则 40 秒
     *  的观赏节奏被拖慢）。 / Default warmup of 1.2s (protocol: shorter lets JIT / scene-rebuild
     *  spikes survive into the samples, longer drags out the ~40 s showcase). */
    public static final long DEFAULT_WARMUP_NS = 1_200_000_000L;

    /** 默认测量时长 8s（协议规定）。 / Default measurement window of 8s (protocol value). */
    public static final long DEFAULT_MEASURE_NS = 8_000_000_000L;

    /** 默认过渡时长 0.6s（协议规定）：前半淡出到全黑、中点换场、后半淡入。
     *  Default transition of 0.6s (protocol value): first half fades to black, the scene swaps
     *  at the midpoint, the second half fades back in. */
    public static final long DEFAULT_TRANSITION_NS = 600_000_000L;

    /** 实时 FPS 环长度：只保留最近 30 个帧样本。 / Live-FPS ring length: the last 30 samples. */
    private static final int LIVE_WINDOW_FRAMES = 30;

    /** 实时帧时间历史长度（滚动窗口）：最近 480 帧 ≈ 2–3 秒（160–240 FPS 下），供实时
     *  1% low（HUD 读数）使用；与统计采样独立。
     *  / Live frame-time history length (rolling window): the last 480 frames ≈ 2–3s at
     *  160–240 FPS, used by the live 1% low (HUD readout); independent of the statistics
     *  samples. */
    private static final int FRAME_HISTORY_FRAMES = 480;

    /** HUD 帧率走势条形图的格数：46 格（与侧栏性能监视器同款）。
     *  HUD FPS-trend bar-chart slot count: 46 (same as the sidebar performance monitor). */
    public static final int HIST_SLOTS = 46;

    /** 帧率走势每格代表的窗口时长：250ms（46 × 250ms ≈ 11.5s 滚动窗口，与侧栏监视器同款）。
     *  Window length per trend slot: 250ms (46 × 250ms ≈ 11.5s rolling window, same as the
     *  sidebar monitor). */
    public static final long HIST_SAMPLE_NS = 250_000_000L;

    /** 走势满格的刷新率阶梯（与侧栏监视器 {@code GraphSidebar.fpsScale()} 同款口径）：取第一个
     *  ≥ 峰值的档，超出阶梯则按 30 向上取整；还没采样（峰值 ≤ 0）时按 60 起步。
     *  The trend's full-scale refresh-rate ladder (the same rubric as the sidebar monitor's
     *  {@code GraphSidebar.fpsScale()}): the first step ≥ the peak, beyond the ladder round up by
     *  30; before any sample (peak ≤ 0) start at 60. */
    private static final int[] FPS_LADDER = {30, 60, 75, 90, 120, 144, 165, 240, 320, 480, 640,
        960};

    /** 每段走势桶上限：样本数不足时按实际帧数减桶（桶内始终等计数）。 / The per-chapter trend
     *  bucket cap: with fewer frames the bucket count shrinks to it (buckets always hold an
     *  equal sample count). */
    public static final int SPARK_BUCKETS = 24;

    /** TSV 表头：列顺序即每行的字段顺序（剪贴板复制与日志落盘共用同一份）。
     *  The TSV header: column order = the per-row field order (shared by the clipboard copy and
     *  the log dump). */
    private static final String TSV_HEADER = "shot\tnodes\tzoom_start\tzoom_end\tframes\tfps\t"
        + "low1_fps\tavg_ms\tp50_ms\tp95_ms\tp99_ms\tmax_ms\tjitter_ms\thitches\t"
        + "canvas_avg_ms\tcanvas_p95_ms";

    /** 无样本汇总（不分配 / 不产生 NaN）。 / The empty summary (no allocation, no NaN). */
    private static final Summary ZERO_SUMMARY = new Summary(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);

    /**
     * 镜头类型（章节的身份标签；顺序即协议播放顺序）。
     * <p>The shot kind (a chapter's identity tag; the enum order is the protocol order).</p>
     */
    public enum Shot {
        /** 近景巡航：低节点数、贴近节点海平移。 / Near cruise: few nodes, panning close. */
        CRUISE_NEAR,
        /** 中景穿行：中节点数、斜向穿行。 / Mid cruise: medium node count, diagonal traverse. */
        CRUISE_MID,
        /** 全景俯瞰：高节点数、拉远俯瞰全图。 / Overview: most nodes, pulled far out. */
        OVERVIEW,
        /** 回航收尾：从最远处拉回原位。 / Pull back: zoom back in from the farthest point. */
        PULL_BACK
    }

    /** 章节内的阶段。 / The phase inside one chapter. */
    public enum Phase {
        /** 预热：帧可用但全部丢弃（JIT / 建场稳定）。 / Warmup: frames usable but discarded. */
        WARMUP,
        /** 测量：帧 / canvas 样本计入本章结果。 / Measure: frame/canvas samples count. */
        MEASURE,
        /** 过渡：淡出→中点换场→淡入，不采样。 / Transition: fade out, swap, fade in — no samples. */
        TRANSITION
    }

    /**
     * 整轮评级（按<b>全局 1% low</b> 分档）：≥144 极佳 / ≥120 优秀 / ≥60 流畅 / ≥30 吃力 /
     * &lt;30 卡顿。1% low 决定手感（卡顿感来自最差帧），所以评级锚它而不是平均 FPS——平均
     * 240 FPS 但 1% low 40 的轮次手感是「吃力」，不是「极佳」。
     *
     * <p>The round rating (banded on the <b>global 1% low</b>): ≥144 excellent / ≥120 great /
     * ≥60 good / ≥30 strained / &lt;30 stuttering. The 1% low decides the feel (stutter comes
     * from the worst frames), so the rating anchors it rather than the mean FPS — a round
     * averaging 240 FPS with a 40 FPS 1% low feels "strained", not "excellent".</p>
     */
    public enum Rating {
        /** ≥144：可跑满 144Hz。 / ≥144: can saturate a 144 Hz display. */
        EXCELLENT,
        /** ≥120：可跑满 120Hz。 / ≥120: can saturate a 120 Hz display. */
        GREAT,
        /** ≥60：60Hz 基准之上。 / ≥60: above the 60 Hz baseline. */
        GOOD,
        /** ≥30：能玩但吃力。 / ≥30: playable but strained. */
        STRAINED,
        /** &lt;30：卡顿。 / &lt;30: stuttering. */
        POOR
    }

    /**
     * 一段运镜：章节序号 0-based、镜头类型、节点数、缩放起点→终点。
     *
     * <p>One cinematic chapter: 0-based index, shot kind, node count, zoom start → end.</p>
     *
     * @param index     章节序号（0-based；同时作为运镜相位偏移的种子） / chapter index (also the
     *                  phase-offset seed for the camera path)
     * @param shot      镜头类型 / shot kind
     * @param nodes     临时图节点数 / scratch-graph node count
     * @param zoomStart 本章起始缩放（必须 &gt; 0） / zoom at the chapter start (must be &gt; 0)
     * @param zoomEnd   本章结束缩放（必须 &gt; 0） / zoom at the chapter end (must be &gt; 0)
     */
    public record Chapter(int index, Shot shot, int nodes, float zoomStart, float zoomEnd) {
        public Chapter {
            Objects.requireNonNull(shot, "shot");
            if (index < 0) throw new IllegalArgumentException("index must be >= 0");
            if (nodes < 0) throw new IllegalArgumentException("nodes must be >= 0");
            // 缩放是相机换算式里的除数：必须严格为正——0 会得到 Infinity、负数会镜像画面，
            // NaN 则让整条相机链路失效。 / Zoom is the divisor in the camera transform: it must
            // be strictly positive — 0 yields Infinity, negatives mirror the view and NaN kills
            // the whole camera chain.
            if (!(zoomStart > 0f)) throw new IllegalArgumentException("zoomStart must be > 0");
            if (!(zoomEnd > 0f)) throw new IllegalArgumentException("zoomEnd must be > 0");
        }
    }

    /**
     * 一段的测量结果（耗时单位 ms）。{@code frames} = 帧样本数；{@code fps} = 1e9 / 平均帧
     * 耗时；{@code low1Fps} = 该章最差 {@code max(1, ceil(n×1%))} 帧的<b>平均帧耗时</b>取倒数
     * （1% low，见类注释；不是第 99 百分位单帧）；p50 / p95 / p99 = 最近秩百分位（升序
     * {@code sorted[ceil(n·q)−1]}）；{@code jitterMs} = 帧耗时总体标准差（σ）；{@code hitches}
     * = 帧耗时 &gt; 2×本段中位帧耗时的帧数（机器自适应卡顿阈值）；canvas 统计 avg 与 p95
     * （渲染层的画布段耗时）；{@code sparkFps} = 本段走势桶（{@link #SPARK_BUCKETS} 上限的
     * 等计数字桶、桶内平均帧耗时取倒数；零样本 = 空数组）。
     *
     * <p>The measurement result of one chapter (times in milliseconds). {@code frames} = the
     * frame-sample count; {@code fps} = 1e9 / average frame duration; {@code low1Fps} = the
     * reciprocal of the <b>mean frame duration</b> of the worst
     * {@code max(1, ceil(n×1%))} frames (the 1% low, see the class doc; not the 99th-percentile
     * single frame); p50 / p95 / p99 = nearest-rank percentiles (ascending
     * {@code sorted[ceil(n·q)−1]}); {@code jitterMs} = the population standard deviation (σ) of
     * frame durations; {@code hitches} = frames whose duration exceeds 2× the chapter's median
     * frame duration (a machine-adaptive hitch threshold); canvas tracks avg and p95 (the render
     * layer's canvas-segment cost); {@code sparkFps} = the chapter's trend buckets (equal-count
     * slices capped at {@link #SPARK_BUCKETS}, each the reciprocal of the bucket's mean frame
     * duration; an empty array with no samples).</p>
     */
    public record Result(Shot shot, int nodes, float zoomStart, float zoomEnd, int frames,
                         double fps, double low1Fps, double avgMs, double p50Ms, double p95Ms,
                         double p99Ms, double maxMs, double jitterMs, int hitches,
                         double canvasAvgMs, double canvasP95Ms, float[] sparkFps) {
    }

    /**
     * 整轮汇总（全局帧样本 + 各段最差）。全局样本 = 所有章节 MEASURE 阶段的帧样本之和；
     * {@code low1Fps} = 全局样本的最差 {@code max(1, ceil(n×1%))} 帧平均帧耗时的倒数（1% low，
     * 与逐章 / 实时读面同一定义）；{@code worstChapterFps} = 各章 FPS 的最小值（无结果时为 0）；
     * p50 / p95 / p99 = 全局样本的最近秩百分位；{@code jitterMs} = 全局帧耗时总体标准差；
     * {@code hitches} = 全局帧耗时 &gt; 2×全局中位的帧数；{@code canvasP95Ms} = 全局 canvas
     * 样本的最近秩 p95。
     *
     * <p>Round summary (global frame samples + the worst chapter). Global samples = the union of
     * every chapter's MEASURE-phase frame samples; {@code low1Fps} = the reciprocal of the mean
     * frame duration of the global samples' worst {@code max(1, ceil(n × 1%))} frames (the 1% low,
     * same definition as the per-chapter and live readings); {@code worstChapterFps} = the
     * minimum chapter FPS (0 with no results); p50 / p95 / p99 = nearest-rank percentiles of the
     * global samples; {@code jitterMs} = the population standard deviation of the global frame
     * durations; {@code hitches} = global frames over 2× the global median; {@code canvasP95Ms} =
     * the nearest-rank p95 of the global canvas samples.</p>
     */
    public record Summary(double avgFps, double avgMs, double p95Ms, double maxMs, double low1Fps,
                          double worstChapterFps, double avgCanvasMs, int totalFrames,
                          double p50Ms, double p99Ms, double jitterMs, int hitches,
                          double canvasP95Ms) {
    }

    private final List<Chapter> chapters;
    private final long warmupNs;
    private final long measureNs;
    private final long transitionNs;

    /** 当前章下标：-1 = 尚未 start；否则 0-based（过渡中点后已指向下一章；完成 / 中止后停
     *  在最后一章 / 中止处）。 / Current chapter index: -1 before start; otherwise 0-based
     *  (after the transition midpoint it points at the next chapter; finished/aborted rounds
     *  stay on the last chapter / the interrupted one). */
    private int chapterIndex = -1;
    /** 章节内阶段；start 前为 null，完成 / 中止后保留最后阶段（取证用）。
     *  Phase inside the chapter; null before start, the last phase after finish/abort. */
    private Phase phase;
    /** 当前阶段的起始墙钟（纳秒，注入）。 / Start of the current phase (injected ns). */
    private long phaseStartNs;
    /** 当前章是否等待 UI 搭建（true 时下一次 takeChapterToBuild 会交出该章）。
     *  Whether the current chapter awaits a UI build (the next takeChapterToBuild hands it out). */
    private boolean pendingBuild;
    /** 过渡段是否已在中点换场（防同一段内重复切章；公开读面见 {@link #transitionSwapped()}，
     *  相机侧据此在中点前冻结 / 中点后应用新章相机）。
     *  Whether the transition already swapped at its midpoint (prevents double advancement; the
     *  public read face is {@link #transitionSwapped()} — the camera freezes before it and applies
     *  the new chapter's camera right after it). */
    private boolean transitionSwapped;
    private boolean running;
    private boolean finished;
    private boolean aborted;

    // ── 本章采样（MEASURE 阶段累计，收尾时物化成 Result 并清空）──
    private final ArrayList<Long> chapterFrameSamples = new ArrayList<>();
    private final ArrayList<Long> chapterCanvasSamples = new ArrayList<>();
    private long chapterFrameSumNs;
    private long chapterFrameMaxNs;
    private long chapterCanvasSumNs;

    // ── 整轮采样（summary 用；所有章节的 MEASURE 帧 / canvas 样本）──
    private final ArrayList<Long> allFrameSamples = new ArrayList<>();
    private long allFrameSumNs;
    private long allFrameMaxNs;
    private final ArrayList<Long> allCanvasSamples = new ArrayList<>();
    private long allCanvasSumNs;

    // ── summary 缓存（脏标记）：全局帧 / canvas 样本的排序副本按样本数失效，Summary 对象按
    //    缓存标志失效——完成态评分卡每帧读 summary() 不再重排全样本。 / summary caches (dirty
    //    flags): the sorted global frame/canvas copies invalidate with the sample lists and the
    //    Summary object with its own flag — per-frame finished-state summary() reads stop
    //    re-sorting every sample. ──
    private long[] sortedAllFrameNs;
    private long[] sortedAllCanvasNs;
    private Summary summaryCache;

    // ── 实时 FPS 环（最近 LIVE_WINDOW_FRAMES 个 frameNs>0 的帧，与统计采样独立）──
    private final ArrayDeque<Long> liveSamples = new ArrayDeque<>(LIVE_WINDOW_FRAMES);
    private long liveSumNs;

    // ── 实时帧时间历史环（实时 1% low 用；最近 FRAME_HISTORY_FRAMES 个
    //    frameNs>0 的帧）──
    private final long[] frameHistoryNs = new long[FRAME_HISTORY_FRAMES];
    /** 历史环中的样本数（≤ FRAME_HISTORY_FRAMES）。 / Samples in the history ring (≤ capacity). */
    private int frameHistoryCount;
    /** 下一个写入位（= 满环时最旧样本的位置）。 / Next write slot (the oldest sample once full). */
    private int frameHistoryHead;

    // ── HUD 帧率走势（46 × 250ms 滚动桶；每格 = 窗口内平均帧耗时的倒数）──
    // ── HUD FPS trend (46 × 250ms rolling buckets; each = the reciprocal of the window's mean
    //    frame duration) ──
    /** 已落格的每格 FPS（环形缓冲；索引语义见 {@link #fpsHistoryFps(int)}）。
     *  Landed per-slot FPS values (ring buffer; read order in {@link #fpsHistoryFps(int)}). */
    private final double[] fpsHist = new double[HIST_SLOTS];
    /** 已落格数（0..HIST_SLOTS；滚动）。 / Landed slot count (0..HIST_SLOTS; rolling). */
    private int fpsHistLen;
    /** 下一个写入位（= 满格时最旧格的位置）。 / Next write slot (the oldest slot once full). */
    private int fpsHistHead;
    /** 当前（未落格）窗口的起始墙钟（注入）。 / Start wall clock of the current (unlanded)
     *  window (injected). */
    private long fpsHistStartNs;
    /** 当前窗口内样本的帧耗时和 / 样本数。 / Sum of frame durations / sample count in the
     *  current window. */
    private long fpsHistSumNs;
    private int fpsHistCount;

    private final ArrayList<Result> results = new ArrayList<>();

    /** 默认实例：{@link #protocolChapters()} 协议 + 三个默认时长。
     *  Default instance: the {@link #protocolChapters()} protocol with the default durations. */
    public PerfBenchmark() {
        this(protocolChapters(), DEFAULT_WARMUP_NS, DEFAULT_MEASURE_NS, DEFAULT_TRANSITION_NS);
    }

    /**
     * 自定义章节 / 时长实例（单测与将来可调协议用；章节列表在构造时复制为不可变快照）。
     * Custom chapters/durations instance (for tests and future tunable protocols; the chapter
     * list is copied into an immutable snapshot at construction).
     *
     * @param chapters     章节序列（非空；null 元素不允许） / the chapter sequence (non-empty;
     *                     null elements rejected)
     * @param warmupNs     每章预热时长，纳秒（≥0） / per-chapter warmup in ns (>= 0)
     * @param measureNs    每章测量时长，纳秒（≥0） / per-chapter measurement in ns (>= 0)
     * @param transitionNs 章间过渡时长，纳秒（≥0；最后一章不播） / inter-chapter transition in ns
     *                     (>= 0; not played after the last chapter)
     */
    public PerfBenchmark(List<Chapter> chapters, long warmupNs, long measureNs, long transitionNs) {
        Objects.requireNonNull(chapters, "chapters");
        if (chapters.isEmpty()) throw new IllegalArgumentException("chapters must not be empty");
        if (warmupNs < 0) throw new IllegalArgumentException("warmupNs must be >= 0");
        if (measureNs < 0) throw new IllegalArgumentException("measureNs must be >= 0");
        if (transitionNs < 0) throw new IllegalArgumentException("transitionNs must be >= 0");
        this.chapters = List.copyOf(chapters);
        this.warmupNs = warmupNs;
        this.measureNs = measureNs;
        this.transitionNs = transitionNs;
    }

    /**
     * 协议章节（顺序即播放顺序，共 4 段）：<br>
     * 0 CRUISE_NEAR 256 节点 zoom 1.0 → 0.5；<br>
     * 1 CRUISE_MID 512 节点 zoom 0.5 → 1.0；<br>
     * 2 OVERVIEW 1024 节点 zoom 1.0 → 0.25；<br>
     * 3 PULL_BACK 1024 节点 zoom 0.25 → 1.0。<br>
     * 总时长 = 4 × (1.2 + 8 + 0.6) − 0.6 = 38.6s（末章测完即结束、不播收尾过渡）。
     *
     * <p>The protocol chapters in playback order (4 chapters): CRUISE_NEAR 256 @ 1.0→0.5,
     * CRUISE_MID 512 @ 0.5→1.0, OVERVIEW 1024 @ 1.0→0.25, PULL_BACK 1024 @ 0.25→1.0. Total =
     * 4 × (1.2 + 8 + 0.6) − 0.6 = 38.6s (the last chapter ends right after its measurement; no
     * trailing transition).</p>
     *
     * @return 不可变章节列表 / an immutable chapter list
     */
    public static List<Chapter> protocolChapters() {
        List<Chapter> out = new ArrayList<>(4);
        out.add(new Chapter(0, Shot.CRUISE_NEAR, 256, 1.0f, 0.5f));
        out.add(new Chapter(1, Shot.CRUISE_MID, 512, 0.5f, 1.0f));
        out.add(new Chapter(2, Shot.OVERVIEW, 1024, 1.0f, 0.25f));
        out.add(new Chapter(3, Shot.PULL_BACK, 1024, 0.25f, 1.0f));
        return List.copyOf(out);
    }

    /**
     * 开始（或重开）一轮：清空上一轮结果 / 采样 / 实时环 / 帧率走势，解除中止 / 完成标志，
     * 回到第 0 章的 WARMUP 并请求搭建第 0 章——下一帧的 {@link #takeChapterToBuild(long)} 会交出
     * 它。{@code nowNs} 记为第 0 阶段（预热）的起始墙钟，同时作为帧率走势第一个 250ms 窗口的
     * 起点。
     *
     * <p>Starts (or restarts) a round: clears the previous results/samples/live ring/FPS trend,
     * resets the aborted/finished flags, goes back to chapter 0's WARMUP and requests its build —
     * the next {@link #takeChapterToBuild(long)} hands it out. {@code nowNs} stamps the phase-0
     * (warmup) clock and the start of the trend's first 250ms window.</p>
     */
    public void start(long nowNs) {
        results.clear();
        clearChapterSamples();
        clearAllSamples();
        clearLiveRing();
        clearFpsHistory();
        fpsHistStartNs = nowNs;
        aborted = false;
        finished = false;
        running = true;
        chapterIndex = 0;
        phase = Phase.WARMUP;
        phaseStartNs = nowNs;
        pendingBuild = true;
        transitionSwapped = false;
    }

    /**
     * 渲染前调用：当前章需要（重新）搭建时返回该章（清掉待建标志），否则返回 {@code null}
     * （正在测量 / 过渡前半 / 未运行 / 已结束）。<b>不重设阶段时钟</b>：建场所花的帧也算进
     * 预热，这样测量窗口的起点不受建场抖动影响。{@code nowNs} 保留给调用方对齐（当前实现
     * 不需要它——阶段时钟已在 {@link #start(long)} / 阶段推进时盖好）。
     *
     * <p>Called before the render: returns the chapter when a (re)build is due (clearing the
     * pending flag), otherwise {@code null} (measuring / first half of a transition / not running
     * / finished). <b>Does not re-stamp the phase clock</b>: build frames count as warmup, so the
     * measurement window does not start until the scene is actually up. {@code nowNs} is kept for
     * caller alignment (this implementation does not need it).</p>
     *
     * @param nowNs 本帧墙钟（纳秒，注入；当前未使用） / this frame's wall clock (injected;
     *              currently unused)
     * @return 需要搭建的章节；不需要时 null / the chapter to build, null when nothing is due
     */
    public Chapter takeChapterToBuild(long nowNs) {
        if (!running || !pendingBuild) return null;
        pendingBuild = false;
        return chapters.get(chapterIndex);
    }

    /**
     * 渲染后每帧调用：按 {@code nowNs - 阶段起点} 推动状态机并累计样本。
     * <ul>
     *   <li><b>活率环 / 帧时间历史环 / 帧率走势</b>（所有阶段）：{@code frameNs > 0} 进最近 30
     *       帧环（{@link #liveFps()}）、480 帧历史环（{@link #liveLow1Fps()}）与 46 × 250ms
     *       走势桶（{@link #fpsHistoryCount()}）。</li>
     *   <li>WARMUP：{@code elapsed >= warmupNs} → 切到 MEASURE（本帧不计入结果）；否则空操作。</li>
     *   <li>MEASURE：{@code elapsed >= measureNs} → 收尾本章 {@link Result}（跨界帧不计入），
     *       还有下一章 → TRANSITION（{@code transitionSwapped=false}），否则 running=false、
     *       finished=true；{@code elapsed < measureNs} 时 {@code frameNs > 0} / {@code
     *       canvasNs >= 0} 的样本计入本章与全局统计。</li>
     *   <li>TRANSITION：未换场且 {@code elapsed >= transitionNs/2} → chapterIndex++、
     *       pendingBuild=true、transitionSwapped=true（黑场最深处换场）；{@code elapsed >=
     *       transitionNs} → 进入下一章的 WARMUP（{@code phaseStart=nowNs}）。</li>
     * </ul>
     * 未运行时调用是安全空操作。<b>每帧最多推进一个阶段</b>（不级联），因此帧间隔远小于阶段
     * 时长时时间线是连续的；驱动方漏帧只会让该阶段略短，不会跳过整章。
     *
     * <p>Called after each render: advances the state machine by {@code nowNs - phaseStart} and
     * accumulates samples.</p>
     * <ul>
     *   <li><b>live ring / frame-time history / FPS trend</b> (every phase): {@code frameNs > 0}
     *       feeds the last-30 ring ({@link #liveFps()}), the 480-frame history ring
     *       ({@link #liveLow1Fps()}) and the 46 × 250ms trend buckets
     *       ({@link #fpsHistoryCount()}).</li>
     *   <li>WARMUP: {@code elapsed >= warmupNs} switches to MEASURE (this frame is not counted);
     *       otherwise a no-op.</li>
     *   <li>MEASURE: {@code elapsed >= measureNs} closes the chapter {@link Result} (the crossing
     *       frame is not counted); a further chapter starts a TRANSITION
     *       ({@code transitionSwapped=false}), otherwise running=false / finished=true. While
     *       {@code elapsed < measureNs}, {@code frameNs > 0} and {@code canvasNs >= 0} samples
     *       feed the chapter and global statistics.</li>
     *   <li>TRANSITION: before the swap, {@code elapsed >= transitionNs/2} → chapterIndex++,
     *       pendingBuild=true, transitionSwapped=true (the scene changes at the darkest point);
     *       {@code elapsed >= transitionNs} → the next chapter's WARMUP
     *       ({@code phaseStart=nowNs}).</li>
     * </ul>
     * A no-op-safe call while not running. <b>At most one phase advance per frame</b> (no
     * cascade), so as long as the frame interval is much smaller than a phase the timeline stays
     * continuous; a dropped frame only shortens that phase slightly and never skips a chapter.
     *
     * @param nowNs    本帧墙钟（纳秒，注入） / this frame's wall clock (ns, injected)
     * @param frameNs  帧间隔（纳秒；{@code <= 0} = 无样本） / frame delta (ns; {@code <= 0} = no
     *                 sample)
     * @param canvasNs canvas 段耗时（纳秒；{@code < 0} = 无样本） / canvas-segment cost (ns;
     *                 {@code < 0} = no sample)
     */
    public void frame(long nowNs, long frameNs, long canvasNs) {
        if (!running) return;
        long elapsed = elapsedNs(nowNs);
        if (frameNs > 0) {
            addLiveSample(frameNs);
            addFpsHistorySample(nowNs, frameNs);
        }
        if (phase == Phase.WARMUP) {
            if (elapsed >= warmupNs) {
                phase = Phase.MEASURE;
                phaseStartNs = nowNs;
            }
            return;
        }
        if (phase == Phase.MEASURE) {
            if (elapsed >= measureNs) {
                closeChapter(nowNs);
                return;
            }
            // 测量窗内：帧 / canvas 分别入样（frameNs<=0 / canvasNs<0 表示该段无样本）。
            // Inside the measure window: frame and canvas samples are tracked separately.
            if (frameNs > 0) {
                chapterFrameSamples.add(frameNs);
                chapterFrameSumNs += frameNs;
                if (frameNs > chapterFrameMaxNs) chapterFrameMaxNs = frameNs;
                allFrameSamples.add(frameNs);
                allFrameSumNs += frameNs;
                if (frameNs > allFrameMaxNs) allFrameMaxNs = frameNs;
                invalidateSummaryCaches();
            }
            if (canvasNs >= 0) {
                chapterCanvasSamples.add(canvasNs);
                chapterCanvasSumNs += canvasNs;
                allCanvasSamples.add(canvasNs);
                allCanvasSumNs += canvasNs;
                invalidateSummaryCaches();
            }
            return;
        }
        // TRANSITION：中点换场（先换场再看是否已到过渡末尾，两者可在同一帧同时成立）。
        // TRANSITION: swap at the midpoint, then check the end (both may hold on one frame).
        if (!transitionSwapped && elapsed >= transitionNs / 2) {
            chapterIndex++;
            pendingBuild = true;
            transitionSwapped = true;
        }
        if (elapsed >= transitionNs) {
            phase = Phase.WARMUP;
            phaseStartNs = nowNs;
            transitionSwapped = false;
        }
    }

    /** 是否在跑（start 后至完成 / 中止前）。 / Whether a round is running (from start until
     *  finish/abort). */
    public boolean isRunning() {
        return running;
    }

    /** 本次运行是否已全部测完（start 前 false；cancel 后 false）。 / Whether the current round
     *  measured every chapter (false before start and after cancel). */
    public boolean isFinished() {
        return finished;
    }

    /** 是否被 {@link #cancel()} 中止（直到下一次 start 前保持 true；未 start 过也可为 true）。
     *  Whether the round was aborted by {@link #cancel()} (stays true until the next start; true
     *  even if cancel was called before any start). */
    public boolean isAborted() {
        return aborted;
    }

    /**
     * 中止当前轮：running / finished 清为 false、aborted 置 true、待建标志清掉、已物化结果与
     * 全部采样（含实时环 / 帧率走势）清空；下一次 {@link #start(long)} 重新开始。中止后
     * {@link #chapterIndex()} 保留中止时的下标（便于 UI 报「已中止于第 N 章」），
     * {@link #phase()} 保留中止时所处阶段（取证用）。重复调用无副作用。
     *
     * <p>Aborts the current round: running/finished clear to false, aborted turns true, the
     * pending-build flag is cleared, and the materialised results plus every sample (live ring /
     * FPS trend included) are discarded; the next {@link #start(long)} starts fresh. After an
     * abort {@link #chapterIndex()} keeps the index it had at abort time (so the UI can say
     * "aborted at chapter N") and {@link #phase()} keeps the interrupted phase (for evidence).
     * Repeated calls are no-ops.</p>
     */
    public void cancel() {
        running = false;
        finished = false;
        aborted = true;
        pendingBuild = false;
        transitionSwapped = false;
        results.clear();
        clearChapterSamples();
        clearAllSamples();
        clearLiveRing();
        clearFpsHistory();
    }

    /** 当前章下标：-1 = 尚未 start；否则 0-based（过渡中点后已指向下一章；完成 / 中止后停在
     *  最后一章 / 中止处）。 / Current chapter index: -1 before start; otherwise 0-based (after
     *  the transition midpoint it points at the next chapter; finished/aborted rounds stay on the
     *  last chapter / the interrupted one). */
    public int chapterIndex() {
        return chapterIndex;
    }

    /** 章节数。 / The number of chapters. */
    public int chapterCount() {
        return chapters.size();
    }

    /** 每章预热时长（纳秒，实例值）：HUD 字幕窗口等应读它而不是 {@link #DEFAULT_WARMUP_NS}
     *  （自定义协议下两者不同）。 / Per-chapter warmup in ns (the instance value): the HUD
     *  caption window should read this rather than {@link #DEFAULT_WARMUP_NS} (they differ under
     *  a custom protocol). */
    public long warmupNs() {
        return warmupNs;
    }

    /** 每章测量时长（纳秒，实例值）。 / Per-chapter measurement in ns (instance value). */
    public long measureNs() {
        return measureNs;
    }

    /** 章间过渡时长（纳秒，实例值；最后一章不播）。 / Inter-chapter transition in ns (instance
     *  value; not played after the last chapter). */
    public long transitionNs() {
        return transitionNs;
    }

    /** 当前章（未开始 = null；完成 / 中止后是最后一章 / 中止处；过渡中点后是下一章）。
     *  The current chapter (null before start; the last / interrupted chapter after
     *  finish/abort; the next chapter after the transition midpoint). */
    public Chapter currentChapter() {
        return chapterIndex < 0 ? null : chapters.get(chapterIndex);
    }

    /** 当前阶段：start 前 null；完成 / 中止后保留最后阶段（UI 只在运行中读它做 HUD）。
     *  The current phase: null before start; the last phase after finish/abort (the UI reads it
     *  for the HUD while running only). */
    public Phase phase() {
        return phase;
    }

    /**
     * 过渡段是否已在中点完成换章：true = 当前过渡已过中点、{@link #chapterIndex()} 已指向下一章；
     * 其余阶段 / 未开始 / 完成 / 中止都是 false。相机侧用它把过渡分成两段：中点前冻结旧章相机
     * （此时 {@link #currentChapter()} 仍指旧章），中点后立即按新章起点应用相机——换场发生在
     * 全黑处，于是淡入的每一帧都属于新场景，全亮时不会再有硬跳。
     *
     * <p>Whether the transition's midpoint chapter swap already happened: true once the current
     * transition passed its midpoint ({@link #chapterIndex()} then names the next chapter); false
     * in every other phase / before start / after finish/abort. The camera side uses it to split
     * the transition in two: freeze the old chapter's camera before the midpoint
     * ({@link #currentChapter()} still names the old chapter), then apply the new chapter's start
     * camera right after it — the swap happens while fully black, so every faded-in frame already
     * belongs to the new scene and there is no hard jump at full brightness.</p>
     *
     * @return 过渡中点已换场 = true / true when the midpoint swap has happened
     */
    public boolean transitionSwapped() {
        return transitionSwapped;
    }

    /**
     * 当前阶段已过时长（纳秒，夹到 0：时钟回拨不污染判定）；未运行返回 0。
     * Elapsed time inside the current phase in nanoseconds (clamped to 0 so a backwards clock
     * cannot poison the tests); 0 when not running.
     */
    public long phaseElapsedNs(long nowNs) {
        if (!running) return 0;
        return elapsedNs(nowNs);
    }

    /**
     * 整轮剩余估计（纳秒）：{@code start} 之后任意时刻等于「整轮总时长 − 已消耗时间」，未运行
     * （含完成 / 中止）返回 0。总时长 = {@code 章节数 × (warmup + measure + transition) −
     * transition}（末章不播收尾过渡；默认 4 章 = 38.6s）。已消耗时间按阶段累计：预热只算
     * elapsed、测量再算 warmup、过渡再算 measure；过渡中点换章不会让时间回跳。
     *
     * <p>The estimated whole-round remainder in nanoseconds: after {@code start} it equals
     * "round total − consumed time"; 0 when not running (finished/aborted included). Total =
     * {@code chapters × (warmup + measure + transition) − transition} (the last chapter has no
     * trailing transition; 38.6s for the default four chapters). Consumed time accumulates by
     * phase — warmup counts elapsed only, measure adds warmup, transition adds measure; the
     * midpoint chapter swap never makes time jump back.</p>
     *
     * @param nowNs 本帧墙钟（纳秒，注入） / this frame's wall clock (ns, injected)
     * @return 剩余纳秒（≥0） / remaining nanoseconds (>= 0)
     */
    public long remainingNs(long nowNs) {
        if (!running) return 0;
        long consumed = consumedNs(nowNs);
        return Math.max(0L, totalProtocolNs() - consumed);
    }

    /**
     * 相机进度 0..1：WARMUP 里 = {@code 阶段 elapsed / (warmup + measure)}，MEASURE 里 =
     * {@code (warmup + 阶段 elapsed) / (warmup + measure)}（两者连起来是本章「预热+测量」的线性
     * 进度，驱动缩放推拉与运镜）；TRANSITION 里按中点分两段：<b>中点前 = 1</b>（相机冻结在旧章
     * 终点）、<b>中点后 = 0</b>（立即按新章起点应用，换场发生在全黑处，见
     * {@link #transitionSwapped()}）；未运行返回 0。分母为 0 的退化配置返回 1。
     *
     * <p>Camera progress in 0..1: in WARMUP = {@code elapsed / (warmup + measure)}, in MEASURE =
     * {@code (warmup + elapsed) / (warmup + measure)} (together the linear warmup+measure
     * progress that drives the zoom and pan); during TRANSITION it splits at the midpoint:
     * <b>1 before it</b> (the camera is frozen at the old chapter's end) and <b>0 after it</b>
     * (the new chapter's start is applied immediately — the swap happens while fully black, see
     * {@link #transitionSwapped()}); 0 when not running. Degenerate zero denominators return
     * 1.</p>
     *
     * @param nowNs 本帧墙钟（纳秒，注入） / this frame's wall clock (ns, injected)
     * @return 0..1 / 0..1
     */
    public float cameraProgress(long nowNs) {
        if (!running) return 0f;
        long denom = warmupNs + measureNs;
        if (phase == Phase.TRANSITION) return transitionSwapped ? 0f : 1f;
        if (denom <= 0) return 1f;
        long elapsed = elapsedNs(nowNs);
        if (phase == Phase.MEASURE) {
            return clamp01((warmupNs + elapsed) / (float) denom);
        }
        return clamp01(elapsed / (float) denom);
    }

    /**
     * 换场黑场透明度的 0..1：仅 TRANSITION 阶段非 0——前半段（0 → 过渡中点）淡出
     * {@code 0 → 1}，后半段（中点 → 过渡末尾）淡入 {@code 1 → 0}，中点恰为 1（全黑，换场
     * 发生在此刻）；其余阶段与未运行返回 0。
     *
     * <p>The 0..1 black-fade opacity: non-zero only during TRANSITION — the first half (start →
     * midpoint) fades out {@code 0 → 1}, the second half (midpoint → end) fades in
     * {@code 1 → 0}, exactly 1 at the midpoint (fully black, where the scene swaps); 0 in every
     * other phase and when not running.</p>
     *
     * @param nowNs 本帧墙钟（纳秒，注入） / this frame's wall clock (ns, injected)
     * @return 0..1 / 0..1
     */
    public float fadeAlpha(long nowNs) {
        if (!running || phase != Phase.TRANSITION) return 0f;
        if (transitionNs <= 0) return 0f;
        long elapsed = elapsedNs(nowNs);
        if (elapsed <= 0) return 0f;
        if (elapsed >= transitionNs) return 0f;
        long half = transitionNs / 2;
        if (half <= 0) return 1f; // 退化：1ns 过渡视为瞬间全黑 / degenerate 1-ns transition
        if (elapsed <= half) return elapsed / (float) half;
        return (transitionNs - elapsed) / (float) (transitionNs - half);
    }

    /**
     * 运行中的实时 FPS：最近 ≤30 个 {@code frameNs > 0} 的帧样本的平均帧耗时的倒数；未运行
     * 或还没有样本时返回 0（不产生 NaN / Infinity）。活率环跨阶段累计（预热 / 测量 / 过渡
     * 的帧都算），因此 HUD 在整轮里都有读数。
     *
     * <p>The live FPS while running: the reciprocal of the mean frame duration of the last ≤30
     * {@code frameNs > 0} samples; 0 when not running or before the first sample (no NaN /
     * Infinity). The ring accumulates across phases (warmup / measure / transition), so the HUD
     * always has a reading during the round.</p>
     *
     * @return 实时 FPS（≥0） / live FPS (>= 0)
     */
    public double liveFps() {
        if (!running || liveSamples.isEmpty()) return 0;
        double avgNs = liveSumNs / (double) liveSamples.size();
        return avgNs > 0 ? 1e9 / avgNs : 0;
    }

    /**
     * 运行中的实时 1% low（FPS）：最近 ≤480 帧的实时帧时间历史环里，取最差
     * {@code max(1, ceil(n × 1%))} 帧的<b>平均帧耗时</b>再取倒数（n = 环内样本数）。<b>不是</b>
     * 第 99 百分位单帧——见类注释的 1% low 定义。样本少于 2 或未运行时返回 0（不产生 NaN /
     * Infinity）。环跨阶段累计（预热 / 测量 / 过渡的帧都算），因此 HUD 在整轮里都有读数；
     * 样本满 480 后滚动，最差样的旧帧会随即淘汰（这是「最近 480 帧的 1% low」，不是整轮）。
     *
     * <p>The live 1% low (FPS) while running: among the last ≤480 frame-time samples in the live
     * history ring, take the worst {@code max(1, ceil(n × 1%))} frames' <b>mean frame duration</b>
     * and invert it (n = ring sample count). It is <b>not</b> the 99th-percentile single frame —
     * see the class doc for the 1% low definition. Fewer than 2 samples or not running returns 0
     * (never NaN/Infinity). The ring accumulates across phases (warmup / measure / transition),
     * so the HUD always has a reading during a round; once 480 samples are reached it rolls, so
     * old worst samples drop out (this is the last-480-frames 1% low, not the whole round).</p>
     *
     * @return 实时 1% low（≥0；样本 &lt; 2 / 未运行 = 0） / live 1% low (>= 0; 0 with fewer than
     *         2 samples / when not running)
     */
    public double liveLow1Fps() {
        if (!running || frameHistoryCount < 2) return 0;
        long[] samples = new long[frameHistoryCount];
        int oldest = (frameHistoryHead - frameHistoryCount + FRAME_HISTORY_FRAMES)
            % FRAME_HISTORY_FRAMES;
        for (int i = 0; i < frameHistoryCount; i++) {
            samples[i] = frameHistoryNs[(oldest + i) % FRAME_HISTORY_FRAMES];
        }
        return low1Fps(samples, samples.length);
    }

    /**
     * 帧率走势的满格刻度（FPS）：与侧栏性能监视器 {@code GraphSidebar.fpsScale()} 同款口径——
     * 从刷新率阶梯 {@code 30/60/75/90/120/144/165/240/320/480/640/960} 取第一个 ≥ 窗口峰值的
     * 档；超出最大档按 30 向上取整；还没采样（{@code peakFps <= 0}）返回 60（最常见的起步
     * 刷新率）。UI 用它给条形图定满格高度：{@code 条高 = min(fps, cap) / cap × 图高}。
     *
     * <p>The FPS-trend full-scale cap, with the same rubric as the sidebar monitor's
     * {@code GraphSidebar.fpsScale()}: take the first step of the refresh-rate ladder
     * {@code 30/60/75/90/120/144/165/240/320/480/640/960} that is ≥ the window peak; beyond the
     * largest step round up by 30; before any sample ({@code peakFps <= 0}) return 60 (the most
     * common starting refresh rate). The UI uses it as the bar chart's full scale:
     * {@code bar height = min(fps, cap) / cap × chart height}.</p>
     *
     * @param peakFps 走势窗口内的峰值 FPS（可 ≤ 0） / the trend window's peak FPS (may be ≤ 0)
     * @return 满格刻度（≥30） / the full-scale cap (≥ 30)
     */
    public static int fpsHistogramCap(double peakFps) {
        if (!(peakFps > 0)) return 60; // 还没采样 / 非正 / NaN → 按 60 起步
        if (!Double.isFinite(peakFps)) return FPS_LADDER[FPS_LADDER.length - 1]; // +Inf 防御
        for (int r : FPS_LADDER) {
            if (peakFps <= r) return r;
        }
        return ((int) ((peakFps + 29) / 30)) * 30; // 超出阶梯按 30 向上取整 / round up by 30s
    }

    /**
     * 整轮评级（见 {@link Rating} 的分档定义）。/ The round rating (bands in {@link Rating}).
     *
     * @param globalLow1Fps 全局 1% low（FPS；非正按卡顿档处理） / the global 1% low (FPS;
     *                      non-positive falls through to the worst band)
     * @return 评级 / the rating
     */
    public static Rating rating(double globalLow1Fps) {
        if (globalLow1Fps >= 144) return Rating.EXCELLENT;
        if (globalLow1Fps >= 120) return Rating.GREAT;
        if (globalLow1Fps >= 60) return Rating.GOOD;
        if (globalLow1Fps >= 30) return Rating.STRAINED;
        return Rating.POOR;
    }

    /**
     * 段内走势桶（纯函数）：把帧样本按<b>帧序</b>切成 {@code min(maxBuckets, n)} 个等计数桶
     * （桶 b = 样本 {@code [b·n/buckets, (b+1)·n/buckets)}），每桶取平均帧耗时的倒数 = FPS。
     * 等计数按样本数切而不是按时间切——与帧率无关，慢机快机的桶数语义一致；桶数 = 帧数时每
     * 桶恰一帧。零样本 / {@code maxBuckets <= 0} 返回空数组（长度即桶数，调用方按长度铺条）。
     *
     * <p>Per-chapter trend buckets (pure): split the frame samples in <b>frame order</b> into
     * {@code min(maxBuckets, n)} equal-count buckets (bucket b = samples
     * {@code [b·n/buckets, (b+1)·n/buckets)}), each the reciprocal of the bucket's mean frame
     * duration = FPS. Equal-count by sample count, not by time — framerate-independent, so slow
     * and fast machines share the bucket semantics; with buckets = frames each bucket holds
     * exactly one frame. Zero samples / {@code maxBuckets <= 0} returns an empty array (the
     * length is the bucket count; callers lay out bars by it).</p>
     *
     * @param frameSamplesNs 帧样本（纳秒；顺序 = 帧序） / frame samples (ns; order = frame order)
     * @param maxBuckets     桶数上限 / the bucket-count cap
     * @return 每桶 FPS（长度 = min(maxBuckets, n)） / per-bucket FPS (length = min(maxBuckets, n))
     */
    public static float[] trendBuckets(List<Long> frameSamplesNs, int maxBuckets) {
        int n = frameSamplesNs.size();
        if (n == 0 || maxBuckets <= 0) return new float[0];
        int buckets = Math.min(maxBuckets, n);
        float[] out = new float[buckets];
        for (int b = 0; b < buckets; b++) {
            int from = (int) ((long) b * n / buckets);
            int to = (int) ((long) (b + 1) * n / buckets);
            long sum = 0;
            for (int i = from; i < to; i++) sum += frameSamplesNs.get(i);
            out[b] = (float) (1e9 / ((double) sum / (to - from)));
        }
        return out;
    }

    /**
     * 帧时间分布直方图（纯函数）：{@code buckets} 个线性桶铺满 {@code 0 → maxNs}，第 i 桶收
     * {@code [i·maxNs/buckets, (i+1)·maxNs/buckets)} 的样本（最大样本落在末桶）；计数总和 =
     * 样本数。零样本返回全 0 计数（UI 只画轴）。负值样本（不应出现）不计。
     *
     * <p>The frame-time histogram (pure): {@code buckets} linear buckets spanning
     * {@code 0 → maxNs}, bucket i collecting samples in
     * {@code [i·maxNs/buckets, (i+1)·maxNs/buckets)} (the largest sample lands in the last
     * bucket); the counts sum to the sample count. Zero samples returns all-zero counts (the UI
     * draws only the axis). Negative samples (impossible) are skipped.</p>
     *
     * @param frameSamplesNs 帧样本（纳秒） / frame samples (ns)
     * @param buckets        桶数（&gt;0） / the bucket count (&gt;0)
     * @return 每桶计数（长度 = buckets） / per-bucket counts (length = buckets)
     */
    public static int[] frameTimeHistogram(List<Long> frameSamplesNs, int buckets) {
        if (buckets <= 0) return new int[0];
        int[] out = new int[buckets];
        long maxNs = 0;
        for (long s : frameSamplesNs) {
            if (s > maxNs) maxNs = s;
        }
        if (maxNs <= 0) return out;
        for (long s : frameSamplesNs) {
            if (s <= 0) continue;
            int idx = (int) Math.min((long) buckets - 1, s * buckets / maxNs);
            out[idx]++;
        }
        return out;
    }

    /**
     * 帧率走势的已落格数（0..46；滚动窗口）：每个格代表一个 250ms 窗口，窗口内没有
     * {@code frameNs > 0} 样本的格不落（时间线压缩）。未运行 / 刚 start 为 0。HUD 遍历
     * {@code 0..fpsHistoryCount()-1} 按「最旧 → 最新」画条形图。
     *
     * <p>The number of landed FPS-trend slots (0..46; rolling window): each slot covers one 250ms
     * window, and a window without {@code frameNs > 0} samples does not land (the timeline is
     * compressed). 0 when not running / right after start. The HUD iterates
     * {@code 0..fpsHistoryCount()-1} oldest → newest to draw the bar chart.</p>
     *
     * @return 已落格数（0..46） / landed slot count (0..46)
     */
    public int fpsHistoryCount() {
        return fpsHistLen;
    }

    /**
     * 帧率走势第 {@code indexFromOldest} 格的 FPS（0 = 最旧，{@code count-1} = 最新）：该格的
     * 值 = 这个 250ms 窗口内 {@code frameNs > 0} 样本的平均帧耗时取倒数
     * （{@code 1e9 / 平均帧耗时}）。越界抛 {@link IndexOutOfBoundsException}。注意底部条形图的
     * 满格由 {@link #fpsHistogramCap(double)} 决定，不由本方法夹取。
     *
     * <p>The FPS of the FPS-trend slot at {@code indexFromOldest} (0 = oldest,
     * {@code count-1} = newest): the reciprocal of the mean frame duration of the
     * {@code frameNs > 0} samples in that 250ms window ({@code 1e9 / mean duration}). Throws
     * {@link IndexOutOfBoundsException} when out of range. The bar chart's full scale comes from
     * {@link #fpsHistogramCap(double)} and is not clamped here.</p>
     *
     * @param indexFromOldest 0 = 最旧 / 0 = oldest
     * @return 该格 FPS（&gt;0） / that slot's FPS (&gt; 0)
     */
    public double fpsHistoryFps(int indexFromOldest) {
        Objects.checkIndex(indexFromOldest, fpsHistLen);
        int oldest = (fpsHistHead - fpsHistLen + HIST_SLOTS) % HIST_SLOTS;
        return fpsHist[(oldest + indexFromOldest) % HIST_SLOTS];
    }

    /**
     * 实时帧时间历史环里当前的样本数（0..480；未运行 / 刚 start 为 0）。供实时 1% low 遍历
     * ——滚动窗口，满环后保持 480。
     *
     * <p>The number of samples currently in the live frame-time history ring (0..480; 0 when not
     * running or right after start). Used by the live 1% low readout — rolling window,
     * pinned at 480 once full.</p>
     *
     * @return 历史样本数 / history sample count
     */
    public int frameHistoryCount() {
        return frameHistoryCount;
    }

    /**
     * 实时帧时间历史环里第 {@code indexFromOldest} 个样本（0 = 最旧，{@code count-1} = 最新），
     * 单位纳秒。越界抛 {@link IndexOutOfBoundsException}。样本跨阶段累计（预热 / 测量 / 过渡的
     * 帧都进环），与 {@link #liveFps()} 同一个 {@code frameNs > 0} 过滤。
     *
     * <p>The {@code indexFromOldest}-th sample in the live frame-time history ring (0 = oldest,
     * {@code count-1} = newest) in nanoseconds. Throws {@link IndexOutOfBoundsException} when out
     * of range. Samples accumulate across phases (warmup / measurement / transition), filtered by
     * the same {@code frameNs > 0} rule as {@link #liveFps()}.</p>
     *
     * @param indexFromOldest 0 = 最旧 / 0 = oldest
     * @return 帧耗时（纳秒） / frame duration (ns)
     */
    public long frameHistoryNs(int indexFromOldest) {
        Objects.checkIndex(indexFromOldest, frameHistoryCount);
        int oldest = (frameHistoryHead - frameHistoryCount + FRAME_HISTORY_FRAMES)
            % FRAME_HISTORY_FRAMES;
        return frameHistoryNs[(oldest + indexFromOldest) % FRAME_HISTORY_FRAMES];
    }

    /** 已完成章节的结果（不可变快照，按完成顺序；新一轮 start 前可任意读）。
     *  Results of the completed chapters (an immutable snapshot in completion order; reads are
     *  safe until the next start). */
    public List<Result> results() {
        return List.copyOf(results);
    }

    /**
     * 整轮汇总：全局帧样本的 avg / fps / p50 / p95 / p99 / max / 1% low / 抖动 σ / 卡顿帧 +
     * canvas 平均与 p95 + 各章最差 FPS + 全局帧样本总数。全局样本 = 所有已完成章节 MEASURE
     * 阶段的样本；1% low 用全局样本按类注释的定义计算；无结果时全 0（不产生 NaN）。带缓存：
     * 样本 / 结果不变时返回同一 {@link Summary} 实例（完成态评分卡每帧读它，不再重排全样本）。
     *
     * <p>Round summary: the global frame samples' avg / fps / p50 / p95 / p99 / max / 1% low /
     * jitter σ / hitch count plus the canvas mean and p95, the worst chapter FPS and the global
     * frame-sample count. Global samples = every completed chapter's MEASURE-phase samples; the
     * 1% low is computed from the global samples with the definition in the class doc; all zeros
     * with no results (never NaN). Cached: with samples and results unchanged the same
     * {@link Summary} instance is returned (the finished report page reads it every frame
     * without re-sorting the samples).</p>
     *
     * @return 汇总（无结果时全 0） / the summary (all zeros with no results)
     */
    public Summary summary() {
        if (results.isEmpty()) return ZERO_SUMMARY;
        if (summaryCache != null) return summaryCache;
        if (sortedAllFrameNs == null) sortedAllFrameNs = sortedCopy(allFrameSamples);
        if (sortedAllCanvasNs == null) sortedAllCanvasNs = sortedCopy(allCanvasSamples);
        long[] sorted = sortedAllFrameNs;
        int frames = sorted.length;
        double avgFrameNs = frames == 0 ? 0 : (double) allFrameSumNs / frames;
        double avgFps = avgFrameNs > 0 ? 1e9 / avgFrameNs : 0;
        double avgMs = avgFrameNs / 1e6;
        double p50Ms = frames == 0 ? 0 : percentile(sorted, 0.5) / 1e6;
        double p95Ms = frames == 0 ? 0 : percentile(sorted, 0.95) / 1e6;
        double p99Ms = frames == 0 ? 0 : percentile(sorted, 0.99) / 1e6;
        double maxMs = allFrameMaxNs / 1e6;
        double low1Fps = frames == 0 ? 0 : low1Fps(sorted, frames);
        double jitterSigmaMs = jitterSigmaMs(sorted);
        int hitches = frames == 0 ? 0 : hitchCount(sorted, percentile(sorted, 0.5));
        double worstChapterFps = Double.POSITIVE_INFINITY;
        for (Result r : results) worstChapterFps = Math.min(worstChapterFps, r.fps());
        if (!Double.isFinite(worstChapterFps)) worstChapterFps = 0;
        int canvasCount = sortedAllCanvasNs.length;
        double avgCanvasMs = canvasCount == 0 ? 0 : (double) allCanvasSumNs / canvasCount / 1e6;
        double canvasP95Ms =
            canvasCount == 0 ? 0 : percentile(sortedAllCanvasNs, 0.95) / 1e6;
        summaryCache = new Summary(avgFps, avgMs, p95Ms, maxMs, low1Fps, worstChapterFps,
            avgCanvasMs, frames, p50Ms, p99Ms, jitterSigmaMs, hitches, canvasP95Ms);
        return summaryCache;
    }

    /**
     * 全局帧样本直方图（评分卡「帧时间分布」读它）：{@link #frameTimeHistogram(List, int)} 套
     * 在全局 MEASURE 帧样本上（16 桶等由调用方定）。 / The global frame-sample histogram (the
     * report page's frame-time distribution reads it): {@link #frameTimeHistogram(List, int)}
     * over the global MEASURE frame samples (the caller picks the bucket count).
     *
     * @param buckets 桶数（&gt;0） / the bucket count (&gt;0)
     * @return 每桶计数 / per-bucket counts
     */
    public int[] frameTimeHistogram(int buckets) {
        return frameTimeHistogram(allFrameSamples, buckets);
    }

    /**
     * 结果导出为 TSV（剪贴板 / 日志共用）：首行固定表头 {@code shot / nodes / zoom_start /
     * zoom_end / frames / fps / low1_fps / avg_ms / p50_ms / p95_ms / p99_ms / max_ms /
     * jitter_ms / hitches / canvas_avg_ms / canvas_p95_ms}（16 列；{@code low1_fps} 紧跟
     * {@code fps}），随后每章一行，字段用 {@code \t} 分隔、行用 {@code \n} 连接、末尾无空行。
     * {@code sparkFps} 不进 TSV（走势形状只在 GUI 读，16 列保持表宽可控）。小数一律用
     * {@link Locale#ROOT}（小数点）格式化——德语等以逗号为小数点的区域设置不会把 TSV 弄坏
     * （zoom {@code %.2f}、fps / 1% low {@code %.1f}、ms {@code %.2f}）。
     *
     * <p>Exports the results as TSV (shared by the clipboard copy and the log dump): a fixed
     * header line {@code shot / nodes / zoom_start / zoom_end / frames / fps / low1_fps / avg_ms /
     * p50_ms / p95_ms / p99_ms / max_ms / jitter_ms / hitches / canvas_avg_ms / canvas_p95_ms}
     * (16 columns; {@code low1_fps} right after {@code fps}), then one line per chapter,
     * {@code \t}-separated and {@code \n}-joined, with no trailing blank line. {@code sparkFps}
     * is not exported (the trend shape is GUI-only; 16 columns keep the sheet readable). Decimals
     * always use {@link Locale#ROOT} (a dot), so locales whose decimal separator is a comma
     * cannot corrupt the TSV (zoom {@code %.2f}, fps / 1% low {@code %.1f}, ms {@code %.2f}).</p>
     *
     * @param results 结果列表（null 按空表处理，只出表头） / the result list (null behaves like
     *                an empty list: header only)
     * @return 表头 + 每章一行 / the header plus one line per chapter
     */
    public static String toTsv(List<Result> results) {
        StringBuilder sb = new StringBuilder(TSV_HEADER);
        if (results == null) return sb.toString();
        for (Result r : results) {
            sb.append('\n');
            sb.append(String.format(Locale.ROOT,
                "%s\t%d\t%.2f\t%.2f\t%d\t%.1f\t%.1f\t%.2f\t%.2f\t%.2f\t%.2f\t%.2f\t%.2f\t%d\t%.2f\t%.2f",
                r.shot().name(), r.nodes(), r.zoomStart(), r.zoomEnd(), r.frames(), r.fps(),
                r.low1Fps(), r.avgMs(), r.p50Ms(), r.p95Ms(), r.p99Ms(), r.maxMs(),
                r.jitterMs(), r.hitches(), r.canvasAvgMs(), r.canvasP95Ms()));
        }
        return sb.toString();
    }

    // ── 内部：状态机推进与统计物化 / internals: state machine and statistics ─────────────

    /**
     * 收尾当前章：物化 {@link Result}、清本章采样；还有下一章则进入 TRANSITION（中点换场），
     * 否则整轮结束（running=false、finished=true，chapterIndex 停在最后一章，不播收尾过渡）。
     * Closes the current chapter: materialises its {@link Result} and clears the chapter samples;
     * a further chapter enters TRANSITION (scene swap at the midpoint), otherwise the round ends
     * (running=false, finished=true, chapterIndex stays on the last chapter, no trailing
     * transition).
     */
    private void closeChapter(long nowNs) {
        Chapter chapter = chapters.get(chapterIndex);
        results.add(buildResult(chapter));
        clearChapterSamples();
        invalidateSummaryCaches(); // 汇总的 worstChapterFps 依赖 results / the summary's
        // worstChapterFps depends on results
        if (chapterIndex + 1 < chapters.size()) {
            phase = Phase.TRANSITION;
            phaseStartNs = nowNs;
            transitionSwapped = false;
        } else {
            running = false;
            finished = true;
        }
    }

    /** 单章物化：零样本时对应数值全 0（不做除零，避免 NaN）；1% low / p50 / p95 / p99 / σ /
     *  卡顿帧共用同一份升序副本（一次排序多指标）；走势桶直接吃原始帧序样本。
     *  Materialises one chapter result; zero samples report zeros (no division, so no NaN); the
     *  1% low / p50 / p95 / p99 / σ / hitch count share one ascending copy (one sort, many
     *  metrics); the trend buckets consume the raw frame-order samples. */
    private Result buildResult(Chapter chapter) {
        int frames = chapterFrameSamples.size();
        double avgFrameNs = frames == 0 ? 0 : (double) chapterFrameSumNs / frames;
        double fps = avgFrameNs > 0 ? 1e9 / avgFrameNs : 0;
        long[] sortedFrames = sortedCopy(chapterFrameSamples);
        double low1Fps = frames == 0 ? 0 : low1Fps(sortedFrames, frames);
        double avgMs = avgFrameNs / 1e6;
        double p50Ms = frames == 0 ? 0 : percentile(sortedFrames, 0.5) / 1e6;
        double p95Ms = frames == 0 ? 0 : percentile(sortedFrames, 0.95) / 1e6;
        double p99Ms = frames == 0 ? 0 : percentile(sortedFrames, 0.99) / 1e6;
        double maxMs = chapterFrameMaxNs / 1e6;
        double jitterSigmaMs = jitterSigmaMs(sortedFrames);
        int hitches = frames == 0 ? 0 : hitchCount(sortedFrames, percentile(sortedFrames, 0.5));
        double canvasAvgMs =
            chapterCanvasSamples.isEmpty() ? 0 : (double) chapterCanvasSumNs
                / chapterCanvasSamples.size() / 1e6;
        double canvasP95Ms = chapterCanvasSamples.isEmpty() ? 0
            : percentile(sortedCopy(chapterCanvasSamples), 0.95) / 1e6;
        float[] spark = trendBuckets(chapterFrameSamples, SPARK_BUCKETS);
        return new Result(chapter.shot(), chapter.nodes(), chapter.zoomStart(), chapter.zoomEnd(),
            frames, fps, low1Fps, avgMs, p50Ms, p95Ms, p99Ms, maxMs, jitterSigmaMs, hitches,
            canvasAvgMs, canvasP95Ms, spark);
    }

    /** 样本升序副本（一次排序多指标共用；不改动原列表）。 / An ascending copy of the samples
     *  (one sort shared by many metrics; the source list is untouched). */
    private static long[] sortedCopy(List<Long> samples) {
        long[] out = new long[samples.size()];
        for (int i = 0; i < out.length; i++) out[i] = samples.get(i);
        Arrays.sort(out);
        return out;
    }

    /** 最近秩百分位：升序后取 {@code sorted[ceil(n·q)-1]}，夹到 [0, n-1]（调用方保证
     *  n &gt; 0；q ∈ (0,1]）。 / Nearest-rank percentile: the ascending
     *  {@code sorted[ceil(n·q)-1]}, clamped to [0, n-1] (n &gt; 0 and q ∈ (0,1] guaranteed by
     *  the caller). */
    private static long percentile(long[] sorted, double q) {
        int n = sorted.length;
        int idx = (int) Math.ceil(n * q) - 1; // 最近秩 / nearest rank
        if (idx < 0) idx = 0;
        if (idx > n - 1) idx = n - 1;
        return sorted[idx];
    }

    /** 帧耗时总体标准差 σ（ms）：升序副本两次线性扫（均值 → 平方差和）；零样本 = 0。
     *  Population stddev σ of the frame durations (ms): two linear passes over the ascending
     *  copy (mean, then the squared-deviation sum); 0 with no samples. */
    private static double jitterSigmaMs(long[] sortedNs) {
        int n = sortedNs.length;
        if (n == 0) return 0;
        double sum = 0;
        for (long s : sortedNs) sum += s / 1e6;
        double mean = sum / n;
        double sq = 0;
        for (long s : sortedNs) {
            double d = s / 1e6 - mean;
            sq += d * d;
        }
        return Math.sqrt(sq / n);
    }

    /** 卡顿帧数：帧耗时 &gt; 2×中位（纳秒）的样本数——机器自适应阈值（慢机不被绝对 25ms 全段
     *  误判、快机 2×4.2ms 照样抓尖刺），见 {@link Result} 文档。 / The hitch count: samples
     *  whose duration exceeds 2× the median (ns) — the machine-adaptive threshold (a slow
     *  machine is not wholesale condemned by an absolute 25 ms rule, a fast one still catches
     *  spikes at 2×4.2 ms), documented on {@link Result}. */
    private static int hitchCount(long[] sortedNs, double medianNs) {
        double thresholdNs = 2 * medianNs;
        int count = 0;
        for (long s : sortedNs) {
            if (s > thresholdNs) count++;
        }
        return count;
    }

    /**
     * 1% low：最差 {@code max(1, ceil(n × 1%))} 帧的<b>平均帧耗时</b>取倒数；零样本返回 0。
     * 用整数 {@code (n + 99) / 100} 计算样本数，避开 {@code n * 0.01} 的浮点误差（100 × 0.01
     * 在 double 里是 1.0000000000000002，{@code ceil} 会误取 2）。{@code samples[0..n)} 会被
     * 就地升序排序（调用方传副本）。
     *
     * <p>The 1% low: the reciprocal of the <b>mean frame duration</b> of the worst
     * {@code max(1, ceil(n × 1%))} frames; 0 with no samples. The sample count uses the integer
     * {@code (n + 99) / 100} to dodge the {@code n * 0.01} floating-point error (100 × 0.01 is
     * 1.0000000000000002 in double, which {@code ceil} would round up to 2).
     * {@code samples[0..n)} is sorted in place ascending (callers pass a copy).</p>
     */
    private static double low1Fps(long[] samples, int n) {
        if (n <= 0) return 0;
        Arrays.sort(samples, 0, n);
        int k = (n + 99) / 100; // = ceil(n / 100)，整数精确 / exact integer ceil(n / 100)
        if (k < 1) k = 1;
        long sum = 0;
        for (int i = n - k; i < n; i++) sum += samples[i];
        double avgNs = (double) sum / k;
        return avgNs > 0 ? 1e9 / avgNs : 0;
    }

    /** 整轮总时长：每章满时长 × 章数 − 末章不播的收尾过渡。
     *  Whole-round duration: full per-chapter duration × chapters − the unplayed trailing
     *  transition of the last chapter. */
    private long totalProtocolNs() {
        long perChapter = warmupNs + measureNs + transitionNs;
        return chapters.size() * perChapter - transitionNs;
    }

    /** 当前已消耗的整轮时间（按阶段累计；过渡中点换章不回跳）。
     *  Consumed round time so far (accumulated by phase; the midpoint chapter swap does not make
     *  it jump back). */
    private long consumedNs(long nowNs) {
        long elapsed = elapsedNs(nowNs);
        int completed = results.size();
        long perChapter = warmupNs + measureNs + transitionNs;
        return switch (phase) {
            case WARMUP -> completed * perChapter + elapsed;
            case MEASURE -> completed * perChapter + warmupNs + elapsed;
            // 过渡属于刚完成的章（results 已有它）：consumed = 章数-1 个满章 + 预热+测量+elapsed。
            // The transition belongs to the just-closed chapter (already in results).
            case TRANSITION -> Math.max(0, completed - 1) * perChapter + warmupNs + measureNs
                + elapsed;
        };
    }

    /** 阶段已过时长（夹到 0：时钟回拨不让负数污染判定）。
     *  Phase elapsed time, clamped to 0 so a backwards clock cannot poison the tests. */
    private long elapsedNs(long nowNs) {
        long d = nowNs - phaseStartNs;
        return d < 0 ? 0 : d;
    }

    private void addLiveSample(long frameNs) {
        if (liveSamples.size() == LIVE_WINDOW_FRAMES) {
            liveSumNs -= liveSamples.removeFirst();
        }
        liveSamples.addLast(frameNs);
        liveSumNs += frameNs;
        // 同帧样本同时进帧时间历史环（实时 1% low 读它）。 / The same sample also feeds the
        // frame-time history ring (read by the live 1% low).
        frameHistoryNs[frameHistoryHead] = frameNs;
        frameHistoryHead = (frameHistoryHead + 1) % FRAME_HISTORY_FRAMES;
        if (frameHistoryCount < FRAME_HISTORY_FRAMES) frameHistoryCount++;
    }

    private void clearLiveRing() {
        liveSamples.clear();
        liveSumNs = 0;
        frameHistoryCount = 0;
        frameHistoryHead = 0;
    }

    /**
     * 帧率走势累计：先按注入墙钟推进窗口（每满 {@link #HIST_SAMPLE_NS} 落一格），再把本帧计入
     * 当前窗口——于是一个样本总是属于「它到达时所在」的 250ms 窗口（帧边界落桶允许 ±1 帧
     * 误差）。窗口内无样本时只推进、不落格。
     *
     * <p>Accumulates one sample into the FPS trend: advance the window clock first (land one slot
     * per full {@link #HIST_SAMPLE_NS}), then count this frame into the current window — so a
     * sample always belongs to the 250ms window it arrives in (±1 frame at window boundaries).
     * A window without samples only advances the clock and does not land.</p>
     */
    private void addFpsHistorySample(long nowNs, long frameNs) {
        while (nowNs - fpsHistStartNs >= HIST_SAMPLE_NS) {
            landFpsHistoryBucket();
            fpsHistStartNs += HIST_SAMPLE_NS;
        }
        fpsHistSumNs += frameNs;
        fpsHistCount++;
    }

    /** 落格：当前窗口有样本时按「平均帧耗时取倒数」写入环形缓冲（满格时覆盖最旧一格）；无
     *  样本不落格。 / Lands the current window: with samples, write the reciprocal of the mean
     *  frame duration into the ring (the oldest slot is overwritten once full); an empty window
     *  does not land. */
    private void landFpsHistoryBucket() {
        if (fpsHistCount == 0) return;
        double avgNs = (double) fpsHistSumNs / fpsHistCount;
        fpsHist[fpsHistHead] = avgNs > 0 ? 1e9 / avgNs : 0;
        fpsHistHead = (fpsHistHead + 1) % HIST_SLOTS;
        if (fpsHistLen < HIST_SLOTS) fpsHistLen++;
        fpsHistSumNs = 0;
        fpsHistCount = 0;
    }

    /** 清空帧率走势（start / cancel 调用；窗口起点由 start 重设）。
     *  Clears the FPS trend (called by start / cancel; start re-stamps the window origin). */
    private void clearFpsHistory() {
        Arrays.fill(fpsHist, 0);
        fpsHistLen = 0;
        fpsHistHead = 0;
        fpsHistStartNs = 0;
        fpsHistSumNs = 0;
        fpsHistCount = 0;
    }

    private void clearChapterSamples() {
        chapterFrameSamples.clear();
        chapterCanvasSamples.clear();
        chapterFrameSumNs = 0;
        chapterFrameMaxNs = 0;
        chapterCanvasSumNs = 0;
    }

    private void clearAllSamples() {
        allFrameSamples.clear();
        allFrameSumNs = 0;
        allFrameMaxNs = 0;
        allCanvasSamples.clear();
        allCanvasSumNs = 0;
        invalidateSummaryCaches();
    }

    /** 让 summary 缓存失效（样本列表 / 结果表任一变动即调）。 / Invalidates the summary caches
     *  (called whenever the sample lists or the results list change). */
    private void invalidateSummaryCaches() {
        sortedAllFrameNs = null;
        sortedAllCanvasNs = null;
        summaryCache = null;
    }

    private static float clamp01(float v) {
        if (v < 0f) return 0f;
        if (v > 1f) return 1f;
        return v;
    }
}
