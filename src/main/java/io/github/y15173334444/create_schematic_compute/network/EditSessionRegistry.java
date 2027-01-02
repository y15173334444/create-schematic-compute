package io.github.y15173334444.create_schematic_compute.network;

import io.github.y15173334444.create_schematic_compute.graph.GraphOp;
import io.github.y15173334444.create_schematic_compute.graph.GraphEditCorrection;
import io.github.y15173334444.create_schematic_compute.graph.EditSessionTarget;
import io.github.y15173334444.create_schematic_compute.graph.NodeAdmission;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.OpExecutor;
import io.github.y15173334444.create_schematic_compute.graph.OpType;
import io.github.y15173334444.create_schematic_compute.network.GraphEditAckPacket;
import io.github.y15173334444.create_schematic_compute.network.GraphEditOpSyncPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;

/**
 * Lightweight server-side registry tracking active edit sessions per graph.
 * 轻量级服务端注册表，跟踪每个图的活跃编辑会话。
 *
 * <p>Responsibilities: / 职责:</p>
 * <ul>
 *   <li>Maintain the set of online editors per {@link GlobalPos} (dimension + pos)
 *       / 维护每个 {@link GlobalPos}（维度 + 坐标）的在线编辑者集合</li>
 *   <li>Assign monotonically increasing editVersion per graph
 *       / 为每个图分配单调递增的 editVersion</li>
 *   <li>Validate and apply incoming ops, then broadcast to other editors
 *       / 验证并应用传入的操作，然后广播给其他编辑者</li>
 *   <li>Send acks back to the originating player
 *       / 向发起操作的玩家发送确认</li>
 *   <li>Keep a bounded opLog for reconnection replay (future Phase 4)
 *       / 保持有界 opLog 用于重连回放（未来第四阶段）</li>
 * </ul>
 *
 * <p><b>Thread safety:</b> All methods must be called from the main server thread.
 * NeoForge's {@code ctx.enqueueWork()} guarantees this for all current call sites
 * via the network packet handlers.</p>
 */
public final class EditSessionRegistry {

    private static final Logger LOGGER = LoggerFactory.getLogger(EditSessionRegistry.class);

    /** Active editors per graph key. / 每个图键的活跃编辑者集合。 */
    private static final Map<GlobalPos, Set<UUID>> editors = new HashMap<>();

    /** Monotonically increasing edit version per graph key.
     *  每个图键的单调递增编辑版本号。 */
    private static final Map<GlobalPos, Long> editVersions = new HashMap<>();

    /** Bounded operation log per graph key, for future reconnection replay.
     *  每个图键的有界操作日志，用于未来的重连回放。 */
    private static final Map<GlobalPos, Deque<GraphOp>> opLogs = new HashMap<>();

    /** Maximum number of ops retained in each graph's op log.
     *  每个图操作日志中保留的最大操作数。 */
    private static final int MAX_OP_LOG = 200;

    /** Utility class — no instances. / 工具类 — 不允许实例化。 */
    private EditSessionRegistry() {}

    /**
     * Build a dimension-aware key from the player's current level.
     * 从玩家当前所在维度构建维度感知的键。
     *
     * <p>A {@link GlobalPos} bundles the dimension with the position, so two blocks
     * at the same coordinates but in different dimensions (e.g. Overworld vs Nether)
     * produce distinct keys. This is essential because graph state is dimension-local.</p>
     * {@link GlobalPos} 将维度与坐标绑定，因此位于相同坐标但不同维度（如主世界与下界）
     * 的两个方块会生成不同的键。这一点至关重要，因为图状态是维度局部的。
     *
     * @param level the server level holding the dimension / 包含维度信息的服务端世界
     * @param pos   the block position / 方块坐标
     * @return a dimension-qualified key / 维度限定的键
     */
    private static GlobalPos key(ServerLevel level, BlockPos pos) {
        return GlobalPos.of(level.dimension(), pos);
    }

    // ── Session management / 会话管理 ──

    /**
     * Register a player as an active editor of the graph at the given position.
     * 将玩家注册为指定位置图的活跃编辑者。
     *
     * @param level  the server level / 服务端世界
     * @param pos    the block entity position / 方块实体坐标
     * @param player the joining player's UUID / 加入玩家的 UUID
     */
    public static void join(ServerLevel level, BlockPos pos, UUID player) {
        join(key(level, pos), player);
    }

    /**
     * {@link GlobalPos}-keyed join — the headless-testable core of the ServerLevel overload.
     * 以 {@link GlobalPos} 为键的 join —— ServerLevel 重载可脱离 Minecraft 实测的核心。
     */
    static void join(GlobalPos graphKey, UUID player) {
        editors.computeIfAbsent(graphKey, kg -> new LinkedHashSet<>()).add(player);
        // Initialize edit version to 1 so the first op gets version ≥ 2,
        // leaving room for version 1 as an implicit "initial state" sentinel.
        // 将编辑版本初始化为 1，使第一个操作获得版本号 ≥ 2，
        // 为版本号 1 留出空间作为隐式的"初始状态"标记。
        editVersions.putIfAbsent(graphKey, 1L);
    }

    /**
     * Remove a player from the editor set for a specific graph.
     * 将玩家从指定图的编辑者集合中移除。
     *
     * @param level  the server level / 服务端世界
     * @param pos    the block entity position / 方块实体坐标
     * @param player the leaving player's UUID / 离开玩家的 UUID
     */
    public static void leave(ServerLevel level, BlockPos pos, UUID player) {
        leave(key(level, pos), player);
    }

