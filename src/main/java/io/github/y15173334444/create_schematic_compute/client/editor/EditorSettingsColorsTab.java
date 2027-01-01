package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.EditorTheme;
import io.github.y15173334444.create_schematic_compute.client.SystemTheme;
import io.github.y15173334444.create_schematic_compute.client.colorpicker.ColorPickerWidget;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.Arrays;
import java.util.HexFormat;

import static io.github.y15173334444.create_schematic_compute.client.editor.EditorSettingsChrome.*;
import static io.github.y15173334444.create_schematic_compute.client.editor.EditorSettingsColorsLayout.Rect;

/**
 * 颜色工作区。界面段：预设行 + 四个种子色行 + 三块小窗预览，系统角色全部由种子派生；节点配色段：节点预览
 * 点击部位调色 + 色槽列表，机制不变。两段都只编辑草稿，唯一的持久化入口是保存按钮。
 * The colors workspace. System segment: the preset row, the four seed rows and the three preview
 * windows — every system role derives from the seeds. Node segment: click a part of the node
 * preview or a slot row; that mechanism is unchanged. Both segments only edit the draft, and Save
 * is the only way anything persists.
 */
final class EditorSettingsColorsTab {
    private static final String PREFIX = "gui.create_schematic_compute.settings.colors.";
    private static final String PRESET = "gui.create_schematic_compute.theme.preset.";
    /** 小窗预览的 lang 键后缀，顺序同场景。 / Preview caption key suffixes, in scene order. */
    private static final String[] PREVIEWS = {"system", "pixel", "nbs"};
    private static final int SCROLL_STEP = 24;
    private static final EditorSettingsColorGroup[] GROUPS = EditorSettingsColorGroup.values();
    private static final HexFormat HEX = HexFormat.of().withUpperCase();

    private EditorSettingsColorGroup group = EditorSettingsColorGroup.SYSTEM;
    private boolean showPreview;
    private boolean pickerVisible;
    /** 选中行的种子下拉（界面段）。 / The selection label seed dropdown (system segment). */
    private boolean seedMenu;
    /** 小窗预览点中的种子行：只高亮，不开取色器。 / The seed row picked from a preview: highlighted, picker closed. */
    private int focus = -1;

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

    // 界面段只发送四个种子。节点段还要按色槽顺序还原列表和预览图。
    // The system page only needs four seeds. The node page also needs the palette for its list and preview.
    CompoundTag capturePanel() {
        var state = new CompoundTag();
        boolean nodes = group == EditorSettingsColorGroup.NODES;
        state.putBoolean("nodes", nodes);
        int[] colors = new int[EditorTheme.NUM_SEEDS + (nodes ? group.size() : 0)];
        for (int i = 0; i < EditorTheme.NUM_SEEDS; i++) colors[i] = draft.color(seedIndex(i));
        if (nodes) {
            for (int i = 0; i < group.size(); i++) colors[EditorTheme.NUM_SEEDS + i] = draft.color(group.slot(i));
            state.putBoolean("preview", showPreview);
            state.putInt("previewScroll", previewScroll);
        }
        state.putIntArray("colors", colors);
        state.putBoolean("dirty", draft.dirty());
        state.putBoolean("failed", draft.saveFailed());
        state.putInt("listScroll", listScroll);
        state.putInt("focus", focus);
        if (picker != null) {
            state.putInt("selection", selection);
            state.putInt("pickerScroll", pickerScroll);
            state.putBoolean("seedMenu", seedMenu);
            // 节点预览的选中边框也能点开系统强调色。 / The selected node outline also opens the system accent.
            if (SystemTheme.isSystemRole(selection)) state.putInt("role", draft.color(selection));
            if (pickerVisible && !draft.panelView()) state.put("picker", picker.capturePanel());
        }
        return state;
    }

