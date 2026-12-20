package io.github.y15173334444.create_schematic_compute.network;

import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.function.IntConsumer;

/**
 * Server→Client: 召唤完成，打开该面板的 AR 交互屏。
 * Server→Client: the summon finished; open the AR interaction screen for that panel.
 *
 * <p>客户端汇点解耦（GraphEditAckPacket 同款）：网络层不 import client 类件，
 * {@link #clientHandler} 由 ClientSetup 注入。</p>
 * <p>Client-sink decoupling (the GraphEditAckPacket playbook): the network layer never
 * imports client classes; {@link #clientHandler} is injected by ClientSetup.</p>
 */
public record ArPanelOpenPacket(int entityId) implements CustomPacketPayload {
    public static final Type<ArPanelOpenPacket> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(SchematicCompute.MOD_ID, "ar_panel_open"));

    public static final StreamCodec<ByteBuf, ArPanelOpenPacket> CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, ArPanelOpenPacket::entityId,
        ArPanelOpenPacket::new
    );

    /** 客户端汇点（实体 id → 开屏）/ the client sink (entity id → open the screen). */
    public static volatile IntConsumer clientHandler;

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public void handle(IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            IntConsumer sink = clientHandler;
            if (sink != null) sink.accept(entityId);
        });
    }
}
