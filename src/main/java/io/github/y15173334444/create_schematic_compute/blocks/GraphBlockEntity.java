package io.github.y15173334444.create_schematic_compute.blocks;

import io.github.y15173334444.create_schematic_compute.graph.EvalSnapshot;
import io.github.y15173334444.create_schematic_compute.graph.EvaluatorObservationView;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.UUID;
import io.github.y15173334444.create_schematic_compute.client.editor.GraphEditor;

/**
 * 图宿主方块实体的唯一契约 —— 数据面（图/运行/快照/同步）与宿主绑定面
 * （生命周期回调 + 编辑回弹保护）的单一接口。
 * The single contract for graph-hosting block entities — both the data surface
 * (graph/runtime/snapshot/sync) and the host-binding surface (lifecycle callbacks +
 * editor bounce-back protection) in one interface.
 *
 * <p>阶段 2 契约收敛：原 {@code GraphHostOwner}（宿主绑定面）已并入本接口。实现者
 * 全部是方块实体（继承线 {@link SyncedGraphBlockEntity} 的 7 个子类 + 组合线
 * ProgrammableTransmission / CncGearbox），绑定方法由 BlockEntity 直接满足或
 * 一行转发；{@link GraphHost} 引擎以本接口为构造参数 —— 两线共用同一引擎、
 * 同一契约。SablePacketHelper 等外部消费者**只依赖本接口**，不再
 * instanceof 具体类型。</p>
 * <p>Phase-2 contract convergence: the former {@code GraphHostOwner} (host-binding
 * surface) has been merged into this interface. All implementors are block entities
 * (the 7 subclasses of the inheritance line plus the composition-line
 * ProgrammableTransmission / CncGearbox); binding methods are satisfied directly by
 * BlockEntity or by one-line forwards. The {@link GraphHost} engine takes this
 * interface as its constructor parameter — two lines, one engine, one contract.
 * External consumers such as SablePacketHelper depend on this interface only and no
 * longer instanceof concrete types.</p>
 *
 * <p>反向包边解环（2026-10-31）：本接口同时继承两枚窄口——
 * {@link io.github.y15173334444.create_schematic_compute.graph.EditSessionTarget}
 * （编辑会话服务端落点，住 graph 公共域——签名含图域类型，须与本接口同处 Sable 跨类
 * 加载器复制域）与
 * {@link io.github.y15173334444.create_schematic_compute.client.editor.EditStateView}
 * （编辑器家族窄视图，签名全为共享类型）——network 与 client.editor 经窄口消费，
 * 不再回引 blocks。
 * / Reverse package-edge cycle break (2026-10-31): this interface also extends two
 * narrow ports — the edit-session target (graph shared domain; its signatures carry
 * graph-domain types and must share the Sable cross-classloader duplication domain with
 * this interface) and the editor-family view (client.editor; shared-type signatures only)
 * — so those packages consume through the ports and no longer reach back into blocks.</p>
 */
