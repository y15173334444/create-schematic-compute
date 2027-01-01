package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Node;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;

import java.util.List;

import static io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Feedback.*;

/** 两个控制器从零历史取首个样本。只保留比例项，便于对照基准功率的作用。
 *  Both controllers start with empty history and only proportional gain to isolate the effect of base power. */
final class ControlTutorials {
    private static final Node TWO = Node.constant("two", 0, 2);
    private static final Node ONE = Node.constant("one", 0, 1);
    private static final Node FIVE = Node.constant("five", 0, 5);

    static final NodeTutorial PID = pid();
    static final NodeTutorial PID_POWER = power();
    static final NodeTutorial CLAMP = clamp();
    static final NodeTutorial MAP = map();

    private ControlTutorials() {}

    private static NodeTutorial pid() {
        var s = new ControlTutorialScript(NodeType.PID, TWO, ONE);
        var panel = s.panel(s.adjust("ki", 0), s.adjust("kd", 0), s.adjust("kp", 2));
        return s.course(panel, List.of(s.demo(TWO, 0), s.demo(ONE, 1)),
            s.scene(0, HINT, "empty"),
            s.scene(4, HINT, "need_pv", TWO),
            s.scene(-2, HINT, "need_sp", null, ONE),
            s.scene(2, HINT, "low_sp", ONE),
            s.scene(-4, HINT, "high_pv", null, TWO),
            s.scene(0, RETRY, "low_sp", ONE, ONE),
            s.scene(0, RETRY, "high_pv", TWO, TWO),
            s.scene(-2, RETRY, "reversed", ONE, TWO),
            s.scene(2, CORRECT, "correct", TWO, ONE));
    }

    private static NodeTutorial power() {
        var s = new ControlTutorialScript(NodeType.PID_POWER, TWO, ONE);
        var panel = s.panel(s.adjust("ki", 0), s.adjust("kd", 0));
        // 先接基准，便于看清它怎样与修正量相加。练习允许任意顺序。
        // Wire the base first to show how the correction adds to it. Practice allows any order.
        return s.course(panel, List.of(s.demo(ONE, 2), s.demo(TWO, 0), s.demo(ONE, 1)),
            s.scene(0, HINT, "empty"),
            s.scene(4, HINT, "need_base", TWO),
            s.scene(2, HINT, "low_sp", ONE),
            s.scene(-2, HINT, "need_base", null, ONE),
            s.scene(-4, HINT, "high_pv", null, TWO),
            s.scene(1, HINT, "need_sp", null, null, ONE),
            s.scene(2, HINT, "high_base", null, null, TWO),
            s.scene(2, HINT, "need_base", TWO, ONE),
            s.scene(0, HINT, "equal", TWO, TWO),
            s.scene(0, HINT, "equal", ONE, ONE),
            s.scene(-2, HINT, "reversed", ONE, TWO),
            s.scene(5, HINT, "need_pv", TWO, null, ONE),
            s.scene(3, HINT, "low_sp", ONE, null, ONE),
            s.scene(-1, HINT, "need_sp", null, ONE, ONE),
            s.scene(-3, HINT, "high_pv", null, TWO, ONE),
            s.scene(6, HINT, "high_base", TWO, null, TWO),
            s.scene(4, HINT, "high_base", ONE, null, TWO),
            s.scene(0, HINT, "high_base", null, ONE, TWO),
            s.scene(-2, HINT, "high_base", null, TWO, TWO),
            s.scene(3, CORRECT, "correct", TWO, ONE, ONE),
            s.scene(1, RETRY, "equal", TWO, TWO, ONE),
            s.scene(1, RETRY, "equal", ONE, ONE, ONE),
            s.scene(-1, RETRY, "reversed", ONE, TWO, ONE),
            s.scene(4, RETRY, "high_base", TWO, ONE, TWO),
            s.scene(2, RETRY, "high_base", TWO, TWO, TWO),
            s.scene(2, RETRY, "high_base", ONE, ONE, TWO),
            s.scene(0, RETRY, "high_base", ONE, TWO, TWO));
    }

    private static NodeTutorial clamp() {
        var low = Node.constant("low", 0, -5);
        var s = new ControlTutorialScript(NodeType.CLAMP, FIVE, low);
        return s.course(s.panel(s.adjust("min", -2), s.adjust("max", 2)), List.of(s.demo(FIVE, 0)),
            s.scene(0, HINT, "empty"),
            s.scene(-2, RETRY, "lower", low),
            s.scene(2, CORRECT, "correct", FIVE));
    }

    private static NodeTutorial map() {
        var twelve = Node.constant("twelve", 0, 12);
        var s = new ControlTutorialScript(NodeType.MAP, FIVE, twelve);
        return s.course(s.panel(s.adjust("in_max", 10), s.adjust("out_max", 100)), List.of(s.demo(twelve, 0)),
            s.scene(0, HINT, "empty"),
            s.scene(50, RETRY, "middle", FIVE),
            s.scene(120, CORRECT, "correct", twelve));
    }
}
