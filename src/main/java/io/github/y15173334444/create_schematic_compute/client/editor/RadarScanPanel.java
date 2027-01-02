package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.EditorTheme;
import io.github.y15173334444.create_schematic_compute.client.renderer.RadarBlockEntityRenderer;
import io.github.y15173334444.create_schematic_compute.graph.EvalSnapshot;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.ScopedNode;
import io.github.y15173334444.create_schematic_compute.radar.TargetAssignment;
import net.minecraft.client.Minecraft;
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
 * 侧栏「扫描设置」页：窄页 + 纵向滚动；扫描范围与最小锁定距离都是「滑块 + 输入框」
 * 双向同步，两者同时驱动本地 3D 预览；保存才发包。
 * The sidebar's Scan Settings page: the normal narrow width with vertical scrolling;
 * scan range and minimum lock distance are slider + text field in two-way sync, both
 * feeding the local 3D preview, and only Save ships.
 */
public final class RadarScanPanel {
    private static final int RANGE_MIN = 1, RANGE_MAX = 128;
    private static final int LOCK_TICKS = 1280; // 0..128 格，0.1 步 / 0..128 blocks in 0.1 steps
    private static final int PREVIEW_H = 110;
    private static final int ROW_H = 24;
    private static final int TARGET_H = 15;
    private static final String RADAR = "gui.create_schematic_compute.radar.";

    private final RadarSettingsSource source;
    private final Runnable close;
    private final List<AbstractWidget> widgets = new ArrayList<>();
    private final List<AbstractWidget> footer = new ArrayList<>();
    private final BlockSettingsControls.NumberField rangeField;
    private final BlockSettingsControls.NumberField lockField;
    private final BlockSettingsControls.Slider rangeSlider;
    private final BlockSettingsControls.Slider lockSlider;
    private final BlockSettingsControls.Action saveButton;

    private int range;
    private float lockDistance;
    private int x, y, w, h, previewBaseY, viewportTop, viewportBottom;
    private int contentH, scrollMax, scroll, contentW;
    private int laidOutW = -1, laidOutH = -1;
    private AbstractWidget focused, dragged;
    private boolean sbDrag;
    private double sbStartY;
    private int sbStartOffset;

    public RadarScanPanel(RadarSettingsSource source, Runnable close) {
        this.source = source;
        this.close = close;
        range = Math.clamp(source.scanRange(), RANGE_MIN, RANGE_MAX);
        lockDistance = Float.isFinite(source.lockDistance())
            ? Math.max(0f, Math.min(LOCK_TICKS / 10f, source.lockDistance())) : 0f;
        rangeField = new BlockSettingsControls.NumberField(Minecraft.getInstance().font, 0, 0, 62, 18,
            Component.translatable("gui.create_schematic_compute.radar.scan_range"));
        rangeField.setMaxLength(10);
        rangeField.setValue(Integer.toString(range));
        rangeSlider = new BlockSettingsControls.Slider(0, 0, 10, 18, Component.translatable(
            "gui.create_schematic_compute.radar.scan_range"), RANGE_MIN, RANGE_MAX, range, n -> {
            range = n;
            rangeField.setValue(Integer.toString(n));
        }) {
            @Override protected void updateMessage() {
                setMessage(Component.translatable("gui.create_schematic_compute.radar.scan_range"));
            }
        };
        rangeField.setResponder(text -> {
            Integer parsed = parseRange(text);
            rangeField.setValid(parsed != null);
            if (parsed != null) {
                range = parsed;
                rangeSlider.reflect(parsed);
                updateSave();
            }
        });
        rangeField.setValid(true);

        lockField = new BlockSettingsControls.NumberField(Minecraft.getInstance().font, 0, 0, 62, 18,
            Component.translatable("gui.create_schematic_compute.radar.scan_min_lock"));
        lockField.setMaxLength(24);
        lockField.setValue(Float.toString(lockDistance));
        lockSlider = new BlockSettingsControls.Slider(0, 0, 10, 18, Component.translatable(
            "gui.create_schematic_compute.radar.scan_min_lock"), 0, LOCK_TICKS, toTicks(lockDistance), tick -> {
            lockDistance = tick / 10f;
            lockField.setValue(Float.toString(lockDistance));
        }) {
            @Override protected void updateMessage() {
                setMessage(Component.translatable("gui.create_schematic_compute.radar.scan_min_lock"));
            }
        };
        lockField.setResponder(text -> {
            Float parsed = parseLock(text);
            lockField.setValid(parsed != null);
            if (parsed != null) {
                lockDistance = parsed;
                lockSlider.reflect(toTicks(parsed));
                updateSave();
            }
        });
        lockField.setValid(true);

        saveButton = new BlockSettingsControls.Action(0, 0, 10, 20,
            Component.translatable("gui.create_schematic_compute.save"), true, button -> submit());
    }

