package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Port;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Wire;
import io.github.y15173334444.create_schematic_compute.client.editor.WireGeometry.Pt;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.PinType;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.*;
import static org.junit.jupiter.api.Assertions.*;

/** 用屏幕坐标验证每个小节都可选练习，频道两端没有跨图实体连线。
 *  Exercise every optional section through screen coordinates, without a physical wire across the channel. */
class SignalTutorialInteractionTest {
    private static final List<NodeType> TYPES = List.of(PRIVATE_IN, PRIVATE_OUT, BUS_IN, BUS_OUT);

    private static TutorialCanvas canvas(NodeTutorial course, TutorialUi.Box view) {
        var canvas = new TutorialCanvas(null, course);
        canvas.layout(view.x(), view.y(), view.w(), view.h());
        return canvas;
    }

    private static void demonstrate(TutorialLesson lesson) {
        lesson.skipPanel();
        for (var line : lesson.course().intro()) lesson.advance();
        assertEquals(DEMO, lesson.phase());
        lesson.tick(lesson.course().demo().size() * TutorialLesson.DEMO_MS);
        assertEquals(RESULT, lesson.phase());
        var expected = Map.copyOf(lesson.connections());
        lesson.replay();
        assertEquals(TutorialGraphs.wiring(lesson.course().initial()), lesson.connections());
        lesson.skipDemo();
        assertEquals(expected, lesson.connections());
        lesson.advance();
        assertEquals(INVITE, lesson.phase());
    }

    @TestFactory
    List<DynamicTest> dragEveryExampleAtActualPinCenters() {
        var tests = new ArrayList<DynamicTest>();
        for (var view : List.of(new TutorialUi.Layout(320, 240), new TutorialUi.Layout(854, 480),
                new TutorialUi.Layout(1280, 720))) {
            for (var type : TYPES) {
                for (var course = TutorialRegistry.builtIn(type); course != null; course = SignalTutorials.next(course)) {
                    var section = course;
                    var label = type.id + "/" + SignalTutorials.example(course).payload() + "/" + view.width();
                    tests.add(DynamicTest.dynamicTest(label, () -> practice(section, view.canvas())));
                }
            }
        }
        return tests;
    }

    private static void practice(NodeTutorial course, TutorialUi.Box area) {
        var lesson = new TutorialLesson(course);
        var canvas = canvas(course, area);
        demonstrate(lesson);
        var expected = Map.copyOf(lesson.connections());
        var graph = canvas.preview(lesson);
        assertEquals(expected.size(), graph.connections.size());
        lesson.practice();
        assertSame(graph, canvas.preview(lesson));
        assertEquals(course.initial().size(), graph.connections.size());
        for (var fixed : course.initial()) {
            var end = canvas.pinCenter(fixed.to(), true);
            assertTrue(canvas.deleteHovered(end.x(), end.y(), lesson));
            assertEquals(fixed.from(), lesson.source(fixed.to()));
            assertEquals(TutorialUi.PREFIX + "line.signal.fixed", lesson.lineKey());
        }
        var step = course.demo().getFirst().wire();
        var part = SignalTutorials.example(course);
        // 输入课不能直连发送端，输出课不能把回读信号接回发送端。
        // Reject both a bypass from the original source and a loop back from the receiver.
        var wrong = part.reader() ? course.initial().getFirst().from() : new Port(part.rx(), step.to().pinId());
        drag(canvas, area, lesson, new Wire(wrong, step.to()));
        assertEquals(TutorialMotion.RETRY, lesson.motion());
        assertEquals(TutorialGraphs.wiring(course.initial()), lesson.connections());
        if (part.payload() == PinType.AUDIO && !part.reader()) {
            drag(canvas, area, lesson, new Wire("source", "float:1", part.tx(), step.to().pinId()));
            assertTrue(lesson.connections().isEmpty());
            assertTrue(canvas.preview(lesson).connections.isEmpty());
        }
        if (part.bus() && !part.reader()) {
            var other = step.to().pinId().equals("audio:sound") ? "vec3:axis" : "audio:sound";
            drag(canvas, area, lesson, new Wire(step.from(), new Port(part.tx(), other)));
            assertEquals(PRACTICE, lesson.phase());
            assertTrue(lesson.connections().isEmpty());
        }
        for (var demo : course.demo().reversed()) {
            drag(canvas, area, lesson, demo.wire());
            assertEquals(lesson.connections().size(), canvas.preview(lesson).connections.size());
        }
        assertEquals(PASSED, lesson.phase());
        assertEquals(expected, lesson.connections());
    }

