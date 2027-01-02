package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.*;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.PinId;

import java.util.ArrayList;
import java.util.List;

/** 控制课复用演示和练习的参数目标。各课逐项给出接线和读数。
 *  Control lessons reuse each demonstrated setting as a practice goal. Wiring and readouts are scripted. */
final class ControlTutorialScript {
    private static final String LINE = TutorialUi.PREFIX + "line.";
    private final NodeType type;
    private final String id;
    private final List<Node> nodes;

    ControlTutorialScript(NodeType type, Node... constants) {
        this.type = type;
        id = type.id;
        nodes = new ArrayList<>(List.of(constants));
        nodes.add(new Node(id, id, 1));
    }

    Line line(String key) {
        String suffix = id + "." + key;
        return new Line(LINE + suffix, TutorialUi.PREFIX + suffix);
    }

    Adjustment adjust(String key, float value) {
        return new Adjustment(key, value, line("adjust_" + key));
    }

    Panel panel(Adjustment... steps) {
        return panelWithRetry(LINE + "control.retry", steps);
    }

    Panel panelWithRetry(String retry, Adjustment... steps) {
        var goals = new ArrayList<Goal>();
        for (var step : steps)
            goals.add(new Goal(step.key(), step.value(), 0, line("set_" + step.key()), retry));
        return new Panel(line("open"), List.of(steps), line("panel_result"), line("panel_invite"),
            goals, line("panel_success"));
    }

    Wire wire(Node source, int pin) {
        // 示例源和目标都是固定引脚。缩放的向量和系数分属不同类型。
        // Both endpoints have fixed pins. Scale takes a vector and a separate numeric factor.
        var output = NodeType.BY_ID.get(source.typeId()).outputType(0);
        return new Wire(source.key(), PinId.format(output, "0"), id, PinId.format(type.inputType(pin), Integer.toString(pin)));
    }

    Demo demo(Node source, int pin) {
        return new Demo(wire(source, pin), line("wire_" + pin));
    }

    // 每项对应一个输入，null 和省略的尾项均为空脚。保留接线本身，不能仅凭读数判定。
    // Each position names one input. Null and omitted trailing positions are unwired.
    Scene scene(int readout, Feedback feedback, String key, Node... sources) {
        return scene(Integer.toString(readout), feedback, key, sources);
    }

    Scene scene(String readout, Feedback feedback, String key, Node... sources) {
        var wires = new ArrayList<Wire>();
        for (int pin = 0; pin < sources.length; pin++)
            if (sources[pin] != null) wires.add(wire(sources[pin], pin));
        return new Scene(wires, readout, feedback, LINE + id + "." + key);
    }

    NodeTutorial course(Panel panel, List<Demo> demo, Scene... scenes) {
        return course(panel, demo, "control", scenes);
    }

    NodeTutorial course(Panel panel, List<Demo> demo, String hints, Scene... scenes) {
        var practice = new Practice(line("invite"), line("task"), LINE + hints + ".invalid", LINE + hints + ".occupied");
        return new NodeTutorial(id, nodes, List.of(), List.of(line("intro"), line("predict")),
            demo, line("result"), practice, List.of(scenes), panel);
    }
}
