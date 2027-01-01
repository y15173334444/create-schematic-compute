package io.github.y15173334444.create_schematic_compute.client.editor;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Feedback;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Node;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Port;
import io.github.y15173334444.create_schematic_compute.graph.GraphEvaluator;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialMotion.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.*;
import static org.junit.jupiter.api.Assertions.*;

/** 节点指南第 38–55 项。仅测试中对临时图求值。 / Guide entries 38–55. Evaluate previews only in tests. */
class AdvancedMathTutorialTest {
    // 常量先列演示接法，再列其它选择。 / List the demo sources in pin order before the other choices.
    private record Example(NodeType type, float goal, List<Float> constants) {
        int arity() { return type == DIRECTION ? 2 : type.inputs; }
        int pin(int index) { return type == DIRECTION ? index + 3 : index; }
    }

    private static final List<Example> EXAMPLES = List.of(
        new Example(ROUND, -1.2f, List.of(-1.25f, 1.25f)),
        new Example(SIN, .5f, List.of(30f, -30f, 150f)),
        new Example(COS, .5f, List.of(60f, 120f)),
        new Example(TAN, 1, List.of(45f, -45f)),
        new Example(ASIN, 30, List.of(.5f, 2f)),
        new Example(ACOS, 120, List.of(-.5f, 2f)),
        new Example(ATAN2, 135, List.of(1f, -1f)),
        new Example(SINH, 1.1752f, List.of(1f, -1f)),
        new Example(COSH, 1.5431f, List.of(-1f, 0f, 1f)),
        new Example(SQRT, 3, List.of(9f, -9f)),
        new Example(LN, .6931f, List.of(2f, -2f)),
        new Example(LOG, 2, List.of(100f, .1f)),
        new Example(EXP, 2.7183f, List.of(1f, -1f)),
        new Example(SEC, 2, List.of(60f, 90f)),
        new Example(CSC, 2, List.of(30f, 180f)),
        new Example(COT, 1, List.of(45f, 0f)),
        new Example(ANGLE_UNWRAP, 358, List.of(359f, 1f)),
        new Example(DIRECTION, 90, List.of(4f, 3f))
    );

    private static final Pattern RESULT_VALUE = Pattern.compile("([=≈→])\\s*(-?\\d+(?:\\.\\d+)?)°?$");
    private static final Pattern COMPONENT = Pattern.compile("([=≈]?)\\s*(-?\\d+(?:\\.\\d+)?)°?");

    @Test
    void atan2PinLabelsAndSignedBoundaryMatchTheDisplayedArgumentOrder() {
        var course = TutorialRegistry.builtIn(ATAN2);
        var lesson = new TutorialLesson(course);
        var canvas = canvas(course);
        for (var line : course.intro()) lesson.advance();
        lesson.skipDemo();
        var graph = canvas.preview(lesson);
        var target = graph.nodes.stream().filter(n -> n.type == ATAN2).findFirst().orElseThrow();
        assertEquals("pin.create_schematic_compute.y", target.inputLabel(0));
        assertEquals("pin.create_schematic_compute.x", target.inputLabel(1));
        var y = graph.nodes.stream().filter(n -> n.type == CONST && n.params[0] == 1).findFirst().orElseThrow();
        // Y 的正零与负零落在分支切线两侧。 / Signed zeros distinguish the two sides of the branch cut.
        for (float zero : new float[]{0f, -0f}) {
            y.params[0] = zero;
            var eval = new GraphEvaluator(graph);
            eval.evaluate(List.of(), new java.util.HashMap<>(), .05f);
            assertEquals(Math.copySign(180f, zero), eval.getNodeOutput(target.id, 0));
        }
    }

