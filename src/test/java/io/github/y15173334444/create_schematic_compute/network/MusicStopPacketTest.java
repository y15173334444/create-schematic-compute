package io.github.y15173334444.create_schematic_compute.network;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** 停止包与音符包使用同一世界时钟。 / Stop and note packets use the same world clock. */
class MusicStopPacketTest {
    @Test
    void roundTripPreservesSpeakerAndLongGameTick() {
        var buf = Unpooled.buffer();
        try {
            var packet = new MusicStopPacket(new BlockPos(-21, 64, 153), (1L << 36) + 17);
            MusicStopPacket.CODEC.encode(buf, packet);
            assertEquals(packet, MusicStopPacket.CODEC.decode(buf));
            assertFalse(buf.isReadable());
        } finally {
            buf.release();
        }
    }
}
