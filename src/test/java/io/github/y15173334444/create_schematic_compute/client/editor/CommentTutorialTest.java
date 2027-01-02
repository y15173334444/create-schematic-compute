package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.MultiLineEditBox;
import io.github.y15173334444.create_schematic_compute.client.editor.TutorialUi.Box;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.DEMO_MS;
import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

/** 第 93 课。用原生多行框编辑临时注释，按画布坐标拖动右下角。
 *  Lesson 93. Edit a local comment in the native multiline field and drag its corner in screen space. */
class CommentTutorialTest {
    private static final Box SMALL = new TutorialUi.Layout(320, 240).canvas();
    private static final Box LARGE = new TutorialUi.Layout(854, 480).canvas();

    @BeforeAll
    static void bootstrap() throws Exception {
        EditPanelUploadRoundTripTest.bootstrapHeadlessGui();
    }

    private final TutorialLesson lesson = new TutorialLesson(CommentTutorial.COURSE);
    private final TutorialCommentPanel panel = new TutorialCommentPanel(null);

    private void assertNote(String text, int width, int height) {
        assertEquals(text, panel.node.displayText);
        assertEquals(width, panel.node.commentWidth);
        assertEquals(height, panel.node.commentHeight);
    }

    @Test
    void demoWritesTwoLinesThenResizesAndReplayStartsBlank() {
        panel.layout(SMALL);
        assertTrue(panel.sync(lesson).isIsolatedPreview());
        assertEquals(PANEL_OPEN, lesson.phase());
        assertNote("", 160, 100);
        lesson.advance();
        panel.sync(lesson);
        assertEquals(PANEL_DEMO, lesson.phase());
        assertEquals(3, lesson.panelSteps());
        lesson.tick(DEMO_MS);
        panel.sync(lesson);
        String first = panel.node.displayText.stripTrailing();
        assertFalse(first.isBlank());
        lesson.tick(DEMO_MS);
        panel.sync(lesson);
        String example = first + "\n256 RPM";
        assertNote(example, 160, 100);
        lesson.tick(DEMO_MS);
        panel.sync(lesson);
        assertEquals(PANEL_RESULT, lesson.phase());
        assertNote(example, 224, 144);

        lesson.replay();
        panel.sync(lesson);
        assertNote("", 160, 100);
        lesson.skipDemo();
        panel.sync(lesson);
        assertEquals(PANEL_RESULT, lesson.phase());
        assertNote(example, 224, 144);
    }

    @Test
    void skippingShowsTheCompletedExampleWithoutKeepingAnUnfinishedDraft() {
        var canvas = new TutorialCanvas(null, lesson.course());
        canvas.layout(SMALL.x(), SMALL.y(), SMALL.w(), SMALL.h());
        var graph = canvas.preview(lesson);
        assertTrue(graph.isIsolatedPreview());
        assertEquals(1, graph.nodes.size());
        assertTrue(graph.connections.isEmpty());
        var note = graph.nodes.getFirst();
        assertEquals(0, TutorialGraphs.visibleInputs(note));
        assertEquals(0, TutorialGraphs.visibleOutputs(note));

        lesson.advance();
        lesson.skipDemo();
        lesson.advance();
        lesson.practice();
        var body = canvas.attention(lesson, 0, 0, true);
        for (int i = 0; i < 2; i++) {
            assertTrue(canvas.click(body.x(), body.y(), 0, lesson));
            canvas.release(body.x(), body.y(), 0, lesson);
        }
        canvas.panelTyped('X', lesson);
        assertEquals("X", note.displayText);
        lesson.skipPanel();
        assertEquals(INTRO, lesson.phase());
        assertSame(graph, canvas.preview(lesson));
        assertEquals(CommentTutorial.sample(), note.displayText);
        assertEquals(224, note.commentWidth);
        assertEquals(144, note.commentHeight);
        assertFalse(canvas.panelKey(GLFW_KEY_ENTER, 0, lesson));
        for (var line : lesson.course().intro()) lesson.advance();
        assertTrue(lesson.atEnd());
        assertSame(graph, canvas.preview(lesson));
    }

    private void start(Box area) {
        panel.layout(area);
        lesson.advance();
        lesson.skipDemo();
        panel.sync(lesson);
        lesson.advance();
        assertEquals(PANEL_INVITE, lesson.phase());
        lesson.practice();
        panel.sync(lesson);
        assertEquals(PANEL_START, lesson.phase());
        assertNote("", 160, 100);
    }

    private void doubleClickBody() {
        var p = panel.attention();
        assertTrue(panel.view.has(p.x(), p.y()));
        var before = lesson.phase();
        for (int i = 0; i < 2; i++) {
            panel.click(p.x(), p.y(), 0, lesson);
            panel.release(p.x(), p.y(), 0, lesson);
            if (i == 0) assertEquals(before, lesson.phase());
        }
        panel.sync(lesson);
    }

