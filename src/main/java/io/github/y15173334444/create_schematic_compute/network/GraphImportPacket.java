package io.github.y15173334444.create_schematic_compute.network;

import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * 图文件导入落地请求（客户端 → 服务端，plan：docs/sidebar-file-system-plan.md §5）。
 * 载荷本体（压缩 NBT）先经 {@code BlobDataPacket} 分片上传（SongSync 同款顺序契约：
 * 同一 TCP 连接保序，引用包到达时重组必已完成），本包只带 {@code blobId} 引用 +
 * 目标作用域（{@code ownerNodeId}，-1 = 主图）与落位锚点（客户端视口中心的图坐标）。
 * 服务端在**自己的权威图**上做全有或全无的解析 / 严格同型 / 准入 / 落图（
 * {@link EditSessionRegistry#applyGraphImport}），成功后落盘 + 全量同步全体编辑者。
 *
 * <p>这条通道**不是** issue #17 退役的整图上传：那是「客户端快照整体替换服务端图」
 * （把服务端回退、冲掉并发编辑）；导入是**追加式**片段（新增节点加入，不动既有节点），
 * 且服务端逐节点过准入门后由服务端分配 id 落图——并发编辑只可能看到新增，不会被回退。
 * 「新建图」的清空语义走既有删除管线（逐 REMOVE_NODE op），不经本包。
 *
 * <p>Graph file import landing request (client → server). The payload (compressed NBT)
 * travels first as {@code BlobDataPacket} chunks (the SongSync ordering contract: same
 * TCP connection, so reassembly is done by the time this reference arrives); this packet
 * carries only the {@code blobId} reference + the target scope ({@code ownerNodeId},
 * -1 = main graph) and the drop anchor (the client viewport center in graph coordinates).
 * The server runs an all-or-nothing parse / strict same-type / admission / insertion on
 * <b>its own authoritative graph</b> ({@link EditSessionRegistry#applyGraphImport}), then
 * persists and full-syncs every editor.
 *
 * <p>This channel is <b>not</b> the whole-graph upload retired with issue #17: that one
 * replaced the server graph with a client snapshot (rolling the server back, stomping
 * concurrent edits); import is an <b>additive</b> fragment (new nodes only, existing ones
 * untouched) whose per-node admission and server-assigned ids keep concurrency
 * append-only. "New graph" rides the existing delete pipeline (per-node REMOVE_NODE ops),
 * never this packet.
 */
public record GraphImportPacket(BlockPos pos, int ownerNodeId, int anchorX, int anchorY,
                                int blobId) implements CustomPacketPayload {

    public static final Type<GraphImportPacket> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(SchematicCompute.MOD_ID, "graph_import"));

    public static final StreamCodec<ByteBuf, GraphImportPacket> CODEC = StreamCodec.composite(
        BlockPos.STREAM_CODEC, GraphImportPacket::pos,
        ByteBufCodecs.VAR_INT, GraphImportPacket::ownerNodeId,
        ByteBufCodecs.VAR_INT, GraphImportPacket::anchorX,
        ByteBufCodecs.VAR_INT, GraphImportPacket::anchorY,
        ByteBufCodecs.VAR_INT, GraphImportPacket::blobId,
        GraphImportPacket::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public void handle(IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof net.minecraft.server.level.ServerPlayer sp)) return;
            if (!(sp.level() instanceof net.minecraft.server.level.ServerLevel sl)) return;
            // 守卫链沿 GraphSaveRequestPacket 口径：可达范围 + 编辑会话成员 + BE 解析。
            // The guard chain mirrors GraphSaveRequestPacket: reach + edit-session
            // membership + BE resolution.
            if (!ArPanelSessions.canReach(sp, pos)) return;
            if (!EditSessionRegistry.getEditors(sl, pos).contains(sp.getUUID())) return;
            var gbe = io.github.y15173334444.create_schematic_compute.graph.EditSessionTargets
                .resolve(sp.level().getBlockEntity(pos));
            if (gbe == null || gbe.getNodeGraph() == null) return;

            String err = EditSessionRegistry.applyGraphImport(sl, pos, sp, gbe,
                ownerNodeId, anchorX, anchorY, blobId);
            if (err == null) {
                // 导入没有逐节点 op，面板副本需要同步落图结果。
                // Import emits no node ops, so refresh panel copies from the committed graph.
                ArPanelGraphPacket.refresh(sl, pos);
                sp.displayClientMessage(net.minecraft.network.chat.Component.translatable(
                    "gui.create_schematic_compute.files_imported").withStyle(
                    net.minecraft.ChatFormatting.GREEN), true);
            } else {
                sp.displayClientMessage(net.minecraft.network.chat.Component.translatable(
                    "gui.create_schematic_compute.files_import_failed",
                    err).withStyle(net.minecraft.ChatFormatting.RED), true);
            }
        });
    }
}
