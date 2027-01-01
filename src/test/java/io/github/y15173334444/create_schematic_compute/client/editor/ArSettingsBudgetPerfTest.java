package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.BudgetClientState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

import static org.junit.jupiter.api.Assertions.*;

/** AR 设置旁观只读回显。 / AR settings snapshots are display-only. */
class ArSettingsBudgetPerfTest {
    @BeforeAll
    static void bootstrap() throws Exception {
        EditPanelUploadRoundTripTest.bootstrapHeadlessGui();
    }

    private static final class Host implements EditorSettingsHost {
        int height = 480;
        @Override public int w() { return 800; }
        @Override public int h() { return height; }
        @Override public Font font() { return Minecraft.getInstance().font; }
        @Override public boolean expanded() { return false; }
        @Override public void setExpanded(boolean v) {}
        @Override public int slide() { return 0; }
        @Override public void collapseExpanded() {}
        @Override public int cy() { return 32; }
    }

    @Test
    void budgetMirrorsTheOperatorWithoutGrantingPermissionOrRepeatingInput() throws Exception {
        var host = new Host();
        var editor = new EditorSettingsBudgetTab(host);
        var viewer = new EditorSettingsBudgetTab(host);
        double local = BudgetClientState.serverMs();
        boolean allowed = BudgetClientState.canAdjust();
        try {
            BudgetClientState.onSync(3.5, true);
            editor.renderBudgetTab(ArSettingsGraphics.create(), -1, -1, 16, 32, 720, 0);
            var field = EditorSettingsBudgetTab.class.getDeclaredField("valueBox");
            field.setAccessible(true);
            var box = (EditBox) field.get(editor);
            box.setValue("7,2");
            box.setFocused(true);
            var captured = editor.capturePanel();
            assertEquals("7,2", captured.getCompound("field").getString("text"));
            captured.putInt("step", 1);
            BudgetClientState.onSync(2, false);
            viewer.applyPanel(captured);
            var draws = ArSettingsGraphics.create();
            viewer.renderBudgetTab(draws, -1, -1, 16, 32, 720, 0);
            assertTrue(draws.labels.contains("3.5"));
            assertTrue(draws.labels.contains("7,2"));
            assertFalse(viewer.boxKeyPressed(GLFW.GLFW_KEY_ENTER, 0, 0));
            assertFalse(viewer.boxCharTyped('8', 0));
            viewer.release();
            assertEquals(captured, viewer.capturePanel());
            assertEquals(2, BudgetClientState.serverMs());
            assertFalse(BudgetClientState.canAdjust());

            // 撤权立即清除草稿。旁观者有权限也不能恢复操作者已隐藏的控件。
            // Revoke the draft immediately, even if the spectator locally has permission.
            var restricted = editor.capturePanel();
            assertFalse(restricted.contains("field"));
            assertFalse(restricted.contains("pending"));
            BudgetClientState.onSync(6, true);
            viewer.applyPanel(restricted);
            var next = ArSettingsGraphics.create();
            viewer.renderBudgetTab(next, -1, -1, 16, 32, 720, 0);
            assertTrue(next.labels.contains("2.0"));
            assertFalse(next.labels.contains("7,2"));
            assertNull(field.get(viewer));
            assertFalse(viewer.boxKeyPressed(GLFW.GLFW_KEY_ENTER, 0, 0));

            host.height = 60;
            editor.renderBudgetTab(ArSettingsGraphics.create(), -1, -1, 16, 32, 720, 0);
            assertFalse(editor.capturePanel().contains("field"), "off-screen text stays private");
            assertFalse(editor.capturePanel().contains("pending"), "no visible readout or slider");
        } finally {
            BudgetClientState.onSync(local, allowed);
        }
    }

    @Test
    void malformedBudgetCannotEscapeTheFieldOrSliderBounds() throws Exception {
        var viewer = new EditorSettingsBudgetTab(new Host());
        var tag = new CompoundTag();
        tag.putDouble("server", Double.NaN);
        assertThrows(IllegalArgumentException.class, () -> viewer.applyPanel(tag));
        tag.putDouble("server", 4);
        tag.putInt("scroll", Integer.MIN_VALUE);
        tag.putBoolean("adjustable", true);
        var field = new CompoundTag();
        field.putString("text", "123456789");
        field.putInt("caret", Integer.MAX_VALUE);
        field.putInt("anchor", Integer.MAX_VALUE);
        tag.put("field", field);
        viewer.applyPanel(tag);
        viewer.renderBudgetTab(ArSettingsGraphics.create(), -1, -1, 16, 32, 720, 0);
        var safe = viewer.capturePanel();
        assertEquals(0, safe.getInt("scroll"));
        assertEquals("123456", safe.getCompound("field").getString("text"));
        assertEquals(6, safe.getCompound("field").getInt("caret"));
    }

    @Test
    void perfUsesTheOperatorsSwitchesAndLimitWithoutChangingLocalSettings() throws Exception {
        var host = new Host();
        var local = new EditorSettingsPerfTab(host);
        var viewer = new EditorSettingsPerfTab(host);
        var before = local.capturePanel();
        var remote = before.copy();
        for (String key : before.getAllKeys())
            if (key.startsWith("perf.")) remote.putBoolean(key, !before.getBoolean(key));
        remote.putInt("limit", before.getInt("limit") == 13 ? 12 : 13);
        viewer.applyPanel(remote);
        var draws = ArSettingsGraphics.create();
        viewer.renderPerfTab(draws, -1, -1, 16, 32, 720, 472);
        assertTrue(draws.labels.contains(Integer.toString(remote.getInt("limit"))));
        long enabled = remote.getAllKeys().stream().filter(k -> k.startsWith("perf.") && remote.getBoolean(k)).count();
        String on = I18n.get("gui.create_schematic_compute.perf.on");
        assertEquals(enabled, draws.labels.stream().filter(on::equals).count());
        remote.putInt("scroll", 24);
        viewer.applyPanel(remote);
        viewer.renderPerfTab(draws, -1, -1, 16, 32, 720, 184);
        viewer.scroll(60, -1);
        viewer.handleClick(40, 60);
        assertEquals(remote, viewer.capturePanel());
        assertEquals(before, local.capturePanel());
        remote.putInt("limit", Integer.MAX_VALUE);
        remote.putInt("scroll", -1);
        viewer.applyPanel(remote);
        assertEquals(EditorPerfSettings.MAX_AR_PANEL_CONTENT, viewer.capturePanel().getInt("limit"));
        assertEquals(0, viewer.capturePanel().getInt("scroll"));
        remote.remove("perf.text_lod");
        assertThrows(IllegalArgumentException.class, () -> viewer.applyPanel(remote));
    }
}
