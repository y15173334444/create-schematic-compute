package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.ArGraphScreen;
import io.github.y15173334444.create_schematic_compute.client.ClientSetup;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 本机性能设置的持久化与剔除条件。使用临时文件，不写入玩家的配置。
 * Local performance settings and culling eligibility. Tests only write temporary files.
 */
class EditorPerfSettingsTest {

    @TempDir
    Path dir;

    @AfterEach
    void restoreDefaults() {
        EditorPerfSettings.load(dir.resolve("absent.properties"));
    }

    @Test
    @DisplayName("缺键回落默认值 / missing keys fall back to the defaults")
    void missingKeysFallBackToDefaults() {
        Path p = dir.resolve("absent.properties");
        EditorPerfSettings.load(p);
        assertTrue(EditorPerfSettings.textLod());
        assertFalse(EditorPerfSettings.cullWorld());
        assertFalse(EditorPerfSettings.cullFp());
        assertTrue(EditorPerfSettings.customPainters());
        assertTrue(EditorPerfSettings.hideArCrosshair());
        assertEquals(4, EditorPerfSettings.arPanelContentLimit());
    }

    @Test
    @DisplayName("save→load 往返保真 / save→load round-trips faithfully")
    void roundTripPreservesSwitchesAndLimit() throws Exception {
        Path p = dir.resolve("perf.properties");
        EditorPerfSettings.load(p); // 先对齐默认态 / align to defaults first
        // 直接写包可见字段（绕开落真实路径的 setter）。 / write the package-visible fields
        // directly (bypassing the setters, which persist to the real config path).
        EditorPerfSettings.textLod = false;
        EditorPerfSettings.cullWorld = true;
        EditorPerfSettings.cullFp = true;
        EditorPerfSettings.customPainters = false;
        EditorPerfSettings.hideArCrosshair = false;
        EditorPerfSettings.setArPanelContentLimit(9, p);
        assertEquals(9, EditorPerfSettings.arPanelContentLimit());
        EditorPerfSettings.load(dir.resolve("absent.properties"));
        EditorPerfSettings.load(p); // 重读（模拟重启）/ re-read (simulates a restart)
        assertFalse(EditorPerfSettings.textLod());
        assertTrue(EditorPerfSettings.cullWorld());
        assertTrue(EditorPerfSettings.cullFp());
        assertFalse(EditorPerfSettings.customPainters());
        assertFalse(EditorPerfSettings.hideArCrosshair());
        assertEquals(9, EditorPerfSettings.arPanelContentLimit());
        assertTrue(Files.exists(p));
    }

    @Test
    @DisplayName("读取-合并-写回保留既有键 / read-merge-write preserves existing keys")
    void existingKeysSurviveTheMerge() throws Exception {
        Path p = dir.resolve("mixed.properties");
        Files.writeString(p, "grid_snap=false\neditorKeys.format=2\n");
        EditorPerfSettings.load(p);
        EditorPerfSettings.cullWorld = true; // 直接改字段 / mutate the field directly
        EditorPerfSettings.setArPanelContentLimit(17, p);
        var props = new java.util.Properties();
        try (var is = Files.newInputStream(p)) { props.load(is); }
        assertEquals("false", props.getProperty("grid_snap"));
        assertEquals("2", props.getProperty("editorKeys.format"));
        assertEquals("true", props.getProperty("perf.cull_world"));
        assertEquals("true", props.getProperty("perf.hide_ar_crosshair"));
        assertEquals("16", props.getProperty("perf.ar_panel_content_limit"));
        EditorPerfSettings.setArPanelContentLimit(0, p);
        EditorPerfSettings.load(p);
        assertEquals(1, EditorPerfSettings.arPanelContentLimit());
    }

