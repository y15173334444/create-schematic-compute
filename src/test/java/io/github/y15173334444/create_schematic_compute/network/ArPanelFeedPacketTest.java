package io.github.y15173334444.create_schematic_compute.network;

import io.github.y15173334444.create_schematic_compute.network.ArPanelBroadcast.Latest;
import io.github.y15173334444.create_schematic_compute.network.ArPanelViewPacket.Kind;
import io.github.y15173334444.create_schematic_compute.network.ArPanelViewPacket.View;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.VarInt;
import net.minecraft.network.codec.StreamCodec;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static io.github.y15173334444.create_schematic_compute.network.ArPanelBroadcast.Latest.Result.*;
import static org.junit.jupiter.api.Assertions.*;

class ArPanelFeedPacketTest {
    private static final UUID PANEL = new UUID(23, 12);
    private static final ArPanelCamera CAMERA = new ArPanelCamera(34, -11.25f, 12, 1.5f);

    private static <T> T roundTrip(StreamCodec<ByteBuf, T> codec, T packet) {
        var buf = Unpooled.buffer();
        try {
            codec.encode(buf, packet);
            assertTrue(buf.readableBytes() < 32 * 1024);
            T decoded = codec.decode(buf);
            assertFalse(buf.isReadable());
            return decoded;
        } finally {
            buf.release();
        }
    }

    @Test
    void allModesAndCameraOnlyPacketsRoundTrip() {
        for (var mode : ArPanelFeedPacket.Mode.values()) {
            var packet = new ArPanelFeedPacket(15, PANEL, 45L, 31, mode, "Operator", CAMERA);
            assertEquals(packet, roundTrip(ArPanelFeedPacket.CODEC, packet));
        }
        var upload = new ArPanelPublishPacket(31, new ArPanelViewPacket(15, PANEL, 45L, CAMERA, null));
        assertEquals(upload, roundTrip(ArPanelPublishPacket.CODEC, upload));
    }

    @Test
    void onlySpectatorLiveFeedsBlockNewOpenings() {
        for (var mode : ArPanelFeedPacket.Mode.values()) {
            var observer = new ArPanelFeedPacket(15, PANEL, 45, 0, mode, "Alice", CAMERA);
            var opener = new ArPanelFeedPacket(15, PANEL, 45, 31, mode, "Alice", CAMERA);
            assertEquals(mode == ArPanelFeedPacket.Mode.LIVE, observer.occupiedByOther());
            assertFalse(opener.occupiedByOther());
        }
    }

    @Test
    void fullViewLeavesRoomForPacketHeadersAndNoSessionOnDownlink() {
        for (var kind : Kind.values()) {
            var data = new byte[ArPanelViewPacket.MAX_BYTES];
            data[data.length - 1] = 31;
            var view = new View(8192, 1, 0, 1, kind, Integer.MAX_VALUE, data);
            var packet = new ArPanelViewPacket(15, PANEL, 45L, CAMERA, view);
            var copy = roundTrip(ArPanelPublishPacket.CODEC, new ArPanelPublishPacket(Integer.MAX_VALUE, packet));
            assertEquals(Integer.MAX_VALUE, copy.sessionId());
            var received = roundTrip(ArPanelViewPacket.CODEC, copy.view());
            assertEquals(PANEL, received.panelUuid());
            assertEquals(15, received.panelId());
            assertEquals(45, received.epoch());
            assertEquals(CAMERA, received.camera());
            assertTrue(view.sameContent(received.view()));
            assertEquals(0f, received.view().u());
            assertEquals(1f, received.view().v());
            assertArrayEquals(data, received.view().details());
        }
    }

    @Test
    void packetsRejectInvalidCanvasCursorRevisionDataAndSubscriptions() {
        var empty = new byte[0];
        for (int dim : new int[]{-1, 0, 8193}) {
            assertThrows(IllegalArgumentException.class, () -> new View(dim, 1, 0, 0, Kind.NBS, 1, empty));
            assertThrows(IllegalArgumentException.class, () -> new View(1, dim, 0, 0, Kind.NBS, 1, empty));
        }
        for (float coord : new float[]{-1, -0.1f, 1.01f, Float.NaN, Float.POSITIVE_INFINITY}) {
            assertThrows(IllegalArgumentException.class, () -> new View(1, 1, coord, 0, Kind.NBS, 1, empty));
            assertThrows(IllegalArgumentException.class, () -> new View(1, 1, 0, coord, Kind.NBS, 1, empty));
        }
        assertThrows(IllegalArgumentException.class, () -> new View(1, 1, 0, 0, Kind.GRAPH, 0, empty));
        assertThrows(IllegalArgumentException.class, () -> new View(1, 1, 0, 0, Kind.GRAPH, -1, empty));
        assertThrows(IllegalArgumentException.class, () -> new View(1, 1, 0, 0, Kind.PIXEL, 1,
            new byte[ArPanelViewPacket.MAX_BYTES + 1]));
        var interest = new ArPanelWatchPacket(Collections.nCopies(16, PANEL));
        assertEquals(interest, roundTrip(ArPanelWatchPacket.CODEC, interest));
        var buf = Unpooled.buffer();
        try {
            buf.writeByte(17);
            assertThrows(DecoderException.class, () -> ArPanelWatchPacket.CODEC.decode(buf));
        } finally {
            buf.release();
        }
    }

