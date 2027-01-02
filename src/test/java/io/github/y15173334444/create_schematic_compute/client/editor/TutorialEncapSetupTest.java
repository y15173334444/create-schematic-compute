package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import org.junit.jupiter.api.Test;

import java.util.List;

import static io.github.y15173334444.create_schematic_compute.client.editor.ScreenTransform.px;
import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.DEMO_MS;
import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.*;
import static org.junit.jupiter.api.Assertions.*;

/** 验证示例图切换、真实内线与镜头，无需创建游戏屏幕。
 *  Check preview scope, actual inner wires and camera movement without a game screen. */
class TutorialEncapSetupTest {
    private static final TutorialUi.Box SMALL = new TutorialUi.Layout(320, 240).canvas();

    private static void assertBox(GraphNode box) {
        assertEquals(ENCAPSULATION, box.type);
        var child = box.subGraph;
        assertTrue(child.isIsolatedPreview());
        assertEquals(List.of(ENCAP_INPUT, VEC3_LENGTH, ENCAP_OUTPUT),
            child.nodes.stream().map(n -> n.type).toList());
        var in = child.nodes.getFirst();
        var out = child.nodes.getLast();
        assertEquals("V", box.inputLabel(0));
        assertEquals("L", box.outputLabel(0));
        assertEquals("vec3:" + in.id, box.inputPinId(0));
        assertEquals("float:" + out.id, box.outputPinId(0));
        assertEquals(2, child.connections.size());
        for (var wire : child.connections) {
            boolean first = wire.toId == child.nodes.get(1).id;
            String pin = first ? "vec3:0" : "float:0";
            assertEquals(first ? in.id : child.nodes.get(1).id, wire.fromId);
            assertEquals(first ? child.nodes.get(1).id : out.id, wire.toId);
            assertEquals(pin, wire.fromPinId);
            assertEquals(pin, wire.toPinId);
        }
    }

    @Test
    void arrowEntersWiredChildAndReplayRestartsAtItsInput() {
        var course = TutorialRegistry.builtIn(ENCAPSULATION);
        var lesson = new TutorialLesson(course);
        var canvas = new TutorialCanvas(null, course);
        canvas.layout(SMALL.x(), SMALL.y(), SMALL.w(), SMALL.h());
        var lines = TutorialEncapSetup.lines();
        var parent = canvas.preview(lesson);
        assertTrue(parent.isIsolatedPreview());
        assertEquals(1, parent.nodes.size());
        assertTrue(parent.connections.isEmpty());
        var box = parent.nodes.getFirst();
        assertBox(box);
        assertEquals(PANEL_OPEN, lesson.phase());
        assertEquals(lines.getFirst().dialogue(), lesson.lineKey());

        var arrow = canvas.attention(lesson, 0, 0, true);
        assertTrue(SMALL.has(arrow.x(), arrow.y()));
        assertTrue(canvas.click(arrow.x(), arrow.y(), 0, lesson));
        canvas.release(arrow.x(), arrow.y(), 0, lesson);
        assertEquals(PANEL_DEMO, lesson.phase());
        assertEquals(lines.get(1).dialogue(), lesson.lineKey());
        assertSame(box.subGraph, canvas.preview(lesson));
        var start = canvas.attention(lesson, 0, 0, true);
        lesson.tick(DEMO_MS / 2);
        assertSame(box.subGraph, canvas.preview(lesson));
        var middle = canvas.attention(lesson, 0, 0, true);
        lesson.tick(DEMO_MS / 2);
        assertEquals(PANEL_RESULT, lesson.phase());
        assertEquals(lines.getLast().dialogue(), lesson.lineKey());
        assertSame(box.subGraph, canvas.preview(lesson));
        var end = canvas.attention(lesson, 0, 0, true);
        assertTrue(start.x() < middle.x() && middle.x() < end.x());

        canvas.scroll(end.x(), end.y(), 4);
        lesson.replay();
        assertSame(box.subGraph, canvas.preview(lesson));
        assertEquals(start, canvas.attention(lesson, 0, 0, true));
        lesson.skipDemo();
        lesson.tick(10 * DEMO_MS);
        assertSame(box.subGraph, canvas.preview(lesson));
        assertEquals(end, canvas.attention(lesson, 0, 0, true));
        lesson.advance();
        assertEquals(INTRO, lesson.phase());
        assertFreshWiring(canvas.preview(lesson), parent);
    }

    @Test
    void dialogueCanSkipEitherBeforeEnteringOrWhileInside() {
        for (boolean enter : List.of(false, true)) {
            var course = TutorialRegistry.builtIn(ENCAPSULATION);
            var lesson = new TutorialLesson(course);
            var canvas = new TutorialCanvas(null, course);
            var parent = canvas.preview(lesson);
            if (enter) {
                lesson.advance();
                assertSame(parent.nodes.getFirst().subGraph, canvas.preview(lesson));
            }
            lesson.skipPanel();
            assertEquals(INTRO, lesson.phase());
            assertFreshWiring(canvas.preview(lesson), parent);
        }
    }

    private static void assertFreshWiring(NodeGraph wiring, NodeGraph parent) {
        assertTrue(wiring.isIsolatedPreview());
        assertNotSame(parent, wiring);
        var box = wiring.nodes.stream().filter(n -> n.type == ENCAPSULATION).findFirst().orElseThrow();
        var earlier = parent.nodes.getFirst().subGraph;
        assertNotSame(earlier, box.subGraph);
        var first = earlier.connections.getFirst();
        assertTrue(earlier.removeConnectionByPinIds(first.fromId, first.fromPinId, first.toId, first.toPinId));
        assertBox(box);
    }

    @Test
    void resizeAndZoomOutKeepNamesAndBothHorizontalWiresInView() {
        var lesson = new TutorialLesson(TutorialRegistry.builtIn(ENCAPSULATION));
        var panel = new TutorialEncapSetup(null);
        lesson.advance();
        var child = panel.sync(lesson);
        for (var area : List.of(SMALL, new TutorialUi.Layout(854, 480).canvas(), SMALL)) {
            panel.layout(area);
            panel.zoom(area.w() / 2f, area.h() / 2f, 1.4, true);
            panel.zoom(area.w() / 2f, area.h() / 2f, -12, false);
            assertTrue(NodeRenderer.detailText(panel.zoom, false));
            for (var n : child.nodes) {
                var b = panel.box(px(n.x), px(n.y), NodeRenderer.nw(n), px(NodeRenderer.nh(n)));
                assertTrue(area.has(b.x(), b.y() - 15));
                assertTrue(area.has(b.right(), b.bottom()));
            }
            for (var wire : child.connections) {
                var from = WireGeometry.fromAnchor(child.findNode(wire.fromId), wire.fromPin, panel.zoom);
                var to = WireGeometry.toAnchor(child.findNode(wire.toId), wire.toPin, panel.zoom);
                assertTrue(from.x() < to.x());
                assertEquals(from.y(), to.y());
            }
        }
    }
}
