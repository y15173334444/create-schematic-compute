package io.github.y15173334444.create_schematic_compute.graph;

import java.util.*;

/**
 * Uniform grid-based spatial hash index for fast spatial queries on graph nodes.
 * Used by {@code GraphEditor} to accelerate {@code hitNode()}, {@code findNodeBelow()},
 * {@code moveContainedNodes()}, box-select, and {@code hitConn()}.
 *
 * <p>Rebuilt once per frame in {@code renderBg()} — O(n × avgCellsPerNode).</p>
 */
public class SpatialIndex {

    /** Grid cell size in graph-space pixels. */
    public static final int CELL_SIZE = 256;

    private final Map<Long, List<GraphNode>> cells = new HashMap<>();

    /** Pack two ints into a single long cell key. */
    private static long cellKey(int cx, int cy) {
        return ((long) cx << 32) | (cy & 0xFFFF_FFFFL);
    }

    /** Compute cell coordinate from a graph-space coordinate. */
    private static int cellCoord(float v) {
        return (int) Math.floor(v / CELL_SIZE);
    }

    /**
     * Full rebuild of the index from the current node list.
     * Called once per frame in {@code renderBg()} before any spatial queries.
     */
    public void build(List<GraphNode> nodes) {
        build(nodes, null);
    }

    /**
     * Full rebuild with expanded-edit-panel awareness (static edit-height estimate).
     * Expanded nodes get their edit panel height added to the AABB so that
     * {@code queryPoint} returns them for clicks in the expanded area, enabling
     * correct z-ordering via {@code compareHitOrder}.
     */
    public void build(List<GraphNode> nodes, java.util.Set<Integer> expandedIds) {
        build(nodes, expandedIds, null);
    }

    /**
     * Full rebuild with expanded-edit-panel awareness.
     * {@code expandedEditHeight} 为展开节点提供**实测**编辑区高度（来自存活的 EditState，
     * 与渲染/裁剪/遮挡同口径）；传 null 回退到 {@link #editHeight(GraphNode)} 静态估算。
     * 实测口径必须进索引：静态估算（逻辑行、32 行封顶）短于实际渲染面板时，面板尾部会
     * 逸出索引 AABB，点击尾部时 {@code queryPoint} 找不到节点自身，z 序遮挡门控失效。
     * Full rebuild with expanded-edit-panel awareness. {@code expandedEditHeight} supplies
     * the **measured** edit-panel height of an expanded node (from the live EditState — the
     * same source as rendering/culling/occlusion); {@code null} falls back to the static
     * {@link #editHeight(GraphNode)} estimate. The measured height must feed the index: when
     * the static estimate (logical lines, 32-line cap) is shorter than the rendered panel,
     * the panel tail escapes the indexed AABB, {@code queryPoint} misses the node for clicks
     * on the tail, and the z-order occlusion gate is defeated.
     */
    public void build(List<GraphNode> nodes, java.util.Set<Integer> expandedIds,
                      java.util.function.ToIntFunction<GraphNode> expandedEditHeight) {
        cells.clear();
        for (var n : nodes) {
            float w = n.type == NodeType.COMMENT ? n.commentWidth : nwStatic(n);
            float h = n.type == NodeType.COMMENT ? n.commentHeight : nhStatic(n);
            if (expandedIds != null && expandedIds.contains(n.id)) {
                h += expandedEditHeight != null ? expandedEditHeight.applyAsInt(n) : editHeight(n);
            }
            int minCX = cellCoord(n.x);
            int minCY = cellCoord(n.y);
            int maxCX = cellCoord(n.x + w);
            int maxCY = cellCoord(n.y + h);
            for (int cx = minCX; cx <= maxCX; cx++) {
                for (int cy = minCY; cy <= maxCY; cy++) {
                    cells.computeIfAbsent(cellKey(cx, cy), k -> new ArrayList<>()).add(n);
                }
            }
        }
    }

