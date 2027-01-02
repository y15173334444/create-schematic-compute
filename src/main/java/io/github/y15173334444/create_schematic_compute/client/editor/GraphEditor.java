package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.colorpicker.ColorPickerButton;
import io.github.y15173334444.create_schematic_compute.client.colorpicker.ColorPickerWidget;
import io.github.y15173334444.create_schematic_compute.client.colorpicker.ColorUtils;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.GraphOp;
import io.github.y15173334444.create_schematic_compute.graph.NodeAdmission;
import io.github.y15173334444.create_schematic_compute.graph.NodeConnection;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.OpType;
import io.github.y15173334444.create_schematic_compute.graph.PinId;
import io.github.y15173334444.create_schematic_compute.graph.PinType;
import io.github.y15173334444.create_schematic_compute.graph.SpatialIndex;
import io.github.y15173334444.create_schematic_compute.network.ArPanelCamera;
import io.github.y15173334444.create_schematic_compute.network.BlobDataPacket;
import io.github.y15173334444.create_schematic_compute.network.BusBandUploadPacket;
import io.github.y15173334444.create_schematic_compute.network.GraphDragStreamPacket;
import io.github.y15173334444.create_schematic_compute.network.GraphEditAckPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import io.github.y15173334444.create_schematic_compute.client.EditorTheme;

/**
 * 节点图编辑器 — 封装两屏共享的编辑、渲染、输入逻辑
 * Node graph editor — encapsulates editing, rendering, and input logic shared across screens
 */
public class GraphEditor {
    /** 独立 logger：不引用 (root) 包的 @Mod 类——其静态初始化依赖 MC 注册表，
     *  而 LoggerFactory 不依赖注册表，headless/JUnit 下也能安全完成类初始化。日志名为本类 FQCN。
     *  Same-name standalone logger: never references the @Mod class — its static init needs
     *  the Minecraft registries, while LoggerFactory does not, so class init stays safe in
     *  plain JUnit too. The log name is this class's FQCN. */
    static final Logger LOGGER = LoggerFactory.getLogger(GraphEditor.class);

    /**
     * Resolve the active Host, unwrapping portable terminal wrapper screens.
     * Use this instead of {@code instanceof Host} checks so collaboration
     * features work through the portable terminal.
     */
    public static Host getActiveHost() {
        var mc = Minecraft.getInstance();
        if (mc.screen instanceof Host host) return host.readyForEditing() ? host : null;
        // Portable terminal wrapper — delegate to inner screen
        if (mc.screen instanceof io.github.y15173334444.create_schematic_compute.client.PortableTerminalScreen.HostWrapper w) {
            var inner = w.getInnerScreen();
            if (inner instanceof Host host) return host;
        }
        return null;
    }

    /** 独立媒体页与原编辑器共享待发队列，终端内的编辑器也一样。
     *  Standalone media screens share their source editor's queue, including inside a terminal. */
    public static GraphEditor editorForReturnScreen(Screen screen) {
        if (screen instanceof io.github.y15173334444.create_schematic_compute.client.PortableTerminalScreen.HostWrapper wrapped)
            screen = wrapped.getInnerScreen();
        return screen instanceof Host host ? host.getEditor() : null;
    }

    /**
     * 画布段输入的接管：宿主屏用自己的画布替换节点画布时实现（全息显示器显示布局模式）。
     * 侧栏列的各道守卫——侧栏本体、图名框失焦、命名对话框、书签面板、终端、文件页、侧栏页、
     * 节点库搜索框、图名框按键——照图模式先跑，轮到「图画布」时才交到这里；节点字段与画布
     * 序列引擎不再接收这些输入。
     * <p>The canvas-stage input takeover: a host screen implements it when it replaces the
     * node canvas with its own (the monitor's display-layout mode). The sidebar column's
     * guards — the sidebar itself, graph-name blur, the name dialog, the bookmarks panel,
     * the console, the Files page, the sidebar pages, the node-library search box and the
     * graph-name keys — run first exactly as in graph mode; only the "graph canvas" turn
     * lands here, and node fields and the canvas sequence engine never see that input.</p>
     */
    public interface CanvasInput {
        /** 画布段点击；返回 true = 已消费。 / A canvas-stage click; true when consumed.
         *  @param mx 鼠标 x / mouse x
         *  @param my 鼠标 y / mouse y
         *  @param button 按键 / button
         *  @return 是否消费 / consumed or not */
        boolean click(double mx, double my, int button);

        /** 画布段按键；返回 true = 已消费。 / A canvas-stage key; true when consumed.
         *  @param key 键码 / key code
         *  @param scanCode 扫描码 / scan code
         *  @param modifiers 修饰位 / modifiers
         *  @return 是否消费 / consumed or not */
        boolean key(int key, int scanCode, int modifiers);

        /** 画布段字符；返回 true = 已消费。 / A canvas-stage character; true when consumed.
         *  @param ch 字符 / character
         *  @param modifiers 修饰位 / modifiers
         *  @return 是否消费 / consumed or not */
        boolean charTyped(char ch, int modifiers);
    }

    /** 宿主屏需要实现的接口 (Interface the host screen must implement) */
    public interface Host {
        NodeGraph getGraph();
        /** 仅已获准的编辑器接收操作和回执。 / Only confirmed editors receive ops and receipts. */
        default boolean readyForEditing() { return true; }
        /** 本地操作计数归属，既可以是 BE 也可以是面板会话。 / Pending-op owner, either a BE or a panel session. */
        default EditStateView editState() { return null; }
        void saveGraph();
        void toggleRunning(boolean start);
        boolean isRunning();
        Screen asScreen();
        /** 宿主接管设置入口时返回 true。 / Return true when the host handles settings on its own canvas. */
        default boolean openEmbeddedSettings() { return false; }
        /** 画布虚拟宽（编辑器坐标空间）；默认 = 真实屏幕宽。AR 面板覆盖为离屏画布尺寸。
         *  Virtual canvas width (editor coordinate space); defaults to the real screen
         *  width. The AR panel overrides it with the offscreen canvas size. */
        default int canvasWidth() { return asScreen().width; }
        /** 画布虚拟高；默认 = 真实屏幕高。/ Virtual canvas height; defaults to the real screen height. */
        default int canvasHeight() { return asScreen().height; }
        default void pushUndoSnapshot() {}
        default void performUndo() {}
        default void performRedo() {}
        default Map<Integer, Boolean> getFlipflopStates() { return null; }
        default net.minecraft.core.BlockPos getBlockPos() { return net.minecraft.core.BlockPos.ZERO; }
        /** 面板按实体共享视角，跳过方块的本地临时书签。 / Per-panel cameras bypass block-local bookmarks. */
        default boolean usesTempView() { return true; }
        // ── Multiplayer collaboration (Phase 0+) ──
        /** Emit an edit op to the server. Default no-op for single-player. */
        default void sendOp(io.github.y15173334444.create_schematic_compute.graph.GraphOp op) {}
        /** 主图的频段定义仍由专包上传。 / Root-graph channel definitions retain their dedicated packet. */
        default void uploadBusBands(BusBandUploadPacket packet) {
            net.neoforged.neoforge.network.PacketDistributor.sendToServer(packet);
        }
        /** 复制与重做先上传曲目分片。 / Copy and redo send the song chunks before their edit op. */
        default void uploadSongChunk(BlobDataPacket packet) {
            net.neoforged.neoforge.network.PacketDistributor.sendToServer(packet);
        }
        /** Apply a remote edit op received from the server. */
        default void onRemoteOp(GraphOp op) {
            // 媒体编辑器仍共享原图的回执账本。 / Media editors share the parent graph's receipt ledger.
            var ed = getEditor();
            if (op.type() == OpType.REJECT && ed != null) ed.onRemoteOp(op);
        }
        /** Handle a server acknowledgment (assigned node ID, edit version). */
        /** Handle server-assigned node ID from ADD_NODE_REQUEST. */
        default void handleAck(io.github.y15173334444.create_schematic_compute.network.GraphEditAckPacket ack) {
            var ed = getEditor();
            if (ed == null) return;
            var state = editState();
            if (state != null && state.getPendingLocalOps() == 0) ed.corrections.drained();
            if (ack.tempId() <= 0 || ack.assignedId() <= 0) return;
            ed.remapNodeId(ack);
        }
        /** Get the local player UUID for soft-lock attribution. */
        default java.util.UUID getPlayerUUID() { return java.util.UUID.randomUUID(); }
        /** Get the local player name for presence display. */
        default String getPlayerName() { return ""; }
        /** Get the client-cached eval snapshot (for DEBUG_PROBE sampling). Null on server or no BE.
         *  获取客户端缓存的求值快照（供 DEBUG_PROBE 采样）。服务端或无 BE 时返回 null。 */
        default io.github.y15173334444.create_schematic_compute.graph.EvalSnapshot getCachedEvalSnapshot() { return null; }
        default GraphEditor getEditor() { return null; }
        /** 像素编辑器是否打开（整图同步守卫：画布编辑期间禁止用服务端数据替换本地图）。
         *  Whether the pixel editor is open (full-sync guard: never replace the local graph
         *  with server data while canvas editing is in progress). */
        default boolean isPixelEditorOpen() { return false; }
        /** 节点本体通过遮挡、控件和软锁检查后，宿主可在拖动前接管点击。
         *  Let the host consume a node-body press after occlusion, controls and locks, before drag. */
        default boolean onNodeBodyClick(GraphNode node) { return false; }
        /** 显示区拖拽是否进行中（整图同步守卫：拖拽中替换本地图会孤儿化 draggedDisplayNode，
         *  实时更新全部落空、松手时才跳变 —— "拖拽不跟手、松手才同步"的根因）。
         *  Whether a display-area drag is in progress (full-sync guard: replacing the local
         *  graph mid-drag orphans draggedDisplayNode, so live updates go nowhere and the
         *  element jumps on release). */
        default boolean isDisplayDragInProgress() { return false; }
        /** 节点拖拽是否进行中（整图同步守卫：拖拽中替换本地图会孤儿化 draggingNode /
         *  multiDragOrigins，与显示区拖拽同款「拖拽不跟手」根因）。
         *  Whether a node drag is in progress (full-sync guard: replacing the local graph
         *  mid-drag orphans draggingNode / multiDragOrigins — the same "drag stops
         *  following" root cause as the display-area drag). */
        default boolean isNodeDragInProgress() {
            GraphEditor ed = getEditor();
            return ed != null && ed.isNodeDragInProgress();
        }
        /** 宿主模态手势期间挂起教程提示与长按 W（AR 搬动面板 / 转视角 / 子界面等）；
         *  其他自定义画布不得借此全局放开教程。 / Modal host gestures (AR panel carry,
         *  look-around, child screens) suspend tutorial hints and the hold-W trigger;
         *  this hook must not become a global switch for other custom canvases. */
        default boolean tutorialBlocked() { return false; }
        /** 本地图被整图替换后的 UI 续命通知（条目 41「按 id 重取活节点」的选中/拖动面）。
         *  UI rebind notification after the local graph was replaced (entry 41's
         *  "re-fetch the live node by id" discipline applied to the selection/drag face). */
        default void onGraphReplaced() {
            GraphEditor ed = getEditor();
            if (ed != null) ed.rebindUiAfterGraphReplace();
        }
        /** 普通编辑器加入后已装入服务端图。 / The normal editor has loaded its join snapshot. */
        default void onGraphJoined(java.util.UUID deviceId) {}
        /** 存在包编辑模式：0=节点图编辑器，1=显示器布局编辑器。
         *  Presence editing mode: 0 = node graph editor, 1 = monitor display layout editor. */
        default int getPresenceMode() { return 0; }
        /** 显示布局模式下光标的屏幕 X 坐标，负值隐藏。
         *  Display-layout cursor screen X, hidden if negative. */
        default float getPresenceCursorX() { return -1f; }
        /** 显示布局模式下光标的屏幕 Y 坐标，负值隐藏。
         *  Display-layout cursor screen Y, hidden if negative. */
        default float getPresenceCursorY() { return -1f; }
        /** 显示布局编辑器中正在拖拽的节点 id（-1 = 无）。
         *  Node currently dragged in the display layout editor, or -1. */
        default int getPresenceDraggedNodeId() { return -1; }
        /** 显示布局编辑器中当前选中的元素节点 id（-1 = 无）—— 锁跟随选择而非仅拖动。
         *  Currently selected element node id in the display layout editor (-1 = none) —
         *  the soft lock follows the selection, not just the drag. */
        default int getPresenceSelectedNodeId() { return -1; }

        // ── 能力查询（反向包边解环 2026-10-31）：编辑器经窄查询分叉，不再 instanceof
        //    宿主屏具体类型（E2 EditAckSink 同款缝-实现分离手法）。──
        // Capability queries (reverse package-edge cycle break, 2026-10-31): the editor
        // forks through narrow queries instead of instanceof-ing concrete host screens
        // (the E2 EditAckSink playbook).
        /** 顶栏宽度（命中判定，px）；BlueprintScreen 覆写为 326（含封装导入/导出按钮 196..268）。
         *  Toolbar width for hit testing (px); BlueprintScreen overrides to 326 (the encap
         *  import/export buttons span 196..268). */
        default int toolbarWidth() { return 250; }
        /** 是否在右侧栏提供雷达设置入口。 / Whether the right rail offers radar settings. */
        default boolean supportsRadarSettings() { return false; }
        /** 雷达设置页的数据缝；null = 宿主不支持（侧栏页不打开）。
         *  The radar pages' data seam; null = unsupported host (the sidebar pages stay shut). */
        default RadarSettingsSource radarSettingsSource() { return null; }
        /** 是否在右侧栏提供功放电脑的「监听音频」页。 / Whether the right rail offers the
         *  amplifier computer's Monitor Audio page. */
        default boolean supportsAmplifierMonitor() { return false; }
        /** 监听音频页的数据缝；null = 宿主不支持（侧栏页不打开）。
         *  The Monitor Audio page's data seam; null = unsupported host (the page stays shut). */
        default AmplifierMonitorSource amplifierMonitorSource() { return null; }
        /** 是否带全息显示器的侧栏页（屏幕设置 / 显示布局工具）。 / Whether the host carries
         *  the monitor's sidebar pages (screen settings / display-layout tools). */
        default boolean supportsDisplayTools() { return false; }
        /** 全息显示器侧栏页的数据缝；null = 宿主不支持（侧栏页不打开）。
         *  The monitor's sidebar pages' data seam; null = unsupported host (the pages stay shut). */
        default DisplayToolsSource displayToolsSource() { return null; }
        /** 侧栏性能面板的「开始」是否可用（显示布局模式下禁用：运镜测试测的是节点画布）。
         *  Whether the perf panel's start button is usable (disabled in display-layout mode:
         *  the cinematic test measures the node canvas). */
        default boolean canStartPerfTest() { return true; }
        /** 画布段输入的接管；null = 不接管，图画布照常处理。
         *  The canvas-stage input takeover; null = none, the graph canvas handles as usual.
         *  @return 接管对象或 null / the takeover, or null */
        default CanvasInput canvasInput() { return null; }
        /** 当前宿主方块的注册名（{@code "modid:block"}；侧栏第三方设置页按它匹配）。
         *  默认 null = 不参与第三方设置页匹配；方块屏由 {@code AbstractGraphScreen} 覆写。
         *  The host block's registry name ("modid:block"; sidebar third-party settings pages
         *  match on it). Default null = no third-party page matching; block screens override
         *  it in {@code AbstractGraphScreen}. */
        default String blockId() { return null; }
        /** 当前封装子图的触发器状态（服务端同步，徽标渲染用）；null = 无。
         *  Sub-graph flipflop states for the current encapsulation (synced, badge rendering);
         *  null = none. */
        default java.util.Map<Integer, Boolean> peekSubStateFlipflops(int encapNodeId) { return null; }
    }

    final Host host;
    public final NodeRenderer renderer;
    final SpatialIndex spatialIndex = new SpatialIndex(); // 包级：GraphHitTester 命中查询 / package-level: GraphHitTester hit queries
    /** 节点准入过滤（宿主名单 ::allows，进子图时换子图过滤；包级放宽：文件系统动作面
     *  的导入预验证复用同一谓词）。
     *  The node admission filter (the host allowlist's ::allows, swapped for the sub-graph
     *  filter on entry; widened to package level — the file action face's import
     *  pre-validation reuses the same predicate). */
    Predicate<NodeType> nodeFilter;

    /** 每个图的最大节点数上限（含主图和每个封装子图）。权威值在服务端准入门
     *  {@code NodeAdmission.MAX_NODES}（K10 服务端化 2026-10-31）——本常量只是稳定别名，
     *  两侧永不漂移。
     *  (Max nodes per graph, including main graph and each encapsulated sub-graph.) The
     *  authoritative value lives in the server admission gate {@code NodeAdmission.MAX_NODES}
     *  (K10 server-side, 2026-10-31) — this constant is a stable alias so the two sides
     *  can never drift. */
    public static final int MAX_NODES =
        io.github.y15173334444.create_schematic_compute.graph.NodeAdmission.MAX_NODES;

    // ── op 撤销/重做历史（已拆至 GraphOpHistory，步骤 6c；编辑器与 NodeEditStateFactory 的
    //    recordOp / beginUndoBatch / endUndoBatch 调用点经下列一行委托转发 / op undo/redo history
    //    split into GraphOpHistory (step 6c); the editor's and NodeEditStateFactory's calls go
    //    through the one-line delegates below）──
    final GraphOpHistory history = new GraphOpHistory(this);
    // ── 远端编辑 op 应用器（onRemoteOp，步骤 6c 拆出 / remote op applier split in step 6c）──
    final GraphEditReceipts corrections = new GraphEditReceipts();
    final GraphRemoteApplier remoteApplier = new GraphRemoteApplier(this);

    /** Record an emitted op for per-player undo. Call AFTER sendOp.
     *  If inside a batch, the op is deferred until endUndoBatch(). */
    void recordOp(io.github.y15173334444.create_schematic_compute.graph.GraphOp op,
                          float oldX, float oldY, float oldVal, String oldStr) {
        history.recordOp(op, oldX, oldY, oldVal, oldStr);
    }
    /** Start a batch undo group. All recordOp calls between begin/end are
     *  treated as one atomic undo unit (one Ctrl+Z undoes the whole group).
     *  开始批量撤销组。begin/end 之间的所有 recordOp 调用被视为一个原子撤销单元。 */
    void beginUndoBatch() { history.beginUndoBatch(); }
    /** End a batch undo group. / 结束批量撤销组。 */
    void endUndoBatch() { history.endUndoBatch(); }
    /** 连续建点时，先让占用目标 ID 的临时节点腾位，再改号，避免覆盖节点和连线。
     *  For consecutive drops, free the destination ID before rekeying a node and its wires. */
    public void remapNodeId(GraphEditAckPacket ack) {
        while (ack != null) {
            var pending = pendingTempIds.get(ack.tempId());
            if (pending == null) return;
            int scope = pending.owner(), tid = pending.localId(), rid = ack.assignedId();
            var destination = new PendingAdd(scope, rid);
            if (tid != rid && pendingTempIds.containsValue(destination)) {
                waitingForId.put(destination, ack);
                return;
            }
            pendingTempIds.remove(ack.tempId());
            if (tid != rid) {
                history.remapNodeId(scope, tid, rid);
                deferredOps.replaceAll(edit -> edit.remap(tid, rid, scope));
            }
            flushDeferredOps();
            sel.onNodeAssigned(scope, tid, rid);
            ack = waitingForId.remove(pending);
        }
    }

    /** 只在对应图内匹配节点。只有主图节点才能是另一条操作的封装宿主。
     *  Node IDs are local to one graph. Only a main-graph node can own a subgraph op. */
    private record PendingAdd(int owner, int localId) {
        boolean referencedBy(GraphOp op) {
            return touchesPort(op, owner, localId)
                || (owner == -1 && op.ownerNodeId() == localId)
                || (owner == op.ownerNodeId() && (op.targetNodeId() == localId
                    || op.fromId() == localId || op.toId() == localId));
        }
    }

    // 外线在主图，但封装端的参段引用子图节点。只有该端依赖子图 ACK。
    // An outer wire depends on the child ACK through the port param, not its local endpoint IDs.
    private static boolean touchesPort(GraphOp op, int scope, int id) {
        if (scope < 0 || op.ownerNodeId() != -1
                || (op.type() != OpType.ADD_CONN && op.type() != OpType.REMOVE_CONN)) return false;
        var ids = GraphOp.parseConnPinIds(op.stringValue());
        String param = Integer.toString(id);
        return ids != null && ((op.fromId() == scope && param.equals(PinId.paramOf(ids[0])))
            || (op.toId() == scope && param.equals(PinId.paramOf(ids[1]))));
    }

    // ACK 只回显 tempId。不同图同时建点可重号，用独立请求号保留两份本地映射。
    // ACKs echo only tempId. Give simultaneous same-ID adds in different graphs distinct request IDs.
    private final Map<Integer, PendingAdd> pendingTempIds = new java.util.HashMap<>();
    boolean awaitingNodeId(int scope, int id) {
        return pendingTempIds.containsValue(new PendingAdd(scope, id));
    }
    private final Map<PendingAdd, GraphEditAckPacket> waitingForId = new java.util.HashMap<>();
    // 频段上传和改名共用顺序，保留提交当时的频道名。普通操作的 uploadChannel 为 null。
    // Order band uploads with renames using the channel at commit time. Ordinary ops have no uploadChannel.
    private record DeferredOp(GraphOp op, String uploadChannel) {
        DeferredOp remap(int tid, int rid, int scope) {
            var mapped = remapOpIds(op, tid, rid, scope);
            return mapped == op ? this : new DeferredOp(mapped, uploadChannel);
        }
    }
    private final List<DeferredOp> deferredOps = new ArrayList<>();

    /** 所有编辑先等引用的节点获得服务端 ID，包括刚建封装内的建点请求。
     *  Wait for server IDs before sending edits, including adds inside a pending encapsulation. */
    public void sendOp(GraphOp op) {
        if (spectatorView) return;
        if (shouldDefer(op)) {
            deferredOps.add(new DeferredOp(op, null));
            return;
        }
        sendReadyOp(op);
    }

    private void sendReadyOp(GraphOp op) {
        if (op.type() == OpType.ADD_NODE_REQUEST && op.tempId() > 0) {
            int requestId = op.tempId();
            while (pendingTempIds.containsKey(requestId))
                requestId = requestId == Integer.MAX_VALUE ? 1 : requestId + 1;
            pendingTempIds.put(requestId, new PendingAdd(op.ownerNodeId(), op.tempId()));
            if (requestId != op.tempId()) {
                op = GraphOp.addNodeRequest(op.graphPos(), op.ownerNodeId(), requestId, op.nodeType(),
                    op.customNodeId(), op.x(), op.y(), op.actor(), op.stringValue());
            }
        }
        host.sendOp(op);
    }

    private boolean shouldDefer(GraphOp op) {
        // 跑分期间 ACK 只重写 ID。改名和频段上传留在同一队列，避免专包抢在改名前到达。
        // During a benchmark ACKs only remap IDs. Keep renames and band uploads together so uploads cannot overtake renames.
        if (perfBench.isRunning()) return true;
        for (var pending : pendingTempIds.values())
            if (pending.referencedBy(op)) return true;
        return false;
    }

    /** 被拒的建点请求仅丢弃本图中依赖它的编辑。
     *  A rejected add discards only operations that depend on that particular node. */
    void onAddNodeRejected(int requestId) {
        var pending = pendingTempIds.remove(requestId);
        if (pending == null) return;
        deferredOps.removeIf(edit -> pending.referencedBy(edit.op()));
        history.discardRejectedAdd(pending::referencedBy);
        var graph = graphForOwner(pending.owner());
        if (graph != null) {
            graph.removeNode(pending.localId());
            remoteApplier.afterNodeRemoval(pending.owner() == ownerNodeId(), pending.localId());
            if (pending.owner() >= 0) host.getGraph().invalidateTopo();
        }
        sel.onNodeRejected(pending.owner(), pending.localId());
        var waiting = waitingForId.remove(pending);
        if (waiting != null) remapNodeId(waiting);
    }

    void flushDeferredOps() {
        // 按原顺序登记子节点请求，后续参数和连线仍要等待子节点的 ACK。
        // Register child adds in order so subsequent edits still wait for the child's ACK.
        var it = deferredOps.iterator();
        while (it.hasNext()) {
            var edit = it.next();
            var op = edit.op();
            if (!shouldDefer(op)) {
                it.remove();
                if (edit.uploadChannel() == null) sendReadyOp(op);
                else host.uploadBusBands(new BusBandUploadPacket(
                    op.graphPos(), edit.uploadChannel(), op.bands(), op.targetNodeId()));
            }
        }
    }

    /** 挂起队列和历史记录共用同一套作用域判定，保留稳定引脚和完整载荷。
     *  Apply the same scope rules to pending edits and history, retaining pin IDs and payloads. */
    static GraphOp remapOpIds(GraphOp op, int tempId, int realId, int scope) {
        int owner = scope == -1 && op.ownerNodeId() == tempId ? realId : op.ownerNodeId();
        boolean sameGraph = op.ownerNodeId() == scope;
        int target = sameGraph && op.targetNodeId() == tempId ? realId : op.targetNodeId();
        int from = sameGraph && op.fromId() == tempId ? realId : op.fromId();
        int to = sameGraph && op.toId() == tempId ? realId : op.toId();
        String value = op.stringValue();
        if (touchesPort(op, scope, tempId)) {
            var pins = GraphOp.parseConnPinIds(value);
            int side = op.fromId() == scope ? 0 : 1;
            var type = PinId.typeOf(pins[side]);
            if (type != null) pins[side] = PinId.format(type, Integer.toString(realId));
            value = GraphOp.packConnPinIds(pins[0], pins[1]);
        }
        if (owner == op.ownerNodeId() && target == op.targetNodeId()
            && from == op.fromId() && to == op.toId() && java.util.Objects.equals(value, op.stringValue())) return op;
        return new io.github.y15173334444.create_schematic_compute.graph.GraphOp(
            op.type(), op.graphPos(), owner, target,
            op.tempId(), op.nodeType(), op.x(), op.y(),
            from, op.fromPin(), to, op.toPin(),
            op.paramIndex(), op.paramValue(), value,
            op.colorBg(), op.colorBorder(), op.colorText(),
            op.sortB(), op.bands(), op.keyIndex(), op.imageFrameIndex(),
            op.hotbarSlot(), op.itemStack(), op.editVersion(), op.actor(),
            op.blobRefId(), op.imageData(), op.customNodeId());
    }

    /** 按请求发出时的宿主取用户图，切换画布不改变回执的归属。
     *  Resolve the original user graph even if the editor has since changed canvases. */
    NodeGraph graphForOwner(int scope) {
        return graphForOwner(scope, false);
    }

    /** 重做父封装后，首次恢复子节点时才建空子图。收到回执时仅查找现有图。
     *  After redoing an encapsulation, create its graph on the first child edit. Receipts only look it up. */
    NodeGraph graphForOwner(int scope, boolean createSubGraph) {
        var root = host.getGraph();
        if (scope == -1 || root == null) return root;
        var parent = root.findNode(scope);
        if (parent == null || parent.type != NodeType.ENCAPSULATION) return null;
        if (createSubGraph && parent.subGraph == null) parent.subGraph = new NodeGraph();
        return parent.subGraph;
    }

    /** 节点对象原地改号，选中/拖动引用仍有效。只迁移本画布按 ID 存储的界面状态。
     *  The node is renumbered in place. Selection and drag references stay valid. Move only ID-keyed UI state. */
    void remapUiNodeId(int tid, int rid) {
        if (expandedNodeIds.remove(tid)) expandedNodeIds.add(rid);
        var state = nodeEditStatesById.remove(tid);
        if (state != null) nodeEditStatesById.put(rid, state);
        var signature = editStateSignatures.remove(tid);
        if (signature != null) editStateSignatures.put(rid, signature);
        for (var origins : List.of(preDragPositions, pushOrigins, containedOrigins)) {
            var origin = origins.remove(tid);
            if (origin != null) origins.put(rid, origin);
        }
        if (wireFromNode == tid) wireFromNode = rid;
        if (chart.draggingCtrlNode == tid) chart.draggingCtrlNode = rid;
        if (chart.draggingXMarkerNode == tid) chart.draggingXMarkerNode = rid;
        if (editBoxDragNodeId == tid) editBoxDragNodeId = rid;
        if (customScrollDragNodeId == tid) customScrollDragNodeId = rid;
        if (customWidgetDragNodeId == tid) customWidgetDragNodeId = rid;
        nodeLibDrag.remapSpawn(tid, rid);
    }

