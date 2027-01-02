package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Node;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Port;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Wire;
import io.github.y15173334444.create_schematic_compute.graph.BlockNodeAllowances;
import io.github.y15173334444.create_schematic_compute.graph.GraphEvaluator;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialMotion.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.*;
import static org.junit.jupiter.api.Assertions.*;

/** 节点指南第 20–27、101 项。仅测试中对临时图求值。 / Guide entries 20–27 and 101. Evaluate previews only in tests. */
class ControlTutorialTest {
    private record Example(NodeType type, int goal, List<Float> constants, float... params) {}

    private static final List<Example> EXAMPLES = List.of(
        new Example(PID, 2, List.of(1f, 2f), 2, 0, 0, 1, 3, .001f),
        new Example(PID_POWER, 3, List.of(1f, 2f), 2, 0, 0, 3, .001f),
        new Example(CLAMP, 2, List.of(-5f, 5f), -2, 2),
        new Example(MAP, 120, List.of(5f, 12f), 0, 10, 0, 100),
        new Example(SPEED_CTRL, 64, List.of(1f, 64f), 1),
        new Example(BOOL, 0, List.of(-1f, .25f), 1),
        new Example(GATE, 1, List.of(1f), 0, 1),
        new Example(OR, 1, List.of(.5f, 1f)),
        new Example(AND, 1, List.of(.5f, 1f))
    );

    private static TutorialCanvas canvas(NodeTutorial course) {
        var canvas = new TutorialCanvas(null, course);
        var area = new TutorialUi.Layout(320, 240).canvas();
        canvas.layout(area.x(), area.y(), area.w(), area.h());
        return canvas;
    }

    private static GraphNode target(NodeGraph graph, NodeType type) {
        return graph.nodes.stream().filter(n -> n.type == type).findFirst().orElseThrow();
    }

    @Test
    void panelSkipReplayAndPracticeLeadToTheSameWiringParameters() {
        for (var ex : EXAMPLES) {
            var type = ex.type;
            var course = TutorialRegistry.builtIn(type);
            assertNotNull(course, type.id);
            assertSame(course, TutorialController.resolve(true, 0, type, null).course());
            assertSame(course, TutorialController.resolve(false, 7, type, null).course());
            TutorialGraphs.validate(course, type.id);
            var lesson = new TutorialLesson(course);
            var canvas = canvas(course);
            if (type == OR || type == AND) {
                assertNull(course.panel());
                assertEquals(INTRO, lesson.phase());
                continue;
            }
            assertEquals(PANEL_OPEN, lesson.phase(), type.id);
            var panel = canvas.preview(lesson);
            assertEquals(1, panel.nodes.size());
            assertTrue(panel.connections.isEmpty());
            var defaults = new GraphNode(1, type, 0, 0).params;
            assertArrayEquals(defaults, target(panel, type).params, type.id);
            lesson.expandPanel();
            lesson.skipDemo();
            assertEquals(PANEL_RESULT, lesson.phase());
            assertArrayEquals(ex.params, target(canvas.preview(lesson), type).params, type.id);

            lesson.replay();
            assertArrayEquals(defaults, target(canvas.preview(lesson), type).params, type.id);
            for (var step : course.panel().demo()) {
                assertEquals(step.line().dialogue(), lesson.lineKey());
                lesson.tick(TutorialLesson.DEMO_MS);
                canvas.preview(lesson);
            }
            assertEquals(PANEL_RESULT, lesson.phase());
            assertArrayEquals(ex.params, target(panel, type).params, type.id);
            lesson.advance();
            assertEquals(PANEL_INVITE, lesson.phase());
            lesson.practice();
            assertEquals(PANEL_START, lesson.phase());
            assertArrayEquals(defaults, target(canvas.preview(lesson), type).params, type.id);
            lesson.expandPanel();
            assertEquals(course.panel().demo().size(), course.panel().goals().size(), type.id);
            for (var goal : course.panel().goals()) {
                assertEquals(PANEL_PRACTICE, lesson.phase());
                var step = course.panel().demo().get(lesson.panelStep());
                assertEquals(step.key(), goal.key());
                assertEquals(step.value(), goal.value());
                assertEquals(goal.task().dialogue(), lesson.lineKey());
                canvas.preview(lesson);
                var control = canvas.attention(lesson, 0, 0, true);
                assertTrue(canvas.click(control.x(), control.y(), 0, lesson));
                canvas.release(control.x(), control.y(), 0, lesson);
                if (type.editableParamCount() != 0) {
                    // 先填错，再点同一个框替换。松开鼠标或只输入数字均不提前过关。
                    // Submit a wrong value, then replace it. Neither mouse-up nor typing alone should pass.
                    canvas.panelTyped('9', lesson);
                    assertTrue(canvas.panelKey(GLFW.GLFW_KEY_ENTER, 0, lesson));
                    assertEquals(RETRY, lesson.motion());
                    assertTrue(canvas.click(control.x(), control.y(), 0, lesson));
                    canvas.release(control.x(), control.y(), 0, lesson);
                    for (char ch : Integer.toString((int) goal.value()).toCharArray()) canvas.panelTyped(ch, lesson);
                    assertEquals(PANEL_PRACTICE, lesson.phase());
                    assertTrue(canvas.panelKey(GLFW.GLFW_KEY_ENTER, 0, lesson));
                }
            }
            assertEquals(PANEL_PASSED, lesson.phase(), type.id);
            assertArrayEquals(ex.params, target(canvas.preview(lesson), type).params, type.id);
            lesson.advance();
            assertEquals(INTRO, lesson.phase());
            var graph = canvas.preview(lesson);
            assertNotSame(panel, graph);
            assertArrayEquals(ex.params, target(graph, type).params, type.id);
            for (var line : course.intro()) lesson.advance();
            for (var step : course.demo()) {
                assertEquals(step.wire(), lesson.demoWire());
                lesson.tick(TutorialLesson.DEMO_MS);
                assertFalse(lesson.readout().isEmpty(), type.id);
            }
            assertEquals(RESULT, lesson.phase());
            assertEquals(Integer.toString(ex.goal), lesson.readout());
            var solution = Map.copyOf(lesson.connections());
            lesson.replay();
            assertEquals(TutorialGraphs.wiring(course.initial()), lesson.connections());
            lesson.skipDemo();
            assertEquals(solution, lesson.connections());
            assertEquals(Integer.toString(ex.goal), lesson.readout());
        }
    }