    /**
     * Query all nodes whose AABB overlaps the given rectangle (in graph-space).
     * Results are deduplicated.
     */
    public List<GraphNode> queryRect(float x, float y, float w, float h) {
        int minCX = cellCoord(x);
        int minCY = cellCoord(y);
        int maxCX = cellCoord(x + w);
        int maxCY = cellCoord(y + h);
        List<GraphNode> result = new ArrayList<>();
        // For small query ranges, linear scan with an identity set is faster than a HashSet
        Set<GraphNode> seen = null;
        int expectedCells = (maxCX - minCX + 1) * (maxCY - minCY + 1);
        if (expectedCells > 1) seen = new HashSet<>();
        for (int cx = minCX; cx <= maxCX; cx++) {
            for (int cy = minCY; cy <= maxCY; cy++) {
                List<GraphNode> bucket = cells.get(cellKey(cx, cy));
                if (bucket == null) continue;
                if (seen == null) {
                    // Single cell — no dedup needed
                    result.addAll(bucket);
                } else {
                    for (var n : bucket) {
                        if (seen.add(n)) result.add(n);
                    }
                }
            }
        }
        return result;
    }

    /**
     * Query all nodes that cover the given point (in graph-space).
     */
    public List<GraphNode> queryPoint(float px, float py) {
        List<GraphNode> bucket = cells.get(cellKey(cellCoord(px), cellCoord(py)));
        if (bucket == null) return new ArrayList<>();
        return new ArrayList<>(bucket);
    }

    // — Static helpers for node dimensions (mirrors NodeRenderer.nw/nh) —

    /** 节点几何的**唯一权威**（渲染 NodeRenderer.nw/nh 委托到这里）——新增宽体/图表类节点
     *  只改此处，命中索引与渲染天然同步（曾有第二份手工镜像漏加曲线节点导致触摸宽度不符）。
     *  The single source of truth for node geometry (NodeRenderer.nw/nh delegate here) -
     *  add wide/chart node kinds here only; hit index and rendering stay in sync (a second
     *  hand-mirrored copy once missed the curve nodes and broke touch width). */
    public static float nwStatic(GraphNode n) {
        if (n.type == NodeType.COMMENT) return n.commentWidth;
        if (n.type == NodeType.FORMULA) return 240f; // = NodeRenderer.WIDE_NW
        if (n.type == NodeType.DEBUG_SIGNAL_GEN || n.type == NodeType.DEBUG_PROBE) return 240f;
        if (n.isCurveNode()) return 240f; // AMP/WSHAPE：曲线图表宽体 / curve chart wide body
        // 自定义节点：体部带宽度随 schema 声明（几何单源；提供方缺席回退默认宽）。
        // Custom nodes: the body-band width rides the schema (geometry single source; a
        // missing provider falls back to the default width).
        if (n.type == NodeType.CUSTOM) {
            var spec = CustomNodeRegistry.get(n.customId);
            if (spec != null) return 140f + spec.ui().body().extraWidth();
        }
        return 140f; // = NodeRenderer.NW
    }

    public static float nhStatic(GraphNode n) {
        if (n.type == NodeType.COMMENT) return n.commentHeight;
        float base = 18f + 16f * (n.functionalInputs() + n.outputs()); // = HH + PH * rows
        if (n.type == NodeType.DEBUG_SIGNAL_GEN) return base + 84f; // XY 图区域 / chart band
        if (n.type == NodeType.DEBUG_PROBE) return base + 64f;       // 数值 + 趋势图
        if (n.isCurveNode()) return base + 84f;                      // AMP/WSHAPE 曲线图区域
        // 自定义节点：体部带高度随 schema 声明（同上，几何单源）。
        // Custom nodes: the body-band height rides the schema (same single source).
        if (n.type == NodeType.CUSTOM) {
            var spec = CustomNodeRegistry.get(n.customId);
            if (spec != null) return base + spec.ui().body().extraHeight();
        }
        return base;
    }

    /** CUSTOM 编辑区视口上限（图空间像素）：内容超过它时节点高度收口，由编辑区滚动条
     *  浏览余下内容；只作用于自定义节点（内置节点行为零变化）。
     *  The CUSTOM edit-area viewport cap (graph-space px): content beyond it caps the node
     *  height and the edit-area scrollbar browses the rest; custom nodes only.
     *  Built-in nodes are untouched. */
    public static final int CUSTOM_EDIT_VIEW_MAX_H = 216;

