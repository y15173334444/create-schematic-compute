package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.PinType;
import io.github.y15173334444.create_schematic_compute.graph.Vec3f;
import io.github.y15173334444.create_schematic_compute.network.SignalBus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** 示例图和普通图故意使用同名频道。 / The preview and regular graphs deliberately share channel names. */
class IsolatedPreviewGraphTest {
    private static final String PRIVATE = "preview-private", BUS = "preview-bus", BAND = "speed";

    @AfterEach
    void reset() {
        NodeGraph.setSignalBus(null);
        SignalBus.clear();
    }

    private static GraphNode channel(NodeGraph graph, NodeType type) {
        GraphNode node = graph.addNode(type, 0, 0);
        if (type == NodeType.BUS_IN || type == NodeType.BUS_OUT) {
            node.signalName = BUS;
            node.signalBands.add(BAND);
            node.bandTypes.add(PinType.EMPTY);
        } else node.signalName = PRIVATE;
        return node;
    }

    private static boolean connect(NodeGraph graph, GraphNode source, GraphNode target) {
        return graph.addConnectionWithPinIds(source.id, source.outputPinId(0), target.id, target.inputPinId(0));
    }

    private static void disconnect(NodeGraph graph, GraphNode source, GraphNode target) {
        assertTrue(graph.removeConnectionByPinIds(source.id, source.outputPinId(0), target.id, target.inputPinId(0)));
    }

    @Test
    void audioLessonsKeepTheirExampleBandLocalDespiteAConflictingRealBus() {
        NodeGraph.setSignalBus(SignalBus.PORT);
        var live = Map.of("sound", PinType.VEC3, "left", PinType.FLOAT, "rpm", PinType.AUDIO);
        SignalBus.setBandTypes("drive", live);
        int stamp = SignalBus.bandTypeStamp("drive");
        for (var type : new NodeType[]{NodeType.AMP, NodeType.WSHAPE, NodeType.CHANNEL, NodeType.SPEAKER_PLAY}) {
            var lesson = new TutorialLesson(TutorialRegistry.builtIn(type));
            var canvas = new TutorialCanvas(null, lesson.course());
            lesson.skipPanel();
            for (var line : lesson.course().intro()) lesson.advance();
            lesson.skipDemo();
            var preview = canvas.preview(lesson);
            var bus = preview.findNode(preview.firstNodeIdOfType(NodeType.BUS_IN));
            assertTrue(preview.isIsolatedPreview());
            assertEquals("drive", bus.signalName);
            assertEquals("audio:sound", bus.outputPinId(0));
            assertEquals(PinType.AUDIO, NodeRenderer.displayedOutputType(preview, bus, 0));
            if (type == NodeType.SPEAKER_PLAY) {
                assertEquals("audio:left", bus.outputPinId(1));
                assertEquals("float:rpm", bus.outputPinId(2));
                assertEquals(PinType.AUDIO, NodeRenderer.displayedOutputType(preview, bus, 1));
                assertEquals(PinType.FLOAT, NodeRenderer.displayedOutputType(preview, bus, 2));
            }
            assertEquals(lesson.course().initial().size() + lesson.course().demo().size(), preview.connections.size());
            assertEquals(live, SignalBus.getBandTypes("drive"));
            assertEquals(stamp, SignalBus.bandTypeStamp("drive"));
        }
    }

    @Test
    void onlyRegularGraphsUseSharedDeclarationsForDisplayAndWiring() {
        var live = new NodeGraph();
        var preview = NodeGraph.isolatedPreview();
        assertFalse(live.isIsolatedPreview());
        assertTrue(preview.isIsolatedPreview());
        NodeGraph.setSignalBus(SignalBus.PORT);
        SignalBus.setPrivateType(PRIVATE, PinType.AUDIO);
        SignalBus.setBandTypes(BUS, Map.of(BAND, PinType.AUDIO));

        for (var type : new NodeType[]{NodeType.PRIVATE_IN, NodeType.BUS_IN}) {
            var sample = channel(preview, type);
            var reader = channel(live, type);
            assertEquals(PinType.EMPTY, NodeRenderer.displayedOutputType(preview, sample, 0));
            assertEquals(PinType.AUDIO, NodeRenderer.displayedOutputType(live, reader, 0));
            assertEquals(PinType.AUDIO, NodeRenderer.displayedOutputType(null, reader, 0));
            assertFalse(connect(preview, sample, preview.addNode(NodeType.AMP, 0, 0)));
            assertTrue(connect(live, reader, live.addNode(NodeType.AMP, 0, 0)));
            assertEquals(PinType.AUDIO, reader.outputType(0));
            sample.bandTypes.set(0, PinType.FLOAT);
            assertEquals(PinType.FLOAT, NodeRenderer.displayedOutputType(preview, sample, 0));
            assertTrue(connect(preview, sample, preview.addNode(NodeType.ABS, 0, 0)));
        }
    }

    @Test
    void localMirrorsSurviveIsolationWithoutOverwritingLiveTypesOrClearingValues() {
        NodeGraph.setSignalBus(SignalBus.PORT);
        var live = new NodeGraph();
        var audio = live.addNode(NodeType.AMP, 0, 0);
        assertTrue(connect(live, audio, channel(live, NodeType.PRIVATE_OUT)));
        assertTrue(connect(live, audio, channel(live, NodeType.BUS_OUT)));
        var vector = new Vec3f(1, 2, 3);
        SignalBus.put(PRIVATE, 27f);
        SignalBus.putVec3(PRIVATE, vector);
        int privateStamp = SignalBus.privateTypeStamp(PRIVATE);
        int busStamp = SignalBus.bandTypeStamp(BUS);

        var preview = NodeGraph.isolatedPreview();
        var out = channel(preview, NodeType.PRIVATE_OUT);
        var in = channel(preview, NodeType.PRIVATE_IN);
        var busOut = channel(preview, NodeType.BUS_OUT);
        var busIn = channel(preview, NodeType.BUS_IN);
        var number = preview.addNode(NodeType.CONST, 0, 0);
        var direction = preview.addNode(NodeType.VEC3_CONST, 0, 0);
        assertTrue(connect(preview, number, out));
        assertTrue(connect(preview, direction, busOut));
        assertEquals(PinType.FLOAT, in.outputType(0));
        assertEquals(PinType.VEC3, busIn.outputType(0));
        assertTrue(connect(preview, busIn, preview.addNode(NodeType.VEC3_SPLIT, 0, 0)));

        var copy = preview.copy();
        assertTrue(copy.isIsolatedPreview());
        copy.removeNode(copy.firstNodeIdOfType(NodeType.PRIVATE_OUT));
        assertEquals(PinType.EMPTY, copy.findNode(copy.firstNodeIdOfType(NodeType.PRIVATE_IN)).outputType(0));
        assertEquals(PinType.FLOAT, in.outputType(0));
        disconnect(preview, number, out);
        disconnect(preview, direction, busOut);
        assertEquals(PinType.EMPTY, in.outputType(0));
        assertEquals(PinType.EMPTY, busIn.outputType(0));
        assertTrue(preview.connections.isEmpty());
        assertEquals(PinType.AUDIO, SignalBus.privateType(PRIVATE));
        assertEquals(PinType.AUDIO, SignalBus.bandType(BUS, BAND));
        assertEquals(privateStamp, SignalBus.privateTypeStamp(PRIVATE));
        assertEquals(busStamp, SignalBus.bandTypeStamp(BUS));
        assertEquals(27f, SignalBus.get(PRIVATE));
        assertEquals(vector, SignalBus.getVec3(PRIVATE));
    }
}
