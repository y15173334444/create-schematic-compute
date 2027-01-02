package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.client.editor.WireGeometry.Pt;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import org.junit.jupiter.api.Test;

import java.util.List;

import static io.github.y15173334444.create_schematic_compute.client.editor.ChannelSplitTutorial.COURSE;
import static io.github.y15173334444.create_schematic_compute.client.editor.ScreenTransform.px;
import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.graph.ChannelLayout.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.CHANNEL;
import static org.junit.jupiter.api.Assertions.*;

/** 指南第 99 项。改变输出数量时，两个按钮行仍可在原位置点击。
 *  Guide entry 99. Both button rows remain clickable in place as the output count changes. */
class ChannelSplitTutorialPanelTest {
    private static final List<TutorialUi.Layout> LAYOUTS = List.of(
        new TutorialUi.Layout(320, 240), new TutorialUi.Layout(854, 480));

    private static void layout(GraphNode node, int layout) {
        assertEquals(CHANNEL, node.type);
        assertEquals(layout, node.params[0]);
        // 先核对已派生的列表，避免测试调用 outputs() 时掩盖旧声道残留。
        // Inspect the derived list before outputs() can refresh stale pins.
        assertEquals(List.of(pins(layout)), node.signalBands);
        assertEquals(pins(layout).length, node.outputs());
        for (int i = 0; i < node.outputs(); i++) {
            assertEquals("audio:" + pins(layout)[i], node.outputPinId(i));
            assertEquals(NodeType.channelDisplayKey(pins(layout)[i]), node.outputLabel(i));
        }
    }

    @Test
    void registrationAcceptsOnlyWholeLayoutButtons() {
        var script = new ControlTutorialScript(CHANNEL);
        for (float value : new float[]{MIX, STEREO, QUAD, SURROUND_5_1, SURROUND_7_1, -1, 2.5f, 5}) {
            var panel = script.panel(script.adjust("layout", value));
            var lesson = new NodeTutorial(CHANNEL.id, List.of(new NodeTutorial.Node(CHANNEL.id, CHANNEL.id, 0)),
                List.of(), COURSE.intro(), List.of(), COURSE.result(), null, List.of(), panel);
            if (value == -1 || value == 2.5f || value == 5)
                assertThrows(IllegalArgumentException.class, () -> TutorialGraphs.validate(lesson, CHANNEL.id));
            else TutorialGraphs.validate(lesson, CHANNEL.id);
        }
    }

    @Test
    void nativeButtonsIncludeTheirEdgesButExcludeBothGapsAndTheEmptyCell() {
        var node = new GraphNode(1, CHANNEL, 0, 0);
        var controls = new TutorialPanelControls(node);
        assertEquals(0, controls.control("layout").slot());
        assertFalse(controls.control("layout").numeric());
        for (int index = 0; index < layoutCount(); index++) {
            var box = new TutorialUi.Box(4 + 44 * (index % 3), 4 + 18 * (index / 3), 40, 16);
            assertEquals(box, controls.targetBounds("layout", index));
            assertTrue(controls.press(box.right(), box.bottom(), "layout"));
            layout(node, index);
            assertTrue(controls.release(box.right(), box.bottom()));
        }
        assertFalse(controls.press(46, 12, "layout"));
        assertFalse(controls.press(24, 21, "layout"));
        assertFalse(controls.press(112, 30, "layout"));
        assertFalse(controls.dragging());
        layout(node, SURROUND_7_1);
    }

