package io.github.y15173334444.create_schematic_compute.graph;

import io.github.y15173334444.create_schematic_compute.network.SignalBus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 子图换源会裁掉父图外线。只有普通图能同步更新共享频道。
 *  Retyping a child can cut a parent wire. Only a regular graph may update the shared channel. */
class EncapPreviewIsolationTest {
    private static final String CHANNEL = "encap-preview-copy";

    @AfterEach
    void reset() {
        NodeGraph.setSignalBus(null);
        SignalBus.clear();
    }

    private static NodeGraph example(NodeGraph graph, NodeGraph child) {
        var box = graph.addNode(NodeType.ENCAPSULATION, 0, 0);
        box.subGraph = child;
        var publisher = graph.addNode(NodeType.PRIVATE_OUT, 200, 0);
        publisher.signalName = CHANNEL;
        child.nextNodeId = 17;
        var port = child.addNode(NodeType.ENCAP_OUTPUT, 200, 0);
        var number = child.addNode(NodeType.CONST, 0, 0);
        assertTrue(child.addConnectionWithPinIds(number.id, "float:0", port.id, "empty:0"));
        assertTrue(graph.addConnectionWithPinIds(box.id, box.outputPinId(0), publisher.id, publisher.inputPinId(0)));
        return graph;
    }

    private static void retypeCopy(NodeGraph copy, boolean isolated) {
        var box = copy.findNode(copy.firstNodeIdOfType(NodeType.ENCAPSULATION));
        var publisher = copy.findNode(copy.firstNodeIdOfType(NodeType.PRIVATE_OUT));
        var child = box.subGraph;
        assertEquals(isolated, copy.isIsolatedPreview());
        assertEquals(isolated, child.isIsolatedPreview());
        assertEquals("float:17", copy.connections.getFirst().fromPinId);
        var vector = child.addNode(NodeType.VEC3_CONST, 0, 100);
        assertTrue(child.addConnectionWithPinIds(vector.id, "vec3:0", 17, "float:0"));
        assertEquals("vec3:17", box.outputPinId(0));
        assertTrue(copy.connections.isEmpty());
        assertEquals(PinType.EMPTY, publisher.bandType(0));
    }

    @Test
    void recursiveCopiesKeepTheOriginalGraphsChannelPolicy() {
        NodeGraph.setSignalBus(SignalBus.PORT);
        var live = example(new NodeGraph(), new NodeGraph());
        SignalBus.put(CHANNEL, 42f);
        int stamp = SignalBus.privateTypeStamp(CHANNEL);
        var preview = example(NodeGraph.isolatedPreview(), NodeGraph.isolatedPreview());
        for (var copy : List.of(preview.copy(), preview.copyPreservingIds())) {
            retypeCopy(copy, true);
            assertEquals("float:17", preview.connections.getFirst().fromPinId);
            assertEquals(PinType.FLOAT, SignalBus.privateType(CHANNEL));
            assertEquals(stamp, SignalBus.privateTypeStamp(CHANNEL));
            assertEquals(42f, SignalBus.get(CHANNEL));
        }

        retypeCopy(live.copy(), false);
        assertEquals("float:17", live.connections.getFirst().fromPinId);
        assertEquals(PinType.EMPTY, SignalBus.privateType(CHANNEL));
        assertEquals(0f, SignalBus.get(CHANNEL));
    }
}
