package io.github.y15173334444.create_schematic_compute.network;

import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import io.github.y15173334444.create_schematic_compute.blocks.GraphBlockEntities;
import io.github.y15173334444.create_schematic_compute.graph.EvalSnapshot;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.VarInt;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;

/**
 * Server→Client: synchronize Monitor graph evaluation results.
 * <p>服务端→客户端：同步 Monitor 的图评估结果。</p>
 *
 * <p>Replaces the old architecture where clients ran GraphEvaluator locally.
 * After each tick the server evaluates the graph and sends output snapshots
 * via this packet to all tracking clients. Client renderers read the cached
 * results directly without performing local computation.
 * 替代了原先客户端本地运行 GraphEvaluator 的架构。服务端每 tick 评估完成后，
 * 将输出快照通过此包发送给所有追踪客户端。客户端渲染器直接读取缓存的结果而不做本地计算。</p>
 */
public record ClientboundGraphEvalPacket(BlockPos pos, Map<Integer, float[]> outputs, Map<Integer, Float> debugTimes,
                                      Map<Integer, Map<Integer, float[]>> subOutputs,
                                      Map<Integer, Map<Integer, Float>> subDebugTimes,
                                      Map<Integer, Float> formulaSpreads,
                                      Map<Integer, Map<Integer, Float>> subFormulaSpreads)
        implements CustomPacketPayload {

    /** 兼容只传主图进度的调用方。 / Retain callers with root-only progress. */
    public ClientboundGraphEvalPacket(BlockPos pos, Map<Integer, float[]> outputs, Map<Integer, Float> debugTimes,
                                     Map<Integer, Map<Integer, float[]>> subOutputs,
                                     Map<Integer, Map<Integer, Float>> subDebugTimes,
                                     Map<Integer, Float> formulaSpreads) {
        this(pos, outputs, debugTimes, subOutputs, subDebugTimes, formulaSpreads, Map.of());
    }

    public static final Type<ClientboundGraphEvalPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(SchematicCompute.MOD_ID, "graph_eval"));

    /** 追踪首帧与变化广播共用同一组字段。 / Backfill and live updates carry the same fields. */
    public static ClientboundGraphEvalPacket of(BlockPos pos, EvalSnapshot snapshot) {
        return new ClientboundGraphEvalPacket(pos, snapshot.outputs(), snapshot.debugTimes(),
            snapshot.subOutputs(), snapshot.subDebugTimes(), snapshot.formulaSpreads(), snapshot.subFormulaSpreads());
    }

    private static Map<Integer, Float> readFloats(ByteBuf buf) {
        int count = VarInt.read(buf);
        if (count == 0) return Map.of();
        var values = new HashMap<Integer, Float>(count);
        for (int i = 0; i < count; i++) values.put(VarInt.read(buf), buf.readFloat());
        return java.util.Collections.unmodifiableMap(values);
    }

    private static void writeFloats(ByteBuf buf, Map<Integer, Float> values) {
        VarInt.write(buf, values.size());
        for (var entry : values.entrySet()) {
            VarInt.write(buf, entry.getKey());
            buf.writeFloat(entry.getValue());
        }
    }

    private static Map<Integer, Map<Integer, Float>> readSubFloats(ByteBuf buf) {
        int count = VarInt.read(buf);
        if (count == 0) return Map.of();
        var children = new HashMap<Integer, Map<Integer, Float>>(count);
        for (int i = 0; i < count; i++) children.put(VarInt.read(buf), readFloats(buf));
        return java.util.Collections.unmodifiableMap(children);
    }

    private static void writeSubFloats(ByteBuf buf, Map<Integer, Map<Integer, Float>> children) {
        VarInt.write(buf, children.size());
        for (var entry : children.entrySet()) {
            VarInt.write(buf, entry.getKey());
            writeFloats(buf, entry.getValue());
        }
    }

    public static final StreamCodec<ByteBuf, ClientboundGraphEvalPacket> CODEC = new StreamCodec<>() {
        @Override
        public ClientboundGraphEvalPacket decode(ByteBuf buf) {
            BlockPos pos = BlockPos.STREAM_CODEC.decode(buf);
            int size = VarInt.read(buf);
            var outputs = new HashMap<Integer, float[]>(size);
            for (int i = 0; i < size; i++) {
                int nodeId = VarInt.read(buf);
                int len = VarInt.read(buf);
                float[] arr = new float[len];
                for (int j = 0; j < len; j++) arr[j] = buf.readFloat();
                outputs.put(nodeId, arr);
            }
            var debugTimes = readFloats(buf);
            // 子图输出（ENCAPSULATION sub-graph outputs）
            int subCount = VarInt.read(buf);
            Map<Integer, Map<Integer, float[]>> subOutputs;
            if (subCount == 0) {
                subOutputs = java.util.Collections.emptyMap();
            } else {
                subOutputs = new HashMap<>(subCount);
                for (int si = 0; si < subCount; si++) {
                    int encapId = VarInt.read(buf);
                    int nodeCount = VarInt.read(buf);
                    var subMap = new HashMap<Integer, float[]>(nodeCount);
                    for (int ni = 0; ni < nodeCount; ni++) {
                        int nodeId = VarInt.read(buf);
                        int len = VarInt.read(buf);
                        float[] arr = new float[len];
                        for (int j = 0; j < len; j++) arr[j] = buf.readFloat();
                        subMap.put(nodeId, arr);
                    }
                    subOutputs.put(encapId, subMap);
                }
            }
            var subDebugTimes = readSubFloats(buf);
            var formulaSpreads = readFloats(buf);
            // 旧快照和仅主图活动的快照在此结束。 / Legacy and root-only payloads end here.
            Map<Integer, Map<Integer, Float>> subSpreads = buf.isReadable() ? readSubFloats(buf) : Map.of();
            return new ClientboundGraphEvalPacket(pos, outputs, debugTimes, subOutputs, subDebugTimes,
                formulaSpreads, subSpreads);
        }

        @Override
        public void encode(ByteBuf buf, ClientboundGraphEvalPacket pkt) {
            BlockPos.STREAM_CODEC.encode(buf, pkt.pos);
            var outputs = pkt.outputs;
            VarInt.write(buf, outputs.size());
            for (var e : outputs.entrySet()) {
                VarInt.write(buf, e.getKey());
                float[] arr = e.getValue();
                VarInt.write(buf, arr.length);
                for (float v : arr) buf.writeFloat(v);
            }
            writeFloats(buf, pkt.debugTimes);
            // 子图输出（ENCAPSULATION sub-graph outputs）
            var sub = pkt.subOutputs;
            VarInt.write(buf, sub.size());
            for (var se : sub.entrySet()) {
                VarInt.write(buf, se.getKey());
                var subMap = se.getValue();
                VarInt.write(buf, subMap.size());
                for (var ne : subMap.entrySet()) {
                    VarInt.write(buf, ne.getKey());
                    float[] arr = ne.getValue();
                    VarInt.write(buf, arr.length);
                    for (float v : arr) buf.writeFloat(v);
                }
            }
            writeSubFloats(buf, pkt.subDebugTimes);
            writeFloats(buf, pkt.formulaSpreads);
            // 仅有活动子图公式时追加进度表。 / Append progress only for active child formulas.
            if (!pkt.subFormulaSpreads.isEmpty()) writeSubFloats(buf, pkt.subFormulaSpreads);
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public void handle(IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            var level = ctx.player().level();
            if (level != null) dispatch(level.getBlockEntity(pos));
        });
    }

    /** 远程面板可能没有本地方块实体。 / A remote panel can have no local device. */
    void dispatch(@Nullable BlockEntity be) {
        // 面向 GraphBlockEntity 接口写入（支持继承线与组合线两类宿主）
        // Write through the GraphBlockEntity interface (supports both inheritance-line
        // and composition-line hosts).
        var snapshot = new EvalSnapshot(outputs, debugTimes, subOutputs, subDebugTimes, formulaSpreads, subFormulaSpreads);
        var gbe = GraphBlockEntities.resolve(be);
        if (gbe != null) gbe.setCachedEvalSnapshot(snapshot);
        // 面板可在设备追踪范围外，独立接收同一快照。 / The panel can outlive tracking of the device.
        var sink = ArPanelLiveSync.eval;
        if (sink != null) sink.accept(pos, snapshot);
    }
}
