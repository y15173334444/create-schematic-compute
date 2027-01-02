package io.github.y15173334444.create_schematic_compute.network;

import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import io.github.y15173334444.create_schematic_compute.blocks.RadarBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * 雷达锁定/解锁数据包 —— 客户端发送此包来切换雷达对某个实体的锁定状态。
 * Radar lock/unlock packet —— sent by the client to toggle the radar's lock
 * state for a specific entity.
 *
 * <p>负载字段：
 * <ul>
 *   <li>{@code pos} —— 雷达方块坐标 / radar block position</li>
 *   <li>{@code entityId} —— 要锁定/解锁的实体网络 ID / network ID of the entity to lock or unlock</li>
 *   <li>{@code lock} —— {@code true} 表示锁定，{@code false} 表示解锁 / {@code true} to lock, {@code false} to unlock</li>
 * </ul>
 *
 * <p>服务端校验距离和锁定名额。 / The server checks reach and available lock slots.
 */
public record RadarLockPacket(BlockPos pos, int entityId, boolean lock) implements CustomPacketPayload {

    /**
     * 数据包类型标识符，注册到 NeoForge 网络通道。
     * Packet type identifier registered with the NeoForge network channel.
     */
    public static final Type<RadarLockPacket> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(SchematicCompute.MOD_ID, "radar_lock"));

    /**
     * 流编解码器：按字段顺序序列化/反序列化 —— 坐标、实体 ID、锁定标志。
     * Stream codec: serializes/deserializes in field order —— position, entity ID, lock flag.
     */
    public static final StreamCodec<RegistryFriendlyByteBuf, RadarLockPacket> CODEC =
        StreamCodec.composite(
            BlockPos.STREAM_CODEC, RadarLockPacket::pos,
            ByteBufCodecs.VAR_INT, RadarLockPacket::entityId,
            ByteBufCodecs.BOOL, RadarLockPacket::lock,
            RadarLockPacket::new);

    /**
     * 返回此数据包的 {@link Type}，供 NeoForge 网络层路由。
     * Returns the {@link Type} of this payload for NeoForge network-layer routing.
     */
    @Override public Type<RadarLockPacket> type() { return TYPE; }

    /**
     * 服务端处理入口：校验权限后执行锁定/解锁逻辑。
     * Server-side handler: validates permissions then applies the lock/unlock logic.
     *
     * @param pkt 客户端发来的数据包 / the packet from the client
     * @param ctx 负载上下文，提供玩家、入队工作等 / payload context providing player, enqueue-work, etc.
     */
    public static void handle(RadarLockPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            // 安全校验：仅距离检查
            // Security: distance check only

            // 仅服务端玩家可处理 —— 客户端不应收到此包
            // Only server-side players may process —— clients should never receive this packet
            if (!(ctx.player() instanceof net.minecraft.server.level.ServerPlayer sp)) return;
            if (!(sp.level() instanceof net.minecraft.server.level.ServerLevel sl)) return;

            // 距离校验：防止玩家超远距离操控雷达（16384.0 = 128^2，约 8 个区块的平方距离）
            // Distance check: prevents players from manipulating radars at extreme range
            // (16384.0 = 128^2, roughly 8 chunks of squared distance)
            if (!io.github.y15173334444.create_schematic_compute.network.SablePacketHelper.isWithinReachableRange(sp, pkt.pos, 16384.0)) return;

            // 锁定与右键方块相同，无需打开编辑器。
            // Like a direct block click, locking works without opening the editor.
            var be = sl.getBlockEntity(pkt.pos);
            if (be instanceof RadarBlockEntity radar) {
                // 方块交互和准星操作共用主图与封装的锁定上限。
                // Block clicks and crosshair actions count the same root and nested slots.
                if (radar.lockedTargets.contains(pkt.entityId) == pkt.lock()) return;
                // tick 中的目标同步通道负责回推。 / The radar's tick sync sends the updated lock set.
                radar.toggleLock(pkt.entityId, radar.getMaxLocks());
            }
        });
    }
}
