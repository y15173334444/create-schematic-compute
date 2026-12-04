package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.colorpicker.ColorPickerWidget;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.HexFormat;

import static io.github.y15173334444.create_schematic_compute.client.editor.EditorSettingsChrome.*;
import static io.github.y15173334444.create_schematic_compute.client.editor.EditorSettingsColorsLayout.Rect;

/** 颜色工作区：调色板只编辑草稿，唯一的持久化入口是保存按钮。 / The picker edits the draft; only Save persists it. */
final class EditorSettingsColorsTab {
    private static final String PREFIX = "gui.create_schematic_compute.settings.colors.";
    private static final int SCROLL_STEP = 24;
    private static final EditorSettingsColorGroup[] GROUPS = EditorSettingsColorGroup.values();
    private static final HexFormat HEX = HexFormat.of().withUpperCase();
    private EditorSettingsColorGroup group = EditorSettingsColorGroup.SYSTEM;
    private boolean showPreview;
    private boolean pickerVisible;

    private final EditorSettingsHost h;
    private final EditorSettingsColorDraft draft;
    private ColorPickerWidget picker;
    private int selection = -1;
    private int listScroll, pickerScroll, previewScroll;
    private Drag drag;

    private enum Target { LIST_TRACK, PICKER_TRACK, PREVIEW_TRACK, PICKER }
    private record Drag(Target target, double startY, int startOffset) { }
    private record Labels(String defaults, String revert, String save, String back, String edit) {
        static Labels read() {
            return new Labels(text("defaults"), text("revert"), text("save"), text("close_picker"), text("edit"));
        }
    }

    EditorSettingsColorsTab(EditorSettingsHost h, EditorSettingsColorDraft draft) {
        this.h = h;
        this.draft = draft;
    }

