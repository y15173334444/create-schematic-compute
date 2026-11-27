package io.github.y15173334444.create_schematic_compute.client.editor;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 侧栏性能测试接线的源码锚（GUI 面走源码锚——CustomNodeEditorFaceTest / PixelEditorTheme
 * AdoptionTest 同款手法；纯状态机行为面已由 PerfBenchmarkTest 覆盖，场景生成器由
 * GraphPerfSceneTest 覆盖）。钉住八组接线与一组 i18n 键，防回潮：
 * ① PerfBenchmark 保持零 MC / 零 graph 包依赖；② 屏幕驱动 + 输入锁 + F10 退役；
 * ③ 编辑器 getGraph() 的临时图覆盖分支在返回主图之前；③b 运行器接线与测量前 UI 清理；
 * ④ 侧栏性能区块、运行中命中与性能页面让位；⑤ 场景生成器换成 build(int)（旧的 cycle
 * 循环体退役）；⑥ 两个 lang 的 perfbench 键集合一致且覆盖必需键；⑦ 子类屏输入锁走基类
 * 窄面、包装屏 resize 作废旧轮（全量扫描，不硬编码名单）；⑧ 异步/旁路路径守卫：ACK 重映射
 * 走用户图、图 op 出口硬守卫、捏合手势与 removed() 收敛。
 * Source anchors for the sidebar performance-test wiring (GUI surfaces anchor on source —
 * the CustomNodeEditorFaceTest / PixelEditorThemeAdoptionTest pattern; the pure state
 * machine is covered by PerfBenchmarkTest and the scene generator by GraphPerfSceneTest).
 * Eight wiring/key groups are pinned against regression: PerfBenchmark stays MC-free and
 * graph-free; the screen drives the bench, locks input and retires F10; the editor's
 * getGraph() override branch precedes the main-graph return; the runner wiring plus the
 * pre-measure UI cleanup; the sidebar performance block, running click handler and
 * page-takeover layout; the scene generator exposes build(int) (the old cycle body is
 * gone); both lang files share one perfbench key set; subclass screens / wrapper screens
 * route through the base-class narrow faces (full scan, no hard-coded list); and the
 * async/bypass paths are guarded (ACK remap on the user graph, hard graph-op outlet guard,
 * pinch gesture and removed() convergence).
 */
class PerfBenchmarkWiringTest {

    private static String read(String rel) throws Exception {
        return Files.readString(Path.of(rel)); // Files.readString 默认 UTF-8 / UTF-8 by default
    }

    private static final String BASE =
        "src/main/java/io/github/y15173334444/create_schematic_compute/client/editor/";
    private static final String PERF = BASE + "PerfBenchmark.java";
    private static final String DRIVER = BASE + "PerfBenchDriver.java";
    private static final String SCREEN = BASE + "AbstractGraphScreen.java";
    private static final String EDITOR = BASE + "GraphEditor.java";
    private static final String SIDEBAR = BASE + "GraphSidebar.java";
    private static final String SCENE = BASE + "GraphPerfScene.java";
    private static final String ZH =
        "src/main/resources/assets/create_schematic_compute/lang/zh_cn.json";
    private static final String EN =
        "src/main/resources/assets/create_schematic_compute/lang/en_us.json";

    /** 前缀补全：断言/匹配都用完整 i18n 键。/ Prefix application: assertions and matches
     *  use the complete i18n keys. */
    private static final String PFX = "gui.create_schematic_compute.";

    @Test
    @DisplayName("① PerfBenchmark 保持纯 java：无 net.minecraft / 无 graph 包依赖")
    void benchmarkStaysPure() throws Exception {
        String t = read(PERF);
        assertFalse(t.contains("net.minecraft"), "the benchmark must not depend on Minecraft");
        assertFalse(t.contains("io.github.y15173334444.create_schematic_compute.graph"),
            "the benchmark must not depend on the graph package");
    }

    @Test
    @DisplayName("② 屏幕：驱动接线 + 输入锁 + F10 退役")
    void screenDrivesBenchAndRetiresF10() throws Exception {
        String t = read(SCREEN);
        assertTrue(t.contains("perfBench.beforeRender("), "render entry drives beforeRender");
        assertTrue(t.contains("perfBench.afterRender("), "after the widgets afterRender feeds the frame");
        assertTrue(t.contains("perfBench.cancel()"), "Esc / close / resize cancel the round");
        assertTrue(t.contains("perfTestClick"), "running clicks go to the sidebar cancel button");
        assertFalse(t.contains("key == 299"), "the F10 key handler is retired");
        assertFalse(t.contains("GraphPerfScene.cycle"), "the old F10 scene cycler is retired");
    }

