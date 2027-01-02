package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.*;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.PinType;

import java.util.Arrays;
import java.util.List;

import static io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Feedback.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.*;

/** 封装三课只预排手势、读数和反馈。真实的内线决定引脚类型。
 *  Script gestures, readings and feedback. Real inner wires determine the pin types. */
final class EncapTutorials {
    private static final String LINE = TutorialUi.PREFIX + "line.";
    // 脚本按未接线时的端口寻址。图中内线的类型段随接线改变。
    // Script addresses refer to unwired ports. The actual graph retypes the inner wires.
    private static final String PORT = "empty:0";
    static final NodeTutorial BOX = box();
    static final NodeTutorial INPUT = input();
    static final NodeTutorial OUTPUT = output();

    private EncapTutorials() {}

    static boolean contains(NodeTutorial course) {
        return course != null && (course == BOX || course == INPUT || course == OUTPUT);
    }

    static int color(PinType type) {
        return switch (type) {
            case VEC3 -> NodeRenderer.CV();
            case AUDIO -> NodeRenderer.CWA();
            case FLOAT -> NodeRenderer.CW();
            case EMPTY -> NodeRenderer.CPE();
        };
    }

    static Line line(NodeType type, String key) {
        String suffix = type.id + "." + key;
        return new Line(LINE + suffix, TutorialUi.PREFIX + suffix);
    }

    private static Practice practice(NodeType type) {
        return new Practice(line(type, "invite"), line(type, "task"), LINE + type.id + ".invalid",
            LINE + type.id + ".occupied");
    }

    static void configure(NodeGraph graph, GraphNode node, Node spec) {
        switch (node.type) {
            case ENCAPSULATION -> install(graph, node);
            case VEC3_CONST -> {
                node.params[0] = 3;
                node.params[1] = 4;
                node.params[2] = 0;
            }
            case ENCAP_INPUT -> node.displayText = "V";
            case ENCAP_OUTPUT -> node.displayText = switch (spec.key()) {
                case "pass" -> "V";
                case "lengthOut" -> "L";
                default -> "S";
            };
            default -> {}
        }
    }

    // 开场和接线复用同一份子图定义，父图引脚取自子节点 ID。
    // Share one subgraph recipe across the opening and exercise. Parent pins use the child IDs.
    static void install(NodeGraph graph, GraphNode box) {
        var child = NodeGraph.isolatedPreview();
        var input = child.addNode(ENCAP_INPUT, 0, 0);
        var length = child.addNode(VEC3_LENGTH, 0, 0);
        var output = child.addNode(ENCAP_OUTPUT, 0, 0);
        input.displayText = "V";
        output.displayText = "L";
        if (!child.addConnectionWithPinIds(input.id, input.outputPinId(0), length.id, length.inputPinId(0))
                || !child.addConnectionWithPinIds(length.id, length.outputPinId(0), output.id, output.inputPinId(0)))
            throw new IllegalStateException("Invalid vector length subgraph");
        box.subGraph = child;
        graph.signalGraphChange();
    }

    private static NodeTutorial box() {
        var type = ENCAPSULATION;
        var graph = NodeGraph.isolatedPreview();
        var box = graph.addNode(type, 0, 0);
        install(graph, box);
        var send = new Wire("vector", "vec3:0", type.id, box.inputPinId(0));
        var probe = new Wire(new Port(type.id, box.outputPinId(0)), InputTutorials.IN);
        var nodes = List.of(new Node("vector", VEC3_CONST.id, 0), new Node(type.id, type.id, 1),
            new Node(InputTutorials.PROBE.key(), DEBUG_PROBE.id, 2));
        return new NodeTutorial(type.id, nodes, List.of(), List.of(line(type, "intro"), line(type, "predict")),
            List.of(new Demo(send, line(type, "vector")), new Demo(probe, line(type, "probe"))),
            line(type, "result"), practice(type), List.of(
                new Scene(List.of(), "", HINT, LINE + "encapsulation.task"),
                new Scene(List.of(send), "L = 5", HINT, LINE + "encapsulation.need_probe"),
                new Scene(List.of(probe), "L = 0", HINT, LINE + "encapsulation.need_vector"),
                new Scene(List.of(send, probe), "|(3, 4, 0)| = 5", CORRECT, LINE + "encapsulation.correct")));
    }

    // 两段平稳的探针样本均为预设值。 / Both steady probe traces use scripted samples.
    static void mirrorProbe(GraphNode probe, TutorialLesson lesson) {
        boolean connected = lesson.source(InputTutorials.IN) != null;
        probe.probeCount = probe.probeHead = connected ? 5 : 0;
        boolean vector = lesson.source(BOX.demo().getFirst().wire().to()) != null;
        Arrays.fill(probe.probeHistory, 0, probe.probeCount, vector ? 5 : 0);
    }

    private static NodeTutorial input() {
        var type = ENCAP_INPUT;
        var nodes = List.of(new Node(type.id, type.id, 0), new Node("pass", ENCAP_OUTPUT.id, 1),
            new Node("length", VEC3_LENGTH.id, 1), new Node("lengthOut", ENCAP_OUTPUT.id, 2));
        var direct = new Wire(type.id, PORT, "pass", PORT);
        var vector = new Wire(type.id, PORT, "length", "vec3:0");
        var length = new Wire("length", "float:0", "lengthOut", PORT);
        return new NodeTutorial(type.id, nodes, List.of(), List.of(line(type, "intro"), line(type, "predict")),
            List.of(new Demo(direct, line(type, "direct")), new Demo(vector, line(type, "vector")),
                new Demo(length, line(type, "length"))), line(type, "result"), practice(type), List.of(
                inputScene("grey", "task"),
                inputScene("float", "need_vector", direct),
                inputScene("vector", "need_direct", vector),
                inputScene("length", "need_input", length),
                inputScene("vector", "need_length", direct, vector),
                inputScene("floats", "need_vector", direct, length),
                inputScene("both", "need_direct", vector, length),
                inputScene("both", "correct", direct, vector, length)));
    }

    private static Scene inputScene(String reading, String reaction, Wire... wires) {
        return new Scene(List.of(wires), TutorialUi.PREFIX + "encap_input.read." + reading,
            wires.length == 3 ? CORRECT : HINT, LINE + "encap_input." + reaction);
    }

    private static NodeTutorial output() {
        var type = ENCAP_OUTPUT;
        var nodes = List.of(Node.constant("three", 0, 3), Node.constant("five", 0, 5),
            new Node("music", MUSIC.id, 0), new Node(type.id, type.id, 1));
        var three = new Wire("three", "float:0", type.id, PORT);
        var five = new Wire("five", "float:0", type.id, PORT);
        var audio = new Wire("music", "audio:0", type.id, PORT);
        return new NodeTutorial(type.id, nodes, List.of(three), List.of(line(type, "intro"), line(type, "predict")),
            List.of(new Demo(five, line(type, "number")), new Demo(audio, line(type, "audio"))),
            line(type, "result"), practice(type), List.of(
                new Scene(List.of(), TutorialUi.PREFIX + "encap_output.grey", HINT, LINE + "encap_output.empty"),
                new Scene(List.of(three), "S = 3", HINT, LINE + "encap_output.three"),
                new Scene(List.of(five), "S = 5", HINT, LINE + "encap_output.five"),
                new Scene(List.of(audio), TutorialUi.PREFIX + "encap_output.sound", CORRECT, LINE + "encap_output.correct")));
    }
}
