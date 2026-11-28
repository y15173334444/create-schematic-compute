package io.github.y15173334444.create_schematic_compute.graph;

import io.github.y15173334444.create_schematic_compute.api.CustomNodeType;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 图文件格式核心（{@link GraphFileFormat}）的无头锚：文件名三态解析、wrapper 往返、
 * 旧版单节点归一化、裸整图收编、导出片段（连线端点过滤 + 调试剔除 + 索引兜底）、
 * 落图（id 重映射 / 锚点偏移 / 成环整包拒绝 / 悬空整包回滚 / 节点帽）与准入判据
 * （白名单 / 作用域 / customNodeId 卫生）。纯函数面，全部 {@code save(null)/load(null)}
 * 无头可行（用例图不含 itemParams——含物品的图需要真 registries，见无头测试禁区备忘）。
 *
 * <p>Headless anchors for the graph file format core ({@link GraphFileFormat}): filename
 * parsing (three shapes), wrapper round-trip, legacy single-node normalization, bare
 * whole-graph adoption, export fragments (endpoint filtering + debug pruning + index
 * fallback), insertion (id remap / anchor offset / all-or-nothing cycle & dangling
 * refusals / node cap) and the admission criterion (allowlist / scope / customNodeId
 * hygiene). Pure functions; every case rides {@code save(null)/load(null)} (test graphs
 * carry no itemParams — item graphs need real registries, see the headless-test notes).
 */
@DisplayName("GraphFileFormat：文件格式核心 / GraphFileFormat: the file format core")
class GraphFileFormatTest {

    private static final Set<String> KNOWN = Set.of("blueprint", "program_computer", "monitor");

    // ── 文件名解析 / filename parsing ──

    @Test
    @DisplayName("文件名三态：已知类型切分（数据段可含 +）/ filename: known type splits (data may contain +)")
    void fileNameKnownType() {
        var s = GraphFileFormat.splitFileName("blueprint+adder.nbt", KNOWN);
        assertNotNull(s);
        assertEquals("blueprint", s.blockType());
        assertEquals("adder", s.dataName());
        var plus = GraphFileFormat.splitFileName("blueprint+a+b.nbt", KNOWN);
        assertEquals("a+b", plus.dataName()); // 只在第一个 + 切分 / split at the first + only
        var bare = GraphFileFormat.splitFileName("blueprint+x", KNOWN);
        assertEquals("x", bare.dataName()); // 无后缀也收（调用方已保证 .nbt 列表） / suffix-less accepted
    }

    @Test
    @DisplayName("文件名三态：未知类型 / 无 + / null → 兼容件 / filename: unknown type / no + / null → legacy")
    void fileNameLegacyShapes() {
        assertNull(GraphFileFormat.splitFileName("my+encap.nbt", KNOWN)); // 未知前缀 = 旧件 / unknown prefix = legacy
        assertNull(GraphFileFormat.splitFileName("encap.nbt", KNOWN)); // 无 + / no plus
        assertNull(GraphFileFormat.splitFileName("blueprint+.nbt", KNOWN)); // 数据段为空 / empty data
        assertNull(GraphFileFormat.splitFileName(null, KNOWN));
    }

    // ── wrapper 往返 / wrapper round-trip ──

    @Test
    @DisplayName("wrapper 往返：Graph 载荷 + 类型戳完整 / wrapper round-trip: payload + stamp intact")
    void wrapperRoundTrip() {
        NodeGraph g = new NodeGraph();
        GraphNode a = g.addNode(NodeType.CONST, 0, 0);
        GraphNode b = g.addNode(NodeType.ADD, 100, 0);
        assertTrue(g.addConnection(a.id, 0, b.id, 0));
        g.customName = "加法器";

        CompoundTag root = GraphFileFormat.wrapFile(g.save(null), "blueprint");
        var parsed = GraphFileFormat.parseFile(root, null);
        assertFalse(parsed.legacy());
        assertEquals("blueprint", parsed.sourceShortType());
        assertEquals(2, parsed.fragment().nodes.size());
        assertEquals(1, parsed.fragment().connections.size());
        assertEquals("加法器", parsed.fragment().customName); // 图名随载荷 round-trip / name rides the payload
    }

