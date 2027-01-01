package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.CustomNodeType;
import io.github.y15173334444.create_schematic_compute.api.CustomNodeType.CustomParam;
import io.github.y15173334444.create_schematic_compute.api.CustomNodeUi;
import io.github.y15173334444.create_schematic_compute.api.CustomPad;
import io.github.y15173334444.create_schematic_compute.api.CustomWidget;
import io.github.y15173334444.create_schematic_compute.api.NodeBodySpec;
import io.github.y15173334444.create_schematic_compute.graph.CustomNodeRegistry;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.SpatialIndex;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.IntStream;

import static io.github.y15173334444.create_schematic_compute.api.CustomNodeType.CustomParam.ParamKind.*;
import static org.junit.jupiter.api.Assertions.*;

/** 不启动客户端，直接核对编辑区局部坐标及示例参数。 / Check local coordinates and example values without a client. */
class TutorialPanelControlsTest {
    private GraphNode node;
    private TutorialPanelControls panel;

    private void open(CustomNodeType spec) {
        CustomNodeRegistry.register(spec);
        node = new NodeGraph().addNode(NodeType.CUSTOM, spec.id(), 0, 0);
        panel = new TutorialPanelControls(node);
    }

    private void mixed() {
        open(new CustomNodeType("tutorial:controls", "Controls", List.of(), List.of(), List.of(
            new CustomParam("on", BOOL), new CustomParam("x", NUMBER, false),
            new CustomParam("title", TEXT), new CustomParam("gain", NUMBER),
            new CustomParam("y", NUMBER, false, 5), new CustomParam("step", NUMBER, false),
            new CustomParam("mode", NUMBER, false)),
            new CustomNodeUi(new NodeBodySpec(36, 28), List.of(
                CustomWidget.slider("gain", 0, 4, 0.25f), CustomWidget.stepper("step", -2),
                CustomWidget.cycler("mode", 3)), List.of(new CustomPad("x", "y", -1, -1, -2, 2, 0, 10)))));
    }

    @AfterEach
    void clear() { CustomNodeRegistry.clearForTests(); }

    private void click(String key, float value) {
        var p = panel.target(key, value);
        int x = Math.round(p.x()), y = Math.round(p.y());
        assertTrue(panel.press(x, y, key));
        assertTrue(panel.dragging());
        assertTrue(panel.release(x, y));
        assertFalse(panel.dragging());
        assertFalse(panel.release(x, y));
    }

    @Test
    void groupedRowsUseBodyWidthAndOnlyTheCurrentControlResponds() {
        mixed();
        assertEquals(new TutorialUi.Box(4, 40, 168, 16), panel.bounds("on"));
        assertEquals(new TutorialUi.Box(4, 58, 168, 68), panel.bounds("x"));
        assertEquals(panel.bounds("x"), panel.bounds("y"));
        assertEquals(new TutorialUi.Box(4, 130, 168, 16), panel.bounds("gain"));
        assertNull(panel.bounds("title"));
        assertNull(panel.target("unknown", 1));
        assertFalse(panel.press(10, 42, "gain"));
        assertFalse(panel.press(10, 42, null));
        assertEquals(0, node.params[0]);
        click("on", 1);
        assertEquals(1, node.params[0]);
        click("on", 0);
        click("step", 2);
        assertEquals(2, node.params[5]);
        click("step", 0);
        assertEquals(0, node.params[5]);
        for (int next : new int[]{1, 2, 0}) {
            click("mode", next);
            assertEquals(next, node.params[6]);
        }
        assertEquals(0, node.params[0]);
    }

    @Test
    void sliderTracksThePointerUntilReleaseAndCancelDropsCapture() {
        mixed();
        assertEquals(3.25f, panel.snap("gain", 3.21f));
        click("gain", 3);
        assertEquals(3, node.params[3]);
        assertTrue(panel.press(4, 132, "gain"));
        assertEquals(0, node.params[3]);
        assertFalse(panel.press(10, 42, "on"));
        panel.drag(80, 500);
        assertEquals(1, node.params[3]);
        assertTrue(panel.release(400, -10));
        assertEquals(4, node.params[3]);
        assertTrue(panel.press(4, 132, "gain"));
        panel.cancel();
        assertFalse(panel.release(400, 132));
        assertEquals(0, node.params[3]);
    }

    @Test
    void padTargetsRetainTheOtherAxisAndDraggingMovesBothWithNorthPositive() {
        mixed();
        assertEquals(1, panel.snap("x", 1.017f), 0.0001);
        assertEquals(2.6, panel.snap("y", 2.59f), 0.0001);
        click("x", -2);
        assertEquals(-2, node.params[1]);
        assertEquals(5, node.params[4]);
        click("y", 10);
        assertEquals(-2, node.params[1]);
        assertEquals(10, node.params[4]);
        assertTrue(panel.press(88, 92, "y"));
        assertEquals(0, node.params[1]);
        assertEquals(5, node.params[4]);
        panel.drag(400, 500);
        assertEquals(2, node.params[1]);
        assertEquals(0, node.params[4]);
        assertTrue(panel.release(-10, -20));
        assertEquals(-2, node.params[1]);
        assertEquals(10, node.params[4]);
    }

    @Test
    void revealAndScrollbarRespectTheViewportAndScrollingNeverCompletesAStep() {
        var spec = new CustomNodeType("tutorial:long", "Long", List.of(), List.of(),
            IntStream.range(0, 24).mapToObj(i -> new CustomParam("b" + i, BOOL)).toList());
        open(spec);
        int view = SpatialIndex.customEditViewHeight(spec);
        assertFalse(panel.press(10, panel.bounds("b23").y(), "b23"));
        panel.reveal("b23");
        assertEquals(view, panel.bounds("b23").bottom());
        int scroll = panel.scroll();
        panel.reveal("b22");
        assertEquals(scroll, panel.scroll());
        click("b23", 1);
        assertEquals(1, node.params[23]);
        panel.reveal("b0");
        assertEquals(0, panel.scroll());
        assertTrue(panel.press(130, view - 7, "b0"));
        assertEquals(view, panel.scroll());
        assertFalse(panel.release(130, view - 7));
        panel.reset();
        assertTrue(panel.press(130, 7, "b0"));
        assertTrue(panel.dragging());
        panel.drag(130, 17);
        assertEquals(20, panel.scroll());
        assertFalse(panel.release(130, 300));
        assertEquals(EditWidgetGeometry.maxScroll(spec), panel.scroll());
        assertTrue(panel.press(130, view - 7, "b23"));
        panel.reset();
        assertFalse(panel.dragging());
        assertEquals(0, panel.scroll());
        assertEquals(0, node.params[0]);
    }
}