    /**
     * {@link GlobalPos}-keyed leave. When the last editor leaves, the whole session
     * state is reclaimed: the empty editor set, the graph's {@code editVersions} entry
     * and its bounded {@code opLogs} (P2-10b).
     * 以 {@link GlobalPos} 为键的 leave。最后一位编辑者离开时回收整个会话状态：
     * 空编辑者集合、该图的 {@code editVersions} 条目与有界 {@code opLogs}（P2-10b）。
     *
     * <p><b>opLog 取舍 / opLog trade-off</b>：opLog 目前**零读取方**（重连回放从未立项），
     * 会话结束后保留它只是纯泄漏（每图 ≤200 条 op，含像素帧 {@code int[]}）。随会话一起
     * 回收；若未来重连回放立项，再按需在这里恢复保留语义。
     * opLog has **zero readers today** (reconnection replay was never built), so keeping
     * it after the session ends is a pure leak (up to 200 ops per graph, including pixel
     * frame {@code int[]}s). It is reclaimed with the session; if replay ever gets built,
     * reintroduce the retention here deliberately.
     * </p>
     */
    static void leave(GlobalPos graphKey, UUID player) {
        var set = editors.get(graphKey);
        if (set != null) {
            set.remove(player);
            // Clean up the whole session state when no editors remain — prevents unbounded
            // growth and stale ghost sessions (P2-10b).
            // 没有编辑者残留时回收整个会话状态 — 防止无限制增长与过期幽灵会话（P2-10b）。
            if (set.isEmpty()) {
                editors.remove(graphKey);
                editVersions.remove(graphKey);
                opLogs.remove(graphKey);
            }
        }
    }

    /**
     * Remove a player from every session they are in (called on disconnect).
     * 将玩家从其所在的所有会话中移除（断开连接时调用）。
     *
     * <p>Iterates over all graph sessions and removes the player. Sessions that become
     * empty after removal are reclaimed entirely (editors + editVersions + opLogs,
     * P2-10b). Deferred removal ({@code toRemove}) avoids
     * {@link ConcurrentModificationException} when removing entries during iteration.
     * 遍历所有图会话并移除玩家。移除后变空的会话整体回收（editors + editVersions +
     * opLogs，P2-10b）。延迟移除（{@code toRemove}）可避免在迭代期间移除条目时出现
     * {@link ConcurrentModificationException}。</p>
     *
     * @param player the disconnecting player's UUID / 断开连接玩家的 UUID
     */
    public static void leaveAll(UUID player) {
        var toRemove = new ArrayList<GlobalPos>();
        for (var entry : editors.entrySet()) {
            entry.getValue().remove(player);
            if (entry.getValue().isEmpty()) toRemove.add(entry.getKey());
        }
        // Deferred removal: removing during iteration would cause ConcurrentModificationException.
        // 延迟移除：在迭代期间移除会导致 ConcurrentModificationException。
        for (var k : toRemove) {
            editors.remove(k);
            editVersions.remove(k);
            opLogs.remove(k);
        }
    }

    /**
     * Reclaim a graph position's whole session state because the block there was
     * removed or replaced (P2-10a). Called from host BEs' {@code setRemoved()}
     * (server side only). Without this, a broken radar/computer left ghost editors
     * behind — op broadcasts kept going to players with no screen open — and the
     * per-position maps leaked across sessions. A new block at the same coordinates
     * naturally rebuilds its session on the next {@link #join}.
     *
     * 方块被拆/替换后回收该坐标的整个会话状态（P2-10a）。由宿主 BE 的
     * {@code setRemoved()}（仅服务端）调用。此前被拆掉的雷达/计算机会留下幽灵编辑者
     * （op 广播继续发给没开界面的人），且各映射跨会话慢泄漏；同坐标的新方块在下次
     * {@link #join} 时自然重建会话。
     *
     * @param graphKey the dimension-qualified position of the removed block / 被拆方块的维度限定坐标
     */
    public static void dropBlock(GlobalPos graphKey) {
        editors.remove(graphKey);
        editVersions.remove(graphKey);
        opLogs.remove(graphKey);
    }

    /**
     * Get an unmodifiable view of all editors for a graph.
     * 获取某个图所有编辑者的不可修改视图。
     *
     * <p>Returns an unmodifiable set to prevent external code from mutating
     * the editor list directly — all mutations must go through {@link #join}
     * and {@link #leave}.
     * 返回不可修改集合，防止外部代码直接修改编辑者列表 — 所有修改必须通过
     * {@link #join} 和 {@link #leave} 进行。</p>
     *
     * @param level the server level / 服务端世界
     * @param pos   the block entity position / 方块实体坐标
     * @return an unmodifiable set of editor UUIDs, or an empty set if none
     *         / 编辑者 UUID 的不可修改集合，如果没有编辑者则返回空集合
     */
    public static Set<UUID> getEditors(ServerLevel level, BlockPos pos) {
        return getEditors(key(level, pos));
    }

    /** {@link GlobalPos}-keyed view（headless 测试与 dropBlock 语义同键）。/ GlobalPos-keyed view (same key semantics as dropBlock, used by headless tests). */
    static Set<UUID> getEditors(GlobalPos graphKey) {
        var set = editors.get(graphKey);
        return set != null ? Collections.unmodifiableSet(set) : Collections.emptySet();
    }

    /**
     * Check whether any player is currently editing the graph at the given position.
     * 检查是否有玩家正在编辑指定位置的图。
     *
     * @param level the server level / 服务端世界
     * @param pos   the block entity position / 方块实体坐标
     * @return true if at least one editor is active / 如果至少有一位活跃编辑者则返回 true
     */
    public static boolean hasEditors(ServerLevel level, BlockPos pos) {
        return hasEditors(key(level, pos));
    }

    /** {@link GlobalPos}-keyed check（headless 测试用）。/ GlobalPos-keyed check (for headless tests). */
    static boolean hasEditors(GlobalPos graphKey) {
        var set = editors.get(graphKey);
        return set != null && !set.isEmpty();
    }

    // ── Versioning / 版本管理 ──

    /**
     * Allocate and return the next edit version for a graph.
     * 分配并返回一个图的下一个编辑版本号。
     *
     * <p>Version numbers start at 1 (initial state sentinel). The first op
     * applied will get version 2. Clients use the version to detect
     * conflicts and order concurrent edits deterministically.
     * 版本号从 1 开始（初始状态标记）。第一个应用的操作将获得版本号 2。
     * 客户端使用版本号检测冲突并对并发编辑进行确定性排序。</p>
     *
     * @param key the graph key / 图键
     * @return the newly assigned version number / 新分配的版本号
     */
    private static long nextVersion(GlobalPos key) {
        long v = editVersions.getOrDefault(key, 0L) + 1;
        editVersions.put(key, v);
        return v;
    }

    // ── Op log / 操作日志 ──

