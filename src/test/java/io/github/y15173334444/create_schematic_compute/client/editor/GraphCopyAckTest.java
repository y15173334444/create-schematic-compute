package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.CustomNodeType;
import io.github.y15173334444.create_schematic_compute.graph.BlockNodeAllowances;
import io.github.y15173334444.create_schematic_compute.graph.CustomNodeRegistry;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.GraphOp;
import io.github.y15173334444.create_schematic_compute.graph.NodeAdmission;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.OpExecutor;
import io.github.y15173334444.create_schematic_compute.graph.OpType;
import io.github.y15173334444.create_schematic_compute.graph.PinType;
import io.github.y15173334444.create_schematic_compute.network.GraphEditAckPacket;
import net.minecraft.client.gui.screens.Screen;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Ctrl+D 回执按原图和原始临时号匹配。 / Match duplicate replies by graph and original local id. */
class GraphCopyAckTest {
    private static final class Host implements GraphEditor.Host {
        final NodeGraph graph = new NodeGraph();
        final List<GraphOp> sent = new ArrayList<>();
        final GraphEditor ed = new GraphEditor(this, null);

        @Override public NodeGraph getGraph() { return graph; }
        @Override public GraphEditor getEditor() { return ed; }
        @Override public void saveGraph() {}
        @Override public void toggleRunning(boolean start) {}
        @Override public boolean isRunning() { return false; }
        @Override public Screen asScreen() { return null; }
        @Override public void sendOp(GraphOp op) { sent.add(op); }

        GraphNode copyInside(float value) {
            var owner = graph.addNode(NodeType.ENCAPSULATION, 0, 0);
            ed.enterSubGraph(owner);
            var source = owner.subGraph.addNode(NodeType.CONST, 0, 0);
            source.params[0] = value;
            ed.selectedNodes.add(source);
            assertTrue(ed.sel.duplicateSelection());
            assertEquals(2, ed.selectedNode.id);
            ed.exitSubGraph();
            return owner;
        }
    }

    @Test
    void sameLocalIdInTwoSubgraphsFlushesOnlyItsOwnCopy() {
        var host = new Host();
        var a = host.copyInside(11);
        var b = host.copyInside(22);
        var first = host.sent.getFirst();
        host.handleAck(new GraphEditAckPacket(host.getBlockPos(), first.tempId(), 7, 1));
        assertNotNull(a.subGraph.findNode(7));
        assertNotNull(b.subGraph.findNode(2));
        var params = host.sent.stream().filter(op -> op.type() == OpType.SET_PARAM).toList();
        assertEquals(1, params.size());
        assertEquals(a.id, params.getFirst().ownerNodeId());
        assertEquals(7, params.getFirst().targetNodeId());
        assertEquals(11f, params.getFirst().paramValue());
        assertEquals(1, host.ed.sel.pendingCopyGroups.size());
        host.ed.onAddNodeRejected(host.sent.get(1).tempId());
        assertTrue(host.ed.sel.pendingCopyGroups.isEmpty());
    }

    @Test
    void pendingCopyFollowsRenumberedOwner() {
        var host = new Host();
        var owner = host.copyInside(33);
        int oldId = owner.id;
        host.graph.remapNodeId(oldId, 9);
        host.ed.sel.onNodeAssigned(-1, oldId, 9);
        owner.subGraph.remapNodeId(2, 8);
        host.ed.sel.onNodeAssigned(9, 2, 8);
        assertTrue(host.ed.sel.pendingCopyGroups.isEmpty());
        assertTrue(host.sent.stream().anyMatch(op -> op.type() == OpType.SET_PARAM
            && op.ownerNodeId() == 9 && op.targetNodeId() == 8 && op.paramValue() == 33f));
    }

