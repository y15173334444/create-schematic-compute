package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.EvalSnapshot;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;

/** 曲线编辑面 — 控制点 / X 标记 / Y 刻度映射 / 调试图表点击的完整语义面
 *  （功能面拆分刀 7，行为逐字搬迁）+ 拖拽态与松手收尾器。渲染在 NodeCharts。
 *  **新图表行为落这里。**
 *  Chart editing face — the full control-point / x-marker / y-scale mapping /
 *  debug-chart click semantics (feature-face split cut 7, verbatim move) plus the
 *  drag state and release finishers. Rendering lives in NodeCharts.
 *  **New chart behaviour lands here.**
 */
final class GraphChartEditor {
    static final long DOUBLE_CLICK_MS = 300;

    final GraphEditor ed;

    GraphChartEditor(GraphEditor ed) {
        this.ed = ed;
    }

    /** 停机、冻结或快照缺项时保留上次读数。 / Retain the last reading on stop, freeze or missing data. */
    record ProbeReading(float value, boolean live) {}

    /** 没有读数时返回 null，不能用 get/getSub 的默认零值代替。
     *  Return null for a missing reading. The zero fallback of get/getSub would be ambiguous. */
    static ProbeReading probeReading(GraphNode n, EvalSnapshot snap, int encapId, boolean running) {
        if (!n.probeFrozen && snap != null) {
            var outputs = encapId < 0 ? snap.outputs() : snap.subOutputs().get(encapId);
            float[] pins = outputs == null ? null : outputs.get(n.id);
            if (pins != null && pins.length > 0) return new ProbeReading(pins[0], running);
        }
        return n.probeCount == 0 ? null : new ProbeReading(lastSample(n), false);
    }

    private static float lastSample(GraphNode n) {
        return n.probeHistory[(n.probeHead + n.probeHistory.length - 1) % n.probeHistory.length];
    }

    private static void appendSample(GraphNode n, float value) {
        n.probeHistory[n.probeHead] = value;
        n.probeHead = (n.probeHead + 1) % n.probeHistory.length;
        if (n.probeCount < n.probeHistory.length) n.probeCount++;
    }

    /** 每 tick 从当前图的服务端快照采样。 / Sample the active graph's server snapshot each tick. */
    static void sampleProbes(NodeGraph graph, EvalSnapshot snap, int encapId, boolean running) {
        if (!running || snap == null || snap == EvalSnapshot.EMPTY) return;
        for (GraphNode n : graph.nodes) {
            if (n.type != NodeType.DEBUG_PROBE || n.probeFrozen) continue;
            var reading = probeReading(n, snap, encapId, running);
            if (reading != null && reading.live()) appendSample(n, reading.value());
        }
    }

    /** 双击时保留两个 tick 之间刚显示的值，不重复追加相同的末点。
     *  Freeze a reading displayed between ticks without duplicating the last point. */
    static void toggleProbeFreeze(GraphNode n, EvalSnapshot snap, int encapId, boolean running) {
        if (!n.probeFrozen) {
            var reading = probeReading(n, snap, encapId, running);
            if (reading != null && (n.probeCount == 0 || Float.compare(lastSample(n), reading.value()) != 0)) {
                appendSample(n, reading.value());
            }
        }
        n.probeFrozen = !n.probeFrozen;
    }

    /** 正在拖拽的控制点所属节点 ID / node ID of control point being dragged */
    int draggingCtrlNode = -1;
    /** 正在拖拽的控制点索引 / index of control point being dragged */
    int draggingCtrlIdx = -1;
    String preDragCtrlStr = ""; // control point string before drag, for undo
    boolean ctrlPointsChanged = false; // true if any control point was modified since last sync
    long lastClickMs = 0; // 双击检测 / double-click detection
    /** 正在拖拽 x 标记线的节点 ID / node ID whose x marker is being dragged */
    int draggingXMarkerNode = -1;

