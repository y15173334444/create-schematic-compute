package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.SystemTheme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

import java.util.ArrayList;
import java.util.List;

import static io.github.y15173334444.create_schematic_compute.client.editor.EditorSettingsChrome.*;
import static io.github.y15173334444.create_schematic_compute.client.editor.EditorSettingsColorsLayout.Rect;

/**
 * 界面段的三块小窗预览：系统界面 / 像素编辑器 / NBS 编辑器。这几个编辑器没有不依赖实时状态的绘制入口，
 * 所以这里是自绘的缩略场景；但每一处框架色都走真实的主题取色口，换种子即时反映。内容色（画布底、
 * 格线、棋盘格、样例像素与音符）是固定的，不随主题变。每个部位记下所属种子：悬停显示归属，
 * 点击高亮那一行种子。
 * The three preview windows of the system segment: system UI / pixel editor / NBS editor. None of
 * these editors has a draw entry that works without live state, so these are hand-drawn miniature
 * scenes; every chrome colour still comes from the real theme accessors, so a seed change shows at
 * once. Content colours (the canvas, its grid, the checkerboard, the sample pixels and notes) are
 * fixed and do not follow the theme. Each part records its seed: hovering names it and a click
 * highlights that seed row.
 *
 * <p>场景在 104×78 的虚拟画布里定义，按小窗的可用空间等比缩放；命中把指针换算回虚拟坐标。
 * Scenes are defined on a 104×78 virtual canvas and scaled to the room each window has; hit-testing
 * maps the pointer back into virtual coordinates.</p>
 */
final class EditorSettingsThemePreviews {

    static final int COUNT = 3, VIRTUAL_W = 104, VIRTUAL_H = 78, CAPTION_H = 10, MIN_TILE_W = 104, GAP = 6;

    /** 一块小窗：下标、标题条、画布、缩放。 / One preview window: index, caption strip, canvas and scale. */
    record Tile(int index, Rect caption, Rect canvas, float scale) {}

    /** 用色来源：主题角色，或固定的内容色。 / Where the colour comes from: a theme role or a fixed content colour. */
    private enum Ink {
        WINDOW, PANEL, RAISED, INSET, LINE, OUTLINE, HOVER, ACCENT, ACCENT_BRIGHT, TEXT, TEXT_MUTED, TOOLTIP, THUMB,
        ICON_IDLE, ICON_LIT, ON_ACCENT,
        CANVAS, CELL, CHECK_A, CHECK_B, RED, BLUE, GREEN
    }

    /** 画一笔：用色、虚拟坐标矩形、所属种子。越靠后越在上层。 / One stroke: ink, virtual rect and the
     *  seed it belongs to; later strokes stack on earlier ones. */
    private record Op(Ink ink, int x, int y, int w, int h, int seed) {}

    /** 像素编辑器的画布底与格线：内容色，故意不跟随主题。 / The pixel editor's canvas and grid lines:
     *  content colours, deliberately not themed. */
    private static final int CONTENT_CANVAS = 0xFF14120E, CONTENT_CELL = 0xFF3A3830;

    private static final List<List<Op>> SCENES = List.of(systemScene(), pixelScene(), nbsScene());

    private EditorSettingsThemePreviews() {}

    // ── 排布与命中 / layout and hit-testing ──

    /** 把三块小窗排进预览区：先尽量并排，放不下就换行；画布在格子里水平居中、贴在标题下方。
     *  Lay the three windows out in the preview area: side by side where they fit, wrapping otherwise;
     *  each canvas is centred in its tile under the caption. */
    static Tile[] layout(Rect area) {
        if (area.w() <= 0 || area.h() <= 0) return new Tile[0];
        int cols = Math.max(1, Math.min(COUNT, (area.w() + GAP) / (MIN_TILE_W + GAP)));
        int rows = (COUNT + cols - 1) / cols;
        int tileW = (area.w() - GAP * (cols - 1)) / cols, tileH = (area.h() - GAP * (rows - 1)) / rows;
        Tile[] tiles = new Tile[COUNT];
        for (int i = 0; i < COUNT; i++) {
            int x = area.x() + (i % cols) * (tileW + GAP), y = area.y() + (i / cols) * (tileH + GAP);
            float scale = Math.min(1f, Math.min(tileW / (float) VIRTUAL_W, Math.max(0, tileH - CAPTION_H) / (float) VIRTUAL_H));
            int canvasW = Math.round(VIRTUAL_W * scale), canvasH = Math.round(VIRTUAL_H * scale);
            tiles[i] = new Tile(i, new Rect(x, y, tileW, CAPTION_H), new Rect(x + (tileW - canvasW) / 2, y + CAPTION_H, canvasW, canvasH), scale);
        }
        return tiles;
    }

