package io.github.y15173334444.create_schematic_compute.client.renderer;

import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * AR 图面板的视口口径回归（批 2，2026-12-26 Mac 854×480 截图）。
 * Viewport contract regression for the AR panel (batch 2; the 2026-12-26 Mac 854×480 screenshot).
 *
 * <p>症状：GUI scale 2 下图标条落在 x≈416、高度只到 240、图偏左上、右半下半节点被裁——根因是
 * 逻辑画布（854×480 物理像素）与 Screen.width/height（427×240 GUI 逻辑）两种尺寸混用。本测试钉住
 * 统一口径：逻辑画布 = 窗口像素 ÷ GUI scale，scale 1/2/3 下右下角可见可点、裁剪框落在 FBO 内；
 * 奇数窗口下整数布局与事件坐标同用向上取整。</p>
 * <p>Symptom: at GUI scale 2 the icon rail landed at x≈416 with height 240, the graph sat in
 * the upper-left and the right / lower halves were culled — the root cause was mixing two
 * sizes, the logical canvas (854×480 physical) and Screen.width/height (427×240 GUI logical).
 * This test pins the unified rule: logical canvas = window pixels ÷ GUI scale; at scales 1/2/3
 * the bottom-right corner is visible and clickable and scissor rects land inside the FBO; on odd
 * windows the integer layout and the event coordinates share the rounded-up size.</p>
 */
class ArPanelViewMathTest {

    private static final int W = 854, H = 480;
    private static final Vector3f LOOK = new Vector3f(0, 0, -1);
    private static final Vector3f UP = new Vector3f(0, 1, 0);
    private static final Vector3f LEFT = new Vector3f(-1, 0, 0);

    /** GUI scale 1 / 2 / 3（854×480 = 2026-12-26 Mac 截图的窗口）。
     *  GUI scale 1 / 2 / 3 (854×480 = the 2026-12-26 Mac screenshot's window). */
    private static final int[] SCALES = {1, 2, 3};

    private static Vector3f ray(double mx, double my, int eventW, int eventH, int physW, int physH) {
        return ArPanelViewMath.pointerRay(mx, my, eventW, eventH, physW, physH, 70, LOOK, UP, LEFT);
    }

    @Test
    void scaleTwoIsExactlyTheLeakedGuiSize() {
        // 427×240 = 截图里图标条 x≈416 / 高 240 的那套尺寸 / the very size behind x≈416 / 240
        assertArrayEquals(new double[] {427, 240}, ArPanelViewMath.logicalSize(W, H, 2));
        assertArrayEquals(new int[] {427, 240}, ArPanelViewMath.layoutSize(W, H, 2));
    }

    @Test
    void logicalCanvasIsWindowPixelsOverGuiScale() {
        for (int scale : SCALES) {
            double[] v = ArPanelViewMath.logicalSize(W, H, scale);
            int[] lay = ArPanelViewMath.layoutSize(W, H, scale);
            assertEquals(W / (double) scale, v[0], 0.0, "logical width, scale " + scale);
            assertEquals(H / (double) scale, v[1], 0.0, "logical height, scale " + scale);
            // 整数布局恒为向上取整（= Screen.width/height）；只有整除时才与截断值相等
            // The integer layout always rounds up (= Screen.width/height); it equals the
            // truncated value only when the division is exact.
            assertEquals((int) Math.ceil(v[0]), lay[0], "layout width, scale " + scale);
            assertEquals((int) Math.ceil(v[1]), lay[1], "layout height, scale " + scale);
            assertEquals(W % scale == 0, lay[0] == (int) v[0], "differs from truncation iff not divisible");
            // 854÷3 不整除：布局 285，而正交投影覆盖 284.67——向下取整的 480/284 会让两侧差 1
            // 854 / 3 is not exact: the layout is 285 while the ortho covers 284.67 — truncating
            // would leave the two one apart.
            if (scale == 3) assertArrayEquals(new int[] {285, 160}, lay);
            // 纵横比与物理画布一致：面板 quad 不随 GUI scale 变形
            // Same aspect as the physical canvas: the panel quad never distorts with GUI scale.
            assertEquals(W / (double) H, v[0] / v[1], 1e-12, "aspect, scale " + scale);
        }
    }

