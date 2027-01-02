package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Line;
import io.github.y15173334444.create_schematic_compute.client.editor.TutorialUi.Box;
import io.github.y15173334444.create_schematic_compute.client.editor.WireGeometry.Pt;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Node;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.PinType;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

import static io.github.y15173334444.create_schematic_compute.client.editor.SignalTutorials.BANDS;
import static io.github.y15173334444.create_schematic_compute.client.editor.SignalTutorials.BAND_TYPES;
import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;

/** 频道命名演示只改示例节点。输入端展示的是课中对端的定义，不查询玩家的频道。
 *  Only the example is renamed. Receivers show the scripted sender's declarations without a live lookup. */
final class TutorialSignalSetup extends TutorialPanelStage {
    private final String channel;
    private final int expandedHeight;
    private SpectatorEditState state;
    private TutorialLesson.Phase phase = PANEL_OPEN;
    private int step;
    private String draft = "";

    static List<Line> lines(NodeType type) {
        if (type != NodeType.PRIVATE_IN && type != NodeType.PRIVATE_OUT
                && type != NodeType.BUS_IN && type != NodeType.BUS_OUT) return List.of();
        var lines = new ArrayList<Line>();
        lines.add(line(type, "open"));
        lines.add(line(type, "channel"));
        if (type == NodeType.BUS_OUT) for (String band : BANDS) lines.add(line(type, band));
        if (type == NodeType.BUS_IN) lines.add(line(type, "bands"));
        lines.add(line(type, "result"));
        return List.copyOf(lines);
    }

    private static Line line(NodeType type, String key) {
        String suffix = type.id + ".setup." + key;
        return new Line(TutorialUi.PREFIX + "line." + suffix, TutorialUi.PREFIX + suffix);
    }

    TutorialSignalSetup(Screen screen, NodeType type) {
        super(screen, new Node(type.id, type.id, 0));
        boolean bus = type == NodeType.BUS_IN || type == NodeType.BUS_OUT;
        channel = bus ? "drive" : "rpm";
        // 一开始就为四行预留空间，逐行新增时保持镜头稳定。
        // Reserve all four rows up front so each addition leaves the camera still.
        expandedHeight = EditPanel.expandedEditHeight(node, null) + (bus ? BANDS.size() * EditAreaGeometry.ROW_H : 0);
    }

    private static String prefix(String value, double progress, double start) {
        double t = Math.clamp((progress - start) / (.8 - start), 0, 1);
        return value.substring(0, (int) Math.round(t * value.length()));
    }

    // 第 0 步输入频道。后续每一步先指向 +，生成与编辑器相同的默认名，再改名。
    // Step zero types the channel. Later steps point at +, create the editor's default band and rename it.
    private String draft(TutorialLesson lesson) {
        if (lesson.phase() == PANEL_OPEN) return "";
        if (lesson.phase() == PANEL_RESULT) return null;
        double t = lesson.demoProgress();
        if (lesson.panelStep() == 0) return prefix(channel, t, .1);
        if (node.type != NodeType.BUS_OUT || t < .2) return null;
        int index = lesson.panelStep() - 1;
        return t < .4 ? "band_" + index : prefix(BANDS.get(index), t, .4);
    }

    // 从当前步重建，快进、跳过和重播都不依赖前一帧是否渲染。
    // Reconstruct from the current step even if a frame was skipped or playback restarted.
    private void demonstrate() {
        node.signalName = step == 0 ? draft : channel;
        boolean matched = channel.equals(node.signalName);
        if (node.type == NodeType.PRIVATE_IN) node.bandTypes.set(0, matched ? PinType.FLOAT : PinType.EMPTY);
        if (node.type == NodeType.PRIVATE_IN || node.type == NodeType.PRIVATE_OUT) return;
        node.signalBands.clear();
        node.bandTypes.clear();
        if (node.type == NodeType.BUS_IN) {
            if (matched) {
                node.signalBands.addAll(BANDS);
                node.bandTypes.addAll(BAND_TYPES);
            }
        } else if (step > 0) {
            node.signalBands.addAll(BANDS.subList(0, step - 1));
            if (draft != null) node.signalBands.add(draft);
            node.bandTypes.addAll(Collections.nCopies(node.bandCount(), PinType.EMPTY));
        }
    }

    @Override
    NodeGraph doSync(TutorialLesson lesson) {
        String next = draft(lesson);
        if (phase == lesson.phase() && step == lesson.panelStep() && Objects.equals(draft, next)) return graph;
        boolean refit = phase == PANEL_OPEN || lesson.phase() == PANEL_OPEN || phase == PANEL_RESULT;
        boolean refocus = step != lesson.panelStep() || draft == null;
        phase = lesson.phase();
        expanded = phase != PANEL_OPEN;
        step = lesson.panelStep();
        draft = next;
        demonstrate();
        state = null;
        if (refit) fit();
        else if (refocus) reveal();
        return graph;
    }

    @Override
    void fit() {
        int edit = expanded ? expandedHeight : 0;
        float scale = (view.h() - 16f) / (NodeRenderer.nh(node) + edit);
        zoom = Math.clamp(Math.min(scale, (view.w() - 14f) / width()), .4f, 1.65f);
        x = view.x() + (view.w() - width() * zoom) / 2;
        y = view.y() + (view.h() - (editTop() + edit) * zoom) / 2;
        reveal();
    }

    private void reveal() {
        var b = focus();
        if (b == null) return;
        if (b.y() < view.y() + 5) y += view.y() + 5 - b.y();
        else if (b.bottom() > view.bottom() - 5) y -= b.bottom() - view.bottom() + 5;
        if (b.x() < view.x() || b.right() > view.right()) x = view.x() + (view.w() - width() * zoom) / 2;
    }

    private Box focus() {
        if (!expanded) return arrow();
        if (phase != PANEL_DEMO) return null;
        int row = EditAreaGeometry.rowY(editTop(), step);
        if (step == 0) return box(4, row, width() - 8, 16);
        if (node.type == NodeType.BUS_IN) return box(4, row, width() - 8, node.bandCount() * EditAreaGeometry.ROW_H - 2);
        // + 被新频段取代，按钮移至下一行。 / The new field replaces + and the button drops one row.
        return draft == null ? box(4, row, 20, 14) : box(22, row, 80, 16);
    }

    @Override
    Pt attention() {
        var b = focus();
        return b == null ? null : new Pt(b.x() + b.w() / 2f, b.y() + b.h() / 2f);
    }

    @Override
    GraphEditor.EditState editState() {
        if (state == null) state = new SpectatorEditState(graph, node);
        return state;
    }

    @Override
    void highlight(GuiGraphics g) {
        var b = focus();
        if (b != null) g.renderOutline(b.x() - 2, b.y() - 2, b.w() + 4, b.h() + 4, NodeRenderer.CWD());
    }
}
