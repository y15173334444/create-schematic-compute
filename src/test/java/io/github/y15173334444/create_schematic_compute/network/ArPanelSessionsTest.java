package io.github.y15173334444.create_schematic_compute.network;

import io.github.y15173334444.create_schematic_compute.network.ArPanelMoveRules.MoveRules;
import io.github.y15173334444.create_schematic_compute.network.ArPanelSessions.Binding;
import io.github.y15173334444.create_schematic_compute.network.ArPanelSessions.Watch;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** 远距会话身份、追踪与包入口守卫。 / Remote identity, tracking and packet guards. */
class ArPanelSessionsTest {
    private static final BlockPos POS = new BlockPos(-20_480_000, 78, 369);
    private static final UUID PANEL = UUID.fromString("aa812fc6-c519-4cd7-a86d-c39e8c21bad3");

    private static GlobalPos graph(String dimension, BlockPos pos) {
        return GlobalPos.of(ResourceKey.create(Registries.DIMENSION,
            ResourceLocation.fromNamespaceAndPath("csc_test", dimension)), pos);
    }

    @Test
    void sessionIsBoundToTheSpecificPanelInTheCorrectDimension() {
        var graph = graph("world", POS);
        var current = new Binding(graph, 7, PANEL, 52);
        assertTrue(current.matches(graph, 7, PANEL));
        assertFalse(current.matches(graph("other", POS), 7, PANEL));
        assertFalse(current.matches(graph("world", POS.above()), 7, PANEL));
        assertFalse(current.matches(graph, 8, PANEL));
        assertFalse(current.matches(graph, 7, UUID.randomUUID()));
        assertFalse(new Binding(graph, 7, PANEL, 0).matches(graph, 7, PANEL), "spectator");
        assertFalse(new Binding(graph, 7, PANEL, -3).matches(graph, 7, PANEL), "invalid opening");
        assertFalse(current.acceptsLeave(graph, 7, PANEL, 51), "late leave from the previous opening");
        assertFalse(current.acceptsLeave(graph("other", POS), 7, PANEL, 52));
        assertFalse(current.acceptsLeave(graph, 8, PANEL, 52));
        assertTrue(current.acceptsLeave(graph, 7, PANEL, 52));
    }

    @Test
    void trackAndUntrackAreIdempotentAndDeltasAreDeduplicated() {
        var watch = new Watch();
        var alice = UUID.randomUUID();
        var bob = UUID.randomUUID();
        watch.track(alice, 7);
        watch.track(alice, 7);
        watch.track(alice, 8);
        watch.track(bob, 7);
        assertEquals(Set.of(alice, bob), watch.viewers());
        assertThrows(UnsupportedOperationException.class, () -> watch.viewers().remove(alice));
        watch.untrack(alice, 7);
        watch.untrack(alice, 7);
        assertFalse(watch.tracks(alice, 7));
        assertTrue(watch.tracks(alice, 8));
        assertTrue(watch.tracks(bob, 7));
        assertEquals(Set.of(alice, bob), watch.viewers());
        watch.untrack(alice, 8);
        assertEquals(Set.of(bob), watch.viewers());
        watch.untrack(bob, 7);
        assertTrue(watch.viewers().isEmpty());
    }

    @Test
    void joinsAndLeavesPreservePanelAndOpeningAcrossTheWire() {
        var join = new ArPanelJoinPacket(POS, 293, PANEL, Integer.MAX_VALUE);
        var leave = new ArPanelLeavePacket(POS, 293, PANEL, Integer.MAX_VALUE, true);
        var buf = Unpooled.buffer();
        try {
            ArPanelJoinPacket.CODEC.encode(buf, join);
            ArPanelLeavePacket.CODEC.encode(buf, leave);
            assertEquals(join, ArPanelJoinPacket.CODEC.decode(buf));
            assertEquals(leave, ArPanelLeavePacket.CODEC.decode(buf));
            assertFalse(buf.isReadable());
        } finally {
            buf.release();
        }
    }

