package io.github.y15173334444.create_schematic_compute.graph;

import java.util.EnumSet;
import java.util.Set;

/**
 * 服务端 op 链的节点准入门（P2-7 准入服务端化 + K10 数量上限服务端化，2026-10-31 拍板）。
 * {@code BlockNodeAllowances} 的名单纪律此前只有客户端 Screen 引用（菜单过滤），改包客户端
 * 可经 ADD_NODE op 把任意类型塞进任意宿主；本门在服务端创建节点前做同一判定。
 * The server-side node admission gate (P2-7 admission server-side + K10 node-count cap
 * server-side, 2026-10-31 ruling). The {@code BlockNodeAllowances} discipline used to be
 * referenced only by the client Screens (menu filtering) — a modified client could push any
 * type into any host via an ADD_NODE op; this gate applies the same judgement on the server
 * before a node is created.
 *
 * <p><b>旧档兼容口径（拍板约束：装载时遗留集）</b>：各版本整理的各宿主节点筛选有差异，直接
 * 静态校验会让旧版本的图坏掉。封装接口只按所属图判定，其他类型按<b>现行名单 ∪ 装载普查</b>放行。宿主图装载（NBT 加载 /
 * /data merge / Sable 复制，全部经 {@code GraphHost.loadHostNBT} 的图替换点）时对图树做一次
 * 类型普查。已知类型可在会话内撤销恢复。缺失类型的原始数据只信任宿主存档，客户端操作
 * 不能用普查身份上传无法校验的占位快照。普查由引擎（{@code GraphHost}）在装载时记录，
 * 本门按类型与自定义节点 id 决定准入。
 * <b>Legacy-save tolerance (ruled: load-time census)</b>: per-host node selections differ
 * across versions, and strictly checking against the current table would brick older saves.
 * Encapsulation ports depend on graph scope. Other types follow the
 * <b>current allowlist ∪ load-time census</b>. When the host graph loads
 * (NBT load / /data merge / Sable copies, all through the graph-replacement site in
 * {@code GraphHost.loadHostNBT}) the graph tree is censused once, and types present at load
 * remain eligible for undo while their definitions are available. Only the host save can
 * supply opaque placeholder data. The census recorded by {@code GraphHost} admits types
 * and custom IDs without authenticating client-provided snapshots.</p>
 */
public final class NodeAdmission {

    private NodeAdmission() {}

    /** 每图节点数上限（主图与每个封装子图各自计数，K10 上限的权威值）。
     *  <p>Node cap per graph (the main graph and each encapsulated sub-graph count
     *  separately) — the authoritative K10 value; the client editor's MAX_NODES delegates
     *  here so both sides can never drift.</p> */
    public static final int MAX_NODES = 1024;

    /** 封装的接口节点仅存在于子图。/ Encapsulation ports belong only inside a subgraph. */
    public static boolean isEncapsulationPort(NodeType type) {
        return type == NodeType.ENCAP_INPUT || type == NodeType.ENCAP_OUTPUT;
    }

    /** 子图只经封装 I/O 通信，禁止嵌套和绕行主图频道。
     *  Child graphs communicate through ports only, without nesting or channel shortcuts. */
    public static boolean allowedInSubGraph(NodeType t) {
        return switch (t) {
            case ENCAPSULATION, REDSTONE_IN, REDSTONE_OUT, BUS_IN, BUS_OUT,
                 PRIVATE_IN, PRIVATE_OUT, AUDIO_OUT -> false;
            default -> true;
        };
    }

    /** 旧图普查不能越过封装的显式排除或空名单。
     *  The legacy census cannot bypass an encapsulation opt-out or an empty roster. */
    public static boolean admits(NodeType type, NodeAllowance allowance, Set<NodeType> census) {
        return (allowance != null && allowance.allows(type))
            || (type != NodeType.ENCAPSULATION && census != null && census.contains(type));
    }

    /** 建点和导入共用。服务端先验证封装父节点。递归普查不能把子图接口放行到主图。
     *  Shared by adds and imports after server-side owner validation. A recursive census
     *  must never admit a subgraph port into the main graph. */
    static String typeViolation(NodeType type, boolean inSubGraph, boolean admittedByHost) {
        if (inSubGraph && !allowedInSubGraph(type)) return "nodeType=" + type.id + " outside root scope";
        if (isEncapsulationPort(type))
            return inSubGraph ? null : "nodeType=" + type.id + " outside sub-graph scope";
        return admittedByHost ? null : "nodeType=" + type.id + " not admitted";
    }

