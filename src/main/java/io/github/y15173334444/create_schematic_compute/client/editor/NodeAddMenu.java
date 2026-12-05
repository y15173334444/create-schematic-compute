package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.EditorTheme;
import io.github.y15173334444.create_schematic_compute.graph.NodeCategory;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;

import java.util.List;

/**
 * 添加节点菜单：分类列表 + 搜索框 + 滚动条 + 双列布局开关（自 {@link NodeRenderer} 拆分，
 * docs/gui-decomposition-plan.md 步骤 5 第一刀——菜单状态最独立）。
 * The add-node menu: category list + search box + scrollbar + two-column toggle, split out of
 * {@link NodeRenderer} (roadmap step 5, first cut — the menu's state is the most self-contained).
 *
 * <p><b>行为零变更</b>：实现逐字搬迁。对外面不变——{@link NodeRenderer} 保留全部门面方法
 * （渲染 / 分类点击 / 滚动 / 搜索输入）并委托到本类，调用方零改动。主题色仍经
 * {@link NodeRenderer} 的包级访问器读取（单一来源，色板不随本刀搬移）。
 * <b>Behaviour-preserving</b>: bodies moved verbatim. The external surface is unchanged —
 * {@link NodeRenderer} keeps every facade method (render / category click / scroll / search
 * input) delegating here, so no caller changes. Theme colours still come from
 * {@link NodeRenderer}'s package-level accessors (single source; the palette does not move
 * with this cut).</p>
 */
final class NodeAddMenu {

    private final Screen screen;

    NodeAddMenu(Screen screen) { this.screen = screen; }

    /** 分类表唯一真相源在 {@link NodeCategory}（graph 包），此处只做渲染。
     *  Category table lives in {@link NodeCategory}; this class only renders it. */
    private static final NodeCategory[] CATEGORIES = NodeCategory.values();
    private final java.util.Map<Integer, Boolean> catExpanded = new java.util.HashMap<>();
    private float menuRX, menuRY;
    private java.util.function.Predicate<NodeType> currentFilter = null;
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
    // —— ADF 滚动+搜索字段 / scroll + search fields ——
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

    // ══════════════ 渲染 / render ══════════════

    NodeType renderAddNodeMenu(GuiGraphics g, float menuX, float menuY, int mx, int my) {
        return renderAddNodeMenu(g, menuX, menuY, mx, my, null);
    }

    NodeType renderAddNodeMenu(GuiGraphics g, float menuX, float menuY, int mx, int my, java.util.function.Predicate<NodeType> filter) {
        return renderAddNodeMenu(g, menuX, menuY, mx, my, filter, 0f);
    }

    /** 计算分类中可见节点数（CUSTOM 类按注册表展开：一个已注册 id = 一个条目）。
     *  Visible count per category (the CUSTOM category expands through the registry:
     *  one registered id = one entry). */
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
    private java.util.List<String> rosteredCustomIds() {
        var roster = io.github.y15173334444.create_schematic_compute.graph.CustomNodeRoster.forHost(rosterHost);
        if (roster.isEmpty()) return java.util.List.of();
        var out = new java.util.ArrayList<String>();
        for (String id : io.github.y15173334444.create_schematic_compute.graph.CustomNodeRegistry.registeredIds())
            if (roster.contains(id)) out.add(id);
        return out;
    }

