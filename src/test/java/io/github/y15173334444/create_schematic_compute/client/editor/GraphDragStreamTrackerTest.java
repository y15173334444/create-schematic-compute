package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.GraphOp;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.OpExecutor;
import io.github.y15173334444.create_schematic_compute.network.GraphDragStreamPacket;
import io.github.y15173334444.create_schematic_compute.network.GraphDragStreamPacket.Entry;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** 用模拟纳秒时钟验证拖动出站节拍、接收插值及帧末还原。
 *  Test drag sampling, interpolation and frame restoration with a fake nanosecond clock. */
class GraphDragStreamTrackerTest {
    private static final long SECOND = 1_000_000_000L;
    private static final long STEP = SECOND / 24;
    private static final long FULL_STEP = SECOND / 10;
    private static final UUID SENDER = UUID.fromString("00000000-0000-0000-0000-00000000beef");
    private static final UUID OTHER = UUID.fromString("00000000-0000-0000-0000-00000000cafe");

    private long now;
    private final List<GraphDragStreamPacket> sent = new ArrayList<>();
    private final GraphDragStreamTracker tr = new GraphDragStreamTracker(() -> now,
        entries -> new GraphDragStreamPacket(BlockPos.ZERO, SENDER, -1, entries), sent::add);

    private void sample(List<Entry> entries) {
        tr.sample(entries.size(), () -> entries);
    }

    private static GraphDragStreamPacket pkt(int owner, Entry... entries) {
        return new GraphDragStreamPacket(BlockPos.ZERO, SENDER, owner, List.of(entries));
    }

    private static List<Entry> positions(int count) {
        var entries = new ArrayList<Entry>(count);
        for (int i = 0; i < count; i++) entries.add(Entry.pos(i, i, i));
        return entries;
    }

    private float renderX(NodeGraph graph, int owner, GraphNode node) {
        float truth = node.x;
        tr.beginFrame(graph, owner);
        try {
            return node.x;
        } finally {
            tr.endFrame(graph);
            assertEquals(truth, node.x, 0f, "frame leaked preview coordinates");
        }
    }

    @Test
    void displayPreviewShowsAllScopesAndRestoresEachNode() {
        var graph = new NodeGraph();
        var root = graph.addNode(NodeType.TEXT, 0, 0);
        var owner = graph.addNode(NodeType.ENCAPSULATION, 0, 0);
        owner.subGraph = new NodeGraph();
        var child = owner.subGraph.addNode(NodeType.TEXT, 0, 0);
        assertEquals(root.id, child.id);
        tr.storeRemoteDrag(pkt(-1, Entry.displayLayout(root.id, .1f, .2f)));
        tr.storeRemoteDrag(pkt(owner.id, Entry.displayLayout(child.id, .7f, .8f), Entry.pos(child.id, 20, 30)));
        now = STEP;
        assertTrue(tr.beginDisplayFrame(graph));
        assertEquals(.1f, root.layoutX);
        assertEquals(.7f, child.layoutX);
        assertEquals(0f, child.x);
        tr.endFrame(graph);
        assertEquals(.5f, root.layoutX);
        assertEquals(.5f, child.layoutX);
    }

    // 发送侧 / Send side

    @Test
    void firstFlushImmediateThenOnlyBuildTheLatestSampleWhenDue() {
        sample(List.of(Entry.pos(1, 1f, 2f)));
        assertEquals(1, sent.size());
        now = STEP - 1;
        tr.sample(1, () -> fail("throttled frames must not build geometry"));
        now = STEP;
        sample(List.of(Entry.pos(1, 5f, 6f)));
        assertEquals(2, sent.size());
        assertEquals(List.of(Entry.pos(1, 5f, 6f)), sent.get(1).entries());
    }

    @Test
    void renderAndTickShareOneFractionalClockAcrossFrameRates() {
        for (int fps : new int[]{12, 20, 24, 30, 60, 75, 120, 144, 240}) {
            tr.clear();
            sent.clear();
            for (int frame = 0; frame < 5 * fps; frame++) {
                now = frame * SECOND / fps;
                sample(List.of(Entry.pos(1, frame, 0)));
                tr.sample(1, () -> fail("duplicate tick/render sample"));
            }
            assertEquals(5 * Math.min(fps, 24), sent.size(), "render rate " + fps);
        }
    }

