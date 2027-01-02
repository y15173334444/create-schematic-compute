package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Feedback;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Port;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Wire;
import io.github.y15173334444.create_schematic_compute.graph.AudioBandsPort;
import io.github.y15173334444.create_schematic_compute.graph.AudioRef;
import io.github.y15173334444.create_schematic_compute.graph.GraphEvaluator;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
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

/** 指南第 97 项。只对预览图副本求值，核对静音课中每个算式的力度与增益。
 *  Guide entry 97. Evaluate only preview copies to check the level and gain in each silent example. */
class AmplifierTutorialTest {
    private final TutorialLesson lesson = new TutorialLesson(TutorialRegistry.builtIn(AMP));
    private final TutorialCanvas canvas = new TutorialCanvas(null, lesson.course());
    private final Wire audio = lesson.course().demo().getFirst().wire();
    private final Wire gain = lesson.course().demo().getLast().wire();

    @BeforeEach
    void startWiring() {
        lesson.skipPanel();
        for (var line : lesson.course().intro()) lesson.advance();
        assertEquals(DEMO, lesson.phase());
        assertEquals(audio, lesson.demoWire());
        assertEquals("audio:sound", audio.from().pinId());
        assertEquals(new Port(lesson.course().target(), "audio:0"), audio.to());
        assertEquals(new Port(lesson.course().target(), "float:1"), gain.to());
    }

    @Test
    void demoReadsTheCurveBeforeApplyingManualOrWiredGain() {
        lesson.tick(TutorialLesson.DEMO_MS);
        assertEquals(gain, lesson.demoWire());
        checkScene("0.25 × 0.5 = 0.125", .5f, .125f);
        lesson.tick(TutorialLesson.DEMO_MS);
        assertEquals(RESULT, lesson.phase());
        checkScene("0.25 × 2 = 0.5", 2, .5f);
    }

    @Test
    void sixIsClampedAndRemovingItsWireRestoresTheManualValue() {
        lesson.skipDemo();
        lesson.advance();
        lesson.practice();
        lesson.connect(audio.from(), audio.to());
        var six = lesson.course().nodes().stream()
            .filter(n -> CONST.id.equals(n.typeId()) && n.value() == 6).findFirst().orElseThrow();
        lesson.connect(new Port(six.key(), gain.from().pinId()), gain.to());
        assertEquals(PRACTICE, lesson.phase());
        checkScene("0.25 × 4 = 1", 4, 1);
        lesson.disconnect(audio.to());
        assertEquals("", lesson.readout());
        assertTrue(new Evaluation(canvas.preview(lesson), 1).evaluateBoth().isEmpty());
        lesson.connect(audio.from(), audio.to());
        lesson.disconnect(gain.to());
        checkScene("0.25 × 0.5 = 0.125", .5f, .125f);
        lesson.connect(gain.from(), gain.to());
        assertEquals(PASSED, lesson.phase());
        checkScene("0.25 × 2 = 0.5", 2, .5f);
        assertEquals(1, lesson.course().scenes().stream()
            .filter(s -> s.feedback() == Feedback.CORRECT || s.feedback() == Feedback.ALTERNATE).count());
    }

    private void checkScene(String readout, float scalar, float level) {
        assertEquals(readout, lesson.readout());
        var preview = canvas.preview(lesson);
        assertTrue(preview.isIsolatedPreview());
        assertEquals(4, preview.nodes.size());
        assertEquals(lesson.connections().size(), preview.connections.size());
        var amp = preview.findNode(preview.firstNodeIdOfType(AMP));
        assertArrayEquals(new float[]{0, .5f, 1}, amp.curveX);
        assertArrayEquals(new float[]{0, .25f, 1}, amp.curveY);
        new Evaluation(preview, 1).check(scalar, level);
    }

    // 总线只留在主图。子图的输入类型由接到功放的内线推断，再用新生成的外部引脚接总线。
    // Only the root reads the bus. Wire the child amp first to infer the type of the box's new input.
    private final class Evaluation {
        final NodeGraph root, child;
        final GraphNode bus, box, input, amp, childAmp;
        final GraphEvaluator eval;

