package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Port;
import io.github.y15173334444.create_schematic_compute.client.editor.WireGeometry.Pt;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER;

/** 在教程画布上手填分量、接线和删线。 / Edit components, wire and delete through the tutorial canvas. */
class VectorTutorialInteractionTest {
    private static final List<TutorialUi.Layout> LAYOUTS = List.of(
        new TutorialUi.Layout(320, 240), new TutorialUi.Layout(854, 480), new TutorialUi.Layout(1280, 720));

    private static final class Exercise {
        final NodeTutorial course;
        final TutorialCanvas canvas;
        final TutorialLesson lesson;
        final TutorialUi.Box area;

        Exercise(NodeType type, TutorialUi.Layout layout) {
            course = TutorialRegistry.builtIn(type);
            assertNotNull(course, type.id);
            assertEquals(type.id, course.target());
            lesson = new TutorialLesson(course);
            canvas = new TutorialCanvas(null, course);
            area = layout.canvas();
            canvas.layout(area.x(), area.y(), area.w(), area.h());
        }

        Port axis(int row) { return new Port(course.target(), "float:" + row); }

        Port constant(float value) {
            var source = course.nodes().stream().filter(n -> n.typeId().equals(CONST.id) && n.value() == value)
                .findFirst().orElseThrow();
            return new Port(source.key(), "float:0");
        }

        void clickFocus() {
            canvas.preview(lesson);
            var p = canvas.attention(lesson, 0, 0, true);
            assertTrue(canvas.click(p.x(), p.y(), 0, lesson));
            canvas.release(p.x(), p.y(), 0, lesson);
        }

        void enter(char digit) {
            clickFocus();
            var node = canvas.preview(lesson).nodes.getFirst();
            var old = node.params.clone();
            canvas.panelTyped(digit, lesson);
            assertArrayEquals(old, node.params);
            assertTrue(canvas.panelKey(GLFW_KEY_ENTER, 0, lesson));
        }

        void practice() {
            assertEquals(INTRO, lesson.phase());
            for (var line : course.intro()) lesson.advance();
            lesson.skipDemo();
            assertEquals(RESULT, lesson.phase());
            checkWires();
            lesson.advance();
            lesson.practice();
            assertEquals(PRACTICE, lesson.phase());
            assertEquals(TutorialGraphs.wiring(course.initial()), lesson.connections());
            checkWires();
        }

        void drag(Port from, Port to) { drag(from, canvas.pinCenter(to, true)); }

        void drag(Port from, Pt end) {
            var start = canvas.pinCenter(from, false);
            assertTrue(area.has(start.x(), start.y()));
            assertTrue(area.has(end.x(), end.y()));
            assertTrue(canvas.click(start.x(), start.y(), 0, lesson));
            assertTrue(canvas.dragging());
            canvas.drag(end.x(), end.y(), 0, end.x() - start.x(), end.y() - start.y());
            canvas.release(end.x(), end.y(), 0, lesson);
            assertFalse(canvas.dragging());
            checkWires();
        }

        void remove(Port input) {
            var p = canvas.pinCenter(input, true);
            assertTrue(canvas.deleteHovered(p.x(), p.y(), lesson));
            checkWires();
        }

        void checkWires() {
            assertEquals(lesson.connections().size(), canvas.preview(lesson).connections.size());
        }
    }

    @Test
    void manualComponentsSurviveWrongAxisWiresAndDeletion() {
        for (var layout : LAYOUTS) {
            var ex = new Exercise(VEC3_CONST, layout);
            var panel = ex.canvas.preview(ex.lesson);
            var node = panel.nodes.getFirst();
            assertArrayEquals(new float[]{0, 0, 0}, node.params);
            ex.clickFocus();
            ex.lesson.skipDemo();
            assertEquals(PANEL_RESULT, ex.lesson.phase());
            assertArrayEquals(new float[]{3, 4, 0}, ex.canvas.preview(ex.lesson).nodes.getFirst().params);
            ex.lesson.advance();
            ex.lesson.practice();
            ex.clickFocus();
            assertArrayEquals(new float[]{0, 0, 0}, node.params);
            ex.enter('3');
            assertArrayEquals(new float[]{3, 0, 0}, node.params);
            ex.enter('5');
            assertEquals(PANEL_PRACTICE, ex.lesson.phase());
            assertEquals(TutorialMotion.RETRY, ex.lesson.motion());
            ex.enter('4');
            assertEquals(PANEL_PASSED, ex.lesson.phase());
            assertArrayEquals(new float[]{3, 4, 0}, node.params);
            ex.lesson.advance();
            ex.practice();
            assertNotSame(panel, ex.canvas.preview(ex.lesson));
            var twelve = ex.constant(12);
            for (int row : List.of(0, 1)) {
                ex.drag(twelve, ex.axis(row));
                assertEquals(PRACTICE, ex.lesson.phase());
                assertEquals(twelve, ex.lesson.source(ex.axis(row)));
                assertEquals(row == 0 ? "(12, 4, 0)" : "(3, 12, 0)", ex.lesson.readout());
                ex.remove(ex.axis(row));
                assertTrue(ex.lesson.connections().isEmpty());
                assertEquals("(3, 4, 0)", ex.lesson.readout());
            }
            ex.drag(twelve, ex.axis(2));
            assertEquals(PASSED, ex.lesson.phase());
            assertEquals("(3, 4, 12)", ex.lesson.readout());
        }
    }

