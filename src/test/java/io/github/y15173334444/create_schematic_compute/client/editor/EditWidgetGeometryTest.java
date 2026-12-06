package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.CustomNodeType;
import io.github.y15173334444.create_schematic_compute.api.CustomNodeUi;
import io.github.y15173334444.create_schematic_compute.api.CustomWidget;
import io.github.y15173334444.create_schematic_compute.api.NodeBodySpec;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 编辑区组件几何的回归锚：滚动条的轨道/拇指推导（单调、两端贴合）、内容右缘让位、
 * 滚动钳制、widget 行序号与绘制/命中同源，以及步进/循环的值推进与格式化。
 * Regression anchors for the edit-area component geometry: the scrollbar rail/thumb
 * derivation (monotonic, flush at both ends), the content right edge yielding, scroll
 * clamping, the widget row ordinal shared by drawing and hit-testing, and the stepper/
 * cycler value advances plus formatting.
 */
class EditWidgetGeometryTest {

    private static CustomNodeType spec(int numbers, int bools, int items, List<CustomWidget> widgets) {
        var params = new ArrayList<CustomNodeType.CustomParam>();
        for (int i = 0; i < numbers; i++)
            params.add(new CustomNodeType.CustomParam("n" + i, CustomNodeType.CustomParam.ParamKind.NUMBER));
        for (int i = 0; i < bools; i++)
            params.add(new CustomNodeType.CustomParam("b" + i, CustomNodeType.CustomParam.ParamKind.BOOL));
        for (int i = 0; i < items; i++)
            params.add(new CustomNodeType.CustomParam("i" + i, CustomNodeType.CustomParam.ParamKind.ITEM));
        return new CustomNodeType("cscwidget:test", "W", List.of(), List.of(), params,
            new CustomNodeUi(NodeBodySpec.NONE, widgets));
    }

    @Test
    @DisplayName("溢出判定与内容右缘让位 / overflow detection and the content right edge")
    void overflowAndContentRight() {
        var small = spec(1, 0, 0, List.of());
        var big = spec(12, 0, 0, List.of(CustomWidget.stepper("n0", 1f)));
        assertEquals(0, EditWidgetGeometry.overflowRightPad(small));
        assertEquals(140 - EditWidgetGeometry.RIGHT_PAD, EditWidgetGeometry.contentRight(small, 140));
        assertTrue(EditWidgetGeometry.overflowRightPad(big) > 0);
        assertEquals(140 - EditWidgetGeometry.RIGHT_PAD - EditWidgetGeometry.SCROLLBAR_W - 2,
            EditWidgetGeometry.contentRight(big, 140));
        assertEquals(0, EditWidgetGeometry.maxScroll(small));
        assertTrue(EditWidgetGeometry.maxScroll(big) > 0);
        assertEquals(0, EditWidgetGeometry.clampScroll(big, -5));
        assertEquals(EditWidgetGeometry.maxScroll(big), EditWidgetGeometry.clampScroll(big, 10_000));
    }

    @Test
    @DisplayName("轨道/拇指：两端贴合、单调 / rail/thumb: flush at both ends, monotonic")
    void railAndThumb() {
        var big = spec(12, 0, 0, List.of());
        int editTop = 100, viewH = io.github.y15173334444.create_schematic_compute.graph.SpatialIndex.customEditViewHeight(big);
        int contentH = io.github.y15173334444.create_schematic_compute.graph.SpatialIndex.customEditContentHeight(big);
        int ry0 = EditWidgetGeometry.railY0(editTop);
        int ry1 = EditWidgetGeometry.railY1(editTop, viewH);
        assertTrue(ry1 > ry0);
        int thumbH = EditWidgetGeometry.thumbHeight(ry0, ry1, viewH, contentH);
        assertTrue(thumbH >= EditWidgetGeometry.MIN_THUMB_H);
        assertEquals(ry0, EditWidgetGeometry.thumbY0(ry0, ry1, thumbH, viewH, contentH, 0));
        assertEquals(ry1 - thumbH,
            EditWidgetGeometry.thumbY0(ry0, ry1, thumbH, viewH, contentH, EditWidgetGeometry.maxScroll(big)));
        int mid = EditWidgetGeometry.thumbY0(ry0, ry1, thumbH, viewH, contentH, EditWidgetGeometry.maxScroll(big) / 2);
        assertTrue(mid >= ry0 && mid <= ry1 - thumbH);
    }

    @Test
    @DisplayName("widget 行在 ITEM 行之后 / widget rows follow the ITEM rows")
    void widgetRowOrdinal() {
        var s = spec(3, 2, 1, List.of(CustomWidget.stepper("n0", 1f), CustomWidget.cycler("n1", 4)));
        assertEquals(3 + 2 + 1, EditWidgetGeometry.widgetRow(s, 0));
        assertEquals(3 + 2 + 1 + 1, EditWidgetGeometry.widgetRow(s, 1));
        assertEquals(0, EditWidgetGeometry.paramIndex(s, "n0"));
        assertEquals(-1, EditWidgetGeometry.paramIndex(s, "missing"));
    }

    @Test
    @DisplayName("值推进与格式化 / value advances and formatting")
    void values() {
        assertEquals(0f, EditWidgetGeometry.cycleNext(3f, 4));
        assertEquals(2f, EditWidgetGeometry.cycleNext(1f, 4));
        assertEquals(0f, EditWidgetGeometry.cycleNext(-1f, 4));
        assertEquals(1.5f, EditWidgetGeometry.stepNext(1f, 0.5f));
        assertTrue(Float.isNaN(EditWidgetGeometry.stepNext(Float.NaN, 1f)));
        assertEquals("3", EditWidgetGeometry.formatValue(3f));
        assertEquals("1.25", EditWidgetGeometry.formatValue(1.25f));
    }

    @Test
    @DisplayName("非溢出节点右缘不变 / non-overflow nodes keep their right edge")
    void noOverflowKeepsEdge() {
        var s = spec(1, 0, 0, List.of());
        assertFalse(io.github.y15173334444.create_schematic_compute.graph.SpatialIndex.customEditOverflows(s));
        assertEquals(0, EditWidgetGeometry.overflowRightPad(s));
    }
}
