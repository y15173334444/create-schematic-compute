package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Port;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Wire;
import io.github.y15173334444.create_schematic_compute.graph.GraphEvaluator;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.TargetRecord;
import io.github.y15173334444.create_schematic_compute.radar.TargetAssignment;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.graph.BlockNodeAllowances.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.DEBUG_PROBE;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.TARGET_OUT;
import static org.junit.jupiter.api.Assertions.*;

/** 指南第 82 项。用雷达的实际分配和求值核对预设的五拍读数。
 *  Guide entry 82. Check the five scripted ticks against radar assignment and evaluation. */
class TargetOutputTutorialTest {
    private static final Port PROBE = new Port("probe", "float:0");
    private static final int DISTANCE = 4;
    private static final List<String> ROWS = List.of("x", "y", "z", "id", "distance");
    private static final List<String> READOUTS = List.of("X  3.5 → 0 → 0.5", "Y  64.5 → 0 → 66.5 → 64.5",
        "Z  4.5 → 0.5 → 0 → 0.5", "ID  27 → 0 → -8", "d  5 → 3 → 0 → 2 → 0");

    private static Port output(int pin) { return new Port(TARGET_OUT.id, "float:" + pin); }

    @Test
    void onlyRadarOffersTheCourseOnTheCanvasAndInTheLibrary() {
        var course = TutorialRegistry.builtIn(TARGET_OUT);
        assertSame(InputTutorials.course(TARGET_OUT), course);
        TutorialGraphs.validate(course, TARGET_OUT.id);
        assertEquals(ROWS.size(), course.scenes().size());
        assertTrue(RADAR.allows(DEBUG_PROBE));
        for (boolean library : List.of(false, true)) {
            int id = library ? 0 : 7;
            assertNull(TutorialController.resolve(library, id, TARGET_OUT, null, null));
            for (var host : List.of(BLUEPRINT, PROGRAM_COMPUTER, CNC_GEARBOX, KINETIC_GAUGE, CONTROL_SEAT,
                    SENSOR, MONITOR, SPEED_PROXY, TRANSMISSION, AMPLIFIER, SPEAKER))
                assertNull(TutorialController.resolve(library, id, TARGET_OUT, null, host::allows), host.hostKey());
            var target = TutorialController.resolve(library, id, TARGET_OUT, null, RADAR::allows);
            assertNotNull(target);
            assertSame(course, target.course());
            assertEquals(library, target.library());
            assertEquals(id, target.nodeId());
        }
    }

    @Test
    void replayAndRetryClearTheTraceAndOnlyDistancePasses() {
        var course = TutorialRegistry.builtIn(TARGET_OUT);
        for (var layout : List.of(new TutorialUi.Layout(320, 240), new TutorialUi.Layout(854, 480))) {
            var lesson = new TutorialLesson(course);
            var canvas = new TutorialCanvas(null, course);
            var area = layout.canvas();
            canvas.layout(area.x(), area.y(), area.w(), area.h());
            float spacing = canvas.output(output(1)).y() - canvas.output(output(0)).y();
            assertTrue(NodeRenderer.detailText(spacing / NodeRenderer.PH, false));
            assertEmpty(canvas, lesson);
            for (var line : course.intro()) lesson.advance();
            assertEquals(new Wire(output(DISTANCE), PROBE), lesson.demoWire());
            lesson.tick(TutorialLesson.DEMO_MS);
            assertEquals(RESULT, lesson.phase());
            assertTrace(canvas, lesson, DISTANCE);
            lesson.replay();
            assertEquals(DEMO, lesson.phase());
            assertEmpty(canvas, lesson);
            lesson.skipDemo();
            assertTrace(canvas, lesson, DISTANCE);
            lesson.advance();
            assertEquals(INVITE, lesson.phase());
            lesson.practice();
            assertEmpty(canvas, lesson);

            var input = canvas.pinCenter(PROBE, true);
            for (int pin = 0; pin < DISTANCE; pin++) {
                drag(canvas, lesson, pin);
                assertEquals(PRACTICE, lesson.phase());
                assertEquals(TutorialMotion.RETRY, lesson.motion());
                assertEquals(TutorialUi.PREFIX + "line.target_out.pin_" + pin, lesson.lineKey());
                assertTrace(canvas, lesson, pin);
                drag(canvas, lesson, DISTANCE);
                assertEquals(course.practice().occupied(), lesson.lineKey());
                assertTrace(canvas, lesson, pin);
                assertTrue(canvas.deleteHovered(input.x(), input.y(), lesson));
                assertEmpty(canvas, lesson);
            }
            drag(canvas, lesson, DISTANCE);
            assertEquals(PASSED, lesson.phase());
            assertEquals(TutorialMotion.CORRECT, lesson.motion());
            assertEquals(TutorialUi.PREFIX + "line.target_out.pin_4", lesson.lineKey());
            assertTrace(canvas, lesson, DISTANCE);
        }
    }

