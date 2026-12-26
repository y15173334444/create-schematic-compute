package io.github.y15173334444.create_schematic_compute.network;

import io.github.y15173334444.create_schematic_compute.compat.ArPanelSableMath.LocalAnchor;
import io.github.y15173334444.create_schematic_compute.compat.ArPanelSableMath.WorldPose;
import io.github.y15173334444.create_schematic_compute.network.ArPanelMoveRules.DragOwners;
import io.github.y15173334444.create_schematic_compute.network.ArPanelMoveRules.DragPose;
import io.github.y15173334444.create_schematic_compute.network.ArPanelMoveRules.MoveRules;
import io.github.y15173334444.create_schematic_compute.network.ArPanelMoveRules.MoveRules.Decision;
import io.github.y15173334444.create_schematic_compute.network.ArPanelMoveRules.MoveRules.Phase;
import io.github.y15173334444.create_schematic_compute.network.ArPanelMoveRules.MoveRules.Verdict;
import io.netty.buffer.Unpooled;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;

/** 拖动协议兼容性和服务端位姿裁定。 / Drag protocol compatibility and server pose validation. */
class ArPanelMovePacketTest {
    private static final int ID = 37;
    private static final Vec3 EYE = new Vec3(20_480_012.125, 65.5, -20_480_014.75);
    private static final Vec3 CENTER = EYE.add(0, 0, 3);

    private static ArPanelMovePacket roundTrip(ArPanelMovePacket sent, int bytes) {
        var buf = Unpooled.buffer();
        try {
            ArPanelMovePacket.CODEC.encode(buf, sent);
            assertEquals(bytes, buf.readableBytes());
            var decoded = ArPanelMovePacket.CODEC.decode(buf);
            assertEquals(sent, decoded);
            assertFalse(buf.isReadable());
            return decoded;
        } finally {
            buf.release();
        }
    }

    private static Verdict check(ArPanelMovePacket packet) {
        return packet.checkTarget(CENTER.x, CENTER.y, CENTER.z, EYE);
    }

    @Test
    void beginAndLegacyPositionPacketsKeepTheirLayoutAndServerOrientation() {
        var begin = roundTrip(ArPanelMovePacket.begin(ID), 26);
        assertEquals(Phase.BEGIN, begin.kind());
        assertEquals(Verdict.OK, check(begin));
        var current = new Quaternionf().rotateZ(0.75f);
        var move = roundTrip(ArPanelMovePacket.move(ID, CENTER.x, CENTER.y, CENTER.z), 26);
        var end = roundTrip(ArPanelMovePacket.end(ID, CENTER.x, CENTER.y, CENTER.z), 26);
        assertEquals(Phase.MOVE, move.kind());
        assertEquals(Phase.END, end.kind());
        for (var packet : List.of(move, end)) {
            assertEquals(Verdict.OK, check(packet));
            assertEquals(current, packet.targetPose(current).orientation());
        }
        assertNull(new ArPanelMovePacket(ID, (byte) 127, 0, 0, 0).kind());
    }

    @Test
    void fullPosesSnapshotAllFourComponentsAndCanRotateInPlace() {
        var input = new Quaternionf().rotateYXZ(0.85f, -0.45f, 1.57f);
        var expected = new Quaternionf(input);
        var move = ArPanelMovePacket.move(ID, CENTER.x, CENTER.y, CENTER.z, input);
        var end = ArPanelMovePacket.end(ID, CENTER.x, CENTER.y, CENTER.z, input);
        input.identity();
        assertEquals(Phase.MOVE, move.kind());
        assertEquals(Phase.END, end.kind());
        for (var packet : List.of(roundTrip(move, 42), roundTrip(end, 42))) {
            assertEquals(Verdict.OK, check(packet));
            var pose = packet.targetPose(new Quaternionf());
            assertEquals(CENTER.x, pose.x());
            assertEquals(CENTER.y, pose.y());
            assertEquals(CENTER.z, pose.z());
            assertEquals(expected, pose.orientation());
        }
    }

