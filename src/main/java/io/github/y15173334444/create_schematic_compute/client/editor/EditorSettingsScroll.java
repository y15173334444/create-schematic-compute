package io.github.y15173334444.create_schematic_compute.client.editor;

/**
 * 五页共用滚动条的几何：渲染、命中、拖拽同源。滑块长度按「可见 / 总量」等比，下限
 * {@link #MIN_THUMB}、不超过轨道；偏移在轨道行程上线性映射。
 * Geometry of the scrollbar shared by all five pages — the single source for rendering,
 * hit-testing and dragging. The thumb scales with visible / total, floored at {@link #MIN_THUMB}
 * and never longer than the track; the offset maps linearly onto the track's travel.
 */
final class EditorSettingsScroll {

    /** 轨道宽（像素）/ track width in pixels. */
    static final int WIDTH = 6;
    /** 滑块最短长度，保证可抓 / shortest thumb so it stays grabbable. */
    static final int MIN_THUMB = 10;

    private EditorSettingsScroll() {}

    /** 滑块长度；轨道或总量非正时为 0（不画滚动条）。 / Thumb length — 0 (no scrollbar) when the
     *  track or the total is not positive. */
    static int thumbHeight(int trackH, int total, int visible) {
        if (trackH <= 0 || total <= 0) return 0;
        return Math.min(trackH, Math.max(MIN_THUMB, (int) ((long) trackH * Math.max(1, visible) / total)));
    }

    /** 滑块顶边 y。 / The thumb's top edge. */
    static int thumbY(int trackY, int trackH, int thumbH, int offset, int maxOffset) {
        int travel = trackH - thumbH;
        if (travel <= 0 || maxOffset <= 0) return trackY;
        return trackY + travel * Math.max(0, Math.min(maxOffset, offset)) / maxOffset;
    }

    /** 拖拽推进：拇指自起点移动的距离换算成偏移增量（结果由调用方钳制）。 / Advance by a dragged
     *  thumb: the distance from the press point becomes an offset delta (the caller clamps). */
    static int dragOffset(double startY, double y, int startOffset, int travel, int maxOffset) {
        if (travel <= 0 || maxOffset <= 0) return startOffset;
        return startOffset + (int) Math.round((y - startY) * maxOffset / travel);
    }

    static int clamp(int value, int max) { return Math.max(0, Math.min(Math.max(0, max), value)); }
}
