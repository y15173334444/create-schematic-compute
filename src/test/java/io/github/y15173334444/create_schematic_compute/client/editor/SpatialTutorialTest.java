package io.github.y15173334444.create_schematic_compute.client.editor;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Port;
import io.github.y15173334444.create_schematic_compute.graph.GraphEvaluator;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.*;
import static org.junit.jupiter.api.Assertions.*;

/** 指南第 56、60 项。只在测试里用服务端求值器核对每个读数。
 *  Guide entries 56 and 60. Only tests use the server evaluator to verify the readouts. */
class SpatialTutorialTest {
    private static final GraphEvaluator.SeatInputState HOST = new GraphEvaluator.SeatInputState(
        0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
        0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 10.5f, 64.5f, 20.5f);
    private static final Pattern ANGLE = Pattern.compile("(≈?)(-?\\d+(?:\\.\\d+)?)°");

    @Test
    void eachOffsetCanBeWiredAndRestoredIndependently() {
        var course = TutorialRegistry.builtIn(POSITION);
        assertSame(SpatialTutorials.POSITION, course);
        assertEquals(9, course.scenes().size());
        assertEquals(List.of("offsetY", "offsetZ"), course.panel().goals().stream().map(NodeTutorial.Goal::key).toList());
        var canvas = new TutorialCanvas(null, course);
        var lesson = practice(course, canvas);
        assertTrue(lesson.connections().isEmpty());
        checkPosition(canvas, lesson, 2, 3);
        drag(canvas, lesson, "three", 0);
        assertTrue(lesson.connections().isEmpty());
        assertEquals(course.practice().invalid(), lesson.lineKey());

        // 两路分别选空脚、2 或 3，最后反序完成演示接法。 / Try open, 2 and 3 on both rows, solving in reverse order last.
        for (int y : new int[]{0, 2, 3}) {
            for (int z : new int[]{0, 3, 2}) {
                if (z != 0) drag(canvas, lesson, z == 2 ? "two" : "three", 2);
                if (y != 0) drag(canvas, lesson, y == 2 ? "two" : "three", 1);
                assertEquals((y == 0 ? 0 : 1) + (z == 0 ? 0 : 1), lesson.connections().size());
                checkPosition(canvas, lesson, y == 0 ? 2 : y, z == 0 ? 3 : z);
                if (y == 3 && z == 2) {
                    assertEquals(PASSED, lesson.phase());
                    assertEquals(TutorialMotion.CORRECT, lesson.motion());
                    continue;
                }
                assertEquals(PRACTICE, lesson.phase());
                if (y != 0 && z != 0) assertEquals(TutorialMotion.RETRY, lesson.motion());
                if (y != 0) {
                    drag(canvas, lesson, y == 2 ? "three" : "two", 1);
                    assertEquals(course.practice().occupied(), lesson.lineKey());
                    checkPosition(canvas, lesson, y, z == 0 ? 3 : z);
                    remove(canvas, lesson, 1);
                    checkPosition(canvas, lesson, 2, z == 0 ? 3 : z);
                }
                if (z != 0) remove(canvas, lesson, 2);
                checkPosition(canvas, lesson, 2, 3);
            }
        }
    }

    private static void checkPosition(TutorialCanvas canvas, TutorialLesson lesson, int y, int z) {
        var graph = canvas.preview(lesson);
        var target = graph.nodes.stream().filter(n -> n.type == POSITION).findFirst().orElseThrow();
        assertEquals(lesson.connections().size(), graph.connections.size());
        var eval = new GraphEvaluator(graph);
        eval.evaluate(List.of(), Map.of(), .05f, HOST);
        assertArrayEquals(new float[]{0, 2, 3}, target.params);
        assertEquals(10.5f, eval.getNodeOutput(target.id, 0));
        assertEquals(64.5f + y, eval.getNodeOutput(target.id, 1));
        assertEquals(20.5f - z, eval.getNodeOutput(target.id, 2));
        assertEquals("X 10.5 · Y " + (64.5f + y) + " · Z " + (20.5f - z), lesson.readout());
    }

