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
 * 运镜版性能测试接线的源码锚（GUI 面走源码锚——CustomNodeEditorFaceTest /
 * PixelEditorThemeAdoptionTest 同款手法；纯状态机行为面已由 PerfBenchmarkTest 覆盖，相机路径
 * 数学由 PerfCameraPathTest 覆盖，场景生成器由 GraphPerfSceneTest 覆盖）。钉住九组接线与一组
 * i18n 键，防回潮：
 * ① 两个纯核心保持零 MC / 零 graph / 零系统时钟（时钟注入）；② 屏幕驱动 + 运镜 HUD 接入 +
 * 输入锁 + F10 退役；③ 编辑器 getGraph() 的临时图覆盖分支在返回主图之前；③b 运行器接线
 * （每章建图 / 相机路径 / 过渡冻结 / 整轮进度 / 实测恢复 / 日志 / 评分卡读面）；
 * ④ 侧栏评分卡（4 行章节结果 + 汇总卡 + TSV 复制 + 双警告行）与性能页面让位；⑤ 场景生成器
 * 换成 build(int)；⑥ 两个 lang 的 perfbench 键集合一致且覆盖必需键（含镜头名 / HUD / 汇总）；
 * ⑦ 子类屏输入锁走基类窄面、包装屏 resize 作废旧轮（全量扫描，不硬编码名单）；⑧ 异步/旁路
 * 路径守卫：ACK 重映射走用户图、图 op 出口硬守卫、捏合手势与 removed() 收敛；⑨ 运镜期间
 * 侧栏被 `perfBench.isRunning()` 门控隐藏。
 * Source anchors for the cinematic performance-test wiring (GUI surfaces anchor on source —
 * the CustomNodeEditorFaceTest / PixelEditorThemeAdoptionTest pattern; the pure state machine
 * is covered by PerfBenchmarkTest, the camera-path maths by PerfCameraPathTest and the scene
 * generator by GraphPerfSceneTest). Nine wiring/key groups are pinned against regression:
 * both pure cores stay MC-free / graph-free / clock-free (clock injection); the screen drives
 * the bench, hooks the cinematic HUD, locks input and retires F10; the editor's getGraph()
 * override branch precedes the main-graph return; the runner wiring (per-chapter build /
 * camera path / transition freeze / round progress / measured restore / log / scorecard read
 * faces); the sidebar scorecard (4 chapter rows + summary card + TSV copy + two warning rows)
 * and the perf-page takeover; the scene generator exposes build(int); both lang files share
 * one perfbench key set (shot names / HUD / summary included); subclass screens / wrapper
 * screens route through the base-class narrow faces (full scan, no hard-coded list); the
 * async/bypass paths are guarded; and the sidebar is gated on `perfBench.isRunning()` while
 * the cinematic runs.
 */
class PerfBenchmarkWiringTest {

    private static String read(String rel) throws Exception {
        return Files.readString(Path.of(rel)); // Files.readString 默认 UTF-8 / UTF-8 by default
    }

    private static final String BASE =
        "src/main/java/io/github/y15173334444/create_schematic_compute/client/editor/";
    private static final String PERF = BASE + "PerfBenchmark.java";
    private static final String CAMERA = BASE + "PerfCameraPath.java";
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
    @DisplayName("① 纯核心：PerfBenchmark / PerfCameraPath 零 MC、零 graph、零系统时钟")
    void pureCoresStayPure() throws Exception {
        String bench = read(PERF);
        assertFalse(bench.contains("net.minecraft"), "the benchmark must not depend on Minecraft");
        assertFalse(bench.contains("io.github.y15173334444.create_schematic_compute.graph"),
            "the benchmark must not depend on the graph package");
        assertFalse(bench.contains("System.nanoTime"),
            "the benchmark is clock-injected (the caller passes nowNs)");
        assertFalse(bench.contains("currentTimeMillis"),
            "the benchmark is clock-injected (the caller passes nowNs)");
        // 运镜版契约的核心成员（UI 侧按这些读面接线）。
        // The cinematic contract members the UI wires against.
        for (String member : new String[] {
            "protocolChapters", "Phase", "fadeAlpha", "cameraProgress", "Summary",
            "takeChapterToBuild", "remainingNs", "liveFps", "toTsv",
            "HIST_SLOTS", "fpsHistoryCount", "fpsHistoryFps", "fpsHistogramCap", "liveLow1Fps"
        }) {
            assertTrue(bench.contains(member), "PerfBenchmark must expose " + member);
        }
        String camera = read(CAMERA);
        assertTrue(camera.contains("zoomAt("), "PerfCameraPath exposes zoomAt");
        assertTrue(camera.contains("panAt("), "PerfCameraPath exposes panAt");
        assertFalse(camera.contains("net.minecraft"), "the camera path must not depend on Minecraft");
        assertFalse(camera.contains("System.nanoTime"),
            "the camera path is stateless / clock-free");
        assertFalse(camera.contains("currentTimeMillis"),
            "the camera path is stateless / clock-free");
    }

