package io.github.y15173334444.create_schematic_compute.client;

import org.joml.Vector3d;
import org.joml.Vector3f;

import java.util.function.DoublePredicate;

/**
 * AR 图面板的头栏拖动控制器（纯数学，可无头测试）。
 * Drag controller for the AR panel's header handle (pure; headless-testable).
 *
 * <p>按下时<b>冻结</b>相机前向作为拖动平面法线，记下抓取偏移（面板中心 − 抓取点），此后面板
 * 中心始终 = 指针射线与该平面的交点 + 抓取偏移——抓点在面板上的位置不滑。平面取在<b>抓取点</b>的
 * 法向深度上（不是面板中心的深度）：斜视时抓点与中心深度不同，取中心深度会让首帧就跳。拖动中
 * 滚轮改「深度」（眼到平面的法向距离，上滚拉近），平面沿法线前后推拉。</p>
 * <p>On press the camera's forward vector is <b>frozen</b> as the drag plane's normal and the
 * grab offset (panel centre − grab point) is recorded; from then on the panel centre is always
 * the pointer ray's intersection with that plane plus the grab offset — the grab point never
 * slides across the panel. The plane sits at the <b>grab point's</b> normal depth (not the
 * centre's): viewed obliquely the two differ, and using the centre's makes the first frame
 * jump. The wheel during a drag changes the <b>depth</b> (the eye-to-plane distance along the
 * normal; scroll up pulls closer), pushing the plane along its normal.</p>
 */
public final class ArPanelDrag {

    /** 深度范围（方块）/ depth range in blocks. */
    public static final double MIN_DEPTH = 1.0;
    public static final double MAX_DEPTH = 16.0;
    /** 滚轮一格的深度变化（方块）/ depth change per scroll notch in blocks. */
    public static final double WHEEL_STEP = 0.5;
    /** 流包节流间隔：与拖动临场流同款 100ms / stream pacing: the drag stream's 100 ms. */
    public static final long STREAM_INTERVAL_MS = 100;
    /** 所有权续租间隔：按住不动也低频报一次当前目标（服务端所有权 1.5s 失效）。
     *  Lease renewal: report the current target at a low rate even when held still (the
     *  server-side claim expires after 1.5 s). */
    public static final long LEASE_RENEW_MS = 500;

    private final Vector3f normal = new Vector3f();
    private final Vector3d grabOffset = new Vector3d();
    private double depth;
    private boolean active;
    private double x, y, z;
    private long lastPacketMs;
    private boolean streamed;

    /** 是否拖动中 / whether a drag is in progress. */
    public boolean active() { return active; }

    /** 当前深度（方块）/ current depth in blocks. */
    public double depth() { return depth; }

    /** 当前目标位（本地预测位）/ the current target (the local prediction). */
    public double x() { return x; }
    public double y() { return y; }
    public double z() { return z; }

    /** 抓点到中心的距离，用于限制拖动时的射线长度。 / Grab-to-centre distance bounds drag rays. */
    double grabRadius() { return grabOffset.length(); }

    /**
     * 按下抓取。抓点在眼后（法向深度 ≤ 0）时不成立，返回 false。
     * Grab on press. Fails (false) when the grab point is behind the eye (depth ≤ 0).
     *
     * @param eye         相机眼位 / the camera eye
     * @param camLook     相机视线（单位）/ the unit camera look vector
     * @param panelCenter 面板中心 / the panel centre
     * @param hitWorld    抓取点（世界坐标）/ the grab point in world space
     * @param nowMs       当前时刻（续租计时起点）/ now (the lease timer's origin)
     */
    public boolean begin(Vector3f eye, Vector3f camLook, Vector3f panelCenter, Vector3f hitWorld, long nowMs) {
        return begin(new Vector3d(eye), camLook, new Vector3d(panelCenter), new Vector3d(hitWorld), nowMs);
    }

