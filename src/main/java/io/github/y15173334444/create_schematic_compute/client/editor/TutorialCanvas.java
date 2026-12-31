package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase;
import io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Pin;
import io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Source;
import io.github.y15173334444.create_schematic_compute.client.editor.WireGeometry.Pt;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;

import java.util.Map;
import java.util.Set;

/** 教程专用视角和手势。接线与读数均由课程提供。
 *  A private tutorial camera and gestures. The lesson owns both the wires and the readout. */
final class TutorialCanvas {
    private static final int GAP = 52, NO_MOUSE = -10_000;
    private static final float MIN_ZOOM = 0.4f;
    private static final Pin[] INPUTS = {Pin.A, Pin.B};
    private final NodeGraph graph = new NodeGraph();
    private final GraphNode five = graph.addNode(NodeType.CONST, 0, 0);
    private final GraphNode three = graph.addNode(NodeType.CONST, 0, 0);
    private final GraphNode add = graph.addNode(NodeType.ADD, 0, 0);
    private final NodeRenderer renderer;
    private Map<Integer, GraphEditor.EditState> panels;
    private final float halfW, halfH;
    private int left, top, width, height;
    private float camX, camY, zoom = 1, fit = 1, relativeZoom = 1;
    private int panButton = -1;
    private Source pending = Source.NONE;
    private Pin attemptedPin;
    private Source attemptedSource = Source.NONE;

    TutorialCanvas(Screen screen) {
        renderer = new NodeRenderer(this::screenX, this::screenY, screen);
        five.params[0] = Source.FIVE.value();
        three.params[0] = Source.THREE.value();
        // 两个常量展开只读参数框，按编辑器的实际节点大小排版并留出间距。
        // Fit the actual editor geometry, including the read-only parameter panels on both constants.
        halfW = (NodeRenderer.nw(five) + GAP + NodeRenderer.nw(add)) / 2f;
        halfH = NodeRenderer.nh(five) + EditPanel.expandedEditHeight(five, null) + 16;
        five.x = three.x = -halfW;
        five.y = -halfH;
        three.y = 12;
        add.x = halfW - NodeRenderer.nw(add);
        add.y = -NodeRenderer.nh(add) / 2 - 10;
    }

    // 只把变化的接线映射到示例图。重播和进入练习时同样由课程决定接线。
    // Mirror only changed connections. The lesson also owns the wiring on replay and practice reset.
    NodeGraph preview(TutorialLesson lesson) {
        for (Pin pin : INPUTS) {
            Source source = lesson.source(pin);
            GraphNode from = constant(source);
            for (int i = 0; i < graph.connections.size(); i++) {
                var wire = graph.connections.get(i);
                if (!pin.pinId().equals(wire.toPinId)) continue;
                if (from == null || wire.fromId != from.id)
                    graph.removeConnectionByPinIds(wire.fromId, wire.fromPinId, add.id, pin.pinId());
                break;
            }
            if (from != null && !graph.hasInputConnection(add.id, add.inputPinIndex(pin.pinId())))
                graph.addConnectionWithPinIds(from.id, source.pinId(), add.id, pin.pinId());
        }
        return graph;
    }

    void layout(int x, int y, int width, int height) {
        left = x;
        top = y;
        if (this.width == width && this.height == height) return;
        this.width = width;
        this.height = height;
        if (width <= 0 || height <= 0) return;
        // 尺寸变化只限制显示倍率，窗口恢复时仍用玩家选的相对倍率。
        // Clamp the displayed zoom on resize without losing the user's zoom relative to fit.
        fit = Math.min(1.65f, Math.min(width / (2f * halfW + 24), height / (2f * halfH + 24)));
        zoom = Math.clamp(relativeZoom * fit, MIN_ZOOM, ScreenTransform.MAX_ZOOM);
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
        zoomAt(x, y, ScreenTransform.zoomStep(zoom, delta));
    }

    void pinch(double scale, double x, double y) {
        if (scale <= 0 || !Double.isFinite(scale)) return;
        zoomAt(x, y, ScreenTransform.pinchStep(zoom, scale));
    }

    private void zoomAt(double x, double y, float next) {
        if (dragging() || !contains(x, y)) return;
        next = Math.max(MIN_ZOOM, next);
        if (next == zoom) return;
        camX = ScreenTransform.anchorPanX(camX, x - left, width, zoom, next);
        camY = ScreenTransform.anchorPanY(camY, y - top, height, zoom, next);
        zoom = next;
        relativeZoom = zoom / fit;
        limitPan();
    }

    private GraphNode constant(Source source) {
        return switch (source) {
            case FIVE -> five;
            case THREE -> three;
            case NONE -> null;
        };
    }

    // 命中、引导框和连线跟随同一个像素吸附后的引脚锚点。
    // Hit testing, guidance and wires use the same pixel-snapped pin anchor.
    private Pt anchor(GraphNode node, Pt point) {
        return new Pt(ScreenTransform.anchorX(this::screenX, node, point, zoom),
            ScreenTransform.anchorY(this::screenY, node, point, zoom));
    }

