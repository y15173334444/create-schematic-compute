package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.GraphNode;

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

    /** 未截断 float 版——WireGeometry 参数引脚锚点先加行偏移、须保持连续坐标。
     *  Untruncated float form — WireGeometry parameter-pin anchors add row offsets
     *  afterwards and must keep continuous coordinates. */
    static float editAreaTopF(GraphNode n, float zoom) {
        return NodeRenderer.HH + NodeRenderer.PH * (n.functionalInputs() + n.outputs()) + 4 / zoom;
    }

    /** 点击管线的编辑区顶部（含调试图表区，节点本地 Y）：nh()+4/zoom。
     *  Click-pipeline edit-area top (debug chart area included, node-local Y):
     *  nh()+4/zoom. */
    static int editAreaTopWithChart(GraphNode n, float zoom) {
        return (int)(NodeRenderer.nh(n) + 4 / zoom);
    }

    /** 计算 BUS 编辑面板中第 pinIndex 个 band pin 的本地 Y 偏移（从节点顶部算起） (Calculate local Y offset from node top for band pin at index pinIndex in BUS edit panel) */
    static float bandPinY(GraphNode node, int pinIndex, double zoom) {
        int editLY = editAreaTop(node, zoom);
        return editLY + 30 + pinIndex * ROW_H;
    }
}
