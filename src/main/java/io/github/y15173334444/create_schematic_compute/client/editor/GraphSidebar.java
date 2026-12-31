package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.EditorTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

import java.util.List;
import java.util.Locale;

/**
 * 图编辑器右缘侧边栏：常驻图标条 + 板块面板（方块 / 节点库）。图名在玩家侧就是方块名，
 * 所以图名编辑与宿主方块机制同住「方块」板块。
 * 图标条用**自制像素图标**（16×16 手绘位图 + 悬停提示，不用字形/符号）；最上方那行是
 * **图标条宽度开关**：收起态 22px 竖排「展开侧栏」，展开态向左延伸、每个图标右侧露出文字
 * （CJK 竖排，其他语言整行转 90°）；网格吸附、
 * 工具栏置底、封装导入导出是图标条上的直控（原「工具」板块解散）。书签与设置是单动作
 * 图标；性能监视器含实时监控和测试报告，终端面板是 CSC 控制台（服务端命令回执 +
 * 输入行，原 ` / ` 叠加层整体搬入）。设计与拍板见 docs/graph-editor-sidebar-plan.md。
 * The graph editor's right-edge sidebar: a permanent icon rail plus a section panel
 * (block / node library — players read the graph name as the block's name). The rail
 * uses **self-drawn pixel icons** (hand-authored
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

    /** 板块：NONE=面板收起（图标条仍在）。书签/设置/直控不入板块枚举。
     *  Sections: NONE = panel collapsed (the rail stays). Bookmarks/settings/toggles
     *  are not sections. */
    enum Section { NONE, GRAPH, NODES, FILES, RADAR_VISUAL, RADAR_SCAN, BLOCK_PANEL, AMPLIFIER_MONITOR, MONITOR_SETTINGS, MONITOR, TERMINAL }

    /** 图标条项目（自上而下；设置沉底）。包级：项目表的测试要读。
     *  Rail items (top to bottom; settings docked at the bottom). Package-private: the
     *  item-table test reads it. */
    enum RailItem { EXPAND, NODES, GRAPH, BOOKMARKS, SNAP, TBAR, FILES, MONITOR, TERMINAL, SETTINGS }

    /** 全部宿主共有的翻页项（「显示布局」不再是图标条项：它住在「方块」页里）。
     *  The page items every host has (Display Layout is no longer a rail item: it lives
     *  inside the Block page). */
    private static final List<RailItem> COMMON_PAGE_ITEMS = List.of(RailItem.NODES, RailItem.GRAPH,
        RailItem.BOOKMARKS, RailItem.SNAP, RailItem.TBAR, RailItem.FILES, RailItem.MONITOR, RailItem.TERMINAL);
    private int railPage;

    private List<RailItem> pageItems() { return COMMON_PAGE_ITEMS; }

    private final GraphEditor ed;
    private Section open = Section.NONE;
    /** 上一帧是否在子图（进子图自动展开「方块」板块，返回键始终可达）。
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
    /** 「方块」页直控/页入口的按压反馈（声音 + 短促提亮）：索引与时刻。
     *  Press feedback for the Block page's toggles/entries (click sound + brief brighten). */
    private static final long BLOCK_PRESS_MS = 140;
    private int blockPressedIndex = -1;
    private long blockPressedAt;
    /** 最近一次浮窗打开的时刻（图/文件/节点库/书签共用一口钟）。
     *  When the current flyout opened (one clock shared by graph/files/nodes/bookmarks). */
    private long flyoutOpenedAt;

    /** 雷达设置页（页内草稿；离开即丢弃）。 / Radar pages (in-page drafts; leaving discards them). */
    private RadarVisualPanel radarVisual;
    private RadarScanPanel radarScan;
    /** 第三方「方块」设置页（API 注册；离开即丢弃页对象）。 / A third-party Block settings
     *  page (API-registered; the page object drops on leaving). */
    private BlockSettingsPage blockSettingsPage;
    private String blockSettingsTitle = "";
    /** 全息显示器「屏幕设置」页（页内草稿；离开即丢弃）。 / The monitor's Screen Settings
     *  page (an in-page draft; leaving discards it). */
    private MonitorSettingsPage monitorSettings;
    /** 全息显示器「方块」页里的显示布局工具段（只在显示布局模式进行中存在；离开即丢弃）。
     *  The monitor's display-layout tools section inside the Block page (alive only while
     *  display-layout mode runs; dropped on leaving). */
    private DisplayToolsPanel displayTools;
    /** 功放电脑「监听音频」页（只有滚动状态；离开即丢弃）。 / The amplifier computer's Monitor
     *  Audio page (scroll state only; dropped on leaving). */
    private AmplifierMonitorPanel amplifierMonitor;

    GraphSidebar(GraphEditor ed) { this.ed = ed; }

    // 共享的是面板当前可见的行。旁观不切真实页面、不读取本地文件、不执行控制台命令。
    // Share visible rows only. A spectator never navigates real pages, opens files or executes commands.
    private CompoundTag panel;
    private List<String> panelRows = List.of();
    private ArMonitorReport panelReport;

    void capturePanel(CompoundTag tag, boolean display) {
        tag.putInt("section", open.ordinal());
        tag.putInt("page", railPage);
        tag.putBoolean("expanded", railExpanded);
        switch (open) {
            case GRAPH -> {
                if (display) {
                    if (displayTools != null) displayTools.capturePanel(tag);
                } else {
                    if (ed.isGraphNameEditing() && !ed.isInSubGraph())
                        tag.put("name", ArGraphPresentation.field(ed.topBarNameEdit, 32));
                    if (!addonTitles.isEmpty()) captureRows(tag, addonTitles, PANEL_W - 16);
                }
            }
            case FILES -> {
                tag.putInt("filePage", filesView.ordinal());
                if (filesView == FilesView.IMPORT) {
                    tag.putInt("fileCount", filesList.size());
                    int first = Math.clamp(filesScroll, 0, importMaxScroll());
                    tag.putInt("fileScroll", first);
                    int count = Math.min(filesList.size() - first, Math.min(96, importVisibleRows()));
                    var names = new java.util.ArrayList<String>();
                    for (int i = 0; i < count; i++) names.add(importName(first + i));
                    captureRows(tag, names, importListRect()[2] - 8);
                } else if (filesView == FilesView.EXPORT && exportNameBox != null)
                    tag.put("export", ArGraphPresentation.field(exportNameBox, 64));
            }
            case TERMINAL -> {
                var core = ed.console.core;
                var ir = inputRowRect();
                int rows = Math.max(0, (ir[1] - panelRect()[1] - 32) / 10);
                captureRows(tag, core.visibleOutput(rows).reversed(), ir[2]);
                String input = Minecraft.getInstance().font.plainSubstrByWidth("> " + core.inputLine(), ir[2] - 8);
                tag.putString("input", ArGraphPresentation.limit(input.substring(Math.min(2, input.length())), 256));
                tag.putBoolean("inputFocus", core.isFocused());
                tag.putInt("cursor", core.caretIndex());
                tag.putBoolean("waiting", core.isAwaitingResponse());
                tag.putBoolean("timedOut", core.isResponseTimedOut());
            }
            case MONITOR -> captureMonitor(tag);
            case RADAR_SCAN -> { if (radarScan != null) radarScan.capturePanel(tag); }
            case RADAR_VISUAL -> { if (radarVisual != null) radarVisual.capturePanel(tag); }
            case MONITOR_SETTINGS -> { if (monitorSettings != null) monitorSettings.capturePanel(tag); }
            case AMPLIFIER_MONITOR -> { if (amplifierMonitor != null) tag.putInt("scroll", amplifierMonitor.scroll); }
            case BLOCK_PANEL -> {
                tag.putString("title", ArGraphPresentation.limit(blockSettingsTitle, 96));
                if (blockSettingsPage != null) blockSettingsPage.capturePanel(tag);
            }
            default -> { }
        }
    }

    // 传输预算优先留给最近的可见行。旁观窗口较小时先裁剪，再按时间正序贴底绘制。
    // Send newest visible rows first to fit the budget. Clip to the viewer's height before drawing oldest first.
    static List<String> visibleTerminalRows(List<String> newestFirst, int rows) {
        return newestFirst.subList(0, Math.clamp(rows, 0, newestFirst.size())).reversed();
    }

    private static void captureRows(CompoundTag tag, List<String> lines, int width) {
        var rows = new ListTag();
        int remaining = 2048;
        for (String line : lines) {
            if (rows.size() == 96 || remaining <= 0) break;
            String s = Minecraft.getInstance().font.plainSubstrByWidth(line, width);
            s = ArGraphPresentation.limit(s, Math.min(remaining, 192));
            rows.add(StringTag.valueOf(s));
            remaining -= s.length();
        }
        tag.put("rows", rows);
    }

    void applyPanel(CompoundTag tag) {
        if (!ed.spectatorView()) return;
        // 避开 setSection/openFilesView 的提交、查询和第三方构件生命周期。
        // Bypass setSection/openFilesView, including commit, query and addon lifecycle hooks.
        panel = tag;
        railExpanded = tag.getBoolean("expanded");
        railPage = Math.clamp(tag.getInt("page"), 0, COMMON_PAGE_ITEMS.size() - 1);
        int section = tag.getInt("section");
        open = section < 0 || section >= Section.values().length ? Section.NONE : Section.values()[section];
        wasInSubGraph = ed.isInSubGraph();
        var strings = tag.getList("rows", Tag.TAG_STRING);
        panelRows = strings.stream().limit(96).map(t -> ArGraphPresentation.limit(t.getAsString(), 192)).toList();
        if (monitorSettings != null && open != Section.MONITOR_SETTINGS) monitorSettings.discard();
        if (open != Section.MONITOR_SETTINGS) monitorSettings = null;
        if (open != Section.RADAR_VISUAL) radarVisual = null;
        if (open != Section.RADAR_SCAN) radarScan = null;
        if (open != Section.AMPLIFIER_MONITOR) amplifierMonitor = null;
        if (open != Section.GRAPH || !displayModeActive()) displayTools = null;
        if (ed.topBarNameEdit != null && (open != Section.GRAPH || !tag.contains("name")))
            ed.topBarNameEdit.setFocused(false);
        switch (open) {
            case GRAPH -> {
                if (displayModeActive()) inlineTools().applyPanel(tag);
                else if (!ed.isInSubGraph() && tag.contains("name")) {
                    if (ed.topBarNameEdit == null) {
                        ed.topBarNameEdit = new EditBox(Minecraft.getInstance().font, 0, 0, 140, 16, Component.empty());
                        ed.topBarNameEdit.setMaxLength(32);
                        ed.topBarNameEdit.setBordered(false);
                        ed.topBarNameEdit.setEditable(false);
                    }
                    ArGraphPresentation.reflect(ed.topBarNameEdit, tag.getCompound("name"), 32);
                }
            }
            case FILES -> {
                int index = tag.getInt("filePage");
                filesView = index < 0 || index >= FilesView.values().length ? FilesView.MAIN : FilesView.values()[index];
                filesScroll = Math.clamp(tag.getInt("fileScroll"), 0, 1_000_000);
                if (filesView == FilesView.EXPORT) {
                    if (exportNameBox == null) {
                        exportNameBox = new EditBox(Minecraft.getInstance().font, 0, 0, PANEL_W - 16, 16, Component.empty());
                        exportNameBox.setEditable(false);
                    }
                    ArGraphPresentation.reflect(exportNameBox, tag.getCompound("export"), 64);
                }
            }
            case RADAR_SCAN -> {
                if (ed.host.radarSettingsSource() == null) break;
                if (radarScan == null) radarScan = new RadarScanPanel(ed.host.radarSettingsSource(), () -> {});
                radarScan.applyPanel(tag);
            }
            case RADAR_VISUAL -> {
                if (ed.host.radarSettingsSource() == null) break;
                if (radarVisual == null) radarVisual = new RadarVisualPanel(ed.host.radarSettingsSource(), () -> {});
                radarVisual.applyPanel(tag);
            }
            case MONITOR_SETTINGS -> {
                if (ed.host.displayToolsSource() == null) break;
                if (monitorSettings == null) monitorSettings = new MonitorSettingsPage(ed.host.displayToolsSource(), () -> {});
                monitorSettings.applyPanel(tag);
            }
            case AMPLIFIER_MONITOR -> {
                if (ed.host.amplifierMonitorSource() == null) break;
                if (amplifierMonitor == null) amplifierMonitor = new AmplifierMonitorPanel(ed.host.amplifierMonitorSource(), () -> {});
                amplifierMonitor.scroll = Math.max(0, tag.getInt("scroll"));
            }
            case BLOCK_PANEL -> blockSettingsTitle = ArGraphPresentation.limit(tag.getString("title"), 96);
            case MONITOR -> applyMonitor(tag);
            default -> { }
        }
    }

    Section openSection() { return open; }
    // 断线只记导航。表单、文件名、终端输入和插件页面均不跨连接。
    // Keep navigation only. Forms, file names, console input and addon pages stay session-local.
    record Navigation(Section section, int page, boolean expanded) {}

    Navigation navigation() {
        return new Navigation(open, railPage, railExpanded);
    }

    void restoreNavigation(Navigation nav) {
        railExpanded = nav.expanded();
        railPage = Math.clamp(nav.page(), 0, COMMON_PAGE_ITEMS.size() - 1);
        wasInSubGraph = ed.isInSubGraph();
        setSection(switch (nav.section()) {
            case BLOCK_PANEL, MONITOR_SETTINGS, RADAR_SCAN, RADAR_VISUAL, AMPLIFIER_MONITOR -> Section.GRAPH;
            default -> nav.section();
        });
    }

    boolean isNodesOpen() { return open == Section.NODES; }
    void close() { setSection(Section.NONE); }

    private void setSection(Section s) {
        if (open == Section.GRAPH && s != Section.GRAPH) ed.unfocusNameEdit();
        if (open == Section.TERMINAL && s != Section.TERMINAL) unfocusTerminal();
        // 离开「文件」面板复位分视图（重开即主视图；改名框/滚动态一并清）。
        // Leaving the Files panel resets the sub-views (reopen lands on MAIN; the name box
        // and scroll state clear with it).
        if (open == Section.FILES && s != Section.FILES) closeFilesView();
        // 离开节点库：中断进行中的拖动建点（虚影不得越过面板关闭留在屏幕上）。
        // Leaving the node library aborts an in-flight drag (no ghost may outlive the panel).
        if (open == Section.NODES && s != Section.NODES) ed.cancelNodeLibraryDrag();
        if (open != s && (open == Section.RADAR_VISUAL || open == Section.RADAR_SCAN)) {
            radarVisual = null;
            radarScan = null;
        }
        if (open != s && open == Section.AMPLIFIER_MONITOR) amplifierMonitor = null;
        if (open != s && open == Section.BLOCK_PANEL) {
            blockSettingsPage = null;
            blockSettingsTitle = "";
        }
        if (open != s && open == Section.MONITOR_SETTINGS) {
            // 草稿随页丢弃：先撤销它对 2D 显示画布的宽/长预览覆写。
            // The draft drops with the page: first clear its width/length preview override
            // on the 2D display canvas.
            if (monitorSettings != null) monitorSettings.discard();
            monitorSettings = null;
        }
        if (open == Section.GRAPH && s != Section.GRAPH && displayTools != null) {
            // 离开「方块」页（显示布局模式下就是离开工具段）：提交未落定的缩放/旋转，
            // 取消未完成的排序。
            // Leaving the Block page (the tool section in display-layout mode): commit its
            // pending scale/rotation and cancel an unfinished reorder.
            displayTools.leaving();
            displayTools = null;
        }
        open = s;
        if (s == Section.BLOCK_PANEL && blockSettingsPage == null) {
            // 页对象缺席 = 直接进页的非法路径；退回「方块」板块（页只能经行点击打开）。
            // A missing page object means an illegal direct entry; fall back to the Block
            // section (pages only open through a row click).
            open = Section.GRAPH;
        }
        if (s == Section.RADAR_VISUAL || s == Section.RADAR_SCAN) {
            RadarSettingsSource source = ed.host.radarSettingsSource();
            if (source == null) {
                open = Section.NONE;
            } else if (s == Section.RADAR_VISUAL) {
                radarVisual = new RadarVisualPanel(source, this::backToBlockSection);
            } else {
                radarScan = new RadarScanPanel(source, this::backToBlockSection);
            }
        }
        if (s == Section.AMPLIFIER_MONITOR) {
            AmplifierMonitorSource source = ed.host.amplifierMonitorSource();
            // 页只能经「方块」页的入口行打开；数据缝缺席是非法路径。
            // The page only opens through the Block page's entry row; a missing data seam is
            // an illegal path.
            if (source == null) open = Section.GRAPH;
            else amplifierMonitor = new AmplifierMonitorPanel(source, this::backToBlockSection);
        }
        if (s == Section.MONITOR_SETTINGS) {
            DisplayToolsSource source = ed.host.displayToolsSource();
            // 页只能经入口行打开；数据缝缺席同样是非法路径，退回「方块」板块。
            // The page only opens through its entry rows; a missing data seam is the same
            // illegal path, so fall back to the Block section.
            if (source == null) {
                open = Section.GRAPH;
            } else {
                // 取消/应用/返回总是回「方块」页（显示布局模式下该页即工具段）。
                // Cancel/Apply/Back always return to the Block page (in display-layout mode
                // that page is the tools section).
                monitorSettings = new MonitorSettingsPage(source, this::backFromSettings);
            }
        }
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

    private int railX() { return ed.host.canvasWidth() - width(); }

    /** 展开态宽度：图标 16 + 间距 4 + 最长标签 + 两侧留白（按当前语言实测）。
     *  Expanded width: icon 16 + gap 4 + the widest label + padding (measured live). */
    private int expandedRailWidth() {
        var mc = Minecraft.getInstance();
        int widest = Math.max(mc.font.width(expandLabel()), mc.font.width(railLabel(RailItem.SETTINGS)));
        for (RailItem k : pageItems()) widest = Math.max(widest, mc.font.width(railLabel(k)));
        return 3 + 16 + 4 + widest + 6;
    }

    /** 图标条项目的文字（收起态作悬停提示，展开态作图标右侧的行内标签）。
     *  An item's label (hover tip when collapsed, inline label beside the icon when
     *  expanded). */
    private String railLabel(RailItem k) {
        return switch (k) {
            case EXPAND -> expandLabel();
            case NODES -> I18n.get("gui.create_schematic_compute.sidebar.nodes");
            // 图名在玩家侧就是方块名，分类归「方块」：全部宿主共用这个标签与图标。
            // The graph name is the block's name from the player's view, so it is
            // classified under "Block" — every host shares this label and icon.
            case GRAPH -> I18n.get("gui.create_schematic_compute.sidebar.block");
            case BOOKMARKS -> I18n.get("gui.create_schematic_compute.sidebar.bookmark");
            case SNAP -> I18n.get("gui.create_schematic_compute.grid");
            case TBAR -> I18n.get(ed.renderer.toolbarAtBottom()
                ? "gui.create_schematic_compute.sidebar.toolbar_bottom"
                : "gui.create_schematic_compute.sidebar.toolbar_top");
            case FILES -> I18n.get("gui.create_schematic_compute.sidebar.files_panel");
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

    private SidebarRailLayout railLayout() {
        var screen = ed.host.asScreen();
        int w = width();
        int expandHeight = railExpanded ? SidebarRailLayout.ITEM_HEIGHT : expandTabHeight();
        return new SidebarRailLayout(screen.width - w, w, screen.height, expandHeight, pageItems().size(), railPage);
    }

    private int[] panelRect() {
        // 弹出动画：面板从图标条底下滑出；偏移进几何单源，渲染与命中一起动。
        // Pop animation: the panel slides out from under the rail; the offset lives in
        // this single-source rect so render and hit-testing move together.
        int pw = switch (open) {
            case TERMINAL -> TERM_W;
            case MONITOR -> PerfMonitorLayout.width(railX());
            default -> PANEL_W;
        };
        return new int[]{railX() - pw + flyoutDx(pw), 0, pw, ed.host.canvasHeight()};
    }

    /** 「方块」板块图名行矩形（渲染与命中同用）。
     *  The "Block" section's name-row rect (shared by render + hit). */
    int[] nameRowRect() {
        int[] p = panelRect();
        return new int[]{p[0] + 8, 26, PANEL_W - 16, 20};
    }

    /** 「方块」板块子图返回按钮矩形（渲染与命中同用）。
     *  The "Block" section's sub-graph Back button rect (shared by render + hit). */
    int[] backRect() {
        int[] p = panelRect();
        return new int[]{p[0] + 8, 50, PANEL_W - 16, 20};
    }

    /** 合并格（雷达宿主）里方块机制两行的行高与间距。
     *  Row height and pitch of the two block-mechanic rows in the merged slot (radar hosts). */
    private static final int BLOCK_ROW_H = 20;
    private static final int BLOCK_ROW_PITCH = 26;
    /** 直控行首行 y：主图在图名行（26..46）下，子图在返回键（50..70）下。
     *  First direct-toggle row y: below the name row (26..46) on main graphs, below the
     *  Back button (50..70) inside sub-graphs. */
    private int blockToggleTop() {
        return ed.isInSubGraph() ? 80 : 54;
    }

    /** 直控第一行：0=多目标/单目标，1=自动/手动（两个半宽按钮）。
     *  Direct-toggle row 1: 0 = multi/single target, 1 = auto/manual (two half-width buttons). */
    int[] blockToggleRect(int i) {
        int[] p = panelRect();
        int x = p[0] + 8, w = PANEL_W - 16;
        int half = (w - 4) / 2;
        return new int[]{(i == 0) ? x : x + half + 4, blockToggleTop(), half, BLOCK_ROW_H};
    }

    /** 直控第二行：0=玩家，1=生物，2=结构（三等分）。 / Direct-toggle row 2: 0 = players,
     *  1 = mobs, 2 = Sable (three equal buttons). */
    int[] blockFilterRect(int i) {
        int[] p = panelRect();
        int x = p[0] + 8, w = PANEL_W - 16;
        int gap = 4, bw = (w - 2 * gap) / 3;
        return new int[]{x + i * (bw + gap), blockToggleTop() + BLOCK_ROW_PITCH, bw, BLOCK_ROW_H};
    }

    /** 宿主在「方块」页的直控行数：雷达 2（模式/锁定、三个过滤），全息显示器 1（HUD 模式），
     *  其余 0。 / How many direct-toggle rows a host has on the Block page: radar 2 (mode/lock,
     *  the three filters), monitor 1 (HUD mode), everyone else 0. */
    private int blockDirectRows() {
        if (ed.host.supportsRadarSettings()) return 2;
        if (ed.host.supportsDisplayTools()) return 1;
        return 0;
    }

    /** 宿主的机制入口行数：雷达 2（视觉效果/扫描设置），全息显示器 2（屏幕设置/显示布局），
     *  其余 0。 / How many mechanic-entry rows a host has: radar 2 (visual effects / scan
     *  settings), monitor 2 (screen settings / display layout), everyone else 0. */
    private int blockEntryRows() {
        if (ed.host.supportsRadarSettings()) return 2;
        if (ed.host.supportsDisplayTools()) return 2;
        if (ed.host.supportsAmplifierMonitor()) return 1;
        return 0;
    }

    /** 全息显示器的 HUD 模式直控行（整行一个开关，渲染与命中同用）。
     *  The monitor's HUD-mode direct-toggle row (one full-width switch; shared by render + hit). */
    int[] blockHudRect() {
        int[] p = panelRect();
        return new int[]{p[0] + 8, blockToggleTop(), PANEL_W - 16, BLOCK_ROW_H};
    }

    /** 方块机制行动作矩形（渲染与命中同用）：雷达 0=视觉效果、1=扫描设置；全息显示器
     *  0=屏幕设置、1=显示布局。直控行之后。 / Block-mechanic row rects (shared by render +
     *  hit): radar 0 = visual effects, 1 = scan settings; monitor 0 = screen settings,
     *  1 = display layout. After the direct-toggle rows. */
    int[] blockRowRect(int i) {
        int[] p = panelRect();
        int top = blockToggleTop() + blockDirectRows() * BLOCK_ROW_PITCH;
        return new int[]{p[0] + 8, top + i * BLOCK_ROW_PITCH, PANEL_W - 16, BLOCK_ROW_H};
    }

    /** 第三方方块设置页入口行（API 注册；渲染与命中同用）：排在本宿主的机制行（直控 +
     *  入口）之后，没有机制行的宿主紧跟图名/返回键。/ Third-party Block settings entry rows
     *  (API-registered; shared by render + hit): after this host's mechanic rows (direct
     *  toggles + entries), or right under the name/back row on hosts without any.
     *  @param i 面板序位 / the panel index
     *  @return 行矩形 / the row rect */
    int[] blockPanelRowRect(int i) {
        int[] p = panelRect();
        int top = blockToggleTop() + (blockDirectRows() + blockEntryRows()) * BLOCK_ROW_PITCH;
        return new int[]{p[0] + 8, top + i * BLOCK_ROW_PITCH, PANEL_W - 16, BLOCK_ROW_H};
    }

    /** 建点落位：钉住菜单添加的节点统一落在**可见画布中心**——浮窗左侧空档的中点、
     *  高度取一半。不再追随最近瞄准点：那个点常常正好在被浮窗盖住的区域，节点加完看不见。
     *  Placement point for pinned-menu adds: the centre of the visible canvas (midway of
     *  the free gap left of any open flyout, half height). It no longer follows the last
     *  aim point — that point often sits under the flyout and the new node lands invisible. */
    double[] canvasAim() {
        return new double[]{flyoutLeft() * 0.5, ed.host.canvasHeight() * 0.5};
    }

    /** 点是否落在侧栏（图标条或当前浮窗）上——节点库拖放的「放回原处 = 取消」区。
     *  Whether the point lands on the sidebar (rail or the open flyout) — the library
     *  drag's "drop it back = cancel" zone. */
    boolean overFlyout(double mx, double my) {
        int rx = railX();
        if (mx >= rx) return true;
        if (open == Section.NONE) return false;
        return mx >= flyoutLeft();
    }

    /** 当前浮窗（板块面板 / 钉住节点库）的左缘；没有浮窗时就是图标条左缘。
     *  Left edge of the open flyout (section panel / pinned node library); the rail's own
     *  left edge when none is open. */
    private int flyoutLeft() {
        int rx = railX();
        if (open == Section.GRAPH || open == Section.FILES || open == Section.BLOCK_PANEL
            || open == Section.AMPLIFIER_MONITOR || open == Section.MONITOR_SETTINGS) return rx - PANEL_W;
        if (open == Section.MONITOR) return rx - PerfMonitorLayout.width(rx);
        if (open == Section.TERMINAL) return rx - TERM_W;
        if (open == Section.NODES) return (int) (rx - 2 - Math.max(ed.renderer.menuWidth(), 161));
        return rx;
    }

    /** 浮窗左缘的对外只读面：显示布局画布按它让位（渲染与命中同用这一份几何）。
     *  The flyout's left edge for outsiders: the display-layout canvas yields to it (render
     *  and hit-testing share this one geometry).
     *  @return 浮窗左缘的 x / the flyout's left edge */
    int flyoutLeftEdge() { return flyoutLeft(); }

    /** 按压曲线：1（刚按下）→ 0（回弹完），不是被按下的项目则为 0。
     *  Press curve: 1 at the click falling to 0 (0 for any other item). */
    private float pressAmount(RailItem k) {
        if (pressedItem != k) return 0f;
        long dt = System.currentTimeMillis() - pressedAt;
        if (dt < 0 || dt >= PRESS_MS) { pressedItem = null; return 0f; }
        return (float) Math.sin(Math.PI * dt / PRESS_MS);
    }

    /** 浮窗本帧的弹出偏移（加到 x 上：正值朝图标条一侧，动画结束后为 0）。
     *  This frame's flyout offset (added to x: positive toward the rail, 0 once done). */
    int flyoutDx(int dist) {
        return EditorSettingsMotion.flyoutOffset(flyoutOpenedAt, System.currentTimeMillis(), dist);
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

    /** 显示布局模式是否进行中（宿主没给数据缝 = 没有显示模式）。 / Whether display-layout
     *  mode is active (a host without the seam has no display mode). */
    private boolean displayModeActive() {
        DisplayToolsSource source = ed.host.displayToolsSource();
        return source != null && source.displayModeActive();
    }

    /** 显示布局模式下点开会先退出显示布局模式的图标条项目：全部面板项（「方块」是模式所在，
     *  「展开/吸附/工具栏」是开关不是面板）。
     *  Rail items whose click leaves display-layout mode first — every panel item (Block is
     *  where the mode lives, and expand/snap/toolbar are toggles, not panels). */
    private static boolean retractsMode(RailItem k) {
        return k == RailItem.BOOKMARKS || k == RailItem.NODES || k == RailItem.FILES
            || k == RailItem.MONITOR || k == RailItem.TERMINAL || k == RailItem.SETTINGS;
    }

    /** 图标条在显示布局模式下切到别的面板前先收回模式：落定工具段并走数据缝退模式（数据缝的退
     *  模式会收起侧栏）；随后的目标面板由调用方打开。
     *  Retracts display-layout mode before the rail switches to another panel: settles the
     *  tools section and leaves the mode through the data seam (the seam's leave closes the
     *  sidebar); the caller opens the target panel next. */
    private void retractDisplayModeForPanel() {
        if (displayTools != null) {
            displayTools.leaving();
            displayTools = null;
        }
        DisplayToolsSource source = ed.host.displayToolsSource();
        if (source == null) return;
        source.leaveDisplayMode();
    }

    // ── 渲染 / render ──

    void render(GuiGraphics g, int mx, int my) {
        // 进子图自动展开「方块」板块（返回键一击可达）/ auto-open "Graph" on sub-graph entry
        boolean sub = ed.isInSubGraph();
        if (!ed.spectatorView() && sub && !wasInSubGraph && open == Section.NONE) { closeBookmarksFlyout(); setSection(Section.GRAPH); }
        wasInSubGraph = sub;

        int w = ed.host.canvasWidth(), h = ed.host.canvasHeight();
        int rx = railX();
        if (open == Section.GRAPH) renderGraphPanel(g, mx, my);
        if (open == Section.RADAR_VISUAL) renderRadarPanel(g, mx, my, true);
        if (open == Section.RADAR_SCAN) renderRadarPanel(g, mx, my, false);
        if (open == Section.BLOCK_PANEL) renderBlockSettingsPanel(g, mx, my);
        if (open == Section.AMPLIFIER_MONITOR) renderAmplifierMonitorPanel(g, mx, my);
        if (open == Section.MONITOR_SETTINGS) renderMonitorSettingsPanel(g, mx, my);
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
        var layout = railLayout();
        railPage = layout.page();
        drawRailTextTab(g, mx, my, layout.expand());
        for (int i = layout.firstItem(); i < layout.endItem(); i++) {
            RailItem item = pageItems().get(i);
            drawRailButton(g, mx, my, item, layout.item(i), railItemLit(item));
        }
        if (layout.pageCount() > 1) {
            drawPageButton(g, mx, my, layout, false);
            drawPageButton(g, mx, my, layout, true);
        }
        drawRailButton(g, mx, my, RailItem.SETTINGS, layout.settings(), false);
    }

    private boolean railItemLit(RailItem item) {
        return switch (item) {
            case NODES -> open == Section.NODES;
            case GRAPH -> open == Section.GRAPH || open == Section.RADAR_VISUAL
                || open == Section.RADAR_SCAN || open == Section.BLOCK_PANEL
                || open == Section.MONITOR_SETTINGS
                || open == Section.AMPLIFIER_MONITOR;
            case BOOKMARKS -> ed.viewBookmarks.panelVisible();
            case SNAP -> ed.gridSnapEnabled;
            case FILES -> open == Section.FILES;
            case MONITOR -> open == Section.MONITOR;
            case TERMINAL -> open == Section.TERMINAL;
            default -> false;
        };
    }

    private void drawPageButton(GuiGraphics g, int mx, int my, SidebarRailLayout layout, boolean next) {
        var r = layout.pageButton(next);
        boolean enabled = layout.canTurn(next);
        boolean hover = r.contains(mx, my);
        g.fill(r.x(), r.y(), r.x() + r.width(), r.y() + r.height(),
            enabled && hover ? NodeRenderer.HOV() : NodeRenderer.withAlpha(NodeRenderer.ACC(), 0x1C));
        g.renderOutline(r.x(), r.y(), r.width(), r.height(), NodeRenderer.CSB());
        int color = enabled ? (hover ? EditorTheme.get().textBright() : EditorTheme.get().iconIdle()) : EditorTheme.get().textDisabled();
        int cx = r.x() + r.width() / 2, cy = r.y() + r.height() / 2;
        for (int dy = -3; dy <= 3; dy++) {
            int x = cx + (next ? 1 : -1) * (1 - Math.abs(dy));
            g.fill(x, cy + dy, x + 2, cy + dy + 1, color);
        }
        if (hover) {
            String key = next ? "next_page" : "previous_page";
            drawRailTooltip(g, I18n.get("gui.create_schematic_compute.sidebar." + key,
                layout.page() + 1, layout.pageCount()), layout.x() - 2, r.y());
        }
    }

    private void drawRailTooltip(GuiGraphics g, String label, int right, int y) {
        Font font = Minecraft.getInstance().font;
        int w = font.width(label) + 8;
        int x = right - w;
        g.fill(x, y, right, y + 12, EditorTheme.get().tooltipBg());
        g.renderOutline(x, y, w, 12, NodeRenderer.CSB());
        g.drawString(font, label, x + 4, y + 2, EditorTheme.get().textBright(), false);
    }

    /** 图标条按钮：背景 + 点亮态 + 自绘像素图标（展开态再加图标右侧的文字）+ 悬停提示；
     *  按下时朝画布弹出一下再回位。
     *  Rail button: background + lit state + self-drawn pixel icon (plus the label right of
     *  it when expanded) + hover tip; a press pops it out toward the canvas and settles back. */
    private void drawRailButton(GuiGraphics g, int mx, int my, RailItem k, SidebarRailLayout.Rect r, boolean lit) {
        var mc = Minecraft.getInstance();
        boolean hover = r.contains(mx, my);
        float pop = pressAmount(k);
        int dx = Math.round(POP_PX * pop);
        if (hover || lit)
            g.fill(r.x() - dx, r.y(), r.x() + r.width(), r.y() + r.height(), lit ? NodeRenderer.withAlpha(NodeRenderer.ACC(), 0x55) : NodeRenderer.HOV());
        if (lit) g.fill(r.x() - dx, r.y(), r.x() + 2, r.y() + r.height(), NodeRenderer.ACC());
        int iconX = r.x() + 3 - dx, iconY = r.y() + (r.height() - 16) / 2;
        drawIcon(g, iconX, iconY, k, lit, hover, pop);
        String label = railLabel(k);
        if (railExpanded) {
            g.drawString(mc.font, label, iconX + 16 + 4, r.y() + (r.height() - 8) / 2,
                brighten(lit ? EditorTheme.get().iconLit() : (hover ? EditorTheme.get().textBright() : EditorTheme.get().iconIdle()), 0.55f * pop), false);
        } else if (hover) {
            drawRailTooltip(g, label, r.x() - 2 - dx, r.y());
        }
    }

    /** 展开/收起行：收起态是竖排文字（CJK 逐字；其他语言整行转 90°，图标条只有 22px 宽），
     *  展开态是「chevron + 收起侧栏」普通一行。点击只切换图标条宽度，板块仍由各自图标开合。
     *  Expand/collapse row: stacked text when collapsed (CJK per character; other locales
     *  rotated 90° — the rail is only 22px wide) and a normal "chevron + collapse" row when
     *  expanded. Clicking only toggles the rail width; sections still open from their icons. */
    private void drawRailTextTab(GuiGraphics g, int mx, int my, SidebarRailLayout.Rect r) {
        var mc = Minecraft.getInstance();
        boolean hover = r.contains(mx, my);
        float pop = pressAmount(RailItem.EXPAND);
        int dx = Math.round(POP_PX * pop);
        if (hover) g.fill(r.x() - dx, r.y(), r.x() + r.width(), r.y() + r.height(), NodeRenderer.HOV());
        int c = brighten(hover ? EditorTheme.get().textBright() : EditorTheme.get().iconIdle(), 0.55f * pop);
        String label = expandLabel();
        if (railExpanded) {
            int iconX = r.x() + 3 - dx, iconY = r.y() + (r.height() - 16) / 2;
            drawIcon(g, iconX, iconY, RailItem.EXPAND, false, hover, pop);
            g.drawString(mc.font, label, iconX + 16 + 4, r.y() + (r.height() - 8) / 2, c, false);
            return;
        }
        if (r.height() < expandTabHeight()) {
            int x = r.x() + 3 - dx, y = r.y() + (r.height() - 16) / 2;
            blit(g, x, y, ICON_CHEVRON_RIGHT, c, true);
            if (hover) drawRailTooltip(g, label, r.x() - 2 - dx, r.y());
            return;
        }
        int cx = r.x() - dx + r.width() / 2;
        if (isCjk(label)) {
            int ty = r.y() + (r.height() - label.length() * 10) / 2;
            for (int i = 0; i < label.length(); i++) {
                String ch = String.valueOf(label.charAt(i));
                g.drawString(mc.font, ch, cx - mc.font.width(ch) / 2, ty + i * 10 + 1, c, false);
            }
        } else {
            int tw = mc.font.width(label);
            g.pose().pushPose();
            g.pose().translate(cx - 4.5f, r.y() + r.height() / 2.0f + tw / 2.0f, 0f);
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

    /** 方块：线框立方体（图名即方块名；雷达宿主还把方块机制合并进这一格）。 / Block: a
     *  wireframe cube (the graph name is the block's name; radar hosts also merge their
     *  block mechanics into this slot). */
    private static final String[] ICON_BLOCK = {
        "................",
        ".......##.......",
        ".....##..##.....",
        "...##......##...",
        "..#..........#..",
        "..###......###..",
        "..#..##..##..#..",
        "..#....##....#..",
        "..#....##....#..",
        "..#....##....#..",
        "..#....##....#..",
        "...##..##..##...",
        ".....#######....",
        ".......##.......",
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

    /** 「文件」面板：文件夹（图文件系统的导入导出）。/ The "Files" panel: a folder (the graph file system's import/export). */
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
        blit(g, x, y, bmp, c, false);
    }

    private static void blit(GuiGraphics g, int x, int y, String[] bmp, int c, boolean mirror) {
        for (int r = 0; r < bmp.length; r++) {
            String row = bmp[r];
            for (int i = 0; i < row.length(); i++)
                if (row.charAt(i) == '#') px(g, x + (mirror ? row.length() - 1 - i : i), y + r, c);
        }
    }

    private void drawIcon(GuiGraphics g, int x, int y, RailItem k, boolean lit, boolean hover, float pop) {
        int c = lit ? EditorTheme.get().iconLit() : (hover ? EditorTheme.get().textBright() : EditorTheme.get().iconIdle());
        c = brighten(c, 0.55f * pop);
        String[] bmp = switch (k) {
            case EXPAND -> ICON_CHEVRON_RIGHT; // 只有展开态画 chevron / only when expanded
            case NODES -> ICON_NODES;
            case GRAPH -> ICON_BLOCK;
            case BOOKMARKS -> ICON_BOOKMARK;
            case SNAP -> ICON_SNAP;
            case TBAR -> ed.renderer.toolbarAtBottom() ? ICON_BAR_BOTTOM : ICON_BAR_TOP;
            case FILES -> ICON_FOLDER;
            case MONITOR -> ICON_MONITOR;
            case TERMINAL -> ICON_TERMINAL;
            case SETTINGS -> ICON_GEAR;
        };
        if (bmp != null) blit(g, x, y, bmp, c);
    }

    /** 合并格（雷达宿主）里的方块机制：图名（主图）/ 模式标识 + 返回（子图）下方，
     *  第一行两个直控（多目标/单目标、自动/手动），第二行三个过滤开关（玩家/生物/结构），
     *  再接「视觉效果」「扫描设置」两行。体由 GraphEditor 画（图名生命周期在那边）。
     *  The merged slot on radar hosts: under the name edit (main graph) / mode indicator +
     *  Back (sub-graph) come two direct toggles (multi/single target, auto/manual), three
     *  filter switches (players/mobs/Sable), then the Visual Effects and Scan Settings
     *  rows. The body itself is drawn by GraphEditor (the name-edit lifecycle lives there). */
    private void renderGraphPanel(GuiGraphics g, int mx, int my) {
        // 显示布局模式进行中：同一「方块」页换装成工具段（页面不再另设板块）。
        // While display-layout mode runs the Block page itself becomes the tools section
        // (there is no separate page).
        if (inlineTools() != null) { renderDisplayToolsPanel(g, mx, my); return; }
        var mc = Minecraft.getInstance();
        int[] p = panelRect();
        g.fill(p[0], p[1], p[0] + p[2], p[1] + p[3], NodeRenderer.withAlpha(NodeRenderer.PBG(), 0xEE));
        g.renderOutline(p[0], p[1], p[2], p[3], NodeRenderer.CSB());
        g.drawString(mc.font, "§l" + railLabel(RailItem.GRAPH), p[0] + 8, p[1] + 8, NodeRenderer.CCT(), false);
        ed.renderGraphPanelBody(g, mx, my);
        if (ed.host.supportsRadarSettings()) {
            RadarSettingsSource source = ed.host.radarSettingsSource();
            if (source != null) {
                drawBlockRow(g, mx, my, blockToggleRect(0), I18n.get(source.scanMode() == 1
                    ? "gui.create_schematic_compute.radar.mode_single"
                    : "gui.create_schematic_compute.radar.mode_multi"), 0, false, false);
                drawBlockRow(g, mx, my, blockToggleRect(1), I18n.get(source.lockMode() == 1
                    ? "gui.create_schematic_compute.radar.lock_manual"
                    : "gui.create_schematic_compute.radar.lock_auto"), 1, false, false);
                drawBlockRow(g, mx, my, blockFilterRect(0), I18n.get("gui.create_schematic_compute.radar.show_players"),
                    2, true, source.showPlayers());
                drawBlockRow(g, mx, my, blockFilterRect(1), I18n.get("gui.create_schematic_compute.radar.show_mobs"),
                    3, true, source.showMobs());
                drawBlockRow(g, mx, my, blockFilterRect(2), I18n.get("gui.create_schematic_compute.radar.show_sable"),
                    4, true, source.showSable());
            }
            drawBlockRow(g, mx, my, blockRowRect(0), I18n.get("gui.create_schematic_compute.radar.visual_effects"), 5, false, false);
            drawBlockRow(g, mx, my, blockRowRect(1), I18n.get("gui.create_schematic_compute.radar.settings_title"), 6, false, false);
        }
        // 全息显示器的方块机制行：HUD 模式直控（点击立即发包）、「屏幕设置」入口与
        // 「显示布局」入口（进入显示布局模式，同一页随即换装成工具段）。
        // The monitor's block-mechanic rows: the HUD-mode direct toggle (ships at once), the
        // Screen Settings entry and the Display Layout entry (enters display-layout mode; the
        // same page then turns into the tools section).
        if (ed.host.supportsDisplayTools()) {
            DisplayToolsSource source = ed.host.displayToolsSource();
            if (source != null) {
                drawBlockRow(g, mx, my, blockHudRect(), I18n.get("gui.create_schematic_compute.monitor.hud_mode"),
                    0, true, source.hudMode());
            }
            drawBlockRow(g, mx, my, blockRowRect(0), I18n.get("gui.create_schematic_compute.monitor.settings_title"),
                1, false, false);
            drawBlockRow(g, mx, my, blockRowRect(1), I18n.get("gui.create_schematic_compute.sidebar.display_layout"),
                2, false, false);
        }
        // 功放电脑的监听音频入口（打开侧栏「监听音频」页）。
        // The amplifier computer's Monitor Audio entry (opens the sidebar page).
        if (ed.host.supportsAmplifierMonitor()) {
            drawBlockRow(g, mx, my, blockRowRect(0), I18n.get("gui.create_schematic_compute.amplifier.monitor_title"),
                3, false, false);
        }
        // 第三方方块设置页入口（API 注册；全部宿主可见）。
        // Third-party Block settings entries (API-registered; visible on every host).
        drawAddonPanelRows(g, mx, my);
    }

    /** 画出当前方块已注册的第三方设置页入口行。/ Draws the registered third-party
     *  settings entry rows for the current block. */
    private final java.util.ArrayList<String> addonTitles = new java.util.ArrayList<>();
    private void drawAddonPanelRows(GuiGraphics g, int mx, int my) {
        if (ed.spectatorView()) {
            for (int i = 0; i < panelRows.size(); i++)
                drawBlockRow(g, mx, my, blockPanelRowRect(i), panelRows.get(i), 7 + i, false, false);
            return;
        }
        var panels = BlockSettingsPanelRegistry.panelsFor(ed.host.blockId());
        addonTitles.clear();
        for (int i = 0; i < panels.size(); i++) {
            String title = panels.get(i).title();
            int[] rect = blockPanelRowRect(i);
            if (rect[1] < ed.host.canvasHeight()) addonTitles.add(title);
            drawBlockRow(g, mx, my, rect, title, 7 + i, false, false);
        }
    }

    /** 方块机制行：悬停提亮 + 按下短促提亮（120ms）；过滤开关开/关用填充与文字区分。
     *  Block-mechanic row: hover brighten plus a short press brighten (140ms); filter
     *  switches separate on/off by fill and label colour. */
    private void drawBlockRow(GuiGraphics g, double mx, double my, int[] r, String label,
                              int pressIndex, boolean toggle, boolean on) {
        boolean hover = mx >= r[0] && mx <= r[0] + r[2] && my >= r[1] && my <= r[1] + r[3];
        int bg, border, text;
        if (toggle) {
            bg = NodeRenderer.withAlpha(NodeRenderer.ACC(), on ? 0x55 : 0x14);
            border = on ? NodeRenderer.ACC() : NodeRenderer.CSB();
            text = on ? EditorTheme.get().textBright() : EditorTheme.get().textMuted();
        } else {
            bg = NodeRenderer.withAlpha(NodeRenderer.ACC(), 0x1C);
            border = NodeRenderer.CSB();
            text = EditorTheme.get().text();
        }
        if (hover) {
            bg = NodeRenderer.HOV();
            text = EditorTheme.get().textBright();
        }
        float press = blockPressAmount(pressIndex);
        if (press > 0f) {
            bg = brighten(bg, 0.5f * press);
            border = NodeRenderer.ACC();
            text = EditorTheme.get().textBright();
        }
        g.fill(r[0], r[1], r[0] + r[2], r[1] + r[3], bg);
        g.renderOutline(r[0], r[1], r[2], r[3], border);
        var mc = Minecraft.getInstance();
        g.drawString(mc.font, label, r[0] + (r[2] - mc.font.width(label)) / 2,
            r[1] + (r[3] - 8) / 2, text, false);
    }

    /** 按下反馈：点击音 + 短促提亮（同一索引）。 / Press feedback: click sound plus a brief
     *  brighten keyed by index. */
    private void pressBlockRow(int index) {
        blockPressedIndex = index;
        blockPressedAt = System.currentTimeMillis();
        Minecraft.getInstance().getSoundManager().play(
            SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
    }

    private float blockPressAmount(int index) {
        if (blockPressedIndex != index) return 0f;
        long dt = System.currentTimeMillis() - blockPressedAt;
        if (dt < 0 || dt >= BLOCK_PRESS_MS) {
            blockPressedIndex = -1;
            return 0f;
        }
        return 1f - (float) dt / BLOCK_PRESS_MS;
    }

    /** 第三方「方块」设置页：页框/标题由侧栏画，控件与滚动在页对象里（API 注册）。
     *  A third-party Block settings page: the sidebar draws the frame/title; controls and
     *  scrolling live in the page object (API-registered).
     *  @param g 画布 / the canvas
     *  @param mx 鼠标 x / mouse x
     *  @param my 鼠标 y / mouse y */
    private void renderBlockSettingsPanel(GuiGraphics g, double mx, double my) {
        int[] p = panelRect();
        g.fill(p[0], p[1], p[0] + p[2], p[1] + p[3], NodeRenderer.withAlpha(NodeRenderer.PBG(), 0xEE));
        g.renderOutline(p[0], p[1], p[2], p[3], NodeRenderer.CSB());
        g.drawString(Minecraft.getInstance().font, "§l" + blockSettingsTitle,
            p[0] + 8, p[1] + 8, NodeRenderer.CCT(), false);
        var mc = Minecraft.getInstance();
        if (panel != null) BlockSettingsPage.renderPanel(panel, g, mc.font, p[0] + 8, p[1] + 24,
            p[2] - 16, p[3] - 32, (int) mx, (int) my);
        else if (blockSettingsPage != null)
            blockSettingsPage.render(g, mc.font, p[0] + 8, p[1] + 24, p[2] - 16, p[3] - 24 - 8, mx, my, 0f);
    }

    /** 打开某第三方设置页：建页对象 → 切版块（离开时页对象随版块清理丢弃）。
     *  Opens a third-party settings page: builds the page object, then switches the
     *  section (the object drops with the section on leaving).
     *  @param panel 面板 / the panel */
    private void openBlockSettings(io.github.y15173334444.create_schematic_compute.api.client.BlockSettingsPanel panel) {
        var pos = ed.host.getBlockPos();
        var level = Minecraft.getInstance().level;
        var blockId = ed.host.blockId();
        var context = new io.github.y15173334444.create_schematic_compute.api.client.BlockSettingsContext() {
            @Override public net.minecraft.core.BlockPos pos() { return pos; }
            @Override public net.minecraft.world.level.block.entity.BlockEntity blockEntity() {
                // 远端页只交出仍在追踪的匹配设备，卸载后按附属 API 约定返回 null。
                // Addons may receive null when the device is untracked, unloaded or replaced.
                if (level == null || level != Minecraft.getInstance().level || !level.hasChunkAt(pos)) return null;
                var be = level.getBlockEntity(pos);
                if (be == null || be.isRemoved()) return null;
                var key = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(be.getBlockState().getBlock());
                return key.toString().equals(blockId) ? be : null;
            }
        };
        blockSettingsPage = new BlockSettingsPage(panel, context, this::backToBlockSection);
        blockSettingsTitle = panel.title();
        setSection(Section.BLOCK_PANEL);
    }

    /** 雷达设置页：页框 + 标题交给侧栏，草稿与控件都在页对象里；关闭回「方块」页。
     *  A radar settings page: the rail draws its frame and title; the page object owns the
     *  draft and widgets; closing lands back on the Block page. */
    private void renderRadarPanel(GuiGraphics g, double mx, double my, boolean visual) {
        int[] p = panelRect();
        g.fill(p[0], p[1], p[0] + p[2], p[1] + p[3], NodeRenderer.withAlpha(NodeRenderer.PBG(), 0xEE));
        g.renderOutline(p[0], p[1], p[2], p[3], NodeRenderer.CSB());
        g.drawString(Minecraft.getInstance().font, "§l" + I18n.get(visual
                ? "gui.create_schematic_compute.radar.visual_effects"
                : "gui.create_schematic_compute.radar.settings_title"),
            p[0] + 8, p[1] + 8, NodeRenderer.CCT(), false);
        var mc = Minecraft.getInstance();
        int bx = p[0] + 8, by = p[1] + 24, bw = p[2] - 16, bh = p[3] - 24 - 8;
        if (visual) {
            if (radarVisual != null) radarVisual.render(g, mc.font, bx, by, bw, bh, mx, my, 0f);
        } else if (radarScan != null) {
            radarScan.render(g, mc.font, bx, by, bw, bh, mx, my, 0f);
        }
    }

    /** 页内「取消/返回」与 Esc 的共同出口：回「方块」页，草稿丢弃。
     *  The shared exit of the pages' Cancel/Back and Esc: return to the Block page and
     *  drop the draft. */
    private void backToBlockSection() {
        setSection(Section.GRAPH);
    }

    /** 全息显示器「屏幕设置」页：页框 + 标题交给侧栏，草稿与控件都在页对象里；取消/应用回
     *  「方块」页。 / The monitor's Screen Settings page: the rail draws its frame and title,
     *  the page object owns the draft and widgets; Cancel/Apply return to the Block page. */
    private void renderMonitorSettingsPanel(GuiGraphics g, double mx, double my) {
        int[] p = panelRect();
        g.fill(p[0], p[1], p[0] + p[2], p[1] + p[3], NodeRenderer.withAlpha(NodeRenderer.PBG(), 0xEE));
        g.renderOutline(p[0], p[1], p[2], p[3], NodeRenderer.CSB());
        g.drawString(Minecraft.getInstance().font,
            "§l" + I18n.get("gui.create_schematic_compute.monitor.settings_title"),
            p[0] + 8, p[1] + 8, NodeRenderer.CCT(), false);
        if (monitorSettings != null) {
            var mc = Minecraft.getInstance();
            monitorSettings.render(g, mc.font, p[0] + 8, p[1] + 24, p[2] - 16, p[3] - 24 - 8, mx, my, 0f);
        }
    }

    /** 屏幕设置页的出口：回「方块」页（显示布局模式下该页即工具段）。 / Screen Settings'
     *  exit: back to the Block page (which is the tools section in display-layout mode). */
    private void backFromSettings() {
        setSection(Section.GRAPH);
    }

    /** 功放电脑「监听音频」页：页框 + 标题交给侧栏，列表与滚动都在页对象里。
     *  The amplifier computer's Monitor Audio page: the rail draws the frame and title; the
     *  page object owns the list and its scrolling. */
    private void renderAmplifierMonitorPanel(GuiGraphics g, double mx, double my) {
        int[] p = panelRect();
        g.fill(p[0], p[1], p[0] + p[2], p[1] + p[3], NodeRenderer.withAlpha(NodeRenderer.PBG(), 0xEE));
        g.renderOutline(p[0], p[1], p[2], p[3], NodeRenderer.CSB());
        g.drawString(Minecraft.getInstance().font,
            "§l" + I18n.get("gui.create_schematic_compute.amplifier.monitor_title"),
            p[0] + 8, p[1] + 8, NodeRenderer.CCT(), false);
        if (amplifierMonitor != null) {
            var mc = Minecraft.getInstance();
            amplifierMonitor.render(g, mc.font, p[0] + 8, p[1] + 24, p[2] - 16, p[3] - 24 - 8, mx, my, 0f);
        }
    }

    /** 打开屏幕设置页（「方块」页的入口行或工具段的操作行）。 / Opens Screen Settings (from
     *  the Block page's entry row or the tools section's action row). */
    private void openSettings() {
        setSection(Section.MONITOR_SETTINGS);
    }

    /** 「方块」页里的显示布局工具段：只在模式进行中取得到；首次取用时建页对象。
     *  The display-layout tools section inside the Block page: reachable only while the mode
     *  runs; the page object is built on first use.
     *  @return 工具段或 null / the tools section, or null */
    private DisplayToolsPanel inlineTools() {
        if (open != Section.GRAPH) return null;
        if (displayTools != null) return displayTools;
        DisplayToolsSource source = ed.host.displayToolsSource();
        if (source == null || !source.displayModeActive()) return null;
        displayTools = new DisplayToolsPanel(source, this::exitDisplayMode, this::openSettings);
        return displayTools;
    }

    /** 退出显示布局模式（返回行与键盘路由的 Esc 出口）：先落定工具段，再退模式，最后落回
     *  「方块」页（模式已退，页面换回图模式的机制行，侧栏不收起）。
     *  Leaves display-layout mode (the Back row and the key router's Esc exit): settle the
     *  tools section, leave the mode, then land back on the Block page (the mode is off, the
     *  page shows the graph-mode mechanic rows again, and the sidebar stays open). */
    private void exitDisplayMode() {
        if (displayTools != null) {
            displayTools.leaving();
            displayTools = null;
        }
        DisplayToolsSource source = ed.host.displayToolsSource();
        if (source == null) return;
        long opened = flyoutOpenedAt;
        source.leaveDisplayMode(); // 数据缝的退模式会收起侧栏 / the seam's leave closes the sidebar
        setSection(Section.GRAPH);
        // 浮窗并没真的关过：保留原打开时刻，不重播滑出动画。
        // The flyout never really closed: keep its opening instant so the slide does not replay.
        flyoutOpenedAt = opened;
    }

    /** 关界面前：提交页内未落定的编辑（工具段的缩放/旋转）。 / Before the screen closes:
     *  commit the pages' pending edits (the tools section's scale/rotation). */
    void flushPending() {
        if (open == Section.GRAPH && displayTools != null) displayTools.commitPending();
    }

    /** 全息显示器「方块」页的显示布局工具段：页框 + 标题交给侧栏，控件与图层列表在页对象里。
     *  The display-layout tools section of the monitor's Block page: the rail draws its frame
     *  and title; the page object owns the controls and the layer list. */
    private void renderDisplayToolsPanel(GuiGraphics g, double mx, double my) {
        int[] p = panelRect();
        g.fill(p[0], p[1], p[0] + p[2], p[1] + p[3], NodeRenderer.withAlpha(NodeRenderer.PBG(), 0xEE));
        g.renderOutline(p[0], p[1], p[2], p[3], NodeRenderer.CSB());
        g.drawString(Minecraft.getInstance().font,
            "§l" + I18n.get("gui.create_schematic_compute.sidebar.display_layout"),
            p[0] + 8, p[1] + 8, NodeRenderer.CCT(), false);
        if (displayTools != null) {
            var mc = Minecraft.getInstance();
            displayTools.render(g, mc.font, p[0] + 8, p[1] + 24, p[2] - 16, p[3] - 24 - 8, mx, my, 0f);
        }
    }

    // ── 「文件」面板（分视图：主视图 + 导入 / 导出 / 新建确认三子视图；居中弹窗退役，
    // 全部面板内完成）──
    // ── The "Files" panel (sub-views: main + import / export / new-graph confirm; the
    // centered popups retire, everything completes inside the panel) ──

    private static final int FILES_ROW_H = 20;
    private static final int FILES_GAP = 24;
    private static final int FILES_Y0 = 30;
    /** 导入列表行高与列表起点（返回行 30..46 + 间距）。
     *  Import-list row height and the list's top (back row 30..46 + gap). */
    private static final int FILES_LIST_ROW_H = 16;
    private static final int FILES_LIST_TOP = FILES_Y0 + 24;
    /** 滚动条几何（右侧贴边；thumb 高沿旧导入对话框口径）。/ Scrollbar geometry
     *  (flush right; thumb height per the old import dialog). */
    private static final int FILES_SB_W = 8;
    private static final int FILES_THUMB_H = 12;

    /** 子视图。/ Sub-views. */
    private enum FilesView { MAIN, IMPORT, EXPORT, NEW_GRAPH }

    private FilesView filesView = FilesView.MAIN;
    /** 导出改名框（进出 EXPORT 视图建/置空；面板内输入沿终端输入行先例）。
     *  The export name box (built/dropped on entering/leaving EXPORT; in-panel input rides
     *  the terminal-row precedent). */
    private net.minecraft.client.gui.components.EditBox exportNameBox;
    /** 导入视图的文件列表与滚动态 / the import view's file list and scroll state. */
    private java.util.List<java.nio.file.Path> filesList = java.util.List.of();
    private int filesScroll;
    private boolean filesSbDrag;
    private float filesDragY;
    private int filesDragOff;

    /** 切子视图（幂等；进 IMPORT 重列文件、进 EXPORT 建改名框并冻结导出节点集）。
     *  Switches the sub-view (idempotent; IMPORT re-lists files, EXPORT builds the name box
     *  and freezes the export node set). */
    private void openFilesView(FilesView v) {
        if (filesView == v) return;
        filesView = v;
        filesSbDrag = false;
        if (v == FilesView.IMPORT) {
            filesList = ed.files.listImportableFiles();
            filesScroll = 0;
        }
        if (v == FilesView.EXPORT) {
            var mc = Minecraft.getInstance();
            String def = ed.files.beginExport();
            exportNameBox = new net.minecraft.client.gui.components.EditBox(mc.font, 0, 0, PANEL_W - 16, 16,
                net.minecraft.network.chat.Component.literal(def));
            exportNameBox.setValue(def);
            exportNameBox.setFocused(true);
        }
        if (v != FilesView.EXPORT && exportNameBox != null) {
            exportNameBox.setFocused(false);
            exportNameBox = null;
        }
    }

    /** 回主视图（子视图的「返回」与 Esc 同一口）。/ Back to MAIN (the sub-views' back row
     *  and Esc share this). */
    private void closeFilesView() {
        openFilesView(FilesView.MAIN);
    }

    /** 主视图动作行矩形单源（渲染与命中同用）。i: 0 新建图 1 导入 2 导出，3 撤销 4 重做
     *  （后两并排）。/ Main-view action-row rect single source (render + hit).
     *  i: 0 new graph, 1 import, 2 export, 3 undo, 4 redo (last two share a row). */
    private int[] mainRowRect(int i) {
        int[] p = panelRect();
        int x = p[0] + 8, w = PANEL_W - 16;
        if (i < 3) return new int[]{x, FILES_Y0 + i * FILES_GAP, w, FILES_ROW_H};
        int half = (w - 4) / 2;
        return new int[]{(i == 3) ? x : x + half + 4, FILES_Y0 + 3 * FILES_GAP, half, FILES_ROW_H};
    }

    private static String mainRowLabel(int i) {
        return I18n.get(switch (i) {
            case 0 -> "gui.create_schematic_compute.sidebar.new_graph";
            case 1 -> "gui.create_schematic_compute.sidebar.import_graph";
            case 2 -> "gui.create_schematic_compute.sidebar.export_graph";
            case 3 -> "gui.create_schematic_compute.editorkeys.undo";
            default -> "gui.create_schematic_compute.editorkeys.redo";
        });
    }

    /** 导入列表几何：{x, y, w, h}（滚出右侧滚动条带）。/ Import-list geometry
     *  {x, y, w, h} (the scrollbar band carved out on the right). */
    private int[] importListRect() {
        int[] p = panelRect();
        return new int[]{p[0] + 8, FILES_LIST_TOP, PANEL_W - 16 - FILES_SB_W - 2, p[3] - FILES_LIST_TOP - 8};
    }

    /** 导入视图可见行数。/ Visible import rows. */
    private int importVisibleRows() {
        return Math.max(1, importListRect()[3] / FILES_LIST_ROW_H);
    }

    private int importMaxScroll() {
        return Math.max(0, importCount() - importVisibleRows());
    }

    private int importCount() {
        return panel == null ? filesList.size() : Math.clamp(panel.getInt("fileCount"), 0, 1_000_000);
    }

    private String importName(int row) {
        String name = filesList.get(row).getFileName().toString();
        return name.toLowerCase(Locale.ROOT).endsWith(".nbt") ? name.substring(0, name.length() - 4) : name;
    }

    /** 主视图行绘制：左像素图标 + 右标签（自绘位图，沿图标条口径）。
     *  Main-view row drawing: a pixel icon left, the label right (hand-authored bitmaps,
     *  the rail's discipline). */
    private void drawMainRow(GuiGraphics g, int i, boolean hover) {
        int[] r = mainRowRect(i);
        var mc = Minecraft.getInstance();
        g.fill(r[0], r[1], r[0] + r[2], r[1] + r[3],
            hover ? NodeRenderer.HOV() : NodeRenderer.withAlpha(NodeRenderer.ACC(), 0x1C));
        g.renderOutline(r[0], r[1], r[2], r[3], NodeRenderer.CSB());
        String[] bmp = switch (i) {
            case 0 -> ICON_FILE_NEW;
            case 1 -> ICON_FILE_IMPORT;
            case 2 -> ICON_FILE_EXPORT;
            default -> null; // 撤销/重做窄钮不配图标 / the narrow undo/redo halves carry no icon
        };
        String label = mainRowLabel(i);
        int tx = r[0] + (bmp != null ? 16 + 6 : 8);
        if (i >= 3) tx = r[0] + (r[2] - mc.font.width(label)) / 2; // 窄钮文字居中 / centered on the halves
        g.drawString(mc.font, label, tx, r[1] + (r[3] - 8) / 2, hover ? EditorTheme.get().textBright() : EditorTheme.get().text(), false);
        if (bmp != null) blit(g, r[0] + 2, r[1] + (r[3] - 16) / 2, bmp, hover ? EditorTheme.get().iconLit() : EditorTheme.get().iconIdle());
    }

    private static final String[] ICON_FILE_NEW = {
        "................",
        "..##########....",
        "..#........#....",
        "..#........#....",
        "..#...##...#....",
        "..#...##...#....",
        "..#.######.#....",
        "..#...##...#....",
        "..#...##...#....",
        "..#........#....",
        "..#........#....",
        "..##########....",
        "................",
        "................",
        "................",
        "................",
    };

    private static final String[] ICON_FILE_IMPORT = {
        "................",
        ".......##.......",
        ".......##.......",
        ".......##.......",
        ".......##.......",
        "....########....",
        ".....######.....",
        "......####......",
        ".......##.......",
        "................",
        ".##############.",
        ".##############.",
        ".##..........##.",
        ".##############.",
        "................",
        "................",
    };

    private static final String[] ICON_FILE_EXPORT = {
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
        ".##############.",
        ".##############.",
        ".##..........##.",
        ".##############.",
        "................",
    };

    private void renderFilesPanel(GuiGraphics g, int mx, int my) {
        var mc = Minecraft.getInstance();
        int[] p = panelRect();
        g.fill(p[0], p[1], p[0] + p[2], p[1] + p[3], NodeRenderer.withAlpha(NodeRenderer.PBG(), 0xEE));
        g.renderOutline(p[0], p[1], p[2], p[3], NodeRenderer.CSB());
        String title = I18n.get("gui.create_schematic_compute.sidebar.files_panel")
            + switch (filesView) {
            case IMPORT -> " · " + I18n.get("gui.create_schematic_compute.files_import");
            case EXPORT -> " · " + I18n.get("gui.create_schematic_compute.files_export");
            case NEW_GRAPH -> " · " + I18n.get("gui.create_schematic_compute.sidebar.new_graph");
            default -> "";
        };
        g.drawString(mc.font, "§l" + title, p[0] + 8, p[1] + 8, NodeRenderer.CCT(), false);

        switch (filesView) {
            case MAIN -> {
                for (int i = 0; i < 5; i++) {
                    int[] r = mainRowRect(i);
                    boolean hover = mx >= r[0] && mx <= r[0] + r[2] && my >= r[1] && my <= r[1] + r[3];
                    drawMainRow(g, i, hover);
                }
            }
            case IMPORT -> renderImportView(g, mx, my);
            case EXPORT -> renderExportView(g, mx, my);
            case NEW_GRAPH -> renderNewGraphView(g, mx, my);
        }
    }

    /** 导入视图：返回行 + 全高文件列表（滚动条），点行 = 导入。
     *  The import view: a back row + a full-height file list (scrollbar); a row click imports. */
    private void renderImportView(GuiGraphics g, int mx, int my) {
        var mc = Minecraft.getInstance();
        int[] p = panelRect();
        // 返回行 / back row
        int[] br = mainRowRect(0);
        br = new int[]{br[0], FILES_Y0, br[2], 16};
        boolean backHover = mx >= br[0] && mx <= br[0] + br[2] && my >= br[1] && my <= br[1] + br[3];
        g.fill(br[0], br[1], br[0] + br[2], br[1] + br[3], backHover ? NodeRenderer.HOV() : NodeRenderer.withAlpha(NodeRenderer.ACC(), 0x1C));
        g.renderOutline(br[0], br[1], br[2], br[3], NodeRenderer.CSB());
        g.drawString(mc.font, "◀ " + I18n.get("gui.create_schematic_compute.back"),
            br[0] + 8, br[1] + 4, backHover ? EditorTheme.get().textBright() : EditorTheme.get().text(), false);

        int[] lr = importListRect();
        if (importCount() == 0) {
            g.drawString(mc.font, "§7" + I18n.get("gui.create_schematic_compute.files_import_empty"),
                p[0] + 8, FILES_LIST_TOP + 4, EditorTheme.get().textBright(), false);
            return;
        }
        int maxScroll = importMaxScroll();
        if (filesScroll > maxScroll) filesScroll = maxScroll;
        if (filesScroll < 0) filesScroll = 0;
        int visible = importVisibleRows();
        int endIdx = Math.min(importCount(), filesScroll + visible);
        if (panel != null) endIdx = Math.min(endIdx, filesScroll + panelRows.size());
        for (int i = filesScroll; i < endIdx; i++) {
            int ry = lr[1] + (i - filesScroll) * FILES_LIST_ROW_H;
            boolean hover = mx >= lr[0] && mx <= lr[0] + lr[2] && my >= ry && my <= ry + FILES_LIST_ROW_H;
            if (hover) g.fill(lr[0], ry, lr[0] + lr[2], ry + FILES_LIST_ROW_H, NodeRenderer.HOV());
            String name = panel == null ? importName(i) : panelRows.get(i - filesScroll);
            name = mc.font.plainSubstrByWidth(name, lr[2] - 8);
            g.drawString(mc.font, (hover ? "§e" : "§7") + name, lr[0] + 4, ry + 4, 0xFFFFFFFF, false);
        }
        // 滚动条（thumb 位置沿旧导入对话框口径） / the scrollbar (thumb per the old dialog)
        if (maxScroll > 0) {
            int sbX = p[0] + p[2] - 8 - FILES_SB_W + 2;
            int trackH = lr[3];
            g.fill(sbX, lr[1], sbX + FILES_SB_W, lr[1] + trackH, EditorTheme.get().panelBg());
            float thumbY = lr[1] + (float) filesScroll / maxScroll * (trackH - FILES_THUMB_H);
            g.fill(sbX + 1, (int) thumbY, sbX + FILES_SB_W - 1, (int) thumbY + FILES_THUMB_H, NodeRenderer.CSB());
        }
    }

    /** 导出视图：改名框（面板内输入）+ 确定 / 返回。确定 = performExport（反馈走动作栏）。
     *  The export view: the name box (in-panel input) + confirm/back. Confirm =
     *  performExport (feedback rides the action bar). */
    private void renderExportView(GuiGraphics g, int mx, int my) {
        var mc = Minecraft.getInstance();
        int[] p = panelRect();
        if (exportNameBox != null) {
            exportNameBox.setX(p[0] + 8);
            exportNameBox.setY(FILES_Y0 + 4);
            exportNameBox.setWidth(PANEL_W - 16);
            exportNameBox.render(g, 0, 0, 0);
        }
        int half = (PANEL_W - 16 - 4) / 2;
        int by = FILES_Y0 + 30;
        // [确定][返回] / [Confirm][Back]
        drawHalfRow(g, p[0] + 8, by, half, I18n.get("gui.create_schematic_compute.save"),
            mx, my, NodeRenderer.withAlpha(NodeRenderer.ACC(), 0x1C), true);
        drawHalfRow(g, p[0] + 8 + half + 4, by, half, I18n.get("gui.create_schematic_compute.back"),
            mx, my, NodeRenderer.withAlpha(NodeRenderer.ACC(), 0x1C), false);
    }

    /** 新建图确认视图：警示两行 + 确认清空 / 返回。/ The new-graph confirm view: two
     *  warning lines + confirm-wipe / back. */
    private void renderNewGraphView(GuiGraphics g, int mx, int my) {
        var mc = Minecraft.getInstance();
        int[] p = panelRect();
        String[] lines = I18n.get("gui.create_schematic_compute.files_new_graph_confirm").split("\n");
        int y = FILES_Y0 + 4;
        for (String line : lines) {
            g.drawString(mc.font, line, p[0] + 8, y, EditorTheme.get().textMuted(), false);
            y += 14;
        }
        int half = (PANEL_W - 16 - 4) / 2;
        int by = y + 8;
        drawHalfRow(g, p[0] + 8, by, half, I18n.get("gui.create_schematic_compute.files_new_graph_confirm_btn"),
            mx, my, 0xFF4A3030, true);
        drawHalfRow(g, p[0] + 8 + half + 4, by, half, I18n.get("gui.create_schematic_compute.back"),
            mx, my, NodeRenderer.withAlpha(NodeRenderer.ACC(), 0x1C), false);
    }

    /** 半宽行绘制（导出/新建视图的成对按钮）。/ Half-width row drawing (the export/new-graph
     *  view button pairs). */
    private void drawHalfRow(GuiGraphics g, int x, int y, int w, String label, double mx, double my,
                             int bg, boolean dangerText) {
        boolean hover = mx >= x && mx <= x + w && my >= y && my <= y + FILES_ROW_H;
        if (hover) bg = NodeRenderer.HOV();
        g.fill(x, y, x + w, y + FILES_ROW_H, bg);
        g.renderOutline(x, y, w, FILES_ROW_H, NodeRenderer.CSB());
        var mc = Minecraft.getInstance();
        int color = hover ? EditorTheme.get().textBright() : (dangerText ? 0xFFFF9999 : EditorTheme.get().text());
        g.drawString(mc.font, label, x + (w - mc.font.width(label)) / 2, y + (FILES_ROW_H - 8) / 2, color, false);
    }

    /** 面板点击（FILES 各视图）。返回是否消费（面板内点击一律吞，沿旧口径）。
     *  Panel clicks (all FILES views). Returns whether consumed (in-panel clicks always
     *  swallow, the standing discipline). */
    private boolean filesClick(double mx, double my, int btn) {
        int[] p = panelRect();
        if (btn != 0) return mx >= p[0] && mx <= p[0] + p[2] && my >= p[1] && my <= p[1] + p[3];
        boolean inside = mx >= p[0] && mx <= p[0] + p[2] && my >= p[1] && my <= p[1] + p[3];
        if (!inside) return false;
        switch (filesView) {
            case MAIN -> {
                for (int i = 0; i < 5; i++) {
                    int[] r = mainRowRect(i);
                    if (mx >= r[0] && mx <= r[0] + r[2] && my >= r[1] && my <= r[1] + r[3]) {
                        switch (i) {
                            case 0 -> openFilesView(FilesView.NEW_GRAPH);
                            case 1 -> openFilesView(FilesView.IMPORT);
                            case 2 -> openFilesView(FilesView.EXPORT);
                            case 3 -> ed.files.undo();
                            case 4 -> ed.files.redo();
                        }
                        return true;
                    }
                }
            }
            case IMPORT -> {
                int[] br = mainRowRect(0);
                br = new int[]{br[0], FILES_Y0, br[2], 16};
                if (mx >= br[0] && mx <= br[0] + br[2] && my >= br[1] && my <= br[1] + br[3]) {
                    closeFilesView();
                    return true;
                }
                int[] lr = importListRect();
                if (mx >= lr[0] && mx <= lr[0] + lr[2] && my >= lr[1] && my <= lr[1] + lr[3]) {
                    int idx = filesScroll + (int) ((my - lr[1]) / FILES_LIST_ROW_H);
                    if (idx >= 0 && idx < filesList.size()) {
                        ed.files.importFile(filesList.get(idx));
                        closeFilesView(); // 发包即回主视图（反馈走动作栏） / back to MAIN once sent (action-bar feedback)
                    }
                    return true;
                }
                // 滚动条拖拽起点（thumb 命中沿旧对话框口径） / scrollbar drag start (thumb per the old dialog)
                int maxScroll = importMaxScroll();
                if (maxScroll > 0 && filesList.size() > importVisibleRows()) {
                    int sbX = p[0] + p[2] - 8 - FILES_SB_W + 2;
                    int[] lr2 = importListRect();
                    float thumbY = lr2[1] + (float) filesScroll / maxScroll * (lr2[3] - FILES_THUMB_H);
                    if (mx >= sbX && mx <= sbX + FILES_SB_W && my >= (int) thumbY && my <= (int) thumbY + FILES_THUMB_H) {
                        filesSbDrag = true;
                        filesDragY = (float) my;
                        filesDragOff = filesScroll;
                        return true;
                    }
                }
            }
            case EXPORT -> {
                if (exportNameBox != null && exportNameBox.isFocused()) exportNameBox.mouseClicked(mx, my, btn);
                int half = (PANEL_W - 16 - 4) / 2;
                int by = FILES_Y0 + 30;
                if (mx >= p[0] + 8 && mx <= p[0] + 8 + half && my >= by && my <= by + FILES_ROW_H) {
                    // 确定：值交 performExport（空名/非法名由其反馈） / confirm: the value goes
                    // to performExport (empty/illegal names surface there)
                    ed.files.performExport(exportNameBox != null ? exportNameBox.getValue() : "");
                    closeFilesView();
                    return true;
                }
                if (mx >= p[0] + 8 + half + 4 && mx <= p[0] + 8 + half + 4 + half && my >= by && my <= by + FILES_ROW_H) {
                    closeFilesView();
                    return true;
                }
                if (exportNameBox != null) exportNameBox.setFocused(false);
                return true;
            }
            case NEW_GRAPH -> {
                int[] p2 = panelRect();
                String[] lines = I18n.get("gui.create_schematic_compute.files_new_graph_confirm").split("\n");
                int half = (PANEL_W - 16 - 4) / 2;
                int by = FILES_Y0 + 4 + lines.length * 14 + 8;
                if (mx >= p2[0] + 8 && mx <= p2[0] + 8 + half && my >= by && my <= by + FILES_ROW_H) {
                    ed.files.confirmNewGraph();
                    closeFilesView();
                    return true;
                }
                if (mx >= p2[0] + 8 + half + 4 && mx <= p2[0] + 8 + half + 4 + half && my >= by && my <= by + FILES_ROW_H) {
                    closeFilesView();
                    return true;
                }
                return true;
            }
        }
        return true;
    }

    /** 分视图键盘（GraphKeyRouter 调用，紧随终端输入行之后）：子视图 Esc 回主视图；
     *  EXPORT 改名框聚焦时按键全归框（Esc 回主视图、Enter 确定，沿终端先例聚焦输入
     *  优先于守卫链）；NEW_GRAPH 的 Enter = 确认清空（沿旧确认弹窗口径）；主视图放行。
     *  Sub-view keyboard (called by the router right after the terminal input row):
     *  Esc in a sub-view returns to MAIN; with the EXPORT box focused every key belongs to
     *  the box (Esc → MAIN, Enter → confirm — a focused input beats the guard chain, the
     *  terminal precedent); Enter in NEW_GRAPH confirms the wipe (the old popup's
     *  discipline); MAIN passes through. */
    boolean filesKey(int key, int sc, int mod) {
        if (open != Section.FILES) return false;
        if (filesView == FilesView.EXPORT && exportNameBox != null && exportNameBox.isFocused()) {
            if (key == 256) { closeFilesView(); return true; } // Esc 回主视图 / Esc → MAIN
            if (key == 257) { ed.files.performExport(exportNameBox.getValue()); closeFilesView(); return true; } // Enter 确定 / Enter confirms
            return exportNameBox.keyPressed(key, sc, mod);
        }
        if (key == 256 && filesView != FilesView.MAIN) { closeFilesView(); return true; } // Esc 回主视图 / Esc → MAIN
        if (key == 257 && filesView == FilesView.NEW_GRAPH) { ed.files.confirmNewGraph(); closeFilesView(); return true; }
        return false;
    }

    /** 分视图字符输入（改名框聚焦时全归框）。/ Sub-view character input (the focused
     *  export name box takes everything). */
    boolean filesChar(char ch, int mod) {
        if (open != Section.FILES || filesView != FilesView.EXPORT || exportNameBox == null) return false;
        if (!exportNameBox.isFocused()) return false;
        return exportNameBox.charTyped(ch, mod);
    }

    /** 侧栏设置页键盘（雷达两页、全息显示器屏幕设置页、第三方方块设置页；路由紧随文件页
     *  之后）：Esc/返回键回「方块」页，Enter 提交，其余（Tab 轮转、输入框、方向键步进）归页对象。
     *  Sidebar settings-page keyboard (the radar pages, the monitor's Screen Settings page and
     *  the third-party Block pages; right after the Files panel in the router): Esc/Back
     *  returns to the Block page, Enter commits, everything else (Tab cycling, text fields,
     *  arrow stepping) belongs to the page object. */
    boolean pageKey(int key, int sc, int mod) {
        // Esc 返回方块页。其他键仅在侧栏输入框有焦点时拦截，画布仍能退格和提交。
        // Escape goes back. Keep canvas editing keys available unless a sidebar field owns focus.
        if (open == Section.BLOCK_PANEL) {
            if (key == 256) { backToBlockSection(); return true; }
            return blockSettingsPage != null && blockSettingsPage.keyPressed(key, sc, mod);
        }
        // 全息显示器「屏幕设置」页：Esc 丢弃草稿，Enter = 应用。
        // The monitor's Screen Settings page: Esc drops the draft, Enter applies.
        if (open == Section.MONITOR_SETTINGS) {
            if (key == 256) { backToBlockSection(); return true; }
            if (key == 257) {
                if (monitorSettings != null) monitorSettings.submit();
                return true;
            }
            if (monitorSettings != null) monitorSettings.keyPressed(key, sc, mod);
            return true;
        }
        // 「方块」页的显示布局工具段（模式进行中）：Esc 先提交未落定的缩放/旋转、取消排序
        // 拖拽，再退出显示布局模式；其余按键归工具段。
        // The tools section inside the Block page (while the mode runs): Esc first commits
        // pending scale/rotation and cancels a reorder drag, then leaves display-layout mode;
        // every other key belongs to the section.
        if (open == Section.GRAPH && inlineTools() != null) {
            if (key == 256) { exitDisplayMode(); return true; }
            displayTools.keyPressed(key, sc, mod);
            return true;
        }
        // 功放电脑「监听音频」页：Esc 回「方块」页，其余吞掉（页里没有输入框）。
        // The amplifier computer's Monitor Audio page: Esc returns to the Block page and
        // everything else is swallowed (the page has no fields).
        if (open == Section.AMPLIFIER_MONITOR) {
            if (key == 256) backToBlockSection();
            return true;
        }
        if (open != Section.RADAR_VISUAL && open != Section.RADAR_SCAN) return false;
        if (key == 256) { backToBlockSection(); return true; } // Esc = 返回 / Back
        if (key == 257) { // Enter = 应用/保存 / Apply / Save
            if (open == Section.RADAR_VISUAL && radarVisual != null) radarVisual.submit();
            else if (open == Section.RADAR_SCAN && radarScan != null) radarScan.submit();
            return true;
        }
        if (open == Section.RADAR_VISUAL && radarVisual != null) radarVisual.keyPressed(key, sc, mod);
        else if (open == Section.RADAR_SCAN && radarScan != null) radarScan.keyPressed(key, sc, mod);
        return true;
    }

    /** 侧栏设置页字符输入（输入框聚焦时全归框）。 / Sidebar settings-page character input
     *  (the focused field takes everything). */
    boolean pageChar(char ch, int mod) {
        if (open == Section.BLOCK_PANEL && blockSettingsPage != null)
            return blockSettingsPage.charTyped(ch, mod);
        if (open == Section.MONITOR_SETTINGS && monitorSettings != null) {
            monitorSettings.charTyped(ch, mod);
            return true;
        }
        if (open == Section.GRAPH && inlineTools() != null) {
            displayTools.charTyped(ch, mod);
            return true;
        }
        if (open == Section.RADAR_VISUAL && radarVisual != null) {
            radarVisual.charTyped(ch, mod);
            return true;
        }
        if (open == Section.RADAR_SCAN && radarScan != null) {
            radarScan.charTyped(ch, mod);
            return true;
        }
        return false;
    }

    /** 侧栏设置页拖动（滑块与预览转轨）。返回是否有页在消费。 / Sidebar settings-page
     *  dragging (sliders and the preview orbit); true when a page consumes it. */
    boolean pageDrag(double mx, double my, int btn, double dx, double dy) {
        if (open == Section.BLOCK_PANEL && blockSettingsPage != null)
            return blockSettingsPage.mouseDragged(mx, my, btn, dx, dy);
        if (open == Section.MONITOR_SETTINGS && monitorSettings != null) {
            return monitorSettings.mouseDragged(mx, my, btn, dx, dy);
        }
        if (open == Section.GRAPH && inlineTools() != null) {
            return displayTools.mouseDragged(mx, my, btn, dx, dy);
        }
        if (open == Section.AMPLIFIER_MONITOR && amplifierMonitor != null) {
            return amplifierMonitor.mouseDragged(my);
        }
        if (open == Section.RADAR_VISUAL && radarVisual != null) {
            return radarVisual.mouseDragged(mx, my, btn, dx, dy);
        }
        if (open == Section.RADAR_SCAN && radarScan != null) {
            return radarScan.mouseDragged(mx, my, btn, dx, dy);
        }
        return false;
    }

    /** 侧栏设置页拖动结束。 / Sidebar settings-page drag end. */
    boolean pageRelease(double mx, double my, int btn) {
        if (open == Section.BLOCK_PANEL && blockSettingsPage != null)
            return blockSettingsPage.mouseReleased(mx, my, btn);
        if (open == Section.MONITOR_SETTINGS && monitorSettings != null) {
            return monitorSettings.mouseReleased(mx, my, btn);
        }
        if (open == Section.GRAPH && inlineTools() != null) {
            return displayTools.mouseReleased(mx, my, btn);
        }
        if (open == Section.AMPLIFIER_MONITOR && amplifierMonitor != null) {
            return amplifierMonitor.mouseReleased();
        }
        if (open == Section.RADAR_VISUAL && radarVisual != null) {
            return radarVisual.mouseReleased(mx, my, btn);
        }
        if (open == Section.RADAR_SCAN && radarScan != null) {
            return radarScan.mouseReleased(mx, my, btn);
        }
        return false;
    }

    /** 滚轮：IMPORT 视图翻文件列表（面板内滚轮不影响画布缩放）。/ Wheel: the IMPORT view
     *  pages the file list (the panel's wheel never touches canvas zoom). */
    boolean filesScrollWheel(double mx, double my, double sy) {
        if (open != Section.FILES || filesView != FilesView.IMPORT || filesList.isEmpty()) return false;
        int[] p = panelRect();
        if (mx < p[0] || mx > p[0] + p[2] || my < p[1] || my > p[1] + p[3]) return false;
        filesScroll += ScrollPan.rowStep(sy);   // 纯横向事件 = 0 行（命中仍返回 true 吞掉）/ pure-X = 0 rows (a hit still returns true)
        if (filesScroll < 0) filesScroll = 0;
        if (filesScroll > importMaxScroll()) filesScroll = importMaxScroll();
        return true;
    }

    /** 滚动条拖拽（mouseMoved 转发，沿旧 handleImportScrollbarDrag 口径）；拖拽中返回 true
     *  供调用方断流。/ Scrollbar drag (forwarded from mouseMoved; the old
     *  handleImportScrollbarDrag shape); returns true while dragging so the caller stops
     *  its chain. */
    boolean filesDragTo(double my) {
        if (!filesSbDrag) return false;
        int maxScroll = importMaxScroll();
        if (maxScroll <= 0) return false;
        int trackH = importListRect()[3];
        float delta = (float) (my - filesDragY) / (trackH - FILES_THUMB_H);
        int newOff = filesDragOff + (int) Math.round(delta * maxScroll);
        if (newOff < 0) newOff = 0;
        if (newOff > maxScroll) newOff = maxScroll;
        filesScroll = newOff;
        return true;
    }

    /** 拖拽收尾（mouseReleased 转发）；拖拽中返回 true 供调用方吞释放。
     *  Drag finish (forwarded from mouseReleased); returns true while a drag was live so
     *  the caller consumes the release. */
    boolean filesDragEnd() {
        boolean was = filesSbDrag;
        filesSbDrag = false;
        return was;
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

    private static final int PERF_BTN_H = PerfMonitorLayout.BUTTON_HEIGHT;
    private static final int PERF_ROW_H = 10;
    private static final int PERF_COL_SHOT_W = 44;
    private static final int PERF_CHAPTER_ROW_H_FULL = 20;
    private static final int PERF_HIST_PLOT_H = 34;
    private static final int PERF_HIST_BUCKETS = 16;
    private static final int PERF_SPARK_ROW_H = 12;
    private static final int PERF_SCROLL_STEP = 30;
    private static final int PERF_BAR_GREEN = 0xFF55CC55;
    private static final int PERF_BAR_LIME = 0xFF99DD55;
    private static final int PERF_BAR_YELLOW = 0xFFDDCC44;
    private static final int PERF_BAR_RED = 0xFFDD4444;
    private static final int PERF_RATE_EXCELLENT = 0xFF66FF66;
    private static final int PERF_RATE_GREAT = 0xFF99EE66;
    private static final int PERF_RATE_GOOD = 0xFFCCEE66;
    private static final int PERF_RATE_STRAINED = 0xFFFFAA44;
    private static final int PERF_RATE_POOR = 0xFFFF5555;

    private enum MonitorPage { LIVE, REPORT }
    private MonitorPage monitorPage = MonitorPage.LIVE;
    private List<PerfBenchmark.Result> displayedResults = List.of();
    private int perfReportScroll;
    private long perfCopiedUntil;

    /** 只有新完成的快照才自动切页；来回切换保留阅读位置。 / Only a newly completed
     *  snapshot opens the report automatically; manual switches retain the reading position. */
    private void syncReportPage() {
        if (panel != null) return;
        var b = ed.perfBench;
        if (b.hasLastResults() && b.results() != displayedResults) {
            displayedResults = b.results();
            monitorPage = MonitorPage.REPORT;
            perfReportScroll = 0;
            perfCopiedUntil = 0;
        }
    }

    private int[] perfTabRect(int[] p, MonitorPage page) {
        int w = (p[2] - 20) / 2;
        return new int[]{p[0] + 8 + (page == MonitorPage.REPORT ? w + 4 : 0), p[1] + 22, w, 18};
    }

    private boolean showingReport() {
        return monitorPage == MonitorPage.REPORT && (panel == null ? ed.perfBench.hasLastResults() : panelReport != null);
    }

    private void captureMonitor(CompoundTag t) {
        t.putBoolean("report", monitorPage == MonitorPage.REPORT);
        t.putBoolean("hasReport", ed.perfBench.hasLastResults());
        t.putBoolean("canRun", ed.host.canStartPerfTest());
        var status = monitorStatus();
        if (status.warning() != null) t.putString("precondition", ArGraphPresentation.limit(status.warning(), 128));
        t.putBoolean("lost", status.focusLost());
        t.putBoolean("aborted", status.aborted());
        if (showingReport()) {
            t.putInt("scroll", perfReportScroll);
            t.putBoolean("copied", System.currentTimeMillis() < perfCopiedUntil);
            t.put("result", ArMonitorReport.local(ed.perfBench).capture(PERF_HIST_BUCKETS));
        } else if (monitorPage == MonitorPage.LIVE) {
            t.putInt("fps", Minecraft.getInstance().getFps());
            int[] samples = new int[fpsHistLen];
            for (int i = 0; i < samples.length; i++) samples[i] = Math.round(fpsHist[i]);
            t.putIntArray("samples", samples);
            var runtime = Runtime.getRuntime();
            t.putLong("used", (runtime.totalMemory() - runtime.freeMemory()) >> 20);
            t.putLong("max", runtime.maxMemory() >> 20);
        }
    }

    private void applyMonitor(CompoundTag t) {
        monitorPage = t.getBoolean("report") ? MonitorPage.REPORT : MonitorPage.LIVE;
        perfCopiedUntil = t.getBoolean("copied") ? Long.MAX_VALUE : 0;
        perfReportScroll = t.getInt("scroll");
        panelReport = ArMonitorReport.read(t.getCompound("result"));
        displayedResults = panelReport == null ? List.of() : panelReport.results();
        int[] values = t.getIntArray("samples");
        fpsHistLen = Math.min(HIST_SLOTS, values.length);
        for (int i = 0; i < fpsHistLen; i++) fpsHist[i] = Math.clamp(values[i], 0, 1_000_000);
    }

    private record MonitorStatus(String warning, boolean focusLost, boolean aborted) {
        int rows() { return (warning == null ? 0 : 1) + (focusLost ? 1 : 0) + (aborted ? 1 : 0); }
    }

    private MonitorStatus monitorStatus() {
        if (panel != null) return new MonitorStatus(panel.contains("precondition")
            ? ArGraphPresentation.limit(panel.getString("precondition"), 128) : null,
            panel.getBoolean("lost"), panel.getBoolean("aborted"));
        var b = ed.perfBench;
        if (showingReport()) {
            var env = b.reportEnvironment();
            return new MonitorStatus(perfWarning(env.vsyncOn(), env.fpsCapped(), env.fpsCap()),
                b.lastFocusLost(), b.lastAborted());
        }
        return new MonitorStatus(perfWarning(PerfBenchDriver.vsyncOn(), PerfBenchDriver.fpsCapped(),
            PerfBenchDriver.fpsCap()), false, b.lastAborted());
    }

    private static String perfWarning(boolean vsync, boolean capped, int cap) {
        if (vsync && capped) return I18n.get("gui.create_schematic_compute.perfbench.warn_pre");
        if (vsync) return I18n.get("gui.create_schematic_compute.perfbench.warn_vsync");
        if (capped) return I18n.get("gui.create_schematic_compute.perfbench.warn_fps", cap);
        return null;
    }

    /** 底部按钮、状态和正文共用布局，命中与绘制使用同一个矩形。
     *  Footer actions, status and content share one layout; hit testing uses the drawn bounds. */
    private int[] perfActionRect(int[] p, PerfMonitorLayout.Vertical layout, boolean copy) {
        int x = p[0] + 8, w = p[2] - 16;
        if (showingReport()) {
            int copyW = (w - 4) / 2;
            if (copy) w = copyW;
            else { x += copyW + 4; w -= copyW + 4; }
        }
        return new int[]{x, p[1] + layout.buttonY(), w, PERF_BTN_H};
    }

    private void renderMonitorPanel(GuiGraphics g, int mx, int my) {
        syncReportPage();
        int[] p = panelRect();
        int x = p[0] + 8, w = p[2] - 16;
        if (w < 8 || p[3] < 18) return;
        var mc = Minecraft.getInstance();
        Font f = mc.font;
        g.fill(p[0], p[1], p[0] + p[2], p[1] + p[3], NodeRenderer.withAlpha(NodeRenderer.PBG(), 0xEE));
        g.renderOutline(p[0], p[1], p[2], p[3], NodeRenderer.CSB());
        g.drawString(f, f.plainSubstrByWidth(I18n.get("gui.create_schematic_compute.sidebar.monitor"), w),
            x, p[1] + 8, NodeRenderer.CCT(), false);
        if (p[3] < 41) return;
        drawPerfButton(g, f, perfTabRect(p, MonitorPage.LIVE), mx, my,
            I18n.get("gui.create_schematic_compute.perfbench.tab_live"), monitorPage == MonitorPage.LIVE);
        drawPerfButton(g, f, perfTabRect(p, MonitorPage.REPORT), mx, my,
            I18n.get("gui.create_schematic_compute.perfbench.tab_report"), monitorPage == MonitorPage.REPORT);

        MonitorStatus status = monitorStatus();
        var layout = new PerfMonitorLayout.Vertical(p[3], status.rows());
        int top = p[1] + PerfMonitorLayout.BODY_TOP, bottom = p[1] + layout.bodyBottom();
        if (bottom > top) {
            g.enableScissor(x - 2, top, x + w + 2, bottom);
            try {
                if (monitorPage == MonitorPage.LIVE) renderLiveReadings(g, f, x, w, top, bottom,
                    panel == null ? mc.getFps() : Math.clamp(panel.getInt("fps"), 0, 1_000_000));
                else if (showingReport()) renderPerfFinished(g, f, x, w, top, bottom, layout);
                else {
                    int y = drawMonitorText(g, f, "empty", x, w, top + 6, bottom, NodeRenderer.CCT());
                    y = drawMonitorText(g, f, "desc", x, w, y + 4, bottom, 0xFFAAAAAA);
                    drawMonitorText(g, f, "desc2", x, w, y + 4, bottom, 0xFF999999);
                }
            } finally {
                g.disableScissor();
            }
            if (showingReport()) drawPerfReportScrollbar(g, p, top, bottom, perfReportMaxScroll(w, layout));
        }
        if (!layout.actionsFit()) return;
        if (layout.statusY() >= PerfMonitorLayout.BODY_TOP) {
            int y = p[1] + layout.statusY();
            if (status.aborted()) {
                g.drawString(f, f.plainSubstrByWidth(I18n.get(displayedResults.isEmpty()
                    ? "gui.create_schematic_compute.perfbench.aborted"
                    : "gui.create_schematic_compute.perfbench.aborted_keep"), w), x, y, 0xFFFFAA44, false);
                y += PERF_ROW_H;
            }
            if (status.warning() != null) {
                g.drawString(f, f.plainSubstrByWidth(status.warning(), w), x, y, 0xFFFFAA44, false);
                y += PERF_ROW_H;
            }
            if (status.focusLost()) g.drawString(f, f.plainSubstrByWidth(
                I18n.get("gui.create_schematic_compute.perfbench.warn_focus"), w), x, y, 0xFFFFAA44, false);
        }
        if (showingReport()) {
            boolean copied = System.currentTimeMillis() < perfCopiedUntil;
            drawPerfButton(g, f, perfActionRect(p, layout, true), mx, my, I18n.get(copied
                ? "gui.create_schematic_compute.perfbench.copied"
                : "gui.create_schematic_compute.perfbench.copy"), copied);
        }
        drawPerfButton(g, f, perfActionRect(p, layout, false), mx, my,
            I18n.get((panel == null ? ed.perfBench.hasLastResults() : panel.getBoolean("hasReport"))
                ? "gui.create_schematic_compute.perfbench.rerun" : "gui.create_schematic_compute.perfbench.run"),
            panel == null ? ed.host.canStartPerfTest() : panel.getBoolean("canRun"));
    }

    private static void drawPerfButton(GuiGraphics g, Font f, int[] r, int mx, int my, String text, boolean active) {
        boolean hover = inRect(r, mx, my);
        g.fill(r[0], r[1], r[0] + r[2], r[1] + r[3], hover ? NodeRenderer.HOV()
            : NodeRenderer.withAlpha(NodeRenderer.ACC(), active ? 0x38 : 0x12));
        g.renderOutline(r[0], r[1], r[2], r[3], active ? NodeRenderer.ACC() : NodeRenderer.CSB());
        String label = f.plainSubstrByWidth(text, Math.max(0, r[2] - 8));
        g.drawString(f, label, r[0] + (r[2] - f.width(label)) / 2, r[1] + (r[3] - 8) / 2,
            active || hover ? EditorTheme.get().textBright() : EditorTheme.get().text(), false);
    }

    private static int drawMonitorText(GuiGraphics g, Font f, String key, int x, int w, int y, int bottom, int color) {
        for (var line : f.split(FormattedText.of(I18n.get("gui.create_schematic_compute.perfbench." + key)), w)) {
            if (y + PERF_ROW_H > bottom) break;
            g.drawString(f, line, x, y, color, false);
            y += PERF_ROW_H;
        }
        return y;
    }

    private void renderLiveReadings(GuiGraphics g, Font f, int x, int w, int top, int bottom, int fps) {
        long now = System.currentTimeMillis();
        if (panel == null && now - lastSampleAt >= SAMPLE_MS) {
            if (now - lastSampleAt >= HIST_SLOTS * SAMPLE_MS) fpsHistLen = 0;
            lastSampleAt = now;
            if (fpsHistLen == HIST_SLOTS) {
                System.arraycopy(fpsHist, 1, fpsHist, 0, HIST_SLOTS - 1);
                fpsHistLen--;
            }
            fpsHist[fpsHistLen++] = fps;
        }

        String primary = fps + " FPS";
        var pose = g.pose();
        pose.pushPose();
        pose.translate(x, top + 4, 0);
        pose.scale(2f, 2f, 1f);
        g.drawString(f, primary, 0, 0, NodeRenderer.CCT(), false);
        pose.popPose();
        String frame = fps > 0 ? "≈ " + perfMs(1000.0 / fps) : "— ms";
        if (2 * f.width(primary) + 8 + f.width(frame) <= w)
            g.drawString(f, frame, x + w - f.width(frame), top + 9, 0xFFAAAAAA, false);

        int y = top + 27, scale = fpsScale();
        String title = I18n.get("gui.create_schematic_compute.perfmon.trend");
        String cap = I18n.get("gui.create_schematic_compute.perfmon.trend_cap", scale);
        g.drawString(f, title, x, y, 0xFFAAAAAA, false);
        if (f.width(title) + f.width(cap) + 6 <= w)
            g.drawString(f, cap, x + w - f.width(cap), y, 0xFFAAAAAA, false);
        int plotTop = y + 12, plotH = Math.clamp(bottom - plotTop - 67, 16, 56), base = plotTop + plotH;
        g.fill(x, plotTop, x + w, base, NodeRenderer.withAlpha(NodeRenderer.ACC(), 0x11));
        g.fill(x, plotTop + plotH / 2, x + w, plotTop + plotH / 2 + 1, NodeRenderer.PBR());
        g.fill(x, base, x + w, base + 1, NodeRenderer.CSB());
        for (int i = 0; i < fpsHistLen; i++) {
            int bh = Math.round(Math.min(fpsHist[i], scale) / (float) scale * plotH);
            int slot = HIST_SLOTS - fpsHistLen + i;
            int bx = x + slot * w / HIST_SLOTS, nextX = x + (slot + 1) * w / HIST_SLOTS;
            if (bh > 0 && nextX > bx) g.fill(bx, base - bh, nextX - (nextX - bx > 2 ? 1 : 0), base,
                i == fpsHistLen - 1 ? NodeRenderer.ACC() : NodeRenderer.withAlpha(NodeRenderer.ACC(), 0x88));
        }

        var runtime = Runtime.getRuntime();
        long used = panel == null ? (runtime.totalMemory() - runtime.freeMemory()) >> 20 : Math.max(0, panel.getLong("used"));
        long max = Math.max(1, panel == null ? runtime.maxMemory() >> 20 : panel.getLong("max"));
        y = monRow(g, f, x, w, base + 8, I18n.get("gui.create_schematic_compute.perfmon.memory"),
            used + " / " + max + " MiB");
        g.fill(x, y, x + w, y + 4, NodeRenderer.PBR());
        g.fill(x, y, x + (int) Math.min(w, used * (double) w / max), y + 4, NodeRenderer.ACC());
        var graph = ed.getGraph();
        int tileW = w / 3;
        drawLiveMetric(g, f, x, tileW, y + 12, "nodes", Integer.toString(graph.nodes.size()));
        drawLiveMetric(g, f, x + tileW, tileW, y + 12, "wires", Integer.toString(graph.connections.size()));
        drawLiveMetric(g, f, x + 2 * tileW, w - 2 * tileW, y + 12, "zoom", Math.round(ed.zoom * 100) + "%");
    }

    private static void drawLiveMetric(GuiGraphics g, Font f, int x, int w, int y, String key, String value) {
        g.drawString(f, f.plainSubstrByWidth(I18n.get("gui.create_schematic_compute.perfmon." + key), w - 4),
            x, y, 0xFFAAAAAA, false);
        g.drawString(f, f.plainSubstrByWidth(value, w - 4), x, y + 11, NodeRenderer.CCT(), false);
    }

    /** 点是否落在矩形内（几何单源命中）。/ Whether a point lands inside a rect (single-source hit). */
    private static boolean inRect(int[] r, double mx, double my) {
        return mx >= r[0] && mx <= r[0] + r[2] && my >= r[1] && my <= r[1] + r[3];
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

    private static int perfShotWidth(int w) { return Math.min(PERF_COL_SHOT_W, w / 4); }

    private static int perfColRight(int x, int w, int col) {
        int shot = perfShotWidth(w);
        return x + shot + (col + 1) * (w - shot) / 5;
    }

    /** 摘要窄窗改成单列，保留所有指标。 / Narrow reports stack every summary metric. */
    private static int perfSummaryRows(int w) { return w >= 208 ? 5 : 10; }

    private record ReportSections(int summary, int environment, int table, int histogram, int trends, int end) {}

    private ReportSections reportSections(int w) {
        int rows = displayedResults.size();
        int summary = 16;
        int env = summary + perfSummaryRows(w) * PERF_ROW_H + 8;
        int table = env + PERF_ROW_H + 8;
        int histogram = table + PERF_ROW_H + rows * PERF_CHAPTER_ROW_H_FULL + 8;
        int trends = histogram + PERF_HIST_PLOT_H + 3 * PERF_ROW_H;
        return new ReportSections(summary, env, table, histogram, trends,
            trends + PERF_ROW_H + 2 + rows * PERF_SPARK_ROW_H + 4);
    }

    private int perfReportMaxScroll(int w, PerfMonitorLayout.Vertical layout) {
        return layout.maxScroll(reportSections(w).end());
    }

    private void renderPerfFinished(GuiGraphics g, Font f, int x, int w, int top, int bottom,
                                    PerfMonitorLayout.Vertical layout) {
        var b = panel != null ? panelReport : ArMonitorReport.local(ed.perfBench);
        var sections = reportSections(w);
        perfReportScroll = Math.clamp(perfReportScroll, 0, layout.maxScroll(sections.end()));
        int y = top - perfReportScroll;
        drawPerfRatingRow(g, f, x, w, y + 2, b, b.summary());
        int summaryY = y + sections.summary();
        g.fill(x - 2, summaryY - 3, x + w + 2, summaryY + perfSummaryRows(w) * PERF_ROW_H + 1,
            NodeRenderer.withAlpha(NodeRenderer.ACC(), 0x16));
        drawPerfSummaryFull(g, f, x, w, summaryY, b);
        var env = b.reportEnvironment();
        g.drawString(f, f.plainSubstrByWidth(I18n.get("gui.create_schematic_compute.perfbench.env",
            env.width() + "×" + env.height(), I18n.get(env.textLod()
                ? "gui.create_schematic_compute.perfbench.lod_on"
                : "gui.create_schematic_compute.perfbench.lod_off")), w),
            x, y + sections.environment(), 0xFFAAAAAA, false);
        var rows = b.results();
        int tableY = y + sections.table();
        if (tableY < bottom && tableY + PERF_ROW_H + rows.size() * PERF_CHAPTER_ROW_H_FULL > top) {
            drawPerfTableHeader(g, f, x, w, tableY);
            for (int i = 0; i < rows.size(); i++)
                drawPerfChapterRowFull(g, f, x, w, tableY + PERF_ROW_H + i * PERF_CHAPTER_ROW_H_FULL,
                    rows.get(i), i % 2 == 0, b);
        }
        if (y + sections.histogram() < bottom && y + sections.trends() > top)
            drawPerfHistogram(g, f, x, w, y + sections.histogram(), b.summary(), b);
        int trendsY = y + sections.trends();
        if (trendsY < bottom && y + sections.end() > top) {
            g.drawString(f, I18n.get("gui.create_schematic_compute.perfbench.spark_title"), x, trendsY,
                NodeRenderer.CCT(), false);
            for (int i = 0; i < rows.size(); i++)
                drawPerfSparkRow(g, f, x, w, trendsY + PERF_ROW_H + 2 + i * PERF_SPARK_ROW_H, rows.get(i));
        }
    }

    private void drawPerfReportScrollbar(GuiGraphics g, int[] p, int top, int bottom, int max) {
        int trackH = bottom - top;
        if (max <= 0 || trackH <= 8) return;
        int thumbH = Math.max(8, trackH * trackH / (trackH + max));
        int thumbY = top + (int) ((long) (trackH - thumbH) * perfReportScroll / max);
        int tx = p[0] + p[2] - 4;
        g.fill(tx, top, tx + 2, bottom, NodeRenderer.withAlpha(NodeRenderer.ACC(), 0x22));
        g.fill(tx, thumbY, tx + 2, thumbY + thumbH, NodeRenderer.ACC());
    }

    /** 评级行：全局 1% low 分档的彩色 ★ 词 + 放得下时右侧「最差段 X」（含段名与 FPS）。
     *  / The rating row: the global 1% low banded into a coloured ★ word, plus the "worst shot
     *  X" (short name + FPS) right-aligned when it fits. */
    private void drawPerfRatingRow(GuiGraphics g, Font f, int x0, int w, int y,
                                   ArMonitorReport b, PerfBenchmark.Summary s) {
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
                                   PerfBenchmark.Summary s, ArMonitorReport b) {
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
                if (bh > 0 && nextX > cursor) g.fill(cursor, plotBottom - bh, nextX, plotBottom,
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
                                        PerfBenchmark.Result r, boolean band, ArMonitorReport b) {
        if (band) g.fill(x0 - 2, y - 1, x0 + w + 2, y + PERF_CHAPTER_ROW_H_FULL - 1,
            NodeRenderer.withAlpha(NodeRenderer.ACC(), 0x10));
        drawPerfTableRow(g, f, x0, w, y, r);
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
    private static double perfPeakChapterFps(ArMonitorReport b) {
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
        g.drawString(f, f.plainSubstrByWidth(I18n.get(perfShotShortKey(r.shot())), perfShotWidth(w) - 2), x0, y, 0xFFDDCCAA, false);
        float[] spark = r.sparkFps();
        if (spark.length == 0) return;
        int sx = x0 + perfShotWidth(w);
        int sw = w - perfShotWidth(w);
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
            if (bh > 0 && nextX > cursor) {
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
                                     ArMonitorReport b) {
        var s = b.summary();
        int pairH = perfSummaryRows(w) / 5 * PERF_ROW_H;
        perfSumPair(g, f, x0, w, y,
            I18n.get("gui.create_schematic_compute.perfbench.sum_avg_fps"), perfNum1(s.avgFps()),
            I18n.get("gui.create_schematic_compute.perfbench.sum_low1"), perfNum1(s.low1Fps()));
        perfSumPair(g, f, x0, w, y + 1 * pairH,
            I18n.get("gui.create_schematic_compute.perfbench.sum_p50"), perfMs(s.p50Ms()),
            I18n.get("gui.create_schematic_compute.perfbench.sum_p99"), perfMs(s.p99Ms()));
        perfSumPair(g, f, x0, w, y + 2 * pairH,
            I18n.get("gui.create_schematic_compute.perfbench.sum_jitter"), perfMs(s.jitterMs()),
            I18n.get("gui.create_schematic_compute.perfbench.sum_hitch"),
                perfHitchValue(s));
        perfSumPair(g, f, x0, w, y + 3 * pairH,
            I18n.get("gui.create_schematic_compute.perfbench.sum_canvas"), perfMs(s.avgCanvasMs()),
            I18n.get("gui.create_schematic_compute.perfbench.sum_canvas_p95"),
                perfMs(s.canvasP95Ms()));
        perfSumPair(g, f, x0, w, y + 4 * pairH,
            I18n.get("gui.create_schematic_compute.perfbench.sum_worst"),
                perfNum1(s.worstChapterFps()) + " FPS",
            I18n.get("gui.create_schematic_compute.perfbench.samples"), Integer.toString(s.totalFrames()));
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
    private void drawPerfTableHeader(GuiGraphics g, Font f, int x0, int w, int y) {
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
            drawPerfColumn(g, f, x0, w, y, i, nums[i], c);
        }
    }

    /** 结果表一行：段（短镜头名）+ FPS / 1% low / avg / p95 / 画布（1 位小数、Locale.ROOT、
     *  右对齐）。 / One results row: shot (short name) + FPS / 1% low / avg / p95 / canvas
     *  (1 decimal, Locale.ROOT, right-aligned). */
    private void drawPerfTableRow(GuiGraphics g, Font f, int x0, int w, int y,
                                  PerfBenchmark.Result r) {
        g.drawString(f, f.plainSubstrByWidth(I18n.get(perfShotShortKey(r.shot())), perfShotWidth(w) - 2), x0, y, 0xFFDDCCAA, false);
        String[] nums = {
            perfNum1(r.fps()),
            perfNum1(r.low1Fps()),
            perfNum1(r.avgMs()),
            perfNum1(r.p95Ms()),
            perfNum1(r.canvasAvgMs()),
        };
        for (int i = 0; i < nums.length; i++) {
            drawPerfColumn(g, f, x0, w, y, i, nums[i], 0xFFEEEEEE);
        }
    }

    private static void drawPerfColumn(GuiGraphics g, Font f, int x, int w, int y, int col, String text, int color) {
        int right = perfColRight(x, w, col);
        int left = col == 0 ? x + perfShotWidth(w) : perfColRight(x, w, col - 1);
        String label = f.plainSubstrByWidth(text, Math.max(0, right - left - 3));
        g.drawString(f, label, right - f.width(label), y, color, false);
    }

    private static void perfSumPair(GuiGraphics g, Font f, int x, int w, int y,
                                    String lLabel, String lValue, String rLabel, String rValue) {
        boolean stacked = perfSummaryRows(w) == 10;
        int colW = stacked ? w : (w - 12) / 2;
        drawSummaryMetric(g, f, x, colW, y, lLabel, lValue);
        drawSummaryMetric(g, f, stacked ? x : x + w - colW, colW, stacked ? y + PERF_ROW_H : y, rLabel, rValue);
    }

    private static void drawSummaryMetric(GuiGraphics g, Font f, int x, int w, int y, String label, String value) {
        String clippedValue = f.plainSubstrByWidth(value, w);
        int valueX = x + w - f.width(clippedValue);
        g.drawString(f, f.plainSubstrByWidth(label, Math.max(0, valueX - x - 4)), x, y, 0xFFAAAAAA, false);
        g.drawString(f, clippedValue, valueX, y, 0xFFEEEEEE, false);
    }

    /** 复制 TSV 到剪贴板并亮起「已复制」约 1.5s。/ Copy the TSV to the clipboard and light
     *  "Copied" for ~1.5s. */
    private void perfCopy() {
        Minecraft.getInstance().keyboardHandler.setClipboard(
            PerfBenchmark.toTsv(ed.perfBench.results()));
        perfCopiedUntil = System.currentTimeMillis() + 1500;
    }

    // ── 终端控制台面板 / terminal console panel ──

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
        var lines = panel == null ? core.visibleOutput(rows) : visibleTerminalRows(panelRows, rows);
        boolean focused = panel == null ? core.isFocused() : panel.getBoolean("inputFocus");
        int firstY = top + (rows - lines.size()) * rowH;
        for (int i = 0; i < lines.size(); i++) {
            String s = lines.get(i);
            g.drawString(mc.font, mc.font.plainSubstrByWidth(s, ir[2]), p[0] + 8, firstY + i * rowH, EditorTheme.get().textMuted(), false);
        }
        g.fill(ir[0], ir[1], ir[0] + ir[2], ir[1] + ir[3], EditorTheme.get().insetBg());
        g.renderOutline(ir[0], ir[1], ir[2], ir[3], focused ? NodeRenderer.ACC() : EditorTheme.get().panelBorder());
        // 输入行 + 插入符（聚焦时半秒闪烁；超宽按可见宽度截断，插入符越界不画）。
        // Input row + caret (half-second blink while focused; overlong text truncates to the
        // visible width and an off-panel caret is not drawn).
        String in = panel == null ? core.inputLine() : ArGraphPresentation.limit(panel.getString("input"), 256);
        int caret = panel == null ? core.caretIndex() : Math.max(0, panel.getInt("cursor"));
        g.drawString(mc.font, mc.font.plainSubstrByWidth("> " + in, ir[2] - 8), ir[0] + 4, ir[1] + 4, EditorTheme.get().textMuted(), false);
        if (focused && (System.currentTimeMillis() / 500) % 2 == 0) {
            int cx = ir[0] + 4 + mc.font.width(in.substring(0, Math.min(caret, in.length()))) + mc.font.width("> ");
            if (cx < ir[0] + ir[2] - 3) g.fill(cx, ir[1] + 4, cx + 1, ir[1] + 12, EditorTheme.get().textMuted());
        }
        if (panel == null ? core.isAwaitingResponse() : panel.getBoolean("waiting")) {
            String wait = "…";
            g.drawString(mc.font, wait, ir[0] + ir[2] - 4 - mc.font.width(wait), ir[1] + 4, EditorTheme.get().textMuted(), false);
        } else if (panel == null ? core.isResponseTimedOut() : panel.getBoolean("timedOut")) {
            String hint = I18n.get("gui.create_schematic_compute.sidebar.terminal_timeout");
            g.drawString(mc.font, hint, p[0] + p[2] - 8 - mc.font.width(hint), p[1] + 8,
                EditorTheme.get().warning(), false);
        }
    }

    // ── 输入 / input ──

    private boolean turnRailPage(SidebarRailLayout layout, boolean next, int btn) {
        if (btn == 0 && layout.canTurn(next)) {
            railPage = layout.page() + (next ? 1 : -1);
            pressedItem = null;
        }
        return true;
    }

    private boolean clickRailItem(RailItem k) {
        pressedItem = k; pressedAt = System.currentTimeMillis(); // 弹出回弹 / pop feedback
        // 显示布局模式只属于「方块」页：点开任何别的面板（书签/节点库/文件/性能监视器/终端/设置）
        // 先收回显示布局模式（工具段与显示画布退出），该面板在图模式上打开；「设置」是整屏界面，
        // 先落回「方块」页再开。
        // Display-layout mode belongs to the Block page: opening any other panel (bookmarks,
        // node library, files, performance monitor, terminal, settings) retracts the mode first
        // (the tools section and the display canvas step back) and the panel opens over the
        // graph editor; settings is a full-screen view, so it lands on the Block page before
        // opening.
        if (displayModeActive() && retractsMode(k)) {
            retractDisplayModeForPanel();
            if (k == RailItem.SETTINGS) setSection(Section.GRAPH);
        }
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
            case FILES -> {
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

    /** 命中侧边栏则消费（图标条 / 图面板 / 钉住菜单）。
     *  Consume when the click lands on the sidebar (rail / graph panel / pinned menu). */
    boolean mouseClicked(double mx, double my, int btn) {
        var rail = railLayout();
        if (rail.expand().contains(mx, my)) return clickRailItem(RailItem.EXPAND);
        if (rail.settings().contains(mx, my)) return clickRailItem(RailItem.SETTINGS);
        if (rail.pageCount() > 1) {
            if (rail.pageButton(false).contains(mx, my)) return turnRailPage(rail, false, btn);
            if (rail.pageButton(true).contains(mx, my)) return turnRailPage(rail, true, btn);
        }
        for (int i = rail.firstItem(); i < rail.endItem(); i++) {
            if (rail.item(i).contains(mx, my)) return clickRailItem(pageItems().get(i));
        }
        if (mx >= rail.x() && mx < rail.x() + rail.width() && my >= 0 && my < rail.height()) return true;
        if (open == Section.NODES && ed.renderer.isMenuHit(mx, my)) {
            ed.tryAddMenuClick(mx, my, btn, ed.getGraph());
            return true;
        }
        if (open == Section.GRAPH) {
            int[] p = panelRect();
            if (mx >= p[0] && mx <= p[0] + p[2] && my >= p[1] && my <= p[1] + p[3]) {
                // 显示布局模式下同一页是工具段：点击全部归它（方块机制行此时不画）。
                // In display-layout mode this page is the tools section: clicks all belong to
                // it (the block-mechanic rows are not drawn then).
                if (inlineTools() != null) {
                    displayTools.mouseClicked(mx, my, btn);
                    return true;
                }
                // 第三方方块设置页入口（API 注册；所有宿主都查）。
                // Third-party Block settings entries (API-registered; checked on every host).
                if (btn == 0) {
                    var addonPanels = BlockSettingsPanelRegistry.panelsFor(ed.host.blockId());
                    for (int i = 0; i < addonPanels.size(); i++) {
                        if (inRect(blockPanelRowRect(i), mx, my)) {
                            pressBlockRow(7 + i);
                            ed.unfocusNameEdit();
                            ed.commitFocusedEnterActions();
                            openBlockSettings(addonPanels.get(i));
                            return true;
                        }
                    }
                }
                // 全息显示器的方块机制行：HUD 直控立即发包，「屏幕设置」开页，「显示布局」
                // 进入显示布局模式（同一页随即换装成工具段）。
                // The monitor's block-mechanic rows: the HUD toggle ships at once, Screen
                // Settings opens the page and Display Layout enters display-layout mode (the
                // same page then turns into the tools section).
                if (ed.host.supportsDisplayTools() && btn == 0) {
                    DisplayToolsSource source = ed.host.displayToolsSource();
                    if (source != null && inRect(blockHudRect(), mx, my)) {
                        ed.unfocusNameEdit();
                        pressBlockRow(0);
                        source.toggleHudMode();
                        return true;
                    }
                    if (inRect(blockRowRect(0), mx, my)) {
                        pressBlockRow(1);
                        ed.unfocusNameEdit();
                        ed.commitFocusedEnterActions();
                        setSection(Section.MONITOR_SETTINGS);
                        return true;
                    }
                    if (source != null && inRect(blockRowRect(1), mx, my)) {
                        pressBlockRow(2);
                        ed.unfocusNameEdit();
                        ed.commitFocusedEnterActions();
                        closeBookmarksFlyout(); // 收掉可能开着的书签面板 / collapse any open bookmark panel
                        source.enterDisplayMode();
                        return true;
                    }
                }
                // 功放电脑：监听音频入口开侧栏页。
                // The amplifier computer's Monitor Audio entry opens the sidebar page.
                if (ed.host.supportsAmplifierMonitor() && btn == 0 && inRect(blockRowRect(0), mx, my)) {
                    pressBlockRow(3);
                    ed.unfocusNameEdit();
                    ed.commitFocusedEnterActions();
                    setSection(Section.AMPLIFIER_MONITOR);
                    return true;
                }
                // 图名下的直控（多目标/自动/玩家/生物/结构）：立即发包。
                // The direct toggles under the name (multi/single, auto/manual, filters) ship immediately.
                if (ed.host.supportsRadarSettings() && btn == 0) {
                    RadarSettingsSource source = ed.host.radarSettingsSource();
                    if (source != null) {
                        for (int i = 0; i < 2; i++) {
                            if (inRect(blockToggleRect(i), mx, my)) {
                                ed.unfocusNameEdit();
                                pressBlockRow(i);
                                if (i == 0) source.toggleScanMode();
                                else source.toggleLockMode();
                                return true;
                            }
                        }
                        for (int i = 0; i < 3; i++) {
                            if (inRect(blockFilterRect(i), mx, my)) {
                                ed.unfocusNameEdit();
                                pressBlockRow(2 + i);
                                if (i == 0) source.toggleShowPlayers();
                                else if (i == 1) source.toggleShowMobs();
                                else source.toggleShowSable();
                                return true;
                            }
                        }
                    }
                    // 两行设置页入口：返回键与 Esc 回「方块」页。
                    // The two settings-page rows: Back and Esc return to the Block page.
                    for (int i = 0; i < 2; i++) {
                        if (inRect(blockRowRect(i), mx, my)) {
                            pressBlockRow(5 + i);
                            ed.unfocusNameEdit();
                            ed.commitFocusedEnterActions();
                            setSection(i == 0 ? Section.RADAR_VISUAL : Section.RADAR_SCAN);
                            return true;
                        }
                    }
                }
                if (!ed.clickGraphPanelBody(mx, my, btn)) ed.unfocusNameEdit();
                return true;
            }
        }
        if (open == Section.RADAR_VISUAL || open == Section.RADAR_SCAN) {
            int[] p = panelRect();
            if (mx >= p[0] && mx <= p[0] + p[2] && my >= p[1] && my <= p[1] + p[3]) {
                if (open == Section.RADAR_VISUAL && radarVisual != null) radarVisual.mouseClicked(mx, my, btn);
                if (open == Section.RADAR_SCAN && radarScan != null) radarScan.mouseClicked(mx, my, btn);
                return true;
            }
        }
        if (open == Section.BLOCK_PANEL) {
            int[] p = panelRect();
            if (mx >= p[0] && mx <= p[0] + p[2] && my >= p[1] && my <= p[1] + p[3]) {
                ed.commitFocusedEnterActions();
                ed.keys.clearCanvasFieldFocus();
                if (blockSettingsPage != null) blockSettingsPage.mouseClicked(mx, my, btn);
                return true;
            }
            // 点回画布时，侧栏不再持有输入焦点。 / Give focus back on canvas clicks.
            if (blockSettingsPage != null) blockSettingsPage.submit();
        }
        if (open == Section.AMPLIFIER_MONITOR) {
            int[] p = panelRect();
            if (mx >= p[0] && mx <= p[0] + p[2] && my >= p[1] && my <= p[1] + p[3]) {
                if (amplifierMonitor != null) amplifierMonitor.mouseClicked(mx, my, btn);
                return true;
            }
        }
        if (open == Section.MONITOR_SETTINGS) {
            int[] p = panelRect();
            if (mx >= p[0] && mx <= p[0] + p[2] && my >= p[1] && my <= p[1] + p[3]) {
                if (monitorSettings != null) monitorSettings.mouseClicked(mx, my, btn);
                return true;
            }
        }
        if (open == Section.FILES) {
            // 分视图点击（主视图动作行 / 导入列表 / 导出改名 / 新建确认），面板内一律吞。
            // Sub-view clicks (main action rows / import list / export rename / new-graph
            // confirm); in-panel clicks always swallow.
            if (filesClick(mx, my, btn)) return true;
        }
        if (open == Section.MONITOR) {
            int[] p = panelRect();
            if (!inRect(p, mx, my)) return false;
            if (btn != 0 || p[2] < 24 || p[3] < 41) return true;
            syncReportPage();
            for (MonitorPage page : MonitorPage.values()) {
                if (inRect(perfTabRect(p, page), mx, my)) {
                    monitorPage = page;
                    return true;
                }
            }
            var layout = new PerfMonitorLayout.Vertical(p[3], monitorStatus().rows());
            if (layout.actionsFit()) {
                if (showingReport() && inRect(perfActionRect(p, layout, true), mx, my)) perfCopy();
                // 宿主可以禁用「开始」（显示布局模式下测不了节点画布）。
                // A host may disable Start (display-layout mode cannot measure the node canvas).
                else if (ed.host.canStartPerfTest() && inRect(perfActionRect(p, layout, false), mx, my)) ed.perfBench.start();
            }
            return true;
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
        // 点到侧栏之外：工具段里输入框的编辑就此结束（提交并失焦）。
        // A click outside the sidebar ends a field edit in the tools section (commit and blur).
        if (open == Section.GRAPH && displayTools != null) displayTools.defocus();
        return false;
    }

    /** 钉住菜单上的滚轮 → 菜单滚动（画布缩放不受影响）。面板命中时纯横向事件（sy=0，触控板
     *  横滑 / Windows 斜滑的横向分轴）照旧吞掉但不再调用任何纵滚子函数——此前被当成「向下」一步；
     *  面板未命中则原样放行，画布上的纯横向交给 GraphEditor 的双指平移。
     *  Wheel over the pinned menu scrolls the menu (canvas zoom stays unaffected). A pure-X
     *  event inside a hit panel (sy=0 — a horizontal trackpad slide or the x half of a Windows
     *  split diagonal) is still swallowed but calls no vertical scroller (it used to read as
     *  "down one"); outside the panels it passes through untouched, so a pure-X on the canvas
     *  reaches GraphEditor's two-finger pan. */
    boolean mouseScrolled(double mx, double my, double sy) {
        // 雷达设置页不滚动：面板内滚轮不得缩放身后画布（面板外照常缩放）。
        // Radar pages never scroll: the wheel inside the panel must not zoom the canvas
        // behind it (outside the panel zoom works as usual).
        if (open == Section.RADAR_VISUAL || open == Section.RADAR_SCAN) {
            int[] p = panelRect();
            if (mx >= p[0] && mx <= p[0] + p[2] && my >= p[1] && my <= p[1] + p[3]) {
                if (sy != 0) {
                    if (open == Section.RADAR_VISUAL && radarVisual != null) radarVisual.scrollWheel(mx, my, sy);
                    else if (open == Section.RADAR_SCAN && radarScan != null) radarScan.scrollWheel(mx, my, sy);
                }
                return true;
            }
        }
        if (open == Section.BLOCK_PANEL) {
            int[] p = panelRect();
            if (mx >= p[0] && mx <= p[0] + p[2] && my >= p[1] && my <= p[1] + p[3]) {
                if (sy != 0 && blockSettingsPage != null) blockSettingsPage.scrollWheel(mx, my, sy);
                return true;
            }
        }
        if (open == Section.MONITOR_SETTINGS) {
            int[] p = panelRect();
            if (mx >= p[0] && mx <= p[0] + p[2] && my >= p[1] && my <= p[1] + p[3]) {
                if (sy != 0 && monitorSettings != null) monitorSettings.scrollWheel(mx, my, sy);
                return true;
            }
        }
        if (open == Section.AMPLIFIER_MONITOR) {
            int[] p = panelRect();
            if (mx >= p[0] && mx <= p[0] + p[2] && my >= p[1] && my <= p[1] + p[3]) {
                if (sy != 0 && amplifierMonitor != null) amplifierMonitor.scrollWheel(mx, my, sy);
                return true;
            }
        }
        if (open == Section.GRAPH && inlineTools() != null) {
            int[] p = panelRect();
            if (mx >= p[0] && mx <= p[0] + p[2] && my >= p[1] && my <= p[1] + p[3]) {
                if (sy != 0) displayTools.scrollWheel(mx, my, sy);
                return true;
            }
        }
        if (open == Section.NODES && ed.renderer.isMenuHit(mx, my)) {
            if (sy != 0) ed.renderer.scrollMenu((float) (-sy * 14));
            return true;
        }
        // 「文件」面板 IMPORT 视图的列表滚轮（面板内滚轮不影响画布缩放）。
        // The Files IMPORT view's list wheel (the panel's wheel never touches canvas zoom).
        if (filesScrollWheel(mx, my, sy)) return true;
        if (open == Section.MONITOR) {
            int[] p = panelRect();
            if (!inRect(p, mx, my)) return false;
            syncReportPage();
            if (showingReport() && p[2] >= 24) {
                var layout = new PerfMonitorLayout.Vertical(p[3], monitorStatus().rows());
                int max = perfReportMaxScroll(p[2] - 16, layout);
                if (sy != 0) {
                    long delta = Math.max(1, Math.round(Math.abs(sy) * PERF_SCROLL_STEP));
                    perfReportScroll = (int) Math.clamp(perfReportScroll + (sy > 0 ? -delta : delta), 0L, max);
                }
            }
            // 浮窗上的滚轮不缩放底下画布（包括实时页和已到边界的报告）。
            // Never zoom the covered canvas, even on the live tab or at report scroll limits.
            return true;
        }
        if (open == Section.TERMINAL) {
            // 终端输出区滚轮翻历史（精确钳制在渲染帧做）/ wheel over the console reviews
            // history (exact clamping happens on the render frame)
            int[] p = panelRect();
            if (mx >= p[0] && mx <= p[0] + p[2] && my >= p[1] && my <= p[1] + p[3]) {
                if (sy != 0) ed.console.core.scrollOutput(sy);
                return true;
            }
        }
        return false;
    }
}
