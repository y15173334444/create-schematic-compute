package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 布局/变换单测（抖动方案验收项，docs/graph-editor-canvas-jitter-plan.md §五）：
 * 取整唯一入口、节点原点吸附后派生件抗爬移、网格整数格的刚性平移与 ≤1px 世界对齐。
 * Layout/transform unit tests (the jitter plan's acceptance items): the single rounding
 * entry, the anti-crawl property of origin-derived parts, and the grid lattice's rigid
 * translation with ≤1px world alignment.
 */
class ScreenTransformTest {

    /** 合成映射：把图坐标线性映到屏幕（模拟 c2sX = width/2 + (x+camX)*zoom 的任意相位）。
     *  Synthetic mapper: a linear graph→screen map standing in for c2sX at any phase. */
    private static NodeRenderer.CoordMapper map(float scale, float offset) {
        return v -> v * scale + offset;
    }

    @Test
    @DisplayName("px 是四舍五入唯一入口：无 (int) 截断的负数不对称 / px is the single rounding entry: no truncation asymmetry on negatives")
    void pxRoundsHalfUpSymmetrically() {
        assertEquals(3, ScreenTransform.px(2.6f));
        assertEquals(2, ScreenTransform.px(2.4f));
        assertEquals(-2, ScreenTransform.px(-2.4f));
        assertEquals(-3, ScreenTransform.px(-2.6f));
        // Math.round 半数向 +∞——契约固定，防有人改回截断 / half-up toward +∞ — the contract is
        // pinned so nobody reverts to truncation
        assertEquals(1, ScreenTransform.px(0.5f));
        assertEquals(0, ScreenTransform.px(-0.5f));
    }

    @Test
    @DisplayName("节点原点吸附一次：框/内容/引脚共用同一原点 / the node origin snaps once and is shared")
    void nodeOriginSnapsToNearestPixel() {
        var g = new NodeGraph();
        GraphNode n = g.addNode(NodeType.CONST, 10, 20);
        NodeRenderer.CoordMapper c2sX = map(1f, 0.6f);   // 屏幕 10.6 → 11 / screen 10.6 → 11
        NodeRenderer.CoordMapper c2sY = map(1f, -0.4f);  // 屏幕 19.6 → 20 / screen 19.6 → 20
        assertEquals(11, ScreenTransform.nodeX(c2sX, n));
        assertEquals(20, ScreenTransform.nodeY(c2sY, n));
    }

    @Test
    @DisplayName("派生件抗爬移：锚点-原点差只看局部偏移，与相机相位无关 / derived parts cannot crawl: the anchor-to-origin gap depends only on the local offset, never on the camera phase")
    void anchorKeepsLocalOffsetAcrossCameraPhases() {
        var g = new NodeGraph();
        GraphNode n = g.addNode(NodeType.FORMULA, 37.3f, 12.7f);
        var anchor = new WireGeometry.Pt(n.x + 240, n.y + 26); // 右缘引脚 / right-edge pin
        float zoom = 1.3f;
        // 两个相位：整数步进与小数相位各来一档 / two phases: an integer step and a fractional one
        NodeRenderer.CoordMapper phaseA = map(zoom, 400.0f);
        NodeRenderer.CoordMapper phaseB = map(zoom, 400.7f);
        float gapA = ScreenTransform.anchorX(phaseA, n, anchor, zoom) - ScreenTransform.nodeX(phaseA, n);
        float gapB = ScreenTransform.anchorX(phaseB, n, anchor, zoom) - ScreenTransform.nodeX(phaseB, n);
        // 锚点局部偏移 240 图单位 × 1.3 = 312px——两种相机下严格相等，拖动时连线根与框锁死
        // Local offset 240 graph units × 1.3 = 312px — identical under both cameras, so the
        // wire root stays locked to the frame during drags
        assertEquals(gapA, gapB);
        assertEquals(240 * zoom, gapA, 1e-3f);
    }

    @Test
    @DisplayName("网格线与真实世界线偏差 ≤1px / every grid line stays within 1px of its true world line")
    void gridLatticeStaysWithinOnePixelOfWorldLines() {
        float spacing = 7.5f; // zoom 0.25 档的 GS*zoom / GS*zoom at the 0.25 zoom step
        float origin = 512.35f;
        int[] lines = ScreenTransform.gridLattice(origin, spacing, 1024);
        assertTrue(lines.length > 50, "线数须覆盖视口 / the lattice must cover the viewport");
        for (int x : lines) {
            assertTrue(x >= 0 && x <= 1024, "线必须在视口内 / lines must stay inside the span");
            float k = Math.round((x - origin) / spacing);
            assertTrue(Math.abs(x - (origin + k * spacing)) <= 1.001f,
                "线 " + x + " 偏离真实位置 " + (origin + k * spacing) + " 超过 1px / line deviates by more than 1px");
        }
    }

    @Test
    @DisplayName("平移刚性：整格同步步进，无逐线呼吸 / pans are rigid: the whole lattice steps in lockstep, no per-line breathing")
    void gridLatticeTranslatesRigidlyDuringPans() {
        float spacing = 30f;
        int[] base = ScreenTransform.gridLattice(500.2f, spacing, 1024);
        // 小数相位平移：round(origin) 不动 → 所有线纹丝不动（呼吸的根源就是逐线各跳）
        // A fractional-phase pan: round(origin) holds → every line holds (the breathing came
        // from lines hopping one by one)
        int[] tiny = ScreenTransform.gridLattice(500.4f, spacing, 1024);
        assertEquals(base.length, tiny.length);
        for (int i = 0; i < base.length; i++) assertEquals(base[i], tiny[i]);
        // 整数步平移：所有线统一 +5 / an integer-step pan: every line moves +5 together
        int[] stepped = ScreenTransform.gridLattice(505.2f, spacing, 1024);
        assertEquals(base.length, stepped.length);
        for (int i = 0; i < base.length; i++) assertEquals(base[i] + 5, stepped[i]);
    }

    @Test
    @DisplayName("非正间距回空表，不炸渲染 / a non-positive spacing yields an empty lattice instead of exploding")
    void gridLatticeRejectsNonPositiveSpacing() {
        assertEquals(0, ScreenTransform.gridLattice(0f, 0f, 100).length);
        assertEquals(0, ScreenTransform.gridLattice(0f, -3f, 100).length);
    }

    @Test
    @DisplayName("网格线宽恒等于缩放、线性无换档 / the grid line weight equals the zoom, linear with no steps")
    void gridLineWeightTracksZoomContinuously() {
        // 亚像素宽度不再钳到 1px——缩小侧靠覆盖率变淡表现变细
        // Sub-pixel widths are no longer clamped to 1px — confidence: zoom-out thins via coverage
        assertEquals(0.125f, ScreenTransform.gridLineWeight(ScreenTransform.MIN_ZOOM), 1e-6f);
        assertEquals(0.5f, ScreenTransform.gridLineWeight(0.5f), 1e-6f);
        assertEquals(1f, ScreenTransform.gridLineWeight(1f), 1e-6f);   // 基线不变 / baseline
        assertEquals(1.4f, ScreenTransform.gridLineWeight(1.4f), 1e-6f);
        assertEquals(1.5f, ScreenTransform.gridLineWeight(1.5f), 1e-6f);
        assertEquals(2f, ScreenTransform.gridLineWeight(ScreenTransform.MAX_ZOOM), 1e-6f);
        // 全程严格随 zoom、单调 / strictly follows zoom and stays monotone
        float prev = -1f;
        for (float z = ScreenTransform.MIN_ZOOM; z <= ScreenTransform.MAX_ZOOM; z += 0.01f) {
            float w = ScreenTransform.gridLineWeight(z);
            assertEquals(z, w, 1e-6f, "zoom " + z + " 线宽不等于缩放 / weight differs from zoom");
            assertTrue(w >= prev, "zoom " + z + " 线宽回退 / weight went backwards");
            prev = w;
            // 核心像素永不消失（下限 = MIN_ZOOM 的 12.5% 覆盖）/ the core never vanishes
            // (floor = 12.5% coverage at MIN_ZOOM)
            assertTrue(ScreenTransform.gridLineCoreAlpha(z, 255) > 0,
                "zoom " + z + " 网格线消失 / grid line vanished");
        }
    }

    @Test
    @DisplayName("核心不透明度：缩小侧覆盖率折算、1x 起满不透明 / the core alpha folds coverage below 1x, fully opaque from 1x")
    void gridLineCoreAlphaFoldsSubPixelCoverage() {
        assertEquals(32, ScreenTransform.gridLineCoreAlpha(ScreenTransform.MIN_ZOOM, 255)); // 12.5% 覆盖
        assertEquals(128, ScreenTransform.gridLineCoreAlpha(0.5f, 255));                    // 半透明
        assertEquals(255, ScreenTransform.gridLineCoreAlpha(1f, 255));                      // 基线不变
        assertEquals(255, ScreenTransform.gridLineCoreAlpha(1.5f, 255));                    // 放大侧饱和
        assertEquals(255, ScreenTransform.gridLineCoreAlpha(ScreenTransform.MAX_ZOOM, 255));
        // 继承主题色的 alpha（半透明网格色整体等比变淡）/ inherits the theme alpha
        assertEquals(64, ScreenTransform.gridLineCoreAlpha(1f, 64));
        assertEquals(16, ScreenTransform.gridLineCoreAlpha(0.5f, 32));
    }

    @Test
    @DisplayName("尾线不透明度:小数部分线性映射、整数权重为 0 / the tail opacity maps the fraction linearly, 0 on integer weights")
    void gridLineTailAlphaMapsTheFraction() {
        // 整数权重与缩小侧都不画尾线 / integer weights and the zoomed-out side draw no tail
        assertEquals(0, ScreenTransform.gridLineTailAlpha(1f, 255));
        assertEquals(0, ScreenTransform.gridLineTailAlpha(0.5f, 255));
        // 半数权重 = 半透明尾线 / half a pixel of weight = a half-opacity tail
        assertEquals(128, ScreenTransform.gridLineTailAlpha(1.5f, 255));
        assertEquals(26, ScreenTransform.gridLineTailAlpha(1.1f, 255));
        // 上限 2 → 尾线满不透明（等价 2px 实线）/ the 2x cap → a fully opaque tail (a 2px line)
        assertEquals(255, ScreenTransform.gridLineTailAlpha(ScreenTransform.MAX_ZOOM, 255));
        // 尾线继承核心线的 alpha（半透明主题网格色不会突然变实）
        // The tail inherits the core's alpha (a translucent theme grid color never turns solid)
        assertEquals(64, ScreenTransform.gridLineTailAlpha(1.5f, 128));
        assertEquals(0, ScreenTransform.gridLineTailAlpha(1.9f, 0));
    }

    // ── GZ-1 高精度手势缩放 / high-precision gesture zoom ──────────────────────

    @Test
    @DisplayName("经典刻度手感不变：±1 增量 = ×1.12 / ÷1.12（容差内） / classic notch feel unchanged: ±1 delta = ×1.12 / ÷1.12")
    void zoomStepKeepsClassicNotchFeel() {
        assertEquals(1.12f, ScreenTransform.zoomStep(1f, 1), 1e-6f);
        assertEquals(1f / 1.12f, ScreenTransform.zoomStep(1f, -1), 1e-6f);
        assertEquals(1.12f * 1.12f, ScreenTransform.zoomStep(1.12f, 1), 1e-6f);
    }

    @Test
    @DisplayName("分数增量连续单调、零增量 no-op、越界钳制 / fractional deltas are continuous and monotone, zero is a no-op, clamps hold")
    void zoomStepIsContinuousAndClamped() {
        // 连续单调 / continuous + monotone
        float z = 1f;
        float prev = z;
        for (double d : new double[]{0.05, 0.1, 0.25, 0.5, 0.75, 1.0, 1.5, 2.0, 3.0}) {
            float nz = ScreenTransform.zoomStep(z, d);
            assertTrue(nz > prev, "增量 " + d + " 必须严格放大 / delta must strictly zoom in");
            prev = nz;
        }
        // 零增量 no-op / zero delta is a no-op
        assertEquals(1.37f, ScreenTransform.zoomStep(1.37f, 0), 1e-7f);
        // 钳制（0.125–2，2026-11-21 拍板）/ clamps (0.125–2, ruled 2026-11-21)
        assertEquals(2f, ScreenTransform.zoomStep(1.9f, 100), 1e-6f);
        assertEquals(0.125f, ScreenTransform.zoomStep(0.13f, -100), 1e-6f);
        assertEquals(2f, ScreenTransform.pinchStep(1.9f, 100), 1e-6f);
        assertEquals(0.125f, ScreenTransform.pinchStep(0.13f, 0.001), 1e-6f);
    }

    @Test
    @DisplayName("缩放锚点不动点：连续缩放序列下光标下图点恒定 / the zoom anchor holds the graph point under the cursor across a continuous sequence")
    void zoomAnchorHoldsGraphPointFixed() {
        // 独立复述 GraphEditor 的 s2c 口径：graph = (screen − 中心)/zoom − cam
        // Independent restatement of GraphEditor's s2c convention
        double mx = 313.7, my = 187.2;
        float sw = 800f, sh = 600f;
        float camX = -42.5f, camY = 17.25f, z = 1f;
        float gx = (float) ((mx - sw / 2) / z - camX), gy = (float) ((my - sh / 2) / z - camY);
        // 一段连续缩放序列（含分数增量）/ a continuous zoom sequence (fractional deltas included)
        for (double d : new double[]{0.37, -0.61, 1.0, -1.0, 0.25, -0.25}) {
            float nz = ScreenTransform.zoomStep(z, d);
            camX = ScreenTransform.anchorPanX(camX, mx, sw, z, nz);
            camY = ScreenTransform.anchorPanY(camY, my, sh, z, nz);
            z = nz;
            float gx2 = (float) ((mx - sw / 2) / z - camX), gy2 = (float) ((my - sh / 2) / z - camY);
            assertEquals(gx, gx2, 1e-2f, "锚点 X 漂移 / anchor X drifted");
            assertEquals(gy, gy2, 1e-2f, "锚点 Y 漂移 / anchor Y drifted");
        }
    }

    @Test
    @DisplayName("捏合直驱：手指间距比 1:1 映射、无操作 no-op、钳制 / pinch drives directly: 1:1 finger ratio, no-op at 1, clamped")
    void pinchStepDrivesDirectlyAndClamps() {
        // 1:1：捏 1.25 倍手指间距 = 放大 1.25 / 1:1 — a 1.25× finger distance zooms 1.25×
        assertEquals(1.25f, ScreenTransform.pinchStep(1f, 1.25), 1e-6f);
        assertEquals(0.8f, ScreenTransform.pinchStep(1f, 0.8), 1e-6f);
        // 比例链乘法性（与帧切分无关）/ multiplicative across frames (frame-split invariant)
        float z = ScreenTransform.pinchStep(ScreenTransform.pinchStep(1.3f, 1.2), 1.1);
        assertEquals(1.3f * 1.2f * 1.1f, z, 1e-5f);
        // no-op 与钳制（0.125–2，2026-11-21 拍板）/ no-op and clamps (0.125–2, ruled 2026-11-21)
        assertEquals(1.37f, ScreenTransform.pinchStep(1.37f, 1.0), 1e-7f);
        assertEquals(2f, ScreenTransform.pinchStep(1.9f, 2.0), 1e-6f);
        assertEquals(0.125f, ScreenTransform.pinchStep(0.13f, 0.2), 1e-6f);
    }

    @Test
    @DisplayName("macOS 捏合增量 → 比例：1+magnification、零/非法/野值 no-op / macOS magnify increment → factor: 1+magnification, no-op for zero/invalid/outliers")
    void magnificationFactorMapsIncrementsAndRejectsOutliers() {
        // 增量语义：+0.1 = ×1.1，-0.5 = ×0.5 / increment semantics: +0.1 = ×1.1, -0.5 = ×0.5
        assertEquals(1.1, ScreenTransform.magnificationFactor(0.1), 1e-9);
        assertEquals(0.5, ScreenTransform.magnificationFactor(-0.5), 1e-9);
        // 零增量与非法值（≤ -1、NaN）都是 no-op / zero and invalid values (≤ -1, NaN) are no-ops
        assertEquals(1.0, ScreenTransform.magnificationFactor(0.0), 1e-9);
        assertEquals(1.0, ScreenTransform.magnificationFactor(-1.0), 1e-9);
        assertEquals(1.0, ScreenTransform.magnificationFactor(-1.7), 1e-9);
        assertEquals(1.0, ScreenTransform.magnificationFactor(Double.NaN), 1e-9);
        // 单帧野值过滤（比例 < 0.2 或 > 5.0）与边界 / single-frame outlier drop (< 0.2 or > 5.0) with edges
        assertEquals(1.0, ScreenTransform.magnificationFactor(9.0), 1e-9);
        assertEquals(1.0, ScreenTransform.magnificationFactor(-0.9), 1e-9);
        assertEquals(0.2, ScreenTransform.magnificationFactor(-0.8), 1e-9);
        assertEquals(5.0, ScreenTransform.magnificationFactor(4.0), 1e-9);
        // 事件链乘法性（与帧切分无关）/ multiplicative event chain (frame-split invariant)
        double chain = ScreenTransform.magnificationFactor(0.12) * ScreenTransform.magnificationFactor(-0.07);
        assertEquals(1.12 * 0.93, chain, 1e-9);
    }

    @Test
    @DisplayName("合成滚轮刻度因子：整刻度=底数倍、分数连续、反向对称 / synthesized wheel notch factor: whole notch = the base, fractional continuous, symmetric")
    void wheelNotchFactorMapsWholeAndFractionalNotches() {
        assertEquals(1.05, ScreenTransform.wheelNotchFactor(120, 1.05), 1e-9);
        assertEquals(1.0, ScreenTransform.wheelNotchFactor(0, 1.05), 1e-9);
        assertEquals(1.0 / 1.05, ScreenTransform.wheelNotchFactor(-120, 1.05), 1e-9);
        // 半刻度 = 平方根（分数连续）/ half a notch = the square root (fractional continuity)
        assertEquals(Math.sqrt(1.05), ScreenTransform.wheelNotchFactor(60, 1.05), 1e-9);
        // 可乘性（与帧切分无关）/ multiplicative (frame-split invariant)
        double f = ScreenTransform.wheelNotchFactor(37, 1.05) * ScreenTransform.wheelNotchFactor(83, 1.05);
        assertEquals(ScreenTransform.wheelNotchFactor(120, 1.05), f, 1e-9);
    }

    // ── 多选拖动整组位移（groupDragDelta）──────────────────────────────────────
    // ── Multi-select group displacement (groupDragDelta) ──────────────────────
    // 整组共用**一个**位移、只量化一次；吸附关时该位移是整数屏幕像素——只有整像素步进
    // 才能让不同小数原点的所有节点在同一时刻跨越渲染取整阈值（实机「慢拖时每个节点跳
    // 1px 的阈值不一样」的根因）。
    // The whole group shares <b>one</b> displacement, quantized once; with snapping off it is
    // whole screen pixels — only a whole-pixel step crosses the render rounding threshold of
    // nodes with different fractional origins at the same instant (the live report "each
    // node's 1px step threshold differs on slow drags").

    /** 整数屏幕原点（transX/transY 恒为整数）。 / Integer screen origin (transX/transY are integers). */
    private static final int DRAG_TRANS = 97;
    private static final float[] DRAG_ORIGINS = {0f, 0.25f, 0.5f, 0.75f, 13.3f, -7.8f, 1000.4f};

    /** 某节点在当前原点施加 dx 后，屏幕原点实际跳了几像素。 / Screen-pixel step of a node after dx. */
    private static int dragScreenStep(float origin, float dx, float zoom) {
        return Math.round((origin + dx) * zoom + DRAG_TRANS) - Math.round(origin * zoom + DRAG_TRANS);
    }

    @Test
    @DisplayName("整组位移·吸附关：同一步进，各节点 1px 阈值同刻跨越 / group delta, snap off: one shared whole-pixel step")
    void groupDragDeltaSnapOffSharesOneWholePixelStep() {
        float[] d = ScreenTransform.groupDragDelta(2.7f, -1.2f, false, NodeRenderer.GS, 0f, 0f, 1f);
        assertEquals(3f, d[0], 1e-5f, "x quantised to a whole screen pixel at zoom 1");
        assertEquals(-1f, d[1], 1e-5f, "y quantised to a whole screen pixel at zoom 1");
        int expectedStep = Math.round(2.7f);
        for (float origin : DRAG_ORIGINS) {
            assertEquals(expectedStep, dragScreenStep(origin, d[0], 1f),
                "every node steps by the same pixel count regardless of its fractional origin");
        }
    }

    @Test
    @DisplayName("整组位移·吸附关+分数缩放：步进仍是整数屏幕像素 / group delta at fractional zoom: the step is still whole pixels")
    void groupDragDeltaSnapOffQuantisesAtFractionalZoom() {
        float zoom = 0.5f;
        float[] d = ScreenTransform.groupDragDelta(1.2f, 0f, false, NodeRenderer.GS, 0f, 0f, zoom);
        assertEquals(2f, d[0], 1e-5f, "1 screen px at zoom 0.5 = 2 graph px");
        int expectedStep = Math.round(1.2f * zoom);
        for (float origin : DRAG_ORIGINS) {
            assertEquals(expectedStep, dragScreenStep(origin, d[0], zoom),
                "fractional origins cross their rounding threshold together");
        }
    }

    @Test
    @DisplayName("整组位移·吸附开：锚点落点对齐网格、位移不随节点原点变 / group delta, snap on: the anchor lands on the lattice")
    void groupDragDeltaSnapOnAnchorsTheClickedNode() {
        float anchorX = 11f, anchorY = 17f;
        float[] d = ScreenTransform.groupDragDelta(40f, 20f, true, NodeRenderer.GS, anchorX, anchorY, 1f);
        assertEquals(0, Math.floorMod(Math.round(anchorX + d[0]), NodeRenderer.GS),
            "anchor x lands exactly on a grid line");
        assertEquals(0, Math.floorMod(Math.round(anchorY + d[1]), NodeRenderer.GS),
            "anchor y lands exactly on a grid line");
        assertEquals(49f, d[0], 1e-5f, "x follows the anchor's snapping, not the raw delta");
        assertEquals(13f, d[1], 1e-5f, "y follows the anchor's snapping, not the raw delta");
        // 位移是组内共用值：两节点间距分毫不动 / the displacement is shared: the gap is preserved
        float a = 12.4f, b = 55.9f;
        assertEquals(a - b, (a + d[0]) - (b + d[0]), 1e-5f, "relative layout is preserved");
    }

    @Test
    @DisplayName("整组位移·无网格的吸附开：退化为未量化位移 / group delta without a lattice: raw passes through")
    void groupDragDeltaSnapWithoutLatticePassesRawThrough() {
        float[] d = ScreenTransform.groupDragDelta(3.5f, -2.5f, true, 0f, 9f, 9f, 1f);
        assertEquals(3.5f, d[0], 1e-5f);
        assertEquals(-2.5f, d[1], 1e-5f);
    }
}
