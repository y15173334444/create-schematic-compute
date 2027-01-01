package io.github.y15173334444.create_schematic_compute.graph;

import io.github.y15173334444.create_schematic_compute.api.CustomNodeResult;
import io.github.y15173334444.create_schematic_compute.api.CustomNodeType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** 卸载、改图、重装的存档回归。 / Save regressions across uninstall, editing and reinstall. */
class MissingNodeWiresTest {
    private static final CustomNodeType SPEC = new CustomNodeType("wiretest:scale", "Scale",
        List.of("input"), List.of("output"), List.of(
            new CustomNodeType.CustomParam("factor", CustomNodeType.CustomParam.ParamKind.NUMBER)));

    @AfterEach
    void cleanRegistry() {
        CustomNodeRegistry.unregisterProvider("wiretest");
    }

    private static CompoundTag fixture() {
        CustomNodeRegistry.register(SPEC);
        var g = new NodeGraph();
        var source = g.addNode(NodeType.CONST, 0, 0);
        var scale = g.addNode(NodeType.CUSTOM, "wiretest:scale", 1, 0);
        var sink = g.addNode(NodeType.ADD, 2, 0);
        source.params[0] = 2f;
        scale.params[0] = 3.5f;
        assertTrue(g.addConnection(source.id, 0, scale.id, 0));
        assertTrue(g.addConnection(scale.id, 0, sink.id, 0));
        assertTrue(g.addConnection(source.id, 0, sink.id, 1));
        var raw = g.save(null);
        CustomNodeRegistry.unregisterProvider("wiretest");
        return raw;
    }

    @Test
    void missingProviderSurvivesRepeatedSaveAndDoesNotRun() {
        var g = NodeGraph.load(fixture(), null);
        assertEquals(1, g.connections.size());
        assertEquals(3, g.save(null).getList("conns", Tag.TAG_COMPOUND).size());
        assertFalse(g.hasInputConnection(3, 0));
        assertEquals(42f, g.getInputValueOrDefault(3, 0, Map.of(2, new float[]{17}), 42f));
        assertTrue(g.hasInputConnection(3, 1));
        var evaluator = new GraphEvaluator(g);
        evaluator.evaluate(List.of(), Map.of(), 0.05f, new GraphEvaluator.SeatInputState(0, 0, 0, 0, 0));
        assertEquals(java.util.Set.of(1, 3), evaluator.nodeCostNsView().keySet());
        assertEquals(2f, evaluator.getNodeOutput(3, 0));
        var saved = NodeGraph.load(g.save(null), null).save(null);
        CustomNodeRegistry.register(SPEC, ctx -> CustomNodeResult.done(ctx.inputs()[0] * ctx.numberParam("factor")));
        var restored = NodeGraph.load(saved, null);
        assertEquals(3, restored.connections.size());
        assertEquals(3.5f, restored.findNode(2).params[0]);
        assertTrue(restored.hasInputConnection(2, 0));
        assertTrue(restored.hasInputConnection(3, 0));
        var after = new GraphEvaluator(restored);
        after.restoreSubState(new RuntimeState());
        after.evaluate(List.of(), Map.of(), 0.05f, new GraphEvaluator.SeatInputState(0, 0, 0, 0, 0));
        assertEquals(7f, after.getNodeOutput(2, 0));
        assertEquals(9f, after.getNodeOutput(3, 0));
    }

    @Test
    void unknownBuiltinKeepsEdgesAndPayloadUntilRecognised() {
        var raw = fixture();
        var node = raw.getList("nodes", Tag.TAG_COMPOUND).getCompound(1);
        node.remove("cid");
        node.putString("type", "future_delay");
        node.putIntArray("extra", new int[]{3, 4});
        var g = NodeGraph.load(raw, null);
        assertEquals(1, g.connections.size());
        assertFalse(g.hasInputConnection(3, 0));
        var saved = g.save(null);
        var payload = saved.getList("nodes", Tag.TAG_COMPOUND).getCompound(1);
        assertEquals("future_delay", payload.getString("type"));
        assertArrayEquals(new int[]{3, 4}, payload.getIntArray("extra"));
        // 用同引脚内建类型模拟重新识别。 / Simulate recognition with a built-in of matching pinIds.
        payload.putString("type", "delay");
        assertEquals(3, NodeGraph.load(saved, null).connections.size());
    }

    @Test
    void replacementOnlyRetiresTheOldSourceAfterAValidConnection() {
        var g = NodeGraph.load(fixture(), null);
        var view = g.storedConnections();
        assertThrows(UnsupportedOperationException.class, view::clear);
        assertTrue(g.hasInactiveInput(3, 0));
        var vector = g.addNode(NodeType.VEC3_CONST, 0, 1);
        assertFalse(g.addConnection(vector.id, 0, 3, 0));
        assertFalse(g.addConnectionWithPinIds(1, "float:99", 3, "float:0"));
        assertFalse(g.addConnection(2, 0, 3, 0));
        assertEquals(3, view.size());
        assertTrue(g.addConnectionWithPinIds(1, "float:0", 3, "float:0"));
        assertEquals(3, view.size());
        assertFalse(g.hasInactiveInput(3, 0));
        assertFalse(g.removeConnectionByPinIds(2, "float:0", 3, "float:0"));
        assertTrue(g.removeConnectionByPinIds(1, "float:0", 2, "float:0"));
        CustomNodeRegistry.register(SPEC);
        var restored = NodeGraph.load(g.save(null), null);
        assertEquals(2, restored.connections.size());
        assertTrue(restored.connections.stream().allMatch(c -> c.fromId == 1 && c.toId == 3));
        assertFalse(restored.hasInputConnection(2, 0));
    }

