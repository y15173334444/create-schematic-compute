package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Port;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Wire;
import io.github.y15173334444.create_schematic_compute.graph.GearboxCommandSink;
import io.github.y15173334444.create_schematic_compute.graph.GraphEvaluator;
import io.github.y15173334444.create_schematic_compute.graph.MotionCommand;
import io.github.y15173334444.create_schematic_compute.graph.MotionQuota;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.RuntimeState;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.*;
import static org.junit.jupiter.api.Assertions.*;

/** 第 84–86 课。逐拍对照教学回放和临时图副本发出的指令。
 *  Entries 84–86. Compare playback with commands from a copy of the preview, tick by tick. */
class GearboxCommandTutorialTest {
    private record Example(NodeType type, int rpm, int value, String clockDone, String heldDone, float... params) {}
    private static final List<Example> EXAMPLES = List.of(
        new Example(MOVE, 256, 1, "00010100", "00100000", 1, 0),
        new Example(ROTATE, 100, -90, "00001001", "00010000", 90, 1),
        new Example(WAIT, 0, 3, "00001001", "00010000", 3)
    );
    private static final Port HIGH = new Port(TimingTutorials.HIGH.key(), "float:0");
    private static final Port CLOCK = new Port(TimingTutorials.CLOCK.key(), "float:0");

    @TestFactory
    List<DynamicTest> replaceHeldTriggerWithTwoPulses() {
        var tests = new ArrayList<DynamicTest>();
        for (var view : List.of(new TutorialUi.Layout(320, 240), new TutorialUi.Layout(854, 480)))
            for (var ex : EXAMPLES)
                tests.add(DynamicTest.dynamicTest(ex.type.id + "/" + view.width(), () -> practice(ex, view.canvas())));
        return tests;
    }

    private static void practice(Example ex, TutorialUi.Box area) {
        var course = TutorialRegistry.builtIn(ex.type);
        TutorialGraphs.validate(course, ex.type.id);
        var trigger = new Port(course.target(), "float:0");
        assertEquals(List.of(new Wire(HIGH, CLOCK)), course.initial());
        assertEquals(new Wire(CLOCK, trigger), course.demo().getFirst().wire());
        var lesson = new TutorialLesson(course);
        var canvas = new TutorialCanvas(null, course);
        canvas.layout(area.x(), area.y(), area.w(), area.h());
        var strip = new TutorialTimingStrip(area, ex.type);
        lesson.skipPanel();
        for (var line : course.intro()) lesson.advance();
        lesson.tick(TutorialLesson.DEMO_MS);
        assertEquals(RESULT, lesson.phase());
        assertEquals(CLOCK, lesson.source(trigger));
        assertTrue(lesson.timing().active());
        lesson.advance();
        lesson.practice();
        assertFalse(lesson.timing().active());
        assertEquals(1, canvas.preview(lesson).connections.size());

        drag(canvas, lesson, HIGH, trigger);
        assertEquals(PRACTICE, lesson.phase());
        assertEquals(TutorialMotion.RETRY, lesson.motion());
        checkTicks(ex, canvas, lesson, strip, false);
        drag(canvas, lesson, CLOCK, trigger);
        assertEquals(course.practice().occupied(), lesson.lineKey());
        assertEquals(HIGH, lesson.source(trigger));
        var pin = canvas.pinCenter(trigger, true);
        assertTrue(canvas.deleteHovered(pin.x(), pin.y(), lesson));
        assertEquals(TutorialGraphs.wiring(course.initial()), lesson.connections());
        assertEquals(1, canvas.preview(lesson).connections.size());
        assertFalse(lesson.timing().active());
        assertEquals("", lesson.readout());

        drag(canvas, lesson, CLOCK, trigger);
        assertEquals(PASSED, lesson.phase());
        assertEquals(TutorialMotion.CORRECT, lesson.motion());
        checkTicks(ex, canvas, lesson, strip, true);
    }

    private static void drag(TutorialCanvas canvas, TutorialLesson lesson, Port source, Port trigger) {
        var from = canvas.pinCenter(source, false);
        var to = canvas.pinCenter(trigger, true);
        assertTrue(canvas.click(from.x(), from.y(), 0, lesson));
        assertTrue(canvas.dragging());
        canvas.release(to.x(), to.y(), 0, lesson);
        assertFalse(canvas.dragging());
    }

