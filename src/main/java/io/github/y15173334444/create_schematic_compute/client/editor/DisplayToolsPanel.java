package io.github.y15173334444.create_schematic_compute.client.editor;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import io.github.y15173334444.create_schematic_compute.graph.ScopedNode;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntPredicate;

/**
 * 「方块」页里的显示布局工具段：显示布局模式进行中时，同一页换装成这块面板，自上而下四段——
 * 操作行（返回方块设置、屏幕设置入口）、图层小标题、占满中间的图层列表（点击选中、拖拽排序、
 * 滚轮滚动）、钉在页底的「选中元素」段（缩放与旋转两行滑块 + 精确输入）。缩放/旋转即时生效：
 * 拖动滑块的过程中只改本地值，松手或输入框回车才发布局 op。无选中时两行置灰；选中元素被队友
 * 占用时同样置灰。
 * <p>The display-layout tools section inside the Block page: while the mode runs the same page
 * wears this panel, in four parts
 * from the top — the action rows (back to the Block settings, the Screen Settings entry), the
 * Layers heading, the layer list filling the middle (click to select, drag to reorder, wheel
 * to scroll) and the Selected element section pinned at the foot (scale and rotation as
 * slider + exact-field rows). Scale and rotation apply at once: while a slider moves only the
 * local value changes, and the layout op ships on release or when the field takes Enter. Both
 * rows grey out with no selection, and likewise while a teammate holds the element.</p>
 */
final class DisplayToolsPanel {
    private static final String PREFIX = "gui.create_schematic_compute.monitor.";
    private static final int ACTION_H = 18;
    private static final int ROW_H = 24;
    static final int HEADER_H = 16;
    /** 页底「选中元素」段的高：小标题 + 两行 + 下留白。 / The foot section's height: heading,
     *  two rows, bottom padding. */
    private static final int SELECTED_H = HEADER_H + 2 * ROW_H + 2;
    private static final int LIST_BOTTOM_GAP = 4;

    private final DisplayToolsSource source;
    private final BlockSettingsControls.Action back;
    private final BlockSettingsControls.Action settings;
    private final MonitorSliderRow scale;
    private final MonitorSliderRow rotation;
    /** Tab 轮转顺序：返回、设置、缩放滑块、缩放输入、旋转滑块、旋转输入。
     *  Tab order: back, settings, scale slider, scale field, rotation slider, rotation field. */
    private final List<AbstractWidget> widgets = new ArrayList<>();

    private int x, y, w, h, listY, listH, selectedY;
    private int laidOutW = -1, laidOutH = -1, laidOutX = -1, laidOutY = -1;
    private AbstractWidget focused, dragged;
    /** 已回显到行上的选中节点 id（MIN_VALUE = 尚未回显）。
     *  The selected node id last echoed into the rows (MIN_VALUE = nothing echoed yet). */
    private ScopedNode shownLayer;
    private int shownOwner = -1;
    private int shownId = Integer.MIN_VALUE;
    /** 有未提交的改动。 / Whether a row holds an uncommitted change. */
    private boolean scaleDirty, rotationDirty;
    private boolean spectator;

    void capturePanel(CompoundTag tag) {
        tag.putInt("layerOwner", shownOwner);
        tag.putInt("layer", shownId);
        tag.put("scaleText", ArGraphPresentation.field(scale.field, 24));
        tag.put("rotationText", ArGraphPresentation.field(rotation.field, 24));
    }

    void applyPanel(CompoundTag tag) {
        spectator = true;
        shownOwner = tag.contains("layerOwner") ? tag.getInt("layerOwner") : -1;
        shownId = tag.contains("layer") ? tag.getInt("layer") : -1;
        scale.reflectPanel(tag.getCompound("scaleText"));
        rotation.reflectPanel(tag.getCompound("rotationText"));
        boolean enabled = shownId >= 0 && !source.layerLocked(shownOwner, shownId);
        for (int i = 2; i < widgets.size(); i++) widgets.get(i).active = enabled;
    }

