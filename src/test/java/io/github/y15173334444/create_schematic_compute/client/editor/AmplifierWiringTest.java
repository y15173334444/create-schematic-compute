package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.GraphOp;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.OpType;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 功放的音频口在主体，增益口在曲线下方。 / Audio belongs on the body and gain below the dynamics chart. */
class AmplifierWiringTest {
    private static final float[] ZOOMS = {.75f, 1f, 1.25f, 2f};

    @BeforeAll
    static void bootstrap() throws Exception {
        EditPanelUploadRoundTripTest.bootstrapHeadlessGui();
    }

    private static final class Host implements GraphEditor.Host {
        final Screen screen = new Screen(Component.literal("test")) {};
        final NodeGraph graph = new NodeGraph();
        final GraphNode amp = graph.addNode(NodeType.AMP, 301, 43);
        final List<GraphOp> sent = new ArrayList<>();
        final GraphEditor editor = new GraphEditor(this, screen);

        Host(float zoom) {
            editor.camX = editor.camY = 0;
            editor.zoom = zoom;
            amp.expanded = true;
            editor.restoreOrRebuildEditStates();
            assertEquals(List.of(0), editor.nodeEditStatesById.get(amp.id).fieldParamIndices);
        }

        // 按绘制位置释放鼠标，不从待测的连线锚点倒推鼠标坐标。
        // Derive the drop point from the painted square independently of the wire anchor under test.
        int gainY() {
            int top = EditAreaGeometry.editAreaTopWithChart(amp, editor.zoom);
            return EditAreaGeometry.rowY(top, 0) + 8;
        }

        void drop(NodeType source, int localX, int localY) {
            editor.draggingWire = true;
            editor.wireFromNode = graph.addNode(source, 0, 0).id;
            editor.wireFromPin = 0;
            editor.mouseReleased(ScreenTransform.nodeX(editor::c2sX, amp) + ScreenTransform.px(localX * editor.zoom),
                ScreenTransform.nodeY(editor::c2sY, amp) + ScreenTransform.px(localY * editor.zoom), 0);
            assertFalse(editor.draggingWire);
        }

        @Override public NodeGraph getGraph() { return graph; }
        @Override public void saveGraph() {}
        @Override public void toggleRunning(boolean start) {}
        @Override public boolean isRunning() { return false; }
        @Override public Screen asScreen() { return screen; }
        @Override public void sendOp(GraphOp op) { sent.add(op); }
    }

    @Test
    void gainAcceptsANumberAtTheVisiblePanelPin() {
        for (float zoom : ZOOMS) {
            var h = new Host(zoom);
            h.drop(NodeType.CONST, EditAreaGeometry.paramPinX(), h.gainY());
            assertEquals(1, h.graph.connections.size(), "zoom " + zoom);
            assertEquals("float:1", h.graph.connections.getFirst().toPinId);
            assertTrue(h.editor.nodeEditStatesById.get(h.amp.id).blockCollapse);
            assertEquals(1, h.sent.size());
            assertEquals(OpType.ADD_CONN, h.sent.getFirst().type());
            assertArrayEquals(new String[]{"float:0", "float:1"}, GraphOp.parseConnPinIds(h.sent.getFirst().stringValue()));
        }
    }

    @Test
    void droppingInTheChartDoesNotWireGain() {
        for (float zoom : ZOOMS) {
            var h = new Host(zoom);
            // 旧命中区紧跟两行主体引脚，落在曲线内。 / The old hit area followed the two body rows inside the chart.
            int oldTop = (int) (NodeRenderer.HH + 2 * NodeRenderer.PH + 4 / zoom);
            h.drop(NodeType.CONST, EditAreaGeometry.paramPinX(), EditAreaGeometry.rowY(oldTop, 0) + 8);
            assertTrue(h.graph.connections.isEmpty(), "zoom " + zoom);
            assertTrue(h.sent.isEmpty());
        }
    }

    @Test
    void gainWireEndsAtThePanelRow() {
        for (float zoom : ZOOMS) {
            var h = new Host(zoom);
            var anchor = WireGeometry.toAnchor(h.amp, 1, zoom);
            assertEquals(h.amp.x, anchor.x());
            // 画框使用整数局部坐标，连线允许保留小数。 / The panel truncates local coordinates while wires can be fractional.
            assertEquals(h.gainY(), anchor.y() - h.amp.y, 1f, "zoom " + zoom);
        }
    }

    @Test
    void audioStillLandsOnTheFirstBodyRow() {
        for (float zoom : ZOOMS) {
            var h = new Host(zoom);
            int y = NodeRenderer.HH + NodeRenderer.PH / 2;
            assertEquals(new WireGeometry.Pt(h.amp.x, h.amp.y + y), WireGeometry.toAnchor(h.amp, 0, zoom));
            h.drop(NodeType.MUSIC, 0, y);
            assertEquals(1, h.graph.connections.size(), "zoom " + zoom);
            assertEquals("audio:0", h.graph.connections.getFirst().toPinId);
            assertFalse(h.editor.nodeEditStatesById.get(h.amp.id).blockCollapse);
        }
    }
}
