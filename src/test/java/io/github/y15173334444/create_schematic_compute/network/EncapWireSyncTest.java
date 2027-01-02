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
            assertTrue(EditSessionRegistry.echoOutputWire(server, op));
            OpExecutor.apply(first, op);
            OpExecutor.apply(second, op);
        }
        for (var g : java.util.List.of(server, first, second)) {
            assertEquals(1, g.connections.size());
            assertEquals(2, g.connections.getFirst().fromId);
            var remove = GraphOp.removeConn(BlockPos.ZERO, 8, 2, 0, 3, 0, "float:0", "float:0", user);
            assertTrue(EditSessionRegistry.echoOutputWire(server, remove));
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
}
