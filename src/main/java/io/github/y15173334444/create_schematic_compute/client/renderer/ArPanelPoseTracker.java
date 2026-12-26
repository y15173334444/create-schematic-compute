package io.github.y15173334444.create_schematic_compute.client.renderer;

import io.github.y15173334444.create_schematic_compute.compat.ArPanelSableMath;
import io.github.y15173334444.create_schematic_compute.compat.ArPanelSableMath.WorldPose;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;

/**
 * AR 图面板的显示位姿跟踪器（纯数学，可无头测试）：预测位姿、Sable 逻辑位姿插值与原版实体位置分开。
 * Display-pose tracker for the AR panel (pure; headless-testable): local prediction, Sable
 * interpolated logical-pose tracking and the vanilla entity position stay separate.
 *
 * <p>原版实体位置只由服务端同步改写（相对位移包以客户端当前实体位置为基准叠加，任何本地改写
 * 都会累积错位），这里绝不 {@code setPos}。显示位（位置 + 含滚转朝向四元数）有三路来源：</p>
 * <ol>
 *   <li><b>离散权威同步</b>（世界锚定面板 / 结构暂不可用时的原版 {@code lerpTo} 与
 *       {@code ArPanelPoseSyncPacket}）：保留批 2 的 {@link ArPanelSmoother#STEP} smoothstep
 *       平滑（位置线性 + 朝向最短弧 nlerp）；</li>
 *   <li><b>Sable 逻辑位姿帧间插值直出</b>（{@link #followSubLevel}）：调用方已按 {@code partialTick}
 *       完成 {@code sub.lastPose() → sub.logicalPose()} 的线性 + {@code slerp} 插值，本类直接
 *       输出该结果，<b>不做二次低通滤波</b>（消除 20/60/240fps 相对船体的帧率相关漂移）；</li>
 *   <li><b>本地拖动预测</b>（{@link #predict}）：优先显示抓取位姿，放置后等服务端确认。
 *       超时或取消时由 {@link #endPrediction} 平滑回到权威位姿。</li>
 * </ol>
 * <p>The vanilla entity position is changed only by server sync — this class never {@code setPos}s.
 * Displayed pose has three sources: discrete server sync (batch-2 smoothstep for world-anchored
 * panels), direct Sable {@code lastPose → logicalPose} frame interpolation (zero secondary
 * low-pass filtering so panels stay locked to the hull at any FPS), and local drag prediction
 * (takes precedence until placement is confirmed, cancelled or times out).</p>
 */
public final class ArPanelPoseTracker {

    // 允许最终同步晚于拖动流到达。拒绝或限流可能没有回包，等待必须有界。
    // Let the final pose catch up with the drag stream. Refused or throttled requests may go unanswered.
    static final long PLACEMENT_WAIT_NS = 500_000_000L;

    private final ArPanelSmoother smoother = new ArPanelSmoother();
    private final Quaternionf smoothFromQ = new Quaternionf();
    private final Quaternionf smoothTgtQ = new Quaternionf();
    private final Quaternionf smoothCurQ = new Quaternionf();
    private final Quaternionf predQ = new Quaternionf();
    private final Quaternionf followQ = new Quaternionf();

    private boolean predicting;
    private boolean awaitingPlacement;
    private long placementStartNs;
    private boolean predOrientExplicit;
    private double px, py, pz;

    private boolean followingSubLevel;
    private double fx, fy, fz;

    private boolean smoothOrientActive;
    private float smoothProgress = 1f;

    private double snapX, snapY, snapZ;
    private boolean hasSnap;
    private final Quaternionf snapQ = new Quaternionf();
    private double lastPosX = Double.NaN, lastPosY = Double.NaN, lastPosZ = Double.NaN;
    private Quaternionf lastPosQ;