    /** Encode control point arrays to a string (x0,y0;x1,y1;...), same format as GraphOp.setCtrlPoints.
     *  将控制点数组编码为字符串 (x0,y0;x1,y1;...)，与 GraphOp.setCtrlPoints 格式相同。
     *  @param cx 控制点 X 坐标数组 / control point X coordinates
     *  @param cy 控制点 Y 坐标数组 / control point Y coordinates
     *  @return 编码后的控制点字符串 / encoded control point string */
    static String encodeCtrlPoints(float[] cx, float[] cy) {
        var sb = new StringBuilder();
        for (int i = 0; i < cx.length; i++) {
            if (i > 0) sb.append(';');
            sb.append(cx[i]).append(',').append(cy[i]);
        }
        return sb.toString();
    }

    /** 6f 拆出：原 mouseClicked 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f）。
     *  6f extraction: a verbatim inline block of the former mouseClicked. */
    boolean tryDebugChartClick(double mx, double my, int btn, NodeGraph graph) {
    // DEBUG_SIGNAL_GEN 控制点交互（仅在无弹窗时）
    if (!ed.colorPicker.isVisible() && ed.popups.editingCommentColorNode == null) {
        if (btn == 0) {
            // 1. 控制点命中 → 开始拖拽
            int[] cpHit = hitControlPoint(mx, my);
            if (cpHit != null) {
                draggingCtrlNode = cpHit[0];
                draggingCtrlIdx = cpHit[1];
                // Save pre-drag control points for undo / 保存拖拽前控制点用于撤销
                GraphNode pcn = graph.findNode(cpHit[0]);
                if (pcn != null && pcn.curveX != null)
                    preDragCtrlStr = encodeCtrlPoints(pcn.curveX, pcn.curveY);
                ctrlPointsChanged = true;
                lastClickMs = 0;
                return true;
            }
            // 1.5. x 标记线命中（OUT_INPUT 模式）→ 开始拖拽
            int xmNode = hitXMarker(mx, my);
            if (xmNode >= 0) {
                draggingXMarkerNode = xmNode;
                lastClickMs = 0;
                return true;
            }
            // 2. 双击空白处添加控制点（仅在 XY 图区域内）
            long now = System.currentTimeMillis();
            boolean isDoubleClick = (now - lastClickMs < DOUBLE_CLICK_MS);
            lastClickMs = now;
            if (isDoubleClick) {
                GraphNode hover = ed.hits.hitNode(mx, my);
                if (hover != null && hover.isCurveNode()) {
                    // DEBUG 仅手动曲线模式加点；AMP/WSHAPE 恒可编辑。
                    // DEBUG adds points in manual mode only; AMP/WSHAPE are always editable.
                    boolean editable = hover.type != NodeType.DEBUG_SIGNAL_GEN
                        || (hover.params.length > 0
                            && (int) hover.params[0] == io.github.y15173334444.create_schematic_compute.graph.DebugSignals.SET_MANUAL);
                    if (editable) {
                        // 仅在 XY 图区域内添加控制点 / only add within chart area
                        if (isInChartArea(hover, mx, my)) {
                            addControlPoint(hover, mx, my);
                            return true;
                        }
                    }
                }
                // DEBUG_PROBE 双击切换冻结
                if (hover != null && hover.type == NodeType.DEBUG_PROBE) {
                    toggleProbeFreeze(hover, ed.host.getCachedEvalSnapshot(), ed.ownerNodeId(), ed.host.isRunning());
                    return true;
                }
            }
        }
        if (btn == 1) {
            int[] cpHit = hitControlPoint(mx, my);
            if (cpHit != null) {
                removeControlPoint(graph.findNode(cpHit[0]), cpHit[1]);
                return true;
            }
        }
    }
        return false;
    }

