package io.github.y15173334444.create_schematic_compute.network;

import io.github.y15173334444.create_schematic_compute.network.GraphDragStreamPacket.Entry;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 拖动临场流批 1 的协议与预算钉子：codec 往返（两种条目种类 + S→C 包装）、P0-1 先校验后分配
 * （条目数声明超限/负数 → DecoderException 断连接，绝不按声明值分配）、DRAG_STREAM 加权桶
 * （小包每秒 24 个，满包每秒 10 个，持续超限仍会断开）。
 * Batch-1 pins for the drag presence stream: codec round-trip (both entry kinds + the S2C
 * wrapper), the P0-1 validate-before-allocate clamp (over-limit/negative declared counts →
 * DecoderException drops the connection, never allocated at the declared length), and the
 * weighted DRAG_STREAM bucket (24 small or 10 full packets/s, sustained floods still disconnect).
 */
class GraphDragStreamPacketTest {

    private static final BlockPos POS = new BlockPos(12, 64, -34);
    private static final UUID ACTOR = UUID.fromString("00000000-0000-0000-0000-0000000042a0");

    @Test
    @DisplayName("codec round-trips both entry kinds / codec 往返两种条目种类")
    void codecRoundTrip() {
        var pkt = new GraphDragStreamPacket(POS, ACTOR, -1, List.of(
            Entry.pos(7, 12.5f, -3.25f),
            Entry.commentSize(9, 400f, 300f),
            Entry.pos(1024, 0.125f, 2048f)));
        var buf = Unpooled.buffer();
        GraphDragStreamPacket.CODEC.encode(buf, pkt);
        var out = GraphDragStreamPacket.CODEC.decode(buf);

        assertEquals(POS, out.pos());
        assertEquals(ACTOR, out.player());
        assertEquals(-1, out.ownerNodeId());
        assertEquals(3, out.entries().size());
        assertEquals(Entry.pos(7, 12.5f, -3.25f), out.entries().get(0));
        assertEquals(Entry.commentSize(9, 400f, 300f), out.entries().get(1));
        assertEquals(Entry.pos(1024, 0.125f, 2048f), out.entries().get(2));
        assertEquals(GraphDragStreamPacket.KIND_NODE_POS, out.entries().get(0).kind());
        assertEquals(GraphDragStreamPacket.KIND_COMMENT_SIZE, out.entries().get(1).kind());
        assertTrue(buf.readableBytes() == 0, "buffer fully consumed");
    }

    @Test
    @DisplayName("S2C wrapper shares the codec verbatim / S→C 包装与 C2S 编解码逐字同源")
    void syncWrapperRoundTrip() {
        var pkt = new GraphDragStreamPacket(POS, ACTOR, 5, List.of(Entry.pos(3, 1f, 2f)));
        var buf = Unpooled.buffer();
        GraphDragStreamSyncPacket.CODEC.encode(buf, new GraphDragStreamSyncPacket(pkt));
        var out = GraphDragStreamSyncPacket.CODEC.decode(buf);
        assertEquals(pkt, out.inner());
    }

    @Test
    @DisplayName("P0-1: over-limit declared count throws, never allocated / P0-1：声明超限抛异常，绝不按声明分配")
    void decodeRejectsOverLimitCount() {
        var b = new FriendlyByteBuf(Unpooled.buffer());
        b.writeBlockPos(POS);
        b.writeLong(1L);
        b.writeLong(2L);
        b.writeVarInt(-1);
        b.writeVarInt(GraphDragStreamPacket.MAX_ENTRIES_PER_PACKET + 1);
        var ex = assertThrows(io.netty.handler.codec.DecoderException.class,
            () -> GraphDragStreamPacket.CODEC.decode(b));
        assertTrue(ex.getMessage().contains("entries count out of bounds"));
    }

    @Test
    @DisplayName("P0-1: negative declared count throws / P0-1：负数声明抛异常")
    void decodeRejectsNegativeCount() {
        var b = new FriendlyByteBuf(Unpooled.buffer());
        b.writeBlockPos(POS);
        b.writeLong(1L);
        b.writeLong(2L);
        b.writeVarInt(-1);
        b.writeVarInt(-1);
        assertThrows(io.netty.handler.codec.DecoderException.class,
            () -> GraphDragStreamPacket.CODEC.decode(b));
    }

    @Test
    @DisplayName("512 条正好在限内（图容量 1024 靠旋转续传分两窗）/ exactly 512 entries decode fine")
    void decodeAcceptsExactlyAtCap() {
        var es = new java.util.ArrayList<Entry>();
        for (int i = 0; i < GraphDragStreamPacket.MAX_ENTRIES_PER_PACKET; i++) es.add(Entry.pos(i, i, i));
        var buf = Unpooled.buffer();
        GraphDragStreamPacket.CODEC.encode(buf, new GraphDragStreamPacket(POS, ACTOR, -1, es));
        var out = GraphDragStreamPacket.CODEC.decode(buf);
        assertEquals(GraphDragStreamPacket.MAX_ENTRIES_PER_PACKET, out.entries().size());
    }

