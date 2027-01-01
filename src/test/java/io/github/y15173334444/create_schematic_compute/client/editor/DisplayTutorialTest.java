package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.*;
import io.github.y15173334444.create_schematic_compute.graph.GraphEvaluator;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.graph.BlockNodeAllowances.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.*;
import static org.junit.jupiter.api.Assertions.*;

/** 用真实的临时图手势及服务端求值器校验每种小屏输入，不启动客户端。
 *  Drive the real canvas and check each preview input against the server evaluator without a client. */
class DisplayTutorialTest {
    private static final List<NodeType> DISPLAY = List.of(TEXT, DATA, IMAGE, IMAGE_SEQUENCE, HUD_PITCH_LADDER);
    private static final TutorialUi.Box AREA = new TutorialUi.Layout(320, 240).canvas();

    @Test
    void onlyMonitorGraphsOfferTheseLessonsInEitherLocation() {
        for (var type : DISPLAY) {
            var c = TutorialRegistry.builtIn(type);
            assertNotNull(c);
            TutorialGraphs.validate(c, type.id);
            assertTrue(DisplayTutorials.contains(c));
            for (var node : c.nodes()) assertTrue(MONITOR.allows(NodeType.BY_ID.get(node.typeId())));
            for (boolean library : List.of(true, false)) {
                int id = library ? 0 : 7;
                var target = TutorialController.resolve(library, id, type, null, MONITOR::allows);
                assertSame(c, target.course());
                assertNull(TutorialController.resolve(library, id, type, null, null));
                for (var other : List.of(BLUEPRINT, SENSOR, PROGRAM_COMPUTER, CONTROL_SEAT))
                    assertNull(TutorialController.resolve(library, id, type, null, other::allows));
            }
            var copy = new NodeTutorial(c.target(), c.nodes(), c.initial(), c.intro(), c.demo(),
                c.result(), c.practice(), c.scenes(), c.panel());
            assertFalse(DisplayTutorials.contains(copy));
            assertNull(DisplayTutorials.setup(copy));
            assertFalse(DisplayTutorials.singleWire(copy));
        }
    }

    private static TutorialCanvas canvas(NodeTutorial course) {
        var canvas = new TutorialCanvas(null, course);
        canvas.layout(AREA.x(), AREA.y(), AREA.w(), AREA.h());
        return canvas;
    }

    private static GraphNode target(NodeGraph graph, NodeType type) {
        return graph.nodes.stream().filter(n -> n.type == type).findFirst().orElseThrow();
    }

    @Test
    void staticLabelsUseNoFakeWiresAndKeepOnlyConfirmedText() {
        for (boolean write : List.of(false, true)) {
            var course = TutorialRegistry.builtIn(TEXT);
            var canvas = canvas(course);
            var lesson = new TutorialLesson(course);
            assertFalse(DisplayTutorials.running(lesson));
            if (write) {
                lesson.advance();
                lesson.skipDemo();
                lesson.advance();
                lesson.practice();
                lesson.expandPanel();
                var draft = target(canvas.preview(lesson), TEXT);
                draft.displayText = "Rotor A";
                lesson.checkDisplay(draft);
                assertEquals(PANEL_PASSED, lesson.phase());
                lesson.advance();
            } else lesson.skipPanel();
            var label = target(canvas.preview(lesson), TEXT);
            assertEquals(write ? "Rotor A" : "RPM", label.displayText);
            assertEquals(0, canvas.monitorInputs(lesson).length);
            assertTrue(lesson.connections().isEmpty());
            assertNull(lesson.focusInput());
            lesson.advance();
            assertTrue(lesson.atEnd());
            assertFalse(lesson.canReplay());
            assertFalse(DisplayTutorials.running(lesson));
        }
    }

    private static float[] example(NodeType type) {
        return switch (type) {
            case DATA -> new float[]{12.34f};
            case IMAGE -> new float[]{10, 0, 0};
            case IMAGE_SEQUENCE -> new float[]{0, 0, 1.6f, 0};
            case HUD_PITCH_LADDER -> new float[]{10, 25};
            default -> throw new AssertionError(type);
        };
    }