    public void render(GuiGraphics g, Font font, int x, int y, int width, int height,
                       double mx, double my, float pt, GraphEditor.Host host) {
        var targets = Targets.read(host);
        int totalHeight = 2 * ROW_H + TARGET_H * (1 + targets.outputs().size());
        if (width != laidOutW || height != laidOutH || this.x != x || this.y != y || contentH != totalHeight) {
            contentH = totalHeight;
            layout(x, y, width, height);
        }
        // 预览钉在页顶，扫描说明叠在预览框内，下方只剩控件区滚动。
        // The preview is pinned at the page top; the legend overlays the preview box and
        // only the controls below scroll.
        BlockState state = source.previewState();
        g.fill(x, previewBaseY, x + contentW, previewBaseY + PREVIEW_H, NodeRenderer.PINS());
        g.renderOutline(x, previewBaseY, contentW, PREVIEW_H, NodeRenderer.PBR());
        if (state != null) {
            RadarBlockEntityRenderer.renderScanPreview(g, x + 1, previewBaseY + 1, contentW - 2, PREVIEW_H - 2,
                state, range, lockDistance, previewBaseY, previewBaseY + PREVIEW_H);
        }
        boolean radiusOffscreen = RadarBlockEntityRenderer.isScanLockRadiusOffscreen(range, lockDistance);
        String caption = Component.translatable(radiusOffscreen
            ? "gui.create_schematic_compute.radar.scan_radius_offscreen"
            : "gui.create_schematic_compute.radar.scan_sample_targets").getString();
        g.drawCenteredString(font, font.plainSubstrByWidth(caption, contentW), x + contentW / 2,
            previewBaseY + PREVIEW_H + 3, EditorTheme.get().textBright());
        drawLegendOverlay(g, font);
        g.enableScissor(x, viewportTop, x + w, viewportBottom);
        try {
            for (AbstractWidget widget : widgets) widget.render(g, (int) mx, (int) my, pt);
            drawTargets(g, font, targets);
        } finally {
            g.disableScissor();
        }
        drawScrollbar(g);
        for (AbstractWidget widget : footer) widget.render(g, (int) mx, (int) my, pt);
    }

    /** 普通屏与 AR 的分配表都读宿主根图和服务端快照，草稿预览不改变实测值。
     *  Both screens and AR read the root graph and server snapshot, independent of the preview draft. */
    record Targets(NodeGraph root, List<ScopedNode> outputs, EvalSnapshot snapshot) {
        static Targets read(GraphEditor.Host host) {
            var root = host.getGraph();
            var snapshot = host.isRunning() ? host.getCachedEvalSnapshot() : null;
            return new Targets(root, TargetAssignment.outputs(root), snapshot == null ? EvalSnapshot.EMPTY : snapshot);
        }

        int entityId(ScopedNode output) {
            int owner = output.ownerNodeId(), id = output.node().id;
            // 3 号输出为实体编号。零表示未分配，结构的负编号有效。
            // Pin 3 carries the entity ID. Zero is unassigned and negative structure IDs are valid.
            float value = owner == -1 ? snapshot.get(id, 3) : snapshot.getSub(owner, id, 3);
            return Float.isFinite(value) ? (int) value : 0;
        }

        String ownerName(ScopedNode output) {
            var owner = root.findNode(output.ownerNodeId());
            return owner == null || owner.displayText == null ? "" : owner.displayText.strip();
        }
    }

