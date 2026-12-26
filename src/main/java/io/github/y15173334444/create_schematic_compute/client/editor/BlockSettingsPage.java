package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.BlockSettingsContext;
import io.github.y15173334444.create_schematic_compute.api.client.BlockSettingsPanel;
import io.github.y15173334444.create_schematic_compute.api.client.BlockSettingsUi;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;

/**
 * 侧栏「方块」设置页的引擎页（公开声明面是 {@code api.client.BlockSettingsPanel}）：
 * 把附属声明的控件行排成一列、可滚动，值回调直接交给附属（本类不持久化、不同步）。
 * 控件沿用 {@link BlockSettingsControls} 的编辑器皮肤；页框与标题由侧栏绘制，本页只画
 * 内容区 + 底部返回键。
 *
 * <p>几何口径与雷达设置页一致：视口上下缘、2px 滚动条贴右缘、底部 22px 页脚；滚动只
 * 改变控件纵坐标并重建控件树（{@link BlockSettingsPanel#build} 会被重调）。</p>
 *
 * <p>The engine page behind the sidebar's Block settings pages (the public declaration is
 * {@code api.client.BlockSettingsPanel}): addon-declared control rows laid out in one
 * scrollable column, with value callbacks handed straight to the addon (this class never
 * persists or syncs). Controls wear the {@link BlockSettingsControls} editor skin; the
 * sidebar draws the frame and title, this page draws only the content area plus the bottom
 * Back button. Geometry matches the radar pages (viewport edges, a 2px scrollbar at the
 * right edge, a 22px footer); scrolling only shifts widget Y and rebuilds the control tree
 * ({@link BlockSettingsPanel#build} runs again).</p>
 */
final class BlockSettingsPage {

    /** 单行控件高与行距。/ Row heights and pitch. */
    private static final int ROW_H = 22;
    private static final int SCROLLBAR_W = 2;

    private record Label(String text, int x, int y) {}

    private final BlockSettingsPanel panel;
    private final BlockSettingsContext context;
    private final Runnable close;
    private final List<AbstractWidget> widgets = new ArrayList<>();
    private final List<EditBox> fields = new ArrayList<>();
    private final List<Label> labels = new ArrayList<>();
    private final BlockSettingsControls.Action back;
    private Font font;

    private int x, y, w, h;
    private int viewportTop, viewportBottom, viewportH;
    private int contentH, scrollMax, scroll, contentW;
    private int laidOutW = -1, laidOutH = -1;
    private boolean sbDrag;
    private double sbStartY;
    private int sbStartOffset;
    /** 本次按下命中的控件（滑动条/输入框）；拖动只送给它——不是「任何拖动都广播给所有
     *  控件」（否则画布拖动会顺手改滑动条，雷达页同款门控）。
     *  The widget hit by this press (slider/field); drags go to it alone — never broadcast
     *  every drag to all widgets (otherwise a canvas drag also moves a slider; the radar
     *  pages' gate). */
    private AbstractWidget dragged;

    BlockSettingsPage(BlockSettingsPanel panel, BlockSettingsContext context, Runnable close) {
        this.panel = panel;
        this.context = context;
        this.close = close;
        this.back = new BlockSettingsControls.Action(0, 0, 10, 18,
            Component.translatable("gui.create_schematic_compute.back"), false, b -> close.run());
    }

    // ── 布局 / layout ──

    private void layout(Font font, int x, int y, int width, int height) {
        this.font = font;
        this.x = x;
        this.y = y;
        this.w = width;
        this.h = height;
        laidOutW = width;
        laidOutH = height;
        viewportTop = y + 4;
        viewportBottom = y + height - 26;
        viewportH = Math.max(1, viewportBottom - viewportTop);
        back.setX(x);
        back.setY(viewportBottom + 4);
        back.setWidth(Math.max(10, width));
        // 两遍：先按全宽量内容高，再按滚动条占位重排（标签不折行，宽度变化不改变行数）。
        // Two passes: measure at full width, then rebuild with the scrollbar's reserve
        // (labels never wrap, so the row count cannot change).
        int measured = buildAt(viewportTop - scroll, width);
        scrollMax = Math.max(0, measured - viewportH);
        scroll = Math.clamp(scroll, 0, scrollMax);
        contentW = width - (scrollMax > 0 ? 8 : 0);
        contentH = buildAt(viewportTop - scroll, contentW);
        scrollMax = Math.max(0, contentH - viewportH);
        scroll = Math.clamp(scroll, 0, scrollMax);
    }

