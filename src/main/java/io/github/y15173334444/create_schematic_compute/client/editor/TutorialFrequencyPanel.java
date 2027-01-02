package io.github.y15173334444.create_schematic_compute.client.editor;

import com.mojang.blaze3d.systems.RenderSystem;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.client.EditorTheme;
import io.github.y15173334444.create_schematic_compute.client.editor.TutorialUi.Box;
import io.github.y15173334444.create_schematic_compute.client.editor.WireGeometry.Pt;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.item.ItemStack;

import java.util.Arrays;

import static io.github.y15173334444.create_schematic_compute.client.editor.ScreenTransform.px;
import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialUi.opaque;
import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialUi.text;

/** 红石输入和输出共用原生频率槽。快捷栏只提供示例物品，不访问玩家背包。
 *  Both redstone lessons use the native frequency slots with a self-contained sample hotbar. */
final class TutorialFrequencyPanel extends TutorialPanelStage {
    private static final int CELLS = 9, CELL = 18, PITCH = 20, GAP = 6, HEIGHT = 37;
    private final GraphEditor.EditState preview = new GraphEditor.EditState();
    private final ItemStack[] samples = BasicTutorials.frequencyPair();
    private TutorialLesson.Phase phase;
    private int target, pressed = -1;

    TutorialFrequencyPanel(Screen screen, NodeTutorial course) {
        super(screen, course.nodes().stream().filter(n -> n.key().equals(course.target())).findFirst().orElseThrow());
    }

    @Override
    NodeGraph doSync(TutorialLesson lesson) {
        var next = lesson.phase();
        if (next != phase) {
            cancel();
            boolean open = next != PANEL_OPEN && next != PANEL_START;
            boolean refit = phase == null || expanded != open || next == PANEL_DEMO;
            phase = next;
            expanded = open;
            if (!expanded || phase == PANEL_PRACTICE) Arrays.fill(node.itemParams, ItemStack.EMPTY);
            else if (phase == PANEL_RESULT || phase == PANEL_INVITE) BasicTutorials.setFrequency(node);
            if (refit) fit();
        }
        target = Math.min(1, lesson.panelStep());
        // 从当前步和时钟还原开栏、选物品、落槽，连跳和同帧重播都不依赖上一帧。
        // Reconstruct both slots and the popup from playback time even after a skip or same-frame replay.
        if (phase == PANEL_DEMO) {
            double progress = lesson.demoProgress();
            preview.freqSlotSelected = progress >= .25 && progress < .75 ? target : -1;
            int filled = target + (progress >= .75 ? 1 : 0);
            for (int i = 0; i < 2; i++) node.itemParams[i] = i < filled ? samples[i] : ItemStack.EMPTY;
        }
        return graph;
    }

    @Override
    void fit() {
        int edit = expanded ? EditPanel.expandedEditHeight(node, null) : 0;
        int extra = expanded ? GAP + HEIGHT : 0;
        float scale = (view.h() - extra - 16f) / (NodeRenderer.nh(node) + edit);
        zoom = Math.clamp(Math.min(scale, (view.w() - 14f) / width()), .4f, 1.65f);
        x = view.x() + (view.w() - width() * zoom) / 2;
        y = view.y() + (view.h() - extra - (editTop() + edit) * zoom) / 2;
    }

    // 与 EditPanel.renderAt 共用频率行。快捷栏按屏幕像素绘制，最小画布也放得下九格。
    // Match the EditPanel frequency row. All nine GUI-sized hotbar cells fit the smallest canvas.
    Box slot(int index) {
        return box(4 + index * 24, EditAreaGeometry.freqRowY(editTop(), 0), 20, 20);
    }

    private Box hotbar() {
        int w = (CELLS - 1) * PITCH + CELL + 6;
        int center = px(x + width() * zoom / 2);
        int left = Math.clamp(center - w / 2, view.x(), Math.max(view.x(), view.right() - w));
        int bottom = px(y) + px((editTop() + EditPanel.expandedEditHeight(node, null)) * zoom);
        return new Box(left, bottom + GAP, w, HEIGHT);
    }

    Box choice(int index) {
        var bar = hotbar();
        return new Box(bar.x() + 3 + index * PITCH, bar.y() + 16, CELL, CELL);
    }