    /** 6f 后半拆出：原 mouseReleased 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f 后半）。
     *  6f second-half extraction: a verbatim inline block of the former mouseReleased. */
    void finishCtrlPointDrag(NodeGraph graph) {
        if (draggingCtrlNode >= 0 && ctrlPointsChanged) {
            GraphNode cn = graph.findNode(draggingCtrlNode);
            if (cn != null && cn.curveX != null && cn.curveY != null) {
                var cpOp = io.github.y15173334444.create_schematic_compute.graph.GraphOp.setCtrlPoints(
                    ed.host.getBlockPos(), ed.ownerNodeId(), cn.id, cn.curveX, cn.curveY, ed.host.getPlayerUUID());
                ed.sendOp(cpOp);
                if (!preDragCtrlStr.isEmpty()) {
                    ed.recordOp(cpOp, 0, 0, 0, preDragCtrlStr);
                    preDragCtrlStr = "";
                }
            }
        }
        draggingCtrlNode = -1;
        draggingCtrlIdx = -1;
        ctrlPointsChanged = false;
    }

    /** 6f 后半拆出：原 mouseReleased 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f 后半）。
     *  6f second-half extraction: a verbatim inline block of the former mouseReleased. */
    void finishXMarkerDrag(NodeGraph graph) {
        if (draggingXMarkerNode >= 0) {
            GraphNode xn = graph.findNode(draggingXMarkerNode);
            if (xn != null && xn.params.length > 4) {
                ed.sendOp(io.github.y15173334444.create_schematic_compute.graph.GraphOp.setParam(
                    ed.host.getBlockPos(), ed.ownerNodeId(), xn.id, 4, xn.params[4], ed.host.getPlayerUUID()));
            }
        }
        draggingXMarkerNode = -1;
    }

    /** 获取节点的 Y 轴映射参数。返回 {minV, scale, chartY, chartH}。
     *  Get Y-axis mapping params for a node. Returns {minV, scale, chartY, chartH}.
     *  Screen-Y → value: v = minV + (chartY + chartH - screenY) / scale */
    static float[] yScale(GraphNode n) {
        float bodyH = NodeRenderer.HH + NodeRenderer.PH * (n.functionalInputs() + n.outputs());
        int chartY = (int) bodyH, chartH = 80;
        // AMP/WSHAPE：固定值域（AMP 0..1；WSHAPE 0..2 允许过驱），无自动缩放。
        // AMP/WSHAPE: fixed ranges (AMP 0..1; WSHAPE 0..2 allows overdrive), no auto-scale.
        if (n.type == NodeType.AMP || n.type == NodeType.WSHAPE) {
            float yMax = n.type == NodeType.WSHAPE ? 2f : 1f;
            return new float[]{0f, chartH / yMax, chartY, chartH};
        }
        int setMode = n.params.length > 0 ? (int) n.params[0] : 0;
        float[] vr = io.github.y15173334444.create_schematic_compute.graph.DebugSignals.computeVisibleRange(
            setMode, n.curveX, n.curveY, n.formula, n.debugFormulaRpn);
        return new float[]{vr[0], chartH / vr[2], chartY, chartH};
    }

    /** 将屏幕 Y 坐标转为曲线值。 / Convert screen Y to curve value. */
    static float screenYToValue(float[] ys, float screenY) {
        return ys[0] + (ys[2] + ys[3] - screenY) / ys[1];
    }

    /** 将曲线值转为屏幕 Y 坐标。 / Convert curve value to screen Y. */
    static float valueToScreenY(float[] ys, float v) {
        return ys[2] + ys[3] - (v - ys[0]) * ys[1];
    }

    /** 检测鼠标是否命中控制点。返回 [nodeId, ctrlIdx] 或 null。 */
    int[] hitControlPoint(double mx, double my) {
        for (GraphNode n : ed.getGraph().nodes) {
            if (!n.isCurveNode() || n.curveX == null) continue;
            if (n.type == NodeType.DEBUG_SIGNAL_GEN) {
                // DEBUG 仅手动曲线模式可拖点 / DEBUG points are draggable in manual mode only
                int setMode = n.params.length > 0 ? (int) n.params[0] : 0;
                if (setMode != io.github.y15173334444.create_schematic_compute.graph.DebugSignals.SET_MANUAL) continue;
            }
            float sx = ed.c2sX(n.x), sy = ed.c2sY(n.y);
            int nodeW = NodeRenderer.WIDE_NW;
            float[] ys = yScale(n);
            int chartX = 2, chartW = nodeW - 4;
            for (int i = 0; i < n.curveX.length; i++) {
                float cpx = sx + (chartX + n.curveX[i] * chartW) * ed.zoom;
                float cpy = sy + valueToScreenY(ys, n.curveY[i]) * ed.zoom;
                if (Math.abs(mx - cpx) <= 5 * ed.zoom && Math.abs(my - cpy) <= 5 * ed.zoom) {
                    return new int[]{n.id, i};
                }
            }
        }
        return null;
    }

