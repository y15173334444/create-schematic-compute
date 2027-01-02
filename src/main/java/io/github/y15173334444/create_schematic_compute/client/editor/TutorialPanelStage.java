package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.client.editor.TutorialUi.Box;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;

import java.util.Map;
import java.util.Set;

import static io.github.y15173334444.create_schematic_compute.client.editor.ScreenTransform.px;

/** 手调练习与只读命名演示共用单节点画布。镜头、展开三角和示例图都与原编辑器隔离。
 *  A single-node canvas for controls and read-only naming demos. The camera, expansion and graph are local. */
abstract class TutorialPanelStage {
    final NodeGraph graph = NodeGraph.isolatedPreview();
    final GraphNode node;
    final NodeRenderer renderer;
    Box view = new Box(0, 0, 0, 0);
    boolean expanded;
    float x, y, zoom = 1;
    private int pan = -1;

    TutorialPanelStage(Screen screen, NodeTutorial.Node target) {
        node = TutorialGraphs.add(graph, target);
        renderer = new NodeRenderer(v -> px(x) + v * zoom, v -> px(y) + v * zoom, screen);
    }

    abstract NodeGraph sync(TutorialLesson lesson);
    abstract WireGeometry.Pt attention();
    abstract void fit();
    abstract GraphEditor.EditState editState();
    abstract void highlight(GuiGraphics g);

    int editTop() { return EditAreaGeometry.editAreaTopWithChart(node, zoom); }
    int width() { return NodeRenderer.nw(node); }

    void layout(Box area) {
        if (view.equals(area)) return;
        view = area;
        cancel();
        fit();
    }

    Box box(int left, int top, int w, int h) {
        return new Box(px(x) + px(left * zoom), px(y) + px(top * zoom), px(w * zoom), px(h * zoom));
    }

    // 与编辑器标题三角的命中框一致。 / Match the editor's title triangle.
    Box arrow() { return box(width() - 22, 2, 12, 12); }

    void click(double mx, double my, int button, TutorialLesson lesson) {
        if (dragging() || pan >= 0 || !view.has(mx, my)) return;
        if (button == 0 && node.type != NodeType.COMMENT && !expanded && NodeRenderer.hasExpandIndicator(node)
                && arrow().has(mx, my)) {
            lesson.expandPanel();
            sync(lesson);
            return;
        }
        if (button == 0 && pressControl(mx, my, lesson)) return;
        if (button == 0 || button == EditorKeys.panMouseButton()) pan = button;
    }

    void release(double mx, double my, int button, TutorialLesson lesson) {
        if (pan == button) pan = -1;
    }

    void drag(double mx, double my, int button, double dx, double dy) {
        if (pan != button) return;
        x += (float) dx;
        y += (float) dy;
        limit();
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
        float h = node.type == NodeType.COMMENT ? NodeRenderer.nh(node)
            : editTop() + (expanded ? EditPanel.expandedEditHeight(node, null) : 0);
        x = Math.clamp(x, view.x() + 12 - width() * zoom, view.right() - 12f);
        y = Math.clamp(y, view.y() + 12 - h * zoom, view.bottom() - 12f);
    }

    void render(GuiGraphics g, TutorialLesson lesson, int mx, int my) {
        sync(lesson);
        renderer.renderGrid(g, 0, 0, zoom, view.right(), view.bottom());
        Map<Integer, GraphEditor.EditState> states = expanded ? Map.of(node.id, editState()) : Map.of();
        // 注释在连线下方单独绘制，展开时在框内编辑。
        // Comments use a separate pass behind the wires, with the editor inside the note.
        if (node.type == NodeType.COMMENT) {
            renderer.renderCommentNodes(g, graph.nodes, Set.of(), null, states.keySet(), states,
                0, 0, zoom, mx, my, null, Map.of());
            highlight(g);
            return;
        }
        renderer.renderNodes(g, graph, graph.nodes, Set.of(), null, states.keySet(), states,
            0, 0, zoom, mx, my, null, Map.of());
        if (!expanded && NodeRenderer.hasExpandIndicator(node)) {
            var a = arrow();
            g.renderOutline(a.x() - 2, a.y() - 2, a.w() + 4, a.h() + 4, NodeRenderer.CWD());
        } else highlight(g);
    }

    void cancel() { pan = -1; }
    boolean pressControl(double mx, double my, TutorialLesson lesson) { return false; }
    boolean dragging() { return false; }
    boolean key(int key, int mods, TutorialLesson lesson) { return false; }
    void typed(char ch, TutorialLesson lesson) {}
}
