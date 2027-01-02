package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import org.junit.jupiter.api.Test;

import java.util.List;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.graph.BlockNodeAllowances.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER;

/** 第 84–88 项共用数控齿轮箱入口。运动指令的反转按钮紧跟行程输入框。
 *  Entries 84–88 share CNC gearbox admission. Reverse follows the travel field on motion nodes. */
class GearboxTutorialTest {
    @Test
    void canvasAndLibraryBothRequireAGearbox() {
        for (var type : List.of(MOVE, ROTATE, WAIT, CLUTCH, ENCODER)) {
            var course = TutorialRegistry.builtIn(type);
            assertNotNull(course);
            TutorialGraphs.validate(course, type.id);
            for (boolean library : List.of(false, true)) {
                int id = library ? 0 : 7;
                assertNull(TutorialController.resolve(library, id, type, null, null));
                for (var host : List.of(BLUEPRINT, PROGRAM_COMPUTER, KINETIC_GAUGE, CONTROL_SEAT,
                        SENSOR, MONITOR, RADAR, SPEED_PROXY, TRANSMISSION, AMPLIFIER, SPEAKER))
                    assertNull(TutorialController.resolve(library, id, type, null, host::allows), host.hostKey());
                var target = TutorialController.resolve(library, id, type, null, CNC_GEARBOX::allows);
                assertSame(course, target.course());
                assertEquals(id, target.nodeId());
                assertEquals(library, target.library());
            }
        }
    }

    @Test
    void reverseHasItsOwnRowButNoParameterPin() {
        for (var type : List.of(MOVE, ROTATE)) {
            var node = new GraphNode(1, type, 0, 0);
            var controls = new TutorialPanelControls(node);
            assertTrue(controls.control(type.paramNames[0]).numeric());
            assertEquals(0, controls.control(type.paramNames[0]).slot());
            assertFalse(controls.control("rev").numeric());
            assertEquals(1, controls.control("rev").slot());
            assertEquals(EditAreaGeometry.rowY(0, 1), controls.bounds("rev").y());
            assertEquals(1, type.editableParamCount());
            assertEquals(2, node.inputs());
            assertEquals(1, TutorialGraphs.visibleInputs(node));
        }
    }

    @Test
    void skipReplayAndPracticeSeedTheSameWiringGraph() {
        checkPanel(MOVE, 1, 0);
        checkPanel(ROTATE, 90, 1);
        checkPanel(WAIT, 3);
        checkPanel(CLUTCH, 1);
    }

    private static void checkPanel(NodeType type, float... expected) {
        var course = TutorialRegistry.builtIn(type);
        var area = new TutorialUi.Layout(320, 240).canvas();
        var lesson = new TutorialLesson(course);
        var canvas = new TutorialCanvas(null, course);
        canvas.layout(area.x(), area.y(), area.w(), area.h());
        var panel = canvas.preview(lesson);
        assertTrue(panel.isIsolatedPreview());
        var defaults = new GraphNode(1, type, 0, 0).params;
        assertArrayEquals(defaults, panel.nodes.getFirst().params);
        lesson.expandPanel();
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
        assertArrayEquals(expected, panel.nodes.getFirst().params);
        lesson.advance();
        lesson.practice();
        assertArrayEquals(defaults, canvas.preview(lesson).nodes.getFirst().params);
        lesson.expandPanel();
        for (var goal : course.panel().goals()) {
            assertEquals(PANEL_PRACTICE, lesson.phase());
            canvas.preview(lesson);
            var point = canvas.attention(lesson, 0, 0, true);
            assertTrue(area.has(point.x(), point.y()));
            assertTrue(canvas.click(point.x(), point.y(), 0, lesson));
            assertEquals(PANEL_PRACTICE, lesson.phase());
            canvas.release(point.x(), point.y(), 0, lesson);
            if (goal.key().equals("rev")) continue;
            canvas.panelTyped('8', lesson);
            assertTrue(canvas.panelKey(GLFW_KEY_ENTER, 0, lesson));
            assertEquals(TutorialMotion.RETRY, lesson.motion());
            assertTrue(canvas.click(point.x(), point.y(), 0, lesson));
            canvas.release(point.x(), point.y(), 0, lesson);
            for (char ch : Integer.toString((int) goal.value()).toCharArray()) canvas.panelTyped(ch, lesson);
            assertEquals(PANEL_PRACTICE, lesson.phase());
            assertTrue(canvas.panelKey(GLFW_KEY_ENTER, 0, lesson));
        }
        assertEquals(PANEL_PASSED, lesson.phase(), type.id);
        assertArrayEquals(expected, canvas.preview(lesson).nodes.getFirst().params);
        lesson.advance();
        assertEquals(INTRO, lesson.phase());
        var graph = canvas.preview(lesson);
        assertNotSame(panel, graph);
        assertTrue(graph.isIsolatedPreview());
        var subject = graph.nodes.stream().filter(n -> n.type == type).findFirst().orElseThrow();
        assertArrayEquals(expected, subject.params);
    }
}
