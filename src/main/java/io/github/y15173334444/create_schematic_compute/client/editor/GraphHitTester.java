package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeConnection;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;

/** 命中测试引擎 — 节点/连线/展开指示器的纯读命中几何（功能面拆分刀 1，行为逐字搬迁）。
 *  命中盒与渲染同源；被 GraphEditor 各交互簇与遮挡门控共用。
 *  Hit-testing engine — pure read-only hit geometry for nodes / wires / expand indicators
 *  (feature-face split cut 1, verbatim move). Hit boxes share the renderer's geometry source;
 *  consumed by GraphEditor's interaction clusters and the occlusion gate.
 */
final class GraphHitTester {

    private final GraphEditor ed;

    GraphHitTester(GraphEditor ed) {
        this.ed = ed;
    }

    /** 检测 ▶/▼ 展开按钮点击 (Detect expand/collapse indicator button click) */
    GraphNode hitExpandIndicator(double mx, double my, NodeGraph graph) {
        float indicatorSize = 12 * ed.zoom;
        float scx = ed.s2cX(mx), scy = ed.s2cY(my);
        var candidates = ed.spatialIndex.queryPoint(scx, scy);
        boolean anyCapable = false;
        for (var n : candidates)
            if (n.type != NodeType.COMMENT && hasExpandIndicator(n)) { anyCapable = true; break; }
        if (!anyCapable) return null;
        // 触摸优先级:按绘制顺序(sortB 升序)扫描全部节点。上层节点的实体矩形(含展开编辑区)
        // 覆盖此点时清掉下层指示器命中;上层节点自身指示器命中则覆盖下层——与视觉遮挡一致。
        // Touch priority: scan all nodes in draw order (sortB ascending). A higher node's body rect
        // (expanded edit area included) covering the point cancels any lower indicator hit; the higher
        // node's own indicator hit overrides lower ones — matching visual occlusion.
        var all = new java.util.ArrayList<>(graph.nodes);
        all.sort(java.util.Comparator.comparingInt(n -> n.sortB));
        GraphNode hit = null;
        for (var n : all) {
            if (!hasExpandIndicator(n)) continue;
            float sx = ed.c2sX(n.x), sy = ed.c2sY(n.y);
            float ix = sx + (io.github.y15173334444.create_schematic_compute.client.editor.NodeRenderer.nw(n) - 22) * ed.zoom;
            float iy = sy + 2 * ed.zoom;
            if (mx >= ix && mx <= ix + indicatorSize && my >= iy && my <= iy + indicatorSize) {
                hit = n;
                continue;
            }
            // 节点实体(含展开编辑区)覆盖此点 → 此节点之上不再有指示器可穿透 / body covers the point → no lower indicator may receive it
            float nwpx = io.github.y15173334444.create_schematic_compute.client.editor.NodeRenderer.nw(n) * ed.zoom;
            float nhpx = (ed.fullNodeHeight(n) + 4) * ed.zoom;
            if (mx >= sx && mx <= sx + nwpx && my >= sy && my <= sy + nhpx) hit = null;
        }
        return hit;
    }

    /** 该类型是否渲染 ▶/▼ 展开指示器——委托 NodeRenderer 的单一来源表（拓扑 P2 表驱动化；
     *  原为与绘制条件手工同步的逐字 OR 链复制品）。
     *  Whether this type renders the ▶/▼ expand indicator — delegates to NodeRenderer's
     *  single-source table (topology P2; this used to be a hand-synced verbatim copy of
     *  the drawing condition). */
    private static boolean hasExpandIndicator(GraphNode n) {
        return NodeRenderer.hasExpandIndicator(n);
    }

    /** Sort candidates by A-layer first (higher A = visually on top), then B descending within the same A.
     *  先按 A 层排序（A 值越大越靠上），同 A 层内按 B 降序排列。
     *  <p>
     *  A=1 for COMMENT nodes (behind A=3 nodes), A=3 for regular nodes.
     *  This ensures that when a click overlaps both a comment and a regular node,
     *  the regular node (visually on top) is hit first.
     *  注释节点 A=1（在 A=3 的常规节点之后），确保点击同时覆盖注释和常规节点时，
     *  视觉上在上的常规节点优先被命中。
     *  @param a 节点 A / node A
     *  @param b 节点 B / node B
     *  @return 比较结果（负值 a 在前，正值 b 在前）/ comparison result */
    static int compareHitOrder(GraphNode a, GraphNode b) {
        int aA = a.type == NodeType.COMMENT ? 1 : 3;  // A=1 comments behind A=3 nodes
        int bA = b.type == NodeType.COMMENT ? 1 : 3;
        int cmp = Integer.compare(bA, aA); // higher A first
        if (cmp != 0) return cmp;
        return Integer.compare(b.sortB, a.sortB); // higher B first within same A
    }

