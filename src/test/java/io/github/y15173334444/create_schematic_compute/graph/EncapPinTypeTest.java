package io.github.y15173334444.create_schematic_compute.graph;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** 封装的稳定身份、推导和跨图载荷。 / Stable identities, inference and cross-graph payloads. */
class EncapPinTypeTest {
    private final NodeGraph parent = new NodeGraph();
    private final GraphNode box = parent.addNode(NodeType.ENCAPSULATION, 0, 0);
    private final NodeGraph sub = box.subGraph = new NodeGraph();
    private final GraphNode input = sub.addNode(NodeType.ENCAP_INPUT, 0, 0);
    private final GraphNode output = sub.addNode(NodeType.ENCAP_OUTPUT, 100, 0);

    @Test
    void directOutputsFollowOnlyConcreteConsumersAndFallBackTogether() {
        var scalar = parent.addNode(NodeType.CONST, 0, 0);
        var sink = parent.addNode(NodeType.ADD, 0, 0);
        var other = sub.addNode(NodeType.ENCAP_OUTPUT, 100, 1);
        var vector = sub.addNode(NodeType.VEC3_ADD, 50, 0);
        var number = sub.addNode(NodeType.ADD, 50, 1);
        assertEquals("empty:" + input.id, box.inputPinId(0));
        assertEquals("empty:" + output.id, box.outputPinId(0));
        assertFalse(parent.addConnection(scalar.id, 0, box.id, 0));
        assertFalse(parent.addConnection(box.id, 0, sink.id, 0));
        assertTrue(sub.addConnectionWithPinIds(input.id, "empty:0", output.id, "empty:0"));
        assertTrue(sub.addConnection(input.id, 0, other.id, 0));
        assertTrue(parent.addConnection(scalar.id, 0, box.id, 0));
        assertTrue(parent.addConnection(box.id, 0, sink.id, 0));
        assertTrue(sub.addConnectionWithPinIds(input.id, "float:0", vector.id, "vec3:0"));
        assertTrue(parent.connections.isEmpty());
        assertTrue(sub.addConnection(input.id, 0, vector.id, 1));
        assertFalse(sub.addConnection(input.id, 0, number.id, 1));
        assertFalse(sub.addConnectionWithPinIds(input.id, "float:0", number.id, "float:0"));
        assertEquals(4, sub.connections.size());
        for (var c : sub.connections) {
            assertEquals("vec3:0", c.fromPinId);
            assertEquals(PinType.VEC3, PinId.typeOf(c.toPinId));
        }
        assertEquals(PinType.VEC3, box.inputType(0));
        assertEquals(PinType.VEC3, box.outputType(1));
        sub.removeConnection(input.id, 0, vector.id, 0);
        assertEquals(PinType.VEC3, box.outputType(0));
        sub.removeNode(vector.id);
        assertEquals("float:" + input.id, box.inputPinId(0));
        assertEquals("float:" + other.id, box.outputPinId(1));
        assertTrue(sub.connections.stream().allMatch(c -> "float:0".equals(c.toPinId)));
        assertTrue(sub.removeConnectionByPinIds(input.id, "vec3:0", output.id, "vec3:0"));
        assertEquals(PinType.FLOAT, box.inputType(0));
        sub.removeConnectionsIf(c -> c.fromId == input.id);
        assertEquals(PinType.EMPTY, box.outputType(0));
        assertEquals(PinType.EMPTY, box.inputType(0));
    }

