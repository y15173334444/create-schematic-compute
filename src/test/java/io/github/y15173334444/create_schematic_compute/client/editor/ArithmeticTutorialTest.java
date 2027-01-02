package io.github.y15173334444.create_schematic_compute.client.editor;

import com.google.gson.JsonParser;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Port;
import io.github.y15173334444.create_schematic_compute.graph.ChannelLayout;
import io.github.y15173334444.create_schematic_compute.graph.GraphEvaluator;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialMotion.*;
import static org.junit.jupiter.api.Assertions.*;

class ArithmeticTutorialTest {
    private record Example(NodeType type, int first, int second, String operator, String result) {}
    private static final List<Example> EXAMPLES = List.of(
        new Example(NodeType.SUB, 8, 3, "-", "8 - 3 = 5"),
        new Example(NodeType.MUL, 4, 3, "×", "4 × 3 = 12"),
        new Example(NodeType.DIV, 8, 2, "÷", "8 ÷ 2 = 4")
    );

    private static Port output(NodeTutorial course, int value) {
        var node = course.nodes().stream().filter(n -> n.typeId().equals("const") && n.value() == value)
            .findFirst().orElseThrow();
        return new Port(node.key(), "float:0");
    }

    private static TutorialLesson atDemo(NodeTutorial course) {
        var lesson = new TutorialLesson(course);
        course.intro().forEach(line -> lesson.advance());
        assertEquals(DEMO, lesson.phase());
        return lesson;
    }

    @Test
    void libraryAndCanvasOfferTheSameDemoAndReplayRestoresInitialWires() {
        for (var ex : EXAMPLES) {
            var course = TutorialRegistry.find(ex.type, null);
            assertNotNull(course, ex.type.id);
            assertSame(course, TutorialController.resolve(true, 0, ex.type, null).course());
            assertSame(course, TutorialController.resolve(false, 7, ex.type, null).course());
            TutorialGraphs.validate(course, ex.type.id);
            var lesson = atDemo(course);
            var a = new Port(course.target(), "float:0");
            var b = new Port(course.target(), "float:1");
            var initial = Map.copyOf(lesson.connections());
            if (ex.type == NodeType.MUL) {
                assertTrue(initial.isEmpty());
                lesson.tick(TutorialLesson.DEMO_MS);
                assertEquals(DEMO, lesson.phase());
                assertEquals("4 × 0 = 0", lesson.readout());
            }
            assertEquals(Map.of(a, output(course, ex.first)), lesson.connections());
            lesson.tick(TutorialLesson.DEMO_MS);
            assertEquals(RESULT, lesson.phase());
            assertEquals(output(course, ex.second), lesson.source(b));
            assertEquals(ex.result, lesson.readout());
            lesson.replay();
            assertEquals(initial, lesson.connections());
            lesson.skipDemo();
            assertEquals(ex.result, lesson.readout());
            lesson.advance();
            lesson.practice();
            assertEquals(PRACTICE, lesson.phase());
            assertEquals(initial, lesson.connections());
        }
    }

    @Test
    void allNineWiringsMatchServerReadoutsAndOnlyMultiplicationAllowsSwapping() {
        for (var ex : EXAMPLES) {
            var course = TutorialRegistry.find(ex.type, null);
            var a = new Port(course.target(), "float:0");
            var b = new Port(course.target(), "float:1");
            var values = List.of(0, ex.first, ex.second);
            for (int x : values) for (int y : values) {
                var lesson = atDemo(course);
                lesson.skipDemo();
                lesson.advance();
                lesson.practice();
                // 撤掉预接线，先接 B。 / Remove any initial wire and connect B first.
                lesson.disconnect(a);
                if (y != 0) lesson.connect(output(course, y), b);
                if (x != 0) lesson.connect(output(course, x), a);
                String pair = ex.type + " A=" + x + ", B=" + y;
                assertServerReadout(ex, lesson, x, y);
                boolean correct = x == ex.first && y == ex.second;
                boolean alternate = ex.type == NodeType.MUL && x == ex.second && y == ex.first;
                assertEquals(correct || alternate ? PASSED : PRACTICE, lesson.phase(), pair);
                if (correct || alternate) {
                    assertEquals(correct ? CORRECT : CURIOUS, lesson.motion(), pair);
                } else if (x == 0 || y == 0) {
                    assertEquals(LISTEN, lesson.motion(), pair);
                } else {
                    assertEquals(RETRY, lesson.motion(), pair);
                    lesson.disconnect(a);
                    lesson.disconnect(b);
                    lesson.connect(output(course, ex.first), a);
                    lesson.connect(output(course, ex.second), b);
                    assertEquals(PASSED, lesson.phase(), pair);
                    assertEquals(ex.result, lesson.readout(), pair);
                }
            }
        }
    }