    @Test
    void changingSelectionSizeCannotResetTheClockEveryFrame() {
        sample(List.of(Entry.pos(1, 0f, 0f)));
        tr.sample(512, () -> fail("rate change cannot send twice in one frame"));
        now = STEP;
        sample(positions(512));
        tr.sample(1, () -> fail("changing back must also wait for the current window"));
        now += FULL_STEP;
        sample(List.of(Entry.pos(1, 2f, 0f)));
        assertEquals(3, sent.size());
    }

    @Test
    void smallSetRidesOnePacketAndKeepsAliveWhileHeldStill() {
        var entries = List.of(Entry.pos(1, 1f, 1f), Entry.pos(2, 2f, 2f), Entry.commentSize(3, 9f, 9f));
        for (int i = 0; i <= 24; i++) {
            now = i * SECOND / 24;
            sample(entries);
        }
        assertEquals(7, sent.size(), "at 24 Hz the first sample past 150 ms is the fourth");
        for (var packet : sent) assertEquals(entries, packet.entries());
    }

    @Test
    void rotationCoversAllEntriesWithoutTimingOutAtRest() {
        var entries = positions(1024);
        for (int window = 0; window < 12; window++) {
            now = window * FULL_STEP;
            if (window == 1) entries.set(512, Entry.pos(512, 999f, 1f));
            sample(entries);
            assertEquals(window + 1, sent.size());
            var packet = sent.get(window);
            int start = window % 2 * 512;
            assertEquals(entries.subList(start, start + 512), packet.entries());
            tr.storeRemoteDrag(packet);
            var graph = new NodeGraph();
            tr.beginFrame(graph, -1);
            tr.endFrame(graph);
            assertEquals(window == 0 ? 512 : 1024, tr.overlayCount(), "both halves must stay fresh");
            now += FULL_STEP - 1;
            tr.sample(1024, () -> fail("full packets are limited to 10 Hz"));
        }
    }

    @Test
    void rotatingSliceWrapsAndReleaseDiscardsTheContinuation() {
        var entries = positions(600);
        sample(entries);
        now += FULL_STEP;
        sample(entries);
        assertEquals(512, sent.get(1).entries().getFirst().nodeId());
        assertEquals(0, sent.get(1).entries().get(88).nodeId());
        now += FULL_STEP / 2;
        tr.sample(0, () -> fail("idle must not read stale geometry"));
        now += SECOND;
        tr.sample(0, () -> fail("idle must not flush anything"));
        assertEquals(2, sent.size());
        sample(entries);
        assertEquals(0, sent.get(2).entries().getFirst().nodeId());
    }

    // 接收侧帧影 / Receive-side previews

    @Test
    void interpolationUsesElapsedTimeRegardlessOfRenderRate() {
        var g = new NodeGraph();
        var n = g.addNode(NodeType.TEXT, 10f, 20f);
        for (int fps : new int[]{12, 24, 30, 60, 144, 240}) {
            tr.clear();
            now = 0;
            tr.storeRemoteDrag(pkt(-1, Entry.pos(n.id, 100f, 200f)));
            for (int frame = 0; frame * SECOND / fps < STEP / 2; frame++) {
                now = frame * SECOND / fps;
                assertEquals(10f + 90f * (now / (float) STEP), renderX(g, -1, n), 0.0001f);
            }
            now = STEP / 2;
            tr.beginFrame(g, -1);
            try {
                assertEquals(55f, n.x, 0.0001f);
                assertEquals(110f, n.y, 0.0001f);
            } finally {
                tr.endFrame(g);
            }
            assertEquals(10f, n.x);
            assertEquals(20f, n.y);
            assertFalse(tr.hasStash());
            assertEquals(55f, renderX(g, -1, n), 0.0001f, "same time means no extra advance");
            now = STEP;
            assertEquals(100f, renderX(g, -1, n));
        }
    }

