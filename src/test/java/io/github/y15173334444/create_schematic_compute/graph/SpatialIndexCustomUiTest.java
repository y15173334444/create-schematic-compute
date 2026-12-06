package io.github.y15173334444.create_schematic_compute.graph;

import io.github.y15173334444.create_schematic_compute.api.CustomNodeType;
import io.github.y15173334444.create_schematic_compute.api.CustomNodeUi;
import io.github.y15173334444.create_schematic_compute.api.CustomWidget;
import io.github.y15173334444.create_schematic_compute.api.NodeBodySpec;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 几何单源的自定义节点扩展锚：体部带尺寸进 nwStatic/nhStatic（渲染/命中/连线同源），
 * widget 行进编辑区高度账本，内容超视口时节点高度收口（滚动条浏览余下内容）。
 * Geometry-single-source anchors for the custom-node extension: the body-band size rides
 * nwStatic/nhStatic (rendering/hit-testing/wires share it), widget rows join the edit-area
 * height ledger, and content beyond the viewport caps the node height (the scrollbar
 * browses the rest).
 */
class SpatialIndexCustomUiTest {

    private static final String ID = "csspatial:node";
    private static CustomNodeType spec;

    @BeforeAll
    static void registerSchema() {
        var params = new ArrayList<CustomNodeType.CustomParam>();
        for (int i = 0; i < 10; i++)
            params.add(new CustomNodeType.CustomParam("p" + i, CustomNodeType.CustomParam.ParamKind.NUMBER));
        spec = new CustomNodeType(ID, "Spatial", List.of("in"), List.of("out"), params,
            new CustomNodeUi(new NodeBodySpec(120, 40),
                List.of(CustomWidget.stepper("p0", 1f), CustomWidget.cycler("p1", 3))));
        if (CustomNodeRegistry.get(ID) == null) CustomNodeRegistry.register(spec);
    }

    private static GraphNode node() {
        return new GraphNode(9, NodeType.CUSTOM, ID, 0, 0);
    }

    @Test
    @DisplayName("体部带进宽高单源 / band size feeds the width/height single source")
    void bodyBandFeedsGeometry() {
        var node = node();
        assertEquals(260f, SpatialIndex.nwStatic(node), "default 140 + extraWidth 120");
        assertEquals(18f + 16f * 2 + 40f, SpatialIndex.nhStatic(node), "base + extraHeight 40");
    }

    @Test
    @DisplayName("widget 行进账本、超视口收口 / widget rows join the ledger and overflow caps")
    void widgetRowsAndViewportCap() {
        var node = node();
        int content = SpatialIndex.customEditContentHeight(spec);
        assertEquals(6 + 10 * 18 + 2 * 18, content);
        assertTrue(SpatialIndex.customEditOverflows(spec));
        assertEquals(SpatialIndex.CUSTOM_EDIT_VIEW_MAX_H, SpatialIndex.customEditViewHeight(spec));
        assertEquals(SpatialIndex.customEditViewHeight(spec), SpatialIndex.editHeight(node));
    }

    @Test
    @DisplayName("小内容不收口 / small content is not capped")
    void smallContentUncapped() {
        var smallSpec = new CustomNodeType(ID + "small", "Small", List.of(), List.of(),
            List.of(new CustomNodeType.CustomParam("only", CustomNodeType.CustomParam.ParamKind.NUMBER)));
        if (CustomNodeRegistry.get(smallSpec.id()) == null) CustomNodeRegistry.register(smallSpec);
        assertFalse(SpatialIndex.customEditOverflows(smallSpec));
        assertEquals(6 + 18, SpatialIndex.customEditViewHeight(smallSpec));
    }
}
