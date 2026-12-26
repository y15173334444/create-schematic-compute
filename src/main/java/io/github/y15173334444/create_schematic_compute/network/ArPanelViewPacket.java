package io.github.y15173334444.create_schematic_compute.network;

import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.VarInt;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import java.util.function.Consumer;

/**
 * 按面板会话寻址的只读界面状态。仅上行允许省略 view，单独更新交接视角。
 * Read-only UI state for one panel epoch. Only uploads may omit the view to update the handoff camera.
 */
public record ArPanelViewPacket(int panelId, UUID panelUuid, long epoch, ArPanelCamera camera,
                                @Nullable View view) implements CustomPacketPayload {
    public static final Type<ArPanelViewPacket> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(SchematicCompute.MOD_ID, "ar_panel_view"));

    public static final int MAX_BYTES = 28 * 1024;
    public static final int MAX_DIMENSION = 8192;
    public static final int UPDATES_PER_SECOND = 24;
    public static final long STALE_NS = 2_500_000_000L;
    private static final StreamCodec<ByteBuf, byte[]> DATA = ByteBufCodecs.byteArray(MAX_BYTES);

    public enum Kind { GRAPH, DISPLAY, NBS, PIXEL, BENCHMARK }

    /**
     * 逻辑画布与归一化光标，(-1,-1) 表示隐藏。空详情只复用同一画布、模式和版本的界面。
     * Logical canvas and normalized cursor, hidden at (-1,-1). Empty details reuse only the same
     * canvas, mode and revision. Revisions increase within an epoch.
     */
    public record View(int width, int height, float u, float v, Kind kind, int revision, byte[] details) {
        public View {
            if (width < 1 || width > MAX_DIMENSION || height < 1 || height > MAX_DIMENSION
                    || !(u == -1 && v == -1 || u >= 0 && u <= 1 && v >= 0 && v <= 1)
                    || kind == null || revision <= 0 || details == null || details.length > MAX_BYTES)
                throw new IllegalArgumentException("Invalid AR panel view");
        }

        /** 光标与相机可以独立变化。 / The cursor and camera can change independently. */
        public boolean sameContent(View other) {
            return revision == other.revision && kind == other.kind && width == other.width && height == other.height;
        }
    }

    ArPanelViewPacket withDetails(byte[] details) {
        return new ArPanelViewPacket(panelId, panelUuid, epoch, camera,
            new View(view.width, view.height, view.u, view.v, view.kind, view.revision, details));
    }

    public static final StreamCodec<ByteBuf, ArPanelViewPacket> CODEC = new StreamCodec<>() {
        @Override public ArPanelViewPacket decode(ByteBuf buf) {
            int id = buf.readInt();
            var uuid = UUIDUtil.STREAM_CODEC.decode(buf);
            long epoch = buf.readLong();
            var camera = ArPanelCamera.read(buf);
            if (!buf.readBoolean()) return new ArPanelViewPacket(id, uuid, epoch, camera, null);
            int width = buf.readUnsignedShort(), height = buf.readUnsignedShort();
            float u = buf.readFloat(), v = buf.readFloat();
            int kind = buf.readUnsignedByte();
            if (kind >= Kind.values().length) throw new IllegalArgumentException("Invalid AR panel view kind");
            return new ArPanelViewPacket(id, uuid, epoch, camera,
                new View(width, height, u, v, Kind.values()[kind], VarInt.read(buf), DATA.decode(buf)));
        }

        @Override public void encode(ByteBuf buf, ArPanelViewPacket packet) {
            buf.writeInt(packet.panelId);
            UUIDUtil.STREAM_CODEC.encode(buf, packet.panelUuid);
            buf.writeLong(packet.epoch);
            packet.camera.write(buf);
            var view = packet.view;
            buf.writeBoolean(view != null);
            if (view != null) {
                buf.writeShort(view.width).writeShort(view.height).writeFloat(view.u).writeFloat(view.v);
                buf.writeByte(view.kind.ordinal());
                VarInt.write(buf, view.revision);
                DATA.encode(buf, view.details);
            }
        }
    };

    @Override public Type<ArPanelViewPacket> type() { return TYPE; }
    public static Consumer<ArPanelViewPacket> clientHandler;
    public static void handle(ArPanelViewPacket packet, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (clientHandler != null) clientHandler.accept(packet);
        });
    }
}