    @Test
    void previewSwitchesFromManualSamplesToStoppedToRunningAndClearsOnReplay() {
        for (var type : List.of(DATA, IMAGE, IMAGE_SEQUENCE, HUD_PITCH_LADDER)) {
            var course = TutorialRegistry.builtIn(type);
            var canvas = canvas(course);
            var lesson = new TutorialLesson(course);
            if (type != IMAGE_SEQUENCE) {
                assertTrue(lesson.showingPanel());
                lesson.advance();
                lesson.skipDemo();
                var draft = target(canvas.preview(lesson), type);
                assertTrue(DisplayTutorials.running(lesson));
                assertArrayEquals(example(type), canvas.monitorInputs(lesson));
                if (type == IMAGE) {
                    assertEquals(-.2f, TutorialMonitorPreview.image(draft, true, canvas.monitorInputs(lesson)).dx(), 1e-5f);
                    draft.imagePixels[0] = 42;
                }
                lesson.advance();
                lesson.skipPanel();
            }
            assertEquals(INTRO, lesson.phase());
            var node = target(canvas.preview(lesson), type);
            assertFalse(DisplayTutorials.running(lesson));
            if (type == DATA) assertEquals(DisplayTutorials.GOLD, node.textColor);
            if (type == IMAGE) {
                assertEquals(0, node.imagePixels[0]);
                assertArrayEquals(new float[]{.02f, .01f, 1, 1, 0}, node.params);
            }
            if (type == IMAGE_SEQUENCE) assertEquals(3, node.imageSequenceFrames.size());
            if (type == HUD_PITCH_LADDER) assertArrayEquals(new float[]{80, 10}, node.params);
            lesson.advance();
            assertTrue(DisplayTutorials.running(lesson));
            assertArrayEquals(new float[node.functionalInputs()], canvas.monitorInputs(lesson));
            lesson.advance();
            for (var step : course.demo()) {
                assertEquals(step.wire(), lesson.demoWire());
                lesson.tick(TutorialLesson.DEMO_MS);
                checkPreview(canvas, lesson, type);
            }
            assertEquals(RESULT, lesson.phase());
            assertArrayEquals(example(type), canvas.monitorInputs(lesson));
            lesson.replay();
            checkPreview(canvas, lesson, type);
            assertArrayEquals(new float[node.functionalInputs()], canvas.monitorInputs(lesson));
            lesson.skipDemo();
            checkPreview(canvas, lesson, type);
            assertArrayEquals(example(type), canvas.monitorInputs(lesson));
        }
    }

    private static TutorialLesson practice(TutorialCanvas canvas, NodeTutorial course) {
        var lesson = new TutorialLesson(course);
        lesson.skipPanel();
        for (var line : course.intro()) lesson.advance();
        lesson.skipDemo();
        lesson.advance();
        lesson.practice();
        canvas.preview(lesson);
        assertEquals(PRACTICE, lesson.phase());
        return lesson;
    }

    private static void wire(TutorialCanvas canvas, TutorialLesson lesson, Wire wire) {
        var start = canvas.output(wire.from());
        var end = canvas.input(wire.to());
        assertTrue(AREA.has(start.x(), start.y()) && AREA.has(end.x(), end.y()));
        assertTrue(canvas.click(start.x(), start.y(), 0, lesson));
        assertTrue(canvas.dragging());
        canvas.release(end.x(), end.y(), 0, lesson);
        assertFalse(canvas.dragging());
    }

