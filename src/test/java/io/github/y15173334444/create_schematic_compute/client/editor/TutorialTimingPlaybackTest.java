package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialTiming.STEP_MS;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.*;
import static org.junit.jupiter.api.Assertions.*;

/** 回看记录、切课和手动逐拍都不得推进另一份图。
 *  History, lesson switches and scrubbing must not advance another diagram. */
class TutorialTimingPlaybackTest {
    private static final List<NodeType> TYPES = List.of(DELAY, LATCH, T_FLIPFLOP, PULSE_EXTEND, LOOP, FUSE,
        ACCUMULATOR, INTEGRATOR, MOVE, ROTATE, WAIT);

    private static void play(TutorialLesson lesson) {
        lesson.skipPanel();
        for (var ignored : lesson.course().intro()) lesson.advance();
        for (var step : lesson.course().demo()) {
            assertFalse(lesson.timing().active());
            assertEquals(step.wire(), lesson.demoWire());
            lesson.tick(TutorialLesson.DEMO_MS);
        }
        assertEquals(RESULT, lesson.phase());
        assertTrue(lesson.timing().playing());
        assertEquals(0, lesson.timing().index());
    }

    @Test
    void timingIsLimitedToTheBuiltInInstances() {
        for (var type : NodeType.values()) {
            var course = TutorialRegistry.builtIn(type);
            if (course == null) continue;
            assertEquals(TYPES.contains(type), new TutorialLesson(course).timing() != null, type.id);
        }
        for (var type : TYPES) {
            var c = TutorialRegistry.builtIn(type);
            assertSame(c, TutorialController.resolve(false, 42, type, null).course());
            assertSame(c, TutorialController.resolve(true, 0, type, null).course());
            var copy = new NodeTutorial(c.target(), c.nodes(), c.initial(), c.intro(), c.demo(), c.result(),
                c.practice(), c.scenes(), c.panel());
            assertEquals(c, copy);
            assertNull(TimingTutorials.playback(copy));
            assertThrows(IllegalArgumentException.class, () -> TutorialGraphs.validate(copy, type.id));
        }
    }

    @Test
    void pausePreservesTheFractionOfATickAndStopsAtTheLastColumn() {
        for (var type : TYPES) {
            var lesson = new TutorialLesson(TutorialRegistry.builtIn(type));
            play(lesson);
            var t = lesson.timing();
            var history = List.copyOf(lesson.history());
            var wires = Map.copyOf(lesson.connections());
            lesson.tick(STEP_MS - 1);
            t.toggle();
            lesson.tick(STEP_MS * 4);
            assertEquals(0, t.index());
            t.toggle();
            lesson.tick(1);
            assertEquals(1, t.index());
            lesson.tick(2 * STEP_MS + 47);
            assertEquals(3, t.index());
            t.seek(-1);
            assertEquals(0, t.index());
            assertFalse(t.playing());
            t.seek(42);
            assertEquals(7, t.index());
            t.toggle();
            assertTrue(t.playing());
            assertEquals(0, t.index());
            lesson.tick(Long.MAX_VALUE);
            assertFalse(t.playing());
            assertEquals(7, t.index());
            assertEquals(RESULT, lesson.phase());
            assertEquals(wires, lesson.connections());
            assertEquals(history, lesson.history());
        }
    }

    @Test
    void chartReplayKeepsTheWiresAndFullReplayClearsOnlyTheLearnersWires() {
        for (var type : TYPES) {
            var lesson = new TutorialLesson(TutorialRegistry.builtIn(type));
            play(lesson);
            var t = lesson.timing();
            var expected = Map.copyOf(lesson.connections());
            t.seek(4);
            t.replay();
            assertEquals(0, t.index());
            assertEquals(expected, lesson.connections());
            lesson.replay();
            assertFalse(t.active());
            assertEquals(DEMO, lesson.phase());
            assertEquals(TutorialGraphs.wiring(lesson.course().initial()), lesson.connections());
            lesson.skipDemo();
            assertTrue(t.playing());
            assertEquals(expected, lesson.connections());
            lesson.advance();
            assertEquals(INVITE, lesson.phase());
            t.seek(3);
            lesson.practice();
            assertFalse(t.active());
            assertEquals("", lesson.readout());
            assertEquals(0, t.index());
            for (var step : lesson.course().demo()) lesson.connect(step.wire().from(), step.wire().to());
            assertEquals(PASSED, lesson.phase());
            assertTrue(t.playing());
            assertEquals(expected, lesson.connections());
        }
    }

    @Test
    void integratorNeedsAnOpenMinusPinEvenWhenTheExtraWireDoesNotChangeTheReadout() {
        var lesson = new TutorialLesson(TutorialRegistry.builtIn(INTEGRATOR));
        play(lesson);
        var timing = lesson.timing();
        var expected = List.of(0, 2, 0, 0, 2, 2, 3, 3);
        var clear = lesson.course().demo().getLast().wire();
        var minus = new NodeTutorial.Port(INTEGRATOR.id, "float:1");
        lesson.advance();
        lesson.practice();
        // 第 3 拍清零优先，额外的减号脉冲不会改变读数。 / Clear masks an extra minus pulse on tick 3.
        lesson.connect(clear.from(), minus);
        for (var step : lesson.course().demo()) lesson.connect(step.wire().from(), step.wire().to());
        assertEquals(PRACTICE, lesson.phase());
        assertEquals(TutorialMotion.RETRY, lesson.motion());
        for (int i = 0; i < expected.size(); i++) assertEquals(expected.get(i), timing.value(3, i));
        lesson.disconnect(minus);
        assertEquals(PASSED, lesson.phase());
        for (int i = 0; i < expected.size(); i++) assertEquals(expected.get(i), timing.value(3, i));
    }

    @Test
    void historyBlocksChartGesturesAndResumingDoesNotCatchUpOnElapsedWallTime() {
        var ui = new TutorialUi.Layout(320, 240);
        var overlay = new TutorialOverlay(null, false, TutorialRegistry.builtIn(LATCH));
        overlay.layout(ui.width(), ui.height());
        var lesson = overlay.lesson;
        play(lesson);
        var t = lesson.timing();
        var strip = new TutorialTimingStrip(ui.canvas(), LATCH);
        var last = strip.column(7, 8);
        var log = ui.log();
        lesson.tick(STEP_MS + 3);
        assertEquals(1, t.index());
        overlay.click(log.x(), log.y(), 0);
        overlay.click(last.x() + 2, last.y() + 2, 0);
        lesson.tick(overlay.frameDelta(10_000_000_000L));
        assertTrue(t.playing());
        assertEquals(1, t.index());
        overlay.click(log.x(), log.y(), 0);
        assertEquals(0, overlay.frameDelta(60_000_000_000L));
        overlay.click(last.x() + 2, last.y() + 2, 0);
        assertEquals(7, t.index());
        assertFalse(t.playing());
        var second = new TutorialLesson(lesson.course());
        play(second);
        assertEquals(0, second.timing().index());
        assertEquals(7, t.index());
    }
}