    @Test
    void fullPacketInterpolatesOverItsOwnPeriod() {
        var g = new NodeGraph();
        var n = g.addNode(NodeType.TEXT, 0, 0);
        var entries = positions(512);
        entries.set(n.id, Entry.pos(n.id, 100, 0));
        tr.storeRemoteDrag(new GraphDragStreamPacket(BlockPos.ZERO, SENDER, -1, entries));
        now = FULL_STEP / 2;
        assertEquals(50f, renderX(g, -1, n));
        now = FULL_STEP;
        assertEquals(100f, renderX(g, -1, n));
    }

    @Test
    void retargetBetweenFramesContinuesFromCurrentTimeAndHeartbeatDoesNotRestart() {
        var g = new NodeGraph();
        var n = g.addNode(NodeType.TEXT, 0, 0);
        tr.storeRemoteDrag(pkt(-1, Entry.pos(n.id, 80, 0)));
        assertEquals(0f, renderX(g, -1, n));
        now = STEP / 2;
        var next = pkt(-1, Entry.pos(n.id, 160, 0));
        tr.storeRemoteDrag(next);
        assertEquals(40f, renderX(g, -1, n));
        now += STEP / 2;
        tr.storeRemoteDrag(next);
        assertEquals(100f, renderX(g, -1, n));
        now += STEP / 2;
        assertEquals(160f, renderX(g, -1, n));
        now = GraphDragStreamTracker.OVERLAY_TIMEOUT_NS + STEP / 2;
        assertEquals(160f, renderX(g, -1, n), "the identical heartbeat renewed the timeout");
    }

    @Test
    void identicalIdsInDifferentScopesStayIndependent() {
        var main = new NodeGraph();
        var sub = new NodeGraph();
        var a = main.addNode(NodeType.TEXT, 0, 0);
        var b = sub.addNode(NodeType.TEXT, 200, 0);
        assertEquals(a.id, b.id);
        tr.storeRemoteDrag(pkt(5, Entry.pos(b.id, 400, 0)));
        assertFalse(tr.hasFreshOverlay(-1));
        assertEquals(0f, renderX(main, -1, a));
        tr.storeRemoteDrag(pkt(-1, Entry.pos(a.id, 80, 0)));
        now = STEP / 2;
        assertEquals(40f, renderX(main, -1, a));
        assertEquals(300f, renderX(sub, 5, b));
        assertFalse(tr.adoptAuthoritative(GraphOp.moveNode(BlockPos.ZERO, 6, b.id, 999f, 0, SENDER)));
        now = STEP;
        assertEquals(80f, renderX(main, -1, a));
        assertEquals(400f, renderX(sub, 5, b));
    }

    @Test
    void anotherPlayerCannotInheritOrRetargetThePreviousPreview() {
        var g = new NodeGraph();
        var n = g.addNode(NodeType.TEXT, 10f, 0f);
        tr.storeRemoteDrag(pkt(-1, Entry.pos(n.id, 100, 0)));
        tr.storeRemoteDrag(pkt(5, Entry.pos(n.id, 500, 0)));
        now = STEP;
        assertEquals(100f, renderX(g, -1, n));
        tr.storeRemoteDrag(new GraphDragStreamPacket(BlockPos.ZERO, OTHER, -1, List.of(Entry.pos(n.id, 30, 0))));
        assertEquals(10f, renderX(g, -1, n));
        assertFalse(tr.adoptAuthoritative(GraphOp.moveNode(BlockPos.ZERO, -1, n.id, 999, 0, SENDER)));
        tr.removePlayer(SENDER);
        assertFalse(tr.hasFreshOverlay(5));
        now += STEP / 2;
        assertEquals(20f, renderX(g, -1, n));
        tr.removePlayer(OTHER);
        assertEquals(10f, renderX(g, -1, n));
        assertEquals(0, tr.overlayCount());
    }