    void render(GuiGraphics g, int mx, int my, int left, int right) {
        Labels labels = Labels.read();
        EditorSettingsColorsLayout l = layout(left, right, labels);
        pickerVisible = placePicker(l);
        fill(g, new Rect(l.heading().x(), l.heading().y() + 1, Math.min(3, l.heading().w()), 10), EditorSettingsChrome.accentBright());
        String tooltip = label(g, insetX(l.heading(), 8, 0), text("heading"), EditorSettingsChrome.textBright(), mx, my);
        tooltip = prefer(tooltip, button(g, l.previewToggle(), previewLabel(), true, showPreview, mx, my));
        for (var category : GROUPS) {
            tooltip = prefer(tooltip, button(g, groupButton(l, category), text(category.key), true,
                category == group, mx, my));
        }
        Rect preview = l.preview();
        if (preview.w() > 0 && preview.h() > 0) {
            var viewport = previewViewport(preview);
            Rect canvas = viewport.canvas();
            fill(g, preview, EditorSettingsChrome.panelBg());
            int hoveredSlot = previewSlot(viewport, mx, my);
            EditorSettingsNodePreview.render(g, canvas.x(), canvas.y(), canvas.w(), canvas.h(), viewport.offset(), hoveredSlot, selection);
            scrollbar(g, viewport.track(), viewport.thumb(), mx, my);
            String hint = hoveredSlot >= 0 ? text("click_part", colorName(hoveredSlot))
                : selection >= 0 ? colorName(selection) : text("pick_part_hint");
            tooltip = prefer(tooltip, label(g, new Rect(preview.x() + 6, preview.y(), Math.max(0, preview.w() - 12),
                canvas.y() - preview.y()), hint, hoveredSlot >= 0 ? EditorSettingsChrome.accentBright() : EditorSettingsChrome.textMuted(), mx, my));
            if (hoveredSlot >= 0) tooltip = hint;
            if (canvas.y() > preview.y()) g.fill(preview.x(), preview.y(), preview.right(), preview.y() + 1, EditorSettingsChrome.sysBorder());
        }

        for (int i = 0; i < l.visibleRows(); i++) {
            int index = group.slot(listScroll + i);
            Rect row = l.row(i);
            boolean selected = index == selection;
            boolean hovered = row.contains(mx, my);
            panel(g, row.x(), row.y(), row.w(), row.h(), selected, hovered);
            int color = draft.color(index);
            int size = Math.min(15, row.h() - 4);
            boolean showSwatch = row.w() >= size + 20;
            if (showSwatch) {
                swatch(g, new Rect(row.x() + 6, row.y() + (row.h() - size) / 2, size, size), color);
            }
            int nameX = row.x() + (showSwatch ? size + 11 : 4);
            int editW = buttonWidth(labels.edit());
            int editX = row.right() - editW - 3;
            boolean showEdit = editX - nameX >= 68 && row.h() >= 18;
            if (showEdit) button(g, new Rect(editX, row.y() + 2, editW, row.h() - 4), labels.edit(), true, false, mx, my);
            int nameRight = showEdit ? editX - 5 : row.right() - 5;
            String name = colorName(index);
            String hex = hovered || nameRight - nameX >= 150 ? "#" + HEX.toHexDigits(color) : null;
            if (hex != null) {
                int hexW = h.font().width(hex);
                if (nameRight - nameX >= hexW + h.font().width(name) + 12) {
                    label(g, new Rect(nameRight - hexW, row.y(), hexW, row.h()), hex, EditorSettingsChrome.textMuted(), mx, my);
                    nameRight -= hexW + 12;
                }
            }
            label(g, new Rect(nameX, row.y(), nameRight - nameX, row.h()), name, EditorSettingsChrome.textBright(), mx, my);
            if (hovered) tooltip = name + "  ·  " + hex;
        }
        scrollbar(g, l.listTrack(), l.listThumb(listScroll), mx, my);

        Rect dock = l.dock();
        if (picker != null && dock.w() > 0 && dock.h() > 0) {
            fill(g, dock, EditorSettingsChrome.panelBg());
            outline(g, dock, EditorSettingsChrome.sysBorder());
            tooltip = prefer(tooltip, button(g, l.back(), labels.back(), true, false, mx, my));
            Rect selected = l.selection();
            if (selected.w() > 21) {
                int color = draft.color(selection);
                String name = colorName(selection);
                swatch(g, new Rect(selected.x(), selected.y() + 3, 14, 14), color);
                label(g, insetX(selected, 19, 0), name, EditorSettingsChrome.textBright(), mx, my);
                if (selected.contains(mx, my)) tooltip = name + "  ·  #" + HEX.toHexDigits(color);
            }
            if (pickerVisible) {
                Rect view = l.pickerViewport();
                g.enableScissor(view.x(), view.y(), view.right(), view.bottom());
                try {
                    boolean over = view.contains(mx, my);
                    picker.render(g, over ? mx : view.x() - 1, over ? my : view.y() - 1);
                } finally {
                    g.disableScissor();
                }
                scrollbar(g, l.pickerTrack(), l.pickerThumb(pickerScroll), mx, my);
            }
        }

        boolean dirty = draft.dirty();
        boolean failed = draft.saveFailed();
        String status = text(failed ? "save_failed" : dirty ? "dirty" : "clean");
        int statusColor = failed ? EditorSettingsChrome.warning() : dirty ? EditorSettingsChrome.accentBright() : EditorSettingsChrome.hoverOutline();
        Rect statusRect = l.status();
        if (statusRect.w() > 8) {
            fill(g, new Rect(statusRect.x(), statusRect.y() + 3, 5, 5), statusColor);
            tooltip = prefer(tooltip, label(g, insetX(statusRect, 9, 0), status, failed || dirty ? statusColor : EditorSettingsChrome.textMuted(), mx, my));
        }
        tooltip = prefer(tooltip, button(g, l.defaults(), labels.defaults(), true, false, mx, my));
        tooltip = prefer(tooltip, button(g, l.revert(), labels.revert(), dirty, false, mx, my));
        tooltip = prefer(tooltip, button(g, l.save(), labels.save(), dirty, true, mx, my));
        if (tooltip != null) g.renderTooltip(h.font(), Component.literal(tooltip), mx, my);
    }

