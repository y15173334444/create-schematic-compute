package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Port;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Wire;
import io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase;
import io.github.y15173334444.create_schematic_compute.client.editor.WireGeometry.Pt;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeAdmission;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.PinType;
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
    private static final int ROW_GAP = 24, NO_MOUSE = -10_000;
    private final int gap;
    private static final float MIN_ZOOM = 0.4f;

    // 行号只用于固定示例图的几何定位。输入、输出可以共享同一个 pinId。
    // Cache rows only for geometry in this fixed diagram. Input and output IDs can coincide.
    private record Pin(GraphNode node, int row) {
        boolean panelInput() { return node.type == NodeType.BUS_OUT || row >= node.functionalInputs(); }
    }
    private final Map<Port, Pin> inputs = new LinkedHashMap<>(), outputs = new LinkedHashMap<>();
    private Map<Port, Port> mirrored = Map.of();
    private final NodeGraph graph = NodeGraph.isolatedPreview();
    private final GraphNode subject, readoutNode;
    private final NodeRenderer renderer;
    private final TutorialPanelStage panel;
    private final GraphNode clock;
    private TutorialTimingStrip strip;
    private final TutorialProbeTable probeTable;
    private final TutorialMonitorPreview monitor;
    final TutorialEncapLink outputLink;
    private float[] monitorInputs;
    private boolean inPanel;
    private Map<Integer, GraphEditor.EditState> panels;
    private final float halfW, halfH;
    private int left, top, width, height;
    private float camX, camY, zoom = 1, fit = 1, relativeZoom = 1;
    private int panButton = -1;
    private Port pending, attemptedPin, attemptedSource;

    TutorialCanvas(Screen screen, NodeTutorial course) {
        renderer = new NodeRenderer(this::screenX, this::screenY, screen);
        // 三列中的发生器和探针各宽 240。在最小窗口也保留正、负输出的引脚名。
        // Fit two 240-wide helpers while keeping Split above the label threshold at minimum size.
        gap = course == InputTutorials.course(NodeType.SPLIT) ? 40 : 52;
        var signal = SignalTutorials.example(course);
        monitor = DisplayTutorials.contains(course) ? new TutorialMonitorPreview() : null;
        if (course == EncapTutorials.BOX) panel = new TutorialEncapSetup(screen);
        else if (BasicTutorials.frequency(course)) panel = new TutorialFrequencyPanel(screen, course);
        else if (signal != null && signal.hasSetup()) panel = new TutorialSignalSetup(screen, signal.type());
        else if (course == CommentTutorial.COURSE) panel = new TutorialCommentPanel(screen);
        else if (course == WaveShaperTutorial.COURSE) panel = new TutorialWaveShaperPanel(screen);
        else if (course == FormulaTutorial.COURSE) panel = new TutorialFormulaPanel(screen);
        else if (DisplayTutorials.hasFields(course))
            panel = new TutorialDisplayPanel(screen, NodeType.BY_ID.get(course.target()));
        else if (InputTutorials.contains(course) && InputTutorials.binding(NodeType.BY_ID.get(course.target())))
            panel = new TutorialBindingPanel(screen, course);
        else panel = course.panel() == null ? null : new TutorialPanelView(screen, course);
        inPanel = panel != null;
        var nodes = new HashMap<String, GraphNode>();
        var columns = new TreeMap<Integer, List<GraphNode>>();
        for (var spec : course.nodes()) {
            var node = TutorialGraphs.add(graph, spec, course);
            // 在缓存动态声道的行号前应用演示终值。手调仍使用独立的默认节点。
            // Apply the final layout before caching channel rows. The separate panel keeps its defaults.
            if (spec.key().equals(course.target())) TutorialGraphs.preset(node, course.panel());
            nodes.put(spec.key(), node);
            columns.computeIfAbsent(spec.column(), ignored -> new ArrayList<>()).add(node);
            for (int i = 0; i < TutorialGraphs.visibleInputs(node, course, spec); i++)
                inputs.put(new Port(spec.key(), node.inputPinId(i)), new Pin(node, i));
            for (int i = 0; i < TutorialGraphs.visibleOutputs(node); i++)
                outputs.put(new Port(spec.key(), node.outputPinId(i)), new Pin(node, i));
            // 信号课从空槽演示定型。音频课使用已声明的频段。
            // Signal lessons teach type inference. Audio lessons start with a declared band.
            if (signal != null && node.isChannelNode()) node.bandTypes.replaceAll(ignored -> PinType.EMPTY);
        }
        subject = nodes.get(course.target());
        outputLink = course == EncapTutorials.OUTPUT ? new TutorialEncapLink(graph) : null;
        // 输入节点在左，读数和结果高亮跟随右侧探针。 / Input sources sit on the left, results at the right-hand probe.
        readoutNode = InputTutorials.contains(course) || course == EncapTutorials.BOX
            ? nodes.get(InputTutorials.probeInput(course).node()) : subject;
        probeTable = InputTutorials.table(course);
        if (monitor != null) {
            if (panel != null) TutorialMonitorPreview.seedPixels(panel.node);
            TutorialMonitorPreview.seedPixels(subject);
            if (subject.type == NodeType.DATA) subject.textColor = DisplayTutorials.GOLD;
        }
        clock = TimingTutorials.contains(course) ? nodes.get(TimingTutorials.CLOCK.key()) : null;
        if (clock != null) TimingTutorials.configureClock(clock, subject.type);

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
                if (node == readoutNode) y += 20;
            }
            float columnHeight = y - ROW_GAP;
            for (var node : column) {
                node.x = x + (columnWidth - NodeRenderer.nw(node)) / 2f;
                node.y -= columnHeight / 2;
            }
            maxHeight = Math.max(maxHeight, columnHeight);
            x += columnWidth + gap;
        }
        if (clock != null) {
            // 脉冲源放在上方。常高线从下方直达主节点，避免穿过循环节点的编辑区。
            // Route the steady signal along the bottom, clear of the clock's expanded panel.
            var high = nodes.get(TimingTutorials.HIGH.key());
            float lower = Math.max(nodeHeight(high), nodeHeight(subject) + 20);
            maxHeight = nodeHeight(clock) + ROW_GAP + lower;
            clock.y = -maxHeight / 2;
            high.y = subject.y = maxHeight / 2 - lower;
        }
        halfW = (x - gap) / 2;
        halfH = maxHeight / 2;
        for (var node : graph.nodes) node.x -= halfW;
    }

    private boolean expanded(GraphNode node) {
        return node == clock || node.type == NodeType.CONST || node.type == NodeType.VEC3_CONST || node.isChannelNode()
            || NodeAdmission.isEncapsulationPort(node.type)
            || node == subject && panel != null && NodeRenderer.hasExpandIndicator(node) && node.type != NodeType.CUSTOM
                && node.type != NodeType.ENCAPSULATION && node.type != NodeType.COMMENT;
    }

    private float nodeHeight(GraphNode node) {
        return NodeRenderer.nh(node) + (expanded(node) ? EditPanel.expandedEditHeight(node, null) + 4 : 0);
    }

    String title() { return NodeRenderer.nodeTitle(subject); }

    // 注释课没有接线图，最后几句仍展示刚写完的便签。
    // Comments have no wiring stage. Keep the finished note visible throughout the recap.
    private boolean usePanel(TutorialLesson lesson) {
        return lesson.showingPanel() || panel instanceof TutorialCommentPanel;
    }

    // 只把变化的接线映射到示例图。重播和进入练习时同样由课程决定接线。
    // Mirror only changed connections. The lesson also owns the wiring on replay and practice reset.
    NodeGraph preview(TutorialLesson lesson) {
        if (usePanel(lesson)) return panel.sync(lesson);
        if (inPanel) {
            panel.cancel();
            inPanel = false;
            monitorInputs = null;
            if (monitor != null && subject.type == NodeType.TEXT) subject.displayText = lesson.label();
        }
        if (clock != null && (subject.type == NodeType.LATCH || subject.type == NodeType.T_FLIPFLOP)) {
            // 当前态随光标更新，重接前恢复手调阶段示范的置位/开启。
            // Mirror the selected tick on the state button. Unwiring restores the demonstrated starting state.
            subject.params[1] = lesson.timing().active() ? lesson.timing().output() : 1;
        }
        if (!mirrored.equals(lesson.connections())) mirrorChanges(lesson);
        if (outputLink != null) outputLink.beginRound(lesson.wiringRound());
        return graph;
    }

    private void mirrorChanges(TutorialLesson lesson) {
        var next = lesson.connections();
        mirrored.forEach((to, from) -> {
            if (from.equals(next.get(to))) return;
            var source = outputs.get(from).node;
            var target = inputs.get(to).node;
            // 同型换源要保留外线，直接交给图的原子替换。删除内线须使用此刻的完整类型段。
            // Swap in place to preserve same-type external wires. Remove inner wires by their current typed IDs.
            if (target.type == NodeType.ENCAP_OUTPUT && next.containsKey(to)) return;
            graph.removeConnectionByPinIds(source.id, source.type == NodeType.ENCAP_INPUT ? source.outputPinId(0) : from.pinId(),
                target.id, target.type == NodeType.ENCAP_OUTPUT ? target.inputPinId(0) : to.pinId());
        });
        next.forEach((to, from) -> {
            if (!from.equals(mirrored.get(to)))
                graph.addConnectionWithPinIds(outputs.get(from).node.id, from.pinId(), inputs.get(to).node.id, to.pinId());
        });
        if (lesson.course() == EncapTutorials.BOX) EncapTutorials.mirrorProbe(readoutNode, lesson);
        else if (InputTutorials.contains(lesson.course())) InputTutorials.mirrorProbe(readoutNode, lesson);
        mirrored = Map.copyOf(next);
        monitorInputs = null;
    }

    void layout(int x, int y, int width, int height) {
        var area = new TutorialUi.Box(x, y, width, height);
        // 小屏在手调和接线阶段占同一块区域，编辑框与引脚都不能接收屏内手势。
        // Reserve the same monitor area in both stages, outside field and pin hit tests.
        if (monitor != null) {
            height = monitor.layout(area);
            area = new TutorialUi.Box(x, y, width, height);
        }
        if (inPanel) panel.layout(area);
        // 编辑区使用整块画布，接线图始终预留同一高度，落线时不移动引脚。
        // Panels use the full area. Reserve the strip throughout wiring so landing a wire never moves the pins.
        if (clock != null) {
            strip = new TutorialTimingStrip(area, subject.type);
            height = strip.chart().y() - y;
        } else if (probeTable != null) height = probeTable.layout(area);
        else if (outputLink != null) height = outputLink.layout(area);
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
        return pin == null ? null : anchor(pin.node, WireGeometry.fromAnchor(pin.node, pin.row, zoom));
    }

    // 引导框和点击对准编辑区的方块。连线按真实编辑器的节点边缘采样。
    // Aim at the square inside the panel while keeping the wire curve at the node boundary.
    Pt pinCenter(Port port, boolean input) {
        var pin = (input ? inputs : outputs).get(port);
        Pt edge = input ? input(port) : output(port);
        if (input && pin.node.type != NodeType.BUS_OUT && pin.panelInput()) {
            int top = EditAreaGeometry.editAreaTopWithChart(pin.node, zoom);
            int row = pin.row - pin.node.functionalInputs();
            return new Pt(ScreenTransform.nodeX(this::screenX, pin.node) + ScreenTransform.px(EditAreaGeometry.paramPinX() * zoom),
                ScreenTransform.nodeY(this::screenY, pin.node) + ScreenTransform.px((EditAreaGeometry.rowY(top, row) + 8) * zoom));
        }
        if (pin.node.type != NodeType.BUS_IN && pin.node.type != NodeType.BUS_OUT) return edge;
        return new Pt(ScreenTransform.nodeX(this::screenX, pin.node)
            + ScreenTransform.px(EditAreaGeometry.bandPinX(pin.node) * zoom), edge.y());
    }

    // 多输出或没有输出时指向节点整体。 / Refer to the whole node if there is no single result pin.
    private Pt result() {
        if (TutorialGraphs.visibleOutputs(readoutNode) == 1) return anchor(readoutNode, WireGeometry.fromAnchor(readoutNode, 0, zoom));
        return new Pt(ScreenTransform.nodeX(this::screenX, readoutNode) + NodeRenderer.nw(readoutNode) * zoom / 2,
            ScreenTransform.nodeY(this::screenY, readoutNode) + NodeRenderer.nh(readoutNode) * zoom / 2);
    }

    // 小倍率下相邻行的命中范围有重叠，选最近的真实引脚。
    // At small scales adjacent rows overlap in hit space. Prefer the nearest real pin.
    private Port portAt(double x, double y, boolean input) {
        double radius = input ? Math.min(20, gap * zoom / 2) : Math.min(gap * zoom / 2, Math.max(7, 8 * zoom));
        double best = Double.POSITIVE_INFINITY;
        Port hit = null;
        for (var port : (input ? inputs : outputs).keySet()) {
            Pt p = input ? input(port) : output(port);
            Pt center = pinCenter(port, input);
            double dx = Math.min(Math.abs(center.x() - x), Math.abs(p.x() - x)), dy = Math.min(Math.abs(p.y() - y), Math.abs(center.y() - y));
            if (dx > radius || dy > NodeRenderer.PH * zoom / 2 + 2) continue;
            double distance = dx * dx + dy * dy;
            if (distance < best) {
                best = distance;
                hit = port;
            }
        }
        return hit;
    }

    boolean overSampleTable(double x, double y, TutorialLesson lesson) {
        return outputLink != null && outputLink.contains(x, y)
            || monitor != null && monitor.bounds().has(x, y)
            || !lesson.showingPanel() && (strip != null && strip.chart().has(x, y)
            || probeTable != null && probeTable.bounds().has(x, y));
    }

    boolean click(double x, double y, int button, TutorialLesson lesson) {
        if (usePanel(lesson)) {
            if (!panel.view.has(x, y)) return false;
            panel.sync(lesson);
            panel.click(x, y, button, lesson);
            return true;
        }
        // 跳过面板后的首个手势可能早于下一帧绘制。 / A click after skipping can precede the next frame.
        if (inPanel || outputLink != null) preview(lesson);
        if (dragging() || panButton >= 0) return true;
        if (strip != null && strip.click(x, y, button, lesson.timing())) return true;
        if (probeTable != null && probeTable.bounds().has(x, y)) return true;
        if (!contains(x, y)) return false;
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
        if (usePanel(lesson)) {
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

    void submitFormula(TutorialLesson lesson) {
        if (panel instanceof TutorialFormulaPanel formula) formula.submit(lesson);
    }

    boolean panelKey(int key, int mods, TutorialLesson lesson) {
        return inPanel && lesson.showingPanel() && panel.key(key, mods, lesson);
    }

    void panelTyped(char c, TutorialLesson lesson) {
        if (inPanel && lesson.showingPanel()) panel.typed(c, lesson);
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
        // 同帧内先拆后接也是两次编辑。 / A cut followed by a drag in the same frame is still two edits.
        if (outputLink != null) preview(lesson);
        return true;
    }

    // 两条线可能交叉或共用输出，找鼠标最近的已画曲线。 / Shared sources and crossings need the nearest drawn curve.
    private Port wireAt(float x, float y, TutorialLesson lesson) {
        Port best = null;
        float distance = Math.max(4, 6 * zoom);
        float[] closest = new float[2];
        for (var wire : lesson.connections().entrySet()) {
            Pt from = output(wire.getValue()), to = input(wire.getKey());
            Pt center = pinCenter(wire.getKey(), true);
            if (Math.hypot(center.x() - x, center.y() - y) <= distance) return wire.getKey();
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
        if (usePanel(lesson)) return panel.attention();
        if (dragging()) return dragTip(contains(mx, my) ? portAt(mx, my, true) : null, mx, my);
        Wire demo = lesson.demoWire();
        if (demo != null) return demoTip(demo, demoT(lesson));
        if (!responding) return null;
        if (lesson.motion() == TutorialMotion.RETRY) {
            if (attemptedPin != null) return pinCenter(attemptedPin, true);
            if (attemptedSource != null) return pinCenter(attemptedSource, false);
        }
        return switch (lesson.phase()) {
            case INTRO, PREDICT -> lesson.focusInput() == null ? result() : pinCenter(lesson.focusInput(), true);
            case RESULT -> result();
            default -> null;
        };
    }

    void render(GuiGraphics g, Font font, TutorialLesson lesson, int mx, int my) {
        if (width <= 0 || height <= 0) return;
        renderGraph(g, font, lesson, mx, my);
        if (monitor != null) {
            GraphNode node = lesson.showingPanel() ? panel.node : subject;
            monitor.render(g, font, node, DisplayTutorials.running(lesson), monitorInputs(lesson));
        }
        if (strip != null) strip.render(g, font, lesson.timing(), mx, my);
        if (probeTable != null) probeTable.render(g, font, lesson);
        if (outputLink != null) outputLink.render(g, font);
    }

    // 仅在切换手调图或接线变化时更新样本，手调参数由小屏直接读取。
    // Refresh the sample on stage or wiring changes only. Live controls are read directly from the node.
    float[] monitorInputs(TutorialLesson lesson) {
        if (monitorInputs == null) monitorInputs = DisplayTutorials.inputs(lesson, lesson.showingPanel() ? panel.node : subject);
        return monitorInputs;
    }

    private void renderGraph(GuiGraphics g, Font font, TutorialLesson lesson, int mx, int my) {
        int bottom = usePanel(lesson) ? panel.view.bottom() : top + height;
        g.enableScissor(left, top, left + width, bottom);
        try {
            // 与待机演示共用编辑器的完整绘制流程。只读字段需要客户端字体，仅首次绘制时创建。
            // Use the idle demo's native editor passes. Preview fields need the client font, so build them on first draw.
            if (usePanel(lesson)) {
                panel.render(g, lesson, mx, my);
                return;
            }
            preview(lesson);
            if (panels == null) {
                panels = new HashMap<>();
                for (var node : graph.nodes) {
                    if (!expanded(node)) continue;
                    boolean readOnly = node.isChannelNode() || NodeAdmission.isEncapsulationPort(node.type)
                        || node.type == NodeType.DEBUG_SIGNAL_GEN || node == subject && monitor != null;
                    var state = readOnly ? new SpectatorEditState(graph, node) : NodeEditStateFactory.createIdlePreview(graph, node);
                    if (node.type == NodeType.TEXT) {
                        int available = NodeRenderer.nw(node) - TutorialDisplayPanel.controlLeft(font, node.type) - 12;
                        state.fields.getFirst().setValue(TutorialMonitorPreview.fitText(font, node.displayText, available));
                    }
                    panels.put(node.id, state);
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
            boolean busSource = focus != null && outputs.get(focus).node.type == NodeType.BUS_IN;
            boolean panelTarget = target != null && inputs.get(target).panelInput();
            int tint = dragging() && target != null && lesson.source(target) != null
                && !lesson.canReplace(pending, target) ? NodeRenderer.ERR() : NodeRenderer.CWD();
            if (focus != null && !busSource) highlight(g, output(focus), NodeRenderer.CWD());
            if (target != null && !panelTarget) highlight(g, input(target), tint);
            boolean showResult = phase == Phase.RESULT || phase == Phase.INVITE || phase == Phase.PASSED;
            if (showResult) {
                if (TutorialGraphs.visibleOutputs(readoutNode) == 1) highlight(g, result(), NodeRenderer.CWD());
                else g.renderOutline(ScreenTransform.nodeX(this::screenX, readoutNode) - 3,
                    ScreenTransform.nodeY(this::screenY, readoutNode) - 3,
                    ScreenTransform.px(NodeRenderer.nw(readoutNode) * zoom) + 6,
                    ScreenTransform.px(nodeHeight(readoutNode) * zoom) + 10, NodeRenderer.CWD());
            }
            renderer.renderNodes(g, graph, graph.nodes, Set.of(), null, panels.keySet(), panels,
                camX, camY, zoom, NO_MOUSE, NO_MOUSE, null, Map.of());
            // 编辑区引脚在面板内部，必须在底板之后画引导框。 / Panel pin guides sit above the background.
            if (busSource) highlight(g, pinCenter(focus, false), NodeRenderer.CWD());
            if (panelTarget) highlight(g, pinCenter(target, true), tint);
            if (zoom < .75f && EncapTutorials.contains(lesson.course())) drawPortNames(g, font);
            drawReadout(g, font, lesson.readout(), showResult);
        } finally {
            g.disableScissor();
        }
    }

    // 小窗口下保留屏幕字号，两个同名的封装输出可按 V、L 分辨。
    // Keep port names at screen size so the two Output nodes remain distinguishable at low zoom.
    private void drawPortNames(GuiGraphics g, Font font) {
        for (var node : graph.nodes) {
            int x = ScreenTransform.nodeX(this::screenX, node);
            int y = ScreenTransform.nodeY(this::screenY, node) - font.lineHeight - 6;
            int w = ScreenTransform.px(NodeRenderer.nw(node) * zoom);
            if (node.type == NodeType.ENCAPSULATION) {
                g.drawString(font, node.inputLabel(0), x, y, EncapTutorials.color(node.inputType(0)));
                String out = node.outputLabel(0);
                g.drawString(font, out, x + w - font.width(out), y, EncapTutorials.color(node.outputType(0)));
            } else if (NodeAdmission.isEncapsulationPort(node.type)) {
                var type = node.type == NodeType.ENCAP_INPUT ? node.outputType(0) : node.inputType(0);
                g.drawCenteredString(font, node.displayText, x + w / 2, y, EncapTutorials.color(type));
            }
        }
    }

    private void drawReadout(GuiGraphics g, Font font, String key, boolean showResult) {
        if (key.isEmpty() || width < 12) return;
        String text = I18n.exists(key) ? I18n.get(key) : key;
        int w = font.width(text);
        int x = ScreenTransform.nodeX(this::screenX, readoutNode) + ScreenTransform.px(NodeRenderer.nw(readoutNode) * zoom / 2);
        int y = ScreenTransform.nodeY(this::screenY, readoutNode) + ScreenTransform.px(nodeHeight(readoutNode) * zoom) + 9;
        // 长译文或缩略图改用画布底边，避免覆盖同列下一个节点。
        // Move long translations or zoomed-out labels to the footer instead of covering the next node.
        if (w > (NodeRenderer.nw(readoutNode) + gap) * zoom || (ROW_GAP + 20) * zoom < font.lineHeight + 10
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

    // ── 旁观同步 / spectator sync ──
    // 镜头、拖线与误接提示是练习操作的瞬时面；节点位置是课程固定几何，线表在 lesson 里。
    // Camera, wire drag and mis-plug marks are the transient practice face; node geometry is
    // course-fixed and the wiring lives in the lesson.

    void captureRemote(net.minecraft.nbt.CompoundTag tag) {
        tag.putFloat("camX", camX);
        tag.putFloat("camY", camY);
        tag.putFloat("zoom", zoom);
        putPort(tag, "pending", pending);
        putPort(tag, "attemptedPin", attemptedPin);
        putPort(tag, "attemptedSource", attemptedSource);
        tag.putInt("pan", panButton);
        if (panel != null) {
            var p = new net.minecraft.nbt.CompoundTag();
            panel.captureRemote(p);
            tag.put("panel", p);
        }
    }

    void applyRemote(net.minecraft.nbt.CompoundTag tag) {
        camX = tag.getFloat("camX");
        camY = tag.getFloat("camY");
        if (tag.contains("zoom")) {
            zoom = Math.clamp(tag.getFloat("zoom"), 0.05f, 32f);
            if (fit > 0) relativeZoom = zoom / fit;
        }
        pending = getPort(tag, "pending");
        attemptedPin = getPort(tag, "attemptedPin");
        attemptedSource = getPort(tag, "attemptedSource");
        panButton = tag.contains("pan") ? tag.getInt("pan") : -1;
        if (panel != null && tag.contains("panel")) panel.applyRemote(tag.getCompound("panel"));
    }

    private static void putPort(net.minecraft.nbt.CompoundTag tag, String key, Port port) {
        if (port == null) return;
        var t = new net.minecraft.nbt.CompoundTag();
        t.putString("node", port.node());
        t.putString("pin", port.pinId());
        tag.put(key, t);
    }

    private static Port getPort(net.minecraft.nbt.CompoundTag tag, String key) {
        if (!tag.contains(key)) return null;
        var t = tag.getCompound(key);
        return new Port(t.getString("node"), t.getString("pin"));
    }
}
