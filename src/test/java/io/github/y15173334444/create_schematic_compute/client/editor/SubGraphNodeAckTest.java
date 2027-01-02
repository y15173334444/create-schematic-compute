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
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 经节点库拖放与真实回执入口复现主子图撞号。
 *  Exercise colliding graph-local IDs through the library drop and ACK entry points. */
class SubGraphNodeAckTest implements GraphEditor.Host {
    private final NodeGraph root = new NodeGraph();
    private final List<GraphOp> sent = new ArrayList<>();
    private final Screen screen = new Screen(Component.literal("test")) {
        @Override public void render(GuiGraphics g, int mx, int my, float pt) {}
    };
    private final GraphEditor editor = new GraphEditor(this, screen);

    @Override public NodeGraph getGraph() { return root; }
    @Override public GraphEditor getEditor() { return editor; }
    @Override public Screen asScreen() { return screen; }
    @Override public BlockPos getBlockPos() { return null; }
    @Override public void sendOp(GraphOp op) { sent.add(op); }
    @Override public void saveGraph() {}
    @Override public void toggleRunning(boolean start) {}
    @Override public boolean isRunning() { return false; }

    private GraphNode drop(NodeType type) {
        assertTrue(editor.addNodeFromLibraryAt(type, null, 10, 20, 0.6f, 0, 0));
        return editor.getGraph().nodes.getLast();
    }

    private void acknowledge(GraphOp request, int assigned) {
        handleAck(new GraphEditAckPacket(BlockPos.ZERO, request.tempId(), assigned, 1));
    }

    @Test
    void bothBlueprintPortsSurviveServerRepliesAndReload() {
        var parent = root.addNode(NodeType.ENCAPSULATION, 0, 0);
        var server = new NodeGraph();
        var owner = server.addNode(NodeType.ENCAPSULATION, 0, 0);
        owner.subGraph = new NodeGraph();
        owner.subGraph.nextNodeId = 7;
        var census = NodeAdmission.census(server);
        editor.setNodeFilter(BlockNodeAllowances.BLUEPRINT::allows);
        editor.enterSubGraph(parent);
        // 宿主 resize 后会再次设置名单。 / Hosts reapply the roster on resize.
        editor.setNodeFilter(BlockNodeAllowances.BLUEPRINT::allows);
        assertFalse(editor.nodeFilter.test(NodeType.ENCAPSULATION));
        assertFalse(editor.nodeFilter.test(NodeType.REDSTONE_IN));
        assertFalse(editor.nodeFilter.test(NodeType.BUS_IN));
        assertTrue(editor.nodeFilter.test(NodeType.ADD));
        for (var type : List.of(NodeType.ENCAP_INPUT, NodeType.ENCAP_OUTPUT)) {
            assertTrue(editor.nodeFilter.test(type));
            drop(type);
            var request = sent.getLast();
            assertEquals(owner.id, request.ownerNodeId());
            var refusal = NodeAdmission.violation(request, BlockNodeAllowances.BLUEPRINT, census, owner.subGraph);
            if (refusal != null) editor.onRemoteOp(GraphOp.reject(request, getPlayerUUID()));
            else acknowledge(request, OpExecutor.apply(owner.subGraph, request).id);
        }
        editor.exitSubGraph();
        assertEquals(2, parent.subGraph.nodes.size(), "both ports must survive the server replies");
        assertEquals(1, parent.inputs());
        assertEquals(1, parent.outputs());
        var restored = NodeGraph.load(server.save(null), null).findNode(owner.id);
        assertEquals(parent.inputPinId(0), restored.inputPinId(0));
        assertEquals(parent.outputPinId(0), restored.outputPinId(0));
    }

    @Test
    void childWithParentsIdDoesNotReplaceTheOpenEncapsulation() {
        var parent = root.addNode(NodeType.ENCAPSULATION, 0, 0);
        editor.enterSubGraph(parent);
        var child = drop(NodeType.CONST);
        assertEquals(parent.id, child.id);
        var request = sent.getFirst();
        editor.sendOp(GraphOp.setParam(BlockPos.ZERO, parent.id, child.id, 0, 42, getPlayerUUID()));
        assertEquals(1, sent.size());

        var serverSub = new NodeGraph();
        serverSub.nextNodeId = 7;
        var assigned = OpExecutor.apply(serverSub, request);
        acknowledge(request, assigned.id);

        assertSame(parent.subGraph, editor.getGraph(), "the next frame needs a non-null graph");
        assertSame(parent, editor.getEncapsulationParent());
        assertSame(child, parent.subGraph.findNode(7));
        assertEquals(1, editor.ownerNodeId());
        assertEquals(2, sent.size());
        var edit = sent.getLast();
        assertEquals(parent.id, edit.ownerNodeId());
        assertEquals(7, edit.targetNodeId());
        OpExecutor.apply(serverSub, edit);
        assertEquals(42f, assigned.params[0]);
    }

