package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.CustomNodeType;
import io.github.y15173334444.create_schematic_compute.api.client.CustomNodePaintContext;
import io.github.y15173334444.create_schematic_compute.api.client.NodeCanvas;
import io.github.y15173334444.create_schematic_compute.graph.EvalSnapshot;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;

/**
 * {@link CustomNodePaintContext} 的实现（渲染侧、跨帧单例复用）。每帧由 NodeRenderer
 * 在绘制一个带画笔的自定义节点前 {@link #bind} 一次；参数/物品的键映射与求值侧
 * （{@code CustomNodeEval.Ctx}）同口径：NUMBER/BOOL 走 schema 序位 → {@code node.params}，
 * TEXT 走 {@code customTextParams}，ITEM 走 schema ITEM 序位 → {@code itemParams}。
 *
 * <p>只读交付纪律：本类不复制参数/文本/物品（渲染每帧一次，复制反而制造垃圾）；画笔拿到的
 * 是节点客户端副本的只读视图。<b>不得跨帧缓存本实例</b>（bind 会改写内部字段）。</p>
 *
 * <p>Implementation of {@link CustomNodePaintContext} (render side, a cross-frame singleton
 * reused). NodeRenderer {@link #bind}s it once before painting each custom node and the key
 * mappings match the evaluation side (NUMBER/BOOL via the schema index into
 * {@code node.params}, TEXT via {@code customTextParams}, ITEM via the schema ITEM ordinal
 * into {@code itemParams}). Read-only delivery discipline: params/text/items are not
 * copied (once per frame; copying would only make garbage) — the painter sees a read-only
 * view of the client node copy. Never cache this instance across frames (bind mutates it).</p>
 */
final class CustomNodePaintContextImpl implements CustomNodePaintContext {

    private final NodeCanvasImpl canvas = new NodeCanvasImpl();
    private GraphNode node;
    private CustomNodeType spec;
    private io.github.y15173334444.create_schematic_compute.graph.NodeGraph graph;
    private int bandWidth;
    private int bandHeight;
    private float zoom;
    private boolean detail;
    private EvalSnapshot snapshot;
    private long millis;
    private GuiGraphics graphics;

    void bind(GraphNode node, CustomNodeType spec, io.github.y15173334444.create_schematic_compute.graph.NodeGraph graph,
              GuiGraphics graphics, int bandWidth, int bandHeight,
              float zoom, boolean detail, EvalSnapshot snapshot, long millis) {
        this.node = node;
        this.spec = spec;
        this.graph = graph;
        this.graphics = graphics;
        this.bandWidth = bandWidth;
        this.bandHeight = bandHeight;
        this.zoom = zoom;
        this.detail = detail;
        this.snapshot = snapshot;
        this.millis = millis;
    }

    private int paramIndex(String key) {
        if (key == null || spec == null) return -1;
        var params = spec.params();
        for (int i = 0; i < params.size(); i++)
            if (params.get(i).key().equals(key)) return i;
        return -1;
    }

    private int itemSlotIndex(String key) {
        int index = paramIndex(key);
        if (index < 0) return -1;
        int slot = 0;
        var params = spec.params();
        for (int i = 0; i < index; i++)
            if (params.get(i).kind() == CustomNodeType.CustomParam.ParamKind.ITEM) slot++;
        return params.get(index).kind() == CustomNodeType.CustomParam.ParamKind.ITEM ? slot : -1;
    }

    @Override public String nodeId() { return node.customId; }
    @Override public int bandWidth() { return bandWidth; }
    @Override public int bandHeight() { return bandHeight; }
    @Override public float zoom() { return zoom; }
    @Override public boolean detail() { return detail; }
    @Override public long millis() { return millis; }

    @Override public float numberParam(String key) {
        int i = paramIndex(key);
        return i >= 0 && node.params != null && i < node.params.length ? node.params[i] : 0f;
    }

    @Override public String textParam(String key) {
        if (key == null || node.customTextParams == null) return "";
        return node.customTextParams.getOrDefault(key, "");
    }

    @Override public boolean boolParam(String key) {
        return numberParam(key) > 0.5f;
    }

    @Override public ItemStack itemParam(String key) {
        int slot = itemSlotIndex(key);
        if (slot < 0 || node.itemParams == null || slot >= node.itemParams.length) return null;
        return node.itemParams[slot];
    }

    @Override public int outputCount() {
        return spec == null ? 0 : spec.outputs();
    }

    @Override public float output(int index) {
        if (snapshot == null || node == null || index < 0 || index >= outputCount()) return 0f;
        return snapshot.get(node.id, index);
    }

    /** 输入值：上游输出 + 当前图连线（与求值侧同源；无图/无快照 = 0）。/ the input value:
     *  the upstream output plus the live graph's wire (the same source as evaluation;
     *  no graph/snapshot = 0). */
    @Override public float input(int index) {
        if (graph == null || node == null || snapshot == null || index < 0) return 0f;
        return graph.getInputValue(node.id, index, snapshot.outputs());
    }

    /** 接入判定：当前图里该输入引脚是否有连线。 / the connected verdict: whether the pin
     *  has a wire in the live graph. */
    @Override public boolean inputConnected(int index) {
        return graph != null && node != null && index >= 0 && graph.hasInputConnection(node.id, index);
    }

    @Override public NodeCanvas canvas() { return canvas; }

    /** 窄画布实现：绘制姿态由 NodeRenderer 预先平移/缩放到位，本类只发原语。
     *  The narrow-canvas implementation: the render pose is already translated/scaled by
     *  NodeRenderer; this class only emits primitives. */
    private final class NodeCanvasImpl implements NodeCanvas {
        @Override public void fill(int x0, int y0, int x1, int y1, int argb) {
            graphics.fill(x0, y0, x1, y1, argb);
        }

        @Override public void outline(int x0, int y0, int x1, int y1, int argb) {
            graphics.renderOutline(x0, y0, x1 - x0, y1 - y0, argb);
        }

        @Override public void line(int x0, int y0, int x1, int y1, int argb) {
            // 轴对齐用矩形填充（1 局部像素），其余走 Bresenham——与内置图表同一画法。
            // Axis-aligned lines fill a 1-local-px rect; others run Bresenham — the same
            // drawing as the built-in charts.
            if (y0 == y1) {
                graphics.fill(Math.min(x0, x1), y0, Math.max(x0, x1) + 1, y0 + 1, argb);
                return;
            }
            if (x0 == x1) {
                graphics.fill(x0, Math.min(y0, y1), x0 + 1, Math.max(y0, y1) + 1, argb);
                return;
            }
            int dx = Math.abs(x1 - x0), sx = x0 < x1 ? 1 : -1;
            int dy = -Math.abs(y1 - y0), sy = y0 < y1 ? 1 : -1;
            int err = dx + dy;
            while (true) {
                graphics.fill(x0, y0, x0 + 1, y0 + 1, argb);
                if (x0 == x1 && y0 == y1) break;
                int e2 = 2 * err;
                if (e2 >= dy) { err += dy; x0 += sx; }
                if (e2 <= dx) { err += dx; y0 += sy; }
            }
        }

        @Override public void text(String text, int x, int y, int argb) {
            if (text == null || text.isEmpty()) return;
            graphics.drawString(Minecraft.getInstance().font, text, x, y, argb, false);
        }
    }
}
