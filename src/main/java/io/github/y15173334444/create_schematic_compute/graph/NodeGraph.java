package io.github.y15173334444.create_schematic_compute.graph;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.AbstractList;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;

/** 完整的节点图：节点 + 连接。 / The complete node graph: nodes + connections. */
public class NodeGraph {
    private final boolean isolatedPreview;

    /** 普通图的编辑操作使用共享频道端口。 / A regular graph edits through the shared channel port. */
    public NodeGraph() { this(false); }

    private NodeGraph(boolean isolatedPreview) { this.isolatedPreview = isolatedPreview; }

    /**
     * 创建临时示例图。接线和拆线只在同图内同步频道声明，隔离标志不写入存档。
     * Create a temporary diagram. Wiring changes mirror declarations only within this graph.
     * The isolation flag is never serialized.
     * @return 独立的空图 / a new empty, isolated graph
     */
    public static NodeGraph isolatedPreview() { return new NodeGraph(true); }

    /** @return 编辑与渲染是否只使用本图的频道声明 / whether editing and rendering use only this graph's channel declarations */
    public boolean isIsolatedPreview() { return isolatedPreview; }

    public final List<GraphNode> nodes = new ArrayList<>();
    // 连线表收成私有可变表 + 公开只读活视图（治本批拆分项 2）：结构增删只走变更口
    // （addConnection* / removeConnectionsIf / adoptConnection / 类内装载拷贝），域外
    // 直改在视图上抛 UnsupportedOperationException——「改完端点就补版本信号」的纪律
    // 由变更口一处写清（登记册条目 44）。元素**字段**改写（ACK 改号的原地端点改写）在
    // 拆分项 3（final）前仍经视图可达。
    // The connection table collapses into a private mutable list behind a public
    // read-only live view (the 治本批 redo's split item 2): structural changes go through
    // the change methods (addConnection* / removeConnectionsIf / adoptConnection / the
    // in-class load & copy) and out-of-class direct writes throw
    // UnsupportedOperationException on the view — the "rewrite then signal" discipline
    // lives once in the change methods (registry entry 44). Element **field** rewrites
    // (the ACK renumber's in-place endpoint rewrite) stay reachable through the view
    // until split item 3 (final).
    private final List<NodeConnection> connectionList = new ArrayList<>();
    public final List<NodeConnection> connections = Collections.unmodifiableList(connectionList);
    // 占位线只参与存档和编辑。保持求值侧 connections 和 inputCache 的既有语义。
    // Placeholder wires live only in storage and editing. Runtime connections and inputCache stay active-only.
    private final List<NodeConnection> inactiveConnections = new ArrayList<>();
    private final List<NodeConnection> stored = Collections.unmodifiableList(new AbstractList<>() {
        @Override public int size() { return connections.size() + inactiveConnections.size(); }
        @Override public NodeConnection get(int index) {
            int active = connections.size();
            return index < active ? connections.get(index) : inactiveConnections.get(index - active);
        }
    });

    /** 所有连线的只读活视图，含失效线。 / Read-only live view of all wires, including inactive ones. */
    public List<NodeConnection> storedConnections() { return stored; }

    public boolean isInactiveConnection(NodeConnection c) {
        return isPlaceholder(c.fromId) || isPlaceholder(c.toId);
    }

    private boolean isPlaceholder(int id) {
        GraphNode node = nodeMap.get(id);
        return node != null && node.isPlaceholder();
    }

    public boolean hasInactiveInput(int nodeId, int pinIdx) {
        for (var wire : inactiveConnections)
            if (wire.toId == nodeId && wire.toPin == pinIdx) return true;
        return false;
    }

    // 子图独立建图，直到父图有可能存在外线时才需要反向引用。引用不入存档。
    // A standalone child only needs a transient back-reference once the parent can have wires.
    private NodeGraph parentGraph;
    private GraphNode parentBox;

    private boolean hasParent() {
        return parentGraph != null && parentBox.subGraph == this && parentGraph.findNode(parentBox.id) == parentBox;
    }

    public int nextNodeId = 1;
    public int nextLayerIndex = 1;
    public int nextSortB = 1;

    /** 本图的玩家可见名称（编辑器顶栏可编辑，便携终端按此查找；空 = 回退到方块类型名）。
     *  随图序列化（save/load），走既有 op 同步链路 —— 不需要专门的同步包。
     *  Player-visible name of this graph (editable in the editor top bar, used by the
     *  portable terminal for lookup; empty = fall back to the block type name).
     *  Serialized with the graph (save/load) and synced through the existing op
     *  pipeline — no dedicated sync packet needed. */
    public String customName = "";

    // 共享视角书签（存入 NBT，多人协作同步）
    // Shared view bookmarks (stored in NBT, synced via multiplayer collaboration)
    public final List<Bookmark> bookmarks = new ArrayList<>();

    /** 视角书签：名称 + 摄像机状态。 / View bookmark: name + camera state. */
    public record Bookmark(String name, float camX, float camY, float zoom) {}

    // 缓存：O(1) 节点查找  /  Cache: O(1) node lookup
    private Map<Integer, GraphNode> nodeMap = new HashMap<>();
    // 缓存：O(1) 输入查询 key = (toId << 16) | toPin  /  Cache: O(1) input query
    private Map<Long, NodeConnection> inputCache = new HashMap<>();
    // 缓存：拓扑排序版本号，连接变化时递增  /  Cache: topological order version, incremented on connection changes
    private int topoVersion = 0;
    private List<Integer> topoOrder = null;

    /** 暴露 nodeMap 供 UI 重映射使用（GraphEditor 中的 ACK 处理器）。
     *  Expose nodeMap for UI remapping (ACK-handler in GraphEditor). */
    public Map<Integer, GraphNode> nodeMap() { return nodeMap; }

    /** 全局图版本号 — 任何影响渲染的变更（结构/参数/位置）时递增。
     *  Phase 2 脏标记框架用此值判断是否需要重新渲染。
     *  Global graph generation — incremented on any change that affects rendering
     *  (structure/params/position). Phase 2 dirty-flag framework uses this to
     *  determine whether re-render is needed. */
    public int graphGeneration = 0;
    public void bumpGeneration() { graphGeneration++; }

    /** 图变更信号（**唯一致效出口**，治本批拆分项 4）：清拓扑序 + 递增 {@code topoVersion}
     *  + 重建 inputCache + 递增 {@code graphGeneration}——拓扑半边与渲染半边一次发齐。一切
     *  改变节点/连线集、连接端点身份或引脚身份绑定的路径都从本口发信号：结构变更口收尾、
     *  直改族收尾（登记册条目 44 的「元素字段直改尾纪律」）、频段/公式形状变更、引脚集合
     *  整体替换。「只刷一半」（裸 {@code rebuildInputCache} 或裸 {@code bumpGeneration} 顶
     *  图变更信号）会让 topoVersion 键缓存（{@code transferWiredPins}、批量段邻域索引）端
     *  陈旧、求值遍持死 id。纯重绘（参数/位置/显示态变更）只走 {@link #bumpGeneration}；
     *  缓存修复/载入落定不发图变更信号（要补拓扑半边时用 {@link #invalidateTopo}，渲染
     *  半边由调用方自理——那是「图变更」之外的另一种话）。
     *  The one graph-change signal (the <b>single effective exit</b>, 治本批 split item 4):
     *  clears the topo order, bumps {@code topoVersion}, rebuilds the input cache and bumps
     *  {@code graphGeneration} — both halves at once. Every path that changes the node /
     *  connection set, a connection's endpoint identity or a pin-identity binding leaves
     *  through this exit: change-method tails, direct-write family tails (registry entry 44's
     *  element-field tail discipline), band / formula shape changes, wholesale pin-set
     *  replacements. Half-refreshing (a bare {@code rebuildInputCache} or bare
     *  {@code bumpGeneration} standing in for the signal) leaves the topoVersion-keyed caches
     *  stale and the evaluation walk holding dead ids. A plain redraw (param / position /
     *  display change) takes {@link #bumpGeneration} only; cache repairs and load settles send
     *  no graph-change signal (call {@link #invalidateTopo} when the topology half is due and
     *  manage the redraw half yourself — that is a different sentence from "the graph
     *  changed"). */
    public void signalGraphChange() {
        invalidateTopo();
        bumpGeneration();
    }

    public GraphNode addNode(NodeType type, float x, float y) {
        GraphNode node = new GraphNode(nextNodeId++, type, x, y);
        node.layerIndex = nextLayerIndex++;
        node.sortB = nextSortB++;
        nodes.add(node);
        nodeMap.put(node.id, node);
        signalGraphChange();
        return node;
    }

    /** 自定义节点入口（公开 API 波 1）：customId 在构造期给出 —— params 尺寸来自
     *  schema。内置节点走旧重载（customId 恒 null）。
     *  <p>Custom-node entry (public-API wave 1): customId reaches the constructor — the
     *  params size comes from the schema. Built-ins keep the old overload (customId null).</p> */
    public GraphNode addNode(NodeType type, String customId, float x, float y) {
        GraphNode node = new GraphNode(nextNodeId++, type, customId, x, y);
        node.layerIndex = nextLayerIndex++;
        node.sortB = nextSortB++;
        nodes.add(node);
        nodeMap.put(node.id, node);
        signalGraphChange();
        return node;
    }

    /** Adopt an externally-constructed node. Does NOT touch {@code nextNodeId}. */
    public void adoptNode(GraphNode node) {
        nodes.add(node);
        nodeMap.put(node.id, node);
        signalGraphChange();
    }

    public void removeNode(int id) {
        // 发布方离场 = 声明变空（「离场 ⟺ 暗」）：私有面即刻清定义 + 同图读方回灰——本口的
        // 直剪线不走 disconnectChannelSlot，同款纪律在此收口（BUS 面的频道生死由宿主 tick
        // 的注册快照/retireBands 语义管，不在此碰）。
        // A publisher leaving = its declaration goes empty ("departure ⟺ dark"): the private
        // face clears the definition and greys same-graph readers at once — this entry's
        // direct wire prune bypasses disconnectChannelSlot, so the same discipline closes
        // here (the BUS face's channel life-cycle stays with the host tick's registration
        // snapshot / retireBands semantics — untouched here).
        GraphNode gone = nodeMap.get(id);
        if (gone != null && gone.type == NodeType.PRIVATE_OUT && !gone.busConflict
            && gone.signalName != null && !gone.signalName.isEmpty()
            && gone.bandTypes != null && !gone.bandTypes.isEmpty()) {
            gone.bandTypes.set(0, PinType.EMPTY);
            publishChannelDefinition(gone);
        }
        nodes.removeIf(n -> n.id == id);
        removeWiresAndClearEncapSlots(c -> c.fromId == id || c.toId == id);
        nodeMap.remove(id);
        signalGraphChange();
    }

