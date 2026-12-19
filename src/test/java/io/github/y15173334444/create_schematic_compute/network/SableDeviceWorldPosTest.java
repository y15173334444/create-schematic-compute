package io.github.y15173334444.create_schematic_compute.network;

import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import net.minecraft.core.BlockPos;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Sable 设备世界坐标（{@link SablePacketHelper#toWorld}）的回归锚。
 * <p>
 * 终端 2D 平面要把 Sable 结构里的设备按世界位置落点，扫描结果于是补了 {@code worldPos}。
 * 换算交给 Sable 位姿库 {@code Pose3dc.transformPosition}：
 * {@code position + R·(scale ⊙ (p − 旋转中心))}——旧扫描的手算只做「减旋转中心 → 旋转 →
 * 加原点」，漏了缩放分量，缩放结构上的设备距离与落点都会偏。本测试锁定：
 * <ul>
 *   <li>单位位姿：世界点 = 本地点 + 原点；</li>
 *   <li>旋转中心参与换算（先减再旋转，不加回）；</li>
 *   <li>缩放分量参与换算（旧手算漏掉的那一项）；</li>
 *   <li>旋转中心 / 缩放缺失时补零 / 补单位，不 NPE（与 {@code extractPoseTransform} 的回退口径一致）。</li>
 * </ul>
 * Regression anchor for the Sable device world position ({@link SablePacketHelper#toWorld}).
 * The terminal's 2D plane plots Sable devices at their world position, so scan results now
 * carry {@code worldPos}. The conversion is the Sable pose library's
 * {@code Pose3dc.transformPosition}: {@code position + R·(scale ⊙ (p − rotationPoint))} — the
 * old hand math did "subtract pivot → rotate → add origin" and dropped scale, putting devices
 * on scaled structures at an offset. Pins:
 * <ul>
 *   <li>identity pose: world point = local point + origin;</li>
 *   <li>the rotation point takes part (subtracted, rotated, never added back);</li>
 *   <li>scale takes part (the term the old hand math dropped);</li>
 *   <li>a missing rotation point / scale falls back to zero / unit without an NPE (the same
 *       fallback {@code extractPoseTransform} applies).</li>
 * </ul>
 */
class SableDeviceWorldPosTest {

    private static final Vector3d ORIGIN = new Vector3d(10.0, 64.0, -20.0);
    private static final Quaterniond IDENTITY = new Quaterniond(0, 0, 0, 1);
    /** 绕 Y 轴 90°。 / A quarter turn about Y. */
    private static final Quaterniond YAW90 =
        new Quaterniond(0, Math.sin(Math.PI / 4), 0, Math.cos(Math.PI / 4));
    private static final Vector3d UNIT = new Vector3d(1, 1, 1);

    /** 方块 (x,y,z) 的中心经位姿换算后所在的世界方块。
     *  The world block holding the centre of block (x,y,z) after the pose transform. */
    private static BlockPos worldBlock(Pose3dc pose, int x, int y, int z) {
        Vector3d w = SablePacketHelper.toWorld(pose, x + 0.5, y + 0.5, z + 0.5, new Vector3d());
        return BlockPos.containing(w.x, w.y, w.z);
    }

    @Test
    @DisplayName("单位位姿：世界方块 = 本地方块 + 原点")
    void identityShiftsByOrigin() {
        var pose = new Pose3d(ORIGIN, IDENTITY, new Vector3d(0, 0, 0), UNIT);
        assertEquals(new BlockPos(13, 65, -15), worldBlock(pose, 3, 1, 5));
    }

    @Test
    @DisplayName("旋转中心先减再旋转，不加回")
    void rotationPointIsSubtractedNotAddedBack() {
        var pose = new Pose3d(ORIGIN, YAW90, new Vector3d(2, 0, 0), UNIT);
        // (4.5, 0.5, 0.5) − (2,0,0) = (2.5, 0.5, 0.5)；绕 Y 转 90°：(x,y,z) → (z, y, −x) = (0.5, 0.5, −2.5)
        // (4.5, 0.5, 0.5) − (2,0,0) = (2.5, 0.5, 0.5); a quarter turn about Y maps (x,y,z) → (z, y, −x).
        assertEquals(10.5, SablePacketHelper.toWorld(pose, 4.5, 0.5, 0.5, new Vector3d()).x, 1e-9);
        assertEquals(-22.5, SablePacketHelper.toWorld(pose, 4.5, 0.5, 0.5, new Vector3d()).z, 1e-9);
        assertEquals(new BlockPos(10, 64, -23), worldBlock(pose, 4, 0, 0));
    }

    @Test
    @DisplayName("缩放分量参与换算（旧手算漏掉的一项）")
    void scaleTakesPart() {
        var pose = new Pose3d(ORIGIN, IDENTITY, new Vector3d(0, 0, 0), new Vector3d(2, 2, 2));
        // (1.5, 0.5, 0.5) × 2 = (3, 1, 1)
        assertEquals(new BlockPos(13, 65, -19), worldBlock(pose, 1, 0, 0));
    }

    @Test
    @DisplayName("旋转中心 / 缩放缺失：补零 / 补单位后不 NPE")
    void missingComponentsFallBackWithoutThrowing() {
        Pose3dc pose = new Pose3d(ORIGIN, IDENTITY, null, null);
        Pose3dc completed = SablePacketHelper.completedPose(pose);
        assertDoesNotThrow(() -> worldBlock(completed, 3, 1, 5));
        assertEquals(new BlockPos(13, 65, -15), worldBlock(completed, 3, 1, 5));
        // 分量齐全时原位姿原样返回（不复制）/ a complete pose is returned as-is (no copy)
        var full = new Pose3d(ORIGIN, IDENTITY, new Vector3d(1, 1, 1), UNIT);
        assertSame(full, SablePacketHelper.completedPose(full));
    }

    @Test
    @DisplayName("原地写回并返回同一个向量（扫描热循环复用）")
    void writesOutInPlace() {
        var pose = new Pose3d(ORIGIN, IDENTITY, new Vector3d(0, 0, 0), UNIT);
        Vector3d out = new Vector3d();
        assertSame(out, SablePacketHelper.toWorld(pose, 0.5, 0.5, 0.5, out));
        assertEquals(10.5, out.x, 0.0);
        assertEquals(64.5, out.y, 0.0);
        assertEquals(-19.5, out.z, 0.0);
    }
}
