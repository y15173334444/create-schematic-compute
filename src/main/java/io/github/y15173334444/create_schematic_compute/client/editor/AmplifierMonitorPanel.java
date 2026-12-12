package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.EditorTheme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;

/**
 * 侧栏「监听音频」页：第一行「自动（图最上方）」，其后每个 MUSIC 节点一行（曲名，空则
 * 「未命名曲目」），生效行高亮（悬空编号回落时高亮「自动」）。点行即时生效（随点随发，
 * 无草稿）；行数超出可视高度时出滚动条（thumb 拖动、轨道空白 ±3 行翻页），滚轮滚动列表。
 * <p>The sidebar's Monitor Audio page: the first row is Auto (graph topmost), then one row per
 * MUSIC node (its song name, or "Untitled song"). The effective row is highlighted (a
 * dangling pin highlights Auto). Clicking a row applies at once (no draft). When the rows
 * exceed the visible height a scrollbar appears (thumb drag, ±3-row track paging) and the
 * wheel scrolls the list.</p>
 */
final class AmplifierMonitorPanel {

    private static final String PREFIX = "gui.create_schematic_compute.amplifier.";
    private static final int ROW_H = 18;
    private static final int SB_W = 6;
    private static final int SB_INSET = 2;
    private static final int TRACK_PAGE = 3;

    private final AmplifierMonitorSource source;

    private int x, y, w, h, scroll;
    private boolean sbDrag;
    private double sbStartY;
    private int sbStartOff;

    AmplifierMonitorPanel(AmplifierMonitorSource source) {
        this.source = source;
    }

    private int rowCount() { return 1 + source.candidates().size(); }

    private int visibleRows() { return Math.max(1, h / ROW_H); }

    private int maxScroll() { return Math.max(0, rowCount() - visibleRows()); }

    private boolean hasBar() { return maxScroll() > 0; }

    private int rowRight() { return hasBar() ? x + w - SB_W - SB_INSET : x + w; }

    private int[] track() { return new int[]{x + w - SB_W - SB_INSET, y, SB_W, h}; }

    private int[] thumb() {
        int trackH = h;
        int thumbH = Math.max(16, (int) ((long) trackH * visibleRows() / Math.max(1, rowCount())));
        int maxOff = maxScroll();
        int thumbY = y;
        if (maxOff > 0) thumbY += (int) ((double) scroll / maxOff * (trackH - thumbH));
        return new int[]{thumbY, thumbH};
    }

    /** 「自动」行是否高亮：设置为自动（负数），或指定编号已悬空（生效目标不是它）。
     *  Whether the Auto row is the effective one: auto (negative) or a dangling pin. */
    private boolean autoActive() {
        int pinned = source.monitoredNode();
        return pinned < 0 || source.effectiveNodeId() != pinned;
    }

    void render(GuiGraphics g, Font font, int x, int y, int width, int height,
                double mx, double my) {
        this.x = x; this.y = y; this.w = width; this.h = height;
        scroll = Math.max(0, Math.min(scroll, maxScroll()));

        g.fill(x, y, x + w, y + h, EditorTheme.get().insetBg());
        var candidates = source.candidates();
        int rows = 1 + candidates.size();
        int vis = visibleRows();
        boolean bar = maxScroll() > 0;
        int right = rowRight();

        g.enableScissor(x, y, x + w, y + h);
        try {
            for (int vi = 0; vi < vis; vi++) {
                int idx = scroll + vi;
                if (idx >= rows) break;
                int ry = y + vi * ROW_H;
                boolean active = idx == 0 ? autoActive()
                    : !autoActive() && candidates.get(idx - 1).nodeId() == source.monitoredNode();
                boolean hover = mx >= x && mx <= right && my >= ry && my <= ry + ROW_H;
                if (active) g.fill(x + 1, ry, right, ry + ROW_H, NodeRenderer.ACC());
                else if (hover) g.fill(x + 1, ry, right, ry + ROW_H, NodeRenderer.HOV());
                g.renderOutline(x + 1, ry, right - x - 1, ROW_H, NodeRenderer.CSB());
                String label = idx == 0
                    ? I18n.get(PREFIX + "monitor_auto")
                    : candidates.get(idx - 1).label();
                g.drawString(font, font.plainSubstrByWidth(label, Math.max(0, right - x - 8)),
                    x + 5, ry + 5, active ? 0xFFFFFFFF : EditorTheme.get().text(), false);
            }
        } finally {
            g.disableScissor();
        }
        if (bar) {
            int[] t = track();
            int[] th = thumb();
            g.fill(t[0], y, t[0] + t[2], y + h, NodeRenderer.withAlpha(NodeRenderer.PBG(), 0x88));
            g.fill(t[0], th[0], t[0] + t[2], th[0] + th[1], NodeRenderer.CB());
        }
    }

    /** 点击：滚动条优先（thumb 拖动、轨道空白翻页），其余落在行上即选择。
     *  Click: the scrollbar first (thumb drag, ±3-row track paging); a row click picks. */
    void mouseClicked(double mx, double my, int btn) {
        if (btn != 0 || mx < x || mx > x + w || my < y || my > y + h) return;
        if (hasBar()) {
            int[] t = track();
            if (mx >= t[0] && mx <= t[0] + t[2]) {
                int[] th = thumb();
                if (my < th[0]) scroll = Math.max(0, scroll - TRACK_PAGE);
                else if (my > th[0] + th[1]) scroll = Math.min(maxScroll(), scroll + TRACK_PAGE);
                else {
                    sbDrag = true;
                    sbStartY = my;
                    sbStartOff = scroll;
                }
                return;
            }
        }
        int idx = (int) (my - y) / ROW_H + scroll;
        if (idx < 0 || idx >= rowCount()) return;
        if (idx == 0) source.pickAuto();
        else source.pick(source.candidates().get(idx - 1).nodeId());
    }

    /** 滚动条拖拽（位移按 (trackH − thumbH) 比例换算成行）。 / Thumb drag scaled into rows. */
    boolean mouseDragged(double my) {
        if (!sbDrag) return false;
        int trackH = h;
        int[] th = thumb();
        if (trackH > th[1]) {
            double delta = (my - sbStartY) / (trackH - th[1]);
            int target = sbStartOff + (int) Math.round(delta * maxScroll());
            scroll = Math.max(0, Math.min(target, maxScroll()));
        }
        return true;
    }

    /** 拖拽收尾；拖拽中返回 true 供调用方吞释放。 / Drag finish; true while a drag was live. */
    boolean mouseReleased() {
        boolean was = sbDrag;
        sbDrag = false;
        return was;
    }

    /** 滚轮滚动列表（行）。 / Wheel scrolls the list (rows). */
    void scrollWheel(double mx, double my, double sy) {
        if (mx < x || mx > x + w || my < y || my > y + h) return;
        scroll = Math.max(0, Math.min(scroll + (sy > 0 ? -1 : 1), maxScroll()));
    }
}
