package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Wire;
import io.github.y15173334444.create_schematic_compute.graph.DebugSignals;
import io.github.y15173334444.create_schematic_compute.graph.GraphEvaluator;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.*;
import static org.junit.jupiter.api.Assertions.*;

/** 指南第 89、90 项。两路末值都是 2，按接线和五拍历史辨认来源。
 *  Guide entries 89–90. Both sources end at 2. Check the wire and all five samples to tell them apart. */
class DebugSignalTutorialTest {
    private static final List<TutorialUi.Layout> LAYOUTS = List.of(
        new TutorialUi.Layout(320, 240), new TutorialUi.Layout(854, 480));
    private static final Wire OUTPUT = new Wire(DEBUG_SIGNAL_GEN.id, "float:0", "probe", "float:0");
    private static final Wire WAVE = new Wire("generator", "float:0", DEBUG_PROBE.id, "float:0");
    private static final Wire CONSTANT = new Wire("constant", "float:0", DEBUG_PROBE.id, "float:0");

    @Test
    void generatorWrapsOnTickFourAndRepeatsThePeakOnTickFive() {
        for (var layout : LAYOUTS) {
            var lesson = new TutorialLesson(InputTutorials.course(DEBUG_SIGNAL_GEN));
            var canvas = replayAndPractice(lesson, layout, OUTPUT);
            drag(canvas, lesson, OUTPUT);
            assertEquals(PASSED, lesson.phase());
            assertEquals(TutorialMotion.CORRECT, lesson.motion());
            checkSamples(canvas, lesson, OUTPUT);
        }
    }

    @Test
    void probeKeepsTheConstantTraceUntilDeletionThenAcceptsTheWave() {
        for (var layout : LAYOUTS) {
            var lesson = new TutorialLesson(InputTutorials.course(DEBUG_PROBE));
            var canvas = replayAndPractice(lesson, layout, WAVE);
            assertTrue(canvas.output(WAVE.from()).y() < canvas.output(CONSTANT.from()).y());
            drag(canvas, lesson, CONSTANT);
            assertEquals(PRACTICE, lesson.phase());
            assertEquals(TutorialMotion.RETRY, lesson.motion());
            checkSamples(canvas, lesson, CONSTANT);

            drag(canvas, lesson, WAVE);
            assertEquals(lesson.course().practice().occupied(), lesson.lineKey());
            checkSamples(canvas, lesson, CONSTANT);
            var input = canvas.pinCenter(CONSTANT.to(), true);
            assertTrue(canvas.deleteHovered(input.x(), input.y(), lesson));
            checkEmpty(canvas, lesson);
            drag(canvas, lesson, WAVE);
            assertEquals(PASSED, lesson.phase());
            assertEquals(TutorialMotion.CORRECT, lesson.motion());
            checkSamples(canvas, lesson, WAVE);
        }
    }

    private static TutorialCanvas replayAndPractice(TutorialLesson lesson, TutorialUi.Layout layout, Wire demo) {
        var canvas = new TutorialCanvas(null, lesson.course());
        var area = layout.canvas();
        canvas.layout(area.x(), area.y(), area.w(), area.h());
        lesson.skipPanel();
        assertEquals(INTRO, lesson.phase());
        checkEmpty(canvas, lesson);
        assertNull(canvas.output(demo.to()));
        for (var line : lesson.course().intro()) lesson.advance();
        assertEquals(demo, lesson.demoWire());
        lesson.tick(TutorialLesson.DEMO_MS);
        assertEquals(RESULT, lesson.phase());
        checkSamples(canvas, lesson, demo);
        lesson.replay();
        assertEquals(DEMO, lesson.phase());
        checkEmpty(canvas, lesson);
        lesson.skipDemo();
        assertEquals(RESULT, lesson.phase());
        checkSamples(canvas, lesson, demo);
        lesson.advance();
        assertEquals(INVITE, lesson.phase());
        lesson.practice();
        assertEquals(PRACTICE, lesson.phase());
        assertEquals(demo.to(), lesson.focusInput());
        checkEmpty(canvas, lesson);

        // 探针只有输入可见，不能从这里开始拖线。
        // Only the probe input is visible. It cannot start a wire.
        var input = canvas.pinCenter(demo.to(), true);
        assertTrue(canvas.click(input.x(), input.y(), 0, lesson));
        assertFalse(canvas.dragging());
        canvas.release(input.x(), input.y(), 0, lesson);
        assertEquals(lesson.course().practice().invalid(), lesson.lineKey());
        checkEmpty(canvas, lesson);
        return canvas;
    }

    private static void drag(TutorialCanvas canvas, TutorialLesson lesson, Wire wire) {
        var start = canvas.pinCenter(wire.from(), false);
        var end = canvas.pinCenter(wire.to(), true);
        assertTrue(canvas.click(start.x(), start.y(), 0, lesson));
        assertTrue(canvas.dragging());
        canvas.release(end.x(), end.y(), 0, lesson);
        assertFalse(canvas.dragging());
    }

