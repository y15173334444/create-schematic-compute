package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.SystemTheme;

import static io.github.y15173334444.create_schematic_compute.client.colorpicker.ColorPickerWidget.EMBEDDED_HEIGHT;
import static io.github.y15173334444.create_schematic_compute.client.colorpicker.ColorPickerWidget.WIDTH;

/**
 * 颜色区渲染和输入共用的几何。界面段：分段开关、预设行、左侧种子列、右侧小窗预览区、取色器停靠位
 * （空间不足时先让预览、再让种子列，取色器优先）。节点配色段：分段开关加预览开关、节点预览或色槽列表、
 * 取色器停靠位（窄屏够高时预览在上、取色器在下）。
 * Shared geometry for drawing and interacting with the colors workspace. System segment: the
 * segmented switch, the preset row, the seed column on the left, the preview area on the right and
 * the picker dock (when space runs out the previews go first, then the seed column; the picker
 * wins). Node segment: the switch plus the preview toggle, the node preview or the slot list, and
 * the picker dock (preview above the picker on tall narrow screens).
 */
record EditorSettingsColorsLayout(Rect segments, Rect previewToggle, Rect presets, Rect list, Rect dock, Rect preview, Rect back, Rect selection,
                                  Rect pickerViewport, Rect pickerTrack, float pickerScale, int pickerHeight,
                                  Rect status, Rect defaults, Rect revert, Rect save, int colorCount) {

    private static final int GAP = 6, ACTION_H = EditorSettingsChrome.BUTTON_H, SEGMENT_H = EditorSettingsSegments.HEIGHT;
    private static final int DOCK_W = WIDTH + 20, MIN_DOCKED_LIST_W = 168;
    private static final int TRACK_W = EditorSettingsScroll.WIDTH, ROW_H = 22;
    /** 界面段：种子列宽、小窗预览区的最小宽高。 / System segment: the seed column width and the preview area's minimum size. */
    private static final int SEED_LIST_W = 176, MIN_PREVIEW_W = 96, MIN_PREVIEW_H = 60;
    private static final Rect EMPTY = new Rect(0, 0, 0, 0);

    record Rect(int x, int y, int w, int h) {
        int right() { return x + w; }
        int bottom() { return y + h; }
        boolean contains(double mx, double my) {
            return mx >= x && mx < right() && my >= y && my < bottom();
        }
    }

    static final int LEFT_MARGIN = 12, RIGHT_MARGIN = 14;

    /** 预设套数（预设行按它等分）。 / Preset count (the preset row is split evenly by it). */
    static final int PRESET_COUNT = SystemTheme.PRESETS.length;

    /** 界面段取色面板的理想高度：按面板宽估出取色器宽度缩放后的高度 + 头部与内边距。
     *  The system picker sheet's ideal height: the width-scaled picker height plus its header
     *  and padding. */
    private static int sheetWant(int sheetW) {
        int pad = GAP;
        int probeW = Math.max(0, sheetW - 2 * pad - TRACK_W - 2);
        float wScale = Math.min(1f, probeW / (float) WIDTH);
        return (int) Math.ceil(EMBEDDED_HEIGHT * wScale) + 2 * pad + ACTION_H;
    }

    private static boolean canDockPicker(int contentWidth) { return contentWidth >= MIN_DOCKED_LIST_W + GAP + DOCK_W; }

    /** 统一规则：编辑节点配色、且留着导航时「列表 + 取色器」并排放不下、收起导航放得下，才收起导航。
     *  One rule: the navigation hides only when it stands between the list and the picker fitting side
     *  by side - not enough room beside the navigation, enough without it. */
    static int navigationShift(int screenWidth, boolean editingNodeColor) {
        if (!editingNodeColor) return 0;
        int full = screenWidth - LEFT_MARGIN - RIGHT_MARGIN;
        return !canDockPicker(full - EditorSettingsNavigation.sidebarWidth(screenWidth)) && canDockPicker(full)
            ? EditorSettingsNavigation.sidebarWidth(screenWidth) : 0;
    }

    /**
     * @param system 界面段（true）还是节点配色段（false）/ the system segment (true) or the node segment
     * @param open 取色器是否打开 / whether the picker is open
     * @param canPreview 节点配色段是否提供预览开关（界面段不提供）/ whether the node preview toggle exists
     * @param showPreview 节点配色段当前是否显示预览 / whether the node preview is shown
     */
    static EditorSettingsColorsLayout compute(int left, int top, int right, int bottom, boolean system, int colorCount,
                                              boolean open, boolean canPreview, boolean showPreview, int defaultsW,
                                              int revertW, int saveW, int backW, int toggleW) {
        int width = Math.max(0, right - left);
        boolean wide = canDockPicker(width);
        boolean stacked = width < defaultsW + revertW + saveW + GAP * 2;
        int actionY = Math.max(top, bottom - ACTION_H);
        int defaultsY = stacked ? Math.max(top, actionY - ACTION_H - GAP / 2) : actionY;
        Rect save = new Rect(left + Math.max(0, width - saveW), actionY, Math.min(saveW, width), ACTION_H);
        Rect revert = new Rect(left + Math.max(0, save.x() - GAP - revertW - left), actionY,
            Math.max(0, Math.min(revertW, save.x() - GAP - left)), ACTION_H);
        Rect defaults = new Rect(left, defaultsY, Math.min(defaultsW, width), ACTION_H);
        Rect status = new Rect(left, Math.max(top, defaultsY - 15), width, 11);
        int bodyBottom = Math.max(top, status.y() - GAP);

        int toggle = canPreview ? Math.min(toggleW, width / 2) : 0;
        Rect previewToggle = toggle > 0 ? new Rect(right - toggle, top, toggle, SEGMENT_H) : EMPTY;
        Rect segments = new Rect(left, top, Math.max(0, width - (toggle > 0 ? toggle + GAP : 0)), SEGMENT_H);
        Rect presets = system ? new Rect(left, segments.bottom() + GAP, width, SEGMENT_H) : EMPTY;
        int bodyTop = Math.min(bodyBottom, (system ? presets.bottom() : segments.bottom()) + GAP + 2);
        int bodyH = bodyBottom - bodyTop;

        // 节点配色段：窄屏够高时预览在上、取色器在下。 / Node segment on tall narrow screens: preview above, picker below.
        boolean previewing = !system && canPreview && showPreview;
        int upperH = previewing && open && !wide && bodyH >= 146 ? Math.min(100, Math.max(56, bodyH / 3)) : 0;
        // 界面段的取色器是**从底部弹出的左列面板**：右侧三块小窗原样保留、全程可见；宽度不够
        // 并排时才整占（取色器 > 小窗）。带高按取色器的宽度缩放预估，面板比它矮时取色器按高度收。
        // The system segment pops the picker up as a bottom-anchored sheet in the left column,
        // leaving the three preview panes on the right untouched and always visible; only a
        // too-narrow window falls back to a full takeover (picker > panes). The sheet wants the
        // width-scaled picker height, and a shorter sheet shrinks the picker by height.
        int dockY = bodyTop + (upperH > 0 ? upperH + GAP : 0);
        boolean docked = !system && wide && open;
        Rect dock = open ? new Rect(docked ? right - DOCK_W : left, dockY, docked ? DOCK_W : width, bodyBottom - dockY) : EMPTY;

        Rect list, preview;
        if (system) {
            // 界面段：种子列 + 小窗预览区。 / System segment: seed column + preview panes.
            int sheetW = Math.min(SEED_LIST_W, width); // 与种子列同宽：开合小窗零位移 / the seed column's width: the panes never shift
            boolean sideBySide = open && width - sheetW - GAP >= MIN_PREVIEW_W;
            if (sideBySide) {
                int sheetH = Math.min(sheetWant(sheetW), bodyH);
                dock = new Rect(left, bodyBottom - sheetH, sheetW, sheetH);
                int aboveH = Math.max(0, dock.y() - bodyTop - GAP);
                list = aboveH > 0 ? new Rect(left, bodyTop, sheetW, aboveH) : EMPTY;
                preview = new Rect(left + sheetW + GAP, bodyTop, width - sheetW - GAP, bodyH);
            } else if (open) {
                // 太窄放不下小窗：取色器整占。 / too narrow for the panes: the picker takes the body.
                int sheetH = Math.min(sheetWant(width), bodyH);
                dock = new Rect(left, bodyBottom - sheetH, width, sheetH);
                list = EMPTY;
                preview = EMPTY;
            } else {
                dock = EMPTY;
                int listW = Math.min(SEED_LIST_W, width);
                list = new Rect(left, bodyTop, listW, bodyH);
                int previewW = width - listW - GAP;
                preview = previewW >= MIN_PREVIEW_W && bodyH >= MIN_PREVIEW_H
                    ? new Rect(list.right() + GAP, bodyTop, previewW, bodyH) : EMPTY;
            }
        } else {
            int listW = docked ? width - DOCK_W - GAP : open ? 0 : width;
            preview = !previewing ? EMPTY : upperH > 0 ? new Rect(left, bodyTop, width, upperH)
                : listW > 0 ? new Rect(left, bodyTop, listW, bodyH) : EMPTY;
            list = preview.w == 0 && listW > 0 ? new Rect(left, bodyTop, listW, bodyH) : EMPTY;
        }

        int pad = Math.min(GAP, dock.w / 4);
        int innerW = Math.max(0, dock.w - 2 * pad);
        boolean hasDockHeader = open && dock.h >= ACTION_H + pad;
        Rect back = hasDockHeader ? new Rect(dock.x() + pad, dock.y() + pad, Math.min(backW, innerW / 2), ACTION_H) : EMPTY;
        int labelX = back.right() + GAP;
        Rect selection = hasDockHeader ? new Rect(labelX, back.y(), Math.max(0, dock.right() - pad - labelX), ACTION_H) : EMPTY;
        int pickerY = hasDockHeader ? back.bottom() : dock.bottom();
        int viewportH = Math.max(0, dock.bottom() - pad - pickerY);
        int viewportW = Math.max(0, innerW - TRACK_W - 2);
        float scale = Math.min(1f, viewportW / (float) WIDTH);
        // 界面段的面板按高度再收一档：面板比取色器矮时整体缩放进视口（不留滚动）。
        // The system sheet shrinks by height too: a shorter sheet fits the whole picker inside.
        if (system && open && viewportH > 0) scale = Math.min(scale, viewportH / (float) EMBEDDED_HEIGHT);
        int pickerW = Math.min(viewportW, (int) Math.ceil(WIDTH * scale));
        int pickerH = (int) Math.ceil(EMBEDDED_HEIGHT * scale);
        Rect viewport = new Rect(dock.x() + pad + (viewportW - pickerW) / 2, pickerY, pickerW, viewportH);
        Rect pickerTrack = pickerH > viewportH && viewportH > 0 ? new Rect(dock.right() - pad - TRACK_W, pickerY, TRACK_W, viewportH) : EMPTY;
        return new EditorSettingsColorsLayout(segments, previewToggle, presets, list, dock, preview, back, selection, viewport, pickerTrack,
            scale, pickerH, status, defaults, revert, save, colorCount);
    }

    int rowHeight() { return Math.min(ROW_H, list.h); }
    int visibleRows() { return list.w == 0 || list.h < 14 ? 0 : Math.min(colorCount, list.h / rowHeight()); }
    int maxListScroll() { return visibleRows() == 0 ? 0 : colorCount - visibleRows(); }
    int maxPickerScroll() { return pickerTrack.h == 0 ? 0 : pickerHeight - pickerViewport.h; }

    Rect listTrack() {
        return maxListScroll() > 0 && list.w > TRACK_W + 2
            ? new Rect(list.right() - TRACK_W, list.y, TRACK_W, visibleRows() * rowHeight()) : EMPTY;
    }

    Rect row(int visibleIndex) {
        int trackSpace = listTrack().w == 0 ? 0 : TRACK_W + 2;
        return new Rect(list.x, list.y + visibleIndex * rowHeight(), list.w - trackSpace, rowHeight() - 1);
    }

    int rowAt(double mx, double my) {
        if (!list.contains(mx, my)) return -1;
        int slot = (int) ((my - list.y) / rowHeight());
        return slot < visibleRows() && row(slot).contains(mx, my) ? slot : -1;
    }

    Rect listThumb(int offset) {
        Rect track = listTrack();
        return thumb(track, track.h * visibleRows() / Math.max(1, colorCount), offset, maxListScroll());
    }

    Rect pickerThumb(int offset) {
        return thumb(pickerTrack, pickerTrack.h * pickerViewport.h / Math.max(1, pickerHeight), offset, maxPickerScroll());
    }

    private static Rect thumb(Rect track, int proportionalHeight, int offset, int maxOffset) {
        int h = Math.min(track.h, Math.max(10, proportionalHeight));
        int travel = track.h - h;
        int y = track.y + (maxOffset > 0 ? travel * offset / maxOffset : 0);
        return new Rect(track.x, y, track.w, h);
    }
}