    /**
     * Append an applied operation to the graph's bounded operation log.
     * 将已应用的操作追加到图的有界操作日志中。
     *
     * <p>The log is kept at most {@link #MAX_OP_LOG} entries. Once full, the
     * oldest entry is evicted (FIFO). This log is intended for future
     * reconnection replay in Phase 4 — late-joining clients can catch up
     * without receiving a full graph resync.
     * 日志最多保留 {@link #MAX_OP_LOG} 条记录。满时移除最旧的记录（FIFO）。
     * 此日志旨在用于未来第四阶段的重连回放 — 后加入的客户端可以追赶进度
     * 而无需接收完整的图重同步。</p>
     *
     * @param key the graph key / 图键
     * @param op  the applied operation (with version already assigned)
     *            / 已应用的操作（已分配版本号）
     */
    // 包私有：headless 生命周期测试需要直接注入 opLog（applyOp 需要 ServerLevel 造不出来）。
    // Package-private: the headless lifecycle tests must inject opLogs directly (applyOp
    // needs a ServerLevel, which cannot be constructed headlessly).
    static void appendToLog(GlobalPos key, GraphOp op) {
        var log = opLogs.computeIfAbsent(key, kg -> new ArrayDeque<>());
        log.addLast(op);
        // Evict oldest entries when the log exceeds the cap — bounded memory use.
        // 日志超过上限时驱逐最旧的记录 — 确保内存使用有界。
        while (log.size() > MAX_OP_LOG) log.removeFirst();
    }

    // ── Core: applyOp / 核心：applyOp ──

    /** 编辑和导入共用。只为主图中真实存在的封装节点创建子图。
     *  Edits and imports can open a subgraph only on a live encapsulation in the main graph. */
    private static NodeGraph editTarget(NodeGraph root, int ownerNodeId) {
        if (root == null || ownerNodeId < 0) return root;
        var parent = root.findNode(ownerNodeId);
        if (parent == null || parent.type != NodeType.ENCAPSULATION) return null;
        if (parent.subGraph == null) parent.subGraph = new NodeGraph();
        return parent.subGraph;
    }

    // 限流和预检发生在常规校验之前。只向仍有权限的编辑者返回字段，不加载区块或创建子图。
    // Early drops precede normal validation. Only authorized editors may read a field, without loading or creating graphs.
    static void rejectUnapplied(ServerPlayer actor, GraphOp refused) {
        var level = actor.serverLevel();
        var pos = refused.graphPos();
        NodeGraph graph = null;
        if (refused.editVersion() > 0 && GraphEditCorrection.fieldOf(refused) != null
                && getEditors(level, pos).contains(actor.getUUID()) && level.hasChunkAt(pos)
                && ArPanelSessions.canReach(actor, pos)) {
            var target = io.github.y15173334444.create_schematic_compute.graph.EditSessionTargets.resolve(level.getBlockEntity(pos));
            if (target != null) graph = target.getNodeGraph();
            if (graph != null && refused.ownerNodeId() >= 0) {
                var parent = graph.findNode(refused.ownerNodeId());
                graph = parent != null && parent.type == NodeType.ENCAPSULATION ? parent.subGraph : null;
            }
        }
        PacketDistributor.sendToPlayer(actor,
            new GraphEditOpSyncPacket(GraphEditCorrection.reject(graph, refused, actor.getUUID())));
    }

    /** 换源回显可能晚于本地撤销，重新裁掉已恢复的外线。内外接线与拆线都按服务端顺序回显。
     *  A late swap can prune a locally restored wire. Echo both sides of the boundary in server order. */
    static boolean echoBoundaryWire(NodeGraph target, GraphOp op) {
        return (op.type() == OpType.ADD_CONN || op.type() == OpType.REMOVE_CONN)
            && NodeGraph.touchesEncap(target.findNode(op.fromId()), target.findNode(op.toId()));
    }

    /** 本地预览可能挡住对端的定型线或目标口的实际来源。被拒后按稳定身份只重放受影响的线。
     *  A preview can block a peer's type constraint or winning driver. Replay affected wires by stable ID. */
    static void replayPortWires(NodeGraph target, GraphOp op, java.util.function.Consumer<GraphOp> send) {
        if (op.type() != OpType.ADD_CONN || !echoBoundaryWire(target, op)) return;
        var from = target.findNode(op.fromId());
        boolean input = from != null && from.type == NodeType.ENCAP_INPUT;
        var to = target.findNode(op.toId());
        var pins = GraphOp.parseConnPinIds(op.stringValue());
        int slot = to == null ? -1 : pins != null && pins[1] != null ? to.inputPinIndex(pins[1]) : op.toPin();
        for (var wire : target.connections) {
            if ((input && wire.fromId == op.fromId()) || (wire.toId == op.toId() && wire.toPin == slot)) {
                send.accept(GraphOp.addConn(op.graphPos(), op.ownerNodeId(), wire.fromId, wire.fromPin,
                    wire.toId, wire.toPin, wire.fromPinId, wire.toPinId, op.actor()));
            }
        }
    }

