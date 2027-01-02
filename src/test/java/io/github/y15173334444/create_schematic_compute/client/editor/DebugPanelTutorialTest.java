package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import org.junit.jupiter.api.Test;

import java.util.List;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.graph.BlockNodeAllowances.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.DEBUG_PROBE;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.DEBUG_SIGNAL_GEN;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER;

/** 指南第 89、90 项。调试课入口和手调练习。 / Guide entries 89 and 90. Debug lesson access and controls. */
class DebugPanelTutorialTest {
    @Test
    void canvasAndLibraryRespectTheFilterOnAllTwelveHosts() {
        for (var type : List.of(DEBUG_SIGNAL_GEN, DEBUG_PROBE)) {
            var course = TutorialRegistry.builtIn(type);
            assertNotNull(course);
            assertSame(InputTutorials.course(type), course);
            assertEquals(type.id, course.target());
            TutorialGraphs.validate(course, type.id);
            for (boolean library : List.of(false, true)) {
                int id = library ? 0 : 7;
                assertNull(TutorialController.resolve(library, id, type, null, null));
                assertNull(TutorialController.resolve(library, id, type, null, t -> t != type));
                for (var host : List.of(BLUEPRINT, PROGRAM_COMPUTER, CNC_GEARBOX, KINETIC_GAUGE, CONTROL_SEAT,
                        SENSOR, MONITOR, RADAR, SPEED_PROXY, TRANSMISSION, AMPLIFIER, SPEAKER)) {
                    assertTrue(host.allows(type), host.hostKey());
                    var target = TutorialController.resolve(library, id, type, null, host::allows);
                    assertNotNull(target, host.hostKey());
                    assertSame(course, target.course());
                    assertEquals(id, target.nodeId());
                    assertEquals(library, target.library());
                }
            }
        }
    }

    @Test
    void copyingTheScriptDoesNotGrantAccessToTheOtherDebugNode() {
        for (var type : List.of(DEBUG_SIGNAL_GEN, DEBUG_PROBE)) {
            var course = InputTutorials.course(type);
            var copy = new NodeTutorial(course.target(), course.nodes(), course.initial(), course.intro(),
                course.demo(), course.result(), course.practice(), course.scenes(), course.panel());
            assertEquals(course, copy);
            for (var spec : course.nodes()) {
                assertEquals(!spec.key().equals(course.target()), InputTutorials.helper(course, spec));
                assertFalse(InputTutorials.helper(copy, spec));
            }
            assertThrows(IllegalArgumentException.class, () -> TutorialGraphs.validate(copy, type.id));
        }
    }

    @Test
    void numericRowsAccountForTheTwoGeneratorModeButtons() {
        var generator = new TutorialPanelControls(new GraphNode(1, DEBUG_SIGNAL_GEN, 0, 0));
        checkField(generator, "speed", 2, 0);
        checkField(generator, "amplitude", 3, 1);
        checkField(new TutorialPanelControls(new GraphNode(1, DEBUG_PROBE, 0, 0)), "windowSize", 0, 0);
    }

    private static void checkField(TutorialPanelControls controls, String key, int row, int field) {
        var control = controls.control(key);
        assertTrue(control.numeric());
        assertEquals(row, control.slot());
        assertEquals(field, controls.fieldIndex(control));
        assertEquals(EditAreaGeometry.rowY(0, row), controls.bounds(key).y());
    }

    @Test
    void generatorDraftAndHitBoxFollowTheActualPreviewFields() throws Exception {
        EditPanelUploadRoundTripTest.bootstrapHeadlessGui();
        var graph = NodeGraph.isolatedPreview();
        var node = graph.addNode(DEBUG_SIGNAL_GEN, 0, 0);
        var controls = new TutorialPanelControls(node);
        for (var key : List.of("speed", "amplitude")) {
            var state = controls.state(graph);
            assertEquals(2, state.fields.size());
            int index = key.equals("speed") ? 0 : 1;
            var field = state.fields.get(index);
            field.setX(60 + 20 * index);
            field.setWidth(120);
            var box = controls.bounds(key);
            assertEquals(field.getX(), box.x());
            assertEquals(field.getWidth(), box.w());
            assertTrue(controls.press(box.x(), box.y(), key));
            controls.typed('7');
            assertEquals("7", controls.state(graph).fields.get(index).getValue());
            assertArrayEquals(new float[]{0, 0, .05f, 1, .5f}, node.params);
            controls.blur();
        }
    }

