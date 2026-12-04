package io.github.y15173334444.create_schematic_compute.client;

import java.util.Arrays;

/**
 * 系统界面主题：四个种子色 → 全部系统角色（面板、边框、文字、高亮……）的派生规则，外加预设与
 * 旧配置换算。纯计算，不引用 Minecraft，headless/JUnit 可直接测。
 * The system-UI theme: the derivation from four seed colours to every system role (panels,
 * borders, text, highlights…), plus the presets and the legacy-config mapping. Pure
 * computation — no Minecraft types, directly unit-testable headless.
 *
 * <p>节点配色不走这里：仍是逐槽存放、逐槽编辑。设计与拍板见 docs/settings-panel-polish-plan.md §三。
 * Node colours do not pass through here — they stay stored and edited per slot. Design and
 * rulings: docs/settings-panel-polish-plan.md §3.</p>
 *
 * <p><b>派生怎么校准</b>：每个角色声明「跟哪个种子 + 出厂值」。偏移量 = 出厂值 − 默认种子（HSL 空间），
 * 运行时没有手写常数，所以默认种子恰好复现出厂色板。三类规则：
 * <b>How the derivation is calibrated</b>: every role declares its seed and its factory value;
 * the offsets are factory value − default seed in HSL, so there are no hand-written constants at
 * runtime and the default seeds reproduce the factory palette exactly. Three rules:</p>
 * <ul>
 *   <li><b>平移 SHIFT</b>：色相 / 饱和度 / 明度 = 种子的对应分量 + 偏移。面板、边框、高亮填充。
 *       偏移全零的角色与种子恒等，原样回写种子、不经 HSL 往返。</li>
 *   <li><b>靠拢 TOWARD</b>：明度从种子的明度向主题另一极按固定比例靠近（深色主题向上、浅色主题向下）。
 *       提亮类的描边与高亮文字。</li>
 *   <li><b>文字 TEXT</b>：同靠拢，但饱和度取出厂值（中性灰）。深底出浅字、浅底出深字，层级不变。</li>
 * </ul>
 * <p>SHIFT adds the offsets to the seed's hue / saturation / lightness (panels, borders, highlight
 * fills); a role whose offsets are all zero is identity with its seed and copies it through
 * verbatim, skipping the HSL round trip. TOWARD moves lightness from the seed's value toward the
 * theme's opposite pole by a fixed fraction (up on dark themes, down on light ones — bright
 * outlines and highlight text). TEXT is TOWARD with the factory saturation (neutral greys), giving
 * light text on dark bases and dark text on light ones with the hierarchy intact.</p>
 */
public final class SystemTheme {

    /** 种子数 / seed count. */
    public static final int NUM_SEEDS = 4;
    public static final int BASE = 0, PRIMARY = 1, SECONDARY = 2, ACCENT = 3;

    /** 种子名：配置键后缀（前缀 {@code theme.}）与设置页 i18n 后缀。
     *  Seed names: config-key suffix (prefix {@code theme.}) and settings-page i18n suffix. */
    public static final String[] SEED_KEYS = {"base", "primary", "secondary", "accent"};

    /** 种子出厂值 = 出厂色板里面板底 / 系统边框 / 悬停 / 强调色四槽（这四个角色与种子恒等）。
     *  Factory seeds = the factory palette's panel-bg / sys-border / hover / accent slots (those
     *  four roles are identity with their seeds). */
    public static final int[] DEFAULT_SEEDS = {0xFF2A2822, 0xFF8B7533, 0xFF3A3428, 0xFFFFAA00};

    /**
     * 一套预设：id（lang 键后缀）+ 四个种子。
     * A preset: id (lang-key suffix) + four seeds.
     *
     * @param id lang 键后缀 / lang-key suffix
     * @param seeds 四个种子，顺序同 {@link #SEED_KEYS} / the four seeds, in {@link #SEED_KEYS} order
     */
    public record Preset(String id, int[] seeds) {
        @Override public int[] seeds() { return seeds.clone(); }
    }

