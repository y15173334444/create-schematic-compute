package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Feedback;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Port;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Scene;
import io.github.y15173334444.create_schematic_compute.graph.GraphEvaluator;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.Vec3f;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.*;
import static org.junit.jupiter.api.Assertions.*;

/** 第 102–111 课。只在测试中对示例图副本求值。
 *  Lessons 102–111. Evaluate copies of the example graphs only in tests. */
class VectorTutorialTest {
    private record Example(NodeType type, int states, String goal) {}

    private static final List<Example> EXAMPLES = List.of(
        new Example(VEC3_CONST, 8, "(3, 4, 12)"),
        new Example(VEC3_JOIN, 64, "(3, 4, 12)"),
        new Example(VEC3_SPLIT, 3, "Y  4"),
        new Example(VEC3_ADD, 9, "(4, 6, 3)"),
        new Example(VEC3_SUB, 9, "(2, 2, -3)"),
        new Example(VEC3_SCALE, 6, "(-6, -8, 0)"),
        new Example(VEC3_DOT, 9, "0"),
        new Example(VEC3_CROSS, 9, "(0, 0, 1)"),
        new Example(VEC3_LENGTH, 3, "5"),
        new Example(VEC3_NORMALIZE, 3, "(0.6, 0.8, 0)")
    );

    @TestFactory
    List<DynamicTest> allWiringStatesMatchTheServer() {
        var tests = new ArrayList<DynamicTest>();
        for (var ex : EXAMPLES) {
            var course = TutorialRegistry.builtIn(ex.type);
            assertNotNull(course, ex.type.id);
            assertEquals(ex.type.id, course.target());
            TutorialGraphs.validate(course, ex.type.id);
            assertEquals(ex.states, course.scenes().size(), ex.type.id);
            assertEquals(ex.type == VEC3_SPLIT ? 1 : 0, course.initial().size(), ex.type.id);
            for (var scene : course.scenes()) {
                tests.add(DynamicTest.dynamicTest(ex.type.id + " " + scene.wires(), () -> check(ex, course, scene)));
            }
        }
        return tests;
    }

    private static void check(Example ex, NodeTutorial course, Scene scene) {
        var lesson = new TutorialLesson(course);
        var canvas = new TutorialCanvas(null, course);
        lesson.skipPanel();
        for (var line : course.intro()) lesson.advance();
        for (var demo : course.demo()) {
            assertEquals(demo.wire(), lesson.demoWire());
            lesson.tick(TutorialLesson.DEMO_MS);
            assertEquals(demo.wire().from(), lesson.source(demo.wire().to()));
            assertFalse(lesson.readout().isEmpty());
        }
        assertEquals(RESULT, lesson.phase());
        assertEquals(ex.goal, lesson.readout());
        var solution = Map.copyOf(lesson.connections());
        assertEquals(ex.type == VEC3_CONST ? 1 : ex.type == VEC3_SPLIT ? 2 : ex.type.inputs, solution.size());
        lesson.advance();
        lesson.practice();
        assertEquals(PRACTICE, lesson.phase());
        assertEquals(TutorialGraphs.wiring(course.initial()), lesson.connections());

        // 单接 Z 就会过关。多行覆盖时先接 X、Y，其余课程按反序练习。
        // Z alone passes. Wire any X/Y overrides first, and try other lessons in reverse order.
        var wires = new ArrayList<>(scene.wires());
        wires.removeAll(course.initial());
        if (ex.type == VEC3_CONST) wires.sort(Comparator.comparing(w -> w.to().pinId()));
        else java.util.Collections.reverse(wires);
        for (var wire : wires) lesson.connect(wire.from(), wire.to());
        assertEquals(TutorialGraphs.wiring(scene.wires()), lesson.connections());
        assertEquals(scene.readout(), lesson.readout());
        if (!wires.isEmpty()) assertEquals(scene.dialogue(), lesson.lineKey());

        // 点积为 0 也可能只是缺线，只有一条 X 和一条 Y 才是正交示例的解。
        // An open input also gives a zero dot product. Require both axes for the orthogonal example.
        boolean exact = solution.equals(lesson.connections());
        boolean swapped = (ex.type == VEC3_ADD || ex.type == VEC3_DOT)
            && lesson.connections().size() == 2 && !exact
            && lesson.connections().values().containsAll(solution.values());
        assertEquals(exact || swapped ? PASSED : PRACTICE, lesson.phase());
        if (exact || swapped) {
            assertEquals(exact ? Feedback.CORRECT : Feedback.ALTERNATE, scene.feedback());
            assertEquals(ex.goal, lesson.readout());
        }

        checkReadout(ex.type, canvas.preview(lesson), lesson, exact);
    }

