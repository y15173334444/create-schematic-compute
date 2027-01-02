package io.github.y15173334444.create_schematic_compute.client.editor;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** 教程拖拽折算：相邻投影差、出界冻结、重入不跳、松手安全点。 /
 *  The tutorial drag fold: consecutive-projection deltas, off-canvas freeze, no-jump re-entry, safe release. */
class TutorialDragFoldTest {

    @Test
    void deltasAreDifferencesOfConsecutiveProjections() {
        var fold = new TutorialDragFold();
        fold.anchor(10, 20);
        // 投影坐标下的相邻差：面板倾斜或缩放时跟手（窗口 dx/dy 做不到）。
        // Differences in projection space track a tilted or scaled panel (window deltas cannot).
        assertArrayEquals(new double[] {15, 26, 5, 6}, fold.drag(true, 15, 26, 99, -42), 1e-9);
        assertArrayEquals(new double[] {18, 30, 3, 4}, fold.drag(true, 18, 30, 1, 1), 1e-9);
    }

    @Test
    void offCanvasFreezesAtTheLastForwardedPoint() {
        var fold = new TutorialDragFold();
        fold.anchor(10, 20);
        fold.drag(true, 15, 26, 5, 6);
        // 出界：零增量钉在最后转发点，绝不用哨兵或窗口增量继续平移。
        // Off canvas: zero delta pinned at the last forwarded point — never the sentinel, never window deltas.
        assertArrayEquals(new double[] {15, 26, 0, 0}, fold.drag(false, -1000, -1000, 30, 40), 1e-9);
        assertArrayEquals(new double[] {15, 26, 0, 0}, fold.drag(false, -1000, -1000, 30, 40), 1e-9);
    }

    @Test
    void reEntryReAnchorsWithoutJumping() {
        var fold = new TutorialDragFold();
        fold.anchor(10, 20);
        fold.drag(true, 15, 26, 5, 6);
        fold.drag(false, -1000, -1000, 0, 0);           // 出界冻结 / freeze
        // 重入：零增量重锚——出界段的位移绝不跳进画面；此后转发点跟随指针运动（带冻结偏移）。
        // Re-entry: zero-delta re-anchor — the excursion never jumps in; the forwarded point
        // then tracks the pointer's motion from the frozen spot.
        assertArrayEquals(new double[] {15, 26, 0, 0}, fold.drag(true, 315, 426, 300, 400), 1e-9);
        assertArrayEquals(new double[] {20, 32, 5, 6}, fold.drag(true, 320, 432, 5, 6), 1e-9);
    }

    @Test
    void releaseLandsOnTheLastForwardedPointAndNeverTheSentinel() {
        var fold = new TutorialDragFold();
        fold.anchor(10, 20);
        fold.drag(true, 15, 26, 5, 6);
        fold.drag(false, -1000, -1000, 0, 0);
        // 出界松手 = 最后转发点（安全松手）；折算器收口后不可复用。
        // Releasing off canvas lands on the last forwarded point (safe release); the fold closes after use.
        assertArrayEquals(new double[] {15, 26}, fold.release(), 1e-9);
        fold.reset();
        assertNull(fold.release());
    }

    @Test
    void neverOnCanvasForwardsNothing() {
        var fold = new TutorialDragFold();
        // 从未上过画布：拖拽不转发（调用方吞掉手势），松手交给既有哨兵语义（不可能有进行中手势）。
        // Never on canvas: drags forward nothing (the caller swallows the gesture) and the release
        // keeps the established sentinel semantics (no gesture can be in flight).
        assertNull(fold.drag(false, -1000, -1000, 0, 0));
        assertNull(fold.release());
    }
}