    public GraphNode findNode(int id) {
        return nodeMap.get(id);  // O(1) 查找  /  O(1) lookup
    }

    /** 存储序中首个指定类型的节点 id；无则 -1。
     *  变速器用它挑「谁在驱动目标」（首个 TX_OUT），并让**代理态判定与目标取值同源**
     *  —— 两条路径各写一遍遍历就会漂移成「盒里写(代理)、实际听滚轮」。
     *  Id of the first node of the given type in storage order, or -1 when absent. The
     *  transmission uses it to pick which node drives the target (first TX_OUT) and to keep the
     *  proxy flag and the target value derived from the SAME decision — two hand-rolled scans
     *  would drift into "the box says proxied, the wheel still wins". */
    public int firstNodeIdOfType(NodeType type) {
        for (var n : nodes) {
            if (n.type == type) return n.id;
        }
        return -1;
    }

    /** 重建节点查找映射（包内口：外部修改节点列表后修复查找表——如夹具/装载路径；节点
     *  增删口自身已增量维护 nodeMap）。跨包调用编译期封死（拆分项 4 收尾）。
     *  Rebuild the node lookup map (package-private: repairs the lookup after an external
     *  node-list mutation — fixtures / load paths; the add/remove entries maintain nodeMap
     *  incrementally). Cross-package calls are compile-time dead (split item 4's tail). */
    void rebuildNodeMap() {
        nodeMap.clear();
        for (var n : nodes) nodeMap.put(n.id, n);
    }

    // ── 读方上游点亮的频道定义读口（接口下沉同款：graph 不直连 network.SignalBus）──
    // The channel-definition read face for the reader-side "upstream lights up"
    // (interface sinking as usual: the graph package never touches network.SignalBus).

    /** 频道定义读口（{@link SignalBusPort}；null = 无跨图定义源，仅同图发布方点亮）。
     *  生产由根包在模组构造时接 {@code SignalBus.PORT}（{@code SchematicCompute} 同款
     *  「graph 侧不直连、根包接线」纪律）；headless 测试可留空或接桩。
     *  The channel-definition read face ({@link SignalBusPort}; null = no cross-graph
     *  definition source — only the same-graph publisher lights). Production wires
     *  {@code SignalBus.PORT} at mod construction (the same "graph stays decoupled, the
     *  root wires it" discipline as {@code SchematicCompute}); headless tests may leave it
     *  unwired or inject a stub. */
    private static SignalBusPort sharedSignalBus;

    /** 接线频道定义读口（null = 拆线复位）。 / Wire the channel-definition read face
     *  (null = unwire and reset). */
    public static void setSignalBus(SignalBusPort port) { sharedSignalBus = port; }

    // 示例图跳过跨图读写，普通图仍跟随宿主接线。 / Previews skip cross-graph I/O. Regular graphs follow the host binding.
    private SignalBusPort channelPort() { return isolatedPreview ? null : sharedSignalBus; }

    /** 封装连线的只读预检，供手势、服务端和落线共用。只有子图的输出节点可原子换源。
     *  Read-only preflight for encapsulation wires. Only child outputs can swap live drivers. */
    public boolean canConnectEncap(int fromId, int fromPin, int toId, int toPin) {
        GraphNode from = findNode(fromId), to = findNode(toId);
        if (from == null || to == null || !touchesEncap(from, to) || from.isPlaceholder() || to.isPlaceholder()
                || from.outputPinId(fromPin) == null || to.inputPinId(toPin) == null
                || wouldCreateCycle(fromId, toId)) return false;
        NodeConnection occupied = inputCache.get(key(toId, toPin));
        if (occupied != null && (to.type != NodeType.ENCAP_OUTPUT
                || (occupied.fromId == fromId && occupied.fromPin == fromPin))) return false;
        if (from.type == NodeType.ENCAP_INPUT) {
            if (to.type == NodeType.ENCAP_OUTPUT) return true;
            PinType wanted = to.inputType(toPin);
            if (wanted == PinType.EMPTY) return false;
            // 直通的 FLOAT 只是缺省，不能据此拒绝第一个明确类型的消费者。
            // A pass-through's default FLOAT must not lock out the first concrete consumer.
            for (var wire : stored) {
                if (wire.fromId != fromId) continue;
                GraphNode consumer = findNode(wire.toId);
                if (consumer != null && consumer.type != NodeType.ENCAP_OUTPUT
                        && !peerAccepts(wire, true, wanted)) return false;
            }
            return true;
        }
        PinType source = readerUpstreamType(from, fromPin);
        if (source == null || source == PinType.EMPTY) source = from.outputType(fromPin);
        if (source == PinType.EMPTY) return false;
        if (to.type == NodeType.ENCAP_OUTPUT) return true;
        if (to.isChannelPublisher()) return to.bandTypes != null && toPin < to.bandTypes.size();
        return source == to.inputType(toPin);
    }

    /** 按稳定身份预检。内线类型段随接线改变，父图引脚须严格匹配当前类型和子节点编号。
     *  Preflight by identity. Inner types can drift during wiring, outer pins match type and child id. */
    public boolean canConnectEncap(int fromId, String fromPinId, int toId, String toPinId) {
        GraphNode from = findNode(fromId), to = findNode(toId);
        if (from == null || to == null) return false;
        int f = from.outputPinIndex(fromPinId), t = to.inputPinIndex(toPinId);
        return validEncapPinIds(from, fromPinId, f, to, toPinId, t) && canConnectEncap(fromId, f, toId, t);
    }

    private static boolean validEncapPinIds(GraphNode from, String source, int f, GraphNode to, String target, int t) {
        if (f < 0 || t < 0 || !PinId.isTyped(source) || !PinId.isTyped(target)) return false;
        // 只有子图端点和频道声明允许换段。固定引脚的错误类型不能借参段救援替换旧线。
        // Only inner and channel pins may change domains. A mistyped fixed pin cannot replace a wire.
        return (from.type == NodeType.ENCAP_INPUT || from.isChannelNode() || PinId.typeOf(source) == from.outputType(f))
            && (to.type == NodeType.ENCAP_OUTPUT || to.isChannelNode() || PinId.typeOf(target) == to.inputType(t));
    }

    /** 引脚校验和服务端回显覆盖同一批封装内外线。
     *  Pin validation and ordered server echoes cover the same inner and outer wires. */
    public static boolean touchesEncap(GraphNode from, GraphNode to) {
        return isEncap(from) || isEncap(to);
    }

    private static boolean isEncap(GraphNode n) {
        return n != null && (n.type == NodeType.ENCAP_INPUT || n.type == NodeType.ENCAP_OUTPUT
            || n.type == NodeType.ENCAPSULATION);
    }

    public boolean addConnection(int fromId, int fromPin, int toId, int toPin) {
        GraphNode fromNode = nodeMap.get(fromId);
        GraphNode toNode = nodeMap.get(toId);
        if (touchesEncap(fromNode, toNode)) {
            if (!canConnectEncap(fromId, fromPin, toId, toPin)) return false;
            lightReaderFromUpstream(fromNode, fromPin);
            autoDeclareChannelSlot(fromNode, fromPin, toNode, toPin);
            if (toNode.type == NodeType.ENCAP_OUTPUT)
                connectionList.removeIf(c -> c.toId == toId && c.toPin == toPin);
            return connect(new NodeConnection(fromId, fromNode.outputPinId(fromPin), fromPin,
                toId, toNode.inputPinId(toPin), toPin));
        }
        if (inputCache.containsKey(key(toId, toPin)) || fromId == toId) return false;
        if ((fromNode != null && fromNode.isPlaceholder()) || (toNode != null && toNode.isPlaceholder())) return false;
        if (hasInactiveInput(toId, toPin)
                && (fromNode == null || fromNode.outputPinId(fromPin) == null)) return false;
        lightReaderFromUpstream(fromNode, fromPin);
        autoDeclareChannelSlot(fromNode, fromPin, toNode, toPin);
        if (fromNode != null && toNode != null && !pinDomainsMatch(fromNode, fromPin, toNode, toPin)) return false;
        String fPid = fromNode != null ? fromNode.outputPinId(fromPin) : null;
        String tPid = toNode != null ? toNode.inputPinId(toPin) : null;
        return connect(new NodeConnection(fromId, fPid, fromPin, toId, tPid, toPin));
    }

    /** 通过校验的新线才替换旧失效线，避免重装后同一输入有两个来源。
     *  Only an admitted wire supersedes an inactive source, avoiding two drivers on reinstall. */
    private boolean connect(NodeConnection wire) {
        inactiveConnections.removeIf(c -> c.toId == wire.toId && c.toPin == wire.toPin);
        connectionList.add(wire);
        signalGraphChange();
        return true;
    }

    /** 按谓词摘除连线（结构变更口）：真摘除才发版本信号（无命中 = 无变更、无信号）。
     *  域外 removeIf 族全部收编本口——直改只读视图会抛 UnsupportedOperationException。
     *  Remove connections by predicate (the structural change method): the version signal
     *  follows an actual removal only (no match = no change = no signal). The out-of-class
     *  removeIf family all converges here — a direct write on the read-only view throws. */
    public boolean removeConnectionsIf(java.util.function.Predicate<NodeConnection> filter) {
        boolean removed = removeWiresAndClearEncapSlots(filter);
        if (removed) {
            signalGraphChange();
        }
        return removed;
    }

    private boolean removeWiresAndClearEncapSlots(java.util.function.Predicate<NodeConnection> filter) {
        var cut = new ArrayList<NodeConnection>();
        boolean removed = removeStoredIf(c -> {
            if (!filter.test(c)) return false;
            var from = findNode(c.fromId);
            if (from != null && from.type == NodeType.ENCAPSULATION) cut.add(c);
            return true;
        });
        clearEncapSlots(cut);
        return removed;
    }

