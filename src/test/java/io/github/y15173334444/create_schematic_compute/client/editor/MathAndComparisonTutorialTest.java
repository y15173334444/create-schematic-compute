package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Port;
import io.github.y15173334444.create_schematic_compute.graph.GraphEvaluator;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialMotion.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.*;
import static org.junit.jupiter.api.Assertions.*;

class MathAndComparisonTutorialTest {
    private record Example(NodeType type, List<Float> constants, List<Float> demo, int goal) {}
    private static final List<Example> EXAMPLES = List.of(
        new Example(MOD, List.of(-5f, 3f), List.of(-5f, 3f), -2),
        new Example(POW, List.of(-2f, 3f), List.of(-2f, 3f), 8),
        new Example(ROOT, List.of(8f, 3f), List.of(8f, 3f), 2),
        new Example(ABS, List.of(-5f, 3f), List.of(-5f), 5),
        new Example(INTERP, List.of(8f, 3f), List.of(3f, 8f), 0),
        new Example(CEIL, List.of(-1.2f, 1.2f), List.of(-1.2f), -1),
        new Example(FLOOR, List.of(-1.2f, 1.2f), List.of(-1.2f), -2),
        new Example(GT, List.of(7f, 5f), List.of(7f, 5f), 1),
        new Example(LT, List.of(7f, 5f), List.of(5f, 7f), 1),
        new Example(EQ, List.of(0f, 0.005f, 0.01f), List.of(0f, 0.005f), 1),
        new Example(GE, List.of(7f, 5f), List.of(5f, 5f), 1),
        new Example(LE, List.of(7f, 5f), List.of(5f, 5f), 1)
    );
    private static final Map<NodeType, String> COMPARISONS = Map.of(GT, ">", LT, "<", EQ, "≈", GE, ">=", LE, "<=");

    private static Port source(NodeTutorial course, float value) {
        var node = course.nodes().stream().filter(n -> n.typeId().equals(CONST.id) && n.value() == value)
            .findFirst().orElseThrow();
        return new Port(node.key(), "float:0");
    }

    @Test
    void libraryAndCanvasOfferTheSameDemoWithReplaySkipAndOptionalPractice() {
        for (var ex : EXAMPLES) {
            var course = TutorialRegistry.find(ex.type, null);
            assertNotNull(course, ex.type.id);
            assertSame(course, TutorialController.resolve(true, 0, ex.type, null).course());
            assertSame(course, TutorialController.resolve(false, 7, ex.type, null).course());
            TutorialGraphs.validate(course, ex.type.id);
            var overlay = new TutorialOverlay(null, false, course);
            overlay.layout(427, 240);
            var lesson = overlay.lesson;
            var a = new Port(course.target(), "float:0");
            var b = new Port(course.target(), "float:1");
            boolean prewired = ex.type == MOD || ex.type == POW || ex.type == ROOT;
            var first = source(course, ex.demo.getFirst());
            var initial = prewired ? Map.of(a, first) : Map.<Port, Port>of();
            assertEquals(INTRO, lesson.phase());
            assertEquals(initial, lesson.connections());
            lesson.advance();
            assertEquals(PREDICT, lesson.phase());
            lesson.advance();
            assertEquals(DEMO, lesson.phase());
            if (!prewired) lesson.tick(TutorialLesson.DEMO_MS);
            assertEquals(Map.of(a, first), lesson.connections(), ex.type.id);
            if (ex.type.inputs == 2) {
                assertEquals(DEMO, lesson.phase());
                lesson.tick(TutorialLesson.DEMO_MS);
                assertEquals(source(course, ex.demo.getLast()), lesson.source(b));
            }
            assertEquals(RESULT, lesson.phase());
            var result = lesson.readout();
            var solution = Map.copyOf(lesson.connections());
            switch (ex.type) {
                case MOD -> assertEquals("-5 % 3 = -2", result);
                case POW -> assertEquals("|-2| ^ 3 = 8", result);
                case ROOT -> assertEquals("8 ^ (1/3) = 2", result);
                case INTERP -> assertEquals("A = 0  B = 5", result);
            }
            lesson.replay();
            assertEquals(DEMO, lesson.phase());
            assertEquals(initial, lesson.connections());
            lesson.skipDemo();
            assertEquals(RESULT, lesson.phase());
            assertEquals(solution, lesson.connections());
            assertEquals(result, lesson.readout());
            lesson.advance();
            assertEquals(INVITE, lesson.phase());
            var finish = new TutorialUi.Layout(427, 240).first();
            assertTrue(overlay.click(finish.x(), finish.y(), 0));
        }
    }