    private static GraphNode node(NodeGraph graph, NodeType type) {
        return graph.nodes.stream().filter(n -> n.type == type).findFirst().orElseThrow();
    }

    private static void checkEmpty(TutorialCanvas canvas, TutorialLesson lesson) {
        assertTrue(lesson.connections().isEmpty());
        assertEquals("", lesson.readout());
        assertNull(InputTutorials.table(lesson.course()).current(lesson));
        var graph = canvas.preview(lesson);
        assertTrue(graph.isIsolatedPreview());
        assertTrue(graph.connections.isEmpty());
        var probe = node(graph, DEBUG_PROBE);
        assertEquals(0, probe.probeCount);
        assertNull(GraphChartEditor.probeReading(probe, null, -1, false));
    }

    private static void checkSamples(TutorialCanvas canvas, TutorialLesson lesson, Wire expected) {
        boolean generatorLesson = expected.equals(OUTPUT);
        boolean constant = expected.equals(CONSTANT);
        assertEquals(Map.of(expected.to(), expected.from()), lesson.connections());
        assertFalse(lesson.readout().isBlank());
        var table = InputTutorials.table(lesson.course()).current(lesson);
        assertNotNull(table);
        assertEquals("tick", table.heading());
        assertEquals(generatorLesson ? 2 : constant ? 1 : 0, table.selected());
        assertEquals(generatorLesson ? List.of("x", "curve", "output") : List.of("wave", "constant"),
            table.rows().stream().map(InputTutorials.Row::name).toList());
        for (var row : table.rows()) assertEquals(5, row.cells().size());
        var graph = canvas.preview(lesson);
        assertEquals(generatorLesson ? 2 : 3, graph.nodes.size());
        assertEquals(1, graph.connections.size());
        var wire = graph.connections.getFirst();
        var probe = node(graph, DEBUG_PROBE);
        assertEquals(node(graph, constant ? CONST : DEBUG_SIGNAL_GEN).id, wire.fromId);
        assertEquals(probe.id, wire.toId);
        assertEquals(expected.from().pinId(), wire.fromPinId);
        assertEquals(expected.to().pinId(), wire.toPinId);
        if (!generatorLesson) assertEquals(5f, probe.params[0]);
        assertEquals(5, probe.probeCount);
        assertEquals(2f, GraphChartEditor.probeReading(probe, null, -1, false).value());
        checkEvaluation(graph, table);
    }

    private static void checkEvaluation(NodeGraph graph, InputTutorials.Comparison table) {
        // 每轮从相位零开始。仅测试在独立副本上求值，原图保留教程写入的探针历史。
        // Start at phase zero each round. Evaluate a copy only in the test, preserving the scripted history.
        var probe = node(graph, DEBUG_PROBE);
        var copy = graph.copy();
        var generator = node(copy, DEBUG_SIGNAL_GEN);
        var steady = copy.nodes.stream().filter(n -> n.type == CONST).findFirst().orElse(null);
        int sourceId = copy.connections.getFirst().fromId;
        var sink = node(copy, DEBUG_PROBE);
        assertEquals(DebugSignals.SET_MANUAL, generator.params[0]);
        assertEquals(DebugSignals.OUT_FREQ, generator.params[1]);
        assertEquals(.25f, generator.params[2]);
        assertEquals(2f, generator.params[3]);
        assertArrayEquals(new float[]{0, .25f, .75f, 1}, generator.curveX);
        assertArrayEquals(new float[]{0, 1, -1, 0}, generator.curveY);
        var eval = new GraphEvaluator(copy);
        float[] phases = {.25f, .5f, .75f, 0, .25f};
        float[] wave = {2, 0, -2, 0, 2};
        for (int i = 0; i < wave.length; i++) {
            eval.evaluate(List.of(), Map.of(), .05f);
            float x = eval.captureSnapshot().getDebugTime(generator.id);
            float output = eval.getNodeOutput(generator.id, 0);
            assertEquals(phases[i], x, "phase at tick " + (i + 1));
            assertEquals(wave[i], output, "output at tick " + (i + 1));
            if (steady == null) {
                assertEquals(x, Float.parseFloat(table.rows().get(0).cells().get(i)));
                assertEquals(output / generator.params[3], Float.parseFloat(table.rows().get(1).cells().get(i)));
                assertEquals(output, Float.parseFloat(table.rows().get(2).cells().get(i)));
            } else {
                float flat = eval.getNodeOutput(steady.id, 0);
                assertEquals(2f, flat);
                assertEquals(output, Float.parseFloat(table.rows().get(0).cells().get(i)));
                assertEquals(flat, Float.parseFloat(table.rows().get(1).cells().get(i)));
            }
            float sample = eval.getNodeOutput(sourceId, 0);
            assertEquals(sample, eval.getNodeInput(sink.id, 0));
            assertEquals(sample, eval.getNodeOutput(sink.id, 0));
            int index = Math.floorMod(probe.probeHead - probe.probeCount + i, probe.probeHistory.length);
            assertEquals(sample, probe.probeHistory[index], "probe at tick " + (i + 1));
        }
    }
}
