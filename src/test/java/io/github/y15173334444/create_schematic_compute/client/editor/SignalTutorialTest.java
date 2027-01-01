package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.graph.GraphEvaluator;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.PinType;
import io.github.y15173334444.create_schematic_compute.graph.SignalBusPort;
import io.github.y15173334444.create_schematic_compute.graph.Vec3f;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.*;
import static io.github.y15173334444.create_schematic_compute.graph.PinType.*;
import static org.junit.jupiter.api.Assertions.*;

/** 指南第 28–31 项。只在测试中对数值、向量图求值。
 *  Guide entries 28–31. Evaluate only numeric and vector diagrams, only in tests. */
class SignalTutorialTest {
    private static final List<String> BANDS = List.of("rpm", "temp", "axis", "sound");
    private static final Vec3f AXIS = new Vec3f(3, 4, 0);
    private record Example(PinType payload, int slot, NodeType source, NodeType sink) {}
    private static final List<Example> EXAMPLES = List.of(
        new Example(FLOAT, 0, CONST, ABS),
        new Example(VEC3, 2, VEC3_CONST, VEC3_LENGTH),
        new Example(AUDIO, 3, MUSIC, SPEAKER_PLAY)
    );

    @TestFactory
    List<DynamicTest> fourCoursesEachDemonstrateThreeIndependentPayloads() {
        var tests = new ArrayList<DynamicTest>();
        for (var type : List.of(PRIVATE_IN, PRIVATE_OUT, BUS_IN, BUS_OUT)) {
            var course = TutorialRegistry.builtIn(type);
            for (var example : EXAMPLES) {
                String name = type.id + " / " + example.payload.code;
                assertNotNull(course, name);
                var section = course;
                tests.add(DynamicTest.dynamicTest(name, () -> verify(type, example, section)));
                course = SignalTutorials.next(section);
            }
            assertNull(course, type.id);
        }
        return tests;
    }

    private static void verify(NodeType type, Example example, NodeTutorial course) {
        var payload = example.payload;
        boolean bus = type == BUS_IN || type == BUS_OUT;
        boolean receiving = type == PRIVATE_IN || type == BUS_IN;
        int writes = bus && payload == FLOAT ? 2 : 1;
        TutorialGraphs.validate(course, type.id);
        assertEquals(type.id, course.target());
        assertNotNull(course.practice());

        var lesson = new TutorialLesson(course);
        var canvas = new TutorialCanvas(null, course);
        assertEquals(payload == FLOAT ? PANEL_OPEN : INTRO, lesson.phase());
        lesson.skipPanel();
        assertEquals(INTRO, lesson.phase());
        var graph = canvas.preview(lesson);
        assertTrue(graph.isIsolatedPreview());
        var writer = node(graph, bus ? BUS_OUT : PRIVATE_OUT);
        var reader = node(graph, bus ? BUS_IN : PRIVATE_IN);
        assertEquals(receiving ? writes : 0, graph.connections.size());
        assertTrue(graph.connections.stream().allMatch(c -> c.toId == writer.id));
        if (!receiving) {
            assertTrue(writer.bandTypes.stream().allMatch(t -> t == EMPTY));
            assertTrue(reader.bandTypes.stream().allMatch(t -> t == EMPTY));
        }
        for (var line : course.intro()) lesson.advance();
        assertEquals(DEMO, lesson.phase());
        lesson.skipDemo();
        assertEquals(RESULT, lesson.phase());
        assertSame(graph, canvas.preview(lesson));
        assertEquals(writes + (receiving ? 1 : 0), graph.connections.size());

        // 每小节只点亮本节用到的槽，不能沿用上一节的声明。
        // Only this section's slots light up. Declarations must not carry over from earlier sections.
        int pin = bus ? example.slot : 0;
        String channel = bus ? "drive" : BANDS.get(example.slot);
        var expected = new ArrayList<>(bus ? List.of(EMPTY, EMPTY, EMPTY, EMPTY) : List.of(EMPTY));
        expected.set(pin, payload);
        if (writes == 2) expected.set(1, FLOAT);
        for (var end : List.of(writer, reader)) {
            assertEquals(channel, end.signalName);
            assertEquals(bus ? BANDS : List.of(), end.signalBands);
            assertEquals(expected, end.bandTypes);
            assertFalse(end.busConflict);
        }
        for (int i = 0; i < expected.size(); i++) {
            String pinId = expected.get(i).code + ":" + (bus ? BANDS.get(i) : "0");
            assertEquals(pinId, writer.inputPinId(i));
            assertEquals(pinId, reader.outputPinId(i));
        }
        String id = writer.inputPinId(pin);
        var source = upstream(graph, writer, id, payload.code + ":0", payload);
        assertEquals(example.source, source.type);
        if (writes == 2) {
            var temp = upstream(graph, writer, "float:temp", "float:0", FLOAT);
            assertEquals(CONST, temp.type);
            assertEquals(32f, temp.params[0]);
        }
        if (receiving) {
            var sink = node(graph, example.sink);
            assertSame(reader, upstream(graph, sink, payload.code + ":0", id, payload));
        }

        // 音频只核对真实引脚与路径，不运行音频节点。 / Check audio pins and routes without running audio nodes.
        if (payload == AUDIO) {
            assertEquals("gui.create_schematic_compute.tutorial.signal.audio_path", lesson.readout());
        } else {
            evaluate(graph, writer, reader, lesson, example);
        }

        // 下一节必须重建图，不能从上一节复制接线、声明或读数。
        // A new section must not inherit wiring, declarations or readouts from its predecessor.
        lesson.advance();
        var next = lesson.nextExample();
        if (payload == AUDIO) {
            assertNull(next);
        } else {
            assertNotNull(next);
            assertSame(SignalTutorials.next(course), next.course());
            assertTrue(next.readout().isEmpty());
            var fresh = new TutorialCanvas(null, next.course()).preview(next);
            assertNotSame(graph, fresh);
            assertEquals(receiving ? 1 : 0, fresh.connections.size());
            assertNotSame(writer.bandTypes, node(fresh, writer.type).bandTypes);
            assertNotSame(reader.bandTypes, node(fresh, reader.type).bandTypes);
            assertEquals(expected, writer.bandTypes);
            assertEquals(expected, reader.bandTypes);
        }
    }