    @Test
    void replacementValidatesBeforeChangingEitherGraphAndClearsPublishersOnRetype() {
        var a = sub.addNode(NodeType.CONST, 0, 0);
        var b = sub.addNode(NodeType.CONST, 0, 0);
        var v = sub.addNode(NodeType.VEC3_CONST, 0, 0);
        var pub = parent.addNode(NodeType.PRIVATE_OUT, 0, 0);
        var bus = parent.addNode(NodeType.BUS_OUT, 0, 0);
        bus.signalBands = new ArrayList<>(List.of("band"));
        bus.bandTypes = new ArrayList<>(List.of(PinType.EMPTY));
        assertTrue(sub.addConnection(a.id, 0, output.id, 0));
        assertTrue(parent.addConnection(box.id, 0, pub.id, 0));
        assertTrue(parent.addConnection(box.id, 0, bus.id, 0));
        var original = parent.save(null);
        assertFalse(sub.addConnection(v.id, 9, output.id, 0));
        assertFalse(sub.addConnectionWithPinIds(v.id, "vec3:9", output.id, "float:0"));
        assertFalse(sub.addConnectionWithPinIds(v.id, "float:0", output.id, "float:0"));
        assertFalse(sub.addConnection(output.id, 0, b.id, 0));
        assertFalse(sub.addConnection(output.id, 0, output.id, 0));
        assertEquals(original, parent.save(null));
        assertTrue(sub.addConnectionWithPinIds(b.id, "float:0", output.id, "float:0"));
        assertEquals(1, sub.connections.size());
        assertEquals(b.id, sub.connections.getFirst().fromId);
        assertEquals(2, parent.connections.size());
        assertEquals(PinType.FLOAT, pub.bandType(0));
        assertTrue(sub.addConnection(v.id, 0, output.id, 0));
        assertEquals("vec3:0", sub.connections.getFirst().toPinId);
        assertTrue(parent.connections.isEmpty());
        assertEquals(PinType.EMPTY, pub.bandType(0));
        assertEquals(PinType.EMPTY, bus.bandType(0));
        assertTrue(parent.addConnection(box.id, 0, pub.id, 0));
        assertEquals(PinType.VEC3, pub.bandType(0));
        assertTrue(parent.removeConnectionsIf(c -> c.toId == pub.id));
        assertEquals(PinType.EMPTY, pub.bandType(0));
        assertTrue(parent.addConnection(box.id, 0, pub.id, 0));
        sub.removeNode(output.id);
        assertEquals(PinType.EMPTY, pub.bandType(0));
    }

    @Test
    void externalCycleAndOccupiedOrdinaryInputRefuseWithoutSideEffects() {
        var n = parent.addNode(NodeType.ADD, 100, 0);
        assertTrue(sub.addConnection(input.id, 0, output.id, 0));
        assertTrue(parent.addConnection(box.id, 0, n.id, 0));
        assertFalse(parent.addConnection(n.id, 0, box.id, 0));
        assertFalse(parent.addConnectionWithPinIds(n.id, "float:0", box.id, box.inputPinId(0)));
        assertFalse(parent.addConnection(box.id, 0, n.id, 0));
        assertEquals(1, parent.connections.size());
    }

    @Test
    void copyingRemappingAndReorderingUseChildIdsEvenAcrossGaps() {
        var src = parent.addNode(NodeType.VEC3_CONST, 0, 0);
        var dst = parent.addNode(NodeType.VEC3_LENGTH, 0, 0);
        var len = sub.addNode(NodeType.VEC3_LENGTH, 0, 0);
        assertTrue(sub.addConnection(input.id, 0, output.id, 0));
        assertTrue(sub.addConnection(input.id, 0, len.id, 0));
        assertTrue(parent.addConnection(src.id, 0, box.id, 0));
        assertTrue(parent.addConnection(box.id, 0, dst.id, 0));
        sub.remapNodeId(input.id, 67);
        sub.remapNodeId(output.id, 95);
        sub.addNode(NodeType.ENCAP_INPUT, 0, -1);
        sub.addNode(NodeType.ENCAP_OUTPUT, 0, -1);
        var clone = parent.copy();
        var exported = GraphFileFormat.buildFragment(parent, Set.of(src.id, box.id, dst.id));
        var roundTrip = NodeGraph.load(parent.save(null), null);
        for (var graph : List.of(parent, clone, exported, roundTrip)) {
            assertEquals(2, graph.connections.size());
            assertEquals("vec3:67", graph.connections.getFirst().toPinId);
            assertEquals(1, graph.connections.getFirst().toPin);
            assertEquals("vec3:95", graph.connections.getLast().fromPinId);
            assertEquals(1, graph.connections.getLast().fromPin);
            assertTrue(graph.findNode(box.id).subGraph.nextNodeId > 95);
        }
        var directOnly = GraphFileFormat.buildFragment(sub, Set.of(input.id, output.id));
        assertEquals(PinType.FLOAT, directOnly.findNode(input.id).outputType(0));
        assertEquals(PinType.VEC3, input.outputType(0));
        assertEquals(2, parent.connections.size());
        sub.removeNode(len.id);
        assertTrue(parent.connections.isEmpty());
        assertEquals(2, clone.connections.size());
        assertEquals(2, exported.connections.size());
    }