    Pt input(Pin pin) {
        return anchor(add, WireGeometry.toAnchor(add, add.inputPinIndex(pin.pinId()), zoom));
    }

    Pt output(Source source) {
        GraphNode node = constant(source);
        return anchor(node, WireGeometry.fromAnchor(node, node.outputPinIndex(source.pinId()), zoom));
    }

    private Pt result() { return anchor(add, WireGeometry.fromAnchor(add, 0, zoom)); }

    private boolean near(Pt point, double x, double y) {
        return Math.abs(x - point.x()) <= Math.max(7, 8 * zoom)
            && Math.abs(y - point.y()) <= NodeRenderer.PH * zoom / 2 + 2;
    }

    private Source sourceAt(double x, double y) {
        if (near(output(Source.FIVE), x, y)) return Source.FIVE;
        if (near(output(Source.THREE), x, y)) return Source.THREE;
        return Source.NONE;
    }

    private boolean resultAt(double x, double y) {
        return near(result(), x, y);
    }

    private Pin targetAt(double x, double y) {
        Pt a = input(Pin.A), b = input(Pin.B);
        if (Math.abs(a.x() - x) > Math.min(20, GAP * zoom / 2)) return null;
        double da = Math.abs(a.y() - y), db = Math.abs(b.y() - y);
        if (Math.min(da, db) > NodeRenderer.PH * zoom / 2 + 2) return null;
        return da <= db ? Pin.A : Pin.B;
    }

    boolean click(double x, double y, int button, TutorialLesson lesson) {
        if (!contains(x, y)) return false;
        if (dragging() || panButton >= 0) return true;
        if (button == 0 && lesson.phase() == Phase.PRACTICE) {
            pending = sourceAt(x, y);
            if (dragging()) return true;
            Pin pin = targetAt(x, y);
            if (pin != null || resultAt(x, y)) {
                attemptedPin = pin;
                attemptedSource = Source.NONE;
                lesson.invalidWire();
                return true;
            }
        }
        if (button == 0 || button == EditorKeys.panMouseButton()) panButton = button;
        return true;
    }

    void drag(double x, double y, int button, double dx, double dy) {
        if (button != panButton) return;
        camX += (float) dx / zoom;
        camY += (float) dy / zoom;
        limitPan();
    }

    void release(double x, double y, int button, TutorialLesson lesson) {
        if (button == panButton) panButton = -1;
        if (button != 0 || !dragging()) return;
        Source source = pending;
        cancelDrag();
        if (!contains(x, y) || lesson.phase() != Phase.PRACTICE) return;
        Pin pin = targetAt(x, y);
        if (pin != null) {
            attemptedPin = pin;
            lesson.connect(source, pin);
        } else {
            Source other = sourceAt(x, y);
            if ((other != Source.NONE && other != source) || resultAt(x, y)) {
                attemptedPin = null;
                attemptedSource = other;
                lesson.invalidWire();
            }
        }
    }

    boolean dragging() { return pending != Source.NONE; }

    void cancelDrag() {
        pending = Source.NONE;
        panButton = -1;
    }

    boolean deleteHovered(double x, double y, TutorialLesson lesson) {
        if (dragging() || panButton >= 0 || lesson.phase() != Phase.PRACTICE || !contains(x, y)) return false;
        Pin pin = wireAt((float) x, (float) y, lesson);
        if (pin == null) return false;
        lesson.disconnect(pin);
        return true;
    }

