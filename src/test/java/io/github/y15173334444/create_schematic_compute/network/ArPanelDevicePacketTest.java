package io.github.y15173334444.create_schematic_compute.network;

import io.github.y15173334444.create_schematic_compute.graph.ScopedNode;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** AR 设备包的白名单、开屏隔离与按组同步。 / AR device payload whitelist, opening isolation and group updates. */
class ArPanelDevicePacketTest {
    private static final BlockPos POS = new BlockPos(-20_480_019, 70, 20_480_002);
    private static final UUID PANEL = new UUID(44, 33);

    private static RadarSettingsPacket scan(boolean players) {
        return new RadarSettingsPacket(POS, 96, 1, players, false, true, 0, false, 42.5f);
    }

    private static ArPanelDevicePacket packet(CustomPacketPayload value) {
        return new ArPanelDevicePacket(POS, 534, PANEL, 982, value);
    }

    @Test
    void allFourSettingsRoundTripWithoutALocalDeviceOrGraph() {
        List<CustomPacketPayload> settings = List.of(
            scan(true),
            new RadarVisualSettingsPacket(POS, 1, 4, -2.5f, 0f, 1.5f),
            new MonitorSettingsPacket(POS, 4f, 7.5f, -1f, 2f, 0f, 5f, 30f, 44f, true, 3.5f),
            new AmplifierSettingsPacket(POS, -1),
            new AmplifierSettingsPacket(POS, 530),
            new AmplifierSettingsPacket(POS, ScopedNode.key(900, 530)));
        var received = new ArrayList<ArPanelDevicePacket>();
        var old = ArPanelDeviceSyncPacket.clientHandler;
        var buf = Unpooled.buffer();
        try {
            ArPanelDeviceSyncPacket.clientHandler = packet -> {
                assertEquals(Direction.WEST, packet.facing());
                received.add(packet.update());
            };
            for (var setting : settings) {
                var sent = packet(setting);
                ArPanelDevicePacket.CODEC.encode(buf, sent);
                var submission = ArPanelDevicePacket.CODEC.decode(buf);
                assertEquals(sent, submission);
                assertFalse(buf.isReadable());
                ArPanelDeviceSyncPacket.CODEC.encode(buf, new ArPanelDeviceSyncPacket(submission, Direction.WEST));
                ArPanelDeviceSyncPacket.CODEC.decode(buf).dispatch();
                assertFalse(buf.isReadable());
            }
            var spectator = new ArPanelDevicePacket(POS, 534, PANEL, 0, scan(false));
            new ArPanelDeviceSyncPacket(spectator, Direction.WEST).dispatch();
            var partial = packet(new RadarVisualSettingsPacket(POS, null, 15, null, 8.25f, null));
            ArPanelDevicePacket.CODEC.encode(buf, partial);
            assertEquals(partial, ArPanelDevicePacket.CODEC.decode(buf), "visual deltas are allowed on submission");
            new ArPanelDeviceSyncPacket(partial, Direction.WEST).dispatch();
            assertEquals(settings.stream().map(ArPanelDevicePacketTest::packet).toList(), received);
        } finally {
            buf.release();
            ArPanelDeviceSyncPacket.clientHandler = old;
        }
    }

    @Test
    void rejectsMismatchedCoordinatesUnrelatedPayloadsAndUnknownWireTags() {
        assertThrows(IllegalArgumentException.class, () -> packet(new AmplifierSettingsPacket(POS.above(), 8)));
        assertThrows(IllegalArgumentException.class, () -> packet(new BlueprintTogglePacket(POS, false)));
        var buf = Unpooled.buffer();
        try {
            ByteBufCodecs.VAR_INT.encode(buf, 534);
            UUIDUtil.STREAM_CODEC.encode(buf, PANEL);
            ByteBufCodecs.VAR_INT.encode(buf, 982);
            buf.writeByte(4);
            RadarSettingsPacket.CODEC.encode(buf, scan(true));
            assertThrows(DecoderException.class, () -> ArPanelDevicePacket.CODEC.decode(buf));
        } finally {
            buf.release();
        }
    }

