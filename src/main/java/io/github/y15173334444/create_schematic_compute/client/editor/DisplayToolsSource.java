package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.MonitorScreenGeometry;
import io.github.y15173334444.create_schematic_compute.graph.ScopedNode;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 全息显示器侧栏页的数据缝：页只持有本地草稿，读取与提交都经宿主，自己不碰方块实体、不发
 * 网络包；预览用的方块状态也由宿主给。图层列表的绘制与拖拽状态归显示编辑器，页经本缝把
 * 矩形和事件交过去。与 {@link RadarSettingsSource} 同构。
 * <p>The holographic monitor's sidebar pages' data seam: the pages keep local drafts only and
 * read and submit through the host — they never touch the block entity or ship packets
 * themselves; the preview's block state also comes from the host. The layer list's drawing
 * and drag state belong to the display editor, and the page hands over its rect and events
 * through this seam. Same shape as {@link RadarSettingsSource}.</p>
 */
public interface DisplayToolsSource {

    // ── 模式 / mode ──

    /** 是否处于显示布局模式 / whether display-layout mode is active.
     *  @return 是否显示模式 / active or not */
    boolean displayModeActive();

    /** 进入显示布局模式（「方块」页随即换装成工具段）。 / Enters display-layout mode (the
     *  Block page turns into the tools section). */
    void enterDisplayMode();

    /** 退出显示布局模式：清空选中并关掉当前板块。调用方 {@code GraphSidebar.exitDisplayMode()}
     *  随即落回「方块」页，侧栏并不收起。 / Leaves display-layout mode: clears the selection and
     *  closes the open section. The caller {@code GraphSidebar.exitDisplayMode()} then lands
     *  back on the Block page; the sidebar stays open. */
    void leaveDisplayMode();

    // ── 屏幕设置 / screen settings ──

    /** 当前的整组屏幕几何 / the monitor's current screen geometry.
     *  @return 屏幕几何 / the geometry */
    MonitorScreenGeometry screenGeometry();

    /** 整组应用屏幕几何（宿主发设置包）/ applies a whole screen geometry (the host ships the settings packet).
     *  @param geometry 要应用的几何 / the geometry to apply */
    void applyScreenGeometry(MonitorScreenGeometry geometry);

    /** 是否 HUD 模式 / whether HUD mode is on.
     *  @return 是否 HUD / HUD or not */
    boolean hudMode();

    /** 切换 HUD 模式并立即发包（「方块」页的直控行）/ toggles HUD mode and ships at once
     *  (the Block page's direct-toggle row). */
    void toggleHudMode();

    /**
     * 2D 显示画布的宽/长预览覆写，由设置页的草稿驱动；负值 = 撤销覆写、回到方块实体的值。
     * <p>Width/length preview override for the 2D display canvas, driven by the settings
     * page's draft; a negative value clears the override and returns to the block entity's.</p>
     * @param width 草稿宽（负 = 撤销）/ draft width (negative clears)
     * @param length 草稿长（负 = 撤销）/ draft length (negative clears)
     */
    void previewScreenSize(float width, float length);

    /** 预览用的方块状态（方块不在时为空）/ the preview's block state (null when the block is absent).
     *  @return 方块状态 / the block state */
    BlockState previewState();

    // ── 图层与选中 / layers and selection ──

    /** 图里的显示元素个数（文字 / 数据 / 图像 / 图像序列）/ how many display elements the
     *  graph holds (text / data / image / image sequence).
     *  @return 元素个数 / element count */
    int layerCount();

    /** 在给定矩形内画图层列表（含滚动条、拖拽幽灵行与落点线）。
     *  <p>Draws the layer list inside the rect (scrollbar, dragged ghost row and drop line included).</p>
     * @param g 画布 / the canvas
     * @param x 矩形左缘 / rect left
     * @param y 矩形上缘 / rect top
     * @param width 矩形宽 / rect width
     * @param height 矩形高 / rect height
     * @param mx 鼠标 x / mouse x
     * @param my 鼠标 y / mouse y */
    void renderLayers(GuiGraphics g, int x, int y, int width, int height, double mx, double my);

    /** 图层列表内的点击：滚动条拇指优先，其次行（选中并发起拖拽）。
     *  <p>A click inside the layer list: the scrollbar thumb first, then a row (select and
     *  start a possible drag).</p>
     * @param mx 鼠标 x / mouse x
     * @param my 鼠标 y / mouse y
     * @param button 按键 / button
     * @return 是否消费 / consumed or not */
    boolean layersClick(double mx, double my, int button);

    /** 图层列表内的拖动推进：滚动条拖动，或拖拽排序（按下超阈值升格、更新落点、自动滚动）。
     *  <p>Drag progress inside the layer list: the scrollbar, or reorder dragging (press
     *  promotes past a threshold, drop index updates, auto-scroll).</p>
     * @param my 鼠标 y / mouse y
     * @return 是否有拖动在消费本次移动 / whether a drag owns this move */
    boolean layersDrag(double my);

    /** 图层列表内的拖动收尾（滚动条拖动结束，或排序落到落点）。
     *  <p>Drag end inside the layer list (scrollbar drag over, or the reorder lands).</p>
     * @return 是否消费 / consumed or not */
    boolean layersRelease();

    /** 图层列表内滚轮：逐行滚动。 / Wheel over the layer list scrolls it row by row.
     *  @param dy 滚动量（正 = 向上）/ scroll amount (positive = up) */
    void layersScroll(double dy);

    /** Esc 取消进行中的图层排序。返回 true = 有拖拽被取消。 / Esc cancels an in-progress layer
     *  reorder. True when a drag was cancelled.
     *  @return 是否有拖拽被取消 / whether a drag was cancelled */
    boolean cancelLayerDrag();

    /** 保留原组件引用，提交草稿时可跟随临时 ID 回执。 / Keep the original target through ID remaps. */
    ScopedNode selectedLayer();

    /** 选中元素的所属封装，主图为 -1。 / Selected layer's owner, -1 for the root. */
    int selectedLayerOwner();

    /** 元素是否被队友占用（软锁）。 / Whether a teammate holds the element (soft lock).
     *  @param owner 所属封装 / owning encapsulation
     *  @param nodeId 节点 id / node id
     *  @return 是否被占用 / locked or not */
    boolean layerLocked(int owner, int nodeId);

    /** 元素的显示缩放；节点不在时为 1。 / The element's display scale; 1 when the node is gone.
     *  @param owner 所属封装 / owning encapsulation
     *  @param nodeId 节点 id / node id
     *  @return 缩放 / scale */
    float layerScale(int owner, int nodeId);

    /** 元素的显示旋转（度）；节点不在时为 0。 / The element's display rotation in degrees; 0
     *  when the node is gone.
     *  @param owner 所属封装 / owning encapsulation
     *  @param nodeId 节点 id / node id
     *  @return 旋转 / rotation */
    float layerRotation(int owner, int nodeId);

    /**
     * 改元素的缩放/旋转：null = 不改该字段。{@code ship} 为 false 时只改本地值（拖动滑块期间的
     * 实时预览），为 true 时同时发布局 op。
     * <p>Sets an element's scale/rotation; null leaves that field alone. With {@code ship}
     * false only the local value changes (live preview while a slider moves); true also ships
     * the layout op.</p>
     * @param target 原图层 / original layer
     * @param scale 新缩放或 null / new scale or null
     * @param rotation 新旋转或 null / new rotation or null
     * @param ship 是否发包 / whether to ship
     */
    void setLayerScaleRotation(ScopedNode target, Float scale, Float rotation, boolean ship);
}