public interface GraphBlockEntity
        extends io.github.y15173334444.create_schematic_compute.graph.EditSessionTarget,
                io.github.y15173334444.create_schematic_compute.client.editor.EditStateView {

    // ── 数据面 / data surface ────────────────────────────────────────────

    /** 暴露节点图供 packet handler 使用 / Expose the node graph for packet handlers. */
    default NodeGraph getNodeGraph() { return null; }

    /** 仅客户端：共享已校验的面板整图快照。 / Client only: share a verified panel snapshot. */
    default void adoptPanelGraph(NodeGraph graph) {}

    /** 观测面（批 E /cscperf）：求值器观测的**真只读视图**（条目『观测面 evaluatorView
     *  交出活求值器 + 探针每 tick 装箱』①收敛——原返回活 {@code GraphEvaluator}，其
     *  public 面含 evaluate() 重入与端口注入改写口；现只交出耗时快照与节点标识解析，
     *  宿主套件波后第三方拿到的静态类型即此窄口）。null = 宿主未实现该视图或求值器未建
     *  （诊断面缺数据不是错误，default 开——与准入问题不同族，那是 fail-closed 的安全面）。
     *  / Observability face (batch E /cscperf): the **true read-only view** of the
     *  evaluator (narrowed per register entry "evaluatorView hands out the live
     *  evaluator + per-tick probe boxing", part 1 — the old live {@code GraphEvaluator}
     *  carried evaluate() re-entry and port-injection mutators on its public face; only
     *  the cost snapshot and node-identity resolution are handed out now, and after the
     *  host-suite wave this narrow type is what third parties see statically). null = the
     *  host does not expose the view or has no evaluator yet (missing diagnostics data is
     *  not an error, hence the default — unlike the admission questions, which are a
     *  fail-closed safety face). */
    default EvaluatorObservationView evaluatorView() { return null; }

    /** 本图玩家可见名称（编辑器顶栏可编辑，便携终端按此查找；空 = 回退到方块类型名）。
     *  名称挂在 NodeGraph 上，随图走既有同步链路，故此只读视图即足够。
     *  Player-visible name of this graph (editable in the editor top bar, used by the
     *  portable terminal for lookup; empty = fall back to the block type name). The
     *  name lives on the NodeGraph and rides the existing sync pipeline, so a
     *  read-only view is all the contract needs. */
    default String getCustomName() {
        var g = getNodeGraph();
        return g != null ? g.customName : "";
    }

    default boolean isRunning() { return false; }

    default void setRunning(boolean running) {}

    default boolean graphHasCycles() { return false; }

    /**
     * 保存/编译后的落盘 + 全量同步（不替换图）：markDirty + flagFullSync。
     * Persist + full-sync after save/compile (no graph replace): markDirty + flagFullSync.
     */
    default void markDirtyAndSyncGraph() {
        setChanged();
        flagFullSync();
    }

    default void clearPidState() {}

    /** 服务端→客户端：同步 flipflopStates 用于 UI 实时显示 / Sync flipflop states for live UI. */
    default void syncFlipflopStates(Map<Integer, Boolean> states) {}

    /**
     * 触发器当前态手动切换的运行时面（编辑区「当前状态」按钮，GATE / T_FLIPFLOP）：
     * 把节点 {@code params[1]} 当前态镜像的新值落地到运行时触发器映射（主图或封装子图，
     * 按 {@code ownerNodeId} 路由），并即时广播差分 —— 图停止运行时 BE tick 早退不做
     * {@code broadcastFlipflopDiff}，不补发的话各端 UI 要等到下次运行才看到切换。
     * 只在服务端调用，且必须在 {@code OpExecutor.apply} 翻转 {@code params[1]} 之后 ——
     * 本方法采纳的就是那个镜像值，自身不做翻转。
     * Runtime half of a manual trigger current-state toggle (the edit-panel "Current state"
     * button on GATE / T_FLIPFLOP): lands the node's {@code params[1]} current-state mirror
     * into the runtime trigger map (main graph or encapsulation sub-graph, routed by
     * {@code ownerNodeId}) and broadcasts the diff immediately — while the graph is stopped
     * the BE tick returns early without {@code broadcastFlipflopDiff}, so without this push
     * every UI would wait for the next run to see the toggle. Server-side only, and must run
     * <b>after</b> {@code OpExecutor.apply} has flipped {@code params[1]} — this method
     * adopts that mirror value and never flips it itself.
     */
    default void applyCurrentState(int ownerNodeId, int nodeId) {}

    /** 服务端→客户端：同步子图 flipflopStates 用于 UI 实时显示 / Sync sub-graph flipflop states. */
    default void syncSubFlipflopStates(Map<Integer, Map<Integer, Boolean>> subStates) {}

    /** 服务端→客户端：同步 BUS band 列表到本地图节点 / Sync BUS band lists to local graph nodes. */
    default void syncBusBandsFromServer(String busName, java.util.List<String> bands) {}

    /** 本地未 ACK 编辑 op 计数（客户端回弹保护）。/ Pending un-ACKed local edit ops (client bounce guard). */
    default int getPendingLocalOps() { return 0; }

    default void setPendingLocalOps(int value) {}

    /** 最近一次服务端求值快照（客户端渲染读取）。/ Latest server eval snapshot (read by client rendering). */
    default EvalSnapshot getCachedEvalSnapshot() { return EvalSnapshot.EMPTY; }

    default void setCachedEvalSnapshot(EvalSnapshot snapshot) {}

    /** 强制下次 getUpdateTag 携带完整图（编辑会话加入时调用）。/ Force full-graph sync on next update tag. */
    default void flagFullSync() {}

    /** 合并版全量同步请求（高频显示 op 用，按 tick 冲刷）。/ Coalesced full-sync request, flushed on tick. */
    default void requestFullSync() {}

    /** 客户端是否已从服务端收到图数据。/ True once the client received the graph from the server. */
    default boolean isGraphReady() { return true; }

    /** 读取指定封装节点的子图 flipflop 状态（GraphEditor 渲染徽标用）。
     *  Sub-graph flipflop states of an encapsulation node (for GraphEditor badges). */
    default Map<Integer, Boolean> peekSubStateFlipflops(int encapNodeId) { return java.util.Collections.emptyMap(); }

    /** 主图 flipflop 状态只读视图（GraphEditor / 屏幕徽标渲染用）。
     *  返回引擎的活映射，调用方只读不写 —— 写路径走 syncFlipflopStates。
     *  Read-only view of the main-graph flipflop states (GraphEditor / screen badge
     *  rendering). The engine's live map is returned; treat it as read-only — the write
     *  path is syncFlipflopStates. */
    default Map<Integer, Boolean> getFlipflopStates() { return java.util.Collections.emptyMap(); }

    // ── 宿主绑定面（原 GraphHostOwner）/ host-binding surface (formerly GraphHostOwner) ──

    /** 引擎回调视图：本 BE 作为 BlockEntity 的自身引用 / This BE as a plain BlockEntity (engine callback view). */
    BlockEntity asBlockEntity();

    @Nullable Level getLevel();

    BlockPos getBlockPos();

    void setChanged();

    /** 触发放块更新使追踪客户端收到新的 getUpdateTag。
     *  Trigger a block update so tracking clients receive a fresh update tag. */
    void sendBlockUpdated();

    /** 写入宿主类型特定 NBT（graph/running/runtime 由 GraphHost 负责）。
     *  Type-specific NBT hook (graph/running/runtime are GraphHost's business). */
    default void writeHostSpecific(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {}

    /** 读取宿主类型特定 NBT。 Type-specific NBT read hook. */
    default void readHostSpecific(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {}

    // ── 客户端编辑回弹保护钩子 ──────────────────────────────────────────
    //     Client-side editor bounce-back hooks
    //
    // 只有真正承载 UI 状态的宿主需要覆写这两个查询（默认 false）。判定本身统一走
    // isGraphReplaceBlocked()，两线共用一份实现。
    // Only hosts that actually carry UI state need to override these (default false).
    // The decision itself lives in isGraphReplaceBlocked(), shared by both lines.

    /** 客户端：像素编辑器当前是否打开（绘画不逐笔发 op，pendingLocalOps 守不住）。
     *  Client: is the pixel editor open? (Painting sends no per-stroke op, so the
     *  pendingLocalOps guard cannot cover it.) */
    default boolean isPixelEditorOpen() { return false; }

    /** 客户端：显示区元素是否正在拖拽（替换会孤儿化 draggedDisplayNode，拖拽不跟手）。
     *  Client: is a display element being dragged? (A replacement orphans
     *  draggedDisplayNode, so the drag stops following the cursor.) */
    default boolean isDisplayDragInProgress() { return false; }

    /**
     * 判定"本次图替换是否应被跳过"——编辑回弹保护的唯一实现。
     * 继承线（{@link SyncedGraphBlockEntity}）与组合线（{@link GraphHost}）共用此处判定：
     * 判定逻辑漂移会让两条线的客户端行为不一致。
     * Decides whether a graph replacement must be skipped — the single implementation
     * of the editor bounce-back protection, shared by the inheritance line and the
     * composition line so the two cannot drift apart.
     *
     * <p>跳过条件（任一成立即跳过）：编辑器已打开且本地仍有未 ACK 的编辑 op；
     * 或像素编辑器打开；或显示区正在拖拽。服务端永远返回 false —— 服务端是权威，
     * 必须接受 NBT。
     * Skipped when any holds: an editor is open with un-ACKed local ops; or the pixel
     * editor is open; or a display drag is in progress. Always false on the server —
     * the server is authoritative and must take the NBT.
     *
     * @param pendingLocalOps 未 ACK 的本地编辑 op 数 / un-ACKed local edit ops
     * @return true 表示必须跳过本地图替换 / true when the local replacement must be skipped
     */
    default boolean isGraphReplaceBlocked(int pendingLocalOps) {
        var lvl = getLevel();
        if (lvl == null || !lvl.isClientSide()) return false;
        var mc = net.minecraft.client.Minecraft.getInstance();
        if (!(mc.screen instanceof GraphEditor.Host host) || !host.getBlockPos().equals(getBlockPos()))
            return false;   // 编辑器未打开 → 总是接受服务端权威图 / no editor → always accept
        // 编辑器打开且有未 ACK 的本地改动 → 保住本地编辑
        // Editor open with un-ACKed local edits → protect them.
        if (pendingLocalOps > 0) return true;
        // 面板会话跨区块追踪持有自己的计数器。 / The panel ledger survives changes in chunk tracking.
        var state = host.editState();
        if (state != null && state != this) {
            // 重进追踪的新设备要能装入首帧，不会覆盖独立的面板图。
            // A newly tracked device can take its first snapshot without touching the detached panel.
            if (host.getGraph() != getNodeGraph()) return false;
            if (state.getPendingLocalOps() > 0) return true;
        }
        // 这三项不逐笔发 op，pendingLocalOps 覆盖不到，需要独立的实时查询；节点拖拽与
        // 显示区拖拽同款「替换孤儿化拖拽对象 → 不跟手」（实机：含 BUS_IN 的多选复制后
        // 副本拖不动）。
        // These three send no per-op ACK, so the pendingLocalOps guard can't cover them;
        // the node drag shares the display drag's "replacement orphans the dragged objects
        // → stops following" shape (in-game: copies of a BUS_IN-containing selection could
        // not be dragged).
        return host.isPixelEditorOpen() || host.isDisplayDragInProgress() || host.isNodeDragInProgress()
            || isPixelEditorOpen() || isDisplayDragInProgress();
    }

    /** 本地图被替换后的客户端续命通知（只对开着本方块编辑器的客户端生效）：
     *  {@code GraphEditor.Host.onGraphReplaced} → 选中/拖动对象态按 id 重取（条目 41 口径）。
     *  Client-side rebind notification after the local graph was replaced (only for a
     *  client with this block's editor open): {@code GraphEditor.Host.onGraphReplaced} →
     *  the selection/drag object state re-fetches by id (entry 41's discipline). */
    default void notifyGraphReplaced() {
        var lvl = getLevel();
        if (lvl == null || !lvl.isClientSide()) return;
        var mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.screen instanceof GraphEditor.Host host && host.readyForEditing()
            && host.getBlockPos().equals(getBlockPos()))
            host.onGraphReplaced();
    }

    /** 入会整图装入后，只通知仍在编辑本实体的屏幕。 / Notify only the screen still editing this entity after join. */
    default void notifyGraphJoined(UUID deviceId) {
        var lvl = getLevel();
        if (lvl == null || !lvl.isClientSide()) return;
        var mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.screen instanceof GraphEditor.Host host && host.readyForEditing()
            && host.getBlockPos().equals(getBlockPos()) && host.editState() == this)
            host.onGraphJoined(deviceId);
    }
}
