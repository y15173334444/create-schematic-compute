package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Port;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Wire;
import io.github.y15173334444.create_schematic_compute.graph.GraphEvaluator;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.graph.BlockNodeAllowances.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.*;
import static org.junit.jupiter.api.Assertions.*;

/** 指南第 73 项。用发生器的前五拍核对正部和负部。
 *  Guide entry 73. Check both parts against the generator's first five ticks. */
class SplitTutorialTest {
    private static final Wire FEED = new Wire("generator", "float:0", "split", "float:0");
    private static final Port PLUS = new Port("split", "float:0"), MINUS = new Port("split", "float:1");
    private static final Port PROBE = new Port("probe", "float:0");
    private static final String LINE = TutorialUi.PREFIX + "line.split.";

    @Test
    void bothEntrancesFollowTheHostAllowance() {
        var course = TutorialRegistry.builtIn(SPLIT);
        assertSame(InputTutorials.course(SPLIT), course);
        TutorialGraphs.validate(course, SPLIT.id);
        for (boolean library : List.of(false, true)) {
            int id = library ? 0 : 7;
            assertNull(TutorialController.resolve(library, id, SPLIT, null, null));
            assertNull(TutorialController.resolve(library, id, SPLIT, null, PROGRAM_COMPUTER::allows));
            for (var host : List.of(BLUEPRINT, CONTROL_SEAT, SENSOR)) {
                assertTrue(host.allows(DEBUG_SIGNAL_GEN) && host.allows(DEBUG_PROBE));
                var target = TutorialController.resolve(library, id, SPLIT, null, host::allows);
                assertNotNull(target, host.hostKey());
                assertSame(course, target.course());
                assertEquals(library, target.library());
                assertEquals(id, target.nodeId());
            }
        }
    }

    @Test
    void onlyTheOriginalScriptCanUseTheGeneratorAndItsProbe() {
        var course = TutorialRegistry.builtIn(SPLIT);
        var clone = new NodeTutorial(course.target(), course.nodes(), course.initial(), course.intro(),
            course.demo(), course.result(), course.practice(), course.scenes(), course.panel());
        assertEquals(course, clone);
        assertNull(InputTutorials.table(clone));
        assertThrows(IllegalArgumentException.class, () -> TutorialGraphs.validate(clone, SPLIT.id));
        var seat = TutorialRegistry.builtIn(KEYBOARD);
        assertTrue(InputTutorials.helper(seat, InputTutorials.PROBE));
        assertFalse(InputTutorials.helper(course, InputTutorials.PROBE));
        for (var spec : course.nodes()) {
            assertEquals(!spec.key().equals(course.target()), InputTutorials.helper(course, spec));
            assertFalse(InputTutorials.helper(seat, spec));
            assertFalse(InputTutorials.helper(clone, spec));
        }
        var generator = NodeGraph.isolatedPreview().addNode(DEBUG_SIGNAL_GEN, 0, 0);
        var params = generator.params.clone();
        var curve = generator.curveY.clone();
        InputTutorials.configure(clone, generator);
        InputTutorials.configure(seat, generator);
        assertArrayEquals(params, generator.params);
        assertArrayEquals(curve, generator.curveY);
    }

    @Test
    void replayAndRetryKeepTheFeedAndResetOnlyTheProbe() {
        var course = TutorialRegistry.builtIn(SPLIT);
        var lesson = new TutorialLesson(course);
        var canvas = new TutorialCanvas(null, course);
        var area = new TutorialUi.Layout(320, 240).canvas();
        canvas.layout(area.x(), area.y(), area.w(), area.h());
        assertEquals(INTRO, lesson.phase());
        assertEquals(List.of(FEED), course.initial());
        assertEquals(FEED.to(), lesson.focusInput());
        assertNull(canvas.output(PROBE));
        assertTrue(canvas.output(PLUS).y() < canvas.output(MINUS).y());
        checkEmpty(canvas, lesson);
        for (var line : course.intro()) lesson.advance();
        assertEquals(new Wire(MINUS, PROBE), lesson.demoWire());
        lesson.tick(TutorialLesson.DEMO_MS);
        assertEquals(RESULT, lesson.phase());
        checkSamples(canvas, lesson, 1);
        lesson.replay();
        assertEquals(DEMO, lesson.phase());
        checkEmpty(canvas, lesson);
        lesson.skipDemo();
        assertEquals(RESULT, lesson.phase());
        checkSamples(canvas, lesson, 1);
        lesson.advance();
        lesson.practice();
        assertEquals(PRACTICE, lesson.phase());
        assertEquals(PROBE, lesson.focusInput());
        checkEmpty(canvas, lesson);

        // 不允许拆除发生器，也不能绕开分割直接接到探针。
        // Keep the feed intact and reject a direct generator-to-probe bypass.
        drag(canvas, lesson, FEED.from(), FEED.to());
        assertEquals(LINE + "fixed", lesson.lineKey());
        remove(canvas, lesson, FEED.to());
        assertEquals(LINE + "fixed", lesson.lineKey());
        drag(canvas, lesson, FEED.from(), PROBE);
        assertEquals(course.practice().invalid(), lesson.lineKey());
        checkEmpty(canvas, lesson);

        // 小窗口中先接上排，再试下排。删线前保留正部的读数与高亮。
        // In a small window, try the top pin first. Its trace and highlight persist until deletion.
        drag(canvas, lesson, PLUS, PROBE);
        assertEquals(PRACTICE, lesson.phase());
        assertEquals(TutorialMotion.RETRY, lesson.motion());
        assertEquals(LINE + "pin_0", lesson.lineKey());
        checkSamples(canvas, lesson, 0);
        drag(canvas, lesson, MINUS, PROBE);
        assertEquals(course.practice().occupied(), lesson.lineKey());
        checkSamples(canvas, lesson, 0);
        remove(canvas, lesson, PROBE);
        checkEmpty(canvas, lesson);
        drag(canvas, lesson, MINUS, PROBE);
        assertEquals(PASSED, lesson.phase());
        assertEquals(TutorialMotion.CORRECT, lesson.motion());
        assertEquals(LINE + "pin_1", lesson.lineKey());
        checkSamples(canvas, lesson, 1);
    }

