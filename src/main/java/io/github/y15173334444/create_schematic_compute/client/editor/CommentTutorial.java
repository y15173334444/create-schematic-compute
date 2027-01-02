package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Line;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Node;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;

import java.util.List;

/** 注释没有引脚。写字和拉伸都在同一张临时便签上完成。
 *  Comments have no pins. Write and resize on the same temporary note. */
final class CommentTutorial {
    static final int WIDTH = 224, HEIGHT = 144;
    static final Node TARGET = new Node(NodeType.COMMENT.id, NodeType.COMMENT.id, 0);
    static final TutorialLesson.Setup SETUP = new TutorialLesson.Setup(
        List.of(line("open"), line("edit"), line("newline"), line("grow"), line("ready")),
        line("invite"), line("write"), line("success"));
    static final Line START = line("start"), SHORT = line("short");
    static final Line RESIZE = line("resize"), RETRY_SIZE = line("retry_size");
    static final NodeTutorial COURSE = new NodeTutorial(TARGET.key(), List.of(TARGET), List.of(),
        List.of(line("move"), line("colors")), List.of(), line("wrap"), null, List.of());

    private CommentTutorial() {}

    private static Line line(String key) {
        return new Line(TutorialUi.PREFIX + "line.comment." + key, TutorialUi.PREFIX + "comment." + key);
    }

    static String sample() {
        return TutorialUi.text("comment.heading") + "\n256 RPM";
    }
}