    @Test
    @DisplayName("② 屏幕：驱动接线 + 运镜 HUD 接入 + 输入锁 + F10 退役")
    void screenDrivesBenchAndRetiresF10() throws Exception {
        String t = read(SCREEN);
        assertTrue(t.contains("perfBench.beforeRender("), "render entry drives beforeRender");
        assertTrue(t.contains("perfBench.afterRender("), "after the widgets afterRender feeds the frame");
        assertTrue(t.contains("perfBench.renderHud(g, this.width, this.height);"),
            "the cinematic HUD is hooked into render()");
        assertTrue(t.contains("perfBench.cancel()"), "Esc / close / resize cancel the round");
        // 运镜期间点击全吞、不再路由到（已隐藏的）侧栏取消按钮：Esc 是唯一取消入口。
        // Clicks are swallowed during the run and no longer routed to the (hidden) sidebar
        // cancel button: Esc is the only cancel entry.
        assertFalse(t.contains("sidebar.perfTestClick("),
            "running clicks must not reach the hidden sidebar cancel hook (Esc only)");
        assertTrue(t.contains("if (editor.perfBench.isRunning())"),
            "the input lock still consults the running state");
        assertTrue(t.contains("key == 256"), "Esc cancels the round while running");
        assertFalse(t.contains("key == 299"), "the F10 key handler is retired");
        assertFalse(t.contains("GraphPerfScene.cycle"), "the old F10 scene cycler is retired");
        // HUD 必须在 canvas 计时结束之后、afterRender 之前：canvas 样本不含 HUD 成本，且收尾帧
        // 也能画出最后一眼。 / The HUD must sit after the canvas timer and before afterRender:
        // canvas samples carry no HUD cost, and the closing frame still draws a last look.
        int canvasTimer = t.indexOf("long perfCanvasNs =");
        int hud = t.indexOf("perfBench.renderHud(");
        int after = t.indexOf("perfBench.afterRender(");
        assertTrue(canvasTimer >= 0 && hud > canvasTimer,
            "the cinematic HUD is drawn after the canvas timer closes");
        assertTrue(after > hud, "the cinematic HUD is drawn before afterRender (closing frame)");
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
    @DisplayName("③b 运行器：建图/相机路径/过渡冻结/整轮进度/恢复/日志接线在场")
    void driverWiresEverything() throws Exception {
        String t = read(DRIVER);
        // 每章换场：重建临时图并记录场景中心 / per-chapter swap: rebuild + record the centre
        assertTrue(t.contains("GraphPerfScene.build("), "builds the temporary graph");
        assertTrue(t.contains("GraphPerfScene.center("), "centres the camera on the scene");
        assertTrue(t.contains("setPerfTestGraph(null)"), "restore detaches the temporary graph");
        assertTrue(t.contains("bench.start(System.nanoTime())"), "starts with the injected clock");
        assertTrue(t.contains("commitPendingEditsForClose()"), "commits drafts before swapping the graph");
        // 相机路径：每帧推缩放与平移；过渡中点前冻结旧章相机，中点后立即按新章起点应用
        //（唯一跳变落在 alpha≈1 的换场帧，淡入与 WARMUP 首帧连续）。
        // Camera path: per-frame zoom/pan; frozen before the swap midpoint, and applied from
        // the new chapter's start right after it (the only jump happens at the alpha≈1 swap
        // frame, so the fade-in and the WARMUP first frame share one camera).
        assertTrue(t.contains("PerfCameraPath.zoomAt("), "drives the zoom through the camera path");
        assertTrue(t.contains("PerfCameraPath.panAt("), "drives the pan through the camera path");
        assertTrue(t.contains("PerfBenchmark.Phase.TRANSITION"),
            "the transition freeze is explicit (no camera jump to the next chapter's zoomEnd)");
        assertTrue(t.contains("transitionSwapped()"),
            "the freeze only covers the pre-swap half; post-swap the new chapter camera applies");
        assertTrue(t.contains("cameraProgress("), "the camera uses the bench's camera progress");
        assertTrue(t.contains("bench.warmupNs()"),
            "the shot caption window reads the instance warmup, not a hard-coded constant");
        // 整轮进度：start 记录 fullNs，HUD/侧栏共用 overallProgress。
        // Round progress: start records the denominator; HUD and sidebar share overallProgress.
        assertTrue(t.contains("runTotalNs"), "the round-progress denominator is recorded on start");
        assertTrue(t.contains("float overallProgress(long nowNs)"), "the driver derives overall progress");
        // 运镜 HUD：黑场 / 顶部条 / 字幕 / Esc 提示，全部走 I18n。
        // Cinematic HUD: fade / top bar / caption / Esc hint, every label through I18n.
        assertTrue(t.contains("renderHud(GuiGraphics g, int screenW, int screenH)"),
            "the cinematic HUD entry point exists");
        assertTrue(t.contains("bench.fadeAlpha("), "the HUD draws the inter-shot black fade");
        assertTrue(t.contains("hud_chapter") && t.contains("hud_scene") && t.contains("hud_esc"),
            "the HUD labels come from i18n keys");
        // 实时帧率走势：HUD 条形图读核心的 46 格走势 + 监视器同款动态满格；读数含实时 1% low；
        // 旧的 block 字符小曲线已删除（单一走势数据源 + 单一画法，不允许两套图并存）。
        // Live FPS trend: the HUD bar chart reads the core's 46-slot trend + the monitor's
        // dynamic full scale; the readout carries the live 1% low; the old block-glyph
        // sparkline is gone (one trend source, one drawing path, never two charts side by side).
        assertTrue(t.contains("frameHistoryCount(") && t.contains("frameHistoryNs("),
            "the HUD readout reads the bench's rolling frame-time history");
        assertTrue(t.contains("fpsHistoryCount(") && t.contains("fpsHistoryFps("),
            "the HUD trend chart reads the bench's FPS history");
        assertTrue(t.contains("PerfBenchmark.fpsHistogramCap("),
            "the HUD trend scale uses the same cap ladder as the monitor");
        assertTrue(t.contains("PerfBenchmark.HIST_SLOTS"),
            "the HUD chart sizes its slots from the core's HIST_SLOTS");
        assertTrue(t.contains("bench.liveLow1Fps()"), "the HUD readout shows the live 1% low");
        assertTrue(t.contains(PFX + "perfbench.hud_low1"),
            "the HUD 1% low label comes from the new i18n key");
        // 走势图是**独立窗口**（自带背板/描边/标题/满格刻度、左下角、56px 细高条），不是顶部
        // HUD 条里的一行；顶部条只留三行文字/进度。
        // The trend chart is a **standalone window** (own backdrop/outline/title/cap, bottom-left,
        // 56px tall/narrow bars) rather than a row inside the top HUD bar; the top bar keeps only
        // the three text/progress rows.
        assertTrue(t.contains("drawTrendWindow(GuiGraphics g, net.minecraft.client.gui.Font font"),
            "the FPS trend is drawn by its own window renderer");
        assertTrue(t.contains("HUD_TREND_WIN_W") && t.contains("HUD_TREND_WIN_H"),
            "the trend window has its own fixed size (visually a separate window)");
        assertTrue(t.contains("LOW1_BLUE"),
            "the trend window overlays the 1% low as a blue bar/line across the chart");
        assertFalse(t.contains("barPx"),
            "the trend bars are contiguous (no inter-bar seams reading as holes)");
        assertTrue(t.contains("HUD_BAR_H = 46"),
            "the top HUD bar shrinks to three rows (trend moved out to its own window)");
        assertFalse(t.contains("drawTrendRows("),
            "the old in-bar trend rows are gone (the chart is a separate window)");
        assertFalse(t.contains("SPARK_LEVELS"),
            "the old block-glyph sparkline is removed (no two charts side by side)");
        assertTrue(t.contains("bench.phaseElapsedNs("), "the shot caption is windowed by phase elapsed");
        // 评分卡读面：结果 / 汇总 / 失焦标记。
        // Scorecard read faces: results / summary / focus-loss flag.
        assertTrue(t.contains("PerfBenchmark.Summary"), "the summary snapshot is carried to the scorecard");
        assertTrue(t.contains("lastFocusLost"), "the focus-loss flag reaches the scorecard warning row");
        assertTrue(t.contains("lastFocusLost()"), "the focus-loss flag has a read face");
        // 日志：环境行 + 汇总行 + TSV 每行。
        // Log: environment row + summary row + every TSV line.
        assertTrue(t.contains("PerfBenchmark.toTsv("), "logs the TSV for GUI-less evidence");
        assertTrue(t.contains("summary avgFps="), "logs the round summary row");
        assertTrue(t.contains("low1={}"), "the log summary row carries the round 1% low");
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
    @DisplayName("④ 侧栏：评分卡（4 行章节 + 汇总 + TSV + 双警告行）+ 性能页面让位")
    void sidebarCarriesPerfScorecard() throws Exception {
        String t = read(SIDEBAR);
        assertTrue(t.contains(PFX + "perfbench.run"), "the run button label key is present");
        assertTrue(t.contains(PFX + "perfbench.copy"), "the copy button label key is present");
        assertTrue(t.contains(PFX + "perfbench.warn_vsync"), "the VSync warning key is present");
        assertTrue(t.contains("perfTestClick"), "the (now unreachable) running click handler is kept");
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
        // 评分卡：4 行章节结果（段/FPS/1% low/avg/p95/画布）+ 汇总卡（含 1% low）+ TSV 复制
        // （新 12 列含 low1_fps）+ 失焦警告。
        // Scorecard: four chapter rows (shot/FPS/1% low/avg/p95/canvas) + summary card (with
        // the 1% low) + TSV copy (the new 12 columns including low1_fps) + the focus-loss
        // warning.
        assertTrue(t.contains("PERF_TABLE_ROWS = 4"), "the table is sized for the four protocol chapters");
        assertTrue(t.contains(PFX + "perfbench.col_shot"), "the shot column header key is used");
        assertTrue(t.contains(PFX + "perfbench.col_low1"), "the table carries the 1% low column header");
        assertTrue(t.contains("r.low1Fps()"), "the chapter rows print Result.low1Fps()");
        assertTrue(t.contains(PFX + "perfbench.shot_short."), "the chapter rows use the short shot names");
        assertTrue(t.contains(PFX + "perfbench.sum_avg_fps"), "the summary card carries avg FPS");
        assertTrue(t.contains(PFX + "perfbench.sum_low1"), "the summary card carries the round 1% low");
        assertTrue(t.contains("s.low1Fps()"), "the summary card reads Summary.low1Fps()");
        assertTrue(t.contains(PFX + "perfbench.col_p95"),
            "the chapter table carries the p95 column (the summary card reads p50/p99)");
        assertTrue(t.contains(PFX + "perfbench.sum_worst"), "the summary card carries the worst chapter");
        assertTrue(t.contains(PFX + "perfbench.sum_canvas"), "the summary card carries the canvas mean");
        assertTrue(t.contains(PFX + "perfbench.sum_frames"), "the summary card carries the frame samples");
        assertTrue(t.contains(PFX + "perfbench.warn_focus"), "the focus-loss warning row key is used");
        assertTrue(t.contains("renderPerfResultWarnings"),
            "the scorecard warning area is capped at its own two-row renderer");
        assertTrue(t.contains("PerfBenchmark.toTsv(ed.perfBench.results())"),
            "the copy button exports the 16-column TSV");
        // 全面报告版（第十四轮）：**单页可滚动**（滚轮 ±30px + 右缘细滚动条，动作区钉底缘）
        // + 评级行 + 帧时间分布直方图 + 每段走势 + 蓝刻度与阶梯满格复用单源。
        // The full-report page (round 14): **a single scrollable page** (wheel ±30px + a thin
        // right-edge scrollbar, the action block pinned to the bottom) + the rating row + the
        // frame-time histogram + per-shot trend strips + the blue tick and the ladder cap
        // reusing their single sources.
        assertTrue(t.contains("perfReportScroll") && t.contains("perfReportMaxScroll"),
            "the report page is a single scrollable page (wheel + scrollbar, no compact fallback)");
        assertTrue(t.contains("PerfBenchmark.rating("), "the report page bands the global 1% low");
        assertTrue(t.contains(PFX + "perfbench.rating_line"), "the rating row key is present");
        assertTrue(t.contains("frameTimeHistogram"),
            "the report page draws the frame-time histogram");
        assertTrue(t.contains(PFX + "perfbench.spark_title"), "the per-shot trend strip key is present");
        assertTrue(t.contains("PerfBenchDriver.LOW1_BLUE"),
            "the 1% low tick shares the trend window's blue");
        assertTrue(t.contains("PerfBenchmark.fpsHistogramCap("),
            "the FPS bar full scale reuses the ladder cap");
        // 性能页面让位：读数区在有结果/运行中不画，性能区块贴面板顶（240px 高 dev 窗口只有
        // 让位后评分卡才放得下）；「返回监视」把面板还给读数区。
        // Perf-page takeover: the readings are skipped while running / results are shown, and
        // the block hugs the panel top (only then does the scorecard fit the 240-px-tall dev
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
    @DisplayName("⑨ 运镜期间只留 HUD：侧栏/三键/宿主工具行/书签过渡全部门控")
    void sidebarIsHiddenWhileRunning() throws Exception {
        String t = read(EDITOR);
        assertTrue(t.contains("if (!perfBench.isRunning()) sidebar.render(g, mx, my);"),
            "the sidebar render is gated on the running state (the frame is given to the recording)");
        assertTrue(t.contains("!isInSubGraph() && !perfBench.isRunning()"),
            "the [X]/compile/run trio is hidden while the cinematic test runs");
        // 宿主屏自带工具行/设置面板也要让位：否则录屏画面不干净，且宿主 UI 会计入 canvas 样本。
        // Host-screen toolbars/settings panels must yield too: otherwise the recording is not
        // clean and the host UI would enter the canvas samples.
        String blocks = "src/main/java/io/github/y15173334444/create_schematic_compute/blocks/";
        for (String f : new String[]{"AmplifierComputerScreen.java", "MonitorScreen.java",
            "RadarScreen.java", "SpeakerScreen.java"}) {
            String body = read(blocks + f);
            assertTrue(body.contains("renderGraphCanvas") && body.contains("isPerfTestRunning()"),
                f + " must gate its renderGraphCanvas chrome on the perf lock");
        }
        // 书签相机过渡在运行中丢弃，避免覆盖 driver 每帧写入的测试相机。
        // In-flight bookmark camera transitions are dropped during a run so they cannot
        // overwrite the test camera the driver writes every frame.
        String bookmarks = read(BASE + "GraphViewBookmarks.java");
        assertTrue(bookmarks.contains("ed.perfBench.isRunning()") && bookmarks.contains("transStartMs = 0;"),
            "the bookmark camera transition is dropped while a perf test runs");
    }

    @Test
    @DisplayName("⑥ i18n：zh/en 的 perfbench 键集合一致且覆盖全部必需键")
    void langKeysMatchAndCoverRequired() throws Exception {
        Set<String> zh = perfbenchKeys(read(ZH));
        Set<String> en = perfbenchKeys(read(EN));
        assertEquals(zh, en, "zh_cn and en_us must carry the same perfbench key set");
        String[] required = {
            "run", "stop", "rerun", "desc", "desc2", "progress", "results",
            "col_shot", "col_fps", "col_low1", "col_avg", "col_p95", "col_canvas",
            "copy", "copied", "aborted", "back", "warn_vsync", "warn_fps", "warn_pre", "warn_focus",
            "env", "lod_on", "lod_off",
            "shot.cruise_near", "shot.cruise_mid", "shot.overview", "shot.pull_back",
            "shot_short.cruise_near", "shot_short.cruise_mid",
            "shot_short.overview", "shot_short.pull_back",
            "hud_title", "hud_chapter", "hud_scene", "hud_remaining", "hud_fps", "hud_esc",
            "hud_frame", "hud_low1",
            "sum_avg_fps", "sum_low1", "sum_p95", "sum_worst", "sum_canvas", "sum_frames",
        };
        for (String k : required)
            assertTrue(zh.contains(PFX + "perfbench." + k), "missing key: perfbench." + k);
    }

    @Test
    @DisplayName("⑩ 报告页可滚动几何：内容高与渲染游标同式、矮窗必滚动、高窗全展示、动作区钉底缘")
    void scorecardScrollableGeometry() throws Exception {
        // GUI 无法实测，但滚动几何可以用源码常量复算：内容高 = perfReportContentH() 的各段
        // 累加（必须与渲染游标同式，否则滚动范围失真）；动作区钉底缘、滚轮只在溢出时接管。
        // The GUI cannot be exercised here, but the scroll geometry can be recomputed from the
        // source constants: the content height = perfReportContentH()'s per-section sums (it
        // must stay formula-identical to the render cursor, or the scroll range drifts); the
        // action block pins to the bottom and the wheel engages only on overflow.
        String t = read(SIDEBAR);
        int rowH = intConst(t, "PERF_ROW_H");
        int btnH = intConst(t, "PERF_BTN_H");
        int pageTop = intConst(t, "PERF_PAGE_BLOCK_Y");
        int tableRows = intConst(t, "PERF_TABLE_ROWS");
        int histPlotH = intConst(t, "PERF_HIST_PLOT_H");
        int chapterRowFull = intConst(t, "PERF_CHAPTER_ROW_H_FULL");
        int sparkRowH = intConst(t, "PERF_SPARK_ROW_H");
        assertEquals(10, rowH, "table/monitor row pitch stays 10px");
        assertEquals(20, btnH, "button height stays 20px");
        assertEquals(4, tableRows, "the table is four chapters (the protocol)");
        // 内容高复刻（与 perfReportContentH() 同式）/ the content height replay (same formula
        // as perfReportContentH()):
        int body = pageTop + btnH + 4;                                   // 48
        int contentH = rowH + 2                                          // 环境行 / env
            + rowH + 4                                                   // 评级行 / rating
            + rowH + histPlotH + rowH + 4                                // 直方图 / histogram
            + rowH + tableRows * chapterRowFull + 4                      // 章节表 / table
            + rowH + 2 + tableRows * sparkRowH + 2                       // 每段走势 / sparks
            + 5 * rowH;                                                  // 汇总卡 / summary
        assertEquals(290, contentH, "the report content is 290px tall (render cursor parity)");
        // 动作区钉底缘：复制按钮 y = bottom − btnH − 4 − 2×rowH；两行警告收在安全底缘内。
        // The action block pins to the bottom: the copy button's y = bottom − btnH − 4 − 2×rowH;
        // the two warning rows end inside the safe bottom.
        assertTrue(t.contains("perfBottom() - PERF_BTN_H - 4 - 2 * PERF_ROW_H"),
            "the copy button rect is pinned to the panel bottom");
        int bottom240 = 240 - 4;                     // 236（854×480 物理 / GUI scale 2）
        int copy240 = bottom240 - btnH - 4 - 2 * rowH;                   // 192
        int viewport240 = copy240 - 4 - body;                            // 140
        int warn240 = copy240 + btnH + 4;                                // 216
        assertTrue(warn240 + 2 * rowH <= bottom240,
            "the two warning rows (precondition + focus loss) fit inside the panel bottom");
        // 240 逻辑高的 dev 窗口：视口 140 < 内容 290 → 必滚动（16:9 小窗也要能读全版）。
        // A 240 logical-px dev window: viewport 140 < content 290 → it must scroll (16:9 small
        // windows read the whole report too).
        assertTrue(viewport240 < contentH, "a 240px window scrolls (the 16:9 small-window case)");
        assertTrue(t.contains("perfReportMaxScroll() > 0"),
            "the wheel only engages when the content overflows (no stolen wheel)");
        // 高逻辑窗（960×540 @ scale 2）：视口 440 ≥ 内容 290 → 全展示、无滚动条。
        // A tall logical window (960×540 @ scale 2): viewport 440 ≥ content 290 → everything
        // visible, no scrollbar.
        int viewport540 = (540 - 4) - btnH - 4 - 2 * rowH - 4 - body;    // 440
        assertTrue(viewport540 >= contentH,
            "a 540px window shows the whole report unscrolled");
        // 表头与 4 行结果在同一列宽下右对齐；内容宽 = 200 - 16。
        // 6 列表格 = 段列 + 5 个数字列（FPS / 1% low / avg / p95 / 画布）：段列收窄到 34px，
        // 剩余 150px 被 5 个数字列等分（每列 30px）。
        // Header + rows are right-aligned in the same column widths; content width = 184.
        // The six-column table = shot column + five numeric columns (FPS / 1% low / avg / p95 /
        // canvas): the shot column narrows to 34px and the remaining 150px splits evenly across
        // the five numeric columns (30px each).
        assertEquals(184, 200 - 16, "panel content width");
        int shotW = intConst(t, "PERF_COL_SHOT_W");
        int numericCols = 5;
        assertEquals(34, shotW, "the shot column narrows to 34px for the six-column table");
        assertEquals(150, 184 - shotW, "the five numeric columns share 150px");
        assertEquals(0, (184 - shotW) % numericCols, "the numeric columns split evenly");
        assertEquals(30, (184 - shotW) / numericCols, "each numeric column is 30px");
        assertTrue(t.contains("PERF_COL_SHOT_W) / 5"),
            "perfColRight iterates the five numeric columns (right edges 64/94/124/154/184)");
        assertEquals(184, shotW + numericCols * ((184 - shotW) / numericCols),
            "the last numeric column's right edge lands on the content right edge (no overflow)");
    }

    /** 读取 {@code static final int NAME = <digits>;} 常量值（源码锚，无需实例化 GUI 类）。
     *  Reads a {@code static final int NAME = <digits>;} constant from source (source anchor —
     *  the GUI class never needs to be instantiated). */
    private static int intConst(String src, String name) {
        Matcher m = Pattern.compile("static final int " + Pattern.quote(name) + " = (\\d+);")
            .matcher(src);
        assertTrue(m.find(), "missing int constant " + name);
        return Integer.parseInt(m.group(1));
    }

    /** 取出 JSON 文本里的 perfbench 键集合（不解析 JSON——键字面量足够，且避免给测试引入
     *  额外依赖）。点号子命名空间（{@code perfbench.shot.*} / {@code perfbench.hud_*}）也
     *  收进集合，zh/en 的相等断言才覆盖得到它们。
     *  Extracts the perfbench key set from the JSON text (no JSON parsing — the key literals
     *  suffice and keep the test dependency-free). Dotted sub-namespaces
     *  ({@code perfbench.shot.*} / {@code perfbench.hud_*}) are included so the zh/en equality
     *  assertion covers them too. */
    private static Set<String> perfbenchKeys(String json) {
        Matcher m = Pattern.compile("\"" + Pattern.quote(PFX) + "perfbench\\.[a-z0-9_.]+\"")
            .matcher(json);
        Set<String> keys = new TreeSet<>();
        while (m.find()) keys.add(m.group().replace("\"", ""));
        return keys;
    }
}
