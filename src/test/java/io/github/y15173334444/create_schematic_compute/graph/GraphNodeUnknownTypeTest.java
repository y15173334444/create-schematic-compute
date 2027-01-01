package io.github.y15173334444.create_schematic_compute.graph;

import io.github.y15173334444.create_schematic_compute.api.CustomNodeType;
import io.github.y15173334444.create_schematic_compute.api.CustomNodeType.CustomParam;
import io.github.y15173334444.create_schematic_compute.api.CustomNodeType.CustomParam.ParamKind;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * F15 的 WARN 在无 SLF4J 绑定的测试环境里用 unknownTypeFallback 观察。
 * 有身份的未知节点应能无损重存，只有缺失或损坏的 type 仍按 CONST 自愈。
 * Observe F15 warnings via unknownTypeFallback without an SLF4J binding.
 * Identifiable nodes round-trip intact. Only unusable type fields heal to CONST.
 */
class GraphNodeUnknownTypeTest {
    private static final String MODID = "placeholdertest";
    private static final String CID = MODID + ":controller";

    private static CompoundTag savedNode(String type) {
        var tag = new CompoundTag();
        tag.putInt("id", 7);
        tag.putString("type", type);
        tag.putFloat("x", 1f);
        tag.putFloat("y", 2f);
        tag.putInt("zb", 5);
        tag.putInt("layer", 2);
        tag.putBoolean("expanded", true);
        tag.putInt("pcount", 3);
        tag.putFloat("p0", 0.75f);
        tag.putFloat("p1", 1f);
        tag.putFloat("p2", 0f);
        var text = new CompoundTag();
        text.putString("pos", "10 20 30");
        tag.put("ctp", text);
        tag.putByteArray("future", new byte[]{4, 5});
        return tag;
    }

    private static CustomNodeType controller() {
        return new CustomNodeType(CID, "Controller", List.of("ratio"), List.of("applied"),
            List.of(new CustomParam("gain", ParamKind.NUMBER), new CustomParam("enabled", ParamKind.BOOL),
                new CustomParam("pos", ParamKind.TEXT)));
    }

    private static void assertInert(GraphNode node, String identity) {
        assertTrue(node.isPlaceholder());
        assertEquals(identity, node.placeholderTypeId());
        assertEquals(NodeType.CUSTOM, node.type);
        assertEquals(0, node.inputs());
        assertEquals(0, node.outputs());
        assertNull(node.inputPinId(0));
        assertNull(node.outputPinId(0));
        assertEquals(0, node.params.length);
        assertEquals(0, node.itemParams.length);
        assertEquals(0, node.outputValues.length);
        assertNull(node.subGraph);
    }

    @Test
    @DisplayName("F15: 未知 type 保留身份，附带已注册 cid 也不加载该附属")
    void unknownTypeStaysInertEvenWithRegisteredCid() {
        var tag = savedNode("ghost_type");
        tag.putString("cid", CID);
        tag.put("subGraph", new CompoundTag());
        CustomNodeRegistry.register(controller());
        try {
            GraphNode node = GraphNode.load(tag, null);
            assertInert(node, "ghost_type");
            assertNull(node.customId);
            assertNull(node.customTextParams);
            assertNull(CustomNodeRegistry.get(node.customId));
            assertNull(CustomNodeRegistry.behavior(node.customId));
            assertTrue(node.unknownTypeFallback);
            assertEquals(7, node.id);
            assertEquals(tag, node.save(null));
            GraphNode reloaded = GraphNode.load(node.save(null), null);
            assertInert(reloaded, "ghost_type");
            assertTrue(reloaded.unknownTypeFallback);
            assertEquals(tag, reloaded.save(null));
        } finally {
            CustomNodeRegistry.unregisterProvider(MODID);
        }
    }

    @Test
    @DisplayName("F15: 未知内置类型的精简存档不补默认值，复制保留原类型和告警标记")
    void sparseUnknownTagSurvivesCopy() {
        var tag = new CompoundTag();
        tag.putString("type", "removed_enum");
        tag.putInt("id", 9);
        GraphNode node = GraphNode.load(tag, null);
        assertEquals(tag, node.save(null));
        GraphNode copy = node.shallowCopyWithNewId(12);
        assertInert(copy, "removed_enum");
        assertTrue(copy.unknownTypeFallback);
        var expected = tag.copy();
        expected.putInt("id", 12);
        expected.putInt("zb", 1);
        assertEquals(expected, copy.save(null));
    }

