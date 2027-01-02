package io.github.y15173334444.create_schematic_compute.network;

import io.github.y15173334444.create_schematic_compute.graph.EvalSnapshot;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.PinType;
import io.github.y15173334444.create_schematic_compute.graph.RuntimeState;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.StreamCodec;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

/** 同一份增量可抵达没有本地方块实体的面板。 / Live deltas also reach panels without a local device. */
class ArPanelLiveSyncTest {
    private static final BlockPos POS = new BlockPos(20_480_001, 73, -20_480_003);

    private static <T> T roundTrip(StreamCodec<ByteBuf, T> codec, T packet) {
        var buffer = Unpooled.buffer();
        try {
            codec.encode(buffer, packet);
            var copy = codec.decode(buffer);
            assertFalse(buffer.isReadable());
            return copy;
        } finally {
            buffer.release();
        }
    }

    @Test
    void deviceAndPanelViewersReceiveOneCopyRegardlessOfTrackingSource() {
        var local = new UUID(0L, 1L);
        var both = new UUID(0L, 2L);
        var remote = new UUID(0L, 3L);
        var panels = Set.of(both, remote);
        var all = Set.of(local, both, remote);
        // 原版追踪者按玩家取 UUID，Sable 直接给 UUID。 / Vanilla gives players, Sable gives UUIDs.
        assertEquals(all, ArPanelLiveSync.recipients(panels, List.of(local, both), Function.identity()));
        assertEquals(all, ArPanelLiveSync.recipients(panels, List.of(1, 2, 2), n -> new UUID(0L, n)));
        assertEquals(panels, ArPanelLiveSync.recipients(panels, List.<UUID>of(), Function.identity()));
    }

    @Test
    void runSwitchAndAllEvalFieldsReachThePanelWithoutABlockEntity() {
        var oldRunning = ArPanelLiveSync.running;
        var oldEval = ArPanelLiveSync.eval;
        try {
            var switches = new ArrayList<Boolean>();
            var samples = new ArrayList<EvalSnapshot>();
            ArPanelLiveSync.running = (pos, value) -> { assertEquals(POS, pos); switches.add(value); };
            ArPanelLiveSync.eval = (pos, snapshot) -> { assertEquals(POS, pos); samples.add(snapshot); };

            roundTrip(ArPanelStatePacket.CODEC, new ArPanelStatePacket(POS, true)).dispatch();
            var snapshot = EvalSnapshot.capture(Map.of(2, new float[]{1f, 2f}), Map.of(2, 10f),
                Map.of(5, Map.of(2, new float[]{3f})), Map.of(5, Map.of(2, 20f)), Map.of(7, 0.5f),
                Map.of(5, Map.of(7, 0.25f), 6, Map.of(7, -1f)));
            roundTrip(ClientboundGraphEvalPacket.CODEC, ClientboundGraphEvalPacket.of(POS, snapshot)).dispatch(null);
            roundTrip(ArPanelStatePacket.CODEC, new ArPanelStatePacket(POS, false)).dispatch();
            assertEquals(List.of(true, false), switches);
            assertEquals(1, samples.size());
            assertTrue(snapshot.sameContent(samples.get(0)));
            assertEquals(0.5f, samples.get(0).getFormulaSpread(7));
            assertEquals(0.25f, samples.get(0).forOwner(5).getFormulaSpread(7));
            assertEquals(-1f, samples.get(0).forOwner(6).getFormulaSpread(7));
        } finally {
            ArPanelLiveSync.running = oldRunning;
            ArPanelLiveSync.eval = oldEval;
        }
    }

    @Test
    void rootOnlySnapshotKeepsTheOriginalPacketLayout() {
        var legacy = new ClientboundGraphEvalPacket(POS, Map.of(), Map.of(), Map.of(), Map.of(), Map.of(7, 0.5f));
        var buf = Unpooled.buffer();
        try {
            ClientboundGraphEvalPacket.CODEC.encode(buf, legacy);
            // 坐标、四个空表、一个公式进度。 / Position, four empty tables and one formula progress entry.
            assertEquals(Long.BYTES + 4 + 1 + 1 + Float.BYTES, buf.readableBytes());
            var decoded = ClientboundGraphEvalPacket.CODEC.decode(buf);
            assertFalse(buf.isReadable());
            assertEquals(legacy.formulaSpreads(), decoded.formulaSpreads());
            assertTrue(decoded.subFormulaSpreads().isEmpty());
        } finally {
            buf.release();
        }
    }

    @Test
    void publisherConflictIsScopedToTheGraphAndChannelThatChanged() {
        var oldLookup = ArPanelLiveSync.graphAt;
        try {
            var graph = new NodeGraph();
            var main = graph.addNode(NodeType.BUS_OUT, 0, 0);
            main.signalName = "A";
            var owner = graph.addNode(NodeType.ENCAPSULATION, 0, 0);
            owner.subGraph = new NodeGraph();
            var nested = owner.subGraph.addNode(NodeType.PRIVATE_OUT, 0, 0);
            nested.signalName = "A";
            assertEquals(main.id, nested.id);
            ArPanelLiveSync.graphAt = p -> POS.equals(p) ? graph : null;

            var target = Optional.of(new ArPanelStatePacket.Publisher(owner.id, nested.id, "A"));
            var conflict = roundTrip(ArPanelStatePacket.CODEC, new ArPanelStatePacket(POS, true, target));
            conflict.dispatch();
            assertFalse(main.busConflict);
            assertTrue(nested.busConflict);
            new ArPanelStatePacket(POS, false, target).dispatch();
            assertFalse(nested.busConflict);
            nested.signalName = "B";
            conflict.dispatch();
            assertFalse(nested.busConflict, "late delivery after rename");
            var root = Optional.of(new ArPanelStatePacket.Publisher(-1, main.id, "A"));
            roundTrip(ArPanelStatePacket.CODEC, new ArPanelStatePacket(POS, true, root)).dispatch();
            assertTrue(main.busConflict);
        } finally {
            ArPanelLiveSync.graphAt = oldLookup;
        }
    }

