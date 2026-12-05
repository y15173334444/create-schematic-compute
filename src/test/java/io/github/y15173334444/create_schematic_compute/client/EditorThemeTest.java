package io.github.y15173334444.create_schematic_compute.client;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 编辑器主题（调色板单一真相源）的契约：实例态、运行时改色即时生效（P2-23 的核心回归锚）、
 * 系统角色随种子派生而不存储、快照隔离、配置往返与旧文件迁移。
 * The editor-theme (palette single-source-of-truth) contract: instance state, runtime recolour
 * taking effect immediately (the core P2-23 regression anchor), system roles derived from — and
 * never stored apart from — the seeds, snapshot isolation, the config round-trip and the
 * legacy-file migration.
 */
class EditorThemeTest {

    @BeforeEach
    @AfterEach
    void resetToFactoryState() {
        // 用例前后回到出厂状态：类初始化可能已从真实配置文件加载用户配色，测试必须与仓库/机器状态解耦。
        // Reset to the factory state around each test: class init may already have loaded a user
        // palette from the real config file, so tests must not depend on it.
        EditorTheme.get().setColors(EditorTheme.DEFAULT_COLORS.clone());
    }

    @Test
    @DisplayName("出厂色板锚点与旧 NodeRenderer 出厂值逐槽一致 / factory palette anchors match the original factory values")
    void defaultsMatchTheOriginalPalette() {
        assertEquals(44, EditorTheme.NUM_COLORS);
        assertEquals(EditorTheme.PALETTE_SIZE, EditorTheme.COLOR_KEYS.length);
        assertEquals(EditorTheme.PALETTE_SIZE, EditorTheme.DEFAULT_COLORS.length);
        assertEquals(4, EditorTheme.NUM_SEEDS);
        assertEquals(6, SystemTheme.PRESETS.length);
        // 槽位锚点（取自原 NodeRenderer DEFAULT_COLORS）/ slot anchors (from the original NodeRenderer table)
        EditorTheme t = EditorTheme.get();
        assertEquals(0xFF1F1E1A, t.bg());
        assertEquals(0xFFD4A017, t.inputPin());
        assertEquals(0xFF3FB8A8, t.wireAudio());
        assertEquals(0xFF5ED0BC, t.pinAudio());
        assertEquals(0xFF888888, t.menuText());
        assertEquals(0xFF8B7533, t.sysBorder());
        assertEquals(0xFF2A2822, t.panelBg());
        assertEquals(0xFF4A3F28, t.panelHeader());
        assertEquals(0xFF5A4D3A, t.panelBorder());
        assertEquals(0xFF1A1814, t.insetBg());
        assertEquals(0xFFFFAA00, t.accent());
        assertEquals(0xFFFF4444, t.error());
        assertEquals(0xFF3A3428, t.hover());
        // 空态域两色（v1.3.0 频段空声明）/ the empty-state pair (the v1.3.0 empty band declaration)
        assertEquals(0xFF808080, t.pinEmpty());
        assertEquals(0xFF5A5A5A, t.pinEmptyBorder());
        // 新增的框架角色：出厂值 = 被收编前的写死值 / the new chrome roles: factory values = the literals they replace
        assertEquals(0xFF1F1E1A, t.windowBg());
        assertEquals(0xF01A1814, t.tooltipBg());
        assertEquals(0xFFFFFFFF, t.textBright());
        assertEquals(0xFFDDDDDD, t.text());
        assertEquals(0xFFCCCCCC, t.textMuted());
        assertEquals(0xFFCCCCCC, t.iconIdle());
        assertEquals(0xFFAA905B, t.scrollThumb());
        assertEquals(0xFFE6C47C, t.hoverOutline());
        assertEquals(0xFFFFC35F, t.accentBright());
        assertEquals(0xFFFFCC66, t.iconLit());
        assertEquals(0xFF5A8A3A, t.success());
        assertEquals(0xFFFFB4A9, t.warning());
        assertEquals(0xFF777777, t.textDisabled());
        // 种子出厂值 / the factory seeds
        assertEquals(0xFF2A2822, t.seed(SystemTheme.BASE));
        assertEquals(0xFF8B7533, t.seed(SystemTheme.PRIMARY));
        assertEquals(0xFF3A3428, t.seed(SystemTheme.SECONDARY));
        assertEquals(0xFFFFAA00, t.seed(SystemTheme.ACCENT));
    }

