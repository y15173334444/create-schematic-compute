package io.github.y15173334444.create_schematic_compute.network;

import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.*;
import io.github.y15173334444.create_schematic_compute.blocks.GraphBlockEntity;

/**
 * Shared bus channel lifecycle methods, extracted from the four
 * GraphBlockEntity implementations to eliminate ~160 lines of duplication.
 * <p>共享总线频道生命周期方法，从四个 GraphBlockEntity 实现中提取，消除了约 160 行重复代码。</p>
 *
 * <p>All methods are safe to call on either side; they no-op on the client
 * and when {@code level} is null.
 * 所有方法可在任意端安全调用；在客户端和 level 为 null 时为空操作。</p>
 */
public final class BusChannelHelper {

    private BusChannelHelper() {}

    // ── Channel registration / unregistration / 频道注册 / 取消注册 ──────────────

    /** 频道注册结果：冲突旗标是否有变化（调用方触发全量同步）+ 需要广播频段定义的频道名。
     *  Channel registration result: whether any conflict flag changed (caller triggers a full
     *  sync) and the channel names whose band definitions need broadcasting. */
    public record ChannelRegistration(boolean anyConflictChanged, java.util.List<String> bandBroadcasts) {}

    /** Register every BUS_OUT node in {@code graph} with {@link SignalBus#registerChannel}.
     *  将 graph 中每个 BUS_OUT 节点注册到 SignalBus.registerChannel。
     *  On success also immediately syncs bands to {@code BAND_REGISTRY} so that
     *  other clients' editors can detect cross-block conflicts before the next tick.
     *  成功时立即将频段同步到 BAND_REGISTRY，使其他客户端编辑器能在下个 tick 前检测跨方块冲突。
     *  <p>键访问发生在宿主维度作用域内（§6.4 步骤 2 隔离修复）：本方法可在宿主 tick 体之外被调
     *  （BE 生命周期、引擎接管），自带作用域使这些路径不依赖调用方记得设作用域；tick 体已在
     *  作用域内时恢复先前值即回原样（嵌套安全）。</p>
     *  <p>Key access runs inside the host's dimension scope (the §6.4 step-2 isolation fix): this
     *  method is callable outside the host's tick body (BE lifecycle, engine adoption), so it
     *  carries its own scope and these paths never depend on the caller remembering to set one;
     *  when the tick body already set the scope, restoring the previous value is a no-op
     *  (nesting-safe).</p>
     *  @return true if at least one node changed conflict state (caller triggers a full sync) / 若至少一个节点的冲突状态变化则返回 true（调用方应触发完整同步） */
    public static boolean registerChannels(NodeGraph graph, BlockPos pos, @Nullable Level level) {
        if (level == null || level.isClientSide() || graph == null) return false;
        String prev = SignalBus.beginDimensionScope(level.dimension().location().toString());
        try {
            var reg = registerGraphChannels(graph, pos, -1, level);
            if (level instanceof ServerLevel sl) broadcastBandDefinitions(sl, pos, reg.bandBroadcasts());
            return reg.anyConflictChanged();
        } finally {
            SignalBus.endDimensionScope(prev);
        }
    }

    /** 注册内核（无 Level 判定、无客户端广播）：供首 tick 注册与 BUS_OUT 改名迁移共用，
     *  幂等 —— 同 owner 同 map 重复注册无副作用。返回需广播的频段频道名与冲突旗标变化。
     *  Registration core (no level gate, no client broadcast): shared by the first-tick
     *  registration and the BUS_OUT rename migration; idempotent — a same-owner same-map
     *  re-registration is a no-op. Returns the band broadcasts and conflict-flag changes. */
    static ChannelRegistration registerGraphChannels(NodeGraph graph, BlockPos pos) {
        return registerGraphChannels(graph, pos, -1);
    }

    /** 注册内核的图域形参版：主图遍历传 -1（二参重载的同义形态），封装子图传承载它的
     *  ENCAP 节点 id——owner 键带图域后，主图/子图 id 撞号不再被误判为同 owner 重注册
     *  （known-open-issues 条目『频道清理残余豁口』①）。
     *  The graph-domain form of the registration core: main-graph walks pass -1 (the 2-arg
     *  overload's synonym), an encapsulation sub-graph passes the hosting ENC node's id —
     *  with the graph domain on the owner key, main/sub id collisions no longer pose as
     *  same-owner re-registrations (register entry "residual channel cleanup gaps", part 1). */
    static ChannelRegistration registerGraphChannels(NodeGraph graph, BlockPos pos, int ownerNodeId) {
        return registerGraphChannels(graph, pos, ownerNodeId, null);
    }

    /** 冲突只在权威值改变时下发。无世界的编辑器预览与测试保留原有本地行为。
     *  Relay only actual authority changes. Worldless editor previews and tests stay local. */
    private static boolean setConflict(GraphNode node, boolean conflict, BlockPos pos, int ownerNodeId,
                                       @Nullable Level level) {
        if (node.busConflict == conflict) return false;
        node.busConflict = conflict;
        if (level instanceof ServerLevel sl) ArPanelLiveSync.sendConflict(sl, pos, ownerNodeId, node);
        return true;
    }

    private static ChannelRegistration registerGraphChannels(NodeGraph graph, BlockPos pos, int ownerNodeId,
                                                               @Nullable Level level) {
        boolean anyConflict = false;
        var broadcasts = new java.util.ArrayList<String>();
        for (var n : graph.nodes) {
            if (n.type == NodeType.BUS_OUT && !n.signalName.isEmpty()) {
                if (n.busInternalMap == null) n.busInternalMap = new HashMap<>();
                boolean ok = SignalBus.registerChannel(n.signalName, n.busInternalMap,
                    new ChannelOwner(pos, ownerNodeId, n.id));
                // 注：此处不做"过时 owner 强制清理"——注册失败只标冲突，所有权保持
                // "首个注册者获胜"稳定语义。残留 owner 回收由 recoverConflictedChannels
                // 的 chunk-loaded 超时机制处理（见下方），避免误杀其他方块存活的同名牌。
                // Note: no stale-owner force-cleanup here — a failed registration only
                // marks conflict, preserving stable first-registrant-wins semantics.
                // Residual-owner reclamation is handled by recoverConflictedChannels'
                // chunk-loaded timeout, avoiding stealing a live peer's channel.
                anyConflict |= setConflict(n, !ok, pos, ownerNodeId, level);
                // EN: Registration succeeded → immediately sync bands to BAND_REGISTRY and broadcast to clients
                // 注册成功 → 立即同步 bands 到 BAND_REGISTRY 并广播客户端
                if (ok && n.signalBands != null && !n.signalBands.isEmpty()) {
                    SignalBus.registerBands(n.signalName, n.signalBands);
                    // 注册即定义（重载路径）：声明类型随频段定义一并发布——BAND_TYPES 此前只挂
                    // BusEval 的 bandsDirty 分支，重载后恒空，订阅侧按 getOrDefault 降 FLOAT、
                    // 首个 tick 剪 AUDIO/VEC3 线（阻断缺陷）。
                    // Register-time definition (the reload path): declared types publish with
                    // the band definition — BAND_TYPES used to hang only on BusEval's
                    // bandsDirty branch, staying empty after a reload while subscribers
                    // degraded to getOrDefault FLOAT and cut AUDIO/VEC3 wires on the first
                    // tick (the blocking defect).
                    SignalBus.setBandTypes(n.signalName, n.bandTypeMap());
                    n.bandsDirty = false;
                    broadcasts.add(n.signalName);
                } else if (ok) {
                    // 注册即定义：零频段发布方也写下「已定义为空」——空是它**证明**的，
                    // 收敛照常清订阅者；否则定义缺席会被当成「空不可证明」跳过，订阅者留旧图。
                    // Register-time definition: a zero-band publisher writes a defined-empty too —
                    // its emptiness is proven, so convergence still clears subscribers; without it
                    // the absent definition reads as "unprovable" and subscribers keep stale lists.
                    SignalBus.retireBands(n.signalName);
                }
            } else if (n.type == NodeType.PRIVATE_OUT && !n.signalName.isEmpty()) {
                // 私有频道占用（BUS 同款）：首个注册者获胜，被其他 owner 占用即标冲突旗标——
                // 冲突节点不写值、不算定义，写入权属于首个注册者。
                // Private channel occupancy (BUS discipline): first registrant wins; a name held
                // by another owner flags the node — a conflicted node writes nothing and defines
                // nothing.
                boolean ok = SignalBus.registerPrivateChannel(n.signalName, new ChannelOwner(pos, ownerNodeId, n.id));
                anyConflict |= setConflict(n, !ok, pos, ownerNodeId, level);
                // 注册即定义（私有面，与上方 BUS 的 setBandTypes 同款）：声明类型随注册一并
                // 发布——此前私有定义只挂 BusEval 求值写，重载/编辑期（未求值）读方徽标恒灰。
                // 冲突节点不算定义（上一行已置旗标）。
                // Register-time definition (the private face, mirroring the BUS setBandTypes
                // above): the declared type publishes with the registration — the private
                // definition used to hang only on BusEval's eval write, leaving the reader
                // badge grey through reloads and edit-only sessions. A conflicted node
                // defines nothing (the flag is set on the line above).
                if (ok) SignalBus.setPrivateType(n.signalName, n.bandType(0));
            }
        }
        return new ChannelRegistration(anyConflict, broadcasts);
    }