    @Test
    void everyWiringMatchesTheServerAndWrongAnswersCanBeRepaired() {
        for (var ex : EXAMPLES) {
            var course = TutorialRegistry.find(ex.type, null);
            assertEquals(ex.constants.size() + 1, course.nodes().size(), ex.type.id);
            var choices = new ArrayList<>(ex.constants);
            // EQ 的零常量与未接线读数相同，判题时必须区分。 / A wired zero and an open pin differ for EQ.
            choices.add(null);
            int states = ex.type.inputs == 1 ? choices.size() : choices.size() * choices.size();
            assertEquals(states, course.scenes().size(), ex.type.id);
            for (Float x : choices) for (Float y : choices) {
                if (ex.type.inputs == 1 && y != null) continue;
                checkWiring(ex, course, x, y);
            }
        }
    }

    private static void checkWiring(Example ex, NodeTutorial course, Float x, Float y) {
        String pair = ex.type + " A=" + x + ", B=" + y;
        var lesson = new TutorialLesson(course);
        lesson.advance();
        lesson.advance();
        lesson.skipDemo();
        var solution = Map.copyOf(lesson.connections());
        lesson.advance();
        lesson.practice();
        assertEquals(PRACTICE, lesson.phase(), pair);
        assertEquals(TutorialGraphs.wiring(course.initial()), lesson.connections(), pair);
        var canvas = new TutorialCanvas(null, course);
        canvas.layout(0, 21, 184, 186);
        clearWires(canvas, lesson);
        if (y != null) drag(canvas, lesson, source(course, y), new Port(course.target(), "float:1"));
        if (x != null) drag(canvas, lesson, source(course, x), new Port(course.target(), "float:0"));
        boolean goal = checkServerReadout(ex, lesson, canvas, x == null ? 0 : x, y == null ? 0 : y, pair);
        boolean complete = x != null && (ex.type.inputs == 1 || y != null);
        assertEquals(complete && goal ? PASSED : PRACTICE, lesson.phase(), pair);
        if (!complete) {
            assertEquals(LISTEN, lesson.motion(), pair);
        } else if (goal) {
            assertEquals(solution.equals(lesson.connections()) ? CORRECT : CURIOUS, lesson.motion(), pair);
        } else {
            assertEquals(RETRY, lesson.motion(), pair);
            clearWires(canvas, lesson);
            solution.forEach((to, from) -> drag(canvas, lesson, from, to));
            assertEquals(PASSED, lesson.phase(), pair);
            assertEquals(CORRECT, lesson.motion(), pair);
        }
    }

    private static void clearWires(TutorialCanvas canvas, TutorialLesson lesson) {
        for (var input : List.copyOf(lesson.connections().keySet())) {
            var pin = canvas.input(input);
            assertTrue(canvas.deleteHovered(pin.x(), pin.y(), lesson));
            assertNull(lesson.source(input));
        }
        assertEquals(LISTEN, lesson.motion());
    }

    private static void drag(TutorialCanvas canvas, TutorialLesson lesson, Port from, Port to) {
        var start = canvas.output(from);
        var end = canvas.input(to);
        assertTrue(canvas.click(start.x(), start.y(), 0, lesson));
        canvas.release(end.x(), end.y(), 0, lesson);
        assertEquals(from, lesson.source(to));
    }

    private static String number(float n) {
        return n == (int) n ? Integer.toString((int) n) : Float.toString(n);
    }

    // 仅测试中对预览图求值。 / Evaluate the preview only in tests.
    private static boolean checkServerReadout(Example ex, TutorialLesson lesson, TutorialCanvas canvas,
                                              float x, float y, String pair) {
        var graph = canvas.preview(lesson);
        var target = graph.nodes.stream().filter(n -> n.type == ex.type).findFirst().orElseThrow();
        var evaluator = new GraphEvaluator(graph);
        evaluator.evaluate(List.of(), Map.of(), 0.05f);
        assertEquals(x, evaluator.getNodeInput(target.id, 0), pair);
        if (ex.type.inputs == 2) assertEquals(y, evaluator.getNodeInput(target.id, 1), pair);
        float value = evaluator.getNodeOutput(target.id, 0);
        String readout = lesson.readout();
        if (ex.type == INTERP) {
            float bottom = evaluator.getNodeOutput(target.id, 1);
            assertEquals("A = " + number(value) + "  B = " + number(bottom), readout, pair);
            return value == ex.goal && bottom == 5;
        } else if (COMPARISONS.containsKey(ex.type)) {
            String expression = number(x) + " " + COMPARISONS.get(ex.type) + " " + number(y);
            assertEquals(expression + " → " + number(value), readout, pair);
        } else if ((ex.type == MOD || ex.type == ROOT) && y == 0) {
            assertEquals(0f, value, pair);
            assertEquals("B = 0 → 0", readout, pair);
        } else {
            var parts = readout.split(" [=≈→] ");
            assertTrue(parts.length >= 2, pair + " " + readout);
            assertEquals(value, Float.parseFloat(parts[parts.length - 1]), 0.00006f, pair);
        }
        return value == ex.goal;
    }
}
