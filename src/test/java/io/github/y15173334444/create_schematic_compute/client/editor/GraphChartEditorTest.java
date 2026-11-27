package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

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
    void insertAndRemoveFloatRoundTrip() {
        float[] arr = {1f, 2f, 4f};
        float[] ins = GraphChartEditor.insertFloat(arr, 2, 3f);
        assertArrayEquals(new float[]{1f, 2f, 3f, 4f}, ins);
        assertArrayEquals(arr, GraphChartEditor.removeFloat(ins, 2),
            "insert then remove restores the original");
    }

    @Test
    void curveNodesUseFixedYRanges() {
        var ch = chart();
        var amp = new GraphNode(1, NodeType.AMP, 0, 0);
        float[] ys = ch.yScale(amp);
        assertEquals(0f, ys[0], 1e-4f, "AMP range starts at 0");
        assertEquals(80f, ys[1], 1e-4f, "AMP yMax=1 → 80px per unit");
        assertEquals(80f, ys[3], 1e-4f);
        var ws = new GraphNode(2, NodeType.WSHAPE, 0, 0);
        float[] ysw = ch.yScale(ws);
        assertEquals(40f, ysw[1], 1e-4f, "WSHAPE yMax=2 (overdrive) → 40px per unit");
    }

    @Test
    void valueScreenMappingIsInverse() {
        var ch = chart();
        float[] ys = {0f, 40f, 18f, 80f};
        for (float v : new float[]{0f, 0.5f, 1.75f, 2f}) {
            float sy = ch.valueToScreenY(ys, v);
            assertEquals(v, ch.screenYToValue(ys, sy), 1e-4f,
                "value → screen Y → value round-trips");
        }
    }
}
