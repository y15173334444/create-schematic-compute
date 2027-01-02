package io.github.y15173334444.create_schematic_compute.radar;

import io.github.y15173334444.create_schematic_compute.graph.GraphEvaluator;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.ScopedNode;
import io.github.y15173334444.create_schematic_compute.graph.TargetRecord;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** 分配、锁定和求值按同一份作用域顺序。 / One scoped ordering for assignment, locking and evaluation. */
class TargetAssignmentTest {
    private static final BlockPos POS = new BlockPos(4, 5, 6);

    @AfterEach void cleanup() { TargetAssignment.clear(POS); }

    private static TargetRecord target(int id) {
        return new TargetRecord(id, 1, 2, id, id, TargetRecord.TYPE_MOB, "mob");
    }

    private static GraphNode child(NodeGraph root, int id) {
        var owner = new GraphNode(id, NodeType.ENCAPSULATION, 0, 0);
        owner.subGraph = new NodeGraph();
        owner.subGraph.addNode(NodeType.TARGET_OUT, 0, 0);
        root.adoptNode(owner);
        return owner;
    }

    @Test
    void assignmentsUseRootThenOwnerStorageOrderAndLocalIds() {
        var root = new NodeGraph();
        var a = child(root, 12);
        var b = child(root, 7);
        root.adoptNode(new GraphNode(3, NodeType.TARGET_OUT, 0, 0));
        root.adoptNode(new GraphNode(1, NodeType.TARGET_OUT, 0, 0));
        a.subGraph.adoptNode(new GraphNode(4, NodeType.TARGET_OUT, 0, 0));
        a.subGraph.adoptNode(new GraphNode(2, NodeType.TARGET_OUT, 0, 0));
        var slots = TargetAssignment.outputs(root);
        assertEquals(List.of(1L, 3L, ScopedNode.key(12, 1), ScopedNode.key(12, 2), ScopedNode.key(12, 4),
                ScopedNode.key(7, 1)), slots.stream().map(ScopedNode::key).toList());
        assertEquals(6, TargetAssignment.maxLocks(slots, 0));
        assertEquals(1, TargetAssignment.maxLocks(slots, 1));
        assertEquals(1, TargetAssignment.maxLocks(List.of(), 0));
        var targets = List.of(target(1), target(2), target(3), target(4), target(5), target(6));
        TargetAssignment.assign(POS, slots, targets, null, 0, 0);
        var ev = new GraphEvaluator(root);
        ev.setRadarPos(POS);
        ev.setTargetLookup(TargetAssignment::getTarget);
        ev.evaluate(List.of(), Map.of(), 0.05f);
        assertEquals(1f, ev.getNodeOutput(-1, 1, 3));
        assertEquals(3f, ev.getNodeOutput(a.id, 1, 3));
        assertEquals(6f, ev.getNodeOutput(b.id, 1, 3));
        assertEquals(6, TargetAssignment.getTarget(POS, ScopedNode.key(b.id, 1)).entityId());

        TargetAssignment.assign(POS, slots, targets, Set.of(1, 3, 5, 6), 0, 3);
        ev.evaluate(List.of(), Map.of(), 0.05f);
        assertEquals(3f, ev.getNodeOutput(-1, 1, 3));
        assertEquals(6f, ev.getNodeOutput(a.id, 1, 3));
        assertNull(TargetAssignment.getTarget(POS, ScopedNode.key(b.id, 1)));
        for (int pin = 0; pin < 5; pin++) assertEquals(0f, ev.getNodeOutput(b.id, 1, pin));

        TargetAssignment.assign(POS, slots, targets, Set.of(4, 6), 1, 0);
        ev.evaluate(List.of(), Map.of(), 0.05f);
        for (var slot : slots) assertEquals(4f, ev.getNodeOutput(slot.ownerNodeId(), slot.node().id, 3));
        root.removeNode(b.id);
        TargetAssignment.assign(POS, TargetAssignment.outputs(root), targets, null, 0, 0);
        assertNull(TargetAssignment.getTarget(POS, ScopedNode.key(b.id, 1)));
    }
}
