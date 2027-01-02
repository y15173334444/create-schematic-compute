package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.*;
import io.github.y15173334444.create_schematic_compute.client.editor.WireGeometry.Pt;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.SpatialIndex;
import org.junit.jupiter.api.Test;

import java.util.List;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

/** 用真实面板坐标练习数字框和原生开关，无需字体或游戏窗口。
 *  Exercise native fields and toggles at actual panel coordinates without a font or game window. */
class NativeTutorialPanelControlsTest {
    private static final Line LINE = new Line("line", "caption");
    private static final TutorialUi.Layout SMALL = new TutorialUi.Layout(320, 240);

    private static NodeTutorial course(NodeType type, Adjustment... steps) {
        var goals = List.of(steps).stream()
            .map(s -> new Goal(s.key(), s.value(), 0, new Line(s.key(), "task"), "retry")).toList();
        var panel = new Panel(LINE, List.of(steps), LINE, LINE, goals, new Line("done", "passed"));
        return new NodeTutorial(type.id, List.of(new Node(type.id, type.id, 0)), List.of(),
            List.of(LINE), List.of(), LINE, null, List.of(), panel);
    }

    private static void click(TutorialPanelView view, TutorialLesson lesson, Pt p) {
        assertTrue(SMALL.canvas().has(p.x(), p.y()));
        view.click(p.x(), p.y(), 0, lesson);
        view.release(p.x(), p.y(), 0, lesson);
    }

    private static void type(TutorialPanelView view, TutorialLesson lesson, String text) {
        for (char ch : text.toCharArray()) view.typed(ch, lesson);
    }

    @Test
    void fieldOrderMatchesTheNativePanelAndClicksExcludePins() {
        for (var type : List.of(NodeType.PID, NodeType.PID_POWER, NodeType.CLAMP, NodeType.MAP,
                NodeType.DELAY, NodeType.PULSE_EXTEND, NodeType.LOOP, NodeType.FUSE, NodeType.ROUND, NodeType.DIRECTION,
                NodeType.POSITION, NodeType.ACCUMULATOR, NodeType.INTEGRATOR)) {
            var node = new NodeGraph().addNode(type, 0, 0);
            var controls = new TutorialPanelControls(node);
            for (int i = 0; i < type.paramNames.length; i++) {
                String key = type.paramNames[i];
                var box = controls.bounds(key);
                assertEquals(i, controls.control(key).slot());
                assertTrue(controls.control(key).numeric());
                assertEquals(EditAreaGeometry.rowY(0, i), box.y());
                assertTrue(box.bottom() <= SpatialIndex.editHeight(node));
                assertFalse(controls.press(6 + NodeRenderer.PR, box.y() + 8, key));
                assertFalse(controls.press(box.right(), box.y() + 8, key));
                assertTrue(controls.press(box.x(), box.y(), key));
                assertFalse(controls.dragging());
                assertFalse(controls.release(box.x(), box.y()));
                assertTrue(controls.editing());
                controls.reset();
                assertFalse(controls.editing());
            }
        }
    }

    @Test
    void numericLessonsRetryTheCurrentFieldWithoutChangingOtherParameters() {
        for (var type : List.of(NodeType.ROUND, NodeType.DIRECTION, NodeType.POSITION)) {
            var course = TutorialRegistry.builtIn(type);
            var values = new NodeGraph().addNode(type, 0, 0).params.clone();
            var expected = values.clone();
            for (var step : course.panel().demo())
                expected[List.of(type.paramNames).indexOf(step.key())] = step.value();
            var lesson = new TutorialLesson(course);
            var view = new TutorialPanelView(null, course);
            view.layout(SMALL.canvas());
            lesson.expandPanel();
            lesson.skipDemo();
            var node = view.sync(lesson).nodes.getFirst();
            assertArrayEquals(expected, node.params);
            lesson.advance();
            lesson.practice();
            view.sync(lesson);
            click(view, lesson, view.attention());
            assertArrayEquals(values, node.params);
            for (var goal : course.panel().goals()) {
                int slot = List.of(node.type.paramNames).indexOf(goal.key());
                click(view, lesson, view.attention());
                type(view, lesson, "9");
                assertArrayEquals(values, node.params);
                assertTrue(view.key(GLFW_KEY_ENTER, 0, lesson));
                assertEquals(TutorialMotion.RETRY, lesson.motion());
                values[slot] = 9;
                assertArrayEquals(values, node.params);
                click(view, lesson, view.attention());
                type(view, lesson, GraphEditor.ff3Faithful(goal.value()));
                assertTrue(view.key(GLFW_KEY_ENTER, 0, lesson));
                values[slot] = goal.value();
                assertArrayEquals(values, node.params);
            }
            assertEquals(PANEL_PASSED, lesson.phase());
            assertArrayEquals(expected, node.params);
        }
    }

