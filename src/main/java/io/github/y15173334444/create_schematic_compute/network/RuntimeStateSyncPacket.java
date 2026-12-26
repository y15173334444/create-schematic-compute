package io.github.y15173334444.create_schematic_compute.network;

import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import io.github.y15173334444.create_schematic_compute.blocks.GraphBlockEntities;
import io.github.y15173334444.create_schematic_compute.graph.RuntimeState;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;

/** 服务端→客户端：同步运行时 flipflopStates（含子图），用于编辑区当前状态实时显示。
 *  Server → client: live main-graph and subgraph flipflop states for the editor. */
public record RuntimeStateSyncPacket(BlockPos pos, Map<Integer, Boolean> flipflopStates,
                                      Map<Integer, Map<Integer, Boolean>> subFlipflopStates)
        implements CustomPacketPayload {
    public static final Type<RuntimeStateSyncPacket> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(SchematicCompute.MOD_ID, "runtime_state_sync"));

    public static final StreamCodec<ByteBuf, RuntimeStateSyncPacket> CODEC = StreamCodec.composite(
        BlockPos.STREAM_CODEC, RuntimeStateSyncPacket::pos,
        ByteBufCodecs.map(HashMap::new, ByteBufCodecs.VAR_INT, ByteBufCodecs.BOOL),
            RuntimeStateSyncPacket::flipflopStates,
        ByteBufCodecs.map(HashMap::new, ByteBufCodecs.VAR_INT,
            ByteBufCodecs.map(HashMap::new, ByteBufCodecs.VAR_INT, ByteBufCodecs.BOOL)),
            RuntimeStateSyncPacket::subFlipflopStates,
        RuntimeStateSyncPacket::new);

    /**
     * 两张表任一变化时都要发完整的两张表：客户端把空表当作清空。无触发器的子图不计入差分。
     * Send both full maps when either changes: the receiver interprets an empty map as a
     * clear. Subgraphs with no flipflops do not count as a change.
     */
    @Nullable
    public static RuntimeStateSyncPacket changed(BlockPos pos, RuntimeState state,
                                                  @Nullable RuntimeStateSyncPacket previous) {
        if (previous != null && previous.flipflopStates.equals(state.flipflopStates)
            && previous.sameSubStates(state)) return null;

        var sub = new HashMap<Integer, Map<Integer, Boolean>>();
        state.subStates.forEach((id, data) -> {
            if (!data.flipflopStates.isEmpty()) sub.put(id, Map.copyOf(data.flipflopStates));
        });
        return new RuntimeStateSyncPacket(pos, Map.copyOf(state.flipflopStates), Map.copyOf(sub));
    }

    private boolean sameSubStates(RuntimeState state) {
        int count = 0;
        for (var entry : state.subStates.entrySet()) {
            var states = entry.getValue().flipflopStates;
            if (states.isEmpty()) continue;
            if (!states.equals(subFlipflopStates.get(entry.getKey()))) return false;
            count++;
        }
        return count == subFlipflopStates.size();
    }

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public void handle(IPayloadContext ctx) {
        ctx.enqueueWork(() -> dispatch(ctx.player().level().getBlockEntity(pos)));
    }

    /** 远程面板可能没有本地方块实体。 / A remote panel can have no local device. */
    void dispatch(@Nullable BlockEntity be) {
        var gbe = GraphBlockEntities.resolve(be);
        if (gbe != null) {
            if (flipflopStates != null) gbe.syncFlipflopStates(flipflopStates);
            if (subFlipflopStates != null) gbe.syncSubFlipflopStates(subFlipflopStates);
        }
        var sink = ArPanelLiveSync.flipflops;
        if (sink != null) sink.accept(pos, flipflopStates, subFlipflopStates);
    }
}
