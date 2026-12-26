package io.github.y15173334444.create_schematic_compute.client.editor;

import com.google.gson.JsonParser;
import io.github.y15173334444.create_schematic_compute.client.editor.GraphSidebar.RailItem;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 全息显示器侧栏页的接线锚（设计见 docs/monitor-sidebar-tools-plan.md）：侧栏确实挂上了
 * 「屏幕设置」页并经宿主能力门控、设置页路由是通用的页路由（不再只提雷达）、「方块」页的
 * 机制行数按宿主给、宿主默认不带这些页、语言键在两种语言里成对出现。
 * <p>Wiring anchors for the monitor's sidebar pages (design in
 * docs/monitor-sidebar-tools-plan.md): the sidebar really carries the Screen Settings page
 * behind the host capability gate, the settings-page routing is generic (no longer radar-only
 * by name), the Block page's mechanic row count is per host, hosts opt in by default-off
 * capabilities, and the lang keys come in pairs across both languages.</p>
 */
class MonitorSidebarWiringTest {

    private static final String BASE = "src/main/java/io/github/y15173334444/create_schematic_compute/";
    private static final String SIDEBAR = BASE + "client/editor/GraphSidebar.java";
    private static final String EDITOR = BASE + "client/editor/GraphEditor.java";
    private static final String ROUTER = BASE + "client/editor/GraphKeyRouter.java";
    private static final String SCREEN = BASE + "blocks/MonitorScreen.java";
    private static final String LANG = "src/main/resources/assets/create_schematic_compute/lang/";
    private static final String MONITOR_PREFIX = "gui.create_schematic_compute.monitor.";

    private static String read(String path) throws Exception {
        return Files.readString(Path.of(path));
    }

    @Test
    @DisplayName("侧栏挂上了「屏幕设置」页，并经宿主能力门控 / the sidebar carries Screen Settings behind the host capability gate")
    void sidebarCarriesTheSettingsPage() throws Exception {
        String sidebar = read(SIDEBAR);
        assertTrue(sidebar.contains("MONITOR_SETTINGS, MONITOR, TERMINAL }"), "板块枚举里有 MONITOR_SETTINGS");
        assertTrue(sidebar.contains("if (ed.host.supportsDisplayTools()) {"), "显示器行与入口按宿主能力显示");
        assertTrue(sidebar.contains("setSection(Section.MONITOR_SETTINGS);"), "「屏幕设置」入口行打开本页");
        assertTrue(sidebar.contains("private void renderMonitorSettingsPanel("), "页框与标题由侧栏绘制");
        assertTrue(sidebar.contains("if (monitorSettings != null) monitorSettings.discard();"),
            "离开页面必须撤销草稿对 2D 画布的宽/长预览覆写");
    }

    @Test
    @DisplayName("设置页路由是通用页路由，不再以雷达命名 / settings-page routing is generic and no longer named after the radar")
    void pageRoutingIsGeneric() throws Exception {
        String sidebar = read(SIDEBAR);
        for (String name : new String[]{"pageKey", "pageChar", "pageDrag", "pageRelease"}) {
            assertTrue(sidebar.contains("boolean " + name + "("), "侧栏缺 " + name);
        }
        for (String old : new String[]{"boolean radarKey(", "boolean radarChar(", "boolean radarDrag(", "boolean radarRelease("}) {
            assertFalse(sidebar.contains(old), "只提雷达的旧路由名不得留存：" + old);
        }
        assertTrue(read(EDITOR).contains("if (sidebar.pageRelease(mx, my, btn)) return;"), "释放经页路由");
        assertTrue(read(EDITOR).contains("if (sidebar.pageDrag(mx, my, btn, dx, dy)) return true;"), "拖动经页路由");
        assertTrue(read(ROUTER).contains("if (ed.sidebar.pageKey(key, sc, mod)) return true;"), "按键经页路由");
        assertTrue(read(ROUTER).contains("if (ed.sidebar.pageChar(ch, mod)) return true;"), "字符经页路由");
    }

