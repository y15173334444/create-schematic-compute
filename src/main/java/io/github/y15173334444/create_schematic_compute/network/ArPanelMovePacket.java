package io.github.y15173334444.create_schematic_compute.network;

import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import io.github.y15173334444.create_schematic_compute.entity.ArPanelEntity;
import io.github.y15173334444.create_schematic_compute.network.ArPanelMoveRules.DragOwners;
import io.github.y15173334444.create_schematic_compute.network.ArPanelMoveRules.MoveRules;
import io.github.y15173334444.create_schematic_compute.network.ArPanelMoveRules.MoveRules.Decision;
import io.github.y15173334444.create_schematic_compute.network.ArPanelMoveRules.MoveRules.Phase;
import io.github.y15173334444.create_schematic_compute.network.ArPanelMoveRules.MoveRules.Verdict;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;

import java.util.UUID;

/**
 * Client→Server：AR 图面板移动（批 2）。拖动开始 {@link #PHASE_BEGIN}、拖动中约 100ms 一包的
 * {@link #PHASE_MOVE}（按住不动时 500ms 续租）、松手/取消的最终落点 {@link #PHASE_END}。
 * Client→Server: AR panel moves (batch 2) — {@link #PHASE_BEGIN} on grab, throttled
 * {@link #PHASE_MOVE} packets (~100 ms; a 500 ms lease renewal when held still) and the final
 * {@link #PHASE_END} on release or cancel.
 *
 * <p><b>服务端权威</b>，裁定逻辑在 {@link MoveRules#decide}（纯逻辑，单测覆盖）：三种包先过同一道门
 * ——真实面板（实体存在、同维度）、发送者是<b>本图编辑会话</b>成员（没打开过编辑器的人不能占锁）、
 * 图可达（与召唤 / 编辑 op 同一道 Sable 感知 128 格门）、<b>玩家眼睛到面板当前位置的三维距离不超过
 * 16 格</b>（远处的同图编辑者不能抢锁）。所有权只由成功的起手取得；流包只许当前合法持有人续租，
 * 从不自行抢占空闲锁。落点再过 {@link MoveRules#check} + 落点合法性（区块已加载、世界边界内、不在
 * 实心方块内）。宿主的距离按世界坐标算：Sable 子级宿主的 BlockPos 是网格本地坐标，经
 * {@link SablePacketHelper#hostWorldCenter} 换算；换不出来时位置门退化为可达性校验。观察者照常走原版
 * 实体追踪同步。</p>
 * <p><b>Server authority</b>, ruled by {@link MoveRules#decide} (pure logic, unit-tested): all three
 * phases pass one gate first — a real panel (the entity exists in the sender's level), the sender a
 * member of <b>this graph's edit session</b> (someone who never opened the editor cannot hold the
 * lock), the graph reachable (the same Sable-aware 128-block gate as summoning / edit ops), and
 * <b>the 3-D distance from the player's eye to the panel's current position at most 16 blocks</b>
 * (a far-away editor of the same graph cannot grab the lock). Ownership is acquired only by a
 * successful grab; stream packets renew only for the current legitimate holder and never
 * self-claim a free lock. The target then passes {@link MoveRules#check} plus target legality
 * (chunk loaded, inside the world border, not inside a solid block). Host distances are measured
 * in world coordinates: a Sable sub-level host's BlockPos is plot-grid local and is converted by
 * {@link SablePacketHelper#hostWorldCenter}; when that is unavailable the positional gate
 * degrades to the reachability check. Observers ride the regular vanilla entity tracking.</p>
 *
 * @param entityId 面板实体 id / the panel entity id
 * @param phase   阶段 / the phase
 * @param x,y,z   请求落点（BEGIN 不读）/ the requested target (unread on BEGIN)
 */
