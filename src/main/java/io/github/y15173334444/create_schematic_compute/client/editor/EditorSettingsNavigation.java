package io.github.y15173334444.create_schematic_compute.client.editor;

/** 导航渲染、鼠标和快捷键共享的规则。 / Shared rules for rendering, pointer and shortcuts. */
final class EditorSettingsNavigation {
    static final int TAB_COUNT = 5;
    static final int ROW_INSET = 7;
    static final int ROW_GAP = 4;

    private EditorSettingsNavigation() {}

    static int sidebarWidth(int width) { return Math.min(144, Math.max(76, width / 4)); }
    static int firstRow(int height) { return height < 120 ? 32 : 43; }
    static int rowStep(int height) { return Math.min(29, Math.max(12, (height - firstRow(height) - 5) / (TAB_COUNT + 1))); }
    static int rowY(int height, int index) { return firstRow(height) + index * rowStep(height); }

    static int hit(int width, int height, int shift, double x, double y) {
        if (x < 0 || x < ROW_INSET - shift || x >= sidebarWidth(width) - ROW_INSET - shift
            || y < firstRow(height) || y >= height) return -1;
        int index = (int) ((y - firstRow(height)) / rowStep(height));
        return index <= TAB_COUNT && y < rowY(height, index) + rowStep(height) - ROW_GAP ? index : -1;
    }

    static int cycle(int current, int direction) { return Math.floorMod(current + direction, TAB_COUNT); }
}