    /** 裁外线与直接断线同样回灰。按稳定身份定位发布槽，避免误清重排或已接新源的槽。
     *  Pruned outer wires clear publishers just like a disconnect. Respect reordering and new drivers. */
    private void clearEncapSlots(List<NodeConnection> cut) {
        for (var wire : cut) {
            GraphNode from = findNode(wire.fromId), to = findNode(wire.toId);
            if (from == null || from.type != NodeType.ENCAPSULATION || to == null || !to.isChannelPublisher()) continue;
            int slot = wire.toPinId == null ? wire.toPin : to.inputPinIndex(wire.toPinId);
            if (slot >= 0 && stored.stream().noneMatch(c -> c.toId == to.id && c.toPin == slot))
                disconnectChannelSlot(to.id, slot);
        }
    }

    private boolean removeStoredIf(java.util.function.Predicate<NodeConnection> filter) {
        boolean removed = connectionList.removeIf(filter);
        return inactiveConnections.removeIf(filter) || removed;
    }

    private void pruneStale(List<NodeConnection> stale) {
        connectionList.removeAll(stale);
        inactiveConnections.removeAll(stale);
    }

    private void storeConnection(NodeConnection c) {
        if (isInactiveConnection(c)) inactiveConnections.add(c);
        else connectionList.add(c);
    }

    /** 原样登记一条连线（夹具/外部构造件的落表口，对仗 {@code adoptNode}）：不做引脚域校验、
     *  不跑连接即声明，登记后发版本信号。生产落线走 {@code addConnection*}。
     *  Adopt an externally-constructed connection as-is (the fixture/raw entry, parallel to
     *  {@code adoptNode}): no pin-domain checks, no declare-at-connect — adds and signals.
     *  Production wire landings go through {@code addConnection*}. */
    public void adoptConnection(NodeConnection c) {
        storeConnection(c);
        signalGraphChange();
    }

    /** ACK 改号（变更口，治本批拆分项 3）：节点改号 + 连接**换新对象**——{@code fromId/toId}
     *  是 final，原地改端点编译期封死，改号只能换对象（{@code withEndpointIds} 照传 pinId
     *  与缓存索引）。节点映射换键、版本信号随发。持有旧连接对象的引用自此为孤儿（final
     *  端点 + 换对象的构造性后果）：现役消费面（命中测试 {@code hitConn} 等）按即时活查取
     *  线、不缓存跨改号的连接引用，孤儿面在实机不可达；未来若有缓存连接引用的路径，必须
     *  按条目 41「按 id 重取」续命。
     *  The ACK renumber (change method, split item 3): the node renumbers and the
     *  connections <b>swap in new objects</b> — {@code fromId/toId} are final, so in-place
     *  endpoint rewrites are compile-time dead and a renumber can only swap objects
     *  ({@code withEndpointIds} carries the pinIds and cached indices over). The node map
     *  rekeys and the version signal follows. Any reference to an old connection object is
     *  orphaned by construction (final endpoints + object swaps): today's consumers (the hit
     *  tester's {@code hitConn} etc.) live-query the table and never hold a connection across
     *  a renumber, so the orphan face is unreachable in practice — a future path that caches
     *  connection references must re-fetch by id (entry 41's discipline). */
    public void remapNodeId(int oldId, int newId) {
        if (oldId == newId) return;
        GraphNode node = nodeMap.get(oldId);
        if (node == null) return;
        nodeMap.remove(oldId);
        node.id = newId;
        nodeMap.put(newId, node);
        remapConnections(connectionList, oldId, newId);
        remapConnections(inactiveConnections, oldId, newId);
        nextNodeId = Math.max(nextNodeId, newId + 1);
        if (hasParent() && (node.type == NodeType.ENCAP_INPUT || node.type == NodeType.ENCAP_OUTPUT)) {
            String before = PinId.format(node.encapType, Integer.toString(oldId));
            String after = PinId.format(node.encapType, Integer.toString(newId));
            for (var c : parentGraph.stored) {
                if (node.type == NodeType.ENCAP_INPUT && c.toId == parentBox.id && before.equals(c.toPinId))
                    c.toPinId = after;
                if (node.type == NodeType.ENCAP_OUTPUT && c.fromId == parentBox.id && before.equals(c.fromPinId))
                    c.fromPinId = after;
            }
        }
        signalGraphChange();
    }

    private static void remapConnections(List<NodeConnection> wires, int oldId, int newId) {
        for (int i = 0; i < wires.size(); i++) {
            NodeConnection c = wires.get(i);
            if (c.fromId == oldId || c.toId == oldId) {
                wires.set(i, c.withEndpointIds(
                    c.fromId == oldId ? newId : c.fromId,
                    c.toId == oldId ? newId : c.toId));
            }
        }
    }

    /** 连接即声明（全切换模型不变量，一处写清、全路径生效）：落线时目标是 BUS_OUT 频段脚 /
     *  PRIVATE_OUT 频道脚、对端有显式类型且与现声明不同 → 槽位声明切成对端类型（空槽补
     *  声明、显式声明随连接改写）。手势、撤销重接、远端 ADD_CONN、粘贴都走
     *  {@link PinType#autoDeclareFrom} 同一判定，「已连的槽位声明 = 线的类型」在每条路径
     *  成立（手势层的 SET_PIN_TYPE 快路径提前得到同一结果并携带同步编排）。
     *  Declare-at-connect (the full-switch model invariant, written once for every path):
     *  when a wire lands on a BUS_OUT band pin / PRIVATE_OUT channel pin and the peer carries
     *  an explicit type differing from the slot's declaration, the slot switches to the peer's
     *  type (empty slots fill, explicit declarations rewrite). Gestures, undo rewires, remote
     *  ADD_CONNs and pastes all decide through {@link PinType#autoDeclareFrom}, so "a wired
     *  slot's declaration equals the wire's type" holds everywhere (the gesture-level
     *  SET_PIN_TYPE fast path reaches the same result earlier and carries the sync). */
    private void autoDeclareChannelSlot(GraphNode fromNode, int fromPin, GraphNode toNode, int toPin) {
        if (fromNode == null || toNode == null
            || (toNode.type != NodeType.BUS_OUT && toNode.type != NodeType.PRIVATE_OUT)
            || toNode.bandTypes == null || toPin < 0 || toPin >= toNode.bandTypes.size()
            || toPin >= (toNode.type == NodeType.PRIVATE_OUT ? 1
                : (toNode.signalBands != null ? toNode.signalBands.size() : 0))) return;
        PinType declared = PinType.autoDeclareFrom(toNode.bandType(toPin), fromNode.outputType(fromPin));
        if (declared != null) toNode.bandTypes.set(toPin, declared);
        publishChannelDefinition(toNode);
    }

    /** 发布方声明 → 频道定义的**即刻发布面**（「本端声明就是频道定义」）：冲突节点不算定义。
     *  客户端本地镜像落客户端键空间（徽标 {@code effective(本地声明, 定义)} 即刻亮，不等
     *  首次连线、不等求值回灌），服务端落权威键空间（随版本戳广播订阅方）。BUS 面此前由
     *  手势层 {@code syncBusBands} 乐观写承担，私有面只挂 {@code BusEval} 求值写——编辑期
     *  （未求值）读方徽标恒灰（2026-12-05 实机）。此处收成发布方声明的一处写清。
     *  The <b>immediate publish face</b> of publisher declaration → channel definition
     *  ("the local declaration IS the channel definition"); a conflicted node defines
     *  nothing. The client's local mirror lands in the client keyspace (the badge's
     *  {@code effective(local, definition)} lights at once — no first-connect wait, no
     *  eval-round-trip wait), the server writes the authoritative keyspace (broadcast to
     *  subscribers with the version stamp). The BUS face used to rely on the gesture layer's
     *  optimistic {@code syncBusBands} write while the private face hung only on BusEval's
     *  eval-time write — the reader badge stayed grey while editing (in-game 2026-12-05).
     *  This converges the publisher-declaration publish into one write. */
    private void publishChannelDefinition(GraphNode pub) {
        if (pub == null || pub.busConflict || pub.signalName == null || pub.signalName.isEmpty()
            || pub.bandTypes == null) return;
        SignalBusPort signalBus = channelPort();
        if (signalBus != null) {
            if (pub.type == NodeType.PRIVATE_OUT) {
                PinType t = pub.bandType(0);
                signalBus.setPrivateType(pub.signalName, t);
                // 型走值清（「裁线并清值」的值面）：类型离开某载体即清该载体的旧值——
                // putVec3 侧道在型走后无人再写，旧值会残余供旧型读者照读（实机 2026-12-05：
                // 跨方块 v3 改空后探针残留 32，f32 无残余——浮点载体每 tick 被重写）。
                // 当前载体不碰（下一拍求值照常刷新）；AUDIO 载体自走新鲜度门控。
                // Clear on type-leave ("cut wires and clear values", the value face): leaving
                // a carrier clears its old value — the putVec3 side channel is never written
                // again after the type leaves, and the stale value keeps feeding old-typed
                // readers (in-game 2026-12-05: a cross-block v3→empty left probe residue 32,
                // f32 left none — the float carrier is rewritten every tick). The current
                // carrier is untouched (the next eval refreshes it); the AUDIO carrier rides
                // its own freshness gate.
                if (t != PinType.VEC3) signalBus.putVec3(pub.signalName, Vec3f.ZERO);
                if (t != PinType.FLOAT) signalBus.put(pub.signalName, 0f);
            } else if (pub.type == NodeType.BUS_OUT) {
                signalBus.setBandTypes(pub.signalName, pub.bandTypeMap());
            }
        }
        mirrorReadersOf(pub);
    }