    private void write(String text) {
        String draft = panel.node.displayText;
        doubleClickBody();
        assertEquals(PANEL_PRACTICE, lesson.phase());
        assertEquals(0, lesson.panelStep());
        var field = assertInstanceOf(MultiLineEditBox.class, panel.editState().fields.getFirst());
        assertTrue(field.isFocused());
        assertEquals(draft, field.getValue());
        if (!draft.isEmpty()) assertTrue(panel.key(GLFW_KEY_A, GLFW_MOD_CONTROL, lesson));
        for (char ch : text.toCharArray()) {
            if (ch == '\n') assertTrue(panel.key(GLFW_KEY_ENTER, 0, lesson));
            else panel.typed(ch, lesson);
        }
        assertEquals(text, field.getValue());
        assertEquals(text, panel.node.displayText);
        doubleClickBody();
    }

    @Test
    void retryKeepsTheDraftAndOnlyNonblankLinesCount() {
        start(LARGE);
        for (var draft : List.of("", "Pump", "Pump\n   ")) {
            write(draft);
            assertEquals(PANEL_START, lesson.phase());
            assertEquals(TutorialMotion.RETRY, lesson.motion());
            assertEquals(draft, panel.node.displayText);
        }
        write("水泵\n\n32 RPM");
        assertEquals(PANEL_PRACTICE, lesson.phase());
        assertEquals(1, lesson.panelStep());
        assertEquals(2, lesson.panelSteps());
    }

    @Test
    void visualWrappingDoesNotCreateASecondLogicalLine() {
        start(SMALL);
        doubleClickBody();
        var field = (MultiLineEditBox) panel.editState().fields.getFirst();
        String text = "Long unbroken line ".repeat(4);
        for (char c : text.toCharArray()) panel.typed(c, lesson);
        assertTrue(field.visualLinesForLogicalLine(0) > 1);
        doubleClickBody();
        assertEquals(PANEL_START, lesson.phase());
        assertEquals(text, panel.node.displayText);
        doubleClickBody();
        assertTrue(panel.key(GLFW_KEY_ENTER, 0, lesson));
        panel.typed('2', lesson);
        doubleClickBody();
        assertEquals(1, lesson.panelStep());
        assertEquals(text + "\n2", panel.node.displayText);
    }

    private void dragTo(int x, int y) {
        var p = panel.attention();
        var grip = panel.box(Math.round(panel.node.commentWidth) - 22, Math.round(panel.node.commentHeight) - 22, 22, 22);
        assertTrue(grip.has(p.x(), p.y()));
        assertTrue(panel.view.has(p.x(), p.y()));
        assertTrue(panel.view.has(x, y));
        panel.click(p.x(), p.y(), 0, lesson);
        assertTrue(panel.dragging());
        panel.drag(x, y, 0, x - p.x(), y - p.y());
        assertEquals(PANEL_PRACTICE, lesson.phase());
    }

    private void resizeTooLittle(int x, int y) {
        dragTo(x, y);
        panel.release(x, y, 0, lesson);
        panel.sync(lesson);
        assertEquals(PANEL_PRACTICE, lesson.phase());
        assertEquals(TutorialMotion.RETRY, lesson.motion());
    }

    @Test
    void resizeNeedsBothEdgesOnReleaseAndCancelRestoresThePreviousSize() {
        start(SMALL);
        write("Fan\n64 RPM");
        assertEquals(1, lesson.panelStep());
        var goal = panel.target();
        assertTrue(SMALL.has(goal.x(), goal.y()));
        assertTrue(SMALL.has(goal.right(), goal.bottom()));
        resizeTooLittle(goal.right() - 20, goal.bottom());
        resizeTooLittle(goal.right(), goal.bottom() - 20);

        float width = panel.node.commentWidth, height = panel.node.commentHeight;
        dragTo(goal.right(), goal.bottom());
        assertTrue(panel.node.commentHeight > height);
        panel.cancel();
        panel.release(goal.right(), goal.bottom(), 0, lesson);
        assertFalse(panel.dragging());
        assertEquals(width, panel.node.commentWidth);
        assertEquals(height, panel.node.commentHeight);
        assertEquals(PANEL_PRACTICE, lesson.phase());

        // 缩小视图后，按新的虚线框落点判定。 / After zooming out, aim for the transformed guide.
        panel.zoom(goal.x(), goal.y(), -1, false);
        var scaled = panel.target();
        assertTrue(scaled.w() < goal.w());
        dragTo(scaled.right(), scaled.bottom());
        panel.release(scaled.right(), scaled.bottom(), 0, lesson);
        panel.sync(lesson);
        assertEquals(PANEL_PASSED, lesson.phase());
        assertEquals(TutorialMotion.CORRECT, lesson.motion());
        assertNote("Fan\n64 RPM", 224, 144);
        lesson.advance();
        panel.sync(lesson);
        assertEquals(INTRO, lesson.phase());
        assertNote("Fan\n64 RPM", 224, 144);
    }
}