    /** 宿主停机路径的 BUS 频段**向量值**撤值（28.2 收口，§9.1-2 同款注册内核形态）：对本图
     *  每个 VEC3 频段的 BUS_OUT，频道 owner 门控通过（本节点确实持有该频道）才撤
     *  {@code channel\0band} 的向量值——FLOAT 半边由 onStopRunning 清各节点
     *  {@code busInternalMap} 完成，VEC3 半边此前残留到频道注销才清（known-open-issues
     *  条目『维度前缀批暂缓面』28.2）。冲突节点（名被对端持有）不撤对端的向量值；键格式
     *  单一事实源 = {@link AudioBands#bandKey}。键访问落在调用方的维度作用域内。
     *  The host-stop withdrawal of BUS band **vector values** (the 28.2 close, same kernel
     *  shape as §9.1-2): for every BUS_OUT carrying VEC3 bands, the {@code channel\0band}
     *  vector value is withdrawn only when the channel's owner gate passes (this node really
     *  holds the channel) — the FLOAT half is onStopRunning clearing each node's
     *  {@code busInternalMap}, while the VEC3 half used to linger until the channel
     *  unregistered (register entry "dimension-prefix batch deferred face", 28.2). A
     *  conflicted node (name held by the peer) never withdraws the peer's vectors; the key
     *  format's single source = {@link AudioBands#bandKey}. Key access lands in the caller's
     *  dimension scope. */
    public static void clearBusVec3Values(NodeGraph graph, BlockPos pos) {
        if (graph == null) return;
        for (var n : graph.nodes) {
            if (n.type != NodeType.BUS_OUT || n.signalName.isEmpty()) continue;
            var entry = SignalBus.getChannel(n.signalName);
            if (entry == null || !entry.owner.equals(new ChannelOwner(pos, n.id))) continue;
            int bc = n.bandCount();
            for (int bi = 0; bi < bc; bi++) {
                if (n.inputType(bi) == io.github.y15173334444.create_schematic_compute.graph.PinType.VEC3)
                    SignalBus.putVec3(AudioBands.bandKey(n.signalName, n.signalBands.get(bi)), null);
            }
        }
    }

    /**
     * 宿主停机路径的私有信号撤值（§9.1-2「停图 ≠ 撤值」的注册内核，无 Level 判定）：对本图每个
     * PRIVATE_OUT 节点按 owner 门控只撤**值**（{@link SignalBus#clearPrivateValue}）——占用与
     * 定义保留（停机不打开接管窗口），冲突节点（名被对端持有）不撤对端的值。键访问落在调用方
     * 的维度作用域内（tick 体已设作用域；headless 测试走无作用域的本地键空间）。
     * The host-stop private-value withdrawal core (the §9.1-2 "stopping a graph is not
     * withdrawing its values" kernel, no Level gate): for every PRIVATE_OUT node of the graph,
     * withdraw **only the value** under the owner gate ({@link SignalBus#clearPrivateValue}) —
     * occupancy and definition stay (a stop never opens a takeover window), and a conflicted
     * node (name held by the peer) never withdraws the peer's value. Key access lands in the
     * caller's dimension scope (the tick body sets it; headless tests ride the unscoped local
     * keyspace).
     */
    public static void clearPrivateSignalValues(NodeGraph graph, BlockPos pos) {
        if (graph == null) return;
        for (var n : graph.nodes) {
            if (n.type == NodeType.PRIVATE_OUT && !n.signalName.isEmpty())
                SignalBus.clearPrivateValue(n.signalName, new ChannelOwner(pos, n.id));
        }
    }

    /**
     * BUS_OUT 改名迁移（用户症状：改名后 BUS_IN 查找不到频道，重新拉取权威图名称仍在）。
     * <p>频道注册只在宿主首 tick 跑一次（{@code busRegistrationPending}），改名后
     * {@code CHANNELS} 条目仍挂旧名、新名无条目 —— BUS_IN 读 {@code channelMap(新名)} 为
     * null，{@code BAND_REGISTRY} 新名也没有频段定义。这里按 owner 撤掉旧名条目、按同图
     * 无他人引用时清理旧名残留，并重跑图内注册（幂等）——频段定义与冲突旗标随名字落地。
     * BUS_OUT rename migration (user symptom: after a rename BUS_IN cannot find the channel,
     * yet re-pulling the authoritative graph shows the name intact). Channel registration runs
     * once per host lifetime ({@code busRegistrationPending}); after a rename the CHANNELS entry
     * still hangs on the old name and the new name has none — BUS_IN reads
     * {@code channelMap(new)} as null and BAND_REGISTRY has no definition under the new name.
     * This drops the old-name entry by owner, clears the old name's residue when no same-graph
     * node still uses it, and re-runs the graph registration (idempotent) — band definitions and
     * the conflict flag land on the new name.
     *
     * @param renamed 已改名的 BUS_OUT（signalName 为新名）/ the renamed BUS_OUT (signalName = new name)
     * @param oldName 改名前的频道名 / the channel name before the rename
     * @return 注册结果（调用方按需广播频段定义 / registration result for the caller to broadcast)
     */
    public static ChannelRegistration applyBusOutRename(NodeGraph graph, BlockPos pos, GraphNode renamed,
                                                        String oldName, int ownerNodeId, @Nullable Level level) {
        if (graph == null || renamed == null) return new ChannelRegistration(false, java.util.List.of());
        // ownerNodeId = 图域（known-open-issues 条目『频道清理残余豁口』①）：主图 -1、封装
        // 子图 = 承载它的 ENCAP 节点 id（op 既有语义）——释放与重注册的 owner 键都带图域，
        // 主图/子图 id 撞号不再误匹配 owner。/ ownerNodeId = the graph domain (register entry
        // "residual channel cleanup gaps", part 1): -1 for the main graph, the hosting ENC
        // node's id for a sub-graph (the op's existing semantics) — both the release and the
        // re-registration owner keys carry the domain, so main/sub id collisions no longer
        // false-match an owner.
        // 服务端在宿主维度作用域内动键（§6.4 步骤 2）；客户端编辑器（level=null）按设计走
        // 无作用域的本地键空间（P1-9 乐观本地值）。/ Server-side key access runs in the host's
        // dimension scope (§6.4 step 2); a client editor (level=null) rides the unscoped local
        // keyspace by design (P1-9 optimistic local values).
        String prev = SignalBus.beginDimensionScope(level instanceof ServerLevel sl
            ? sl.dimension().location().toString() : null);
        try {
            String newName = renamed.signalName;
            if (oldName != null && !oldName.isEmpty() && !oldName.equals(newName)) {
                // 确证离开的统一释放（SignalBus.releaseChannel 一处写清）：按 owner 撤条目 +
                // 名下无主时退役定义。同图 BUS_IN 引用不再阻拦退役 —— 死名清理对同图订阅者
                // 同样生效；他人条目与定义不碰（跨 owner 破坏防线）。
                // Unified release for a provable departure (one rule in SignalBus.releaseChannel):
                // drop the entry by owner and retire the definition when the name is left unowned.
                // A same-graph BUS_IN reference no longer blocks retirement — dead-name cleanup
                // reaches same-graph subscribers too; a foreign entry/definition is never touched.
                SignalBus.releaseChannel(oldName, new ChannelOwner(pos, ownerNodeId, renamed.id));
            }
            // 重跑图内注册（幂等）：新名条目 + 频段定义 + 冲突旗标随名字落地。
            // "" → 新名 也走这里（新建 BUS_OUT 后首次命名同样丢频道 —— 同一根因）。
            // Re-run the graph registration (idempotent): the new-name entry, band definitions and
            // the conflict flag land with the name. "" → new goes through here too (naming a freshly
            // added BUS_OUT loses the channel the same way — same root cause).
            var reg = registerGraphChannels(graph, pos, ownerNodeId, level);
            renamed.bandsDirty = true; // 评估器下轮重算音频标志 / evaluator recomputes audio flags next tick
            if (level instanceof ServerLevel sl) broadcastBandDefinitions(sl, pos, reg.bandBroadcasts());
            return reg;
        } finally {
            SignalBus.endDimensionScope(prev);
        }
    }