    /** Commit any pending EditBox edit (enterAction) before undo/redo so the
     *  current edit session is captured in the undo stack.
     *  在撤销/重做前提交任何未完成的 EditBox 编辑，确保当前编辑会话入栈。 */
    void commitFocusedEditBox() {
        for (var e : enterActions.entrySet()) {
            if (e.getKey().isFocused()) { e.getValue().run(); break; }
        }
    }

    /** 提交所有未同步的 busBox 与频段改名编辑（编译与关屏共用）。
     *  全部走定向 op / BusBandUploadPacket，不做整图上传。
     *  Commit all unsynced busBox and band-rename edits (shared by compile and
     *  screen-close). All via targeted ops / BusBandUploadPacket — no whole-graph upload. */
    private void commitPendingBusEdits() {
        var pendingCommits = new java.util.ArrayList<>(nodeEditStatesById.values());
        for (var st : pendingCommits) {
            // 先同步频段（不重建编辑区），再提交总线名——总线名提交会重建编辑区，
            // 频段值已先落进 signalBands 才不会被冲掉。
            // Sync bands first (no rebuild); the bus-name commit rebuilds the edit
            // state, so the band values must reach signalBands before that happens.
            syncBandBoxes(st);
            // 有差异就交给 commitBusBox 裁决：dirty 才落库，否则丢弃并提示（#10）
            // Hand any diff to commitBusBox: dirty commits, otherwise discard + hint (#10).
            var liveBus = liveBusNode(st);
            if (st.busBox != null && liveBus != null
                && !st.busBox.getValue().equals(liveBus.signalName)) {
                bus.commitBusBox(st);
            }
        }
    }

    /** 频段 EditBox 的值是否与节点 signalBands 不一致（即有待同步的改名）。
     *  True when any band EditBox differs from the node's signalBands. */
    private boolean bandBoxesPending(EditState st) {
        var node = liveBusNode(st);
        if (node == null || node.type != NodeType.BUS_OUT || st.fields.size() <= 1) return false;
        for (int bi = 1; bi < st.fields.size(); bi++) {
            int sigIdx = bi - 1;
            if (sigIdx < node.signalBands.size()
                && !st.fields.get(bi).getValue().equals(node.signalBands.get(sigIdx))) return true;
        }
        return false;
    }

    /** 把频段 EditBox 的值写回 signalBands 并上传服务端。
     *  **不重建编辑区**，因此不会打断正在输入的用户。
     *  Write band EditBox values back into signalBands and upload them. Never rebuilds
     *  the edit state, so it cannot interrupt someone mid-typing.
     *
     * @return 是否有改动被同步 / whether anything was synced
     */
    private boolean syncBandBoxes(EditState st) {
        var node = liveBusNode(st);
        if (node == null || node.type != NodeType.BUS_OUT || st.fields.size() <= 1) return false;
        boolean changed = false;
        for (int bi = 1; bi < st.fields.size(); bi++) {
            int sigIdx = bi - 1;
            if (sigIdx < node.signalBands.size()) {
                String val = st.fields.get(bi).getValue();
                if (!val.equals(node.signalBands.get(sigIdx))) {
                    node.signalBands.set(sigIdx, val);
                    node.bandsDirty = true;
                    changed = true;
                }
            }
        }
        if (changed) {
            // 结构上传不因冲突跳过 —— 服务端按两层语义处理：结构落盘、定义仍归 owner
            //（旧闸值把冲突者的频段编辑永久锁在本地，服务端副本变旧，改名夺回定义权时
            // 旧频段经广播灌回 —— 「编辑区频段回退」的根因）。
            // Structure uploads are never skipped for conflicts — the server splits the two
            // layers (structure writes through, definition stays with the owner). The old gate
            // locked a conflicted node's band edits client-side forever, leaving the server
            // copy stale; the moment a rename handed it definition rights, the stale bands
            // broadcast back down — the "edit-panel bands revert" root cause.
            uploadBusBands(node);
        }
        return changed;
    }

    /** 频段专包只能定位主图的已命名频道。首次命名前先按节点 ID 保存频段，改名时服务端会沿用它们。
     *  The upload packet requires a named channel in the root graph. Save bands by node ID before the first
     *  rename so the server can carry them over to the new channel. */
    void uploadBusBands(GraphNode node) {
        if (spectatorView || node.type != NodeType.BUS_OUT) return;
        // 超限旧图保留原行，删回上限后再同步。 / Keep oversized legacy lists intact until reduced to the limit.
        if (node.bandCount() > BusBandUploadPacket.MAX_BANDS) return;
        var op = GraphOp.setBands(host.getBlockPos(), ownerNodeId(), node.id,
            List.copyOf(node.signalBands), host.getPlayerUUID());
        if (op.ownerNodeId() >= 0 || node.signalName == null || node.signalName.isEmpty()) {
            sendOp(op);
        } else if (shouldDefer(op)) {
            deferredOps.add(new DeferredOp(op, node.signalName));
        } else {
            host.uploadBusBands(new BusBandUploadPacket(op.graphPos(), node.signalName, op.bands(), node.id));
        }
    }

    /**
     * 总线名 / 频段名的**防抖自动提交**（每 tick 调用）。
     * Debounced auto-commit for bus-name / band-name edits (called each tick).
     *
     * <p>背景：这两个输入框既没有 responder 也不走 enterActions —— 注释写得很清楚，
     * "由 recompile 批量同步"。结果就是协作者只有等编辑者点编译或关屏才能看到改名，
     * 而 PRIVATE/TEXT 等同类命名框都是逐字符实时同步的，行为不一致。
     * Background: neither box has a responder and neither goes through enterActions —
     * the comments say so outright ("synced in batch by recompile"). Collaborators
     * therefore only saw a rename once the editor hit compile or closed the screen,
     * while the PRIVATE/TEXT name boxes synced on every keystroke.
     *
     * <p>为什么防抖而不是逐字符：总线名提交（{@code commitBusBox}，现位于
     * {@link GraphBusEditor}）要清旧频道的全局
     * 数据、重评估冲突、按 BUS_IN/BUS_OUT 分别处理频段，最后还会重建编辑区。逐字符触发
     * 会把"abc"打成"a"→"ab"→"abc"三次改名，中间名字全是无效频道，对端 BUS_IN 还会
     * 反复跟着换频段定义。静止 {@value GraphBusEditor#BUS_EDIT_DEBOUNCE_TICKS} tick 后再提交，
     * 一次只发最终值。
     * Why debounce instead of per keystroke: committing a bus name clears the old
     * channel's global data, re-evaluates conflicts, handles bands differently for
     * BUS_IN vs BUS_OUT, and finally rebuilds the edit state. Per-keystroke would
     * rename "a" then "ab" then "abc" — two throwaway channels in the middle, and the
     * peer's BUS_IN would keep swapping its band definition. Waiting for
     * {@value GraphBusEditor#BUS_EDIT_DEBOUNCE_TICKS} idle ticks sends only the final value.
     */
    private void tickDebouncedBusEdits() {
        var states = new java.util.ArrayList<>(nodeEditStatesById.values());
        for (var st : states) {
            var liveBus = liveBusNode(st);
            if (st.busBox == null || liveBus == null) continue;
            // 只推进用户敲键产生的改名；非 dirty 的差异不进入防抖（#10）
            // Only user-keystroke renames enter the debounce; non-dirty diffs do not (#10).
            boolean namePending = bus.shouldCommitBusName(
                st.busNameUserDirty, st.busBox.getValue(), liveBus.signalName);
            boolean bandsPending = bandBoxesPending(st);
            if (!namePending && !bandsPending) { st.busEditIdleTicks = 0; continue; }
            if (++st.busEditIdleTicks < GraphBusEditor.BUS_EDIT_DEBOUNCE_TICKS) continue;
            st.busEditIdleTicks = 0;
            syncBandBoxes(st);
            if (namePending) bus.commitBusBox(st);
        }
    }

    /** 关屏前提交所有未同步的局部编辑：所有 enterActions（每个动作都有"值未变即
     *  空操作"的守卫，幂等——覆盖已聚焦的 W/H 等提交型输入框，以及 TAB 切走焦点后
     *  遗留的未提交文本）+ busBox + 频段改名。全部走定向 op/包，不做整图上传——
     *  整图上传会用本客户端旧快照覆盖服务端，冲掉其他玩家并发的编辑。
     *  Commit all unsynced local edits before the screen closes: every enterAction
     *  (each is guarded to no-op when unchanged — covers the focused commit-type
     *  boxes like IMAGE W/H plus text left uncommitted after TAB moved focus away)
     *  + busBox + band renames. All via targeted ops/packets, no whole-graph upload,
     *  which would overwrite the server graph with this client's stale snapshot and
     *  clobber other players' concurrent edits. */
    public void commitPendingEditsForClose() {
        for (var e : new java.util.ArrayList<>(enterActions.entrySet())) {
            e.getValue().run();
        }
        commitPendingBusEdits();
    }

    // ── 编辑状态 (Edit state) ──
    /** 相机 X 偏移（图空间）/ camera X offset (graph space) */
    public float camX=0, camY=0, zoom=1f;
    /** 相机 Y 偏移（图空间）/ camera Y offset (graph space) */
    /** 缩放级别 0.25x~4x / zoom level 0.25x~4x */
    // ── 视角书签面板 + 相机过渡（已拆至 GraphViewBookmarks；调用点保留原控制流 / view bookmarks + camera transitions split into GraphViewBookmarks; call sites keep the original control flow）──
    final GraphViewBookmarks viewBookmarks = new GraphViewBookmarks(this);
    final GraphHitTester hits = new GraphHitTester(this);
    final GraphSelectionOps sel = new GraphSelectionOps(this);
    final GraphActionExecutor actions = new GraphActionExecutor(this);
    final GraphKeyRouter keys = new GraphKeyRouter(this);
    final GraphPopups popups = new GraphPopups(this);
    /** 「文件」面板动作面（新建图/导入/导出/撤销/重做的真正行为）。
     *  The Files-panel action face (real behavior of new-graph/import/export/undo/redo). */
    final GraphFileActions files = new GraphFileActions(this);
    final GraphChartEditor chart = new GraphChartEditor(this);
    final GraphCommentOps commentOps = new GraphCommentOps(this);
    final GraphEditAreaClicks editArea = new GraphEditAreaClicks(this);
    /** 键入/释放/字符路由已迁 {@link GraphKeyRouter}；签名冻结（宿主屏经
     *  AbstractGraphScreen 委托本入口）。 / Key/char routing moved to
     *  {@link GraphKeyRouter}; signatures frozen (host screens delegate through
     *  AbstractGraphScreen). */
    public boolean keyPressed(int key, int sc, int mod) { return keys.keyPressed(key, sc, mod); }
    public boolean keyReleased(int key, int sc, int mod) { return keys.keyReleased(key, sc, mod); }
    public boolean charTyped(char ch, int mod) { return keys.charTyped(ch, mod); }

    /** 键位提交门面：实现已迁 {@link GraphKeyRouter}，签名冻结
     *  （EditPanelUploadRoundTripTest 调用本入口）。 / Key-binding commit facade:
     *  implementation moved to {@link GraphKeyRouter}; signature frozen
     *  (EditPanelUploadRoundTripTest calls this entry). */
    void commitKeyBinding(io.github.y15173334444.create_schematic_compute.graph.GraphNode en, int idx) {
        keys.commitKeyBinding(en, idx);
    }

    /** 控制点序列化门面：实现已迁 {@link GraphChartEditor}，签名冻结
     *  （NodeEditStateFactory 调用本入口）。 / Control-point serialization facade:
     *  implementation moved to {@link GraphChartEditor}; signature frozen
     *  (NodeEditStateFactory calls this entry). */
    static String encodeCtrlPoints(float[] cx, float[] cy) {
        return GraphChartEditor.encodeCtrlPoints(cx, cy);
    }

    // ── 总线编辑器（commitBusBox / 冲突重评估 / 频段同步，步骤 6d 拆出 / bus editing split into GraphBusEditor, step 6d）──
    final GraphBusEditor bus = new GraphBusEditor(this);
    // ── 右缘侧边栏（节点库/工具/书签/设置；docs/graph-editor-sidebar-plan.md）──
    // ── Right-edge sidebar (node library / tools / bookmarks / settings) ──
    final GraphSidebar sidebar = new GraphSidebar(this);

    /** 会话更换前释放仍引用旧数据源的侧栏页。 / Drop pages that hold the previous session's data sources. */
    public void closeSidebar() { sidebar.close(); }
    // ── 侧栏性能测试运行器（构造只存本编辑器引用；生命周期跟随编辑器，状态在
    //    PerfBenchmark 里；docs/graph-editor-render-performance-plan.md §3.6）──
    // ── Sidebar performance-test runner (construction only stores this editor; its
    //    lifetime follows the editor, the state lives in PerfBenchmark; plan §3.6) ──
    /** 侧栏性能测试运行器（包内可见；跨包子类屏经 {@link AbstractGraphScreen#isPerfTestRunning()}
     *  / {@link AbstractGraphScreen#cancelPerfTestIfRunning()} 窄面判断与作废，不直接读本字段）。
     *  The sidebar perf-test runner (package-private; cross-package subclass screens use the
     *  {@link AbstractGraphScreen#isPerfTestRunning()} /
     *  {@link AbstractGraphScreen#cancelPerfTestIfRunning()} narrow faces instead of this field). */
    final PerfBenchDriver perfBench;

    /** 性能测试临时图（null = 正常使用用户图）。非 null 时 {@link #getGraph()} 返回它，
     *  是渲染 / 编辑路径的唯一入口；服务端权威图与用户当前图都不受影响。
     *  The perf-test temporary graph (null = the user graph is in use). While non-null,
     *  {@link #getGraph()} returns it — the sole entry for render / edit paths; neither the
     *  server-authoritative graph nor the user's current graph is affected. */
    private NodeGraph perfTestGraph;
    // ── 图内 `/` 控制台叠加层（C 阶段步骤 5，规格 §4.1 Q6=A；状态机与命令解析在
    //    GraphConsole.Core，纯逻辑 headless 可测；本字段只注入三条编辑器侧接线）──
    // ── The in-editor "/" console overlay (Phase-C step 5, spec §4.1 Q6=A); state machine
    //    and command parsing live in GraphConsole.Core (pure, headless-testable); this
    //    field only injects the three editor-side wires. ──
    public final io.github.y15173334444.create_schematic_compute.client.GraphConsole console;

    /** 清除所有临时视角（客户端断开/切换存档时调用，防止跨存档污染）。
     *  Clear all temp views (called on client disconnect/world switch, prevents cross-world pollution). */
    public static void clearTempView() { GraphViewBookmarks.clearTempView(); }
    // ── Phase 2 渲染缓存 —— 状态未变时跳过昂贵的渲染层 ──
    // Phase 2 render cache — skip expensive layers when nothing changed
    /** 上次渲染时的图代数 / graph generation at last render */
    private int lastRenderedGen = -1;
    /** 上次渲染时的相机位置和缩放 / camera position and zoom at last render */
    private float lastRenderedCamX, lastRenderedCamY, lastRenderedZoom;
    /** 上次渲染时的屏幕尺寸 / screen dimensions at last render */
    private int lastRenderedScreenW, lastRenderedScreenH;
    /** 当前正在拖拽的节点 / the node currently being dragged */
    public GraphNode draggingNode=null, selectedNode=null;
    /** 当前选中的单个节点 / the currently selected single node */
    /** 多选节点集合 / set of selected nodes (for multi-select) */
    public final Set<GraphNode> selectedNodes = new HashSet<>();
    /** 拖拽时鼠标相对于节点左上角的偏移 / mouse offset from node top-left during drag */
    public float dragOffX, dragOffY;
    /** 是否正在平移视图 / whether view is being panned */
    public boolean panning=false;
    /** CUSTOM 编辑区滚动条拖拽：节点 id（-1 = 无）与上次的节点局部 y（客户端瞬态）。
     *  CUSTOM edit-area scrollbar drag: the node id (-1 = none) and the last node-local y
     *  (client-transient). */
    int customScrollDragNodeId = -1;
    float customScrollDragLastY;

    /** CUSTOM 滑块/面板拖拽：节点 id、组件序位、是否面板（客户端瞬态；写值经既有
     *  SET_PARAM op，拖拽期间按 80ms 节流，松手补齐）。/ CUSTOM slider/pad drag: node id,
     *  widget index, pad flag (client-transient; writes ride the existing SET_PARAM op,
     *  throttled to 80ms during the drag and flushed on release). */
    int customWidgetDragNodeId = -1;
    int customWidgetDragIndex = -1;
    boolean customWidgetDragPad = false;
    long customWidgetLastSendMs = 0;
    float customWidgetLastSentA = Float.NaN;
    float customWidgetLastSentB = Float.NaN;
    // 仅补发本次拖动产生的值，避免松手时把接线轴或远端更新的参数写回。
    // Only flush values from this drag. Never echo a wired axis or a remote update.
    private float customWidgetPendingA = Float.NaN;
    private float customWidgetPendingB = Float.NaN;

    /** 开始拖拽某 CUSTOM 组件（滑块或二维面板）。/ Starts dragging a CUSTOM widget
     *  (a slider or a 2-D pad).
     *  @param nodeId 节点 id / the node id
     *  @param index 组件序位 / the widget/pad index
     *  @param isPad true = 二维面板 / true = a 2-D pad
     *  @param sentA 点击已发送的滑块值或 x 值 / slider or x value already sent on press
     *  @param sentB 点击已发送的 y 值 / y value already sent on press */
    void beginCustomWidgetDrag(int nodeId, int index, boolean isPad, float sentA, float sentB) {
        customWidgetDragNodeId = nodeId;
        customWidgetDragIndex = index;
        customWidgetDragPad = isPad;
        customWidgetLastSendMs = System.currentTimeMillis();
        customWidgetLastSentA = sentA;
        customWidgetLastSentB = sentB;
        customWidgetPendingA = customWidgetPendingB = Float.NaN;
    }

    /** 拖拽推进：按光标在轨道/面板上的位置更新本地参数并发 SET_PARAM（80ms 节流）。
     *  Advances the drag: maps the cursor onto the track/pad, updates the local params and
     *  sends SET_PARAM (80ms throttle).
     *  @param mx 鼠标屏幕 x / the mouse screen x
     *  @param my 鼠标屏幕 y / the mouse screen y
     *  @return 本次拖动被组件消费时为 true / true when a widget consumed this drag */
    private boolean handleCustomWidgetDrag(double mx, double my) {
        if (customWidgetDragNodeId < 0) return false;
        var graph = getGraph();
        var n = graph.findNode(customWidgetDragNodeId);
        if (n == null) { customWidgetDragNodeId = -1; return false; }
        var spec = io.github.y15173334444.create_schematic_compute.graph.CustomNodeRegistry.get(n.customId);
        var st = nodeEditStatesById.get(n.id);
        if (spec == null || st == null) return true;
        float sx = ScreenTransform.nodeX(this::c2sX, n), sy = ScreenTransform.nodeY(this::c2sY, n);
        int lmx = (int) ((mx - sx) / zoom), lmy = (int) ((my - sy) / zoom);
        int nodeW = Math.round(NodeRenderer.nw(n));
        int contentRight = EditWidgetGeometry.contentRight(spec, nodeW);
        int rowBase = EditWidgetGeometry.rowBase(
            EditAreaGeometry.editAreaTopWithChart(n, zoom), st.customScroll);
        customWidgetPendingA = customWidgetPendingB = Float.NaN;
        if (customWidgetDragPad) {
            var pads = spec.ui().pads();
            if (customWidgetDragIndex < 0 || customWidgetDragIndex >= pads.size()) {
                customWidgetDragNodeId = -1;
                return true;
            }
            var pad = pads.get(customWidgetDragIndex);
            int row = EditWidgetGeometry.padRow(spec, customWidgetDragIndex);
            int ry = EditAreaGeometry.rowY(rowBase, row);
            int cy0 = ry + 4, cy1 = ry + EditWidgetGeometry.padBlockH() - 4;
            int xIdx = EditWidgetGeometry.paramIndex(spec, pad.xParamKey());
            int yIdx = EditWidgetGeometry.paramIndex(spec, pad.yParamKey());
            if (xIdx < 0 || yIdx < 0 || xIdx >= n.params.length || yIdx >= n.params.length) return true;
            if (!customPinConnected(graph, n, pad.xPin())) {
                customWidgetPendingA = EditWidgetGeometry.padAxisValue(
                    pad.minX(), pad.maxX(), lmx, 8, contentRight - 4, false);
                n.params[xIdx] = customWidgetPendingA;
            }
            if (!customPinConnected(graph, n, pad.yPin())) {
                customWidgetPendingB = EditWidgetGeometry.padAxisValue(
                    pad.minY(), pad.maxY(), lmy, cy0, cy1, true);
                n.params[yIdx] = customWidgetPendingB;
            }
        } else {
            var widgets = spec.ui().widgets();
            if (customWidgetDragIndex < 0 || customWidgetDragIndex >= widgets.size()) {
                customWidgetDragNodeId = -1;
                return true;
            }
            var widget = widgets.get(customWidgetDragIndex);
            if (widget.kind() != io.github.y15173334444.create_schematic_compute.api.CustomWidget.Kind.SLIDER)
                return true;
            if (customPinConnected(graph, n, widget.pin())) return true;
            int pIdx = EditWidgetGeometry.paramIndex(spec, widget.paramKey());
            if (pIdx < 0 || pIdx >= n.params.length) return true;
            int bw = EditWidgetGeometry.rowWidth(contentRight);
            customWidgetPendingA = EditWidgetGeometry.sliderValueAt(widget, lmx,
                EditWidgetGeometry.sliderTrackX0(4, bw), EditWidgetGeometry.sliderTrackX1(4, bw));
            n.params[pIdx] = customWidgetPendingA;
        }
        long now = System.currentTimeMillis();
        if (now - customWidgetLastSendMs >= 80) {
            flushWidgetDrag(graph);
            customWidgetLastSendMs = now;
        }
        return true;
    }

    /** 松手收尾：把拖拽的最终值补齐到服务端（节流窗口内未发的最后一次）。/ Finishes the
     *  drag: flushes the final values (the last window the throttle held back).
     *  @param graph 当前图 / the live graph */
    void finishCustomWidgetDrag(NodeGraph graph) {
        if (customWidgetDragNodeId < 0) return;
        flushWidgetDrag(graph);
        customWidgetDragNodeId = -1;
        customWidgetDragIndex = -1;
        customWidgetDragPad = false;
    }

    // 节流发送与松手走同一路径，按当前图逐轴复核连线。
    // Both throttled updates and release recheck each wire against the live graph.
    private void flushWidgetDrag(NodeGraph graph) {
        var n = graph != null ? graph.findNode(customWidgetDragNodeId) : null;
        var spec = n != null
            ? io.github.y15173334444.create_schematic_compute.graph.CustomNodeRegistry.get(n.customId)
            : null;
        if (n != null && spec != null) {
            if (customWidgetDragPad) {
                var pads = spec.ui().pads();
                if (customWidgetDragIndex >= 0 && customWidgetDragIndex < pads.size()) {
                    var pad = pads.get(customWidgetDragIndex);
                    int xIdx = EditWidgetGeometry.paramIndex(spec, pad.xParamKey());
                    int yIdx = EditWidgetGeometry.paramIndex(spec, pad.yParamKey());
                    customWidgetLastSentA = flushWidgetAxis(graph, n, pad.xPin(), xIdx,
                        customWidgetPendingA, customWidgetLastSentA);
                    customWidgetLastSentB = flushWidgetAxis(graph, n, pad.yPin(), yIdx,
                        customWidgetPendingB, customWidgetLastSentB);
                }
            } else {
                var widgets = spec.ui().widgets();
                if (customWidgetDragIndex >= 0 && customWidgetDragIndex < widgets.size()) {
                    var widget = widgets.get(customWidgetDragIndex);
                    int pIdx = EditWidgetGeometry.paramIndex(spec, widget.paramKey());
                    customWidgetLastSentA = flushWidgetAxis(graph, n, widget.pin(), pIdx,
                        customWidgetPendingA, customWidgetLastSentA);
                }
            }
        }
        customWidgetPendingA = customWidgetPendingB = Float.NaN;
    }

    private float flushWidgetAxis(NodeGraph graph, GraphNode n, int pin, int index,
                                  float pending, float sent) {
        if (!Float.isFinite(pending) || Float.compare(sent, pending) == 0
            || index < 0 || index >= n.params.length || Float.compare(n.params[index], pending) != 0
            || customPinConnected(graph, n, pin)) return sent;
        sendSetParam(n.id, index, pending);
        return pending;
    }

    private void sendSetParam(int nodeId, int paramIdx, float value) {
        var op = io.github.y15173334444.create_schematic_compute.graph.GraphOp.setParam(
            host.getBlockPos(), ownerNodeId(), nodeId, paramIdx, value, host.getPlayerUUID());
        sendOp(op);
        recordOp(op, 0, 0, 0, null);
    }

    static boolean customPinConnected(NodeGraph graph, GraphNode n, int pin) {
        return pin >= 0 && graph != null && graph.hasInputConnection(n.id, pin);
    }

    /** 开始拖拽某节点的编辑区滚动条（局部 y 由点击侧给出）。/ Starts dragging a node's
     *  edit-area scrollbar (the click side supplies the local y).
     *  @param nodeId 节点 id / the node id
     *  @param localY 节点局部 y / the node-local y */
    void beginCustomScrollDrag(int nodeId, float localY) {
        customScrollDragNodeId = nodeId;
        customScrollDragLastY = localY;
    }

    /** 滚动条拖拽推进：内容随拇指位移按「内容/视口」比例滚动，钳制到两端。
     *  Advances the scrollbar drag: content scrolls by the thumb delta scaled by
     *  content/viewport and clamps at both ends.
     *  @param my 鼠标屏幕 y / the mouse screen y
     *  @return 本次拖动被滚动条消费时为 true / true when the scrollbar consumed this drag */
    private boolean handleCustomScrollDrag(double my) {
        if (customScrollDragNodeId < 0) return false;
        var n = getGraph().findNode(customScrollDragNodeId);
        if (n == null) { customScrollDragNodeId = -1; return false; }
        var spec = io.github.y15173334444.create_schematic_compute.graph.CustomNodeRegistry.get(n.customId);
        var st = nodeEditStatesById.get(n.id);
        if (spec == null || st == null) return true;
        float localY = (float) ((my - ScreenTransform.nodeY(this::c2sY, n)) / zoom);
        int contentH = io.github.y15173334444.create_schematic_compute.graph.SpatialIndex.customEditContentHeight(spec);
        int viewH = Math.max(1, io.github.y15173334444.create_schematic_compute.graph.SpatialIndex.customEditViewHeight(spec));
        int delta = Math.round((localY - customScrollDragLastY) * (float) contentH / viewH);
        st.customScroll = EditWidgetGeometry.clampScroll(spec, st.customScroll + delta);
        customScrollDragLastY = localY;
        return true;
    }

