package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Port;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Wire;
import io.github.y15173334444.create_schematic_compute.client.editor.InputTutorials.Row;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.*;
import static org.junit.jupiter.api.Assertions.*;

/** 指南第 94、95 项。按屏幕坐标接线，核对高亮行和探针的五拍历史。
 *  Guide entries 94–95. Wire by screen coordinates and verify the highlighted row and five probe samples. */
class KineticTutorialInteractionTest {
    private static final List<TutorialUi.Layout> LAYOUTS = List.of(
        new TutorialUi.Layout(320, 240), new TutorialUi.Layout(854, 480));
    private static final Port PROBE = new Port("probe", "float:0");
    private static final Row RATIO = new Row("ratio", List.of("0", "0.25", "1", "1.25", "0.5"));
    private static final List<Row> STRESS_ROWS = List.of(
        new Row("capacity", List.of("0", "256", "256", "256", "256")), RATIO,
        new Row("used", List.of("0", "64", "256", "320", "128")),
        new Row("unused", List.of("0", "0.75", "0", "0", "0.5")),
        new Row("left", List.of("0", "192", "0", "0", "128")));
    private static final List<Row> RPM_ROWS = List.of(RATIO, new Row("rpm", List.of("0", "64", "64", "0", "-64")));

    @Test
    void stressShowsEachPinUntilDeletionAndOnlyRemainingCapacityPasses() {
        for (var layout : LAYOUTS) play(STRESS, 3, layout);
    }

    @Test
    void speedReplaysTheStopAndReversalAndAcceptsTheSignedRpmWire() {
        for (var layout : LAYOUTS) play(RPM, 0, layout);
    }

    private static Port output(NodeType type, int pin) { return new Port(type.id, "float:" + pin); }

    private static void play(NodeType type, int goal, TutorialUi.Layout layout) {
        var course = InputTutorials.course(type);
        var lesson = new TutorialLesson(course);
        var canvas = new TutorialCanvas(null, course);
        var area = layout.canvas();
        canvas.layout(area.x(), area.y(), area.w(), area.h());
        if (type == STRESS) {
            float spacing = canvas.output(output(type, 1)).y() - canvas.output(output(type, 0)).y();
            assertTrue(NodeRenderer.detailText(spacing / NodeRenderer.PH, false));
        }
        assertEmpty(canvas, lesson);
        for (var line : course.intro()) lesson.advance();
        assertEquals(new Wire(output(type, goal), PROBE), lesson.demoWire());
        lesson.tick(TutorialLesson.DEMO_MS);
        assertEquals(RESULT, lesson.phase());
        assertTrace(canvas, lesson, type, goal);
        lesson.replay();
        assertEquals(DEMO, lesson.phase());
        assertEmpty(canvas, lesson);
        lesson.skipDemo();
        assertEquals(RESULT, lesson.phase());
        assertTrace(canvas, lesson, type, goal);
        lesson.advance();
        assertEquals(INVITE, lesson.phase());
        lesson.practice();
        assertEquals(PRACTICE, lesson.phase());
        assertEmpty(canvas, lesson);

        var input = canvas.pinCenter(PROBE, true);
        assertTrue(canvas.click(input.x(), input.y(), 0, lesson));
        assertFalse(canvas.dragging());
        canvas.release(input.x(), input.y(), 0, lesson);
        assertEquals(course.practice().invalid(), lesson.lineKey());
        assertEmpty(canvas, lesson);

        // 应力前三路均可观察。探针被占用时，改接剩余前须先删线。
        // Each of the first three stress pins can be inspected. Remove its wire before connecting Left.
        for (int pin = 0; pin < goal; pin++) {
            drag(canvas, lesson, output(type, pin));
            assertEquals(PRACTICE, lesson.phase());
            assertEquals(TutorialMotion.RETRY, lesson.motion());
            assertEquals(TutorialUi.PREFIX + "line.stress.pin_" + pin, lesson.lineKey());
            assertTrace(canvas, lesson, type, pin);
            drag(canvas, lesson, output(type, goal));
            assertEquals(course.practice().occupied(), lesson.lineKey());
            assertTrace(canvas, lesson, type, pin);
            assertTrue(canvas.deleteHovered(input.x(), input.y(), lesson));
            assertEmpty(canvas, lesson);
        }
        drag(canvas, lesson, output(type, goal));
        assertEquals(PASSED, lesson.phase());
        assertEquals(TutorialMotion.CORRECT, lesson.motion());
        assertEquals(TutorialUi.PREFIX + "line." + type.id + ".pin_" + goal, lesson.lineKey());
        assertTrace(canvas, lesson, type, goal);
    }

