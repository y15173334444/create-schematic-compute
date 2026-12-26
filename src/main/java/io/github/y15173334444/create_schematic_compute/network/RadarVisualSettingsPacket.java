package io.github.y15173334444.create_schematic_compute.network;

import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import io.github.y15173334444.create_schematic_compute.blocks.RadarBlockEntity;
import io.netty.buffer.ByteBuf;
import io.netty.handler.codec.DecoderException;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.Nullable;

/** 雷达显示设置增量，null 表示不修改该字段。 / Radar visual delta; null leaves the field untouched. */
public record RadarVisualSettingsPacket(BlockPos pos, @Nullable Integer displayStyle, @Nullable Integer displayScale,
                                        @Nullable Float displayX, @Nullable Float displayY, @Nullable Float displayZ)
        implements CustomPacketPayload {
    public static final Type<RadarVisualSettingsPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(SchematicCompute.MOD_ID, "radar_visual_settings"));

    private static final int STYLE = 1, SCALE = 2, X = 4, Y = 8, Z = 16;

    public static final StreamCodec<ByteBuf, RadarVisualSettingsPacket> CODEC = new StreamCodec<>() {
        @Override public RadarVisualSettingsPacket decode(ByteBuf buf) {
            BlockPos pos = BlockPos.STREAM_CODEC.decode(buf);
            int mask = buf.readUnsignedByte();
            if ((mask & ~(STYLE | SCALE | X | Y | Z)) != 0) throw new DecoderException("Unknown radar visual field");
            return new RadarVisualSettingsPacket(pos,
                (mask & STYLE) != 0 ? buf.readInt() : null,
                (mask & SCALE) != 0 ? buf.readInt() : null,
                (mask & X) != 0 ? buf.readFloat() : null,
                (mask & Y) != 0 ? buf.readFloat() : null,
                (mask & Z) != 0 ? buf.readFloat() : null);
        }

        @Override public void encode(ByteBuf buf, RadarVisualSettingsPacket p) {
            BlockPos.STREAM_CODEC.encode(buf, p.pos);
            buf.writeByte(p.mask());
            if (p.displayStyle != null) buf.writeInt(p.displayStyle);
            if (p.displayScale != null) buf.writeInt(p.displayScale);
            if (p.displayX != null) buf.writeFloat(p.displayX);
            if (p.displayY != null) buf.writeFloat(p.displayY);
            if (p.displayZ != null) buf.writeFloat(p.displayZ);
        }
    };

    private int mask() {
        return (displayStyle != null ? STYLE : 0) | (displayScale != null ? SCALE : 0)
            | (displayX != null ? X : 0) | (displayY != null ? Y : 0) | (displayZ != null ? Z : 0);
    }

    boolean complete() { return mask() == (STYLE | SCALE | X | Y | Z); }

    @Override public Type<RadarVisualSettingsPacket> type() { return TYPE; }

    public void handle(IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer player) || mask() == 0) return;
            var radar = RadarSettingsPacket.editableRadar(player, pos);
            if (radar != null) applyTo(radar, player);
        });
    }

    /** 两种入口的视觉改动都要同步给设备追踪者。 / Both edit paths update device trackers. */
    void applyTo(RadarBlockEntity radar, ServerPlayer player) {
        var delta = changesAgainst(radar.displayStyle, radar.displayScale, radar.displayX, radar.displayY, radar.displayZ);
        if (delta.mask() == 0) return;
        delta.apply(radar);
        radar.setChanged();
        new RadarVisualSyncPacket(delta).sendToWatchers(player);
    }

    /** 校验客户端输入，只保留服务端实际变化。 / Validate client input and retain only actual server-side changes. */
    RadarVisualSettingsPacket changesAgainst(int style, int scale, float x, float y, float z) {
        return new RadarVisualSettingsPacket(pos,
            changedInt(displayStyle, style, 0, 1), changedInt(displayScale, scale, 1, 32),
            changedOffset(displayX, x), changedOffset(displayY, y), changedOffset(displayZ, z));
    }

    private static @Nullable Integer changedInt(@Nullable Integer requested, int current, int min, int max) {
        if (requested == null) return null;
        int validated = Math.clamp(requested, min, max);
        return validated != current ? validated : null;
    }

    private static @Nullable Float changedOffset(@Nullable Float requested, float current) {
        return requested != null && Float.isFinite(requested) && Float.compare(requested, current) != 0 ? requested : null;
    }

    /** 仅应用已校验的权威字段。 / Apply only the validated, authoritative fields. */
    void apply(RadarBlockEntity radar) {
        if (displayStyle != null) radar.displayStyle = displayStyle;
        if (displayScale != null) radar.displayScale = displayScale;
        if (displayX != null) radar.displayX = displayX;
        if (displayY != null) radar.displayY = displayY;
        if (displayZ != null) radar.displayZ = displayZ;
    }
}
