package io.github.y15173334444.create_schematic_compute.client.renderer;

import org.joml.Vector3f;

/**
 * AR 图面板的视口换算（纯数学，无 MC 依赖，可无头测试）。
 * Viewport math for the AR graph panel (pure, no MC types; headless-testable).
 *
 * <p><b>坐标口径（批 2 定案）</b>：AR 边界只保留两样物理量——离屏 FBO / 复制纹理 / 面板纵横比
 * = 窗口物理像素；边界以内（编辑正交投影、逻辑画布、scissor、UV 换算、输入）<b>统一为 GUI
 * 逻辑尺寸</b>，与原版 GUI 正交投影及 {@code GuiGraphics.applyScissor} 的预期一致。两种尺寸混用时，
 * 缩放锚点会按两中心之差漂移（854×480、scale 2、缩放 1.25 倍实测漂移 53 px 量级）。</p>
 * <p><b>Coordinate rule (batch 2)</b>: the AR boundary keeps only the physical quantities —
 * the offscreen FBO / copy texture / panel aspect in window pixels; everything inside the
 * boundary (the editor ortho projection, the logical canvas, scissor, UV conversion, input)
 * is <b>unified on the GUI logical size</b>, matching the vanilla GUI ortho projection and what
 * {@code GuiGraphics.applyScissor} expects. Mixing the two sizes drifts the zoom anchor by the
 * distance between the two centres (≈53 px measured at 854×480, scale 2, zoom ×1.25).</p>
 *
 * <p><b>逻辑尺寸的两种取整（奇数窗口）</b>：1.21.1 的 {@code Window.getGuiScaledWidth/Height}
 * 向上取整（{@code ceil(像素 / scale)}），鼠标事件坐标与 {@code Screen.width/height}（即控件
 * 布局）都在这套整数里——所以指针射线的 NDC 分母与整数布局必须同用
 * {@link #layoutSize}；FBO 正交投影与 UV 乘画布则用未取整的 {@link #logicalSize}（原版
 * {@code GameRenderer} 同式）。1441×813 @ scale 3：未取整 480.33×271、向上取整 481×271，
 * 向下取整的 480 会让最右一列事件落到画布外。</p>
 * <p><b>Two roundings of the logical size (odd windows)</b>: 1.21.1's
 * {@code Window.getGuiScaledWidth/Height} rounds <b>up</b> ({@code ceil(pixels / scale)});
 * mouse-event coordinates and {@code Screen.width/height} (hence widget layout) both live in
 * that integer space — so the pointer ray's NDC denominators and the integer layout must share
 * {@link #layoutSize}, while the FBO ortho projection and the UV × canvas product use the
 * unrounded {@link #logicalSize} (the vanilla {@code GameRenderer} expression). 1441×813 at
 * scale 3: unrounded 480.33 × 271, rounded up 481 × 271; truncating to 480 pushes the last
 * event column off the canvas.</p>
 */
public final class ArPanelViewMath {

    private ArPanelViewMath() {}

    /**
     * 未取整逻辑画布 = 窗口物理像素 ÷ GUI scale（正交投影与 UV 乘法用；与 {@code GameRenderer} 的
     * GUI 正交投影同式）。
     * Unrounded logical canvas = window pixels ÷ GUI scale (for the ortho projection and the UV
     * product; the {@code GameRenderer} GUI ortho expression).
     *
     * @return [宽, 高] / [width, height]
     */
    public static double[] logicalSize(int physW, int physH, double guiScale) {
        return new double[] {physW / guiScale, physH / guiScale};
    }

    /**
     * 整数逻辑尺寸 = {@code ceil(像素 / scale)}，与 1.21.1 {@code Window.getGuiScaledWidth/Height}
     * 同式：鼠标事件坐标与 {@code Screen.width/height}（控件布局）都在这套整数里。
     * Integer logical size = {@code ceil(pixels / scale)}, the 1.21.1
     * {@code Window.getGuiScaledWidth/Height} expression: mouse-event coordinates and
     * {@code Screen.width/height} (widget layout) both live in it.
     *
     * @return [宽, 高] / [width, height]
     */
    public static int[] layoutSize(int physW, int physH, double guiScale) {
        return new int[] {(int) Math.ceil(physW / guiScale), (int) Math.ceil(physH / guiScale)};
    }

