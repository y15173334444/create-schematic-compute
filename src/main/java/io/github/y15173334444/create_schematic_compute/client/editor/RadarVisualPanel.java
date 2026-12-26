package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.renderer.RadarBlockEntityRenderer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * 侧栏「视觉效果」页：窄页（与其它侧栏板块同宽）+ 纵向滚动；本地草稿 + 可拖动 3D 预览，
 * 应用才发增量。
 * The sidebar's Visual Effects page: the normal narrow sidebar width with vertical
 * scrolling; a local draft plus an orbitable 3D preview, and Apply is the only path that
 * ships the delta.
 */
public final class RadarVisualPanel {
    private static final int OFFSET_TICKS = 160; // ±16 格，0.1 步 / ±16 blocks in 0.1 steps
    private static final float DEFAULT_YAW = 45f;
    private static final float DEFAULT_PITCH = 35.26439f;
    /** 预览固定高（内容整体滚动，不再挤压控件）。 / Fixed preview height (content scrolls instead). */
    private static final int PREVIEW_H = 110;
    private static final int ROW_H = 24;

    private final RadarSettingsSource source;
    private final Runnable close;
    private final float[] original = new float[3];
    private final float[] offsets = new float[3];
    private final String[] drafts = new String[3];
    private final List<AbstractWidget> widgets = new ArrayList<>();
    private final List<AbstractWidget> footer = new ArrayList<>();
    private BlockSettingsControls.Action applyButton;

    private int style, scale;
    private float yaw = DEFAULT_YAW, pitch = DEFAULT_PITCH;
    private int x, y, w, h, previewBaseY, viewportTop, viewportBottom;
    private int contentH, scrollMax, scroll, contentW;
    private int laidOutW = -1, laidOutH = -1;
    private AbstractWidget focused, dragged;
    private boolean orbiting;
    private boolean sbDrag;
    private double sbStartY;
    private int sbStartOffset;

    public RadarVisualPanel(RadarSettingsSource source, Runnable close) {
        this.source = source;
        this.close = close;
        style = source.displayStyle();
        scale = Math.clamp(source.displayScale(), 1, 32);
        original[0] = source.displayX();
        original[1] = source.displayY();
        original[2] = source.displayZ();
        for (int i = 0; i < 3; i++) {
            offsets[i] = Float.isFinite(original[i]) ? original[i] : 0f;
            drafts[i] = Float.toString(offsets[i]);
        }
    }

    public void render(GuiGraphics g, Font font, int x, int y, int width, int height,
                       double mx, double my, float pt) {
        if (width != laidOutW || height != laidOutH || this.x != x || this.y != y) layout(font, x, y, width, height);
        if (panel != null) for (int i = 0; i < 3; i++) {
            var field = (BlockSettingsControls.NumberField) widgets.get(i * 2 + 3);
            ArGraphPresentation.reflect(field, panel.getCompound("row" + i), 24);
        }
        // 预览钉在页顶，下方控件区滚动：调参时画面始终可见。
        // The preview is pinned at the page top; the control area below scrolls, so the
        // preview stays visible while tuning.
        BlockState state = source.previewState();
        g.fill(x, previewBaseY, x + contentW, previewBaseY + PREVIEW_H, NodeRenderer.PINS());
        g.renderOutline(x, previewBaseY, contentW, PREVIEW_H, NodeRenderer.PBR());
        if (state != null) {
            RadarBlockEntityRenderer.renderPreview(g, x + 1, previewBaseY + 1, contentW - 2, PREVIEW_H - 2,
                state, style == 1, scale, offsets[0], offsets[1], offsets[2], yaw, pitch,
                previewBaseY, previewBaseY + PREVIEW_H);
        }
        g.drawCenteredString(font, tr("visual_preview"), x + contentW / 2, previewBaseY + PREVIEW_H + 3,
            NodeRenderer.CT);
        g.drawString(font, tr("visual_orbit_hint"), x, previewBaseY + PREVIEW_H + 15, NodeRenderer.CD, false);
        g.enableScissor(x, viewportTop, x + w, viewportBottom);
        try {
            for (AbstractWidget widget : widgets) widget.render(g, (int) mx, (int) my, pt);
        } finally {
            g.disableScissor();
        }
        drawScrollbar(g);
        for (AbstractWidget widget : footer) widget.render(g, (int) mx, (int) my, pt);
    }

