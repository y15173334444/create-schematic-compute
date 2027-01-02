package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.MultiLineEditBox;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

/** 无头测试使用编辑器原生多行框。 / Exercise the native multiline field without a game window. */
class FormulaTutorialTest {
    private static final TutorialUi.Layout SMALL = new TutorialUi.Layout(320, 240);

    @BeforeAll
    static void bootstrap() throws Exception {
        EditPanelUploadRoundTripTest.bootstrapHeadlessGui();
    }

    private final TutorialLesson lesson = new TutorialLesson(FormulaTutorial.COURSE);
    private final TutorialFormulaPanel panel = new TutorialFormulaPanel(null);

    @Test
    void replayRebuildsTheScriptFromTheCurrentStep() throws Exception {
        panel.layout(SMALL.canvas());
        assertEquals(PANEL_OPEN, lesson.phase());
        var node = panel.sync(lesson).nodes.getFirst();
        assertEquals("A+B", node.formula);
        lesson.expandPanel();
        assertEquals(4, lesson.panelSteps());
        panel.sync(lesson);
        assertEquals("float:A", node.inputPinId(0));
        assertEquals("float:B", node.inputPinId(1));
        lesson.tick(TutorialLesson.DEMO_MS * 3 / 2);
        panel.sync(lesson);
        assertEquals("gap = goal - now", node.formula);
        assertEquals("float:goal", node.inputPinId(0));
        assertEquals("float:now", node.inputPinId(1));
        assertEquals("float:out0", node.outputPinId(0));
        lesson.tick(TutorialLesson.DEMO_MS);
        panel.sync(lesson);
        var field = (MultiLineEditBox) panel.editState().fields.getFirst();
        var popup = field.getSuggestPopup();
        assertEquals("gap = goal - now\n@", field.getValue());
        assertEquals("@output ", popup.getSelected().insertText());
        var graphics = ArSettingsGraphics.create();
        panel.highlight(graphics);
        assertTrue(graphics.labels.contains("@output"));
        assertFalse(panel.key(GLFW_KEY_TAB, 0, lesson));
        assertTrue(popup.isVisible());
        lesson.tick(TutorialLesson.DEMO_MS / 4);
        panel.sync(lesson);
        assertEquals("gap = goal - now\n@output ", field.getValue());
        assertFalse(popup.isVisible());
        lesson.tick(TutorialLesson.DEMO_MS / 2);
        panel.sync(lesson);
        assertEquals("gap = goal - now\n@output ga", field.getValue());
        assertEquals("gap", popup.getSelected().name());
        panel.highlight(graphics);
        assertTrue(graphics.labels.contains("gap"));
        assertTrue(node.formulaIssues.isEmpty());
        assertEquals("float:out0", node.outputPinId(0));
        lesson.tick(TutorialLesson.DEMO_MS / 2);
        panel.sync(lesson);
        assertFalse(popup.isVisible());
        assertEquals(FormulaTutorial.SCRIPT, field.getValue());
        assertEquals("float:gap", node.outputPinId(0));
        assertEquals(FormulaTutorial.SCRIPT, node.formula);
        lesson.tick(TutorialLesson.DEMO_MS);
        assertEquals(PANEL_RESULT, lesson.phase());
        lesson.replay();
        panel.sync(lesson);
        assertEquals("A+B", node.formula);
        lesson.tick(TutorialLesson.DEMO_MS * 3);
        panel.sync(lesson);
        field = (MultiLineEditBox) panel.editState().fields.getFirst();
        assertEquals("gap", field.getSuggestPopup().getSelected().name());
        lesson.skipDemo();
        panel.sync(lesson);
        field = (MultiLineEditBox) panel.editState().fields.getFirst();
        assertFalse(field.getSuggestPopup().isVisible());
        assertEquals(FormulaTutorial.SCRIPT, node.formula);
        assertTrue(node.formulaIssues.isEmpty());
        assertEquals(2, node.inputs());
        assertEquals(1, node.outputs());
    }

