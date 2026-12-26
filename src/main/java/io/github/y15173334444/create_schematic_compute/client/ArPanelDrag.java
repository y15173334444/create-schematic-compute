package io.github.y15173334444.create_schematic_compute.client;

import io.github.y15173334444.create_schematic_compute.compat.ArPanelSableMath;
import io.github.y15173334444.create_schematic_compute.network.ArPanelMoveRules.MoveRules;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;

import java.util.function.Predicate;

/**
 * 头栏点击抓取：面板中心跟随当帧准星，自动朝向镜头，再叠加手动调角。
 * Click the header to carry the panel. Its centre follows the current crosshair and
 * its face points back at the camera with the user's local rotations applied.
 */
public final class ArPanelDrag {

    /** 中心距离及滚轮步长（方块）/ Centre distance and wheel steps in blocks. */
    public static final double MIN_DEPTH = 1.0;
    public static final double MAX_DEPTH = MoveRules.MAX_REACH;
    public static final double WHEEL_STEP = 0.5;
    public static final double FINE_WHEEL_STEP = 0.1;
    /** 两轴各自小于 90°，保证正面始终朝向玩家。 / Keep both tilts below 90° to keep the front visible. */
    private static final double MAX_TILT = 75.0;
    /** 移动流与静止续租的间隔。 / Intervals for moving updates and idle lease renewals. */
    public static final long STREAM_INTERVAL_MS = 100;
    public static final long LEASE_RENEW_MS = 500;

    private final Vector3d position = new Vector3d();
    private final Quaternionf orientation = new Quaternionf();
    private double desiredDepth, depth;
    private float facingYaw;
    private double yaw, pitch;
    private boolean active, positioned;

    private final Vector3d sentPosition = new Vector3d();
    private final Quaternionf sentOrientation = new Quaternionf();
    private long lastPacketMs;
    private boolean streamed;

    public boolean active() { return active; }

    /** 实际显示距离，可能因遮挡暂时缩短。 / Displayed distance, temporarily shortened by obstacles. */
    public double depth() { return depth; }

    /** 最近一次合法位姿。 / Last accepted pose. */
    public double x() { return position.x; }
    public double y() { return position.y; }
    public double z() { return position.z; }
    public Quaternionf orientation() { return new Quaternionf(orientation); }

    /** 抓起时保留原位姿，等第一次合法更新再移到准星。 / Keep the original pose until a valid crosshair update. */
    boolean begin(Vector3d eye, Vector3f direction, Vector3d center, Quaternionf initial, long nowMs) {
        if (!validRay(eye, direction) || !center.isFinite() || !ArPanelSableMath.isFiniteUnitQuaternion(initial)
                || !Float.isFinite(initial.lengthSquared())) return false;
        Vector3d offset = new Vector3d(center).sub(eye);
        double distance = offset.length();
        if (!Double.isFinite(distance) || !(offset.dot(direction.x, direction.y, direction.z) > 0)) return false;

        position.set(center);
        sentPosition.set(center);
        orientation.set(ArPanelSableMath.canonicalize(initial));
        depth = distance;
        desiredDepth = Math.clamp(distance, MIN_DEPTH, MAX_DEPTH);
        facingYaw = 0;
        resetRotation();
        active = true;
        positioned = false;
        streamed = false;
        lastPacketMs = nowMs;
        return true;
    }

    private static boolean validRay(Vector3d eye, Vector3f direction) {
        return eye.isFinite() && direction.isFinite() && direction.lengthSquared() > 1e-12f;
    }