    @Test
    void angleRangeTargetsOneButtonAndIgnoresTheGapAndRepeatedSelection() {
        var course = course(NodeType.ANGLE_UNWRAP, new Adjustment("mode", 1, LINE));
        var lesson = new TutorialLesson(course);
        var view = new TutorialPanelView(null, course);
        view.layout(SMALL.canvas());
        lesson.expandPanel();
        var node = view.sync(lesson).nodes.getFirst();
        assertEquals(0, node.params[0]);
        assertEquals(view.target("mode", 1), view.attention());
        lesson.skipDemo();
        view.sync(lesson);
        assertEquals(1, node.params[0]);
        lesson.advance();
        lesson.practice();
        view.sync(lesson);
        click(view, lesson, view.attention());
        assertEquals(0, node.params[0]);

        var controls = new TutorialPanelControls(node);
        int y = EditAreaGeometry.rowY(0, 0), w = (NodeRenderer.nw(node) - 16) / 2;
        assertEquals(new TutorialUi.Box(4, y, w, 16), controls.targetBounds("mode", 0));
        assertEquals(new TutorialUi.Box(8 + w, y, w, 16), controls.targetBounds("mode", 1));
        Pt left = view.target("mode", 0), right = view.target("mode", 1);
        assertEquals(right, view.attention());
        int cue = lesson.cue();
        click(view, lesson, new Pt((left.x() + right.x()) / 2, left.y()));
        assertEquals(cue, lesson.cue());
        for (int i = 0; i < 2; i++) {
            click(view, lesson, left);
            assertEquals(0, node.params[0]);
            assertEquals(TutorialMotion.RETRY, lesson.motion());
            assertEquals(right, view.attention());
        }
        view.click(right.x(), right.y(), 0, lesson);
        assertEquals(1, node.params[0]);
        assertEquals(PANEL_PRACTICE, lesson.phase());
        view.release(right.x(), right.y(), 0, lesson);
        assertEquals(PANEL_PASSED, lesson.phase());
    }

    @Test
    void replayAndPracticeResetAllValuesAndEachGoalNeedsItsOwnClickAndEnter() {
        var course = course(NodeType.MAP, new Adjustment("in_min", -10.5f, LINE),
            new Adjustment("out_max", 45, LINE));
        var lesson = new TutorialLesson(course);
        var view = new TutorialPanelView(null, course);
        view.layout(SMALL.canvas());
        var node = view.sync(lesson).nodes.getFirst();
        click(view, lesson, view.attention());
        lesson.tick(1000);
        view.sync(lesson);
        assertArrayEquals(new float[4], node.params);
        lesson.skipDemo();
        view.sync(lesson);
        assertArrayEquals(new float[]{-10.5f, 0, 0, 45}, node.params);
        lesson.replay();
        view.sync(lesson);
        assertArrayEquals(new float[4], node.params);
        lesson.tick(TutorialLesson.DEMO_MS * 2);
        view.sync(lesson);
        assertArrayEquals(new float[]{-10.5f, 0, 0, 45}, node.params);
        lesson.advance();
        lesson.practice();
        view.sync(lesson);
        assertArrayEquals(new float[4], node.params);
        click(view, lesson, view.attention());
        assertEquals(PANEL_PRACTICE, lesson.phase());
        click(view, lesson, view.target("out_max", 45));
        type(view, lesson, "45");
        assertFalse(view.key(GLFW_KEY_ENTER, 0, lesson));
        assertArrayEquals(new float[4], node.params);

        for (String invalid : List.of("", ".", "1e", "1e400", "NaN", "-")) {
            click(view, lesson, view.attention());
            type(view, lesson, invalid);
            assertTrue(view.key(GLFW_KEY_ENTER, 0, lesson));
            assertEquals(TutorialMotion.RETRY, lesson.motion());
            assertEquals(0, lesson.panelStep());
            assertArrayEquals(new float[4], node.params);
        }
        // 失败后继续补全负数，退格修正后用小键盘提交。
        // Continue a partial negative value, correct it with Backspace and submit on the keypad.
        type(view, lesson, "10.52");
        assertTrue(view.key(GLFW_KEY_BACKSPACE, 0, lesson));
        assertArrayEquals(new float[4], node.params);
        assertTrue(view.key(GLFW_KEY_KP_ENTER, 0, lesson));
        assertEquals(-10.5f, node.params[0]);
        assertEquals("out_max", lesson.lineKey());
        type(view, lesson, "45");
        assertFalse(view.key(GLFW_KEY_ENTER, 0, lesson));
        click(view, lesson, view.attention());
        type(view, lesson, "54");
        assertTrue(view.key(GLFW_KEY_ENTER, 0, lesson));
        assertEquals(TutorialMotion.RETRY, lesson.motion());
        click(view, lesson, view.attention());
        type(view, lesson, "45");
        assertEquals(PANEL_PRACTICE, lesson.phase());
        assertTrue(view.key(GLFW_KEY_ENTER, 0, lesson));
        assertEquals(PANEL_PASSED, lesson.phase());
        assertArrayEquals(new float[]{-10.5f, 0, 0, 45}, node.params);
    }