    /** 旁观取色器从不走交互式打开和关闭流程，避免读写本机收藏和全局选中项。
     *  Bypass interactive picker open/close so spectator views never touch local swatches or global selection. */
    void applyPanel(CompoundTag state) {
        boolean nodes = state.getBoolean("nodes");
        int[] colors = state.getIntArray("colors");
        var next = nodes ? EditorSettingsColorGroup.NODES : EditorSettingsColorGroup.SYSTEM;
        if (colors.length != EditorTheme.NUM_SEEDS + (nodes ? next.size() : 0))
            throw new IllegalArgumentException("Invalid AR settings palette");
        group = next;
        int[] palette = EditorTheme.DEFAULT_COLORS.clone();
        System.arraycopy(colors, 0, palette, EditorTheme.SEED_BASE, EditorTheme.NUM_SEEDS);
        if (nodes) {
            for (int i = 0; i < group.size(); i++) palette[group.slot(i)] = colors[EditorTheme.NUM_SEEDS + i];
        }
        showPreview = nodes && state.getBoolean("preview");
        previewScroll = Math.max(0, state.getInt("previewScroll"));
        listScroll = clamp(state.getInt("listScroll"), group.size() - 1);
        focus = state.getInt("focus");
        if (nodes || focus < EditorTheme.SEED_BASE || focus >= EditorTheme.PALETTE_SIZE) focus = -1;
        selection = state.contains("selection") ? state.getInt("selection") : -1;
        if (nodes ? selection < 0 || selection >= EditorTheme.NUM_COLORS
                  : selection < EditorTheme.SEED_BASE || selection >= EditorTheme.PALETTE_SIZE) selection = -1;
        if (selection >= 0) {
            if (SystemTheme.isSystemRole(selection)) palette[selection] = state.getInt("role");
            if (picker == null) picker = new ColorPickerWidget();
            picker.applyPanel(state.getCompound("picker"));
            picker.setEmbedded(true);
            pickerScroll = clamp(state.getInt("pickerScroll"), ColorPickerWidget.EMBEDDED_HEIGHT);
            seedMenu = !nodes && state.getBoolean("seedMenu");
        } else {
            picker = null;
            seedMenu = false;
        }
        draft.applyPanel(palette, state.getBoolean("dirty"), state.getBoolean("failed"));
    }