    @TestFactory
    List<DynamicTest> everyWiringMatchesTheFirstServerTick() {
        var tests = new ArrayList<DynamicTest>();
        for (var ex : EXAMPLES) {
            var course = TutorialRegistry.builtIn(ex.type);
            var sources = course.nodes().stream().filter(n -> n.typeId().equals(CONST.id)).toList();
            assertEquals(ex.constants, sources.stream().map(Node::value).sorted().toList(), ex.type.id);
            // 每个输入独立选悬空或任一常量，包含同源多接。 / Each input is free or uses any source, including fan-out.
            int choices = sources.size() + 1;
            int count = (int) Math.pow(choices, ex.type.inputs);
            assertEquals(count, course.scenes().size(), ex.type.id);
            for (int i = 0; i < count; i++) {
                var inputs = new Node[ex.type.inputs];
                int code = i;
                for (int pin = 0; pin < inputs.length; pin++, code /= choices) {
                    if (code % choices != 0) inputs[pin] = sources.get(code % choices - 1);
                }
                var name = ex.type.id + Arrays.stream(inputs).map(n -> n == null ? "-" : Float.toString(n.value())).toList();
                tests.add(DynamicTest.dynamicTest(name, () -> checkWiring(ex, course, inputs)));
            }
        }
        return tests;
    }

