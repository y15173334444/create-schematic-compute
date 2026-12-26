package io.github.y15173334444.create_schematic_compute.network;

import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

/**
 * 客户端请求打开特定面板。正数开屏号用于匹配快照和退出包，编辑权限仍由服务端逐包检查。
 * Open one specific panel. Positive session ids correlate snapshots and leaves. The server
 * rechecks authorization on every edit.
 */
public record ArPanelJoinPacket(BlockPos pos, int panelId, UUID panelUuid, int sessionId)
        implements CustomPacketPayload {
    public static final Type<ArPanelJoinPacket> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(SchematicCompute.MOD_ID, "ar_panel_join"));
    public static final StreamCodec<ByteBuf, ArPanelJoinPacket> CODEC = StreamCodec.composite(
        BlockPos.STREAM_CODEC, ArPanelJoinPacket::pos,
        ByteBufCodecs.VAR_INT, ArPanelJoinPacket::panelId,
        UUIDUtil.STREAM_CODEC, ArPanelJoinPacket::panelUuid,
        ByteBufCodecs.VAR_INT, ArPanelJoinPacket::sessionId,
        ArPanelJoinPacket::new);

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(ArPanelJoinPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer sp) ArPanelSessions.join(sp, pkt);
        });
    }
}