    /** 把频段定义广播给追踪客户端（首 tick 注册与改名迁移共用）。 / Broadcast band definitions
     *  to tracking clients (shared by the first-tick registration and the rename migration). */
    private static void broadcastBandDefinitions(ServerLevel sl, BlockPos pos, java.util.List<String> names) {
        for (var name : names) {
            var bands = SignalBus.getBands(name);
            ArPanelLiveSync.broadcast(sl, pos,
                BusBandSyncPacket.definition(pos, name, bands != null ? bands : Collections.emptyList()));
        }
    }

    /** Unregister every BUS_OUT node in {@code graph} from {@link SignalBus#unregisterChannel}. / 将 graph 中每个 BUS_OUT 节点从 SignalBus.unregisterChannel 取消注册。 */
    public static void unregisterChannels(NodeGraph graph, BlockPos pos, @Nullable Level level) {
        if (level == null || level.isClientSide() || graph == null) return;
        // 键访问在宿主维度作用域内（§6.4 步骤 2；BE 卸载/移除路径可在 tick 体之外调）。
        // Key access runs in the host's dimension scope (§6.4 step 2; BE unload/remove paths
        // can be invoked outside the tick body).
        String prev = SignalBus.beginDimensionScope(level.dimension().location().toString());
        try {
            for (var n : graph.nodes) {
                if (n.type == NodeType.BUS_OUT && !n.signalName.isEmpty()) {
                    SignalBus.unregisterChannel(n.signalName, new ChannelOwner(pos, n.id));
                    n.busConflict = false;
                } else if (n.type == NodeType.PRIVATE_OUT && !n.signalName.isEmpty()) {
                    SignalBus.unregisterPrivateChannel(n.signalName, new ChannelOwner(pos, n.id));
                    n.busConflict = false;
                }
            }
        } finally {
            SignalBus.endDimensionScope(prev);
        }
    }

    // ── Client band-registry cleanup / 客户端频段注册表清理 ───────────────────────

    /** Send an empty {@link BusBandSyncPacket} for every unique BUS_OUT name in {@code graph}
     *  so that tracking clients remove stale entries from their {@code BAND_REGISTRY}.
     *  Also clears PRIVATE_OUT signal entries from {@link SignalBus#SIGNALS} to prevent memory leaks.
     *  Called before a block entity is unloaded / destroyed.
     *  为 graph 中每个唯一 BUS_OUT 名称发送空 BusBandSyncPacket，使追踪客户端从其 BAND_REGISTRY 中移除过期条目。
     *  同时清除 SignalBus.SIGNALS 中的 PRIVATE_OUT 信号条目以防止内存泄漏。在方块实体卸载/销毁前调用。 */
    public static void cleanupClientBands(NodeGraph graph, BlockPos pos, @Nullable Level level) {
        if (level == null || level.isClientSide() || graph == null) return;
        if (level instanceof ServerLevel sl) {
            // 键访问在宿主维度作用域内（§6.4 步骤 2）。/ Key access in the host's dimension
            // scope (§6.4 step 2).
            String prev = SignalBus.beginDimensionScope(sl.dimension().location().toString());
            try {
                var names = new HashSet<String>();
                for (var n : graph.nodes) {
                    if (n.type == NodeType.BUS_OUT && !n.signalName.isEmpty()) names.add(n.signalName);
                    else if (n.type == NodeType.PRIVATE_OUT && !n.signalName.isEmpty())
                        // 按 owner 释放（值 + 占用 + 定义）——冲突节点（名被对端占用）不得清掉对端的频道
                        // Owner-checked release (value + occupancy + definition) — a conflicted node
                        // must never nuke the peer's channel of the same name.
                        SignalBus.unregisterPrivateChannel(n.signalName, new ChannelOwner(pos, n.id));
                }
                for (var name : names) {
                    ArPanelLiveSync.broadcast(sl, pos,
                        new BusBandSyncPacket(pos, name, Collections.emptyList()));
                }
            } finally {
                SignalBus.endDimensionScope(prev);
            }
        }
    }

    /** For every deleted BUS channel name in {@code deletedBusNames} (the caller derives it
     *  from the non-aliased publisher-key snapshot diff —
     *  {@link #removedPublisherKeys(NodeGraph, Set)} + {@link #deletedBusNames(NodeGraph, Set)}),
     *  send an empty {@link BusBandSyncPacket} so clients drop the stale band list.
     *  对 {@code deletedBusNames} 中的每个已删 BUS 频道名（调用方从不别名发布键快照差集推导——
     *  {@link #removedPublisherKeys(NodeGraph, Set)} + {@link #deletedBusNames(NodeGraph, Set)}），
     *  发送空 BusBandSyncPacket 使客户端丢弃过期的频段列表。
     *  <p>known-open-issues 条目『频道释放依赖快照路径（含别名死守卫）』：旧形参
     *  {@code (oldGraph, newGraph)} 拿的是同一图对象（图被原地修改），diff 恒空转、
     *  客户端旧名残留无人清——现由键集差集喂真值。/ Register entry "channel release rode the
     *  snapshot path (with the aliased dead guard)": the old {@code (oldGraph, newGraph)} shape
     *  received the same graph object twice (the graph is mutated in place), the diff spun
     *  forever, and the client's old-name residue went uncleaned — real values now come from
     *  the key-set diff.</p> */
    public static void syncDeletedBusNames(Set<String> deletedBusNames,
                                            BlockPos pos, @Nullable Level level) {
        if (!(level instanceof ServerLevel sl) || deletedBusNames == null || deletedBusNames.isEmpty()) return;
        for (var name : deletedBusNames) {
            ArPanelLiveSync.broadcast(sl, pos,
                new BusBandSyncPacket(pos, name, Collections.emptyList()));
        }
    }

    // ── BUS_IN band resolution (the single server-side resolution point) ──────
    // ── BUS_IN 频段解析（服务端唯一解析点） ─────────────────────────────────────

    /** Resolve the band list a BUS_IN must adopt for {@code channelName} — the **single**
     *  resolution point for this question (issue #11).
     *  <p>Order: a <b>non-conflicted BUS_OUT</b> with the same name in the <b>same graph</b> wins —
     *  it is the channel's definition owner, and that input is replicated graph data so every side
     *  would compute the same thing. Otherwise the global band registry (a per-side cache — the
     *  input that used to let sides disagree), otherwise empty (a name with no publisher).</p>
     *  <p>A <b>conflicted</b> BUS_OUT must never serve as the source: it does not own the channel
     *  (it neither registers bands nor publishes values), so its list is <b>not</b> the channel's
     *  definition. Letting it through made a BUS_IN inside the losing block adopt the loser's band
     *  graph while every other block resolved the winner's — one graph state, two answers.
     *  Only a BUS_OUT can be a definition source; any other same-name node falls through to the
     *  registry.</p>
     *  <p><b>Callers must be server-side.</b> The result is pushed to every editor as an
     *  authoritative {@code SET_BANDS}, so clients never resolve it themselves.</p>
     *  解析 BUS_IN 应为某个频道名采用的频段列表 —— 该问题的**唯一**解析点（issue #11）。
     *  <p>顺序：**同图**内同名的**非冲突 BUS_OUT** 优先 —— 它是频道定义的持有者，且该输入是被
     *  复制的图数据，各端本就一致；其次全局频段注册表（每端一份的缓存 —— 正是它曾让各端得出
     *  不同结果）；都没有则为空（该名字完全没有发布方）。</p>
     *  <p>**冲突的 BUS_OUT 绝不能当来源**：它并不拥有该频道（既不注册频段也不发布值），其列表
     *  **不是**频道定义。放它进来会让「输了的那一侧」图内的 BUS_IN 采纳输家的频段图，而其他方块
     *  解析到赢家的 —— 同一份图状态得出两个答案。只有 BUS_OUT 能当定义来源，其他同名节点一律
     *  回落到注册表。</p>
     *  <p><b>调用方必须是服务端。</b>结果会作为权威 SET_BANDS 下发给全部编辑者，
     *  客户端不再自行解析。</p> */
    public static List<String> resolveBusInBands(NodeGraph graph, @Nullable GraphNode self, String channelName) {
        if (graph == null || channelName == null || channelName.isEmpty()) return new ArrayList<>();
        for (var n : graph.nodes) {
            if (n != self && n.type == NodeType.BUS_OUT && !n.busConflict
                && n.signalName.equals(channelName) && n.bandCount() > 0)
                return new ArrayList<>(n.signalBands);
        }
        var gb = SignalBus.getBands(channelName);
        return (gb != null && !gb.isEmpty()) ? new ArrayList<>(gb) : new ArrayList<>();
    }