    @Test
    @DisplayName("旧版单节点封装导出件归一化为片段 / legacy single-node export normalizes into a fragment")
    void legacySingleNode() {
        GraphNode legacy = new GraphNode(7, NodeType.CONST, 10, 20);
        var parsed = GraphFileFormat.parseFile(legacy.save(null), null);
        assertTrue(parsed.legacy());
        assertEquals("", parsed.sourceShortType()); // 无类型戳 → 免严格同型 / no stamp → strict check waived
        assertEquals(1, parsed.fragment().nodes.size());
        GraphNode n = parsed.fragment().nodes.get(0);
        assertEquals(7, n.id);
        assertEquals(NodeType.CONST, n.type);
        assertEquals(10f, n.x);
        assertEquals(20f, n.y);
    }

    @Test
    @DisplayName("裸整图标签（nodes 键）按片段收编 / bare whole-graph tag taken as a fragment")
    void bareWholeGraph() {
        NodeGraph g = new NodeGraph();
        g.addNode(NodeType.CONST, 0, 0);
        var parsed = GraphFileFormat.parseFile(g.save(null), null);
        assertFalse(parsed.legacy());
        assertEquals("", parsed.sourceShortType());
        assertEquals(1, parsed.fragment().nodes.size());
    }

    // ── 导出片段 / export fragment ──

    @Test
    @DisplayName("片段构建：两端过滤 + 调试剔除 / fragment build: endpoint filter + debug pruning")
    void buildFragmentFilters() {
        NodeGraph g = new NodeGraph();
        GraphNode a = g.addNode(NodeType.CONST, 0, 0);
        GraphNode b = g.addNode(NodeType.MUSIC, 100, 0);
        GraphNode c = g.addNode(NodeType.AMP, 200, 0);
        GraphNode d = g.addNode(NodeType.DEBUG_PROBE, 300, 0); // 调试节点（不接线，纯成员剔除） / a debug node (no wires; membership-only pruning)
        // 连线链沿 AudioNodesEvalTest 的可用域配对（CONST→MUSIC→AMP）——片段两端过滤
        // 与节点类型域规则正交，不在本用例里再发明配对。
        // The wire chain rides AudioNodesEvalTest's proven domain pairs (CONST→MUSIC→AMP);
        // endpoint filtering is orthogonal to type-domain rules — no new pairings invented here.
        assertTrue(g.addConnection(a.id, 0, b.id, 0));
        assertTrue(g.addConnection(b.id, 0, c.id, 0));

        NodeGraph frag = GraphFileFormat.buildFragment(g, Set.of(a.id, b.id, d.id));
        assertEquals(2, frag.nodes.size()); // 调试节点剔除 / debug node pruned
        assertEquals(1, frag.connections.size()); // A→B 保留；B→C 端点 C 出集剪除 / A→B kept; B→C pruned (C outside)
        assertEquals(a.id, frag.connections.get(0).fromId);
        assertEquals(b.id, frag.connections.get(0).toId);

        NodeGraph frag2 = GraphFileFormat.buildFragment(g, Set.of(a.id, c.id, d.id));
        assertEquals(2, frag2.nodes.size());
        assertEquals(0, frag2.connections.size()); // 两条线的另一端都出集 / both wires lose their far endpoint
    }

    @Test
    @DisplayName("片段连线带稳定 pinId round-trip / fragment wires keep stable pinIds")
    void buildFragmentPinIds() {
        NodeGraph g = new NodeGraph();
        GraphNode a = g.addNode(NodeType.CONST, 0, 0);
        GraphNode b = g.addNode(NodeType.ADD, 100, 0);
        assertTrue(g.addConnectionWithPinIds(a.id, "float:0", b.id, "float:0"));
        NodeGraph frag = GraphFileFormat.buildFragment(g, Set.of(a.id, b.id));
        assertEquals(1, frag.connections.size());
        assertEquals("float:0", frag.connections.get(0).fromPinId);
        assertEquals("float:0", frag.connections.get(0).toPinId);
    }

    // ── 落图 / insertion ──

