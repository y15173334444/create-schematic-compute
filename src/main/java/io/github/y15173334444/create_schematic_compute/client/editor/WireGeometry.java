package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeConnection;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;

/**
 * 连线曲线几何的单一真相源：两端引脚锚点（图空间）+ 三次贝塞尔取点。
 * 渲染（{@link NodeWireRenderer}）、远端拖拽预览（{@link GraphPresenceTracker}）与删除
 * 命中（{@code GraphEditor.hitConn}）共用同一份公式——命中端曾手抄一份端点公式、源端 X
 * 写死常量宽度（140），宽体源节点（FORMULA / DEBUG_* / 曲线节点，宽 240）的命中曲线
 * 整体左偏 100·zoom 像素，画线看得见却点不中（「对准了连线删不掉」）。
 * Single source of truth for wire curve geometry: the two pin anchors (graph space) plus
 * cubic-bezier evaluation. Rendering ({@link NodeWireRenderer}), remote drag preview
 * ({@link GraphPresenceTracker}) and delete hit-testing ({@code GraphEditor.hitConn}) share
 * this one formula — the hit side once hand-copied the endpoints with a hard-coded source
 * width (140), leaving the hit curve of wide source nodes (FORMULA / DEBUG_* / curve nodes,
 * 240 wide) shifted 100·zoom px left of the drawn wire: visible, yet un-hittable.
 */
final class WireGeometry {

    private WireGeometry() {}

    /** 图空间锚点。 / An anchor in graph space. */
    record Pt(float x, float y) {}

    private record Ends(Pt from, Pt to) {}

    // 仅把两端都重合的虚线按稳定引脚名分组排开。中点错开 16 屏幕像素，端点不动。
    // Group coincident dashed wires once, then order by stable IDs. Separate midpoints by
    // 16 screen pixels while keeping both anchors fixed.
    static Map<NodeConnection, Pt> fanOffsets(NodeGraph graph, float zoom) {
        if (graph.storedConnections().size() - graph.connections.size() < 2) return Map.of();
        var groups = new HashMap<Ends, ArrayList<NodeConnection>>();
        for (var c : graph.storedConnections()) {
            if (!graph.isInactiveConnection(c)) continue;
            var fn = graph.findNode(c.fromId);
            var tn = graph.findNode(c.toId);
            if (fn == null || tn == null) continue;
            var key = new Ends(fromAnchor(fn, c, true, zoom), toAnchor(tn, c, true, zoom));
            groups.computeIfAbsent(key, k -> new ArrayList<>()).add(c);
        }
        var offsets = new HashMap<NodeConnection, Pt>();
        groups.forEach((ends, group) -> {
            if (group.size() < 2) return;
            group.sort(Comparator.comparing((NodeConnection c) -> String.valueOf(c.fromPinId))
                .thenComparing(c -> String.valueOf(c.toPinId)));
            boolean vertical = Math.abs(ends.to.y - ends.from.y) > Math.abs(ends.to.x - ends.from.x);
            for (int i = 0; i < group.size(); i++) {
                float offset = (i - (group.size() - 1) / 2f) * 16f;
                if (offset != 0) offsets.put(group.get(i), vertical ? new Pt(offset, 0) : new Pt(0, offset));
            }
        });
        return offsets;
    }

    // 两个控制点同时偏移，t=0.5 时达到给定的中点偏移量。
    // Shift both control points so the requested midpoint offset peaks at t=0.5.
    static float fan(float offset, float t) {
        return offset * 4 * t * (1 - t);
    }

    // 失效线只跟随仍可见的引脚。缺脚端和收起的编辑区贴标题边缘，旧索引不参与定位。
    // Follow visible pins by ID. Dock missing or collapsed ends on the header, ignoring stale indices.
    static Pt fromAnchor(GraphNode node, NodeConnection wire, boolean inactive, float zoom) {
        if (!inactive) return fromAnchor(node, wire.fromPin, zoom);
        int pin = node.isPlaceholder() ? -1 : node.outputPinIndex(wire.fromPinId);
        if (pin < 0 || (!node.expanded && node.type == NodeType.BUS_IN))
            return new Pt(node.x + NodeRenderer.nw(node), node.y + NodeRenderer.HH / 2f);
        return fromAnchor(node, pin, zoom);
    }

    static Pt toAnchor(GraphNode node, NodeConnection wire, boolean inactive, float zoom) {
        if (!inactive) return toAnchor(node, wire.toPin, zoom);
        int pin = node.isPlaceholder() ? -1 : node.inputPinIndex(wire.toPinId);
        if (pin < 0 || (!node.expanded && pin >= node.functionalInputs()))
            return new Pt(node.x, node.y + NodeRenderer.HH / 2f);
        return toAnchor(node, pin, zoom);
    }

    /** 输出侧锚点（图空间）：X 在节点右缘（动态宽度 nw），Y 按引脚类型（BUS_IN 频段脚
     *  在编辑区动态行，其余在引脚行中心）。
     *  Source anchor (graph space): X at the node's right edge (dynamic width nw), Y per pin
     *  kind (BUS_IN band pins at their dynamic edit-area rows, others at the pin row centre). */
    static Pt fromAnchor(GraphNode fn, int fromPin, float zoom) {
        float x = fn.x + NodeRenderer.nw(fn);
        float y = fn.type == NodeType.BUS_IN
            ? fn.y + EditAreaGeometry.bandPinY(fn, fromPin, zoom)
            : fn.y + NodeRenderer.HH + NodeRenderer.PH * (fn.functionalInputs() + fromPin) + NodeRenderer.PH / 2f;
        return new Pt(x, y);
    }

    /** 输入侧锚点（图空间）：X 在节点左缘，Y 按引脚类型（BUS_OUT 频段脚 / 功能引脚 /
     *  参数引脚）。
     *  Target anchor (graph space): X at the node's left edge, Y per pin kind (BUS_OUT band
     *  pin / functional input pin / parameter pin). */
    static Pt toAnchor(GraphNode tn, int toPin, float zoom) {
        float x = tn.x;
        float y;
        if (tn.type == NodeType.BUS_OUT) {
            y = tn.y + EditAreaGeometry.bandPinY(tn, toPin, zoom);
        } else if (toPin < tn.functionalInputs()) {
            y = tn.y + NodeRenderer.HH + NodeRenderer.PH * toPin + NodeRenderer.PH / 2f;
        } else {
            int pi = toPin - tn.functionalInputs();
            y = tn.y + EditAreaGeometry.editAreaTopF(tn, zoom) + pi * EditAreaGeometry.ROW_H + 12;
        }
        return new Pt(x, y);
    }

    /** 三次贝塞尔取点 X（控制点水平外扩 |x2-x1|·0.4）。端点须在同一空间（图或屏幕）。
     *  Cubic bezier X (control points bulge horizontally by |x2-x1|·0.4). Both endpoints
     *  must live in the same space (graph or screen). */
    static float bezierX(float x1, float x2, float t) {
        float dx = Math.abs(x2 - x1) * 0.4f, inv = 1 - t;
        return inv*inv*inv*x1 + 3*inv*inv*t*(x1+dx) + 3*inv*t*t*(x2-dx) + t*t*t*x2;
    }

    /** 三次贝塞尔取点 Y（两端切线水平）。 / Cubic bezier Y (flat end tangents). */
    static float bezierY(float y1, float y2, float t) {
        float inv = 1 - t;
        return inv*inv*inv*y1 + 3*inv*inv*t*y1 + 3*inv*t*t*y2 + t*t*t*y2;
    }
}
