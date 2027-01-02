package io.github.y15173334444.create_schematic_compute.graph;

import io.github.y15173334444.create_schematic_compute.api.CustomNodeType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** 占位节点只保留存档里的线。 / Placeholders keep only previously saved wires. */
class PlaceholderOperationsTest {
    private static final String CID = "absent_op_test:controller";

    private static NodeGraph loadGraph(boolean custom) {
        var graph = new NodeGraph();
        var source = graph.addNode(NodeType.CONST, 0, 0);
        var absent = graph.addNode(NodeType.ADD, 100, 0);
        var sink = graph.addNode(NodeType.ADD, 200, 0);
        assertTrue(graph.addConnection(source.id, 0, absent.id, 1));
        assertTrue(graph.addConnection(absent.id, 0, sink.id, 0));
        var saved = graph.save(null);
        var node = saved.getList("nodes", Tag.TAG_COMPOUND).getCompound(1);
        node.putString("type", custom ? "custom" : "removed_builtin");
        if (custom) node.putString("cid", CID);
        return NodeGraph.load(saved, null);
    }

    @Test
    void removeUsesBothSavedPinIdsEvenWhenTheCachedIndexIsStale() {
        for (boolean custom : new boolean[]{true, false}) {
            var graph = loadGraph(custom);
            assertTrue(graph.connections.isEmpty());
            assertEquals(2, graph.storedConnections().size());
            // 同索引、错误 pinId 不应误删。 / A matching index with the wrong identity must not delete.
            OpExecutor.apply(graph, GraphOp.removeConn(null, -1, 1, 0, 2, 1, "float:0", "float:0", null));
            assertEquals(2, graph.storedConnections().size());
            OpExecutor.apply(graph, GraphOp.removeConn(null, -1, 1, 0, 2, 0, "float:0", "float:1", null));
            assertEquals(1, graph.storedConnections().size());
            OpExecutor.apply(graph, GraphOp.removeConn(null, -1, 2, 9, 3, 8, "float:0", "float:0", null));
            assertTrue(NodeGraph.load(graph.save(null), null).storedConnections().isEmpty());
        }
    }

    @Test
    void newWiresAreRejectedAtEitherEndIncludingLegacyIndices() {
        var graph = loadGraph(true);
        assertFalse(OpExecutor.canConnectNodes(graph, 1, 2));
        assertFalse(OpExecutor.canConnectNodes(graph, 2, 3));
        OpExecutor.apply(graph, GraphOp.addConn(null, -1, 1, 0, 2, 0, null));
        OpExecutor.apply(graph, GraphOp.addConn(null, -1, 2, 0, 3, 1, "float:0", "float:1", null));
        assertEquals(2, graph.storedConnections().size());
        assertTrue(graph.connections.isEmpty());
        assertTrue(OpExecutor.canConnectNodes(graph, 1, 3));
        OpExecutor.apply(graph, GraphOp.addConn(null, -1, 1, 0, 3, 0, "float:0", "float:0", null));
        assertEquals(1, graph.connections.size());
        assertEquals(1, graph.connections.getFirst().fromId);
        assertEquals(2, graph.storedConnections().size());
    }

    private static GraphOp snapshot(GraphNode node) {
        return new GraphOp(OpType.ADD_NODE, null, -1, node.id, 0, node.type, node.x, node.y,
            0, 0, 0, 0, 0, 0f, node.save(null).toString(), 0, 0, 0, 0, null, 0, 0, 0,
            null, 0L, null, 0, null, node.customId);
    }

    @Test
    void anUnknownBuiltInCannotGrantCustomAdmissionOrBeShadowedByAnAdd() {
        var graph = loadGraph(false);
        assertFalse(NodeAdmission.census(graph).contains(NodeType.CUSTOM));
        assertTrue(NodeAdmission.censusCustomIds(graph).isEmpty());
        var sameId = new GraphOp(OpType.ADD_NODE, null, -1, 2, NodeType.CONST, 0, 0, 0, null);
        assertNotNull(NodeAdmission.violation(sameId, BlockNodeAllowances.BLUEPRINT, Set.of(), graph));
    }

    @Test
    void censusAdmitsAnEmptyShellButDoesNotAuthenticateUploadedData() {
        var graph = loadGraph(true);
        var census = NodeAdmission.censusCustomIds(graph);
        assertEquals(Set.of(CID), census);
        var request = GraphOp.addNodeRequest(null, -1, -2, NodeType.CUSTOM, CID, 0, 0, null);
        var target = new NodeGraph();
        assertNull(NodeAdmission.violation(request, BlockNodeAllowances.BLUEPRINT, Set.of(), census, target));
        var restored = OpExecutor.apply(target, request);
        var sink = target.addNode(NodeType.ADD, 0, 0);
        assertFalse(OpExecutor.canConnectNodes(target, restored.id, sink.id));
        assertNotNull(NodeAdmission.violation(snapshot(graph.findNode(2)), BlockNodeAllowances.BLUEPRINT,
            Set.of(), census, new NodeGraph()));
    }

    @Test
    void textRemainsReadOnlyIfTheProviderReturnsBeforeReload() {
        var saved = loadGraph(true).save(null);
        var text = new CompoundTag();
        text.putString("pos", "10 20 30");
        saved.getList("nodes", Tag.TAG_COMPOUND).getCompound(1).put("ctp", text);
        var graph = NodeGraph.load(saved, null);
        var control = new CustomNodeType.CustomParam("pos", CustomNodeType.CustomParam.ParamKind.TEXT);
        CustomNodeRegistry.register(new CustomNodeType(CID, "Controller", List.of(), List.of(), List.of(control)));
        try {
            assertNull(OpExecutor.customTextKey(graph.findNode(2), 0));
            assertNull(OpExecutor.apply(graph, GraphOp.setCustomText(null, -1, 2, 0, "changed", null)));
            assertEquals("10 20 30", graph.findNode(2).customTextParams.get("pos"));
        } finally {
            CustomNodeRegistry.unregisterProvider("absent_op_test");
        }
    }

    @Test
    void exportPreservesInactiveWiresButUploadsCannotSupplyNestedPlaceholders() {
        var root = new NodeGraph();
        var outer = root.addNode(NodeType.ENCAPSULATION, 0, 0);
        outer.subGraph = new NodeGraph();
        var host = BlockNodeAllowances.BLUEPRINT;
        // 第二层封装本身会被拒绝。用合法的一层子图作为基线，确保下面确实测到占位准入。
        // A second encapsulation is illegal on its own. Use a valid one-level baseline to isolate the placeholder gate.
        outer.subGraph.addNode(NodeType.CONST, 0, 0);
        outer.subGraph.addNode(NodeType.ADD, 100, 0);
        assertNull(NodeAdmission.violation(snapshot(outer), host, Set.of(), new NodeGraph()));
        assertNull(GraphFileFormat.validateFragmentAdmission(root, host::allows, host.hostKey(), false, Set.of()));
        for (boolean custom : new boolean[]{true, false}) {
            var loaded = loadGraph(custom);
            var exported = GraphFileFormat.buildFragment(loaded, Set.of(1, 2, 3));
            var fragment = NodeGraph.load(exported.save(null), null);
            assertEquals(2, fragment.storedConnections().size());
            assertTrue(fragment.connections.isEmpty());
            outer.subGraph = fragment;
            assertNotNull(GraphFileFormat.validateFragmentAdmission(root, host::allows,
                host.hostKey(), false, Set.of(CID)));
            assertNotNull(NodeAdmission.violation(snapshot(outer), host, Set.of(), Set.of(CID), new NodeGraph()));
        }
    }
}
