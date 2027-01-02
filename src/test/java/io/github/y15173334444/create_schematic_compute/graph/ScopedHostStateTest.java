package io.github.y15173334444.create_schematic_compute.graph;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** 宿主跨图选择、存档与完成沿。 / Cross-graph host selection, persistence and completion edges. */
class ScopedHostStateTest {
    private static GraphNode owner(NodeGraph graph) {
        var owner = graph.addNode(NodeType.ENCAPSULATION, 0, 0);
        owner.subGraph = new NodeGraph();
        return owner;
    }

    @Test
    void controlsChooseRootThenStoredOwnersThenStoredNodes() {
        for (var type : List.of(NodeType.SPEED_CTRL, NodeType.TX_OUT)) {
            var root = new NodeGraph();
            var a = owner(root);
            var b = owner(root);
            root.remapNodeId(a.id, 30);
            var lowId = b.subGraph.addNode(type, 0, 0);
            var first = a.subGraph.addNode(type, 0, 40);
            var second = a.subGraph.addNode(type, 0, -40);
            a.subGraph.remapNodeId(first.id, 20);
            var main = root.addNode(type, 0, 100);
            var later = root.addNode(type, 0, -100);
            root.remapNodeId(main.id, 50);
            assertEquals(new ScopedNode(-1, main), ScopedNode.first(root, type));
            root.removeNode(main.id);
            assertEquals(new ScopedNode(-1, later), ScopedNode.first(root, type));
            root.removeNode(later.id);
            assertEquals(new ScopedNode(a.id, first), ScopedNode.first(root, type));
            a.subGraph.removeNode(first.id);
            assertEquals(new ScopedNode(a.id, second), ScopedNode.first(root, type));
            root.removeNode(a.id);
            assertEquals(new ScopedNode(b.id, lowId), ScopedNode.first(root, type));
            b.subGraph.removeNode(lowId.id);
            assertNull(ScopedNode.first(root, type));
        }
    }

    private static void seed(NodeGraph graph, RuntimeState state, int value) {
        var delay = graph.addNode(NodeType.DELAY, 0, 0);
        var flip = graph.addNode(NodeType.T_FLIPFLOP, 0, 0);
        var pulse = graph.addNode(NodeType.PULSE_EXTEND, 0, 0);
        var phase = graph.addNode(NodeType.DEBUG_SIGNAL_GEN, 0, 0);
        var music = graph.addNode(NodeType.MUSIC, 0, 0);
        var custom = graph.addNode(NodeType.CUSTOM, "test:state", 0, 0);
        state.delayQueues.put(delay.id, new ArrayDeque<>(List.of((float) value, value + 0.5f)));
        state.flipflopStates.put(flip.id, value == 2);
        state.flipflopStates.put(-(flip.id + 1), value == 1);
        state.pulseTimers.put(pulse.id, value);
        state.debugTime.put(phase.id, value / 4f);
        state.nodeEdge.put(music.id, value == 3);
        state.nodeEdge.put(music.id + 100000, value == 1);
        state.pidState.put(music.id + 300000, value * 10f);
        var checkpoint = new CompoundTag();
        checkpoint.putInt("cursor", value);
        state.customStates.put(custom.id, checkpoint);
    }

    @Test
    void reloadAndPruningKeepEveryTableLocalToItsGraph() {
        var root = new NodeGraph();
        var state = new RuntimeState();
        seed(root, state, 1);
        var a = owner(root);
        var b = owner(root);
        seed(a.subGraph, state.getOrCreateSubState(a.id), 2);
        seed(b.subGraph, state.getOrCreateSubState(b.id), 3);
        var original = state.save();
        var restored = new RuntimeState();
        restored.putAllFrom(RuntimeState.load(original));
        restored.pruneGraph(root);
        assertEquals(original, restored.save());
        var left = restored.subStates.get(a.id);
        var right = restored.subStates.get(b.id);
        assertSame(left, RuntimeState.subView(left));
        assertEquals(2, left.customStates.get(6).getInt("cursor"));
        assertEquals(3, right.customStates.get(6).getInt("cursor"));
        assertEquals(1, restored.customStates.get(6).getInt("cursor"));
        var rightSaved = right.save();
        for (int id = 1; id <= 6; id++) a.subGraph.removeNode(id);
        restored.pruneGraph(root);
        assertTrue(left.save().isEmpty(), "deleting nodes must also prune auxiliary keys");
        assertEquals(rightSaved, right.save());
        assertEquals(List.of(1f, 1.5f), List.copyOf(restored.delayQueues.get(1)));
        root.removeNode(a.id);
        restored.pruneGraph(root);
        assertFalse(restored.subStates.containsKey(a.id));
        assertSame(right, restored.subStates.get(b.id));
        assertEquals(rightSaved, right.save());
        assertTrue(restored.flipflopStates.get(-3));
        assertEquals(10f, restored.pidState.get(300005));
    }