    @Test
    void mixedScalarAndVectorWiresReachBothGraphsInOneTick() {
        var first = sub.addNode(NodeType.ENCAP_INPUT, 0, -1);
        var scalar = sub.addNode(NodeType.ENCAP_OUTPUT, 100, -1);
        var norm = sub.addNode(NodeType.VEC3_LENGTH, 50, 1);
        var length = sub.addNode(NodeType.ENCAP_OUTPUT, 100, 1);
        assertTrue(sub.addConnection(input.id, 0, output.id, 0));
        assertTrue(sub.addConnection(input.id, 0, norm.id, 0));
        assertTrue(sub.addConnection(norm.id, 0, length.id, 0));
        assertTrue(sub.addConnection(first.id, 0, scalar.id, 0));

        var vector = parent.addNode(NodeType.VEC3_CONST, 0, 0);
        vector.params[0] = 3;
        vector.params[1] = 4;
        var number = parent.addNode(NodeType.CONST, 0, 0);
        number.params[0] = 27;
        var split = parent.addNode(NodeType.VEC3_SPLIT, 0, 0);
        assertTrue(parent.addConnection(vector.id, 0, box.id, 1));
        assertTrue(parent.addConnection(number.id, 0, box.id, 0));
        assertTrue(parent.addConnection(box.id, 1, split.id, 0));
        var evaluator = new GraphEvaluator(parent);
        var seat = new GraphEvaluator.SeatInputState(0, 0, 0, 0, 0);
        evaluator.evaluate(List.of(), Map.of(), 0.05f, seat);
        assertEquals(27f, evaluator.getNodeOutput(box.id, 0));
        assertEquals(5f, evaluator.getNodeOutput(box.id, 2));
        assertEquals(4f, evaluator.getNodeOutput(split.id, 1));
        var child = evaluator.ctx.subEvaluators.get(box.id);
        assertEquals(new Vec3f(3, 4, 0), child.vec3Out(input.id, 0));
        evaluator.captureSnapshot();
        assertEquals(5f, child.getNodeOutput(norm.id, 0));
        first.y = 5;
        scalar.y = 5;
        parent.invalidateTopo();
        evaluator.evaluate(List.of(), Map.of(), 0.05f, seat);
        assertEquals(27f, evaluator.getNodeOutput(box.id, 2));
        assertEquals(5f, evaluator.getNodeOutput(box.id, 1));
        assertEquals(4f, evaluator.getNodeOutput(split.id, 1));
        parent.removeConnection(vector.id, 0, box.id, 0);
        evaluator.evaluate(List.of(), Map.of(), 0.05f, seat);
        assertSame(child, evaluator.ctx.subEvaluators.get(box.id));
        assertEquals(Vec3f.ZERO, evaluator.vec3Out(box.id, 0));
        assertEquals(0f, evaluator.getNodeOutput(box.id, 1));
        assertEquals(27f, evaluator.getNodeOutput(box.id, 2));
    }

