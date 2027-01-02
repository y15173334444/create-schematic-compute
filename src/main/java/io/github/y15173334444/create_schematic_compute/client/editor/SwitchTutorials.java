package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Node;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Practice;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;

import java.util.List;

import static io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Feedback.*;

/** 方向、反相、逻辑门与继电器。每种接线都对应一个预设读数。
 *  Direction, inversion, logic gates and relays. Each wiring has a scripted readout. */
final class SwitchTutorials {
    private static final Node ONE = Node.constant("one", 0, 1);

    static final NodeTutorial SPEED_CTRL = speedControl();
    static final NodeTutorial BOOL = bool();
    static final NodeTutorial GATE = gate();
    static final NodeTutorial OR = or();
    static final NodeTutorial AND = and();
    static final NodeTutorial TX_OUT = targetSpeed();
    static final NodeTutorial RELAY_A = relay(NodeType.RELAY_A);
    static final NodeTutorial RELAY_B = relay(NodeType.RELAY_B);

    private SwitchTutorials() {}

    // 手动反转已开启。方向脚上的 1 和 64 都会再反转一次。
    // Manual reverse is on. Either 1 or 64 on dir reverses the sign again.
    private static NodeTutorial speedControl() {
        var rpm = Node.constant("rpm", 0, 64);
        var s = new ControlTutorialScript(NodeType.SPEED_CTRL, rpm, ONE);
        return s.course(s.panel(s.adjust("rev", 1)), List.of(s.demo(rpm, 0), s.demo(ONE, 1)),
            s.scene(0, HINT, "empty"),
            s.scene(-64, HINT, "reverse", rpm),
            s.scene(-1, HINT, "slow", ONE),
            s.scene(0, HINT, "direction", null, ONE),
            s.scene(0, HINT, "direction", null, rpm),
            s.scene(64, CORRECT, "correct", rpm, ONE),
            s.scene(64, ALTERNATE, "shared", rpm, rpm),
            s.scene(1, RETRY, "swapped", ONE, rpm),
            s.scene(1, RETRY, "too_slow", ONE, ONE));
    }

    // 右口保留反转后的浮点值。变速器另行取整和限幅，目标只在对白与字幕中说明。
    // Show signed float RPM on the pin. Dialogue and captions explain the separate integer target.
    private static NodeTutorial targetSpeed() {
        var rpm = Node.constant("rpm", 0, 64.75f);
        var fast = Node.constant("fast", 0, 300);
        var s = new ControlTutorialScript(NodeType.TX_OUT, rpm, fast);
        var panel = s.panelWithRetry(TutorialUi.PREFIX + "line.tx_out.retry", s.adjust("rev", 1));
        return s.course(panel, List.of(s.demo(rpm, 0)),
            s.scene(0, HINT, "empty"),
            s.scene("-64.75", CORRECT, "correct", rpm),
            s.scene(-300, RETRY, "limited", fast));
    }

    private static NodeTutorial bool() {
        var quarter = Node.constant("quarter", 0, 0.25f);
        var negative = Node.constant("negative", 0, -1);
        var s = new ControlTutorialScript(NodeType.BOOL, quarter, negative);
        return s.course(s.panel(s.adjust("inverted", 1)), List.of(s.demo(quarter, 0)),
            s.scene(1, HINT, "empty"),
            s.scene(0, CORRECT, "correct", quarter),
            s.scene(1, RETRY, "negative", negative));
    }

