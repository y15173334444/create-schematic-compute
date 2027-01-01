package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.editor.TutorialReconnect.Device;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.GraphOp;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.network.GraphPresencePacket;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static io.github.y15173334444.create_schematic_compute.client.editor.AddFixture.ADD;
import static org.junit.jupiter.api.Assertions.*;

/** 两次连接各自创建编辑器，只有视图可以跨越断线。
 *  Each connection owns a fresh editor. Only the view survives a disconnect. */
class TutorialReconnectTest {
    private static final BlockPos POS = new BlockPos(7, 64, -3);
    private static final UUID PLAYER = new UUID(1, 2), INSTANCE = new UUID(3, 4);
    private static final String SERVER = "test.example:25565";

    private static GlobalPos position(String dimension, BlockPos pos) {
        return GlobalPos.of(ResourceKey.create(Registries.DIMENSION,
            ResourceLocation.fromNamespaceAndPath("csc_test", dimension)), pos);
    }

    private static Device device() {
        return new Device(SERVER, PLAYER, position("world", POS), INSTANCE);
    }

    private static final class Session extends AbstractGraphScreen {
        NodeGraph graph = new NodeGraph();
        int sent;
        final EditStateView ledger = new EditStateView() {
            int pending;
            @Override public BlockPos getBlockPos() { return POS; }
            @Override public int getPendingLocalOps() { return pending; }
            @Override public void setPendingLocalOps(int value) { pending = value; }
        };

        Session() {
            super(Component.empty(), POS);
            width = 640;
            height = 360;
        }

        @Override protected EditStateView getBE() { return ledger; }
        @Override protected boolean isBlockEntityValid() { return true; }
        @Override public NodeGraph getGraph() { return graph; }
        @Override public UUID getPlayerUUID() { return PLAYER; }
        @Override public boolean usesTempView() { return false; }
        @Override public boolean isRunning() { return true; }
        @Override public void toggleRunning(boolean start) { fail("unexpected run toggle"); }
        @Override public void saveGraph() { fail("unexpected graph save"); }
        @Override public void sendOp(GraphOp op) {
            sent++;
            ledger.setPendingLocalOps(ledger.getPendingLocalOps() + 1);
        }

        Session reload() {
            var next = new Session();
            next.graph = NodeGraph.load(graph.save(null), null);
            return next;
        }
    }

    private static void assertCamera(GraphEditor editor, float x, float y, float zoom) {
        assertEquals(x, editor.camX);
        assertEquals(y, editor.camY);
        assertEquals(zoom, editor.zoom);
    }

    @Test
    void rootRestoresNavigationAndOnlyStillValidSelectionsOnTheNewGraph() {
        var old = new Session();
        var ed = old.editor;
        var primary = old.graph.addNode(NodeType.CONST, 0, 0);
        var kept = old.graph.addNode(NodeType.ADD, 10, 20);
        var deleted = old.graph.addNode(NodeType.MUL, 30, 40);
        var replaced = old.graph.addNode(NodeType.ADD, 50, 60);
        ed.selectedNode = primary;
        ed.selectedNodes.addAll(List.of(primary, kept, deleted, replaced));
        ed.viewBookmarks.restoreCamera(-23, 44, 1.25f);
        var navigation = new GraphSidebar.Navigation(GraphSidebar.Section.NODES, 0, true);
        ed.sidebar.restoreNavigation(navigation);
        var menu = new CompoundTag();
        menu.putString("query", "e");
        menu.putInt("scroll", 37);
        menu.putBoolean("columns", true);
        menu.putIntArray("categories", new int[]{0, 2});
        ed.renderer.addMenu.applyPanel(menu);
        old.tutorial.open(false, ADD);
        var view = TutorialReconnect.capture(ed);
        old.removed();

        // 离线期间协作者改值、删点并替换了一个同号节点。
        // A peer edited a value, deleted a node and reused another ID for a different type.
        var next = old.reload();
        var live = next.graph.findNode(primary.id);
        live.params[0] = 82;
        next.graph.removeNode(deleted.id);
        next.graph.removeNode(replaced.id);
        next.graph.adoptNode(new GraphNode(replaced.id, NodeType.SUB, 50, 60));
        view.restore(next.editor);

        assertFalse(next.tutorial.active());
        assertCamera(next.editor, -23, 44, 1.25f);
        assertSame(live, next.editor.selectedNode);
        assertEquals(Set.of(live, next.graph.findNode(kept.id)), next.editor.selectedNodes);
        assertEquals(82f, live.params[0]);
        assertNull(next.graph.findNode(deleted.id));
        assertEquals(NodeType.SUB, next.graph.findNode(replaced.id).type);
        assertEquals(navigation, next.editor.sidebar.navigation());
        var restored = new CompoundTag();
        next.editor.renderer.addMenu.capturePanel(restored);
        assertEquals("e", restored.getString("query"));
        assertEquals(37, restored.getInt("scroll"));
        assertTrue(restored.getBoolean("columns"));
        assertArrayEquals(new int[]{0, 2}, restored.getIntArray("categories"));
        assertEquals(0, old.sent);
        assertEquals(0, next.sent);
    }