    @Test
    void rollCanBeRetriedWithoutDisturbingPitchOrYaw() throws IOException {
        var course = TutorialRegistry.builtIn(POSE_CONVERT);
        assertSame(SpatialTutorials.POSE_CONVERT, course);
        assertEquals(4, course.scenes().size());
        var canvas = new TutorialCanvas(null, course);
        var lesson = practice(course, canvas);
        var languages = List.of(language("zh_cn"), language("en_us"));
        assertEquals(2, lesson.connections().size());
        for (int pin : new int[]{0, 1}) {
            drag(canvas, lesson, pin == 0 ? "pitch" : "yaw", pin);
            assertEquals(TutorialUi.PREFIX + "line.pose_convert.fixed", lesson.lineKey());
            remove(canvas, lesson, pin);
            assertEquals(TutorialUi.PREFIX + "line.pose_convert.fixed", lesson.lineKey());
            assertEquals(TutorialGraphs.wiring(course.initial()), lesson.connections());
        }
        checkPose(canvas, lesson, languages, 0);
        var zero = lesson.readout();
        for (int roll : new int[]{30, 10}) {
            drag(canvas, lesson, roll == 30 ? "pitch" : "yaw", 2);
            assertEquals(PRACTICE, lesson.phase());
            assertEquals(TutorialMotion.RETRY, lesson.motion());
            checkPose(canvas, lesson, languages, roll);
            drag(canvas, lesson, "roll", 2);
            assertEquals(course.practice().occupied(), lesson.lineKey());
            checkPose(canvas, lesson, languages, roll);
            remove(canvas, lesson, 2);
            assertEquals(zero, lesson.readout());
            checkPose(canvas, lesson, languages, 0);
        }
        drag(canvas, lesson, "roll", 2);
        assertEquals(PASSED, lesson.phase());
        checkPose(canvas, lesson, languages, 90);
    }

    private static void checkPose(TutorialCanvas canvas, TutorialLesson lesson, List<JsonObject> languages, int roll) {
        var graph = canvas.preview(lesson);
        var target = graph.nodes.stream().filter(n -> n.type == POSE_CONVERT).findFirst().orElseThrow();
        var eval = new GraphEvaluator(graph);
        eval.evaluate(List.of(), Map.of(), .05f);
        assertEquals(30f, eval.getNodeInput(target.id, 0));
        assertEquals(10f, eval.getNodeInput(target.id, 1));
        assertEquals((float) roll, eval.getNodeInput(target.id, 2));
        for (var language : languages) {
            assertTrue(language.has(lesson.readout()), lesson.readout());
            var text = language.get(lesson.readout()).getAsString();
            var numbers = ANGLE.matcher(text);
            for (int i = 0; i < 2; i++) {
                float value = eval.getNodeOutput(target.id, i);
                boolean rounded = value != Math.rint(value);
                assertTrue(numbers.find(), text);
                assertEquals(rounded, numbers.group(1).equals("≈"), text);
                assertEquals(value, Float.parseFloat(numbers.group(2)), rounded ? .005f : 0f, text);
            }
            assertFalse(numbers.find(), text);
        }
    }

    private static JsonObject language(String locale) throws IOException {
        String path = "/assets/create_schematic_compute/lang/" + locale + ".json";
        try (var stream = SpatialTutorialTest.class.getResourceAsStream(path)) {
            assertNotNull(stream, path);
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    private static TutorialLesson practice(NodeTutorial course, TutorialCanvas canvas) {
        TutorialGraphs.validate(course, course.target());
        var lesson = new TutorialLesson(course);
        var area = new TutorialUi.Layout(320, 240).canvas();
        canvas.layout(area.x(), area.y(), area.w(), area.h());
        lesson.skipPanel();
        String initial = lesson.readout();
        for (var line : course.intro()) lesson.advance();
        for (var step : course.demo()) {
            assertEquals(step.wire(), lesson.demoWire());
            lesson.tick(TutorialLesson.DEMO_MS);
            assertFalse(lesson.readout().isEmpty());
        }
        assertEquals(RESULT, lesson.phase());
        var solved = Map.copyOf(lesson.connections());
        assertEquals(solved.size(), canvas.preview(lesson).connections.size());
        lesson.replay();
        assertEquals(initial, lesson.readout());
        assertEquals(course.initial().size(), canvas.preview(lesson).connections.size());
        lesson.skipDemo();
        assertEquals(solved, lesson.connections());
        lesson.advance();
        lesson.practice();
        assertEquals(PRACTICE, lesson.phase());
        assertEquals(initial, lesson.readout());
        assertEquals(course.initial().size(), canvas.preview(lesson).connections.size());
        return lesson;
    }

    private static void drag(TutorialCanvas canvas, TutorialLesson lesson, String source, int pin) {
        var start = canvas.pinCenter(new Port(source, "float:0"), false);
        var port = new Port(lesson.course().target(), "float:" + pin);
        var end = canvas.pinCenter(port, true);
        if (lesson.course() == SpatialTutorials.POSITION) assertTrue(end.x() > canvas.input(port).x());
        assertTrue(canvas.click(start.x(), start.y(), 0, lesson));
        assertTrue(canvas.dragging());
        canvas.release(end.x(), end.y(), 0, lesson);
        assertFalse(canvas.dragging());
    }

    private static void remove(TutorialCanvas canvas, TutorialLesson lesson, int pin) {
        var end = canvas.pinCenter(new Port(lesson.course().target(), "float:" + pin), true);
        assertTrue(canvas.deleteHovered(end.x(), end.y(), lesson));
    }
}
