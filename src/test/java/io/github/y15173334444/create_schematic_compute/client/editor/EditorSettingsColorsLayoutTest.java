package io.github.y15173334444.create_schematic_compute.client.editor;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class EditorSettingsColorsLayoutTest {
    /** 布局测试用的行数（与色板大小无关）。 / The row count under layout test (unrelated to the palette size). */
    private static final int ROWS = 31;

    @Test
    void nodePickerReclaimsNavigationSpaceForRightDock() {
        int screenWidth = 420;
        int sidebar = EditorSettingsNavigation.sidebarWidth(screenWidth);
        assertEquals(0, EditorSettingsColorsLayout.navigationShift(screenWidth, false));
        int shift = EditorSettingsColorsLayout.navigationShift(screenWidth, true);
        assertEquals(sidebar, shift);
        int right = screenWidth - EditorSettingsColorsLayout.RIGHT_MARGIN;
        var layout = EditorSettingsColorsLayout.compute(sidebar - shift + EditorSettingsColorsLayout.LEFT_MARGIN,
            right, 260, ROWS, true, true, true, 98, 86, 68, 92, 82);
        assertEquals(EditorSettingsColorsLayout.LEFT_MARGIN, layout.preview().x());
        assertTrue(layout.preview().right() < layout.dock().x());
        assertEquals(right, layout.dock().right());
        assertTrue(layout.back().h() > 0);
    }

    @Test
    void nodePickerKeepsNavigationWhenEvenFullWidthCannotFitBothPanes() {
        assertEquals(0, EditorSettingsColorsLayout.navigationShift(320, true));
    }

    @Test
    void wideScreensKeepTheNavigationBesideTheDockedPicker() {
        // 导航、列表、取色器三者放得下时导航不再收起 / when the navigation, the list and the picker all fit, the navigation stays
        assertEquals(0, EditorSettingsColorsLayout.navigationShift(960, true));
        assertEquals(0, EditorSettingsColorsLayout.navigationShift(600, true));
        assertEquals(0, EditorSettingsColorsLayout.navigationShift(520, true));
        // 差一口气的宽度仍然收起 / a screen one notch too narrow still hides it
        assertTrue(EditorSettingsColorsLayout.navigationShift(500, true) > 0);
        assertEquals(0, EditorSettingsColorsLayout.navigationShift(500, false));
    }

    @Test
    void widePreviewAndColorSlotModesKeepSamePickerDock() {
        var idle = layout(470, 440, false, true, true);
        var editing = layout(470, 440, true);
        var preview = layout(470, 440, true, true, true);

        assertTrue(idle.preview().h() > 0);
        assertEquals(0, editing.preview().h());
        assertEquals(editing.dock(), preview.dock());
        assertEquals(editing.list(), preview.preview());
        assertEquals(0, preview.visibleRows());
        assertTrue(preview.dock().x() > preview.preview().right());
        assertEquals(1f, editing.pickerScale());
        assertEquals(0, editing.maxPickerScroll());
    }

    @Test
    void narrowPreviewStacksOverPickerWhenTallButFallsBackToPickerWhenShort() {
        var idle = layout(154, 240, false, true, true);
        var shortEdit = layout(154, 240, true, true, true);
        var tallEdit = layout(154, 380, true, true, true);

        assertEquals(154, idle.preview().w());
        assertEquals(0, idle.visibleRows());
        assertEquals(0, shortEdit.preview().h());
        assertEquals(0, shortEdit.visibleRows());
        assertTrue(shortEdit.dock().h() > 0);
        assertTrue(tallEdit.preview().h() > 0);
        assertTrue(tallEdit.preview().bottom() < tallEdit.dock().y());
        assertEquals(idle.save(), shortEdit.save());
        assertEquals(idle.groups(), shortEdit.groups());
        assertTrue(shortEdit.back().h() > 0);
        assertTrue(shortEdit.pickerViewport().right() <= shortEdit.pickerTrack().x());
    }

    @Test
    void systemGroupNeverOffersNodePreview() {
        var l = layout(470, 440, false, false, true);
        assertEquals(0, l.previewToggle().w());
        assertEquals(0, l.preview().h());
        assertTrue(l.visibleRows() > 0);
    }

    @Test
    void nodeSlotsAndSeedsAreEachEditableFromExactlyOneGroup() {
        var covered = new java.util.HashSet<Integer>();
        for (var group : EditorSettingsColorGroup.values())
            for (int row = 0; row < group.size(); row++) assertTrue(covered.add(group.slot(row)), "row listed twice");
        // 节点色槽 + 四个种子各出现一次；系统角色不进任何分组（由种子派生）。
        // Node slots + the four seeds each appear once; system roles belong to no group (derived).
        var expected = new java.util.HashSet<Integer>();
        for (int slot = 0; slot < io.github.y15173334444.create_schematic_compute.client.EditorTheme.NUM_COLORS; slot++)
            if (!io.github.y15173334444.create_schematic_compute.client.SystemTheme.isSystemRole(slot)) expected.add(slot);
        for (int s = 0; s < io.github.y15173334444.create_schematic_compute.client.EditorTheme.NUM_SEEDS; s++)
            expected.add(io.github.y15173334444.create_schematic_compute.client.EditorTheme.SEED_BASE + s);
        assertEquals(expected, covered);
        assertEquals(20 + 4, covered.size());
        // 分组用的名称与状态向量下标对得上（颜色页按 COLOR_KEYS 取 i18n 键）。
        // Group indexes resolve to real names (the colors page looks its i18n keys up by COLOR_KEYS).
        var keys = io.github.y15173334444.create_schematic_compute.client.EditorTheme.COLOR_KEYS;
        assertEquals("seed_base", keys[EditorSettingsColorGroup.SYSTEM.slot(0)]);
        assertEquals("seed_accent", keys[EditorSettingsColorGroup.SYSTEM.slot(3)]);
        assertEquals("bg", keys[EditorSettingsColorGroup.NODES.slot(0)]);
    }

    @Test
    void shortPickerScrollsWithoutShrinkingToFitHeight() {
        var tall = layout(470, 440, true);
        var shortWindow = layout(470, 190, true);

        assertEquals(tall.pickerScale(), shortWindow.pickerScale());
        assertEquals(0, shortWindow.preview().h());
        assertTrue(shortWindow.visibleRows() > 0);
        assertTrue(shortWindow.maxPickerScroll() > 0);
        assertEquals(shortWindow.pickerTrack().y(), shortWindow.pickerThumb(0).y());
        assertEquals(shortWindow.pickerTrack().bottom(), shortWindow.pickerThumb(shortWindow.maxPickerScroll()).bottom());
        assertTrue(shortWindow.pickerViewport().bottom() < shortWindow.status().y());
    }

    @Test
    void narrowFooterStacksDefaultsWithoutOverlappingOtherActions() {
        var l = layout(154, 240, false);

        assertTrue(l.defaults().bottom() < l.revert().y());
        assertTrue(l.revert().right() < l.save().x());
        assertTrue(l.list().bottom() < l.status().y());
        assertTrue(l.status().bottom() < l.defaults().y());
        assertEquals(254, l.save().right());
    }

    @Test
    void listDrawingAndHitTestingShareRowsAndScrollbar() {
        var l = layout(154, 240, false);
        var row = l.row(0);

        assertEquals(0, l.rowAt(row.x(), row.y()));
        assertEquals(-1, l.rowAt(row.x(), row.bottom()));
        assertEquals(-1, l.rowAt(l.listTrack().x(), l.listTrack().y()));
        assertEquals(ROWS, l.visibleRows() + l.maxListScroll());
        assertEquals(l.listTrack().y(), l.listThumb(0).y());
        assertEquals(l.listTrack().bottom(), l.listThumb(l.maxListScroll()).bottom());
    }

    private static EditorSettingsColorsLayout layout(int width, int height, boolean open) {
        return layout(width, height, open, true, false);
    }

    private static EditorSettingsColorsLayout layout(int width, int height, boolean open, boolean canPreview, boolean preview) {
        return EditorSettingsColorsLayout.compute(100, 100 + width, height, ROWS, open, canPreview, preview,
            98, 86, 68, 92, 82);
    }
}