    @Test
    @DisplayName("落图：id 换发 + 锚点偏移 + 连线重映射 / insertion: id remap + anchor offset + wire remap")
    void insertRemapsAndOffsets() {
        NodeGraph target = new NodeGraph();
        GraphNode t = target.addNode(NodeType.CONST, 0, 0);

        NodeGraph frag = new NodeGraph();
        GraphNode a = frag.addNode(NodeType.CONST, 10, 10);
        GraphNode b = frag.addNode(NodeType.CONST, 30, 10);
        assertTrue(frag.addConnection(a.id, 0, b.id, 0));

        assertNull(GraphFileFormat.insertFragment(target, frag, 100, 50));
        assertEquals(3, target.nodes.size());
        GraphNode na = target.findNode(a.id);
        GraphNode nb = target.findNode(b.id);
        assertEquals(2, na.id); // 从 target.nextNodeId=2 起换发 / fresh ids from nextNodeId=2
        assertEquals(3, nb.id);
        assertEquals(100f, na.x); // 包围盒左上角 (10,10) → 锚点 (100,50) / bbox top-left lands on the anchor
        assertEquals(50f, na.y);
        assertEquals(120f, nb.x);
        assertEquals(50f, nb.y);
        assertEquals(1, target.connections.size());
        assertEquals(na.id, target.connections.get(0).fromId); // 连线端点随重映射 / wire endpoints remapped
        assertEquals(nb.id, target.connections.get(0).toId);
        assertNotNull(target.findNode(t.id)); // 原节点不受影响 / the original node is untouched
    }

    @Test
    @DisplayName("片段内成环 → 整包拒绝且目标图原状 / fragment-internal cycle → whole batch refused, target intact")
    void insertCycleRefused() {
        NodeGraph target = new NodeGraph();
        target.addNode(NodeType.CONST, 0, 0);
        int beforeNodes = target.nodes.size();

        NodeGraph frag = new NodeGraph();
        GraphNode x = frag.addNode(NodeType.CONST, 0, 0);
        GraphNode y = frag.addNode(NodeType.CONST, 50, 0);
        assertTrue(frag.addConnection(x.id, 0, y.id, 0));
        assertTrue(frag.addConnection(y.id, 0, x.id, 0)); // 片段内环 / a ring inside the fragment

        String reason = GraphFileFormat.insertFragment(target, frag, 0, 0);
        assertNotNull(reason);
        assertTrue(reason.contains("cycle"));
        assertEquals(beforeNodes, target.nodes.size()); // 全有或全无 / all-or-nothing
        assertTrue(target.connections.isEmpty());
    }

    @Test
    @DisplayName("悬空连线 → 整包回滚 / dangling connection → whole batch rolled back")
    void insertDanglingRolledBack() {
        NodeGraph target = new NodeGraph();
        target.addNode(NodeType.CONST, 0, 0);
        int beforeConns = target.connections.size();

        NodeGraph frag = new NodeGraph();
        GraphNode a = frag.addNode(NodeType.CONST, 0, 0);
        frag.connections.add(new NodeConnection(a.id, 0, 999, 0)); // 引用不存在节点 / references a missing node

        String reason = GraphFileFormat.insertFragment(target, frag, 0, 0);
        assertNotNull(reason);
        assertTrue(reason.contains("dangling"));
        assertEquals(1, target.nodes.size());
        assertEquals(beforeConns, target.connections.size());
    }

    @Test
    @DisplayName("节点帽：超 NodeAdmission.MAX_NODES 拒绝 / node cap: beyond NodeAdmission.MAX_NODES refused")
    void insertNodeCap() {
        NodeGraph target = new NodeGraph();
        NodeGraph frag = new NodeGraph();
        while (target.nodes.size() < NodeAdmission.MAX_NODES) target.addNode(NodeType.CONST, 0, 0);
        frag.addNode(NodeType.CONST, 0, 0);
        assertNotNull(GraphFileFormat.insertFragment(target, frag, 0, 0));
    }

    // ── 准入判据 / admission criterion ──

