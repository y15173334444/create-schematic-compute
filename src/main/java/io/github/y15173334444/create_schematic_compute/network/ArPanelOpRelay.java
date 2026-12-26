package io.github.y15173334444.create_schematic_compute.network;

import io.github.y15173334444.create_schematic_compute.graph.OpType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

import org.jetbrains.annotations.Nullable;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 旁观者沿用编辑者的增量包，面板追踪索引已按玩家去重。旁观不授予写权限。
 * Reuse editor deltas for spectators. The tracking index deduplicates viewers without granting edits.
 */
final class ArPanelOpRelay {

    private ArPanelOpRelay() {}

    // 拒绝回执只发给操作人。曲目操作须先发完整分片。
    // Rejections are private. Song operations require their chunks first.
    static boolean relayable(OpType type, byte @Nullable [] songBytes) {
        return type != OpType.REJECT && (type != OpType.SET_SONG || songBytes != null);
    }

    static List<UUID> selectViewers(Set<UUID> editors, Set<UUID> trackers) {
        return trackers.stream().filter(id -> !editors.contains(id)).toList();
    }

    static void relay(ServerLevel level, BlockPos graphPos, Set<UUID> editors, GraphEditOpSyncPacket pkt) {
        relay(level, graphPos, editors, pkt, null);
    }

    static void relay(ServerLevel level, BlockPos graphPos, Set<UUID> editors, GraphEditOpSyncPacket pkt,
                      byte @Nullable [] songBytes) {
        if (!relayable(pkt.op().type(), songBytes)) return;
        Set<UUID> trackers = ArPanelSessions.viewers(level, graphPos);
        if (trackers.isEmpty()) return;
        for (UUID id : selectViewers(editors, trackers)) {
            ServerPlayer viewer = level.getServer().getPlayerList().getPlayer(id);
            if (viewer == null || viewer.serverLevel() != level) continue;
            if (pkt.op().type() == OpType.SET_SONG) {
                BlobPacketHandler.sendChunksTo(viewer, graphPos, pkt.op().targetNodeId(), pkt.op().blobRefId(), songBytes);
            }
            PacketDistributor.sendToPlayer(viewer, pkt);
        }
    }
}
