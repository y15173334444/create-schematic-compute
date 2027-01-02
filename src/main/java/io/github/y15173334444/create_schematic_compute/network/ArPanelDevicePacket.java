package io.github.y15173334444.create_schematic_compute.network;

import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import io.github.y15173334444.create_schematic_compute.blocks.AmplifierComputerBlockEntity;
import io.github.y15173334444.create_schematic_compute.blocks.MonitorBlockEntity;
import io.github.y15173334444.create_schematic_compute.blocks.RadarBlockEntity;
import io.netty.buffer.ByteBuf;
import io.netty.handler.codec.DecoderException;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

/**
 * AR 设备设置只允许四种原有载荷。线上只传内层的坐标，鉴权与写入必然指向同一设备。
 * AR settings allow only four existing payloads. The wire carries a single position so
 * authorization and application always target the same device.
 */
public record ArPanelDevicePacket(BlockPos pos, int panelId, UUID panelUuid, int sessionId,
                                  CustomPacketPayload settings) implements CustomPacketPayload {
    public static final Type<ArPanelDevicePacket> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(SchematicCompute.MOD_ID, "ar_panel_device"));

    public ArPanelDevicePacket {
        if (!pos.equals(position(settings))) throw new IllegalArgumentException("AR device position mismatch");
    }

    private static BlockPos position(CustomPacketPayload settings) {
        return switch (settings) {
            case RadarSettingsPacket p -> p.pos();
            case RadarVisualSettingsPacket p -> p.pos();
            case MonitorSettingsPacket p -> p.pos();
            case AmplifierSettingsPacket p -> p.pos();
            default -> throw new IllegalArgumentException("Unsupported AR device settings");
        };
    }

    private static final int SCAN = 0, VISUAL = 1, MONITOR = 2, AMPLIFIER = 3;
    private static final StreamCodec<ByteBuf, CustomPacketPayload> SETTINGS = new StreamCodec<>() {
        @Override public CustomPacketPayload decode(ByteBuf buf) {
            return switch (buf.readUnsignedByte()) {
                case SCAN -> RadarSettingsPacket.CODEC.decode(buf);
                case VISUAL -> RadarVisualSettingsPacket.CODEC.decode(buf);
                case MONITOR -> MonitorSettingsPacket.CODEC.decode(buf);
                case AMPLIFIER -> AmplifierSettingsPacket.CODEC.decode(buf);
                default -> throw new DecoderException("Unknown AR device settings");
            };
        }

        @Override public void encode(ByteBuf buf, CustomPacketPayload settings) {
            switch (settings) {
                case RadarSettingsPacket p -> RadarSettingsPacket.CODEC.encode(buf.writeByte(SCAN), p);
                case RadarVisualSettingsPacket p -> RadarVisualSettingsPacket.CODEC.encode(buf.writeByte(VISUAL), p);
                case MonitorSettingsPacket p -> MonitorSettingsPacket.CODEC.encode(buf.writeByte(MONITOR), p);
                case AmplifierSettingsPacket p -> AmplifierSettingsPacket.CODEC.encode(buf.writeByte(AMPLIFIER), p);
                default -> throw new IllegalArgumentException("Unsupported AR device settings");
            }
        }
    };

    public static final StreamCodec<ByteBuf, ArPanelDevicePacket> CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, ArPanelDevicePacket::panelId,
        UUIDUtil.STREAM_CODEC, ArPanelDevicePacket::panelUuid,
        ByteBufCodecs.VAR_INT, ArPanelDevicePacket::sessionId,
        SETTINGS, ArPanelDevicePacket::settings,
        (id, uuid, session, payload) -> new ArPanelDevicePacket(position(payload), id, uuid, session, payload));

    @Override public Type<ArPanelDevicePacket> type() { return TYPE; }

    public static void handle(ArPanelDevicePacket packet, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer sp) ArPanelSessions.applyDeviceSettings(sp, packet);
        });
    }

    /** 仅操作已鉴权会话中的那个实例，不再查世界。 / Use the authorized instance without a second world lookup. */
    boolean applyTo(BlockEntity host, ServerPlayer player) {
        if (host instanceof RadarBlockEntity radar && settings instanceof RadarSettingsPacket scan) {
            scan.applyTo(radar);
        } else if (host instanceof RadarBlockEntity radar && settings instanceof RadarVisualSettingsPacket visual) {
            visual.applyTo(radar, player);
        } else if (host instanceof MonitorBlockEntity monitor && settings instanceof MonitorSettingsPacket screen) {
            screen.applyTo(monitor);
        } else if (host instanceof AmplifierComputerBlockEntity amp && settings instanceof AmplifierSettingsPacket audio) {
            amp.applySettings(audio.nodeKey());
        } else {
            return false;
        }
        return true;
    }
}
