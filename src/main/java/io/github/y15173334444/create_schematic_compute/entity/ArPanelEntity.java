package io.github.y15173334444.create_schematic_compute.entity;

import io.github.y15173334444.create_schematic_compute.client.renderer.ArPanelBasis;
import io.github.y15173334444.create_schematic_compute.client.renderer.ArPanelPoseTracker;
import io.github.y15173334444.create_schematic_compute.compat.ArPanelAnchorCodec;
import io.github.y15173334444.create_schematic_compute.compat.ArPanelAnchorStateMachine;
import io.github.y15173334444.create_schematic_compute.compat.ArPanelSableBridge;
import io.github.y15173334444.create_schematic_compute.compat.ArPanelSableBridge.LookupStatus;
import io.github.y15173334444.create_schematic_compute.compat.ArPanelSableMath;
import io.github.y15173334444.create_schematic_compute.compat.ArPanelSableMath.LocalAnchor;
import io.github.y15173334444.create_schematic_compute.compat.ArPanelSableMath.WorldPose;
import io.github.y15173334444.create_schematic_compute.network.ArPanelCamera;
import io.github.y15173334444.create_schematic_compute.network.ArPanelMovePacket;
import io.github.y15173334444.create_schematic_compute.network.ArPanelPoseSyncPacket;
import io.github.y15173334444.create_schematic_compute.network.ArPanelSessions;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * AR 图面板：世界里悬浮的图编辑窗口（单人操作、多人观看）。
 * The AR graph panel: a floating graph-editor window in the world (one operator and multiple viewers).
 *
 * <p>图身份 = (level, {@link #getGraphPos()})，与 {@code GraphOp} 一致——面板只是视图，
 * 编辑仍走既有 op 链路。位姿支持世界锚定（实体世界坐标 + 完整四元数朝向含滚转）与 Sable
 * 锚定（结构 UUID + 局部双精度位置 + 完整局部朝向）：服务端每 tick 经 UUID 查表与
 * {@code logicalPose()} 跟随，客户端按本地 {@code ClientSubLevel.logicalPose()} 平滑，
 * 渲染、点击、头栏与拖动共用同一显示基与位置（绝不使用 {@code renderPose}）。无物理、可存档。</p>
 * <p>Graph identity is (level, {@link #getGraphPos()}), matching {@code GraphOp} — the
 * panel is only a view; edits still ride the existing op pipeline. Supports both world-anchored
 * (world pos + full orientation quaternion carrying roll) and Sable-anchored modes (sub-level
 * UUID + double-precision local pos + full local orientation): the server follows each tick via
 * O(1) UUID lookup and {@code logicalPose()}, clients smooth against local
 * {@code ClientSubLevel.logicalPose()}, and rendering, hit-testing, header and drag all share one
 * display basis and position (never {@code renderPose}). No physics; persistent.</p>
 */
public class ArPanelEntity extends Entity {

    /** 面板默认尺寸（方块，5:3，与虚拟画布 1280×768 同比）。
     *  Default panel size in blocks (5:3, matching the 1280×768 virtual canvas). */
    public static final float PANEL_WIDTH = 2.0f;
    public static final float PANEL_HEIGHT = 1.2f;

    // NBT 键名（批 3：全部可选，旧存档仅含 GraphPos 时无缝兼容为世界锚定）
    // NBT keys (batch 3: all optional; legacy saves carrying only GraphPos load as world-anchored).
    static final String TAG_GRAPH_POS = "GraphPos";
    static final String TAG_ANCHOR_SUBLEVEL = "AnchorSubLevel";
    static final String TAG_ANCHOR_LOCAL_POS = "AnchorLocalPos";
    static final String TAG_ANCHOR_LOCAL_ORIENT = "AnchorLocalOrient";
    static final String TAG_WORLD_ORIENT = "WorldOrient";

    private static final EntityDataAccessor<BlockPos> GRAPH_POS =
        SynchedEntityData.defineId(ArPanelEntity.class, EntityDataSerializers.BLOCK_POS);
    /** Sable 锚定结构 UUID（空 = 世界锚定；原版实体追踪自动同步给后来者与重进玩家）。
     *  Anchored Sable sub-level UUID (empty = world-anchored; auto-synced via vanilla tracking). */
    private static final EntityDataAccessor<Optional<UUID>> ANCHOR_SUBLEVEL =
        SynchedEntityData.defineId(ArPanelEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    /** Sable 局部锚定双精度载荷（CompoundTag 存 7 个 double，避免 ±20M plotgrid 坐标的 float32 量化漂移）。
     *  Double-precision local anchor payload (CompoundTag with 7 doubles avoids float32 drift at ±20M plot coords). */
    private static final EntityDataAccessor<CompoundTag> ANCHOR_LOCAL_POSE =
        SynchedEntityData.defineId(ArPanelEntity.class, EntityDataSerializers.COMPOUND_TAG);
    /** 世界锚定时的完整朝向四元数（含滚转，补足原版实体仅 yRot/xRot 缺滚转）。
     *  Full world-anchored orientation quaternion (roll included, covering vanilla entity's missing roll). */
    private static final EntityDataAccessor<Quaternionf> WORLD_ORIENT =
        SynchedEntityData.defineId(ArPanelEntity.class, EntityDataSerializers.QUATERNION);

    /** 客户端开屏钩子（ClientSetup 注入；common 类不 import client 类——同 PortableTerminalItem 先例）。
     *  Client screen-opening hook (injected by ClientSetup; the common class never imports
     *  client classes — the PortableTerminalItem precedent). */
    @FunctionalInterface
    public interface ScreenOpener {
        void open(ArPanelEntity panel);
    }

    /** 仅客户端赋值 / assigned on the client only. */
    public static ScreenOpener screenOpener;

    static {
        // 接通 Sable 子级移除回调（compat → entity 反向解耦）
        // Wire the Sable sub-level removal callback (keeps compat decoupled from entity).
        ArPanelSableBridge.setRemovalSink(ArPanelEntity::onSableSubLevelRemoved);
    }

    // ── 服务端权威状态 / server-authoritative state ──
    // 服务器只保留实体存续期间的图视角，不保存操作者画面或未提交的内容。
    // Retain only the graph camera for this entity's lifetime, never the operator's pixels or drafts.
    public ArPanelCamera arLastCamera = ArPanelCamera.DEFAULT;
    private final GraphBinding binding = new GraphBinding();
    private @Nullable LocalAnchor serverAnchor;
    private final ArPanelAnchorStateMachine anchorState = new ArPanelAnchorStateMachine(false);
    private Quaternionf serverWorldOrient = new Quaternionf();
    private boolean worldOrientExplicit;

    // ── 客户端缓存（避免每帧解包 SynchedEntityData）/ client-side cache (zero per-frame tag parsing) ──
    private @Nullable LocalAnchor clientAnchor;
    private Quaternionf syncedWorldOrient = new Quaternionf();
    private boolean syncedWorldOrientExplicit;

    public ArPanelEntity(EntityType<?> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        // 保留旧版同步默认值 ZERO，只有服务端在尚未绑定时显式标记空地址。
        // Retain the legacy sync default ZERO. Only the server marks an unassigned address.
        if (!level.isClientSide) this.entityData.set(GRAPH_POS, GraphBinding.UNBOUND);
    }

    /** 图坐标随实体存档，缺失计时仅在服务端连续确认无宿主时累积。
     * Persist the address, but count only consecutive server ticks of confirmed absence. */
    static final class GraphBinding {
        // 原点是合法地址。BlockPos 可传输的最低 Y（-2048）低于所有维度的建造下限。
        // The origin is valid. The lowest encodable Y (-2048) lies below every build limit.
        static final BlockPos UNBOUND = new BlockPos(0, -(1 << (BlockPos.PACKED_Y_LENGTH - 1)), 0);
        static final int GRACE_TICKS = 100;
        private int missingTicks;

        static BlockPos readPosition(CompoundTag tag) {
            int[] a = tag.getIntArray(TAG_GRAPH_POS);
            if (a.length != 3) return UNBOUND;
            var pos = new BlockPos(a[0], a[1], a[2]);
            // 拒绝发包时会截断成其他坐标的坏存档。 / Reject corrupt positions that would wrap on the wire.
            return pos.equals(BlockPos.of(pos.asLong())) ? pos : UNBOUND;
        }

        void reset() {
            missingTicks = 0;
        }

        boolean shouldDiscard(boolean missing) {
            missingTicks = missing ? missingTicks + 1 : 0;
            return missingTicks >= GRACE_TICKS;
        }
    }

    /** 宿主图方块坐标（图身份的一半）/ the host graph block position (half the identity). */
    public BlockPos getGraphPos() {
        return this.entityData.get(GRAPH_POS);
    }

    /** 服务端设置宿主图方块坐标 / server-side setter for the host graph block position. */
    public void setGraphPos(BlockPos pos) {
        binding.reset();
        if (!pos.equals(getGraphPos())) arLastCamera = ArPanelCamera.DEFAULT;
        this.entityData.set(GRAPH_POS, pos);
    }

    /** 服务端当前锚定结构 UUID（未锚定为 null）/ current server anchor UUID (null when world-anchored). */
    public @Nullable UUID arAnchorSubLevelUuid() {
        return serverAnchor != null ? serverAnchor.subLevelUuid() : null;
    }

    /** 服务端当前局部锚点（未锚定为 null）/ current server local anchor (null when world-anchored). */
    public @Nullable LocalAnchor arAnchor() {
        return serverAnchor;
    }

    /** 服务端权威完整朝向（含滚转）/ server-authoritative full orientation (roll included). */
    public Quaternionf arWorldOrientation() {
        if (!level().isClientSide && worldOrientExplicit) {
            return new Quaternionf(serverWorldOrient);
        }
        return ArPanelSableMath.fromYawPitchDeg(getYRot(), getXRot());
    }

    // ── 服务端：在线面板索引（批 2 op 中继 + 批 3 每 tick 跟随与移除解锚）──
    //    Server-side: live panel index (batch-2 op relay + batch-3 per-tick follow & removal).
    private static final Set<ArPanelEntity> LIVE =
        java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());

    // 客户端和集成服务端分开维护。按帧只访问面板，避免全世界实体扫描。
    // Keep client and integrated server indices separate. Only visit panels each frame.
    private static final Set<ArPanelEntity> CLIENT_PANELS =
        java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());

    private static final Set<ArPanelEntity> CLIENT_VIEW = java.util.Collections.unmodifiableSet(CLIENT_PANELS);

    public static Set<ArPanelEntity> clientPanels() { return CLIENT_VIEW; }

    public static void clearClientPanels() { CLIENT_PANELS.clear(); }

    @Override
    public void onAddedToLevel() {
        super.onAddedToLevel();
        binding.reset();
        if (level() != null) (level().isClientSide ? CLIENT_PANELS : LIVE).add(this);
    }

    @Override
    public void onRemovedFromLevel() {
        super.onRemovedFromLevel();
        if (level() != null) (level().isClientSide ? CLIENT_PANELS : LIVE).remove(this);
    }

    /** 服务端当前在场的面板（仅服务端线程读）。 / The panels currently live (server thread only). */
    public static Set<ArPanelEntity> livePanels() {
        return LIVE;
    }

    /**
     * 服务端每 tick 检查全部在场面板的图绑定、Sable 跟随和本维度拖动超时。
     * Check graph bindings, Sable follow and drag timeouts for all live panels on the server.
     */
    public static void tickServerSableFollow(ServerLevel sw) {
        if (sw == null || sw.isClientSide) return;
        ArPanelSableBridge.ensureObserverRegistered(sw);
        long nowMs = System.currentTimeMillis();
        ArPanelMovePacket.tickExpiredDrags(sw, nowMs);
        if (LIVE.isEmpty()) return;
        for (ArPanelEntity p : java.util.List.copyOf(LIVE)) {
            if (p.level() != sw || !p.isAlive()) continue;
            // 图绑定与面板的落点、锚定和观看人数无关。移除会触发原版停止追踪。
            // Binding is independent of placement, anchor and viewers. Removal stops tracking.
            if (p.binding.shouldDiscard(ArPanelSessions.isHostMissing(sw, p.getGraphPos()))) {
                ArPanelMovePacket.cancelDrag(p.getId());
                p.discard();
                continue;
            }
            if (p.serverAnchor == null) continue;
            boolean dragging = ArPanelMovePacket.isBeingDragged(p.getId(), nowMs);
            LookupStatus status = dragging
                ? LookupStatus.PRESENT // 拖动中跳过查询与缺席计数 / skip lookup & missing count while dragging
                : ArPanelSableBridge.probeSubLevelStatus(sw, p.serverAnchor.subLevelUuid());
            ArPanelAnchorStateMachine.TickAction action = p.anchorState.onServerTick(
                dragging,
                status == LookupStatus.PRESENT,
                status == LookupStatus.IN_HOLDING);
            if (action == ArPanelAnchorStateMachine.TickAction.FOLLOW) {
                ArPanelSableBridge.resolveLogicalWorldPose(sw, p.serverAnchor)
                    .ifPresent(p::applyServerFollowPose);
            } else if (action == ArPanelAnchorStateMachine.TickAction.UNANCHOR_FALLBACK) {
                p.detachToWorldFallback(sw);
            }
        }
    }

    /** 处理 Sable 子级移除事件：区分真实销毁（立即解锚保留最后世界位姿）与暂时卸载（保留锚定等待重载）。
     *  Handle a Sable sub-level removal callback: real removal detaches immediately at the last
     *  world pose; temporary unload keeps the anchor waiting for reload. */
    public static void onSableSubLevelRemoved(UUID subLevelUuid, boolean realRemoval) {
        if (subLevelUuid == null) return;
        for (ArPanelEntity p : java.util.List.copyOf(LIVE)) {
            if (!p.isAlive() || p.level() == null || p.level().isClientSide) continue;
            p.arOnSableSubLevelRemoved(subLevelUuid, realRemoval);
        }
    }

    /** 单个面板响应子级移除（真实销毁 → 解锚并同步最后世界位姿；暂时卸载 → 标记卸载态）。
     *  Per-panel removal reaction (real removal → detach and sync; unload → mark unloaded). */
    void arOnSableSubLevelRemoved(UUID subLevelUuid, boolean realRemoval) {
        if (serverAnchor == null || !subLevelUuid.equals(serverAnchor.subLevelUuid())) return;
        if (anchorState.onSubLevelRemoved(realRemoval) && level() instanceof ServerLevel sw) {
            detachToWorldFallback(sw);
        } else if (!realRemoval) {
            // 卸载时同步一次最终朝向，保留局部锚点。 / Publish the final rotation once on unload, retaining the anchor.
            setServerWorldOrient(arWorldOrientation());
        }
    }

    /**
     * 服务端按给定世界位姿落位并以<b>面板中心世界落点</b>重新判定 Sable 锚定（召唤、重召唤、
     * 拖放释放与超时收口共用）。
     * Place the panel at the given world pose on the server and re-evaluate its Sable anchor from
     * the <b>panel centre's world drop point</b> (shared by summon, re-summon, drag release and
     * timeout settlement).
     */
    public void arApplyWorldPoseAndReanchor(ServerLevel sw, WorldPose target,
                                            boolean broadcastSync, @Nullable ServerPlayer alsoSelf) {
        WorldPose canonical = applyServerWorldPose(target);
        ArPanelSableBridge.anchorAtWorldPoint(sw, canonical)
            .ifPresentOrElse(this::installServerAnchor, this::clearServerAnchor);
        if (broadcastSync) {
            ArPanelPoseSyncPacket.broadcastTracking(this, false, alsoSelf);
        }
    }

    private WorldPose applyServerWorldPose(WorldPose target) {
        WorldPose canonical = target.canonical();
        float[] yp = ArPanelSableMath.toYawPitchDeg(canonical.orientation());
        moveTo(canonical.x(), canonical.y(), canonical.z(), yp[0], yp[1]);
        setServerWorldOrient(canonical.orientation());
        return canonical;
    }

    /** 撤销时恢复原锚，避免在重叠区域绑定到另一结构。
     *  Restore the original anchor on cancel so overlapping structures cannot steal it. */
    public void arRestoreDrag(WorldPose target, @Nullable LocalAnchor anchor) {
        applyServerWorldPose(target);
        if (anchor != null) installServerAnchor(anchor);
        else clearServerAnchor();
        ArPanelPoseSyncPacket.broadcastTracking(this, true, null);
    }

    /**
     * 拖动中（合法 {@code PHASE_MOVE}）：更新世界位姿与朝向。若面板此前带着旧 Sable 锚，
     * 在<b>首个合法 MOVE</b> 即解除旧锚并广播 {@code anchored=false} 同步包，让旁观客户端立刻
     * 退出旧锚跟随、拖动者松手后也不会被旧锚拉回。
     * Mid-drag legal move: updates world pose and orientation. On the <b>first legal MOVE</b>,
     * detaches any old Sable anchor immediately and broadcasts {@code anchored=false} so
     * spectators follow the drag instead of sticking to the old anchor and the dragger is not
     * snapped back on release.
     */
    public void arMoveToWorldPose(WorldPose target) {
        applyServerWorldPose(target);
        if (serverAnchor != null) {
            clearServerAnchor();
            anchorState.onDragDetachedOldAnchor();
            ArPanelPoseSyncPacket.broadcastTracking(this, false, null);
        } else {
            anchorState.markDragMoved();
        }
    }

    /**
     * 拖动结束或超时 / 拒绝收口 / 登出：只要本次拖动应用过合法移动（包括原本无锚拖进船体的情况），
     * 即按最后合法世界落点重判锚定并广播同步；无合法移动则不改原锚。
     * Settle a drag on release, timeout, refused closing or logout: whenever at least one legal
     * move landed (including dragging a previously unanchored panel into a sub-level), re-evaluate
     * the Sable anchor at the last legal world drop point and broadcast; otherwise leave anchor as is.
     */
    public void arSettleDrag(ServerLevel sw, boolean hadValidMove) {
        arSettleDrag(sw, hadValidMove, false);
    }

    /** 无法撤销时直接同步最后合法位姿，即使从未落位也纠正客户端预测。
     *  When undo is blocked, snap to the last legal pose even if no move landed. */
    public void arSettleDrag(ServerLevel sw, boolean hadValidMove, boolean snap) {
        if (anchorState.onDragFinished(hadValidMove)) {
            WorldPose current = new WorldPose(getX(), getY(), getZ(), arWorldOrientation()).canonical();
            ArPanelSableBridge.anchorAtWorldPoint(sw, current)
                .ifPresentOrElse(this::installServerAnchor, this::clearServerAnchor);
        } else if (!snap) return;
        ArPanelPoseSyncPacket.broadcastTracking(this, snap, null);
    }

    /** 服务端应用每 tick 跟随位姿（只更新世界位置与完整朝向，不动锚点）。
     *  Apply the per-tick server follow pose (updates world pos and full orientation only). */
    private void applyServerFollowPose(WorldPose pose) {
        WorldPose canonical = pose.canonical();
        float[] yp = ArPanelSableMath.toYawPitchDeg(canonical.orientation());
        moveTo(canonical.x(), canonical.y(), canonical.z(), yp[0], yp[1]);
        serverWorldOrient.set(canonical.orientation());
        worldOrientExplicit = true;
    }

    /** 解除 Sable 锚定回落为世界锚定，保留最后世界位姿与完整朝向并同步追踪者。
     *  Detach from Sable back to world-anchored, preserving the last world pose and full orientation. */
    private void detachToWorldFallback(ServerLevel sw) {
        setServerWorldOrient(arWorldOrientation());
        clearServerAnchor();
        ArPanelPoseSyncPacket.broadcastTracking(this, false, null);
    }

    private void installServerAnchor(LocalAnchor anchor) {
        LocalAnchor c = anchor.canonical();
        serverAnchor = c;
        anchorState.setAnchored();
        this.entityData.set(ANCHOR_SUBLEVEL, Optional.of(c.subLevelUuid()));
        this.entityData.set(ANCHOR_LOCAL_POSE, ArPanelAnchorCodec.writeLocalAnchorPoseTag(c));
    }

    private void clearServerAnchor() {
        serverAnchor = null;
        anchorState.clearAnchor();
        this.entityData.set(ANCHOR_SUBLEVEL, Optional.empty());
        this.entityData.set(ANCHOR_LOCAL_POSE, new CompoundTag());
    }

    private void setServerWorldOrient(Quaternionf q) {
        Quaternionf c = ArPanelSableMath.isFiniteUnitQuaternion(q)
            ? ArPanelSableMath.canonicalize(q) : new Quaternionf();
        serverWorldOrient.set(c);
        worldOrientExplicit = true;
        this.entityData.set(WORLD_ORIENT, new Quaternionf(c));
    }

    // ── 客户端显示位姿（批 2 + 批 3 完整朝向与 Sable logicalPose 平滑）──
    //    原版实体位置只由服务端同步改写；显示位（位置 + 四元数朝向）独立存在：
    //    Sable 锚定时按本地 ClientSubLevel.logicalPose() 连续平滑，世界锚定时按服务端同步
    //    smoothstep 逼近，拖动预测期间直写、放置后短暂等待权威位姿。
    //    Vanilla entity position is changed only by server sync; displayed pose (position + full
    //    quaternion) lives separately: Sable-anchored panels smooth against local
    //    ClientSubLevel.logicalPose(), world-anchored panels glide to server sync, and local drag
    //    prediction holds the placement briefly until confirmed.
    private final ArPanelPoseTracker pose = new ArPanelPoseTracker();
    private @Nullable LocalAnchor anchorAtPlacement;

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (level() == null || !level().isClientSide) return;
        if (ANCHOR_SUBLEVEL.equals(key) || ANCHOR_LOCAL_POSE.equals(key)) {
            refreshClientAnchor();
        } else if (WORLD_ORIENT.equals(key)) {
            Quaternionf q = this.entityData.get(WORLD_ORIENT);
            if (ArPanelSableMath.isFiniteUnitQuaternion(q)) {
                syncedWorldOrient.set(ArPanelSableMath.canonicalize(q));
                syncedWorldOrientExplicit = true;
                pose.onAuthorityOrientation(syncedWorldOrient);
            }
        }
    }

    private void refreshClientAnchor() {
        Optional<UUID> uid = this.entityData.get(ANCHOR_SUBLEVEL);
        if (uid.isEmpty()) {
            clientAnchor = null;
            return;
        }
        clientAnchor = ArPanelAnchorCodec.readLocalAnchorPoseTag(uid.get(), this.entityData.get(ANCHOR_LOCAL_POSE));
    }

    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {
        boolean client = level() != null && level().isClientSide;
        double ox = client ? arDisplayX() : 0, oy = client ? arDisplayY() : 0, oz = client ? arDisplayZ() : 0;
        super.lerpTo(x, y, z, yRot, xRot, steps); // 原版同步位照常落地 / the vanilla-synced position lands as usual
        if (client) pose.onAuthority(ox, oy, oz, x, y, z);
    }

    /** 客户端收到服务端权威完整位姿同步包（含滚转；不触碰原版实体位置）。
     *  Client received an authoritative full-pose sync packet (roll included; leaves entity pos alone). */
    public void arOnAuthorityPose(double x, double y, double z, Quaternionf orient,
                                  boolean snap, boolean anchored) {
        if (level() == null || !level().isClientSide) return;
        // 解锚同步包可能早于 SynchedEntityData 到达：先退出子级跟随，避免该包被旧跟随态吞掉
        // A detach sync packet can beat SynchedEntityData: leave sub-level follow first so the
        // authoritative world pose is not ignored.
        if (!anchored) {
            clientAnchor = null;
            pose.clearSubLevelFollow();
        }
        Quaternionf q = ArPanelSableMath.isFiniteUnitQuaternion(orient)
            ? ArPanelSableMath.canonicalize(orient) : arDisplayOrientation();
        syncedWorldOrient.set(q);
        syncedWorldOrientExplicit = true;
        pose.onAuthorityPose(x, y, z, q, arDisplayOrientation(), snap);
    }

    /** 每帧推进一次显示位更新（无参重载委托给 partialTick=1）。 / Advance display pose (default partialTick=1). */
    public void arAdvanceSmoothing() {
        arAdvanceSmoothing(1.0f);
    }

    /**
     * 每帧推进一次显示位更新（渲染前由 {@code RenderGuiEvent.Pre} 传入 {@code partialTick}）：
     * Sable 锚定时按 {@code sub.lastPose() → sub.logicalPose()} 做 position/pivot/scale lerp 与
     * orientation slerp 后直出显示位（零二次低通、禁 {@code renderPose}）；拖动预测优先；世界
     * 锚定面板保留批 2 smoothstep 平滑。
     * Advance display pose once per frame (called from {@code RenderGuiEvent.Pre} with
     * {@code partialTick}): Sable-anchored panels interpolate {@code sub.lastPose() → logicalPose()}
     * directly (no secondary low-pass filter, never {@code renderPose}); drag prediction takes
     * precedence; world-anchored panels keep batch-2 smoothstep.
     */
    public void arAdvanceSmoothing(float partialTick) {
        // 完整位姿可能早于局部锚数据。等待期间跳过旧锚，新的同步锚可立即跟随。
        // A full pose can precede anchor data. Skip the old anchor during the wait and follow a fresh one immediately.
        if (pose.awaitingPlacement()
            && pose.holdPlacement(System.nanoTime(), getX(), getY(), getZ(),
                syncedWorldOrientExplicit ? syncedWorldOrient : null)
            && clientAnchor != null && clientAnchor == anchorAtPlacement) return;
        anchorAtPlacement = null;
        if (pose.predicting()) return;
        if (level() != null && level().isClientSide && clientAnchor != null) {
            Optional<WorldPose> logical =
                ArPanelSableBridge.resolveInterpolatedLogicalWorldPose(level(), clientAnchor, partialTick);
            if (logical.isPresent()) {
                pose.followSubLevel(logical.get());
                // 客户端暂时丢失结构时保留滚转。 / Retain roll if the client temporarily loses the structure.
                syncedWorldOrient.set(logical.get().orientation());
                syncedWorldOrientExplicit = true;
            } else {
                pose.clearSubLevelFollow();
            }
        } else {
            pose.clearSubLevelFollow();
        }
        pose.advance();
    }

    /** 显示位（渲染、点击、头栏、拖动四处同源）/ displayed position (single source for all four). */
    public double arDisplayX() { return pose.x(getX()); }
    public double arDisplayY() { return pose.y(getY()); }
    public double arDisplayZ() { return pose.z(getZ()); }

    /** 显示完整朝向四元数（含滚转）/ displayed full orientation quaternion (roll included). */
    public Quaternionf arDisplayOrientation() {
        Quaternionf fallback = syncedWorldOrientExplicit
            ? syncedWorldOrient
            : ArPanelSableMath.fromYawPitchDeg(getYRot(), getXRot());
        return pose.orientation(fallback);
    }

    /** 显示面板基（右手系，渲染、点击、头栏、拖动同源）/ displayed panel basis (right-handed, shared). */
    public ArPanelBasis.Basis arDisplayBasis() {
        return ArPanelBasis.fromQuaternion(arDisplayOrientation());
    }

    /** 本地拖动预测：只写显示位（保留当前朝向），不碰实体位置。
     *  Local drag prediction: writes display pos only (preserving current orientation), never entity pos. */
    public void arPredict(double x, double y, double z) {
        pose.predict(x, y, z);
    }

    /** 本地拖动预测（含显式锁定朝向）：只写显示位与朝向，不碰实体位置。
     *  Local drag prediction with explicit locked orientation (display only, never entity pos). */
    public void arPredict(double x, double y, double z, @Nullable Quaternionf orient) {
        pose.predict(x, y, z, orient);
    }

    /** 已发送放置请求，保留最终预测位姿等待确认。 / Keep the predicted pose after sending the placement. */
    public void arAwaitPlacement() {
        anchorAtPlacement = clientAnchor;
        pose.awaitPlacement(System.nanoTime());
    }

    /** 结束本地预测：显示位从预测位滑回最新权威位，继续跟随原版同步。
     *  End the local prediction: the display glides from the prediction to the latest authority
     *  and keeps following the vanilla sync. */
    public void arEndPrediction() {
        pose.endPrediction(getX(), getY(), getZ());
    }

    /** 结束本地预测（带权威朝向）。 / End local prediction with authoritative orientation. */
    public void arEndPrediction(@Nullable Quaternionf orient) {
        pose.endPrediction(getX(), getY(), getZ(), orient);
    }

    // ── NBT 持久化（含旧存档兼容与坏数据回落）/ NBT persistence (legacy-safe & malformed-safe) ──

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(GRAPH_POS, BlockPos.ZERO);
        builder.define(ANCHOR_SUBLEVEL, Optional.empty());
        builder.define(ANCHOR_LOCAL_POSE, new CompoundTag());
        builder.define(WORLD_ORIENT, new Quaternionf());
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        setGraphPos(GraphBinding.readPosition(tag));
        Quaternionf loadedWorldOrient = ArPanelAnchorCodec.readQuaternionTag(tag, ArPanelAnchorCodec.TAG_WORLD_ORIENT);
        if (loadedWorldOrient != null) {
            setServerWorldOrient(loadedWorldOrient);
        } else {
            serverWorldOrient.set(ArPanelSableMath.fromYawPitchDeg(getYRot(), getXRot()));
            worldOrientExplicit = false;
        }
        LocalAnchor loadedAnchor = ArPanelAnchorCodec.readAnchorFromSaveTag(tag);
        if (loadedAnchor != null) {
            installServerAnchor(loadedAnchor);
        } else {
            clearServerAnchor();
        }
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        BlockPos p = getGraphPos();
        tag.putIntArray(TAG_GRAPH_POS, new int[] {p.getX(), p.getY(), p.getZ()});
        ArPanelAnchorCodec.writeQuaternionTag(tag, ArPanelAnchorCodec.TAG_WORLD_ORIENT, arWorldOrientation());
        if (serverAnchor != null) {
            ArPanelAnchorCodec.writeAnchorToSaveTag(serverAnchor, tag);
        }
    }

    @Override
    public boolean shouldBeSaved() {
        // 面板是世界资产（召唤后常驻），需要落盘；与 ControlSeatEntity 的 noSave 相反。
        // The panel is a world asset (summoned once, stays); it must persist — the
        // opposite of ControlSeatEntity's noSave.
        return true;
    }

    @Override
    public boolean isPickable() {
        // 批 1 起右键打开编辑器（射线命中走自有的面板四边形求交，这里给个基础可点性）
        // Right-click opens the editor from batch 1 on (ray hits use the panel quad
        // intersection; basic pickability here).
        return true;
    }

    @Override
    public net.minecraft.world.InteractionResult interact(
            net.minecraft.world.entity.player.Player player, net.minecraft.world.InteractionHand hand) {
        // 客户端右键 = 打开 AR 交互屏；服务端只回 CONSUME（编辑走既有 op 通道，不经实体）。
        // 是否已有远程图由客户端钩子判断。实体本身不以本地 BE 为开屏条件。
        // Client right-click opens the AR interaction screen; the server only answers
        // CONSUME. A missing remote chunk says nothing about the host. Let the server decide on join.
        if (player.level().isClientSide && screenOpener != null) {
            screenOpener.open(this);
            return net.minecraft.world.InteractionResult.SUCCESS;
        }
        return net.minecraft.world.InteractionResult.CONSUME;
    }

    /** 图宿主是否可解析（客户端判定）/ whether the graph host resolves (client-side). */
    public boolean hasBoundGraph() {
        if (level() == null) return false;
        return io.github.y15173334444.create_schematic_compute.blocks.GraphBlockEntities
            .resolve(level().getBlockEntity(getGraphPos())) != null
            || io.github.y15173334444.create_schematic_compute.graph.EditSessionTargets
            .resolve(level().getBlockEntity(getGraphPos())) != null;
    }
}
