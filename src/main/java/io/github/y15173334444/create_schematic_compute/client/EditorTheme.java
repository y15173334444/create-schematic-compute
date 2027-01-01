package io.github.y15173334444.create_schematic_compute.client;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 编辑器主题 —— 调色板的单一真相源（**实例态**）/ Editor theme — the single source of truth for
 * the editor palette (**instance state**).
 *
 * <p>自 {@code blocks.NodeRenderer} 抽出（docs/file-topology-split-review-2026-10-11.md §三 P2、
 * 复审 P2-23）：活色板（volatile 数组、整体换装）、颜色配置读写（loadColorConfig / saveColorConfig）
 * 搬到这里；NodeRenderer 保留全部原静态签名做门面（门面冻结，存量引用零改动），逐个委托到
 * {@link #get()} 的活动实例。P2-23 的修法：调用方改为每次**实时取值**（{@code EditorTheme.get().panelBg()}），
 * 不再有 static final 在类加载时把颜色固化——编辑器设置里改配色后所有屏立即跟随。</p>
 * <p>Extracted from {@code blocks.NodeRenderer} (topology review §三 P2 / tech-debt P2-23): the
 * live palette (volatile array, swapped whole) and the colour-config IO (loadColorConfig /
 * saveColorConfig) live here; NodeRenderer keeps every original static signature as a frozen
 * facade (existing references untouched), delegating to the {@link #get() active instance}.
 * P2-23 fix: callers fetch live on every use ({@code EditorTheme.get().panelBg()}) — no
 * static final captures the colour at class load, so a palette change in the editor settings
 * reaches every screen immediately.</p>
 *
 * <p>归属 client 而非 blocks 的理由：消费方几乎全是客户端屏（colorpicker / Pixel 三件套 / NBS /
 * MultiLineEditBox / 各编辑器与设置页）；落在 client 才能把「colorpicker→blocks」这条唯一跨包出边
 * 归零（拓扑审查 §2.2 咬合点 2、§四 E3），而 blocks→client 方向本就存在（NodeRenderer 等已引用
 * client 类），不新增反向依赖。本类不引用任何 Minecraft 类，headless/JUnit 可直接测。</p>
 * <p>Why client and not blocks: consumers are almost all client screens; hosting the theme in
 * client is what zeroes the colorpicker→blocks edge (topology review 2.2 #2, §四 E3). The
 * blocks→client direction already exists (NodeRenderer et al. already reference client classes),
 * so no new reverse dependency is introduced. This class references no Minecraft classes and is
 * directly unit-testable headless.</p>
 *
 * <p><b>状态向量 = 色槽 + 种子</b>：{@link #snapshot()} / {@link #setColors(int[])} 往来的数组长度是
 * {@link #PALETTE_SIZE}——前 {@link #NUM_COLORS} 个是色槽（20 个节点色槽 + 24 个系统角色），尾部
 * {@link #NUM_SEEDS} 个是系统主题的四个种子。节点色槽逐槽存放、照旧读写；系统角色不存储，每次换装
 * 都由种子重新派生（{@link SystemTheme}），所以传入数组里系统槽的旧值会被覆盖。设置页的草稿因此
 * 只需操作同一个下标空间：改种子 = 改尾部下标，改节点色 = 改前段下标。</p>
 * <p><b>The state vector = slots + seeds</b>: arrays passed to {@link #snapshot()} /
 * {@link #setColors(int[])} are {@link #PALETTE_SIZE} long — the first {@link #NUM_COLORS} entries
 * are slots (20 node colours + 24 system roles), the trailing {@link #NUM_SEEDS} entries are the
 * system theme's four seeds. Node slots are stored per slot as before; system roles are not
 * stored — every swap re-derives them from the seeds ({@link SystemTheme}), so stale system values
 * in the incoming array are overwritten. The settings draft therefore works in one index space:
 * a seed is a trailing index, a node colour a leading one.</p>
 *
 * <p><b>配置</b>：节点键 {@code color.<槽>} 照旧；种子存 {@code theme.<种子>}；格式标记
 * {@code color.format=2}。无标记的旧文件在加载时把旧的界面键换算成种子
 * （{@link SystemTheme#seedsFromPalette}），下次保存才改写文件。</p>
 * <p><b>Config</b>: node keys {@code color.<slot>} as before; seeds under {@code theme.<seed>}; the
 * format marker is {@code color.format=2}. A marker-less legacy file has its old interface keys
 * mapped to seeds at load time ({@link SystemTheme#seedsFromPalette}); the file itself is only
 * rewritten on the next save.</p>
 */
public final class EditorTheme {

    /** 独立 logger：不引用 (root) 包的 @Mod 类——其静态初始化依赖 MC 注册表，
     *  而 LoggerFactory 不依赖注册表，headless/JUnit 下也能安全完成类初始化。日志名为本类 FQCN。
     *  Standalone logger: never references the @Mod class — its static init needs
     *  the Minecraft registries, while LoggerFactory does not, so class init stays safe in
     *  plain JUnit too. The log name is this class's FQCN. */
    private static final Logger LOGGER = LoggerFactory.getLogger(EditorTheme.class);

    /** 色槽总数 = 20 个节点色槽 + 24 个系统角色（11 个原有界面槽 + 13 个框架角色）。系统角色由
     *  {@link SystemTheme} 派生，节点色槽逐槽存储。 / slot count = 20 node colours + 24 system
     *  roles (the 11 original interface slots + 13 chrome roles). System roles are derived by
     *  {@link SystemTheme}; node colours are stored per slot. */
    public static final int NUM_COLORS = 44;

    /** 种子数 / seed count. */
    public static final int NUM_SEEDS = SystemTheme.NUM_SEEDS;

    /** 状态向量长度 = 色槽 + 种子 / state-vector length = slots + seeds. */
    public static final int PALETTE_SIZE = NUM_COLORS + NUM_SEEDS;

    /** 首个种子在状态向量中的下标 / index of the first seed in the state vector. */
    public static final int SEED_BASE = NUM_COLORS;

    // 槽位下标（与 COLOR_KEYS 一一对应）/ slot indexes (mirror COLOR_KEYS)
    static final int C_BG=0, C_GRID=1, C_NODE=2, C_HEADER=3, C_BORDER=4,
        C_INPUT=5, C_OUTPUT=6, C_WIRE=7, C_WIRE_AUDIO=8, C_PIN_AUDIO=9, C_PIN_AUDIO_BORDER=10, C_DRAG=11,
        C_MENU_TEXT=12, C_MENU_HOVER=13, C_NODE_TITLE=14, C_CAT_TEXT=15, C_SYS_BORDER=16,
        C_INPUT_BORDER=17, C_OUTPUT_BORDER=18, C_PANEL_BG=19, C_PANEL_HEADER=20, C_PANEL_BORDER=21,
        C_INSET_BG=22, C_ACCENT=23, C_ERROR=24, C_HOVER=25,
        C_WIRE_VEC3=26, C_PIN_VEC3=27, C_PIN_VEC3_BORDER=28,
        C_PIN_EMPTY=29, C_PIN_EMPTY_BORDER=30,
        C_WINDOW_BG=31, C_TOOLTIP_BG=32, C_TEXT_BRIGHT=33, C_TEXT=34, C_TEXT_MUTED=35, C_ICON_IDLE=36,
        C_SCROLL_THUMB=37, C_HOVER_OUTLINE=38, C_ACCENT_BRIGHT=39, C_ICON_LIT=40, C_SUCCESS=41, C_WARNING=42,
        C_TEXT_DISABLED=43;

    /** 节点色槽（逐槽存储、配置里照旧读写）/ node slots (stored per slot, read and written as before). */
    static final int[] NODE_SLOTS = {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 14, 17, 18, 26, 27, 28, 29, 30};

    /** 发布版里逐槽存过的界面键（v1.2.1–v1.2.6.2）：加载时换算成种子，保存时删除。
     *  The interface keys released versions stored per slot (v1.2.1–v1.2.6.2): mapped to seeds
     *  on load and removed on save. */
    static final int[] LEGACY_INTERFACE_SLOTS = {12, 13, 15, 16, 19, 20, 21, 22, 23, 24, 25};

    /** 语义名：色槽名（配置键后缀）+ 种子名，顺序 = 下标顺序。系统角色的名字只作语义标识，不进配置文件。
     *  Semantic names — slot names (config-key suffixes) followed by the seed names, order = index
     *  order. System-role names are identifiers only; they never enter the config file. */
    public static final String[] COLOR_KEYS = {"bg","grid","node","header","border","input","output","wire","wire_audio","pin_audio","pin_audio_border","drag","menu_text","menu_hover","node_title","cat_text","sys_border","input_border","output_border","panel_bg","panel_header","panel_border","inset_bg","accent","error","hover","wire_vec3","pin_vec3","pin_vec3_border","pin_empty","pin_empty_border",
        "window_bg","tooltip_bg","text_bright","text","text_muted","icon_idle","scroll_thumb","hover_outline","accent_bright","icon_lit","success","warning","text_disabled",
        "seed_base","seed_primary","seed_secondary","seed_accent"};

    /** 出厂状态向量：前段是出厂色板（节点色槽 + 系统角色出厂值），尾部是出厂种子。
     *  Factory state vector: the factory palette (node slots + system-role factory values) followed
     *  by the factory seeds. */
    public static final int[] DEFAULT_COLORS = {
        0xFF1F1E1A,0xFF2C2A24,0xFF3A3832,0xFF4A3F28,0xFF5A4D3A,0xFFD4A017,0xFFB87333,0xFFC5962B,0xFF3FB8A8,0xFF5ED0BC,0xFF2E7A6E,0xFFFFDD55,0xFF888888,0xFFFFDD77,0xFFFFAA00,0xFFFFAA00,0xFF8B7533,0xFF8B6914,0xFF8A4A22,0xFF2A2822,0xFF4A3F28,0xFF5A4D3A,0xFF1A1814,0xFFFFAA00,0xFFFF4444,0xFF3A3428,0xFFC85AC8,0xFFE07ADF,0xFF7A2E7A,0xFF808080,0xFF5A5A5A,
        0xFF1F1E1A,0xF01A1814,0xFFFFFFFF,0xFFDDDDDD,0xFFCCCCCC,0xFFCCCCCC,0xFFAA905B,0xFFE6C47C,0xFFFFC35F,0xFFFFCC66,0xFF5A8A3A,0xFFFFB4A9,0xFF777777,
        0xFF2A2822,0xFF8B7533,0xFF3A3428,0xFFFFAA00};

    /** 活动主题实例：类初始化即建（先出厂状态向量），随后立刻尝试从配置文件加载用户配色。
     *  The active theme instance: created at class init (factory state first), then the user
     *  palette is loaded from the config file if present. */
    private static final EditorTheme ACTIVE = new EditorTheme(DEFAULT_COLORS.clone());
    private static final ThreadLocal<EditorTheme> CURRENT = ThreadLocal.withInitial(() -> ACTIVE);

    private static final String CONFIG_DIR = "config";
    private static final String CONFIG_FILE = "create_schematic_compute-client.properties";
    private static final String COLOR_PREFIX = "color.";
    private static final String SEED_PREFIX = "theme.";
    private static final String FORMAT_KEY = "color.format";
    private static final String FORMAT = "2";

    static { loadColorConfig(); }

    /** 通常读取本机主题，只有旁观配色页的绘制调用栈使用临时主题。
     *  Use the local theme except while painting a spectator's palette preview. */
    public static EditorTheme get() { return CURRENT.get(); }

    /** 从草稿创建独立主题，不修改本机色板。 / Build a detached theme without changing the local palette. */
    public static EditorTheme preview(int[] draft) {
        var theme = new EditorTheme(draft.clone());
        SystemTheme.derive(theme.colors);
        return theme;
    }

    /** 取色器和节点预览也读取这份主题，绘制结束即恢复。
     *  Include nested pickers and node samples, then restore the previous drawing context. */
    public void drawPreview(Runnable draw) {
        var previous = CURRENT.get();
        CURRENT.set(this);
        try {
            draw.run();
        } finally {
            CURRENT.set(previous);
        }
    }

    // ── 实例态 / instance state ──

    /** 活色板：volatile 引用 + **整体换装**（从不原位改写），读侧天然一致。
     *  Live palette: volatile reference swapped **whole** (never mutated in place), so readers
     *  are trivially consistent. */
    private volatile int[] colors;

    private EditorTheme(int[] colors) {
        this.colors = colors == null || colors.length < PALETTE_SIZE ? DEFAULT_COLORS.clone() : colors;
    }

    // ══════════════ 取色（实例访问器，语义名 = COLOR_KEYS）/ colour accessors (semantic names = COLOR_KEYS) ══════════════
    // 门面映射表 / facade mapping（blocks.NodeRenderer 旧名 → 本类新名）:
    //   CG→bg  CGL→grid  CN→node  CH→header  CB→border  CPI→inputPin  CPO→outputPin
    //   CW→wire  CWA→wireAudio  CAP→pinAudio  CAPB→pinAudioBorder  CWD→drag
    //   CMN→menuText  CMH→menuHover  CNT→nodeTitle  CCT→catText  CSB→sysBorder
    //   CPIB→inputPinBorder  CPOB→outputPinBorder  PBG→panelBg  PHT→panelHeader
    //   PBR→panelBorder  PINS→insetBg  ACC→accent  ERR→error  HOV→hover

    /** 图形区背景 / graph-area background. */
    public int bg() { return colors[C_BG]; }
    /** 网格线 / grid lines. */
    public int grid() { return colors[C_GRID]; }
    /** 节点体 / node body. */
    public int node() { return colors[C_NODE]; }
    /** 节点头部 / node header. */
    public int header() { return colors[C_HEADER]; }
    /** 节点边框 / node border. */
    public int border() { return colors[C_BORDER]; }
    /** 输入引脚 / input pin fill. */
    public int inputPin() { return colors[C_INPUT]; }
    /** 输出引脚 / output pin fill. */
    public int outputPin() { return colors[C_OUTPUT]; }
    /** 普通连线 / ordinary wire. */
    public int wire() { return colors[C_WIRE]; }
    /** 音频连线 / audio wire. */
    public int wireAudio() { return colors[C_WIRE_AUDIO]; }
    /** 音频引脚 / audio pin fill. */
    public int pinAudio() { return colors[C_PIN_AUDIO]; }
    /** 音频引脚边框 / audio pin border. */
    public int pinAudioBorder() { return colors[C_PIN_AUDIO_BORDER]; }
    /** 向量连线 / vector wire. */
    public int wireVec3() { return colors[C_WIRE_VEC3]; }
    /** 向量引脚 / vector pin fill. */
    public int pinVec3() { return colors[C_PIN_VEC3]; }
    /** 向量引脚边框 / vector pin border. */
    public int pinVec3Border() { return colors[C_PIN_VEC3_BORDER]; }
    /** 空（未声明）引脚 / empty (undeclared) pin fill. */
    public int pinEmpty() { return colors[C_PIN_EMPTY]; }
    /** 空（未声明）引脚边框 / empty (undeclared) pin border. */
    public int pinEmptyBorder() { return colors[C_PIN_EMPTY_BORDER]; }
    /** 拖拽把手 / drag handle. */
    public int drag() { return colors[C_DRAG]; }
    /** 菜单文字 / menu text. */
    public int menuText() { return colors[C_MENU_TEXT]; }
    /** 菜单悬停 / menu hover. */
    public int menuHover() { return colors[C_MENU_HOVER]; }
    /** 节点标题文字 / node title text. */
    public int nodeTitle() { return colors[C_NODE_TITLE]; }
    /** 分类文字 / category text. */
    public int catText() { return colors[C_CAT_TEXT]; }
    /** 系统镶边（按钮描边等）/ system chrome (button outlines etc.). */
    public int sysBorder() { return colors[C_SYS_BORDER]; }
    /** 输入引脚边框 / input pin border. */
    public int inputPinBorder() { return colors[C_INPUT_BORDER]; }
    /** 输出引脚边框 / output pin border. */
    public int outputPinBorder() { return colors[C_OUTPUT_BORDER]; }
    /** 面板底 / panel bg. */
    public int panelBg() { return colors[C_PANEL_BG]; }
    /** 面板标题带 / panel header band. */
    public int panelHeader() { return colors[C_PANEL_HEADER]; }
    /** 面板边框 / panel border. */
    public int panelBorder() { return colors[C_PANEL_BORDER]; }
    /** 内凹井底（滚动条轨道、列表行）/ inset well (scroll tracks, list rows). */
    public int insetBg() { return colors[C_INSET_BG]; }
    /** 强调色（选中/主高亮）/ accent (selection / primary highlight). */
    public int accent() { return colors[C_ACCENT]; }
    /** 警示/错误 / error. */
    public int error() { return colors[C_ERROR]; }
    /** 悬停高亮 / hover highlight. */
    public int hover() { return colors[C_HOVER]; }

    // ── 系统角色（由种子派生）/ system roles (derived from the seeds) ──

    /** 窗口底：整屏界面的底 / window background (full-screen surfaces). */
    public int windowBg() { return colors[C_WINDOW_BG]; }
    /** 提示框底 / tooltip background. */
    public int tooltipBg() { return colors[C_TOOLTIP_BG]; }
    /** 亮文字 / bright text. */
    public int textBright() { return colors[C_TEXT_BRIGHT]; }
    /** 正文文字 / body text. */
    public int text() { return colors[C_TEXT]; }
    /** 次要文字 / muted text. */
    public int textMuted() { return colors[C_TEXT_MUTED]; }
    /** 图标常态 / idle icon. */
    public int iconIdle() { return colors[C_ICON_IDLE]; }
    /** 滚动条滑块 / scrollbar thumb. */
    public int scrollThumb() { return colors[C_SCROLL_THUMB]; }
    /** 悬停描边 / hover outline. */
    public int hoverOutline() { return colors[C_HOVER_OUTLINE]; }
    /** 亮强调：激活态描边 / bright accent (active outlines). */
    public int accentBright() { return colors[C_ACCENT_BRIGHT]; }
    /** 图标点亮 / lit icon. */
    public int iconLit() { return colors[C_ICON_LIT]; }
    /** 成功 / success. */
    public int success() { return colors[C_SUCCESS]; }
    /** 警告 / warning. */
    public int warning() { return colors[C_WARNING]; }
    /** 禁用态文字（最弱的一层）/ disabled text (the faintest tier). */
    public int textDisabled() { return colors[C_TEXT_DISABLED]; }

    /** 第 i 个系统主题种子的当前值（下标见 {@link SystemTheme#BASE} 等）。
     *  The current value of system-theme seed i (indexes: {@link SystemTheme#BASE} et al). */
    public int seed(int i) { return colors[SEED_BASE + i]; }

    // ══════════════ 主题操作 / theme operations ══════════════

    /** 当前状态向量快照（副本——改它不影响主题）/ snapshot of the live state vector (a copy;
     *  mutating it does not touch the theme). */
    public int[] snapshot() { return colors.clone(); }

    /** 用给定的状态向量换装：节点槽原样采用，系统角色按尾部种子重新派生（传入数组里系统槽的旧值被
     *  覆盖）。长度不足 {@link #PALETTE_SIZE} 的数组忽略。
     *  Swap in the given state vector: node slots are taken as-is and the system roles are re-derived
     *  from the trailing seeds (stale system values in the array are overwritten). Arrays shorter
     *  than {@link #PALETTE_SIZE} are ignored. */
    public void setColors(int[] c) {
        if (c == null || c.length < PALETTE_SIZE) return;
        int[] next = c.clone();
        SystemTheme.derive(next);
        colors = next; // 原子整体换装 / atomic whole-vector swap
    }

    /** 主题色的半透明变体：保留 RGB、替换透明度（alpha 0..255）。跨屏同源遮罩/淡入用，
     *  使叠层也随主题变色。 / Theme colour with a given alpha (RGB kept, alpha 0..255);
     *  keeps shared scrim/fade layers theme-reactive. */
    public static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | ((alpha & 0xFF) << 24);
    }

    // ══════════════ 配置读写 / config IO ══════════════

    /** 从配置文件加载（文件缺失 = 保持现状）/ load from the config file (a missing file keeps the current state). */
    public static void loadColorConfig() {
        loadColorConfig(Path.of(CONFIG_DIR, CONFIG_FILE));
    }

    /** 保存当前配色到配置文件（保留已有非颜色属性）。
     *  Save the current palette to the config file (existing non-colour properties are kept). */
    public static void saveColorConfig() {
        trySaveColorConfig();
    }

    /** 保存成功才返回 true，供配色页决定是否清除草稿状态。 / Report success so the settings draft is cleared only after a successful write. */
    public static boolean trySaveColorConfig() {
        return saveColorConfig(Path.of(CONFIG_DIR, CONFIG_FILE));
    }

    /** 同上，路径可注入（测试用；生产路径见无参重载）。有标记读种子，无标记把旧界面键换算成种子。
     *  Same, with an injectable path (for tests; the production path is the no-arg overload).
     *  A marked file yields seeds; a marker-less one has its legacy interface keys mapped to seeds. */
    static void loadColorConfig(Path path) {
        try {
            if (!Files.exists(path)) return;
            var props = new Properties();
            try (var is = Files.newInputStream(path)) { props.load(is); }
            int[] state = DEFAULT_COLORS.clone();
            for (int slot : NODE_SLOTS) readColor(props, COLOR_PREFIX + COLOR_KEYS[slot], state, slot);
            if (FORMAT.equals(props.getProperty(FORMAT_KEY))) {
                for (int s = 0; s < NUM_SEEDS; s++) readColor(props, SEED_PREFIX + SystemTheme.SEED_KEYS[s], state, SEED_BASE + s);
            } else {
                // 无标记 = 旧文件或全新安装：旧的界面键换算成种子，近似还原。
                // No marker = a legacy file or a fresh install: legacy interface keys map to seeds (best effort).
                int[] legacy = DEFAULT_COLORS.clone();
                for (int slot : LEGACY_INTERFACE_SLOTS) readColor(props, COLOR_PREFIX + COLOR_KEYS[slot], legacy, slot);
                System.arraycopy(SystemTheme.seedsFromPalette(legacy), 0, state, SEED_BASE, NUM_SEEDS);
            }
            ACTIVE.setColors(state);
        } catch (Exception e) { LOGGER.error("Failed to load color config", e); }
    }

    private static void readColor(Properties props, String key, int[] target, int index) {
        String v = props.getProperty(key);
        if (v != null && v.length() == 8) {
            try { target[index] = (int) (Long.parseLong(v, 16) & 0xFFFFFFFFL); }
            catch (NumberFormatException e) { LOGGER.debug("Bad hex color value: {}", v); }
        }
    }

    /** 同上，路径可注入（测试用）：写标记 + 种子 + 节点键，删旧界面键，其余属性原样保留。
     *  Same, with an injectable path (for tests): writes the marker + seeds + node keys, drops the
     *  legacy interface keys and keeps every other property. */
    static boolean saveColorConfig(Path path) {
        try {
            Files.createDirectories(path.getParent());
            var props = new Properties();
            if (Files.exists(path))
                try (var is = Files.newInputStream(path)) { props.load(is); }
            int[] c = ACTIVE.snapshot();
            props.setProperty(FORMAT_KEY, FORMAT);
            for (int s = 0; s < NUM_SEEDS; s++) props.setProperty(SEED_PREFIX + SystemTheme.SEED_KEYS[s], String.format("%08X", c[SEED_BASE + s]));
            for (int slot : NODE_SLOTS) props.setProperty(COLOR_PREFIX + COLOR_KEYS[slot], String.format("%08X", c[slot]));
            for (int slot : LEGACY_INTERFACE_SLOTS) props.remove(COLOR_PREFIX + COLOR_KEYS[slot]);
            try (var os = Files.newOutputStream(path)) { props.store(os, "Create: Schematic Compute Theme"); }
            return true;
        } catch (Exception e) {
            LOGGER.error("Failed to save color config", e);
            return false;
        }
    }
}
