package io.github.y15173334444.create_schematic_compute.client.editor;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.y15173334444.create_schematic_compute.client.EditorTheme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/**
 * 设置面板的控件套件与外壳取色：五页共用的按钮、面板、滚动条、开关、分段开关，以及蓝图底。
 * 颜色全部取自系统主题（{@link EditorTheme}），类内没有颜色字面量——外壳跟随主题。
 * 几何抽成纯函数（{@link EditorSettingsScroll}、{@link EditorSettingsSegments}），这里只是薄薄一层绘制。
 * The settings panel's widget kit and chrome colours: the buttons, panels, scrollbars, toggles and
 * segmented switches shared by the five pages, plus the blueprint backdrop. Every colour comes from
 * the system theme ({@link EditorTheme}) — no colour literals live here, so the shell follows the
 * theme. Geometry sits in pure functions ({@link EditorSettingsScroll},
 * {@link EditorSettingsSegments}); this class is a thin drawing layer over them.
 */
final class EditorSettingsChrome {
    private EditorSettingsChrome() {}

    // ── 取色：主题角色透传 / colours: theme roles passed through ──

    /** 窗口底 / window background. */
    static int windowBg() { return EditorTheme.get().windowBg(); }
    /** 面板底 / panel background. */
    static int panelBg() { return EditorTheme.get().panelBg(); }
    /** 凸起面：面板标题带、激活态填充 / raised surface: header bands, active fills. */
    static int panelHeader() { return EditorTheme.get().panelHeader(); }
    /** 内凹井：滚动条轨道、禁用态、开关轨道 / inset well: scroll tracks, disabled fills, toggle tracks. */
    static int insetBg() { return EditorTheme.get().insetBg(); }
    /** 面板内分隔线 / inner separators. */
    static int panelBorder() { return EditorTheme.get().panelBorder(); }
    /** 控件描边 / widget outlines. */
    static int sysBorder() { return EditorTheme.get().sysBorder(); }
    /** 悬停填充 / hover fill. */
    static int hover() { return EditorTheme.get().hover(); }
    /** 悬停描边 / hover outline. */
    static int hoverOutline() { return EditorTheme.get().hoverOutline(); }
    /** 强调色 / accent. */
    static int accent() { return EditorTheme.get().accent(); }
    /** 亮强调：激活态描边、选中条 / bright accent: active outlines, selection bars. */
    static int accentBright() { return EditorTheme.get().accentBright(); }
    /** 亮文字 / bright text. */
    static int textBright() { return EditorTheme.get().textBright(); }
    /** 正文文字 / body text. */
    static int text() { return EditorTheme.get().text(); }
    /** 次要文字 / muted text. */
    static int textMuted() { return EditorTheme.get().textMuted(); }
    /** 菜单文字（较弱的正文）/ the weaker body text tier used by menus. */
    static int textFaint() { return EditorTheme.get().menuText(); }
    /** 禁用态文字 / disabled text. */
    static int textDisabled() { return EditorTheme.get().textDisabled(); }
    /** 错误 / error. */
    static int error() { return EditorTheme.get().error(); }
    /** 成功 / success. */
    static int success() { return EditorTheme.get().success(); }
    /** 警告 / warning. */
    static int warning() { return EditorTheme.get().warning(); }
    /** 提示框底 / tooltip background. */
    static int tooltipBg() { return EditorTheme.get().tooltipBg(); }
    /** 滚动条滑块 / scrollbar thumb. */
    static int scrollThumb() { return EditorTheme.get().scrollThumb(); }
    /** 图标常态 / idle icons. */
    static int iconIdle() { return EditorTheme.get().iconIdle(); }
    /** 图标点亮 / lit icons. */
    static int iconLit() { return EditorTheme.get().iconLit(); }

    // ── 背景 / backdrop ──

    /** 确认弹窗的固定深色遮罩——有意不随主题变，保证任何主题下弹窗都可读。 / The confirm dialog's
     *  fixed dark scrim — deliberately not themed so the dialog stays readable under any theme. */
    static int scrim() { return 0x99000000; }

    /** 蓝图底：面板底到窗口底的渐变加一圈方格。方格只作装饰，不混入命中区域。
     *  Blueprint backdrop: a gradient from panel to window colour under a square grid. The grid is
     *  decoration only and stays outside hit targets. */
    static void blueprint(GuiGraphics g, int x, int y, int right, int bottom) {
        if (right <= x || bottom <= y) return;
        g.fillGradient(x, y, right, bottom, panelBg(), windowBg());
        int major = EditorTheme.withAlpha(sysBorder(), 0x33), minor = EditorTheme.withAlpha(sysBorder(), 0x1C);
        for (int gx = right - 1; gx >= x; gx -= 16) {
            g.fill(gx, y, gx + 1, bottom, (right - 1 - gx) % 64 == 0 ? major : minor);
        }
        for (int gy = y; gy < bottom; gy += 16) {
            g.fill(x, gy, right, gy + 1, (gy - y) % 64 == 0 ? major : minor);
        }
    }

