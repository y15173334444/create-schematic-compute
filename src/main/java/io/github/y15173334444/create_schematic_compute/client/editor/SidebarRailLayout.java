package io.github.y15173334444.create_schematic_compute.client.editor;

/** 右侧图标条的一页布局，渲染与点击共用。/ One page of the right rail, shared by render and clicks. */
record SidebarRailLayout(int x, int width, int height, int expandHeight, int itemCount, int requestedPage) {
    private static final int EDGE = 2;
    static final int ITEM_HEIGHT = 24;
    private static final int PAGER_HEIGHT = 14;

    record Rect(int x, int y, int width, int height) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + width && my >= y && my < y + height;
        }
    }

    int expandRowHeight() {
        // 空间太小时用普通图标行代替竖排长标签，优先给功能行留空间。
        // In very short windows, use an icon row instead of the tall stacked label.
        int available = settings().y() - EDGE;
        return available - expandHeight < ITEM_HEIGHT + PAGER_HEIGHT
            ? Math.min(expandHeight, ITEM_HEIGHT) : expandHeight;
    }

    Rect expand() { return new Rect(x, EDGE, width, expandRowHeight()); }
    Rect settings() { return new Rect(x, height - EDGE - ITEM_HEIGHT, width, ITEM_HEIGHT); }

    private int itemTop() { return EDGE + expandRowHeight(); }
    private int itemSpace() { return settings().y() - itemTop(); }
    private boolean needsPager() { return itemSpace() < itemCount * ITEM_HEIGHT; }

    int pageSize() {
        int available = itemSpace() - (needsPager() ? PAGER_HEIGHT : 0);
        return Math.max(0, Math.min(itemCount, available / ITEM_HEIGHT));
    }

    int pageCount() {
        int size = pageSize();
        return size == 0 ? 1 : (itemCount + size - 1) / size;
    }

    int page() { return Math.clamp(requestedPage, 0, pageCount() - 1); }
    int firstItem() { return page() * pageSize(); }
    int endItem() { return Math.min(itemCount, firstItem() + pageSize()); }

    Rect item(int index) {
        return new Rect(x, itemTop() + (index - firstItem()) * ITEM_HEIGHT, width, ITEM_HEIGHT);
    }

    Rect pageButton(boolean next) {
        int half = width / 2;
        return new Rect(x + (next ? half : 0), settings().y() - PAGER_HEIGHT,
            next ? width - half : half, PAGER_HEIGHT);
    }

    boolean canTurn(boolean next) { return next ? page() + 1 < pageCount() : page() > 0; }
}