    private static Session insideChild() {
        var old = new Session();
        var rootNode = old.graph.addNode(NodeType.CONST, 0, 0);
        old.editor.viewBookmarks.restoreCamera(77, -18, 0.75f);
        old.editor.enterSubGraph(old.graph.addNode(NodeType.ENCAPSULATION, 30, 20));
        var child = old.editor.getGraph().addNode(NodeType.CONST, 10, 5);
        assertEquals(rootNode.id, child.id);
        old.editor.viewBookmarks.restoreCamera(-12, 53, 1.5f);
        old.editor.selectedNode = child;
        old.editor.selectedNodes.add(child);
        return old;
    }

    @Test
    void subgraphRestoresItsOwnSelectionAndTheBackButtonCamera() {
        var old = insideChild();
        var next = old.reload();
        var owner = next.graph.findNode(old.editor.ownerNodeId());
        var child = owner.subGraph.findNode(old.editor.selectedNode.id);
        TutorialReconnect.capture(old.editor).restore(next.editor);

        assertSame(owner, next.editor.getEncapsulationParent());
        assertSame(child, next.editor.selectedNode);
        assertEquals(Set.of(child), next.editor.selectedNodes);
        assertCamera(next.editor, -12, 53, 1.5f);
        next.editor.exitSubGraph();
        assertSame(next.graph, next.editor.getGraph());
        assertCamera(next.editor, 77, -18, 0.75f);
        assertEquals(0, next.sent);
    }

    @Test
    void missingParentReturnsToRootWithoutSelectingTheNamesake() {
        var old = insideChild();
        var next = old.reload();
        next.graph.removeNode(old.editor.ownerNodeId());
        TutorialReconnect.capture(old.editor).restore(next.editor);

        assertSame(next.graph, next.editor.getGraph());
        assertCamera(next.editor, 77, -18, 0.75f);
        assertNull(next.editor.selectedNode);
        assertTrue(next.editor.selectedNodes.isEmpty());
        assertEquals(0, next.sent);
    }

