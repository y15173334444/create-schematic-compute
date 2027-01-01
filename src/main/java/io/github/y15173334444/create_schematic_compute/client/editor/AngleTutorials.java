package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Node;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;

import static io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Feedback.*;

/** 双输入角度课。每条路径单独核对引脚顺序、空脚和同源分线。
 *  Two-input angle lessons cover pin order, missing inputs and fan-out from the same source. */
final class AngleTutorials {
    static final NodeTutorial ATAN2 = atan2();
    static final NodeTutorial ANGLE_UNWRAP = compare();
    static final NodeTutorial DIRECTION = direction();

    private AngleTutorials() {}

    private static NodeTutorial atan2() {
        var y = Node.constant("positive", 0, 1);
        var x = Node.constant("negative", 0, -1);
        var s = new MathTutorialScript(NodeType.ATAN2, y, x);
        return s.twoSteps(y, x,
            s.empty("atan2(0, 0) → 0°"),
            s.onlyA(y, "atan2(1, 0) = 90°", "y_only"),
            s.onlyA(x, "atan2(-1, 0) = -90°", "y_negative"),
            s.onlyB(x, "atan2(0, -1) = 180°", "x_only"),
            s.onlyB(y, "atan2(0, 1) = 0°", "x_positive"),
            s.pair(y, x, "atan2(1, -1) = 135°", CORRECT, "correct"),
            s.pair(x, y, "atan2(-1, 1) = -45°", RETRY, "swapped"),
            s.pair(x, x, "atan2(-1, -1) = -135°", RETRY, "both_negative"),
            s.pair(y, y, "atan2(1, 1) = 45°", RETRY, "both_positive"));
    }

    private static NodeTutorial compare() {
        var a = Node.constant("a359", 0, 359);
        var b = Node.constant("b1", 0, 1);
        var controls = new ControlTutorialScript(NodeType.ANGLE_UNWRAP);
        var panel = controls.panelWithRetry(TutorialUi.PREFIX + "line.angle_unwrap.mode_retry", controls.adjust("mode", 1));
        var s = new MathTutorialScript(NodeType.ANGLE_UNWRAP, panel, a, b);
        return s.twoSteps(a, b,
            s.empty("0° - 0° = 0°"),
            s.onlyA(a, "359° - 0° = 359°", "a_only"),
            s.onlyA(b, "1° - 0° = 1°", "a_small"),
            s.onlyB(b, "0° - 1° → 359°", "b_only"),
            s.onlyB(a, "0° - 359° → 1°", "b_large"),
            s.pair(a, b, "359° - 1° = 358°", CORRECT, "correct"),
            s.pair(b, a, "1° - 359° → 2°", RETRY, "swapped"),
            s.pair(a, a, "359° - 359° = 0°", RETRY, "same"),
            s.pair(b, b, "1° - 1° = 0°", RETRY, "same"));
    }

    // 手填 B=(3,4,0)。接线覆盖 Bx 和 By，摘线时受影响的行回到手填值。
    // Start with B=(3,4,0). Wires override Bx and By independently and deletion restores each field.
    private static NodeTutorial direction() {
        var four = Node.constant("four", 0, 4);
        var three = Node.constant("three", 0, 3);
        var controls = new ControlTutorialScript(NodeType.DIRECTION);
        var panel = controls.panel(controls.adjust("bx", 3), controls.adjust("by", 4));
        var s = new MathTutorialScript(NodeType.DIRECTION, panel, four, three);
        String key = TutorialUi.PREFIX + "direction.readout.";
        return s.twoSteps(four, three,
            s.empty(key + "x3_y4"),
            s.onlyA(four, key + "x4_y4", "bx_only"),
            s.onlyA(three, key + "x3_y4", "bx_unchanged"),
            s.onlyB(three, key + "x3_y3", "by_only"),
            s.onlyB(four, key + "x3_y4", "by_unchanged"),
            s.pair(four, three, key + "x4_y3", CORRECT, "correct"),
            s.pair(three, four, key + "x3_y4", RETRY, "swapped"),
            s.pair(three, three, key + "x3_y3", RETRY, "both_three"),
            s.pair(four, four, key + "x4_y4", RETRY, "both_four"));
    }
}
