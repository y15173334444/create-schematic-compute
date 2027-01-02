package io.github.y15173334444.create_schematic_compute.client.editor;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** 教程拖拽折算：按下锚定、相邻投影差、出界冻结、重入重对齐（增量归零）、松手取有效点并复位。 /
 *  The tutorial drag fold: press anchoring, consecutive-projection deltas, off-canvas freeze,
 *  re-alignment on re-entry (zero delta), and releases on the valid hit with a reset. */
class TutorialDragFoldTest {

    @Test
    void deltasAreDifferencesOfConsecutiveProjections() {
        var fold = new TutorialDragFold();
        fold.anchor(10, 20);
        // 位置 = 当次投影；增量 = 相邻投影差（面板倾斜/缩放时跟手，窗口 dx/dy 做不到）。
        // Position = the projection; deltas are differences of consecutive projections, which
        // track a tilted or scaled panel (window deltas cannot).
        assertArrayEquals(new double[] {15, 26, 5, 6}, fold.drag(true, 15, 26), 1e-9);
        assertArrayEquals(new double[] {18, 30, 3, 4}, fold.drag(true, 18, 30), 1e-9);
    }

    @Test
    void firstDragWithoutAnchorStartsAtItsOwnProjection() {
        var fold = new TutorialDragFold();
        // 防御路径：无锚点的首拖位置 = 当次投影、增量归零——绝不从 (0,0) 累加出偏移。
        // Defensive path: an un-anchored first drag forwards its own projection with zero delta —
        // never an offset accumulated from (0, 0).
        assertArrayEquals(new double[] {315, 426, 0, 0}, fold.drag(true, 315, 426), 1e-9);
        assertArrayEquals(new double[] {320, 432, 5, 6}, fold.drag(true, 320, 432), 1e-9);
    }

    @Test
    void offCanvasFreezesAtTheLastValidPoint() {
        var fold = new TutorialDragFold();
        fold.anchor(10, 20);
        fold.drag(true, 15, 26);
        // 出界：零增量钉在最后有效点，绝不用哨兵或窗口增量继续平移。
        // Off canvas: zero delta pinned at the last valid point — never the sentinel, never window deltas.
        assertArrayEquals(new double[] {15, 26, 0, 0}, fold.drag(false, -1000, -1000), 1e-9);
    }

    @Test
    void reEntryRealignsThePositionAndZeroesTheDelta() {
        var fold = new TutorialDragFold();
        fold.anchor(10, 20);
        fold.drag(true, 15, 26);
        fold.drag(false, -1000, -1000);            // 出界冻结 / freeze
        // 重入：绝对坐标重新对齐鼠标投影（接线点得到点得到），增量归零（平移不跳）。
        // Re-entry: absolute coordinates re-align to the projection (wire drops land on their
        // pins) and the delta zeroes (the pan never jumps).
        assertArrayEquals(new double[] {315, 426, 0, 0}, fold.drag(true, 315, 426), 1e-9);
        // 之后继续相邻投影差——偏移不积累。 / Consecutive-projection deltas resume — offsets never accumulate.
        assertArrayEquals(new double[] {320, 432, 5, 6}, fold.drag(true, 320, 432), 1e-9);
    }

    @Test
    void releaseTakesTheCurrentHitOrTheLastValidPointAndResets() {
        var fold = new TutorialDragFold();
        fold.anchor(10, 20);
        fold.drag(true, 15, 26);
        // 画布内松手 = 当次有效命中。 / An on-canvas release lands on the current valid hit.
        assertArrayEquals(new double[] {9, 9}, fold.release(true, 9, 9), 1e-9);
        // 松手即复位。 / The fold resets with the release.
        assertNull(fold.release(false, 0, 0));

        fold.anchor(10, 20);
        fold.drag(true, 15, 26);
        fold.drag(false, -1000, -1000);
        // 出界松手 = 最后有效点（安全松手，哨兵绝不进编辑坐标）。 / An off-canvas release lands on
        // the last valid point (a safe release — the sentinel is never an edit coordinate).
        assertArrayEquals(new double[] {15, 26}, fold.release(false, 0, 0), 1e-9);
        assertNull(fold.release(false, 0, 0));
    }

    @Test
    void resetVoidsTheAnchorSoStalePointsCannotLeak() {
        var fold = new TutorialDragFold();
        fold.anchor(10, 20);
        fold.drag(true, 15, 26);
        fold.reset();   // 屏外按下 / a press off canvas
        // 残点不转发、不进松手。 / The stale point forwards nothing and cannot be a release point.
        assertNull(fold.drag(false, -1000, -1000));
        assertNull(fold.release(false, 0, 0));
        // 新手势从自身投影起。 / A new gesture starts from its own projection.
        assertArrayEquals(new double[] {315, 426, 0, 0}, fold.drag(true, 315, 426), 1e-9);
    }
}