    private static void checkWiring(Example ex, NodeTutorial course, Node[] inputs) {
        var lesson = new TutorialLesson(course);
        var canvas = canvas(course);
        lesson.skipPanel();
        var graph = canvas.preview(lesson);
        var node = target(graph, ex.type);
        assertArrayEquals(ex.params, node.params);
        for (var line : course.intro()) lesson.advance();
        assertEquals(DEMO, lesson.phase());
        lesson.skipDemo();
        assertEquals(RESULT, lesson.phase());
        assertEquals(Integer.toString(ex.goal), lesson.readout());
        var solution = Map.copyOf(lesson.connections());
        canvas.preview(lesson);
        lesson.advance();
        lesson.practice();
        assertEquals(PRACTICE, lesson.phase());
        assertEquals(TutorialGraphs.wiring(course.initial()), lesson.connections());
        clear(canvas, lesson);

        // 先接可选的 Tog，否则三根必接线会提前通过。 / Connect optional Tog before the three required wires can pass.
        for (int i = inputs.length - 1; i >= 0; i--) {
            if (inputs[i] != null) drag(canvas, lesson, new Port(inputs[i].key(), "float:0"),
                new Port(course.target(), node.inputPinId(i)));
        }
        assertSame(graph, canvas.preview(lesson));
        assertEquals(lesson.connections().size(), graph.connections.size());
        assertArrayEquals(ex.params, node.params);
        var eval = new GraphEvaluator(graph);
        eval.evaluate(List.of(), new HashMap<>(), .05f);
        boolean complete = true;
        for (int i = 0; i < inputs.length; i++) {
            assertEquals(inputs[i] == null ? 0f : inputs[i].value(), eval.getNodeInput(node.id, i));
            if (inputs[i] == null && !(ex.type == GATE && i == 3)) complete = false;
        }
        float result = eval.getNodeOutput(node.id, 0);
        // MAP 的 12 / 10 × 100 可能比 120 高一个 float 间距。零统一显示为 0。
        // MAP's 12 / 10 × 100 can land one float above 120. Normalize signed zero in the display.
        int value = Math.round(result);
        assertEquals((float) value, result, Math.ulp(result));
        assertEquals(Integer.toString(value), lesson.readout());
        if (complete && value == ex.goal) {
            assertEquals(PASSED, lesson.phase());
            assertEquals(solution.equals(lesson.connections()) ? CORRECT : CURIOUS, lesson.motion());
        } else {
            assertEquals(PRACTICE, lesson.phase());
            assertEquals(complete ? RETRY : LISTEN, lesson.motion());
            clear(canvas, lesson);
            solution.forEach((to, from) -> drag(canvas, lesson, from, to));
            assertEquals(PASSED, lesson.phase());
            assertEquals(CORRECT, lesson.motion());
            assertEquals(Integer.toString(ex.goal), lesson.readout());
        }
    }

    @Test
    void andNeedsBothInputsHighAndPointsOutTheWireToReplace() {
        var course = TutorialRegistry.builtIn(AND);
        var one = new Port("one", "float:0");
        var half = new Port("half", "float:0");
        var a = new Port(course.target(), "float:0");
        var b = new Port(course.target(), "float:1");
        assertEquals("pin.create_schematic_compute.a", AND.inputLabel(0));
        assertEquals("pin.create_schematic_compute.b", AND.inputLabel(1));
        assertEquals("pin.create_schematic_compute.bool", AND.outputLabel(0));

        for (boolean halfOnA : List.of(true, false)) {
            var lesson = new TutorialLesson(course);
            var canvas = canvas(course);
            for (var line : course.intro()) lesson.advance();
            lesson.tick(TutorialLesson.DEMO_MS);
            assertEquals(Map.of(a, one), lesson.connections());
            assertEquals("0", lesson.readout());
            lesson.tick(TutorialLesson.DEMO_MS);
            assertEquals(RESULT, lesson.phase());
            assertEquals(Map.of(a, one, b, one), lesson.connections());
            assertEquals("1", lesson.readout());
            lesson.replay();
            assertTrue(lesson.connections().isEmpty());
            assertEquals("0", lesson.readout());
            lesson.skipDemo();
            assertEquals(Map.of(a, one, b, one), lesson.connections());

            lesson.advance();
            lesson.practice();
            var wrong = halfOnA ? a : b;
            var other = halfOnA ? b : a;
            drag(canvas, lesson, half, wrong);
            drag(canvas, lesson, one, other);
            assertEquals("0", lesson.readout());
            assertEquals(RETRY, lesson.motion());
            assertEquals(TutorialUi.PREFIX + "line.and." + (halfOnA ? "half_a" : "half_b"), lesson.lineKey());
            assertEquals(2, canvas.preview(lesson).connections.size());
            var p = canvas.input(wrong);
            assertTrue(canvas.deleteHovered(p.x(), p.y(), lesson));
            assertEquals(Map.of(other, one), lesson.connections());
            assertEquals(other.pinId(), canvas.preview(lesson).connections.getFirst().toPinId);
            drag(canvas, lesson, one, wrong);
            assertEquals(PASSED, lesson.phase());
            assertEquals("1", lesson.readout());
        }
    }