    @Test
    @DisplayName("设置页里 Enter 即应用 / Enter applies on the settings page")
    void enterAppliesOnTheSettingsPage() throws Exception {
        assertTrue(read(SIDEBAR).contains("if (monitorSettings != null) monitorSettings.submit();"),
            "Enter 必须交给页对象的 submit");
    }

    @Test
    @DisplayName("「方块」页的机制行数按宿主给，附属入口行排在全部机制行之后 / mechanic rows are counted per host and addon rows follow them all")
    void blockPageRowsAreCountedPerHost() throws Exception {
        String sidebar = read(SIDEBAR);
        assertTrue(sidebar.contains("int top = blockToggleTop() + blockDirectRows() * BLOCK_ROW_PITCH;"),
            "入口行排在直控行之后");
        assertTrue(sidebar.contains("int top = blockToggleTop() + (blockDirectRows() + blockEntryRows()) * BLOCK_ROW_PITCH;"),
            "第三方入口行必须排在直控与入口两类机制行之后");
        // 旧写法把附属入口行钉在「首行 + 3 行」，与雷达的第二个入口行（扫描设置）重叠。
        // The old form pinned addon rows at "first row + 3", overlapping the radar's second
        // entry row (scan settings).
        assertFalse(sidebar.contains("blockToggleTop() + 3 * BLOCK_ROW_PITCH"), "写死行数的旧写法不得回潮");
    }

    @Test
    @DisplayName("宿主能力默认关闭，只有全息显示器打开 / the capability is off by default and only the monitor opts in")
    void capabilityIsOptIn() throws Exception {
        String editor = read(EDITOR);
        assertTrue(editor.contains("default boolean supportsDisplayTools() { return false; }"), "能力默认 false");
        assertTrue(editor.contains("default DisplayToolsSource displayToolsSource() { return null; }"), "数据缝默认 null");
        String screen = read(SCREEN);
        assertTrue(screen.contains("public boolean supportsDisplayTools() { return true; }"), "显示器宿主打开能力");
        assertTrue(screen.contains("public DisplayToolsSource displayToolsSource() { return displaySource; }"), "显示器宿主给出数据缝");
    }

    @Test
    @DisplayName("显示器宿主只经设置包提交，并保留性能测试门 / the monitor host submits through the settings packet and keeps the perf-test gate")
    void monitorSubmitsThroughThePacketAndKeepsThePerfGate() throws Exception {
        String screen = read(SCREEN);
        assertTrue(screen.contains("renderGraphCanvas") && screen.contains("isPerfTestRunning()"),
            "宿主屏必须保留性能测试门（PerfBenchmarkWiringTest 同款要求）");
        int packets = screen.split("new MonitorSettingsPacket\\(blockPos", -1).length - 1;
        assertEquals(2, packets, "整组应用与 HUD 切换各发一次设置包");
    }

    @Test
    @DisplayName("显示器的语言键在两种语言里成对出现，页面用到的键都在 / monitor lang keys pair up and every key the pages use exists")
    void langKeysPairUp() throws Exception {
        String zhJson = read(LANG + "zh_cn.json");
        String enJson = read(LANG + "en_us.json");
        Set<String> zh = monitorKeys(zhJson);
        Set<String> en = monitorKeys(enJson);
        assertEquals(lines(en), lines(zh), "zh_cn 与 en_us 的 monitor 键集合必须一致");
        for (String suffix : new String[]{"settings_title", "settings_apply", "hud_mode", "preview", "orbit_hint",
                "group_size", "group_pos", "group_rot", "vis_scale",
                "scr_w", "scr_l", "scr_x", "scr_y", "scr_z", "scr_roll", "scr_pitch", "scr_yaw",
                "back_block", "layers", "layers_empty", "selected_element", "selected_none", "selected_locked",
                "scale", "rotation"}) {
            assertTrue(zh.contains(MONITOR_PREFIX + suffix), "缺语言键 monitor." + suffix);
        }
        String railKey = "gui.create_schematic_compute.sidebar.display_layout";
        assertTrue(JsonParser.parseString(zhJson).getAsJsonObject().has(railKey), "缺图标条标签 sidebar.display_layout（zh_cn）");
        assertTrue(JsonParser.parseString(enJson).getAsJsonObject().has(railKey), "缺图标条标签 sidebar.display_layout（en_us）");
    }

