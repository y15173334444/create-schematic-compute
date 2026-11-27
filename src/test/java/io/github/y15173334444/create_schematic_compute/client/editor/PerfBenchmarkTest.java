package io.github.y15173334444.create_schematic_compute.client.editor;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link PerfBenchmark} 的行为锚（纯逻辑，假时钟驱动，headless 可测）：协议矩阵形状与顺序、
 * 完整一轮的状态机（预景 / 预热丢弃 / 采样 / 收尾）、统计精度（avg / p95 最近秩 / max / fps /
 * canvas）、中止与重跑、零样本不 NaN、TSV 形状与 Locale.ROOT 格式、时钟注入源码锚。
 *
 * <p>Behaviour anchors for {@link PerfBenchmark} (pure logic, driven by a fake clock,
 * headless-testable): protocol-matrix shape and order, the full-round state machine (build /
 * warmup discard / sample / close), statistic precision (avg / nearest-rank p95 / max / fps /
 * canvas), abort and restart, zero-sample no-NaN, TSV shape and Locale.ROOT formatting, and
 * the clock-injection source anchor.</p>
 */
class PerfBenchmarkTest {

    /** 单景长测量窗（10 亿 ns ≈ 1s，纯逻辑不真正等待）。 / A long measurement window
     *  (1e9 ns ≈ 1s; pure logic, nothing actually waits). */
    private static final long WINDOW_NS = 1_000_000_000L;

    /**
     * 单景驱动小工具：一景（1024 @ 0.5）、预热 0、测量 {@link #WINDOW_NS}，按序喂入成对的
     * frameNs / canvasNs 采样帧，再喂一帧越界帧收尾（该帧不计入），返回唯一结果。
     * Single-scene driver: one scene (1024 @ 0.5), zero warmup, a {@link #WINDOW_NS} window;
     * feeds the paired frameNs / canvasNs samples in order, then one out-of-window frame to
     * close the scene (that frame is uncounted), and returns the only result.
     */
    private static PerfBenchmark.Result runSingleScene(long[] frameNs, long[] canvasNs) {
        if (frameNs.length != canvasNs.length) {
            throw new IllegalArgumentException("frameNs and canvasNs must pair up");
        }
        PerfBenchmark.Scene scene = new PerfBenchmark.Scene(1024, 0.5f);
        var bench = new PerfBenchmark(List.of(scene), 0, WINDOW_NS);
        bench.start(0);
        assertEquals(scene, bench.takeSceneToBuild(0));
        for (int i = 0; i < frameNs.length; i++) {
            bench.frame(i + 1L, frameNs[i], canvasNs[i]);
        }
        bench.frame(WINDOW_NS + 1, 123_456L, 654_321L); // 越界帧收尾且不计入 / closing, uncounted
        assertTrue(bench.isFinished(), "one out-of-window frame closes the only scene");
        assertEquals(1, bench.results().size());
        return bench.results().get(0);
    }

    /** 1. 协议矩阵：0 基线景 + 3 尺寸 × 3 zoom，共 10 景，顺序即执行顺序。
     *  The protocol matrix: the 0-node baseline plus 3 sizes × 3 zooms — 10 scenes, in
     *  execution order. */
    @Test
    @DisplayName("协议矩阵：10 景、0 基线景、尺寸 × zoom 顺序精确")
    void protocolMatrixIsTenScenesInExecutionOrder() {
        var expected = List.of(
            new PerfBenchmark.Scene(0, 1.0f),
            new PerfBenchmark.Scene(256, 1.0f),
            new PerfBenchmark.Scene(256, 0.5f),
            new PerfBenchmark.Scene(256, 0.25f),
            new PerfBenchmark.Scene(512, 1.0f),
            new PerfBenchmark.Scene(512, 0.5f),
            new PerfBenchmark.Scene(512, 0.25f),
            new PerfBenchmark.Scene(1024, 1.0f),
            new PerfBenchmark.Scene(1024, 0.5f),
            new PerfBenchmark.Scene(1024, 0.25f));

        var actual = PerfBenchmark.protocolScenes();
        assertEquals(10, actual.size(), "the protocol has exactly ten scenes");
        assertEquals(expected, actual, "scene order is the execution order");
        assertEquals(0, actual.get(0).nodes(), "the baseline scene has no nodes");
        assertEquals(1.0f, actual.get(0).zoom(), "the baseline scene records zoom 1.0");
        assertThrows(UnsupportedOperationException.class, actual::clear,
            "protocolScenes() is an immutable shared matrix");
    }

