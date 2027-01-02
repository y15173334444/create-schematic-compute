package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.EvalSnapshot;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 曲线编辑纯静态/纯映射的锚：insertFloat/removeFloat 往返、AMP/WSHAPE 固定值域刻度、
 * 屏幕 Y 与数值互逆。刀 7 承诺的纯函数单测。 / Anchors for the chart face's pure
 * statics and mappings: insertFloat/removeFloat round-trips, the fixed AMP/WSHAPE
 * y-ranges, and the screen-Y/value inverses — the unit-test seed promised by cut 7.
 */
class GraphChartEditorTest {

    private static final class StubScreen extends Screen {
        StubScreen() { super(Component.literal("t")); }
        void size(int w, int h) { this.width = w; this.height = h; }
        @Override public void render(GuiGraphics g, int mx, int my, float pt) {}
    }

    private static final class StubHost implements GraphEditor.Host {
        final NodeGraph graph;
        final Screen screen;
        StubHost(NodeGraph g, Screen s) { graph = g; screen = s; }
        @Override public NodeGraph getGraph() { return graph; }
        @Override public void saveGraph() {}
        @Override public void toggleRunning(boolean start) {}
        @Override public boolean isRunning() { return false; }
        @Override public Screen asScreen() { return screen; }
    }

    private static GraphChartEditor chart() {
        var screen = new StubScreen();
        screen.size(800, 600);
        var ed = new GraphEditor(new StubHost(new NodeGraph(), screen), screen);
        return ed.chart;
    }

    @Test
    void freezeRetainsTheReadingShownBeforeTheFirstTick() {
        var probe = new GraphNode(7, NodeType.DEBUG_PROBE, 0, 0);
        var cached = new EvalSnapshot(Map.of(probe.id, new float[]{7}), Map.of(), Map.of(), Map.of(), Map.of());
        assertNull(GraphChartEditor.probeReading(probe, null, -1, true));
        assertNull(GraphChartEditor.probeReading(probe, EvalSnapshot.EMPTY, -1, true));
        assertEquals(new GraphChartEditor.ProbeReading(7, true),
            GraphChartEditor.probeReading(probe, cached, -1, true));
        assertEquals(0, probe.probeCount);
        GraphChartEditor.toggleProbeFreeze(probe, cached, -1, true);
        assertTrue(probe.probeFrozen);
        var changed = new EvalSnapshot(Map.of(probe.id, new float[]{9}), Map.of(), Map.of(), Map.of(), Map.of());
        assertEquals(new GraphChartEditor.ProbeReading(7, false),
            GraphChartEditor.probeReading(probe, changed, -1, true));
        GraphChartEditor.toggleProbeFreeze(probe, changed, -1, true);
        assertEquals(new GraphChartEditor.ProbeReading(9, true),
            GraphChartEditor.probeReading(probe, changed, -1, true));
        GraphChartEditor.toggleProbeFreeze(probe, cached, -1, true);
        assertEquals(1, probe.probeCount);
    }

    @Test
    void stoppedGraphShowsCachedValueWithoutExtendingTheTrend() {
        var graph = new NodeGraph();
        var probe = graph.addNode(NodeType.DEBUG_PROBE, 0, 0);
        var cached = new EvalSnapshot(Map.of(probe.id, new float[]{3}), Map.of(), Map.of(), Map.of(), Map.of());
        GraphChartEditor.sampleProbes(graph, cached, -1, false);
        assertEquals(0, probe.probeCount);
        var last = new GraphChartEditor.ProbeReading(3, false);
        assertEquals(last, GraphChartEditor.probeReading(probe, cached, -1, false));
        GraphChartEditor.sampleProbes(graph, cached, -1, true);
        GraphChartEditor.sampleProbes(graph, cached, -1, false);
        assertEquals(1, probe.probeCount);
        assertEquals(last, GraphChartEditor.probeReading(probe, EvalSnapshot.EMPTY, -1, true));
    }

    @Test
    void missingProbeOutputIsNotAZeroSample() {
        var graph = new NodeGraph();
        var probe = graph.addNode(NodeType.DEBUG_PROBE, 0, 0);
        var other = graph.addNode(NodeType.CONST, 0, 0);
        var missing = new EvalSnapshot(Map.of(other.id, new float[]{4}), Map.of(), Map.of(), Map.of(), Map.of());
        GraphChartEditor.sampleProbes(graph, missing, -1, true);
        assertEquals(0, probe.probeCount);
        var zero = new EvalSnapshot(Map.of(probe.id, new float[]{0}), Map.of(), Map.of(), Map.of(), Map.of());
        GraphChartEditor.sampleProbes(graph, zero, -1, true);
        GraphChartEditor.sampleProbes(graph, missing, -1, true);
        assertEquals(1, probe.probeCount);
        assertEquals(1, probe.probeHead);
        assertEquals(0f, probe.probeHistory[0]);
        assertEquals(0, other.probeCount);
    }