    DisplayToolsPanel(DisplayToolsSource source, Runnable backToBlock, Runnable openSettings) {
        this.source = source;
        var font = Minecraft.getInstance().font;
        // 返回行经侧栏出口：先落定本段、退模式，最后落回「方块」页（侧栏保持展开）。
        // The Back row goes through the sidebar's exit: settle this section, leave the mode,
        // then land on the Block page (the sidebar stays open).
        back = new BlockSettingsControls.Action(0, 0, 10, ACTION_H,
            Component.literal("← " + I18n.get(PREFIX + "back_block")), false, button -> backToBlock.run());
        settings = new BlockSettingsControls.Action(0, 0, 10, ACTION_H,
            Component.translatable(PREFIX + "settings_title"), false, button -> openSettings.run());
        scale = new MonitorSliderRow(font, MonitorSettingsMath.SCALE, Component.translatable(PREFIX + "scale"),
            MonitorSettingsMath.SCALE.min(), (value, valid) -> { scaleDirty = true; preview(); });
        rotation = new MonitorSliderRow(font, MonitorSettingsMath.ROTATION, Component.translatable(PREFIX + "rotation"),
            MonitorSettingsMath.ROTATION.min(), (value, valid) -> { rotationDirty = true; preview(); });
        widgets.add(back);
        widgets.add(settings);
        widgets.add(scale.slider);
        widgets.add(scale.field);
        widgets.add(rotation.slider);
        widgets.add(rotation.field);
    }

    /** 标题行的 y：复用原「选中元素」小标题那一行（selectedY + 4）。
     *  The heading row's y: reuses the original Selected-element title row (selectedY + 4). */
    static int selectionHintY(int selectedY) {
        return selectedY + 4;
    }

    /** 选中段标题行这一帧的内容：文案键与两行控件是否可用出自同一个判断，置灰不会与标题分叉；
     *  负 id 不查锁。
     *  What the Selected heading paints this frame: the text key and whether the two rows are
     *  enabled come from one decision, so the grey wash never disagrees with the heading;
     *  a negative id never asks the lock. */
    enum SelectionHint {
        NONE("selected_none", false), LOCKED("selected_locked", false), ELEMENT("selected_element", true);

        final String key;
        final boolean enabled;

        SelectionHint(String key, boolean enabled) {
            this.key = key;
            this.enabled = enabled;
        }

        static SelectionHint of(int id, IntPredicate locked) {
            if (id < 0) return NONE;
            return locked.test(id) ? LOCKED : ELEMENT;
        }
    }

