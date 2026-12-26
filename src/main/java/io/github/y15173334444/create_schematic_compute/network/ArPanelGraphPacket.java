package io.github.y15173334444.create_schematic_compute.network;

import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import io.github.y15173334444.create_schematic_compute.blocks.GraphBlockEntities;
import io.github.y15173334444.create_schematic_compute.blocks.GraphBlockEntity;
import io.github.y15173334444.create_schematic_compute.entity.ArPanelEntity;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;

/**
 * 服务端直送面板图。会话号 0 只供旁观，正数回应一次具体的开屏。空载荷通知该副本失效。
 * Direct panel snapshot. Session zero is read-only, positive IDs answer a specific open,
 * and an empty payload invalidates the matching copy.
 *
 * @param dimension 宿主维度 / host dimension
 * @param panelUuid 面板持久 ID / persistent panel ID
 * @param sessionId 开屏号 / open request number
 * @param chunk     图坐标和面板实体 ID 随分片传输 / chunk addressed by graph position and panel entity ID
 */
public record ArPanelGraphPacket(ResourceLocation dimension, UUID panelUuid, int sessionId, BlobDataPacket chunk)
        implements CustomPacketPayload {
    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();
    private static final AtomicInteger NEXT_TRANSFER = new AtomicInteger();

    public static final Type<ArPanelGraphPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(SchematicCompute.MOD_ID, "ar_panel_graph"));
    public static final StreamCodec<ByteBuf, ArPanelGraphPacket> CODEC = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC, ArPanelGraphPacket::dimension,
            UUIDUtil.STREAM_CODEC, ArPanelGraphPacket::panelUuid,
            ByteBufCodecs.VAR_INT, ArPanelGraphPacket::sessionId,
            BlobDataPacket.CODEC, ArPanelGraphPacket::chunk,
            ArPanelGraphPacket::new);
    public static volatile BiConsumer<ArPanelGraphPacket, @Nullable ArPanelGraphSnapshot> clientHandler;

    @Override public Type<ArPanelGraphPacket> type() { return TYPE; }
    public BlockPos pos() { return chunk.pos(); }
    public int panelId() { return chunk.nodeId(); }

    public static void handle(ArPanelGraphPacket pkt, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            var handler = clientHandler;
            if (handler == null || ctx.player() == null || pkt.sessionId < 0) return;
            var level = ctx.player().level();
            if (!level.dimension().location().equals(pkt.dimension)) return;
            var part = pkt.chunk;
            if (part.blobType() != BlobType.RAW_BYTES) return;
            if (part.totalChunks() == 1 && part.sequenceNum() == 0 && part.chunkData().length == 0) {
                handler.accept(pkt, null);
                return;
            }
            byte[] bytes = pkt.assemble();
            if (bytes == null) return;
            ArPanelGraphSnapshot snapshot;
            try {
                snapshot = ArPanelGraphSnapshot.decode(bytes, level.registryAccess());
            } catch (IOException | RuntimeException ex) {
                LOGGER.warn("Invalid AR panel snapshot for {}", pkt.pos(), ex);
                handler.accept(pkt, null);
                return;
            }
            handler.accept(pkt, snapshot);
        });
    }

    // 单包直读，分片按面板、开屏号和传输号隔离。 / Inline small snapshots, isolate larger transfers per open.
    @Nullable byte[] assemble() {
        if (sessionId < 0 || chunk.blobType() != BlobType.RAW_BYTES || chunk.chunkData().length == 0
                || chunk.chunkData().length > BlobDataPacket.MAX_CHUNK_SIZE) return null;
        if (chunk.totalChunks() == 1) return chunk.sequenceNum() == 0 ? chunk.chunkData() : null;
        return BlobRegistry.receivePanel(chunk, panelUuid, sessionId);
    }

    public static void unavailable(ServerPlayer player, BlockPos pos, int panelId, UUID uuid, int sessionId) {
        var empty = new BlobDataPacket(pos, 0, BlobType.RAW_BYTES, panelId, 0, 1, new byte[0]);
        PacketDistributor.sendToPlayer(player,
                new ArPanelGraphPacket(player.level().dimension().location(), uuid, sessionId, empty));
    }

    /** 追踪开始或 JOIN 时仅发给请求者。 / Only the new tracker or joining editor receives this snapshot. */
    public static boolean send(ServerPlayer player, ArPanelEntity panel, int sessionId) {
        if (!(panel.level() instanceof ServerLevel level) || level != player.serverLevel() || panel.isRemoved()) {
            unavailable(player, panel.getGraphPos(), panel.getId(), panel.getUUID(), sessionId);
            return false;
        }
        return deliver(player, panel, sessionId, prepare(level, panel.getGraphPos()));
    }

    /** 只有导入等无法表示成增量操作的替换需要全量刷新。 / Refresh only for whole-graph replacements such as import. */
    public static void refresh(ServerLevel level, BlockPos pos) {
        if (ArPanelSessions.viewers(level, pos).isEmpty()) return;
        Prepared prepared = prepare(level, pos);
        ArPanelSessions.forEachViewer(level, pos, (player, panel) ->
                deliver(player, panel, ArPanelSessions.sessionId(player, panel), prepared));
    }

    private record Prepared(GraphBlockEntity host, byte[] bytes) {}

    private static @Nullable Prepared prepare(ServerLevel level, BlockPos pos) {
        var host = GraphBlockEntities.resolve(ArPanelSessions.loadedHost(level, pos));
        if (host == null) return null;
        try {
            var snapshot = ArPanelGraphSnapshot.capture(host);
            return snapshot == null ? null : new Prepared(host, snapshot.encode(level.registryAccess()));
        } catch (IOException | RuntimeException ex) {
            LOGGER.warn("Unable to encode AR graph at {}", pos, ex);
            return null;
        }
    }

    private static boolean deliver(ServerPlayer player, ArPanelEntity panel, int sessionId, @Nullable Prepared graph) {
        if (graph == null) {
            unavailable(player, panel.getGraphPos(), panel.getId(), panel.getUUID(), sessionId);
            return false;
        }
        var dimension = panel.level().dimension().location();
        int transfer = NEXT_TRANSFER.incrementAndGet();
        for (var part : BlobDataPacket.chunkBytes(panel.getGraphPos(), transfer, BlobType.RAW_BYTES,
                panel.getId(), graph.bytes)) {
            PacketDistributor.sendToPlayer(player, new ArPanelGraphPacket(dimension, panel.getUUID(), sessionId, part));
        }
        ArPanelLiveSync.sendEval(player, graph.host);
        return true;
    }
}