    @Test
    void popupFollowsWrappedCaretAndAcceptsTheClickedRowAtDifferentZooms() throws Exception {
        startWriting();
        var field = (MultiLineEditBox) panel.editState().fields.getFirst();
        var popup = field.getSuggestPopup();
        String prefix = "1 + ".repeat(12);
        for (var size : List.of(SMALL, new TutorialUi.Layout(854, 480), new TutorialUi.Layout(1280, 720))) {
            var view = size.canvas();
            panel.layout(view);
            panel.key(GLFW_KEY_A, GLFW_MOD_CONTROL, lesson);
            type(prefix + "si");
            var graphics = ArSettingsGraphics.create();
            panel.highlight(graphics);
            assertTrue(graphics.labels.contains("sinh"));
            assertTrue(view.has(popup.renderedX, popup.renderedY));
            assertTrue(view.has(popup.renderedX + popup.renderedW - 1, popup.renderedY + popup.renderedH - 1));
            int[] caret = field.getCaretLocalXY();
            int top = EditAreaGeometry.rowY(panel.editTop(), 1 + panel.node.type.editableParamCount());
            int bottom = ScreenTransform.px(panel.y) + ScreenTransform.px((top + caret[1]) * panel.zoom);
            assertTrue(popup.renderedY == bottom || popup.renderedY + popup.renderedH < bottom);
            int mx = popup.renderedX + 5, my = popup.renderedY + 2 + 14 + 7;
            panel.click(mx, my, 0, lesson);
            panel.release(mx, my, 0, lesson);
            assertFalse(panel.dragging());
            assertTrue(field.isFocused());
            assertFalse(popup.isVisible());
            assertEquals(prefix + "sinh(", panel.node.formula);
            assertEquals(panel.node.formula, panel.node.cachedScript.sourceFormula);
        }
    }

    @Test
    void wheelScrollsLongSuggestionsAndClickUsesTheVisibleOffset() throws Exception {
        startWriting();
        panel.layout(new TutorialUi.Box(0, 0, 160, 88));
        type("s");
        var field = (MultiLineEditBox) panel.editState().fields.getFirst();
        var popup = field.getSuggestPopup();
        var graphics = ArSettingsGraphics.create();
        panel.highlight(graphics);
        int count = popup.getCandidates().size();
        assertTrue(count > (popup.renderedH - 4) / 14);
        float zoom = panel.zoom;
        for (int i = 1; i < count; i++) {
            panel.zoom(popup.renderedX + 3, popup.renderedY + 4, -1, false);
            panel.highlight(graphics);
        }
        assertEquals(zoom, panel.zoom);
        assertEquals(count - 1, popup.getSelectedIndex());
        String last = popup.getSelected().insertText();
        panel.click(popup.renderedX + 5, popup.renderedY + popup.renderedH - 6, 0, lesson);
        assertEquals(last, field.getValue());
        assertFalse(popup.isVisible());
    }

    private void startWriting() {
        panel.layout(SMALL.canvas());
        lesson.advance();
        lesson.skipDemo();
        lesson.advance();
        assertEquals(PANEL_INVITE, lesson.phase());
        lesson.practice();
        panel.sync(lesson);
        var p = panel.attention();
        assertTrue(SMALL.canvas().has(p.x(), p.y()));
        panel.click(p.x(), p.y(), 0, lesson);
        panel.release(p.x(), p.y(), 0, lesson);
        assertTrue(lesson.writingFormula());
        assertEquals(1, lesson.panelSteps());
        assertEquals("", panel.node.formula);
    }

    private void type(String text) {
        for (char c : text.toCharArray()) {
            if (c == '\n') assertTrue(panel.key(GLFW_KEY_ENTER, 0, lesson));
            else panel.typed(c, lesson);
        }
    }