    @Test
    @DisplayName("F15: 已知类型正常加载，降级标记为 false")
    void knownTypeHasNoMarker() {
        GraphNode node = GraphNode.load(savedNode("const"), null);
        assertEquals(NodeType.CONST, node.type);
        assertEquals(0.75f, node.params[0]);
        assertFalse(node.unknownTypeFallback);
        assertFalse(node.isPlaceholder());
        assertEquals("const", node.placeholderTypeId());
    }

    @Test
    @DisplayName("F15: type 缺失、空白或 v0 非法序号仍写回 const，重载复位标记")
    void corruptTypeSelfHealsOnResave() {
        for (String type : List.of("", "  ", "missing", "badOrdinal")) {
            var tag = savedNode(type);
            if (type.equals("missing")) tag.remove("type");
            if (type.equals("badOrdinal")) tag.putInt("type", -1);
            GraphNode node = GraphNode.load(tag, null);
            assertTrue(node.unknownTypeFallback);
            assertEquals(NodeType.CONST, node.type);
            assertFalse(node.isPlaceholder());
            CompoundTag resaved = node.save(null);
            assertEquals("const", resaved.getString("type"));
            GraphNode reloaded = GraphNode.load(resaved, null);
            assertEquals(NodeType.CONST, reloaded.type);
            assertFalse(reloaded.unknownTypeFallback);
        }
    }

    @Test
    @DisplayName("占位副本独立保存原始物品与未知字段，只覆盖编辑器中的位置、层次和展开状态")
    void placeholderCopiesOpaqueDataAndTracksGraphEdits() {
        var tag = savedNode("custom");
        tag.putString("cid", CID);
        tag.putInt("icount", 1);
        var item = new CompoundTag();
        item.putString("id", MODID + ":missing_item");
        tag.put("i0", item);
        var expected = tag.copy();
        var node = GraphNode.load(tag, null);
        assertInert(node, CID);
        assertFalse(node.unknownTypeFallback);
        assertEquals(CID, node.customId);
        assertEquals("10 20 30", node.customTextParams.get("pos"));
        assertThrows(UnsupportedOperationException.class, () -> node.customTextParams.put("pos", "edited"));
        item.putString("id", "changed:input");
        node.save(null).getCompound("i0").putString("id", "changed:output");
        assertEquals(expected, node.save(null));

        var copy = node.shallowCopyWithNewId(31);
        assertInert(copy, CID);
        assertEquals("10 20 30", copy.customTextParams.get("pos"));
        copy.x = 3f;
        copy.y = 4f;
        copy.expanded = false;
        copy.layerIndex = 8;
        copy.formula = "irrelevant";
        var moved = expected.copy();
        moved.putInt("id", 31);
        moved.putFloat("x", 3f);
        moved.putFloat("y", 4f);
        moved.putBoolean("expanded", false);
        moved.putInt("zb", 6);
        moved.putInt("layer", 8);
        assertEquals(moved, copy.save(null));
        assertEquals(expected, node.save(null));
    }

    @Test
    @DisplayName("缺失附属可重复重存，重新注册后仅在重载时启用原数值、布尔与文本")
    void missingCustomActivatesOnlyOnReload() {
        var tag = savedNode("custom");
        tag.putString("cid", CID);
        var node = GraphNode.load(GraphNode.load(tag, null).save(null), null);
        assertInert(node, CID);
        assertEquals("10 20 30", node.customTextParams.get("pos"));
        CustomNodeRegistry.register(controller());
        try {
            assertInert(node, CID);
            assertInert(node.shallowCopyWithNewId(8), CID);
            assertEquals(tag, node.save(null));
            var restored = GraphNode.load(node.save(null), null);
            assertFalse(restored.isPlaceholder());
            assertEquals(CID, restored.customId);
            assertEquals(1, restored.inputs());
            assertEquals(1, restored.outputs());
            assertArrayEquals(new float[]{0.75f, 1f, 0f}, restored.params);
            assertEquals("10 20 30", restored.customTextParams.get("pos"));
        } finally {
            CustomNodeRegistry.unregisterProvider(MODID);
        }
    }

    @Test
    @DisplayName("缺失或非法 cid 和无存档的新建节点都不能获得占位数据")
    void malformedOrNewCustomCannotAcquireAnOpaquePayload() {
        for (String cid : List.of("", "  ", "bad", ":empty", "bad:ID")) {
            var tag = savedNode("custom");
            tag.putString("cid", cid);
            var node = GraphNode.load(tag, null);
            assertFalse(node.isPlaceholder());
            assertNull(node.customId);
            assertFalse(node.save(null).contains("future"));
        }
        assertFalse(new GraphNode(8, NodeType.CUSTOM, CID, 0f, 0f).isPlaceholder());
    }
}