    private void keepVisible() {
        var first = expanded ? slot(0) : arrow();
        int right = expanded ? slot(1).right() : first.right();
        int bottom = expanded ? hotbar().bottom() : first.bottom();
        x += Math.max(view.x() + 3 - first.x(), Math.min(0, view.right() - 3 - right));
        y += Math.max(view.y() + 3 - first.y(), Math.min(0, view.bottom() - 3 - bottom));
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
        int selected = preview.freqSlotSelected;
        var b = !expanded ? arrow() : selected < 0 ? slot(target) : choice(selected);
        return new Pt(b.x() + b.w() / 2f, b.y() + b.h() / 2f);
    }

    @Override
    boolean pressControl(double mx, double my, TutorialLesson lesson) {
        if (lesson.phase() != PANEL_PRACTICE) return false;
        for (int i = 0; i < 2; i++) {
            if (slot(i).has(mx, my)) {
                preview.freqSlotSelected = preview.freqSlotSelected == i ? -1 : i;
                return true;
            }
        }
        if (preview.freqSlotSelected >= 0) {
            for (int i = 0; i < CELLS; i++) {
                if (choice(i).has(mx, my)) {
                    pressed = i;
                    return true;
                }
            }
            preview.freqSlotSelected = -1;
        }
        return false;
    }

    private ItemStack item(int index) {
        return index < samples.length ? samples[index] : ItemStack.EMPTY;
    }

    @Override
    void release(double mx, double my, int button, TutorialLesson lesson) {
        super.release(mx, my, button, lesson);
        if (button != 0 || pressed < 0) return;
        int index = pressed;
        pressed = -1;
        if (lesson.phase() != PANEL_PRACTICE || !choice(index).has(mx, my)) return;
        // 松手时复制一个示例物品，空格清槽。两槽可按任意顺序重选。
        // Copy one sample on release. Empty cells clear the slot. Either slot can be revised at any time.
        node.itemParams[preview.freqSlotSelected] = item(index).copy();
        preview.freqSlotSelected = -1;
        lesson.checkFrequency(node);
        sync(lesson);
    }

    @Override
    boolean dragging() { return pressed >= 0; }

    @Override
    void cancel() {
        super.cancel();
        preview.freqSlotSelected = pressed = -1;
    }

    @Override
    GraphEditor.EditState editState() { return preview; }

    @Override
    void highlight(GuiGraphics g) {
        if (phase != PANEL_DEMO && phase != PANEL_PRACTICE || preview.freqSlotSelected >= 0) return;
        var b = slot(target);
        g.renderOutline(b.x() - 2, b.y() - 2, b.w() + 4, b.h() + 4, NodeRenderer.CWD());
    }

    @Override
    void render(GuiGraphics g, TutorialLesson lesson, int mx, int my) {
        super.render(g, lesson, mx, my);
        if (preview.freqSlotSelected < 0) return;
        var font = Minecraft.getInstance().font;
        var theme = EditorTheme.get();
        var bar = hotbar();
        g.fill(bar.x(), bar.y(), bar.right(), bar.bottom(), opaque(theme.panelBg()));
        g.renderOutline(bar.x(), bar.y(), bar.w(), bar.h(), theme.panelBorder());
        var title = font.plainSubstrByWidth(text("frequency.hotbar"), bar.w() - 6);
        g.drawString(font, title, bar.x() + 3, bar.y() + 4, theme.textBright(), false);
        for (int i = 0; i < CELLS; i++) {
            var b = choice(i);
            boolean hover = phase == PANEL_PRACTICE && b.has(mx, my);
            g.fill(b.x(), b.y(), b.right(), b.bottom(), hover ? theme.hover() : NodeRenderer.PINS());
            g.renderOutline(b.x(), b.y(), CELL, CELL, hover ? theme.accentBright() : theme.border());
            if (pressed == i || preview.freqSlotSelected == i)
                g.renderOutline(b.x() - 1, b.y() - 1, CELL + 2, CELL + 2, NodeRenderer.CWD());
            if (!item(i).isEmpty()) {
                RenderSystem.depthMask(false);
                try {
                    g.renderItem(item(i), b.x() + 1, b.y() + 1);
                } finally {
                    RenderSystem.depthMask(true);
                }
            }
        }
    }
}