    /** 遮挡 z 序门控：候选只有**严格高于** en（{@link #compareHitOrder} < 0）才算潜在遮挡者；
     *  en 自身与它身后的节点永远不是。显式比较而非「排序候选里遇到 en 就 break」——候选表
     *  由索引估算构建，估算短于渲染面板时 en 会缺席，break 式门控会把身后节点误判成遮挡者
     *  （长公式编辑区尾部看得见摸不着的直接机制）。
     *  Z-order gate for occlusion: a candidate is a potential occluder only when strictly
     *  above {@code en} ({@link #compareHitOrder} < 0) — never en itself, never anything
     *  behind it. Explicit comparison rather than "break on meeting en in the sorted
     *  candidates": the list comes from the index estimate, and when that falls short of the
     *  rendered panel en is absent, which made the break form misjudge behind-nodes as
     *  occluders (the direct mechanism behind a long formula edit panel being visible yet
     *  untouchable at the bottom). */
    static boolean isOccluderInHitOrder(GraphNode n, GraphNode en) {
        return n != en && compareHitOrder(n, en) < 0;
    }

    /** 检测鼠标位置下最上层的节点（按 A 层排序，含展开面板高度）。
     *  Hit-test the topmost node under the mouse cursor (sorted by A-layer, includes expanded panel height).
     *  @param mx 鼠标 X（屏幕坐标）/ mouse X (screen coords)
     *  @param my 鼠标 Y（屏幕坐标）/ mouse Y (screen coords)
     *  @return 命中的节点，无命中返回 null / the hit node, or null */
    GraphNode hitNode(double mx, double my) {
        float scx = ed.s2cX(mx), scy = ed.s2cY(my);
        var candidates = ed.spatialIndex.queryPoint(scx, scy);
        if (candidates.isEmpty()) return null;
        candidates.sort(GraphHitTester::compareHitOrder);
        for (var n : candidates) {
            // 命中盒与渲染同源（JIT-1）：吸附原点 + 一次取整的尺寸——点击边界与画框逐像素
            // 一致。 / Hit box from the same source as rendering (JIT-1): snapped origin plus
            // one rounded size — the click boundary matches the drawn frame pixel for pixel.
            float sx=ScreenTransform.nodeX(ed::c2sX, n), sy=ScreenTransform.nodeY(ed::c2sY, n), sw=NodeRenderer.nw(n)*ed.zoom;
            // 与渲染同源：nh() 含调试图表（DEBUG_SIGNAL_GEN/PROBE 的 XY 图区）
            // Same source as rendering: nh() includes the debug chart area.
            float nh = NodeRenderer.nh(n) * ed.zoom + 4;
            if (n.type == NodeType.COMMENT) nh = n.commentHeight * ed.zoom;
            if (ed.expandedNodeIds.contains(n.id) && n.type != NodeType.COMMENT)
                nh += EditPanel.expandedEditHeight(n, ed.nodeEditStatesById.get(n.id)) * ed.zoom;
            if(mx>=sx&&mx<=sx+ScreenTransform.px(sw)&&my>=sy&&my<=sy+ScreenTransform.px(nh)) return n;
        }
        return null;
    }

    /** 删除连线命中阈值（屏幕像素）/ Delete-wire hit threshold (screen px) */
    private static final float WIRE_HIT_PX = 12f;

    /** 并列判定带（屏幕像素 = 线宽）：两条线到光标距离差在 1px 内视为「并列」（同一像素上
     *  分不出是谁），取画序最上（connections 靠后 = 画得越晚越靠上）——交叉口删的是你看见的
     *  那条；距离差超过线宽则按最近者胜。
     *  Tie band (screen px = the wire width): wires within 1px of each other are "tied" (you
     *  cannot tell them apart at that pixel) and the topmost-drawn (later in connections =
     *  painted later) wins — at a crossing you delete the one you see; beyond the band the
     *  nearest wins. */
    private static final float WIRE_Z_TIE_PX = 1f;

