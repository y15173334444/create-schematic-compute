package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.CustomWidget;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.client.editor.TutorialUi.Box;
import io.github.y15173334444.create_schematic_compute.client.editor.WireGeometry.Pt;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;

import java.util.Map;
import java.util.Set;

import static io.github.y15173334444.create_schematic_compute.client.editor.ScreenTransform.px;
import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;

/** 手调段独占一个未接线的主讲节点。只渲染它，不持有宿主或真实编辑器。
 *  A single unwired node for the controls lesson. No host, editor or live state is retained. */
final class TutorialPanelView {
    private final NodeGraph graph = new NodeGraph();
    private final GraphNode node;
    private final float[] defaults;
    private final TutorialPanelControls controls;
    private final NodeTutorial.Panel panel;
    private final NodeRenderer renderer;
    private Box view = new Box(0, 0, 0, 0);
    private boolean expanded;
    private float x, y, zoom = 1;
    private int pan = -1;
    private TutorialLesson.Phase last;
    private int index = -1;
    private String focus;
    private float goal, start;
    private boolean discrete;

    TutorialPanelView(Screen screen, NodeTutorial course) {
        panel = course.panel();
        node = TutorialGraphs.add(graph, course.nodes().stream()
            .filter(n -> n.key().equals(course.target())).findFirst().orElseThrow());
        defaults = node.params.clone();
        controls = new TutorialPanelControls(node);
        renderer = new NodeRenderer(v -> px(x) + v * zoom, v -> px(y) + v * zoom, screen);
    }

    void layout(Box area) {
        if (view.equals(area)) return;
        view = area;
        cancel();
        fit();
    }

    private int editTop() { return EditAreaGeometry.editAreaTopWithChart(node, zoom); }
    private int width() { return NodeRenderer.nw(node); }

    // 小窗口优先保证正在教的行能读、能点，避免把整条长节点强缩进画布。
    // On a short canvas keep the active row legible instead of shrinking a tall node to fit.
    private void fit() {
        float h = NodeRenderer.nh(node);
        int edit = expanded ? EditPanel.expandedEditHeight(node, null) : 0;
        float available = Math.max(1, view.h() - 12);
        float scale = (available - 4) / (h + edit);
        // 短节点连标题一起展示。长节点保留至少 1 倍的控件，逐行跟随。
        // Keep short nodes intact. Follow tall panels row by row at a readable scale.
        if (expanded && scale < .8f) scale = 1;
        zoom = Math.clamp(Math.min(scale, (view.w() - 14f) / width()), .4f, 1.65f);
        x = view.x() + (view.w() - width() * zoom) / 2;
        y = view.y() + (view.h() - (editTop() + edit) * zoom) / 2;
        if (expanded && (editTop() + edit) * zoom > available + 1)
            y = view.y() - editTop() * zoom + Math.max(4, view.h() - edit * zoom - 6);
        reveal();
    }

    private void reveal() {
        if (focus == null) return;
        controls.reveal(focus);
        Box b = controls.bounds(focus);
        float top = px(y) + (editTop() + b.y()) * zoom;
        float bottom = top + b.h() * zoom;
        if (top < view.y() + 5) y += view.y() + 5 - top;
        else if (bottom > view.bottom() - 5) y -= bottom - view.bottom() + 5;
        float center = px(x) + (b.x() + b.w() / 2f) * zoom;
        if (center < view.x() || center > view.right()) x = view.x() + (view.w() - width() * zoom) / 2;
    }

    private int param(String key) { return controls.control(key).slot(); }

    private void restore() {
        System.arraycopy(defaults, 0, node.params, 0, defaults.length);
        controls.reset();
    }

    // 从默认值重放已完成的步，跳过、重播或单帧跨越多步均得到相同姿势。
    // Rebuild completed adjustments on a step change, including a skip or a multi-step tick.
    private void demonstrate(int count) {
        restore();
        for (int i = 0; i < count; i++) {
            var done = panel.demo().get(i);
            node.params[param(done.key())] = done.value();
        }
        if (count == panel.demo().size()) {
            controls.reveal(panel.demo().getLast().key());
            return;
        }
        var step = panel.demo().get(count);
        focus = step.key();
        goal = step.value();
        int p = param(focus);
        start = node.params[p];
        discrete = isButton(focus);
    }

    NodeGraph sync(TutorialLesson lesson) {
        var phase = lesson.phase();
        if (last != phase || index != lesson.panelStep()) {
            boolean showControls = phase != PANEL_OPEN && phase != PANEL_START;
            boolean refit = last == null || showControls != expanded || phase == PANEL_DEMO && last == PANEL_RESULT;
            last = phase;
            index = lesson.panelStep();
            expanded = showControls;
            focus = null;
            if (!expanded) restore();
            else if (phase == PANEL_DEMO || phase == PANEL_RESULT) demonstrate(index);
            else if (phase == PANEL_PRACTICE) {
                var task = panel.goals().get(index);
                focus = task.key();
                goal = task.value();
            }
            if (refit) fit();
            else reveal();
        }
        if (phase == PANEL_DEMO) {
            float t = Math.clamp(((float) lesson.demoProgress() - .18f) / .52f, 0, 1);
            t = discrete ? (t < .5f ? 0 : 1) : t * t * (3 - 2 * t);
            node.params[param(focus)] = t == 1 ? goal : t == 0 ? start : controls.snap(focus, start + (goal - start) * t);
        }
        return graph;
    }

