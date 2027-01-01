package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Port;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Wire;
import io.github.y15173334444.create_schematic_compute.compat.SensorAttitudeMath;
import io.github.y15173334444.create_schematic_compute.graph.GraphEvaluator;
import io.github.y15173334444.create_schematic_compute.graph.GraphEvaluator.SeatInputState;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.graph.BlockNodeAllowances.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.*;
import static org.junit.jupiter.api.Assertions.*;

/** 指南第 61–72 项。用独立的控制座椅和传感器采样核对课堂探针。
 *  Guide entries 61–72. Check lesson probes against independent seat and sensor samples. */
class InputTutorialTest {
    private record Example(NodeType type, int goal, float... params) {
        Port output(int pin) { return new Port(type.id, "float:" + pin); }
    }

    private static final List<Example> EXAMPLES = List.of(
        new Example(KEYBOARD, 0, EditPanel.K_F),
        new Example(MOUSE_JOYSTICK, 0, 1),
        new Example(VIEW_ANGLE, 1),
        new Example(MOUSE_BUTTON, 1),
        new Example(GAMEPAD_JOYSTICK, 3),
        new Example(GAMEPAD_BUTTON, 0, GLFW.GLFW_GAMEPAD_BUTTON_RIGHT_BUMPER),
        new Example(GAMEPAD_TRIGGER, 1),
        new Example(WORLD_VIEW, 0),
        new Example(ATTITUDE, 1),
        new Example(FORWARD, 0),
        new Example(ACCELERATION, 0),
        new Example(VELOCITY, 0)
    );
    private static final Set<NodeType> SENSOR_INPUTS = Set.of(ATTITUDE, FORWARD, ACCELERATION, VELOCITY);
    private static final Set<NodeType> ANGLES = Set.of(VIEW_ANGLE, WORLD_VIEW, ATTITUDE, FORWARD);
    private static final Port PROBE = new Port("probe", "float:0");
    private static final int TICKS = 5;
    private static final float EPSILON = 1e-6f;
    private static final Pattern VALUE = Pattern.compile("(-?\\d+(?:\\.\\d+)?)(°?)");

    @Test
    void bothEntrancesRespectSeatAndSensorAllowances() {
        assertTrue(CONTROL_SEAT.allows(DEBUG_PROBE));
        assertTrue(SENSOR.allows(DEBUG_PROBE));
        for (var ex : EXAMPLES) {
            var type = ex.type;
            assertEquals(type != FORWARD, CONTROL_SEAT.allows(type), type.id);
            assertEquals(SENSOR_INPUTS.contains(type), SENSOR.allows(type), type.id);
            var course = TutorialRegistry.builtIn(type);
            assertNotNull(course, type.id);
            assertEquals(type.id, course.target());
            assertEquals(type.outputs, course.scenes().size());
            TutorialGraphs.validate(course, type.id);
            for (boolean library : List.of(false, true)) {
                int id = library ? 0 : 7;
                assertNull(TutorialController.resolve(library, id, type, null, null), type.id);
                assertNull(TutorialController.resolve(library, id, type, null, BLUEPRINT::allows), type.id);
                for (var host : List.of(CONTROL_SEAT, SENSOR)) {
                    var target = TutorialController.resolve(library, id, type, null, host::allows);
                    if (!host.allows(type)) {
                        assertNull(target, type.id);
                        continue;
                    }
                    assertNotNull(target, type.id);
                    assertSame(course, target.course());
                    assertEquals(library, target.library());
                    assertEquals(id, target.nodeId());
                }
            }
        }
    }

    @Test
    void theSameDeltasStopInIncrementalModeButLeaveTheAbsoluteStickOffCenter() {
        var course = TutorialRegistry.builtIn(MOUSE_JOYSTICK);
        var lesson = new TutorialLesson(course);
        var canvas = new TutorialCanvas(null, course);
        var panel = canvas.preview(lesson);
        var stick = node(panel, MOUSE_JOYSTICK);
        assertEquals(0, stick.params[0]);
        var evaluator = new GraphEvaluator(panel);
        for (int tick = 0; tick < TICKS; tick++) {
            var sample = seat(MOUSE_JOYSTICK, tick);
            evaluator.evaluate(List.of(), Map.of(), .05f, sample);
            assertEquals(sample.mouseX(), evaluator.getNodeOutput(stick.id, 0));
            assertEquals(sample.mouseY(), evaluator.getNodeOutput(stick.id, 1));
        }
        lesson.expandPanel();
        lesson.skipDemo();
        assertSame(panel, canvas.preview(lesson));
        assertEquals(1, stick.params[0]);
        for (int tick = 0; tick < TICKS; tick++)
            evaluator.evaluate(List.of(), Map.of(), .05f, seat(MOUSE_JOYSTICK, tick));
        assertEquals(.5f, evaluator.getNodeOutput(stick.id, 0), 1e-6f);
        assertEquals(-.25f, evaluator.getNodeOutput(stick.id, 1), 1e-6f);
    }