    /** CUSTOM 编辑区内容高（未收口）：字段行 18 + BOOL 行 16 + ITEM 行 18 + pad 方块
     *  {@value io.github.y15173334444.create_schematic_compute.api.CustomPad#PAD_ROWS}×18 +
     *  widget 行 18，与 EditPanel 绘制、点击命中同一账本。
     *  The CUSTOM edit-area content height (uncapped): field rows 18 + BOOL rows 16 + ITEM
     *  rows 18 + pad blocks PAD_ROWS×18 + widget rows 18 — the same ledger as the EditPanel
     *  draw and click hits.
     *  @param spec 节点 schema（null 时为 0）/ the node schema (0 when null)
     *  @return 内容高（图空间像素）/ the content height in graph-space px */
    public static int customEditContentHeight(
            io.github.y15173334444.create_schematic_compute.api.CustomNodeType spec) {
        if (spec == null) return 0;
        int[] rows = customRowCounts(spec);
        return 6 + rows[0] * 18 + rows[1] * 16 + rows[2] * 18
            + spec.ui().padCount() * customPadHeight()
            + spec.ui().widgetCount() * 18;
    }

    /** 单个二维面板占的方块高（行账本行数 × 18）。/ the block height of one pad
     *  (ledger rows × 18).
     *  @return 面板高（图空间像素）/ the pad height in graph-space px */
    public static int customPadHeight() {
        return io.github.y15173334444.create_schematic_compute.api.CustomPad.PAD_ROWS * 18;
    }

    /** CUSTOM 编辑区行数（未计 pad/widget）：{字段行, BOOL 行, ITEM 行}——渲染/命中/高度
     *  账本共用同一计数（字段行 = fieldRow 为真的 NUMBER/TEXT，schema 序）。
     *  The CUSTOM edit-area row counts (pads/widgets excluded): {field, BOOL, ITEM} — rendering,
     *  hit-testing and the height ledger share these counts (fields = NUMBER/TEXT with
     *  fieldRow true, schema order).
     *  @param spec 节点 schema / the node schema
     *  @return 三元素计数数组 / a three-element count array */
    public static int[] customRowCounts(
            io.github.y15173334444.create_schematic_compute.api.CustomNodeType spec) {
        int fields = 0, bools = 0, items = 0;
        if (spec != null) {
            for (var cp : spec.params()) {
                if (cp.kind() == io.github.y15173334444.create_schematic_compute.api.CustomNodeType.CustomParam.ParamKind.BOOL) bools++;
                else if (cp.kind() == io.github.y15173334444.create_schematic_compute.api.CustomNodeType.CustomParam.ParamKind.ITEM) items++;
                else if (cp.fieldRow()) fields++;
            }
        }
        return new int[]{fields, bools, items};
    }

    /** CUSTOM 编辑区视口高（收口后）：节点实际使用的编辑区高度。
     *  The CUSTOM edit-area viewport height (capped): the height the node actually uses.
     *  @param spec 节点 schema / the node schema
     *  @return 视口高（图空间像素）/ the viewport height in graph-space px */
    public static int customEditViewHeight(
            io.github.y15173334444.create_schematic_compute.api.CustomNodeType spec) {
        return Math.min(customEditContentHeight(spec), CUSTOM_EDIT_VIEW_MAX_H);
    }

    /** CUSTOM 编辑区是否需要滚动条（内容超视口）。
     *  Whether the CUSTOM edit area needs a scrollbar (content exceeds the viewport).
     *  @param spec 节点 schema / the node schema
     *  @return 内容超视口时为 true / true when the content exceeds the viewport */
    public static boolean customEditOverflows(
            io.github.y15173334444.create_schematic_compute.api.CustomNodeType spec) {
        return customEditContentHeight(spec) > CUSTOM_EDIT_VIEW_MAX_H;
    }

