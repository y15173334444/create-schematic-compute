package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Port;
import io.github.y15173334444.create_schematic_compute.graph.GraphEvaluator;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.graph.BlockNodeAllowances.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.*;
import static org.junit.jupiter.api.Assertions.*;

/** 第 83 项。检查变速器专用入口、反转开关和接线后的原始转速。
 *  Entry 83. Check transmission admission, the reverse toggle and the raw RPM on the wire. */
class TargetSpeedTutorialTest {
    private static final Port NORMAL = new Port("rpm", "float:0");
    private static final Port FAST = new Port("fast", "float:0");
    private static final Port RPM = new Port(TX_OUT.id, "float:0");

    @Test
    void bothEntrancesRequireATransmissionEvenForLegacyNodes() {
        var course = TutorialRegistry.builtIn(TX_OUT);
        assertNotNull(course);
        TutorialGraphs.validate(course, TX_OUT.id);
        for (boolean library : List.of(false, true)) {
            int id = library ? 0 : 7;
            assertNull(TutorialController.resolve(library, id, TX_OUT, null, null));
            for (var host : List.of(BLUEPRINT, PROGRAM_COMPUTER, CNC_GEARBOX, KINETIC_GAUGE, CONTROL_SEAT,
                    SENSOR, MONITOR, RADAR, SPEED_PROXY, AMPLIFIER, SPEAKER))
                assertNull(TutorialController.resolve(library, id, TX_OUT, null, host::allows), host.hostKey());
            var target = TutorialController.resolve(library, id, TX_OUT, null, TRANSMISSION::allows);
            assertSame(course, target.course());
            assertEquals(id, target.nodeId());
            assertEquals(library, target.library());
        }
    }

    @Test
    void reversePracticeAndSkipSeedTheSameWiringGraph() {
        var course = TutorialRegistry.builtIn(TX_OUT);
        for (boolean skip : List.of(false, true)) {
            var lesson = new TutorialLesson(course);
            var canvas = new TutorialCanvas(null, course);
            var area = new TutorialUi.Layout(320, 240).canvas();
            canvas.layout(area.x(), area.y(), area.w(), area.h());
            var panel = canvas.preview(lesson);
            assertTrue(panel.isIsolatedPreview());
            var button = subject(panel);
            assertEquals(0, button.params[0]);
            if (skip) {
                lesson.skipPanel();
            } else {
                lesson.expandPanel();
                lesson.tick(TutorialLesson.DEMO_MS);
                assertEquals(PANEL_RESULT, lesson.phase());
                assertEquals(1, subject(canvas.preview(lesson)).params[0]);
                lesson.replay();
                assertEquals(0, subject(canvas.preview(lesson)).params[0]);
                lesson.skipDemo();
                lesson.advance();
                lesson.practice();
                assertEquals(PANEL_START, lesson.phase());
                assertEquals(0, subject(canvas.preview(lesson)).params[0]);
                lesson.expandPanel();
                canvas.preview(lesson);
                lesson.checkPanel(0);
                assertEquals(TutorialMotion.RETRY, lesson.motion());
                assertEquals(TutorialUi.PREFIX + "line.tx_out.retry", lesson.lineKey());
                var point = canvas.attention(lesson, 0, 0, true);
                assertTrue(canvas.click(point.x(), point.y(), 0, lesson));
                assertEquals(PANEL_PRACTICE, lesson.phase());
                canvas.release(point.x(), point.y(), 0, lesson);
                assertEquals(PANEL_PASSED, lesson.phase());
                assertEquals(1, button.params[0]);
                lesson.advance();
            }
            assertEquals(INTRO, lesson.phase());
            var graph = canvas.preview(lesson);
            assertNotSame(panel, graph);
            assertTrue(graph.isIsolatedPreview());
            var speed = subject(graph);
            assertArrayEquals(new float[]{1}, speed.params);
            assertEquals(1, TutorialGraphs.visibleInputs(speed));
            assertEquals(1, TutorialGraphs.visibleOutputs(speed));
            assertEquals(RPM.pinId(), speed.inputPinId(0));
            assertEquals(RPM.pinId(), speed.outputPinId(0));
            assertTrue(canvas.input(RPM).x() < canvas.output(RPM).x());
            assertEquals(1, speed.inputs());
            assertEquals(0, speed.type.editableParamCount());
        }
    }

