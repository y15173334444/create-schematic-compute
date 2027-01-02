package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.CustomWidget;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.client.editor.TutorialUi.Box;
import io.github.y15173334444.create_schematic_compute.client.editor.WireGeometry.Pt;
import io.github.y15173334444.create_schematic_compute.graph.ChannelLayout;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import org.lwjgl.glfw.GLFW;

import static io.github.y15173334444.create_schematic_compute.client.editor.ScreenTransform.px;
import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;

/** 手调段独占一个未接线的主讲节点。只渲染它，不持有宿主或真实编辑器。
 *  A single unwired node for the controls lesson. No host, editor or live state is retained. */
final class TutorialPanelView extends TutorialPanelStage {
    private final float[] defaults;
    private final TutorialPanelControls controls;
    private final NodeTutorial.Panel panel;
    private TutorialLesson.Phase last;
    private int index = -1;
    private String focus;
    private float goal, start;
    private boolean discrete;

    TutorialPanelView(Screen screen, NodeTutorial course) {
        super(screen, course.nodes().stream().filter(n -> n.key().equals(course.target())).findFirst().orElseThrow());
        TutorialGraphs.configureExample(course, node);
        panel = course.panel();
        defaults = node.params.clone();
        controls = new TutorialPanelControls(node);
    }

    // 小窗口优先保证正在教的行能读、能点，避免把整条长节点强缩进画布。
    // On a short canvas keep the active row legible instead of shrinking a tall node to fit.
    @Override
    void fit() {
        float h = NodeRenderer.nh(node);
        // 为 7.1 的全部输出预留上方空间，切换布局时两排按钮留在原位。
        // Reserve room above the buttons for every 7.1 pin so neither row moves on a layout change.
        int spare = expanded && node.type == NodeType.CHANNEL
            ? (ChannelLayout.pins(ChannelLayout.SURROUND_7_1).length - node.outputs()) * NodeRenderer.PH : 0;
        int edit = expanded ? EditPanel.expandedEditHeight(node, null) : 0;
        float available = Math.max(1, view.h() - 12);
        float scale = (available - 4) / (h + spare + edit);
        // 短节点连标题一起展示。长节点保留至少 1 倍的控件，逐行跟随。
        // Keep short nodes intact. Follow tall panels row by row at a readable scale.
        if (expanded && scale < .8f) scale = 1;
        zoom = Math.clamp(Math.min(scale, (view.w() - 14f) / width()), .4f, 1.65f);
        x = view.x() + (view.w() - width() * zoom) / 2;
        y = view.y() + (view.h() - (editTop() + edit - spare) * zoom) / 2;
        if (expanded && (editTop() + edit) * zoom > available + 1)
            y = view.y() - editTop() * zoom + Math.max(4, view.h() - edit * zoom - 6);
        reveal();
    }

    private void reveal() {
        if (focus == null) return;
        controls.reveal(focus);
        Box b = controls.targetBounds(focus, goal);
        float top = px(y) + (editTop() + b.y()) * zoom;
        float bottom = top + b.h() * zoom;
        if (top < view.y() + 5) y += view.y() + 5 - top;
        else if (bottom > view.bottom() - 5) y -= bottom - view.bottom() + 5;
        float center = px(x) + (b.x() + b.w() / 2f) * zoom;
        if (center < view.x() || center > view.right()) x = view.x() + (view.w() - width() * zoom) / 2;
    }

    private int param(String key) { return controls.control(key).slot(); }