    @Test
    void demoChangesDirectlyFromStereoToFivePointOneAndReplaysFromStereo() {
        for (var screen : LAYOUTS) {
            var lesson = new TutorialLesson(COURSE);
            var view = new TutorialPanelView(null, COURSE);
            view.layout(screen.canvas());
            var node = view.sync(lesson).nodes.getFirst();
            layout(node, STEREO);
            click(view, lesson, view.attention());
            assertEquals(PANEL_DEMO, lesson.phase());
            assertEquals(1, lesson.panelSteps());
            assertEquals(view.target("layout", SURROUND_5_1), view.attention());
            int anchor = panelTop(view);
            lesson.tick(TutorialLesson.DEMO_MS / 3);
            layout(view.sync(lesson).nodes.getFirst(), STEREO);
            lesson.tick(TutorialLesson.DEMO_MS / 3);
            layout(view.sync(lesson).nodes.getFirst(), SURROUND_5_1);
            assertEquals(anchor, panelTop(view));
            lesson.tick(TutorialLesson.DEMO_MS / 3);
            assertEquals(PANEL_RESULT, lesson.phase());
            layout(view.sync(lesson).nodes.getFirst(), SURROUND_5_1);
            lesson.replay();
            layout(view.sync(lesson).nodes.getFirst(), STEREO);
            lesson.skipDemo();
            layout(view.sync(lesson).nodes.getFirst(), SURROUND_5_1);
            assertEquals(anchor, panelTop(view));
        }
    }

    private static int panelTop(TutorialPanelView view) {
        return px(view.y) + px(view.editTop() * view.zoom);
    }

    private static void click(TutorialPanelView view, TutorialLesson lesson, Pt point) {
        assertTrue(view.view.has(point.x(), point.y()));
        view.click(point.x(), point.y(), 0, lesson);
        view.release(point.x(), point.y(), 0, lesson);
    }

    @Test
    void practiceKeepsAllPresetsVisibleAndOnlyAcceptsFivePointOneOnRelease() {
        for (var screen : LAYOUTS) {
            var lesson = new TutorialLesson(COURSE);
            var view = new TutorialPanelView(null, COURSE);
            view.layout(screen.canvas());
            lesson.advance();
            lesson.skipDemo();
            lesson.advance();
            lesson.practice();
            var node = view.sync(lesson).nodes.getFirst();
            click(view, lesson, view.attention());
            layout(node, STEREO);
            assertEquals(PANEL_PRACTICE, lesson.phase());
            int anchor = panelTop(view);
            Pt goal = view.attention();
            assertEquals(view.target("layout", SURROUND_5_1), goal);
            int cue = lesson.cue();
            Pt quad = view.target("layout", QUAD);
            click(view, lesson, new Pt(quad.x(), goal.y()));
            assertEquals(cue, lesson.cue());
            layout(node, STEREO);

            for (int wrong : List.of(MIX, SURROUND_7_1, QUAD, STEREO)) {
                click(view, lesson, view.target("layout", wrong));
                assertEquals(PANEL_PRACTICE, lesson.phase());
                assertEquals(TutorialMotion.RETRY, lesson.motion());
                assertEquals(ChannelSplitTutorial.retry(wrong), lesson.lineKey());
                layout(node, wrong);
                assertEquals(anchor, panelTop(view));
                assertTrue(px(view.y) >= view.view.y());
                assertTrue(anchor + px(EditPanel.expandedEditHeight(node, null) * view.zoom) <= view.view.bottom());
                assertEquals(goal.y(), view.attention().y(), 1f);
            }
            view.click(goal.x(), goal.y(), 0, lesson);
            layout(node, SURROUND_5_1);
            assertEquals(PANEL_PRACTICE, lesson.phase());
            view.release(goal.x(), goal.y(), 0, lesson);
            assertEquals(PANEL_PASSED, lesson.phase());
            assertEquals(anchor, panelTop(view));
        }
    }

    @Test
    void skippingFromStereoUsesAnIndependentFivePointOneWiringGraph() {
        var lesson = new TutorialLesson(COURSE);
        var canvas = new TutorialCanvas(null, COURSE);
        var area = LAYOUTS.getFirst().canvas();
        canvas.layout(area.x(), area.y(), area.w(), area.h());
        var manual = canvas.preview(lesson).nodes.getFirst();
        layout(manual, STEREO);
        lesson.skipPanel();
        var graph = canvas.preview(lesson);
        var wired = graph.findNode(graph.firstNodeIdOfType(CHANNEL));
        assertNotSame(manual, wired);
        layout(wired, SURROUND_5_1);
        var feed = graph.connections.getFirst();
        assertEquals("audio:sound", feed.fromPinId);
        assertEquals(wired.id, feed.toId);
        assertEquals("audio:0", feed.toPinId);
    }
}
