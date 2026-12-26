package io.github.y15173334444.create_schematic_compute.client.renderer;

import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * AR 图面板的面板基与角点几何（纯数学，无 MC 依赖，可无头测试）。
 * Pure math for the AR panel's face basis and corner geometry (no MC types; headless-testable).
 *
 * <p>面板基纪律与 {@code AmplifierComputerStates}/{@code KineticGaugeStates} 同款：
 * <b>{@code right × up = normal}（右手系）</b>，否则矩阵 det = −1、内容镜像
 * （2026-10-11 频谱左右翻事故）。内容贴在 (right, up) 平面上、法线朝向观者时
 * 左右不镜像（左 = 小 u）。</p>
 * <p>The basis discipline is the same as {@code AmplifierComputerStates}/{@code KineticGaugeStates}:
 * <b>{@code right × up = normal} (right-handed)</b>, or the matrix has det = −1 and the content
 * comes out mirrored (the 2026-10-11 flipped-spectrum incident). Content on the (right, up)
 * plane with the normal facing the viewer is not mirrored (left = small u).</p>
 */
public final class ArPanelBasis {

    /** 面板内容半宽/半高（方块，含 0.1 边框余量前的净尺寸）。
     *  Panel content half-extents in blocks (net size before the 0.1 border allowance). */
    public static final float HALF_W = 1.0f;
    public static final float HALF_H = 0.6f;

    private ArPanelBasis() {}

    /** 面板基（单位正交，right × up = normal）。
     *  Panel basis (unit orthonormal, right × up = normal). */
    public record Basis(Vector3f right, Vector3f up, Vector3f normal) {}

    /**
     * 由实体视角角构造面板基。MC 角度约定：yRot=0 朝 +Z（南），xRot>0 低头。
     * {@code normal} = 实体视线方向（内容朝向观者）。
     * Build the basis from entity view angles. MC convention: yRot=0 faces +Z (south),
     * xRot>0 looks down. {@code normal} = the entity look direction (content faces the viewer).
     *
     * @param yawDeg   实体 yRot（度）/ entity yaw in degrees
     * @param pitchDeg 实体 xRot（度）/ entity pitch in degrees
     * @return 面板基 / the panel basis
     */
    public static Basis fromYawPitchDeg(float yawDeg, float pitchDeg) {
        // 与 Entity#getLookAngle 同式（calculateViewVector）
        // Same formula as Entity#getLookAngle (calculateViewVector).
        double y = Math.toRadians(yawDeg);
        double p = Math.toRadians(pitchDeg);
        Vector3f normal = new Vector3f(
            (float) (-Math.sin(y) * Math.cos(p)),
            (float) (-Math.sin(p)),
            (float) (Math.cos(y) * Math.cos(p))).normalize();
        return basisFromNormal(normal);
    }

    /**
     * 由完整单位朝向四元数构造面板基（含滚转）：局部基向量 {@code (X, Y, Z)} 经单位四元数旋转，
     * 因旋转矩阵 det = +1，恒满足右手系 {@code right × up = normal}；非有限 / 退化四元数回退
     * 单位基。无滚转时与 {@link #fromYawPitchDeg} 完全一致。
     * Build the panel basis from a full unit orientation quaternion (roll included): rotates
     * local {@code (X, Y, Z)} by the unit quaternion (det = +1 guarantees right-handed
     * {@code right × up = normal}); degenerate/non-finite inputs fall back to identity. Matches
     * {@link #fromYawPitchDeg} when roll is zero.
     */
    public static Basis fromQuaternion(Quaternionf q) {
        Quaternionf n = (q != null
            && Float.isFinite(q.x) && Float.isFinite(q.y) && Float.isFinite(q.z) && Float.isFinite(q.w)
            && q.x * q.x + q.y * q.y + q.z * q.z + q.w * q.w > 1e-12f)
            ? new Quaternionf(q).normalize()
            : new Quaternionf();
        Vector3f right = n.transform(new Vector3f(1f, 0f, 0f)).normalize();
        Vector3f up = n.transform(new Vector3f(0f, 1f, 0f)).normalize();
        Vector3f normal = n.transform(new Vector3f(0f, 0f, 1f)).normalize();
        return new Basis(right, up, normal);
    }

