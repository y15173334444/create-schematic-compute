package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Port;
import io.github.y15173334444.create_schematic_compute.graph.AudioBandsPort;
import io.github.y15173334444.create_schematic_compute.graph.AudioCurve;
import io.github.y15173334444.create_schematic_compute.graph.AudioRef;
import io.github.y15173334444.create_schematic_compute.graph.ChannelLayout;
import io.github.y15173334444.create_schematic_compute.graph.GraphEvaluator;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NoteEvent;
import io.github.y15173334444.create_schematic_compute.graph.PinType;
import io.github.y15173334444.create_schematic_compute.graph.SpeakerSink;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.*;
import static org.junit.jupiter.api.Assertions.*;

/** 指南第 100 项。只对示例图副本求值，记录音响收到的调用，保持静音。
 *  Guide entry 100. Evaluate only copies of the lesson graph and record speaker calls silently. */
class SpeakerPlayTutorialTest {
    private static final Port SOUND = new Port(BUS_IN.id, "audio:sound");
    private static final Port LEFT = new Port(BUS_IN.id, "audio:left");
    private static final Port INPUT = new Port(SPEAKER_PLAY.id, "audio:0");
    private static final NoteEvent FIRST = new NoteEvent(0, 45, 100, 0, 0, .75f);
    private static final NoteEvent SECOND = new NoteEvent(0, 52, 80, 200, 0, 1f);
    private static final AudioRef BOTH = new AudioRef(List.of(FIRST, SECOND), 1.25f)
        .withWaveCurve(new AudioCurve.Curve(new float[]{0, 1}, new float[]{0, .5f}));
    private final TutorialLesson lesson = new TutorialLesson(SpeakerPlayTutorial.COURSE);
    private final TutorialCanvas canvas = new TutorialCanvas(null, lesson.course());

    @BeforeEach
    void playDemo() {
        assertNull(lesson.course().panel());
        assertTrue(lesson.connections().isEmpty());
        for (var line : lesson.course().intro()) lesson.advance();
        lesson.tick(TutorialLesson.DEMO_MS);
        assertEquals(RESULT, lesson.phase());
        assertEquals(Map.of(INPUT, SOUND), lesson.connections());
    }

    @Test
    void readoutsMatchTheIncomingNotesBeforeAndAfterRewiring() {
        assertRoute("both", BOTH);
        lesson.advance();
        lesson.practice();
        lesson.connect(LEFT, INPUT);
        assertEquals(PRACTICE, lesson.phase());
        assertRoute("left", new AudioRef(List.of(FIRST), BOTH.gain(), false, BOTH.waveCurves()));

        lesson.disconnect(INPUT);
        assertEquals("", lesson.readout());
        var graph = canvas.preview(lesson).copy();
        assertTrue(graph.connections.isEmpty());
        var play = graph.findNode(graph.firstNodeIdOfType(SPEAKER_PLAY));
        var bus = graph.findNode(graph.firstNodeIdOfType(BUS_IN));
        assertEquals(1, play.inputs());
        assertEquals(0, play.outputs());
        assertEquals(0, play.params.length);
        assertEquals("float:rpm", bus.outputPinId(bus.outputPinIndex("float:rpm")));
        assertFalse(graph.addConnectionWithPinIds(bus.id, "float:rpm", play.id, INPUT.pinId()));
        assertCalls(graph, BOTH);

        lesson.connect(SOUND, INPUT);
        assertEquals(PASSED, lesson.phase());
        assertRoute("both", BOTH);
    }

    private void assertRoute(String readout, AudioRef expected) {
        assertEquals(TutorialUi.PREFIX + "speaker_play." + readout, lesson.readout());
        var root = canvas.preview(lesson).copy();
        assertTrue(root.isIsolatedPreview());
        assertCalls(root, BOTH, expected);
        encapsulatePlayer(root);
        assertCalls(root, BOTH, expected);
    }

    @Test
    void emptyInputIsSilentAndStopPrecedesFreshNotesInTheSameTick() {
        var root = canvas.preview(lesson).copy();
        checkStops(root);
        encapsulatePlayer(root);
        checkStops(root);
    }

    private static void checkStops(NodeGraph graph) {
        assertCalls(graph, AudioRef.EMPTY);
        assertCalls(graph, AudioRef.STOP, AudioRef.STOP);
        var seek = new AudioRef(BOTH.events(), BOTH.gain(), true, BOTH.waveCurves());
        assertCalls(graph, seek, AudioRef.STOP, BOTH);
    }

    // 总线留在主图，先接子图内线，让封装输入推断出音频类型。
    // Leave the bus in the root. Wire the inner port first to infer the audio type.
    private static void encapsulatePlayer(NodeGraph root) {
        String band = root.connections.getFirst().fromPinId;
        var child = root.copy();
        child.removeNode(child.firstNodeIdOfType(BUS_IN));
        var input = child.addNode(ENCAP_INPUT, 0, 0);
        assertTrue(child.addConnectionWithPinIds(input.id, input.outputPinId(0),
            child.firstNodeIdOfType(SPEAKER_PLAY), INPUT.pinId()));
        assertEquals(PinType.AUDIO, input.outputType(0));
        root.removeNode(root.firstNodeIdOfType(SPEAKER_PLAY));
        var box = root.addNode(ENCAPSULATION, 0, 0);
        box.subGraph = child;
        root.signalGraphChange();
        assertTrue(root.addConnectionWithPinIds(root.firstNodeIdOfType(BUS_IN), band, box.id, box.inputPinId(0)));
    }

    private static void assertCalls(NodeGraph graph, AudioRef sound, AudioRef... expected) {
        var calls = new ArrayList<AudioRef>();
        var eval = new GraphEvaluator(graph);
        eval.setAudioBands(new Bands(sound));
        eval.setSpeakerSink(new SpeakerSink() {
            @Override public void stopPlayback() { calls.add(AudioRef.STOP); }
            @Override public void play(List<NoteEvent> events, float gain) { fail("Wave curves lost"); }
            @Override public void play(List<NoteEvent> events, float gain, List<AudioCurve.Curve> curves) {
                calls.add(new AudioRef(events, gain, false, curves));
            }
        });
        eval.evaluate(List.of(), Map.of(), .05f);
        assertEquals(List.of(expected), calls);
    }

    private record Bands(AudioRef sound) implements AudioBandsPort {
        @Override public String bandKey(String channel, String band) { return channel + '\0' + band; }
        @Override public AudioRef get(String consumer, String key, long tick) {
            return switch (key) {
                case "drive\0sound" -> sound;
                case "drive\0left" -> ChannelLayout.channelRef(sound, "l", false);
                default -> throw new AssertionError("Unexpected audio band " + key);
            };
        }
        @Override public boolean publish(String key, AudioRef value, long tick, String owner) {
            throw new AssertionError("Unexpected publication " + key);
        }
    }
}
