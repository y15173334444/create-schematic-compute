package io.github.y15173334444.create_schematic_compute.client.renderer;

/**
 * AR 图面板的显示位姿跟踪器（纯数学，可无头测试）：预测位姿与原版实体位置分开。
 * Display-pose tracker for the AR panel (pure; headless-testable): the prediction is kept
 * apart from the vanilla entity position.
 *
 * <p>原版实体位置只由服务端同步改写（相对位移包以客户端当前实体位置为基准叠加，任何本地改写
 * 都会累积错位），这里绝不 {@code setPos}。显示位是另一份状态：权威位到达时从当前显示位平滑
 * 滑过去；本地拖动预测期间显示位直写、权威位照常落进实体位置；预测结束（松手 / 被拒）后显示位
 * 从预测位滑回最新权威位。渲染与点击命中共读显示位。</p>
 * <p>The vanilla entity position is changed only by server sync (relative move packets stack
 * onto the client's current entity position, so any local write accumulates a permanent offset)
 * — this class never {@code setPos}s. The displayed pose is separate state: when an
 * authoritative position arrives the display glides to it from where it is; during a local drag
 * prediction the display is written directly while authoritative positions keep landing on the
 * entity; when the prediction ends (release / refused) the display glides from the prediction
 * back to the latest authoritative position. Rendering and click hit-testing read the display.</p>
 */
public final class ArPanelPoseTracker {

    private final ArPanelSmoother smoother = new ArPanelSmoother();
    private boolean predicting;
    private double px, py, pz;

    /**
     * 权威位到达（实体位置已更新到 ax, ay, az）。
     * An authoritative position arrived (the entity position already moved to ax, ay, az).
     *
     * @param prevDisplayX,Y,Z 到达前的显示位 / the display position just before it arrived
     * @param ax,ay,az         最新权威位 / the latest authoritative position
     */
    public void onAuthority(double prevDisplayX, double prevDisplayY, double prevDisplayZ,
                            double ax, double ay, double az) {
        if (predicting) return; // 预测期间只记权威位（实体位置本身）/ during prediction the entity pos is the record
        smoother.retarget(prevDisplayX, prevDisplayY, prevDisplayZ, ax, ay, az);
    }

    /** 本地拖动预测：显示位直写。 / Local drag prediction: the display is written directly. */
    public void predict(double x, double y, double z) {
        predicting = true;
        px = x;
        py = y;
        pz = z;
    }

    /**
     * 结束预测：显示位从预测位滑向最新权威位。
     * End the prediction: the display glides from the prediction to the latest authority.
     */
    public void endPrediction(double ax, double ay, double az) {
        if (!predicting) return;
        predicting = false;
        smoother.retarget(px, py, pz, ax, ay, az);
    }

    public boolean predicting() { return predicting; }

    /** 每帧推进一次平滑。 / Advance the glide once per frame. */
    public void advance() { smoother.advance(); }

    /** 显示位 X（authorityX = 实体当前权威位置）/ displayed X (authorityX = the entity's current position). */
    public double x(double authorityX) { return predicting ? px : smoother.active() ? smoother.curX() : authorityX; }

    public double y(double authorityY) { return predicting ? py : smoother.active() ? smoother.curY() : authorityY; }

    public double z(double authorityZ) { return predicting ? pz : smoother.active() ? smoother.curZ() : authorityZ; }
}