    @Test
    void exactPanelAllowsCrossingTheHostBoundaryButKeepsEyeAndStepLimits() {
        assertTrue(MoveRules.withinPlayerReach(160, 64, 0, 160, 80, 0));
        assertFalse(MoveRules.withinPlayerReach(160, 64, 0, 160, 80.001, 0));
        assertFalse(MoveRules.withinPlayerReach(160, 64, 0, 160, Double.NaN, 0));
        assertEquals(MoveRules.Verdict.TOO_FAR_FROM_HOST, MoveRules.check(
            158, 64, 0, 160, 64, 0, 159, 64, 0, new double[]{0, 64, 0}));
        assertEquals(MoveRules.Verdict.OK, MoveRules.check(
            158, 64, 0, 160, 64, 0, 159, 64, 0, null));
        assertEquals(MoveRules.Verdict.TOO_BIG_STEP, MoveRules.check(
            158, 64, 0, 171, 64, 0, 159, 64, 0, null));
        assertEquals(MoveRules.Verdict.TOO_FAR_FROM_PLAYER, MoveRules.check(
            158, 64, 0, 160, 64, 0, 143, 64, 0, null));
    }

    private static String source(String name) throws IOException {
        return Files.readString(Path.of("src/main/java/io/github/y15173334444/create_schematic_compute",
            name + ".java")).replaceAll("(?s)/\\*.*?\\*/|//[^\\n]*", "");
    }

    @Test
    void remoteReachIsLimitedToGraphEditorTrafficAndKeepsMembershipChecks() throws IOException {
        for (String packet : new String[]{"GraphEditOpPacket", "GraphDragStreamPacket", "GraphPresencePacket",
            "GraphSaveRequestPacket", "GraphImportPacket", "BlueprintTogglePacket", "BlobPacketHandler",
            "BusBandUploadPacket"}) {
            String src = source("network/" + packet);
            assertTrue(src.contains("ArPanelSessions.canReach(sp,"), packet);
            assertTrue(src.contains(".getEditors(") && src.contains(".contains(sp.getUUID())"), packet);
        }
        assertTrue(source("network/ConsoleQueryPacket").contains("ArPanelSessions.canReach(sp,"));
        for (String packet : new String[]{"ArPanelSummonPacket", "GraphJoinPacket", "MonitorSettingsPacket",
            "RadarSettingsPacket", "AmplifierSettingsPacket", "SpeakerSettingsPacket", "ControlSeatInputPacket"}) {
            String src = source("network/" + packet);
            assertTrue(src.contains("SablePacketHelper.isWithinReachableRange("), packet);
            assertFalse(src.contains("ArPanelSessions.canReach("), packet);
        }
        assertTrue(source("network/GraphImportPacket").contains("ArPanelGraphPacket.refresh(sl, pos)"));
    }

    @Test
    void onlyLoadedHostsAreReadAndOpeningsExpireIndependentlyOfClientTraffic() throws IOException {
        String src = source("network/ArPanelSessions");
        assertTrue(src.contains("getChunkNow("));
        assertFalse(src.contains("level.getBlockEntity("));
        assertTrue(src.contains("ArPanelMoveRules.MoveRules.withinPlayerReach("));
        assertTrue(src.contains("loadedHost(sp.serverLevel(), binding.graph.pos()) == current.host"));
        assertTrue(src.contains("EditSessionRegistry.getEditors(binding.graph).contains(sp.getUUID())"));
        assertTrue(src.contains("if (OPEN.get(player) != expected) return;"));
        assertTrue(src.contains("ArPanelMovePacket.releaseDrag("));
        assertTrue(src.contains("ArPanelGraphPacket.unavailable("));
        assertTrue(src.contains("ArPanelGraphPacket.refresh("));
        int send = src.indexOf("if (!ArPanelGraphPacket.send(sp, panel, pkt.sessionId()))");
        assertTrue(send >= 0 && send < src.indexOf("EditSessionRegistry.join("));
        assertTrue(source("network/GraphLeavePacket").contains("!ArPanelSessions.isPanelEditor("));
        String normalJoin = source("network/GraphJoinPacket");
        int withdraw = normalJoin.indexOf("ArPanelSessions.beforeNormalJoin(");
        assertTrue(withdraw >= 0 && withdraw < normalJoin.indexOf("EditSessionRegistry.join("));
        String mod = source("SchematicCompute");
        assertTrue(mod.contains("ArPanelSessions.disconnect(sp, event.getFrom())"));
        assertTrue(source("network/ArPanelSummonPacket").contains("!sw.hasChunkAt(graphPos)"));
        for (String hook : new String[]{"startTracking", "stopTracking", "tick", "disconnect", "clear"}) {
            assertTrue(mod.contains("ArPanelSessions." + hook + "("), hook);
        }
    }
}