    @Test
    void bothPinLabelsRemainVisibleInTheMinimumWindow() {
        var canvas = new TutorialCanvas(null, TutorialRegistry.builtIn(SPLIT));
        var area = new TutorialUi.Layout(320, 240).canvas();
        canvas.layout(area.x(), area.y(), area.w(), area.h());
        float spacing = canvas.output(MINUS).y() - canvas.output(PLUS).y();
        assertTrue(NodeRenderer.detailText(spacing / NodeRenderer.PH, false));
    }

    private static void drag(TutorialCanvas canvas, TutorialLesson lesson, Port from, Port to) {
        var start = canvas.pinCenter(from, false);
        var end = canvas.pinCenter(to, true);
        assertTrue(canvas.click(start.x(), start.y(), 0, lesson));
        assertTrue(canvas.dragging());
        canvas.release(end.x(), end.y(), 0, lesson);
        assertFalse(canvas.dragging());
    }

    private static void remove(TutorialCanvas canvas, TutorialLesson lesson, Port input) {
        var pin = canvas.pinCenter(input, true);
        assertTrue(canvas.deleteHovered(pin.x(), pin.y(), lesson));
    }

    private static GraphNode node(NodeGraph graph, NodeType type) {
        return graph.nodes.stream().filter(n -> n.type == type).findFirst().orElseThrow();
    }

    private static void checkEmpty(TutorialCanvas canvas, TutorialLesson lesson) {
        assertEquals(Map.of(FEED.to(), FEED.from()), lesson.connections());
        assertEquals("", lesson.readout());
        assertNull(InputTutorials.table(lesson.course()).current(lesson));
        var graph = canvas.preview(lesson);
        assertTrue(graph.isIsolatedPreview());
        assertEquals(3, graph.nodes.size());
        assertEquals(1, graph.connections.size());
        var wire = graph.connections.getFirst();
        assertEquals(node(graph, DEBUG_SIGNAL_GEN).id, wire.fromId);
        assertEquals(node(graph, SPLIT).id, wire.toId);
        assertNull(GraphChartEditor.probeReading(node(graph, DEBUG_PROBE), null, -1, false));
    }

    private static void checkSamples(TutorialCanvas canvas, TutorialLesson lesson, int pin) {
        assertEquals(Map.of(FEED.to(), FEED.from(), PROBE, pin == 0 ? PLUS : MINUS), lesson.connections());
        assertEquals(pin == 0 ? "+out  3 → 0" : "-out  0 → 3", lesson.readout());
        var table = InputTutorials.table(lesson.course()).current(lesson);
        assertEquals("tick", table.heading());
        assertEquals(pin + 1, table.selected());
        assertEquals(List.of("input", "positive", "negative"),
            table.rows().stream().map(InputTutorials.Row::name).toList());
        var graph = canvas.preview(lesson);
        assertEquals(2, graph.connections.size());
        var probe = node(graph, DEBUG_PROBE);
        assertEquals(5, probe.probeCount);

        // 每次在临时图的副本上从相位 0 开始，逐拍核对两路输出、对照表和探针。
        // Start at phase zero on a fresh copy. Verify both outputs, the table and the probe every tick.
        var copy = graph.copy();
        var generator = node(copy, DEBUG_SIGNAL_GEN);
        var split = node(copy, SPLIT);
        var sink = node(copy, DEBUG_PROBE);
        var eval = new GraphEvaluator(copy);
        float[] expected = {3, 3, 0, -3, -3};
        for (int i = 0; i < expected.length; i++) {
            eval.evaluate(List.of(), Map.of(), .05f);
            float input = eval.getNodeOutput(generator.id, 0);
            float positive = eval.getNodeOutput(split.id, 0);
            float negative = eval.getNodeOutput(split.id, 1);
            float sample = eval.getNodeOutput(sink.id, 0);
            assertEquals(expected[i], input);
            assertEquals(input, eval.getNodeInput(split.id, 0));
            assertEquals(input, positive - negative);
            assertEquals(0f, Math.min(positive, negative));
            assertEquals(input, Float.parseFloat(table.rows().get(0).cells().get(i)));
            assertEquals(positive, Float.parseFloat(table.rows().get(1).cells().get(i)));
            assertEquals(negative, Float.parseFloat(table.rows().get(2).cells().get(i)));
            assertEquals(pin == 0 ? positive : negative, sample);
            int index = Math.floorMod(probe.probeHead - probe.probeCount + i, probe.probeHistory.length);
            assertEquals(sample, probe.probeHistory[index]);
        }
        assertEquals(pin == 0 ? 0f : 3f, GraphChartEditor.probeReading(probe, null, -1, false).value());
    }
}
