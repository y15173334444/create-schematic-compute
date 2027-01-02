package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.*;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Feedback.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.*;

/** 用真实循环节点提供脉冲。输入、输出按拍预先编排，求值器只在测试中运行。
 *  Use a real Loop as the pulse source. Only tests run the evaluator against the sampled rows. */
final class TimingTutorials {
    static final Node HIGH = Node.constant("high", 0, 1);
    static final Node CLOCK = new Node("clock", LOOP.id, 1);
    static final List<Integer> STEADY = samples("11111111");
    private static final List<Integer> LOW = samples("00000000");
    // 第 3 拍的清零脉冲落在两次采样之间。 / The reset pulse on tick 3 falls between samples.
    private record Clock(int count, int interval, List<Integer> ticks) {}
    private static final Clock PAIR = new Clock(2, 2, samples("01010000"));
    private static final Clock RESET = new Clock(1, 3, samples("00100000"));
    private static final Wire START = new Wire(HIGH.key(), "float:0", CLOCK.key(), "float:0");
    private static final String LINE = TutorialUi.PREFIX + "line.timing.";
    private static final Map<NodeType, TimingTutorials> LESSONS = new EnumMap<>(NodeType.class);

    static {
        for (var type : List.of(DELAY, LATCH, T_FLIPFLOP, PULSE_EXTEND, LOOP, FUSE, ACCUMULATOR, INTEGRATOR,
                MOVE, ROTATE, WAIT))
            LESSONS.put(type, new TimingTutorials(type));
    }

    private final ControlTutorialScript script;
    private final Clock clock;
    private final Map<Scene, TutorialTiming.Trace> traces = new HashMap<>();
    private final NodeTutorial course;

    static NodeTutorial course(NodeType type) { return LESSONS.get(type).course; }

    static void configureClock(GraphNode node, NodeType type) {
        var clock = LESSONS.get(type).clock;
        node.params[0] = clock.count;
        node.params[1] = clock.interval;
    }

    static List<Integer> pulses(NodeType type) { return LESSONS.get(type).clock.ticks; }

    // 只按内置脚本身份授权上游循环，附属或同名测试脚本不会被当作时序课程。
    // Only the built-in instance gets a clock. An addon or fixture can reuse its keys safely.
    private static TimingTutorials lookup(NodeTutorial course) {
        var lesson = LESSONS.get(NodeType.BY_ID.get(course.target()));
        return lesson != null && lesson.course == course ? lesson : null;
    }

    static boolean contains(NodeTutorial course) { return lookup(course) != null; }

    static TutorialTiming playback(NodeTutorial course) {
        var lesson = lookup(course);
        return lesson == null ? null : new TutorialTiming(lesson.traces);
    }

    private TimingTutorials(NodeType type) {
        script = new ControlTutorialScript(type);
        clock = type == INTEGRATOR ? RESET : PAIR;
        Panel panel = switch (type) {
            case DELAY, PULSE_EXTEND, WAIT -> script.panel(script.adjust("ticks", 3));
            case MOVE -> script.panel(script.adjust("meters", 1));
            case ROTATE -> script.panelWithRetry(script.line("retry").dialogue(),
                script.adjust("degrees", 90), script.adjust("rev", 1));
            case LATCH, T_FLIPFLOP -> script.panel(script.adjust("current", 1));
            case LOOP -> script.panel(script.adjust("count", 2), script.adjust("interval", 3));
            case FUSE -> script.panel(script.adjust("cooldown", 3));
            case ACCUMULATOR -> script.panel(script.adjust("step", 2));
            case INTEGRATOR -> script.panel(script.adjust("step", 2), script.adjust("interval", 2),
                script.adjust("limit", 3));
            default -> throw new IllegalArgumentException(type.id);
        };
        var demo = switch (type) {
            case LATCH, ACCUMULATOR -> List.of(script.demo(HIGH, 1), script.demo(CLOCK, 0));
            case INTEGRATOR -> List.of(script.demo(HIGH, 0), script.demo(CLOCK, 2));
            default -> List.of(script.demo(type == FUSE ? HIGH : CLOCK, 0));
        };
        var scenes = new ArrayList<Scene>();
        scenes.add(new Scene(List.of(START), "", HINT, script.line("task").dialogue()));
        switch (type) {
            case LATCH -> {
                // 初态为置位。只接 R 的两条路径可观察复位和保持，两端同高由 S 决定。
                // Start set. R alone demonstrates reset and hold. Simultaneous highs give S priority.
                scenes.add(scene(HINT, "need_reset", "11111111", CLOCK, null));
                scenes.add(scene(RETRY, "held_set", "11111111", HIGH, null));
                scenes.add(scene(HINT, "need_set", "00000000", null, HIGH));
                scenes.add(scene(RETRY, "held_reset", "10000000", null, CLOCK));
                scenes.add(scene(CORRECT, "correct", "01010000", CLOCK, HIGH));
                scenes.add(scene(RETRY, "swapped", "11111111", HIGH, CLOCK));
                scenes.add(scene(RETRY, "both_high", "11111111", HIGH, HIGH));
                scenes.add(scene(RETRY, "both_clock", "11111111", CLOCK, CLOCK));
            }
            case ACCUMULATOR -> {
                // 首拍常高也是上升沿，持续高只计一次。 / A steady high counts just once, on tick 1.
                scenes.add(scene(HINT, "need_plus", List.of(-2, -2, -2, -2, -2, -2, -2, -2), null, HIGH));
                scenes.add(scene(HINT, "need_minus", "02244444", CLOCK, null));
                scenes.add(scene(RETRY, "held_plus", "22222222", HIGH, null));
                scenes.add(scene(RETRY, "subtract_twice", List.of(0, -2, -2, -4, -4, -4, -4, -4), null, CLOCK));
                scenes.add(scene(RETRY, "same", LOW, HIGH, HIGH));
                scenes.add(scene(RETRY, "same", LOW, CLOCK, CLOCK));
                scenes.add(scene(RETRY, "swapped", List.of(2, 0, 0, -2, -2, -2, -2, -2), HIGH, CLOCK));
                scenes.add(scene(CORRECT, "correct", List.of(-2, 0, 0, 2, 2, 2, 2, 2), CLOCK, HIGH));
            }
            case INTEGRATOR -> integrator(scenes);
            // 左侧常量恒为 1，中间循环的时钟在第 2、4 拍为 1。每种接法均从新图起算。
            // The left source stays high. The middle clock fires on ticks 2 and 4. Start each route fresh.
            // 空队起步。移动耗两拍，转动与等待各三拍。完成信号在下一次求值出现。
            // Start empty. Move takes two ticks, Rotate and Wait take three. Done appears one evaluation later.
            case MOVE -> pair(scenes, "00010100", "00100000");
            case ROTATE, WAIT -> pair(scenes, "00001001", "00010000");
            case DELAY -> pair(scenes, "00001010", "01111111");
            case T_FLIPFLOP -> pair(scenes, "10011111", "11111111");
            case PULSE_EXTEND -> pair(scenes, "01111100", "11111111");
            case LOOP -> pair(scenes, "00010010", "00100100");
            case FUSE -> {
                scenes.add(scene(CORRECT, "correct", "11001100", HIGH));
                scenes.add(scene(RETRY, "blocked", "01100000", CLOCK));
            }
            default -> throw new IllegalArgumentException(type.id);
        }
        course = new NodeTutorial(type.id, List.of(HIGH, CLOCK, new Node(type.id, type.id, 2)), List.of(START),
            List.of(script.line("intro"), script.line("predict")), demo, script.line("result"),
            new Practice(script.line("invite"), script.line("task"), LINE + "invalid", LINE + "occupied"),
            scenes, panel);
    }

