package io.github.y15173334444.create_schematic_compute.client;

import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import io.github.y15173334444.create_schematic_compute.client.editor.AbstractGraphScreen;
import io.github.y15173334444.create_schematic_compute.client.editor.AmplifierMonitorSource;
import io.github.y15173334444.create_schematic_compute.client.editor.ArGraphPresentation;
import io.github.y15173334444.create_schematic_compute.client.editor.ArPanelBenchmarkView;
import io.github.y15173334444.create_schematic_compute.client.editor.DisplayToolsSource;
import io.github.y15173334444.create_schematic_compute.client.editor.EditorSettingsScreen;
import io.github.y15173334444.create_schematic_compute.client.editor.GraphEditor;
import io.github.y15173334444.create_schematic_compute.client.editor.HostGraphView;
import io.github.y15173334444.create_schematic_compute.client.editor.MonitorDisplayEditor;
import io.github.y15173334444.create_schematic_compute.client.editor.RadarSettingsSource;
import io.github.y15173334444.create_schematic_compute.client.editor.TutorialDragFold;
import io.github.y15173334444.create_schematic_compute.client.renderer.ArPanelContentSurface;
import io.github.y15173334444.create_schematic_compute.client.renderer.ArPanelFrame.Ray;
import io.github.y15173334444.create_schematic_compute.client.renderer.ArPanelFrame;
import io.github.y15173334444.create_schematic_compute.client.renderer.ArPanelViewMath;
import io.github.y15173334444.create_schematic_compute.entity.ArPanelEntity;
import io.github.y15173334444.create_schematic_compute.graph.EvalSnapshot;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.GraphEditCorrection;
import io.github.y15173334444.create_schematic_compute.graph.GraphOp;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.OpType;
import io.github.y15173334444.create_schematic_compute.network.ArPanelCamera;
import io.github.y15173334444.create_schematic_compute.network.ArPanelDevicePacket;
import io.github.y15173334444.create_schematic_compute.network.ArPanelDeviceSyncPacket;
import io.github.y15173334444.create_schematic_compute.network.ArPanelGraphPacket;
import io.github.y15173334444.create_schematic_compute.network.ArPanelJoinPacket;
import io.github.y15173334444.create_schematic_compute.network.ArPanelLeavePacket;
import io.github.y15173334444.create_schematic_compute.network.ArPanelMovePacket;
import io.github.y15173334444.create_schematic_compute.network.ArPanelMoveRules;
import io.github.y15173334444.create_schematic_compute.network.ArPanelViewPacket.Kind;
import io.github.y15173334444.create_schematic_compute.network.BlueprintTogglePacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.lwjgl.glfw.GLFW;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * AR 图面板的交互屏（自由光标）：透明全屏 Screen，内容画在世界面板的离屏面上；
 * 鼠标事件按「指针射线 ∩ 面板 quad → UV × 逻辑画布」换算成编辑器画布坐标。
 * The AR panel's interaction screen (free cursor): a transparent full-screen Screen whose
 * content lives on the world panel's offscreen surface; mouse events convert through
 * "pointer ray ∩ panel quad → UV × logical canvas" into editor canvas coordinates.
 *
 * <p>本次开屏的图和视角都到齐后才允许编辑。会话图独立于宿主区块追踪，向既有
 * 编辑器提供相同的操作、回执和名单接口。Alt 拖动转视角。</p>
 * <p>Editing starts only after the graph and camera for this opening have arrived. The session
 * graph survives host chunk untracking and exposes the standard editor op, receipt and
 * allowance interfaces. Hold Alt and drag to turn the camera.</p>
 *
 * <p>点头栏右端的「收回」移除面板，点其余区域抓起，再点左键放下。抓取时准星控制位置，右键调整朝向，滚轮调节距离。
 * 面板内的编辑手势和 Alt 转视角仅在自由光标模式下生效。</p>
 * <p>Click Dismiss at the right of the header to remove the panel. Click elsewhere on the
 * header to carry the panel at the crosshair and click again to place it.
 * Right-drag to orient and scroll to change depth. Editing and Alt look-around are
 * available only while the cursor is free.</p>
 */
public class ArGraphScreen extends AbstractGraphScreen {

    /** 面板实体 id（跨帧取实体用，随世界实体表解析）/ the panel entity id (resolved via the world). */
    private final int panelId;
    private final UUID panelUuid;
    private final Level panelWorld;
    private int sessionId;
    private int approvedOpening;
    private ArPanelGraph view;
    private boolean cameraRestored;
    private ArPanelDevices devices;
    private final ArPanelMedia mediaClick = new ArPanelMedia();
    private @Nullable Screen childScreen;
    private int settingsExitKey = GLFW.GLFW_KEY_UNKNOWN;
    private @Nullable GraphNode mediaNode;
    private boolean refresh;
    private boolean dismissOnClose;
    private long requestedAt;
    static final long JOIN_TIMEOUT_MS = 10_000;
    private static final long REFRESH_INTERVAL_MS = 2_000;

    /** 编辑器悬停点（画布坐标；-1000 = 指针不在面板上）。
     *  Editor hover point (canvas coords; -1000 = the pointer is off the panel). */
    private double hoverX = -1000, hoverY = -1000;

    /** Alt 转视角进行中 / look-around while Alt is held. */
    private boolean looking;
    private double lastMx, lastMy;
    private boolean hasLastMouse;

    /** 转视角灵敏度（度/像素，实机可调）/ look sensitivity (degrees per pixel, tune in-game). */
    private static final double LOOK_SENS = 0.15;

    private final ArPanelDrag panelDrag = new ArPanelDrag();
    private final ArPanelCarry carry = new ArPanelCarry();
    private final ArPanelCursor cursor = new ArPanelCursor();
    /** 教程拖拽折算器（出界冻结 / 重入不跳 / 松手安全点）。 / The tutorial drag fold (freeze, no-jump re-entry, safe release). */
    private final TutorialDragFold tutorialFold = new TutorialDragFold();
    private boolean validPlacement;
    private @Nullable ArPanelHit.Area headerHover;
    /** 最近一次投影到内容画布的坐标：拖动增量 = 相邻投影差。
     *  The latest projection onto the content canvas: a drag delta = consecutive projected positions. */
    private double lastCanvasX, lastCanvasY;
    private boolean hasLastCanvas;
    /** 仅转发从可见画布开始的手势，防止墙上按下、移回画布后误触。
     *  Only gestures pressed on visible content may drag or release into the editor. */
    private final Set<Integer> canvasButtons = new HashSet<>();
    /** 本屏在内容面登记的编辑器画笔（关屏 / 撤屏时按引用撤销）。 / the editor painter this screen
     *  registers with the content surface (unregistered by reference on close / removal). */
    private final ArPanelContentSurface.ContentPainter editorPainter = this::paintEditorToSurface;

