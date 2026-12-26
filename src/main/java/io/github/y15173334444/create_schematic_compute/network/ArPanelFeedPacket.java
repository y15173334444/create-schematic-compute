package io.github.y15173334444.create_schematic_compute.network;

import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.UUID;
import java.util.function.Consumer;

/**
 * 服务端发布面板状态。开屏号仅回传给本人，代号隔离前后两任操作者。
 * Server-owned panel state. Only the opener gets the session id. Epochs separate successive operators.
 */
public record ArPanelFeedPacket(int panelId, UUID panelUuid, long epoch, int sessionId,
                                Mode mode, String operator, ArPanelCamera camera) implements CustomPacketPayload {
    public enum Mode { IDLE, LIVE, SEND, BUSY }
    public static final Type<ArPanelFeedPacket> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(SchematicCompute.MOD_ID, "ar_panel_feed"));

    public static final StreamCodec<ByteBuf, ArPanelFeedPacket> CODEC = new StreamCodec<>() {
        @Override public ArPanelFeedPacket decode(ByteBuf buf) {
            int id = buf.readInt();
            var uuid = UUIDUtil.STREAM_CODEC.decode(buf);
            long epoch = buf.readLong();
            int session = buf.readInt();
            int tag = buf.readUnsignedByte();
            if (tag >= Mode.values().length) throw new IllegalArgumentException("Invalid panel mode");
            return new ArPanelFeedPacket(id, uuid, epoch, session, Mode.values()[tag],
                ByteBufCodecs.stringUtf8(64).decode(buf), ArPanelCamera.read(buf));
        }

        @Override public void encode(ByteBuf buf, ArPanelFeedPacket packet) {
            buf.writeInt(packet.panelId);
            UUIDUtil.STREAM_CODEC.encode(buf, packet.panelUuid);
            buf.writeLong(packet.epoch).writeInt(packet.sessionId).writeByte(packet.mode.ordinal());
            ByteBufCodecs.stringUtf8(64).encode(buf, packet.operator);
            packet.camera.write(buf);
        }
    };

    /** 只有发给旁观者的 LIVE 通知代表他人持续占用。BUSY 只回应某次申请。
     *  Only a spectator's LIVE feed indicates ongoing occupancy. BUSY answers a single request. */
    public boolean occupiedByOther() {
        return mode == Mode.LIVE && sessionId == 0;
    }

    static void busy(ServerPlayer player, ArPanelJoinPacket opening, String name) {
        PacketDistributor.sendToPlayer(player, new ArPanelFeedPacket(opening.panelId(), opening.panelUuid(),
            0, opening.sessionId(), Mode.BUSY, name, ArPanelCamera.DEFAULT));
    }

    @Override public Type<ArPanelFeedPacket> type() { return TYPE; }
    public static Consumer<ArPanelFeedPacket> clientHandler;
    public static void handle(ArPanelFeedPacket packet, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (clientHandler != null) clientHandler.accept(packet);
        });
    }
}
