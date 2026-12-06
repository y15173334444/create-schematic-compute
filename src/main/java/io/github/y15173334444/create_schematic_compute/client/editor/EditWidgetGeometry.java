package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.CustomNodeType;
import io.github.y15173334444.create_schematic_compute.api.CustomWidget;
import io.github.y15173334444.create_schematic_compute.graph.SpatialIndex;

/**
 * 自定义节点编辑区组件的几何单源：滚动条轨道/拇指、widget 行矩形、内容右缘、滚动偏移
 * 钳制与值格式化。EditPanel 绘制、GraphEditAreaClicks 命中、GraphEditor 拖拽全部从本类
 * 取矩形——**不得**在别处重算（渲染与点击各算一份是几何漂移同族陷阱）。
 *
 * <p>行账本仍归 {@link EditAreaGeometry}（18px 行 / 4px 间距）；本类只在账本之上做
 * CUSTOM 的推导。内容高/视口高/行数取自 graph 侧 {@link SpatialIndex}（同一账本）。
 * The single source of geometry for a custom node's edit-area components: the scrollbar
 * rail/thumb, widget row rects, the content right edge, scroll clamping and value
 * formatting. EditPanel drawing, GraphEditAreaClicks hit-testing and GraphEditor dragging
 * all read rects from here — never recompute elsewhere (two hand-mirrored copies are the
 * geometry-drift trap). The row ledger stays in {@link EditAreaGeometry} (18px rows / 4px
 * gaps); this class only derives CUSTOM geometry on top. Content/view heights and row
 * counts come from the graph-side {@link SpatialIndex} (the same ledger).
 */
final class EditWidgetGeometry {

    /** 滚动条宽（节点局部像素）。/ the scrollbar width in node-local px. */
    static final int SCROLLBAR_W = 8;
    /** 轨道上下内缩（避让编辑区边线）。/ the rail's vertical inset (clears the edit-area edges). */
    static final int RAIL_INSET = 6;
    /** 内容右缘留白（与字段 EditBox 的既有 4px 右边距同款）。/ the content right pad (same 4px as the field EditBox margin). */
    static final int RIGHT_PAD = 4;
    /** 拇指最小长度（可抓握）。/ the minimum thumb length (grabbable). */
    static final int MIN_THUMB_H = 12;

    private EditWidgetGeometry() {}

    /** 超视口时给内容让出的右缘宽度（滚动条 + 2px 空隙）。/ the right edge given up when the
     *  viewport overflows (scrollbar + a 2px gap). */
    static int overflowRightPad(CustomNodeType spec) {
        return spec != null && SpatialIndex.customEditOverflows(spec) ? SCROLLBAR_W + 2 : 0;
    }

    /** 内容可用的右缘（节点局部 x）。/ the content's usable right edge (node-local x). */
    static int contentRight(CustomNodeType spec, int nodeW) {
        return nodeW - RIGHT_PAD - overflowRightPad(spec);
    }

    /** 最大滚动偏移。/ the maximum scroll offset. */
    static int maxScroll(CustomNodeType spec) {
        return Math.max(0, SpatialIndex.customEditContentHeight(spec)
            - SpatialIndex.customEditViewHeight(spec));
    }

    /** 钳制滚动偏移。/ clamps a scroll offset.
     *  @param spec 节点 schema / the node schema
     *  @param offset 期望偏移 / the desired offset
     *  @return 钳制后的偏移 / the clamped offset */
    static int clampScroll(CustomNodeType spec, int offset) {
        return Math.max(0, Math.min(offset, maxScroll(spec)));
    }

    /** 行账本 base：滚动后内容从 editTop+4-scroll 起画（rowY 自身再加 4px 间距）。/ the row
     *  ledger's base after scrolling: content starts at editTop+4-scroll (rowY adds its own
     *  4px gap).
     *  @param editTop 编辑区顶部（滚动前的节点局部 y）/ the edit-area top (node-local y before scrolling)
     *  @param scroll 滚动偏移 / the scroll offset
     *  @return rowY 的 base / the base for rowY */
    static int rowBase(int editTop, int scroll) {
        return editTop - scroll;
    }

    /** widget 行的行序号（字段行 + BOOL 行 + ITEM 行之后）。/ the widget row's ordinal (after
     *  the field, BOOL and ITEM rows).
     *  @param spec 节点 schema / the node schema
     *  @param widgetIndex widget 序位 / the widget index
     *  @return 行序号 / the row ordinal */
    static int widgetRow(CustomNodeType spec, int widgetIndex) {
        int[] rows = SpatialIndex.customRowCounts(spec);
        return rows[0] + rows[1] + rows[2] + widgetIndex;
    }

