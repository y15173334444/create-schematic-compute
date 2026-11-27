package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.editor.PerfBenchmark.Chapter;
import io.github.y15173334444.create_schematic_compute.client.editor.PerfBenchmark.Phase;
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
 * fps / canvas）、零样本不 NaN、取消与重跑、阶段读数（phaseElapsed / remaining /
 * cameraProgress / fadeAlpha）、实时 FPS 30 帧环与帧时间历史环（HUD 小曲线）、TSV 形状与
 * Locale、以及零 MC / 零系统时钟的源码锚。
 *
 * <p>Headless unit tests for the pure logic of {@link PerfBenchmark} (driven by a fake clock, no
 * MC needed): protocol shape and total duration, the full-round state machine / build requests /
 * per-chapter sample counts / summary, statistics precision (avg / nearest-rank p95 / max / fps /
 * canvas), zero samples without NaN, cancel and rerun, phase readings (phaseElapsed / remaining /
 * cameraProgress / fadeAlpha), the 30-frame live-FPS ring, TSV shape plus locale, and the
 * zero-MC / zero-system-clock source anchors.</p>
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
        assertNull(bench.takeChapterToBuild(42), "nothing to build before start");
        bench.frame(42, 10, 5); // 未运行：空操作 / no-op while not running
        assertTrue(bench.results().isEmpty());

        Summary s = bench.summary();
        assertAll("empty summary is all zeros",
            () -> assertEquals(0, s.avgFps(), 0),
            () -> assertEquals(0, s.avgMs(), 0),
            () -> assertEquals(0, s.p95Ms(), 0),
            () -> assertEquals(0, s.maxMs(), 0),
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
            assertEquals(FRAME_NS / 1e6, r.p95Ms(), 1e-9);
            assertEquals(FRAME_NS / 1e6, r.maxMs(), 1e-9);
            assertEquals(CANVAS_NS / 1e6, r.canvasAvgMs(), 1e-9);
            assertEquals(CANVAS_NS / 1e6, r.canvasP95Ms(), 1e-9);
        }

        Summary summary = bench.summary();
        assertEquals(4 * 799, summary.totalFrames(),
            "global samples = measure-phase frames only (not the warmup/transition frames)");
        assertEquals(FRAME_NS / 1e6, summary.avgMs(), 1e-9);
        assertEquals(expectedFps, summary.avgFps(), 1e-9);
        assertEquals(FRAME_NS / 1e6, summary.p95Ms(), 1e-9);
        assertEquals(FRAME_NS / 1e6, summary.maxMs(), 1e-9);
        assertEquals(expectedFps, summary.worstChapterFps(), 1e-9,
            "worstChapterFps = min over the chapter FPS values");
        assertEquals(CANVAS_NS / 1e6, summary.avgCanvasMs(), 1e-9);

        // 完成后：剩余 / 阶段时钟归零，相机读数归零（相机只在运行中读）。
        // After finish: remaining/phase clock/readings are zero (the camera reads only while running).
        assertEquals(0, bench.remainingNs(now));
        assertEquals(0, bench.phaseElapsedNs(now));
        assertEquals(0f, bench.cameraProgress(now), 0f);
        assertEquals(0f, bench.fadeAlpha(now), 0f);
        assertEquals(0, bench.liveFps(), 0, "live FPS reports only while running");
        assertThrows(UnsupportedOperationException.class, () -> bench.results().clear());
    }

    // ── 4. 统计精度：avg / p95 最近秩 / max / fps / canvas ──────────────────────────────

    @Test
    @DisplayName("统计精度：n=10 的 avg / p95 最近秩 / max / fps / canvas 精确")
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
        assertEquals(5.5, r.canvasAvgMs(), 1e-9, "(1+..+10)/10 ms");
        assertEquals(10.0, r.canvasP95Ms(), 1e-9);
        assertTrue(Double.isFinite(r.fps()) && Double.isFinite(r.avgMs())
            && Double.isFinite(r.p95Ms()) && Double.isFinite(r.canvasAvgMs()));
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
        assertEquals(20.0, r.maxMs(), 1e-9);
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
                () -> assertEquals(0, z.avgMs(), 0),
                () -> assertEquals(0, z.p95Ms(), 0),
                () -> assertEquals(0, z.maxMs(), 0),
                () -> assertEquals(0, z.canvasAvgMs(), 0),
                () -> assertEquals(0, z.canvasP95Ms(), 0));
        }
        assertEquals(0, empty.summary().totalFrames());
        assertEquals(0, empty.summary().avgFps(), 0);
        assertEquals(0, empty.summary().worstChapterFps(), 0);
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
        bench.frame(W + 2 * STEP_NS, FRAME_NS, CANVAS_NS); // no-op
        assertTrue(bench.results().isEmpty());

        // 重跑：aborted 清掉、从第 0 章重新开始。 / Rerun: aborted clears, chapter 0 again.
        bench.start(10 * W);
        assertFalse(bench.isAborted());
        assertTrue(bench.isRunning());
        assertFalse(bench.isFinished());
        assertEquals(0, bench.chapterIndex());
        assertEquals(PROTOCOL_NS, bench.remainingNs(10 * W));
        assertEquals(0, bench.takeChapterToBuild(10 * W).index());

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
    @DisplayName("toTsv：11 列表头 + 每章一行 + 末行无空行 + Locale.ROOT")
    void tsvShapeAndRootLocale() {
        List<Result> results = List.of(
            new Result(Shot.CRUISE_NEAR, 256, 1.0f, 0.5f, 0, 0, 0, 0, 0, 0, 0),
            new Result(Shot.OVERVIEW, 1024, 1.0f, 0.25f, 120, 58.3, 17.171, 21.403, 30.0,
                12.35, 14.5));
        String tsv = PerfBenchmark.toTsv(results);
        String[] lines = tsv.split("\n", -1);
        assertEquals(3, lines.length, "header + one line per chapter, no trailing blank line");
        assertEquals("shot\tnodes\tzoom_start\tzoom_end\tframes\tfps\tavg_ms\tp95_ms\tmax_ms\t"
            + "canvas_avg_ms\tcanvas_p95_ms", lines[0]);
        assertEquals("CRUISE_NEAR\t256\t1.00\t0.50\t0\t0.0\t0.00\t0.00\t0.00\t0.00\t0.00",
            lines[1]);
        assertEquals("OVERVIEW\t1024\t1.00\t0.25\t120\t58.3\t17.17\t21.40\t30.00\t12.35\t14.50",
            lines[2]);
        assertFalse(tsv.endsWith("\n"), "no trailing newline");
        assertEquals(lines[0], PerfBenchmark.toTsv(List.of()), "an empty list prints the header");
        assertEquals(lines[0], PerfBenchmark.toTsv(null), "null behaves like an empty list");

        // Locale.ROOT：德语默认区域也不得把小数点变成逗号。
        // Locale.ROOT: a German default locale must not turn dots into commas.
        Locale previous = Locale.getDefault();
        try {
            Locale.setDefault(Locale.GERMANY);
            String german = PerfBenchmark.toTsv(results);
            assertTrue(german.contains("\t1.00\t"), "zoom keeps a dot decimal separator");
            assertFalse(german.contains("\t1,00\t"), "no comma formatting leaks in");
        } finally {
            Locale.setDefault(previous);
        }
    }

    // ── 8b. 实时帧时间历史环（HUD 小曲线数据源） ──────────────────────────────────────────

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

    // ── 9. 源码锚：纯逻辑 / 时钟注入 / 相机路径接线 ─────────────────────────────────────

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
            "cameraProgress", "liveFps", "summary", "toTsv", "transitionSwapped",
            "public long warmupNs()", "public long measureNs()", "public long transitionNs()",
            "DEFAULT_TRANSITION_NS", "DEFAULT_WARMUP_NS", "DEFAULT_MEASURE_NS")) {
            assertTrue(bench.contains(symbol), "missing contract symbol: " + symbol);
        }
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
