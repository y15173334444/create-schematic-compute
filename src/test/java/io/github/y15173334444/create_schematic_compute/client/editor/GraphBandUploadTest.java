package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.GraphOp;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.OpExecutor;
import io.github.y15173334444.create_schematic_compute.graph.OpType;
import io.github.y15173334444.create_schematic_compute.graph.PinType;
import io.github.y15173334444.create_schematic_compute.network.BusBandUploadPacket;
import io.github.y15173334444.create_schematic_compute.network.GraphEditAckPacket;
import io.github.y15173334444.create_schematic_compute.network.SignalBus;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** 合并记录两种发包，检查改名与频段的相对顺序。
 *  Capture both packet types in one list to verify the ordering of renames and band uploads. */
class GraphBandUploadTest {
    private static final UUID ACTOR = UUID.randomUUID();

    @BeforeAll
    static void bootstrap() throws Exception {
        EditPanelUploadRoundTripTest.bootstrapHeadlessGui();
    }

    @AfterEach
    void clearBus() {
        SignalBus.clear();
    }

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

        void openBands(GraphNode node, int count) {
            node.signalBands.clear();
            node.bandTypes.clear();
            for (int i = 0; i < count; i++) {
                node.signalBands.add("band_" + i);
                node.bandTypes.add(PinType.EMPTY);
            }
            editor.nodeEditStatesById.put(node.id, editor.createEditState(node));
        }

        void clickBandButton(GraphNode node, boolean add) throws Exception {
            // 无头绘制真实面板，用本帧的按钮中心点击。 / Click the button center from this headless render.
            var state = editor.nodeEditStatesById.get(node.id);
            var draw = ArSettingsGraphics.create();
            EditPanel.renderAt(draw, 0, EditAreaGeometry.editAreaTopWithChart(node, 1f), NodeRenderer.nw(node),
                node, state, 1f, -1, -1, Map.of());
            assertTrue(draw.labels.containsAll(List.of("+", "-")));
            assertEquals(node.bandCount() >= 64, draw.labels.contains(node.bandCount() + "/64"));
            float x = add ? state.bandAddBtnX + state.bandAddBtnW / 2 : state.bandRemoveBtnX + state.bandRemoveBtnW / 2;
            float y = add ? state.bandAddBtnY + state.bandAddBtnH / 2 : state.bandRemoveBtnY + state.bandRemoveBtnH / 2;
            assertTrue(editor.editArea.tryBusBandButtons(node, state, (int) x, (int) y, graph));
        }
    }

    @Test
    void fullBusConsumesPlusWithoutTouchingPinsOrPeersAndMinusReopensIt() throws Exception {
        var host = new Host();
        var out = host.graph.addNode(NodeType.BUS_OUT, 0, 0);
        var in = host.graph.addNode(NodeType.BUS_IN, 200, 0);
        out.signalName = in.signalName = "drive";
        host.openBands(out, 63);
        host.clickBandButton(out, true);
        assertEquals(64, out.bandCount());
        assertEquals("band_63", out.signalBands.getLast());
        assertEquals(PinType.EMPTY, out.bandTypes.getLast());
        assertEquals(out.signalBands, in.signalBands);
        assertEquals(out.signalBands, SignalBus.getBands("drive"));
        var full = new BusBandUploadPacket(BlockPos.ZERO, "drive", List.copyOf(out.signalBands), out.id);
        assertEquals(List.of(full), host.sent);

        var source = host.graph.addNode(NodeType.CONST, -200, 0);
        assertTrue(host.graph.addConnectionWithPinIds(source.id, source.outputPinId(0), out.id, out.inputPinId(63)));
        var wire = host.graph.connections.getFirst();
        var panel = host.editor.nodeEditStatesById.get(out.id);
        out.bandsDirty = false;
        host.clickBandButton(out, true);
        host.clickBandButton(out, true);
        assertSame(panel, host.editor.nodeEditStatesById.get(out.id));
        assertFalse(out.bandsDirty);
        assertEquals(full.bands(), out.signalBands);
        assertEquals(64, out.bandTypes.size());
        assertEquals(PinType.FLOAT, out.bandTypes.getLast());
        assertEquals(List.of(wire), host.graph.connections);
        assertEquals(full.bands(), in.signalBands);
        assertEquals(full.bands(), SignalBus.getBands("drive"));
        assertEquals(List.of(full), host.sent);

        host.clickBandButton(out, false);
        assertTrue(host.graph.connections.isEmpty());
        assertEquals(63, out.bandTypes.size());
        assertEquals(63, in.bandCount());
        var shorter = new BusBandUploadPacket(BlockPos.ZERO, "drive", full.bands().subList(0, 63), out.id);
        host.clickBandButton(out, true);
        assertEquals(List.of(full, shorter, full), host.sent);
        assertEquals(PinType.EMPTY, out.bandTypes.getLast());
        assertEquals(full.bands(), in.signalBands);
    }

    @Test
    void disabledPlusKeepsDraftAndQueuesNothingWhileWaitingForServerId() throws Exception {
        var host = new Host();
        var out = host.addOutput();
        host.openBands(out, 64);
        var panel = host.editor.nodeEditStatesById.get(out.id);
        panel.busBox.setValue("draft");
        host.clickBandButton(out, true);
        assertTrue(out.signalName.isEmpty());
        assertTrue(panel.busNameUserDirty);
        assertEquals("draft", panel.busBox.getValue());
        assertSame(panel, host.editor.nodeEditStatesById.get(out.id));
        assertFalse(host.editor.hasUnsentEdits());
        host.handleAck(new GraphEditAckPacket(BlockPos.ZERO, out.id, 19, 1));
        assertEquals(1, host.sent.size(), "only ADD_NODE_REQUEST");
    }

    @Test
    void oversizedExistingListIsNotUploadedOrTruncatedAndCanBeReduced() throws Exception {
        var host = new Host();
        var out = host.graph.addNode(NodeType.BUS_OUT, 0, 0);
        host.openBands(out, 66);
        host.editor.uploadBusBands(out);
        out.signalName = "drive";
        host.editor.nodeEditStatesById.put(out.id, host.editor.createEditState(out));
        host.editor.uploadBusBands(out);
        host.clickBandButton(out, true);
        assertEquals(66, out.bandCount());
        host.clickBandButton(out, false);
        assertTrue(host.sent.isEmpty());
        assertNull(SignalBus.getBands("drive"));
        assertEquals(65, out.bandCount());
        host.clickBandButton(out, false);
        assertEquals(64, out.bandCount());
        assertEquals(out.signalBands, SignalBus.getBands("drive"));
        assertEquals(List.of(new BusBandUploadPacket(BlockPos.ZERO, "drive", out.signalBands, out.id)), host.sent);
    }

    @Test
    void unnamedBusSendsOneLegalEditAtTheLimit() throws Exception {
        var host = new Host();
        var out = host.graph.addNode(NodeType.BUS_OUT, 0, 0);
        host.openBands(out, 63);
        host.clickBandButton(out, true);
        host.clickBandButton(out, true);
        assertEquals(64, out.bandCount());
        assertEquals(List.of(GraphOp.setBands(BlockPos.ZERO, -1, out.id, out.signalBands, ACTOR)), host.sent);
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
