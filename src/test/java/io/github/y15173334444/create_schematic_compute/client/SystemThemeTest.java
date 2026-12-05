package io.github.y15173334444.create_schematic_compute.client;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 系统主题派生的契约（docs/settings-panel-polish-plan.md §3.2 与 §六）：出厂种子逐槽复现出厂色板、
 * HSL 路径与出厂值连续、恒等角色原样回写种子、文字层级与可读性、语义色固定、灰种子不出彩、
 * 派生不碰节点槽。
 * The system-theme derivation contract (docs/settings-panel-polish-plan.md §3.2 and §6): factory
 * seeds reproduce the factory palette slot by slot, the HSL route stays continuous with it,
 * identity roles echo their seeds, text keeps its hierarchy and legibility, semantic colours are
 * fixed, grey seeds grow no colour, and derivation never touches node slots.
 */
class SystemThemeTest {

    private static final int[] CUSTOM = {0xFF102030, 0xFF3366CC, 0xFF203040, 0xFFEE8833};

    /** 以出厂状态向量为底，换上给定种子并派生。 / A factory state vector with the given seeds, derived. */
    private static int[] derived(boolean fastPath, int... seeds) {
        int[] state = EditorTheme.DEFAULT_COLORS.clone();
        System.arraycopy(seeds, 0, state, EditorTheme.SEED_BASE, seeds.length);
        SystemTheme.derive(state, fastPath);
        return state;
    }

    private static int[] preset(String id) {
        for (var p : SystemTheme.PRESETS) if (p.id().equals(id)) return p.seeds();
        throw new AssertionError("no preset " + id);
    }

    @Test
    @DisplayName("出厂种子复现出厂色板：快路径逐字节相等，HSL 路径每通道偏差 ≤ 2 / factory seeds reproduce the factory palette on both routes")
    void factorySeedsReproduceTheFactoryPalette() {
        int[] fast = derived(true, SystemTheme.DEFAULT_SEEDS), slow = derived(false, SystemTheme.DEFAULT_SEEDS);
        for (int slot = 0; slot < EditorTheme.NUM_COLORS; slot++) {
            if (!SystemTheme.isSystemRole(slot)) continue;
            assertEquals(EditorTheme.DEFAULT_COLORS[slot], fast[slot], "fast slot " + slot);
            assertClose(EditorTheme.DEFAULT_COLORS[slot], slow[slot], "slow slot " + slot);
        }
    }

    @Test
    @DisplayName("恒等角色原样回写种子 / identity roles echo their seeds verbatim")
    void identityRolesEchoTheirSeeds() {
        int[] s = derived(false, CUSTOM);
        assertEquals(CUSTOM[SystemTheme.BASE], s[EditorTheme.C_PANEL_BG]);
        assertEquals(CUSTOM[SystemTheme.PRIMARY], s[EditorTheme.C_SYS_BORDER]);
        assertEquals(CUSTOM[SystemTheme.SECONDARY], s[EditorTheme.C_HOVER]);
        assertEquals(CUSTOM[SystemTheme.ACCENT], s[EditorTheme.C_ACCENT]);
    }

    @Test
    @DisplayName("文字层级在深浅两种底下都保持（对比度 亮 > 正文 > 次要 > 菜单 > 禁用）/ the five text tiers keep their hierarchy on dark and light bases")
    void textHierarchyHoldsOnBothPolarities() {
        for (int[] seeds : new int[][]{SystemTheme.DEFAULT_SEEDS, preset("moonlight")}) {
            int[] s = derived(false, seeds);
            int bg = s[EditorTheme.C_PANEL_BG];
            double bright = contrast(s[EditorTheme.C_TEXT_BRIGHT], bg), body = contrast(s[EditorTheme.C_TEXT], bg),
                muted = contrast(s[EditorTheme.C_TEXT_MUTED], bg), menu = contrast(s[EditorTheme.C_MENU_TEXT], bg),
                disabled = contrast(s[EditorTheme.C_TEXT_DISABLED], bg);
            String ctx = "base " + Integer.toHexString(seeds[0]) + ": " + bright + " / " + body + " / " + muted + " / " + menu + " / " + disabled;
            assertTrue(bright >= 7.0, ctx);
            // 亮 > 正文 > 次要 > 菜单 > 禁用 / bright > body > muted > menu > disabled
            assertTrue(bright > body && body > muted && muted > menu && menu > disabled, ctx);
        }
    }

    @Test
    @DisplayName("每套预设的正文文字对面板底可读（对比度 ≥ 4.5）/ body text stays readable in every preset")
    void presetsKeepBodyTextReadable() {
        for (var p : SystemTheme.PRESETS) {
            int[] s = derived(false, p.seeds());
            double c = contrast(s[EditorTheme.C_TEXT], s[EditorTheme.C_PANEL_BG]);
            assertTrue(c >= 4.5, p.id() + " contrast " + c);
        }
    }

    @Test
    @DisplayName("第一套预设就是出厂默认，共六套 / the first preset is the factory default; six in total")
    void firstPresetIsTheFactoryDefault() {
        assertEquals(6, SystemTheme.PRESETS.length);
        assertEquals("brass", SystemTheme.PRESETS[0].id());
        assertArrayEquals(SystemTheme.DEFAULT_SEEDS, SystemTheme.PRESETS[0].seeds());
    }

