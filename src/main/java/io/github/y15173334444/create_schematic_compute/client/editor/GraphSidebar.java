package io.github.y15173334444.create_schematic_compute.client.editor;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.FormattedText;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 图编辑器右缘侧边栏：常驻图标条 + 板块面板（图 / 节点库）。
 * 图标条用**自制像素图标**（16×16 手绘位图 + 悬停提示，不用字形/符号）；最上方那行是
 * **图标条宽度开关**：收起态 22px 竖排「展开侧栏」，展开态向左延伸、每个图标右侧露出文字
 * （CJK 竖排，其他语言整行转 90°）；网格吸附、
 * 工具栏置底、封装导入导出是图标条上的直控（原「工具」板块解散）。书签与设置是单动作
 * 图标；性能监视器是只读浮窗（帧率/内存/图规模），终端面板是 CSC 控制台（服务端命令回执 +
 * 输入行，原 ` / ` 叠加层整体搬入）。设计与拍板见 docs/graph-editor-sidebar-plan.md。
 * The graph editor's right-edge sidebar: a permanent icon rail plus a section panel
 * (graph / node library). The rail uses **self-drawn pixel icons** (hand-authored
 * 16×16 bitmaps with hover tips; no glyphs or symbols); the top row is the rail's
 * **width toggle**: collapsed it is a 22px stacked "展开侧栏", expanded it widens
 * leftwards so every label shows beside its icon (CJK stacks per character, other
 * locales rotate the line 90°); grid snap, bottom toolbar and encap IO are direct rail
 * toggles (the old "Tools" section is dissolved). Bookmarks and settings are
 * one-shot icons. See docs/graph-editor-sidebar-plan.md.
 *
 * <p>图标条与面板矩形在本类单源计算，渲染与命中同用（命中几何漂移教训）。
 * The rail and panel rects are computed in one place here and shared by both render
 * and hit-testing (the wire-hit geometry-drift lesson).</p>
 */
final class GraphSidebar {

    /** 图标条宽（贴右缘）/ rail width (flush to the right edge) */
    static final int RAIL_W = 22;
    /** 板块面板宽 / section panel width */
    private static final int PANEL_W = 200;
    /** 终端面板宽（输出行要宽度 / the console wants width） */
    private static final int TERM_W = 300;
    /** 图标条项目高 / rail item height */
    private static final int ITEM_H = 24;

    /** 板块：NONE=面板收起（图标条仍在）。书签/设置/直控不入板块枚举。
     *  Sections: NONE = panel collapsed (the rail stays). Bookmarks/settings/toggles
     *  are not sections. */
    enum Section { NONE, GRAPH, NODES, FILES, MONITOR, TERMINAL }

    /** 图标条项目（自上而下；设置沉底）。
     *  Rail items (top to bottom; settings docked at the bottom). */
    private enum RailItem { EXPAND, NODES, GRAPH, BOOKMARKS, SNAP, TBAR, ENCAP, MONITOR, TERMINAL, SETTINGS }

    private final GraphEditor ed;
    private Section open = Section.NONE;
    /** 上一帧是否在子图（进子图自动展开「图」板块，返回键始终可达）。
     *  Whether the previous frame was inside a sub-graph (auto-open "Graph" on entry
     *  so the Back button stays reachable). */
    private boolean wasInSubGraph = false;
    /** 按压回弹（弹出类点击反馈）：时长与弹出距离。
     *  Press bounce (pop-style click feedback): duration and outward travel. */
    private static final long PRESS_MS = 170;
    private static final float POP_PX = 4f;
    /** 最近被按下的图标条项目与时刻。/ The last pressed rail item and its timestamp. */
    private RailItem pressedItem;
    private long pressedAt;
    /** 浮窗弹出动画：面板从图标条底下滑出到位（170ms ease-out，与按压回弹同口径）。
     *  Flyout pop animation: the panel slides out from under the rail (170ms ease-out,
     *  same duration as the press bounce). */
    private static final long FLY_MS = 170;
    /** 最近一次浮窗打开的时刻（图/文件/节点库/书签共用一口钟）。
     *  When the current flyout opened (one clock shared by graph/files/nodes/bookmarks). */
    private long flyoutOpenedAt;

    GraphSidebar(GraphEditor ed) { this.ed = ed; }

    Section openSection() { return open; }
    boolean isNodesOpen() { return open == Section.NODES; }
    void close() { setSection(Section.NONE); }

    private void setSection(Section s) {
        if (open == Section.GRAPH && s != Section.GRAPH) ed.unfocusNameEdit();
        if (open == Section.TERMINAL && s != Section.TERMINAL) unfocusTerminal();
        open = s;
        if (s != Section.NONE) flyoutOpenedAt = System.currentTimeMillis(); // 弹出动画 / pop animation
    }

    // ── 几何单源 / single-source geometry ──

    /** 图标条是否展开：展开 = 向左延伸一点，让每个图标右侧露出文字。
     *  Whether the rail is expanded — widened leftwards so every label shows beside
     *  its icon. */
    private boolean railExpanded = false;

    /** 图标条当前宽度（收起 = 22px 纯图标；展开 = 图标 + 右侧文字）。
     *  Current rail width (collapsed = 22px icons only; expanded = icon + label). */
    int width() { return railExpanded ? expandedRailWidth() : RAIL_W; }

    private int railX() { return ed.host.asScreen().width - width(); }

    /** 展开态宽度：图标 16 + 间距 4 + 最长标签 + 两侧留白（按当前语言实测）。
     *  Expanded width: icon 16 + gap 4 + the widest label + padding (measured live). */
    private int expandedRailWidth() {
        var mc = Minecraft.getInstance();
        int widest = 0;
        for (RailItem k : railItems()) widest = Math.max(widest, mc.font.width(railLabel(k)));
        widest = Math.max(widest, mc.font.width(expandLabel()));
        return 3 + 16 + 4 + widest + 6;
    }

    /** 图标条项目的文字（收起态作悬停提示，展开态作图标右侧的行内标签）。
     *  An item's label (hover tip when collapsed, inline label beside the icon when
     *  expanded). */
    private String railLabel(RailItem k) {
        return switch (k) {
            case EXPAND -> expandLabel();
            case NODES -> I18n.get("gui.create_schematic_compute.sidebar.nodes");
            case GRAPH -> I18n.get("gui.create_schematic_compute.sidebar.graph");
            case BOOKMARKS -> I18n.get("gui.create_schematic_compute.sidebar.bookmark");
            case SNAP -> I18n.get("gui.create_schematic_compute.grid");
            case TBAR -> I18n.get(NodeRenderer.isToolbarBottom()
                ? "gui.create_schematic_compute.sidebar.toolbar_bottom"
                : "gui.create_schematic_compute.sidebar.toolbar_top");
            case ENCAP -> I18n.get("gui.create_schematic_compute.sidebar.files_panel");
            case MONITOR -> I18n.get("gui.create_schematic_compute.sidebar.monitor");
            case TERMINAL -> I18n.get("gui.create_schematic_compute.sidebar.terminal");
            case SETTINGS -> I18n.get("gui.create_schematic_compute.topbar.settings");
        };
    }

    /** 展开/收起签的文字（按当前状态取相反动作）。/ Expand/collapse label for the current state. */
    private String expandLabel() {
        return I18n.get(railExpanded ? "gui.create_schematic_compute.sidebar.collapse"
                                     : "gui.create_schematic_compute.sidebar.expand");
    }

    /** 图标条排布（沉底的设置除外）：展开、节点库、图、书签、网格、置底、封装（宿主支持时）。
     *  Rail order (settings docked separately): expand, nodes, graph, bookmarks,
     *  snap, bottom-toolbar, encap (when hosted). */
    private List<RailItem> railItems() {
        List<RailItem> l = new ArrayList<>(List.of(
            RailItem.EXPAND, RailItem.NODES, RailItem.GRAPH, RailItem.BOOKMARKS, RailItem.SNAP, RailItem.TBAR));
        if (ed.host.supportsEncapImportExport()) l.add(RailItem.ENCAP);
        l.add(RailItem.MONITOR);
        l.add(RailItem.TERMINAL);
        return l;
    }

    /** 展开/收起文字签的高度：取两个标签里更长的那个（切换时不跳动）。
     *  Height of the expand/collapse text tab: the longer of the two labels
     *  (no jump when toggling). */
    private int expandTabHeight() {
        String a = I18n.get("gui.create_schematic_compute.sidebar.expand");
        String b = I18n.get("gui.create_schematic_compute.sidebar.collapse");
        var mc = Minecraft.getInstance();
        int unit = isCjk(a) || isCjk(b) ? Math.max(a.length(), b.length()) * 10
                                        : Math.max(mc.font.width(a), mc.font.width(b));
        return unit + 8;
    }