    /** 内置预设，只管系统界面；第一套是出厂默认。 / Built-in presets (system UI only); the first is the factory default. */
    public static final Preset[] PRESETS = {
        new Preset("brass", new int[]{0xFF2A2822, 0xFF8B7533, 0xFF3A3428, 0xFFFFAA00}),
        new Preset("deep_sea", new int[]{0xFF141C2A, 0xFF5C8AC0, 0xFF1E2E4A, 0xFFFFCC44}),
        new Preset("graphite", new int[]{0xFF232327, 0xFF80808A, 0xFF303036, 0xFFFFDD00}),
        new Preset("emerald", new int[]{0xFF12201A, 0xFF3F9B6E, 0xFF1E3A2C, 0xFFFFC53F}),
        new Preset("sakura", new int[]{0xFF221A1E, 0xFFB06A85, 0xFF3A2A32, 0xFFFF9BB8}),
        new Preset("moonlight", new int[]{0xFFE8E4DA, 0xFF8A7A55, 0xFFCFC6B4, 0xFFB45309}),
    };

    private enum Rule { SHIFT, TOWARD, TEXT, FIXED }

    /**
     * 系统角色：色槽下标、所跟的种子、规则、出厂值。出厂值必须等于 {@link EditorTheme#DEFAULT_COLORS}
     * 同下标的值（测试钉住）。
     * A system role: slot index, the seed it follows, its rule and factory value. The factory value
     * must equal {@link EditorTheme#DEFAULT_COLORS} at the same index (pinned by a test).
     */
    private record Role(int slot, int seed, Rule rule, int def) {}

    private static final Role[] ROLES = {
        new Role(EditorTheme.C_WINDOW_BG, BASE, Rule.SHIFT, 0xFF1F1E1A),
        new Role(EditorTheme.C_PANEL_BG, BASE, Rule.SHIFT, 0xFF2A2822),
        new Role(EditorTheme.C_INSET_BG, BASE, Rule.SHIFT, 0xFF1A1814),
        new Role(EditorTheme.C_TOOLTIP_BG, BASE, Rule.SHIFT, 0xF01A1814),
        new Role(EditorTheme.C_TEXT_BRIGHT, BASE, Rule.TEXT, 0xFFFFFFFF),
        new Role(EditorTheme.C_TEXT, BASE, Rule.TEXT, 0xFFDDDDDD),
        new Role(EditorTheme.C_TEXT_MUTED, BASE, Rule.TEXT, 0xFFCCCCCC),
        new Role(EditorTheme.C_MENU_TEXT, BASE, Rule.TEXT, 0xFF888888),
        new Role(EditorTheme.C_ICON_IDLE, BASE, Rule.TEXT, 0xFFCCCCCC),
        new Role(EditorTheme.C_PANEL_HEADER, PRIMARY, Rule.SHIFT, 0xFF4A3F28),
        new Role(EditorTheme.C_PANEL_BORDER, PRIMARY, Rule.SHIFT, 0xFF5A4D3A),
        new Role(EditorTheme.C_SYS_BORDER, PRIMARY, Rule.SHIFT, 0xFF8B7533),
        new Role(EditorTheme.C_SCROLL_THUMB, PRIMARY, Rule.SHIFT, 0xFFAA905B),
        new Role(EditorTheme.C_HOVER, SECONDARY, Rule.SHIFT, 0xFF3A3428),
        new Role(EditorTheme.C_HOVER_OUTLINE, SECONDARY, Rule.TOWARD, 0xFFE6C47C),
        new Role(EditorTheme.C_ACCENT, ACCENT, Rule.SHIFT, 0xFFFFAA00),
        new Role(EditorTheme.C_ACCENT_BRIGHT, ACCENT, Rule.TOWARD, 0xFFFFC35F),
        new Role(EditorTheme.C_ICON_LIT, ACCENT, Rule.TOWARD, 0xFFFFCC66),
        new Role(EditorTheme.C_MENU_HOVER, ACCENT, Rule.TOWARD, 0xFFFFDD77),
        new Role(EditorTheme.C_CAT_TEXT, ACCENT, Rule.SHIFT, 0xFFFFAA00),
        new Role(EditorTheme.C_ERROR, -1, Rule.FIXED, 0xFFFF4444),
        new Role(EditorTheme.C_SUCCESS, -1, Rule.FIXED, 0xFF5A8A3A),
        new Role(EditorTheme.C_WARNING, -1, Rule.FIXED, 0xFFFFB4A9),
        new Role(EditorTheme.C_TEXT_DISABLED, BASE, Rule.TEXT, 0xFF777777),
    };

