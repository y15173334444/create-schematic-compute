package io.github.y15173334444.create_schematic_compute.network;

import io.github.y15173334444.create_schematic_compute.graph.BlockNodeAllowances;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** 远程图传输的往返、隔离与上界。 / Remote graph round trips, isolation and bounds. */
class ArPanelGraphPacketTest {
    private static final BlockPos POS = new BlockPos(4096, 70, -81);
    private static final ResourceLocation DIM = ResourceLocation.parse("minecraft:overworld");
    private static final UUID PANEL = new UUID(2, 4);

    @Test
    void snapshotRestoresNestedGraphPermissionsAndRuntimeWithoutABlockEntity() throws IOException {
        var graph = new NodeGraph();
        graph.customName = "远程图";
        var enc = graph.addNode(NodeType.ENCAPSULATION, 1, 2);
        enc.subGraph = new NodeGraph();
        var value = enc.subGraph.addNode(NodeType.CONST, -20, 30);
        var snapshot = new ArPanelGraphSnapshot(graph, true, "test:host", BlockNodeAllowances.BLUEPRINT,
                Map.of(5, false), Map.of(enc.id, Map.of(value.id, true)));
        var copy = ArPanelGraphSnapshot.decode(snapshot.encode(null), null);
        assertNotSame(graph, copy.graph());
        assertEquals(graph.customName, copy.graph().customName);
        assertEquals(NodeType.CONST, copy.graph().findNode(enc.id).subGraph.findNode(value.id).type);
        assertEquals(snapshot.blockId(), copy.blockId());
        assertEquals(snapshot.allowance(), copy.allowance());
        assertEquals(snapshot.flipflops(), copy.flipflops());
        assertEquals(snapshot.subFlipflops(), copy.subFlipflops());
        assertTrue(copy.running());
    }

    @Test
    void oldSpeakerAndAmplifierSnapshotsSkipOnlyTheRetiredExclusion() throws IOException {
        for (var allowance : java.util.List.of(BlockNodeAllowances.AMPLIFIER, BlockNodeAllowances.SPEAKER)) {
            var snapshot = new ArPanelGraphSnapshot(new NodeGraph(), false, "test:host", allowance, Map.of(), Map.of());
            var root = NbtIo.readCompressed(new ByteArrayInputStream(snapshot.encode(null)),
                    NbtAccounter.create(ArPanelGraphSnapshot.NBT_BUDGET));
            var exclusions = root.getList("exclusions", Tag.TAG_STRING);
            exclusions.add(StringTag.valueOf("AUDIO_OUT"));
            var bytes = new ByteArrayOutputStream();
            NbtIo.writeCompressed(root, bytes);
            assertEquals(allowance, ArPanelGraphSnapshot.decode(bytes.toByteArray(), null).allowance());

            exclusions.add(StringTag.valueOf("NO_SUCH_NODE"));
            bytes.reset();
            NbtIo.writeCompressed(root, bytes);
            assertThrows(IllegalArgumentException.class, () -> ArPanelGraphSnapshot.decode(bytes.toByteArray(), null));
        }
    }

    @Test
    void codecCarriesHostPanelSessionAndPayload() {
        var buf = Unpooled.buffer();
        try {
            for (byte[] data : new byte[][] {new byte[0], new byte[] {7, 8, 9}}) {
                var chunk = new BlobDataPacket(POS, 211, BlobType.RAW_BYTES, 32, 0, 1, data);
                ArPanelGraphPacket.CODEC.encode(buf, new ArPanelGraphPacket(DIM, PANEL, 26, chunk));
                var packet = ArPanelGraphPacket.CODEC.decode(buf);
                assertEquals(DIM, packet.dimension());
                assertEquals(PANEL, packet.panelUuid());
                assertEquals(26, packet.sessionId());
                assertEquals(POS, packet.pos());
                assertEquals(32, packet.panelId());
                assertArrayEquals(data, packet.chunk().chunkData());
                if (data.length == 0) assertNull(packet.assemble());
                else assertArrayEquals(data, packet.assemble());
                assertEquals(0, buf.readableBytes());
            }
        } finally {
            buf.release();
        }
    }

