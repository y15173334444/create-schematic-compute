package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.*;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;

import java.util.ArrayList;
import java.util.List;

import static io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Feedback.*;

/** 数学课共用的引脚、对白和演示顺序。读数与判定由各课逐项声明。
 *  Shared pins, dialogue and demo order for math lessons. Each lesson supplies its readouts and verdicts. */
final class MathTutorialScript {
    private static final String LINE = TutorialUi.PREFIX + "line.";
    private final String id, lines, captions, pinLines;
    private final List<Node> nodes;
    private final Panel panel;
    private final String firstPin, secondPin;

    MathTutorialScript(NodeType type, Node... constants) {
        this(type, null, constants);
    }

    MathTutorialScript(NodeType type, Panel panel, Node... constants) {
        id = type.id;
        this.panel = panel;
        // 公式按脚本变量名接线，向量转角度用 Bx、By。其余从首行开始。
        // Formula uses script identifiers, Direction uses Bx and By. Other lessons start on the first row.
        switch (type) {
            case FORMULA -> { firstPin = "float:goal"; secondPin = "float:now"; }
            case DIRECTION -> { firstPin = "float:3"; secondPin = "float:4"; }
            default -> { firstPin = "float:0"; secondPin = "float:1"; }
        }
        // 保留加法课原有的翻译键。 / Keep the original Add translation keys.
        String prefix = type == NodeType.ADD ? "" : id + ".";
        lines = LINE + prefix;
        captions = TutorialUi.PREFIX + prefix;
        // 只有 A、B 输入才共用缺线提示。 / Only actual A and B inputs share those wiring hints.
        pinLines = switch (type) {
            case INTERP, ATAN2, DIRECTION, FORMULA -> lines;
            default -> type.inputs == 1 ? LINE + "unary." : LINE;
        };
        nodes = new ArrayList<>(List.of(constants));
        nodes.add(new Node(id, id, 1));
    }

    Wire toA(Node source) { return new Wire(source.key(), "float:0", id, firstPin); }
    Wire toB(Node source) { return new Wire(source.key(), "float:0", id, secondPin); }

    Scene empty(String readout) {
        return new Scene(List.of(), readout, HINT, lines + "empty");
    }

    Scene onlyA(Node source, String readout, String key) {
        return new Scene(List.of(toA(source)), readout, HINT, lines + key, pinLines + "occupied_a");
    }

    Scene onlyB(Node source, String readout, String key) {
        return new Scene(List.of(toB(source)), readout, HINT, lines + key, pinLines + "occupied_b");
    }

    Scene pair(Node a, Node b, String readout, Feedback feedback, String key) {
        return new Scene(List.of(toA(a), toB(b)), readout, feedback, lines + key);
    }

    Scene singleChoice(Node source, String readout, Feedback feedback, String key) {
        return new Scene(List.of(toA(source)), readout, feedback, lines + key);
    }

    NodeTutorial single(Node example, Scene... scenes) {
        return course(List.of(), List.of(demo(toA(example))), pinLines + "occupied", scenes);
    }

    NodeTutorial prewired(Wire initial, Wire remaining, Scene... scenes) {
        return course(List.of(initial), List.of(demo(remaining)), LINE + "occupied_both", scenes);
    }

    NodeTutorial twoSteps(Node a, Node b, Scene... scenes) {
        return course(List.of(), List.of(new Demo(toA(a), line("first", "first")), demo(toB(b))),
            LINE + "occupied_both", scenes);
    }

    private Line line(String dialogue, String caption) {
        return new Line(lines + dialogue, captions + caption);
    }

    private Demo demo(Wire wire) {
        return new Demo(wire, line("demo", "connecting"));
    }

    private NodeTutorial course(List<Wire> initial, List<Demo> demo, String occupied, Scene... scenes) {
        return new NodeTutorial(id, nodes, initial, List.of(line("intro", "trace"), line("predict", "predict")),
            demo, line("result", "output"),
            new Practice(line("invite", "output"), line("practice", "task"), pinLines + "invalid", occupied),
            List.of(scenes), panel);
    }
}
