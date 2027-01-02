package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Port;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Wire;
import io.github.y15173334444.create_schematic_compute.graph.GraphEvaluator;
import io.github.y15173334444.create_schematic_compute.graph.KineticNetworkView;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

/** 指南第 94–95 项。逐拍核对动力读数、对照表和探针历史。
 *  Guide entries 94–95. Check each tick of the kinetic readings, comparison table and probe history. */
class KineticTutorialTest {
    private static final Port PROBE = new Port("probe", "float:0");
    private record Reading(float kineticCapacity, float kineticStress, float kineticSpeed) implements KineticNetworkView {}

    // 首拍没有宿主视图。第 4 拍过载时，宿主仍提供已用应力，转速降为零。
    // No host view on tick 1. On tick 4 the overloaded host still reports stress but supplies zero speed.
    private static final Reading[] TICKS = {
        null, new Reading(256, 64, 64), new Reading(256, 256, 64),
        new Reading(256, 320, 0), new Reading(256, 128, -64)
    };

    @TestFactory
    Stream<DynamicTest> everyPinMatchesTheHostInBothGraphs() {
        return Stream.of(STRESS, RPM).flatMap(type -> IntStream.range(0, type.outputs).mapToObj(pin ->
            DynamicTest.dynamicTest(type.id + " float:" + pin, () -> verifySamples(type, pin))));
    }

    private static void verifySamples(NodeType type, int pin) {
        var course = InputTutorials.course(type);
        var lesson = new TutorialLesson(course);
        for (var line : course.intro()) lesson.advance();
        int goal = type == STRESS ? 3 : 0;
        assertEquals(new Wire(new Port(type.id, "float:" + goal), PROBE), lesson.demoWire());
        lesson.skipDemo();
        lesson.advance();
        lesson.practice();
        var output = new Port(type.id, "float:" + pin);
        lesson.connect(output, PROBE);
        assertEquals(pin == goal ? PASSED : PRACTICE, lesson.phase());

        var table = InputTutorials.table(course).current(lesson);
        assertEquals("tick", table.heading());
        assertEquals(pin + 1, table.selected());
        var names = type == STRESS ? List.of("capacity", "ratio", "used", "unused", "left") : List.of("ratio", "rpm");
        assertEquals(names, table.rows().stream().map(InputTutorials.Row::name).toList());
        for (var row : table.rows()) assertEquals(TICKS.length, row.cells().size());

        var preview = new TutorialCanvas(null, course).preview(lesson);
        var trace = preview.findNode(preview.firstNodeIdOfType(DEBUG_PROBE));
        assertEquals(TICKS.length, trace.probeCount);
        var graph = preview.copy();
        assertEquals(1, graph.connections.size());
        var wire = graph.connections.getFirst();
        assertEquals(output.pinId(), wire.fromPinId);
        assertEquals(PROBE.pinId(), wire.toPinId);
        assertEquals(type, graph.findNode(wire.fromId).type);
        assertEquals(DEBUG_PROBE, graph.findNode(wire.toId).type);

        // 转速课的对照行取自同一宿主的应力节点。子图只通过父图获取每拍的新视图。
        // Read the RPM comparison row from a stress node on the same host. Only the parent receives each new view.
        int stressId = type == STRESS ? wire.fromId : graph.addNode(STRESS, 0, 0).id;
        var box = graph.addNode(ENCAPSULATION, 0, 0);
        box.subGraph = preview.copy();
        int childProbe = box.subGraph.firstNodeIdOfType(DEBUG_PROBE);
        var eval = new GraphEvaluator(graph);
        for (int i = 0; i < TICKS.length; i++) {
            var view = TICKS[i];
            eval.setKineticNetworkView(view);
            eval.evaluate(List.of(), Map.of(), .05f);
            float capacity = view == null ? 0 : view.kineticCapacity();
            float reference = type == STRESS ? capacity : eval.getNodeOutput(stressId, 0);
            for (int row = 0; row < names.size(); row++) {
                float expected = row == 0 ? reference : eval.getNodeOutput(wire.fromId, row - 1);
                assertEquals(expected, Float.parseFloat(table.rows().get(row).cells().get(i)),
                    names.get(row) + " tick " + (i + 1));
            }
            float sample = eval.getNodeOutput(wire.fromId, pin);
            assertEquals(sample, eval.getNodeInput(wire.toId, 0));
            assertEquals(sample, eval.getNodeOutput(wire.toId, 0));
            assertEquals(sample, eval.getNodeOutput(box.id, childProbe, 0));
            int index = Math.floorMod(trace.probeHead - trace.probeCount + i, trace.probeHistory.length);
            assertEquals(sample, trace.probeHistory[index]);
        }
    }

    @Test
    void zeroCapacityClearsAllStressPinsAndLeavesSignedSpeedIntact() {
        var graph = new NodeGraph();
        var stress = graph.addNode(STRESS, 0, 0);
        var rpm = graph.addNode(RPM, 0, 0);
        var eval = new GraphEvaluator(graph);
        eval.setKineticNetworkView(new Reading(0, 64, -12.5f));
        eval.evaluate(List.of(), Map.of(), .05f);
        for (int pin = 0; pin < STRESS.outputs; pin++) assertEquals(0f, eval.getNodeOutput(stress.id, pin));
        assertEquals(-12.5f, eval.getNodeOutput(rpm.id, 0));
    }
}
