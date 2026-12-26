package io.github.y15173334444.create_schematic_compute.client.renderer;

/**
 * AR 图面板位姿平滑器（纯数学，可无头测试）：服务端权威位姿到达后，显示位按
 * smoothstep 逼近目标。每帧推进 {@value #STEP}（与远端 op 的 {@code advanceRemoteMoveLerp}
 * 同节奏，约 8–9 帧 ≈ 140ms@60fps 收敛）；收敛时长必须大于 100ms 的同步间隔，否则每个窗口内
 * 先滑完再驻停，看起来是一格一格的。目标变化时从**当前显示位**起新段，接续无跳变。
 * Pose smoother for the AR graph panel (pure; headless-testable): once the
 * server-authoritative pose arrives, the displayed pose approaches the target by
 * smoothstep. Each frame advances {@value #STEP} (the cadence of the remote-op
 * {@code advanceRemoteMoveLerp}; 8–9 frames ≈ 140 ms at 60 fps). The glide must outlast the
 * 100 ms sync interval, or it finishes inside each window and holds — which reads as
 * stepping. A changed target restarts the segment from the <b>currently displayed</b>
 * position, continuing without a jump.
 */
public final class ArPanelSmoother {

    /** 每帧推进量 / per-frame advance. */
    public static final float STEP = 0.12f;

    private double fromX, fromY, fromZ;
    private double tgtX, tgtY, tgtZ;
    private double curX, curY, curZ;
    private float t = 1f;
    private boolean active;

    /**
     * 设定新目标：从当前显示位起新段。
     * Set a new target: start a fresh segment from the currently displayed position.
     *
     * @param cx,cy,cz 当前显示位 / the currently displayed position
     * @param tx,ty,tz 目标位（服务端权威）/ the target (server-authoritative)
     */
    public void retarget(double cx, double cy, double cz, double tx, double ty, double tz) {
        curX = cx; curY = cy; curZ = cz;
        fromX = cx; fromY = cy; fromZ = cz;
        tgtX = tx; tgtY = ty; tgtZ = tz;
        t = 0f;
        active = true;
    }

    /**
     * 推进一步。
     * Advance one frame.
     *
     * @return true = 显示位有变化 / the displayed position changed
     */
    public boolean advance() {
        if (!active) return false;
        float nt = Math.min(1f, t + STEP);
        if (nt == t) return false;
        t = nt;
        float s = t * t * (3f - 2f * t);
        curX = fromX + (tgtX - fromX) * s;
        curY = fromY + (tgtY - fromY) * s;
        curZ = fromZ + (tgtZ - fromZ) * s;
        if (t >= 1f) active = false;
        return true;
    }

    /** 是否仍在逼近目标 / still approaching the target. */
    public boolean active() { return active; }

    /** 清掉进行中的逼近（本地拖动预测接管时）/ drop the glide (the local drag prediction takes over). */
    public void clear() {
        active = false;
        t = 1f;
    }

    public double curX() { return curX; }
    public double curY() { return curY; }
    public double curZ() { return curZ; }
}
