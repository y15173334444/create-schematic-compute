package io.github.y15173334444.create_schematic_compute.client.editor;

import org.lwjgl.glfw.GLFW;

/**
 * 导航渲染、鼠标和键盘共享的规则：侧栏宽度、页签行与返回按钮的几何、命中、键盘光标。纯函数。
 * Shared rules for navigation rendering, the pointer and the keyboard: sidebar width, the tab rows
 * and the Back button, hit-testing, the keyboard cursor. Pure functions.
 *
 * <p>返回按钮固定在侧栏底部，不再是第 6 个列表行；页签行只排 {@link #TAB_COUNT} 个页签。
 * The Back button is docked at the sidebar bottom instead of being a sixth list row; the rows hold
 * only the {@link #TAB_COUNT} tabs.</p>
 */
final class EditorSettingsNavigation {
    static final int TAB_COUNT = 5;
    /** 页签行左右内缩与行间缝 / tab-row inset and the gap between rows. */
    static final int ROW_INSET = 7;
    static final int ROW_GAP = 4;
    /** 返回按钮：常规高度、紧凑高度、与页签行的间隔、距底边。
     *  Back button: normal height, compact height, the gap below the rows, the bottom margin. */
    static final int BACK_H = 20, BACK_H_COMPACT = 16, BACK_GAP = 6, MARGIN_BOTTOM = 8;
    /** 侧栏窄于此值时页签只留图标（放不下图标加名称）。
     *  Below this sidebar width the tabs show icons only (no room for icon plus name). */
    static final int ICON_ONLY_BELOW = 96;

    private static final int COMPACT_HEIGHT = 120, BACK_COMPACT_HEIGHT = 150;

    private EditorSettingsNavigation() {}

    static int sidebarWidth(int width) { return Math.min(144, Math.max(76, width / 4)); }

    /** 页签是否只显示图标。 / Whether the tabs show icons only. */
    static boolean iconOnly(int width) { return sidebarWidth(width) < ICON_ONLY_BELOW; }

    static int firstRow(int height) { return height < COMPACT_HEIGHT ? 32 : 43; }

    static int backHeight(int height) { return height < BACK_COMPACT_HEIGHT ? BACK_H_COMPACT : BACK_H; }

    /** 返回按钮顶边。 / The Back button's top edge. */
    static int backY(int height) { return height - MARGIN_BOTTOM - backHeight(height); }

    static int rowStep(int height) {
        int room = backY(height) - BACK_GAP - firstRow(height);
        return Math.min(29, Math.max(8, room / TAB_COUNT));
    }

    static int rowY(int height, int index) { return firstRow(height) + index * rowStep(height); }

    /** 命中：0..TAB_COUNT-1 = 页签，TAB_COUNT = 返回按钮，-1 = 空。shift = 导航已左滑出去的像素。
     *  Hit test: 0..TAB_COUNT-1 = a tab, TAB_COUNT = the Back button, -1 = nothing. shift = how far
     *  the navigation has slid out to the left, in pixels. */
    static int hit(int width, int height, int shift, double x, double y) {
        if (x < 0 || x < ROW_INSET - shift || x >= sidebarWidth(width) - ROW_INSET - shift
            || y < firstRow(height) || y >= height) return -1;
        // 返回按钮只命中按钮本身，下方的底边距不算。 / The Back button hits only its own box; the bottom margin below it does not count.
        if (y >= backY(height) && y < backY(height) + backHeight(height)) return TAB_COUNT;
        int index = (int) ((y - firstRow(height)) / rowStep(height));
        return index < TAB_COUNT && y < rowY(height, index) + rowStep(height) - ROW_GAP ? index : -1;
    }

    /** 键盘光标移动：未聚焦时向下落在首页、向上落在末页，聚焦后循环。
     *  Move the keyboard cursor: from "none" down lands on the first tab and up on the last; then it wraps. */
    static int moveCursor(int cursor, int direction) {
        if (cursor < 0 || cursor >= TAB_COUNT) return direction > 0 ? 0 : TAB_COUNT - 1;
        return Math.floorMod(cursor + direction, TAB_COUNT);
    }

    /** Ctrl+数字直达：数字键码（1 起）对应的页签下标，超出页签数则 -1。
     *  Ctrl+digit jump: the tab index for a digit key code (starting at 1), -1 beyond the tabs. */
    static int digitTab(int key) {
        return key >= GLFW.GLFW_KEY_1 && key < GLFW.GLFW_KEY_1 + TAB_COUNT ? key - GLFW.GLFW_KEY_1 : -1;
    }

    static int cycle(int current, int direction) { return Math.floorMod(current + direction, TAB_COUNT); }
}
