package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.*;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;

import java.util.ArrayList;
import java.util.List;

import static io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Feedback.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.*;

/** 显示器课程。手调图用固定输入展示效果，接线图只读取脚本中的常量。
 *  Monitor lessons. Show sample inputs during manual editing, then use only the scripted constants. */
final class DisplayTutorials {
    static final String TEXT_SAMPLE = "RPM";
    static final int GOLD = 0xFFFFCC55;
    private static final String LINE = TutorialUi.PREFIX + "line.";
    private static final NodeTutorial LABEL = text();
    private static final NodeTutorial VALUE = data();
    private static final NodeTutorial ARROW = image();
    private static final NodeTutorial BATTERY = sequence();
    private static final NodeTutorial LADDER = ladder();

    private DisplayTutorials() {}

    static NodeTutorial course(NodeType type) {
        if (type == null) return null;
        return switch (type) {
            case TEXT -> LABEL;
            case DATA -> VALUE;
            case IMAGE -> ARROW;
            case IMAGE_SEQUENCE -> BATTERY;
            case HUD_PITCH_LADDER -> LADDER;
            default -> null;
        };
    }

    static boolean contains(NodeTutorial course) {
        return course != null && course(NodeType.BY_ID.get(course.target())) == course;
    }

    static boolean singleWire(NodeTutorial course) {
        return course == ARROW || course == BATTERY;
    }

    // 文本和色块没有数值参数。单独描述练习，不为它们虚构参数槽或引脚。
    // Text and color have no numeric parameters. Keep their exercises separate from slots and pins.
    static boolean hasFields(NodeTutorial course) {
        return course == LABEL || course == VALUE;
    }

    static TutorialLesson.Setup setup(NodeTutorial course) {
        if (!hasFields(course)) return null;
        var s = new ControlTutorialScript(course == LABEL ? TEXT : DATA);
        return new TutorialLesson.Setup(List.of(s.line("open"), s.line("edit"), s.line("panel_result")),
            s.line("panel_invite"), s.line("set"), s.line("panel_success"));
    }

    private static NodeTutorial text() {
        var s = new ControlTutorialScript(TEXT);
        return new NodeTutorial(TEXT.id, List.of(new Node(TEXT.id, TEXT.id, 0)), List.of(),
            List.of(s.line("intro")), List.of(), s.line("result"), null, List.of());
    }

    private static NodeTutorial data() {
        var speed = Node.constant("speed", 0, 12.34f);
        var reverse = Node.constant("reverse", 0, -4.56f);
        var s = new ControlTutorialScript(DATA, speed, reverse);
        return s.course(null, List.of(s.demo(speed, 0)),
            s.scene("12.34 → 12.3", CORRECT, "pass", speed),
            s.scene("-4.56 → -4.6", RETRY, "reverse", reverse));
    }

    private static NodeTutorial image() {
        var ten = Node.constant("ten", 0, 10);
        var s = new ControlTutorialScript(IMAGE, ten);
        var panel = s.panelWithRetry(LINE + "image.retry", s.adjust("moveScaleX", .02f), s.adjust("invertX", 1));
        return s.course(panel, List.of(s.demo(ten, 0)),
            s.scene("X = -20%", CORRECT, "pass", ten),
            s.scene("Y = +10%", RETRY, "vertical", null, ten),
            s.scene("10°", RETRY, "rotation", null, null, ten));
    }

    private static NodeTutorial sequence() {
        var round = Node.constant("round", 0, 1.6f);
        var high = Node.constant("high", 0, 9);
        var middle = Node.constant("middle", 0, 1.4f);
        var s = new ControlTutorialScript(IMAGE_SEQUENCE, round, high, middle);
        var scenes = new ArrayList<Scene>();
        scenes.add(s.scene("1.6 → 2", CORRECT, "pass", null, null, round));
        scenes.add(s.scene("9 → 2", ALTERNATE, "clamp", null, null, high));
        scenes.add(s.scene("1.4 → 1", RETRY, "middle", null, null, middle));
        for (var source : List.of(round, high, middle)) {
            scenes.add(s.scene("X", RETRY, "position", source));
            scenes.add(s.scene("Y", RETRY, "position", null, source));
            scenes.add(s.scene("0", RETRY, "rotate", null, null, null, source));
        }
        return s.course(null, List.of(s.demo(round, 2)), scenes.toArray(Scene[]::new));
    }

    private static NodeTutorial ladder() {
        var pitch = Node.constant("pitch", 0, 10);
        var roll = Node.constant("roll", 0, 25);
        var s = new ControlTutorialScript(HUD_PITCH_LADDER, pitch, roll);
        var panel = s.panelWithRetry(LINE + "hud_pitch_ladder.retry",
            s.adjust("range", 80), s.adjust("interval", 10));
        return s.course(panel, List.of(s.demo(pitch, 0), s.demo(roll, 1)),
            s.scene("10° / 0°", HINT, "pitch", pitch),
            s.scene("0° / 25°", HINT, "roll", null, roll),
            s.scene("25° / 0°", RETRY, "pitch_wrong", roll),
            s.scene("0° / 10°", RETRY, "roll_wrong", null, pitch),
            s.scene("25° / 10°", RETRY, "swapped", roll, pitch),
            s.scene("10° / 10°", RETRY, "roll_wrong", pitch, pitch),
            s.scene("25° / 25°", RETRY, "pitch_wrong", roll, roll),
            s.scene("10° / 25°", CORRECT, "pass", pitch, roll));
    }

    static boolean running(TutorialLesson lesson) {
        return lesson.course() != LABEL && lesson.phase() != TutorialLesson.Phase.INTRO;
    }

    // 手调时预演接线终值。预览只按稳定引脚复制常量，不读取宿主快照，也不运行求值器。
    // Preview the completed example during editing. Copy constants by stable pin without accessing a host or evaluator.
    static float[] inputs(TutorialLesson lesson, GraphNode target) {
        var course = lesson.course();
        float[] inputs = new float[target.functionalInputs()];
        for (int i = 0; i < inputs.length; i++) {
            var to = new Port(course.target(), target.inputPinId(i));
            var from = lesson.source(to);
            if (lesson.showingPanel()) {
                for (var demo : course.demo())
                    if (demo.wire().to().equals(to)) from = demo.wire().from();
            }
            if (from == null) continue;
            for (var spec : course.nodes()) {
                if (spec.key().equals(from.node()) && spec.typeId().equals(CONST.id)) inputs[i] = spec.value();
            }
        }
        return inputs;
    }
}
