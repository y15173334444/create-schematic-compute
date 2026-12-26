package io.github.y15173334444.create_schematic_compute.network;

import io.github.y15173334444.create_schematic_compute.graph.GraphOp;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.OpExecutor;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** 用翻转操作检测漏收和重复应用。 / Detect missing and duplicate delivery with a non-idempotent toggle. */
class ArPanelOpCopiesTest {
    private static NodeGraph fixture() {
        var root = new NodeGraph();
        root.addNode(NodeType.GATE, 0, 0).params[1] = 0f;
        var enclosure = root.addNode(NodeType.ENCAPSULATION, 0, 0);
        enclosure.subGraph = new NodeGraph();
        enclosure.subGraph.addNode(NodeType.T_FLIPFLOP, 0, 0).params[1] = 0f;
        return root;
    }

    @Test
    void remoteEditorAndSpectatorWithoutLocalDevice() {
        var graph = fixture();
        var op = GraphOp.toggleCurState(BlockPos.ZERO, -1, 1, null);
        GraphEditOpSyncPacket.applyToCopies(op, null, graph, null);
        assertEquals(1f, graph.findNode(1).params[1]);
        OpExecutor.apply(graph, op);
        GraphEditOpSyncPacket.applyToCopies(op, graph, graph, null);
        assertEquals(0f, graph.findNode(1).params[1]);
    }

    @Test
    void sharedAndIndependentBeReferencesAreUpdatedExactlyOnce() {
        var panel = fixture();
        var op = GraphOp.toggleCurState(BlockPos.ZERO, -1, 1, null);
        GraphEditOpSyncPacket.applyToCopies(op, null, panel, panel);
        assertEquals(1f, panel.findNode(1).params[1]);
        GraphEditOpSyncPacket.applyToCopies(op, panel, panel, panel);
        assertEquals(1f, panel.findNode(1).params[1]);
        var device = fixture();
        GraphEditOpSyncPacket.applyToCopies(op, panel, panel, device);
        assertEquals(1f, device.findNode(1).params[1]);
        GraphEditOpSyncPacket.applyToCopies(op, null, panel, device);
        assertEquals(0f, device.findNode(1).params[1]);
        assertEquals(0f, panel.findNode(1).params[1]);
    }

    @Test
    void spectatorSubGraphUsesParentScopeAndInvalidatesRootTopology() {
        var root = fixture();
        int topology = root.topoVersion();
        GraphEditOpSyncPacket.applyToCopies(GraphOp.toggleCurState(BlockPos.ZERO, 2, 1, null), null, root, null);
        assertEquals(1f, root.findNode(2).subGraph.findNode(1).params[1]);
        assertEquals(0f, root.findNode(1).params[1]);
        assertTrue(root.topoVersion() > topology);
        GraphEditOpSyncPacket.applyToCopies(GraphOp.toggleCurState(BlockPos.ZERO, 1, 1, null), null, root, null);
        assertNull(root.findNode(1).subGraph, "do not create a subgraph on an unrelated id");
    }
}
