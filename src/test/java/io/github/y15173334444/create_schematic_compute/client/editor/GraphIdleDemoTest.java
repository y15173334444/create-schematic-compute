package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GraphIdleDemoTest {
    @Test
    void expandsTheIntroducedNodeAndClosesPanelsBetweenIntroductions() {
        assertNull(GraphIdleShowcase.featuredNode(2));
        assertEquals(NodeType.CONST, GraphIdleShowcase.featuredNode(6));
        assertNull(GraphIdleShowcase.featuredNode(8.5));
        assertEquals(NodeType.FORMULA, GraphIdleShowcase.featuredNode(10));
        assertEquals(NodeType.DEBUG_PROBE, GraphIdleShowcase.featuredNode(14));
        assertNull(GraphIdleShowcase.featuredNode(19));
    }

    @Test
    void formulaHasOnlyTheInputUsedByItsScriptAndFeedsAProbe() {
        var graph = GraphIdleDemo.createGraph();
        var formula = graph.nodes.stream().filter(n -> n.type == NodeType.FORMULA).findFirst().orElseThrow();
        assertEquals("A * 2", formula.formula);
        assertEquals(1, formula.functionalInputs());
        assertEquals("A", formula.inputLabel(0));
        var incoming = graph.connections.stream().filter(w -> w.toId == formula.id).findFirst().orElseThrow();
        assertEquals(formula.inputPinId(0), incoming.toPinId);
        var outgoing = graph.connections.stream().filter(w -> w.fromId == formula.id).findFirst().orElseThrow();
        assertEquals(NodeType.DEBUG_PROBE, graph.findNode(outgoing.toId).type);
    }

    @Test
    void thePulseFliesWireByWireAndAnchorsAtTheWindowEnds() {
        var graph = GraphIdleDemo.createGraph();
        var in = WireGeometry.fromAnchor(graph.nodes.get(0), 0, 1f);
        var fmLeft = WireGeometry.toAnchor(graph.nodes.get(1), 0, 1f);
        var fmRight = WireGeometry.fromAnchor(graph.nodes.get(1), 0, 1f);
        var out = WireGeometry.toAnchor(graph.nodes.get(2), 0, 1f);

        // 布局钉：两条连线各留 28 图像素——节点宽度规则变了布局必须跟着走（探针改宽体
        // 后曾把 wire2 压成倒走 22px）。 / Layout pin: both wires keep 28 graph pixels —
        // when width rules change the layout must follow (the wide probe once squeezed
        // wire 2 into a backwards 22px hop).
        assertEquals(28, fmLeft.x() - in.x(), 1e-4);
        assertEquals(28, out.x() - fmRight.x(), 1e-4);

        // 第 6 拍（beat 18.0）发射、18.95 入体、19.18 穿出、20.13 落地。
        var launch = GraphIdleDemo.pulseAt(graph, 18.0);
        assertEquals(in.x(), launch.x(), 1e-6);
        assertEquals(in.y(), launch.y(), 1e-6);
        var mid1 = GraphIdleDemo.pulseAt(graph, 18.4);
        assertTrue(mid1.x() > in.x() && mid1.x() < fmLeft.x());
        var exit = GraphIdleDemo.pulseAt(graph, 19.18);
        assertEquals(fmRight.x(), exit.x(), 1e-6);
        var mid2 = GraphIdleDemo.pulseAt(graph, 19.6);
        assertTrue(mid2.x() > fmRight.x() && mid2.x() < out.x());
        // 间隙与落地后脉冲不可见。 / The pulse hides in the gap and after landing.
        assertNull(GraphIdleDemo.pulseAt(graph, 19.0));
        assertNull(GraphIdleDemo.pulseAt(graph, 17.0));
        assertNull(GraphIdleDemo.pulseAt(graph, 20.5));
    }

    @Test
    void theDemoGraphBuildsDeterministicallyForCameraQueries() {
        // 跟拍镜头（Showcase 的静态 PULSE_GRAPH）与绘制用的实例图必须逐点同位。
        // The follow camera's static PULSE_GRAPH must match the drawn instance graph point for point.
        var a = GraphIdleDemo.createGraph();
        var b = GraphIdleDemo.createGraph();
        for (int i = 0; i < a.nodes.size(); i++) {
            assertEquals(a.nodes.get(i).x, b.nodes.get(i).x, 1e-6);
            assertEquals(a.nodes.get(i).y, b.nodes.get(i).y, 1e-6);
        }
        assertEquals(GraphIdleDemo.launchX(a), GraphIdleDemo.launchX(b), 1e-6);
        assertEquals(GraphIdleDemo.landX(a), GraphIdleDemo.landX(b), 1e-6);
    }
}
