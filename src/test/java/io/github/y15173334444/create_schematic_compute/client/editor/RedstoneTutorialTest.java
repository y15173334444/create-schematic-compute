package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Port;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Wire;
import io.github.y15173334444.create_schematic_compute.graph.FreqItems;
import io.github.y15173334444.create_schematic_compute.graph.GraphEvaluator;
import io.github.y15173334444.create_schematic_compute.graph.GraphEvaluator.InputSource;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Items;
import net.neoforged.fml.loading.LoadingModList;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static io.github.y15173334444.create_schematic_compute.client.editor.InputTutorials.IN;
import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.*;
import static org.junit.jupiter.api.Assertions.*;

/** 指南第 2、3 项。只在示例图副本上求值，核对课堂的预设读数。
 *  Guide entries 2 and 3. Check scripted readings by evaluating copies of the examples. */
class RedstoneTutorialTest {
    private static final Port SIGNAL = new Port(REDSTONE_IN.id, "float:0");
    private static final Port TRANSMITTER = new Port(REDSTONE_OUT.id, "float:0");
    private static final Port LEVEL = new Port("level", "float:0");

    // 为真实物品初始化注册表，无需启动游戏。 / Bootstrap registries for real items without launching a game.
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        if (LoadingModList.get() == null)
            LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
    }

    @Test
    void inputProbePlaysAllFiveTicksAndClearsOnReplayAndPractice() {
        var lesson = new TutorialLesson(InputTutorials.course(REDSTONE_IN));
        var canvas = openWiring(lesson);
        checkEmptyProbe(canvas, lesson);
        demonstrate(lesson, SIGNAL, IN);
        checkTrace(canvas, lesson);
        lesson.replay();
        checkEmptyProbe(canvas, lesson);
        lesson.skipDemo();
        checkTrace(canvas, lesson);
        startPractice(lesson);
        checkEmptyProbe(canvas, lesson);

        var pin = canvas.pinCenter(IN, true);
        assertTrue(canvas.click(pin.x(), pin.y(), 0, lesson));
        canvas.release(pin.x(), pin.y(), 0, lesson);
        assertEquals(lesson.course().practice().invalid(), lesson.lineKey());
        assertEquals(TutorialMotion.RETRY, lesson.motion());
        checkEmptyProbe(canvas, lesson);
        drag(canvas, lesson, SIGNAL, IN);
        assertEquals(PASSED, lesson.phase());
        assertEquals(TutorialMotion.CORRECT, lesson.motion());
        checkTrace(canvas, lesson);
    }

    private static void checkEmptyProbe(TutorialCanvas canvas, TutorialLesson lesson) {
        var graph = canvas.preview(lesson);
        assertTrue(graph.connections.isEmpty());
        assertEquals("", lesson.readout());
        assertEquals(0, node(graph, DEBUG_PROBE).probeCount);
    }

    private static void checkTrace(TutorialCanvas canvas, TutorialLesson lesson) {
        assertEquals(Map.of(IN, SIGNAL), lesson.connections());
        assertEquals("0 → 4 → 8 → 15 → 0", lesson.readout());
        var graph = canvas.preview(lesson);
        var chart = node(graph, DEBUG_PROBE);
        var copy = graph.copy();
        var receiver = node(copy, REDSTONE_IN);
        var probe = node(copy, DEBUG_PROBE);
        long key = ironAndGold(receiver);
        var eval = new GraphEvaluator(copy);
        int[] samples = {0, 4, 8, 15, 0};
        assertEquals(samples.length, chart.probeCount);
        for (int i = 0; i < samples.length; i++) {
            eval.evaluate(List.of(new InputSource(key, samples[i])), Map.of(), .05f);
            assertEquals((float) samples[i], eval.getNodeOutput(receiver.id, 0));
            assertEquals((float) samples[i], eval.getNodeOutput(probe.id, 0));
            int index = Math.floorMod(chart.probeHead - chart.probeCount + i, chart.probeHistory.length);
            assertEquals((float) samples[i], chart.probeHistory[index], "tick " + i);
        }
    }

    @Test
    void outputShowsTransmittedStrengthAndLetsThePlayerCutBothWrongWires() {
        var lesson = new TutorialLesson(BasicTutorials.REDSTONE_OUTPUT);
        var canvas = openWiring(lesson);
        assertNull(canvas.output(TRANSMITTER));
        checkOutput(canvas, lesson, null, 0, 0);
        demonstrate(lesson, LEVEL, TRANSMITTER);
        checkOutput(canvas, lesson, LEVEL, 7.5f, 8);
        startPractice(lesson);
        checkOutput(canvas, lesson, null, 0, 0);

        record Attempt(String key, float raw, int strength) {}
        for (var attempt : List.of(new Attempt("negative", -3, 0), new Attempt("high", 18, 15))) {
            var source = new Port(attempt.key(), "float:0");
            drag(canvas, lesson, source, TRANSMITTER);
            assertEquals(PRACTICE, lesson.phase());
            assertEquals(TutorialMotion.RETRY, lesson.motion());
            checkOutput(canvas, lesson, source, attempt.raw(), attempt.strength());
            drag(canvas, lesson, LEVEL, TRANSMITTER);
            assertEquals(lesson.course().practice().occupied(), lesson.lineKey());
            checkOutput(canvas, lesson, source, attempt.raw(), attempt.strength());
            var input = canvas.pinCenter(TRANSMITTER, true);
            assertTrue(canvas.deleteHovered(input.x(), input.y(), lesson));
            checkOutput(canvas, lesson, null, 0, 0);
        }
        drag(canvas, lesson, LEVEL, TRANSMITTER);
        assertEquals(PASSED, lesson.phase());
        assertEquals(TutorialMotion.CORRECT, lesson.motion());
        checkOutput(canvas, lesson, LEVEL, 7.5f, 8);
    }

    private static void checkOutput(TutorialCanvas canvas, TutorialLesson lesson, Port source, float raw, int expected) {
        assertEquals(source, lesson.source(TRANSMITTER));
        assertEquals(Integer.toString(expected), lesson.readout());
        var copy = canvas.preview(lesson).copy();
        assertEquals(source == null ? 0 : 1, copy.connections.size());
        var sender = node(copy, REDSTONE_OUT);
        var eval = new GraphEvaluator(copy);
        var results = eval.evaluate(List.of(), Map.of(), .05f);
        assertEquals(raw, eval.getNodeInput(sender.id, 0));
        assertEquals(1, results.size());
        var sent = results.getFirst();
        assertEquals(ironAndGold(sender), FreqItems.freqKey(sent.freq1(), sent.freq2()));
        assertEquals(expected, sent.signal());
    }

    @Test
    void roundedOutputReachesOnlyTheMatchingOrderedPair() {
        var output = new TutorialLesson(BasicTutorials.REDSTONE_OUTPUT);
        var sender = openWiring(output);
        demonstrate(output, LEVEL, TRANSMITTER);
        var original = sender.preview(output);
        var source = original.copy();
        var input = new TutorialLesson(InputTutorials.course(REDSTONE_IN));
        var receiver = openWiring(input);
        demonstrate(input, SIGNAL, IN);
        var sink = receiver.preview(input).copy();
        var probe = node(sink, DEBUG_PROBE);
        var tx = new GraphEvaluator(source);
        var rx = new GraphEvaluator(sink);

        // 交接求值器的收发记录，不访问世界或 Create 网络。
        // Pass the two evaluators' records across the boundary without a world or a Create network.
        var sent = tx.evaluate(List.of(), Map.of(), .05f).getFirst();
        long key = FreqItems.freqKey(sent.freq1(), sent.freq2());
        long reversed = FreqItems.freqKey(sent.freq2(), sent.freq1());
        assertNotEquals(key, reversed);
        var other = new InputSource(reversed, 15);
        rx.evaluate(List.of(other, new InputSource(key, sent.signal())), Map.of(), .05f);
        assertEquals(8f, rx.getNodeOutput(probe.id, 0));
        rx.evaluate(List.of(other), Map.of(), .05f);
        assertEquals(0f, rx.getNodeOutput(probe.id, 0));

        // 比较 7.5 和略小于 7.5 的浮点数，区分四舍五入、截断和向上取整。
        // Compare 7.5 with its predecessor to distinguish rounding from truncation and ceiling.
        var level = source.findNode(source.connections.getFirst().fromId);
        level.params[0] = Math.nextDown(7.5f);
        assertEquals(7, tx.evaluate(List.of(), Map.of(), .05f).getFirst().signal());
        assertEquals(7.5f, original.findNode(original.connections.getFirst().fromId).params[0]);
    }

    private static long ironAndGold(GraphNode node) {
        assertEquals(2, node.itemParams.length);
        assertTrue(node.itemParams[0].is(Items.IRON_INGOT));
        assertTrue(node.itemParams[1].is(Items.GOLD_INGOT));
        return FreqItems.freqKey(node.itemParams);
    }

    private static GraphNode node(NodeGraph graph, NodeType type) {
        return graph.nodes.stream().filter(n -> n.type == type).findFirst().orElseThrow();
    }

    private static TutorialCanvas openWiring(TutorialLesson lesson) {
        var course = lesson.course();
        TutorialGraphs.validate(course, course.target());
        var canvas = new TutorialCanvas(null, course);
        var area = new TutorialUi.Layout(320, 240).canvas();
        canvas.layout(area.x(), area.y(), area.w(), area.h());
        lesson.skipPanel();
        assertEquals(INTRO, lesson.phase());
        assertTrue(lesson.connections().isEmpty());
        assertTrue(canvas.preview(lesson).isIsolatedPreview());
        return canvas;
    }

    private static void demonstrate(TutorialLesson lesson, Port from, Port to) {
        for (var line : lesson.course().intro()) lesson.advance();
        assertEquals(new Wire(from, to), lesson.demoWire());
        lesson.tick(TutorialLesson.DEMO_MS);
        assertEquals(RESULT, lesson.phase());
    }

    private static void startPractice(TutorialLesson lesson) {
        lesson.advance();
        assertEquals(INVITE, lesson.phase());
        lesson.practice();
        assertEquals(PRACTICE, lesson.phase());
    }

    private static void drag(TutorialCanvas canvas, TutorialLesson lesson, Port from, Port to) {
        var start = canvas.pinCenter(from, false);
        var end = canvas.pinCenter(to, true);
        assertTrue(canvas.click(start.x(), start.y(), 0, lesson));
        assertTrue(canvas.dragging());
        canvas.release(end.x(), end.y(), 0, lesson);
        assertFalse(canvas.dragging());
    }
}
