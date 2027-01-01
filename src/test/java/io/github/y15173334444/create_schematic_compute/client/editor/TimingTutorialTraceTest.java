package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Port;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Scene;
import io.github.y15173334444.create_schematic_compute.graph.GraphEvaluator;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.*;
import static org.junit.jupiter.api.Assertions.*;

/** 指南第 32–37、57–58 项。仅在测试中对临时图副本连续求值，核对每一列。
 *  Guide entries 32–37 and 57–58. Only tests evaluate a copy of the preview across successive ticks. */
class TimingTutorialTraceTest {
    private record Example(NodeType type, float... params) {}

    private static final List<Example> EXAMPLES = List.of(
        new Example(DELAY, 3), new Example(LATCH, 0, 1), new Example(T_FLIPFLOP, 0, 1),
        new Example(PULSE_EXTEND, 3), new Example(LOOP, 2, 3), new Example(FUSE, 3),
        new Example(ACCUMULATOR, 2), new Example(INTEGRATOR, 2, 2, 3)
    );

    @TestFactory
    List<DynamicTest> everySceneMatchesEightServerTicks() {
        var tests = new ArrayList<DynamicTest>();
        for (var ex : EXAMPLES) {
            var course = TutorialRegistry.builtIn(ex.type);
            assertNotNull(course, ex.type.id);
            TutorialGraphs.validate(course, ex.type.id);
            assertEquals(3, course.nodes().size());
            assertEquals(1, course.initial().size());
            var start = course.initial().getFirst();
            var clock = new Port(start.to().node(), "float:0");
            var seen = new HashSet<List<String>>();
            for (var scene : course.scenes()) {
                // 每个主体输入可悬空、接常量或接时钟，S 和 R 也可以同源。
                // Each input can be open, high or clocked. S and R may share a source.
                var wiring = TutorialGraphs.wiring(scene.wires());
                assertEquals(start.from(), wiring.get(start.to()));
                var choices = new ArrayList<String>();
                int connected = 0;
                for (int i = 0; i < ex.type.inputs; i++) {
                    var source = wiring.get(new Port(course.target(), "float:" + i));
                    if (source == null) {
                        choices.add("-");
                        continue;
                    }
                    connected++;
                    assertTrue(source.equals(start.from()) || source.equals(clock), source.toString());
                    choices.add(source.equals(clock) ? "clk" : "1");
                }
                assertEquals(1 + connected, wiring.size());
                assertTrue(seen.add(choices), ex.type.id + choices);
                tests.add(DynamicTest.dynamicTest(ex.type.id + choices, () -> checkScene(ex, course, scene)));
            }
            assertEquals((int) Math.pow(3, ex.type.inputs), seen.size(), ex.type.id);
        }
        assertEquals(60, tests.size());
        return tests;
    }

    // 循环课有两个 LOOP。按课程键关联同序的画布节点，复制后重新取节点和 ID。
    // The Loop lesson has two LOOP nodes. Resolve keys in declaration order, including after copying.
    private static Map<String, GraphNode> nodesByKey(NodeTutorial course, NodeGraph graph) {
        assertEquals(course.nodes().size(), graph.nodes.size());
        var nodes = new HashMap<String, GraphNode>();
        for (int i = 0; i < graph.nodes.size(); i++) {
            var spec = course.nodes().get(i);
            var node = graph.nodes.get(i);
            assertEquals(spec.typeId(), node.type.id);
            assertNull(nodes.put(spec.key(), node));
        }
        return nodes;
    }

