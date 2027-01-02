package io.github.y15173334444.create_schematic_compute.graph;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** 宿主曲目、监看、声道和停止边沿穿过封装。 / Host transport, monitoring, channel and stop edges across scopes. */
class ScopedAudioEvalTest {
    private static GraphNode addSong(NodeGraph graph, int tempo, int key) {
        var music = graph.addNode(NodeType.MUSIC, 0, 0);
        music.song.tempo = tempo;
        music.song.putNote(0, 0, 0, key, 100, 0, 0);
        music.song.putNote(100, 0, 0, key, 100, 0, 0);
        var play = graph.addNode(NodeType.CONST, 0, 0);
        play.params[0] = 1;
        assertTrue(graph.addConnection(play.id, 0, music.id, 0));
        return music;
    }

    private static GraphNode encapsulate(NodeGraph graph) {
        var parent = graph.addNode(NodeType.ENCAPSULATION, 0, 0);
        parent.subGraph = new NodeGraph();
        return parent;
    }

    @Test
    void sameSongIdsHaveIndependentHeadsAndSpectrumAcrossRebuilds() {
        var root = new NodeGraph();
        var a = addSong(root, 1000, 40);
        var first = encapsulate(root);
        var second = encapsulate(root);
        var b = addSong(first.subGraph, 2000, 41);
        var c = addSong(second.subGraph, 3000, 42);
        assertEquals(a.id, b.id);
        assertEquals(b.id, c.id);
        var transports = new HashMap<Long, MusicTransport>();
        var state = new RuntimeState();
        var ev = new GraphEvaluator(root);
        ev.restoreSubState(state);
        ev.setAudioTransports(transports);
        ev.evaluate(List.of(), Map.of(), 0.1f);
        ev.captureSnapshot();
        assertEquals(3, transports.size());
        assertEquals(40, ev.audioOut(-1, a.id, 0).events().getFirst().key());
        assertEquals(41, ev.audioOut(first.id, b.id, 0).events().getFirst().key());
        assertEquals(42, ev.audioOut(second.id, c.id, 0).events().getFirst().key());
        first.subGraph.bumpGeneration();
        ev.evaluate(List.of(), Map.of(), 0.1f);
        assertEquals(2, transports.get((long) a.id).headTick());
        assertEquals(4, transports.get(ScopedNode.key(first.id, b.id)).headTick());
        assertEquals(6, transports.get(ScopedNode.key(second.id, c.id)).headTick());
        assertTrue(ev.audioOut(first.id, b.id, 0).events().isEmpty());
        var rebuilt = new GraphEvaluator(root);
        rebuilt.restoreSubState(RuntimeState.load(state.save()));
        rebuilt.setAudioTransports(transports);
        rebuilt.evaluate(List.of(), Map.of(), 0.1f);
        assertEquals(3f, rebuilt.getNodeOutput(-1, a.id, 2));
        assertEquals(6f, rebuilt.getNodeOutput(first.id, b.id, 2));
        assertEquals(9f, rebuilt.getNodeOutput(second.id, c.id, 2));
    }

    @Test
    void channelAndWaveCurveReachSiblingSpeakerWithStopBeforeFreshNotes() {
        var root = new NodeGraph();
        var source = encapsulate(root);
        var graph = source.subGraph;
        var music = addSong(graph, 1000, 41);
        var seek = graph.addNode(NodeType.CONST, 0, 0);
        var stop = graph.addNode(NodeType.CONST, 0, 0);
        seek.params[0] = stop.params[0] = 0;
        var amp = graph.addNode(NodeType.AMP, 0, 0);
        amp.params[0] = 2;
        var shape = graph.addNode(NodeType.WSHAPE, 0, 0);
        shape.curveX = new float[]{0, 1};
        shape.curveY = new float[]{0, 2};
        var output = graph.addNode(NodeType.ENCAP_OUTPUT, 0, 0);
        assertTrue(graph.addConnection(seek.id, 0, music.id, 2));
        assertTrue(graph.addConnection(stop.id, 0, music.id, 1));
        assertTrue(graph.addConnection(music.id, 0, amp.id, 0));
        assertTrue(graph.addConnection(amp.id, 0, shape.id, 0));
        assertTrue(graph.addConnection(shape.id, 0, output.id, 0));

        var sink = encapsulate(root);
        var receiver = sink.subGraph;
        var input = receiver.addNode(NodeType.ENCAP_INPUT, 0, 0);
        var channels = receiver.addNode(NodeType.CHANNEL, 0, 0);
        var speaker = receiver.addNode(NodeType.SPEAKER_PLAY, 0, 0);
        assertTrue(receiver.addConnection(input.id, 0, channels.id, 0));
        assertTrue(receiver.addConnection(channels.id, 0, speaker.id, 0));
        assertTrue(root.addConnection(source.id, 0, sink.id, 0));
        var ev = new GraphEvaluator(root);
        ev.setAudioTransports(new HashMap<>());
        ev.restoreSubState(new RuntimeState());
        var journal = new ArrayList<String>();
        ev.setSpeakerSink(new SpeakerSink() {
            @Override public void stopPlayback() { journal.add("stop"); }
            @Override public void play(List<NoteEvent> events, float gain) { fail("wave curves lost"); }
            @Override public void play(List<NoteEvent> events, float gain, List<AudioCurve.Curve> curves) {
                assertEquals(2f, gain);
                assertEquals(1, events.size());
                assertEquals(2f, curves.getFirst().ys()[1]);
                journal.add("play");
            }
        });
        ev.evaluate(List.of(), Map.of(), 0.1f);
        assertEquals(List.of("play"), journal);
        seek.params[0] = 90;
        ev.evaluate(List.of(), Map.of(), 0.1f);
        assertEquals(List.of("play", "stop", "play"), journal);
        ev.captureSnapshot();
        assertTrue(ev.audioOut(sink.id, input.id, 0).stopSignal());
        stop.params[0] = 1;
        ev.evaluate(List.of(), Map.of(), 0.1f);
        assertEquals(List.of("play", "stop", "play", "stop"), journal);
        assertTrue(ev.audioOut(source.id, 0).events().isEmpty());
        assertTrue(ev.audioOut(source.id, 0).stopSignal());
        root.removeConnectionsIf(w -> w.toId == sink.id);
        ev.evaluate(List.of(), Map.of(), 0.1f);
        assertFalse(ev.audioOut(sink.id, input.id, 0).stopSignal());
        assertTrue(ev.audioOut(sink.id, input.id, 0).events().isEmpty());
        assertEquals(4, journal.size());
    }
}