    @Test
    @DisplayName("运行时换色后新取值立即生效（P2-23 核心）/ a runtime recolour is visible to the very next fetch (P2-23 core)")
    void runtimeRecolorTakesEffectImmediately() {
        int[] custom = EditorTheme.DEFAULT_COLORS.clone();
        custom[EditorTheme.SEED_BASE + SystemTheme.BASE] = 0xFF112233;
        custom[EditorTheme.SEED_BASE + SystemTheme.ACCENT] = 0xFF445566;
        EditorTheme.get().setColors(custom);
        // 下一次取值就是新色——不存在任何 static final 捕获 / the next fetch already sees the
        // new colours — no static-final capture anywhere
        assertEquals(0xFF112233, EditorTheme.get().panelBg());
        assertEquals(0xFF445566, EditorTheme.get().accent());
        assertEquals(0xFF112233, EditorTheme.get().seed(SystemTheme.BASE));
    }

    @Test
    @DisplayName("系统角色不存储：传入数组里手改的系统槽被派生值覆盖 / system roles are not stored — hand-edited system slots in the array are overwritten by the derivation")
    void staleSystemSlotsAreReDerived() {
        int[] custom = EditorTheme.DEFAULT_COLORS.clone();
        custom[EditorTheme.C_PANEL_BG] = 0xFFABCDEF;
        custom[EditorTheme.C_PANEL_HEADER] = 0xFFABCDEF;
        custom[EditorTheme.C_TEXT] = 0xFFABCDEF;
        EditorTheme.get().setColors(custom);
        assertEquals(0xFF2A2822, EditorTheme.get().panelBg());
        assertEquals(0xFF4A3F28, EditorTheme.get().panelHeader());
        assertEquals(0xFFDDDDDD, EditorTheme.get().text());
    }

    @Test
    @DisplayName("快照是副本——改快照不影响主题 / the snapshot is a copy — mutating it leaves the theme untouched")
    void snapshotIsACopy() {
        int[] snap = EditorTheme.get().snapshot();
        snap[EditorTheme.SEED_BASE + SystemTheme.ACCENT] = 0xFFDEAD00;
        assertEquals(0xFFFFAA00, EditorTheme.get().accent());
        assertEquals(0xFFFFAA00, EditorTheme.get().seed(SystemTheme.ACCENT));
    }

    @Test
    @DisplayName("setColors 忽略短数组（只有色槽、没有种子的数组同样忽略）/ setColors ignores short arrays (a slots-only array without seeds too)")
    void setColorsIgnoresShortArrays() {
        int before = EditorTheme.get().panelBg();
        EditorTheme.get().setColors(new int[3]);
        EditorTheme.get().setColors(new int[EditorTheme.NUM_COLORS]);
        EditorTheme.get().setColors(null);
        assertEquals(before, EditorTheme.get().panelBg());
    }

    @Test
    @DisplayName("withAlpha 保留 RGB、替换 alpha / withAlpha keeps RGB, replaces alpha")
    void withAlphaKeepsRgbReplacesAlpha() {
        assertEquals(0x33FFAA00, EditorTheme.withAlpha(0xFFFFAA00, 0x33));
        assertEquals(0x33FFAA00, EditorTheme.withAlpha(0x00FFAA00, 0x33));
        // alpha 超出 8 位被掩到 0xFF（旧口径）/ an alpha wider than 8 bits masks to 0xFF (old contract)
        assertEquals(0xFF345678, EditorTheme.withAlpha(0x12345678, 0x1FF));
    }