    @Test
    void pendingAddsHistoryAndRemoteLocksStayInTheOldSession() {
        var old = new Session();
        var ed = old.editor;
        assertTrue(ed.addNodeFromLibraryAt(NodeType.CONST, null, 50, 60, 0.6f, 0, 0));
        var temporary = old.graph.nodes.getFirst();
        ed.selectedNode = temporary;
        ed.selectedNodes.add(temporary);
        ed.sendOp(GraphOp.setParam(POS, -1, temporary.id, 0, 41, PLAYER));
        ed.storeRemotePresence(GraphPresencePacket.subEditor(POS, new UUID(5, 6), "Peer", -1, 1, 0, 0));
        assertTrue(ed.awaitingNodeId(-1, temporary.id));
        assertTrue(ed.hasUnsentEdits());
        assertEquals(1, ed.history.undoDepth());
        assertEquals(1, old.ledger.getPendingLocalOps());
        assertFalse(ed.getRemotePresences().isEmpty());

        // 临时编号可能恰好由服务端分配给另一个同类型节点。
        // The server may have assigned the temporary ID to another node of the same type.
        var next = new Session();
        var other = next.graph.addNode(NodeType.CONST, 0, 0);
        assertEquals(temporary.id, other.id);
        other.params[0] = 97;
        TutorialReconnect.capture(ed).restore(next.editor);
        assertNull(next.editor.selectedNode);
        assertTrue(next.editor.selectedNodes.isEmpty());
        assertEquals(0, next.editor.history.undoDepth());
        assertFalse(next.editor.awaitingNodeId(-1, other.id));
        assertFalse(next.editor.hasUnsentEdits());
        assertEquals(0, next.ledger.getPendingLocalOps());
        assertTrue(next.editor.getRemotePresences().isEmpty());
        next.editor.history.opUndo();
        next.editor.history.opRedo();
        assertSame(other, next.graph.findNode(other.id));
        assertEquals(97f, other.params[0]);
        assertEquals(1, old.sent);
        assertEquals(0, next.sent);
    }

    @Test
    void unconfirmedParentCannotReopenAnUnrelatedSubgraphWithTheSameId() {
        var old = new Session();
        old.editor.viewBookmarks.restoreCamera(21, 43, 0.75f);
        assertTrue(old.editor.addNodeFromLibraryAt(NodeType.ENCAPSULATION, null, 50, 60, 0.6f, 0, 0));
        var temporary = old.graph.nodes.getFirst();
        assertTrue(old.editor.awaitingNodeId(-1, temporary.id));
        old.editor.enterSubGraph(temporary);
        old.editor.viewBookmarks.restoreCamera(-39, 74, 1.25f);

        var next = new Session();
        var unrelated = next.graph.addNode(NodeType.ENCAPSULATION, 0, 0);
        assertEquals(temporary.id, unrelated.id);
        unrelated.subGraph = new NodeGraph();
        unrelated.subGraph.addNode(NodeType.CONST, 0, 0);
        TutorialReconnect.capture(old.editor).restore(next.editor);
        assertSame(next.graph, next.editor.getGraph());
        assertCamera(next.editor, 21, 43, 0.75f);
        assertEquals(0, next.sent);
    }

    @Test
    void pendingViewIsConsumedOnceAndYieldsToNewInput() {
        var pending = new TutorialReconnect.Pending();
        var old = new Session();
        var next = new Session();
        old.editor.viewBookmarks.restoreCamera(98, 5, 1.25f);
        pending.save(device(), old.editor);
        assertTrue(pending.restore(device(), next.editor, false));
        assertCamera(next.editor, 98, 5, 1.25f);
        next.editor.viewBookmarks.restoreCamera(10, 20, 1);
        assertFalse(pending.restore(device(), next.editor, false));
        assertCamera(next.editor, 10, 20, 1);

        pending.save(device(), old.editor);
        assertFalse(pending.restore(device(), next.editor, true));
        assertFalse(pending.restore(device(), next.editor, false));
        assertCamera(next.editor, 10, 20, 1);
        assertEquals(0, next.sent);
    }

    @Test
    void pendingViewIsBoundToServerPlayerDimensionPositionAndDevice() {
        var old = new Session();
        old.editor.viewBookmarks.restoreCamera(98, 5, 1.25f);
        var here = position("world", POS);
        for (var other : List.of(
                new Device("test.example:25566", PLAYER, here, INSTANCE),
                new Device(SERVER, new UUID(8, 9), here, INSTANCE),
                new Device(SERVER, PLAYER, position("elsewhere", POS), INSTANCE),
                new Device(SERVER, PLAYER, position("world", POS.above()), INSTANCE),
                new Device(SERVER, PLAYER, here, new UUID(10, 11)))) {
            var pending = new TutorialReconnect.Pending();
            var next = new Session();
            pending.save(device(), old.editor);
            assertFalse(pending.restore(other, next.editor, false), other.toString());
            assertCamera(next.editor, 0, 0, 1);
            assertEquals(0, next.sent);
        }
    }
}
