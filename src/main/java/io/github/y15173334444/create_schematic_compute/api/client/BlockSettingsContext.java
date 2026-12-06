package io.github.y15173334444.create_schematic_compute.api.client;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * 侧栏「方块」设置页构建时交付的上下文（本模组公开 API 的客户端组成部分）：
 * 当前打开编辑器所处方块的位置与客户端方块实体。附属据此读写自己的设备、发自己的包。
 *
 * <p><b>只读引用</b>：方块实体是客户端副本（服务端权威数据以同步包为准）；在服务端
 * 写参数请经附属自己的网络协议（值回调里发）。降级/缺席环境 {@link #blockEntity()}
 * 可为 {@code null}——面板必须空检并自行降级。</p>
 *
 * <p>The context handed to a sidebar Block settings page build (the client-side face of
 * this mod's public API): the position of the block whose editor is open and the client
 * block entity. Addons read/write their own device and send their own packets through it.
 * Read-only reference: the block entity is the client copy (server-authoritative data
 * follows the sync packets) — server-side writes go through the addon's own protocol from
 * the value callback. In degraded/absent environments {@link #blockEntity()} may be
 * {@code null}; panels must null-check and degrade themselves.</p>
 */
public interface BlockSettingsContext {

    /** 宿主方块坐标。/ the host block position.
     *  @return 方块坐标 / the block position */
    BlockPos pos();

    /** 客户端方块实体（可为 null）。/ the client block entity (nullable).
     *  @return 方块实体；缺席为 null / the block entity; null when absent */
    BlockEntity blockEntity();
}
