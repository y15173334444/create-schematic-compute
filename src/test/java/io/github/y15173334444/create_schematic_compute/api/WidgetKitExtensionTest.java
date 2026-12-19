package io.github.y15173334444.create_schematic_compute.api;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 附属节点套件扩展（滑块 / 二维面板 / 接入只读 / 字段行收编）的声明面回归锚。
 * Declaration-face regression anchors for the kit extension: sliders, 2-D pads, the
 * read-only pin binding, and the field-row opt-out.
 */
class WidgetKitExtensionTest {

    @Test
    @DisplayName("滑块工厂：范围、量化步长、默认不绑引脚 / slider factory: range, step, no pin")
    void sliderFactory() {
        CustomWidget slider = CustomWidget.slider("tilt", 0f, 90f, 1f);
        assertEquals(CustomWidget.Kind.SLIDER, slider.kind());
        assertEquals(0f, slider.min());
        assertEquals(90f, slider.max());
        assertEquals(1f, slider.step());
        assertEquals(-1, slider.pin());
        assertEquals(0, slider.states());
    }

    @Test
    @DisplayName("滑块拒绝面：范围倒置/非有限、步长非正 / slider rejections")
    void sliderRejections() {
        assertThrows(IllegalArgumentException.class, () -> CustomWidget.slider("tilt", 90f, 0f, 1f));
        assertThrows(IllegalArgumentException.class, () -> CustomWidget.slider("tilt", 0f, 0f, 1f));
        assertThrows(IllegalArgumentException.class,
            () -> CustomWidget.slider("tilt", Float.NaN, 90f, 1f));
        assertThrows(IllegalArgumentException.class, () -> CustomWidget.slider("tilt", 0f, 90f, 0f));
        assertThrows(IllegalArgumentException.class, () -> CustomWidget.slider("tilt", 0f, 90f, -1f));
        assertThrows(IllegalArgumentException.class,
            () -> new CustomWidget("tilt", CustomWidget.Kind.SLIDER, 1f, 3, 0f, 90f, -1));
    }

    @Test
    @DisplayName("绑引脚工厂与校验 / pin-bound factories and validation")
    void pinBinding() {
        assertEquals(2, CustomWidget.slider("tilt", 0f, 90f, 1f, 2).pin());
        assertEquals(3, CustomWidget.stepper("gain", 0.1f, 3).pin());
        assertEquals(1, CustomWidget.cycler("mode", 2, 1).pin());
        assertThrows(IllegalArgumentException.class,
            () -> new CustomWidget("gain", CustomWidget.Kind.STEPPER, 1f, 0, 0f, 0f, -2));
    }

    @Test
    @DisplayName("二维面板：默认 -1..1、不绑引脚 / pad defaults to -1..1 without pins")
    void padDefaults() {
        CustomPad pad = new CustomPad("x", "y");
        assertEquals(-1f, pad.minX());
        assertEquals(1f, pad.maxX());
        assertEquals(-1f, pad.minY());
        assertEquals(1f, pad.maxY());
        assertEquals(-1, pad.xPin());
        assertEquals(-1, pad.yPin());
        assertEquals(4, CustomPad.PAD_ROWS);
    }

    @Test
    @DisplayName("二维面板拒绝面：同键/空键/范围倒置/非法引脚 / pad rejections")
    void padRejections() {
        assertThrows(IllegalArgumentException.class, () -> new CustomPad("x", "x"));
        assertThrows(IllegalArgumentException.class, () -> new CustomPad("", "y"));
        assertThrows(IllegalArgumentException.class,
            () -> new CustomPad("x", "y", -1, -1, 1f, -1f, -1f, 1f));
        assertThrows(IllegalArgumentException.class,
            () -> new CustomPad("x", "y", -2, -1));
    }

    @Test
    @DisplayName("UI 键唯一性跨 widget 与 pad / key uniqueness spans widgets and pads")
    void keysUniqueAcrossWidgetsAndPads() {
        assertThrows(IllegalArgumentException.class, () -> new CustomNodeUi(NodeBodySpec.NONE,
            List.of(CustomWidget.slider("x", -1f, 1f, 0.01f)),
            List.of(new CustomPad("x", "y"))));
        assertThrows(IllegalArgumentException.class, () -> new CustomNodeUi(NodeBodySpec.NONE,
            List.of(), List.of(new CustomPad("x", "y"), new CustomPad("y", "z"))));
        assertEquals(1, new CustomNodeUi(NodeBodySpec.NONE, List.of(),
            List.of(new CustomPad("x", "y"))).padCount());
    }

    @Test
    @DisplayName("跨字段：引脚越界 / pins outside the input range")
    void pinRangeValidation() {
        var x = number("x");
        assertThrows(IllegalArgumentException.class, () -> new CustomNodeType("m:n", "T",
            List.of("in"), List.of(), List.of(x),
            new CustomNodeUi(NodeBodySpec.NONE,
                List.of(CustomWidget.slider("x", -1f, 1f, 0.01f, 1)))));
        assertThrows(IllegalArgumentException.class, () -> new CustomNodeType("m:n", "T",
            List.of("in0", "in1"), List.of(), List.of(x),
            new CustomNodeUi(NodeBodySpec.NONE, List.of(),
                List.of(new CustomPad("x", "y", 0, 2)))));
    }

    @Test
    @DisplayName("字段行收编：fieldRow=false 必须被组件呈现 / fieldRow=false requires a presenter")
    void fieldRowOptOut() {
        var hidden = new CustomNodeType.CustomParam("x", CustomNodeType.CustomParam.ParamKind.NUMBER, false);
        var y = number("y");
        var ok = new CustomNodeType("m:n", "T", List.of("in"), List.of(),
            List.of(hidden, y),
            new CustomNodeUi(NodeBodySpec.NONE, List.of(),
                List.of(new CustomPad("x", "y"))));
        assertTrue(ok.params().get(0).fieldRow() == false);

        assertThrows(IllegalArgumentException.class, () -> new CustomNodeType("m:n", "T",
            List.of("in"), List.of(), List.of(hidden),
            new CustomNodeUi(NodeBodySpec.NONE, List.of())));
        assertThrows(IllegalArgumentException.class, () -> new CustomNodeType("m:n", "T",
            List.of("in"), List.of(),
            List.of(new CustomNodeType.CustomParam("label", CustomNodeType.CustomParam.ParamKind.TEXT, false)),
            new CustomNodeUi(NodeBodySpec.NONE, List.of())));
    }

    @Test
    @DisplayName("兼容构造：2 参 CustomParam 默认渲染字段行 / the 2-arg CustomParam renders its field row")
    void compatParamDefaults() {
        var p = new CustomNodeType.CustomParam("x", CustomNodeType.CustomParam.ParamKind.NUMBER);
        assertTrue(p.fieldRow());
        var ui = new CustomNodeUi(NodeBodySpec.NONE, List.of());
        assertEquals(0, ui.padCount());
    }

    private static CustomNodeType.CustomParam number(String key) {
        return new CustomNodeType.CustomParam(key, CustomNodeType.CustomParam.ParamKind.NUMBER);
    }
}