    /**
     * 由法线构造面板基：上向量取世界 +Y 在面板平面上的投影，退化时用视线方位的水平正交轴。
     * Build the basis from a normal: up is the projection of world +Y onto the panel plane,
     * falling back to a horizontal axis perpendicular to the view azimuth when degenerate.
     *
     * @param normal 单位法线（朝观者）/ unit normal (toward the viewer)
     * @return 面板基 / the panel basis
     */
    public static Basis basisFromNormal(Vector3f normal) {
        Vector3f n = new Vector3f(normal).normalize();
        Vector3f worldUp = new Vector3f(0, 1, 0);
        Vector3f up = new Vector3f(worldUp).sub(new Vector3f(n).mul(worldUp.dot(n)));
        if (up.lengthSquared() < 1e-8f) {
            // 法线接近竖直：取与视线方位垂直的水平轴做 up，保证可恢复
            // The normal is near-vertical: use a horizontal axis perpendicular to the
            // view azimuth as up so the basis is recoverable.
            Vector3f az = new Vector3f(n.x, 0, n.z);
            if (az.lengthSquared() < 1e-8f) az = new Vector3f(0, 0, 1);
            up = az.normalize().cross(new Vector3f(0, 1, 0)).normalize();
        } else {
            up.normalize();
        }
        // 循环恒等式：right × up = normal ⇒ right = up × normal
        // Cyclic identity: right × up = normal ⇒ right = up × normal.
        Vector3f right = new Vector3f(up).cross(n).normalize();
        return new Basis(right, up, n);
    }

    /**
     * 校验右手系 {@code right × up ≈ normal}（单测与开发期断言用）。
     * Assert the right-handed discipline {@code right × up ≈ normal} (for tests and dev asserts).
     */
    public static void assertRightHanded(Basis b) {
        Vector3f cross = new Vector3f(b.right()).cross(b.up());
        if (cross.dot(b.normal()) < 0.999f) {
            throw new IllegalStateException(
                "AR panel basis is not right-handed (right × up ≠ normal): " + b
                    + " cross=" + cross);
        }
    }

    /**
     * 面板四角（世界/实体局部坐标，中心在原点），顺序 TL→TR→BR→BL，对应 UV
     * (0,0)→(1,0)→(1,1)→(0,1)（v=0 在上）。观者沿 {@code -normal} 看去左 = 小 u。
     * Panel corners (world/entity-local space, centred at the origin) in order
     * TL→TR→BR→BL, matching UV (0,0)→(1,0)→(1,1)→(0,1) (v=0 at the top). For a viewer
     * looking along {@code -normal}, left = small u.
     *
     * @param b      面板基 / the panel basis
     * @param halfW  半宽（方块）/ half width in blocks
     * @param halfH  半高（方块）/ half height in blocks
     * @return 4 个角点 / the four corners
     */
    public static Vector3f[] corners(Basis b, float halfW, float halfH) {
        Vector3f r = new Vector3f(b.right()).mul(halfW);
        Vector3f u = new Vector3f(b.up()).mul(halfH);
        return new Vector3f[] {
            new Vector3f(-r.x + u.x, -r.y + u.y, -r.z + u.z), // TL (0,0)
            new Vector3f(r.x + u.x, r.y + u.y, r.z + u.z),    // TR (1,0)
            new Vector3f(r.x - u.x, r.y - u.y, r.z - u.z),    // BR (1,1)
            new Vector3f(-r.x - u.x, -r.y - u.y, -r.z - u.z), // BL (0,1)
        };
    }

