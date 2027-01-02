package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.*;
import io.github.y15173334444.create_schematic_compute.graph.DebugSignals;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;

import static io.github.y15173334444.create_schematic_compute.graph.NodeType.*;

/** 用信号探针观察五拍读数。每路数值输出各有一段预设波形，接错也能查看。
 *  Probe lessons display five samples. Each numeric output has a scripted trace, including retry paths. */
final class InputTutorials {
    static final Node PROBE = new Node("probe", DEBUG_PROBE.id, 1);
    static final Port IN = new Port(PROBE.key(), "float:0");
    static final Port MUSIC_AUDIO = new Port(MUSIC.id, "audio:0");
    private static final Node GENERATOR = new Node("generator", DEBUG_SIGNAL_GEN.id, 0);
    private static final Node CONSTANT = Node.constant("constant", 0, 2);
    private static final Port PROBE_TARGET = new Port(DEBUG_PROBE.id, "float:0");
    private static final String LINE = TutorialUi.PREFIX + "line.";
    private static final Map<NodeType, InputTutorials> LESSONS = new EnumMap<>(NodeType.class);

    static {
        register(REDSTONE_IN, 0, new Trace("", 0, 4, 8, 15, 0));
        register(KEYBOARD, 0, new Trace("F", 0, 1, 1, 0, 0));
        // 两次同向增量后输入归零，绝对位置保持。 / Two deltas followed by zero input leave the stick in place.
        register(MOUSE_JOYSTICK, 0, new Trace("X", 0, .25f, .5f, .5f, .5f),
            new Trace("Y", 0, -.125f, -.25f, -.25f, -.25f));
        var pitchDelta = new Trace("pitch", 0, -10, -10, -10, -10);
        var yawDelta = new Trace("yaw", 0, 20, 20, 20, 20);
        register(VIEW_ANGLE, 1, pitchDelta, yawDelta);
        register(MOUSE_BUTTON, 1, new Trace("L", 0, 0, 0, 0, 0), new Trace("R", 0, 0, 1, 1, 1));
        register(GAMEPAD_JOYSTICK, 3, new Trace("LX", 0, .25f, .25f, .25f, .25f),
            new Trace("LY", 0, .5f, .5f, .5f, .5f), new Trace("RX", 0, -.25f, -.25f, -.25f, -.25f),
            new Trace("RY", 0, -.75f, -.75f, -.75f, -.75f));
        register(GAMEPAD_BUTTON, 0, new Trace("RB", 0, 1, 1, 0, 0));
        register(GAMEPAD_TRIGGER, 1, new Trace("LT", 0, 0, 0, 0, 0), new Trace("RT", 0, .25f, .5f, .75f, .75f));

        registerViews(pitchDelta, yawDelta);
        registerSensorAngles();
        registerMotion();
        registerSplit();
        registerTargetOutput();
        registerDebugSignals();
        registerKineticReadings();
        registerMusic();
        register(VEC3_SPLIT, 1, new Trace("X", 3, 3, 3, 3, 3),
            new Trace("Y", 4, 4, 4, 4, 4), new Trace("Z", 12, 12, 12, 12, 12));
    }

    private static void registerViews(Trace pitchDelta, Trace yawDelta) {
        // 与视角差课共用水平座椅的转头样本。两节点偏航与俯仰的引脚顺序相反。
        // Share the same level seat and turn with View Angle. The two pin orders are reversed.
        var worldYaw = new Trace("yaw", 0, -170, -170, -170, -170);
        var worldPitch = new Trace("pitch", 0, -10, -10, -10, -10);
        var view = register(WORLD_VIEW, 0, worldYaw, worldPitch);
        view.compare(0, "yaw", 1, yawDelta.row("relative"), worldYaw.row("world"));
        view.compare(1, "pitch", 1, pitchDelta.row("relative"), worldPitch.row("world"));
    }

    private static void registerSensorAngles() {
        // 同一个传感器先转向、再抬头、最后侧倾。两课读到同一条俯仰曲线。
        // A single sensor turns, tilts up, then banks. Both lessons share its elevation trace.
        var yaw = new Trace("yaw", 0, 90, 90, 90, 90);
        var pitch = new Trace("pitch", 0, 0, 15, 15, 15);
        var roll = new Trace("roll", 0, 0, 0, 20, 20);
        var attitude = register(ATTITUDE, 1, pitch, roll);
        var forward = register(FORWARD, 0, yaw, pitch);
        var orientation = new Row[]{yaw.row("yaw"), pitch.row("pitch"), roll.row("roll")};
        attitude.compare(0, "sensor", 1, orientation);
        attitude.compare(1, "sensor", 2, orientation);
        forward.compare(0, "sensor", 0, orientation);
        forward.compare(1, "sensor", 1, orientation);
    }