    @TestFactory
    List<DynamicTest> everyOutputCanBeProbedInASmallWindow() {
        return EXAMPLES.stream().map(ex -> DynamicTest.dynamicTest(ex.type.id, () -> play(ex))).toList();
    }

    private static void play(Example ex) {
        var course = TutorialRegistry.builtIn(ex.type);
        var lesson = new TutorialLesson(course);
        var canvas = new TutorialCanvas(null, course);
        var area = new TutorialUi.Layout(320, 240).canvas();
        canvas.layout(area.x(), area.y(), area.w(), area.h());
        assertEquals(ex.params.length == 0 ? INTRO : PANEL_OPEN, lesson.phase());
        lesson.skipPanel();
        assertEquals(INTRO, lesson.phase());
        var graph = canvas.preview(lesson);
        assertTrue(graph.isIsolatedPreview());
        assertEquals(2, graph.nodes.size());
        assertArrayEquals(ex.params, node(graph, ex.type).params);
        assertNull(canvas.output(PROBE));
        assertEmpty(canvas, lesson);

        var goal = ex.output(ex.goal);
        for (var line : course.intro()) lesson.advance();
        assertEquals(new Wire(goal, PROBE), lesson.demoWire());
        lesson.tick(TutorialLesson.DEMO_MS);
        assertEquals(RESULT, lesson.phase());
        checkSamples(ex, ex.goal, canvas, lesson);
        var result = lesson.readout();
        lesson.replay();
        assertEquals(DEMO, lesson.phase());
        assertEmpty(canvas, lesson);
        lesson.skipDemo();
        assertEquals(RESULT, lesson.phase());
        assertEquals(result, lesson.readout());
        checkSamples(ex, ex.goal, canvas, lesson);
        lesson.advance();
        lesson.practice();
        assertEquals(PRACTICE, lesson.phase());
        assertEmpty(canvas, lesson);

        // 单输出课也能从探针一端误点。 / Starting at the probe is invalid even in single-output lessons.
        var input = canvas.pinCenter(PROBE, true);
        assertTrue(canvas.click(input.x(), input.y(), 0, lesson));
        canvas.release(input.x(), input.y(), 0, lesson);
        assertEquals(course.practice().invalid(), lesson.lineKey());
        assertEquals(TutorialMotion.RETRY, lesson.motion());
        assertEmpty(canvas, lesson);

        // 先逐根试错。占用提示不能替换已有的线或读数，删线后再试下一根。
        // Try each wrong output first. An occupied input keeps its wire and samples until deletion.
        for (int pin = 0; pin < ex.type.outputs; pin++) {
            if (pin == ex.goal) continue;
            drag(canvas, lesson, ex.output(pin));
            assertEquals(PRACTICE, lesson.phase());
            assertEquals(TutorialMotion.RETRY, lesson.motion());
            checkSamples(ex, pin, canvas, lesson);
            var wrong = lesson.readout();
            drag(canvas, lesson, goal);
            assertEquals(course.practice().occupied(), lesson.lineKey());
            assertEquals(wrong, lesson.readout());
            checkSamples(ex, pin, canvas, lesson);
            assertTrue(canvas.deleteHovered(input.x(), input.y(), lesson));
            assertEmpty(canvas, lesson);
        }
        drag(canvas, lesson, goal);
        assertEquals(PASSED, lesson.phase());
        assertEquals(TutorialMotion.CORRECT, lesson.motion());
        assertEquals(result, lesson.readout());
        checkSamples(ex, ex.goal, canvas, lesson);
    }

    private static void drag(TutorialCanvas canvas, TutorialLesson lesson, Port from) {
        var start = canvas.pinCenter(from, false);
        var end = canvas.pinCenter(PROBE, true);
        assertTrue(canvas.click(start.x(), start.y(), 0, lesson));
        assertTrue(canvas.dragging());
        canvas.release(end.x(), end.y(), 0, lesson);
        assertFalse(canvas.dragging());
    }

