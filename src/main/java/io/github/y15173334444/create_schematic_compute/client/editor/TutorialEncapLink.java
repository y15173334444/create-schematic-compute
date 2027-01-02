package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.EditorTheme;
import io.github.y15173334444.create_schematic_compute.client.editor.TutorialUi.Box;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.PinType;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;

import static io.github.y15173334444.create_schematic_compute.graph.NodeType.*;

/** 封装输出课下方的主图连线。保留与剪除完全由临时父图决定。
 *  The output lesson's outside wire. The isolated parent graph alone retains or cuts it. */
final class TutorialEncapLink {
    final NodeGraph parent = NodeGraph.isolatedPreview();
    final GraphNode box = parent.addNode(ENCAPSULATION, 0, 0);
    final GraphNode probe = parent.addNode(DEBUG_PROBE, 0, 0);
    private int round = -1;
    private Box bounds = new Box(0, 0, 0, 0);

    TutorialEncapLink(NodeGraph child) {
        box.subGraph = child;
        parent.signalGraphChange();
    }

    // 仅开场、重播和练习起点预接外线。玩家拆掉再接同型来源时不能复活旧线。
    // Seed on entry, replay and practice only. Reconnecting after a cut cannot revive the old wire.
    void beginRound(int next) {
        if (round == next) return;
        round = next;
        if (box.outputType(0) == PinType.FLOAT && parent.connections.isEmpty())
            parent.addConnectionWithPinIds(box.id, box.outputPinId(0), probe.id, probe.inputPinId(0));
    }

    int layout(Box area) {
        int h = area.w() >= 174 && area.h() >= 140 ? 22 : 0;
        bounds = new Box(area.x(), area.bottom() - h, area.w(), h);
        return area.h() - h;
    }

    boolean contains(double x, double y) { return bounds.has(x, y); }

    void render(GuiGraphics g, Font font) {
        if (bounds.h() == 0) return;
        var theme = EditorTheme.get();
        boolean linked = !parent.connections.isEmpty();
        String title = I18n.get("gui.create_schematic_compute.encap_main");
        String name = box.outputLabel(0);
        String target = I18n.get(DEBUG_PROBE.displayName);
        int w = Math.min(280, bounds.w() - 12);
        int x = bounds.x() + (bounds.w() - w) / 2;
        int cy = bounds.y() + bounds.h() / 2;
        int y = cy - font.lineHeight / 2;
        int start = x + font.width(title) + 12;
        int end = x + w - font.width(target);
        int a = start + font.width(name) + 6, b = end - 7;
        if (b - a < 18) return;
        g.fill(bounds.x(), bounds.y(), bounds.right(), bounds.bottom(), TutorialUi.opaque(theme.panelBg()));
        g.fill(bounds.x(), bounds.y(), bounds.right(), bounds.y() + 1, theme.panelBorder());
        g.drawString(font, title, x, y, theme.textMuted(), false);
        g.drawString(font, name, start, y, theme.textBright(), false);
        g.drawString(font, target, end, y, linked ? theme.textBright() : theme.textMuted(), false);
        if (linked) g.fill(a, cy - 1, b, cy + 1, NodeRenderer.CW());
        else g.drawCenteredString(font, "×", (a + b) / 2, y, NodeRenderer.ERR());
        g.fill(a - 2, cy - 2, a + 2, cy + 2, EncapTutorials.color(box.outputType(0)));
        g.fill(b - 2, cy - 2, b + 2, cy + 2, NodeRenderer.CPI());
    }
}