    void render(GuiGraphics g, Font font, int x, int y, int width, int height,
                double mx, double my, float pt) {
        if (width != laidOutW || height != laidOutH || x != laidOutX || y != laidOutY) layout(x, y, width, height);
        // 切换选中会提交上一图层，旁观只画收到的输入框。
        // Selection changes can commit a previous layer. Spectators only paint supplied fields.
        if (!spectator) syncSelection();
        back.render(g, (int) mx, (int) my, pt);
        settings.render(g, (int) mx, (int) my, pt);

        int count = source.layerCount();
        g.drawString(font, I18n.get(PREFIX + "layers") + " (" + count + ")", x, listY - HEADER_H + 4,
            NodeRenderer.CMN(), false);
        // 列表裁在自己的矩形里：拖拽的幽灵行与落点线不压到上下两段。
        // The list is clipped to its own rect: the dragged ghost row and the drop line never
        // spill onto the sections above and below.
        g.enableScissor(x, listY, x + w, listY + listH);
        try {
            source.renderLayers(g, x, listY, w, listH, mx, my);
        } finally {
            g.disableScissor();
        }
        if (count == 0) {
            g.drawCenteredString(font, font.plainSubstrByWidth(I18n.get(PREFIX + "layers_empty"), Math.max(0, w - 4)),
                x + w / 2, listY + Math.max(0, listH / 2 - 4), NodeRenderer.CD);
        }

        // 标题行每帧只画一条（无选中 / 队友占用 / 正常三选一）：往下画会落进 selectedY + HEADER_H
        // 起的滑块行与置灰罩底下。
        // The heading paints exactly one line per frame (none selected / held by a teammate /
        // the element): anything lower lands under the slider rows and grey wash below HEADER_H.
        SelectionHint hint = SelectionHint.of(shownId, id -> source.layerLocked(shownOwner, id));
        String heading = I18n.get(PREFIX + hint.key);
        if (shownOwner >= 0 && shownId >= 0) heading = "#" + shownOwner + " › #" + shownId + "  " + heading;
        g.drawString(font, font.plainSubstrByWidth(heading, Math.max(0, w - 4)),
            x, selectionHintY(selectedY), switch (hint) {
                case LOCKED -> NodeRenderer.ERR();
                case NONE -> NodeRenderer.CD;
                case ELEMENT -> NodeRenderer.CMN();
            }, false);
        for (int i = 2; i < widgets.size(); i++) widgets.get(i).render(g, (int) mx, (int) my, pt);
        if (!hint.enabled) {
            // 置灰：滑块本身没有禁用态画法，罩一层半透明面板底。
            // Disabled: the slider has no disabled paint, so a translucent panel wash goes over it.
            g.fill(x, selectedY + HEADER_H, x + w, selectedY + HEADER_H + 2 * ROW_H - 6,
                NodeRenderer.withAlpha(NodeRenderer.PBG(), 0x99));
        }
    }

    private void layout(int x, int y, int width, int height) {
        this.x = x; this.y = y; this.w = width; this.h = height;
        laidOutW = width; laidOutH = height; laidOutX = x; laidOutY = y;
        back.setX(x);
        back.setY(y);
        back.setWidth(Math.max(10, width));
        settings.setX(x);
        settings.setY(y + ROW_H);
        settings.setWidth(Math.max(10, width));
        listY = y + 2 * ROW_H + HEADER_H;
        selectedY = y + height - SELECTED_H;
        listH = Math.max(0, selectedY - listY - LIST_BOTTOM_GAP);
        scale.layout(x, selectedY + HEADER_H, width);
        rotation.layout(x, selectedY + HEADER_H + ROW_H, width);
        focused = null;
        dragged = null;
    }

    /** 把当前的选中回显到两行上；选中换了就先提交上一个的改动。别人改了同一元素时，本端
     *  没有未提交改动的行跟随权威值。
     *  Echoes the current selection into the two rows, committing the previous element's
     *  pending change when the selection changes. When someone else changes the same element,
     *  a row without a pending change follows the authoritative value. */
    private void syncSelection() {
        var selected = source.selectedLayer();
        int id = selected == null ? -1 : selected.node().id;
        int owner = selected == null ? -1 : selected.ownerNodeId();
        if (id != shownId || owner != shownOwner) {
            commitPending();
            shownOwner = owner;
            shownId = id;
            scaleDirty = false;
            rotationDirty = false;
            if (id >= 0) {
                scale.reflect(source.layerScale(owner, id));
                rotation.reflect(MonitorSettingsMath.inTurns(source.layerRotation(owner, id)));
            }
        } else if (id >= 0) {
            float liveScale = source.layerScale(owner, id);
            float liveRotation = MonitorSettingsMath.inTurns(source.layerRotation(owner, id));
            if (!scaleDirty && liveScale != scale.value()) scale.reflect(liveScale);
            if (!rotationDirty && liveRotation != rotation.value()) rotation.reflect(liveRotation);
        }
        shownLayer = selected;
        boolean enabled = id >= 0 && !source.layerLocked(owner, id);
        for (int i = 2; i < widgets.size(); i++) widgets.get(i).active = enabled;
    }

    /** 拖动中的实时预览：只改本地值，不发包。 / Live preview while a slider moves: local only, no packet. */
    private void preview() {
        if (shownId < 0) return;
        source.setLayerScaleRotation(shownLayer,
            scale.valid() ? scale.value() : null,
            rotation.valid() ? rotation.value() : null,
            false);
    }