    @Test
    void highToggleOnTheFirstTickIsNotARisingEdge() {
        var course = TutorialRegistry.builtIn(GATE);
        var lesson = new TutorialLesson(course);
        var canvas = canvas(course);
        lesson.skipPanel();
        for (var line : course.intro()) lesson.advance();
        lesson.skipDemo();
        lesson.advance();
        lesson.practice();
        var graph = canvas.preview(lesson);
        var gate = target(graph, GATE);
        var one = course.demo().getFirst().wire().from();
        var toggle = new Port(course.target(), gate.inputPinId(3));
        drag(canvas, lesson, one, new Port(course.target(), gate.inputPinId(0)));
        drag(canvas, lesson, one, toggle);
        assertEquals("1", lesson.readout());
        // 保留服务端边沿记忆，比较首拍高电平和真正的低到高。 / Keep server history to distinguish high from a rising edge.
        var state = new HashMap<Integer, Boolean>();
        var eval = new GraphEvaluator(graph);
        for (int tick = 0; tick < 4; tick++) {
            if (tick == 2) lesson.disconnect(toggle);
            if (tick == 3) drag(canvas, lesson, one, toggle);
            canvas.preview(lesson);
            eval.evaluate(List.of(), new HashMap<>(), .05f, new HashMap<>(), state, new HashMap<>());
            assertEquals(tick == 3 ? 0f : 1f, eval.getNodeOutput(gate.id, 0));
        }
    }

    private static void drag(TutorialCanvas canvas, TutorialLesson lesson, Port from, Port to) {
        var start = canvas.output(from);
        var end = canvas.input(to);
        assertTrue(canvas.click(start.x(), start.y(), 0, lesson));
        assertTrue(canvas.dragging());
        canvas.release(end.x(), end.y(), 0, lesson);
        assertEquals(from, lesson.source(to));
    }

    private static void clear(TutorialCanvas canvas, TutorialLesson lesson) {
        for (var input : List.copyOf(lesson.connections().keySet())) {
            var p = canvas.input(input);
            assertTrue(canvas.deleteHovered(p.x(), p.y(), lesson));
            assertNull(lesson.source(input));
        }
        assertTrue(canvas.preview(lesson).connections.isEmpty());
    }

    @Test
    void speedLessonHonorsTheActiveHostForBothEntryPoints() {
        for (boolean library : List.of(false, true)) {
            int id = library ? 0 : 7;
            assertNull(TutorialController.resolve(library, id, SPEED_CTRL, null, null));
            assertNull(TutorialController.resolve(library, id, SPEED_CTRL, null,
                BlockNodeAllowances.PROGRAM_COMPUTER::allows));
            var target = TutorialController.resolve(library, id, SPEED_CTRL, null,
                BlockNodeAllowances.SPEED_PROXY::allows);
            assertSame(TutorialRegistry.builtIn(SPEED_CTRL), target.course());
        }
    }

    @Test
    void worldPositionRequiresAHostWithMotionInputs() {
        for (boolean library : List.of(false, true)) {
            int id = library ? 0 : 7;
            assertNull(TutorialController.resolve(library, id, POSITION, null, null));
            assertNull(TutorialController.resolve(library, id, POSITION, null, BlockNodeAllowances.BLUEPRINT::allows));
            for (var host : List.of(BlockNodeAllowances.CONTROL_SEAT, BlockNodeAllowances.SENSOR)) {
                var target = TutorialController.resolve(library, id, POSITION, null, host::allows);
                assertSame(TutorialRegistry.builtIn(POSITION), target.course());
            }
        }
    }

    @Test
    void speedCommandHasNoDraggableOutput() {
        var course = TutorialRegistry.builtIn(SPEED_CTRL);
        var lesson = new TutorialLesson(course);
        lesson.skipPanel();
        var canvas = canvas(course);
        var node = target(canvas.preview(lesson), SPEED_CTRL);
        assertFalse(NodeRenderer.drawsOutputPins(node));
        assertNull(canvas.output(new Port(course.target(), node.outputPinId(0))));
        var invalid = new NodeTutorial("speed", List.of(new Node("speed", SPEED_CTRL.id, 0), new Node("abs", ABS.id, 1)),
            List.of(new Wire("speed", "float:0", "abs", "float:0")), course.intro(), List.of(),
            course.result(), null, List.of());
        assertThrows(IllegalArgumentException.class, () -> TutorialGraphs.validate(invalid, SPEED_CTRL.id));
    }
}
