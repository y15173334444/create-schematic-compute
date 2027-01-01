package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.*;

import java.util.List;

import static io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Feedback.*;

/** 加法课与附属课程共用同一套声明。 / Add uses the same declarations as addon lessons. */
final class AddTutorial {
    private static final String LINE = TutorialUi.PREFIX + "line.";
    private static final Wire FIVE_A = new Wire("five", "float:0", "add", "float:0");
    private static final Wire FIVE_B = new Wire("five", "float:0", "add", "float:1");
    private static final Wire THREE_A = new Wire("three", "float:0", "add", "float:0");
    private static final Wire THREE_B = new Wire("three", "float:0", "add", "float:1");

    // 两个输入各有三种接法。算式为预写读数，仅按连线判定是否达成目标。
    // Each input has three states. Equations are scripted readouts and only wiring determines success.
    static final NodeTutorial COURSE = new NodeTutorial(
        "add",
        List.of(Node.constant("five", 0, 5), Node.constant("three", 0, 3), new Node("add", "add", 1)),
        List.of(THREE_B),
        List.of(line("intro", "trace"), line("predict", "predict")),
        List.of(new Demo(FIVE_A, line("demo", "connecting"))),
        line("result", "output"),
        new Practice(line("invite", "output"), line("practice", "task"), LINE + "invalid", LINE + "occupied_both"),
        List.of(
            new Scene(List.of(), "0 + 0 = 0", HINT, LINE + "empty"),
            new Scene(List.of(THREE_B), "0 + 3 = 3", HINT, LINE + "wire_a", LINE + "occupied_b"),
            new Scene(List.of(THREE_A), "3 + 0 = 3", HINT, LINE + "wire_b", LINE + "occupied_a"),
            new Scene(List.of(FIVE_A), "5 + 0 = 5", HINT, LINE + "finish_b", LINE + "occupied_a"),
            new Scene(List.of(FIVE_B), "0 + 5 = 5", HINT, LINE + "finish_a", LINE + "occupied_b"),
            new Scene(List.of(THREE_A, THREE_B), "3 + 3 = 6", RETRY, LINE + "need_five"),
            new Scene(List.of(FIVE_A, THREE_B), "5 + 3 = 8", CORRECT, LINE + "correct"),
            new Scene(List.of(THREE_A, FIVE_B), "3 + 5 = 8", ALTERNATE, LINE + "swapped"),
            new Scene(List.of(FIVE_A, FIVE_B), "5 + 5 = 10", ALTERNATE, LINE + "doubled")
        )
    );

    private static Line line(String dialogue, String caption) {
        return new Line(LINE + dialogue, TutorialUi.PREFIX + caption);
    }

    private AddTutorial() {}
}
