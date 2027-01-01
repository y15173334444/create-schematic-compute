package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.editor.EditorSettingsGuideIndex.Group;
import io.github.y15173334444.create_schematic_compute.client.editor.EditorSettingsGuideIndex.Kind;
import io.github.y15173334444.create_schematic_compute.client.editor.EditorSettingsGuideIndex.Row;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeCategory;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static io.github.y15173334444.create_schematic_compute.client.editor.EditorSettingsChrome.*;

/**
 * 节点指南页。列表按 {@link NodeCategory} 分组（组头可折叠、带数量），顶部有搜索框（名称 / 枚举名 / 说明，
 * 边输边筛；聚焦时不触发页面快捷键，Esc 清空并失焦）。点击条目在右侧展开详情：顶部是该节点的真实样例
 * （复用节点渲染，用默认参数构造、不建图不发包不求值），下面是名称、枚举名、入出、参数与说明。
 * 画不出样例的类型退回纯文字。分组、搜索与可见行的规则在 {@link EditorSettingsGuideIndex}。
 * The node guide page. The list is grouped by {@link NodeCategory} (collapsible headers with
 * counts) under a search box (name / enum id / description, filtered as you type; while it has
 * focus no page shortcut fires and Esc clears it). Clicking an item opens the detail pane on the
 * right: the node's real sample on top (reusing the node renderer with default parameters — no
 * graph, packets or evaluation), then the name, enum id, pins, parameters and description. Types
 * whose sample cannot be drawn fall back to text only. Grouping, search and visible-row rules live
 * in {@link EditorSettingsGuideIndex}.
 *
 * <p>详情面板的宽度按「导航右缘到窗口右缘」的可用宽度算，所以导航保持可见时列表仍放得下。
 * The detail pane's width is worked out from the usable width between the navigation and the window
 * edge, so the list still fits while the navigation stays visible.</p>
 */
final class EditorSettingsGuideTab {

    private static final String P = "gui.create_schematic_compute.";
    private static final String S = P + "settings.";
    private static final String REPLAY = P + "tutorial.replay_intro";
    /** 行高、搜索框的高与宽、搜索框下方留白、底部提示行高、收起按钮高度、滚动条条带。
     *  Row height, the search box's height and width, the gap under it, the bottom hint height, the
     *  collapse button height and the scrollbar strip. */
    static final int ROW_H = 16, SEARCH_H = 18, SEARCH_W = 180, SEARCH_GAP = 8, HINT_H = 18, COLLAPSE_H = 16;
    private static final int SCROLL_STRIP = 10;
    private static final int SEARCH_LENGTH = 64;
    /** 列表最小宽、详情面板最大宽、面板两侧留白与列表间隔之和、面板最窄时的宽度。
     *  The list floor, the pane's maximum width, the pane padding plus the list gap, and the pane's narrowest width. */
    private static final int LIST_FLOOR = 172, PANE_MAX_W = 520, PANE_RESERVE = 38, PANE_NARROWEST = 210;
    /** 展开详情、导航仍可见时需要的最小内容宽：可用宽度（导航右缘到窗口右缘）恰好让列表拿到下限。
     *  Minimum content width for the expanded detail with the navigation still visible: the usable
     *  width (navigation edge to window edge) then gives the list exactly its floor. */
    static final int MIN_EXPANDED_W = LIST_FLOOR + PANE_RESERVE + PANE_NARROWEST - 26;

    private final EditorSettingsHost h;
    private final Runnable replayIntro;
    private static final NodeType[] TYPES = NodeType.values();
    private final List<Group> groups = EditorSettingsGuideIndex.groups(List.of(TYPES));
    /** 本次打开期间折叠的分类。 / Categories collapsed during this visit. */
    private final Set<NodeCategory> collapsed = EnumSet.noneOf(NodeCategory.class);
    /** 画不出样例的类型：退回纯文字，本次打开期间不再重试。 / Types whose sample cannot be drawn:
     *  text only, not retried during this visit. */
    private final Set<NodeType> undrawable = EnumSet.noneOf(NodeType.class);
    /** 选中的节点（null = 未展开）。 / The selected node (null = not expanded). */
    private NodeType target;
    /** 样例节点的编辑区展开态——由节点自带的 ▶/▼ 按钮切换（本次访问期间记住）。
     *  The sample node expanded-edit-area state — toggled by the node's own ▶/▼ button (kept for
     *  this visit). */
    private boolean sampleEditExpanded = false;
    /** 节点自带展开钮的命中区（绘制时登记：x、y、边长；null = 该类型没有钮）。
     *  The node's own expand-button hit rect, recorded while drawing (x, y, size; null when the
     *  type has no button). */
    private int[] indicator;
    private int scroll, detailScroll;
    private boolean dragging;
    private float dragY;
    private int dragOffset;
    /** 搜索框（懒创建：字体在屏幕 init 之后才可用）。 / The search box (lazy — the font exists only after screen init). */
    private EditBox search;
    private boolean searchVisible = true;