    /** 平移起始鼠标坐标 / pan start mouse position */
    public float panLastX, panLastY;
    /** 本次平移由 PAN 按住组合键启动（非鼠标拖动）——keyReleased 负责结束，
     *  mouseReleased 不得误停；鼠标拖动平移时为 false。
     *  The current pan was started by PAN's hold-combo key (not a mouse drag):
     *  keyReleased ends it and mouseReleased must not; false for button-drag pans. */
    boolean panByKey=false;
    /** 菜单刚由键序触发打开——下一个字符输入吞掉（防搜索框吃到开菜单的键）。
     *  The menu was just opened by a key-sequence trigger — the next character input
     *  is swallowed (the search box never eats the opening key). */
    boolean menuOpenedByKey=false;
    /** 是否正在拖拽连线 / whether a wire is being dragged */
    public boolean draggingWire=false;
    /** 连线源节点和引脚索引 / wire source node and pin index */
    public int wireFromNode=-1, wireFromPin=-1;
    /** 连线当前末端坐标（图空间）/ current wire end position (graph space) */
    public float wireEndX, wireEndY;
    // ── DEBUG_SIGNAL_GEN 控制点拖拽 / control point drag ──
    // ── DEBUG_SIGNAL_GEN x 标记拖拽 / x marker drag ──
    int editBoxDragNodeId = -1; // node id whose EditBox is being drag-selected
    /** 添加节点菜单是否可见 / whether the add-node menu is visible */
    public boolean showMenu=false;
    /** 菜单位置（屏幕坐标）/ menu position (screen coords) */
    public float menuX, menuY;
    /** 菜单中当前选中的节点类型 / currently selected node type in menu */
    public NodeType selectedMenuType=null;
    /** 保存反馈文字显示的截止时间戳 / expiration timestamp for save feedback text */
    public long saveFeedbackUntil=0;
    /** 保存反馈文字内容 / save feedback text content */
    public String saveFeedbackText="";
    /** 循环依赖警告文字 / cycle dependency warning text */
    public String cycleWarning=null;
    // ── 导入/导出封装节点对话框 (Import/export encapsulation node dialog) ──
    /** 是否启用网格吸附 / whether grid snap is enabled */
    public boolean gridSnapEnabled;
    // ── 多节点展开：Set + 每节点独立编辑状态 (Multi-node expand: Set + per-node independent edit states) ──
    /** 当前展开的节点 ID 集合 / set of currently expanded node IDs */
    public final java.util.Set<Integer> expandedNodeIds = new java.util.HashSet<>();
    /** 每个节点的独立编辑控件状态（EditBox、按钮位置、频段等）。
     *  Per-node independent edit control state (EditBoxes, button positions, bands, etc.). */
    public static class EditState {
        public final java.util.List<net.minecraft.client.gui.components.EditBox> fields = new java.util.ArrayList<>();
        /** 每个 field 对应的参数索引（用于参数引脚映射和渲染） (Param index each field maps to, for param pin mapping and rendering) */
        public final java.util.List<Integer> fieldParamIndices = new java.util.ArrayList<>();
        // 按参数槽位刷新输入框及其提交基线。CUSTOM 等节点的字段顺序与槽位不一一对应。
        // Refresh a box and its commit baseline by parameter slot. CUSTOM rows can skip slots.
        final Map<Integer, Consumer<GraphOp>> fieldCorrections = new java.util.HashMap<>();

        void refreshCorrectedField(GraphOp correction) {
            var refresh = fieldCorrections.get(correction.paramIndex());
            if (refresh != null) refresh.accept(correction);
        }

        public String[] paramKeys;
        /** 每个 field 的显示标签（与 {@code fields} 平行；内置 = paramKeys 同序，
         *  CUSTOM = schema 控件 key 的**字段序**子列——字段只含 NUMBER/TEXT，BOOL/ITEM
         *  混排在前时 paramKeys 序会错位，审查批 (c)3）。
         *  Per-field display labels (parallel to {@code fields}; built-ins = paramKeys in
         *  order, CUSTOM = the schema keys' *field-order* sublist — fields hold only
         *  NUMBER/TEXT, so mixed BOOL/ITEM params ahead would misalign paramKeys, review
         *  (c)3). */
        public final java.util.List<String> fieldLabels = new java.util.ArrayList<>();
        public int freqSlotSelected = -1; // -1 = none; REDSTONE = 0/1 slot; CUSTOM = itemParams index (batch D)
        /** CUSTOM 编辑区滚动偏移（客户端瞬态：不持久化、不参与协作同步；关闭编辑器即丢弃）。
         *  CUSTOM edit-area scroll offset (client-transient: not persisted, not synced; dropped
         *  when the editor closes). */
        public int customScroll = 0;
        public boolean listeningForKey = false;
        public NodeGraph graph;
        /** 有参数引脚连线时阻止折叠（值由连线决定，编辑区已隐藏） (Block collapse when param pin has a connection — value is connection-driven, edit field hidden) */
        public boolean blockCollapse;
        /** 频段 +/- 按钮位置（仅 BUS_IN/OUT 用） (Band +/- button positions, BUS_IN/OUT only) */
        public float bandAddBtnX, bandAddBtnY, bandAddBtnW, bandAddBtnH;
        public float bandRemoveBtnX, bandRemoveBtnY, bandRemoveBtnW, bandRemoveBtnH;
        /** BUS 总线名 EditBox（用于失焦/Enter 提交检测） (BUS name EditBox, for focus-lost / Enter commit detection) */
        public net.minecraft.client.gui.components.EditBox busBox;
        public GraphNode busNode;
        /** 频道名是否由**用户敲键**产生待提交改动。程序装入的文本（面板重建保留草稿 /
         *  远端 SET_DISPLAY_TEXT 刷新）一律不得回写服务端（issue #10）。
         *  Whether the pending channel-name edit came from a real user keystroke.
         *  Programmatically loaded text (preserved draft on panel rebuild, remote
         *  SET_DISPLAY_TEXT refresh) must never be written back (issue #10). */
        public boolean busNameUserDirty = false;
        /** 总线名/频段名输入框自检测到未同步改动以来经过的 tick，供防抖自动提交用。
         *  Ticks elapsed since an unsynced bus-name / band-name edit was noticed, for
         *  the debounced auto-commit. */
        public int busEditIdleTicks = 0;
        /** busBox 草稿的**基线权威名**（草稿装载时的 signalName）：提交判定除了 #10 的
         *  dirty 门，还要求权威名未在草稿存活期间被挪动——回声/收敛/另一端提交把权威名
         *  挪走后，本端的过期草稿若照常提交会把旧名写回服务端（实测回弹乒乓）。基线在
         *  每次 programmatic 装载/重建/回弹重载时刷新。
         *  The busBox draft's **baseline authoritative name** (the signalName at draft
         *  load): the commit gate requires — on top of the #10 dirty flag — that the
         *  authoritative name has not moved while the draft was alive; an echo/convergence/
         *  peer-commit that moved it would otherwise see this client's stale draft commit
         *  the old name back (the measured bounce ping-pong). The baseline refreshes at
         *  every programmatic load / rebuild / bounce reload. */
        public String busNameDraftBase = null;
        /** ColorPickerButton for TEXT/DATA node color editing */
        public ColorPickerButton colorButton;
        /** Mode toggle pending confirmation state (DEBUG_SIGNAL_GEN) */
        public int pendingSetMode = -1;       // -1=none, 0/1=target setMode
        public long pendingSetModeExpireMs = 0;
        public int pendingOutMode = -1;       // -1=none, 0/1=target outMode
        public long pendingOutModeExpireMs = 0;
    }
    /** 节点 ID → 编辑状态 的映射 / node ID → EditState mapping */
    public final java.util.Map<Integer, EditState> nodeEditStatesById = new java.util.HashMap<>();

    // ── 顶条高度常量（顶栏已退役；供监视器显示模式等自带顶条的表面共用）──
    // ── Top-strip height constant (the top bar is retired; shared by surfaces with
    //    their own top strip, e.g. the monitor display mode) ──

    /** 顶条高度。图编辑器自身已不按它排版（三键贴角、图名住侧边栏）；
     *  监视器显示模式等表面仍以它为自家顶条高度。
     *  Top-strip height. The graph editor no longer lays itself out against it (the
     *  buttons hug the corner, the name lives in the sidebar); monitor display mode
     *  and friends still use it for their own strips. */
    public static final int TOP_BAR_H = 22;

    /** 顶栏名称输入框：值提交到 {@code graph.customName}（SET_BLOCK_NAME op，逐字符同步
     *  —— 与 PRIVATE/TEXT 命名框一致；名称是纯视觉数据，无 commitBusBox 那样的重副作用，
     *  所以不需要防抖）。/ Top-bar name EditBox: commits to {@code graph.customName}
     *  (SET_BLOCK_NAME, synced per keystroke — same as the PRIVATE/TEXT name boxes; the
     *  name is pure visual data with none of commitBusBox's heavy side effects, so no
     *  debounce is needed). */
    EditBox topBarNameEdit;
    /** 顶栏方块名框是否正在编辑（图名软锁上报用，GraphPresenceTracker 读取）。
     *  Whether the top-bar block-name box is being edited (read by GraphPresenceTracker for the graph-name soft lock). */
    boolean isGraphNameEditing() { return topBarNameEdit != null && topBarNameEdit.isFocused(); }
    /** EditBox → 提交动作（回车或失焦时执行） (EditBox → commit action, executed on Enter or focus loss) */
    final java.util.Map<net.minecraft.client.gui.components.EditBox, Runnable> enterActions = new java.util.HashMap<>();
    boolean suppressEditBoxResponder = false; // suppress SET_PARAM echo from remote ops (H3) (抑制远程SET_PARAM回显)
    /** 取色器控件（注释节点颜色编辑共用；界面主题色调整已移至 EditorSettingsScreen） / the color picker widget instance
     *  (shared by the comment color popup; editor theme colors moved to EditorSettingsScreen) */
    public final ColorPickerWidget colorPicker = new ColorPickerWidget();
    // ── 框选 + 多选拖拽状态 (Box-select + multi-drag state) ──
    /** TAB 键是否按下（进入框选/多选模式）/ whether TAB is held (box-select/multi-select mode) */
    boolean tabHeld = false;
    /** 是否正在进行框选 / whether box-select is active */
    boolean boxSelecting = false;
    /** 框选起止坐标（屏幕空间）/ box-select start and end coords (screen space) */
    float boxSX, boxSY, boxEX, boxEY;
    /** 是否正在进行多选拖拽 / whether multi-drag is active */
    boolean multiDragging = false;
    /** 多选拖拽中被点击的节点 / the node clicked during multi-drag */
    private GraphNode multiClickedNode = null;
    /** 多选节点组的几何中心 / geometric center of the multi-selected node group */
    private float multiCenterX, multiCenterY;
    long prevGpadButtons = 0; // for gamepad button edge detection in binding mode (手柄按键边缘检测)
    /** 多选拖拽时每个节点的起始位置 / per-node starting positions during multi-drag */
    final java.util.Map<GraphNode, float[]> multiDragOrigins = new java.util.HashMap<>();
    // ── 鼠标坐标缓存（供 X 键删除用） (Cached mouse coords for X-key deletion) ──
    /** 上次记录的鼠标坐标（图空间）/ last recorded mouse position (graph space)
     *  （包级：GraphPresenceTracker 上报临场光标时取用 / package level: read by GraphPresenceTracker for the presence cursor） */
    double lastMouseX, lastMouseY;

    // ── Z-order (B-layer) drag state ──
    int preDragSortB = 0;
    final java.util.Map<GraphNode, Integer> preDragSortBs = new java.util.HashMap<>();
    final java.util.List<GraphNode> containedDragNodes = new java.util.ArrayList<>();
    // Comment push-aside: nodes pushed out of the way during comment drag (sync + undo)
    // 注释撞开：拖动注释时被推开的框外节点（同步+撤销）
    final java.util.Set<GraphNode> pushedDragNodes = new java.util.HashSet<>();
    final java.util.Map<Integer, float[]> pushOrigins = new java.util.HashMap<>();
    final java.util.Map<Integer, float[]> containedOrigins = new java.util.HashMap<>();
    static final float PUSH_MARGIN = 4f;
    // Old position for MOVE_NODE undo (移动撤销旧坐标)
    float preDragX, preDragY;
    private final java.util.Map<Integer, float[]> preDragPositions = new java.util.HashMap<>(); // H7: per-node pre-drag coords (每节点拖动前坐标)

    // ── P2 Presence（已拆至 GraphPresenceTracker，下方保留门面委托 / split into GraphPresenceTracker; thin facade delegates below）──
    final GraphPresenceTracker presence = new GraphPresenceTracker(this);
    // 拖动临场流（docs/packet-flood-rate-limit-plan.md §三，批 1）：拖拽中的位置/尺寸更新
    // 出站 + 远端覆盖层帧影——拖拽期间不再逐节点发编辑 op（多选拖 20N 包/s 拖空 EDIT_OP 桶
    // 的洪水源头），松手时由 finish* 路径发持久 op（松手即提交）。
    // Drag presence stream (plan doc §3, batch 1): outbound transient drag geometry + the
    // remote overlay frame shadow — drags no longer emit per-node edit ops (the 20N-packets/s
    // EDIT_OP-bucket-draining flood source); the release finish* paths still send durable ops
    // (commit on release).
    final GraphDragStreamTracker dragStream = new GraphDragStreamTracker(this);
    // 节点库拖动建点（预览磁贴 → 画布）：拖动虚影 + 落点缩放/虚影动画状态机。
    // Node-library drag-to-create (preview tile → canvas): the drag ghost + the drop
    // scale/puff animation state machine.
    final NodeLibraryDrag nodeLibDrag = new NodeLibraryDrag(this);
    private long lastDragFrameNs;

    /** True if any remote player is currently editing the given node (pixel editor etc).
     *  节点软锁（实现见 GraphPresenceTracker）。/ Node soft lock (see GraphPresenceTracker). */
    public boolean isNodeLocked(int nodeId, int owner) { return presence.isNodeLocked(nodeId, owner); }

    /** 节点被他人选中或编辑中（同作用域软锁）——子编辑器入口检查用（openNbsEditor /
     *  openPixelEditorImplBody：双击检测不经本类的命中拒绝路径，必须入口自拦）。
     *  The node is selected or being edited by someone else (same-scope soft lock) — for the
     *  sub-editor entry checks (openNbsEditor / openPixelEditorImplBody: the double-click
     *  detection bypasses this class's hit-rejection path, so the entries must gate themselves). */
    public boolean isNodeLockedByOther(int nodeId, int owner) { return presence.isNodeLockedByOther(nodeId, owner); }

    /** 删除守卫：封装节点内有其他玩家正在编辑（presence 建议性软锁，与 isNodeLocked 同层
     *  —— 服务端对 presence 是纯中继，权威守卫须待服务端存储落地）。
     *  Delete guard: the encapsulation has players editing inside (advisory presence soft
     *  lock, same tier as isNodeLocked — the server merely relays presence, so an
     *  authoritative guard would need a server-side store first). */
    boolean encapOccupiedByOthers(GraphNode n) {
        return n.type == NodeType.ENCAPSULATION && presence.encapOccupied(n.id);
    }

    /** 占用删除提示（动作栏）。 / Occupied-deletion hint (action bar). */
    void hintEncapOccupied() {
        showActionBarError("gui.create_schematic_compute.encap_occupied");
    }

    void showActionBarError(String key) {
        var mc = Minecraft.getInstance();
        var p = mc == null ? null : mc.player;
        if (p != null) p.displayClientMessage(net.minecraft.network.chat.Component.literal(
            "§c⚠ " + net.minecraft.client.resources.language.I18n.get(key)), true);
    }

    /** Store a remote player's presence. Called from packet handler.
     *  包处理器入口（实现见 GraphPresenceTracker）。 */
    public void storeRemotePresence(io.github.y15173334444.create_schematic_compute.network.GraphPresencePacket pkt) { presence.storeRemotePresence(pkt); }

    /** 存一包远端拖动临场条目。包处理器入口（实现见 GraphDragStreamTracker）。
     *  Store one relayed drag-stream packet. Packet-handler entry (see GraphDragStreamTracker). */
    public void storeRemoteDragOverlay(GraphDragStreamPacket pkt) { dragStream.storeRemoteDrag(pkt); }

    /** Clear all remote presences (called when editor closes). 编辑器关闭时清空。 */
    public void clearRemotePresences() { presence.clearRemotePresences(); dragStream.clear(); }

    /** 远端临场数据访问器（显示器布局界面的协作叠加层用）。
     *  Accessor for remote presences (used by the monitor screen's display-mode overlay). */
    public java.util.Map<java.util.UUID, io.github.y15173334444.create_schematic_compute.network.GraphPresencePacket> getRemotePresences() {
        return presence.getRemotePresences();
    }

    /** 显示布局组件的软锁：是否有其他玩家正在显示布局模式拖拽该组件。
     *  Display-layout component soft lock (see GraphPresenceTracker). */
    public boolean isDisplayNodeLocked(int nodeId) { return presence.isDisplayNodeLocked(nodeId); }

    /** Remove stale remote presences (>30s). 过期清理（显示器显示模式叠加层也调用）。 */
    public void cleanupStalePresences() { presence.cleanupStalePresences(); }

    /** 每帧采样，待机保活，焦点变化时立即上报。
     *  Sample per frame, maintain idle heartbeats and report focus changes immediately. */
    public void sendPresenceIfNeeded() { if (!spectatorView) presence.sendPresenceIfNeeded(); }

    /** Render remote cursors and online player list (graph-mode overlay; see GraphPresenceTracker).
     *  渲染远程光标与在线玩家列表（图模式协作叠加层），由 renderBg 调用。 */
    public void renderPresenceOverlay(GuiGraphics g) { presence.renderPresenceOverlay(g); }

    // ── Comment node interaction state ──
    /** 正在调整大小的注释节点（包级：GraphOpHistory / GraphRemoteApplier 的 ID 重映射触达 /
     * package level: reached by GraphOpHistory / GraphRemoteApplier ID remapping) */
    GraphNode resizingComment = null;

    // Scrollbar drag state（注释/导入/书签滚动条共享；包级：GraphViewBookmarks 书签滚动条写入 /
    // shared by the comment/import/bookmark scrollbars; package level: written by GraphViewBookmarks' bookmark scrollbar）
    float scrollDragStartY = 0;
    int scrollDragStartOff = 0;
    private boolean scrollingMenu = false;        // 菜单滚动条拖拽 / menu scrollbar drag
    private float menuScrollDragStartY = 0;
    private int menuScrollDragStartOff = 0;

    // ── Ctrl+D 复制待发送数据（等待服务端 ACK 分配真实 ID 后批量发送）
    // Pending copy data (deferred until server ACK assigns real IDs for all nodes in the batch)

    // ── 子图编辑栈（封装节点） (Sub-graph edit stack for encapsulation nodes) ──
    /** 快照视图状态（相机位置 + 缩放 + 过滤器），用于进入/退出子图时恢复。
     *  Snapshot of view state (camera position + zoom + filter) for enter/exit sub-graph restore. */
    private record GraphEditState(GraphNode parentNode,
                                   float camX, float camY, float zoom) {}
    /** 子图编辑栈，支持嵌套封装节点 / sub-graph edit stack, supports nested encapsulation nodes */
    private final java.util.List<GraphEditState> graphStack = new java.util.ArrayList<>();
    /** 仅由编辑栈维护当前封装节点，主图为 null。
     *  Only the edit stack updates the active encapsulation node. Null means the main graph. */
    private GraphNode encapsulationParent;
    private Predicate<NodeType> mainNodeFilter; // 进入子图前保存的主图过滤器 (Main graph filter saved before entering sub-graph)

    /** 是否正在编辑封装节点的子图（而非主图）。
     *  Whether currently editing an encapsulation node's sub-graph (rather than the main graph). */
    public boolean isInSubGraph() { return encapsulationParent != null; }
    /** -1 for main graph, otherwise the ENCAPSULATION node ID (sub-graph routing).
     *  -1 表示主图，否则为封装节点 ID（子图路由）。 */
    public int ownerNodeId() { return isInSubGraph() ? encapsulationParent.id : -1; }   // 包归位放宽：宿主屏跨包用 / widened for host screens after package re-homing
    /** 获取当前正在编辑的封装父节点（null = 编辑主图）。
     *  Get the encapsulation parent node currently being edited (null = editing main graph). */
    public GraphNode getEncapsulationParent() { return encapsulationParent; }

    // 仅保留各层相机与进入下一层的节点编号，不能跨连接持有原图或过滤器。
    // Keep only cameras and the child IDs along the path, never graph references or filters.
    record CameraStep(float x, float y, float zoom, int childId) {}

    List<CameraStep> cameraPath() {
        var path = new ArrayList<CameraStep>();
        int scope = -1;
        for (var frame : graphStack) {
            int id = frame.parentNode().id;
            if (awaitingNodeId(scope, id)) {
                path.add(new CameraStep(frame.camX(), frame.camY(), frame.zoom(), -1));
                return List.copyOf(path);
            }
            path.add(new CameraStep(frame.camX(), frame.camY(), frame.zoom(), id));
            scope = id;
        }
        path.add(new CameraStep(camX, camY, zoom, -1));
        return List.copyOf(path);
    }

    /** 恢复面板视角。按当前图查找封装节点，同 id 的新对象也要重新进入。
     *  Restore the panel camera against the live graph, even when a replacement reused the owner id. */
    public void restorePanelCamera(ArPanelCamera camera) {
        if (!camera.valid()) camera = ArPanelCamera.DEFAULT;
        GraphNode owner = null;
        if (camera.ownerNodeId() >= 0) {
            owner = host.getGraph().findNode(camera.ownerNodeId());
            if (owner == null || owner.type != NodeType.ENCAPSULATION) {
                // 旧子图的偏移不适用于主图。 / A stale child offset makes no sense in the root.
                camera = ArPanelCamera.DEFAULT;
                owner = null;
            }
        }
        if (owner != encapsulationParent) {
            while (!graphStack.isEmpty()) exitSubGraph();
            if (owner != null) enterSubGraph(owner);
        }
        viewBookmarks.restoreCamera(camera.camX(), camera.camY(), camera.zoom());
    }

    /** Get sub-graph flipflop states for the current encapsulation (synced from server). */
    Map<Integer, Boolean> getSubFlipflopStates() {
        if (!isInSubGraph()) return null;
        // 经 Host 能力查询读取（反向包边解环 2026-10-31）：宿主屏答自其 BE
        // （GraphBlockEntity 接口，继承线与组合线两类宿主同款）。
        // Read through the Host capability query (reverse package-edge cycle break,
        // 2026-10-31): the host screen answers from its BE (the GraphBlockEntity
        // interface — both inheritance-line and composition-line hosts).
        var ff = host.peekSubStateFlipflops(encapsulationParent.id);
        if (ff != null && !ff.isEmpty()) return ff;
        return java.util.Collections.emptyMap();
    }

    /** 进入封装节点的子图编辑 (Enter sub-graph editing for an encapsulation node) */
    public void enterSubGraph(GraphNode encapNode) {
        if (isInSubGraph() || encapNode.type != NodeType.ENCAPSULATION) return;
        var parentFilter = mainNodeFilter != null ? mainNodeFilter : nodeFilter;
        graphStack.add(new GraphEditState(encapNode, camX, camY, zoom));
        bindEncapsulation(encapNode);
        // 子图顶栏没有名称框：进入时交出焦点，避免隐藏的输入框继续吃键盘。
        // The sub-graph top bar has no name box: release focus on entry so the hidden
        // EditBox cannot keep eating keystrokes.
        if (topBarNameEdit != null) topBarNameEdit.setFocused(false);
        viewBookmarks.restoreCamera(0, 0, 1f);
        clearScopeUi();
        // 菜单和服务端建点共用子图准入。 / Same subgraph gate as server admission.
        setNodeFilter(parentFilter);
    }

    /** 用户主动返回时在原图提交草稿。远端删除、旁观和重绑只切换视图。
     *  Flush local edits under the old owner only on user navigation. Rebinds and spectator changes stay passive. */
    void returnToMainGraph() {
        if (!isInSubGraph() || spectatorView || perfBench.isRunning()) return;
        commitPendingDragsForClose();
        commitPendingEditsForClose();
        exitSubGraph();
    }

    /** 退出子图，返回父图 (Exit sub-graph, return to parent graph) */
    public void exitSubGraph() {
        if (graphStack.isEmpty()) return;
        var state = graphStack.removeLast();
        encapsulationParent = graphStack.isEmpty() ? null : graphStack.getLast().parentNode();
        viewBookmarks.restoreCamera(state.camX(), state.camY(), state.zoom());
        clearScopeUi();
        nodeFilter = mainNodeFilter;
    }

    /** 仅编辑者在进入或重绑时补建空子图。旁观者通过 userGraph() 读取私有空图。
     *  Only editors create a missing subgraph on entry or rebind. Spectators use a private empty graph via userGraph(). */
    private void bindEncapsulation(GraphNode parent) {
        if (parent.subGraph == null && !spectatorView) parent.subGraph = new NodeGraph();
        encapsulationParent = parent;
    }

    /** 整图替换或远端删除后，从主图逐层查找封装。ID 只在所属图内有效。
     *  After a full sync or remote removal, resolve the path from the root. IDs are local to each graph. */
    void rebindSubGraphPath() {
        if (graphStack.isEmpty()) return;
        var graph = host.getGraph();
        for (int i = 0; i < graphStack.size(); i++) {
            var state = graphStack.get(i);
            var live = graph.findNode(state.parentNode().id);
            if (live == null || live.type != NodeType.ENCAPSULATION) {
                while (graphStack.size() > i) exitSubGraph();
                return;
            }
            if (live != state.parentNode()) {
                graphStack.set(i, new GraphEditState(live, state.camX(), state.camY(), state.zoom()));
            }
            bindEncapsulation(live);
            graph = userGraph();
        }
    }

    /** 切图时丢弃未完成的交互，防止松手时改到另一张图的同号节点。
     *  Discard gestures on scope changes so releasing cannot edit a namesake in another graph. */
    private void clearScopeUi() {
        if (!spectatorView) EditorKeys.clearGraphSequences();
        showMenu = scrollingMenu = panning = panByKey = tabHeld = false;
        commentOps.scrollingComment = null;
        popups.hotbarNode = null;
        if (popups.editingCommentColorNode != null || colorPicker.isVisible()) popups.closeCommentColorPopup();
        viewBookmarks.cancelScopeInteraction();
        expandedNodeIds.clear(); nodeEditStatesById.clear(); enterActions.clear();
        editStateSignatures.clear();
        lastInitGeneration = -1;
        selectedNode = null; selectedNodes.clear();
        nodeLibDrag.clear();
        draggingNode = multiClickedNode = resizingComment = null;
        multiDragging = boxSelecting = draggingWire = false;
        wireFromNode = wireFromPin = editBoxDragNodeId = customScrollDragNodeId = -1;
        customWidgetDragNodeId = customWidgetDragIndex = -1;
        chart.draggingCtrlNode = chart.draggingCtrlIdx = chart.draggingXMarkerNode = -1;
        chart.ctrlPointsChanged = false;
        multiDragOrigins.clear(); preDragPositions.clear(); preDragSortBs.clear();
        containedDragNodes.clear(); containedOrigins.clear();
        pushedDragNodes.clear(); pushOrigins.clear();
    }

    /** 获取当前活动的图（在子图模式下返回子图，否则返回主图）。性能测试临时图非 null 时
     *  优先返回它——渲染 / 编辑路径共用本入口，所以测试期间看不到用户图。
     *  Get the currently active graph (returns sub-graph in sub-graph mode, otherwise main
     *  graph). A non-null perf-test temporary graph wins — render / edit paths share this
     *  entry, so the user graph is invisible while a test runs. */
    public NodeGraph getGraph() {
        if (perfTestGraph != null) return perfTestGraph;
        return userGraph();
    }

    /** **用户图**（无视性能测试临时图）：子图模式返回子图，否则返回宿主主图。异步路径
     *  （如 ADD_NODE_REQUEST 的 ACK 重映射）必须用它——测试期间 {@link #getGraph()} 是临时图，
     *  拿临时图做 tempId 重映射会改错图（用户图那一步被吞、临时图节点被改号）。
     *  The <b>user graph</b> (ignoring the perf-test temporary graph): the sub-graph in
     *  sub-graph mode, otherwise the host's main graph. Asynchronous paths (e.g. the
     *  ADD_NODE_REQUEST ACK remap) must use it — {@link #getGraph()} is the temporary graph
     *  during a test, and remapping a tempId on it would corrupt the wrong graph (the user
     *  graph's remap is skipped, scratch nodes get renumbered). */
    NodeGraph userGraph() {
        // 首个子图操作到达前，旁观者不能在共享图里创建子图。
        // Preview an empty child privately until the first subgraph op creates the real one.
        if (spectatorView && isInSubGraph() && encapsulationParent.subGraph == null) {
            if (emptySpectatorSubGraph == null) emptySpectatorSubGraph = new NodeGraph();
            return emptySpectatorSubGraph;
        }
        return isInSubGraph() ? encapsulationParent.subGraph : host.getGraph();
    }

