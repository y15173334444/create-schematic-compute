package io.github.y15173334444.create_schematic_compute.client.editor;

/**
 * 显示布局画布的让位几何（纯函数，无头可测）：显示画布在「浮窗左缘以内」的剩余区域里取能放下的
 * 最大屏幕比例矩形并居中。可用区四周各留边距，顶部另让出一段给仍占着位置的 chrome。
 * <p>The display-layout canvas's yielding geometry (pure, headless-testable): inside the room
 * left of the open flyout, the canvas takes the largest rectangle of the screen's aspect and
 * centres it. Every side keeps a margin, and the top additionally yields a strip to whatever
 * chrome still occupies it.</p>
 */
final class DisplayLayoutGeometry {

    private DisplayLayoutGeometry() {}

    /** 宽长比非法时的回落值 / fallback aspect when the given one is unusable. */
    private static final float FALLBACK_ASPECT = 16f / 9f;

    /**
     * @param screenWidth 屏宽 / screen width
     * @param screenHeight 屏高 / screen height
     * @param rightEdge 可用区右缘（浮窗左缘；无浮窗时 = 图标条左缘）/ the usable right edge (the
     *                   flyout's left edge; the rail's left edge when no flyout is open)
     * @param topInset 顶部让出的高度 / height reserved at the top
     * @param aspect 屏幕宽长比 / the screen's width-to-length aspect
     * @param margin 四周边距 / margin on every side
     * @return {@code {x, y, w, h}}；可用区放不下时宽高为 0 / {@code {x, y, w, h}}; zero size
     *         when the usable area cannot hold anything
     */
    static int[] area(int screenWidth, int screenHeight, int rightEdge, int topInset, float aspect, int margin) {
        int limit = Math.max(0, Math.min(screenWidth, rightEdge));
        int availW = limit - 2 * margin;
        int availH = screenHeight - topInset - 2 * margin;
        float a = Float.isFinite(aspect) && aspect > 0.001f ? aspect : FALLBACK_ASPECT;
        int w, h;
        if (availW <= 0 || availH <= 0) {
            w = 0;
            h = 0;
        } else if (availW / a <= availH) {
            w = availW;
            h = (int) (availW / a);
        } else {
            h = availH;
            w = (int) (availH * a);
        }
        int x = (limit - w) / 2;
        int y = topInset + Math.max(0, (screenHeight - topInset - h) / 2);
        return new int[]{x, y, w, h};
    }
}