    /** 2. 完整一轮：10 景按顺序搭建、预热帧丢弃、每景 2 帧样本、10 条结果、finished。
     *  A full round: all 10 scenes built in order, warmup frames dropped, two samples per
     *  scene, 10 results, then finished. */
    @Test
    @DisplayName("完整一轮：10 景按协议顺序、预热丢弃、结果齐、finished")
    void fullRoundDrivesEveryProtocolScene() {
        List<PerfBenchmark.Scene> scenes = PerfBenchmark.protocolScenes();
        var bench = new PerfBenchmark(scenes, 100, 100); // 每景 200ns：100 预热 + 100 测量
        long now = 0;
        bench.start(now);
        assertTrue(bench.isRunning());
        assertFalse(bench.isFinished());
        assertFalse(bench.isAborted());
        assertEquals(0, bench.sceneIndex());
        assertEquals(scenes.size() * 200L, bench.remainingNs(now),
            "a fresh round estimates the whole matrix at full length");

        List<PerfBenchmark.Scene> built = new ArrayList<>();
        List<PerfBenchmark.Result> firstSnapshot = null;
        while (bench.isRunning()) {
            PerfBenchmark.Scene s = bench.takeSceneToBuild(now);
            assertNotNull(s, "every measured frame begins with a pending build");
            built.add(s);

            // elapsed 50 < 100：预热整帧丢弃 / elapsed 50 < 100: dropped warmup frame
            now += 50;
            bench.frame(now, 7, 2);
            assertNull(bench.takeSceneToBuild(now), "no build while a scene is being measured");

            // elapsed 120 / 199：两帧采样 / elapsed 120 / 199: two sampled frames
            now += 70;
            bench.frame(now, 10, 3);
            now += 79;
            bench.frame(now, 20, 4);

            // elapsed 250：收尾本景且不计入 / elapsed 250: closes the scene, uncounted
            now += 51;
            bench.frame(now, 30, 5);

            assertEquals(built.size(), bench.results().size(),
                "one result added per closed scene");
            if (built.size() == 1) {
                firstSnapshot = bench.results(); // 后续完成不应改变该快照 / must stay frozen
            }
        }

        assertFalse(bench.isRunning());
        assertTrue(bench.isFinished());
        assertEquals(scenes.size(), built.size(), "every protocol scene was built");
        assertEquals(scenes, built, "scenes were built in protocol order");
        assertEquals(scenes.size(), bench.results().size());
        assertEquals(scenes.size() - 1, bench.sceneIndex(),
            "a finished round stays on the last scene");
        assertEquals(0, bench.remainingNs(now));
        assertEquals(0, bench.sceneElapsedNs(now));
        assertNotNull(firstSnapshot);
        assertEquals(1, firstSnapshot.size(), "results() is a snapshot, later closes do not leak in");

        for (int i = 0; i < scenes.size(); i++) {
            PerfBenchmark.Result r = bench.results().get(i);
            assertEquals(scenes.get(i).nodes(), r.nodes(), "result #" + i);
            assertEquals(scenes.get(i).zoom(), r.zoom(), "result #" + i);
            assertEquals(2, r.frames(), "warmup + closing frames are not sampled");
            assertEquals(15.0 / 1e6, r.avgMs(), 1e-12, "avg of 10ns and 20ns");
            assertEquals(20.0 / 1e6, r.p95Ms(), 1e-12);
            assertEquals(20.0 / 1e6, r.maxMs(), 1e-12);
            assertEquals(1e9 / 15.0, r.fps(), 1e-6);
            assertEquals(3.5 / 1e6, r.canvasAvgMs(), 1e-12, "canvas avg of 3ns and 4ns");
            assertEquals(4.0 / 1e6, r.canvasP95Ms(), 1e-12);
        }
    }

