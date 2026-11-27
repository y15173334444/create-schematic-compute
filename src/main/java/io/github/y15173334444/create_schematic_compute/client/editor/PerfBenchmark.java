package io.github.y15173334444.create_schematic_compute.client.editor;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * 编辑器性能测试（PerfBenchmark）的纯逻辑核心：协议矩阵 / 预热与测量时间窗 / 帧时间统计
 * （avg、p95、max、FPS）/ canvas 耗时统计 / 中止 / TSV 导出。
 *
 * <p><b>零 MC 依赖 + 时钟注入</b>：本类只有 {@code java.*} 依赖，所有墙钟读数由调用方以
 * {@code nowNs} 注入，<b>不读任何系统时钟</b>——同一份实现既被侧栏「性能监视器」面板的渲染
 * 循环驱动（无头单测覆盖不到渲染层），也能被 headless JUnit 用假时间戳逐帧喂入复现。</p>
 *
 * <p><b>生命周期</b>：{@link #start(long)} 重置并请求第 0 景 → 每帧渲染前
 * {@link #takeSceneToBuild(long)}（有景待建则返回该景并记下起测时刻；UI 按
 * {@link Scene#nodes()} / {@link Scene#zoom()} 搭场景）→ 渲染后
 * {@link #frame(long, long, long)} 喂入本帧墙钟与帧 / canvas 耗时。景内
 * {@code elapsed < warmupNs} 的帧丢弃（预热段），{@code warmupNs <= elapsed <
 * warmupNs+measureNs} 的帧采样，第一帧 {@code elapsed >= warmupNs+measureNs} 收尾本景
 * （<b>该帧不计入</b>）并切到下一景；最后一景收尾后 {@link #isFinished()} 为真。
 * {@link #cancel()} 可随时中止。</p>
 *
 * <p><b>统计口径</b>：{@code frameNs > 0} 才计入帧样本、{@code canvasNs >= 0} 才计入画布
 * 样本（两者分别统计）；avg 为算术平均、p95 为最近秩法 {@code sorted[ceil(n*0.95)-1]}
 * （夹到 n-1）、max 为最大、fps = 1e9 / 平均帧耗时；零样本景各值全 0（不产生 NaN /
 * Infinity）。</p>
 *
 * <h2>The pure logic core of the editor perf benchmark: protocol matrix, warmup/measure
 * windows, frame-time statistics (avg / p95 / max / FPS), canvas-time statistics, abort and
 * TSV export.</h2>
 *
 * <p><b>Zero MC dependencies + clock injection</b>: the class depends on {@code java.*} only,
 * and every wall-clock reading is injected by the caller through {@code nowNs} — it
 * <b>never reads a system clock</b>. The same implementation drives the sidebar performance
 * monitor's render loop (whose render layer is not unit-tested) and is reproduced headlessly
 * in JUnit with fake timestamps.</p>
 *
 * <p><b>Lifecycle</b>: {@link #start(long)} resets and requests scene 0 → before each
 * render, {@link #takeSceneToBuild(long)} (returns the scene to build and stamps its start
 * time, null while measuring) → after the render, {@link #frame(long, long, long)} feeds the
 * frame's wall clock and frame/canvas durations. Frames with {@code elapsed < warmupNs} are
 * discarded (warmup); frames with {@code warmupNs <= elapsed < warmupNs+measureNs} are
 * sampled; the first frame with {@code elapsed >= warmupNs+measureNs} closes the scene
 * <b>uncounted</b> and advances to the next one; after the last scene
 * {@link #isFinished()} turns true. {@link #cancel()} aborts at any point.</p>
 *
 * <p><b>Statistics</b>: a frame sample needs {@code frameNs > 0} and a canvas sample needs
 * {@code canvasNs >= 0} (tracked separately); avg is the arithmetic mean, p95 uses the
 * nearest-rank method {@code sorted[ceil(n*0.95)-1]} clamped to n-1, max is the largest
 * value, and fps = 1e9 / average frame duration; a zero-sample scene reports all zeros
 * (never NaN/Infinity).</p>
 *
 * <p><b>线程约定</b>：非线程安全——供渲染线程单线程调用（所有状态都是普通字段）。
 * <b>Threading</b>: not thread-safe — intended for single-threaded use from the render
 * thread (all state lives in plain fields).</p>
 */
public final class PerfBenchmark {

    /** 默认预热时长 2s（协议规定：短于它 JIT / 场景重建的尖峰会漏进样本）。
     *  Default warmup of 2s (protocol value — anything shorter lets JIT / scene-rebuild
     *  spikes survive into the samples). */
    public static final long DEFAULT_WARMUP_NS = 2_000_000_000L;

    /** 默认测量时长 10s（协议规定）。 / Default measurement window of 10s (protocol value). */
    public static final long DEFAULT_MEASURE_NS = 10_000_000_000L;

    /** TSV 表头：列顺序即每行的字段顺序（剪贴板复制与日志落盘共用同一份）。
     *  The TSV header: column order = the per-row field order (shared by the clipboard copy
     *  and the log dump). */
    private static final String TSV_HEADER =
        "nodes\tzoom\tframes\tfps\tavg_ms\tp95_ms\tmax_ms\tcanvas_avg_ms\tcanvas_p95_ms";

    /**
     * 一个待测场景：节点数 + 缩放。0 节点是基线景（其 zoom 记 1.0，不承载几何、仅为记录）。
     *
     * <p>One measured scene: node count + zoom. The 0-node scene is the baseline (its zoom is
     * recorded as 1.0 — no geometry, record only).</p>
     */
    public record Scene(int nodes, float zoom) {}

    /**
     * 一个场景的测量结果（耗时单位 ms）。{@code frames} = 帧样本数；{@code fps} =
     * 1e9 / 平均帧耗时；canvas 只统计 avg 与 p95（渲染层的画布段耗时）。
     *
     * <p>The measurement result of one scene (times in milliseconds). {@code frames} = the
     * frame-sample count; {@code fps} = 1e9 / average frame duration; canvas tracks avg and
     * p95 only (the render layer's canvas-segment cost).</p>
     */
    public record Result(int nodes, float zoom, int frames, double fps, double avgMs,
                         double p95Ms, double maxMs, double canvasAvgMs, double canvasP95Ms) {}

    private final List<Scene> scenes;
    private final long warmupNs;
    private final long measureNs;

    /** 当前景下标：-1 = 尚未 start；否则 0-based（完成后停在最后一景，中止后停在中止处）。
     *  Current scene index: -1 before start; otherwise 0-based (stays on the last scene when
     *  finished, on the interrupted scene when aborted). */
    private int sceneIndex = -1;
    private boolean running;
    private boolean finished;
    private boolean aborted;
    /** 当前景是否等待 UI 搭建（true 时下一次 takeSceneToBuild 会交出该景）。
     *  Whether the current scene awaits a UI build (the next takeSceneToBuild hands it out). */
    private boolean pendingBuild;
    /** 当前景的起测时刻（start 盖临时戳、takeSceneToBuild 盖正式戳；切景后失效）。
     *  The current scene's start timestamp (start stamps a provisional value, takeSceneToBuild
     *  the authoritative one; void after a scene transition). */
    private long sceneStartNs;
    private boolean sceneStarted;

    private final ArrayList<Long> frameSamples = new ArrayList<>();
    private final ArrayList<Long> canvasSamples = new ArrayList<>();
    private long frameSumNs;
    private long frameMaxNs;
    private long canvasSumNs;
    private final ArrayList<Result> results = new ArrayList<>();

    /** 默认实例：{@link #protocolScenes()} 协议矩阵 + {@link #DEFAULT_WARMUP_NS} /
     *  {@link #DEFAULT_MEASURE_NS}。 / Default instance: the {@link #protocolScenes()} matrix
     *  with the default durations. */
    public PerfBenchmark() {
        this(protocolScenes(), DEFAULT_WARMUP_NS, DEFAULT_MEASURE_NS);
    }

    /**
     * 自定义矩阵 / 时长实例（单测与将来可调协议用；场景列表在构造时复制为不可变快照）。
     * Custom matrix/duration instance (for tests and future tunable protocols; the scene list
     * is copied into an immutable snapshot at construction).
     *
     * @param scenes    场景序列（非空；null 元素不允许） / the scene sequence (non-empty; null
     *                  elements rejected)
     * @param warmupNs  预热时长，纳秒（≥0） / warmup duration in nanoseconds (>= 0)
     * @param measureNs 测量时长，纳秒（≥0） / measurement duration in nanoseconds (>= 0)
     */
    public PerfBenchmark(List<Scene> scenes, long warmupNs, long measureNs) {
        Objects.requireNonNull(scenes, "scenes");
        if (scenes.isEmpty()) throw new IllegalArgumentException("scenes must not be empty");
        if (warmupNs < 0) throw new IllegalArgumentException("warmupNs must be >= 0");
        if (measureNs < 0) throw new IllegalArgumentException("measureNs must be >= 0");
        this.scenes = List.copyOf(scenes);
        this.warmupNs = warmupNs;
        this.measureNs = measureNs;
    }

    /**
     * 协议矩阵：先 0 节点基线景；然后 256 / 512 / 1024 × zoom 1.0 / 0.5 / 0.25（每个尺寸内
     * zoom 顺序固定）→ 共 10 景。返回顺序即执行顺序；返回不可变列表，UI 与无头单测共用同一
     * 份矩阵。
     *
     * <p>The protocol matrix: the 0-node baseline first; then 256 / 512 / 1024 × zoom
     * 1.0 / 0.5 / 0.25 (zooms in fixed order within each size) → 10 scenes. The returned
     * order is the execution order; an immutable list, so the UI and the headless tests share
     * one single matrix.</p>
     */
    public static List<Scene> protocolScenes() {
        List<Scene> out = new ArrayList<>(10);
        out.add(new Scene(0, 1.0f));
        for (int nodes : new int[] {256, 512, 1024}) {
            out.add(new Scene(nodes, 1.0f));
            out.add(new Scene(nodes, 0.5f));
            out.add(new Scene(nodes, 0.25f));
        }
        return List.copyOf(out);
    }

    /**
     * 开始（或重开）一轮：清空上一轮的结果与采样、解除中止 / 完成标志，把第 0 景设为待建
     * ——下一帧的 {@link #takeSceneToBuild(long)} 会交出它。{@code nowNs} 记为第 0 景的临时
     * 起测时刻（正式起测由 takeSceneToBuild 重新盖戳，实际两者通常是同一帧的同一读数）。
     *
     * <p>Starts (or restarts) a round: clears the previous results and samples, resets the
     * aborted/finished flags and marks scene 0 as pending build — the next
     * {@link #takeSceneToBuild(long)} hands it out. {@code nowNs} becomes scene 0's
     * provisional start (takeSceneToBuild re-stamps the authoritative start; in practice both
     * are the same reading of the same frame).</p>
     */
    public void start(long nowNs) {
        results.clear();
        frameSamples.clear();
        canvasSamples.clear();
        frameSumNs = 0;
        frameMaxNs = 0;
        canvasSumNs = 0;
        aborted = false;
        finished = false;
        running = true;
        pendingBuild = true;
        sceneIndex = 0;
        sceneStarted = true;
        sceneStartNs = nowNs;
    }

    /**
     * 渲染前调用：当前景需要（重新）搭建时返回该景，并把起测时刻盖成 {@code nowNs}；否则返回
     * {@code null}（正在测量中 / 未运行 / 已全部测完）。
     *
     * <p>Called before the render: when the current scene needs a (re)build, returns it and
     * stamps its start time to {@code nowNs}; otherwise {@code null} (currently measuring /
     * not running / all done).</p>
     */
    public Scene takeSceneToBuild(long nowNs) {
        if (!running || !pendingBuild) return null;
        pendingBuild = false;
        sceneStarted = true;
        sceneStartNs = nowNs;
        return scenes.get(sceneIndex);
    }

    /**
     * 渲染后每帧调用：按 {@code nowNs - 起测时刻} 判定本帧落在预热 / 采样 / 收尾哪一段。
     * <ul>
     *   <li>预热段（{@code elapsed < warmupNs}）：整帧丢弃；</li>
     *   <li>采样段（{@code warmupNs <= elapsed < warmupNs+measureNs}）：{@code frameNs > 0}
     *       计入帧样本、{@code canvasNs >= 0} 计入画布样本（分别统计）；</li>
     *   <li>收尾段（{@code elapsed >= warmupNs+measureNs}）：收尾本景（<b>本帧不计入</b>），
     *       切到下一景待建；最后一景则结束整轮。</li>
     * </ul>
     * 未运行 / 当前景尚未搭建时调用是安全的空操作。
     *
     * <p>Called after each render: classifies the frame by {@code nowNs} against the scene
     * start into warmup / sampling / closing.</p>
     * <ul>
     *   <li>warmup ({@code elapsed < warmupNs}): the whole frame is dropped;</li>
     *   <li>sampling ({@code warmupNs <= elapsed < warmupNs+measureNs}): {@code frameNs > 0}
     *       adds a frame sample, {@code canvasNs >= 0} adds a canvas sample (tracked
     *       separately);</li>
     *   <li>closing ({@code elapsed >= warmupNs+measureNs}): closes the scene cell
     *       (<b>this frame is not sampled</b>) and advances; the last scene ends the
     *       round.</li>
     * </ul>
     * Safe no-op when not running or before the current scene has been built.</p>
     */
    public void frame(long nowNs, long frameNs, long canvasNs) {
        if (!running || !sceneStarted || pendingBuild) return;
        long elapsed = elapsedNs(nowNs);
        long windowNs = warmupNs + measureNs;
        if (elapsed < warmupNs) return; // 预热：整帧丢弃 / warmup: drop the whole frame
        if (elapsed < windowNs) {       // 测量窗：分别采样 / sampling window: track separately
            if (frameNs > 0) {
                frameSamples.add(frameNs);
                frameSumNs += frameNs;
                if (frameNs > frameMaxNs) frameMaxNs = frameNs;
            }
            if (canvasNs >= 0) {
                canvasSamples.add(canvasNs);
                canvasSumNs += canvasNs;
            }
            return;
        }
        closeScene(); // 收尾帧不计入 / the closing frame is not sampled
    }

    /** 是否在跑（start 后至完成 / 中止前）。 / Whether a round is running (from start until
     *  finish/abort). */
    public boolean isRunning() {
        return running;
    }

    /** 本次运行是否已全部测完（start 前 false；cancel 后 false）。 / Whether the current
     *  round measured every scene (false before start and false after cancel). */
    public boolean isFinished() {
        return finished;
    }

    /** 是否被 {@link #cancel()} 中止（直到下一次 start 前保持 true；未 start 过也可为 true）。
     *  Whether the round was aborted by {@link #cancel()} (stays true until the next start;
     *  true even if cancel was called before any start). */
    public boolean isAborted() {
        return aborted;
    }

    /**
     * 中止当前轮：running / finished 清为 false、aborted 置 true、已物化结果清空；下一次
     * {@link #start(long)} 重新开始。中止后 {@link #sceneIndex()} 保留中止时的下标（便于 UI
     * 报「已中止于第 N 景」，start 后归 0）。重复调用无副作用。
     *
     * <p>Aborts the current round: running/finished clear to false, aborted turns true and the
     * materialised results are discarded; the next {@link #start(long)} starts fresh. After an
     * abort {@link #sceneIndex()} keeps the index it had at abort time (so the UI can say
     * "aborted at scene N"; start resets it to 0). Repeated calls are no-ops.</p>
     */
    public void cancel() {
        running = false;
        finished = false;
        aborted = true;
        pendingBuild = false;
        sceneStarted = false;
        results.clear();
        frameSamples.clear();
        canvasSamples.clear();
        frameSumNs = 0;
        frameMaxNs = 0;
        canvasSumNs = 0;
    }

    /** 当前景下标：-1 = 尚未 start；否则 0-based；全部完成停在最后一景、中止后停在中止处。
     *  The current scene index: -1 before start; otherwise 0-based; it stays on the last
     *  scene when finished and on the interrupted scene when aborted. */
    public int sceneIndex() {
        return sceneIndex;
    }

    /** 协议景数。 / The number of scenes in the matrix. */
    public int sceneCount() {
        return scenes.size();
    }

    /**
     * 整轮剩余估计（纳秒）：当前景剩余 + 尚未开始的景 × 每景总时长；未运行返回 0。
     * {@code (sceneCount-1-sceneIndex) * (warmup+measure) + max(0, (warmup+measure) -
     * sceneElapsed)} —— 当前景尚未搭建（elapsed 读 0）时整轮按满算。
     *
     * <p>The estimated remaining time of the whole round in nanoseconds: the current scene's
     * remainder plus every not-yet-started scene's full duration; 0 when not running.
     * {@code (sceneCount-1-sceneIndex) * (warmup+measure) + max(0, (warmup+measure) -
     * sceneElapsed)} — while the current scene is not built yet (elapsed reads 0) the whole
     * round counts at full length.</p>
     */
    public long remainingNs(long nowNs) {
        if (!running) return 0;
        long perScene = warmupNs + measureNs;
        long remainingScenes = scenes.size() - 1 - sceneIndex;
        // 用 sceneElapsedNs（未搭建的景读 0）而不是裸 elapsed：景切换后到下次搭建之间
        // 整景按满算 / use sceneElapsedNs (an unbuilt scene reads 0) instead of the raw
        // elapsed: between a scene transition and its build the whole scene counts as full.
        long thisSceneRemaining = Math.max(0, perScene - sceneElapsedNs(nowNs));
        return remainingScenes * perScene + thisSceneRemaining;
    }

    /** 当前景已过时长（含预热），纳秒；未运行或当前景尚未搭建返回 0。
     *  Elapsed time of the current scene in nanoseconds (warmup included); 0 when not running
     *  or before the current scene has been built. */
    public long sceneElapsedNs(long nowNs) {
        if (!running || !sceneStarted) return 0;
        return elapsedNs(nowNs);
    }

    /** 预热时长（纳秒）。 / The warmup duration in nanoseconds. */
    public long warmupNs() {
        return warmupNs;
    }

    /** 测量时长（纳秒）。 / The measurement duration in nanoseconds. */
    public long measureNs() {
        return measureNs;
    }

    /** 已完成景的结果（不可变快照，按完成顺序；新一轮 start 前可任意读）。
     *  Results of the completed scenes (an immutable snapshot in completion order; reads are
     *  safe until the next start). */
    public List<Result> results() {
        return List.copyOf(results);
    }

    /**
     * 结果导出为 TSV（剪贴板 / 日志共用）：首行固定表头，随后每景一行，字段用 {@code \t}
     * 分隔、行用 {@code \n} 连接、末尾无空行。小数一律用 {@link Locale#ROOT}（小数点）格式化
     * ——德语等以逗号为小数点的区域设置不会把 TSV 弄坏（zoom {@code %.2f}、fps {@code %.1f}、
     * ms {@code %.2f}）。
     *
     * <p>Exports the results as TSV (shared by the clipboard copy and the log dump): a fixed
     * header line, then one line per scene, {@code \t}-separated and {@code \n}-joined, with
     * no trailing blank line. Decimals are always formatted with {@link Locale#ROOT} (a dot),
     * so locales whose decimal separator is a comma cannot corrupt the TSV (zoom
     * {@code %.2f}, fps {@code %.1f}, ms {@code %.2f}).</p>
     *
     * @param results 结果列表（null 按空表处理，只出表头） / the result list (null behaves
     *                like an empty list: header only)
     * @return 表头 + 每景一行 / the header plus one line per scene
     */
    public static String toTsv(List<Result> results) {
        StringBuilder sb = new StringBuilder(TSV_HEADER);
        if (results == null) return sb.toString();
        for (Result r : results) {
            sb.append('\n');
            sb.append(String.format(Locale.ROOT,
                "%d\t%.2f\t%d\t%.1f\t%.2f\t%.2f\t%.2f\t%.2f\t%.2f",
                r.nodes(), r.zoom(), r.frames(), r.fps(), r.avgMs(), r.p95Ms(), r.maxMs(),
                r.canvasAvgMs(), r.canvasP95Ms()));
        }
        return sb.toString();
    }

    // ── 内部：场景收尾与统计物化 / internals: scene closing and statistics ───────────

    /**
     * 收尾当前景：物化 {@link Result}、清采样累加器；还有下一景则切过去待建，否则整轮结束
     * （running=false、finished=true，sceneIndex 停在最后一景）。
     * Closes the current scene: materialises its {@link Result} and clears the accumulators;
     * advances to the next pending scene when one remains, otherwise ends the round
     * (running=false, finished=true, sceneIndex stays on the last scene).
     */
    private void closeScene() {
        Scene scene = scenes.get(sceneIndex);
        results.add(buildResult(scene));
        frameSamples.clear();
        canvasSamples.clear();
        frameSumNs = 0;
        frameMaxNs = 0;
        canvasSumNs = 0;
        sceneStarted = false;
        pendingBuild = false;
        if (sceneIndex + 1 < scenes.size()) {
            sceneIndex++;
            pendingBuild = true;
        } else {
            running = false;
            finished = true;
        }
    }

    /** 单景物化：零样本时对应数值全 0（不做除零，避免 NaN）。
     *  Materialises one result; zero samples report zeros (no division, so no NaN). */
    private Result buildResult(Scene scene) {
        int frames = frameSamples.size();
        double avgFrameNs = frames == 0 ? 0 : (double) frameSumNs / frames;
        double fps = avgFrameNs > 0 ? 1e9 / avgFrameNs : 0;
        double avgMs = avgFrameNs / 1e6;
        double p95Ms = frames == 0 ? 0 : percentile95(frameSamples) / 1e6;
        double maxMs = frameMaxNs / 1e6;
        double canvasAvgMs =
            canvasSamples.isEmpty() ? 0 : (double) canvasSumNs / canvasSamples.size() / 1e6;
        double canvasP95Ms =
            canvasSamples.isEmpty() ? 0 : percentile95(canvasSamples) / 1e6;
        return new Result(scene.nodes(), scene.zoom(), frames, fps, avgMs, p95Ms, maxMs,
            canvasAvgMs, canvasP95Ms);
    }

    /** 最近秩法 p95：升序后取 {@code sorted[ceil(n*0.95)-1]}，夹到 [0, n-1]（调用方保证
     *  n &gt; 0）。 / Nearest-rank p95: the ascending {@code sorted[ceil(n*0.95)-1]}, clamped
     *  to [0, n-1] (n &gt; 0 guaranteed by the caller). */
    private static long percentile95(List<Long> samples) {
        int n = samples.size();
        long[] sorted = new long[n];
        for (int i = 0; i < n; i++) sorted[i] = samples.get(i);
        Arrays.sort(sorted);
        int idx = (int) Math.ceil(n * 0.95) - 1; // 最近秩 / nearest rank
        if (idx < 0) idx = 0;
        if (idx > n - 1) idx = n - 1;
        return sorted[idx];
    }

    /** 当前景已过时长（夹到 0：时钟回拨不让负数污染窗口判定）。
     *  Elapsed time of the current scene, clamped to 0 so a backwards clock cannot poison
     *  the window tests. */
    private long elapsedNs(long nowNs) {
        long d = nowNs - sceneStartNs;
        return d < 0 ? 0 : d;
    }
}