    /** 展开编辑区高度（图空间，无 EditState 的静态估算）：与 nwStatic/nhStatic 同为节点
     *  几何单一真相源，裁剪/命中/遮挡与编辑器渲染共用（原 EditPanel.calcRenderHeight 的
     *  纯几何部分）。/ Expanded edit-panel height (graph space, the static estimate without
     *  an EditState): alongside nwStatic/nhStatic the single node-geometry source, shared
     *  by culling/hit-tests/occlusion and the editor renderer (the pure-geometry part of
     *  the old EditPanel.calcRenderHeight). */
    public static int editHeight(GraphNode n) {
        return editHeight(n, -1, -1);
    }

    /** 展开编辑区高度（图空间）：{@code dynamicFieldCount} ≥ 0 覆盖 ACCUMULATOR/INTEGRATOR
     *  的动态字段行数（有 EditState 时的实测字段数）；{@code formulaContentHeight} ≥ 0 覆盖
     *  FORMULA 脚本框高度（实测内容高）。负值走静态估算分支。
     *  Expanded edit-panel height (graph space): dynamicFieldCount overrides the dynamic
     *  field-row count of ACCUMULATOR/INTEGRATOR (measured from an EditState);
     *  formulaContentHeight overrides the FORMULA script-box height (measured content
     *  height). Negative values take the static-estimate branches. */
    public static int editHeight(GraphNode n, int dynamicFieldCount, int formulaContentHeight) {
        if (n == null) return 0;
        int h = 6;
        if (n.type.paramNames.length > 0 && n.type != NodeType.BOOL && n.type != NodeType.GATE && n.type != NodeType.T_FLIPFLOP
            && n.type != NodeType.LATCH && n.type != NodeType.IMAGE && n.type != NodeType.IMAGE_SEQUENCE
            && n.type != NodeType.DEBUG_SIGNAL_GEN && n.type != NodeType.MOUSE_JOYSTICK
            && n.type != NodeType.TX_OUT && n.type != NodeType.SPEED_CTRL
            && n.type != NodeType.ANGLE_UNWRAP) {
            if (n.type == NodeType.KEYBOARD || n.type == NodeType.GAMEPAD_BUTTON) {
                h += 24;
            } else if (n.type == NodeType.ACCUMULATOR || n.type == NodeType.INTEGRATOR) {
                h += (dynamicFieldCount >= 0 ? dynamicFieldCount : n.params.length) * 18;
            } else h += n.type.editableParamCount() * 18;   // rev 等按钮参数不占 EditBox 行 / button-only params take no EditBox row
        }
        if (n.type == NodeType.BOOL && n.params.length > 0) h += 16;
        // CUSTOM（公开 API 波 1 批 C）：字段行（NUMBER/TEXT EditBox，schema 序）+ BOOL
        // 开关行——与 EditPanel 绘制、GraphEditor 点击段同一账本。
        // CUSTOM (wave 1 batch C): field rows (NUMBER/TEXT EditBoxes in schema order) +
        // BOOL toggle rows — the same ledger as the EditPanel draw and the GraphEditor
        // click segment.
        if (n.type == NodeType.CUSTOM) {
            var spec = io.github.y15173334444.create_schematic_compute.graph.CustomNodeRegistry.get(n.customId);
            if (spec != null) {
                // 字段行 + BOOL 行 + ITEM 行 + widget 行；内容超视口则收口到视口高
                // （滚动条浏览余下内容——节点不再无限增高）。
                // Field + BOOL + ITEM + widget rows; content beyond the viewport caps the
                // height (the scrollbar browses the rest — the node stops growing).
                h = customEditViewHeight(spec);
            }
        }
        // 正/反转按钮（输出指令类）/ forward-reverse toggle (output-command nodes)
        if (n.type == NodeType.MOVE || n.type == NodeType.ROTATE
            || n.type == NodeType.TX_OUT || n.type == NodeType.SPEED_CTRL) h += 18;
        // 折返区间两段式切换行 / fold-range segmented toggle row
        if (n.type == NodeType.ANGLE_UNWRAP) h += 18;
        // v1.2.6 音频节点按钮行 + HUD 范围/间隔步进行 / audio-node button rows + HUD stepper rows
        if (n.type == NodeType.MUSIC) h += 54;            // 播放编辑区三行（激活/播放/循环）/ playback panel, three rows
        if (n.type == NodeType.CHANNEL) h += 36;          // 布局预设两行（3+2）/ layout presets, two rows
        if (n.type == NodeType.HUD_PITCH_LADDER) h += 36; // 范围/间隔两行 / range & interval steppers
        if (n.type == NodeType.MOUSE_JOYSTICK && n.params.length > 0) h += 16;
        if ((n.type == NodeType.GATE || n.type == NodeType.T_FLIPFLOP || n.type == NodeType.LATCH) && n.params.length > 1) h += 16; // 当前状态一行（旧「初始状态」行已随 1.3.0 退役）/ one current-state row (the old initial-state row retired in 1.3.0)
        if (n.type == NodeType.REDSTONE_IN || n.type == NodeType.REDSTONE_OUT) h += 32;
        // 私有编辑区两行 = 频道行 22 + 类型片行 18（与 EditPanel 绘制同账本——缺行会让
        // 类型片行戳出面板底，实测穿模）。/ The private edit panel draws two rows — channel
        // row 22 + type-chip row 18 (the same ledger as the EditPanel draw — a missing row
        // lets the chip row clip out of the panel, seen in-game as bleed-through).
        if (n.type == NodeType.PRIVATE_IN || n.type == NodeType.PRIVATE_OUT) h += 40;
        if (n.type == NodeType.BUS_IN || n.type == NodeType.BUS_OUT) {
            int bands = n.signalBands != null ? n.signalBands.size() : 0;
            h += 22 + bands * 18 + 20;
        }
        if (n.type == NodeType.COMMENT) {
            h += Math.round(n.commentHeight) - 12;
        }
        if (n.type == NodeType.FORMULA) {
            // 摘要行 + 参数行(warm 等,刀5) + 脚本编辑区高度 / summary + param rows (warm etc., knife 5) + script box height
            // 实测框高（视觉行、折行感知）由调用方量好传入；此分支是无 EditState 窗口的
            // 静态估算：按逻辑行**不封顶**计数（旧 32 行封顶会让长脚本的面板尾部逸出索引
            // AABB，尾部点击判成被遮挡）。折行仍只在实测路径建模，静态分支不伪造字体宽度。
            // The measured box height (visual lines, word-wrap aware) arrives as a parameter;
            // this branch is the static estimate for EditState-less windows: logical lines,
            // **uncapped** (the old 32-line cap let a long script's panel tail escape the
            // indexed AABB, so tail clicks were judged occluded). Word-wrap is modeled only
            // by the measured path — the static branch does not fake font metrics.
            int paramRows = n.type.editableParamCount();
            if (formulaContentHeight >= 0) {
                h += 22 + paramRows * 18 + formulaContentHeight + 12;
            } else {
                int lineCount = n.formula.isEmpty() ? 1 : Math.max(1, n.formula.split("\n", -1).length);
                h += 22 + paramRows * 18 + lineCount * 12 + 12;
            }
        }
        if (n.type == NodeType.TEXT) h += 22;
        if (n.type == NodeType.DEBUG_SIGNAL_GEN) {
            // 模式切换行（始终可见）+ 条件 EditBox / mode toggle rows (always) + conditional EditBoxes
            h += 36; // 2 toggle rows: setMode + outMode
            int setMode = n.params.length > 0 ? (int) n.params[0] : 0;
            int outMode = n.params.length > 1 ? (int) n.params[1] : 0;
            if (setMode == DebugSignals.SET_FORMULA) h += 18; // formula EditBox
            if (setMode == DebugSignals.SET_MANUAL
                && outMode == DebugSignals.OUT_FREQ) h += 18; // speed (manual+frequency only)
            if (setMode == DebugSignals.SET_MANUAL) h += 18; // amplitude (manual only)
        }
        if (n.type == NodeType.IMAGE || n.type == NodeType.IMAGE_SEQUENCE) h += 54 + 36 + 32; // 3 move/rot fields + 2 canvas-size fields + 2 toggles
        if (n.type == NodeType.TEXT || n.type == NodeType.DATA) h += 22;
        if (n.type == NodeType.ENCAP_INPUT || n.type == NodeType.ENCAP_OUTPUT) h += 22;
        return h;
    }
}