    void click(double mx, double my, int button, int left, int right) {
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) return;
        EditorSettingsColorsLayout l = layout(left, right, Labels.read());
        if (l.previewToggle().contains(mx, my)) {
            closePicker();
            showPreview = !showPreview;
            return;
        }
        for (var category : GROUPS) {
            if (groupButton(l, category).contains(mx, my)) {
                if (group != category) {
                    closePicker();
                    group = category;
                    listScroll = 0;
                    showPreview = category != EditorSettingsColorGroup.SYSTEM;
                }
                return;
            }
        }
        if (l.back().contains(mx, my)) {
            closePicker();
        } else if (l.preview().contains(mx, my)) {
            var viewport = previewViewport(l.preview());
            if (viewport.track().contains(mx, my)) {
                Rect thumb = viewport.thumb();
                if (thumb.contains(mx, my)) drag = new Drag(Target.PREVIEW_TRACK, my, viewport.offset());
                else previewScroll = clamp(viewport.offset() + (my < thumb.y() ? -1 : 1) * viewport.canvas().h(), viewport.max());
                return;
            }
            int slot = previewSlot(viewport, mx, my);
            if (slot >= 0) openPicker(slot);
        } else if (l.save().contains(mx, my)) {
            if (draft.dirty()) draft.save();
        } else if (l.revert().contains(mx, my)) {
            if (draft.dirty()) {
                draft.discard();
                rebindPicker();
            }
        } else if (l.defaults().contains(mx, my)) {
            draft.defaults();
            rebindPicker();
        } else if (l.listTrack().contains(mx, my)) {
            Rect thumb = l.listThumb(listScroll);
            if (thumb.contains(mx, my)) drag = new Drag(Target.LIST_TRACK, my, listScroll);
            else listScroll = clamp(listScroll + (my < thumb.y() ? -1 : 1) * l.visibleRows(), l.maxListScroll());
        } else if (l.pickerTrack().contains(mx, my)) {
            Rect thumb = l.pickerThumb(pickerScroll);
            if (thumb.contains(mx, my)) drag = new Drag(Target.PICKER_TRACK, my, pickerScroll);
            else pickerScroll = clamp(pickerScroll + (my < thumb.y() ? -1 : 1) * l.pickerViewport().h(), l.maxPickerScroll());
        } else if (l.pickerViewport().contains(mx, my) && placePicker(l)) {
            if (picker.mouseClicked(mx, my, button)) drag = new Drag(Target.PICKER, my, 0);
        } else {
            int visible = l.rowAt(mx, my);
            if (visible >= 0) {
                int row = listScroll + visible;
                openPicker(group.slot(row));
                EditorSettingsColorsLayout editing = layout(left, right, Labels.read());
                if (editing.visibleRows() > 0) {
                    listScroll = clamp(Math.max(Math.min(listScroll, row), row - editing.visibleRows() + 1),
                        editing.maxListScroll());
                }
            }
        }
    }

    void scroll(double mx, double my, double sy, int left, int right) {
        if (drag != null) return;
        EditorSettingsColorsLayout l = layout(left, right, Labels.read());
        int direction = (int) Math.signum(sy);
        if (l.dock().contains(mx, my) && placePicker(l)) {
            // 矮窗口先滚动取色器视口；收藏色仍可用自己的滚动条。 / In short windows wheel the viewport; favorites retain their own scrollbar.
            if (l.maxPickerScroll() > 0) pickerScroll = clamp(pickerScroll - direction * SCROLL_STEP, l.maxPickerScroll());
            else if (l.pickerViewport().contains(mx, my)) picker.mouseScrolled(mx, my, sy);
        } else if (l.preview().contains(mx, my)) {
            var viewport = previewViewport(l.preview());
            previewScroll = clamp(viewport.offset() - direction * SCROLL_STEP, viewport.max());
        } else if (l.list().contains(mx, my)) {
            listScroll = clamp(listScroll - direction, l.maxListScroll());
        }
    }

    void drag(double mx, double my, int button, double dx, double dy, int left, int right) {
        if (drag == null || button != GLFW.GLFW_MOUSE_BUTTON_LEFT) return;
        EditorSettingsColorsLayout l = layout(left, right, Labels.read());
        switch (drag.target()) {
            case LIST_TRACK -> listScroll = draggedOffset(my, l.listTrack().h() - l.listThumb(listScroll).h(), l.maxListScroll());
            case PICKER_TRACK -> pickerScroll = draggedOffset(my, l.pickerTrack().h() - l.pickerThumb(pickerScroll).h(), l.maxPickerScroll());
            case PREVIEW_TRACK -> {
                var viewport = previewViewport(l.preview());
                previewScroll = draggedOffset(my, viewport.track().h() - viewport.thumb().h(), viewport.max());
            }
            case PICKER -> {
                if (placePicker(l)) picker.mouseDragged(mx, my, button, dx, dy);
            }
        }
    }

    void release(double mx, double my, int button) {
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) return;
        if (drag != null && drag.target() == Target.PICKER && picker != null) picker.mouseReleased(mx, my, button);
        drag = null;
    }

    boolean keyPressed(int key, int sc, int mod) {
        if (picker == null) return false;
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            closePicker();
            return true;
        }
        return picker.isHexFocused() && picker.keyPressed(key, sc, mod);
    }

    boolean charTyped(char ch, int mod) {
        return picker != null && pickerVisible && picker.isHexFocused() && picker.charTyped(ch, mod);
    }

    void closePicker() {
        drag = null;
        pickerVisible = false;
        pickerScroll = 0;
        selection = -1;
        if (picker != null) {
            picker.close();
            picker = null;
        }
    }

    private void openPicker(int index) {
        if (selection == index) return;
        closePicker();
        selection = index;
        picker = new ColorPickerWidget();
        picker.setEmbedded(true);
        picker.open(0, 0, draft.color(index), null, c -> draft.change(index, c), false);
    }

    private void rebindPicker() {
        if (picker != null) {
            int index = selection;
            picker.rebind(draft.color(index), null, c -> draft.change(index, c));
        }
    }

    private EditorSettingsColorsLayout layout(int left, int right, Labels labels) {
        EditorSettingsColorsLayout l = EditorSettingsColorsLayout.compute(left, Math.min(right, h.w()), h.h(),
            group.size(), picker != null, group != EditorSettingsColorGroup.SYSTEM, showPreview,
            buttonWidth(labels.defaults()), buttonWidth(labels.revert()), buttonWidth(labels.save()),
            buttonWidth(labels.back()), Math.max(buttonWidth(text("show_preview")), buttonWidth(text("hide_preview"))));
        // 窄版调色板遮住列表时保留列表的滚动位置。 / Preserve the list position while the narrow picker replaces it.
        if (l.list().w() > 0) listScroll = clamp(listScroll, l.maxListScroll());
        if (l.dock().w() > 0) pickerScroll = clamp(pickerScroll, l.maxPickerScroll());
        return l;
    }

    boolean editingNodeColor() { return group == EditorSettingsColorGroup.NODES && picker != null; }

    void leaveTab() {
        closePicker();
        showPreview = group != EditorSettingsColorGroup.SYSTEM;
    }

    private String previewLabel() { return text(showPreview ? "hide_preview" : "show_preview"); }

    private record PreviewViewport(Rect canvas, Rect track, Rect thumb, int offset, int max) {}

    private PreviewViewport previewViewport(Rect panel) {
        int caption = panel.h() >= 52 ? 16 : 0;
        Rect canvas = new Rect(panel.x(), panel.y() + caption, panel.w(), panel.h() - caption);
        Rect empty = new Rect(0, 0, 0, 0);
        if (canvas.w() < 32 || EditorSettingsNodePreview.maxScroll(canvas.w(), canvas.h()) == 0) {
            return new PreviewViewport(canvas, empty, empty, 0, 0);
        }
        Rect track = new Rect(canvas.right() - 7, canvas.y(), 7, canvas.h());
        Rect narrowed = new Rect(canvas.x(), canvas.y(), canvas.w() - 9, canvas.h());
        int max = EditorSettingsNodePreview.maxScroll(narrowed.w(), narrowed.h());
        if (max == 0) return new PreviewViewport(canvas, empty, empty, 0, 0);
        int offset = clamp(previewScroll, max);
        int thumbH = Math.min(track.h(), Math.max(10, track.h() * track.h() / (track.h() + max)));
        Rect thumb = new Rect(track.x(), track.y() + (track.h() - thumbH) * offset / max, track.w(), thumbH);
        return new PreviewViewport(narrowed, track, thumb, offset, max);
    }

    private static int previewSlot(PreviewViewport viewport, double mx, double my) {
        Rect canvas = viewport.canvas();
        return EditorSettingsNodePreview.hit(canvas.x(), canvas.y(), canvas.w(), canvas.h(), viewport.offset(), mx, my);
    }

    private static Rect groupButton(EditorSettingsColorsLayout layout, EditorSettingsColorGroup category) {
        Rect band = layout.groups();
        int i = category.ordinal(), count = GROUPS.length;
        int start = band.w() * i / count, end = band.w() * (i + 1) / count;
        return new Rect(band.x() + start, band.y(), Math.max(0, end - start - (i + 1 == count ? 0 : 3)), band.h());
    }

    private boolean placePicker(EditorSettingsColorsLayout l) {
        Rect view = l.pickerViewport();
        if (picker == null || view.h() <= 0 || l.pickerScale() < 0.1f) return false;
        picker.setScale(l.pickerScale());
        picker.setPosition(view.x(), view.y() - pickerScroll);
        return true;
    }

    private int draggedOffset(double y, int travel, int maxOffset) {
        if (travel <= 0) return 0;
        return clamp(drag.startOffset() + (int) Math.round((y - drag.startY()) * maxOffset / travel), maxOffset);
    }

    private static int clamp(int value, int max) { return Math.max(0, Math.min(max, value)); }
    private int buttonWidth(String label) { return h.font().width(label) + 14; }
    private static String text(String key, Object... args) { return I18n.get(PREFIX + key, args); }
    private static String colorName(int index) {
        return I18n.get("gui.create_schematic_compute.color." + NodeRenderer.COLOR_KEYS[index]);
    }

    private static String prefer(String current, String candidate) { return candidate != null ? candidate : current; }

    private String fitted(String label, int width) {
        if (width <= 0) return "";
        if (h.font().width(label) <= width) return label;
        int ellipsisW = h.font().width("…");
        if (width < ellipsisW) return "";
        return h.font().plainSubstrByWidth(label, width - ellipsisW) + "…";
    }

    private String label(GuiGraphics g, Rect r, String label, int color, int mx, int my) {
        if (r.w() <= 0 || r.h() < h.font().lineHeight) return null;
        String visible = fitted(label, r.w());
        g.drawString(h.font(), visible, r.x(), r.y() + (r.h() - h.font().lineHeight) / 2, color, false);
        return !visible.equals(label) && r.contains(mx, my) ? label : null;
    }

    private String button(GuiGraphics g, Rect r, String label, boolean enabled, boolean primary, int mx, int my) {
        if (r.w() <= 0 || r.h() <= 0) return null;
        boolean hover = r.contains(mx, my);
        if (!enabled) {
            fill(g, r, EditorSettingsChrome.insetBg());
            outline(g, r, EditorSettingsChrome.sysBorder());
        } else {
            panel(g, r.x(), r.y(), r.w(), r.h(), primary, hover);
            if (primary && hover) outline(g, r, EditorSettingsChrome.hoverOutline());
        }
        String visible = fitted(label, r.w() - 6);
        g.drawString(h.font(), visible, r.x() + (r.w() - h.font().width(visible)) / 2,
            r.y() + (r.h() - h.font().lineHeight) / 2, enabled ? EditorSettingsChrome.textBright() : EditorSettingsChrome.textMuted(), false);
        return hover && !visible.equals(label) ? label : null;
    }

    private static void scrollbar(GuiGraphics g, Rect track, Rect thumb, int mx, int my) {
        if (track.h() == 0) return;
        fill(g, track, EditorSettingsChrome.insetBg());
        outline(g, track, EditorSettingsChrome.sysBorder());
        fill(g, new Rect(thumb.x() + 1, thumb.y(), thumb.w() - 2, thumb.h()),
            thumb.contains(mx, my) ? EditorSettingsChrome.accentBright() : EditorSettingsChrome.scrollThumb());
    }

    private static void swatch(GuiGraphics g, Rect r, int color) {
        if ((color >>> 24) < 255) {
            for (int y = 0; y < r.h(); y += 4) {
                for (int x = 0; x < r.w(); x += 4) {
                    fill(g, new Rect(r.x() + x, r.y() + y, Math.min(4, r.w() - x), Math.min(4, r.h() - y)),
                        ((x / 4 + y / 4) & 1) == 0 ? 0xFFBBBBBB : 0xFF777777);
                }
            }
        }
        fill(g, r, color);
        outline(g, r, 0xFF907A51);
    }

    private static Rect insetX(Rect rect, int left, int right) {
        return new Rect(rect.x() + left, rect.y(), Math.max(0, rect.w() - left - right), rect.h());
    }

    private static void fill(GuiGraphics g, Rect rect, int color) {
        if (rect.w() > 0 && rect.h() > 0) g.fill(rect.x(), rect.y(), rect.right(), rect.bottom(), color);
    }

    private static void outline(GuiGraphics g, Rect rect, int color) {
        g.renderOutline(rect.x(), rect.y(), rect.w(), rect.h(), color);
    }
}