    private void drawTargets(GuiGraphics g, Font font, Targets targets) {
        int top = viewportTop + 2 * ROW_H - scroll;
        int right = x + contentW - 3;
        var theme = EditorTheme.get();
        var outputs = targets.outputs();
        if (top + TARGET_H > viewportTop && top < viewportBottom) {
            var heading = Component.translatable(RADAR + "target_outputs", outputs.size());
            var entity = Component.translatable(RADAR + "target_entity");
            g.drawString(font, heading, x + 3, top + 3, theme.textBright(), false);
            g.drawString(font, entity, right - font.width(entity), top + 3, theme.textBright(), false);
        }
        top += TARGET_H;
        int first = Math.max(0, (viewportTop - top) / TARGET_H);
        for (int i = first; i < outputs.size(); i++) {
            int rowY = top + i * TARGET_H;
            if (rowY >= viewportBottom) break;
            var output = outputs.get(i);
            int owner = output.ownerNodeId();
            String scope = owner == -1 ? Component.translatable(RADAR + "target_main").getString()
                : Component.translatable(RADAR + "target_owner", owner).getString() + " " + targets.ownerName(output);
            String label = "#" + output.node().id + "  " + scope;
            int id = targets.entityId(output);
            String entity = id == 0 ? "—" : Integer.toString(id);
            int entityX = right - font.width(entity);
            if ((i & 1) == 0) g.fill(x, rowY, x + contentW, rowY + TARGET_H, theme.insetBg());
            g.drawString(font, EditorSettingsChrome.fit(font, label, entityX - x - 8), x + 3, rowY + 3,
                theme.text(), false);
            g.drawString(font, entity, entityX, rowY + 3, id == 0 ? theme.textMuted() : theme.textBright(), false);
        }
    }

    /** 扫描说明叠在预览框内（左下角、半透明底），调参时与画面同屏。 / The scan legend
     *  overlays the preview box (translucent backdrop) so it stays with the picture while tuning. */
    private void drawLegendOverlay(GuiGraphics g, Font font) {
        String[] labels = new String[LEGEND_KEYS.length];
        int maxW = 0;
        for (int i = 0; i < LEGEND_KEYS.length; i++) {
            labels[i] = Component.translatable(
                "gui.create_schematic_compute.radar." + LEGEND_KEYS[i]).getString();
            maxW = Math.max(maxW, font.width(labels[i]));
        }
        maxW = Math.min(maxW, contentW - 30);
        int boxW = Math.min(contentW - 6, 8 + 5 + 3 + maxW + 4);
        int boxH = LEGEND_KEYS.length * 10 + 4;
        int bx = x + 3, by = previewBaseY + 3;
        g.fill(bx, by, bx + boxW, by + boxH, NodeRenderer.withAlpha(NodeRenderer.PBG(), 0xD8));
        g.renderOutline(bx, by, boxW, boxH, NodeRenderer.PBR());
        for (int i = 0; i < LEGEND_KEYS.length; i++) {
            int ly = by + 2 + i * 10;
            g.fill(bx + 4, ly + 1, bx + 9, ly + 6, LEGEND_COLORS[i]);
            g.drawString(font, font.plainSubstrByWidth(labels[i], maxW), bx + 12, ly, EditorTheme.get().textBright(), false);
        }
    }

    private void layout(int x, int y, int width, int height) {
        this.x = x; this.y = y; this.w = width; this.h = height;
        laidOutW = width; laidOutH = height;
        previewBaseY = y;
        viewportTop = y + PREVIEW_H + 14;
        viewportBottom = y + height - 24;
        scrollMax = Math.max(0, contentH - (viewportBottom - viewportTop));
        scroll = Math.clamp(scroll, 0, scrollMax);
        contentW = width - (scrollMax > 0 ? 8 : 0);
        widgets.clear();
        // 增删目标导致重新布局时，保留正在编辑的输入框。
        // Keep the active field when target changes resize the list.
        if (footer.contains(focused)) focus(null);
        sbDrag = false;

        int cy = viewportTop - scroll;
        int fieldW = 58;
        int sliderW = contentW - fieldW - 6;
        rangeField.setX(x + contentW - fieldW);
        rangeField.setY(cy);
        rangeSlider.setX(x);
        rangeSlider.setY(cy);
        rangeSlider.setWidth(sliderW);
        widgets.add(rangeSlider);
        widgets.add(rangeField);
        cy += ROW_H;
        lockField.setX(x + contentW - fieldW);
        lockField.setY(cy);
        lockSlider.setX(x);
        lockSlider.setY(cy);
        lockSlider.setWidth(sliderW);
        widgets.add(lockSlider);
        widgets.add(lockField);

        footer.clear();
        int buttonY = this.y + this.h - 20;
        int half = (width - 6) / 2;
        footer.add(new BlockSettingsControls.Action(x, buttonY, half, 20,
            Component.translatable("gui.create_schematic_compute.back"), false, button -> close.run()));
        saveButton.setX(x + half + 6);
        saveButton.setY(buttonY);
        saveButton.setWidth(half);
        footer.add(saveButton);
        updateSave();
    }

