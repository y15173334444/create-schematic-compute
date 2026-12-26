package io.github.y15173334444.create_schematic_compute.network;

import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

/** 只关闭本次开屏对应的编辑会话。 / Close only the matching panel opening. */
public record ArPanelLeavePacket(BlockPos pos, int panelId, UUID panelUuid, int sessionId, boolean refresh)
        implements CustomPacketPayload {
    public static final Type<ArPanelLeavePacket> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(SchematicCompute.MOD_ID, "ar_panel_leave"));
    public static final StreamCodec<ByteBuf, ArPanelLeavePacket> CODEC = StreamCodec.composite(
        ArPanelJoinPacket.CODEC, p -> new ArPanelJoinPacket(p.pos(), p.panelId(), p.panelUuid(), p.sessionId()),
        ByteBufCodecs.BOOL, ArPanelLeavePacket::refresh,
        (p, refresh) -> new ArPanelLeavePacket(p.pos(), p.panelId(), p.panelUuid(), p.sessionId(), refresh));

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(ArPanelLeavePacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer sp) ArPanelSessions.leave(sp, pkt);
        });
    }
}
