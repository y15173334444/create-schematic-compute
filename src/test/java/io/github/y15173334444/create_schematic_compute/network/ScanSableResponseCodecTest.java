package io.github.y15173334444.create_schematic_compute.network;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * ScanSableResponsePacket 编解码往返测试。终端 2D 平面需要 Sable 设备的世界坐标，
 * 条目在 {@code subLevelId} 之后补了 {@code worldPos}；往返必须逐字段一致，
 * 字节序断言钉住新字段的位置（尾随）。1.3.0 未发版，不写新旧兼容。
 * CODEC round-trip for ScanSableResponsePacket. The terminal's 2D plane needs each Sable
 * device's world position, so the entry gained {@code worldPos} after {@code subLevelId};
 * the round-trip must match field by field and the byte-order assertion pins the new field
 * at the tail. 1.3.0 is unreleased, so there is no old/new compatibility.
 */
class ScanSableResponseCodecTest {

    private static final String NAME = "\u76d1\u89c6\u5668 \u00b7 \u673a\u5e93\u4e1c\u53e3"; // non-ASCII on purpose
    private static final String CLS = "MonitorBlockEntitySable";

    private static List<SablePacketHelper.SableDeviceEntry> sample() {
        return List.of(
            new SablePacketHelper.SableDeviceEntry(new BlockPos(1, 2, 3), NAME, CLS, 4.5f, 7L,
                new BlockPos(-9, 8, 70)),
            new SablePacketHelper.SableDeviceEntry(new BlockPos(-40, -5, 600), "sensor", "SensorBlockEntitySable",
                12.25f, -99L, new BlockPos(3000, 12, -2)),
            SablePacketHelper.SableDeviceEntry.host(new BlockPos(25_000_001, 10, 5),
                "block.demo.bearing", "左翼 · A", 8.25f, 42L, new BlockPos(3, 74, 5)));
    }

    @Test
    @DisplayName("round-trip preserves every field incl. worldPos")
    void roundTrip() {
        var pkt = new ScanSableResponsePacket(sample());
        ByteBuf buf = Unpooled.buffer();
        try {
            ScanSableResponsePacket.CODEC.encode(buf, pkt);
            var out = ScanSableResponsePacket.CODEC.decode(buf);
            assertEquals(pkt.devices(), out.devices());
            assertEquals(0, buf.readableBytes());
        } finally {
            buf.release();
        }
    }

    @Test
    @DisplayName("worldPos sits at the tail of each entry, after subLevelId")
    void worldPosTrailsEachEntry() {
        var entry = sample().get(0);
        ByteBuf buf = Unpooled.buffer();
        try {
            ScanSableResponsePacket.CODEC.encode(buf, new ScanSableResponsePacket(List.of(entry)));
            int utf8Name = NAME.getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
            // count varint + localPos + name + class + float + long + worldPos
            int expected = 1 + 8 + (1 + utf8Name) + (1 + CLS.length()) + 4 + 8 + 8;
            assertEquals(expected, buf.readableBytes());
            buf.skipBytes(expected - 8);
            assertEquals(new BlockPos(-9, 8, 70), BlockPos.STREAM_CODEC.decode(buf));
            assertEquals(0, buf.readableBytes());
        } finally {
            buf.release();
        }
    }

    @Test
    @DisplayName("an empty scan round-trips as an empty list")
    void emptyList() {
        ByteBuf buf = Unpooled.buffer();
        try {
            ScanSableResponsePacket.CODEC.encode(buf, new ScanSableResponsePacket(List.of()));
            assertTrue(ScanSableResponsePacket.CODEC.decode(buf).devices().isEmpty());
        } finally {
            buf.release();
        }
    }
}