    /** 世界坐标保持双精度，远离原点时仍能保留抓取偏移。
     *  Double-precision world positions preserve the grab offset far from spawn. */
    boolean begin(Vector3d eye, Vector3f camLook, Vector3d panelCenter, Vector3d hitWorld, long nowMs) {
        normal.set(camLook);
        if (normal.lengthSquared() < 1e-12f) return false;
        normal.normalize();
        double d = (hitWorld.x - eye.x) * normal.x
                 + (hitWorld.y - eye.y) * normal.y
                 + (hitWorld.z - eye.z) * normal.z;
        if (!(d > 0) || !Double.isFinite(d)) return false;
        depth = d;
        grabOffset.set(panelCenter).sub(hitWorld);
        x = panelCenter.x;
        y = panelCenter.y;
        z = panelCenter.z;
        active = true;
        lastPacketMs = nowMs;
        streamed = false;
        return true;
    }

    /**
     * 拖动：指针射线 ∩ 冻结平面（过 eye + normal·depth）+ 抓取偏移。射线平行于平面或朝后时不动。
     * Drag: pointer ray ∩ the frozen plane (through eye + normal·depth), plus the grab offset.
     * No movement when the ray is parallel to the plane or faces away.
     *
     * @param eye 相机眼位（每帧重取：随乘具/重力移动时深度仍相对眼位）/ the camera eye (re-read
     *            each event so the depth stays eye-relative when riding or falling)
     * @param dir 单位指针射线 / the unit pointer ray
     */
    public void update(Vector3f eye, Vector3f dir) {
        update(new Vector3d(eye), dir, 0, t -> true);
    }

    /**
     * 先检查新抓点的可见性，再一起提交深度和目标。遮挡时保持上次的合法位置，
     * 续租或松手不会带上被挡住的落点。检查射线上的抓点而非中心，露出的头栏仍可拖。
     * Check visibility at the proposed grab point before committing depth and position together.
     * A blocked move leaves renewals and release at the last accepted target. Even a partly
     * exposed header is draggable because the grab point, not the centre, is tested.
     */
    boolean update(Vector3d eye, Vector3f dir, double scroll, DoublePredicate visibleAt) {
        if (!active) return false;
        float denom = dir.dot(normal);
        if (!(denom > 1e-6f)) return false;
        double nextDepth = wheelDepth(scroll);
        double t = nextDepth / denom;
        if (!(t > 0) || !Double.isFinite(t) || !visibleAt.test(t)) return false;
        depth = nextDepth;
        x = eye.x + dir.x * t + grabOffset.x;
        y = eye.y + dir.y * t + grabOffset.y;
        z = eye.z + dir.z * t + grabOffset.z;
        return true;
    }

    /**
     * 拖动中滚轮：调深度（每格 WHEEL_STEP，上滚拉近）。调用方随后用当前指针射线再
     * {@link #update} 一次，把落点挪到新深度的平面上。
     * Wheel during a drag: change the depth (WHEEL_STEP per notch, scroll up = closer). The
     * caller then runs {@link #update} once more with the current pointer ray to re-seat the
     * target on the new plane.
     *
     * @param sy 滚轮增量（上为正）/ the scroll delta (positive = up)
     */
    public void wheel(double sy) {
        if (active) depth = wheelDepth(sy);
    }

    private double wheelDepth(double sy) {
        if (sy == 0 || !Double.isFinite(sy)) return depth;
        double d = depth - sy * WHEEL_STEP;
        return Math.max(MIN_DEPTH, Math.min(MAX_DEPTH, d));
    }

    /**
     * 流包节流：首包立即发，其后满 {@value #STREAM_INTERVAL_MS} 才发。最终落点不经此处（松手必发）。
     * Stream pacing: the first packet goes at once, later ones once
     * {@value #STREAM_INTERVAL_MS} has elapsed. The final target never comes through here
     * (release always sends).
     *
     * @return true = 本次应发流包 / send a stream packet now
     */
    public boolean pollStream(long nowMs) {
        if (!active) return false;
        if (streamed && nowMs - lastPacketMs < STREAM_INTERVAL_MS) return false;
        lastPacketMs = nowMs;
        streamed = true;
        return true;
    }

    /**
     * 续租：距最近一包满 {@value #LEASE_RENEW_MS} 时为真（发一包当前目标即可续租）。
     * Lease renewal: true once {@value #LEASE_RENEW_MS} has passed since the last packet
     * (sending the current target renews the claim).
     */
    public boolean leaseDue(long nowMs) {
        if (!active || nowMs - lastPacketMs < LEASE_RENEW_MS) return false;
        lastPacketMs = nowMs;
        return true;
    }

    /** 结束拖动 / end the drag. */
    public void end() { active = false; }
}
