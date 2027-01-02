package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.EditorTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;

import java.util.function.ToIntFunction;

/** 子图借用主图工具栏的位置。整条挡住画布，只有左边的主图按钮可以返回。
 *  The subgraph replaces the main toolbar. The strip shields the canvas, only the first crumb navigates. */
record EncapNavigation(int y, String back, int buttonWidth, int keyWidth, String owner, String count, int width) {
    static final int X = 4, HEIGHT = 18;

    static EncapNavigation forEditor(GraphEditor ed) {
        return layout(NodeRenderer.toolbarBtnY(ed.host.canvasHeight(), ed.renderer.toolbarAtBottom()),
            ed.sidebar.flyoutLeftEdge() - X - 2, I18n.get("gui.create_schematic_compute.encap_main"),
            I18n.get("node.create_schematic_compute.encapsulation"), ed.ownerNodeId(),
            ed.getGraph().nodes.size(), Minecraft.getInstance().font::width);
    }

    // 窄屏先收起快捷键提示和数量，优先保留返回箭头和封装编号。
    // Hide the key hint and count first. Keep the arrow and box ID on narrow canvases.
    static EncapNavigation layout(int y, int available, String main, String box, int id, int nodes,
                                  ToIntFunction<String> measure) {
        String back = "← " + main;
        int button = measure.applyAsInt(back) + 12;
        String owner = "›  " + box + " #" + id;
        String count = nodes + "/" + GraphEditor.MAX_NODES;
        if (button + measure.applyAsInt(owner) + 12 > available) owner = "›  #" + id;
        if (button + measure.applyAsInt(owner) + 12 > available) {
            back = "←";
            button = measure.applyAsInt(back) + 12;
        }
        int width = button + measure.applyAsInt(owner) + 12;
        if (width > available) return new EncapNavigation(y, back, button, 0, "", "", button);
        int full = width + measure.applyAsInt(count) + 4;
        boolean showCount = full <= available;
        int keyWidth = measure.applyAsInt("Esc") + 6;
        if (full + keyWidth + 4 > available) keyWidth = 0;
        int extra = keyWidth == 0 ? 0 : keyWidth + 4;
        return new EncapNavigation(y, back, button + extra, keyWidth, owner, showCount ? count : "",
            (showCount ? full : width) + extra);
    }

    boolean contains(double mx, double my) {
        return mx >= X && mx < X + width && my >= y && my < y + HEIGHT;
    }

    boolean overBack(double mx, double my) {
        return contains(mx, my) && mx < X + buttonWidth;
    }

    void render(GuiGraphics g, int mx, int my, boolean overLimit) {
        var theme = EditorTheme.get();
        var font = Minecraft.getInstance().font;
        boolean hot = overBack(mx, my);
        int baseline = y + (HEIGHT - font.lineHeight + 1) / 2;
        int split = X + buttonWidth;
        if (!owner.isEmpty()) {
            g.fill(split, y, X + width, y + HEIGHT, theme.panelBg());
            g.renderOutline(split - 1, y, width - buttonWidth + 1, HEIGHT, theme.panelBorder());
            g.drawString(font, owner, split + 5, baseline, overLimit ? theme.error() : theme.text(), false);
            if (!count.isEmpty()) g.drawString(font, count, X + width - 6 - font.width(count), baseline,
                overLimit ? theme.error() : theme.textMuted(), false);
        }
        g.fill(X, y, split, y + HEIGHT, hot ? theme.hover() : theme.panelHeader());
        g.renderOutline(X, y, buttonWidth, HEIGHT, hot ? theme.hoverOutline() : theme.sysBorder());
        g.drawString(font, back, X + 6, baseline, hot ? theme.textBright() : theme.catText(), false);
        if (keyWidth > 0) {
            int left = split - 4 - keyWidth;
            g.fill(left, y + 3, split - 4, y + HEIGHT - 3, theme.insetBg());
            g.drawString(font, "Esc", left + 3, baseline, theme.textMuted(), false);
        }
    }
}
