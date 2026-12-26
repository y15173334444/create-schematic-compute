package io.github.y15173334444.create_schematic_compute.compat;

import org.joml.Matrix3f;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.Vector3f;

import java.util.List;
import java.util.UUID;

/**
 * AR 图面板 Sable 跟随的纯数学内核（纯 JDK + JOML，零 MC / Sable 类依赖，可无头单测）。
 * Pure-math core for AR panel Sable following (JDK + JOML only; zero MC / Sable dependencies,
 * headless-testable).
 *
 * <p>位置正逆变换公式与 Sable companion 1.6.0 {@code Pose3dc} 字节码逐项一致（含旋转中心与
 * scale）；运行时仍直接调用 Sable 位姿库，本类提供无头验证、完整朝向（含滚转）四元数换算、
 * 共用极小容差的局部三轴 {@code [min - eps, max + 1 + eps]} 判定、重叠结构确定性选择，以及
 * {@code lastPose → logicalPose} 帧间插值（平移/枢轴/缩放 lerp + 朝向 slerp）。</p>
 * <p>Position forward/inverse transforms match Sable companion 1.6.0 {@code Pose3dc} bytecode
 * (rotation point and scale included); runtime still calls the Sable pose library directly,
 * while this class provides headless verification, full-orientation (roll included) quaternion
 * conversions, the shared epsilon-padded local 3-axis {@code [min - eps, max + 1 + eps]} test,
 * deterministic overlap resolution, and {@code lastPose → logicalPose} frame interpolation
 * (position/pivot/scale lerp + orientation slerp).</p>
 */
public final class ArPanelSableMath {

    /** 四元数 / 向量长度下限（防零除与 NaN）/ minimum length floor for quaternions and vectors. */
    public static final double EPS = 1e-9;

    /**
     * 局部包围盒表面闭区间极小浮点容差（方块）：吸收缩放结构表面逆变换的 IEEE 754 舍入误差
     * （如 {@code (64.2 - 64) / 0.2 = 65.00000000000001} 对 {@code maxY + 1 = 65}），同时拒绝
     * 明显越界点（1e-4 格以上）。
     * Tiny floating-point tolerance for local box face inclusion (blocks): absorbs IEEE 754
     * inverse-transform rounding on scaled structure surfaces while still rejecting clear misses.
     */
    public static final double BOUND_EPS = 1e-6;

    private ArPanelSableMath() {}

    /**
     * 面板完整世界位姿（双精度世界坐标 + 含滚转的单位朝向四元数）。
     * Full world pose of a panel (double-precision world position + unit orientation quaternion
     * carrying roll).
     */
    public record WorldPose(double x, double y, double z, Quaternionf orientation) {
        /** 是否所有分量有限且四元数非退化 / whether all components are finite and q is non-degenerate. */
        public boolean isValid() {
            return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z)
                && isFiniteUnitQuaternion(orientation);
        }

