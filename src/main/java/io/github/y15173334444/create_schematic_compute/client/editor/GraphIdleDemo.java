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
    // 公式与探针同为 240 宽体（SpatialIndex.nwStatic），常量 140；两条连线各留 28 图像素：
    // 218 = 120+70+28，268 = 120+120+28。探针曾按 140 宽排在 218，左缘 98 反压进公式体 22px、
    // wire2 倒走——跟拍镜头把这一布局缺陷顶了出来。
    // The formula and probe are both 240-wide (SpatialIndex.nwStatic), the constant 140; each
    // wire keeps 28 graph pixels: 218 = 120+70+28, 268 = 120+120+28. The probe once sat at 218
    // sized 140, its left edge (98) eating 22px into the formula with wire 2 running backwards —
    // the follow camera flushed that layout defect out.
    static final int SIDE_X = 218;
    static final int PROBE_X = 268;
    static final int INPUT_Y = 18;
    static final int FORMULA_Y = -22;
    static final int OUTPUT_Y = 14;

    /** 脉冲节拍周期（第 6 拍发射 = 5·PULSE_PERIOD）。 / The pulse beat period (beat 6 launches at 5·PULSE_PERIOD). */
    static final double PULSE_PERIOD = 3.6;
    /** 单段连线飞行时长与两段之间的间隙（跟拍镜头的时序单源）。 / Per-wire flight time and the gap between wires (the follow camera's timing source). */
    static final double WIRE_SECONDS = 0.95, WIRE_GAP = 1.18;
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
        center(output, PROBE_X, OUTPUT_Y);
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

    /** 信号脉冲的图空间位置（跟拍镜头查询用）。飞行期返回位置（发射/穿出瞬间取锚点）；
     *  两段连线之间的间隙与落地后返回 null。与 {@link #drawPulse} 同源 WireGeometry 原语。
     *  The signal pulse's graph-space position (queried by the follow camera). In flight it
     *  returns the position (launch/exit instants yield the anchors); between the two wires
     *  and after landing it returns null. Built on the same WireGeometry primitives as the
     *  drawn pulse. */
    record Pulse(double x, double y) {}

    static Pulse pulseAt(NodeGraph graph, double beat) {
        double phase = beat % PULSE_PERIOD;
        // 双精度余数在周期边界会误舍（18.0 % 3.6 ⇒ 3.6−ε，商截断到 4）：不吸附的话
        // 发射瞬间会被读成“上一拍已落地”。 / Double remainders mis-round at the period
        // boundary (18.0 % 3.6 ⇒ 3.6−ε with the quotient truncated to 4): without the snap
        // the launch instant reads as “the previous beat already landed”.
        if (phase > PULSE_PERIOD - 1e-9) phase = 0;
        Pulse p = wirePulse(graph, 0, phase / WIRE_SECONDS);
        return p != null ? p : wirePulse(graph, 1, (phase - WIRE_GAP) / WIRE_SECONDS);
    }

    private static Pulse wirePulse(NodeGraph graph, int wire, double progress) {
        // 容差吞掉穿出瞬间 phase−WIRE_GAP 的负余数，钳回锚点。 / The slack eats the tiny
        // negative remainder at the exit instant and clamps back onto the anchor.
        if (!(progress >= -1e-9 && progress < 1)) return null;
        progress = Math.max(0, progress);
        var a = WireGeometry.fromAnchor(graph.nodes.get(wire), 0, 1f);
        var b = WireGeometry.toAnchor(graph.nodes.get(wire + 1), 0, 1f);
        return new Pulse(WireGeometry.bezierX(a.x(), b.x(), (float) progress),
                WireGeometry.bezierY(a.y(), b.y(), (float) progress));
    }

    /** 跟拍窗两端的图空间 X：发射锚（常量输出脚）与落地锚（探针输入脚）。
     *  The follow window's graph-space X ends: the launch anchor (constant's output pin) and the landing anchor (probe's input pin). */
    static double launchX(NodeGraph graph) { return WireGeometry.fromAnchor(graph.nodes.get(0), 0, 1f).x(); }

    static double landX(NodeGraph graph) { return WireGeometry.toAnchor(graph.nodes.get(2), 0, 1f).x(); }

    /** 在调用方已设好的投影下绘制；beat 为秒。 / Draw inside the caller's projection; beat is in seconds. */
    void render(GuiGraphics g, int width, int height, float zoom, double beat, NodeType featured) {
        if (width <= 0 || height <= 0 || !Float.isFinite(zoom) || zoom <= 0) return;
        anchorX = width * 0.5f;
        anchorY = height * 0.5f;
        localZoom = zoom;
        renderer.renderConnections(g, graph, 0, 0, zoom);
        double phase = beat % PULSE_PERIOD;
        drawPulse(g, input, formula, phase / WIRE_SECONDS);
        drawPulse(g, formula, output, (phase - WIRE_GAP) / WIRE_SECONDS);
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