    /**
     * 指针事件坐标 → 相机射线：dir = look + right·(ndcX·tan(fov/2)·aspect) + up·(ndcY·tan(fov/2))，
     * right = −left。NDC 分母取整数逻辑尺寸（事件坐标同源），射线纵横比取窗口物理宽高——与
     * {@code GameRenderer} 的世界投影同构。
     * Pointer event coordinates → camera ray: dir = look + right·(ndcX·tan(fov/2)·aspect) +
     * up·(ndcY·tan(fov/2)), right = −left. The NDC denominators are the integer logical size
     * (the event space), the ray aspect the window's physical size — isomorphic to the
     * {@code GameRenderer} world projection.
     *
     * @param eventW,eventH 整数逻辑尺寸（鼠标事件空间）/ integer logical size (the event space)
     * @param physW,physH   窗口物理宽高（射线纵横比）/ window physical size (the ray aspect)
     * @param look 单位视线 / unit look vector
     * @param up   单位上向量 / unit up vector
     * @param left 单位左向量 / unit left vector
     * @return 单位方向；尺寸非正时 null / unit direction; null for a non-positive size
     */
    public static Vector3f pointerRay(double mx, double my, double eventW, double eventH,
                                      double physW, double physH, double fovDeg,
                                      Vector3f look, Vector3f up, Vector3f left) {
        if (eventW <= 0 || eventH <= 0 || physW <= 0 || physH <= 0) return null;
        double ndcX = mx / eventW * 2.0 - 1.0;
        double ndcY = 1.0 - my / eventH * 2.0;
        double tanHalf = Math.tan(Math.toRadians(fovDeg) / 2.0);
        double aspect = physW / physH;
        Vector3f dir = new Vector3f(look);
        dir.add(new Vector3f(left).mul((float) (-ndcX * tanHalf * aspect)));
        dir.add(new Vector3f(up).mul((float) (ndcY * tanHalf)));
        if (dir.lengthSquared() < 1e-12f) return null;
        return dir.normalize();
    }

    /**
     * 原版 {@code GuiGraphics.applyScissor} 的物理像素换算（照抄其公式，钉住「与原版 scissor
     * 预期一致」）：左/宽/高乘 GUI scale，底边按窗口物理高翻轴。
     * The physical-pixel mapping of vanilla {@code GuiGraphics.applyScissor} (its formula
     * verbatim, pinning "consistent with vanilla scissor expectations"): left / width / height
     * scale by the GUI scale; the bottom edge flips on the window's physical height.
     *
     * @param x,y,w,h 逻辑裁剪框 / logical scissor rect
     * @return [x, yFromBottom, w, h]（FBO 物理像素，GL 原点在左下） / the FBO-pixel scissor box
     */
    public static int[] scissorRect(int x, int y, int w, int h, double guiScale, int physH) {
        int sx = (int) (x * guiScale);
        int sy = (int) ((double) physH - (double) (y + h) * guiScale);
        return new int[] {sx, sy, Math.max(0, (int) (w * guiScale)), Math.max(0, (int) (h * guiScale))};
    }

    /** 面板边框半宽（方块）：边框、头栏带矩形与命中判定的单一来源。
     *  Panel border half-thickness (blocks): the single source for the border, the header-band
     *  rectangle and the hit test. */
    public static final float BORDER = 0.015f;

    /** 头栏带高度（方块）：内容 quad 正上方的一条带，面板的拖动抓取把。
     *  Header band height in blocks: the band directly above the content quad — the panel's
     *  drag handle. */
    public static final float HEADER_HEIGHT = 0.14f;