    /** 轨道左缘（节点局部 x）。/ the rail's left edge (node-local x).
     *  @param nodeW 节点宽 / the node width
     *  @return 左缘 x / the left x */
    static int railX0(int nodeW) {
        return nodeW - RIGHT_PAD - SCROLLBAR_W;
    }

    /** 轨道右缘（节点局部 x）。/ the rail's right edge (node-local x).
     *  @param nodeW 节点宽 / the node width
     *  @return 右缘 x / the right x */
    static int railX1(int nodeW) {
        return nodeW - RIGHT_PAD;
    }

    /** 轨道上缘（节点局部 y）。/ the rail's top edge (node-local y).
     *  @param editTop 编辑区顶部 / the edit-area top
     *  @return 上缘 y / the top y */
    static int railY0(int editTop) {
        return editTop + RAIL_INSET;
    }

    /** 轨道下缘（节点局部 y）。/ the rail's bottom edge (node-local y).
     *  @param editTop 编辑区顶部 / the edit-area top
     *  @param viewH 视口高 / the viewport height
     *  @return 下缘 y / the bottom y */
    static int railY1(int editTop, int viewH) {
        return editTop + viewH - RAIL_INSET;
    }

    /** 拇指长度。/ the thumb length.
     *  @param railY0 轨道上缘 / the rail top
     *  @param railY1 轨道下缘 / the rail bottom
     *  @param viewH 视口高 / the viewport height
     *  @param contentH 内容高 / the content height
     *  @return 拇指长度 / the thumb height */
    static int thumbHeight(int railY0, int railY1, int viewH, int contentH) {
        int track = Math.max(1, railY1 - railY0);
        return Math.max(MIN_THUMB_H, Math.min(track, track * viewH / Math.max(1, contentH)));
    }

    /** 拇指上缘。/ the thumb's top edge.
     *  @param railY0 轨道上缘 / the rail top
     *  @param railY1 轨道下缘 / the rail bottom
     *  @param thumbH 拇指长度 / the thumb height
     *  @param viewH 视口高 / the viewport height
     *  @param contentH 内容高 / the content height
     *  @param scroll 滚动偏移 / the scroll offset
     *  @return 拇指上缘 y / the thumb top y */
    static int thumbY0(int railY0, int railY1, int thumbH, int viewH, int contentH, int scroll) {
        int track = Math.max(1, railY1 - railY0);
        int travel = Math.max(0, track - thumbH);
        int maxScroll = Math.max(1, contentH - viewH);
        return railY0 + travel * Math.min(scroll, maxScroll) / maxScroll;
    }

    /** schema 键 → 参数存储序位（与求值/画笔同口径）。/ the schema key → param storage
     *  index (the same mapping as evaluation/painting).
     *  @param spec 节点 schema / the node schema
     *  @param key 参数键 / the param key
     *  @return 序位；缺席为 -1 / the index; -1 when absent */
    static int paramIndex(CustomNodeType spec, String key) {
        if (spec == null || key == null) return -1;
        var params = spec.params();
        for (int i = 0; i < params.size(); i++)
            if (params.get(i).key().equals(key)) return i;
        return -1;
    }

    /** 数值显示（整数省小数、其余两位；供 widget 文本用）。/ value display (integers without
     *  a fraction, others to two decimals; for widget text).
     *  @param value 值 / the value
     *  @return 显示串 / the display string */
    static String formatValue(float value) {
        if (value == Math.rint(value) && Math.abs(value) < 1e9f)
            return String.valueOf((long) value);
        return String.format(java.util.Locale.ROOT, "%.2f", value);
    }

    /** 循环按钮的下一个值（0..states-1，步进 1，越界回绕）。/ the cycler's next value
     *  (0..states-1, unit step, wrapping).
     *  @param current 当前值 / the current value
     *  @param states 状态数 / the state count
     *  @return 下一个值 / the next value */
    static float cycleNext(float current, int states) {
        int n = Math.max(2, states);
        int cur = Math.round(current);
        int next = Math.floorMod(cur + 1, n);
        return next;
    }

    /** 步进按钮的下一个值（有限性守卫）。/ the stepper's next value (finiteness guard).
     *  @param current 当前值 / the current value
     *  @param step 步进量 / the step
     *  @return 下一个值 / the next value */
    static float stepNext(float current, float step) {
        float v = current + step;
        return Float.isFinite(v) ? v : current;
    }

    /** widget 的类型（便于绘制/点击分支）。/ the widget's kind.
     *  @param widget widget 声明 / the widget declaration
     *  @return 类型 / the kind */
    static CustomWidget.Kind kind(CustomWidget widget) {
        return widget.kind();
    }
}