    @Test
    void replayOverLimitRetryAndDisconnectKeepTheRawPinReading() {
        var course = TutorialRegistry.builtIn(TX_OUT);
        for (var layout : List.of(new TutorialUi.Layout(320, 240), new TutorialUi.Layout(854, 480))) {
            var lesson = new TutorialLesson(course);
            var canvas = new TutorialCanvas(null, course);
            var area = layout.canvas();
            canvas.layout(area.x(), area.y(), area.w(), area.h());
            lesson.skipPanel();
            checkReading(canvas, lesson, null, "0");
            assertTrue(canvas.output(NORMAL).y() < canvas.output(FAST).y());
            for (var line : course.intro()) lesson.advance();
            assertEquals(NORMAL, lesson.demoWire().from());
            assertEquals(RPM, lesson.demoWire().to());
            lesson.tick(TutorialLesson.DEMO_MS);
            assertEquals(RESULT, lesson.phase());
            checkReading(canvas, lesson, NORMAL, "-64.75");
            lesson.replay();
            checkReading(canvas, lesson, null, "0");
            lesson.skipDemo();
            checkReading(canvas, lesson, NORMAL, "-64.75");
            lesson.advance();
            assertEquals(INVITE, lesson.phase());
            lesson.practice();
            checkReading(canvas, lesson, null, "0");

            // 左右口同名、同 ID。右口可接下游，但回接自身无效。
            // The ports share a name and ID. The right pin can drive a downstream node, never itself.
            drag(canvas, lesson, RPM);
            assertEquals(course.practice().invalid(), lesson.lineKey());
            checkReading(canvas, lesson, null, "0");
            drag(canvas, lesson, FAST);
            assertEquals(PRACTICE, lesson.phase());
            assertEquals(TutorialMotion.RETRY, lesson.motion());
            assertEquals(TutorialUi.PREFIX + "line.tx_out.limited", lesson.lineKey());
            checkReading(canvas, lesson, FAST, "-300");
            drag(canvas, lesson, NORMAL);
            assertEquals(course.practice().occupied(), lesson.lineKey());
            checkReading(canvas, lesson, FAST, "-300");
            var input = canvas.pinCenter(RPM, true);
            assertTrue(canvas.deleteHovered(input.x(), input.y(), lesson));
            assertEquals(TutorialUi.PREFIX + "line.tx_out.empty", lesson.lineKey());
            checkReading(canvas, lesson, null, "0");
            drag(canvas, lesson, NORMAL);
            assertEquals(PASSED, lesson.phase());
            assertEquals(TutorialMotion.CORRECT, lesson.motion());
            assertEquals(TutorialUi.PREFIX + "line.tx_out.correct", lesson.lineKey());
            checkReading(canvas, lesson, NORMAL, "-64.75");
        }
    }

    private static void drag(TutorialCanvas canvas, TutorialLesson lesson, Port source) {
        var start = canvas.pinCenter(source, false);
        var end = canvas.pinCenter(RPM, true);
        assertTrue(canvas.click(start.x(), start.y(), 0, lesson));
        assertTrue(canvas.dragging());
        canvas.release(end.x(), end.y(), 0, lesson);
        assertFalse(canvas.dragging());
    }

    private static void checkReading(TutorialCanvas canvas, TutorialLesson lesson, Port source, String expected) {
        var graph = canvas.preview(lesson);
        var node = subject(graph);
        assertEquals(1, node.params[0]);
        assertEquals(expected, lesson.readout());
        assertEquals(source, lesson.source(RPM));
        assertEquals(source == null ? 0 : 1, graph.connections.size());
        if (source != null) {
            var wire = graph.connections.getFirst();
            assertEquals(source.pinId(), wire.fromPinId);
            assertEquals(node.id, wire.toId);
            assertEquals(RPM.pinId(), wire.toPinId);
        }
        // 只在测试副本上求值，反转空输入的 -0 与显示的 0 等价。
        // Evaluate a test copy only. A reversed unwired input may yield negative zero.
        var eval = new GraphEvaluator(graph.copy());
        eval.evaluate(List.of(), Map.of(), .05f);
        float raw = Float.parseFloat(expected);
        assertEquals(-raw, eval.getNodeInput(node.id, 0), 0f);
        assertEquals(raw, eval.getNodeOutput(node.id, 0), 0f);
    }

    private static GraphNode subject(NodeGraph graph) {
        return graph.nodes.stream().filter(n -> n.type == TX_OUT).findFirst().orElseThrow();
    }
}
