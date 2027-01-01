package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Port;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Wire;
import io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase;
import io.github.y15173334444.create_schematic_compute.client.editor.WireGeometry.Pt;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** 教程专用视角和手势。接线与读数均由课程提供。
 *  A private tutorial camera and gestures. The lesson owns both the wires and the readout. */
final class TutorialCanvas {
    private static final int GAP = 52, ROW_GAP = 24, NO_MOUSE = -10_000;
    private static final float MIN_ZOOM = 0.4f;

    // 行号只用于固定示例图的几何定位。输入、输出可以共享同一个 pinId。
    // Cache rows only for geometry in this fixed diagram. Input and output IDs can coincide.
    private record Pin(GraphNode node, int row) {}
    private final Map<Port, Pin> inputs = new LinkedHashMap<>(), outputs = new LinkedHashMap<>();
    private Map<Port, Port> mirrored = Map.of();
    private final NodeGraph graph = new NodeGraph();
    private final GraphNode subject;
    private final NodeRenderer renderer;
    private final TutorialPanelView panel;
    private boolean inPanel;
    private Map<Integer, GraphEditor.EditState> panels;
    private final float halfW, halfH;
    private int left, top, width, height;
    private float camX, camY, zoom = 1, fit = 1, relativeZoom = 1;
    private int panButton = -1;
    private Port pending, attemptedPin, attemptedSource;

    TutorialCanvas(Screen screen, NodeTutorial course) {
        renderer = new NodeRenderer(this::screenX, this::screenY, screen);
        panel = course.panel() == null ? null : new TutorialPanelView(screen, course);
        inPanel = panel != null;
        var nodes = new HashMap<String, GraphNode>();
        var columns = new TreeMap<Integer, List<GraphNode>>();
        for (var spec : course.nodes()) {
            var node = TutorialGraphs.add(graph, spec);
            nodes.put(spec.key(), node);
            columns.computeIfAbsent(spec.column(), ignored -> new ArrayList<>()).add(node);
            for (int i = 0; i < node.functionalInputs(); i++)
                inputs.put(new Port(spec.key(), node.inputPinId(i)), new Pin(node, i));
            for (int i = 0; i < node.outputs(); i++)
                outputs.put(new Port(spec.key(), node.outputPinId(i)), new Pin(node, i));
        }
        subject = nodes.get(course.target());

        // 各列按声明顺序独立居中，计入常量的只读参数框、附属体部带和主节点下方的读数。
        // Center each column in declaration order, including constant fields, addon bodies and the readout.
        float x = 0, maxHeight = 0;
        for (var column : columns.values()) {
            float y = 0;
            int columnWidth = 0;
            for (var node : column) {
                columnWidth = Math.max(columnWidth, NodeRenderer.nw(node));
                node.y = y;
                y += nodeHeight(node) + ROW_GAP;
                if (node == subject) y += 20;
            }
            float columnHeight = y - ROW_GAP;
            for (var node : column) {
                node.x = x + (columnWidth - NodeRenderer.nw(node)) / 2f;
                node.y -= columnHeight / 2;
            }
            maxHeight = Math.max(maxHeight, columnHeight);
            x += columnWidth + GAP;
        }
        halfW = (x - GAP) / 2;
        halfH = maxHeight / 2;
        for (var node : graph.nodes) node.x -= halfW;
    }

    private static float nodeHeight(GraphNode node) {
        return NodeRenderer.nh(node) + (node.type == NodeType.CONST ? EditPanel.expandedEditHeight(node, null) + 4 : 0);
    }

    String title() { return NodeRenderer.nodeTitle(subject); }

