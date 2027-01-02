package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Port;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Wire;
import io.github.y15173334444.create_schematic_compute.client.editor.WireGeometry.Pt;
import org.junit.jupiter.api.Test;

import java.util.List;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.MUSIC;
import static org.junit.jupiter.api.Assertions.*;

/** 指南第 96 项。按屏幕坐标选择播放模式、试接曲目输出。
 *  Guide entry 96. Select a playback mode and try the Music outputs at screen coordinates. */
class MusicTutorialInteractionTest {
    private static final List<TutorialUi.Layout> LAYOUTS = List.of(
        new TutorialUi.Layout(320, 240), new TutorialUi.Layout(854, 480));
    private static final Port PROBE = new Port("probe", "float:0");
    private static final Port DONE = new Port("music", "float:4");
    private static final String LINE = TutorialUi.PREFIX + "line.music.";

    @Test
    void levelPlayIsTheLeftButtonAndTheOnlyPracticeGoal() {
        var course = InputTutorials.course(MUSIC);
        for (var layout : LAYOUTS) {
            var lesson = new TutorialLesson(course);
            var view = new TutorialPanelView(null, course);
            view.layout(layout.canvas());
            var node = view.sync(lesson).nodes.getFirst();
            click(view, lesson, view.attention());
            assertEquals(PANEL_DEMO, lesson.phase());
            assertEquals(view.target("level", 1), view.attention());
            lesson.tick(TutorialLesson.DEMO_MS);
            assertEquals(PANEL_RESULT, lesson.phase());
            assertArrayEquals(new float[]{0, 1, 0}, view.sync(lesson).nodes.getFirst().params);
            lesson.replay();
            assertArrayEquals(new float[3], view.sync(lesson).nodes.getFirst().params);
            lesson.skipDemo();
            assertArrayEquals(new float[]{0, 1, 0}, view.sync(lesson).nodes.getFirst().params);
            lesson.advance();
            lesson.practice();
            view.sync(lesson);
            click(view, lesson, view.attention());
            assertEquals(PANEL_PRACTICE, lesson.phase());
            assertEquals(1, lesson.panelSteps());

            // 曲目左侧为 1，右侧为 0。中缝不能改变参数或触发反馈。
            // Music uses 1 on the left and 0 on the right. The gap must leave both settings and feedback alone.
            var controls = new TutorialPanelControls(node);
            int y = EditAreaGeometry.rowY(0, 0), w = (NodeRenderer.nw(node) - 16) / 2;
            assertEquals(new TutorialUi.Box(4, y, w, 16), controls.targetBounds("level", 1));
            assertEquals(new TutorialUi.Box(8 + w, y, w, 16), controls.targetBounds("level", 0));
            Pt left = view.target("level", 1), right = view.target("level", 0);
            int cue = lesson.cue();
            click(view, lesson, new Pt((left.x() + right.x()) / 2, left.y()));
            assertEquals(cue, lesson.cue());
            assertArrayEquals(new float[3], node.params);
            click(view, lesson, right);
            assertEquals(TutorialMotion.RETRY, lesson.motion());
            assertEquals(left, view.attention());
            assertArrayEquals(new float[3], node.params);
            view.click(left.x(), left.y(), 0, lesson);
            assertEquals(PANEL_PRACTICE, lesson.phase());
            view.release(left.x(), left.y(), 0, lesson);
            assertEquals(PANEL_PASSED, lesson.phase());
            assertArrayEquals(new float[]{0, 1, 0}, node.params);
        }
    }

    private static void click(TutorialPanelView view, TutorialLesson lesson, Pt point) {
        assertTrue(view.view.has(point.x(), point.y()));
        view.click(point.x(), point.y(), 0, lesson);
        view.release(point.x(), point.y(), 0, lesson);
    }

    @Test
    void skippingThePanelKeepsLevelPlayAndOnlyDonePassesTheWiringExercise() {
        var course = InputTutorials.course(MUSIC);
        for (var layout : LAYOUTS) {
            var lesson = new TutorialLesson(course);
            var canvas = new TutorialCanvas(null, course);
            var area = layout.canvas();
            canvas.layout(area.x(), area.y(), area.w(), area.h());
            lesson.skipPanel();
            var graph = canvas.preview(lesson);
            assertArrayEquals(new float[]{0, 1, 0}, graph.findNode(graph.firstNodeIdOfType(MUSIC)).params);
            float spacing = canvas.output(DONE).y() - canvas.output(new Port("music", "float:3")).y();
            assertTrue(NodeRenderer.detailText(spacing / NodeRenderer.PH, false));
            for (var line : course.intro()) lesson.advance();
            assertEquals(new Wire(DONE, PROBE), lesson.demoWire());
            lesson.tick(TutorialLesson.DEMO_MS);
            assertEquals(RESULT, lesson.phase());
            assertEquals(DONE, lesson.source(PROBE));
            lesson.replay();
            assertNull(lesson.source(PROBE));
            lesson.skipDemo();
            assertEquals(DONE, lesson.source(PROBE));
            lesson.advance();
            lesson.practice();

            // 从输入起拖和把音频接到数值探针应得到不同提示。
            // Starting at the input and routing audio to a numeric probe need distinct hints.
            Pt input = canvas.pinCenter(PROBE, true);
            assertTrue(canvas.click(input.x(), input.y(), 0, lesson));
            canvas.release(input.x(), input.y(), 0, lesson);
            assertEquals(TutorialUi.PREFIX + "line.input.invalid", lesson.lineKey());
            drag(canvas, lesson, new Port("music", "audio:0"));
            assertEquals(LINE + "audio", lesson.lineKey());
            assertNull(lesson.source(PROBE));
            for (int pin = 1; pin < 4; pin++) {
                var source = new Port("music", "float:" + pin);
                drag(canvas, lesson, source);
                assertEquals(PRACTICE, lesson.phase());
                assertEquals(LINE + "pin_" + pin, lesson.lineKey());
                drag(canvas, lesson, DONE);
                assertEquals(course.practice().occupied(), lesson.lineKey());
                assertEquals(source, lesson.source(PROBE));
                assertTrue(canvas.deleteHovered(input.x(), input.y(), lesson));
                assertNull(lesson.source(PROBE));
            }
            drag(canvas, lesson, DONE);
            assertEquals(PASSED, lesson.phase());
            assertEquals(LINE + "pin_4", lesson.lineKey());
            assertEquals(DONE, lesson.source(PROBE));
        }
    }

    private static void drag(TutorialCanvas canvas, TutorialLesson lesson, Port source) {
        Pt start = canvas.pinCenter(source, false), end = canvas.pinCenter(PROBE, true);
        assertTrue(canvas.click(start.x(), start.y(), 0, lesson));
        assertTrue(canvas.dragging());
        canvas.drag(end.x(), end.y(), 0, end.x() - start.x(), end.y() - start.y());
        canvas.release(end.x(), end.y(), 0, lesson);
        assertFalse(canvas.dragging());
    }
}
