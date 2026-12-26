package io.github.y15173334444.create_schematic_compute.network;

import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import io.github.y15173334444.create_schematic_compute.blocks.RadarBlockEntity;
import io.github.y15173334444.create_schematic_compute.compat.SablePoseHelper;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.Nullable;

/** 仅扫描和锁定配置；显示字段走独立的增量通道。 / Scan and lock configuration only; visuals have a separate delta channel. */
public record RadarSettingsPacket(BlockPos pos, int scanRange, int scanMode,
                                  boolean showPlayers, boolean showMobs, boolean showSable,
                                  int lockMode, boolean excludeHost, float lockDistance)
        implements CustomPacketPayload {

    public static final Type<RadarSettingsPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(SchematicCompute.MOD_ID, "radar_scan_settings"));

    public static final StreamCodec<ByteBuf, RadarSettingsPacket> CODEC = new StreamCodec<>() {
        @Override public RadarSettingsPacket decode(ByteBuf buf) {
            return new RadarSettingsPacket(BlockPos.STREAM_CODEC.decode(buf), buf.readInt(), buf.readInt(),
                buf.readBoolean(), buf.readBoolean(), buf.readBoolean(), buf.readInt(), buf.readBoolean(), buf.readFloat());
        }
        @Override public void encode(ByteBuf buf, RadarSettingsPacket p) {
            BlockPos.STREAM_CODEC.encode(buf, p.pos);
            buf.writeInt(p.scanRange); buf.writeInt(p.scanMode);
            buf.writeBoolean(p.showPlayers); buf.writeBoolean(p.showMobs); buf.writeBoolean(p.showSable);
            buf.writeInt(p.lockMode);
            buf.writeBoolean(p.excludeHost);
            buf.writeFloat(p.lockDistance);
        }
    };

    @Override public Type<RadarSettingsPacket> type() { return TYPE; }

    public void handle(IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer player)) return;
            var radar = editableRadar(player, pos);
            if (radar != null) applyTo(radar);
        });
    }

    /** 两种编辑入口各自鉴权，再走同一组校验。 / Both editors authorize first and share validation. */
    void applyTo(RadarBlockEntity radar) {
        radar.scanRange = Math.clamp(scanRange, 1, 128);
        radar.scanMode = Math.clamp(scanMode, 0, 1);
        radar.showPlayers = showPlayers;
        radar.showMobs = showMobs;
        radar.showSable = showSable;
        radar.lockMode = Math.clamp(lockMode, 0, 1);
        radar.excludeHost = excludeHost;
        radar.lockDistance = Float.isFinite(lockDistance) ? Math.max(0f, lockDistance) : 0f;
        radar.setChanged();
    }

    /** 两种配置共用会话成员和可达性校验。 / Both settings channels share edit-session and reach checks. */
    @Nullable
    static RadarBlockEntity editableRadar(ServerPlayer player, BlockPos pos) {
        ServerLevel level = player.serverLevel();
        if (!EditSessionRegistry.getEditors(level, pos).contains(player.getUUID())) return null;
        if (!SablePacketHelper.isWithinReachableRange(player, pos, 16384.0)) return null;
        return SablePoseHelper.findBlockEntity(level, pos) instanceof RadarBlockEntity radar ? radar : null;
    }
}