    /** 与 ROLES 同序：该角色是否与种子恒等（偏移全零）。 / Parallel to ROLES: identity with its seed (all offsets zero). */
    private static final boolean[] IDENTITY = new boolean[ROLES.length];

    /**
     * 校准表，与 ROLES 同序：{色相偏移, 饱和度项, 明度项}。SHIFT 的两项都是偏移；TOWARD 的饱和度项是偏移、
     * 明度项是靠拢比例；TEXT 的饱和度项是出厂饱和度、明度项是靠拢比例。
     * Calibration, parallel to ROLES: {hue offset, saturation term, lightness term}. SHIFT: both
     * terms are offsets. TOWARD: saturation term is an offset, lightness term the approach ratio.
     * TEXT: saturation term is the factory saturation, lightness term the approach ratio.
     */
    private static final float[][] CAL = calibrate();

    /** 饱和度低于此值的种子视为「接近灰」：派生色的饱和度按比例压低，避免灰种子长出任意味道的彩色。
     *  A seed below this saturation counts as near-grey: derived saturation is scaled down so a grey
     *  seed never grows an arbitrary-hue colour. */
    private static final float GREY_SAT = 0.08f;

    private SystemTheme() {}

    private static float[][] calibrate() {
        float[][] cal = new float[ROLES.length][];
        for (int i = 0; i < ROLES.length; i++) {
            Role r = ROLES[i];
            if (r.rule == Rule.FIXED) { cal[i] = new float[]{0f, 0f, 0f}; continue; }
            float[] d = hsl(r.def), s = hsl(DEFAULT_SEEDS[r.seed]);
            float dh = ((d[0] - s[0] + 540f) % 360f) - 180f;
            float term = r.rule == Rule.SHIFT ? d[2] - s[2] : (d[2] - s[2]) / (1f - s[2]);
            float sat = r.rule == Rule.TEXT ? d[1] : d[1] - s[1];
            cal[i] = new float[]{dh, sat, term};
            IDENTITY[i] = r.rule == Rule.SHIFT && dh == 0f && sat == 0f && term == 0f;
        }
        return cal;
    }

    /** 是否出厂种子。 / Whether these are the factory seeds. */
    public static boolean isDefault(int[] seeds) { return Arrays.equals(DEFAULT_SEEDS, seeds); }

    /** 该下标是否为（由种子派生的）系统角色。 / Whether the index is a system role (derived from the seeds). */
    public static boolean isSystemRole(int slot) {
        for (Role r : ROLES) if (r.slot == slot) return true;
        return false;
    }

    /** 状态向量里的四个种子（副本）。 / The four seeds of a state vector (a copy). */
    public static int[] seedsOf(int[] state) {
        return Arrays.copyOfRange(state, EditorTheme.SEED_BASE, EditorTheme.SEED_BASE + NUM_SEEDS);
    }

    /** 按状态向量尾部的种子派生全部系统角色并写回同一数组；节点槽与种子不动。
     *  Derive every system role from the trailing seeds of the state vector, in place; node slots
     *  and seeds are untouched. */
    public static void derive(int[] state) { derive(state, true); }

