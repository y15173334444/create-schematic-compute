package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.editor.TutorialUi.Box;
import io.github.y15173334444.create_schematic_compute.client.editor.WireGeometry.Pt;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import org.junit.jupiter.api.Test;

import java.util.List;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_F;

/** 用实际绘制坐标操作模拟键。无需客户端窗口或输入设备。
 *  Exercise simulated keys at their rendered coordinates without a game window or input hardware. */
class TutorialBindingPanelTest {
    private static final List<NodeType> TYPES = List.of(KEYBOARD, GAMEPAD_BUTTON);
    private static final Box SMALL = new TutorialUi.Layout(320, 240).canvas();

    private static Pt center(Box b) {
        return new Pt(b.x() + b.w() / 2f, b.y() + b.h() / 2f);
    }

    private static void click(TutorialBindingPanel panel, TutorialLesson lesson, Box b) {
        var p = center(b);
        assertTrue(panel.view.has(p.x(), p.y()));
        panel.click(p.x(), p.y(), 0, lesson);
        panel.release(p.x(), p.y(), 0, lesson);
    }

    private static TutorialBindingPanel practice(TutorialLesson lesson) {
        var panel = new TutorialBindingPanel(null, lesson.course());
        panel.layout(SMALL);
        lesson.advance();
        lesson.skipDemo();
        panel.sync(lesson);
        assertEquals(5, panel.node.params[0]);
        lesson.advance();
        lesson.practice();
        panel.sync(lesson);
        click(panel, lesson, panel.arrow());
        assertEquals(PANEL_PRACTICE, lesson.phase());
        assertEquals(0, panel.node.params[0]);
        return panel;
    }

    @Test
    void validatesOnlyTheDisplayedKeys() {
        for (var type : TYPES) {
            assertTrue(TutorialBindingPanel.offers(type, 0));
            assertTrue(TutorialBindingPanel.offers(type, 5));
            assertEquals(type == KEYBOARD, TutorialBindingPanel.offers(type, 3));
            assertEquals(type == GAMEPAD_BUTTON, TutorialBindingPanel.offers(type, 1));
            for (float value : new float[]{-1, .5f, 2, 4, 5.5f, 6, Float.NaN})
                assertFalse(TutorialBindingPanel.offers(type, value));
        }
        assertFalse(TutorialBindingPanel.offers(MOUSE_JOYSTICK, 0));
    }

    @Test
    void demoLooksAtTheBindingThenTheKeyAndReplaysFromA() {
        for (var type : TYPES) {
            var lesson = new TutorialLesson(TutorialRegistry.builtIn(type));
            var panel = new TutorialBindingPanel(null, lesson.course());
            panel.layout(SMALL);
            assertTrue(panel.sync(lesson).isIsolatedPreview());
            click(panel, lesson, panel.arrow());
            assertEquals(PANEL_DEMO, lesson.phase());
            assertEquals(center(panel.binding()), panel.attention());
            lesson.tick(TutorialLesson.DEMO_MS / 2);
            panel.sync(lesson);
            assertEquals(center(panel.choice(2)), panel.attention());
            assertFalse(panel.editState().listeningForKey);
            click(panel, lesson, panel.choice(1));
            assertEquals(0, panel.node.params[0]);
            lesson.tick(TutorialLesson.DEMO_MS / 4);
            panel.sync(lesson);
            assertEquals(5, panel.node.params[0]);
            assertEquals(center(panel.binding()), panel.attention());
            lesson.tick(TutorialLesson.DEMO_MS);
            panel.sync(lesson);
            assertEquals(PANEL_RESULT, lesson.phase());
            lesson.replay();
            panel.sync(lesson);
            assertEquals(0, panel.node.params[0]);
            lesson.skipDemo();
            panel.sync(lesson);
            assertEquals(5, panel.node.params[0]);
        }
    }