    private static void evaluate(NodeGraph graph, GraphNode writer, GraphNode reader,
                                 TutorialLesson lesson, Example example) {
        boolean bus = writer.type == BUS_OUT;
        boolean receiving = lesson.course().target().equals(reader.type.id);
        String channel = writer.signalName;
        assertFalse(graph.nodes.stream().anyMatch(n -> n.type == MUSIC || n.type == SPEAKER_PLAY));
        var evaluator = new GraphEvaluator(graph);
        var signals = new LocalSignals(writer);
        evaluator.setSignalBus(signals);
        // 频道名不构成图内拓扑边。第二拍也覆盖先读后写的遍历顺序。
        // A channel name adds no graph edge. The second tick covers readers sorted before the writer.
        for (int tick = 0; tick < 2; tick++) evaluator.evaluate(List.of(), new HashMap<>(), .05f);
        if (bus) {
            assertEquals(BANDS, signals.getBands(channel));
            for (int i = 0; i < BANDS.size(); i++)
                assertEquals(writer.bandType(i), signals.bandType(channel, BANDS.get(i)));
        } else assertEquals(example.payload, signals.privateType(channel));
        if (example.payload == FLOAT) {
            assertEquals(128f, evaluator.getNodeInput(writer.id, 0));
            assertEquals(128f, evaluator.getNodeOutput(reader.id, 0));
            if (bus) assertEquals(32f, evaluator.getNodeOutput(reader.id, 1));
            if (receiving) assertEquals(128f, evaluator.getNodeOutput(node(graph, ABS).id, 0));
            assertEquals(bus && !receiving ? "rpm = 128 · temp = 32" : "rpm = 128", lesson.readout());
        } else {
            assertEquals(AXIS, evaluator.vec3Out(node(graph, VEC3_CONST).id, 0));
            assertEquals(AXIS, evaluator.vec3Out(reader.id, bus ? example.slot : 0));
            if (receiving) assertEquals(5f, evaluator.getNodeOutput(node(graph, VEC3_LENGTH).id, 0));
            assertEquals(receiving ? "|(3, 4, 0)| = 5" : "axis = (3, 4, 0)", lesson.readout());
        }
    }

    private static GraphNode node(NodeGraph graph, NodeType type) {
        var nodes = graph.nodes.stream().filter(n -> n.type == type).toList();
        assertEquals(1, nodes.size(), type.id);
        return nodes.getFirst();
    }

    private static GraphNode upstream(NodeGraph graph, GraphNode to, String input, String output, PinType payload) {
        var wire = graph.connections.stream().filter(c -> c.toId == to.id && input.equals(c.toPinId))
            .findFirst().orElseThrow(() -> new AssertionError(to.type.id + " " + input));
        var from = graph.findNode(wire.fromId);
        assertEquals(output, wire.fromPinId);
        assertEquals(input, to.inputPinId(wire.toPin));
        assertEquals(output, from.outputPinId(wire.fromPin));
        assertEquals(payload, to.inputType(wire.toPin));
        assertEquals(payload, from.outputType(wire.fromPin));
        return from;
    }

    // 每张图单独注册发布者的实时映射，所有定义和值都留在本例内。
    // Register a writer's live map per graph. All declarations and values belong to this example.
    private static final class LocalSignals implements SignalBusPort {
        private final Map<String, Float> values = new HashMap<>();
        private final Map<String, Vec3f> vectors = new HashMap<>();
        private final Map<String, PinType> types = new HashMap<>();
        private final Map<String, Map<String, Float>> channels = new HashMap<>();
        private final Map<String, List<String>> bands = new HashMap<>();
        private final Map<String, Map<String, PinType>> bandTypes = new HashMap<>();

        LocalSignals(GraphNode writer) {
            if (writer.type == BUS_OUT) {
                writer.busInternalMap = new HashMap<>();
                channels.put(writer.signalName, writer.busInternalMap);
            }
        }

        @Override public String channelKey(String name) { return name; }
        @Override public float get(String name) { return values.getOrDefault(name, 0f); }
        @Override public void put(String name, float value) { values.put(name, value); }
        @Override public Vec3f getVec3(String key) { return vectors.get(key); }
        @Override public void putVec3(String key, Vec3f value) { vectors.put(key, value); }
        @Override public PinType privateType(String name) { return types.getOrDefault(name, EMPTY); }
        @Override public void setPrivateType(String name, PinType type) { types.put(name, type); }
        @Override public Map<String, Float> channelMap(String name) { return channels.get(name); }
        @Override public List<String> getBands(String name) { return bands.get(name); }
        @Override public void registerBands(String name, List<String> list) { bands.put(name, List.copyOf(list)); }
        @Override public void setBandTypes(String name, Map<String, PinType> map) { bandTypes.put(name, Map.copyOf(map)); }
        @Override public PinType bandType(String name, String band) {
            return bandTypes.getOrDefault(name, Map.of()).getOrDefault(band, EMPTY);
        }
    }
}
