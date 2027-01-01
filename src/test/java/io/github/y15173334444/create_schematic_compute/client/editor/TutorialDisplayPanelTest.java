package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.editor.TutorialUi.Box;
import io.github.y15173334444.create_schematic_compute.client.editor.WireGeometry.Pt;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static io.github.y15173334444.create_schematic_compute.client.editor.DisplayTutorials.GOLD;
import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.DATA;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.TEXT;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

/** 显示器手调课。无头环境只提供字体，输入和颜色都留在临时图中。
 *  Headless monitor lessons. Only a font is required to edit the temporary text and color. */
class TutorialDisplayPanelTest {
    private static final Box SMALL = new TutorialUi.Layout(320, 240).canvas();

    @BeforeAll
    static void bootstrap() throws Exception {
        EditPanelUploadRoundTripTest.bootstrapHeadlessGui();
    }

    private static Pt center(Box b) {
        return new Pt(b.x() + b.w() / 2f, b.y() + b.h() / 2f);
    }

    private static void click(TutorialDisplayPanel panel, TutorialLesson lesson, Box b) {
        var p = center(b);
        assertTrue(panel.view.has(p.x(), p.y()), b::toString);
        panel.click(p.x(), p.y(), 0, lesson);
        panel.release(p.x(), p.y(), 0, lesson);
    }

    private static TutorialDisplayPanel open(TutorialLesson lesson) {
        var panel = new TutorialDisplayPanel(null, NodeType.BY_ID.get(lesson.course().target()));
        panel.layout(new Box(SMALL.x(), SMALL.y(), SMALL.w(), new TutorialMonitorPreview().layout(SMALL)));
        assertTrue(panel.sync(lesson).isIsolatedPreview());
        assertEquals(PANEL_OPEN, lesson.phase());
        assertEquals(center(panel.arrow()), panel.attention());
        click(panel, lesson, panel.arrow());
        assertEquals(PANEL_DEMO, lesson.phase());
        assertEquals(1, lesson.panelSteps());
        assertEquals(center(panel.control()), panel.attention());
        assertTrue(panel.view.has(panel.control().x(), panel.control().y()));
        assertTrue(panel.control().right() <= panel.view.right());
        assertTrue(panel.control().bottom() <= panel.view.bottom());
        assertInstanceOf(SpectatorEditState.class, panel.editState());
        assertNull(panel.editState().colorButton);
        return panel;
    }

    private static TutorialDisplayPanel practice(TutorialLesson lesson) {
        var panel = open(lesson);
        lesson.skipDemo();
        panel.sync(lesson);
        lesson.advance();
        assertEquals(PANEL_INVITE, lesson.phase());
        lesson.practice();
        panel.sync(lesson);
        assertEquals(PANEL_START, lesson.phase());
        click(panel, lesson, panel.arrow());
        assertEquals(PANEL_PRACTICE, lesson.phase());
        assertEquals("", panel.node.displayText);
        assertEquals(0, panel.node.textColor);
        return panel;
    }

    @Test
    void textAppearsOneLetterAtATimeAndReplaysFromEmpty() {
        var lesson = new TutorialLesson(TutorialRegistry.builtIn(TEXT));
        var panel = open(lesson);
        var field = panel.editState().fields.getFirst();
        assertEquals("", field.getValue());
        for (var stage : List.of("R", "RP", "RPM", "RPM")) {
            lesson.tick(TutorialLesson.DEMO_MS / 4);
            panel.sync(lesson);
            panel.typed('x', lesson);
            assertEquals(stage, panel.node.displayText);
            assertEquals(stage, field.getValue());
            assertFalse(field.isFocused());
        }
        assertEquals(PANEL_RESULT, lesson.phase());
        lesson.replay();
        panel.sync(lesson);
        assertEquals("", field.getValue());
        lesson.skipDemo();
        panel.sync(lesson);
        assertEquals("RPM", field.getValue());
    }

    @Test
    void blankLabelsRetryAndCustomLabelsSurviveResizeAndConfirmation() {
        var lesson = new TutorialLesson(TutorialRegistry.builtIn(TEXT));
        var panel = practice(lesson);
        var field = panel.editState().fields.getFirst();
        assertTrue(field.isFocused());
        assertTrue(panel.key(GLFW_KEY_ENTER, 0, lesson));
        assertEquals(TutorialMotion.RETRY, lesson.motion());
        panel.typed(' ', lesson);
        assertTrue(panel.key(GLFW_KEY_KP_ENTER, 0, lesson));
        assertEquals(PANEL_PRACTICE, lesson.phase());
        assertEquals(TutorialMotion.RETRY, lesson.motion());
        assertTrue(field.isFocused());
        field.deleteChars(-1);
        for (char ch : "转速 2".toCharArray()) panel.typed(ch, lesson);
        assertEquals("转速 2", panel.node.displayText);
        panel.layout(new Box(12, 21, 420, 240));
        click(panel, lesson, new Box(13, 22, 2, 2));
        assertFalse(field.isFocused());
        panel.typed('x', lesson);
        assertFalse(panel.key(GLFW_KEY_ENTER, 0, lesson));
        assertEquals(PANEL_PRACTICE, lesson.phase());
        click(panel, lesson, panel.control());
        assertTrue(field.isFocused());
        assertEquals(field.getValue(), panel.node.displayText);
        assertTrue(panel.key(GLFW_KEY_KP_ENTER, 0, lesson));
        assertEquals(PANEL_PASSED, lesson.phase());
        assertEquals(TutorialMotion.CORRECT, lesson.motion());
        assertFalse(field.isFocused());
        panel.typed('x', lesson);
        assertEquals("转速 2", panel.node.displayText);
        lesson.advance();
        assertEquals("转速 2", lesson.label());
    }

