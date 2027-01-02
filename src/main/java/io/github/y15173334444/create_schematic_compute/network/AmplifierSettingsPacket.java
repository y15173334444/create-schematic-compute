package io.github.y15173334444.create_schematic_compute.network;

import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import io.github.y15173334444.create_schematic_compute.blocks.AmplifierComputerBlockEntity;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * 功放电脑监听设置（C→S）：盖子频谱的监听目标。{@code nodeKey} 为
 * {@code AmplifierComputerBlockEntity.AUTO_MONITOR}（-1 = 自动·图最上方）或指定的 MUSIC
 * 节点键（封装编号与图内编号）——合法性由 {@code applySettings} 校验，无效编号拒收。
 * <p>Amplifier computer monitor setting (client→server): the lid spectrum's monitored target.
 * {@code nodeKey} is {@code AmplifierComputerBlockEntity.AUTO_MONITOR} (-1 = auto, the graph's
 * topmost MUSIC node) or a scoped MUSIC key — {@code applySettings} validates it and
 * rejects invalid ids.</p>
 */
public record AmplifierSettingsPacket(BlockPos pos, long nodeKey) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<AmplifierSettingsPacket> TYPE =
        new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(SchematicCompute.MOD_ID, "amplifier_settings"));

    public static final StreamCodec<ByteBuf, AmplifierSettingsPacket> CODEC = StreamCodec.composite(
        BlockPos.STREAM_CODEC, AmplifierSettingsPacket::pos,
        ByteBufCodecs.VAR_LONG, AmplifierSettingsPacket::nodeKey,
        AmplifierSettingsPacket::new);

    @Override public CustomPacketPayload.Type<? extends CustomPacketPayload> type() { return TYPE; }

    public void handle(IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer sp)) return;
            if (!(sp.level() instanceof ServerLevel sl)) return;
            if (!SablePacketHelper.isWithinReachableRange(sp, pos, 16384.0)) return;
            if (sl.getBlockEntity(pos) instanceof AmplifierComputerBlockEntity be) {
                be.applySettings(nodeKey);
                if (nodeKey != be.monitoredNode)
                    PacketDistributor.sendToPlayer(sp, new Sync(new AmplifierSettingsPacket(pos, be.monitoredNode)));
            }
        });
    }

    /** 只同步监听键，完整图仍走编辑会话。 / Return only the monitor key, leaving the graph to its edit session. */
    public record Sync(AmplifierSettingsPacket settings) implements CustomPacketPayload {
        public static final Type<Sync> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(SchematicCompute.MOD_ID, "amplifier_settings_sync"));
        public static final StreamCodec<ByteBuf, Sync> CODEC = AmplifierSettingsPacket.CODEC.map(Sync::new, Sync::settings);

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

        public void handle(IPayloadContext ctx) {
            ctx.enqueueWork(() -> {
                if (ctx.player().level().getBlockEntity(settings.pos()) instanceof AmplifierComputerBlockEntity amp)
                    amp.monitoredNode = settings.nodeKey();
            });
        }
    }
}