    /**
     * 装载时类型普查：主图与全部封装子图（递归）中实际出现的节点类型集合。
     * 在图替换点（{@code GraphHost.loadHostNBT}）调用一次并随引擎保存。
     * Load-time type census: the node types actually present across the main graph and
     * every encapsulated sub-graph (recursive). Called once at the graph-replacement site
     * ({@code GraphHost.loadHostNBT}) and kept by the engine.
     */
    public static EnumSet<NodeType> census(NodeGraph graph) {
        EnumSet<NodeType> out = EnumSet.noneOf(NodeType.class);
        collect(graph, out);
        return out;
    }

    /**
     * 装载时自定义节点 id 普查（批 D，撤销面字符串化）：树中 CUSTOM 节点携带的全部
     * {@code cid} 串。与类型普查同点记录、同寿命。提供方离线时只允许恢复已在普查里的空壳。
     * Load-time custom-id census (batch D, undo-face string-isation): every {@code cid}
     * carried by CUSTOM nodes across the tree. Recorded at the same site with the same
     * lifetime as the type census. When the provider is unavailable, a client may only
     * restore an empty shell for an ID present at load.
     */
    public static java.util.Set<String> censusCustomIds(NodeGraph graph) {
        java.util.Set<String> out = java.util.HashSet.newHashSet(4);
        collectCustomIds(graph, out);
        return java.util.Set.copyOf(out);
    }

    private static void collect(NodeGraph g, EnumSet<NodeType> out) {
        if (g == null) return;
        for (GraphNode n : g.nodes) {
            // 未知内建类型的运行时哨兵不应扩大宿主的类型准入。
            // A fallback for an unknown built-in must not grant admission to its runtime type.
            if (n.type != null && !n.unknownTypeFallback) out.add(n.type);
            collect(n.subGraph, out);
        }
    }

    private static void collectCustomIds(NodeGraph g, java.util.Set<String> out) {
        if (g == null) return;
        for (GraphNode n : g.nodes) {
            if (n.type == NodeType.CUSTOM && n.customId != null && !n.customId.isEmpty())
                out.add(n.customId);
            collectCustomIds(n.subGraph, out);
        }
    }

    /**
     * 准入违规描述（可读日志用），合法返回 null。仅审会创建节点的 ADD_NODE / ADD_NODE_REQUEST
     * （落类型的 op 就这两个）；其余 op 一律放行（null）。
     * <p>Admission violation description (for readable logs), null when legal. Only the
     * node-creating ADD_NODE / ADD_NODE_REQUEST are examined (the only type-landing ops);
     * everything else passes (null).</p>
     *
     * <p>三条判定，按序：</p>
     * <ol>
     *   <li><b>类型可解码</b>：线上 NodeType 按字符串 id 编码，未知 id 解码为 null——
     *       带着不可解码类型请求建点即拒（P2-9 未知 op 序号的同族口径）。</li>
     *   <li><b>类型获准入</b>：封装输入和输出仅允许在封装子图中创建。其他类型由现行名单或装载普查放行。
     *       名单缺席（{@code allowance == null}）按拒绝处理（fail-closed）——普查在场仍放行。</li>
     *   <li><b>容量</b>：目标图（主图或 ownerNodeId 定位的封装子图）节点数已达
     *       {@link #MAX_NODES} 即拒（K10 服务端化；客户端编辑器同值同口径）。</li>
     * </ol>
     * <p>Three checks, in order: (1) the type must decode (wire NodeTypes are string ids;
     * an unknown id decodes to null — refusing an undecodable add request is the same
     * family as P2-9's unknown op ordinals); (2) encapsulation ports require a verified subgraph.
     * Other types must be admitted by the current
     * allowlist or be present in the load census (legacy tolerance, see class doc) — a
     * missing allowlist ({@code allowance == null}) fails closed, the census still admits;
     * CUSTOM adds additionally pass the id-level D5 roster (roster ∪ census cids, see the
     * CUSTOM branch); (3) capacity — the target graph (main or the encapsulation sub-graph
     * located by ownerNodeId) at {@link #MAX_NODES} refuses further adds (K10 server-side;
     * the client editor enforces the same value).</p>
     */
    public static String violation(GraphOp op, NodeAllowance allowance,
                                   Set<NodeType> loadTimeTypes, NodeGraph targetGraph) {
        return violation(op, allowance, loadTimeTypes, java.util.Set.of(), targetGraph);
    }

