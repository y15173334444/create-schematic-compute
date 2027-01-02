package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.graph.GraphEvaluator;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Feedback.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.*;
import static org.junit.jupiter.api.Assertions.*;

/** 第 91、92 项。只在测试副本上求值。 / Entries 91 and 92. Evaluate only test copies. */
class RelayTutorialTest {
    @Test
    void everyContactSourceHasTheRightReadingAndFeedback() {
        for (var type : List.of(RELAY_A, RELAY_B)) {
            var course = TutorialRegistry.builtIn(type);
            assertNotNull(course, type.id);
            TutorialGraphs.validate(course, type.id);
            assertEquals(2, course.initial().size());
            assertEquals(5, course.scenes().size());
            var contacts = new HashSet<Float>();
            for (var scene : course.scenes()) {
                assertTrue(scene.wires().containsAll(course.initial()));
                var graph = copy(course, scene.wires());
                var relay = target(graph, type);
                assertEquals(3, TutorialGraphs.visibleInputs(relay));
                assertEquals(type == RELAY_A ? 2 : 1, TutorialGraphs.visibleOutputs(relay));
                for (int i = 0; i < 3; i++) assertEquals("float:" + i, relay.inputPinId(i));
                for (int i = 0; i < relay.outputs(); i++) assertEquals("float:" + i, relay.outputPinId(i));

                var eval = new GraphEvaluator(graph);
                eval.evaluate(List.of(), Map.of(), .05f);
                assertEquals(8f, eval.getNodeInput(relay.id, 0));
                assertEquals(-3f, eval.getNodeInput(relay.id, 1));
                float contact = eval.getNodeInput(relay.id, 2);
                assertEquals(contact != 0, graph.hasInputConnection(relay.id, 2));
                contacts.add(contact);
                boolean high = contact > .5f;
                checkOutputs(eval, relay, high);
                String expected = type == RELAY_A ? (high ? "A 0 · B -3" : "A 8 · B 0") : (high ? "-3" : "8");
                assertEquals(expected, scene.readout(), scene.wires().toString());
                // 输出相同也要区分接线来源。 / Equal readings can come from different sources.
                float goal = type == RELAY_A ? 1f : .5f;
                assertEquals(contact == 0 ? HINT : contact == goal ? CORRECT : RETRY, scene.feedback());
            }
            assertEquals(Set.of(0f, 8f, -3f, .5f, 1f), contacts, type.id);
        }
    }

    @Test
    void switchingBackClearsTheOtherSideAndMissingDataNeverFallsBack() {
        for (var type : List.of(RELAY_A, RELAY_B)) {
            var course = TutorialRegistry.builtIn(type);
            var graph = copy(course, course.initial());
            var relay = target(graph, type);
            var contact = graph.nodes.stream().filter(n -> n.type == CONST && n.params[0] == .5f).findFirst().orElseThrow();
            assertTrue(graph.addConnectionWithPinIds(contact.id, contact.outputPinId(0), relay.id, relay.inputPinId(2)));
            var eval = new GraphEvaluator(graph);
            // 保留同一个求值器，跨过阈值后再切回。 / Cross the threshold and return on the same evaluator.
            for (float value : List.of(.5f, Math.nextUp(.5f), .5f)) {
                contact.params[0] = value;
                eval.evaluate(List.of(), Map.of(), .05f);
                checkOutputs(eval, relay, value > .5f);
            }
            for (int pin = 0; pin < 2; pin++) {
                contact.params[0] = pin;
                var id = relay.inputPinId(pin);
                var wire = graph.connections.stream()
                    .filter(c -> c.toId == relay.id && c.toPinId.equals(id)).findFirst().orElseThrow();
                assertTrue(graph.removeConnectionByPinIds(wire.fromId, wire.fromPinId, relay.id, id));
                eval.evaluate(List.of(), Map.of(), .05f);
                assertEquals(pin == 0 ? -3f : 8f, eval.getNodeInput(relay.id, 1 - pin));
                assertArrayEquals(new float[relay.outputs()], eval.getCurrentOutputs().get(relay.id));
                assertTrue(graph.addConnectionWithPinIds(wire.fromId, wire.fromPinId, relay.id, id));
            }
        }
    }

    private static void checkOutputs(GraphEvaluator eval, GraphNode relay, boolean high) {
        float[] expected = relay.type == RELAY_A
            ? (high ? new float[]{0, -3} : new float[]{8, 0})
            : new float[]{high ? -3 : 8};
        assertArrayEquals(expected, eval.getCurrentOutputs().get(relay.id), relay.type.id);
    }

    private static GraphNode target(NodeGraph graph, NodeType type) {
        return graph.nodes.stream().filter(n -> n.type == type).findFirst().orElseThrow();
    }

    private static NodeGraph copy(NodeTutorial course, List<NodeTutorial.Wire> wires) {
        var lesson = new TutorialLesson(course);
        for (var line : course.intro()) lesson.advance();
        lesson.skipDemo();
        lesson.advance();
        lesson.practice();
        for (var wire : wires) {
            if (!course.initial().contains(wire)) lesson.connect(wire.from(), wire.to());
        }
        assertEquals(TutorialGraphs.wiring(wires), lesson.connections());
        var graph = new TutorialCanvas(null, course).preview(lesson);
        assertTrue(graph.isIsolatedPreview());
        assertEquals(wires.size(), graph.connections.size());
        return graph.copy();
    }
}
