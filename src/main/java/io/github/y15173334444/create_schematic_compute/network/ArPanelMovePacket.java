package io.github.y15173334444.create_schematic_compute.network;

import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import io.github.y15173334444.create_schematic_compute.compat.ArPanelSableBridge;
import io.github.y15173334444.create_schematic_compute.compat.ArPanelSableMath.WorldPose;
import io.github.y15173334444.create_schematic_compute.entity.ArPanelEntity;
import io.github.y15173334444.create_schematic_compute.network.ArPanelMoveRules.DragOwners;
import io.github.y15173334444.create_schematic_compute.network.ArPanelMoveRules.DragPose;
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
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Client→Server：AR 图面板移动（批 2 + 批 3 Sable 拖动暂停/释放重判）。拖动开始 {@link #PHASE_BEGIN}、
 * 抓取期间约 100ms 一包的 {@link #PHASE_MOVE_POSE}（静止时 500ms 续租）、再次点击的最终落点
 * {@link #PHASE_END_POSE}，或由 {@link #PHASE_CANCEL} 请求撤销本次移动。
 * Client→Server: AR panel moves (batch 2 + batch-3 Sable drag pause / release re-anchor) —
 * {@link #PHASE_BEGIN} on grab, throttled {@link #PHASE_MOVE_POSE} packets (~100 ms; 500 ms lease
 * renewal when held still) and final {@link #PHASE_END_POSE} on drop or {@link #PHASE_CANCEL} to undo.
 *
 * <p><b>服务端权威</b>，裁定逻辑在 {@link MoveRules#decide}（纯逻辑，单测覆盖）：所有阶段先过同一道门
 * ——真实面板、发送者是<b>本面板操作者</b>、图和宿主仍有效、<b>玩家眼睛到面板当前位置
 * 的三维距离不超过 16 格</b>。所有权只由成功的起手取得；流包只许当前合法持有人续租，绝不自行
 * 抢占空闲锁。拖动进行期间暂停旧 Sable 锚跟随；松手（或超时 / 登出）收口后若拖动中发生过移动，
 * 以最终合法世界落点重新判定所属 Sable 结构并广播同步；未移动过则恢复原锚跟随。</p>
 * <p><b>Server authority</b>, ruled by {@link MoveRules#decide} for this panel's operator only. During
 * an active drag the old Sable anchor is paused; on release (or timeout / logout) any moved panel
 * re-evaluates its Sable anchor from the final legal world drop point and broadcasts its pose,
 * while an unmoved panel resumes its intact old anchor.</p>
 *
 * @param entityId 面板实体 id / the panel entity id
 * @param phase   阶段 / the phase
 * @param x 落点横坐标 / target world X
 * @param y 落点高度 / target world Y
 * @param z 落点纵坐标 / target world Z
 * @param qx 世界朝向四元数 X / world orientation quaternion X
 * @param qy 世界朝向四元数 Y / world orientation quaternion Y
 * @param qz 世界朝向四元数 Z / world orientation quaternion Z
 * @param qw 世界朝向四元数 W / world orientation quaternion W
 */
public record ArPanelMovePacket(int entityId, byte phase, double x, double y, double z,
                                float qx, float qy, float qz, float qw)
    implements CustomPacketPayload {

    public static final Type<ArPanelMovePacket> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(SchematicCompute.MOD_ID, "ar_panel_move"));

    /** 按下抓取（申请所有权，不落位）/ grab (claims ownership; moves nothing). */
    public static final byte PHASE_BEGIN = 0;
    /** 拖动中的流包 / a mid-drag stream packet. */
    public static final byte PHASE_MOVE = 1;
    /** 最终落点（松手）/ the final target on release. */
    public static final byte PHASE_END = 2;
    // 完整位姿使用独立阶段码，旧位置包及 BEGIN 的字节布局保持不变。
    // Distinct tags for full poses keep the legacy position packets and BEGIN byte-for-byte unchanged.
    private static final byte PHASE_MOVE_POSE = 3;
    private static final byte PHASE_END_POSE = 4;
    /** 取消只传面板编号和阶段。 / Cancel carries only the panel id and phase. */
    private static final byte PHASE_CANCEL = 5;

    public ArPanelMovePacket(int entityId, byte phase, double x, double y, double z) {
        this(entityId, phase, x, y, z, 0, 0, 0, 0);
    }

    public static ArPanelMovePacket begin(int entityId) {
        return new ArPanelMovePacket(entityId, PHASE_BEGIN, 0, 0, 0);
    }

    public static ArPanelMovePacket move(int entityId, double x, double y, double z) {
        return new ArPanelMovePacket(entityId, PHASE_MOVE, x, y, z);
    }

    public static ArPanelMovePacket move(int entityId, double x, double y, double z, Quaternionf orient) {
        return new ArPanelMovePacket(entityId, PHASE_MOVE_POSE, x, y, z, orient.x, orient.y, orient.z, orient.w);
    }

    public static ArPanelMovePacket end(int entityId, double x, double y, double z) {
        return new ArPanelMovePacket(entityId, PHASE_END, x, y, z);
    }

    public static ArPanelMovePacket end(int entityId, double x, double y, double z, Quaternionf orient) {
        return new ArPanelMovePacket(entityId, PHASE_END_POSE, x, y, z, orient.x, orient.y, orient.z, orient.w);
    }

    public static ArPanelMovePacket cancel(int entityId) {
        return new ArPanelMovePacket(entityId, PHASE_CANCEL, 0, 0, 0);
    }

    private static boolean carriesOrientation(byte phase) {
        return phase == PHASE_MOVE_POSE || phase == PHASE_END_POSE;
    }

    @Nullable Phase kind() {
        return switch (phase) {
            case PHASE_BEGIN -> Phase.BEGIN;
            case PHASE_MOVE, PHASE_MOVE_POSE -> Phase.MOVE;
            case PHASE_END, PHASE_END_POSE, PHASE_CANCEL -> Phase.END;
            default -> null;
        };
    }

    public static final StreamCodec<ByteBuf, ArPanelMovePacket> CODEC = new StreamCodec<>() {
        @Override public ArPanelMovePacket decode(ByteBuf buf) {
            var b = new FriendlyByteBuf(buf);
            int id = b.readVarInt();
            byte phase = b.readByte();
            if (phase == PHASE_CANCEL) return cancel(id);
            double x = b.readDouble(), y = b.readDouble(), z = b.readDouble();
            if (carriesOrientation(phase)) {
                return new ArPanelMovePacket(id, phase, x, y, z,
                    b.readFloat(), b.readFloat(), b.readFloat(), b.readFloat());
            }
            return new ArPanelMovePacket(id, phase, x, y, z);
        }
        @Override public void encode(ByteBuf buf, ArPanelMovePacket p) {
            var b = new FriendlyByteBuf(buf);
            b.writeVarInt(p.entityId);
            b.writeByte(p.phase);
            if (p.phase == PHASE_CANCEL) return;
            b.writeDouble(p.x);
            b.writeDouble(p.y);
            b.writeDouble(p.z);
            if (carriesOrientation(p.phase)) {
                b.writeFloat(p.qx);
                b.writeFloat(p.qy);
                b.writeFloat(p.qz);
                b.writeFloat(p.qw);
            }
        }
    };

    /** 服务端拖动所有权表（停服清空）/ the server-side drag ownership table (cleared on server stop). */
    private static final DragOwners OWNERS = new DragOwners();

    /** 停服清空（SchematicCompute 的 ServerStopping 钩子调用）/ clear on server stop. */
    public static void clearServerState() { OWNERS.clear(); }

    /** 面板是否正处于合法拖动中（批 3：服务端每 tick 跟随见 true 暂停旧 Sable 锚）。
     *  Whether the panel is under a live drag (batch 3: server tick pauses old Sable follow). */
    public static boolean isBeingDragged(int entityId, long nowMs) {
        return OWNERS.isActivelyDragged(entityId, nowMs);
    }

    /** 重召唤并发保护：强制撤销该面板当前的拖动锁，旧拖动者后续流包将被拒。
     *  Re-summon concurrency guard: force-cancel any drag claim so stale stream packets drop. */
    public static void cancelDrag(int entityId) {
        OWNERS.cancel(entityId);
    }

    /** 撤销某次开屏时只释放该玩家本人的拖动锁。 / Revoke only this editor's own drag. */
    static void releaseDrag(ServerLevel level, int panelId, UUID player) {
        if (OWNERS.releaseReturningMoved(panelId, player)
            && level.getEntity(panelId) instanceof ArPanelEntity panel && panel.isAlive()) {
            panel.arSettleDrag(level, true);
        }
    }

    /** 按维度清扫超时拖动锁：只摘除属于 {@code sw} 的面板并执行收口重判或恢复原锚，绝不误删其他维度锁。
     *  Sweep expired drag locks belonging to {@code sw} only and settle those panels. */
    public static void tickExpiredDrags(ServerLevel sw, long nowMs) {
        if (sw == null) return;
        List<DragOwners.ReleasedClaim> expired = new ArrayList<>();
        OWNERS.sweepIf(nowMs, id -> sw.getEntity(id) instanceof ArPanelEntity, expired);
        for (DragOwners.ReleasedClaim rc : expired) {
            if (sw.getEntity(rc.entityId()) instanceof ArPanelEntity panel) {
                panel.arSettleDrag(sw, rc.moved());
            }
        }
    }

    /** 全维度 tick 结束后清扫实体已彻底离场的超时孤儿锁（防跨维度内存泄漏）。
     *  Purge expired orphan locks whose panel no longer exists in any loaded level. */
    public static void purgeOrphanedDrags(java.util.function.IntPredicate existsInAnyLevel, long nowMs) {
        if (existsInAnyLevel != null) {
            OWNERS.purgeMissing(nowMs, existsInAnyLevel);
        }
    }

    /** 玩家登出时立刻释放其持有的全部面板锁，并在面板所属维度结清状态（防跨维度漏结清）。
     *  Release all drag locks held by a logging-out player and settle each in its own ServerLevel. */
    public static void onPlayerLoggedOut(UUID player, Iterable<ServerLevel> allLevels) {
        if (player == null) return;
        List<DragOwners.ReleasedClaim> released = new ArrayList<>();
        OWNERS.releasePlayer(player, released);
        if (allLevels == null) return;
        for (DragOwners.ReleasedClaim rc : released) {
            for (ServerLevel sw : allLevels) {
                if (sw.getEntity(rc.entityId()) instanceof ArPanelEntity panel) {
                    panel.arSettleDrag(sw, rc.moved());
                    break;
                }
            }
        }
    }

    /** 玩家登出单维度重载。 / Single-level convenience overload for logout. */
    public static void onPlayerLoggedOut(UUID player, ServerLevel sw) {
        onPlayerLoggedOut(player, sw == null ? null : List.of(sw));
    }

    @Override public @NotNull Type<? extends CustomPacketPayload> type() { return TYPE; }

    /** 非法位姿也交给 decide，确保 END 释放持有者的锁。 / Let decide release the holder even on a bad END. */
    Verdict checkTarget(double curX, double curY, double curZ, Vec3 eye) {
        if (phase == PHASE_BEGIN || phase == PHASE_CANCEL) return Verdict.OK;
        if (carriesOrientation(phase)) {
            // 只接受单位四元数的舍入误差，正向比较也排除 NaN 和平方溢出。
            // Allow only unit-quaternion roundoff. The positive check excludes NaN and overflow too.
            float normSq = qx * qx + qy * qy + qz * qz + qw * qw;
            if (!(Math.abs(normSq - 1f) <= 1e-4f)) return Verdict.BAD_COORDS;
        }
        return MoveRules.check(curX, curY, curZ, x, y, z, eye.x, eye.y, eye.z, null);
    }

    /** 旧包保留服务端朝向。实体应用时统一归一化。 / Legacy packets keep server orientation. The entity normalizes on apply. */
    WorldPose targetPose(Quaternionf current) {
        return new WorldPose(x, y, z, carriesOrientation(phase) ? new Quaternionf(qx, qy, qz, qw) : current);
    }

    public void handle(IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer sp)) return;
            if (!(sp.level() instanceof ServerLevel sw)) return;
            Phase kind = kind();
            if (kind == null) return;                                    // 未知阶段 / unknown phase
            if (!(sw.getEntity(entityId) instanceof ArPanelEntity panel)) return; // 真实面板 / a real panel

            BlockPos host = panel.getGraphPos();
            UUID who = sp.getUUID();
            var eye = sp.getEyePosition();
            long nowMs = System.currentTimeMillis();
            // 先结清本维度已过期的拖动锁（含当前面板若刚超时），防止 decide 内 sweep 漏掉重判
            // Settle any expired drags in this level first so decide's sweep never skips re-anchoring.
            tickExpiredDrags(sw, nowMs);

            // END 裁定会销毁锁，先留住本人的有效快照。 / END consumes the claim, so retain the holder's snapshot.
            var closing = kind == Phase.END ? OWNERS.liveClaim(entityId, who, nowMs) : null;
            // 仅能移动本人打开的面板，普通全屏编辑者与同图别的面板操作者都无权拖动。
            // Neither fullscreen editors nor operators of other panels of the same graph may move this panel.
            boolean bound = ArPanelSessions.sessionId(sp, panel) > 0;
            Verdict target = checkTarget(panel.getX(), panel.getY(), panel.getZ(), eye);

            // 在当前维度清扫作用域内跑 decide：绝不静默删掉其他维度面板的过期锁
            // Scope sweep inside decide to sw so other levels' expired locks are never silently dropped.
            Decision d = OWNERS.runWithSweepScope(id -> sw.getEntity(id) instanceof ArPanelEntity, () ->
                MoveRules.decide(kind,
                    EditSessionRegistry.getEditors(sw, host).contains(who),
                    bound && ArPanelSessions.canReach(sp, host),
                    MoveRules.distSq(panel.getX(), panel.getY(), panel.getZ(), eye.x, eye.y, eye.z),
                    target, OWNERS, entityId, who, nowMs, kind == Phase.BEGIN
                        ? new DragPose(new WorldPose(panel.getX(), panel.getY(), panel.getZ(),
                            panel.arWorldOrientation()), panel.arAnchor()) : null));
            if (d == Decision.GRABBED) return;                            // 起手不落位 / a grab moves nothing
            if (phase == PHASE_CANCEL) {
                if (closing == null) return;
                // 取消与松手共用所有权和当前会话门，所有候选位姿都来自服务端。
                // Cancel shares release's ownership and session gates. Every candidate is server-owned.
                var restore = d == Decision.SETTLED && closing.start() != null
                    ? closing.start().restore(anchor -> ArPanelSableBridge.resolveLogicalWorldPose(sw, anchor),
                        pose -> legalTarget(sw, pose.x(), pose.y(), pose.z()))
                    : null;
                if (restore != null) panel.arRestoreDrag(restore.world(), restore.anchor());
                else panel.arSettleDrag(sw, closing.moved(), true);
                return;
            }
            if ((d == Decision.MOVED || d == Decision.SETTLED) && legalTarget(sw, x, y, z)) {
                WorldPose next = targetPose(panel.arWorldOrientation());
                if (d == Decision.MOVED) {
                    OWNERS.markMoved(entityId, who, nowMs);
                    panel.arMoveToWorldPose(next);
                } else {
                    // 合法释放：按最终世界落点重新判定 Sable 锚定并广播完整位姿
                    // Legal release: re-evaluate Sable anchor at the final drop point and sync.
                    panel.arApplyWorldPoseAndReanchor(sw, next, true, null);
                }
                return;
            }
            // 收口包被拒绝（落点非法 / 实心方块 / 越距）时，decide 已释放锁：
            // 若拖动中移动过面板，就地重判锚定；若从未移动过则恢复旧锚。
            // Closing packet was refused after decide released the lock: re-anchor if the panel
            // moved mid-drag, otherwise leave the intact old anchor alone.
            if (closing != null) {
                panel.arSettleDrag(sw, closing.moved());
            }
        });
    }

    /** 落点合法性：区块已加载、世界边界内、中心不在实心方块里。
     *  Target legality: chunk loaded, inside the world border, centre not inside a solid block. */
    private static boolean legalTarget(ServerLevel sw, double x, double y, double z) {
        BlockPos bp = BlockPos.containing(x, y, z);
        if (!sw.isLoaded(bp) || !sw.getWorldBorder().isWithinBounds(bp)) return false;
        return sw.getBlockState(bp).getCollisionShape(sw, bp).isEmpty();
    }
}