    private static void drag(TutorialCanvas canvas, TutorialUi.Box area, TutorialLesson lesson, Wire wire) {
        Pt from = canvas.pinCenter(wire.from(), false);
        Pt to = canvas.pinCenter(wire.to(), true);
        assertTrue(area.has(from.x(), from.y()), wire::toString);
        assertTrue(area.has(to.x(), to.y()), wire::toString);
        assertTrue(canvas.click(from.x(), from.y(), 0, lesson));
        assertTrue(canvas.dragging());
        canvas.release(to.x(), to.y(), 0, lesson);
        assertFalse(canvas.dragging());
    }

    @Test
    void allNumericMistakesShowTheirOwnReadoutAndCanBeRepaired() {
        for (var type : TYPES) {
            var course = TutorialRegistry.builtIn(type);
            var area = new TutorialUi.Layout(854, 480).canvas();
            for (var scene : course.scenes()) {
                if (scene.feedback() != NodeTutorial.Feedback.RETRY) continue;
                var lesson = new TutorialLesson(course);
                var canvas = canvas(course, area);
                demonstrate(lesson);
                lesson.practice();
                canvas.preview(lesson);
                for (var wire : scene.wires()) {
                    if (!course.initial().contains(wire)) drag(canvas, area, lesson, wire);
                }
                assertEquals(scene.readout(), lesson.readout());
                assertEquals(scene.dialogue(), lesson.lineKey());
                assertEquals(TutorialMotion.RETRY, lesson.motion());
                assertEquals(scene.wires().size(), canvas.preview(lesson).connections.size());
                for (var wire : scene.wires()) {
                    if (course.initial().contains(wire)) continue;
                    Pt end = canvas.pinCenter(wire.to(), true);
                    assertTrue(canvas.deleteHovered(end.x(), end.y(), lesson));
                    assertNull(lesson.source(wire.to()));
                    assertEquals(lesson.connections().size(), canvas.preview(lesson).connections.size());
                }
                for (var demo : course.demo()) drag(canvas, area, lesson, demo.wire());
                assertEquals(PASSED, lesson.phase());
                assertEquals(lesson.connections().size(), canvas.preview(lesson).connections.size());
            }
        }
    }

    @Test
    void nextButtonWorksAfterPracticeOrSkipAndHistoryStaysInOneLesson() {
        var layout = new TutorialUi.Layout(854, 480);
        for (var type : TYPES) for (boolean skip : List.of(false, true)) {
            var controller = new TutorialController(null);
            var first = TutorialRegistry.builtIn(type);
            controller.open(false, first);
            for (var course = first; course != null; course = SignalTutorials.next(course)) {
                var lesson = controller.lesson();
                assertSame(course, lesson.course());
                demonstrate(lesson);
                if (!skip) {
                    click(controller, layout, layout.last());
                    assertEquals(PRACTICE, lesson.phase());
                    for (var demo : course.demo()) lesson.connect(demo.wire().from(), demo.wire().to());
                    assertEquals(PASSED, lesson.phase());
                }
                var history = List.copyOf(lesson.history());
                click(controller, layout, skip ? layout.first() : layout.last());
                if (SignalTutorials.next(course) != null) {
                    assertTrue(controller.active());
                    var next = controller.lesson();
                    assertEquals(INTRO, next.phase());
                    assertTrue(next.cue() > lesson.cue());
                    assertEquals(history, next.history().subList(0, history.size()));
                }
            }
            assertFalse(controller.active());
            controller.open(false, first);
            assertEquals(1, controller.lesson().history().size());
        }
    }

    private static void click(TutorialController controller, TutorialUi.Layout layout, TutorialUi.Box button) {
        int x = button.x() + button.w() / 2, y = button.y() + button.h() / 2;
        assertTrue(controller.click(x, y, 0, layout.width(), layout.height()));
        assertTrue(controller.release(x, y, 0));
    }
}
