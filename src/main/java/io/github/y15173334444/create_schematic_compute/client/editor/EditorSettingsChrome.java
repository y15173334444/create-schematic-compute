package io.github.y15173334444.create_schematic_compute.client.editor;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/** 设置面板固定外壳；编辑器的配色预览不会降低导航的对比度。
 * Fixed settings chrome; editor palette previews cannot lower navigation contrast. */
final class EditorSettingsChrome {
    static final int BASE = 0xFF1F1E1A;
    static final int SURFACE = 0xFF2A2822;
    static final int ACTIVE = 0xFF4A3F28;
    static final int LINE = 0xFF6D5B38;
    static final int BRASS = 0xFFFFC35F;
    static final int GOLD = 0xFFE6C47C;
    static final int TEXT = 0xFFFFF2D8;
    static final int MUTED = 0xFFD0BF9D;

    private EditorSettingsChrome() {}

    static void blueprint(GuiGraphics g, int x, int y, int right, int bottom) {
        if (right <= x || bottom <= y) return;
        g.fillGradient(x, y, right, bottom, 0xFF332B1E, BASE);
        for (int gx = right - 1; gx >= x; gx -= 16) {
            g.fill(gx, y, gx + 1, bottom, (right - 1 - gx) % 64 == 0 ? 0x3389774C : 0x1C89774C);
        }
        for (int gy = y; gy < bottom; gy += 16) {
            g.fill(x, gy, right, gy + 1, (gy - y) % 64 == 0 ? 0x3389774C : 0x1C89774C);
        }
    }

    static void panel(GuiGraphics g, int x, int y, int w, int h, boolean active, boolean hover) {
        if (w <= 0 || h <= 0) return;
        g.fill(x, y, x + w, y + h, active ? ACTIVE : hover ? 0xFF3A3428 : SURFACE);
        g.renderOutline(x, y, w, h, active ? BRASS : hover ? GOLD : LINE);
        if (active && h > 4) g.fill(x, y + 2, x + 2, y + h - 2, BRASS);
    }

    static void label(GuiGraphics g, Font font, String text, int x, int y, int width, int color) {
        if (width <= 0) return;
        String fitted = font.width(text) <= width ? text
            : width >= font.width("…") ? font.plainSubstrByWidth(text, width - font.width("…")) + "…" : "";
        g.drawString(font, fitted, x, y, color, false);
    }
}