    @Test
    @DisplayName("按每秒 5120 条限速，超大选区按满包计算 / Cap at 5120 entries/s, rotating one full batch per update")
    void rateTracksSelectionSize() {
        assertEquals(512, GraphDragStreamPacket.MAX_ENTRIES_PER_PACKET);
        assertEquals(24, GraphDragStreamPacket.updatesPerSecond(0));
        assertEquals(24, GraphDragStreamPacket.updatesPerSecond(1));
        assertEquals(24, GraphDragStreamPacket.updatesPerSecond(213));
        assertEquals(23, GraphDragStreamPacket.updatesPerSecond(214));
        assertEquals(20, GraphDragStreamPacket.updatesPerSecond(256));
        assertEquals(10, GraphDragStreamPacket.updatesPerSecond(512));
        assertEquals(10, GraphDragStreamPacket.updatesPerSecond(1024));
        for (int size = 1; size <= 512; size++) {
            int rate = GraphDragStreamPacket.updatesPerSecond(size);
            assertTrue(rate * size <= 5120);
            assertTrue(rate == 24 || (rate + 1) * size > 5120);
        }
    }

    private static GraphDragStreamPacket packet(int size) {
        return new GraphDragStreamPacket(POS, ACTOR, -1, Collections.nCopies(size, Entry.pos(1, 1f, 2f)));
    }

    private static C2SPacketRateGuard.Verdict check(C2SPacketRateGuard guard, GraphDragStreamPacket packet) {
        return guard.check("p", "graph_drag_stream", C2SPacketRateGuard.DRAG_STREAM, packet.rateLimitCost());
    }

    @Test
    @DisplayName("满包突发 20 后拒绝，每秒回填 10 / Allow a burst of 20 full packets, then 10 per second")
    void dragStreamBucketBurstAndRefill() {
        long[] t = {0L};
        var guard = new C2SPacketRateGuard(() -> t[0]);
        var full = packet(512);
        for (int i = 0; i < 20; i++)
            assertEquals(C2SPacketRateGuard.Verdict.ALLOWED, check(guard, full));
        assertEquals(C2SPacketRateGuard.Verdict.REJECTED, check(guard, full));
        assertEquals(C2SPacketRateGuard.Verdict.REJECTED, check(guard, packet(1)));
        assertEquals(C2SPacketRateGuard.Verdict.REJECTED, check(guard, packet(0)));
        // 1 秒后回填 10 个令牌：恰好放行 10 个再拒。 / One second later 10 tokens refilled:
        // exactly 10 more pass, then reject again.
        t[0] += 1_000_000_000L;
        for (int i = 0; i < 10; i++)
            assertEquals(C2SPacketRateGuard.Verdict.ALLOWED, check(guard, full));
        assertEquals(C2SPacketRateGuard.Verdict.REJECTED, check(guard, full));
    }

    @Test
    @DisplayName("小包能用足两秒突发并按秒回填 / Small packets can use the full two-second burst and refill")
    void fractionalTokenCostsDoNotLoseTheLastPacket() {
        long[] t = {0L};
        var guard = new C2SPacketRateGuard(() -> t[0]);
        var small = packet(1);
        for (int i = 0; i < 48; i++)
            assertEquals(C2SPacketRateGuard.Verdict.ALLOWED, check(guard, small));
        assertEquals(C2SPacketRateGuard.Verdict.REJECTED, check(guard, small));
        t[0] += 1_000_000_000L;
        for (int i = 0; i < 24; i++)
            assertEquals(C2SPacketRateGuard.Verdict.ALLOWED, check(guard, small));
        assertEquals(C2SPacketRateGuard.Verdict.REJECTED, check(guard, small));
    }

    @Test
    @DisplayName("按采样率发送，服务器分批收包不丢帧 / Legitimate drags survive batched delivery at each cadence")
    void legitimateDraggerIsNeverRejected() {
        long[] t = {0L};
        var guard = new C2SPacketRateGuard(() -> t[0]);
        for (int size : new int[]{1, 213, 214, 256, 512}) {
            var pkt = packet(size);
            int rate = GraphDragStreamPacket.updatesPerSecond(size);
            // 模拟网络抖动，按 250ms 成批交付，每种包持续一分钟。
            // Simulate jitter by delivering in 250 ms batches for one minute at each size.
            long start = t[0];
            for (int i = 0; i < 60 * rate; i++) {
                t[0] = start + (i * 4 / rate) * 250_000_000L;
                assertEquals(C2SPacketRateGuard.Verdict.ALLOWED, check(guard, pkt),
                    "size=" + size + ", frame=" + i);
            }
            t[0] = start + 60_000_000_000L;
        }
    }

    @Test
    @DisplayName("满包冒用小包速率和持续小包洪泛都会断开 / Full packets at 24/s and small packet floods disconnect")
    void sustainedFloodStillDisconnects() {
        assertFloodDisconnects(512, 24, 4);
        assertFloodDisconnects(512, 50, 2);
        assertFloodDisconnects(1, 50, 4);
        assertFloodDisconnects(0, 50, 4);
    }

    private static void assertFloodDisconnects(int size, int rate, int seconds) {
        long[] t = {0L};
        var guard = new C2SPacketRateGuard(() -> t[0]);
        var pkt = packet(size);
        for (int i = 0; i < seconds * rate; i++) {
            t[0] = i * 1_000_000_000L / rate;
            if (check(guard, pkt) == C2SPacketRateGuard.Verdict.DISCONNECT) return;
        }
        fail("No disconnect for size=" + size + ", rate=" + rate);
    }
}