    private static GraphNode node(NodeGraph graph, NodeType type) {
        return graph.nodes.stream().filter(n -> n.type == type).findFirst().orElseThrow();
    }

    private static void assertEmpty(TutorialCanvas canvas, TutorialLesson lesson) {
        assertTrue(lesson.connections().isEmpty());
        assertEquals("", lesson.readout());
        var table = InputTutorials.table(lesson.course());
        if (table != null) assertNull(table.current(lesson));
        var graph = canvas.preview(lesson);
        assertTrue(graph.connections.isEmpty());
        var probe = node(graph, DEBUG_PROBE);
        assertEquals(0, probe.probeCount);
        assertNull(GraphChartEditor.probeReading(probe, null, -1, false));
    }

    private static void checkSamples(Example ex, int pin, TutorialCanvas canvas, TutorialLesson lesson) {
        var from = ex.output(pin);
        assertEquals(Map.of(PROBE, from), lesson.connections());
        assertFalse(lesson.readout().isBlank());
        var graph = canvas.preview(lesson);
        var probe = node(graph, DEBUG_PROBE);
        assertEquals(1, graph.connections.size());
        var wire = graph.connections.getFirst();
        assertEquals(from.pinId(), wire.fromPinId);
        assertEquals(PROBE.pinId(), wire.toPinId);
        assertEquals(TICKS, probe.probeCount);

        // 每种接法用一张新副本，绝对摇杆仅在本次的五拍之间保留位置。
        // A fresh copy per wiring keeps absolute stick memory only across these five ticks.
        var copy = graph.copy();
        var source = node(copy, ex.type);
        var sink = node(copy, DEBUG_PROBE);
        assertArrayEquals(ex.params, source.params);
        var eval = new GraphEvaluator(copy);
        var numbers = VALUE.matcher(lesson.readout());
        var table = InputTutorials.table(lesson.course());
        var comparison = table == null ? null : table.current(lesson);
        float previous = Float.NaN;
        for (int tick = 0; tick < TICKS; tick++) {
            var sample = SENSOR_INPUTS.contains(ex.type) ? sensor(tick) : seat(ex.type, tick);
            eval.evaluate(List.of(), Map.of(), .05f, sample);
            float value = eval.getNodeOutput(source.id, pin);
            assertEquals(value, eval.getNodeInput(sink.id, 0), EPSILON);
            assertEquals(value, eval.getNodeOutput(sink.id, 0), EPSILON);
            int index = Math.floorMod(probe.probeHead - probe.probeCount + tick, probe.probeHistory.length);
            assertEquals(value, probe.probeHistory[index], EPSILON, from + " tick " + tick);
            checkComparison(comparison, ex.type, pin, tick, sample, value);
            // 文字只列变化点，波形必须保留持续时间。 / Captions show changes while the chart retains duration.
            if (tick == 0 || Math.abs(value - previous) > EPSILON) {
                assertTrue(numbers.find(), lesson.readout());
                assertEquals(value, Float.parseFloat(numbers.group(1)), EPSILON, lesson.readout());
                assertEquals(ANGLES.contains(ex.type) ? "°" : "", numbers.group(2));
                previous = value;
            }
        }
        assertFalse(numbers.find(), lesson.readout());
        var displayed = GraphChartEditor.probeReading(probe, null, -1, false);
        assertNotNull(displayed);
        assertEquals(eval.getNodeOutput(sink.id, 0), displayed.value(), EPSILON);
    }

    // 逐格核查对照数据，接错轴也必须高亮当前探针读到的行。
    // Check each table cell and the highlighted source, even after wiring the wrong axis.
    private static void checkComparison(InputTutorials.Comparison table, NodeType type, int pin, int tick,
                                        SeatInputState sample, float displayed) {
        String selected;
        switch (type) {
            case WORLD_VIEW -> {
                assertEquals(pin == 0 ? "yaw" : "pitch", table.heading());
                assertCell(table, 0, tick, "relative", pin == 0 ? sample.yaw() : sample.pitch());
                assertCell(table, 1, tick, "world", pin == 0 ? sample.worldYaw() : sample.worldPitch());
                selected = "world";
            }
            case ATTITUDE, FORWARD -> {
                assertEquals("sensor", table.heading());
                assertCell(table, 0, tick, "yaw", sample.forwardYaw());
                assertCell(table, 1, tick, "pitch", sample.attitudePitch());
                assertCell(table, 2, tick, "roll", sample.attitudeRoll());
                selected = type == ATTITUDE ? (pin == 0 ? "pitch" : "roll") : (pin == 0 ? "yaw" : "pitch");
            }
            case ACCELERATION, VELOCITY -> {
                assertEquals(List.of("X", "Y", "Z").get(pin), table.heading());
                float raw = List.of(sample.velX(), sample.velY(), sample.velZ()).get(pin);
                float accel = List.of(sample.accelX(), sample.accelY(), sample.accelZ()).get(pin);
                assertCell(table, 0, tick, "raw", raw);
                assertCell(table, 1, tick, "velocity", 2 * raw);
                assertCell(table, 2, tick, "acceleration", accel);
                selected = type == VELOCITY ? "velocity" : "acceleration";
            }
            default -> {
                assertNull(table);
                return;
            }
        }
        assertCell(table, table.selected(), tick, selected, displayed);
    }