    /** 同图读方随上游镜像（声明亮 / 断开灰）：「上游断开一律回灰（手动声明同样清）」的读方
     *  延伸——读方槽位是上游声明的本地缓存，徽标（{@code effective}）与连接门
     *  （{@code outputType}）都读它，上游变空后槽位不回灰就会「徽标停在旧型、还能连出」
     *  （2026-12-05 实机）。跨图读方不在此扫：定义经包面同步，连接时点亮兜底。
     *  Same-graph readers mirror the upstream (light on declare / grey on dark): the reader
     *  extension of "upstream disconnect always greys (manual declarations clear alike)" —
     *  the reader's slot is the upstream declaration's local cache, read by the badge
     *  ({@code effective}) and the connect gate ({@code outputType}); a slot that fails to
     *  grey leaves "badge stuck on the old type, still connectable" (in-game 2026-12-05).
     *  Cross-graph readers are not swept here: their definition rides the packet sync and
     *  the connect-time lighting backstops. */
    private void mirrorReadersOf(GraphNode pub) {
        if (pub == null || pub.signalName == null || pub.signalName.isEmpty()) return;
        for (GraphNode r : nodes) {
            if ((r.type != NodeType.BUS_IN && r.type != NodeType.PRIVATE_IN)
                || r.bandTypes == null || r.signalName == null
                || !r.signalName.equals(pub.signalName)) continue;
            if (pub.type == NodeType.PRIVATE_OUT && r.type == NodeType.PRIVATE_IN
                && !r.bandTypes.isEmpty()) {
                applyReaderSlotType(r, 0, pub.bandType(0));
            } else if (pub.type == NodeType.BUS_OUT && r.type == NodeType.BUS_IN
                && r.signalBands != null && pub.signalBands != null && pub.bandTypes != null) {
                for (int pi = 0; pi < pub.signalBands.size() && pi < pub.bandTypes.size(); pi++) {
                    int slot = r.signalBands.indexOf(pub.signalBands.get(pi));
                    if (slot >= 0 && slot < r.bandTypes.size())
                        applyReaderSlotType(r, slot, pub.bandType(pi));
                }
            }
        }
    }

    /** 读方灰槽的「上游点亮」（落线触发、与展示面同源）：BUS_IN/PRIVATE_IN 动态出脚未声明时，
     *  从上游声明点亮本地槽——① 频道定义（{@link SignalBusPort#privateType} /
     *  {@link SignalBusPort#bandType}，徽标 {@code PinType.effective} 合并的同源），② 同图
     *  发布方（BUS_OUT/PRIVATE_OUT 同名同频段/频道）的声明表（定义未回灌窗口的补充）。
     *  上游两源皆空保持灰：暗源拒接是定案（BandAutoDeclareTest）。「标签 ⟺ 可连接」由此
     *  成立——展示面与连接门读同一份声明。
     *  "Upstream lights up" for a grey reader pin (landed at connect, one source with the
     *  display face): an undeclared BUS_IN/PRIVATE_IN dynamic output fills its local slot
     *  from the upstream declaration — (1) the channel definition ({@link SignalBusPort#privateType}
     *  / {@link SignalBusPort#bandType}, the same source the badge's {@code PinType.effective}
     *  merges), (2) the same-graph publisher's declaration table (the not-yet-propagated
     *  window). With no upstream on either source the pin stays grey — a dark source refuses
     *  wires by ruling (BandAutoDeclareTest). "Label ⟺ connectable" follows: the display face
     *  and the connect gate read one declaration. */
    private PinType readerUpstreamType(GraphNode fromNode, int fromPin) {
        if (fromNode == null || (fromNode.type != NodeType.BUS_IN && fromNode.type != NodeType.PRIVATE_IN)
            || fromNode.bandTypes == null || fromPin < 0 || fromPin >= fromNode.bandTypes.size()
            || fromNode.signalName == null || fromNode.signalName.isEmpty()) return null;
        String band = fromNode.type == NodeType.PRIVATE_IN ? null
            : (fromNode.signalBands != null && fromPin < fromNode.signalBands.size()
                ? fromNode.signalBands.get(fromPin) : null);
        // ① 频道定义（徽标同源）/ the channel definition (the badge's source)
        SignalBusPort signalBus = channelPort();
        PinType t = signalBus == null ? null
            : (fromNode.type == NodeType.PRIVATE_IN
                ? signalBus.privateType(fromNode.signalName)
                : signalBus.bandType(fromNode.signalName, band));
        // ② 同图发布方声明（定义未回灌窗口）/ the same-graph publisher's declaration
        //   (the not-yet-propagated window)
        if (t == null || t == PinType.EMPTY) {
            for (GraphNode pub : nodes) {
                if ((pub.type != NodeType.BUS_OUT && pub.type != NodeType.PRIVATE_OUT)
                    || !fromNode.signalName.equals(pub.signalName) || pub.bandTypes == null) continue;
                int slot = pub.type == NodeType.PRIVATE_OUT ? 0
                    : (band != null && pub.signalBands != null ? pub.signalBands.indexOf(band) : -1);
                if (slot < 0 || slot >= pub.bandTypes.size()) continue;
                PinType pt = pub.bandType(slot);
                if (pt != PinType.EMPTY) { t = pt; break; }
            }
        }
        return t;
    }

    private void lightReaderFromUpstream(GraphNode fromNode, int fromPin) {
        PinType t = readerUpstreamType(fromNode, fromPin);
        // 上游为实即**全跟随改写**（不只补空槽）：跨图读方的改型路径——「属性跟频道走」。
        // 上游为空不动槽位（暗源 + 手动声明的既有语义；回灰走镜像/定义事件面）。
        // A real upstream <b>rewrites</b> the slot (not just fills empty ones): the
        // cross-graph reader's retype path — "the property rides the channel". An empty
        // upstream leaves the slot alone (the dark-source + manual-declaration semantics;
        // greying rides the mirror / definition-event face).
        if (t != null && t != PinType.EMPTY && applyReaderSlotType(fromNode, fromPin, t)) {
            signalGraphChange();
        }
    }

    /** 读方槽改型的统一口（「类型合法性优先于保线」契约）：类型换段重绑 + 对端不匹配
     *  剪除——与 {@code setPrivatePinType}/{@code reconcileBands} 的改型契约同款（总线面
     *  改型裁线的既有语义），此前读方镜像只写槽、不裁线不清值（实机 2026-12-05）。
     *  裁线后下游读默认值即「清值」的可观测形态。
     *  The reader-slot retype kernel ("type legality wins over keeping wires"): the
     *  type-segment rebind + the mismatched-peer prune — the same contract as
     *  {@code setPrivatePinType}/{@code reconcileBands} (the BUS face's existing retype
     *  semantics); the reader mirrors used to write the slot only, cutting nothing and
     *  clearing nothing (in-game 2026-12-05). After the cut the downstream reads defaults —
     *  the observable "value cleared" shape. */
    private boolean applyReaderSlotType(GraphNode reader, int pin, PinType t) {
        if (reader == null || t == null || reader.bandTypes == null
            || pin < 0 || pin >= reader.bandTypes.size()) return false;
        PinType oldT = reader.bandType(pin);
        if (oldT == t) return false;
        String param = reader.type == NodeType.PRIVATE_IN ? "0"
            : (reader.signalBands != null && pin < reader.signalBands.size()
                ? reader.signalBands.get(pin) : String.valueOf(pin));
        var stale = new ArrayList<NodeConnection>();
        retargetPinId(reader, PinId.format(oldT, param), PinId.format(t, param), true, stale);
        reader.bandTypes.set(pin, t);
        if (!stale.isEmpty()) pruneStale(stale);
        return true;
    }

    /** 定义事件面的读方镜像（跨图读方的连续入口——私有类型包落地时调）：定义改型即改写
     *  读方槽、定义变空即回灰（「上游断开一律回灰（手动声明同样清）」的事件语义）。
     *  BUS 面逐频段类型随 `BusBandSyncPacket` 的收敛走，不在本口（单类型口只服务私有）。
     *  The definition-event reader mirror (the continuous entry for cross-graph readers —
     *  called when the private-type packet lands): a definition retype rewrites the reader
     *  slots, an empty definition greys them ("upstream disconnect always greys — manual
     *  declarations clear alike", the event semantics). The BUS face's per-band types ride
     *  BusBandSyncPacket's convergence, not this single-type port (private only). */
    public boolean lightReadersOfChannel(String channel, PinType t) {
        if (channel == null || channel.isEmpty() || t == null) return false;
        boolean changed = false;
        for (GraphNode r : nodes) {
            if (r.type != NodeType.PRIVATE_IN || r.bandTypes == null || r.bandTypes.isEmpty()
                || !channel.equals(r.signalName)) continue;
            changed |= applyReaderSlotType(r, 0, t);
        }
        if (changed) {
            signalGraphChange();
        }
        return changed;
    }

    /** 上游断开自动回灰（一律回灰：无线即空）：被摘线的目标是 BUS_OUT 频段脚 / PRIVATE_OUT
     *  频道脚时该槽声明清回 EMPTY——「上游未连接/断开 ⟺ 灰」的不变量，同样一处写清、
     *  全路径生效（手势删线 / 撤销 / 远端 REMOVE_CONN 同规则）。下游旧线随后由频段收敛
     *  传播 + 类型换段重绑的「对端不匹配剪除」契约剪除（类型合法性优先于保线）。
     *  Upstream disconnect reverts to grey (always: no wire = empty): when the removed wire's
     *  target is a BUS_OUT band pin / PRIVATE_OUT channel pin, its slot clears to EMPTY — the
     *  "upstream unconnected/disconnected ⟺ grey" invariant, written once for every path
     *  (gesture deletes, undo, remote REMOVE_CONNs). Downstream wires are then pruned by the
     *  type-segment rebind's "peer mismatch prunes" contract once the change rides the
     *  convergence (type legality wins over keeping wires). */
    private void disconnectChannelSlot(int toId, int toPin) {
        GraphNode to = nodeMap.get(toId);
        if (to != null && (to.type == NodeType.BUS_OUT || to.type == NodeType.PRIVATE_OUT)
            && to.bandTypes != null && toPin >= 0 && toPin < to.bandTypes.size()
            && toPin < (to.type == NodeType.PRIVATE_OUT ? 1
                : (to.signalBands != null ? to.signalBands.size() : 0))) {
            to.bandTypes.set(toPin, PinType.EMPTY);
            publishChannelDefinition(to);
        }
    }

    /** 引脚载荷类型兼容：声明类型严格相等（AUDIO↔AUDIO、FLOAT↔FLOAT、VEC3↔VEC3），且
     *  **任一端未声明（空）即拒**——「下游可连 ⟺ 上游有连线」的连接门：灰槽位拒接新线
     *  （空↔空暗桥同样拒），上游点亮（接线自动声明）后才可连接——类型定义只来自连线。
     *  BUS/PRIVATE 频段引脚也按**声明类型**参与严格匹配（任意域豁免已随传输收编退役）——
     *  音频走总线/私有频段 = 把频段声明为 AUDIO 后再接线。
     *  Pin payload-type compatibility: declared types must match strictly AND neither end may
     *  be undeclared (empty) — the downstream gate "a downstream connect needs the upstream
     *  wired/declared": grey band pins refuse new wires (empty↔empty dark bridges included)
     *  until the upstream lights up (auto-declare at connect / a manual chip declaration).
     *  BUS/PRIVATE band pins match by their declared type too (the any-domain exemption
     *  retired with the transport consolidation). */
    private static boolean pinDomainsMatch(GraphNode fromNode, int fromPin, GraphNode toNode, int toPin) {
        PinType f = fromNode.outputType(fromPin), t = toNode.inputType(toPin);
        return f == t && f != PinType.EMPTY;
    }