    /** 含 CJK 字符（汉字/全角）→ 竖排逐字；纯拉丁 → 整行转 90°。
     *  Contains CJK (Han / full-width) characters → stacked per character;
     *  pure Latin → the whole line rotated 90°. */
    private static boolean isCjk(String s) {
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) >= 0x2E80) return true;
        return false;
    }

    /** 各图标条项目高度（文字签比图标高）。/ Per-item height (the text tab is taller). */
    /** 各行高：收起态的展开签是竖排文字（比图标高），展开态统一行高。
     *  Row heights: the collapsed expand tab is stacked text (taller); expanded rows are uniform. */
    private int itemHeight(RailItem k) {
        return k == RailItem.EXPAND && !railExpanded ? expandTabHeight() : ITEM_H;
    }

    /** 图标条项目矩形（渲染与命中同用）。/ Rail item rect (shared by render + hit). */
    private int[] itemRect(RailItem k) {
        int w = ed.host.asScreen().width, h = ed.host.asScreen().height;
        int y;
        if (k == RailItem.SETTINGS) {
            y = h - ITEM_H - 2;
        } else {
            y = 2;
            for (RailItem it : railItems()) {
                if (it == k) break;
                y += itemHeight(it);
            }
        }
        return new int[]{railX(), y, width(), itemHeight(k)};
    }

    private int[] panelRect() {
        // 弹出动画：面板从图标条底下滑出；偏移进几何单源，渲染与命中一起动。
        // Pop animation: the panel slides out from under the rail; the offset lives in
        // this single-source rect so render and hit-testing move together.
        // （图/文件/监视器共用 PANEL_W，终端更宽 / graph/files/monitor share PANEL_W, the
        // terminal is wider.）
        int pw = open == Section.TERMINAL ? TERM_W : PANEL_W;
        return new int[]{railX() - pw + flyoutDx(pw), 0, pw, ed.host.asScreen().height};
    }

    /** 「图」板块图名行矩形（渲染与命中同用）。
     *  The "Graph" section's name-row rect (shared by render + hit). */
    int[] nameRowRect() {
        int[] p = panelRect();
        return new int[]{p[0] + 8, 26, PANEL_W - 16, 20};
    }

    /** 「图」板块子图返回按钮矩形（渲染与命中同用）。
     *  The "Graph" section's sub-graph Back button rect (shared by render + hit). */
    int[] backRect() {
        int[] p = panelRect();
        return new int[]{p[0] + 8, 50, PANEL_W - 16, 20};
    }

    /** 建点落位：钉住菜单添加的节点统一落在**可见画布中心**——浮窗左侧空档的中点、
     *  高度取一半。不再追随最近瞄准点：那个点常常正好在被浮窗盖住的区域，节点加完看不见。
     *  Placement point for pinned-menu adds: the centre of the visible canvas (midway of
     *  the free gap left of any open flyout, half height). It no longer follows the last
     *  aim point — that point often sits under the flyout and the new node lands invisible. */
    double[] canvasAim() {
        return new double[]{flyoutLeft() * 0.5, ed.host.asScreen().height * 0.5};
    }

    /** 当前浮窗（板块面板 / 钉住节点库）的左缘；没有浮窗时就是图标条左缘。
     *  Left edge of the open flyout (section panel / pinned node library); the rail's own
     *  left edge when none is open. */
    private int flyoutLeft() {
        int rx = railX();
        if (open == Section.GRAPH || open == Section.FILES || open == Section.MONITOR) return rx - PANEL_W;
        if (open == Section.TERMINAL) return rx - TERM_W;
        if (open == Section.NODES) return (int) (rx - 2 - Math.max(ed.renderer.menuWidth(), 161));
        return rx;
    }

    /** 按压曲线：1（刚按下）→ 0（回弹完），不是被按下的项目则为 0。
     *  Press curve: 1 at the click falling to 0 (0 for any other item). */
    private float pressAmount(RailItem k) {
        if (pressedItem != k) return 0f;
        long dt = System.currentTimeMillis() - pressedAt;
        if (dt < 0 || dt >= PRESS_MS) { pressedItem = null; return 0f; }
        return (float) Math.sin(Math.PI * dt / PRESS_MS);
    }

    /** 浮窗滑出进度：0（刚打开，全藏在图标条后）→ 1（就位）；ease-out 三次曲线。
     *  Flyout slide progress: 0 (just opened, fully hidden behind the rail) → 1 (in
     *  place); ease-out cubic. */
    static float slideProgress(long openedAt) {
        long dt = System.currentTimeMillis() - openedAt;
        if (dt < 0 || dt >= FLY_MS) return 1f;
        float t = (float) dt / FLY_MS;
        return 1f - (1f - t) * (1f - t) * (1f - t);
    }

    /** 浮窗本帧的弹出偏移（加到 x 上：正值朝图标条一侧，动画结束后为 0）。
     *  This frame's flyout offset (added to x: positive toward the rail, 0 once done). */
    int flyoutDx(int dist) {
        return Math.round((1f - slideProgress(flyoutOpenedAt)) * dist);
    }

    /** 向白色提亮（0=原色，1=纯白）。/ Blend toward white (0 = as-is, 1 = pure white). */
    private static int brighten(int c, float t) {
        if (t <= 0f) return c;
        if (t > 1f) t = 1f;
        int a = (c >>> 24) & 0xFF, r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
        r = (int) (r + (255 - r) * t);
        g = (int) (g + (255 - g) * t);
        b = (int) (b + (255 - b) * t);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    /** 单浮窗口径：打开新的板块/面板前收起书签浮窗（同屏只留一个侧栏浮窗）。
     *  Single-flyout discipline: close the bookmark flyout before opening another
     *  section/panel (only one sidebar flyout on screen at a time). */
    private void closeBookmarksFlyout() {
        if (ed.viewBookmarks.panelVisible()) ed.viewBookmarks.closePanel();
    }

    // ── 渲染 / render ──

    void render(GuiGraphics g, int mx, int my) {
        // 进子图自动展开「图」板块（返回键一击可达）/ auto-open "Graph" on sub-graph entry
        boolean sub = ed.isInSubGraph();
        if (sub && !wasInSubGraph && open == Section.NONE) { closeBookmarksFlyout(); setSection(Section.GRAPH); }
        wasInSubGraph = sub;

        int w = ed.host.asScreen().width, h = ed.host.asScreen().height;
        int rx = railX();
        if (open == Section.GRAPH) renderGraphPanel(g, mx, my);
        if (open == Section.FILES) renderFilesPanel(g, mx, my);
        if (open == Section.MONITOR) renderMonitorPanel(g, mx, my);
        if (open == Section.TERMINAL) renderTerminalPanel(g, mx, my);
        // 钉住的节点库：菜单自带框体，锚在图标条左侧（渲染后菜单自存矩形，命中同源）。
        // Pinned node library: the menu draws its own frame, anchored left of the rail
        // (it stores its rect after render — hits reuse that same state).
        if (open == Section.NODES) {
            int mw = (int) Math.max(ed.renderer.menuWidth(), 161);
            // 菜单自带屏幕钳制，滑出偏移走独立参数（钳制之后施加，菜单才能从条后滑出）。
            // The menu screen-clamps its anchor, so the slide offset travels as its own
            // parameter (applied after the clamp — the menu slides out from under the rail).
            ed.renderPinnedNodeMenu(g, rx - 2 - mw, 4, mx, my, flyoutDx(mw + 2));
        }
        // 图标条 / rail
        g.fill(rx, 0, w, h, NodeRenderer.withAlpha(NodeRenderer.PBG(), 0xEE));
        g.fill(rx, 0, rx + 1, h, NodeRenderer.CSB());
        drawRailTextTab(g, mx, my);
        drawRailButton(g, mx, my, RailItem.NODES, open == Section.NODES);
        drawRailButton(g, mx, my, RailItem.GRAPH, open == Section.GRAPH);
        drawRailButton(g, mx, my, RailItem.BOOKMARKS, ed.viewBookmarks.panelVisible());
        drawRailButton(g, mx, my, RailItem.SNAP, ed.gridSnapEnabled);
        drawRailButton(g, mx, my, RailItem.TBAR, false); // 位置由图标表达，不留常亮 / icon reports position, no steady lit
        if (ed.host.supportsEncapImportExport())
            drawRailButton(g, mx, my, RailItem.ENCAP, open == Section.FILES);
        drawRailButton(g, mx, my, RailItem.MONITOR, open == Section.MONITOR);
        drawRailButton(g, mx, my, RailItem.TERMINAL, open == Section.TERMINAL);
        drawRailButton(g, mx, my, RailItem.SETTINGS, false);
    }

    /** 图标条按钮：背景 + 点亮态 + 自绘像素图标（展开态再加图标右侧的文字）+ 悬停提示；
     *  按下时朝画布弹出一下再回位。
     *  Rail button: background + lit state + self-drawn pixel icon (plus the label right of
     *  it when expanded) + hover tip; a press pops it out toward the canvas and settles back. */
    private void drawRailButton(GuiGraphics g, int mx, int my, RailItem k, boolean lit) {
        var mc = Minecraft.getInstance();
        int[] r = itemRect(k);
        boolean hover = mx >= r[0] && mx <= r[0] + r[2] && my >= r[1] && my <= r[1] + r[3];
        float pop = pressAmount(k);
        int dx = Math.round(POP_PX * pop);
        if (hover || lit)
            g.fill(r[0] - dx, r[1], r[0] + r[2], r[1] + r[3], lit ? NodeRenderer.withAlpha(NodeRenderer.ACC(), 0x55) : NodeRenderer.HOV());
        if (lit) g.fill(r[0] - dx, r[1], r[0] + 2, r[1] + r[3], NodeRenderer.ACC());
        int iconX = r[0] + 3 - dx, iconY = r[1] + (r[3] - 16) / 2;
        drawIcon(g, iconX, iconY, k, lit, hover, pop);
        String label = railLabel(k);
        if (railExpanded) {
            g.drawString(mc.font, label, iconX + 16 + 4, r[1] + (r[3] - 8) / 2,
                brighten(lit ? 0xFFFFCC66 : (hover ? 0xFFFFFFFF : 0xFFCCCCCC), 0.55f * pop), false);
        } else if (hover) {
            int tw = mc.font.width(label) + 8;
            int tx = r[0] - tw - 2 - dx, ty = r[1];
            g.fill(tx, ty, tx + tw, ty + 12, 0xF01A1814);
            g.renderOutline(tx, ty, tw, 12, NodeRenderer.CSB());
            g.drawString(mc.font, label, tx + 4, ty + 2, 0xFFFFFFFF, false);
        }
    }

    /** 展开/收起行：收起态是竖排文字（CJK 逐字；其他语言整行转 90°，图标条只有 22px 宽），
     *  展开态是「chevron + 收起侧栏」普通一行。点击只切换图标条宽度，板块仍由各自图标开合。
     *  Expand/collapse row: stacked text when collapsed (CJK per character; other locales
     *  rotated 90° — the rail is only 22px wide) and a normal "chevron + collapse" row when
     *  expanded. Clicking only toggles the rail width; sections still open from their icons. */
    private void drawRailTextTab(GuiGraphics g, int mx, int my) {
        var mc = Minecraft.getInstance();
        int[] r = itemRect(RailItem.EXPAND);
        boolean hover = mx >= r[0] && mx <= r[0] + r[2] && my >= r[1] && my <= r[1] + r[3];
        float pop = pressAmount(RailItem.EXPAND);
        int dx = Math.round(POP_PX * pop);
        if (hover) g.fill(r[0] - dx, r[1], r[0] + r[2], r[1] + r[3], NodeRenderer.HOV());
        int c = brighten(hover ? 0xFFFFFFFF : 0xFFCCCCCC, 0.55f * pop);
        String label = expandLabel();
        if (railExpanded) {
            int iconX = r[0] + 3 - dx, iconY = r[1] + (r[3] - 16) / 2;
            drawIcon(g, iconX, iconY, RailItem.EXPAND, false, hover, pop);
            g.drawString(mc.font, label, iconX + 16 + 4, r[1] + (r[3] - 8) / 2, c, false);
            return;
        }
        int cx = r[0] - dx + r[2] / 2;
        if (isCjk(label)) {
            int ty = r[1] + (r[3] - label.length() * 10) / 2;
            for (int i = 0; i < label.length(); i++) {
                String ch = String.valueOf(label.charAt(i));
                g.drawString(mc.font, ch, cx - mc.font.width(ch) / 2, ty + i * 10 + 1, c, false);
            }
        } else {
            int tw = mc.font.width(label);
            g.pose().pushPose();
            g.pose().translate(cx - 4.5f, r[1] + r[3] / 2.0f + tw / 2.0f, 0f);
            g.pose().mulPose(com.mojang.math.Axis.ZP.rotationDegrees(-90f));
            g.drawString(mc.font, label, 0, 0, c, false);
            g.pose().popPose();
        }
    }

    // ── 自绘像素图标（16×16 手绘位图，不用字形/符号）──
    // ── Self-drawn pixel icons (hand-authored 16×16 bitmaps; no glyphs or symbols) ──

    /** 展开/收起行：右向 chevron（收起方向）。/ Expand row: right-pointing chevron (collapse). */
    private static final String[] ICON_CHEVRON_RIGHT = {
        "................",
        "................",
        "................",
        "...##...........",
        "....##..........",
        ".....##.........",
        "......##........",
        ".......##.......",
        "......##........",
        ".....##.........",
        "....##..........",
        "...##...........",
        "................",
        "................",
        "................",
        "................",
    };

    /** 节点库：方框 + 加号。/ Node library: framed box + plus. */
    private static final String[] ICON_NODES = {
        "................",
        "................",
        "................",
        "..##########....",
        "..#........#....",
        "..#...##...#....",
        "..#...##...#....",
        "..#.######.#....",
        "..#.######.#....",
        "..#...##...#....",
        "..#...##...#....",
        "..#........#....",
        "..##########....",
        "................",
        "................",
        "................",
    };

    /** 图：两个节点 + 连线。/ Graph: two nodes joined by an edge. */
    private static final String[] ICON_GRAPH = {
        "................",
        "................",
        "..#####.........",
        "..#...#.........",
        "..#...#.........",
        "..#...#.........",
        "..#####.........",
        ".......#........",
        "........#.......",
        ".........#####..",
        ".........#...#..",
        ".........#...#..",
        ".........#...#..",
        ".........#####..",
        "................",
        "................",
    };

    /** 书签：绸带 + 底部 V 缺口。/ Bookmark: ribbon with a bottom V notch. */
    private static final String[] ICON_BOOKMARK = {
        "................",
        "................",
        "....########....",
        "....#......#....",
        "....#......#....",
        "....#......#....",
        "....#......#....",
        "....#......#....",
        "....#......#....",
        "....#......#....",
        "....#......#....",
        "....###..###....",
        "....##....##....",
        "....#......#....",
        "................",
        "................",
    };

    /** 网格吸附：三纵三横网格。/ Grid snap: a three-by-three grid. */
    private static final String[] ICON_SNAP = {
        "................",
        "................",
        "..############..",
        "..#....#....#...",
        "..#....#....#...",
        "..#....#....#...",
        "..#....#....#...",
        "..############..",
        "..#....#....#...",
        "..#....#....#...",
        "..#....#....#...",
        "..#....#....#...",
        "..############..",
        "..#....#....#...",
        "................",
        "................",
    };

    /** 工具栏在顶：顶部横条 + 上箭头（与置底态成对，图标本身反馈当前位置）。
     *  Toolbar on top: top bar + up arrow (pairs with the bottom variant — the icon itself
     *  reports where the three-button cluster currently sits). */
    private static final String[] ICON_BAR_TOP = {
        "................",
        "..############..",
        "..############..",
        "................",
        "................",
        ".......##.......",
        "......####......",
        ".....######.....",
        "....########....",
        ".......##.......",
        ".......##.......",
        ".......##.......",
        ".......##.......",
        ".......##.......",
        "................",
        "................",
    };

    /** 工具栏置底：下箭头 + 底部横条。/ Bottom toolbar: down arrow above a bottom bar. */
    private static final String[] ICON_BAR_BOTTOM = {
        "................",
        "................",
        ".......##.......",
        ".......##.......",
        ".......##.......",
        ".......##.......",
        ".......##.......",
        "....########....",
        ".....######.....",
        "......####......",
        ".......##.......",
        "................",
        "................",
        "..############..",
        "..############..",
        "................",
    };

    /** 封装导入导出：文件夹（导入导出走文件系统）。/ Encap IO: folder (import/export is file-system based). */
    private static final String[] ICON_FOLDER = {
        "................",
        "................",
        "................",
        ".####...........",
        ".#...#..........",
        ".#############..",
        ".#...........#..",
        ".#...........#..",
        ".#...........#..",
        ".#...........#..",
        ".#...........#..",
        ".#...........#..",
        ".#############..",
        "................",
        "................",
        "................",
    };

    /** 性能监视器：心电脉冲线（基线 + 上冲 + 下探）。/ Performance monitor: an ECG pulse
     *  line (baseline + spike + dip). */
    private static final String[] ICON_MONITOR = {
        "................",
        "................",
        "................",
        "......##........",
        "......##........",
        "......##........",
        "......##........",
        "......##........",
        "......##........",
        ".##############.",
        "........#.......",
        "........#.......",
        "........#.......",
        "........#.......",
        "................",
        "................",
    };

    /** 终端：窗框 + 提示符「>_」。/ Terminal: a window frame with the ">_" prompt. */
    private static final String[] ICON_TERMINAL = {
        "................",
        "................",
        ".##############.",
        ".#............#.",
        ".#............#.",
        ".#.##.........#.",
        ".#..##........#.",
        ".#...##.......#.",
        ".#..##........#.",
        ".#.#....#####.#.",
        ".#............#.",
        ".##############.",
        "................",
        "................",
        "................",
        "................",
    };

    /** 设置：八齿齿轮（环 + 八向齿，中心留孔）。/ Settings: eight-tooth gear (ring + teeth, open hub). */
    private static final String[] ICON_GEAR = {
        "................",
        ".......##.......",
        ".......##.......",
        "...##.####.##...",
        "...##########...",
        "....########....",
        "...###....###...",
        ".#####....#####.",
        ".#####....#####.",
        "...###....###...",
        "....########....",
        "...##########...",
        "...##.####.##...",
        ".......##.......",
        ".......##.......",
        "................",
    };

    private static void px(GuiGraphics g, int x, int y, int c) { g.fill(x, y, x + 1, y + 1, c); }

    /** 16×16 字符位图 → 像素（'#' 点亮，其余透明）。
     *  16×16 character bitmap → pixels ('#' lit, everything else transparent). */
    private static void blit(GuiGraphics g, int x, int y, String[] bmp, int c) {
        for (int r = 0; r < bmp.length; r++) {
            String row = bmp[r];
            for (int i = 0; i < row.length(); i++)
                if (row.charAt(i) == '#') px(g, x + i, y + r, c);
        }
    }

    private void drawIcon(GuiGraphics g, int x, int y, RailItem k, boolean lit, boolean hover, float pop) {
        int c = lit ? 0xFFFFCC66 : (hover ? 0xFFFFFFFF : 0xFFCCCCCC);
        c = brighten(c, 0.55f * pop);
        String[] bmp = switch (k) {
            case EXPAND -> ICON_CHEVRON_RIGHT; // 只有展开态画 chevron / only when expanded
            case NODES -> ICON_NODES;
            case GRAPH -> ICON_GRAPH;
            case BOOKMARKS -> ICON_BOOKMARK;
            case SNAP -> ICON_SNAP;
            case TBAR -> NodeRenderer.isToolbarBottom() ? ICON_BAR_BOTTOM : ICON_BAR_TOP;
            case ENCAP -> ICON_FOLDER;
            case MONITOR -> ICON_MONITOR;
            case TERMINAL -> ICON_TERMINAL;
            case SETTINGS -> ICON_GEAR;
        };
        if (bmp != null) blit(g, x, y, bmp, c);
    }

    /** 「图」面板：图名编辑（主图）/ 模式标识 + 返回（子图）。体由 GraphEditor 画（生命周期在那边）。
     *  "Graph" panel: name edit (main graph) / mode indicator + Back (sub-graph). The body is
     *  drawn by GraphEditor (the name-edit lifecycle lives there). */
    private void renderGraphPanel(GuiGraphics g, int mx, int my) {
        var mc = Minecraft.getInstance();
        int[] p = panelRect();
        g.fill(p[0], p[1], p[0] + p[2], p[1] + p[3], NodeRenderer.withAlpha(NodeRenderer.PBG(), 0xEE));
        g.renderOutline(p[0], p[1], p[2], p[3], NodeRenderer.CSB());
        g.drawString(mc.font, "§l" + I18n.get("gui.create_schematic_compute.sidebar.graph"), p[0] + 8, p[1] + 8, NodeRenderer.CCT(), false);
        ed.renderGraphPanelBody(g, mx, my);
    }

    // ── 「文件」面板（占位：五个按钮暂不接行为）/ placeholder "Files" panel ──

    private static final int FILE_BTN_H = 20;
    private static final int FILE_BTN_GAP = 24;
    private static final int FILE_BTN_Y0 = 30;

    /** 面板按钮序号：0 新建图、1 导入、2 导出、3 撤销、4 重做（后两个并排）。
     *  Button indices: 0 new graph, 1 import, 2 export, 3 undo, 4 redo (last two share a row).
     *  矩形单源，渲染与命中同用。/ Rects are single-source (render + hit). */
    private int[] fileBtnRect(int i) {
        int[] p = panelRect();
        int x = p[0] + 8, w = PANEL_W - 16;
        if (i < 3) return new int[]{x, FILE_BTN_Y0 + i * FILE_BTN_GAP, w, FILE_BTN_H};
        int half = (w - 4) / 2;
        return new int[]{(i == 3) ? x : x + half + 4, FILE_BTN_Y0 + 3 * FILE_BTN_GAP, half, FILE_BTN_H};
    }

    private static String fileBtnLabel(int i) {
        return I18n.get(switch (i) {
            case 0 -> "gui.create_schematic_compute.sidebar.new_graph";
            case 1 -> "gui.create_schematic_compute.sidebar.import_graph";
            case 2 -> "gui.create_schematic_compute.sidebar.export_graph";
            case 3 -> "gui.create_schematic_compute.editorkeys.undo";
            default -> "gui.create_schematic_compute.editorkeys.redo";
        });
    }

    /** 「文件」面板：新建图 / 导入 / 导出 / 撤销 / 重做。按钮暂不接行为（占位）。
     *  "Files" panel: new graph / import / export / undo / redo. Buttons are inert
     *  for now (placeholder). */
    private void renderFilesPanel(GuiGraphics g, int mx, int my) {
        var mc = Minecraft.getInstance();
        int[] p = panelRect();
        g.fill(p[0], p[1], p[0] + p[2], p[1] + p[3], NodeRenderer.withAlpha(NodeRenderer.PBG(), 0xEE));
        g.renderOutline(p[0], p[1], p[2], p[3], NodeRenderer.CSB());
        g.drawString(mc.font, "§l" + I18n.get("gui.create_schematic_compute.sidebar.files_panel"),
            p[0] + 8, p[1] + 8, NodeRenderer.CCT(), false);
        for (int i = 0; i < 5; i++) {
            int[] r = fileBtnRect(i);
            boolean hover = mx >= r[0] && mx <= r[0] + r[2] && my >= r[1] && my <= r[1] + r[3];
            g.fill(r[0], r[1], r[0] + r[2], r[1] + r[3],
                hover ? NodeRenderer.HOV() : NodeRenderer.withAlpha(NodeRenderer.ACC(), 0x1C));
            g.renderOutline(r[0], r[1], r[2], r[3], NodeRenderer.CSB());
            String label = fileBtnLabel(i);
            g.drawString(mc.font, label, r[0] + (r[2] - mc.font.width(label)) / 2,
                r[1] + (r[3] - 8) / 2, hover ? 0xFFFFFFFF : 0xFFDDDDDD, false);
        }
    }

    // ── 性能监视器面板 / performance monitor panel ──

    /** 帧率历史：250ms 采一格，46 格 ≈ 11.5 秒走势（4px 条铺满面板内容宽）。
     *  FPS history: one 250ms bucket each, 46 buckets ≈ 11.5s of trend (4px bars fill
     *  the panel's content width). */
    private static final int HIST_SLOTS = 46;
    private static final long SAMPLE_MS = 250;
    private final float[] fpsHist = new float[HIST_SLOTS];
    private int fpsHistLen;
    private long lastSampleAt;

    /** 走势满格的动态封顶：随窗口内峰值上浮，向上取到常见刷新率阶梯（数值始终可读，
     *  单尖峰也会把满格抬到自己之上，不压扁其余条）。
     *  Dynamic full-scale cap of the trend: floats with the window's peak, rounded up to
     *  the common refresh-rate ladder (numbers stay readable; a lone spike lifts the
     *  scale above itself instead of squashing every other bar). */
    private static final int[] FPS_LADDER = {30, 60, 75, 90, 120, 144, 165, 240, 320, 480, 640, 960};

    private int fpsScale() {
        float mx = 0;
        for (int i = 0; i < fpsHistLen; i++) mx = Math.max(mx, fpsHist[i]);
        if (mx <= 0) return 60; // 还没采样时按最常见刷新率起步 / 60 until the first sample lands
        for (int r : FPS_LADDER) if (mx <= r) return r;
        return (int) ((mx + 29) / 30) * 30; // 超出阶梯按 30 向上取整 / beyond the ladder: round up by 30s
    }

    /** 监视器一行：左标签灰、右值右对齐白。返回下一行的 y。
     *  One monitor row: gray label left, white right-aligned value. Returns next row y. */
    private static int monRow(GuiGraphics g, Font f, int x, int w, int y, String label, String value) {
        g.drawString(f, label, x, y, 0xFF888888, false);
        g.drawString(f, value, x + w - f.width(value), y, 0xFFEEEEEE, false);
        return y + 14;
    }

    /** 「性能监视器」面板：帧率 + 走势条、内存（数值 + 条）、节点/连线/缩放 + 性能测试区块。
     *  <p><b>性能页面让位</b>：运行中 / 有结果且未点「返回监视」时，性能页面占据整块面板
     *  （读数区不画）——典型 dev 窗口 854×480 物理像素、GUI scale=2 时 GUI 坐标只有 240px
     *  高，读数区占掉 y≈198 后结果页就无处可放；让位后性能页从 y=24 起，240 高也能完整显示
     *  4 行章节结果 + 汇总卡 + 复制按钮 + 两行警告（运镜运行中侧栏本身被
     *  {@link GraphEditor#renderBg} 隐藏）。点「返回监视」收回读数区（结果仍留在 driver，
     *  可再次运行覆盖）。
     *  <p>The "Performance" panel: FPS + trend bars, memory (value + bar), nodes/wires/zoom plus
     *  the performance-test block. <b>The perf page takes the whole panel over</b> while a run is
     *  active / results exist and were not dismissed (the readings are not drawn) — in the
     *  typical dev window (854×480 physical, GUI scale 2 → 240 GUI px tall) the readings occupy
     *  y≈198 and leave no room for the results page; with the takeover the perf page starts at
     *  y=24 and fits the four chapter rows + summary card + copy button + two warning rows at
     *  240 px (the sidebar itself is hidden by {@link GraphEditor#renderBg} during a cinematic
     *  run). "Back" dismisses it and restores the readings (results stay in the driver and a new
     *  run overwrites them).</p>
     *  Read-only. */
    private void renderMonitorPanel(GuiGraphics g, int mx, int my) {
        var mc = Minecraft.getInstance();
        int[] p = panelRect();
        g.fill(p[0], p[1], p[0] + p[2], p[1] + p[3], NodeRenderer.withAlpha(NodeRenderer.PBG(), 0xEE));
        g.renderOutline(p[0], p[1], p[2], p[3], NodeRenderer.CSB());
        g.drawString(mc.font, "§l" + I18n.get("gui.create_schematic_compute.sidebar.monitor"),
            p[0] + 8, p[1] + 8, NodeRenderer.CCT(), false);

        // 采样（面板打开期间累积；250ms 一格）。性能页面期间也照常采样，只是不画。
        // Sample (accrues while open; 250ms a bucket). It keeps sampling on the perf page too —
        // the readings are merely not drawn.
        long now = System.currentTimeMillis();
        if (now - lastSampleAt >= SAMPLE_MS) {
            lastSampleAt = now;
            if (fpsHistLen == HIST_SLOTS) {
                System.arraycopy(fpsHist, 1, fpsHist, 0, HIST_SLOTS - 1);
                fpsHistLen--;
            }
            fpsHist[fpsHistLen++] = mc.getFps();
        }

        int x0 = p[0] + 8, w = PANEL_W - 16;
        // 读数区：性能页面让位时整块不画（240px 高的小窗里结果页才放得下）。
        // Readings: skipped wholesale while the perf page owns the panel (only then does the
        // results page fit in a 240-px-tall window).
        if (!perfPageActive()) {
            int fps = Math.max(1, mc.getFps());
            int y = monRow(g, mc.font, x0, w, p[1] + 28, I18n.get("gui.create_schematic_compute.perfmon.fps"),
                fps + " FPS · " + String.format("%.1f", 1000f / fps) + " ms");

            // 帧率走势（满格随峰值动态上浮）/ FPS trend (full scale floats with the peak)
            g.drawString(mc.font, I18n.get("gui.create_schematic_compute.perfmon.trend"), x0, y + 4, 0xFF888888, false);
            int scale = fpsScale();
            String cap = I18n.get("gui.create_schematic_compute.perfmon.trend_cap", scale);
            g.drawString(mc.font, cap, x0 + w - mc.font.width(cap), y + 4, 0xFF666666, false);
            int areaH = 56;
            int baseY = y + 18 + areaH;
            g.fill(x0, baseY, x0 + w, baseY + 1, NodeRenderer.PBR()); // 基线 / baseline
            float barW = (float) w / HIST_SLOTS;
            for (int i = 0; i < fpsHistLen; i++) {
                float f = fpsHist[i];
                int bh = f <= 0 ? 0 : Math.round(Math.min(f, scale) / (float) scale * areaH);
                if (bh > 0) {
                    int bx = x0 + Math.round(i * barW);
                    int bw = Math.max(1, Math.round(barW) - 1);
                    // 历史格暗一点、最新一格全亮 / dim history, the latest bucket lit
                    g.fill(bx, baseY - bh, bx + bw, baseY,
                        i == fpsHistLen - 1 ? NodeRenderer.ACC() : NodeRenderer.withAlpha(NodeRenderer.ACC(), 0x77));
                }
            }
            y = baseY + 10;

            // 内存（数值 + 占用条）/ memory (value + usage bar)
            long usedMb = (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) >> 20;
            long maxMb = Math.max(1, Runtime.getRuntime().maxMemory() >> 20);
            y = monRow(g, mc.font, x0, w, y, I18n.get("gui.create_schematic_compute.perfmon.memory"),
                usedMb + " / " + maxMb + " MB");
            int frac = (int) Math.min(w - 2, (double) usedMb / maxMb * (w - 2));
            g.renderOutline(x0, y, w, 8, NodeRenderer.CSB());
            if (frac > 0) g.fill(x0 + 1, y + 1, x0 + 1 + frac, y + 7, NodeRenderer.ACC());
            y += 16;

            // 图规模与视角 / graph size and view
            var graph = ed.getGraph();
            y = monRow(g, mc.font, x0, w, y, I18n.get("gui.create_schematic_compute.perfmon.nodes"),
                String.valueOf(graph.nodes.size()));
            y = monRow(g, mc.font, x0, w, y, I18n.get("gui.create_schematic_compute.perfmon.wires"),
                String.valueOf(graph.connections.size()));
            monRow(g, mc.font, x0, w, y, I18n.get("gui.create_schematic_compute.perfmon.zoom"),
                Math.round(ed.zoom * 100) + "%");
        }

        // 性能测试区块（状态机在 PerfBenchDriver / PerfBenchmark；页面激活时贴面板顶）。
        // The performance-test block (state machine in PerfBenchDriver / PerfBenchmark; it
        // hugs the panel top while the page owns the panel).
        renderPerfBenchBlock(g, mx, my);
        // 完成态的「返回监视」小按钮画在面板标题行（让位后收回读数区）。
        // The finished state's small "Back" button rides the panel title row (it restores the
        // readings after the takeover).
        if (perfBackVisible()) drawPerfBackButton(g, mx, my);
    }

    // ── 性能测试区块（docs/graph-editor-render-performance-plan.md §3.6）──
    //    侧栏「性能监视器」面板的性能页：读数区下方（空闲态）或整块让位（结果评分卡）：
    //    重新测试按钮 + 环境行 + 4 行章节结果 + 汇总卡 + 复制 TSV + 最多两行警告。
    //    **运镜运行中侧栏整体被 {@link GraphEditor#renderBg} 隐藏**（让画面给录屏，取消走
    //    Esc），因此运行页只是「若侧栏可见」的兜底显示，正常不可见。
    //    所有几何在本类单源计算，渲染与命中同用（与图标条/面板同一纪律）。
    // ── Performance-test block (plan §3.6) ──
    //    The sidebar monitor panel's perf page: below the readings when idle, or owning the
    //    whole panel for the results scorecard: rerun button + environment row + four chapter
    //    rows + summary card + TSV copy + at most two warning rows. **The whole sidebar is
    //    hidden by {@link GraphEditor#renderBg} during the cinematic run** (the frame goes to
    //    the recording; Esc cancels), so the running page is only a "if the sidebar were
    //    visible" fallback and is normally invisible. All geometry is computed once here and
    //    shared by render and hit testing (same discipline as the rail/panel rects).

    /** 运行 / 取消按钮高（与文件面板按钮同规格）。/ Run/cancel button height (same spec as
     *  the file panel's buttons). */
    private static final int PERF_BTN_H = 20;
    /** 表格行高：10px，与监视器行距同口径。/ Table row height: 10px, same pitch as monitor rows. */
    private static final int PERF_ROW_H = 10;
    /** 结果表行数：协议正好 4 段（多出的不画）。/ Table rows: the protocol has exactly 4
     *  chapters (extras are not drawn). */
    private static final int PERF_TABLE_ROWS = 4;
    /** 汇总卡行数（平均 FPS/1% low / p95/最差段 / 画布平均/帧样本，压成 3 行两列）。
     *  Summary-card rows (avg FPS/1% low, p95/worst, canvas/frames — three two-column rows). */
    private static final int PERF_SUM_ROWS = 3;
    /** 性能页面（让位态）区块起点：标题行在 8，按钮贴顶 24，240px 高面板也放得下整页。
     *  Block top while the perf page owns the panel: the title row sits at 8, the button
     *  hugs 24 — the whole page fits in a 240-px-tall panel.
     *  （240 高推导：按钮 24–44、body 48、env 48、标题 62、表头 74、4 行 84–124、
     *  汇总 128–158、复制 162–182、警告 186–206（≤236）。/
     *  240-px derivation: button 24–44, body 48, env 48, title 62, header 74, 4 rows 84–124,
     *  summary 128–158, copy 162–182, warnings 186–206 (≤236).） */
    private static final int PERF_PAGE_BLOCK_Y = 24;
    /** 读数区下方（非让位态）的区块起点：读数止于 y≈198，留 4px；body 226 正好让警告首行
     *  落在 226–236（240 高面板的最后一行）。
     *  Block top below the readings (non-takeover): the readings end around y≈198, 4px gap
     *  follows; body 226 puts the first warning row exactly on 226–236 (the last row of a
     *  240-px-tall panel). */
    private static final int PERF_BLOCK_Y = 202;
    /** 段列宽：收窄到 34px（短镜头名 2 个 CJK ≈ 18px 放得下），把内容宽 184 的剩余 150px
     *  等分给 5 个数字列（FPS / 1% low / avg / p95 / 画布，每列 30px）——结果表加 low1 列后
     *  从 5 列变 6 列，240px 高布局的 y 推导不变。
     *  Shot-column width: narrowed to 34px (a short 2-CJK shot name ≈ 18px fits), leaving the
     *  remaining 150px of the 184px content width split evenly across the five numeric columns
     *  (FPS / 1% low / avg / p95 / canvas, 30px each) — adding the low1 column takes the table
     *  from five to six columns while the 240-px-tall y derivation stays unchanged. */
    private static final int PERF_COL_SHOT_W = 34;
    /** 全版章节行高（两行：数字行 + FPS 走势条行）。 / Full-layout chapter row height (two
     *  lines: the numeric line + the FPS bar line). */
    private static final int PERF_CHAPTER_ROW_H_FULL = 20;
    /** 直方图绘图区高（34px，走势条行之上的纵向条形）。 / Histogram plot-area height. */
    private static final int PERF_HIST_PLOT_H = 34;
    /** 直方图桶数（16 桶线性 0→maxMs）。 / Histogram bucket count (16 linear buckets 0→maxMs). */
    private static final int PERF_HIST_BUCKETS = 16;
    /** 每段走势行高。 / Per-shot trend strip row height. */
    private static final int PERF_SPARK_ROW_H = 12;
    /** 全版正文需要的总高（环境行 + 评级 + 直方图 + 章节表 + 每段走势 + 汇总卡 + 间隙；
     *  动作区另加）。 / Total content height the full layout needs (env + rating + histogram +
     *  chapter table + trend strips + summary card + gaps; the action block comes on top). */
    private static final int PERF_FULL_CONTENT_H = 284;
    /** FPS 走势条分档色：≥120 绿 / ≥60 浅绿 / ≥30 黄 / <30 红。 / FPS bar band colours:
     *  ≥120 green / ≥60 light green / ≥30 yellow / <30 red. */
    private static final int PERF_BAR_GREEN = 0xFF55CC55;
    private static final int PERF_BAR_LIME = 0xFF99DD55;
    private static final int PERF_BAR_YELLOW = 0xFFDDCC44;
    private static final int PERF_BAR_RED = 0xFFDD4444;
    /** 评级词颜色（极佳 / 优秀 / 流畅 / 吃力 / 卡顿）。 / Rating-word colours (excellent /
     *  great / good / strained / stuttering). */
    private static final int PERF_RATE_EXCELLENT = 0xFF66FF66;
    private static final int PERF_RATE_GREAT = 0xFF99EE66;
    private static final int PERF_RATE_GOOD = 0xFFCCEE66;
    private static final int PERF_RATE_STRAINED = 0xFFFFAA44;
    private static final int PERF_RATE_POOR = 0xFFFF5555;

    /** 「已复制」提示的截止时刻（毫秒）。/ Deadline of the "Copied" hint (ms). */
    private long perfCopiedUntil;

    /** 用户是否点过「返回监视」收起结果页（新一轮开始/重跑会清回 false，跑完自动回到结果页）。
     *  Whether the user dismissed the results page via "Back" (a new run / rerun clears it, so
     *  a finished run lands on the results page again). */
    private boolean perfPageDismissed;

    /** 性能页面是否占据面板：运行中，或有结果且没被「返回监视」收起。让位时读数区不画，
     *  性能区块从 {@link #PERF_PAGE_BLOCK_Y} 起——240px 高的小窗才能完整显示结果页。
     *  Whether the perf page owns the panel: running, or results exist and were not dismissed
     *  via "Back". While it owns the panel the readings are skipped and the block starts at
     *  {@link #PERF_PAGE_BLOCK_Y} — only then does the results page fit a 240-px-tall window. */
    private boolean perfPageActive() {
        return ed.perfBench.isRunning() || (ed.perfBench.hasLastResults() && !perfPageDismissed);
    }

    /** 性能区块起点（渲染与命中同源的唯一 y 源）：让位态贴顶，否则在读数区下方。
     *  Perf-block top (the single y source for render + hit): hugs the panel top while the page
     *  owns the panel, otherwise sits below the readings. */
    private int perfBlockY() {
        int[] p = panelRect();
        return p[1] + (perfPageActive() ? PERF_PAGE_BLOCK_Y : PERF_BLOCK_Y);
    }

    /** 运行 / 取消按钮矩形（渲染与命中同用；y 随页面状态动态）。/ Run/cancel button rect
     *  (render + hit share it; y follows the page state). */
    int[] perfRunBtnRect() {
        int[] p = panelRect();
        return new int[]{p[0] + 8, perfBlockY(), PANEL_W - 16, PERF_BTN_H};
    }

    /** 区块第一个内容行（按钮下方 4px）。/ First content row of the block (4px under the button). */
    private int perfBodyY() { return perfRunBtnRect()[1] + PERF_BTN_H + 4; }

    /** 完成态：环境行 y。/ Finished state: environment-line y. */
    private int perfEnvY() { return perfBodyY(); }
    /** 完成态：结果标题行 y。/ Finished state: results-title y. */
    private int perfTitleY() { return perfEnvY() + 14; }
    /** 完成态：表头行 y。/ Finished state: table-header y. */
    private int perfTableHeaderY() { return perfEnvY() + 26; }
    /** 完成态：第一行结果 y。/ Finished state: first result-row y. */
    private int perfTableRowsY() { return perfEnvY() + 36; }
    /** 完成态：汇总卡首行 y（4 行结果之后 4px：84 + 40 + 4 = 128）。
     *  Finished state: summary-card first row (4px after the 4 result rows: 84 + 40 + 4 = 128). */
    private int perfSummaryY() { return perfTableRowsY() + PERF_TABLE_ROWS * PERF_ROW_H + 4; }

    /** 面板内容安全底缘：任何内容行不得越过它（小窗防溢出）。
     *  The panel's safe content bottom: no content row may cross it (small-window overflow guard). */
    private int perfBottom() {
        int[] p = panelRect();
        return p[1] + p[3] - 4;
    }

    /** 当前面板高度下结果表能画的行数（放不下就截断，绝不溢出）：预留给汇总卡 + 复制按钮 +
     *  两行警告（240 高时 4 行全放得下，更矮的面板按整行截断）。
     *  Rows the results table can draw at the current panel height (truncated, never overflowing):
     *  the summary card + copy button + two warning rows are reserved (4 rows fit at 240 px;
     *  shorter panels truncate whole rows). */
    private int perfVisibleRows() {
        int reserve = PERF_SUM_ROWS * PERF_ROW_H + 8   // 汇总卡 + 上下间隙 / summary + gaps
            + PERF_BTN_H + 4                          // 复制按钮 / copy button
            + 2 * PERF_ROW_H + 4;                     // 两行警告 / two warning rows
        int fit = (perfBottom() - reserve - perfTableRowsY()) / PERF_ROW_H;
        return Math.max(0, Math.min(PERF_TABLE_ROWS, fit));
    }

    /** 全版报告页是否可用：有完成结果、未在跑、且面板垂直空间足够放下全版正文 + 动作区
     *  （不够 = 矮窗回退紧凑版旧布局，整行截断纪律不变）。渲染分支与 perfCopyBtnRect 的 y
     *  共用本判定（单一事实源）。 / Whether the full report page is available: finished results
     *  exist, no run is active, and the panel has the vertical room for the full content plus
     *  the action block (otherwise short windows fall back to the compact legacy layout,
     *  row-truncation discipline unchanged). The render branch and perfCopyBtnRect's y share
     *  this predicate (a single source of truth). */
    private boolean perfReportFull() {
        if (!ed.perfBench.hasLastResults() || ed.perfBench.isRunning()) return false;
        return perfBottom() - perfBodyY() >= PERF_FULL_CONTENT_H + PERF_BTN_H
            + 2 * PERF_ROW_H + 8;
    }

    /** 复制结果（TSV）按钮矩形（渲染与命中同用；高度不足时渲染层会跳过）：紧凑版在汇总卡
     *  下方 4px（240 高：128 + 30 + 4 = 162–182）；全版钉在面板底缘（上方留两行警告）。
     *  Copy-results (TSV) button rect (render + hit share it; render skips it when there is no
     *  vertical room): compact pins it 4px under the summary card (240 px: 128 + 30 + 4 =
     *  162–182); the full layout pins it to the panel bottom (two warning rows above). */
    int[] perfCopyBtnRect() {
        int[] p = panelRect();
        int y = perfReportFull()
            ? perfBottom() - PERF_BTN_H - 4 - 2 * PERF_ROW_H
            : perfSummaryY() + PERF_SUM_ROWS * PERF_ROW_H + 4;
        return new int[]{p[0] + 8, y, PANEL_W - 16, PERF_BTN_H};
    }

    /** 复制按钮在当前面板高度下是否放得下（渲染与命中同源判断）。
     *  Whether the copy button fits at the current panel height (shared by render and hit). */
    private boolean perfCopyVisible() {
        int[] c = perfCopyBtnRect();
        return c[1] + c[3] <= perfBottom();
    }

    /** 点是否落在矩形内（几何单源命中）。/ Whether a point lands inside a rect (single-source hit). */
    private static boolean inRect(int[] r, double mx, double my) {
        return mx >= r[0] && mx <= r[0] + r[2] && my >= r[1] && my <= r[1] + r[3];
    }

    /** 缩放文案：去掉尾零（1.0 / 0.5 / 0.25 → "1"/"0.5"/"0.25"）；运行态状态行用。
     *  Zoom text: strip trailing zeros (1.0 / 0.5 / 0.25 → "1"/"0.5"/"0.25"); used by the
     *  running-state fallback row. */
    private static String perfZoomText(float zoom) {
        String s = String.format(Locale.ROOT, "%.2f", zoom);
        while (s.endsWith("0")) s = s.substring(0, s.length() - 1);
        if (s.endsWith(".")) s = s.substring(0, s.length() - 1);
        return s;
    }

    /** 镜头短名 i18n 键（结果表段列）：{@code perfbench.shot_short.<snake_case>}。
     *  Shot short-name i18n key (table's shot column):
     *  {@code perfbench.shot_short.<snake_case>}. */
    private static String perfShotShortKey(PerfBenchmark.Shot shot) {
        return "gui.create_schematic_compute.perfbench.shot_short."
            + shot.name().toLowerCase(Locale.ROOT);
    }

    /** 数字 1 位小数（Locale.ROOT，结果表 / 汇总卡共用）。 / A number with 1 decimal
     *  (Locale.ROOT; shared by the results table and the summary card). */
    private static String perfNum1(double v) {
        return String.format(Locale.ROOT, "%.1f", v);
    }

    /** 毫秒 1 位小数并带单位（Locale.ROOT）。 / Milliseconds with 1 decimal and the unit
     *  (Locale.ROOT). */
    private static String perfMs(double v) {
        return String.format(Locale.ROOT, "%.1f ms", v);
    }

    /** 剩余时间格式化 mm:ss（Locale.ROOT，避免区域设置差异）。/ Remaining time as mm:ss
     *  (Locale.ROOT so no locale can reshape the separators). */
    private static String perfMmSs(long ns) {
        long sec = Math.max(0L, ns) / 1_000_000_000L;
        return String.format(Locale.ROOT, "%d:%02d", sec / 60, sec % 60);
    }

    /** 结果表某数字列的右缘（col 0=FPS / 1=1% low / 2=avg / 3=p95 / 4=画布）。
     *  Right edge of a numeric column (col 0 = FPS / 1 = 1% low / 2 = avg / 3 = p95 /
     *  4 = canvas). */
    private static int perfColRight(int x0, int col) {
        int numericW = (PANEL_W - 16 - PERF_COL_SHOT_W) / 5;
        return x0 + PERF_COL_SHOT_W + (col + 1) * numericW;
    }

    /** 折行画一段文案（面板底缘为硬截断点）。返回下一行的 y。
     *  Draw a wrapped line of copy (the panel bottom is a hard truncation point). Returns the
     *  next row's y. */
    private int drawWrapped(GuiGraphics g, Font f, String s, int x, int y, int w, int color) {
        // 1.21.1：Font.split 返回 FormattedCharSequence（可直接交给 drawString）。
        // 1.21.1: Font.split returns FormattedCharSequence (drawString consumes it directly).
        for (var line : f.split(FormattedText.of(s), w)) {
            if (y + PERF_ROW_H > perfBottom()) break; // 放不下就不画 / no room, no draw
            g.drawString(f, line, x, y, color, false);
            y += PERF_ROW_H;
        }
        return y;
    }

    /** 运行态兜底页：进度行 + 当前章节行 + 整轮进度条。
     *  运镜期间侧栏已被 {@link GraphEditor#renderBg} 隐藏（画面让给录屏），本页正常不可见；
     *  保留它只为「若侧栏可见」时仍有一致的状态显示，不承载取消入口（取消 = Esc / 屏幕输入锁）。
     *  Running-state fallback page: progress line + current-chapter line + overall progress bar.
     *  The sidebar is hidden by {@link GraphEditor#renderBg} during the cinematic run (the frame
     *  goes to the recording), so this page is normally invisible; it is kept so a visible
     *  sidebar would still show consistent state. It carries no cancel entry (cancel = Esc /
     *  the screen's input lock). */
    private void renderPerfRunning(GuiGraphics g, Font f, PerfBenchDriver b, int y) {
        int[] p = panelRect();
        int x0 = p[0] + 8, w = PANEL_W - 16;
        int bottom = perfBottom();
        long now = System.nanoTime();
        int n = Math.max(1, b.chapterCount());
        int i = Math.min(Math.max(1, b.chapterNumber()), n);
        String prog = I18n.get("gui.create_schematic_compute.perfbench.progress",
            i, n, perfMmSs(b.remainingNs(now)));
        if (y + PERF_ROW_H > bottom) return; // 小窗放不下整块进度就不画 / no room, no draw
        g.drawString(f, prog, x0, y, 0xFFEEEEEE, false);
        y += 12;
        PerfBenchmark.Chapter cur = b.currentChapter();
        if (cur != null && y + PERF_ROW_H <= bottom)
            g.drawString(f, I18n.get("gui.create_schematic_compute.perfbench.hud_scene",
                cur.nodes(), perfZoomText(cur.zoomStart()), perfZoomText(cur.zoomEnd())),
                x0, y, 0xFFCCCCCC, false);
        y += 14;
        if (y + 7 > bottom) return; // 进度条也放不下 / the bar does not fit either
        // 整轮进度 = 1 − 剩余 / 总时长（driver 单源，与 HUD 同口径）。
        // Overall progress = 1 − remaining / duration (single source in the driver, same as the
        // HUD's bar).
        float frac = b.overallProgress(now);
        g.renderOutline(x0, y, w, 7, NodeRenderer.CSB());
        int fill = Math.round((w - 2) * frac);
        if (fill > 0) g.fill(x0 + 1, y + 1, x0 + 1 + fill, y + 6, NodeRenderer.ACC());
    }

    /** 完成态评分卡：环境行 + 4 行章节结果 + 汇总卡 + 复制按钮（TSV）+ 最多两行警告。
     *  Finished-state scorecard: environment row + four chapter rows + summary card + copy
     *  button (TSV) + at most two warning rows.
     *
     *  <p>240px 高推导：按钮 24–44、body 48、env 48、标题 62、表头 74、4 行 84–124、汇总
     *  128–158、复制 162–182、警告 186–206（&le;236）。{@link #perfBottom()} 兜底截断。
     *  240-px derivation: button 24–44, body 48, env 48, title 62, header 74, 4 rows 84–124,
     *  summary 128–158, copy 162–182, warnings 186–206 (&le;236). {@link #perfBottom()}
     *  truncates anything that would not fit.</p> */
    private void renderPerfFinished(GuiGraphics g, Font f, int mx, int my, PerfBenchDriver b) {
        if (perfReportFull()) {
            renderPerfFinishedFull(g, f, mx, my, b);
            return;
        }
        int[] p = panelRect();
        int x0 = p[0] + 8, w = PANEL_W - 16, bottom = perfBottom();
        var screen = ed.host.asScreen();
        String lod = I18n.get(EditorPerfSettings.textLod()
            ? "gui.create_schematic_compute.perfbench.lod_on"
            : "gui.create_schematic_compute.perfbench.lod_off");
        // 环境行：结果必须带着测量环境一起看（窗口省 / 文字 LOD 开）。
        // Environment line: results must be read together with the measurement environment
        // (window size / text LOD on-off).
        if (perfEnvY() + PERF_ROW_H <= bottom)
            g.drawString(f, I18n.get("gui.create_schematic_compute.perfbench.env",
                screen.width + "×" + screen.height, lod), x0, perfEnvY(), 0xFF999999, false);
        if (perfTitleY() + PERF_ROW_H <= bottom)
            g.drawString(f, I18n.get("gui.create_schematic_compute.perfbench.results"),
                x0, perfTitleY(), NodeRenderer.CCT(), false);

        // 章节结果表：表头 + 放得下的行（协议 4 段；小窗截断整行，绝不溢出面板）。
        // Chapter result table: header + the rows that fit (4 protocol chapters; whole rows are
        // truncated in small windows, never overflowing the panel).
        int headerY = perfTableHeaderY();
        if (headerY + PERF_ROW_H <= bottom) {
            drawPerfTableHeader(g, f, x0, headerY);
            var rows = b.results();
            int visible = Math.min(perfVisibleRows(), rows.size());
            for (int i = 0; i < visible; i++)
                drawPerfTableRow(g, f, x0, w, perfTableRowsY() + i * PERF_ROW_H, rows.get(i), i % 2 == 0);
        }

        // 汇总卡（平均 FPS / 1% low / p95 / 最差段 / 画布平均 / 帧样本）。
        // Summary card (avg FPS / 1% low / p95 / worst chapter / canvas mean / frame samples).
        drawPerfSummary(g, f, x0, w, b);

        // 复制按钮：整块放得下才画并接受命中（hit 用同一矩形）；警告区在其下方两行。
        // Copy button: drawn and hit-testable only when the whole rect fits (same rect for hit);
        // the two warning rows sit under it.
        int[] copy = perfCopyBtnRect();
        if (perfCopyVisible()) {
            drawPerfCopyButton(g, f, mx, my, copy);
            renderPerfResultWarnings(g, f, x0, w, copy[1] + copy[3] + 4, b);
        } else {
            int fallback = perfSummaryY() + PERF_SUM_ROWS * PERF_ROW_H + 4;
            renderPerfResultWarnings(g, f, x0, w, fallback, b);
        }
    }

    /** 复制按钮绘制（紧凑版 / 全版共用；hover 与「已复制」反馈同款）。 / The copy button's
     *  drawing (shared by the compact and full layouts; the hover and "copied" feedback are
     *  the same). */
    private void drawPerfCopyButton(GuiGraphics g, Font f, int mx, int my, int[] copy) {
        boolean hover = inRect(copy, mx, my);
        boolean copied = System.currentTimeMillis() < perfCopiedUntil;
        g.fill(copy[0], copy[1], copy[0] + copy[2], copy[1] + copy[3],
            hover ? NodeRenderer.HOV() : NodeRenderer.withAlpha(NodeRenderer.ACC(), 0x1C));
        g.renderOutline(copy[0], copy[1], copy[2], copy[3], NodeRenderer.CSB());
        String label = I18n.get(copied
            ? "gui.create_schematic_compute.perfbench.copied"
            : "gui.create_schematic_compute.perfbench.copy");
        g.drawString(f, label, copy[0] + (copy[2] - f.width(label)) / 2,
            copy[1] + (PERF_BTN_H - 8) / 2,
            copied ? 0xFF66DD66 : (hover ? 0xFFFFFFFF : 0xFFDDDDDD), false);
    }

    /** 全版报告页：环境行 + 评级行 + 帧时间分布直方图 + 章节表（两行化）+ 每段走势 + 汇总卡
     *  5 行，动作区（复制 TSV + 两行警告）钉在面板底缘。整版放不下时 {@link #perfReportFull()}
     *  已回退紧凑版，这里不做逐行截断（仍留 perfBottom 兜底）。
     *  The full report page: environment line + rating row + frame-time histogram + the
     *  two-line chapter table + per-shot trend strips + a five-row summary card, with the action
     *  block (TSV copy + two warning rows) pinned to the panel bottom. perfReportFull() has
     *  already fallen back to the compact layout when the page would not fit, so no per-row
     *  truncation here (the perfBottom guard stays). */
    private void renderPerfFinishedFull(GuiGraphics g, Font f, int mx, int my, PerfBenchDriver b) {
        int[] p = panelRect();
        int x0 = p[0] + 8, w = PANEL_W - 16;
        int bottom = perfBottom();
        var screen = ed.host.asScreen();
        var s = b.summary();
        int actionTop = perfCopyBtnRect()[1];
        int y = perfBodyY();
        // 环境行 / environment line
        if (y + PERF_ROW_H <= bottom)
            g.drawString(f, I18n.get("gui.create_schematic_compute.perfbench.env",
                screen.width + "×" + screen.height,
                I18n.get(EditorPerfSettings.textLod()
                    ? "gui.create_schematic_compute.perfbench.lod_on"
                    : "gui.create_schematic_compute.perfbench.lod_off")),
                x0, y, 0xFF999999, false);
        y += PERF_ROW_H + 2;
        // 评级行 / rating row
        if (y + PERF_ROW_H <= bottom) drawPerfRatingRow(g, f, x0, w, y, b, s);
        y += PERF_ROW_H + 4;
        // 帧时间分布直方图（整段放不下就不画，后续段同序顺延） / the frame-time histogram (the
        // whole section is skipped when it does not fit; later sections follow in order)
        int histH = PERF_ROW_H + PERF_HIST_PLOT_H + PERF_ROW_H;
        if (y + histH <= actionTop) {
            drawPerfHistogram(g, f, x0, w, y, s, b);
            y += histH + 4;
        }
        // 章节表（两行化）/ the chapter table (two-line rows)
        int tableH = PERF_ROW_H + 4 * PERF_CHAPTER_ROW_H_FULL;
        if (y + tableH <= actionTop) {
            drawPerfTableHeader(g, f, x0, y);
            y += PERF_ROW_H;
            var rows = b.results();
            for (int i = 0; i < rows.size(); i++) {
                drawPerfChapterRowFull(g, f, x0, w, y, rows.get(i), i % 2 == 0, b);
                y += PERF_CHAPTER_ROW_H_FULL;
            }
            y += 4;
        }
        // 每段走势 / per-shot trend strips
        int sparkH = PERF_ROW_H + 2 + 4 * PERF_SPARK_ROW_H;
        if (y + sparkH <= actionTop) {
            g.drawString(f, I18n.get("gui.create_schematic_compute.perfbench.spark_title"),
                x0, y, NodeRenderer.CCT(), false);
            y += PERF_ROW_H + 2;
            var rows = b.results();
            for (int i = 0; i < rows.size(); i++) {
                drawPerfSparkRow(g, f, x0, w, y, rows.get(i));
                y += PERF_SPARK_ROW_H;
            }
            y += 2;
        }
        // 汇总卡 5 行（放不下整段不画）/ the five-row summary card (skipped as a whole)
        if (y + 5 * PERF_ROW_H <= actionTop) drawPerfSummaryFull(g, f, x0, w, y, b);
        // 动作区（复制按钮 + 警告）/ the action block (copy button + warnings)
        int[] copy = perfCopyBtnRect();
        if (perfCopyVisible()) {
            drawPerfCopyButton(g, f, mx, my, copy);
            renderPerfResultWarnings(g, f, x0, w, copy[1] + copy[3] + 4, b);
        }
    }

    /** 评级行：全局 1% low 分档的彩色 ★ 词 + 放得下时右侧「最差段 X」（含段名与 FPS）。
     *  / The rating row: the global 1% low banded into a coloured ★ word, plus the "worst shot
     *  X" (short name + FPS) right-aligned when it fits. */
    private void drawPerfRatingRow(GuiGraphics g, Font f, int x0, int w, int y,
                                   PerfBenchDriver b, PerfBenchmark.Summary s) {
        PerfBenchmark.Rating rating = PerfBenchmark.rating(s.low1Fps());
        String line = I18n.get("gui.create_schematic_compute.perfbench.rating_line",
            I18n.get(ratingKey(rating)));
        g.drawString(f, line, x0, y, ratingColor(rating), false);
        PerfBenchmark.Result worst = null;
        for (PerfBenchmark.Result r : b.results()) {
            if (worst == null || r.fps() < worst.fps()) worst = r;
        }
        if (worst == null) return;
        String right = I18n.get("gui.create_schematic_compute.perfbench.rating_worst",
            I18n.get(perfShotKey(worst.shot())) + " " + perfNum1(worst.fps()));
        if (f.width(line) + 10 + f.width(right) <= w)
            g.drawString(f, right, x0 + w - f.width(right), y, 0xFF888888, false);
    }

    /** 帧时间分布直方图：全局 MEASURE 样本 16 桶线性 0→maxMs 纵向条形（连续无缝、走势窗同款
     *  画法），中位 / p99 两条竖刻度线 + 底行数值；空样本只画轴。 / The frame-time histogram:
     *  all global MEASURE samples in 16 linear buckets 0→maxMs as contiguous vertical bars (the
     *  trend window's own drawing), median / p99 vertical tick lines plus a value row beneath;
     *  the axis only with no samples. */
    private void drawPerfHistogram(GuiGraphics g, Font f, int x0, int w, int y,
                                   PerfBenchmark.Summary s, PerfBenchDriver b) {
        g.drawString(f, I18n.get("gui.create_schematic_compute.perfbench.hist_title"),
            x0, y, NodeRenderer.CCT(), false);
        String peak = I18n.get("gui.create_schematic_compute.perfbench.hist_max",
            perfNum1(s.maxMs()));
        g.drawString(f, peak, x0 + w - f.width(peak), y, 0xFF888888, false);
        int plotTop = y + PERF_ROW_H + 2;
        int plotBottom = plotTop + PERF_HIST_PLOT_H;
        g.fill(x0, plotBottom, x0 + w, plotBottom + 1, NodeRenderer.PBR()); // 基线 / baseline
        int[] hist = b.frameTimeHistogram(PERF_HIST_BUCKETS);
        int maxCount = 0;
        for (int c : hist) maxCount = Math.max(maxCount, c);
        if (maxCount > 0 && s.maxMs() > 0) {
            float slotW = w / (float) PERF_HIST_BUCKETS;
            int cursor = x0;
            for (int i = 0; i < PERF_HIST_BUCKETS; i++) {
                int bh = (int) Math.round(hist[i] / (double) maxCount * PERF_HIST_PLOT_H);
                int nextX = i == PERF_HIST_BUCKETS - 1
                    ? x0 + w
                    : x0 + Math.round((i + 1) * slotW);
                if (nextX <= cursor) nextX = cursor + 1;
                if (bh > 0) g.fill(cursor, plotBottom - bh, nextX, plotBottom,
                    NodeRenderer.withAlpha(NodeRenderer.ACC(), 0x99));
                cursor = nextX;
            }
            // 中位 / p99 竖刻度线（按 maxMs 线性定位） / median / p99 ticks (linear on maxMs)
            drawPerfHistTick(g, x0, w, plotTop, plotBottom, s.p50Ms(), s.maxMs(), 0xFFEEEEEE);
            drawPerfHistTick(g, x0, w, plotTop, plotBottom, s.p99Ms(), s.maxMs(), 0xFFFFAA44);
        }
        // 底行数值 / the value row
        int labelY = plotBottom + 3;
        String p50 = I18n.get("gui.create_schematic_compute.perfbench.hist_p50",
            perfNum1(s.p50Ms()));
        String p99 = I18n.get("gui.create_schematic_compute.perfbench.hist_p99",
            perfNum1(s.p99Ms()));
        g.drawString(f, p50, x0, labelY, 0xFF999999, false);
        if (f.width(p50) + 10 + f.width(p99) <= w)
            g.drawString(f, p99, x0 + w - f.width(p99), labelY, 0xFF999999, false);
    }

    /** 直方图刻度线：值落在 (0, maxMs) 内才画（1px 竖线）。 / A histogram tick line: drawn only
     *  when the value lands inside (0, maxMs) (a 1px vertical line). */
    private static void drawPerfHistTick(GuiGraphics g, int x0, int w, int plotTop,
                                         int plotBottom, double valueMs, double maxMs, int color) {
        if (!(valueMs > 0) || !(maxMs > 0) || valueMs >= maxMs) return;
        int tx = x0 + (int) Math.round(valueMs / maxMs * w);
        g.fill(tx, plotTop, tx + 1, plotBottom, color);
    }

    /** 全版章节行（两行）：数字行（6 列不变，段带底色）+ FPS 比例彩条（满格 = 各段峰值 FPS
     *  的阶梯档）与 **1% low 蓝刻度**（与走势小窗同色）。 / A full-layout chapter row (two
     *  lines): the numeric line (the same six columns, banded) over an FPS proportional colour
     *  bar (full scale = the ladder cap of the peak chapter FPS) with the **1% low blue tick**
     *  (same colour as the trend window). */
    private void drawPerfChapterRowFull(GuiGraphics g, Font f, int x0, int w, int y,
                                        PerfBenchmark.Result r, boolean band, PerfBenchDriver b) {
        if (band) g.fill(x0 - 2, y - 1, x0 + w + 2, y + PERF_CHAPTER_ROW_H_FULL - 1,
            NodeRenderer.withAlpha(NodeRenderer.ACC(), 0x10));
        drawPerfTableRow(g, f, x0, w, y, r, false);
        double cap = PerfBenchmark.fpsHistogramCap(perfPeakChapterFps(b));
        int barY = y + PERF_ROW_H + 3, barH = 4;
        if (r.fps() > 0) {
            int bw = (int) Math.round(Math.min(r.fps(), cap) / cap * w);
            if (bw > 0) g.fill(x0, barY, x0 + bw, barY + barH, perfFpsBarColor(r.fps()));
        }
        if (r.low1Fps() > 0) {
            int tx = x0 + (int) Math.round(Math.min(r.low1Fps(), cap) / cap * w);
            g.fill(tx, barY - 1, tx + 1, barY + barH + 1, PerfBenchDriver.LOW1_BLUE);
        }
    }

    /** 各段峰值 FPS（走势条满格用的阶梯档输入）。 / The peak chapter FPS (the ladder-cap input
     *  for the bar full scale). */
    private static double perfPeakChapterFps(PerfBenchDriver b) {
        double peak = 0;
        for (PerfBenchmark.Result r : b.results()) peak = Math.max(peak, r.fps());
        return peak;
    }

    /** FPS 走势条分档色：≥120 绿 / ≥60 浅绿 / ≥30 黄 / <30 红。 / FPS bar band colour:
     *  ≥120 green / ≥60 light green / ≥30 yellow / <30 red. */
    private static int perfFpsBarColor(double fps) {
        if (fps >= 120) return PERF_BAR_GREEN;
        if (fps >= 60) return PERF_BAR_LIME;
        if (fps >= 30) return PERF_BAR_YELLOW;
        return PERF_BAR_RED;
    }

    /** 每段走势行：sparkFps 桶的迷你条形（行内峰值归一、连续无缝、历史桶暗最新桶亮；数字
     *  在章节表里，这里只读形状）。 / A per-shot trend row: mini bars over the sparkFps buckets
     *  (peak-normalised per row, contiguous, older buckets dim and the newest bright — shape
     *  only, the numbers live in the chapter table). */
    private void drawPerfSparkRow(GuiGraphics g, Font f, int x0, int w, int y,
                                  PerfBenchmark.Result r) {
        g.drawString(f, I18n.get(perfShotShortKey(r.shot())), x0, y, 0xFFDDCCAA, false);
        float[] spark = r.sparkFps();
        if (spark.length == 0) return;
        int sx = x0 + PERF_COL_SHOT_W;
        int sw = w - PERF_COL_SHOT_W;
        int baseY = y + PERF_SPARK_ROW_H - 2;
        int areaH = PERF_SPARK_ROW_H - 4;
        float peak = 0;
        for (float v : spark) peak = Math.max(peak, v);
        if (!(peak > 0)) return;
        float pitch = sw / (float) spark.length;
        int cursor = sx;
        for (int i = 0; i < spark.length; i++) {
            int bh = (int) Math.round(spark[i] / peak * areaH);
            int nextX = i == spark.length - 1 ? sx + sw : sx + Math.round((i + 1) * pitch);
            if (nextX <= cursor) nextX = cursor + 1;
            if (bh > 0) {
                g.fill(cursor, baseY - bh, nextX, baseY,
                    i == spark.length - 1
                        ? NodeRenderer.ACC()
                        : NodeRenderer.withAlpha(NodeRenderer.ACC(), 0x66));
            }
            cursor = nextX;
        }
    }

    /** 全版汇总卡（5 行两列）：平均 FPS / 1% low；p50 / p99；抖动 σ / 卡顿帧；canvas 平均 /
     *  canvas p95；最差段 FPS / 帧样本。右组放不下自动省略（perfSumPair 自带适配）。
     *  / The full summary card (five two-column rows): avg FPS / 1% low; p50 / p99; jitter σ /
     *  hitches; canvas mean / canvas p95; worst-shot FPS / frame samples. The right group is
     *  skipped when it does not fit (perfSumPair adapts). */
    private void drawPerfSummaryFull(GuiGraphics g, Font f, int x0, int w, int y,
                                     PerfBenchDriver b) {
        var s = b.summary();
        perfSumPair(g, f, x0, w, y,
            I18n.get("gui.create_schematic_compute.perfbench.sum_avg_fps"), perfNum1(s.avgFps()),
            I18n.get("gui.create_schematic_compute.perfbench.sum_low1"), perfNum1(s.low1Fps()));
        perfSumPair(g, f, x0, w, y + PERF_ROW_H,
            I18n.get("gui.create_schematic_compute.perfbench.sum_p50"), perfMs(s.p50Ms()),
            I18n.get("gui.create_schematic_compute.perfbench.sum_p99"), perfMs(s.p99Ms()));
        perfSumPair(g, f, x0, w, y + 2 * PERF_ROW_H,
            I18n.get("gui.create_schematic_compute.perfbench.sum_jitter"), perfMs(s.jitterMs()),
            I18n.get("gui.create_schematic_compute.perfbench.sum_hitch"),
                perfHitchValue(s));
        perfSumPair(g, f, x0, w, y + 3 * PERF_ROW_H,
            I18n.get("gui.create_schematic_compute.perfbench.sum_canvas"), perfMs(s.avgCanvasMs()),
            I18n.get("gui.create_schematic_compute.perfbench.sum_canvas_p95"),
                perfMs(s.canvasP95Ms()));
        perfSumPairText(g, f, x0, w, y + 4 * PERF_ROW_H,
            I18n.get("gui.create_schematic_compute.perfbench.sum_worst"),
                perfNum1(s.worstChapterFps()) + " FPS",
            I18n.get("gui.create_schematic_compute.perfbench.sum_frames", s.totalFrames()));
    }

    /** 评级 i18n 键：{@code perfbench.rating_<snake_case>}。 / The rating i18n key:
     *  {@code perfbench.rating_<snake_case>}. */
    private static String ratingKey(PerfBenchmark.Rating rating) {
        return "gui.create_schematic_compute.perfbench.rating_"
            + rating.name().toLowerCase(Locale.ROOT);
    }

    /** 卡顿帧值格：原始计数 + **占帧比**（`329 (17.3%)` 形态）——2×中位是相对阈值，高帧段的
     *  门槛只有几毫秒，裸计数脱离帧数分母会误读成可感知卡顿；分母 = 全局帧样本数（无样本
     *  时占比 0）。Locale.ROOT 防逗号小数点渗入。
     *  The hitches value cell: the raw count plus its <b>frame share</b> (`329 (17.3%)`) — the
     *  2×median threshold is relative, so on a high-fps machine the bar is only a few ms and a
     *  bare count reads as perceptible stutter without the frame-count denominator; the
     *  denominator is the global frame-sample count (0 with no samples). Locale.ROOT keeps the
     *  dot decimal separator. */
    private static String perfHitchValue(PerfBenchmark.Summary s) {
        double pct = s.totalFrames() > 0 ? s.hitches() * 100.0 / s.totalFrames() : 0.0;
        return s.hitches() + " (" + String.format(Locale.ROOT, "%.1f%%", pct) + ")";
    }

    /** 评级词颜色。 / The rating-word colour. */
    private static int ratingColor(PerfBenchmark.Rating rating) {
        return switch (rating) {
            case EXCELLENT -> PERF_RATE_EXCELLENT;
            case GREAT -> PERF_RATE_GREAT;
            case GOOD -> PERF_RATE_GOOD;
            case STRAINED -> PERF_RATE_STRAINED;
            case POOR -> PERF_RATE_POOR;
        };
    }

    /** 镜头全名 i18n 键：{@code perfbench.shot.<snake_case>}。 / The shot full-name i18n key:
     *  {@code perfbench.shot.<snake_case>}. */
    private static String perfShotKey(PerfBenchmark.Shot shot) {
        return "gui.create_schematic_compute.perfbench.shot."
            + shot.name().toLowerCase(Locale.ROOT);
    }

    /** 结果表表头：段（短镜头名）左对齐、五个数字列右对齐（FPS / 1% low / avg / p95 / 画布）。
     *  Table header: shot (short name) left-aligned, the five numeric columns right-aligned
     *  (FPS / 1% low / avg / p95 / canvas). */
    private void drawPerfTableHeader(GuiGraphics g, Font f, int x0, int y) {
        int c = 0xFF888888;
        g.drawString(f, I18n.get("gui.create_schematic_compute.perfbench.col_shot"), x0, y, c, false);
        String[] nums = {
            I18n.get("gui.create_schematic_compute.perfbench.col_fps"),
            I18n.get("gui.create_schematic_compute.perfbench.col_low1"),
            I18n.get("gui.create_schematic_compute.perfbench.col_avg"),
            I18n.get("gui.create_schematic_compute.perfbench.col_p95"),
            I18n.get("gui.create_schematic_compute.perfbench.col_canvas"),
        };
        for (int i = 0; i < nums.length; i++) {
            int right = perfColRight(x0, i);
            g.drawString(f, nums[i], right - f.width(nums[i]), y, c, false);
        }
    }

    /** 结果表一行：段（短镜头名）+ FPS / 1% low / avg / p95 / 画布（1 位小数、Locale.ROOT、
     *  右对齐）。 / One results row: shot (short name) + FPS / 1% low / avg / p95 / canvas
     *  (1 decimal, Locale.ROOT, right-aligned). */
    private void drawPerfTableRow(GuiGraphics g, Font f, int x0, int w, int y,
                                  PerfBenchmark.Result r, boolean band) {
        if (band) g.fill(x0 - 2, y - 1, x0 + w + 2, y + PERF_ROW_H - 1,
            NodeRenderer.withAlpha(NodeRenderer.ACC(), 0x10));
        g.drawString(f, I18n.get(perfShotShortKey(r.shot())), x0, y, 0xFFDDCCAA, false);
        String[] nums = {
            perfNum1(r.fps()),
            perfNum1(r.low1Fps()),
            perfNum1(r.avgMs()),
            perfNum1(r.p95Ms()),
            perfNum1(r.canvasAvgMs()),
        };
        for (int i = 0; i < nums.length; i++) {
            int right = perfColRight(x0, i);
            g.drawString(f, nums[i], right - f.width(nums[i]), y, 0xFFEEEEEE, false);
        }
    }

    /** 汇总卡（3 行两列）：平均 FPS / 1% low、p95 / 最差段、画布平均 / 帧样本数。左列标签灰、
     *  数值白，右列同理；窄面板放不下右列时只画左列（不溢出、不重叠）。沿用
     *  {@link #perfBottom()}。
     *  Summary card (three two-column rows): avg FPS / 1% low, p95 / worst chapter, canvas mean
     *  / frame samples. Left labels are grey and values white, same on the right; when a narrow
     *  panel cannot fit the right column only the left one is drawn (no overflow, no overlap).
     *  {@link #perfBottom()} applies. */
    private void drawPerfSummary(GuiGraphics g, Font f, int x0, int w, PerfBenchDriver b) {
        var s = b.summary();
        int y = perfSummaryY();
        int bottom = perfBottom();
        if (y + PERF_ROW_H <= bottom) {
            perfSumPair(g, f, x0, w, y,
                I18n.get("gui.create_schematic_compute.perfbench.sum_avg_fps"), perfNum1(s.avgFps()),
                I18n.get("gui.create_schematic_compute.perfbench.sum_low1"), perfNum1(s.low1Fps()));
        }
        if (y + 2 * PERF_ROW_H <= bottom) {
            perfSumPair(g, f, x0, w, y + PERF_ROW_H,
                I18n.get("gui.create_schematic_compute.perfbench.sum_p95"), perfMs(s.p95Ms()),
                I18n.get("gui.create_schematic_compute.perfbench.sum_worst"),
                perfNum1(s.worstChapterFps()) + " FPS");
        }
        if (y + 3 * PERF_ROW_H <= bottom) {
            // 第 3 行：左「画布平均 + 值」，右「帧样本 N」整句（右对齐；放不下只画左列）。
            // Row 3: canvas-mean label + value on the left, the whole "frames N" sentence on the
            // right (right-aligned; only the left group when it does not fit).
            perfSumPairText(g, f, x0, w, y + 2 * PERF_ROW_H,
                I18n.get("gui.create_schematic_compute.perfbench.sum_canvas"),
                perfMs(s.avgCanvasMs()),
                I18n.get("gui.create_schematic_compute.perfbench.sum_frames", s.totalFrames()));
        }
    }

    /** 汇总卡一行：左「标签 + 值」，右「标签 + 值」（右组只在整行放得下时画）。
     *  One summary-card row: left "label + value", right "label + value" (the right group is
     *  drawn only when the whole row fits). */
    private static void perfSumPair(GuiGraphics g, Font f, int x0, int w, int y,
                                    String lLabel, String lValue, String rLabel, String rValue) {
        int lw = f.width(lLabel), lvw = f.width(lValue);
        int rw = f.width(rLabel), rvw = f.width(rValue);
        g.drawString(f, lLabel, x0, y, 0xFF888888, false);
        g.drawString(f, lValue, x0 + lw + 3, y, 0xFFEEEEEE, false);
        int leftTotal = lw + 3 + lvw;
        int rightTotal = rw + 3 + rvw;
        if (leftTotal + 10 + rightTotal <= w) {
            int rx = x0 + w - rightTotal;
            g.drawString(f, rLabel, rx, y, 0xFF888888, false);
            g.drawString(f, rValue, rx + rw + 3, y, 0xFFEEEEEE, false);
        }
    }

    /** 汇总卡一行：左「标签 + 值」+ 右侧一条整句文本（帧样本这类自带 {@code %s} 的句子），
     *  整句只在左右都放得下时右对齐画；否则只画左组（不溢出、不重叠）。
     *  One summary-card row: left "label + value" plus a whole sentence on the right (the frame
     *  count is such a {@code %s} sentence); the sentence is drawn right-aligned only when both
     *  sides fit, otherwise just the left group (no overflow, no overlap). */
    private static void perfSumPairText(GuiGraphics g, Font f, int x0, int w, int y,
                                        String lLabel, String lValue, String rText) {
        int lw = f.width(lLabel), lvw = f.width(lValue);
        g.drawString(f, lLabel, x0, y, 0xFF888888, false);
        g.drawString(f, lValue, x0 + lw + 3, y, 0xFFEEEEEE, false);
        if (lw + 3 + lvw + 10 + f.width(rText) <= w) {
            g.drawString(f, rText, x0 + w - f.width(rText), y, 0xFF777777, false);
        }
    }

    /** 空闲态说明文案（两条，自动折行）。返回下一行的 y。/ Idle-state explanatory copy
     *  (two lines, auto-wrapped). Returns the next row's y. */
    private int renderPerfDescLines(GuiGraphics g, Font f, int x0, int w, int y) {
        y = drawWrapped(g, f, I18n.get("gui.create_schematic_compute.perfbench.desc"),
            x0, y, w, 0xFF999999);
        y += 2;
        y = drawWrapped(g, f, I18n.get("gui.create_schematic_compute.perfbench.desc2"),
            x0, y, w, 0xFF888888);
        return y + 2;
    }

    /** 前置条件警告（**压成一行**：240px 高的小窗里 idle 态只剩一行位置，两条警告同时
     *  成立时必须合并，不能静默丢掉第二条）：条件成立才画，放不下不画。返回下一行的 y。
     *  Precondition warnings <b>compressed into one line</b> (the 240-px-tall idle layout has
     *  room for exactly one row, and with both conditions true the second must not vanish
     *  silently): drawn only when a condition holds and only if there is room. Returns the
     *  next row's y. 判定与日志共用 {@link PerfBenchDriver#vsyncOn()}/{@code fpsCapped()} 单源。 */
    private int renderPerfWarnings(GuiGraphics g, Font f, int x0, int w, int y) {
        boolean vsync = PerfBenchDriver.vsyncOn();
        boolean capped = PerfBenchDriver.fpsCapped();
        String msg = null;
        if (vsync && capped) msg = I18n.get("gui.create_schematic_compute.perfbench.warn_pre");
        else if (vsync) msg = I18n.get("gui.create_schematic_compute.perfbench.warn_vsync");
        else if (capped) msg = I18n.get("gui.create_schematic_compute.perfbench.warn_fps",
            PerfBenchDriver.fpsCap());
        if (msg == null) return y;
        return drawWrapped(g, f, msg, x0, y, w, 0xFFFFAA44);
    }

    /** 评分卡警告区（**最多两行**）：第 1 行 = 合并的 VSync / 帧率前置条件警告（现有单源
     *  判定），第 2 行 = 本轮测中曾失焦（{@link PerfBenchDriver#lastFocusLost()}）。
     *  240 高面板的警告区 = 186–206 两行；每行按面板宽截断、放不下不画，绝不溢出
     *  {@link #perfBottom()}。
     *  Scorecard warning area (<b>at most two rows</b>): row 1 = the merged VSync / frame-cap
     *  precondition warning (the existing single-source checks), row 2 = the last round lost
     *  window focus ({@link PerfBenchDriver#lastFocusLost()}). In a 240-px-tall panel the area is
     *  186–206 (two rows); each row truncates to the panel width and is skipped when there is no
     *  room, never overflowing {@link #perfBottom()}. */
    private void renderPerfResultWarnings(GuiGraphics g, Font f, int x0, int w, int y,
                                          PerfBenchDriver b) {
        boolean vsync = PerfBenchDriver.vsyncOn();
        boolean capped = PerfBenchDriver.fpsCapped();
        String pre = null;
        if (vsync && capped) pre = I18n.get("gui.create_schematic_compute.perfbench.warn_pre");
        else if (vsync) pre = I18n.get("gui.create_schematic_compute.perfbench.warn_vsync");
        else if (capped) pre = I18n.get("gui.create_schematic_compute.perfbench.warn_fps",
            PerfBenchDriver.fpsCap());
        int bottom = perfBottom();
        if (pre != null) {
            if (y + PERF_ROW_H > bottom) return;
            g.drawString(f, f.plainSubstrByWidth(pre, w), x0, y, 0xFFFFAA44, false);
            y += PERF_ROW_H;
        }
        if (b.lastFocusLost()) {
            if (y + PERF_ROW_H > bottom) return;
            String focus = I18n.get("gui.create_schematic_compute.perfbench.warn_focus");
            g.drawString(f, f.plainSubstrByWidth(focus, w), x0, y, 0xFFFFAA44, false);
        }
    }

    /** 状态机总入口：运行中 → 进度；结果页显示中 → 结果页；否则运行按钮 + 「已取消」行 +
     *  前置条件警告 + 说明（警告优先于说明：240 高的小窗里说明可以被截断，警告要尽量露出）。
     *  按钮文案与高亮都在这里按状态取。
     *  State-machine entry: running → progress; results page shown → results page; otherwise
     *  the run button + cancelled line + precondition warnings + description (warnings rank
     *  above the description: in a short window the description may be truncated, but the
     *  warnings should stay visible as far as possible). The button label and highlight are
     *  chosen by state here. */
    private void renderPerfBenchBlock(GuiGraphics g, int mx, int my) {
        var mc = Minecraft.getInstance();
        var b = ed.perfBench;
        boolean running = b.isRunning();
        boolean hasResults = b.hasLastResults();
        int[] run = perfRunBtnRect();
        boolean hover = inRect(run, mx, my);
        String runLabel = running ? I18n.get("gui.create_schematic_compute.perfbench.stop")
            : (hasResults || b.lastAborted()
                ? I18n.get("gui.create_schematic_compute.perfbench.rerun")
                : I18n.get("gui.create_schematic_compute.perfbench.run"));
        // 运行中按钮高亮：运镜期间侧栏已被隐藏（取消走 Esc），此处只是「若侧栏可见」的兜底
        // 状态表达，不承担取消入口（{@link #perfTestClick} 同样保留但不再可命中）。
        // The button is highlighted while running: the sidebar is hidden during the cinematic
        // run (Esc cancels), so this is only a fallback state display for a visible sidebar and
        // carries no cancel entry ({@link #perfTestClick} is kept but can no longer hit).
        g.fill(run[0], run[1], run[0] + run[2], run[1] + run[3],
            running ? NodeRenderer.withAlpha(NodeRenderer.ACC(), 0x44)
                    : (hover ? NodeRenderer.HOV() : NodeRenderer.withAlpha(NodeRenderer.ACC(), 0x1C)));
        g.renderOutline(run[0], run[1], run[2], run[3],
            running ? NodeRenderer.ACC() : NodeRenderer.CSB());
        g.drawString(mc.font, runLabel, run[0] + (run[2] - mc.font.width(runLabel)) / 2,
            run[1] + (PERF_BTN_H - 8) / 2,
            (running || hover) ? 0xFFFFFFFF : 0xFFDDDDDD, false);

        if (running) { renderPerfRunning(g, mc.font, b, perfBodyY()); return; }
        // 结果页只在「性能页面激活」且未被收起时画；被收起后回到读数态（结果仍保留）。
        // The results page draws only while the perf page owns the panel and was not
        // dismissed; once dismissed this is the readings layout again (results stay).
        if (hasResults && !perfPageDismissed) { renderPerfFinished(g, mc.font, mx, my, b); return; }
        int[] p = panelRect();
        int x0 = p[0] + 8, w = PANEL_W - 16;
        int y = perfBodyY();
        // 警告先占行（240 高时 idle 只有一行位置：前置条件比「已取消」状态更可操作；
        // 无警告时「已取消」行才显示）。
        // Warnings get the row first (the 240-px idle layout has exactly one row: the
        // precondition beats the "Cancelled" status in actionability; without warnings the
        // cancelled line shows).
        y = renderPerfWarnings(g, mc.font, x0, w, y);
        if (b.lastAborted() && y + PERF_ROW_H <= perfBottom()) {
            g.drawString(mc.font, I18n.get("gui.create_schematic_compute.perfbench.aborted"),
                x0, y, 0xFFFF8888, false);
            y += 12;
        }
        renderPerfDescLines(g, mc.font, x0, w, y);
    }

    /** 「返回监视」按钮是否可见（渲染与命中同源）：有结果、未运行、结果页正显示。
     *  Whether the "Back" button is visible (shared by render + hit): results present, not
     *  running, and the results page is currently shown. */
    private boolean perfBackVisible() {
        return ed.perfBench.hasLastResults()
            && !ed.perfBench.isRunning()
            && !perfPageDismissed;
    }

    /** 「返回监视」按钮矩形：右对齐在面板标题行（文字画在 y=p[1]+8）；渲染与命中同用。
     *  "Back" button rect: right-aligned on the panel title row (the label is drawn at
     *  y = p[1]+8); shared by render + hit. */
    int[] perfBackBtnRect() {
        int[] p = panelRect();
        var mc = Minecraft.getInstance();
        String label = I18n.get("gui.create_schematic_compute.perfbench.back");
        int w = Math.max(36, mc.font.width(label) + 10);
        return new int[]{p[0] + PANEL_W - 8 - w, p[1] + 6, w, 12};
    }

    /** 画「返回监视」：标题行右侧的小号描边按钮，点击把面板还给读数区（结果保留在 driver，
     *  可再次运行覆盖）。/ Draw "Back": a small outlined button at the title row's right edge;
     *  clicking hands the panel back to the readings (results stay in the driver and a new run
     *  overwrites them). */
    private void drawPerfBackButton(GuiGraphics g, int mx, int my) {
        var mc = Minecraft.getInstance();
        int[] r = perfBackBtnRect();
        boolean hover = inRect(r, mx, my);
        g.fill(r[0], r[1], r[0] + r[2], r[1] + r[3],
            hover ? NodeRenderer.HOV() : NodeRenderer.withAlpha(NodeRenderer.ACC(), 0x1C));
        g.renderOutline(r[0], r[1], r[2], r[3], NodeRenderer.CSB());
        String label = I18n.get("gui.create_schematic_compute.perfbench.back");
        g.drawString(mc.font, label, r[0] + (r[2] - mc.font.width(label)) / 2, r[1] + 2,
            hover ? 0xFFFFFFFF : 0xFFDDDDDD, false);
    }

    /** 复制 TSV 到剪贴板并亮起「已复制」约 1.5s。/ Copy the TSV to the clipboard and light
     *  "Copied" for ~1.5s. */
    private void perfCopy() {
        Minecraft.getInstance().keyboardHandler.setClipboard(
            PerfBenchmark.toTsv(ed.perfBench.results()));
        perfCopiedUntil = System.currentTimeMillis() + 1500;
    }

    // ── 终端控制台面板 / terminal console panel ──

    /** 输出区滚动偏移（0 = 贴底跟新行）。输入行与输出环都住在
     *  {@code ed.console.core}（第十二轮：控制台整块搬进侧栏，`/` 叠加层退役）。
     *  The output scroll offset (0 = pinned to the bottom, following new lines). The input
     *  row and the output ring live in {@code ed.console.core} (round 12: the console moved
     *  into the sidebar, the "/" overlay retired). */
    private int consoleScroll = 0;

    /** 终端输入行矩形（渲染与命中同源，挂在面板底部）。/ The input-row rect (render + hit
     *  single source, docked at the panel's bottom). */
    private int[] inputRowRect() {
        int[] p = panelRect();
        return new int[]{p[0] + 8, p[1] + p[3] - 22, p[2] - 16, 16};
    }

    /** 终端输入行是否聚焦（聚焦时编辑器守卫链把键交给控制台核心）。
     *  Whether the terminal input row has focus (the editor guard chain hands keys to the
     *  console core while it does). */
    boolean terminalFocused() { return ed.console.core.isFocused(); }

    /** 聚焦终端输入行（控制台核心清其它编辑框焦点 + 首次提示）。
     *  Focus the terminal input row (the console core clears other edit boxes + first hint). */
    void focusTerminal() { ed.console.core.focus(); }

    /** 释放终端输入行焦点（面板收起 / 画布点击时调用）。 / Release the terminal input focus
     *  (called when the panel closes / the canvas is clicked). */
    void unfocusTerminal() { ed.console.core.blur(); }

    /** 「终端」面板：标题 + 输出区（新行沉底、滚轮翻历史、超宽截断）+ 底部输入行。
     *  输出 = CSC 命令回执（本地回显 + 服务端行），输入行走服务端命令（客户端零文法）。
     *  "Terminal" panel: title + output area (newest at bottom, wheel through history,
     *  overlong lines truncated) + the input row at the bottom. Output = CSC command replies
     *  (local echo + server lines); the input row speaks the server-defined command grammar
     *  (zero grammar client-side). */
    private void renderTerminalPanel(GuiGraphics g, int mx, int my) {
        var mc = Minecraft.getInstance();
        var core = ed.console.core;
        int[] p = panelRect();
        g.fill(p[0], p[1], p[0] + p[2], p[1] + p[3], NodeRenderer.withAlpha(NodeRenderer.PBG(), 0xEE));
        g.renderOutline(p[0], p[1], p[2], p[3], NodeRenderer.CSB());
        g.drawString(mc.font, "§l" + I18n.get("gui.create_schematic_compute.sidebar.terminal"),
            p[0] + 8, p[1] + 8, NodeRenderer.CCT(), false);

        int[] ir = inputRowRect();
        int top = p[1] + 26, bottom = ir[1] - 6, rowH = 10;
        int rows = Math.max(0, (bottom - top) / rowH);
        var lines = core.outputSnapshot();
        int maxScroll = Math.max(0, lines.size() - rows);
        if (consoleScroll > maxScroll) consoleScroll = maxScroll;
        if (consoleScroll < 0) consoleScroll = 0;
        for (int i = 0; i < rows; i++) {
            int idx = lines.size() - 1 - consoleScroll - i;
            if (idx < 0) break;
            String s = lines.get(idx);
            g.drawString(mc.font, mc.font.plainSubstrByWidth(s, ir[2]), p[0] + 8, top + i * rowH, 0xFFCCCCCC, false);
        }
        g.fill(ir[0], ir[1], ir[0] + ir[2], ir[1] + ir[3], 0xFF1A1814);
        g.renderOutline(ir[0], ir[1], ir[2], ir[3], core.isFocused() ? NodeRenderer.ACC() : 0xFF5A4D3A);
        // 输入行 + 插入符（聚焦时半秒闪烁；超宽按可见宽度截断，插入符越界不画）。
        // Input row + caret (half-second blink while focused; overlong text truncates to the
        // visible width and an off-panel caret is not drawn).
        String in = core.inputLine();
        int caret = core.caretIndex();
        g.drawString(mc.font, mc.font.plainSubstrByWidth("> " + in, ir[2] - 8), ir[0] + 4, ir[1] + 4, 0xFFCCCCCC, false);
        if (core.isFocused() && (System.currentTimeMillis() / 500) % 2 == 0) {
            int cx = ir[0] + 4 + mc.font.width(in.substring(0, Math.min(caret, in.length()))) + mc.font.width("> ");
            if (cx < ir[0] + ir[2] - 3) g.fill(cx, ir[1] + 4, cx + 1, ir[1] + 12, 0xFFCCCCCC);
        }
        if (core.isAwaitingResponse()) {
            String wait = "…";
            g.drawString(mc.font, wait, ir[0] + ir[2] - 4 - mc.font.width(wait), ir[1] + 4, 0xFFCCCCCC, false);
        }
    }

    // ── 输入 / input ──

    /** 命中侧边栏则消费（图标条 / 图面板 / 钉住菜单）。
     *  Consume when the click lands on the sidebar (rail / graph panel / pinned menu). */
    boolean mouseClicked(double mx, double my, int btn) {
        List<RailItem> hits = railItems();
        hits.add(RailItem.SETTINGS);
        for (RailItem k : hits) {
            int[] r = itemRect(k);
            if (mx >= r[0] && mx <= r[0] + r[2] && my >= r[1] && my <= r[1] + r[3]) {
                pressedItem = k; pressedAt = System.currentTimeMillis(); // 弹出回弹 / pop feedback
                switch (k) {
                    case EXPAND -> railExpanded = !railExpanded; // 只调图标条宽度 / width toggle only
                    case NODES -> {
                        closeBookmarksFlyout();
                        setSection(open == Section.NODES ? Section.NONE : Section.NODES);
                    }
                    case GRAPH -> {
                        closeBookmarksFlyout();
                        setSection(open == Section.GRAPH ? Section.NONE : Section.GRAPH);
                    }
                    case BOOKMARKS -> {
                        boolean opening = !ed.viewBookmarks.panelVisible();
                        if (opening) setSection(Section.NONE); // 单浮窗：开书签先收板块
                        if (opening) flyoutOpenedAt = System.currentTimeMillis(); // 弹出动画 / pop animation
                        ed.viewBookmarks.togglePanel();
                    }
                    case SNAP -> {
                        ed.gridSnapEnabled = !ed.gridSnapEnabled;
                        NodeRenderer.saveGridSnap(ed.gridSnapEnabled);
                    }
                    case TBAR -> NodeRenderer.toggleToolbarBottom();
                    case ENCAP -> {
                        closeBookmarksFlyout();
                        setSection(open == Section.FILES ? Section.NONE : Section.FILES);
                    }
                    case MONITOR -> {
                        closeBookmarksFlyout();
                        setSection(open == Section.MONITOR ? Section.NONE : Section.MONITOR);
                    }
                    case TERMINAL -> {
                        closeBookmarksFlyout();
                        boolean opening = open != Section.TERMINAL;
                        setSection(opening ? Section.TERMINAL : Section.NONE);
                        // 开面板即聚焦输入行（终端式）；收起时释放焦点。
                        // Opening focuses the input row (terminal-style); closing blurs it.
                        if (opening) focusTerminal();
                    }
                    case SETTINGS -> ed.openSettingsFromChrome();
                }
                return true;
            }
        }
        if (open == Section.NODES && ed.renderer.isMenuHit(mx, my)) {
            ed.tryAddMenuClick(mx, my, btn, ed.getGraph());
            return true;
        }
        if (open == Section.GRAPH) {
            int[] p = panelRect();
            if (mx >= p[0] && mx <= p[0] + p[2] && my >= p[1] && my <= p[1] + p[3]) {
                if (!ed.clickGraphPanelBody(mx, my, btn)) ed.unfocusNameEdit();
                return true;
            }
        }
        if (open == Section.FILES) {
            // 占位面板：只吞点击，按钮暂不接行为。/ Placeholder: swallow clicks; buttons inert.
            int[] p = panelRect();
            if (mx >= p[0] && mx <= p[0] + p[2] && my >= p[1] && my <= p[1] + p[3]) return true;
        }
        if (open == Section.MONITOR) {
            // 运行 / 重跑按钮始终可按（矩形随页面状态动态：性能页贴顶、读数区下方）。
            // 新一轮入口一律清掉收起态，跑完自动回到结果页。
            // The run/rerun button is always clickable (its rect follows the page state: panel
            // top on the perf page, below the readings otherwise). Every new-round entry
            // clears the dismissed flag, so a finished run lands on the results page.
            if (inRect(perfRunBtnRect(), mx, my)) {
                perfPageDismissed = false;
                if (ed.perfBench.isRunning()) ed.perfBench.cancel();
                else ed.perfBench.start();
                return true;
            }
            // 返回监视：有结果、未运行、结果页显示中 → 把面板还给读数区（结果仍保留）。
            // Back: results present, not running, results page shown → hand the panel back to
            // the readings (the results stay).
            if (perfBackVisible() && inRect(perfBackBtnRect(), mx, my)) {
                perfPageDismissed = true;
                return true;
            }
            // 复制按钮：仅在性能页面激活、有结果且整块放得下时命中。
            // Copy button: hit only while the perf page owns the panel, results exist and the
            // whole rect fits.
            if (perfPageActive() && ed.perfBench.hasLastResults() && perfCopyVisible()
                && inRect(perfCopyBtnRect(), mx, my)) {
                perfCopy();
                return true;
            }
            int[] p = panelRect();
            if (mx >= p[0] && mx <= p[0] + p[2] && my >= p[1] && my <= p[1] + p[3]) return true;
        }
        if (open == Section.TERMINAL) {
            int[] p = panelRect();
            if (mx >= p[0] && mx <= p[0] + p[2] && my >= p[1] && my <= p[1] + p[3]) {
                // 点面板任意位置都聚焦输入行（终端式：输出区点击也直接可打字）。
                // Any click inside the panel focuses the input row (terminal-style: clicking
                // the output area starts typing too).
                focusTerminal();
                return true;
            }
        }
        return false;
    }

    /**
     * 运行中的点击：屏幕在测试期间把输入全部交给这里 —— 只有「取消测试」按钮矩形算命中
     * （命中即取消并返回 true），其余坐标一律返回 false（屏幕无论如何都会吞掉点击）。
     * A click during a run: the screen hands all input here — only the cancel button's rect
     * counts as a hit (cancels and returns true); every other point returns false (the screen
     * swallows the click regardless).
     */
    boolean perfTestClick(double mx, double my, int btn) {
        if (!ed.perfBench.isRunning()) return false;
        if (inRect(perfRunBtnRect(), mx, my)) {
            ed.perfBench.cancel();
            return true;
        }
        return false;
    }

    /** 钉住菜单上的滚轮 → 菜单滚动（画布缩放不受影响）。
     *  Wheel over the pinned menu scrolls the menu (canvas zoom stays unaffected). */
    boolean mouseScrolled(double mx, double my, double sy) {
        if (open == Section.NODES && ed.renderer.isMenuHit(mx, my)) {
            ed.renderer.scrollMenu((float) (-sy * 14));
            return true;
        }
        if (open == Section.TERMINAL) {
            // 终端输出区滚轮翻历史（精确钳制在渲染帧做）/ wheel over the console reviews
            // history (exact clamping happens on the render frame)
            int[] p = panelRect();
            if (mx >= p[0] && mx <= p[0] + p[2] && my >= p[1] && my <= p[1] + p[3]) {
                consoleScroll += sy > 0 ? 3 : -3;
                return true;
            }
        }
        return false;
    }
}