    /** 3a. 统计精度（偶数样本）：avg / max / fps 与 p95 最近秩 = 第 19 小（n=20）。
     *  Statistics with an even sample count: avg / max / fps and nearest-rank p95 = the 19th
     *  smallest of 20. */
    @Test
    @DisplayName("统计：20 样本 avg/p95/max/fps 精确（p95 = 第 19 小）")
    void statisticsEvenCount() {
        long[] f = new long[20];
        for (int i = 0; i < 20; i++) f[i] = 20 - i; // 20..1 逆序 / 20..1 reversed
        var r = runSingleScene(f, f);

        assertEquals(20, r.frames());
        assertEquals(10.5 / 1e6, r.avgMs(), 1e-12);
        assertEquals(19.0 / 1e6, r.p95Ms(), 1e-12,
            "n=20: ceil(20*0.95)-1 = 18 → the 19th smallest = 19");
        assertEquals(20.0 / 1e6, r.maxMs(), 1e-12);
        assertEquals(1e9 / 10.5, r.fps(), 1e-6);
        // canvas 用同一组值独立统计 / canvas tracks the same values independently
        assertEquals(10.5 / 1e6, r.canvasAvgMs(), 1e-12);
        assertEquals(19.0 / 1e6, r.canvasP95Ms(), 1e-12);
    }

    /** 3b. p95 最近秩边界：n=19 → max；n=40 → 第 38 小（不是 max）；升序夹取正确。
     *  Nearest-rank p95 boundaries: n=19 → max; n=40 → the 38th smallest (not the max);
     *  the ascending clamp is correct. */
    @Test
    @DisplayName("统计：p95 最近秩边界 n=19→max、n=40→第 38 小")
    void statisticsNearestRankBoundaries() {
        long[] f19 = new long[19];
        for (int i = 0; i < 19; i++) f19[i] = i + 1; // 1..19
        var r19 = runSingleScene(f19, f19);
        assertEquals(19, r19.frames());
        assertEquals(10.0 / 1e6, r19.avgMs(), 1e-12);
        assertEquals(19.0 / 1e6, r19.p95Ms(), 1e-12,
            "n=19: ceil(18.05)-1 = 18 → max");
        assertEquals(19.0 / 1e6, r19.maxMs(), 1e-12);

        long[] f40 = new long[40];
        for (int i = 0; i < 40; i++) f40[i] = 40 - i; // 40..1 逆序（验证排序） / reversed
        var r40 = runSingleScene(f40, f40);
        assertEquals(40, r40.frames());
        assertEquals(20.5 / 1e6, r40.avgMs(), 1e-12);
        assertEquals(38.0 / 1e6, r40.p95Ms(), 1e-12,
            "n=40: ceil(38)-1 = 37 → the 38th smallest");
        assertEquals(40.0 / 1e6, r40.maxMs(), 1e-12);
        assertEquals(1e9 / 20.5, r40.fps(), 1e-6);
    }