    private static void checkScene(Example ex, NodeTutorial course, Scene scene) {
        var lesson = new TutorialLesson(course);
        var canvas = new TutorialCanvas(null, course);
        var area = new TutorialUi.Layout(320, 240).canvas();
        canvas.layout(area.x(), area.y(), area.w(), area.h());
        lesson.skipPanel();
        for (var line : course.intro()) lesson.advance();
        assertEquals(DEMO, lesson.phase());
        lesson.skipDemo();
        assertEquals(RESULT, lesson.phase());
        lesson.advance();
        lesson.practice();
        assertEquals(PRACTICE, lesson.phase());
        assertEquals(TutorialGraphs.wiring(course.initial()), lesson.connections());
        var subject = nodesByKey(course, canvas.preview(lesson)).get(course.target());
        assertEquals(ex.type, subject.type);
        assertArrayEquals(ex.params, subject.params);

        var start = course.initial().getFirst();
        for (var wire : scene.wires()) {
            if (!wire.equals(start)) lesson.connect(wire.from(), wire.to());
        }
        assertEquals(TutorialGraphs.wiring(scene.wires()), lesson.connections());
        var graph = canvas.preview(lesson).copy();
        var nodes = nodesByKey(course, graph);
        var one = nodes.get(start.from().node());
        var clock = nodes.get(start.to().node());
        var target = nodes.get(course.target());
        assertNotSame(clock, target);
        assertEquals(CONST, one.type);
        assertArrayEquals(new float[]{1}, one.params);
        assertEquals(LOOP, clock.type);
        assertArrayEquals(ex.type == INTEGRATOR ? new float[]{1, 3} : new float[]{2, 2}, clock.params);
        assertEquals(scene.wires().size(), graph.connections.size());
        for (var wire : scene.wires()) {
            assertTrue(graph.connections.stream().anyMatch(c ->
                c.fromId == nodes.get(wire.from().node()).id && wire.from().pinId().equals(c.fromPinId)
                && c.toId == nodes.get(wire.to().node()).id && wire.to().pinId().equals(c.toPinId)), wire.toString());
        }

        // 画布开关显示当前拍。求值副本从手调终值开始，三张状态表保留到第八拍。
        // The visible switch follows playback. Seed the copy from the panel and keep all state across ticks.
        boolean stateButton = ex.type == LATCH || ex.type == T_FLIPFLOP;
        if (stateButton) target.params[1] = 1;
        assertArrayEquals(ex.params, target.params);
        var timing = lesson.timing();
        assertNotNull(timing);
        boolean active = scene.wires().size() > 1;
        assertEquals(active, timing.active());
        assertEquals(active ? 8 : 0, timing.size());
        assertEquals(0, timing.index());
        var eval = new GraphEvaluator(graph);
        var pid = new HashMap<Integer, Float>();
        var delays = new HashMap<Integer, ArrayDeque<Float>>();
        var states = new HashMap<Integer, Boolean>();
        var timers = new HashMap<Integer, Integer>();
        for (int i = 0; i < 8; i++) {
            String tick = "tick " + (i + 1);
            eval.evaluate(List.of(), pid, .05f, delays, states, timers);
            assertEquals(1f, eval.getNodeInput(clock.id, 0), tick);
            boolean pulse = ex.type == INTEGRATOR ? i == 2 : i == 1 || i == 3;
            assertEquals(pulse ? 1f : 0f, eval.getNodeOutput(clock.id, 0), tick);
            assertEquals(pulse ? 1 : 0, TimingTutorials.pulses(ex.type).get(i), tick);
            float output = eval.getNodeOutput(target.id, 0);
            if (!active) {
                assertEquals("", lesson.readout(), tick);
                for (int pin = 0; pin < ex.type.inputs; pin++)
                    assertEquals(0f, eval.getNodeInput(target.id, pin), tick);
                assertEquals(stateButton ? 1f : 0f, output, tick);
                continue;
            }
            timing.seek(i);
            assertEquals(i, timing.index(), tick);
            for (int pin = 0; pin < ex.type.inputs; pin++) {
                assertEquals(eval.getNodeInput(target.id, pin), (float) timing.value(pin, i), tick + " input " + pin);
            }
            assertEquals(output, (float) timing.value(ex.type.inputs, i), tick);
            assertEquals(Integer.toString((int) output), lesson.readout(), tick);
            if (stateButton) {
                canvas.preview(lesson);
                assertEquals(output, subject.params[1], tick);
            }
        }
    }
}
