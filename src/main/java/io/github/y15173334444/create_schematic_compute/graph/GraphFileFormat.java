package io.github.y15173334444.create_schematic_compute.graph;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;
import java.util.Set;
import net.minecraft.core.HolderLookup;

/**
 * 图文件格式（侧栏「文件」面板，plan：docs/sidebar-file-system-plan.md）——新格式
 * {@code <方块类型>+<数据>.nbt} 与旧版封装导出件（已发布 1.2.x，单 GraphNode NBT）的
 * 解析 / 片段构建 / 片段落图纯函数面。UI 与文件 IO 住在 client/editor（GraphFileActions），
 * 本类不依赖客户端类，可无头测试。
 *
 * <p><b>新格式</b>（未发版形态，不写兼容）：压缩 NBT 根标签 =
 * {@code FormatVersion}(int) + {@code SourceBlockType}(string，宿主方块短 id，导入验证依据)
 * + {@code Graph}(CompoundTag，{@link NodeGraph#save} 产物——与存盘同一条 round-trip 面，
 * {@link GraphMigration} 迁移自动生效）。
 * <p><b>旧版兼容</b>（已发布形态，导入保留）：根标签无包装键 → 视作单个 {@link GraphNode}
 * 的 NBT（旧封装导出），归一化为「单节点片段」走同一条导入管线；无来源类型戳 →
 * 不参与严格同型验证（节点级准入仍由白名单把门）。裸 {@code nodes} 键的整图标签
 * （手工文件）也按片段收编。
 *
 * <p><b>片段保真契约</b>：{@link #buildFragment} 采用 {@code adoptNode} 收编**原节点对象**
 * （{@code shallowCopyWithNewId} 会把 sortB+1 带到最前，破坏导出保真）——片段是只读快照，
 * 构建后立即序列化，不落回当前图。{@link #insertFragment} 侧的片段来自文件解析
 * （自有对象），就地换 id / 挪位安全。
 *
 * <p>The graph file format for the sidebar "Files" panel — parsing of the new
 * {@code <blocktype>+<data>.nbt} wrapper and of legacy encapsulation exports (released
 * 1.2.x, a single GraphNode NBT), fragment building and fragment insertion as pure
 * functions. UI and file IO live in client/editor (GraphFileActions); this class has no
 * client dependencies and is headless-testable.
 *
 * <p><b>New format</b> (unreleased shape, no compat): compressed NBT root = FormatVersion
 * + SourceBlockType + Graph (a {@link NodeGraph#save} product — the same round-trip
 * surface as world saves, so {@link GraphMigration} applies automatically).
 * <p><b>Legacy compat</b> (released shape, import kept): a root without the wrapper keys
 * is a single {@link GraphNode} NBT (old encapsulation export), normalized into a
 * one-node fragment on the same import pipeline; no source-type stamp, so the strict
 * same-type check does not apply (per-node admission still gates on the allowlist).
 */
public final class GraphFileFormat {

    private GraphFileFormat() {}

    /** 文件格式版本（独立于 {@code NbtVersions.DATA_VERSION}——后者管 Graph 载荷内部）。 */
    /** File format version (independent of {@code NbtVersions.DATA_VERSION}, which governs
     *  the Graph payload's internals). */
    public static final int FORMAT_VERSION = 1;

    static final String KEY_FORMAT_VERSION = "FormatVersion";
    static final String KEY_SOURCE_TYPE = "SourceBlockType";
    static final String KEY_GRAPH = "Graph";
    static final String FILE_SUFFIX = ".nbt";

    /** D5 名单键（{@code csc:blueprint}）→ 文件名短方块类型（{@code blueprint}）。单源派生。
     *  D5 roster key ({@code csc:blueprint}) → the filename short block type
     *  ({@code blueprint}). Single-source derivation. */
    public static String shortBlockType(String hostKey) {
        return hostKey != null && hostKey.startsWith("csc:") ? hostKey.substring(4) : hostKey;
    }

    /** 同上，自名单对象取键。/ Same, keyed from the allowance object. */
    public static String shortBlockType(NodeAllowance allowance) {
        return shortBlockType(allowance.hostKey());
    }

    // ── 文件名解析 / filename parsing ──

    /** 文件名切分结果：{@code <方块类型>+<数据>}（已去 .nbt 后缀）。
     *  A filename split: {@code <blocktype>+<data>} (.nbt suffix stripped). */
    public record FileNameSplit(String blockType, String dataName) {}

