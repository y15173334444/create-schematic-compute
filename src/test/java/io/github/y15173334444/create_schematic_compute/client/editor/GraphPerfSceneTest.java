package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeConnection;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 侧栏性能测试场景生成器的行为锚（headless）：空图特例、节点数与类型交替、链式连线、
 * 两张图互不共享、相机中心数学。防回潮：旧的 F10 生成器直接改用户当前图，这里钉住
 * 「全新独立图」的性质。
 * Behaviour anchors for the sidebar perf-scene generator (headless): the empty-graph
 * special case, node count and alternating types, chained wires, two independent graphs,
 * and the camera-centre maths. Anti-regression: the old F10 generator mutated the user's
 * current graph; these tests pin the "brand-new standalone graph" property.
 */
class GraphPerfSceneTest {

    @Test
    @DisplayName("空场景：build(0)/build(负数) 返回空图")
    void emptyScenes() {
        NodeGraph zero = GraphPerfScene.build(0);
        assertNotNull(zero);
        assertTrue(zero.nodes.isEmpty(), "0 nodes → empty graph");
        assertTrue(zero.connections.isEmpty(), "0 nodes → no wires");

        NodeGraph negative = GraphPerfScene.build(-7);
        assertTrue(negative.nodes.isEmpty(), "negative count → empty graph");
        assertTrue(negative.connections.isEmpty(), "negative count → no wires");
    }

    @Test
    @DisplayName("256/1024：节点数与网格坐标、ADD/PID 交替、链式连线 count-1")
    void buildsGridAndChain() {
        for (int count : new int[]{256, 1024}) {
            int cols = (int) Math.ceil(Math.sqrt(count));
            NodeGraph g = GraphPerfScene.build(count);
            assertEquals(count, g.nodes.size(), "node count for " + count);
            assertEquals(count - 1, g.connections.size(), "chained wires = count - 1 for " + count);
            for (int i = 0; i < count; i++) {
                GraphNode n = g.nodes.get(i);
                assertEquals(i % 2 == 0 ? NodeType.ADD : NodeType.PID, n.type,
                    "ADD/PID alternation at node " + i);
                assertEquals((i % cols) * 200f, n.x, 0f, "grid x at node " + i);
                assertEquals((i / cols) * 140f, n.y, 0f, "grid y at node " + i);
            }
            // 链式：第 i 条线 = nodes[i] 输出 0 → nodes[i+1] 输入 0（pinId 由 addConnection 解析）。
            // Chain: wire i = nodes[i] output 0 → nodes[i+1] input 0 (pinIds resolved at connect).
            for (int i = 0; i < count - 1; i++) {
                NodeConnection c = g.connections.get(i);
                assertEquals(g.nodes.get(i).id, c.fromId, "wire " + i + " source");
                assertEquals(g.nodes.get(i + 1).id, c.toId, "wire " + i + " target");
                assertEquals(0, c.fromPin, "wire " + i + " output pin 0");
                assertEquals(0, c.toPin, "wire " + i + " input pin 0");
            }
        }
    }

    @Test
    @DisplayName("独立性：两次 build 互不共享（改一张图不影响另一张）")
    void buildsAreIndependent() {
        NodeGraph a = GraphPerfScene.build(8);
        NodeGraph b = GraphPerfScene.build(8);
        assertNotSame(a, b, "two builds are different graph instances");
        assertNotSame(a.nodes.get(0), b.nodes.get(0), "node objects are not shared");
        assertEquals(8, a.nodes.size());
        assertEquals(7, a.connections.size());

        // 改 a：加一个节点、删一个节点——b 必须完全不变。
        // Mutate a: add a node, remove a node — b must not move at all.
        a.addNode(NodeType.CONST, 0f, 0f);
        a.removeNode(a.nodes.get(0).id);
        assertEquals(8, a.nodes.size(), "a lost one and gained one");
        assertEquals(8, b.nodes.size(), "b keeps its 8 nodes");
        assertEquals(7, b.connections.size(), "b keeps its 7 wires");
        assertNotSame(a.nodes.get(0), b.nodes.get(0), "node objects remain unshared after edits");
    }

    @Test
    @DisplayName("相机中心：count=0 特例 {0,0}，256/1024 精确取网格中点")
    void centerMath() {
        assertArrayEquals(new float[]{0f, 0f}, GraphPerfScene.center(0), 0f, "0 nodes → {0,0}");
        assertArrayEquals(new float[]{0f, 0f}, GraphPerfScene.center(-3), 0f, "negative → {0,0}");
        // 256：cols = 16、rows = 16 → cx = 16*200/2 = 1600、cy = 16*140/2 = 1120。
        // 1024：cols = 32、rows = 32 → cx = 3200、cy = 2240。
        assertArrayEquals(new float[]{1600f, 1120f}, GraphPerfScene.center(256), 0f, "256 centre");
        assertArrayEquals(new float[]{3200f, 2240f}, GraphPerfScene.center(1024), 0f, "1024 centre");
        // 非完全平方：300 → cols = ceil(√300) = 18、rows = ceil(300/18) = 17。
        // Non-perfect square: 300 → cols = 18, rows = 17.
        assertArrayEquals(new float[]{1800f, 1190f}, GraphPerfScene.center(300), 0f, "300 centre");
    }
}