    @Test
    void explicitZeroSurvivesCopyAckAndRedoInBothScopes() {
        String id = "test:copy_numeric_default";
        var kind = CustomNodeType.CustomParam.ParamKind.NUMBER;
        CustomNodeRegistry.register(new CustomNodeType(id, "Defaults", List.of(), List.of(), List.of(
            new CustomNodeType.CustomParam("s", kind, true, 10),
            new CustomNodeType.CustomParam("other", kind, true, 3))));
        for (boolean nested : new boolean[]{ false, true }) {
            var host = new Host();
            var owner = nested ? host.graph.addNode(NodeType.ENCAPSULATION, 0, 0) : null;
            if (nested) owner.subGraph = new NodeGraph();
            var source = (nested ? owner.subGraph : host.graph).addNode(NodeType.CUSTOM, id, 0, 0);
            source.params[0] = 0;
            host.ed.selectedNodes.add(nested ? owner : source);
            assertTrue(host.ed.sel.duplicateSelection());
            var server = new NodeGraph();
            server.nextNodeId = 7;
            var copy = OpExecutor.apply(server, host.sent.getFirst());
            host.handleAck(new GraphEditAckPacket(host.getBlockPos(), host.sent.getFirst().tempId(), copy.id, 1));
            var target = nested ? new NodeGraph() : server;
            host.sent.stream().skip(1).forEach(op -> OpExecutor.apply(target, op));
            assertEquals(1, host.sent.stream().filter(op -> op.type() == OpType.SET_PARAM).count());
            assertArrayEquals(source.params, target.findNode(nested ? source.id : copy.id).params);
            host.ed.history.opUndo();
            host.ed.history.opRedo();
            var restored = host.graph.findNode(copy.id);
            assertArrayEquals(source.params, (nested ? restored.subGraph.findNode(source.id) : restored).params);
        }
    }

    @Test
    void customNodeCopyAndRedoKeepTheTypeId() {
        var host = new Host();
        var source = host.graph.addNode(NodeType.CUSTOM, "test:sample", 0, 0);
        host.ed.selectedNodes.add(source);
        assertTrue(host.ed.sel.duplicateSelection());
        var request = host.sent.getFirst();
        assertEquals(source.customId, request.customNodeId());
        host.handleAck(new GraphEditAckPacket(host.getBlockPos(), request.tempId(), 7, 1));
        host.ed.history.opUndo();
        host.ed.history.opRedo();
        assertEquals(source.customId, host.graph.findNode(7).customId);
        assertEquals(source.customId, host.sent.getLast().customNodeId());
    }

    private static GraphNode channel(NodeGraph graph, NodeType type) {
        var source = graph.addNode(type, 0, 0);
        source.signalName = "温度";
        source.displayText = "旧名称";
        if (type == NodeType.BUS_IN || type == NodeType.BUS_OUT) {
            source.signalBands.addAll(List.of("a", "b"));
            source.bandTypes = new ArrayList<>(List.of(PinType.AUDIO, PinType.VEC3));
        } else {
            source.bandTypes = new ArrayList<>(List.of(PinType.VEC3));
        }
        if (type == NodeType.BUS_OUT || type == NodeType.PRIVATE_OUT) {
            source.busConflict = true;
            source.busInternalMap = new java.util.HashMap<>(java.util.Map.of("b", 2f));
        }
        return source;
    }

    private static void assertChannelCopy(GraphNode source, GraphNode copy) {
        assertNotNull(copy);
        assertEquals(source.type, copy.type);
        boolean reader = source.type == NodeType.BUS_IN || source.type == NodeType.PRIVATE_IN;
        assertEquals(reader ? "温度" : "", copy.signalName);
        assertEquals(copy.signalName, copy.displayText);
        assertEquals(source.signalBands, copy.signalBands);
        assertEquals(source.bandTypes, copy.bandTypes);
        assertEquals(source.displayScale, copy.displayScale);
        assertEquals(source.layoutX, copy.layoutX);
        assertEquals(source.layoutY, copy.layoutY);
        assertFalse(copy.busConflict);
        assertNull(copy.busInternalMap);
        assertEquals("温度", source.signalName);
        assertEquals("旧名称", source.displayText);
        assertEquals(!reader, source.busConflict);
    }