    public static String violation(GraphOp op, NodeAllowance allowance,
                                   Set<NodeType> loadTimeTypes, java.util.Set<String> loadTimeCustomIds,
                                   NodeGraph targetGraph) {
        // customNodeId 协议卫生（公开 API 波 1 批 B 审查 (b)2）：该字段只允许与
        // CUSTOM 哨兵同现 —— 其余 op 携带即拒（合法客户端从不发出）。先于「仅审建点」
        // 闸门：字段走私不限于建点 op。
        // customNodeId wire hygiene (public-API wave 1 batch B review (b)2): the field may
        // only ride the CUSTOM sentinel — its presence on any other op is refused (legit
        // clients never send it). Ahead of the add-only gate: field smuggling is not
        // limited to node-creating ops.
        boolean hasCustomId = op.customNodeId() != null && !op.customNodeId().isEmpty();
        if (hasCustomId && op.type() != OpType.ADD_NODE && op.type() != OpType.ADD_NODE_REQUEST)
            return "customNodeId on op " + op.type();
        if (op.type() != OpType.ADD_NODE && op.type() != OpType.ADD_NODE_REQUEST) return null;
        NodeType t = op.nodeType();
        if (t == null) return "nodeType=unknown";
        if (op.type() == OpType.ADD_NODE && targetGraph != null) {
            var existing = targetGraph.findNode(op.targetNodeId());
            // 直接恢复不得覆盖仍在图中的占位节点，避免失效线被另一个同号节点接管。
            // A direct restore must not shadow a live placeholder and take over its wires.
            if (existing != null && existing.isPlaceholder()) return "placeholder id already occupied";
        }
        // CUSTOM 哨兵必须携带 id（fail-closed）：id 级裁定（名单制 ∪ 普查）见分支内注。
        // The CUSTOM sentinel must carry an id (fail-closed); the id-level ruling
        // (roster ∪ census) is documented in the branch.
        if (t == NodeType.CUSTOM) {
            if (!hasCustomId) return "customNodeId absent on CUSTOM";
            String cid = op.customNodeId();
            // D5 名单制：已注册 id 还须在本宿主名单或装载普查中。缺少宿主名单时按空集处理。
            // Registered IDs must appear on the host roster or in the census. A missing roster is empty.
            boolean inCensus = loadTimeCustomIds != null && loadTimeCustomIds.contains(cid);
            if (!CustomNodeRegistry.isRegistered(cid)) {
                if (!inCensus) return "customNodeId=" + cid + " not registered";
                // 普查只证明节点身份。没有定义时，客户端不能注入无法校验的快照内容。
                // The census vouches for identity only. Reject unverifiable client snapshots.
                if (op.type() == OpType.ADD_NODE && op.stringValue() != null && !op.stringValue().isEmpty())
                    return "snapshot for unregistered customNodeId=" + cid;
            } else {
                boolean inRoster = CustomNodeRoster.forHost(allowance != null ? allowance.hostKey() : null).contains(cid);
                if (!inRoster && !inCensus) return "customNodeId=" + cid + " not admitted for host";
            }
        } else if (hasCustomId) {
            // 建点 op 上非 CUSTOM 类型携带 customNodeId 同样拒（id 只属于哨兵）。
            // A customNodeId on a non-CUSTOM node-creating op is refused too (the id
            // belongs to the sentinel alone).
            return "customNodeId on non-CUSTOM nodeType " + t.id;
        }
        boolean admitted = admits(t, allowance, loadTimeTypes);
        String violation = typeViolation(t, op.ownerNodeId() >= 0, admitted);
        if (violation != null) return violation;
        if (targetGraph != null && targetGraph.nodes.size() >= MAX_NODES)
            return "nodeCount=" + targetGraph.nodes.size() + " at cap " + MAX_NODES;
        if (t == NodeType.ENCAPSULATION && op.type() == OpType.ADD_NODE
                && !OpExecutor.snapshotTypesAvailable(op.stringValue(),
                    child -> admits(child, allowance, loadTimeTypes),
                    cid -> (allowance != null && CustomNodeRoster.forHost(allowance.hostKey()).contains(cid))
                        || (loadTimeCustomIds != null && loadTimeCustomIds.contains(cid))))
            return "unavailable type in encapsulation snapshot";
        return null;
    }
}
