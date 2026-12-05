package io.github.y15173334444.create_schematic_compute.client.editor;

/**
 * 分段开关（「界面 / 节点配色」这类互斥切换）的几何：等分、段间留缝；渲染与命中共用。
 * Geometry of the segmented switch (mutually exclusive choices such as "Interface / Node colors"):
 * equal shares with a gap between them; rendering and hit-testing share it.
 */
final class EditorSettingsSegments {

    /** 段高与段间缝（像素）/ segment height and gap in pixels. */
    static final int HEIGHT = 18, GAP = 4;

    private EditorSettingsSegments() {}

    /** 每段宽度（至少 1px）。 / Width of one segment (at least 1 px). */
    static int width(int bandW, int count) {
        return Math.max(1, (bandW - GAP * (count - 1)) / count);
    }

    /** 第 i 段的左缘。 / Left edge of segment i. */
    static int x(int bandX, int bandW, int count, int i) {
        return bandX + i * (width(bandW, count) + GAP);
    }

    /** 命中的段下标，-1 = 没点在段上（含点在缝里）。 / The segment under the pointer, -1 when
     *  none (including the gaps between segments). */
    static int hit(int bandX, int bandY, int bandW, int count, double mx, double my) {
        if (my < bandY || my >= bandY + HEIGHT) return -1;
        for (int i = 0; i < count; i++) {
            int x = x(bandX, bandW, count, i);
            if (mx >= x && mx < x + width(bandW, count)) return i;
        }
        return -1;
    }
}
