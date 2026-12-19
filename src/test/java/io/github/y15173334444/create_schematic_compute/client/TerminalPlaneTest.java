package io.github.y15173334444.create_schematic_compute.client;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 便携终端 2D 平面纯内核（{@link TerminalPlane}）的回归锚。平面的渲染与命中共用这份几何，
 * 这里锁住坐标约定与交互规则（docs/portable-terminal-plane-plan.md §三、§六）：
 * <ul>
 *   <li>北朝上：右 = 东、下 = 南；朝向朝上的三个方位锚点（朝北 ≡ 北朝上、朝南旋转 180°、
 *       朝东时东在上北在左），以及「视线恒指上」；</li>
 *   <li>投影 / 反投影往返、锚点缩放下光标处的世界点不动、适配缩放铺满扫描区、平移钳制；</li>
 *   <li>网格间距自适应、拾取最近与并列、点击循环的优先级；</li>
 *   <li>标签全显 / 降级、翻转不越界；箭头转角与视线落点一致；四向字母落点。</li>
 * </ul>
 * Regression anchor for the terminal plane's pure kernel ({@link TerminalPlane}). Rendering and
 * hit-testing share this geometry; the tests pin the coordinate conventions and interaction rules
 * (docs/portable-terminal-plane-plan.md §3, §6):
 * <ul>
 *   <li>north-up: right = east, down = south; the three heading-up bearings (facing north ≡ north-up,
 *       facing south rotates 180°, facing east puts east up and north left) and "the view always
 *       points up";</li>
 *   <li>project / unproject round-trip, anchored zoom holding the world point under the cursor,
 *       fit zoom filling the scan square, the pan clamp;</li>
 *   <li>adaptive grid spacing, nearest-and-tie picking, click cycling priority;</li>
 *   <li>label all-or-priority fallback and edge flipping; the arrow angle matching the view heading;
 *       rim letter placement.</li>
 * </ul>
 */
class TerminalPlaneTest {

    private static final double EPS = 1e-9;
    private static final int CX = 100, CY = 50;
    private static final double ZOOM = 2;

    private static double[] northUp(double relX, double relZ) {
        return TerminalPlane.project(relX, relZ, 0, 0, ZOOM, 1, 0, CX, CY);
    }

    private static double[] headingUp(double yawDeg, double relX, double relZ) {
        double phi = TerminalPlane.headingPhi(yawDeg);
        return TerminalPlane.project(relX, relZ, 0, 0, ZOOM, Math.cos(phi), Math.sin(phi), CX, CY);
    }

    // ── 朝向 / orientation ──

    @Test
    @DisplayName("北朝上：东在右、南在下、北在上")
    void northUpPutsEastRightAndSouthDown() {
        var east = northUp(5, 0);
        assertEquals(CX + 10, east[0], EPS); assertEquals(CY, east[1], EPS);
        var south = northUp(0, 3);
        assertEquals(CX, south[0], EPS);      assertEquals(CY + 6, south[1], EPS);
        var northWest = northUp(-5, -3);
        assertEquals(CX - 10, northWest[0], EPS); assertEquals(CY - 6, northWest[1], EPS);
    }

    @Test
    @DisplayName("朝向朝上：朝北时与北朝上相同")
    void headingUpFacingNorthEqualsNorthUp() {
        var a = headingUp(180, 5, -3);
        var b = northUp(5, -3);
        assertEquals(b[0], a[0], EPS);
        assertEquals(b[1], a[1], EPS);
    }

    @Test
    @DisplayName("朝向朝上：朝南时平面旋转 180°（东到左、北到下）")
    void headingUpFacingSouthRotatesHalfTurn() {
        var eastNorth = headingUp(0, 5, -3);
        assertEquals(CX - 10, eastNorth[0], EPS);
        assertEquals(CY + 6, eastNorth[1], EPS);
    }

    @Test
    @DisplayName("朝向朝上：朝东时东在上、北在左")
    void headingUpFacingEastPutsEastUpAndNorthLeft() {
        var east = headingUp(-90, 1, 0);
        assertEquals(CX, east[0], EPS); assertEquals(CY - ZOOM, east[1], EPS);
        var north = headingUp(-90, 0, -1);
        assertEquals(CX - ZOOM, north[0], EPS); assertEquals(CY, north[1], EPS);
    }

