package io.github.y15173334444.create_schematic_compute.api;

import io.github.y15173334444.create_schematic_compute.api.CustomNodeType.CustomParam;
import io.github.y15173334444.create_schematic_compute.api.CustomNodeType.CustomParam.ParamKind;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 节点 UI 声明面的回归锚：{@link NodeBodySpec} 的范围校验、{@link CustomWidget} 的
 * 两种形态与拒绝面、{@link CustomNodeUi} 的键唯一性，以及 {@link CustomNodeType} 的
 * 兼容构造与跨字段校验（按钮只能绑定已声明的 NUMBER 参数）。
 * Regression anchors for the node UI declaration face: NodeBodySpec range checks,
 * CustomWidget's two forms and rejection surface, CustomNodeUi key uniqueness, and
 * CustomNodeType's compatibility constructors plus the cross-field check (a widget may
 * bind a declared NUMBER param only).
 */
class CustomNodeUiTest {

    @Test
    @DisplayName("旧构造器保留零初值，只有 NUMBER 可设置有限非零初值 / Only NUMBER accepts finite nonzero defaults")
    void customNumberDefaults() {
        assertEquals(0f, new CustomParam("gain", ParamKind.NUMBER).defaultNumber());
        assertEquals(0f, new CustomParam("gain", ParamKind.NUMBER, false).defaultNumber());
        assertEquals(-2.5f, new CustomParam("gain", ParamKind.NUMBER, false, -2.5f).defaultNumber());
        for (float value : new float[]{ Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY })
            assertThrows(IllegalArgumentException.class, () -> new CustomParam("gain", ParamKind.NUMBER, true, value));
        for (var kind : List.of(ParamKind.BOOL, ParamKind.TEXT, ParamKind.ITEM))
            assertThrows(IllegalArgumentException.class, () -> new CustomParam("other", kind, true, 1f));
    }

    @Test
    @DisplayName("NodeBodySpec 范围 [0,max] 与 NONE / NodeBodySpec range [0,max] and NONE")
    void bodySpecRanges() {
        assertTrue(NodeBodySpec.NONE.isEmpty());
        assertEquals(new NodeBodySpec(0, 0), NodeBodySpec.NONE);
        assertEquals(120, new NodeBodySpec(120, 84).extraWidth());
        assertThrows(IllegalArgumentException.class, () -> new NodeBodySpec(-1, 0));
        assertThrows(IllegalArgumentException.class, () -> new NodeBodySpec(0, -1));
        assertThrows(IllegalArgumentException.class,
            () -> new NodeBodySpec(NodeBodySpec.MAX_EXTRA_WIDTH + 1, 0));
        assertThrows(IllegalArgumentException.class,
            () -> new NodeBodySpec(0, NodeBodySpec.MAX_EXTRA_HEIGHT + 1));
    }

    @Test
    @DisplayName("CustomWidget：步进/循环工厂与拒绝面 / CustomWidget: stepper/cycler factories and rejections")
    void widgetForms() {
        CustomWidget step = CustomWidget.stepper("gain", 0.5f);
        assertEquals(CustomWidget.Kind.STEPPER, step.kind());
        assertEquals(0.5f, step.step());

        CustomWidget cycle = CustomWidget.cycler("mode", 4);
        assertEquals(CustomWidget.Kind.CYCLER, cycle.kind());
        assertEquals(4, cycle.states());

        assertThrows(IllegalArgumentException.class, () -> CustomWidget.stepper("", 1f));
        assertThrows(IllegalArgumentException.class, () -> CustomWidget.stepper("gain", 0f));
        assertThrows(IllegalArgumentException.class, () -> CustomWidget.stepper("gain", Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> CustomWidget.cycler("mode", 1));
        assertThrows(IllegalArgumentException.class,
            () -> CustomWidget.cycler("mode", CustomWidget.MAX_CYCLER_STATES + 1));
        assertThrows(IllegalArgumentException.class,
            () -> new CustomWidget("gain", CustomWidget.Kind.STEPPER, 1f, 2));
        assertThrows(IllegalArgumentException.class,
            () -> new CustomWidget("mode", CustomWidget.Kind.CYCLER, 1f, 3));
    }

    @Test
    @DisplayName("CustomNodeUi 缺省化与键唯一 / CustomNodeUi defaults and key uniqueness")
    void uiDefaultsAndUniqueness() {
        assertTrue(CustomNodeUi.NONE.isEmpty());
        assertEquals(NodeBodySpec.NONE, new CustomNodeUi(null, null).body());
        assertTrue(new CustomNodeUi(null, null).widgets().isEmpty());

        assertThrows(IllegalArgumentException.class, () -> new CustomNodeUi(NodeBodySpec.NONE,
            List.of(CustomWidget.stepper("gain", 1f), CustomWidget.cycler("gain", 2))));
    }

    @Test
    @DisplayName("CustomNodeType 5 参兼容构造 = 无 UI / the 5-arg constructor carries no UI")
    void compatConstructorHasNoUi() {
        var spec = new CustomNodeType("m:n", "T", List.of("in"), List.of("out"),
            List.of(new CustomNodeType.CustomParam("gain", CustomNodeType.CustomParam.ParamKind.NUMBER)));
        assertEquals(CustomNodeUi.NONE, spec.ui());
    }

    @Test
    @DisplayName("CustomNodeType 跨字段校验：按钮绑定已声明的 NUMBER 参数 / widgets must bind declared NUMBER params")
    void widgetCrossFieldValidation() {
        var number = new CustomNodeType.CustomParam("gain", CustomNodeType.CustomParam.ParamKind.NUMBER);
        var text = new CustomNodeType.CustomParam("label", CustomNodeType.CustomParam.ParamKind.TEXT);
        CustomNodeUi ok = new CustomNodeUi(new NodeBodySpec(0, 40),
            List.of(CustomWidget.stepper("gain", 0.1f)));
        var spec = new CustomNodeType("m:n", "T", List.of(), List.of("out"), List.of(number, text), ok);
        assertEquals(1, spec.ui().widgetCount());
        assertEquals(40, spec.ui().body().extraHeight());

        assertThrows(IllegalArgumentException.class, () -> new CustomNodeType("m:n", "T", List.of(),
            List.of("out"), List.of(number), new CustomNodeUi(NodeBodySpec.NONE,
                List.of(CustomWidget.stepper("missing", 1f)))));
        assertThrows(IllegalArgumentException.class, () -> new CustomNodeType("m:n", "T", List.of(),
            List.of("out"), List.of(number, text), new CustomNodeUi(NodeBodySpec.NONE,
                List.of(CustomWidget.cycler("label", 3)))));
    }

    @Test
    @DisplayName("ui=null 规范化为 NONE / a null ui normalizes to NONE")
    void nullUiNormalizes() {
        var spec = new CustomNodeType("m:n", "T", List.of(), List.of(), List.of(), null);
        assertEquals(CustomNodeUi.NONE, spec.ui());
    }
}