    /**
     * Validate, apply, broadcast, and ack an edit op received from a client.
     * 验证、应用、广播并确认从客户端收到的编辑操作。
     *
     * @param level  the server level / 服务器世界
     * @param pos    the block entity position / 方块实体坐标
     * @param op     the incoming operation (from client) / 传入的操作（来自客户端）
     * @param actor  the player who sent the op / 发送操作的玩家
     */
    public static void applyOp(ServerLevel level, BlockPos pos, GraphOp op, ServerPlayer actor) {
        var gk = key(level, pos);

        // 1. Get BE and graph / 获取方块实体和图
        // 早退不再静默：回 REJECT 让客户端归还待 ACK 计数（静默丢弃会把整图同步守卫闩死，
        // 并让"上传失败"无迹可查）。
        // Early-outs are no longer silent: send REJECT so the client returns its pending-ACK
        // count (a silent drop latches the full-sync guard and leaves "upload failed" untraceable).
        var gbe = io.github.y15173334444.create_schematic_compute.graph.EditSessionTargets.resolve(level.getBlockEntity(pos));
        if (gbe == null) {
            PacketDistributor.sendToPlayer(actor, new GraphEditOpSyncPacket(GraphOp.reject(op, actor.getUUID())));
            return;
        }
        var graph = gbe.getNodeGraph();
        // 2. Route to a verified subgraph / 路由到验证过的子图
        var targetGraph = editTarget(graph, op.ownerNodeId());
        if (targetGraph == null) {
            PacketDistributor.sendToPlayer(actor, new GraphEditOpSyncPacket(GraphOp.reject(op, actor.getUUID())));
            return;
        }

        // 2b. Admission gate (P2-7 server-side admission + K10 server-side count cap,
        //     2026-10-31 ruling): the ADD_NODE family is checked before creation against
        //     the host allowlist ∪ the load-time census — a modified client can no longer
        //     push menu-excluded types into any host, and graphs saved under older
        //     allowance versions keep working. Opaque placeholders can only come from a host save.
        //     REJECT uses the existing receipt path. The client rolls back its optimistic state per
        //     type (GraphRemoteApplier). Every other non-add op passes the gate straight —
        //     the one exception being customNodeId wire hygiene (public-API wave 1): on any
        //     op the field may only ride the CUSTOM sentinel, smuggled copies are refused.
        // 2b. 准入门（P2-7 准入服务端化 + K10 数量上限服务端化，2026-10-31 拍板）：ADD_NODE
        //     家族在创建前按宿主名单 ∪ 装载普查放行——改包客户端塞不进菜单外类型，旧版本
        //     名单下保存的图照常工作。原始占位数据只能从宿主存档加载。
        //     REJECT 走既有回执，客户端按类型回滚本地乐观态
        //     （GraphRemoteApplier）；其余非加点 op 过门直行——唯一例外是 customNodeId
        //     协议卫生（公开 API 波 1）：任何 op 上该字段只许随 CUSTOM 哨兵同现，走私即拒。
        String admission = NodeAdmission.violation(
            op, gbe.nodeAllowance(), gbe.loadTimeNodeTypes(), gbe.loadTimeCustomIds(), targetGraph);
        if (admission != null) {
            LOGGER.debug("[GraphEdit] rejected (admission: {}) op={} from {}",
                admission, op.type(), actor.getName().getString());
            PacketDistributor.sendToPlayer(actor, new GraphEditOpSyncPacket(GraphOp.reject(op, actor.getUUID())));
            return;
        }

        // 3. Validate structural ops / 验证结构操作
        // Server-side validation prevents desync: if a client sends a stale op
        // referencing already-deleted nodes or creating cycles, we reject it
        // before it corrupts the authoritative graph state.
        // 服务端验证防止不同步：如果客户端发送的操作引用了已删除的节点或会创建循环，
        // 我们在其破坏权威图状态之前就拒绝它。
        if (op.type() == OpType.ADD_CONN) {
            // 已删除或占位的端点不能新接线。发版本号和广播前拒绝，删线不受此限。
            // Reject deleted or unavailable endpoints before versioning and broadcast. Allow removal.
            if (!OpExecutor.canConnectNodes(targetGraph, op.fromId(), op.toId())
                    || targetGraph.wouldCreateCycle(op.fromId(), op.toId())
                    || !OpExecutor.encapWireAllowed(targetGraph, op)) {
                PacketDistributor.sendToPlayer(actor, new GraphEditOpSyncPacket(GraphOp.reject(op, actor.getUUID())));
                replayPortWires(targetGraph, op,
                    wire -> PacketDistributor.sendToPlayer(actor, new GraphEditOpSyncPacket(wire)));
                // 失效线不能通过普通 ADD_CONN 恢复。 / Inactive wires cannot be replayed as ordinary adds.
                if (targetGraph.hasInactiveInput(op.toId(), op.toPin())) gbe.requestFullSync();
                return;
            }
        }

        // 3b. 执行器层同一纪律（评审 Standards-2）：引用不存在目标节点的 op 不再静默 no-op 照发 ACK，
        //     一律 REJECT —— 客户端据此归还待 ACK 计数并按类型回滚本地乐观态。ADD_NODE /
        //     ADD_NODE_REQUEST 的语义就是创建节点，不适用目标存在性检查。
        // Executor-level discipline: an op whose target node is missing no longer no-ops with an
        // ACK — it is REJECTED so the client returns the pending count and rolls back per type.
        // ADD_NODE / ADD_NODE_REQUEST create the node, so the existence check does not apply.
        if (op.type() != OpType.ADD_NODE && op.type() != OpType.ADD_NODE_REQUEST
            && op.targetNodeId() > 0 && targetGraph.findNode(op.targetNodeId()) == null) {
            PacketDistributor.sendToPlayer(actor, new GraphEditOpSyncPacket(GraphOp.reject(op, actor.getUUID())));
            return;
        }

        // 4. ADD_NODE_REQUEST: server allocates real ID → ACK originator → broadcast to others
        // 4. ADD_NODE_REQUEST: 服务端分配真实 ID → 确认发起者 → 广播给其他人
        //
        // Two-phase: the client sends a temporary request ID. The server
        // allocates a permanent positive ID, ACKs the mapping back to the
        // originator, and broadcasts a real ADD_NODE to everyone else.
        // This prevents ID collisions when multiple editors add nodes concurrently.
        // 两阶段机制：客户端发送临时请求 ID，服务端分配永久正数 ID，
        // 将映射通过 ACK 发回给发起者，并将真实的 ADD_NODE 广播给所有其他人。
        // 这防止了多个编辑者同时添加节点时的 ID 冲突。
        if (op.type() == OpType.ADD_NODE_REQUEST) {
            var node = OpExecutor.apply(targetGraph, op);
            long version = nextVersion(gk);
            // ACK carries the tempId→realId mapping so the originator can
            // replace its placeholder with the authoritative node ID.
            // ACK 携带 tempId→realId 映射，使发起者可以用权威节点 ID 替换其占位符。
            PacketDistributor.sendToPlayer(actor,
                new GraphEditAckPacket(pos, op.tempId(), node.id, version));
            var broadcastOp = op.assignedNode(node, version);
            var syncPkt = new GraphEditOpSyncPacket(broadcastOp);
            var editors = getEditors(level, pos);
            for (var editorId : editors) {
                // Skip originator — they already got the ACK with the real ID.
                // 跳过发起者 — 他们已经通过 ACK 收到了真实 ID。
                if (editorId.equals(actor.getUUID())) continue;
                var editorPlayer = level.getServer().getPlayerList().getPlayer(editorId);
                if (editorPlayer != null) PacketDistributor.sendToPlayer(editorPlayer, syncPkt);
            }
            // AR 面板旁观中继（批 2）：只读副本给「正在追踪绑定该图面板」的玩家，不进会话。
            // AR panel spectator relay (batch 2): a read-only copy to the players tracking a
            // panel bound to this graph; they do not join the session.
            ArPanelOpRelay.relay(level, pos, editors, syncPkt);
            appendToLog(gk, broadcastOp);
            // addNode 已通知目标图。若改的是子图，父图只需重新定位外部连线（见步骤 9）。
            // addNode already signalled the target graph. Only refresh outer wires for subgraphs (step 9).
            if (targetGraph != graph) graph.invalidateTopo();
            if (gbe instanceof CoalescedFullSync cfs) cfs.requestFullSync();
            markDirty(gbe);
            return;
        }

        // 5. Execute / 执行
        // SET_SONG：曲目字节住 BlobRegistry（op 只带引用），执行会 poll 消费——
        // 先 peek 留底，供 6 步广播给其他编辑者（同引用 blobId，先分片后 op）。
        // SET_SONG: song bytes live in BlobRegistry (the op carries only the reference) and
        // apply consumes them via poll — peek a copy first for the step-6 broadcast to other
        // editors (same blobId reference; chunks go out before the referencing op).
        // SET_DISPLAY_TEXT：记下改名前的频道名 —— 应用后做 BUS_OUT 频道迁移（6c）。
        // Capture the pre-rename channel name — the BUS_OUT channel migration (6c) runs after apply.
        var renameTarget = op.type() == OpType.SET_DISPLAY_TEXT ? targetGraph.findNode(op.targetNodeId()) : null;
        String preRenameName = renameTarget != null ? renameTarget.signalName : null;
        byte[] songBytes = op.type() == OpType.SET_SONG
            ? io.github.y15173334444.create_schematic_compute.network.BlobRegistry.peek(op.blobRefId())
            : null;
        var affected = OpExecutor.apply(targetGraph, op);
        // 只有 TEXT 用 null 表示拒绝。拒绝的编辑不分配版本、不广播、不记入操作日志。
        // Only TEXT uses null here to signal refusal. Skip versioning, broadcast and logging.
        if (op.type() == OpType.SET_CUSTOM_TEXT && affected == null) {
            PacketDistributor.sendToPlayer(actor,
                new GraphEditOpSyncPacket(GraphEditCorrection.reject(targetGraph, op, actor.getUUID())));
            return;
        }
        // TOGGLE_CUR_STATE：params[1] 镜像刚被 OpExecutor 翻转，这里把它落地到运行时
        // 触发器映射（编辑区显示与求值种子的权威面）并即时差分广播 —— 图停止运行时 BE tick
        // 早退不做 broadcastFlipflopDiff，不补发则各端 UI 要等下次运行才看到切换。
        // TOGGLE_CUR_STATE: OpExecutor just flipped the params[1] mirror — land it into the
        // runtime trigger map (the authoritative face for edit-panel display and the eval
        // seed) and broadcast the diff now: while the graph is stopped the BE tick returns
        // early without broadcastFlipflopDiff, so without this push no UI would see the
        // toggle until the next run.
        if (op.type() == OpType.TOGGLE_CUR_STATE) {
            gbe.applyCurrentState(op.ownerNodeId(), op.targetNodeId());
        }
        // After sub-graph edits, refresh the parent graph's topology half (input cache
        // included) so that the server-side evaluator uses correct ENCAP pin→index
        // mappings — never the redraw half (see the note at step 9).
        // 子图编辑后补父图的拓扑半边（内含输入缓存重建），使服务端评估器使用正确的
        // ENCAP 引脚→索引映射——不发渲染半边（见步骤 9 的说明）。
        if (targetGraph != graph) graph.invalidateTopo();
        // Assign version AFTER applying — the op is already committed to graph
        // state, so the version reflects the definitive order.
        // 在应用之后分配版本号 — 操作已提交到图状态，版本号反映最终顺序。
        long version = nextVersion(gk);

        // 6. Broadcast to other editors / 广播给其他编辑者
        // Rebuild GraphOp with the server-assigned version. The client's version
        // field is ignored — the server is the single source of truth for ordering.
        // 使用服务端分配的版本号重建 GraphOp。客户端版本字段被忽略 — 服务端是排序的唯一权威来源。
        var broadcastOp = new GraphOp(
            op.type(), op.graphPos(), op.ownerNodeId(), op.targetNodeId(),
            op.tempId(), op.nodeType(), op.x(), op.y(),
            op.fromId(), op.fromPin(), op.toId(), op.toPin(),
            op.paramIndex(), op.paramValue(), op.stringValue(),
            op.colorBg(), op.colorBorder(), op.colorText(),
            op.sortB(), op.bands(), op.keyIndex(), op.imageFrameIndex(),
            op.hotbarSlot(), op.itemStack(),
            version, op.actor(), op.blobRefId(), op.imageData(),
            op.customNodeId()
        );
        var syncPkt = new GraphEditOpSyncPacket(broadcastOp);
        var editorsOuter = getEditors(level, pos);
        boolean echoWire = echoBoundaryWire(targetGraph, op);
        for (var editorId : editorsOuter) {
            if (editorId.equals(actor.getUUID()) && !echoWire) continue;
            var editorPlayer = level.getServer().getPlayerList().getPlayer(editorId);
            if (editorPlayer == null) continue;
            // SET_SONG：先补发曲目分片（同 blobId 供接收端重组），再发引用它的 op
            // SET_SONG: forward the song chunks first (same blobId for reassembly), then the op
            if (songBytes != null) {
                io.github.y15173334444.create_schematic_compute.network.BlobPacketHandler.sendChunksTo(
                    editorPlayer, pos, op.targetNodeId(), op.blobRefId(), songBytes);
            }
            PacketDistributor.sendToPlayer(editorPlayer, syncPkt);
        }
        // AR 面板旁观中继（批 2）：同上——MOVE_NODE 等广播 op 的只读副本给面板追踪者。
        // AR panel spectator relay (batch 2): as above — a read-only copy of the broadcast op
        // (MOVE_NODE included) for the panel's trackers.
        ArPanelOpRelay.relay(level, pos, editorsOuter, syncPkt, songBytes);

        // 先发改名操作，再按新名字同步冲突。 / Deliver the rename before conflicts keyed by the new name.
        // 6c. BUS_OUT 改名/首次命名：频道条目与频段定义随名字迁移（用户症状：改名后有时丢频道
        //     致 BUS_IN 查找不到，重拉权威图名称仍在 —— 名称在节点上，丢的是频道注册）。
        //     注册只在宿主首 tick 跑一次，不迁移则 CHANNELS 新名无条目；"" → 新名 同样覆盖
        //     （新建 BUS_OUT 后首次命名是同一根因）。
        // BUS_OUT rename / first naming: migrate the channel entry and band definitions with the
        // name (user symptom: the channel is sometimes lost after a rename and BUS_IN cannot find
        // it, yet re-pulling the authoritative graph shows the name intact — the name lives on the
        // node; what is lost is the channel registration). Registration runs once per host
        // lifetime, so without a migration the new name has no CHANNELS entry; "" → new is the
        // same root cause (naming a freshly added BUS_OUT).
        if (renameTarget != null && renameTarget.type == io.github.y15173334444.create_schematic_compute.graph.NodeType.BUS_OUT
            && preRenameName != null && !preRenameName.equals(renameTarget.signalName)) {
            var reg = io.github.y15173334444.create_schematic_compute.network.BusChannelHelper
                // ownerNodeId = op 既有图域语义（主图 -1 / 子图 = 承载 ENC 节点 id）——
                // 迁移的释放与重注册 owner 键带图域（known-open-issues 条目『频道清理残余豁口』①）。
                // ownerNodeId = the op's existing graph-domain semantics (main graph -1 / a
                // sub-graph = the hosting ENC node's id) — the migration's release and
                // re-registration owner keys carry the domain.
                .applyBusOutRename(targetGraph, pos, renameTarget, preRenameName, op.ownerNodeId(), level);
            if (reg.anyConflictChanged()) gbe.requestFullSync();
        }

        // 6b. BUS_IN 改名：频段列表由服务端**唯一解析**，并作为一条权威 SET_BANDS 下发给
        //     **全部编辑者（含发起者）**。各端于是只应用同一个值，不再各自查本地频段注册表
        //     —— 这正是「同一 BUS_IN 在不同客户端显示不同频段图」的成因（issue #11）。
        //     服务端也走同一条 SET_BANDS 应用路径，因此服务端与客户端的剪线行为一致。
        //     BUS_IN rename: the band list is resolved once here (the single server-side
        //     resolution point) and pushed to **every editor including the originator** as an
        //     authoritative SET_BANDS, so all sides apply the same value instead of each
        //     resolving against its own band registry — the cause of "the same BUS_IN shows a
        //     different band graph on different clients" (issue #11). The server also goes
        //     through the same SET_BANDS path, so its connection pruning matches the clients'.
        if (op.type() == OpType.SET_DISPLAY_TEXT && targetGraph != null) {
            var renamed = targetGraph.findNode(op.targetNodeId());
            if (renamed != null
                && renamed.type == io.github.y15173334444.create_schematic_compute.graph.NodeType.BUS_IN
                && !renamed.signalName.isEmpty()) {
                var resolved = io.github.y15173334444.create_schematic_compute.network.BusChannelHelper
                    .resolveBusInBands(targetGraph, renamed, renamed.signalName);
                var current = renamed.signalBands != null ? renamed.signalBands : java.util.List.of();
                // 只在改名真的导致频段变化时才产生权威 SET_BANDS —— #11 的原话就是「改名导致
                // 频段变化时」。列表相同时 OpExecutor 的未变守卫本来就会把应用变成空操作，
                // 但版本号 bump、操作日志与给全部编辑者的广播照付不误，整段链路是浪费。
                // Produce the authoritative SET_BANDS only when the rename actually changes the
                // bands — literally what #11 asks for. With an identical list, OpExecutor's
                // unchanged-guard would turn the apply into a no-op anyway, yet the version bump,
                // the log entry and the broadcast to every editor would all still be paid.
                if (!resolved.equals(current)) {
                    var bandApply = new GraphOp(
                        OpType.SET_BANDS, op.graphPos(), op.ownerNodeId(), renamed.id,
                        0, null, 0f, 0f,
                        0, 0, 0, 0,
                        0, 0f, null,
                        0, 0, 0,
                        0, resolved, 0, 0,
                        0, net.minecraft.world.item.ItemStack.EMPTY, 0L, op.actor()
                    );
                    // Apply locally first (same path as clients), then broadcast with a real version.
                    // 先在服务端本地应用（与客户端同一条路径），再用真实版本号广播。
                    OpExecutor.apply(targetGraph, bandApply);
                    long bandVersion = nextVersion(gk);
                    var bandBroadcast = new GraphOp(
                        OpType.SET_BANDS, op.graphPos(), op.ownerNodeId(), renamed.id,
                        0, null, 0f, 0f,
                        0, 0, 0, 0,
                        0, 0f, null,
                        0, 0, 0,
                        0, resolved, 0, 0,
                        0, net.minecraft.world.item.ItemStack.EMPTY, bandVersion, op.actor()
                    );
                    var bandPkt = new GraphEditOpSyncPacket(bandBroadcast);
                    for (var editorId : editorsOuter) {
                        // 注意：这里**不跳过发起者** —— 该值是服务端算出来的，发起者本地并没有
                        // 算出同一个值，必须收到它以完成收敛。
                        // Note: the originator is deliberately NOT skipped here — this value is
                        // computed by the server, so the originator has not computed the same value
                        // and must receive it in order to converge.
                        var editorPlayer = level.getServer().getPlayerList().getPlayer(editorId);
                        if (editorPlayer != null) PacketDistributor.sendToPlayer(editorPlayer, bandPkt);
                    }
                    // 面板旁观者也需要服务端计算的最终频段。 / Panel viewers need the resolved bands too.
                    ArPanelOpRelay.relay(level, pos, editorsOuter, bandPkt);
                    appendToLog(gk, bandBroadcast);
                }
                // 非编辑者的图副本没有 op 通道（改名 op 只在会话内广播）：改名与新频段统一由
                // **合并版全量同步**带过去。这与第 10 步对显示类 op 的既有处理一致 —— 那里只覆盖
                // Monitor 宿主，这里把 BUS_IN 改名补齐到全部宿主。收敛（convergeBusInBands）此刻
                // 对服务端副本无 diff 可推（SET_BANDS 已直接更新了它）—— 正是审查指出的
                // 「非编辑者过期到下次整图同步」缝隙的补法；requestFullSync 按 40 tick 宽限合并，
                // 连续改名不会炸带宽。
                // Non-editors' graph copies have no op channel (the rename op only broadcasts
                // inside the session): the rename and its new bands reach them through a
                // **coalesced full sync** instead. This mirrors step 10's existing treatment of
                // display-affecting ops — which covers only the Monitor host — and extends it to
                // every host for BUS_IN renames. The convergence has no diff left to push (the
                // SET_BANDS above already updated the server copy) — this closes the "stale until
                // the next whole-graph sync" gap the review flagged; requestFullSync coalesces
                // over the 40-tick grace, so rename bursts cost nothing.
                gbe.requestFullSync();
            }
        }

        // 7. Ack to originator / 确认给发起者
        PacketDistributor.sendToPlayer(actor,
            new GraphEditAckPacket(pos, 0, 0, version));

        // 8. Log / 记录日志
        appendToLog(gk, broadcastOp);

        // 9. Mark dirty / 标记脏数据
        // Note: NO unconditional bumpGeneration() here. Whether the generation bumps is
        // decided by OpExecutor.apply per-op semantics — structural ops bump internally
        // (addNode/removeNode/addConnection/removeConnection), eval-affecting SET_* ops
        // bump explicitly, visual-only ops (MOVE_NODE, SET_ZORDER, SET_COMMENT_*) do not.
        // An unconditional parent bump here made every drag op (up to 20Hz) recompile the
        // evaluator (recompileEvaluatorFull → runtimeState.clear() wipes DELAY/flipflop/
        // pulse/PID) and rebuild every expanded EditState on clients. Sub-graph ops also
        // must NOT bump the parent: sub-evaluator staleness is tracked per-subgraph by
        // GraphEvaluator.subGraphGenerations, and ENCAP pin re-mapping is handled by the
        // invalidateTopo() call above (the input-cache rebuild included).
        // 注意：这里不再无条件 bumpGeneration()。代际是否递增由 OpExecutor.apply 按 op 语义
        // 决定——结构 op 内部 bump（addNode/removeNode/addConnection/removeConnection）、
        // 影响求值的 SET_* 显式 bump、纯视觉 op（MOVE_NODE、SET_ZORDER、SET_COMMENT_*）不 bump。
        // 此前的无条件父图 bump 使每次拖拽 op（最高 20Hz）都重编译求值器
        //（recompileEvaluatorFull → runtimeState.clear() 清空 DELAY/flipflop/pulse/PID）
        // 并在客户端重建全部展开节点的编辑区。子图 op 同样不能 bump 父图：子求值器陈旧检测
        // 由 GraphEvaluator.subGraphGenerations 按子图代际完成，ENCAP 引脚重映射由上面的
        // invalidateTopo()（内含输入缓存重建）负责。
        markDirty(gbe);
        // 10. For display-affecting ops, trigger a block update so tracking clients
        //     (including players without the UI open) get the latest graph via getUpdateTag().
        // 10. 对于影响显示的操作，触发放块更新，使跟踪客户端
        //     （包括未打开 UI 的玩家）通过 getUpdateTag() 获取最新图。
        if (op.type() == io.github.y15173334444.create_schematic_compute.graph.OpType.SET_DISPLAY_LAYOUT
            || op.type() == io.github.y15173334444.create_schematic_compute.graph.OpType.SET_LAYER_INDEX
            || op.type() == io.github.y15173334444.create_schematic_compute.graph.OpType.SET_PARAM
            || op.type() == io.github.y15173334444.create_schematic_compute.graph.OpType.SET_DISPLAY_TEXT
            || op.type() == io.github.y15173334444.create_schematic_compute.graph.OpType.SET_TEXT_COLOR
            || op.type() == io.github.y15173334444.create_schematic_compute.graph.OpType.SET_IMAGE_PIXELS
            || op.type() == io.github.y15173334444.create_schematic_compute.graph.OpType.SET_IMAGE_FRAME_TOGGLE
            || op.type() == io.github.y15173334444.create_schematic_compute.graph.OpType.SET_IMAGE_SIZE
            || op.type() == io.github.y15173334444.create_schematic_compute.graph.OpType.SET_BLOCK_NAME
            || op.type() == io.github.y15173334444.create_schematic_compute.graph.OpType.ADD_NODE
            || op.type() == io.github.y15173334444.create_schematic_compute.graph.OpType.REMOVE_NODE) {
            if (gbe instanceof CoalescedFullSync cfs) {
                // 限流版全量同步：拖拽流 20Hz 的显示 op 只推 ~0.5Hz 全图 NBT（避免带宽爆炸）；
                // 编辑者仍经 op 广播实时同步，非编辑者由下一次 flushPendingFullSync 拿到最新图。
                // Coalesced full sync: 20Hz display-drag ops push the full graph NBT at ~0.5Hz
                // (no bandwidth bomb); editors still sync in real time via op broadcast, and
                // non-editors receive the latest graph from the next flushPendingFullSync().
                cfs.requestFullSync();
            }
        }
    }

