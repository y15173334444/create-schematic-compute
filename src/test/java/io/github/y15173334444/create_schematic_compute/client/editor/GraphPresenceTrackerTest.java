package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.GraphOp;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.network.GraphDragStreamPacket;
import io.github.y15173334444.create_schematic_compute.network.GraphPresencePacket;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** 假钟驱动普通图与显示布局的临场采样和逐帧绘制。 / Drive both editor modes from a fake clock. */
class GraphPresenceTrackerTest {
    private static final long SECOND = 1_000_000_000L;
    private static final long STEP = SECOND / 24;
    private static final UUID PEER = new UUID(7, 13);

    private static final class Host implements GraphEditor.Host {
        final NodeGraph graph = new NodeGraph();
        final Screen screen = new Screen(Component.literal("test")) {};
        int mode, selected = -1, drag = -1;
        float x, y;
        @Override public NodeGraph getGraph() { return graph; }
        @Override public BlockPos getBlockPos() { return BlockPos.ZERO; }
        @Override public Screen asScreen() { return screen; }
        @Override public void saveGraph() { fail("presence must never persist a graph"); }
        @Override public void toggleRunning(boolean start) { fail("presence must not start evaluation"); }
        @Override public boolean isRunning() { return false; }
        @Override public UUID getPlayerUUID() { return PEER; }
        @Override public String getPlayerName() { return "guest"; }
        @Override public int getPresenceMode() { return mode; }
        @Override public float getPresenceCursorX() { return x; }
        @Override public float getPresenceCursorY() { return y; }
        @Override public int getPresenceSelectedNodeId() { return selected; }
        @Override public int getPresenceDraggedNodeId() { return drag; }
    }

    private final Host host = new Host();
    private final GraphEditor editor = new GraphEditor(host, host.screen);
    private long now;
    private final GraphPresenceTracker tracker = new GraphPresenceTracker(editor, () -> now);

    private static GraphPresencePacket peer(int mode, int owner, float x, float y) {
        return new GraphPresencePacket(BlockPos.ZERO, PEER, "guest", owner, x, y, -1, -1,
            -1, -1, 0, 0, null, (byte)mode, -1, false);
    }

    @Test
    void motionKeepsFractionalTimeBetweenFramesAndStallsNeverReplay() {
        for (int fps : new int[]{30, 60, 120, 144, 240}) {
            for (int mode : new int[]{0, 1}) {
                host.mode = mode;
                tracker.clearRemotePresences();
                int sent = 0;
                for (int i = 0; i < 5 * fps; i++) {
                    now = i * SECOND / fps;
                    editor.lastMouseX = host.x = i;
                    if (tracker.sample() != null) sent++;
                    assertNull(tracker.sample(), "multiple callbacks in one frame");
                }
                assertEquals(5 * 24, sent, "fps " + fps + ", mode " + mode);
                now += 3 * SECOND;
                assertNotNull(tracker.sample());
                assertNull(tracker.sample());
            }
        }
    }

    @Test
    void idleHeartbeatAndDiscreteStateDoNotWaitForMotion() {
        assertNotNull(tracker.sample());
        for (int i = 1; i < 120; i++) {
            now = i * SECOND / 120;
            assertNull(tracker.sample());
        }
        now = SECOND;
        assertNotNull(tracker.sample());
        var a = host.graph.addNode(NodeType.TEXT, 0, 0);
        var b = host.graph.addNode(NodeType.TEXT, 10, 10);
        editor.selectedNodes.add(a);
        assertArrayEquals(new int[]{a.id}, tracker.sample().selectedNodeIds());
        editor.selectedNodes.clear();
        editor.selectedNodes.add(b);
        assertArrayEquals(new int[]{b.id}, tracker.sample().selectedNodeIds());
        editor.selectedNode = b;
        editor.expandedNodeIds.add(b.id);
        assertEquals(b.id, tracker.sample().editingNodeId());
        editor.draggingWire = true;
        editor.wireFromNode = a.id;
        editor.wireFromPin = 1;
        editor.lastMouseX = 135.5;
        editor.lastMouseY = 63.75;
        var drag = tracker.sample();
        assertEquals(a.id, drag.wireFromNode());
        assertEquals(editor.s2cX(editor.lastMouseX), drag.wireEndX());
        assertEquals(drag.cursorX(), drag.wireEndX());
        assertEquals(drag.cursorY(), drag.wireEndY());
        editor.draggingWire = false;
        assertEquals(-1, tracker.sample().wireFromNode());
        host.mode = 1;
        host.selected = host.drag = a.id;
        var display = tracker.sample();
        assertNull(display.selectedNodeIds());
        assertEquals(-1, display.editingNodeId());
        assertEquals(a.id, display.displayDraggedNodeId());
        host.drag = -1;
        assertEquals(-1, tracker.sample().displayDraggedNodeId());
        assertNull(tracker.sample());
    }