    /** 以给定行起点与内容宽重建控件树，返回内容总高。/ Rebuilds the tree at the given row
     *  origin and content width; returns the total content height. */
    private int buildAt(int originY, int width) {
        widgets.clear();
        fields.clear();
        labels.clear();
        final int startY = originY;
        final int cw = width;
        BlockSettingsUi ui = new BlockSettingsUi() {
            private int cy = startY;

            @Override public void slider(String label, float min, float max, float step, float value,
                                         DoubleConsumer onChange) {
                if (!(max > min)) return;
                float st = Float.isFinite(step) && step > 0f ? step : 0.01f;
                int ticks = Math.clamp(Math.round((max - min) / st), 1, 4096);
                int initial = Math.clamp(Math.round((value - min) / st), 0, ticks);
                final float lo = min, delta = st;
                var slider = new BlockSettingsControls.Slider(x, cy, cw, ROW_H - 2,
                    Component.literal(label + ": " + EditWidgetGeometry.formatValue(value)),
                    0, ticks, initial, t -> onChange.accept(lo + t * delta)) {
                    @Override protected void updateMessage() {
                        setMessage(Component.literal(label + ": "
                            + EditWidgetGeometry.formatValue(lo + selected() * delta)));
                    }
                };
                widgets.add(slider);
                cy += ROW_H;
            }

            @Override public void toggle(String label, boolean value, Consumer<Boolean> onChange) {
                boolean[] on = {value};
                var button = new BlockSettingsControls.Action(x, cy, cw, ROW_H - 2,
                    toggleMessage(label, on[0]), false, b -> {
                        on[0] = !on[0];
                        b.setMessage(toggleMessage(label, on[0]));
                        onChange.accept(on[0]);
                    });
                widgets.add(button);
                cy += ROW_H;
            }

            @Override public void number(String label, float value, DoubleConsumer onChange) {
                labels.add(new Label(label, x, cy));
                var field = new BlockSettingsControls.NumberField(font, x, cy + 11, cw, 18,
                    Component.literal(label));
                field.setValue(EditWidgetGeometry.formatValue(value));
                field.setResponder(text -> {
                    try {
                        float v = Float.parseFloat(text.trim());
                        if (Float.isFinite(v)) {
                            field.setValid(true);
                            onChange.accept(v);
                            return;
                        }
                    } catch (NumberFormatException ignored) {
                        // fall through to the invalid tint
                    }
                    field.setValid(false);
                });
                fields.add(field);
                widgets.add(field);
                cy += 34;
            }

            @Override public void text(String label, String value, Consumer<String> onChange) {
                labels.add(new Label(label, x, cy));
                var field = new EditBox(font, x, cy + 11, cw, 18, Component.literal(label));
                field.setValue(value == null ? "" : value);
                field.setResponder(text -> onChange.accept(text == null ? "" : text));
                fields.add(field);
                widgets.add(field);
                cy += 34;
            }

            @Override public void button(String label, Runnable onClick) {
                widgets.add(new BlockSettingsControls.Action(x, cy, cw, ROW_H - 2,
                    Component.literal(label), true, b -> onClick.run()));
                cy += ROW_H;
            }

            @Override public void separator() {
                cy += 8;
            }
        };
        panel.build(context, ui);
        return measureHeight(startY);
    }

    /** 内容高 = 最后一行底缘 - 行起点。/ Content height = the last row's bottom minus the origin. */
    private int measureHeight(int startY) {
        int max = 0;
        for (AbstractWidget widget : widgets)
            max = Math.max(max, widget.getY() + widget.getHeight() - startY);
        for (Label label : labels)
            max = Math.max(max, label.y() + 20 - startY);
        return max;
    }

