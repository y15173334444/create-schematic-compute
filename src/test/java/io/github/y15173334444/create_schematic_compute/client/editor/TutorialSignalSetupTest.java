package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

import java.util.List;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.DEMO_MS;
import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.*;
import static io.github.y15173334444.create_schematic_compute.graph.PinType.*;
import static org.junit.jupiter.api.Assertions.*;

/** 单节点命名演示不需要客户端或真实频道。 / A single-node setup needs no client or live channel. */
class TutorialSignalSetupTest {
    private static final List<NodeType> TYPES = List.of(PRIVATE_IN, PRIVATE_OUT, BUS_IN, BUS_OUT);
    private static final List<String> BANDS = List.of("rpm", "temp", "axis", "sound");
    private static final TutorialUi.Box AREA = new TutorialUi.Layout(320, 240).canvas();

    @Test
    void triangleFollowsCameraAndOnlyCompleteNamesReceiveDeclarations() {
        for (var type : TYPES) {
            var lesson = new TutorialLesson(TutorialRegistry.builtIn(type));
            var panel = new TutorialSignalSetup(null, type);
            panel.layout(AREA);
            var graph = panel.sync(lesson);
            assertTrue(graph.isIsolatedPreview());
            assertTrue(graph.connections.isEmpty());
            assertEquals(1, graph.nodes.size());
            var node = graph.nodes.getFirst();
            assertEquals(type, node.type);
            assertEquals(PANEL_OPEN, lesson.phase());
            assertEquals("", node.signalName);

            var before = panel.attention();
            panel.click(10, 40, 0, lesson);
            panel.drag(4, 47, 0, -6, 7);
            panel.release(4, 47, 0, lesson);
            assertEquals(before.x() - 6, panel.attention().x());
            panel.zoom(90, 120, -1, false);
            panel.zoom(90, 120, .9, true);
            var arrow = panel.attention();
            assertTrue(AREA.has(arrow.x(), arrow.y()));
            panel.click(arrow.x(), arrow.y(), 0, lesson);
            panel.release(arrow.x(), arrow.y(), 0, lesson);
            assertEquals(PANEL_DEMO, lesson.phase());

            lesson.tick(DEMO_MS * 4 / 10);
            panel.sync(lesson);
            String expected = type == BUS_IN || type == BUS_OUT ? "drive" : "rpm";
            assertFalse(node.signalName.isEmpty());
            assertTrue(expected.startsWith(node.signalName));
            assertNotEquals(expected, node.signalName);
            assertTrue(node.signalBands.isEmpty());
            if (type == PRIVATE_IN || type == PRIVATE_OUT) assertEquals(List.of(EMPTY), node.bandTypes);

            lesson.tick(DEMO_MS / 2);
            panel.sync(lesson);
            assertEquals(expected, node.signalName);
            assertEquals(type == BUS_IN ? BANDS : List.of(), node.signalBands);
            assertEquals(switch (type) {
                case PRIVATE_IN -> List.of(FLOAT);
                case PRIVATE_OUT -> List.of(EMPTY);
                case BUS_IN -> List.of(FLOAT, FLOAT, VEC3, AUDIO);
                default -> List.of();
            }, node.bandTypes);
        }
    }

    @Test
    void eachPlusCreatesOneUnwiredBandAndTypingCannotEditTheExample() {
        var lesson = new TutorialLesson(TutorialRegistry.builtIn(BUS_OUT));
        var panel = new TutorialSignalSetup(null, BUS_OUT);
        panel.layout(AREA);
        lesson.advance();
        lesson.tick(DEMO_MS);
        var node = panel.sync(lesson).nodes.getFirst();
        for (int i = 0; i < BANDS.size(); i++) {
            var plus = panel.attention();
            assertTrue(AREA.has(plus.x(), plus.y()));
            panel.click(plus.x(), plus.y(), 0, lesson);
            panel.release(plus.x(), plus.y(), 0, lesson);
            assertEquals(i, node.bandCount());

            lesson.tick(DEMO_MS * 3 / 10);
            panel.sync(lesson);
            assertEquals("band_" + i, node.signalBands.get(i));
            assertEquals(EMPTY, node.inputType(i));
            var field = panel.attention();
            assertTrue(field.x() > plus.x());
            assertTrue(AREA.has(field.x(), field.y()));
            panel.click(field.x(), field.y(), 0, lesson);
            panel.release(field.x(), field.y(), 0, lesson);
            panel.typed('X', lesson);
            assertFalse(panel.key(GLFW.GLFW_KEY_ENTER, 0, lesson));
            assertEquals("band_" + i, node.signalBands.get(i));

            lesson.tick(DEMO_MS * 3 / 10);
            panel.sync(lesson);
            var partial = node.signalBands.get(i);
            assertFalse(partial.isEmpty());
            assertTrue(BANDS.get(i).startsWith(partial));
            assertNotEquals(BANDS.get(i), partial);
            lesson.tick(DEMO_MS * 4 / 10);
            panel.sync(lesson);
            assertEquals(BANDS.subList(0, i + 1), node.signalBands);
            assertEquals(node.bandCount(), node.bandTypes.size());
            assertTrue(node.bandTypes.stream().allMatch(t -> t == EMPTY));
        }
        assertEquals(PANEL_RESULT, lesson.phase());
    }

    @Test
    void skipAndReplayReconstructTheSameSetupBeforeWiringWithoutPractice() {
        for (var type : TYPES) {
            var course = TutorialRegistry.builtIn(type);
            var lesson = new TutorialLesson(course);
            var canvas = new TutorialCanvas(null, course);
            canvas.layout(AREA.x(), AREA.y(), AREA.w(), AREA.h());
            var graph = canvas.preview(lesson);
            var node = graph.nodes.getFirst();
            var lines = TutorialSignalSetup.lines(type);
            lesson.advance();
            lesson.skipDemo();
            canvas.preview(lesson);
            assertEquals(PANEL_RESULT, lesson.phase());
            assertEquals(lines.getLast().dialogue(), lesson.lineKey());
            assertEquals(type == BUS_IN || type == BUS_OUT ? BANDS : List.of(), node.signalBands);
            var types = List.copyOf(node.bandTypes);
            lesson.replay();
            canvas.preview(lesson);
            assertEquals("", node.signalName);
            assertTrue(node.signalBands.isEmpty());
            assertTrue(node.bandTypes.stream().allMatch(t -> t == EMPTY));

            lesson.tick(DEMO_MS * (lines.size() - 2));
            canvas.preview(lesson);
            assertEquals(PANEL_RESULT, lesson.phase());
            assertEquals(types, node.bandTypes);
            assertEquals(type == BUS_IN || type == BUS_OUT ? "drive" : "rpm", node.signalName);
            lesson.advance();
            assertEquals(INTRO, lesson.phase());
            assertNotSame(graph, canvas.preview(lesson));
        }
    }
}