    @TestFactory
    List<DynamicTest> everyWiringMatchesTheServer() throws IOException {
        var languages = new ArrayList<JsonObject>();
        for (var locale : List.of("zh_cn", "en_us")) {
            var path = "/assets/create_schematic_compute/lang/" + locale + ".json";
            try (var stream = getClass().getResourceAsStream(path)) {
                assertNotNull(stream, path);
                languages.add(JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject());
            }
        }
        var tests = new ArrayList<DynamicTest>();
        for (var ex : EXAMPLES) {
            var course = TutorialRegistry.builtIn(ex.type);
            assertNotNull(course, ex.type.id);
            assertSame(course, TutorialController.resolve(true, 0, ex.type, null).course());
            assertSame(course, TutorialController.resolve(false, 7, ex.type, null).course());
            TutorialGraphs.validate(course, ex.type.id);
            var sources = course.nodes().stream().filter(n -> n.typeId().equals(CONST.id)).toList();
            assertEquals(ex.constants.stream().sorted().toList(), sources.stream().map(Node::value).sorted().toList(), ex.type.id);
            assertTrue(course.initial().isEmpty(), ex.type.id);
            assertEquals(ex.arity(), course.demo().size(), ex.type.id);
            for (int i = 0; i < ex.arity(); i++) {
                var wire = course.demo().get(i).wire();
                assertEquals(new Port(course.target(), "float:" + ex.pin(i)), wire.to());
                var source = sources.stream().filter(n -> n.key().equals(wire.from().node())).findFirst().orElseThrow();
                assertEquals(ex.constants.get(i), source.value());
            }

            // 每个输入独立选悬空或任一常量，已接的 0 与悬空分开。 / Include fan-out and distinguish a wired zero from an open pin.
            int choices = sources.size() + 1;
            int states = ex.arity() == 1 ? choices : choices * choices;
            assertEquals(states, course.scenes().size(), ex.type.id);
            for (int state = 0; state < states; state++) {
                var inputs = new Node[ex.arity()];
                int code = state;
                for (int i = 0; i < inputs.length; i++, code /= choices)
                    if (code % choices != 0) inputs[i] = sources.get(code % choices - 1);
                String name = ex.type.id + Arrays.stream(inputs).map(n -> n == null ? "-" : Float.toString(n.value())).toList();
                tests.add(DynamicTest.dynamicTest(name, () -> checkWiring(ex, course, inputs, languages)));
            }
        }
        return tests;
    }

    private static TutorialCanvas canvas(NodeTutorial course) {
        var canvas = new TutorialCanvas(null, course);
        var area = new TutorialUi.Layout(320, 240).canvas();
        canvas.layout(area.x(), area.y(), area.w(), area.h());
        return canvas;
    }

    private static void drag(TutorialCanvas canvas, TutorialLesson lesson, Port from, Port to) {
        var start = canvas.pinCenter(from, false);
        var end = canvas.pinCenter(to, true);
        assertTrue(canvas.click(start.x(), start.y(), 0, lesson));
        assertTrue(canvas.dragging());
        canvas.release(end.x(), end.y(), 0, lesson);
        assertFalse(canvas.dragging());
    }