    // ── Local BUS_OUT conflict merge (the only client-side conflict inference) ──
    // ── 本地 BUS_OUT 冲突合并（客户端唯一的冲突推断） ────────────────────────────

    /** Merge the **locally provable** part of BUS_OUT conflict state into {@code graph} (issue #12).
     *  <p>A BUS_OUT's channel can also be owned by a <b>peer block</b> — but that is knowable only
     *  on the server, so it is <b>never inferred here</b>. A client cannot distinguish the band
     *  registry's own echo from a peer's claim, and the earlier attempt to guess from that registry
     *  produced false conflicts — which is why the flag is only ever <b>raised</b> by a same-graph
     *  duplicate name, and the server-synced value is never lowered.</p>
     *  <p>Locally provable: anything that is not a named BUS_OUT cannot hold a channel, so its flag
     *  is cleared.</p>
     *  把 BUS_OUT 冲突状态中**本地可证明**的部分合并进 {@code graph}（issue #12）。
     *  <p>一个 BUS_OUT 的频道也可能被**对端方块**占用 —— 但那只有服务端知道，这里**绝不推断**。
     *  客户端无法区分频段表里的条目是自身回声还是对端声明，此前正是这种猜测产生了假冲突；
     *  因此标志仅由同图重名**抬高**，绝不下调服务端同步来的值。</p>
     *  <p>本地可证明：不是「有名字的 BUS_OUT」的节点不可能持有频道，标志清零。</p> */
    public static void mergeLocalBusConflicts(NodeGraph graph) {
        if (graph == null) return;
        for (var n : graph.nodes) {
            boolean publisher = n.type == NodeType.BUS_OUT || n.type == NodeType.PRIVATE_OUT;
            if (!publisher || n.signalName == null || n.signalName.isEmpty()) {
                n.busConflict = false;
                continue;
            }
            boolean sameGraphDuplicate = false;
            for (var other : graph.nodes) {
                // 重名判定只在同表内（BUS 与私有机制上分表隔离，跨表同名不是冲突）
                // Duplicates are per table — the tables are isolated, so a cross-table
                // name match is not a conflict.
                if (other != n && other.type == n.type && n.signalName.equals(other.signalName)) {
                    sameGraphDuplicate = true;
                    break;
                }
            }
            // 只增不减：绝不下调随图同步来的服务端权威值。
            // Raise only — never lower the authoritative value that arrived with the graph.
            n.busConflict = n.busConflict || sameGraphDuplicate;
        }
    }

    // ── Client graph sync / 客户端图同步 ──────────────────────────────────

    /** Apply a server-pushed band list to matching BUS_IN / BUS_OUT nodes in the local graph.
     *  Only connections on bands that were actually removed are pruned (matched by band name / pinId).
     *  将服务端推送的频段列表应用到本地图中匹配的 BUS_IN / BUS_OUT 节点。
     *  仅删除被实际移除的频段（按频段名 / pinId 匹配）上的连接。 */
    public static void syncBandsFromServer(String busName, List<String> bands, NodeGraph graph) {
        if (graph == null) return;
        List<String> newBands = bands != null ? bands : Collections.emptyList();
        // 声明类型跟定义走（注册表由发布方写入、本包 handler 先落再调本方法）。
        // Declared types ride the definition (the publisher writes the registry; the packet
        // handler lands it before calling us).
        var regTypes = SignalBus.getBandTypes(busName);
        List<io.github.y15173334444.create_schematic_compute.graph.PinType> newTypes =
            resolveTypesFor(newBands, regTypes);
        for (var n : graph.nodes) {
            if ((n.type == NodeType.BUS_IN || n.type == NodeType.BUS_OUT)
                && n.signalName.equals(busName)) {
                // Don't overwrite conflicted BUS_OUTs — their bands belong to them,
                // not to the channel owner that broadcast this sync.
                // 不要覆盖冲突的 BUS_OUT —— 其频段属于自身，不属于广播此同步的频道所有者。
                if (n.type == NodeType.BUS_OUT && n.busConflict) continue;
                if (!newBands.equals(n.signalBands) || !typesMatch(n, newTypes)) {
                    // 频段对齐唯一规则（NodeGraph.reconcileBands）：改名重绑 pinId 不剪线，
                    // 增删按名剪除、改类型换段重绑 —— 与 SET_BANDS/上传/收敛共用同一实现。
                    // 重排依旧保线（名字集合未变）。
                    // The single band alignment rule: renames rebind pinIds (wires kept),
                    // additions/removals prune by name, retypes rebind the type segment -
                    // shared with SET_BANDS, the upload and convergence. Reordering still
                    // keeps wires (the name set is unchanged).
                    graph.reconcileBands(n, newBands, newTypes);
                    // legacy 索引回退：BUS_IN 的输入引脚是**索引绑定**的（GraphNode.inputPinId 只对
                    // BUS_OUT 返回频段名），因此频段减少后落到新范围之外的连线要按索引清掉
                    // ——与 releaseOldBusName / convergeBusInBands 的既有做法一致。
                    // Legacy index fallback: a BUS_IN's input pins are **index-bound**
                    // (GraphNode.inputPinId returns a band name only for BUS_OUT), so connections
                    // whose index fell outside the new range are dropped — consistent with
                    // releaseOldBusName and convergeBusInBands.
                    final int keptCount = n.signalBands.size();
                    graph.removeConnectionsIf(c -> c.toId == n.id && c.toPin >= keptCount);
                    // 频段对齐的图变更信号（换段重绑要重推输入占用索引——统一出口内含拓扑失效 +
                    // 输入缓存重建；摘除的信号由变更口收口）。 / The realignment's graph-change
                    // signal (the segment rebind must re-derive input occupancy indices — the
                    // unified exit carries the topology invalidation + input-cache rebuild; the
                    // removals carry their signal in the change method).
                    graph.signalGraphChange();
                }
            }
        }
    }

    /**
     * 频段上传的两层语义（服务端）：<b>结构归节点、定义归 owner</b>。
     * <p>频段列表是节点的引脚结构 —— 目标节点（按 id 定位）的结构<b>总是</b>落盘，冲突者也一样
     * （用户对自己引脚的编辑不因频道占用而丢）；而频道定义（BAND_REGISTRY）、同名对齐与客户端
     * 广播<b>只归 owner</b>（未冲突的 BUS_OUT），防夺取纪律不变。</p>
     * Two-tier band-upload semantics (server): <b>structure belongs to the node, definition to
     * the owner</b>. The band list is the node's pin structure — the target node (located by id)
     * always gets its structure written, conflicted or not; the channel definition (BAND_REGISTRY),
     * same-name alignment and client broadcast belong to the owner alone (an un-conflicted BUS_OUT),
     * keeping the anti-hijack discipline intact.
     */
    public static boolean applyBandUpload(NodeGraph graph, BlockPos pos, int nodeId, String busName,
                                          java.util.List<String> bands, @Nullable Level level) {
        if (graph == null || busName == null || busName.isEmpty()) return false;
        // 服务端在宿主维度作用域内动键（§6.4 步骤 2）；无 level 的调用按无作用域原样保留。
        // Server-side key access runs in the host's dimension scope (§6.4 step 2); level-less
        // callers keep the unscoped behavior verbatim.
        String prev = SignalBus.beginDimensionScope(level instanceof ServerLevel sl
            ? sl.dimension().location().toString() : null);
        try {
            var target = graph.findNode(nodeId);
            if (target == null || target.type != NodeType.BUS_OUT || !busName.equals(target.signalName))
                return false; // 节点已删/已改名：上传尽力而为，放弃 / node gone or renamed: best-effort drop
            java.util.List<String> newBands = bands != null ? new ArrayList<>(bands) : new ArrayList<>();
            // 结构归节点：目标节点的频段（= 引脚结构）**总是**落盘，冲突者也不例外
            // Structure to the node: the target's bands (= its pin structure) always land, conflict or not
            graph.reconcileBands(target, newBands);
            graph.signalGraphChange();
            if (target.busConflict) return true; // 冲突者只更新自己的结构：不算定义、不对齐、不广播 / structure only
            // 定义归 owner：同名对齐（冲突的 BUS_OUT 目标仍不参与）+ BAND_REGISTRY + 广播
            // Definition to the owner: same-name alignment (conflicted BUS_OUT targets still skip) +
            // BAND_REGISTRY + broadcast
            for (var n : graph.nodes) {
                if (n == target) continue;
                if ((n.type == NodeType.BUS_OUT || n.type == NodeType.BUS_IN)
                    && n.signalName.equals(busName)) {
                    if (n.type == NodeType.BUS_OUT && n.busConflict) continue;
                    graph.reconcileBands(n, newBands);
                    graph.invalidateTopo(); // 同名对齐的拓扑半边（渲染半边随上传主路径发）/ the same-name alignment's topology half (the redraw half rides the upload's main path)
                }
            }
            if (!newBands.isEmpty()) {
                SignalBus.registerBands(busName, newBands);
                // 注册即定义（频段上传路径，同 registerGraphChannels）：声明类型随定义发布，
                // 取型与目标节点（owner）的声明同源。
                // Register-time definition (the band-upload path, same as above): declared types
                // publish with the definition, sourced from the target (owner) node's declaration.
                SignalBus.setBandTypes(busName, target.bandTypeMap());
            } else {
                // 空频段 = 显式清空频道（确证离开）：统一释放，**按 owner 门控** —— 旗标过期时
                // 他人已抢注的名不碰。retire 的既定后果在此明示：死名收敛会让旧名 BUS_IN 清列表
                // 并按频段对齐规则剪线（issue #11 语义）。
                // Empty bands = explicit channel retirement (provable departure): unified release,
                // ownership-gated — a name claimed by another after a stale flag is left alone.
                // Declared consequence of retiring: dead-name convergence clears old-name BUS_INs
                // and prunes their wires by the band-alignment rule (issue #11 semantics).
                SignalBus.releaseChannel(busName, new ChannelOwner(pos, target.id));
            }
            if (level instanceof ServerLevel sl) {
                ArPanelLiveSync.broadcast(sl, pos,
                    new BusBandSyncPacket(pos, busName, newBands, target.bandTypeCodes()));
            }
            return true;
        } finally {
            SignalBus.endDimensionScope(prev);
        }
    }