    /** 图例键与颜色（与预览同源）。 / Legend keys and colours (same source as the preview). */
    private static final String[] LEGEND_KEYS = {
        "scan_legend_volume", "scan_legend_radius", "scan_legend_outside", "scan_legend_near", "scan_legend_eligible"
    };

    private static final int[] LEGEND_COLORS = {
        RadarBlockEntityRenderer.SCAN_VOLUME_COLOR,
        RadarBlockEntityRenderer.LOCK_RADIUS_COLOR,
        RadarBlockEntityRenderer.SCAN_OUTSIDE_COLOR,
        RadarBlockEntityRenderer.SCAN_TOO_NEAR_COLOR,
        RadarBlockEntityRenderer.SCAN_ELIGIBLE_COLOR,
    };

    public void mouseClicked(double mx, double my, int button) {
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) return;
        dragged = null;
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

    /** 只有拖着控件/滚动条时才消费。 / Consume only while a widget or the scrollbar is dragged. */
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (sbDrag) {
            int trackH = viewportBottom - viewportTop;
            int thumbH = EditorSettingsScroll.thumbHeight(trackH, contentH, trackH);
            scrollTo(EditorSettingsScroll.dragOffset(sbStartY, my, sbStartOffset, trackH - thumbH, scrollMax));
            return true;
        }
        if (dragged == null) return false;
        dragged.mouseDragged(mx, my, button, dx, dy);
        return true;
    }

    public boolean mouseReleased(double mx, double my, int button) {
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) return false;
        boolean consumed = sbDrag || dragged != null;
        sbDrag = false;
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
        if (x <= mx && mx < x + contentW && previewBaseY <= my && my < previewBaseY + PREVIEW_H) return true;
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
        if (!saveButton.active) return;
        source.applyScan(Math.clamp(range, RANGE_MIN, RANGE_MAX), Math.max(0f, lockDistance));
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

    void capturePanel(CompoundTag tag) {
        tag.putInt("scroll", scroll);
        tag.putInt("range", range);
        tag.putFloat("distance", lockDistance);
        tag.put("rangeField", ArGraphPresentation.field(rangeField, 10));
        tag.put("lockField", ArGraphPresentation.field(lockField, 24));
    }

    // 非法数字草稿继续显示上次有效的预览，不调用 source.applyScan。
    // An invalid draft keeps its last valid preview and never invokes source.applyScan.
    void applyPanel(CompoundTag tag) {
        if (scroll != tag.getInt("scroll")) laidOutH = -1;
        scroll = Math.max(0, tag.getInt("scroll"));
        range = Math.clamp(tag.getInt("range"), RANGE_MIN, RANGE_MAX);
        lockDistance = Math.clamp(ArGraphPresentation.coord(tag.getFloat("distance")), 0f, LOCK_TICKS / 10f);
        rangeSlider.reflect(range);
        lockSlider.reflect(toTicks(lockDistance));
        ArGraphPresentation.reflect(rangeField, tag.getCompound("rangeField"), 10);
        ArGraphPresentation.reflect(lockField, tag.getCompound("lockField"), 24);
        updateSave();
    }

    private void updateSave() {
        saveButton.active = parseRange(rangeField.getValue()) != null && parseLock(lockField.getValue()) != null;
    }

    private static Integer parseRange(String text) {
        try { return Math.clamp(Integer.parseInt(text.trim()), RANGE_MIN, RANGE_MAX); }
        catch (NumberFormatException ignored) { return null; }
    }

    private static Float parseLock(String text) {
        try {
            float value = Float.parseFloat(text);
            return Float.isFinite(value) ? Math.max(0f, Math.min(LOCK_TICKS / 10f, value)) : null;
        } catch (NumberFormatException ignored) { return null; }
    }

    private static int toTicks(float lockDistance) {
        return Math.clamp(Math.round(lockDistance * 10f), 0, LOCK_TICKS);
    }
}