    private int localX(double mx) { return (int) Math.floor((mx - px(x)) / zoom); }
    private int localY(double my) { return (int) Math.floor((my - px(y)) / zoom) - editTop(); }

    // 和 GraphHitTester 使用同一标题三角命中框。 / Use the editor's title triangle hit box.
    private Box arrow() {
        return new Box(px(x) + px((width() - 22) * zoom), px(y) + px(2 * zoom), px(12 * zoom), px(12 * zoom));
    }

    Pt target(String key, float value) {
        Pt p = controls.target(key, value);
        return new Pt(px(x) + p.x() * zoom, px(y) + (editTop() + p.y()) * zoom);
    }

    Pt attention() {
        if (!expanded) {
            var a = arrow();
            return new Pt(a.x() + a.w() / 2f, a.y() + a.h() / 2f);
        }
        return focus == null ? null : target(focus, node.params[param(focus)]);
    }

    boolean dragging() { return controls.dragging(); }
    void cancel() { pan = -1; controls.cancel(); }

    void click(double mx, double my, int button, TutorialLesson lesson) {
        if (dragging() || pan >= 0) return;
        if (button == 0) {
            if (!expanded && arrow().has(mx, my)) {
                lesson.expandPanel();
                sync(lesson);
                return;
            }
            if (lesson.phase() == PANEL_PRACTICE && controls.press(localX(mx), localY(my), focus)) return;
        }
        if (button == 0 || button == EditorKeys.panMouseButton()) pan = button;
    }

    void release(double mx, double my, int button, TutorialLesson lesson) {
        if (pan == button) pan = -1;
        if (button == 0 && lesson.phase() == PANEL_PRACTICE && controls.release(localX(mx), localY(my))) {
            lesson.checkPanel(node.params[param(focus)]);
            sync(lesson);
        }
    }

    void drag(double mx, double my, int button, double dx, double dy) {
        if (button == 0 && dragging()) controls.drag(localX(mx), localY(my));
        else if (pan == button) {
            x += (float) dx;
            y += (float) dy;
            limit();
        }
    }

    void zoom(double mx, double my, double amount, boolean pinch) {
        if (dragging() || !view.has(mx, my)) return;
        float next = Math.max(.4f, pinch ? ScreenTransform.pinchStep(zoom, amount) : ScreenTransform.zoomStep(zoom, amount));
        x = (float) (mx - (mx - x) * next / zoom);
        y = (float) (my - (my - y) * next / zoom);
        zoom = next;
        limit();
    }

    private void limit() {
        int h = editTop() + (expanded ? EditPanel.expandedEditHeight(node, null) : 0);
        x = Math.clamp(x, view.x() + 12 - width() * zoom, view.right() - 12f);
        y = Math.clamp(y, view.y() + 12 - h * zoom, view.bottom() - 12f);
    }

    void render(GuiGraphics g, TutorialLesson lesson, int mx, int my) {
        sync(lesson);
        renderer.renderGrid(g, 0, 0, zoom, view.right(), view.bottom());
        Map<Integer, GraphEditor.EditState> states = expanded ? Map.of(node.id, controls.state(graph)) : Map.of();
        renderer.renderNodes(g, graph, graph.nodes, Set.of(), null, states.keySet(), states,
            0, 0, zoom, mx, my, null, Map.of());
        int accent = NodeRenderer.CWD();
        if (!expanded) {
            var a = arrow();
            g.renderOutline(a.x() - 2, a.y() - 2, a.w() + 4, a.h() + 4, accent);
        } else if (focus != null) {
            var b = controls.bounds(focus);
            int base = px(y) + px(editTop() * zoom);
            g.enableScissor(view.x(), base + px(3 * zoom), view.right(), base + px(EditPanel.expandedEditHeight(node, null) * zoom));
            try {
                int left = px(x) + px(b.x() * zoom), top = base + px(b.y() * zoom);
                g.renderOutline(left - 1, top - 1, px(b.w() * zoom) + 2, px(b.h() * zoom) + 2, accent);
                if (!isButton(focus)) {
                    var p = target(focus, goal);
                    int u = px(p.x()), v = px(p.y());
                    // 标记目标刻度，留出中心以免遮住手柄。 / Mark the target without obscuring the handle.
                    if (b.h() > EditAreaGeometry.ROW_H) g.renderOutline(u - 4, v - 4, 9, 9, accent);
                    else {
                        g.fill(u - 1, top, u + 2, top + 3, accent);
                        g.fill(u - 1, top + px(b.h() * zoom) - 3, u + 2, top + px(b.h() * zoom), accent);
                    }
                }
            } finally {
                g.disableScissor();
            }
        }
    }

    private boolean isButton(String key) {
        var c = controls.control(key);
        return c.pad() == null && (c.widget() == null || c.widget().kind() != CustomWidget.Kind.SLIDER);
    }
}