    @Test
    void aLongLabelScrollsWithoutTruncatingTheDraftOrLosingTheClickOffset() {
        var lesson = new TutorialLesson(TutorialRegistry.builtIn(TEXT));
        var panel = practice(lesson);
        String label = "0123456789".repeat(5) + " RPM";
        for (char ch : label.toCharArray()) panel.typed(ch, lesson);
        String visible = panel.editState().fields.getFirst().getValue();
        assertTrue(visible.length() < label.length() && !visible.isEmpty());
        assertTrue(label.endsWith(visible));
        assertEquals(label, panel.node.displayText);
        var b = panel.control();
        click(panel, lesson, new Box(b.x(), b.y(), 2, 2));
        panel.typed('!', lesson);
        assertTrue(panel.key(GLFW_KEY_ENTER, 0, lesson));
        assertEquals(PANEL_PASSED, lesson.phase());
        assertEquals(label.substring(0, label.length() - visible.length()) + "!" + visible, lesson.label());
    }

    @Test
    void dataDemoOpensThePaletteBeforeSelectingGold() {
        var lesson = new TutorialLesson(TutorialRegistry.builtIn(DATA));
        var panel = open(lesson);
        assertEquals(0, panel.node.textColor);
        lesson.tick(TutorialLesson.DEMO_MS / 2);
        panel.sync(lesson);
        assertEquals(center(panel.choice(1)), panel.attention());
        click(panel, lesson, panel.choice(2));
        assertEquals(0, panel.node.textColor);
        lesson.tick(TutorialLesson.DEMO_MS / 4);
        panel.sync(lesson);
        assertEquals(GOLD, panel.node.textColor);
        assertEquals(center(panel.control()), panel.attention());
        lesson.tick(TutorialLesson.DEMO_MS);
        panel.sync(lesson);
        lesson.replay();
        panel.sync(lesson);
        assertEquals(0, panel.node.textColor);
        lesson.skipDemo();
        panel.sync(lesson);
        assertEquals(GOLD, panel.node.textColor);
    }

    @Test
    void colorsRequireOpeningTheSwatchAndReleasingOnTheSameChoice() {
        var lesson = new TutorialLesson(TutorialRegistry.builtIn(DATA));
        var panel = practice(lesson);
        for (int wrong : new int[]{0, 2}) {
            int previous = panel.node.textColor;
            click(panel, lesson, panel.choice(1));
            assertEquals(previous, panel.node.textColor);
            click(panel, lesson, panel.control());
            var target = center(panel.choice(1));
            panel.click(target.x(), target.y(), 0, lesson);
            assertTrue(panel.dragging());
            panel.release(target.x(), panel.view.bottom() + 10, 0, lesson);
            assertFalse(panel.dragging());
            assertEquals(previous, panel.node.textColor);
            click(panel, lesson, panel.choice(wrong));
            assertEquals(PANEL_PRACTICE, lesson.phase());
            assertEquals(TutorialMotion.RETRY, lesson.motion());
            assertNotEquals(previous, panel.node.textColor);
            assertNotEquals(GOLD, panel.node.textColor);
            assertEquals(center(panel.control()), panel.attention());
        }
        // 放大和平移后，全部选项仍位于小屏上方。 / Zooming and panning must keep choices above the monitor.
        panel.zoom(90, 75, 10, false);
        panel.click(1, 22, 0, lesson);
        panel.drag(1, 22, 0, 500, 500);
        panel.release(1, 22, 0, lesson);
        click(panel, lesson, panel.control());
        for (int i = 0; i < 3; i++) {
            var b = panel.choice(i);
            assertTrue(panel.view.has(b.x(), b.y()));
            assertTrue(b.bottom() <= panel.view.bottom() && b.right() <= panel.view.right());
            assertTrue(b.y() > panel.control().bottom());
        }
        var gold = center(panel.choice(1));
        panel.click(gold.x(), gold.y(), 0, lesson);
        panel.cancel();
        panel.release(gold.x(), gold.y(), 0, lesson);
        assertEquals(PANEL_PRACTICE, lesson.phase());
        click(panel, lesson, panel.control());
        click(panel, lesson, panel.choice(1));
        assertEquals(PANEL_PASSED, lesson.phase());
        assertEquals(TutorialMotion.CORRECT, lesson.motion());
        assertEquals(GOLD, panel.node.textColor);
    }

    @Test
    void skippingADraftOpensTheFinishedExampleInASeparateGraph() {
        for (var type : List.of(TEXT, DATA)) {
            var course = TutorialRegistry.builtIn(type);
            var lesson = new TutorialLesson(course);
            var canvas = new TutorialCanvas(null, course);
            canvas.layout(SMALL.x(), SMALL.y(), SMALL.w(), SMALL.h());
            lesson.advance();
            lesson.skipDemo();
            lesson.advance();
            lesson.practice();
            lesson.expandPanel();
            var draft = canvas.preview(lesson);
            if (type == TEXT) canvas.panelTyped('X', lesson);
            lesson.skipPanel();
            var example = canvas.preview(lesson);
            assertNotSame(draft, example);
            assertTrue(example.isIsolatedPreview());
            var node = example.nodes.stream().filter(n -> n.type == type).findFirst().orElseThrow();
            if (type == TEXT) {
                assertEquals("X", draft.nodes.getFirst().displayText);
                assertEquals("RPM", node.displayText);
            } else {
                assertEquals(0, draft.nodes.getFirst().textColor);
                assertEquals(GOLD, node.textColor);
            }
        }
    }
}