    /** 按稳定身份解析后共用整数路径的校验和原子替换。
     *  Resolve stable identities before the shared validation and atomic replacement. */
    public boolean addConnectionWithPinIds(int fromId, String fromPinId, int toId, String toPinId) {
        GraphNode from = findNode(fromId), to = findNode(toId);
        if (from == null || to == null || from.isPlaceholder() || to.isPlaceholder()) return false;
        int f = from.outputPinIndex(fromPinId), t = to.inputPinIndex(toPinId);
        if (touchesEncap(from, to) && !validEncapPinIds(from, fromPinId, f, to, toPinId, t)) return false;
        return f >= 0 && t >= 0 && addConnection(fromId, f, toId, t);
    }

    public void removeConnection(int fromId, int fromPin, int toId, int toPin) {
        // Try exact match first (index-based); fall back to pinId match if
        // indices were shifted by band reordering between creation and removal.
        boolean removed = removeStoredIf(c ->
            c.fromId == fromId && c.fromPin == fromPin
            && c.toId == toId && c.toPin == toPin);
        if (!removed) {
            // PinId-based fallback: find by node+pinId
            GraphNode fromNode = nodeMap.get(fromId);
            GraphNode toNode = nodeMap.get(toId);
            String fPid = fromNode != null ? fromNode.outputPinId(fromPin) : null;
            String tPid = toNode != null ? toNode.inputPinId(toPin) : null;
            if (fPid != null || tPid != null) {
                final String ff = fPid, tt = tPid;
                removed = removeStoredIf(c -> {
                    if (c.fromId != fromId || c.toId != toId) return false;
                    boolean fMatch = ff != null ? ff.equals(c.fromPinId) : c.fromPin == fromPin;
                    boolean tMatch = tt != null ? tt.equals(c.toPinId) : c.toPin == toPin;
                    return fMatch && tMatch;
                });
            }
        }
        // 回灰只跟真实摘除走：迟到/重复的 REMOVE_CONN（没摘掉任何线）不得清掉新线的声明。
        // The grey-out only follows an actual removal: a late/duplicate REMOVE_CONN (that
        // removed nothing) must not clear the declaration of a newer wire.
        if (removed) disconnectChannelSlot(toId, toPin);
        signalGraphChange();
    }

    /** 按稳定 pinId 删除连线（撤销恢复 / REMOVE_CONN 携带 pinId 时用）。两端 pinId 都须非空。
     *  Remove a connection by stable pinIds (undo restore / pinId-carrying REMOVE_CONN).
     *  Both pinIds must be non-null. Returns whether a connection was removed. */
    public boolean removeConnectionByPinIds(int fromId, String fromPinId, int toId, String toPinId) {
        if (fromPinId == null || toPinId == null) return false;
        // 拆掉定型线会同时改写剩余直通线的两端。批量撤销仍按唯一一对子节点的 0 号脚识别。
        // Removing a constraint retypes both pass-through ends. Undo still identifies the same two single pins.
        GraphNode from = findNode(fromId), target = findNode(toId);
        boolean direct = from != null && from.type == NodeType.ENCAP_INPUT
            && target != null && target.type == NodeType.ENCAP_OUTPUT
            && PinId.isTyped(fromPinId) && PinId.isTyped(toPinId)
            && "0".equals(PinId.paramOf(fromPinId)) && "0".equals(PinId.paramOf(toPinId));
        boolean removed = removeStoredIf(c ->
            c.fromId == fromId && c.toId == toId
            && (direct || (fromPinId.equals(c.fromPinId) && toPinId.equals(c.toPinId))));
        if (removed) {
            GraphNode to = nodeMap.get(toId);
            disconnectChannelSlot(toId, to != null ? to.inputPinIndex(toPinId) : -1);
            signalGraphChange();
        }
        return removed;
    }

    /** 获取拓扑排序（缓存，仅在连接变化时重算）。
     *  Get topological order (cached, recomputed only on connection changes). */
    public List<Integer> getTopoOrder() {
        if (topoOrder != null) return topoOrder;
        return computeTopoOrder();
    }

    /** 返回拓扑版本号，供外部判断图是否变化。
     *  Return the topological version number for external callers to detect graph changes. */
    public int topoVersion() { return topoVersion; }

    // ── 传输连线引脚缓存（编辑器渲染着色用）/ transfer-wired pin cache (editor tinting) ──
    /** 总线/私有传输节点类型：与这些节点相连的引脚在编辑器中自动变色（长距传输一眼可辨）。
     *  Transfer node types: pins wired to these auto-tint in the editor so long-range
     *  transfer hops read at a glance. */
    private static final EnumSet<NodeType> TRANSFER_TYPES =
        EnumSet.of(NodeType.BUS_IN, NodeType.BUS_OUT, NodeType.PRIVATE_IN, NodeType.PRIVATE_OUT);
    private int transferPinVersion = -1;
    private final Set<Long> transferWiredPins = new HashSet<>();

    /** 该 (节点, 引脚) 是否连着总线/私有传输节点（编辑器引脚着色用）。
     *  缓存按拓扑版本失效——加/删连线/节点都会 bump 版本号，O(E) 重建摊销到首次查询。
     *  Whether this (node, pin) is wired to a BUS/PRIVATE transfer node (editor pin tinting).
     *  The cache invalidates with the topology version — every add/remove bumps it, and the
     *  O(E) rebuild amortises into the first query after a change. */
    public boolean isTransferWired(int nodeId, int pin, boolean output) {
        if (topoVersion != transferPinVersion) {
            transferWiredPins.clear();
            for (NodeConnection c : connections) {
                GraphNode fn = nodeMap.get(c.fromId);
                GraphNode tn = nodeMap.get(c.toId);
                if (fn == null || tn == null) continue;
                if (TRANSFER_TYPES.contains(fn.type) || TRANSFER_TYPES.contains(tn.type)) {
                    transferWiredPins.add(transferPinKey(c.fromId, true, c.fromPin));
                    transferWiredPins.add(transferPinKey(c.toId, false, c.toPin));
                }
            }
            transferPinVersion = topoVersion;
        }
        return transferWiredPins.contains(transferPinKey(nodeId, output, pin));
    }

    /** 该 (频段节点, 引脚) 的**声明载荷类型**是否 AUDIO（频段引脚的音频着色用；v1.3.0 起
     *  看声明、不再看连线拓扑；非频段节点恒 false——方法名本义）/ Whether a band pin's
     *  declared payload type is AUDIO (band-pin audio tinting; declared, not
     *  topology-derived, since v1.3.0; always false for non-band nodes — the name's
     *  literal scope). */
    public boolean isBandPinAudio(int nodeId, int pin, boolean output) {
        GraphNode n = nodeMap.get(nodeId);
        if (n == null || !(n.type == NodeType.BUS_IN || n.type == NodeType.BUS_OUT
                || n.type == NodeType.PRIVATE_IN || n.type == NodeType.PRIVATE_OUT)) return false;
        return output ? n.outputType(pin) == PinType.AUDIO : n.inputType(pin) == PinType.AUDIO;
    }

    private static long transferPinKey(int nodeId, boolean output, int pin) {
        return ((long) nodeId << 20) | ((output ? 1L : 0L) << 19) | (pin & 0xFFFFF);
    }

    /** 版本信号（**拓扑半边**）：清拓扑序缓存 + 递增 topoVersion（transferWiredPins 等按它
     *  失效）+ 重建输入占用缓存。图变更信号的完整形态是 {@link #signalGraphChange()}（本半边
     *  + 渲染半边，唯一致效出口）；本口只在「调用方自理渲染半边」的场景单独出现（频段同步
     *  等显式重建编辑态的路径）。裸 rebuildInputCache 会让 topoOrder 持死 id、求值遍跳拍——
     *  收尾纪律一律走 {@code signalGraphChange()}（登记册条目 44）。
     *  Version signal (the <b>topology half</b>): clears the topo-order cache, bumps topoVersion
     *  (the invalidation key for transferWiredPins and friends) and rebuilds the input
     *  occupancy cache. The full graph-change signal is {@link #signalGraphChange()} (this
     *  half plus the render half — the single effective exit); this method appears alone only
     *  where the caller manages the redraw half itself (band-sync paths that rebuild edit
     *  states explicitly). A bare rebuildInputCache leaves the topo order holding dead ids and
     *  the evaluation walk skips beats — tails close through {@code signalGraphChange()}
     *  (registry entry 44). */
    public void invalidateTopo() {
        topoOrder = null;
        topoVersion++;
        rebuildInputCache();
        if (hasParent()) parentGraph.invalidateTopo();
    }

    private List<Integer> computeTopoOrder() {
        if (nodes.isEmpty()) { topoOrder = Collections.emptyList(); return topoOrder; }
        Map<Integer, Integer> inDegree = new HashMap<>();
        Map<Integer, List<Integer>> adj = new HashMap<>();
        for (GraphNode n : nodes) { inDegree.put(n.id, 0); adj.put(n.id, new ArrayList<>()); }
        for (NodeConnection c : connections) {
            adj.get(c.fromId).add(c.toId);
            inDegree.merge(c.toId, 1, Integer::sum);
        }
        Queue<Integer> q = new ArrayDeque<>();
        for (var e : inDegree.entrySet()) if (e.getValue() == 0) q.add(e.getKey());
        List<Integer> sorted = new ArrayList<>(nodes.size());
        while (!q.isEmpty()) {
            int id = q.poll();
            sorted.add(id);
            for (int nb : adj.get(id)) {
                int d = inDegree.merge(nb, -1, Integer::sum);
                if (d == 0) q.add(nb);
            }
        }
        topoOrder = sorted;
        return topoOrder;
    }

