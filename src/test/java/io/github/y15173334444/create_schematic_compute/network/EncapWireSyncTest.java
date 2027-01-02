package io.github.y15173334444.create_schematic_compute.network;

import io.github.y15173334444.create_schematic_compute.graph.GraphOp;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.OpExecutor;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** 两端分别预览自己的操作，再按服务端顺序收敛。 / Two optimistic editors receive server-ordered changes. */
class EncapWireSyncTest {
    private final UUID user = UUID.randomUUID();

    private NodeGraph child() {
        var g = new NodeGraph();
        for (var type : new NodeType[] {NodeType.CONST, NodeType.CONST, NodeType.ENCAP_OUTPUT,
                NodeType.ENCAP_INPUT, NodeType.ADD, NodeType.VEC3_LENGTH})
            g.addNode(type, 0, 0);
        return g;
    }

    @Test
    void laterConcurrentReplacementWinsOnBothClients() {
        var server = child();
        var first = child();
        var second = child();
        var a = GraphOp.addConn(BlockPos.ZERO, 8, 1, 0, 3, 0, "float:0", "float:0", user);
        var b = GraphOp.addConn(BlockPos.ZERO, 8, 2, 0, 3, 0, "float:0", "float:0", UUID.randomUUID());
        OpExecutor.apply(first, a);
        OpExecutor.apply(second, b);
        for (var op : java.util.List.of(a, b)) {
            assertTrue(OpExecutor.encapWireAllowed(server, op));
            OpExecutor.apply(server, op);
            assertTrue(EditSessionRegistry.echoBoundaryWire(server, op));
            OpExecutor.apply(first, op);
            OpExecutor.apply(second, op);
        }
        for (var g : java.util.List.of(server, first, second)) {
            assertEquals(1, g.connections.size());
            assertEquals(2, g.connections.getFirst().fromId);
            var remove = GraphOp.removeConn(BlockPos.ZERO, 8, 2, 0, 3, 0, "float:0", "float:0", user);
            assertTrue(EditSessionRegistry.echoBoundaryWire(server, remove));
            OpExecutor.apply(g, remove);
            assertTrue(g.connections.isEmpty());
        }
    }

    @Test
    void rejectedConflictingFanoutReceivesOnlyTheWinningPort() {
        var server = child();
        var client = child();
        var a = GraphOp.addConn(BlockPos.ZERO, 8, 4, 0, 5, 0, "float:0", "float:0", user);
        var b = GraphOp.addConn(BlockPos.ZERO, 8, 4, 0, 6, 0, "vec3:0", "vec3:0", UUID.randomUUID());
        assertTrue(server.addConnection(1, 0, 3, 0));
        OpExecutor.apply(server, a);
        OpExecutor.apply(client, b);
        OpExecutor.apply(client, a);
        assertFalse(OpExecutor.encapWireAllowed(server, b));
        assertTrue(client.removeConnectionByPinIds(4, "vec3:0", 6, "vec3:0"));
        EditSessionRegistry.replayPortWires(server, b, wire -> OpExecutor.apply(client, wire));
        assertEquals(1, client.connections.size());
        assertEquals(5, client.connections.getFirst().toId);
        assertEquals("float:0", client.findNode(4).outputPinId(0));
    }

    private static NodeGraph wiredBox(NodeType source, NodeType sink) {
        var root = new NodeGraph();
        var box = root.addNode(NodeType.ENCAPSULATION, 0, 0);
        root.addNode(sink, 0, 0);
        var child = box.subGraph = new NodeGraph();
        child.addNode(source, 0, 0);
        child.addNode(NodeType.CONST, 0, 0);
        child.addNode(NodeType.ENCAP_OUTPUT, 0, 0);
        assertTrue(child.addConnection(1, 0, 3, 0));
        assertTrue(root.addConnection(1, 0, 2, 0));
        return root;
    }