    /** 检测鼠标是否命中 x 标记线（仅 OUT_INPUT 模式可拖拽）。返回 nodeId 或 -1。 */
    int hitXMarker(double mx, double my) {
        for (GraphNode n : ed.getGraph().nodes) {
            if (n.type != NodeType.DEBUG_SIGNAL_GEN) continue;
            int outMode = n.params.length > 1 ? (int) n.params[1] : 0;
            if (outMode != io.github.y15173334444.create_schematic_compute.graph.DebugSignals.OUT_INPUT) continue;
            float sx = ed.c2sX(n.x), sy = ed.c2sY(n.y);
            int nodeW = NodeRenderer.WIDE_NW;
            float bodyH = NodeRenderer.HH + NodeRenderer.PH * (n.functionalInputs() + n.outputs());
            int chartX = 2, chartY = (int) bodyH, chartW = nodeW - 4, chartH = 80;
            float xPos = n.params.length > 4 ? n.params[4] : 0.5f;
            float mxLine = sx + (chartX + xPos * chartW) * ed.zoom;
            float myTop = sy + chartY * ed.zoom;
            float myBot = sy + (chartY + chartH) * ed.zoom;
            if (Math.abs(mx - mxLine) <= 5 * ed.zoom && my >= myTop && my <= myBot) {
                return n.id;
            }
        }
        return -1;
    }

    /** 拖拽时更新 x 标记的 x 值。 */
    void updateXMarkerX(GraphNode n, double mx) {
        float sx = ed.c2sX(n.x);
        int nodeW = NodeRenderer.WIDE_NW;
        int chartX = 2, chartW = nodeW - 4;
        float graphX = (float) ((mx - sx) / ed.zoom);
        float t = (graphX - chartX) / chartW;
        t = Math.max(0f, Math.min(1f, t));
        if (n.params.length > 4) n.params[4] = t;
    }

    /** 检测鼠标是否在节点 XY 图区域内。 */
    boolean isInChartArea(GraphNode n, double mx, double my) {
        float sx = ed.c2sX(n.x), sy = ed.c2sY(n.y);
        int nodeW = NodeRenderer.WIDE_NW;
        float bodyH = NodeRenderer.HH + NodeRenderer.PH * (n.functionalInputs() + n.outputs());
        int chartX = 2, chartY = (int) bodyH, chartW = nodeW - 4, chartH = 80;
        float cx = sx + chartX * ed.zoom;
        float cy = sy + chartY * ed.zoom;
        float cw = chartW * ed.zoom;
        float ch = chartH * ed.zoom;
        return mx >= cx && mx <= cx + cw && my >= cy && my <= cy + ch;
    }

    /** 拖拽时更新控制点 X 和 Y 值（X 被夹在相邻点之间，保证不跨越）。
     *  Update control point X and Y during drag (X clamped between neighbors to prevent crossing). */
    void updateControlPoint(GraphNode n, int idx, double mx, double my) {
        float sx = ed.c2sX(n.x), sy = ed.c2sY(n.y);
        float graphX = (float) ((mx - sx) / ed.zoom);
        float graphY = (float) ((my - sy) / ed.zoom);
        movePoint(n, idx, graphX, graphY, yScale(n));
    }