    @Test void copyBusReader() { checkChannelCopyAndRedo(NodeType.BUS_IN); }
    @Test void copyPrivateReader() { checkChannelCopyAndRedo(NodeType.PRIVATE_IN); }
    @Test void copyBusPublisher() { checkChannelCopyAndRedo(NodeType.BUS_OUT); }
    @Test void copyPrivatePublisher() { checkChannelCopyAndRedo(NodeType.PRIVATE_OUT); }

    private static void checkChannelCopyAndRedo(NodeType type) {
        var host = new Host();
        var source = channel(host.graph, type);
        host.ed.selectedNodes.add(source);
        assertTrue(host.ed.sel.duplicateSelection());
        var request = host.sent.getFirst();
        var server = new NodeGraph();
        server.nextNodeId = 7;
        var added = OpExecutor.apply(server, request);
        assertEquals(7, added.id);
        host.handleAck(new GraphEditAckPacket(host.getBlockPos(), request.tempId(), added.id, 1));
        for (var op : host.sent.subList(1, host.sent.size())) OpExecutor.apply(server, op);
        assertChannelCopy(source, added);
        var peer = OpExecutor.apply(new NodeGraph(), request.assignedNode(added, 1L));
        assertChannelCopy(source, peer);
        assertChannelCopy(source, host.graph.findNode(7));
        assertTrue(host.sent.stream().noneMatch(op -> op.type() == OpType.SET_DISPLAY_TEXT));
        host.ed.history.opUndo();
        assertNull(host.graph.findNode(7));
        host.ed.history.opRedo();
        assertChannelCopy(source, host.graph.findNode(7));
        assertChannelCopy(source, OpExecutor.apply(new NodeGraph(), host.sent.getLast()));
    }

    @Test
    void copiedEncapsulationKeepsChannelRulesInItsNewNamespace() {
        var host = new Host();
        var owner = host.graph.addNode(NodeType.ENCAPSULATION, 0, 0);
        owner.subGraph = new NodeGraph();
        for (var type : List.of(NodeType.BUS_IN, NodeType.PRIVATE_IN, NodeType.BUS_OUT, NodeType.PRIVATE_OUT))
            channel(owner.subGraph, type);
        host.ed.selectedNodes.add(owner);
        assertTrue(host.ed.sel.duplicateSelection());
        host.handleAck(new GraphEditAckPacket(host.getBlockPos(), host.sent.getFirst().tempId(), 7, 1));
        var serverSub = new NodeGraph();
        for (var op : host.sent) if (op.ownerNodeId() == 7) OpExecutor.apply(serverSub, op);
        for (var original : owner.subGraph.nodes) {
            assertChannelCopy(original, serverSub.findNode(original.id));
            assertChannelCopy(original, host.graph.findNode(7).subGraph.findNode(original.id));
        }
        host.ed.history.opUndo();
        assertNull(host.graph.findNode(7));
        host.ed.history.opRedo();
        for (var original : owner.subGraph.nodes)
            assertChannelCopy(original, host.graph.findNode(7).subGraph.findNode(original.id));
    }

    @Test
    void rekeyingTwoPendingChannelCopiesRetainsTheSecondName() {
        var host = new Host();
        for (String name : List.of("first", "second")) {
            var owner = host.graph.addNode(NodeType.ENCAPSULATION, 0, 0);
            host.ed.enterSubGraph(owner);
            var source = channel(owner.subGraph, NodeType.PRIVATE_IN);
            source.signalName = name;
            host.ed.selectedNodes.add(source);
            assertTrue(host.ed.sel.duplicateSelection());
            host.ed.exitSubGraph();
        }
        assertNotEquals(host.sent.getFirst().tempId(), host.sent.get(1).tempId());
        assertEquals("second", OpExecutor.apply(new NodeGraph(), host.sent.get(1)).signalName);
    }