    @Test
    void staleOverlayCannotBeRevivedByReleaseOrReusedByTheNextDrag() {
        var g = new NodeGraph();
        var n = g.addNode(NodeType.TEXT, 5, 6);
        var move = GraphOp.moveNode(BlockPos.ZERO, -1, n.id, 500, 0, SENDER);
        assertFalse(tr.adoptAuthoritative(move));
        tr.storeRemoteDrag(pkt(-1, Entry.pos(n.id, 300, 0)));
        now = GraphDragStreamTracker.OVERLAY_TIMEOUT_NS - 1;
        assertEquals(300f, renderX(g, -1, n));
        now++;
        assertFalse(tr.adoptAuthoritative(move));
        tr.storeRemoteDrag(pkt(-1, Entry.pos(n.id, 400, 0)));
        assertEquals(5f, renderX(g, -1, n), "stale position must not seed another drag");
        now += GraphDragStreamTracker.OVERLAY_TIMEOUT_NS;
        assertEquals(5f, renderX(g, -1, n));
        assertFalse(tr.hasFreshOverlay(-1));
        assertEquals(0, tr.overlayCount());
    }

    @Test
    void authoritativeReleaseGlidesToTheFinalPositionAndExpiresWithoutJumping() {
        var g = new NodeGraph();
        var n = g.addNode(NodeType.TEXT, 10, 20);
        tr.storeRemoteDrag(pkt(-1, Entry.pos(n.id, 100, 200)));
        now = STEP;
        assertEquals(100f, renderX(g, -1, n));
        var move = GraphOp.moveNode(BlockPos.ZERO, -1, n.id, 300, 400, SENDER);
        assertTrue(tr.adoptAuthoritative(move));
        OpExecutor.apply(g, move);
        assertEquals(100f, renderX(g, -1, n));
        now += STEP / 2;
        tr.beginFrame(g, -1);
        try {
            assertEquals(200f, n.x);
            assertEquals(300f, n.y);
        } finally {
            tr.endFrame(g);
        }
        assertEquals(300f, n.x);
        assertEquals(400f, n.y);
        now += STEP / 2;
        assertEquals(300f, renderX(g, -1, n));
        assertFalse(tr.hasFreshOverlay(-1));
        n.x = 310;
        assertEquals(310f, renderX(g, -1, n), "the next local drag must be visible immediately");
        assertEquals(0, tr.overlayCount());
    }

    @Test
    void commentSizeAndDisplayLayoutRestoreAndAdoptTheirOwnFinals() {
        var g = new NodeGraph();
        var c = g.addNode(NodeType.COMMENT, 10, 20);
        float w = c.commentWidth, h = c.commentHeight;
        c.layoutX = 0.2f;
        c.layoutY = 0.3f;
        tr.storeRemoteDrag(pkt(-1, Entry.commentSize(c.id, w + 100, h + 120), Entry.displayLayout(c.id, 0.8f, 0.9f)));
        now = STEP / 2;
        tr.beginFrame(g, -1);
        try {
            assertEquals(w + 50, c.commentWidth);
            assertEquals(h + 60, c.commentHeight);
            assertEquals(0.5f, c.layoutX, 0.0001f);
            assertEquals(0.6f, c.layoutY, 0.0001f);
            assertEquals(10f, c.x);
            assertEquals(20f, c.y);
        } finally {
            tr.endFrame(g);
        }
        assertEquals(w, c.commentWidth);
        assertEquals(h, c.commentHeight);
        assertEquals(0.2f, c.layoutX);
        assertEquals(0.3f, c.layoutY);
        assertFalse(tr.adoptAuthoritative(GraphOp.moveNode(BlockPos.ZERO, -1, c.id, 500, 0, SENDER)));
        var size = GraphOp.setCommentSize(BlockPos.ZERO, -1, c.id, 400, 300, SENDER);
        var layout = GraphOp.setDisplayLayout(BlockPos.ZERO, -1, c.id, 0.9f, 0.8f, 1, 0, 1, SENDER);
        assertTrue(tr.adoptAuthoritative(size));
        assertTrue(tr.adoptAuthoritative(layout));
        OpExecutor.apply(g, size);
        OpExecutor.apply(g, layout);
        now += STEP;
        tr.beginFrame(g, -1);
        try {
            assertFalse(tr.hasStash(), "released size and layout no longer override the graph");
            assertEquals(400f, c.commentWidth);
            assertEquals(300f, c.commentHeight);
            assertEquals(0.9f, c.layoutX);
            assertEquals(0.8f, c.layoutY);
        } finally {
            tr.endFrame(g);
        }
    }