    private static Component toggleMessage(String label, boolean on) {
        String state = net.minecraft.client.resources.language.I18n.get(on
            ? "gui.create_schematic_compute.perf.on" : "gui.create_schematic_compute.perf.off");
        return Component.literal(label + " · " + state);
    }

    // ── 渲染 / rendering ──

    void render(GuiGraphics g, Font font, int x, int y, int width, int height,
                double mx, double my, float pt) {
        if (width != laidOutW || height != laidOutH || this.x != x || this.y != y)
            layout(font, x, y, width, height);
        g.enableScissor(x, viewportTop, x + w, viewportBottom);
        try {
            for (Label label : labels)
                g.drawString(font, label.text(), label.x(), label.y(), NodeRenderer.CMN(), false);
            for (AbstractWidget widget : widgets)
                widget.render(g, (int) mx, (int) my, pt);
        } finally {
            g.disableScissor();
        }
        drawScrollbar(g);
        back.render(g, (int) mx, (int) my, pt);
    }

    // 附属页只复制已生成且可见的控件读数。旁观者不创建附属页或触发其回调。
    // Share the values of visible, already-built controls. Spectators never construct addon pages or run their callbacks.
    void capturePanel(CompoundTag tag) {
        var rows = new net.minecraft.nbt.ListTag();
        for (var widget : widgets) {
            if (widget.getY() + widget.getHeight() <= viewportTop || widget.getY() >= viewportBottom) continue;
            var row = new CompoundTag();
            row.putInt("y", widget.getY() - y);
            row.putString("label", ArGraphPresentation.limit(widget.getMessage().getString(), 80));
            row.putBoolean("focus", widget.isFocused());
            if (widget instanceof EditBox field) row.put("field", ArGraphPresentation.field(field, 32));
            if (widget instanceof BlockSettingsControls.Slider slider) row.putFloat("fraction", slider.fraction());
            rows.add(row);
            if (rows.size() >= 24) break;
        }
        tag.put("rows", rows);
        tag.putInt("scroll", scroll);
        tag.putInt("content", contentH);
    }

    static void renderPanel(CompoundTag tag, GuiGraphics g, Font font, int x, int y, int w, int h, int mx, int my) {
        int top = y + 4, bottom = y + h - 26;
        int height = Math.max(1, bottom - top);
        int content = Math.clamp(tag.getInt("content"), 1, 100000);
        int width = w - (content > height ? 8 : 0);
        var rows = tag.getList("rows", net.minecraft.nbt.Tag.TAG_COMPOUND);
        g.enableScissor(x, top, x + w, bottom);
        try {
            for (int i = 0; i < Math.min(24, rows.size()); i++) {
                var row = rows.getCompound(i);
                int cy = y + Math.clamp(row.getInt("y"), -32, 16384);
                String label = ArGraphPresentation.limit(row.getString("label"), 80);
                if (row.contains("field")) {
                    g.drawString(font, label, x, cy - 11, NodeRenderer.CMN(), false);
                    var field = new EditBox(font, x, cy, width, 18, Component.empty());
                    field.setEditable(false);
                    ArGraphPresentation.reflect(field, row.getCompound("field"), 32);
                    field.render(g, mx, my, 0);
                } else if (row.contains("fraction")) {
                    int tick = Math.clamp(Math.round(row.getFloat("fraction") * 1000), 0, 1000);
                    var slider = new BlockSettingsControls.Slider(x, cy, width, ROW_H - 2,
                        Component.literal(label), 0, 1000, tick, ignored -> {});
                    slider.setFocused(row.getBoolean("focus"));
                    slider.render(g, mx, my, 0);
                } else {
                    BlockSettingsControls.button(g, font, Component.literal(label), x, cy, width, ROW_H - 2,
                        true, mx >= x && mx < x + width && my >= cy && my < cy + ROW_H - 2,
                        row.getBoolean("focus"), false);
                }
            }
        } finally {
            g.disableScissor();
        }
        if (content > height) {
            int offset = Math.clamp(tag.getInt("scroll"), 0, content - height);
            int thumb = Math.max(8, height * height / content);
            int pos = top + (height - thumb) * offset / (content - height);
            g.fill(x + w - SCROLLBAR_W, top, x + w, bottom, NodeRenderer.PBR());
            g.fill(x + w - SCROLLBAR_W, pos, x + w, pos + thumb, NodeRenderer.ACC());
        }
        BlockSettingsControls.button(g, font, Component.translatable("gui.create_schematic_compute.back"),
            x, bottom + 4, w, 18, true, mx >= x && mx < x + w && my >= bottom + 4 && my < bottom + 22, false, false);
    }

