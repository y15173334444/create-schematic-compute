package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.EditorTheme;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeCategory;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * 添加节点菜单：**节点预览磁贴** + 分类列表 + 搜索框 + 滚动条 + 双列布局开关
 * （自 {@link NodeRenderer} 拆分，docs/gui-decomposition-plan.md 步骤 5 第一刀）。
 * The add-node menu: **node-preview tiles** + category list + search box + scrollbar +
 * two-column toggle, split out of {@link NodeRenderer} (roadmap step 5, first cut).
 *
 * <p><b>布局单源</b>：条目高度、列位、磁贴矩形只在 {@link #buildLayout} 里算一次，
 * 渲染 / 分类折叠命中 / 拖拽起手命中（{@link #libraryHit}）都读同一份结果——预览磁贴是
 * 变高的（预览缩放按节点体型拟合），此前「高度预计算 / 条目循环」两份手工同步的写法
 * 在变高布局下必然游标错位（(c)1 家族）。<b>单一来源</b>：entry heights, columns and
 * tile rects are computed once in {@link #buildLayout}; rendering, category toggles and the
 * drag-start hit ({@link #libraryHit}) all read that one result. Preview tiles have variable
 * heights (the preview zoom fits each node's shape), so the old hand-synced
 * "height precompute / entry loop" pair would drift — the (c)1 cursor-misalignment family.</p>
 *
 * <p>磁贴 = 缩小版节点本体（{@link NodeRenderer#renderPreviewNodes}，与设置页色板预览同一条
 * 绘制路径）+ 底部名称标签。拖动起手时把磁贴的预览缩放与屏幕原点交给
 * {@link NodeLibraryDrag}，虚影与落点缩放都以它为准。
 * A tile is the node body rendered small ({@link NodeRenderer#renderPreviewNodes}, the same
 * draw path as the settings palette preview) plus a name label underneath. On drag start the
 * tile's preview zoom and screen origin go to {@link NodeLibraryDrag}, which keeps the ghost
 * and the drop animation at exactly the preview size.</p>
 */
final class NodeAddMenu {
    boolean spectator;

    private final Screen screen;

    NodeAddMenu(Screen screen) { this.screen = screen; }

    /** 分类表唯一真相源在 {@link NodeCategory}（graph 包），此处只做渲染。
     *  Category table lives in {@link NodeCategory}; this class only renders it. */
    private static final NodeCategory[] CATEGORIES = NodeCategory.values();
    private final Map<Integer, Boolean> catExpanded = new HashMap<>();
    private float menuRX, menuRY;
    private java.util.function.Predicate<NodeType> currentFilter = null;
    /** 最近一帧的**外部**过滤器（宿主能力过滤；不含搜索文本）——命中重建布局时与渲染
     *  同口径（CUSTOM 准入门认它，不认带搜索文本的组合谓词）。
     *  The last frame's **external** filter (host capability filter; no search text) — hit
     *  rebuilds use it so they match the render (the CUSTOM admission gate honours it, not
     *  the search-text-combined predicate). */
    private java.util.function.Predicate<NodeType> lastExternalFilter = null;
    /** 本帧悬停的自定义节点 id（hovered = CUSTOM 哨兵时有效；GraphEditor 取它构造
     *  携带 customNodeId 的建点 op）。/ This frame's hovered custom node id (valid while
     *  hovered is the CUSTOM sentinel; GraphEditor reads it to build the id-carrying add op). */
    private String hoveredCustomId;
    /** D5 名单制宿主键（GraphEditor 经 setRosterHost 注入 = 宿主 allowance.hostKey()）。
     *  null/blank = 空名单（默认拒绝：CUSTOM 段不展开任何 id）。
     *  The D5 roster host key (injected by the GraphEditor from the host allowance's
     *  hostKey()). null/blank = an empty roster (default-deny: the CUSTOM section
     *  expands nothing). */
    private String rosterHost = null;
    private final java.util.Comparator<String> customTitleOrder =
        java.util.Comparator.comparing(id -> {
            var s = io.github.y15173334444.create_schematic_compute.graph.CustomNodeRegistry.get(id);
            return s != null ? s.title() : id;
        });
    // —— 滚动+搜索字段 / scroll + search fields ——
    private float menuW = 0;
    private float menuScrollOff = 0;
    private int menuTotalH = 0;       // 列表总高（不含封顶）/ total list height (uncapped)
    private int menuMaxH = 0;         // 封顶后的可见高度 / capped visible height
    private String menuSearchText = "";
    private boolean menuSearchFocused = false;
    /** 手动双列布局开关：开启后所有展开分类与搜索列表均按双列渲染（默认单列）。
     *  Manual two-column layout toggle: when on, every expanded category AND the search list render in two
     *  columns (default off — single column). */
    private boolean menuTwoColumns = false;
    private static final int TOP_H = 34;   // 标题(18) + 搜索框(16) 固定不滚动区 / fixed non-scroll area
    private static final int SCROLLBAR_W = 6;
    /** 分类标题行高 / category-header row height */
    private static final int CH = 16;
    /** 单列内容宽（磁贴左缘 8、右缘 4 与旧列表同口径）/ one column's content width */
    private static final int COL_W = 144;
    /** 磁贴左缘缩进（旧条目 ix = menuRX + 8 + col*colW）/ tile left inset (old item x) */
    private static final int TILE_INSET = 8;
    private static final int TILE_W = COL_W - 4;
    private static final int TILE_PAD = 3;
    /** 磁贴底部名称标签高 / name-label height under the preview */
    private static final int LABEL_H = 11;
    /** 预览框最大高 / maximum preview-box height */
    static final float PREVIEW_MAX_H = 42f;
    /** 预览框最大宽（列宽减去两侧内缩）/ maximum preview-box width (column minus insets) */
    static final int PREVIEW_MAX_W = TILE_W - 10;
    /** 预览最大缩放（0.9 时标题仍可辨认；宽体节点按列宽自动降档）。
     *  Maximum preview zoom (titles stay legible at 0.9; wide nodes auto-shrink to the column). */
    private static final float PREVIEW_MAX_ZOOM = 0.9f;
    /** 紧凑列表行高（浮动添加菜单；与预览磁贴批之前的旧菜单一致）。
     *  Compact list row height (the floating add menu; matches the pre-tile menu). */
    private static final int ROW_H = 14;
    /** 浮动菜单拖出建点时的默认虚影缩放（列表行没有预览尺寸可继承）。
     *  Default ghost zoom when dragging out of the floating menu (a list row has no
     *  preview size to inherit). */
    private static final float LIST_DRAG_ZOOM = 0.6f;
    /** 最近一帧的呈现模式：true = 预览磁贴（侧栏钉住），false = 紧凑文字列表（浮动菜单）。
     *  命中重建布局时必须与渲染同模式。
     *  The last frame's presentation: true = preview tiles (pinned sidebar), false =
     *  compact text list (floating menu). Hit rebuilds must use the same mode as the render. */
    private boolean lastPreviews = false;

    /** 预览磁贴的缩小节点（每类型/自定义 id 一枚，懒构造；只读绘制，不入图）。
     *  Miniature nodes for the tiles (one per type/custom id, lazily built; drawn read-only,
     *  never inserted into a graph). */
    private final Map<String, GraphNode> previewNodes = new HashMap<>();

    // ══════════════ 布局模型 / layout model ══════════════

    /** 一个库条目：类型 + 可选的 CUSTOM id + 名称。 / One library item. */
    record Entry(NodeType type, String customId, String label) {}

    /** 分类标题（分类索引用于折叠命中）。/ A category header (the index drives the toggle). */
    record PlacedHeader(int categoryIndex, float x, float y, float w, float h, String title) {}

    /** 落位条目：x/y 为**面板相对**坐标，y 相对列表顶端（滚动前）。
     *  A placed entry: x/y are panel-relative; y is relative to the list top (pre-scroll). */
    record PlacedEntry(NodeType type, String customId, String label,
                       float x, float y, float w, float h, float previewZoom,
                       float previewW, float previewH) {}

    /** 布局结果（渲染 / 折叠命中 / 拖拽起手共读）。 / Layout result shared by render, toggle hits and drag-start hits. */
    record Layout(List<PlacedHeader> headers, List<PlacedEntry> entries, int columns, int width, int contentH) {}

    /** 拖拽起手命中：类型 + 预览缩放 + 预览框屏幕原点。 / Drag-start hit: type, preview zoom and the preview box's screen origin. */
    record LibraryHit(NodeType type, String customId, float previewZoom, float previewX, float previewY) {}

    // ══════════════ 渲染 / render ══════════════

    NodeType renderAddNodeMenu(GuiGraphics g, float menuX, float menuY, int mx, int my) {
        return renderAddNodeMenu(g, menuX, menuY, mx, my, null, 0f, false);
    }

    NodeType renderAddNodeMenu(GuiGraphics g, float menuX, float menuY, int mx, int my, java.util.function.Predicate<NodeType> filter) {
        return renderAddNodeMenu(g, menuX, menuY, mx, my, filter, 0f, false);
    }

    /** 注入宿主键（菜单 CUSTOM 段按 {@code CustomNodeRoster.forHost} 过滤；D5 默认拒绝）。
     *  Inject the host key (the menu's CUSTOM section filters through
     *  {@code CustomNodeRoster.forHost}; D5 default-deny). */
    public void setRosterHost(String hostKey) { this.rosterHost = hostKey; }

    /** D5 名单 ∩ 注册表：本宿主可展开的自定义 id（快照）。菜单三处——高度预计算
     *  （visibleCount）/ 条目循环 / 搜索命中——同源取此列表，防 (c)1 同型的游标错位
     *  （高度数 ≠ 条目数 = 网格越界家族）。空 hostKey = 空集。
     *  D5 roster ∩ registry: the custom ids expandable on this host (a snapshot). All
     *  three menu sites — the height precompute (visibleCount) / the entry loops / the
     *  search hits — read this one list, guarding the (c)1 family of cursor misalignment
     *  (height count ≠ entry count = grid overrun). Empty hostKey = empty set. */
    private List<String> rosteredCustomIds() {
        var roster = io.github.y15173334444.create_schematic_compute.graph.CustomNodeRoster.forHost(rosterHost);
        if (roster.isEmpty()) return List.of();
        var out = new ArrayList<String>();
        for (String id : io.github.y15173334444.create_schematic_compute.graph.CustomNodeRegistry.registeredIds())
            if (roster.contains(id)) out.add(id);
        return out;
    }

    private int visibleCount(NodeCategory cat, Predicate<NodeType> filter) {
        if (cat == NodeCategory.CUSTOM)
            return (filter == null || filter.test(NodeType.CUSTOM))
                ? rosteredCustomIds().size() : 0;
        int n = 0;
        for (var nt : cat.types) if (filter == null || filter.test(nt)) n++;
        return n;
    }

    /** 门面：本帧悬停的自定义节点 id（无 = null）。/ facade: this frame's hovered custom id (null when none). */
    String lastCustomMenuId() { return hoveredCustomId; }

    /** CUSTOM 类的条目数：准入门过 + 按**标题**命中搜索（哨兵 i18n 名不做门——审查批
     *  (c)1：以哨兵名判命中会把标题搜索误杀）。空查询恒过。
     *  The CUSTOM category's entry count: past the admission gate AND hit by the search
     *  on the *title* (the sentinel's i18n name never gates — review (c)1: gating on it
     *  killed title searches). An empty query always passes. */
    private int customAdmittedCount(Predicate<NodeType> rawFilter) {
        if (rawFilter != null && !rawFilter.test(NodeType.CUSTOM)) return 0;
        String lq = menuSearchText.toLowerCase();
        int n = 0;
        for (String id : rosteredCustomIds()) {
            var spec = io.github.y15173334444.create_schematic_compute.graph.CustomNodeRegistry.get(id);
            if (spec != null && spec.title().toLowerCase().contains(lq)) n++;
        }
        return n;
    }

    /** 搜索命中的自定义 id（标题过滤 + 标题排序；准入门 = 宿主 filter 过 CUSTOM 哨兵，
     *  与搜索文本解耦——审查批 (c)1）。/ Search-hit custom ids (title-filtered and
     *  title-sorted; admission = the host filter passing the CUSTOM sentinel, decoupled
     *  from the search text — review (c)1). */
    private List<String> searchHitCustomIds(Predicate<NodeType> rawFilter) {
        var out = new ArrayList<String>();
        if (rawFilter != null && !rawFilter.test(NodeType.CUSTOM)) return out;
        String lq = menuSearchText.toLowerCase();
        for (String id : rosteredCustomIds()) {
            var spec = io.github.y15173334444.create_schematic_compute.graph.CustomNodeRegistry.get(id);
            if (spec != null && spec.title().toLowerCase().contains(lq)) out.add(id);
        }
        out.sort(customTitleOrder);
        return out;
    }

    /** 当前生效列数：手动双列开关开启时全部分类双列，否则单列。
     *  Effective column count: two columns for every category while the manual toggle is on, otherwise one. */
    private int effectiveCols() { return menuTwoColumns ? 2 : 1; }

    /** 弹出动画入口：visualDx 在屏幕钳制之后施加到 menuRX（画、裁剪、命中一起动）。
     *  Pop-animation entry: visualDx is applied to menuRX after the screen clamp (draw,
     *  scissor and hit-testing move together). */
    NodeType renderAddNodeMenu(GuiGraphics g, float menuX, float menuY, int mx, int my, Predicate<NodeType> filter, float visualDx) {
        return renderAddNodeMenu(g, menuX, menuY, mx, my, filter, visualDx, false);
    }

    /** 渲染入口（previews = 侧栏钉住节点库的预览磁贴；false = 浮动添加菜单的紧凑列表）。
     *  Render entry (previews = the pinned sidebar library's preview tiles; false = the
     *  floating add menu's compact list). */
    NodeType renderAddNodeMenu(GuiGraphics g, float menuX, float menuY, int mx, int my, Predicate<NodeType> filter,
                               float visualDx, boolean previews) {
        lastPreviews = previews;
        // D: 组合外部 filter + 搜索文本 / combine external filter + search text
        Predicate<NodeType> combined = nt -> {
            if (filter != null && !filter.test(nt)) return false;
            if (menuSearchText.isEmpty()) return true;
            String q = menuSearchText.toLowerCase();
            return I18n.get(nt.displayName).toLowerCase().contains(q);
        };
        currentFilter = combined;
        lastExternalFilter = filter;

        boolean searching = !menuSearchText.isEmpty();
        // 布局先算（只依赖展开态/搜索/列开关），再按它定面板高度与钳制。
        // Layout first (depends only on expansion/search/columns), then clamp against it.
        Layout layout = buildLayout(searching, filter, combined, previews);
        menuW = layout.width();
        int totalH = TOP_H + layout.contentH();
        // A: 真实高度封顶 / height cap
        int maxH = Math.min(totalH, screen.height - 12);
        menuTotalH = totalH; menuMaxH = maxH;
        menuScrollOff = Math.max(0, Math.min(menuScrollOff, totalH - maxH));
        menuRX = Math.max(0, Math.min(menuX, screen.width - menuW));
        menuRY = Math.max(0, Math.min(menuY, screen.height - maxH));
        // 弹出动画偏移：钳制之后施加（钳制不会吃掉滑出），画、裁剪、命中一起动。
        // Pop-animation offset: applied after the clamp (so the clamp doesn't eat the
        // slide); draw, scissor and hit-testing move together.
        menuRX += visualDx;

        // 面板框（固定 maxH 高）/ panel frame (fixed maxH height)
        g.fill((int)menuRX, (int)menuRY, (int)(menuRX + menuW), (int)(menuRY + maxH), NodeRenderer.PBG());
        g.renderOutline((int)menuRX, (int)menuRY, (int)menuW, maxH, NodeRenderer.CSB());
        g.renderOutline((int)menuRX + 1, (int)menuRY + 1, (int)menuW - 2, maxH - 2, NodeRenderer.PINS());

        // —— 固定顶部区（标题 + 搜索框，不滚动）/ fixed top area (title + search, non-scrolling) ——
        drawStr(g, "§l" + I18n.get("gui.create_schematic_compute.nodes"), menuRX + 6, menuRY + 4, NodeRenderer.CCT());
        // D: 搜索框 / search box
        int sbX = (int)menuRX + 6, sbY = (int)menuRY + 18, sbW = (int)menuW - 12, sbH = 12;
        g.fill(sbX, sbY, sbX + sbW, sbY + sbH, NodeRenderer.PINS());
        g.renderOutline(sbX, sbY, sbW, sbH, menuSearchFocused ? NodeRenderer.ACC() : NodeRenderer.PBR());
        String shown = menuSearchText.isEmpty()
            ? I18n.get("gui.create_schematic_compute.search_hint")
            : menuSearchText + (menuSearchFocused && (System.currentTimeMillis() / 500 % 2 == 0) ? "_" : "");
        drawStr(g, shown, sbX + 3, sbY + 2, menuSearchText.isEmpty() ? EditorTheme.get().textDisabled() : NodeRenderer.CMN());

        // —— 双列切换按钮（标题行右侧，双语文本标签，显示当前状态）/ two-column toggle button (title row right, bilingual label showing current state) ——
        String colsLabel = columnsLabel();
        int[] tb = columnsButtonRect();
        boolean tbHover = mx >= tb[0] && mx <= tb[0] + tb[2] && my >= tb[1] && my <= tb[1] + tb[3];
        g.fill(tb[0], tb[1], tb[0] + tb[2], tb[1] + tb[3], tbHover ? NodeRenderer.HOV() : NodeRenderer.PINS());
        // 开启（双列）时金色边框高亮 / gold border while two-column mode is active
        g.renderOutline(tb[0], tb[1], tb[2], tb[3], menuTwoColumns ? NodeRenderer.ACC() : NodeRenderer.PBR());
        drawStr(g, colsLabel, tb[0] + 5, tb[1] + 2,
            menuTwoColumns ? NodeRenderer.ACC() : EditorTheme.get().textDisabled());

        NodeType hovered = null;
        hoveredCustomId = null;
        float listTop = menuRY + TOP_H;
        float contentTop = listTop - menuScrollOff;
        // 滚动条可见时，hover 排除滚动条区域 / exclude scrollbar from hover when visible
        float hoverRight = menuRX + menuW - (totalH > maxH ? SCROLLBAR_W + 4 : 2);
        g.enableScissor((int)menuRX, (int)listTop, (int)menuRX + (int)menuW, (int)(menuRY + maxH));
        // 分类标题 / category headers
        for (PlacedHeader hdr : layout.headers()) {
            float hy = contentTop + hdr.y();
            if (hy + CH < listTop || hy > menuRY + maxH) continue;
            boolean h = mx >= menuRX + hdr.x() && mx <= hoverRight && my >= hy && my < hy + CH;
            if (h) g.fill((int)(menuRX + hdr.x()), (int)hy, (int)hoverRight, (int)(hy + CH), NodeRenderer.HOV());
            drawStr(g, hdr.title(), menuRX + hdr.x() + 4, hy + 2,
                h ? NodeRenderer.CMH() : NodeRenderer.CCT());
        }
        // 预览磁贴 / preview tiles（只画可见段：磁贴变高，全列表逐帧绘制会白付）
        for (PlacedEntry pe : layout.entries()) {
            float ex = menuRX + pe.x();
            float ey = contentTop + pe.y();
            if (ey + pe.h() < listTop || ey > menuRY + maxH) continue;
            float right = Math.min(ex + pe.w(), hoverRight);
            // 滚动裁掉的部分不能透过搜索栏触发悬停教程。
            // A clipped tile must not trigger a tutorial through the search box.
            boolean h = my >= listTop && my < menuRY + maxH
                && mx >= ex && mx <= right && my >= ey && my < ey + pe.h();
            if (h) {
                g.fill((int)ex, (int)ey, (int)right, (int)(ey + pe.h()), NodeRenderer.HOV());
                hovered = pe.type();
                if (pe.type() == NodeType.CUSTOM) hoveredCustomId = pe.customId();
            }
            drawEntry(g, pe, ex, ey, h, previews);
        }
        g.disableScissor();

        // A: 右侧滚动条 / scrollbar
        if (totalH > maxH) {
            int trackH = maxH - TOP_H;
            int thumbH = Math.max(16, (int)((double)maxH / totalH * trackH));
            int thumbY = (int)menuRY + TOP_H + (int)((double)menuScrollOff / (totalH - maxH) * (trackH - thumbH));
            g.fill((int)(menuRX + menuW - SCROLLBAR_W - 2), thumbY,
                   (int)(menuRX + menuW - 2), thumbY + thumbH, NodeRenderer.CB());
        }
        return hovered;
    }

    /** 画一枚磁贴：垂直居中的缩小节点 + 底部名称标签。
     *  Paint one tile: a vertically centred miniature node plus a name label underneath. */
    private void drawEntry(GuiGraphics g, PlacedEntry pe, float x, float y, boolean hovered, boolean previews) {
        var font = Minecraft.getInstance().font;
        if (!previews) {
            // 浮动菜单：紧凑文字行（旧观感，无预览）。
            // Floating menu: a compact text row (the old look, no preview).
            String label = font.plainSubstrByWidth(pe.label(), Math.max(1, (int)pe.w() - 8));
            g.drawString(font, label, (int)(x + 4), (int)(y + 2),
                hovered ? NodeRenderer.CMH() : NodeRenderer.CMN(), false);
            return;
        }
        float contentH = pe.previewH() + LABEL_H;
        float padTop = Math.max(TILE_PAD, (pe.h() - contentH) / 2f);
        float px = x + (pe.w() - pe.previewW()) / 2f;
        float py = y + padTop;
        GraphNode preview = previewNode(pe.type(), pe.customId());
        float zoom = pe.previewZoom();
        NodeRenderer.renderPreviewNodes(g,
            v -> px + v * zoom, v -> py + v * zoom, zoom, List.of(preview), null, Map.of(), spectator);
        // 名称标签（磁贴内缩小字可能读不清，底部全尺寸标签是阅读面）。
        // Name label (the node's own title shrinks with the preview; this is the reading face).
        String label = font.plainSubstrByWidth(pe.label(), Math.max(1, (int)pe.w() - 8));
        g.drawString(font, label, (int)(x + 4), (int)(y + padTop + pe.previewH() + 1),
            hovered ? NodeRenderer.CMH() : NodeRenderer.CMN(), false);
    }

    // ══════════════ 布局 / layout ══════════════

    /** 唯一布局源：分类标题 + 条目（行优先、按行取最大高；双列时每行两枚）。
     *  The single layout source: headers + entries (row-major, row height = the tallest tile;
     *  two tiles per row in two-column mode). */
    private Layout buildLayout(boolean searching, Predicate<NodeType> rawFilter, Predicate<NodeType> combined, boolean previews) {
        int cols = effectiveCols();
        int width = 16 + cols * COL_W;
        var headers = new ArrayList<PlacedHeader>();
        var entries = new ArrayList<PlacedEntry>();
        float y = 0f;
        if (searching) {
            var items = new ArrayList<Entry>();
            for (var cat : CATEGORIES) {
                if (cat == NodeCategory.CUSTOM) continue;
                for (var nt : cat.types) if (combined.test(nt)) items.add(new Entry(nt, null, I18n.get(nt.displayName)));
            }
            // 相关度排序：完全命中 → 前缀命中 → 其余，再按名称（旧口径）。
            // Relevance: exact → prefix → rest, then by name (the old ordering).
            String q = menuSearchText.toLowerCase();
            items.sort((a, b) -> {
                String na = I18n.get(a.type().displayName).toLowerCase();
                String nb = I18n.get(b.type().displayName).toLowerCase();
                int scoreA = na.equals(q) ? 0 : na.startsWith(q) ? 1 : 2;
                int scoreB = nb.equals(q) ? 0 : nb.startsWith(q) ? 1 : 2;
                if (scoreA != scoreB) return Integer.compare(scoreA, scoreB);
                return na.compareTo(nb);
            });
            for (String id : searchHitCustomIds(rawFilter)) {
                var spec = io.github.y15173334444.create_schematic_compute.graph.CustomNodeRegistry.get(id);
                items.add(new Entry(NodeType.CUSTOM, id, spec != null ? spec.title() : id));
            }
            y = placeRows(items, cols, y, entries, previews);
        } else {
            for (int ci = 0; ci < CATEGORIES.length; ci++) {
                NodeCategory cat = CATEGORIES[ci];
                int vis = visibleCount(cat, combined);
                if (vis == 0) continue;
                boolean exp = catExpanded.getOrDefault(ci, false);
                headers.add(new PlacedHeader(ci, 2, y, width - 4, CH,
                    (exp ? "▼ " : "▶ ") + I18n.get(cat.langKey)));
                y += CH;
                if (!exp) continue;
                var items = new ArrayList<Entry>();
                if (cat == NodeCategory.CUSTOM) {
                    // CUSTOM 类逐注册 id 展开（标题排序；搜索过滤已并入 combined——空白搜索时全过）。
                    // The CUSTOM category expands per registered id (title-sorted; the search
                    // filter already rides `combined` and passes everything on an empty query).
                    if (combined.test(NodeType.CUSTOM)) {
                        var ids = new ArrayList<>(rosteredCustomIds());
                        ids.sort(customTitleOrder);
                        for (String id : ids) {
                            var spec = io.github.y15173334444.create_schematic_compute.graph.CustomNodeRegistry.get(id);
                            items.add(new Entry(NodeType.CUSTOM, id, spec != null ? spec.title() : id));
                        }
                    }
                } else {
                    for (var nt : cat.types) if (combined.test(nt)) items.add(new Entry(nt, null, I18n.get(nt.displayName)));
                }
                y = placeRows(items, cols, y, entries, previews);
            }
        }
        return new Layout(headers, entries, cols, width, (int)Math.ceil(y));
    }

    /** 行优先落位，返回下一行顶端。 / Place entries row-major; returns the next row's top. */
    private float placeRows(List<Entry> items, int cols, float y, List<PlacedEntry> out, boolean previews) {
        for (int i = 0; i < items.size(); i += cols) {
            int rowCount = Math.min(cols, items.size() - i);
            // 紧凑列表行高恒定；预览磁贴行高 = 本行最高磁贴。
            // Compact list rows share ROW_H; preview rows take the tallest tile in the row.
            float rowH = previews ? 0f : ROW_H;
            if (previews) for (int c = 0; c < rowCount; c++) rowH = Math.max(rowH, entryHeight(items.get(i + c)));
            for (int c = 0; c < rowCount; c++) {
                Entry e = items.get(i + c);
                float ix = TILE_INSET + c * COL_W;
                if (!previews) {
                    out.add(new PlacedEntry(e.type(), e.customId(), e.label(),
                        ix, y, TILE_W, ROW_H, 0f, 0f, 0f));
                    continue;
                }
                GraphNode preview = previewNode(e.type(), e.customId());
                float zoom = previewZoom(preview);
                float preW = NodeRenderer.nw(preview) * zoom;
                float preH = NodeRenderer.nh(preview) * zoom;
                out.add(new PlacedEntry(e.type(), e.customId(), e.label(),
                    ix, y, TILE_W, Math.max(rowH, previewH(preH)), zoom, preW, preH));
            }
            y += rowH;
        }
        return y;
    }

    /** 磁贴高 = 预览高 + 上下留白 + 标签行。 / Tile height = preview + padding + label row. */
    private float entryHeight(Entry e) {
        GraphNode preview = previewNode(e.type(), e.customId());
        float preH = NodeRenderer.nh(preview) * previewZoom(preview);
        return previewH(preH);
    }

    private static float previewH(float preH) {
        return (float)Math.ceil(preH) + TILE_PAD * 2 + LABEL_H;
    }

    /** 预览缩放（纯函数，headless 可测）：宽度按列拟合、高度封顶（宽体/多引脚节点降档，
     *  保持磁贴紧凑）。 / Preview zoom (pure, headless-testable): fits the column width and
     *  caps the height (wide / pin-heavy nodes lower the zoom so tiles stay compact). */
    static float previewZoomFor(float nodeW, float nodeH) {
        float zW = PREVIEW_MAX_W / Math.max(1f, nodeW);
        float zH = PREVIEW_MAX_H / Math.max(1f, nodeH);
        return Math.max(0.2f, Math.min(PREVIEW_MAX_ZOOM, Math.min(zW, zH)));
    }

    private static float previewZoom(GraphNode preview) {
        return previewZoomFor(NodeRenderer.nw(preview), NodeRenderer.nh(preview));
    }

    /** 缩小节点原型（懒构造；只读）。 / Miniature node prototype (lazy; read-only). */
    private GraphNode previewNode(NodeType type, String customId) {
        String key = type == NodeType.CUSTOM ? "CUSTOM|" + customId : type.name();
        return previewNodes.computeIfAbsent(key, k -> {
            var proto = new GraphNode(0, type, customId, 0f, 0f);
            // 预览不跑公式校验（drawNode 会按空脚本直接跳过；磁贴不承载求值语义）。
            // No formula validation in previews (drawNode skips an empty script; tiles
            // carry no evaluation semantics).
            if (type == NodeType.FORMULA) proto.formula = "";
            return proto;
        });
    }

    // ══════════════ 命中 / hit-testing ══════════════

    /** 拖拽起手命中：按下点落在哪枚磁贴（返回类型 + 预览缩放 + 预览框屏幕原点）。
     *  与渲染同读一次布局，命中与画不会漂移。
     *  Drag-start hit: the tile under the press point (type + preview zoom + the preview
     *  box's screen origin). It rebuilds the same layout the render uses, so hits never drift. */
    LibraryHit libraryHit(double mx, double my) {
        if (menuMaxH <= 0 || menuW <= 0) return null;
        Layout layout = buildLayout(!menuSearchText.isEmpty(), lastExternalFilter,
            currentFilter != null ? currentFilter : nt -> true, lastPreviews);
        float contentTop = menuRY + TOP_H - menuScrollOff;
        float hoverRight = menuRX + menuW - (menuTotalH > menuMaxH ? SCROLLBAR_W + 4 : 2);
        for (PlacedEntry pe : layout.entries()) {
            float ex = menuRX + pe.x();
            float ey = contentTop + pe.y();
            if (ey + pe.h() < menuRY + TOP_H || ey > menuRY + menuMaxH) continue;
            if (mx >= ex && mx <= Math.min(ex + pe.w(), hoverRight) && my >= ey && my < ey + pe.h()) {
                if (lastPreviews) {
                    float padTop = Math.max(TILE_PAD, (pe.h() - (pe.previewH() + LABEL_H)) / 2f);
                    return new LibraryHit(pe.type(), pe.customId(), pe.previewZoom(),
                        ex + (pe.w() - pe.previewW()) / 2f, ey + padTop);
                }
                // 紧凑列表：虚影用默认缩放，垂直居中对齐到行（拖出仍可用）。
                // Compact list: the ghost uses the default zoom, vertically centred on the
                // row (dragging out still works).
                GraphNode pv = previewNode(pe.type(), pe.customId());
                float ghostH = NodeRenderer.nh(pv) * LIST_DRAG_ZOOM;
                return new LibraryHit(pe.type(), pe.customId(), LIST_DRAG_ZOOM,
                    ex + 2f, ey + (pe.h() - ghostH) / 2f);
            }
        }
        return null;
    }

    /** Handle category expand/collapse click + search box focus. Returns true if consumed. */
    boolean handleCategoryClick(int mx, int my) {
        // 双列切换按钮 / two-column toggle button
        int[] tb = columnsButtonRect();
        if (mx >= tb[0] && mx <= tb[0] + tb[2] && my >= tb[1] && my <= tb[1] + tb[3]) {
            toggleMenuColumns();
            return true;
        }
        // D: 命中搜索框 → 聚焦 / hit search box → focus
        int sbX = (int)menuRX + 6, sbY = (int)menuRY + 18, sbW = (int)menuW - 12, sbH = 12;
        if (mx >= sbX && mx <= sbX + sbW && my >= sbY && my <= sbY + sbH) {
            menuSearchFocused = true; return true;
        }
        // 搜索模式下无分类折叠 / no category toggle in search mode
        if (!menuSearchText.isEmpty()) return false;
        Layout layout = buildLayout(false, lastExternalFilter,
            currentFilter != null ? currentFilter : nt -> true, lastPreviews);
        float contentTop = menuRY + TOP_H - menuScrollOff;
        float clickRight = menuRX + menuW - (menuHasScrollbar() ? SCROLLBAR_W + 4 : 2);
        for (PlacedHeader hdr : layout.headers()) {
            float hy = contentTop + hdr.y();
            if (mx >= menuRX + hdr.x() && mx <= clickRight && my >= hy && my < hy + CH) {
                catExpanded.put(hdr.categoryIndex(), !catExpanded.getOrDefault(hdr.categoryIndex(), false));
                return true;
            }
        }
        return false;
    }

    // ── 双列布局开关 / two-column layout toggle ──
    /** 切换添加节点菜单的双列布局（搜索列表同步跟随）。
     *  Toggle the add-node menu's two-column layout (the search list follows). */
    void toggleMenuColumns() { menuTwoColumns = !menuTwoColumns; }
    /** @return 双列布局是否开启 / whether two-column layout is on */
    boolean isMenuTwoColumns() { return menuTwoColumns; }

    /** 双列按钮矩形（屏幕坐标）——渲染与点击命中共用同一计算，按当前语言标签动态定宽。
     *  Toggle button rect (screen coords) — shared by render & click hit-testing,
     *  width follows the localized state label. */
    private int[] columnsButtonRect() {
        int w = Minecraft.getInstance().font.width(columnsLabel()) + 10;
        return new int[]{(int)menuRX + (int)menuW - w - 6, (int)menuRY + 4, w, 12};
    }

    /** 双列按钮标签：显示当前状态（单列/双列），随开关切换。
     *  Toggle button label: shows the current state (single/two columns). */
    private String columnsLabel() {
        return I18n.get(menuTwoColumns
            ? "gui.create_schematic_compute.columns_double"
            : "gui.create_schematic_compute.columns_single");
    }

    // ── D: 搜索框辅助方法 / search box helpers ──
    void scrollMenu(float delta) { setMenuScrollOff((int)(menuScrollOff + delta)); }
    /** 菜单是否有滚动条。 / Whether the menu has a scrollbar. */
    boolean menuHasScrollbar() { return menuTotalH > menuMaxH && menuMaxH > 0; }
    /** 当前菜单宽（侧边栏钉住锚点用；首帧前为 0）。/ Current menu width (sidebar pin anchor; 0 pre-first-render). */
    int menuWidth() { return (int) menuW; }
    /** 滚动条轨道区（屏幕坐标）。 / Scrollbar track area (screen coords). */
    int[] menuScrollbarTrack() {
        return new int[]{(int)(menuRX + menuW - SCROLLBAR_W - 2), (int)(menuRY + TOP_H),
                         SCROLLBAR_W, menuMaxH - TOP_H};
    }
    /** 按当前 scrollOff 计算 thumb Y 与高度。 */
    int[] menuScrollbarThumb() {
        int trackH = menuMaxH - TOP_H;
        int thumbH = Math.max(16, (int)((double)menuMaxH / menuTotalH * trackH));
        int maxOff = menuTotalH - menuMaxH;
        int thumbY = (int)(menuRY + TOP_H);
        if (maxOff > 0) thumbY += (int)((double)menuScrollOff / maxOff * (trackH - thumbH));
        return new int[]{thumbY, thumbH};
    }
    int menuScrollOff() { return (int)menuScrollOff; }
    int menuMaxScrollOff() { return Math.max(0, menuTotalH - menuMaxH); }
    void setMenuScrollOff(int off) { menuScrollOff = Math.max(0, Math.min(off, menuMaxScrollOff())); }

    /** 点击是否落在菜单面板内（含标题/搜索/列表/滚动条）。
     *  菜单最后渲染、盖在顶栏上，面板内点击须先于顶栏——与视觉层级一致。
     *  Whether the click lands on the menu panel (title/search/list/scrollbar).
     *  The menu renders last, covering the top bar; in-panel clicks must win. */
    boolean containsClick(double mx, double my) {
        return rectContains(mx, my, menuRX, menuRY, menuW, menuMaxH);
    }

    /** 点击归属（纯函数，headless 可测）：浮动菜单吞掉任何左键（点外部 = 关菜单）；
     *  钉住菜单只认面板内点击，面板外还给画布。回归锁：节点库打开时画布拖动/框选
     *  必须可用（此前钉住菜单对所有左键返回 true，整块画布被吞）。
     *  Click ownership (pure, headless-testable): the floating menu absorbs any left click
     *  (outside = close); the pinned menu owns in-panel clicks only and hands the rest back
     *  to the canvas. Regression lock: canvas drags / box-select must work while the node
     *  library is open (the pinned menu used to consume every left click).
     *  @param showMenu floating menu visible / 浮动菜单可见
     *  @param pinned   pinned node library open / 钉住节点库展开
     *  @param insideMenu press inside the menu panel / 按点落在菜单面板内
     *  @param btn      mouse button / 鼠标键
     *  @return whether the add-menu owns this click / 菜单是否拥有该点击 */
    static boolean menuOwnsClick(boolean showMenu, boolean pinned, boolean insideMenu, int btn) {
        if (btn != 0) return false;
        if (showMenu) return true;
        return pinned && insideMenu;
    }

    /** 矩形命中（纯函数，供 containsClick 与测试共用）/ rectangle hit-test (pure, shared with tests). */
    static boolean rectContains(double mx, double my, float rx, float ry, float rw, float rh) {
        return rw > 0 && rh > 0
            && mx >= rx && mx <= rx + rw
            && my >= ry && my <= ry + rh;
    }
    // 浮动与固定菜单共用同一份搜索、折叠与滚动态。
    // Both menu placements share search, category expansion and scroll state.
    void capturePanel(net.minecraft.nbt.CompoundTag tag) {
        tag.putString("query", ArGraphPresentation.limit(menuSearchText, 128));
        tag.putBoolean("focus", menuSearchFocused);
        tag.putBoolean("columns", menuTwoColumns);
        tag.putInt("scroll", menuScrollOff());
        tag.putInt("width", menuWidth());
        tag.putIntArray("categories", catExpanded.keySet().stream()
            .filter(catExpanded::get).mapToInt(Integer::intValue).sorted().toArray());
    }

    void applyPanel(net.minecraft.nbt.CompoundTag tag) {
        menuSearchText = ArGraphPresentation.limit(tag.getString("query"), 128);
        menuSearchFocused = tag.getBoolean("focus");
        menuTwoColumns = tag.getBoolean("columns");
        menuScrollOff = Math.max(0, tag.getInt("scroll"));
        menuW = Math.clamp(tag.getInt("width"), 0, 1024);
        catExpanded.clear();
        for (int index : tag.getIntArray("categories"))
            if (index >= 0 && index < CATEGORIES.length) catExpanded.put(index, true);
    }

    void appendMenuSearch(char c) { menuSearchText += c; }
    void menuSearchBackspace() {
        if (!menuSearchText.isEmpty()) menuSearchText = menuSearchText.substring(0, menuSearchText.length() - 1);
    }
    void resetMenuSearch() { menuSearchText = ""; menuSearchFocused = false; menuScrollOff = 0; }
    boolean isMenuSearchFocused() { return menuSearchFocused; }
    void setMenuSearchFocused(boolean f) { menuSearchFocused = f; }
    void setMenuSearchText(String t) { menuSearchText = t == null ? "" : t; }

    private static void drawStr(GuiGraphics g, String t, float x, float y, int c) {
        g.drawString(Minecraft.getInstance().font, t, (int)x, (int)y, c, false);
    }
}