    @Test
    void joinAcceptsAllSixOrders() {
        var orders = List.of(List.of(0, 1, 2), List.of(0, 2, 1), List.of(1, 0, 2),
            List.of(1, 2, 0), List.of(2, 0, 1), List.of(2, 1, 0));
        var values = List.of(3, 4, 12);
        for (var layout : LAYOUTS) for (var order : orders) {
            var ex = new Exercise(VEC3_JOIN, layout);
            ex.practice();
            for (int row : order) {
                assertEquals(PRACTICE, ex.lesson.phase());
                var source = ex.constant(values.get(row));
                ex.drag(source, ex.axis(row));
                assertEquals(source, ex.lesson.source(ex.axis(row)));
            }
            assertEquals(PASSED, ex.lesson.phase());
            assertEquals("(3, 4, 12)", ex.lesson.readout());
        }
    }

    @Test
    void splitKeepsItsVectorWhileTheProbeMovesBetweenComponents() {
        for (var layout : LAYOUTS) {
            var ex = new Exercise(VEC3_SPLIT, layout);
            var feed = ex.course.initial().getFirst();
            var probe = ex.course.demo().getFirst().wire().to();
            ex.practice();
            var graph = ex.canvas.preview(ex.lesson);
            var trace = graph.findNode(graph.firstNodeIdOfType(DEBUG_PROBE));
            assertArrayEquals(new float[]{3, 4, 12}, graph.findNode(graph.firstNodeIdOfType(VEC3_CONST)).params);
            float spacing = ex.canvas.output(ex.axis(1)).y() - ex.canvas.output(ex.axis(0)).y();
            assertTrue(NodeRenderer.detailText(spacing / NodeRenderer.PH, false));
            ex.remove(feed.to());
            assertEquals(Map.of(feed.to(), feed.from()), ex.lesson.connections());
            ex.drag(feed.from(), probe);
            assertEquals(ex.course.practice().invalid(), ex.lesson.lineKey());
            assertEquals(Map.of(feed.to(), feed.from()), ex.lesson.connections());
            for (int row : List.of(0, 2)) {
                ex.drag(ex.axis(row), probe);
                assertEquals(PRACTICE, ex.lesson.phase());
                assertEquals(row == 0 ? "X  3" : "Z  12", ex.lesson.readout());
                ex.drag(ex.axis(1), probe);
                assertEquals(ex.axis(row), ex.lesson.source(probe));
                ex.remove(probe);
                assertEquals(Map.of(feed.to(), feed.from()), ex.lesson.connections());
                assertEquals(0, trace.probeCount);
                assertEquals("", ex.lesson.readout());
            }
            ex.drag(ex.axis(1), probe);
            assertEquals(PASSED, ex.lesson.phase());
            assertEquals("Y  4", ex.lesson.readout());
        }
    }

    @Test
    void scaleRejectsMixedPinsAndKeepsTheVectorWhenChangingTheFactor() {
        for (var layout : LAYOUTS) {
            var ex = new Exercise(VEC3_SCALE, layout);
            ex.practice();
            var vector = ex.course.nodes().stream().filter(n -> n.typeId().equals(VEC3_CONST.id))
                .findFirst().orElseThrow();
            var source = new Port(vector.key(), "vec3:0");
            var input = new Port(VEC3_SCALE.id, "vec3:0");
            var k = new Port(VEC3_SCALE.id, "float:1");
            assertTrue(ex.lesson.connections().isEmpty());
            ex.drag(source, k);
            assertEquals(ex.course.practice().invalid(), ex.lesson.lineKey());
            assertTrue(ex.lesson.connections().isEmpty());
            ex.drag(ex.constant(-2), input);
            assertEquals(ex.course.practice().invalid(), ex.lesson.lineKey());
            assertTrue(ex.lesson.connections().isEmpty());

            // 用缩放节点的两端还原倍率，试接左侧辅助向量的三个只读参数框。
            // Infer zoom from the Scale node and try the three read-only fields on its vector source.
            var graph = ex.canvas.preview(ex.lesson);
            var helper = graph.findNode(graph.firstNodeIdOfType(VEC3_CONST));
            assertArrayEquals(new float[]{3, 4, 0}, helper.params);
            assertEquals(0, TutorialGraphs.visibleInputs(helper, ex.course, vector));
            var scale = graph.findNode(graph.firstNodeIdOfType(VEC3_SCALE));
            float zoom = (ex.canvas.output(input).x() - ex.canvas.input(input).x()) / NodeRenderer.nw(scale);
            var out = ex.canvas.output(source);
            float x = out.x() - (NodeRenderer.nw(helper) - EditAreaGeometry.paramPinX()) * zoom;
            float top = out.y() - NodeRenderer.pinRowY(0) * zoom;
            int cue = ex.lesson.cue();
            for (int row = 0; row < 3; row++) {
                ex.drag(ex.constant(-2), new Pt(x, top + EditAreaGeometry.paramPinY(helper, row, zoom) * zoom));
                assertEquals(cue, ex.lesson.cue());
                assertTrue(ex.lesson.connections().isEmpty());
            }

            ex.drag(source, input);
            ex.drag(ex.constant(.5f), k);
            assertEquals(PRACTICE, ex.lesson.phase());
            assertEquals("(1.5, 2, 0)", ex.lesson.readout());
            ex.drag(ex.constant(-2), k);
            assertEquals(ex.constant(.5f), ex.lesson.source(k));
            ex.remove(k);
            assertEquals(Map.of(input, source), ex.lesson.connections());
            ex.drag(ex.constant(-2), k);
            assertEquals(PASSED, ex.lesson.phase());
            assertEquals("(-6, -8, 0)", ex.lesson.readout());
        }
    }