    /**
     * 权威位置到达（批 2 原接口：原版实体位置已更新到 ax, ay, az）。
     * Authoritative position arrived (batch-2 API: entity pos moved to ax, ay, az).
     */
    public void onAuthority(double prevDisplayX, double prevDisplayY, double prevDisplayZ,
                            double ax, double ay, double az) {
        if (predicting || followingSubLevel) return;
        // 原版相对位置有 1/4096 格量化。落位确认后若仍收到旧坐标，暂存平滑目标直到追上或超时。
        // Relative positions use 1/4096 block units. Defer a lagging vanilla target until catch-up or timeout.
        double unit = 1.0 / 4096;
        hasSnap = hasSnap && awaitingPlacement
            && (Math.abs(ax - snapX) > unit || Math.abs(ay - snapY) > unit || Math.abs(az - snapZ) > unit);
        if (!smoother.active()) {
            smoothOrientActive = false;
        }
        smoother.retarget(prevDisplayX, prevDisplayY, prevDisplayZ, ax, ay, az);
    }

    /** 原地旋转可仅收到 WORLD_ORIENT，保留已确认的位置。 / An in-place turn can sync only WORLD_ORIENT. */
    public void onAuthorityOrientation(Quaternionf orient) {
        if (!hasSnap) return;
        snapQ.set(orient);
        lastPosQ.set(orient);
    }

    /**
     * 权威完整位姿到达（含滚转朝向四元数；服务端同步包）。
     * Authoritative full pose arrived (roll quaternion included; server sync packet).
     *
     * @param curFallback 当前回落朝向（用于首次进入平滑时无跳变）/ fallback orientation before this packet
     * @param snap        true = 立即落位（首次追踪 / 远距重召唤）；false = 平滑逼近
     *                    / true = snap at once; false = glide
     */
    public void onAuthorityPose(double ax, double ay, double az, Quaternionf orient,
                                Quaternionf curFallback, boolean snap) {
        Quaternionf q = ArPanelSableMath.isFiniteUnitQuaternion(orient)
            ? ArPanelSableMath.canonicalize(orient) : new Quaternionf(curFallback);
        // 首次 MOVE 解锚也会发完整包。只有最终位置和朝向都吻合才交接，原版位置可能还没跟上。
        // The first MOVE also sends a detach pose. Match both position and rotation and hold until vanilla catches up.
        boolean placed = awaitingPlacement && ax == px && ay == py && az == pz
            && (!predOrientExplicit || Math.abs(predQ.dot(q)) >= 0.999999f);
        if (snap || placed) {
            if (snap) awaitingPlacement = false;
            predicting = false;
            followingSubLevel = false;
            smoother.clear();
            smoothOrientActive = false;
            smoothProgress = 1f;
            snapX = ax; snapY = ay; snapZ = az;
            hasSnap = true;
            snapQ.set(q);
            lastPosX = ax; lastPosY = ay; lastPosZ = az;
            lastPosQ = new Quaternionf(q);
            return;
        }
        if (predicting || followingSubLevel) return;
        awaitingPlacement = false;
        hasSnap = false;
        boolean wasActive = smoother.active();
        double cx = wasActive ? smoother.curX() : (Double.isNaN(lastPosX) ? ax : lastPosX);
        double cy = wasActive ? smoother.curY() : (Double.isNaN(lastPosY) ? ay : lastPosY);
        double cz = wasActive ? smoother.curZ() : (Double.isNaN(lastPosZ) ? az : lastPosZ);
        Quaternionf cq = (wasActive && smoothOrientActive)
            ? smoothCurQ
            : (lastPosQ != null ? lastPosQ : (ArPanelSableMath.isFiniteUnitQuaternion(curFallback) ? curFallback : q));
        smoother.retarget(cx, cy, cz, ax, ay, az);
        smoothFromQ.set(cq);
        smoothTgtQ.set(q);
        smoothCurQ.set(cq);
        smoothOrientActive = true;
        smoothProgress = 0f;
    }

    /**
     * Sable 逻辑位姿帧间插值直出：直接记录本帧按 {@code partialTick} 插值得到的目标位姿，
     * 不做二次低通平滑；本地拖动预测期间被压制。
     * Direct Sable frame-interpolated logical pose: outputs the caller's already-interpolated
     * {@code lastPose → logicalPose} target directly with zero secondary low-pass filtering;
     * suppressed during local drag prediction.
     */
    public void followSubLevel(WorldPose interpolatedTarget) {
        if (interpolatedTarget == null || !interpolatedTarget.isValid()) {
            followingSubLevel = false;
            return;
        }
        if (!predicting) awaitingPlacement = false;
        hasSnap = false;
        if (!followingSubLevel) {
            smoother.clear();
            smoothOrientActive = false;
            followingSubLevel = true;
        }
        fx = interpolatedTarget.x();
        fy = interpolatedTarget.y();
        fz = interpolatedTarget.z();
        followQ.set(ArPanelSableMath.canonicalize(interpolatedTarget.orientation()));
    }

