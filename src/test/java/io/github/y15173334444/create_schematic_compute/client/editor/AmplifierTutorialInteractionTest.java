package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Port;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Wire;
import io.github.y15173334444.create_schematic_compute.client.editor.WireGeometry.Pt;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import org.junit.jupiter.api.Test;

import java.util.List;

import static io.github.y15173334444.create_schematic_compute.client.editor.AmplifierTutorial.*;
import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.AMP;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER;

/** 指南第 97 项。手调和接线都走教程画布的屏幕坐标。
 *  Guide entry 97. Exercise both the numeric field and wiring through the tutorial canvas. */
class AmplifierTutorialInteractionTest {
    private static final List<TutorialUi.Layout> LAYOUTS = List.of(
        new TutorialUi.Layout(320, 240), new TutorialUi.Layout(854, 480));
    private static final String LINE = TutorialUi.PREFIX + "line.amp.";
    private static final Port SOUND = new Port("bus_in", "audio:sound");
    private static final Port TWO = new Port("two", "float:0");
    private static final Port SIX = new Port("six", "float:0");

    private static TutorialCanvas canvas(TutorialUi.Layout layout) {
        var canvas = new TutorialCanvas(null, COURSE);
        var area = layout.canvas();
        canvas.layout(area.x(), area.y(), area.w(), area.h());
        return canvas;
    }

    private static void clickFocus(TutorialCanvas canvas, TutorialLesson lesson) {
        canvas.preview(lesson);
        Pt p = canvas.attention(lesson, 0, 0, true);
        assertTrue(canvas.click(p.x(), p.y(), 0, lesson));
        canvas.release(p.x(), p.y(), 0, lesson);
    }

    private static void assertCurve(GraphNode amp) {
        assertArrayEquals(new float[]{0, .5f, 1}, amp.curveX);
        assertArrayEquals(new float[]{0, .25f, 1}, amp.curveY);
    }

    @Test
    void replayRestoresUnityAndTypedGainWaitsForEnter() {
        for (var layout : LAYOUTS) {
            var lesson = new TutorialLesson(COURSE);
            var canvas = canvas(layout);
            var amp = canvas.preview(lesson).nodes.getFirst();
            assertCurve(amp);
            clickFocus(canvas, lesson);
            assertEquals(PANEL_DEMO, lesson.phase());
            lesson.tick(TutorialLesson.DEMO_MS);
            assertEquals(PANEL_RESULT, lesson.phase());
            assertEquals(.5f, canvas.preview(lesson).nodes.getFirst().params[0]);
            lesson.replay();
            assertEquals(1f, canvas.preview(lesson).nodes.getFirst().params[0]);
            lesson.skipDemo();
            assertEquals(.5f, canvas.preview(lesson).nodes.getFirst().params[0]);
            lesson.advance();
            lesson.practice();
            clickFocus(canvas, lesson);
            assertEquals(PANEL_PRACTICE, lesson.phase());
            clickFocus(canvas, lesson);
            canvas.panelTyped('2', lesson);
            assertEquals(1f, amp.params[0]);
            assertTrue(canvas.panelKey(GLFW_KEY_ENTER, 0, lesson));
            assertEquals(LINE + "retry", lesson.lineKey());
            assertEquals(2f, amp.params[0]);

            clickFocus(canvas, lesson);
            for (char ch : "0.5".toCharArray()) canvas.panelTyped(ch, lesson);
            assertEquals(PANEL_PRACTICE, lesson.phase());
            assertEquals(2f, amp.params[0]);
            assertTrue(canvas.panelKey(GLFW_KEY_ENTER, 0, lesson));
            assertEquals(PANEL_PASSED, lesson.phase());
            assertEquals(.5f, amp.params[0]);
            assertCurve(amp);
        }
    }

