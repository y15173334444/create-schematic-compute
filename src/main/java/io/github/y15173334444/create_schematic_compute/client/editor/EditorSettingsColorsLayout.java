package io.github.y15173334444.create_schematic_compute.client.editor;

import static io.github.y15173334444.create_schematic_compute.client.colorpicker.ColorPickerWidget.EMBEDDED_HEIGHT;
import static io.github.y15173334444.create_schematic_compute.client.colorpicker.ColorPickerWidget.WIDTH;

/** 颜色区渲染和输入共用的几何。 / Shared geometry for drawing and interacting with the colors workspace. */
record EditorSettingsColorsLayout(Rect heading, Rect previewToggle, Rect groups, Rect list, Rect dock, Rect preview, Rect back, Rect selection,
                                  Rect pickerViewport, Rect pickerTrack, float pickerScale, int pickerHeight,
                                  Rect status, Rect defaults, Rect revert, Rect save, int colorCount) {
    private static final int INSET = 8, GAP = 6, ACTION_H = 20;
    private static final int DOCK_W = WIDTH + 20, MIN_DOCKED_LIST_W = 168;
    private static final int TRACK_W = 6, ROW_H = 22;
    private static final Rect EMPTY = new Rect(0, 0, 0, 0);

    record Rect(int x, int y, int w, int h) {
        int right() { return x + w; }
        int bottom() { return y + h; }
        boolean contains(double mx, double my) {
            return mx >= x && mx < right() && my >= y && my < bottom();
        }
    }

    static final int LEFT_MARGIN = 12, RIGHT_MARGIN = 14;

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

    static EditorSettingsColorsLayout compute(int left, int right, int height, int colorCount, boolean open,
                                              boolean canPreview, boolean showPreview, int defaultsW, int revertW,
                                              int saveW, int backW, int previewW) {
        int width = Math.max(0, right - left);
        boolean wide = canDockPicker(width);
        boolean stacked = width < defaultsW + revertW + saveW + GAP * 2;
        int footerBottom = Math.max(INSET, height - INSET);
        int actionY = Math.max(INSET, footerBottom - ACTION_H);
        int defaultsY = stacked ? Math.max(INSET, actionY - ACTION_H - GAP / 2) : actionY;
        Rect save = new Rect(left + Math.max(0, width - saveW), actionY, Math.min(saveW, width), ACTION_H);
        Rect revert = new Rect(left + Math.max(0, save.x - GAP - revertW - left), actionY,
            Math.max(0, Math.min(revertW, save.x - GAP - left)), ACTION_H);
        Rect defaults = new Rect(left, defaultsY, Math.min(defaultsW, width), ACTION_H);
        Rect status = new Rect(left, Math.max(INSET, defaultsY - 15), width, 11);
        int bodyBottom = Math.max(INSET, status.y - GAP);

        int toggleW = canPreview ? Math.min(previewW, width / 2) : 0;
        Rect heading = new Rect(left, INSET, Math.max(0, width - (toggleW > 0 ? toggleW + GAP : 0)), 16);
        Rect previewToggle = toggleW > 0 ? new Rect(right - toggleW, INSET, toggleW, 16) : EMPTY;
        Rect groups = new Rect(left, heading.bottom() + 4, width, 17);
        int bodyTop = Math.min(bodyBottom, groups.bottom() + 4);
        int bodyH = bodyBottom - bodyTop;
        boolean previewing = canPreview && showPreview;
        boolean docked = wide && open;
        // 宽屏并排；窄屏够高则上下排列，否则先保留取色器空间。
        // Dock side by side, stack on tall narrow screens, otherwise prioritize the picker.
        int upperH = previewing && open && !docked && bodyH >= 146 ? Math.min(100, Math.max(56, bodyH / 3)) : 0;
        int dockY = bodyTop + (upperH == 0 ? 0 : upperH + GAP);
        Rect dock = open ? new Rect(docked ? right - DOCK_W : left, dockY, docked ? DOCK_W : width, bodyBottom - dockY) : EMPTY;
        int listW = docked ? width - DOCK_W - GAP : open ? 0 : width;
        Rect preview = !previewing ? EMPTY : upperH > 0 ? new Rect(left, bodyTop, width, upperH)
            : listW > 0 ? new Rect(left, bodyTop, listW, bodyH) : EMPTY;
        Rect list = preview.w == 0 && listW > 0 ? new Rect(left, bodyTop, listW, bodyH) : EMPTY;
        int pad = Math.min(GAP, dock.w / 4);
        int innerW = Math.max(0, dock.w - 2 * pad);
        int backWidth = Math.min(backW, innerW / 2);
        boolean hasDockHeader = open && dock.h >= ACTION_H + pad;
        Rect back = hasDockHeader ? new Rect(dock.x + pad, dock.y + pad, backWidth, ACTION_H) : EMPTY;
        int labelX = back.right() + GAP;
        Rect selection = hasDockHeader
            ? new Rect(labelX, back.y, Math.max(0, dock.right() - pad - labelX), ACTION_H) : EMPTY;
        int pickerY = hasDockHeader ? back.bottom() : dock.bottom();
        int viewportH = Math.max(0, dock.bottom() - pad - pickerY);
        int viewportW = Math.max(0, innerW - TRACK_W - 2);
        float scale = Math.min(1f, viewportW / (float) WIDTH);
        int pickerW = Math.min(viewportW, (int) Math.ceil(WIDTH * scale));
        int pickerH = (int) Math.ceil(EMBEDDED_HEIGHT * scale);
        Rect viewport = new Rect(dock.x + pad + (viewportW - pickerW) / 2, pickerY, pickerW, viewportH);
        Rect pickerTrack = pickerH > viewportH && viewportH > 0
            ? new Rect(dock.right() - pad - TRACK_W, pickerY, TRACK_W, viewportH) : EMPTY;
        return new EditorSettingsColorsLayout(heading, previewToggle, groups, list, dock, preview, back, selection, viewport, pickerTrack,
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