    @Test
    void oversizedNestedChannelLeavesTheWholeSelectionUntouched() {
        var host = new Host();
        var valid = channel(host.graph, NodeType.PRIVATE_IN);
        var owner = host.graph.addNode(NodeType.ENCAPSULATION, 0, 0);
        owner.subGraph = new NodeGraph();
        var invalid = channel(owner.subGraph, NodeType.BUS_IN);
        invalid.signalName = "x".repeat(Short.MAX_VALUE);
        host.ed.selectedNodes.addAll(List.of(valid, owner));
        assertTrue(host.ed.sel.duplicateSelection());
        assertEquals(2, host.graph.nodes.size());
        assertTrue(host.sent.isEmpty());
        assertEquals(0, host.ed.history.undoDepth());
    }

    @Test
    void copiedTypedWireResolvesOnServerAndAfterRedo() {
        var host = new Host();
        var reader = channel(host.graph, NodeType.BUS_IN);
        var writer = channel(host.graph, NodeType.PRIVATE_OUT);
        assertTrue(host.graph.addConnection(reader.id, 1, writer.id, 0));
        host.ed.selectedNodes.addAll(List.of(reader, writer));
        assertTrue(host.ed.sel.duplicateSelection());
        var server = new NodeGraph();
        server.nextNodeId = 7;
        for (var request : List.copyOf(host.sent)) {
            var node = OpExecutor.apply(server, request);
            host.handleAck(new GraphEditAckPacket(host.getBlockPos(), request.tempId(), node.id, 1));
        }
        for (var op : host.sent.subList(2, host.sent.size())) {
            assertNotEquals(OpType.SET_PIN_TYPE, op.type());
            assertNotEquals(OpType.SET_BANDS, op.type());
            OpExecutor.apply(server, op);
        }
        assertEquals(1, server.connections.size());
        assertEquals(reader.outputPinId(1), server.connections.getFirst().fromPinId);
        host.sent.clear();
        host.ed.history.opUndo();
        assertEquals(1, host.graph.connections.size());
        host.ed.history.opRedo();
        assertEquals(2, host.graph.connections.size());
        for (var op : host.sent) OpExecutor.apply(server, op);
        assertEquals(1, server.connections.size());
        assertEquals(reader.outputPinId(1), server.connections.getFirst().fromPinId);
        assertEquals(writer.inputPinId(0), server.connections.getFirst().toPinId);
    }

    private static GraphOp wire(Host host, int scope, GraphNode from, GraphNode to) {
        return GraphOp.addConn(host.getBlockPos(), scope, from.id, 0, to.id, 0,
            from.outputPinId(0), to.inputPinId(0), host.getPlayerUUID());
    }

    @Test
    void changingDriverRestoresOnlyCutWiresOnUndoOrRejection() {
        for (boolean reject : new boolean[]{false, true}) {
            var host = new Host();
            var box = host.graph.addNode(NodeType.ENCAPSULATION, 0, 0);
            var sink = host.graph.addNode(NodeType.ADD, 100, 0);
            host.ed.enterSubGraph(box);
            var child = box.subGraph;
            var old = child.addNode(NodeType.CONST, 0, 0);
            var vector = child.addNode(NodeType.VEC3_CONST, 0, 100);
            var port = child.addNode(NodeType.ENCAP_OUTPUT, 100, 0);
            assertTrue(child.addConnection(old.id, 0, port.id, 0));
            assertTrue(host.graph.addConnection(box.id, 0, sink.id, 0));
            var oldOuter = wire(host, -1, box, sink);
            var before = host.ed.history.beforeWireChange(port.id);
            assertTrue(child.addConnection(vector.id, 0, port.id, 0));
            var op = wire(host, box.id, vector, port);
            host.ed.history.recordWireChange(before, op, false);
            assertTrue(host.graph.connections.isEmpty());
            assertFalse(OpExecutor.encapWireAllowed(host.graph, oldOuter));
            assertEquals(PinType.VEC3, box.outputType(0));
            host.ed.exitSubGraph();
            if (reject) {
                host.ed.history.rejectWire(child, GraphOp.reject(op, host.getPlayerUUID()));
                assertTrue(host.sent.isEmpty());
                assertEquals(0, host.ed.history.undoDepth());
            } else {
                host.ed.history.opUndo();
                assertEquals(List.of(box.id, -1), host.sent.stream().map(GraphOp::ownerNodeId).toList());
            }
            assertEquals(old.id, child.connections.getFirst().fromId);
            assertEquals("float:" + port.id, host.graph.connections.getFirst().fromPinId);
            if (!reject) {
                host.ed.history.opRedo();
                assertEquals(vector.id, child.connections.getFirst().fromId);
                assertTrue(host.graph.connections.isEmpty());
            }
        }
    }