    @Test
    @DisplayName("「显示布局」不再是图标条项：所有宿主共用八项 / Display Layout is no longer a rail item — every host shares eight items")
    void displayLayoutLeavesTheRail() throws Exception {
        List<RailItem> expected = List.of(RailItem.NODES, RailItem.GRAPH, RailItem.BOOKMARKS,
            RailItem.SNAP, RailItem.TBAR, RailItem.FILES, RailItem.MONITOR, RailItem.TERMINAL);
        List<RailItem> actual = java.util.Arrays.stream(RailItem.values())
            .filter(expected::contains).toList();
        assertEquals(expected, actual, "图标条翻页项固定为八项，顺序不变");
        assertFalse(java.util.Arrays.stream(RailItem.values()).anyMatch(item -> item.name().equals("DISPLAY")),
            "「显示布局」图标条项已退役");
        String sidebar = read(SIDEBAR);
        for (String gone : new String[]{"RailItem.DISPLAY", "DISPLAY_TOOLS", "pageItemsFor", "displayToolsLit"}) {
            assertFalse(sidebar.contains(gone), "退役的旧形态不得回潮：" + gone);
        }
    }

    @Test
    @DisplayName("「方块」页在显示布局模式下原地换装成工具段 / the Block page turns into the tools section in display-layout mode")
    void blockPageCarriesTheToolsSection() throws Exception {
        String sidebar = read(SIDEBAR);
        // 图模式下多一行入口；点它进入模式，同一页随即换装。
        // Graph mode gains one entry row; clicking it enters the mode and the same page
        // turns into the tools section.
        assertTrue(sidebar.contains("if (inlineTools() != null) { renderDisplayToolsPanel(g, mx, my); return; }"),
            "模式进行中「方块」页换装成工具段");
        assertTrue(sidebar.contains("private DisplayToolsPanel inlineTools()"), "工具段按模式惰性建页");
        assertTrue(sidebar.contains("source.enterDisplayMode();"), "「显示布局」入口行进入模式");
        assertTrue(sidebar.split("blockRowRect\\(1\\)", -1).length - 1 >= 2, "入口行的渲染与命中都走同一矩形");
        assertTrue(sidebar.contains("private void renderDisplayToolsPanel("), "页框与标题由侧栏绘制");
        assertTrue(sidebar.contains("private void exitDisplayMode()"), "返回行与 Esc 的出口先落定再退模式");
        assertTrue(sidebar.contains("displayTools.leaving();"), "退模式与离开页面都要提交并取消排序");
        int exitStart = sidebar.indexOf("private void exitDisplayMode()");
        int exitEnd = sidebar.indexOf("private void renderDisplayToolsPanel(");
        assertTrue(exitStart >= 0 && exitEnd > exitStart
                && sidebar.substring(exitStart, exitEnd).contains("setSection(Section.GRAPH);"),
            "退出后落回「方块」页（侧栏不收起）");
        // 显示画布按同一份浮窗几何让位。
        // The display canvas yields to the one flyout geometry.
        assertTrue(sidebar.contains("int flyoutLeftEdge() { return flyoutLeft(); }"));
        assertTrue(sidebar.contains("|| open == Section.MONITOR_SETTINGS) return rx - PANEL_W;"));
    }

