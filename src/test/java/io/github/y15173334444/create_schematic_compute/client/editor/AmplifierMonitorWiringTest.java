package io.github.y15173334444.create_schematic_compute.client.editor;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 功放电脑「监听音频」页的接线锚（设计见 docs/amplifier-monitor-sidebar-plan.md）：能力默认
 * 关闭、功放屏幕打开并给出数据缝与设置包；侧栏「方块」页有入口行、页有 Esc 出口、打开时
 * 「方块」图标常亮；画布上的旧按钮/浮层不得回潮；语言键成对。候选排序与监听解析的纯函数锚
 * 按主代码包镜像放在 graph 包的 MusicMonitorTargetsTest。
 * <p>Wiring anchors for the amplifier computer's Monitor Audio page (design in
 * docs/amplifier-monitor-sidebar-plan.md): the capability is off by default, the amplifier
 * screen opts in with its data seam and settings packet, the Block page carries the entry
 * row, the page has its Esc exit and lights the Block icon while open, the old canvas
 * button/panel stay retired, and the lang keys pair up. The pure-function anchors for
 * candidate ordering and target resolution mirror the main package in the graph package's
 * MusicMonitorTargetsTest.</p>
 */
class AmplifierMonitorWiringTest {

    private static final String BASE = "src/main/java/io/github/y15173334444/create_schematic_compute/";
    private static final String SIDEBAR = BASE + "client/editor/GraphSidebar.java";
    private static final String EDITOR = BASE + "client/editor/GraphEditor.java";
    private static final String SCREEN = BASE + "blocks/AmplifierComputerScreen.java";
    private static final String LANG = "src/main/resources/assets/create_schematic_compute/lang/";

    private static String read(String path) throws Exception {
        return Files.readString(Path.of(path));
    }

    @Test
    @DisplayName("能力默认关闭，功放屏幕打开并给出数据缝与设置包 / the capability is off by default; the amplifier screen opts in with the seam and packet")
    void capabilityIsOptIn() throws Exception {
        String editor = read(EDITOR);
        assertTrue(editor.contains("default boolean supportsAmplifierMonitor() { return false; }"), "能力默认 false");
        assertTrue(editor.contains("default AmplifierMonitorSource amplifierMonitorSource() { return null; }"), "数据缝默认 null");
        String screen = read(SCREEN);
        assertTrue(screen.contains("public boolean supportsAmplifierMonitor() { return true; }"), "功放屏幕打开能力");
        assertTrue(screen.contains("public AmplifierMonitorSource amplifierMonitorSource() { return amplifierSource; }"), "功放屏幕给出数据缝");
        assertTrue(screen.contains("new AmplifierSettingsPacket(be.getBlockPos(), nodeId)"), "点选经设置包提交");
    }

    @Test
    @DisplayName("侧栏挂着监听音频页：方块页入口行、板块、Esc 出口 / the sidebar carries the page: Block entry row, section, Esc exit")
    void sidebarCarriesThePage() throws Exception {
        String sidebar = read(SIDEBAR);
        assertTrue(sidebar.contains("BLOCK_PANEL, AMPLIFIER_MONITOR, MONITOR_SETTINGS"), "板块枚举里有 AMPLIFIER_MONITOR");
        assertTrue(sidebar.contains("supportsAmplifierMonitor()) {\n            drawBlockRow(")
            || sidebar.contains("if (ed.host.supportsAmplifierMonitor()) {"), "「方块」页按能力画入口行");
        assertTrue(sidebar.contains("setSection(Section.AMPLIFIER_MONITOR);"), "入口行打开页");
        assertTrue(sidebar.contains("private void renderAmplifierMonitorPanel("), "页框与标题由侧栏绘制");
        assertTrue(sidebar.contains("new AmplifierMonitorPanel(source)"), "页对象按数据缝建");
        assertTrue(sidebar.contains("if (open == Section.AMPLIFIER_MONITOR) {\n            if (key == 256) backToBlockSection();"),
            "Esc 回「方块」页");
        assertTrue(sidebar.contains("if (ed.host.supportsAmplifierMonitor()) return 1;"), "机制入口行数按宿主给");
        // 监听音频页住在「方块」图标之下：打开时该图标常亮，同雷达两页与显示器设置页。
        // The page lives under the Block icon: opening it lights that icon, like the radar
        // pages and the monitor's Screen Settings page.
        int lit = sidebar.indexOf("case GRAPH -> open == Section.GRAPH || open == Section.RADAR_VISUAL");
        int litEnd = sidebar.indexOf("case BOOKMARKS", lit);
        assertTrue(lit >= 0 && litEnd > lit && sidebar.substring(lit, litEnd).contains("Section.AMPLIFIER_MONITOR"),
            "监听音频页打开时「方块」图标常亮");
    }

    @Test
    @DisplayName("画布上的旧按钮与浮层保持退役 / the old canvas button and panel stay retired")
    void canvasChromeStaysRetired() throws Exception {
        String screen = read(SCREEN);
        for (String gone : new String[]{"showMonitor", "renderMonitorPanel", "handleMonitorClicks",
                "monitorPanelRect", "toolbarRowY", "monitorScroll", "renderGraphCanvas"}) {
            assertFalse(screen.contains(gone), "旧浮层符号不得回潮：" + gone);
        }
        assertTrue(screen.contains("openNbsEditor"), "双击进 NBS 编辑器的路径保留");
        assertTrue(screen.contains("isPerfTestRunning()"), "性能测试门保留");
    }

    @Test
    @DisplayName("监听音频的语言键在两种语言里成对出现 / the Monitor Audio lang keys pair up")
    void langKeysPairUp() throws Exception {
        for (String file : new String[]{"zh_cn.json", "en_us.json"}) {
            var json = JsonParser.parseString(read(LANG + file)).getAsJsonObject();
            for (String key : new String[]{"gui.create_schematic_compute.amplifier.monitor_title",
                    "gui.create_schematic_compute.amplifier.monitor_auto",
                    "gui.create_schematic_compute.amplifier.monitor_untitled"}) {
                assertTrue(json.has(key), file + " 缺语言键 " + key);
            }
        }
    }
}