    public ArGraphScreen(ArPanelEntity panel) {
        this(panel.getGraphPos(), panel.getId(), panel.getUUID(), panel.level());
    }

    ArGraphScreen(BlockPos graphPos, int panelId, UUID panelUuid, Level panelWorld) {
        super(Component.translatable("container." + SchematicCompute.MOD_ID + ".host_graph"), graphPos);
        this.panelId = panelId;
        this.panelUuid = panelUuid;
        this.panelWorld = panelWorld;
    }

    /** 右键首次打开已获批。后续重同步和重新显示仍需独立申请。
     *  A click has already joined. Resyncs and later displays still need a fresh grant. */
    ArGraphScreen(ArPanelEntity panel, int approvedOpening) {
        this(panel);
        this.approvedOpening = approvedOpening;
    }

    @Override protected void joinSession() {
        if (devices != null) editor.closeSidebar();
        boolean approved = approvedOpening > 0;
        sessionId = approved ? approvedOpening : ArPanelClientState.nextSessionId();
        approvedOpening = 0;
        int opening = sessionId;
        devices = new ArPanelDevices(this, settings -> {
            if (sessionId == opening && readyForEditing() && !isPerfTestRunning()
                    && panelWorld == Minecraft.getInstance().level) {
                PacketDistributor.sendToServer(new ArPanelDevicePacket(blockPos, panelId, panelUuid, opening, settings));
            }
        });
        requestedAt = System.currentTimeMillis();
        view = null;
        if (!approved) PacketDistributor.sendToServer(new ArPanelJoinPacket(blockPos, panelId, panelUuid, sessionId));
    }

    boolean matches(ArPanelGraphPacket packet) {
        return panelWorld == Minecraft.getInstance().level
            && ArPanelGraph.matchesOpening(packet, sessionId, panelId, panelUuid, blockPos);
    }

    boolean matchesOpening(int id, UUID uuid, int opening) {
        return opening > 0 && opening == sessionId && panelId == id && panelUuid.equals(uuid)
            && panelWorld == Minecraft.getInstance().level;
    }

    public int openingId() { return sessionId; }

    /** 与画布命中共用未取整的尺寸，负值表示画布外。
     *  Normalize against the unrounded hit-test dimensions. Negative means off the canvas. */
    public float pointerU() { return hoverX < 0 ? -1f : (float) (hoverX / ArPanelContentSurface.viewW()); }
    public float pointerV() { return hoverY < 0 ? -1f : (float) (hoverY / ArPanelContentSurface.viewH()); }

    @Override public boolean usesTempView() { return false; }

    /** 渲染和输入共用完整的面板身份。 / Rendering and input match the same complete panel identity. */
    public boolean targets(ArPanelEntity panel) {
        return panel.level() == panelWorld && panel.getId() == panelId
            && panelUuid.equals(panel.getUUID()) && blockPos.equals(panel.getGraphPos());
    }

    void confirm(ArPanelGraph graph) {
        view = graph;
        refresh = false;
        if (!editor.isInSubGraph()) setNodeAllowance(graph.nodeAllowance());
        super.onGraphReplaced();
        restoreCamera();
    }

    @Nullable ArPanelCamera openingCamera() {
        var panel = panel();
        return panel == null ? null : ArPanelStreams.openingCamera(panel, sessionId);
    }

    // 后到的图或视角立即完成交接。此前沿用只读画笔，重同步和回声不能拉走相机。
    // Whichever arrives last completes the handoff. Keep the read-only painter until then.
    // Resyncs and echoes must never move the camera again.
    void restoreCamera() {
        if (cameraRestored || view == null || isPerfTestRunning()) return;
        var camera = openingCamera();
        if (camera == null) return;
        editor.restorePanelCamera(camera);
        cameraRestored = true;
        ArPanelContentSurface.setEditorPainter(panelId, editorPainter);
    }

    // 仅在有观众时构造快照。独立画布不携带背后的侧栏或草稿。
    // Sample only with an audience. Child canvases omit hidden graph drafts.
    ArPanelPresentation capturePresentation(long now) {
        // 教程接管画面时旁观面就是教程（旧客户端解不出教程标签，自然回退共享实时图）。
        // While a tutorial owns the frame the watch face IS the tutorial (older clients ignore
        // the tag and fall back to the shared live graph).
        var tutorialState = captureTutorialState();
        if (tutorialState != null) {
            var state = new CompoundTag();
            state.put("tutorial", tutorialState);
            return new ArPanelPresentation(Kind.GRAPH, state);
        }
        if (childScreen instanceof EditorSettingsScreen settings) {
            // 复用图模式的可选详情，旧客户端仍能解码并回退到只读图。
            // An optional graph detail keeps older viewers able to decode and fall back to the graph.
            var state = new CompoundTag();
            state.put("settings", settings.capturePanel());
            return new ArPanelPresentation(Kind.GRAPH, state);
        }
        if (childScreen != null) return new ArPanelPresentation(
            childScreen instanceof NbsEditorScreen ? Kind.NBS : Kind.PIXEL, ArPanelMediaView.capture(childScreen));
        if (isPerfTestRunning()) return new ArPanelPresentation(Kind.BENCHMARK, ArPanelBenchmarkView.capture(editor));
        var state = new CompoundTag();
        // 待机沿用图模式和真实视角。露出编辑器之前只发送演示时钟。
        // Keep graph mode and the real camera. Only the demo clock is visible before the reveal.
        if (captureIdle(state, now)) return new ArPanelPresentation(Kind.GRAPH, state);
        var display = layout();
        state.put("graph", display == null ? ArGraphPresentation.capture(editor)
            : ArGraphPresentation.captureDisplay(editor));
        if (devices != null) state.put("devices", devices.capture());
        if (display != null) state.put("display", display.capturePresentation());
        return new ArPanelPresentation(display == null ? Kind.GRAPH : Kind.DISPLAY, state);
    }

    // 采样时直接读这帧的视角，跑分的临时相机不能成为接管视角。
    // Read the current frame's camera at sampling time. Keep benchmark motion out of handoff state.
    @Nullable ArPanelCamera currentCamera() {
        if (!readyForEditing() || isPerfTestRunning()) return null;
        var camera = new ArPanelCamera(editor.ownerNodeId(), editor.camX, editor.camY, editor.zoom);
        return camera.valid() ? camera : null;
    }

    private void publishCamera(@Nullable ArPanelEntity panel, boolean closing) {
        if (panel == null) return;
        var camera = currentCamera();
        if (camera != null) ArPanelStreams.publishCamera(panel, sessionId, camera, closing);
    }