    /** 退出 Sable 逻辑位姿跟随（世界锚定 / 结构暂不可用）/ leave Sable logical-pose follow. */
    public void clearSubLevelFollow() {
        followingSubLevel = false;
    }

    /** 是否正按 Sable 逻辑位姿跟随 / whether currently driven by Sable logicalPose. */
    public boolean followingSubLevel() { return followingSubLevel; }

    /**
     * 本地拖动预测（无显式朝向）：直写显示位置，并保留按下时当前朝向（{@code orientation(fallback)}
     * 继续读当前显示朝向，绝不跳回单位朝向）。
     * Local drag prediction (position only): writes display position directly while preserving
     * the panel's current orientation (never snaps back to identity).
     */
    public void predict(double x, double y, double z) {
        predict(x, y, z, null);
    }

    /**
     * 本地拖动预测（位置 + 可选显式朝向）：直写显示位，压制 Sable 跟随；{@code orient} 为 null 时
     * 保留当前朝向。
     * Local drag prediction (position + optional orientation): writes display directly, suppresses
     * follow, and preserves current orientation when {@code orient} is null.
     */
    public void predict(double x, double y, double z, @Nullable Quaternionf orient) {
        predicting = true;
        awaitingPlacement = false;
        hasSnap = false;
        smoother.clear();
        smoothOrientActive = false;
        px = x;
        py = y;
        pz = z;
        if (ArPanelSableMath.isFiniteUnitQuaternion(orient)) {
            predQ.set(ArPanelSableMath.canonicalize(orient));
            predOrientExplicit = true;
        } else {
            predOrientExplicit = false;
        }
    }

    /** 放置后短暂保留预测位姿，计时归实体所有，关屏不影响。 / The entity owns this wait even after closing the screen. */
    public void awaitPlacement(long nowNs) {
        if (!predicting || awaitingPlacement) return;
        awaitingPlacement = true;
        placementStartNs = nowNs;
    }

    public boolean awaitingPlacement() { return awaitingPlacement; }

    /** 等待确认或新局部锚点。超时仅回退尚未确认的预测。
     *  Wait for confirmation or fresh local anchor data. Only an unconfirmed prediction rolls back on timeout. */
    public boolean holdPlacement(long nowNs, double ax, double ay, double az, @Nullable Quaternionf orient) {
        if (!awaitingPlacement) return false;
        if (nowNs - placementStartNs < PLACEMENT_WAIT_NS) return true;
        awaitingPlacement = false;
        // 超时后允许较新的原版位置接手。 / Release any deferred vanilla movement after the grace period.
        if (smoother.active()) hasSnap = false;
        endPrediction(ax, ay, az, orient);
        return false;
    }

    /**
     * 结束预测：显示位从预测位滑向最新权威位（批 2 原接口）。
     * End the prediction: the display glides from the prediction to the latest authority.
     */
    public void endPrediction(double ax, double ay, double az) {
        endPrediction(ax, ay, az, null);
    }

    /**
     * 结束预测：世界锚定态从预测位滑回最新权威位；Sable 跟随态从预测位滑向当前插值目标
     * （或由服务端释放重判后的同步包接管）。
     * End the prediction: world-anchored panels glide back to authority; Sable-following panels
     * glide from the prediction toward the current interpolated follow pose.
     */
    public void endPrediction(double ax, double ay, double az, @Nullable Quaternionf authorityOrient) {
        if (!predicting) return;
        predicting = false;
        awaitingPlacement = false;
        hasSnap = false;
        Quaternionf fromQ = predOrientExplicit ? predQ : (lastPosQ != null ? lastPosQ : followQ);
        double tx = followingSubLevel ? fx : ax;
        double ty = followingSubLevel ? fy : ay;
        double tz = followingSubLevel ? fz : az;
        Quaternionf tgtQ = followingSubLevel
            ? followQ
            : (ArPanelSableMath.isFiniteUnitQuaternion(authorityOrient)
                ? ArPanelSableMath.canonicalize(authorityOrient) : new Quaternionf(fromQ));
        smoother.retarget(px, py, pz, tx, ty, tz);
        smoothFromQ.set(fromQ);
        smoothTgtQ.set(tgtQ);
        smoothCurQ.set(fromQ);
        smoothOrientActive = true;
        smoothProgress = 0f;
    }