    @Test
    void timingLessonsCommitEachNumberOnEnterAndRestoreDefaultsBeforePractice() {
        for (var type : List.of(NodeType.DELAY, NodeType.PULSE_EXTEND, NodeType.LOOP, NodeType.FUSE,
                NodeType.ACCUMULATOR, NodeType.INTEGRATOR)) {
            var course = TutorialRegistry.builtIn(type);
            var lesson = new TutorialLesson(course);
            var view = new TutorialPanelView(null, course);
            view.layout(SMALL.canvas());
            var node = view.sync(lesson).nodes.getFirst();
            var defaults = node.params.clone();
            click(view, lesson, view.attention());
            lesson.skipDemo();
            view.sync(lesson);
            var demonstrated = node.params.clone();
            lesson.advance();
            lesson.practice();
            view.sync(lesson);
            click(view, lesson, view.attention());
            assertArrayEquals(defaults, node.params);
            // 循环课的次数和间隔是两个独立的输入框。 / Loop has separate count and interval fields.
            var goals = course.panel().goals();
            assertEquals(type.editableParamCount(), goals.size());
            for (int i = 0; i < goals.size(); i++) {
                var goal = goals.get(i);
                int slot = List.of(type.paramNames).indexOf(goal.key());
                assertTrue(slot >= 0, goal.key());
                click(view, lesson, view.attention());
                type(view, lesson, GraphEditor.ff3Faithful(goal.value()));
                assertEquals(i, lesson.panelStep());
                assertEquals(defaults[slot], node.params[slot]);
                assertTrue(view.key(GLFW_KEY_ENTER, 0, lesson));
                assertEquals(goal.value(), node.params[slot]);
            }
            assertEquals(PANEL_PASSED, lesson.phase());
            assertArrayEquals(demonstrated, node.params);
        }
    }

    @Test
    void nativeTogglesFollowTheDrawnStateSlotAndCheckOnRelease() {
        for (var type : List.of(NodeType.SPEED_CTRL, NodeType.TX_OUT, NodeType.BOOL, NodeType.MOUSE_JOYSTICK,
                NodeType.GATE, NodeType.LATCH, NodeType.T_FLIPFLOP)) {
            boolean current = type == NodeType.GATE || type == NodeType.LATCH || type == NodeType.T_FLIPFLOP;
            String key = current ? "current" : type.paramNames[0];
            int slot = current ? 1 : 0;
            var course = course(type, new Adjustment(key, 1, LINE));
            var lesson = new TutorialLesson(course);
            var view = new TutorialPanelView(null, course);
            view.layout(SMALL.canvas());
            lesson.expandPanel();
            lesson.skipDemo();
            var node = view.sync(lesson).nodes.getFirst();
            assertEquals(1, node.params[slot]);
            if (current) assertNull(new TutorialPanelControls(node).control("default"));
            lesson.advance();
            lesson.practice();
            view.sync(lesson);
            assertEquals(0, node.params[slot]);
            click(view, lesson, view.attention());
            var p = view.attention();
            view.click(p.x(), p.y(), 0, lesson);
            assertTrue(view.dragging());
            assertEquals(1, node.params[slot]);
            assertEquals(PANEL_PRACTICE, lesson.phase());
            view.release(p.x(), p.y(), 0, lesson);
            assertEquals(PANEL_PASSED, lesson.phase());
            if (current) assertEquals(0, node.params[0]);
        }
    }

    @Test
    void controllerCapturesAllCharactersAndHistoryCannotSubmitOrModifyTheDraft() {
        var course = course(NodeType.PID, new Adjustment("deadband", 0.02f, LINE));
        var controller = new TutorialController(null);
        controller.open(false, course);
        var lesson = controller.lesson();
        lesson.expandPanel();
        lesson.skipDemo();
        lesson.advance();
        lesson.practice();
        var positions = new TutorialPanelView(null, course);
        positions.layout(SMALL.canvas());
        positions.sync(lesson);
        assertTrue(controller.typed('x'));
        click(controller, positions.attention());
        positions.sync(lesson);
        click(controller, positions.attention());
        for (char ch : "0.02".toCharArray()) assertTrue(controller.typed(ch));
        var log = SMALL.log();
        click(controller, new Pt(log.x() + 2, log.y() + 2));
        assertTrue(controller.typed('9'));
        assertTrue(controller.key(GLFW_KEY_ENTER, 0));
        assertTrue(controller.keyUp(GLFW_KEY_ENTER));
        assertEquals(PANEL_PRACTICE, lesson.phase());
        click(controller, new Pt(log.x() + 2, log.y() + 2));
        assertTrue(controller.key(GLFW_KEY_ENTER, 0));
        assertTrue(controller.keyUp(GLFW_KEY_ENTER));
        assertEquals(PANEL_PASSED, lesson.phase());
        assertTrue(controller.active());
        assertTrue(controller.typed('z'));
        assertTrue(controller.key(GLFW_KEY_ESCAPE, 0));
        assertFalse(controller.active());
        assertFalse(controller.typed('z'));
    }

    private static void click(TutorialController controller, Pt p) {
        assertTrue(controller.click(p.x(), p.y(), 0, SMALL.width(), SMALL.height()));
        assertTrue(controller.release(p.x(), p.y(), 0));
    }
}