    /**
     * 头栏带矩形（面板局部坐标 [x0, y0, x1, y1]，中心为原点）：内容 quad 正上方、**含边框**的
     * 一条带——绘制与命中共用这一个矩形。
     * The header-band rectangle (panel-local {@code [x0, y0, x1, y1]}, centred at the origin):
     * the band directly above the content quad, <b>border included</b> — drawing and hit-testing
     * share this one rectangle.
     */
    public static float[] headerRect(float halfW, float halfH) {
        return new float[] {-halfW - BORDER, halfH + BORDER, halfW + BORDER,
            halfH + BORDER + HEADER_HEIGHT};
    }

    /** 头栏右端「收回」的左边界，绘制和点选共用。 / Shared left edge of the header's Dismiss button. */
    public static float dismissLeft(float halfW) {
        return halfW + BORDER - 0.38f;
    }

    /** 面板局部坐标是否落在内容 quad 内 / whether a panel-local point lies on the content quad. */
    public static boolean onContent(float lx, float ly, float halfW, float halfH) {
        return Math.abs(lx) <= halfW && Math.abs(ly) <= halfH;
    }

    /** 面板局部坐标是否落在头栏带内（见 {@link #headerRect}；带的上沿外、内容边上的边框不算）。
     *  Whether a panel-local point lies on the header band (see {@link #headerRect}; above the
     *  band's top edge or on the border beside the content does not count). */
    public static boolean onHeader(float lx, float ly, float halfW, float halfH) {
        float[] r = headerRect(halfW, halfH);
        return lx >= r[0] && lx <= r[2] && ly > r[1] && ly <= r[3];
    }

    /** 面板局部坐标 → UV（v=0 在上，与 {@link ArPanelBasis#rayUv} 同式）。
     *  Panel-local → UV (v=0 at the top, the same mapping as {@link ArPanelBasis#rayUv}). */
    public static double[] uvFromLocal(float lx, float ly, float halfW, float halfH) {
        return new double[] {(lx / halfW + 1f) * 0.5f, 0.5f - ly / (2f * halfH)};
    }

    /** UV × 未取整逻辑画布 → 编辑器画布坐标 / UV × unrounded logical canvas → editor canvas coords. */
    public static double[] canvasFromUv(double u, double v, double viewW, double viewH) {
        return new double[] {u * viewW, v * viewH};
    }

    /**
     * 拖动增量 = 投影后相邻两次画布坐标之差。窗口像素增量 × 「画布/窗口」比值是仿射近似，
     * 在透视投影下不成立（面板上不同位置的像素当量不同），会让拖拽锚点漂移。
     * Drag delta = the difference of two consecutive projected canvas positions. A window
     * delta × "canvas/window" ratio is an affine approximation that fails under perspective
     * (a pixel is worth a different canvas distance at each point of the panel) and drifts
     * the drag anchor.
     */
    public static double[] projectedDelta(double prevCx, double prevCy, double cx, double cy) {
        return new double[] {cx - prevCx, cy - prevCy};
    }

    /** 「指针不在面板上」的哨兵画布坐标 / the "pointer off-panel" sentinel canvas coordinate. */
    public static final double OFF_PANEL = -1000;

    /**
     * 出界松手的转发坐标：命中内容 → 命中点；出界但曾在面板上按过 → 最后一个在面板上的画布点
     * （哨兵不进编辑器的拖拽收尾）；从未按在面板上 → 哨兵（编辑器不可能有进行中的拖拽）。
     * The release position to forward: a content hit → the hit point; off-panel but once
     * pressed on the panel → the last on-panel canvas point (the sentinel never enters the
     * editor's drag finishers); never pressed on the panel → the sentinel (the editor can have
     * no drag in flight).
     */
    public static double[] releasePoint(boolean hasLastCanvas, double lastCx, double lastCy,
                                        boolean hitOnContent, double hitCx, double hitCy) {
        if (hitOnContent) return new double[] {hitCx, hitCy};
        if (hasLastCanvas) return new double[] {lastCx, lastCy};
        return new double[] {OFF_PANEL, OFF_PANEL};
    }
}