    private static void assertCell(InputTutorials.Comparison table, int row, int tick, String key, float expected) {
        var line = table.rows().get(row);
        assertEquals(key, line.name());
        assertEquals(TICKS, line.cells().size());
        assertEquals(expected, Float.parseFloat(line.cells().get(tick)), EPSILON);
    }

    // 构造发给求值器的输入，摇杆给当拍增量，偏航给跨过 ±180° 后的最短差值。
    // Supply per-tick mouse deltas and the wrapped yaw difference as received by the evaluator.
    private static SeatInputState seat(NodeType type, int tick) {
        boolean held = tick == 1 || tick == 2;
        boolean moving = type == MOUSE_JOYSTICK && held;
        boolean looking = (type == VIEW_ANGLE || type == WORLD_VIEW) && tick > 0;
        boolean tilted = type == GAMEPAD_JOYSTICK && tick > 0;
        long keys = type == KEYBOARD && held ? 1L << EditPanel.K_F : 0;
        long buttons = type == GAMEPAD_BUTTON && held ? 1L << GLFW.GLFW_GAMEPAD_BUTTON_RIGHT_BUMPER : 0;
        int mouse = type == MOUSE_BUTTON && tick >= 2 ? 2 : 0;
        float yaw = looking ? (float) Math.IEEEremainder(-170 - 170, 360) : 0;
        float worldYaw = looking ? (float) Math.IEEEremainder(170 + yaw, 360) : 0;
        float rt = type == GAMEPAD_TRIGGER ? Math.min(.75f, tick * .25f) : 0;
        return new SeatInputState(keys, moving ? .5f : 0, moving ? -.25f : 0,
            yaw, looking ? -10 : 0, worldYaw, looking ? -10 : 0, mouse,
            tilted ? .25f : 0, tilted ? .5f : 0, tilted ? -.25f : 0, tilted ? -.75f : 0, 0, rt, buttons,
            0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);
    }

    // 方块本地原始速度。首拍无历史，随后按 0.05 秒差分，速度翻倍留给求值器。
    // Raw local velocity. Difference over 0.05 s after the first tick. Only the evaluator doubles velocity.
    private static final float[] VX = {0, .5f, .5f, .25f, .25f};
    private static final float[] VY = {0, 0, .25f, .25f, 0};
    private static final float[] VZ = {0, -.25f, -.25f, -.25f, -.25f};

    private static SeatInputState sensor(int tick) {
        // 朝南的传感器先转向西，再抬头、横滚。由同一姿态分别推导两个节点的角度。
        // The south-facing sensor turns west, pitches up, then banks. Derive both angle pairs from one pose.
        float yaw = tick >= 1 ? -90 : 0;
        float pitch = tick >= 2 ? -15 : 0;
        float roll = tick >= 3 ? 20 : 0;
        var attitude = SensorAttitudeMath.blockAttitude(0, yaw, pitch, roll);
        var forward = new Quaterniond().rotateYXZ(Math.toRadians(yaw), Math.toRadians(pitch), Math.toRadians(roll))
            .transform(new Vector3d(0, 0, 1));
        float forwardYaw = (float) Math.toDegrees(Math.atan2(-forward.x, forward.z));
        float forwardPitch = (float) Math.toDegrees(Math.asin(forward.y / forward.length()));
        int prev = Math.max(0, tick - 1);
        return new SeatInputState(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
            0, 0, attitude[0], attitude[1], forwardYaw, forwardPitch,
            (VX[tick] - VX[prev]) / .05f, (VY[tick] - VY[prev]) / .05f, (VZ[tick] - VZ[prev]) / .05f,
            VX[tick], VY[tick], VZ[tick], 0, 0, 0);
    }
}
