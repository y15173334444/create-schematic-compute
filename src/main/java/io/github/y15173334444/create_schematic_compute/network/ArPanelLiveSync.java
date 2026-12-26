package io.github.y15173334444.create_schematic_compute.network;

import io.github.y15173334444.create_schematic_compute.blocks.GraphBlockEntity;
import io.github.y15173334444.create_schematic_compute.graph.EvalSnapshot;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * 设备和 AR 面板共用的只读增量通道。追踪面板不加入编辑会话，也不加载宿主区块。
 * Read-only deltas shared by devices and AR panels. Watching a panel never joins an edit
 * session or loads the device chunk.
 */
public final class ArPanelLiveSync {
    private ArPanelLiveSync() {}

    @FunctionalInterface
    public interface FlipflopSink {
        void accept(BlockPos pos, Map<Integer, Boolean> states, Map<Integer, Map<Integer, Boolean>> subStates);
    }

    @FunctionalInterface
    public interface BusBandSink {
        void accept(BlockPos pos, String name, List<String> bands);
    }

    // 由 ClientSetup 注入，仅在客户端主线程调用。 / Installed by ClientSetup, called on the client thread only.
    public static volatile Function<BlockPos, NodeGraph> graphAt;
    public static volatile BiConsumer<BlockPos, Boolean> running;
    public static volatile BiConsumer<BlockPos, EvalSnapshot> eval;
    public static volatile FlipflopSink flipflops;
    public static volatile BusBandSink busBands;

    /** 原有设备追踪者和面板追踪者的并集，每人只收一份。无面板追踪者时保留原始路径。
     *  One delivery per watcher of the device or its panels. Keep the original fast path
     *  when nobody is watching a panel for this device. */
    public static void broadcast(ServerLevel level, BlockPos pos, CustomPacketPayload packet) {
        var viewers = ArPanelSessions.viewers(level, pos);
        if (viewers.isEmpty()) {
            PacketDistributor.sendToPlayersTrackingChunk(level, new ChunkPos(pos), packet);
            return;
        }
        // Sable 子层级有独立的追踪者表（与 RadarVisualSyncPacket 同源）。
        // Sable tracks plots separately from vanilla chunks, as in RadarVisualSyncPacket.
        var sable = SablePacketHelper.findTrackingPlayers(level, pos);
        var ids = sable != null
            ? recipients(viewers, sable, Function.identity())
            : recipients(viewers, level.getChunkSource().chunkMap.getPlayers(new ChunkPos(pos), false),
                ServerPlayer::getUUID);
        send(level, ids, packet);
    }

    static <T> Set<UUID> recipients(Set<UUID> viewers, Iterable<T> watchers, Function<T, UUID> id) {
        var ids = new HashSet<>(viewers);
        for (T watcher : watchers) ids.add(id.apply(watcher));
        return ids;
    }

    /** 运行开关在设备侧已有方块更新，仅向面板追踪者补发一个布尔值。
     *  Device updates already carry the switch. Send the extra boolean only to panel viewers. */
    public static void sendRunning(ServerLevel level, BlockPos pos, boolean value) {
        var viewers = ArPanelSessions.viewers(level, pos);
        if (!viewers.isEmpty()) send(level, viewers, new ArPanelStatePacket(pos, value));
    }

    /** 冲突变更在频道注册/接管时直接推送，不在每 tick 扫图。
     *  Push conflict changes at registration or takeover, without a per-tick graph scan. */
    static void sendConflict(ServerLevel level, BlockPos pos, int ownerNodeId, GraphNode node) {
        var viewers = ArPanelSessions.viewers(level, pos);
        if (viewers.isEmpty()) return;
        var target = new ArPanelStatePacket.Publisher(ownerNodeId, node.id, node.signalName);
        send(level, viewers, new ArPanelStatePacket(pos, node.busConflict, Optional.of(target)));
    }

    private static void send(ServerLevel level, Set<UUID> ids, CustomPacketPayload packet) {
        for (UUID id : ids) {
            var player = level.getServer().getPlayerList().getPlayer(id);
            if (player != null && player.serverLevel() == level) PacketDistributor.sendToPlayer(player, packet);
        }
    }

    /** 面板初次追踪 / JOIN 补首帧。运行时只发变化，停机缓存不能作为新值。
     *  Backfill on start-tracking or JOIN. Unchanged values have no tick broadcast, and
     *  pre-stop cached values are not a valid initial frame. */
    public static void sendEval(ServerPlayer player, GraphBlockEntity host) {
        if (!host.isRunning()) return;
        var snapshot = host.getCachedEvalSnapshot();
        if (snapshot != null && snapshot != EvalSnapshot.EMPTY)
            PacketDistributor.sendToPlayer(player, ClientboundGraphEvalPacket.of(host.getBlockPos(), snapshot));
    }
}