    // 操作者筛选，旁观者只翻译结果。滚动条使用总行数，屏外条目不出站。
    // Filter in the operator's locale and translate only the results. The scrollbar needs just the total.
    private record Line(Group header, int count, boolean folded, NodeType item) {}
    private record Page(int total, List<Line> lines) {}
    private Page panelPage;
    private boolean panelTextOnly;

    EditorSettingsGuideTab(EditorSettingsHost h, Runnable replayIntro) {
        this.h = h;
        this.replayIntro = replayIntro;
    }

    // ── 几何 / geometry ──

    /** 详情面板宽：可用宽度（导航右缘到窗口右缘）的一半与「可用宽度减去列表下限与留白」取大，封顶 520。
     *  Pane width: the larger of half the usable width and the usable width minus the list floor and
     *  padding, capped at 520. */
    static int paneWidth(int usable) {
        return Math.min(PANE_MAX_W, Math.max(usable / 2, usable - LIST_FLOOR - PANE_RESERVE));
    }

    /** 导航右缘到窗口右缘的可用宽度。 / Usable width from the navigation's edge to the window's right edge. */
    private static int usable(int left, int right) { return right - left + 26; }

    private int paneX(int left, int right) { return right - paneWidth(usable(left, right)); }

    /** 窄屏时重播按钮最多占搜索行的一半。 / On narrow screens replay takes at most half the search row. */
    record SearchRow(int boxW, int replayX, int replayW, int y) {
        boolean replayHit(double mx, double my) {
            return mx >= replayX && mx < replayX + replayW && my >= y && my < y + SEARCH_H;
        }
    }

    static SearchRow searchRow(int left, int right, int y, int buttonW) {
        int gap = 6, space = Math.max(0, right - left - gap);
        int replayW = Math.min(buttonW, space / 2);
        int boxW = Math.min(SEARCH_W, space - replayW);
        return new SearchRow(boxW, left + boxW + gap, replayW, y);
    }

    private SearchRow searchRow(int left, int right) {
        return searchRow(left, right, h.cy(), buttonWidth(h.font(), I18n.get(REPLAY)));
    }

    private int listTop() { return h.cy() + SEARCH_H + SEARCH_GAP; }

    private int listBottom(int bottom) { return bottom - (target != null ? COLLAPSE_H + 6 : HINT_H); }

    private int visibleCount(int height) { return Math.max(1, height / ROW_H); }

    /** 展开详情时需要的最小内容宽；窗口去掉导航与左右边距后不到这个宽度，才收起导航。
     *  Minimum content width for the expanded detail; below it the navigation hides. */
    int minExpandedWidth() { return MIN_EXPANDED_W; }

    // ── 列表内容 / list content ──

    private List<Row> visibleRows(String query) {
        return EditorSettingsGuideIndex.rows(groups, query, collapsed,
            type -> EditorSettingsGuideIndex.matches(type, query, EditorSettingsGuideTab::name, EditorSettingsGuideTab::description));
    }

    private Page page(String query, int height) {
        if (panelPage != null) return panelPage;
        var rows = visibleRows(query);
        scroll = EditorSettingsScroll.clamp(scroll, rows.size() - visibleCount(height));
        var lines = new ArrayList<Line>();
        for (int i = scroll; i < rows.size() && i < scroll + height / ROW_H; i++) {
            Row row = rows.get(i);
            if (row.kind() == Kind.ITEM) lines.add(new Line(null, 0, false, row.type()));
            else lines.add(new Line(row.group(), shownCount(row.group(), query),
                EditorSettingsGuideIndex.folded(row.group(), query, collapsed), null));
        }
        return new Page(rows.size(), lines);
    }