    // ── BUS_IN band convergence (the server-side invariant) / BUS_IN 频段收敛（服务端不变量） ──

    /** Keep every BUS_IN's band list equal to the channel definition — the server-side invariant
     *  behind issue #15.
     *  <p>A BUS_IN's list <b>is</b> the pin structure it exposes. It used to be refreshed only in
     *  the block where a change was initiated (a band upload or a rename); everything else relied
     *  on the client re-deriving it from its own band registry — precisely the divergence issue #11
     *  removed. Without that crutch a stale list stayed stale in every other block forever, and
     *  reopening the editor did not help because the <b>server's own copy</b> was stale
     *  (issue #15).</p>
     *  <p>Resolution still goes through {@link #resolveBusInBands}, so exactly one resolution rule
     *  remains; the result is cached per channel name for this pass (only a BUS_OUT can be a
     *  definition source, so the "self" exclusion is irrelevant here). Removal semantics match
     *  {@code SET_BANDS}: connections on bands that actually disappeared are pruned.</p>
     *  <p><b>Absence is not a definition</b> (transient-publisher guard): when the resolution comes
     *  back empty <i>and</i> {@link SignalBus#getChannel} holds no entry for the name, no loaded
     *  publisher currently owns the channel. The empty list is then an inference from absence, not
     *  an authoritative value — converging on it pruned every input connection of the BUS_IN and
     *  persisted the loss while the publisher was merely out of sight (its chunk unloaded, its host
     *  ticking later on a fresh server, the block broken). Such channels are <b>skipped</b> and the
     *  current list is kept: the authoritative {@code SET_BANDS} a rename ships already empties a
     *  BUS_IN just pointed at a dead name (issue #11), and convergence resumes — pruning only
     *  genuinely-removed bands — once a publisher registers again. A <i>loaded</i> publisher that
     *  defines zero bands still converges to empty: its CHANNELS entry proves the empty definition.</p>
     *  <p>Network-free — the caller notifies clients (see {@link #syncIfBandsChanged}).</p>
     *  让每个 BUS_IN 的频段列表等于频道定义 —— issue #15 背后的服务端不变量。
     *  <p>BUS_IN 的列表**就是**它暴露的引脚结构。它过去只在「发起变更的那个方块」里被刷新
     *  （频段上传或改名）；其余位置靠客户端按自己的频段表重新推导来遮掩 —— 而那正是 issue #11
     *  去掉的分叉源。去掉之后，其它方块里的过期列表就永远过期，且重开编辑器也没用，因为
     *  **服务端自己那份就是旧的**（issue #15）。</p>
     *  <p>解析仍统一走 {@link #resolveBusInBands}，保证只有一条解析规则；本轮按频道名缓存解析结果
     *  （只有 BUS_OUT 能当定义来源，因此「排除自身」在这里无实际作用）。移除语义与
     *  {@code SET_BANDS} 一致：真正消失的频段上的连线会被剪掉。</p>
     *  <p>**缺席不是定义**（发布方瞬时缺席守卫）：解析为空**且** {@link SignalBus#getChannel} 无该
     *  名字条目时，当前没有任何已加载的发布方持有该频道 —— 此时的「空」是从缺席推出的结论，
     *  **不是权威值**；曾因照常收敛，把发布方只是暂时不在场（所在区块被卸载、重启首 tick 注册
     *  顺序靠后、方块被拆除）的 BUS_IN 输入连线全部剪掉并落盘。这类频道本轮**跳过**、保留原列表：
     *  改名路径下发的权威 {@code SET_BANDS} 已负责把刚指到死名上的 BUS_IN 清空（issue #11）；
     *  等发布方重新注册、定义重新可证明时收敛自动恢复 —— 且只剪真正消失的频段。**已加载**的
     *  发布方定义了零频段仍收敛为空：它的 CHANNELS 条目证明了「空定义」本身。</p>
     *  <p>不涉及网络 —— 返回**变化了的频道名 → 收敛后的列表**，由调用方经**节点数据通道**
     *  （{@code BusBandSyncPacket}，按方块 + 频道名推、客户端只改匹配节点）下发；
     *  **不要**改用整图 NBT 推送，那会冲掉正在进行的编辑。</p>
     *  @return 发生变化的频道名 → 收敛后的频段列表；空表示无变化
     *  the channels that changed, mapped to their converged list; empty = nothing changed */
    public static Map<String, List<String>> convergeBusInBands(NodeGraph graph) {
        Map<String, List<String>> changed = new LinkedHashMap<>();
        if (graph == null) return changed;
        Map<String, List<String>> resolvedByChannel = null;
        Set<String> absentChannels = null;
        for (var n : graph.nodes) {
            if (n.type != NodeType.BUS_IN || n.signalName == null || n.signalName.isEmpty()) continue;
            // 缺席守卫：本轮已判定「无已加载发布方」的频道直接跳过。 / Absence guard: channels already
            if (absentChannels != null && absentChannels.contains(n.signalName)) continue;
            // judged publisher-less this pass are skipped outright.
            if (resolvedByChannel == null) resolvedByChannel = new HashMap<>();
            List<String> want = resolvedByChannel.get(n.signalName);
            if (want == null) {
                want = resolveBusInBands(graph, null, n.signalName);
                // 「未定义」（getBands == null）= 空**不可证明**，一律跳过保线。getBands 为 null
                // 只剩两种情形：条目缺席（发布方瞬时缺席——区块卸载 / 重启首 tick 顺序靠后 /
                // 方块被拆除），或定义被误清（事故——如镜像清理不带 owner 门）。两者都不是
                // 权威空值；照常收敛会把 BUS_IN 剪成空列表、按索引剪光输入连线且落盘，
                // 发布方回归后频段恢复而连线永久丢失。
                // 「已定义为空」（getBands == []，retireBands 的死名标记 / 零频段发布方的注册即定义）
                // 是**证明过的空**：照常收敛为空——死名清理（issue #11）与零频段发布方语义不变。
                // "Undefined" (getBands == null) means the emptiness is <b>unprovable</b> — skip and
                // keep the wires in every such case. A null definition remains only when the entry
                // is absent (transient publisher absence: chunk unload / late first-tick order /
                // broken block) or when the definition was lost to an accident (e.g. an owner-less
                // mirror cleanup) — neither is an authoritative empty. Converging anyway emptied
                // the BUS_IN, pruned every input connection by index and persisted the loss; the
                // bands came back but the wires did not.
                // A <b>defined empty</b> (getBands == [] — retireBands' dead-name marker, or a
                // zero-band publisher's register-time definition) is a <b>proven</b> empty:
                // converge to empty as before — issue #11's dead-name cleanup and the zero-band
                // publisher semantics both stay.
                if (want.isEmpty() && SignalBus.getBands(n.signalName) == null) {
                    if (absentChannels == null) absentChannels = new HashSet<>();
                    absentChannels.add(n.signalName);
                    continue;
                }
                resolvedByChannel.put(n.signalName, want);
            }
            if (want.equals(n.signalBands)
                && typesMatch(n, resolveTypesFor(want, SignalBus.getBandTypes(n.signalName)))) continue;
            // 频段对齐唯一规则（NodeGraph.reconcileBands）：改名重绑 pinId 不剪线，
            // 增删按名剪除、改类型换段重绑 —— 与 SET_BANDS/上传/客户端同步共用同一实现。
            // The single band alignment rule: renames rebind pinIds (wires kept),
            // additions/removals prune by name, retypes rebind the type segment -
            // shared with SET_BANDS, the upload and the client-sync path.
            graph.reconcileBands(n, want, resolveTypesFor(want, SignalBus.getBandTypes(n.signalName)));
            // legacy 索引回退：BUS_IN 的输入引脚是**索引绑定**的（GraphNode.inputPinId 只对
            // BUS_OUT 返回频段名），因此频段减少后落到新范围之外的连线要按索引清掉
            // ——与 releaseOldBusName 的既有做法一致。
            // Legacy index fallback: a BUS_IN's input pins are **index-bound**
            // (GraphNode.inputPinId returns a band name only for BUS_OUT), so after the list
            // shrank, connections whose index fell outside the new range are dropped — the same
            // treatment releaseOldBusName already applies.
            final int newCount = n.signalBands.size();
            graph.removeConnectionsIf(c -> c.toId == n.id && c.toPin >= newCount);
            changed.put(n.signalName, new ArrayList<>(want));
        }
        if (!changed.isEmpty()) {
            // 频段对齐的图变更信号（换段重绑要重推输入占用索引——统一出口内含拓扑失效 +
            // 输入缓存重建；摘除的信号由变更口收口）。 / The realignment's graph-change
            // signal (the segment rebind must re-derive input occupancy indices — the
            // unified exit carries the topology invalidation + input-cache rebuild; the
            // removals carry their signal in the change method).
            graph.signalGraphChange();
        }
        return changed;
    }

