package io.github.y15173334444.create_schematic_compute.network;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.StreamCodec;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RadarVisualSettingsPacketTest {
    private static final BlockPos POS = new BlockPos(-25, 64, 999);

    @Test
    void scanCodecCarriesNoVisualSettings() {
        var scan = new RadarSettingsPacket(POS, 88, 1, true, false, true, 0, false, 28.5f);
        assertRoundTrip(RadarSettingsPacket.CODEC, scan, 28);
    }

    @Test
    void visualCodecsSendOnlyPresentFieldsAndKeepExactOffsets() {
        var delta = new RadarVisualSettingsPacket(POS, null, 32, -0.0f, null, -1.2345678f);
        assertRoundTrip(RadarVisualSettingsPacket.CODEC, delta, 21);
        assertRoundTrip(RadarVisualSyncPacket.CODEC, new RadarVisualSyncPacket(delta), 21);
        assertRoundTrip(RadarVisualSettingsPacket.CODEC,
            new RadarVisualSettingsPacket(POS, 1, null, null, null, null), 13);
    }

    @Test
    void serverDeltaClampsStyleAndScaleWithoutChangingOtherFields() {
        var requested = new RadarVisualSettingsPacket(POS, 7, -4, null, null, Float.MAX_VALUE);
        var delta = requested.changesAgainst(0, 4, 11f, 22f, 33f);
        assertEquals(new RadarVisualSettingsPacket(POS, 1, 1, null, null, Float.MAX_VALUE), delta);
        assertEquals(new RadarVisualSettingsPacket(POS, null, null, null, null, null),
            requested.changesAgainst(1, 1, 11f, 22f, Float.MAX_VALUE));
    }

    @Test
    void serverDeltaIgnoresNonFiniteOffsetsButKeepsValidIndependentChanges() {
        var requested = new RadarVisualSettingsPacket(POS, null, 100, Float.NaN, Float.POSITIVE_INFINITY, -0.0f);
        var delta = requested.changesAgainst(0, 4, 11f, 22f, 0.0f);
        assertEquals(new RadarVisualSettingsPacket(POS, null, 32, null, null, -0.0f), delta);
    }

    @Test
    void visualCodecRejectsUnknownMaskBits() {
        ByteBuf buf = Unpooled.buffer();
        try {
            BlockPos.STREAM_CODEC.encode(buf, POS);
            buf.writeByte(32);
            assertThrows(DecoderException.class, () -> RadarVisualSettingsPacket.CODEC.decode(buf));
        } finally {
            buf.release();
        }
    }

    private static <T> void assertRoundTrip(StreamCodec<ByteBuf, T> codec, T payload, int size) {
        ByteBuf buf = Unpooled.buffer();
        try {
            codec.encode(buf, payload);
            assertEquals(size, buf.readableBytes());
            assertEquals(payload, codec.decode(buf));
            assertFalse(buf.isReadable());
        } finally {
            buf.release();
        }
    }
}
