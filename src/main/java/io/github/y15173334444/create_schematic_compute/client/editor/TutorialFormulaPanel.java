package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.FormulaCompletion;
import io.github.y15173334444.create_schematic_compute.client.MultiLineEditBox;
import io.github.y15173334444.create_schematic_compute.client.editor.FormulaTutorial.Frame;
import io.github.y15173334444.create_schematic_compute.client.editor.TutorialUi.Box;
import io.github.y15173334444.create_schematic_compute.client.editor.WireGeometry.Pt;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;

import static io.github.y15173334444.create_schematic_compute.client.editor.EditAreaGeometry.SCRIPT_X;
import static io.github.y15173334444.create_schematic_compute.client.editor.ScreenTransform.px;
import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static org.lwjgl.glfw.GLFW.*;

/** 只编辑无接线的临时公式节点。复用真实脚本框，响应器仅刷新引脚和诊断。
 *  Edit an unwired, isolated Formula node. The native field only refreshes local pins and diagnostics. */
final class TutorialFormulaPanel extends TutorialPanelStage {
    private final String original = node.formula;
    private TutorialLesson.Phase phase;
    private Frame frame;
    private GraphEditor.EditState state;
    private MultiLineEditBox field;
    private boolean selecting;

    TutorialFormulaPanel(Screen screen) {
        super(screen, FormulaTutorial.TARGET);
    }

    @Override
    NodeGraph doSync(TutorialLesson lesson) {
        var next = lesson.phase();
        if (next == phase && phase != PANEL_DEMO) return graph;
        boolean opening = next != PANEL_OPEN && next != PANEL_START;
        boolean refit = phase == null || opening != expanded || next == PANEL_DEMO && phase == PANEL_RESULT;
        phase = next;
        expanded = opening;
        if (next != PANEL_DEMO) frame = null;
        if (!expanded) replace(original);
        else if (next == PANEL_DEMO) demonstrate(FormulaTutorial.demo(lesson.panelStep(), lesson.demoProgress()));
        else if (next == PANEL_RESULT || next == PANEL_INVITE) replace(FormulaTutorial.SCRIPT);
        else if (next == PANEL_PRACTICE) replace("");
        else if (field != null) {
            field.setEditable(false);
            field.setFocused(false);
            selecting = false;
        }
        if (refit) fit();
        return graph;
    }

    private void demonstrate(Frame next) {
        if (frame == next) return;
        frame = next;
        replace(next == Frame.DEFAULT ? original : FormulaTutorial.ASSIGN);
        if (next == Frame.DEFAULT || next == Frame.ASSIGNMENT) return;

        // 用真实输入框重建第二行。半句只在框内显示，完整声明才更新引脚和诊断。
        // Replay native completion in the field. Only commit a complete declaration to the preview pins.
        editState();
        field.setEditable(true);
        field.setFocused(true);
        field.setValue(FormulaTutorial.ASSIGN + "\n");
        field.charTyped('@', 0);
        if (next != Frame.AT) field.keyPressed(GLFW_KEY_TAB, 0, 0);
        if (next == Frame.PREFIX || next == Frame.FINISHED) {
            field.charTyped('g', 0);
            field.charTyped('a', 0);
        }
        if (next == Frame.FINISHED) {
            field.keyPressed(GLFW_KEY_TAB, 0, 0);
            FormulaTutorial.update(node, field.getValue());
            field.setFocused(false);
        }
        field.setEditable(false);
        revealCaret();
    }

    private void replace(String text) {
        if (node.formula.equals(text) && node.cachedScript != null) return;
        FormulaTutorial.update(node, text);
        state = null;
        field = null;
    }

    @Override
    void fit() {
        // 为演示终稿预留两行，切换脚本时保持标题和编辑框位置稳定。
        // Reserve room for the complete demo so changing lines does not recenter the camera.
        int edit = expanded ? EditPanel.expandedEditHeight(node, state) + 12 : 0;
        zoom = Math.clamp(Math.min((view.w() - 14f) / width(),
            (view.h() - 16f) / (NodeRenderer.nh(node) + edit)), .4f, 1.65f);
        x = view.x() + (view.w() - width() * zoom) / 2;
        y = view.y() + (view.h() - (editTop() + edit) * zoom) / 2;
        if (field != null && field.isFocused()) revealCaret();
    }

    private int scriptTop() {
        return EditAreaGeometry.rowY(editTop(), 1 + node.type.editableParamCount());
    }

    private Box scriptBox() {
        return box(SCRIPT_X, scriptTop(), EditAreaGeometry.scriptWidth(width()),
            field == null ? 18 : field.getContentHeight());
    }

    @Override
    Pt attention() {
        Box b = expanded ? scriptBox() : arrow();
        return new Pt(b.x() + b.w() / 2f, b.y() + b.h() / 2f);
    }

    /** 旁观端公式框跟随操作者的实时文本：内容漂移即重建输入框。 / The watch field follows the operator's live text; rebuild on drift. */
    @Override
    void applyExtras(CompoundTag draft) {
        if (field != null && !field.getValue().equals(node.formula)) {
            state = null;
            field = null;
        }
    }

