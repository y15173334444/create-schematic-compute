package io.github.y15173334444.create_schematic_compute.client.editor;

import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.FormattedText;

import static io.github.y15173334444.create_schematic_compute.client.editor.EditorSettingsChrome.*;
import static net.minecraft.client.resources.language.I18n.get;

/**
 * 设置页「性能」tab：四项开关（文字 LOD / 剔除世界 / 剔除第一人称显示 / 自定义节点绘制），行式布局——渲染时记录行几何，
 * 命中测试同源；点击即切换并落盘（{@link EditorPerfSettings}，无确定钮）。开关用套件的动画滑块：切换后
 * 170ms ease-out 滑到新位置。
 * The settings screen's Performance tab: four switches (text LOD / cull world / cull the first-person
 * view / custom-node painters). Row geometry is recorded while drawing and is the single source for
 * hit-testing; a click toggles and persists at once through {@link EditorPerfSettings} (no confirm
 * button). The switches use the kit's animated knob: 170 ms ease-out to the new position after a toggle.
 */
final class EditorSettingsPerfTab {

    private final EditorSettingsHost h;

    /** 卡片含换行描述，绘制与命中共用边界。 / Wrapped cards share their render and hit bounds. */
    private final int[] rowY = new int[4];
    private final int[] rowHeight = new int[4];
    /** 滑块缓动：每张卡片的动画起点与起始进度（起点 0 = 没有进行中的动画）。 / Knob easing: each card's
     *  animation start and starting progress (start 0 = no animation running). */
    private final long[] knobStart = new long[4];
    private final float[] knobFrom = new float[4];
    private int rowX, rowW, viewportTop, viewportBottom;
    private int scroll, maxScroll;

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
        long now = Util.getMillis();
        int y = viewportTop + 3 - scroll;
        for (var line : intro) {
            g.drawString(font, line, cx + 3, y, textMuted(), false);
            y += 11;
        }
        for (int i = 0; i < ROWS.length; i++) {
            int ry = viewportTop + rowY[i] - scroll;
            boolean hover = contains(i, mx, my);
            boolean on = ROWS[i].get().getAsBoolean();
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
        boolean on = ROWS[i].get().getAsBoolean();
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

    void scroll(double my, double sy) {
        if (my >= viewportTop && my < viewportBottom) {
            scroll = Math.clamp(scroll - (int) Math.signum(sy) * 24, 0, maxScroll);
        }
    }

    /** 点击卡片即切换并落盘；滑块从当前位置滑向新的一侧。 / A card click toggles and persists; the knob glides from where it is. */
    void handleClick(double mx, double my) {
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
    }
}