    @Test
    @DisplayName("朝向朝上：任意 yaw 下视线方向恒投影到正上方")
    void viewAlwaysProjectsUpWhenHeadingUp() {
        for (double yaw : new double[]{0, 37, 90, 180, -90, -145, 359}) {
            double rad = Math.toRadians(yaw), d = 4;
            // 视线在平面上的投影：前向 = (−sin yaw, cos yaw)
            // The view's planar heading: forward = (−sin yaw, cos yaw)
            var ahead = headingUp(yaw, -Math.sin(rad) * d, Math.cos(rad) * d);
            assertEquals(CX, ahead[0], EPS, "yaw " + yaw);
            assertEquals(CY - d * ZOOM, ahead[1], EPS, "yaw " + yaw);
        }
    }

    @Test
    @DisplayName("箭头转角：箭头尖端落在视线投影上（两种朝向）")
    void arrowTipLandsOnTheViewHeading() {
        double d = 5, len = d * ZOOM;
        for (double yaw : new double[]{0, 37, 120, 180, -75}) {
            double rad = Math.toRadians(yaw);
            // 北朝上 / north-up
            double a = Math.toRadians(TerminalPlane.arrowRotationDeg(yaw, false));
            // 姿态里箭头朝上，长 len：旋转后尖端 = (len·sin a, −len·cos a)
            // The arrow points up in pose space, length len; rotated tip = (len·sin a, −len·cos a)
            double tipX = len * Math.sin(a), tipY = -len * Math.cos(a);
            var fwd = northUp(-Math.sin(rad) * d, Math.cos(rad) * d);
            assertEquals(fwd[0] - CX, tipX, EPS, "north-up yaw " + yaw);
            assertEquals(fwd[1] - CY, tipY, EPS, "north-up yaw " + yaw);
            // 朝向朝上：恒指上 / heading-up: always up
            assertEquals(0, TerminalPlane.arrowRotationDeg(yaw, true), 0.0);
        }
    }

    // ── 投影与相机 / projection and camera ──

    @Test
    @DisplayName("投影 / 反投影往返")
    void projectRoundTrips() {
        for (double phi : new double[]{0, 0.7, Math.PI / 2, 2.9, -1.1}) {
            double c = Math.cos(phi), s = Math.sin(phi);
            for (double[] p : new double[][]{{0, 0}, {12.5, -3.25}, {-40, 77}}) {
                double[] scr = TerminalPlane.project(p[0], p[1], 4, -6, 1.75, c, s, CX, CY);
                double[] back = TerminalPlane.unproject(scr[0], scr[1], 4, -6, 1.75, c, s, CX, CY);
                assertEquals(p[0], back[0], EPS, "phi " + phi);
                assertEquals(p[1], back[1], EPS, "phi " + phi);
            }
        }
    }

    @Test
    @DisplayName("锚点缩放：光标处的世界点缩放前后不动")
    void anchoredZoomHoldsTheWorldPoint() {
        double phi = TerminalPlane.headingPhi(30), c = Math.cos(phi), s = Math.sin(phi);
        double camX = 3, camZ = -2, zoom = 2, newZoom = 5;
        double ax = 40, ay = -25;
        double[] before = TerminalPlane.unproject(ax, ay, camX, camZ, zoom, c, s, 0, 0);
        double[] cam = TerminalPlane.zoomAnchored(camX, camZ, zoom, newZoom, c, s, ax, ay);
        double[] after = TerminalPlane.unproject(ax, ay, cam[0], cam[1], newZoom, c, s, 0, 0);
        assertEquals(before[0], after[0], EPS);
        assertEquals(before[1], after[1], EPS);
        // 视口中心处的锚点等价于相机不动 / an anchor at the viewport centre keeps the camera put
        double[] centre = TerminalPlane.zoomAnchored(camX, camZ, zoom, newZoom, c, s, 0, 0);
        assertEquals(camX, centre[0], EPS);
        assertEquals(camZ, centre[1], EPS);
    }

