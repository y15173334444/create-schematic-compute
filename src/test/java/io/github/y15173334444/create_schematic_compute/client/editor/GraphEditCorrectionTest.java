package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.CustomNodeType;
import io.github.y15173334444.create_schematic_compute.graph.CustomNodeRegistry;
import io.github.y15173334444.create_schematic_compute.graph.GraphEditCorrection;
import io.github.y15173334444.create_schematic_compute.graph.GraphOp;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.OpExecutor;
import io.github.y15173334444.create_schematic_compute.graph.OpType;
import io.github.y15173334444.create_schematic_compute.network.GraphEditOpPacket;
import io.github.y15173334444.create_schematic_compute.network.GraphEditOpSyncPacket;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** 走真实双向编解码器和客户端应用入口，只替换网络和服务端宿主。
 *  Exercise the two wire codecs and the client applier with a local transport and server graph. */
class GraphEditCorrectionTest {
    private static final UUID ACTOR = UUID.randomUUID();
    private static final BlockPos POS = BlockPos.ZERO;
    private final NodeGraph server = new NodeGraph();
    private final EditorScreen screen = new EditorScreen();

    private static final class EditorScreen extends AbstractGraphScreen implements EditStateView {
        final NodeGraph local = new NodeGraph();
        int pending;

        EditorScreen() { super(Component.empty(), POS); }
        @Override public NodeGraph getGraph() { return local; }
        @Override public void toggleRunning(boolean start) {}
        @Override public boolean isRunning() { return false; }
        @Override public boolean usesTempView() { return false; }
        @Override protected boolean isBlockEntityValid() { return true; }
        @Override protected EditStateView getBE() { return this; }
        @Override public int getPendingLocalOps() { return pending; }
        @Override public void setPendingLocalOps(int n) { pending = n; }
        @Override public void sendOp(GraphOp op) { fail("a refusal must not cause a retry"); }
    }

    private GraphOp refuse(NodeGraph target, GraphOp op) {
        var buf = Unpooled.buffer();
        try {
            screen.pending++;
            var request = screen.editor.corrections.track(op);
            GraphEditOpPacket.CODEC.encode(buf, new GraphEditOpPacket(request));
            var received = GraphEditOpPacket.CODEC.decode(buf).op();
            assertEquals(request, received);
            var reply = GraphEditCorrection.reject(target, received, ACTOR);
            assertEquals(OpType.REJECT, reply.type());
            assertEquals(op.type().ordinal(), reply.paramIndex());
            GraphEditOpSyncPacket.CODEC.encode(buf, new GraphEditOpSyncPacket(reply));
            var decoded = GraphEditOpSyncPacket.CODEC.decode(buf).op();
            assertEquals(reply, decoded);
            assertFalse(buf.isReadable());
            return decoded;
        } finally { buf.release(); }
    }

    @Test
    void onlyLastWriteToTheSameSlotMayRollBack() {
        var local = screen.local.addNode(NodeType.IMAGE, 0, 0);
        var accepted = server.addNode(NodeType.IMAGE, 0, 0);
        accepted.params[0] = 2;
        accepted.params[1] = 3;
        local.params[0] = 8;
        local.params[1] = 9;
        var stale = refuse(server, GraphOp.setParam(POS, -1, local.id, 0, 7, "7.", ACTOR));
        var other = refuse(server, GraphOp.setParam(POS, -1, local.id, 1, 9, ACTOR));
        accepted.params[0] = 4;
        var last = refuse(server, GraphOp.setParam(POS, -1, local.id, 0, 8, ACTOR));
        assertNull(stale.stringValue());
        screen.onRemoteOp(stale);
        assertEquals(8, local.params[0]);
        assertEquals(2, screen.pending);
        screen.onRemoteOp(other);
        assertEquals(3, local.params[1]);
        assertEquals(8, local.params[0]);
        screen.onRemoteOp(last);
        assertEquals(4, local.params[0]);
        assertEquals(0, screen.pending);
        assertSame(local, screen.local.findNode(local.id));
    }

    @Test
    void nestedMovesDoNotTouchTheParentOrAYoungerDrag() {
        var parent = screen.local.addNode(NodeType.ENCAPSULATION, 10, 20);
        parent.subGraph = new NodeGraph();
        var child = parent.subGraph.addNode(NodeType.CONST, 1, 2);
        assertEquals(parent.id, child.id);
        server.addNode(NodeType.CONST, 3, 4);
        var move = refuse(server, GraphOp.moveNode(POS, parent.id, child.id, 1, 2, ACTOR));
        var root = refuse(server, GraphOp.moveNode(POS, -1, parent.id, 10, 20, ACTOR));
        screen.onRemoteOp(move);
        assertEquals(10, parent.x);
        assertEquals(3, child.x);
        assertEquals(4, child.y);
        assertEquals(1, child.remoteLerpT);
        screen.editor.draggingNode = parent;
        screen.onRemoteOp(root);
        assertEquals(10, parent.x);
        assertEquals(0, screen.pending);
    }