    void render(GuiGraphics g, int mx, int my, int left, int right) {
        Labels labels = Labels.read();
        EditorSettingsColorsLayout l = layout(left, right, labels);
        Font font = h.font();
        boolean system = group == EditorSettingsColorGroup.SYSTEM;
        pickerVisible = placePicker(l);

        // 分段开关（界面 / 节点配色）；节点配色段的预览开关在它右边。
        int hoveredGroup = EditorSettingsSegments.hit(l.segments().x(), l.segments().y(), l.segments().w(), GROUPS.length, mx, my);
        segments(g, font, l.segments().x(), l.segments().y(), l.segments().w(), groupLabels(), group.ordinal(), hoveredGroup);
        String tooltip = null;
        if (l.previewToggle().w() > 0) {
            Rect t = l.previewToggle();
            tooltip = button(g, font, t.x(), t.y(), t.w(), t.h(), previewLabel(), ButtonState.NORMAL, t.contains(mx, my));
        }
        // 预设行：当前种子恰好等于某一套时高亮它。 / Preset row: the preset the seeds match exactly is highlighted.
        if (system && l.presets().w() > 0) {
            Rect p = l.presets();
            segments(g, font, p.x(), p.y(), p.w(), presetLabels(), currentPreset(),
                EditorSettingsSegments.hit(p.x(), p.y(), p.w(), EditorSettingsColorsLayout.PRESET_COUNT, mx, my));
        }
        // 小窗预览：悬停某个部位时提示它所属的种子。 / Previews: hovering a part names the seed behind it.
        if (system && l.preview().w() > 0) {
            for (var tile : EditorSettingsThemePreviews.layout(l.preview())) {
                EditorSettingsThemePreviews.render(g, font, tile, text("preview_" + PREVIEWS[tile.index()]));
                int seed = EditorSettingsThemePreviews.hit(tile, mx, my);
                if (seed >= 0) tooltip = seedName(seed);
            }
        }
        Rect preview = l.preview();
        if (!system && preview.w() > 0 && preview.h() > 0) {
            var viewport = previewViewport(preview);
            Rect canvas = viewport.canvas();
            fill(g, preview, panelBg());
            int hoveredSlot = previewSlot(viewport, mx, my);
            EditorSettingsNodePreview.render(g, canvas.x(), canvas.y(), canvas.w(), canvas.h(), viewport.offset(), hoveredSlot, selection);
            scrollbar(g, viewport.track().x(), viewport.track().y(), viewport.track().h(),
                viewport.thumb().y(), viewport.thumb().h(), viewport.thumb().contains(mx, my));
            String hint = hoveredSlot >= 0 ? text("click_part", colorName(hoveredSlot))
                : selection >= 0 ? colorName(selection) : text("pick_part_hint");
            tooltip = prefer(tooltip, label(g, new Rect(preview.x() + 6, preview.y(), Math.max(0, preview.w() - 12),
                canvas.y() - preview.y()), hint, hoveredSlot >= 0 ? accentBright() : textMuted(), mx, my));
            if (hoveredSlot >= 0) tooltip = hint;
            if (canvas.y() > preview.y()) g.fill(preview.x(), preview.y(), preview.right(), preview.y() + 1, sysBorder());
        }

        // 色槽 / 种子行。界面段的行点击即开取色器，不带「调整」按钮。
        for (int i = 0; i < l.visibleRows(); i++) {
            int index = group.slot(listScroll + i);
            Rect row = l.row(i);
            boolean selected = index == selection;
            boolean focused = index == focus && !selected;
            boolean hovered = row.contains(mx, my);
            panel(g, row.x(), row.y(), row.w(), row.h(), selected, hovered || focused);
            int color = draft.color(index);
            int size = Math.min(15, row.h() - 4);
            boolean showSwatch = row.w() >= size + 20;
            if (showSwatch) {
                swatch(g, new Rect(row.x() + 6, row.y() + (row.h() - size) / 2, size, size), color);
            }
            int nameX = row.x() + (showSwatch ? size + 11 : 4);
            int nameRight = row.right() - 5;
            if (!system) {
                int editW = buttonWidth(font, labels.edit());
                int editX = row.right() - editW - 3;
                boolean showEdit = editX - nameX >= 68 && row.h() >= 18;
                if (showEdit) {
                    boolean editHover = mx >= editX && mx < editX + editW && my >= row.y() + 2 && my < row.y() + row.h() - 2;
                    button(g, font, editX, row.y() + 2, editW, row.h() - 4, labels.edit(), ButtonState.NORMAL, editHover);
                }
                if (showEdit) nameRight = editX - 5;
            }
            String name = colorName(index);
            String hex = hovered || nameRight - nameX >= 150 ? "#" + HEX.toHexDigits(color) : null;
            if (hex != null) {
                int hexW = font.width(hex);
                if (nameRight - nameX >= hexW + font.width(name) + 12) {
                    label(g, new Rect(nameRight - hexW, row.y(), hexW, row.h()), hex, textMuted(), mx, my);
                    nameRight -= hexW + 12;
                }
            }
            label(g, new Rect(nameX, row.y(), nameRight - nameX, row.h()), name, textBright(), mx, my);
            if (hovered) tooltip = name + "  ·  " + hex;
        }
        Rect listTrack = l.listTrack(), listThumb = l.listThumb(listScroll);
        scrollbar(g, listTrack.x(), listTrack.y(), listTrack.h(), listThumb.y(), listThumb.h(), listThumb.contains(mx, my));

        Rect dock = l.dock();
        if (picker != null && dock.w() > 0 && dock.h() > 0) {
            fill(g, dock, panelBg());
            outline(g, dock, sysBorder());
            tooltip = prefer(tooltip, button(g, font, l.back().x(), l.back().y(), l.back().w(), l.back().h(),
                labels.back(), ButtonState.NORMAL, l.back().contains(mx, my)));
            Rect selected = l.selection();
            if (selected.w() > 21) {
                int color = draft.color(selection);
                String name = colorName(selection);
                swatch(g, new Rect(selected.x(), selected.y() + 3, 14, 14), color);
                tooltip = prefer(tooltip, label(g, insetX(selected, 19, 12), name, textBright(), mx, my));
                if (selected.contains(mx, my)) tooltip = name + "  ·  #" + HEX.toHexDigits(color);
                // 界面段：类型标识右侧的展开箭头，点开种子选择。 / System segment: an expander arrow on
                // the type label; click it to pick another seed.
                if (group == EditorSettingsColorGroup.SYSTEM) {
                    boolean arrowHover = mx >= selected.right() - 12 && mx < selected.right()
                        && my >= selected.y() && my < selected.bottom();
                    EditorSettingsChrome.label(g, font, "▼", selected.right() - 11, selected.y() + 3, 11,
                        seedMenu ? accent() : arrowHover ? textBright() : textMuted());
                }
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
                Rect track = l.pickerTrack(), thumb = l.pickerThumb(pickerScroll);
                scrollbar(g, track.x(), track.y(), track.h(), thumb.y(), thumb.h(), thumb.contains(mx, my));
            }
            if (seedMenu && group == EditorSettingsColorGroup.SYSTEM) {
                Rect sel = l.selection();
                int menuX = l.back().x(), menuW = Math.max(sel.right() - menuX, 96);
                g.fill(menuX, sel.bottom() + 1, menuX + menuW, sel.bottom() + 1 + 4 * SEED_MENU_ROW_H, panelBg());
                g.renderOutline(menuX, sel.bottom() + 1, menuW, 1 + 4 * SEED_MENU_ROW_H, sysBorder());
                for (int i = 0; i < EditorTheme.NUM_SEEDS; i++) {
                    Rect row = seedMenuRow(l, i);
                    boolean hover = row.contains(mx, my);
                    if (hover) g.fill(row.x() + 1, row.y(), row.right() - 1, row.bottom(), hover());
                    swatch(g, new Rect(row.x() + 3, row.y() + 1, 12, 12), draft.color(seedIndex(i)));
                    EditorSettingsChrome.label(g, font, seedName(i), row.x() + 19, row.y() + 3, row.w() - 24,
                        i == selection - EditorTheme.SEED_BASE ? accentBright() : EditorSettingsChrome.text());
                }
            }
        }

        boolean dirty = draft.dirty();
        boolean failed = draft.saveFailed();
        String status = text(failed ? "save_failed" : dirty ? "dirty" : "clean");
        int statusColor = failed ? warning() : dirty ? accentBright() : hoverOutline();
        Rect statusRect = l.status();
        if (statusRect.w() > 8) {
            fill(g, new Rect(statusRect.x(), statusRect.y() + 3, 5, 5), statusColor);
            tooltip = prefer(tooltip, label(g, insetX(statusRect, 9, 0), status, failed || dirty ? statusColor : textMuted(), mx, my));
        }
        tooltip = prefer(tooltip, footer(g, font, l.defaults(), labels.defaults(), true, false, mx, my));
        tooltip = prefer(tooltip, footer(g, font, l.revert(), labels.revert(), dirty, false, mx, my));
        tooltip = prefer(tooltip, footer(g, font, l.save(), labels.save(), dirty, dirty, mx, my));
        if (tooltip != null) g.renderTooltip(font, Component.literal(tooltip), mx, my);
    }