    @Test
    void oddWindowRoundsTheEventSpaceUpLikeTheMouseHandler() {
        // 1441×813 @ GUI 3：未取整 480.33×271；事件坐标 / Screen.width 用向上取整 481×271。
        // 1441×813 at GUI 3: unrounded 480.33 × 271; event coordinates / Screen.width use the
        // rounded-up 481 × 271.
        int pw = 1441, ph = 813, scale = 3;
        double[] v = ArPanelViewMath.logicalSize(pw, ph, scale);
        int[] lay = ArPanelViewMath.layoutSize(pw, ph, scale);
        assertEquals(pw / (double) scale, v[0], 0.0, "ortho width stays unrounded");
        assertEquals(271.0, v[1], 0.0);
        assertArrayEquals(new int[] {481, 271}, lay, "event space rounds up");
        assertNotEquals((int) v[0], lay[0], "truncating to 480 would mix two integer sizes");

        // NDC 分母 = 向上取整的事件尺寸：最右一列事件（mx = 480）仍在视口内、对应物理列 1439
        // NDC denominator = the rounded-up event size: the last event column (mx = 480) stays
        // inside the view and maps to physical column 1439.
        double ndcX = 480.0 / lay[0] * 2.0 - 1.0;
        assertEquals(2.0 * (pw * 480.0 / lay[0]) / pw - 1.0, ndcX, 1e-12, "inverse of the MouseHandler mapping");
        assertTrue(ndcX < 1.0, "the last column is not the extreme edge");
        Vector3f last = ray(480, 135, lay[0], lay[1], pw, ph);
        assertTrue(last.x > 0 && last.x < 1, "last-column ray points right " + last);
        // 事件空间右缘之外的一列（mx = 481）才是视口极端边
        // The column just past the event space (mx = 481) is the extreme edge.
        assertEquals(1.0, 481.0 / lay[0] * 2.0 - 1.0, 0.0, "one past the last column = the edge");
    }

    @Test
    void bottomRightCornerIsVisibleAndCliquable() {
        for (int scale : SCALES) {
            double lw = W / (double) scale, lh = H / (double) scale;
            String tag = "scale " + scale + ": ";

            // UV(1,1) = 逻辑画布右下角 → 控件布局的右下角点可被指针命中
            // UV(1,1) = the logical canvas's bottom-right → the corner a widget layout reaches is hit.
            double[] c = ArPanelViewMath.canvasFromUv(1, 1, lw, lh);
            assertEquals(lw, c[0], 0.0, tag + "canvas x");
            assertEquals(lh, c[1], 0.0, tag + "canvas y");

            // 右下角 20×20 逻辑控件的 scissor（原版 applyScissor 公式）= FBO 右下角、边长 ×scale
            // The scissor of a 20×20 logical widget in the corner (the vanilla applyScissor
            // formula) = the FBO's bottom-right corner, side × scale.
            int x = (int) lw - 20, y = (int) lh - 20;
            int[] s = ArPanelViewMath.scissorRect(x, y, 20, 20, scale, H);
            assertEquals((int) (x * scale), s[0], tag + "scissor x");
            assertEquals(0, s[1], tag + "scissor y-from-bottom");
            assertEquals(20 * scale, s[2], tag + "scissor width");
            assertEquals(20 * scale, s[3], tag + "scissor height");
            assertTrue(s[0] + s[2] <= W && s[1] + s[3] <= H, tag + "scissor stays inside the FBO");

            // 整幅画布的 scissor 覆盖整幅 FBO（scale 3 的 284 取整差 < 1 个逻辑像素）
            // A whole-canvas scissor covers the whole FBO (scale 3 truncation < 1 logical pixel).
            int[] full = ArPanelViewMath.scissorRect(0, 0, (int) lw, (int) lh, scale, H);
            assertEquals(0, full[0], tag + "full x");
            assertEquals(0, full[1], tag + "full y");
            assertTrue(W - (full[0] + full[2]) < scale, tag + "full width, truncated at most one logical pixel");
            assertTrue(H - (full[1] + full[3]) < scale, tag + "full height, truncated at most one logical pixel");

            // 右下角指针 → 指向右下的相机射线；左上角 → 左上；中心 = 视线
            // A bottom-right pointer → a camera ray toward the lower right; top-left → upper
            // left; the centre = the look vector.
            int ew = (int) lw, eh = (int) lh;
            Vector3f br = ray(ew - 0.5, eh - 0.5, ew, eh, W, H);
            assertTrue(br.x > 0 && br.y < 0 && br.z < 0, tag + "bottom-right ray " + br);
            Vector3f tl = ray(0.5, 0.5, ew, eh, W, H);
            assertTrue(tl.x < 0 && tl.y > 0 && tl.z < 0, tag + "top-left ray " + tl);
            Vector3f mid = ray(ew / 2.0, eh / 2.0, ew, eh, W, H);
            assertEquals(0, mid.x, 1e-6, tag + "centre x");
            assertEquals(0, mid.y, 1e-6, tag + "centre y");
            assertEquals(-1, mid.z, 1e-6, tag + "centre z");
        }
    }