    /** 重建输入缓存（包内口）：解析稳定 pinId 到当前索引、剪除解析不到的连线；索引变了
     *  必 bump 代际以强制求值器重编译。图变更宣告走 {@link #signalGraphChange()}（完整）
     *  或 {@link #invalidateTopo()}（拓扑半边）——本口只在同包装载/拷贝落定与测试夹具里
     *  直用，跨包半补编译期封死（治本批拆分项 4 收尾：「只刷一半」无处复活）。
     *  Rebuild the input cache (package-private): resolves stable pinIds to current integer
     *  indices, prunes unresolvable connections, and always bumps the generation when an
     *  index changes so the evaluator recompiles. Graph-change announcements go through
     *  {@link #signalGraphChange()} (full) or {@link #invalidateTopo()} (topology half);
     *  direct use stays inside the package (load/copy settles, test fixtures) —
     *  cross-package half-patching is compile-time dead (split item 4's tail). */
    void rebuildInputCache() {
        rebuildInputCache(false);
    }

    private void rebuildInputCache(boolean loading) {
        // 未知类型码剪线（解析不到即剪的声明侧）：bandTypes 槽位为 null（载入时类型码
        // 解析不到——新版本码/损坏存档）时，该槽位的触点连线剪除——类型合法性优先于
        // 保线。触点判定用**解析后**的引脚索引（pinId 解析环刚把缓存索引刷新过）：
        // 未知码形态的 pinId（如 "quat:kick"）在解析环里本就解析不到、按既有纪律剪除；
        // 恰与降级 FLOAT 形态同名的 pinId（"float:kick"）解析回该槽、由本判定剪除；索引
        // 绑定旧式连线按缓存索引剪除。随后槽位自愈 EMPTY（未连接⟺灰，重存即固化）。
        // Unknown type codes on the declaration side ("unresolvable → prune"): a null
        // bandTypes slot (its code failed to parse at load — a newer version's code or a
        // corrupt save) has its wires cut — type legality wins over keeping wires. Touch is
        // decided on the **resolved** pin indices (the pinId loop above just refreshed them):
        // unknown-code pinIds (like "quat:kick") already fail resolution and die by the
        // existing discipline; pinIds that coincide with the degraded FLOAT shape
        // ("float:kick") resolve back to the slot and die here; legacy index-bound wires die
        // by cached index. The slot then self-heals to EMPTY (the unwired-⟹-grey rule; a
        // resave cements it).
        inputCache.clear();
        var stale = new java.util.ArrayList<NodeConnection>();
        var inner = new ArrayList<NodeConnection>();
        boolean anyIndexChanged = false;
        for (NodeConnection c : stored) {
            // 缺失端只保留稳定身份和绘图用的旧索引，已知端仍须按原规则校验和重排。
            // Keep stable identity and drawing index on the missing end. Resolve the known end as usual.
            GraphNode from = nodeMap.get(c.fromId), to = nodeMap.get(c.toId);
            boolean missingSource = from != null && from.isPlaceholder();
            boolean missingTarget = to != null && to.isPlaceholder();
            boolean inactive = missingSource || missingTarget;
            if (inactive && (from == null || to == null || c.fromId == c.toId
                    || !PinId.isTyped(c.fromPinId) || !PinId.isTyped(c.toPinId))) {
                stale.add(c);
                continue;
            }
            if (to != null && !missingTarget && c.toPinId != null) {
                int resolved = to.inputPinIndex(c.toPinId);
                if (resolved < 0) { stale.add(c); continue; }
                if (c.toPin != resolved) { c.toPin = resolved; anyIndexChanged = true; }
            }
            if (from != null && !missingSource && c.fromPinId != null) {
                int resolved = from.outputPinIndex(c.fromPinId);
                if (resolved < 0) { stale.add(c); continue; }
                if (c.fromPin != resolved) { c.fromPin = resolved; anyIndexChanged = true; }
            }
            if (touchesUnknownBandTypeSlot(c)) { stale.add(c); continue; }
            // 固定引脚不能只靠同名恢复成别的类型。频道声明随线变化，保留其原有参段救援。
            // A static pin returning under the same name with a different domain is incompatible.
            // Channel declarations follow wires, so those pins still allow segment drift.
            if (loading && ((!missingSource && from.type != NodeType.ENCAP_INPUT
                        && !TRANSFER_TYPES.contains(from.type) && c.fromPinId != null
                        && PinId.typeOf(c.fromPinId) != from.outputType(c.fromPin))
                    || (!missingTarget && to.type != NodeType.ENCAP_OUTPUT
                        && !TRANSFER_TYPES.contains(to.type) && c.toPinId != null
                        && PinId.typeOf(c.toPinId) != to.inputType(c.toPin)))) {
                stale.add(c);
                continue;
            }
            if (touchesEncap(from, to)) {
                if (from == null || to == null || from.type == NodeType.ENCAP_OUTPUT || to.type == NodeType.ENCAP_INPUT
                        || (from.type == NodeType.ENCAP_INPUT && c.fromPin != 0)
                        || (to.type == NodeType.ENCAP_OUTPUT && c.toPin != 0)
                        || (from.type == NodeType.ENCAPSULATION && from.outputType(c.fromPin) == PinType.EMPTY)
                        || (to.type == NodeType.ENCAPSULATION && to.inputType(c.toPin) == PinType.EMPTY)) {
                    stale.add(c);
                    continue;
                }
                if (from.type == NodeType.ENCAP_INPUT || to.type == NodeType.ENCAP_OUTPUT)
                    inner.add(c);
            }
        }
        // 必须先剔除失效的固定引脚，再由剩余内线推导；父图不向子图提供类型。
        // Reject invalid fixed pins before inferring from surviving inner wires. Parents never supply types.
        for (GraphNode n : nodes) {
            if (n.type == NodeType.ENCAP_INPUT || n.type == NodeType.ENCAP_OUTPUT)
                n.encapType = PinType.EMPTY;
            if (n.type == NodeType.ENCAPSULATION && n.subGraph != null && n.subGraph != this) {
                n.subGraph.parentGraph = this;
                n.subGraph.parentBox = n;
            }
        }
        if (!inner.isEmpty()) inferEncapPins(inner, stale);
        if (!stale.isEmpty()) {
            pruneStale(stale);
            anyIndexChanged = true;
            // 装载期不发布，loadCurrent 在收尾时自愈未接线的声明。
            // Never publish during load. loadCurrent heals disconnected slots at the end.
            if (!loading) clearEncapSlots(stale);
        }
        for (var wire : connections) inputCache.put(key(wire.toId, wire.toPin), wire);
        // 自愈（F15 同款 NBT 自愈，重存即固化）：null 槽位的声明已不可知，清成 EMPTY——
        // 「未连接 ⟺ 灰」取代旧的 FLOAT 缺省（没有连线就没有声明），后续保存写回 "empty"，
        // 不把无法解析的码带进新档。放在触点判定**之后**——先剪线后自愈，标记一次性。
        // Self-heal (F15's NBT self-heal; a resave cements it): a null slot's declaration is
        // unknowable, so it clears to EMPTY — the unwired-⟹-grey rule supersedes the old
        // FLOAT default (no declaration survives without a wire); a later save writes
        // "empty", never carrying the unparseable code into the new save. Runs **after** the
        // touch checks — prune first, heal second; the marker is one-shot here.
        for (GraphNode n : nodes) {
            if (n.bandTypes == null) continue;
            for (int i = 0; i < n.bandTypes.size(); i++)
                if (n.bandTypes.get(i) == null) n.bandTypes.set(i, PinType.EMPTY);
        }
        if (anyIndexChanged) bumpGeneration();
    }

    /** 第一遍只看具体消费者。第二遍补直通缺省，最后统一更新两端完整身份。
     *  Only concrete consumers constrain input types. Apply direct defaults second and rebind both ends last. */
    private void inferEncapPins(List<NodeConnection> wires, List<NodeConnection> stale) {
        Set<Integer> conflicts = new HashSet<>();
        Set<Integer> driven = new HashSet<>();
        for (var wire : wires) {
            GraphNode from = findNode(wire.fromId), to = findNode(wire.toId);
            if (to.type == NodeType.ENCAP_OUTPUT) {
                if (!driven.add(to.id)) conflicts.add(to.id);
                continue;
            }
            PinType type = to.isPlaceholder() ? PinId.typeOf(wire.toPinId) : to.inputType(wire.toPin);
            if (type == PinType.EMPTY || (from.encapType != PinType.EMPTY && from.encapType != type))
                conflicts.add(from.id);
            from.encapType = type;
        }
        // 损坏档拒绝相互冲突的证据，不按保存顺序任选赢家。
        // Damaged graphs cannot choose a winner by wire order. Reject contradictory evidence.
        if (!conflicts.isEmpty()) {
            for (int id : conflicts) findNode(id).encapType = PinType.EMPTY;
            for (var wire : wires) {
                if (conflicts.contains(wire.toId)
                        || (conflicts.contains(wire.fromId) && findNode(wire.toId).type != NodeType.ENCAP_OUTPUT))
                    stale.add(wire);
            }
            wires.removeAll(stale);
        }
        for (var wire : wires) {
            GraphNode from = findNode(wire.fromId), to = findNode(wire.toId);
            if (from.type == NodeType.ENCAP_INPUT) {
                if (from.encapType == PinType.EMPTY) from.encapType = PinType.FLOAT;
                wire.fromPinId = from.outputPinId(0);
            }
            if (to.type == NodeType.ENCAP_OUTPUT) {
                to.encapType = from.isPlaceholder() ? PinId.typeOf(wire.fromPinId) : from.outputType(wire.fromPin);
                if (to.encapType == PinType.EMPTY) stale.add(wire);
                else wire.toPinId = to.inputPinId(0);
            }
        }
    }

    /** 连线是否触在声明类型码解析不到（bandTypes 槽位 null）的频段/私有引脚上。
     *  触点判定用解析后的引脚索引；槽位数以频段引脚数为界（BUS 逐频段、PRIVATE 单槽）——
     *  bandTypes 多出的条目（损坏档）不对应引脚，绝不能按同号索引误伤参数引脚的连线。
     *  Whether the connection touches a band/private pin whose declared type code failed to
     *  parse (a null bandTypes slot). Touch is decided on the resolved pin index; the slot
     *  count is bounded by the band-pin count (per-band for BUS, single for PRIVATE) — extra
     *  bandTypes entries (corrupt saves) map to no pin and must never hit a param pin's
     *  same-numbered wire. */
    private boolean touchesUnknownBandTypeSlot(NodeConnection c) {
        GraphNode to = nodeMap.get(c.toId);
        if (to != null && (to.type == NodeType.BUS_OUT || to.type == NodeType.PRIVATE_OUT)
                && to.bandTypes != null && c.toPin >= 0 && c.toPin < to.bandTypes.size()
                && c.toPin < (to.type == NodeType.PRIVATE_OUT ? 1
                    : (to.signalBands != null ? to.signalBands.size() : 0))
                && to.bandTypes.get(c.toPin) == null) return true;
        GraphNode from = nodeMap.get(c.fromId);
        return from != null && (from.type == NodeType.BUS_IN || from.type == NodeType.PRIVATE_IN)
            && from.bandTypes != null && c.fromPin >= 0 && c.fromPin < from.bandTypes.size()
            && c.fromPin < (from.type == NodeType.PRIVATE_IN ? 1
                : (from.signalBands != null ? from.signalBands.size() : 0))
            && from.bandTypes.get(c.fromPin) == null;
    }