    @Test
    void practiceRequiresTheBindingAndAnOnScreenChoiceOnEachAttempt() {
        for (var type : TYPES) {
            var lesson = new TutorialLesson(TutorialRegistry.builtIn(type));
            var panel = practice(lesson);
            int cue = lesson.cue();
            click(panel, lesson, panel.choice(2));
            assertEquals(cue, lesson.cue());
            click(panel, lesson, panel.binding());
            panel.key(GLFW_KEY_F, 0, lesson);
            panel.typed('f', lesson);
            assertFalse(panel.editState().listeningForKey);
            assertEquals(0, panel.node.params[0]);
            assertEquals(cue, lesson.cue());
            click(panel, lesson, panel.choice(1));
            assertEquals(TutorialMotion.RETRY, lesson.motion());
            assertEquals(type == KEYBOARD ? 3 : 1, panel.node.params[0]);
            click(panel, lesson, panel.choice(2));
            assertEquals(PANEL_PRACTICE, lesson.phase());
            click(panel, lesson, panel.binding());
            click(panel, lesson, panel.choice(0));
            assertEquals(0, panel.node.params[0]);
            assertEquals(TutorialMotion.RETRY, lesson.motion());
            click(panel, lesson, panel.binding());
            var p = panel.attention();
            panel.click(p.x(), p.y(), 0, lesson);
            assertTrue(panel.dragging());
            assertEquals(PANEL_PRACTICE, lesson.phase());
            panel.release(p.x(), p.y(), 0, lesson);
            assertEquals(PANEL_PASSED, lesson.phase());
            assertEquals(5, panel.node.params[0]);
        }
    }

    @Test
    void zoomPanAndCancellationKeepTheSameHitBoxesAsDrawing() {
        for (var type : TYPES) {
            var lesson = new TutorialLesson(TutorialRegistry.builtIn(type));
            var panel = practice(lesson);
            for (int direction : new int[]{1, -1}) {
                panel.zoom(90, 120, direction * 12, false);
                panel.click(2, 24, 0, lesson);
                panel.drag(2, 24, 0, direction * 500, direction * 500);
                panel.release(2, 24, 0, lesson);
                assertEquals(panel.box(4, panel.editTop() + 4, panel.width() - 8, 18), panel.binding());
                assertTrue(panel.binding().bottom() < panel.choice(0).y());
                click(panel, lesson, panel.binding());
                var p = center(panel.choice(2));
                assertTrue(SMALL.has(p.x(), p.y()));
                panel.click(p.x(), p.y(), 0, lesson);
                assertTrue(panel.dragging());
                panel.release(0, 0, 0, lesson);
                assertFalse(panel.dragging());
                panel.click(p.x(), p.y(), 0, lesson);
                assertTrue(panel.dragging());
                panel.cancel();
                panel.release(p.x(), p.y(), 0, lesson);
                assertEquals(0, panel.node.params[0]);
                assertEquals(center(panel.binding()), panel.attention());
            }
            panel.layout(new TutorialUi.Layout(854, 480).canvas());
            click(panel, lesson, panel.binding());
            click(panel, lesson, panel.choice(2));
            assertEquals(PANEL_PASSED, lesson.phase());
        }
    }

    @Test
    void skippingAnUnfinishedBindingRestoresTheDemonstratedWiringNode() {
        for (var type : TYPES) {
            var lesson = new TutorialLesson(TutorialRegistry.builtIn(type));
            var canvas = new TutorialCanvas(null, lesson.course());
            canvas.layout(SMALL.x(), SMALL.y(), SMALL.w(), SMALL.h());
            lesson.advance();
            lesson.skipDemo();
            lesson.advance();
            lesson.practice();
            lesson.expandPanel();
            var draft = canvas.preview(lesson);
            var frame = canvas.attention(lesson, 0, 0, false);
            canvas.click(frame.x(), frame.y(), 0, lesson);
            canvas.release(frame.x(), frame.y(), 0, lesson);
            assertNotEquals(frame, canvas.attention(lesson, 0, 0, false));
            lesson.skipPanel();
            var example = canvas.preview(lesson);
            assertNotSame(draft, example);
            assertEquals(0, draft.nodes.getFirst().params[0]);
            assertEquals(5, example.nodes.stream().filter(n -> n.type == type).findFirst().orElseThrow().params[0]);
            assertEquals(INTRO, lesson.phase());
        }
    }
}
