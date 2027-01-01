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

/** 退出本次编辑，可另行请求收回面板。 / Leave this opening, optionally requesting panel dismissal. */
public record ArPanelLeavePacket(BlockPos pos, int panelId, UUID panelUuid, int sessionId,
                                 boolean refresh, boolean dismiss)
        implements CustomPacketPayload {
    // 复用原刷新布尔值的单字节，旧包的 0/1 含义不变。 / Keep the legacy refresh byte's 0/1 meanings.
    private static final int REFRESH = 1;
    private static final int DISMISS = 2;

    public ArPanelLeavePacket(BlockPos pos, int panelId, UUID panelUuid, int sessionId, boolean refresh) {
        this(pos, panelId, panelUuid, sessionId, refresh, false);
    }

    public static final Type<ArPanelLeavePacket> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(SchematicCompute.MOD_ID, "ar_panel_leave"));
    public static final StreamCodec<ByteBuf, ArPanelLeavePacket> CODEC = StreamCodec.composite(
        ArPanelJoinPacket.CODEC, p -> new ArPanelJoinPacket(p.pos(), p.panelId(), p.panelUuid(), p.sessionId()),
        ByteBufCodecs.BYTE, ArPanelLeavePacket::flags,
        ArPanelLeavePacket::decode);

    private byte flags() {
        return (byte) ((refresh ? REFRESH : 0) | (dismiss ? DISMISS : 0));
    }

    private static ArPanelLeavePacket decode(ArPanelJoinPacket p, byte flags) {
        // 未知组合只退会，绝不推断收回意图。 / Unknown combinations only leave the session.
        if ((flags & ~(REFRESH | DISMISS)) != 0) flags = 0;
        return new ArPanelLeavePacket(p.pos(), p.panelId(), p.panelUuid(), p.sessionId(),
            (flags & REFRESH) != 0, (flags & DISMISS) != 0);
    }

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(ArPanelLeavePacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer sp) ArPanelSessions.leave(sp, pkt);
        });
    }
}