    // 普通画布和教程共用节点局部坐标，只改控制点，不触发同步。
    // Both canvases use node-local coordinates. Moving the point here never sends a graph operation.
    static void movePoint(GraphNode n, int idx, float graphX, float graphY, float[] ys) {
        int chartX = 2, chartW = NodeRenderer.WIDE_NW - 4;
        n.curveY[idx] = screenYToValue(ys, graphY);
        // Y: 钳制在可见范围内 / Y: clamp to visible range
        float minV = ys[0], maxV = ys[0] + ys[3] / ys[1];
        if (n.curveY[idx] < minV) n.curveY[idx] = minV;
        if (n.curveY[idx] > maxV) n.curveY[idx] = maxV;
        // 横坐标始终介于相邻点之间。 / Keep X between its neighbors.
        float t = (graphX - chartX) / chartW;
        float minX = (idx > 0) ? n.curveX[idx - 1] : 0f;
        float maxX = (idx < n.curveX.length - 1) ? n.curveX[idx + 1] : 1f;
        n.curveX[idx] = Math.max(minX, Math.min(maxX, t));
    }

    /** 在鼠标位置添加控制点（按 X 升序插入）。 */
    void addControlPoint(GraphNode n, double mx, double my) {
        float sx = ed.c2sX(n.x), sy = ed.c2sY(n.y);
        int nodeW = NodeRenderer.WIDE_NW;
        float[] ys = yScale(n);
        int chartX = 2, chartW = nodeW - 4;
        float graphX = (float) ((mx - sx) / ed.zoom);
        float graphY = (float) ((my - sy) / ed.zoom);
        float t = (graphX - chartX) / chartW;
        float v = screenYToValue(ys, graphY);
        // Y: 钳制在可见范围内 / Y: clamp to visible range
        float minV = ys[0], maxV = ys[0] + ys[3] / ys[1];
        if (v < minV) v = minV;
        if (v > maxV) v = maxV;
        t = Math.max(0f, Math.min(1f, t));
        int idx = 0;
        while (idx < n.curveX.length && n.curveX[idx] < t) idx++;
        var oldCtrlStr = encodeCtrlPoints(n.curveX, n.curveY);
        n.curveX = insertFloat(n.curveX, idx, t);
        n.curveY = insertFloat(n.curveY, idx, v);
        ctrlPointsChanged = true;
        var cpOp = io.github.y15173334444.create_schematic_compute.graph.GraphOp.setCtrlPoints(
            ed.host.getBlockPos(), ed.ownerNodeId(), n.id, n.curveX, n.curveY, ed.host.getPlayerUUID());
        ed.sendOp(cpOp); ed.recordOp(cpOp, 0, 0, 0, oldCtrlStr);
    }

    /** 删除指定控制点（保留至少 2 个）。 */
    void removeControlPoint(GraphNode n, int idx) {
        if (n == null || n.curveX == null || n.curveX.length <= 2) return;
        var oldCtrlStr = encodeCtrlPoints(n.curveX, n.curveY);
        n.curveX = removeFloat(n.curveX, idx);
        n.curveY = removeFloat(n.curveY, idx);
        ctrlPointsChanged = true;
        var cpOp = io.github.y15173334444.create_schematic_compute.graph.GraphOp.setCtrlPoints(
            ed.host.getBlockPos(), ed.ownerNodeId(), n.id, n.curveX, n.curveY, ed.host.getPlayerUUID());
        ed.sendOp(cpOp); ed.recordOp(cpOp, 0, 0, 0, oldCtrlStr);
    }

    /** 在浮点数组指定索引处插入值，返回新数组。 / Insert a float into an array at the given index, returns a new array. */
    static float[] insertFloat(float[] arr, int idx, float val) {
        float[] r = new float[arr.length + 1];
        System.arraycopy(arr, 0, r, 0, idx);
        r[idx] = val;
        System.arraycopy(arr, idx, r, idx + 1, arr.length - idx);
        return r;
    }

    /** 从浮点数组中删除指定索引处的值，返回新数组。 / Remove a float at the given index from the array, returns a new array. */
    static float[] removeFloat(float[] arr, int idx) {
        float[] r = new float[arr.length - 1];
        System.arraycopy(arr, 0, r, 0, idx);
        System.arraycopy(arr, idx + 1, r, idx, arr.length - idx - 1);
        return r;
    }

}