    @Override public void onGraphReplaced() {
        // 设备重新进入追踪时，显式的设备全量包可以重新建立共享引用。期间若已发起操作，
        // 保留会话图，待回执到齐再请求最新版本。
        // A full BE update on retracking can reestablish sharing. Keep local work if in flight
        // and request a fresh version after all receipts arrive.
        if (!readyForEditing()) return;
        var host = ArPanelClientState.localHost(view);
        if (host == null || !host.isGraphReady() || host.getNodeGraph() == null) return;
        if (view.getPendingLocalOps() > 0 || holdsGraphReference()) {
            requestRefresh();
            return;
        }
        view.followEditor(host.getNodeGraph());
        super.onGraphReplaced();
    }

    // 拒绝或导入快照碰上尚未确认的操作：空闲时索取此刻的真图，不回放旧快照。
    // After a rejection or blocked import, request a fresh graph when idle. Never replay an old snapshot.
    void requestRefresh() { refresh = true; }

    void unavailable() {
        dismissOnClose = false;
        var mc = Minecraft.getInstance();
        if (mc.player != null) mc.player.displayClientMessage(
            Component.translatable("gui." + SchematicCompute.MOD_ID + ".ar_panel.unavailable"), true);
        if (mc.screen == this) closeInvalidated();
    }

    @Override protected void leaveSession() {
        if (sessionId == 0) return;
        var mc = Minecraft.getInstance();
        if (mc.getConnection() != null && mc.level == panelWorld) {
            var target = panel();
            publishCamera(target, true);
            PacketDistributor.sendToServer(new ArPanelLeavePacket(blockPos, panelId, panelUuid, sessionId,
                refresh, dismissOnClose && target != null));
        }
        sessionId = 0;
        refresh = false;
        dismissOnClose = false;
        view = null;
    }

    boolean hasConfirmedGraph() { return view != null; }
    @Override public boolean readyForEditing() { return hasConfirmedGraph() && cameraRestored; }
    @Override protected boolean isBlockEntityValid() { return readyForEditing() && panel() != null; }
    @Override protected ArPanelGraph getBE() { return view; }
    @Override public NodeGraph getGraph() { return view == null ? null : view.getNodeGraph(); }
    @Override public boolean isRunning() { return view != null && view.isRunning(); }
    @Override public Map<Integer, Boolean> getFlipflopStates() {
        return view == null ? Map.of() : view.getFlipflopStates();
    }
    @Override public EvalSnapshot getCachedEvalSnapshot() {
        return view == null ? EvalSnapshot.EMPTY : view.getCachedEvalSnapshot();
    }

    // 设备设置只属于打开的具体面板。会话图可由同图面板共享，设置权限不共享。
    // Settings belong to this opening. Other panels can share the graph without inheriting editing rights.
    void receiveDevice(ArPanelDeviceSyncPacket sync) {
        var packet = sync.update();
        if (devices != null && panelWorld == Minecraft.getInstance().level && sessionId > 0
                && sessionId == packet.sessionId() && panelId == packet.panelId()
                && panelUuid.equals(packet.panelUuid()) && blockPos.equals(packet.pos())) {
            devices.receive(packet.settings(), sync.facing());
        }
    }

    @Override public String blockId() { return view == null ? null : view.blockId(); }
    @Override public boolean supportsRadarSettings() { return radarSettingsSource() != null; }
    @Override public RadarSettingsSource radarSettingsSource() {
        return view == null || devices == null ? null : devices.radar();
    }
    @Override public boolean supportsAmplifierMonitor() { return amplifierMonitorSource() != null; }
    @Override public AmplifierMonitorSource amplifierMonitorSource() {
        return view == null || devices == null ? null : devices.amplifier();
    }
    @Override public boolean supportsDisplayTools() { return displayToolsSource() != null; }
    @Override public DisplayToolsSource displayToolsSource() {
        return view == null || devices == null ? null : devices.tools();
    }

    private MonitorDisplayEditor layout() {
        var display = view == null || devices == null ? null : devices.display();
        return display != null && display.active() ? display : null;
    }

    @Override public GraphEditor.CanvasInput canvasInput() { return layout() == null ? null : devices.tools(); }
    @Override public boolean canStartPerfTest() { return readyForEditing() && childScreen == null && layout() == null; }
    @Override public int getPresenceMode() { return layout() == null ? 0 : 1; }
    @Override public float getPresenceCursorX() { return layout() == null ? -1 : layout().presenceCursorX(); }
    @Override public float getPresenceCursorY() { return layout() == null ? -1 : layout().presenceCursorY(); }
    @Override public int getPresenceDraggedNodeId() { return layout() == null ? -1 : layout().presenceDraggedNodeId(); }
    @Override public int getPresenceSelectedNodeId() { return layout() == null ? -1 : layout().presenceSelectedNodeId(); }
    @Override public boolean isDisplayDragInProgress() { return layout() != null && layout().displayDragInProgress(); }

    @Override public boolean isPixelEditorOpen() { return mediaNode != null; }

    boolean holdsGraphReference() {
        return isNodeDragInProgress() || isDisplayDragInProgress() || mediaNode != null;
    }

    // 子编辑器借用当前面板的画布与编辑会话，保留原图、相机、临时 ID 和回执队列。
    // Children borrow this panel's canvas and session, keeping the graph, camera, temp IDs and ACKs.
    @Override public boolean openEmbeddedSettings() {
        // 另一按键还在拖图时不能吞掉它的松手事件。
        // A second button must not steal the release of an ongoing graph drag.
        if (readyForEditing() && childScreen == null && canvasButtons.size() <= 1
                && !isPerfTestRunning() && !waitingToClose())
            openChild(EditorSettingsScreen.forPanel(this::closeChild));
        return true;
    }

    private void openChild(Screen child) {
        childScreen = child;
        child.added();
        child.init(minecraft, canvasWidth(), canvasHeight());
    }

    @Override public boolean onNodeBodyClick(GraphNode node) {
        if (!mediaClick.hit(node, System.nanoTime())) return false;
        int owner = editor.ownerNodeId();
        if (!mediaTargetValid(owner, node)) return true;
        mediaNode = node;
        openChild(node.type == NodeType.MUSIC
            ? new NbsEditorScreen(blockPos, node, this, owner)
            : new PixelEditorScreen(blockPos, node, this, owner));
        return true;
    }