    /** 3c. 采样资格与 canvas 独立统计：frameNs<=0 不计帧、canvasNs=-1 不计画布、canvasNs=0
     *  计入画布；frames 只数帧样本。
     *  Sample qualification and independent canvas stats: frameNs<=0 never counts as a frame,
     *  canvasNs=-1 never counts as canvas, canvasNs=0 does; frames counts frame samples only. */
    @Test
    @DisplayName("统计：帧样本 >0、canvas 样本 >=0、两者分别统计")
    void sampleRulesAndSeparateCanvasStats() {
        long[] frames = {0, -5, 10, 20, 0};
        long[] canvas = {0, -1, 4, 0, 8};
        var r = runSingleScene(frames, canvas);

        assertEquals(2, r.frames(), "only frameNs > 0 becomes a frame sample");
        assertEquals(15.0 / 1e6, r.avgMs(), 1e-12);
        assertEquals(20.0 / 1e6, r.p95Ms(), 1e-12);
        assertEquals(20.0 / 1e6, r.maxMs(), 1e-12);
        assertEquals(1e9 / 15.0, r.fps(), 1e-6);
        // canvas 样本 = [0, 4, 0, 8] → avg 3ns，p95 最近秩 n=4 → 8ns
        assertEquals(3.0 / 1e6, r.canvasAvgMs(), 1e-12);
        assertEquals(8.0 / 1e6, r.canvasP95Ms(), 1e-12);
    }

    /** 4. 中止：cancel 清 running/finished、aborted=true、结果清空；重新 start 可再跑。
     *  Abort: cancel clears running/finished, sets aborted and discards the results; a fresh
     *  start can run again. */
    @Test
    @DisplayName("中止：cancel 清态清结果，start 可重跑并测完")
    void cancelAbortsAndStartRestarts() {
        List<PerfBenchmark.Scene> scenes = List.of(
            new PerfBenchmark.Scene(1, 1.0f), new PerfBenchmark.Scene(2, 0.5f));
        var bench = new PerfBenchmark(scenes, 0, 100);

        assertFalse(bench.isAborted(), "a fresh instance is not aborted");
        bench.cancel(); // 未 start 也可中止 / aborting before start is allowed
        assertTrue(bench.isAborted());
        assertFalse(bench.isRunning());
        assertFalse(bench.isFinished());
        assertTrue(bench.results().isEmpty());

        bench.start(0);
        assertFalse(bench.isAborted(), "start clears the aborted flag");
        assertFalse(bench.isFinished());
        assertTrue(bench.isRunning());
        assertEquals(0, bench.sceneIndex());
        assertEquals(scenes.get(0), bench.takeSceneToBuild(0));
        bench.frame(1, 10, 1);    // 采样 / sampled
        bench.frame(101, 10, 1);  // elapsed 101 >= 100 → 收尾 scene0 / closes scene 0
        assertEquals(1, bench.results().size());
        assertEquals(1, bench.sceneIndex());
        assertEquals(scenes.get(1), bench.takeSceneToBuild(101));
        bench.frame(102, 10, 1);  // 采样 / sampled

        bench.cancel();
        assertFalse(bench.isRunning());
        assertFalse(bench.isFinished());
        assertTrue(bench.isAborted());
        assertTrue(bench.results().isEmpty(), "cancel discards the partial results");
        assertEquals(1, bench.sceneIndex(), "sceneIndex keeps the interrupted scene");
        assertEquals(0, bench.remainingNs(200));
        assertEquals(0, bench.sceneElapsedNs(200));
        assertNull(bench.takeSceneToBuild(200), "an aborted round builds nothing");

        bench.start(1000); // 重跑整轮 / rerun the whole round
        assertFalse(bench.isAborted());
        assertFalse(bench.isFinished());
        assertTrue(bench.isRunning());
        assertTrue(bench.results().isEmpty());
        assertEquals(0, bench.sceneIndex());
        assertEquals(scenes.get(0), bench.takeSceneToBuild(1000));
        bench.frame(1001, 5, 0);
        bench.frame(1101, 5, 0); // 收尾 scene0 / closes scene 0
        assertEquals(scenes.get(1), bench.takeSceneToBuild(1101));
        bench.frame(1102, 5, 0);
        bench.frame(1202, 5, 0); // 收尾 scene1 → 完成 / closes scene 1 → finished
        assertTrue(bench.isFinished());
        assertFalse(bench.isRunning());
        assertFalse(bench.isAborted());
        assertEquals(2, bench.results().size());
        assertEquals(1, bench.sceneIndex());
    }