        /** 规范化后的世界位姿（单位化并统一四元数符号）/ canonicalized world pose. */
        public WorldPose canonical() {
            return new WorldPose(x, y, z, canonicalize(orientation));
        }
    }

    /**
     * 结构锚定：结构 UUID + 绘图网格局部双精度位置 + 相对结构的完整局部朝向（含滚转）。
     * Sub-level anchor: sub-level UUID + double-precision plot-grid local position + full local
     * orientation relative to the sub-level (roll included).
     */
    public record LocalAnchor(UUID subLevelUuid, double lx, double ly, double lz,
                              Quaternionf localOrient) {
        /** 是否所有分量有效 / whether every component is valid. */
        public boolean isValid() {
            return subLevelUuid != null
                && Double.isFinite(lx) && Double.isFinite(ly) && Double.isFinite(lz)
                && isFiniteUnitQuaternion(localOrient);
        }

        /** 规范化局部朝向 / canonicalize the local orientation. */
        public LocalAnchor canonical() {
            return new LocalAnchor(subLevelUuid, lx, ly, lz, canonicalize(localOrient));
        }
    }

    /**
     * Sable {@code Pose3dc} 的纯数学镜像（位置、朝向四元数、旋转中心、缩放）。
     * Pure-math mirror of Sable's {@code Pose3dc} (position, orientation, rotation point, scale).
     */
    public record PoseSpec(double px, double py, double pz,
                           double qx, double qy, double qz, double qw,
                           double rpx, double rpy, double rpz,
                           double sx, double sy, double sz) {
        /** 全部有限、四元数非退化且缩放非零 / all finite, non-degenerate quaternion, non-zero scale. */
        public boolean isValid() {
            if (!(Double.isFinite(px) && Double.isFinite(py) && Double.isFinite(pz)
                && Double.isFinite(qx) && Double.isFinite(qy) && Double.isFinite(qz) && Double.isFinite(qw)
                && Double.isFinite(rpx) && Double.isFinite(rpy) && Double.isFinite(rpz)
                && Double.isFinite(sx) && Double.isFinite(sy) && Double.isFinite(sz))) {
                return false;
            }
            double qLenSq = qx * qx + qy * qy + qz * qz + qw * qw;
            if (!(qLenSq > EPS * EPS)) return false;
            // scale 任一轴接近 0 会导致逆变换除零 / near-zero scale axis breaks inverse division
            return Math.abs(sx) > EPS && Math.abs(sy) > EPS && Math.abs(sz) > EPS;
        }

        public Quaterniond quaternion() {
            return new Quaterniond(qx, qy, qz, qw).normalize();
        }
    }

    /**
     * 绘图网格局部方块包围盒（含端方块索引 [min, max]，占用空间为 [min, max + 1]）。
     * Plot-grid local inclusive block bounding box (occupied volume is [min, max + 1]).
     */
    public record PlotBounds(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        /** 是否为空盒（任一轴 min > max）/ whether the box is empty (any min > max). */
        public boolean isEmpty() {
            return minX > maxX || minY > maxY || minZ > maxZ;
        }

        /**
         * 共用极小容差的局部三轴 {@code [min - BOUND_EPS, max + 1 + BOUND_EPS]} 判定
         * （允许舱内空气，吸收缩放表面逆变换浮点舍入误差）。
         * Shared epsilon-padded local 3-axis {@code [min - BOUND_EPS, max + 1 + BOUND_EPS]} test
         * (permits interior air and absorbs scaled-surface rounding).
         */
        public boolean contains(double x, double y, double z) {
            return containsInclusiveBounds(minX, minY, minZ, maxX, maxY, maxZ, x, y, z);
        }

        /** 局部点到包围盒几何中心的距离平方（重叠结构确定性择一用）。
         *  Squared local distance to the box centre (for deterministic overlap resolution). */
        public double centerDistSq(double x, double y, double z) {
            double cx = (minX + maxX + 1.0) * 0.5;
            double cy = (minY + maxY + 1.0) * 0.5;
            double cz = (minZ + maxZ + 1.0) * 0.5;
            double dx = x - cx, dy = y - cy, dz = z - cz;
            return dx * dx + dy * dy + dz * dz;
        }
    }

    /**
     * 共用极小容差（{@value #BOUND_EPS}）的局部闭区间判定：{@code [min - eps, max + 1 + eps]}。
     * 空盒（任一轴 {@code min > max}）恒返回 false。服务端落点识别与无头测试共用同一实现。
     * Shared epsilon-padded local closed-interval test: {@code [min - eps, max + 1 + eps]}.
     * Empty boxes ({@code min > max} on any axis) always return false.
     */
    public static boolean containsInclusiveBounds(int minX, int minY, int minZ,
                                                  int maxX, int maxY, int maxZ,
                                                  double x, double y, double z) {
        if (minX > maxX || minY > maxY || minZ > maxZ) return false;
        return x >= minX - BOUND_EPS && x <= maxX + 1.0 + BOUND_EPS
            && y >= minY - BOUND_EPS && y <= maxY + 1.0 + BOUND_EPS
            && z >= minZ - BOUND_EPS && z <= maxZ + 1.0 + BOUND_EPS;
    }

    /**
     * 世界落点命中的单个候选结构。
     * One sub-level candidate hit by a world drop point.
     */
    public record CandidateHit(UUID subLevelUuid, double lx, double ly, double lz,
                               Quaternionf localOrient, double centerDistSq) {}

    /** 是否为有限的非退化四元数 / finite non-degenerate quaternion check. */
    public static boolean isFiniteUnitQuaternion(Quaternionf q) {
        if (q == null) return false;
        if (!(Float.isFinite(q.x) && Float.isFinite(q.y) && Float.isFinite(q.z) && Float.isFinite(q.w))) {
            return false;
        }
        return q.x * q.x + q.y * q.y + q.z * q.z + q.w * q.w > 1e-12f;
    }

    /** 是否为有限的非退化双精度四元数 / finite non-degenerate double quaternion check. */
    public static boolean isFiniteUnitQuaternion(Quaterniondc q) {
        if (q == null) return false;
        double x = q.x(), y = q.y(), z = q.z(), w = q.w();
        if (!(Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z) && Double.isFinite(w))) {
            return false;
        }
        return x * x + y * y + z * z + w * w > EPS * EPS;
    }

    /**
     * 单位化并统一四元数符号（首个绝对值 > 1e-6 的分量取正），消除 q 与 −q 的双覆盖抖动。
     * Normalize and canonicalize sign (first component with |c| > 1e-6 is positive),
     * eliminating double-cover flips between q and −q.
     */
    public static Quaternionf canonicalize(Quaternionf q) {
        Quaternionf out = new Quaternionf(q).normalize();
        if (out.w < -1e-6f
            || (Math.abs(out.w) <= 1e-6f && out.x < -1e-6f)
            || (Math.abs(out.w) <= 1e-6f && Math.abs(out.x) <= 1e-6f && out.y < -1e-6f)
            || (Math.abs(out.w) <= 1e-6f && Math.abs(out.x) <= 1e-6f && Math.abs(out.y) <= 1e-6f && out.z < -1e-6f)) {
            out.set(-out.x, -out.y, -out.z, -out.w);
        }
        return out;
    }

    /**
     * 由原版 {@code yRot/xRot}（度，无滚转）构造面板完整朝向四元数。
     * 矩阵列依次为 {@code [right, up, normal]}（右手系 {@code right × up = normal}），
     * 与 {@code ArPanelBasis.fromYawPitchDeg} 严格一致；旧存档兼容与召唤初始朝向共用。
     * Build the panel's full orientation quaternion from vanilla {@code yRot/xRot} (degrees,
     * zero roll). Matrix columns are {@code [right, up, normal]} ({@code right × up = normal}),
     * matching {@code ArPanelBasis.fromYawPitchDeg}; shared by legacy saves and initial summon.
     */
    public static Quaternionf fromYawPitchDeg(float yawDeg, float pitchDeg) {
        double y = Math.toRadians(yawDeg);
        double p = Math.toRadians(pitchDeg);
        Vector3f normal = new Vector3f(
            (float) (-Math.sin(y) * Math.cos(p)),
            (float) (-Math.sin(p)),
            (float) (Math.cos(y) * Math.cos(p))).normalize();
        Vector3f worldUp = new Vector3f(0f, 1f, 0f);
        Vector3f up = new Vector3f(worldUp).sub(new Vector3f(normal).mul(worldUp.dot(normal)));
        if (up.lengthSquared() < 1e-8f) {
            Vector3f az = new Vector3f(normal.x, 0f, normal.z);
            if (az.lengthSquared() < 1e-8f) az.set(0f, 0f, 1f);
            up = az.normalize().cross(worldUp).normalize();
        } else {
            up.normalize();
        }
        Vector3f right = new Vector3f(up).cross(normal).normalize();
        Matrix3f m = new Matrix3f();
        m.setColumn(0, right);
        m.setColumn(1, up);
        m.setColumn(2, normal);
        return canonicalize(m.getNormalizedRotation(new Quaternionf()));
    }

    /**
     * 从完整朝向四元数提取原版实体的 {@code [yawDeg, pitchDeg]}（供实体追踪/视锥同步）。
     * Extract vanilla {@code [yawDeg, pitchDeg]} from a full orientation quaternion (for entity
     * tracking / frustum sync).
     */
    public static float[] toYawPitchDeg(Quaternionf q) {
        Quaternionf n = new Quaternionf(q).normalize();
        Vector3f normal = n.transform(new Vector3f(0f, 0f, 1f)).normalize();
        float pitch = (float) Math.toDegrees(Math.asin(Math.max(-1.0, Math.min(1.0, -normal.y))));
        float yaw = (float) Math.toDegrees(Math.atan2(-normal.x, normal.z));
        return new float[] {yaw, pitch};
    }

    /**
     * 单位四元数 → 面板正交基 {@code (right, up, normal)}（恒满足 {@code right × up = normal}）。
     * Unit quaternion → orthonormal panel basis {@code (right, up, normal)}
     * (always satisfies {@code right × up = normal}).
     */
    public static Vector3f[] basisVectors(Quaternionf q) {
        Quaternionf n = isFiniteUnitQuaternion(q) ? new Quaternionf(q).normalize() : new Quaternionf();
        Vector3f right = n.transform(new Vector3f(1f, 0f, 0f)).normalize();
        Vector3f up = n.transform(new Vector3f(0f, 1f, 0f)).normalize();
        Vector3f normal = n.transform(new Vector3f(0f, 0f, 1f)).normalize();
        return new Vector3f[] {right, up, normal};
    }

    /**
     * 正变换：结构局部点 → 世界点（与 Sable companion 1.6.0 {@code Pose3dc.transformPosition}
     * 同式：{@code position + R·(scale ⊙ (local − rotationPoint))}）。
     * Forward transform: plot-local → world (same formula as Sable companion 1.6.0
     * {@code Pose3dc.transformPosition}: {@code position + R·(scale ⊙ (local − rotationPoint))}).
     */
    public static Vector3d transformPosition(PoseSpec pose, double lx, double ly, double lz, Vector3d out) {
        Vector3d v = new Vector3d(lx - pose.rpx, ly - pose.rpy, lz - pose.rpz);
        v.mul(pose.sx, pose.sy, pose.sz);
        pose.quaternion().transform(v);
        return out.set(v.x + pose.px, v.y + pose.py, v.z + pose.pz);
    }

    /**
     * 逆变换：世界点 → 结构局部点（与 Sable companion 1.6.0 {@code Pose3dc.transformPositionInverse}
     * 同式：{@code rotationPoint + (R⁻¹·(world − position)) ⊘ scale}）。
     * Inverse transform: world → plot-local (same formula as Sable companion 1.6.0
     * {@code Pose3dc.transformPositionInverse}: {@code rotationPoint + (R⁻¹·(world − position)) ⊘ scale}).
     */
    public static Vector3d transformPositionInverse(PoseSpec pose, double wx, double wy, double wz, Vector3d out) {
        Vector3d v = new Vector3d(wx - pose.px, wy - pose.py, wz - pose.pz);
        pose.quaternion().transformInverse(v);
        return out.set(v.x / pose.sx + pose.rpx, v.y / pose.sy + pose.rpy, v.z / pose.sz + pose.rpz);
    }

    /** 组合结构朝向与面板局部朝向 → 世界完整朝向（含滚转）/ compose sub-level and local orientation. */
    public static Quaternionf worldOrientationFromLocal(Quaterniondc subOrient, Quaternionf localOrient) {
        Quaternionf qs = new Quaternionf(
            (float) subOrient.x(), (float) subOrient.y(), (float) subOrient.z(), (float) subOrient.w()).normalize();
        Quaternionf ql = new Quaternionf(localOrient).normalize();
        return canonicalize(qs.mul(ql).normalize());
    }

    /** 逆算结构局部朝向：{@code conjugate(q_sub) · worldOrient} / invert to local orientation. */
    public static Quaternionf localOrientationFromWorld(Quaterniondc subOrient, Quaternionf worldOrient) {
        Quaternionf qs = new Quaternionf(
            (float) subOrient.x(), (float) subOrient.y(), (float) subOrient.z(), (float) subOrient.w()).normalize();
        Quaternionf qw = new Quaternionf(worldOrient).normalize();
        return canonicalize(qs.conjugate().mul(qw).normalize());
    }

    /** 由局部锚点 + 子级逻辑位姿计算完整世界位姿（含滚转）/ evaluate anchor against sub-level pose. */
    public static WorldPose evalAnchor(LocalAnchor anchor, PoseSpec subPose) {
        Vector3d w = transformPosition(subPose, anchor.lx, anchor.ly, anchor.lz, new Vector3d());
        Quaternionf q = worldOrientationFromLocal(subPose.quaternion(), anchor.localOrient);
        return new WorldPose(w.x, w.y, w.z, q);
    }

    /**
     * 帧间插值求值：对 {@code lastPose → logicalPose} 的 position / rotationPoint / scale 做线性
     * {@code lerp}，对 orientation 做最短弧球面 {@code slerp}，再变换局部锚点到世界空间
     * （与船体帧间渲染零二次低通、零帧率相关漂移）。
     * Inter-tick pose evaluation: linear {@code lerp} on position / rotationPoint / scale and
     * shortest-arc spherical {@code slerp} on orientation from {@code lastPose} to
     * {@code logicalPose}, then transform the local anchor into world space (zero secondary
     * low-pass lag, frame-rate independent).
     */
    public static WorldPose evalInterpolatedAnchor(LocalAnchor anchor, PoseSpec lastPose,
                                                   PoseSpec logicalPose, float partialTick) {
        double t = Math.max(0.0, Math.min(1.0, partialTick));
        double px = lerp(lastPose.px, logicalPose.px, t);
        double py = lerp(lastPose.py, logicalPose.py, t);
        double pz = lerp(lastPose.pz, logicalPose.pz, t);
        double rpx = lerp(lastPose.rpx, logicalPose.rpx, t);
        double rpy = lerp(lastPose.rpy, logicalPose.rpy, t);
        double rpz = lerp(lastPose.rpz, logicalPose.rpz, t);
        double sx = lerp(lastPose.sx, logicalPose.sx, t);
        double sy = lerp(lastPose.sy, logicalPose.sy, t);
        double sz = lerp(lastPose.sz, logicalPose.sz, t);

        Quaterniond qFrom = lastPose.quaternion();
        Quaterniond qTo = logicalPose.quaternion();
        Quaterniond qInterp = new Quaterniond(qFrom).slerp(qTo, t);
        if (!isFiniteUnitQuaternion(qInterp)) {
            qInterp.set(qTo);
        }
        PoseSpec interp = new PoseSpec(
            px, py, pz,
            qInterp.x, qInterp.y, qInterp.z, qInterp.w,
            rpx, rpy, rpz,
            sx, sy, sz);
        return evalAnchor(anchor, interp);
    }

    private static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }

    /** 由世界落点 + 子级逻辑位姿逆算局部锚点 / invert world pose into a sub-level local anchor. */
    public static LocalAnchor computeAnchor(UUID subUuid, PoseSpec subPose, WorldPose worldPose) {
        Vector3d l = transformPositionInverse(subPose, worldPose.x, worldPose.y, worldPose.z, new Vector3d());
        Quaternionf q = localOrientationFromWorld(subPose.quaternion(), worldPose.orientation);
        return new LocalAnchor(subUuid, l.x, l.y, l.z, q);
    }

    /**
     * 单个候选结构的局部命中判定：先经逆变换到绘图网格局部坐标，再以 {@link PlotBounds#contains}
     * （共用 {@value #BOUND_EPS} 容差的局部三轴 {@code [min, max + 1]}，允许舱内空气）判定，
     * 可排除旋转 OBB 在世界 AABB 角落造成的误判并修复缩放表面浮点漏挂。
     * Evaluate one candidate sub-level against a world point: inverse-transform into plot-local
     * coordinates and test {@link PlotBounds#contains} (shared {@value #BOUND_EPS} tolerance over
     * {@code [min, max + 1]}, interior air allowed), rejecting rotated-AABB corners while fixing
     * scaled-surface rounding misses.
     */
    public static CandidateHit evaluateCandidate(UUID subUuid, PoseSpec pose, PlotBounds localBounds,
                                                 WorldPose worldPoint) {
        if (subUuid == null || pose == null || !pose.isValid()
            || localBounds == null || localBounds.isEmpty()
            || worldPoint == null || !worldPoint.isValid()) {
            return null;
        }
        Vector3d local = transformPositionInverse(pose, worldPoint.x, worldPoint.y, worldPoint.z, new Vector3d());
        if (!(Double.isFinite(local.x) && Double.isFinite(local.y) && Double.isFinite(local.z))) {
            return null;
        }
        if (!localBounds.contains(local.x, local.y, local.z)) {
            return null;
        }
        Quaternionf localOrient = localOrientationFromWorld(pose.quaternion(), worldPoint.orientation);
        double distSq = localBounds.centerDistSq(local.x, local.y, local.z);
        return new CandidateHit(subUuid, local.x, local.y, local.z, localOrient, distSq);
    }

    /**
     * 重叠结构的确定性选择：优先取局部落点更靠近结构中心的候选，等距时按 UUID 字符串字典序兜底，
     * 结果不依赖 {@code getAllIntersecting} 的迭代顺序。
     * Deterministic choice among overlapping sub-levels: prefer the candidate whose local box
     * centre is closest to the local point, breaking ties by UUID string order — independent of
     * {@code getAllIntersecting} iteration order.
     */
    public static LocalAnchor pickDeterministicHit(List<CandidateHit> hits) {
        if (hits == null || hits.isEmpty()) return null;
        CandidateHit best = null;
        for (CandidateHit c : hits) {
            if (c == null || c.subLevelUuid == null) continue;
            if (best == null || compareHits(c, best) < 0) {
                best = c;
            }
        }
        return best == null ? null : new LocalAnchor(
            best.subLevelUuid, best.lx, best.ly, best.lz, canonicalize(best.localOrient));
    }

    private static int compareHits(CandidateHit a, CandidateHit b) {
        int cmp = Double.compare(a.centerDistSq, b.centerDistSq);
        if (cmp != 0) return cmp;
        return a.subLevelUuid.toString().compareTo(b.subLevelUuid.toString());
    }

    /**
     * 四元数最短弧归一化线性插值（dot &lt; 0 时自动翻转符号，避免绕 360° 远弧翻滚）。
     * Shortest-arc normalized linear interpolation for quaternions (flips sign when dot &lt; 0).
     */
    public static Quaternionf nlerpShortestArc(Quaternionf from, Quaternionf to, float alpha, Quaternionf dest) {
        float t = Math.max(0f, Math.min(1f, alpha));
        float fx = from.x, fy = from.y, fz = from.z, fw = from.w;
        float tx = to.x, ty = to.y, tz = to.z, tw = to.w;
        float dot = fx * tx + fy * ty + fz * tz + fw * tw;
        if (dot < 0f) {
            tx = -tx; ty = -ty; tz = -tz; tw = -tw;
        }
        dest.set(
            fx + (tx - fx) * t,
            fy + (ty - fy) * t,
            fz + (tz - fz) * t,
            fw + (tw - fw) * t);
        if (dest.x * dest.x + dest.y * dest.y + dest.z * dest.z + dest.w * dest.w < 1e-12f) {
            dest.set(tx, ty, tz, tw);
        }
        return dest.normalize();
    }

    /**
     * 比较两个世界位姿在给定阈值内是否等价（用于避免无效重复同步；忽略 q/−q 符号差异）。
     * Check whether two world poses are equivalent within tolerance (ignoring q/−q sign).
     */
    public static boolean poseNearEqual(WorldPose a, WorldPose b, double posEps, float dotEps) {
        if (a == null || b == null) return false;
        if (Math.abs(a.x - b.x) > posEps || Math.abs(a.y - b.y) > posEps || Math.abs(a.z - b.z) > posEps) {
            return false;
        }
        float dot = Math.abs(
            a.orientation.x * b.orientation.x + a.orientation.y * b.orientation.y
            + a.orientation.z * b.orientation.z + a.orientation.w * b.orientation.w);
        return dot >= 1f - dotEps;
    }

    /** 便捷重载：把 {@link Vector3dc} 转成双精度坐标校验 / helper to validate a {@link Vector3dc}. */
    public static boolean isFiniteVector(Vector3dc v) {
        return v != null && Double.isFinite(v.x()) && Double.isFinite(v.y()) && Double.isFinite(v.z());
    }
}