    private boolean mediaTargetValid(int owner, GraphNode node) {
        var panel = panel();
        if (panel == null || panel.isRemoved() || minecraft.player == null || sessionId <= 0
                || owner != editor.ownerNodeId() || !ArPanelMedia.stillPresent(getGraph(), owner, node)) return false;
        var eye = minecraft.player.getEyePosition();
        return ArPanelMoveRules.MoveRules.withinPlayerReach(eye.x, eye.y, eye.z,
            panel.getX(), panel.getY(), panel.getZ());
    }

    @Nullable HostGraphView mediaView(Screen child, int owner, GraphNode node) {
        return child == childScreen && node == mediaNode && mediaTargetValid(owner, node) ? view : null;
    }

    // 失效时不走子屏的保存逻辑。重新取图，清掉未提交的本地笔划或试听修改。
    // Bypass child autosave on invalidation. Fetch a fresh graph to discard uncommitted changes.
    void discardMedia(Screen child) {
        if (child != childScreen) return;
        requestRefresh();
        closeMedia(child);
    }

    void closeMedia(Screen child) {
        if (child == childScreen && mediaNode != null) closeChild();
    }

    private void closeChild() {
        Screen child = childScreen;
        if (child == null) return;
        childScreen = null;
        mediaNode = null;
        canvasButtons.clear();
        hasLastCanvas = false;
        child.removed();
    }

    @Override public void resize(Minecraft mc, int w, int h) {
        super.resize(mc, w, h);
        if (childScreen != null) childScreen.resize(mc, canvasWidth(), canvasHeight());
    }

    // 显示布局在离开会话前提交，断线或换世界时不得发送旧图操作。
    // Commit layout edits before leaving, but never send old-world edits after disconnect or transfer.
    private void finishLayoutEdits() {
        var display = layout();
        if (display == null) return;
        var mc = Minecraft.getInstance();
        if (mc.level == panelWorld && mc.getConnection() != null) display.preClose();
    }

    @Override protected void renderGraphCanvas(GuiGraphics g, int mx, int my, float pt) {
        var display = layout();
        if (display == null || isPerfTestRunning()) super.renderGraphCanvas(g, mx, my, pt);
        else display.render(g, mx, my);
    }

    @Override public void sendOp(GraphOp op) {
        if (readyForEditing()) super.sendOp(op);
    }

    @Override public void onRemoteOp(GraphOp op) {
        if (!readyForEditing()) return;
        // 旧会话的回执在任何媒体或刷新副作用之前丢弃，不能先误关当前媒体再刷新。
        // A receipt from an earlier session is dropped before any media or refresh side effect.
        if (isEarlierSessionReceipt(op)) return;
        // 字段校正不应关闭同一节点上的媒体编辑器，也不需要整图刷新。当前会话的无值回执没有可校正的字段，仍整图刷新。
        // A field correction must not close the same node's media editor or request a full snapshot. A valueless receipt of the current session corrects nothing and still refreshes.
        if (op.type() == OpType.REJECT && op.editVersion() > 0 && GraphEditCorrection.hasValue(op)) {
            super.onRemoteOp(op);
            return;
        }
        // 曲目或帧被替换时放弃旧画布，避免把旧帧号上的修改写到新内容。
        // Drop the stale canvas before applying a remote song or frame replacement.
        if (mediaNode != null && ArPanelMedia.invalidates(op, editor.ownerNodeId(), mediaNode))
            closeMedia(childScreen);
        super.onRemoteOp(op);
        if (op.type() == OpType.REJECT) requestRefresh();
    }

    @Override public void toggleRunning(boolean start) {
        if (!readyForEditing()) return;
        view.setRunning(start);
        PacketDistributor.sendToServer(new BlueprintTogglePacket(blockPos, start));
    }

    /** 追踪 id 可能复用，再核对世界、UUID 和绑定坐标。 / Check world, UUID and binding against entity-id reuse. */
    @Nullable ArPanelEntity panel() {
        if (minecraft == null || minecraft.level != panelWorld) return null;
        return panelWorld.getEntity(panelId) instanceof ArPanelEntity p && targets(p) ? p : null;
    }

    // ── 画布缝：逻辑画布尺寸（窗口像素 ÷ GUI scale，见 ArPanelViewMath 类注）。
    //    整数布局 = Window.getGuiScaledWidth/Height（向上取整，= Screen.width/height），与鼠标
    //    事件坐标同一套；正交投影与 UV 乘法用未取整的那份（ArPanelContentSurface.viewW/H）。
    //    物理 FBO 只在 AR 边界保留。
    //    The canvas seam: the logical canvas size (window pixels ÷ GUI scale, see the
    //    ArPanelViewMath class note). Integer layout = Window.getGuiScaledWidth/Height
    //    (rounded up, = Screen.width/height), the same set as mouse-event coordinates; the ortho
    //    projection and the UV product use the unrounded one (ArPanelContentSurface.viewW/H).
    //    The physical FBO survives only at the AR boundary. ──
    @Override public int canvasWidth() { return ArPanelContentSurface.layoutW(); }
    @Override public int canvasHeight() { return ArPanelContentSurface.layoutH(); }

    @Override
    public void added() {
        cameraRestored = false;
        settingsExitKey = GLFW.GLFW_KEY_UNKNOWN;
        canvasButtons.clear();
        headerHover = null;
        hasLastCanvas = false;
        looking = false;
        tutorialFold.reset();
        clearHover();
        super.added(); // JOIN 协作会话 / join the collab session
    }

    @Override
    public void tick() {
        // 资源重载等覆盖层会跳过 Screen.render。 / Overlays such as resource reloads skip Screen.render.
        if (!minecraft.isWindowActive() || minecraft.getOverlay() != null) cursor.release();
        // 面板实体离场（被清 / 追踪丢失）：收口并关屏——没有面板就没有内容面。
        // The panel entity left (cleared / untracked): wrap up and close — no panel, no surface.
        var panel = panel();
        if (panel == null) {
            closeInvalidated();
            return;
        }
        long now = System.currentTimeMillis();
        // 实体可能晚于两份数据进入世界。 / The entity can arrive after both packets.
        if (!cameraRestored) restoreCamera();
        if (!readyForEditing()) {
            if (now - requestedAt >= JOIN_TIMEOUT_MS) unavailable();
            return;
        }
        // 优先完成已请求的关闭。此时重新加入会替换正在接收回执的会话。
        // Complete a requested close before a refresh can replace the session receiving the replies.
        if (waitingToClose()) {
            super.tick();
            // 超时会恢复输入，之后单按 Esc 不应收回。 / A timeout restores input. A later Esc must only exit.
            if (!waitingToClose()) dismissOnClose = false;
            return;
        }
        publishCamera(panel, false);
        // 重入会暂时清空会话图。测试结束、补发操作收到回执后再刷新。
        // A rejoin temporarily clears the session graph. Wait for the run and any replayed ops to settle.
        if (refresh && !isPerfTestRunning() && view.getPendingLocalOps() == 0
                && !panelDrag.active() && !holdsGraphReference()
                && now - requestedAt >= REFRESH_INTERVAL_MS) {
            joinSession();
            return;
        }
        // 失焦即归还鼠标，避免切换窗口后仍在行走或旋转。
        // Return the cursor on focus loss so walking or turning cannot stick across windows.
        if (panelDrag.active() && !minecraft.isWindowActive()) cancelPanelDrag();
        if (panelDrag.active() && panelDrag.leaseDue(System.currentTimeMillis())) sendMove();
        if (childScreen != null) childScreen.tick();
        else super.tick();
    }

