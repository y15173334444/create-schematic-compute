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

import java.util.List;
import java.util.UUID;

/** 旁观者按本机内容名额续订。 / Renew the set of panels selected for content on this client. */
public record ArPanelWatchPacket(List<UUID> panels) implements CustomPacketPayload {
    public static final int LIMIT = 16;
    public static final Type<ArPanelWatchPacket> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(SchematicCompute.MOD_ID, "ar_panel_watch"));

    public static final StreamCodec<ByteBuf, ArPanelWatchPacket> CODEC =
        UUIDUtil.STREAM_CODEC.apply(ByteBufCodecs.list(LIMIT)).map(ArPanelWatchPacket::new, ArPanelWatchPacket::panels);

    @Override public Type<ArPanelWatchPacket> type() { return TYPE; }
    public static void handle(ArPanelWatchPacket packet, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer sp) ArPanelBroadcast.watch(sp, packet.panels);
        });
    }
}