    @Test
    void realFieldSupportsEditingDiagnosticsAndResubmission() {
        startWriting();
        type("gap = now - goal\n@output gap");
        var field = (MultiLineEditBox) panel.editState().fields.getFirst();
        assertEquals("float:now", panel.node.inputPinId(0));
        assertTrue(panel.key(GLFW_KEY_ENTER, GLFW_MOD_CONTROL, lesson));
        assertEquals(TutorialMotion.RETRY, lesson.motion());
        assertTrue(lesson.lineKey().endsWith(".subtract"));
        assertEquals("gap = now - goal\n@output gap", field.getValue());
        assertTrue(panel.key(GLFW_KEY_A, GLFW_MOD_CONTROL, lesson));
        assertTrue(panel.key(GLFW_KEY_BACKSPACE, 0, lesson));
        assertEquals(0, panel.node.dynamicInputCount);
        assertEquals("float:out0", panel.node.outputPinId(0));
        type("gap＝（goal－now）\n@output gap");
        assertEquals("gap=(goal-now)\n@output gap", field.getValue());
        assertEquals(field.getValue(), panel.node.cachedScript.sourceFormula);
        assertEquals("float:goal", panel.node.inputPinId(0));
        assertEquals("float:gap", panel.node.outputPinId(0));
        assertTrue(panel.key(GLFW_KEY_KP_ENTER, GLFW_MOD_SUPER, lesson));
        assertEquals(PANEL_PASSED, lesson.phase());
        assertEquals(TutorialMotion.CORRECT, lesson.motion());
        assertFalse(field.isFocused());
        lesson.advance();
        assertEquals(INTRO, lesson.phase());
    }

    @Test
    void errorsAreSpecificAndFormattingDoesNotMatter() {
        var cases = List.of(
            List.of("", "blank"),
            List.of("gap = (goal-now\n@output gap", "syntax"),
            List.of("result = goal - now\n@output result", "assignment"),
            List.of("gap = goal-now", "output_name"),
            List.of("gap=goal-now\n@output goal", "output_name"),
            List.of("gap=goal-now\n@output gap\n@output gap", "output_name"),
            List.of("gap = A-B\n@output gap", "input_names"),
            List.of("gap = goal+now\n@output gap", "subtract"),
            List.of("gap = now-goal\n@output gap", "subtract"),
            List.of("gap = 5\n@output gap", "input_names"),
            List.of("gap=goal-now\ngap=0\n@output gap", "assignment"));
        for (var sample : cases) {
            FormulaTutorial.update(panel.node, sample.getFirst());
            assertEquals(TutorialUi.PREFIX + "line.formula." + sample.getLast(),
                FormulaTutorial.problem(panel.node), sample::getFirst);
        }
        for (String valid : List.of(FormulaTutorial.SCRIPT, "gap=goal-now\n@output gap",
                "-- target\n gap = (goal - now)\n\n@output gap", "@output gap\ngap=goal-now")) {
            FormulaTutorial.update(panel.node, valid);
            assertNull(FormulaTutorial.problem(panel.node), valid);
        }
    }

    @Test
    void focusSelectionAndResizeDoNotLoseText() {
        startWriting();
        type("draft");
        var field = (MultiLineEditBox) panel.editState().fields.getFirst();
        for (var size : List.of(SMALL, new TutorialUi.Layout(854, 480), new TutorialUi.Layout(1280, 720))) {
            panel.layout(size.canvas());
            var p = panel.attention();
            assertTrue(size.canvas().has(p.x(), p.y()));
            panel.click(p.x(), p.y(), 0, lesson);
            assertTrue(panel.dragging());
            // 以脚本框左缘为终点，拖过整段文本。 / Drag to the left edge across all five glyphs.
            double left = ScreenTransform.px(panel.x) + field.getX() * panel.zoom;
            panel.drag(left, p.y(), 0, left - p.x(), 0);
            panel.release(p.x(), p.y(), 0, lesson);
            assertFalse(panel.dragging());
            assertEquals("draft", field.getValue());
            assertEquals("draft", field.getHighlighted());
            panel.typed('d', lesson);
            assertEquals("d", field.getValue());
            type("raft");
            panel.click(size.canvas().x() + 1, size.canvas().y() + 1, 0, lesson);
            panel.release(1, 1, 0, lesson);
            assertFalse(field.isFocused());
            panel.typed('@', lesson);
            assertEquals("draft", field.getValue());
        }
    }