    @Test
    void skippingThePanelAndReplayingTheWiresKeepBothPinsInPlace() {
        for (var layout : LAYOUTS) {
            var lesson = new TutorialLesson(COURSE);
            var canvas = canvas(layout);
            lesson.skipPanel();
            var graph = canvas.preview(lesson);
            var amp = graph.findNode(graph.firstNodeIdOfType(AMP));
            assertCurve(amp);
            assertEquals(.5f, amp.params[0]);

            // 同名的音频输入和输出分居两侧，用它们的间距还原倍率，独立核对曲线下的第一行。
            // Infer zoom from the two audio pins, then independently locate the first row below the chart.
            Pt audio = canvas.pinCenter(AUDIO, true), gain = canvas.pinCenter(GAIN, true);
            assertEquals(canvas.input(AUDIO), audio);
            float zoom = (canvas.output(AUDIO).x() - audio.x()) / NodeRenderer.nw(amp);
            float top = audio.y() - (NodeRenderer.HH + NodeRenderer.PH / 2f) * zoom;
            int panel = EditAreaGeometry.editAreaTopWithChart(amp, zoom);
            assertEquals(audio.x() + Math.round(EditAreaGeometry.paramPinX() * zoom), gain.x());
            assertEquals(top + Math.round((EditAreaGeometry.rowY(panel, 0) + 8) * zoom), gain.y(), .01f);
            assertEquals(audio.x(), canvas.input(GAIN).x());
            assertEquals(gain.y(), canvas.input(GAIN).y(), zoom + 1);
            assertTrue(layout.canvas().has(gain.x(), gain.y()));

            for (var line : COURSE.intro()) lesson.advance();
            assertEquals(new Wire(SOUND, AUDIO), lesson.demoWire());
            lesson.tick(TutorialLesson.DEMO_MS);
            assertEquals(new Wire(TWO, GAIN), lesson.demoWire());
            assertEquals(1, canvas.preview(lesson).connections.size());
            lesson.tick(TutorialLesson.DEMO_MS);
            assertEquals(RESULT, lesson.phase());
            assertEquals(2, canvas.preview(lesson).connections.size());
            lesson.replay();
            assertTrue(canvas.preview(lesson).connections.isEmpty());
            lesson.skipDemo();
            assertEquals(2, canvas.preview(lesson).connections.size());
            assertEquals(audio, canvas.pinCenter(AUDIO, true));
            assertEquals(gain, canvas.pinCenter(GAIN, true));

            // 旧端点位于曲线内。在这里松开增益线不能过关。 / Dropping at the old endpoint inside the chart must fail.
            lesson.advance();
            lesson.practice();
            drag(canvas, lesson, SOUND, AUDIO, "manual");
            int oldPanel = EditAreaGeometry.editAreaTop(amp, zoom);
            float oldY = top + Math.round((EditAreaGeometry.rowY(oldPanel, 0) + 8) * zoom);
            Pt start = canvas.pinCenter(TWO, false);
            assertTrue(canvas.click(start.x(), start.y(), 0, lesson));
            assertTrue(canvas.dragging());
            canvas.release(gain.x(), oldY, 0, lesson);
            assertNull(lesson.source(GAIN));
            assertEquals(PRACTICE, lesson.phase());
            assertEquals(1, canvas.preview(lesson).connections.size());
        }
    }

    @Test
    void audioComesFirstAndTheClampedGainMustBeRemovedBeforeRetrying() {
        for (var layout : LAYOUTS) {
            var lesson = new TutorialLesson(COURSE);
            var canvas = canvas(layout);
            lesson.skipPanel();
            for (var line : COURSE.intro()) lesson.advance();
            lesson.skipDemo();
            lesson.advance();
            lesson.practice();
            assertEquals(AUDIO, lesson.focusInput());
            drag(canvas, lesson, TWO, GAIN, "first");
            drag(canvas, lesson, SOUND, GAIN, "invalid");
            drag(canvas, lesson, SIX, AUDIO, "invalid");
            assertTrue(lesson.connections().isEmpty());
            drag(canvas, lesson, SOUND, AUDIO, "manual");
            assertEquals(GAIN, lesson.focusInput());
            drag(canvas, lesson, SIX, GAIN, "limit");
            assertEquals(PRACTICE, lesson.phase());
            assertEquals(TutorialMotion.RETRY, lesson.motion());
            drag(canvas, lesson, TWO, GAIN, "occupied");
            assertEquals(SIX, lesson.source(GAIN));

            // 先删音频再补回，最后只删倍率线，手填值应保留。
            // Restore the cut audio wire, then remove only the multiplier to recover the manual setting.
            Pt audio = canvas.pinCenter(AUDIO, true), gain = canvas.pinCenter(GAIN, true);
            assertTrue(canvas.deleteHovered(audio.x(), audio.y(), lesson));
            assertEquals(LINE + "missing", lesson.lineKey());
            assertEquals(1, canvas.preview(lesson).connections.size());
            drag(canvas, lesson, SOUND, AUDIO, "limit");
            assertTrue(canvas.deleteHovered(gain.x(), gain.y(), lesson));
            assertEquals(LINE + "manual", lesson.lineKey());
            assertNull(lesson.source(GAIN));
            var graph = canvas.preview(lesson);
            assertEquals(.5f, graph.findNode(graph.firstNodeIdOfType(AMP)).params[0]);
            drag(canvas, lesson, TWO, GAIN, "correct");
            assertEquals(PASSED, lesson.phase());
            assertEquals(SOUND, lesson.source(AUDIO));
            assertEquals(TWO, lesson.source(GAIN));
        }
    }

    private static void drag(TutorialCanvas canvas, TutorialLesson lesson, Port from, Port to, String feedback) {
        Pt start = canvas.pinCenter(from, false), end = canvas.pinCenter(to, true);
        assertTrue(canvas.click(start.x(), start.y(), 0, lesson));
        assertTrue(canvas.dragging());
        canvas.drag(end.x(), end.y(), 0, end.x() - start.x(), end.y() - start.y());
        canvas.release(end.x(), end.y(), 0, lesson);
        assertFalse(canvas.dragging());
        assertEquals(LINE + feedback, lesson.lineKey());
        assertEquals(lesson.connections().size(), canvas.preview(lesson).connections.size());
    }
}