    /** 私有读方收敛（{@link #convergeBusInBands} 的私有面）：读方槽随频道定义（改型按
     *  「类型换段重绑 + 对端不匹配剪除」裁线——类型合法性优先于保线；无定义不动，暗源的
     *  手动声明语义保留）。返回是否有变更。跨图读方的权威侧；客户端由 clientTick 戳跟随
     *  用同一内核（{@code NodeGraph.lightReadersOfChannel}）收敛。
     *  The private reader convergence (the private face of {@link #convergeBusInBands}):
     *  reader slots follow the channel definition (retypes cut mismatched wires via the
     *  type-segment rebind — type legality wins over keeping wires; a dark channel never
     *  touches, keeping the manual-declaration semantics). Returns whether anything
     *  changed. The authoritative side for cross-graph readers; the client converges
     *  through its clientTick stamp follow with the same kernel
     *  ({@code NodeGraph.lightReadersOfChannel}). */
    public static boolean convergePrivateInTypes(NodeGraph graph) {
        if (graph == null) return false;
        var done = new java.util.HashSet<String>();
        boolean changed = false;
        for (var n : graph.nodes) {
            if (n.type != NodeType.PRIVATE_IN || n.signalName == null || n.signalName.isEmpty()
                || !done.add(n.signalName)) continue;
            var t = SignalBus.privateType(n.signalName);
            if (t == io.github.y15173334444.create_schematic_compute.graph.PinType.EMPTY) continue;
            changed |= graph.lightReadersOfChannel(n.signalName, t);
        }
        return changed;
    }

    // ── Tick-time band-change detection / Tick 时刻频段变更检测 ────────────────────

    /** 按名册 + 类型表解析逐频段声明类型（缺声明 = FLOAT）。 / Resolve per-band declared
     *  types from a name list + type table (undeclared = FLOAT). */
    private static List<io.github.y15173334444.create_schematic_compute.graph.PinType> resolveTypesFor(
            List<String> names,
            java.util.Map<String, io.github.y15173334444.create_schematic_compute.graph.PinType> table) {
        var types = new ArrayList<io.github.y15173334444.create_schematic_compute.graph.PinType>(names.size());
        for (String name : names) types.add(table != null
            ? table.getOrDefault(name, io.github.y15173334444.create_schematic_compute.graph.PinType.FLOAT)
            : io.github.y15173334444.create_schematic_compute.graph.PinType.FLOAT);
        return types;
    }

    /** 节点当前逐频段声明类型是否与 {@code wantTypes} 一致（长度相同、逐槽相等）。
     *  Whether the node's current per-band declared types equal {@code wantTypes}. */
    private static boolean typesMatch(GraphNode n,
            List<io.github.y15173334444.create_schematic_compute.graph.PinType> wantTypes) {
        int count = n.signalBands != null ? n.signalBands.size() : 0;
        if (count != wantTypes.size()) return false;
        for (int i = 0; i < count; i++) if (n.bandType(i) != wantTypes.get(i)) return false;
        return true;
    }

    /** Check every non-conflicted BUS_OUT node for band-list changes since the last tick
     *  and broadcast a {@link BusBandSyncPacket} when a change is detected.
     *  {@code lastHashMap} maps node id → (signalName.hashCode()*31 + bandCount).
     *  检查每个无冲突的 BUS_OUT 节点自上次 tick 以来的频段列表变更，检测到变更时广播 BusBandSyncPacket。
     *  lastHashMap 映射 节点id → (signalName.hashCode()*31 + bandCount)。 */
    public static void syncIfBandsChanged(NodeGraph graph, BlockPos pos,
                                           Map<Integer, Integer> lastHashMap, @Nullable Level level) {
        if (!(level instanceof ServerLevel sl) || graph == null) return;
        for (var n : graph.nodes) {
            if (n.type == NodeType.BUS_OUT && !n.signalName.isEmpty() && !n.busConflict) {
                int h = n.signalName.hashCode() * 31 + n.bandCount();
                Integer prev = lastHashMap.get(n.id);
                if (prev == null || prev != h) {
                    lastHashMap.put(n.id, h);
                    var codes = new ArrayList<String>(n.signalBands.size());
                    for (int i = 0; i < n.signalBands.size(); i++) codes.add(n.bandType(i).code);
                    ArPanelLiveSync.broadcast(sl, pos,
                        new BusBandSyncPacket(pos, n.signalName, n.signalBands, codes));
                }
            }
        }
    }

    // ── Diff-based re-registration (preserves channel ownership across recompiles) ──
    // ── 基于差异的重新注册（在重编译期间保留频道所有权） ──

    // ── Publisher key snapshot diff (the non-aliased release baseline) ──────────
    // ── 发布者键快照差集（不别名的释放基线） ────────────────────────────────────

    /** 发布者快照键（{@code GraphHost.snapshotKey} 的单一事实源迁入本类：类型前缀 + 名@id
     *  ——节点移除后类型无从查起，键集必须自带表别，BUS 与私有分表、同名互不冲突）。
     *  <p>The publisher snapshot key ({@code GraphHost.snapshotKey}'s single source of truth
     *  moved here: type tag + name@id — the node type is unrecoverable once the node is gone,
     *  so the key carries the table; BUS and private split tables, same names never clash).</p> */
    public static String publisherKey(GraphNode n) {
        return (n.type == NodeType.PRIVATE_OUT ? "P:" : "B:") + n.signalName + "@" + n.id;
    }

