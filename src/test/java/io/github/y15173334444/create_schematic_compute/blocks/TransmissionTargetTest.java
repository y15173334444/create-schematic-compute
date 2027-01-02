package io.github.y15173334444.create_schematic_compute.blocks;

import io.github.y15173334444.create_schematic_compute.graph.GraphEvaluator;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.ScopedNode;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static io.github.y15173334444.create_schematic_compute.blocks.ProgrammableTransmissionBlockEntity.graphTargetRpm;
import static org.junit.jupiter.api.Assertions.*;

/** 变速器的整数目标与图内浮点转速。 / Integer transmission targets and in-graph floating-point RPM. */
class TransmissionTargetTest {
    @Test
    void onlyTheTransmissionRoundsAndLimitsTheSignedOutput() {
        var graph = new NodeGraph();
        var source = graph.addNode(NodeType.CONST, 0, 0);
        var speed = graph.addNode(NodeType.TX_OUT, 150, 0);
        var probe = graph.addNode(NodeType.DEBUG_PROBE, 300, 0);
        assertTrue(graph.addConnectionWithPinIds(source.id, "float:0", speed.id, "float:0"));
        assertTrue(graph.addConnectionWithPinIds(speed.id, "float:0", probe.id, "float:0"));
        var control = ScopedNode.first(graph, NodeType.TX_OUT);
        assertSame(speed, control.node());
        var evaluator = new GraphEvaluator(graph);
        record Sample(float input, int target, String display) {}
        var samples = List.of(new Sample(64.75f, 65, "65 (proxy)"),
            new Sample(300, 256, "256 (proxy)"), new Sample(-300, -256, "256 (proxy)"));
        for (int sign : List.of(1, -1)) {
            speed.params[0] = sign == -1 ? 1 : 0;
            for (var sample : samples) {
                source.params[0] = sample.input();
                evaluator.evaluate(List.of(), Map.of(), .05f);
                float raw = evaluator.getNodeOutput(control.ownerNodeId(), control.node().id, 0);
                assertEquals(sign * sample.input(), raw);
                assertEquals(raw, evaluator.getNodeInput(probe.id, 0));
                int target = graphTargetRpm(raw, 256);
                assertEquals(sign * sample.target(), target);
                assertEquals(sample.display(), TransmissionScrollDisplay.valueBoxText(target, true, "(proxy)"));
                assertEquals(raw > 0 ? 32 : -32, graphTargetRpm(raw, 32));
            }
        }
        assertTrue(graph.removeConnectionByPinIds(source.id, "float:0", speed.id, "float:0"));
        evaluator.evaluate(List.of(), Map.of(), .05f);
        assertEquals(control, ScopedNode.first(graph, NodeType.TX_OUT));
        assertEquals(0, graphTargetRpm(evaluator.getNodeOutput(speed.id, 0), 256));
    }

    @Test
    void tiesRoundTowardPositiveInfinityAndNonFiniteCommandsStop() {
        assertEquals(-64, graphTargetRpm(-64.5f, 256));
        assertEquals(65, graphTargetRpm(64.5f, 256));
        for (float rpm : new float[]{Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY, Float.NaN})
            assertEquals(0, graphTargetRpm(rpm, 256));
    }
}