    // 只把变化的接线映射到示例图。重播和进入练习时同样由课程决定接线。
    // Mirror only changed connections. The lesson also owns the wiring on replay and practice reset.
    NodeGraph preview(TutorialLesson lesson) {
        if (lesson.showingPanel()) return panel.sync(lesson);
        if (inPanel) {
            panel.cancel();
            inPanel = false;
        }
        var next = lesson.connections();
        if (mirrored.equals(next)) return graph;
        mirrored.forEach((to, from) -> {
            if (!from.equals(next.get(to)))
                graph.removeConnectionByPinIds(outputs.get(from).node.id, from.pinId(), inputs.get(to).node.id, to.pinId());
        });
        next.forEach((to, from) -> {
            if (!from.equals(mirrored.get(to)))
                graph.addConnectionWithPinIds(outputs.get(from).node.id, from.pinId(), inputs.get(to).node.id, to.pinId());
        });
        mirrored = Map.copyOf(next);
        return graph;
    }

    void layout(int x, int y, int width, int height) {
        if (inPanel) panel.layout(new TutorialUi.Box(x, y, width, height));
        left = x;
        top = y;
        if (this.width == width && this.height == height) return;
        this.width = width;
        this.height = height;
        if (width <= 0 || height <= 0) return;
        // 大图允许缩到编辑器下限。窗口恢复时仍用玩家选的相对倍率。
        // Allow larger diagrams to fit down to the editor floor. Preserve relative zoom across resizes.
        fit = Math.clamp(Math.min(width / (2f * halfW + 24), height / (2f * halfH + 24)),
            ScreenTransform.MIN_ZOOM, 1.65f);
        zoom = Math.clamp(relativeZoom * fit, Math.min(MIN_ZOOM, fit), ScreenTransform.MAX_ZOOM);
        limitPan();
    }

    private boolean contains(double x, double y) {
        return x >= left && x < left + width && y >= top && y < top + height;
    }

    // 与 GraphEditor 同步量化平移，避免拖动时节点和网格各自跳动。
    // Quantize translation as in GraphEditor so nodes and grid move together.
    private float screenX(float x) { return x * zoom + ScreenTransform.px(left + width / 2f + camX * zoom); }
    private float screenY(float y) { return y * zoom + ScreenTransform.px(top + height / 2f + camY * zoom); }

    private void limitPan() {
        // 至少保留一部分示例在视口内。 / Keep part of the example in view.
        float dx = Math.max(width / (2 * zoom), halfW - 16);
        float dy = Math.max(height / (2 * zoom), halfH - 16);
        camX = Math.clamp(camX, -dx, dx);
        camY = Math.clamp(camY, -dy, dy);
    }

    void scroll(double x, double y, double delta) {
        if (delta == 0 || !Double.isFinite(delta)) return;
        if (inPanel) panel.zoom(x, y, delta, false);
        else zoomAt(x, y, ScreenTransform.zoomStep(zoom, delta));
    }

    void pinch(double scale, double x, double y) {
        if (scale <= 0 || !Double.isFinite(scale)) return;
        if (inPanel) panel.zoom(x, y, scale, true);
        else zoomAt(x, y, ScreenTransform.pinchStep(zoom, scale));
    }

    private void zoomAt(double x, double y, float next) {
        if (dragging() || !contains(x, y)) return;
        next = Math.max(Math.min(MIN_ZOOM, fit), next);
        if (next == zoom) return;
        camX = ScreenTransform.anchorPanX(camX, x - left, width, zoom, next);
        camY = ScreenTransform.anchorPanY(camY, y - top, height, zoom, next);
        zoom = next;
        relativeZoom = zoom / fit;
        limitPan();
    }

    // 命中、引导框和连线跟随同一个像素吸附后的引脚锚点。
    // Hit testing, guidance and wires use the same pixel-snapped pin anchor.
    private Pt anchor(GraphNode node, Pt point) {
        return new Pt(ScreenTransform.anchorX(this::screenX, node, point, zoom),
            ScreenTransform.anchorY(this::screenY, node, point, zoom));
    }

    Pt input(Port port) {
        Pin pin = inputs.get(port);
        return anchor(pin.node, WireGeometry.toAnchor(pin.node, pin.row, zoom));
    }

    Pt output(Port port) {
        Pin pin = outputs.get(port);
        return anchor(pin.node, WireGeometry.fromAnchor(pin.node, pin.row, zoom));
    }