    @TestFactory
    List<DynamicTest> everyDeclaredWiringCanBeMadeAtMinimumSize() {
        var tests = new ArrayList<DynamicTest>();
        for (var type : DISPLAY) {
            var course = TutorialRegistry.builtIn(type);
            for (var scene : course.scenes()) {
                tests.add(DynamicTest.dynamicTest(type.id + " " + scene.wires(), () -> {
                    var canvas = canvas(course);
                    var lesson = practice(canvas, course);
                    // 双线题反序接线，检查第一次落线时的仪表和第二次落线后的完整姿态。
                    // Reverse the two-axis order and verify both the partial and final instrument.
                    for (var wire : scene.wires().reversed()) {
                        wire(canvas, lesson, wire);
                        checkPreview(canvas, lesson, type);
                    }
                    assertEquals(TutorialGraphs.wiring(scene.wires()), lesson.connections());
                    assertEquals(scene.dialogue(), lesson.lineKey());
                    assertEquals(scene.readout(), lesson.readout());
                    var motion = switch (scene.feedback()) {
                        case CORRECT -> TutorialMotion.CORRECT;
                        case ALTERNATE -> TutorialMotion.CURIOUS;
                        case HINT -> TutorialMotion.LISTEN;
                        case RETRY -> TutorialMotion.RETRY;
                    };
                    assertEquals(motion, lesson.motion());
                    boolean passed = scene.feedback() == Feedback.CORRECT || scene.feedback() == Feedback.ALTERNATE;
                    assertEquals(passed ? PASSED : PRACTICE, lesson.phase());
                    var node = target(canvas.preview(lesson), type);
                    var inputs = canvas.monitorInputs(lesson);
                    if (type == IMAGE_SEQUENCE)
                        assertEquals(passed ? 2 : inputs[2] == 1.4f ? 1 : 0, TutorialMonitorPreview.image(node, true, inputs).frame());
                    if (type == IMAGE)
                        assertEquals(passed, TutorialMonitorPreview.image(node, true, inputs).dx() < 0);
                    if (type == DATA)
                        assertEquals(passed ? "12.3" : "-4.6", TutorialMonitorPreview.content(node, inputs));
                    if (!passed) {
                        for (var wire : scene.wires()) {
                            var end = canvas.input(wire.to());
                            assertTrue(canvas.deleteHovered(end.x(), end.y(), lesson));
                        }
                        checkPreview(canvas, lesson, type);
                        assertTrue(lesson.connections().isEmpty());
                        assertEquals("", lesson.readout());
                        for (var demo : course.demo()) wire(canvas, lesson, demo.wire());
                        assertEquals(PASSED, lesson.phase());
                        checkPreview(canvas, lesson, type);
                    }
                }));
            }
        }
        return tests;
    }

    @Test
    void previewDoesNotAcceptGesturesOrLetExtraWiresHideWrongInputs() {
        for (var type : List.of(IMAGE, IMAGE_SEQUENCE)) {
            var course = TutorialRegistry.builtIn(type);
            var canvas = canvas(course);
            var lesson = practice(canvas, course);
            var demo = course.demo().getFirst().wire();
            var start = canvas.output(demo.from());
            int x = AREA.w() / 2, y = AREA.bottom() - 8;
            assertTrue(canvas.overSampleTable(x, y, lesson));
            canvas.scroll(x, y, 1);
            canvas.pinch(1.2, x, y);
            canvas.click(x, y, 0, lesson);
            canvas.drag(x + 10, y, 0, 10, 0);
            canvas.release(x + 10, y, 0, lesson);
            assertEquals(start, canvas.output(demo.from()));
            canvas.click(start.x(), start.y(), 0, lesson);
            canvas.release(x, y, 0, lesson);
            assertTrue(lesson.connections().isEmpty());
            var wrong = new Wire(demo.from(), new Port(type.id, "float:1"));
            wire(canvas, lesson, wrong);
            wire(canvas, lesson, demo);
            assertEquals(PRACTICE, lesson.phase());
            assertEquals(TutorialUi.PREFIX + "line.display.single", lesson.lineKey());
            assertEquals(Map.of(wrong.to(), wrong.from()), lesson.connections());
            checkPreview(canvas, lesson, type);
        }
    }

    private static void checkPreview(TutorialCanvas canvas, TutorialLesson lesson, NodeType type) {
        var graph = canvas.preview(lesson);
        assertTrue(graph.isIsolatedPreview());
        assertEquals(lesson.connections().size(), graph.connections.size());
        var node = target(graph, type);
        var inputs = canvas.monitorInputs(lesson);
        var eval = new GraphEvaluator(graph.copy());
        eval.evaluate(List.of(), Map.of(), .05f);
        assertEquals(node.functionalInputs(), inputs.length);
        for (int i = 0; i < inputs.length; i++) {
            assertEquals(eval.getNodeInput(node.id, i), inputs[i]);
            if (type == HUD_PITCH_LADDER) assertEquals(inputs[i], eval.getNodeOutput(node.id, i));
        }
    }
}
