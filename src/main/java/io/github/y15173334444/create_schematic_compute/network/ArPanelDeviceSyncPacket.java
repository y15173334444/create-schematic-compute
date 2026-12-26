package io.github.y15173334444.create_schematic_compute.network;

import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import io.github.y15173334444.create_schematic_compute.blocks.AmplifierComputerBlockEntity;
import io.github.y15173334444.create_schematic_compute.blocks.MonitorBlockEntity;
import io.github.y15173334444.create_schematic_compute.blocks.RadarBlockEntity;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.Direction;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;

/**
 * 只把设备设置发给打开面板的编辑者。即使客户端没有追踪宿主区块也能独立接收。
 * Only a panel editor receives these settings, independently of client-side host tracking.
 */
public record ArPanelDeviceSyncPacket(ArPanelDevicePacket update, Direction facing) implements CustomPacketPayload {
    public static final Type<ArPanelDeviceSyncPacket> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(SchematicCompute.MOD_ID, "ar_panel_device_sync"));
    // 预览模型需要设备的实际朝向，只下发一个水平朝向字节。
    // A single horizontal direction byte keeps remote previews aligned with the physical device.
    public static final StreamCodec<ByteBuf, ArPanelDeviceSyncPacket> CODEC = StreamCodec.composite(
        ArPanelDevicePacket.CODEC, ArPanelDeviceSyncPacket::update,
        ByteBufCodecs.BYTE.map(b -> Direction.from2DDataValue(b), d -> (byte) d.get2DDataValue()),
        ArPanelDeviceSyncPacket::facing, ArPanelDeviceSyncPacket::new);
    public static volatile Consumer<ArPanelDeviceSyncPacket> clientHandler;

    @Override public Type<ArPanelDeviceSyncPacket> type() { return TYPE; }

    public static void handle(ArPanelDeviceSyncPacket packet, IPayloadContext ctx) {
        ctx.enqueueWork(packet::dispatch);
    }

    void dispatch() {
        var handler = clientHandler;
        if (handler == null || update.sessionId() <= 0) return;
        // 视觉增量只在上行允许，侧栏读数必须完整。
        // Visual deltas are request-only. The sidebar requires a complete group.
        if (update.settings() instanceof RadarVisualSettingsPacket visual && !visual.complete()) return;
        handler.accept(this);
    }

    /**
     * 每次开屏独立记录上次下发值。雷达分扫描和视觉两组，只有变化的组需要重发。
     * Track each opening independently. Radar scan and visual settings change separately.
     */
    static final class Sent {
        private CustomPacketPayload primary;
        private RadarVisualSettingsPacket visual;
        private Direction facing;

        void invalidateScan() {
            if (primary instanceof RadarSettingsPacket) primary = null;
        }

        boolean update(CustomPacketPayload value, @Nullable CustomPacketPayload request) {
            CustomPacketPayload previous;
            if (value instanceof RadarVisualSettingsPacket display) {
                previous = visual;
                visual = display;
            } else {
                previous = primary;
                primary = value;
            }
            // 校验修正了提交值时也回推，避免本地预览停在无效值。
            // Also correct optimistic edits rejected or adjusted by validation.
            return !value.equals(previous)
                || (request != null && request.getClass() == value.getClass() && !value.equals(request));
        }

        void sync(ServerPlayer player, ArPanelSessions.Binding binding, BlockEntity host,
                  @Nullable CustomPacketPayload request) {
            if (!(host instanceof RadarBlockEntity || host instanceof MonitorBlockEntity
                    || host instanceof AmplifierComputerBlockEntity)) return;
            var pos = binding.graph().pos();
            var current = host.getBlockState().getOptionalValue(HorizontalDirectionalBlock.FACING).orElse(Direction.NORTH);
            if (current != facing) {
                facing = current;
                primary = null;
            }
            if (host instanceof RadarBlockEntity radar) {
                send(player, binding, new RadarSettingsPacket(pos, radar.scanRange, radar.scanMode,
                    radar.showPlayers, radar.showMobs, radar.showSable, radar.lockMode, radar.excludeHost,
                    radar.lockDistance), request);
                send(player, binding, new RadarVisualSettingsPacket(pos, radar.displayStyle, radar.displayScale,
                    radar.displayX, radar.displayY, radar.displayZ), request);
            } else if (host instanceof MonitorBlockEntity monitor) {
                send(player, binding, new MonitorSettingsPacket(pos, monitor.getScreenWidth(), monitor.getScreenLength(),
                    monitor.getScreenX(), monitor.getScreenY(), monitor.getScreenZ(), monitor.getScreenRoll(),
                    monitor.getScreenPitch(), monitor.getScreenYaw(), monitor.isHudMode(),
                    monitor.getVirtualImageScale()), request);
            } else if (host instanceof AmplifierComputerBlockEntity amp) {
                send(player, binding, new AmplifierSettingsPacket(pos, amp.monitoredNode), request);
            }
        }

        private void send(ServerPlayer player, ArPanelSessions.Binding binding,
                          CustomPacketPayload value, @Nullable CustomPacketPayload request) {
            if (!update(value, request)) return;
            var packet = new ArPanelDevicePacket(binding.graph().pos(), binding.panelId(), binding.panelUuid(),
                binding.sessionId(), value);
            PacketDistributor.sendToPlayer(player, new ArPanelDeviceSyncPacket(packet, facing));
        }
    }
}