    /** 指针落在这个部位上时所属的种子；不在画布内 = -1。 / The seed of the part under the pointer,
     *  or -1 when it is outside the canvas. */
    static int hit(Tile tile, double mx, double my) {
        Rect c = tile.canvas();
        if (tile.scale() <= 0f || !c.contains(mx, my)) return -1;
        int vx = (int) ((mx - c.x()) / tile.scale()), vy = (int) ((my - c.y()) / tile.scale());
        List<Op> ops = SCENES.get(tile.index());
        for (int i = ops.size() - 1; i >= 0; i--) {
            Op op = ops.get(i);
            if (vx >= op.x() && vx < op.x() + op.w() && vy >= op.y() && vy < op.y() + op.h()) return op.seed();
        }
        return -1;
    }

    // ── 绘制 / drawing ──

    static void render(GuiGraphics g, Font font, Tile tile, String caption) {
        Rect cap = tile.caption(), c = tile.canvas();
        if (cap.w() > 0) label(g, font, caption, cap.x(), cap.y(), cap.w(), textMuted());
        if (c.w() <= 0 || c.h() <= 0) return;
        g.fill(c.x(), c.y(), c.right(), c.bottom(), windowBg());
        float k = tile.scale();
        for (Op op : SCENES.get(tile.index())) {
            int x0 = c.x() + Math.round(op.x() * k), y0 = c.y() + Math.round(op.y() * k);
            int x1 = c.x() + Math.round((op.x() + op.w()) * k), y1 = c.y() + Math.round((op.y() + op.h()) * k);
            if (x1 > x0 && y1 > y0) g.fill(x0, y0, x1, y1, color(op.ink()));
        }
        g.renderOutline(c.x(), c.y(), c.w(), c.h(), sysBorder());
    }

    private static int color(Ink ink) {
        return switch (ink) {
            case WINDOW -> windowBg();
            case PANEL -> panelBg();
            case RAISED -> panelHeader();
            case INSET -> insetBg();
            case LINE -> panelBorder();
            case OUTLINE -> sysBorder();
            case HOVER -> hover();
            case ACCENT -> accent();
            case ACCENT_BRIGHT -> accentBright();
            case TEXT -> textBright();
            case TEXT_MUTED -> textMuted();
            case TOOLTIP -> tooltipBg();
            case THUMB -> scrollThumb();
            case ICON_IDLE -> iconIdle();
            case ICON_LIT -> iconLit();
            case ON_ACCENT -> textBright();
            case CANVAS -> CONTENT_CANVAS;
            case CELL -> CONTENT_CELL;
            case CHECK_A -> 0xFFBBBBBB;
            case CHECK_B -> 0xFF777777;
            case RED -> 0xFFE05A4C;
            case BLUE -> 0xFF5AA8E0;
            case GREEN -> 0xFF7CC46A;
        };
    }

    // ── 三个场景 / the three scenes ──

    private static final class Scene {
        final List<Op> ops = new ArrayList<>();

        Scene rect(Ink ink, int x, int y, int w, int h, int seed) {
            ops.add(new Op(ink, x, y, w, h, seed));
            return this;
        }

        /** 一像素宽的框。 / A one-pixel frame. */
        Scene frame(Ink ink, int x, int y, int w, int h, int seed) {
            rect(ink, x, y, w, 1, seed);
            rect(ink, x, y + h - 1, w, 1, seed);
            rect(ink, x, y, 1, h, seed);
            return rect(ink, x + w - 1, y, 1, h, seed);
        }

        /** 一行文字的示意条。 / A stand-in bar for one line of text. */
        Scene text(int x, int y, int w, int seed) { return rect(Ink.TEXT, x, y, w, 3, seed); }
    }

