package io.github.y15173334444.create_schematic_compute.client.editor;

/**
 * 教程拖拽的画布局部坐标折算（AR 面板的投影坐标方式）：增量 = 相邻投影差，面板倾斜或
 * 缩放时跟手；出界冻结在最后转发点（零增量），重入零增量重锚——不跳变；松手落在最后
 * 转发点，绝不把哨兵当编辑坐标。普通编辑器走恒等折算（见 {@code AbstractGraphScreen}）。
 * Canvas-local coordinate folding for tutorial drags (AR panel projection space): deltas are
 * differences of consecutive projections, so a tilted or scaled panel tracks. Off-panel freezes
 * at the last forwarded point (zero delta) and re-entry re-anchors with zero delta — no jump.
 * Releases land on the last forwarded point; the sentinel is never an edit coordinate. The
 * normal editor uses identity folding (see {@code AbstractGraphScreen}).
 */
public final class TutorialDragFold {
    /** 最近一次投影点（增量的比较基准）。 / Latest projection — the delta baseline. */
    private double projX, projY;
    /** 最近一次转发点（画面与松手所在）。 / Latest forwarded point — where the visuals and the release live. */
    private double fwdX, fwdY;
    private boolean hasPoint, frozen;

    /** 手势起点（画布内按下）：投影与转发同点。 / Gesture start (a press on canvas): projection and forward coincide. */
    public void anchor(double x, double y) {
        projX = fwdX = x;
        projY = fwdY = y;
        hasPoint = true;
        frozen = false;
    }

    public void reset() {
        hasPoint = false;
        frozen = false;
    }

    /** 拖拽折算 [x, y, dx, dy]；null = 从未上过画布（调用方不转发）。
     *  Fold a drag into [x, y, dx, dy]; null when the pointer never reached the canvas
     *  (the caller forwards nothing). */
    public double[] drag(boolean onCanvas, double x, double y, double dx, double dy) {
        if (!onCanvas) {
            // 出界冻结：零增量钉在最后转发点。 / Off-panel freeze: zero delta pinned at the last forwarded point.
            frozen = true;
            return hasPoint ? new double[] {fwdX, fwdY, 0, 0} : null;
        }
        double ddx = 0, ddy = 0;
        // 出界间隙后的首个回画布事件只重锚（零增量），不让出界段位移跳进画面。
        // The first event back on canvas re-anchors with zero delta — the off-panel excursion never jumps in.
        if (!frozen && hasPoint) {
            ddx = x - projX;
            ddy = y - projY;
        }
        frozen = false;
        projX = x;
        projY = y;
        fwdX += ddx;
        fwdY += ddy;
        hasPoint = true;
        return new double[] {fwdX, fwdY, ddx, ddy};
    }

    /** 松手点 [x, y]；null = 从未上过画布（调用方按既有哨兵语义处理：不可能有进行中手势）。
     *  Release point [x, y]; null when the pointer never reached the canvas (the caller keeps
     *  the established sentinel semantics: no gesture can be in flight). */
    public double[] release() {
        return hasPoint ? new double[] {fwdX, fwdY} : null;
    }
}
