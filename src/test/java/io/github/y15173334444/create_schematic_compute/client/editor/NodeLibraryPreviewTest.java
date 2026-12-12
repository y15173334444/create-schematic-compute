package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 节点库预览磁贴的几何与动画曲线锚：
 * <ul>
 *   <li>每种内置节点的预览缩放都落在 [0.2, 0.9] 且宽高都不越出磁贴框（拖动虚影与磁贴
 *       同尺寸的前提——两者共用同一个 {@code previewZoomFor}）；</li>
 *   <li>落点缩放的 ease-out-back 端点精确（0 → 0、1 → 1）且带过冲（≥ 1.05 的峰值），
 *       虚影 puff 的 ease-out-cubic 端点精确。</li>
 * </ul>
 * Geometry + easing anchors for the node-library preview tiles: every built-in type's
 * preview fits the tile box at a zoom in [0.2, 0.9] (the ghost shares the exact same
 * {@code previewZoomFor}), and the drop animation's ease-out-back hits exact endpoints
 * with a visible overshoot while the puff's ease-out-cubic does too.
 */
class NodeLibraryPreviewTest {

    /** REDSTONE 节点构造期填充 ItemStack.EMPTY，无头环境起不来（既有测试禁区）；
     *  CUSTOM 需要 schema，跳过。 / REDSTONE fills ItemStack.EMPTY at construction
     *  (the existing headless exclusion zone); CUSTOM needs a schema. */
    private static boolean headlessConstructible(NodeType t) {
        return t != NodeType.CUSTOM && t != NodeType.REDSTONE_IN && t != NodeType.REDSTONE_OUT;
    }

    @Test
    void everyBuiltinPreviewFitsItsTile() {
        for (NodeType type : NodeType.values()) {
            if (!headlessConstructible(type)) continue;
            GraphNode node = new GraphNode(0, type, 0f, 0f);
            float w = NodeRenderer.nw(node), h = NodeRenderer.nh(node);
            float zoom = NodeAddMenu.previewZoomFor(w, h);
            assertTrue(zoom >= 0.2f && zoom <= 0.9f, type + " zoom " + zoom);
            assertTrue(w * zoom <= NodeAddMenu.PREVIEW_MAX_W + 0.01f,
                type + " preview width " + (w * zoom) + " > " + NodeAddMenu.PREVIEW_MAX_W);
            assertTrue(h * zoom <= NodeAddMenu.PREVIEW_MAX_H + 0.01f,
                type + " preview height " + (h * zoom) + " > " + NodeAddMenu.PREVIEW_MAX_H);
        }
    }

    @Test
    void previewZoomIsMonotonicInSize() {
        // 越大的节点预览缩放越小（磁贴紧凑的前提）。 / Bigger nodes get a smaller preview zoom.
        float small = NodeAddMenu.previewZoomFor(140f, 34f);
        float wide = NodeAddMenu.previewZoomFor(240f, 34f);
        float tall = NodeAddMenu.previewZoomFor(140f, 114f);
        assertTrue(small >= wide, "wide node should not zoom larger");
        assertTrue(small >= tall, "tall node should not zoom larger");
    }

    @Test
    void dropStartRatioKeepsTheGhostSize() {
        // 首帧屏幕尺寸 = 节点本体 × 相机 zoom × 起始倍率 = 本体 × 预览缩放（= 虚影）。
        // Frame-0 screen size = body × camera zoom × start = body × previewZoom (the ghost).
        for (float canvas : new float[]{1f, 2f, 0.5f, 0.25f, 0.125f}) {
            for (float preview : new float[]{0.9f, 0.6f, 0.3f, 0.2f}) {
                float start = NodeLibraryDrag.spawnStartScale(preview, canvas);
                assertEquals(preview, canvas * start, 1e-4f);
            }
        }
        // 极端倍率封顶（0.9 / 0.125 = 7.2 < 8，不截断；防御性下限也稳定）。
        assertEquals(7.2f, NodeLibraryDrag.spawnStartScale(0.9f, 0.125f), 1e-4f);
        assertTrue(NodeLibraryDrag.spawnStartScale(0.9f, 0.0f) > 0f);
    }

    @Test
    void dropEasingEndpointsAndOvershoot() {
        assertEquals(0f, NodeLibraryDrag.easeOutBack(0f), 1e-4f);
        assertEquals(1f, NodeLibraryDrag.easeOutBack(1f), 1e-4f);
        float peak = 0f;
        for (int i = 0; i <= 100; i++) peak = Math.max(peak, NodeLibraryDrag.easeOutBack(i / 100f));
        assertTrue(peak >= 1.05f && peak <= 1.15f, "overshoot " + peak);

        assertEquals(0f, NodeLibraryDrag.easeOutCubic(0f), 1e-4f);
        assertEquals(1f, NodeLibraryDrag.easeOutCubic(1f), 1e-4f);
        assertTrue(NodeLibraryDrag.easeOutCubic(0.5f) > 0.5f, "ease-out must lead linear");
    }
}