    @Test
    void immediateUndoRestoresOuterWireEvenWhenOldSwapArrivesLate() {
        for (boolean audio : new boolean[]{false, true}) {
            var source = audio ? NodeType.MUSIC : NodeType.VEC3_CONST;
            var sink = audio ? NodeType.AMP : NodeType.VEC3_LENGTH;
            var server = wiredBox(source, sink);
            var sender = wiredBox(source, sink);
            var peer = wiredBox(source, sink);
            String type = audio ? "audio:" : "vec3:";
            var swap = GraphOp.addConn(BlockPos.ZERO, 1, 2, 0, 3, 0, "float:0", "float:0", user);
            var revert = GraphOp.addConn(BlockPos.ZERO, 1, 1, 0, 3, 0, type + "0", type + "0", user);
            var restore = GraphOp.addConn(BlockPos.ZERO, -1, 1, 0, 2, 0, type + "3", type + "0", user);
            var edits = java.util.List.of(swap, revert, restore, swap, revert, restore);
            // 本地已完成换源、撤销、重做、撤销，回包随后才到。
            // Finish swap, undo, redo, undo locally before receiving the first server echo.
            for (var op : edits) OpExecutor.apply(scope(sender, op), op);
            assertEquals(1, sender.connections.size());
            for (var op : edits) {
                var target = scope(server, op);
                assertTrue(OpExecutor.encapWireAllowed(target, op));
                OpExecutor.apply(target, op);
                OpExecutor.apply(scope(peer, op), op);
                if (EditSessionRegistry.echoBoundaryWire(target, op)) OpExecutor.apply(scope(sender, op), op);
            }
            for (var root : java.util.List.of(server, peer, sender)) {
                assertEquals(1, root.findNode(1).subGraph.connections.getFirst().fromId);
                assertEquals(1, root.connections.size(), "missing restored outside wire " + type + "3");
                assertEquals(type + "3", root.connections.getFirst().fromPinId);
                assertEquals(type + "0", root.connections.getFirst().toPinId);
            }
        }
    }

    private static NodeGraph scope(NodeGraph root, GraphOp op) {
        return op.ownerNodeId() < 0 ? root : root.findNode(op.ownerNodeId()).subGraph;
    }

    @Test
    void losingOuterPreviewReceivesOnlyTheCurrentDriver() {
        var server = wiredBox(NodeType.VEC3_CONST, NodeType.VEC3_LENGTH);
        var sender = wiredBox(NodeType.VEC3_CONST, NodeType.VEC3_LENGTH);
        var other = server.addNode(NodeType.VEC3_CONST, 0, 0);
        sender.addNode(NodeType.VEC3_CONST, 0, 0);
        server.removeConnection(1, 0, 2, 0);
        assertTrue(server.addConnection(other.id, 0, 2, 0));
        var lost = GraphOp.addConn(BlockPos.ZERO, -1, 1, 0, 2, 0, "vec3:3", "vec3:0", user);
        assertFalse(OpExecutor.encapWireAllowed(server, lost));
        sender.removeConnection(1, 0, 2, 0);
        EditSessionRegistry.replayPortWires(server, lost, wire -> OpExecutor.apply(sender, wire));
        assertEquals(1, sender.connections.size());
        assertEquals(other.id, sender.connections.getFirst().fromId);
    }

    @Test
    void echoBothEndsOfTheBoundaryButLeaveOrdinaryWiresAlone() {
        var root = wiredBox(NodeType.VEC3_CONST, NodeType.VEC3_LENGTH);
        var inner = child();
        var input = GraphOp.addConn(BlockPos.ZERO, 1, 4, 0, 5, 0, "float:0", "float:0", user);
        var ordinary = GraphOp.addConn(BlockPos.ZERO, 1, 1, 0, 5, 0, "float:0", "float:0", user);
        var outerCut = GraphOp.removeConn(BlockPos.ZERO, -1, 1, 0, 2, 0, "vec3:3", "vec3:0", user);
        assertTrue(EditSessionRegistry.echoBoundaryWire(inner, input));
        assertTrue(EditSessionRegistry.echoBoundaryWire(root, outerCut));
        assertFalse(EditSessionRegistry.echoBoundaryWire(inner, ordinary));
        // 另一个引脚的线不随冲突重发。 / Do not resend the other slot.
        assertTrue(inner.addConnection(1, 0, 5, 0));
        assertTrue(inner.addConnection(2, 0, 5, 1));
        var replay = new java.util.ArrayList<GraphOp>();
        EditSessionRegistry.replayPortWires(inner, input, replay::add);
        assertEquals(1, replay.size());
        assertEquals(1, replay.getFirst().fromId());
        assertEquals(0, replay.getFirst().toPin());
    }
}