    @Test
    void skipReplayAndPracticeUseSeparatePanelAndWiringPreviews() {
        for (var layout : List.of(new TutorialUi.Layout(320, 240), new TutorialUi.Layout(854, 480))) {
            practice(layout.canvas(), DEBUG_SIGNAL_GEN, new float[]{0, 0, .05f, 1, .5f}, 0, 0, .25f, 2, .5f);
            practice(layout.canvas(), DEBUG_PROBE, new float[]{50, 1}, 5, 1);
        }
    }

    private static void practice(TutorialUi.Box area, NodeType type, float[] defaults, float... expected) {
        var course = InputTutorials.course(type);
        var lesson = new TutorialLesson(course);
        var canvas = new TutorialCanvas(null, course);
        canvas.layout(area.x(), area.y(), area.w(), area.h());
        var panel = canvas.preview(lesson);
        assertTrue(panel.isIsolatedPreview());
        var node = panel.nodes.getFirst();
        assertEquals(type, node.type);
        assertArrayEquals(defaults, node.params);
        if (type == DEBUG_SIGNAL_GEN) {
            assertArrayEquals(new float[]{0, .25f, .75f, 1}, node.curveX);
            assertArrayEquals(new float[]{0, 1, -1, 0}, node.curveY);
        }
        clickFocus(canvas, lesson, area);
        lesson.skipDemo();
        assertEquals(PANEL_RESULT, lesson.phase());
        assertArrayEquals(expected, canvas.preview(lesson).nodes.getFirst().params);
        lesson.replay();
        assertArrayEquals(defaults, canvas.preview(lesson).nodes.getFirst().params);
        for (var step : course.panel().demo()) {
            assertEquals(step.line().dialogue(), lesson.lineKey());
            lesson.tick(TutorialLesson.DEMO_MS);
            canvas.preview(lesson);
        }
        assertEquals(PANEL_RESULT, lesson.phase());
        assertArrayEquals(expected, node.params);
        lesson.advance();
        lesson.practice();
        assertArrayEquals(defaults, canvas.preview(lesson).nodes.getFirst().params);
        clickFocus(canvas, lesson, area);

        // 松开鼠标和键入均不提交，回车后才反馈。 / Only Enter commits the draft and triggers feedback.
        var keys = type == DEBUG_SIGNAL_GEN ? List.of("speed", "amplitude") : List.of("windowSize");
        assertEquals(keys, course.panel().goals().stream().map(NodeTutorial.Goal::key).toList());
        for (String key : keys) {
            int slot = List.of(type.paramNames).indexOf(key);
            for (float value : new float[]{9, expected[slot]}) {
                float before = node.params[slot];
                clickFocus(canvas, lesson, area);
                for (char ch : GraphEditor.ff3Faithful(value).toCharArray()) canvas.panelTyped(ch, lesson);
                assertEquals(PANEL_PRACTICE, lesson.phase());
                assertEquals(before, node.params[slot]);
                assertTrue(canvas.panelKey(GLFW_KEY_ENTER, 0, lesson));
                assertEquals(value, node.params[slot]);
                assertEquals(value == expected[slot] ? TutorialMotion.CORRECT : TutorialMotion.RETRY, lesson.motion());
            }
        }
        assertEquals(PANEL_PASSED, lesson.phase());
        assertArrayEquals(expected, node.params);
        lesson.advance();
        var graph = canvas.preview(lesson);
        assertTrue(graph.isIsolatedPreview());
        assertNotSame(panel, graph);
        var subject = graph.nodes.stream().filter(n -> n.type == type).findFirst().orElseThrow();
        assertNotSame(node, subject);
        assertArrayEquals(expected, subject.params);
        if (type == DEBUG_SIGNAL_GEN) {
            assertNotSame(node.curveX, subject.curveX);
            assertNotSame(node.curveY, subject.curveY);
            assertArrayEquals(node.curveX, subject.curveX);
            assertArrayEquals(node.curveY, subject.curveY);
        }
    }

    private static void clickFocus(TutorialCanvas canvas, TutorialLesson lesson, TutorialUi.Box area) {
        var point = canvas.attention(lesson, 0, 0, true);
        assertTrue(area.has(point.x(), point.y()));
        assertTrue(canvas.click(point.x(), point.y(), 0, lesson));
        canvas.release(point.x(), point.y(), 0, lesson);
    }
}
