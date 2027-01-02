package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.*;
import io.github.y15173334444.create_schematic_compute.graph.ChannelLayout;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static io.github.y15173334444.create_schematic_compute.graph.NodeType.CHANNEL;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.WSHAPE;

/** 读数是居中普通音符在各声道的权重。示例保持静音，波形整形使用默认直通曲线。
 *  Readouts show weights for one centered non-bass note. The silent example leaves Wave Shaper at identity. */
final class ChannelSplitTutorial {
    private static final String LINE = TutorialUi.PREFIX + "line.channel.";
    private static final int LAYOUT = ChannelLayout.SURROUND_5_1;
    static final Node SHAPER = new Node(WSHAPE.id, WSHAPE.id, 2);
    static final NodeTutorial COURSE = course();

    private ChannelSplitTutorial() {}

    private static Wire route(String channel) {
        return new Wire(CHANNEL.id, "audio:" + channel, SHAPER.key(), "audio:0");
    }

    private static NodeTutorial course() {
        var script = new ControlTutorialScript(CHANNEL);
        var input = new Wire(TutorialGraphs.SOUND, new Port(CHANNEL.id, "audio:0"));
        var scenes = new ArrayList<Scene>();
        for (String channel : ChannelLayout.pins(LAYOUT)) {
            boolean center = channel.equals("c");
            String weight = channel.toUpperCase(Locale.ROOT) + (center ? " = 1" : " = 0");
            scenes.add(new Scene(List.of(input, route(channel)), weight, center ? Feedback.CORRECT : Feedback.RETRY,
                LINE + channel));
        }
        return new NodeTutorial(CHANNEL.id,
            List.of(TutorialGraphs.AUDIO_BUS, new Node(CHANNEL.id, CHANNEL.id, 1), SHAPER),
            List.of(input), List.of(script.line("intro"), script.line("predict")),
            List.of(new Demo(route("c"), script.line("wire"))), script.line("result"),
            new Practice(script.line("invite"), script.line("task"), LINE + "invalid", LINE + "occupied"),
            scenes, script.panelWithRetry(LINE + "retry", script.adjust("layout", LAYOUT)));
    }

    static String retry(int layout) {
        return LINE + switch (layout) {
            case ChannelLayout.MIX -> "mix";
            case ChannelLayout.QUAD -> "quad";
            case ChannelLayout.SURROUND_7_1 -> "wide";
            default -> "retry";
        };
    }
}
