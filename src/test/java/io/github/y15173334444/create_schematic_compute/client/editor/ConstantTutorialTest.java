package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Port;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Wire;
import io.github.y15173334444.create_schematic_compute.client.editor.WireGeometry.Pt;
import io.github.y15173334444.create_schematic_compute.graph.GraphEvaluator;
import org.junit.jupiter.api.Test;

import java.util.Comparator;
import java.util.List;
import java.util.Map;

import static io.github.y15173334444.create_schematic_compute.client.editor.BasicTutorials.CONSTANT;
import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.CONST;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER;

/** 指南第 1 项。只在测试中求值示例图副本。 / Guide entry 1. Evaluate preview copies only in tests. */
class ConstantTutorialTest {
    private static final List<TutorialUi.Layout> LAYOUTS = List.of(
        new TutorialUi.Layout(320, 240), new TutorialUi.Layout(854, 480));
    private static final Port VALUE = new Port(CONST.id, "float:0");
    private static final Port TWELVE = new Port("twelve", "float:0");
    private static final Port NEGATIVE = new Port("negative", "float:0");

    private static TutorialCanvas canvas(TutorialUi.Layout layout) {
        var canvas = new TutorialCanvas(null, CONSTANT);
        var area = layout.canvas();
        canvas.layout(area.x(), area.y(), area.w(), area.h());
        return canvas;
    }

    private static void clickFocus(TutorialCanvas canvas, TutorialLesson lesson) {
        canvas.preview(lesson);
        var p = canvas.attention(lesson, 0, 0, true);
        assertTrue(canvas.click(p.x(), p.y(), 0, lesson));
        canvas.release(p.x(), p.y(), 0, lesson);
    }

    @Test
    void manualPracticeStartsAtOneAndCommitsTheDecimalOnEnter() {
        for (var layout : LAYOUTS) {
            var lesson = new TutorialLesson(CONSTANT);
            var canvas = canvas(layout);
            var panel = canvas.preview(lesson);
            var node = panel.nodes.getFirst();
            assertEquals(CONST, node.type);
            assertEquals(1f, node.params[0]);
            clickFocus(canvas, lesson);
            lesson.tick(TutorialLesson.DEMO_MS);
            assertEquals(PANEL_RESULT, lesson.phase());
            assertEquals(7.5f, canvas.preview(lesson).nodes.getFirst().params[0]);
            lesson.advance();
            lesson.practice();
            clickFocus(canvas, lesson);
            clickFocus(canvas, lesson);
            canvas.panelTyped('7', lesson);
            assertEquals(1f, node.params[0]);
            assertTrue(canvas.panelKey(GLFW_KEY_ENTER, 0, lesson));
            assertEquals(TutorialMotion.RETRY, lesson.motion());
            clickFocus(canvas, lesson);
            for (char c : "7.5".toCharArray()) canvas.panelTyped(c, lesson);
            assertEquals(PANEL_PRACTICE, lesson.phase());
            assertEquals(7f, node.params[0]);
            assertTrue(canvas.panelKey(GLFW_KEY_ENTER, 0, lesson));
            assertEquals(PANEL_PASSED, lesson.phase());
            assertEquals(7.5f, node.params[0]);
            lesson.advance();
            assertNotSame(panel, canvas.preview(lesson));
            check(canvas, lesson, null, "7.5");
        }
    }

    @Test
    void skippingAndReplayingKeepTheManualFallbackUnderTheWire() {
        for (var layout : LAYOUTS) {
            var lesson = new TutorialLesson(CONSTANT);
            var canvas = canvas(layout);
            lesson.skipPanel();
            check(canvas, lesson, null, "7.5");
            for (var line : CONSTANT.intro()) lesson.advance();
            assertEquals(new Wire(TWELVE, VALUE), lesson.demoWire());
            lesson.tick(TutorialLesson.DEMO_MS);
            assertEquals(RESULT, lesson.phase());
            check(canvas, lesson, TWELVE, "12");
            lesson.replay();
            check(canvas, lesson, null, "7.5");
            lesson.skipDemo();
            lesson.advance();
            lesson.practice();
            assertEquals(PRACTICE, lesson.phase());
            check(canvas, lesson, null, "7.5");

            var pin = canvas.pinCenter(VALUE, true);
            assertTrue(layout.canvas().has(pin.x(), pin.y()));
            assertTrue(pin.x() > canvas.input(VALUE).x());
            // 三个常量布局相同。把参数方块平移到助手上，确认它仍只读。
            // All three nodes share one layout. The corresponding square on a helper stays read-only.
            var out = canvas.output(VALUE);
            int cue = lesson.cue();
            for (var source : List.of(TWELVE, NEGATIVE)) {
                var helper = canvas.output(source.equals(TWELVE) ? NEGATIVE : TWELVE);
                var other = new Pt(helper.x() + pin.x() - out.x(), helper.y() + pin.y() - out.y());
                assertTrue(layout.canvas().has(other.x(), other.y()));
                drag(canvas, lesson, source, other);
                assertEquals(cue, lesson.cue());
                assertTrue(lesson.connections().isEmpty());
            }

            drag(canvas, lesson, NEGATIVE, pin);
            assertEquals(PRACTICE, lesson.phase());
            assertEquals(TutorialMotion.RETRY, lesson.motion());
            check(canvas, lesson, NEGATIVE, "-3");
            drag(canvas, lesson, TWELVE, pin);
            check(canvas, lesson, NEGATIVE, "-3");
            assertTrue(canvas.deleteHovered(pin.x(), pin.y(), lesson));
            check(canvas, lesson, null, "7.5");
            drag(canvas, lesson, TWELVE, pin);
            assertEquals(PASSED, lesson.phase());
            check(canvas, lesson, TWELVE, "12");
        }
    }

    private static void drag(TutorialCanvas canvas, TutorialLesson lesson, Port source, Pt end) {
        var start = canvas.pinCenter(source, false);
        assertTrue(canvas.click(start.x(), start.y(), 0, lesson));
        assertTrue(canvas.dragging());
        canvas.drag(end.x(), end.y(), 0, end.x() - start.x(), end.y() - start.y());
        canvas.release(end.x(), end.y(), 0, lesson);
        assertFalse(canvas.dragging());
    }

    private static void check(TutorialCanvas canvas, TutorialLesson lesson, Port source, String readout) {
        assertEquals(source == null ? Map.of() : Map.of(VALUE, source), lesson.connections());
        assertEquals(readout, lesson.readout());
        var preview = canvas.preview(lesson);
        assertTrue(preview.isIsolatedPreview());
        assertEquals(lesson.connections().size(), preview.connections.size());
        var graph = preview.copy();
        var target = graph.nodes.stream().max(Comparator.comparingDouble(n -> n.x)).orElseThrow();
        assertEquals(CONST, target.type);
        assertEquals(0, target.functionalInputs());
        assertEquals(VALUE.pinId(), target.inputPinId(target.paramPinIndex(0)));
        assertEquals(source != null, graph.hasInputConnection(target.id, target.paramPinIndex(0)));
        var evaluator = new GraphEvaluator(graph);
        evaluator.evaluate(List.of(), Map.of(), .05f);
        assertEquals(Float.parseFloat(readout), evaluator.getNodeOutput(target.id, 0));
        assertEquals(7.5f, target.params[0]);
    }
}