    private void integrator(List<Scene> scenes) {
        // +、−、清零各可悬空、接 1 或接时钟。清零常高的九种接法都保持零。
        // Each input may be open, high or clocked. A held reset keeps all nine routes at zero.
        Node[] sources = {null, HIGH, CLOCK};
        for (var plus : sources) for (var minus : sources)
            scenes.add(scene(RETRY, "held_clear", LOW, plus, minus, HIGH));
        for (var clear : new Node[]{null, CLOCK}) {
            scenes.add(scene(RETRY, "floor", LOW, null, HIGH, clear));
            scenes.add(scene(RETRY, "minus_only", LOW, null, CLOCK, clear));
            scenes.add(scene(RETRY, "both_high", LOW, HIGH, HIGH, clear));
            scenes.add(scene(RETRY, "missed_plus", LOW, CLOCK, null, clear));
            scenes.add(scene(RETRY, "reverse", LOW, CLOCK, HIGH, clear));
            scenes.add(scene(RETRY, "both_clock", LOW, CLOCK, CLOCK, clear));
        }
        scenes.add(scene(HINT, "need_clear", "02233333", HIGH, null, null));
        scenes.add(scene(HINT, "need_plus", LOW, null, null, CLOCK));
        scenes.add(scene(RETRY, "missed_minus", "02233333", HIGH, CLOCK, null));
        // 多接一条线仍会得到同样的读数，按目标接线判定。 / An extra wire can give the same readings.
        scenes.add(scene(RETRY, "extra", "02002233", HIGH, CLOCK, CLOCK));
        scenes.add(scene(CORRECT, "correct", "02002233", HIGH, null, CLOCK));
    }

    private void pair(List<Scene> scenes, String pulses, String steady) {
        scenes.add(scene(CORRECT, "correct", pulses, CLOCK));
        scenes.add(scene(RETRY, "steady", steady, HIGH));
    }

    private Scene scene(Feedback feedback, String key, String output, Node... sources) {
        return scene(feedback, key, samples(output), sources);
    }

    private Scene scene(Feedback feedback, String key, List<Integer> output, Node... sources) {
        var wires = new ArrayList<Wire>();
        wires.add(START);
        var rows = new ArrayList<List<Integer>>();
        for (int i = 0; i < sources.length; i++) {
            var source = sources[i];
            if (source != null) wires.add(script.wire(source, i));
            rows.add(source == CLOCK ? clock.ticks : source == HIGH ? STEADY : LOW);
        }
        rows.add(output);
        var scene = new Scene(wires, "", feedback, script.line(key).dialogue());
        traces.put(scene, new TutorialTiming.Trace(rows));
        return scene;
    }

    private static List<Integer> samples(String ticks) {
        return ticks.chars().map(c -> c - '0').boxed().toList();
    }
}
