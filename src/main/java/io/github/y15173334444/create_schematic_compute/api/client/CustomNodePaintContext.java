package io.github.y15173334444.create_schematic_compute.api.client;

import net.minecraft.world.item.ItemStack;

/**
 * 一次自定义节点体部带绘制交付的只读上下文（本模组公开 API 的客户端组成部分）。
 * 值级读取面：参数、上一求值 tick 的输出、缩放/LOD 与时基；<b>不出现</b>任何图域类型
 * （GraphNode/NodeGraph/EvalSnapshot 等）。实现侧持有并跨帧复用一个实例——
 * <b>画笔不得缓存本上下文引用</b>（契约，不是防御）。
 *
 * <p><b>线程</b>：渲染线程，每帧每可见节点至多一次。<b>不得</b>读写世界、发起网络、
 * 阻塞或开线程；需要世界数据请在服务端求值回调里算好后经输出/参数带到客户端。</p>
 *
 * <p>The read-only context handed to a {@link CustomNodePainter} for one body-band paint
 * (the client-side face of this mod's public API). A value-level read surface: params, the
 * previous evaluation tick's outputs, zoom/LOD and a time base — zero graph-domain types in
 * sight. The implementation holds and reuses one instance across frames; <b>painters must
 * not cache this context reference</b> (a contract, not a defense). Thread: the render
 * thread, at most once per visible node per frame. Do not touch the world, start network or
 * blocking work, or spawn threads; compute world data in the server evaluation callback and
 * carry it to the client through outputs/params.</p>
 */
public interface CustomNodePaintContext {

    /** 节点类型 id（{@code "modid:node_id"}）。/ the node type id ("modid:node_id").
     *  @return 稳定 id / the stable id */
    String nodeId();

    /** 体部带宽度（节点局部像素）。/ the band width in node-local px.
     *  @return 带宽度 / the band width */
    int bandWidth();

    /** 体部带高度（节点局部像素）。/ the band height in node-local px.
     *  @return 带高度 / the band height */
    int bandHeight();

    /** 当前画布缩放（画笔的局部坐标已按它缩放）。/ the current canvas zoom (local coords are scaled by it).
     *  @return 缩放倍率 / the zoom factor */
    float zoom();

    /** LOD 判定：与内置次要文字同口径；false 时画笔应跳过细字/密线（缩放过低不可读）。/ the LOD flag, the
     *  same rule as built-in secondary text; when false, skip fine text/dense lines (unreadable at low zoom).
     *  @return 允许细节绘制时为 true / true when detail drawing is worthwhile */
    boolean detail();

    /** 仅供动画相位的墙钟毫秒（非游戏刻，不承诺与服务端 tick 对齐）。/ wall-clock millis for animation
     *  phase only (not a game tick; no promise of alignment with the server tick).
     *  @return 当前墙钟毫秒 / current wall-clock millis */
    long millis();

    /** 数值参数（schema NUMBER 控件；键缺席/非法 = 0）。/ a number param (schema NUMBER control; absent/invalid = 0).
     *  @param key NUMBER 控件的键 / the NUMBER control's key
     *  @return 控件值 / the value */
    float numberParam(String key);

    /** 文本参数（schema TEXT 控件；键缺席 = 空串）。/ a text param (schema TEXT control; absent = "").
     *  @param key TEXT 控件的键 / the TEXT control's key
     *  @return 文本 / the text */
    String textParam(String key);

    /** 布尔参数（schema BOOL 控件；存储值 &gt; 0.5 为真，键缺席 = false）。/ a bool param (schema BOOL
     *  control; a stored value &gt; 0.5 reads true, absent = false).
     *  @param key BOOL 控件的键 / the BOOL control's key
     *  @return 布尔值 / the boolean */
    boolean boolParam(String key);

    /** 物品参数（schema ITEM 控件；未设置 = {@link ItemStack#EMPTY}，键非法 = null）。
     *  <p>An item param (schema ITEM control; unset = {@link ItemStack#EMPTY}, invalid key = null).</p>
     *  @param key ITEM 控件的键 / the ITEM control's key
     *  @return 物品 / the item */
    ItemStack itemParam(String key);

    /** 输出引脚数（= schema 输出标签数）。/ the output-pin count (= the schema's output label count).
     *  @return 输出数 / the output count */
    int outputCount();

    /** 上一求值 tick 的输出值（无快照/越界 = 0；<b>不是</b>本帧实时的求值）。/ the previous evaluation
     *  tick's output value (no snapshot / out of range = 0; not this frame's live evaluation).
     *  @param index 输出引脚序位 / the output pin index
     *  @return 输出值 / the output value */
    float output(int index);

    /** 输入引脚值（客户端由「上游输出 + 当前图连线」解析，与求值侧同源；未接入/无快照 =
     *  0）。/ an input-pin value (the client resolves it from the upstream output plus the
     *  live graph's wire, the same source as evaluation; unconnected/no snapshot = 0).
     *  @param index 输入引脚序位 / the input pin index
     *  @return 输入值 / the input value */
    default float input(int index) {
        return 0f;
    }

    /** 第 {@code index} 个输入引脚是否有连线（「接入」判定；与
     *  {@link io.github.y15173334444.create_schematic_compute.api.CustomNodeContext#inputConnected(int)} 同语义）。/ whether input pin
     *  {@code index} has a wire (the connected verdict; same semantics as
     *  {@link io.github.y15173334444.create_schematic_compute.api.CustomNodeContext#inputConnected(int)}).
     *  @param index 输入引脚序位 / the input pin index
     *  @return 有连线时为 true / true when the pin has a wire */
    default boolean inputConnected(int index) {
        return false;
    }

    /** 窄画布（局部坐标、已按 zoom 缩放；只画，不改变状态）。/ the narrow canvas (local coords,
     *  already scaled by zoom; draws only — it changes no state).
     *  @return 画布 / the canvas */
    NodeCanvas canvas();
}