    @Test
    void bothModesInterpolateInTheirOwnSpaceAndLandExactlyAtAnyFrameRate() {
        for (int mode : new int[]{0, 1}) {
            for (int fps : new int[]{60, 120, 240}) {
                tracker.clearRemotePresences();
                tracker.storeRemotePresence(peer(mode, -1, 10, 15));
                tracker.storeRemotePresence(peer(mode, -1, 110, 215));
                for (int frame = 0; frame * SECOND / fps < STEP; frame++) {
                    long dt = frame * SECOND / fps;
                    var point = tracker.position(PEER, now + dt);
                    assertEquals(10 + 100 * (dt / (float) STEP), point.x(), .0001f);
                    assertEquals(15 + 200 * (dt / (float) STEP), point.y(), .0001f);
                    assertEquals(point, tracker.position(PEER, now + dt));
                }
                assertEquals(new GraphPresenceTracker.Point(110, 215), tracker.position(PEER, now + STEP));
                assertEquals(tracker.position(PEER, now + STEP), tracker.position(PEER, now + SECOND));
            }
        }
    }

    @Test
    void duplicatePacketsDoNotRestartMotionAndRetargetingIsContinuous() {
        tracker.storeRemotePresence(peer(0, -1, -20, 0));
        tracker.storeRemotePresence(peer(0, -1, 20, 40));
        now += STEP / 2;
        tracker.storeRemotePresence(peer(0, -1, 20, 40));
        assertEquals(20, tracker.position(PEER, STEP).x());
        var previous = tracker.position(PEER, now);
        assertEquals(0, previous.x(), .001f);
        tracker.storeRemotePresence(peer(0, -1, 4, 32));
        assertEquals(previous, tracker.position(PEER, now));
        now += STEP;
        assertEquals(4, tracker.position(PEER, now).x());
        editor.zoom = 2;
        editor.camX = 8;
        assertEquals(24, editor.c2sX(tracker.position(PEER, now).x()));
    }

    @Test
    void locksApplyImmediatelyAndMotionNeverCrossesScopesOrSessions() {
        tracker.storeRemotePresence(peer(0, -1, 30, 5));
        tracker.storeRemotePresence(peer(0, 10, -50, 17));
        assertEquals(-50, tracker.position(PEER, now).x());
        tracker.storeRemotePresence(peer(1, 10, 125, 50));
        assertEquals(125, tracker.position(PEER, now).x());
        tracker.storeRemotePresence(peer(1, 10, -1, -1));
        tracker.storeRemotePresence(peer(1, 10, 220, 60));
        assertEquals(220, tracker.position(PEER, now).x());
        host.mode = 1;
        host.selected = 5;
        tracker.storeRemotePresence(tracker.sample());
        assertTrue(tracker.isDisplayNodeLocked(5));
        assertFalse(tracker.isNodeLockedByOther(5, -1));
        assertFalse(tracker.isNodeLocked(5, -1));
        host.selected = -1;
        tracker.storeRemotePresence(tracker.sample());
        assertFalse(tracker.isDisplayNodeLocked(5));
        tracker.storeRemotePresence(GraphPresencePacket.subEditor(BlockPos.ZERO, PEER, "", -1, 0, 0, 0));
        assertTrue(tracker.getRemotePresences().isEmpty());
        tracker.storeRemotePresence(peer(1, -1, 44, 40));
        assertEquals(44, tracker.position(PEER, now).x());
        now += 30 * SECOND;
        tracker.cleanupStalePresences();
        assertTrue(tracker.getRemotePresences().isEmpty());
    }