    @Test
    void copyAndRenumberPreserveBothEndsWhileDeletionIsPermanent() {
        var g = NodeGraph.load(fixture(), null);
        g.remapNodeId(2, 19);
        assertEquals(2, g.storedConnections().stream().filter(c -> c.fromId == 19 || c.toId == 19).count());
        var outer = new NodeGraph();
        outer.addNode(NodeType.ENCAPSULATION, 0, 0).subGraph = g.copy();
        g.removeNode(19);
        assertEquals(1, g.storedConnections().size());
        var inner = NodeGraph.load(outer.save(null), null).findNode(1).subGraph;
        assertEquals(3, inner.storedConnections().size());
        assertTrue(inner.findNode(2).isPlaceholder());
        assertTrue(inner.removeConnectionsIf(c -> c.toId == 3));
        assertEquals(1, inner.storedConnections().size());
        assertTrue(inner.connections.isEmpty());
        CustomNodeRegistry.register(SPEC);
        assertEquals(1, NodeGraph.load(inner.save(null), null).connections.size());
        assertEquals(1, NodeGraph.load(g.save(null), null).connections.size());
    }

    @Test
    void dormantPathsCannotCloseACycleAfterReinstall() {
        var g = NodeGraph.load(fixture(), null);
        g.removeConnection(1, 0, 3, 1);
        assertTrue(g.connections.isEmpty());
        assertTrue(g.wouldCreateCycle(3, 1));
        assertFalse(g.hasCycles());
        g.removeConnection(2, 0, 3, 0);
        assertFalse(g.wouldCreateCycle(3, 1));
    }

    @Test
    void knownEndStillValidatesPinIdsAndUnknownEndNeedsAnIdentity() {
        var raw = fixture();
        var conns = raw.getList("conns", Tag.TAG_COMPOUND);
        conns.getCompound(0).putString("fPinId", "float:404");
        conns.getCompound(1).remove("fPinId");
        var g = NodeGraph.load(raw, null);
        assertEquals(1, g.storedConnections().size());
        assertEquals(1, g.connections.size());
    }

    @Test
    void twoMissingEndpointsSurviveAndCannotReviveAcrossIncompatibleTypes() {
        var raw = fixture();
        var source = raw.getList("nodes", Tag.TAG_COMPOUND).getCompound(0);
        source.putString("type", "unknown_source");
        var g = NodeGraph.load(raw, null);
        assertTrue(g.connections.isEmpty());
        assertEquals(3, g.storedConnections().size());
        var saved = g.save(null);
        saved.getList("nodes", Tag.TAG_COMPOUND).getCompound(0).putString("type", "vec3_const");
        CustomNodeRegistry.register(SPEC);
        var restored = NodeGraph.load(saved, null);
        assertEquals(1, restored.connections.size());
        assertEquals(2, restored.connections.getFirst().fromId);
    }

    @Test
    void inactiveBandTracksRenamesAndOnlyDisappearsWhenRemoved() {
        CustomNodeRegistry.register(SPEC);
        var graph = new NodeGraph();
        var node = graph.addNode(NodeType.CUSTOM, "wiretest:scale", 1, 0);
        var bus = graph.addNode(NodeType.BUS_OUT, 2, 0);
        bus.signalBands = new java.util.ArrayList<>(List.of("a", "b"));
        bus.bandTypes = new java.util.ArrayList<>(List.of(PinType.EMPTY, PinType.EMPTY));
        assertTrue(graph.addConnection(node.id, 0, bus.id, 0));
        var saved = graph.save(null);
        CustomNodeRegistry.unregisterProvider("wiretest");
        var g = NodeGraph.load(saved, null);
        bus = g.findNode(bus.id);
        assertEquals(PinType.FLOAT, bus.bandType(0));
        assertFalse(g.hasInputConnection(bus.id, 0));
        g.reconcileBands(bus, List.of("x", "b"));
        g.signalGraphChange();
        assertEquals("float:x", g.storedConnections().getFirst().toPinId);
        g.reconcileBands(bus, List.of("b", "x"), List.of(PinType.EMPTY, PinType.FLOAT));
        g.signalGraphChange();
        assertTrue(g.hasInactiveInput(bus.id, 1));
        g.reconcileBands(bus, List.of("b"));
        g.signalGraphChange();
        assertTrue(g.storedConnections().isEmpty());
    }

    @Test
    void migrationKeepsNamedLegacyPinsWhenThePeerSuppliesTheDomain() {
        // v8 是裸参段，不能从未知节点的缓存序号猜引脚。 / v8 used bare names. Never infer missing pins by index.
        var raw = new CompoundTag();
        raw.putInt(NbtVersions.VERSION_KEY, 8);
        var nodes = new net.minecraft.nbt.ListTag();
        var wires = new net.minecraft.nbt.ListTag();
        for (int id = 1; id <= 3; id++) {
            var n = new CompoundTag();
            n.putInt("id", id);
            n.putString("type", id == 1 ? "const" : id == 2 ? "removed_type" : "add");
            nodes.add(n);
        }
        for (int id = 1; id <= 2; id++) {
            var c = new CompoundTag();
            c.putInt("from", id);
            c.putInt("to", id + 1);
            c.putString("fPinId", id == 1 ? "0" : "out");
            c.putString("tPinId", id == 1 ? "input:name" : "0");
            wires.add(c);
        }
        raw.put("nodes", nodes);
        raw.put("conns", wires);
        var g = NodeGraph.load(raw, null);
        assertEquals(2, g.storedConnections().size());
        assertTrue(g.connections.isEmpty());
        assertEquals("float:input:name", g.storedConnections().getFirst().toPinId);
        assertEquals("float:out", g.storedConnections().getLast().fromPinId);
        wires.getCompound(0).remove("tPinId");
        assertEquals(1, NodeGraph.load(raw, null).storedConnections().size());
    }
}
