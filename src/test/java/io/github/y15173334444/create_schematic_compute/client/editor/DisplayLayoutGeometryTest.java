package io.github.y15173334444.create_schematic_compute.client.editor;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 显示布局画布让位几何的回归测试：画布永远在浮窗左缘以内、四周留边、保持屏幕比例并居中；
 * 放不下时给零尺寸而不是负数。
 * <p>Regression tests for the display-layout canvas's yielding geometry: the canvas always
 * stays left of the flyout, keeps its margins and aspect, and centres itself; when nothing
 * fits it reports zero size rather than going negative.</p>
 */
class DisplayLayoutGeometryTest {

    private static final float WIDE = 16f / 9f;
    private static final int MARGIN = 30;

    @Test
    @DisplayName("矮窗：高度是瓶颈，上下各留边距 / a short window is height-bound with a margin above and below")
    void heightBound() {
        int[] r = DisplayLayoutGeometry.area(854, 480, 832, 0, WIDE, MARGIN);
        int h = 480 - 2 * MARGIN;
        assertEquals(h, r[3], "高度占满可用区");
        assertEquals((int) (h * WIDE), r[2], "宽度按比例");
        assertEquals((480 - h) / 2, r[1], "竖向居中");
        assertCentredUnder(r, 832);
    }

    @Test
    @DisplayName("窄窗：宽度是瓶颈，左右各留边距 / a narrow window is width-bound with a margin on both sides")
    void widthBound() {
        int[] r = DisplayLayoutGeometry.area(640, 480, 618, 0, WIDE, MARGIN);
        int w = 618 - 2 * MARGIN;
        assertEquals(w, r[2], "宽度占满可用区");
        assertEquals((int) (w / WIDE), r[3], "高度按比例");
        assertEquals(MARGIN, r[0], "左边距");
        assertCentredUnder(r, 618);
    }

    @Test
    @DisplayName("浮窗展开时画布让位，右缘不越过浮窗 / an open flyout shrinks the canvas and it never reaches the flyout")
    void canvasYieldsToTheFlyout() {
        int[] open = DisplayLayoutGeometry.area(854, 480, 832 - 200, 0, WIDE, MARGIN);
        int[] closed = DisplayLayoutGeometry.area(854, 480, 832, 0, WIDE, MARGIN);
        assertTrue(open[2] < closed[2] && open[3] < closed[3], "浮窗展开后画布变小");
        assertTrue(open[0] >= MARGIN && open[0] + open[2] <= 832 - 200, "画布整块在浮窗左缘以内");
        assertCentredUnder(open, 832 - 200);
    }

    @Test
    @DisplayName("可用区右缘不越过屏宽 / the usable edge never exceeds the screen")
    void rightEdgeIsClampedToTheScreen() {
        int[] r = DisplayLayoutGeometry.area(640, 480, 5000, 0, WIDE, MARGIN);
        assertArrayEquals(DisplayLayoutGeometry.area(640, 480, 640, 0, WIDE, MARGIN), r);
    }

    @Test
    @DisplayName("顶部让位之后画布不压上去 / the canvas clears the reserved top strip")
    void canvasClearsTheTopInset() {
        int[] r = DisplayLayoutGeometry.area(640, 480, 618, 26, WIDE, MARGIN);
        assertTrue(r[1] >= 26 + MARGIN, "画布顶不低于让位加边距");
        assertTrue(r[1] + r[3] <= 480 - MARGIN, "画布底不低于下边距");
    }

    @Test
    @DisplayName("放不下时给零尺寸，不出负数 / nothing fits gives zero size, never negative")
    void degenerateAreaIsZeroSized() {
        int[] r = DisplayLayoutGeometry.area(60, 480, 58, 0, WIDE, MARGIN);
        assertEquals(0, r[2]);
        assertEquals(0, r[3]);
        assertTrue(r[0] >= 0 && r[1] >= 0);
    }

    @Test
    @DisplayName("宽长比非法时回落 16:9 / an unusable aspect falls back to 16:9")
    void invalidAspectFallsBack() {
        int[] bad = DisplayLayoutGeometry.area(640, 480, 618, 0, Float.NaN, MARGIN);
        int[] zero = DisplayLayoutGeometry.area(640, 480, 618, 0, 0f, MARGIN);
        int[] good = DisplayLayoutGeometry.area(640, 480, 618, 0, WIDE, MARGIN);
        assertArrayEquals(good, bad, "NaN 回落");
        assertArrayEquals(good, zero, "0 回落");
    }

    /** 矩形在可用区内水平居中。/ The rect is horizontally centred inside its usable area. */
    private static void assertCentredUnder(int[] r, int rightEdge) {
        int left = r[0], right = r[0] + r[2];
        assertTrue(left >= 0 && right <= rightEdge, "矩形在可用区内：" + left + ".." + right + " / " + rightEdge);
        assertTrue(Math.abs(left - (rightEdge - right)) <= 1, "左右余量相等（差不超过取整误差）");
    }
}