    /** 5a. 零样本景：预热=测量=0 时首帧即收尾且不计入 → 结果全 0、无 NaN。
     *  A zero-sample scene: with warmup = measure = 0 the first frame closes the scene and is
     *  not sampled → all-zero result, no NaN. */
    @Test
    @DisplayName("零样本：结果全 0 且无 NaN")
    void zeroSampleSceneReportsZerosWithoutNaN() {
        var bench = new PerfBenchmark(List.of(
            new PerfBenchmark.Scene(0, 1.0f), new PerfBenchmark.Scene(256, 0.5f)), 0, 0);
        bench.start(0);
        assertEquals(new PerfBenchmark.Scene(0, 1.0f), bench.takeSceneToBuild(0));
        bench.frame(0, 12, 3); // elapsed 0 >= 0+0 → 收尾且不计入 / closes, uncounted
        assertEquals(new PerfBenchmark.Scene(256, 0.5f), bench.takeSceneToBuild(0));
        bench.frame(0, 12, 3);
        assertTrue(bench.isFinished());
        assertEquals(2, bench.results().size());
        for (PerfBenchmark.Result r : bench.results()) {
            assertEquals(0, r.frames(), "no frame samples");
            assertEquals(0.0, r.fps());
            assertEquals(0.0, r.avgMs());
            assertEquals(0.0, r.p95Ms());
            assertEquals(0.0, r.maxMs());
            assertEquals(0.0, r.canvasAvgMs());
            assertEquals(0.0, r.canvasP95Ms());
            assertFalse(Double.isNaN(r.fps()), "no NaN even with zero samples");
            assertFalse(Double.isNaN(r.avgMs()));
            assertFalse(Double.isNaN(r.p95Ms()));
            assertFalse(Double.isNaN(r.maxMs()));
            assertFalse(Double.isNaN(r.canvasAvgMs()));
            assertFalse(Double.isNaN(r.canvasP95Ms()));
        }
        assertFalse(PerfBenchmark.toTsv(bench.results()).contains("NaN"),
            "the TSV never carries NaN");
    }

    /** 5b. toTsv 形状：固定表头、行数 = 结果数、每行 9 个可解析列、末尾无空行。
     *  TSV shape: the fixed header, one line per result, nine parseable columns per line, no
     *  trailing blank line. */
    @Test
    @DisplayName("TSV：表头 + 行数 + 9 可解析列 + 无尾行")
    void tsvShape() {
        var results = List.of(
            new PerfBenchmark.Result(0, 1.0f, 0, 0, 0, 0, 0, 0, 0),
            new PerfBenchmark.Result(256, 0.5f, 120, 58.3, 17.171, 21.403, 30.0, 12.35, 14.5));
        String tsv = PerfBenchmark.toTsv(results);

        String[] lines = tsv.split("\n", -1);
        assertEquals(3, lines.length, "header + one line per result");
        assertEquals("nodes\tzoom\tframes\tfps\tavg_ms\tp95_ms\tmax_ms\tcanvas_avg_ms\tcanvas_p95_ms",
            lines[0], "the header is fixed");
        assertFalse(tsv.endsWith("\n"), "no trailing blank line");
        for (int i = 1; i < lines.length; i++) {
            String[] cols = lines[i].split("\t", -1);
            assertEquals(9, cols.length, "line " + i + " has nine columns");
            Integer.parseInt(cols[0]);
            Float.parseFloat(cols[1]);
            Integer.parseInt(cols[2]);
            Double.parseDouble(cols[3]);
            Double.parseDouble(cols[4]);
            Double.parseDouble(cols[5]);
            Double.parseDouble(cols[6]);
            Double.parseDouble(cols[7]);
            Double.parseDouble(cols[8]);
        }
        assertEquals("0\t1.00\t0\t0.0\t0.00\t0.00\t0.00\t0.00\t0.00", lines[1]);
        assertEquals("256\t0.50\t120\t58.3\t17.17\t21.40\t30.00\t12.35\t14.50", lines[2]);
        assertEquals(lines[0], PerfBenchmark.toTsv(List.of()), "an empty list prints the header only");
        assertEquals(lines[0], PerfBenchmark.toTsv(null), "null behaves like an empty list");
    }