    /** 系统界面：侧栏图标条、浮出面板、按钮、输入框、提示框、开关、滚动条。
     *  System UI: the sidebar rail, a flyout panel, buttons, an input box, a tooltip, toggles, a scrollbar. */
    private static List<Op> systemScene() {
        var s = new Scene();
        int b = SystemTheme.BASE, p = SystemTheme.PRIMARY, sec = SystemTheme.SECONDARY, a = SystemTheme.ACCENT;
        s.rect(Ink.WINDOW, 0, 0, VIRTUAL_W, VIRTUAL_H, b);
        s.rect(Ink.PANEL, 0, 0, 14, VIRTUAL_H, b);
        s.rect(Ink.ICON_LIT, 3, 5, 8, 8, a);
        s.rect(Ink.ICON_IDLE, 3, 17, 8, 8, b);
        s.rect(Ink.ICON_IDLE, 3, 29, 8, 8, b);
        s.rect(Ink.ICON_IDLE, 3, 67, 8, 8, b);
        s.rect(Ink.PANEL, 14, 0, 58, 54, b).rect(Ink.RAISED, 14, 0, 58, 9, p).frame(Ink.OUTLINE, 14, 0, 58, 54, p).text(18, 3, 20, b);
        for (int r = 0; r < 3; r++) {
            int y = 13 + r * 10;
            boolean lit = r == 1;
            if (lit) s.rect(Ink.HOVER, 15, y - 1, 56, 9, sec);
            s.rect(Ink.ICON_IDLE, 18, y + 1, 5, 5, b).text(27, y + 2, 24, b);
            if (lit) s.rect(Ink.ACCENT, 15, y - 1, 2, 9, a);
        }
        s.rect(Ink.PANEL, 16, 60, 24, 12, b).frame(Ink.OUTLINE, 16, 60, 24, 12, p).text(21, 64, 14, b);
        s.rect(Ink.RAISED, 44, 60, 26, 12, p).frame(Ink.ACCENT_BRIGHT, 44, 60, 26, 12, a).rect(Ink.ACCENT, 44, 62, 2, 8, a).text(49, 64, 16, b);
        s.rect(Ink.INSET, 76, 4, 26, 10, b).frame(Ink.OUTLINE, 76, 4, 26, 10, p).text(78, 7, 14, b);
        s.rect(Ink.TOOLTIP, 76, 20, 28, 10, b).text(78, 23, 22, b);
        s.rect(Ink.ACCENT, 76, 38, 20, 10, a).rect(Ink.ON_ACCENT, 87, 40, 6, 6, b);
        s.rect(Ink.INSET, 76, 52, 20, 10, b).frame(Ink.OUTLINE, 76, 52, 20, 10, p).rect(Ink.TEXT_MUTED, 78, 54, 6, 6, b);
        s.rect(Ink.INSET, 100, 4, 4, 64, b).rect(Ink.THUMB, 100, 10, 4, 18, p);
        return s.ops;
    }

    /** 像素编辑器：工具条、棋盘格画布、帧条、图层列表。 / Pixel editor: tool rail, checkerboard canvas,
     *  frame strip, layer list. */
    private static List<Op> pixelScene() {
        var s = new Scene();
        int b = SystemTheme.BASE, p = SystemTheme.PRIMARY, sec = SystemTheme.SECONDARY, a = SystemTheme.ACCENT;
        s.rect(Ink.WINDOW, 0, 0, VIRTUAL_W, VIRTUAL_H, b);
        s.rect(Ink.PANEL, 0, 0, 14, VIRTUAL_H, b);
        for (int i = 0; i < 4; i++) s.rect(i == 0 ? Ink.ICON_LIT : Ink.ICON_IDLE, 3, 5 + i * 12, 8, 8, i == 0 ? a : b);
        s.rect(Ink.CANVAS, 14, 0, 66, 58, b);
        for (int gx = 25; gx < 80; gx += 11) s.rect(Ink.CELL, gx, 0, 1, 58, b);
        for (int gy = 11; gy < 58; gy += 11) s.rect(Ink.CELL, 14, gy, 66, 1, b);
        for (int cy = 0; cy < 4; cy++) {
            for (int cx = 0; cx < 6; cx++) {
                s.rect(((cx + cy) & 1) == 0 ? Ink.CHECK_A : Ink.CHECK_B, 30 + cx * 6, 17 + cy * 6, 6, 6, b);
            }
        }
        s.rect(Ink.RED, 36, 17, 6, 6, b).rect(Ink.BLUE, 42, 23, 6, 6, b).rect(Ink.GREEN, 48, 29, 12, 6, b).rect(Ink.RED, 30, 35, 6, 6, b);
        s.frame(Ink.OUTLINE, 14, 0, 66, 58, p);
        s.rect(Ink.INSET, 14, 60, 66, 16, b);
        for (int i = 0; i < 4; i++) {
            int x = 18 + i * 15;
            s.rect(Ink.CHECK_A, x, 62, 12, 12, b).rect(i == 1 ? Ink.BLUE : Ink.RED, x + 3, 65, 6, 6, b).frame(Ink.OUTLINE, x, 62, 12, 12, p);
            if (i == 1) s.frame(Ink.ACCENT_BRIGHT, x - 1, 61, 14, 14, a);
        }
        s.rect(Ink.PANEL, 80, 0, 24, VIRTUAL_H, b).frame(Ink.LINE, 80, 0, 24, VIRTUAL_H, p);
        for (int i = 0; i < 3; i++) {
            int y = 4 + i * 16;
            boolean lit = i == 0;
            if (lit) s.rect(Ink.HOVER, 81, y - 1, 23, 13, sec);
            s.rect(i == 0 ? Ink.GREEN : i == 1 ? Ink.BLUE : Ink.RED, 83, y + 3, 7, 7, b).text(92, y + 5, 9, b);
            if (lit) s.rect(Ink.ACCENT, 81, y - 1, 2, 13, a);
        }
        return s.ops;
    }

