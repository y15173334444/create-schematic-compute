package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.EditorTheme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;

/** 教程的布局与命中共用逻辑像素。 / Tutorial layout and hit testing use the same GUI coordinates. */
final class TutorialUi {
    static final String PREFIX = "gui.create_schematic_compute.tutorial.";
    static String text(String key, Object... args) { return I18n.get(PREFIX + key, args); }

    record Box(int x, int y, int w, int h) {
        int right() { return x + w; }
        int bottom() { return y + h; }
        boolean has(double mx, double my) { return mx >= x && mx < right() && my >= y && my < bottom(); }

        void button(GuiGraphics g, Font f, String title, int mx, int my, boolean primary) {
            var t = EditorTheme.get();
            boolean hover = has(mx, my);
            g.fill(x, y, right(), bottom(), opaque(hover ? t.hover() : t.panelHeader()));
            g.renderOutline(x, y, w, h, hover || primary ? t.accentBright() : t.panelBorder());
            String label = f.plainSubstrByWidth(title, w - 4);
            g.drawString(f, label, x + (w - f.width(label)) / 2, y + (h - f.lineHeight) / 2 + 1,
                primary || hover ? t.textBright() : t.text(), false);
        }
    }

    record Layout(int width, int height) {
        int left() { return width - side(); }
        // 大窗口保留头肩近景，超宽窗口避免右栏挤占画布。对白和按钮至少留 117 像素。
        // Widen the portrait on tall screens, cap it on ultrawide ones and reserve room for text and actions.
        int side() { return Math.clamp(width / 3, 136, Math.clamp(height / 2, 268, 480)); }
        int split() {
            int preferred = Math.max(height / 2, 21 + side() * 3 / 4);
            return Math.max(60, Math.min(preferred, height - 117));
        }
        int actions() { return height - 24; }
        Box canvas() { return new Box(0, 21, left(), actions() - 21); }
        Box caption() { return new Box(6, actions(), left() - 12, height - actions()); }
        Box close() { return new Box(width - 19, 3, 16, 15); }
        Box log() { return new Box(width - 75, 3, 53, 15); }
        Box stage() { return new Box(0, 0, width, height - 43); }
        Box portrait() { return new Box(left() + 1, 21, side() - 1, split() - 21); }
        Box speech() { return new Box(left() + 1, split(), side() - 1, actions() - split()); }
        // 仅在对白区放大后仍有足够行宽和高度时使用双倍像素字。
        // Use double-size pixel text only when both line width and height permit it.
        int speechScale() { return speech().w() >= 300 && speech().h() >= 200 ? 2 : 1; }
        Box first() { return new Box(left() + 5, actions(), (side() - 14) / 2, 18); }
        Box last() { return new Box(first().right() + 4, actions(), width - first().right() - 9, 18); }
    }

    static int opaque(int color) { return color | 0xff000000; }

    static void backdrop(GuiGraphics g, Box rect) {
        var t = EditorTheme.get();
        g.fillGradient(rect.x, rect.y, rect.right(), rect.bottom(), opaque(t.panelHeader()), opaque(t.windowBg()));
        // 稀疏星点不随帧闪烁。 / Stable star field behind the model.
        for (int i = 0; i < rect.w * rect.h / 500; i++) {
            int x = rect.x + Math.floorMod(i * 457 + 91, rect.w);
            int y = rect.y + Math.floorMod(i * 199 + 17, rect.h);
            g.fill(x, y, x + 1, y + 1, 0x5088ccec);
        }
    }

    private TutorialUi() {}
}