    private static void registerMotion() {
        // 加速度取宿主原始速度的差分。速度节点单独翻倍。这里只声明读数，不在客户端求值。
        // Acceleration uses raw velocity differences. Only Velocity doubles its samples. No evaluation here.
        var raw = new Trace[]{new Trace("X", 0, .5f, .5f, .25f, .25f),
            new Trace("Y", 0, 0, .25f, .25f, 0), new Trace("Z", 0, -.25f, -.25f, -.25f, -.25f)};
        var accel = new Trace[]{new Trace("X", 0, 10, 0, -5, 0),
            new Trace("Y", 0, 0, 5, 0, -5), new Trace("Z", 0, -5, 0, 0, 0)};
        var speed = new Trace[]{new Trace("X", 0, 1, 1, .5f, .5f),
            new Trace("Y", 0, 0, .5f, .5f, 0), new Trace("Z", 0, -.5f, -.5f, -.5f, -.5f)};
        var acceleration = register(ACCELERATION, 0, accel);
        var velocity = register(VELOCITY, 0, speed);
        for (int i = 0; i < raw.length; i++) {
            var motion = new Row[]{raw[i].row("raw"), speed[i].row("velocity"), accel[i].row("acceleration")};
            acceleration.compare(i, raw[i].label, 2, motion);
            velocity.compare(i, raw[i].label, 1, motion);
        }
    }

    private static void registerSplit() {
        var input = new Trace("in", 3, 3, 0, -3, -3);
        var positive = new Trace("+out", 3, 3, 0, 0, 0);
        var negative = new Trace("-out", 0, 0, 0, 3, 3);
        var split = register(SPLIT, 1, positive, negative);
        var rows = new Row[]{input.row("input"), positive.row("positive"), negative.row("negative")};
        split.compare(0, "tick", 1, rows);
        split.compare(1, "tick", 2, rows);
    }

    private static void registerTargetOutput() {
        // 扫描中心在 (0.5, 64.5, 0.5)。第 3 拍无目标，第 5 拍结构移到中心，两次距离都为 0。
        // Scan center (0.5, 64.5, 0.5). No assignment on tick 3 and a structure at the center on tick 5 both give zero distance.
        var x = new Trace("X", 3.5f, 3.5f, 0, .5f, .5f);
        var y = new Trace("Y", 64.5f, 64.5f, 0, 66.5f, 64.5f);
        var z = new Trace("Z", 4.5f, .5f, 0, .5f, .5f);
        var id = new Trace("ID", 27, 27, 0, -8, -8);
        var distance = new Trace("d", 5, 3, 0, 2, 0);
        var radar = register(TARGET_OUT, 4, x, y, z, id, distance);
        var rows = new Row[]{x.row("x"), y.row("y"), z.row("z"), id.row("id"), distance.row("distance")};
        for (int pin = 0; pin < rows.length; pin++) radar.compare(pin, "tick", pin, rows);
    }

    private static void registerDebugSignals() {
        // 每拍先前进四分之一周期。两种接线的末值都是 2，只有三角波在第 3 拍为负。
        // Advance a quarter cycle before sampling. Both traces end at 2, only the wave dips below zero.
        var phase = new Trace("x", .25f, .5f, .75f, 0, .25f);
        var curve = new Trace("f(x)", 1, 0, -1, 0, 1);
        var wave = new Trace("y", 2, 0, -2, 0, 2);
        var steady = new Trace("y", 2, 2, 2, 2, 2);
        var generator = register(DEBUG_SIGNAL_GEN, 0, wave);
        generator.compare(0, "tick", 2, phase.row("x"), curve.row("curve"), wave.row("output"));
        var probe = register(DEBUG_PROBE, 0, wave, steady);
        var rows = new Row[]{wave.row("wave"), steady.row("constant")};
        for (int i = 0; i < rows.length; i++) probe.compare(i, "tick", i, rows);
    }

    private static void registerKineticReadings() {
        // 同一组宿主采样。第 1 拍无网络，第 3 拍满载仍转，第 4 拍过载停转，第 5 拍恢复后反转。
        // Shared host samples. Offline at tick 1, turning at capacity on 3, stalled on 4, reversed on 5.
        var capacity = new Trace("SU", 0, 256, 256, 256, 256);
        var ratio = new Trace("", 0, .25f, 1, 1.25f, .5f);
        var used = new Trace("SU", 0, 64, 256, 320, 128);
        var unused = new Trace("", 0, .75f, 0, 0, .5f);
        var left = new Trace("SU", 0, 192, 0, 0, 128);
        var rpm = new Trace("RPM", 0, 64, 64, 0, -64);

        // 容量只提供对照，后四行才对应应力引脚。 / Capacity is context. Only the last four rows are pins.
        var stress = register(STRESS, 3, ratio, used, unused, left);
        var load = ratio.row("ratio");
        var rows = new Row[]{capacity.row("capacity"), load, used.row("used"),
            unused.row("unused"), left.row("left")};
        for (int pin = 0; pin < rows.length - 1; pin++) stress.compare(pin, "tick", pin + 1, rows);
        register(RPM, 0, rpm).compare(0, "tick", 1, load, rpm.row("rpm"));
    }

