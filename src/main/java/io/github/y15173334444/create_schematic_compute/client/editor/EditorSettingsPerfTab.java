package io.github.y15173334444.create_schematic_compute.client.editor;

import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.FormattedText;

import static io.github.y15173334444.create_schematic_compute.client.editor.EditorSettingsChrome.*;
import static net.minecraft.client.resources.language.I18n.get;

/**
 * 性能页的编辑器开关和 AR 面板内容上限。绘制和点击共用行几何，改动立即保存到本机。
 * Editor switches and AR panel content limit. Drawing and hit-testing share the row geometry.
 * Changes save locally through {@link EditorPerfSettings} as soon as they happen.
 */
final class EditorSettingsPerfTab {

    private final EditorSettingsHost h;

    /** 卡片含换行描述，绘制与命中共用边界。 / Wrapped cards share their render and hit bounds. */
    private final int[] rowY = new int[ROWS.length];
    private final int[] rowHeight = new int[ROWS.length];
    /** 滑块缓动：每张卡片的动画起点与起始进度（起点 0 = 没有进行中的动画）。 / Knob easing: each card's
     *  animation start and starting progress (start 0 = no animation running). */
    private final long[] knobStart = new long[ROWS.length];
    private final float[] knobFrom = new float[ROWS.length];
    private int rowX, rowW, viewportTop, viewportBottom;
    private int scroll, maxScroll;
    private int stepY;
    private static final String LIMIT = "gui.create_schematic_compute.perf.ar_panel_content_limit";
    private static final int STEP_W = 18, VALUE_W = 20, STEPPER_W = 2 * STEP_W + VALUE_W;

    EditorSettingsPerfTab(EditorSettingsHost h) { this.h = h; }

    /** 布尔写入器（JDK 无 BooleanConsumer）。 / A boolean setter (the JDK has no BooleanConsumer). */
    private interface BoolSetter { void accept(boolean v); }

    /** 开关行定义：存取器对 + 标签键。 / A switch row: accessor pair + label keys. */
    private record Row(String labelKey, String descKey, java.util.function.BooleanSupplier get,
                       BoolSetter set) {}

    private static final Row[] ROWS = {
        new Row("perf.text_lod", "perf.text_lod.desc",
            EditorPerfSettings::textLod, EditorPerfSettings::setTextLod),
        new Row("perf.cull_world", "perf.cull_world.desc",
            EditorPerfSettings::cullWorld, EditorPerfSettings::setCullWorld),
        new Row("perf.cull_fp", "perf.cull_fp.desc",
            EditorPerfSettings::cullFp, EditorPerfSettings::setCullFp),
        new Row("perf.custom_painters", "perf.custom_painters.desc",
            EditorPerfSettings::customPainters, EditorPerfSettings::setCustomPainters),
        new Row("perf.hide_ar_crosshair", "perf.hide_ar_crosshair.desc",
            EditorPerfSettings::hideArCrosshair, EditorPerfSettings::setHideArCrosshair),
    };

    // 只同步当前页的开关和上限。各端语言换行不同，同一滚动位置可露出不同的行。
    // Send only this page's switches and limit. Localized wrapping can expose different rows at the same offset.
    private boolean[] panelSwitches;
    private int panelLimit;

    private boolean enabled(int i) {
        return panelSwitches == null ? ROWS[i].get().getAsBoolean() : panelSwitches[i];
    }

    private int contentLimit() {
        return panelSwitches == null ? EditorPerfSettings.arPanelContentLimit() : panelLimit;
    }

    CompoundTag capturePanel() {
        var tag = new CompoundTag();
        tag.putInt("scroll", scroll);
        tag.putInt("limit", contentLimit());
        for (int i = 0; i < ROWS.length; i++) tag.putBoolean(ROWS[i].labelKey(), enabled(i));
        return tag;
    }

