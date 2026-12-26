package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.MonitorScreenGeometry;
import io.github.y15173334444.create_schematic_compute.client.renderer.MonitorScreenPreview;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * 侧栏「屏幕设置」页：窄页 + 纵向滚动；页顶钉 3D 线框预览，下方是分三段（尺寸 / 位置 / 姿态）
 * 的「滑块 + 精确输入」行，末尾一行虚像缩放，页底钉取消/应用。本地草稿制——页内改动只进草稿、
 * 3D 预览和 2D 画布的宽/长，「应用」才发包。
 * <p>The sidebar's Screen Settings page: the normal narrow width with vertical scrolling; a
 * wireframe 3D preview pinned at the top, then slider + exact-field rows in three groups (size /
 * position / attitude) closed by the virtual-image scale row, with Cancel/Apply pinned at the
 * foot. Draft-based — edits only reach the draft, the 3D preview and the 2D canvas's width and
 * length; Apply is the only path that ships.</p>
 */
final class MonitorSettingsPage {
    private static final String PREFIX = "gui.create_schematic_compute.monitor.";
    /** 预览固定高（内容整体滚动，不挤压控件）。 / Fixed preview height (content scrolls instead). */
    private static final int PREVIEW_H = 110;
    private static final int ROW_H = 24;
    private static final int HEADER_H = 16;
    private static final float DEFAULT_YAW = 45f;
    private static final float DEFAULT_PITCH = 35.26439f;

    private final DisplayToolsSource source;
    private final Runnable close;
    private final MonitorSliderRow[] rows = new MonitorSliderRow[MonitorSettingsMath.ROWS.length];
    private final List<AbstractWidget> widgets = new ArrayList<>();
    private final List<AbstractWidget> footer = new ArrayList<>();
    private BlockSettingsControls.Action applyButton;

    private float yaw = DEFAULT_YAW, pitch = DEFAULT_PITCH;
    private int x, y, w, h, previewBaseY, viewportTop, viewportBottom;
    private int contentH, scrollMax, scroll, contentW;
    private int laidOutW = -1, laidOutH = -1, laidOutX = -1, laidOutY = -1;
    private AbstractWidget focused, dragged;
    private boolean orbiting;
    private boolean sbDrag;
    private double sbStartY;
    private int sbStartOffset;

    MonitorSettingsPage(DisplayToolsSource source, Runnable close) {
        this.source = source;
        this.close = close;
        var font = Minecraft.getInstance().font;
        MonitorScreenGeometry current = source.screenGeometry();
        for (int i = 0; i < rows.length; i++) {
            var spec = MonitorSettingsMath.ROWS[i];
            rows[i] = new MonitorSliderRow(font, spec, Component.translatable(PREFIX + spec.key()), current.field(i),
                (value, valid) -> { syncPreview(); updateApply(); });
            widgets.add(rows[i].slider);
            widgets.add(rows[i].field);
        }
        footer.add(new BlockSettingsControls.Action(0, 0, 10, 20,
            Component.translatable("gui.create_schematic_compute.cancel"), false, button -> close.run()));
        applyButton = new BlockSettingsControls.Action(0, 0, 10, 20,
            Component.translatable(PREFIX + "settings_apply"), true, button -> submit());
        footer.add(applyButton);
        syncPreview();
    }

    /** 当前草稿（非法行按出厂值）/ the current draft (invalid rows fall back to the factory values). */
    private MonitorScreenGeometry geometry() {
        MonitorScreenGeometry out = MonitorScreenGeometry.DEFAULT;
        for (int i = 0; i < rows.length; i++) {
            if (rows[i].valid()) out = out.withField(i, rows[i].value());
        }
        return out;
    }

    void render(GuiGraphics g, Font font, int x, int y, int width, int height,
                double mx, double my, float pt) {
        if (width != laidOutW || height != laidOutH || x != laidOutX || y != laidOutY) layout(x, y, width, height);
        // 预览钉在页顶，下方控件区滚动：调参时画面始终可见。
        // The preview is pinned at the page top; the control area below scrolls, so the
        // preview stays visible while tuning.
        BlockState state = source.previewState();
        g.fill(x, previewBaseY, x + contentW, previewBaseY + PREVIEW_H, NodeRenderer.PINS());
        g.renderOutline(x, previewBaseY, contentW, PREVIEW_H, NodeRenderer.PBR());
        MonitorScreenPreview.render(g, x + 1, previewBaseY + 1, contentW - 2, PREVIEW_H - 2, state,
            geometry(), source.hudMode(), yaw, pitch, previewBaseY, previewBaseY + PREVIEW_H);
        g.drawCenteredString(font, I18n.get(PREFIX + "preview"), x + contentW / 2, previewBaseY + PREVIEW_H + 3,
            NodeRenderer.CT);
        g.drawString(font, I18n.get(PREFIX + "orbit_hint"), x, previewBaseY + PREVIEW_H + 15, NodeRenderer.CD, false);
        g.enableScissor(x, viewportTop, x + w, viewportBottom);
        try {
            for (var group : MonitorSettingsMath.GROUPS) {
                g.drawString(font, I18n.get(PREFIX + group.key()), x, headerY(group), NodeRenderer.CMN(), false);
            }
            for (AbstractWidget widget : widgets) widget.render(g, (int) mx, (int) my, pt);
        } finally {
            g.disableScissor();
        }
        drawScrollbar(g);
        for (AbstractWidget widget : footer) widget.render(g, (int) mx, (int) my, pt);
    }

