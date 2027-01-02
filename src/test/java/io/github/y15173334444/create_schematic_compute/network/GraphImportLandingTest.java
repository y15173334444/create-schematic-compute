package io.github.y15173334444.create_schematic_compute.network;

import io.github.y15173334444.create_schematic_compute.graph.BlockNodeAllowances;
import io.github.y15173334444.create_schematic_compute.graph.EditSessionTarget;
import io.github.y15173334444.create_schematic_compute.graph.GraphFileFormat;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeAllowance;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.util.EnumSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 图文件导入落地纯核（{@code EditSessionRegistry.applyGraphImportBytes}）的行为锚：
 * 严格同型（文件内类型戳为准）、准入拒绝整包不动图、成功落图（id 换发 + 落盘/全量同步
 * 旗标）、旧版兼容件免检、子图路由（ownerNodeId → 封装子图，缺席拒绝）。blob 取回与
 * ServerLevel 边缘不入本面（宿主类 &lt;clinit&gt; 禁区）。
 *
 * <p>Behavioral anchors for the graph-import landing's pure core
 * ({@code EditSessionRegistry.applyGraphImportBytes}): strict same-type (the in-file
 * stamp rules), admission refusal leaves the graph untouched, successful landing (id
 * remap + dirty/full-sync flags), legacy files exempt from the stamp, sub-graph routing
 * (ownerNodeId → the encapsulation's sub-graph, missing encap refused). Blob retrieval
 * and the ServerLevel edge stay out of this face (host-class &lt;clinit&gt; exclusions).
 */
@DisplayName("GraphImportLanding：导入落地纯核 / GraphImportLanding: the import landing's pure core")
class GraphImportLandingTest {

    private static final class StubTarget implements EditSessionTarget {
        final NodeGraph graph;
        final NodeAllowance allowance;
        boolean dirty;
        boolean synced;
        StubTarget(NodeGraph g, NodeAllowance a) { graph = g; allowance = a; }
        @Override public NodeGraph getNodeGraph() { return graph; }
        @Override public void applyCurrentState(int ownerNodeId, int nodeId) {}
        @Override public void requestFullSync() { synced = true; }
        @Override public void setChanged() { dirty = true; }
        @Override public NodeAllowance nodeAllowance() { return allowance; }
        @Override public Set<NodeType> loadTimeNodeTypes() { return Set.of(); }
        @Override public Set<String> loadTimeCustomIds() { return Set.of(); }
    }

    private static NodeAllowance blueprintish() {
        // 名单键与文件戳同源（csc:blueprint）；类集只放 CONST 所在的分类——用全类集最省配对。
        // The roster key matches the file stamp (csc:blueprint); the category set takes all
        // categories so CONST is admitted regardless of membership.
        return NodeAllowance.of("csc:blueprint", EnumSet.allOf(io.github.y15173334444.create_schematic_compute.graph.NodeCategory.class));
    }

    private static byte[] compress(CompoundTag root) throws Exception {
        var out = new ByteArrayOutputStream();
        NbtIo.writeCompressed(root, out);
        return out.toByteArray();
    }

    private static byte[] wrap(String stamp, NodeGraph frag) throws Exception {
        return compress(GraphFileFormat.wrapFile(frag.save(null), stamp));
    }

    @Test
    @DisplayName("同型导入落地：id 换发 + 落盘/全量同步旗标 / same-type import lands: id remap + dirty/full-sync flags")
    void sameTypeLands() throws Exception {
        NodeGraph frag = new NodeGraph();
        frag.addNode(NodeType.CONST, 0, 0);
        frag.addNode(NodeType.CONST, 50, 0);
        var target = new StubTarget(new NodeGraph(), blueprintish());
        target.graph.addNode(NodeType.CONST, 0, 0);

        String err = EditSessionRegistry.applyGraphImportBytes(null, target, -1, 0, 0, wrap("blueprint", frag));
        assertNull(err);
        assertEquals(3, target.graph.nodes.size(), "two imported nodes join the one existing");
        assertTrue(target.dirty, "persisted");
        assertTrue(target.synced, "full sync requested");
    }

    @Test
    @DisplayName("严格同型：来源戳不符拒绝且图原状 / strict same-type: a mismatched stamp is refused, graph intact")
    void typeMismatchRefused() throws Exception {
        NodeGraph frag = new NodeGraph();
        frag.addNode(NodeType.CONST, 0, 0);
        var target = new StubTarget(new NodeGraph(), blueprintish());
        int before = target.graph.nodes.size();

        String err = EditSessionRegistry.applyGraphImportBytes(null, target, -1, 0, 0, wrap("monitor", frag));
        assertNotNull(err);
        assertTrue(err.contains("type mismatch"));
        assertEquals(before, target.graph.nodes.size());
        assertFalse(target.synced, "no full sync on refusal");
    }

    @Test
    @DisplayName("旧版兼容件（单节点 NBT）免检导入 / legacy single-node files import without the stamp")
    void legacyExempt() throws Exception {
        GraphNode legacy = new GraphNode(9, NodeType.CONST, 10, 20);
        var target = new StubTarget(new NodeGraph(), blueprintish());

        // 锚点 (100,100)：单节点片段的包围盒左上角即节点自身 → 落到锚点。
        // Anchor (100,100): a one-node fragment's bbox top-left is the node itself → it
        // lands on the anchor.
        String err = EditSessionRegistry.applyGraphImportBytes(null, target, -1, 100, 100, compress(legacy.save(null)));
        assertNull(err);
        assertEquals(1, target.graph.nodes.size());
        // 旧实现同样换发 id（imported.id = nextNodeId++）——类型/位置保真即兼容语义。
        // The old path re-assigned ids too (imported.id = nextNodeId++) — type/position
        // fidelity is the compatibility contract, not the raw id.
        GraphNode n = target.graph.nodes.get(0);
        assertEquals(NodeType.CONST, n.type);
        assertEquals(100f, n.x);
        assertEquals(100f, n.y);
    }

    @Test
    @DisplayName("准入拒绝：名单外类型整包不动图 / admission refusal: a non-admitted type leaves the graph untouched")
    void admissionRefused() throws Exception {
        NodeGraph frag = new NodeGraph();
        frag.addNode(NodeType.CONST, 0, 0);
        frag.addNode(NodeType.MUSIC, 0, 0);
        var emptyAllowance = NodeAllowance.of("csc:blueprint", EnumSet.noneOf(io.github.y15173334444.create_schematic_compute.graph.NodeCategory.class));
        var target = new StubTarget(new NodeGraph(), emptyAllowance);
        int before = target.graph.nodes.size();

        String err = EditSessionRegistry.applyGraphImportBytes(null, target, -1, 0, 0, wrap("blueprint", frag));
        assertNotNull(err);
        assertTrue(err.contains("not admitted"));
        assertEquals(before, target.graph.nodes.size());
    }

    @Test
    @DisplayName("子图路由：ownerNodeId → 封装子图；封装缺席拒绝 / sub-graph routing: ownerNodeId → the encap sub-graph; missing encap refused")
    void subGraphRouting() throws Exception {
        NodeGraph frag = new NodeGraph();
        frag.addNode(NodeType.CONST, 0, 0);
        NodeGraph targetGraph = new NodeGraph();
        GraphNode encap = targetGraph.addNode(NodeType.ENCAPSULATION, 0, 0);
        var target = new StubTarget(targetGraph, blueprintish());

        assertNull(EditSessionRegistry.applyGraphImportBytes(null, target, encap.id, 0, 0, wrap("blueprint", frag)));
        assertNotNull(encap.subGraph, "sub-graph lazily created");
        assertEquals(1, encap.subGraph.nodes.size(), "nodes land inside the sub-graph");
        assertEquals(0, targetGraph.nodes.size() - 1, "the main graph only keeps the encap node");

        String err = EditSessionRegistry.applyGraphImportBytes(null, target, 999, 0, 0, wrap("blueprint", frag));
        assertNotNull(err);
        assertTrue(err.contains("encap missing"));
    }

    @Test
    void blueprintImportsBothPortsOnlyIntoAnEncapsulation() throws Exception {
        var fragment = new NodeGraph();
        fragment.addNode(NodeType.ENCAP_INPUT, 0, 0);
        fragment.addNode(NodeType.ENCAP_OUTPUT, 50, 0);
        var bytes = wrap("blueprint", fragment);
        var target = new StubTarget(new NodeGraph(), BlockNodeAllowances.BLUEPRINT);
        var owner = target.graph.addNode(NodeType.ENCAPSULATION, 0, 0);
        int version = target.graph.topoVersion();
        assertNotNull(EditSessionRegistry.applyGraphImportBytes(null, target, -1, 0, 0, bytes));
        assertNull(EditSessionRegistry.applyGraphImportBytes(null, target, owner.id, 0, 0, bytes));
        assertEquals(1, owner.inputs());
        assertEquals(1, owner.outputs());
        assertEquals(1, target.graph.nodes.size());
        assertTrue(target.graph.topoVersion() > version);
    }

    @Test
    void insertingAPortAboveAnExistingOnePreservesTheOuterWire() throws Exception {
        var target = new StubTarget(new NodeGraph(), BlockNodeAllowances.BLUEPRINT);
        var source = target.graph.addNode(NodeType.CONST, 0, 0);
        var owner = target.graph.addNode(NodeType.ENCAPSULATION, 100, 0);
        owner.subGraph = new NodeGraph();
        var input = owner.subGraph.addNode(NodeType.ENCAP_INPUT, 0, 100);
        var output = owner.subGraph.addNode(NodeType.ENCAP_OUTPUT, 100, 100);
        assertTrue(owner.subGraph.addConnection(input.id, 0, output.id, 0));
        assertTrue(target.graph.addConnection(source.id, 0, owner.id, 0));
        var originalPin = owner.inputPinId(0);
        var fragment = new NodeGraph();
        fragment.addNode(NodeType.ENCAP_INPUT, 0, 0);
        assertNull(EditSessionRegistry.applyGraphImportBytes(
            null, target, owner.id, 0, 0, wrap("blueprint", fragment)));
        assertEquals(originalPin, owner.inputPinId(1));
        assertEquals(originalPin, target.graph.connections.getFirst().toPinId);
        assertEquals(1, target.graph.connections.getFirst().toPin);
    }

    @Test
    void anOrdinaryNodeCannotOwnAnImportedSubGraph() throws Exception {
        var fragment = new NodeGraph();
        fragment.addNode(NodeType.CONST, 0, 0);
        var target = new StubTarget(new NodeGraph(), BlockNodeAllowances.BLUEPRINT);
        var ordinary = target.graph.addNode(NodeType.CONST, 100, 0);
        assertNotNull(EditSessionRegistry.applyGraphImportBytes(
            null, target, ordinary.id, 0, 0, wrap("blueprint", fragment)));
        assertNull(ordinary.subGraph);
        assertFalse(target.dirty);
    }

    @Test
    @DisplayName("损坏字节 → unreadable 拒绝 / corrupted bytes → unreadable refusal")
    void corruptedRefused() {
        var target = new StubTarget(new NodeGraph(), blueprintish());
        assertNotNull(EditSessionRegistry.applyGraphImportBytes(null, target, -1, 0, 0, new byte[]{1, 2, 3}));
    }
}
