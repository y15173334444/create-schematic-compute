package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.MultiLineEditBox;
import io.github.y15173334444.create_schematic_compute.client.editor.TutorialUi.Box;
import io.github.y15173334444.create_schematic_compute.client.editor.WireGeometry.Pt;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;

import static io.github.y15173334444.create_schematic_compute.client.editor.CommentTutorial.*;
import static io.github.y15173334444.create_schematic_compute.client.editor.NodeCommentRenderer.LINE_HEIGHT;
import static io.github.y15173334444.create_schematic_compute.client.editor.ScreenTransform.px;
import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;

/** 使用普通注释的多行框和右下角手柄。输入只写临时节点，不经过编辑器的同步回调。
 *  Use the native comment field and corner grip. Edits stay local to the preview node. */
final class TutorialCommentPanel extends TutorialPanelStage {
    private final float startW = node.commentWidth, startH = node.commentHeight;
    private TutorialLesson.Phase phase;
    private int step;
    private GraphEditor.EditState state;
    private MultiLineEditBox field;
    private long firstClick;
    private boolean selecting, resizing;
    private float beforeW, beforeH;

    TutorialCommentPanel(Screen screen) {
        super(screen, TARGET);
    }

    @Override
    NodeGraph doSync(TutorialLesson lesson) {
        var next = lesson.phase();
        int index = lesson.panelStep();
        if (phase != next || step != index) {
            cancel();
            var previous = phase;
            phase = next;
            step = index;
            expanded = phase == PANEL_PRACTICE && step == 0;
            state = null;
            field = null;
            node.commentScrollOff = 0;
            if (phase == PANEL_START && previous != PANEL_PRACTICE) {
                setNote("", 0);
                fit();
            } else if (phase == PANEL_RESULT || phase == PANEL_INVITE
                    || phase == INTRO && previous != PANEL_PASSED) {
                // 跳过练习看示例，完成练习则保留自己的文字和大小。
                // Skips show the example. A completed exercise keeps the learner's text and size.
                setNote(sample(), 1);
                fit();
            } else if ((phase == PANEL_DEMO && step == 0) || resizingStep()) fit();
        }
        if (phase == PANEL_DEMO) demonstrate(lesson.demoProgress());
        return graph;
    }

    private void setNote(String text, float progress) {
        node.displayText = text;
        node.commentWidth = startW + (WIDTH - startW) * progress;
        node.commentHeight = startH + (HEIGHT - startH) * progress;
    }

    private void demonstrate(double progress) {
        String text = sample();
        int split = text.indexOf('\n');
        expanded = step == 0 && progress >= .2 || step == 1 && progress < .85;
        if (step < 2) {
            int from = step == 0 ? 0 : split;
            int to = step == 0 ? split : text.length();
            double t = Math.clamp((progress - (step == 0 ? .3 : .05)) * 2, 0, 1);
            text = text.substring(0, from + (int) Math.round((to - from) * t));
        }
        float t = step == 2 ? Math.clamp((float) (progress - .15) / .7f, 0, 1) : 0;
        setNote(text, t * t * (3 - 2 * t));
        if (field != null && !field.getValue().equals(text)) field.setValue(text);
    }

    @Override
    GraphEditor.EditState editState() {
        if (state == null) {
            state = new GraphEditor.EditState();
            state.graph = graph;
            field = NodeEditStateFactory.createCommentField(Minecraft.getInstance(), node);
            state.fields.add(field);
            boolean writing = phase == PANEL_PRACTICE && step == 0;
            field.setEditable(writing);
            field.setFocused(writing);
            if (writing) field.setResponder(text -> node.displayText = text);
        }
        EditPanel.layoutCommentField(field, 0, NodeCommentRenderer.editTop(zoom, node.commentScrollOff), width(), node);
        field.getCaretLocalXY();
        return state;
    }

    @Override
    void fit() {
        // 为目标框和编辑横幅预留空间，拉伸过程不移动左上角。
        // Reserve the goal and editing banner up front so resizing leaves the origin fixed.
        zoom = Math.clamp(Math.min((view.w() - 24f) / WIDTH, (view.h() - 24f) / (HEIGHT + 20)), .4f, 1.65f);
        x = view.x() + (view.w() - WIDTH * zoom) / 2;
        y = view.y() + (view.h() - (HEIGHT - 20) * zoom) / 2;
    }

    Box target() { return box(0, 0, WIDTH, HEIGHT); }

    private boolean resizingStep() { return phase == PANEL_PRACTICE && step == 1; }

    private int height() { return Math.round(node.commentHeight); }

    private Box handle() {
        int size = GraphCommentOps.RESIZE_HIT;
        return box(width() - size, height() - size, size, size);
    }