    // 每种接法都从手动开启的首拍取样。先接关闭再接开启，展示优先级。
    // Sample each wiring on its first tick from an open gate. Wire Close before Open to show priority.
    private static NodeTutorial gate() {
        var s = new ControlTutorialScript(NodeType.GATE, ONE);
        return s.course(s.panel(s.adjust("current", 1)), List.of(s.demo(ONE, 0), s.demo(ONE, 2), s.demo(ONE, 1)),
            s.scene(0, HINT, "empty"),
            s.scene(1, HINT, "value", ONE),
            s.scene(0, HINT, "open_only", null, ONE),
            s.scene(0, HINT, "close_only", null, null, ONE),
            s.scene(1, HINT, "need_close", ONE, ONE),
            s.scene(0, HINT, "need_open", ONE, null, ONE),
            s.scene(0, HINT, "need_value", null, ONE, ONE),
            s.scene(1, CORRECT, "correct", ONE, ONE, ONE),
            s.scene(0, HINT, "toggle", null, null, null, ONE),
            s.scene(1, HINT, "steady", ONE, null, null, ONE),
            s.scene(0, HINT, "open_only", null, ONE, null, ONE),
            s.scene(0, HINT, "close_only", null, null, ONE, ONE),
            s.scene(1, HINT, "need_close", ONE, ONE, null, ONE),
            s.scene(0, HINT, "need_open", ONE, null, ONE, ONE),
            s.scene(0, HINT, "need_value", null, ONE, ONE, ONE),
            s.scene(1, ALTERNATE, "with_toggle", ONE, ONE, ONE, ONE));
    }

    private static NodeTutorial or() {
        var half = Node.constant("half", 0, 0.5f);
        var s = new ControlTutorialScript(NodeType.OR, half, ONE);
        return s.course(null, List.of(s.demo(half, 0), s.demo(ONE, 1)),
            s.scene(0, HINT, "empty"),
            s.scene(0, HINT, "half_a", half),
            s.scene(0, HINT, "half_b", null, half),
            s.scene(1, HINT, "one_a", ONE),
            s.scene(1, HINT, "one_b", null, ONE),
            s.scene(0, RETRY, "both_half", half, half),
            s.scene(1, CORRECT, "correct", half, ONE),
            s.scene(1, ALTERNATE, "swapped", ONE, half),
            s.scene(1, ALTERNATE, "both_one", ONE, ONE));
    }

    // 沿用「或门」的两个常量。只有从 1 拉出两根线，两个输入才都超过 0.5。
    // Use the same constants as OR. Only wiring 1 to both inputs puts each above 0.5.
    private static NodeTutorial and() {
        var half = Node.constant("half", 0, 0.5f);
        var s = new ControlTutorialScript(NodeType.AND, half, ONE);
        return s.course(null, List.of(s.demo(ONE, 0), s.demo(ONE, 1)),
            s.scene(0, HINT, "empty"),
            s.scene(0, HINT, "only_half_a", half),
            s.scene(0, HINT, "only_half_b", null, half),
            s.scene(0, HINT, "one_a", ONE),
            s.scene(0, HINT, "one_b", null, ONE),
            s.scene(0, RETRY, "both_half", half, half),
            s.scene(0, RETRY, "half_a", half, ONE),
            s.scene(0, RETRY, "half_b", ONE, half),
            s.scene(1, CORRECT, "correct", ONE, ONE));
    }

    // 两课固定同一对信号。触点空接和接 0.5 都选 A，练习仍要接上指定的常量。
    // Hold both signals fixed. An open contact and 0.5 both select A, but practice requires the specified wire.
    private static NodeTutorial relay(NodeType type) {
        var s = new ControlTutorialScript(type);
        var a = Node.constant("eight", 0, 8);
        var b = Node.constant("negative", 0, -3);
        var half = Node.constant("half", 0, 0.5f);
        boolean dual = type == NodeType.RELAY_A;
        String selectedA = dual ? "A 8 · B 0" : "8";
        String selectedB = dual ? "A 0 · B -3" : "-3";
        String line = TutorialUi.PREFIX + "line.relay.";
        return new NodeTutorial(type.id, List.of(a, b, half, ONE, new Node(type.id, type.id, 1)),
            List.of(s.wire(a, 0), s.wire(b, 1)), List.of(s.line("intro"), s.line("predict")),
            List.of(s.demo(dual ? ONE : half, 2)), s.line("result"),
            new Practice(s.line("invite"), s.line("task"), line + "fixed", line + "occupied"),
            List.of(s.scene(selectedA, HINT, "empty", a, b),
                s.scene(selectedB, RETRY, "eight", a, b, a),
                s.scene(selectedA, RETRY, "negative", a, b, b),
                s.scene(selectedA, dual ? RETRY : CORRECT, "half", a, b, half),
                s.scene(selectedB, dual ? CORRECT : RETRY, "one", a, b, ONE)));
    }
}