public record ArPanelMovePacket(int entityId, byte phase, double x, double y, double z)
    implements CustomPacketPayload {

    public static final Type<ArPanelMovePacket> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(SchematicCompute.MOD_ID, "ar_panel_move"));

    /** 按下抓取（申请所有权，不落位）/ grab (claims ownership; moves nothing). */
    public static final byte PHASE_BEGIN = 0;
    /** 拖动中的流包 / a mid-drag stream packet. */
    public static final byte PHASE_MOVE = 1;
    /** 最终落点（松手 / 取消）/ the final target (release / cancel). */
    public static final byte PHASE_END = 2;

    public static ArPanelMovePacket begin(int entityId) {
        return new ArPanelMovePacket(entityId, PHASE_BEGIN, 0, 0, 0);
    }

    public static ArPanelMovePacket move(int entityId, double x, double y, double z) {
        return new ArPanelMovePacket(entityId, PHASE_MOVE, x, y, z);
    }

    public static ArPanelMovePacket end(int entityId, double x, double y, double z) {
        return new ArPanelMovePacket(entityId, PHASE_END, x, y, z);
    }

    public static final StreamCodec<ByteBuf, ArPanelMovePacket> CODEC = new StreamCodec<>() {
        @Override public ArPanelMovePacket decode(ByteBuf buf) {
            var b = new FriendlyByteBuf(buf);
            int id = b.readVarInt();
            byte phase = b.readByte();
            double x = b.readDouble(), y = b.readDouble(), z = b.readDouble();
            return new ArPanelMovePacket(id, phase, x, y, z);
        }
        @Override public void encode(ByteBuf buf, ArPanelMovePacket p) {
            var b = new FriendlyByteBuf(buf);
            b.writeVarInt(p.entityId);
            b.writeByte(p.phase);
            b.writeDouble(p.x);
            b.writeDouble(p.y);
            b.writeDouble(p.z);
        }
    };

    /** 服务端拖动所有权表（停服清空）/ the server-side drag ownership table (cleared on server stop). */
    private static final DragOwners OWNERS = new DragOwners();

    /** 停服清空（SchematicCompute 的 ServerStopping 钩子调用）/ clear on server stop. */
    public static void clearServerState() { OWNERS.clear(); }

    @Override public @NotNull Type<? extends CustomPacketPayload> type() { return TYPE; }

    public void handle(IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer sp)) return;
            if (!(sp.level() instanceof ServerLevel sw)) return;
            Phase kind = switch (phase) {
                case PHASE_BEGIN -> Phase.BEGIN;
                case PHASE_MOVE -> Phase.MOVE;
                case PHASE_END -> Phase.END;
                default -> null;
            };
            if (kind == null) return;                                    // 未知阶段 / unknown phase
            // 无效输入：非有限坐标 / invalid input: non-finite coordinates
            if (kind != Phase.BEGIN && !MoveRules.finite(x, y, z)) return;
            if (!(sw.getEntity(entityId) instanceof ArPanelEntity panel)) return; // 真实面板 / a real panel

            BlockPos host = panel.getGraphPos();
            UUID who = sp.getUUID();
            var eye = sp.getEyePosition();
            // 宿主的世界坐标中心（Sable 子级宿主经子级位姿换算；null = 换算不出来，位置门退化为可达性校验）
            // The host's world-space centre (a Sable sub-level host via its pose; null = unavailable,
            // the positional gate degrades to the reachability check).
            Vector3d hc = SablePacketHelper.hostWorldCenter(sw, host, new Vector3d());
            double[] hostCenter = hc == null ? null : new double[] {hc.x, hc.y, hc.z};
            Verdict target = kind == Phase.BEGIN ? Verdict.OK
                : MoveRules.check(panel.getX(), panel.getY(), panel.getZ(), x, y, z,
                    eye.x, eye.y, eye.z, hostCenter);

            Decision d = MoveRules.decide(kind,
                EditSessionRegistry.getEditors(sw, host).contains(who),
                SablePacketHelper.isWithinReachableRange(sp, host, GraphEditOpPacket.MAX_EDIT_DIST_SQ),
                MoveRules.distSq(panel.getX(), panel.getY(), panel.getZ(), eye.x, eye.y, eye.z),
                target, OWNERS, entityId, who, System.currentTimeMillis());
            if (d == Decision.GRABBED) return;                            // 起手不落位 / a grab moves nothing
            if ((d == Decision.MOVED || d == Decision.SETTLED) && legalTarget(sw)) {
                panel.moveTo(x, y, z, panel.getYRot(), panel.getXRot());
            }
        });
    }

    /** 落点合法性：区块已加载、世界边界内、中心不在实心方块里。
     *  Target legality: chunk loaded, inside the world border, centre not inside a solid block. */
    private boolean legalTarget(ServerLevel sw) {
        BlockPos bp = BlockPos.containing(x, y, z);
        if (!sw.isLoaded(bp) || !sw.getWorldBorder().isWithinBounds(bp)) return false;
        return sw.getBlockState(bp).getCollisionShape(sw, bp).isEmpty();
    }
}