        Evaluation(NodeGraph preview, float upstream) {
            root = preview.copy();
            child = preview.copy();
            bus = root.findNode(root.firstNodeIdOfType(BUS_IN));
            assertEquals(List.of("sound"), bus.signalBands);
            child.removeNode(child.firstNodeIdOfType(BUS_IN));
            input = child.addNode(ENCAP_INPUT, 0, 0);
            assertTrue(child.nodes.stream().allMatch(n -> NodeAdmission.allowedInSubGraph(n.type)));
            amp = root.findNode(root.firstNodeIdOfType(AMP));
            childAmp = child.findNode(child.firstNodeIdOfType(AMP));
            assertEquals("audio:0", amp.outputPinId(0));
            assertEquals(PinType.EMPTY, input.outputType(0));
            assertTrue(child.addConnectionWithPinIds(input.id, input.outputPinId(0), childAmp.id, audio.to().pinId()));
            assertEquals(PinType.AUDIO, input.outputType(0));
            box = root.addNode(ENCAPSULATION, 0, 0);
            box.subGraph = child;
            root.signalGraphChange();
            assertEquals("audio:" + input.id, box.inputPinId(0));
            if (root.hasInputConnection(amp.id, 0)) {
                assertEquals(audio.from().pinId(), bus.outputPinId(0));
                assertTrue(root.addConnectionWithPinIds(bus.id, audio.from().pinId(), box.id, box.inputPinId(0)));
            }
            eval = new GraphEvaluator(root);
            eval.setAudioBands(new Sample(upstream));
        }

        AudioRef evaluateBoth() {
            eval.evaluate(List.of(), Map.of(), .05f);
            // 音频走类型化载荷，浮点槽保持为零。 / Audio travels in the typed payload. Float slots stay zero.
            assertEquals(0f, eval.getNodeOutput(bus.id, 0));
            assertEquals(0f, eval.getNodeOutput(box.id, input.id, 0));
            assertEquals(0f, eval.getNodeOutput(amp.id, 0));
            assertEquals(0f, eval.getNodeOutput(box.id, childAmp.id, 0));
            assertEquals(.5f, amp.params[0], "manual gain survives evaluation");
            assertEquals(.5f, childAmp.params[0]);
            var result = eval.audioOut(amp.id, 0);
            assertEquals(result, eval.audioOut(box.id, childAmp.id, 0));
            return result;
        }

        void check(float scalar, float level) {
            var result = evaluateBoth();
            var source = eval.audioOut(bus.id, 0);
            assertSame(source, eval.audioOut(box.id, input.id, 0));
            assertEquals(.5f, source.events().getFirst().instanceVolume());
            assertEquals(1, result.events().size());
            float shaped = result.events().getFirst().instanceVolume();
            assertEquals(.25f, shaped);
            assertEquals(scalar, result.gain());
            assertEquals(level, shaped * result.gain());
        }
    }

    @Test
    void clampOnlyTheCurrentStageAndKeepTheCurveIndependentOfUpstreamGain() {
        lesson.skipDemo();
        var preview = canvas.preview(lesson);
        var test = new Evaluation(preview, 2);
        var graphs = List.of(test.root, test.child);
        for (var graph : graphs) wiredConstant(graph).params[0] = -1;
        test.check(0, 0);
        for (var graph : graphs) wiredConstant(graph).params[0] = 6;
        test.check(8, 2);
        for (var graph : graphs)
            assertTrue(graph.removeConnectionByPinIds(wiredConstant(graph).id, gain.from().pinId(),
                graph.firstNodeIdOfType(AMP), gain.to().pinId()));
        test.check(1, .25f);
        assertEquals(2f, wiredConstant(preview).params[0]);
    }

    private GraphNode wiredConstant(NodeGraph graph) {
        var wire = graph.connections.stream().filter(c -> gain.to().pinId().equals(c.toPinId)).findFirst().orElseThrow();
        var source = graph.findNode(wire.fromId);
        assertEquals(CONST, source.type);
        return source;
    }

    // 只有一条力度样本，不访问频道注册表，也没有播放端。
    // One level sample, with no access to the channel registry or a playback sink.
    private record Sample(float upstream) implements AudioBandsPort {
        @Override public String bandKey(String channel, String band) { return channel + '\0' + band; }
        @Override public boolean publish(String key, AudioRef ref, long tick, String owner) {
            throw new AssertionError("Unexpected publication " + key);
        }
        @Override public AudioRef get(String consumer, String key, long tick) {
            assertEquals("drive\0sound", key);
            return new AudioRef(List.of(new NoteEvent(0, 45, 50, 0, 0, 1f)), upstream);
        }
    }
}