    /**
     * Mark the block entity dirty so the chunk is saved to disk.
     * 标记方块实体为脏数据以便区块保存到磁盘。
     *
     * <p>This ensures graph state changes persist across server restarts.
     * Without this call, Minecraft would skip saving the chunk because it
     * sees no block-level state change.
     * 这确保图状态变更在服务端重启后持续存在。没有此调用，
     * Minecraft 会因为没有检测到方块级状态变更而跳过保存该区块。</p>
     *
     * @param gbe the graph block entity whose state changed / 状态发生变更的图方块实体
     */
    /**
     * 图文件导入落地（服务端权威，plan：docs/sidebar-file-system-plan.md §5.2）。全有或全无：
     * blob 取回 → 解析 → 严格同型（新格式件；兼容件无戳免检）→ 逐节点准入（名单 ∪ 装载普查，
     * 作用域放行 ENCAP_INPUT/OUTPUT）→ 落图（服务端分配 id + 环校验，任一失败整包回滚）→
     * 落盘 + 全量同步。不进 op 流（无逐节点 op、无撤销记账——导入本身不可 Ctrl+Z，删除管线
     * 照常可用），也不进 opLogs（纯审计面只记 op）。
     * <p>Graph-file import landing (server-authoritative, all-or-nothing): blob retrieval →
     * parse → strict same-type (new-format files only; legacy files carry no stamp) →
     * per-node admission (allowlist ∪ load census, sub-graph scope admits ENCAP_INPUT/OUTPUT)
     * → insertion (server-assigned ids + cycle checks, whole-batch rollback on any failure)
     * → persist + full sync. Not op-flow (no per-node ops, no undo bookkeeping — the import
     * itself is not Ctrl+Z-able while the delete pipeline stays available) and not opLogs
     * (the audit face records ops only).
     *
     * @return null = 成功；否则拒绝原因（回执给导入者） / null on success, else the refusal
     *         reason (surfaced to the importer).
     */
    public static String applyGraphImport(ServerLevel level, BlockPos pos, ServerPlayer importer,
                                          EditSessionTarget gbe, int ownerNodeId,
                                          int anchorX, int anchorY, int blobId) {
        byte[] bytes;
        BlobRegistry.beginOwnerScope(importer.getUUID());
        try {
            bytes = BlobRegistry.poll(blobId);
        } finally {
            BlobRegistry.endOwnerScope();
        }
        if (bytes == null || bytes.length == 0) return "blob missing";
        return applyGraphImportBytes(level.registryAccess(), gbe, ownerNodeId, anchorX, anchorY, bytes);
    }

