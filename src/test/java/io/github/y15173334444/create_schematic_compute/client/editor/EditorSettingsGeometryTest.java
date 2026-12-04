package io.github.y15173334444.create_schematic_compute.client.editor;

import org.junit.jupiter.api.Test;

import static io.github.y15173334444.create_schematic_compute.client.editor.EditorSettingsScroll.*;
import static org.junit.jupiter.api.Assertions.*;

/** 共用滚动条与分段开关的几何契约。 / Geometry contracts of the shared scrollbar and the segmented switch. */
class EditorSettingsGeometryTest {

    @Test
    void thumbScalesWithTheVisibleShareAndNeverLeavesTheTrack() {
        assertEquals(0, thumbHeight(100, 0, 0));
        assertEquals(100, thumbHeight(100, 10, 10));        // 全可见 = 整条轨道 / fully visible = the whole track
        assertEquals(50, thumbHeight(100, 100, 50));
        assertEquals(MIN_THUMB, thumbHeight(100, 1000, 10)); // 下限 / the floor
        assertEquals(MIN_THUMB, thumbHeight(100, 1000, 1));
    }

    @Test
    void thumbTravelsTheFullTrackAcrossTheOffsetRange() {
        int trackY = 40, trackH = 120, thumbH = thumbHeight(trackH, 300, 100);
        assertEquals(40, thumbH);
        assertEquals(trackY, thumbY(trackY, trackH, thumbH, 0, 200));
        assertEquals(trackY + trackH - thumbH, thumbY(trackY, trackH, thumbH, 200, 200));
        // 中点：走了行程的一半 / halfway: half the travel
        assertEquals(trackY + (trackH - thumbH) / 2, thumbY(trackY, trackH, thumbH, 100, 200));
        // 越界的偏移被钳住 / out-of-range offsets are clamped
        assertEquals(trackY, thumbY(trackY, trackH, thumbH, -5, 200));
        assertEquals(trackY + trackH - thumbH, thumbY(trackY, trackH, thumbH, 999, 200));
        // 没有余量时贴着轨道顶 / no travel: pinned to the track top
        assertEquals(trackY, thumbY(trackY, trackH, trackH, 50, 0));
    }

    @Test
    void draggingMapsPixelsOntoOffsets() {
        // 轨道行程 80px 对应 200 行：拖 40px = 100 行 / 80 px of travel for 200 rows: a 40 px drag = 100 rows
        assertEquals(100, dragOffset(300, 340, 0, 80, 200));
        assertEquals(30, dragOffset(300, 300, 30, 80, 200)); // 没动 / no movement
        assertEquals(30, dragOffset(300, 340, 30, 0, 200));  // 没有行程 = 不动 / no travel
        assertEquals(0, clamp(-3, 10));
        assertEquals(10, clamp(99, 10));
    }

    @Test
    void segmentsSplitTheBandEvenlyAndHitOnlyInside() {
        int x = 20, y = 50, w = 300, n = 3;
        int sw = EditorSettingsSegments.width(w, n);
        assertEquals(97, sw); // (300 − 8) / 3
        for (int i = 0; i < n; i++) {
            int sx = EditorSettingsSegments.x(x, w, n, i);
            assertEquals(x + i * (sw + EditorSettingsSegments.GAP), sx);
            assertEquals(i, EditorSettingsSegments.hit(x, y, w, n, sx, y));                                        // 左缘 / left edge
            assertEquals(i, EditorSettingsSegments.hit(x, y, w, n, sx + sw - 1, y + EditorSettingsSegments.HEIGHT - 1)); // 右下角 / bottom-right
            assertEquals(-1, EditorSettingsSegments.hit(x, y, w, n, sx, y - 1));                                   // 上方 / above
            assertEquals(-1, EditorSettingsSegments.hit(x, y, w, n, sx, y + EditorSettingsSegments.HEIGHT));        // 下方 / below
        }
        assertEquals(-1, EditorSettingsSegments.hit(x, y, w, n, x + sw + 1, y + 5)); // 段间的缝 / the gap between segments
        assertEquals(-1, EditorSettingsSegments.hit(x, y, w, n, x - 1, y + 5));
        assertEquals(-1, EditorSettingsSegments.hit(x, y, w, n, x + w, y + 5));
        // 极窄的波段每段至少 1px / a very narrow band still gives every segment at least 1 px
        assertEquals(1, EditorSettingsSegments.width(2, 4));
    }
}
