package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Port;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Wire;
import io.github.y15173334444.create_schematic_compute.graph.GraphEvaluator;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.RuntimeState;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import java.util.HashMap;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.*;
import static org.junit.jupiter.api.Assertions.*;

/** 指南第 96 项。逐拍核对暂停、续播、完成脉冲和保持高电平时的读数。
 *  Guide entry 96. Check pause, resume, the completion pulse and the held play input tick by tick. */
class MusicTutorialTest {
    private static final Port PROBE = new Port("probe", "float:0");
    private static final List<String> ROWS = List.of("play", "playing", "head", "seconds", "done");
    private static final float[][] SAMPLES = {
        {1, 0, 1, 1, 1},
        {1, 0, 1, 0, 0},
        {1, 1, 2, 3, 3},
        {.05f, .05f, .1f, .15f, .15f},
        {0, 0, 0, 1, 0}
    };

    private static TutorialLesson practice() {
        var lesson = new TutorialLesson(InputTutorials.course(MUSIC));
        assertEquals(PANEL_OPEN, lesson.phase());
        lesson.skipPanel();
        for (var line : lesson.course().intro()) lesson.advance();
        assertEquals(new Wire(new Port(MUSIC.id, "float:4"), PROBE), lesson.demoWire());
        lesson.skipDemo();
        lesson.advance();
        lesson.practice();
        assertEquals(PRACTICE, lesson.phase());
        return lesson;
    }

    @Test
    void audioCannotFeedTheNumericProbe() {
        var lesson = practice();
        var audio = new Port(MUSIC.id, "audio:0");
        lesson.connect(audio, PROBE);
        assertEquals(PRACTICE, lesson.phase());
        assertTrue(lesson.connections().isEmpty());
        assertNull(InputTutorials.table(lesson.course()).current(lesson));
        var playing = new Port(MUSIC.id, "float:1");
        lesson.connect(playing, PROBE);
        lesson.connect(audio, PROBE);
        assertEquals(TutorialUi.PREFIX + "line.music.audio", lesson.lineKey());
        assertEquals(playing, lesson.source(PROBE));
        assertEquals(1, InputTutorials.table(lesson.course()).current(lesson).selected());
    }

    @TestFactory
    Stream<DynamicTest> everyStatusPinMatchesBothGraphsAndTheProbe() {
        return IntStream.range(1, MUSIC.outputs).mapToObj(pin ->
            DynamicTest.dynamicTest("music float:" + pin, () -> verifySamples(pin)));
    }

    private static void verifySamples(int pin) {
        var lesson = practice();
        var output = new Port(MUSIC.id, "float:" + pin);
        lesson.connect(output, PROBE);
        assertEquals(pin == 4 ? PASSED : PRACTICE, lesson.phase());
        var table = InputTutorials.table(lesson.course()).current(lesson);
        assertEquals("step", table.heading());
        assertEquals(pin, table.selected());
        String readout = switch (pin) {
            case 1 -> "1 → 0 → 1 → 0";
            case 2 -> "NBS  1 → 2 → 3";
            case 3 -> "s  0.05 → 0.1 → 0.15";
            case 4 -> "0 → 1 → 0";
            default -> throw new AssertionError(pin);
        };
        assertEquals(readout, lesson.readout());
        assertEquals(ROWS, table.rows().stream().map(InputTutorials.Row::name).toList());
        for (var row : table.rows()) assertEquals(5, row.cells().size());

        var preview = new TutorialCanvas(null, lesson.course()).preview(lesson);
        assertTrue(preview.isIsolatedPreview());
        assertEquals(2, preview.nodes.size());
        assertEquals(1, preview.connections.size());
        var wire = preview.connections.getFirst();
        assertEquals(output.pinId(), wire.fromPinId);
        assertEquals(PROBE.pinId(), wire.toPinId);
        var music = preview.findNode(wire.fromId);
        var trace = preview.findNode(wire.toId);
        assertEquals(MUSIC, music.type);
        assertEquals(DEBUG_PROBE, trace.type);
        assertEquals(0, music.song.noteCount());
        assertArrayEquals(new float[]{0, 1, 0}, music.params);
        assertEquals(5, trace.probeCount);

        var graph = preview.copy();
        var child = preview.copy();
        var play = addSilentFixture(graph);
        var childPlay = addSilentFixture(child);
        var box = graph.addNode(ENCAPSULATION, 0, 0);
        box.subGraph = child;
        int source = graph.firstNodeIdOfType(MUSIC), childSource = child.firstNodeIdOfType(MUSIC);
        int probe = graph.firstNodeIdOfType(DEBUG_PROBE), childProbe = child.firstNodeIdOfType(DEBUG_PROBE);
        var eval = new GraphEvaluator(graph);
        var state = new RuntimeState();
        eval.restoreSubState(state);
        eval.setAudioTransports(new HashMap<>());
        for (int i = 0; i < SAMPLES[0].length; i++) {
            play.params[0] = childPlay.params[0] = SAMPLES[0][i];
            eval.evaluate(List.of(), state.pidState, .05f);
            assertTrue(eval.audioOut(source, 0).events().isEmpty());
            assertTrue(eval.audioOut(box.id, childSource, 0).events().isEmpty());
            for (int row = 0; row < ROWS.size(); row++) {
                String label = ROWS.get(row) + " tick " + (i + 1);
                float expected = SAMPLES[row][i];
                assertEquals(expected, Float.parseFloat(table.rows().get(row).cells().get(i)), label);
                assertEquals(expected, row == 0 ? eval.getNodeInput(source, 0) : eval.getNodeOutput(source, row), label);
                if (row > 0) assertEquals(expected, eval.getNodeOutput(box.id, childSource, row), label);
            }
            float sample = SAMPLES[pin][i];
            assertEquals(sample, eval.getNodeInput(probe, 0));
            assertEquals(sample, eval.getNodeOutput(probe, 0));
            assertEquals(sample, eval.getNodeOutput(box.id, childProbe, 0));
            int index = Math.floorMod(trace.probeHead - trace.probeCount + i, trace.probeHistory.length);
            assertEquals(sample, trace.probeHistory[index], "probe tick " + (i + 1));
        }
        assertEquals(0, music.song.noteCount());
    }

    // 曲长由末刻决定。仅在测试副本的静音层放一个零力度占位，三刻恰好走三拍。
    // Length follows the last tick. A muted, zero-velocity marker in the test copy gives three ticks in three steps.
    private static GraphNode addSilentFixture(NodeGraph graph) {
        var music = graph.findNode(graph.firstNodeIdOfType(MUSIC));
        music.song.tempo = 2000;
        music.song.layers.getFirst().muted = true;
        music.song.putNote(2, 0, 0, 0, 0, 100, 0);
        assertEquals(3, music.song.computeLength());
        var play = graph.addNode(CONST, 0, 0);
        assertTrue(graph.addConnectionWithPinIds(play.id, "float:0", music.id, "float:0"));
        return play;
    }
}