    /** 设置性能测试临时图（null = 恢复用户图）。**只由 PerfBenchDriver 调用**：测试
     *  期间所有渲染 / 编辑路径经 {@link #getGraph()} 看到它，用户图与服务端权威图零改动。
     *  Set the perf-test temporary graph (null = restore the user graph). <b>Called only by
     *  PerfBenchDriver</b>: during a test every render / edit path sees it through
     *  {@link #getGraph()}; the user graph and the server-authoritative graph stay untouched. */
    void setPerfTestGraph(NodeGraph g) { this.perfTestGraph = g; }

    /** 节点拖拽是否进行中（整图同步守卫用）。 / Whether a node drag is in progress (for the
     *  full-sync guard). */
    boolean isNodeDragInProgress() { return draggingNode != null || multiDragging; }

    /** 定义事件落地（私有类型包）：当前图的读方槽随定义镜像（跨图读方的连续入口）。
     *  Definition events landing (the private-type packet): the current graph's reader
     *  slots mirror the definition (the continuous entry for cross-graph readers). */
    public void lightReadersOfChannel(String channel, PinType t) {
        NodeGraph g = userGraph();
        if (g != null) g.lightReadersOfChannel(channel, t);
    }

    /** 整图替换后的 UI 对象态续命（条目 41「按 id 重取活节点」的选中/拖动面）：选中表 /
     *  拖动起点表 / 拖拽中的节点全部按 id 重取活对象——替换会把它们孤儿化成「不在图里
     *  的旧对象」，{@code selectedNodes.contains(hit)} 失配即拖不动、点选即丢（实机：
     *  含 BUS_IN 的多选复制后副本拖不动）。消失的 id 从选中中剔除、其拖拽随之结束。
     *  Rebind the object-held UI state after a whole-graph replacement (entry 41's
     *  "re-fetch the live node by id" discipline on the selection/drag face): the selection,
     *  the drag-origin map and the dragged node all re-fetch live objects by id — a
     *  replacement orphans them ("objects no longer in the graph"), so
     *  {@code selectedNodes.contains(hit)} misses and dragging dies (in-game: copies of a
     *  BUS_IN-containing selection could not be dragged). Vanished ids drop out of the
     *  selection and their drag ends. */
    void rebindUiAfterGraphReplace() {
        rebindSubGraphPath();
        var g = userGraph();
        var fresh = new java.util.LinkedHashSet<GraphNode>();
        for (var n : selectedNodes) {
            var f = g.findNode(n.id);
            if (f != null) fresh.add(f);
        }
        selectedNodes.clear();
        selectedNodes.addAll(fresh);
        selectedNode = selectedNode != null ? g.findNode(selectedNode.id) : null;
        if (multiClickedNode != null) multiClickedNode = g.findNode(multiClickedNode.id);
        if (draggingNode != null) {
            draggingNode = g.findNode(draggingNode.id);
            if (draggingNode == null) preDragPositions.clear();
        }
        if (resizingComment != null) resizingComment = g.findNode(resizingComment.id);
        // 对象键表按 id 重挂（身份键不变量：键必须是图里的活对象）。
        // Rekey the object-keyed maps by id (identity-key invariant: keys must be live
        // graph objects).
        var origins = new java.util.HashMap<GraphNode, float[]>();
        for (var e : multiDragOrigins.entrySet()) {
            var f = g.findNode(e.getKey().id);
            if (f != null) origins.put(f, e.getValue());
        }
        multiDragOrigins.clear();
        multiDragOrigins.putAll(origins);
        var pushed = new java.util.HashSet<GraphNode>();
        for (var n : pushedDragNodes) {
            var f = g.findNode(n.id);
            if (f != null) pushed.add(f);
        }
        pushedDragNodes.clear();
        pushedDragNodes.addAll(pushed);
    }

    /** 委托到宿主屏保存当前图。 / Delegate to host screen to save the current graph. */
    public void saveGraph() {
        host.saveGraph();
    }

    /** Apply a remote edit op received from the server (multiplayer collaboration).
     *  （已拆至 GraphRemoteApplier，步骤 6c；此处保留公共委托 / split into GraphRemoteApplier in
     *  step 6c; kept as the public delegate for GraphEditOpSyncPacket.） */
    public void onRemoteOp(io.github.y15173334444.create_schematic_compute.graph.GraphOp op) {
        remoteApplier.applyRemote(op);
    }

    /** 注册 Enter/失焦提交动作 (Register Enter/focus-lost commit action) */
    void registerEnter(net.minecraft.client.gui.components.EditBox eb, Runnable action) {
        enterActions.put(eb, action);
    }

    /** 展开节点的**结构指纹**：任何会改变输入框集合或含义的东西都要进指纹；
     *  漏掉一项，那种变化就再也不会触发重建（反过来，无关变化不该进指纹，否则又会误重建）。
     *  <p><b>契约例外</b>：参数<b>数值</b>不进指纹——值一变就重建会把草稿刷成 {@code ff3}
     *  （{@code "000"}→{@code "0.0"}）。数值同步走 SET_PARAM 草稿 + 失焦归位。</p>
     *  Structural fingerprint of an expanded node: everything that changes the set or the
     *  meaning of its edit boxes. Omit a field here and that change stops rebuilding.
     *  <p><b>Contract exception</b>: param <i>values</i> are excluded — a value change
     *  rebuilds the panel and {@code ff3} wipes drafts ({@code "000"}→{@code "0.0"}).
     *  Value sync rides SET_PARAM drafts + blur normalization instead.</p>
     *  <p><b>Contract exception (formula text)</b>: the formula text is the script box's
     *  「值」 — folding its hash into the fingerprint rebuilt the whole EditState per
     *  keystroke (fresh instance each key, the completion popup swallowed). Its structural
     *  effect already rides {@code inputs()}/{@code outputs()}/{@code bandCount()} here;
     *  text sync rides the SET_FORMULA targeted refresh + the responder's live validation
     *  (known-open-issues 条目『打字途中面板重建』三处一批之一).</p> */
    private int editStateSignature(GraphNode n) {
        int h = 1;
        h = 31 * h + n.id;
        h = 31 * h + n.type.ordinal();
        h = 31 * h + (n.expanded ? 1 : 0);
        h = 31 * h + n.type.inputs;
        h = 31 * h + n.outputs();
        h = 31 * h + n.inputs();
        h = 31 * h + n.params.length;
        // **不要**把参数数值编进指纹：值一变就 createEditState → setValue(ff3)，
        // 会把正在输入/对端草稿（"000"→"0.0"、"999999999"→"1.0E9"）刷成规范格式。
        // 数值同步走 SET_PARAM 的 stringValue 草稿 + 失焦归位，不经结构重建。
        // Do NOT fold param *values* into the fingerprint: a value change rebuilds
        // the EditState and setValue(ff3) wipes in-progress / peer drafts ("000"→"0.0").
        // Value sync rides SET_PARAM's draft string + blur normalization instead.
        h = 31 * h + (n.signalName == null ? 0 : n.signalName.hashCode());
        h = 31 * h + (n.signalBands == null ? 0 : n.signalBands.size());
        // **不要**把公式文本编进指纹：文本是脚本框的「值」，每键变化都换血输入框（补全弹窗
        // 随实例被吞）。结构效应已由 inputs()/outputs()/bandCount 覆盖；文本同步走
        // SET_FORMULA 定点刷新 + 响应器实时校验（条目『打字途中面板重建』三处一批之一）。
        // Do NOT fold the formula text into the fingerprint: the text is the script box's
        // "value", and every keystroke swapped the box instance (the completion popup went
        // with it). The structural effect rides inputs()/outputs()/bandCount; text sync rides
        // the SET_FORMULA targeted refresh + the responder's live validation (register entry
        // "mid-typing panel rebuild", part 1 of the three-part batch).
        h = 31 * h + n.bandCount();
        if (n.subGraph != null) h = 31 * h + n.subGraph.nodes.size();
        // 参数引脚连线会隐藏对应输入框（连线按稳定 pinId 绑定）
        // A connection on a param pin hides that edit box (bound by stable pinId).
        var g = getGraph();
        if (g != null && g.connections != null) {
            for (var c : g.connections) {
                if (c.toId != n.id) continue;
                int pi = (c.toPinId != null) ? n.inputPinIndex(c.toPinId) : c.toPin;
                if (pi >= n.inputs()) h = 31 * h + pi + 101;
            }
        }
        return h;
    }

    /** 清掉已离开图的节点残留的编辑状态与指纹；折叠但仍在图中的节点保留状态与指纹
     *  （再展开时按指纹复用，或经 createEditState 的旧状态引用保住 busBox 未提交文本），
     *  只把它移出展开集合。返回是否发生了真正移除（需要下一帧再跑一次恢复块）。
     *  Drop edit states and signatures for nodes that LEFT the graph; a collapsed-but-present
     *  node keeps its state and fingerprint (re-expanding then reuses the state via the
     *  fingerprint fast path, or preserves uncommitted busBox text through createEditState's
     *  old-state reference) and only leaves the expanded set. Returns whether anything was
     *  truly removed (another restore pass is needed next frame). */
    private boolean cullStaleEditStates(NodeGraph graph, java.util.Set<Integer> liveExpanded) {
        boolean culled = false;
        var it = nodeEditStatesById.entrySet().iterator();
        while (it.hasNext()) {
            var e = it.next();
            if (graph.findNode(e.getKey()) == null) {
                for (var f : e.getValue().fields) f.setFocused(false);
                it.remove();
                editStateSignatures.remove(e.getKey());
                expandedNodeIds.remove(e.getKey());
                culled = true;
            } else if (!liveExpanded.contains(e.getKey())) {
                // 折叠但仍在图里：状态不删（删了会让再展开丢 busBox 未提交文本），
                // 只退出展开集合；这是幂等操作，不需要触发下一帧恢复。
                // Collapsed but still in the graph: keep the state (dropping it would lose
                // uncommitted busBox text on re-expand), just leave the expanded set;
                // idempotent, so no extra restore pass is triggered.
                expandedNodeIds.remove(e.getKey());
            }
        }
        // 指纹按「仍在图中」保留而不是按展开集合——折叠节点再展开时才能命中指纹复用。
        // Keep fingerprints for nodes still in the graph (not just the expanded ones) so a
        // re-expanded node can hit the fingerprint fast path.
        var liveIds = new java.util.HashSet<Integer>();
        for (var n : graph.nodes) liveIds.add(n.id);
        editStateSignatures.keySet().retainAll(liveIds);
        return culled;
    }

    /** 按 id 从**当前图**重取 bus 节点：整图替换（全量同步）后 {@code st.busNode} 挂在旧图
     *  的死对象上，提交判定（signalName 比较）必须读活节点——与图节点响应器的 id 重取纪律
     *  同款。null = 节点已离开当前图。
     *  <p>Re-fetch the bus node by id from the **current** graph: after a wholesale replacement
     *  (full sync) {@code st.busNode} hangs off the old graph's dead object, and commit
     *  decisions (signalName compares) must read the live node — the same id-refetch
     *  discipline as the node-body responders. null = the node left the current graph.</p> */
    private GraphNode liveBusNode(EditState st) {
        if (st == null || st.busNode == null) return null;
        var g = getGraph();
        return g == null ? null : g.findNode(st.busNode.id);
    }

    /** 创建节点的编辑状态（实现拆至 NodeEditStateFactory，docs/gui-decomposition-plan.md 步骤 6a）。
     *  Create a node's edit state (implementation extracted to NodeEditStateFactory). */
    EditState createEditState(GraphNode node) {
        return NodeEditStateFactory.create(this, node);
    }

    /** 封装的展开按钮进入子图，其他节点原地展开。 / Expand opens the child graph for a box, other nodes expand inline. */
    void toggleExpand(GraphNode node) {
        if (presence.isNodeLockedByOther(node.id, ownerNodeId())) return; // soft lock (same scope only)
        if (node.type == NodeType.ENCAPSULATION) {
            enterSubGraph(node);
            return;
        }
        if (!shouldOpenPanel(node)) return;
        if (expandedNodeIds.contains(node.id)) {
            var st = nodeEditStatesById.get(node.id);
            if (st != null && st.blockCollapse) return;
            expandedNodeIds.remove(node.id); nodeEditStatesById.remove(node.id);
            node.expanded = false;
            sendOp(new io.github.y15173334444.create_schematic_compute.graph.GraphOp(
                io.github.y15173334444.create_schematic_compute.graph.OpType.COLLAPSE_NODE,
                host.getBlockPos(), ownerNodeId(), node.id, host.getPlayerUUID()));
        } else {
            expandedNodeIds.add(node.id); nodeEditStatesById.put(node.id, createEditState(node));
            node.expanded = true;
            sendOp(new io.github.y15173334444.create_schematic_compute.graph.GraphOp(
                io.github.y15173334444.create_schematic_compute.graph.OpType.EXPAND_NODE,
                host.getBlockPos(), ownerNodeId(), node.id, host.getPlayerUUID()));
        }
        markDirty();
    }

    /** 构造编辑器实例，绑定到宿主屏幕，初始化节点渲染器和临时视角。
     *  Construct an editor instance bound to a host screen; initialize node renderer and temp view.
     *  @param host 实现 Host 接口的宿主屏幕 / the host screen implementing the Host interface
     *  @param screen 当前 Minecraft Screen 实例 / the current Minecraft Screen instance */
    public GraphEditor(Host host, Screen screen) { this(host, screen, false); }

    /** 旁观面板使用自己的视图选项，不读写本机的编辑器设置。
     *  Spectators use panel-local options without loading or saving local editor settings. */
    public GraphEditor(Host host, Screen screen, boolean spectator) {
        this.host = host;
        this.gridSnapEnabled = spectator || NodeRenderer.loadGridSnap();
        this.renderer = new NodeRenderer(this::c2sX, this::c2sY, screen);
        setSpectatorView(spectator);
        // 控制台两根编辑器侧接线：聚焦清焦（防双焦点）/ 查询发送（原始字符串，文法在服务端
        // ——规格 §4.4）。第十二轮起控制台住在侧栏「终端」面板，`/` 开台键已退役。
        // The console's two editor-side wires: focus clear (no double focus) / the query
        // sender (raw string — grammar lives server-side, spec §4.4). Since round 12 the
        // console lives in the sidebar terminal panel; the "/" opener is retired.
        this.console = new io.github.y15173334444.create_schematic_compute.client.GraphConsole(
            new io.github.y15173334444.create_schematic_compute.client.GraphConsole.Wiring(
                keys::clearCanvasFieldFocus,
                line -> io.github.y15173334444.create_schematic_compute.network.ConsoleQueryPacket.send(
                    host.getBlockPos(), line)));
        // 临时视角恢复（按方块位置，session 内同方块跨编辑器实例恢复）
        // temporary view restore (keyed by block position, cross-instance within session)
        if (!spectator) viewBookmarks.restoreTempView();
        // 侧栏性能测试运行器：构造只存引用（不读图、不建控件），真正状态在 PerfBenchmark。
        // The sidebar perf-test runner: construction only stores the reference (no graph read,
        // no widgets); the actual state lives in PerfBenchmark.
        this.perfBench = new PerfBenchDriver(this);
    }

    /** 设置添加节点菜单的节点类型过滤器，同时更新主图过滤器缓存。
     *  Set the node type filter for the add-node menu, also updates the main filter cache.
     *  @param filter 过滤谓词 / filter predicate */
    public void setNodeFilter(Predicate<NodeType> filter) {
        // 屏幕缩放也会重设宿主名单，保持当前画布的准入范围。
        // A resize can reset the host roster while a child canvas is open.
        mainNodeFilter = filter;
        nodeFilter = !isInSubGraph() ? filter : nt -> NodeAdmission.isEncapsulationPort(nt)
            || (NodeAdmission.allowedInSubGraph(nt) && filter != null && filter.test(nt));
    }

    /** D5 名单制宿主键（批 D 客户端面）：添加菜单 CUSTOM 段按宿主名单过滤——与服务端
     *  准入门读同一 roster（单一来源 = 宿主 allowance.hostKey()）。null = 空名单
     *  （默认拒绝：菜单不展开、服务端照拒——两 face 同口径）。
     *  The D5 roster host key (batch D client face): the add menu's CUSTOM section
     *  filters by the host roster — the same roster the server gate reads (single source
     *  = the host allowance's hostKey()). null = an empty roster (default-deny: nothing
     *  in the menu and the server refuses alike — both faces agree). */
    public void setCustomRosterHost(String hostKey) {
        this.customRosterHost = hostKey;
        renderer.setRosterHost(hostKey);
    }

    /** @see #setCustomRosterHost / 见 {@link #setCustomRosterHost}（包级放宽：文件系统动作面
     *  由此派生导出文件的方块类型戳）。
     *  (Widened to package level: the file-system action face derives the export file's
     *  block-type stamp from it.) */
    String customRosterHost = null;

    // ── 坐标转换 (Coordinate transforms) ──
    // 图空间 → 屏幕空间 / graph-space → screen-space
    /** 屏幕平移项（整像素量化，抖动治理批 1，见 docs/blender-shimmer-free-drawing-brief.md
     *  启示 1）：全场景共享同一取整相位——平移时各元素整体以整像素锁步移动，不再各跳各的
     *  （相机保持连续、量化只做在翻译项上；渲染与命中共用本组换算，量化两侧天然一致）。
     *  Quantized screen translation (jitter batch 1, brief implication 1): the whole scene
     *  shares one rounding phase, so pans move every element in whole-pixel lockstep instead
     *  of hopping independently (the camera stays continuous; only the translation term
     *  quantizes; render and hit share these transforms, consistent by construction). */
    private float transX() { Screen s = host.asScreen(); return Math.round(s.width/2f + camX*zoom); }
    private float transY() { Screen s = host.asScreen(); return Math.round(s.height/2f + camY*zoom); }
    /** 图空间 X → 屏幕 X / graph-space X → screen-space X */
    public float c2sX(float cx) { return cx*zoom + transX(); }
    /** 图空间 Y → 屏幕 Y / graph-space Y → screen-space Y */
    public float c2sY(float cy) { return cy*zoom + transY(); }
    /** 屏幕 X → 图空间 X / screen-space X → graph-space X */
    public float s2cX(double sx) { return (float)((sx - transX())/zoom); }
    /** 屏幕 Y → 图空间 Y / screen-space Y → graph-space Y */
    public float s2cY(double sy) { return (float)((sy - transY())/zoom); }

    /** 增加图代数以作废渲染缓存（Phase 2 脏标记框架）。
     *  Bump graph generation to invalidate render caches (Phase 2 dirty flag framework).
     *  Any change that should trigger a re-render calls this. / 任何应触发重渲染的变更都调用此方法。 */
    void markDirty() { getGraph().bumpGeneration(); }

    /** 子图结构变更后，补父图的拓扑半边（内含输入缓存重建），使封装节点的外部连线引脚
     *  位置跟随子节点变化。 / Refresh the parent graph's topology half (input cache included)
     *  after sub-graph structural changes, so that external connection pin positions on
     *  ENCAPSULATION follow sub-node changes. */
    void rebuildParentCacheIfInSubGraph() {
        if (isInSubGraph() && host.getGraph() != null) {
            host.getGraph().invalidateTopo();
        }
    }

    /** Sort nodes by B-layer ascending (lower B = rendered first = behind, higher B = on top).
     *  按 B 层升序排列节点（B 值越小越先渲染/越靠后，B 值越大越靠前）。
     *  @param nodes 待排序节点列表 / list of nodes to sort
     *  @return 按 sortB 升序排列的新列表 / new list sorted by sortB ascending */
    private List<GraphNode> sortNodesByB(List<GraphNode> nodes) {
        return nodes.stream()
            .sorted((a, b) -> Integer.compare(a.sortB, b.sortB))
            .collect(java.util.stream.Collectors.toList());
    }

    /** Find the overlapping node with the largest sortB. The dragged node will be
     *  inserted above it (sortB = max + 1). Returns null if no node overlaps.
     *  查找重叠节点中 sortB 最大的那个。拖拽的节点将插入到它上方（sortB = max + 1）。
     *  无重叠节点时返回 null。
     *  @param dragged 被拖拽的节点 / the node being dragged
     *  @return 下方重叠节点中 sortB 最大的，或 null / the overlapped node with highest sortB, or null */
    private GraphNode findNodeBelow(GraphNode dragged) {
        float w = NodeRenderer.nw(dragged);
        float h = fullNodeHeight(dragged);
        var candidates = spatialIndex.queryRect(dragged.x, dragged.y, w, h);
        GraphNode best = null;
        int bestB = Integer.MIN_VALUE;
        for (var n : candidates) {
            if (n == dragged) continue;
            if (n.sortB <= bestB) continue;
            if (rectsOverlap(dragged, n)) {
                best = n;
                bestB = n.sortB;
            }
        }
        return best;
    }

    /** Full node height including expanded edit panel (for occlusion/AABB calculations).
     *  完整节点高度（含展开编辑面板），用于遮挡/AABB 计算。
     *  @param n 目标节点 / the target node
     *  @return 包含展开区域的完整节点高度 / total height including expanded edit area */
    float fullNodeHeight(GraphNode n) { // 包级：GraphHitTester 命中盒 / package-level: GraphHitTester hit boxes
        float h = NodeRenderer.nh(n);
        if (expandedNodeIds.contains(n.id)) {
            h += EditPanel.expandedEditHeight(n, nodeEditStatesById.get(n.id));
        }
        return h;
    }

    /** AABB overlap test between two nodes (graph-space).
     *  两节点 AABB 重叠检测（图空间）。
     *  @param a 节点 A / node A
     *  @param b 节点 B / node B
     *  @return true 如果两个节点的包围盒重叠 / true if the two nodes' bounding boxes overlap */
    private boolean rectsOverlap(GraphNode a, GraphNode b) {
        float aw = NodeRenderer.nw(a), ah = fullNodeHeight(a);
        float bw = NodeRenderer.nw(b), bh = fullNodeHeight(b);
        return rectsOverlap(a.x, a.y, aw, ah, b.x, b.y, bw, bh);
    }
    /** AABB overlap test with raw coordinates (graph-space).
     *  使用原始坐标的 AABB 重叠检测（图空间）。
     *  @return true 如果两个矩形重叠 / true if the two rectangles overlap */
    private static boolean rectsOverlap(float ax, float ay, float aw, float ah,
                                         float bx, float by, float bw, float bh) {
        return ax < bx + bw && ax + aw > bx
            && ay < by + bh && ay + ah > by;
    }

    /** Renormalize all sortB values to [0, N-1] preserving relative order.
     *  将所有 sortB 值重新规范化为 [0, N-1]，保持相对顺序。
     *  Called when sortB values approach Integer.MAX_VALUE to prevent overflow.
     *  当 sortB 值接近 Integer.MAX_VALUE 时调用，防止溢出。
     *  @param graph 目标图 / the target graph */
    void renormalizeSortB(NodeGraph graph) {
        var sorted = graph.nodes.stream()
            .sorted((a, b) -> Integer.compare(a.sortB, b.sortB))
            .toList();
        for (int i = 0; i < sorted.size(); i++) {
            sorted.get(i).sortB = i;
        }
    }

    // A.B.C occlusion system render layers (higher A = later = on top):
    //  A=0: Grid
    //  A=1: Comment backgrounds (behind connections)
    //  A=2: Connections (bezier curves)
    //  A=3: Node bodies + expanded edit areas (within poses)
    //       Edit controls only when no overlay is on top (avoid bleed-through)
    //  A=4: Overlays (toolbar, hotbar popup, color config, nodes menu, box-select)
    //  A=5: Tooltips / right-click menu
    private boolean expandedInitDone = false;
    private int lastInitGeneration = -1;
    /** 上次恢复展开状态时所用的**图实例**：代际计数是 per-instance 的，跨实例比较必然误判
     *  （实测出现 1 -&gt; 2 -&gt; 3 -&gt; 4 -&gt; 1 循环），会退化成「每次都有变化」→ 输入框被反复整批重建。
     *  The graph instance the expanded-state restore last ran against. Generations are
     *  per-instance, so comparing a single int across instances always looks "changed" — the
     *  runtime trace showed 1-2-3-4-1 cycling, which rebuilt every edit box over and over. */
    private NodeGraph lastInitGraph = null;
    /** 图代际变化时置位：下一帧做一次「按节点结构指纹」的增量重建，而不是整批重建。
     *  Set when the current graph generation moved: the next frame performs an incremental,
     *  per-node rebuild instead of recreating every expanded node edit state. */
    private boolean editStatesNeedRebuild = false;
    /** 节点 id → 结构指纹；指纹未变则跳过该节点的输入框重建。
     *  node id -> structural fingerprint; an unchanged fingerprint skips that rebuild. */
    private final java.util.Map<Integer, Integer> editStateSignatures = new java.util.HashMap<>();

    /** 客户端每 tick 调用（由各 Host Screen 的 containerTick 触发）。
     *  - 推进 DEBUG_PROBE 历史采样
     *  - 推进书签视角过渡动画
     *  - 子图模式下从 subOutputs 读取快照值（修复 #18：封装内 DEBUG 节点不可见）
     *  Client tick (called by each Host Screen's containerTick). */
    public void clientTick() {
        viewBookmarks.advanceCameraTransition();
        // 必须放在 snap 判空的 early-return 之前：图没运行时（snap 为空）也照样要
        // 把用户敲进去的总线名同步出去。
        // Must sit before the snap null-check early return: bus names must sync even
        // when the graph isn't running (empty snapshot).
        tickDebouncedBusEdits();
        // 读方上游跟随同样不受 snap 判空约束（跑不跑图都要跟类型）。
        // The reader upstream follow is likewise outside the snap early-return (types
        // follow whether or not the graph runs).
        followUpstreamTypeChanges();
        // 渲染暂停时仍为按住不动的预览保活。正常渲染时由帧驱动，避免 tick 抢先采样。
        // Keep held drags alive if frames stop. During rendering let the frame sample both channels.
        if (!spectatorView && System.nanoTime() - lastDragFrameNs >= 100_000_000L) sampleDragPreview();
        GraphChartEditor.sampleProbes(getGraph(), host.getCachedEvalSnapshot(), ownerNodeId(), host.isRunning());
    }

    /** 读方上游跟随（跨图连续入口）：频道定义**版本戳变化**即把定义镜像进本图读方槽
     *  （改型改写、变空回灰）。按戳增量判定——无事件不动（暗源的手动声明不被每 tick
     *  清洗），开编辑器首见（戳 &gt; 0）即对齐（编辑器未开窗口的自愈）。
     *  实机（2026-12-05）：跨方块读方「连过线的不随上游改型」——类型包镜像只扫当时
     *  开着的编辑器，改 A 型时 B 的图没被扫；戳跟随落在 clientTick，与开哪个编辑器解耦。
     *  Reader upstream follow (the cross-graph continuous entry): a channel-definition
     *  <b>version-stamp change</b> mirrors the definition into this graph's reader slots
     *  (a retype rewrites, an empty greys). Stamp-delta gated — no event, no write (a
     *  dark channel's manual declarations never get washed), and the first sighting of a
     *  non-zero stamp aligns at editor open (self-healing for the not-open window).
     *  In-game (2026-12-05): cross-block readers "connected ones don't follow retypes" —
     *  the type-packet mirror only swept the then-open editor, so retyping A left B's
     *  graph unswept; the stamp follow lives in clientTick, decoupled from which editor
     *  is open. */
    private void followUpstreamTypeChanges() {
        var graph = getGraph();
        if (graph == null) return;
        for (GraphNode n : graph.nodes) {
            if (n.type != NodeType.PRIVATE_IN || n.signalName == null || n.signalName.isEmpty()
                || n.bandTypes == null || n.bandTypes.isEmpty()) continue;
            int stamp = io.github.y15173334444.create_schematic_compute.network.SignalBus
                .privateTypeStamp(n.signalName);
            Integer seen = seenPrivateTypeStamps.get(n.signalName);
            boolean changed = (seen == null && stamp > 0) || (seen != null && seen != stamp);
            if (!changed) continue;
            seenPrivateTypeStamps.put(n.signalName, stamp);
            lightReadersOfChannel(n.signalName,
                io.github.y15173334444.create_schematic_compute.network.SignalBus
                    .privateType(n.signalName));
        }
    }

    /** 已观察的私有频道定义版本戳（读方跟随的增量判定）。 / The observed private-channel
     *  definition stamps (the reader follow's delta gate). */
    private final java.util.Map<String, Integer> seenPrivateTypeStamps = new java.util.HashMap<>();