    /** 发布者键差集：{@code lastBusOutKeys}（上次重编译的发布者键快照）中当前图已不含的键。
     *  这是「上次重编译以来被删除/改名」的发布者全集——键集是独立的快照拷贝，与图对象
     *  **无别名关系**，diff 恒真。
     *  <p>The publisher-key diff: keys of {@code lastBusOutKeys} (the publisher-key snapshot
     *  taken at the last recompile) the current graph no longer contains — exactly the
     *  publishers deleted/renamed since. The key set is an independent snapshot copy, holding
     *  <b>no alias</b> to the graph object, so the diff is always true.</p>
     *
     * <p>known-open-issues 条目『频道释放依赖快照路径（含别名死守卫）』：旧守卫拿
     * {@code oldGraph = lastEvaluatedGraph} 与当前 {@code graph} 做图级 diff——图被原地修改，
     * 两参**同一对象**，diff 在编辑会话中从不生效（CLAUDE.md「死守卫」警示的形态）。
     * 键集差集与 {@code lastBusOutKeys} 同源、不别名，是该死守卫的收口替代。
     * / Register entry "channel release rode the snapshot path (with the aliased dead guard)":
     * the old guard diffed {@code oldGraph = lastEvaluatedGraph} against the live
     * {@code graph} — the graph mutates in place, so both arguments are the <b>same object</b>
     * and the diff never fired in an editing session (the "dead guard" shape CLAUDE.md warns
     * about). The key-set diff shares its source with {@code lastBusOutKeys} and holds no
     * alias — the dead guard's honest replacement.</p> */
    public static Set<String> removedPublisherKeys(@Nullable NodeGraph currentGraph, Set<String> lastBusOutKeys) {
        var current = new HashSet<String>();
        if (currentGraph != null)
            for (var n : currentGraph.nodes)
                if ((n.type == NodeType.BUS_OUT || n.type == NodeType.PRIVATE_OUT) && !n.signalName.isEmpty())
                    current.add(publisherKey(n));
        var removed = new HashSet<String>();
        for (var key : lastBusOutKeys)
            if (!current.contains(key)) removed.add(key);
        return removed;
    }

    /** 已删 BUS 频道名（{@link #syncDeletedBusNames} 的输入）：{@code removedKeys} 中的
     *  BUS 键名，且当前图不再有任何同名 BUS_OUT 发布方——同名由另一节点续发时不推送清空。
     *  <p>Deleted BUS channel names (the input to {@link #syncDeletedBusNames}): BUS names
     *  among {@code removedKeys} with no same-name BUS_OUT publisher left in the current
     *  graph — a name still published by another node gets no empty push.</p> */
    public static Set<String> deletedBusNames(@Nullable NodeGraph currentGraph, Set<String> removedKeys) {
        var live = new HashSet<String>();
        if (currentGraph != null)
            for (var n : currentGraph.nodes)
                if (n.type == NodeType.BUS_OUT && !n.signalName.isEmpty()) live.add(n.signalName);
        var deleted = new HashSet<String>();
        for (var key : removedKeys) {
            if (!key.startsWith("B:")) continue;
            String rest = key.substring(2);
            int at = rest.lastIndexOf('@');
            if (at <= 0) continue;
            String name = rest.substring(0, at);
            if (!live.contains(name)) deleted.add(name);
        }
        return deleted;
    }

    /**
     * Re-register BUS channels after a graph change, preserving existing ownership. The
     * release of removed publishers is <b>not</b> part of this method anymore — it lives in
     * the caller's snapshot-diff release pass ({@code GraphHost.unregisterRemovedBusOutNodes},
     * the single release point), fed by {@link #removedPublisherKeys(NodeGraph, Set)}.
     * <p>图变更后重新注册 BUS 频道，保留现有所有权。已移除发布者的释放**不再属于本方法**
     * ——它住在调用方的快照差集释放趟（{@code GraphHost.unregisterRemovedBusOutNodes}，唯一
     * 释放点），由 {@link #removedPublisherKeys(NodeGraph, Set)} 喂真差集。</p>
     * <p>Unlike the naive unregister-all-then-register-all pattern, this method:
     * <ul>
     *   <li>Updates the {@code internalMap} reference for publishers that <b>remained</b> in
     *       the graph (key present in {@code lastBusOutKeys}) without changing ref-count, so
     *       ownership is never lost</li>
     *   <li>Registers <b>new</b> BUS_OUT nodes normally (first-registrant-wins; the undo of a
     *       node deletion restores through this same path — the snapshot lacks the restored
     *       key, so the node registers fresh with its original owner identity)</li>
     * </ul>
     * This prevents a newly-added BUS_OUT with the same signalName from stealing
     * the channel during the brief window when all channels are unregistered.
     * 与简单的"先全部取消注册再全部注册"模式不同，此方法：
     * <ul>
     *   <li>更新<b>保留</b>在图中发布节点的 {@code internalMap} 引用（键在
     *       {@code lastBusOutKeys} 中，不影响引用计数，因此所有权永不丢失）</li>
     *   <li>正常注册<b>新增</b>的 BUS_OUT 节点（先注册者胜；节点删除的撤销恢复也走同一路——
     *       快照缺恢复键，节点以原 owner 身份全新注册）</li>
     * </ul>
     * <p>这防止了新添加的同名 BUS_OUT 在所有频道被取消注册的短暂窗口期间窃取频道。</p>
     *
     * @param newGraph the graph after the change / 变更后的图
     * @param lastBusOutKeys the publisher-key snapshot from the last recompile (may be null,
     *                       treated as all-new) / 上次重编译的发布者键快照（可为 null，视为全新）
     * @param pos      the block position for owner identification / 用于所有者识别的方块坐标
     * @param level    the server level / 服务端世界
     * @return true if at least one node changed conflict state / 若至少一个节点的冲突状态变化则返回 true
     */
    public static boolean reRegisterChannels(NodeGraph newGraph, @Nullable Set<String> lastBusOutKeys,
                                              BlockPos pos, @Nullable Level level) {
        if (level == null || level.isClientSide() || newGraph == null) return false;
        // 键访问在宿主维度作用域内（§6.4 步骤 2）。/ Key access in the host's dimension scope
        // (§6.4 step 2).
        String prev = SignalBus.beginDimensionScope(level.dimension().location().toString());
        try {
            return reRegisterChannelsScoped(newGraph, lastBusOutKeys, pos, level);
        } finally {
            SignalBus.endDimensionScope(prev);
        }
    }

    /** 作用域内的重注册内核（{@link #reRegisterChannels} 的主体原样；包内可见 = headless
     *  测试直驱缝，{@code level} 仅用于 ServerLevel 判定的频段包推送，null = 不发包）。
     *  / The scoped re-registration kernel ({@link #reRegisterChannels}'s body verbatim;
     *  package-visible as the headless test seam — {@code level} only feeds the ServerLevel
     *  band-push guard, null = no packets). */
    static boolean reRegisterChannelsScoped(NodeGraph newGraph, @Nullable Set<String> lastBusOutKeys,
                                                    BlockPos pos, @Nullable Level level) {
        boolean anyConflict = false;

        // Build a set of (signalName, nodeId) keys that exist in the new graph
        // 构建新图中存在的 (signalName, nodeId) 键集合（BUS_OUT 与私有发布节点同键空间——节点 id 全图唯一）
        var newKeys = new HashSet<String>();
        for (var n : newGraph.nodes)
            if ((n.type == NodeType.BUS_OUT || n.type == NodeType.PRIVATE_OUT) && !n.signalName.isEmpty())
                newKeys.add(n.signalName + "@" + n.id);

        // Build a set of keys that existed at the last recompile (for distinguishing new vs
        // existing) — the non-aliased publisher snapshot, prefix-stripped to the same
        // name@id key space as {@code newKeys}.
        // 构建上次重编译时已存在的键集合（用于区分新增与现有）——不别名的发布者快照，
        // 剥去前缀对齐 {@code newKeys} 的 名@id 键空间。
        var oldKeys = new HashSet<String>();
        if (lastBusOutKeys != null) {
            for (var key : lastBusOutKeys)
                if (key.length() > 2) oldKeys.add(key.substring(2));
        }

        for (var n : newGraph.nodes) {
            if (n.type == NodeType.BUS_OUT && !n.signalName.isEmpty()) {
                String key = n.signalName + "@" + n.id;
                if (n.busInternalMap == null) n.busInternalMap = new HashMap<>();
                boolean ok;
                if (oldKeys.contains(key)) {
                    // Existing node — update internalMap reference without touching ref-count.
                    // If the channel was already taken by a different owner (conflict that
                    // existed before the recompile), updateChannel returns false and we mark
                    // this node as conflicted.
                    // 现有节点 — 更新 internalMap 引用而不影响引用计数。
                    // 若频道已被其他所有者占用（重编译前已存在的冲突），updateChannel 返回 false 并将此节点标记为冲突。
                    ok = SignalBus.updateChannel(n.signalName, n.busInternalMap,
                        new ChannelOwner(pos, n.id));
                    if (!ok) {
                        // Channel doesn't exist or is owned by another node — try to register
                        // 频道不存在或属于其他节点 — 尝试注册
                        ok = SignalBus.registerChannel(n.signalName, n.busInternalMap,
                            new ChannelOwner(pos, n.id));
                    }
                } else {
                    // New node — register normally
                    // 新节点 — 正常注册
                    ok = SignalBus.registerChannel(n.signalName, n.busInternalMap,
                        new ChannelOwner(pos, n.id));
                }
                // 注：不做"过时 owner 强制清理"——与 registerChannels 一致，所有权
                // 保持首个注册者获胜。残留回收交给 recoverConflictedChannels。
                // Note: no stale-owner force-cleanup here either — consistent with
                // registerChannels, preserving first-registrant-wins. Residual-owner
                // reclamation is delegated to recoverConflictedChannels.
                anyConflict |= setConflict(n, !ok, pos, -1, level);
                if (ok && n.signalBands != null && !n.signalBands.isEmpty()) {
                    SignalBus.registerBands(n.signalName, n.signalBands);
                    // 注册即定义（重编译路径，同 registerGraphChannels）：声明类型随定义发布。
                    // Register-time definition (the recompile path, same as above): declared
                    // types publish with the definition.
                    SignalBus.setBandTypes(n.signalName, n.bandTypeMap());
                    n.bandsDirty = false;
                    if (level instanceof ServerLevel sl) {
                        ArPanelLiveSync.broadcast(sl, pos,
                            new BusBandSyncPacket(pos, n.signalName, n.signalBands, n.bandTypeCodes()));
                    }
                } else if (ok) {
                    // 注册即定义（同 registerGraphChannels）/ register-time definition (same as above)
                    SignalBus.retireBands(n.signalName);
                }
            } else if (n.type == NodeType.PRIVATE_OUT && !n.signalName.isEmpty()) {
                // 私有频道占用（BUS 同款）：同 owner 重注册为幂等，被占即标冲突。
                // Private occupancy (BUS discipline): same-owner re-registration is idempotent.
                boolean ok = SignalBus.registerPrivateChannel(n.signalName, new ChannelOwner(pos, n.id));
                anyConflict |= setConflict(n, !ok, pos, -1, level);
            }
        }
        return anyConflict;
    }