    // 两条线可能交叉或共用输出，找鼠标最近的已画曲线。 / Shared sources and crossings need the nearest drawn curve.
    private Pin wireAt(float x, float y, TutorialLesson lesson) {
        Pin best = null;
        float distance = Math.max(4, 6 * zoom);
        float[] closest = new float[2];
        for (Pin pin : INPUTS) {
            Source source = lesson.source(pin);
            if (source == Source.NONE) continue;
            Pt from = output(source), to = input(pin);
            float px = from.x(), py = from.y();
            int steps = Math.max(10, (int) (Math.hypot(to.x() - px, to.y() - py) * 0.3));
            for (int i = 1; i <= steps; i++) {
                float t = i / (float) steps;
                float nx = WireGeometry.bezierX(from.x(), to.x(), t);
                float ny = WireGeometry.bezierY(from.y(), to.y(), t);
                float d = GraphHitTester.closestOnSegment(x, y, px, py, nx, ny, closest);
                if (d <= distance) {
                    best = pin;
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

    private Pt demoTip(float t) {
        Pt start = output(Source.FIVE), end = input(Pin.A);
        return new Pt(WireGeometry.bezierX(start.x(), end.x(), t), WireGeometry.bezierY(start.y(), end.y(), t));
    }

    private Pt dragTip(Pin target, int mx, int my) {
        return target == null ? new Pt(mx, my) : input(target);
    }

    Pt attention(TutorialLesson lesson, int mx, int my, boolean responding) {
        if (dragging()) return dragTip(contains(mx, my) ? targetAt(mx, my) : null, mx, my);
        if (lesson.phase() == Phase.DEMO) return demoTip(demoT(lesson));
        if (!responding) return null;
        if (lesson.motion() == TutorialMotion.RETRY) {
            if (attemptedPin != null) return input(attemptedPin);
            return attemptedSource == Source.NONE ? result() : output(attemptedSource);
        }
        return switch (lesson.phase()) {
            case INTRO -> input(Pin.B);
            case PREDICT -> input(Pin.A);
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
            preview(lesson);
            if (panels == null) panels = Map.of(
                five.id, NodeEditStateFactory.createIdlePreview(graph, five),
                three.id, NodeEditStateFactory.createIdlePreview(graph, three));
            renderer.renderGrid(g, camX, camY, zoom, left + width, top + height);
            renderer.renderConnections(g, graph, camX, camY, zoom);
            Phase phase = lesson.phase();
            boolean interactive = phase == Phase.PRACTICE && contains(mx, my) && panButton < 0;
            Pin hovered = interactive && !dragging() ? wireAt(mx, my, lesson) : null;
            if (hovered != null) dragWire(g, lesson.source(hovered), input(hovered));
            Pin target = interactive ? targetAt(mx, my) : null;
            if (phase == Phase.DEMO) {
                float t = demoT(lesson);
                Pt tip = demoTip(t);
                dragWire(g, Source.FIVE, tip);
                if (t > 0 && t < 1) {
                    int x = ScreenTransform.px(tip.x()), y = ScreenTransform.px(tip.y());
                    g.fill(x - 2, y - 2, x + 2, y + 2, NodeRenderer.CWD());
                }
                if (t > 0.35f) target = Pin.A;
            } else if (dragging()) {
                dragWire(g, pending, dragTip(target, mx, my));
            } else if (phase == Phase.INTRO) {
                target = Pin.B;
            } else if (phase == Phase.PREDICT) {
                target = Pin.A;
            } else if (phase == Phase.PRACTICE && target == null && hovered == null) {
                // 只指示唯一的空位，两个输入都空时保留玩家的选择。
                // Guide the player to the only free input. Leave both choices open when neither is wired.
                boolean freeA = lesson.source(Pin.A) == Source.NONE;
                boolean freeB = lesson.source(Pin.B) == Source.NONE;
                if (freeA != freeB) target = freeA ? Pin.A : Pin.B;
            }
            Source focus = phase == Phase.DEMO ? Source.FIVE : dragging() ? pending
                : interactive ? sourceAt(mx, my) : Source.NONE;
            // 先画引导框，再画节点，避免小倍率下外框盖住引脚标签。
            // Paint guidance behind the nodes so it cannot overlap pin labels at small zoom levels.
            if (focus != Source.NONE) highlight(g, output(focus), NodeRenderer.CWD());
            if (target != null) highlight(g, input(target),
                dragging() && lesson.source(target) != Source.NONE ? NodeRenderer.ERR() : NodeRenderer.CWD());
            boolean showResult = phase == Phase.RESULT || phase == Phase.INVITE || phase == Phase.PASSED;
            if (showResult) highlight(g, result(), NodeRenderer.CWD());
            renderer.renderNodes(g, graph, graph.nodes, Set.of(), null, panels.keySet(), panels,
                camX, camY, zoom, NO_MOUSE, NO_MOUSE, null, Map.of());

            String equation = lesson.source(Pin.A).value() + " + " + lesson.source(Pin.B).value()
                + " = " + lesson.displayedValue();
            int x = ScreenTransform.nodeX(this::screenX, add) + ScreenTransform.px(NodeRenderer.nw(add) * zoom / 2);
            int y = ScreenTransform.nodeY(this::screenY, add) + ScreenTransform.px(NodeRenderer.nh(add) * zoom) + 11;
            g.drawString(font, equation, x - font.width(equation) / 2, y,
                showResult ? NodeRenderer.CWD() : NodeRenderer.CT, true);
        } finally {
            g.disableScissor();
        }
    }

    private void dragWire(GuiGraphics g, Source source, Pt tip) {
        GraphNode node = constant(source);
        renderer.renderDraggingWire(g, graph, node.id, node.outputPinIndex(source.pinId()),
            (tip.x() - screenX(0)) / zoom, (tip.y() - screenY(0)) / zoom, camX, camY, zoom);
    }

    private void highlight(GuiGraphics g, Pt point, int color) {
        int radius = ScreenTransform.px((NodeRenderer.PR + NodeRenderer.PIN_BORDER) * zoom) + 2;
        g.renderOutline(ScreenTransform.px(point.x()) - radius, ScreenTransform.px(point.y()) - radius,
            2 * radius, 2 * radius, color);
    }
}