    @Test
    void releaseCommitsGeometryOnceAndLeavingDiscardsAllPreviews() {
        var graph = host.graph;
        var node = graph.addNode(NodeType.TEXT, 10, 20);
        var box = graph.addNode(NodeType.COMMENT, 0, 0);
        editor.storeRemoteDragOverlay(new GraphDragStreamPacket(BlockPos.ZERO, PEER, -1, List.of(
            GraphDragStreamPacket.Entry.pos(node.id, 30, 40),
            GraphDragStreamPacket.Entry.commentSize(box.id, 200, 120),
            GraphDragStreamPacket.Entry.displayLayout(node.id, .6f, .3f))));
        editor.dragStream.beginFrame(graph, -1);
        editor.dragStream.endFrame(graph);
        assertEquals(10f, node.x);
        editor.onRemoteOp(GraphOp.moveNode(BlockPos.ZERO, -1, node.id, 55, 65, PEER));
        editor.onRemoteOp(GraphOp.setCommentSize(BlockPos.ZERO, -1, box.id, 230, 110, PEER));
        editor.onRemoteOp(GraphOp.setDisplayLayout(BlockPos.ZERO, -1, node.id, .8f, .1f, 2, 45, 1, PEER));
        assertEquals(1f, node.remoteLerpT, "no second move animation");
        assertEquals(1f, node.layoutLerpT, "no second layout animation");
        assertEquals(3, editor.dragStream.overlayCount());
        tracker.storeRemotePresence(GraphPresencePacket.subEditor(BlockPos.ZERO, PEER, "", -1, 0, 0, 0));
        assertEquals(0, editor.dragStream.overlayCount());
        assertEquals(55, node.x);
        assertEquals(65, node.y);
        assertEquals(230, box.commentWidth);
        assertEquals(110, box.commentHeight);
        assertEquals(.8f, node.layoutX);
        assertEquals(.1f, node.layoutY);
        assertEquals(2, node.displayScale);
        assertEquals(45, node.displayRotation);
    }

    @Test
    void isolatedMovesUseRealTimeAndNewOpsCancelUnfinishedAnimations() {
        var graph = host.graph;
        var node = graph.addNode(NodeType.TEXT, 0, 0);
        editor.onRemoteOp(GraphOp.moveNode(BlockPos.ZERO, -1, node.id, 100, 200, PEER));
        long midway = node.remoteMoveStartNs + STEP / 2;
        GraphEditor.advanceRemoteMoveLerp(graph, midway);
        GraphEditor.advanceRemoteMoveLerp(graph, midway);
        assertEquals(50, node.x, .001f);
        assertEquals(100, node.y, .001f);
        editor.onRemoteOp(GraphOp.moveNode(BlockPos.ZERO, -1, node.id, 51, 101, PEER));
        GraphEditor.advanceRemoteMoveLerp(graph, midway + SECOND);
        assertEquals(51, node.x);
        assertEquals(101, node.y);
        editor.onRemoteOp(GraphOp.setDisplayLayout(BlockPos.ZERO, -1, node.id, .9f, .1f, 1, 0, 1, PEER));
        assertTrue(MonitorDisplayEditor.advanceLayoutLerp(graph, node.layoutMoveStartNs + STEP / 2));
        assertEquals(.7f, node.layoutX, .001f);
        editor.onRemoteOp(GraphOp.setDisplayLayout(BlockPos.ZERO, -1, node.id, .701f, .3f, 1, 0, 1, PEER));
        assertFalse(MonitorDisplayEditor.advanceLayoutLerp(graph, midway + SECOND));
        assertEquals(.701f, node.layoutX);
    }
}
