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

    /** 当前会话的无值拒绝：释放计数并提示，但不回显草稿、不拿零覆盖。
     *  A valueless refusal of the current session releases the count and notifies without echoing the draft or overwriting with zeros. */
    private void valueless(NodeGraph target, GraphOp op) {
        var receipt = refuse(target, op);
        assertTrue(receipt.editVersion() > 0);
        assertNull(GraphEditCorrection.unpack(receipt));
        screen.onRemoteOp(receipt);
        assertEquals(0, screen.pending);
        assertTrue(screen.editor.corrections.showNotice(System.nanoTime()));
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
        // 旧回执含有值与无值两种：有值的仍不得回写；无值的服务端没读到字段，只带回请求号。
        // Old receipts come valued and valueless: a valued one must not restore; a valueless one only carries the request ID.
        var valued = refuse(server, op);
        var old = refuse(null, op);
        var orphan = refuse(new NodeGraph(), op);
        screen.editor.corrections.clear();
        screen.pending = 0;
        var current = refuse(server, op);
        for (var stale : List.of(valued, old, orphan)) {
            assertTrue(screen.isEarlierSessionReceipt(stale));
            screen.onRemoteOp(stale);
            assertEquals(1, screen.pending);
            assertEquals(1, local.x);
            assertFalse(screen.editor.corrections.showNotice(System.nanoTime()));
        }
        // 当前会话的回执、无标记回执与普通 op 都不是旧回执。
        // A current receipt, an untagged receipt and a plain op are none of them stale.
        assertFalse(screen.isEarlierSessionReceipt(current));
        assertFalse(screen.isEarlierSessionReceipt(GraphOp.reject(op, ACTOR)));
        assertFalse(screen.isEarlierSessionReceipt(op));
        screen.onRemoteOp(current);
        assertEquals(0, screen.pending);
        assertEquals(0, local.x);
    }

    @Test
    void olderClientsNeverRestoreZerosFromAValuelessMove() {
        // 旧客户端直接解内层包，只凭正请求号判定可回写，移动操作也不会检查参数下标。
        // Older clients decode the inner packet directly and treat any positive ID as a correction for a move.
        var move = GraphOp.moveNode(POS, -1, 7, 11, 23, ACTOR);
        var tagged = GraphEditCorrection.tag(move, 42);
        var empty = GraphOp.reject(tagged, ACTOR);
        var legacy = GraphOp.reject(move, ACTOR);
        var buf = Unpooled.buffer();
        try {
            GraphEditOpSyncPacket.CODEC.encode(buf, new GraphEditOpSyncPacket(empty));
            var oldView = GraphEditOpPacket.CODEC.decode(buf.duplicate()).op();
            assertEquals(OpType.MOVE_NODE.ordinal(), oldView.paramIndex());
            assertTrue(oldView.editVersion() <= 0, "legacy clients would move the node to (0, 0)");
            assertEquals(empty, GraphEditOpSyncPacket.CODEC.decode(buf).op());
            // 未标记的旧回执仍是零，普通广播与有值校正沿用原编码。
            // Untagged receipts stay at zero. Broadcasts and valued corrections keep their wire representation.
            var target = new NodeGraph();
            var node = target.addNode(NodeType.CONST, 3, 4);
            var valued = GraphEditCorrection.reject(target, GraphEditCorrection.tag(
                GraphOp.moveNode(POS, -1, node.id, 11, 23, ACTOR), 43), ACTOR);
            assertNotNull(GraphEditCorrection.unpack(valued));
            for (var unchanged : List.of(legacy, tagged, valued)) {
                GraphEditOpSyncPacket.CODEC.encode(buf, new GraphEditOpSyncPacket(unchanged));
                assertEquals(unchanged, GraphEditOpPacket.CODEC.decode(buf.duplicate()).op());
                assertEquals(unchanged, GraphEditOpSyncPacket.CODEC.decode(buf).op());
            }
        } finally { buf.release(); }
    }

    @Test
    void valuelessRefusalInTheCurrentSessionOnlyReleasesTheCount() {
        var local = screen.local.addNode(NodeType.CONST, 1, 2);
        var node = server.addNode(NodeType.CONST, 0, 0);
        local.params[0] = 7;
        var param = GraphOp.setParam(POS, -1, node.id, 0, 7, "7.", ACTOR);
        valueless(null, GraphOp.moveNode(POS, -1, node.id, 1, 2, ACTOR));
        valueless(new NodeGraph(), param);
        assertEquals(1, local.x);
        assertEquals(2, local.y);
        assertEquals(7, local.params[0]);
        // 无标记回执不携带请求号，tempId 原样回显；已标记的保留请求号并以负 tempId 表示无值。
        // Untagged receipts carry no request ID and echo tempId; tagged ones keep the ID and mark no value.
        var untagged = GraphOp.reject(param, ACTOR);
        assertEquals(0, untagged.editVersion());
        assertEquals(param.tempId(), untagged.tempId());
        var tagged = GraphOp.reject(GraphEditCorrection.tag(param, 42), ACTOR);
        assertEquals(42, tagged.editVersion());
        assertTrue(tagged.tempId() < 0);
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