    /**
     * 解析文件名为 {@code <短方块类型>+<数据>}。左侧 ∈ 已知宿主短 id 集合才算新格式文件；
     * 未知类型 / 无 {@code +} → null（调用方按旧版兼容件处理）。数据段允许含 {@code +}
     * （只在第一个 {@code +} 切分）。
     * <p>Parses a filename as {@code <short block type>+<data>}. Only a left side inside
     * the known short-type set counts as a new-format file; unknown type / no {@code +}
     * → null (caller treats it as a legacy file). The data part may contain {@code +}
     * (split at the first one only).
     */
    public static FileNameSplit splitFileName(String fileName, Set<String> knownShortTypes) {
        if (fileName == null) return null;
        String n = fileName;
        String lower = n.toLowerCase(Locale.ROOT);
        if (lower.endsWith(FILE_SUFFIX)) n = n.substring(0, n.length() - FILE_SUFFIX.length());
        int plus = n.indexOf('+');
        if (plus <= 0 || plus == n.length() - 1) return null;
        String type = n.substring(0, plus);
        if (!knownShortTypes.contains(type)) return null;
        return new FileNameSplit(type, n.substring(plus + 1));
    }

    // ── 包装 / 写读 ── wrapper / write & parse ──

    /** 打包文件根标签（Graph 载荷 + 来源类型戳）。
     *  Wraps the file root tag (Graph payload + source-type stamp). */
    public static CompoundTag wrapFile(CompoundTag graphTag, String sourceShortType) {
        CompoundTag root = new CompoundTag();
        root.putInt(KEY_FORMAT_VERSION, FORMAT_VERSION);
        root.putString(KEY_SOURCE_TYPE, sourceShortType);
        root.put(KEY_GRAPH, graphTag);
        return root;
    }

    /** 解析产物：片段图 + 来源短类型（兼容件为空串）+ 是否旧版兼容件。
     *  Parse product: the fragment graph + source short type ("" for legacy) + legacy flag. */
    public record ParsedFile(NodeGraph fragment, String sourceShortType, boolean legacy) {}

    /**
     * 解析文件根标签 → 片段图。新格式取 {@code Graph} 载荷；裸 {@code nodes} 整图标签
     * 直接当片段；否则按旧版单节点封装导出件归一化。结构损坏（谁都不是）抛
     * {@link IllegalArgumentException}，由调用方转成用户反馈。
     * <p>Parses a file root tag into a fragment graph. New format reads the {@code Graph}
     * payload; a bare {@code nodes} whole-graph tag is taken as the fragment directly;
     * otherwise the root is normalized as a legacy single-node encapsulation export.
     * Structurally broken input (none of the above) throws
     * {@link IllegalArgumentException} for the caller to surface.
     */
    public static ParsedFile parseFile(CompoundTag root, HolderLookup.Provider registries) {
        if (root.contains(KEY_FORMAT_VERSION, Tag.TAG_INT) && root.contains(KEY_GRAPH, Tag.TAG_COMPOUND)) {
            return new ParsedFile(NodeGraph.load(root.getCompound(KEY_GRAPH), registries),
                root.getString(KEY_SOURCE_TYPE), false);
        }
        if (root.contains("nodes", Tag.TAG_LIST)) {
            // 裸整图标签（无包装戳）：按片段收编，无类型戳。
            // A bare whole-graph tag (no wrapper stamp): taken as a fragment, no stamp.
            return new ParsedFile(NodeGraph.load(root, registries), "", false);
        }
        // 旧版封装导出件：单 GraphNode NBT → 单节点片段。
        // Legacy encapsulation export: a single GraphNode NBT → a one-node fragment.
        GraphNode node = GraphNode.load(root, registries);
        NodeGraph frag = new NodeGraph();
        frag.adoptNode(node);
        frag.nextNodeId = node.id + 1;
        return new ParsedFile(frag, "", true);
    }

    // ── 片段构建（导出侧）/ fragment building (export side) ──

