package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Port;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Wire;
import io.github.y15173334444.create_schematic_compute.client.editor.TutorialUi.Box;
import io.github.y15173334444.create_schematic_compute.graph.ChannelLayout;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static io.github.y15173334444.create_schematic_compute.client.editor.ChannelSplitTutorial.COURSE;
import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.*;
import static org.junit.jupiter.api.Assertions.*;

/** 指南第 99 项。按真实引脚行拖线，核对每次落线和删线后的示例图。
 *  Guide entry 99. Drag from physical pin rows and check the preview after each drop and cut. */
class ChannelSplitTutorialInteractionTest {
    private static final Box SMALL = new TutorialUi.Layout(320, 240).canvas();
    private static final Box LARGE = new TutorialUi.Layout(854, 480).canvas();
    private static final Port SOUND = new Port(BUS_IN.id, "audio:sound");
    private static final Port IN = new Port(CHANNEL.id, "audio:0");
    private static final Port CENTER = new Port(CHANNEL.id, "audio:c");
    private static final Port SHAPER = new Port(WSHAPE.id, "audio:0");
    private static final String LINE = TutorialUi.PREFIX + "line.channel.";

    private final TutorialLesson lesson = new TutorialLesson(COURSE);
    private final TutorialCanvas canvas = new TutorialCanvas(null, COURSE);

    private void startDemo(Box area) {
        canvas.layout(area.x(), area.y(), area.w(), area.h());
        lesson.skipPanel();
        assertEquals(IN, lesson.focusInput());
        for (var line : COURSE.intro()) lesson.advance();
        assertEquals(DEMO, lesson.phase());
        checkRoute(null);
    }

    private void checkRoute(Port channel) {
        var expected = channel == null ? Map.of(IN, SOUND) : Map.of(IN, SOUND, SHAPER, channel);
        assertEquals(expected, lesson.connections());
        var graph = canvas.preview(lesson);
        var wires = graph.connections.stream().map(c -> new Wire(
            graph.findNode(c.fromId).type.id, c.fromPinId, graph.findNode(c.toId).type.id, c.toPinId)).toList();
        assertEquals(expected, TutorialGraphs.wiring(wires));
    }

    @Test
    void replayAndSkipKeepTheFeedAndStartTheDemoAtCenter() {
        startDemo(SMALL);
        var center = canvas.output(CENTER);
        assertEquals(center, canvas.attention(lesson, 0, 0, true));
        lesson.tick(TutorialLesson.DEMO_MS / 2);
        var tip = canvas.attention(lesson, 0, 0, true);
        assertTrue(tip.x() > center.x() && tip.x() < canvas.input(SHAPER).x());
        checkRoute(null);
        lesson.tick(TutorialLesson.DEMO_MS / 2);
        assertEquals(RESULT, lesson.phase());
        checkRoute(CENTER);
        lesson.replay();
        assertEquals(DEMO, lesson.phase());
        checkRoute(null);
        assertEquals(center, canvas.attention(lesson, 0, 0, true));
        lesson.skipDemo();
        assertEquals(RESULT, lesson.phase());
        checkRoute(CENTER);
    }

    private void practice(Box area) {
        startDemo(area);
        lesson.skipDemo();
        checkRoute(CENTER);
        lesson.advance();
        lesson.practice();
        assertEquals(PRACTICE, lesson.phase());
        assertEquals(SHAPER, lesson.focusInput());
        checkRoute(null);
    }

    @Test
    void theAudioFeedCannotBeCutReplacedOrRoutedAroundTheSplitter() {
        practice(SMALL);
        var input = canvas.pinCenter(SHAPER, true);
        assertTrue(canvas.click(input.x(), input.y(), 0, lesson));
        canvas.release(input.x(), input.y(), 0, lesson);
        assertEquals(LINE + "invalid", lesson.lineKey());
        checkRoute(null);
        drag(SOUND, IN);
        assertEquals(LINE + "fixed", lesson.lineKey());
        checkRoute(null);
        cut(SOUND, IN);
        assertEquals(LINE + "fixed", lesson.lineKey());
        checkRoute(null);
        drag(SHAPER, IN);
        assertEquals(LINE + "invalid", lesson.lineKey());
        checkRoute(null);
        drag(SOUND, SHAPER);
        assertEquals(LINE + "invalid", lesson.lineKey());
        checkRoute(null);
    }

    @Test
    void theSixRowsAreDistinctAtMinimumSize() {
        practice(SMALL);
        tryEveryOutput();
    }

    @Test
    void theSixRowsFollowTheZoomedDiagram() {
        practice(LARGE);
        var anchor = canvas.input(SHAPER);
        var center = canvas.output(CENTER);
        canvas.scroll(anchor.x(), anchor.y(), 1);
        assertTrue(canvas.output(CENTER).x() < center.x());
        tryEveryOutput();
    }

    private void tryEveryOutput() {
        var input = canvas.input(IN);
        float zoom = (canvas.output(CENTER).x() - input.x()) / NodeRenderer.NW;
        assertTrue(NodeRenderer.detailText(zoom, false));
        var names = ChannelLayout.pins(ChannelLayout.SURROUND_5_1);
        for (int row = 0; row < names.length; row++) {
            String name = names[row];
            var port = new Port(CHANNEL.id, "audio:" + name);
            assertEquals(input.y() + (row + 1) * NodeRenderer.PH * zoom, canvas.output(port).y(), .01f, name);
            if (port.equals(CENTER)) continue;
            drag(port, SHAPER);
            assertEquals(PRACTICE, lesson.phase(), name);
            assertEquals(LINE + name, lesson.lineKey());
            checkRoute(port);
            drag(CENTER, SHAPER);
            assertEquals(LINE + "occupied", lesson.lineKey());
            checkRoute(port);
            cut(port, SHAPER);
            checkRoute(null);
        }
        drag(CENTER, SHAPER);
        assertEquals(PASSED, lesson.phase());
        assertEquals(LINE + "c", lesson.lineKey());
        checkRoute(CENTER);
    }

    private void drag(Port from, Port to) {
        // 最小窗口的相邻声道只隔几像素，使用鼠标实际能点到的整数坐标。
        // Adjacent rows are only a few pixels apart at minimum size. Use whole mouse pixels.
        var start = canvas.pinCenter(from, false);
        var end = canvas.pinCenter(to, true);
        int x = Math.round(start.x()), y = Math.round(start.y());
        int tx = Math.round(end.x()), ty = Math.round(end.y());
        assertTrue(canvas.click(x, y, 0, lesson));
        assertTrue(canvas.dragging(), from.pinId());
        canvas.drag(tx, ty, 0, tx - x, ty - y);
        canvas.release(tx, ty, 0, lesson);
        assertFalse(canvas.dragging());
    }

    private void cut(Port from, Port to) {
        var start = canvas.output(from);
        var end = canvas.input(to);
        assertTrue(canvas.deleteHovered((start.x() + end.x()) / 2, (start.y() + end.y()) / 2, lesson));
    }
}
