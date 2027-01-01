package io.github.y15173334444.create_schematic_compute.network;

import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import io.github.y15173334444.create_schematic_compute.graph.GraphEditCorrection;
import io.github.y15173334444.create_schematic_compute.graph.GraphOp;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.OpExecutor;
import io.github.y15173334444.create_schematic_compute.graph.OpType;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;

import io.netty.buffer.ByteBuf;
import io.github.y15173334444.create_schematic_compute.client.editor.GraphEditor;

/**
 * S→C 同步数据包：服务端将已应用的图编辑操作广播给其他正在编辑的客户端。
 * <p>
 * S→C sync packet: the server broadcasts an applied graph-edit op to other
 * editors. This separate type is necessary because NeoForge does not allow
 * registering the same {@link CustomPacketPayload.Type} for both
 * {@code playToServer} and {@code playToClient} directions.
 *
 * @param op the graph operation to synchronize / 需要同步的图操作
 */
public record GraphEditOpSyncPacket(GraphOp op) implements CustomPacketPayload {

    /**
     * 数据包类型标识符，用于 NeoForge 网络注册。
     * <p>
     * Packet type identifier used for NeoForge network registration.
     * The {@link ResourceLocation} is derived from the mod id and a fixed
     * path to ensure uniqueness across the network channel.
     */
    public static final Type<GraphEditOpSyncPacket> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(SchematicCompute.MOD_ID, "graph_edit_op_sync"));

    /**
     * 流编解码器：复用 {@link GraphEditOpPacket#CODEC} 的逻辑，
     * 将 {@link GraphOp} 封装为同步包进行编解码。
     * <p>
     * Stream codec that reuses {@link GraphEditOpPacket#CODEC} logic by
     * wrapping/unwrapping the inner {@link GraphOp} in a sync-packet
     * envelope. This avoids duplicating the serialization logic.
     */
    public static final StreamCodec<ByteBuf, GraphEditOpSyncPacket> CODEC =
        new StreamCodec<>() {
            @Override public GraphEditOpSyncPacket decode(ByteBuf buf) {
                // 仅在同步包边界还原请求号，供客户端区分新旧编辑会话。
                // Restore the request ID at the sync boundary so the editor can distinguish sessions.
                var op = GraphEditOpPacket.CODEC.decode(buf).op();
                if (op.type() == OpType.REJECT && !GraphEditCorrection.hasValue(op) && op.editVersion() < 0)
                    op = GraphEditCorrection.tag(op, -op.editVersion());
                return new GraphEditOpSyncPacket(op);
            }
            @Override public void encode(ByteBuf buf, GraphEditOpSyncPacket pkt) {
                // 旧客户端把正请求号当作有值校正，可能把无值的移动拒绝回写成 (0, 0)。
                // Older clients treat positive IDs as corrections. Negate only valueless receipt IDs
                // on the wire so a refused move cannot reset a node to (0, 0).
                var op = pkt.op();
                if (op.type() == OpType.REJECT && !GraphEditCorrection.hasValue(op) && op.editVersion() > 0)
                    op = GraphEditCorrection.tag(op, -op.editVersion());
                GraphEditOpPacket.CODEC.encode(buf, new GraphEditOpPacket(op));
            }
        };

    @Override public @NotNull Type<? extends CustomPacketPayload> type() { return TYPE; }

    /**
     * 客户端处理入口：接收服务端下发的远程操作，将其应用到本地图数据结构上。
     * <p>
     * Client-side handler: receives a remote op pushed by the server and
     * applies it to the local node-graph data so the world stays in sync.
     *
     * @param pkt the sync packet carrying the remote operation / 携带远程操作的同步数据包
     * @param ctx NeoForge 网络上下文，提供 player 和线程调度 / NeoForge network context providing player access and thread scheduling
     */
    public static void handle(GraphEditOpSyncPacket pkt, IPayloadContext ctx) {
        // 将实际工作调度到主线程执行，避免并发修改图数据结构
        // Enqueue work on the main thread to avoid concurrent modification of graph data
        ctx.enqueueWork(() -> {
            if (ctx.player() == null) return;
            var mc = net.minecraft.client.Minecraft.getInstance();
            // P2-6 撤销恢复：为 OpExecutor 注入客户端注册表访问（恢复 ENCAPSULATION 子图
            // 里的物品需要；Supplier 式惰性读取当前 level，随维度切换取新值）。与服务端
            // GraphEditOpPacket.handleServer 的注入同款。
            // P2-6 undo restore: inject the client registry access into OpExecutor (needed to
            // restore ItemStacks inside a restored ENCAPSULATION sub-graph; read lazily so a
            // dimension switch picks up the new level). Mirrors the server-side injection in
            // GraphEditOpPacket.handleServer.
            OpExecutor.setRegistryAccess(mc.level != null ? mc.level.registryAccess() : null);

            // 编辑器先走已有 UI 路径。只读面板和设备可能是同一对象，也可能有独立副本。
            // Apply through the editor first. Panels and tracked devices may share the same graph.
            var host = GraphEditor.getActiveHost();
            NodeGraph edited = null;
            if (host != null && pkt.op().graphPos().equals(host.getBlockPos())) {
                host.onRemoteOp(pkt.op());
                edited = host.getGraph();
            }
            if (pkt.op().type() == OpType.REJECT) return;
            var level = mc.level;
            if (level != null) {
                var lookup = ArPanelLiveSync.graphAt;
                var panel = lookup == null ? null : lookup.apply(pkt.op().graphPos());
                if (panel != null || edited == null) {
                    var gbe = io.github.y15173334444.create_schematic_compute.blocks.GraphBlockEntities
                        .resolve(level.getBlockEntity(pkt.op().graphPos()));
                    applyToCopies(pkt.op(), edited, panel, gbe == null ? null : gbe.getNodeGraph());
                }
            }
        });
    }

    /** 每个实例恰好消费一次，切换设备区块追踪不会让 TOGGLE 翻两次。
     *  Apply once per object, even as chunk tracking changes. A double toggle would cancel itself. */
    static void applyToCopies(GraphOp op, NodeGraph edited, NodeGraph panel, NodeGraph device) {
        if (op.type() == OpType.REJECT) return;
        if (panel != null && panel != edited) applyCopy(panel, op, edited);
        if (device != null && device != panel && device != edited)
            applyCopy(device, op, edited != null ? edited : panel);
    }

    private static NodeGraph scope(NodeGraph root, int owner, boolean create) {
        if (owner < 0) return root;
        var parent = root.findNode(owner);
        if (parent == null || parent.type != NodeType.ENCAPSULATION) return null;
        if (parent.subGraph == null && create) parent.subGraph = new NodeGraph();
        return parent.subGraph;
    }

    private static void applyCopy(NodeGraph root, GraphOp op, NodeGraph applied) {
        var graph = scope(root, op.ownerNodeId(), true);
        if (graph == null) return;
        if (op.type() == OpType.SET_SONG && applied != null) {
            // Blob 一次性消费。其余副本复制已经解析好的结果，避免再次 poll。
            // Blobs are single-use. Copy the decoded result instead of polling again.
            var src = scope(applied, op.ownerNodeId(), false);
            var node = src == null ? null : src.findNode(op.targetNodeId());
            var target = graph.findNode(op.targetNodeId());
            if (node == null || node.type != NodeType.MUSIC) {
                OpExecutor.apply(graph, op, false);
            } else if (node.song != null && target != null && target.type == NodeType.MUSIC) {
                target.song = node.song.copy();
                graph.bumpGeneration();
            }
        } else {
            OpExecutor.apply(graph, op, false);
        }
        if (graph != root) root.invalidateTopo();
    }
}