    @Test
    @DisplayName("配置保存/加载往返恢复种子与节点色 / the config save/load round-trip restores seeds and node colours")
    void configRoundTrip(@TempDir Path tmp) throws Exception {
        int[] custom = EditorTheme.DEFAULT_COLORS.clone();
        custom[EditorTheme.SEED_BASE + SystemTheme.ACCENT] = 0xFF00BEEF; // 强调色种子 / the accent seed
        custom[EditorTheme.C_BG] = 0xFF010203;                           // 节点色槽（背景）/ a node slot
        EditorTheme.get().setColors(custom);
        Path file = tmp.resolve("client.properties");
        EditorTheme.saveColorConfig(file);
        assertTrue(Files.exists(file));
        String text = Files.readString(file);
        assertTrue(text.contains("color.format=2"));
        assertTrue(text.contains("theme.accent=FF00BEEF"));
        assertTrue(text.contains("color.bg=FF010203"));
        // 换走再加载：种子与节点色完整恢复，系统角色重新派生 / switch away, then load: seeds and node
        // colours return intact and the system roles re-derive
        EditorTheme.get().setColors(EditorTheme.DEFAULT_COLORS.clone());
        EditorTheme.loadColorConfig(file);
        assertEquals(0xFF00BEEF, EditorTheme.get().seed(SystemTheme.ACCENT));
        assertEquals(0xFF00BEEF, EditorTheme.get().accent());
        assertEquals(0xFF010203, EditorTheme.get().bg());
        assertEquals(0xFF1F1E1A, EditorTheme.get().windowBg()); // 未改的种子取出厂值 / untouched seeds stay factory
    }

    @Test
    @DisplayName("无标记的旧文件加载时换算成种子、下次保存才改写 / a marker-less legacy file is mapped to seeds at load and rewritten only on save")
    void legacyFileIsMigratedAtLoadAndRewrittenOnSave(@TempDir Path tmp) throws Exception {
        Path file = tmp.resolve("legacy.properties");
        write(file, Map.of(
            "color.bg", "FF0A0B0C",          // 节点色槽 / a node slot
            "color.panel_bg", "FF101820",    // → 底色种子 / becomes the base seed
            "color.sys_border", "FF4477AA",  // → 主色 / primary
            "color.hover", "FF223344",       // → 次色 / secondary
            "color.accent", "FFEECC88",      // → 强调色 / accent
            "color.menu_text", "FF909090",   // 没有对应种子的界面键：换算后不再保留 / an interface key with no seed of its own
            "grid_snap", "true"));
        String original = Files.readString(file);
        EditorTheme.loadColorConfig(file);
        // 四个恒等角色原样回到玩家选的色 / the four identity roles come back as the player's own colours
        assertEquals(0xFF101820, EditorTheme.get().panelBg());
        assertEquals(0xFF4477AA, EditorTheme.get().sysBorder());
        assertEquals(0xFF223344, EditorTheme.get().hover());
        assertEquals(0xFFEECC88, EditorTheme.get().accent());
        assertEquals(0xFF0A0B0C, EditorTheme.get().bg());
        // 迁移只在内存里：文件此时原样不动 / the migration is in memory only — the file is untouched so far
        assertEquals(original, Files.readString(file));
        // 保存：写标记 + 种子 + 节点键，删旧界面键，其余属性保留 / save: marker + seeds + node keys,
        // legacy interface keys dropped, every other property kept
        EditorTheme.saveColorConfig(file);
        Properties props = read(file);
        assertEquals("2", props.getProperty("color.format"));
        assertEquals("FF101820", props.getProperty("theme.base"));
        assertEquals("FF4477AA", props.getProperty("theme.primary"));
        assertEquals("FF223344", props.getProperty("theme.secondary"));
        assertEquals("FFEECC88", props.getProperty("theme.accent"));
        assertEquals("FF0A0B0C", props.getProperty("color.bg"));
        assertEquals("true", props.getProperty("grid_snap"));
        for (String key : new String[]{"color.panel_bg", "color.sys_border", "color.hover", "color.accent", "color.menu_text"})
            assertNull(props.getProperty(key), key);
        // 改写后的文件再加载：结果相同（幂等）/ reloading the rewritten file gives the same theme
        EditorTheme.get().setColors(EditorTheme.DEFAULT_COLORS.clone());
        EditorTheme.loadColorConfig(file);
        assertEquals(0xFF101820, EditorTheme.get().panelBg());
        assertEquals(0xFF0A0B0C, EditorTheme.get().bg());
    }