    @Test
    void invalidRotationCannotRenewTheLeaseOrLeaveTheHolderLockedOnRelease() {
        var owner = UUID.randomUUID();
        var other = UUID.randomUUID();
        for (var q : List.of(new Quaternionf(0, 0, 0, 0), new Quaternionf(0, 0, 0, 2),
                new Quaternionf(Float.NaN, 0, 0, 1), new Quaternionf(0, Float.POSITIVE_INFINITY, 0, 1),
                new Quaternionf(0, 0, Float.MAX_VALUE, 1))) {
            var move = roundTrip(ArPanelMovePacket.move(ID, CENTER.x, CENTER.y, CENTER.z, q), 42);
            var end = roundTrip(ArPanelMovePacket.end(ID, CENTER.x, CENTER.y, CENTER.z, q), 42);
            assertEquals(Verdict.BAD_COORDS, check(move));
            assertEquals(Verdict.BAD_COORDS, check(end));
            var claims = new DragOwners();
            assertTrue(claims.tryClaim(ID, owner, 0));
            assertEquals(Decision.DROPPED_BAD_TARGET, MoveRules.decide(move.kind(), true, true,
                9, check(move), claims, ID, owner, 500));
            assertFalse(claims.isOwner(ID, owner, DragOwners.STALE_MS + 1));

            assertTrue(claims.tryClaim(ID, owner, 2000));
            assertEquals(Decision.DROPPED_NOT_HOLDER, MoveRules.decide(end.kind(), true, true,
                9, check(end), claims, ID, other, 2100));
            assertTrue(claims.isOwner(ID, owner, 2100));
            assertEquals(Decision.DROPPED_BAD_TARGET, MoveRules.decide(end.kind(), true, true,
                9, check(end), claims, ID, owner, 2200));
            assertEquals(0, claims.size());
        }
    }

    @Test
    void validRotationStillRequiresAValidPositionAndPlayerReach() {
        var q = new Quaternionf().rotateY(0.5f);
        assertEquals(Verdict.BAD_COORDS, check(ArPanelMovePacket.end(ID, Double.NaN, CENTER.y, CENTER.z, q)));
        assertEquals(Verdict.TOO_FAR_FROM_PLAYER,
            check(ArPanelMovePacket.move(ID, EYE.x, EYE.y, EYE.z + 17, q)));
        assertEquals(Verdict.TOO_BIG_STEP,
            check(ArPanelMovePacket.end(ID, EYE.x, EYE.y, EYE.z - 11, q)));
    }

