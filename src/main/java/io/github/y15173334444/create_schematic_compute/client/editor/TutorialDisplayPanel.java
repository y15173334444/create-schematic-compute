package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Node;
import io.github.y15173334444.create_schematic_compute.client.EditorTheme;
import io.github.y15173334444.create_schematic_compute.client.TextRuler;
import io.github.y15173334444.create_schematic_compute.client.editor.TutorialUi.Box;
import io.github.y15173334444.create_schematic_compute.client.editor.WireGeometry.Pt;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;

import static io.github.y15173334444.create_schematic_compute.client.editor.DisplayTutorials.GOLD;
import static io.github.y15173334444.create_schematic_compute.client.editor.DisplayTutorials.TEXT_SAMPLE;
import static io.github.y15173334444.create_schematic_compute.client.editor.ScreenTransform.px;
import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.DATA;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.TEXT;
import static org.lwjgl.glfw.GLFW.*;

/** 文本和数据的独立编辑区。只把输入框和三色色板接到本课的临时节点。
 *  Text and Data lessons. The native field and three swatches only edit the local preview node. */
final class TutorialDisplayPanel extends TutorialPanelStage {
    private static final int[] COLORS = {0xFF69BFFF, GOLD, 0xFFFF89AF};
    private static final int PALETTE_HEIGHT = 26;
    private TutorialLesson.Phase phase;
    private SpectatorEditState state, overflow;
    private EditBox field;
    private int firstVisible;
    private boolean choosing;
    private int pressed = -1;

    TutorialDisplayPanel(Screen screen, NodeType type) {
        super(screen, new Node(type.id, type.id, 0));
    }

    @Override
    NodeGraph doSync(TutorialLesson lesson) {
        var next = lesson.phase();
        if (next != phase) {
            cancel();
            boolean open = next != PANEL_OPEN && next != PANEL_START;
            boolean refit = phase == null || open != expanded || next == PANEL_DEMO;
            expanded = open;
            phase = next;
            if (!expanded || next == PANEL_PRACTICE) demonstrate(0);
            else if (next == PANEL_RESULT || next == PANEL_INVITE) demonstrate(1);
            if (field != null) {
                field.setEditable(next == PANEL_PRACTICE);
                field.setFocused(next == PANEL_PRACTICE);
            }
            if (refit) fit();
        }
        if (phase == PANEL_DEMO) demonstrate(lesson.demoProgress());
        return graph;
    }

    // 直接按进度还原，跳帧和重播都不用补发按键或点击。颜色 0 表示数据节点的默认绿色。
    // Recover directly from playback time, without synthesizing input events. Zero selects Data's default green.
    private void demonstrate(double progress) {
        if (node.type == DATA) {
            choosing = progress >= .25 && progress < .75;
            node.textColor = progress < .75 ? 0 : GOLD;
        } else {
            int length = Math.min(TEXT_SAMPLE.length(), (int) (progress * (TEXT_SAMPLE.length() + 1)));
            if (node.displayText.length() == length && TEXT_SAMPLE.startsWith(node.displayText)) return;
            node.displayText = TEXT_SAMPLE.substring(0, length);
            if (field != null) field.setValue(node.displayText);
        }
    }

    @Override
    GraphEditor.EditState editState() {
        if (state == null) {
            state = new SpectatorEditState(graph, node);
            if (node.type == TEXT) {
                field = state.fields.getFirst();
                field.setEditable(phase == PANEL_PRACTICE);
                field.setFocused(phase == PANEL_PRACTICE);
                field.setResponder(value -> node.displayText = value);
            }
        }
        return field == null ? state : visibleLabel();
    }

    // EditPanel 手绘整串文本。长标签只把光标附近的一段交给只读框绘制，原框保留完整输入。
    // EditPanel draws the entire field. For long labels paint a read-only slice and keep the full draft intact.
    private SpectatorEditState visibleLabel() {
        var font = Minecraft.getInstance().font;
        String value = field.getValue();
        int available = Math.max(1, width() - controlLeft(font, node.type) - 12);
        if (font.width(value) <= available) {
            firstVisible = 0;
            return state;
        }
        int cursor = field.getCursorPosition();
        int start = cursor - font.plainSubstrByWidth(value.substring(0, cursor), available, true).length();
        int lastStart = value.length() - font.plainSubstrByWidth(value, available, true).length();
        firstVisible = Math.clamp(Math.min(firstVisible, lastStart), start, cursor);
        String slice = font.plainSubstrByWidth(value.substring(firstVisible), available);
        if (overflow == null) overflow = new SpectatorEditState(graph, node);
        var preview = overflow.fields.getFirst();
        if (!slice.equals(preview.getValue())) preview.setValue(slice);
        preview.setCursorPosition(cursor - firstVisible);
        preview.setFocused(field.isFocused());
        return overflow;
    }