    /** NBS 编辑器：走带按钮、音轨行、一小段卷帘。 / NBS editor: transport buttons, track rows, a slice of piano roll. */
    private static List<Op> nbsScene() {
        var s = new Scene();
        int b = SystemTheme.BASE, p = SystemTheme.PRIMARY, sec = SystemTheme.SECONDARY, a = SystemTheme.ACCENT;
        s.rect(Ink.WINDOW, 0, 0, VIRTUAL_W, VIRTUAL_H, b);
        s.rect(Ink.PANEL, 0, 0, VIRTUAL_W, 14, b);
        for (int i = 0; i < 4; i++) {
            int x = 4 + i * 14;
            boolean lit = i == 1;
            s.rect(lit ? Ink.ACCENT : Ink.PANEL, x, 3, 10, 8, lit ? a : b).frame(lit ? Ink.ACCENT_BRIGHT : Ink.OUTLINE, x, 3, 10, 8, lit ? a : p).text(x + 3, 5, 4, b);
        }
        s.rect(Ink.LINE, 0, 13, VIRTUAL_W, 1, p);
        // 三条音轨，中间一条选中（悬停填充 + 强调条）。 / Three tracks, the middle one selected (hover fill + accent bar).
        for (int i = 0; i < 3; i++) {
            int y = 15 + i * 21;
            s.rect(i % 2 == 0 ? Ink.PANEL : Ink.WINDOW, 0, y, 58, 21, b);
            if (i == 1) s.rect(Ink.HOVER, 0, y, 58, 21, sec).rect(Ink.ACCENT, 0, y, 2, 21, a);
            s.text(6, y + 3, 14, b);
            s.rect(Ink.INSET, 6, y + 11, 48, 4, b).rect(Ink.ACCENT, 6, y + 11, 22 + i * 8, 4, a);
        }
        s.rect(Ink.LINE, 57, 14, 1, VIRTUAL_H - 14, p);
        s.rect(Ink.INSET, 58, 14, 46, VIRTUAL_H - 14, b);
        for (int gx = 66; gx < VIRTUAL_W; gx += 8) s.rect(Ink.LINE, gx, 14, 1, VIRTUAL_H - 14, p);
        for (int gy = 20; gy < VIRTUAL_H; gy += 6) s.rect(Ink.LINE, 58, gy, 46, 1, p);
        s.rect(Ink.RED, 62, 20, 8, 4, b).rect(Ink.BLUE, 74, 32, 8, 4, b).rect(Ink.GREEN, 86, 44, 8, 4, b).rect(Ink.BLUE, 92, 56, 8, 4, b).rect(Ink.RED, 70, 62, 8, 4, b);
        s.rect(Ink.INSET, 100, 14, 4, VIRTUAL_H - 14, b).rect(Ink.THUMB, 100, 30, 4, 20, p);
        return s.ops;
    }
}