    @Test
    void delayedAckAfterLeavingTheSubgraphDoesNotRenumberTheRoot() {
        var parent = root.addNode(NodeType.ENCAPSULATION, 0, 0);
        editor.enterSubGraph(parent);
        var child = drop(NodeType.DEBUG_PROBE);
        editor.exitSubGraph();
        editor.expandedNodeIds.add(parent.id);
        acknowledge(sent.getFirst(), 7);
        assertSame(parent, root.findNode(1));
        assertSame(child, parent.subGraph.findNode(7));
        assertTrue(editor.expandedNodeIds.contains(1));
        assertTrue(editor.selectedNodes.isEmpty());
    }

    @Test
    void simultaneousAddsInDifferentSubgraphsAreUnambiguous() {
        var a = root.addNode(NodeType.ENCAPSULATION, 0, 0);
        var b = root.addNode(NodeType.ENCAPSULATION, 0, 0);
        editor.enterSubGraph(a);
        var first = drop(NodeType.CONST);
        editor.exitSubGraph();
        editor.enterSubGraph(b);
        var second = drop(NodeType.CONST);
        assertEquals(first.id, second.id);
        assertNotEquals(sent.get(0).tempId(), sent.get(1).tempId());
        acknowledge(sent.get(1), 6);
        acknowledge(sent.get(0), 8);
        assertSame(first, a.subGraph.findNode(8));
        assertSame(second, b.subGraph.findNode(6));
        assertSame(b, editor.getEncapsulationParent());
    }

    @Test
    void undoFromRootKeepsTheParentAndRemovesOnlyTheChild() {
        var parent = root.addNode(NodeType.ENCAPSULATION, 0, 0);
        editor.enterSubGraph(parent);
        var child = drop(NodeType.CONST);
        acknowledge(sent.getFirst(), parent.id);
        editor.exitSubGraph();
        editor.history.opUndo();
        assertSame(parent, root.findNode(parent.id));
        assertNull(parent.subGraph.findNode(child.id));
        assertEquals(parent.id, sent.getLast().ownerNodeId());
        editor.history.opRedo();
        assertSame(parent, root.findNode(parent.id));
        assertEquals(NodeType.CONST, parent.subGraph.findNode(child.id).type);
        assertEquals(OpType.ADD_NODE, sent.getLast().type());
        assertEquals(child.id, sent.getLast().targetNodeId());
    }

    @Test
    void redoingTheOwnerThenItsPortRestoresTheAssignedIdAndLeavesTheNextIdFree() {
        var parent = drop(NodeType.ENCAPSULATION);
        acknowledge(sent.getLast(), 8);
        editor.enterSubGraph(parent);
        drop(NodeType.ENCAP_INPUT);
        acknowledge(sent.getLast(), 2);
        editor.exitSubGraph();
        editor.history.opUndo();
        editor.history.opUndo();
        assertNull(root.findNode(8));

        editor.history.opRedo();
        editor.history.opRedo();
        var restored = root.findNode(8);
        assertEquals(1, restored.inputs());
        assertEquals(NodeType.ENCAP_INPUT, restored.subGraph.findNode(2).type);
        assertEquals(OpType.ADD_NODE, sent.getLast().type());
        assertEquals(8, sent.getLast().ownerNodeId());
        assertEquals(2, sent.getLast().targetNodeId());
        editor.enterSubGraph(restored);
        assertNotEquals(2, drop(NodeType.ENCAP_OUTPUT).id);
        assertEquals(1, restored.inputs());
    }