    @Test
    @DisplayName("适配缩放：扫描正方形连边距刚好铺满视口（含朝向朝上的斜置）")
    void fitZoomShowsTheWholeSquare() {
        int range = 16, w = 200, h = 120, margin = 6;
        double z = TerminalPlane.fitZoom(range, w, h, 1, 0, margin);
        assertEquals((h - 2 * margin) / (2.0 * range), z, EPS);
        var corner = TerminalPlane.project(range, range, 0, 0, z, 1, 0, w / 2.0, h / 2.0);
        assertEquals(w / 2.0 + range * z, corner[0], EPS);
        assertEquals(h - margin, corner[1], EPS);
        // 45° 斜置：包围盒半宽 = range·√2，同一个下移量仍落在边距上
        // Tilted 45°: bounding half-extent = range·√2 and the same extent still lands on the margin
        double c = Math.sqrt(0.5), s = Math.sqrt(0.5);
        double zt = TerminalPlane.fitZoom(range, w, h, c, s, margin);
        assertEquals((h - 2 * margin) / (2.0 * range * Math.sqrt(2)), zt, EPS);
        var tiltedCorner = TerminalPlane.project(range, range, 0, 0, zt, c, s, w / 2.0, h / 2.0);
        assertEquals(h - margin, tiltedCorner[1], EPS);
    }

    @Test
    @DisplayName("平移上限：任何缩放下两个轴都有余量，扫描区至少留 24px 在视口里")
    void panLimitLeavesRoomOnBothAxesAtAnyZoom() {
        int range = 16, w = 200, h = 120;
        double fit = TerminalPlane.fitZoom(range, w, h, 1, 0, 6);
        // 回归锚：旧口径「视图中心不出扫描正方形」在宽而矮的视口下，适配缩放时横轴恰为 0——
        // 斜着拖只动竖轴。现在两个轴在下限缩放时就都能拖。
        // Regression anchor: the old "view centre stays inside the scan square" rule gave the wide
        // axis exactly zero at the fit zoom on a wide, short viewport, so a diagonal drag moved only
        // the vertical axis. Both axes pan from the fit zoom on.
        double limWide = TerminalPlane.panLimit(range, fit, w, 1, 0);
        double limTall = TerminalPlane.panLimit(range, fit, h, 1, 0);
        assertEquals(range + (w / 2.0 - TerminalPlane.PAN_SLIVER_PX) / fit, limWide, EPS);
        assertEquals(range + (h / 2.0 - TerminalPlane.PAN_SLIVER_PX) / fit, limTall, EPS);
        assertTrue(limWide > 0 && limTall > 0);
        // 放大后以格计的余量收窄，但不会归零
        // Zoomed in, the room narrows in blocks but never reaches zero
        double zoomIn = fit * 4;
        double limIn = TerminalPlane.panLimit(range, zoomIn, h, 1, 0);
        assertEquals(range + (h / 2.0 - TerminalPlane.PAN_SLIVER_PX) / zoomIn, limIn, EPS);
        assertTrue(limIn > 0 && limIn < limTall);
        // 朝向朝上按包围盒算 / heading-up measures the bounding box
        double c = Math.sqrt(0.5), s = Math.sqrt(0.5);
        assertEquals(range * Math.sqrt(2) + (h / 2.0 - TerminalPlane.PAN_SLIVER_PX) / fit,
            TerminalPlane.panLimit(range, fit, h, c, s), EPS);
        assertEquals(limIn, TerminalPlane.clampPan(500, limIn), EPS);
        assertEquals(-limIn, TerminalPlane.clampPan(-500, limIn), EPS);
        assertEquals(3.5, TerminalPlane.clampPan(3.5, limIn), EPS);
        assertEquals(0, TerminalPlane.clampPan(9, 0), 0.0);
    }

    @Test
    @DisplayName("网格间距：屏幕上不小于 32px 的最小 2 的幂，封顶 64 格")
    void gridSpacingAdaptsToZoom() {
        assertEquals(1, TerminalPlane.gridSpacing(32));
        assertEquals(1, TerminalPlane.gridSpacing(80));
        assertEquals(2, TerminalPlane.gridSpacing(31));
        assertEquals(2, TerminalPlane.gridSpacing(16));
        assertEquals(4, TerminalPlane.gridSpacing(15.9));
        assertEquals(32, TerminalPlane.gridSpacing(1));
        assertEquals(64, TerminalPlane.gridSpacing(0.5));
        assertEquals(64, TerminalPlane.gridSpacing(0.05));
    }

    // ── 拾取 / picking ──

