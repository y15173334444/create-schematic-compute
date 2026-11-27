package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.GraphOp;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * 侧栏「性能测试」的编辑器侧驱动器：把纯状态机 {@link PerfBenchmark} 接到编辑器上
 * （建临时图 / 设相机与缩放 / 每帧采样 / 结束或取消后恢复 / 日志取证）。
 * 本类刻意保持**薄**——生命周期与数据全在 {@link PerfBenchmark} 里，这里只做与
 * {@link GraphEditor} / 渲染层的接线，因此无头单测覆盖不到（由源码锚测试钉接线）。
 *
 * <p>恢复不变量：**无论正常完成还是取消**，临时图、相机、缩放都会复位（{@link #restore()}）
 * ——否则测试视角会被临时视角书签或关屏提交存成用户状态。</p>
 *
 * <p>The editor-side driver of the sidebar "performance test": it wires the pure state
 * machine {@link PerfBenchmark} to the editor (build the temporary graph / set camera and
 * zoom / sample each frame / restore on finish or cancel / log for evidence gathering).
 * The class is deliberately <b>thin</b> — lifecycle and data live in {@link PerfBenchmark};
 * this only wires it to {@link GraphEditor} and the render layer, so it is not headless
 * testable (source-anchor tests pin the wiring instead).</p>
 *
 * <p>Restore invariant: <b>on normal completion and on cancel alike</b> the temporary graph,
 * camera and zoom are reset ({@link #restore()}) — otherwise the test view would be persisted
 * as user state by the temporary-view bookmark or the close-commit path.</p>
 *
 * <p><b>可见性</b>：本类与 {@link GraphEditor#perfBench} 保持包内可见；跨包的宿主屏
 * （{@code blocks/*}）不直接读它——{@link AbstractGraphScreen#isPerfTestRunning()} 与
 * {@link AbstractGraphScreen#cancelPerfTestIfRunning()} 是给子类屏 / 外层包装屏的窄面
 * （子类输入锁与便携终端包装屏 resize 用），不为此公开运行器成员。
 * <b>Visibility</b>: the class and {@link GraphEditor#perfBench} stay package-private; the
 * cross-package host screens ({@code blocks/*}) never read them directly — the narrow faces
 * {@link AbstractGraphScreen#isPerfTestRunning()} and
 * {@link AbstractGraphScreen#cancelPerfTestIfRunning()} serve subclass screens (input locks)
 * and wrapper screens (portable-terminal resize), so the runner members stay unexposed.</p>
 */
final class PerfBenchDriver {

    private static final Logger LOGGER = LoggerFactory.getLogger(PerfBenchDriver.class);

    private final GraphEditor ed;
    private final PerfBenchmark bench = new PerfBenchmark();

    /** 起测前的相机 / 缩放快照（完成后 / 取消后都靠它复位）。
     *  Camera / zoom snapshot taken at start (restored on finish and on cancel). */
    private float savedCamX, savedCamY, savedZoom;
    /** 临时图是否已挂到编辑器（决定 restore 是否需要摘图）。
     *  Whether the temporary graph is attached to the editor (decides if restore must detach it). */
    private boolean sceneGraphActive;
    /** 最近一轮完成的结果（不可变快照；取消后为空）。 / The last completed round's results
     *  (immutable snapshot; empty after a cancel). */
    private List<PerfBenchmark.Result> lastResults = List.of();
    /** 最近一轮是否被取消（UI 显示「已取消」用；下一次 start 清掉）。
     *  Whether the last round was cancelled (drives the UI's "Cancelled" line; cleared by
     *  the next start). */
    private boolean lastAborted;
    /** 当前正在测 / 刚搭好的场景（未运行 / 已完成 = null）。 / The scene currently being
     *  measured / just built (null when not running / finished). */
    private PerfBenchmark.Scene currentScene;
    /** 起测前的用户选中（完成后 / 取消后恢复；其余临时浮层不恢复）。
     *  The user's selection before the run (restored on finish and on cancel; other transient
     *  overlays are not restored). */
    private GraphNode savedSelectedNode;
    private List<GraphNode> savedSelectedNodes = List.of();
    /** 本轮测试期间窗口是否曾失去焦点（失焦/不可见会改变 swap 节拍与 OS 调度，可能压低
     *  读数；完成时落日志警告，作为「后几景数字偏低」的取证线索）。
     *  Whether the window lost focus during this round (focus/visibility changes swap pacing
     *  and OS scheduling and can depress the numbers; a warning lands in the log at the end as
     *  evidence for suspicious later scenes). */
    private boolean sawFocusLoss;
    /** 测试期间被图 op 出口拦下的用户 op（开测前 <1 RTT 内在途编辑的 ACK 补发等）：暂存到
     *  restore 后经统一出口重放，不丢数据、也不在测试期污染服务端权威。
     *  User ops stopped by the graph-op outlet during a test (late ACK flushes for edits made
     *  just before starting, etc.): queued and replayed through the unified outlet after
     *  restore — no data loss and no server-authority pollution during the test. */
    private final java.util.ArrayDeque<GraphOp> refusedOps = new java.util.ArrayDeque<>();

    PerfBenchDriver(GraphEditor ed) {
        this.ed = ed;
    }

    /**
     * 开始（或重开）一轮性能测试。运行中重复调用是空操作。
     * Starts (or restarts) a round. Repeated calls while running are no-ops.
     *
     * <p>先把未提交草稿落定（复用关屏提交，幂等）：测试期间图被临时图替换，草稿不能丢。
     * First commits unsynced drafts (reusing the close-commit path, idempotent): the graph is
     * swapped for a temporary one during the test, so drafts must not be lost.</p>
     *
     * <p>再清掉临时浮层 / 用户选中（见 {@link #clearTransientUi()}）：它们是画布上的额外绘制
     * 成本，会直接污染 canvas 样本；选中还按 id 比较，会点亮临时图里同 id 的抽象节点。
     * Then clears the transient overlays / user selection (see {@link #clearTransientUi()}):
     * they add canvas draw cost and poison the canvas samples, and the id-compared selection
     * would light up same-id scratch nodes.</p>
     */
    void start() {
        if (bench.isRunning()) return;
        ed.commitPendingEditsForClose();
        // 测量前的 UI 清理（选中先存快照，restore 时还给用户）。
        // UI cleanup before measuring (snapshot the selection first; restore hands it back).
        clearTransientUi();
        savedCamX = ed.camX;
        savedCamY = ed.camY;
        savedZoom = ed.zoom;
        lastResults = List.of();
        lastAborted = false;
        currentScene = null;
        sawFocusLoss = false;
        refusedOps.clear();
        bench.start(System.nanoTime());
    }

    /**
     * 测量前的一次性 UI 清理：关掉会叠加绘制的临时浮层（加节点菜单 / 热栏弹窗 / 取色器 /
     * 导入导出对话框 / 书签命名对话框 / 书签浮窗）并清空选中。这些都不是用户数据，只影响
     * 画布绘制成本与选中高亮；选中快照由 {@link #start()} 保存、{@link #restore()} 恢复。
     * One-shot UI cleanup before measuring: closes the transient overlays that add draw cost
     * (add-node menu / hotbar popup / colour picker / import-export dialogs / bookmark name
     * dialog / bookmark flyout) and clears the selection. None of it is user data — it only
     * affects canvas draw cost and selection highlighting; the selection snapshot is saved by
     * {@link #start()} and restored by {@link #restore()}.
     */
    private void clearTransientUi() {
        savedSelectedNode = ed.selectedNode;
        savedSelectedNodes = List.copyOf(ed.selectedNodes);
        ed.showMenu = false;
        ed.hotbarNode = null;
        ed.showExportDialog = false;
        ed.showImportDialog = false;
        ed.colorPicker.close();
        // 命名对话框开着就按「点外部 = 取消」关掉（无对话框时是纯空操作）。
        // An open bookmark-name dialog is cancelled via the "click outside = cancel" path
        // (a pure no-op when no dialog is open).
        ed.viewBookmarks.handleNameDialogClick(-10000, -10000);
        if (ed.viewBookmarks.panelVisible()) ed.viewBookmarks.closePanel();
        ed.selectedNode = null;
        ed.selectedNodes.clear();
        // 展开态也清掉：临时图节点 id 从 1 起，用户展开集合里的 id 会撞号；而且测试中
        // 每条「按 nodeEditStatesById 遍历」的旁路（如手柄轮询）都不该再看到用户输入控件。
        // 恢复时由 restoreOrRebuildEditStates 按节点 n.expanded 标志重建（草稿已在 start
        // 的 commitPendingEditsForClose 落定，不丢数据）。
        // Also clear the expanded state: scratch node ids start at 1 and collide with the
        // user's expanded id set, and no "iterate nodeEditStatesById" bypass (e.g. gamepad
        // polling) should see user input controls mid-test. On restore the panels are rebuilt
        // from the node.expanded flags (drafts were committed by start's
        // commitPendingEditsForClose, so nothing is lost).
        ed.expandedNodeIds.clear();
        ed.nodeEditStatesById.clear();
    }

    /**
     * 渲染前调用：有景待建则搭临时图并对准相机 / 设缩放。只做接线，不做测量判定。
     * Called before the render: when a scene needs building, swap in the temporary graph and
     * aim the camera / set the zoom. Wiring only — the measurement decisions live in the bench.
     *
     * @param nowNs 本帧墙钟（纳秒，注入） / this frame's wall clock (ns, injected)
     */
    void beforeRender(long nowNs) {
        PerfBenchmark.Scene s = bench.takeSceneToBuild(nowNs);
        if (s == null) return;
        ed.setPerfTestGraph(GraphPerfScene.build(s.nodes()));
        sceneGraphActive = true;
        // 相机取场景中心的相反数（与旧 F10 相机数学同源）：场景中心落在屏幕中央。
        // Camera = negated scene centre (same maths as the old F10 camera): the scene centre
        // lands in the middle of the screen.
        float[] c = GraphPerfScene.center(s.nodes());
        ed.camX = -c[0];
        ed.camY = -c[1];
        ed.zoom = s.zoom();
        currentScene = s;
    }

    /**
     * 渲染后调用：喂一帧样本；整轮完成时收结果、恢复用户图 / 相机 / 缩放并落日志。
     * Called after the render: feeds one frame sample; when the round finishes it collects
     * the results, restores the user graph / camera / zoom and dumps the log.
     *
     * @param nowNs    本帧墙钟（纳秒） / this frame's wall clock (ns)
     * @param frameNs  帧间隔（纳秒；0 = 无样本） / frame delta (ns; 0 = no sample)
     * @param canvasNs canvas 段耗时（纳秒；&lt;0 = 无样本） / canvas-segment cost (ns; &lt;0 = no sample)
     */
    void afterRender(long nowNs, long frameNs, long canvasNs) {
        bench.frame(nowNs, frameNs, canvasNs);
        // 注意：最后一景收尾时 frame() 已把 running 置 false、finished 置 true——**不能**在
        // 这里以 isRunning() 提前返回，否则结果收集 / restore / 日志整条完成路径被挡死
        // （临时图与测试相机会永久留在编辑器里）。
        // Careful: closing the last scene makes frame() clear running and set finished — this
        // method must NOT early-return on isRunning(), otherwise result collection / restore /
        // the log are all skipped (the temporary graph and the test camera would stay behind).
        if (bench.isRunning() && !Minecraft.getInstance().isWindowActive()) sawFocusLoss = true;
        if (!bench.isFinished()) return;
        lastResults = List.copyOf(bench.results());
        restore();
        currentScene = null;
        logReport();
    }

    /**
     * 取消当前轮并恢复（未运行时空操作）。{@code lastAborted} 置真供 UI 显示「已取消」。
     * Cancels the round and restores (no-op when not running). {@code lastAborted} turns
     * true so the UI can show "Cancelled".
     */
    void cancel() {
        if (!bench.isRunning()) return;
        bench.cancel();
        lastAborted = true;
        currentScene = null;
        restore();
    }

    /**
     * 恢复用户图 / 相机 / 缩放（幂等）：临时图摘掉、相机与缩放回到起测快照。完成与取消
     * 两条路径都必须经过这里。
     * Restores the user graph / camera / zoom (idempotent): detach the temporary graph and
     * put the camera and zoom back to the start snapshot. Both the finish and cancel paths
     * must come through here.
     */
    void restore() {
        if (sceneGraphActive) {
            ed.setPerfTestGraph(null);
            sceneGraphActive = false;
        }
        ed.camX = savedCamX;
        ed.camY = savedCamY;
        ed.zoom = savedZoom;
        // 选中按 **id 从用户图重取**（幂等：saved 只在 start 覆盖）：测中可能发生整图替换
        // （全量同步），保存的对象会悬空；重取不到（节点已被删）就不恢复。其余临时浮层不恢复。
        // Hand the selection back by **refetching the id from the user graph** (idempotent —
        // the snapshot only changes on start): a wholesale graph replacement (full sync) during
        // the test would leave the saved objects dangling; a missing node (deleted meanwhile) is
        // simply not restored. Other transient overlays are not restored.
        var g = ed.userGraph();
        ed.selectedNode = g == null ? null : liveSelection(g, savedSelectedNode);
        ed.selectedNodes.clear();
        if (g != null) {
            for (GraphNode n : savedSelectedNodes) {
                GraphNode live = g.findNode(n.id);
                if (live != null) ed.selectedNodes.add(live);
            }
        }
        // 测试期间被 op 出口拦下的用户 op 在恢复后重放（临时图已摘、守卫不触发）。
        // Replay user ops stopped by the outlet during the test (temporary graph detached, so
        // the guard no longer fires).
        flushRefusedOps();
    }

    /** 测试期间被图 op 出口拦下的 op 先入队（见 {@link #refusedOps}）。
     *  Queues an op stopped by the graph-op outlet during a test (see {@link #refusedOps}). */
    void refuseOp(GraphOp op) {
        if (op != null) refusedOps.addLast(op);
    }

    /** 重放被拦下的用户 op：经 {@link GraphEditor#sendOp} 统一出口（保留待 ACK 临时 id 的
     *  挂起 / 重写语义）。断连 / 换屏触发的 restore 也会走到这里——连接已不存在时直接丢弃
     *  并记日志（vanilla 的断连顺序下理论上不会命中，但重放路径不该依赖那个时序）。
     *  Replays the stopped user ops through the unified {@link GraphEditor#sendOp} outlet (the
     *  pending-temp-id hold/rewrite semantics are kept). A restore triggered by a disconnect /
     *  screen swap also lands here — with no connection the queue is dropped and logged (vanilla
     *  disconnect ordering should never hit it, but the replay path must not depend on that). */
    private void flushRefusedOps() {
        if (refusedOps.isEmpty()) return;
        if (Minecraft.getInstance().getConnection() == null) {
            LOGGER.warn("[PerfBench] dropping {} queued graph op(s): the client is no longer "
                + "connected", refusedOps.size());
            refusedOps.clear();
            return;
        }
        for (GraphOp op : refusedOps) ed.sendOp(op);
        refusedOps.clear();
    }

    /** 按 id 从用户图取回选中对象（找不到返回 null）。 / Refetches a selection object by id
     *  from the user graph (null when absent). */
    private static GraphNode liveSelection(NodeGraph g, GraphNode saved) {
        return saved == null ? null : g.findNode(saved.id);
    }

    /** 是否运行中（包内读面；跨包子类屏经 {@link AbstractGraphScreen#isPerfTestRunning()}
     *  窄面查询，不直接触达本类）。
     *  Whether a round is running (the package-private read face; cross-package subclass
     *  screens query the {@link AbstractGraphScreen#isPerfTestRunning()} narrow face instead). */
    boolean isRunning() {
        return bench.isRunning();
    }

    /** 是否有上一轮完成的结果（取消后为 false）。 / Whether the last round completed with
     *  results (false after a cancel). */
    boolean hasLastResults() {
        return !lastResults.isEmpty();
    }

    /** 上一轮是否被取消。 / Whether the last round was cancelled. */
    boolean lastAborted() {
        return lastAborted;
    }

    /** 上一轮完成的结果（不可变）。 / The last completed round's results (immutable). */
    List<PerfBenchmark.Result> lastResults() {
        return lastResults;
    }

    /** 当前场景（未运行 / 已完成 = null）。 / The current scene (null when not running / finished). */
    PerfBenchmark.Scene currentScene() {
        return currentScene;
    }

    /** 当前景序号（1-based；未 start 为 0）。 / Current scene number (1-based; 0 before start). */
    int sceneNumber() {
        return bench.sceneIndex() + 1;
    }

    /** 协议景数。 / The number of protocol scenes. */
    int sceneCount() {
        return bench.sceneCount();
    }

    /** 整轮剩余估计（纳秒）。 / Estimated round remainder (ns). */
    long remainingNs(long nowNs) {
        return bench.remainingNs(nowNs);
    }

    /** 当前景已过时长（纳秒，含预热）。 / Current scene's elapsed time (ns, warmup included). */
    long sceneElapsedNs(long nowNs) {
        return bench.sceneElapsedNs(nowNs);
    }

    /** 每景预热时长（纳秒）。 / Per-scene warmup (ns). */
    long warmupNs() {
        return bench.warmupNs();
    }

    /** 每景测量时长（纳秒）。 / Per-scene measurement window (ns). */
    long measureNs() {
        return bench.measureNs();
    }

    /**
     * 无 GUI 取证的落日志：环境（物理窗口 / GUI 尺寸 / GUI scale / 焦点 / 文字 LOD / F9 HUD /
     * VSync / 帧率上限警告）+ 每行 TSV。物理尺寸与 GUI scale 是「240px 高」结论的前提，
     * 焦点记录只作取证线索（失焦/不可见会改变 swap 节拍与 OS 调度，可能影响读数）。
     * Reports to the log for GUI-less evidence gathering: the environment (physical window /
     * GUI size / GUI scale / focus / text LOD / F9 HUD / VSync / frame-cap warnings) plus every
     * TSV line. The physical size and GUI scale are the premise of the "240-px tall" layout
     * conclusion; the focus flag is evidence only (focus/visibility changes swap pacing and OS
     * scheduling and can affect the numbers).
     */
    private void logReport() {
        var mc = Minecraft.getInstance();
        var window = mc.getWindow();
        var screen = ed.host.asScreen();
        LOGGER.info("[PerfBench] window={}x{} gui={}x{} guiScale={} focusLostDuringRun={} "
                + "textLod={} hud={} vsync={} fpsCap={}",
            window.getWidth(), window.getHeight(), screen.width, screen.height,
            window.getGuiScale(), sawFocusLoss, EditorPerfSettings.textLod(),
            AbstractGraphScreen.perfHudOn(), vsyncOn(), fpsCap());
        if (vsyncOn())
            LOGGER.warn("[PerfBench] VSync is on — the FPS numbers are capped, disable it before testing");
        if (fpsCapped())
            LOGGER.warn("[PerfBench] framerate is capped at {} — set it to unlimited before testing", fpsCap());
        if (sawFocusLoss)
            LOGGER.warn("[PerfBench] the window lost focus during the run — focus/visibility can "
                + "affect swap pacing and OS scheduling; treat the scenes measured after it with caution");
        for (String line : PerfBenchmark.toTsv(lastResults).split("\n", -1))
            LOGGER.info("[PerfBench] {}", line);
    }

    // ── 前置条件判定单源（侧栏警告行与日志共用）/ single-source precondition checks
    //    (shared by the sidebar warning row and the log) ──

    /** VSync 是否开启。 / Whether VSync is on. */
    static boolean vsyncOn() { return Minecraft.getInstance().options.enableVsync().get(); }

    /** 帧率上限（MC 的 260 = 无限档）。 / The framerate cap (260 = vanilla's unlimited). */
    static int fpsCap() { return Minecraft.getInstance().options.framerateLimit().get(); }

    /** 帧率是否被设了上限（< 无限档）。 / Whether the framerate is capped (below unlimited). */
    static boolean fpsCapped() { return fpsCap() < Options.UNLIMITED_FRAMERATE_CUTOFF; }
}
