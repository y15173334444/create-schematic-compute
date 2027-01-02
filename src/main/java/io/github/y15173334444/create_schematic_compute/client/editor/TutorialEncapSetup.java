package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Line;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Node;
import io.github.y15173334444.create_schematic_compute.client.editor.TutorialUi.Box;
import io.github.y15173334444.create_schematic_compute.client.editor.WireGeometry.Pt;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static io.github.y15173334444.create_schematic_compute.client.editor.ScreenTransform.px;
import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.ENCAPSULATION;

/** 点三角只切换示例图层级。接线练习另起父图，不改变玩家当前所在的图。
 *  The arrow switches preview scope only. Wiring starts in a fresh parent, leaving the player's view alone. */
final class TutorialEncapSetup extends TutorialPanelStage {
    private final GraphNode input, length, output;
    private TutorialLesson.Phase phase = PANEL_OPEN;
    private GraphNode focus;
    private float fitZoom;

    static List<Line> lines() {
        return List.of(EncapTutorials.line(ENCAPSULATION, "open"),
            EncapTutorials.line(ENCAPSULATION, "inside"), EncapTutorials.line(ENCAPSULATION, "back"));
    }

    TutorialEncapSetup(Screen screen) {
        super(screen, new Node(ENCAPSULATION.id, ENCAPSULATION.id, 0));
        EncapTutorials.install(graph, node);
        var nodes = node.subGraph.nodes;
        input = nodes.getFirst();
        length = nodes.get(1);
        output = nodes.getLast();
        // 求模的输出比输入低一行。两段线都沿引脚水平伸展。
        // The length output sits one row below its input. Align both wires horizontally.
        length.x = NodeRenderer.nw(input) + 48;
        output.x = length.x + NodeRenderer.nw(length) + 48;
        output.y = NodeRenderer.PH;
    }

    @Override
    NodeGraph doSync(TutorialLesson lesson) {
        var next = lesson.phase();
        if (next != phase) {
            phase = next;
            boolean enter = phase == PANEL_DEMO || phase == PANEL_RESULT;
            if (expanded != enter || phase == PANEL_DEMO) {
                cancel();
                expanded = enter;
                fit();
            }
        }
        // 跳过演示也停在出口，重播从入口重新开始。 / Skipping lands on the output. Replay starts at the input.
        double t = lesson.demoProgress();
        focus = phase == PANEL_RESULT || t >= .7 ? output : t < .3 ? input : length;
        return expanded ? node.subGraph : graph;
    }

    @Override
    int width() {
        return expanded ? px(output.x) + NodeRenderer.nw(output) : super.width();
    }

    @Override
    void fit() {
        float h = NodeRenderer.nh(expanded ? length : node);
        float fit = Math.min((view.w() - 16f) / width(), (view.h() - 36f) / h);
        zoom = fitZoom = Math.clamp(fit, ScreenTransform.MIN_ZOOM, 1.65f);
        x = view.x() + (view.w() - width() * zoom) / 2;
        y = view.y() + (view.h() - h * zoom) / 2;
    }

    @Override
    void zoom(double mx, double my, double amount, boolean pinch) {
        // 三列图可能比单节点面板的缩小下限还小。允许缩回全景。
        // Three columns can fit below the single-node zoom floor. Allow a return to the full view.
        if (expanded && fitZoom < .4f && view.has(mx, my) && amount < (pinch ? 1 : 0)) {
            float next = pinch ? ScreenTransform.pinchStep(zoom, amount) : ScreenTransform.zoomStep(zoom, amount);
            if (next < .4f) {
                fit();
                return;
            }
        }
        super.zoom(mx, my, amount, pinch);
    }

    private Box bounds(GraphNode child) {
        return box(px(child.x), px(child.y), NodeRenderer.nw(child), px(NodeRenderer.nh(child)));
    }

    @Override
    Pt attention() {
        var b = expanded ? bounds(focus) : arrow();
        return new Pt(b.x() + b.w() / 2f, b.y() + b.h() / 2f);
    }

    // 封装没有本地编辑框。展开后画整张子图。 / Opening a box shows its graph, with no local edit fields.
    @Override GraphEditor.EditState editState() { return null; }

    @Override
    void render(GuiGraphics g, TutorialLesson lesson, int mx, int my) {
        if (lesson.phase() == PANEL_OPEN) {
            super.render(g, lesson, mx, my);
            return;
        }
        var child = sync(lesson);
        float camX = (px(x) - view.x() - view.w() / 2f) / zoom;
        float camY = (px(y) - view.y() - view.h() / 2f) / zoom;
        renderer.renderGrid(g, camX, camY, zoom, view.right(), view.bottom());
        renderer.renderConnections(g, child, camX, camY, zoom);
        highlight(g);
        renderer.renderNodes(g, child, child.nodes, Set.of(), null, Set.of(), Map.of(),
            camX, camY, zoom, mx, my, null, Map.of());
        // 名称与主图引脚同源。小窗口也保留原字号。 / Keep parent pin names at full font size even in small views.
        name(g, input, EncapTutorials.color(input.outputType(0)));
        name(g, output, EncapTutorials.color(output.inputType(0)));
    }

    private void name(GuiGraphics g, GraphNode port, int color) {
        var b = bounds(port);
        var font = Minecraft.getInstance().font;
        g.drawCenteredString(font, port.displayText, b.x() + b.w() / 2, b.y() - font.lineHeight - 6, color);
    }

    @Override
    void highlight(GuiGraphics g) {
        var b = bounds(focus);
        g.renderOutline(b.x() - 3, b.y() - 3, b.w() + 6, b.h() + 6, NodeRenderer.CWD());
    }
}