    @Test
    void draggingAgainBeforeTheReleaseLandsKeepsTheNewPreviewAlive() {
        var g = new NodeGraph();
        var n = g.addNode(NodeType.TEXT, 0, 0);
        tr.storeRemoteDrag(pkt(-1, Entry.pos(n.id, 100, 0)));
        now = STEP;
        assertEquals(100f, renderX(g, -1, n));
        var move = GraphOp.moveNode(BlockPos.ZERO, -1, n.id, 200, 0, SENDER);
        assertTrue(tr.adoptAuthoritative(move));
        OpExecutor.apply(g, move);
        now += STEP / 2;
        tr.storeRemoteDrag(pkt(-1, Entry.pos(n.id, 300, 0)));
        assertEquals(150f, renderX(g, -1, n));
        now += STEP;
        assertEquals(300f, renderX(g, -1, n));
        assertEquals(200f, n.x);
    }

    @Test
    void missingNodeAndClearDuringRenderAreSafe() {
        var g = new NodeGraph();
        var n = g.addNode(NodeType.TEXT, 0, 0);
        tr.storeRemoteDrag(pkt(-1, Entry.pos(9999, 50, 50)));
        tr.beginFrame(g, -1);
        assertFalse(tr.hasStash());
        tr.endFrame(g);
        tr.storeRemoteDrag(pkt(-1, Entry.pos(n.id, 50, 50)));
        now = STEP;
        tr.beginFrame(g, -1);
        try {
            assertEquals(50f, n.x);
            tr.clear();
        } finally {
            tr.endFrame(g);
        }
        assertEquals(0f, n.x);
        assertFalse(tr.hasStash());
        assertEquals(0, tr.overlayCount());
    }

    @Test
    @DisplayName("保活条目构建：空闲 null；优先级照分发序（尺寸>注释框>多选>单节点）/ keep-alive entry builder: idle null, dispatch-ordered priority")
    void buildDragEntriesPriorityAndShape() {
        var g = new NodeGraph();
        GraphNode comment = g.addNode(NodeType.COMMENT, 0, 0);
        GraphNode a = g.addNode(NodeType.TEXT, 10, 10);
        GraphNode b = g.addNode(NodeType.TEXT, 20, 20);
        var contained = java.util.List.of(a);
        var pushed = java.util.List.of(b);
        var selection = java.util.List.of(a, comment);

        assertNull(GraphEditor.buildDragEntries(null, null, contained, pushed, false, selection),
            "idle drag → no entries");

        var nodeDrag = GraphEditor.buildDragEntries(null, a, contained, pushed, false, selection);
        assertEquals(1, nodeDrag.size(), "plain node drag = one position entry");
        assertEquals(Entry.pos(a.id, a.x, a.y), nodeDrag.get(0));

        var multi = GraphEditor.buildDragEntries(null, null, contained, pushed, true, selection);
        assertEquals(2, multi.size(), "multi drag = one entry per selected node");
        assertEquals(a.id, multi.get(0).nodeId());
        assertEquals(comment.id, multi.get(1).nodeId());

        var commentMove = GraphEditor.buildDragEntries(null, comment, contained, pushed, true, selection);
        assertEquals(3, commentMove.size(), "comment move carries the box + contained + pushed");
        assertEquals(comment.id, commentMove.get(0).nodeId());
        assertEquals(a.id, commentMove.get(1).nodeId());
        assertEquals(b.id, commentMove.get(2).nodeId());

        var resize = GraphEditor.buildDragEntries(comment, a, contained, pushed, true, selection);
        assertEquals(1, resize.size(), "resize outranks everything (dispatch order)");
        assertEquals(GraphDragStreamPacket.KIND_COMMENT_SIZE, resize.get(0).kind());
        assertEquals(comment.id, resize.get(0).nodeId());
    }
}
