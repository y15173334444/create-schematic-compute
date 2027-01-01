package io.github.y15173334444.create_schematic_compute.entity;

import io.github.y15173334444.create_schematic_compute.client.renderer.ArPanelPoseTracker;
import io.github.y15173334444.create_schematic_compute.compat.ArPanelAnchorCodec;
import io.github.y15173334444.create_schematic_compute.compat.ArPanelSableMath;
import io.github.y15173334444.create_schematic_compute.compat.ArPanelSableMath.LocalAnchor;
import io.github.y15173334444.create_schematic_compute.compat.ArPanelSableMath.WorldPose;
import io.github.y15173334444.create_schematic_compute.network.ArPanelPoseSyncPacket;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import org.joml.Quaternionf;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * AR 图面板批 3 同步协议、双精度 NBT 持久化（旧存档兼容 + 坏数据回落）与客户端位姿跟踪器行为测试。
 * Batch-3 tests for pose sync codec, double-precision NBT persistence (legacy saves &amp; malformed
 * fallback), and client pose-tracker semantics (direct interpolated follow, orientation-preserving
 * drag prediction, and batch-2 world-panel smoothstep).
 */
class ArPanelSyncAndPersistenceTest {

    @Test
    void unboundPanelNeedsOneHundredConsecutiveTicksOfConfirmedAbsence() {
        var panel = new ArPanelEntity.GraphBinding();
        var other = new ArPanelEntity.GraphBinding();
        for (int i = 1; i < 100; i++) {
            assertFalse(panel.shouldDiscard(true));
            assertFalse(other.shouldDiscard(true));
        }
        assertFalse(panel.shouldDiscard(false), "a recovery or chunk unload resets the timer");
        assertTrue(other.shouldDiscard(true), "each panel has its own grace period");
        for (int i = 0; i < 500; i++) assertFalse(panel.shouldDiscard(false));
        for (int i = 1; i < 100; i++) assertFalse(panel.shouldDiscard(true));
        assertTrue(panel.shouldDiscard(true));
    }

    @Test
    void missingOrMalformedBindingDoesNotAliasARealGraphAtTheOrigin() {
        var tag = new CompoundTag();
        var unbound = ArPanelEntity.GraphBinding.readPosition(tag);
        assertNotEquals(BlockPos.ZERO, unbound);
        assertEquals(unbound, BlockPos.of(unbound.asLong()), "the marker must survive entity sync");
        tag.putString("GraphPos", "invalid");
        assertEquals(unbound, ArPanelEntity.GraphBinding.readPosition(tag));
        tag.putIntArray("GraphPos", new int[]{1, 2});
        assertEquals(unbound, ArPanelEntity.GraphBinding.readPosition(tag));
        tag.putIntArray("GraphPos", new int[]{0, 4096, 0});
        assertEquals(unbound, ArPanelEntity.GraphBinding.readPosition(tag), "wire encoding would wrap to zero");
        tag.putIntArray("GraphPos", new int[]{0, 0, 0});
        assertEquals(BlockPos.ZERO, ArPanelEntity.GraphBinding.readPosition(tag));
        tag.putIntArray("GraphPos", new int[]{-20_480_000, 73, 45});
        assertEquals(new BlockPos(-20_480_000, 73, 45), ArPanelEntity.GraphBinding.readPosition(tag));
    }

    @Test
    void poseSyncPacketCodecRoundTripsAllFieldsIncludingRoll() {
        Quaternionf rollQ = new Quaternionf().rotateYXZ(0.85f, -0.45f, 1.57f).normalize();
        ArPanelPoseSyncPacket out = ArPanelPoseSyncPacket.of(42, true, false,
            128.25, 72.5, -310.75, rollQ);
        var buf = Unpooled.buffer();
        ArPanelPoseSyncPacket.CODEC.encode(buf, out);
        ArPanelPoseSyncPacket in = ArPanelPoseSyncPacket.CODEC.decode(buf);

        assertEquals(out.entityId(), in.entityId());
        assertEquals(out.snap(), in.snap());
        assertEquals(out.anchored(), in.anchored());
        assertEquals(out.x(), in.x(), 1e-12);
        assertEquals(out.y(), in.y(), 1e-12);
        assertEquals(out.z(), in.z(), 1e-12);
        Quaternionf expectedQ = ArPanelSableMath.canonicalize(rollQ);
        assertEquals(expectedQ.x, in.qx(), 1e-6f);
        assertEquals(expectedQ.y, in.qy(), 1e-6f);
        assertEquals(expectedQ.z, in.qz(), 1e-6f);
        assertEquals(expectedQ.w, in.qw(), 1e-6f);

        ArPanelPoseSyncPacket bad = new ArPanelPoseSyncPacket(7, false, false, 0, 64, 0, 0, 0, 0, 0);
        Quaternionf safe = bad.orientation();
        assertEquals(0f, safe.x, 1e-6f);
        assertEquals(0f, safe.y, 1e-6f);
        assertEquals(0f, safe.z, 1e-6f);
        assertEquals(1f, safe.w, 1e-6f);
    }