    /**
     * 从源图按节点集构建导出片段：调试节点剔除（沿旧封装导出口径），两端都在集内的连线
     * 带稳定 pinId 复制（无 pinId 的旧线按索引）。节点对象原样收编（只读快照契约，见类注）。
     * <p>Builds an export fragment from the source graph by node id set: debug nodes
     * excluded (the legacy encapsulation-export discipline), connections with both
     * endpoints inside the set copied with stable pinIds (legacy index-only wires by
     * index). Node objects are adopted as-is (read-only snapshot contract, see class doc).
     */
    public static NodeGraph buildFragment(NodeGraph source, Set<Integer> nodeIds) {
        NodeGraph frag = new NodeGraph();
        for (GraphNode n : source.nodes) {
            if (!nodeIds.contains(n.id) || n.type.isDebug()) continue;
            frag.adoptNode(n);
            frag.nextNodeId = Math.max(frag.nextNodeId, n.id + 1);
        }
        for (NodeConnection c : source.storedConnections()) {
            if (!nodeIds.contains(c.fromId) || !nodeIds.contains(c.toId)) continue;
            if (frag.findNode(c.fromId) == null || frag.findNode(c.toId) == null) continue; // 调试节点剪除后的悬空线 / dangling after debug pruning
            // 失效线保留两端原始身份。导出的副本独立于当前图，不能用缓存索引重接。
            // Copy inactive wires with the saved identities intact, independent of the live graph.
            if (source.isInactiveConnection(c)) {
                frag.adoptConnection(c.withEndpointIds(c.fromId, c.toId));
                continue;
            }
            boolean added = (c.fromPinId != null && c.toPinId != null)
                && frag.addConnectionWithPinIds(c.fromId, c.fromPinId, c.toId, c.toPinId);
            if (!added) frag.addConnection(c.fromId, c.fromPin, c.toId, c.toPin); // pinId 解析失败回落索引（导出不丢线） / fall back to indices so exports never drop wires
        }
        return frag;
    }

    // ── 片段落图（服务端导入侧）/ fragment insertion (server import side) ──

    /**
     * 片段落入目标图（服务端权威导入）：节点换发服务端新 id（{@code nextNodeId} 分配）、
     * 包围盒左上角对齐锚点偏移落位、连线端点重映射后逐条 {@code wouldCreateCycle} 校验
     * （与 ADD_CONN 准入同判据）——任一条失败则**整包回滚**（removeNode 连带剪掉已加的
     * 片段内连线），返回拒绝原因字符串；成功返回 null 并推进 nextSortB/nextLayerIndex。
     * <p>Inserts a fragment into the target graph (server-authoritative import): nodes get
     * fresh server-assigned ids ({@code nextNodeId}), the fragment bbox's top-left lands on
     * the anchor, connections are remapped and checked one by one with
     * {@code wouldCreateCycle} (the same criterion as ADD_CONN admission) — any failure
     * rolls the whole batch back (removeNode prunes the fragment's added wires along the
     * way) and returns the refusal reason; success returns null and advances
     * nextSortB/nextLayerIndex.
     */
    public static String insertFragment(NodeGraph target, NodeGraph fragment, int anchorX, int anchorY) {
        if (fragment.nodes.isEmpty()) return "empty fragment";
        if (target.nodes.size() + fragment.nodes.size() > NodeAdmission.MAX_NODES)
            return "node count " + (target.nodes.size() + fragment.nodes.size()) + " at cap " + NodeAdmission.MAX_NODES;
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE;
        for (GraphNode n : fragment.nodes) {
            minX = Math.min(minX, n.x);
            minY = Math.min(minY, n.y);
        }
        float dx = anchorX - minX, dy = anchorY - minY;
        var remap = new HashMap<Integer, Integer>();
        var added = new ArrayList<GraphNode>();
        for (GraphNode n : fragment.nodes) {
            int newId = target.nextNodeId++;
            remap.put(n.id, newId);
            n.id = newId; // 片段自有对象，就地换 id（子图 id 空间独立、随节点整存整取） / the fragment owns these objects; sub-graphs keep their own id space
            n.x += dx;
            n.y += dy;
        }
        for (GraphNode n : fragment.nodes) {
            target.adoptNode(n);
            added.add(n);
        }
        for (NodeConnection c : fragment.connections) {
            Integer f = remap.get(c.fromId), t = remap.get(c.toId);
            if (f == null || t == null) { rollback(target, added); return "dangling conn " + c.fromId + "->" + c.toId; }
            if (target.wouldCreateCycle(f, t)) { rollback(target, added); return "cycle " + f + "->" + t; }
            boolean ok = (c.fromPinId != null && c.toPinId != null)
                ? target.addConnectionWithPinIds(f, c.fromPinId, t, c.toPinId)
                : target.addConnection(f, c.fromPin, t, c.toPin);
            if (!ok) { rollback(target, added); return "conn refused " + f + "->" + t; }
        }
        for (GraphNode n : added) {
            if (n.sortB > 0) target.nextSortB = Math.max(target.nextSortB, n.sortB + 1);
            if (n.layerIndex > 0) target.nextLayerIndex = Math.max(target.nextLayerIndex, n.layerIndex + 1);
        }
        target.invalidateTopo(); // 落定：换段重绑后补拓扑半边（内含输入缓存重建）/ settle: the topology half after the segment rebinds (input cache included)
        return null;
    }