    // 只在测试中用服务端求值器核对示例图和预写读数。 / Only tests evaluate the preview to check scripted readouts.
    private static void assertServerReadout(Example ex, TutorialLesson lesson, int x, int y) {
        var graph = new TutorialCanvas(null, lesson.course()).preview(lesson);
        int id = graph.nodes.stream().filter(node -> node.type == ex.type).findFirst().orElseThrow().id;
        var evaluator = new GraphEvaluator(graph);
        evaluator.evaluate(List.of(), Map.of(), 0.05f);
        assertEquals((float) x, evaluator.getNodeInput(id, 0));
        assertEquals((float) y, evaluator.getNodeInput(id, 1));
        float value = evaluator.getNodeOutput(id, 0);
        if (ex.type == NodeType.DIV && y == 0) {
            assertEquals(0f, value);
            assertEquals("B = 0 → 0", lesson.readout());
        } else {
            String result = value == (int) value ? Integer.toString((int) value) : Float.toString(value);
            assertEquals(x + " " + ex.operator + " " + y + " = " + result, lesson.readout());
        }
    }

    @Test
    void bothLanguagesCoverEveryBuiltInCaptionAndReaction() throws IOException {
        var keys = new HashSet<String>();
        var frequency = BasicTutorials.FREQUENCY;
        var tuning = new ArrayList<>(frequency.lines());
        tuning.addAll(List.of(frequency.invite(), frequency.task(), frequency.success(),
            BasicTutorials.NEED_IRON, BasicTutorials.NEED_GOLD, BasicTutorials.REVERSED));
        for (var line : tuning) keys.addAll(List.of(line.dialogue(), line.caption()));
        keys.add(TutorialUi.PREFIX + "frequency.hotbar");
        for (var type : NodeType.values()) {
            if (type == NodeType.CUSTOM) continue;
            var course = TutorialRegistry.find(type, null);
            assertNotNull(course, type.id);
            keys.add(type.displayName);
            keys.add("gui.create_schematic_compute.guide." + type.name());
            var setup = DisplayTutorials.setup(course);
            if (setup != null) {
                var panel = new ArrayList<>(setup.lines());
                panel.addAll(List.of(setup.invite(), setup.task(), setup.success()));
                for (var line : panel) keys.addAll(List.of(line.dialogue(), line.caption()));
                keys.add(TutorialUi.PREFIX + "line." + type.id + ".retry");
            }
            for (var line : TutorialSignalSetup.lines(type)) keys.addAll(List.of(line.dialogue(), line.caption()));
            for (; course != null; course = SignalTutorials.next(course)) {
                var lines = new ArrayList<>(course.intro());
                course.demo().forEach(demo -> lines.add(demo.line()));
                lines.add(course.result());
                var practice = course.practice();
                if (practice != null) {
                    keys.addAll(List.of(practice.invalid(), practice.occupied()));
                    lines.addAll(List.of(practice.invite(), practice.task()));
                }
                var panel = course.panel();
                if (panel != null) {
                    lines.addAll(List.of(panel.open(), panel.result()));
                    panel.demo().forEach(step -> lines.add(step.line()));
                    if (!panel.goals().isEmpty()) lines.addAll(List.of(panel.invite(), panel.success()));
                    for (var goal : panel.goals()) {
                        lines.add(goal.task());
                        keys.add(goal.retry());
                    }
                }
                lines.forEach(line -> keys.addAll(List.of(line.dialogue(), line.caption())));
                for (var scene : course.scenes()) {
                    keys.add(scene.dialogue());
                    if (scene.readout().startsWith(TutorialUi.PREFIX)) keys.add(scene.readout());
                    if (!scene.occupied().isEmpty()) keys.add(scene.occupied());
                }
            }
        }
        keys.add(TutorialUi.PREFIX + "encapsulation.child");
        for (var line : TutorialEncapSetup.lines()) keys.addAll(List.of(line.dialogue(), line.caption()));
        var note = CommentTutorial.SETUP;
        var comment = new ArrayList<>(note.lines());
        comment.addAll(List.of(note.invite(), note.task(), note.success(), CommentTutorial.START,
            CommentTutorial.SHORT, CommentTutorial.RESIZE, CommentTutorial.RETRY_SIZE));
        for (var line : comment) keys.addAll(List.of(line.dialogue(), line.caption()));
        keys.add(TutorialUi.PREFIX + "comment.heading");
        var wave = WaveShaperTutorial.SETUP;
        var curve = new ArrayList<>(wave.lines());
        curve.addAll(List.of(wave.invite(), wave.task(), wave.success(), WaveShaperTutorial.DRAG, WaveShaperTutorial.RESET));
        for (var line : curve) keys.addAll(List.of(line.dialogue(), line.caption()));
        keys.add(WaveShaperTutorial.LINE + "retry_add");
        keys.add(WaveShaperTutorial.LINE + "retry_drag");
        var formula = new ArrayList<>(FormulaTutorial.SETUP);
        formula.addAll(List.of(FormulaTutorial.INVITE, FormulaTutorial.TASK, FormulaTutorial.SUCCESS));
        for (var line : formula) keys.addAll(List.of(line.dialogue(), line.caption()));
        for (String key : List.of("blank", "syntax", "assignment", "output_name", "input_names", "subtract"))
            keys.add(TutorialUi.PREFIX + "line.formula." + key);
        keys.add(TutorialUi.PREFIX + "binding.simulated");
        keys.add(TutorialUi.PREFIX + "binding.choose");
        keys.add(TutorialUi.PREFIX + "formula.check");
        keys.add(TutorialUi.PREFIX + "formula.shortcut");
        for (String hint : List.of("output", "input", "break", "continue"))
            keys.add("gui.create_schematic_compute.formula.suggest." + hint);
        keys.add(TutorialUi.PREFIX + "signal.next");
        keys.add(TutorialUi.PREFIX + "line.signal.fixed");
        for (String key : List.of("tick", "constant", "input", "clear", "output", "previous", "play", "pause", "next", "replay", "waiting"))
            keys.add(TutorialUi.PREFIX + "timing." + key);
        keys.add(TutorialUi.PREFIX + "line.timing.fixed");
        for (String key : List.of("waiting", "world", "relative", "yaw", "pitch", "roll", "sensor",
                "raw", "velocity", "acceleration"))
            keys.add(TutorialUi.PREFIX + "compare." + key);
        keys.add(TutorialUi.PREFIX + "line.pose_convert.fixed");
        keys.add(TutorialUi.PREFIX + "panel.preview");
        keys.add(TutorialUi.PREFIX + "line.display.single");
        keys.add(TutorialUi.PREFIX + "line.split.fixed");
        keys.add(TutorialUi.PREFIX + "line.vec3_split.fixed");
        keys.add(TutorialUi.PREFIX + "line.music.audio");
        keys.add(TutorialUi.PREFIX + "line.amp.first");
        keys.add(TutorialUi.PREFIX + "line.channel.fixed");
        for (int layout = 0; layout < ChannelLayout.layoutCount(); layout++) {
            if (layout != ChannelLayout.SURROUND_5_1) keys.add(ChannelSplitTutorial.retry(layout));
            for (String pin : ChannelLayout.pins(layout)) keys.add(NodeType.channelDisplayKey(pin));
        }
        for (String key : List.of("tick", "input", "positive", "negative", "x", "y", "z", "id", "distance",
                "curve", "output", "wave", "constant", "capacity", "ratio", "used", "unused", "left", "rpm",
                "step", "play", "playing", "head", "seconds", "done"))
            keys.add(TutorialUi.PREFIX + "compare." + key);
        for (String locale : List.of("zh_cn", "en_us")) {
            String path = "/assets/create_schematic_compute/lang/" + locale + ".json";
            try (var stream = getClass().getResourceAsStream(path)) {
                assertNotNull(stream, path);
                var json = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
                keys.forEach(key -> {
                    assertTrue(json.has(key) && !json.get(key).getAsString().isBlank(), locale + " " + key);
                    // I18n.get 即使没有参数也会格式化百分号。 / I18n.get formats percent signs even without arguments.
                    if (key.startsWith(TutorialUi.PREFIX + "line.") || key.startsWith(TutorialUi.PREFIX + "image."))
                        assertDoesNotThrow(() -> String.format(json.get(key).getAsString()), locale + " " + key);
                });
            }
        }
    }
}