    // ── 面板 / panel ──

    /** 面板盒：激活态凸起并带强调条，悬停提亮。 / A panel box: raised with an accent bar when active,
     *  brightened on hover. */
    static void panel(GuiGraphics g, int x, int y, int w, int h, boolean active, boolean hover) {
        if (w <= 0 || h <= 0) return;
        g.fill(x, y, x + w, y + h, active ? panelHeader() : hover ? hover() : panelBg());
        g.renderOutline(x, y, w, h, active ? accentBright() : hover ? hoverOutline() : sysBorder());
        if (active && h > 4) g.fill(x, y + 2, x + 2, y + h - 2, accentBright());
    }

    /** 分隔线。 / A separator hairline. */
    static void rule(GuiGraphics g, int x, int y, int right) {
        if (right <= x) return;
        g.fill(x, y, right, y + 1, panelBorder());
    }

    // ── 文字 / label ──

    /** 按宽度截断并补省略号的单行文字。 / One line fitted to the width with an ellipsis. */
    static String fit(Font font, String text, int width) {
        if (width <= 0) return "";
        if (font.width(text) <= width) return text;
        int ellipsis = font.width("…");
        return width >= ellipsis ? font.plainSubstrByWidth(text, width - ellipsis) + "…" : "";
    }

    static void label(GuiGraphics g, Font font, String text, int x, int y, int width, int color) {
        if (width <= 0) return;
        g.drawString(font, fit(font, text, width), x, y, color, false);
    }

    // ── 按钮 / button ──

    /** 按钮状态。 / Button states. */
    enum ButtonState { NORMAL, PRIMARY, ACTIVE, DISABLED }

    /** 按钮宽 = 文字宽 + 水平内边距。 / Button width = text width + horizontal padding. */
    static int buttonWidth(Font font, String label) { return font.width(label) + 14; }

    static final int BUTTON_H = 20;

    /** 画一枚按钮；文字被截断时返回完整文字（供悬停提示），否则返回 null。
     *  Draw a button; returns the full label when it had to be truncated (for a hover tooltip), else null. */
    static String button(GuiGraphics g, Font font, int x, int y, int w, int h, String label,
                         ButtonState state, boolean hover) {
        if (w <= 0 || h <= 0) return null;
        boolean enabled = state != ButtonState.DISABLED;
        boolean lit = state == ButtonState.PRIMARY || state == ButtonState.ACTIVE;
        g.fill(x, y, x + w, y + h, !enabled ? insetBg() : lit ? panelHeader() : hover ? hover() : panelBg());
        g.renderOutline(x, y, w, h, !enabled ? panelBorder()
            : state == ButtonState.PRIMARY && hover ? hoverOutline() : lit ? accentBright() : sysBorder());
        if (lit && h > 4) g.fill(x, y + 2, x + 2, y + h - 2, accentBright());
        String visible = fit(font, label, w - 6);
        g.drawString(font, visible, x + (w - font.width(visible)) / 2, y + (h - 8) / 2,
            !enabled ? textFaint() : lit ? textBright() : text(), false);
        return !visible.equals(label) ? label : null;
    }

    // ── 滚动条 / scrollbar ──

    /** 滚动条：内凹轨道 + 滑块，悬停提亮。滑块几何见 {@link EditorSettingsScroll}。
     *  Scrollbar: inset track + thumb, brightened on hover. Thumb geometry: {@link EditorSettingsScroll}. */
    static void scrollbar(GuiGraphics g, int x, int y, int h, int thumbY, int thumbH, boolean hover) {
        if (h <= 0 || thumbH <= 0) return;
        g.fill(x, y, x + EditorSettingsScroll.WIDTH, y + h, insetBg());
        g.renderOutline(x, y, EditorSettingsScroll.WIDTH, h, panelBorder());
        g.fill(x + 1, thumbY, x + EditorSettingsScroll.WIDTH - 1, thumbY + thumbH, hover ? accentBright() : scrollThumb());
    }

    // ── 开关 / toggle ──

    /** 开关轨道尺寸 / toggle track size. */
    static final int TOGGLE_W = 36, TOGGLE_H = 18;