    // 多输出或没有输出时指向节点整体。 / Refer to the whole node if there is no single result pin.
    private Pt result() {
        if (subject.outputs() == 1) return anchor(subject, WireGeometry.fromAnchor(subject, 0, zoom));
        return new Pt(ScreenTransform.nodeX(this::screenX, subject) + NodeRenderer.nw(subject) * zoom / 2,
            ScreenTransform.nodeY(this::screenY, subject) + NodeRenderer.nh(subject) * zoom / 2);
    }

    // 小倍率下相邻行的命中范围有重叠，选最近的真实引脚。
    // At small scales adjacent rows overlap in hit space. Prefer the nearest real pin.
    private Port portAt(double x, double y, boolean input) {
        double radius = input ? Math.min(20, GAP * zoom / 2) : Math.min(GAP * zoom / 2, Math.max(7, 8 * zoom));
        double best = Double.POSITIVE_INFINITY;
        Port hit = null;
        for (var port : (input ? inputs : outputs).keySet()) {
            Pt p = input ? input(port) : output(port);
            double dx = Math.abs(p.x() - x), dy = Math.abs(p.y() - y);
            if (dx > radius || dy > NodeRenderer.PH * zoom / 2 + 2) continue;
            double distance = dx * dx + dy * dy;
            if (distance < best) {
                best = distance;
                hit = port;
            }
        }
        return hit;
    }

    boolean click(double x, double y, int button, TutorialLesson lesson) {
        if (!contains(x, y)) return false;
        if (lesson.showingPanel()) {
            panel.sync(lesson);
            panel.click(x, y, button, lesson);
            return true;
        }
        if (dragging() || panButton >= 0) return true;
        if (button == 0 && lesson.phase() == Phase.PRACTICE) {
            pending = portAt(x, y, false);
            if (dragging()) return true;
            Port pin = portAt(x, y, true);
            if (pin != null) {
                attemptedPin = pin;
                lesson.invalidWire();
                return true;
            }
        }
        if (button == 0 || button == EditorKeys.panMouseButton()) panButton = button;
        return true;
    }

    void drag(double x, double y, int button, double dx, double dy) {
        if (inPanel) {
            panel.drag(x, y, button, dx, dy);
            return;
        }
        if (button != panButton) return;
        camX += (float) dx / zoom;
        camY += (float) dy / zoom;
        limitPan();
    }

    void release(double x, double y, int button, TutorialLesson lesson) {
        if (lesson.showingPanel()) {
            panel.release(x, y, button, lesson);
            return;
        }
        if (button == panButton) panButton = -1;
        if (button != 0 || !dragging()) return;
        Port source = pending;
        cancelDrag();
        if (!contains(x, y) || lesson.phase() != Phase.PRACTICE) return;
        Port pin = portAt(x, y, true);
        if (pin != null) {
            attemptedPin = pin;
            lesson.connect(source, pin);
        } else {
            Port other = portAt(x, y, false);
            if (other != null && !other.equals(source)) {
                attemptedPin = null;
                attemptedSource = other;
                lesson.invalidWire();
            }
        }
    }

    boolean dragging() { return inPanel ? panel.dragging() : pending != null; }

    void cancelDrag() {
        if (inPanel) panel.cancel();
        pending = null;
        panButton = -1;
    }

    boolean deleteHovered(double x, double y, TutorialLesson lesson) {
        if (dragging() || panButton >= 0 || lesson.phase() != Phase.PRACTICE || !contains(x, y)) return false;
        Port pin = wireAt((float) x, (float) y, lesson);
        if (pin == null) return false;
        attemptedPin = pin;
        lesson.disconnect(pin);
        return true;
    }