    void click(double mx, double my, int button, int left, int right) {
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) return;
        EditorSettingsColorsLayout l = layout(left, right, Labels.read());
        boolean system = group == EditorSettingsColorGroup.SYSTEM;
        int seg = EditorSettingsSegments.hit(l.segments().x(), l.segments().y(), l.segments().w(), GROUPS.length, mx, my);
        if (seg >= 0) { selectGroup(GROUPS[seg]); return; }
        if (system) {
            if (l.presets().w() > 0) {
                int preset = EditorSettingsSegments.hit(l.presets().x(), l.presets().y(), l.presets().w(),
                    EditorSettingsColorsLayout.PRESET_COUNT, mx, my);
                if (preset >= 0) { applyPreset(preset); return; }
            }
            if (l.preview().w() > 0) {
                for (var tile : EditorSettingsThemePreviews.layout(l.preview())) {
                    int seed = EditorSettingsThemePreviews.hit(tile, mx, my);
                    // 点部位：取色器开着 = 换到它所属的种子继续调；关着 = 高亮种子行。
                    // A part click switches the picker to that seed while it is open; otherwise it
                    // highlights the seed row.
                    if (seed >= 0) {
                        if (pickerVisible) openPicker(seedIndex(seed));
                        else focus = seedIndex(seed);
                        return;
                    }
                }
            }
        } else if (l.previewToggle().contains(mx, my)) {
            closePicker();
            showPreview = !showPreview;
            return;
        }
        if (l.back().contains(mx, my)) {
            closePicker();
            return;
        }
        if (system && l.selection().contains(mx, my) && l.selection().w() > 21) {
            seedMenu = !seedMenu;
            return;
        }
        if (seedMenu) {
            for (int i = 0; i < EditorTheme.NUM_SEEDS; i++) {
                if (seedMenuRow(l, i).contains(mx, my)) {
                    seedMenu = false;
                    openPicker(seedIndex(i));
                    return;
                }
            }
            seedMenu = false;
            return;
        }
        Rect preview = l.preview();
        if (!system && preview.w() > 0 && preview.h() > 0 && preview.contains(mx, my)) {
            var viewport = previewViewport(preview);
            if (viewport.track().contains(mx, my)) {
                Rect thumb = viewport.thumb();
                if (thumb.contains(mx, my)) drag = new Drag(Target.PREVIEW_TRACK, my, viewport.offset());
                else previewScroll = clamp(viewport.offset() + (my < thumb.y() ? -1 : 1) * viewport.canvas().h(), viewport.max());
                return;
            }
            int slot = previewSlot(viewport, mx, my);
            if (slot >= 0) openPicker(slot);
            return;
        }
        if (l.save().contains(mx, my)) {
            if (draft.dirty()) draft.save();
            return;
        }
        if (l.revert().contains(mx, my)) {
            if (draft.dirty()) {
                draft.discard();
                rebindPicker();
            }
            return;
        }
        if (l.defaults().contains(mx, my)) {
            draft.defaults();
            rebindPicker();
            return;
        }
        if (l.listTrack().contains(mx, my)) {
            Rect thumb = l.listThumb(listScroll);
            if (thumb.contains(mx, my)) drag = new Drag(Target.LIST_TRACK, my, listScroll);
            else listScroll = clamp(listScroll + (my < thumb.y() ? -1 : 1) * l.visibleRows(), l.maxListScroll());
            return;
        }
        if (l.pickerTrack().contains(mx, my)) {
            Rect thumb = l.pickerThumb(pickerScroll);
            if (thumb.contains(mx, my)) drag = new Drag(Target.PICKER_TRACK, my, pickerScroll);
            else pickerScroll = clamp(pickerScroll + (my < thumb.y() ? -1 : 1) * l.pickerViewport().h(), l.maxPickerScroll());
            return;
        }
        if (l.pickerViewport().contains(mx, my) && placePicker(l)) {
            if (picker.mouseClicked(mx, my, button)) drag = new Drag(Target.PICKER, my, 0);
            return;
        }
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