    private int visibleCount(NodeCategory cat, java.util.function.Predicate<NodeType> filter) {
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
    private int customAdmittedCount(java.util.function.Predicate<NodeType> rawFilter) {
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
    private java.util.List<String> searchHitCustomIds(java.util.function.Predicate<NodeType> rawFilter) {
        var out = new java.util.ArrayList<String>();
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
    NodeType renderAddNodeMenu(GuiGraphics g, float menuX, float menuY, int mx, int my, java.util.function.Predicate<NodeType> filter, float visualDx) {
        // D: 组合外部 filter + 搜索文本 / combine external filter + search text
        java.util.function.Predicate<NodeType> combined = nt -> {
            if (filter != null && !filter.test(nt)) return false;
            if (menuSearchText.isEmpty()) return true;
            String q = menuSearchText.toLowerCase();
            return I18n.get(nt.displayName).toLowerCase().contains(q);
        };
        currentFilter = combined;

        int ih=14, ch=16, colW=144;
        // 双列开关开启时面板宽度常驻双列（即使无展开分类也保持，避免切换时面板跳动）
        // two-column width persists while the toggle is on, even with nothing expanded
        int maxCols = menuTwoColumns ? 2 : 1;
        for (int ci = 0; ci < CATEGORIES.length; ci++) {
            if (visibleCount(CATEGORIES[ci], combined) == 0) continue;
            if (catExpanded.getOrDefault(ci, false))
                maxCols = Math.max(maxCols, effectiveCols());
        }
        menuW = 16 + maxCols * colW;
        boolean searching = !menuSearchText.isEmpty();
        int totalH = TOP_H;
        if (searching) {
            // 搜索模式：扁平列表高度（无分类标题行）——修复搜索时无法滚动的问题
            // search mode: flat-list height (no category title rows) — fixes search not being scrollable
            int n = 0;
            // 搜索模式总数：内置逐类型 + CUSTOM 按注册 id 数（哨兵不当条目计——审查批
            // (c)1：哨兵混进内置集合会占用 customIds 游标导致越界）。
            // Search-mode total: built-ins per type + CUSTOM per registered id (the
            // sentinel is never an entry — review (c)1: letting it into the built-in set
            // consumes a customIds cursor and overruns).
            for (var cat : CATEGORIES) {
                if (cat == NodeCategory.CUSTOM) { n += customAdmittedCount(filter); continue; }
                for (var nt : cat.types) if (combined.test(nt)) n++;
            }
            int cols = menuTwoColumns ? 2 : 1;
            totalH += (int)Math.ceil((double)n / cols) * ih;
        } else {
            for (int ci = 0; ci < CATEGORIES.length; ci++) {
                if (visibleCount(CATEGORIES[ci], combined) == 0) continue;
                totalH += ch;
                if (catExpanded.getOrDefault(ci, false)) {
                    int cols = effectiveCols();
                    int items = visibleCount(CATEGORIES[ci], combined);
                    totalH += (int)Math.ceil((double)items / cols) * ih;
                }
            }
        }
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
        // 浏览模式的条目源与高度预计算/搜索同源（批 D 审查修复：(c)1 家族复发点——
        // 原实现此处直取 registeredIds()，roster ⊊ 注册表时高度数 ≠ 条目数 → 网格错位
        // + 未登记 id 显示可点）。registeredIds() 全文件只许出现在 rosteredCustomIds()
        // 内（锚钉）。
        // The browse mode's entry source shares the single snapshot with the height
        // precompute and the search (batch D review fix — the (c)1 family recurrence:
        // this spot used to read registeredIds() directly, so roster ⊊ registry made the
        // height count ≠ entry count → grid misalignment plus unrostered ids rendered
        // clickable). registeredIds() may appear only inside rosteredCustomIds()
        // (anchor-pinned).
        var customIds = new java.util.ArrayList<>(rosteredCustomIds());
        customIds.sort(customTitleOrder);
        boolean customAdmitted = combined.test(NodeType.CUSTOM);
        // A: scissor 裁剪列表区 / scissor-clip list area (screen coords, y=0=top)
        g.enableScissor((int)menuRX, (int)(menuRY + TOP_H), (int)menuRX + (int)menuW, (int)(menuRY + maxH));
        // 滚动条可见时，hover 排除滚动条区域 / exclude scrollbar from hover when visible
        float hoverRight = menuRX + menuW - (totalH > maxH ? SCROLLBAR_W + 4 : 2);
        int cy = (int)menuRY + TOP_H - (int)menuScrollOff;

        if (searching) {
            // D: 搜索模式 — 扁平列表，按匹配度排序。**哨兵绝不进内置集合**（审查批 (c)1：
            // 空查询必过 combined，哨兵混入会占用 customIds 游标 → get(N) 越界崩溃）；
            // 自定义条目独立成段（标题过滤 + 标题排序），两段共享同一网格索引空间。
            // D: search mode — a flat list sorted by relevance. **The sentinel never
            // enters the built-in set** (review (c)1: an empty query always passes
            // `combined`, so a smuggled sentinel consumes a customIds cursor → get(N)
            // overruns); custom entries form their own segment (title-filtered and
            // title-sorted), sharing the grid index space.
            var matches = new java.util.ArrayList<NodeType>();
            for (var cat : CATEGORIES) {
                if (cat == NodeCategory.CUSTOM) continue;
                for (var nt : cat.types) if (combined.test(nt)) matches.add(nt);
            }
            String q = menuSearchText.toLowerCase();
            matches.sort((a, b) -> {
                String na = I18n.get(a.displayName).toLowerCase();
                String nb = I18n.get(b.displayName).toLowerCase();
                int scoreA = na.equals(q) ? 0 : na.startsWith(q) ? 1 : 2;
                int scoreB = nb.equals(q) ? 0 : nb.startsWith(q) ? 1 : 2;
                if (scoreA != scoreB) return Integer.compare(scoreA, scoreB);
                return na.compareTo(nb);
            });
            var customHits = searchHitCustomIds(filter);
            int cols = menuTwoColumns ? 2 : 1; // 列数与双列开关同步 / column count follows the two-column toggle
            int itemsPerCol = (int)Math.ceil((double) (matches.size() + customHits.size()) / cols);
            int idx = 0;
            for (var nt : matches) {
                int col = idx / itemsPerCol, row = idx % itemsPerCol;
                int ix = (int)menuRX + 8 + col * colW;
                int iy = cy + row * ih;
                int itemRight = (int)Math.min(ix + colW - 4, hoverRight);
                boolean h = mx >= ix && mx <= itemRight && my >= iy && my < iy + ih;
                if (h) { g.fill(ix, iy, itemRight, iy + ih, NodeRenderer.HOV()); hovered = nt; }
                drawStr(g, I18n.get(nt.displayName), ix + 4, iy + 2, h ? NodeRenderer.CMH() : NodeRenderer.CMN());
                idx++;
            }
            for (String id : customHits) {
                var spec = io.github.y15173334444.create_schematic_compute.graph.CustomNodeRegistry.get(id);
                String label = spec != null ? spec.title() : id;
                int col = idx / itemsPerCol, row = idx % itemsPerCol;
                int ix = (int)menuRX + 8 + col * colW;
                int iy = cy + row * ih;
                int itemRight = (int)Math.min(ix + colW - 4, hoverRight);
                boolean h = mx >= ix && mx <= itemRight && my >= iy && my < iy + ih;
                if (h) { g.fill(ix, iy, itemRight, iy + ih, NodeRenderer.HOV()); hovered = NodeType.CUSTOM; hoveredCustomId = id; }
                drawStr(g, label, ix + 4, iy + 2, h ? NodeRenderer.CMH() : NodeRenderer.CMN());
                idx++;
            }
        } else {
            for (int ci = 0; ci < CATEGORIES.length; ci++) {
                NodeCategory cat = CATEGORIES[ci];
                int vis = visibleCount(cat, combined);
                if (vis == 0) continue;
                boolean exp = catExpanded.getOrDefault(ci, false);
                int cols = exp ? effectiveCols() : 1;
                String title = (exp ? "▼ " : "▶ ") + net.minecraft.client.resources.language.I18n.get(cat.langKey);
                boolean titleHover = mx >= menuRX + 2 && mx <= hoverRight && my >= cy && my < cy + ch;
                if (titleHover) g.fill((int)menuRX + 2, cy, (int)(hoverRight), (int)(cy + ch), NodeRenderer.HOV());
                drawStr(g, title, menuRX + 6, cy + 2, titleHover ? NodeRenderer.CMH() : NodeRenderer.CCT());
                cy += ch;
                if (!exp) continue;
                int itemsPerCol = (int)Math.ceil((double)vis / cols);
                int itemIdx = 0;
                if (cat == NodeCategory.CUSTOM && customAdmitted) {
                    // CUSTOM 类逐注册 id 展开（标题排序；搜索过滤已并入 combined）。
                    // The CUSTOM category expands per registered id (title-sorted; the
                    // search filter already rides `combined`).
                    for (String id : customIds) {
                        var spec = io.github.y15173334444.create_schematic_compute.graph.CustomNodeRegistry.get(id);
                        String label = spec != null ? spec.title() : id;
                        int col = itemIdx / itemsPerCol;
                        int row = itemIdx % itemsPerCol;
                        int ix = (int)menuRX + 8 + col * colW;
                        int iy = cy + row * ih;
                        int itemRight = (int)Math.min(ix + colW - 4, hoverRight);
                        boolean h = mx >= ix && mx <= itemRight && my >= iy && my < iy + ih;
                        if (h) { g.fill(ix, iy, itemRight, iy + ih, NodeRenderer.HOV()); hovered = NodeType.CUSTOM; hoveredCustomId = id; }
                        drawStr(g, label, ix + 4, iy + 2, h ? NodeRenderer.CMH() : NodeRenderer.CMN());
                        itemIdx++;
                    }
                } else for (var nt : cat.types) {
                    if (!combined.test(nt)) continue;
                    int col = itemIdx / itemsPerCol;
                    int row = itemIdx % itemsPerCol;
                    int ix = (int)menuRX + 8 + col * colW;
                    int iy = cy + row * ih;
                    int itemRight = (int)Math.min(ix + colW - 4, hoverRight);
                    boolean h = mx >= ix && mx <= itemRight && my >= iy && my < iy + ih;
                    if (h) { g.fill(ix, iy, itemRight, iy + ih, NodeRenderer.HOV()); hovered = nt; }
                    drawStr(g, I18n.get(nt.displayName), ix + 4, iy + 2, h ? NodeRenderer.CMH() : NodeRenderer.CMN());
                    itemIdx++;
                }
                cy += itemsPerCol * ih;
            }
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
        int ih=14, ch=16;
        float clickRight = menuRX + menuW - (menuHasScrollbar() ? SCROLLBAR_W + 4 : 2);
        int cy = (int)menuRY + TOP_H - (int)menuScrollOff;
        for (int ci = 0; ci < CATEGORIES.length; ci++) {
            int vis = visibleCount(CATEGORIES[ci], currentFilter);
            if (vis == 0) continue;
            if (mx >= menuRX + 2 && mx <= clickRight && my >= cy && my < cy + ch) {
                catExpanded.put(ci, !catExpanded.getOrDefault(ci, false));
                return true;
            }
            cy += ch;
            if (!catExpanded.getOrDefault(ci, false)) continue;
            int cols = effectiveCols();
            cy += (int)Math.ceil((double)vis / cols) * ih;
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

    /** 矩形命中（纯函数，供 containsClick 与测试共用）/ rectangle hit-test (pure, shared with tests). */
    static boolean rectContains(double mx, double my, float rx, float ry, float rw, float rh) {
        return rw > 0 && rh > 0
            && mx >= rx && mx <= rx + rw
            && my >= ry && my <= ry + rh;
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