    @Test
    void awaitingPortAckAlsoDefersAndRekeysOuterWires() {
        var host = new Host();
        var box = host.graph.addNode(NodeType.ENCAPSULATION, 0, 0);
        var sink = host.graph.addNode(NodeType.VEC3_LENGTH, 120, 0);
        host.ed.enterSubGraph(box);
        var child = box.subGraph;
        var vector = child.addNode(NodeType.VEC3_CONST, 0, 0);
        var port = child.addNode(NodeType.ENCAP_OUTPUT, 100, 0);
        host.ed.sendOp(GraphOp.addNodeRequest(host.getBlockPos(), box.id, port.id, port.type,
            port.x, port.y, host.getPlayerUUID()));
        assertTrue(child.addConnection(vector.id, 0, port.id, 0));
        host.ed.sendOp(wire(host, box.id, vector, port));
        host.ed.exitSubGraph();
        assertTrue(host.graph.addConnection(box.id, 0, sink.id, 0));
        var outer = wire(host, -1, box, sink);
        host.ed.sendOp(outer);
        host.ed.history.recordOp(outer, 0, 0, 0, null);
        assertEquals(1, host.sent.size());
        host.handleAck(new GraphEditAckPacket(host.getBlockPos(), host.sent.getFirst().tempId(), 42, 1));
        assertEquals(42, host.sent.get(1).toId());
        assertEquals("vec3:42", GraphOp.parseConnPinIds(host.sent.get(2).stringValue())[0]);
        assertEquals("vec3:42", host.graph.connections.getFirst().fromPinId);
        host.ed.history.opUndo();
        assertTrue(host.graph.connections.isEmpty());
        host.ed.history.opRedo();
        assertEquals("vec3:42", host.graph.connections.getFirst().fromPinId);
    }

    @Test
    void copiedPortExistsBeforeItsOuterWireOnServerAndRedo() {
        var host = new Host();
        var reader = host.graph.addNode(NodeType.BUS_IN, 0, 0);
        reader.signalName = "speed";
        reader.signalBands.add("a");
        reader.bandTypes.add(PinType.FLOAT);
        var owner = host.graph.addNode(NodeType.ENCAPSULATION, 0, 0);
        owner.subGraph = new NodeGraph();
        var input = owner.subGraph.addNode(NodeType.ENCAP_INPUT, 0, 0);
        var output = owner.subGraph.addNode(NodeType.ENCAP_OUTPUT, 100, 0);
        assertTrue(owner.subGraph.addConnection(input.id, 0, output.id, 0));
        assertTrue(host.graph.addConnection(reader.id, 0, owner.id, 0));
        host.ed.selectedNodes.addAll(List.of(reader, owner));
        assertTrue(host.ed.sel.duplicateSelection());
        var server = new NodeGraph();
        server.nextNodeId = 7;
        for (var request : List.copyOf(host.sent)) {
            var node = OpExecutor.apply(server, request);
            if (node.type == NodeType.ENCAPSULATION) node.subGraph = new NodeGraph();
            host.handleAck(new GraphEditAckPacket(host.getBlockPos(), request.tempId(), node.id, 1));
        }
        for (var op : host.sent.subList(2, host.sent.size())) {
            var target = op.ownerNodeId() < 0 ? server : server.findNode(op.ownerNodeId()).subGraph;
            OpExecutor.apply(target, op);
        }
        assertEquals(1, server.connections.size());
        host.ed.history.opUndo();
        host.ed.history.opRedo();
        assertEquals(2, host.graph.connections.size());
    }

