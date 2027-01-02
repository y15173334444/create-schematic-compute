package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Port;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Wire;
import io.github.y15173334444.create_schematic_compute.client.editor.TutorialUi.Box;
import io.github.y15173334444.create_schematic_compute.client.editor.WireGeometry.Pt;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import org.junit.jupiter.api.Test;

import java.util.List;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.DEMO_MS;
import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.client.editor.WaveShaperTutorial.COURSE;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.*;
import static org.junit.jupiter.api.Assertions.*;

/** 指南第 98 项。通过教程画布编辑曲线，再向独立的接线图输入音频。
 *  Guide entry 98. Edit the curve on the tutorial canvas, then route audio in a separate preview. */
class WaveShaperTutorialInteractionTest {
    private static final Box SMALL = new TutorialUi.Layout(320, 240).canvas();
    private static final Box LARGE = new TutorialUi.Layout(854, 480).canvas();
    private static final Port SOUND = new Port("bus_in", "audio:sound");
    private static final Port HALF = new Port("half", "float:0");
    private static final Port AUDIO = new Port("wshape", "audio:0");
    private static final String LINE = TutorialUi.PREFIX + "line.wshape.";

    private final TutorialLesson lesson = new TutorialLesson(COURSE);
    private final TutorialCanvas canvas = new TutorialCanvas(null, COURSE);

    private void layout(Box area) {
        canvas.layout(area.x(), area.y(), area.w(), area.h());
    }

    private GraphNode shape() {
        var graph = canvas.preview(lesson);
        assertTrue(graph.isIsolatedPreview());
        return graph.findNode(graph.firstNodeIdOfType(WSHAPE));
    }

    private static void identity(GraphNode node) {
        assertArrayEquals(new float[]{0, 1}, node.curveX);
        assertArrayEquals(new float[]{0, 1}, node.curveY);
    }

    private static void midpoint(GraphNode node, float level) {
        assertArrayEquals(new float[]{0, .5f, 1}, node.curveX);
        assertArrayEquals(new float[]{0, level, 1}, node.curveY);
    }

    @Test
    void demoAddsThenDragsAndReplayRestoresTheIdentityCurve() {
        layout(SMALL);
        assertEquals(PANEL_OPEN, lesson.phase());
        identity(shape());
        lesson.advance();
        assertEquals(PANEL_DEMO, lesson.phase());
        assertEquals(2, lesson.panelSteps());
        canvas.preview(lesson);
        lesson.tick(DEMO_MS);
        assertEquals(1, lesson.panelStep());
        midpoint(shape(), 1);
        lesson.tick(DEMO_MS / 2);
        float moving = shape().curveY[1];
        assertTrue(moving > 1 && moving < 1.5f);
        lesson.tick(DEMO_MS / 2);
        assertEquals(PANEL_RESULT, lesson.phase());
        midpoint(shape(), 1.5f);

        layout(LARGE);
        lesson.replay();
        identity(shape());
        lesson.skipDemo();
        assertEquals(PANEL_RESULT, lesson.phase());
        midpoint(shape(), 1.5f);
    }

    private void practiceCurve(Box area) {
        layout(area);
        lesson.advance();
        lesson.skipDemo();
        midpoint(shape(), 1.5f);
        lesson.advance();
        lesson.practice();
        assertEquals(PANEL_PRACTICE, lesson.phase());
        assertEquals(0, lesson.panelStep());
        identity(shape());
    }

    private Pt target() {
        canvas.preview(lesson);
        return canvas.attention(lesson, 0, 0, true);
    }

    private void click(Pt point, int button) {
        assertTrue(canvas.click(point.x(), point.y(), button, lesson));
        canvas.release(point.x(), point.y(), button, lesson);
    }

    private Pt addPoint() {
        Pt center = target();
        // 使用实际可点到的整数像素，非整数倍率下仍应落在示范的网格交点。
        // Click whole screen pixels. A fractional zoom must still land on the demonstrated grid crossing.
        Pt pixel = new Pt(Math.round(center.x()), Math.round(center.y()));
        click(pixel, 0);
        assertEquals(0, lesson.panelStep());
        click(pixel, 0);
        assertEquals(PANEL_PRACTICE, lesson.phase());
        assertEquals(1, lesson.panelStep());
        midpoint(shape(), 1);
        return center;
    }

    private static void drag(TutorialCanvas canvas, TutorialLesson lesson, Pt from, Pt to) {
        assertTrue(canvas.click(from.x(), from.y(), 0, lesson));
        assertTrue(canvas.dragging());
        canvas.drag(to.x(), to.y(), 0, to.x() - from.x(), to.y() - from.y());
    }