    // 只更新旁观画笔，绝不调用会修改本机配置的行写入器。
    // Update only the spectator painter, never the row setters that persist local preferences.
    void applyPanel(CompoundTag tag) {
        if (!tag.contains("limit", Tag.TAG_INT)) throw new IllegalArgumentException("Missing AR panel limit");
        for (Row row : ROWS)
            if (!tag.contains(row.labelKey(), Tag.TAG_BYTE)) throw new IllegalArgumentException("Missing AR switch");
        scroll = Math.clamp(tag.getInt("scroll"), 0, 1_000_000);
        panelLimit = Math.clamp(tag.getInt("limit"), EditorPerfSettings.MIN_AR_PANEL_CONTENT,
            EditorPerfSettings.MAX_AR_PANEL_CONTENT);
        boolean first = panelSwitches == null;
        if (first) panelSwitches = new boolean[ROWS.length];
        long now = Util.getMillis();
        for (int i = 0; i < ROWS.length; i++) {
            boolean on = tag.getBoolean(ROWS[i].labelKey());
            if (!first && on != panelSwitches[i]) {
                knobFrom[i] = knob(i, now);
                knobStart[i] = now;
            }
            panelSwitches[i] = on;
        }
    }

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
        // 窄窗把加减钮放到标题下一行，保留完整标题和数值。
        // Move the buttons below the title on narrow windows so both title and value fit.
        String title = get(LIMIT);
        var titleLines = lines(title, rowW - 18);
        var limitDesc = lines(get(LIMIT + ".desc", EditorPerfSettings.MIN_AR_PANEL_CONTENT,
            EditorPerfSettings.MAX_AR_PANEL_CONTENT, EditorPerfSettings.DEFAULT_AR_PANEL_CONTENT), rowW - 18);
        int limitY = total;
        int extra = font.width(title) + STEPPER_W + 24 > rowW ? titleLines.size() * 11 + 4 : 0;
        stepY = limitY + extra + 3;
        int limitHeight = 27 + extra + limitDesc.size() * 11;
        total += limitHeight + 6;
        maxScroll = Math.max(0, total - (viewportBottom - viewportTop));
        scroll = Math.min(scroll, maxScroll);
        g.enableScissor(cx, viewportTop, contentRight, viewportBottom);
        long now = Util.getMillis();
        int y = viewportTop + 3 - scroll;
        for (var line : intro) {
            g.drawString(font, line, cx + 3, y, textMuted(), false);
            y += 11;
        }
        for (int i = 0; i < ROWS.length; i++) {
            int ry = viewportTop + rowY[i] - scroll;
            boolean hover = contains(i, mx, my);
            boolean on = enabled(i);
            panel(g, cx, ry, rowW, rowHeight[i], on, hover);
            String state = get("gui.create_schematic_compute.perf." + (on ? "on" : "off"));
            int switchX = cx + rowW - TOGGLE_W - 9, stateX = switchX - font.width(state) - 6;
            label(g, font, get("gui.create_schematic_compute." + ROWS[i].labelKey()), cx + 9, ry + 9, Math.max(0, stateX - cx - 13), textBright());
            g.drawString(font, state, stateX, ry + 9, on ? accentBright() : textMuted(), false);
            toggle(g, switchX, ry + 4, on, hover && mx >= switchX, knob(i, now));
            int descY = ry + 27;
            for (var line : descriptions.get(i)) {
                g.drawString(font, line, cx + 9, descY, textMuted(), false);
                descY += 11;
            }
        }
        int limitTop = viewportTop + limitY - scroll;
        int limit = contentLimit();
        var buttons = stepper();
        int hovered = buttons.hit(mx, my);
        panel(g, cx, limitTop, rowW, limitHeight, false, hovered != 0);
        y = limitTop + 9;
        for (var line : titleLines) {
            g.drawString(font, line, cx + 9, y, textBright(), false);
            y += 11;
        }
        button(g, font, buttons.x(), buttons.y(), STEP_W, BUTTON_H, "-",
            limit <= EditorPerfSettings.MIN_AR_PANEL_CONTENT ? ButtonState.DISABLED : ButtonState.NORMAL, hovered < 0);
        String value = Integer.toString(limit);
        g.drawString(font, value, buttons.x() + (STEPPER_W - font.width(value)) / 2, buttons.y() + 6, accentBright(), false);
        button(g, font, buttons.plusX(), buttons.y(), STEP_W, BUTTON_H, "+",
            limit >= EditorPerfSettings.MAX_AR_PANEL_CONTENT ? ButtonState.DISABLED : ButtonState.NORMAL, hovered > 0);
        y = buttons.y() + BUTTON_H + 4;
        for (var line : limitDesc) {
            g.drawString(font, line, cx + 9, y, textMuted(), false);
            y += 11;
        }
        g.disableScissor();
        if (maxScroll > 0 && contentRight > cx + 4) {
            int x = contentRight - 2, span = viewportBottom - viewportTop;
            int thumb = Math.min(span, Math.max(8, span * span / total));
            int top = viewportTop + (span - thumb) * scroll / maxScroll;
            g.fill(x, viewportTop, x + 2, viewportBottom, panelBorder());
            g.fill(x, top, x + 2, top + thumb, accentBright());
        }
    }

    /** 滑块当前的缓动进度（0 = 关，1 = 开）。 / The knob's eased progress right now (0 = off, 1 = on). */
    private float knob(int i, long now) {
        boolean on = enabled(i);
        if (knobStart[i] == 0) return on ? 1f : 0f;
        return EditorSettingsMotion.lerp(knobFrom[i], on ? 1f : 0f, EditorSettingsMotion.progress(knobStart[i], now));
    }

    private java.util.List<net.minecraft.util.FormattedCharSequence> lines(String text, int width) {
        return h.font().split(FormattedText.of(text), width);
    }

    private boolean contains(int i, double mx, double my) {
        int ry = viewportTop + rowY[i] - scroll;
        return rowW >= 70 && mx >= rowX && mx < rowX + rowW && my >= viewportTop && my < viewportBottom
            && my >= ry && my < ry + rowHeight[i];
    }

    private Stepper stepper() {
        return new Stepper(rowX + rowW - 7 - STEPPER_W, viewportTop + stepY - scroll, viewportTop, viewportBottom);
    }

    /** 数值和滚出视口的按钮部分不响应点击。 / Ignore the number and clipped parts of the buttons. */
    record Stepper(int x, int y, int viewportTop, int viewportBottom) {
        int plusX() { return x + STEP_W + VALUE_W; }

        int hit(double mx, double my) {
            if (my < viewportTop || my >= viewportBottom || my < y || my >= y + BUTTON_H) return 0;
            if (mx >= x && mx < x + STEP_W) return -1;
            return mx >= plusX() && mx < plusX() + STEP_W ? 1 : 0;
        }
    }

    void scroll(double my, double sy) {
        if (panelSwitches == null && my >= viewportTop && my < viewportBottom) {
            scroll = Math.clamp(scroll - (int) Math.signum(sy) * 24, 0, maxScroll);
        }
    }

    /** 点击卡片即切换并落盘；滑块从当前位置滑向新的一侧。 / A card click toggles and persists; the knob glides from where it is. */
    void handleClick(double mx, double my) {
        if (panelSwitches != null || rowW < 70) return;
        for (int i = 0; i < ROWS.length; i++) {
            if (contains(i, mx, my)) {
                var row = ROWS[i];
                long now = Util.getMillis();
                knobFrom[i] = knob(i, now);
                knobStart[i] = now;
                row.set().accept(!row.get().getAsBoolean());
                return;
            }
        }
        int delta = stepper().hit(mx, my);
        if (delta != 0) EditorPerfSettings.setArPanelContentLimit(EditorPerfSettings.arPanelContentLimit() + delta);
    }
}