    @Test
    @DisplayName("③ 编辑器：perfTestGraph 覆盖分支在返回主图之前 + 运行器字段")
    void editorOverridesGraph() throws Exception {
        String t = read(EDITOR);
        assertTrue(t.contains("perfTestGraph"), "the temporary-graph field/flag is present");
        assertTrue(t.contains("setPerfTestGraph"), "the setter is present");
        assertTrue(t.contains("final PerfBenchDriver perfBench") || t.contains("PerfBenchDriver perfBench"),
            "the driver field is present");
        assertTrue(t.contains("new PerfBenchDriver(this)"), "the constructor builds the driver");
        int override = t.indexOf("if (perfTestGraph != null) return perfTestGraph;");
        int mainReturn = t.indexOf(
            "return isInSubGraph() ? encapsulationParent.subGraph : host.getGraph();");
        assertTrue(override >= 0, "getGraph() must check perfTestGraph first");
        assertTrue(mainReturn > override,
            "the perf-test override must precede the main-graph return");
    }

    @Test
    @DisplayName("③b 运行器：建图/相机/恢复/日志/测量前 UI 清理接线在场")
    void driverWiresEverything() throws Exception {
        String t = read(DRIVER);
        assertTrue(t.contains("GraphPerfScene.build("), "builds the temporary graph");
        assertTrue(t.contains("GraphPerfScene.center("), "centres the camera on the scene");
        assertTrue(t.contains("setPerfTestGraph(null)"), "restore detaches the temporary graph");
        assertTrue(t.contains("bench.start(System.nanoTime())"), "starts with the injected clock");
        assertTrue(t.contains("commitPendingEditsForClose()"), "commits drafts before swapping the graph");
        assertTrue(t.contains("PerfBenchmark.toTsv("), "logs the TSV for GUI-less evidence");
        // 测量前 UI 清理（画布样本不含菜单/弹窗/取色器/选中高亮；选中快照在 restore 还回）。
        // Pre-measure UI cleanup (canvas samples carry no menu/popup/picker/selection draw;
        // the selection snapshot is handed back by restore).
        assertTrue(t.contains("clearTransientUi"), "the one-shot UI cleanup exists");
        assertTrue(t.contains("showMenu = false"), "the add-node menu is closed before measuring");
        assertTrue(t.contains("hotbarNode = null"), "the hotbar popup is closed before measuring");
        assertTrue(t.contains("showExportDialog = false") && t.contains("showImportDialog = false"),
            "the encap import/export dialogs are closed before measuring");
        assertTrue(t.contains("colorPicker.close()"), "the colour picker is closed before measuring");
        assertTrue(t.contains("handleNameDialogClick(-10000, -10000)"),
            "an open bookmark-name dialog is cancelled before measuring");
        assertTrue(t.contains("selectedNode = null"), "the single selection is cleared before measuring");
        assertTrue(t.contains("selectedNodes.clear()"), "the multi-selection is cleared before measuring");
        assertTrue(t.contains("savedSelectedNode") && t.contains("savedSelectedNodes"),
            "the selection snapshot fields are present");
        assertTrue(t.contains("liveSelection(") && t.contains("savedSelectedNodes"),
            "restore refetches the selection by id from the user graph (full-sync safe)");
        // 展开态在测前清空、测后按 node.expanded 重建（并同时掐死按 editState 遍历的旁路）。
        // The expanded state is cleared before measuring and rebuilt from node.expanded after
        // (which also starves the editState-iterating bypass paths).
        assertTrue(t.contains("expandedNodeIds.clear()") && t.contains("nodeEditStatesById.clear()"),
            "the expanded/edit states are cleared before measuring");
        // 完成路径顺序锚（防回潮：曾因在 frame() 之后按 isRunning() 早退而整条完成路径被挡死）。
        // Completion-path order anchor (anti-regression: an isRunning() early-return after
        // frame() once swallowed the whole completion path).
        int feedFrame = t.indexOf("bench.frame(nowNs, frameNs, canvasNs);");
        int finishedGate = t.indexOf("if (!bench.isFinished()) return;");
        assertTrue(feedFrame >= 0 && finishedGate > feedFrame,
            "afterRender feeds frame() first and only gates the completion path on isFinished()");
        assertTrue(t.contains("must NOT early-return on isRunning()"),
            "the completion-path pitfall comment stays in place");
    }