    @Test
    @DisplayName("设置页预览的点击优先于滚动控件，滚出视口的行不参与命中 / the preview click wins over scrolled content and off-viewport rows take no hits")
    void settingsPreviewClickIsNotPassedThrough() throws Exception {
        for (String file : new String[]{"MonitorSettingsPage.java", "RadarVisualPanel.java"}) {
            String page = read(BASE + "client/editor/" + file);
            int preview = page.indexOf("if (inside(x, previewBaseY, contentW, PREVIEW_H, mx, my)) {");
            int scrollbar = page.indexOf("scrollbarRect().contains(mx, my)");
            assertTrue(preview >= 0 && scrollbar > preview,
                file + "：预览命中必须排在滚动条之前（预览点击不得穿透）");
            assertTrue(page.contains("if (my >= viewportTop && my < viewportBottom) {"),
                file + "：控件只在视口内参与命中");
            assertTrue(page.contains("if (inside(x, previewBaseY, contentW, PREVIEW_H, mx, my)) return true;"),
                file + "：预览上的滚轮不滚动本页");
        }
        String scan = read(BASE + "client/editor/RadarScanPanel.java");
        assertTrue(scan.contains("if (my >= viewportTop && my < viewportBottom) {"), "扫描页：控件只在视口内参与命中");
        assertTrue(scan.contains("previewBaseY <= my && my < previewBaseY + PREVIEW_H) return true;"),
            "扫描页：预览上的滚轮不滚动本页");
    }

    @Test
    @DisplayName("画布接管三处钩子各在侧栏列守卫之后、图画布处理之前 / the three takeover hooks sit after the sidebar guards and before the graph canvas")
    void canvasTakeoverIsWiredBehindTheSidebarGuards() throws Exception {
        String editor = read(EDITOR);
        String router = read(ROUTER);
        String screen = read(SCREEN);
        int bookmarks = editor.indexOf("if (viewBookmarks.handlePanelClick(mx, my, btn)) return true;");
        int clickHook = editor.indexOf("if (canvas != null) return canvas.click(mx, my, btn);");
        assertTrue(bookmarks >= 0 && clickHook > bookmarks, "点击钩子在书签面板之后");
        int chart = editor.indexOf("if (chart.tryDebugChartClick(mx, my, btn, graph)) return true;");
        assertTrue(chart > clickHook, "点击钩子在图画布处理之前");
        int nameKey = router.indexOf("return topBarNameKey(key, sc, mod);");
        int keyHook = router.indexOf("if (canvas != null) return canvas.key(key, sc, mod);");
        int nodeFields = router.indexOf("for (var st : ed.nodeEditStatesById.values()) for (var f : st.fields) if (f.isFocused()) return f.keyPressed(key, sc, mod);");
        assertTrue(nameKey >= 0 && keyHook > nameKey && nodeFields > keyHook, "按键钩子在图名框之后、节点字段之前");
        int nameChar = router.indexOf("return ed.topBarNameEdit.charTyped(ch, mod);");
        int charHook = router.indexOf("if (canvas != null) return canvas.charTyped(ch, mod);");
        int nodeChar = router.indexOf("if (f.isFocused()) return f.charTyped(ch, mod);");
        assertTrue(nameChar >= 0 && charHook > nameChar && nodeChar > charHook, "字符钩子在图名框之后、节点字段之前");
        // 宿主只在显示布局模式下交出接管对象；其余宿主默认 null，零行为变更。
        // The host hands over the takeover only in display-layout mode; other hosts default to null.
        assertTrue(editor.contains("default CanvasInput canvasInput() { return null; }"), "接管默认关闭");
        assertTrue(screen.contains("return displayEditor.active() ? displayCanvas : null;"), "显示器只在显示模式下接管");
        assertTrue(screen.contains("public boolean canStartPerfTest() { return !displayEditor.active(); }"), "显示模式下禁用性能测试");
        String sidebar = read(SIDEBAR);
        assertTrue(sidebar.contains("if (ed.host.canStartPerfTest() && inRect(perfActionRect("), "性能测试点击仍受宿主限制");
        assertTrue(sidebar.contains("panel == null ? ed.host.canStartPerfTest() : panel.getBoolean(\"canRun\")"),
            "绘制性能测试按钮时，旁观端沿用操作者的可用状态");
        assertTrue(sidebar.contains("t.putBoolean(\"canRun\", ed.host.canStartPerfTest());"),
            "操作者采集性能面板时保留宿主限制");
    }