    CompoundTag capturePanel() {
        var state = new CompoundTag();
        if (search != null && searchVisible) state.put("query", ArGraphPresentation.field(search, SEARCH_LENGTH));
        var page = page(search == null ? "" : search.getValue(), listBottom(h.h() - 8) - listTop());
        state.putInt("total", page.total());
        state.putInt("scroll", scroll);
        var rows = new ListTag();
        for (var line : page.lines()) {
            var row = new CompoundTag();
            if (line.item() != null) row.putInt("item", line.item().ordinal());
            else {
                row.putInt("group", groups.indexOf(line.header()));
                row.putInt("count", line.count());
                row.putBoolean("folded", line.folded());
            }
            rows.add(row);
        }
        state.put("rows", rows);
        if (target != null) {
            state.putInt("target", target.ordinal());
            state.putInt("detail", Math.max(0, detailScroll));
            state.putBoolean("sample", sampleEditExpanded);
            state.putBoolean("textOnly", panelTextOnly || undrawable.contains(target));
        }
        return state;
    }

    /** 只还原可见内容，不触发点击、搜索或重播。 / Restore visible state without clicking, filtering or replaying. */
    void applyPanel(CompoundTag state) {
        ensureSearch();
        var field = state.getCompound("query");
        searchVisible = field.contains("text", Tag.TAG_STRING);
        if (!searchVisible) search.setValue("");
        ArGraphPresentation.reflect(search, field, SEARCH_LENGTH);
        int index = state.contains("target", Tag.TAG_INT) ? state.getInt("target") : -1;
        target = index >= 0 && index < TYPES.length ? TYPES[index] : null;
        sampleEditExpanded = target != null && state.getBoolean("sample");
        panelTextOnly = state.getBoolean("textOnly");
        detailScroll = Math.clamp(state.getInt("detail"), 0, 65535);
        int total = Math.clamp(state.getInt("total"), 0, TYPES.length + groups.size());
        int height = listBottom(h.h() - 8) - listTop();
        scroll = EditorSettingsScroll.clamp(state.getInt("scroll"), total - visibleCount(height));
        var rows = state.getList("rows", Tag.TAG_COMPOUND);
        var lines = new ArrayList<Line>();
        int limit = Math.min(total - scroll, height / ROW_H);
        for (int i = 0; i < rows.size() && i < limit; i++) {
            var row = rows.getCompound(i);
            if (row.contains("item", Tag.TAG_INT)) {
                int item = row.getInt("item");
                if (item >= 0 && item < TYPES.length) lines.add(new Line(null, 0, false, TYPES[item]));
            } else if (row.contains("group", Tag.TAG_INT)) {
                int group = row.getInt("group");
                if (group < 0 || group >= groups.size()) continue;
                var header = groups.get(group);
                lines.add(new Line(header, Math.clamp(row.getInt("count"), 0, header.types().size()),
                    row.getBoolean("folded"), null));
            }
        }
        panelPage = new Page(total, lines);
    }

    private int maxScroll() {
        ensureSearch();
        return Math.max(0, visibleRows(search.getValue()).size() - visibleCount(listBottom(h.h() - 8) - listTop()));
    }

    boolean dragging() { return dragging; }

    void stopDrag() { dragging = false; }

    void dragTo(double my) {
        if (!dragging || panelPage != null) return;
        int total = visibleRows(search.getValue()).size();
        int track = listBottom(h.h() - 8) - listTop(), thumbH = thumbHeight(track, total);
        int max = total - visibleCount(track);
        if (max <= 0 || track - thumbH <= 0) return;
        scroll = EditorSettingsScroll.clamp(dragOffset + Math.round((float) (my - dragY) * max / (track - thumbH)), max);
    }

    private int thumbHeight(int track, int rows) {
        return Math.max(12, track * visibleCount(track) / Math.max(1, rows));
    }

    private int[] thumb(int rowRight, int listTop, int listBot, int rows) {
        int track = listBot - listTop, thumbH = thumbHeight(track, rows), max = Math.max(0, rows - visibleCount(track));
        int y = listTop + (max > 0 ? (track - thumbH) * scroll / max : 0);
        return new int[]{rowRight + 2, y, EditorSettingsScroll.WIDTH, thumbH};
    }

    // ── 输入 / input ──

