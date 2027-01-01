package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.ArGraphScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/**
 * 性能页的本机设置。图编辑器使用文字 LOD 和自定义画笔开关，普通编辑器还可剔除世界或
 * 第一人称显示。AR 操作可单独隐藏准星，面板内容上限在世界中持续生效。保存时合并客户端配置中的其他键。
 * Local performance settings. Graph editors share text LOD and custom painters. Regular
 * editors may also hide the world or first-person view. AR editing has its own crosshair toggle.
 * The AR content limit applies in the world. Saving preserves other keys in the client properties file.
 */
public final class EditorPerfSettings {
    private EditorPerfSettings() {}

    private static final org.slf4j.Logger LOGGER =
        org.slf4j.LoggerFactory.getLogger(EditorPerfSettings.class);

    public static final int MIN_AR_PANEL_CONTENT = 1;
    public static final int MAX_AR_PANEL_CONTENT = 16;
    public static final int DEFAULT_AR_PANEL_CONTENT = 4;
    private static final String AR_CONTENT_KEY = "perf.ar_panel_content_limit";
    private static final String HIDE_AR_CROSSHAIR_KEY = "perf.hide_ar_crosshair";

    static boolean textLod = true;
    static boolean cullWorld = false;
    static boolean cullFp = false;
    static boolean customPainters = true;
    static boolean hideArCrosshair = true;
    private static int arPanelContentLimit;

    static {
        load(defaultPath());
    }

    // ── 读取面 / read face ──

    public static boolean textLod() { return textLod; }
    public static boolean cullWorld() { return cullWorld; }
    public static boolean cullFp() { return cullFp; }
    /** 自定义节点的体部带画笔总开关（默认开；关 = 第三方绘制零调用）。/ the master switch for
     *  custom-node body-band painters (default on; off = zero third-party drawing). */
    public static boolean customPainters() { return customPainters; }
    /** 操作 AR 面板时隐藏原版准星。 / Hide the vanilla crosshair while operating an AR panel. */
    public static boolean hideArCrosshair() { return hideArCrosshair; }
    /** 同时绘制图内容的 AR 面板数上限。 / Maximum AR panels showing graph content at once. */
    public static int arPanelContentLimit() { return arPanelContentLimit; }

    // ── 生效门（mixin 调用）/ the active gates (called from the mixins) ──

    /** AR 编辑依赖世界深度和 HUD 绘制，两者都必须保留。
     *  AR editing needs both world depth and the HUD render pass. */
    public static boolean editorUiOpen() {
        var s = Minecraft.getInstance().screen;
        return s != null && canCull(s.getClass());
    }

    static boolean canCull(Class<? extends Screen> screen) {
        return EditorSettingsScreen.class.isAssignableFrom(screen)
            || (AbstractGraphScreen.class.isAssignableFrom(screen) && !ArGraphScreen.class.isAssignableFrom(screen));
    }

    public static boolean cullWorldActive() { return cullWorld && editorUiOpen(); }
    public static boolean cullFpActive() { return cullFp && editorUiOpen(); }

    // ── 写入面（设置页调用，落盘即生效）/ the write face (settings tab; saves land instantly) ──

    public static void setTextLod(boolean v) { textLod = v; save(defaultPath()); }
    public static void setCullWorld(boolean v) { cullWorld = v; save(defaultPath()); }
    public static void setCullFp(boolean v) { cullFp = v; save(defaultPath()); }
    public static void setCustomPainters(boolean v) { customPainters = v; save(defaultPath()); }
    public static void setHideArCrosshair(boolean v) { hideArCrosshair = v; save(defaultPath()); }
    public static void setArPanelContentLimit(int value) { setArPanelContentLimit(value, defaultPath()); }

    static void setArPanelContentLimit(int value, java.nio.file.Path path) {
        int limit = clampLimit(value);
        if (limit == arPanelContentLimit) return;
        arPanelContentLimit = limit;
        save(path);
    }

    private static int clampLimit(int value) {
        return Math.clamp(value, MIN_AR_PANEL_CONTENT, MAX_AR_PANEL_CONTENT);
    }

    private static int parseLimit(String raw) {
        if (raw == null) return DEFAULT_AR_PANEL_CONTENT;
        try { return clampLimit(Integer.parseInt(raw.trim())); }
        catch (NumberFormatException ignored) { return DEFAULT_AR_PANEL_CONTENT; }
    }

    // ── 持久化（grid_snap 同款读取-合并-写回）/ persistence (the grid_snap read-merge-write pattern) ──

    private static java.nio.file.Path defaultPath() {
        return java.nio.file.Path.of("config", "create_schematic_compute-client.properties");
    }

    static void load(java.nio.file.Path path) {
        // 先落默认再读文件：文件缺失/损坏时状态确定性地等于默认值（无前态残留）。
        // Defaults land first, then the file reads: a missing/corrupt file deterministically
        // yields the defaults with no residue from prior state.
        textLod = true; cullWorld = false; cullFp = false; customPainters = true;
        hideArCrosshair = true;
        arPanelContentLimit = DEFAULT_AR_PANEL_CONTENT;
        try {
            if (!java.nio.file.Files.exists(path)) return;
            var props = new java.util.Properties();
            try (var is = java.nio.file.Files.newInputStream(path)) { props.load(is); }
            textLod = Boolean.parseBoolean(props.getProperty("perf.text_lod", "true"));
            cullWorld = Boolean.parseBoolean(props.getProperty("perf.cull_world", "false"));
            cullFp = Boolean.parseBoolean(props.getProperty("perf.cull_fp", "false"));
            customPainters = Boolean.parseBoolean(props.getProperty("perf.custom_painters", "true"));
            hideArCrosshair = Boolean.parseBoolean(props.getProperty(HIDE_AR_CROSSHAIR_KEY, "true"));
            arPanelContentLimit = parseLimit(props.getProperty(AR_CONTENT_KEY));
        } catch (Exception e) {
            LOGGER.error("Failed to load editor perf settings", e);
        }
    }

    static void save(java.nio.file.Path path) {
        try {
            var props = new java.util.Properties();
            if (java.nio.file.Files.exists(path))
                try (var is = java.nio.file.Files.newInputStream(path)) { props.load(is); }
            props.setProperty("perf.text_lod", String.valueOf(textLod));
            props.setProperty("perf.cull_world", String.valueOf(cullWorld));
            props.setProperty("perf.cull_fp", String.valueOf(cullFp));
            props.setProperty("perf.custom_painters", String.valueOf(customPainters));
            props.setProperty(HIDE_AR_CROSSHAIR_KEY, String.valueOf(hideArCrosshair));
            props.setProperty(AR_CONTENT_KEY, String.valueOf(arPanelContentLimit));
            try (var os = java.nio.file.Files.newOutputStream(path)) { props.store(os, null); }
        } catch (Exception e) {
            LOGGER.error("Failed to save editor perf settings", e);
        }
    }
}