    private static void registerMusic() {
        // 非循环，曲长 3 刻，每秒 20 个 NBS 刻。第 2 拍暂停保留位置，第 4 拍自然结束。
        // Three NBS ticks at 20 ticks/s, no loop. Pause on step 2, resume on 3 and finish on 4.
        var play = new Trace("", 1, 0, 1, 1, 1);
        var playing = new Trace("", 1, 0, 1, 0, 0);
        var head = new Trace("NBS", 1, 1, 2, 3, 3);
        var seconds = new Trace("s", .05f, .05f, .1f, .15f, .15f);
        var done = new Trace("", 0, 0, 0, 1, 0);
        var music = register(MUSIC, 3, playing, head, seconds, done);
        var rows = new Row[]{play.row("play"), playing.row("playing"), head.row("head"),
            seconds.row("seconds"), done.row("done")};
        for (int route = 0; route < rows.length - 1; route++) music.compare(route, "step", route + 1, rows);
    }

    record Row(String name, List<String> cells) {}
    record Comparison(String heading, List<Row> rows, int selected) {}

    private record Trace(String label, float... values) {
        private static String number(float value) {
            return value == (int) value ? Integer.toString((int) value) : Float.toString(value);
        }

        Row row(String name) {
            var cells = new ArrayList<String>();
            for (float value : values) cells.add(number(value));
            return new Row(name, List.copyOf(cells));
        }

        // 读数压缩连续相同值，探针保留全部采样。 / Collapse repeated values in the caption only.
        String readout(boolean degrees) {
            var text = new StringJoiner(" → ", label.isEmpty() ? "" : label + "  ", "");
            float previous = Float.NaN;
            for (float value : values) {
                if (value == previous) continue;
                String number = number(value);
                text.add(degrees ? number + "°" : number);
                previous = value;
            }
            return text.toString();
        }
    }

    private final NodeTutorial course;
    private final Map<Port, Trace> traces = new HashMap<>();
    private final Map<Port, Comparison> comparisons = new HashMap<>();

    private static InputTutorials register(NodeType type, int goal, Trace... outputs) {
        var lesson = new InputTutorials(type, goal, outputs);
        LESSONS.put(type, lesson);
        return lesson;
    }

    // 按引脚指定高亮行。两路数值即便相同（如水平座椅的俯仰），也不能按值猜来源。
    // Pick a row by pin, since a level seat can have identical world and relative pitch samples.
    private void compare(int route, String heading, int selected, Row... rows) {
        var source = course.scenes().get(route).wires().getLast().from();
        comparisons.put(source, new Comparison(heading, List.of(rows), selected));
    }