    // 演示和点击都只移动节点顶部，保留玩家缩放、平移后的面板锚点。
    // Compensate at the node origin on both demo and click, retaining the user's zoom and pan.
    private int channelOffset() {
        return node.type == NodeType.CHANNEL ? px(editTop() * zoom) : 0;
    }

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
        discrete = isDiscrete(focus);
    }

    @Override
    NodeGraph doSync(TutorialLesson lesson) {
        var phase = lesson.phase();
        int offset = channelOffset();
        if (last != phase || index != lesson.panelStep()) {
            controls.blur();
            boolean showControls = phase != PANEL_OPEN && phase != PANEL_START;
            boolean refit = last == null || showControls != expanded || phase == PANEL_DEMO && last == PANEL_RESULT;
            last = phase;
            index = lesson.panelStep();
            expanded = showControls;
            focus = null;
            if (!expanded) restore();
            else if (phase == PANEL_DEMO || phase == PANEL_RESULT) demonstrate(index);
            else if (phase == PANEL_PRACTICE) {
                // 展开与第一次输入之间可能没有渲染帧。 / Expansion may precede the first input without a frame.
                if (index == 0) restore();
                var task = panel.goals().get(index);
                focus = task.key();
                goal = task.value();
            }
            if (refit) {
                fit();
                offset = channelOffset();
            } else reveal();
        }
        if (phase == PANEL_DEMO) {
            float t = Math.clamp(((float) lesson.demoProgress() - .18f) / .52f, 0, 1);
            if (controls.control(focus).numeric()) {
                controls.demonstrateNumber(focus, goal, t);
                node.params[param(focus)] = t == 1 ? goal : start;
            } else if (node.type == NodeType.HUD_PITCH_LADDER) {
                // 演示逐档走过每一个可点的数值。 / Show each reachable tick along the way.
                node.params[param(focus)] = controls.snap(focus, start + (goal - start) * t);
            } else {
                t = discrete ? (t < .5f ? 0 : 1) : t * t * (3 - 2 * t);
                node.params[param(focus)] = t == 1 ? goal : t == 0 ? start : controls.snap(focus, start + (goal - start) * t);
            }
        }
        y += offset - channelOffset();
        return graph;
    }

    private int localX(double mx) { return (int) Math.floor((mx - px(x)) / zoom); }
    private int localY(double my) { return (int) Math.floor((my - px(y)) / zoom) - editTop(); }

    Pt target(String key, float value) {
        Pt p = controls.target(key, value);
        return new Pt(px(x) + p.x() * zoom, px(y) + (editTop() + p.y()) * zoom);
    }

    @Override
    Pt attention() {
        if (!expanded) {
            var a = arrow();
            return new Pt(a.x() + a.w() / 2f, a.y() + a.h() / 2f);
        }
        // 分段按钮与步进器看向要点的一侧，滑杆与摇杆继续跟随当前位置。
        // Look at the requested segment or arrow, and follow current slider and pad positions.
        boolean directional = controls.segmented() || node.type == NodeType.HUD_PITCH_LADDER;
        return focus == null ? null : target(focus, directional ? goal : node.params[param(focus)]);
    }

    @Override
    boolean dragging() { return controls.dragging(); }
    @Override
    void cancel() { super.cancel(); controls.cancel(); }

    @Override
    boolean pressControl(double mx, double my, TutorialLesson lesson) {
        if (lesson.phase() == PANEL_PRACTICE) {
            if (node.type == NodeType.HUD_PITCH_LADDER) start = node.params[param(focus)];
            int offset = channelOffset();
            if (controls.press(localX(mx), localY(my), focus)) {
                y += offset - channelOffset();
                return true;
            }
        }
        controls.blur();
        return false;
    }

    @Override
    boolean key(int key, int mods, TutorialLesson lesson) {
        if (lesson.phase() != PANEL_PRACTICE || !controls.editing()) return false;
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            lesson.checkPanel(controls.submit());
            sync(lesson);
        } else controls.editKey(key, mods);
        return true;
    }

    @Override
    void typed(char ch, TutorialLesson lesson) {
        if (lesson.phase() == PANEL_PRACTICE) controls.typed(ch);
    }

    @Override
    void release(double mx, double my, int button, TutorialLesson lesson) {
        super.release(mx, my, button, lesson);
        if (button == 0 && lesson.phase() == PANEL_PRACTICE && controls.release(localX(mx), localY(my))) {
            // 正向中间步无需纠错，按反方向或抵达目标才给反馈。
            // Keep approaching ticks silent. Give feedback on a wrong turn or arrival.
            float value = node.params[param(focus)];
            if (node.type == NodeType.HUD_PITCH_LADDER && Math.abs(goal - value) < Math.abs(goal - start)
                    && !panel.goals().get(index).accepts(value)) return;
            lesson.checkPanel(value);
            sync(lesson);
        }
    }

    @Override
    void drag(double mx, double my, int button, double dx, double dy) {
        if (button == 0 && dragging()) controls.drag(localX(mx), localY(my));
        else super.drag(mx, my, button, dx, dy);
    }

    @Override
    GraphEditor.EditState editState() { return controls.state(graph); }

    /** 数字框半截输入随操作者走。 / Half-typed numbers follow the operator. */
    @Override
    void captureExtras(net.minecraft.nbt.CompoundTag draft) { controls.captureRemote(draft); }

    @Override
    void applyExtras(net.minecraft.nbt.CompoundTag draft) { controls.applyRemote(draft); }

    @Override
    void highlight(GuiGraphics g) {
        int accent = NodeRenderer.CWD();
        if (focus != null) {
            var b = controls.targetBounds(focus, goal);
            int base = px(y) + px(editTop() * zoom);
            g.enableScissor(view.x(), base + px(3 * zoom), view.right(), base + px(EditPanel.expandedEditHeight(node, null) * zoom));
            try {
                int left = px(x) + px(b.x() * zoom), top = base + px(b.y() * zoom);
                g.renderOutline(left - 1, top - 1, px(b.w() * zoom) + 2, px(b.h() * zoom) + 2, accent);
                if (!isDiscrete(focus)) {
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

    private boolean isDiscrete(String key) {
        var c = controls.control(key);
        return c.pad() == null && (c.widget() == null || c.widget().kind() != CustomWidget.Kind.SLIDER);
    }
}
