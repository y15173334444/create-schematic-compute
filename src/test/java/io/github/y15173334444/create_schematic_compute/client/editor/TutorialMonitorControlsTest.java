package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.client.editor.TutorialUi.Box;
import io.github.y15173334444.create_schematic_compute.client.editor.WireGeometry.Pt;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import org.junit.jupiter.api.Test;

import java.util.List;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER;

/** 留出显示预览后，在小窗口中操作真实课程的控件。
 *  Exercise the registered lessons in a small window with space reserved for the display preview. */
class TutorialMonitorControlsTest {
    private static final Box CANVAS = new TutorialUi.Layout(320, 240).canvas();
    private static final Box PANEL = new Box(CANVAS.x(), CANVAS.y(), CANVAS.w(), 120);

    @Test
    void bothImageTypesUseThreeShortFieldsAndTwoIndependentToggles() {
        for (var type : List.of(IMAGE, IMAGE_SEQUENCE)) {
            var node = NodeGraph.isolatedPreview().addNode(type, 0, 0);
            var controls = new TutorialPanelControls(node);
            assertEquals(0, type.editableParamCount());
            for (int slot = 0; slot < 5; slot++) {
                String key = type.paramNames[slot];
                var box = controls.bounds(key);
                assertEquals(slot, controls.control(key).slot());
                assertEquals(slot < 3, controls.control(key).numeric());
                assertEquals(EditAreaGeometry.rowY(0, slot), box.y());
                assertEquals(slot < 3 ? 16 : 14, box.h());
                assertFalse(controls.press(70, box.bottom() + 1, key));
                assertTrue(controls.press(70, box.y() + 7, key));
                assertEquals(slot >= 3, controls.release(70, box.y() + 7));
                if (slot < 3) {
                    // 第九个字符不能写入不可见的草稿。 / Discard the ninth character beyond the field limit.
                    for (char ch : "0.1234567".toCharArray()) controls.typed(ch);
                    assertEquals(.123456f, controls.submit());
                    controls.blur();
                }
            }
            assertArrayEquals(new float[]{.123456f, .123456f, .123456f, 1, 1}, node.params);
            assertNull(controls.control("frame"));
        }
    }

    @Test
    void ladderAcceptsOnlyReachableTicksAndClampsBothArrows() {
        var node = NodeGraph.isolatedPreview().addNode(HUD_PITCH_LADDER, 0, 0);
        var controls = new TutorialPanelControls(node);
        for (int slot = 0; slot < 2; slot++) {
            String key = node.type.paramNames[slot];
            int step = slot == 0 ? 5 : 1, max = slot == 0 ? 90 : 30;
            for (float value = -1; value <= 91; value += .5f) {
                boolean reachable = value >= step && value <= max && value % step == 0;
                assertEquals(reachable, TutorialPanelControls.validLadder(slot, value));
            }
            int y = EditAreaGeometry.rowY(0, slot) + 8;
            for (int x : new int[]{3, 21, 70, 119, 137}) assertFalse(controls.press(x, y, key));
            for (int x : new int[]{20, 120}) {
                for (int clicks = 0; clicks < 32; clicks++) {
                    assertTrue(controls.press(x, y, key));
                    assertTrue(controls.release(x, y));
                }
                assertEquals(x == 20 ? step : max, node.params[slot]);
            }
        }
        assertFalse(TutorialPanelControls.validLadder(2, 5));
        assertFalse(TutorialPanelControls.validLadder(0, Float.NaN));
    }

    @Test
    void registrationRejectsOffGridAndOutOfBoundsLadderSettings() {
        var course = TutorialRegistry.builtIn(HUD_PITCH_LADDER);
        var script = new ControlTutorialScript(HUD_PITCH_LADDER);
        for (var step : List.of(script.adjust("range", 82), script.adjust("interval", 31))) {
            var invalid = new NodeTutorial(course.target(), course.nodes(), course.initial(), course.intro(),
                course.demo(), course.result(), course.practice(), course.scenes(), script.panel(step));
            assertThrows(IllegalArgumentException.class, () -> TutorialGraphs.validate(invalid, course.target()));
        }
    }

