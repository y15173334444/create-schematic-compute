package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.*;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.PinId;
import io.github.y15173334444.create_schematic_compute.graph.PinType;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import static io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Feedback.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.*;
import static io.github.y15173334444.create_schematic_compute.graph.PinType.*;

/** 每课三个独立示例。输入课预接发送端，输出课从空槽开始。只预排读数和路径。
 *  Three independent examples per lesson. Readers have a preset sender, publishers start
 *  with empty slots. Values and paths are scripted. */
final class SignalTutorials {
    static final List<String> BANDS = List.of("rpm", "temp", "axis", "sound");
    static final List<PinType> BAND_TYPES = List.of(FLOAT, FLOAT, VEC3, AUDIO);
    private static final String PREFIX = TutorialUi.PREFIX + "signal.";
    private static final String LINE = TutorialUi.PREFIX + "line.signal.";
    private static final Map<NodeType, List<NodeTutorial>> SERIES = new EnumMap<>(NodeType.class);
    // 内置脚本按实例识别。附属即便复用节点键也不能获得这些辅助节点。
    // Match built-ins by identity. An addon cannot unlock these helpers by copying node keys.
    private static final Map<NodeTutorial, Example> EXAMPLES = new IdentityHashMap<>();

    static {
        for (var type : List.of(PRIVATE_IN, PRIVATE_OUT, BUS_IN, BUS_OUT)) {
            var series = new ArrayList<NodeTutorial>();
            for (var payload : List.of(FLOAT, VEC3, AUDIO)) {
                var example = new Example(type, payload);
                var course = example.course();
                series.add(course);
                EXAMPLES.put(course, example);
            }
            SERIES.put(type, List.copyOf(series));
        }
    }

    private SignalTutorials() {}

    static NodeTutorial first(NodeType type) { return SERIES.get(type).getFirst(); }

    static Example example(NodeTutorial course) { return EXAMPLES.get(course); }

    static NodeTutorial next(NodeTutorial course) {
        var ex = example(course);
        if (ex == null || ex.payload == AUDIO) return null;
        return SERIES.get(ex.type).get(ex.payload == FLOAT ? 1 : 2);
    }

    record Example(NodeType type, PinType payload) {
        boolean hasSetup() { return payload == FLOAT; }
        boolean bus() { return type == BUS_IN || type == BUS_OUT; }
        boolean reader() { return type == PRIVATE_IN || type == BUS_IN; }
        String tx() { return (bus() ? BUS_OUT : PRIVATE_OUT).id; }
        String rx() { return (bus() ? BUS_IN : PRIVATE_IN).id; }

        String band() {
            return switch (payload) {
                case FLOAT -> "rpm";
                case VEC3 -> "axis";
                case AUDIO -> "sound";
                default -> throw new IllegalStateException();
            };
        }

        // 固定的示例定义仅用来生成各引脚的稳定 ID。展示时由示例接线点亮类型。
        // Seed the scripted schema to resolve stable IDs. Only actual example wires light the slots.
        void configure(GraphNode node) {
            if (node.isChannelNode()) {
                node.signalName = bus() ? "drive" : band();
                node.bandTypes.clear();
                if (bus()) {
                    node.signalBands.addAll(BANDS);
                    node.bandTypes.addAll(BAND_TYPES);
                } else node.bandTypes.add(payload);
            } else if (node.type == VEC3_CONST) {
                node.params[0] = 3;
                node.params[1] = 4;
                node.params[2] = 0;
            }
        }

        private String key(String suffix) { return type.id + "." + payload.code + "." + suffix; }

        private Line line(String suffix) {
            return new Line(LINE + key(suffix), PREFIX + key(suffix));
        }

        private Wire send(String source, String name) {
            return new Wire(source, PinId.format(payload, "0"), tx(), PinId.format(payload, bus() ? name : "0"));
        }

        private Wire receive(String name) {
            return new Wire(rx(), PinId.format(payload, bus() ? name : "0"), "sink", PinId.format(payload, "0"));
        }

        private NodeTutorial course() {
            var nodes = new ArrayList<Node>();
            if (payload == FLOAT) {
                nodes.add(Node.constant("high", 0, 128));
                if (bus() || !reader()) nodes.add(Node.constant("low", 0, 32));
            } else {
                nodes.add(new Node("source", (payload == VEC3 ? VEC3_CONST : MUSIC).id, 0));
            }
            nodes.add(new Node(tx(), tx(), 1));
            nodes.add(new Node(rx(), rx(), 0));
            if (reader()) {
                var sink = payload == FLOAT ? ABS : payload == VEC3 ? VEC3_LENGTH : SPEAKER_PLAY;
                nodes.add(new Node("sink", sink.id, 1));
            }

            var main = send(payload == FLOAT ? "high" : "source", band());
            boolean two = bus() && payload == FLOAT;
            var sent = two ? List.of(main, send("low", "temp")) : List.of(main);
            var initial = reader() ? sent : List.<Wire>of();
            var demo = new ArrayList<Demo>();
            demo.add(new Demo(reader() ? receive(band()) : main, line("wire")));
            if (two && !reader()) demo.add(new Demo(sent.getLast(), line("second")));

            var scenes = new ArrayList<Scene>();
            scenes.add(new Scene(initial, "", HINT, LINE + key("task")));
            var solved = new ArrayList<>(initial);
            for (var step : demo) solved.add(step.wire());
            String readout = switch (payload) {
                case FLOAT -> two && !reader() ? "rpm = 128 · temp = 32" : "rpm = 128";
                case VEC3 -> reader() ? "|(3, 4, 0)| = 5" : "axis = (3, 4, 0)";
                case AUDIO -> PREFIX + "audio_path";
                default -> throw new IllegalStateException();
            };
            scenes.add(new Scene(solved, readout, CORRECT, LINE + key("correct")));
            if (two && reader()) {
                var other = new ArrayList<>(initial);
                other.add(receive("temp"));
                scenes.add(new Scene(other, "temp = 32", RETRY, LINE + key("temperature")));
            } else if (two) {
                var rpm32 = send("low", "rpm");
                var temp128 = send("high", "temp");
                var temp32 = sent.getLast();
                scenes.add(new Scene(List.of(main), "rpm = 128", HINT, LINE + key("need_temp")));
                scenes.add(new Scene(List.of(temp32), "temp = 32", HINT, LINE + key("need_rpm")));
                scenes.add(new Scene(List.of(rpm32), "rpm = 32", RETRY, LINE + key("wrong_rpm")));
                scenes.add(new Scene(List.of(temp128), "temp = 128", RETRY, LINE + key("wrong_temp")));
                scenes.add(new Scene(List.of(rpm32, temp128), "rpm = 32 · temp = 128", RETRY, LINE + key("swap")));
                scenes.add(new Scene(List.of(main, temp128), "rpm = 128 · temp = 128", RETRY, LINE + key("wrong_temp")));
                scenes.add(new Scene(List.of(rpm32, temp32), "rpm = 32 · temp = 32", RETRY, LINE + key("wrong_rpm")));
            } else if (payload == FLOAT && !reader()) {
                scenes.add(new Scene(List.of(send("low", band())), "rpm = 32", RETRY, LINE + key("wrong_rpm")));
            }
            return new NodeTutorial(type.id, nodes, initial, List.of(line("intro"), line("predict")), demo,
                line("result"), new Practice(line("invite"), line("task"), LINE + key("invalid"),
                    LINE + "occupied"), scenes);
        }
    }
}
