package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.client.EditorTheme;
import io.github.y15173334444.create_schematic_compute.client.editor.TutorialUi.Box;
import io.github.y15173334444.create_schematic_compute.client.editor.WireGeometry.Pt;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;

import java.util.List;

import static io.github.y15173334444.create_schematic_compute.client.editor.ScreenTransform.px;
import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialUi.opaque;
import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialUi.text;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_A;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_B;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_RIGHT_BUMPER;

/** 键盘和手柄共用的绑定练习。只接受屏幕按钮，原生编辑区始终不监听设备。
 *  Keyboard and gamepad binding practice. Only on-screen buttons can change the isolated node. */
final class TutorialBindingPanel extends TutorialPanelStage {
    private static final int TRAY_HEIGHT = 38, GAP = 6;
    private final GraphEditor.EditState preview = new GraphEditor.EditState();
    private final int initial;
    private final List<Integer> choices;
    private int target;
    private TutorialLesson.Phase phase;
    private boolean choosing;
    private int pressed = -1;

    TutorialBindingPanel(Screen screen, NodeTutorial course) {
        super(screen, course.nodes().stream().filter(n -> n.key().equals(course.target())).findFirst().orElseThrow());
        initial = (int) node.params[0];
        choices = choices(node.type);
    }

    // 校验和绘制共用同一排按键。手柄键按原生 A、B、RB 索引排列。
    // Validation and drawing use the same keys. Gamepad indices correspond to A, B and RB.
    private static List<Integer> choices(NodeType type) {
        if (type == NodeType.KEYBOARD) return List.of(EditPanel.K_A, EditPanel.K_D, EditPanel.K_F);
        if (type == NodeType.GAMEPAD_BUTTON)
            return List.of(GLFW_GAMEPAD_BUTTON_A, GLFW_GAMEPAD_BUTTON_B, GLFW_GAMEPAD_BUTTON_RIGHT_BUMPER);
        return List.of();
    }

    static boolean offers(NodeType type, float value) {
        for (int key : choices(type)) if (key == value) return true;
        return false;
    }

    @Override
    NodeGraph doSync(TutorialLesson lesson) {
        var next = lesson.phase();
        if (next != phase) {
            cancel();
            boolean open = next != PANEL_OPEN && next != PANEL_START;
            boolean refit = phase == null || open != expanded || next == PANEL_DEMO;
            phase = next;
            expanded = open;
            var panel = lesson.course().panel();
            target = (int) (next == PANEL_PRACTICE ? panel.goals().getFirst().value() : panel.demo().getFirst().value());
            if (!open || next == PANEL_PRACTICE) node.params[0] = initial;
            else if (next == PANEL_RESULT || next == PANEL_INVITE) node.params[0] = target;
            if (refit) fit();
        }
        // 从播放位置还原点框、选键、落值三段，跳帧和重播都不依赖上一次选择。
        // Reconstruct the click, choice and result directly from playback time, including on replay.
        if (phase == PANEL_DEMO) {
            double progress = lesson.demoProgress();
            choosing = progress >= .25 && progress < .75;
            node.params[0] = progress < .75 ? initial : target;
        }
        return graph;
    }

    @Override
    void fit() {
        int edit = expanded ? EditPanel.expandedEditHeight(node, null) : 0;
        int extra = expanded ? TRAY_HEIGHT + GAP : 0;
        float scale = (view.h() - extra - 16f) / (NodeRenderer.nh(node) + edit);
        zoom = Math.clamp(Math.min(scale, (view.w() - 14f) / width()), .4f, 1.65f);
        x = view.x() + (view.w() - width() * zoom) / 2;
        y = view.y() + (view.h() - extra - (editTop() + edit) * zoom) / 2;
    }

    // 与 EditPanel.renderAt 的绑定框共用编辑区原点，行距只加一次。
    // Use the native binding rectangle relative to the edit area, counting its top gap once.
    private Box localBinding() {
        return new Box(4, EditAreaGeometry.rowY(editTop(), 0), width() - 8, EditAreaGeometry.ROW_H);
    }

    Box binding() {
        var b = localBinding();
        return box(b.x(), b.y(), b.w(), b.h());
    }

    // 模拟键保留屏幕像素大小。拖动和缩放节点时，按键与绑定框始终留在画布内。
    // Keep simulated keys at GUI scale and the binding controls reachable when zooming or panning.
    private Box tray() {
        int w = Math.max(1, Math.min(view.w() - 8, width()));
        int center = px(x + width() * zoom / 2);
        int left = Math.clamp(center - w / 2, view.x(), Math.max(view.x(), view.right() - w));
        int bottom = px(y) + px((editTop() + EditPanel.expandedEditHeight(node, null)) * zoom);
        return new Box(left, bottom + GAP, w, TRAY_HEIGHT);
    }

