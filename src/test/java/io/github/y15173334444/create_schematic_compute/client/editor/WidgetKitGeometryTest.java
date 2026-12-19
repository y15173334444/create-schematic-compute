package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.CustomNodeType;
import io.github.y15173334444.create_schematic_compute.api.CustomNodeUi;
import io.github.y15173334444.create_schematic_compute.api.CustomPad;
import io.github.y15173334444.create_schematic_compute.api.CustomWidget;
import io.github.y15173334444.create_schematic_compute.api.NodeBodySpec;
import io.github.y15173334444.create_schematic_compute.graph.SpatialIndex;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 滑块 / 二维面板几何与值映射的回归锚：账本高度、行序号、线性映射的量化与钳制、
 * 值↔坐标互逆（y 轴屏幕向上为正）。
 * Regression anchors for slider/pad geometry and value mapping: ledger height, row
 * ordinals, quantize-and-clamp on the linear map, and value↔coordinate inversion (the y
 * axis grows up on screen).
 */
class WidgetKitGeometryTest {

    private static final CustomNodeType SPEC = new CustomNodeType("cscwidget:aviation", "A",
        List.of("x", "y", "s"), List.of(),
        List.of(
            new CustomNodeType.CustomParam("x", CustomNodeType.CustomParam.ParamKind.NUMBER, false),
            new CustomNodeType.CustomParam("y", CustomNodeType.CustomParam.ParamKind.NUMBER, false),
            new CustomNodeType.CustomParam("s", CustomNodeType.CustomParam.ParamKind.NUMBER, false),
            new CustomNodeType.CustomParam("mode", CustomNodeType.CustomParam.ParamKind.NUMBER)),
        new CustomNodeUi(NodeBodySpec.NONE,
            List.of(CustomWidget.slider("s", 0f, 90f, 1f)),
            List.of(new CustomPad("x", "y"))));

    @Test
    @DisplayName("账本：隐藏字段行、pad 块、widget 行同源 / ledger: hidden fields, pad block, widget row")
    void ledger() {
        // 1 个可见字段（mode）+ 0 BOOL/ITEM + 1 pad（72）+ 1 widget（18）+ 头部 6。
        assertEquals(6 + 18 + 72 + 18, SpatialIndex.customEditContentHeight(SPEC));
        assertEquals(72, SpatialIndex.customPadHeight());
        // 行序号：pad 紧随字段行，widget 在 pad 之后。
        assertEquals(1, EditWidgetGeometry.padRow(SPEC, 0));
        assertEquals(1 + CustomPad.PAD_ROWS, EditWidgetGeometry.widgetRowWithPads(SPEC, 0));
    }

    @Test
    @DisplayName("滑块映射：两端、量化、钳制 / slider mapping: ends, quantization, clamping")
    void sliderMapping() {
        CustomWidget slider = CustomWidget.slider("s", 0f, 90f, 1f);
        assertEquals(0f, EditWidgetGeometry.sliderValueAt(slider, 0, 10, 110), 1e-6f);
        assertEquals(90f, EditWidgetGeometry.sliderValueAt(slider, 110, 10, 110), 1e-6f);
        assertEquals(45f, EditWidgetGeometry.sliderValueAt(slider, 60, 10, 110), 1e-6f);
        // 越界钳制到两端。
        assertEquals(0f, EditWidgetGeometry.sliderValueAt(slider, -50, 10, 110), 1e-6f);
        assertEquals(90f, EditWidgetGeometry.sliderValueAt(slider, 500, 10, 110), 1e-6f);
        // 量化：步长 5 → 落在 5 的格点。
        CustomWidget coarse = CustomWidget.slider("s", 0f, 90f, 5f);
        assertEquals(45f, EditWidgetGeometry.sliderValueAt(coarse, 60, 10, 110), 1e-6f);
        assertEquals(40f, EditWidgetGeometry.sliderValueAt(coarse, 57, 10, 110), 1e-6f);
    }

    @Test
    @DisplayName("滑块值↔拇指坐标互逆 / slider value↔knob coordinate inversion")
    void sliderInverse() {
        CustomWidget slider = CustomWidget.slider("s", -10f, 10f, 0.5f);
        for (float v = -10f; v <= 10f; v += 2.5f) {
            int x = EditWidgetGeometry.sliderKnobX(slider, v, 0, 100);
            assertEquals(v, EditWidgetGeometry.sliderValueAt(slider, x, 0, 100), 0.6f);
        }
        assertEquals(0, EditWidgetGeometry.sliderKnobX(slider, -100f, 0, 100));
        assertEquals(100, EditWidgetGeometry.sliderKnobX(slider, 100f, 0, 100));
    }

    @Test
    @DisplayName("面板映射：x 右增、y 上增 / pad mapping: x grows right, y grows up")
    void padMapping() {
        assertEquals(-1f, EditWidgetGeometry.padAxisValue(-1f, 1f, 0, 0, 100, false), 1e-6f);
        assertEquals(1f, EditWidgetGeometry.padAxisValue(-1f, 1f, 100, 0, 100, false), 1e-6f);
        assertEquals(0f, EditWidgetGeometry.padAxisValue(-1f, 1f, 50, 0, 100, false), 0.02f);
        // y 轴：屏幕上端（坐标 0）= +max。
        assertEquals(1f, EditWidgetGeometry.padAxisValue(-1f, 1f, 0, 0, 100, true), 1e-6f);
        assertEquals(-1f, EditWidgetGeometry.padAxisValue(-1f, 1f, 100, 0, 100, true), 1e-6f);
    }

    @Test
    @DisplayName("面板值↔坐标互逆 / pad value↔coordinate inversion")
    void padInverse() {
        for (float v = -1f; v <= 1f; v += 0.25f) {
            int c = EditWidgetGeometry.padAxisCoord(-1f, 1f, v, 0, 100, false);
            assertEquals(v, EditWidgetGeometry.padAxisValue(-1f, 1f, c, 0, 100, false), 0.03f);
            int cy = EditWidgetGeometry.padAxisCoord(-1f, 1f, v, 0, 100, true);
            assertEquals(v, EditWidgetGeometry.padAxisValue(-1f, 1f, cy, 0, 100, true), 0.03f);
        }
        assertEquals(0, EditWidgetGeometry.padAxisCoord(-1f, 1f, -9f, 0, 100, false));
        assertEquals(100, EditWidgetGeometry.padAxisCoord(-1f, 1f, 9f, 0, 100, false));
    }

    @Test
    @DisplayName("量化守卫：NaN/越界落回 min / quantize guard: NaN/out-of-range falls to min")
    void quantizeGuard() {
        assertEquals(0f, EditWidgetGeometry.quantize(Float.NaN, 1f, 0f, 90f), 1e-6f);
        assertEquals(0f, EditWidgetGeometry.quantize(-5f, 1f, 0f, 90f), 1e-6f);
        assertEquals(90f, EditWidgetGeometry.quantize(500f, 1f, 0f, 90f), 1e-6f);
        assertTrue(EditWidgetGeometry.padBlockH() > 0);
    }
}