    @Test
    void mainOnlyChangeKeepsSubgraphAndEmptySubgraphsDoNotSpamUpdates() {
        var state = new RuntimeState();
        state.getOrCreateSubState(3).pidState.put(1, 2f);
        var first = RuntimeStateSyncPacket.changed(POS, state, null);
        assertNotNull(first);
        assertNull(RuntimeStateSyncPacket.changed(POS, state, first));

        state.getOrCreateSubState(7).flipflopStates.put(1, true);
        var subChanged = RuntimeStateSyncPacket.changed(POS, state, first);
        assertNotNull(subChanged);
        state.flipflopStates.put(1, false);
        var mainChanged = RuntimeStateSyncPacket.changed(POS, state, subChanged);
        assertNotNull(mainChanged);
        assertTrue(subChanged.flipflopStates().isEmpty());
        assertNull(RuntimeStateSyncPacket.changed(POS, state, mainChanged));

        // 已排队的包必须保留变化前的值，子图消失时另发且只发一次清空。
        // The queued packet is immutable. Removing the subgraph sends a clear exactly once.
        state.subStates.get(7).flipflopStates.clear();
        var clear = RuntimeStateSyncPacket.changed(POS, state, mainChanged);
        assertNotNull(clear);
        assertTrue(clear.subFlipflopStates().isEmpty());
        assertNull(RuntimeStateSyncPacket.changed(POS, state, clear));

        var oldSink = ArPanelLiveSync.flipflops;
        try {
            var packets = new ArrayList<RuntimeStateSyncPacket>();
            ArPanelLiveSync.flipflops = (pos, main, sub) -> packets.add(new RuntimeStateSyncPacket(pos, main, sub));
            roundTrip(RuntimeStateSyncPacket.CODEC, mainChanged).dispatch(null);
            assertEquals(List.of(new RuntimeStateSyncPacket(POS, Map.of(1, false), Map.of(7, Map.of(1, true)))),
                packets);
        } finally {
            ArPanelLiveSync.flipflops = oldSink;
        }
    }

    @Test
    void bandTypesArriveBeforeReconciliationAndConflictedOutputsKeepTheirOwnBands() {
        var oldSink = ArPanelLiveSync.busBands;
        try {
            var graph = new NodeGraph();
            var reader = graph.addNode(NodeType.BUS_IN, 0, 0);
            reader.signalName = "A";
            var conflict = graph.addNode(NodeType.BUS_OUT, 30, 30);
            conflict.signalName = "A";
            conflict.busConflict = true;
            conflict.signalBands.add("mine");

            var bands = List.of("direction", "sound", "level");
            SignalBus.setBandTypes("A", Map.of("direction", PinType.VEC3, "sound", PinType.AUDIO));
            var packet = roundTrip(BusBandSyncPacket.CODEC, BusBandSyncPacket.definition(POS, "A", bands));
            SignalBus.clear(); // 远端看不到发布方。 / The remote client cannot see the publisher.
            ArPanelLiveSync.busBands = (pos, name, names) -> {
                assertEquals(POS, pos);
                BusChannelHelper.syncBandsFromServer(name, names, graph);
            };
            packet.dispatch(null);
            assertEquals(bands, reader.signalBands);
            assertEquals(PinType.VEC3, reader.bandType(0));
            assertEquals(PinType.AUDIO, reader.bandType(1));
            assertEquals(PinType.FLOAT, reader.bandType(2));
            new BusBandSyncPacket(POS, "A", List.of()).dispatch(null);
            assertTrue(reader.signalBands.isEmpty());
            assertEquals(List.of("mine"), conflict.signalBands);
            assertTrue(conflict.busConflict);
        } finally {
            SignalBus.clear();
            ArPanelLiveSync.busBands = oldSink;
        }
    }

    @Test
    void liveSendersKeepChangeGatesAndRestartBackfillsWithoutLoadingAChunk() throws IOException {
        var src = Path.of("src/main/java/io/github/y15173334444/create_schematic_compute");
        var host = Files.readString(src.resolve("blocks/GraphHost.java"));
        var live = Files.readString(src.resolve("network/ArPanelLiveSync.java"));
        var channels = Files.readString(src.resolve("network/BusChannelHelper.java"));
        assertFalse(host.contains("sendToPlayersTrackingChunk("));
        assertFalse(channels.contains("sendToPlayersTrackingChunk("));
        assertTrue(host.contains("if (!cacheForBroadcast(snapshot)) return;"));
        assertTrue(host.contains("if (snapshot.sameContent(lastSentEvalSnapshot)) return false;"));
        assertTrue(host.contains("ArPanelLiveSync.broadcast(sl, pos(), ClientboundGraphEvalPacket.of(pos(), snapshot))"));
        assertTrue(host.contains("lastSentEvalSnapshot = null;"));
        assertTrue(host.contains("ArPanelLiveSync.sendRunning("));
        assertTrue(live.contains("if (!host.isRunning()) return;"));
        assertTrue(live.contains("ArPanelSessions.viewers(level, pos)"));
        assertFalse(live.contains("getChunk("));
        assertFalse(live.contains("EditSessionRegistry.join("));
        assertFalse(live.contains("net.minecraft.client."));
    }
}