    private static ArPanelViewPacket packet(int rev, byte... data) {
        return new ArPanelViewPacket(15, PANEL, 45L, CAMERA, new View(427, 240, -1, -1, Kind.NBS, rev, data));
    }

    @Test
    void heartbeatHasNoDetailsAndWireLengthsAreBounded() {
        var buf = Unpooled.buffer();
        try {
            ArPanelViewPacket.CODEC.encode(buf, packet(1));
            int length = buf.readableBytes();
            assertTrue(length < 80);
            var pulse = ArPanelViewPacket.CODEC.decode(buf);
            assertEquals(-1f, pulse.view().u());
            assertEquals(-1f, pulse.view().v());
            assertEquals(0, pulse.view().details().length);
            // 末尾依次为模式、单字节版本号、空详情长度。
            // The last three bytes are kind, one-byte revision and an empty details length.
            buf.readerIndex(0).setByte(length - 3, 255);
            assertThrows(IllegalArgumentException.class, () -> ArPanelViewPacket.CODEC.decode(buf));
            buf.clear();
            ArPanelViewPacket.CODEC.encode(buf, packet(1));
            buf.writerIndex(length - 1);
            VarInt.write(buf, ArPanelViewPacket.MAX_BYTES + 1);
            assertThrows(DecoderException.class, () -> ArPanelViewPacket.CODEC.decode(buf));
        } finally {
            buf.release();
        }
    }

    @Test
    void lateSubscribersAndMissedDeliveriesCatchUpWithoutResendingDetailsToOtherViewers() {
        var latest = new Latest();
        var draft = packet(5, (byte) 42);
        assertEquals(ACCEPT, latest.update(draft, 1));
        var cursor = new ArPanelViewPacket(15, PANEL, 45, ArPanelCamera.DEFAULT,
            new View(427, 240, .75f, .125f, Kind.NBS, 5, new byte[0]));
        assertEquals(ACCEPT, latest.update(cursor, 2));
        assertNull(latest.forViewer(5, true, 3), "unchanged renewal");
        assertEquals(0, latest.forViewer(5, false, 3).view().details().length, "cursor only");
        var late = latest.forViewer(0, true, 3);
        assertEquals(cursor.camera(), late.camera());
        assertEquals(.75f, late.view().u());
        assertEquals(.125f, late.view().v());
        assertArrayEquals(draft.view().details(), late.view().details());
        assertSame(late, latest.forViewer(4, false, 3), "previously throttled viewer");
        assertNull(latest.forViewer(0, true, 2 + ArPanelViewPacket.STALE_NS), "stale state");
    }

    @Test
    void revisionCannotBeReboundOrRolledBackAndLostUploadsCanRecover() {
        var latest = new Latest();
        assertEquals(NEED_DETAILS, latest.update(packet(3), 0));
        var draft = packet(3, (byte) 1);
        assertEquals(ACCEPT, latest.update(draft, 1));
        for (var wrong : new View[]{
            new View(428, 240, -1, -1, Kind.NBS, 3, new byte[0]),
            new View(427, 241, -1, -1, Kind.NBS, 3, new byte[0]),
            new View(427, 240, -1, -1, Kind.PIXEL, 3, new byte[0]),
            packet(3, (byte) 2).view(), packet(2, (byte) 1).view(), packet(2).view()}) {
            assertEquals(IGNORE, latest.update(new ArPanelViewPacket(15, PANEL, 45, ArPanelCamera.DEFAULT, wrong), 2));
            assertSame(draft, latest.forViewer(0, true, 3));
        }
        assertEquals(NEED_DETAILS, latest.update(packet(5), 4));
        assertNull(latest.forViewer(0, true, 5));
        assertEquals(IGNORE, latest.update(draft, 5));
        assertEquals(ACCEPT, latest.update(packet(5, (byte) 7), 6));
        latest.clear();
        assertNull(latest.forViewer(0, true, 7));
        assertEquals(IGNORE, latest.update(packet(5, (byte) 7), 8), "old data after resubscription");
        assertEquals(ACCEPT, latest.update(packet(6, (byte) 3), 8));
        assertEquals(NEED_DETAILS, latest.update(packet(7), 9));
        latest.clear();
        assertEquals(IGNORE, latest.update(packet(7, (byte) 4), 10), "repair after the last watcher left");
        assertEquals(ACCEPT, latest.update(packet(8, (byte) 5), 11));
    }

