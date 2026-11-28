package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.GraphOp;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * 侧栏「性能测试」的编辑器侧驱动器：把纯状态机 {@link PerfBenchmark} 与相机路径
 * {@link PerfCameraPath} 接到编辑器上（每帧建临时图 / 推相机 / 采样 / 结束或取消后恢复 /
 * 日志取证），并画运镜期间屏幕顶部的 HUD（黑场过渡 / 进度条 / 镜头字幕 / Esc 提示）。
 * 测量协议与采样由 {@link PerfBenchmark} 承担；这里保留最近完成的报告，并负责与
 * {@link GraphEditor} / 渲染层的接线（由源码锚测试钉接线）。
 *
 * <p><b>相机</b>：每帧按当前章的 {@link PerfBenchmark#cameraProgress(long)} 用
 * {@link PerfCameraPath} 求缩放与归一化平移，再换算成编辑器的世界坐标相机——缩放连续推拉、
 * 平移沿节点海持续漂移，**没有静止帧**。过渡段（TRANSITION）按换场中点分两段：中点前
 * {@code cameraProgress}=1、相机冻结在旧章终点（此时 {@link PerfBenchmark#currentChapter()}
 * 仍指旧章）；中点后 {@link PerfBenchmark#transitionSwapped()} 为真、{@code cameraProgress}=0，
 * 立即改用 {@code currentChapter()} 的新章起点相机——新场景在仍然全黑的换场帧就位，于是淡入的
 * 每一帧都属于新场景，全亮时不再有硬跳。</p>
 *
 * <p>恢复不变量：**无论正常完成还是取消**，临时图、相机、缩放都会复位（{@link #restore()}）
 * ——否则测试视角会被临时视角书签或关屏提交存成用户状态。</p>
 *
 * <p>The editor-side driver of the sidebar "performance test": it wires the pure state
 * machine {@link PerfBenchmark} and the camera path {@link PerfCameraPath} to the editor
 * (rebuild the scratch graph per chapter / drive the camera per frame / sample each frame /
 * restore on finish or cancel / log for evidence gathering) and draws the cinematic HUD
 * (black fade, progress bar, monitor-style FPS-trend chart with the live 1% low, shot caption,
 * Esc hint). The protocol and sampling live in {@link PerfBenchmark}; this driver retains the
 * last completed report and wires the core to {@link GraphEditor} and the render layer
 * (source-anchor tests pin the wiring).</p>
 *
 * <p><b>Camera</b>: every frame maps {@link PerfBenchmark#cameraProgress(long)} through
 * {@link PerfCameraPath} to the zoom and normalised pan and converts them into the editor's
 * world-space camera — continuous zoom push/pull and a camera that keeps panning over the
 * node sea, <b>never a still frame</b>. The TRANSITION phase splits at the swap midpoint:
 * before it {@code cameraProgress}=1 and the camera is frozen at the old chapter's end
 * ({@link PerfBenchmark#currentChapter()} still names the old chapter); after it
 * {@link PerfBenchmark#transitionSwapped()} is true and {@code cameraProgress}=0, so the new
 * chapter's start camera from {@code currentChapter()} is applied at once — the new scene is in
 * place on the still-black swap frame, every faded-in frame belongs to it, and there is no hard
 * jump at full brightness.</p>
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

    /** 无结果时的汇总（避免 null 分支；数值全 0）。 / Empty summary (no null branches; all
     *  zeros). */
    private static final PerfBenchmark.Summary ZERO_SUMMARY =
        new PerfBenchmark.Summary(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);

    /** 镜头字幕的渐入 / 渐出时长（纳秒）：前 200ms 渐入、最后 300ms 渐出。
     *  Shot-caption fade-in / fade-out (ns): 200ms in, the last 300ms out. */
    private static final long CAPTION_FADE_IN_NS = 200_000_000L;
    private static final long CAPTION_FADE_OUT_NS = 300_000_000L;

    /** 顶部 HUD 条高（像素）：三行——标题 / 整轮进度 + 实时 FPS / 实时读数（FPS · 1% low ·
     *  帧时间）。帧率走势图独立成左下小窗（{@link #HUD_TREND_WIN_W} × {@link #HUD_TREND_WIN_H}）。
     *  Top HUD bar height (px): three rows — title / round progress + live FPS / live readout
     *  (FPS · 1% low · frame time). The FPS trend lives in its own bottom-left window
     *  ({@link #HUD_TREND_WIN_W} × {@link #HUD_TREND_WIN_H}). */
    private static final int HUD_BAR_H = 46;

    /** 帧率走势小窗尺寸（像素）：独立窗口（左下），内部走势区高 56px、46 格细条——与侧栏
     *  监视器的「细高」走势图同款。 / FPS-trend window size (px): a standalone window at the
     *  bottom-left; its chart area is 56px tall with 46 thin bars — the same tall/narrow look as
     *  the sidebar monitor's trend. */
    private static final int HUD_TREND_WIN_W = 172;
    private static final int HUD_TREND_WIN_H = 80;
    /** 走势小窗内条形图区域高（像素）：条高 = {@code min(fps, cap) / cap × 本值}（监视器同款
     *  56px，细高）。 / Bar-chart area height inside the trend window: bar height =
     *  {@code min(fps, cap) / cap × this} (the monitor's 56px tall/narrow look). */
    private static final int HUD_TREND_AREA_H = 56;

    /** 1% low 叠加条的颜色（蓝）：与绿色帧率柱区分；走势小窗与侧栏报告页的章节走势条共用
     *  同一色（包内可见）。 / The 1% low overlay colour (blue), contrasted against the green FPS
     *  bars; shared by the trend window and the report page's chapter bar ticks (package-visible
     *  on purpose). */
    static final int LOW1_BLUE = 0xFF4FA3FF;

    /** 报告使用的起测环境。 / The report's environment at the start of its round. */
    record ReportEnvironment(int width, int height, boolean textLod, boolean vsyncOn,
                             boolean fpsCapped, int fpsCap) {}

    private record StartEnvironment(ReportEnvironment report, int windowWidth, int windowHeight,
                                    double guiScale, boolean hudOn) {}

    /** 完成轮的核心不再重用，保留原始帧样本供报告按需分桶。
     *  A finished core is never reused; it keeps the frame samples for arbitrary histogram buckets. */
    private record CompletedReport(List<PerfBenchmark.Result> results, PerfBenchmark.Summary summary,
                                   boolean focusLost, StartEnvironment environment,
                                   PerfBenchmark finishedBench) {}

    private final GraphEditor ed;
    private PerfBenchmark bench = new PerfBenchmark();
    /** 仅在整轮完成时一次性发布。 / Published in one assignment, only on completion. */
    private CompletedReport completedReport;
    private StartEnvironment startEnvironment;

    /** 起测前的相机 / 缩放快照（完成后 / 取消后都靠它复位）。
     *  Camera / zoom snapshot taken at start (restored on finish and on cancel). */
    private float savedCamX, savedCamY, savedZoom;
    /** 临时图是否已挂到编辑器（决定 restore 是否需要摘图）。
     *  Whether the temporary graph is attached to the editor (decides if restore must detach it). */
    private boolean sceneGraphActive;
    /** 当前章的临时图场景中心（建场时记录；相机每帧围绕它推拉 / 平移）。
     *  Scene centre of the current chapter's scratch graph (recorded on build; the camera pans
     *  around it every frame). */
    private float[] chapterCenter;
    /** 最近一轮是否被取消（UI 显示「已取消」用；下一次 start 清掉）。
     *  Whether the last round was cancelled (drives the UI's "Cancelled" line; cleared by
     *  the next start). */
    private boolean lastAborted;
    /** 起测时的整轮总时长（纳秒）：HUD 全轮进度 = 1 − remaining / 本值。
     *  Whole-round duration captured at start (ns): the HUD's overall progress =
     *  1 − remaining / this. */
    private long runTotalNs = 1L;
    /** 起测前的用户选中（完成后 / 取消后恢复；其余临时浮层不恢复）。
     *  The user's selection before the run (restored on finish and on cancel; other transient
     *  overlays are not restored). */
    private GraphNode savedSelectedNode;
    private List<GraphNode> savedSelectedNodes = List.of();
    /** 本轮测试期间窗口是否曾失去焦点（失焦/不可见会改变 swap 节拍与 OS 调度，可能压低
     *  读数；完成时落日志警告，并作为评分卡的第二条警告行显示）。
     *  Whether the window lost focus during this round (focus/visibility changes swap pacing
     *  and OS scheduling and can depress the numbers; logged at the end and shown as the
     *  scorecard's second warning row). */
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
        lastAborted = false;
        chapterCenter = null;
        sawFocusLoss = false;
        refusedOps.clear();
        // 已完成的核心归报告，不再清样本；未完成（包括取消）的核心可以重用。
        // The report owns the finished core and its samples; an unfinished core can be reused.
        if (bench.isFinished()) bench = new PerfBenchmark();
        startEnvironment = captureStartEnvironment();
        bench.start(System.nanoTime());
        // 全轮进度分母：起测后立刻读「整轮剩余」= 协议总时长（≈38.6s）；HUD 进度 =
        // 1 − remaining/full（核心的 remainingNs 就是剩余时间，起点即总时长）。
        // Overall-progress denominator: right after start, remaining = the round duration
        // (≈38.6s); HUD progress = 1 − remaining/full (the core's remainingNs is the time left).
        runTotalNs = Math.max(1L, bench.remainingNs(System.nanoTime()));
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
        // 刚保存 / 导入后的绿色反馈条（存活 1–2s）会叠在录屏开场：测前直接掐掉（都不是用户数据）。
        // The green "saved / imported" feedback banners (alive for 1–2s) would sit on top of the
        // recording's opening: kill them before measuring (they are not user data).
        ed.saveFeedbackUntil = 0;
        ed.importFeedbackUntil = 0;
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
     * 渲染前调用：有章待建则换临时图并记下场景中心；随后**每帧**按当前章推相机
     * （过渡段冻结，见类注释）。只做接线，不做测量判定。
     * Called before the render: when a chapter needs building, swap in the scratch graph and
     * record its centre; then drive the camera every frame from the current chapter (frozen
     * during the transition, see the class Javadoc). Wiring only — measurement decisions live
     * in the bench.
     *
     * @param nowNs 本帧墙钟（纳秒，注入） / this frame's wall clock (ns, injected)
     */
    void beforeRender(long nowNs) {
        // 未运行（完成 / 取消后）不碰相机：否则每帧都会把测试相机重新写回编辑器。
        // Not running (after finish/cancel): do not touch the camera — otherwise the test
        // camera would be written back into the editor on every frame.
        if (!bench.isRunning()) return;
        PerfBenchmark.Chapter c = bench.takeChapterToBuild(nowNs);
        if (c != null) {
            ed.setPerfTestGraph(GraphPerfScene.build(c.nodes()));
            sceneGraphActive = true;
            chapterCenter = GraphPerfScene.center(c.nodes());
        }
        // 过渡段中点前冻结旧章相机：此时 cameraProgress 被钉在 1、currentChapter 仍指旧章。
        // 中点后（transitionSwapped）继续往下：currentChapter() 已指向下一章、cameraProgress=0，
        // 立即把新章起点相机装到位——新场景在仍然全黑的换场帧就位，于是淡入的每一帧都属于新
        // 场景，唯一的相机跳变发生在 alpha≈1 的黑场处，全亮时不再有硬跳。
        // Freeze the old chapter's camera before the transition midpoint (cameraProgress pinned
        // at 1, currentChapter still names the old chapter). After the midpoint
        // (transitionSwapped) keep going: currentChapter() already names the next chapter and
        // cameraProgress=0, so the new chapter's start camera is installed at once — the new
        // scene is in place on the still-black swap frame, every faded-in frame belongs to it,
        // the only camera jump happens at alpha≈1, and there is no hard jump at full brightness.
        if (bench.phase() == PerfBenchmark.Phase.TRANSITION && !bench.transitionSwapped()) return;
        PerfBenchmark.Chapter cur = bench.currentChapter();
        if (cur == null || chapterCenter == null) return;
        float p = bench.cameraProgress(nowNs);
        float z = PerfCameraPath.zoomAt(cur, p);
        float[] pan = PerfCameraPath.panAt(cur, p);
        int w = ed.host.asScreen().width, h = ed.host.asScreen().height;
        // 归一化平移 → 屏幕像素偏移（横向占屏宽 32%、纵向占屏高 22%），再经 zoom 换算成世界
        // 位移；相机取「−场景中心 + 偏移」让场景中心落在屏幕中央 + 偏移处（c2s 的同一套换算）。
        // Normalised pan → screen-pixel offset (32% of the width, 22% of the height), then
        // converted to world units via zoom; the camera = −scene centre + offset so the scene
        // centre lands at the screen centre + offset (same transform as the editor's c2s).
        float dx = pan[0] * w * 0.32f;
        float dy = pan[1] * h * 0.22f;
        ed.zoom = z;
        ed.camX = -chapterCenter[0] + dx / z;
        ed.camY = -chapterCenter[1] + dy / z;
    }

    /**
     * 渲染后调用：喂一帧样本；整轮完成时收结果 / 汇总、恢复用户图 / 相机 / 缩放并落日志。
     * Called after the render: feeds one frame sample; when the round finishes it collects
     * the results and summary, restores the user graph / camera / zoom and dumps the log.
     *
     * @param nowNs    本帧墙钟（纳秒） / this frame's wall clock (ns)
     * @param frameNs  帧间隔（纳秒；0 = 无样本） / frame delta (ns; 0 = no sample)
     * @param canvasNs canvas 段耗时（纳秒；&lt;0 = 无样本） / canvas-segment cost (ns; &lt;0 = no sample)
     */
    void afterRender(long nowNs, long frameNs, long canvasNs) {
        if (startEnvironment == null) return;
        if (!Minecraft.getInstance().isWindowActive()) sawFocusLoss = true;
        bench.frame(nowNs, frameNs, canvasNs);
        // 注意：最后一章收尾时 frame() 已把 running 置 false、finished 置 true——**不能**在
        // 这里以 isRunning() 提前返回，否则结果收集 / restore / 日志整条完成路径被挡死
        // （临时图与测试相机会永久留在编辑器里）。
        // Careful: closing the last chapter makes frame() clear running and set finished — this
        // method must NOT early-return on isRunning(), otherwise result collection / restore /
        // the log are all skipped (the temporary graph and the test camera would stay behind).
        if (!bench.isFinished()) return;
        // UI 用列表身份识别新报告，不依赖不可变列表工厂是否复用实例。
        // The UI detects new reports by list identity; don't rely on immutable factory identity.
        var results = Collections.unmodifiableList(new ArrayList<>(bench.results()));
        CompletedReport report = new CompletedReport(results, bench.summary(),
            sawFocusLoss, startEnvironment, bench);
        completedReport = report;
        startEnvironment = null;
        restore();
        logReport(report);
    }

    /**
     * 取消当前轮并恢复（未运行时空操作）。{@code lastAborted} 供 UI 显示「已取消」；已完成报告不变。
     * Cancels the round and restores (no-op when not running). {@code lastAborted} lets the UI
     * show "Cancelled"; the completed report is unchanged.
     */
    void cancel() {
        if (!bench.isRunning()) return;
        bench.cancel();
        lastAborted = true;
        startEnvironment = null;
        chapterCenter = null;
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

    // ── 读面（HUD / 评分卡共用）/ read faces shared by the HUD and the scorecard ──

    /** 是否运行中（包内读面；跨包子类屏经 {@link AbstractGraphScreen#isPerfTestRunning()}
     *  窄面查询，不直接触达本类）。
     *  Whether a round is running (the package-private read face; cross-package subclass
     *  screens query the {@link AbstractGraphScreen#isPerfTestRunning()} narrow face instead). */
    boolean isRunning() {
        return bench.isRunning();
    }

    /** 是否已有完成报告。 / Whether a completed report is available. */
    boolean hasLastResults() {
        return completedReport != null;
    }

    /** 最近一次尝试是否被取消。 / Whether the most recent attempt was cancelled. */
    boolean lastAborted() {
        return lastAborted;
    }

    /** 最近完成的一轮是否曾失焦（报告警告行使用）。 / Whether the last completed round
     *  lost window focus (drives the report's warning row). */
    boolean lastFocusLost() {
        return completedReport != null && completedReport.focusLost();
    }

    /** 最近完成的结果（不可变；对象身份仅在新一轮完成时变化）。
     *  The last completed results (immutable; list identity changes only on a new completion). */
    List<PerfBenchmark.Result> results() {
        return completedReport == null ? List.of() : completedReport.results();
    }

    /** 最近完成的汇总（首轮完成前全 0）。 / The last completed summary (all zeros until
     *  the first completion). */
    PerfBenchmark.Summary summary() {
        return completedReport == null ? ZERO_SUMMARY : completedReport.summary();
    }

    /** 最近完成的一轮的起测环境，首轮完成前为 null。
     *  Start environment of the last completed round, or null before the first completion. */
    ReportEnvironment reportEnvironment() {
        return completedReport == null ? null : completedReport.environment().report();
    }

    /** 最近完成的一轮的全局帧样本直方图（桶数由调用方定）。
     *  The last completed round's global frame-sample histogram (caller picks the bucket count). */
    int[] frameTimeHistogram(int buckets) {
        return completedReport == null ? PerfBenchmark.frameTimeHistogram(List.of(), buckets)
            : completedReport.finishedBench().frameTimeHistogram(buckets);
    }

    /** 当前章序号（1-based；未 start 为 0）。 / Current chapter number (1-based; 0 before start). */
    int chapterNumber() {
        return bench.chapterIndex() + 1;
    }

    /** 协议章节数。 / The number of protocol chapters. */
    int chapterCount() {
        return bench.chapterCount();
    }

    /** 当前章（未开始 = null）。 / The current chapter (null before start). */
    PerfBenchmark.Chapter currentChapter() {
        return bench.currentChapter();
    }

    /** 当前阶段（start 前 null）。 / The current phase (null before start). */
    PerfBenchmark.Phase phase() {
        return bench.phase();
    }

    /** 整轮剩余估计（纳秒）。 / Estimated round remainder (ns). */
    long remainingNs(long nowNs) {
        return bench.remainingNs(nowNs);
    }

    /** 整轮进度 0..1：{@code 1 − remaining / runTotal}（clamp；未运行为 0）。
     *  Whole-round progress in 0..1: {@code 1 − remaining / runTotal} (clamped; 0 when not
     *  running). */
    float overallProgress(long nowNs) {
        if (!bench.isRunning() || runTotalNs <= 0) return 0f;
        float p = 1f - bench.remainingNs(nowNs) / (float) runTotalNs;
        return Math.max(0f, Math.min(1f, p));
    }

    /** 实时 FPS（最近 ≤30 帧环；未运行 / 无样本为 0）。 / Live FPS (last ≤30 frames; 0 when
     *  not running / no samples). */
    double liveFps() {
        return bench.liveFps();
    }

    /** 换场黑场透明度 0..1（仅过渡段非 0）。 / The swap black-fade opacity in 0..1 (non-zero
     *  only during the transition). */
    float fadeAlpha(long nowNs) {
        return bench.fadeAlpha(nowNs);
    }

    /** 当前章相机进度 0..1（WARMUP/MEASURE 线性；TRANSITION 中点前 1、中点后 0；未运行为 0）。
     *  HUD 字幕与外部取证读它，与相机应用同源。
     *  The current chapter's camera progress in 0..1 (linear across WARMUP/MEASURE; TRANSITION:
     *  1 before the swap midpoint, 0 after it; 0 when not running). The HUD caption and external
     *  evidence read it; same source as the camera application. */
    float cameraProgress(long nowNs) {
        return bench.cameraProgress(nowNs);
    }

    // ── HUD（MC 侧渲染；黑场 / 顶部条 / 镜头字幕 / Esc 提示）──────────────────────────
    //    在 {@link AbstractGraphScreen#render} 里画于 canvas 计时结束之后、afterRender 之前：
    //    HUD 成本不进 canvas 样本，且收尾帧也能画出最后一眼。全部文案走 I18n。
    // ── HUD (MC-side rendering: fade / top bar / shot caption / Esc hint) ──
    //    Drawn in AbstractGraphScreen.render after the canvas timer closed and before
    //    afterRender: the HUD cost never enters the canvas samples, and the closing frame
    //    still draws a last look. Every label goes through I18n.

    /**
     * 画运镜期间的 HUD（未运行时空操作）。
     * Draws the in-run HUD (no-op when not running).
     *
     * <ol>
     *   <li>黑场过渡：整屏按 {@link PerfBenchmark#fadeAlpha(long)} 铺黑（换场在最黑时发生）。</li>
     *   <li>顶部 HUD 条（三行）：第一行标题 · 第 i/n 段 · 镜头名 · 节点/缩放；第二行整轮进度条
     *       + 剩余 + 实时 FPS；第三行实时读数（{@link #drawReadoutRow}：FPS + <b>1% low</b> +
     *       帧时间均值/峰值）。</li>
     *   <li><b>左下角独立帧率走势小窗</b>（{@link #drawTrendWindow}）：监视器同款 46 格 × 250ms
     *       <b>细高</b>像素条形图（56px 高细条、历史格暗 / 最新格全亮、满格动态阶梯），自带背板 +
     *       描边 + 标题/满格刻度，视觉上与顶部 HUD 条是两个窗口。每帧约 46 次 fill，计入帧时间
     *       但不进 canvas 样本（HUD 画在 canvas 计时结束之后）。</li>
     *   <li>每章 WARMUP 前一段（实例预热时长 {@link PerfBenchmark#warmupNs()}）的中央大字镜头
     *       字幕（前 200ms 渐入、末 300ms 渐出）。</li>
     *   <li>右下角「Esc 取消」小字。</li>
     * </ol>
     * <ol>
     *   <li>Black fade: the whole screen goes black by {@link PerfBenchmark#fadeAlpha(long)}
     *       (the scene swap happens at the darkest point).</li>
     *   <li>Top HUD bar (three rows): row 1 title · shot i/n · shot name · nodes/zoom; row 2 the
     *       overall progress bar + time left + live FPS; row 3 the live readout
     *       ({@link #drawReadoutRow}: FPS + <b>1% low</b> + frame-time mean/peak).</li>
     *   <li><b>A standalone bottom-left FPS-trend window</b> ({@link #drawTrendWindow}): the
     *       monitor's 46-slot × 250ms <b>tall/narrow</b> pixel bar chart (56px-tall thin bars,
     *       dim history / lit newest, dynamic full scale) with its own backdrop + outline +
     *       title/cap, visually a second window next to the top HUD bar. About 46 fills per frame
     *       count toward frame time but never enter the canvas samples (the HUD draws after the
     *       canvas timer closed).</li>
     *   <li>A large centre shot caption for the first warmup window of every chapter's WARMUP
     *       (the instance value {@link PerfBenchmark#warmupNs()}; 200ms fade in, the last 300ms
     *       fade out).</li>
     *   <li>An "Esc to cancel" hint at the bottom right.</li>
     * </ol>
     *
     * @param g        渲染上下文 / rendering context
     * @param screenW  屏幕 GUI 宽 / the screen's GUI width
     * @param screenH  屏幕 GUI 高 / the screen's GUI height
     */
    void renderHud(GuiGraphics g, int screenW, int screenH) {
        if (!bench.isRunning()) return;
        long now = System.nanoTime();
        var mc = Minecraft.getInstance();
        var font = mc.font;

        // 1) 黑场过渡（先铺黑，HUD 再画在它之上——观众始终看得见进度）。
        //    Black fade first; the HUD goes on top so progress stays readable.
        float fade = bench.fadeAlpha(now);
        if (fade > 0f) {
            int alpha = Math.max(0, Math.min(255, Math.round(fade * 255f)));
            g.fill(0, 0, screenW, screenH, alpha << 24);
        }

        // 2) 顶部 HUD 条：居中、宽 min(560, 屏宽-40)、高 46、y=6（三行：标题 / 整轮进度 +
        //    实时 FPS / 实时读数含 1% low）。帧率走势图是左下角的独立小窗。
        //    Top HUD bar: centred, width min(560, screenW-40), height 46, y=6 (three rows:
        //    title / round progress + live FPS / live readout including the 1% low). The FPS
        //    trend is a standalone bottom-left window.
        int barW = Math.min(560, Math.max(0, screenW - 40));
        int barH = HUD_BAR_H;
        int barX = (screenW - barW) / 2;
        int barY = 6;
        g.fill(barX, barY, barX + barW, barY + barH, 0xA0101010);
        g.renderOutline(barX, barY, barW, barH, NodeRenderer.CSB());

        PerfBenchmark.Chapter cur = bench.currentChapter();
        PerfBenchmark.Phase phase = bench.phase();
        int n = Math.max(1, bench.chapterCount());
        int i = Math.min(Math.max(1, bench.chapterIndex() + 1), n);
        String line1;
        if (cur != null) {
            line1 = I18n.get("gui.create_schematic_compute.perfbench.hud_title")
                + "  ·  " + I18n.get("gui.create_schematic_compute.perfbench.hud_chapter", i, n)
                + "  ·  " + I18n.get(shotKey(cur.shot()))
                + "  ·  " + sceneText(cur);
        } else {
            line1 = I18n.get("gui.create_schematic_compute.perfbench.hud_title");
        }
        // 窄窗截断：HUD 行永不溢出条外（小窗 / 长语言都不破版）。
        // Narrow-window truncation: the HUD line never spills out of the bar (small windows
        // and long locales included).
        g.drawString(font, font.plainSubstrByWidth(line1, Math.max(0, barW - 12)),
            barX + 6, barY + 4, 0xFFEEEEEE, false);

        // 第二行：整轮进度条 + 剩余 m:ss + 实时 FPS（保留 1 位）。
        // Second row: overall progress bar + remaining m:ss + live FPS (1 decimal).
        int progX = barX + 6;
        int progW = Math.max(20, Math.min(180, (barW - 24) / 3));
        int progY = barY + 20;
        g.renderOutline(progX, progY, progW, 5, NodeRenderer.CSB());
        int fill = Math.round((progW - 2) * overallProgress(now));
        if (fill > 0) g.fill(progX + 1, progY + 1, progX + 1 + fill, progY + 4, NodeRenderer.ACC());
        String remain = I18n.get("gui.create_schematic_compute.perfbench.hud_remaining",
            mmss(bench.remainingNs(now)));
        int remX = progX + progW + 8;
        g.drawString(font, remain, remX, progY - 2, 0xFFCCCCCC, false);
        String fps = I18n.get("gui.create_schematic_compute.perfbench.hud_fps",
            String.format(Locale.ROOT, "%.1f", bench.liveFps()));
        int fpsX = barX + barW - 6 - font.width(fps);
        // 极窄窗口下剩余时间与实时 FPS 会撞车：优先保留剩余时间，FPS 放不下就不画。
        // On very narrow windows "time left" and the live FPS would collide: the time wins and
        // the FPS is skipped when it does not fit.
        if (fpsX > remX + font.width(remain) + 8) {
            g.drawString(font, fps, fpsX, progY - 2, NodeRenderer.CCT(), false);
        }

        // 第三行：实时读数（FPS · 1% low · 帧时间均值/峰值）；帧率走势图独立成左下小窗。
        // Row 3: live readout (FPS · 1% low · frame-time mean/peak); the FPS trend is its own
        // bottom-left window.
        drawReadoutRow(g, font, barX, barW, barY);
        drawTrendWindow(g, font, screenW, screenH);

        // 3) 镜头字幕：每章 WARMUP 的前一段（实例预热时长 {@link PerfBenchmark#warmupNs()}）
        //    在屏幕中央画大字 + 小字副标题（渐入 / 渐出时长见 CAPTION_FADE_*）。
        //    Shot caption: for the first warmup window of every WARMUP (the instance value
        //    {@link PerfBenchmark#warmupNs()}), a large title + a small subtitle at the screen
        //    centre (fade-in/out durations in CAPTION_FADE_*).
        if (phase == PerfBenchmark.Phase.WARMUP && cur != null) {
            long elapsed = bench.phaseElapsedNs(now);
            long captionNs = bench.warmupNs();
            if (elapsed < captionNs) {
                float alpha = Math.min(1f, elapsed / (float) CAPTION_FADE_IN_NS);
                long left = captionNs - elapsed;
                if (left < CAPTION_FADE_OUT_NS) {
                    alpha = Math.min(alpha, left / (float) CAPTION_FADE_OUT_NS);
                }
                int a = Math.max(0, Math.min(255, Math.round(alpha * 255f)));
                int color = (a << 24) | 0x00FFFFFF;
                String title = I18n.get(shotKey(cur.shot()));
                String sub = font.plainSubstrByWidth(sceneText(cur), Math.max(0, screenW - 16));
                var pose = g.pose();
                pose.pushPose();
                pose.translate(screenW / 2f, screenH / 2f - 26f, 0f);
                pose.scale(2f, 2f, 1f);
                g.drawString(font, title, -font.width(title) / 2, 0, color, true);
                pose.popPose();
                g.drawString(font, sub, (screenW - font.width(sub)) / 2, screenH / 2 + 8,
                    color, false);
            }
        }

        // 4) 右下角取消提示（输入锁已吞全部输入，Esc 是唯一取消入口）。
        //    Bottom-right cancel hint (the input lock swallows everything; Esc is the only
        //    cancel entry).
        String esc = I18n.get("gui.create_schematic_compute.perfbench.hud_esc");
        g.drawString(font, esc, screenW - 8 - font.width(esc), screenH - 12, 0xCCCCCCCC, false);
    }

    /** 顶部 HUD 第三行：实时读数（FPS · 1% low · 帧时间均值/峰值）。
     *  Third row of the top HUD: the live readout (FPS · 1% low · frame-time mean/peak).
     *
     *  <p>1% low 读 {@link PerfBenchmark#liveLow1Fps()}（最近 480 帧环），帧时间均值/峰值读
     *  480 帧历史环（{@link PerfBenchmark#frameHistoryNs(int)}）。先拼「FPS · 1% low」核心、
     *  帧时间注记放最后：超宽时先丢注记、核心保持完整（FPS 与 1% low 优先）。</p>
     *
     *  <p>The 1% low reads {@link PerfBenchmark#liveLow1Fps()} (the last 480-frame ring); the
     *  frame-time mean/peak reads the 480-frame history ring
     *  ({@link PerfBenchmark#frameHistoryNs(int)}). The "FPS · 1% low" core is built first and
     *  the frame-time note last: when too wide the note is dropped first and the core stays
     *  fully visible (FPS and 1% low rank first).</p> */
    private void drawReadoutRow(GuiGraphics g, net.minecraft.client.gui.Font font,
                                int barX, int barW, int barY) {
        // 无帧历史（刚 start / 首帧之前）不画读数：进度行之外没有可显示的数据。
        // No frame history yet (just started / before the first frame): draw no readout —
        // there is nothing beyond the progress row to show.
        int n = bench.frameHistoryCount();
        if (n <= 0 || barW < 40) return;
        int innerW = Math.max(0, barW - 12);

        // 实时读数用的帧时间统计：最近 ≤10 帧均值 + 历史窗口峰值。
        // Frame-time statistics for the readout: mean of the last ≤10 frames + the history
        // window's peak.
        long sum = 0;
        long peak = 0;
        int avgN = Math.min(10, n);
        for (int k = 0; k < n; k++) {
            long ns = bench.frameHistoryNs(k);
            if (ns > peak) peak = ns;
            if (k >= n - avgN) sum += ns;
        }
        double avgMs = sum / (double) avgN / 1e6;
        double peakMs = peak / 1e6;

        String fpsText = String.format(Locale.ROOT, "%.1f", bench.liveFps());
        String low1Text = String.format(Locale.ROOT, "%.1f", bench.liveLow1Fps());
        String core = I18n.get("gui.create_schematic_compute.perfbench.hud_fps", fpsText)
            + "  ·  "
            + I18n.get("gui.create_schematic_compute.perfbench.hud_low1", low1Text);
        String full = core + "  ·  " + I18n.get("gui.create_schematic_compute.perfbench.hud_frame",
            String.format(Locale.ROOT, "%.1f", avgMs),
            String.format(Locale.ROOT, "%.1f", peakMs));
        String readout = font.width(full) <= innerW
            ? full
            : font.plainSubstrByWidth(core, innerW);
        g.drawString(font, font.plainSubstrByWidth(readout, innerW), barX + 6, barY + 30,
            0xFFBBBBBB, false);
    }

    /** 左下角独立的帧率走势小窗：监视器同款**细高**条形图
     *  （{@link PerfBenchmark#HIST_SLOTS} 格 × {@link PerfBenchmark#HIST_SAMPLE_NS}，
     *  {@link #HUD_TREND_AREA_H}=56px 高的细条、历史格暗、最新一格全亮、满格动态阶梯）；
     *  自带背板 + 描边 + 标题/满格刻度，与顶部 HUD 条**视觉上分成两个窗口**。
     *  The standalone bottom-left FPS-trend window: the monitor's **tall/narrow** bar chart
     *  ({@link PerfBenchmark#HIST_SLOTS} slots × {@link PerfBenchmark#HIST_SAMPLE_NS},
     *  {@link #HUD_TREND_AREA_H}=56px-tall thin bars, dim history, lit newest slot, dynamic full
     *  scale); its own backdrop + outline + title/cap make it **a separate window** from the top
     *  HUD bar.
     *
     *  <p><b>数据源与口径单源</b>：走势值 / 格数 / 满格刻度全部来自
     *  {@link PerfBenchmark#fpsHistoryCount()}、{@link PerfBenchmark#fpsHistoryFps(int)} 与
     *  {@link PerfBenchmark#fpsHistogramCap(double)}——后者与监视器
     *  {@code GraphSidebar.fpsScale()} 同一刷新率阶梯，所以 HUD 与监视器面板的走势图读法一致。
     *  空窗口不落格；格数 0 时只画基线。</p>
     *
     *  <p><b>成本约定</b>：约 46 次 {@code fill}/帧 = 监视器同款代价，<b>接受</b>：计入帧时间、
     *  <b>不计入 canvas</b>（HUD 在 canvas 计时结束之后绘制）。</p>
     *
     *  <p><b>Single-source data</b>: trend values / slot count / full scale all come from
     *  {@link PerfBenchmark#fpsHistoryCount()}, {@link PerfBenchmark#fpsHistoryFps(int)} and
     *  {@link PerfBenchmark#fpsHistogramCap(double)} — the latter uses the same refresh-rate
     *  ladder as the monitor's {@code GraphSidebar.fpsScale()}, so both charts read the trend the
     *  same way. Empty windows do not land; with zero slots only the baseline is drawn.</p>
     *
     *  <p><b>Cost contract</b>: ~46 {@code fill} calls per frame — the monitor's own cost,
     *  <b>accepted</b>: it counts toward frame time and <b>never toward the canvas samples</b>
     *  (the HUD draws after the canvas timer closes).</p> */
    private void drawTrendWindow(GuiGraphics g, net.minecraft.client.gui.Font font,
                                 int screenW, int screenH) {
        // 太小/太矮的窗口放不下独立小窗：宁可不画，也不压中央字幕 / 右下取消提示。
        // Too small / too short for the standalone window: skip it rather than covering the
        // centre caption / bottom-right cancel hint.
        if (screenW < HUD_TREND_WIN_W + 24 || screenH < HUD_TREND_WIN_H + 70) return;
        int winX = 8;
        int winY = screenH - HUD_TREND_WIN_H - 8;
        g.fill(winX, winY, winX + HUD_TREND_WIN_W, winY + HUD_TREND_WIN_H, 0xA0101010);
        g.renderOutline(winX, winY, HUD_TREND_WIN_W, HUD_TREND_WIN_H, NodeRenderer.CSB());
        int innerW = HUD_TREND_WIN_W - 12;

        // 标题行：左「帧率走势」（与监视器同款文案）+ 右「满格 %s FPS」动态刻度。
        // Title row: "FPS trend" (same label as the monitor) on the left, the dynamic
        // "full scale %s FPS" cap on the right.
        int titleY = winY + 5;
        String trendLabel = I18n.get("gui.create_schematic_compute.perfmon.trend");
        g.drawString(font, trendLabel, winX + 6, titleY, 0xFF888888, false);
        int slots = bench.fpsHistoryCount();
        double fpsPeak = 0;
        for (int i = 0; i < slots; i++) fpsPeak = Math.max(fpsPeak, bench.fpsHistoryFps(i));
        int cap = PerfBenchmark.fpsHistogramCap(fpsPeak);
        String capText = I18n.get("gui.create_schematic_compute.perfmon.trend_cap", cap);
        // 窄窗下标签会撞车：满格刻度是可省略注记，放不下就不画（走势本身仍可读）。
        // The two labels could collide: the cap is a dispensable annotation, so it is skipped
        // when it does not fit (the trend itself stays readable).
        if (font.width(trendLabel) + 8 + font.width(capText) <= innerW) {
            g.drawString(font, capText, winX + HUD_TREND_WIN_W - 6 - font.width(capText),
                titleY, 0xFF666666, false);
        }

        // 监视器同款像素条形图：56px 高的细条、格宽浮点均分、**连续无缝**（每格画到下一格起点，
        // 避免格间暗缝被看成「中间空出来」）；历史格暗、最新一格全亮；空窗口只落基线。
        // 叠加：**1% low 蓝条**——当前 1% low FPS 位置横贯走势区的蓝色细条 + 蓝色数值标签，
        // 让走势与 1% low 同屏对比。
        // Monitor-style pixel bar chart: 56px-tall thin bars, float slot pitch, **contiguous**
        // (each bar reaches the next slot's start so inter-bar seams never read as holes); dim
        // history, lit newest slot; baseline only while no window has landed. Overlay: the
        // **1% low blue bar** — a blue strip across the chart at the current 1% low FPS plus a
        // blue value label, so the trend and the 1% low read together.
        int chartX = winX + 6;
        int baseY = winY + HUD_TREND_WIN_H - 6;
        g.fill(chartX, baseY, chartX + innerW, baseY + 1, NodeRenderer.PBR()); // 基线 / baseline
        if (slots <= 0 || innerW < PerfBenchmark.HIST_SLOTS) return;
        float slotW = innerW / (float) PerfBenchmark.HIST_SLOTS;
        int cursor = chartX;
        for (int i = 0; i < slots; i++) {
            double f = bench.fpsHistoryFps(i);
            int bh = f <= 0 ? 0
                : (int) Math.round(Math.min(f, cap) / (double) cap * HUD_TREND_AREA_H);
            if (bh > HUD_TREND_AREA_H) bh = HUD_TREND_AREA_H;
            int nextX = i == slots - 1
                ? chartX + innerW
                : chartX + Math.round((i + 1) * slotW);
            if (nextX <= cursor) nextX = cursor + 1;
            if (bh > 0) {
                g.fill(cursor, baseY - bh, nextX, baseY,
                    i == slots - 1
                        ? NodeRenderer.ACC()
                        : NodeRenderer.withAlpha(NodeRenderer.ACC(), 0x77));
            }
            cursor = nextX;
        }

        // 1% low 蓝条：横贯走势区的蓝色细条 + 右上蓝色数值（压在柱子上，先铺半透明黑底保证
        // 可读）。1% low 与顶部读数行同源（最近 480 帧环）。
        // 1% low blue bar: a blue strip across the chart plus a blue value at the right (drawn
        // over the bars with a translucent dark backing for legibility). Same source as the top
        // readout (the last 480-frame ring).
        double low1Fps = bench.liveLow1Fps();
        if (low1Fps > 0) {
            int lineY = baseY - (int) Math.round(
                Math.min(low1Fps, cap) / (double) cap * HUD_TREND_AREA_H);
            if (lineY < baseY && lineY >= winY + 16) {
                g.fill(chartX, lineY, chartX + innerW, lineY + 2, LOW1_BLUE);
                String low1Label = I18n.get("gui.create_schematic_compute.perfbench.hud_low1",
                    String.format(Locale.ROOT, "%.1f", low1Fps));
                int lw = font.width(low1Label);
                int lx = chartX + innerW - lw;
                int ly = lineY - 10;
                if (ly < winY + 16) ly = lineY + 3;
                if (lx >= chartX && ly + 8 <= baseY) {
                    g.fill(lx - 2, ly - 1, lx + lw + 2, ly + 9, 0xC0000000);
                    g.drawString(font, low1Label, lx, ly, LOW1_BLUE, false);
                }
            }
        }
    }

    /** 镜头名 i18n 键：{@code perfbench.shot.<snake_case>}。
     *  The shot-name i18n key: {@code perfbench.shot.<snake_case>}. */
    private static String shotKey(PerfBenchmark.Shot shot) {
        return "gui.create_schematic_compute.perfbench.shot."
            + shot.name().toLowerCase(Locale.ROOT);
    }

    /** 场景副标题：{@code 节点数 · 缩放 a→b}（HUD 第一行与中央字幕共用）。
     *  Scene subtitle: {@code nodes · zoom a→b} (shared by the HUD's first row and the centre
     *  caption). */
    private static String sceneText(PerfBenchmark.Chapter c) {
        return I18n.get("gui.create_schematic_compute.perfbench.hud_scene",
            c.nodes(), zoomText(c.zoomStart()), zoomText(c.zoomEnd()));
    }

    /** 缩放文案（去尾零：1.0 / 0.5 / 0.25 → "1" / "0.5" / "0.25"）。
     *  Zoom text (trailing zeros stripped). */
    private static String zoomText(float zoom) {
        String s = String.format(Locale.ROOT, "%.2f", zoom);
        while (s.endsWith("0")) s = s.substring(0, s.length() - 1);
        if (s.endsWith(".")) s = s.substring(0, s.length() - 1);
        return s;
    }

    /** 剩余时间格式化 mm:ss（Locale.ROOT，避免区域设置差异）。
     *  Remaining time as mm:ss (Locale.ROOT so no locale can reshape the separators). */
    private static String mmss(long ns) {
        long sec = Math.max(0L, ns) / 1_000_000_000L;
        return String.format(Locale.ROOT, "%d:%02d", sec / 60, sec % 60);
    }

    /** 起测时一次性读取 GUI 与日志环境。 / Captures the GUI and log environment once at start. */
    private StartEnvironment captureStartEnvironment() {
        var window = Minecraft.getInstance().getWindow();
        var screen = ed.host.asScreen();
        int cap = fpsCap();
        var report = new ReportEnvironment(screen.width, screen.height, EditorPerfSettings.textLod(),
            vsyncOn(), fpsCapped(cap), cap);
        return new StartEnvironment(report, window.getWidth(), window.getHeight(),
            window.getGuiScale(), AbstractGraphScreen.perfHudOn());
    }

    /**
     * 无 GUI 取证的落日志：环境（物理窗口 / GUI 尺寸 / GUI scale / 焦点 / 文字 LOD / F9 HUD /
     * VSync / 帧率上限警告）+ 整轮汇总行 + TSV 每行（表头 + 4 段）。
     * Reports to the log for GUI-less evidence gathering: the environment (physical window /
     * GUI size / GUI scale / focus / text LOD / F9 HUD / VSync / frame-cap warnings) plus the
     * round summary row and every TSV line (header + four chapters).
     */
    private void logReport(CompletedReport report) {
        StartEnvironment start = report.environment();
        ReportEnvironment env = start.report();
        LOGGER.info("[PerfBench] window={}x{} gui={}x{} guiScale={} focusLostDuringRun={} "
                + "textLod={} hud={} vsync={} fpsCap={}",
            start.windowWidth(), start.windowHeight(), env.width(), env.height(),
            start.guiScale(), report.focusLost(), env.textLod(), start.hudOn(), env.vsyncOn(), env.fpsCap());
        if (env.vsyncOn())
            LOGGER.warn("[PerfBench] VSync is on — the FPS numbers are capped, disable it before testing");
        if (env.fpsCapped())
            LOGGER.warn("[PerfBench] framerate is capped at {} — set it to unlimited before testing", env.fpsCap());
        if (report.focusLost())
            LOGGER.warn("[PerfBench] the window lost focus during the run — focus/visibility can "
                + "affect swap pacing and OS scheduling; treat the chapters measured after it with caution");
        // 整轮汇总（评分卡同源）：平均 FPS / 1% low / 全局 p50·p95·p99 / 抖动 σ / 卡顿帧 /
        // 最差段 FPS / canvas 平均·p95 / 总帧样本 / 评级。 / Round summary (same source as the
        // report page): avg FPS / 1% low / global p50·p95·p99 / jitter σ / hitches / worst
        // chapter FPS / canvas mean·p95 / total frame samples / the rating.
        var summary = report.summary();
        LOGGER.info("[PerfBench] summary avgFps={} low1={} p50={} p95={} p99={} jitter={} "
                + "hitches={} worstChapterFps={} avgCanvas={} canvasP95={} frames={} rating={}",
            fmt1(summary.avgFps()), fmt1(summary.low1Fps()),
            fmt2(summary.p50Ms()), fmt2(summary.p95Ms()), fmt2(summary.p99Ms()),
            fmt2(summary.jitterMs()), summary.hitches(),
            fmt1(summary.worstChapterFps()), fmt2(summary.avgCanvasMs()),
            fmt2(summary.canvasP95Ms()), summary.totalFrames(),
            PerfBenchmark.rating(summary.low1Fps()));
        for (String line : PerfBenchmark.toTsv(report.results()).split("\n", -1))
            LOGGER.info("[PerfBench] {}", line);
    }

    /** 日志数字格式化（Locale.ROOT，1 位小数）。 / Log number as 1 decimal (Locale.ROOT). */
    private static String fmt1(double v) {
        return String.format(Locale.ROOT, "%.1f", v);
    }

    /** 日志数字格式化（Locale.ROOT，2 位小数）。 / Log number as 2 decimals (Locale.ROOT). */
    private static String fmt2(double v) {
        return String.format(Locale.ROOT, "%.2f", v);
    }

    // ── 前置条件判定单源（侧栏警告行与日志共用）/ single-source precondition checks
    //    (shared by the sidebar warning row and the log) ──

    /** VSync 是否开启。 / Whether VSync is on. */
    static boolean vsyncOn() { return Minecraft.getInstance().options.enableVsync().get(); }

    /** 帧率上限（MC 的 260 = 无限档）。 / The framerate cap (260 = vanilla's unlimited). */
    static int fpsCap() { return Minecraft.getInstance().options.framerateLimit().get(); }

    /** 帧率是否被设了上限（< 无限档）。 / Whether the framerate is capped (below unlimited). */
    static boolean fpsCapped() { return fpsCapped(fpsCap()); }

    private static boolean fpsCapped(int cap) { return cap < Options.UNLIMITED_FRAMERATE_CUTOFF; }
}