    private void layout(Font font, int x, int y, int width, int height) {
        this.x = x; this.y = y; this.w = width; this.h = height;
        laidOutW = width; laidOutH = height;
        previewBaseY = y;
        viewportTop = y + PREVIEW_H + 28;
        viewportBottom = y + height - 24;
        contentH = 18 + 6 + 18 + 6 + 3 * ROW_H;
        scrollMax = Math.max(0, contentH - (viewportBottom - viewportTop));
        scroll = Math.clamp(scroll, 0, scrollMax);
        contentW = width - (scrollMax > 0 ? 8 : 0);
        widgets.clear();
        focused = null;
        sbDrag = false;

        int cy = viewportTop - scroll;
        widgets.add(new BlockSettingsControls.Action(x, cy, contentW, 18, styleLabel(), false,
            button -> { style = style == 0 ? 1 : 0; button.setMessage(styleLabel()); }));
        cy += 24;
        BlockSettingsControls.Slider scaleSlider = new BlockSettingsControls.Slider(
            x, cy, contentW, 18, tr("scale_value", scale), 1, 32, scale, n -> scale = n) {
            @Override protected void updateMessage() { setMessage(tr("scale_value", selected())); }
        };
        scaleSlider.reflect(scale);
        widgets.add(scaleSlider);
        cy += 24;

        String[] keys = {"offset_x", "offset_y", "offset_z"};
        String[] axes = {"X", "Y", "Z"};
        int fieldW = 58;
        for (int i = 0; i < 3; i++) {
            int axis = i;
            int rowY = cy + i * ROW_H;
            BlockSettingsControls.NumberField field = new BlockSettingsControls.NumberField(
                font, x + contentW - fieldW, rowY, fieldW, 18, tr(keys[i]));
            field.setMaxLength(24);
            field.setValue(drafts[i]);
            float initial = parse(drafts[i]);
            int sliderW = contentW - fieldW - 6;
            BlockSettingsControls.Slider slider = new BlockSettingsControls.Slider(
                x, rowY, sliderW, 18, Component.literal(axes[i]), -OFFSET_TICKS, OFFSET_TICKS,
                toTicks(Float.isFinite(initial) ? initial : offsets[i]), tick -> field.setValue(Float.toString(tick / 10f)));
            field.setResponder(text -> {
                drafts[axis] = text;
                float offset = parse(text);
                field.setValid(Float.isFinite(offset));
                if (Float.isFinite(offset)) {
                    offsets[axis] = offset;
                    slider.reflect(toTicks(offset));
                }
                updateApply();
            });
            field.setValid(Float.isFinite(initial));
            widgets.add(slider);
            widgets.add(field);
        }

        footer.clear();
        int buttonY = this.y + this.h - 20;
        int half = (width - 6) / 2;
        footer.add(new BlockSettingsControls.Action(x, buttonY, half, 20,
            Component.translatable("gui.create_schematic_compute.cancel"), false, button -> close.run()));
        applyButton = new BlockSettingsControls.Action(x + half + 6, buttonY, half, 20, tr("visual_apply"), true,
            button -> submit());
        footer.add(applyButton);
        updateApply();
    }

