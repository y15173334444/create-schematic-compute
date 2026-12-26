package io.github.y15173334444.create_schematic_compute.network;

import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.Optional;

/**
 * 服务端 → 客户端：宿主运行开关或单个发布节点的冲突标志。两者以往只随方块更新同步。
 * Server → client: the host's run switch or one publisher's conflict flag. Both used to
 * travel only with block updates.
 */
public record ArPanelStatePacket(BlockPos pos, boolean value, Optional<Publisher> publisher)
        implements CustomPacketPayload {
    public static final Type<ArPanelStatePacket> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(SchematicCompute.MOD_ID, "ar_panel_state"));

    /** 主图的 ownerNodeId 为 -1，子图取封装节点 id。 / Main graph uses -1, subgraphs use the enclosing id. */
    public record Publisher(int ownerNodeId, int nodeId, String channel) {
        private static final StreamCodec<ByteBuf, Publisher> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, Publisher::ownerNodeId,
            ByteBufCodecs.VAR_INT, Publisher::nodeId,
            ByteBufCodecs.STRING_UTF8, Publisher::channel,
            Publisher::new);
    }

    public ArPanelStatePacket(BlockPos pos, boolean running) {
        this(pos, running, Optional.empty());
    }

    public static final StreamCodec<ByteBuf, ArPanelStatePacket> CODEC = StreamCodec.composite(
        BlockPos.STREAM_CODEC, ArPanelStatePacket::pos,
        ByteBufCodecs.BOOL, ArPanelStatePacket::value,
        ByteBufCodecs.optional(Publisher.CODEC), ArPanelStatePacket::publisher,
        ArPanelStatePacket::new);

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(ArPanelStatePacket packet, IPayloadContext ctx) {
        ctx.enqueueWork(packet::dispatch);
    }

    void dispatch() {
        if (publisher.isEmpty()) {
            var sink = ArPanelLiveSync.running;
            if (sink != null) sink.accept(pos, value);
            return;
        }
        var lookup = ArPanelLiveSync.graphAt;
        var graph = lookup == null ? null : lookup.apply(pos);
        var target = publisher.get();
        if (graph == null || target.ownerNodeId < -1) return;
        if (target.ownerNodeId >= 0) {
            var owner = graph.findNode(target.ownerNodeId);
            if (owner == null || owner.subGraph == null) return;
            graph = owner.subGraph;
        }
        // 改名中的旧回执不能覆盖新频道。 / Ignore a late flag for the previous channel name.
        var node = graph.findNode(target.nodeId);
        if (node != null && (node.type == NodeType.BUS_OUT || node.type == NodeType.PRIVATE_OUT)
                && target.channel.equals(node.signalName)) node.busConflict = value;
    }
}