    @Test
    void eachOpeningReceivesBothRadarGroupsThenOnlyChangesIncludingRapidReversals() {
        var alice = new ArPanelDeviceSyncPacket.Sent();
        var bob = new ArPanelDeviceSyncPacket.Sent();
        var visual = new RadarVisualSettingsPacket(POS, 1, 4, -2.5f, 0f, 1.5f);
        for (var sent : List.of(alice, bob)) {
            assertTrue(sent.update(scan(true), null));
            assertTrue(sent.update(visual, null));
            assertFalse(sent.update(scan(true), null));
            assertFalse(sent.update(visual, null));
        }
        assertTrue(alice.update(scan(false), scan(false)));
        assertFalse(alice.update(visual, scan(false)));
        assertTrue(alice.update(scan(true), scan(true)));
        assertFalse(alice.update(scan(true), null));
        assertFalse(bob.update(scan(true), null));
        var other = new RadarVisualSettingsPacket(POS, 1, 5, -2.5f, 0f, 1.5f);
        assertTrue(alice.update(other, null));
        assertTrue(bob.update(other, null));
        assertFalse(bob.update(scan(true), null));
        assertTrue(new ArPanelDeviceSyncPacket.Sent().update(other, null), "reopen always gets current values");
    }

    @Test
    void rejectedRapidScansCoalesceToOneCorrectionAfterTheRateBurst() {
        var sent = new ArPanelDeviceSyncPacket.Sent();
        var visual = new RadarVisualSettingsPacket(POS, 1, 4, -2.5f, 0f, 1.5f);
        var policy = C2SPacketRateGuard.AR_PANEL_DEVICE;
        var guard = new C2SPacketRateGuard(() -> 0L);
        var type = ArPanelDevicePacket.TYPE.id().getPath();
        assertTrue(sent.update(scan(true), null));
        assertTrue(sent.update(visual, null));
        for (int i = 0; i < policy.burstTokens(); i++) {
            assertEquals(C2SPacketRateGuard.Verdict.ALLOWED, guard.check("alice", type, policy));
        }
        for (int i = 0; i < 25; i++) {
            assertEquals(C2SPacketRateGuard.Verdict.REJECTED, guard.check("alice", type, policy));
            sent.invalidateScan();
        }
        assertEquals(C2SPacketRateGuard.Verdict.ALLOWED, guard.check("bob", type, policy));
        assertTrue(sent.update(scan(true), null));
        assertFalse(sent.update(visual, null));
        assertFalse(sent.update(scan(true), null));
    }

    @Test
    void rejectedPickCorrectsTheSenderWithoutPeriodicRetransmission() {
        var sent = new ArPanelDeviceSyncPacket.Sent();
        var authoritative = new AmplifierSettingsPacket(POS, -1);
        assertTrue(sent.update(authoritative, null));
        assertFalse(sent.update(authoritative, null));
        assertTrue(sent.update(authoritative, new AmplifierSettingsPacket(POS, 12)));
        assertFalse(sent.update(authoritative, null));
        assertTrue(sent.update(new AmplifierSettingsPacket(POS, 3), null));
    }

    @Test
    void nonFiniteScreenGeometryCannotBeApplied() {
        float[] fields = {4, 2, 0, 0, -1, 45, 90, -45, 2};
        assertTrue(monitor(fields).finite());
        for (int i = 0; i < fields.length; i++) {
            for (float bad : new float[]{Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY}) {
                float[] copy = fields.clone();
                copy[i] = bad;
                assertFalse(monitor(copy).finite(), "field " + i);
            }
        }
    }

    private static MonitorSettingsPacket monitor(float[] f) {
        return new MonitorSettingsPacket(POS, f[0], f[1], f[2], f[3], f[4], f[5], f[6], f[7], false, f[8]);
    }

    @Test
    void regularAmplifierSyncKeepsOwnerAndNode() {
        var buf = Unpooled.buffer();
        try {
            var msg = new AmplifierSettingsPacket.Sync(new AmplifierSettingsPacket(POS, ScopedNode.key(3, 2)));
            AmplifierSettingsPacket.Sync.CODEC.encode(buf, msg);
            assertEquals(msg, AmplifierSettingsPacket.Sync.CODEC.decode(buf));
            assertFalse(buf.isReadable());
        } finally {
            buf.release();
        }
    }
}