    /** 同上；{@code fastPath=false} 强制走 HSL 路径（测试连续性用）。
     *  Same; {@code fastPath=false} forces the HSL route (for the continuity test). */
    static void derive(int[] state, boolean fastPath) {
        int[] seeds = seedsOf(state);
        if (fastPath && isDefault(seeds)) {
            for (Role r : ROLES) state[r.slot] = r.def;
            return;
        }
        float[][] seed = new float[NUM_SEEDS][];
        for (int i = 0; i < NUM_SEEDS; i++) seed[i] = hsl(seeds[i]);
        // 主题极性由底色决定：浅色主题的「提亮」角色改为压暗。 / Base sets the polarity: on a light theme "bright" roles darken instead.
        float pole = seed[BASE][2] > 0.5f ? 0f : 1f;
        for (int i = 0; i < ROLES.length; i++) {
            Role r = ROLES[i];
            if (r.rule == Rule.FIXED) { state[r.slot] = r.def; continue; }
            if (IDENTITY[i]) { state[r.slot] = (r.def & 0xFF000000) | (seeds[r.seed] & 0x00FFFFFF); continue; }
            float[] c = CAL[i], s = seed[r.seed];
            float sat = r.rule == Rule.TEXT ? c[1] : clamp01(s[1] + c[1]) * Math.min(1f, s[1] / GREY_SAT);
            float lum = r.rule == Rule.SHIFT ? clamp01(s[2] + c[2]) : clamp01(s[2] + c[2] * (pole - s[2]));
            state[r.slot] = (r.def & 0xFF000000) | rgb((s[0] + c[0] + 360f) % 360f, sat, lum);
        }
    }

    /** 旧配置换算：逐槽时代的界面色 → 种子（面板底 / 系统边框 / 悬停 / 强调色）。对出厂色板恒等。
     *  Legacy mapping: the per-slot era's interface colours → seeds (panel-bg / sys-border /
     *  hover / accent). Identity on the factory palette. */
    public static int[] seedsFromPalette(int[] legacy) {
        int[] seeds = DEFAULT_SEEDS.clone();
        seeds[BASE] = slotOr(legacy, EditorTheme.C_PANEL_BG, seeds[BASE]);
        seeds[PRIMARY] = slotOr(legacy, EditorTheme.C_SYS_BORDER, seeds[PRIMARY]);
        seeds[SECONDARY] = slotOr(legacy, EditorTheme.C_HOVER, seeds[SECONDARY]);
        seeds[ACCENT] = slotOr(legacy, EditorTheme.C_ACCENT, seeds[ACCENT]);
        return seeds;
    }

    private static int slotOr(int[] palette, int slot, int fallback) {
        return palette != null && slot < palette.length ? palette[slot] : fallback;
    }

    private static float clamp01(float v) { return v < 0f ? 0f : v > 1f ? 1f : v; }

    /** ARGB → {色相(度), 饱和度, 明度}。 / ARGB → {hue (degrees), saturation, lightness}. */
    static float[] hsl(int argb) {
        float r = ((argb >> 16) & 0xFF) / 255f, g = ((argb >> 8) & 0xFF) / 255f, b = (argb & 0xFF) / 255f;
        float max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b)), l = (max + min) / 2f;
        if (max == min) return new float[]{0f, 0f, l};
        float d = max - min;
        float s = l > 0.5f ? d / (2f - max - min) : d / (max + min);
        float h = max == r ? 60f * ((g - b) / d % 6f) : max == g ? 60f * ((b - r) / d + 2f) : 60f * ((r - g) / d + 4f);
        return new float[]{(h + 360f) % 360f, s, l};
    }

    private static int rgb(float h, float s, float l) {
        float c = (1f - Math.abs(2f * l - 1f)) * s, hp = h / 60f, x = c * (1f - Math.abs(hp % 2f - 1f));
        float r = 0f, g = 0f, b = 0f;
        if (hp < 1f) { r = c; g = x; } else if (hp < 2f) { r = x; g = c; } else if (hp < 3f) { g = c; b = x; }
        else if (hp < 4f) { g = x; b = c; } else if (hp < 5f) { r = x; b = c; } else { r = c; b = x; }
        float m = l - c / 2f;
        return (Math.round((r + m) * 255f) << 16) | (Math.round((g + m) * 255f) << 8) | Math.round((b + m) * 255f);
    }
}
