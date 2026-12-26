package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.GraphOp;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.OpExecutor;
import io.github.y15173334444.create_schematic_compute.graph.OpType;
import io.github.y15173334444.create_schematic_compute.network.BusBandUploadPacket;
import io.github.y15173334444.create_schematic_compute.network.GraphEditAckPacket;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** 合并记录两种发包，检查改名与频段的相对顺序。
 *  Capture both packet types in one list to verify the ordering of renames and band uploads. */
class GraphBandUploadTest {
    private static final UUID ACTOR = UUID.randomUUID();

    private static final class Host implements GraphEditor.Host {
        final NodeGraph graph = new NodeGraph();
        final List<Object> sent = new ArrayList<>();
        final GraphEditor editor = new GraphEditor(this, null);
        @Override public NodeGraph getGraph() { return graph; }
        @Override public GraphEditor getEditor() { return editor; }
        @Override public Screen asScreen() { return null; }
        @Override public void saveGraph() {}
        @Override public boolean isRunning() { return false; }
        @Override public void toggleRunning(boolean start) {}
        @Override public UUID getPlayerUUID() { return ACTOR; }
        @Override public void sendOp(GraphOp op) { sent.add(op); }
        @Override public void uploadBusBands(BusBandUploadPacket packet) { sent.add(packet); }

        GraphNode addOutput() {
            var node = graph.addNode(NodeType.BUS_OUT, 0, 0);
            editor.sendOp(GraphOp.addNodeRequest(BlockPos.ZERO, -1, node.id, node.type, 0, 0, ACTOR));
            node.signalBands.clear();
            node.signalBands.add("pitch");
            return node;
        }
    }

    private static GraphOp rename(int id, String name) {
        return new GraphOp(OpType.SET_DISPLAY_TEXT, BlockPos.ZERO, -1, id, 0, null, 0, 0,
            0, 0, 0, 0, 0, 0, name, 0, 0, 0, 0, null, 0, 0, 0, null, 0, ACTOR);
    }

    @Test
    void unnamedOutputSavesItsBandsBeforeTheFirstRename() {
        var host = new Host();
        var node = host.addOutput();
        host.editor.uploadBusBands(node);
        node.signalName = "sound";
        host.editor.sendOp(rename(node.id, node.signalName));
        assertEquals(1, host.sent.size());
        var server = new NodeGraph();
        server.nextNodeId = 17;
        var output = OpExecutor.apply(server, (GraphOp) host.sent.getFirst());
        host.handleAck(new GraphEditAckPacket(BlockPos.ZERO, node.id, output.id, 1));
        assertEquals(List.of(GraphOp.setBands(BlockPos.ZERO, -1, 17, List.of("pitch"), ACTOR),
            rename(17, "sound")), host.sent.subList(1, host.sent.size()));
        for (var edit : host.sent.subList(1, host.sent.size())) OpExecutor.apply(server, (GraphOp) edit);
        assertEquals("sound", output.signalName);
        assertEquals(List.of("pitch"), output.signalBands);
    }

    @Test
    void ackDuringBenchmarkKeepsEachBandUploadBehindItsRename() throws ReflectiveOperationException {
        var host = new Host();
        var node = host.addOutput();
        node.signalName = "first";
        host.editor.sendOp(rename(node.id, node.signalName));
        host.editor.uploadBusBands(node);

        // 只启动时间线，绕过依赖游戏窗口的环境采集。 / Start the timeline without reading the game window.
        var field = PerfBenchDriver.class.getDeclaredField("bench");
        field.setAccessible(true);
        var timeline = (PerfBenchmark) field.get(host.editor.perfBench);
        timeline.start(0);
        host.handleAck(new GraphEditAckPacket(BlockPos.ZERO, node.id, 19, 1));
        assertEquals(19, node.id);
        node.signalName = "next";
        host.editor.sendOp(rename(node.id, node.signalName));
        node.signalBands.clear();
        host.editor.uploadBusBands(node);
        assertEquals(1, host.sent.size());
        assertTrue(host.editor.hasUnsentEdits());
        timeline.cancel();
        host.editor.flushDeferredOps();
        host.editor.flushDeferredOps();
        assertEquals(List.of(rename(19, "first"),
            new BusBandUploadPacket(BlockPos.ZERO, "first", List.of("pitch"), 19),
            rename(19, "next"), new BusBandUploadPacket(BlockPos.ZERO, "next", List.of(), 19)),
            host.sent.subList(1, host.sent.size()));
        assertFalse(host.editor.hasUnsentEdits());
    }
}