    @Test
    @DisplayName("④ 侧栏：性能区块 + 运行中命中 + 按钮矩形单源 + 性能页面让位")
    void sidebarCarriesPerfBlock() throws Exception {
        String t = read(SIDEBAR);
        assertTrue(t.contains(PFX + "perfbench.run"), "the run button label key is present");
        assertTrue(t.contains(PFX + "perfbench.copy"), "the copy button label key is present");
        assertTrue(t.contains(PFX + "perfbench.warn_vsync"), "the VSync warning key is present");
        assertTrue(t.contains("perfTestClick"), "the running click handler is present");
        assertTrue(t.contains("perfRunBtnRect"), "the run-button rect is single-source");
        assertTrue(t.contains("perfCopyBtnRect"), "the copy-button rect is single-source");
        // 前置条件判定单源：侧栏警告行与日志共用 PerfBenchDriver 的判定器（两条件同真时
        // 合并成一行，240px 高的小窗不会静默丢掉第二条）。
        // Single-source precondition checks: the sidebar warning row and the log share the
        // PerfBenchDriver predicates (both-true merges into one line so the 240-px-tall window
        // never silently drops the second warning).
        assertTrue(t.contains("PerfBenchDriver.vsyncOn()"), "the VSync precondition reads the shared predicate");
        assertTrue(t.contains("PerfBenchDriver.fpsCapped()"), "the FPS-cap precondition reads the shared predicate");
        assertTrue(t.contains(PFX + "perfbench.warn_pre"), "the merged precondition warning key is used");
        // 性能页面让位：读数区在有结果/运行中不画，性能区块贴面板顶（240px 高 dev 窗口只有
        // 让位后结果页才放得下）；「返回监视」把面板还给读数区。
        // Perf-page takeover: the readings are skipped while running / results are shown, and
        // the block hugs the panel top (only then does the results page fit the 240-px-tall dev
        // window); "Back" hands the panel back to the readings.
        assertTrue(t.contains("perfPageActive"), "the page-takeover predicate is present");
        assertTrue(t.contains("perfPageDismissed"), "the dismissed flag is present");
        assertTrue(t.contains("perfBlockY"), "the dynamic block top is present");
        assertTrue(t.contains("perfBackVisible"), "the Back-button visibility gate is present");
        assertTrue(t.contains("perfBackBtnRect"), "the Back-button rect is single-source");
        assertTrue(t.contains(PFX + "perfbench.back"), "the Back label key is present");
        int readingsGate = t.indexOf("if (!perfPageActive())");
        int blockCall = t.indexOf("renderPerfBenchBlock(g, mx, my)");
        assertTrue(readingsGate >= 0, "the readings block must be gated by perfPageActive()");
        assertTrue(blockCall > readingsGate,
            "the perf block must render after the gated readings block (page reads its own layout)");
        assertTrue(t.contains("perfPageDismissed = false"),
            "starting a new round clears the dismissed flag");
    }

    @Test
    @DisplayName("⑤ 场景生成器：build(int) 取代 cycle(GraphEditor)")
    void sceneBuilderReplacesCycler() throws Exception {
        String t = read(SCENE);
        assertTrue(t.contains("static NodeGraph build("), "the independent graph builder is present");
        assertFalse(t.contains("static void cycle("), "the old graph-mutating cycler is gone");
        assertFalse(t.contains("SIZES"), "the old size ladder is gone");
    }

    @Test
    @DisplayName("⑦ 子类屏输入锁 + 基类窄面 + 包装屏 resize 作废")
    void subclassScreensRespectTheLock() throws Exception {
        String screen = read(SCREEN);
        assertTrue(screen.contains("isPerfTestRunning()"),
            "the narrow running-state face exists for subclass screens");
        assertTrue(screen.contains("cancelPerfTestIfRunning()"),
            "the wrapper-facing cancel hook exists");
        // 子类屏覆盖了输入方法且不走 super：每个覆盖都必须先问基类锁，否则测中仍可切显示
        // 模式 / 开面板 / 用编辑器键位编辑临时图（临时图 id 会撞服务端 id）。
        // 这里扫**全部** extends AbstractGraphScreen 的源文件（不硬编码名单）：将来新增的
        // 第 5 个覆写屏同样会被这条不变量钉住。
        // Subclass screens override input methods without calling super: each override must
        // consult the base-class lock first, otherwise a run could still switch display mode /
        // open panels / edit the temporary graph through editor keys (scratch ids collide with
        // server ids). The scan covers **every** source file extending AbstractGraphScreen (no
        // hard-coded list): a future fifth overriding screen is pinned by the same invariant.
        String srcRoot = "src/main/java/io/github/y15173334444/create_schematic_compute";
        int overriders = 0;
        try (var paths = Files.walk(Path.of(srcRoot))) {
            for (Path p : paths.filter(x -> x.toString().endsWith(".java")).toList()) {
                String body = Files.readString(p);
                if (!body.contains("extends AbstractGraphScreen")) continue;
                boolean overridesInput = body.contains("mouseClicked(") || body.contains("keyPressed(")
                    || body.contains("mouseMoved(") || body.contains("mouseDragged(")
                    || body.contains("mouseReleased(") || body.contains("mouseScrolled(")
                    || body.contains("charTyped(") || body.contains("keyReleased(");
                if (!overridesInput) continue;
                overriders++;
                assertTrue(body.contains("isPerfTestRunning()"),
                    p.getFileName() + " overrides input handlers but never asks the base-class perf lock");
            }
        }
        assertTrue(overriders >= 4,
            "the four known input-overriding host screens are still found by the scan");
        String driver = read(DRIVER);
        assertFalse(driver.contains("public final class PerfBenchDriver"),
            "the runner stays package-private; cross-package screens use the screen's narrow face");
        assertTrue(read("src/main/java/io/github/y15173334444/create_schematic_compute/client/PortableTerminalScreen.java")
                .contains("cancelPerfTestIfRunning()"),
            "the portable-terminal wrapper voids a running round on a window resize");
    }