    @Test
    void imageCommitsOnEnterAndChecksTheSwitchOnRelease() {
        var lesson = new TutorialLesson(TutorialRegistry.builtIn(IMAGE));
        var view = practice(lesson, new float[]{.02f, .01f, 1, 1, 0});
        click(view, lesson, view.attention());
        view.typed('-', lesson);
        assertTrue(view.key(GLFW_KEY_ENTER, 0, lesson));
        assertEquals(TutorialMotion.RETRY, lesson.motion());
        click(view, lesson, view.attention());
        for (char ch : "0.02".toCharArray()) view.typed(ch, lesson);
        assertEquals(.01f, view.node.params[0]);
        assertTrue(view.key(GLFW_KEY_ENTER, 0, lesson));
        assertEquals(1, lesson.panelStep());
        var toggle = view.attention();
        assertTrue(PANEL.has(toggle.x(), toggle.y()));
        view.click(toggle.x(), toggle.y(), 0, lesson);
        assertEquals(PANEL_PRACTICE, lesson.phase());
        view.release(toggle.x(), toggle.y(), 0, lesson);
        assertEquals(PANEL_PASSED, lesson.phase());
        assertArrayEquals(new float[]{.02f, .01f, 1, 1, 0}, view.node.params);
    }

    @Test
    void ladderAdvancesOneTickPerClickWithoutRejectingProgress() {
        var lesson = new TutorialLesson(TutorialRegistry.builtIn(HUD_PITCH_LADDER));
        var view = practice(lesson, new float[]{80, 10});
        int cue = lesson.cue();
        click(view, lesson, view.attention());
        assertEquals(85, view.node.params[0]);
        assertEquals(cue, lesson.cue());
        click(view, lesson, view.target("range", 90));
        assertEquals(TutorialMotion.RETRY, lesson.motion());
        assertEquals(90, view.node.params[0]);
        click(view, lesson, view.attention());
        click(view, lesson, view.attention());
        assertEquals(1, lesson.panelStep());
        cue = lesson.cue();
        for (int value = 6; value <= 10; value++) {
            click(view, lesson, view.attention());
            assertArrayEquals(new float[]{80, value}, view.node.params);
            if (value < 10) assertEquals(cue, lesson.cue());
        }
        assertEquals(PANEL_PASSED, lesson.phase());
    }

    // 跳过与完整重播的终值相同，练习重新从默认值开始。
    // Skipping and replaying end at the same settings. Practice starts from defaults.
    private static TutorialPanelView practice(TutorialLesson lesson, float[] result) {
        var course = lesson.course();
        TutorialGraphs.validate(course, course.target());
        var view = new TutorialPanelView(null, course);
        view.layout(new Box(CANVAS.x(), CANVAS.y(), CANVAS.w(), new TutorialMonitorPreview().layout(CANVAS)));
        view.sync(lesson);
        var defaults = view.node.params.clone();
        click(view, lesson, view.attention());
        lesson.skipDemo();
        view.sync(lesson);
        assertArrayEquals(result, view.node.params);
        lesson.replay();
        view.layout(PANEL);
        view.sync(lesson);
        assertArrayEquals(defaults, view.node.params);
        for (var step : course.panel().demo()) {
            Pt target = view.attention();
            assertTrue(PANEL.has(target.x(), target.y()), step.key());
            lesson.tick(TutorialLesson.DEMO_MS / 2);
            view.sync(lesson);
            if (step.key().equals("range")) assertEquals(85, view.node.params[0]);
            lesson.tick(TutorialLesson.DEMO_MS / 2);
            view.sync(lesson);
        }
        assertEquals(PANEL_RESULT, lesson.phase());
        assertArrayEquals(result, view.node.params);
        lesson.advance();
        lesson.practice();
        view.sync(lesson);
        click(view, lesson, view.attention());
        assertEquals(PANEL_PRACTICE, lesson.phase());
        assertArrayEquals(defaults, view.node.params);
        return view;
    }

    private static void click(TutorialPanelView view, TutorialLesson lesson, Pt p) {
        assertTrue(PANEL.has(p.x(), p.y()));
        view.click(p.x(), p.y(), 0, lesson);
        view.release(p.x(), p.y(), 0, lesson);
    }
}
