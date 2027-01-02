package io.github.y15173334444.create_schematic_compute.client.editor;

/**
 * 教程拖拽的画布局部坐标折算（AR 面板的投影坐标方式）：
 * <ul>
 *   <li>按下：画布内按下以当次投影 {@link #anchor}；屏外按下 {@link #reset}——上一手势的残点
 *       不得泄漏进新手势。</li>
 *   <li>拖拽：转发<b>位置 = 当次投影</b>（绝对坐标随鼠标重对齐，接线点得到点得到）；增量 =
 *       相邻投影差，面板倾斜或缩放时跟手；首次或出界重入后增量归零——平移不跳动、偏移不积累。</li>
 *   <li>松手：取当次有效命中；出界松手取最后有效点（哨兵只留给「从未上过画布」），并复位。</li>
 * </ul>
 * Canvas-local coordinate folding for tutorial drags (AR panel projection space):
 * <ul>
 *   <li>Press: an on-canvas press anchors at its projection via {@link #anchor}; an off-canvas
 *       press runs {@link #reset} so the previous gesture's stale point can never leak in.</li>
 *   <li>Drag: the forwarded <b>position is the current projection</b> (absolute coordinates
 *       re-align to the mouse, so wire drops land on their pins); deltas are differences of
 *       consecutive projections, tracking a tilted or scaled panel, and zero once after the
 *       first event or a re-entry — pans never jump and offsets never accumulate.</li>
 *   <li>Release: the current valid hit, or the last valid point when off canvas (the sentinel
 *       only covers a pointer that never reached the canvas); the fold resets afterwards.</li>
 * </ul>
 */
public final class TutorialDragFold {
    /** 最后有效投影点（出界冻结与出界松手所在）。 / The last valid projection — the freeze and off-canvas release point. */
    private double lastX, lastY;
    private boolean hasLast;
    /** 下一个画布内事件的增量归零（首次 / 出界重入）。 / The next on-canvas event zeroes its delta (first event / re-entry). */
    private boolean needAnchor;

    /** 画布内按下：以当次投影锚定，增量从这里连续。 / An on-canvas press anchors at its projection; deltas run on from here. */
    public void anchor(double x, double y) {
        lastX = x;
        lastY = y;
        hasLast = true;
        needAnchor = false;
    }

    /** 屏外按下 / 取消：作废锚点，旧点不得泄漏给后续手势。 / Off-canvas press / cancellation: the old anchor is void and must not leak. */
    public void reset() {
        hasLast = false;
        needAnchor = true;
    }

    /** 拖拽折算 [x, y, dx, dy]；null = 从未上过画布（调用方不转发）。
     *  Fold a drag into [x, y, dx, dy]; null when the pointer never reached the canvas
     *  (the caller forwards nothing). */
    public double[] drag(boolean onCanvas, double x, double y) {
        if (!onCanvas) {
            // 出界冻结：零增量钉在最后有效点；重入增量归零。 / Off-canvas freeze: zero delta pinned
            // at the last valid point; the re-entry delta will be zeroed.
            needAnchor = true;
            return hasLast ? new double[] {lastX, lastY, 0, 0} : null;
        }
        double ddx = 0, ddy = 0;
        if (!needAnchor && hasLast) {
            ddx = x - lastX;
            ddy = y - lastY;
        }
        needAnchor = false;
        lastX = x;
        lastY = y;
        hasLast = true;
        // 位置 = 当次投影：绝对坐标重对齐鼠标，不积累偏移。 / Position = the current projection:
        // absolute coordinates re-align to the mouse — offsets never accumulate.
        return new double[] {x, y, ddx, ddy};
    }

    /** 松手点 [x, y]：当次有效命中；出界 = 最后有效点；null = 从未上过画布（调用方按既有哨兵
     *  语义处理：不可能有进行中手势）。松手即复位。 / Release point [x, y]: the current valid
     *  hit, or the last valid point when off canvas; null when the pointer never reached the
     *  canvas (the caller keeps the established sentinel semantics). The fold resets after use. */
    public double[] release(boolean onCanvas, double x, double y) {
        double[] point = onCanvas ? new double[] {x, y} : hasLast ? new double[] {lastX, lastY} : null;
        reset();
        return point;
    }
}
