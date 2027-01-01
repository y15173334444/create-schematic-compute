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
    void replayRebuildsTheScriptFromTheCurrentStep() {
        panel.layout(SMALL.canvas());
        assertEquals(PANEL_OPEN, lesson.phase());
        var node = panel.sync(lesson).nodes.getFirst();
        assertEquals("A+B", node.formula);
        lesson.expandPanel();
        assertEquals(3, lesson.panelSteps());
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
        assertEquals("float:gap", node.outputPinId(0));
        assertEquals(FormulaTutorial.SCRIPT, node.formula);
        lesson.tick(TutorialLesson.DEMO_MS);
        assertEquals(PANEL_RESULT, lesson.phase());
        lesson.replay();
        panel.sync(lesson);
        assertEquals("A+B", node.formula);
        lesson.skipDemo();
        panel.sync(lesson);
        assertEquals(FormulaTutorial.SCRIPT, node.formula);
        assertTrue(node.formulaIssues.isEmpty());
        assertEquals(2, node.inputs());
        assertEquals(1, node.outputs());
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

    private static void click(TutorialController controller, TutorialUi.Box b) {
        int x = b.x() + b.w() / 2, y = b.y() + b.h() / 2;
        assertTrue(controller.click(x, y, 0, SMALL.width(), SMALL.height()));
        assertTrue(controller.release(x, y, 0));
    }
}