    private static void checkWiring(Example ex, NodeTutorial course, Node[] inputs, List<JsonObject> languages) {
        var lesson = new TutorialLesson(course);
        var canvas = canvas(course);
        lesson.skipPanel();
        var graph = canvas.preview(lesson);
        var target = graph.nodes.stream().filter(n -> n.type == ex.type).findFirst().orElseThrow();
        for (var line : course.intro()) lesson.advance();
        for (var demo : course.demo()) {
            assertEquals(demo.wire(), lesson.demoWire());
            lesson.tick(TutorialLesson.DEMO_MS);
            assertFalse(lesson.readout().isEmpty());
        }
        assertEquals(RESULT, lesson.phase());
        var solution = Map.copyOf(lesson.connections());
        var result = lesson.readout();
        assertEquals(inputs.length, canvas.preview(lesson).connections.size());
        lesson.replay();
        assertEquals(DEMO, lesson.phase());
        assertTrue(canvas.preview(lesson).connections.isEmpty());
        lesson.skipDemo();
        assertEquals(solution, lesson.connections());
        assertEquals(result, lesson.readout());
        assertEquals(inputs.length, canvas.preview(lesson).connections.size());
        lesson.advance();
        lesson.practice();
        assertEquals(PRACTICE, lesson.phase());
        assertTrue(canvas.preview(lesson).connections.isEmpty());
        var empty = lesson.readout();

        // 练习按演示的反序落线。 / Connect in reverse demo order during practice.
        for (int i = inputs.length - 1; i >= 0; i--) {
            if (inputs[i] == null) continue;
            var from = new Port(inputs[i].key(), "float:0");
            var to = new Port(course.target(), target.inputPinId(ex.pin(i)));
            drag(canvas, lesson, from, to);
            assertEquals(from, lesson.source(to));
        }
        assertSame(graph, canvas.preview(lesson));
        assertEquals(lesson.connections().size(), graph.connections.size());
        var scene = course.scenes().stream().filter(s -> TutorialGraphs.wiring(s.wires()).equals(lesson.connections()))
            .findFirst().orElseThrow();
        assertEquals(scene.readout(), lesson.readout());
        if (!scene.wires().isEmpty()) assertEquals(scene.dialogue(), lesson.lineKey());
        var eval = new GraphEvaluator(graph);
        eval.evaluate(List.of(), Map.of(), .05f);
        for (int i = 0; i < inputs.length; i++)
            assertEquals(inputs[i] == null ? 0f : inputs[i].value(), eval.getNodeInput(target.id, ex.pin(i)));

        float value = eval.getNodeOutput(target.id, 0);
        boolean goal = Math.abs(value - ex.goal) <= .00005f;
        if (ex.type == DIRECTION) {
            float pitch = eval.getNodeOutput(target.id, 1);
            float distance = eval.getNodeOutput(target.id, 2);
            checkDirection(languages, lesson.readout(), value, pitch, distance);
            goal &= Math.abs(pitch + 36.87f) <= .005f && distance == 5;
        } else {
            float second = inputs.length == 2 ? eval.getNodeInput(target.id, 1) : 0f;
            checkScalar(ex.type, lesson.readout(), eval.getNodeInput(target.id, 0), second, value);
        }
        boolean complete = lesson.connections().size() == inputs.length;
        if (complete && goal) {
            boolean demo = solution.equals(lesson.connections());
            assertEquals(demo ? Feedback.CORRECT : Feedback.ALTERNATE, scene.feedback());
            assertEquals(PASSED, lesson.phase());
            assertEquals(demo ? CORRECT : CURIOUS, lesson.motion());
        } else {
            assertEquals(complete ? Feedback.RETRY : Feedback.HINT, scene.feedback());
            assertEquals(PRACTICE, lesson.phase());
            assertEquals(complete ? RETRY : LISTEN, lesson.motion());
            for (var input : List.copyOf(lesson.connections().keySet())) {
                var end = canvas.pinCenter(input, true);
                assertTrue(canvas.deleteHovered(end.x(), end.y(), lesson));
                assertNull(lesson.source(input));
            }
            assertTrue(canvas.preview(lesson).connections.isEmpty());
            assertEquals(empty, lesson.readout());
            for (var demo : course.demo()) drag(canvas, lesson, demo.wire().from(), demo.wire().to());
            assertEquals(PASSED, lesson.phase());
            assertEquals(CORRECT, lesson.motion());
            assertEquals(result, lesson.readout());
        }
    }

    private static void checkScalar(NodeType type, String text, float input, float second, float output) {
        var result = RESULT_VALUE.matcher(text);
        assertTrue(result.find() && result.start() > 0, text);
        // 保护输出不是数学等式。 / A fallback value does not imply mathematical equality.
        boolean fallback = switch (type) {
            case ASIN, ACOS -> Math.abs(input) > 1;
            case ATAN2 -> input == 0 && second == 0;
            case SQRT -> input < 0;
            case LN, LOG -> input <= 0;
            case SEC -> input == 90;
            case CSC -> input == 0 || input == 180;
            case COT -> input == 0;
            default -> false;
        };
        if (fallback) assertEquals(0f, output, text);
        boolean rounded = switch (type) {
            case SINH, COSH, LN, EXP -> output != Math.rint(output);
            default -> false;
        };
        boolean wrapped = type == ANGLE_UNWRAP && input < second;
        assertEquals(fallback || wrapped ? "→" : rounded ? "≈" : "=", result.group(1), text);
        if (rounded) assertTrue(result.group(2).matches("-?\\d+\\.\\d{4}"), text);
        assertEquals(output, Float.parseFloat(result.group(2)), rounded ? .00005f : 0f, text);
    }