    /** 全有或全无的回滚：removeNode 连带剪掉触及这些节点的连线（含片段内已加的线）。
     *  All-or-nothing rollback: removeNode prunes wires touching these nodes (incl. the
     *  fragment's added ones). */
    private static void rollback(NodeGraph target, ArrayList<GraphNode> added) {
        for (GraphNode n : added) target.removeNode(n.id);
    }

    // ── 片段准入 / fragment admission ──

    /**
     * 片段准入预检（客户端 UX 快速反馈与服务端权威验证共用判据）。返回 null = 通过，
     * 否则拒绝原因。判据与 {@link NodeAdmission#violation} 同法：
     * <ul>
     *   <li>逐层检查子图，拒绝当前无法校验的占位数据。</li>
     *   <li>逐节点类型面（{@code typeAdmission} 谓词 = 名单 ∪ 装载普查，调用方拼装）；</li>
     *   <li>{@code ENCAP_INPUT}/{@code ENCAP_OUTPUT} 仅按子图作用域判定，独立于主图名单和装载普查。</li>
     *   <li>customNodeId 卫生（仅 CUSTOM 哨兵可携带、CUSTOM 必须携带）+ D5 名单
     *       （注册 ∧ 名单 ∪ 装载普查；{@code rosterHostKey} 缺席按空名单 fail-closed）。</li>
     * </ul>
     * <p>Fragment admission pre-check (one criterion shared by the client's UX fast-path
     * and the server's authoritative gate). Rejects opaque placeholders at any depth.
     * Returns null on pass, else the refusal reason.
     * Same shape as {@link NodeAdmission#violation}: per-node type plane (the
     * {@code typeAdmission} predicate = allowlist ∪ load census, assembled by the caller);
     * {@code ENCAP_INPUT}/{@code ENCAP_OUTPUT} only in subgraph scope, independently of
     * the main graph's allowlist or census. Custom node ID hygiene (only the CUSTOM sentinel carries one,
     * CUSTOM must) + the D5 roster (registered ∧ roster ∪ census; an absent
     * {@code rosterHostKey} is an empty roster, fail-closed).
     */
    public static String validateFragmentAdmission(NodeGraph fragment,
                                                   java.util.function.Predicate<NodeType> typeAdmission,
                                                   String rosterHostKey,
                                                   boolean inSubGraph,
                                                   Set<String> loadTimeCustomIds) {
        for (GraphNode n : fragment.nodes) {
            // 客户端的原始占位数据无法按当前节点定义校验，等提供方恢复后再导入。
            // Opaque client data cannot be validated until the node definition is available.
            if (n.isPlaceholder() || n.unknownTypeFallback) return "unavailable node type at " + n.id;
            boolean hasCid = n.customId != null && !n.customId.isEmpty();
            if (n.type == NodeType.CUSTOM) {
                if (!hasCid) return "customNodeId absent on CUSTOM " + n.id;
                boolean inCensus = loadTimeCustomIds != null && loadTimeCustomIds.contains(n.customId);
                if (!CustomNodeRegistry.isRegistered(n.customId)) {
                    if (!inCensus) return "customNodeId=" + n.customId + " not registered";
                } else {
                    boolean inRoster = CustomNodeRoster.forHost(rosterHostKey).contains(n.customId);
                    if (!inRoster && !inCensus) return "customNodeId=" + n.customId + " not admitted for host";
                }
            } else if (hasCid) {
                return "customNodeId on non-CUSTOM " + n.type.id;
            }
            String violation = NodeAdmission.typeViolation(n.type, inSubGraph,
                typeAdmission != null && typeAdmission.test(n.type));
            if (violation != null) return violation;
            if (n.subGraph != null) {
                String nested = validateFragmentAdmission(n.subGraph, typeAdmission,
                    rosterHostKey, true, loadTimeCustomIds);
                if (nested != null) return nested;
            }
        }
        return null;
    }

    // 供测试与调用方枚举已知宿主短类型时复用 NodeAllowance.allowedTypes 之外的入口：
    // 已知短类型集合由 client 侧从 BlockNodeAllowances 的 12 条 hostKey 派生（此处不持有）。
    // The known short-type set is derived on the client side from BlockNodeAllowances'
    // twelve hostKeys (not held here).
}
