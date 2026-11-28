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
}