    private static void checkDirection(List<JsonObject> languages, String key, float... outputs) {
        assertTrue(key.startsWith(TutorialUi.PREFIX), key);
        for (var lang : languages) {
            assertTrue(lang.has(key), key);
            var text = lang.get(key).getAsString();
            var numbers = COMPONENT.matcher(text);
            for (float output : outputs) {
                assertTrue(numbers.find(), text);
                boolean rounded = output != Math.rint(output);
                assertEquals(rounded, numbers.group(1).equals("≈"), text);
                if (rounded) assertTrue(numbers.group(2).matches("-?\\d+\\.\\d{2}"), text);
                assertEquals(output, Float.parseFloat(numbers.group(2)), rounded ? .005f : 0f, text);
            }
            assertFalse(numbers.find(), text);
        }
    }

    @Test
    void skippingThePanelUsesTheDemonstratedSettingsOnAnIndependentGraph() {
        var settings = Map.of(ROUND, new float[]{1}, ANGLE_UNWRAP, new float[]{1}, DIRECTION, new float[]{0, 0, 0, 3, 4, 0});
        settings.forEach((type, expected) -> {
            var course = TutorialRegistry.builtIn(type);
            var lesson = new TutorialLesson(course);
            var canvas = canvas(course);
            assertEquals(PANEL_OPEN, lesson.phase(), type.id);
            var panel = canvas.preview(lesson);
            assertEquals(1, panel.nodes.size());
            Arrays.fill(panel.nodes.getFirst().params, 9f);
            lesson.skipPanel();
            var graph = canvas.preview(lesson);
            assertNotSame(panel, graph);
            var target = graph.nodes.stream().filter(n -> n.type == type).findFirst().orElseThrow();
            assertArrayEquals(expected, target.params, type.id);
        });
    }

    @Test
    void directionOnlyAcceptsBxAndBy() {
        for (var view : List.of(new TutorialUi.Layout(320, 240), new TutorialUi.Layout(854, 480),
                new TutorialUi.Layout(1280, 720))) {
            checkCoordinatePins(view.canvas());
        }
    }

    private static void checkCoordinatePins(TutorialUi.Box area) {
        var course = TutorialRegistry.builtIn(DIRECTION);
        var canvas = new TutorialCanvas(null, course);
        canvas.layout(area.x(), area.y(), area.w(), area.h());
        var lesson = new TutorialLesson(course);
        lesson.skipPanel();
        for (var line : course.intro()) lesson.advance();
        lesson.skipDemo();
        lesson.advance();
        lesson.practice();
        var first = course.demo().getFirst().wire();
        drag(canvas, lesson, first.from(), first.to());
        assertEquals(first.from(), lesson.source(first.to()));
        var readout = lesson.readout();
        var second = course.demo().getLast().wire();
        drag(canvas, lesson, second.from(), first.to());
        assertEquals(RETRY, lesson.motion());
        assertEquals(first.from(), lesson.source(first.to()));
        assertEquals(readout, lesson.readout());
        for (int blocked : List.of(0, 1, 2, 5)) {
            int previous = lesson.cue();
            drag(canvas, lesson, first.from(), new Port(course.target(), "float:" + blocked));
            assertTrue(lesson.cue() > previous);
            assertEquals(PRACTICE, lesson.phase());
            assertEquals(RETRY, lesson.motion());
            assertEquals(course.practice().invalid(), lesson.lineKey());
            assertEquals(Map.of(first.to(), first.from()), lesson.connections());
            assertEquals(1, canvas.preview(lesson).connections.size());
            assertEquals(readout, lesson.readout());
        }
        drag(canvas, lesson, second.from(), second.to());
        assertEquals(PASSED, lesson.phase());
        assertEquals(CORRECT, lesson.motion());
    }
}