    /** 频段列表对齐的**唯一规则**（改名不丢线）：新表与旧表**同长度**、且每个变化的槽位都是
     *  「双射换名」（旧名从新表消失、新名未在旧表出现）时，判定为槽位改名——旧名 pinId 上的
     *  连线原地改绑到新名（索引不动），一条线都不剪；本方法同时写回 {@code signalBands} 与
     *  {@code bandsDirty}。其余情况（增删频段、改名与重排混在一次提交的歧义）维持既有语义：
     *  按名字差集剪掉真正消失频段上的连线（BUS_IN 输入侧的索引兜底由调用方负责）。
     *  <p>在名字对齐之上叠加**类型换段重绑**（v1.3.0）：槽位声明类型变化时，连线上旧类型码的
     *  pinId 原地换段改绑；对端声明类型与新类型不匹配的连线剪除——类型合法性优先于保线。</p>
     *  <p>四条对齐路径共用本方法——SET_BANDS op、BusBandUploadPacket、convergeBusInBands、
     *  syncBandsFromServer——改名因此在任一路径、任意图（含跨方块订阅方经收敛传播）都保线。
     *  判定只需新旧两份列表的状态，不需要专门的 rename 事件在包与方块之间搬运——
     *  「自愈式不变量优于一次性事件推送」。</p>
     *  The single band-list alignment rule (renames keep their wires), with v1.3.0
     *  <b>type-segment rebinding</b> layered on top: a slot whose declared type changes
     *  rebinds its connections' pinIds to the new type code in place; connections whose
     *  peer's declared type mismatches are pruned — type legality wins over keeping wires.
     *  @param n 目标节点（BUS_OUT / BUS_IN 等带 signalBands 的节点）
     *            the node whose signalBands list is being aligned
     *  @param newBands 新的逐槽声明类型（null = 类型按槽位继承旧值，新增频段缺省 EMPTY——
     *            未连接⟺灰：无型信息的新槽就是未声明）
     *            per-slot declared types (null = carry over by slot, new bands default
     *            EMPTY — unwired means grey: a new slot without type info is undeclared) */
    public void reconcileBands(GraphNode n, List<String> newBands) {
        reconcileBands(n, newBands, null);
    }

    /** 带声明类型的频段对齐（见 {@link #reconcileBands(GraphNode, List)} 的对齐规则）。
     *  Band alignment with declared types (see {@link #reconcileBands(GraphNode, List)}). */
    public void reconcileBands(GraphNode n, List<String> newBands, List<PinType> newTypes) {
        var want = new java.util.ArrayList<String>(newBands != null ? newBands : java.util.Collections.<String>emptyList());
        var old = n.signalBands != null ? n.signalBands : java.util.Collections.<String>emptyList();
        var oldT = new java.util.ArrayList<PinType>(old.size());
        for (int i = 0; i < old.size(); i++) oldT.add(n.bandType(i));
        var wantT = new java.util.ArrayList<PinType>(want.size());
        for (int i = 0; i < want.size(); i++)
            wantT.add(newTypes != null && i < newTypes.size() && newTypes.get(i) != null
                ? newTypes.get(i) : (i < oldT.size() ? oldT.get(i) : PinType.EMPTY));
        var stale = new java.util.ArrayList<NodeConnection>();
        if (old.size() == want.size()) {
            // 双射换名判定：旧名∉新表 且 新名∉旧表，且同一旧名不得映射到两个新名。
            // Bijective-rename test: old name gone from the new list, new name unseen in the
            // old list, and no old name renamed two different ways.
            var renames = new java.util.LinkedHashMap<String, String>();
            var newSet = new java.util.HashSet<>(want);
            var oldSet = new java.util.HashSet<>(old);
            boolean pureRename = true;
            for (int i = 0; i < old.size() && pureRename; i++) {
                String o = old.get(i), w = want.get(i);
                if (o.equals(w)) continue;
                if (newSet.contains(o) || oldSet.contains(w) || renames.put(o, w) != null) pureRename = false;
            }
            if (pureRename) {
                for (int i = 0; i < old.size(); i++) {
                    String o = old.get(i), w = want.get(i);
                    PinType ot = oldT.get(i), nt = wantT.get(i);
                    if (o.equals(w) && ot == nt) continue;
                    retargetPinId(n, PinId.format(ot, o), PinId.format(nt, w), ot != nt, stale);
                }
                n.signalBands = want;
                n.bandTypes = wantT;
                n.bandsDirty = true;
                pruneStale(stale);
                return;
            }
        }
        // 混合提交：同名改类型仍按名重绑（跨槽位查找旧类型），真正消失的频段按参段剪线。
        // Mixed commit: same-name retypes still rebind (old type found by name), genuinely
        // removed bands prune by param.
        var oldIdx = new java.util.HashMap<String, Integer>();
        for (int i = 0; i < old.size(); i++) oldIdx.putIfAbsent(old.get(i), i);
        for (int i = 0; i < want.size(); i++) {
            Integer oi = oldIdx.get(want.get(i));
            if (oi != null && oldT.get(oi) != wantT.get(i))
                retargetPinId(n, PinId.format(oldT.get(oi), want.get(i)),
                    PinId.format(wantT.get(i), want.get(i)), true, stale);
        }
        // 既有语义：按名字差集剪掉真正被删除频段上的连线。
        // Existing semantics: prune connections on genuinely-removed band names.
        var removed = new java.util.ArrayList<>(old);
        removed.removeAll(want);
        n.signalBands = want;
        n.bandTypes = wantT;
        n.bandsDirty = true;
        for (String removedBand : removed) {
            removeStoredIf(c ->
                (c.fromId == n.id && removedBand.equals(PinId.paramOf(c.fromPinId))) ||
                (c.toId == n.id && removedBand.equals(PinId.paramOf(c.toPinId))));
        }
        pruneStale(stale);
    }

    /** PRIVATE_* 频道声明类型变更（单引脚的类型换段重绑：对端声明类型不匹配的连线剪除）。
     *  Private-channel declared-type change (type-segment rebind of the single pin;
     *  connections whose peer's declared type mismatches are pruned). */
    public void setPrivatePinType(GraphNode n, PinType newType) {
        if (n.type != NodeType.PRIVATE_IN && n.type != NodeType.PRIVATE_OUT) return;
        PinType oldT = n.bandType(0);
        if (oldT == newType) return;
        var stale = new java.util.ArrayList<NodeConnection>();
        String oldPid = PinId.format(oldT, "0");
        String newPid = PinId.format(newType, "0");
        retargetPinId(n, oldPid, newPid, true, stale);
        n.bandTypes = new java.util.ArrayList<>(java.util.List.of(newType));
        n.bandsDirty = true;
        pruneStale(stale);
        publishChannelDefinition(n);
    }

    /** 把挂在 {@code oldPid} 上的连线改绑到 {@code newPid}；{@code peerCheck} 时对端声明类型
     *  须等于新类型，不匹配的列入 {@code stale} 待剪。null pinId 的遗留连线不参与（旧语义）。
     *  Rebind connections bound to {@code oldPid} onto {@code newPid}; with
     *  {@code peerCheck} the peer's declared type must equal the new type, else the
     *  connection goes into {@code stale} for pruning. Legacy null-pinId wires never
     *  participate (existing semantics). */
    private void retargetPinId(GraphNode n, String oldPid, String newPid, boolean peerCheck, List<NodeConnection> stale) {
        for (NodeConnection c : stored) {
            if (c.fromId == n.id && oldPid.equals(c.fromPinId)) {
                if (peerCheck && !peerAccepts(c, true, PinId.typeOf(newPid))) stale.add(c);
                else c.fromPinId = newPid;
            }
            if (c.toId == n.id && oldPid.equals(c.toPinId)) {
                if (peerCheck && !peerAccepts(c, false, PinId.typeOf(newPid))) stale.add(c);
                else c.toPinId = newPid;
            }
        }
    }

    /** 连线对端的声明类型是否为 {@code t}（outputSide=true 查 toNode 的输入脚，否则查
     *  fromNode 的输出脚）；对端节点缺席视为不匹配。 / Whether the connection's peer pin
     *  declares type {@code t} (outputSide=true checks toNode's input pin, else fromNode's
     *  output pin); a missing peer node counts as mismatch. */
    private boolean peerAccepts(NodeConnection c, boolean outputSide, PinType t) {
        if (t == null) return false;
        if (outputSide) {
            GraphNode to = nodeMap.get(c.toId);
            return to != null && (to.isPlaceholder() ? PinId.typeOf(c.toPinId) : to.inputType(c.toPin)) == t;
        }
        GraphNode from = nodeMap.get(c.fromId);
        return from != null && (from.isPlaceholder() ? PinId.typeOf(c.fromPinId) : from.outputType(c.fromPin)) == t;
    }

    private static long key(int nodeId, int pinIdx) {
        return ((long) nodeId << 16) | (pinIdx & 0xFFFF);
    }

    /** O(1) 查找输入连接 / O(1) lookup input connection */
    public float getInputValue(int nodeId, int pinIdx, Map<Integer, float[]> outputs) {
        NodeConnection c = inputCache.get(key(nodeId, pinIdx));
        if (c != null) {
            float[] out = outputs.get(c.fromId);
            if (out != null && c.fromPin < out.length) return out[c.fromPin];
        }
        return 0;
    }