    @Test
    @DisplayName("准入：白名单 / 作用域（ENCAP 仅子图）/ admission: allowlist / scope (ENCAP sub-graph only)")
    void admissionAllowlistAndScope() {
        var allowance = NodeAllowance.of("csc:test", java.util.EnumSet.allOf(NodeCategory.class));
        NodeGraph frag = new NodeGraph();
        frag.addNode(NodeType.CONST, 0, 0);
        assertNull(GraphFileFormat.validateFragmentAdmission(frag, allowance::allows, "csc:test", false, null));

        NodeGraph encap = new NodeGraph();
        encap.addNode(NodeType.ENCAP_INPUT, 0, 0);
        assertNotNull(GraphFileFormat.validateFragmentAdmission(encap, allowance::allows, "csc:test", false, null)); // 主图作用域拒 / main-graph scope refused
        assertNull(GraphFileFormat.validateFragmentAdmission(encap, allowance::allows, "csc:test", true, null)); // 子图作用域放行 / sub-graph scope admitted

        NodeGraph alien = new NodeGraph();
        alien.addNode(NodeType.ADD, 0, 0);
        var emptyAllowance = NodeAllowance.of("csc:test", java.util.EnumSet.noneOf(NodeCategory.class));
        assertNotNull(GraphFileFormat.validateFragmentAdmission(alien, emptyAllowance::allows, "csc:test", false, null)); // 名单外类型 / outside the allowlist
        // 装载普查兜底（调用方拼装 名单 ∪ 普查 谓词，与 NodeAdmission.violation 同法）
        // The census bottom line (the caller assembles the allowlist ∪ census predicate —
        // the NodeAdmission.violation shape).
        assertNull(GraphFileFormat.validateFragmentAdmission(alien,
            ((java.util.function.Predicate<NodeType>) emptyAllowance::allows).or(t -> t == NodeType.ADD),
            "csc:test", false, null));
    }

    @Test
    @DisplayName("准入：customNodeId 卫生（仅 CUSTOM 携带、CUSTOM 必须携带）+ D5 名单 / admission: customNodeId hygiene + D5 roster")
    void admissionCustomId() {
        var allowance = NodeAllowance.of("csc:blueprint", java.util.EnumSet.allOf(NodeCategory.class));
        NodeGraph smuggled = new NodeGraph();
        GraphNode c = smuggled.addNode(NodeType.CONST, 0, 0);
        c.customId = "gff:bogus"; // 非 CUSTOM 携带 / carried by a non-CUSTOM
        assertNotNull(GraphFileFormat.validateFragmentAdmission(smuggled, allowance::allows, "csc:blueprint", false, null));

        NodeGraph naked = new NodeGraph();
        naked.addNode(NodeType.CUSTOM, 0, 0); // CUSTOM 缺 id / CUSTOM without an id
        assertNotNull(GraphFileFormat.validateFragmentAdmission(naked, allowance::allows, "csc:blueprint", false, null));

        NodeGraph unregistered = new NodeGraph();
        GraphNode u = unregistered.addNode(NodeType.CUSTOM, "gff:missing", 0, 0);
        assertNotNull(GraphFileFormat.validateFragmentAdmission(unregistered, allowance::allows, "csc:blueprint", false, null));

        // 注册 + 名单 admit → 放行；装载普查兜底同语义。
        // Registered + rostered → admitted; the load census takes the same path.
        CustomNodeRegistry.register(new CustomNodeType("gff:widget", "Widget", List.of(), List.of(), List.of()));
        CustomNodeRoster.admit(BlockNodeAllowances.BLUEPRINT.hostKey(), "gff:widget");
        NodeGraph registered = new NodeGraph();
        registered.addNode(NodeType.CUSTOM, "gff:widget", 0, 0);
        assertNull(GraphFileFormat.validateFragmentAdmission(registered, allowance::allows, BlockNodeAllowances.BLUEPRINT.hostKey(), false, Set.of()));
        // 未注册但在装载普查 → 放行（与 ADD_NODE 准入同法） / unregistered but in the load census → admitted (the ADD_NODE shape)
        assertNull(GraphFileFormat.validateFragmentAdmission(unregistered, allowance::allows, "csc:blueprint", false, Set.of("gff:missing")));
    }

    @Test
    @DisplayName("shortBlockType：D5 名单键派生文件名短类型 / shortBlockType: D5 roster key derives the filename type")
    void shortBlockTypeDerivation() {
        assertEquals("blueprint", GraphFileFormat.shortBlockType(
            NodeAllowance.of("csc:blueprint", java.util.EnumSet.noneOf(NodeCategory.class))));
        assertEquals("monitor", GraphFileFormat.shortBlockType(
            NodeAllowance.of("csc:monitor", java.util.EnumSet.noneOf(NodeCategory.class))));
    }
}
