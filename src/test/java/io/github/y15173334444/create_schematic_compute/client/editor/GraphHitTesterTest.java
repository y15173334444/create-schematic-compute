package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 命中测试纯静态的几何锚：线段最近点（含端点钳制与零长段）与 A/B 层命中次序。
 * 刀 1 承诺的纯函数单测。 / Pure-static anchors for the hit tester: closest point on
 * segment (endpoint clamping, zero-length) and the A/B layer hit order — the
 * unit-test seed promised by cut 1.
 */
class GraphHitTesterTest {

    private static GraphNode node(NodeType type, int sortB) {
        var n = new GraphNode(1, type, 0, 0);
        n.sortB = sortB;
        return n;
    }

    @Test
    void closestOnSegmentMeasuresPerpendicular() {
        float[] out = new float[2];
        float d = GraphHitTester.closestOnSegment(4f, 3f, 0f, 0f, 10f, 0f, out);
        assertEquals(3f, d, 1e-4f);
        assertEquals(4f, out[0], 1e-4f);
        assertEquals(0f, out[1], 1e-4f);
    }

    @Test
    void closestOnSegmentClampsToEndpoints() {
        float[] out = new float[2];
        float d = GraphHitTester.closestOnSegment(12f, 5f, 0f, 0f, 10f, 0f, out);
        assertEquals((float) Math.sqrt(29), d, 1e-4f);
        assertEquals(10f, out[0], 1e-4f);
        // 零长段退化到端点 / a zero-length segment degenerates to its endpoint
        float d2 = GraphHitTester.closestOnSegment(3f, 4f, 0f, 0f, 0f, 0f, out);
        assertEquals(5f, d2, 1e-4f);
        assertEquals(0f, out[0], 1e-4f);
    }

    @Test
    void hitOrderPutsCommentsBehindAndHigherSortBFirst() {
        var comment = node(NodeType.COMMENT, 9);
        var body = node(NodeType.ADD, 5);
        assertTrue(GraphHitTester.compareHitOrder(body, comment) < 0,
            "A=3 body beats the A=1 comment regardless of sortB");
        var lower = node(NodeType.ADD, 3);
        assertTrue(GraphHitTester.compareHitOrder(body, lower) < 0,
            "higher sortB draws later and hits first within the same A layer");
    }
}
