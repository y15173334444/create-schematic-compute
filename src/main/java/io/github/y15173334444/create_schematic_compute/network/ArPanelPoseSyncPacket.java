package io.github.y15173334444.create_schematic_compute.network;

import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import io.github.y15173334444.create_schematic_compute.compat.ArPanelSableMath;
import io.github.y15173334444.create_schematic_compute.entity.ArPanelEntity;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;
import org.joml.Quaternionf;

/**
 * Server→Client：AR 图面板权威完整位姿同步（含滚转四元数，47 字节小包）。
 * Server→Client: authoritative full-pose sync for an AR graph panel (roll included, 47-byte packet).
 *
 * <p>客户端汇点解耦（{@link ArPanelOpenPacket} 同款）：网络层不 import {@code client} 类件，
 * {@link #clientHandler} 由 {@code ClientSetup} 注入。</p>
 * <p>Client-sink decoupling (same as {@link ArPanelOpenPacket}): the network layer never imports
 * client classes; {@link #clientHandler} is injected by {@code ClientSetup}.</p>
 *
 * <p>用于新追踪者（{@code StartTracking}：后来者 / 重进世界进场即拿精确世界位姿）、召唤 /
 * 重召唤落位、拖放释放、结构销毁解锚回落。结构持续移动时不每 tick 发本包，客户端按本地
 * {@code ClientSubLevel.logicalPose()} 每帧平滑追踪。{@code anchored} 位让解锚包即使先于
 * {@code SynchedEntityData} 到达也能立即退出旧子级跟随，消除到达顺序竞态。</p>
 * <p>Sent on {@code StartTracking} (late joiners / world reload receive the exact pose
 * immediately) and after summon / re-summon / drag release / unanchor fallback. Never sent per
 * tick during sub-level motion: clients track {@code ClientSubLevel.logicalPose()} locally from
 * the synced anchor. The {@code anchored} flag eliminates arrival-order races when a detach sync
 * beats the {@code SynchedEntityData} update.</p>
 *
 * @param entityId 面板实体 id / the panel entity id
 * @param snap     true = 直接落位（首次追踪 / 远距重召唤）；false = 平滑逼近（拖动回落 / 解锚）
 *                 / true = snap immediately (initial tracking / far re-summon); false = glide
 * @param anchored true = 面板仍锚定于 Sable 结构；false = 世界锚定（客户端应立刻退出子级跟随）
 *                 / true = still Sable-anchored; false = world-anchored (leave sub-level follow)
 * @param x,y,z    权威世界位置 / authoritative world position
 * @param qx,qy,qz,qw 权威完整朝向四元数（含滚转）/ authoritative full orientation quaternion
 */
public record ArPanelPoseSyncPacket(int entityId, boolean snap, boolean anchored,
                                    double x, double y, double z,
                                    float qx, float qy, float qz, float qw)
    implements CustomPacketPayload {

    public static final Type<ArPanelPoseSyncPacket> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(SchematicCompute.MOD_ID, "ar_panel_pose_sync"));

    /** 客户端汇点（ClientSetup 注入；专用服务器上恒空）/ client sink (injected by ClientSetup). */
    public static volatile java.util.function.Consumer<ArPanelPoseSyncPacket> clientHandler;

    public static ArPanelPoseSyncPacket of(int entityId, boolean snap, boolean anchored,
                                           double x, double y, double z, Quaternionf orient) {
        Quaternionf q = ArPanelSableMath.isFiniteUnitQuaternion(orient)
            ? ArPanelSableMath.canonicalize(orient) : new Quaternionf();
        return new ArPanelPoseSyncPacket(entityId, snap, anchored, x, y, z, q.x, q.y, q.z, q.w);
    }

    public static final StreamCodec<ByteBuf, ArPanelPoseSyncPacket> CODEC = new StreamCodec<>() {
        @Override public ArPanelPoseSyncPacket decode(ByteBuf buf) {
            var b = new FriendlyByteBuf(buf);
            return new ArPanelPoseSyncPacket(
                b.readVarInt(), b.readBoolean(), b.readBoolean(),
                b.readDouble(), b.readDouble(), b.readDouble(),
                b.readFloat(), b.readFloat(), b.readFloat(), b.readFloat());
        }

        @Override public void encode(ByteBuf buf, ArPanelPoseSyncPacket p) {
            var b = new FriendlyByteBuf(buf);
            b.writeVarInt(p.entityId);
            b.writeBoolean(p.snap);
            b.writeBoolean(p.anchored);
            b.writeDouble(p.x);
            b.writeDouble(p.y);
            b.writeDouble(p.z);
            b.writeFloat(p.qx);
            b.writeFloat(p.qy);
            b.writeFloat(p.qz);
            b.writeFloat(p.qw);
        }
    };

    @Override public @NotNull Type<? extends CustomPacketPayload> type() { return TYPE; }

    public Quaternionf orientation() {
        Quaternionf q = new Quaternionf(qx, qy, qz, qw);
        return ArPanelSableMath.isFiniteUnitQuaternion(q) ? ArPanelSableMath.canonicalize(q) : new Quaternionf();
    }

    public void handle(IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            var sink = clientHandler;
            if (sink != null) sink.accept(this);
        });
    }

    /** 广播给追踪该面板的所有玩家（含召唤者时另传 self）。 / Broadcast to tracking players. */
    public static void broadcastTracking(ArPanelEntity panel, boolean snap,
                                         @org.jetbrains.annotations.Nullable ServerPlayer alsoSelf) {
        if (panel == null || panel.level().isClientSide) return;
        Quaternionf q = panel.arWorldOrientation();
        ArPanelPoseSyncPacket pkt = of(panel.getId(), snap, panel.arAnchorSubLevelUuid() != null,
            panel.getX(), panel.getY(), panel.getZ(), q);
        PacketDistributor.sendToPlayersTrackingEntity(panel, pkt);
        if (alsoSelf != null) {
            PacketDistributor.sendToPlayer(alsoSelf, pkt);
        }
    }
}