    /** 开关：knob 是滑块的缓动进度（0 = 关，1 = 开）。 / A toggle; knob is the eased knob progress
     *  (0 = off, 1 = on). */
    static void toggle(GuiGraphics g, int x, int y, boolean on, boolean hover, float knob) {
        g.fill(x, y, x + TOGGLE_W, y + TOGGLE_H, on ? accent() : insetBg());
        g.renderOutline(x, y, TOGGLE_W, TOGGLE_H, on ? accentBright() : hover ? hoverOutline() : sysBorder());
        int knobX = x + 3 + Math.round((TOGGLE_W - 6 - 12) * Math.max(0f, Math.min(1f, knob)));
        g.fill(knobX, y + 3, knobX + 12, y + TOGGLE_H - 3, on ? textBright() : textMuted());
    }

    // ── 分段开关 / segmented switch ──

    /** 一排互斥的分段；selected / hovered 为段下标（-1 = 无）。几何见 {@link EditorSettingsSegments}。
     *  A row of mutually exclusive segments; selected / hovered are segment indexes (-1 = none).
     *  Geometry: {@link EditorSettingsSegments}. */
    static void segments(GuiGraphics g, Font font, int x, int y, int w, String[] labels, int selected, int hovered) {
        for (int i = 0; i < labels.length; i++) {
            int sx = EditorSettingsSegments.x(x, w, labels.length, i), sw = EditorSettingsSegments.width(w, labels.length);
            boolean on = i == selected, hover = i == hovered;
            g.fill(sx, y, sx + sw, y + EditorSettingsSegments.HEIGHT, on ? panelHeader() : hover ? hover() : panelBg());
            g.renderOutline(sx, y, sw, EditorSettingsSegments.HEIGHT, on ? accentBright() : hover ? hoverOutline() : sysBorder());
            String visible = fit(font, labels[i], sw - 6);
            g.drawString(font, visible, sx + (sw - font.width(visible)) / 2, y + (EditorSettingsSegments.HEIGHT - 8) / 2,
                on ? textBright() : hover ? text() : textMuted(), false);
        }
    }

    // ── 键帽 / keycaps ──

    /** 列表里一枚键帽的高度。 / Height of one keycap in a list row. */
    static final int KEYCAP_H = 14;

    /** 键帽宽 = 文字宽 + 内边距。 / Keycap width = text width + padding. */
    static int keycapWidth(Font font, String label) { return font.width(label) + 8; }

    /** 画一枚随文字定宽的键帽并返回宽度。pressed = 录入中的键或挂起的修饰键。
     *  Draw a content-sized keycap and return its width; pressed = a key in the recorded sequence or a latched modifier. */
    static int keycap(GuiGraphics g, Font font, int x, int y, String label, boolean pressed, boolean hover) {
        int w = keycapWidth(font, label);
        keycap(g, font, x, y, w, KEYCAP_H, label, pressed, hover);
        return w;
    }
    /** 键帽标签缩放系数（纯函数）：宽高都放得下 = 1，否则按较紧的一维收，帽子太小或文字为空 = 0（不画）。
     *  定尺寸键帽不再截断标签——截断正是窄屏下字母整排消失的根因（6px 字塞进帽宽只剩「…」或空串）。
     *  Label scale for a fixed-size keycap (pure): 1 when the text fits both the width and the height,
     *  the tighter dimension otherwise, 0 when nothing can be drawn. Fixed-size keycaps no longer
     *  truncate labels — truncation blanked whole rows of letters on narrow windows. */
    static float keycapLabelScale(int textWidth, int w, int h) {
        if (textWidth <= 0 || w <= 2 || h <= 2) return 0f;
        return Math.min(1f, Math.min((w - 2) / (float) textWidth, (h - 2) / 8f));
    }

    /** 画一枚定尺寸的键帽（屏幕键盘的键帽按配列定宽），标签按帽宽/帽高缩放绘制。
     *  Draw a fixed-size keycap (the on-screen keyboard sizes its caps by layout); the label scales
     *  to the cap instead of being cut. */
    static void keycap(GuiGraphics g, Font font, int x, int y, int w, int h, String label, boolean pressed, boolean hover) {
        if (w <= 0 || h <= 0) return;
        g.fill(x, y, x + w, y + h, pressed ? panelHeader() : hover ? hover() : insetBg());
        g.renderOutline(x, y, w, h, pressed ? success() : sysBorder());
        if (label.isEmpty()) return;
        float scale = keycapLabelScale(font.width(label), w, h);
        if (scale <= 0f) return;
        int color = pressed ? textBright() : text();
        if (scale >= 1f) {
            g.drawString(font, label, x + (w - font.width(label)) / 2, y + (h - 8) / 2, color, false);
        } else {
            PoseStack pose = g.pose();
            pose.pushPose();
            pose.translate(x + w / 2f, y + h / 2f, 0f);
            pose.scale(scale, scale, 1f);
            g.drawString(font, label, -font.width(label) / 2, -4, color, false);
            pose.popPose();
        }
    }
}
