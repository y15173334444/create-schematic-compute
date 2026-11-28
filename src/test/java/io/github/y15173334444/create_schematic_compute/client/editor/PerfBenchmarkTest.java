package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.editor.PerfBenchmark.Chapter;
import io.github.y15173334444.create_schematic_compute.client.editor.PerfBenchmark.Phase;
import io.github.y15173334444.create_schematic_compute.client.editor.PerfBenchmark.Rating;
import io.github.y15173334444.create_schematic_compute.client.editor.PerfBenchmark.Result;
import io.github.y15173334444.create_schematic_compute.client.editor.PerfBenchmark.Shot;
import io.github.y15173334444.create_schematic_compute.client.editor.PerfBenchmark.Summary;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link PerfBenchmark} 的纯逻辑单测（假时钟逐帧驱动，无需要 MC）：协议章节形状与总时长、
 * 完整一轮的状态机 / 建场请求 / 每段采样帧数 / summary、统计精度（avg / p95 最近秩 / max /
 * fps / p50 / p99 / 抖动 σ / 卡顿帧 / canvas / 1% low）、零样本不 NaN、取消与重跑、阶段读数
 * （phaseElapsed / remaining / cameraProgress / fadeAlpha）、实时 FPS 30 帧环与帧时间历史环、
 * HUD 帧率走势（46 × 250ms 桶 / 满格阶梯 / 滚动 / 无样本窗口跳过）、实时 1% low（480 帧环最差
 * 1% 的平均帧耗时取倒数）、评级分档边界、走势桶（等计数）、帧时间直方图、TSV 形状（16 列含
 * low1_fps / p50/p99/jitter/hitches）与 Locale、以及零 MC / 零系统时钟的源码锚。
 *
 * <p>Headless unit tests for the pure logic of {@link PerfBenchmark} (driven by a fake clock, no
 * MC needed): protocol shape and total duration, the full-round state machine / build requests /
 * per-chapter sample counts / summary, statistics precision (avg / nearest-rank p95 / max / fps /
 * canvas / 1% low), zero samples without NaN, cancel and rerun, phase readings (phaseElapsed /
 * remaining / cameraProgress / fadeAlpha), the 30-frame live-FPS ring and the frame-time history
 * ring, the HUD FPS trend (46 × 250ms buckets / full-scale ladder / rolling / empty-window skip),
 * the live 1% low (the reciprocal of the mean frame duration of the 480-ring's worst 1%), the
 * rating bands, the trend buckets (equal-count), the frame-time histogram, the TSV shape (16
 * columns including low1_fps / p50/p99/jitter/hitches) plus locale, and the zero-MC /
 * zero-system-clock source anchors.</p>
 */
class PerfBenchmarkTest {

    /** 默认预热 1.2s。 / Default warmup, 1.2s. */
    private static final long W = PerfBenchmark.DEFAULT_WARMUP_NS;
    /** 默认测量 8s。 / Default measure, 8s. */
    private static final long M = PerfBenchmark.DEFAULT_MEASURE_NS;
    /** 默认过渡 0.6s。 / Default transition, 0.6s. */
    private static final long T = PerfBenchmark.DEFAULT_TRANSITION_NS;
    /** 每章满时长 9.8s。 / Full per-chapter duration, 9.8s. */
    private static final long PER_CHAPTER = W + M + T;
    /** 协议整轮时长：4 × 9.8s − 末章不播的 0.6s = 38.6s。
     *  Protocol round: 4 × 9.8s − the unplayed trailing 0.6s = 38.6s. */
    private static final long PROTOCOL_NS = 4 * PER_CHAPTER - T;
    /** 假驱动器每帧 10ms。 / Fake driver step, 10ms per frame. */
    private static final long STEP_NS = 10_000_000L;
    /** 假帧耗时 ≈60fps。 / Fake frame time, ~60fps. */
    private static final long FRAME_NS = 16_666_667L;
    /** 假 canvas 耗时 3ms。 / Fake canvas cost, 3ms. */
    private static final long CANVAS_NS = 3_000_000L;
    /** 走势一格 250ms（核心公开常量）。 / One trend slot, 250ms (core public constant). */
    private static final long HIST_NS = PerfBenchmark.HIST_SAMPLE_NS;
    /** 「不会在测试中结束」的测量窗。 / A measure window that never closes in a test. */
    private static final long HUGE_MEASURE_NS = 1_000_000_000_000_000L;

    // ── 1. 协议 / 总时长 / 不可变 ─────────────────────────────────────────────────────

    @Test
    @DisplayName("协议章节：4 段顺序 / 节点 / 缩放端点精确 + 总时长 38.6s")
    void protocolChaptersShapeAndTotalDuration() {
        List<Chapter> chapters = PerfBenchmark.protocolChapters();
        assertEquals(4, chapters.size(), "the cinematic protocol has four shots");
        assertChapter(chapters.get(0), 0, Shot.CRUISE_NEAR, 256, 1.0f, 0.5f);
        assertChapter(chapters.get(1), 1, Shot.CRUISE_MID, 512, 0.5f, 1.0f);
        assertChapter(chapters.get(2), 2, Shot.OVERVIEW, 1024, 1.0f, 0.25f);
        assertChapter(chapters.get(3), 3, Shot.PULL_BACK, 1024, 0.25f, 1.0f);

        // 总时长推导：4 × (1.2 + 8 + 0.6) − 0.6 = 38.6s（末章 MEASURE 完即 finished，不播收尾
        // 过渡，约 40 秒目标）。 / 4 × 9.8 − 0.6 = 38.6s; the last chapter finishes right after
        // its measurement.
        assertEquals(9_800_000_000L, PER_CHAPTER, "1.2 + 8 + 0.6 = 9.8s per chapter");
        assertEquals(38_600_000_000L, PROTOCOL_NS, "4 × 9.8 − 0.6 = 38.6s per round");
        assertEquals(PROTOCOL_NS, 4 * (W + M + T) - T);

        // 默认实例：start 后 remainingNs 直接读出整轮总时长（UI 用它算全轮进度条）。
        // Default instance: right after start, remainingNs reads the full round duration.
        var bench = new PerfBenchmark();
        assertEquals(4, bench.chapterCount());
        bench.start(500);
        assertEquals(PROTOCOL_NS, bench.remainingNs(500),
            "remaining at start = 4 × 9.8s − 0.6s; the UI derives the global progress from it");

        assertThrows(UnsupportedOperationException.class, () -> chapters.clear(),
            "protocolChapters() must be an immutable snapshot");
    }

    // ── 2. start 前的只读面 / 安全空操作 ───────────────────────────────────────────────

    @Test
    @DisplayName("生命周期：start 前只读面与空操作")
    void preStartReadFaceAndNoOps() {
        var bench = new PerfBenchmark();
        assertFalse(bench.isRunning());
        assertFalse(bench.isFinished());
        assertFalse(bench.isAborted());
        assertEquals(-1, bench.chapterIndex(), "-1 means not started");
        assertNull(bench.currentChapter(), "no current chapter before start");
        assertNull(bench.phase(), "no phase before start");
        assertTrue(bench.results().isEmpty());
        assertEquals(0, bench.remainingNs(42));
        assertEquals(0, bench.phaseElapsedNs(42));
        assertEquals(0f, bench.cameraProgress(42), 0f);
        assertEquals(0f, bench.fadeAlpha(42), 0f);
        assertEquals(0, bench.liveFps(), 0);
        assertEquals(0, bench.liveLow1Fps(), 0, "no live 1% low before start");
        assertEquals(0, bench.fpsHistoryCount(), "no FPS-trend buckets before start");
        assertThrows(IndexOutOfBoundsException.class, () -> bench.fpsHistoryFps(0),
            "reading an empty FPS trend is out of range");
        assertNull(bench.takeChapterToBuild(42), "nothing to build before start");
        bench.frame(42, 10, 5); // 未运行：空操作 / no-op while not running
        assertTrue(bench.results().isEmpty());
        assertEquals(0, bench.fpsHistoryCount(), "a frame while not running feeds no bucket");

        Summary s = bench.summary();
        assertAll("empty summary is all zeros",
            () -> assertEquals(0, s.avgFps(), 0),
            () -> assertEquals(0, s.avgMs(), 0),
            () -> assertEquals(0, s.p95Ms(), 0),
            () -> assertEquals(0, s.maxMs(), 0),
            () -> assertEquals(0, s.low1Fps(), 0, "empty summary has no 1% low"),
            () -> assertEquals(0, s.worstChapterFps(), 0),
            () -> assertEquals(0, s.avgCanvasMs(), 0),
            () -> assertEquals(0, s.totalFrames()));
        assertThrows(UnsupportedOperationException.class, () -> bench.results().clear(),
            "results() is an immutable snapshot");
    }

    // ── 3. 完整一轮：阶段序列 / 建场请求 / 采样帧数 / Result / summary ─────────────────────

    @Test
    @DisplayName("完整一轮：WARMUP→MEASURE→TRANSITION×3 + 末段 MEASURE→finished")
    void fullRoundTimeline() {
        var bench = new PerfBenchmark();
        long start = 1_000_000_000L;
        bench.start(start);

        List<Integer> builds = new ArrayList<>();
        List<Phase> phases = new ArrayList<>();
        Phase lastPhase = null;
        long now = start;
        int guard = 0;
        while (bench.isRunning() && guard++ < 100_000) {
            Chapter build = bench.takeChapterToBuild(now);
            if (build != null) builds.add(build.index());
            Phase phase = bench.phase();
            if (phase != lastPhase) {
                phases.add(phase);
                lastPhase = phase;
            }
            bench.frame(now, FRAME_NS, CANVAS_NS);
            now += STEP_NS;
        }

        assertTrue(bench.isFinished(), "the round finishes after the last chapter's MEASURE");
        assertFalse(bench.isRunning());
        assertFalse(bench.isAborted());
        assertEquals(List.of(0, 1, 2, 3), builds,
            "exactly one build request per chapter, in playback order (the transition midpoint "
                + "re-arms the next build)");
        assertEquals(List.of(
            Phase.WARMUP, Phase.MEASURE, Phase.TRANSITION,
            Phase.WARMUP, Phase.MEASURE, Phase.TRANSITION,
            Phase.WARMUP, Phase.MEASURE, Phase.TRANSITION,
            Phase.WARMUP, Phase.MEASURE), phases,
            "WARMUP→MEASURE→TRANSITION per chapter; the last chapter has no trailing transition");
        assertEquals(Phase.MEASURE, bench.phase(), "the finishing phase is kept for evidence");
        assertEquals(3, bench.chapterIndex(), "a finished round stays on the last chapter");
        assertEquals(now - STEP_NS - start, PROTOCOL_NS,
            "the whole round is exactly 38.6s of injected clock");

        List<Result> results = bench.results();
        assertEquals(4, results.size(), "one result per chapter");
        List<Chapter> protocol = PerfBenchmark.protocolChapters();
        double expectedFps = 1e9 / (double) FRAME_NS;
        for (int i = 0; i < results.size(); i++) {
            Result r = results.get(i);
            Chapter c = protocol.get(i);
            assertEquals(c.shot(), r.shot(), "result keeps the chapter's shot");
            assertEquals(c.nodes(), r.nodes());
            assertEquals(c.zoomStart(), r.zoomStart(), 0f);
            assertEquals(c.zoomEnd(), r.zoomEnd(), 0f);
            // 每章 MEASURE 8s / 10ms 步长 → elapsed 10ms..7990ms 共 799 个采样帧；预热 / 过渡
            // 帧不进 Result，收尾跨界帧也不计入。 / 799 samples per chapter; warmup/transition
            // and the crossing frame are not sampled.
            assertEquals(799, r.frames(), "WARMUP/TRANSITION frames must not reach the Result");
            assertEquals(FRAME_NS / 1e6, r.avgMs(), 1e-9);
            assertEquals(expectedFps, r.fps(), 1e-9);
            // 全部样本等长 → 最差 1% 的均值 = 单帧耗时 → 1% low == fps。
            // All samples are identical → the worst 1% mean equals one sample → low1 == fps.
            assertEquals(expectedFps, r.low1Fps(), 1e-9,
                "with uniform frame times the 1% low equals the average FPS");
            assertEquals(FRAME_NS / 1e6, r.p95Ms(), 1e-9);
            assertEquals(FRAME_NS / 1e6, r.maxMs(), 1e-9);
            assertEquals(CANVAS_NS / 1e6, r.canvasAvgMs(), 1e-9);
            assertEquals(CANVAS_NS / 1e6, r.canvasP95Ms(), 1e-9);
            // 均匀样本 → p50/p99 与 avg 重合、σ = 0、无卡顿帧；走势桶铺满 24 桶且全是同一 FPS。
            // Uniform samples → p50/p99 coincide with the mean, σ = 0, no hitches; the trend
            // fills all 24 buckets with the same FPS.
            assertEquals(FRAME_NS / 1e6, r.p50Ms(), 1e-9);
            assertEquals(FRAME_NS / 1e6, r.p99Ms(), 1e-9);
            assertEquals(0.0, r.jitterMs(), 1e-9);
            assertEquals(0, r.hitches());
            assertEquals(PerfBenchmark.SPARK_BUCKETS, r.sparkFps().length);
            // 桶值是 float（约 7 位有效数字）——期望值先转 float 再比，容差放宽到 1e-4。
            // Bucket values are floats (~7 significant digits) — cast the expectation and widen
            // the tolerance to 1e-4.
            for (float v : r.sparkFps()) assertEquals((float) expectedFps, v, 1e-4f);
        }

        Summary summary = bench.summary();
        assertEquals(4 * 799, summary.totalFrames(),
            "global samples = measure-phase frames only (not the warmup/transition frames)");
        assertEquals(FRAME_NS / 1e6, summary.avgMs(), 1e-9);
        assertEquals(expectedFps, summary.avgFps(), 1e-9);
        assertEquals(FRAME_NS / 1e6, summary.p95Ms(), 1e-9);
        assertEquals(FRAME_NS / 1e6, summary.maxMs(), 1e-9);
        assertEquals(expectedFps, summary.low1Fps(), 1e-9,
            "the global 1% low uses the same worst-1%-mean definition");
        assertTrue(Double.isFinite(summary.low1Fps()), "the 1% low is never NaN");
        assertEquals(expectedFps, summary.worstChapterFps(), 1e-9,
            "worstChapterFps = min over the chapter FPS values");
        assertEquals(CANVAS_NS / 1e6, summary.avgCanvasMs(), 1e-9);
        assertEquals(CANVAS_NS / 1e6, summary.canvasP95Ms(), 1e-9);
        assertEquals(FRAME_NS / 1e6, summary.p50Ms(), 1e-9);
        assertEquals(FRAME_NS / 1e6, summary.p99Ms(), 1e-9);
        assertEquals(0.0, summary.jitterMs(), 1e-9);
        assertEquals(0, summary.hitches());
        // 1e9 / 16_666_667ns ≈ 59.9999988 —— 恰好压在 60 档之下 → 吃力档（边界敏感性本身也是
        // 一份钉子）。 / 1e9 / 16_666_667 ns ≈ 59.9999988 — just under the 60 band → STRAINED
        // (the boundary sensitivity is pinned here too).
        assertEquals(Rating.STRAINED, PerfBenchmark.rating(summary.low1Fps()),
            "~60fps uniform samples sit just under the 60 band → STRAINED");
        // 缓存：样本与结果不再变 → summary() 返回同一实例（完成态每帧读不重排）。
        // Cache: samples and results are frozen → summary() returns the same instance (the
        // finished page reads it every frame without re-sorting).
        assertSame(summary, bench.summary(), "the cached summary instance is reused");
        // 直方图：均匀样本全部落进末桶（maxNs 自身恒夹到末桶），计数和 = 全局样本数。
        // Histogram: uniform samples all land in the last bucket (the max always clamps there),
        // counts sum to the global sample count.
        int[] hist = bench.frameTimeHistogram(16);
        assertEquals(16, hist.length);
        int histSum = 0;
        for (int c : hist) histSum += c;
        assertEquals(4 * 799, histSum, "histogram counts sum to the global sample count");
        assertEquals(4 * 799, hist[15], "uniform samples all land in the last bucket");

        // HUD 帧率走势：一整轮 38.6s 落满 46 格并滚动；所有窗的平均帧耗时一致 → 每格 ≈ 当前 FPS。
        // The HUD FPS trend: a 38.6s round fills and rolls all 46 slots; every window's mean
        // duration matches → each slot reads the current FPS.
        assertEquals(PerfBenchmark.HIST_SLOTS, bench.fpsHistoryCount(),
            "the trend rolls at 46 slots");
        assertEquals(expectedFps, bench.fpsHistoryFps(0), 1e-9, "oldest trend slot reads the FPS");
        assertEquals(expectedFps, bench.fpsHistoryFps(PerfBenchmark.HIST_SLOTS - 1), 1e-9,
            "newest trend slot reads the FPS");
        assertThrows(IndexOutOfBoundsException.class,
            () -> bench.fpsHistoryFps(PerfBenchmark.HIST_SLOTS));

        // 完成后：剩余 / 阶段时钟归零，相机读数归零（相机只在运行中读）。
        // After finish: remaining/phase clock/readings are zero (the camera reads only while running).
        assertEquals(0, bench.remainingNs(now));
        assertEquals(0, bench.phaseElapsedNs(now));
        assertEquals(0f, bench.cameraProgress(now), 0f);
        assertEquals(0f, bench.fadeAlpha(now), 0f);
        assertEquals(0, bench.liveFps(), 0, "live FPS reports only while running");
        assertEquals(0, bench.liveLow1Fps(), 0, "live 1% low reports only while running");
        assertThrows(UnsupportedOperationException.class, () -> bench.results().clear());
    }

    // ── 4. 统计精度：avg / p95 最近秩 / max / fps / canvas / 1% low ───────────────────────

    @Test
    @DisplayName("统计精度：n=10 的 avg / p95 最近秩 / max / fps / canvas / 1% low 精确")
    void statisticsPrecisionTenSamples() {
        var bench = oneChapterBench(1_000); // 0 预热 + 1000ns 测量 / zero warmup, 1000ns measure
        bench.start(0);
        assertNotNull(bench.takeChapterToBuild(0));
        bench.frame(0, 0, -1); // WARMUP elapsed 0 >= 0 → MEASURE（本帧不采样）

        long[] frames = {
            16_000_000L, 17_000_000L, 18_000_000L, 19_000_000L, 20_000_000L,
            21_000_000L, 22_000_000L, 23_000_000L, 24_000_000L, 25_000_000L};
        long[] canvases = {
            1_000_000L, 2_000_000L, 3_000_000L, 4_000_000L, 5_000_000L,
            6_000_000L, 7_000_000L, 8_000_000L, 9_000_000L, 10_000_000L};
        for (int i = 0; i < frames.length; i++) bench.frame(i + 1L, frames[i], canvases[i]);
        bench.frame(1_000, 999_999, 999_999); // 跨界帧：收尾且不计入 / crossing frame, uncounted

        assertTrue(bench.isFinished());
        assertEquals(1, bench.results().size());
        Result r = bench.results().get(0);
        assertEquals(10, r.frames());
        long frameSum = 0;
        for (long v : frames) frameSum += v;
        double expectedAvgNs = (double) frameSum / frames.length;
        assertEquals(expectedAvgNs / 1e6, r.avgMs(), 1e-9);
        assertEquals(1e9 / expectedAvgNs, r.fps(), 1e-9);
        // n=10 → 最近秩 ceil(10×0.95)-1 = 9 → 最大样本 25ms（p95 与 max 在这里重合）。
        // n=10 → nearest rank index 9 → the largest sample (25ms).
        assertEquals(25.0, r.p95Ms(), 1e-9);
        assertEquals(25.0, r.maxMs(), 1e-9);
        // n=10 → 最差 ceil(10×1%)=1 帧 = 25ms → 1e9/25ms = 40 FPS。
        // n=10 → the worst ceil(10 × 1%) = 1 frame = 25ms → 40 FPS.
        assertEquals(40.0, r.low1Fps(), 1e-9, "the 1% low is the worst-1%-mean reciprocal");
        assertEquals(40.0, bench.summary().low1Fps(), 1e-9, "the global 1% low matches (one chapter)");
        assertTrue(r.low1Fps() <= r.fps() + 1e-9,
            "the worst-1%-mean duration is never below the average → low1 ≤ fps");
        assertEquals(5.5, r.canvasAvgMs(), 1e-9, "(1+..+10)/10 ms");
        assertEquals(10.0, r.canvasP95Ms(), 1e-9);
        // 抖动 σ = {16..25}ms 的总体标准差：Σd² = 82.5，σ = √8.25；p50 = 第 5 个样本 20ms →
        // 2×中位 = 40ms → 无卡顿帧。 / jitter σ = the population stddev of 16..25 ms: Σd² = 82.5,
        // σ = √8.25; p50 = the 5th sample 20ms → 2×median = 40ms → no hitches.
        assertEquals(Math.sqrt(8.25), r.jitterMs(), 1e-9);
        assertEquals(20.0, r.p50Ms(), 1e-9);
        assertEquals(0, r.hitches(), "no frame exceeds 2× the median (40ms)");
        assertTrue(Double.isFinite(r.fps()) && Double.isFinite(r.avgMs())
            && Double.isFinite(r.p95Ms()) && Double.isFinite(r.low1Fps())
            && Double.isFinite(r.canvasAvgMs()));
    }

    @Test
    @DisplayName("统计精度：n=20 的 p95 最近秩取第 19 个（非插值）")
    void statisticsNearestRankTwentySamples() {
        var bench = oneChapterBench(100);
        bench.start(0);
        assertNotNull(bench.takeChapterToBuild(0));
        bench.frame(0, 0, -1); // → MEASURE
        for (int i = 1; i <= 20; i++) bench.frame(i, i * 1_000_000L, -1);
        bench.frame(100, 5, 0); // 收尾 / closes

        Result r = bench.results().get(0);
        assertEquals(20, r.frames());
        assertEquals(10.5, r.avgMs(), 1e-9, "mean of 1..20 ms");
        // n=20 → ceil(19)-1 = 18 → 第 19 个样本（19ms），不是插值。
        // n=20 → index 18 → the 19th sample (19ms), no interpolation.
        assertEquals(19.0, r.p95Ms(), 1e-9);
        // n=20 → p50 = ceil(10)-1 = 9 → 第 10 个样本（10ms）；p99 = ceil(19.8)-1 = 19 → 20ms。
        // n=20 → p50 index 9 → the 10th sample (10ms); p99 index 19 → the 20th (20ms).
        assertEquals(10.0, r.p50Ms(), 1e-9);
        assertEquals(20.0, r.p99Ms(), 1e-9);
        // n=20 → 2×中位 = 20ms → 严格大于才计卡顿 → 0（20ms 不大于 20ms）。
        // n=20 → 2×median = 20ms → hitches need to be strictly over → 0 (20ms is not over 20ms).
        assertEquals(0, r.hitches(), "the boundary frame itself is not a hitch");
        assertEquals(20.0, r.maxMs(), 1e-9);
        // n=20 → 最差 ceil(0.2)=1 帧 = 20ms → 50 FPS。
        // n=20 → the worst ceil(0.2) = 1 frame = 20ms → 50 FPS.
        assertEquals(50.0, r.low1Fps(), 1e-9);
        assertEquals(0.0, r.canvasAvgMs(), 0, "no canvas sample → 0, not NaN");
        assertEquals(0.0, r.canvasP95Ms(), 0);
    }

    @Test
    @DisplayName("样本过滤：frameNs<=0 / canvasNs<0 不入样；零样本章全 0 不 NaN")
    void sampleFiltersAndZeroSampleChapter() {
        var bench = oneChapterBench(1_000);
        bench.start(0);
        assertNotNull(bench.takeChapterToBuild(0));
        bench.frame(0, 0, -1);          // WARMUP → MEASURE
        bench.frame(1, 0, 3_000_000);   // frameNs=0：无帧样本，canvas 有 / canvas only
        bench.frame(2, 4_000_000, -1);  // canvasNs<0：无 canvas 样本 / frame only
        bench.frame(1_000, 7, 7);       // 收尾 / closes
        Result r = bench.results().get(0);
        assertEquals(1, r.frames(), "frameNs <= 0 must not count");
        assertEquals(4_000_000.0 / 1e6, r.avgMs(), 1e-12);
        assertEquals(250.0, r.low1Fps(), 1e-12, "one 4ms sample → 1e9/4ms = 250 FPS");
        assertEquals(3_000_000.0 / 1e6, r.canvasAvgMs(), 1e-12,
            "canvasNs < 0 must not count");

        // 0 时长章节：measure 结束即收尾，零样本 → 全 0（不是 NaN）。
        // Zero-length chapters close immediately with zero samples → all zeros (no NaN).
        var empty = new PerfBenchmark(List.of(
            new Chapter(0, Shot.CRUISE_NEAR, 256, 1.0f, 0.5f),
            new Chapter(1, Shot.CRUISE_MID, 512, 0.5f, 1.0f)), 0, 0, 0);
        empty.start(0);
        assertNotNull(empty.takeChapterToBuild(0));
        empty.frame(0, 0, -1); // WARMUP → MEASURE
        empty.frame(0, 9, 9);  // MEASURE 收尾 → TRANSITION
        empty.frame(0, 9, 9);  // 过渡：换场 + 进入 WARMUP / swap and enter WARMUP
        empty.frame(0, 9, 9);  // WARMUP → MEASURE
        empty.frame(0, 9, 9);  // 收尾末章 → finished / closes the last chapter
        assertTrue(empty.isFinished());
        assertEquals(2, empty.results().size());
        for (Result z : empty.results()) {
            assertEquals(0, z.frames());
            assertAll("zero-sample result is all zeros",
                () -> assertEquals(0, z.fps(), 0),
                () -> assertEquals(0, z.low1Fps(), 0),
                () -> assertEquals(0, z.avgMs(), 0),
                () -> assertEquals(0, z.p50Ms(), 0),
                () -> assertEquals(0, z.p95Ms(), 0),
                () -> assertEquals(0, z.p99Ms(), 0),
                () -> assertEquals(0, z.maxMs(), 0),
                () -> assertEquals(0, z.jitterMs(), 0),
                () -> assertEquals(0, z.hitches()),
                () -> assertEquals(0, z.canvasAvgMs(), 0),
                () -> assertEquals(0, z.canvasP95Ms(), 0),
                () -> assertEquals(0, z.sparkFps().length, "no samples → no trend buckets"));
        }
        assertEquals(0, empty.summary().totalFrames());
        assertEquals(0, empty.summary().avgFps(), 0);
        assertEquals(0, empty.summary().low1Fps(), 0, "no samples → 1% low 0, not NaN");
        assertEquals(0, empty.summary().worstChapterFps(), 0);
        assertEquals(0, empty.summary().p50Ms(), 0);
        assertEquals(0, empty.summary().p99Ms(), 0);
        assertEquals(0, empty.summary().jitterMs(), 0);
        assertEquals(0, empty.summary().hitches(), 0);
        assertEquals(0, empty.summary().canvasP95Ms(), 0);
        assertFalse(PerfBenchmark.toTsv(empty.results()).contains("NaN"),
            "zero samples never leak NaN into the TSV");
    }

    // ── 5. 取消 / 重跑 ──────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("取消与重跑：cancel 清状态、重跑从第 0 章开始")
    void cancelAndRerun() {
        var bench = new PerfBenchmark();
        bench.start(0);
        assertEquals(0, bench.takeChapterToBuild(0).index());
        bench.frame(0, FRAME_NS, CANVAS_NS);          // WARMUP
        bench.frame(W, FRAME_NS, CANVAS_NS);          // W→M（本帧不采样）
        bench.frame(W + STEP_NS, FRAME_NS, CANVAS_NS); // MEASURE 采样 / sampled
        assertEquals(0, bench.results().size());

        bench.cancel();
        assertFalse(bench.isRunning());
        assertFalse(bench.isFinished());
        assertTrue(bench.isAborted());
        assertTrue(bench.results().isEmpty(), "cancel discards the partial results");
        assertEquals(0, bench.chapterIndex(), "chapterIndex keeps the interrupted chapter");
        assertNull(bench.takeChapterToBuild(W + STEP_NS), "an aborted round builds nothing");
        assertEquals(0, bench.remainingNs(W + STEP_NS));
        assertEquals(0, bench.phaseElapsedNs(W + STEP_NS));
        assertEquals(0, bench.liveFps(), 0, "cancel clears the live ring");
        assertEquals(0, bench.liveLow1Fps(), 0, "cancel clears the live 1% low");
        assertEquals(0, bench.fpsHistoryCount(), "cancel clears the FPS trend");
        assertThrows(IndexOutOfBoundsException.class, () -> bench.fpsHistoryFps(0));
        bench.frame(W + 2 * STEP_NS, FRAME_NS, CANVAS_NS); // no-op
        assertTrue(bench.results().isEmpty());
        assertEquals(0, bench.fpsHistoryCount(), "no trend sample accumulates while aborted");

        // 重跑：aborted 清掉、从第 0 章重新开始。 / Rerun: aborted clears, chapter 0 again.
        bench.start(10 * W);
        assertFalse(bench.isAborted());
        assertTrue(bench.isRunning());
        assertFalse(bench.isFinished());
        assertEquals(0, bench.chapterIndex());
        assertEquals(PROTOCOL_NS, bench.remainingNs(10 * W));
        assertEquals(0, bench.takeChapterToBuild(10 * W).index());
        assertEquals(0, bench.fpsHistoryCount(), "a restart starts the trend over");

        // 未 start 也可 cancel（变为「已中止」，下次 start 照常）。
        // Cancelling before any start is allowed and cleared by the next start.
        var fresh = new PerfBenchmark();
        fresh.cancel();
        assertTrue(fresh.isAborted());
        assertFalse(fresh.isRunning());
        assertEquals(-1, fresh.chapterIndex());
        fresh.start(0);
        assertFalse(fresh.isAborted());
        assertTrue(fresh.isRunning());
        assertFalse(fresh.summary().toString().contains("NaN"),
            "summary stays NaN-free after a pre-start cancel");
    }

    // ── 6. 阶段读数：phaseElapsed / remaining / cameraProgress / fadeAlpha ──────────────

    @Test
    @DisplayName("阶段读数：过渡中点 fade=1、中点前 cameraProgress=1 / 中点后=0、remaining 连续")
    void phaseReadingsAtKeyMoments() {
        Chapter a = new Chapter(0, Shot.CRUISE_NEAR, 256, 1.0f, 0.5f);
        Chapter b = new Chapter(1, Shot.CRUISE_MID, 512, 0.5f, 1.0f);
        // 每章 100 + 200 + 50 = 350；整轮 2×350−50 = 650。 / 350 per chapter, 650 per round.
        var bench = new PerfBenchmark(List.of(a, b), 100, 200, 50);
        bench.start(0);
        assertEquals(Phase.WARMUP, bench.phase());
        assertEquals(0, bench.chapterIndex());
        assertEquals(a, bench.currentChapter());
        assertFalse(bench.transitionSwapped(), "no swap outside the transition");
        assertEquals(650, bench.remainingNs(0));
        assertEquals(0, bench.phaseElapsedNs(0));
        assertEquals(0f, bench.cameraProgress(0), 0f);
        assertEquals(0f, bench.fadeAlpha(0), 0f);
        assertEquals(a, bench.takeChapterToBuild(0));
        assertNull(bench.takeChapterToBuild(0), "the build request clears the pending flag");

        bench.frame(100, 10, 5); // WARMUP elapsed 100 → MEASURE
        assertEquals(Phase.MEASURE, bench.phase());
        assertEquals(0, bench.phaseElapsedNs(100));
        assertEquals(100 / 300f, bench.cameraProgress(100), 1e-6f,
            "MEASURE progress = (warmup + elapsed) / (warmup + measure)");
        assertEquals(550, bench.remainingNs(100), "650 − (0 warmup-offset + 100 consumed)");

        bench.frame(310, 10, 5); // MEASURE elapsed 210 >= 200 → 收尾 → TRANSITION
        assertEquals(1, bench.results().size());
        assertEquals(Phase.TRANSITION, bench.phase());
        assertEquals(0, bench.chapterIndex(), "before the midpoint the index still names the "
            + "completed chapter");
        assertFalse(bench.transitionSwapped(), "not swapped yet in the first transition half");
        assertEquals(350, bench.remainingNs(310), "650 − (100 + 200 + 0)");
        assertEquals(1f, bench.cameraProgress(310), 0f,
            "before the midpoint the camera is frozen at the old chapter's end");
        assertEquals(0f, bench.fadeAlpha(310), 0f);
        assertNull(bench.takeChapterToBuild(310), "no build in the first half of the transition");

        bench.frame(335, 10, 5); // 过渡 elapsed 25 = 中点 → 换场 / midpoint swap
        assertEquals(1, bench.chapterIndex(), "after the midpoint the index points at the next "
            + "chapter");
        assertTrue(bench.transitionSwapped(), "the midpoint marks the swap");
        assertEquals(b, bench.currentChapter());
        assertEquals(b, bench.takeChapterToBuild(335), "the midpoint re-arms the next build");
        assertEquals(1f, bench.fadeAlpha(335), 1e-6f, "the midpoint is fully black");
        assertEquals(0f, bench.cameraProgress(335), 0f,
            "after the swap progress resets to 0 so the next chapter's start camera applies");
        // B1 交接：换场帧上 currentChapter + cameraProgress 已直接给出新章起点相机（全黑处就位）。
        // B1 hand-off: on the swap frame, currentChapter + cameraProgress already give the new
        // chapter's start camera (in place while still fully black).
        assertEquals(b.zoomStart(),
            PerfCameraPath.zoomAt(bench.currentChapter(), bench.cameraProgress(335)), 0f,
            "the new chapter's start zoom is in place before the fade-in begins");
        assertEquals(PerfCameraPath.panAt(bench.currentChapter(), 0f)[0],
            PerfCameraPath.panAt(bench.currentChapter(), bench.cameraProgress(335))[0], 0f,
            "the pan is continuous at the swap frame (progress 0 is the chapter start)");
        assertEquals(0.52f, bench.fadeAlpha(347), 1e-6f, "second half fades back in");

        bench.frame(360, 10, 5); // 过渡 elapsed 50 → 下一章 WARMUP
        assertEquals(Phase.WARMUP, bench.phase());
        assertFalse(bench.transitionSwapped(), "the swap flag clears once the transition ends");
        assertEquals(0, bench.phaseElapsedNs(360));
        assertEquals(0f, bench.fadeAlpha(360), 0f);
        assertEquals(0f, bench.cameraProgress(360), 0f,
            "WARMUP starts at p=0, continuous with the post-swap camera");
        assertEquals(300, bench.remainingNs(360), "650 − 350 (the completed chapter)");

        bench.frame(460, 10, 5); // WARMUP 100 → MEASURE
        assertEquals(Phase.MEASURE, bench.phase());
        assertEquals(100 / 300f, bench.cameraProgress(460), 1e-6f,
            "MEASURE progress restarts from the warmup share at the boundary");
        bench.frame(660, 10, 5); // MEASURE 200 → 末章收尾 / closes the last chapter
        assertTrue(bench.isFinished());
        assertFalse(bench.transitionSwapped());
        assertEquals(2, bench.results().size());
        assertEquals(0, bench.remainingNs(660));
    }

    @Test
    @DisplayName("B1 换场相机交接：中点前冻结旧章终点、中点后直接给新章起点（全黑处就位）")
    void transitionSwapHandsTheCameraToTheNextChapter() {
        Chapter a = new Chapter(0, Shot.CRUISE_NEAR, 256, 1.0f, 0.5f);
        Chapter b = new Chapter(1, Shot.CRUISE_MID, 512, 0.5f, 1.0f);
        var bench = new PerfBenchmark(List.of(a, b), 100, 200, 100);
        bench.start(0);
        assertEquals(a, bench.takeChapterToBuild(0));
        bench.frame(100, 10, 5);  // W→M
        bench.frame(300, 10, 5);  // MEASURE 结束 → TRANSITION（中点 = 50ns）
        assertEquals(Phase.TRANSITION, bench.phase());
        assertFalse(bench.transitionSwapped());
        assertEquals(1f, bench.cameraProgress(300), 0f,
            "before the swap the camera stays at the old chapter's end");
        assertEquals(a.zoomEnd(), PerfCameraPath.zoomAt(bench.currentChapter(), 1f), 0f);

        bench.frame(350, 10, 5); // 过渡 elapsed 50 = 中点 → 换场 / swap
        assertTrue(bench.transitionSwapped());
        assertEquals(b, bench.currentChapter());
        assertEquals(1f, bench.fadeAlpha(350), 1e-6f, "the swap happens while fully black");
        assertEquals(0f, bench.cameraProgress(350), 0f);
        assertEquals(b.zoomStart(),
            PerfCameraPath.zoomAt(bench.currentChapter(), bench.cameraProgress(350)), 0f,
            "the new chapter's start camera is in place on the swap frame");

        bench.frame(400, 10, 5); // 过渡结束 → 新章 WARMUP
        assertEquals(Phase.WARMUP, bench.phase());
        assertFalse(bench.transitionSwapped());
        assertEquals(0f, bench.cameraProgress(400), 0f,
            "the WARMUP first frame is continuous with the post-swap camera");
        bench.frame(425, 10, 5); // WARMUP elapsed 25
        assertEquals(25 / 300f, bench.cameraProgress(425), 1e-6f,
            "the camera then advances smoothly from the new chapter's start");
    }

    // ── 7. 实时 FPS 30 帧环 ────────────────────────────────────────────────────────────

    @Test
    @DisplayName("liveFps：最近 30 帧平均 / 无样本 0 / 未运行 0")
    void liveFpsWindow() {
        var bench = new PerfBenchmark(List.of(
            new Chapter(0, Shot.OVERVIEW, 1024, 1.0f, 0.25f)), 0, 10_000_000_000L, 0);
        bench.start(0);
        assertEquals(0, bench.liveFps(), 0, "no samples yet");
        assertNotNull(bench.takeChapterToBuild(0));
        bench.frame(0, 0, -1); // W→M，frameNs=0 不入环 / frameNs=0 does not enter the ring
        assertEquals(0, bench.liveFps(), 0);

        for (int i = 1; i <= 35; i++) {
            bench.frame(i, i * 1_000_000L, -1); // 1ms..35ms
        }
        double expectedMean = 0;
        for (int i = 6; i <= 35; i++) expectedMean += i * 1_000_000.0; // 最近 30 帧 / last 30
        expectedMean /= 30;
        assertEquals(1e9 / expectedMean, bench.liveFps(), 1e-9,
            "the ring keeps only the last 30 frame samples");

        bench.frame(10_000_000_000L, 10, 0); // 收尾 / closes
        assertTrue(bench.isFinished());
        assertEquals(0, bench.liveFps(), 0, "live FPS is a running-only reading");
    }

    // ── 8. TSV / Locale ────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("toTsv：16 列表头（含 low1_fps / p50/p99/jitter/hitches）+ 每章一行 + 末行无空行 + Locale.ROOT")
    void tsvShapeAndRootLocale() {
        List<Result> results = List.of(
            new Result(Shot.CRUISE_NEAR, 256, 1.0f, 0.5f, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
                new float[0]),
            new Result(Shot.OVERVIEW, 1024, 1.0f, 0.25f, 120, 58.3, 42.7, 17.171, 16.2, 21.403,
                27.9, 30.0, 3.45, 7, 12.35, 14.5, new float[] {55.5f, 60.0f}));
        String tsv = PerfBenchmark.toTsv(results);
        String[] lines = tsv.split("\n", -1);
        assertEquals(3, lines.length, "header + one line per chapter, no trailing blank line");
        assertEquals("shot\tnodes\tzoom_start\tzoom_end\tframes\tfps\tlow1_fps\tavg_ms\tp50_ms\t"
            + "p95_ms\tp99_ms\tmax_ms\tjitter_ms\thitches\tcanvas_avg_ms\tcanvas_p95_ms", lines[0]);
        assertEquals("CRUISE_NEAR\t256\t1.00\t0.50\t0\t0.0\t0.0\t0.00\t0.00\t0.00\t0.00\t0.00\t"
            + "0.00\t0\t0.00\t0.00", lines[1]);
        assertEquals("OVERVIEW\t1024\t1.00\t0.25\t120\t58.3\t42.7\t17.17\t16.20\t21.40\t27.90\t"
            + "30.00\t3.45\t7\t12.35\t14.50", lines[2]);
        for (String line : lines) {
            assertEquals(16, line.split("\t", -1).length,
                "every TSV line has exactly 16 columns: " + line);
        }
        assertTrue(lines[0].contains("\tlow1_fps\t"), "the header has low1_fps right after fps");
        assertFalse(tsv.endsWith("\n"), "no trailing newline");
        assertEquals(lines[0], PerfBenchmark.toTsv(List.of()), "an empty list prints the header");
        assertEquals(lines[0], PerfBenchmark.toTsv(null), "null behaves like an empty list");
        assertFalse(tsv.contains("55.5"),
            "the spark trend buckets stay out of the TSV (GUI-only shape)");

        // Locale.ROOT：德语默认区域也不得把小数点变成逗号。
        // Locale.ROOT: a German default locale must not turn dots into commas.
        Locale previous = Locale.getDefault();
        try {
            Locale.setDefault(Locale.GERMANY);
            String german = PerfBenchmark.toTsv(results);
            assertTrue(german.contains("\t1.00\t"), "zoom keeps a dot decimal separator");
            assertFalse(german.contains("\t1,00\t"), "no comma formatting leaks in");
            assertTrue(german.contains("\t42.7\t"), "the 1% low keeps a dot decimal separator");
        } finally {
            Locale.setDefault(previous);
        }
    }

    // ── 8a. 评级 / 抖动与卡顿帧 / 走势桶 / 帧时间直方图 ────────────────────────────────

    @Test
    @DisplayName("评级：全局 1% low 分档边界（≥144 极佳 / ≥120 优秀 / ≥60 流畅 / ≥30 吃力）")
    void ratingBandsAndBoundaries() {
        assertEquals(Rating.EXCELLENT, PerfBenchmark.rating(144.0), "the 144 boundary is inclusive");
        assertEquals(Rating.EXCELLENT, PerfBenchmark.rating(300.0));
        assertEquals(Rating.GREAT, PerfBenchmark.rating(143.9), "just under 144 drops a band");
        assertEquals(Rating.GREAT, PerfBenchmark.rating(120.0));
        assertEquals(Rating.GOOD, PerfBenchmark.rating(119.9));
        assertEquals(Rating.GOOD, PerfBenchmark.rating(60.0));
        assertEquals(Rating.STRAINED, PerfBenchmark.rating(59.9));
        assertEquals(Rating.STRAINED, PerfBenchmark.rating(30.0));
        assertEquals(Rating.POOR, PerfBenchmark.rating(29.9));
        assertEquals(Rating.POOR, PerfBenchmark.rating(0.0), "no samples read the worst band");
        assertEquals(Rating.POOR, PerfBenchmark.rating(-1.0), "non-positive reads the worst band");
    }

    @Test
    @DisplayName("抖动 σ 与卡顿帧：{4,4,4,20}ms → σ=√48、卡顿帧 1（>2×中位 4ms）")
    void jitterSigmaAndHitchCount() {
        var bench = oneChapterBench(100);
        bench.start(0);
        assertNotNull(bench.takeChapterToBuild(0));
        bench.frame(0, 0, -1); // → MEASURE
        bench.frame(1, 4_000_000L, -1);
        bench.frame(2, 4_000_000L, -1);
        bench.frame(3, 4_000_000L, -1);
        bench.frame(4, 20_000_000L, -1);
        bench.frame(100, 5, 0); // 收尾 / closes
        Result r = bench.results().get(0);
        assertEquals(4, r.frames());
        assertEquals(8.0, r.avgMs(), 1e-9, "mean of {4,4,4,20} ms");
        // n=4 → p50 = ceil(2)-1 = 1 → 4ms；2×中位 = 8ms → 只有 20ms 一帧越线（机器自适应
        // 阈值：4ms 中位的快机按 8ms 抓尖刺，而不是绝对 25ms 全段误判）。
        // n=4 → p50 index 1 → 4ms; 2×median = 8ms → only the 20ms frame crosses (the
        // machine-adaptive threshold: a 4ms-median machine catches spikes at 8ms, not an
        // absolute 25 ms rule).
        assertEquals(4.0, r.p50Ms(), 1e-9);
        assertEquals(1, r.hitches(), "one hitch: 20ms > 2×4ms");
        assertEquals(Math.sqrt(48.0), r.jitterMs(), 1e-9,
            "σ = sqrt(((4−8)²×3 + (20−8)²)/4) = sqrt(48)");
    }

    @Test
    @DisplayName("走势桶：等计数切桶、桶数 = min(24, frames)、零样本空数组（纯函数直测）")
    void trendBucketShape() {
        // 纯函数：48 帧 × 10ms 均匀 → 24 桶、每桶 FPS 100。 / Pure: 48 uniform 10ms frames →
        // 24 buckets of 100 FPS each.
        List<Long> uniform = new ArrayList<>();
        for (int i = 0; i < 48; i++) uniform.add(10_000_000L);
        float[] spark = PerfBenchmark.trendBuckets(uniform, PerfBenchmark.SPARK_BUCKETS);
        assertEquals(PerfBenchmark.SPARK_BUCKETS, spark.length);
        for (float v : spark) assertEquals(100.0f, v, 1e-6f, "uniform frames → 100 FPS per bucket");

        // 桶数随帧数收缩：10 帧 → 10 桶（等计数每桶一帧）。 / The bucket count shrinks to the
        // frame count: 10 frames → 10 one-frame buckets.
        List<Long> ten = new ArrayList<>();
        for (int i = 0; i < 10; i++) ten.add(5_000_000L);
        float[] small = PerfBenchmark.trendBuckets(ten, PerfBenchmark.SPARK_BUCKETS);
        assertEquals(10, small.length, "bucket count shrinks to the frame count");
        for (float v : small) assertEquals(200.0f, v, 1e-6f);

        // 形状保真：慢半段与快半段在对应桶里可见（前 24 帧 5ms / 后 24 帧 20ms）。
        // Shape fidelity: the slow and fast halves read in their own buckets (24×5ms then 24×20ms).
        List<Long> shaped = new ArrayList<>();
        for (int i = 0; i < 24; i++) shaped.add(5_000_000L);
        for (int i = 0; i < 24; i++) shaped.add(20_000_000L);
        float[] mixed = PerfBenchmark.trendBuckets(shaped, PerfBenchmark.SPARK_BUCKETS);
        assertEquals(200.0f, mixed[0], 1e-6f, "the fast half leads");
        assertEquals(50.0f, mixed[PerfBenchmark.SPARK_BUCKETS - 1], 1e-6f, "the slow half trails");

        assertEquals(0, PerfBenchmark.trendBuckets(List.of(), PerfBenchmark.SPARK_BUCKETS).length,
            "no samples → no buckets");
        assertEquals(0, PerfBenchmark.trendBuckets(uniform, 0).length,
            "a non-positive bucket cap → no buckets");
    }

    @Test
    @DisplayName("帧时间直方图：线性 0→maxNs、计数和 = 样本数、最大样本落末桶、空样本全 0")
    void frameTimeHistogramBuckets() {
        // 16 桶、maxNs = 16ms：桶 b 收 [b·max, (b+1)·max)（左闭右开）——用每桶中心（b+0.5）ms
        // 采样，每桶恰一帧。 / 16 buckets over a 16ms max: bucket b collects
        // [b·max, (b+1)·max) (half-open) — sample each bucket's centre ((b+0.5) ms) so every
        // bucket holds exactly one frame.
        List<Long> ramp = new ArrayList<>();
        for (int i = 0; i < 16; i++) ramp.add(i * 1_000_000L + 500_000L);
        int[] hist = PerfBenchmark.frameTimeHistogram(ramp, 16);
        assertEquals(16, hist.length);
        int sum = 0;
        for (int c : hist) sum += c;
        assertEquals(16, sum, "counts sum to the sample count");
        for (int c : hist) assertEquals(1, c, "one sample per bucket at the bucket centres");

        // 最大样本恒落末桶（越界夹取），最小样本落首桶。 / The largest sample always lands in
        // the last bucket (clamped), the smallest in the first.
        int[] two = PerfBenchmark.frameTimeHistogram(List.of(1_000_000L, 32_000_000L), 16);
        assertEquals(1, two[0], "the 1ms sample lands in the first bucket");
        assertEquals(1, two[15], "the 32ms max lands in the last bucket");

        // 空样本 → 全 0 计数（UI 只画轴）；桶数 ≤0 → 空数组。 / No samples → all-zero counts
        // (axis only); a non-positive bucket count → an empty array.
        int[] empty = PerfBenchmark.frameTimeHistogram(List.of(), 16);
        assertEquals(16, empty.length);
        for (int c : empty) assertEquals(0, c);
        assertEquals(0, PerfBenchmark.frameTimeHistogram(ramp, 0).length);
    }

    // ── 8b. 实时帧时间历史环（HUD 小曲线 / 实时 1% low 数据源） ──────────────────────────

    @Test
    @DisplayName("帧时间历史环：480 滚动窗口、oldest→newest 顺序、越界抛错、cancel 清空")
    void frameHistoryRingRollsAndResets() {
        var bench = new PerfBenchmark();
        bench.start(0);
        assertEquals(0, bench.frameHistoryCount(), "no history before the first frame");
        assertThrows(IndexOutOfBoundsException.class, () -> bench.frameHistoryNs(0),
            "reading an empty history is out of range");
        assertNotNull(bench.takeChapterToBuild(0));

        long t = 0;
        for (int i = 0; i < 500; i++) {
            t += STEP_NS;
            // 让每个样本可区分：1_000_000 + i。 / Distinguishable samples: 1_000_000 + i.
            bench.frame(t, 1_000_000L + i, CANVAS_NS);
        }
        assertEquals(480, bench.frameHistoryCount(), "the rolling window caps at 480");
        assertEquals(1_000_020L, bench.frameHistoryNs(0),
            "oldest = frame 20 (500 fed − 480 kept)");
        assertEquals(1_000_499L, bench.frameHistoryNs(479), "newest = the last fed sample");
        assertThrows(IndexOutOfBoundsException.class, () -> bench.frameHistoryNs(480));

        bench.cancel();
        assertEquals(0, bench.frameHistoryCount(), "cancel clears the live history ring");
    }

    // ── 8c. 实时 1% low ────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("liveLow1Fps：样本 <2 为 0；单帧最差；480 环只取最差 5 帧（滚动淘汰）")
    void liveLow1FpsUsesWorstOnePercent() {
        var bench = oneChapterBench(HUGE_MEASURE_NS);
        bench.start(0);
        assertNotNull(bench.takeChapterToBuild(0));
        bench.frame(0, 0, -1); // W→M（本帧无样本）
        assertEquals(0, bench.liveLow1Fps(), 0, "no samples → 0");

        bench.frame(1, 5_000_000L, -1);
        assertEquals(0, bench.liveLow1Fps(), 0, "a single sample (< 2) reports 0");
        bench.frame(2, 50_000_000L, -1);
        // n=2 → 最差 max(1, ceil(2×1%)) = 1 帧 = 50ms → 20 FPS。
        // n=2 → the worst max(1, ceil(2 × 1%)) = 1 frame = 50ms → 20 FPS.
        assertEquals(20.0, bench.liveLow1Fps(), 1e-9);

        // 喂满 480 帧：475 帧 5ms + 5 帧 20/30/40/50/60ms（均为最差，n=480 → ceil(4.8)=5）。
        // Fill the 480 ring: 475 × 5ms + 5 × 20/30/40/50/60ms (all worst; n=480 → ceil(4.8)=5).
        var ring = oneChapterBench(HUGE_MEASURE_NS);
        ring.start(0);
        assertNotNull(ring.takeChapterToBuild(0));
        ring.frame(0, 0, -1);
        long now = 0;
        long[] worst = {20_000_000L, 30_000_000L, 40_000_000L, 50_000_000L, 60_000_000L};
        for (int i = 0; i < 475; i++) {
            now += STEP_NS;
            ring.frame(now, 5_000_000L, -1);
        }
        for (long w : worst) {
            now += STEP_NS;
            ring.frame(now, w, -1);
        }
        assertEquals(480, ring.frameHistoryCount(), "the live 1% low reads the 480-frame ring");
        double worstMeanNs = (20 + 30 + 40 + 50 + 60) / 5.0 * 1e6; // 40ms
        assertEquals(1e9 / worstMeanNs, ring.liveLow1Fps(), 1e-9,
            "n=480 keeps only the 5 worst frames and inverts their MEAN duration");

        // 再进一帧 100ms：环滚动淘汰最旧的 5ms 一帧 → 最差 5 帧变为 100/60/50/40/30。
        // One more 100ms frame: the ring drops the oldest 5ms sample → worst five become
        // 100/60/50/40/30.
        now += STEP_NS;
        ring.frame(now, 100_000_000L, -1);
        double rolledMeanNs = (100 + 60 + 50 + 40 + 30) / 5.0 * 1e6; // 56ms
        assertEquals(1e9 / rolledMeanNs, ring.liveLow1Fps(), 1e-9,
            "the live 1% low rolls with the 480-frame ring");

        bench.frame(HUGE_MEASURE_NS, 10, -1); // 收尾 / closes
        assertTrue(bench.isFinished());
        assertEquals(0, bench.liveLow1Fps(), 0, "the live 1% low is a running-only reading");

        // n=100：99 × 5ms + 1 × 50ms → 最差 1 帧 → 20 FPS。
        // n=100: 99 × 5ms + 1 × 50ms → the worst 1 frame → 20 FPS.
        var hundred = oneChapterBench(HUGE_MEASURE_NS);
        hundred.start(0);
        assertNotNull(hundred.takeChapterToBuild(0));
        hundred.frame(0, 0, -1);
        long t = 0;
        for (int i = 0; i < 99; i++) {
            t += STEP_NS;
            hundred.frame(t, 5_000_000L, -1);
        }
        t += STEP_NS;
        hundred.frame(t, 50_000_000L, -1);
        assertEquals(20.0, hundred.liveLow1Fps(), 1e-9,
            "ceil(100 × 1%) = 1 worst frame, not a fuzzy 2");
    }

    // ── 8d. 逐章 / 整轮 1% low 精度 ─────────────────────────────────────────────────────

    @Test
    @DisplayName("Result / Summary 1% low：100 帧 99×5ms+1×50ms → 20 FPS；n=200 取最差 2 帧均值")
    void resultAndSummaryLow1Precision() {
        var bench = oneChapterBench(HUGE_MEASURE_NS);
        bench.start(0);
        assertNotNull(bench.takeChapterToBuild(0));
        bench.frame(0, 0, -1); // → MEASURE
        long t = 0;
        for (int i = 0; i < 99; i++) {
            t += STEP_NS;
            bench.frame(t, 5_000_000L, -1);
        }
        t += STEP_NS;
        bench.frame(t, 50_000_000L, -1);
        bench.frame(HUGE_MEASURE_NS, 0, -1); // 收尾 / closes

        Result r = bench.results().get(0);
        assertEquals(100, r.frames());
        assertEquals(20.0, r.low1Fps(), 1e-9,
            "100 samples → the single worst frame (50ms) → 1e9/50ms = 20 FPS");
        double expectedAvgNs = (99 * 5_000_000.0 + 50_000_000.0) / 100;
        assertEquals(1e9 / expectedAvgNs, r.fps(), 1e-9);
        assertTrue(r.low1Fps() < r.fps(), "one outlier frame drags the 1% low below the average");
        assertEquals(20.0, bench.summary().low1Fps(), 1e-9,
            "the global 1% low uses all measure samples the same way");

        // n=200：198 × 5ms + 2 帧 {20ms, 60ms} → 最差 ceil(2%)=2 帧的均值 40ms → 25 FPS。
        // n=200: 198 × 5ms + {20ms, 60ms} → the worst ceil(2%) = 2 frames, mean 40ms → 25 FPS.
        var twoHundred = oneChapterBench(HUGE_MEASURE_NS);
        twoHundred.start(0);
        assertNotNull(twoHundred.takeChapterToBuild(0));
        twoHundred.frame(0, 0, -1);
        long t2 = 0;
        for (int i = 0; i < 198; i++) {
            t2 += STEP_NS;
            twoHundred.frame(t2, 5_000_000L, -1);
        }
        t2 += STEP_NS;
        twoHundred.frame(t2, 20_000_000L, -1);
        t2 += STEP_NS;
        twoHundred.frame(t2, 60_000_000L, -1);
        twoHundred.frame(HUGE_MEASURE_NS, 0, -1);
        Result r200 = twoHundred.results().get(0);
        assertEquals(200, r200.frames());
        assertEquals(25.0, r200.low1Fps(), 1e-9,
            "n=200 → worst ceil(2%) = 2 frames, mean duration 40ms → 25 FPS");
        assertTrue(Double.isFinite(r200.low1Fps()));
    }

    // ── 8e. HUD 帧率走势桶 ──────────────────────────────────────────────────────────────

    @Test
    @DisplayName("帧率走势桶：10ms 假帧跨 3 个 250ms 窗口 → 3 格、每格 100 FPS、oldest→newest")
    void fpsHistoryBucketsLandInOrder() {
        var bench = oneChapterBench(HUGE_MEASURE_NS);
        bench.start(0);
        assertNotNull(bench.takeChapterToBuild(0));
        bench.frame(0, 0, -1); // → MEASURE
        assertEquals(0, bench.fpsHistoryCount(), "no slot before a full 250ms window elapses");

        for (int i = 1; i <= 76; i++) {
            bench.frame(i * STEP_NS, STEP_NS, -1); // 10ms..760ms
        }
        // 落格时刻：250ms（10..240ms 的 24 帧）、500ms（250..490ms）、750ms（500..740ms）。
        // Slots land at 250ms (the 24 frames from 10..240ms), 500ms and 750ms.
        assertEquals(3, bench.fpsHistoryCount(), "three full windows → three landed slots");
        assertEquals(100.0, bench.fpsHistoryFps(0), 1e-9, "oldest slot = 250ms window mean");
        assertEquals(100.0, bench.fpsHistoryFps(1), 1e-9);
        assertEquals(100.0, bench.fpsHistoryFps(2), 1e-9, "newest slot = 750ms window mean");
        assertThrows(IndexOutOfBoundsException.class, () -> bench.fpsHistoryFps(3));
        assertTrue(Double.isFinite(bench.fpsHistoryFps(0)));
    }

    @Test
    @DisplayName("帧率走势桶：46 格滚动（每格 FPS 不同 → 顺序与淘汰可判定）")
    void fpsHistoryRollsAtFortySixSlots() {
        var bench = oneChapterBench(HUGE_MEASURE_NS);
        bench.start(0);
        assertNotNull(bench.takeChapterToBuild(0));
        bench.frame(0, 0, -1);
        // 让第 k 个窗口的样本帧耗时 = (k+1)ms（窗口 k 的 now ∈ [k*250ms, (k+1)*250ms)）：
        // frameNs = (now / HIST_SAMPLE_NS + 1) ms → 每格 FPS = 1000 / (k+1)。
        // Window k's samples get a (k+1)ms duration → slot k reads 1000/(k+1) FPS.
        for (int i = 1; i <= 1200; i++) {
            long at = i * STEP_NS;
            long frameNs = (at / HIST_NS + 1) * 1_000_000L;
            bench.frame(at, frameNs, -1);
        }
        // 1200 帧 = 12s → 落了 48 格（0..47），cap 46 淘汰最旧 2 格（0、1）。
        // 1200 frames = 12s → 48 slots land (0..47); the 46-slot cap drops the two oldest.
        assertEquals(PerfBenchmark.HIST_SLOTS, bench.fpsHistoryCount(),
            "the trend caps and rolls at HIST_SLOTS");
        assertEquals(1000.0 / 3.0, bench.fpsHistoryFps(0), 1e-9,
            "oldest kept slot = window 2 → (k+1) = 3ms");
        assertEquals(1000.0 / 4.0, bench.fpsHistoryFps(1), 1e-9);
        assertEquals(1000.0 / 47.0, bench.fpsHistoryFps(44), 1e-9);
        assertEquals(1000.0 / 48.0, bench.fpsHistoryFps(45), 1e-9, "newest slot = window 47");
        assertThrows(IndexOutOfBoundsException.class,
            () -> bench.fpsHistoryFps(PerfBenchmark.HIST_SLOTS));
    }

    @Test
    @DisplayName("帧率走势桶：无样本窗口不落格（时间线压缩）；start / cancel 清空")
    void fpsHistorySkipsEmptyWindowsAndResets() {
        var bench = oneChapterBench(HUGE_MEASURE_NS);
        bench.start(0);
        assertNotNull(bench.takeChapterToBuild(0));
        bench.frame(0, 0, -1); // → MEASURE
        // 10ms 处一个样本 → 之后 260..500ms 的窗口全空 → 空窗不落格。
        // One sample at 10ms → the 260..500ms windows are empty → empty windows do not land.
        bench.frame(10 * STEP_NS, STEP_NS, -1);
        bench.frame(52 * STEP_NS, 5_000_000L, -1);
        assertEquals(1, bench.fpsHistoryCount(),
            "only the [0, 250ms) window landed; the empty [250, 500ms) window was skipped");
        assertEquals(100.0, bench.fpsHistoryFps(0), 1e-9, "the single 10ms sample → 100 FPS");
        bench.frame(53 * STEP_NS, 5_000_000L, -1);
        assertEquals(1, bench.fpsHistoryCount(), "the partial current window is not a slot yet");
        bench.frame(80 * STEP_NS, 5_000_000L, -1); // 800ms：落 [500, 750ms) 窗
        assertEquals(2, bench.fpsHistoryCount());
        assertEquals(200.0, bench.fpsHistoryFps(1), 1e-9,
            "the [500, 750ms) window has two 5ms samples → 200 FPS");

        // start 重开：走势清空、窗口起点重设到新的 start 时刻。
        // Start again: the trend clears and the window origin re-stamps at the new start.
        bench.start(10_000_000_000L);
        assertEquals(0, bench.fpsHistoryCount(), "start clears the FPS trend");
        assertThrows(IndexOutOfBoundsException.class, () -> bench.fpsHistoryFps(0));
        bench.frame(10_000_000_000L + 10 * STEP_NS, STEP_NS, -1);
        assertEquals(0, bench.fpsHistoryCount(), "the new window has not elapsed yet");
        bench.frame(10_000_000_000L + HIST_NS, STEP_NS, -1); // 新窗口满 250ms → 落格
        assertEquals(1, bench.fpsHistoryCount(), "the new window lands at the new origin + 250ms");
        assertEquals(100.0, bench.fpsHistoryFps(0), 1e-9);

        // cancel 清空。
        // Cancel clears it.
        bench.cancel();
        assertEquals(0, bench.fpsHistoryCount(), "cancel clears the FPS trend");
        assertThrows(IndexOutOfBoundsException.class, () -> bench.fpsHistoryFps(0));
    }

    @Test
    @DisplayName("fpsHistogramCap：监视器同款阶梯 30/60/75/90/120/144/165/240/320/480/640/960")
    void fpsHistogramCapLadder() {
        // 还没采样 / 非正 / NaN → 60（最常见的起步刷新率）。
        // Before any sample / non-positive / NaN → 60 (the most common starting refresh rate).
        assertEquals(60, PerfBenchmark.fpsHistogramCap(0));
        assertEquals(60, PerfBenchmark.fpsHistogramCap(-1));
        assertEquals(60, PerfBenchmark.fpsHistogramCap(Double.NaN));

        // 取第一个 ≥ 峰值的档 / the first ladder step ≥ the peak.
        assertEquals(30, PerfBenchmark.fpsHistogramCap(1));
        assertEquals(30, PerfBenchmark.fpsHistogramCap(16.7));
        assertEquals(30, PerfBenchmark.fpsHistogramCap(30));
        assertEquals(60, PerfBenchmark.fpsHistogramCap(30.5));
        assertEquals(60, PerfBenchmark.fpsHistogramCap(60));
        assertEquals(75, PerfBenchmark.fpsHistogramCap(60.5));
        assertEquals(90, PerfBenchmark.fpsHistogramCap(75.5));
        assertEquals(120, PerfBenchmark.fpsHistogramCap(90.5));
        assertEquals(144, PerfBenchmark.fpsHistogramCap(144));
        assertEquals(165, PerfBenchmark.fpsHistogramCap(144.5));
        assertEquals(240, PerfBenchmark.fpsHistogramCap(165.5));
        assertEquals(240, PerfBenchmark.fpsHistogramCap(240));
        assertEquals(320, PerfBenchmark.fpsHistogramCap(240.1), "above 240 → 320");
        assertEquals(320, PerfBenchmark.fpsHistogramCap(320));
        assertEquals(480, PerfBenchmark.fpsHistogramCap(320.1));
        assertEquals(640, PerfBenchmark.fpsHistogramCap(500));
        assertEquals(640, PerfBenchmark.fpsHistogramCap(640));
        assertEquals(960, PerfBenchmark.fpsHistogramCap(960), "ladder ceiling");
        // 超出阶梯按 30 向上取整 / beyond the ladder, round up by 30.
        assertEquals(990, PerfBenchmark.fpsHistogramCap(961));
        assertEquals(1020, PerfBenchmark.fpsHistogramCap(1000));
        assertEquals(2010, PerfBenchmark.fpsHistogramCap(2000));
        assertTrue(PerfBenchmark.fpsHistogramCap(1000) >= 1000,
            "the cap always covers the peak");
        assertTrue(PerfBenchmark.fpsHistogramCap(500) >= 500);
    }

    // ── 9. 源码锚：纯逻辑 / 时钟注入 / 新契约符号 ──────────────────────────────────────

    @Test
    @DisplayName("源码锚：零 MC / 零 graph 依赖、不读系统时钟、新契约符号在场")
    void sourceAnchorsPureLogic() throws Exception {
        String benchPath = "src/main/java/io/github/y15173334444/create_schematic_compute/"
            + "client/editor/PerfBenchmark.java";
        String camPath = "src/main/java/io/github/y15173334444/create_schematic_compute/"
            + "client/editor/PerfCameraPath.java";
        for (String path : List.of(benchPath, camPath)) {
            String src = Files.readString(Path.of(path));
            assertFalse(src.contains("System.nanoTime"),
                path + ": nowNs is injected, the core must not read the wall clock");
            assertFalse(src.contains("System.currentTimeMillis"),
                path + ": nowNs is injected, the core must not read the wall clock");
            assertFalse(src.contains("System."), path + ": no system-clock / system access at all");
            assertFalse(src.contains("net.minecraft"), path + ": no Minecraft dependency");
            assertFalse(src.contains("neoforge"), path + ": no NeoForge dependency");
            assertFalse(src.contains("io.github.y15173334444.create_schematic_compute.graph"),
                path + ": no graph-package dependency");
            for (String line : src.split("\n")) {
                String trimmed = line.trim();
                if (trimmed.startsWith("import ")) {
                    assertTrue(trimmed.startsWith("import java."),
                        path + ": only java.* imports are allowed, found: " + trimmed);
                }
            }
        }
        String bench = Files.readString(Path.of(benchPath));
        assertTrue(bench.contains("public final class PerfBenchmark"));
        for (String symbol : List.of("protocolChapters", "takeChapterToBuild", "fadeAlpha",
            "cameraProgress", "liveFps", "liveLow1Fps", "fpsHistoryCount", "fpsHistoryFps",
            "fpsHistogramCap", "summary", "toTsv", "transitionSwapped",
            "public static Rating rating(", "public static float[] trendBuckets(",
            "public static int[] frameTimeHistogram(List<Long> frameSamplesNs, int buckets)",
            "public int[] frameTimeHistogram(int buckets)",
            "public static final int SPARK_BUCKETS", "public enum Rating",
            "public static final int HIST_SLOTS", "public static final long HIST_SAMPLE_NS",
            "public long warmupNs()", "public long measureNs()", "public long transitionNs()",
            "DEFAULT_TRANSITION_NS", "DEFAULT_WARMUP_NS", "DEFAULT_MEASURE_NS",
            "public static int fpsHistogramCap(", "low1_fps")) {
            assertTrue(bench.contains(symbol), "missing contract symbol: " + symbol);
        }
        // 1% low 定义必须在 Javadoc 里写清「平均帧耗时取倒数、不是第 99 百分位单帧」。
        // The 1% low definition must be documented (mean duration inverted, not the p99 frame).
        assertTrue(bench.contains("平均帧耗时"), "the 1% low definition is documented in Chinese");
        assertTrue(bench.contains("第 99 百分位"), "the 1% low doc rejects the p99 single frame");
        assertTrue(bench.contains("mean frame duration"),
            "the 1% low definition is documented in English");
        String cam = Files.readString(Path.of(camPath));
        assertTrue(cam.contains("final class PerfCameraPath"));
        assertTrue(cam.contains("static float zoomAt("), "the zoom curve entry point is present");
        assertTrue(cam.contains("static float[] panAt("), "the pan curve entry point is present");
        assertTrue(cam.contains("PerfBenchmark.Chapter"), "the camera path consumes chapters");
    }

    @Test
    @DisplayName("时长 getter：默认实例与自定义协议都返回实例值")
    void durationGettersExposeInstanceValues() {
        var def = new PerfBenchmark();
        assertEquals(PerfBenchmark.DEFAULT_WARMUP_NS, def.warmupNs());
        assertEquals(PerfBenchmark.DEFAULT_MEASURE_NS, def.measureNs());
        assertEquals(PerfBenchmark.DEFAULT_TRANSITION_NS, def.transitionNs());
        assertEquals(1_200_000_000L, def.warmupNs());
        assertEquals(8_000_000_000L, def.measureNs());
        assertEquals(600_000_000L, def.transitionNs());
        // 自定义协议必须读到自己的值（HUD 字幕窗口用实例值而不是硬编码常量）。
        // A custom protocol must read its own values (the HUD caption window uses the instance
        // value, not a hard-coded constant).
        var custom = new PerfBenchmark(
            List.of(new Chapter(0, Shot.CRUISE_NEAR, 1, 1.0f, 0.5f)), 5, 7, 3);
        assertEquals(5, custom.warmupNs());
        assertEquals(7, custom.measureNs());
        assertEquals(3, custom.transitionNs());
    }

    // ── 10. 构造校验 ───────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("构造：null / 空章节 / 负时长 / 非正缩放被拒绝")
    void invalidConstructionRejected() {
        Chapter c = new Chapter(0, Shot.CRUISE_NEAR, 256, 1.0f, 0.5f);
        assertThrows(NullPointerException.class, () -> new PerfBenchmark(null, 0, 0, 0));
        assertThrows(IllegalArgumentException.class,
            () -> new PerfBenchmark(List.of(), 0, 0, 0), "empty chapters have nothing to measure");
        assertThrows(IllegalArgumentException.class,
            () -> new PerfBenchmark(List.of(c), -1, 0, 0));
        assertThrows(IllegalArgumentException.class,
            () -> new PerfBenchmark(List.of(c), 0, -1, 0));
        assertThrows(IllegalArgumentException.class,
            () -> new PerfBenchmark(List.of(c), 0, 0, -1));
        assertThrows(IllegalArgumentException.class, () -> new Chapter(-1, Shot.CRUISE_NEAR, 1,
            1.0f, 1.0f), "a negative chapter index is rejected");
        assertThrows(IllegalArgumentException.class, () -> new Chapter(0, Shot.CRUISE_NEAR, -1,
            1.0f, 1.0f), "a negative node count is rejected");
        assertThrows(NullPointerException.class, () -> new Chapter(0, null, 1, 1.0f, 1.0f));
        // 缩放是相机除法的分母：必须严格为正（0 → Infinity、负数 → 镜像、NaN → 整条链路失效）。
        // Zoom is the camera divisor: strictly positive (0 → Infinity, negative → mirror,
        // NaN → the whole chain dies).
        assertThrows(IllegalArgumentException.class,
            () -> new Chapter(0, Shot.CRUISE_NEAR, 1, 0f, 1.0f), "zoomStart must be > 0");
        assertThrows(IllegalArgumentException.class,
            () -> new Chapter(0, Shot.CRUISE_NEAR, 1, 1.0f, 0f), "zoomEnd must be > 0");
        assertThrows(IllegalArgumentException.class,
            () -> new Chapter(0, Shot.CRUISE_NEAR, 1, -0.5f, 1.0f), "negative zoom rejected");
        assertThrows(IllegalArgumentException.class,
            () -> new Chapter(0, Shot.CRUISE_NEAR, 1, Float.NaN, 1.0f), "NaN zoom rejected");
    }

    // ── 辅助 / helpers ─────────────────────────────────────────────────────────────────

    /** 单章（0 预热、给定测量时长、0 过渡）+ 默认缩放区间的测试实例。
     *  A one-chapter instance with zero warmup/transition and the given measure window. */
    private static PerfBenchmark oneChapterBench(long measureNs) {
        return new PerfBenchmark(List.of(
            new Chapter(0, Shot.CRUISE_NEAR, 256, 1.0f, 0.5f)), 0, measureNs, 0);
    }

    private static void assertChapter(Chapter c, int index, Shot shot, int nodes,
                                      float zoomStart, float zoomEnd) {
        assertEquals(index, c.index());
        assertEquals(shot, c.shot());
        assertEquals(nodes, c.nodes());
        assertEquals(zoomStart, c.zoomStart(), 0f);
        assertEquals(zoomEnd, c.zoomEnd(), 0f);
    }
}
