package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;

/** 编辑区几何单源 — 行账本（18px 行 / 4px 行距 / 8px 频率行偏移）与编辑区顶部公式的
 *  唯一取数处。EditPanel 绘制、GraphEditor 点击段、WireGeometry 锚点同调用本类；
 *  高度账本在 graph 侧 {@link io.github.y15173334444.create_schematic_compute.graph.SpatialIndex#editHeight}
 *  （分层禁 editor→graph 反向依赖，两侧常量须同步——e26bf73 全链清点纪律）。
 *  Edit-area geometry single source — the one home of the row ledger (18px rows / 4px
 *  row gap / 8px frequency-row offset) and the edit-area top formula. EditPanel drawing,
 *  the GraphEditor click segments and WireGeometry anchors all call this class; the
 *  height ledger lives graph-side in SpatialIndex.editHeight (layering forbids the
 *  editor→graph reversal, so the constants must stay in sync — the e26bf73 full-chain
 *  sweep discipline).
 */
final class EditAreaGeometry {

    static final int ROW_H = 18;
    static final int ROW_GAP = 4;
    static final int FREQ_ROW_OFFSET = 8;

    private EditAreaGeometry() {}

    // 参数与频段方块的局部中心。实际连线仍接在节点边缘。
    // Local pin centers for parameters and bands. Wires still end at the node boundary.
    static int paramPinX() { return 6 + NodeRenderer.PR; }

    // 角度比对和曲目的绘制、点击和教程共用左右两段按钮的位置。
    // Angle Compare and Music share left/right button geometry for rendering, clicks and tutorials.
    static int segmentWidth(int width) { return (width - 16) / 2; }
    static int segmentX(int width, int column) { return 4 + column * (segmentWidth(width) + 4); }

    // 声道布局按 3 + 2 排列，保留编辑器原有的右、下边界命中规则。
    // Channel presets use a 3 + 2 grid. Keep the editor's inclusive right and bottom edges.
    record LayoutButton(int x, int y, int w, int h) {
        boolean contains(int mx, int my) {
            return mx >= x && mx <= x + w && my >= y && my <= y + h;
        }
    }

    static LayoutButton layoutButton(int width, int firstRowY, int index) {
        int w = (width - 20) / 3;
        return new LayoutButton(4 + index % 3 * (w + 4), firstRowY + index / 3 * ROW_H, w, 16);
    }

    // 显示组件的原生编辑区与教程共用按钮尺寸、有效点击区和步进范围。
    // Monitor lessons and the native panel share button sizes, hit regions and step limits.
    static final int IMAGE_TOGGLE_H = 14;
    static final int LADDER_ARROW_W = 16;
    static int ladderArrowX(int width, int dir) { return dir < 0 ? 4 : width - 4 - LADDER_ARROW_W; }
    static int ladderDirection(int width, int x) {
        if (x < 4 || x > width - 4) return 0;
        if (x <= ladderArrowX(width, -1) + LADDER_ARROW_W) return -1;
        return x >= ladderArrowX(width, 1) ? 1 : 0;
    }
    static int ladderStep(int row) { return row == 0 ? 5 : 1; }
    static int clampLadder(int row, int value) {
        return Math.clamp(value, ladderStep(row), row == 0 ? 90 : 30);
    }

    // 脚本框左侧留出行标，右侧留出内边距。 / Leave room for line markers and right padding.
    static final int SCRIPT_X = 28;
    static int scriptWidth(int width) { return width - SCRIPT_X - 8; }

    static int bandPinX(GraphNode node) {
        return node.type == NodeType.BUS_IN ? NodeRenderer.nw(node) - 12 : paramPinX();
    }

    /** 行 Y（账本）：base + 4 + row*18。 / Row Y (ledger): base + 4 + row*18. */
    static int rowY(int base, int row) {
        return base + ROW_GAP + row * ROW_H;
    }

    /** 频率行 Y（账本）：base + 8 + row*18。 / Frequency-row Y (ledger): base + 8 + row*18. */
    static int freqRowY(int base, int row) {
        return base + FREQ_ROW_OFFSET + row * ROW_H;
    }

    /** 编辑区顶部（节点本地 Y，整型截断）：HH+PH*(ins+outs)+4/zoom 的唯一拼写。
     *  重载保留各调用点的 float/double 除法语义（行为零变更纪律）。
     *  Edit-area top (node-local Y, truncated) — the one spelling of
     *  HH+PH*(ins+outs)+4/zoom. Overloads keep each call site's float/double division
     *  semantics (zero-behavior-change discipline). */
    static int editAreaTop(GraphNode n, float zoom) {
        return (int)(NodeRenderer.HH + NodeRenderer.PH * (n.functionalInputs() + n.outputs()) + 4 / zoom);
    }

    /** 同上（double 除法语义）。 / As above (double division semantics). */
    static int editAreaTop(GraphNode n, double zoom) {
        return (int)(NodeRenderer.HH + NodeRenderer.PH * (n.functionalInputs() + n.outputs()) + 4 / zoom);
    }

    /** 参数引脚从图表下方起算。连线保留浮点坐标，面板绘制时才取整。
     *  Parameter pins start below the chart. Keep wire coordinates continuous until panel layout. */
    static float editAreaTopF(GraphNode n, float zoom) {
        return NodeRenderer.nh(n) + 4 / zoom;
    }

    static float paramPinY(GraphNode n, int row, float zoom) {
        return editAreaTopF(n, zoom) + rowY(0, row) + 8;
    }

    /** 点击管线的编辑区顶部（含调试图表区，节点本地 Y）：nh()+4/zoom。
     *  Click-pipeline edit-area top (debug chart area included, node-local Y):
     *  nh()+4/zoom. */
    static int editAreaTopWithChart(GraphNode n, float zoom) {
        return (int)editAreaTopF(n, zoom);
    }

    /** 计算 BUS 编辑面板中第 pinIndex 个 band pin 的本地 Y 偏移（从节点顶部算起） (Calculate local Y offset from node top for band pin at index pinIndex in BUS edit panel) */
    static float bandPinY(GraphNode node, int pinIndex, double zoom) {
        int editLY = editAreaTop(node, zoom);
        return editLY + 30 + pinIndex * ROW_H;
    }
}
