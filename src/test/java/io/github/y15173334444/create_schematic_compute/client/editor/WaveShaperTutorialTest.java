package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Port;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Wire;
import io.github.y15173334444.create_schematic_compute.client.audio.AudioMixer;
import io.github.y15173334444.create_schematic_compute.graph.AudioBandsPort;
import io.github.y15173334444.create_schematic_compute.graph.AudioCurve;
import io.github.y15173334444.create_schematic_compute.graph.AudioRef;
import io.github.y15173334444.create_schematic_compute.graph.GraphEvaluator;
import io.github.y15173334444.create_schematic_compute.graph.NodeAdmission;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NoteEvent;
import io.github.y15173334444.create_schematic_compute.graph.PinType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.*;
import static org.junit.jupiter.api.Assertions.*;

/** 指南第 98 项。只求值示例图副本，混音结果留在内存中。
 *  Guide entry 98. Evaluate only preview copies and keep the mixer output in memory. */
class WaveShaperTutorialTest {
    private final TutorialLesson lesson = new TutorialLesson(TutorialRegistry.builtIn(WSHAPE));
    private final TutorialCanvas canvas = new TutorialCanvas(null, lesson.course());
    private final Wire audio = lesson.course().demo().getFirst().wire();
    private final AudioRef source = new AudioRef(List.of(new NoteEvent(0, 45, 80, 100, 0, 1)), 1.25f, true);
    private final AudioCurve.Curve curve = new AudioCurve.Curve(new float[]{0, .5f, 1}, new float[]{0, 1.5f, 1});

    @BeforeEach
    void playDemo() {
        assertSame(WaveShaperTutorial.COURSE, lesson.course());
        lesson.skipPanel();
        for (var line : lesson.course().intro()) lesson.advance();
        assertEquals(audio, lesson.demoWire());
        assertEquals("audio:sound", audio.from().pinId());
        assertEquals(new Port(lesson.course().target(), "audio:0"), audio.to());
        lesson.tick(TutorialLesson.DEMO_MS);
        assertEquals(RESULT, lesson.phase());
    }

    @Test
    void demoAndPracticePreserveTheEventAndShapeBothSigns() {
        var result = checkReadout();
        var lut = AudioCurve.bakeLut(result.waveCurves());
        assertEquals(1.5f, AudioCurve.evalLut(lut, .5f));

        // 将输出减半以避开峰值限幅。中间帧先整形再插值，(1 − 1.5) / 2 = −0.25。
        // Halve the output to avoid peak limiting. Interpolating the shaped pair gives (1 − 1.5) / 2 = −0.25.
        var mixer = new AudioMixer();
        mixer.schedule(0, new float[]{.5f, 1, -.5f, 0}, AudioMixer.SAMPLE_RATE, .5, .5f, 0, 0, false, lut);
        var frames = new float[10];
        mixer.render(frames, 5);
        assertEquals(AudioMixer.softClip(.75f), frames[0]);
        assertEquals(AudioMixer.softClip(-.125f), frames[6]);
        assertEquals(AudioMixer.softClip(-.75f), frames[8]);

        lesson.advance();
        lesson.practice();
        assertEquals(PRACTICE, lesson.phase());
        assertEquals("", lesson.readout());
        var disconnected = canvas.preview(lesson).copy();
        assertTrue(disconnected.connections.isEmpty());
        var eval = new GraphEvaluator(disconnected);
        eval.setAudioBands(new Band(source));
        eval.evaluate(List.of(), Map.of(), .05f);
        assertSame(AudioRef.EMPTY, eval.audioOut(disconnected.firstNodeIdOfType(WSHAPE), 0));
        lesson.connect(audio.from(), audio.to());
        assertEquals(PASSED, lesson.phase());
        assertEquals(result, checkReadout());
    }

    private AudioRef checkReadout() {
        assertEquals("±0.5 → ±1.5", lesson.readout());
        var result = evaluateBoth(canvas.preview(lesson).copy(), source);
        assertEquals(List.of(curve), result.waveCurves());
        return result;
    }

    @Test
    void upstreamCurveRunsFirstAndIdentityBypassesOnlyThisStage() {
        var half = new AudioCurve.Curve(new float[]{0, 1}, new float[]{0, .5f});
        var upstream = source.withWaveCurve(half);
        var result = evaluateBoth(canvas.preview(lesson).copy(), upstream);
        assertEquals(List.of(half, curve), result.waveCurves());
        assertEquals(1.5f, AudioCurve.evalLut(AudioCurve.bakeLut(result.waveCurves()), 1f));

        var bypass = canvas.preview(lesson).copy();
        var shape = bypass.findNode(bypass.firstNodeIdOfType(WSHAPE));
        shape.curveY = shape.curveX.clone();
        assertSame(upstream, evaluateBoth(bypass, upstream));
    }

    // 主图读取一个音频频段。子图先接内线推断音频类型，再由封装输入接收同一引用。
    // Read one band in the root. Wire the child first so its port infers audio before receiving the same ref.
    private AudioRef evaluateBoth(NodeGraph root, AudioRef upstream) {
        assertTrue(root.isIsolatedPreview());
        assertEquals(3, root.nodes.size());
        assertEquals(1, root.connections.size());
        assertEquals(.5f, root.findNode(root.firstNodeIdOfType(CONST)).params[0]);
        var bus = root.findNode(root.firstNodeIdOfType(BUS_IN));
        var shape = root.findNode(root.firstNodeIdOfType(WSHAPE));
        assertEquals("audio:0", shape.outputPinId(0));
        var child = root.copy();
        child.removeNode(child.firstNodeIdOfType(BUS_IN));
        var input = child.addNode(ENCAP_INPUT, 0, 0);
        int childShape = child.firstNodeIdOfType(WSHAPE);
        assertTrue(child.nodes.stream().allMatch(n -> NodeAdmission.allowedInSubGraph(n.type)));
        assertTrue(child.addConnectionWithPinIds(input.id, input.outputPinId(0), childShape, audio.to().pinId()));
        assertEquals(PinType.AUDIO, input.outputType(0));
        var box = root.addNode(ENCAPSULATION, 0, 0);
        box.subGraph = child;
        root.signalGraphChange();
        assertTrue(root.addConnectionWithPinIds(bus.id, audio.from().pinId(), box.id, box.inputPinId(0)));

        var eval = new GraphEvaluator(root);
        eval.setAudioBands(new Band(upstream));
        eval.evaluate(List.of(), Map.of(), .05f);
        assertSame(upstream, eval.audioOut(box.id, input.id, 0));
        assertEquals(0f, eval.getNodeOutput(shape.id, 0));
        assertEquals(0f, eval.getNodeOutput(box.id, childShape, 0));
        var result = eval.audioOut(shape.id, 0);
        var nested = eval.audioOut(box.id, childShape, 0);
        assertEquals(upstream.events(), result.events());
        assertEquals(upstream.gain(), result.gain());
        assertEquals(upstream.stopSignal(), result.stopSignal());
        assertEquals(result, nested);
        if (result == upstream) assertSame(upstream, nested);
        return result;
    }

    private record Band(AudioRef ref) implements AudioBandsPort {
        @Override public String bandKey(String channel, String band) { return channel + '\0' + band; }
        @Override public AudioRef get(String consumer, String key, long tick) {
            assertEquals("drive\0sound", key);
            return ref;
        }
        @Override public boolean publish(String key, AudioRef value, long tick, String owner) {
            throw new AssertionError("Unexpected publication " + key);
        }
    }
}