    @Test
    void onlyTheCenterAddsAPointAndCancellingADragRestoresIt() {
        practiceCurve(SMALL);
        var node = shape();
        Pt center = target();
        var miss = new Pt(center.x() - 24, center.y());
        click(miss, 0);
        click(miss, 0);
        identity(node);
        assertEquals(0, lesson.panelStep());
        assertEquals(LINE + "retry_add", lesson.lineKey());
        click(new Pt(center.x() + 1, center.y() - 1), 0);
        click(new Pt(center.x() + 1, center.y() - 1), 0);
        midpoint(node, 1);
        Pt goal = target();
        drag(canvas, lesson, center, goal);
        midpoint(node, 1.5f);
        canvas.cancelDrag();
        canvas.release(goal.x(), goal.y(), 0, lesson);
        midpoint(node, 1);
        assertEquals(PANEL_PRACTICE, lesson.phase());
        assertFalse(canvas.dragging());

        // 同一条中竖线，实际网格的两处交点相距 20 个局部像素。
        // The two grid crossings share the center line and lie 20 local pixels apart.
        var layout = new TutorialWaveShaperPanel(null);
        layout.layout(SMALL);
        float left = Math.round(layout.x), top = Math.round(layout.y);
        assertEquals(left + 120 * layout.zoom, center.x(), .01f);
        assertEquals(top + 90 * layout.zoom, center.y(), .01f);
        assertEquals(top + 70 * layout.zoom, goal.y(), .01f);
        var nearby = new Pt(goal.x() + 2 * layout.zoom, goal.y() + 2 * layout.zoom);
        drag(canvas, lesson, center, nearby);
        canvas.release(nearby.x(), nearby.y(), 0, lesson);
        assertEquals(PANEL_PASSED, lesson.phase());
        midpoint(node, 1.5f);
    }

    @Test
    void rightClickRemovesTheAddedPointAndOnlyReleasingOnTheGoalPasses() {
        practiceCurve(LARGE);
        click(addPoint(), 1);
        assertEquals(0, lesson.panelStep());
        identity(shape());

        layout(SMALL);
        Pt anchor = target();
        canvas.scroll(anchor.x(), anchor.y(), 1);
        Pt center = addPoint(), goal = target();
        assertEquals(center.x(), goal.x(), .5f);
        assertTrue(goal.y() < center.y());
        drag(canvas, lesson, center, goal);
        assertEquals(PANEL_PRACTICE, lesson.phase());
        // 经过目标再拖回原位，松手时必须重试。 / Cross the goal, then return to the start before releasing.
        canvas.drag(center.x(), center.y(), 0, center.x() - goal.x(), center.y() - goal.y());
        canvas.release(center.x(), center.y(), 0, lesson);
        assertFalse(canvas.dragging());
        assertEquals(TutorialMotion.RETRY, lesson.motion());
        assertEquals(PANEL_PRACTICE, lesson.phase());
        assertEquals(1, lesson.panelStep());

        Pt end = new Pt(Math.round(goal.x()), Math.round(goal.y()));
        drag(canvas, lesson, center, end);
        assertEquals(PANEL_PRACTICE, lesson.phase());
        canvas.release(end.x(), end.y(), 0, lesson);
        assertFalse(canvas.dragging());
        assertEquals(PANEL_PASSED, lesson.phase());
        midpoint(shape(), 1.5f);
        lesson.advance();
        assertEquals(INTRO, lesson.phase());
        midpoint(shape(), 1.5f);
    }

    @Test
    void skippingAnUnfinishedCurveUsesTheCompletedExampleInTheWiringDemo() {
        practiceCurve(SMALL);
        addPoint();
        var draft = shape();
        lesson.skipPanel();
        var example = shape();
        assertNotSame(draft, example);
        assertNotSame(draft.curveY, example.curveY);
        midpoint(example, 1.5f);
        for (var line : COURSE.intro()) lesson.advance();
        assertEquals(new Wire(SOUND, AUDIO), lesson.demoWire());
        lesson.tick(DEMO_MS);
        assertEquals(RESULT, lesson.phase());
        assertEquals("±0.5 → ±1.5", lesson.readout());
        assertEquals(1, canvas.preview(lesson).connections.size());
        lesson.replay();
        assertTrue(canvas.preview(lesson).connections.isEmpty());
        lesson.skipDemo();
        assertEquals(1, canvas.preview(lesson).connections.size());
    }

    @Test
    void aNumberCannotReplaceTheAudioBandAtEitherScale() {
        for (var area : List.of(SMALL, LARGE)) wireAudio(area);
    }

    private static void wireAudio(Box area) {
        var lesson = new TutorialLesson(COURSE);
        var canvas = new TutorialCanvas(null, COURSE);
        canvas.layout(area.x(), area.y(), area.w(), area.h());
        lesson.skipPanel();
        for (var line : COURSE.intro()) lesson.advance();
        lesson.skipDemo();
        lesson.advance();
        lesson.practice();
        assertTrue(canvas.preview(lesson).connections.isEmpty());
        var input = canvas.pinCenter(AUDIO, true);
        assertTrue(area.has(input.x(), input.y()));
        assertTrue(input.x() < canvas.pinCenter(AUDIO, false).x());
        drag(canvas, lesson, canvas.pinCenter(HALF, false), input);
        canvas.release(input.x(), input.y(), 0, lesson);
        assertEquals(PRACTICE, lesson.phase());
        assertEquals(LINE + "invalid", lesson.lineKey());
        assertNull(lesson.source(AUDIO));
        assertTrue(canvas.preview(lesson).connections.isEmpty());

        drag(canvas, lesson, canvas.pinCenter(SOUND, false), input);
        canvas.release(input.x(), input.y(), 0, lesson);
        assertEquals(PASSED, lesson.phase());
        assertEquals(LINE + "correct", lesson.lineKey());
        assertEquals("±0.5 → ±1.5", lesson.readout());
        assertEquals(SOUND, lesson.source(AUDIO));
        var graph = canvas.preview(lesson);
        assertEquals(1, graph.connections.size());
        var wire = graph.connections.getFirst();
        assertEquals(graph.firstNodeIdOfType(BUS_IN), wire.fromId);
        assertEquals(SOUND.pinId(), wire.fromPinId);
        assertEquals(graph.firstNodeIdOfType(WSHAPE), wire.toId);
        assertEquals(AUDIO.pinId(), wire.toPinId);
    }
}