    @Test
    void limitClampsAndMalformedValuesFallBackWithoutResettingOtherKeys() throws Exception {
        Path p = dir.resolve("manual.properties");
        var cases = java.util.Map.of("-5", 1, "99", 16, " 6 ", 6, "0.5", 4, "", 4, "invalid", 4);
        for (var c : cases.entrySet()) {
            Files.writeString(p, "perf.cull_world=true\nperf.ar_panel_content_limit=" + c.getKey() + "\n");
            EditorPerfSettings.load(p);
            assertEquals(c.getValue().intValue(), EditorPerfSettings.arPanelContentLimit(), c.getKey());
            assertTrue(EditorPerfSettings.cullWorld());
        }
        EditorPerfSettings.setArPanelContentLimit(3, p);
        Files.writeString(p, "perf.text_lod=false\n");
        EditorPerfSettings.load(p);
        assertEquals(4, EditorPerfSettings.arPanelContentLimit());
        assertFalse(EditorPerfSettings.textLod());
    }

    @Test
    void arEditingKeepsWorldAndHudWhileRegularEditorAndSettingsStillAllowCulling() {
        assertFalse(EditorPerfSettings.canCull(ArGraphScreen.class));
        assertTrue(EditorPerfSettings.canCull(HostGraphScreen.class));
        assertTrue(EditorPerfSettings.canCull(EditorSettingsScreen.class));
        assertFalse(EditorPerfSettings.canCull(Screen.class));
    }

    @Test
    void onlyTheArOperatorLosesTheVanillaCrosshairAndLeavingRestoresIt() throws Exception {
        // 只需当前屏幕类型，跳过实体和游戏窗口初始化。 / Only the screen type matters. Skip entity and window setup.
        var previous = Minecraft.getInstance();
        var instance = Minecraft.class.getDeclaredField("instance");
        instance.setAccessible(true);
        try {
            EditPanelUploadRoundTripTest.bootstrapHeadlessGui();
            var mc = Minecraft.getInstance();
            var field = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
            field.setAccessible(true);
            var unsafe = (sun.misc.Unsafe) field.get(null);
            EditorPerfSettings.load(dir.resolve("absent.properties"));
            assertFalse(canceled(VanillaGuiLayers.CROSSHAIR), "watching a panel");
            mc.screen = (ArGraphScreen) unsafe.allocateInstance(ArGraphScreen.class);
            assertTrue(canceled(VanillaGuiLayers.CROSSHAIR));
            assertFalse(canceled(VanillaGuiLayers.HOTBAR));
            assertFalse(canceled(VanillaGuiLayers.PLAYER_HEALTH));
            EditorPerfSettings.hideArCrosshair = false;
            assertFalse(canceled(VanillaGuiLayers.CROSSHAIR));
            EditorPerfSettings.hideArCrosshair = true;
            mc.screen = (HostGraphScreen) unsafe.allocateInstance(HostGraphScreen.class);
            assertFalse(canceled(VanillaGuiLayers.CROSSHAIR), "ordinary editor");
            mc.screen = null;
            assertFalse(canceled(VanillaGuiLayers.CROSSHAIR), "exit or dismiss");
        } finally {
            instance.set(null, previous);
        }
    }

    private static boolean canceled(ResourceLocation layer) {
        var event = new RenderGuiLayerEvent.Pre(null, null, layer, (gui, delta) -> {});
        ClientSetup.onRenderGuiLayerPre(event);
        return event.isCanceled();
    }

    @Test
    void stepperIgnoresTheNumberAndClippedPartsOfBothButtons() {
        var buttons = new EditorSettingsPerfTab.Stepper(40, 20, 25, 35);
        assertEquals(0, buttons.hit(40, 24.99));
        assertEquals(-1, buttons.hit(40, 25));
        assertEquals(0, buttons.hit((40 + buttons.plusX()) / 2, 30));
        assertEquals(1, buttons.hit(buttons.plusX(), 34.99));
        assertEquals(0, buttons.hit(buttons.plusX(), 35));
        assertEquals(0, buttons.hit(buttons.plusX() - 1, 30));
    }
}
