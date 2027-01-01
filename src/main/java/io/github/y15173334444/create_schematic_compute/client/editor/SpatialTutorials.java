package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.*;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;

import java.util.List;

import static io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Feedback.*;

/** 世界坐标与姿态换算。读数按输出引脚顺序预排，示例独立于玩家位置。
 *  World Position and Pose Convert. Script the outputs in pin order, independent of player location. */
final class SpatialTutorials {
    static final NodeTutorial POSITION = position();
    static final NodeTutorial POSE_CONVERT = poseConvert();

    private SpatialTutorials() {}

    // 方块中心 (10.5, 64.5, 20.5)，forwardYaw 为 0°，所以 Y 加偏移、Z 减偏移。
    // At the block centre (10.5, 64.5, 20.5) with forwardYaw 0°, add the Y offset and subtract Z.
    private static NodeTutorial position() {
        String id = NodeType.POSITION.id;
        String line = TutorialUi.PREFIX + "line." + id + ".";
        var s = new ControlTutorialScript(NodeType.POSITION);
        var panel = s.panel(s.adjust("offsetY", 2), s.adjust("offsetZ", 3));
        var three = Node.constant("three", 0, 3);
        var two = Node.constant("two", 0, 2);
        var y3 = s.wire(three, 1);
        var y2 = s.wire(two, 1);
        var z3 = s.wire(three, 2);
        var z2 = s.wire(two, 2);

        // 线值等于手填值时也要保留占用状态。 / A wire matching the manual value still occupies the pin.
        String manual = "X 10.5 · Y 66.5 · Z 17.5";
        String bothThree = "X 10.5 · Y 67.5 · Z 17.5";
        String bothTwo = "X 10.5 · Y 66.5 · Z 18.5";
        return new NodeTutorial(id, List.of(three, two, new Node(id, id, 1)), List.of(),
            List.of(s.line("intro"), s.line("predict")), List.of(s.demo(three, 1), s.demo(two, 2)),
            s.line("result"), new Practice(s.line("invite"), s.line("task"), line + "invalid", line + "occupied"),
            List.of(
                new Scene(List.of(), manual, HINT, line + "empty"),
                new Scene(List.of(y3), bothThree, HINT, line + "y_only"),
                new Scene(List.of(y2), manual, HINT, line + "y_unchanged"),
                new Scene(List.of(z2), bothTwo, HINT, line + "z_only"),
                new Scene(List.of(z3), manual, HINT, line + "z_unchanged"),
                new Scene(List.of(y3, z2), "X 10.5 · Y 67.5 · Z 18.5", CORRECT, line + "correct"),
                new Scene(List.of(y2, z3), manual, RETRY, line + "swapped"),
                new Scene(List.of(y3, z3), bothThree, RETRY, line + "both_three"),
                new Scene(List.of(y2, z2), bothTwo, RETRY, line + "both_two")), panel);
    }

    // 固定俯仰和偏航，只改变滚转。0° 时输出对调，90° 时第二项取反。
    // Hold pitch and yaw fixed. At 0° roll the outputs swap, at 90° the second input changes sign.
    private static NodeTutorial poseConvert() {
        String id = NodeType.POSE_CONVERT.id;
        String line = TutorialUi.PREFIX + "line." + id + ".";
        String readout = TutorialUi.PREFIX + id + ".readout.";
        var s = new ControlTutorialScript(NodeType.POSE_CONVERT);
        var pitch = Node.constant("pitch", 0, 30);
        var yaw = Node.constant("yaw", 0, 10);
        var roll = Node.constant("roll", 0, 90);
        var a = s.wire(pitch, 0);
        var b = s.wire(yaw, 1);
        return new NodeTutorial(id, List.of(pitch, yaw, roll, new Node(id, id, 1)), List.of(a, b),
            List.of(s.line("intro"), s.line("predict")), List.of(s.demo(roll, 2)), s.line("result"),
            new Practice(s.line("invite"), s.line("task"), line + "fixed", line + "occupied"),
            List.of(
                new Scene(List.of(a, b), readout + "zero", HINT, line + "empty"),
                new Scene(List.of(a, b, s.wire(pitch, 2)), readout + "thirty", RETRY, line + "thirty"),
                new Scene(List.of(a, b, s.wire(yaw, 2)), readout + "ten", RETRY, line + "ten"),
                new Scene(List.of(a, b, s.wire(roll, 2)), readout + "ninety", CORRECT, line + "correct")));
    }
}