    @Test
    @DisplayName("拾取：半径内最近，并列取序号小者，越界不中")
    void pickTakesNearestAndBreaksTiesByIndex() {
        double[] xs = {10, 14, 100}, ys = {10, 10, 100};
        assertEquals(0, TerminalPlane.pick(12, 10, xs, ys, null, 3, 7));
        assertEquals(1, TerminalPlane.pick(13.5, 10, xs, ys, null, 3, 7));
        assertEquals(1, TerminalPlane.pick(19.5, 10, xs, ys, null, 3, 7));
        assertEquals(-1, TerminalPlane.pick(21.5, 10, xs, ys, null, 3, 7));
        assertEquals(-1, TerminalPlane.pick(50, 50, xs, ys, null, 3, 7));
        // 视口外的标记不可点 / off-viewport markers are not pickable
        assertEquals(-1, TerminalPlane.pick(10, 10, xs, ys, new boolean[]{false, false, true}, 3, 7));
        assertEquals(1, TerminalPlane.pick(11, 10, xs, ys, new boolean[]{false, true, false}, 3, 7));
    }

    @Test
    @DisplayName("点击循环：命中优先、近→远，选中在叠里就取下一个，到尾循环")
    void cyclePickPrefersMatchesAndWraps() {
        double[] xs = {10, 11, 12, 400}, ys = {10, 10, 11, 400};
        boolean[] match = {false, true, false, false};
        // 候选序 = [1(命中), 0, 2]
        // Candidate order = [1 (match), 0, 2]
        assertEquals(1, TerminalPlane.cyclePick(11, 10, xs, ys, null, match, 4, 7, -1));
        assertEquals(0, TerminalPlane.cyclePick(11, 10, xs, ys, null, match, 4, 7, 1));
        assertEquals(2, TerminalPlane.cyclePick(11, 10, xs, ys, null, match, 4, 7, 0));
        assertEquals(1, TerminalPlane.cyclePick(11, 10, xs, ys, null, match, 4, 7, 2), "到尾回首 / wraps to the first");
        assertEquals(1, TerminalPlane.cyclePick(11, 10, xs, ys, null, match, 4, 7, 3), "选中不在叠里取首个 / off-stack selection takes the first");
        // 无关键词：纯按列表序 / no query: plain list order
        assertEquals(0, TerminalPlane.cyclePick(11, 10, xs, ys, null, null, 4, 7, -1));
        assertEquals(1, TerminalPlane.cyclePick(11, 10, xs, ys, null, null, 4, 7, 0));
        assertEquals(2, TerminalPlane.cyclePick(11, 10, xs, ys, null, null, 4, 7, 1));
        assertEquals(0, TerminalPlane.cyclePick(11, 10, xs, ys, null, null, 4, 7, 2));
        assertEquals(-1, TerminalPlane.cyclePick(300, 300, xs, ys, null, match, 4, 7, -1));
        // 只剩一个可点时循环回到自己 / a single pickable candidate cycles back to itself
        assertEquals(0, TerminalPlane.cyclePick(11, 10, xs, ys, new boolean[]{true, false, false, false}, match, 4, 7, 0));
    }

    @Test
    @DisplayName("重叠计数：含自身，只数显示中的")
    void stackSizeCountsShownNeighbours() {
        double[] xs = {10, 11, 30}, ys = {10, 10, 30};
        assertEquals(2, TerminalPlane.stackSize(0, xs, ys, null, 3, 7));
        assertEquals(1, TerminalPlane.stackSize(2, xs, ys, null, 3, 7));
        assertEquals(1, TerminalPlane.stackSize(0, xs, ys, new boolean[]{true, false, true}, 3, 7));
    }

    // ── 标签 / labels ──

    @Test
    @DisplayName("标签盒：默认在右侧居中，右边放不下翻到左侧，上下内收")
    void labelBoxFlipsAndClamps() {
        assertArrayEquals(new int[]{55, 45, 40, 10}, TerminalPlane.labelBox(50, 50, 40, 10, 3, 2, 0, 0, 200, 120));
        assertArrayEquals(new int[]{150, 45, 40, 10}, TerminalPlane.labelBox(195, 50, 40, 10, 3, 2, 0, 0, 200, 120));
        assertArrayEquals(new int[]{55, 0, 40, 10}, TerminalPlane.labelBox(50, 2, 40, 10, 3, 2, 0, 0, 200, 120));
        assertArrayEquals(new int[]{55, 110, 40, 10}, TerminalPlane.labelBox(50, 118, 40, 10, 3, 2, 0, 0, 200, 120));
    }