    /** 在输入处理后、远端几何还原时采样。 / Sample after input with remote geometry restored. */
    void sampleDragFrame() {
        if (spectatorView) return;
        lastDragFrameNs = System.nanoTime();
        sampleDragPreview();
    }

    private void sampleDragPreview() {
        if (host.getPresenceMode() == 1) {
            int id = host.getPresenceDraggedNodeId();
            var node = id < 0 ? null : io.github.y15173334444.create_schematic_compute.graph.ScopedNode
                .find(host.getGraph(), presence.currentOwner(), id);
            dragStream.sample(node == null ? 0 : 1, () -> List.of(
                GraphDragStreamPacket.Entry.displayLayout(id, node.layoutX, node.layoutY)));
            return;
        }
        // 先按活动拖动的规模选节拍，只有到期才构造几何列表。
        // Choose the cadence from the active drag size before materializing the geometry.
        int count;
        if (resizingComment != null) count = 1;
        else if (draggingNode != null && draggingNode.type == NodeType.COMMENT)
            count = 1 + containedDragNodes.size() + pushedDragNodes.size();
        else if (multiDragging) count = selectedNodes.size();
        else count = draggingNode == null ? 0 : 1;
        dragStream.sample(count, this::buildCurrentDragEntries);
    }

    /** 普通图与 AR 共用当前拖动状态。 / Both editors sample the same live drag state. */
    List<GraphDragStreamPacket.Entry> buildCurrentDragEntries() {
        return buildDragEntries(resizingComment, draggingNode, containedDragNodes, pushedDragNodes,
            multiDragging, selectedNodes);
    }

    /** 拖拽状态 → 临场条目（纯函数，headless 可测）：优先级照 mouseMoved 的分发序（尺寸
     *  调整 &gt; 注释框拖动 &gt; 多选拖动 &gt; 单节点拖动）；注释框拖动携带框内+被撞开节点；
     *  位置一律取当前字段值——保活补发与增量发送同源同值。
     *  Drag state → stream entries (pure function, headless-testable): priority mirrors the
     *  mouseMoved dispatch (resize &gt; comment move &gt; multi drag &gt; node drag); a
     *  comment move carries contained + pushed-aside nodes; positions always read the live
     *  fields — the keep-alive resend shares one source with incremental sends. */
    static List<GraphDragStreamPacket.Entry> buildDragEntries(
            GraphNode resizingComment, GraphNode draggingNode,
            java.util.Collection<GraphNode> containedDragNodes, java.util.Collection<GraphNode> pushedDragNodes,
            boolean multiDragging, java.util.Collection<GraphNode> selectedNodes) {
        if (resizingComment != null)
            return List.of(GraphDragStreamPacket.Entry.commentSize(
                resizingComment.id, resizingComment.commentWidth, resizingComment.commentHeight));
        if (draggingNode != null && draggingNode.type == NodeType.COMMENT) {
            var es = new ArrayList<GraphDragStreamPacket.Entry>(
                1 + containedDragNodes.size() + pushedDragNodes.size());
            es.add(GraphDragStreamPacket.Entry.pos(draggingNode.id, draggingNode.x, draggingNode.y));
            for (var cn : containedDragNodes)
                es.add(GraphDragStreamPacket.Entry.pos(cn.id, cn.x, cn.y));
            for (var pn : pushedDragNodes)
                es.add(GraphDragStreamPacket.Entry.pos(pn.id, pn.x, pn.y));
            return es;
        }
        if (multiDragging) {
            var es = new ArrayList<GraphDragStreamPacket.Entry>(selectedNodes.size());
            for (var sn : selectedNodes)
                es.add(GraphDragStreamPacket.Entry.pos(sn.id, sn.x, sn.y));
            return es;
        }
        if (draggingNode != null)
            return List.of(GraphDragStreamPacket.Entry.pos(
                draggingNode.id, draggingNode.x, draggingNode.y));
        return null;
    }

    private void sendCopiedChildOp(GraphOp op) {
        sendOp(op);
        history.recordCopiedChild(op);
    }

    /** 递归发送子图中所有节点的 ADD_NODE + 数据 op + 连线。
     *  新创建的子图（来自复制）为空命名空间，直接用本地 ID 发送 ADD_NODE 是安全的。
     *  Recursively send ADD_NODE + data ops + connections for all nodes in a subGraph.
     *  Safe to use local IDs with ADD_NODE because the subGraph is freshly created (empty namespace). */
    void sendSubGraphOps(io.github.y15173334444.create_schematic_compute.graph.NodeGraph subGraph,
                                  int ownerNodeId, net.minecraft.core.BlockPos gpos, java.util.UUID uid) {
        // 先发所有节点 / send all nodes first
        for (var sn : subGraph.nodes) {
            sendCopiedChildOp(new io.github.y15173334444.create_schematic_compute.graph.GraphOp(
                io.github.y15173334444.create_schematic_compute.graph.OpType.ADD_NODE,
                gpos, ownerNodeId, sn.id, sn.id, sn.type, sn.x, sn.y, 0, 0, 0, 0, 0, 0f,
                sn.channelCopySnapshot(), 0, 0, 0, 0, null, 0, 0, 0, null, 0L, uid, 0, null, sn.customId));
            sel.copyNodeData(sn, gpos, ownerNodeId, sn.id, uid, this::sendCopiedChildOp);
        }
        // 再发所有连线（带稳定 pinId）/ then send all connections (with stable pinIds)
        for (var sc : subGraph.connections) {
            sendCopiedChildOp(io.github.y15173334444.create_schematic_compute.graph.GraphOp.addConn(
                gpos, ownerNodeId, sc.fromId, sc.fromPin, sc.toId, sc.toPin,
                sc.fromPinId, sc.toPinId, uid));
        }
    }

    /** 只等仍有数据要补发的建点。已发出的普通操作和单独的建点都不阻塞关屏。
     *  Wait only for data that still needs a server ID. Ordinary in-flight ops and bare adds need no delay. */
    boolean hasUnsentEdits() {
        return !deferredOps.isEmpty() || !sel.pendingCopyGroups.isEmpty();
    }

    private boolean settingsBlocked;

    boolean showSettingsWait() {
        if (pendingTempIds.isEmpty() && !hasUnsentEdits()) settingsBlocked = false;
        return settingsBlocked;
    }

    /** 编辑器关闭时调用，按方块位置保存临时视角。 / Called when editor closes, saves temporary view keyed by block position. */
    public void onClose() {
        nodeLibDrag.clear(); // 关屏丢弃拖动/落点动画 / drop drag + spawn animations
        viewBookmarks.saveTempView();
        // 会话失效或玩家确认放弃时也要清空复制组，避免旧请求号串入下次打开。
        // On invalidation or confirmed discard, clear copy groups too. Request IDs may recur on reopening.
        pendingTempIds.clear();
        waitingForId.clear();
        deferredOps.clear();
        sel.pendingCopyGroups.clear();
        corrections.clear();
        settingsBlocked = false;
    }

    /** 首次渲染/代际变化时从图数据恢复展开集合与编辑状态；此后只做增量重建（指纹未变则完全
     *  不动输入框）。自 renderBg 逐字抽出（含 expandedInitDone/editStatesNeedRebuild 门），
     *  包级供回归测试在无头环境驱动「进入子图 → 恢复展开状态」全链路。
     *  Restores the expanded set + edit states from graph data on first render / generation
     *  bump; afterwards only incremental rebuilds (unchanged fingerprint → untouched edit
     *  boxes). Moved verbatim out of renderBg (including the expandedInitDone /
     *  editStatesNeedRebuild gate), package-private so regression tests can drive the full
     *  enter-sub-graph → restore chain headlessly. */
    void restoreOrRebuildEditStates() {
        var graph = getGraph();
        if (!expandedInitDone || editStatesNeedRebuild) {
            boolean firstInit = !expandedInitDone;
            expandedInitDone = true;
            editStatesNeedRebuild = false;
            java.util.HashSet<Integer> liveExpanded = new java.util.HashSet<>();
            for (var n : graph.nodes) {
                if (n.expanded && n.type != NodeType.ENCAPSULATION && shouldOpenPanel(n)) {
                    liveExpanded.add(n.id);
                    expandedNodeIds.add(n.id);
                    int sig = editStateSignature(n);
                    Integer prev = editStateSignatures.get(n.id);
                    // 指纹未变且已有状态 → 不重建（这正是「输入中被换掉输入框」的根因对策）
                    // Unchanged fingerprint + existing state -> no rebuild.
                    if (!firstInit && prev != null && prev == sig && nodeEditStatesById.containsKey(n.id)) continue;
                    editStateSignatures.put(n.id, sig);
                    nodeEditStatesById.put(n.id, createEditState(n));
                }
            }
            editStatesNeedRebuild |= cullStaleEditStates(graph, liveExpanded);
        }
    }

    /** 展开/收起和字段改值不一定抬升图代际。每次旁观内容刷新时按当前图对账，复用未变的只读框。
     *  Expansion and value changes need not bump the graph generation. Reconcile on each spectator
     *  refresh, retaining unchanged read-only fields. */
    void syncSpectatorEditStates(NodeGraph graph) {
        expandedNodeIds.clear();
        for (var node : graph.nodes) {
            if (!node.expanded || node.type == NodeType.ENCAPSULATION || !shouldOpenPanel(node)) continue;
            expandedNodeIds.add(node.id);
            if (nodeEditStatesById.get(node.id) instanceof SpectatorEditState preview
                && preview.matches(graph, node)) continue;
            nodeEditStatesById.put(node.id, new SpectatorEditState(graph, node));
        }
        nodeEditStatesById.keySet().retainAll(expandedNodeIds);
    }

    // 教程跳过 renderBg，仍须逐帧消费两个原生通道。
    // Tutorial frames skip renderBg but still need to drain both native channels.
    void drainGestureZoom(int mx, int my) {
        if (spectatorView) return;
        Win32GestureZoom.ensureInstalled();
        Win32GestureZoom.drain(this, mx, my);
        MacGestureZoom.ensureInstalled();
        MacGestureZoom.drain(this, mx, my);
    }

    /** 渲染编辑器背景（网格、连线、节点、叠加层/UI 等全部内容）。
     *  Render the editor background — grid, connections, nodes, overlays, UI, everything.
     *  <p>
     *  Uses a layered rendering system (A=0 through A=5) to ensure correct occlusion:
     *  A=0 Grid, A=1 Comment backgrounds, A=2 Connections, A=3 Node bodies,
     *  A=4 Overlays (toolbar, menus, etc.), A=5 Tooltips/right-click menu.
     *  使用分层渲染系统（A=0 到 A=5）确保正确的遮挡关系。
     *  @param g GuiGraphics 渲染上下文 / rendering context
     *  @param mx 鼠标 X 坐标（屏幕空间）/ mouse X (screen space)
     *  @param my 鼠标 Y 坐标（屏幕空间）/ mouse Y (screen space) */
    public void renderBg(GuiGraphics g, int mx, int my) {
        // 只读旁观视图（AR 面板旁观）：渲染照常，但不消费捏合手势 / 手柄输入、不发 presence 心跳。
        // Read-only spectator view (the AR panel bystander): renders as usual but consumes no
        // pinch gesture / gamepad input and emits no presence heartbeat.
        drainGestureZoom(mx, my);
        viewBookmarks.advanceCameraTransition(); // 每帧推进视角过渡动画 / advance camera transition per frame
        var graph = getGraph();
        // 代际比较必须**绑定同一个图实例**：多实例（主图/子图/重载后的新实例）各有自己的计数器，
        // 跨实例用裸 int 比较会一直「看起来变了」，把展开节点的输入框整批重建（见分析文档第二节取证）。
        // The generation compare is bound to the graph instance: generations are per-instance, so
        // an int-only compare always looks changed and rebuilt every edit box (see the doc).
        if (lastInitGraph != graph) {
            lastInitGraph = graph;
            lastInitGeneration = -1;
            editStatesNeedRebuild = true;
            // 图实例被整体替换（全量同步 / 存档重载）→ **保留** states 与指纹：签名按值
            // 比较，内容相同的替换（同 id 同字段值）命中快速路径、零重建——全量同步按
            // 40 tick 合并窗周期性到达（SET_BANDS/改名路径的 requestFullSync，实测 2.0s 一轮），
            // 清指纹会让每次替换把全部展开面板齐闪一遍（实测「sig null → X」三连）。
            // 参数框和总线输入框都按 id 重取当前节点，发送者只收到确认，不会收到自己的操作回声。
            // The graph instance was replaced wholesale (full sync / save reload) → **keep**
            // the states and fingerprints: signatures compare by value, so a content-identical
            // replacement (same ids, same field values) hits the fast path with zero rebuilds —
            // full syncs arrive periodically on the 40-tick coalescing window (the
            // SET_BANDS/rename paths' requestFullSync, measured at exactly 2.0s per wave), and
            // clearing the fingerprints flashed every expanded panel per replacement (the
            // measured "sig null → X" triples). Stale bindings are fixed at the source instead:
            // parameter and bus fields re-fetch the live node by id. Senders get an ACK, not their own edit.
        } else if (lastInitGeneration != graph.graphGeneration) {
            editStatesNeedRebuild = true;
        }
        lastInitGeneration = graph.graphGeneration;
        // 旁观者只建无响应器的预览，不走会把旧频段框写回 BUS 的交互状态恢复路径。
        // Spectators build responder-free previews, bypassing interactive BUS draft write-back.
        if (!spectatorView) restoreOrRebuildEditStates();
        else syncSpectatorEditStates(graph);

        // Phase 2: update render generation tracking (used by MonitorScreen cache)
        lastRenderedGen = graph.graphGeneration;
        lastRenderedCamX = camX; lastRenderedCamY = camY; lastRenderedZoom = zoom;
        lastRenderedScreenW = host.canvasWidth(); lastRenderedScreenH = host.canvasHeight();

        // ── A=0: Grid ──
        renderer.renderGrid(g, camX, camY, zoom, lastRenderedScreenW, lastRenderedScreenH);

        // Advance remote move lerp (smooth multiplayer drag)
        if (!spectatorView) advanceRemoteMoveLerp(graph, System.nanoTime());

        // Rebuild spatial index once per frame (used by all spatial queries below).
        // 展开编辑区高度必须传**实测**口径（与裁剪/遮挡/hitNode 同源的 expandedEditHeight）——
        // 静态估算短于渲染面板时，长公式脚本的尾部会逸出索引 AABB，尾部点击找不到节点自身、
        // z 序遮挡门控失效（面板看得见摸不着）。/ The expanded edit-panel height must be the
        // measured one (expandedEditHeight — the same source as culling/occlusion/hitNode): a
        // static estimate shorter than the rendered panel lets a long formula script's tail
        // escape the indexed AABB, so tail clicks miss the node itself and the z-order
        // occlusion gate is defeated (panel visible but untouchable).
        rebuildSpatialIndex(graph);

        // Sort nodes by B-layer ascending (lower B = rendered first = behind, higher B = on top)
        var sortedByB = sortNodesByB(graph.nodes);

        // Build soft-lock map: selected or editing by another player (same scope only)
        var lockedNodes = buildLockedNodesMap();


        // 渲染期间临时使用逐帧插值的位置，finally 中还原，帧间命中测试始终使用图真值。
        // Borrow interpolated positions for drawing only. Restore them in finally before hit testing.
        dragStream.beginFrame(graph, ownerNodeId());
        try {
            // ── A=1: Complete COMMENT nodes (bg, border, text) — container mats behind connections ──
            Map<Integer, Boolean> flipflopStates = isInSubGraph()
                ? getSubFlipflopStates()
                : host.getFlipflopStates();
            renderer.renderCommentNodes(g, sortedByB, selectedNodes, selectedNode, expandedNodeIds,
                nodeEditStatesById, camX, camY, zoom, mx, my, flipflopStates, lockedNodes);

            // ── 子图 Back 按钮：住进侧边栏「方块」板块（GraphSidebar.backRect）──
            // Sub-graph Back button: lives in the sidebar "Block" section (GraphSidebar.backRect).


            // BUS_IN 的频段**不再**在这里按全局注册表同步（issue #11）。这段代码每帧运行，
            // 会把每个 BUS_IN 的频段改回**本端**注册表那一份并剪掉多余的连线——于是各端注册表
            // 一旦分叉，分岔就会被每帧重新坐实，连服务端下发的权威值也会被它立刻覆盖掉。
            // 现在 BUS_IN 的频段是服务端权威数据：改名时由服务端解析并以 SET_BANDS 下发，
            // 其余时刻随图同步（打开编辑器会拉取权威图）。
            // BUS_IN bands are no longer synced from the global registry here (issue #11). This ran
            // every frame and rewrote each BUS_IN's bands from the **local** registry (pruning the
            // surplus connections), so once registries diverged the divergence was re-asserted every
            // frame — even overwriting the server's authoritative value. A BUS_IN's bands are now
            // authoritative server data: resolved and pushed as SET_BANDS on rename, and otherwise
            // delivered with the graph (opening the editor pulls the authoritative graph).
        // BUS_IN/OUT 展开面板刷新：比较 band 数量 + 内容是否与 EditState 一致 (BUS_IN/OUT expand panel refresh: compare band count + content against EditState)
        // 旁观者不跑：这条路径可能上传（频段编辑态 → SET_BANDS）。
        // Spectators skip it: this path can upload (band edit state → SET_BANDS).
        if (!spectatorView) refreshBusBandEditStates(graph);
            // ── Ensure FORMULA scripts are parsed before connection rendering ──
            //    Pin counts must be up-to-date before A=2 so connections are drawn
            //    at the correct Y positions. / 在连线渲染前确保 FORMULA 脚本已解析，
            //    引脚计数必须在 A=2 之前更新，确保连线画在正确的 Y 位置。
            // 解析会重置公式运行态，旁观只使用已同步的引脚。
            // Parsing resets formula runtime state. Spectators use the synchronized pins.
            if (!spectatorView) for (var n : graph.nodes) n.ensureScriptParsed();

            // ── A=2: Connections (bezier curves) ──
            renderer.renderConnections(g, graph, camX, camY, zoom);
            if(draggingWire) renderer.renderDraggingWire(g, graph, wireFromNode, wireFromPin, wireEndX, wireEndY, camX, camY, zoom);

            // ── A=3: Regular node bodies (sorted by B ascending, comments excluded — rendered at A=1) ──
            renderer.evalSnapshot = host.getCachedEvalSnapshot();
            if (renderer.evalSnapshot == null) renderer.evalSnapshot = io.github.y15173334444.create_schematic_compute.graph.EvalSnapshot.EMPTY;
            renderer.currentEncapId = ownerNodeId();
            renderer.graphRunning = host.isRunning();
            // 构建封装占用者表（主图中哪些封装节点内有玩家在编辑）
            // Build encapsulation occupant map (which encap nodes have players editing inside)
            updateEncapOccupants();
            // 落点虚影画在节点之前：放大中的新节点正好从虚影里长出来。
            // Drop puffs sit before the nodes, so the scaling new node grows out of them.
            nodeLibDrag.renderDropPuffs(g);
            // 在建节点的落点姿态（倍率 + 抓取轴心；缺省无动画）。
            // Drop poses of spawning nodes (scale + grab pivot; none = no animation).
            renderer.spawnPoses = nodeLibDrag.spawnPoses();
            renderer.renderNodes(g, graph, sortedByB, selectedNodes, selectedNode, expandedNodeIds, nodeEditStatesById,
                camX, camY, zoom, mx, my, flipflopStates, lockedNodes);
            // 旁观跑分有独立的进度条。跳过本地工具栏，仍在 finally 恢复拖动预览。
            // Benchmark spectators draw their own progress bar. Skip local chrome, still unwind in finally.
            if (spectatorView && perfTestGraph != null) return;
            // 条目 26：在场层（远端光标/拖线预览）画在节点之上、chrome 之下——
            // 尾段绘制会压住工具条/顶栏/弹窗/加节点菜单。数据面 keep-alive 仍在尾段。
            // Presence overlay sits above nodes but below chrome; drawing it at the tail
            // covered the toolbar / top bar / popups / add-node menu.
            renderPresenceOverlay(g);
            // 运镜版性能测试运行期间连 [X]/编译/运行 三键也隐藏：录制画面里只留顶部 HUD
            //（输入已被屏幕锁死，按钮本不可点；隐藏是为了「电影感」录屏画面干净）。
            // The [X]/compile/run trio is hidden while the cinematic perf test runs as well:
            // only the top HUD stays in the recording (input is already locked by the screen, so
            // the buttons are inert — hidden purely to keep the recorded frame clean).
            if (!isInSubGraph() && !perfBench.isRunning()) {
                renderer.renderButtons(g, true, renderer.graphRunning, cycleWarning, saveFeedbackUntil, host.canvasWidth(), host.canvasHeight());
                // 网格吸附/书签/工具栏位置三键已迁往图标条；封装导入/导出按钮已迁往侧边栏「文件」面板。
                // Grid snap / bookmarks / toolbar position moved into the rail; the encap
                // import/export buttons moved into the sidebar Files panel.
            } else if (isInSubGraph() && !perfBench.isRunning()) {
                EncapNavigation.forEditor(this).render(g, mx, my, graph.nodes.size() > MAX_NODES);
            }
            // 导入/导出反馈文字 (Import/export feedback text)
            popups.renderImportFeedback(g);
            // 书签列表面板 + 命名对话框（已拆至 GraphViewBookmarks，逐字搬迁 / split into GraphViewBookmarks, bodies moved verbatim）
            viewBookmarks.render(g, mx, my);
            // 热栏弹出（点击频率槽后在节点下方显示） (Hotbar popup, shown below node after clicking frequency slot)
            popups.renderHotbarPopup(g);
        } finally {
            dragStream.endFrame(graph);
        }

        // ── A=5: Tooltips（公式报错报告框等延迟覆盖层——A/B/C 分层的工具提示层，节点与 A=4 覆盖层均无法遮挡）
        // ── A=5: Tooltips (deferred overlay such as the formula error report box — the layered-system
        //     tooltip tier; no node body or A=4 overlay can cover it)
        renderer.customHints.render(g, mx, my, sidebar.flyoutLeftEdge(), !showMenu && !draggingWire && !panning && !boxSelecting
            && !isNodeDragInProgress() && !nodeLibDrag.isPressed() && !perfBench.isRunning()
            && customWidgetDragNodeId < 0 && customScrollDragNodeId < 0 && !sidebar.overFlyout(mx, my)
            && !colorPicker.isVisible() && popups.hotbarNode == null && popups.editingCommentColorNode == null
            && !viewBookmarks.panelVisible());
        renderer.flushPendingOverlay(g);
        // Comment color edit popup — fixed left-aligned, vertically centered
        popups.renderCommentColorPopup(g, mx, my);
        // Color picker popup — renders LAST to stay on top of all other overlays
        if (colorPicker.isVisible()) colorPicker.render(g, mx, my);
        // 顶栏（名称 + 设置）固定在节点/工具栏之上。
        // Top bar (name + settings) sits above nodes and the toolbar.
        // 右缘侧边栏（顶栏已退役）：弹出菜单之下（命中顺序一致）。
        // 运镜版性能测试运行期间**隐藏侧栏**：画面整块让给录屏 / 观看（输入已被屏幕锁死，
        // 侧栏上的取消按钮本就不可达，Esc 取消；结束 / 取消后侧栏恢复，监视器面板显示评分卡）。
        // Right-edge sidebar (the top bar is retired): below the popup menu (same hit order).
        // **Hidden while the cinematic performance test runs**: the whole frame goes to the
        // recording (input is already locked by the screen, so the sidebar's cancel button is
        // unreachable anyway — Esc cancels; the sidebar returns after finish/cancel and the
        // monitor panel shows the scorecard).
        if (!perfBench.isRunning()) sidebar.render(g, mx, my);
        // 添加节点菜单最后画在顶栏之上：菜单是最高优先级浮层（命中顺序与此一致）。
        // Add-node menu draws last, above the top bar: it is the topmost overlay
        // (hit-testing follows the same order).
        if(showMenu) { selectedMenuType = renderer.renderAddNodeMenu(g, menuX, menuY, mx, my, nodeFilter); }
        // 节点库拖动虚影最后画：盖在侧栏、钉住菜单与浮动菜单之上（与命中层级一致的手势层）。
        // The library drag ghost draws last: above the sidebar, pinned menu and floating
        // menu (the gesture layer, matching the hit order).
        nodeLibDrag.renderGhost(g);
        // 框选矩形 (Box-select rectangle)
        renderBoxSelectRect(g);
        if (!spectatorView) {
            // GAMEPAD_BUTTON binding capture: poll gamepad each frame since gamepad buttons don't fire key events
            if (!(host instanceof AbstractGraphScreen screen && screen.waitingToClose())) keys.pollGamepadBindings();
            // ── P2 Presence ──
            sendPresenceIfNeeded(); // periodic keep-alive even without mouse movement
            sampleDragFrame();
        }
    }

    /** 只读旁观视图开关：见 {@link #renderBg} 头注。 / Read-only spectator switch: see the
     *  {@link #renderBg} head note. */
    private boolean spectatorView;
    private NodeGraph emptySpectatorSubGraph;

    /** 置为只读旁观视图（AR 面板旁观者）。 / Mark this editor a read-only spectator (an AR panel
     *  bystander). */
    public void setSpectatorView(boolean on) {
        spectatorView = on;
        renderer.setSpectatorView(on);
    }
    boolean spectatorView() { return spectatorView; }

    /** 无拖动预览的独立移动也按实际时间推进。 / Time isolated move ops independently of frame rate. */
    static void advanceRemoteMoveLerp(NodeGraph graph, long now) {
        for (var n : graph.nodes) {
            if (n.remoteLerpT < 1f) {
                n.remoteLerpT = GraphPresenceTracker.progress(n.remoteMoveStartNs, now);
                float t = n.remoteLerpT * n.remoteLerpT * (3f - 2f * n.remoteLerpT);
                n.x = t >= 1f ? n.remoteTargetX : n.remoteStartX + (n.remoteTargetX - n.remoteStartX) * t;
                n.y = t >= 1f ? n.remoteTargetY : n.remoteStartY + (n.remoteTargetY - n.remoteStartY) * t;
            }
        }
    }

    /** 6f 后半拆出：原 renderBg 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f 后半）。
     *  6f second-half extraction: a verbatim inline block of the former renderBg. */
    private void rebuildSpatialIndex(NodeGraph graph) {
        spatialIndex.build(graph.nodes, expandedNodeIds,
            n -> EditPanel.expandedEditHeight(n, nodeEditStatesById.get(n.id)));
    }

    /** 6f 后半拆出：原 renderBg 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f 后半）。
     *  6f second-half extraction: a verbatim inline block of the former renderBg. */
    private java.util.Map<Integer, String> buildLockedNodesMap() {
        var lockedNodes = new java.util.HashMap<Integer, String>();
        int myOwner = ownerNodeId();
        for (var rp : presence.getRemotePresences().values()) {
            if (rp.ownerNodeId() != myOwner) continue; // 不同作用域不显示锁 / skip different scopes
            // 显示布局模式（mode 1）的 selectedNodeId 是**显示元素**的 id —— 撞上相同 id 的
            // 节点图节点会画出假锁；节点图锁叠加层只认节点编辑模式。
            // In display-layout mode (mode 1) selectedNodeId is a DISPLAY element id — it
            // would plant a phantom lock on a same-id graph node; this overlay only honours
            // node-editor presences.
            if (rp.mode() == 1) continue;
            if (rp.selectedNodeId() > 0) lockedNodes.put(rp.selectedNodeId(), rp.playerName());
            if (rp.editingNodeId() > 0) lockedNodes.put(rp.editingNodeId(), rp.playerName());
            if (rp.selectedNodeIds() != null) {
                for (int id : rp.selectedNodeIds())
                    if (id > 0) lockedNodes.put(id, rp.playerName());
            }
        }
        return lockedNodes;
    }