    // 两条线可能交叉或共用输出，找鼠标最近的已画曲线。 / Shared sources and crossings need the nearest drawn curve.
    private Port wireAt(float x, float y, TutorialLesson lesson) {
        Port best = null;
        float distance = Math.max(4, 6 * zoom);
        float[] closest = new float[2];
        for (var wire : lesson.connections().entrySet()) {
            Pt from = output(wire.getValue()), to = input(wire.getKey());
            if (y < Math.min(from.y(), to.y()) - distance || y > Math.max(from.y(), to.y()) + distance) continue;
            float px = from.x(), py = from.y();
            int steps = Math.clamp((int) (Math.hypot(to.x() - px, to.y() - py) * 0.3), 10, 96);
            for (int i = 1; i <= steps; i++) {
                float t = i / (float) steps;
                float nx = WireGeometry.bezierX(from.x(), to.x(), t);
                float ny = WireGeometry.bezierY(from.y(), to.y(), t);
                float d = GraphHitTester.closestOnSegment(x, y, px, py, nx, ny, closest);
                if (d <= distance) {
                    best = wire.getKey();
                    distance = d;
                }
                px = nx;
                py = ny;
            }
        }
        return best;
    }

    // 视线和绘制共用贝塞尔线头、吸附引脚和画布变换。
    // Eyes and drawing use the same curve tip, snapped pins and canvas transform.
    private static float demoT(TutorialLesson lesson) {
        return Math.clamp(((float) lesson.demoProgress() - 0.18f) / 0.82f, 0, 1);
    }

    private Pt demoTip(Wire wire, float t) {
        Pt start = output(wire.from()), end = input(wire.to());
        return new Pt(WireGeometry.bezierX(start.x(), end.x(), t), WireGeometry.bezierY(start.y(), end.y(), t));
    }

    private Pt dragTip(Port target, int mx, int my) {
        return target == null ? new Pt(mx, my) : input(target);
    }

    Pt attention(TutorialLesson lesson, int mx, int my, boolean responding) {
        if (lesson.showingPanel()) return panel.attention();
        if (dragging()) return dragTip(contains(mx, my) ? portAt(mx, my, true) : null, mx, my);
        Wire demo = lesson.demoWire();
        if (demo != null) return demoTip(demo, demoT(lesson));
        if (!responding) return null;
        if (lesson.motion() == TutorialMotion.RETRY) {
            if (attemptedPin != null) return input(attemptedPin);
            if (attemptedSource != null) return output(attemptedSource);
        }
        return switch (lesson.phase()) {
            case INTRO, PREDICT -> lesson.focusInput() == null ? result() : input(lesson.focusInput());
            case RESULT -> result();
            default -> null;
        };
    }