    @Test
    void shortenedLegacyTextIsRestoredEvenAboveTheAggregateCap() {
        String id = "correction:legacy";
        CustomNodeRegistry.register(new CustomNodeType(id, "Legacy", List.of(), List.of(), List.of(
            new CustomNodeType.CustomParam("a", CustomNodeType.CustomParam.ParamKind.TEXT),
            new CustomNodeType.CustomParam("b", CustomNodeType.CustomParam.ParamKind.TEXT))));
        var accepted = server.addNode(NodeType.CUSTOM, id, 0, 0);
        var local = screen.local.addNode(NodeType.CUSTOM, id, 0, 0);
        String old = "旧".repeat(CustomNodeType.MAX_TEXT_PARAM_LENGTH);
        accepted.customTextParams = new HashMap<>();
        accepted.customTextParams.put("a", "old");
        accepted.customTextParams.put("b", old);
        local.customTextParams = new HashMap<>();
        local.customTextParams.put("a", "draft");
        local.customTextParams.put("b", "short");
        var refusal = refuse(server, GraphOp.setCustomText(POS, -1, local.id, 1, "short", ACTOR));
        assertNull(OpExecutor.apply(screen.local, GraphEditCorrection.unpack(refusal)));
        screen.onRemoteOp(refusal);
        assertEquals(old, local.customTextParams.get("b"));
        assertEquals("draft", local.customTextParams.get("a"));
        assertEquals(0, screen.pending);
    }

    @Test
    void receiptIsScopedToItsSessionAndRepeatedRejectionsDoNotExtendTheNotice() {
        var node = server.addNode(NodeType.CONST, 0, 0);
        var op = GraphOp.setParam(POS, -1, node.id, 0, 1, ACTOR);
        var receipt = refuse(server, op);
        var reopened = new GraphEditReceipts();
        reopened.track(op);
        assertNull(reopened.take(receipt, 0));
        assertTrue(reopened.showNotice(1));
        assertNull(reopened.take(receipt, 1_999_999_999L));
        assertFalse(reopened.showNotice(2_000_000_000L));
        reopened.take(receipt, 2_100_000_000L);
        assertFalse(reopened.showNotice(2_100_000_000L));
        reopened.take(receipt, 4_100_000_000L);
        assertTrue(reopened.showNotice(4_100_000_000L));
        assertNull(GraphEditCorrection.unpack(GraphEditCorrection.reject(null, GraphEditCorrection.tag(op, 1), ACTOR)));
        assertNull(GraphEditCorrection.unpack(GraphEditCorrection.reject(server, op, ACTOR)));
        var invalid = GraphOp.setParam(POS, -1, node.id, Integer.MAX_VALUE, 1, ACTOR);
        assertNull(GraphEditCorrection.unpack(refuse(server, invalid)));
    }

    @Test
    void oldCorrectionCannotReleaseANewRequestAfterReopening() {
        var local = screen.local.addNode(NodeType.CONST, 1, 2);
        var node = server.addNode(NodeType.CONST, 0, 0);
        var op = GraphOp.moveNode(POS, -1, node.id, 1, 2, ACTOR);
        var old = refuse(server, op);
        screen.editor.corrections.clear();
        screen.pending = 0;
        var current = refuse(server, op);
        screen.onRemoteOp(old);
        assertEquals(1, screen.pending);
        assertEquals(1, local.x);
        screen.onRemoteOp(current);
        assertEquals(0, screen.pending);
        assertEquals(0, local.x);
    }

    @Test
    void authoritativeLayoutAndCommentAssignmentsRoundTrip() {
        var n = server.addNode(NodeType.COMMENT, 0, 0);
        var local = screen.local.addNode(NodeType.COMMENT, 0, 0);
        var values = List.of(GraphOp.setCommentSize(POS, -1, n.id, 120, 75, ACTOR),
            GraphOp.setCommentColors(POS, -1, n.id, 2, 4, 8, ACTOR),
            GraphOp.setZOrder(POS, -1, n.id, 9, ACTOR), GraphOp.setLayerIndex(POS, -1, n.id, 7, ACTOR),
            GraphOp.setTextColor(POS, -1, n.id, 54, ACTOR),
            GraphOp.setDisplayLayout(POS, -1, n.id, 1, 2, 3, 15, 0.5f, ACTOR));
        for (var op : values) {
            OpExecutor.apply(server, op, false);
            var refused = new GraphOp(op.type(), POS, -1, n.id, ACTOR);
            var receipt = refuse(server, refused);
            assertEquals(op, GraphEditCorrection.unpack(receipt));
            screen.onRemoteOp(receipt);
        }
        assertEquals(n.commentBgColor, local.commentBgColor);
        assertEquals(n.commentHeight, local.commentHeight);
        assertEquals(n.layerIndex, local.layerIndex);
        assertEquals(n.displayRotation, local.displayRotation);
        assertEquals(n.moveScale, local.moveScale);
        assertEquals(0, screen.pending);
    }
}
