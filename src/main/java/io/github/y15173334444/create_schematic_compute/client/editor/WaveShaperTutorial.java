package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.*;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;

import java.util.List;

import static io.github.y15173334444.create_schematic_compute.graph.NodeType.WSHAPE;

/** 曲线练习只改临时节点。正负数是整形前后的一对采样示例，输出口仍传递音频。
 *  Edit only a temporary curve. The signed numbers illustrate sample values. The output carries audio. */
final class WaveShaperTutorial {
    static final float MID = .5f, START = 1f, GOAL = 1.5f;
    static final String LINE = TutorialUi.PREFIX + "line.wshape.";
    static final Node TARGET = new Node(WSHAPE.id, WSHAPE.id, 1);
    static final TutorialLesson.Setup SETUP = new TutorialLesson.Setup(
        List.of(line("open"), line("add"), line("drag"), line("panel_result")),
        line("panel_invite"), line("add_task"), line("panel_success"));
    static final Line DRAG = line("drag_task"), RESET = line("reset");
    static final NodeTutorial COURSE = course();

    private WaveShaperTutorial() {}

    private static Line line(String key) {
        return new Line(LINE + key, TutorialUi.PREFIX + "wshape." + key);
    }

    private static NodeTutorial course() {
        var audio = new Wire(TutorialGraphs.SOUND, new Port(TARGET.key(), "audio:0"));
        return new NodeTutorial(TARGET.key(), List.of(TutorialGraphs.AUDIO_BUS, Node.constant("half", 0, .5f), TARGET),
            List.of(), List.of(line("intro"), line("predict")), List.of(new Demo(audio, line("wire"))),
            line("result"), new Practice(line("invite"), line("task"), LINE + "invalid", LINE + "occupied"),
            List.of(new Scene(List.of(audio), "±0.5 → ±1.5", Feedback.CORRECT, LINE + "correct")));
    }

    static void setPoint(GraphNode node, float height) {
        if (node.curveX.length == 2) {
            node.curveX = GraphChartEditor.insertFloat(node.curveX, 1, MID);
            node.curveY = GraphChartEditor.insertFloat(node.curveY, 1, height);
        } else {
            node.curveX[1] = MID;
            node.curveY[1] = height;
        }
    }
}