    private static void drag(TutorialCanvas canvas, TutorialLesson lesson, int pin) {
        var start = canvas.pinCenter(output(pin), false);
        var end = canvas.pinCenter(PROBE, true);
        assertTrue(canvas.click(start.x(), start.y(), 0, lesson));
        assertTrue(canvas.dragging());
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
        assertEquals(0, probe(graph).probeCount);
        assertNull(GraphChartEditor.probeReading(probe(graph), null, -1, false));
    }

    private static void assertTrace(TutorialCanvas canvas, TutorialLesson lesson, int pin) {
        assertEquals(Map.of(PROBE, output(pin)), lesson.connections());
        assertEquals(READOUTS.get(pin), lesson.readout());
        var table = InputTutorials.table(lesson.course()).current(lesson);
        assertEquals(pin, table.selected());
        var graph = canvas.preview(lesson);
        assertEquals(1, graph.connections.size());
        var wire = graph.connections.getFirst();
        assertEquals(output(pin).pinId(), wire.fromPinId);
        assertEquals(PROBE.pinId(), wire.toPinId);
        var probe = probe(graph);
        assertEquals(5, probe.probeCount);
        float last = Float.parseFloat(table.rows().get(pin).cells().getLast());
        assertEquals(last, GraphChartEditor.probeReading(probe, null, -1, false).value());
    }

    @TestFactory
    List<DynamicTest> everyPinMatchesTheAssignedTargetOnEveryTick() {
        return IntStream.range(0, ROWS.size()).mapToObj(pin ->
            DynamicTest.dynamicTest(ROWS.get(pin), () -> verifySamples(pin))).toList();
    }

    private static void verifySamples(int pin) {
        var course = TutorialRegistry.builtIn(TARGET_OUT);
        var lesson = new TutorialLesson(course);
        for (var line : course.intro()) lesson.advance();
        lesson.skipDemo();
        lesson.advance();
        lesson.practice();
        lesson.connect(output(pin), PROBE);
        var table = InputTutorials.table(course).current(lesson);
        assertEquals("tick", table.heading());
        assertEquals(ROWS, table.rows().stream().map(InputTutorials.Row::name).toList());
        var graph = new TutorialCanvas(null, course).preview(lesson);
        var trace = probe(graph);

        // 第三拍清除先前的分配。第五拍同一结构到达中心，最小锁定距离为 0，仍可分配。
        // Tick 3 clears the previous assignment. On tick 5 the same structure reaches the inclusive minimum of zero.
        var pos = new BlockPos(0, 64, 0);
        var ticks = List.of(List.of(mob(4.5)), List.of(mob(.5)), List.<TargetRecord>of(),
            List.of(TargetRecord.fromSableStructure(.5, 64.5, .5, .5, 66.5, .5, 7, "ship")),
            List.of(TargetRecord.fromSableStructure(.5, 64.5, .5, .5, 64.5, .5, 7, "ship")));
        var copy = graph.copy();
        var slots = TargetAssignment.outputs(copy);
        assertEquals(1, slots.size());
        var slot = slots.getFirst();
        var sink = probe(copy);
        var eval = new GraphEvaluator(copy);
        eval.setRadarPos(pos);
        eval.setTargetLookup(TargetAssignment::getTarget);
        try {
            for (int i = 0; i < ticks.size(); i++) {
                var targets = ticks.get(i);
                TargetAssignment.assign(pos, slots, targets, null, 0, 0);
                assertSame(targets.isEmpty() ? null : targets.getFirst(), TargetAssignment.getTarget(pos, slot.key()));
                eval.evaluate(List.of(), Map.of(), .05f);
                for (int row = 0; row < ROWS.size(); row++) {
                    var cells = table.rows().get(row).cells();
                    assertEquals(ticks.size(), cells.size());
                    assertEquals(eval.getNodeOutput(slot.node().id, row), Float.parseFloat(cells.get(i)),
                        ROWS.get(row) + " tick " + (i + 1));
                }
                float expected = eval.getNodeOutput(slot.node().id, pin);
                assertEquals(expected, eval.getNodeInput(sink.id, 0));
                assertEquals(expected, eval.getNodeOutput(sink.id, 0));
                int index = Math.floorMod(trace.probeHead - trace.probeCount + i, trace.probeHistory.length);
                assertEquals(expected, trace.probeHistory[index]);
            }
        } finally {
            TargetAssignment.clear(pos);
        }
    }

    private static TargetRecord mob(double z) {
        return new TargetRecord(3.5, 64.5, z, 27, (float) Math.hypot(3, z - .5), TargetRecord.TYPE_MOB, "mob");
    }
}
