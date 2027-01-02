package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Port;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Wire;
import org.junit.jupiter.api.Test;

import static io.github.y15173334444.create_schematic_compute.client.editor.SpeakerPlayTutorial.COURSE;
import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.BUS_IN;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.SPEAKER_PLAY;
import static org.junit.jupiter.api.Assertions.*;

/** 指南第 100 项。从总线的三行频段拖线，在静音示例图里核对播放端收到哪一路。
 *  Guide entry 100. Drag from all three bus rows and verify the route in the silent preview. */
class SpeakerPlayTutorialInteractionTest {
    private static final Port SOUND = new Port(BUS_IN.id, "audio:sound");
    private static final Port LEFT = new Port(BUS_IN.id, "audio:left");
    private static final Port RPM = new Port(BUS_IN.id, "float:rpm");
    private static final Port AUDIO = new Port(SPEAKER_PLAY.id, "audio:0");
    private static final String LINE = TutorialUi.PREFIX + "line.speaker_play.";
    private static final String READOUT = TutorialUi.PREFIX + "speaker_play.";
    private final TutorialLesson lesson = new TutorialLesson(COURSE);
    private final TutorialCanvas canvas = new TutorialCanvas(null, COURSE);

    private void startDemo(int width, int height) {
        var area = new TutorialUi.Layout(width, height).canvas();
        canvas.layout(area.x(), area.y(), area.w(), area.h());
        assertEquals(INTRO, lesson.phase());
        assertEquals(AUDIO, lesson.focusInput());
        for (var line : COURSE.intro()) lesson.advance();
        assertEquals(new Wire(SOUND, AUDIO), lesson.demoWire());
        disconnected();
    }

    @Test
    void replayClearsTheWireAndSkippingLandsItBeforeThePracticeInvite() {
        startDemo(320, 240);
        lesson.tick(TutorialLesson.DEMO_MS);
        assertEquals(RESULT, lesson.phase());
        connected(SOUND, "both");
        lesson.replay();
        assertEquals(DEMO, lesson.phase());
        disconnected();
        lesson.skipDemo();
        lesson.advance();
        assertEquals(INVITE, lesson.phase());
        connected(SOUND, "both");
    }

    @Test
    void changeBandsAtMinimumSize() {
        startDemo(320, 240);
        changeBands();
    }

    @Test
    void changeBandsAfterZoomingOnALargeCanvas() {
        startDemo(854, 480);
        var input = canvas.input(AUDIO);
        float x = canvas.output(SOUND).x();
        canvas.scroll(input.x(), input.y(), 1);
        assertTrue(canvas.output(SOUND).x() < x);
        changeBands();
    }

    private void changeBands() {
        lesson.skipDemo();
        lesson.advance();
        lesson.practice();
        assertEquals(PRACTICE, lesson.phase());
        disconnected();
        drag(RPM, "invalid");
        disconnected();
        drag(LEFT, "left");
        assertEquals(PRACTICE, lesson.phase());
        connected(LEFT, "left");
        drag(SOUND, "occupied");
        connected(LEFT, "left");
        var a = canvas.output(LEFT);
        var b = canvas.input(AUDIO);
        assertTrue(canvas.deleteHovered((a.x() + b.x()) / 2, (a.y() + b.y()) / 2, lesson));
        disconnected();
        drag(SOUND, "correct");
        assertEquals(PASSED, lesson.phase());
        connected(SOUND, "both");
    }

    private void drag(Port from, String feedback) {
        var start = canvas.pinCenter(from, false);
        var end = canvas.pinCenter(AUDIO, true);
        int x = Math.round(start.x()), y = Math.round(start.y());
        int tx = Math.round(end.x()), ty = Math.round(end.y());
        assertTrue(canvas.click(x, y, 0, lesson));
        assertTrue(canvas.dragging(), from.pinId());
        canvas.drag(tx, ty, 0, tx - x, ty - y);
        canvas.release(tx, ty, 0, lesson);
        assertFalse(canvas.dragging());
        assertEquals(LINE + feedback, lesson.lineKey());
    }

    private void disconnected() {
        assertTrue(lesson.connections().isEmpty());
        assertTrue(canvas.preview(lesson).connections.isEmpty());
        assertEquals("", lesson.readout());
    }

    private void connected(Port source, String readout) {
        assertEquals(source, lesson.source(AUDIO));
        assertEquals(READOUT + readout, lesson.readout());
        var graph = canvas.preview(lesson);
        assertEquals(1, graph.connections.size());
        var wire = graph.connections.getFirst();
        assertEquals(graph.firstNodeIdOfType(BUS_IN), wire.fromId);
        assertEquals(source.pinId(), wire.fromPinId);
        assertEquals(graph.firstNodeIdOfType(SPEAKER_PLAY), wire.toId);
        assertEquals(AUDIO.pinId(), wire.toPinId);
    }
}