    @Test
    void doublePrecisionAnchorPayloadPreservesLargePlotGridCoordinatesWithoutFloatDrift() {
        UUID uid = UUID.randomUUID();
        double lx = 20_480_003.375, ly = 65.125, lz = -20_480_007.625;
        Quaternionf localQ = new Quaternionf().rotateYXZ(0.4f, 0.7f, -1.2f).normalize();
        LocalAnchor orig = new LocalAnchor(uid, lx, ly, lz, localQ).canonical();

        CompoundTag syncTag = ArPanelAnchorCodec.writeLocalAnchorPoseTag(orig);
        LocalAnchor decoded = ArPanelAnchorCodec.readLocalAnchorPoseTag(uid, syncTag);
        assertNotNull(decoded);
        assertEquals(lx, decoded.lx(), 1e-12, "no float32 drift at +20M X");
        assertEquals(ly, decoded.ly(), 1e-12);
        assertEquals(lz, decoded.lz(), 1e-12, "no float32 drift at -20M Z");
        assertTrue(Math.abs(orig.localOrient().dot(decoded.localOrient())) > 0.999999f);
    }

    @Test
    void saveTagRoundTripPreservesAnchorRollAndWorldPoseAndHandlesLegacyOrMalformedTags() {
        UUID uid = UUID.randomUUID();
        Quaternionf worldQ = new Quaternionf().rotateYXZ(0.3f, -0.5f, 2.1f).normalize();
        Quaternionf localQ = new Quaternionf().rotateYXZ(-0.6f, 0.2f, 0.9f).normalize();
        LocalAnchor anchor = new LocalAnchor(uid, 20_480_012.75, 70.5, -20_480_004.25, localQ).canonical();

        CompoundTag saved = new CompoundTag();
        saved.putIntArray("GraphPos", new int[] {10, 64, -20});
        ArPanelAnchorCodec.writeAnchorToSaveTag(anchor, saved);
        ArPanelAnchorCodec.writeQuaternionTag(saved, ArPanelAnchorCodec.TAG_WORLD_ORIENT, worldQ);

        LocalAnchor restored = ArPanelAnchorCodec.readAnchorFromSaveTag(saved);
        assertNotNull(restored);
        assertEquals(uid, restored.subLevelUuid());
        assertEquals(anchor.lx(), restored.lx(), 1e-12);
        assertEquals(anchor.ly(), restored.ly(), 1e-12);
        assertEquals(anchor.lz(), restored.lz(), 1e-12);
        assertTrue(Math.abs(anchor.localOrient().dot(restored.localOrient())) > 0.999999f);

        Quaternionf restoredWorldQ = ArPanelAnchorCodec.readQuaternionTag(saved, ArPanelAnchorCodec.TAG_WORLD_ORIENT);
        assertNotNull(restoredWorldQ);
        assertTrue(Math.abs(worldQ.dot(restoredWorldQ)) > 0.999999f, "world orientation roll preserved");

        CompoundTag legacy = new CompoundTag();
        legacy.putIntArray("GraphPos", new int[] {10, 64, -20});
        assertNull(ArPanelAnchorCodec.readAnchorFromSaveTag(legacy));
        assertNull(ArPanelAnchorCodec.readQuaternionTag(legacy, ArPanelAnchorCodec.TAG_WORLD_ORIENT));

        CompoundTag bad = new CompoundTag();
        ArPanelAnchorCodec.writeAnchorToSaveTag(anchor, bad);
        bad.getCompound(ArPanelAnchorCodec.TAG_ANCHOR_LOCAL_POS).putDouble("x", Double.NaN);
        assertNull(ArPanelAnchorCodec.readAnchorFromSaveTag(bad));

        CompoundTag badQ = new CompoundTag();
        ArPanelAnchorCodec.writeAnchorToSaveTag(anchor, badQ);
        badQ.getCompound(ArPanelAnchorCodec.TAG_ANCHOR_LOCAL_ORIENT).putDouble("w", 0.0);
        badQ.getCompound(ArPanelAnchorCodec.TAG_ANCHOR_LOCAL_ORIENT).putDouble("x", 0.0);
        badQ.getCompound(ArPanelAnchorCodec.TAG_ANCHOR_LOCAL_ORIENT).putDouble("y", 0.0);
        badQ.getCompound(ArPanelAnchorCodec.TAG_ANCHOR_LOCAL_ORIENT).putDouble("z", 0.0);
        assertNull(ArPanelAnchorCodec.readAnchorFromSaveTag(badQ));
    }