    Box choice(int index) {
        var row = tray();
        int w = Math.max(1, (row.w() - 16) / choices.size());
        return new Box(row.x() + 4 + index * (w + 4), row.y() + 16, w, 18);
    }

    private void keepVisible() {
        if (!expanded) return;
        var b = binding();
        int cx = b.x() + b.w() / 2;
        int margin = Math.min(view.w() / 2, 24);
        x += Math.clamp(cx, view.x() + margin, view.right() - margin) - cx;
        y += Math.max(view.y() + 3 - b.y(), Math.min(0, view.bottom() - 3 - tray().bottom()));
    }

    @Override
    void zoom(double mx, double my, double amount, boolean pinch) {
        super.zoom(mx, my, amount, pinch);
        keepVisible();
    }

    @Override
    void drag(double mx, double my, int button, double dx, double dy) {
        super.drag(mx, my, button, dx, dy);
        keepVisible();
    }

    @Override
    Pt attention() {
        Box b = !expanded ? arrow() : choosing ? choice(choices.indexOf(target)) : binding();
        return new Pt(b.x() + b.w() / 2f, b.y() + b.h() / 2f);
    }

    @Override
    boolean pressControl(double mx, double my, TutorialLesson lesson) {
        if (lesson.phase() != PANEL_PRACTICE) return false;
        if (binding().has(mx, my)) {
            choosing = !choosing;
            return true;
        }
        if (choosing) {
            for (int i = 0; i < choices.size(); i++) {
                if (choice(i).has(mx, my)) {
                    pressed = i;
                    return true;
                }
            }
        }
        choosing = false;
        return false;
    }

    @Override
    void release(double mx, double my, int button, TutorialLesson lesson) {
        super.release(mx, my, button, lesson);
        if (button != 0 || pressed < 0) return;
        int index = pressed;
        pressed = -1;
        if (lesson.phase() != PANEL_PRACTICE || !choice(index).has(mx, my)) return;
        choosing = false;
        node.params[0] = choices.get(index);
        lesson.checkPanel(node.params[0]);
        sync(lesson);
    }

    @Override
    boolean dragging() { return pressed >= 0; }

    @Override
    void cancel() {
        super.cancel();
        choosing = false;
        pressed = -1;
    }

    private String label(int index) {
        return node.type == NodeType.KEYBOARD ? EditPanel.keyIndexToLabel(index) : EditPanel.gamepadButtonLabel(index);
    }

    @Override
    GraphEditor.EditState editState() { return preview; }

    @Override
    void highlight(GuiGraphics g) {
        if (phase != PANEL_DEMO && phase != PANEL_PRACTICE) return;
        var b = binding();
        if (!choosing) {
            g.renderOutline(b.x() - 2, b.y() - 2, b.w() + 4, b.h() + 4, NodeRenderer.CWD());
            return;
        }
        // 仅在选择时盖住原生提示，避免要求玩家按实体键。
        // Replace the prompt while choosing so it never asks for a physical key or gamepad.
        var pose = g.pose();
        pose.pushPose();
        try {
            pose.translate(px(x), px(y), 0);
            pose.scale(zoom, zoom, 1);
            localBinding().button(g, Minecraft.getInstance().font, text("binding.choose", label(target)), -1, -1, true);
        } finally {
            pose.popPose();
        }
    }

    @Override
    void render(GuiGraphics g, TutorialLesson lesson, int mx, int my) {
        super.render(g, lesson, mx, my);
        if (!expanded) return;
        var font = Minecraft.getInstance().font;
        var t = EditorTheme.get();
        var row = tray();
        g.fill(row.x(), row.y(), row.right(), row.bottom(), opaque(t.panelBg()));
        g.renderOutline(row.x(), row.y(), row.w(), row.h(), t.panelBorder());
        String hint = font.plainSubstrByWidth(text("binding.simulated"), Math.max(0, row.w() - 4));
        g.drawString(font, hint, row.x() + (row.w() - font.width(hint)) / 2, row.y() + 4, t.text(), false);
        boolean interactive = choosing && phase == PANEL_PRACTICE;
        for (int i = 0; i < choices.size(); i++) {
            var b = choice(i);
            boolean selected = choosing && choices.get(i) == target;
            b.button(g, font, label(choices.get(i)), interactive ? mx : -1, interactive ? my : -1, selected);
            if (pressed == i || selected)
                g.renderOutline(b.x() - 1, b.y() - 1, b.w() + 2, b.h() + 2, NodeRenderer.CWD());
        }
    }
}