    @Test
    void headerBandIsOneBorderInclusiveRectangleForDrawingAndHitTesting() {
        float hw = 1f, hh = 0.6f;
        float[] r = ArPanelViewMath.headerRect(hw, hh);
        float b = ArPanelViewMath.BORDER;
        // x ∈ [−hw−边框, hw+边框]，y ∈ (hh+边框, hh+边框+头栏高]
        assertEquals(-hw - b, r[0], 1e-7f, "left");
        assertEquals(hh + b, r[1], 1e-7f, "bottom");
        assertEquals(hw + b, r[2], 1e-7f, "right");
        assertEquals(hh + b + ArPanelViewMath.HEADER_HEIGHT, r[3], 1e-7f, "top");

        // 内容上沿与头栏下沿之间那条边框缝不算头栏；带上沿外不算
        // The border gap between the content's top edge and the band's bottom is not header;
        // above the band's top edge is not either.
        assertFalse(ArPanelViewMath.onHeader(0, hh + b * 0.5f, hw, hh), "inside the border gap");
        assertTrue(ArPanelViewMath.onHeader(0, hh + b + 1e-4f, hw, hh), "just above the gap");
        assertFalse(ArPanelViewMath.onHeader(0, hh + b + ArPanelViewMath.HEADER_HEIGHT + 1e-3f, hw, hh), "above the band");
        // 横向含边框：内容半宽之外、边框之内仍可抓
        // Border included sideways: beyond the content's half-width but inside the border still grabs.
        assertTrue(ArPanelViewMath.onHeader(hw + b - 1e-3f, hh + b + 0.01f, hw, hh));
        assertFalse(ArPanelViewMath.onHeader(-(hw + b) - 1e-3f, hh + b + 0.01f, hw, hh));
        // 头栏与内容不相交 / the band and the content never overlap
        for (float lx = -1.2f; lx <= 1.2f; lx += 0.1f) {
            for (float ly = -0.8f; ly <= 0.9f; ly += 0.05f) {
                assertFalse(ArPanelViewMath.onHeader(lx, ly, hw, hh) && ArPanelViewMath.onContent(lx, ly, hw, hh),
                    "overlap at " + lx + "," + ly);
            }
        }
    }

    @Test
    void localToUvMatchesTheBasisRayMapping() {
        // 任意一条打到内容内的射线：rayPlaneLocal + uvFromLocal 必须与 rayUv 同值
        // For any ray hitting the content: rayPlaneLocal + uvFromLocal must equal rayUv.
        var basis = ArPanelBasis.fromYawPitchDeg(0, 0);
        float hw = 1f, hh = 0.6f;
        Vector3f origin = new Vector3f(0, 0, 3);
        for (float[] pt : new float[][] {{0.4f, -0.2f}, {-0.7f, 0.5f}, {0f, 0f}}) {
            Vector3f dir = new Vector3f(pt[0], pt[1], -3).normalize();
            float[] loc = ArPanelBasis.rayPlaneLocal(origin, dir, basis);
            float[] uv = ArPanelBasis.rayUv(origin, dir, basis, hw, hh);
            assertEquals(pt[0], loc[0], 1e-4f, "local x");
            assertEquals(pt[1], loc[1], 1e-4f, "local y");
            double[] mine = ArPanelViewMath.uvFromLocal(loc[0], loc[1], hw, hh);
            assertEquals(uv[0], mine[0], 1e-5, "u");
            assertEquals(uv[1], mine[1], 1e-5, "v");
        }
    }

    @Test
    void releaseOffPanelFinishesAtTheLastOnPanelPoint() {
        // 出界松手：哨兵 -1000 不得进入进行中的拖拽收尾
        // Released off-panel: the -1000 sentinel must not enter an in-flight drag finisher.
        double[] last = ArPanelViewMath.releasePoint(true, 120, 80, false, 0, 0);
        assertArrayEquals(new double[] {120, 80}, last, "off-panel → last on-panel point");
        double[] hit = ArPanelViewMath.releasePoint(true, 120, 80, true, 131, 92);
        assertArrayEquals(new double[] {131, 92}, hit, "on content → hit point");
        double[] none = ArPanelViewMath.releasePoint(false, 0, 0, false, 0, 0);
        assertArrayEquals(new double[] {ArPanelViewMath.OFF_PANEL, ArPanelViewMath.OFF_PANEL}, none,
            "never pressed on the panel → sentinel (no drag can be in flight)");
    }

    @Test
    void dragDeltaIsTheDifferenceOfProjectedPositions() {
        assertArrayEquals(new double[] {3, 5}, ArPanelViewMath.projectedDelta(10, 20, 13, 25));
        assertArrayEquals(new double[] {0, 0}, ArPanelViewMath.projectedDelta(10, 20, 10, 20));
        assertNull(ray(0, 0, 0, 0, W, H), "invalid event space");
        assertNull(ray(0, 0, 10, 10, 0, H), "invalid physical size");
    }
}
