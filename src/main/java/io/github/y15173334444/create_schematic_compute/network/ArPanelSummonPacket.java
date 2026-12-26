package io.github.y15173334444.create_schematic_compute.network;

import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import io.github.y15173334444.create_schematic_compute.compat.ArPanelSableMath;
import io.github.y15173334444.create_schematic_compute.compat.ArPanelSableMath.WorldPose;
import io.github.y15173334444.create_schematic_compute.entity.ArPanelEntity;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.joml.Quaternionf;

/**
 * Client→Server: 便携终端「AR 弹出」——为指定图宿主召唤/找回 AR 图面板。
 * Client→Server: the portable terminal's "AR pop-up" — summon or re-find the AR graph panel
 * for a graph host.
 *
 * <p>服务端权威：可达性门与编辑 op 同一常量（{@code GraphEditOpPacket.MAX_EDIT_DIST_SQ}，
 * Sable 感知）；宿主必须能解析成图 BE。同一 {@code (level, graphPos)} 只保留一面板
 * （方案 D8）：已有则先撤销并发拖动锁、再挪到召唤者面前并按新世界落点重判 Sable 锚定，
 * 新生成同理；绝不按图宿主盲绑结构。完成后回 {@link ArPanelOpenPacket}。</p>
 * <p>Server authority: the reach gate shares the edit-op constant
 * ({@code GraphEditOpPacket.MAX_EDIT_DIST_SQ}, Sable-aware); the host must resolve to a
 * graph BE. One panel per {@code (level, graphPos)} (plan D8): an existing panel has any
 * in-flight drag cancelled first, then moves to the summoner's view and re-evaluates its Sable
 * anchor from the new world drop point (never blindly bound to the graph host). The reply is
 * {@link ArPanelOpenPacket}.</p>
 */
public record ArPanelSummonPacket(BlockPos graphPos) implements CustomPacketPayload {
    public static final Type<ArPanelSummonPacket> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(SchematicCompute.MOD_ID, "ar_panel_summon"));

    public static final StreamCodec<ByteBuf, ArPanelSummonPacket> CODEC = StreamCodec.composite(
        BlockPos.STREAM_CODEC, ArPanelSummonPacket::graphPos,
        ArPanelSummonPacket::new
    );

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public void handle(IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer sp)) return;
            if (!(sp.level() instanceof ServerLevel sw)) return;
            // 可达性门与编辑 op 同源（Sable 感知的 128 格）
            // The same reach gate as edit ops (Sable-aware 128 blocks).
            if (!SablePacketHelper.isWithinReachableRange(
                    sp, graphPos, GraphEditOpPacket.MAX_EDIT_DIST_SQ)) {
                return;
            }
            // BE 查找走 Sable 感知的 findBlockEntity（子级 BE 的 worldPosition 是网格本地坐标，
            // 裸 getBlockEntity 查不到——与终端扫描/测距同源）。
            // BE lookup via the Sable-aware findBlockEntity (a sub-level BE's worldPosition is
            // plot-grid local, so a bare getBlockEntity misses it — same source as the
            // terminal's scan/reach).
            BlockEntity be = io.github.y15173334444.create_schematic_compute.compat.SablePoseHelper
                .findBlockEntity(sw, graphPos);
            if (be == null || io.github.y15173334444.create_schematic_compute.blocks.GraphBlockEntities
                    .resolve(be) == null) {
                return;
            }
            ArPanelEntity panel = findPanel(sw, graphPos);
            boolean fresh = panel == null;
            if (fresh) {
                panel = new ArPanelEntity(SchematicCompute.AR_PANEL_ENTITY.get(), sw);
                panel.setGraphPos(graphPos);
            } else {
                // 并发保护：重召唤前撤销其他/旧会话的拖动锁，避免后续流包把刚召回的面板拖走
                // Concurrency guard: cancel any in-flight drag claim before re-summoning.
                ArPanelMovePacket.cancelDrag(panel.getId());
            }
            // 先定位并按面板中心世界落点判定 Sable 锚定，再生成实体（不会先在原点被追踪再跳走）
            // Position and evaluate Sable anchor at the world drop point before spawning.
            placeInView(panel, sp);
            if (fresh && !sw.addFreshEntity(panel)) return;
            ArPanelPoseSyncPacket.broadcastTracking(panel, true, sp);
            // 开屏包可能早于实体的追踪包到达——客户端对未到的实体挂起重试（ArPanelClientState）。
            // The open packet can beat the entity's tracking packet — the client defers the open
            // for an entity it does not have yet (ArPanelClientState).
            PacketDistributor.sendToPlayer(sp, new ArPanelOpenPacket(panel.getId()));
        });
    }

    /** 全世界找同图面板（召唤频率极低，线性扫可接受）/ find this graph's panel (summoning is
     *  rare; a linear scan is acceptable). */
    private static ArPanelEntity findPanel(ServerLevel sw, BlockPos graphPos) {
        for (var e : sw.getAllEntities()) {
            if (e instanceof ArPanelEntity p && p.isAlive() && p.getGraphPos().equals(graphPos)) return p;
        }
        return null;
    }

    /** 把面板放到召唤者视线前方 3 格，内容面朝召唤者（实体背对召唤者），并以面板中心世界落点
     *  识别所属 Sable 结构（不按图宿主盲绑）。
     *  Place the panel 3 blocks along the summoner's view facing them, then evaluate Sable
     *  anchoring strictly from the panel centre's world drop point (never blind-bound to host). */
    private static void placeInView(ArPanelEntity panel, ServerPlayer sp) {
        var look = sp.getLookAngle();
        var eye = sp.getEyePosition();
        float yaw = sp.getYRot() + 180f;
        float pitch = -sp.getXRot();
        Quaternionf orient = ArPanelSableMath.fromYawPitchDeg(yaw, pitch);
        WorldPose target = new WorldPose(
            eye.x + look.x * 3.0, eye.y + look.y * 3.0, eye.z + look.z * 3.0, orient);
        if (sp.level() instanceof ServerLevel sw) {
            panel.arApplyWorldPoseAndReanchor(sw, target, false, null);
        }
    }
}