    @Override
    Pt attention() {
        var b = resizingStep() || phase == PANEL_DEMO && step == 2 ? handle()
            : box(0, 0, width(), height());
        return new Pt(b.x() + b.w() / 2f, b.y() + b.h() / 2f);
    }

    @Override
    void highlight(GuiGraphics g) {
        int tint = NodeRenderer.CWD();
        if (resizingStep() || phase == PANEL_DEMO && step == 2) {
            var b = target();
            for (int x = b.x(); x < b.right(); x += 8) {
                int end = Math.min(x + 5, b.right());
                g.fill(x, b.y(), end, b.y() + 1, tint);
                g.fill(x, b.bottom() - 1, end, b.bottom(), tint);
            }
            for (int y = b.y(); y < b.bottom(); y += 8) {
                int end = Math.min(y + 5, b.bottom());
                g.fill(b.x(), y, b.x() + 1, end, tint);
                g.fill(b.right() - 1, y, b.right(), end, tint);
            }
            var h = handle();
            g.renderOutline(h.x(), h.y(), h.w(), h.h(), tint);
        } else if (phase == PANEL_START || phase == PANEL_DEMO && !expanded) {
            var b = box(6, 20, width() - 12, height() - 44);
            g.renderOutline(b.x(), b.y(), b.w(), b.h(), tint);
        }
    }

    @Override
    boolean pressControl(double mx, double my, TutorialLesson lesson) {
        if (resizingStep() && handle().has(mx, my)) {
            beforeW = node.commentWidth;
            beforeH = node.commentHeight;
            resizing = true;
            return true;
        }
        if (phase != PANEL_START && !(phase == PANEL_PRACTICE && step == 0)) return false;
        if (!box(0, 18, width(), height() - 18).has(mx, my) || handle().has(mx, my)) {
            firstClick = 0;
            return false;
        }
        long now = System.currentTimeMillis();
        if (firstClick != 0 && now - firstClick < GraphCommentOps.DOUBLE_CLICK_MS) {
            if (expanded) lesson.checkComment(node);
            else lesson.expandPanel();
            sync(lesson);
        } else {
            firstClick = now;
            if (expanded) {
                editState();
                selecting = field.mouseClicked((mx - px(x)) / zoom, (my - px(y)) / zoom, 0);
            }
        }
        return true;
    }

    @Override
    boolean dragging() { return resizing || selecting; }

    @Override
    void drag(double mx, double my, int button, double dx, double dy) {
        if (button == 0 && resizing) resize(mx, my);
        else if (button == 0 && selecting) {
            firstClick = 0;
            field.mouseDragged((mx - px(x)) / zoom, (my - px(y)) / zoom, button, dx / zoom, dy / zoom);
        } else super.drag(mx, my, button, dx, dy);
    }

    // 按画出的像素边界吸附，避免小窗口反算图坐标后差一像素。
    // Snap to the painted edges so rounding in a small viewport cannot miss the goal.
    private void resize(double mx, double my) {
        var goal = target();
        mx = Math.min(mx, view.right() - 1);
        my = Math.min(my, view.bottom() - 1);
        node.commentWidth = px((float) mx) == goal.right() ? WIDTH : Math.clamp((float) (mx - goal.x()) / zoom, 80, 8000);
        node.commentHeight = px((float) my) == goal.bottom() ? HEIGHT : Math.clamp((float) (my - goal.y()) / zoom, 40, 6000);
    }

    @Override
    void release(double mx, double my, int button, TutorialLesson lesson) {
        super.release(mx, my, button, lesson);
        if (button != 0) return;
        selecting = false;
        if (!resizing) return;
        resize(mx, my);
        resizing = false;
        lesson.checkComment(node);
        sync(lesson);
    }

    @Override
    void cancel() {
        super.cancel();
        firstClick = 0;
        selecting = false;
        if (resizing) {
            node.commentWidth = beforeW;
            node.commentHeight = beforeH;
            resizing = false;
        }
    }

    private boolean writing(TutorialLesson lesson) {
        sync(lesson);
        if (!expanded || phase != PANEL_PRACTICE) return false;
        firstClick = 0;
        editState();
        return true;
    }

    private void followCaret() {
        int line = (field.getCaretLocalXY()[1] - 4) / LINE_HEIGHT;
        int visible = Math.max(1, (height() - 24) / LINE_HEIGHT);
        node.commentScrollOff = Math.clamp(node.commentScrollOff, line - visible + 1, line);
    }

    @Override
    boolean key(int key, int mods, TutorialLesson lesson) {
        if (!writing(lesson)) return false;
        field.keyPressed(key, 0, mods);
        followCaret();
        return true;
    }

    @Override
    void typed(char ch, TutorialLesson lesson) {
        if (!writing(lesson)) return;
        field.charTyped(ch, 0);
        followCaret();
    }
}