    void render(GuiGraphics g, Font font, TutorialLesson lesson, int mx, int my) {
        if (width <= 0 || height <= 0) return;
        g.enableScissor(left, top, left + width, top + height);
        try {
            // 与待机演示共用编辑器的完整绘制流程。只读字段需要客户端字体，仅首次绘制时创建。
            // Use the idle demo's native editor passes. Preview fields need the client font, so build them on first draw.
            if (lesson.showingPanel()) {
                panel.render(g, lesson, mx, my);
                return;
            }
            preview(lesson);
            if (panels == null) {
                panels = new HashMap<>();
                for (var node : graph.nodes) {
                    if (node.type == NodeType.CONST) panels.put(node.id, NodeEditStateFactory.createIdlePreview(graph, node));
                }
            }
            renderer.renderGrid(g, camX, camY, zoom, left + width, top + height);
            renderer.renderConnections(g, graph, camX, camY, zoom);
            Phase phase = lesson.phase();
            boolean interactive = phase == Phase.PRACTICE && contains(mx, my) && panButton < 0;
            Port hovered = interactive && !dragging() ? wireAt(mx, my, lesson) : null;
            if (hovered != null) dragWire(g, lesson.source(hovered), input(hovered));
            Port target = interactive ? portAt(mx, my, true) : null;
            Wire demo = lesson.demoWire();
            Port focus = null;
            if (demo != null) {
                float t = demoT(lesson);
                Pt tip = demoTip(demo, t);
                focus = demo.from();
                dragWire(g, focus, tip);
                if (t > 0 && t < 1) {
                    int x = ScreenTransform.px(tip.x()), y = ScreenTransform.px(tip.y());
                    g.fill(x - 2, y - 2, x + 2, y + 2, NodeRenderer.CWD());
                }
                if (t > 0.35f) target = demo.to();
            } else if (dragging()) {
                focus = pending;
                dragWire(g, pending, dragTip(target, mx, my));
            } else {
                if (interactive) focus = portAt(mx, my, false);
                if (target == null && hovered == null) target = lesson.focusInput();
            }
            // 先画引导框，再画节点，避免小倍率下外框盖住引脚标签。
            // Paint guidance behind the nodes so it cannot overlap pin labels at small zoom levels.
            if (focus != null) highlight(g, output(focus), NodeRenderer.CWD());
            if (target != null) highlight(g, input(target),
                dragging() && lesson.source(target) != null ? NodeRenderer.ERR() : NodeRenderer.CWD());
            boolean showResult = phase == Phase.RESULT || phase == Phase.INVITE || phase == Phase.PASSED;
            if (showResult) {
                if (subject.outputs() == 1) highlight(g, result(), NodeRenderer.CWD());
                else g.renderOutline(ScreenTransform.nodeX(this::screenX, subject) - 3,
                    ScreenTransform.nodeY(this::screenY, subject) - 3,
                    ScreenTransform.px(NodeRenderer.nw(subject) * zoom) + 6,
                    ScreenTransform.px(nodeHeight(subject) * zoom) + 10, NodeRenderer.CWD());
            }
            renderer.renderNodes(g, graph, graph.nodes, Set.of(), null, panels.keySet(), panels,
                camX, camY, zoom, NO_MOUSE, NO_MOUSE, null, Map.of());
            drawReadout(g, font, lesson.readout(), showResult);
        } finally {
            g.disableScissor();
        }
    }

    private void drawReadout(GuiGraphics g, Font font, String key, boolean showResult) {
        if (key.isEmpty() || width < 12) return;
        String text = I18n.exists(key) ? I18n.get(key) : key;
        int w = font.width(text);
        int x = ScreenTransform.nodeX(this::screenX, subject) + ScreenTransform.px(NodeRenderer.nw(subject) * zoom / 2);
        int y = ScreenTransform.nodeY(this::screenY, subject) + ScreenTransform.px(nodeHeight(subject) * zoom) + 9;
        // 长译文或缩略图改用画布底边，避免覆盖同列下一个节点。
        // Move long translations or zoomed-out labels to the footer instead of covering the next node.
        if (w > (NodeRenderer.nw(subject) + GAP) * zoom || (ROW_GAP + 20) * zoom < font.lineHeight + 10
                || x - w / 2 < left || x + w / 2 > left + width || y + font.lineHeight > top + height) {
            if (w > width - 8) {
                text = font.plainSubstrByWidth(text, Math.max(0, width - 8 - font.width("…"))) + "…";
                w = font.width(text);
            }
            x = left + width / 2;
            y = top + height - font.lineHeight - 4;
            g.fill(x - w / 2 - 3, y - 2, x + w / 2 + 3, y + font.lineHeight + 2, NodeRenderer.PBG());
        }
        g.drawString(font, text, x - w / 2, y, showResult ? NodeRenderer.CWD() : NodeRenderer.CT, true);
    }

    private void dragWire(GuiGraphics g, Port source, Pt tip) {
        Pin pin = outputs.get(source);
        renderer.renderDraggingWire(g, graph, pin.node.id, pin.row,
            (tip.x() - screenX(0)) / zoom, (tip.y() - screenY(0)) / zoom, camX, camY, zoom);
    }

    private void highlight(GuiGraphics g, Pt point, int color) {
        int radius = ScreenTransform.px((NodeRenderer.PR + NodeRenderer.PIN_BORDER) * zoom) + 2;
        g.renderOutline(ScreenTransform.px(point.x()) - radius, ScreenTransform.px(point.y()) - radius,
            2 * radius, 2 * radius, color);
    }
}