    @Override
    GraphEditor.EditState editState() {
        if (state == null) {
            state = NodeEditStateFactory.createIdlePreview(graph, node);
            field = (MultiLineEditBox) state.fields.getFirst();
            field.setCompletionProvider(FormulaCompletion::candidates, node);
            if (phase == PANEL_PRACTICE) {
                field.setEditable(true);
                field.setFocused(true);
                field.setResponder(source -> {
                    FormulaTutorial.update(node, source);
                    field.setHasError(NodeEditStateFactory.hasErrors(node.formulaIssues));
                });
            }
            // 更新折行缓存后，首帧就能按实际内容高度绘制和命中。
            // Prime wrapping so the first frame and click have the measured content height.
            field.getCaretLocalXY();
        }
        return state;
    }

    @Override
    void highlight(GuiGraphics g) {
        if (phase != PANEL_DEMO && phase != PANEL_PRACTICE) return;
        var b = scriptBox();
        g.renderOutline(b.x() - 2, b.y() - 2, b.w() + 4, b.h() + 4, NodeRenderer.CWD());
        var popup = field.getSuggestPopup();
        if (!popup.isVisible()) return;
        var font = Minecraft.getInstance().font;
        int[] caret = field.getCaretLocalXY();
        int left = px(x) + px((SCRIPT_X + caret[0]) * zoom);
        int bottom = px(y) + px((scriptTop() + caret[1]) * zoom);
        popup.renderNearCaret(g, font, left, bottom - px((font.lineHeight + 2) * zoom), bottom,
            view.x(), view.y(), view.right(), view.bottom());
    }

    // 输入名增减会改变节点高度。换行、粘贴、缩放后仍然能看到光标。
    // Dynamic pin counts change the node height. Keep the caret visible while typing and pasting.
    private void revealCaret() {
        int[] caret = field.getCaretLocalXY();
        float bottom = px(y) + (scriptTop() + caret[1]) * zoom;
        if (bottom > view.bottom() - 6) y -= bottom - view.bottom() + 6;
        else if (bottom - 12 * zoom < view.y() + 6) y += view.y() + 6 - bottom + 12 * zoom;
        float left = px(x) + (SCRIPT_X + caret[0]) * zoom;
        if (left < view.x() + 6) x += view.x() + 6 - left;
        else if (left > view.right() - 6) x -= left - view.right() + 6;
    }

    @Override
    void zoom(double mx, double my, double amount, boolean pinch) {
        if (!pinch && phase == PANEL_PRACTICE && field != null && field.getSuggestPopup().contains(mx, my)) {
            if (amount > 0) field.getSuggestPopup().moveUp();
            else field.getSuggestPopup().moveDown();
            return;
        }
        super.zoom(mx, my, amount, pinch);
    }

    @Override
    boolean pressControl(double mx, double my, TutorialLesson lesson) {
        if (phase != PANEL_PRACTICE) return false;
        editState();
        String insert = field.getSuggestPopup().mouseClicked((int) mx, (int) my);
        if (insert != null) {
            field.replaceCurrentWordForPopup(insert);
            revealCaret();
            return true;
        }
        // 进入练习或缩放后，鼠标事件可能先于第一次绘制。 / A click can precede drawing after a resize.
        field.setX(SCRIPT_X);
        field.setY(scriptTop());
        field.setHeight(field.getContentHeight());
        selecting = field.mouseClicked((mx - px(x)) / zoom, (my - px(y)) / zoom, 0);
        if (!selecting) field.setFocused(false);
        return selecting;
    }

    @Override
    boolean dragging() { return selecting; }

    @Override
    void drag(double mx, double my, int button, double dx, double dy) {
        if (selecting && button == 0)
            field.mouseDragged((mx - px(x)) / zoom, (my - px(y)) / zoom, button, dx / zoom, dy / zoom);
        else super.drag(mx, my, button, dx, dy);
    }

    @Override
    void release(double mx, double my, int button, TutorialLesson lesson) {
        if (button == 0) selecting = false;
        super.release(mx, my, button, lesson);
    }

    @Override
    void cancel() {
        selecting = false;
        super.cancel();
    }

    void submit(TutorialLesson lesson) {
        sync(lesson);
        if (phase != PANEL_PRACTICE) return;
        if (field != null) field.getSuggestPopup().close();
        lesson.checkFormula(node);
        sync(lesson);
    }

    @Override
    boolean key(int key, int mods, TutorialLesson lesson) {
        sync(lesson);
        if (phase != PANEL_PRACTICE) return false;
        editState();
        if ((key == GLFW_KEY_ENTER || key == GLFW_KEY_KP_ENTER) && (mods & (GLFW_MOD_CONTROL | GLFW_MOD_SUPER)) != 0) {
            submit(lesson);
            return true;
        }
        if (!field.isFocused()) return false;
        if (key == GLFW_KEY_ESCAPE && !field.getSuggestPopup().isVisible()) return false;
        field.keyPressed(key, 0, mods);
        revealCaret();
        return true;
    }

    @Override
    void typed(char ch, TutorialLesson lesson) {
        sync(lesson);
        if (phase != PANEL_PRACTICE) return;
        editState();
        if (!field.isFocused()) return;
        field.charTyped(ch, 0);
        revealCaret();
    }
}