    @Test
    void swappedSourcesPassOnlyForAdditionAndDotProduct() {
        for (var type : List.of(VEC3_ADD, VEC3_SUB, VEC3_DOT, VEC3_CROSS)) {
            var ex = new Exercise(type, LAYOUTS.getFirst());
            ex.practice();
            var a = ex.course.demo().getFirst().wire();
            var b = ex.course.demo().getLast().wire();
            ex.drag(b.from(), a.to());
            assertEquals(PRACTICE, ex.lesson.phase());
            if (type == VEC3_DOT) assertEquals("0", ex.lesson.readout());
            ex.drag(a.from(), b.to());
            if (type == VEC3_ADD || type == VEC3_DOT) {
                assertEquals(PASSED, ex.lesson.phase());
                assertEquals(TutorialMotion.CURIOUS, ex.lesson.motion());
                assertEquals(type == VEC3_ADD ? "(4, 6, 3)" : "0", ex.lesson.readout());
            } else {
                assertEquals(PRACTICE, ex.lesson.phase());
                assertEquals(TutorialMotion.RETRY, ex.lesson.motion());
                assertEquals(type == VEC3_SUB ? "(-2, -2, 3)" : "(0, 0, -1)", ex.lesson.readout());
                ex.remove(a.to());
                assertEquals(Map.of(b.to(), a.from()), ex.lesson.connections());
                ex.remove(b.to());
                ex.drag(a.from(), a.to());
                ex.drag(b.from(), b.to());
                assertEquals(PASSED, ex.lesson.phase());
                assertEquals(type == VEC3_SUB ? "(2, 2, -3)" : "(0, 0, 1)", ex.lesson.readout());
            }
        }
    }

    @Test
    void zeroVectorAndUnwiredInputGiveTheSameReadingButDifferentFeedback() {
        for (var type : List.of(VEC3_LENGTH, VEC3_NORMALIZE)) {
            var ex = new Exercise(type, LAYOUTS.getFirst());
            ex.practice();
            var goal = ex.course.demo().getFirst().wire();
            var zero = ex.course.nodes().stream().filter(n -> n.typeId().equals(VEC3_CONST.id)
                && !n.key().equals(goal.from().node())).findFirst().orElseThrow();
            String empty = ex.lesson.readout();
            ex.drag(new Port(zero.key(), "vec3:0"), goal.to());
            assertEquals(PRACTICE, ex.lesson.phase());
            assertEquals(empty, ex.lesson.readout());
            assertEquals(TutorialMotion.RETRY, ex.lesson.motion());
            ex.remove(goal.to());
            assertEquals(empty, ex.lesson.readout());
            assertEquals(TutorialMotion.LISTEN, ex.lesson.motion());
            ex.drag(goal.from(), goal.to());
            assertEquals(PASSED, ex.lesson.phase());
        }
    }

    @Test
    void otherVectorLessonsAcceptTheDemonstratedWiresInReverseOrder() {
        for (var layout : LAYOUTS) {
            for (var type : List.of(VEC3_ADD, VEC3_SUB, VEC3_DOT, VEC3_CROSS, VEC3_LENGTH, VEC3_NORMALIZE)) {
                var ex = new Exercise(type, layout);
                ex.practice();
                for (var step : ex.course.demo().reversed()) ex.drag(step.wire().from(), step.wire().to());
                assertEquals(PASSED, ex.lesson.phase(), type.id);
            }
        }
    }
}