    public void mouseClicked(double mx, double my, int button) {
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) return;
        dragged = null;
        // 预览钉在页顶，点击优先：一律归转轨，绝不穿透到被滚上来的控件或下方滚动条。
        // The pinned preview takes the click first — orbit only, never falling through to
        // scrolled-up controls or the scrollbar below.
        if (inside(x, previewBaseY, contentW, PREVIEW_H, mx, my)) {
            orbiting = true;
            focus(null);
            return;
        }
        if (scrollMax > 0 && scrollbarRect().contains(mx, my)) {
            sbDrag = true;
            sbStartY = my;
            sbStartOffset = scroll;
            focus(null);
            return;
        }
        for (AbstractWidget widget : footer) {
            if (widget.mouseClicked(mx, my, button)) {
                focus(widget);
                return;
            }
        }
        // 控件只在视口内参与命中：滚出视口的行不得在预览/页眉带上被点到。
        // Controls take hits inside the viewport only: rows scrolled past it must not be
        // clickable in the preview/heading band.
        if (my >= viewportTop && my < viewportBottom) {
            for (AbstractWidget widget : widgets) {
                if (widget.mouseClicked(mx, my, button)) {
                    focus(widget);
                    dragged = widget;
                    return;
                }
            }
        }
        focus(null);
    }

    /** 只有真正在用预览转轨/拖控件/拖滚动条时才消费；否则放行画布拖拽。
     *  Consume only while orbiting, dragging a widget or the scrollbar; otherwise let
     *  canvas drags through. */
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (sbDrag) {
            int trackH = viewportBottom - viewportTop;
            int thumbH = EditorSettingsScroll.thumbHeight(trackH, contentH, trackH);
            scrollTo(EditorSettingsScroll.dragOffset(sbStartY, my, sbStartOffset, trackH - thumbH, scrollMax));
            return true;
        }
        if (orbiting) {
            yaw += (float) dx * 0.6f;
            pitch = Math.clamp(pitch + (float) dy * 0.6f, 5f, 85f);
            return true;
        }
        if (dragged != null) {
            dragged.mouseDragged(mx, my, button, dx, dy);
            return true;
        }
        return false;
    }

    public boolean mouseReleased(double mx, double my, int button) {
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) return false;
        boolean consumed = sbDrag || orbiting || dragged != null;
        sbDrag = false;
        orbiting = false;
        if (dragged != null) dragged.mouseReleased(mx, my, button);
        dragged = null;
        return consumed;
    }

    /** 页内滚轮只滚动本页内容，返回 true 让画布不缩放。 / Wheel over the page scrolls
     *  its content and returns true so the canvas never zooms. */
    public boolean scrollWheel(double mx, double my, double sy) {
        // 预览上的滚轮不滚动本页（钉住的预览一动滚动条就像点击穿透）。
        // The wheel over the preview does not scroll the page (a pinned preview moving the
        // scrollbar read as the click falling through).
        if (inside(x, previewBaseY, contentW, PREVIEW_H, mx, my)) return true;
        maxScroll();
        if (scrollMax <= 0) return true;
        scrollTo(scroll + (sy > 0 ? -12 : 12));
        return true;
    }

    public void keyPressed(int key, int scanCode, int modifiers) {
        if (key == GLFW.GLFW_KEY_TAB) {
            List<AbstractWidget> all = new ArrayList<>(widgets);
            all.addAll(footer);
            int step = (modifiers & GLFW.GLFW_MOD_SHIFT) == 0 ? 1 : -1;
            int i = focused == null ? (step > 0 ? -1 : 0) : all.indexOf(focused);
            do { i = Math.floorMod(i + step, all.size()); } while (!all.get(i).active);
            focus(all.get(i));
            ensureVisible(all.get(i));
        } else if (focused != null) {
            focused.keyPressed(key, scanCode, modifiers);
        }
    }

    public void charTyped(char ch, int modifiers) {
        if (focused != null) focused.charTyped(ch, modifiers);
    }

    public void submit() {
        if (applyButton != null && !applyButton.active) return;
        float x = parse(drafts[0]), y = parse(drafts[1]), z = parse(drafts[2]);
        if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z)) return;
        source.applyVisual(
            style == source.displayStyle() ? null : style,
            scale == source.displayScale() ? null : scale,
            Float.compare(x, original[0]) == 0 ? null : x,
            Float.compare(y, original[1]) == 0 ? null : y,
            Float.compare(z, original[2]) == 0 ? null : z);
        close.run();
    }

    private void maxScroll() {
        scrollMax = Math.max(0, contentH - (viewportBottom - viewportTop));
    }

    private void scrollTo(int target) {
        maxScroll();
        int clamped = Math.clamp(target, 0, scrollMax);
        int delta = clamped - scroll;
        if (delta == 0) return;
        scroll = clamped;
        for (AbstractWidget widget : widgets) widget.setY(widget.getY() - delta);
    }

    private void ensureVisible(AbstractWidget widget) {
        if (footer.contains(widget)) return;
        int top = viewportTop, bottom = viewportBottom;
        if (widget.getY() < top) scrollTo(scroll - (top - widget.getY()));
        else if (widget.getY() + widget.getHeight() > bottom) {
            scrollTo(scroll + widget.getY() + widget.getHeight() - bottom);
        }
    }

    private void drawScrollbar(GuiGraphics g) {
        maxScroll();
        if (scrollMax <= 0) return;
        int trackY = viewportTop, trackH = viewportBottom - viewportTop;
        int thumbH = EditorSettingsScroll.thumbHeight(trackH, contentH, trackH);
        int thumbY = EditorSettingsScroll.thumbY(trackY, trackH, thumbH, scroll, scrollMax);
        int bx = x + w - EditorSettingsScroll.WIDTH;
        g.fill(bx, trackY, bx + EditorSettingsScroll.WIDTH, trackY + trackH, NodeRenderer.PINS());
        g.fill(bx, thumbY, bx + EditorSettingsScroll.WIDTH, thumbY + thumbH, NodeRenderer.ACC());
    }

    private BlockSettingsControls.Rect scrollbarRect() {
        int trackH = viewportBottom - viewportTop;
        return new BlockSettingsControls.Rect(x + w - EditorSettingsScroll.WIDTH, viewportTop,
            EditorSettingsScroll.WIDTH, trackH);
    }

    private void focus(AbstractWidget widget) {
        if (focused != null) focused.setFocused(false);
        focused = widget;
        if (focused != null) focused.setFocused(true);
    }

    private CompoundTag panel;

    void capturePanel(CompoundTag tag) {
        tag.putInt("scroll", scroll);
        tag.putInt("style", style);
        tag.putInt("scale", scale);
        tag.putFloat("yaw", yaw);
        tag.putFloat("pitch", pitch);
        for (int i = 0; i < 3; i++) {
            tag.putFloat("offset" + i, offsets[i]);
            if (widgets.size() > i * 2 + 3 && widgets.get(i * 2 + 3) instanceof BlockSettingsControls.NumberField field)
                tag.put("row" + i, ArGraphPresentation.field(field, 24));
        }
    }

    void applyPanel(CompoundTag tag) {
        panel = tag;
        yaw = ArGraphPresentation.coord(tag.getFloat("yaw"));
        pitch = Math.clamp(ArGraphPresentation.coord(tag.getFloat("pitch")), 5f, 85f);
        int nextScale = Math.clamp(tag.getInt("scale"), 1, 32);
        int nextStyle = tag.getInt("style") == 1 ? 1 : 0;
        if (scroll != tag.getInt("scroll") || nextStyle != style || nextScale != scale) laidOutH = -1;
        scroll = Math.max(0, tag.getInt("scroll"));
        scale = nextScale;
        style = nextStyle;
        for (int i = 0; i < 3; i++) {
            String value = ArGraphPresentation.limit(tag.getCompound("row" + i).getString("text"), 24);
            if (!drafts[i].equals(value)) laidOutH = -1;
            drafts[i] = value;
            offsets[i] = ArGraphPresentation.coord(tag.getFloat("offset" + i));
        }
    }

    private void updateApply() {
        if (applyButton == null) return;
        applyButton.active = Float.isFinite(parse(drafts[0])) && Float.isFinite(parse(drafts[1]))
            && Float.isFinite(parse(drafts[2]));
    }

    private Component styleLabel() {
        return tr("style_value", tr(style == 1 ? "style_holo" : "style_classic"));
    }

    private static boolean inside(int x, int y, int w, int h, double mx, double my) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private static float parse(String text) {
        try { return Float.parseFloat(text); }
        catch (NumberFormatException e) { return Float.NaN; }
    }

    private static int toTicks(float offset) { return Math.clamp(Math.round(offset * 10f), -OFFSET_TICKS, OFFSET_TICKS); }

    private static Component tr(String key, Object... args) {
        return Component.translatable("gui.create_schematic_compute.radar." + key, args);
    }
}
