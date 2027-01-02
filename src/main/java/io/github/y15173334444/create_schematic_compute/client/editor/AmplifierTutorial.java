package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.*;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.PinType;

import java.util.List;

import static io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Feedback.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.*;

/** 功放课在本地示例频道上展示音频路径。算式只说明一个音符的力度，不播放声音。
 *  The amplifier lesson uses a local band. Each equation illustrates one note's level without playback. */
final class AmplifierTutorial {
    private static final String LINE = TutorialUi.PREFIX + "line.amp.";
    private static final Node BUS = new Node(BUS_IN.id, BUS_IN.id, 0);
    static final Port AUDIO = new Port(AMP.id, "audio:0");
    static final Port GAIN = new Port(AMP.id, "float:1");
    static final NodeTutorial COURSE = course();

    private AmplifierTutorial() {}

    private static NodeTutorial course() {
        var s = new ControlTutorialScript(AMP);
        var two = Node.constant("two", 0, 2);
        var six = Node.constant("six", 0, 6);
        var audio = new Wire(new Port(BUS.key(), "audio:sound"), AUDIO);
        var gain = s.wire(two, 1);
        var high = s.wire(six, 1);
        var practice = new Practice(s.line("invite"), s.line("task"), LINE + "invalid", LINE + "occupied");
        // 示例输入力度 0.5 经曲线变为 0.25。上游增益为 1，接线只覆盖本级倍率。
        // The curve maps 0.5 to 0.25. Upstream gain is 1. Wiring overrides this stage's multiplier.
        var scenes = List.of(
            new Scene(List.of(audio), "0.25 × 0.5 = 0.125", HINT, LINE + "manual"),
            new Scene(List.of(audio, high), "0.25 × 4 = 1", RETRY, LINE + "limit"),
            new Scene(List.of(high), "", HINT, LINE + "missing"),
            new Scene(List.of(audio, gain), "0.25 × 2 = 0.5", CORRECT, LINE + "correct"));
        return new NodeTutorial(AMP.id, List.of(BUS, two, six, new Node(AMP.id, AMP.id, 1)), List.of(),
            List.of(s.line("intro"), s.line("predict")),
            List.of(new Demo(audio, s.line("wire_audio")), new Demo(gain, s.line("wire_gain"))),
            s.line("result"), practice, scenes, s.panelWithRetry(LINE + "retry", s.adjust("gain", .5f)));
    }

    static boolean helper(NodeTutorial course, Node spec) {
        return course == COURSE && BUS.equals(spec);
    }

    static void configure(GraphNode node) {
        if (node.type == BUS_IN) {
            node.signalName = "drive";
            node.signalBands.add("sound");
            node.bandTypes.add(PinType.AUDIO);
        } else if (node.type == AMP) {
            node.curveX = new float[]{0, .5f, 1};
            node.curveY = new float[]{0, .25f, 1};
        }
    }
}