    @Test
    void subgraphProbeIgnoresMissingPinsAndSamplesOnlyItsOwnGraph() {
        var graph = new NodeGraph();
        var probe = graph.addNode(NodeType.DEBUG_PROBE, 0, 0);
        var snapshot = new EvalSnapshot(Map.of(probe.id, new float[]{8}), Map.of(),
            Map.of(2, Map.of(probe.id, new float[0]), 3, Map.of(probe.id, new float[]{-2})),
            Map.of(), Map.of());
        GraphChartEditor.sampleProbes(graph, snapshot, 1, true);
        GraphChartEditor.sampleProbes(graph, snapshot, 2, true);
        assertEquals(0, probe.probeCount);
        GraphChartEditor.sampleProbes(graph, snapshot, 3, true);
        GraphChartEditor.sampleProbes(graph, snapshot, 3, true);
        probe.probeFrozen = true;
        GraphChartEditor.sampleProbes(graph, snapshot, -1, true);
        assertEquals(2, probe.probeCount);
        assertEquals(-2f, probe.probeHistory[1]);
    }

    @Test
    void insertAndRemoveFloatRoundTrip() {
        float[] arr = {1f, 2f, 4f};
        float[] ins = GraphChartEditor.insertFloat(arr, 2, 3f);
        assertArrayEquals(new float[]{1f, 2f, 3f, 4f}, ins);
        assertArrayEquals(arr, GraphChartEditor.removeFloat(ins, 2),
            "insert then remove restores the original");
    }

    @Test
    void waveShaperLabelsBothAudioPinsWithoutChangingTheirIds() {
        var shape = new GraphNode(2, NodeType.WSHAPE, 0, 0);
        assertAll(
            () -> assertEquals("pin.create_schematic_compute.audio", shape.inputLabel(0)),
            () -> assertEquals("pin.create_schematic_compute.audio", shape.outputLabel(0)),
            () -> assertEquals("audio:0", shape.inputPinId(0)),
            () -> assertEquals("audio:0", shape.outputPinId(0)));
    }

    @Test
    void regularWaveShaperDragKeepsItsPreciseCoordinatesNearThePracticeGoal() {
        var ch = chart();
        var wave = ch.ed.getGraph().addNode(NodeType.WSHAPE, -70, 15);
        wave.curveX = new float[]{0, .5f, 1};
        wave.curveY = new float[]{0, 1, 1};
        ch.ed.zoom = 1.25f;
        // 在目标右下方偏两个局部像素，正式节点必须保留实际落点。
        // Drop two local pixels below and to the right of the goal. A regular node must not snap.
        ch.updateControlPoint(wave, 1, ch.ed.c2sX(wave.x + 122), ch.ed.c2sY(wave.y + 72));
        assertEquals(120f / 236, wave.curveX[1], 1e-5f);
        assertEquals(1.45f, wave.curveY[1], 1e-5f);
    }

    @Test
    void curveNodesUseFixedYRanges() {
        var amp = new GraphNode(1, NodeType.AMP, 0, 0);
        float[] ys = GraphChartEditor.yScale(amp);
        assertEquals(0f, ys[0], 1e-4f, "AMP range starts at 0");
        assertEquals(80f, ys[1], 1e-4f, "AMP yMax=1 → 80px per unit");
        assertEquals(80f, ys[3], 1e-4f);
        var ws = new GraphNode(2, NodeType.WSHAPE, 0, 0);
        float[] ysw = GraphChartEditor.yScale(ws);
        assertEquals(40f, ysw[1], 1e-4f, "WSHAPE yMax=2 (overdrive) → 40px per unit");
    }

    @Test
    void valueScreenMappingIsInverse() {
        float[] ys = {0f, 40f, 18f, 80f};
        for (float v : new float[]{0f, 0.5f, 1.75f, 2f}) {
            float sy = GraphChartEditor.valueToScreenY(ys, v);
            assertEquals(v, GraphChartEditor.screenYToValue(ys, sy), 1e-4f,
                "value → screen Y → value round-trips");
        }
    }
}