    @Test
    @DisplayName("只改过部分界面键的旧文件：没对应的种子取出厂值 / a legacy file that changed only some interface keys leaves the other seeds at factory")
    void partiallyCustomizedLegacyFile(@TempDir Path tmp) throws Exception {
        Path file = tmp.resolve("partial.properties");
        write(file, Map.of("color.sys_border", "FF4477AA", "color.cat_text", "FF123456"));
        EditorTheme.loadColorConfig(file);
        assertEquals(0xFF4477AA, EditorTheme.get().seed(SystemTheme.PRIMARY));
        assertEquals(SystemTheme.DEFAULT_SEEDS[SystemTheme.BASE], EditorTheme.get().seed(SystemTheme.BASE));
        assertEquals(SystemTheme.DEFAULT_SEEDS[SystemTheme.SECONDARY], EditorTheme.get().seed(SystemTheme.SECONDARY));
        assertEquals(SystemTheme.DEFAULT_SEEDS[SystemTheme.ACCENT], EditorTheme.get().seed(SystemTheme.ACCENT));
    }

    @Test
    @DisplayName("只有节点键的旧文件：种子全是出厂值 / a legacy file holding only node keys yields the factory seeds")
    void nodeOnlyLegacyFileKeepsFactorySeeds(@TempDir Path tmp) throws Exception {
        Path file = tmp.resolve("node-only.properties");
        write(file, Map.of("color.bg", "FF0A0B0C"));
        EditorTheme.loadColorConfig(file);
        assertArrayEquals(SystemTheme.DEFAULT_SEEDS, SystemTheme.seedsOf(EditorTheme.get().snapshot()));
        assertEquals(0xFF0A0B0C, EditorTheme.get().bg());
    }

    @Test
    @DisplayName("有标记的文件读种子；残留的旧界面键被忽略 / a marked file reads seeds; stray legacy interface keys are ignored")
    void markedFileReadsSeeds(@TempDir Path tmp) throws Exception {
        Path file = tmp.resolve("marked.properties");
        write(file, Map.of(
            "color.format", "2",
            "theme.base", "FF334455",
            "theme.primary", "FF667788",
            "color.node", "FF0D0E0F",
            "color.accent", "FF121314")); // 残留的旧键 / a stray legacy key
        EditorTheme.loadColorConfig(file);
        assertEquals(0xFF334455, EditorTheme.get().panelBg());
        assertEquals(0xFF667788, EditorTheme.get().sysBorder());
        assertEquals(0xFF0D0E0F, EditorTheme.get().node());
        // 缺的种子取出厂值；残留键不参与 / missing seeds fall back to factory; the stray key plays no part
        assertEquals(SystemTheme.DEFAULT_SEEDS[SystemTheme.ACCENT], EditorTheme.get().seed(SystemTheme.ACCENT));
        assertEquals(SystemTheme.DEFAULT_SEEDS[SystemTheme.SECONDARY], EditorTheme.get().seed(SystemTheme.SECONDARY));
    }

    @Test
    @DisplayName("无法解析的颜色值被忽略 / unparsable colour values are ignored")
    void badValuesFallBackToFactory(@TempDir Path tmp) throws Exception {
        Path file = tmp.resolve("bad.properties");
        write(file, Map.of("color.format", "2", "theme.base", "not-a-color", "color.bg", "1"));
        EditorTheme.loadColorConfig(file);
        assertEquals(SystemTheme.DEFAULT_SEEDS[SystemTheme.BASE], EditorTheme.get().seed(SystemTheme.BASE));
        assertEquals(0xFF1F1E1A, EditorTheme.get().bg());
    }

    @Test
    @DisplayName("加载不存在的配置 = 保持现状 / loading a missing config keeps the current palette")
    void loadMissingConfigKeepsCurrent(@TempDir Path tmp) {
        int[] custom = EditorTheme.DEFAULT_COLORS.clone();
        custom[EditorTheme.SEED_BASE + SystemTheme.BASE] = 0xFF101820;
        EditorTheme.get().setColors(custom);
        EditorTheme.loadColorConfig(tmp.resolve("nope.properties"));
        assertEquals(0xFF101820, EditorTheme.get().panelBg());
    }

    private static void write(Path file, Map<String, String> entries) throws Exception {
        Properties props = new Properties();
        props.putAll(entries);
        try (var os = Files.newOutputStream(file)) { props.store(os, "test"); }
    }

    private static Properties read(Path file) throws Exception {
        Properties props = new Properties();
        try (var is = Files.newInputStream(file)) { props.load(is); }
        return props;
    }
}