    @Test
    @DisplayName("显示模式走图编辑器的守卫链，图层面板住进工具页 / display mode rides the editor's guard chain and the layer list lives in the tool page")
    void displayModeRidesTheGuardChain() throws Exception {
        String screen = read(SCREEN);
        String editor = read(BASE + "client/editor/MonitorDisplayEditor.java");
        String canvas = read(BASE + "client/editor/MonitorDisplayCanvas.java");
        String layers = read(BASE + "client/editor/MonitorLayerPanel.java");
        assertTrue(screen.contains("return editor.mouseClicked(mx, my, btn);"), "点击先过图编辑器（侧栏列在前）");
        assertTrue(screen.contains("return editor.mouseDragged(mx, my, btn, dx, dy) || displayEditor.handleMouseDragged(mx, my);"), "拖动先过图编辑器");
        assertFalse(screen.contains("boolean screenMouseDragged("), "旧的拖动兜底接缝已退役");
        for (String gone : new String[]{"handleKeyPressed(", "handleCharTyped(", "handleKeyReleased("}) {
            assertFalse(screen.contains(gone), "显示器不再覆写键盘入口（改由守卫链里的接管处理）：" + gone);
        }
        assertTrue(editor.contains("host.editor().sidebar.render(g, mx, my);"), "显示模式画完整侧栏");
        assertTrue(editor.contains("host.editor().sidebar.mouseScrolled(mx, my, sy);"), "滚轮只喂侧栏");
        assertTrue(editor.contains("DisplayLayoutGeometry.area("), "画布矩形走让位几何的纯函数");
        assertTrue(editor.contains("host.editor().sidebar.close();"), "退出显示模式收起工具页");
        assertFalse(canvas.contains("layers()"), "画布点击路径不再碰图层面板");
        assertTrue(layers.contains("void render(GuiGraphics g, double mx, double my, int x, int y, int width, int height)"), "图层面板按给定矩形绘制");
        for (String gone : new String[]{"host.screenWidth()", "GraphEditor.TOP_BAR_H", "renderLayerPanel("}) {
            assertFalse(layers.contains(gone), "图层面板不再自己贴屏幕右缘定位：" + gone);
        }
    }

    @Test
    @DisplayName("显示布局模式下点图标条任何面板（书签/节点库/文件/性能监视器/终端/设置）都先退出模式 / any rail panel (bookmarks, node library, files, performance monitor, terminal, settings) leaves display-layout mode first")
    void railPanelsLeaveDisplayModeFirst() throws Exception {
        String sidebar = read(SIDEBAR);
        int click = sidebar.indexOf("private boolean clickRailItem(RailItem k) {");
        int sw = sidebar.indexOf("switch (k)", click);
        assertTrue(click >= 0 && sw > click, "图标条点击入口还在");
        String guard = sidebar.substring(click, sw);
        assertTrue(guard.contains("if (displayModeActive() && retractsMode(k)) {")
            && guard.contains("retractDisplayModeForPanel();"),
            "显示布局模式下点面板：先退出显示布局模式（工具段与显示画布收回）");
        assertTrue(guard.contains("if (k == RailItem.SETTINGS) setSection(Section.GRAPH);"),
            "「设置」是整屏界面：退模式后先落回「方块」页再开");
        int list = sidebar.indexOf("private static boolean retractsMode(RailItem k) {");
        int listEnd = sidebar.indexOf("}", list);
        assertTrue(list >= 0 && listEnd > list, "退出清单方法还在");
        String body = sidebar.substring(list, listEnd);
        for (String item : new String[]{"RailItem.BOOKMARKS", "RailItem.NODES", "RailItem.FILES",
                "RailItem.MONITOR", "RailItem.TERMINAL", "RailItem.SETTINGS"}) {
            assertTrue(body.contains(item), "退出清单缺 " + item);
        }
        for (String keep : new String[]{"RailItem.GRAPH", "RailItem.SNAP", "RailItem.TBAR", "RailItem.EXPAND"}) {
            assertFalse(body.contains(keep), "不该退出模式的项：" + keep);
        }
        int bm = sidebar.indexOf("case BOOKMARKS -> {");
        int bmEnd = sidebar.indexOf("case SNAP", bm);
        assertTrue(bm >= 0 && bmEnd > bm, "图标条「书签」项的点击分支还在");
        assertFalse(sidebar.substring(bm, bmEnd).contains("displayModeActive"),
            "书签不再有自己的特例守卫：退出模式走 clickRailItem 的统一守卫，面板随后在图模式下开");
        assertTrue(sidebar.contains("collapse any open bookmark panel"), "进显示布局模式时顺手收掉书签面板");
        int retract = sidebar.indexOf("private void retractDisplayModeForPanel()");
        assertTrue(retract >= 0, "收回模式的共用方法还在");
        String retractBody = sidebar.substring(retract, sidebar.indexOf("\n    }", retract));
        assertTrue(retractBody.contains("displayTools.leaving();") && retractBody.contains("source.leaveDisplayMode();"),
            "收回模式要落定工具段并走数据缝退模式");
        String editor = read(BASE + "client/editor/MonitorDisplayEditor.java");
        assertFalse(editor.contains("viewBookmarks.render(g, mx, my);"), "显示模式的整帧不画书签面板（模式已退，面板在图模式下开）");
        assertFalse(editor.contains("viewBookmarks.handleScroll"), "显示模式的滚轮不喂书签面板");
        assertTrue(read(EDITOR).contains("viewBookmarks.render(g, mx, my);"), "图模式仍由 renderBg 绘制书签面板");
    }