    void click(double mx, double my, int left, int right, int bottom) {
        if (panelPage != null) return;
        ensureSearch();
        boolean open = target != null;
        int paneX = paneX(left, right), listRight = open ? paneX - 12 : right;
        SearchRow controls = searchRow(left, listRight);
        if (controls.replayHit(mx, my)) {
            stopDrag();
            replayIntro.run();
            return;
        }
        if (controls.boxW() > 10 && mx >= left && mx < left + controls.boxW() && my >= h.cy() && my < h.cy() + SEARCH_H) {
            search.setFocused(true);
            search.mouseClicked(mx, my, GLFW.GLFW_MOUSE_BUTTON_LEFT);
            return;
        }
        search.setFocused(false);
        if (open && mx >= paneX) {
            // 点节点自带的 ▶/▼ = 展开/收起编辑区；其余点击归详情面板吞掉。 / The node's own ▶/▼
            // expands/collapses the edit area; the pane swallows every other click.
            if (indicator != null && mx >= indicator[0] && mx < indicator[0] + indicator[2]
                && my >= indicator[1] && my < indicator[1] + indicator[2]) {
                sampleEditExpanded = !sampleEditExpanded;
                detailScroll = 0;
            }
            return;
        }
        int listTop = listTop(), listBot = listBottom(bottom);
        var rows = visibleRows(search.getValue());
        int max = Math.max(0, rows.size() - visibleCount(listBot - listTop));
        if (max > 0) {
            int[] sb = thumb(listRight - SCROLL_STRIP, listTop, listBot, rows.size());
            if (mx >= sb[0] && mx < sb[0] + sb[2] && my >= listTop && my < listBot) {
                if (my < sb[1]) scroll = Math.max(0, scroll - 3);
                else if (my >= sb[1] + sb[3]) scroll = Math.min(max, scroll + 3);
                else { dragging = true; dragY = (float) my; dragOffset = scroll; }
                return;
            }
        }
        if (mx >= left && mx < listRight - SCROLL_STRIP && my >= listTop && my < listBot) {
            int index = scroll + (int) ((my - listTop) / ROW_H);
            if (index < rows.size()) {
                Row row = rows.get(index);
                if (row.kind() == Kind.HEADER) {
                    EditorSettingsGuideIndex.toggle(collapsed, row.group());
                } else {
                    target = row.type(); // 点击条目 = 选中并展开详情 / an item click selects it and opens the detail
                    detailScroll = 0;
                    h.setExpanded(true);
                }
                return;
            }
        }
        if (open && mx >= left && mx < left + 64 && my >= listBot + 2 && my < listBot + 2 + COLLAPSE_H) {
            collapse();
            h.setExpanded(false);
        }
    }

    /** 滚轮：展开态光标在详情面板内 = 滚动说明；其余一律滚动左侧列表。
     *  Wheel: over the detail pane (expanded) it scrolls the description; everywhere else the list. */
    void wheel(double mx, double my, double sy, int left, int right) {
        if (panelPage != null) return;
        int direction = (int) Math.signum(sy);
        if (target != null && mx >= paneX(left, right)) detailScroll -= direction * 12; // 像素步进，渲染时钳制 / pixel steps, clamped when drawn
        else scroll = EditorSettingsScroll.clamp(scroll - direction, maxScroll());
    }

    /** 收起详情：清空选中与说明滚动。 / Collapse the detail: clear the selection and the description scroll. */
    void collapse() {
        if (panelPage != null) return;
        target = null;
        detailScroll = 0;
        dragging = false;
    }

    // ── 搜索框 / the search box ──

    private void ensureSearch() {
        if (search != null) return;
        search = new EditBox(h.font(), 0, 0, 100, SEARCH_H, Component.literal("guide_search"));
        search.setBordered(false);
        search.setMaxLength(SEARCH_LENGTH);
        search.setResponder(text -> scroll = 0); // 改了搜索词就回到列表顶部 / a new query starts the list at the top
    }

    boolean boxFocused() { return search != null && search.isFocused(); }

    /** Esc：清空搜索并失焦。 / Esc: clear the search and drop focus. */
    void clearSearch() {
        if (panelPage != null) return;
        ensureSearch();
        search.setValue("");
        search.setFocused(false);
    }

