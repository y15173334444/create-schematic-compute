package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Port;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Wire;
import io.github.y15173334444.create_schematic_compute.graph.AudioBandsPort;
import io.github.y15173334444.create_schematic_compute.graph.AudioCurve;
import io.github.y15173334444.create_schematic_compute.graph.AudioRef;
import io.github.y15173334444.create_schematic_compute.graph.GraphEvaluator;
import io.github.y15173334444.create_schematic_compute.graph.GraphOp;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NoteEvent;
import io.github.y15173334444.create_schematic_compute.graph.OpExecutor;
import io.github.y15173334444.create_schematic_compute.graph.PinType;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.graph.ChannelLayout.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.*;
import static org.junit.jupiter.api.Assertions.*;

/** 指南第 99 项。只在隔离图副本中求值，核对每个声道的静音示例。
 *  Guide entry 99. Evaluate isolated copies to check each channel in the silent example. */
class ChannelSplitTutorialTest {
    private static final Wire FEED = new Wire(BUS_IN.id, "audio:sound", CHANNEL.id, "audio:0");
    private static final Port SHAPER = new Port(WSHAPE.id, "audio:0");
    private static final Port CENTER = new Port(CHANNEL.id, "audio:c");
    private static final AudioRef SOURCE = new AudioRef(List.of(new NoteEvent(0, 45, 100, 100, 0, 1)), 1.25f, true)
        .withWaveCurve(new AudioCurve.Curve(new float[]{0, 1}, new float[]{0, .5f}));
    private final TutorialLesson lesson = new TutorialLesson(TutorialRegistry.builtIn(CHANNEL));
    private final TutorialCanvas canvas = new TutorialCanvas(null, lesson.course());

    @BeforeEach
    void startWiring() {
        assertSame(ChannelSplitTutorial.COURSE, lesson.course());
        var panel = lesson.course().panel();
        assertEquals(1, panel.demo().size());
        assertEquals("layout", panel.demo().getFirst().key());
        assertEquals(SURROUND_5_1, panel.demo().getFirst().value());
        assertEquals(1, panel.goals().size());
        assertEquals("layout", panel.goals().getFirst().key());
        assertEquals(SURROUND_5_1, panel.goals().getFirst().value());
        lesson.skipPanel();
        for (var line : lesson.course().intro()) lesson.advance();
        assertEquals(Map.of(FEED.to(), FEED.from()), lesson.connections());
        assertEquals(new Wire(CENTER, SHAPER), lesson.demoWire());
    }

    @Test
    void onlyCenterPassesAndEachReadoutMatchesTheSelectedOutput() {
        lesson.tick(TutorialLesson.DEMO_MS);
        assertEquals(RESULT, lesson.phase());
        checkReadout("c", "C = 1");
        lesson.advance();
        lesson.practice();
        var silent = Map.of("l", "L = 0", "r", "R = 0", "sub", "SUB = 0", "ls", "LS = 0", "rs", "RS = 0");
        for (String name : silent.keySet()) {
            lesson.connect(new Port(CHANNEL.id, "audio:" + name), SHAPER);
            assertEquals(PRACTICE, lesson.phase());
            assertEquals(TutorialMotion.RETRY, lesson.motion());
            checkReadout(name, silent.get(name));
            lesson.disconnect(SHAPER);
            assertEquals("", lesson.readout());
            assertEquals(1, canvas.preview(lesson).connections.size());
        }
        lesson.connect(CENTER, SHAPER);
        assertEquals(PASSED, lesson.phase());
        checkReadout("c", "C = 1");
    }