    @Test
    void skippingAnInvalidDraftUsesAnIndependentFinishedExample() {
        var canvas = new TutorialCanvas(null, FormulaTutorial.COURSE);
        var area = SMALL.canvas();
        canvas.layout(area.x(), area.y(), area.w(), area.h());
        lesson.advance();
        lesson.skipDemo();
        lesson.advance();
        lesson.practice();
        lesson.expandPanel();
        var draft = canvas.preview(lesson);
        assertTrue(draft.isIsolatedPreview());
        assertTrue(canvas.panelKey(GLFW_KEY_SPACE, 0, lesson));
        for (char c : "bad = (".toCharArray()) canvas.panelTyped(c, lesson);
        canvas.submitFormula(lesson);
        assertEquals(TutorialUi.PREFIX + "line.formula.syntax", lesson.lineKey());
        lesson.skipPanel();
        var example = canvas.preview(lesson);
        assertNotSame(draft, example);
        assertEquals("bad = (", draft.nodes.getFirst().formula);
        assertEquals(FormulaTutorial.SCRIPT, example.nodes.stream()
            .filter(n -> n.type == NodeType.FORMULA).findFirst().orElseThrow().formula);
        assertTrue(example.connections.isEmpty());
        assertEquals(INTRO, lesson.phase());
    }

    @Test
    void checkButtonAcceptsOnlyTheLocalDraftAndHistoryFreezesInput() {
        var controller = new TutorialController(null);
        controller.open(false, TutorialRegistry.builtIn(NodeType.FORMULA));
        var current = controller.lesson();
        current.advance();
        current.skipDemo();
        current.advance();
        current.practice();
        panel.layout(SMALL.canvas());
        panel.sync(current);
        var arrow = panel.arrow();
        click(controller, arrow);
        assertTrue(current.writingFormula());
        for (char c : "gap = goal - now".toCharArray()) assertTrue(controller.typed(c));
        click(controller, SMALL.first());
        assertTrue(current.lineKey().endsWith(".output_name"));
        click(controller, SMALL.log());
        assertTrue(controller.typed('x'));
        assertTrue(controller.key(GLFW_KEY_ENTER, GLFW_MOD_CONTROL));
        assertTrue(controller.keyUp(GLFW_KEY_ENTER));
        assertTrue(current.writingFormula());
        click(controller, SMALL.log());
        assertTrue(controller.key(GLFW_KEY_ENTER, 0));
        assertTrue(controller.keyUp(GLFW_KEY_ENTER));
        for (char c : "@output gap".toCharArray()) assertTrue(controller.typed(c));
        click(controller, SMALL.first());
        assertEquals(PANEL_PASSED, current.phase());
        assertTrue(controller.key(GLFW_KEY_ESCAPE, 0));
        assertFalse(controller.active());
    }

    @Test
    void tabCompletesTheOutputDirectiveAndTheAssignedName() {
        startWriting();
        var field = (MultiLineEditBox) panel.editState().fields.getFirst();
        var popup = field.getSuggestPopup();
        type("gap = goal - now\n@");
        assertTrue(popup.isVisible());
        assertEquals("@output", popup.getSelected().name());
        assertTrue(panel.key(GLFW_KEY_TAB, 0, lesson));
        assertFalse(popup.isVisible());
        assertEquals("gap = goal - now\n@output ", field.getValue());

        type("ga");
        assertTrue(popup.isVisible());
        assertEquals("gap", popup.getSelected().name());
        assertTrue(panel.key(GLFW_KEY_TAB, 0, lesson));
        assertFalse(popup.isVisible());
        assertEquals(FormulaTutorial.SCRIPT, field.getValue());
        assertEquals(FormulaTutorial.SCRIPT, panel.node.cachedScript.sourceFormula);
        assertEquals("float:gap", panel.node.outputPinId(0));
        assertTrue(panel.key(GLFW_KEY_ENTER, GLFW_MOD_CONTROL, lesson));
        assertEquals(PANEL_PASSED, lesson.phase());
    }

