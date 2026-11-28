package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;

import java.util.Map;
import java.util.Set;

/** 无宿主、无求值的内置演示图。 / Built-in demo graph with no host or evaluation. */
final class GraphIdleDemo {
    // 公式宽 240，两侧节点各宽 140；中心距留出 28 图像素的连线。
    // The 240-wide formula and 140-wide neighbors leave 28 graph pixels for each wire.
    static final int SIDE_X = 218;
    static final int INPUT_Y = 18;
    static final int FORMULA_Y = -22;
    static final int OUTPUT_Y = 14;

    private static final double PULSE_PERIOD = 3.6;
    private static final int NO_MOUSE = -10_000;
    private final NodeGraph graph = createGraph();
    private final NodeRenderer renderer;
    private final GraphNode input, formula, output;
    private final Map<Integer, GraphEditor.EditState> panels;
    private float anchorX, anchorY, localZoom;
    private final NodeRenderer.CoordMapper c2sX = x -> anchorX + x * localZoom;
    private final NodeRenderer.CoordMapper c2sY = y -> anchorY + y * localZoom;

    GraphIdleDemo(Screen screen) {
        input = graph.nodes.get(0);
        formula = graph.nodes.get(1);
        output = graph.nodes.get(2);
        renderer = new NodeRenderer(c2sX, c2sY, screen);
        panels = Map.of(input.id, NodeEditStateFactory.createIdlePreview(graph, input),
                formula.id, NodeEditStateFactory.createIdlePreview(graph, formula),
                output.id, NodeEditStateFactory.createIdlePreview(graph, output));
    }

    static NodeGraph createGraph() {
        NodeGraph graph = new NodeGraph();
        GraphNode input = graph.addNode(NodeType.CONST, 0, 0);
        input.params[0] = 7f;
        GraphNode formula = graph.addNode(NodeType.FORMULA, 0, 0);
        formula.formula = "A * 2";
        // 没有旧连线需要保留，让解析从最小引脚数开始。 / No old wires to preserve; parse from the minimum pin count.
        formula.dynamicInputCount = 1;
        formula.ensureScriptParsed(); // 仅解析引脚，不运行公式。 / Derive pins without running the formula.
        GraphNode output = graph.addNode(NodeType.DEBUG_PROBE, 0, 0);
        center(input, -SIDE_X, INPUT_Y);
        center(formula, 0, FORMULA_Y);
        center(output, SIDE_X, OUTPUT_Y);
        // 固定示例轨迹，不运行本地求值器。 / Fixed illustrative trace, not client-side evaluation.
        java.util.Arrays.fill(output.probeHistory, 14f);
        output.probeCount = output.probeHistory.length;
        // 使用正常接线入口保存稳定 pinId。 / Use the normal wire creation path to retain stable pin IDs.
        graph.addConnection(input.id, 0, formula.id, 0);
        graph.addConnection(formula.id, 0, output.id, 0);
        return graph;
    }

    private static void center(GraphNode n, float x, float y) {
        n.x = x - NodeRenderer.nw(n) * 0.5f;
        n.y = y - NodeRenderer.nh(n) * 0.5f;
    }

    /** 在调用方已设好的投影下绘制；beat 为秒。 / Draw inside the caller's projection; beat is in seconds. */
    void render(GuiGraphics g, int width, int height, float zoom, double beat, NodeType featured) {
        if (width <= 0 || height <= 0 || !Float.isFinite(zoom) || zoom <= 0) return;
        anchorX = width * 0.5f;
        anchorY = height * 0.5f;
        localZoom = zoom;
        renderer.renderConnections(g, graph, 0, 0, zoom);
        double phase = beat % PULSE_PERIOD;
        drawPulse(g, input, formula, phase / 0.95);
        drawPulse(g, formula, output, (phase - 1.18) / 0.95);
        Set<Integer> expanded = featured == null ? Set.of() : Set.of(switch (featured) {
            case CONST -> input.id;
            case FORMULA -> formula.id;
            case DEBUG_PROBE -> output.id;
            default -> throw new IllegalArgumentException("Not a demo node: " + featured);
        });
        renderer.renderNodes(g, graph, graph.nodes, Set.of(), null, expanded, panels,
                0, 0, zoom, NO_MOUSE, NO_MOUSE, null, Map.of());
    }

    private void drawPulse(GuiGraphics g, GraphNode from, GraphNode to, double progress) {
        if (!(progress > 0 && progress < 1)) return;
        var a = WireGeometry.fromAnchor(from, 0, localZoom);
        var b = WireGeometry.toAnchor(to, 0, localZoom);
        // 根部像素吸附与贝塞尔采样都沿用原生连线实现。
        // Use the same snapped roots and Bézier sampling as the native wires.
        float x = WireGeometry.bezierX(ScreenTransform.anchorX(c2sX, from, a, localZoom),
                ScreenTransform.anchorX(c2sX, to, b, localZoom), (float) progress);
        float y = WireGeometry.bezierY(ScreenTransform.anchorY(c2sY, from, a, localZoom),
                ScreenTransform.anchorY(c2sY, to, b, localZoom), (float) progress);
        float radius = Math.max(0.55f, localZoom * 0.9f);
        int alpha = (int) (156 * Math.min(1, Math.min(progress, 1 - progress) * 6));
        var pose = g.pose();
        pose.pushPose();
        try {
            pose.translate(x, y, 0);
            pose.scale(radius, radius, 1);
            g.fill(-1, -1, 1, 1, (alpha << 24) | 0xFFE2A2);
        } finally {
            pose.popPose();
        }
    }
}
