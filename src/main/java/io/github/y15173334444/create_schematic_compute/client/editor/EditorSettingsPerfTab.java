package io.github.y15173334444.create_schematic_compute.client.editor;

import net.minecraft.client.gui.GuiGraphics;

import static net.minecraft.client.resources.language.I18n.get;

/**
 * 设置页「性能」tab：三项开关（文字 LOD / 剔除世界 / 剔除第一人称显示），行式布局与
 * 预算 tab 同语言——渲染时记录行几何 → 命中测试同源；点击即切换并落盘
 * （{@link EditorPerfSettings}，grid_snap 同款即时生效，无确定钮）。
 * The settings screen's "Performance" tab: three switches (text LOD / cull world / cull the
 * first-person view) in the budget tab's row language — row geometry recorded at render is
 * the single source for hit-testing; a click toggles and persists instantly through
 * {@link EditorPerfSettings} (grid_snap-style immediate effect, no confirm button).
 */
final class EditorSettingsPerfTab {

    private final EditorSettingsHost h;

    /** 卡片含换行描述，绘制与命中共用边界。 / Wrapped cards share render and hit bounds. */
    private final int[] rowY = new int[3];
    private final int[] rowHeight = new int[3];
    private int rowX, rowW, viewportTop, viewportBottom;
    private int scroll, maxScroll;

    EditorSettingsPerfTab(EditorSettingsHost h) { this.h = h; }

    /** 布尔写入器（JDK 无 BooleanConsumer）。 / A boolean setter (the JDK has no BooleanConsumer). */
    private interface BoolSetter { void accept(boolean v); }

    /** 开关行定义：存取器对 + 双语标签键。 / A switch row: accessor pair + label keys. */
    private record Row(String labelKey, String descKey, java.util.function.BooleanSupplier get,
                       BoolSetter set) {}

    private static final Row[] ROWS = {
        new Row("perf.text_lod", "perf.text_lod.desc",
            EditorPerfSettings::textLod, EditorPerfSettings::setTextLod),
        new Row("perf.cull_world", "perf.cull_world.desc",
            EditorPerfSettings::cullWorld, EditorPerfSettings::setCullWorld),
        new Row("perf.cull_fp", "perf.cull_fp.desc",
            EditorPerfSettings::cullFp, EditorPerfSettings::setCullFp),
    };

    // ── 渲染 / rendering ──

    void renderPerfTab(GuiGraphics g, int mx, int my, int cx, int cy, int contentRight, int contentBottom) {
        var font = h.font();
        rowX = cx;
        rowW = Math.min(contentRight - cx, 392);
        viewportTop = cy;
        viewportBottom = contentBottom;
        if (rowW < 70 || viewportBottom <= viewportTop) return;
        var intro = lines(get("gui.create_schematic_compute.perf.desc"), rowW - 12);
        var descriptions = new java.util.ArrayList<java.util.List<net.minecraft.util.FormattedCharSequence>>(ROWS.length);
        int total = intro.size() * 11 + 10;
        for (int i = 0; i < ROWS.length; i++) {
            var desc = lines(get("gui.create_schematic_compute." + ROWS[i].descKey()), rowW - 18);
            descriptions.add(desc);
            rowY[i] = total;
            rowHeight[i] = 27 + desc.size() * 11;
            total += rowHeight[i] + 6;
        }
        maxScroll = Math.max(0, total - (viewportBottom - viewportTop));
        scroll = Math.min(scroll, maxScroll);
        g.enableScissor(cx, viewportTop, contentRight, viewportBottom);
        int y = viewportTop + 3 - scroll;
        for (var line : intro) {
            g.drawString(font, line, cx + 3, y, EditorSettingsChrome.textMuted(), false);
            y += 11;
        }
        for (int i = 0; i < ROWS.length; i++) {
            int ry = viewportTop + rowY[i] - scroll;
            boolean hover = contains(i, mx, my);
            boolean on = ROWS[i].get().getAsBoolean();
            EditorSettingsChrome.panel(g, cx, ry, rowW, rowHeight[i], on, hover);
            String state = get("gui.create_schematic_compute.perf." + (on ? "on" : "off"));
            int switchX = cx + rowW - 32, stateX = switchX - font.width(state) - 5;
            EditorSettingsChrome.label(g, font, get("gui.create_schematic_compute." + ROWS[i].labelKey()),
                cx + 9, ry + 8, stateX - cx - 13, EditorSettingsChrome.textBright());
            g.drawString(font, state, stateX, ry + 8, on ? EditorSettingsChrome.hoverOutline() : EditorSettingsChrome.textMuted(), false);
            g.fill(switchX, ry + 6, switchX + 23, ry + 17, EditorSettingsChrome.insetBg());
            g.renderOutline(switchX, ry + 6, 23, 11, on ? EditorSettingsChrome.hoverOutline() : EditorSettingsChrome.sysBorder());
            int knob = switchX + (on ? 14 : 2);
            g.fill(knob, ry + 8, knob + 7, ry + 15, on ? EditorSettingsChrome.hoverOutline() : EditorSettingsChrome.textMuted());
            int descY = ry + 23;
            for (var line : descriptions.get(i)) {
                g.drawString(font, line, cx + 9, descY, EditorSettingsChrome.textMuted(), false);
                descY += 11;
            }
        }
        g.disableScissor();
        if (maxScroll > 0 && contentRight > cx + 4) {
            int x = contentRight - 2, span = viewportBottom - viewportTop;
            int thumb = Math.min(span, Math.max(8, span * span / total));
            int top = viewportTop + (span - thumb) * scroll / maxScroll;
            g.fill(x, viewportTop, x + 2, viewportBottom, EditorSettingsChrome.sysBorder());
            g.fill(x, top, x + 2, top + thumb, EditorSettingsChrome.hoverOutline());
        }
    }

    private java.util.List<net.minecraft.util.FormattedCharSequence> lines(String text, int width) {
        return h.font().split(net.minecraft.network.chat.FormattedText.of(text), width);
    }

    private boolean contains(int i, double mx, double my) {
        int ry = viewportTop + rowY[i] - scroll;
        return rowW >= 70 && mx >= rowX && mx < rowX + rowW && my >= viewportTop && my < viewportBottom
            && my >= ry && my < ry + rowHeight[i];
    }

    void scroll(double my, double sy) {
        if (my >= viewportTop && my < viewportBottom) {
            scroll = Math.clamp(scroll - (int) Math.signum(sy) * 24, 0, maxScroll);
        }
    }

    void handleClick(double mx, double my) {
        for (int i = 0; i < ROWS.length; i++) {
            if (contains(i, mx, my)) {
                var row = ROWS[i];
                row.set().accept(!row.get().getAsBoolean());
                return;
            }
        }
    }
}