    @Test
    void copiedPortsAndTheirWireReachAnEmptyServerSubGraph() {
        var host = new Host();
        var source = host.graph.addNode(NodeType.ENCAPSULATION, 0, 0);
        source.subGraph = new NodeGraph();
        var input = source.subGraph.addNode(NodeType.ENCAP_INPUT, 0, 0);
        var output = source.subGraph.addNode(NodeType.ENCAP_OUTPUT, 100, 0);
        assertTrue(source.subGraph.addConnection(input.id, 0, output.id, 0));
        host.ed.selectedNodes.add(source);
        assertTrue(host.ed.sel.duplicateSelection());
        host.handleAck(new GraphEditAckPacket(host.getBlockPos(), host.sent.getFirst().tempId(), 7, 1));
        var serverSub = new NodeGraph();
        for (var op : host.sent) {
            if (op.ownerNodeId() != 7) continue;
            assertNull(NodeAdmission.violation(op, BlockNodeAllowances.BLUEPRINT, java.util.Set.of(), serverSub));
            OpExecutor.apply(serverSub, op);
        }
        assertEquals(2, serverSub.nodes.size());
        assertEquals(NodeType.ENCAP_INPUT, serverSub.findNode(serverSub.connections.getFirst().fromId).type);
        assertEquals(NodeType.ENCAP_OUTPUT, serverSub.findNode(serverSub.connections.getFirst().toId).type);
    }

    @Test
    void childDataKeepsMuteCurveAndSizedPixelsThroughCopyAndRedo() {
        var host = new Host();
        var source = host.graph.addNode(NodeType.ENCAPSULATION, 0, 0);
        source.subGraph = new NodeGraph();
        var amp = source.subGraph.addNode(NodeType.AMP, 0, 0);
        amp.params[0] = 0;
        amp.curveY = new float[]{0.1f, 0.7f};
        var image = source.subGraph.addNode(NodeType.IMAGE, 10, 0);
        image.layerIndex = 73;
        GraphNode.resizeImagePixels(image, 3, 5);
        image.imagePixels[14] = 0xFF123456;
        host.ed.selectedNodes.add(source);
        assertTrue(host.ed.sel.duplicateSelection());
        host.handleAck(new GraphEditAckPacket(host.getBlockPos(), host.sent.getFirst().tempId(), 7, 1));
        var server = new NodeGraph();
        for (var op : host.sent) if (op.ownerNodeId() == 7) OpExecutor.apply(server, op);
        host.ed.history.opUndo();
        host.ed.history.opRedo();
        for (var child : List.of(server, host.graph.findNode(7).subGraph)) {
            assertEquals(0f, child.findNode(amp.id).params[0]);
            assertArrayEquals(amp.curveY, child.findNode(amp.id).curveY);
            assertEquals(73, child.findNode(image.id).layerIndex);
            assertEquals(3, child.findNode(image.id).imageWidth);
            assertEquals(5, child.findNode(image.id).imageHeight);
            assertArrayEquals(image.imagePixels, child.findNode(image.id).imagePixels);
        }
    }

    @Test
    void copiedEncapsulationSendsItsContentsToTheAssignedId() {
        var host = new Host();
        var source = host.graph.addNode(NodeType.ENCAPSULATION, 0, 0);
        source.subGraph = new NodeGraph();
        source.subGraph.addNode(NodeType.CONST, 0, 0).params[0] = 44;
        host.ed.selectedNodes.add(source);
        assertTrue(host.ed.sel.duplicateSelection());
        host.handleAck(new GraphEditAckPacket(host.getBlockPos(), host.sent.getFirst().tempId(), 7, 1));
        assertTrue(host.sent.stream().anyMatch(op -> op.type() == OpType.SET_PARAM
            && op.ownerNodeId() == 7 && op.targetNodeId() == 1 && op.paramValue() == 44f));
    }
}