    @Test
    @DisplayName("标签避让：全放得下全显")
    void labelsAllShowWhenTheyFit() {
        int[] lx = {55, 155}, ly = {45, 45}, lw = {30, 30}, lh = {10, 10};
        double[] mx = {50, 150, 999}, my = {50, 50, 999};   // stale tail point: must not take part
        boolean[] show = TerminalPlane.planLabels(new int[]{0, 1}, lx, ly, lw, lh, mx, my, 2, new boolean[]{false, false}, 3);
        assertArrayEquals(new boolean[]{true, true}, show);
    }

    @Test
    @DisplayName("标签避让：放不下时只留优先标签，且优先者先占位")
    void labelsFallBackToPriorityOnly() {
        // 两个标签互相重叠：优先的 1 号先占位，0 号让位
        // Two labels collide: the priority one (1) is placed first and 0 yields
        int[] lx = {55, 75}, ly = {45, 45}, lw = {30, 30}, lh = {10, 10};
        double[] mx = {50, 70}, my = {50, 50};
        boolean[] show = TerminalPlane.planLabels(new int[]{1, 0}, lx, ly, lw, lh, mx, my, 2, new boolean[]{false, true}, 3);
        assertArrayEquals(new boolean[]{false, true}, show);
        // 都不优先：放不下就都不显（不做零散的部分显示）
        // Neither is a priority: when they do not all fit none shows (no scattered partial set)
        show = TerminalPlane.planLabels(new int[]{0, 1}, lx, ly, lw, lh, mx, my, 2, new boolean[]{false, false}, 3);
        assertArrayEquals(new boolean[]{false, false}, show);
    }

    @Test
    @DisplayName("标签避让：压到别人的标记算冲突，同一叠的兄弟不算")
    void labelsYieldToOtherMarkersButNotStackSiblings() {
        // 0 号标签 (55..85, 45..55) 压到 1 号标记 (70,50)
        // Label 0 (55..85, 45..55) runs over marker 1 at (70,50)
        int[] lx = {55, 500}, ly = {45, 45}, lw = {30, 30}, lh = {10, 10};
        double[] mx = {50, 70}, my = {50, 50};
        boolean[] show = TerminalPlane.planLabels(new int[]{0, 1}, lx, ly, lw, lh, mx, my, 2, new boolean[]{true, false}, 3);
        assertFalse(show[0]);
        // 1 号与 0 号同叠：不挡 0 号的标签 / marker 1 shares 0's stack: it does not block label 0
        double[] mx2 = {50, 50.5}, my2 = {50, 50};
        show = TerminalPlane.planLabels(new int[]{0, 1}, lx, ly, lw, lh, mx2, my2, 2, new boolean[]{true, false}, 3);
        assertTrue(show[0]);
    }

    // ── 四向字母 / rim letters ──

    @Test
    @DisplayName("四向字母：贴矩形边框内缩，北朝上时落在四边中点")
    void rimPointLiesOnTheInsetBorder() {
        double[] north = TerminalPlane.rimPoint(0, -1, 0, 0, 200, 120, 8);
        assertEquals(100, north[0], EPS); assertEquals(8, north[1], EPS);
        double[] east = TerminalPlane.rimPoint(1, 0, 0, 0, 200, 120, 8);
        assertEquals(192, east[0], EPS); assertEquals(60, east[1], EPS);
        // 对角线先碰到上下边：内缩 52px，两轴各推进 52 / (1/√2) · (1/√2) = 52
        // The diagonal meets the top/bottom border first: 52px in, 52 along each axis
        double d = Math.sqrt(0.5);
        double[] diag = TerminalPlane.rimPoint(d, d, 0, 0, 200, 120, 8);
        assertEquals(152, diag[0], EPS);
        assertEquals(112, diag[1], EPS);
    }

    @Test
    @DisplayName("inRect：左上闭、右下开")
    void inRectIsHalfOpen() {
        assertTrue(TerminalPlane.inRect(10, 20, 10, 20, 5, 5));
        assertFalse(TerminalPlane.inRect(15, 20, 10, 20, 5, 5));
        assertFalse(TerminalPlane.inRect(10, 25, 10, 20, 5, 5));
        assertFalse(TerminalPlane.inRect(9.99, 22, 10, 20, 5, 5));
    }
}