    @Test
    void outOfOrderChunksCannotCrossPanelsOpeningsOrOrdinaryBlobStorage() {
        int id = 705411;
        byte[] data = new byte[2 * BlobDataPacket.MAX_CHUNK_SIZE + 17];
        new Random(34).nextBytes(data);
        var parts = BlobDataPacket.chunkBytes(POS, id, BlobType.RAW_BYTES, 31, data);
        assertEquals(3, parts.size());
        var other = new UUID(2, 5);
        assertNull(new ArPanelGraphPacket(DIM, PANEL, 7, parts.get(2)).assemble());
        assertNull(BlobRegistry.receivePanel(parts.get(0), PANEL, 7));
        assertNull(BlobRegistry.receivePanel(parts.get(0), PANEL, 7));
        assertNull(BlobRegistry.receivePanel(parts.get(1), other, 7));
        assertNull(BlobRegistry.receivePanel(parts.get(1), PANEL, 8));
        assertNull(BlobRegistry.receive(parts.get(1)));
        for (var pos : new BlockPos[] {POS, POS.above()}) {
            var wrong = new BlobDataPacket(pos, id, BlobType.RAW_BYTES, pos.equals(POS) ? 32 : 31, 1, 3, new byte[1]);
            assertNull(BlobRegistry.receivePanel(wrong, PANEL, 7));
        }
        assertArrayEquals(data, new ArPanelGraphPacket(DIM, PANEL, 7, parts.get(1)).assemble());
        assertNull(BlobRegistry.poll(id));
        for (var panel : new UUID[] {PANEL, other}) {
            int session = panel.equals(PANEL) ? 8 : 7;
            assertNull(BlobRegistry.receivePanel(parts.get(0), panel, session));
            assertArrayEquals(data, BlobRegistry.receivePanel(parts.get(2), panel, session));
        }
        assertNull(BlobRegistry.receive(parts.get(2)));
        assertArrayEquals(data, BlobRegistry.receive(parts.get(0)));
        assertArrayEquals(data, BlobRegistry.poll(id));
    }

    @Test
    void worldChangeDropsPanelFragmentsOnly() {
        int id = 432170;
        var a = new BlobDataPacket(POS, id, BlobType.RAW_BYTES, 31, 0, 2, new byte[] {3});
        var b = new BlobDataPacket(POS, id, BlobType.RAW_BYTES, 31, 1, 2, new byte[] {4});
        assertNull(BlobRegistry.receivePanel(a, PANEL, 0));
        assertNull(BlobRegistry.receive(a, PANEL));
        BlobRegistry.clearPanelTransfers();
        assertNull(BlobRegistry.receivePanel(b, PANEL, 0));
        assertArrayEquals(new byte[] {3, 4}, BlobRegistry.receive(b, PANEL));
        assertArrayEquals(new byte[] {3, 4}, BlobRegistry.poll(id, PANEL));
        assertArrayEquals(new byte[] {3, 4}, BlobRegistry.receivePanel(a, PANEL, 0));
    }

    @Test
    void refusesInvalidFramesAndUnreadableGraphs() {
        for (var part : new BlobDataPacket[] {
                new BlobDataPacket(POS, 71, BlobType.IMAGE_PIXELS, 31, 0, 1, new byte[1]),
                new BlobDataPacket(POS, 71, BlobType.RAW_BYTES, 31, 0, 65, new byte[1]),
                new BlobDataPacket(POS, 71, BlobType.RAW_BYTES, 31, 1, 1, new byte[1]),
                new BlobDataPacket(POS, 71, BlobType.RAW_BYTES, 31, 0, 1, new byte[BlobDataPacket.MAX_CHUNK_SIZE + 1])}) {
            assertNull(new ArPanelGraphPacket(DIM, PANEL, 8, part).assemble());
        }
        assertThrows(IOException.class, () -> ArPanelGraphSnapshot.decode(new byte[0], null));
        assertThrows(IOException.class, () -> ArPanelGraphSnapshot.decode(new byte[16], null));
        assertThrows(IOException.class, () -> ArPanelGraphSnapshot.decode(new byte[ArPanelGraphSnapshot.MAX_BYTES + 1], null));
    }
}