    @Test
    void arrowsSelectFunctionsWithoutMovingTheCaret() {
        startWriting();
        type("si");
        var field = (MultiLineEditBox) panel.editState().fields.getFirst();
        var popup = field.getSuggestPopup();
        assertTrue(popup.isVisible());
        assertEquals("sin", popup.getSelected().name());
        assertTrue(panel.key(GLFW_KEY_DOWN, 0, lesson));
        assertEquals("sinh", popup.getSelected().name());
        assertTrue(panel.key(GLFW_KEY_UP, 0, lesson));
        assertEquals("sin", popup.getSelected().name());
        assertTrue(panel.key(GLFW_KEY_DOWN, 0, lesson));
        assertEquals(2, field.getCursorPosition());
        assertEquals("si", field.getValue());
        assertTrue(panel.key(GLFW_KEY_TAB, 0, lesson));
        assertEquals("sinh(", panel.node.formula);
        assertFalse(popup.isVisible());
    }

    @Test
    void checkShortcutsValidateTheDraftWithoutAcceptingTheHighlightedName() {
        startWriting();
        var field = (MultiLineEditBox) panel.editState().fields.getFirst();
        var popup = field.getSuggestPopup();
        String draft = "gap = goal - now\n@output ga";
        for (int modifier : List.of(GLFW_MOD_CONTROL, GLFW_MOD_SUPER)) {
            assertTrue(panel.key(GLFW_KEY_A, GLFW_MOD_CONTROL, lesson));
            type(draft);
            assertTrue(popup.isVisible());
            assertEquals("gap", popup.getSelected().name());
            int cue = lesson.cue();
            assertTrue(panel.key(GLFW_KEY_ENTER, modifier, lesson));
            assertTrue(lesson.cue() > cue);
            assertEquals(TutorialMotion.RETRY, lesson.motion());
            assertTrue(lesson.writingFormula());
            assertFalse(popup.isVisible());
            assertEquals(draft, field.getValue());
            assertEquals(draft, panel.node.formula);
        }
    }

    @Test
    void escapeDismissesSuggestionsBeforeLeavingAndCapturesRepeatsUntilRelease() {
        var controller = new TutorialController(null);
        controller.open(false, TutorialRegistry.builtIn(NodeType.FORMULA));
        var current = controller.lesson();
        current.advance();
        current.skipDemo();
        current.advance();
        current.practice();
        panel.layout(SMALL.canvas());
        panel.sync(current);
        click(controller, panel.arrow());
        assertTrue(current.writingFormula());
        assertTrue(controller.typed('@'));

        assertTrue(controller.key(GLFW_KEY_ESCAPE, 0));
        assertTrue(controller.active());
        assertTrue(controller.key(GLFW_KEY_ESCAPE, 0));
        assertTrue(controller.active());
        assertTrue(controller.keyUp(GLFW_KEY_ESCAPE));

        assertTrue(controller.key(GLFW_KEY_ESCAPE, 0));
        assertFalse(controller.active());
        assertTrue(controller.key(GLFW_KEY_ESCAPE, 0));
        assertTrue(controller.keyUp(GLFW_KEY_ESCAPE));
        assertFalse(controller.key(GLFW_KEY_ESCAPE, 0));
    }

    private static void click(TutorialController controller, TutorialUi.Box b) {
        int x = b.x() + b.w() / 2, y = b.y() + b.h() / 2;
        assertTrue(controller.click(x, y, 0, SMALL.width(), SMALL.height()));
        assertTrue(controller.release(x, y, 0));
    }
}
