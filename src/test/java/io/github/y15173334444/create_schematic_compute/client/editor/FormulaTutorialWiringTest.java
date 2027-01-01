package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Port;
import io.github.y15173334444.create_schematic_compute.graph.GraphEvaluator;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.CONST;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.FORMULA;
import static org.junit.jupiter.api.Assertions.*;

class FormulaTutorialWiringTest {
    private final NodeTutorial course = TutorialRegistry.builtIn(FORMULA);
    private final TutorialLesson lesson = new TutorialLesson(course);
    private final TutorialCanvas canvas = new TutorialCanvas(null, course);
    private final Port goal = new Port(course.target(), "float:goal");
    private final Port now = new Port(course.target(), "float:now");
    private final Port gap = new Port(course.target(), "float:gap");
    private final Port eight = constant(8), three = constant(3);

    private Port constant(int value) {
        var node = course.nodes().stream().filter(n -> n.typeId().equals(CONST.id) && n.value() == value)
            .findFirst().orElseThrow();
        return new Port(node.key(), "float:0");
    }

    private void startDemo() {
        lesson.skipPanel();
        assertEquals(INTRO, lesson.phase());
        for (var line : course.intro()) lesson.advance();
        assertEquals(DEMO, lesson.phase());
    }

    @Test
    void skippingTheScriptPanelStillBuildsTheNamedPinsBeforeTheDemo() {
        TutorialGraphs.validate(course, FORMULA.id);
        startDemo();
        var graph = canvas.preview(lesson);
        assertTrue(graph.isIsolatedPreview());
        var node = graph.nodes.stream().filter(n -> n.type == FORMULA).findFirst().orElseThrow();
        assertEquals("gap = goal - now\n@output gap", node.formula);
        assertEquals(List.of("goal", "now"), node.cachedScript.inputVars);
        assertEquals(List.of("gap"), node.cachedScript.outputLabels);
        assertEquals(goal.pinId(), node.inputPinId(0));
        assertEquals(now.pinId(), node.inputPinId(1));
        assertEquals(gap.pinId(), node.outputPinId(0));
        assertEquals(goal, lesson.demoWire().to());
        lesson.tick(TutorialLesson.DEMO_MS);
        assertEquals(now, lesson.demoWire().to());
        checkReadout(8, 0);
        lesson.tick(TutorialLesson.DEMO_MS);
        assertEquals(RESULT, lesson.phase());
        checkReadout(8, 3);
        lesson.replay();
        checkReadout(0, 0);
        lesson.skipDemo();
        checkReadout(8, 3);
    }

    @Test
    void allNineWiringsCanBeReachedByDraggingAndRemovingWiresAcrossResizes() {
        startDemo();
        lesson.skipDemo();
        lesson.advance();
        lesson.practice();
        assertEquals(PRACTICE, lesson.phase());
        assertEquals(9, course.scenes().size());
        checkReadout(0, 0);

        // 先接反，再共用同一个输出，最后修正。 / Swap inputs, share a source, then correct the wiring.
        resize(320, 240);
        drag(eight, now);
        checkReadout(0, 8);
        drag(three, goal);
        checkReadout(3, 8);
        resize(1280, 720);
        remove(now);
        checkReadout(3, 0);
        drag(three, now);
        checkReadout(3, 3);
        remove(goal);
        checkReadout(0, 3);
        remove(now);
        checkReadout(0, 0);

        resize(640, 360);
        drag(eight, goal);
        checkReadout(8, 0);
        drag(eight, now);
        checkReadout(8, 8);
        drag(three, now);
        assertEquals(course.practice().occupied(), lesson.lineKey());
        checkReadout(8, 8);
        resize(320, 240);
        remove(now);
        checkReadout(8, 0);
        drag(three, now);
        checkReadout(8, 3);
        assertEquals(PASSED, lesson.phase());
        assertEquals(TutorialMotion.CORRECT, lesson.motion());
    }

    private void resize(int width, int height) {
        var view = new TutorialUi.Layout(width, height).canvas();
        canvas.layout(view.x(), view.y(), view.w(), view.h());
        for (var p : List.of(canvas.output(eight), canvas.output(three), canvas.input(goal),
                canvas.input(now), canvas.output(gap))) assertTrue(view.has(p.x(), p.y()), p.toString());
        assertTrue(canvas.input(goal).y() < canvas.input(now).y());
    }

    private void drag(Port source, Port pin) {
        assertEquals(PRACTICE, lesson.phase());
        var from = canvas.output(source);
        var to = canvas.input(pin);
        assertTrue(canvas.click(from.x(), from.y(), 0, lesson));
        assertTrue(canvas.dragging());
        canvas.drag(to.x(), to.y(), 0, to.x() - from.x(), to.y() - from.y());
        canvas.release(to.x(), to.y(), 0, lesson);
        assertFalse(canvas.dragging());
    }

    private void remove(Port pin) {
        assertEquals(PRACTICE, lesson.phase());
        var from = canvas.output(lesson.source(pin));
        var to = canvas.input(pin);
        assertTrue(canvas.deleteHovered(WireGeometry.bezierX(from.x(), to.x(), .9f),
            WireGeometry.bezierY(from.y(), to.y(), .9f), lesson));
        assertNull(lesson.source(pin));
    }

    // 只在测试中求值，同时检查输入，区分三种读数为零的接法。
    // Evaluate only in tests. Check both inputs to distinguish the three zero-result wirings.
    private void checkReadout(int target, int current) {
        var graph = canvas.preview(lesson);
        var node = graph.nodes.stream().filter(n -> n.type == FORMULA).findFirst().orElseThrow();
        assertEquals(target == 0 ? null : constant(target), lesson.source(goal));
        assertEquals(current == 0 ? null : constant(current), lesson.source(now));
        assertEquals(lesson.connections().size(), graph.connections.size());
        for (var wire : graph.connections) {
            assertEquals(node.id, wire.toId);
            assertEquals(node.inputPinId(wire.toPin), wire.toPinId);
            assertEquals("float:0", wire.fromPinId);
        }
        var evaluator = new GraphEvaluator(graph);
        evaluator.evaluate(List.of(), Map.of(), .05f);
        assertEquals((float) target, evaluator.getNodeInput(node.id, node.inputPinIndex(goal.pinId())));
        assertEquals((float) current, evaluator.getNodeInput(node.id, node.inputPinIndex(now.pinId())));
        assertEquals((float) (target - current), evaluator.getNodeOutput(node.id, node.outputPinIndex(gap.pinId())));
        assertEquals("gap = " + (target - current), lesson.readout());
        if (lesson.phase() == PRACTICE && target != 0 && current != 0)
            assertEquals(TutorialMotion.RETRY, lesson.motion());
    }
}