    private int headerY(MonitorSettingsMath.Group group) {
        int above = 0;
        for (var other : MonitorSettingsMath.GROUPS) {
            if (other.firstRow() < group.firstRow()) above += HEADER_H;
        }
        return viewportTop - scroll + above + group.firstRow() * ROW_H + 4;
    }

    private void layout(int x, int y, int width, int height) {
        this.x = x; this.y = y; this.w = width; this.h = height;
        laidOutW = width; laidOutH = height; laidOutX = x; laidOutY = y;
        previewBaseY = y;
        viewportTop = y + PREVIEW_H + 28;
        viewportBottom = y + height - 24;
        contentH = MonitorSettingsMath.GROUPS.length * HEADER_H + rows.length * ROW_H;
        scrollMax = Math.max(0, contentH - (viewportBottom - viewportTop));
        scroll = Math.clamp(scroll, 0, scrollMax);
        contentW = width - (scrollMax > 0 ? 8 : 0);
        focused = null;
        sbDrag = false;
        orbiting = false;
        dragged = null;

        int headers = 0;
        for (int i = 0; i < rows.length; i++) {
            if (MonitorSettingsMath.groupAt(i) >= 0) headers++;
            rows[i].layout(x, viewportTop - scroll + headers * HEADER_H + i * ROW_H, contentW);
        }

        int half = (width - 6) / 2;
        int buttonY = y + height - 20;
        footer.get(0).setX(x);
        footer.get(0).setY(buttonY);
        footer.get(0).setWidth(half);
        applyButton.setX(x + half + 6);
        applyButton.setY(buttonY);
        applyButton.setWidth(half);
    }

    void mouseClicked(double mx, double my, int button) {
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
        // 控件只在视口内参与命中：滚出视口的行（几何上落在预览/页眉处）不得被点到。
        // Controls take hits inside the viewport only: rows scrolled past it (geometrically
        // up in the preview/heading band) must not be clickable.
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

    /** 只有真正在用预览转轨/拖控件/拖滚动条时才消费；否则放行。 / Consume only while orbiting,
     *  dragging a widget or the scrollbar; otherwise let the drag through. */
    boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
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

    boolean mouseReleased(double mx, double my, int button) {
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) return false;
        boolean consumed = sbDrag || orbiting || dragged != null;
        sbDrag = false;
        orbiting = false;
        if (dragged != null) dragged.mouseReleased(mx, my, button);
        dragged = null;
        return consumed;
    }

    /** 页内滚轮只滚动本页内容，返回 true 让身后画布不动。 / Wheel over the page scrolls its
     *  content and returns true so nothing behind it moves. */
    boolean scrollWheel(double mx, double my, double sy) {
        // 预览上的滚轮不滚动本页：预览是钉住的，滚轮一过它动滚动条像是点击穿透。
        // The wheel over the preview does not scroll the page: the preview is pinned, and
        // letting the wheel move the scrollbar read as the click falling through.
        if (inside(x, previewBaseY, contentW, PREVIEW_H, mx, my)) return true;
        maxScroll();
        if (scrollMax <= 0) return true;
        scrollTo(scroll + (sy > 0 ? -12 : 12));
        return true;
    }

    void keyPressed(int key, int scanCode, int modifiers) {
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

    void charTyped(char ch, int modifiers) {
        if (focused != null) focused.charTyped(ch, modifiers);
    }

    /** 应用：整组草稿交给宿主发包，随后回打开它的那一页。 / Apply: hand the whole draft to
     *  the host to ship, then return to the page that opened this one. */
    void submit() {
        if (!applyButton.active) return;
        source.applyScreenGeometry(geometry());
        discard();
        close.run();
    }

    /** 放弃草稿：撤销 2D 画布的宽/长预览覆写（可重复调用）。 / Drop the draft: clear the 2D
     *  canvas's width/length preview override (safe to call repeatedly). */
    void discard() {
        source.previewScreenSize(-1f, -1f);
    }

    /** 草稿的宽/长有效时驱动 2D 画布实时预览。 / While the draft's width and length are valid,
     *  they drive the 2D canvas's live preview. */
    private void syncPreview() {
        boolean ok = rows[0].valid() && rows[1].valid();
        source.previewScreenSize(ok ? rows[0].value() : -1f, ok ? rows[1].value() : -1f);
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

    void capturePanel(CompoundTag t) {
        t.putInt("scroll", scroll);
        t.putFloat("yaw", yaw);
        t.putFloat("pitch", pitch);
        for (int i = 0; i < rows.length; i++) t.put("row" + i, ArGraphPresentation.field(rows[i].field, 24));
    }

    void applyPanel(CompoundTag t) {
        if (scroll != t.getInt("scroll")) laidOutH = -1;
        scroll = Math.max(0, t.getInt("scroll"));
        yaw = ArGraphPresentation.coord(t.getFloat("yaw"));
        pitch = Math.clamp(ArGraphPresentation.coord(t.getFloat("pitch")), 5f, 85f);
        for (int i = 0; i < rows.length; i++) rows[i].reflectPanel(t.getCompound("row" + i));
        syncPreview();
        updateApply();
    }

    private void updateApply() {
        boolean valid = true;
        for (var row : rows) valid &= row.valid();
        applyButton.active = valid;
    }

    private static boolean inside(int x, int y, int w, int h, double mx, double my) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }
}