    public boolean predicting() { return predicting; }

    /**
     * 每帧推进一次平滑：Sable 跟随态直接输出插值目标（零二次低通）；世界锚定与预测回落走
     * 批 2 smoothstep 平滑；拖动预测期间保持不动。
     * Advance once per frame: Sable follow outputs the interpolated target directly (no secondary
     * low-pass filter); world-anchored and post-prediction glides run batch-2 smoothstep.
     */
    public void advance() {
        // 等下一次位置同步，避免重召唤后闪回旧位。 / Hold the snap until a new pose replaces it.
        if (predicting || hasSnap) return;
        if (followingSubLevel) {
            // 若刚结束预测还在回弹段，跑完回弹后直接紧贴插值目标；否则直接输出本帧插值位姿（零二次低通）
            // Finish any post-prediction release glide, then output the interpolated pose directly.
            if (smoother.active()) {
                advanceDiscreteGlide();
                return;
            }
            lastPosX = fx;
            lastPosY = fy;
            lastPosZ = fz;
            lastPosQ = new Quaternionf(followQ);
            smoothCurQ.set(followQ);
            smoothOrientActive = false;
            smoothProgress = 1f;
            return;
        }
        if (smoother.active()) {
            advanceDiscreteGlide();
        } else {
            lastPosX = Double.NaN;
            lastPosY = Double.NaN;
            lastPosZ = Double.NaN;
            smoothOrientActive = false;
        }
    }

    private void advanceDiscreteGlide() {
        smoother.advance();
        if (smoothOrientActive) {
            float t = smoother.active() ? Math.min(1f, smoothProgress + ArPanelSmoother.STEP) : 1f;
            float s = t * t * (3f - 2f * t);
            smoothProgress = smoother.active() ? t : 1f;
            ArPanelSableMath.nlerpShortestArc(smoothFromQ, smoothTgtQ, s, smoothCurQ);
            lastPosQ = ArPanelSableMath.canonicalize(smoothCurQ);
            if (!smoother.active()) {
                smoothOrientActive = false;
            }
        }
        lastPosX = smoother.curX();
        lastPosY = smoother.curY();
        lastPosZ = smoother.curZ();
    }

    /** 显示位 X（authorityX = 实体当前权威位置）/ displayed X (authorityX = entity's current position). */
    public double x(double authorityX) {
        if (hasSnap) return snapX;
        if (predicting) return px;
        if (smoother.active()) return smoother.curX();
        if (followingSubLevel) return fx;
        return authorityX;
    }

    public double y(double authorityY) {
        if (hasSnap) return snapY;
        if (predicting) return py;
        if (smoother.active()) return smoother.curY();
        if (followingSubLevel) return fy;
        return authorityY;
    }

    public double z(double authorityZ) {
        if (hasSnap) return snapZ;
        if (predicting) return pz;
        if (smoother.active()) return smoother.curZ();
        if (followingSubLevel) return fz;
        return authorityZ;
    }

    /**
     * 显示朝向四元数（含滚转；拖动预测未显式覆盖朝向时返回 {@code fallback}，绝不跳回单位朝向）。
     * Displayed orientation quaternion (roll included; preserves {@code fallback} when a drag
     * prediction has no explicit orientation override).
     */
    public Quaternionf orientation(Quaternionf fallback) {
        Quaternionf base = ArPanelSableMath.isFiniteUnitQuaternion(fallback)
            ? ArPanelSableMath.canonicalize(fallback) : new Quaternionf();
        if (hasSnap) return new Quaternionf(snapQ);
        if (predicting) return predOrientExplicit ? new Quaternionf(predQ) : base;
        if (smoother.active() && smoothOrientActive) return new Quaternionf(smoothCurQ);
        if (followingSubLevel) return new Quaternionf(followQ);
        return base;
    }
}
