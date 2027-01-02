package io.github.y15173334444.create_schematic_compute.client.editor;

import com.google.gson.JsonParser;
import io.github.y15173334444.create_schematic_compute.api.CustomNodes;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.*;
import io.github.y15173334444.create_schematic_compute.graph.CustomNodeRegistry;
import io.github.y15173334444.create_schematic_compute.graph.CustomNodeRoster;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static org.junit.jupiter.api.Assertions.*;

/** 从附属公开入口到编辑器的回归测试。 / Exercise the editor from the addon's public entry points. */
class AddonTutorialTest {
    private static final String ID = AverageTutorialFixture.AVERAGE.id();
    private static final Port FOUR = new Port("four", "float:0"), EIGHT = new Port("eight", "float:0");
    private static final Port A = new Port("mean", "float:0"), B = new Port("mean", "float:1");
    private NodeTutorial course;

    @BeforeEach
    void register() {
        TutorialModContext.activate(AverageTutorialFixture.MOD_ID);
        AverageTutorialFixture.registerNode();
        assertNull(TutorialController.resolve(false, 7, NodeType.CUSTOM, ID));
        AverageTutorialFixture.registerLesson();
        course = TutorialRegistry.find(NodeType.CUSTOM, ID);
        assertNotNull(course);
    }

    @AfterEach
    void cleanup() {
        TutorialModContext.clear();
        TutorialRegistry.clearForTests();
        CustomNodeRegistry.clearForTests();
        CustomNodeRoster.clearForTests();
    }

    @Test
    void libraryAndCanvasResolveByCustomIdAndKeepSeparateSessions() {
        assertTrue(CustomNodeRoster.forHost(CustomNodes.HOST_BLUEPRINT).contains(ID));
        assertNull(TutorialController.resolve(true, 0, NodeType.CUSTOM, null));
        assertNull(TutorialController.resolve(false, 7, NodeType.CUSTOM, "other:average"));
        assertSame(VectorTutorials.CONSTANT, TutorialController.resolve(false, 7, NodeType.VEC3_CONST, ID).course());
        var tile = TutorialController.resolve(true, 0, NodeType.CUSTOM, ID);
        var placed = TutorialController.resolve(false, 7, NodeType.CUSTOM, ID);
        assertSame(course, tile.course());
        assertSame(course, placed.course());
        var hold = new TutorialHold();
        hold.hover(tile);
        assertTrue(hold.press(0));
        hold.hover(TutorialController.resolve(true, 0, NodeType.ADD, null));
        assertFalse(hold.consume(TutorialHold.DURATION_NS));
        var controller = new TutorialController(null);
        controller.open(false, placed.course());
        controller.lesson().advance();
        controller.lesson().skipDemo();
        assertEquals("6", controller.lesson().readout());
        controller.reset();
        controller.open(false, tile.course());
        assertEquals("0", controller.lesson().readout());
        assertEquals(List.of(course.intro().getFirst().dialogue()), controller.lesson().history());
    }

    @Test
    void twoWiresAnimateInSequenceAndReplaySkipsToTheSameResult() {
        var lesson = new TutorialLesson(course);
        var canvas = new TutorialCanvas(null, course);
        canvas.layout(0, 21, 184, 186);
        assertEquals("Average", canvas.title());
        var graph = canvas.preview(lesson);
        assertEquals(ID, graph.nodes.getLast().customId);
        assertEquals(0, graph.connections.size());
        lesson.advance();
        assertEquals(DEMO, lesson.phase());
        assertEquals(canvas.output(FOUR), canvas.attention(lesson, 0, 0, false));
        lesson.tick(TutorialLesson.DEMO_MS);
        assertEquals(DEMO, lesson.phase());
        assertEquals(Map.of(A, FOUR), lesson.connections());
        assertEquals("2", lesson.readout());
        assertEquals(1, canvas.preview(lesson).connections.size());
        assertEquals(canvas.output(EIGHT), canvas.attention(lesson, 0, 0, false));
        lesson.tick(TutorialLesson.DEMO_MS);
        assertEquals(RESULT, lesson.phase());
        assertEquals("6", lesson.readout());
        assertEquals(2, canvas.preview(lesson).connections.size());
        assertEquals(Map.of(A, FOUR, B, EIGHT), lesson.connections());
        assertTrue(lesson.canReplay());
        lesson.replay();
        assertTrue(canvas.preview(lesson).connections.isEmpty());
        lesson.skipDemo();
        assertEquals(RESULT, lesson.phase());
        assertEquals(Map.of(A, FOUR, B, EIGHT), lesson.connections());
        assertEquals(1, lesson.history().stream().filter(course.demo().getLast().line().dialogue()::equals).count());
        lesson.advance();
        assertEquals(INVITE, lesson.phase());
        lesson.practice();
        assertTrue(canvas.preview(lesson).connections.isEmpty());
        assertEquals(course.practice().task().caption(), lesson.captionKey());
    }

    private TutorialLesson practice(NodeTutorial script) {
        var lesson = new TutorialLesson(script);
        lesson.advance();
        lesson.skipDemo();
        lesson.advance();
        lesson.practice();
        assertEquals(PRACTICE, lesson.phase());
        return lesson;
    }

