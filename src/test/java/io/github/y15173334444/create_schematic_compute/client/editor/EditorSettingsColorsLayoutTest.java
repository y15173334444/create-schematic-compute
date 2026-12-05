package io.github.y15173334444.create_schematic_compute.client.editor;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class EditorSettingsColorsLayoutTest {
    /** 节点配色段的行数（色槽数）。 / Row count of the node segment (the slot count). */
    private static final int ROWS = 31;
    /** 界面段的行数（种子数）。 / Row count of the system segment (the seed count). */
    private static final int SEEDS = 4;

    @Test
    void nodePickerReclaimsNavigationSpaceForRightDock() {
        int screenWidth = 420;
        int sidebar = EditorSettingsNavigation.sidebarWidth(screenWidth);
        assertEquals(0, EditorSettingsColorsLayout.navigationShift(screenWidth, false));
        int shift = EditorSettingsColorsLayout.navigationShift(screenWidth, true);
        assertEquals(sidebar, shift);
        int right = screenWidth - EditorSettingsColorsLayout.RIGHT_MARGIN;
        var layout = EditorSettingsColorsLayout.compute(sidebar - shift + EditorSettingsColorsLayout.LEFT_MARGIN, 32,
            right, 260, false, ROWS, true, true, true, 98, 86, 68, 92, 82);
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
        var idle = node(470, 440, false, true, true);
        var editing = node(470, 440, true);
        var preview = node(470, 440, true, true, true);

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
        var idle = node(154, 240, false, true, true);
        var shortEdit = node(154, 240, true, true, true);
        var tallEdit = node(154, 380, true, true, true);

        assertEquals(154, idle.preview().w());
        assertEquals(0, idle.visibleRows());
        assertEquals(0, shortEdit.preview().h());
        assertEquals(0, shortEdit.visibleRows());
        assertTrue(shortEdit.dock().h() > 0);
        assertTrue(tallEdit.preview().h() > 0);
        assertTrue(tallEdit.preview().bottom() < tallEdit.dock().y());
        assertEquals(idle.save(), shortEdit.save());
        assertEquals(idle.segments(), shortEdit.segments());
        assertTrue(shortEdit.back().h() > 0);
        assertTrue(shortEdit.pickerViewport().right() <= shortEdit.pickerTrack().x());
    }

    @Test
    void onlyTheNodeSegmentOffersThePreviewToggle() {
        var l = node(470, 440, false, false, true);
        assertEquals(0, l.previewToggle().w());
        assertEquals(0, l.preview().h());
        assertTrue(l.visibleRows() > 0);
        assertEquals(0, system(470, 440, false).previewToggle().w());
        assertTrue(node(470, 440, false, true, false).previewToggle().w() > 0);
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
        // 分组用的下标与状态向量里的名称对得上（颜色页按 COLOR_KEYS 取 i18n 键）。
        // Group indexes resolve to real names (the colors page looks its i18n keys up by COLOR_KEYS).
        var keys = io.github.y15173334444.create_schematic_compute.client.EditorTheme.COLOR_KEYS;
        assertEquals("seed_base", keys[EditorSettingsColorGroup.SYSTEM.slot(0)]);
        assertEquals("seed_accent", keys[EditorSettingsColorGroup.SYSTEM.slot(3)]);
        assertEquals("bg", keys[EditorSettingsColorGroup.NODES.slot(0)]);
    }

    @Test
    void shortPickerScrollsWithoutShrinkingToFitHeight() {
        var tall = node(470, 440, true);
        var shortWindow = node(470, 190, true);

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
        var l = node(154, 240, false);

        assertTrue(l.defaults().bottom() < l.revert().y());
        assertTrue(l.revert().right() < l.save().x());
        assertTrue(l.list().bottom() < l.status().y());
        assertTrue(l.status().bottom() < l.defaults().y());
        assertEquals(254, l.save().right());
    }

    @Test
    void listDrawingAndHitTestingShareRowsAndScrollbar() {
        var l = node(154, 240, false);
        var row = l.row(0);

        assertEquals(0, l.rowAt(row.x(), row.y()));
        assertEquals(-1, l.rowAt(row.x(), row.bottom()));
        assertEquals(-1, l.rowAt(l.listTrack().x(), l.listTrack().y()));
        assertEquals(ROWS, l.visibleRows() + l.maxListScroll());
        assertEquals(l.listTrack().y(), l.listThumb(0).y());
        assertEquals(l.listTrack().bottom(), l.listThumb(l.maxListScroll()).bottom());
    }

    // ── 界面段 / the system segment ──

    @Test
    void systemSegmentLaysOutPresetsSeedColumnAndPreviews() {
        var l = system(470, 440, false);
        assertTrue(l.presets().h() > 0);
        assertTrue(l.presets().y() >= l.segments().bottom());
        assertEquals(l.segments().x(), l.presets().x());
        assertEquals(l.segments().right(), l.presets().right());
        // 左侧种子列、右侧预览区 / the seed column on the left, the previews on the right
        assertEquals(176, l.list().w());
        assertEquals(l.list().right() + 6, l.preview().x());
        assertEquals(l.segments().right(), l.preview().right());
        assertTrue(l.preview().h() > 0);
        assertTrue(l.preview().y() >= l.presets().bottom());
        assertEquals(4, l.visibleRows());
        assertEquals(0, l.listTrack().h()); // 四行放得下，不出滚动条 / four rows fit, no scrollbar
        assertEquals(0, l.previewToggle().w());
    }

    @Test
    void systemSegmentSheetPopsOutRightAndPreviewsTakeTheLeft() {
        var l = system(470, 640, true);
        // 取色面板是右侧弹出面板 / the picker sheet pops out on the right
        assertEquals(184, l.dock().w());
        assertEquals(l.segments().right(), l.dock().right());
        assertEquals(0, l.list().w()); // 种子行让位，选中种子见面板头 / the seed rows yield; the header names it
        // 小窗占满左侧正文区、全程可见 / the panes take the whole left region and stay visible
        assertEquals(280, l.preview().w());
        assertTrue(l.preview().right() < l.dock().x());
        assertTrue(l.back().h() > 0);
        // 原尺寸 + 滚动条（同节点调色），不再按高度缩小 / natural size plus a scrollbar (like the
        // node segment), never shrunk to fit
        assertEquals(1f, l.pickerScale());
        assertTrue(l.pickerHeight() <= l.pickerViewport().h());
        assertEquals(0, l.maxPickerScroll());
    }

    @Test
    void systemSegmentYieldsToThePickerOnlyWhenTooNarrowForThePanes() {
        // 放得下并排：面板在右、小窗在左 / room for both: the sheet on the right, the panes on the left
        var tight = system(420, 440, true);
        assertTrue(tight.preview().w() >= 96);
        assertEquals(184, tight.dock().w());
        assertTrue(tight.preview().right() < tight.dock().x());
        // 面板比取色器矮：原尺寸出滚动条 / a shorter sheet scrolls the natural-size picker
        assertTrue(tight.maxPickerScroll() > 0);
        // 窄窗（4:3 / 方窗）放不下小窗：取色器整占 / a narrow (4:3 / square) window takes the body
        var narrow = system(154, 240, true);
        assertEquals(154, narrow.dock().w());
        assertEquals(0, narrow.list().w());
        assertEquals(0, narrow.preview().w());
        // 没开取色器时窄屏先保种子列 / with the picker closed a narrow screen keeps the seed column
        var idle = system(154, 240, false);
        assertEquals(154, idle.list().w());
        assertEquals(0, idle.preview().w());
        assertTrue(system(300, 240, false).preview().w() >= 96);
    }

    @Test
    void bothSegmentsShareTheFooter() {
        var node = node(470, 440, false);
        var system = system(470, 440, false);
        assertEquals(node.save(), system.save());
        assertEquals(node.status(), system.status());
        // 两段的分段开关同一起点；节点配色段要给右边的预览开关让位，所以更窄。
        // Both segmented switches start at the same spot; the node one is narrower because it makes
        // room for the preview toggle on its right.
        assertEquals(node.segments().x(), system.segments().x());
        assertEquals(node.segments().y(), system.segments().y());
        assertTrue(system.segments().right() > node.segments().right());
        // 界面段多一行预设，正文从更靠下的位置开始 / the system segment has the preset row, so its body starts lower
        assertTrue(system.list().y() > node.list().y());
    }

    private static EditorSettingsColorsLayout node(int width, int height, boolean open) {
        return node(width, height, open, true, false);
    }

    private static EditorSettingsColorsLayout node(int width, int height, boolean open, boolean canPreview, boolean preview) {
        return EditorSettingsColorsLayout.compute(100, 8, 100 + width, height - 8, false, ROWS, open, canPreview, preview,
            98, 86, 68, 92, 82);
    }

    private static EditorSettingsColorsLayout system(int width, int height, boolean open) {
        return EditorSettingsColorsLayout.compute(100, 8, 100 + width, height - 8, true, SEEDS, open, false, false,
            98, 86, 68, 92, 82);
    }
}
