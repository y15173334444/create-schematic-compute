package io.github.y15173334444.create_schematic_compute.api.client;

import io.github.y15173334444.create_schematic_compute.api.CustomNodeType;

/**
 * 自定义节点的体部带画笔（本模组公开 API 的客户端组成部分）。提供方实现本接口并在
 * 客户端初始化期经 {@link CustomNodePainters#register} 注册到自己的节点 id。
 *
 * <p><b>绘制范围</b>：只能画在体部带内（引擎用裁剪矩形兜住，越界不可见）；标题栏、
 * 引脚、边框、编辑区与一切交互仍归本模组。<b>失败隔离</b>：抛出异常只让本节点本帧
 * 回退通用外观（日志按 modid+id 每会话一次），不会把渲染线程带崩。</p>
 *
 * <p>A custom node's body-band painter (the client-side face of this mod's public API).
 * Providers implement it and register against their node id at client setup via
 * {@link CustomNodePainters#register}. Drawing is confined to the body band (the engine
 * clips it; out-of-band pixels are invisible); the title bar, pins, frame, edit area and
 * every interaction stay with this mod. Failure isolation: an exception only reverts this
 * node to the generic look for the frame (logged once per session per modid+id) and never
 * takes the render thread down.</p>
 *
 * @see CustomNodeType#ui()
 */
@FunctionalInterface
public interface CustomNodePainter {

    /**
     * 绘制一帧。每帧每可见节点至多一次；开销进本模组的性能观测桶（单节点超阈值会告警）。
     * Paint one frame. At most once per visible node per frame; the cost feeds this mod's
     * performance bucket (an over-budget single node is warned about once).
     *
     * @param ctx 本次绘制的只读上下文（不得跨帧缓存）/ this paint's read-only context (do not cache across frames)
     */
    void paint(CustomNodePaintContext ctx);
}