    @Test
    void realPinGesturesAcceptBothSolutionsAndKeepRejectedAttemptsEditable() {
        for (boolean swapped : List.of(false, true)) {
            var lesson = practice(course);
            var canvas = new TutorialCanvas(null, course);
            canvas.layout(0, 21, 184, 186);
            Port first = swapped ? FOUR : EIGHT;
            Port second = swapped ? EIGHT : FOUR;
            drag(canvas, lesson, first, B);
            drag(canvas, lesson, second, B);
            assertEquals(course.practice().occupied(), lesson.lineKey());
            assertEquals(first, lesson.source(B));
            drag(canvas, lesson, first, A);
            assertEquals(PRACTICE, lesson.phase());
            assertEquals(TutorialMotion.RETRY, lesson.motion());
            assertEquals(swapped ? "4" : "8", lesson.readout());
            lesson.disconnect(A);
            drag(canvas, lesson, second, A);
            assertEquals(PASSED, lesson.phase());
            assertEquals("6", lesson.readout());
            assertEquals(swapped ? TutorialMotion.CURIOUS : TutorialMotion.CORRECT, lesson.motion());
            assertEquals(2, canvas.preview(lesson).connections.size());
        }
    }

    private static void drag(TutorialCanvas canvas, TutorialLesson lesson, Port from, Port to) {
        var start = canvas.output(from);
        var end = canvas.input(to);
        assertTrue(canvas.click(start.x(), start.y(), 0, lesson));
        assertTrue(canvas.dragging());
        canvas.release(end.x(), end.y(), 0, lesson);
    }

    @Test
    void everyPairOfInputsHasTheExpectedReadoutAndOnlyDistinctConstantsPass() {
        record Input(Port port, int value) {}
        var choices = List.of(new Input(null, 0), new Input(FOUR, 4), new Input(EIGHT, 8));
        for (var a : choices) {
            for (var b : choices) {
                var lesson = practice(course);
                // 先接 B，确保场景匹配与声明顺序无关。 / Wire B first to test order-independent matching.
                if (b.port() != null) lesson.connect(b.port(), B);
                if (a.port() != null) lesson.connect(a.port(), A);
                String pair = "A=" + a.value() + ", B=" + b.value();
                assertEquals(Integer.toString((a.value() + b.value()) / 2), lesson.readout(), pair);
                boolean both = a.port() != null && b.port() != null;
                boolean passed = both && !a.equals(b);
                assertEquals(passed ? PASSED : PRACTICE, lesson.phase(), pair);
                if (!passed) assertEquals(both ? TutorialMotion.RETRY : TutorialMotion.LISTEN, lesson.motion(), pair);
            }
        }
    }

    @Test
    void sparseScenesHideUnknownReadingsAndOnlyAcceptExactWiring() {
        var sparse = new NodeTutorial(course.target(), course.nodes(), course.initial(), course.intro(),
            course.demo(), course.result(), course.practice(),
            course.scenes().stream().filter(s -> s.feedback() == Feedback.CORRECT).toList());
        var lesson = practice(sparse);
        lesson.connect(FOUR, A);
        assertEquals(TutorialMotion.LISTEN, lesson.motion());
        assertEquals("", lesson.readout());
        lesson.connect(FOUR, B);
        assertEquals(TutorialMotion.RETRY, lesson.motion());
        assertEquals("", lesson.readout());
        lesson.disconnect(B);
        lesson.connect(EIGHT, B);
        assertEquals("6", lesson.readout());
        assertEquals(PASSED, lesson.phase());
    }

    @Test
    void bothLocalesContainEveryLineAndLongerSpeechFinishesBeforeTheNextWire() throws IOException {
        Set<String> keys = new HashSet<>(List.of(course.practice().occupied(), course.practice().invalid()));
        var spec = AverageTutorialFixture.AVERAGE;
        String titleKey = CustomNodeText.base(spec.id());
        keys.add(titleKey);
        spec.inputLabels().forEach(label -> keys.add(CustomNodeText.pinKey(spec.id(), true, label)));
        spec.outputLabels().forEach(label -> keys.add(CustomNodeText.pinKey(spec.id(), false, label)));
        var lines = new ArrayList<>(course.intro());
        course.demo().forEach(d -> lines.add(d.line()));
        lines.addAll(List.of(course.result(), course.practice().invite(), course.practice().task()));
        lines.forEach(line -> keys.addAll(List.of(line.dialogue(), line.caption())));
        course.scenes().forEach(s -> keys.add(s.dialogue()));
        for (String locale : List.of("zh_cn", "en_us")) {
            String file = "/assets/" + AverageTutorialFixture.MOD_ID + "/lang/" + locale + ".json";
            try (var stream = getClass().getResourceAsStream(file)) {
                assertNotNull(stream);
                var json = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
                keys.forEach(key -> assertTrue(json.has(key) && !json.get(key).getAsString().isBlank(), key));
                var lesson = new TutorialLesson(course);
                lesson.advance();
                var speech = new TutorialSpeech();
                String line = json.get(lesson.lineKey()).getAsString() + "…".repeat(10);
                speech.sample(line, 0);
                long duration = speech.durationMs();
                assertTrue(duration > TutorialLesson.DEMO_MS);
                lesson.fitNarration(duration);
                lesson.tick(duration);
                assertTrue(lesson.connections().isEmpty());
                lesson.tick(120);
                assertEquals(FOUR, lesson.source(A));
            }
        }
    }
}