    @Override
    void fit() {
        int edit = expanded ? EditPanel.expandedEditHeight(node, null) : 0;
        int extra = expanded && node.type == DATA ? PALETTE_HEIGHT : 0;
        float scale = (view.h() - extra - 16f) / (NodeRenderer.nh(node) + edit);
        zoom = Math.clamp(Math.min(scale, (view.w() - 14f) / width()), .4f, 1.65f);
        x = view.x() + (view.w() - width() * zoom) / 2;
        y = view.y() + (view.h() - extra - (editTop() + edit) * zoom) / 2;
    }

    // 与 EditPanel 第一行共用本地化标签宽度。未加载语言资源时以参数名估算位置。
    // Follow EditPanel's first row. Fall back to the parameter name while language resources are unavailable.
    static int controlLeft(Font font, NodeType type) {
        String param = type == TEXT ? "text" : "color";
        String key = "param.create_schematic_compute." + param;
        String label = I18n.exists(key) ? I18n.get(key) : param;
        return 4 + font.width(label + ":") + 6;
    }

    Box control() {
        int left = controlLeft(Minecraft.getInstance().font, node.type);
        return box(left, EditAreaGeometry.rowY(editTop(), 0), node.type == TEXT ? width() - left - 4 : 16, 16);
    }

    // 色板使用屏幕像素。放大节点后仍可看到全部三个选项。
    // Size the palette in GUI pixels so all three swatches remain reachable after zooming.
    Box choice(int index) {
        int stride = Math.clamp((view.w() - 8) / COLORS.length, 6, 36);
        int w = stride * COLORS.length;
        int left = Math.clamp(px(x + width() * zoom / 2) - w / 2, view.x(), Math.max(view.x(), view.right() - w));
        int top = px(y) + px((editTop() + EditPanel.expandedEditHeight(node, null)) * zoom) + 5;
        return new Box(left + index * stride + 3, Math.min(top, view.bottom() - 20), stride - 6, 16);
    }

    private void keepVisible() {
        if (!expanded) return;
        var b = control();
        int margin = Math.min(20, view.w() / 2);
        int center = b.x() + b.w() / 2;
        x += Math.clamp(center, view.x() + margin, view.right() - margin) - center;
        int bottom = view.bottom() - (node.type == DATA ? PALETTE_HEIGHT : 4);
        y += Math.max(view.y() + 4 - b.y(), Math.min(0, bottom - b.bottom()));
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
        var b = !expanded ? arrow() : choosing ? choice(1) : control();
        return new Pt(b.x() + b.w() / 2f, b.y() + b.h() / 2f);
    }

    @Override
    boolean pressControl(double mx, double my, TutorialLesson lesson) {
        if (phase != PANEL_PRACTICE) return false;
        var b = control();
        boolean hit = b.has(mx, my);
        if (node.type == TEXT) {
            var visible = editState().fields.getFirst();
            field.setFocused(hit);
            if (hit) {
                // 原生面板手绘文字的起点距输入框左缘 4px。 / Match the native field's four-pixel text inset.
                float offset = (float) ((mx - b.x()) / zoom) - 4;
                int position = TextRuler.charIndexAt(Minecraft.getInstance().font, visible.getValue(), offset);
                field.moveCursorTo(firstVisible + position, false);
            }
            return hit;
        }
        if (hit) {
            choosing = !choosing;
            return true;
        }
        if (choosing) {
            for (int i = 0; i < COLORS.length; i++) {
                if (choice(i).has(mx, my)) {
                    pressed = i;
                    return true;
                }
            }
            choosing = false;
        }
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
        node.textColor = COLORS[index];
        lesson.checkDisplay(node);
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

    private boolean editing(TutorialLesson lesson) {
        if (node.type != TEXT || lesson.phase() != PANEL_PRACTICE) return false;
        sync(lesson);
        editState();
        return field.isFocused();
    }

    @Override
    boolean key(int key, int mods, TutorialLesson lesson) {
        if (!editing(lesson)) return false;
        if (key == GLFW_KEY_ENTER || key == GLFW_KEY_KP_ENTER) {
            lesson.checkDisplay(node);
            sync(lesson);
        } else field.keyPressed(key, 0, mods);
        return true;
    }

    @Override
    void typed(char ch, TutorialLesson lesson) {
        if (editing(lesson)) field.charTyped(ch, 0);
    }

    @Override
    void highlight(GuiGraphics g) {
        if (phase != PANEL_DEMO && phase != PANEL_PRACTICE) return;
        if (!choosing) {
            var b = control();
            g.renderOutline(b.x() - 2, b.y() - 2, b.w() + 4, b.h() + 4, NodeRenderer.CWD());
            return;
        }
        for (int i = 0; i < COLORS.length; i++) {
            var b = choice(i);
            g.fill(b.x(), b.y(), b.right(), b.bottom(), COLORS[i]);
            g.renderOutline(b.x(), b.y(), b.w(), b.h(), EditorTheme.get().panelBorder());
            if (pressed == i || phase == PANEL_DEMO && COLORS[i] == GOLD)
                g.renderOutline(b.x() - 2, b.y() - 2, b.w() + 4, b.h() + 4, NodeRenderer.CWD());
        }
    }
}