    private static void checkTicks(Example ex, TutorialCanvas canvas, TutorialLesson lesson,
                                   TutorialTimingStrip strip, boolean clocked) {
        var graph = canvas.preview(lesson).copy();
        int id = graph.firstNodeIdOfType(ex.type);
        int clock = graph.firstNodeIdOfType(LOOP);
        assertArrayEquals(ex.params, graph.findNode(id).params);
        assertArrayEquals(new float[]{2, 2}, graph.findNode(clock).params);
        assertEquals(2, graph.connections.size());
        int source = clocked ? clock : graph.firstNodeIdOfType(CONST);
        assertTrue(graph.connections.stream().anyMatch(c -> c.fromId == source && c.toId == id
            && "float:0".equals(c.fromPinId) && "float:0".equals(c.toPinId)));

        var timing = lesson.timing();
        assertEquals(8, timing.size());
        assertEquals(0, timing.index());
        assertTrue(timing.playing());
        var state = new RuntimeState();
        var eval = new GraphEvaluator(graph);
        var host = new CommandQueue();
        eval.restoreSubState(state);
        eval.setCommandSink(host);
        for (int i = 0; i < 8; i++) {
            String tick = "tick " + (i + 1);
            int before = host.queue.size();
            eval.evaluate(List.of(), state.pidState, .05f, state.delayQueues, state.flipflopStates, state.pulseTimers);
            boolean pulse = i == 1 || i == 3;
            int input = clocked && !pulse ? 0 : 1;
            int done = (clocked ? ex.clockDone : ex.heldDone).charAt(i) - '0';
            assertEquals(pulse ? 1f : 0f, eval.getNodeOutput(clock, 0), tick);
            assertEquals((float) input, eval.getNodeInput(id, 0), tick);
            assertEquals((float) done, eval.getNodeOutput(id, 0), tick);
            boolean edge = clocked ? pulse : i == 0;
            assertEquals(before + (edge ? 1 : 0), host.queue.size(), tick);
            if (edge) assertEquals(new MotionCommand(ex.type, ex.value, 0, id, -1), host.queue.getLast(), tick);

            var column = strip.column(i, timing.size());
            assertTrue(canvas.click(column.x() + column.w() / 2, column.y() + 2, 0, lesson));
            assertEquals(i, timing.index(), tick);
            assertFalse(timing.playing());
            assertEquals(input, timing.value(0, i), tick);
            assertEquals(done, timing.output(), tick);
            assertEquals(Integer.toString(done), lesson.readout(), tick);
            host.afterEval(eval, ex.rpm);
        }
        assertTrue(host.queue.isEmpty());
    }

    // 模拟宿主求值后的 FIFO 步进。每拍只处理队首，完成信号留给下一次求值。
    // Model the host's post-evaluation FIFO step. Only the head runs and done reaches the next evaluation.
    private static final class CommandQueue implements GearboxCommandSink {
        final ArrayDeque<MotionCommand> queue = new ArrayDeque<>();
        private MotionQuota quota;
        private int elapsed;

        @Override public void enqueue(MotionCommand command) { queue.addLast(command); }
        @Override public void emergencyStop() { fail("Unexpected emergency stop"); }

        void afterEval(GraphEvaluator eval, float rpm) {
            eval.clearCompletedNodeId();
            var cmd = queue.peekFirst();
            if (cmd == null) return;
            if (cmd.kind() == WAIT) {
                if (++elapsed < Math.max(0, Math.round(cmd.value()))) return;
            } else {
                if (quota == null) quota = MotionQuota.of(cmd.value());
                quota.consumeAbs(cmd.kind() == MOVE ? MotionQuota.metersPerTick(rpm) : MotionQuota.degreesPerTick(rpm));
                if (!quota.done()) return;
            }
            queue.removeFirst();
            quota = null;
            elapsed = 0;
            eval.setCompletedNode(cmd.ownerNodeId(), cmd.sourceNodeId());
        }
    }
}
