package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.*;
import io.github.y15173334444.create_schematic_compute.api.CustomNodeType.CustomParam;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.*;
import io.github.y15173334444.create_schematic_compute.client.editor.WireGeometry.Pt;
import io.github.y15173334444.create_schematic_compute.graph.CustomNodeRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static io.github.y15173334444.create_schematic_compute.api.CustomNodeType.CustomParam.ParamKind.NUMBER;
import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static org.junit.jupiter.api.Assertions.*;

/** 手调、接线两段共用对白和播放时钟，分别维护节点与输入。
 *  Both parts share playback and dialogue but own separate graphs and input. */
class TutorialPanelLessonTest {
    private static final String ID = "lesson:servo";
    private static final Wire WIRE = new Wire("on", "float:0", "servo", "float:0");

    @BeforeEach
    void setup() {
        CustomNodeRegistry.register(new CustomNodeType(ID, "Servo", List.of("mode"), List.of(),
            List.of(new CustomParam("mode", NUMBER, false), new CustomParam("angle", NUMBER, false),
                new CustomParam("limit", NUMBER, false, 30)),
            new CustomNodeUi(new NodeBodySpec(80, 0), List.of(CustomWidget.cycler("mode", 2, 0),
                CustomWidget.slider("angle", -180, 180, 1), CustomWidget.slider("limit", 0, 512, 1)))));
    }

    @AfterEach
    void clear() { CustomNodeRegistry.clearForTests(); }

    private static Line line(String key) { return new Line(key, key + ".caption"); }

    private static NodeTutorial lesson(boolean practice) {
        var panel = new Panel(line("open"), List.of(new Adjustment("mode", 1, line("mode")),
            new Adjustment("angle", 90, line("angle")), new Adjustment("limit", 60, line("limit"))),
            line("summary"), practice ? line("invite") : null,
            practice ? List.of(new Goal("mode", 1, 0, line("switch"), "select"),
                new Goal("angle", 90, 3, line("aim"), "retry")) : List.of(),
            practice ? line("success") : null);
        return new NodeTutorial("servo", List.of(Node.constant("on", 0, 1), new Node("servo", ID, 1)),
            List.of(WIRE), List.of(line("wired")), List.of(), line("end"), null, List.of(), panel);
    }

    @Test
    void narrationSkipAndReplayDoNotLeakControlsOrInventTranscriptEntries() {
        var course = lesson(false);
        var l = new TutorialLesson(course);
        var c = new TutorialCanvas(null, course);
        assertEquals(PANEL_OPEN, l.phase());
        var panel = c.preview(l);
        assertTrue(panel.connections.isEmpty());
        assertTrue(l.connections().isEmpty());
        var params = panel.nodes.getFirst().params;
        l.advance();
        l.fitNarration(3880);
        l.tick(3999);
        assertEquals("mode", l.lineKey());
        l.tick(1);
        l.tick(1050);
        c.preview(l);
        assertEquals(1, params[0]);
        assertTrue(params[1] > 0 && params[1] < 90);
        l.skipDemo();
        c.preview(l);
        assertArrayEquals(new float[]{1, 90, 60}, params);
        assertEquals(List.of("open", "mode", "angle", "summary"), l.history());
        l.replay();
        c.preview(l);
        assertArrayEquals(new float[]{0, 0, 30}, params);
        l.tick(TutorialLesson.DEMO_MS * 4);
        assertEquals(PANEL_RESULT, l.phase());
        l.advance();
        assertEquals(INTRO, l.phase());
        var wiring = c.preview(l);
        assertNotSame(panel, wiring);
        assertEquals(1, wiring.connections.size());
        assertArrayEquals(new float[]{0, 0, 30}, wiring.nodes.getLast().params);
        l.advance();
        assertTrue(l.atEnd());
    }

    private static TutorialLesson practice(NodeTutorial course) {
        var l = new TutorialLesson(course);
        l.expandPanel();
        l.skipDemo();
        l.advance();
        assertEquals(PANEL_INVITE, l.phase());
        l.practice();
        assertEquals(PANEL_START, l.phase());
        return l;
    }

    @Test
    void dragChecksOnlyAtReleaseAndReturnsToDefaultWiringAtEveryWindowSize() {
        for (int w : new int[]{320, 427, 750, 1440}) {
            var course = lesson(true);
            var lesson = practice(course);
            var panel = new TutorialPanelView(null, course);
            var area = new TutorialUi.Layout(w, w == 320 ? 240 : w * 9 / 16).canvas();
            panel.layout(area);
            var node = panel.sync(lesson).nodes.getFirst();
            Pt arrow = panel.attention();
            assertTrue(area.has(arrow.x(), arrow.y()));
            panel.click(arrow.x(), arrow.y(), 0, lesson);
            panel.release(arrow.x(), arrow.y(), 0, lesson);
            assertEquals(PANEL_PRACTICE, lesson.phase());
            assertEquals("switch", lesson.lineKey());
            Pt mode = panel.target("mode", 1);
            assertTrue(area.has(mode.x(), mode.y()));
            panel.click(mode.x(), mode.y(), 0, lesson);
            panel.release(mode.x(), mode.y(), 0, lesson);
            assertEquals("aim", lesson.lineKey());
            Pt zero = panel.target("angle", 0), goal = panel.target("angle", 90);
            assertTrue(area.has(goal.x(), goal.y()));
            panel.click(zero.x(), zero.y(), 0, lesson);
            panel.drag(goal.x() + .01, goal.y(), 0, 0, 0);
            assertEquals(PANEL_PRACTICE, lesson.phase());
            panel.release(zero.x(), zero.y(), 0, lesson);
            assertEquals(TutorialMotion.RETRY, lesson.motion());
            panel.click(goal.x() + .01, goal.y(), 0, lesson);
            panel.release(goal.x() + .01, goal.y(), 0, lesson);
            assertEquals(PANEL_PASSED, lesson.phase());
            assertEquals(1, node.params[0]);
            assertEquals(30, node.params[2]);
            lesson.advance();
            assertEquals(INTRO, lesson.phase());
            assertEquals(WIRE.from(), lesson.source(WIRE.to()));
            assertTrue(lesson.history().contains("retry"));
        }
    }

    @Test
    void skipBeforeOrDuringPracticeEntersTheWiringLesson() {
        for (var phase : List.of(PANEL_OPEN, PANEL_INVITE, PANEL_START, PANEL_PRACTICE)) {
            var l = new TutorialLesson(lesson(true));
            if (phase != PANEL_OPEN) { l.advance(); l.skipDemo(); l.advance(); }
            if (phase == PANEL_START || phase == PANEL_PRACTICE) l.practice();
            if (phase == PANEL_PRACTICE) l.expandPanel();
            assertEquals(phase, l.phase());
            l.skipPanel();
            assertEquals(INTRO, l.phase());
            assertEquals("wired", l.lineKey());
            assertEquals(1, l.connections().size());
            l.skipPanel();
            assertEquals(INTRO, l.phase());
        }
    }
}
