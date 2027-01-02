package io.github.y15173334444.create_schematic_compute.network;

import io.github.y15173334444.create_schematic_compute.blocks.GraphBlockEntity;
import io.github.y15173334444.create_schematic_compute.graph.NodeAllowance;
import io.github.y15173334444.create_schematic_compute.graph.NodeCategory;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * 面板初始图与编辑器所需的宿主信息。宿主私有设置、库存和方块实体 NBT 不随面板传输。
 * Initial graph and editor metadata. Never copy host settings, inventory or the full block entity tag.
 */
public record ArPanelGraphSnapshot(NodeGraph graph, boolean running, String blockId, NodeAllowance allowance,
                                   Map<Integer, Boolean> flipflops,
                                   Map<Integer, Map<Integer, Boolean>> subFlipflops) {

    // 与图导入相同的解压预算。 / Match the decompression budget of graph import.
    static final long NBT_BUDGET = 8L * 1024 * 1024;
    static final int MAX_BYTES = BlobDataPacket.MAX_TOTAL_CHUNKS * BlobDataPacket.MAX_CHUNK_SIZE;

    /** 仅在服务端主线程上读取并立即序列化。 / Capture and encode on the server thread. */
    static ArPanelGraphSnapshot capture(GraphBlockEntity host) {
        NodeGraph graph = host.getNodeGraph();
        NodeAllowance allowance = host.nodeAllowance();
        if (graph == null || allowance == null) return null;
        var sub = new HashMap<Integer, Map<Integer, Boolean>>();
        for (var node : graph.nodes) {
            if (node.subGraph == null) continue;
            var states = host.peekSubStateFlipflops(node.id);
            if (!states.isEmpty()) sub.put(node.id, states);
        }
        String block = BuiltInRegistries.BLOCK.getKey(host.asBlockEntity().getBlockState().getBlock()).toString();
        return new ArPanelGraphSnapshot(graph, host.isRunning(), block, allowance, host.getFlipflopStates(), sub);
    }

    byte[] encode(HolderLookup.Provider registries) throws IOException {
        CompoundTag root = new CompoundTag();
        root.put("graph", graph.save(registries));
        root.putBoolean("running", running);
        root.putString("block", blockId);
        root.putString("host", allowance.hostKey());
        root.put("categories", names(allowance.categories()));
        root.put("exclusions", names(allowance.exclusions()));
        root.put("flip", states(flipflops));
        CompoundTag sub = new CompoundTag();
        subFlipflops.forEach((id, map) -> sub.put(id.toString(), states(map)));
        root.put("sub", sub);
        var out = new ByteArrayOutputStream();
        NbtIo.writeCompressed(root, out);
        if (out.size() > MAX_BYTES) throw new IOException("AR graph exceeds the blob limit");
        return out.toByteArray();
    }

    static ArPanelGraphSnapshot decode(byte[] bytes, HolderLookup.Provider registries) throws IOException {
        if (bytes.length == 0 || bytes.length > MAX_BYTES) throw new IOException("Invalid AR graph size");
        var root = NbtIo.readCompressed(new ByteArrayInputStream(bytes), NbtAccounter.create(NBT_BUDGET));
        var tag = root.getCompound("graph");
        // 损坏或缺失的图不能被当成一张新的空图。 / Reject a missing graph instead of fabricating an empty one.
        if (!tag.contains("nodes", Tag.TAG_LIST) || !tag.contains("conns", Tag.TAG_LIST)
                || root.getString("block").isBlank()) throw new IOException("Missing AR graph data");
        var categories = readNames(root, "categories", NodeCategory.class);
        if (categories.isEmpty()) throw new IOException("Missing AR host categories");
        var allowance = new NodeAllowance(root.getString("host"), categories,
                readNames(root, "exclusions", NodeType.class));
        var sub = root.getCompound("sub");
        var flip = new HashMap<Integer, Map<Integer, Boolean>>();
        for (String key : sub.getAllKeys()) flip.put(Integer.parseInt(key), readStates(sub.getCompound(key)));
        return new ArPanelGraphSnapshot(NodeGraph.load(tag, registries), root.getBoolean("running"),
                root.getString("block"), allowance, readStates(root.getCompound("flip")), flip);
    }

    // 传枚举名，避免两端把不同次序的枚举值解释为其他准入规则。
    // Send enum names so a reordered enum cannot silently change node admission.
    private static ListTag names(Set<? extends Enum<?>> values) {
        ListTag out = new ListTag();
        for (Enum<?> value : values) out.add(StringTag.valueOf(value.name()));
        return out;
    }

    private static <T extends Enum<T>> EnumSet<T> readNames(CompoundTag root, String key, Class<T> type) {
        var out = EnumSet.noneOf(type);
        for (var v : root.getList(key, Tag.TAG_STRING)) {
            // 旧版功放与音响都排除了该节点。 / Older amplifier and speaker snapshots excluded it.
            String name = v.getAsString();
            if (NodeType.class.equals(type) && "AUDIO_OUT".equals(name)) continue;
            out.add(Enum.valueOf(type, name));
        }
        return out;
    }

    private static CompoundTag states(Map<Integer, Boolean> states) {
        CompoundTag out = new CompoundTag();
        states.forEach((id, value) -> out.putBoolean(id.toString(), value));
        return out;
    }

    private static Map<Integer, Boolean> readStates(CompoundTag tag) {
        var out = new HashMap<Integer, Boolean>();
        for (String key : tag.getAllKeys()) out.put(Integer.parseInt(key), tag.getBoolean(key));
        return out;
    }
}