    /**
     * 导入落地的纯核（blob / level 边缘剥离后可无头直测）：字节解析 → 严格同型 → 准入 →
     * 落图 → 落盘 + 全量同步。
     * <p>The import landing's pure core (blob / level edges stripped; headless-testable):
     * byte parsing → strict same-type → admission → insertion → persist + full sync.
     *
     * @return null = 成功；否则拒绝原因 / null on success, else the refusal reason.
     */
    public static String applyGraphImportBytes(net.minecraft.core.HolderLookup.Provider registries,
                                               EditSessionTarget gbe, int ownerNodeId,
                                               int anchorX, int anchorY, byte[] bytes) {
        net.minecraft.nbt.CompoundTag root;
        try (var in = new java.io.ByteArrayInputStream(bytes)) {
            root = net.minecraft.nbt.NbtIo.readCompressed(in,
                net.minecraft.nbt.NbtAccounter.create(8 * 1024 * 1024));
        } catch (Exception e) {
            return "unreadable: " + e.getMessage();
        }
        io.github.y15173334444.create_schematic_compute.graph.GraphFileFormat.ParsedFile parsed;
        try {
            parsed = io.github.y15173334444.create_schematic_compute.graph.GraphFileFormat
                .parseFile(root, registries);
        } catch (Exception e) {
            return "bad format: " + e.getMessage();
        }
        // 严格同型（服务端权威验证：以文件内类型戳为准，改文件名绕不过）。
        // Strict same-type (the authoritative check reads the in-file stamp — renaming the
        // file cannot bypass it).
        var allowance = gbe.nodeAllowance();
        if (!parsed.legacy()) {
            String hostType = allowance != null
                ? io.github.y15173334444.create_schematic_compute.graph.GraphFileFormat.shortBlockType(allowance)
                : null;
            if (!parsed.sourceShortType().equals(hostType))
                return "type mismatch: " + parsed.sourceShortType() + " vs " + hostType;
        }
        var graph = gbe.getNodeGraph();
        var target = editTarget(graph, ownerNodeId);
        if (target == null) return "encap missing";
        // 准入（与 NodeAdmission.violation 同法：名单 ∪ 装载普查拼装谓词）。
        // Admission (the NodeAdmission.violation shape: the allowlist ∪ census predicate).
        String admission = io.github.y15173334444.create_schematic_compute.graph.GraphFileFormat
            .validateFragmentAdmission(parsed.fragment(),
                t -> NodeAdmission.admits(t, allowance, gbe.loadTimeNodeTypes()),
                allowance != null ? allowance.hostKey() : null,
                ownerNodeId >= 0, gbe.loadTimeCustomIds());
        if (admission != null) return admission;
        // 落图（id 换发 / 锚点偏移 / 环校验 / 全有或全无）。
        // Insertion (id remap / anchor offset / cycle checks / all-or-nothing).
        String insert = io.github.y15173334444.create_schematic_compute.graph.GraphFileFormat
            .insertFragment(target, parsed.fragment(), anchorX, anchorY);
        if (insert != null) return insert;
        if (target != graph) graph.invalidateTopo();
        markDirty(gbe);
        gbe.requestFullSync();
        return null;
    }