    private static void assertUploadAllowed(C2SPacketRateGuard guard) {
        assertEquals(C2SPacketRateGuard.Verdict.ALLOWED,
            guard.check("operator", "ar_panel_publish", C2SPacketRateGuard.AR_PANEL_PUBLISH));
    }

    @Test
    void sustainedUpdatesLeaveRoomForCameraRefreshAndClosing() {
        var clock = new AtomicLong();
        var guard = new C2SPacketRateGuard(clock::get);
        for (int i = 0; i < 300; i++) {
            assertUploadAllowed(guard);
            if (i % 3 == 0) assertUploadAllowed(guard);
            clock.addAndGet(1_000_000_000L / ArPanelViewPacket.UPDATES_PER_SECOND);
        }
        assertUploadAllowed(guard);
    }

    @Test
    void everyUpdateSurvivesTwentyTickBatchingAndNetworkJitter() {
        assertEquals(24, ArPanelViewPacket.UPDATES_PER_SECOND);
        var clock = new AtomicLong();
        var guard = new C2SPacketRateGuard(clock::get);
        var updates = new ArPanelBroadcast.UpdateBudget();
        int sent = 0;
        for (int tick = 1; tick <= 60 * 20; tick++) {
            // 每两秒延迟两个 tick 的包，与下一批同时处理。
            // Every two seconds, delay two ticks of uploads and process them with the next batch.
            clock.set((tick + Math.max(0, 2 - tick % 40)) * 50_000_000L);
            while (sent < tick * 24 / 20) {
                assertUploadAllowed(guard);
                assertTrue(updates.allow(clock.get()), "relay at tick " + tick);
                sent++;
            }
            if (tick % 6 == 0) assertUploadAllowed(guard);  // 单独视角 / separate camera
            if (tick % 20 == 0) assertUploadAllowed(guard); // 补发 / resync
        }
        assertEquals(60 * 24, sent);
        assertUploadAllowed(guard); // 关屏 / closing
    }

    @Test
    void aPauseBanksOnlySixUpdatesAndFloodingCannotRaiseTheSustainedRate() {
        var updates = new ArPanelBroadcast.UpdateBudget();
        assertTrue(updates.allow(0));
        long resumed = 60_000_000_000L;
        for (int i = 0; i < 6; i++) assertTrue(updates.allow(resumed));
        assertFalse(updates.allow(resumed));
        int relayed = 0;
        for (int ms = 1; ms <= 10_000; ms++) {
            if (updates.allow(resumed + ms * 1_000_000L)) relayed++;
        }
        assertEquals(240, relayed);
    }

    @Test
    void multiplePanelsAndHeartbeatsShareOneMiBPerViewer() {
        assertEquals(28 * 1024, ArPanelViewPacket.MAX_BYTES);
        var budget = new ArPanelBroadcast.Budget();
        var first = packet(1, new byte[ArPanelViewPacket.MAX_BYTES]);
        var second = new ArPanelViewPacket(16, new UUID(23, 13), 46L, CAMERA, first.view());
        for (int i = 0; i < 24; i++) assertTrue(budget.allowView(0, first));
        for (int i = 0; i < 12; i++) assertTrue(budget.allowView(0, second));
        assertFalse(budget.allowView(0, second));
        int remaining = 1024 * 1024 - 36 * (ArPanelViewPacket.MAX_BYTES + 80);
        assertTrue(budget.allowView(0, packet(2, new byte[remaining - 80])));
        assertFalse(budget.allowView(999_999_999L, packet(2)));
        assertTrue(budget.allowView(1_000_000_000L, second));
    }

    @Test
    void resyncRequestsRemainLimitedToOnePerSecond() {
        var budget = new ArPanelBroadcast.Budget();
        assertTrue(budget.allow(2_000_000_000L, 1, 1));
        assertFalse(budget.allow(2_999_999_999L, 1, 1));
        assertTrue(budget.allow(3_000_000_000L, 1, 1));
        assertFalse(budget.allow(3_000_000_000L, 1, 1));
    }
}