    @Test
    void audioCarriesEmptyStopGainCurvesAndStopWithEventsAndDoesNotLeakBetweenTicks() {
        var audio = parent.addNode(NodeType.MUSIC, 0, 0);
        var amp = sub.addNode(NodeType.AMP, 0, 0);
        assertTrue(sub.addConnection(input.id, 0, output.id, 0));
        assertTrue(sub.addConnection(input.id, 0, amp.id, 0));
        assertTrue(parent.addConnectionWithPinIds(audio.id, "audio:0", box.id, "audio:" + input.id));
        var eval = new GraphEvaluator(parent);
        var ctx = eval.ctx;
        ctx.node = box;
        ctx.inputs = List.of();
        ctx.seat = new GraphEvaluator.SeatInputState(0, 0, 0, 0, 0);
        ctx.dt = 0.05f;
        var ref = new AudioRef(List.of(new NoteEvent(0, 45, 90, 100, 0, 1)), 0.3f, true)
            .withWaveCurve(new AudioCurve.Curve(new float[]{0, 1}, new float[]{0, 0.5f}));
        for (var event : List.of(AudioRef.STOP, ref)) {
            ctx.payloadRefs.clear();
            ctx.payloadRefs.put(EvalContext.payloadKey(audio.id, 0), event);
            EncapEval.eval(ctx);
            assertSame(event, eval.audioOut(box.id, 0));
            assertSame(event, ctx.subEvaluators.get(box.id).audioOut(input.id, 0));
        }
        ctx.payloadRefs.clear();
        EncapEval.eval(ctx);
        assertSame(AudioRef.EMPTY, eval.audioOut(box.id, 0));
        assertSame(AudioRef.EMPTY, ctx.subEvaluators.get(box.id).audioOut(input.id, 0));
    }

    @Test
    void siblingScopesKeepIndependentManualStateThroughRebuildAndReload() {
        var toggle = sub.addNode(NodeType.T_FLIPFLOP, 50, 0);
        assertTrue(sub.addConnection(toggle.id, 0, output.id, 0));
        var sibling = box.shallowCopyWithNewId(parent.nextNodeId++);
        parent.adoptNode(sibling);
        var main = parent.addNode(NodeType.T_FLIPFLOP, 100, 0);
        assertEquals(toggle.id, main.id);
        var state = new RuntimeState();
        var eval = new GraphEvaluator(parent);
        eval.restoreSubState(state);
        var seat = new GraphEvaluator.SeatInputState(0, 0, 0, 0, 0);
        eval.evaluate(List.of(), state.pidState, 0.05f, seat, state.delayQueues,
            state.flipflopStates, state.pulseTimers);
        state.putFlipflop(box.id, toggle.id, true);
        eval.evaluate(List.of(), state.pidState, 0.05f, seat, state.delayQueues,
            state.flipflopStates, state.pulseTimers);
        assertEquals(1f, eval.getNodeOutput(box.id, 0));
        assertEquals(0f, eval.getNodeOutput(sibling.id, 0));
        assertEquals(0f, eval.getNodeOutput(main.id, 0));
        var childState = state.subStates.get(box.id);
        childState.flipflopStates.put(102, true);
        sub.addNode(NodeType.CONST, 10, 50);
        eval.evaluate(List.of(), state.pidState, 0.05f, seat);
        assertFalse(childState.flipflopStates.containsKey(102));
        assertTrue(childState.flipflopStates.get(toggle.id));
        var restored = RuntimeState.load(state.save());
        var next = new GraphEvaluator(NodeGraph.load(parent.save(null), null));
        next.restoreSubState(restored);
        next.evaluate(List.of(), restored.pidState, 0.05f, seat);
        assertEquals(1f, next.getNodeOutput(box.id, 0));
        assertEquals(0f, next.getNodeOutput(sibling.id, 0));
    }