    /** 搜索框聚焦时的按键；一律消费，不落到页面快捷键或背后的世界。
     *  Keys while the search box has focus; always consumed, never reaching a page shortcut or the world behind. */
    boolean boxKeyPressed(int key, int sc, int mod) {
        if (panelPage != null) return false;
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) search.setFocused(false);
        else search.keyPressed(key, sc, mod);
        return true;
    }

    boolean boxCharTyped(char ch, int mod) { return panelPage == null && search != null && search.charTyped(ch, mod); }

    // ── 渲染 / rendering ──

    void render(GuiGraphics g, int mx, int my, int left, int right, int bottom) {
        Font font = h.font();
        ensureSearch();
        boolean open = target != null;
        int paneX = paneX(left, right), listRight = open ? paneX - 12 : right;
        int rowRight = listRight - SCROLL_STRIP, listTop = listTop(), listBot = listBottom(bottom);
        String query = search.getValue();
        var page = page(query, listBot - listTop);
        int max = Math.max(0, page.total() - visibleCount(listBot - listTop));

        // 搜索框。 / The search box.
        SearchRow controls = searchRow(left, listRight);
        int boxW = controls.boxW(), boxY = h.cy();
        boolean focused = search.isFocused();
        if (panelPage == null) searchVisible = boxW > 10;
        if (boxW > 10 && searchVisible) {
            boolean hover = mx >= left && mx < left + boxW && my >= boxY && my < boxY + SEARCH_H;
            g.fill(left, boxY, left + boxW, boxY + SEARCH_H, focused ? panelHeader() : insetBg());
            g.renderOutline(left, boxY, boxW, SEARCH_H, focused ? accentBright() : hover ? hoverOutline() : sysBorder());
            search.setX(left + 5);
            search.setY(boxY + (SEARCH_H - 8) / 2); // 无边框时 EditBox 把文字画在恰好 getY()，故整体下移居中
            search.setWidth(boxW - 10);
            search.setHeight(SEARCH_H);
            search.setTextColor(textBright());
            if (query.isEmpty() && !focused) {
                label(g, font, I18n.get(S + "guide.search_hint"), left + 5, boxY + (SEARCH_H - 8) / 2, boxW - 10, textFaint());
            }
            search.render(g, mx, my, 0f);
        }
        boolean replayHover = controls.replayHit(mx, my);
        String tooltip = button(g, font, controls.replayX(), boxY, controls.replayW(), SEARCH_H,
            I18n.get(REPLAY), ButtonState.NORMAL, replayHover);

        // 列表：组头 + 条目。 / The list: headers and items.
        NodeType hovered = null;
        g.enableScissor(left, listTop, listRight, listBot);
        for (int i = 0; i < page.lines().size(); i++) {
            int ry = listTop + i * ROW_H;
            Line row = page.lines().get(i);
            boolean hover = mx >= left && mx < rowRight && my >= ry && my < ry + ROW_H;
            if (row.header() != null) {
                g.fill(left, ry, rowRight, ry + ROW_H, panelHeader());
                if (row.header().category() != null) triangle(g, left + 6, ry + 6, row.folded(), hover ? accentBright() : textBright());
                label(g, font, groupName(row.header()), left + 18, ry + 4, rowRight - left - 44, hover ? textBright() : text());
                String count = String.valueOf(row.count());
                g.drawString(font, count, rowRight - 6 - font.width(count), ry + 4, textMuted(), false);
            } else {
                NodeType type = row.item();
                boolean selected = open && type == target;
                panel(g, left, ry, rowRight - left, ROW_H, selected, hover && !selected);
                int width = rowRight - left, textX = left + (selected ? 10 : 8);
                label(g, font, name(type), textX, ry + 4, (width > 240 ? 150 : width) - (selected ? 18 : 16), selected ? textBright() : text());
                if (width > 240) {
                    String pins = I18n.get(P + "guide.inputs") + " " + type.inputs + " → " + I18n.get(P + "guide.outputs") + " " + type.outputs;
                    label(g, font, pins, left + 150, ry + 4, width - 158, textMuted());
                }
                if (type.paramNames.length > 0 && width > 340) {
                    label(g, font, String.join(", ", type.paramNames), left + 250, ry + 4, width - 258, textFaint());
                }
                if (hover) hovered = type;
            }
        }
        g.disableScissor();
        if (page.total() == 0) {
            label(g, font, I18n.get(S + "guide.no_results"), left + 6, listTop + 4, rowRight - left - 12, textMuted());
        }
        if (max > 0) {
            int[] sb = thumb(rowRight, listTop, listBot, page.total());
            boolean onThumb = mx >= sb[0] && mx < sb[0] + sb[2] && my >= sb[1] && my < sb[1] + sb[3];
            scrollbar(g, sb[0], listTop, listBot - listTop, sb[1], sb[3], onThumb);
        }

        if (!open) {
            // 底部一行：悬停行的说明；没悬停时给操作提示。 / Bottom line: the hovered node's description, or the usage hint.
            String line = hovered != null && I18n.exists(descriptionKey(hovered)) ? description(hovered) : I18n.get(S + "guide_hint");
            label(g, font, line, left, bottom - HINT_H + 5, right - left, textMuted());
        } else {
            boolean collapseHover = mx >= left && mx < left + 64 && my >= listBot + 2 && my < listBot + 2 + COLLAPSE_H;
            button(g, font, left, listBot + 2, 64, COLLAPSE_H, I18n.get(S + "collapse"), ButtonState.NORMAL, collapseHover);
            drawPane(g, paneX, paneWidth(usable(left, right)), bottom, mx, my);
        }
        if (replayHover && tooltip != null) g.renderTooltip(font, Component.literal(tooltip), mx, my);
    }

    /** 详情面板：可折叠的节点样例 + 名称 / 枚举名 / 入出 / 参数 + 换行说明，样例与文字共用一个
     *  滚动区（高样例不再挤掉文字）。 / The detail pane: a collapsible node sample plus name /
     *  enum id / pins / parameters and the wrapped description, all in one scroll area (a tall
     *  sample no longer squeezes the text out). */
    private void drawPane(GuiGraphics g, int paneX, int paneW, int bottom, int mx, int my) {
        Font font = h.font();
        int top = h.cy(), tx = paneX + 10, innerRight = paneX + paneW - 10;
        g.fill(paneX, top, paneX + paneW, bottom, insetBg());
        g.renderOutline(paneX, top, paneW, bottom - top, sysBorder());
        int innerBot = bottom - 8;
        // 样例：本次访问里画不出的类型退回纯文字、不再重试。 / The sample: a type that cannot be
        // drawn falls back to text only and is not retried during this visit.
        GraphNode sample = null;
        GraphEditor.EditState editSt = null;
        float zoom = 1f;
        int sampleH = 0;
        if (!panelTextOnly && !undrawable.contains(target)) {
            try {
                sample = new GraphNode(1, target, 0, 0);
                if (target == NodeType.COMMENT) sample.displayText = name(target);
                zoom = Math.min(1f, (paneW - 20f) / Math.max(1, NodeRenderer.nw(sample)));
                int editH = 0;
                if (sampleEditExpanded && target != NodeType.COMMENT) {
                    editSt = NodeEditStateFactory.createIdlePreview(new NodeGraph(), sample);
                    editH = Math.round(EditPanel.calcRenderHeight(sample, zoom, editSt) * zoom);
                }
                sampleH = Math.round(NodeRenderer.nh(sample) * zoom) + editH + 8;
            } catch (RuntimeException | LinkageError e) {
                undrawable.add(target);
                sample = null;
                editSt = null;
            }
        }
        int y = top + 6;
        indicator = null;
        var lines = guideDescLines(target, paneW - 30);
        int textH = 12 + 12 + (target.paramNames.length > 0 ? 12 : 0) + 6 + lines.size() * 11 + 4;
        int contentH = sampleH + textH;
        int viewH = innerBot - y;
        int max = Math.max(0, contentH - viewH);
        if (detailScroll < 0) detailScroll = 0;
        if (detailScroll > max) detailScroll = max;

        g.enableScissor(paneX + 1, y, paneX + paneW - 1, innerBot);
        int cy = y - detailScroll;
        if (sample != null) {
            int originY = cy + 2;
            float sampleZoom = zoom; // lambda 要求实际上的最终 / the lambda needs an effectively-final capture
            var editMap = editSt != null
                ? Map.<Integer, GraphEditor.EditState>of(sample.id, editSt)
                : Map.<Integer, GraphEditor.EditState>of();
            NodeRenderer.renderPreviewNodes(g, v -> tx + v * sampleZoom, v -> originY + v * sampleZoom,
                sampleZoom, List.of(sample), null, editMap);
            // 节点自带 ▶/▼ 的命中区（与 GraphHitTester 同几何：节点右上 (nw-22, 2) 起 12px 见方）。
            // The node's own ▶/▼ hit rect (same geometry as GraphHitTester: top-right of the node
            // body at (nw-22, 2), 12px square).
            if (target != NodeType.COMMENT && NodeRenderer.hasExpandIndicator(target)) {
                indicator = new int[]{
                    tx + Math.round((NodeRenderer.nw(sample) - 22) * sampleZoom),
                    originY + Math.round(2 * sampleZoom),
                    Math.max(4, Math.round(12 * sampleZoom)),
                };
            }
            cy += sampleH;
        }
        g.drawString(font, name(target), tx, cy, accentBright(), false);
        String id = target.name();
        g.drawString(font, id, innerRight - font.width(id), cy, textFaint(), false);
        cy += 12;
        String meta = I18n.get(P + "guide.inputs") + " " + target.inputs + "    " + I18n.get(P + "guide.outputs") + " " + target.outputs;
        g.drawString(font, meta, tx, cy, textMuted(), false);
        cy += 12;
        if (target.paramNames.length > 0) {
            String params = I18n.get(S + "guide_params") + " " + String.join(", ", target.paramNames);
            g.drawString(font, font.plainSubstrByWidth(params, paneW - 36), tx, cy, textFaint(), false);
            cy += 12;
        }
        rule(g, paneX + 6, cy, paneX + paneW - 6);
        cy += 6;
        for (String line : lines) {
            g.drawString(font, line, tx, cy, text(), false);
            cy += 11;
        }
        g.disableScissor();
        if (max > 0) {
            int track = viewH, thumbH = Math.max(10, track * viewH / Math.max(1, contentH));
            int thumbY = y + (track - thumbH) * detailScroll / max;
            g.fill(innerRight + 3, y, innerRight + 5, innerBot, insetBg());
            g.fill(innerRight + 3, thumbY, innerRight + 5, thumbY + thumbH, scrollThumb());
        }
    }

    /** 说明文字逐行换行；缺说明时用占位文案。 / The description wrapped into lines, with the
     *  placeholder when it is missing. */
    private List<String> guideDescLines(NodeType type, int width) {
        var out = new java.util.ArrayList<String>();
        String remaining = description(type);
        while (!remaining.isEmpty() && width > 0) {
            String chunk = h.font().plainSubstrByWidth(remaining, width);
            if (chunk.isEmpty()) break;
            out.add(chunk);
            if (chunk.length() >= remaining.length()) break;
            remaining = remaining.substring(chunk.length());
        }
        return out;
    }

    /** 组头的折叠箭头：折叠时指向右，展开时指向下。 / The header arrow: pointing right when folded, down when open. */
    private static void triangle(GuiGraphics g, int x, int y, boolean folded, int color) {
        if (folded) {
            g.fill(x, y, x + 1, y + 5, color);
            g.fill(x + 1, y + 1, x + 2, y + 4, color);
            g.fill(x + 2, y + 2, x + 3, y + 3, color);
        } else {
            g.fill(x, y, x + 5, y + 1, color);
            g.fill(x + 1, y + 1, x + 4, y + 2, color);
            g.fill(x + 2, y + 2, x + 3, y + 3, color);
        }
    }

    /** 这一组里当前命中搜索的类型数。 / How many of the group's types currently match the search. */
    private int shownCount(Group group, String query) {
        int count = 0;
        for (var type : group.types()) {
            if (EditorSettingsGuideIndex.matches(type, query, EditorSettingsGuideTab::name, EditorSettingsGuideTab::description)) count++;
        }
        return count;
    }

    private static String groupName(Group group) {
        return group.category() == null ? I18n.get(S + "guide.group_other") : I18n.get(group.category().langKey);
    }

    private static String descriptionKey(NodeType type) { return P + "guide." + type.name(); }

    private static String name(NodeType type) { return I18n.get(type.displayName); }

    private static String description(NodeType type) {
        return I18n.exists(descriptionKey(type)) ? I18n.get(descriptionKey(type)) : I18n.get(S + "guide_missing");
    }
}