    @Test
    void cancelCarriesNoTargetAndConsumesOnlyTheCurrentHoldersOriginalGrab() {
        var cancel = roundTrip(ArPanelMovePacket.cancel(ID), 2);
        assertEquals(Phase.END, cancel.kind());
        assertEquals(Verdict.OK, check(cancel));
        var claims = new DragOwners();
        var owner = UUID.randomUUID();
        var other = UUID.randomUUID();
        var initial = new Quaternionf().rotateYXZ(1f, 0.8f, 0.6f);
        var expected = new Quaternionf(initial);
        var start = new DragPose(new WorldPose(CENTER.x, CENTER.y, CENTER.z, initial), null);
        initial.identity();
        assertEquals(Decision.GRABBED, MoveRules.decide(Phase.BEGIN, true, true, 9,
            Verdict.OK, claims, ID, owner, 0, start));
        claims.markMoved(ID, owner, 100);
        claims.touch(ID, owner, 600);
        // 玩家已带面板走远，重复 BEGIN 和其他人的取消都不能改写原快照。
        // After walking away with the panel, neither a repeated BEGIN nor another player's cancel can replace the start.
        var later = new DragPose(new WorldPose(CENTER.x + 40, CENTER.y, CENTER.z, initial), null);
        assertEquals(Decision.GRABBED, MoveRules.decide(Phase.BEGIN, true, true, 9,
            Verdict.OK, claims, ID, owner, 700, later));
        assertNull(claims.liveClaim(ID, other, 710));
        assertEquals(Decision.DROPPED_NOT_HOLDER, MoveRules.decide(cancel.kind(), true, true,
            9, check(cancel), claims, ID, other, 710));
        var closing = claims.liveClaim(ID, owner, 720);
        assertNotNull(closing);
        assertTrue(closing.moved());
        assertEquals(Decision.SETTLED, MoveRules.decide(cancel.kind(), true, true,
            9, check(cancel), claims, ID, owner, 720));
        assertNull(claims.liveClaim(ID, owner, 720));
        assertEquals(Decision.DROPPED_NOT_HOLDER, MoveRules.decide(cancel.kind(), true, true,
            9, check(cancel), claims, ID, owner, 730));
        var restore = closing.start().restore(anchor -> fail("unanchored"), pose -> true);
        assertNotNull(restore);
        assertNull(restore.anchor());
        assertEquals(CENTER.x, restore.world().x());
        assertEquals(1f, Math.abs(expected.dot(restore.world().orientation())), 1e-5f);
    }

    @Test
    void dragSnapshotExpiresOnReleaseTimeoutRevocationLogoutAndReset() {
        var owner = UUID.randomUUID();
        var start = new DragPose(new WorldPose(0, 64, 0, new Quaternionf()), null);
        for (var close : List.<Consumer<DragOwners>>of(
                c -> c.release(ID, owner), c -> c.releaseReturningMoved(ID, owner),
                c -> c.sweep(DragOwners.STALE_MS + 1), c -> c.cancel(ID),
                c -> c.releasePlayer(owner, null), DragOwners::clear)) {
            var claims = new DragOwners();
            assertEquals(Decision.GRABBED, MoveRules.decide(Phase.BEGIN, true, true, 9,
                Verdict.OK, claims, ID, owner, 0, start));
            close.accept(claims);
            assertNull(claims.liveClaim(ID, owner, 1));
        }
    }

    @Test
    void cancelFollowsTheOriginalAnchorAndRejectsBlockedOrOutOfWorldTargets() {
        var roll = new Quaternionf().rotateZ(0.75f);
        var anchor = new LocalAnchor(UUID.randomUUID(), 200.125, 63.5, 150.75, roll);
        var start = new DragPose(new WorldPose(CENTER.x, CENTER.y, CENTER.z, roll), anchor);
        roll.identity();
        var moved = new WorldPose(25.125, 67, 200.5, new Quaternionf().rotateZ(0.85f));
        var restore = start.restore(saved -> Optional.of(moved), pose -> true);
        assertNotNull(restore);
        assertEquals(anchor.subLevelUuid(), restore.anchor().subLevelUuid());
        assertEquals(anchor.lx(), restore.anchor().lx());
        assertEquals(1f, Math.abs(new Quaternionf().rotateZ(0.75f).dot(restore.anchor().localOrient())), 1e-5f);
        assertEquals(moved.x(), restore.world().x());
        assertEquals(1f, Math.abs(moved.orientation().dot(restore.world().orientation())), 1e-5f);

        var fallback = start.restore(saved -> Optional.empty(), pose -> true);
        assertNotNull(fallback);
        assertNull(fallback.anchor());
        assertEquals(CENTER.x, fallback.world().x());
        assertNull(start.restore(saved -> Optional.of(moved), pose -> false));
        assertNull(start.restore(saved -> Optional.empty(), pose -> false));
        var outside = new WorldPose(MoveRules.WORLD_EDGE + 1, 64, 0, new Quaternionf());
        assertNull(start.restore(saved -> Optional.of(outside), pose -> fail("must not query a chunk outside the world")));
    }
}
