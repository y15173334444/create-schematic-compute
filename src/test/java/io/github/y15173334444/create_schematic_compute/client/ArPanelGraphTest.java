package io.github.y15173334444.create_schematic_compute.client;

import io.github.y15173334444.create_schematic_compute.client.editor.EditStateView;
import io.github.y15173334444.create_schematic_compute.client.editor.GraphEditor;
import io.github.y15173334444.create_schematic_compute.graph.EvalSnapshot;
import io.github.y15173334444.create_schematic_compute.graph.GraphOp;
import io.github.y15173334444.create_schematic_compute.graph.NodeAllowance;
import io.github.y15173334444.create_schematic_compute.graph.NodeCategory;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.OpType;
import io.github.y15173334444.create_schematic_compute.network.ArPanelGraphPacket;
import io.github.y15173334444.create_schematic_compute.network.ArPanelGraphSnapshot;
import io.github.y15173334444.create_schematic_compute.network.BlobDataPacket;
import io.github.y15173334444.create_schematic_compute.network.BlobType;
import io.github.y15173334444.create_schematic_compute.network.GraphEditAckPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** 不需要客户端方块实体的真实编辑器和远程图。 / Real editor and panel graph without a client BE. */
class ArPanelGraphTest {
    private static ArPanelGraphSnapshot snapshot() {
        var root = new NodeGraph();
        var enclosure = root.addNode(NodeType.ENCAPSULATION, 0, 0);
        enclosure.subGraph = new NodeGraph();
        enclosure.subGraph.addNode(NodeType.T_FLIPFLOP, 0, 0);
        var allowance = NodeAllowance.of("csc:blueprint", Set.of(NodeCategory.VALUES));
        return new ArPanelGraphSnapshot(root, true, "csc:blueprint", allowance,
            Map.of(10, true), Map.of(1, Map.of(1, true)));
    }

    @Test
    void onlyExactOpeningCanReplaceOrInvalidateEditor() {
        var uuid = UUID.randomUUID();
        var dim = ResourceLocation.fromNamespaceAndPath("minecraft", "overworld");
        var pos = new BlockPos(301, 64, 10);
        var chunk = new BlobDataPacket(pos, 32, BlobType.RAW_BYTES, 17, 0, 1, new byte[0]);
        var reply = new ArPanelGraphPacket(dim, uuid, 19, chunk);
        assertTrue(ArPanelGraph.matchesOpening(reply, 19, 17, uuid, pos));
        assertFalse(ArPanelGraph.matchesOpening(reply, 20, 17, uuid, pos));
        assertFalse(ArPanelGraph.matchesOpening(reply, 19, 18, uuid, pos));
        assertFalse(ArPanelGraph.matchesOpening(reply, 19, 17, UUID.randomUUID(), pos));
        assertFalse(ArPanelGraph.matchesOpening(reply, 19, 17, uuid, pos.above()));
        var spectator = new ArPanelGraphPacket(dim, uuid, 0, chunk);
        assertFalse(ArPanelGraph.matchesOpening(spectator, 0, 17, uuid, pos));
        assertFalse(ArPanelGraph.matchesOpening(spectator, 19, 17, uuid, pos));
    }

    @Test
    void earlySnapshotRetainedOnlyUntilEntityArrivesOrDeadline() {
        var view = new ArPanelGraph(BlockPos.ZERO);
        var a = UUID.randomUUID();
        view.track(1, a, false, 3000);
        assertFalse(view.prune(2999, id -> null));
        assertFalse(view.prune(3000, id -> a));
        assertTrue(view.prune(3001, id -> null));
        view.track(1, a, false, 5000);
        assertTrue(view.prune(5000, id -> null));
        view.track(1, a, false, 6000);
        assertTrue(view.prune(5001, id -> UUID.randomUUID()), "recycled entity id");
    }

    @Test
    void duplicatePanelKeepsViewUntilLastTrackerLeaves() {
        var view = new ArPanelGraph(BlockPos.ZERO);
        var a = UUID.randomUUID();
        var b = UUID.randomUUID();
        view.track(1, a, true, 3000);
        view.track(2, b, true, 3000);
        assertFalse(view.prune(1, id -> id == 1 ? null : b));
        assertFalse(view.tracks(1, a));
        assertFalse(view.tracks(2, a));
        assertTrue(view.tracks(2, b));
        assertTrue(view.prune(2, id -> null));
    }