    /** 6f 后半拆出：原 renderBg 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f 后半）。
     *  6f second-half extraction: a verbatim inline block of the former renderBg. */
    private void refreshBusBandEditStates(NodeGraph graph) {
        for (var n : graph.nodes) {
            if ((n.type != NodeType.BUS_IN && n.type != NodeType.BUS_OUT)
                || !expandedNodeIds.contains(n.id)) continue;
            var st = nodeEditStatesById.get(n.id);
            if (st == null) continue;
            // 跳过正在编辑的频段输入框（用户正在输入中，不要重建 EditState） (Skip band input boxes being edited to avoid rebuilding EditState while user types)
            boolean editingBand = false;
            for (int bi = 1; bi < st.fields.size(); bi++) {
                if (st.fields.get(bi).isFocused()) { editingBand = true; break; }
            }
            if (editingBand) continue;
            boolean changed = st.fields.size() - 1 != n.bandCount();
            if (!changed && n.bandCount() > 0) {
                for (int bi = 0; bi < n.bandCount(); bi++) {
                    if (!n.signalBands.get(bi).equals(st.fields.get(bi + 1).getValue())) {
                        changed = true; break;
                    }
                }
            }
            if (changed) {
                // 判断是否为纯名称变化（非数量变化） (Determine if this is a name-only change, not a count change)
                boolean nameOnlyChange = st.fields.size() - 1 == n.bandCount() && n.bandCount() > 0;
                nodeEditStatesById.put(n.id, createEditState(n));
                // 纯名称变化时同步到同总线名节点并上传服务器 (On name-only change, sync to same-bus-name nodes and upload to server)
                // 结构上传不因冲突跳过（全路径一致：服务端按结构/定义两层仲裁）
                // Structure uploads never skip for conflicts (all paths: the server arbitrates)
                if (nameOnlyChange && n.type == NodeType.BUS_OUT) {
                    bus.syncBusBands(n);
                    uploadBusBands(n);
                }
            }
        }
    }

    /** 6f 后半拆出：原 renderBg 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f 后半）。
     *  6f second-half extraction: a verbatim inline block of the former renderBg. */
    private void updateEncapOccupants() {
        if (!isInSubGraph() && !presence.getRemotePresences().isEmpty()) {
            var occ = new java.util.HashMap<Integer, String>();
            for (var rp : presence.getRemotePresences().values()) {
                int oid = rp.ownerNodeId();
                if (oid <= 0) continue;
                String cur = occ.get(oid);
                if (cur == null) occ.put(oid, rp.playerName());
                else if (!cur.contains(rp.playerName())) occ.put(oid, cur + ", " + rp.playerName());
            }
            renderer.encapOccupants = occ.isEmpty() ? java.util.Collections.emptyMap() : occ;
        } else {
            renderer.encapOccupants = java.util.Collections.emptyMap();
        }
    }

    /** 6f 后半拆出：原 renderBg 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f 后半）。
     *  6f second-half extraction: a verbatim inline block of the former renderBg. */
    private void renderBoxSelectRect(GuiGraphics g) {
        if (!boxSelecting) return;
        float x1 = Math.min(boxSX, boxEX), y1 = Math.min(boxSY, boxEY);
        float x2 = Math.max(boxSX, boxEX), y2 = Math.max(boxSY, boxEY);
        g.fill((int)x1, (int)y1, (int)x2, (int)y2, 0x22D4A017);
        g.renderOutline((int)x1, (int)y1, (int)(x2-x1), (int)(y2-y1), EditorTheme.get().accent());
    }

    /** 优先复用宿主画布，否则打开全屏设置。 / Prefer the host canvas when available. */
    @net.neoforged.api.distmarker.OnlyIn(net.neoforged.api.distmarker.Dist.CLIENT)
    void openSettingsFromChrome() {
        // 等待建点回执和未发编辑，避免在切屏时丢失队列。
        // Wait for node IDs and unsent edits before allowing a screen change.
        settingsBlocked = !pendingTempIds.isEmpty() || hasUnsentEdits();
        if (settingsBlocked) return;
        showMenu = false;
        colorPicker.close();
        if (host.openEmbeddedSettings()) return;
        var mc = Minecraft.getInstance();
        mc.setScreen(new EditorSettingsScreen(mc.screen));
    }

    /** 处理鼠标点击事件——节点选择、拖拽、连线、菜单、按钮等所有点击交互。
     *  Handle mouse click — node selection, drag, wiring, menus, buttons, all click interactions.
     *  <p>
     *  This is the main input dispatch: hit-testing, selection, UI panels (bookmarks, export/import,
     *  color config, comment popup), inline edit areas, node creation menu, connection drag, etc.
     *  这是主要的输入分发方法：碰撞检测、选择、UI 面板（书签、导入/导出、颜色配置、注释弹窗）、
     *  内联编辑区、节点创建菜单、连线拖拽等。
     *  @param mx 鼠标 X（屏幕坐标）/ mouse X (screen coords)
     *  @param my 鼠标 Y（屏幕坐标）/ mouse Y (screen coords)
     *  @param btn 鼠标按键（0=左键, 1=右键）/ mouse button (0=left, 1=right)
     *  @return true 如果事件被消费 / true if the event was consumed */
    public boolean mouseClicked(double mx, double my, int btn) {
        lastMouseX = mx; lastMouseY = my;
        history.resetBatch(); // discard any incomplete batch to prevent undo stack freeze
        var graph = getGraph();
        // 添加节点菜单面板内点击优先于顶栏/工具栏——菜单最后渲染、盖在顶栏上，
        // 命中顺序与视觉层级一致。面板内非左键也吞掉（含右键：不再重开/定位菜单）。
        // In-panel add-menu clicks beat the top bar / toolbar — the menu renders last,
        // covering the top bar, and hits follow that stack. Non-left clicks are absorbed
        // too (including right-click: it no longer re-opens/repositions the menu).
        if (showMenu && renderer.isMenuHit(mx, my)) {
            // 先提交失焦编辑框，再交菜单（旧路径在菜单前有一轮 commitFocusedEnterActions）
            // Commit unfocused edit boxes first (the old path ran commitFocusedEnterActions
            // before the menu).
            commitFocusedEnterActions();
            tryAddMenuClick(mx, my, btn, graph);
            return true;
        }
        if (sidebar.mouseClicked(mx, my, btn)) return true;
        // 图名框失焦跟随点击（原 tryTopBarClick 尾部语义）；终端输入行同样（点画布即失焦）。
        // The name box loses focus on any click that gets this far (former tryTopBarClick
        // tail); so does the terminal input row (a canvas click blurs it).
        if (topBarNameEdit != null && topBarNameEdit.isFocused()) topBarNameEdit.setFocused(false);
        sidebar.unfocusTerminal();
        // 命名对话框：确认/取消按钮、框内点击消费（模态）、点击外部取消（已拆至 GraphViewBookmarks）
        // Name dialog: Confirm/Cancel buttons, in-dialog clicks consumed (modal), outside click cancels
        if (viewBookmarks.handleNameDialogClick(mx, my)) return true;
        // 书签面板交互（仅在面板显示、无弹窗、无命名对话框时；门禁随方法内迁）
        if (viewBookmarks.handlePanelClick(mx, my, btn)) return true;
        // 宿主接管画布段（全息显示器显示布局模式）：侧栏列的守卫已跑完，画布点击交给宿主；
        // 图画布自己的处理（chrome 键、热栏、取色器、节点命中）不再运行。
        // A host takes over the canvas stage (the monitor's display-layout mode): the sidebar
        // column's guards have run and the canvas click goes to the host; the graph canvas's
        // own handling (chrome buttons, hotbar, colour picker, node hits) never runs.
        CanvasInput canvas = host.canvasInput();
        if (canvas != null) return canvas.click(mx, my, btn);
        if (popups.tryCommentColorPopupClick(mx, my, btn)) return true;
        // 导航盖在图表和节点上，但不能穿过弹窗。 / The navigation is above charts and nodes, below popups.
        if (isInSubGraph() && !perfBench.isRunning()) {
            var nav = EncapNavigation.forEditor(this);
            if (nav.contains(mx, my)) {
                if (colorPicker.isVisible()) return colorPicker.mouseClicked(mx, my, btn);
                if (popups.tryHotbarPopupClick(mx, my, btn)) return true;
                if (btn == 0 && nav.overBack(mx, my)) returnToMainGraph();
                return true;
            }
        }
        if (chart.tryDebugChartClick(mx, my, btn, graph)) return true;
        commitFocusedEnterActions();
        if (tryChromeClick(mx, my, btn, graph)) return true;
        if (tryAddMenuClick(mx, my, btn, graph)) return true;
        // 统一序列引擎的鼠标步：feedClick 完整命中某含鼠标步的序列即派发（单鼠标步
        // = 右键菜单/中键撤销等；键前置组合在 keyPressed 时已入混合缓冲）。未命中走
        // 常规点击管线；PAN 由下方拖拽管线消费（绑了按住抓图键后停用）。
        // The unified sequence engine's mouse step: feedClick firing a mouse-step
        // sequence dispatches it (a single mouse step = right-click menu / middle undo
        // etc.; key-armed combos entered the mixed buffer at keyPressed). Misses fall
        // through to the normal click pipeline; PAN is consumed by the drag pipeline
        // below (disabled once a hold-grab key is bound).
        int clickMods = (net.minecraft.client.gui.screens.Screen.hasControlDown() ? EditorKeys.MOD_CTRL : 0)
            | (net.minecraft.client.gui.screens.Screen.hasShiftDown() ? EditorKeys.MOD_SHIFT : 0)
            | (net.minecraft.client.gui.screens.Screen.hasAltDown() ? EditorKeys.MOD_ALT : 0);
        var clickHit = EditorKeys.feedClick(btn, clickMods, System.currentTimeMillis(), EditorKeys.Scope.GRAPH);
        if (clickHit != null && clickHit != EditorKeys.Action.PAN && actions.execute(clickHit, mx, my, false)) return true;
        if (popups.tryHotbarPopupClick(mx, my, btn)) return true;
        cancelKeyboardBinding(mx, my, btn);
        // Color picker (after panels — absorbs clicks on picker, closes if outside)
        if (colorPicker.isVisible()) {
            return colorPicker.mouseClicked(mx, my, btn);
        }
        // 左键 = 完整交互；重绑后的平移键（非左键）= 只允许在注释体或空白画布上启动平移，
        // 下方所有交互子判断（编辑区 / 引脚 / 节点拖动 / 选中提交）全部跳过。
        // 平移按钮仅在未绑按住组合键时生效（绑键后组合键是该动作唯一触发）。
        // Left button = full interaction; the rebound pan button (non-left) may only start
        // panning on a comment body or blank canvas — every interactive sub-check below
        // (edit areas, pins, node drags, selection & commits) is skipped.
        // The pan button is live only while no hold-combo key is bound (the combo is the
        // action's only trigger then).
        boolean panOnlyClick = btn != 0 && btn == EditorKeys.panMouseButton()
            && !EditorKeys.panKeyBound();
        // 组合触发的按钮（如 DELETE_WIRE 的 Tab+左键改绑中键后的中键）也进画布交互管线。
        // Combo-trigger buttons (e.g. middle after DELETE_WIRE's Tab+left rebind) enter
        // the canvas-interaction pipeline too.
        if(btn==0 || panOnlyClick){
            showMenu=false;
            // 重绑平移键不穿过工具栏。 / Rebound pan buttons cannot pan through the toolbar.
            if (panOnlyClick) {
                int scrW = host.canvasWidth(), scrH = host.canvasHeight();
                int toolY = NodeRenderer.toolbarBtnY(scrH);
                boolean overToolbar = !isInSubGraph() && my >= toolY && my <= toolY + 18 && mx >= 4
                    && mx <= host.toolbarWidth();
                boolean overCorner = mx >= scrW - 22 && my >= scrH - 44;
                if (overToolbar || overCorner) return true;
            }
            // 预计算 z-order 排序候选（供每个展开节点做遮挡判断） (Pre-compute z-order sorted candidates for occlusion checks on each expanded node)
            var clickCandidates = spatialIndex.queryPoint(s2cX(mx), s2cY(my)).stream()
                .sorted(GraphHitTester::compareHitOrder)
                .collect(java.util.stream.Collectors.toList());
        if (editArea.tryExpandedEditAreaClicks(mx, my, panOnlyClick, clickCandidates, graph)) return true;
        if (tryTabInteractions(mx, my, btn, panOnlyClick, graph)) return true;
            // ▶/▼ 折叠展开按钮（优先检测，不依赖选中状态） (Expand/collapse button, checked first, independent of selection state)
            var expandHit = panOnlyClick ? null : hits.hitExpandIndicator(mx, my, graph);
            if (expandHit != null) { toggleExpand(expandHit); return true; }
        var nonCommentHit = hits.hitNode(mx, my);
        if (commentOps.tryCommentClick(mx, my, btn, panOnlyClick, nonCommentHit)) return true;
        if (tryWirePinClick(mx, my, panOnlyClick)) return true;
        if (tryNodeClickAndBlank(mx, my, btn, panOnlyClick, nonCommentHit)) return true;
        }
        // busBox 失焦提交（在按钮处理之后，避免 createEditState 冲掉频段编辑） (busBox focus-lost commit, after button handling to avoid createEditState overwriting band edits)
        // 注：已提交的 busBox 不再 isFocused，此循环无副作用；保留以防其他路径需要。
        for (var st : nodeEditStatesById.values()) {
            var liveBus = liveBusNode(st);
            if (st.busBox != null && liveBus != null && st.busBox.isFocused()
                && !st.busBox.getValue().equals(liveBus.signalName))
                { bus.commitBusBox(st); break; }
        }
        return false;
    }

    /** 6f 拆出：原 mouseClicked 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f）。
     *  6f extraction: a verbatim inline block of the former mouseClicked. */
    private boolean tryNodeClickAndBlank(double mx, double my, int btn, boolean panOnlyClick, GraphNode nonCommentHit) {
    // 点击节点（不含 ▶/▼ 区域） (Click node, excluding expand indicator area)
    // 重绑平移键：不选中不拖动节点 —— 命中与否由下方非空判断统一处理。
    // Rebound pan button: never selects or drags a node — handled by the
    // not-blank guard below.
    var hit = panOnlyClick ? null : hits.hitNode(mx,my);
    if(hit!=null && presence.isNodeLockedByOther(hit.id, ownerNodeId())) hit = null; // soft lock (same scope only)
    if(hit!=null){
        // 仅在非 ▶/▼ 区域允许拖拽 (Only allow drag outside the expand indicator area)
        if (my <= ScreenTransform.nodeY(this::c2sY, hit) + ScreenTransform.px(NodeRenderer.nh(hit) * zoom + 4)
                && host.onNodeBodyClick(hit)) return true;
        float sy=c2sY(hit.y);
        boolean inHeader = my>=sy && my<=sy+HH*zoom+4;
        if (inHeader) {
            preDragSortB = hit.sortB;
            hit.sortB = Integer.MAX_VALUE;
            draggingNode=hit; dragOffX=hit.x-s2cX(mx); dragOffY=hit.y-s2cY(my);
            preDragX = hit.x; preDragY = hit.y; // for undo
            preDragPositions.clear();
            for (var sn : selectedNodes) {
                if (sn != hit) preDragPositions.put(sn.id, new float[]{sn.x, sn.y});
            }
        }
        if (selectedNode != hit) {
            selectedNode=hit; selectedNodes.clear(); selectedNodes.add(hit);
            syncEditStateToSelection(); // 切换选中节点后，清掉旧节点的控件状态（新节点保持聚焦）
        }
        return true;
    }
    // 重绑平移键停在节点/注释上（非空白、非注释体）→ 什么都不做。
    // The rebound pan button over a node/comment (not blank, not a comment body) → no-op.
    if (panOnlyClick && nonCommentHit != null) return true;
    // 点击空白区域 → 先提交未保存的 busBox（回车以外的提交途径），再取消选中。
    // 修复：原逻辑 syncEditStateToSelection 先清除所有控件 focus，导致后续
    // busBox.isFocused() 检查失败，点击空白处提交无反应。
    // Click empty area -> commit any unsaved busBox FIRST (the non-Enter commit
    // path), then deselect. Fix: syncEditStateToSelection used to clear every
    // control's focus first, so the later busBox.isFocused() check failed and
    // clicking empty did nothing. Use a snapshot copy because commitBusBox
    // rebuilds the edit state (modifies nodeEditStatesById) during iteration.
    // （重绑平移键：跳过 busBox 提交与取消选中 —— 纯平移无副作用）
    // (Rebound pan button: skip busBox commits & deselection — panning only, no side effects)
    if (!panOnlyClick) {
        for (var st : java.util.List.copyOf(nodeEditStatesById.values())) {
            // 不依赖 isFocused()：mouseClicked 更早的编辑框处理已 setFocused(false)。
            // 只要 busBox 值 != 当前 signalName（用户改了名未提交），点击空白即提交。
            // Do not rely on isFocused(): earlier edit-box handling in mouseClicked
            // already cleared focus. Commit whenever the box value differs from the
            // node's signalName (the user typed a new name but didn't Enter).
            if (st.busBox != null && st.busNode != null
                && !st.busBox.getValue().equals(st.busNode.signalName)) {
                bus.commitBusBox(st);
            }
        }
        selectedNodes.clear(); selectedNode=null;
        syncEditStateToSelection(); // 取消选中后，同步清掉所有节点的控件状态
    }
    // 平移只在平移键上启动（默认左键，可重绑）——重绑后左键点空白不再平移；
    // 绑定按住组合键后按钮拖动整体停用（组合键是唯一触发）。
    // Panning starts on the pan button only (left by default, rebindable) — after a
    // rebind, left-click on blank canvas no longer pans; with a hold-combo key bound
    // the button drag is disabled entirely (the combo is the only trigger).
    if (btn == EditorKeys.panMouseButton() && !EditorKeys.panKeyBound()) {
        panning=true; panLastX=(float)mx; panLastY=(float)my;
    }
        return false;
    }

    /** 6f 拆出：原 mouseClicked 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f）。
     *  6f extraction: a verbatim inline block of the former mouseClicked. */
    private boolean tryWirePinClick(double mx, double my, boolean panOnlyClick) {
    // BUS_IN edit area output pins — spatial-index aware for occlusion
    // （重绑平移键：跳过引脚连线拖动 / rebound pan button: skip pin wire drags）
    var pinCandidates = spatialIndex.queryPoint(s2cX(mx), s2cY(my));
    if (panOnlyClick) pinCandidates.clear();
    pinCandidates.sort(GraphHitTester::compareHitOrder);
    for (var node : pinCandidates) {
        if (node.type != NodeType.BUS_IN || !expandedNodeIds.contains(node.id) || node.signalBands == null) continue;
        float sx = c2sX(node.x), sy = c2sY(node.y);
        int nw = io.github.y15173334444.create_schematic_compute.client.editor.NodeRenderer.nw(node);
        for (int i = 0; i < node.signalBands.size(); i++) {
            float py = sy + EditAreaGeometry.bandPinY(node, i, zoom) * zoom;
            float pinCenterX = sx + (nw - 12) * zoom; // EditPanel 引脚绘于 px+pw-12=128 (EditPanel pin drawn at px+pw-12)
            if (Math.abs(mx - pinCenterX) < 8 && Math.abs(my - py) < PH * zoom / 2f + 2) {
                draggingWire = true; wireFromNode = node.id; wireFromPin = i;
                wireEndX = s2cX(mx); wireEndY = s2cY(my); return true;
            }
        }
    }
    // Wire drag — node body output pins, z-order aware
    for (var node : pinCandidates) {
        // 渲染器不绘制 SPEED_CTRL/DEBUG_PROBE 的输出引脚,命中检测必须一致——否则出现可拖连线的隐形引脚
        // The renderer draws no output pins for SPEED_CTRL/DEBUG_PROBE — hit testing must match,
        // otherwise an invisible pin could start a wire drag
        if (node.type == NodeType.SPEED_CTRL || node.type == NodeType.DEBUG_PROBE) continue;
        float sx = c2sX(node.x), sy = c2sY(node.y);
        int nw = io.github.y15173334444.create_schematic_compute.client.editor.NodeRenderer.nw(node);
        for (int i = 0; i < node.outputs(); i++) {
            float py = sy + HH * zoom + PH * zoom * (node.functionalInputs() + i) + PH * zoom / 2f;
            if (Math.abs(mx - (sx + nw * zoom)) < 8 && Math.abs(my - py) < PH * zoom / 2f + 2) {
                draggingWire = true; wireFromNode = node.id; wireFromPin = i;
                wireEndX = s2cX(mx); wireEndY = s2cY(my); return true;
            }
        }
    }
        return false;
    }

    /** 6f 拆出：原 mouseClicked 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f）。
     *  6f extraction: a verbatim inline block of the former mouseClicked. */
    private boolean tryTabInteractions(double mx, double my, int btn, boolean panOnlyClick, NodeGraph graph) {    // TAB+左键 → 多选 / 框选，连线删除已并入统一序列引擎的鼠标步 (TAB+left-click → multi-select / box-select; wire delete moved into the unified sequence engine's mouse step — DELETE_WIRE's Tab → left-click)
    if (tabHeld && !panOnlyClick && btn == 0) {
        var hit = hits.hitNode(mx, my);
        if (hit != null && selectedNodes.contains(hit)) {
            multiDragging = true; multiClickedNode = hit; multiDragOrigins.clear();
            multiCenterX = 0; multiCenterY = 0;
            for (var sn : selectedNodes) { multiCenterX += sn.x; multiCenterY += sn.y; }
            multiCenterX /= selectedNodes.size(); multiCenterY /= selectedNodes.size();
            for (var sn : selectedNodes) multiDragOrigins.put(sn, new float[]{sn.x, sn.y});
            dragOffX = s2cX(mx) - multiCenterX; dragOffY = s2cY(my) - multiCenterY;
            return true;
        }
        if (hit != null) { selectedNodes.add(hit); selectedNode = hit; return true; }
        boxSelecting = true; boxSX = boxEX = (float)mx; boxSY = boxEY = (float)my;
        return true;
    }
        return false;
    }

    /** 6f 拆出：原 mouseClicked 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f）。
     *  6f extraction: a verbatim inline block of the former mouseClicked. */
    private void cancelKeyboardBinding(double mx, double my, int btn) {
    // KEYBOARD 绑定监听中 → 点击任何地方取消绑定（点击绑定区域本身除外，那里由 edit 区处理） (KEYBOARD binding active → click anywhere to cancel, except on the binding area itself handled by edit panel)
    if (btn == 0 && !nodeEditStatesById.isEmpty()) {
        boolean anyListening = false;
        for (var st : nodeEditStatesById.values()) if (st.listeningForKey) { anyListening = true; break; }
        if (anyListening) {
            // 检查是否点击了 KEYBOARD 编辑区域的内联范围 (Check if click is within KEYBOARD's inline edit area)
            // 如果不是，取消所有监听 (If not, cancel all listening)
            for (var en : getGraph().nodes) {
                if (!expandedNodeIds.contains(en.id)) continue;
                var st = nodeEditStatesById.get(en.id);
                if (st == null || !st.listeningForKey) continue;
                float nsx = ScreenTransform.nodeX(this::c2sX, en), nsy = ScreenTransform.nodeY(this::c2sY, en);
                int lmx = (int)((mx - nsx) / zoom), lmy = (int)((my - nsy) / zoom);
                int editLocalY = (int)(HH + PH*(en.functionalInputs() + en.outputs()) + 4/zoom);
                int kbLocalY = EditAreaGeometry.rowY(editLocalY, 0);
                if (!(lmx >= 4 && lmx <= NW && lmy >= kbLocalY && lmy <= kbLocalY + 18)) {
                    st.listeningForKey = false;
                }
            }
        }
    }
    }

    /** 6f 拆出：原 mouseClicked 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f）。
     *  6f extraction: a verbatim inline block of the former mouseClicked. */
    boolean tryAddMenuClick(double mx, double my, int btn, NodeGraph graph) {
    // 归属判定单源：浮动菜单照旧吞掉外部点击（点击外部 = 关菜单）；钉住菜单只吃
    // **面板内**点击——面板外是画布，拖动/框选必须还回去（此前 isNodesOpen 对所有
    // 左键返回 true，节点库一开画布就拖不动）。
    // Ownership in one place: the floating menu still absorbs outside clicks (outside =
    // close); the pinned menu only owns **in-panel** clicks — outside is canvas, so drags
    // and box-select must fall through (previously isNodesOpen consumed every left click,
    // freezing the canvas whenever the library was open).
    if (!NodeAddMenu.menuOwnsClick(showMenu, sidebar.isNodesOpen(), renderer.isMenuHit(mx, my), btn)) return false;
    if((showMenu || sidebar.isNodesOpen())&&btn==0){
        // 菜单滚动条拖拽优先（参考书签UI实现）/ menu scrollbar drag first (matching bookmark UI pattern)
        if (renderer.menuHasScrollbar()) {
            int[] track = renderer.menuScrollbarTrack();
            int[] thumb = renderer.menuScrollbarThumb();
            int maxOff = renderer.menuMaxScrollOff();
            if (mx >= track[0] && mx <= track[0] + track[2] && my >= track[1] && my <= track[1] + track[3]) {
                if (my < thumb[0]) { renderer.setMenuScrollOff(renderer.menuScrollOff() - 3 * 14); return true; }
                else if (my > thumb[0] + thumb[1]) { renderer.setMenuScrollOff(renderer.menuScrollOff() + 3 * 14); return true; }
                else { scrollingMenu = true; menuScrollDragStartY = (float)my; menuScrollDragStartOff = (int)renderer.menuScrollOff(); return true; }
            }
        }
        if(renderer.handleCategoryClick((int)mx, (int)my)) return true;
        // 预览磁贴：按下只**起拖**（≥3px 才出虚影，松手才建点——阈值/落点/动画全在
        // NodeLibraryDrag）。旧「按下即建点」改成松手提交，拖动与点击共用一条释放路径。
        // Preview tiles: the press only **arms the drag** (the ghost appears past 3px, the
        // node is created on release — threshold/drop/animation live in NodeLibraryDrag).
        // The old "create on press" became create-on-release, shared by drag and click.
        var libHit = renderer.hitNodeLibrary(mx, my);
        if (libHit != null) {
            nodeLibDrag.press(libHit, mx, my);
            return true;
        }
        // 面板空白处：关闭浮动菜单（钉住菜单保持展开）。 Empty panel space: close the
        // floating menu (a pinned menu stays open).
        showMenu=false;return true;}
        return false;
    }

    /** 节点库点击（未拖出）：旧落位——钉住菜单落可见画布中心（菜单体占着右侧），
     *  浮动菜单落点击点。 / Library click (no drag): the old placement — the pinned menu
     *  drops at the visible canvas centre (the menu owns the right side), the floating
     *  menu at the click point. */
    boolean addNodeFromLibraryClick(NodeType type, String customId, float previewZoom, double mx, double my) {
        double px = mx, py = my;
        if (!showMenu && sidebar.isNodesOpen()) { var a = sidebar.canvasAim(); px = a[0]; py = a[1]; }
        // 点击建点没有抓取点 → 轴心 = 节点原点（从左上角长大，落位点即旧语义）。
        // A click-add has no grabbed point → pivot = the node origin (grows from the
        // top-left; the landing point keeps the old semantics).
        return addNodeAtScreen(type, customId, px, py, previewZoom, 0f, 0f);
    }

    /** 中断进行中的节点库拖动（面板收起 / Esc / 换图）。 / Abort an in-flight library drag
     *  (panel close / Esc / graph swap). */
    void cancelNodeLibraryDrag() { nodeLibDrag.cancel(); }

    /** 节点库拖放：screenX/Y = 虚影左上角（与磁贴预览同尺寸的落点）。
     *  Library drop: screenX/Y = the ghost's top-left (the drop point at tile-preview size). */
    boolean addNodeFromLibraryAt(NodeType type, String customId, double screenX, double screenY,
                                 float previewZoom, float grabLocalX, float grabLocalY) {
        return addNodeAtScreen(type, customId, screenX, screenY, previewZoom, grabLocalX, grabLocalY);
    }