    // 总线留在主图。子图先接内线，让封装输入推断出音频类型。
    // Keep the bus in the root. Wire the inner port first to infer its audio type.
    private void checkReadout(String name, String expected) {
        assertEquals(expected, lesson.readout());
        var root = canvas.preview(lesson).copy();
        assertTrue(root.isIsolatedPreview());
        assertEquals(3, root.nodes.size());
        var split = root.findNode(root.firstNodeIdOfType(CHANNEL));
        assertEquals(SURROUND_5_1, split.params[0]);
        assertEquals(List.of("l", "r", "c", "sub", "ls", "rs"), split.signalBands);
        var child = root.copy();
        child.removeNode(child.firstNodeIdOfType(BUS_IN));
        var input = child.addNode(ENCAP_INPUT, 0, 0);
        int nested = child.firstNodeIdOfType(CHANNEL);
        assertTrue(child.addConnectionWithPinIds(input.id, input.outputPinId(0), nested, FEED.to().pinId()));
        assertEquals(PinType.AUDIO, input.outputType(0));
        var box = root.addNode(ENCAPSULATION, 0, 0);
        box.subGraph = child;
        root.signalGraphChange();
        int bus = root.firstNodeIdOfType(BUS_IN);
        assertTrue(root.addConnectionWithPinIds(bus, FEED.from().pinId(), box.id, box.inputPinId(0)));

        var eval = evaluate(root);
        assertSame(SOURCE, eval.audioOut(box.id, input.id, 0));
        int pin = split.outputPinIndex("audio:" + name);
        var route = eval.audioOut(split.id, pin);
        assertEquals(0f, eval.getNodeOutput(split.id, pin));
        assertEquals(0f, eval.getNodeOutput(box.id, nested, pin));
        assertSame(route, eval.audioOut(root.firstNodeIdOfType(WSHAPE), 0));
        assertEquals(route, eval.audioOut(box.id, nested, pin));
        assertSame(eval.audioOut(box.id, nested, pin), eval.audioOut(box.id, child.firstNodeIdOfType(WSHAPE), 0));
        assertEquals(SOURCE.gain(), route.gain());
        assertTrue(route.stopSignal());
        assertEquals(SOURCE.waveCurves(), route.waveCurves());
        assertEquals(name.equals("c") ? SOURCE.events() : List.of(), route.events());
    }

    @Test
    void layoutChangesFollowTheSurroundPinUntilItDisappears() {
        var graph = canvas.preview(lesson).copy();
        int split = graph.firstNodeIdOfType(CHANNEL), shape = graph.firstNodeIdOfType(WSHAPE);
        layout(graph, split, QUAD);
        assertTrue(graph.addConnectionWithPinIds(split, "audio:ls", shape, SHAPER.pinId()));
        assertEquals(2, graph.connections.getLast().fromPin);
        layout(graph, split, SURROUND_5_1);
        assertEquals("audio:ls", graph.connections.getLast().fromPinId);
        assertEquals(4, graph.connections.getLast().fromPin);
        var surround = evaluate(graph);
        assertSame(surround.audioOut(split, 4), surround.audioOut(shape, 0));

        layout(graph, split, STEREO);
        assertFalse(graph.hasInputConnection(shape, 0));
        assertTrue(graph.hasInputConnection(split, 0));
        var stereo = evaluate(graph);
        for (int i = 0; i < 2; i++) {
            var side = stereo.audioOut(split, i);
            assertEquals(Math.sqrt(.5), side.events().getFirst().gain(), 1e-6);
            assertEquals(SOURCE.gain(), side.gain());
        }
        layout(graph, split, MIX);
        assertSame(SOURCE, evaluate(graph).audioOut(split, 0));
    }

    private static void layout(NodeGraph graph, int split, int preset) {
        OpExecutor.apply(graph, GraphOp.setParam(BlockPos.ZERO, -1, split, 0, preset, UUID.randomUUID()), false);
    }

    private static GraphEvaluator evaluate(NodeGraph graph) {
        var eval = new GraphEvaluator(graph);
        eval.setAudioBands(new Band());
        eval.evaluate(List.of(), Map.of(), .05f);
        return eval;
    }

    private static final class Band implements AudioBandsPort {
        @Override public String bandKey(String channel, String band) { return channel + '\0' + band; }
        @Override public AudioRef get(String consumer, String key, long tick) {
            assertEquals("drive\0sound", key);
            return SOURCE;
        }
        @Override public boolean publish(String key, AudioRef value, long tick, String owner) {
            throw new AssertionError("Unexpected publication " + key);
        }
    }
}