    private static void drag(TutorialCanvas canvas, TutorialLesson lesson, Port source) {
        var start = canvas.pinCenter(source, false);
        var end = canvas.pinCenter(PROBE, true);
        assertTrue(canvas.click(start.x(), start.y(), 0, lesson));
        assertTrue(canvas.dragging());
        canvas.drag(end.x(), end.y(), 0, end.x() - start.x(), end.y() - start.y());
        canvas.release(end.x(), end.y(), 0, lesson);
        assertFalse(canvas.dragging());
    }

    private static GraphNode probe(NodeGraph graph) {
        return graph.nodes.stream().filter(n -> n.type == DEBUG_PROBE).findFirst().orElseThrow();
    }

    private static void assertEmpty(TutorialCanvas canvas, TutorialLesson lesson) {
        assertTrue(lesson.connections().isEmpty());
        assertEquals("", lesson.readout());
        assertNull(InputTutorials.table(lesson.course()).current(lesson));
        var graph = canvas.preview(lesson);
        assertTrue(graph.isIsolatedPreview());
        assertTrue(graph.connections.isEmpty());
        var probe = probe(graph);
        assertEquals(0, probe.probeCount);
        assertNull(GraphChartEditor.probeReading(probe, null, -1, false));
    }

    private static void assertTrace(TutorialCanvas canvas, TutorialLesson lesson, NodeType type, int pin) {
        var source = output(type, pin);
        assertEquals(Map.of(PROBE, source), lesson.connections());
        var table = InputTutorials.table(lesson.course()).current(lesson);
        assertNotNull(table);
        assertEquals("tick", table.heading());
        assertEquals(type == STRESS ? STRESS_ROWS : RPM_ROWS, table.rows());
        assertEquals(pin + 1, table.selected());
        var cells = table.rows().get(table.selected()).cells();
        // 简短读数合并连续相同值，表格与探针保留满载和过载各自的一拍。
        // The readout collapses repeats. Both the table and probe keep separate full and overloaded ticks.
        String readout = type == RPM ? "RPM  0 → 64 → 0 → -64" : switch (pin) {
            case 0 -> "0 → 0.25 → 1 → 1.25 → 0.5";
            case 1 -> "SU  0 → 64 → 256 → 320 → 128";
            case 2 -> "0 → 0.75 → 0 → 0.5";
            case 3 -> "SU  0 → 192 → 0 → 128";
            default -> throw new AssertionError(pin);
        };
        assertEquals(readout, lesson.readout());
        var graph = canvas.preview(lesson);
        assertEquals(1, graph.connections.size());
        var wire = graph.connections.getFirst();
        assertEquals(source.pinId(), wire.fromPinId);
        assertEquals(PROBE.pinId(), wire.toPinId);
        var probe = probe(graph);
        assertEquals(5, probe.probeCount);
        for (int i = 0; i < probe.probeCount; i++) {
            int index = Math.floorMod(probe.probeHead - probe.probeCount + i, probe.probeHistory.length);
            assertEquals(Float.parseFloat(cells.get(i)), probe.probeHistory[index]);
        }
        assertEquals(Float.parseFloat(cells.getLast()), GraphChartEditor.probeReading(probe, null, -1, false).value());
    }
}