    @Override
    protected void preClose() {
        finishLayoutEdits();
    }

    @Override
    protected void finishClose() {
        finishPanelDrag();
        cursor.release();
        ArPanelContentSurface.clearEditorPainter(panelId, editorPainter);
        // 基类关屏会复位计数，先记录是否需要服务端纠正旁观图。
        // Record a needed spectator correction before the base screen clears the ledger.
        if (view != null && (view.getPendingLocalOps() > 0 || holdsGraphReference())) refresh = true;
        closeChild();
        super.finishClose(); // 保存面板视角再离开 / publish the panel camera before leaving
    }

    /** 未经 onClose 的撤屏（外部 setScreen / 断开 / 切世界）：同样收口、撤销画笔登记。
     *  Removal without onClose (external setScreen / disconnect / world switch): wrap up the
     *  drag and unregister the painter all the same. */
    @Override
    public void removed() {
        // 外部换屏不能完成尚在等待回执的收回请求。 / External screen changes cancel a pending dismissal.
        dismissOnClose = false;
        // 外部换屏也要在保存面板视角和离开会话前恢复用户图与相机。
        // External screen changes must also restore the graph and camera before saving the view and leaving.
        cancelPerfTestIfRunning();
        finishLayoutEdits();
        finishPanelDrag();
        cursor.release();
        tutorialFold.reset();   // 撤屏即取消手势：折算残点不得带进下一次开屏 / cancel the gesture: no fold state survives the screen
        ArPanelContentSurface.clearEditorPainter(panelId, editorPainter);
        if (view != null && (view.getPendingLocalOps() > 0 || holdsGraphReference())) {
            refresh = true;
            view.setPendingLocalOps(0);
        }
        closeChild();
        if (sessionId > 0) {
            // 旧会话挂起的临时 id 不得带入新一轮。 / Never carry pending IDs into a later opening.
            editor.onClose();
            editor.clearRemotePresences();
        }
        leaveSession();
        super.removed();
    }

    /**
     * 离屏画笔：与全屏渲染同层（画布本体 + 控件层），坐标全部在画布空间。
     * Offscreen painter: the same layers as the full-screen render (canvas body plus the
     * widget layer), all in canvas space.
     */
    private void paintEditorToSurface(GuiGraphics g, Minecraft mc, int w, int h) {
        if (!readyForEditing()) {
            g.drawCenteredString(mc.font, Component.translatable(
                "gui." + SchematicCompute.MOD_ID + ".ar_panel.joining"), w / 2, h / 2 - 4, 0xFF9AA7B8);
            return;
        }
        // 光标不动时船体或遮挡物也会移动。仅重算悬停，不生成编辑器拖动事件。
        // Ships and occluders can move under a stationary cursor. Refresh hover without dragging.
        // 和 MouseHandler 一样使用窗口尺寸（高 DPI 下与帧缓冲尺寸不同）。
        // Match MouseHandler's window dimensions, which differ from the framebuffer on HiDPI.
        var window = mc.getWindow();
        var hit = isPerfTestRunning() || looking || panelDrag.active() ? null : panelHit(
            mc.mouseHandler.xpos() * ArPanelContentSurface.layoutW() / Math.max(1, window.getScreenWidth()),
            mc.mouseHandler.ypos() * ArPanelContentSurface.layoutH() / Math.max(1, window.getScreenHeight()));
        headerHover = hit != null && hit.onHeader() && canvasButtons.isEmpty() ? hit.area() : null;
        if (tutorialPressing()) {
            // 教程手势期间悬停由折算层维护（tutorialDrag 转发点）：逐帧重算不得覆盖，
            // 出界才不会把哨兵写进画面（线头/提示冻结而非消失）。
            // During a tutorial gesture the fold owns hover (the forwarded point in
            // tutorialDrag): the per-frame recompute must not clobber it, so an off-panel
            // pointer never writes the sentinel (the wire tip freezes instead of vanishing).
        } else if (hit == null || !hit.onContent()) clearHover();
        else {
            hoverX = hit.cx();
            hoverY = hit.cy();
        }
        // 每次实际绘制只驱动一次完整帧，复用建景、运镜、计时、HUD 与报告收尾。
        // Drive one full frame per surface paint, including scene setup, camera, timing, HUD and report.
        if (childScreen != null) childScreen.render(g, (int) hoverX, (int) hoverY, 0f);
        else super.render(g, (int) hoverX, (int) hoverY, 0f);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        // 离屏目标已有底色，原版世界模糊会切回主渲染目标。
        // The offscreen surface already has a backdrop. Vanilla world blur would rebind the main target.
    }

