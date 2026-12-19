package io.github.y15173334444.create_schematic_compute.client;

import io.github.y15173334444.create_schematic_compute.client.TerminalPlaneView.Layout;
import io.github.y15173334444.create_schematic_compute.client.TerminalPlaneView.Rect;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 终端面板布局的回归锚（2026-12-19 实机反馈「操作窗口占比小」）。
 * <p>
 * 适配缩放跟着平面高度走，所以平面能拿到多少高度，扫描区在屏上就有多大。布局于是：
 * 面板占屏幕 92%、宽度封顶在「面板高 + 40」（再宽只是在扫描区两侧留空白，稀释操作区占比）；
 * 标题栏兼作输入行；底部只留详情条 + 图例。本测试锁住这些不变量：
 * <ul>
 *   <li>平面 = 标题栏与底部条之间的全部高度，图例行正好收在面板底上方；</li>
 *   <li>适配缩放下扫描区占面板的面积份额（大窗口 ≥60%，小窗口 ≥35%）；</li>
 *   <li>标题 → 范围 → 搜索 → 朝向钮 → 回中钮 依次排开互不重叠，回中钮贴在关闭钮左侧；</li>
 *   <li>窄面板上标题让位（不足下限就整个不显示），搜索框宁窄不压按钮。</li>
 * </ul>
 * Regression anchor for the terminal panel layout (live feedback 2026-12-19: the operating area
 * was too small).
 * <p>
 * The fit zoom follows the plane's height, so the scan square on screen is exactly as tall as the
 * plane. The layout therefore takes 92% of the screen, caps the panel width at "panel height + 40"
 * (extra width only leaves dead space beside the scan square), folds the inputs into the title
 * bar and keeps only the detail card plus the legend under the plane. Pins:
 * <ul>
 *   <li>the plane takes all height between the title bar and the bottom strip, the legend row
 *       ending just above the panel's bottom edge;</li>
 *   <li>the scan square's share of the panel at the fit zoom (≥60% on a large window, ≥35% on a
 *       small one);</li>
 *   <li>title → range → search → heading button → recenter button lie in order without overlap,
 *       the recenter button hugging the close button;</li>
 *   <li>on a narrow panel the title yields (dropped whole under its floor) and the search box
 *       narrows rather than running under a button.</li>
 * </ul>
 */
class TerminalPlaneViewLayoutTest {

    /** 中文文案的典型宽度：朝向钮「北朝上」27px、范围标签 30px。
     *  Typical CJK widths: the heading label 27px, the range label 30px. */
    private static final int HEADING_LABEL_W = 27, RANGE_LABEL_W = 30;
    private static final int FIT_MARGIN = 8;

    private static Layout layout(int cw, int ch) {
        return TerminalPlaneView.layout(0, 0, cw, ch, HEADING_LABEL_W, RANGE_LABEL_W);
    }

    /** 适配缩放下扫描区的边长（px）。 / The scan square's side on screen at the fit zoom (px). */
    private static int squareSide(Rect plane) {
        return (int) Math.round(2 * 16 * TerminalPlane.fitZoom(16, plane.w(), plane.h(), 1, 0, FIT_MARGIN));
    }

    @Test
    @DisplayName("面板占屏幕 92%，宽度封顶在「面板高 + 40」；竖屏取宽的 92%")
    void panelIsLargeAndNearSquare() {
        // GUI 缩放 2 的 1080p：960×540 → 536×496 / 1080p at GUI scale 2
        assertEquals(536, PortableTerminalScreen.panelWidth(960, 540));
        assertEquals(496, (int) (540 * PortableTerminalScreen.PANEL_SHARE));
        // GUI 缩放 4 的 1080p：480×270 → 288×248 / 1080p at GUI scale 4
        assertEquals(288, PortableTerminalScreen.panelWidth(480, 270));
        // 竖屏：宽度是短板，不再封顶 / portrait: the width is the short side, no cap applies
        assertEquals((int) (300 * PortableTerminalScreen.PANEL_SHARE), PortableTerminalScreen.panelWidth(300, 600));
    }