    @Test
    void poseTrackerOutputsInterpolatedFollowDirectlyPreservesOrientationOnDragAndKeepsWorldSmoothstep() {
        ArPanelPoseTracker t = new ArPanelPoseTracker();
        Quaternionf qRolled = new Quaternionf().rotateYXZ(0.2f, 0.1f, (float) Math.toRadians(90.0)).normalize();

        // 1. Sable 帧间插值直出（零二次低通）：followSubLevel 后单帧即精确贴合插值结果
        WorldPose p1 = new WorldPose(10, 68, -4, qRolled);
        t.followSubLevel(p1);
        t.advance();
        assertEquals(10.0, t.x(0), 1e-12, "direct output with zero secondary low-pass");
        assertEquals(68.0, t.y(0), 1e-12);
        assertEquals(-4.0, t.z(0), 1e-12);
        assertTrue(Math.abs(t.orientation(new Quaternionf()).dot(qRolled)) > 0.999999f);

        // 2. 专项回归 ①：无四元数 predict(x, y, z) 必须保留按下时当前朝向，绝不跳回单位朝向；
        //    且拖动预测优先于 Sable 跟随
        t.predict(20, 72, 8);
        t.followSubLevel(new WorldPose(12, 69, -3, qRolled));
        t.advance();
        assertEquals(20.0, t.x(0), 1e-12, "drag prediction overrides sub-level follow");
        assertEquals(72.0, t.y(0), 1e-12);
        assertEquals(8.0, t.z(0), 1e-12);
        assertTrue(Math.abs(t.orientation(qRolled).dot(qRolled)) > 0.999999f,
            "position-only predict must keep current orientation, never snap to identity");

        // 3. 结束预测：在跟随态下从预测位滑向当前插值目标
        t.endPrediction(12, 69, -3, qRolled);
        t.advance();
        assertTrue(t.x(0) < 20.0 && t.x(0) > 12.0, "glides from prediction to follow pose");
        for (int i = 0; i < 12; i++) {
            t.followSubLevel(new WorldPose(12, 69, -3, qRolled));
            t.advance();
        }
        assertEquals(12.0, t.x(0), 1e-9, "settles onto interpolated follow pose");

        // 4. 世界锚定面板（clearSubLevelFollow）保留批 2 smoothstep 平滑（含滚转与 snap）
        t.clearSubLevelFollow();
        Quaternionf detachedQ = new Quaternionf().rotateYXZ(-0.3f, 0.2f, 0.75f).normalize();
        t.onAuthorityPose(12.5, 69.5, -2.5, detachedQ, qRolled, false);
        t.advance();
        assertTrue(t.x(12.5) > 12.0 && t.x(12.5) < 12.5, "world-anchored panel retains batch-2 smoothstep");
        for (int i = 0; i < 12; i++) t.advance();
        // 收敛后恢复读取实体上的权威值。 / Once settled, resume reading the entity's authority.
        assertEquals(12.5, t.x(12.5), 1e-6);
        assertTrue(Math.abs(t.orientation(detachedQ).dot(detachedQ)) > 0.9999f);
        assertEquals(13.0, t.x(13.0), 1e-6);
        assertTrue(Math.abs(t.orientation(qRolled).dot(qRolled)) > 0.9999f);

        // 5. snap=true（后来者 StartTracking / 远距重召唤）立即落位不穿墙滑行
        Quaternionf snapQ = new Quaternionf().rotateZ(1.2f).normalize();
        t.onAuthorityPose(-500, 120, 800, snapQ, detachedQ, true);
        assertEquals(-500.0, t.x(0), 1e-9);
        assertEquals(120.0, t.y(0), 1e-9);
        assertEquals(800.0, t.z(0), 1e-9);
        assertTrue(Math.abs(t.orientation(detachedQ).dot(snapQ)) > 0.9999f);
        t.advance();
        assertEquals(-500.0, t.x(0), 1e-9, "snap survives subsequent idle advance");
        t.advance();
        assertEquals(-500.0, t.x(0), 1e-9);
        t.onAuthority(-500, 120, 800, -499, 120, 800);
        for (int i = 0; i < 12; i++) t.advance();
        assertEquals(-499.0, t.x(-499), 1e-9, "new position releases snap");
        t.onAuthorityPose(-500, 120, 800, snapQ, detachedQ, true);
        t.followSubLevel(p1);
        t.advance();
        assertEquals(10.0, t.x(-500), 1e-9, "a resolved anchor takes over from spawn pose");
    }
}