    /**
     * 指针射线与面板平面求交并换算 UV（v=0 在上）；射线不与面板相交（或落在背面）返回 null。
     * Intersect a pointer ray with the panel plane and map to UV (v=0 at the top);
     * returns null when the ray misses the plane or hits it from behind.
     *
     * @param origin 射线原点（实体局部坐标）/ ray origin in entity-local space
     * @param dir    单位射线方向 / unit ray direction
     * @param b      面板基 / the panel basis
     * @param halfW  半宽 / half width
     * @param halfH  半高 / half height
     * @return [u, v]，命中在半宽半高内；否则 null / [u, v] within the half-extents, else null
     */
    /**
     * 面板局部矩形的四角（顺序与 UV 同 {@link #corners}：TL→TR→BR→BL）。头栏带 = x ∈ [−hw, hw]、
     * y ∈ [hh, hh + 头栏高]。
     * The four corners of a panel-local rectangle (same order and UVs as {@link #corners}:
     * TL→TR→BR→BL). The header band is x ∈ [−hw, hw], y ∈ [hh, hh + header height].
     *
     * @param b  面板基 / the panel basis
     * @param x0,x1 局部左右边界 / local left and right
     * @param y0,y1 局部下上边界 / local bottom and top
     * @return 4 个角点 / the four corners
     */
    public static Vector3f[] rectCorners(Basis b, float x0, float y0, float x1, float y1) {
        Vector3f r = b.right();
        Vector3f u = b.up();
        return new Vector3f[] {
            new Vector3f(r).mul(x0).add(new Vector3f(u).mul(y1)),  // TL (0,0)
            new Vector3f(r).mul(x1).add(new Vector3f(u).mul(y1)),  // TR (1,0)
            new Vector3f(r).mul(x1).add(new Vector3f(u).mul(y0)),  // BR (1,1)
            new Vector3f(r).mul(x0).add(new Vector3f(u).mul(y0)),  // BL (0,1)
        };
    }

    /**
     * 指针射线与面板平面求交，返回面板局部坐标 {@code [x, y, t]}（x 沿 right、y 沿 up，方块，
     * 中心为原点；t = 射线参数）。**不做范围判定**——头栏抓取带在内容 quad 之外。平行或朝后返回 null。
     * Intersect the pointer ray with the panel plane and return the panel-local
     * {@code [x, y, t]} (x along right, y along up, blocks, centred at the origin; t = the ray
     * parameter). <b>No bounds test</b> — the header handle sits outside the content quad.
     * Null when parallel or facing away.
     *
     * @param origin 射线原点（实体局部坐标）/ ray origin in entity-local space
     * @param dir    单位射线方向 / unit ray direction
     * @param b      面板基 / the panel basis
     * @return [x, y, t] / the local hit
     */
    public static float[] rayPlaneLocal(Vector3f origin, Vector3f dir, Basis b) {
        float denom = dir.dot(b.normal());
        if (Math.abs(denom) < 1e-6f) return null;
        float t = -origin.dot(b.normal()) / denom;
        if (t <= 0) return null;
        Vector3f hit = new Vector3f(dir).mul(t).add(origin);
        return new float[] {hit.dot(b.right()), hit.dot(b.up()), t};
    }

    /**
     * 指针射线与面板平面求交并换算 UV（v=0 在上）；射线不与面板相交（或落在背面）返回 null。
     * Intersect a pointer ray with the panel plane and map to UV (v=0 at the top);
     * returns null when the ray misses the plane or hits it from behind.
     *
     * @param origin 射线原点（实体局部坐标）/ ray origin in entity-local space
     * @param dir    单位射线方向 / unit ray direction
     * @param b      面板基 / the panel basis
     * @param halfW  半宽 / half width
     * @param halfH  半高 / half height
     * @return [u, v]，命中在半宽半高内；否则 null / [u, v] within the half-extents, else null
     */
    public static float[] rayUv(Vector3f origin, Vector3f dir, Basis b, float halfW, float halfH) {
        float denom = dir.dot(b.normal());
        if (Math.abs(denom) < 1e-6f) return null;
        // 平面过原点：t = -(origin·n)/(dir·n)
        // Plane through the origin: t = -(origin·n)/(dir·n).
        float t = -origin.dot(b.normal()) / denom;
        if (t <= 0) return null;
        Vector3f hit = new Vector3f(dir).mul(t).add(origin);
        float x = hit.dot(b.right());
        float y = hit.dot(b.up());
        if (Math.abs(x) > halfW || Math.abs(y) > halfH) return null;
        return new float[] { (x / halfW + 1f) * 0.5f, (0.5f - y / (2f * halfH)) };
    }
}