    void scroll(double mx, double my, double sy, int left, int right) {
        if (drag != null) return;
        EditorSettingsColorsLayout l = layout(left, right, Labels.read());
        int direction = (int) Math.signum(sy);
        if (l.dock().contains(mx, my) && placePicker(l)) {
            // 矮窗口先滚动取色器视口；收藏色仍可用自己的滚动条。 / In short windows wheel the viewport; favorites keep their own scrollbar.
            if (l.maxPickerScroll() > 0) pickerScroll = clamp(pickerScroll - direction * SCROLL_STEP, l.maxPickerScroll());
            else if (l.pickerViewport().contains(mx, my)) picker.mouseScrolled(mx, my, sy);
        } else if (group != EditorSettingsColorGroup.SYSTEM && l.preview().contains(mx, my)) {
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
        seedMenu = false;
        drag = null;
        pickerVisible = false;
        pickerScroll = 0;
        selection = -1;
        if (picker != null) {
            if (!draft.panelView()) picker.close();
            picker = null;
        }
    }

    private static final int SEED_MENU_ROW_H = 16;

    private static Rect seedMenuRow(EditorSettingsColorsLayout l, int i) {
        Rect sel = l.selection();
        int menuX = l.back().x();
        return new Rect(menuX, sel.bottom() + 2 + i * SEED_MENU_ROW_H,
            Math.max(sel.right() - menuX, 96), SEED_MENU_ROW_H);
    }

    private void openPicker(int index) {
        if (selection == index) return;
        closePicker();
        focus = -1;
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

    private void selectGroup(EditorSettingsColorGroup category) {
        if (group == category) return;
        closePicker();
        group = category;
        listScroll = 0;
        focus = -1;
        showPreview = category != EditorSettingsColorGroup.SYSTEM;
    }

    /** 套用预设：四个种子一起换，之后仍可继续改。 / Apply a preset: all four seeds at once; they stay editable afterwards. */
    private void applyPreset(int index) {
        int[] seeds = SystemTheme.PRESETS[index].seeds();
        for (int s = 0; s < SystemTheme.NUM_SEEDS; s++) draft.change(seedIndex(s), seeds[s]);
        rebindPicker();
        focus = -1;
    }

    /** 当前种子对应的预设下标；与哪一套都不相等 = 自定义（-1）。 / The preset the seeds equal, or -1 for a custom set. */
    private int currentPreset() {
        int[] seeds = new int[SystemTheme.NUM_SEEDS];
        for (int s = 0; s < seeds.length; s++) seeds[s] = draft.color(seedIndex(s));
        for (int i = 0; i < SystemTheme.PRESETS.length; i++) {
            if (Arrays.equals(seeds, SystemTheme.PRESETS[i].seeds())) return i;
        }
        return -1;
    }

    private String[] groupLabels() {
        String[] out = new String[GROUPS.length];
        for (int i = 0; i < GROUPS.length; i++) out[i] = text(GROUPS[i].key);
        return out;
    }

    private String[] presetLabels() {
        String[] out = new String[SystemTheme.PRESETS.length];
        for (int i = 0; i < out.length; i++) out[i] = I18n.get(PRESET + SystemTheme.PRESETS[i].id());
        return out;
    }

    private EditorSettingsColorsLayout layout(int left, int right, Labels labels) {
        boolean system = group == EditorSettingsColorGroup.SYSTEM;
        EditorSettingsColorsLayout l = EditorSettingsColorsLayout.compute(left, h.cy(), Math.min(right, h.w()), h.h() - 8,
            system, group.size(), picker != null, !system, showPreview,
            buttonWidth(h.font(), labels.defaults()), buttonWidth(h.font(), labels.revert()), buttonWidth(h.font(), labels.save()),
            buttonWidth(h.font(), labels.back()), buttonWidth(h.font(), text("show_preview")));
        // 窄版调色板遮住列表时保留列表的滚动位置。 / Preserve the list position while the narrow picker replaces it.
        if (l.list().w() > 0) listScroll = clamp(listScroll, l.maxListScroll());
        if (l.dock().w() > 0) pickerScroll = clamp(pickerScroll, l.maxPickerScroll());
        return l;
    }

    boolean editingNodeColor() { return group == EditorSettingsColorGroup.NODES && picker != null; }

    void leaveTab() {
        closePicker();
        focus = -1;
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
    private static int seedIndex(int seed) { return EditorTheme.SEED_BASE + seed; }
    private static String seedName(int seed) { return colorName(seedIndex(seed)); }
    private static String text(String key, Object... args) { return I18n.get(PREFIX + key, args); }
    private static String colorName(int index) {
        return I18n.get("gui.create_schematic_compute.color." + EditorTheme.COLOR_KEYS[index]);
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

    /** 底部三枚动作按钮；禁用时不变色、不响应悬停。 / The three footer actions; a disabled one neither
     *  changes colour nor reacts to the pointer. */
    private static String footer(GuiGraphics g, Font font, Rect r, String label, boolean enabled, boolean primary, int mx, int my) {
        return button(g, font, r.x(), r.y(), r.w(), r.h(), label,
            !enabled ? ButtonState.DISABLED : primary ? ButtonState.PRIMARY : ButtonState.NORMAL, enabled && r.contains(mx, my));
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
        outline(g, r, sysBorder());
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