    /** 节点库建点唯一落点（点击/拖放共用）：上限守卫 + 本地建点 + 同步 op + 落点动画。
     *  The one library-add landing (click and drop share it): limit guard + local add +
     *  sync op + the drop animation. */
    private boolean addNodeAtScreen(NodeType type, String customId, double screenX, double screenY,
                                    float previewZoom, float grabLocalX, float grabLocalY) {
        if (type == null) return false;
        var graph = getGraph();
        if(graph.nodes.size()>=MAX_NODES){
            cycleWarning=I18n.get("gui.create_schematic_compute.node_limit");
            showMenu=false;
            return false;
        }
        // CUSTOM（公开 API 波 1 批 C）：菜单展开出的注册 id 经磁贴命中落进建点 op
        // （customNodeId 位）—— 本地 addNode 用带 id 重载（params 尺寸来自 schema），
        // 服务端准入门按注册表校验。
        // CUSTOM (wave 1 batch C): the registry id the tile hit carries lands in the add
        // op's customNodeId slot — the local addNode uses the id-carrying overload
        // (params size from the schema) and the server admission gate validates against
        // the registry.
        var added = customId != null
            ? graph.addNode(type, customId, s2cX(screenX), s2cY(screenY))
            : graph.addNode(type, s2cX(screenX), s2cY(screenY));
        // 落点动画：真实节点从预览尺寸放大到画布尺寸（首帧与拖动虚影同屏尺寸）。
        // Drop animation: the real node scales from the preview size to the canvas size
        // (frame 0 matches the drag ghost's on-screen size).
        nodeLibDrag.beginSpawn(added, previewZoom > 0f ? previewZoom : 0.6f, zoom, grabLocalX, grabLocalY);
        rebuildParentCacheIfInSubGraph(); // rebuild parent ENCAP pin mapping
        var addOp = customId != null
            ? io.github.y15173334444.create_schematic_compute.graph.GraphOp.addNodeRequest(
                host.getBlockPos(), ownerNodeId(), added.id,
                type, customId, s2cX(screenX), s2cY(screenY), host.getPlayerUUID())
            : io.github.y15173334444.create_schematic_compute.graph.GraphOp.addNodeRequest(
                host.getBlockPos(), ownerNodeId(), added.id,
                type, s2cX(screenX), s2cY(screenY), host.getPlayerUUID());
        sendOp(addOp);
        recordOp(addOp, 0, 0, 0, null);
        showMenu=false;
        return true;
    }

    /** 6f 拆出：原 mouseClicked 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f）。
     *  6f extraction: a verbatim inline block of the former mouseClicked. */
    private boolean tryChromeClick(double mx, double my, int btn, NodeGraph graph) {
    if(btn==0){
        // 工具栏按钮（子图模式下隐藏） (Toolbar buttons, hidden in sub-graph mode)
        if (!isInSubGraph()) {
            int btnY = NodeRenderer.toolbarBtnY(host.canvasHeight());
            if(mx>=4&&mx<=22&&my>=btnY&&my<=btnY+18){host.asScreen().onClose();return true;}
            if(mx>=26&&mx<=78&&my>=btnY&&my<=btnY+18){recompile(graph);return true;}
            if(mx>=82&&mx<=130&&my>=btnY&&my<=btnY+18){
                boolean ws=!host.isRunning();
                if(ws && graph.hasCycles()){cycleWarning=I18n.get("gui.create_schematic_compute.cycle_detected");return true;}
                cycleWarning=null;
                host.toggleRunning(ws);
                return true;
            }
            // 网格吸附 / 封装导入导出 / 书签角标 / 工具栏位置 四处命中已迁往右缘侧边栏
            // (grid-snap / encap IO / bookmark corner / toolbar-position hits moved to the sidebar)
        }
    }
        return false;
    }

    /** 6f 拆出：原 mouseClicked 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f）。
     *  6f extraction: a verbatim inline block of the former mouseClicked. */
    void commitFocusedEnterActions() {
    // 失焦提交：enterActions（频段 EditBox 等通过 enterActions 注册的控件） (Focus-lost commit via enterActions for band EditBoxes etc. registered via enterActions)
    boolean committed = false;
    for (var e : enterActions.entrySet()) {
        if (e.getKey().isFocused()) { e.getValue().run(); committed = true; break; }
    }
    if (committed) markDirty();
    }

    /** 6f 拆出：原 mouseClicked 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f）。
     *  6f extraction: a verbatim inline block of the former mouseClicked. */
    /** 图名框交出焦点（离开「方块」板块 / 点击画布时）。
     *  Drop the name-box focus (leaving the "Block" section / clicking the canvas). */
    void unfocusNameEdit() {
        if (topBarNameEdit != null) topBarNameEdit.setFocused(false);
    }

    /** 侧边栏钉住的节点库渲染入口（锚点由 GraphSidebar 给出；visualDx = 弹出动画的本帧
     *  平移量，在菜单屏幕钳制之后施加）。
     *  Render entry for the sidebar-pinned node library (anchor supplied by GraphSidebar;
     *  visualDx = this frame's pop-animation offset, applied after the menu's screen clamp). */
    void renderPinnedNodeMenu(GuiGraphics g, float ax, float ay, int mx, int my, float visualDx) {
        // 只有侧栏钉住的节点库用预览磁贴；浮动添加菜单保持紧凑文字列表。
        // Only the pinned sidebar library uses preview tiles; the floating add menu keeps
        // the compact text list.
        selectedMenuType = renderer.renderAddNodeMenu(g, ax, ay, mx, my, nodeFilter, visualDx, true);
    }

    /** 侧边栏「方块」板块的点击：子图 = 返回按钮；主图 = 图名框。返回 true 表示已消费。
     *  Click handling for the sidebar "Block" section: sub-graph = Back button;
     *  main graph = the name box. Returns true if consumed. */
    boolean clickGraphPanelBody(double mx, double my, int btn) {
        if (isInSubGraph()) {
            int[] r = sidebar.backRect();
            if (btn == 0 && mx >= r[0] && mx <= r[0] + r[2] && my >= r[1] && my <= r[1] + r[3]) {
                returnToMainGraph();
            }
            return true;
        }
        if (topBarNameEdit == null) return false;
        int[] r = sidebar.nameRowRect();
        if (mx >= r[0] && mx <= r[0] + r[2] && my >= r[1] && my <= r[1] + r[3]) {
            for (var st : nodeEditStatesById.values()) for (var f : st.fields) f.setFocused(false);
            // 方块名被他人软锁时不夺取焦点（renderGraphPanelBody 的强制只读也会在下一帧交出焦点，
            // 这里直接不进入，避免一帧闪烁）。
            // While the name is soft-locked by someone else, don't steal focus here (the
            // read-only enforcement in renderGraphPanelBody would drop it next frame anyway).
            if (!presence.isGraphNameLocked()) {
                topBarNameEdit.setFocused(true);
                topBarNameEdit.mouseClicked(mx, my, btn);
            }
            return true;
        }
        return false;
    }

    // commitBusBox / releaseOldBusName / clearBusNode / reevaluateBusConflicts / syncBusBands
    // 已拆至 GraphBusEditor（docs/gui-decomposition-plan.md 步骤 6d），调用点经 bus.* 转发。
    // Split into GraphBusEditor (step 6d); call sites go through bus.*.
    // 原 reevaluateBusConflictsForBus 公共委托已随 issue #12 删除：频段同步包不再参与冲突判定
    //（冲突状态改由服务端权威值随图同步；客户端只合并可本地证明的「同图重名」）。
    // The reevaluateBusConflictsForBus delegate was removed with issue #12: a band-sync packet no
    // longer takes part in conflict evaluation (the state now comes from the authoritative
    // server value synced with the graph; the client only merges locally provable duplicate names).

    /** 子类可重写定义哪些节点左键打开编辑面板 (Override to define which nodes open edit panel on left-click) */

    /** 失焦所有编辑控件，并关闭不属于当前选中节点的热栏弹窗（选中态与控件态联动复位）。
     *  (Blur all edit controls and close hotbar popups for nodes no longer selected.) */
    private void syncEditStateToSelection() {
        GraphNode sel = selectedNode;
        for (int nid : nodeEditStatesById.keySet()) {
            var st = nodeEditStatesById.get(nid);
            if (st == null) continue;
            boolean keepFocus = (sel != null && nid == sel.id);
            if (!keepFocus) {
                for (var f : st.fields) f.setFocused(false);
                st.freqSlotSelected = -1;
            }
        }
        if (popups.hotbarNode != null && (sel == null || popups.hotbarNode.id != sel.id)) {
            popups.hotbarNode = null;
        }
    }

    /** 子类可重写定义哪些节点左键打开编辑面板 (Override to define which nodes open edit panel on left-click) */
    protected boolean shouldOpenPanel(GraphNode node) {
        if (node.isPlaceholder()) return false;
        return node.type.paramNames.length > 0 || node.type == NodeType.REDSTONE_IN
            || node.type == NodeType.REDSTONE_OUT || node.type == NodeType.PRIVATE_IN
            || node.type == NodeType.PRIVATE_OUT || node.type == NodeType.BUS_IN || node.type == NodeType.BUS_OUT || node.type == NodeType.PID_POWER
            || node.type == NodeType.FORMULA || node.type == NodeType.KEYBOARD
            || node.type == NodeType.GAMEPAD_BUTTON
            || node.type == NodeType.TEXT || node.type == NodeType.IMAGE
            || node.type == NodeType.IMAGE_SEQUENCE || node.type == NodeType.DATA
            || node.type == NodeType.ENCAPSULATION || node.type == NodeType.ENCAP_INPUT
            || node.type == NodeType.ENCAP_OUTPUT || node.type == NodeType.COMMENT
            // 公开 API 自绘套件：自定义节点的编辑区（schema 控件）随展开打开。
            // The public-API kit: a custom node's edit area (schema controls) opens with
            // the expansion.
            || node.type == NodeType.CUSTOM;
    }

    /** 关屏后可能收不到松手事件。只提交已在图上发生的修改，取消尚未落点的建点与连线。
     *  Closing can swallow the release. Commit changes already made on the graph and cancel undropped nodes and wires. */
    void commitPendingDragsForClose() {
        cancelNodeLibraryDrag();
        draggingWire = boxSelecting = false;
        wireFromNode = wireFromPin = -1;
        if (!finishControlDrags(getGraph()) && !finishMultiDrag(0)) finishNodeDrop(0);
    }

    /** 普通松手与关屏共用控件和注释缩放的收尾，返回值表示是否完成了注释缩放。
     *  Share control and resize commits between release and close. Return true if a comment resize ended. */
    private boolean finishControlDrags(NodeGraph graph) {
        editBoxDragNodeId = customScrollDragNodeId = -1;
        finishCustomWidgetDrag(graph);
        chart.finishCtrlPointDrag(graph);
        chart.finishXMarkerDrag(graph);
        return commentOps.finishCommentResize();
    }

    /** 处理鼠标释放——完成拖拽、连线、框选等操作，发送同步 op 并记录撤销。
     *  Handle mouse release — finalize drag, wiring, box-select, send sync ops and record undo.
     *  @param mx 鼠标 X（屏幕坐标）/ mouse X (screen coords)
     *  @param my 鼠标 Y（屏幕坐标）/ mouse Y (screen coords)
     *  @param btn 鼠标按键 / mouse button */
    public void mouseReleased(double mx, double my, int btn) {
        lastMouseX = mx; lastMouseY = my;
        if (colorPicker.isVisible()) { colorPicker.mouseReleased(mx, my, btn); return; }
        // 节点库拖动/点击收尾（按下在预览磁贴上；松手才建点或取消）。
        // Node-library drag/click finish (armed on a preview tile; release creates or cancels).
        if (nodeLibDrag.release(mx, my, btn)) return;
        var graph = getGraph();
        if (finishControlDrags(graph)) return;
        // Scrollbar drag release
        if (scrollingMenu) { scrollingMenu = false; return; }
        if (viewBookmarks.handleRelease(my)) return;
        if (commentOps.scrollingComment != null) {
            commentOps.scrollingComment = null;
            return;
        }
        // 侧栏设置页的滑块/预览转轨收尾（页在消费时吞本次释放）。
        // The sidebar page's slider/orbit drag end (consumed while a page owns the drag).
        if (sidebar.pageRelease(mx, my, btn)) return;
        // 「文件」面板滚动条拖拽收尾（拖拽中吞本次释放，沿旧导入滚动条口径）。
        // The Files-panel scrollbar drag finish (a dragging release is consumed, the old
        // import-scrollbar discipline).
        if (sidebar.filesDragEnd()) return;
        if (finishMultiDrag(btn)) return;
        if (finishBoxSelect(btn, graph)) return;
        finishWireDrop(mx, my, btn);
        finishNodeDrop(btn);
        // 平移键松开 → 结束平移（按键可能被重绑，查表而非写死左键）。按住组合键启动的
        // 平移不受鼠标释放影响（panByKey 区分，松键才结束）。
        // Pan button released → stop panning (rebindable; look it up, don't hardcode).
        // A pan started by the hold-combo key is untouched by mouse releases (panByKey
        // tells the routes apart; only the key release ends it).
        if(btn == EditorKeys.panMouseButton()&&panning&&!panByKey)panning=false;
    }

    /** 6f 后半拆出：原 mouseReleased 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f 后半）。
     *  6f second-half extraction: a verbatim inline block of the former mouseReleased. */
    private boolean finishMultiDrag(int btn) {
        if (btn != 0 || !multiDragging) return false;
        multiDragging = false; markDirty();
        // If nodes actually moved, send MOVE ops and record undo for all dragged nodes
        // 如果节点确实移动了，为所有拖拽节点发送 MOVE op 并记录撤销
        boolean anyMoved = false;
        for (var sn : selectedNodes) {
            float[] orig = multiDragOrigins.get(sn);
            if (orig != null && (Math.abs(sn.x - orig[0]) >= 2 || Math.abs(sn.y - orig[1]) >= 2)) {
                anyMoved = true; break;
            }
        }
        if (anyMoved) {
            beginUndoBatch();
            for (var sn : selectedNodes) {
                float[] orig = multiDragOrigins.get(sn);
                if (orig == null) continue;
                var mop = io.github.y15173334444.create_schematic_compute.graph.GraphOp.moveNode(
                    host.getBlockPos(), ownerNodeId(), sn.id, sn.x, sn.y, host.getPlayerUUID());
                sendOp(mop);
                recordOp(mop, orig[0], orig[1], 0, null);
            }
            endUndoBatch();
        } else if (multiClickedNode != null) {
            // Barely moved → deselect / 微移 → 去选
            float[] orig = multiDragOrigins.get(multiClickedNode);
            if (orig != null && Math.abs(multiClickedNode.x - orig[0]) < 2
                && Math.abs(multiClickedNode.y - orig[1]) < 2) {
                selectedNodes.remove(multiClickedNode);
                selectedNode = selectedNodes.isEmpty() ? null : selectedNodes.iterator().next();
            }
        }
        multiClickedNode = null;
        multiDragOrigins.clear();
        return true;
    }

    /** 6f 后半拆出：原 mouseReleased 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f 后半）。
     *  6f second-half extraction: a verbatim inline block of the former mouseReleased. */
    private boolean finishBoxSelect(int btn, NodeGraph graph) {
        if (btn != 0 || !boxSelecting) return false;
        boxSelecting=false;
        if (!tabHeld) selectedNodes.clear();
        float x1 = Math.min(boxSX, boxEX), x2 = Math.max(boxSX, boxEX);
        float y1 = Math.min(boxSY, boxEY), y2 = Math.max(boxSY, boxEY);
        for(var n : graph.nodes) {
            float nx = c2sX(n.x), ny = c2sY(n.y);
            float nw = NW*zoom, nh = (HH+PH*(n.functionalInputs() + n.outputs()))*zoom+4;
            if(nx < x2 && nx+nw > x1 && ny < y2 && ny+nh > y1) {
                // TAB按住时框选切换选中状态 (TAB held: box-select toggles selection)
                if (tabHeld && selectedNodes.contains(n)) selectedNodes.remove(n);
                else selectedNodes.add(n);
            }
        }
        if(!selectedNodes.isEmpty()) selectedNode = selectedNodes.iterator().next();
        else selectedNode = null;
        syncEditStateToSelection(); // 框选结束后同步控件状态，清掉未选中节点的残留聚焦/高亮
        return true;
    }

    /** 6f 后半拆出：原 mouseReleased 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f 后半）。
     *  连线落定：三阶段最近引脚命中 + 乐观本地建线 + 参数引脚编辑区刷新。
     *  6f second-half extraction: a verbatim inline block of the former mouseReleased.
     *  The wire drop: three-phase nearest-pin hit + optimistic local connection +
     *  the param-pin edit-area refresh. */
    private void finishWireDrop(double mx, double my, int btn) {
        if(btn!=0||!draggingWire) return;
        var graph = getGraph();
        // 找最近的输入引脚（只连一个，避免多个引脚全连上） (Find nearest input pin; connect only one to avoid all pins connecting)
        int bestNodeId=-1, bestPin=-1;
        float bestDist=Float.MAX_VALUE;
        float xTol=20;
        // 第一阶段：节点主体上的功能引脚 (Phase 1: functional pins on node bodies)
        for(var node:graph.nodes){
            float sx=c2sX(node.x), sy=c2sY(node.y);
            for(int i=0;i<node.functionalInputs();i++){
                float py=sy+HH*zoom+PH*zoom*i+PH*zoom/2f;
                float dx=(float)Math.abs(mx-sx), dy=(float)Math.abs(my-py);
                if(dx<xTol&&dy<PH*zoom/2f+2&&wireFromNode!=node.id){
                    float dist=dx+dy;
                    if(dist<bestDist){bestDist=dist;bestNodeId=node.id;bestPin=i;}
                }
            }
        }
        // 第二阶段：编辑区内的参数引脚（展开的节点） (Phase 2: param pins in edit area of expanded nodes)
        for (int nid : expandedNodeIds) {
            var n = graph.findNode(nid);
            if (n == null || n.type.editableParamCount() == 0) continue;
            var st = nodeEditStatesById.get(nid);
            if (st == null) continue;
            float sx = ScreenTransform.nodeX(this::c2sX, n), sy = ScreenTransform.nodeY(this::c2sY, n);
            for (int fi = 0; fi < st.fields.size() && fi < st.fieldParamIndices.size(); fi++) {
                int pinIdx = n.paramPinIndex(st.fieldParamIndices.get(fi));
                if (getGraph().hasInputConnection(nid, pinIdx)) continue;
                float py = sy + EditAreaGeometry.paramPinY(n, fi, zoom) * zoom;
                float px = sx + EditAreaGeometry.paramPinX() * zoom;
                float dx = (float)Math.abs(mx - px), dy = (float)Math.abs(my - py);
                if (dx < 16*zoom && dy < 10*zoom && wireFromNode != nid) {
                    float dist = dx + dy;
                    if (dist < bestDist) { bestDist = dist; bestNodeId = nid; bestPin = pinIdx; }
                }
            }
        }
        // BUS_OUT 编辑区输入引脚 (BUS_OUT edit-area input pins)
        if(bestNodeId<0){for(int nid:expandedNodeIds){var n=graph.findNode(nid);if(n==null||n.type!=NodeType.BUS_OUT||n.signalBands==null)continue;float sx=c2sX(n.x),sy2=c2sY(n.y);for(int bi=0;bi<n.signalBands.size();bi++){float py2=sy2+EditAreaGeometry.bandPinY(n,bi,zoom)*zoom;float px2=sx+10*zoom;float dx2=(float)Math.abs(mx-px2),dy2=(float)Math.abs(my-py2);if(dx2<16*zoom&&dy2<10*zoom&&wireFromNode!=nid){float dist2=dx2+dy2;if(dist2<bestDist){bestDist=dist2;bestNodeId=nid;bestPin=bi;}}}}}
        if(bestNodeId>=0){
            // 全切换语义（连接即声明）：目标是 BUS_OUT 频段脚时——① 已占用先摘旧线（替换）；
            // ② 声明切成对端类型（SET_PIN_TYPE 先于 ADD_CONN——addConnection 的声明类型
            // 严格相等门只认已声明类型，声明先行线才接得上，旧「先切类型再接线」手动步骤
            // 与错类型静默拒绝一并消失）；③ 落线。op 序列 REMOVE_CONN → SET_PIN_TYPE →
            // ADD_CONN，远端按序应用即收敛。
            // Full-switch semantics (connect declares): for a BUS_OUT band-pin target —
            // (1) remove any existing wire first (replace); (2) declare the slot from the
            // peer's type (SET_PIN_TYPE lands before ADD_CONN — addConnection's strict
            // declared-type gate only admits declared types, so the declaration must lead;
            // this retires both the "chip-cycle first, then wire" step and the silent
            // refusal on type mismatch); (3) land the wire. The op sequence is
            // REMOVE_CONN → SET_PIN_TYPE → ADD_CONN, converging when applied in order.
            // 失效线由图在接入成功时替换。不要提前剪线或改频道声明。
            // The graph replaces inactive wires only on success. Never cut or redeclare them up front.
            boolean replacesInactive = graph.hasInactiveInput(bestNodeId, bestPin);
            if (replacesInactive && graph.wouldCreateCycle(wireFromNode, bestNodeId)) {
                draggingWire = false;
                return;
            }
            if (!replacesInactive) {
                editArea.replaceOccupiedBandTarget(wireFromNode, wireFromPin, bestNodeId, bestPin);
                editArea.maybeAutoDeclareBandType(wireFromNode, wireFromPin, bestNodeId, bestPin);
            }
            var before = history.beforeWireChange(bestNodeId);
            if (!graph.addConnection(wireFromNode, wireFromPin, bestNodeId, bestPin)) {
                draggingWire = false;
                return;
            }
            // 记下创建时的稳定 pinId，撤销删除/重做接回时按 pinId 解析。
            // Capture the stable pinIds at creation so undo/redo rewire by pinId.
            var fromN = graph.findNode(wireFromNode);
            var toN = graph.findNode(bestNodeId);
            String fPid = fromN != null ? fromN.outputPinId(wireFromPin) : null;
            String tPid = toN != null ? toN.inputPinId(bestPin) : null;
            var connOp = io.github.y15173334444.create_schematic_compute.graph.GraphOp.addConn(
                host.getBlockPos(), ownerNodeId(), wireFromNode, wireFromPin, bestNodeId, bestPin,
                fPid, tPid, host.getPlayerUUID());
            sendOp(connOp);
            history.recordWireChange(before, connOp, replacesInactive);
            // 参数引脚连线后刷新编辑区（隐藏对应输入框） (Refresh edit area after param pin connection, hiding the corresponding input box)
            var targetNode = graph.findNode(bestNodeId);
            if (targetNode != null && bestPin >= targetNode.type.inputs) {
                nodeEditStatesById.remove(bestNodeId);
                var newSt = createEditState(targetNode);
                nodeEditStatesById.put(bestNodeId, newSt);
            }
        }
        draggingWire=false;
    }

    /** 6f 后半拆出：原 mouseReleased 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f 后半）。
     *  节点落定：drop-insert Z 序 + 框内/被撞开节点同步 + MOVE op 与撤销记录。
     *  6f second-half extraction: a verbatim inline block of the former mouseReleased.
     *  The node drop: drop-insert z-order, contained/pushed-aside sync, MOVE ops and undo. */
    private void finishNodeDrop(int btn) {
        if(btn!=0||draggingNode==null) return;
        // Drop-insert: find max sortB among all overlapping nodes and slot above them
        GraphNode below = findNodeBelow(draggingNode);
        if (below != null) {
            draggingNode.sortB = below.sortB + 1;
        } else {
            draggingNode.sortB = 0;
        }
        if (draggingNode.sortB >= Integer.MAX_VALUE - 100) {
            renormalizeSortB(getGraph());
        }
        // Restore contained nodes' sortB, ensuring they stay above the outer
        // comment (outer must have the lowest B so nested renders on top)
        for (var e : preDragSortBs.entrySet()) e.getKey().sortB = e.getValue();
        if (!preDragSortBs.isEmpty()) {
            int outerB = draggingNode.sortB;
            // Find the minimum sortB among contained — if any are <= outerB,
            // shift them all up so outer remains the lowest
            int minContained = Integer.MAX_VALUE;
            for (int v : preDragSortBs.values())
                if (v < minContained) minContained = v;
            if (minContained <= outerB) {
                int shift = outerB - minContained + 1;
                for (var e : preDragSortBs.entrySet())
                    e.getKey().sortB = e.getValue() + shift;
            }
        }
        // Send MOVE ops for comment-contained nodes (moved locally by moveContainedNodes)
        // + record for undo so Ctrl+Z moves them back together with the comment
        // 发送框内节点的 MOVE op + 记录用于撤销，使 Ctrl+Z 同时回退内部节点
        if (draggingNode.type == io.github.y15173334444.create_schematic_compute.graph.NodeType.COMMENT) {
            for (var cn : preDragSortBs.keySet()) {
                var op = io.github.y15173334444.create_schematic_compute.graph.GraphOp.moveNode(
                    host.getBlockPos(), ownerNodeId(), cn.id, cn.x, cn.y, host.getPlayerUUID());
                sendOp(op);
                float[] orig = containedOrigins.get(cn.id);
                if (orig != null) recordOp(op, orig[0], orig[1], 0, null);
            }
        }
        containedOrigins.clear();
        // Send final MOVE ops for pushed-aside nodes (sync only, no undo).
        // Pushed nodes stay at their new positions on Ctrl+Z — this is by design:
        // if a pushed node was soft-locked by another player, undoing it would be confusing.
        // 发送被撞开节点的最终 MOVE op（仅同步，不入撤销栈）。
        // 被撞开节点不随 Ctrl+Z 归位 —— 设计如此：若被其他玩家软锁，撤回会令人困惑。
        if (draggingNode.type == io.github.y15173334444.create_schematic_compute.graph.NodeType.COMMENT) {
            for (var pn : pushedDragNodes) {
                sendOp(io.github.y15173334444.create_schematic_compute.graph.GraphOp.moveNode(
                    host.getBlockPos(), ownerNodeId(), pn.id, pn.x, pn.y, host.getPlayerUUID()));
            }
        }
        pushedDragNodes.clear();
        pushOrigins.clear();
        containedOrigins.clear();
        preDragSortBs.clear();
        markDirty();
        // Sync Z-order to other editors
        sendOp(GraphOp.setZOrder(host.getBlockPos(), ownerNodeId(), draggingNode.id,
            draggingNode.sortB, host.getPlayerUUID()));
        // Send MOVE op to server (collaboration)
        var moved = draggingNode;
        var moveOp = io.github.y15173334444.create_schematic_compute.graph.GraphOp.moveNode(
            host.getBlockPos(), ownerNodeId(), moved.id, moved.x, moved.y, host.getPlayerUUID());
        sendOp(moveOp);
        recordOp(moveOp, preDragX, preDragY, 0, null);
        if (selectedNodes.size() > 1) {
            for (var sn : selectedNodes) {
                if (sn != moved) {
                    var mop = io.github.y15173334444.create_schematic_compute.graph.GraphOp.moveNode(
                        host.getBlockPos(), ownerNodeId(), sn.id, sn.x, sn.y, host.getPlayerUUID());
                    sendOp(mop);
                    var rec = preDragPositions.get(sn.id);
                    float oldX = rec != null ? rec[0] : preDragX;
                    float oldY = rec != null ? rec[1] : preDragY;
                    recordOp(mop, oldX, oldY, 0, null);
                }
            }
        }
        if (moved.type == io.github.y15173334444.create_schematic_compute.graph.NodeType.COMMENT)
            endUndoBatch(); // close the batch started at drag begin
        rebuildParentCacheIfInSubGraph(); // rebuild parent ENCAP pin mapping after drag
        draggingNode=null;
    }

    // ── DEBUG_SIGNAL_GEN 控制点辅助方法 ──
    // Control point helper methods for DEBUG_SIGNAL_GEN

    /** 处理鼠标移动——更新拖拽中的节点/注释位置，处理滚动条拖拽，发送在线状态。
     *  Handle mouse move — update node/comment position during drag, handle scrollbar drags, send presence.
     *  @param mx 鼠标 X（屏幕坐标）/ mouse X (screen coords)
     *  @param my 鼠标 Y（屏幕坐标）/ mouse Y (screen coords) */
    public void mouseMoved(double mx, double my) {
        lastMouseX = mx; lastMouseY = my;
        // Comment resize
        if (commentOps.handleCommentResize(mx, my)) return;
        // 书签拖拽排序 / bookmark drag reorder（已拆至 GraphViewBookmarks / split into GraphViewBookmarks）
        if (viewBookmarks.handleDragReorder(my)) return;
        // 菜单滚动条拖拽 / menu scrollbar drag
        if (handleMenuScrollbarDrag(my)) return;
        // 书签滚动条拖拽 / bookmark scrollbar drag
        if (viewBookmarks.handleScrollbarDrag(my)) return;
        if (commentOps.handleCommentScrollbarDrag(my)) return;
        // Import dialog scrollbar drag
        if (sidebar.filesDragTo(my)) return;
        // Comment parent-move
        if (commentOps.handleCommentParentMove(mx, my)) return;
        // Drag-select in expanded FORMULA/COMMENT EditBox
        if (handleEditBoxDragSelect(mx, my)) return;
        if(boxSelecting){boxEX=(float)mx;boxEY=(float)my;return;}
        if (handleMultiDrag(mx, my)) return;
        handleKeyPanMove(mx, my);
        handleNodeDrag(mx, my);
        if(draggingWire){wireEndX=s2cX(mx);wireEndY=s2cY(my);}
    }