    @Test
    @DisplayName("被替代的旧界面保持退役：顶栏、内联 S/R、居中弹窗、「显示」按钮 / the replaced chrome stays retired: top bar, inline S/R, centred popup, the Display button")
    void retiredChromeStaysRetired() throws Exception {
        assertFalse(Files.exists(Path.of(BASE + "client/editor/MonitorSettingsPanel.java")), "居中设置弹窗的类已删除");
        String canvas = read(BASE + "client/editor/MonitorDisplayCanvas.java");
        for (String gone : new String[]{"TOP_BAR_H", "back_graph", "display_mode", "editingS", "openSettings(", "backX"}) {
            assertFalse(canvas.contains(gone), "显示画布不再自绘顶栏：" + gone);
        }
        String editor = read(BASE + "client/editor/MonitorDisplayEditor.java");
        for (String gone : new String[]{"MonitorSettingsPanel", "editingS", "setActive(", "renderSettingsOverlay", "handleSettingsClick"}) {
            assertFalse(editor.contains(gone), "显示编辑器不再持有旧面板与内联编辑：" + gone);
        }
        String screen = read(SCREEN);
        for (String gone : new String[]{"renderDisplayToggleButton", "renderSettingsOverlay", "handleSettingsClick",
                "settingsOpen()", "setActive("}) {
            assertFalse(screen.contains(gone), "宿主屏不再画「显示」按钮与设置浮层：" + gone);
        }
        String constants = read(BASE + "client/GeometryConstants.java");
        assertFalse(constants.contains("MONITOR_SETTINGS_PANEL_W"), "居中弹窗的宽度常量已退役");
        assertFalse(constants.contains("LAYER_PANEL_W"), "贴边图层浮层的宽度常量已退役");
    }

    @Test
    @DisplayName("退役界面的语言键两份都不剩 / the retired UI's lang keys are gone from both files")
    void retiredLangKeysAreGone() throws Exception {
        for (String suffix : new String[]{"display", "display_mode", "settings", "save_close", "hud_mode_cb",
                "block_screen", "hud"}) {
            String key = MONITOR_PREFIX + suffix;
            assertFalse(monitorKeys(read(LANG + "zh_cn.json")).contains(key), "zh_cn 仍留有 " + key);
            assertFalse(monitorKeys(read(LANG + "en_us.json")).contains(key), "en_us 仍留有 " + key);
        }
    }

    private static Set<String> monitorKeys(String json) {
        Set<String> out = new TreeSet<>();
        for (String key : JsonParser.parseString(json).getAsJsonObject().keySet()) {
            if (key.startsWith(MONITOR_PREFIX)) out.add(key);
        }
        return out;
    }

    private static String lines(Set<String> keys) { return String.join("\n", keys); }
}
