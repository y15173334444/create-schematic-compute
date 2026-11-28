package io.github.y15173334444.create_schematic_compute.client.editor;

/** 监视器的尺寸规则，独立于游戏渲染。 / Monitor sizing rules independent of game rendering. */
final class PerfMonitorLayout {
    static final int BODY_TOP = 47;
    static final int BUTTON_HEIGHT = 20;
    private static final int BOTTOM_PAD = 6;
    private static final int GAP = 4;

    private PerfMonitorLayout() {}

    static int width(int available) {
        return Math.min(280, Math.max(0, available) * 3 / 5);
    }

    /** 状态行按实际数量留空间；极矮窗口先保留操作按钮。
     *  Reserve only the status rows in use; in very short windows prioritize the action buttons. */
    record Vertical(int height, int statusRows) {
        int buttonY() { return height - BOTTOM_PAD - BUTTON_HEIGHT; }
        boolean actionsFit() { return buttonY() >= BODY_TOP; }
        int statusY() { return buttonY() - GAP - statusRows * 10; }
        int bodyBottom() {
            if (!actionsFit()) return Math.max(BODY_TOP, height - BOTTOM_PAD);
            return Math.max(BODY_TOP, statusY() - (statusRows == 0 ? 0 : GAP));
        }
        int maxScroll(int contentHeight) {
            return Math.max(0, contentHeight - (bodyBottom() - BODY_TOP));
        }
    }
}