    @Test
    @DisplayName("⑧ 异步/旁路路径：ACK 重映射走用户图、图 op 出口硬守卫、手势缩放/removed 收敛")
    void asyncAndBypassPathsAreGuarded() throws Exception {
        // S1：ADD_NODE_REQUEST 的 ACK 是异步到达的，测试期间必须重映射到**用户图**而不是
        // getGraph()（临时图）——否则用户图那一步重映射被吞、临时图节点被改号。
        // S1: the ADD_NODE_REQUEST ACK arrives asynchronously and must remap onto the **user
        // graph**, not getGraph() (the temporary graph) — otherwise the user graph's remap is
        // skipped and scratch nodes get renumbered.
        String editor = read(EDITOR);
        assertTrue(editor.contains("NodeGraph userGraph()"), "the user-graph accessor exists");
        String history = read(
            "src/main/java/io/github/y15173334444/create_schematic_compute/client/editor/GraphOpHistory.java");
        assertTrue(history.contains("ed.userGraph()"),
            "the ACK remap targets the user graph while a perf test runs");
        // S2：图 op 出口硬守卫（测试期入队、restore 后重放；不当场发、也不丢）。
        // S2: hard guard on the graph-op outlet (queued during the test, replayed after
        // restore — never sent then, never dropped).
        String screen = read(SCREEN);
        assertTrue(screen.contains("queued a graph op until the performance test ends"),
            "the graph-op outlet queues ops while a perf test runs");
        assertTrue(screen.contains("refuseOp(op)"), "the outlet hands the op to the runner");
        assertTrue(read(DRIVER).contains("void refuseOp(GraphOp op)"),
            "the runner queues the refused op");
        assertTrue(read(DRIVER).contains("flushRefusedOps()"),
            "the runner replays the queued ops after restore");
        assertTrue(screen.contains("perfHudOn()"),
            "the F9 HUD state is part of the perf-test evidence log");
        // N1/N2：removed() 收敛 + Win32 捏合手势在测试中丢弃。
        // N1/N2: removed() converges; the Win32 pinch gesture is dropped during a test.
        assertTrue(screen.contains("void removed()"), "removed() invalidates a running round");
        assertTrue(editor.contains("if (perfBench.isRunning()) return;"),
            "the pinch-gesture zoom is dropped while a perf test runs");
    }

    @Test
    @DisplayName("⑥ i18n：zh/en 的 perfbench 键集合一致且覆盖全部必需键")
    void langKeysMatchAndCoverRequired() throws Exception {
        Set<String> zh = perfbenchKeys(read(ZH));
        Set<String> en = perfbenchKeys(read(EN));
        assertEquals(zh, en, "zh_cn and en_us must carry the same perfbench key set");
        String[] required = {
            "run", "stop", "rerun", "desc", "desc2", "progress", "results",
            "col_scene", "col_fps", "col_avg", "col_p95", "col_canvas",
            "copy", "copied", "aborted", "back", "warn_vsync", "warn_fps", "warn_pre",
        };
        for (String k : required)
            assertTrue(zh.contains(PFX + "perfbench." + k), "missing key: perfbench." + k);
    }

    /** 取出 JSON 文本里的 perfbench 键集合（不解析 JSON——键字面量足够，且避免给测试引入
     *  额外依赖）。/ Extracts the perfbench key set from the JSON text (no JSON parsing — the
     *  key literals suffice and keep the test dependency-free). */
    private static Set<String> perfbenchKeys(String json) {
        Matcher m = Pattern.compile("\"" + Pattern.quote(PFX) + "perfbench\\.[a-z0-9_]+\"")
            .matcher(json);
        Set<String> keys = new TreeSet<>();
        while (m.find()) keys.add(m.group().replace("\"", ""));
        return keys;
    }
}
