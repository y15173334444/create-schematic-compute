package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.BlockNodeAllowances;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.GraphOp;
import io.github.y15173334444.create_schematic_compute.graph.NodeAdmission;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.OpExecutor;
import io.github.y15173334444.create_schematic_compute.graph.OpType;
import io.github.y15173334444.create_schematic_compute.network.GraphEditAckPacket;
import net.minecraft.client.gui.screens.Screen;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Ctrl+D 回执按原图和原始临时号匹配。 / Match duplicate replies by graph and original local id. */
class GraphCopyAckTest {
    private static final class Host implements GraphEditor.Host {
        final NodeGraph graph = new NodeGraph();
        final List<GraphOp> sent = new ArrayList<>();
        final GraphEditor ed = new GraphEditor(this, null);

        @Override public NodeGraph getGraph() { return graph; }
        @Override public GraphEditor getEditor() { return ed; }
        @Override public void saveGraph() {}
        @Override public void toggleRunning(boolean start) {}
        @Override public boolean isRunning() { return false; }
        @Override public Screen asScreen() { return null; }
        @Override public void sendOp(GraphOp op) { sent.add(op); }

        GraphNode copyInside(float value) {
            var owner = graph.addNode(NodeType.ENCAPSULATION, 0, 0);
            ed.enterSubGraph(owner);
            var source = owner.subGraph.addNode(NodeType.CONST, 0, 0);
            source.params[0] = value;
            ed.selectedNodes.add(source);
            assertTrue(ed.sel.duplicateSelection());
            assertEquals(2, ed.selectedNode.id);
            ed.exitSubGraph();
            return owner;
        }
    }

    @Test
    void sameLocalIdInTwoSubgraphsFlushesOnlyItsOwnCopy() {
        var host = new Host();
        var a = host.copyInside(11);
        var b = host.copyInside(22);
        var first = host.sent.getFirst();
        host.handleAck(new GraphEditAckPacket(host.getBlockPos(), first.tempId(), 7, 1));
        assertNotNull(a.subGraph.findNode(7));
        assertNotNull(b.subGraph.findNode(2));
        var params = host.sent.stream().filter(op -> op.type() == OpType.SET_PARAM).toList();
        assertEquals(1, params.size());
        assertEquals(a.id, params.getFirst().ownerNodeId());
        assertEquals(7, params.getFirst().targetNodeId());
        assertEquals(11f, params.getFirst().paramValue());
        assertEquals(1, host.ed.sel.pendingCopyGroups.size());
        host.ed.onAddNodeRejected(host.sent.get(1).tempId());
        assertTrue(host.ed.sel.pendingCopyGroups.isEmpty());
    }

    @Test
    void pendingCopyFollowsRenumberedOwner() {
        var host = new Host();
        var owner = host.copyInside(33);
        int oldId = owner.id;
        host.graph.remapNodeId(oldId, 9);
        host.ed.sel.onNodeAssigned(-1, oldId, 9);
        owner.subGraph.remapNodeId(2, 8);
        host.ed.sel.onNodeAssigned(9, 2, 8);
        assertTrue(host.ed.sel.pendingCopyGroups.isEmpty());
        assertTrue(host.sent.stream().anyMatch(op -> op.type() == OpType.SET_PARAM
            && op.ownerNodeId() == 9 && op.targetNodeId() == 8 && op.paramValue() == 33f));
    }

    @Test
    void customNodeCopyAndRedoKeepTheTypeId() {
        var host = new Host();
        var source = host.graph.addNode(NodeType.CUSTOM, "test:sample", 0, 0);
        host.ed.selectedNodes.add(source);
        assertTrue(host.ed.sel.duplicateSelection());
        var request = host.sent.getFirst();
        assertEquals(source.customId, request.customNodeId());
        host.handleAck(new GraphEditAckPacket(host.getBlockPos(), request.tempId(), 7, 1));
        host.ed.history.opUndo();
        host.ed.history.opRedo();
        assertEquals(source.customId, host.graph.findNode(7).customId);
        assertEquals(source.customId, host.sent.getLast().customNodeId());
    }

    @Test
    void copiedPortsAndTheirWireReachAnEmptyServerSubGraph() {
        var host = new Host();
        var source = host.graph.addNode(NodeType.ENCAPSULATION, 0, 0);
        source.subGraph = new NodeGraph();
        var input = source.subGraph.addNode(NodeType.ENCAP_INPUT, 0, 0);
        var output = source.subGraph.addNode(NodeType.ENCAP_OUTPUT, 100, 0);
        assertTrue(source.subGraph.addConnection(input.id, 0, output.id, 0));
        host.ed.selectedNodes.add(source);
        assertTrue(host.ed.sel.duplicateSelection());
        host.handleAck(new GraphEditAckPacket(host.getBlockPos(), host.sent.getFirst().tempId(), 7, 1));
        var serverSub = new NodeGraph();
        for (var op : host.sent) {
            if (op.ownerNodeId() != 7) continue;
            assertNull(NodeAdmission.violation(op, BlockNodeAllowances.BLUEPRINT, java.util.Set.of(), serverSub));
            OpExecutor.apply(serverSub, op);
        }
        assertEquals(2, serverSub.nodes.size());
        assertEquals(NodeType.ENCAP_INPUT, serverSub.findNode(serverSub.connections.getFirst().fromId).type);
        assertEquals(NodeType.ENCAP_OUTPUT, serverSub.findNode(serverSub.connections.getFirst().toId).type);
    }

    @Test
    void copiedEncapsulationSendsItsContentsToTheAssignedId() {
        var host = new Host();
        var source = host.graph.addNode(NodeType.ENCAPSULATION, 0, 0);
        source.subGraph = new NodeGraph();
        source.subGraph.addNode(NodeType.CONST, 0, 0).params[0] = 44;
        host.ed.selectedNodes.add(source);
        assertTrue(host.ed.sel.duplicateSelection());
        host.handleAck(new GraphEditAckPacket(host.getBlockPos(), host.sent.getFirst().tempId(), 7, 1));
        assertTrue(host.sent.stream().anyMatch(op -> op.type() == OpType.SET_PARAM
            && op.ownerNodeId() == 7 && op.targetNodeId() == 1 && op.paramValue() == 44f));
    }
}
