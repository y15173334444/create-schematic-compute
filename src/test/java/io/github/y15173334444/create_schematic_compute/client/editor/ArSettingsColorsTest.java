package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.EditorTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** 配色预览只读，不能发布到旁观者的本机主题。 / AR palette previews never publish to the viewer's local theme. */
class ArSettingsColorsTest {
    @BeforeAll static void bootstrap() throws Exception { EditPanelUploadRoundTripTest.bootstrapHeadlessGui(); }

    private static final EditorSettingsHost HOST = new EditorSettingsHost() {
        @Override public int w() { return 640; }
        @Override public int h() { return 360; }
        @Override public Font font() { return Minecraft.getInstance().font; }
        @Override public boolean expanded() { return false; }
        @Override public void setExpanded(boolean v) { }
        @Override public int slide() { return 0; }
        @Override public void collapseExpanded() { }
        @Override public int cy() { return 32; }
    };

    private static EditorSettingsColorDraft viewerDraft() {
        return new EditorSettingsColorDraft(EditorTheme.DEFAULT_COLORS, EditorTheme.DEFAULT_COLORS,
            ignored -> fail("spectator changed local theme"), () -> fail("spectator saved local colors"));
    }

    @Test
    void systemPageSharesSeedsAndStatusWithoutPublishingOrSendingNodeColors() {
        var active = new EditorSettingsColorDraft(EditorTheme.DEFAULT_COLORS, EditorTheme.DEFAULT_COLORS,
            ignored -> {}, () -> false);
        var source = new EditorSettingsColorsTab(HOST, active);
        active.change(0, 0xFF001122);
        active.change(EditorTheme.SEED_BASE, 0xFF123456);
        assertFalse(active.save());
        var state = source.capturePanel();
        assertEquals(EditorTheme.NUM_SEEDS, state.getIntArray("colors").length);
        assertFalse(state.contains("picker"));
        var copy = viewerDraft();
        var spectator = new EditorSettingsColorsTab(HOST, copy);
        spectator.applyPanel(state);
        assertEquals(0xFF123456, copy.color(EditorTheme.SEED_BASE));
        assertEquals(EditorTheme.DEFAULT_COLORS[0], copy.color(0));
        assertTrue(copy.dirty());
        assertTrue(copy.saveFailed());
        copy.snapshot()[EditorTheme.SEED_BASE] = 0;
        copy.discard();
        assertFalse(copy.save());
        assertEquals(0xFF123456, copy.color(EditorTheme.SEED_BASE));
        active.discard();
        spectator.applyPanel(source.capturePanel());
        assertFalse(copy.dirty());
        assertFalse(copy.saveFailed());
    }

    @Test
    void nodePreviewAndPickerStayOnOnePanelAndRejectOutOfRangeSlots() {
        int[] palette = EditorTheme.DEFAULT_COLORS.clone();
        palette[30] = 0x33112233;
        var active = new EditorSettingsColorDraft(palette, EditorTheme.DEFAULT_COLORS, ignored -> {}, () -> false);
        var source = new EditorSettingsColorsTab(HOST, active);
        source.click(480, HOST.cy() + 1, 0, 0, HOST.w());
        var state = source.capturePanel();
        assertTrue(state.getBoolean("preview"));
        assertEquals(EditorTheme.NUM_SEEDS + EditorSettingsColorGroup.NODES.size(), state.getIntArray("colors").length);
        var picker = new CompoundTag();
        picker.putString("hex", "3311");
        picker.putBoolean("focus", true);
        picker.putInt("caret", 4);
        state.put("picker", picker);
        state.putInt("selection", 30);
        state.putInt("pickerScroll", Integer.MAX_VALUE);
        var copy = viewerDraft();
        var spectator = new EditorSettingsColorsTab(HOST, copy);
        spectator.applyPanel(state);
        assertTrue(spectator.editingNodeColor());
        assertFalse(source.editingNodeColor());
        assertEquals(0x33112233, copy.color(30));
        assertFalse(copy.dirty());
        state.putInt("selection", Integer.MAX_VALUE);
        spectator.applyPanel(state);
        assertFalse(spectator.editingNodeColor());
        state.putIntArray("colors", new int[1]);
        assertThrows(IllegalArgumentException.class, () -> spectator.applyPanel(state));
        assertEquals(0x33112233, copy.color(30));
    }
}
