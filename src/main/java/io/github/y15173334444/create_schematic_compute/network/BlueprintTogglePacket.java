package io.github.y15173334444.create_schematic_compute.network;

import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import io.github.y15173334444.create_schematic_compute.blocks.GraphBlockEntity;
import io.github.y15173334444.create_schematic_compute.blocks.GraphBlockEntities;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record BlueprintTogglePacket(BlockPos pos, boolean start, boolean isSable) implements CustomPacketPayload {
    public static final Type<BlueprintTogglePacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(SchematicCompute.MOD_ID, "blueprint_tog"));
    public static final StreamCodec<ByteBuf, BlueprintTogglePacket> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, BlueprintTogglePacket::pos,
            ByteBufCodecs.BOOL, BlueprintTogglePacket::start,
            ByteBufCodecs.BOOL, BlueprintTogglePacket::isSable,
            BlueprintTogglePacket::new);

    /** Backward-compat: all existing non-Sable callers need no changes. */
    public BlueprintTogglePacket(BlockPos pos, boolean start) {
        this(pos, start, false);
    }

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public void handle(IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            // 安全校验：距离检查 + 编辑会话成员检查
            if (!(ctx.player() instanceof net.minecraft.server.level.ServerPlayer sp)) return;
            if (!(sp.level() instanceof net.minecraft.server.level.ServerLevel serverLevel)) return;
            if (!ArPanelSessions.canReach(sp, pos)) return;
            if (!io.github.y15173334444.create_schematic_compute.network.EditSessionRegistry.getEditors(serverLevel, pos).contains(sp.getUUID()))
                return;
            Level level = sp.level();
            if (isSable) {
                Level sl = SablePacketHelper.findSubLevel(level, pos);
                if (sl != null) level = sl;
                else return;
            }
            var gbe = GraphBlockEntities.resolve(level.getBlockEntity(pos));
            if (gbe != null) {
                if (start && gbe.graphHasCycles()) {
                    // 启动被拒，权威状态没变化，主动校正本人的乐观预测。
                    // No delta follows a refused start. Correct the panel's prediction directly.
                    if (ArPanelSessions.isPanelEditor(sp, pos)) {
                        net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(sp,
                            new ArPanelStatePacket(pos, gbe.isRunning()));
                    }
                    ctx.player().sendSystemMessage(
                            net.minecraft.network.chat.Component.literal("§c⚠ Cycle detected! Cannot start: the graph contains a feedback loop."));
                    return;
                }
                if (!start) gbe.clearPidState();
                gbe.setRunning(start);
            }
        });
    }
}