    @Test
    @DisplayName("平面拿满标题栏与底部条之间的全部高度，图例行正好收在面板底上方")
    void planeTakesAllTheHeight() {
        Layout L = TerminalPlaneView.layout(10, 20, 536, 496, HEADING_LABEL_W, RANGE_LABEL_W);
        Rect plane = L.plane(), card = L.card();
        assertEquals(20 + 24, plane.y(), "平面紧贴标题栏 / the plane starts right under the title bar");
        assertEquals(496 - 68, plane.h(), "面板高 − 标题栏 24 − 底部条 44 / panel height − 24 title − 44 bottom");
        assertEquals(536 - 8, plane.w());
        assertEquals(plane.y() + plane.h() + 2, card.y());
        assertEquals(24, card.h());
        assertEquals(20 + 496 - 4, card.y() + card.h() + 2 + 12, "图例行收在面板底上方 4px / legend ends 4px above the bottom");
    }

    @Test
    @DisplayName("适配缩放下扫描区占面板的面积份额：大窗口 ≥60%，小窗口 ≥35%")
    void scanSquareDominatesThePanel() {
        // 回归锚：改动前面板占 80%、标题栏下还有独立输入行，536×496 的面板里扫描区只占约三成
        // Regression anchor: before the change (80% panel, a separate input row) the square took
        // about 30% of a panel this size
        Layout big = layout(536, 496);
        int side = squareSide(big.plane());
        assertEquals(big.plane().h() - 2 * FIT_MARGIN, side, "扫描区边长 = 平面高 − 边距 / square side = plane height − margins");
        assertTrue(side * side >= 0.60 * 536 * 496, "大窗口份额 / share on a large window: " + (side * side / (536.0 * 496)));
        Layout small = layout(288, 248);
        int smallSide = squareSide(small.plane());
        assertTrue(smallSide * smallSide >= 0.35 * 288 * 248,
            "小窗口份额 / share on a small window: " + (smallSide * smallSide / (288.0 * 248)));
    }

    @Test
    @DisplayName("输入行并进标题栏：标题 → 范围 → 搜索 → 朝向钮 → 回中钮，互不重叠")
    void inputsShareTheTitleBar() {
        Layout L = layout(536, 496);
        assertEquals(5, L.headingBtn().y());
        assertEquals(5, L.recenterBtn().y());
        // 回中钮右缘距关闭钮左缘（cx + cw − 18）6px
        // The recenter button ends 6px left of the close button (cx + cw − 18)
        assertEquals(536 - 18 - 6, L.recenterBtn().x() + L.recenterBtn().w());
        assertEquals(160, L.titleW(), "宽面板上标题拿到上限 / on a wide panel the title takes its cap");
        assertEquals(6 + L.titleW() + 8, L.rangeX());
        assertEquals(L.rangeX() + RANGE_LABEL_W + 4, L.rangeInputX());
        assertEquals(L.rangeInputX() + 44 + 8, L.searchX());
        assertTrue(L.searchW() >= 80);
        assertEquals(L.searchX() + L.searchW(), L.headingBtn().x() - 6, "搜索框右缘贴朝向钮左侧 6px");
        assertEquals(L.headingBtn().x() + L.headingBtn().w() + 6, L.recenterBtn().x());
    }

    @Test
    @DisplayName("窄面板：标题不足下限就整个不显示，搜索框宁窄也不压按钮")
    void narrowPanelDropsTheTitle() {
        Layout L = layout(288, 248);
        assertEquals(0, L.titleW());
        assertEquals(6, L.rangeX(), "没有标题时范围标签顶到左缘 / without a title the range label starts at the edge");
        assertTrue(L.searchW() >= 40);
        assertEquals(L.searchX() + L.searchW(), L.headingBtn().x() - 6);
        // 极窄面板：搜索框被压扁也不越界到朝向钮上
        // an extremely narrow panel squeezes the box flat rather than under a button
        Layout tiny = layout(200, 120);
        assertTrue(tiny.searchW() > 0);
        assertTrue(tiny.searchX() + tiny.searchW() <= tiny.headingBtn().x() - 6);
    }
}
