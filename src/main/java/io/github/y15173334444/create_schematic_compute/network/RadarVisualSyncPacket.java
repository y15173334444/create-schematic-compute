package io.github.y15173334444.create_schematic_compute.network;

import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import io.github.y15173334444.create_schematic_compute.blocks.RadarBlockEntity;
import io.github.y15173334444.create_schematic_compute.compat.SablePoseHelper;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.HashSet;
import java.util.UUID;

/** 服务端显示字段增量，不携带图数据。 / Authoritative visual delta; carries no graph data. */
public record RadarVisualSyncPacket(RadarVisualSettingsPacket delta) implements CustomPacketPayload {
    public static final Type<RadarVisualSyncPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(SchematicCompute.MOD_ID, "radar_visual_sync"));
    public static final StreamCodec<ByteBuf, RadarVisualSyncPacket> CODEC =
            RadarVisualSettingsPacket.CODEC.map(RadarVisualSyncPacket::new, RadarVisualSyncPacket::delta);

    @Override public Type<RadarVisualSyncPacket> type() { return TYPE; }

    void sendToWatchers(ServerPlayer source) {
        var level = source.serverLevel();
        var pos = delta.pos();
        var recipients = new HashSet<UUID>(EditSessionRegistry.getEditors(level, pos));
        recipients.add(source.getUUID());
        // AR 编辑者经开屏号收设置，仅当也追踪设备时才需要本包更新本地 BE。
        // AR editors receive session settings. Only device trackers also need this local BE delta.
        recipients.removeIf(id -> ArPanelSessions.isPanelEditor(level, pos, id));

        // Sable 使用自己的子层级追踪列表，不能按 plot 坐标查询原版区块追踪者。
        // Sable has its own sub-level watchers; the plot position is not a vanilla tracking chunk.
        var sableTrackers = SablePacketHelper.findTrackingPlayers(level, pos);
        if (sableTrackers != null) {
            recipients.addAll(sableTrackers);
        } else {
            for (var watcher : level.getChunkSource().chunkMap.getPlayers(new ChunkPos(pos), false)) {
                recipients.add(watcher.getUUID());
            }
        }
        for (UUID id : recipients) {
            var player = level.getServer().getPlayerList().getPlayer(id);
            if (player != null && player.serverLevel() == level) PacketDistributor.sendToPlayer(player, this);
        }
    }

    public void handle(IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            var level = ctx.player().level();
            if (level.isClientSide() && SablePoseHelper.findBlockEntity(level, delta.pos()) instanceof RadarBlockEntity radar) {
                delta.apply(radar);
            }
        });
    }
}