    @Test
    void rejectedOrDelayedReplacementNeverOverwritesLocalWork() {
        var view = new ArPanelGraph(BlockPos.ZERO);
        assertNull(view.getNodeGraph(), "no fabricated empty graph");
        var first = snapshot();
        assertTrue(view.install(first, false));
        view.setPendingLocalOps(1);
        assertFalse(view.install(snapshot(), false));
        view.setPendingLocalOps(0);
        assertFalse(view.install(snapshot(), true));
        assertSame(first.graph(), view.getNodeGraph());
        assertTrue(view.isRunning());
        assertSame(first.allowance(), view.nodeAllowance());
        assertTrue(view.getFlipflopStates().get(10));
        assertTrue(view.peekSubStateFlipflops(1).get(1));
        view.syncFlipflops(Map.of(), Map.of());
        assertTrue(view.getFlipflopStates().isEmpty());
        assertTrue(view.peekSubStateFlipflops(1).isEmpty());
        var eval = new EvalSnapshot(Map.of(1, new float[]{3f}), Map.of(), Map.of(), Map.of(), Map.of());
        view.syncEval(eval);
        assertEquals(3f, view.getCachedEvalSnapshot().get(1, 0));
        view.setRunning(false);
        assertSame(EvalSnapshot.EMPTY, view.getCachedEvalSnapshot());
        var fresh = snapshot();
        assertTrue(view.install(fresh, false));
        assertSame(fresh.graph(), view.getNodeGraph());
    }

    private static final class Host implements GraphEditor.Host {
        final ArPanelGraph view = new ArPanelGraph(BlockPos.ZERO);
        final GraphEditor editor = new GraphEditor(this, null);
        @Override public GraphEditor getEditor() { return editor; }
        @Override public EditStateView editState() { return view; }
        @Override public NodeGraph getGraph() { return view.getNodeGraph(); }
        @Override public void saveGraph() {}
        @Override public void toggleRunning(boolean start) {}
        @Override public boolean isRunning() { return view.isRunning(); }
        @Override public net.minecraft.client.gui.screens.Screen asScreen() { return null; }
    }

    @Test
    void editorRebindsScopeAfterImportAndReleasesRejectedOpAfterParentRemoval() {
        Host host = new Host();
        host.view.install(snapshot(), false);
        var oldParent = host.getGraph().findNode(1);
        host.editor.enterSubGraph(oldParent);
        host.view.install(snapshot(), false);
        host.onGraphReplaced();
        var fresh = host.getGraph().findNode(1);
        assertSame(fresh, host.editor.getEncapsulationParent());
        assertNotSame(oldParent, fresh);
        var op = GraphOp.toggleCurState(BlockPos.ZERO, 1, 1, UUID.randomUUID());
        host.editor.onRemoteOp(op);
        assertEquals(1f, fresh.subGraph.findNode(1).params[1]);
        assertEquals(0f, oldParent.subGraph.findNode(1).params[1]);
        host.editor.onRemoteOp(new GraphOp(OpType.REMOVE_NODE, BlockPos.ZERO, 1, 1, UUID.randomUUID()));
        assertSame(fresh, host.editor.getEncapsulationParent(), "child and parent ids collide");
        host.view.setPendingLocalOps(1);
        host.getGraph().removeNode(1);
        host.onGraphReplaced();
        assertFalse(host.editor.isInSubGraph());
        host.editor.onRemoteOp(GraphOp.reject(op, UUID.randomUUID()));
        assertEquals(0, host.view.getPendingLocalOps());
    }

    @Test
    void lateAckAfterExitingSubGraphDoesNotRenumberMainGraph() {
        Host host = new Host();
        host.view.install(snapshot(), false);
        var parent = host.getGraph().findNode(1);
        host.editor.enterSubGraph(parent);
        var child = host.editor.getGraph().findNode(1);
        host.editor.sendOp(GraphOp.addNodeRequest(BlockPos.ZERO, parent.id, child.id,
            child.type, 0, 0, UUID.randomUUID()));
        host.editor.exitSubGraph();
        host.handleAck(new GraphEditAckPacket(BlockPos.ZERO, 1, 9, 1L));
        assertSame(parent, host.getGraph().findNode(1));
        assertSame(child, parent.subGraph.findNode(9));
        assertNull(parent.subGraph.findNode(1));
    }
}