    /** 6f 后半拆出：原 mouseMoved 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f 后半）。
     *  6f second-half extraction: a verbatim inline block of the former mouseMoved. */
    private boolean handleMenuScrollbarDrag(double my) {
        if (!scrollingMenu) return false;
        int[] track = renderer.menuScrollbarTrack();
        int[] thumb = renderer.menuScrollbarThumb();
        int trackH = track[3], thumbH = thumb[1];
        int maxOff = renderer.menuMaxScrollOff();
        if (maxOff > 0 && trackH > thumbH) {
            float delta = (float)(my - menuScrollDragStartY) / (trackH - thumbH);
            renderer.setMenuScrollOff(menuScrollDragStartOff + Math.round(delta * maxOff));
        }
        return true;
    }

    /** 6f 后半拆出：原 mouseMoved 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f 后半）。
     *  6f second-half extraction: a verbatim inline block of the former mouseMoved. */
    private boolean handleEditBoxDragSelect(double mx, double my) {
        if (editBoxDragNodeId >= 0 && (org.lwjgl.glfw.GLFW.glfwGetMouseButton(
            org.lwjgl.glfw.GLFW.glfwGetCurrentContext(), 0) == org.lwjgl.glfw.GLFW.GLFW_PRESS)) {
            var en = getGraph().findNode(editBoxDragNodeId);
            if (en != null && expandedNodeIds.contains(en.id)) {
                var st = nodeEditStatesById.get(en.id);
                if (st != null && !st.fields.isEmpty()) {
                    // MLE coordinates are graph-space; convert mouse to graph-space
                    // MLE 坐标为图空间，将鼠标转换为图空间坐标
                    float gx = (float)((mx - ScreenTransform.nodeX(this::c2sX, en)) / zoom);
                    float gy = (float)((my - ScreenTransform.nodeY(this::c2sY, en)) / zoom);
                    st.fields.get(0).mouseDragged(gx, gy, 0, 0, 0);
                    return true;
                }
            }
        }
        return false;
    }

    /** 6f 后半拆出：原 mouseMoved 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f 后半）。
     *  6f second-half extraction: a verbatim inline block of the former mouseMoved. */
    private boolean handleMultiDrag(double mx, double my) {
        if (!multiDragging) return false;
        float rawDx = (s2cX(mx) - dragOffX) - multiCenterX;
        float rawDy = (s2cY(my) - dragOffY) - multiCenterY;
        // 整组共用**一个**位移、只量化一次（此前逐节点各自吸附/取整，各节点的步进阈值互不
        // 相同——慢拖时节点一个接一个跳 1px / 一格，组形在拖动中晃动）。锚点 = 被点节点：
        // 吸附开时把它的落点对齐网格，整组按同一位移刚性平移。
        // One shared displacement for the whole group, quantized once (per-node snapping gave
        // every node a different step threshold — slow drags moved the nodes one at a time by
        // 1px / one cell and the group visibly wobbled). Anchor = the clicked node: under grid
        // snap its landing point aligns to the lattice while the group translates rigidly.
        float[] anchor = multiDragOrigins.get(multiClickedNode);
        float[] d = ScreenTransform.groupDragDelta(rawDx, rawDy, gridSnapEnabled, NodeRenderer.GS,
            anchor != null ? anchor[0] : 0f, anchor != null ? anchor[1] : 0f, zoom);
        for (var sn : selectedNodes) {
            float[] orig = multiDragOrigins.get(sn);
            if (orig != null) {
                sn.x = orig[0] + d[0]; sn.y = orig[1] + d[1];
            }
        }
        return true;
    }

    /** 6f 后半拆出：原 mouseMoved 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f 后半）。
     *  平移自愈与相机推进两个连续 if 原样保留（第二个 if 复检自愈后可能已清除的 panning）。
     *  6f second-half extraction: a verbatim inline block of the former mouseMoved.
     *  The pan self-heal and the camera advance stay as two consecutive ifs — the second
     *  re-checks panning, which the self-heal may have just cleared. */
    private void handleKeyPanMove(double mx, double my) {
        if(panning){
            // 按键平移自愈：keyReleased 可能不送达（按住组合键时点设置按钮切屏、窗口
            // 失焦等）——移动时轮询物理键态（同 mouseScrolled 轮询 Ctrl 的手法），键已
            // 抬起即结束平移，防止无键悬空平移卡死。
            // Key-pan self-heal: keyReleased may never arrive (switching to settings or
            // losing focus while holding the combo key) — poll the physical key state on
            // move (same trick as mouseScrolled polling Ctrl) and end the pan once the
            // key is up, so a keyless floating pan can never stick.
            if (panByKey) {
                int pk = EditorKeys.panHoldKey();
                long win = Minecraft.getInstance().getWindow().getWindow();
                if (pk < 0 || org.lwjgl.glfw.GLFW.glfwGetKey(win, pk) != org.lwjgl.glfw.GLFW.GLFW_PRESS) {
                    panning = false; panByKey = false;
                }
            }
        }
        if(panning){camX+=(float)(mx-panLastX)/zoom;camY+=(float)(my-panLastY)/zoom;panLastX=(float)mx;panLastY=(float)my;}
    }

    /** 6f 后半拆出：原 mouseMoved 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f 后半）。
     *  6f second-half extraction: a verbatim inline block of the former mouseMoved. */
    private void handleNodeDrag(double mx, double my) {
        if(draggingNode!=null){
            float nx=s2cX(mx)+dragOffX, ny=s2cY(my)+dragOffY;
            if(gridSnapEnabled){nx=Math.round(nx/NodeRenderer.GS)*NodeRenderer.GS;ny=Math.round(ny/NodeRenderer.GS)*NodeRenderer.GS;}
            draggingNode.x = nx;
            draggingNode.y = ny;
        }
    }

    /** 处理鼠标拖拽——控制点拖拽、EditBox 文本选择拖拽、x 标记线拖拽。
     *  Handle mouse drag — control point drag, EditBox text selection drag, x-marker drag.
     *  @param mx 鼠标 X（屏幕坐标）/ mouse X (screen coords)
     *  @param my 鼠标 Y（屏幕坐标）/ mouse Y (screen coords)
     *  @param btn 鼠标按键 / mouse button
     *  @param dx X 方向拖拽增量（屏幕空间）/ drag delta X (screen space)
     *  @param dy Y 方向拖拽增量（屏幕空间）/ drag delta Y (screen space)
     *  @return true 如果事件被消费 / true if consumed */
    public boolean mouseDragged(double mx, double my, int btn, double dx, double dy) {
        lastMouseX = mx; lastMouseY = my;
        if (colorPicker.isVisible()) return colorPicker.mouseDragged(mx, my, btn, dx, dy);
        // 节点库拖动建点：按下在磁贴上时本手势独占（阈值前也吞掉，防误触画布拖动）。
        // Node-library drag-to-create owns the gesture once a tile is pressed (swallowed
        // even below the threshold, so it can't leak into a canvas pan).
        if (nodeLibDrag.drag(mx, my)) return true;
        // CUSTOM 编辑区滚动条拖拽先于画布拖拽消费（纯视口状态，不发 op）。
        // The CUSTOM edit-area scrollbar drag beats canvas dragging (pure viewport state,
        // no op).
        if (handleCustomScrollDrag(my)) return true;
        // CUSTOM 滑块/二维面板拖拽（写入经 SET_PARAM，80ms 节流）。
        // Custom slider/pad drags (writes ride SET_PARAM, throttled to 80ms).
        if (handleCustomWidgetDrag(mx, my)) return true;
        // 侧栏设置页：滑块拖动与预览转轨先于画布拖拽消费。
        // Sidebar pages: slider drags and the preview orbit beat canvas dragging.
        if (sidebar.pageDrag(mx, my, btn, dx, dy)) return true;
        // DEBUG_SIGNAL_GEN 控制点拖拽（X 被夹在相邻点之间 / X clamped between neighbors）
        if (chart.draggingCtrlNode >= 0 && chart.draggingCtrlIdx >= 0) {
            GraphNode cn = getGraph().findNode(chart.draggingCtrlNode);
            if (cn != null && cn.curveY != null && chart.draggingCtrlIdx < cn.curveY.length) {
                chart.updateControlPoint(cn, chart.draggingCtrlIdx, mx, my);
                chart.ctrlPointsChanged = true;
            }
            return true;
        }
        // DEBUG_SIGNAL_GEN x 标记拖拽
        if (chart.draggingXMarkerNode >= 0) {
            GraphNode xn = getGraph().findNode(chart.draggingXMarkerNode);
            if (xn != null) chart.updateXMarkerX(xn, mx);
            return true;
        }
        for (var en : getGraph().nodes) {
            if (!expandedNodeIds.contains(en.id)) continue;
            var st = nodeEditStatesById.get(en.id);
            if (st == null) continue;
            float sx = ScreenTransform.nodeX(this::c2sX, en), sy = ScreenTransform.nodeY(this::c2sY, en);
            int lmx = (int)((mx - sx) / zoom);
            int lmy = (int)((my - sy) / zoom);
            for (var b : st.fields) {
                if (b.mouseDragged(lmx, lmy, btn, dx / zoom, dy / zoom)) return true;
            }
        }
        return false;
    }
    /** 处理鼠标滚轮——缩放、注释文本滚动、菜单滚动、书签面板滚动、导入列表滚动。
     *  Handle mouse scroll — zoom, comment text scroll, menu scroll, bookmark panel scroll, import list scroll.
     *  <p>
     *  Ctrl+滚轮滚动注释内文本；普通滚轮缩放视图。
     *  Ctrl+scroll scrolls comment text; normal scroll zooms the view.
     *  @param mx 鼠标 X（屏幕坐标）/ mouse X (screen coords)
     *  @param my 鼠标 Y（屏幕坐标）/ mouse Y (screen coords)
     *  @param sx X 方向滚动量 / scroll delta X
     *  @param sy Y 方向滚动量 / scroll delta Y (positive = scroll up/zoom in)
     *  @return true 如果事件被消费 / true if consumed */
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (colorPicker.isVisible() && colorPicker.mouseScrolled(mx, my, sy)) return true;
        if (showMenu) { renderer.scrollMenu((float)(-sy * 14)); return true; }
        if (sidebar.mouseScrolled(mx, my, sy)) return true;
        // 书签面板滚动 / bookmark panel scroll（已拆至 GraphViewBookmarks / split into GraphViewBookmarks）
        if (viewBookmarks.handleScroll(mx, sy)) return true;
        // Ctrl+scroll → comment text scroll; normal scroll → zoom
        boolean ctrlHeld = org.lwjgl.glfw.GLFW.glfwGetKey(
            Minecraft.getInstance().getWindow().getWindow(), org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_CONTROL) == org.lwjgl.glfw.GLFW.GLFW_PRESS
            || org.lwjgl.glfw.GLFW.glfwGetKey(
            Minecraft.getInstance().getWindow().getWindow(), org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT_CONTROL) == org.lwjgl.glfw.GLFW.GLFW_PRESS;
        if (ctrlHeld) {
            var graph = getGraph();
            var scrollCandidates = spatialIndex.queryPoint(s2cX(mx), s2cY(my)).stream()
                .filter(n -> n.type == NodeType.COMMENT && !n.displayText.isEmpty())
                .sorted((a, b) -> Integer.compare(b.sortB, a.sortB))
                .collect(java.util.stream.Collectors.toList());
            for (var n : scrollCandidates) {
                float csx = c2sX(n.x), csy = c2sY(n.y);
                float csw = n.commentWidth * zoom, csh = n.commentHeight * zoom;
                if (mx >= csx && mx <= csx + csw && my >= csy && my <= csy + csh) {
                    int maxTextW = Math.max(1, (int)((csw - 26 * zoom) / zoom));
                    int lineH = 12, visibleH = Math.max(1, (int)((csh - 16 * zoom) / zoom));
                    int maxVis = Math.max(1, visibleH / lineH);
                    int totalWraps = countWrappedLines(n.displayText, maxTextW);
                    if (totalWraps > maxVis) {
                        n.commentScrollOff += (sy > 0) ? -1 : 1;
                        int scrollMax = Math.max(0, totalWraps - maxVis);
                        if (n.commentScrollOff < 0) n.commentScrollOff = 0;
                        if (n.commentScrollOff > scrollMax) n.commentScrollOff = scrollMax;
                        return true;
                    }
                    break;
                }
            }
        }
        // GZ-1 高精度手势缩放（docs/graph-editor-gesture-zoom-plan.md）：按原始分数增量做连续
        // 指数映射——高精度触摸板/旋钮/数位板/高分辨率滚轮不再被量化成整刻度，经典 ±1 刻度
        // 手感不变；锚点增量式换算，光标下图点不动。
        // GZ-1 high-precision gesture zoom: continuous exponential mapping of the raw
        // fractional delta — trackpads/dials/tablets/high-res wheels keep their fractional
        // motion instead of being quantized to whole notches; classic ±1 notches unchanged.
        // The incremental anchor keeps the graph point under the cursor fixed.
        float oz = zoom;
        zoom = ScreenTransform.zoomStep(oz, sy);
        camX = ScreenTransform.anchorPanX(camX, mx, host.canvasWidth(), oz, zoom);
        camY = ScreenTransform.anchorPanY(camY, my, host.canvasHeight(), oz, zoom);
        return true;
    }

    /** GZ-2 捏合缩放（Win32 手势钩子喂入的手指间距比）：1:1 直驱，锚点=捏合中心。
     *  GZ-2 pinch zoom (the finger-distance ratio fed by the Win32 gesture hook): direct
     *  1:1 drive, anchored at the pinch centroid. */
    public void applyGestureZoom(double scale, double cx, double cy) {
        // 性能测试运行中：捏合手势（Win32 钩子）绕过屏幕输入锁，会换掉当前景的相机/缩放
        // ——测试期间一律丢弃（drain 仍消费攒下的比例，测后不补跳）。
        // While a perf test runs the pinch gesture (Win32 hook) bypasses the screen input lock
        // and would swap the current scene's camera/zoom — discard it for the duration (drain
        // still consumes the accumulated ratio, so no jump after the test).
        if (perfBench.isRunning()) return;
        if (host instanceof AbstractGraphScreen screen && screen.tutorial.pinch(scale, cx, cy)) return;
        float oz = zoom;
        zoom = ScreenTransform.pinchStep(oz, scale);
        camX = ScreenTransform.anchorPanX(camX, cx, host.canvasWidth(), oz, zoom);
        camY = ScreenTransform.anchorPanY(camY, cy, host.canvasHeight(), oz, zoom);
    }

    /** 侧边栏「方块」板块体（原顶栏整条搬入）：主图 = 图名编辑；子图 = 模式标识 + 返回。
     *  行矩形单源在 {@link GraphSidebar}（nameRowRect / backRect），渲染与命中同用。
     *  Body of the sidebar "Block" section (the former top bar in full): main graph =
     *  the name edit; sub-graph = mode indicator + Back. Row rects are single-sourced
     *  in {@link GraphSidebar} (nameRowRect / backRect) for both render and hit. */
    void renderGraphPanelBody(GuiGraphics g, int mx, int my) {
        var mc = Minecraft.getInstance();
        int[] r = sidebar.backRect();
        if (isInSubGraph()) {
            int nodeCount = getGraph().nodes.size();
            boolean overLimit = nodeCount > MAX_NODES;
            String countStr = " (" + nodeCount + "/" + MAX_NODES + ")" + (overLimit ? " §c⚠" : "");
            String modeText = "◈ " + net.minecraft.client.resources.language.I18n.get("gui.create_schematic_compute.encap_mode") + " ◈" + countStr;
            g.drawString(mc.font, modeText, r[0], r[1] - 22, overLimit ? 0xFFFF6666 : 0xFFFFCC88, false);
            if (overLimit) {
                String warn = net.minecraft.client.resources.language.I18n.get("gui.create_schematic_compute.encap_node_limit");
                g.drawString(mc.font, warn, r[0], r[1] - 11, NodeRenderer.ERR(), false);
            }
            boolean hovBack = mx >= r[0] && mx <= r[0] + r[2] && my >= r[1] && my <= r[1] + r[3];
            g.fill(r[0], r[1], r[0] + r[2], r[1] + r[3], hovBack ? EditorTheme.get().hover() : EditorTheme.get().panelBg());
            g.renderOutline(r[0], r[1], r[2], r[3], EditorTheme.get().sysBorder());
            String backLabel = "← " + net.minecraft.client.resources.language.I18n.get("gui.create_schematic_compute.back");
            int btw = mc.font.width(backLabel);
            g.drawString(mc.font, backLabel, r[0] + (r[2] - btw) / 2, r[1] + 6, EditorTheme.get().textMuted(), false);
            return;
        }
        // —— 主图：图名编辑（生命周期块自原 renderTopBar 逐字搬入）——
        // —— main graph: the name edit (lifecycle block verbatim from the old renderTopBar) ——
        if (topBarNameEdit == null) {
            topBarNameEdit = new EditBox(mc.font, 0, 0, 140, 16, Component.literal(""));
            topBarNameEdit.setMaxLength(32);
            // 透明背景：面板自身就是底色，去掉 EditBox 自带的黑底与边框
            // Transparent background: the panel is the backing — drop the EditBox's
            // built-in black fill and border.
            topBarNameEdit.setBordered(false);
            topBarNameEdit.setValue(getGraph().customName);
            // 逐字符同步（与 PRIVATE/TEXT 命名框同模式）：SET_BLOCK_NAME 是纯视觉 op，
            // 无 commitBusBox 那样的重副作用，不需要防抖。
            // Per-keystroke sync (same pattern as the PRIVATE/TEXT boxes):
            // SET_BLOCK_NAME is a visual-only op with none of commitBusBox's heavy
            // side effects, so no debounce.
            if (!spectatorView) topBarNameEdit.setResponder(text -> {
                if (!text.equals(getGraph().customName)) {
                    getGraph().customName = text;
                    sendOp(io.github.y15173334444.create_schematic_compute.graph.GraphOp.setBlockName(
                        host.getBlockPos(), ownerNodeId(), text, host.getPlayerUUID()));
                }
            });
        }
        // 方块名软锁：他人正在改名 → 本端输入框只读并交出焦点（防止两人同时改名）；锁释放后恢复。
        // 失焦后下方「未聚焦跟随权威值」逻辑会把文本拉回服务端真值。
        // Graph-name soft lock: while someone else is renaming, the local box goes read-only and
        // loses focus; editable again once the lock clears. After the blur, the
        // follow-authoritative-value logic below snaps the text back to the server's truth.
        boolean nameLocked = presence.isGraphNameLocked();
        if (nameLocked && topBarNameEdit.isFocused()) topBarNameEdit.setFocused(false);
        topBarNameEdit.setEditable(!nameLocked && !spectatorView);
        // 方块名编辑期间 presence 持续流动（键盘输入不触发 mouseMoved；焦点翻转在
        // sendPresenceIfNeeded 内绕过移动节流立即发送）。
        // Keep presence flowing while renaming (keyboard input never fires mouseMoved; a focus
        // flip bypasses the motion throttle inside sendPresenceIfNeeded).
        sendPresenceIfNeeded();
        // 图被整体替换（重载/多人同步）后 customName 可能变化 —— 未聚焦时跟随权威值，
        // 聚焦时绝不覆盖（用户正在输入）。
        // After a whole-graph replacement (reload / multiplayer sync) customName may
        // have changed — follow the authoritative value while unfocused, never while
        // the user is typing.
        if (!topBarNameEdit.isFocused() && !topBarNameEdit.getValue().equals(getGraph().customName))
            topBarNameEdit.setValue(getGraph().customName);

        int[] nr = sidebar.nameRowRect();
        String label = I18n.get("gui.create_schematic_compute.topbar.name");
        g.drawString(mc.font, label, nr[0], nr[1] + 6, NodeRenderer.CMN(), false);
        int bx = nr[0] + 4 + mc.font.width(label);
        int bw = nr[0] + nr[2] - bx;
        topBarNameEdit.setX(bx);
        topBarNameEdit.setY(nr[1] + 2);
        topBarNameEdit.setWidth(bw);
        topBarNameEdit.render(g, 0, 0, 0);
        // 透明背景下，聚焦时补一条细底边作为「可编辑」提示 / with the transparent background,
        // a thin underline marks the editable region while focused
        if (topBarNameEdit.isFocused())
            g.fill(bx, nr[1] + 18, bx + bw, nr[1] + 19, EditorTheme.get().sysBorder());
        // 方块名软锁提示：他人改名中 → 名字框金色描边 + 编辑者名字。
        // Graph-name soft-lock hint: someone else is renaming — golden outline around the name
        // box plus the editor's name.
        if (nameLocked) {
            g.renderOutline(bx - 1, nr[1] + 1, bw + 2, 18, 0xFFFFCC44);
            String who = "✎ " + presence.graphNameEditingBy();
            g.drawString(mc.font, who, nr[0], nr[1] + 22, 0xFFFFCC44, false);
        }
    }

    /** 重新编译图——自动折叠所有注释节点，同步未保存编辑，保存并重启运行状态。
     *  Recompile the graph — auto-close all COMMENT nodes, sync unsaved edits, save and restart running state.
     *  @param graph 待编译的图 / the graph to recompile */
    private void recompile(NodeGraph graph) {
        cycleWarning=null;
        // Auto-close all COMMENT nodes before compile
        for (var n : graph.nodes) {
            if (n.type == NodeType.COMMENT && expandedNodeIds.contains(n.id)) {
                expandedNodeIds.remove(n.id);
                nodeEditStatesById.remove(n.id);
                n.expanded = false;
            }
        }
        // 编译前同步所有未保存的编辑（busBox + 频段改名） (Sync all unsaved edits before compile: busBox + band renames)
        commitPendingBusEdits();
        // （旧「编译复位当前态」的客户端乐观副本已随 1.3.0 退役——服务端权威下时序状态
        // 完全持久，保存 = 环检测 + 落盘 + 全量同步。）
        // (The client-side optimistic copy of the old compile reset is retired in 1.3.0 —
        // under server authority sequential state is fully persistent; save = cycle check
        // + persist + full sync.)
        saveGraph();
        host.toggleRunning(false);
        markDirty();
    }

    /** 去除 Markdown 格式标记（粗体、斜体、代码、标题），返回纯文本。
     *  Strip Markdown formatting markers (bold, italic, code, heading) and return plain text.
     *  @param line 原始文本行 / raw text line
     *  @return 去除格式标记后的纯文本 / plain text with formatting stripped */
    private static String plainText(String line) {
        return line.replaceAll("\\*\\*|\\*|`|#\\s?", "");
    }

    /** 计算文本在给定宽度下的自动换行行数。
     *  Count the number of wrapped lines when text is rendered within a given pixel width.
     *  @param text 待计算的文本 / text to measure
     *  @param availW 可用像素宽度 / available pixel width
     *  @return 换行后的总行数 / total number of wrapped lines */
    static int countWrappedLines(String text, int availW) {
        var font = Minecraft.getInstance().font;
        int total = 0;
        for (String line : text.split("\n", -1)) {
            String rem = line;
            if (rem.isEmpty()) { total++; continue; }
            while (!rem.isEmpty()) {
                if (font.width(plainText(rem)) <= availW) { total++; break; }
                String chunk = font.plainSubstrByWidth(rem, availW);
                if (chunk.isEmpty()) chunk = rem.substring(0, 1);
                total++;
                rem = rem.substring(chunk.length());
            }
        }
        return Math.max(1, total);
    }

    /** 测试锚与门面委托：实现已迁 {@link GraphHitTester}，签名冻结
     *  （EditAreaOcclusionGateTest 直接引用本入口）。
     *  Test anchor and facade delegate: the implementation moved to {@link GraphHitTester},
     *  signature frozen (EditAreaOcclusionGateTest references this entry directly). */
    static boolean isOccluderInHitOrder(GraphNode n, GraphNode en) {
        return GraphHitTester.isOccluderInHitOrder(n, en);
    }

    /** 反射接缝门面：实现已迁 {@link GraphHitTester}，签名冻结
     *  （WireDeleteHitRegressionTest 经反射锚定本入口）。
     *  Reflection-seam facade: the implementation moved to {@link GraphHitTester}; the
     *  signature is frozen (WireDeleteHitRegressionTest anchors this entry via reflection). */
    private NodeConnection hitConn(double mx, double my) {
        return hits.hitConn(mx, my);
    }


    // ── 封装节点导入/导出 (Encapsulation node import/export) ──────────────────────────────────

    /** 文件名消毒：平台非法字符（Windows：{@code <>:"/\\|?*} 与控制符）替换为 _，尾随点/空格去掉。
     *  节点显示名/曲目名可含这类字符（如 DECO*27），直接当文件名会炸 {@code Path.resolve}
     *  （InvalidPathException 是 RuntimeException，IOException 兜不住）。
     *  File-name sanitiser: platform-illegal characters become '_', trailing dots/spaces stripped. */
    static String sanitizeFileName(String name) {
        String s = name.replaceAll("[<>:\"/\\\\|?*\\u0000-\\u001F]", "_").trim();
        while (s.endsWith(".") || s.endsWith(" ")) s = s.substring(0, s.length() - 1);
        return s;
    }

    /** 节点渲染常量缓存（避免每次通过 NodeRenderer 引用）/ cached node rendering constants (avoid NodeRenderer indirection each time) */
    public static final int NW=NodeRenderer.NW, HH=NodeRenderer.HH, PH=NodeRenderer.PH;   // 包归位放宽：宿主屏跨包用 / widened for host screens after package re-homing

    // ── Fast number formatting to avoid String.format allocation (Phase 1) ──
    // 快速数字格式化，避免 String.format 分配开销
    /** 格式化浮点数为 3 位小数（四舍五入）/ format float to 3 decimal places (rounded)。
     *  <p>必须用 double 做 {@code Math.round}：float 重载返回 {@code int}，{@code |v|>2147483.647}
     *  时饱和成 {@code Integer.MAX_VALUE}，大数会被「压缩」成 2147483.x（issue：输入框同步）。
     *  Must round in double: the float overload of {@code Math.round} returns {@code int} and
     *  saturates at {@code Integer.MAX_VALUE}, crushing large magnitudes to 2147483.x. */
    static String ff3(float v) {
        return Float.toString((float) (Math.round((double) v * 1000.0) / 1000.0));
    }

    /** ff3 的**显示保真**版：ff3 只留 3 位小数，会把 0.0001 这类值显示成 0.0（输入框看着像丢了）。
     *  当 ff3 串解析回不到原值时回退到十进制展开（Float.toString 最短往返 + BigDecimal 展开，
     *  避免科学计数法）。参数输入框的显示一律用这个，值编辑器不得显示与权威值不符的文本。
     *  Display-faithful variant of ff3: ff3 keeps 3 decimals and would show e.g. 0.0001 as
     *  0.0 (the input box looks like it lost the input). When the ff3 string doesn't parse
     *  back to the value, fall back to the plain decimal expansion (shortest round-trip via
     *  Float.toString, expanded out of scientific notation). Param boxes must never display
     *  text that disagrees with the authoritative value. */
    static String ff3Faithful(float v) {
        if (!Float.isFinite(v)) return Float.toString(v);
        String s = ff3(v);
        if (Float.compare(Float.parseFloat(s), v) == 0) return s;
        // stripTrailingZeros：Float.toString(0.0001f) = "1.0E-4"，直接展开会保留有效数字
        // 的尾零（"0.00010"）/ BigDecimal keeps significant-digit trailing zeros ("0.00010")
        return new java.math.BigDecimal(Float.toString(v)).stripTrailingZeros().toPlainString();
    }
    /** 格式化 int 为 8 位大写十六进制（前导零补齐）/ format int to 8-char uppercase hex (zero-padded) */
    static String hex8(int v) { String h = Integer.toHexString(v).toUpperCase(); return "00000000".substring(h.length()) + h; }
}
