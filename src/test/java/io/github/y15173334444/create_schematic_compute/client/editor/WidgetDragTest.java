package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.CustomNodeType;
import io.github.y15173334444.create_schematic_compute.api.CustomNodeType.CustomParam;
import io.github.y15173334444.create_schematic_compute.api.CustomNodeType.CustomParam.ParamKind;
import io.github.y15173334444.create_schematic_compute.api.CustomNodeUi;
import io.github.y15173334444.create_schematic_compute.api.CustomPad;
import io.github.y15173334444.create_schematic_compute.api.CustomWidget;
import io.github.y15173334444.create_schematic_compute.api.NodeBodySpec;
import io.github.y15173334444.create_schematic_compute.graph.CustomNodeRegistry;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.GraphOp;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.SpatialIndex;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 用真实点击、拖动和松手路径检查发出的操作。 / Check ops from real press, drag and release paths. */
class WidgetDragTest implements GraphEditor.Host {
    private static final CustomNodeType SPEC = new CustomNodeType("widgettest:drag", "Drag",
        List.of("x", "y", "drive"), List.of(), List.of(
            new CustomParam("x", ParamKind.NUMBER, false),
            new CustomParam("y", ParamKind.NUMBER, false),
            new CustomParam("rpm", ParamKind.NUMBER, false),
            new CustomParam("mode", ParamKind.BOOL),
            new CustomParam("reverse", ParamKind.BOOL)),
        new CustomNodeUi(NodeBodySpec.NONE, List.of(CustomWidget.slider("rpm", -512f, 512f, 1f, 2)),
            List.of(new CustomPad("x", "y", 0, 1))));
    private final NodeGraph graph = new NodeGraph();
    private final Screen screen = new Screen(Component.literal("test")) {};
    private final List<GraphOp> sent = new ArrayList<>();
    private final GraphEditor editor = new GraphEditor(this, screen);
    private final GraphEditor.EditState state = new GraphEditor.EditState();
    private GraphNode node;
    private int top, padY, sliderY;

    @Override public NodeGraph getGraph() { return graph; }
    @Override public Screen asScreen() { return screen; }
    @Override public void sendOp(GraphOp op) { sent.add(op); }
    @Override public void saveGraph() {}
    @Override public void toggleRunning(boolean start) {}
    @Override public boolean isRunning() { return false; }

    @BeforeEach
    void openNode() {
        if (!CustomNodeRegistry.isRegistered(SPEC.id())) CustomNodeRegistry.register(SPEC);
        node = graph.addNode(NodeType.CUSTOM, SPEC.id(), 0, 0);
        state.graph = graph;
        editor.nodeEditStatesById.put(node.id, state);
        top = EditAreaGeometry.editAreaTopWithChart(node, 1f);
        padY = EditAreaGeometry.rowY(top, EditWidgetGeometry.padRow(SPEC, 0));
        sliderY = EditAreaGeometry.rowY(top, EditWidgetGeometry.widgetRowWithPads(SPEC, 0));
    }

    private void wire(int pin) {
        GraphNode source = graph.addNode(NodeType.CONST, 200, 0);
        assertTrue(graph.addConnection(source.id, 0, node.id, pin));
    }

    private void click(int x, int y) {
        assertTrue(editor.editArea.tryEditAreaToggleButtons(node, state, x, y, top, 0));
        // 强制留在 80ms 节流窗口内，松手才补发。 / Keep the drag throttled until release.
        editor.customWidgetLastSendMs = Long.MAX_VALUE;
    }

    @Test
    void wiredXNeverSendsOnPressDragOrRelease() {
        wire(0);
        node.params[0] = .4f;
        click(8, padY + 4);
        assertTrue(editor.mouseDragged(120, padY + 64, 0, 112, 60));
        assertEquals(1, sent.size());
        editor.finishCustomWidgetDrag(graph);
        assertEquals(List.of(1, 1), sent.stream().map(GraphOp::paramIndex).toList());
        assertEquals(-1f, sent.getLast().paramValue(), .001f);
        assertEquals(.4f, node.params[0]);
    }

    @Test
    void wiredYAndUnmovedPressDoNotEchoOnRelease() {
        wire(1);
        click(8, padY + 4);
        editor.finishCustomWidgetDrag(graph);
        assertEquals(List.of(0), sent.stream().map(GraphOp::paramIndex).toList());
    }

    @Test
    void newlyWiredSliderStopsPendingWrite() {
        click(80, sliderY + 8);
        assertTrue(editor.mouseDragged(120, sliderY + 8, 0, 40, 0));
        wire(2);
        editor.finishCustomWidgetDrag(graph);
        assertEquals(1, sent.size());
    }

    @Test
    void sliderUsesDrawnTrackForPressAndDrag() {
        assertEquals(6 + (2 + CustomPad.PAD_ROWS + 1) * 18, SpatialIndex.customEditContentHeight(SPEC));
        int width = NodeRenderer.nw(node) - 8;
        int x0 = EditWidgetGeometry.sliderTrackX0(4, width);
        int x1 = EditWidgetGeometry.sliderTrackX1(4, width);
        click(x0, sliderY + 8);
        assertEquals(-512f, sent.getFirst().paramValue());
        int mid = (x0 + x1) / 2;
        assertTrue(editor.mouseDragged(mid, sliderY + 8, 0, mid - x0, 0));
        editor.finishCustomWidgetDrag(graph);
        assertEquals(EditWidgetGeometry.sliderValueAt(SPEC.ui().widgets().getFirst(), mid, x0, x1),
            sent.getLast().paramValue());
    }
}
