package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.CustomNodeType;
import io.github.y15173334444.create_schematic_compute.graph.CustomNodeRegistry;
import io.github.y15173334444.create_schematic_compute.graph.EvalSnapshot;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 画笔上下文的回归锚：参数键映射与求值侧同口径（NUMBER/BOOL 走 schema 序位、TEXT 走
 * customTextParams）、输出值读上一 tick 快照（越界归零）、只读交付面（itemParam 对非 ITEM
 * 键返回 null）。无 GUI：graphics 传 null，本测试只触数据访问面。
 *
 * <p>Regression anchors for the paint context: param keys map exactly like the evaluation
 * side (NUMBER/BOOL by schema index, TEXT via customTextParams), outputs read the previous
 * tick's snapshot (out-of-range reads 0), and the read-only item face returns null for a
 * non-ITEM key. No GUI: graphics is null; this test touches the data face only.</p>
 */
class CustomNodePaintContextTest {

    private static final String ID = "cscpaintctx:node";
    private static CustomNodeType spec;

    @BeforeAll
    static void registerSchema() {
        spec = new CustomNodeType(ID, "Paint", List.of(), List.of("a", "b"),
            List.of(new CustomNodeType.CustomParam("gain", CustomNodeType.CustomParam.ParamKind.NUMBER),
                new CustomNodeType.CustomParam("label", CustomNodeType.CustomParam.ParamKind.TEXT),
                new CustomNodeType.CustomParam("on", CustomNodeType.CustomParam.ParamKind.BOOL)));
        if (CustomNodeRegistry.get(ID) == null) CustomNodeRegistry.register(spec);
    }

    private static GraphNode node() {
        var node = new GraphNode(7, NodeType.CUSTOM, ID, 0, 0);
        node.params[0] = 2.5f;
        node.params[2] = 1f;
        node.customTextParams = new HashMap<>();
        node.customTextParams.put("label", "hi");
        return node;
    }

    @Test
    @DisplayName("参数/输出/上下文读数 / params, outputs and the context readings")
    void readsParamsAndOutputs() {
        var ctx = new CustomNodePaintContextImpl();
        var snapshot = new EvalSnapshot(Map.of(7, new float[]{1.25f, -3f}),
            Map.of(), Map.of(), Map.of(), Map.of());
        ctx.bind(node(), spec, null, null, 100, 40, 1.5f, true, snapshot, 42L);

        assertEquals(ID, ctx.nodeId());
        assertEquals(100, ctx.bandWidth());
        assertEquals(40, ctx.bandHeight());
        assertEquals(1.5f, ctx.zoom());
        assertTrue(ctx.detail());
        assertEquals(42L, ctx.millis());

        assertEquals(2.5f, ctx.numberParam("gain"));
        assertEquals(0f, ctx.numberParam("missing"));
        assertEquals("hi", ctx.textParam("label"));
        assertEquals("", ctx.textParam("missing"));
        assertTrue(ctx.boolParam("on"));
        assertFalse(ctx.boolParam("missing"));
        assertNull(ctx.itemParam("gain"));

        assertEquals(2, ctx.outputCount());
        assertEquals(1.25f, ctx.output(0));
        assertEquals(-3f, ctx.output(1));
        assertEquals(0f, ctx.output(9));
        assertNotNull(ctx.canvas());
    }

    @Test
    @DisplayName("无快照时输出归零 / outputs read 0 without a snapshot")
    void outputsWithoutSnapshot() {
        var ctx = new CustomNodePaintContextImpl();
        ctx.bind(node(), spec, null, null, 100, 40, 1f, false, null, 0L);
        assertFalse(ctx.detail());
        assertEquals(0f, ctx.output(0));
    }
}
