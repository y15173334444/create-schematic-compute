package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Port;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Wire;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.RELAY_A;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.RELAY_B;
import static org.junit.jupiter.api.Assertions.*;

/** 第 91、92 项。按画布引脚拖线，核对触点来源和两种输出布局。
 *  Entries 91 and 92. Drag between canvas pins and check the contact source and both output layouts. */
class RelayTutorialInteractionTest {
    private static final String LINE = TutorialUi.PREFIX + "line.relay.";

    @Test
    void relayARequiresOneEvenThoughEightAlsoSelectsB() {
        exercise(RELAY_A, 1, "A 8 · B 0", "A 0 · B -3");
    }

    @Test
    void relayBRequiresHalfEvenThoughNegativeThreeAlsoSelectsA() {
        exercise(RELAY_B, .5f, "8", "-3");
    }

    private static void exercise(NodeType type, float goal, String low, String high) {
        var course = TutorialRegistry.builtIn(type);
        var a = new Port(type.id, "float:0");
        var b = new Port(type.id, "float:1");
        var contact = new Port(type.id, "float:2");
        var fixed = Map.of(a, source(course, 8), b, source(course, -3));
        var correct = source(course, goal);
        var solved = Map.of(a, fixed.get(a), b, fixed.get(b), contact, correct);
        String result = goal > .5f ? high : low;
        for (var layout : List.of(new TutorialUi.Layout(320, 240), new TutorialUi.Layout(854, 480))) {
            var lesson = new TutorialLesson(course);
            var canvas = new TutorialCanvas(null, course);
            var area = layout.canvas();
            canvas.layout(area.x(), area.y(), area.w(), area.h());
            assertEquals(INTRO, lesson.phase());
            check(canvas, lesson, fixed, low);
            for (var line : course.intro()) lesson.advance();
            assertEquals(new Wire(correct, contact), lesson.demoWire());
            lesson.tick(TutorialLesson.DEMO_MS);
            assertEquals(RESULT, lesson.phase());
            check(canvas, lesson, solved, result);
            lesson.replay();
            assertEquals(DEMO, lesson.phase());
            check(canvas, lesson, fixed, low);
            lesson.skipDemo();
            assertEquals(RESULT, lesson.phase());
            check(canvas, lesson, solved, result);
            lesson.advance();
            assertEquals(INVITE, lesson.phase());
            lesson.practice();
            assertEquals(PRACTICE, lesson.phase());
            assertEquals(contact, lesson.focusInput());
            check(canvas, lesson, fixed, low);

            for (var input : List.of(a, b)) {
                drag(canvas, lesson, correct, input);
                assertEquals(LINE + "fixed", lesson.lineKey());
                check(canvas, lesson, fixed, low);
                remove(canvas, lesson, input);
                assertEquals(LINE + "fixed", lesson.lineKey());
                check(canvas, lesson, fixed, low);
            }

            // 读数相同也要按任务指定的触点接线。 / Equal readouts still require the requested contact source.
            for (float value : new float[]{8, -3, .5f, 1}) {
                if (value == goal) continue;
                var wrong = source(course, value);
                var attempt = Map.of(a, fixed.get(a), b, fixed.get(b), contact, wrong);
                String reading = value > .5f ? high : low;
                drag(canvas, lesson, wrong, contact);
                assertEquals(PRACTICE, lesson.phase());
                feedback(lesson, TutorialMotion.RETRY);
                check(canvas, lesson, attempt, reading);
                drag(canvas, lesson, correct, contact);
                assertEquals(LINE + "occupied", lesson.lineKey());
                check(canvas, lesson, attempt, reading);
                remove(canvas, lesson, contact);
                feedback(lesson, TutorialMotion.LISTEN);
                check(canvas, lesson, fixed, low);
            }
            drag(canvas, lesson, correct, contact);
            assertEquals(PASSED, lesson.phase());
            feedback(lesson, TutorialMotion.CORRECT);
            check(canvas, lesson, solved, result);
        }
    }

    private static Port source(NodeTutorial course, float value) {
        var node = course.nodes().stream().filter(n -> n.value() == value).findFirst().orElseThrow();
        return new Port(node.key(), "float:0");
    }

    private static void feedback(TutorialLesson lesson, TutorialMotion motion) {
        var scene = lesson.course().scenes().stream()
            .filter(s -> TutorialGraphs.wiring(s.wires()).equals(lesson.connections())).findFirst().orElseThrow();
        assertEquals(scene.dialogue(), lesson.lineKey());
        assertEquals(motion, lesson.motion());
    }

    private static void check(TutorialCanvas canvas, TutorialLesson lesson, Map<Port, Port> wires, String readout) {
        assertEquals(wires, lesson.connections());
        assertEquals(wires.size(), canvas.preview(lesson).connections.size());
        assertEquals(readout, lesson.readout());
    }

    private static void drag(TutorialCanvas canvas, TutorialLesson lesson, Port source, Port input) {
        var start = canvas.pinCenter(source, false);
        var end = canvas.pinCenter(input, true);
        assertTrue(canvas.click(start.x(), start.y(), 0, lesson));
        assertTrue(canvas.dragging());
        canvas.release(end.x(), end.y(), 0, lesson);
        assertFalse(canvas.dragging());
    }

    private static void remove(TutorialCanvas canvas, TutorialLesson lesson, Port input) {
        var end = canvas.pinCenter(input, true);
        assertTrue(canvas.deleteHovered(end.x(), end.y(), lesson));
    }
}