    @Test
    void manualFlipAndDelayQueueSurviveChildRecompileAndReload() {
        var root = new NodeGraph();
        var parent = owner(root);
        var graph = parent.subGraph;
        var input = graph.addNode(NodeType.CONST, 0, 0);
        var delay = graph.addNode(NodeType.DELAY, 0, 0);
        var flip = graph.addNode(NodeType.T_FLIPFLOP, 0, 0);
        delay.params[0] = 1;
        input.params[0] = 8;
        assertTrue(graph.addConnection(input.id, 0, delay.id, 0));
        var state = new RuntimeState();
        var ev = new GraphEvaluator(root);
        ev.restoreSubState(state);
        ev.evaluate(List.of(), Map.of(), 0.05f);
        state.putFlipflop(parent.id, flip.id, true);
        input.params[0] = 9;
        graph.bumpGeneration();
        ev.evaluate(List.of(), Map.of(), 0.05f);
        assertEquals(1f, ev.getNodeOutput(parent.id, flip.id, 0));
        assertEquals(8f, ev.getNodeOutput(parent.id, delay.id, 0));
        var fresh = new GraphEvaluator(root);
        fresh.restoreSubState(RuntimeState.load(state.save()));
        fresh.evaluate(List.of(), Map.of(), 0.05f);
        assertEquals(1f, fresh.getNodeOutput(parent.id, flip.id, 0));
        assertEquals(9f, fresh.getNodeOutput(parent.id, delay.id, 0));
    }

    private static void wireMove(NodeGraph graph, NodeType triggerType, float distance) {
        var move = graph.addNode(NodeType.MOVE, 0, 0);
        move.params[0] = distance;
        var trigger = graph.addNode(triggerType, 0, 0);
        var out = graph.addNode(NodeType.ENCAP_OUTPUT, 0, 0);
        assertTrue(graph.addConnection(trigger.id, 0, move.id, 0));
        assertTrue(graph.addConnection(trigger.id, 0, out.id, 0));
    }

    @Test
    void motionQueueFollowsEvaluationAndOnlyItsOriginGetsTheDonePulse() {
        // 存储顺序与实际执行顺序相反。 / Storage order deliberately reverses evaluation order.
        var root = new NodeGraph();
        var move = root.addNode(NodeType.MOVE, 0, 0);
        move.params[0] = 3;
        var second = owner(root);
        var first = owner(root);
        wireMove(first.subGraph, NodeType.CONST, 1);
        wireMove(second.subGraph, NodeType.ENCAP_INPUT, 2);
        assertTrue(root.addConnection(first.id, 0, second.id, 0));
        assertTrue(root.addConnection(second.id, 0, move.id, 0));

        var queue = new ArrayDeque<MotionCommand>();
        var sink = new GearboxCommandSink() {
            @Override public void enqueue(MotionCommand command) { queue.addLast(command); }
            @Override public void emergencyStop() { fail("unexpected emergency stop"); }
        };
        var ev = new GraphEvaluator(root);
        var state = new RuntimeState();
        ev.restoreSubState(state);
        ev.setCommandSink(sink);
        ev.evaluate(List.of(), Map.of(), 0.05f);
        var expected = List.of(new MotionCommand(NodeType.MOVE, 1, 0, 1, first.id),
            new MotionCommand(NodeType.MOVE, 2, 0, 1, second.id), new MotionCommand(NodeType.MOVE, 3, 0, 1));
        assertEquals(expected, List.copyOf(queue));
        var stack = MotionCommand.saveStack(queue);
        assertEquals(first.id, stack.getCompound(0).getInt("owner"));
        assertFalse(stack.getCompound(2).contains("owner"), "the root keeps the legacy format");
        MotionCommand.loadStack(stack, queue);
        assertEquals(expected, List.copyOf(queue));

        var fresh = new GraphEvaluator(root);
        fresh.restoreSubState(RuntimeState.load(state.save()));
        fresh.setCommandSink(sink);
        for (var done : expected) {
            fresh.setCompletedNode(done.ownerNodeId(), done.sourceNodeId());
            fresh.evaluate(List.of(), Map.of(), 0.05f);
            fresh.captureSnapshot();
            for (int scope : List.of(-1, first.id, second.id))
                assertEquals(scope == done.ownerNodeId() ? 1f : 0f, fresh.getNodeOutput(scope, 1, 0));
        }
        fresh.clearCompletedNodeId();
        fresh.evaluate(List.of(), Map.of(), 0.05f);
        for (int scope : List.of(-1, first.id, second.id))
            assertEquals(0f, fresh.getNodeOutput(scope, 1, 0));
        assertEquals(expected, List.copyOf(queue), "reloading held triggers must preserve the queued commands");
    }
}