    /** O(1) 查找输入值，无连线时返回默认值（一次查找，避免 hasInputConnection + getInputValue 两次查找）。
     *  O(1) lookup input value; returns default when unconnected (single lookup avoids
     *  the double lookup of hasInputConnection + getInputValue). */
    public float getInputValueOrDefault(int nodeId, int pinIdx, Map<Integer, float[]> outputs, float defaultVal) {
        NodeConnection c = inputCache.get(key(nodeId, pinIdx));
        if (c != null) {
            float[] out = outputs.get(c.fromId);
            if (out != null && c.fromPin < out.length) return out[c.fromPin];
        }
        return defaultVal;
    }

    /** O(1) 检查指定输入引脚是否有连线 / O(1) check whether the specified input pin has a connection */
    public boolean hasInputConnection(int nodeId, int pinIdx) {
        return inputCache.containsKey(key(nodeId, pinIdx));
    }

    /** O(1) 取音频输入引脚的上游音源引用（{@link AudioRef}）；无连线/非音频载荷返回 null。
     *  Audio pins carry a typed {@link AudioRef} payload — resolved via the connection to
     *  the upstream node's payload entry. */
    public AudioRef getInputAudio(int nodeId, int pinIdx, Map<Long, PinPayload> payloadRefs) {
        NodeConnection c = inputCache.get(key(nodeId, pinIdx));
        PinPayload p = c != null ? payloadRefs.get(key(c.fromId, c.fromPin)) : null;
        return p instanceof AudioRef a ? a : null;
    }

    /** O(1) 取向量输入引脚的上游向量载荷（{@link Vec3f}）；无连线/非向量载荷返回 null。
     *  Vector pins carry a typed {@link Vec3f} payload — resolved via the connection to
     *  the upstream node's payload entry. */
    public Vec3f getInputVec3(int nodeId, int pinIdx, Map<Long, PinPayload> payloadRefs) {
        NodeConnection c = inputCache.get(key(nodeId, pinIdx));
        PinPayload p = c != null ? payloadRefs.get(key(c.fromId, c.fromPin)) : null;
        return p instanceof Vec3f v ? v : null;
    }

    public boolean hasCycles() {
        return getTopoOrder().size() < nodes.size();
    }

    /** 检查新增 from→to 连接是否会构成环（只读，不修改图）。
     *  从 toId 沿现有连接方向 BFS，若能到达 fromId，则 from→to 会闭环。
     *  Check whether adding a from→to connection would form a cycle (read-only, does not
     *  modify the graph). BFS from toId along existing connections; if fromId is reachable,
     *  then from→to would close a cycle. */
    public boolean wouldCreateCycle(int fromId, int toId) {
        if (fromId == toId) return true;
        Map<Integer, List<Integer>> adj = new HashMap<>();
        // 重装后旧线会恢复，编辑期间也不能借失效路径闭环。
        // An edit must not close a cycle through a path that will return on reinstall.
        for (NodeConnection c : stored)
            adj.computeIfAbsent(c.fromId, k -> new ArrayList<>()).add(c.toId);
        Queue<Integer> q = new ArrayDeque<>();
        java.util.Set<Integer> visited = new java.util.HashSet<>();
        q.add(toId);
        visited.add(toId);
        while (!q.isEmpty()) {
            int cur = q.poll();
            if (cur == fromId) return true;
            for (int nb : adj.getOrDefault(cur, Collections.emptyList()))
                if (visited.add(nb)) q.add(nb);
        }
        return false;
    }

    /** 父图引脚以子节点 id 命名，递归复制时不能重新编号。
     *  Parent pins are named after child ids. Never renumber them during recursive copies. */
    NodeGraph copyPreservingIds() {
        NodeGraph g = new NodeGraph(isolatedPreview);
        g.nextNodeId = nextNodeId;
        g.nextLayerIndex = nextLayerIndex;
        g.nextSortB = nextSortB;
        g.customName = customName;
        g.bookmarks.addAll(bookmarks);
        for (GraphNode n : nodes) {
            GraphNode copy = n.copyForGraph();
            g.nextNodeId = Math.max(g.nextNodeId, copy.id + 1);
            g.nodes.add(copy);
            g.nodeMap.put(copy.id, copy);
        }
        for (NodeConnection c : stored)
            g.storeConnection(c.withEndpointIds(c.fromId, c.toId));
        g.rebuildInputCache();
        return g;
    }

    /** 深拷贝整个图，分配新 ID。递归复制封装节点内的子图。
     *  Deep-copy this entire graph with new IDs. Recursively copies sub-graphs inside encapsulation nodes. */
    public NodeGraph copy() {
        NodeGraph g = new NodeGraph(isolatedPreview);
        java.util.Map<Integer, Integer> idMap = new java.util.HashMap<>();
        for (GraphNode n : nodes) {
            GraphNode dup = n.shallowCopyWithNewId(g.nextNodeId++);
            idMap.put(n.id, dup.id);
            g.nodes.add(dup);
            g.nodeMap.put(dup.id, dup);
        }
        for (NodeConnection c : stored) {
            if (idMap.containsKey(c.fromId) && idMap.containsKey(c.toId))
                g.storeConnection(c.withEndpointIds(idMap.get(c.fromId), idMap.get(c.toId)));
        }
        g.rebuildInputCache();
        return g;
    }

    public CompoundTag save(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putInt(NbtVersions.VERSION_KEY, NbtVersions.DATA_VERSION);
        tag.putInt("nextId", nextNodeId);
        tag.putInt("nextSortB", nextSortB);
        // 可选键：旧档缺省 → 空名（回退到方块类型名），新档多一个键旧代码也直接忽略
        // —— 双向兼容，无需 DATA_VERSION 迁移（同 MonitorBlockEntity.saveSettings 的先例）。
        // Optional key: absent on legacy saves → empty name (falls back to the block
        // type name); older code loading a newer save ignores it — compatible in both
        // directions, no DATA_VERSION migration (same precedent as
        // MonitorBlockEntity.saveSettings).
        if (!customName.isEmpty()) tag.putString("customName", customName);
        ListTag nl = new ListTag();
        for (GraphNode n : nodes) nl.add(n.save(registries));
        tag.put("nodes", nl);
        ListTag cl = new ListTag();
        for (NodeConnection c : stored) cl.add(c.save());
        tag.put("conns", cl);
        // 序列化共享视角书签 / serialise shared view bookmarks
        if (!bookmarks.isEmpty()) {
            ListTag bl = new ListTag();
            for (Bookmark b : bookmarks) {
                CompoundTag bt = new CompoundTag();
                bt.putString("name", b.name());
                bt.putFloat("camX", b.camX());
                bt.putFloat("camY", b.camY());
                bt.putFloat("zoom", b.zoom());
                bl.add(bt);
            }
            tag.put("bookmarks", bl);
        }
        return tag;
    }

    /** 从 NBT 加载图，透明地迁移旧格式。
     *  Load graph from NBT, transparently migrating old formats. */
    public static NodeGraph load(CompoundTag rawTag, HolderLookup.Provider registries) {
        CompoundTag tag = GraphMigration.migrate(rawTag, registries);
        return loadCurrent(tag, registries);
    }

    /** 加载已经是当前 DATA_VERSION 的 NBT 标签。
     *  Load a tag that is already at the current DATA_VERSION. */
    private static NodeGraph loadCurrent(CompoundTag tag, HolderLookup.Provider registries) {
        NodeGraph g = new NodeGraph();
        g.nextNodeId = tag.getInt("nextId");
        g.nextSortB = tag.contains("nextSortB") ? tag.getInt("nextSortB") : 1;
        g.customName = tag.contains("customName") ? tag.getString("customName") : "";
        ListTag nl = tag.getList("nodes", Tag.TAG_COMPOUND);
        for (int i = 0; i < nl.size(); i++) {
            GraphNode node = GraphNode.load(nl.getCompound(i), registries);
            g.nodes.add(node);
            g.nodeMap.put(node.id, node);
        }
        ListTag cl = tag.getList("conns", Tag.TAG_COMPOUND);
        for (int i = 0; i < cl.size(); i++) {
            NodeConnection c = NodeConnection.load(cl.getCompound(i));
            // 忽略引用不存在的节点的连接  /  Skip connections referencing nonexistent nodes
            if (g.nodeMap.containsKey(c.fromId) && g.nodeMap.containsKey(c.toId))
                g.storeConnection(c);
        }
        g.rebuildInputCache(true);
        // 存档自愈（未连接 ⟺ 灰）：BUS_OUT 频段脚没有入线的槽位，声明一律清回 EMPTY——
        // 旧档存量声明（FLOAT 缺省时代 / 断线粘性时代残留）不再带进新会话。「声明」
        // 激活器仍在会话内有效（芯片先行声明可放行下游连接），但不再跨存档存活。
        // 排在 rebuildInputCache 之后：未知码空标的剪线/自愈先行，本收敛殿后兜底。
        // Save self-heal (unwired ⟺ grey): a BUS_OUT band slot with no incoming wire clears
        // its declaration to EMPTY — legacy declarations (the FLOAT-default / sticky-era
        // leftovers) no longer carry into new sessions. The "declaration" activator still
        // works within a session (a chip declaration opens downstream connects) but does
        // not survive a save round-trip. Runs after rebuildInputCache so the unknown-code
        // marker's prune/heal goes first and this convergence backstops the rest.
        for (GraphNode n : g.nodes) {
            if ((n.type != NodeType.BUS_OUT && n.type != NodeType.PRIVATE_OUT) || n.bandTypes == null) continue;
            int slots = n.type == NodeType.PRIVATE_OUT ? 1
                : (n.signalBands != null ? n.signalBands.size() : 0);
            for (int i = 0; i < n.bandTypes.size() && i < slots; i++) {
                if (n.bandTypes.get(i) == PinType.EMPTY) continue;
                boolean wired = false;
                for (NodeConnection c : g.stored) {
                    if (c.toId == n.id && c.toPin == i) { wired = true; break; }
                }
                if (!wired) n.bandTypes.set(i, PinType.EMPTY);
            }
        }
        // 反序列化共享视角书签 / deserialise shared view bookmarks
        if (tag.contains("bookmarks")) {
            ListTag bl = tag.getList("bookmarks", Tag.TAG_COMPOUND);
            for (int i = 0; i < bl.size(); i++) {
                CompoundTag bt = bl.getCompound(i);
                g.bookmarks.add(new Bookmark(
                    bt.getString("name"),
                    bt.getFloat("camX"),
                    bt.getFloat("camY"),
                    bt.getFloat("zoom")));
            }
        }
        return g;
    }
}
