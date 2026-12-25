package io.github.y15173334444.create_schematic_compute.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/**
 * AR 图面板：世界里悬浮的图编辑窗口（多人同见同操作）。
 * The AR graph panel: a floating graph-editor window in the world (shared by all players).
 *
 * <p>图身份 = (level, {@link #getGraphPos()})，与 {@code GraphOp} 一致——面板只是视图，
 * 编辑仍走既有 op 链路。位姿：世界锚定（实体 pos + yRot/xRot）或 Sable 锚定
 * （批 3 引入子级 UUID + 局部位姿）。无物理、可存档。</p>
 * <p>Graph identity is (level, {@link #getGraphPos()}), matching {@code GraphOp} — the
 * panel is only a view; edits still ride the existing op pipeline. Pose: world-anchored
 * (entity pos + yRot/xRot) or Sable-anchored (sub-level UUID + local pose, batch 3).
 * No physics; persistent.</p>
 */
public class ArPanelEntity extends Entity {

    /** 面板默认尺寸（方块，5:3，与虚拟画布 1280×768 同比）。
     *  Default panel size in blocks (5:3, matching the 1280×768 virtual canvas). */
    public static final float PANEL_WIDTH = 2.0f;
    public static final float PANEL_HEIGHT = 1.2f;

    private static final EntityDataAccessor<BlockPos> GRAPH_POS =
        SynchedEntityData.defineId(ArPanelEntity.class, EntityDataSerializers.BLOCK_POS);

    /** 客户端开屏钩子（ClientSetup 注入；common 类不 import client 类——同 PortableTerminalItem 先例）。
     *  Client screen-opening hook (injected by ClientSetup; the common class never imports
     *  client classes — the PortableTerminalItem precedent). */
    @FunctionalInterface
    public interface ScreenOpener {
        void open(ArPanelEntity panel);
    }

    /** 仅客户端赋值 / assigned on the client only. */
    public static ScreenOpener screenOpener;

    public ArPanelEntity(EntityType<?> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    /** 宿主图方块坐标（图身份的一半）/ the host graph block position (half the identity). */
    public BlockPos getGraphPos() {
        return this.entityData.get(GRAPH_POS);
    }

    /** 服务端设置宿主图方块坐标 / server-side setter for the host graph block position. */
    public void setGraphPos(BlockPos pos) {
        this.entityData.set(GRAPH_POS, pos);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(GRAPH_POS, BlockPos.ZERO);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.contains("GraphPos", CompoundTag.TAG_INT_ARRAY)) {
            int[] a = tag.getIntArray("GraphPos");
            if (a.length == 3) setGraphPos(new BlockPos(a[0], a[1], a[2]));
        }
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        BlockPos p = getGraphPos();
        tag.putIntArray("GraphPos", new int[] {p.getX(), p.getY(), p.getZ()});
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
        // 未绑定图设备（graphPos 解析不出图宿主）不闪开屏——直接提示，避免「打开一瞬即被
        // BE 失效自动关屏」的误会（2026-12-25 实证）。
        // Client right-click opens the AR interaction screen; the server only answers
        // CONSUME (edits ride the existing op channel, never the entity). A panel with
        // no bound graph host shows a hint instead of flash-opening (the BE-invalid
        // auto-close would slam it shut — proven 2026-12-25).
        if (player.level().isClientSide && screenOpener != null) {
            if (hasBoundGraph()) {
                screenOpener.open(this);
                return net.minecraft.world.InteractionResult.SUCCESS;
            }
            if (player instanceof net.minecraft.client.player.LocalPlayer lp) {
                lp.displayClientMessage(net.minecraft.network.chat.Component.translatable(
                    "gui.create_schematic_compute.ar_panel.unbound"), true);
            }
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
