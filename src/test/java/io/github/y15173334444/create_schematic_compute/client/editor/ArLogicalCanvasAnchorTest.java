package io.github.y15173334444.create_schematic_compute.client.editor;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * AR 图面板的缩放锚点回归（批 2）：逻辑画布与 Screen 尺寸必须同口径。
 * Zoom-anchor regression for the AR panel (batch 2): the logical canvas and the Screen size
 * must be the same size.
 *
 * <p>编辑器的平移项按 {@code Screen.width/2} 居中（{@code GraphEditor.transX}），缩放锚点修正却按
 * {@code host.canvasWidth()/2}（{@code ScreenTransform.anchorPanX}）。两者不等时，光标下的图点每缩放
 * 一次就按两中心之差 ×（1/新缩放 − 1/旧缩放）漂移——854×480、scale 2 下 Screen 宽 427 而画布宽
 * 854，维护者实测漂移 53 px 量级。批 2 把 AR 的逻辑画布统一为 GUI 逻辑尺寸后，两者恒等，只剩
 * 平移项的整像素取整差。</p>
 * <p>The editor's translation centres on {@code Screen.width / 2} ({@code GraphEditor.transX})
 * while the zoom-anchor correction divides by {@code host.canvasWidth() / 2}
 * ({@code ScreenTransform.anchorPanX}). When they differ, every zoom step drifts the graph point
 * under the cursor by the distance between the two centres × (1/newZoom − 1/oldZoom) — at
 * 854×480, scale 2 the Screen is 427 wide while the canvas is 854, a drift of the 53 px order
 * the maintainer measured. Batch 2 unifies the AR logical canvas on the GUI logical size, so the
 * two are always equal and only the translation's whole-pixel rounding remains.</p>
 */
class ArLogicalCanvasAnchorTest {

    private static final int W = 854, H = 480;

    /** 复刻编辑器的换算：图点在屏幕上的位置，缩放前后之差 = 漂移。
     *  The editor's transforms verbatim: the on-screen position of a graph point; its change
     *  across the zoom is the drift. */
    private static double drift(double mx, double screenW, double canvasW, float oldZoom, float newZoom) {
        float camX = 0f;
        long trans0 = Math.round(screenW / 2f + camX * oldZoom);
        double graphX = (mx - trans0) / oldZoom;
        float camX2 = ScreenTransform.anchorPanX(camX, mx, (float) canvasW, oldZoom, newZoom);
        long trans1 = Math.round(screenW / 2f + camX2 * newZoom);
        return graphX * newZoom + trans1 - mx;
    }

    @Test
    void unifiedLogicalCanvasKeepsTheAnchorWithinRounding() {
        for (int scale : new int[] {1, 2, 3}) {
            // 逻辑画布 = Screen 尺寸 = 窗口像素 ÷ GUI scale
            // Logical canvas = Screen size = window pixels ÷ GUI scale.
            double lw = W / (double) scale;
            for (double mx : new double[] {lw * 0.25, lw * 0.5, lw * 0.9}) {
                double one = drift(mx, lw, lw, 1f, ScreenTransform.zoomStep(1f, 1));
                double third = drift(mx, lw, lw, 1f, 4f / 3f);
                assertTrue(Math.abs(one) <= 1.0, "scale " + scale + " ×1.12 drift=" + one);
                assertTrue(Math.abs(third) <= 1.0, "scale " + scale + " ×4/3 drift=" + third);
            }
        }
    }

    @Test
    void mixedSizesReproduceTheMeasuredDrift() {
        // scale 2：Screen 宽 427、画布宽 854——旧实现的混用形态。camX 修正量 = 两中心之差 ×
        //（1/新缩放 − 1/旧缩放）≈ 53（维护者实测 53.25 的量级），折到屏幕上再乘新缩放。
        // Scale 2: Screen 427 wide, canvas 854 — the old implementation's mixed form. The camX
        // correction = the distance between the centres × (1/newZoom − 1/oldZoom) ≈ 53 (the
        // order of the maintainer's measured 53.25), times the new zoom on screen.
        float camXCorrection = ScreenTransform.anchorPanX(0f, 213, 854, 1f, 4f / 3f);
        assertEquals(53.5, camXCorrection, 0.5, "the ~53-unit pan correction of the mixed form");
        assertTrue(Math.abs(drift(213, 427, 854, 1f, 4f / 3f)) > 50, "the mixed anchor drifts");
        assertTrue(Math.abs(drift(213, 427, 854, 1f, ScreenTransform.zoomStep(1f, 1))) > 20,
            "even one wheel notch drifts noticeably when mixed");
    }
}