    private InputTutorials(NodeType type, int goal, Trace[] outputs) {
        var s = new ControlTutorialScript(type);
        String prefix = LINE + type.id + ".";
        Panel panel = switch (type) {
            case KEYBOARD -> s.panelWithRetry(prefix + "retry", s.adjust("key", EditPanel.K_F));
            case GAMEPAD_BUTTON -> s.panelWithRetry(prefix + "retry", s.adjust("button", GLFW.GLFW_GAMEPAD_BUTTON_RIGHT_BUMPER));
            case MOUSE_JOYSTICK -> s.panelWithRetry(prefix + "retry", s.adjust("abs", 1));
            case DEBUG_SIGNAL_GEN -> s.panel(s.adjust("speed", .25f), s.adjust("amplitude", 2));
            case DEBUG_PROBE -> s.panel(s.adjust("windowSize", 5));
            case MUSIC -> s.panelWithRetry(prefix + "retry", s.adjust("level", 1));
            default -> null;
        };
        boolean degrees = type == VIEW_ANGLE || type == WORLD_VIEW || type == ATTITUDE || type == FORWARD;
        var nodes = switch (type) {
            case SPLIT -> List.of(GENERATOR, new Node(type.id, type.id, 1), new Node(PROBE.key(), PROBE.typeId(), 2));
            case VEC3_SPLIT -> List.of(VectorTutorials.FULL, new Node(type.id, type.id, 1), new Node(PROBE.key(), PROBE.typeId(), 2));
            case DEBUG_PROBE -> List.of(GENERATOR, CONSTANT, new Node(type.id, type.id, 1));
            default -> List.of(new Node(type.id, type.id, 0), PROBE);
        };
        List<Wire> initial = switch (type) {
            case SPLIT -> List.of(new Wire(GENERATOR.key(), "float:0", type.id, "float:0"));
            case VEC3_SPLIT -> List.of(s.wire(VectorTutorials.FULL, 0));
            default -> List.of();
        };
        var scenes = new ArrayList<Scene>();
        for (int i = 0; i < outputs.length; i++) {
            // 探针课比较两个不同来源的同号输出，其他课比较同一个节点的不同引脚。
            // The probe lesson compares pin zero on two sources. Other lessons compare pins on one source.
            // 曲目第一个输出是音频，四个数值引脚的编号从 1 开始。
            // Music starts with an audio output. Its four numeric pin IDs start at 1.
            int pin = type == MUSIC ? i + 1 : i;
            var from = type == DEBUG_PROBE ? new Port(nodes.get(i).key(), "float:0") : new Port(type.id, "float:" + pin);
            traces.put(from, outputs[i]);
            var wires = new ArrayList<>(initial);
            wires.add(new Wire(from, type == DEBUG_PROBE ? PROBE_TARGET : IN));
            scenes.add(new Scene(wires, outputs[i].readout(degrees),
                i == goal ? Feedback.CORRECT : Feedback.RETRY, prefix + "pin_" + pin));
        }
        var demo = new Demo(scenes.get(goal).wires().getLast(), s.line("wire"));
        var invalid = type == SPLIT || type == VEC3_SPLIT ? prefix + "invalid" : LINE + "input.invalid";
        var practice = new Practice(s.line("invite"), s.line("task"), invalid, LINE + "input.occupied");
        course = new NodeTutorial(type.id, nodes, initial,
            List.of(s.line("intro"), s.line("predict")), List.of(demo), s.line("result"), practice, scenes, panel);
    }

    static NodeTutorial course(NodeType type) {
        var lesson = LESSONS.get(type);
        return lesson == null ? null : lesson.course;
    }

    // 局部键可与附属重复，只有原始内置脚本能使用本课声明的辅助节点。
    // Local keys can collide with addons. Only the original built-in script may use its declared helpers.
    static boolean contains(NodeTutorial course) {
        return course != null && course(NodeType.BY_ID.get(course.target())) == course;
    }

    static boolean helper(NodeTutorial course, Node spec) {
        return contains(course) && !spec.key().equals(course.target()) && course.nodes().contains(spec);
    }

    static void configure(NodeTutorial course, GraphNode node) {
        if (node.type != DEBUG_SIGNAL_GEN) return;
        if (course == course(DEBUG_SIGNAL_GEN) || course == course(DEBUG_PROBE)) {
            // 手调从默认速度和幅值起步。探针课沿用发生器课的示范终值。
            // Start practice at the default speed and amplitude. The probe uses the finished settings.
            node.curveX = new float[]{0, .25f, .75f, 1};
            node.curveY = new float[]{0, 1, -1, 0};
            if (course == course(DEBUG_PROBE)) TutorialGraphs.preset(node, course(DEBUG_SIGNAL_GEN).panel());
            return;
        }
        if (course != course(SPLIT)) return;
        // 发生器先推进再采样。第 3 拍在两平台中点，归一值为 0，前后各两拍为 ±1。
        // The generator advances before sampling. Tick 3 is midway between the +1 and -1 plateaus.
        node.params[0] = DebugSignals.SET_MANUAL;
        node.params[1] = DebugSignals.OUT_FREQ;
        node.params[2] = .125f;
        node.params[3] = 3;
        node.curveX = new float[]{0, .25f, .5f, 1};
        node.curveY = new float[]{1, 1, -1, -1};
    }

    static Port probeInput(NodeTutorial course) {
        return course == course(DEBUG_PROBE) ? PROBE_TARGET : IN;
    }

    static TutorialProbeTable table(NodeTutorial course) {
        if (!contains(course)) return null;
        var rows = LESSONS.get(NodeType.BY_ID.get(course.target())).comparisons;
        return rows.isEmpty() ? null : new TutorialProbeTable(rows);
    }

    static boolean binding(NodeType type) {
        return type == KEYBOARD || type == GAMEPAD_BUTTON;
    }

    static void mirrorProbe(GraphNode probe, TutorialLesson lesson) {
        var script = LESSONS.get(NodeType.BY_ID.get(lesson.course().target()));
        var trace = script.traces.get(lesson.source(probeInput(lesson.course())));
        probe.probeCount = trace == null ? 0 : trace.values.length;
        probe.probeHead = probe.probeCount % probe.probeHistory.length;
        if (trace != null) System.arraycopy(trace.values, 0, probe.probeHistory, 0, probe.probeCount);
    }
}
