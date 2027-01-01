package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.CustomNodeType;
import io.github.y15173334444.create_schematic_compute.api.CustomNodes;
import io.github.y15173334444.create_schematic_compute.api.client.CustomNodeTutorials;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.*;

import java.util.List;

/** 仅供集成测试的附属节点。 / Addon node fixture for integration tests only. */
final class AverageTutorialFixture {
    static final String MOD_ID = "csc_tutorial_test";
    static final CustomNodeType AVERAGE = new CustomNodeType(
        MOD_ID + ":average", "Average", List.of("A", "B"), List.of("mean"));
    private static final String KEY = "tutorial." + MOD_ID + ".average.";

    private AverageTutorialFixture() {}

    static void registerNode() {
        // 客户端教程只能读取预设值。 / The client tutorial must use scripted values only.
        CustomNodes.register(AVERAGE, ctx -> {
            throw new AssertionError("Tutorial playback invoked the server-side node behavior");
        });
        CustomNodes.admitToHost(AVERAGE.id(), CustomNodes.HOST_BLUEPRINT);
    }

    static void registerLesson() {
        CustomNodeTutorials.register(AVERAGE, lesson());
    }

    private static Line line(String step) {
        return new Line(KEY + step, KEY + step + ".caption");
    }

    private static NodeTutorial lesson() {
        // 左列两个常量，右列一个平均值节点。 / Two constants on the left, Average on the right.
        var nodes = List.of(Node.constant("four", 0, 4), Node.constant("eight", 0, 8),
            new Node("mean", AVERAGE.id(), 1));
        var fourA = new Wire("four", "float:0", "mean", "float:0");
        var fourB = new Wire("four", "float:0", "mean", "float:1");
        var eightA = new Wire("eight", "float:0", "mean", "float:0");
        var eightB = new Wire("eight", "float:0", "mean", "float:1");

        // 每一幕列出全部接线，读数由作者给定。 / Each scene lists all wires and a scripted readout.
        var scenes = List.of(
            new Scene(List.of(), "0", Feedback.HINT, KEY + "task"),
            new Scene(List.of(fourA), "2", Feedback.HINT, KEY + "need_eight"),
            new Scene(List.of(fourB), "2", Feedback.HINT, KEY + "need_eight"),
            new Scene(List.of(eightA), "4", Feedback.HINT, KEY + "need_four"),
            new Scene(List.of(eightB), "4", Feedback.HINT, KEY + "need_four"),
            new Scene(List.of(fourA, fourB), "4", Feedback.RETRY, KEY + "two_fours"),
            new Scene(List.of(eightA, eightB), "8", Feedback.RETRY, KEY + "two_eights"),
            new Scene(List.of(fourA, eightB), "6", Feedback.CORRECT, KEY + "correct"),
            new Scene(List.of(eightA, fourB), "6", Feedback.ALTERNATE, KEY + "swapped"));

        return new NodeTutorial("mean", nodes, List.of(), List.of(line("intro")),
            List.of(new Demo(fourA, line("first")), new Demo(eightB, line("second"))),
            line("result"),
            new Practice(line("invite"), line("task"), KEY + "invalid", KEY + "occupied"),
            scenes);
    }
}