    /** 5c. TSV 小数格式用 Locale.ROOT：逗号小数点的默认区域设置不会污染输出。
     *  TSV decimals use Locale.ROOT: a comma-decimal default locale cannot corrupt the output. */
    @Test
    @DisplayName("TSV：Locale.ROOT 不受默认区域设置影响")
    void tsvDecimalsUseRootLocale() {
        Locale previous = Locale.getDefault();
        try {
            Locale.setDefault(Locale.GERMANY); // 逗号小数点区域 / comma decimal separator
            String tsv = PerfBenchmark.toTsv(List.of(
                new PerfBenchmark.Result(256, 0.5f, 10, 60.0, 16.6666, 20.0, 25.0, 10.0, 12.5)));
            assertTrue(tsv.contains("\t0.50\t"), "zoom keeps a dot decimal separator");
            assertTrue(tsv.contains("\t16.67\t"), "ms keeps a dot decimal separator");
            assertFalse(tsv.contains("0,50"), "no comma formatting leaks in");
            assertFalse(tsv.contains("16,67"), "no comma formatting leaks in");
        } finally {
            Locale.setDefault(previous);
        }
    }

    /** 6. 时钟注入源码锚：核心不读系统时钟、imports 只有 java.*（零 MC / 零本模组依赖）。
     *  The clock-injection source anchor: the core never reads a system clock and only
     *  imports java.* (zero MC / zero mod dependencies). */
    @Test
    @DisplayName("源码锚：不读 System.nanoTime、imports 只有 java.*")
    void clockIsInjectedAndCoreStaysPureJava() throws Exception {
        String path = "src/main/java/io/github/y15173334444/create_schematic_compute/"
            + "client/editor/PerfBenchmark.java";
        String src = Files.readString(Path.of(path));

        assertFalse(src.contains("System.nanoTime"),
            "the core must not read the wall clock itself — nowNs is injected");
        assertFalse(src.contains("System.currentTimeMillis"),
            "the core must not read the wall clock itself — nowNs is injected");
        assertFalse(src.contains("net.minecraft"), "the core must not touch Minecraft");
        assertFalse(src.contains("neoforge"), "the core must not touch NeoForge");
        assertTrue(src.contains("public final class PerfBenchmark"),
            "UI and tests both consume the class, so it stays public and final");
        for (String line : src.split("\n")) {
            String trimmed = line.trim();
            if (trimmed.startsWith("import ")) {
                assertTrue(trimmed.startsWith("import java."),
                    "only java.* imports are allowed, found: " + trimmed);
            }
        }
    }

    /** 7. 生命周期守卫：start 前的只读面、帧/取景/剩余时间在非运行态是安全空操作。
     *  Lifecycle guards: the pre-start read face; frame/take/remaining are safe no-ops while
     *  not running. */
    @Test
    @DisplayName("生命周期：start 前状态与空操作")
    void preStartStateAndNoOps() {
        var bench = new PerfBenchmark();
        assertFalse(bench.isRunning());
        assertFalse(bench.isFinished());
        assertFalse(bench.isAborted());
        assertEquals(-1, bench.sceneIndex(), "-1 means not started");
        assertEquals(10, bench.sceneCount());
        assertEquals(PerfBenchmark.DEFAULT_WARMUP_NS, bench.warmupNs());
        assertEquals(PerfBenchmark.DEFAULT_MEASURE_NS, bench.measureNs());
        assertTrue(bench.results().isEmpty());
        assertNull(bench.takeSceneToBuild(42), "nothing to build before start");
        bench.frame(42, 10, 5); // 未运行：空操作 / no-op while not running
        assertTrue(bench.results().isEmpty());
        assertEquals(0, bench.remainingNs(42));
        assertEquals(0, bench.sceneElapsedNs(42));
        assertThrows(UnsupportedOperationException.class, () -> bench.results().clear(),
            "results() is an immutable snapshot");
    }

