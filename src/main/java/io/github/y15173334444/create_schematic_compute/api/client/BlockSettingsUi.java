package io.github.y15173334444.create_schematic_compute.api.client;

import net.minecraft.client.gui.components.AbstractWidget;

import java.util.function.Consumer;
import java.util.function.DoubleConsumer;

/**
 * 侧栏「方块」设置页里可放置的控件集（本模组公开 API 的客户端组成部分）。引擎负责
 * 绘制、滚动、焦点、拖动与键盘路由；附属只声明行并接收值变化回调。
 *
 * <p><b>值域归附属</b>：这些控件是<b>客户端 UI</b>——值不持久化、不同步，回调触发时由
 * 附属自己决定写配置、发自己的网络包或只影响本端视觉。需要服务端权威的参数请在回调里
 * 走附属自己的协议。</p>
 *
 * <p><b>构建时机</b>：页面打开、尺寸变化或 {@link BlockSettingsPanel#revision} 变化时重建控件树，{@link BlockSettingsPanel#build}
 * 会被反复调用；回调闭包应捕获附属自己的状态对象而不是一次性局部值。</p>
 *
 * <p>The control set available inside the sidebar's Block settings pages (the client-side
 * face of this mod's public API). The engine draws, scrolls, focuses, drags and routes
 * keys; the addon only declares rows and receives value callbacks. Values belong to the
 * addon: these are <b>client UI</b> — values are never persisted or synced here, and the
 * callback is where the addon writes its config, sends its own packet, or affects local
 * visuals only. Server-authoritative parameters go through the addon's own protocol in
 * the callback. The page rebuilds the control tree on open, resize or a revision change,
 * so build may run repeatedly — closures should capture the addon's state object, not a
 * one-shot local value.</p>
 */
public interface BlockSettingsUi {

    /** 滑块行（值域 [min,max]，刻度 = step）。/ a slider row (range [min,max], step = step).
     *  @param label 行标签 / the row label
     *  @param min 最小值 / the minimum
     *  @param max 最大值 / the maximum
     *  @param step 步长（&gt; 0）/ the step (&gt; 0)
     *  @param value 当前值 / the current value
     *  @param onChange 值变化回调 / the change callback */
    void slider(String label, float min, float max, float step, float value, DoubleConsumer onChange);

    /** 开关行（整行按钮，开/关文字表明状态）。/ a toggle row (a full-row button; the label
     *  shows on/off).
     *  @param label 行标签 / the row label
     *  @param value 当前状态 / the current state
     *  @param onChange 状态变化回调 / the change callback */
    void toggle(String label, boolean value, Consumer<Boolean> onChange);

    /** 数值输入行（标签 + 输入框；非法输入不回调）。/ a number input row (label + field;
     *  malformed input never fires).
     *  @param label 行标签 / the row label
     *  @param value 当前值 / the current value
     *  @param onChange 值变化回调 / the change callback */
    void number(String label, float value, DoubleConsumer onChange);

    /** 文本输入行（标签 + 输入框）。/ a text input row (label + field).
     *  @param label 行标签 / the row label
     *  @param value 当前文本 / the current text
     *  @param onChange 文本变化回调 / the change callback */
    void text(String label, String value, Consumer<String> onChange);

    /** 整行按钮。/ a full-row button.
     *  @param label 按钮文字 / the button label
     *  @param onClick 点击回调 / the click callback */
    void button(String label, Runnable onClick);

    /** 段间留白（8px）。/ a section gap (8px). */
    void separator();

    /**
     * 添加一行自绘控件。侧栏负责布局、视口裁剪、滚动和鼠标事件分发。控件收到按下事件后，
     * 拖动和释放仍交给它。滚轮由页面处理，只有输入框接收键盘输入。
     * 未实现此扩展的界面会跳过该行。
     *
     * <p>Adds a custom widget row. The sidebar handles layout, viewport clipping, scrolling
     * and mouse events. A widget that accepts a press keeps the drag and release. The page
     * handles the wheel and routes keys only to text fields. Implementations without custom
     * row support skip this row.</p>
     *
     * @param height 控件高度（像素），非正值跳过该行 / widget height in pixels, skipped if nonpositive
     * @param factory 按布局尺寸创建控件的工厂 / factory for the allocated bounds
     */
    default void widget(int height, WidgetFactory factory) {}

    /** 自绘行控件工厂。/ Factory for a custom widget row. */
    @FunctionalInterface
    interface WidgetFactory {
        /**
         * 布局可能多次调用工厂来预留滚动条宽度。每次创建新控件，持久状态放在控件外。
         * 滚动会移动现有控件，绘制与命中时请读取控件的当前坐标。
         *
         * <p>Layout may call the factory multiple times to reserve scrollbar space. Return
         * a fresh widget and keep persistent state outside it. Use the widget's current
         * coordinates for rendering and hit testing because scrolling moves the widget.</p>
         *
         * @param x 左边缘的屏幕坐标 / left edge in screen coordinates
         * @param y 上边缘的初始屏幕坐标 / initial top edge in screen coordinates
         * @param width 可用行宽 / available row width
         * @param height 声明的控件高度 / requested widget height
         * @return 新控件 / a new widget
         */
        AbstractWidget create(int x, int y, int width, int height);
    }
}
