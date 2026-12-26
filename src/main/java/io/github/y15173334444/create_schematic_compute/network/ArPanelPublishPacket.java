package io.github.y15173334444.create_schematic_compute.network;

import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** 操作者上行。开屏号不会转发给旁观者。 / Operator upload. Never relay the session id to viewers. */
public record ArPanelPublishPacket(int sessionId, ArPanelViewPacket view) implements CustomPacketPayload {
    public static final Type<ArPanelPublishPacket> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(SchematicCompute.MOD_ID, "ar_panel_publish"));
    public static final StreamCodec<ByteBuf, ArPanelPublishPacket> CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, ArPanelPublishPacket::sessionId,
        ArPanelViewPacket.CODEC, ArPanelPublishPacket::view,
        ArPanelPublishPacket::new);

    @Override public Type<ArPanelPublishPacket> type() { return TYPE; }
    public static void handle(ArPanelPublishPacket packet, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer sp) ArPanelBroadcast.publish(sp, packet);
        });
    }
}