    @Test
    void redoAfterEarlyUndoUsesTheAssignedId() {
        var parent = root.addNode(NodeType.ENCAPSULATION, 0, 0);
        editor.enterSubGraph(parent);
        drop(NodeType.CONST);
        editor.history.opUndo();
        editor.exitSubGraph();
        acknowledge(sent.getFirst(), 7);
        assertEquals(OpType.REMOVE_NODE, sent.getLast().type());
        assertEquals(7, sent.getLast().targetNodeId());
        editor.history.opRedo();
        assertEquals(7, sent.getLast().targetNodeId());
        assertNotNull(parent.subGraph.findNode(7));
        assertTrue(parent.subGraph.nextNodeId > 7);
        assertSame(parent, root.findNode(1));
    }

    @Test
    void rejectedSecondDropReleasesItsSlotAndDiscardsOnlyItsOwnHistory() {
        var parent = root.addNode(NodeType.ENCAPSULATION, 0, 0);
        editor.enterSubGraph(parent);
        var first = drop(NodeType.CONST);
        var second = drop(NodeType.DEBUG_PROBE);
        editor.sendOp(GraphOp.setParam(BlockPos.ZERO, parent.id, first.id, 0, 12, getPlayerUUID()));
        editor.sendOp(GraphOp.addConn(BlockPos.ZERO, parent.id, first.id, 0, second.id, 0, getPlayerUUID()));
        acknowledge(sent.getFirst(), 2);
        editor.onRemoteOp(GraphOp.reject(sent.get(1), getPlayerUUID()));
        assertEquals(1, parent.subGraph.nodes.size());
        assertSame(first, parent.subGraph.findNode(2));
        assertEquals(3, sent.size());
        assertEquals(2, sent.getLast().targetNodeId());
        assertEquals(1, editor.history.undoDepth());
        assertSame(parent, editor.getEncapsulationParent());
    }

    @Test
    void rejectionAfterParentDeletionReleasesTheRequest() {
        var parent = root.addNode(NodeType.ENCAPSULATION, 0, 0);
        editor.enterSubGraph(parent);
        drop(NodeType.CONST);
        var request = sent.getFirst();
        editor.onRemoteOp(new GraphOp(OpType.REMOVE_NODE, BlockPos.ZERO, -1, parent.id, getPlayerUUID()));
        editor.onRemoteOp(GraphOp.reject(request, getPlayerUUID()));
        assertFalse(editor.isInSubGraph());
        assertEquals(0, editor.history.undoDepth());
        var other = root.addNode(NodeType.ENCAPSULATION, 0, 0);
        editor.enterSubGraph(other);
        drop(NodeType.CONST);
        assertEquals(request.tempId(), sent.getLast().tempId());
    }

    @Test
    void twoFastDropsDoNotOverwriteTheSecondPlaceholder() {
        var parent = root.addNode(NodeType.ENCAPSULATION, 0, 0);
        editor.enterSubGraph(parent);
        var first = drop(NodeType.CONST);
        var second = drop(NodeType.DEBUG_PROBE);
        editor.sendOp(GraphOp.setParam(BlockPos.ZERO, parent.id, first.id, 0, 12, getPlayerUUID()));
        editor.sendOp(GraphOp.addConn(BlockPos.ZERO, parent.id, first.id, 0, second.id, 0, getPlayerUUID()));
        acknowledge(sent.get(0), 2);
        acknowledge(sent.get(1), 3);
        assertSame(first, parent.subGraph.findNode(2));
        assertSame(second, parent.subGraph.findNode(3));
        assertEquals(4, sent.size());
        assertEquals(2, sent.get(2).targetNodeId());
        assertEquals(2, sent.get(3).fromId());
        assertEquals(3, sent.get(3).toId());
    }

    @Test
    void parentMustBeAssignedBeforeChildAddAndEdit() {
        var parent = drop(NodeType.ENCAPSULATION);
        editor.enterSubGraph(parent);
        var child = drop(NodeType.CONST);
        editor.sendOp(GraphOp.setParam(BlockPos.ZERO, parent.id, child.id, 0, 3, getPlayerUUID()));
        assertEquals(1, sent.size());
        acknowledge(sent.getFirst(), 9);
        assertEquals(2, sent.size());
        var addChild = sent.getLast();
        assertEquals(OpType.ADD_NODE_REQUEST, addChild.type());
        assertEquals(9, addChild.ownerNodeId());
        acknowledge(addChild, 5);
        assertSame(parent, root.findNode(9));
        assertSame(child, parent.subGraph.findNode(5));
        assertEquals(3, sent.size());
        assertEquals(9, sent.getLast().ownerNodeId());
        assertEquals(5, sent.getLast().targetNodeId());
    }
}
