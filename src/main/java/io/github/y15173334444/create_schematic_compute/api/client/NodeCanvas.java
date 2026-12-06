package io.github.y15173334444.create_schematic_compute.api.client;

/**
 * 体部带绘制用的窄画布（本模组公开 API 的客户端组成部分）。坐标 = 节点局部像素
 * （原点在体部带左上角），已按当前缩放换算；颜色为 ARGB。只提供绘制原语——
 * <b>不</b>暴露 {@code GuiGraphics}/RenderSystem/批次/姿态/裁剪状态（那些由本模组持有，
 * 第三方代码不能改写渲染管线状态）。
 *
 * <p>需要更强表达时按真实需求逐条扩原语（例如 {@code sprite}），不在 v1 一次开大。</p>
 *
 * <p>The narrow canvas for body-band painting (the client-side face of this mod's public
 * API). Coordinates are node-local pixels (origin at the band's top-left), already scaled
 * by the current zoom; colours are ARGB. Drawing primitives only — no GuiGraphics /
 * RenderSystem / batch / pose / clip state is exposed (this mod owns those; third-party
 * code cannot rewrite render-pipeline state). Stronger expression grows primitive by
 * primitive on real demand (e.g. sprite); v1 stays narrow.</p>
 */
public interface NodeCanvas {

    /** 填充矩形（半开区间 [x0,x1)×[y0,y1)）。/ fill a rectangle (half-open [x0,x1)×[y0,y1)).
     *  @param x0 左缘局部 x / left local x
     *  @param y0 上缘局部 y / top local y
     *  @param x1 右缘局部 x / right local x
     *  @param y1 下缘局部 y / bottom local y
     *  @param argb 颜色 / the ARGB colour */
    void fill(int x0, int y0, int x1, int y1, int argb);

    /** 描边矩形（1 局部像素）。/ outline a rectangle (1 local px).
     *  @param x0 左缘局部 x / left local x
     *  @param y0 上缘局部 y / top local y
     *  @param x1 右缘局部 x / right local x
     *  @param y1 下缘局部 y / bottom local y
     *  @param argb 颜色 / the ARGB colour */
    void outline(int x0, int y0, int x1, int y1, int argb);

    /** 直线（1 局部像素，含端点）。/ a line (1 local px, endpoints included).
     *  @param x0 起点 x / start x
     *  @param y0 起点 y / start y
     *  @param x1 终点 x / end x
     *  @param y1 终点 y / end y
     *  @param argb 颜色 / the ARGB colour */
    void line(int x0, int y0, int x1, int y1, int argb);

    /** 文本（默认字体，局部坐标 = 左上角；不自动换行）。/ text (default font, local coords = top-left; no wrapping).
     *  @param text 文本 / the text
     *  @param x 左缘局部 x / left local x
     *  @param y 上缘局部 y / top local y
     *  @param argb 颜色 / the ARGB colour */
    void text(String text, int x, int y, int argb);
}