    /** 自由光标用窗口 GUI 坐标绘制，移出面板时仍可见。抓取只用准星。
     *  Draw the free cursor in window GUI coordinates even off-panel. Carrying uses just the reticle. */
    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        if (panelDrag.active() || minecraft.screen != this || !minecraft.isWindowActive()
                || minecraft.getOverlay() != null) {
            cursor.release();
            return;
        }
        cursor.drawLocal(g, minecraft.getWindow().getWindow(), mx, my);
    }

    // ── 输入映射 / input mapping ──

    /** 教程输入坐标 = 面板命中投影（与悬停同一条射线）；出界给哨兵，教程内零命中。
     *  Tutorial input coords = the panel-hit projection (same ray as hover); off-panel
     *  gets the sentinel so nothing in the tutorial can be hit. */
    @Override
    protected double[] tutorialPointer(double mx, double my) {
        ArPanelHit hit = tutorialHit(mx, my);
        return hit != null && hit.onContent()
            ? new double[] {hit.cx(), hit.cy()}
            : new double[] {ArPanelViewMath.OFF_PANEL, ArPanelViewMath.OFF_PANEL};
    }

    /** 教程按下折算：画布内按下以当次投影锚定折算器并更新悬停；屏外按下作废旧锚点，
     *  上一手势的残点不得泄漏进新手势。 / Tutorial press folding: an on-canvas press anchors
     *  the fold at its projection and updates hover; an off-canvas press voids the old anchor
     *  so the previous gesture's stale point can never leak into a new one. */
    @Override
    protected double[] tutorialPress(double mx, double my) {
        ArPanelHit hit = tutorialHit(mx, my);
        if (hit != null && hit.onContent()) {
            tutorialFold.anchor(hit.cx(), hit.cy());
            hoverX = hit.cx();
            hoverY = hit.cy();
            return new double[] {hit.cx(), hit.cy()};
        }
        tutorialFold.reset();
        return new double[] {ArPanelViewMath.OFF_PANEL, ArPanelViewMath.OFF_PANEL};
    }

    /** 教程拖拽折算：位置 = 当次投影（绝对坐标随鼠标重对齐，接线点得到点得到），增量 = 相邻
     *  投影差（倾斜/缩放跟手）、出界或重入后归零（平移不跳、偏移不积累）。出界冻结在最后有效
     *  点；转发点同时锁悬停——线头冻结而非消失，逐帧重算不得写哨兵。 / Tutorial drags fold
     *  into panel-canvas coordinates: the position is the current projection (absolute targets
     *  re-align to the mouse, so wire drops land on their pins), and deltas are differences of
     *  consecutive projections — zeroed after an off-panel gap (pans never jump, offsets never
     *  accumulate). Off-panel freezes at the last valid point; the forwarded point also latches
     *  hover so the wire tip freezes instead of vanishing — the per-frame recompute must never
     *  write the sentinel mid-gesture. */
    @Override
    protected double[] tutorialDrag(double mx, double my, double dx, double dy) {
        ArPanelHit hit = tutorialHit(mx, my);
        boolean on = hit != null && hit.onContent();
        double[] folded = tutorialFold.drag(on, on ? hit.cx() : 0, on ? hit.cy() : 0);
        if (folded != null) {
            hoverX = folded[0];
            hoverY = folded[1];
        }
        return folded;
    }

    /** 松手 = 当次有效命中；出界松手取最后有效点（安全松手，绝无哨兵进编辑坐标）；从未上过
     *  画布才回哨兵。折算器随松手复位。 / The release lands on the current valid hit, or the
     *  last valid point when off panel (a safe release — the sentinel is never an edit
     *  coordinate); the sentinel only covers a pointer that never reached the canvas. The fold
     *  resets with the release. */
    @Override
    protected double[] tutorialReleasePoint(double mx, double my) {
        ArPanelHit hit = tutorialHit(mx, my);
        boolean on = hit != null && hit.onContent();
        double[] point = tutorialFold.release(on, on ? hit.cx() : 0, on ? hit.cy() : 0);
        return point != null ? point : new double[] {ArPanelViewMath.OFF_PANEL, ArPanelViewMath.OFF_PANEL};
    }

    private @Nullable ArPanelHit tutorialHit(double mx, double my) {
        return isPerfTestRunning() || looking || panelDrag.active() ? null : panelHit(mx, my);
    }

    /** 搬动面板 / Alt 转视角 / 子界面 / 未就绪 / 等待关闭 / 画布按住未松：全部挂起长按 W。
     *  Panel carry, look-around, child screens, not-ready, close waits and in-flight canvas
     *  presses all suspend the hold-W tutorial. */
    @Override
    public boolean tutorialBlocked() {
        return panelDrag.active() || looking || childScreen != null || !readyForEditing()
            || waitingToClose() || !canvasButtons.isEmpty();
    }

    @Override
    public void handleMouseMoved(double mx, double my) {
        if (!readyForEditing() || isPerfTestRunning()) return;
        if (panelDrag.active()) {
            carry.move(minecraft, panelDrag);
            clearHover();
            return;
        }
        if (looking) {
            applyLook(mx, my);
            return;
        }
        ArPanelHit hit = panelHit(mx, my);
        if (hit == null || !hit.onContent()) {
            // 出界只清 hover：哨兵不交给编辑器——mouseMoved 收到 -1000 会让拖动中的节点飞走。
            // 编辑器的拖动冻结在最后有效点，松手时按最后有效点收尾。
            // Off-panel only clears the hover: the sentinel never reaches the editor — a
            // mouseMoved fed -1000 sends a dragged node flying. The editor's drag freezes at the
            // last valid point and the release settles there.
            clearHover();
            return;
        }
        hoverX = hit.cx();
        hoverY = hit.cy();
        if (childScreen != null) {
            childScreen.mouseMoved(hoverX, hoverY);
            return;
        }
        super.handleMouseMoved(hoverX, hoverY);
        if (layout() != null) layout().handleMouseMoved(hoverX, hoverY);
    }

    private void clearHover() {
        hoverX = ArPanelViewMath.OFF_PANEL;
        hoverY = ArPanelViewMath.OFF_PANEL;
    }

    @Override
    public boolean handleMouseClicked(double mx, double my, int btn) {
        mediaClick.beginPress();
        if (!readyForEditing() || isPerfTestRunning()) return true;
        if (panelDrag.active()) {
            if (btn == 0) finishPanelDrag();
            else if (btn == 1) carry.rightDown();
            return true;
        }
        if (looking) return true; // 转视角期间吞点击 / swallow clicks while looking
        ArPanelHit hit = panelHit(mx, my);
        if (hit == null) return false;
        if (hit.onContent()) {
            canvasButtons.add(btn);
            rememberCanvas(hit);
            if (childScreen != null) return childScreen.mouseClicked(hit.cx(), hit.cy(), btn);
            boolean handled = super.handleMouseClicked(hit.cx(), hit.cy(), btn);
            if (isPerfTestRunning() || childScreen != null) {
                // 打开子编辑器或开始测试的点击到此结束，松手不透传到新画面。
                // End the opening press here so its release cannot reach the new content.
                canvasButtons.clear();
                hasLastCanvas = false;
            }
            return handled;
        }
        if (btn != 0 || !canvasButtons.isEmpty()) return false;
        if (isDismiss(hit.area())) {
            // 先按普通关屏流程提交输入和布局，等未发出的编辑落定后再随退会请求收回。
            // Use normal close to commit fields and layout. Request dismissal only after queued edits settle.
            dismissOnClose = true;
            onClose();
        } else {
            beginPanelDrag();
        }
        return true;
    }

    /** 子屏有独立保存流程，返回图编辑器后才能收回。
     *  Child screens handle their own saves. Dismiss is available back in the graph editor. */
    public boolean showsDismissButton() {
        return readyForEditing() && childScreen == null && !panelDrag.active()
            && !isPerfTestRunning() && !waitingToClose();
    }

    public boolean hoveringDismiss() { return isDismiss(headerHover); }

    private boolean isDismiss(@Nullable ArPanelHit.Area area) {
        return area == ArPanelHit.Area.DISMISS && showsDismissButton();
    }

    @Override
    public boolean handleMouseReleased(double mx, double my, int btn) {
        if (!readyForEditing() || isPerfTestRunning()) return true;
        if (panelDrag.active()) {
            // 第一次松开左键保持抓取。 / Releasing the first click keeps the panel attached.
            if (btn == 1) {
                carry.move(minecraft, panelDrag);
                carry.rightUp(panelDrag);
                updatePanelDrag(0);
            }
            return true;
        }
        // 释放不被 Alt 转视角吞掉：进行中的编辑拖动必须收到松手（否则闩死在拖动态）。
        // A release is never swallowed by Alt look-around: an in-flight editor drag must receive
        // it (or it latches in the dragging state).
        if (!canvasButtons.remove(btn)) return false;
        ArPanelHit hit = panelHit(mx, my);
        boolean onContent = hit != null && hit.onContent();
        // 出界松手：用最后在面板上的画布点收尾——哨兵坐标不进编辑器的拖拽收尾
        //（连线落点 / 滚动条 / 多选提交都读松手坐标）。
        // Released off-panel: finish at the last on-panel canvas point — a sentinel never
        // reaches the editor's drag finishers (wire drop / scrollbars / multi-select commit
        // all read the release position).
        double[] r = ArPanelViewMath.releasePoint(hasLastCanvas, lastCanvasX, lastCanvasY,
            onContent, onContent ? hit.cx() : 0, onContent ? hit.cy() : 0);
        if (onContent) rememberCanvas(hit);
        if (childScreen != null) return childScreen.mouseReleased(r[0], r[1], btn);
        boolean handled = super.handleMouseReleased(r[0], r[1], btn);
        return layout() != null ? layout().handleMouseReleased(r[0], r[1]) : handled;
    }

    @Override
    public boolean handleMouseDragged(double mx, double my, int btn, double dx, double dy) {
        if (!readyForEditing() || isPerfTestRunning()) return true;
        // mouseMoved 已经消费本次相对位移。 / mouseMoved already consumed this delta.
        if (panelDrag.active()) return true;
        if (looking) {
            applyLook(mx, my);
            return true;
        }
        if (!canvasButtons.contains(btn)) return false;
        ArPanelHit hit = panelHit(mx, my);
        // 出界：不转发（拖动冻结在最后在面板上的位置，哨兵不进节点拖拽）
        // Off-panel: not forwarded (the drag freezes at the last on-panel position; no
        // sentinel enters a node drag).
        if (hit == null || !hit.onContent()) return false;
        double[] d = hasLastCanvas
            ? ArPanelViewMath.projectedDelta(lastCanvasX, lastCanvasY, hit.cx(), hit.cy())
            : new double[] {dx, dy};
        rememberCanvas(hit);
        hoverX = hit.cx();
        hoverY = hit.cy();
        if (childScreen != null) return childScreen.mouseDragged(hit.cx(), hit.cy(), btn, d[0], d[1]);
        return super.handleMouseDragged(hit.cx(), hit.cy(), btn, d[0], d[1])
            || (layout() != null && layout().handleMouseDragged(hit.cx(), hit.cy()));
    }

    @Override
    public boolean handleMouseScrolled(double mx, double my, double sx, double sy) {
        if (!readyForEditing() || isPerfTestRunning()) return true;
        if (panelDrag.active()) {
            updatePanelDrag(sy);
            return true;
        }
        if (looking) return true;
        ArPanelHit hit = panelHit(mx, my);
        if (hit == null) return false;
        if (!hit.onContent()) return hit.onHeader(); // 头栏上滚轮不缩放 / no zoom on the header
        if (childScreen != null) return childScreen.mouseScrolled(hit.cx(), hit.cy(), sx, sy);
        if (layout() != null) return layout().handleMouseScrolled(hit.cx(), hit.cy(), sy);
        return super.handleMouseScrolled(hit.cx(), hit.cy(), sx, sy);
    }

    @Override
    public boolean handleKeyPressed(int key, int sc, int mod) {
        if (!readyForEditing()) {
            if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) onClose();
            return true;
        }
        if (isPerfTestRunning()) return true;
        if (panelDrag.active()) {
            if (key == GLFW.GLFW_KEY_ESCAPE) cancelPanelDrag();
            else carry.key(minecraft.options, key, sc, true);
            return true;
        }
        // 长按 Esc 或用空格确认退出，重复事件和字符不能传到背后的图。
        // Keep repeats and the character from a Space confirmation out of the graph.
        if (settingsExitKey != GLFW.GLFW_KEY_UNKNOWN && key == settingsExitKey) return true;
        settingsExitKey = GLFW.GLFW_KEY_UNKNOWN;
        if (childScreen instanceof EditorSettingsScreen settings) {
            settings.keyPressed(key, sc, mod);
            if (childScreen == null || key == GLFW.GLFW_KEY_ESCAPE) settingsExitKey = key;
            return true;
        }
        // 保留子编辑器的 Alt 手势，例如 NBS 网格缩放。
        // Preserve child shortcuts, including Alt gestures on the NBS grid.
        if (childScreen != null) return childScreen.keyPressed(key, sc, mod);
        // 自由光标模式下 Alt 转视角。 / Alt turns the camera in free-cursor mode.
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_ALT || key == org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT_ALT) {
            looking = true;
            hasLastMouse = false;
            return true;
        }
        return super.handleKeyPressed(key, sc, mod);
    }

    @Override
    public boolean handleKeyReleased(int key, int sc, int mod) {
        if (settingsExitKey != GLFW.GLFW_KEY_UNKNOWN && settingsExitKey == key) {
            settingsExitKey = GLFW.GLFW_KEY_UNKNOWN;
            if (childScreen instanceof EditorSettingsScreen settings) settings.keyReleased(key, sc, mod);
            return true;
        }
        if (!readyForEditing() || isPerfTestRunning()) return true;
        if (panelDrag.active()) {
            carry.key(minecraft.options, key, sc, false);
            return true;
        }
        if (childScreen != null) return childScreen.keyReleased(key, sc, mod);
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_ALT || key == org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT_ALT) {
            looking = false;
            return true;
        }
        return super.handleKeyReleased(key, sc, mod);
    }

    @Override protected boolean handleCharTyped(char ch, int mod) {
        if (panelDrag.active() || settingsExitKey != GLFW.GLFW_KEY_UNKNOWN) return true;
        if (childScreen != null) return childScreen.charTyped(ch, mod);
        return !readyForEditing() || super.handleCharTyped(ch, mod);
    }

    /** Alt 拖动转视角（照原版 turn 语义：dx 右为正、dy 下为正）。
     *  Alt-drag look-around (vanilla turn semantics: dx positive right, dy positive down). */
    private void applyLook(double mx, double my) {
        if (hasLastMouse && minecraft != null && minecraft.player != null) {
            minecraft.player.turn((mx - lastMx) * LOOK_SENS, (my - lastMy) * LOOK_SENS);
        }
        lastMx = mx;
        lastMy = my;
        hasLastMouse = true;
    }

    // ── 准星放置 / Crosshair placement ──

    @Override protected boolean allowsIdleMode() {
        return childScreen == null && !panelDrag.active() && super.allowsIdleMode();
    }

    private void beginPanelDrag() {
        var p = panel();
        var ray = crosshair();
        if (p == null || ray == null || !minecraft.isWindowActive()) return;
        if (!panelDrag.begin(vector(ray.origin()), ray.direction(), vector(displayCenter(p)),
                p.arDisplayOrientation(), System.currentTimeMillis())) return;
        headerHover = null;
        clearHover();
        // 抓取保存正常模式，放下和取消时才能照常把鼠标移回中心。
        // Carry must save normal mode so dropping and cancelling can still recenter the mouse.
        cursor.release();
        carry.capture(minecraft);
        PacketDistributor.sendToServer(ArPanelMovePacket.begin(panelId));
        updatePanelDrag(0);
    }

    private static Vector3d vector(Vec3 v) {
        return new Vector3d(v.x, v.y, v.z);
    }

    void applyMovement(net.minecraft.client.player.Input input) {
        if (panelDrag.active() && readyForEditing()) carry.movement(minecraft, input);
    }

    void drawPlacement(GuiGraphics g) {
        if (!readyForEditing() || waitingToClose()) return;
        if (panelDrag.active()) ArPanelCarry.draw(g, minecraft, panelDrag, validPlacement);
        else if (headerHover != null) g.drawCenteredString(minecraft.font, Component.translatable(
            "gui." + SchematicCompute.MOD_ID + (hoveringDismiss() ? ".ar_panel.dismiss_hint" : ".ar_panel.grab")),
            g.guiWidth() / 2, 9, 0xFFB9FFF4);
    }

    // 与渲染共用本帧的反投影。玩家走动、乘船时，即使不动鼠标也要更新位置。
    // Unproject with the current render frame. Walking or riding moves the panel even with a still mouse.
    void updatePanelDrag(double scroll) {
        if (!panelDrag.active() || !readyForEditing()) return;
        var p = panel();
        var ray = crosshair();
        validPlacement = p != null && ray != null && ArPanelFrame.visible(p)
            && panelDrag.update(vector(ray.origin()), ray.direction(), scroll, Screen.hasShiftDown(),
                ArPanelHit.placementLimit(minecraft, ray), target -> ArPanelHit.canPlace(minecraft, target));
        if (!validPlacement) return;
        p.arPredict(panelDrag.x(), panelDrag.y(), panelDrag.z(), panelDrag.orientation());
        if (panelDrag.pollStream(System.currentTimeMillis())) sendMove();
    }

    private void sendMove() {
        PacketDistributor.sendToServer(ArPanelMovePacket.move(panelId,
            panelDrag.x(), panelDrag.y(), panelDrag.z(), panelDrag.orientation()));
    }

    private void finishPanelDrag() {
        endPanelDrag(false);
    }

    private void cancelPanelDrag() {
        endPanelDrag(true);
    }

    // 正常落点不经节流。取消只提交意图，由服务端恢复原位，光标在两条路径上都立即释放。
    // Bypass throttling on drop. The server owns the rollback pose. Both paths release the cursor immediately.
    private void endPanelDrag(boolean cancel) {
        if (!panelDrag.active()) return;
        panelDrag.end();
        carry.release(minecraft);
        var p = panel();
        if (p == null || minecraft.getConnection() == null || minecraft.level != panelWorld) return;
        if (cancel) {
            PacketDistributor.sendToServer(ArPanelMovePacket.cancel(panelId));
            p.arEndPrediction();
        } else {
            PacketDistributor.sendToServer(ArPanelMovePacket.end(panelId,
                panelDrag.x(), panelDrag.y(), panelDrag.z(), panelDrag.orientation()));
            p.arAwaitPlacement();
        }
    }

    // ── 指针射线与面板命中 / pointer ray and panel hit ──

    private void rememberCanvas(ArPanelHit hit) {
        lastCanvasX = hit.cx();
        lastCanvasY = hit.cy();
        hasLastCanvas = true;
    }

    private static Vec3 displayCenter(ArPanelEntity p) {
        return new Vec3(p.arDisplayX(), p.arDisplayY(), p.arDisplayZ());
    }

    /** 准星也通过绘制所用的相机反投影，包含视角摇晃。 / Unproject the crosshair with view bobbing. */
    static @Nullable Ray crosshair() {
        return ArPanelFrame.pointer(ArPanelContentSurface.layoutW() * 0.5, ArPanelContentSurface.layoutH() * 0.5);
    }

    private @Nullable ArPanelHit panelHit(double mx, double my) {
        var p = panel();
        if (p == null || !ArPanelFrame.visible(p)) return null;
        var ray = ArPanelFrame.pointer(mx, my);
        if (ray == null) return null;
        var hit = hitVisiblePanel(minecraft, p, ray);
        // 方块射线不含前方的其他面板，不能隔着它们误收回后面的面板。
        // Block clipping misses other panels. Never dismiss through a panel in front.
        if (hit != null && isDismiss(hit.area())) {
            float hw = ArPanelEntity.PANEL_WIDTH / 2f, hh = hw * ArPanelContentSurface.aspect();
            for (var other : ArPanelFrame.panels()) {
                if (other != p && hit.coveredBy(displayCenter(other), other.arDisplayBasis(), hw, hh)) return null;
            }
        }
        return hit;
    }

    /** 调用方已从本帧入镜面板中选出候选，按绘制位姿求交，包含 Sable 结构的滚转。
     *  Callers supply a visible panel from this frame. Use its drawn pose, including Sable roll. */
    static @Nullable ArPanelHit hitVisiblePanel(Minecraft mc, ArPanelEntity p, Ray ray) {
        float hw = ArPanelEntity.PANEL_WIDTH / 2f;
        return ArPanelHit.intersect(ray, displayCenter(p), p.arDisplayBasis(), hw,
            hw * ArPanelContentSurface.aspect(), ArPanelContentSurface.viewW(), ArPanelContentSurface.viewH(),
            t -> ArPanelHit.clear(mc, ray, t));
    }
}