    /** 8. 时间读数：sceneElapsedNs / remainingNs 严格按协议公式（含收尾帧不计入）。
     *  Clock readings: sceneElapsedNs / remainingNs follow the protocol formula exactly
     *  (including the uncounted closing frame). */
    @Test
    @DisplayName("时间读数：sceneElapsedNs / remainingNs 按公式")
    void clockReadingsFollowTheProtocolFormula() {
        List<PerfBenchmark.Scene> scenes = List.of(
            new PerfBenchmark.Scene(1, 1.0f),
            new PerfBenchmark.Scene(2, 1.0f),
            new PerfBenchmark.Scene(3, 1.0f));
        var bench = new PerfBenchmark(scenes, 2, 10); // 每景 12ns / 12ns per scene

        assertEquals(0, bench.remainingNs(0), "0 while not running");
        assertEquals(0, bench.sceneElapsedNs(0), "0 while not running");

        bench.start(100);
        assertEquals(36, bench.remainingNs(100), "3 scenes × 12ns while scene 0 is unbuilt");
        assertEquals(0, bench.sceneElapsedNs(100));
        assertEquals(31, bench.remainingNs(105), "24 + (12 - 5)");
        assertEquals(5, bench.sceneElapsedNs(105), "the scene clock runs from start until build");
        assertEquals(scenes.get(0), bench.takeSceneToBuild(100));
        assertEquals(5, bench.sceneElapsedNs(105), "the build re-stamps the same frame time");

        bench.frame(112, 10, 1); // elapsed 12 → 收尾且不计入 / closes, uncounted
        assertEquals(1, bench.results().size());
        assertEquals(0, bench.results().get(0).frames(), "the closing frame is not sampled");
        assertEquals(1, bench.sceneIndex());
        assertEquals(24, bench.remainingNs(112),
            "the next scene reads elapsed 0 → (3-1-1)*12 + 12");
        assertEquals(0, bench.sceneElapsedNs(112));

        assertEquals(scenes.get(1), bench.takeSceneToBuild(112));
        bench.frame(117, 10, 1); // elapsed 5 → 采样 / sampled
        assertEquals(5, bench.sceneElapsedNs(117));
        assertEquals(19, bench.remainingNs(117), "12 + (12 - 5)");

        bench.frame(124, 10, 1); // elapsed 12 → 收尾 / closes
        assertEquals(2, bench.sceneIndex());
        assertEquals(scenes.get(2), bench.takeSceneToBuild(124));
        bench.frame(136, 5, 0); // elapsed 12 → 收尾 → 全轮结束 / closes the last scene
        assertTrue(bench.isFinished());
        assertEquals(0, bench.remainingNs(200));
        assertEquals(0, bench.sceneElapsedNs(200));
        assertEquals(2, bench.sceneIndex(), "a finished round stays on the last scene");
        assertEquals(3, bench.results().size());
    }

    /** 9. 构造校验：null / 空矩阵 / 负时长明确拒绝（尽早暴露接线错误）。
     *  Construction validation: null / empty matrix / negative durations are rejected clearly
     *  (fails fast on wiring mistakes). */
    @Test
    @DisplayName("构造：null/空矩阵/负时长被拒绝")
    void invalidConstructionRejected() {
        assertThrows(NullPointerException.class, () -> new PerfBenchmark(null, 0, 0));
        assertThrows(IllegalArgumentException.class,
            () -> new PerfBenchmark(List.of(), 0, 0), "an empty matrix has nothing to measure");
        assertThrows(IllegalArgumentException.class,
            () -> new PerfBenchmark(List.of(new PerfBenchmark.Scene(0, 1.0f)), -1, 0));
        assertThrows(IllegalArgumentException.class,
            () -> new PerfBenchmark(List.of(new PerfBenchmark.Scene(0, 1.0f)), 0, -1));
    }
}