    private static void checkReadout(NodeType type, NodeGraph preview, TutorialLesson lesson, boolean exact) {
        assertTrue(preview.isIsolatedPreview());
        var graph = preview.copy();
        assertEquals(lesson.connections().size(), graph.connections.size());
        for (var c : graph.connections) {
            assertEquals(graph.findNode(c.fromId).outputPinId(c.fromPin), c.fromPinId);
            assertEquals(graph.findNode(c.toId).inputPinId(c.toPin), c.toPinId);
        }
        var target = node(graph, type);
        var eval = new GraphEvaluator(graph);
        if (type == VEC3_SPLIT) {
            checkSplit(lesson, node(preview, DEBUG_PROBE), eval, target, node(graph, DEBUG_PROBE));
            return;
        }
        eval.evaluate(List.of(), Map.of(), .05f);
        if (type == VEC3_CONST) {
            assertArrayEquals(new float[]{3, 4, 0}, target.params);
            if (exact) assertNotNull(lesson.source(new Port(type.id, "float:2")));
        }
        if (exact) checkSources(type, graph, eval);
        var text = lesson.readout();
        if (type == VEC3_DOT || type == VEC3_LENGTH) {
            assertEquals("float:0", target.outputPinId(0));
            assertEquals(eval.getNodeOutput(target.id, 0), Float.parseFloat(text));
        } else {
            assertEquals("vec3:0", target.outputPinId(0));
            var vector = eval.vec3Out(target.id, 0);
            assertTrue(text.startsWith("(") && text.endsWith(")"), text);
            var parts = text.substring(1, text.length() - 1).split(", ", -1);
            assertEquals(3, parts.length, text);
            // 负因子会产生 -0.0，读数统一显示为 0。
            // A negative factor can produce -0.0, displayed as 0.
            assertEquals(vector.x(), Float.parseFloat(parts[0]), 1e-6f);
            assertEquals(vector.y(), Float.parseFloat(parts[1]), 1e-6f);
            assertEquals(vector.z(), Float.parseFloat(parts[2]), 1e-6f);
        }
    }

    // 演示固定 A、B 的顺序，即使交换后加法和点积读数相同。
    // Check the demonstrated A/B order even when swapping preserves the sum or dot product.
    private static void checkSources(NodeType type, NodeGraph graph, GraphEvaluator eval) {
        var base = new Vec3f(3, 4, 0);
        List<Vec3f> vectors = switch (type) {
            case VEC3_ADD, VEC3_SUB -> List.of(base, new Vec3f(1, 2, 3));
            case VEC3_DOT, VEC3_CROSS -> List.of(new Vec3f(1, 0, 0), new Vec3f(0, 1, 0));
            case VEC3_SCALE, VEC3_LENGTH, VEC3_NORMALIZE -> List.of(base);
            default -> List.of();
        };
        for (var wire : graph.connections) {
            if (wire.fromPinId.equals("vec3:0"))
                assertEquals(vectors.get(wire.toPin), eval.vec3Out(wire.fromId, 0));
        }
        if (type == VEC3_LENGTH || type == VEC3_NORMALIZE) {
            assertTrue(graph.nodes.stream().anyMatch(n -> n.type == VEC3_CONST && Vec3f.ZERO.equals(eval.vec3Out(n.id, 0))));
        }
        if (type == VEC3_SCALE) assertEquals(List.of(-2f, .5f), graph.nodes.stream()
            .filter(n -> n.type == CONST).map(n -> n.params[0]).sorted().toList());
    }

    private static GraphNode node(NodeGraph graph, NodeType type) {
        return graph.nodes.stream().filter(n -> n.type == type).findFirst().orElseThrow();
    }

    private static void checkSplit(TutorialLesson lesson, GraphNode trace, GraphEvaluator eval,
                                   GraphNode split, GraphNode probe) {
        var selected = lesson.source(InputTutorials.probeInput(lesson.course()));
        assertEquals(split.type.id, selected.node());
        int pin = split.outputPinIndex(selected.pinId());
        assertEquals(pin == 1 ? PASSED : PRACTICE, lesson.phase());
        int[] values = {3, 4, 12};
        assertEquals("XYZ".charAt(pin) + "  " + values[pin], lesson.readout());
        assertEquals(5, trace.probeCount);
        for (int tick = 0; tick < 5; tick++) {
            eval.evaluate(List.of(), Map.of(), .05f);
            for (int i = 0; i < values.length; i++)
                assertEquals((float) values[i], eval.getNodeOutput(split.id, i));
            float sample = eval.getNodeOutput(probe.id, 0);
            assertEquals((float) values[pin], sample);
            assertEquals(sample, trace.probeHistory[tick]);
        }
    }
}