    /** 提交未落定的改动（松手、回车、换选中、离开页面）。无效的行不提交该字段。
     *  Commits pending changes (release, Enter, selection change, leaving the page). An
     *  invalid row leaves its field alone. */
    void commitPending() {
        if (shownId >= 0 && (scaleDirty || rotationDirty)) {
            source.setLayerScaleRotation(shownLayer,
                scaleDirty && scale.valid() ? scale.value() : null,
                rotationDirty && rotation.valid() ? rotation.value() : null,
                true);
        }
        scaleDirty = false;
        rotationDirty = false;
    }

    /** 离开页面前：提交改动、取消未落的排序。 / Before leaving the page: commit changes and
     *  cancel an unfinished reorder. */
    void leaving() {
        commitPending();
        source.cancelLayerDrag();
    }

    /** 点到页外：提交输入框里的改动并失焦。 / A click outside the page: commit the field's
     *  change and drop focus. */
    void defocus() {
        commitPending();
        focus(null);
    }

    boolean mouseClicked(double mx, double my, int button) {
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) return false;
        dragged = null;
        for (AbstractWidget widget : widgets) {
            if (widget.mouseClicked(mx, my, button)) {
                focus(widget);
                dragged = widget;
                return true;
            }
        }
        if (insideList(mx, my)) {
            boolean hit = source.layersClick(mx, my, button);
            if (hit) focus(null);
            return hit;
        }
        focus(null);
        return false;
    }

    /** 只有拖着控件或列表里的拖动才消费。 / Consume only while a widget or a list drag is held. */
    boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dragged != null) {
            dragged.mouseDragged(mx, my, button, dx, dy);
            return true;
        }
        return source.layersDrag(my);
    }

    boolean mouseReleased(double mx, double my, int button) {
        boolean consumed = false;
        if (dragged != null) {
            dragged.mouseReleased(mx, my, button);
            if (dragged == scale.slider || dragged == rotation.slider) commitPending();
            dragged = null;
            consumed = true;
        }
        return source.layersRelease() || consumed;
    }

    /** 页内滚轮只滚动图层列表，返回 true 让身后画布不动。 / Wheel over the page scrolls the
     *  layer list only and returns true so nothing behind it moves. */
    boolean scrollWheel(double mx, double my, double sy) {
        if (insideList(mx, my)) source.layersScroll(sy);
        return true;
    }

    void keyPressed(int key, int scanCode, int modifiers) {
        if (key == GLFW.GLFW_KEY_TAB) {
            int step = (modifiers & GLFW.GLFW_MOD_SHIFT) == 0 ? 1 : -1;
            int i = focused == null ? (step > 0 ? -1 : 0) : widgets.indexOf(focused);
            do { i = Math.floorMod(i + step, widgets.size()); } while (!widgets.get(i).active);
            focus(widgets.get(i));
            return;
        }
        if (focused == null) return;
        focused.keyPressed(key, scanCode, modifiers);
        boolean enter = key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER;
        // 输入框回车提交；滑块的方向键步进没有「松手」，每步直接提交。
        // Enter in a field commits; arrow steps on a slider have no release, so each step ships.
        if ((enter && (focused == scale.field || focused == rotation.field))
            || focused == scale.slider || focused == rotation.slider) {
            commitPending();
        }
    }

    void charTyped(char ch, int modifiers) {
        if (focused != null) focused.charTyped(ch, modifiers);
    }

    private boolean insideList(double mx, double my) {
        return mx >= x && mx < x + w && my >= listY && my < listY + listH;
    }

    private void focus(AbstractWidget widget) {
        if (focused == widget) return;
        // 离开输入框 = 这条编辑结束。 / Leaving a field ends that edit.
        if (focused == scale.field || focused == rotation.field) commitPending();
        if (focused != null) focused.setFocused(false);
        focused = widget;
        if (focused != null) focused.setFocused(true);
    }
}