    @Test
    void concreteAndDirectInputsAreOrderIndependentAcrossImportAndReload() {
        var consumer = sub.addNode(NodeType.AMP, 50, 0);
        assertTrue(sub.addConnection(input.id, 0, output.id, 0));
        assertTrue(sub.addConnection(input.id, 0, consumer.id, 0));
        var saved = sub.save(null);
        for (int i = 0; i < 2; i++) {
            var loaded = NodeGraph.load(saved, null);
            assertEquals(PinType.AUDIO, loaded.findNode(input.id).outputType(0));
            assertEquals(PinType.AUDIO, loaded.findNode(output.id).inputType(0));
            var target = new NodeGraph();
            target.nextNodeId = 99;
            assertNull(GraphFileFormat.insertFragment(target, loaded, 10, 10));
            assertEquals(2, target.connections.size());
            assertEquals(PinType.AUDIO, target.findNode(99).outputType(0));
            assertEquals(PinType.AUDIO, target.findNode(100).inputType(0));
            var wires = saved.getList("conns", Tag.TAG_COMPOUND);
            wires.add(wires.remove(0));
        }
    }

    private static CompoundTag legacyGraph(String... kinds) {
        var graph = new CompoundTag();
        graph.putInt(NbtVersions.VERSION_KEY, 8);
        var nodes = new ListTag();
        for (int i = 0; i < kinds.length; i++) {
            var n = new CompoundTag();
            n.putInt("id", i + 1);
            n.putString("type", kinds[i]);
            nodes.add(n);
        }
        graph.put("nodes", nodes);
        graph.put("conns", new ListTag());
        return graph;
    }

    private static void legacyWire(CompoundTag graph, int from, String f, int to, String t) {
        var c = new CompoundTag();
        c.putInt("from", from);
        c.putString("fPinId", f);
        c.putInt("to", to);
        c.putString("tPinId", t);
        graph.getList("conns", Tag.TAG_COMPOUND).add(c);
    }

    @Test
    void migrationKeepsOriginalFloatSemanticsAndLoadingDropsOrphans() {
        var outer = legacyGraph("const", "encapsulation", "add");
        var inner = legacyGraph("encap_input", "encap_output", "encap_output");
        legacyWire(inner, 1, "0", 2, "0");
        legacyWire(outer, 1, "0", 2, "1");
        legacyWire(outer, 2, "2", 3, "0");
        legacyWire(outer, 2, "3", 3, "1");
        outer.getList("nodes", Tag.TAG_COMPOUND).getCompound(1).put("subGraph", inner);
        var migrated = GraphMigration.migrate(outer, null);
        var conns = migrated.getList("conns", Tag.TAG_COMPOUND);
        assertEquals(3, conns.size());
        assertEquals("float:3", conns.getCompound(2).getString("fPinId"));
        var loaded = NodeGraph.load(migrated, null);
        assertEquals(2, loaded.connections.size());
        assertEquals(PinType.FLOAT, loaded.findNode(2).outputType(0));
        assertEquals(PinType.EMPTY, loaded.findNode(2).outputType(1));
    }

    @Test
    void missingSourceKeepsRecoverableIdentityAndDoesNotSupplyAValue() {
        var src = sub.addNode(NodeType.VEC3_CONST, 0, 0);
        var dst = parent.addNode(NodeType.VEC3_LENGTH, 0, 0);
        assertTrue(sub.addConnection(src.id, 0, output.id, 0));
        assertTrue(parent.addConnection(box.id, 0, dst.id, 0));
        var saved = parent.save(null);
        var inner = saved.getList("nodes", Tag.TAG_COMPOUND).getCompound(0).getCompound("subGraph");
        inner.getList("nodes", Tag.TAG_COMPOUND).getCompound(2).putString("type", "unavailable_source");
        var missing = NodeGraph.load(saved, null);
        var child = missing.findNode(box.id).subGraph;
        assertEquals(1, missing.connections.size());
        assertTrue(child.connections.isEmpty());
        assertTrue(child.hasInactiveInput(output.id, 0));
        var back = missing.save(null);
        back.getList("nodes", Tag.TAG_COMPOUND).getCompound(0).getCompound("subGraph")
            .getList("nodes", Tag.TAG_COMPOUND).getCompound(2).putString("type", "vec3_const");
        var restored = NodeGraph.load(back, null);
        assertEquals(1, restored.findNode(box.id).subGraph.connections.size());
        assertEquals(1, restored.connections.size());
    }
}