    private static void markDirty(EditSessionTarget gbe) {
        // 形参收窄（反向包边解环 2026-10-31）：落盘脏标只需 setChanged——旧签名的
        // GraphBlockEntity 形参纯属名义（方法体本就上转 BlockEntity 调 setChanged）。
        // Param narrowing (reverse package-edge cycle break, 2026-10-31): the dirty mark
        // only needs setChanged — the old GraphBlockEntity param was purely nominal.
        gbe.setChanged();
    }

    // ── Cleanup / 清理 ──

    /**
     * Call on server stopping to clear all in-memory state.
     * 服务端停止时调用以清除所有内存状态。
     *
     * <p>All {@code static} maps are cleared. On the next tick a new server
     * instance will start with a clean registry. This is a hard reset — no
     * state is preserved across server restarts through this registry.
     * 清除所有 {@code static} 映射。下一个 tick 启动的新服务端实例
     * 将以干净的注册表开始。这是硬重置 — 通过此注册表无法在服务端重启间保留状态。</p>
     */
    public static void clearAll() {
        editors.clear();
        editVersions.clear();
        opLogs.clear();
    }

    // ── 测试观察钩子（包私有，仅供 headless 回归测试；生产代码不读）──
    // Test observability hooks (package-private, for headless regression tests only;
    // production code never reads them).
    /** @return the session's current version seed, or null when reclaimed / 会话的版本种子，回收后为 null */
    static Long peekVersion(GlobalPos graphKey) { return editVersions.get(graphKey); }
    /** @return the session's op log, or null when reclaimed / 会话的 opLog，回收后为 null */
    static Deque<GraphOp> peekOpLog(GlobalPos graphKey) { return opLogs.get(graphKey); }
    /** @return true when any of the three session maps still holds the key / 三张会话表任一仍持有该键时为 true */
    static boolean isSessionTracked(GlobalPos graphKey) {
        return editors.containsKey(graphKey) || editVersions.containsKey(graphKey) || opLogs.containsKey(graphKey);
    }
}
