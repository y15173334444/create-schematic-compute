package io.github.y15173334444.create_schematic_compute.graph;

import io.github.y15173334444.create_schematic_compute.api.CustomNodeType;
import io.github.y15173334444.create_schematic_compute.api.CustomNodeType.CustomParam;
import io.github.y15173334444.create_schematic_compute.api.CustomNodeType.CustomParam.ParamKind;
import io.github.y15173334444.create_schematic_compute.api.CustomNodes;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** 删除中间的文本键后，后续数值、开关和接线保持原意。
 *  Removing a text key in the middle preserves later numbers, toggles and wires. */
class CustomLegacyParametersTest {
    private static final String ID = "legacytest:control";

    @AfterEach
    void cleanup() {
        CustomNodeRegistry.unregisterProvider("legacytest");
    }

    private static void register() {
        CustomNodes.register(new CustomNodeType(ID, "Control", List.of("input"), List.of("output"),
            List.of(new CustomParam("x", ParamKind.NUMBER), new CustomParam("y", ParamKind.NUMBER),
                new CustomParam("range", ParamKind.NUMBER), new CustomParam("angle", ParamKind.NUMBER),
                new CustomParam("rpm", ParamKind.NUMBER), new CustomParam("power", ParamKind.NUMBER),
                new CustomParam("mode", ParamKind.BOOL), new CustomParam("reverse", ParamKind.BOOL),
                new CustomParam("yawRpm", ParamKind.NUMBER, true, 2f),
                new CustomParam("yawPitch", ParamKind.NUMBER))), null);
    }

    private static void layouts() {
        CustomNodes.registerLegacyParameters(ID, "x", "y", "range", "angle", "rpm", "power", "mode", "reverse", "pos");
        CustomNodes.registerLegacyParameters(ID, "x", "y", "range", "angle", "rpm", "power", "mode", "reverse", "pos",
            "yawRpm", "yawPitch");
    }

    private static CompoundTag oldNode(int count) {
        var tag = new GraphNode(1, NodeType.CUSTOM, ID, 10, 20).save(null);
        tag.putInt("pcount", count);
        tag.putFloat("p4", 80);
        tag.putFloat("p7", 1);
        tag.putFloat("p8", 99);
        if (count > 9) tag.putFloat("p9", -0.25f);
        else tag.remove("p9");
        if (count > 10) tag.putFloat("p10", 0.75f);
        var text = new CompoundTag();
        text.putString("pos", "10 20 30");
        tag.put("ctp", text);
        return tag;
    }

    @Test
    void fileImportAndUndoUseTheSameMappingAndDropDeletedKeys() {
        register();
        layouts();
        var snapshot = oldNode(11);
        var source = new NodeGraph();
        var custom = source.addNode(NodeType.CUSTOM, ID, 10, 20);
        var constant = source.addNode(NodeType.CONST, 0, 0);
        assertTrue(source.addConnection(constant.id, 0, custom.id, 0));
        var graphTag = source.save(null);
        snapshot.putInt("id", custom.id);
        graphTag.getList("nodes", Tag.TAG_COMPOUND).set(0, snapshot);
        var file = GraphFileFormat.wrapFile(graphTag, "control");
        var graph = GraphFileFormat.parseFile(file, null).fragment();
        assertTrue(graph.hasInputConnection(custom.id, 0));
        var add = new GraphOp(OpType.ADD_NODE, BlockPos.ZERO, -1, custom.id,
            0, NodeType.CUSTOM, 0f, 0f, 0, 0, 0, 0, 0, 0f, snapshot.toString(),
            0, 0, 0, 0, null, 0, 0, 0, null, 0L, new UUID(0, 1), 0, null, ID);
        for (var node : List.of(graph.findNode(custom.id), OpExecutor.apply(new NodeGraph(), add))) {
            assertArrayEquals(new float[]{0, 0, 0, 0, 80, 0, 0, 1, -0.25f, 0.75f}, node.params);
            var fresh = node.save(null);
            assertEquals(10, fresh.getInt("pcount"));
            assertFalse(fresh.contains("p10"));
            assertFalse(fresh.contains("ctp"));
            assertArrayEquals(node.params, GraphNode.load(fresh, null).params);
        }
    }

    @Test
    void olderLayoutAndMissingValuesUseZeroWithoutChangingDefaultsForNewNodes() {
        register();
        layouts();
        assertEquals(2f, new GraphNode(1, NodeType.CUSTOM, ID, 0, 0).params[8]);
        var node = GraphNode.load(oldNode(9), null);
        assertArrayEquals(new float[]{0, 0, 0, 0, 80, 0, 0, 1, 0, 0}, node.params);
        assertFalse(node.save(null).contains("ctp"));
    }

    @Test
    void unregisteredCountsUseTheOriginalPositionsAndProviderRemovalClearsLayouts() {
        register();
        layouts();
        assertEquals(99f, GraphNode.load(oldNode(12), null).params[8]);
        CustomNodeRegistry.unregisterProvider("legacytest");
        register();
        assertEquals(99f, GraphNode.load(oldNode(11), null).params[8]);
        layouts();
        assertEquals(-0.25f, GraphNode.load(oldNode(11), null).params[8]);
    }

    @Test
    void invalidOrAmbiguousLayoutsFailBeforePublishing() {
        assertThrows(IllegalArgumentException.class, () -> CustomNodes.registerLegacyParameters(ID, "x"));
        register();
        assertThrows(IllegalArgumentException.class, () -> CustomNodes.registerLegacyParameters(ID));
        assertThrows(IllegalArgumentException.class, () -> CustomNodes.registerLegacyParameters(ID, "x", "x"));
        assertThrows(IllegalArgumentException.class, () -> CustomNodes.registerLegacyParameters(ID, "x", " "));
        assertThrows(IllegalArgumentException.class, () -> CustomNodes.registerLegacyParameters(ID, "x", null));
        assertThrows(IllegalArgumentException.class, () -> CustomNodes.registerLegacyParameters(ID,
            "a", "b", "c", "d", "e", "f", "g", "h", "i", "j"));
        assertThrows(IllegalArgumentException.class, () -> CustomNodes.registerLegacyParameters(ID,
            new String[CustomNodeType.MAX_SCHEMA_PARAMS + 1]));
        String[] previous = {"mode", "rpm"};
        CustomNodes.registerLegacyParameters(ID, previous);
        previous[1] = "x";
        assertThrows(IllegalStateException.class, () -> CustomNodes.registerLegacyParameters(ID, "x", "y"));
        var tag = oldNode(2);
        tag.putFloat("p0", 1f);
        tag.putFloat("p1", -128f);
        assertArrayEquals(new float[]{0, 0, 0, 0, -128, 0, 1, 0, 0, 0}, GraphNode.load(tag, null).params);
    }
}