    /** 检测鼠标位置下的连线（对贝塞尔曲线做逐段距离检测，阈值 12px）。
     *  命中曲线与画线共用 {@link WireGeometry} 的锚点与贝塞尔取点——画出来的线必可命中。
     *  距离只在**看得见**的线段上量：最近点被节点体 / 展开编辑面板盖住（它们画在连线之上，
     *  A=2 < A=3）的线段不参与，看不见的线（含隐藏邻线）不会抢走命中；
     *  并列时取画序最上的一条。
     *  Hit-test connections under the mouse cursor (segment-by-segment distance check on the
     *  bezier curve, 12px threshold). The hit curve shares {@link WireGeometry}'s anchors and
     *  sampling with the renderer — whatever is drawn is hittable. Distance is measured over
     *  **visible** stretches only: segments whose nearest point is painted over by a node body /
     *  expanded edit panel (which draw above the wires, A=2 &lt; A=3) never count, so invisible
     *  wires — and hidden neighbours — cannot steal the hit; ties go to the topmost-drawn wire.
     *  @param mx 鼠标 X（屏幕坐标）/ mouse X (screen coords)
     *  @param my 鼠标 Y（屏幕坐标）/ mouse Y (screen coords)
     *  @return 命中的连线，无命中返回 null / the hit connection, or null */
    NodeConnection hitConn(double mx, double my) {
        var graph = ed.getGraph();
        var conns = graph.storedConnections();
        var offsets = WireGeometry.fanOffsets(graph, ed.zoom);
        float[] minVis = new float[conns.size()];
        java.util.Arrays.fill(minVis, Float.MAX_VALUE);
        float[] closest = new float[2];
        for (int ci = 0; ci < conns.size(); ci++) {
            NodeConnection c = conns.get(ci);
            GraphNode fn = graph.findNode(c.fromId), tn = graph.findNode(c.toId);
            if (fn == null || tn == null) continue;
            boolean inactive = graph.isInactiveConnection(c);
            var from = WireGeometry.fromAnchor(fn, c, inactive, ed.zoom);
            var to = WireGeometry.toAnchor(tn, c, inactive, ed.zoom);
            float fx = ScreenTransform.anchorX(ed::c2sX, fn, from, ed.zoom);
            float fy = ScreenTransform.anchorY(ed::c2sY, fn, from, ed.zoom);
            float tx = ScreenTransform.anchorX(ed::c2sX, tn, to, ed.zoom);
            float ty = ScreenTransform.anchorY(ed::c2sY, tn, to, ed.zoom);
            var offset = inactive ? offsets.get(c) : null;
            float dist = (float)Math.sqrt((tx-fx)*(tx-fx)+(ty-fy)*(ty-fy));
            int steps = Math.max(10, (int)(dist*0.3f));
            float px = fx, py = fy;
            for (int i = 1; i <= steps; i++) {
                float t = i/(float)steps;
                float nx = WireGeometry.bezierX(fx, tx, t);
                float ny = WireGeometry.bezierY(fy, ty, t);
                if (offset != null) {
                    nx += WireGeometry.fan(offset.x(), t);
                    ny += WireGeometry.fan(offset.y(), t);
                }
                float segDist = closestOnSegment((float)mx, (float)my, px, py, nx, ny, closest);
                // 只有看得见的最近点才参与：被节点体盖住的线段删不到（也删不走）
                // Only a visible nearest point counts: stretches under a node body are
                // un-deletable (and cannot steal the hit).
                if (segDist < minVis[ci] && segDist < WIRE_HIT_PX
                    && !coveredByNodeBody(closest[0], closest[1])) {
                    minVis[ci] = segDist;
                }
                px = nx; py = ny;
            }
        }
        float dMin = Float.MAX_VALUE;
        for (float d : minVis) if (d < WIRE_HIT_PX && d < dMin) dMin = d;
        if (dMin == Float.MAX_VALUE) return null;
        NodeConnection best = null;
        for (int ci = 0; ci < minVis.length; ci++)
            if (minVis[ci] < WIRE_HIT_PX && minVis[ci] <= dMin + WIRE_Z_TIE_PX) best = conns.get(ci);
        return best;
    }

    /** 该屏幕点是否被普通节点体 / 展开编辑面板盖住（画序在连线之上；注释节点在连线之下，不遮挡）。
     *  盒口径与 {@code NodeRenderer.drawNode} 的涂盖范围一致（含 4px 缝与展开编辑面板实测高）。
     *  Whether this screen point is painted over by a regular node body / expanded edit panel
     *  (drawn above the wires; comment nodes sit below the wires and never occlude). The box
     *  matches {@code NodeRenderer.drawNode}'s paint extent (incl. the 4px gap and the measured
     *  expanded edit panel). */
    private boolean coveredByNodeBody(double px, double py) {
        for (var n : ed.getGraph().nodes) {
            if (n.type == NodeType.COMMENT) continue;
            // 盒口径与 drawNode 的涂盖范围一致（JIT-1）：吸附原点 + 一次取整的宽高。
            // The box matches drawNode's paint extent (JIT-1): snapped origin plus one rounded
            // size.
            float sx = ScreenTransform.nodeX(ed::c2sX, n), sy = ScreenTransform.nodeY(ed::c2sY, n);
            float sw = NodeRenderer.nw(n) * ed.zoom;
            float sh = NodeRenderer.nh(n) * ed.zoom + 4;
            if (ed.expandedNodeIds.contains(n.id))
                sh += EditPanel.calcRenderHeight(n, ed.zoom, ed.nodeEditStatesById.get(n.id)) * ed.zoom;
            if (px >= sx && px < sx + ScreenTransform.px(sw) && py >= sy && py < sy + ScreenTransform.px(sh)) return true;
        }
        return false;
    }

    /** 线段上离 (px,py) 最近的点，写入 out[0..1]，返回该距离。
     *  Closest point on segment (x1,y1)-(x2,y2) to (px,py), stored into out; returns the distance. */
    static float closestOnSegment(float px,float py,float x1,float y1,float x2,float y2,float[] out){
        float abx=x2-x1, aby=y2-y1, apx=px-x1, apy=py-y1;
        float dot=apx*abx+apy*aby, len2=abx*abx+aby*aby;
        float t=len2==0?0:Math.max(0,Math.min(1,dot/len2));
        float cx=x1+t*abx, cy=y1+t*aby;
        out[0]=cx; out[1]=cy;
        float dx=px-cx, dy=py-cy;
        return (float)Math.sqrt(dx*dx+dy*dy);
    }
}