    private void drawScrollbar(GuiGraphics g) {
        if (scrollMax <= 0) return;
        int sx = x + w - SCROLLBAR_W;
        int thumb = Math.max(8, viewportH * viewportH / Math.max(1, contentH));
        int top = viewportTop + (viewportH - thumb) * scroll / Math.max(1, scrollMax);
        g.fill(sx, viewportTop, sx + SCROLLBAR_W, viewportBottom, NodeRenderer.PBR());
        g.fill(sx, top, sx + SCROLLBAR_W, top + thumb, NodeRenderer.ACC());
    }

    // ── 交互 / interaction ──

    boolean mouseClicked(double mx, double my, int btn) {
        dragged = null;
        if (back.mouseClicked(mx, my, btn)) return true;
        if (scrollMax > 0) {
            int rh = Math.max(8, viewportH * viewportH / Math.max(1, contentH));
            int rtop = viewportTop + (viewportH - rh) * scroll / Math.max(1, scrollMax);
            if (mx >= x + w - SCROLLBAR_W - 2 && mx <= x + w && my >= viewportTop && my <= viewportBottom) {
                if (my >= rtop && my < rtop + rh) {
                    sbDrag = true;
                    sbStartY = my;
                    sbStartOffset = scroll;
                } else {
                    scroll = Math.clamp(scroll + (my < rtop ? -viewportH : viewportH), 0, scrollMax);
                    layout(font, x, y, w, h);
                }
                return true;
            }
        }
        for (AbstractWidget widget : widgets)
            if (widget.mouseClicked(mx, my, btn)) {
                dragged = widget;
                return true;
            }
        return false;
    }

    boolean mouseDragged(double mx, double my, int btn, double dx, double dy) {
        if (sbDrag) {
            int rh = Math.max(8, viewportH * viewportH / Math.max(1, contentH));
            int track = Math.max(1, viewportH - rh);
            scroll = Math.clamp(sbStartOffset + (int) Math.round((my - sbStartY) * scrollMax / track),
                0, scrollMax);
            layout(font, x, y, w, h);
            return true;
        }
        // 只喂本次按下命中的控件：画布上的拖动（背景平移）不得顺带挪滑动条。
        // Feed only the widget this press hit: a canvas drag (background pan) must not
        // move a slider on the way.
        if (dragged != null) {
            dragged.mouseDragged(mx, my, btn, dx, dy);
            return true;
        }
        return false;
    }

    boolean mouseReleased(double mx, double my, int btn) {
        boolean consumed = sbDrag || dragged != null;
        sbDrag = false;
        if (dragged != null) {
            dragged.mouseReleased(mx, my, btn);
            dragged = null;
        }
        return consumed;
    }

    boolean scrollWheel(double mx, double my, double sy) {
        if (mx < x || mx > x + w || my < viewportTop || my > viewportBottom) return false;
        if (scrollMax <= 0) return true;
        scroll = Math.clamp(scroll - (int) Math.signum(sy) * 18, 0, scrollMax);
        layout(font, x, y, w, h);
        return true;
    }

    boolean keyPressed(int key, int sc, int mod) {
        if (key == 257) { // Enter = 结束输入 / Enter ends editing
            submit();
            return true;
        }
        for (EditBox field : fields)
            if (field.isFocused()) return field.keyPressed(key, sc, mod);
        return false;
    }

    boolean charTyped(char ch, int mod) {
        for (EditBox field : fields)
            if (field.isFocused()) return field.charTyped(ch, mod);
        return false;
    }

    /** 结束输入（Enter / 打开另一页前）。/ Ends editing (Enter / before opening another page). */
    void submit() {
        for (EditBox field : fields) field.setFocused(false);
    }
}
