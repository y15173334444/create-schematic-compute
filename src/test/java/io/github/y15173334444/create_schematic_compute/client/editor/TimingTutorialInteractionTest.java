package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Feedback;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Wire;
import io.github.y15173334444.create_schematic_compute.client.editor.TutorialUi.Box;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.*;
import static org.junit.jupiter.api.Assertions.*;

/** 用画布上的引脚和时序条走完练习，覆盖最小窗口和两种宽屏。
 *  Complete practice through the canvas pins and timing strip at three GUI sizes. */
class TimingTutorialInteractionTest {
    @TestFactory
    List<DynamicTest> repairWiresAndInspectTicksAtActualPinCenters() {
        var tests = new ArrayList<DynamicTest>();
        for (var view : List.of(new TutorialUi.Layout(320, 240), new TutorialUi.Layout(854, 480),
                new TutorialUi.Layout(1280, 720))) {
            for (var type : List.of(DELAY, LATCH, T_FLIPFLOP, PULSE_EXTEND, LOOP, FUSE, ACCUMULATOR, INTEGRATOR,
                    MOVE, ROTATE, WAIT)) {
                tests.add(DynamicTest.dynamicTest(type.id + "/" + view.width(), () -> practice(type, view.canvas())));
            }
        }
        return tests;
    }

    private static void practice(NodeType type, Box area) {
        var course = TutorialRegistry.builtIn(type);
        var lesson = new TutorialLesson(course);
        var canvas = new TutorialCanvas(null, course);
        canvas.layout(area.x(), area.y(), area.w(), area.h());
        var strip = new TutorialTimingStrip(area, type);
        var diagram = new Box(area.x(), area.y(), area.w(), strip.chart().y() - area.y());
        lesson.skipPanel();
        for (var line : course.intro()) lesson.advance();
        lesson.skipDemo();
        assertEquals(RESULT, lesson.phase());
        var expected = Map.copyOf(lesson.connections());
        var graph = canvas.preview(lesson);
        assertEquals(expected.size(), graph.connections.size());
        inspect(canvas, lesson, strip);

        lesson.advance();
        lesson.practice();
        assertEquals(PRACTICE, lesson.phase());
        assertSame(graph, canvas.preview(lesson));
        assertEquals(course.initial().size(), graph.connections.size());
        assertFalse(lesson.timing().active());
        click(canvas, lesson, strip.chart(), 0);
        assertFalse(lesson.timing().active());
        var start = course.initial().getFirst();
        remove(canvas, lesson, start);
        assertEquals(start.from(), lesson.source(start.to()));
        assertEquals(TutorialUi.PREFIX + "line.timing.fixed", lesson.lineKey());

        // 错接也能逐拍看，拆完最后一条练习线后只剩受保护的上游线。
        // Inspect wrong routes too. Removing the last practice wire leaves just the protected clock feed.
        var mistakes = course.scenes().stream().filter(s -> s.feedback() == Feedback.RETRY).toList();
        assertFalse(mistakes.isEmpty());
        for (var scene : mistakes) {
            var wrong = scene.wires().stream().filter(w -> !w.equals(start)).toList();
            for (var wire : wrong) drag(canvas, lesson, diagram, wire);
            assertEquals(PRACTICE, lesson.phase());
            assertEquals(TutorialMotion.RETRY, lesson.motion());
            assertEquals(scene.dialogue(), lesson.lineKey());
            inspect(canvas, lesson, strip);
            for (var wire : wrong) {
                remove(canvas, lesson, wire);
                assertNull(lesson.source(wire.to()));
            }
            assertEquals(TutorialGraphs.wiring(course.initial()), lesson.connections());
            assertFalse(lesson.timing().active());
            assertEquals("", lesson.readout());
        }

        // 多路输入按演示的反序接线。 / Connect multiple inputs in reverse demo order.
        for (var demo : course.demo().reversed()) drag(canvas, lesson, diagram, demo.wire());
        assertEquals(PASSED, lesson.phase());
        assertEquals(expected, lesson.connections());
        inspect(canvas, lesson, strip);
    }

    private static void drag(TutorialCanvas canvas, TutorialLesson lesson, Box diagram, Wire wire) {
        var from = canvas.pinCenter(wire.from(), false);
        var to = canvas.pinCenter(wire.to(), true);
        assertTrue(diagram.has(from.x(), from.y()), wire::toString);
        assertTrue(diagram.has(to.x(), to.y()), wire::toString);
        assertTrue(canvas.click(from.x(), from.y(), 0, lesson));
        assertTrue(canvas.dragging());
        canvas.drag(to.x(), to.y(), 0, to.x() - from.x(), to.y() - from.y());
        canvas.release(to.x(), to.y(), 0, lesson);
        assertFalse(canvas.dragging());
        assertEquals(wire.from(), lesson.source(wire.to()));
        assertEquals(lesson.connections().size(), canvas.preview(lesson).connections.size());
    }

    private static void remove(TutorialCanvas canvas, TutorialLesson lesson, Wire wire) {
        var end = canvas.pinCenter(wire.to(), true);
        assertTrue(canvas.deleteHovered(end.x(), end.y(), lesson));
        assertEquals(lesson.connections().size(), canvas.preview(lesson).connections.size());
    }

    private static void inspect(TutorialCanvas canvas, TutorialLesson lesson, TutorialTimingStrip strip) {
        var timing = lesson.timing();
        assertTrue(timing.active());
        assertTrue(timing.playing());
        assertEquals(0, timing.index());
        click(canvas, lesson, strip.column(3, timing.size()), 0);
        assertEquals(3, timing.index());
        assertFalse(timing.playing());
        click(canvas, lesson, strip.control(0), 0);
        assertEquals(2, timing.index());
        click(canvas, lesson, strip.control(1), 0);
        assertTrue(timing.playing());
        click(canvas, lesson, strip.control(2), 0);
        assertEquals(3, timing.index());
        assertFalse(timing.playing());
        click(canvas, lesson, strip.control(3), 0);
        assertEquals(0, timing.index());
        assertTrue(timing.playing());
        click(canvas, lesson, strip.control(1), 0);
        assertFalse(timing.playing());
        click(canvas, lesson, strip.column(1, timing.size()), 0);
        click(canvas, lesson, strip.column(3, timing.size()), 1);
        assertEquals(1, timing.index());
    }

    // 轻微拖动不能平移、接线或触发新对白。 / A small drag must not pan, wire or trigger dialogue.
    private static void click(TutorialCanvas canvas, TutorialLesson lesson, Box target, int button) {
        int x = target.x() + target.w() / 2, y = target.y() + target.h() / 2;
        var source = lesson.course().initial().getFirst().from();
        var anchor = canvas.pinCenter(source, false);
        int cue = lesson.cue();
        assertTrue(canvas.click(x, y, button, lesson));
        assertFalse(canvas.dragging());
        assertFalse(canvas.deleteHovered(x, y, lesson));
        canvas.drag(x + 4, y + 2, button, 4, 2);
        canvas.release(x + 4, y + 2, button, lesson);
        assertEquals(anchor, canvas.pinCenter(source, false));
        assertEquals(cue, lesson.cue());
    }
}