    // ── Conflict auto-recovery / 冲突自动恢复 ─────────────────────────────

    /** Check every conflicted publisher (BUS_OUT / PRIVATE_OUT): if the previous channel owner
     *  is gone, this node takes over; residual owners are reclaimed by timeout.
     *  检查每个冲突的发布节点（BUS_OUT / PRIVATE_OUT）：原 owner 消失即接管；残留 owner 按超时回收。
     *  Call once per tick before the evaluator runs. / 每 tick 在评估器运行前调用一次。
     *  @return true if at least one node recovered (caller should trigger a full sync) / 若至少有一个节点恢复则返回 true（调用方应触发完整同步） */
    public static boolean recoverConflictedChannels(NodeGraph graph, BlockPos pos, @Nullable Level level) {
        if (level == null || level.isClientSide() || graph == null) return false;
        // 键访问在宿主维度作用域内（§6.4 步骤 2；主挂点在 tick 体 ① 内、遗留挂点同体，作用域
        // 已在 —— 嵌套安全；BE 生命周期侧的调用自带作用域）。/ Key access in the host's dimension
        // scope (§6.4 step 2; the primary heal runs inside the tick body's ① and the legacy hook
        // in the same body — the scope is already set, nesting-safe; lifecycle-side calls carry
        // their own scope).
        String prev = SignalBus.beginDimensionScope(level.dimension().location().toString());
        try {
            return recoverConflictedChannelsScoped(graph, pos, level);
        } finally {
            SignalBus.endDimensionScope(prev);
        }
    }

    /** 作用域内的冲突自愈内核（{@link #recoverConflictedChannels} 的主体原样）。/ The scoped
     *  heal kernel ({@link #recoverConflictedChannels}'s body verbatim). */
    private static boolean recoverConflictedChannelsScoped(NodeGraph graph, BlockPos pos, @Nullable Level level) {
        boolean anyRecovered = false;
        for (var n : graph.nodes) {
            if (!n.busConflict || n.signalName.isEmpty()) continue;
            if (n.type == NodeType.BUS_OUT) {
                if (n.bandCount() <= 0) continue;
                var entry = SignalBus.getChannel(n.signalName);
                if (entry == null) {
                    // EN: First owner is gone → take over the channel and immediately sync bands to clients
                    // 首个 owner 已消失 → 接管频道并立即同步 bands 到客户端
                    takeoverChannel(n, pos, level);
                    anyRecovered = true;
                } else if (level instanceof ServerLevel sl
                    && staleOwnerReclaim(n, entry.owner.pos(), sl)) {
                    SignalBus.unregisterChannel(n.signalName, entry.owner);
                    takeoverChannel(n, pos, level);
                    anyRecovered = true;
                }
            } else if (n.type == NodeType.PRIVATE_OUT) {
                var owner = SignalBus.getPrivateOwner(n.signalName);
                if (owner == null) {
                    takeoverPrivateChannel(n, pos, level);
                    anyRecovered = true;
                } else if (level instanceof ServerLevel sl
                    && staleOwnerReclaim(n, owner.pos(), sl)) {
                    SignalBus.unregisterPrivateChannel(n.signalName, owner);
                    takeoverPrivateChannel(n, pos, level);
                    anyRecovered = true;
                }
            }
        }
        return anyRecovered;
    }

    /** 冲突节点的 owner 存活判定（BUS 与私有共用）：owner 区块已加载且该坐标仍有图宿主 BE →
     *  重置计数、绝不回收（绝不从可能存活的 owner 处强夺）；区块已加载但方块已消失（移除时
     *  未清理频道）→ 短超时（40 tick ≈ 2 s，容忍 Sable 子关卡坐标瞬时解析失败）后回收；
     *  区块未加载 → 长超时（200 tick ≈ 10 s）后回收。返回 true = 应回收接管。
     *  Owner-liveness verdict for a conflicted node (shared by BUS and private channels): a
     *  loaded chunk holding a live graph BE never reclaims — we never steal from a
     *  possibly-live owner; a loaded chunk without one reclaims after a short timeout (40t);
     *  an unloaded chunk after a long one (200t ≈ 10 s). */
    private static boolean staleOwnerReclaim(GraphNode n, BlockPos ownerPos, ServerLevel sl) {
        int cx = ownerPos.getX() >> 4;
        int cz = ownerPos.getZ() >> 4;
        boolean ownerChunkLoaded = sl.getChunkSource().getChunkNow(cx, cz) != null;
        if (!ownerChunkLoaded) {
            n.busConflictTicks++;
            return n.busConflictTicks > 200;
        }
        boolean ownerBeAlive = io.github.y15173334444.create_schematic_compute.blocks.GraphBlockEntities.resolve(sl.getBlockEntity(ownerPos)) != null;
        if (ownerBeAlive) {
            n.busConflictTicks = 0;
            return false;
        }
        n.busConflictTicks++;
        return n.busConflictTicks > 40;
    }

    /** 接管私有频道：注册为 owner、清冲突旗标（值/定义从本节点的求值重新建立）。
     *  Take over a private channel: register as owner and clear the conflict flag. */
    private static void takeoverPrivateChannel(GraphNode n, BlockPos pos, Level level) {
        SignalBus.registerPrivateChannel(n.signalName, new ChannelOwner(pos, n.id));
        setConflict(n, false, pos, -1, level);
        n.busConflictTicks = 0;
    }

    /** Take over the channel: register this node as owner, clear conflict flag, sync bands.
     *  接管频道：将此节点注册为 owner，清除冲突标志，同步 bands。 */
    private static void takeoverChannel(GraphNode n,
                                        BlockPos pos, Level level) {
        if (n.busInternalMap == null) n.busInternalMap = new java.util.HashMap<>();
        SignalBus.registerChannel(n.signalName, n.busInternalMap,
            new ChannelOwner(pos, n.id));
        setConflict(n, false, pos, -1, level);
        n.busConflictTicks = 0;
        if (n.signalBands != null && !n.signalBands.isEmpty()) {
            SignalBus.registerBands(n.signalName, n.signalBands);
            // 注册即定义（冲突恢复接管路径，同 registerGraphChannels）：声明类型随定义发布。
            // Register-time definition (the conflict-recovery takeover path, same as above):
            // declared types publish with the definition.
            SignalBus.setBandTypes(n.signalName, n.bandTypeMap());
            if (level instanceof ServerLevel sl) {
                ArPanelLiveSync.broadcast(sl, pos,
                    new BusBandSyncPacket(pos, n.signalName, n.signalBands, n.bandTypeCodes()));
            }
        } else {
            // 注册即定义（同 registerGraphChannels）/ register-time definition (same as above)
            SignalBus.retireBands(n.signalName);
        }
        n.bandsDirty = false;
    }
}
