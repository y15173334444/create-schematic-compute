package io.github.y15173334444.create_schematic_compute.network;

import io.github.y15173334444.create_schematic_compute.blocks.StubSableDevice;
import io.github.y15173334444.create_schematic_compute.graph.EditSessionTargets;
import io.github.y15173334444.create_schematic_compute.network.ArPanelMoveRules.MoveRules;
import io.github.y15173334444.create_schematic_compute.network.ArPanelSessions.Binding;
import io.github.y15173334444.create_schematic_compute.network.ArPanelSessions.Opening;
import io.github.y15173334444.create_schematic_compute.network.ArPanelSessions.Reservation;
import io.github.y15173334444.create_schematic_compute.network.ArPanelSessions.Watch;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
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

    // 跳过需要游戏注册表的构造器，保留实际的宿主解析与移除检查。
    // Skip registry-dependent constructors but exercise real host resolution and removal checks.
    private static final class TestChunk extends LevelChunk {
        BlockEntity device;
        boolean placeholder;
        TestChunk() { super(null, null); }
        @Override public boolean isEmpty() { return placeholder; }
        @Override public BlockEntity getBlockEntity(BlockPos pos) { return POS.equals(pos) ? device : null; }
    }

    private static final class TestDevice extends BlockEntity {
        boolean removed;
        TestDevice() { super(null, BlockPos.ZERO, null); }
        @Override public boolean isRemoved() { return removed; }
    }

    @Test
    void onlyLoadedChunksWithoutALiveGraphHostCountTowardsReclamation() throws ReflectiveOperationException {
        var field = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        var unsafe = (sun.misc.Unsafe) field.get(null);
        var chunk = (TestChunk) unsafe.allocateInstance(TestChunk.class);
        assertFalse(ArPanelSessions.missingInLoadedChunk(null, POS), "unloaded");
        chunk.placeholder = true;
        assertFalse(ArPanelSessions.missingInLoadedChunk(chunk, POS), "placeholder chunk");
        chunk.placeholder = false;
        assertTrue(ArPanelSessions.missingInLoadedChunk(chunk, POS), "device broken");
        var device = (TestDevice) unsafe.allocateInstance(TestDevice.class);
        chunk.device = device;
        assertTrue(ArPanelSessions.missingInLoadedChunk(chunk, POS), "unrelated replacement");
        var host = new StubSableDevice();
        assertTrue(host.getNodeGraph().nodes.isEmpty());
        EditSessionTargets.registerAdapter(device, host);
        try {
            assertFalse(ArPanelSessions.missingInLoadedChunk(chunk, POS), "an empty graph is bound");
            assertTrue(ArPanelSessions.missingInLoadedChunk(chunk, POS.above()), "wrong coordinate");
            device.removed = true;
            assertTrue(ArPanelSessions.missingInLoadedChunk(chunk, POS), "stale block entity");
        } finally {
            EditSessionTargets.unregisterAdapter(device);
        }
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
        assertFalse(current.matchesOpening(graph, 7, PANEL, 51), "stale leave or setting from the previous opening");
        assertFalse(current.matchesOpening(graph("other", POS), 7, PANEL, 52));
        assertFalse(current.matchesOpening(graph, 8, PANEL, 52));
        assertFalse(current.matchesOpening(graph, 7, PANEL, 0), "spectators cannot change settings");
        assertFalse(current.matchesOpening(graph("world", POS.above()), 7, PANEL, 52));
        assertFalse(current.matchesOpening(graph, 7, UUID.randomUUID(), 52));
        assertTrue(current.matchesOpening(graph, 7, PANEL, 52));
    }

    @Test
    void operatorBelongsToOnePanelAndCanRejoinWithoutLosingItToAStaleLeave() {
        var active = new HashMap<UUID, Opening>();
        var alice = UUID.randomUUID();
        var bob = UUID.randomUUID();
        var secondPanel = UUID.randomUUID();
        var graph = graph("world", POS);
        var original = new Binding(graph, 7, PANEL, 12);
        active.put(alice, new Opening(original, null, null, null));
        assertEquals(alice, ArPanelSessions.operator(active, graph, 7, PANEL));
        assertNull(ArPanelSessions.operator(active, graph, 8, secondPanel), "another panel of the same graph");
        assertNull(ArPanelSessions.operator(active, graph, 7, secondPanel), "recycled entity id");
        assertNull(ArPanelSessions.operator(active, graph("other", POS), 7, PANEL));
        active.put(bob, new Opening(new Binding(graph, 8, secondPanel, 12), null, null, null));
        var renewed = new Binding(graph, 7, PANEL, 13);
        active.put(alice, new Opening(renewed, null, null, null));
        assertFalse(renewed.matchesOpening(graph, 7, PANEL, original.sessionId()));
        assertEquals(alice, ArPanelSessions.operator(active, graph, 7, PANEL));
        assertEquals(bob, ArPanelSessions.operator(active, graph, 8, secondPanel));
        active.remove(alice);
        assertNull(ArPanelSessions.operator(active, graph, 7, PANEL));
        assertEquals(bob, ArPanelSessions.operator(active, graph, 8, secondPanel));
    }

    @Test
    void summonExpiresEvenAcrossTickCounterWraparound() {
        int start = Integer.MAX_VALUE - 1;
        var pending = new Reservation(null, null, null, start);
        assertFalse(pending.expired(start));
        assertFalse(pending.expired(start + 59));
        assertTrue(pending.expired(start + 60));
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
    void leaveKeepsTheLegacyRefreshByteAndRequiresAnExplicitDismissal() {
        var join = new ArPanelJoinPacket(POS, 7, PANEL, 52);
        var buf = Unpooled.buffer();
        try {
            for (int flags = 0; flags <= 3; flags++) {
                boolean refresh = (flags & 1) != 0;
                boolean dismiss = (flags & 2) != 0;
                var leave = new ArPanelLeavePacket(POS, 7, PANEL, 52, refresh, dismiss);
                if (!dismiss) assertEquals(leave, new ArPanelLeavePacket(POS, 7, PANEL, 52, refresh));
                ArPanelLeavePacket.CODEC.encode(buf.clear(), leave);
                assertEquals(join, ArPanelJoinPacket.CODEC.decode(buf));
                assertEquals(flags, buf.readUnsignedByte());
                assertFalse(buf.isReadable());

                ArPanelJoinPacket.CODEC.encode(buf.clear(), join);
                if (dismiss) buf.writeByte(flags);
                else buf.writeBoolean(refresh);
                assertEquals(leave, ArPanelLeavePacket.CODEC.decode(buf));
                assertFalse(buf.isReadable());
            }
        } finally {
            buf.release();
        }
    }

    @Test
    void unknownLeaveFlagsOnlyReleaseTheOpening() {
        var join = new ArPanelJoinPacket(POS, 7, PANEL, 52);
        var plainLeave = new ArPanelLeavePacket(POS, 7, PANEL, 52, false, false);
        var buf = Unpooled.buffer();
        try {
            for (int flags = 4; flags <= 255; flags++) {
                ArPanelJoinPacket.CODEC.encode(buf.clear(), join);
                buf.writeByte(flags);
                assertEquals(plainLeave, ArPanelLeavePacket.CODEC.decode(buf), "flags " + flags);
            }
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
    void serverReclaimsUnboundPanelsEvenWithoutAnAnchorOrAViewer() throws IOException {
        String src = source("entity/ArPanelEntity");
        String tick = src.substring(src.indexOf("void tickServerSableFollow("), src.indexOf("void onSableSubLevelRemoved("));
        int live = tick.indexOf("java.util.List.copyOf(LIVE)");
        int level = tick.indexOf("p.level() != sw || !p.isAlive()");
        int check = tick.indexOf("p.binding.shouldDiscard(ArPanelSessions.isHostMissing(sw, p.getGraphPos()))");
        int remove = tick.indexOf("p.discard()");
        assertTrue(live >= 0 && level > live && check > level && remove > check);
        assertTrue(tick.indexOf("p.serverAnchor == null") > remove, "world panels must also be checked");
        assertFalse(tick.contains("hasBoundGraph()"), "a client-side lookup cannot establish removal");
        String command = source("SchematicComputeCommands");
        String spike = command.substring(command.indexOf("Commands.literal(\"cscarspike\")"),
            command.indexOf("addFreshEntity(panel)"));
        assertFalse(spike.contains("BlockPos.ZERO"), "missing the target must not bind the origin");
    }

    @Test
    void ordinarySettingsKeepHostReachAndGraphEditorsKeepMembershipChecks() throws IOException {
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
    void remoteDeviceSettingsRequireAnExactOpeningAndDoNotRefreshTheGraph() throws IOException {
        String src = source("network/ArPanelSessions");
        int start = src.indexOf("Opening deviceOpening(");
        String submit = src.substring(start, src.indexOf("static void beforeNormalJoin(", start));
        int match = submit.indexOf("current.binding.matchesOpening(graph, pkt.panelId(), pkt.panelUuid(), pkt.sessionId())");
        int opening = submit.indexOf("var current = deviceOpening(sp, pkt)", submit.indexOf("static void applyDeviceSettings("));
        int recheck = submit.indexOf("!valid(sp, current)");
        int apply = submit.indexOf("pkt.applyTo(current.host, sp)");
        assertTrue(match >= 0 && opening > match && recheck > opening && apply > recheck);
        assertFalse(submit.contains("canReach("), "ordinary reach is not proof of an opening");
        assertFalse(submit.contains("ArPanelGraphPacket"));
        int authorized = src.indexOf("OPEN.put(");
        assertTrue(authorized >= 0 && src.indexOf("current.sent.sync(sp, binding, host, null)") > authorized);
        assertTrue(src.contains("else active.sent.sync(sp, active.binding, active.host, null)"));
        String handlers = source("network/AllPackets");
        assertTrue(handlers.contains("rateLimited(ArPanelDevicePacket.TYPE, C2SPacketRateGuard.AR_PANEL_DEVICE,"));
        assertTrue(handlers.contains("ArPanelSessions.rejectRadarScan(sp, packet)"));
        assertTrue(handlers.contains("registrar.playToClient(ArPanelDeviceSyncPacket.TYPE,"));
        String updates = source("network/ArPanelDeviceSyncPacket");
        assertTrue(updates.contains("PacketDistributor.sendToPlayer("));
        assertFalse(updates.contains("ArPanelSessions.viewers("));
        assertFalse(updates.contains("ArPanelGraphPacket"));
        String radar = source("network/RadarVisualSyncPacket");
        int remote = radar.indexOf("recipients.removeIf(id -> ArPanelSessions.isPanelEditor(level, pos, id))");
        assertTrue(remote >= 0 && remote < radar.indexOf("recipients.addAll(sableTrackers)"));
        assertTrue(remote < radar.indexOf("recipients.add(watcher.getUUID())"));
    }

    @Test
    void busyRepliesPrecedeAnyGrantSnapshotMoveOrDragCancellation() throws IOException {
        String src = source("network/ArPanelSessions");
        int join = src.indexOf("static void join(");
        int guard = src.indexOf("busyOperator(sp, panel)", join);
        int busy = src.indexOf("ArPanelFeedPacket.busy(sp, pkt, operator)", guard);
        int send = src.indexOf("ArPanelGraphPacket.send(sp, panel, pkt.sessionId())", join);
        assertTrue(guard > join && busy > guard && send > busy);
        assertTrue(src.substring(busy, send).contains("return;"), "a refusal keeps the spectator view");
        int put = src.indexOf("OPEN.put(", join);
        assertTrue(put > send && src.indexOf("ArPanelBroadcast.open(sp, panel, binding)") > put);
        assertTrue(src.contains("valid(owner, opening)"));
        assertTrue(src.contains("pending.valid(server, owner)"));
        assertTrue(src.contains("graphOf(current.host) == current.graph"), "same BE with replaced graph");
        assertTrue(src.contains("!sp.isAlive()"));
        String summon = source("network/ArPanelSummonPacket");
        int check = summon.indexOf("ArPanelSessions.busyOperator(sp, panel)");
        int refuse = summon.indexOf("ar_panel.busy", check);
        int cancel = summon.indexOf("ArPanelMovePacket.cancelDrag(");
        int move = summon.indexOf("placeInView(panel, sp)");
        int reserve = summon.indexOf("ArPanelSessions.reserve(sp, panel, host)");
        int open = summon.indexOf("new ArPanelOpenPacket(");
        assertTrue(check > 0 && refuse > check && cancel > refuse && move > cancel);
        assertTrue(summon.substring(refuse, cancel).contains("return;"));
        assertTrue(reserve > move && open > reserve);
    }

    @Test
    void throttledJoinRepliesOnlyToTheRequestedOpeningWithoutSendingASnapshot() throws IOException {
        String handlers = source("network/AllPackets");
        int rejected = handlers.indexOf("case REJECTED");
        int join = handlers.indexOf("payload instanceof ArPanelJoinPacket join", rejected);
        int end = handlers.indexOf("case DISCONNECT", rejected);
        assertTrue(rejected >= 0 && join > rejected && end > join);
        String drop = handlers.substring(join, end).replaceAll("\\s+", " ");
        int release = drop.indexOf("ArPanelSessions.rejectJoin(sp, join)");
        int positive = drop.indexOf("if (join.sessionId() > 0)");
        int reply = drop.indexOf("ArPanelGraphPacket.unavailable(sp, join.pos(), join.panelId(), join.panelUuid(), join.sessionId())");
        assertTrue(release >= 0 && positive > release && reply > positive);
        assertFalse(drop.contains("ArPanelGraphPacket.send("));
        assertFalse(drop.contains("ArPanelGraphPacket.refresh("));
    }

    @Test
    void throttledTransitionsReleaseOnlyTheRequestedOpeningWithoutSnapshotAmplification() throws IOException {
        String src = source("network/ArPanelSessions");
        String handlers = source("network/AllPackets");
        assertTrue(handlers.contains("ArPanelSessions.rejectJoin("));
        assertTrue(handlers.contains("ArPanelSessions.rejectLeave("));
        String refusedJoin = src.substring(src.indexOf("static void rejectJoin("), src.indexOf("static void join("));
        assertTrue(refusedJoin.contains("current.binding.matches("));
        assertTrue(refusedJoin.contains("close(sp.server, sp.getUUID(), current, false)"));
        assertFalse(refusedJoin.contains("ArPanelGraphPacket"));
        String refusedLeave = src.substring(src.indexOf("static void rejectLeave("), src.indexOf("Opening deviceOpening("));
        assertTrue(refusedLeave.contains("leave(sp, pkt, false)"));
        assertTrue(refusedLeave.contains("current.binding.matchesOpening("));
        assertTrue(refusedLeave.contains("boolean refresh = allowed && pkt.refresh()"));
        assertTrue(refusedLeave.contains("if (refresh) restoreView("));
    }

    @Test
    void onlyTheHeaderButtonRequestsDismissalThroughNormalClose() throws IOException {
        String screen = source("client/ArGraphScreen").replaceAll("\\s+", " ");
        String press = screen.substring(screen.indexOf("boolean handleMouseClicked("),
            screen.indexOf("boolean handleMouseReleased("));
        int guard = press.indexOf("if (btn != 0 || !canvasButtons.isEmpty()) return false;");
        int button = press.indexOf("if (isDismiss(hit.area()))");
        int request = press.indexOf("dismissOnClose = true;");
        assertTrue(guard >= 0 && button > guard && request > button && press.indexOf("onClose();") > request);
        assertEquals(screen.indexOf("dismissOnClose = true;"), screen.lastIndexOf("dismissOnClose = true;"));
        assertFalse(press.contains("sendToServer("), "queued edits must finish before the leave packet");
        assertTrue(screen.contains("new ArPanelLeavePacket(blockPos, panelId, panelUuid, sessionId, refresh, dismissOnClose && target != null)"));
        assertTrue(screen.contains("if (!waitingToClose()) dismissOnClose = false;"), "timeout restores ordinary Esc");
        String removed = screen.substring(screen.indexOf("void removed()"), screen.indexOf("void paintEditorToSurface("));
        int cancel = removed.indexOf("dismissOnClose = false;");
        assertTrue(cancel >= 0 && removed.indexOf("leaveSession();") > cancel);
    }

    @Test
    void dismissalResolvesOnlyTheCurrentOperatorsLivePanelBeforeReleasingTheOpening() throws IOException {
        String src = source("network/ArPanelSessions");
        String leave = src.substring(src.indexOf("static void leave("), src.indexOf("Opening deviceOpening("))
            .replaceAll("\\s+", " ").replace("( ", "(");
        assertTrue(leave.contains("leave(sp, pkt, true)"));
        int owner = leave.indexOf("OPEN.get(sp.getUUID())");
        int match = leave.indexOf("!current.binding.matchesOpening(graph, pkt.panelId(), pkt.panelUuid(), pkt.sessionId())) return;");
        int check = leave.indexOf("allowed && pkt.dismiss() && valid(sp, current)");
        int target = leave.indexOf("? trackedPanel(sp, current.binding) : null");
        int close = leave.indexOf("close(sp.server, sp.getUUID(), current, false)");
        int refresh = leave.indexOf("if (refresh) restoreView(sp, current.binding)");
        int discard = leave.indexOf("if (panel != null) panel.discard()");
        assertTrue(owner >= 0 && match > owner && check > match && target > check);
        assertTrue(close > target && refresh > close && discard > refresh);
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