    /**
     * limit 是世界遮挡和可达范围共同限定的射线长度。未滚轮时保留期望距离，离开遮挡后自动恢复。
     * 滚轮从当前可见距离起算，上滚拉近。通过落点检查后才一起提交距离、位置和朝向。
     * The ray limit combines occlusion and reach. Preserve the requested distance across obstacles
     * until the wheel moves, then adjust from the visible distance (up pulls closer). Commit
     * distance, position and orientation together only after the destination passes validation.
     */
    boolean update(Vector3d eye, Vector3f direction, double scroll, boolean fine, double limit,
                   Predicate<Vector3d> valid) {
        if (!active || !validRay(eye, direction) || !Double.isFinite(limit) || limit < MIN_DEPTH) return false;
        double requested = desiredDepth;
        if (scroll != 0 && Double.isFinite(scroll)) {
            requested = Math.clamp(depth - scroll * (fine ? FINE_WHEEL_STEP : WHEEL_STEP), MIN_DEPTH, MAX_DEPTH);
        }
        double distance = Math.min(requested, limit);
        Vector3d ray = new Vector3d(direction).normalize();
        Vector3d candidate = new Vector3d(eye).fma(distance, ray);
        // 节流期间不能拿未发出的预测位作为步长起点，随时放下都要满足服务端的单包位移限制。
        // Bound even an immediate drop from the last sent centre, never from an unsent prediction.
        if (MoveRules.distSq(candidate.x, candidate.y, candidate.z, sentPosition.x, sentPosition.y, sentPosition.z)
                > MoveRules.MAX_STEP * MoveRules.MAX_STEP || !valid.test(candidate)) return false;

        // 先定水平朝向再绕局部 X 轴俯仰。正上/正下沿用上次方位，避免世界上轴投影退化时画面突转。
        // Pitch about local X after facing the eye horizontally. Keep the last heading at the poles,
        // where projecting world up onto the panel would otherwise cause a sudden roll.
        double horizontal = Math.hypot(ray.x, ray.z);
        if (horizontal > 1e-6) facingYaw = (float) Math.toDegrees(Math.atan2(ray.x, -ray.z));
        Quaternionf facing = ArPanelSableMath.fromYawPitchDeg(facingYaw, 0)
            .rotateX((float) Math.atan2(ray.y, horizontal))
            .rotateY((float) Math.toRadians(-yaw))
            .rotateX((float) Math.toRadians(pitch));
        orientation.set(ArPanelSableMath.canonicalize(facing));
        position.set(candidate);
        desiredDepth = requested;
        depth = distance;
        positioned = true;
        return true;
    }

    /** 累加局部角度（度），下一次合法更新生效。 / Accumulate local angle deltas in degrees for the next valid update. */
    public void rotate(double yawDegrees, double pitchDegrees) {
        if (!active || !Double.isFinite(yawDegrees) || !Double.isFinite(pitchDegrees)) return;
        yaw = Math.clamp(yaw + yawDegrees, -MAX_TILT, MAX_TILT);
        pitch = Math.clamp(pitch + pitchDegrees, -MAX_TILT, MAX_TILT);
    }

    /** 下次合法更新恢复正对。 / Face the camera squarely on the next valid update. */
    public void resetRotation() { yaw = pitch = 0; }

    /**
     * 首个合法落点立即发送。其后和上次实际发送的位姿比较，保留节流期间的变化，也允许原地旋转。
     * Send the first accepted target immediately. Comparing with the last packet preserves
     * changes during the throttle window and includes in-place rotation.
     */
    public boolean pollStream(long nowMs) {
        if (!active || !positioned) return false;
        if (streamed && (nowMs - lastPacketMs < STREAM_INTERVAL_MS
                || (position.equals(sentPosition, 1e-6) && orientation.equals(sentOrientation, 1e-6f)))) return false;
        recordPacket(nowMs);
        return true;
    }

    /** 静止时定期发送当前位姿续租。 / Renew a stationary hold by resending the current pose. */
    public boolean leaseDue(long nowMs) {
        if (!active || nowMs - lastPacketMs < LEASE_RENEW_MS) return false;
        recordPacket(nowMs);
        return true;
    }

    private void recordPacket(long nowMs) {
        lastPacketMs = nowMs;
        sentPosition.set(position);
        sentOrientation.set(orientation);
        streamed = positioned;
    }

    /** 放下面板，保留最后一次合法位姿。 / Drop the panel at its last accepted pose. */
    public void end() { active = false; }
}
