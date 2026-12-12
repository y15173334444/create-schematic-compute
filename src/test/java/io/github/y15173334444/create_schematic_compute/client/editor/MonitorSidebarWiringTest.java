package io.github.y15173334444.create_schematic_compute.client.editor;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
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
        Set<String> zh = monitorKeys(read(LANG + "zh_cn.json"));
        Set<String> en = monitorKeys(read(LANG + "en_us.json"));
        assertEquals(lines(en), lines(zh), "zh_cn 与 en_us 的 monitor 键集合必须一致");
        for (String suffix : new String[]{"settings_title", "settings_apply", "hud_mode", "preview", "orbit_hint",
                "group_size", "group_pos", "group_rot", "vis_scale",
                "scr_w", "scr_l", "scr_x", "scr_y", "scr_z", "scr_roll", "scr_pitch", "scr_yaw"}) {
            assertTrue(zh.contains(MONITOR_PREFIX + suffix), "缺语言键 monitor." + suffix);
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