    @Test
    @DisplayName("浅色主题下提亮角色改为压暗，但仍与面板底拉开 / bright roles darken on a light theme and still stand off the panel")
    void brightRolesDarkenOnLightThemes() {
        int[] dark = derived(false, SystemTheme.DEFAULT_SEEDS), light = derived(false, preset("moonlight"));
        float darkL = SystemTheme.hsl(dark[EditorTheme.C_HOVER_OUTLINE])[2];
        float lightL = SystemTheme.hsl(light[EditorTheme.C_HOVER_OUTLINE])[2];
        assertTrue(lightL < darkL - 0.2f, darkL + " vs " + lightL);
        assertTrue(contrast(light[EditorTheme.C_HOVER_OUTLINE], light[EditorTheme.C_PANEL_BG]) >= 1.3);
    }

    @Test
    @DisplayName("语义色是固定槽，不随种子变 / semantic colours are fixed slots")
    void semanticColoursNeverMove() {
        int[] s = derived(false, CUSTOM);
        assertEquals(0xFFFF4444, s[EditorTheme.C_ERROR]);
        assertEquals(0xFF5A8A3A, s[EditorTheme.C_SUCCESS]);
        assertEquals(0xFFFFB4A9, s[EditorTheme.C_WARNING]);
    }

    @Test
    @DisplayName("接近灰的种子不长出任意味道的彩色 / near-grey seeds never grow arbitrary-hue colour")
    void nearGreySeedsStayNeutral() {
        int[] s = derived(false, 0xFF202020, 0xFF808080, 0xFF303030, 0xFF909090);
        assertNeutral(s[EditorTheme.C_HOVER_OUTLINE]);
        assertNeutral(s[EditorTheme.C_ACCENT_BRIGHT]);
        assertNeutral(s[EditorTheme.C_PANEL_BORDER]);
        assertNeutral(s[EditorTheme.C_SCROLL_THUMB]);
    }

    @Test
    @DisplayName("派生只写系统角色：节点槽与种子不动 / derivation writes system roles only — node slots and seeds untouched")
    void nodeSlotsAndSeedsAreUntouched() {
        int[] state = EditorTheme.DEFAULT_COLORS.clone();
        state[EditorTheme.C_BG] = 0xFF010203;
        state[EditorTheme.C_NODE_TITLE] = 0xFF040506;
        System.arraycopy(CUSTOM, 0, state, EditorTheme.SEED_BASE, SystemTheme.NUM_SEEDS);
        int[] before = state.clone();
        SystemTheme.derive(state);
        for (int slot : EditorTheme.NODE_SLOTS) assertEquals(before[slot], state[slot], "slot " + slot);
        assertArrayEquals(CUSTOM, SystemTheme.seedsOf(state));
        assertEquals(before.length, state.length);
    }

    @Test
    @DisplayName("旧界面色换算：对出厂色板恒等，对自定义逐槽取四个对应槽 / the legacy mapping is identity on the factory palette and reads the four mapped slots")
    void legacyMapping() {
        assertArrayEquals(SystemTheme.DEFAULT_SEEDS, SystemTheme.seedsFromPalette(EditorTheme.DEFAULT_COLORS));
        int[] legacy = EditorTheme.DEFAULT_COLORS.clone();
        legacy[EditorTheme.C_PANEL_BG] = 0xFF101820;
        legacy[EditorTheme.C_SYS_BORDER] = 0xFF4477AA;
        legacy[EditorTheme.C_HOVER] = 0xFF223344;
        legacy[EditorTheme.C_ACCENT] = 0xFFEECC88;
        assertArrayEquals(new int[]{0xFF101820, 0xFF4477AA, 0xFF223344, 0xFFEECC88}, SystemTheme.seedsFromPalette(legacy));
        // 16 槽时代（v1.2.1）的短表：四个对应槽都还不存在，取出厂种子 / a v1.2.1-era 16-slot table:
        // none of the four mapped slots exist yet, so the factory seeds come back
        assertArrayEquals(SystemTheme.DEFAULT_SEEDS, SystemTheme.seedsFromPalette(new int[16]));
        // 26 槽时代（v1.2.6.2）的表：四个对应槽都在，取出厂值 / a v1.2.6.2-era 26-slot table already
        // holds all four slots
        assertArrayEquals(SystemTheme.DEFAULT_SEEDS,
            SystemTheme.seedsFromPalette(java.util.Arrays.copyOf(EditorTheme.DEFAULT_COLORS, 26)));
        // 换算出的种子经派生恰好回到这四个槽的值 / the mapped seeds derive back to exactly those four slots
        int[] s = derived(false, SystemTheme.seedsFromPalette(legacy));
        assertEquals(0xFF101820, s[EditorTheme.C_PANEL_BG]);
        assertEquals(0xFF4477AA, s[EditorTheme.C_SYS_BORDER]);
        assertEquals(0xFF223344, s[EditorTheme.C_HOVER]);
        assertEquals(0xFFEECC88, s[EditorTheme.C_ACCENT]);
    }

    private static void assertClose(int expected, int actual, String message) {
        for (int shift = 0; shift <= 16; shift += 8) {
            int d = Math.abs(((expected >> shift) & 0xFF) - ((actual >> shift) & 0xFF));
            assertTrue(d <= 2, message + ": channel diff " + d + " (" + Integer.toHexString(expected) + " vs " + Integer.toHexString(actual) + ")");
        }
    }

    private static void assertNeutral(int argb) {
        int r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF;
        assertTrue(Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b)) <= 2, Integer.toHexString(argb));
    }

    /** WCAG 对比度。 / WCAG contrast ratio. */
    private static double contrast(int a, int b) {
        double la = luminance(a), lb = luminance(b);
        return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
    }

    private static double luminance(int argb) {
        double r = channel((argb >> 16) & 0xFF), g = channel((argb >> 8) & 0xFF), b = channel(argb & 0xFF);
        return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    }

    private static double channel(int v) {
        double c = v / 255.0;
        return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }
}
