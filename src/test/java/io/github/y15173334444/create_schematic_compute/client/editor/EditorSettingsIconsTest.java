package io.github.y15173334444.create_schematic_compute.client.editor;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** 导航图标的位图契约：每个页签一枚、16×16、只含 '#' 与 '.'，且画得够满（不是空图或几个点）。
 *  The navigation icons' bitmap contract: one per tab, 16×16, only '#' and '.', and inked enough
 *  to be a picture rather than a blank or a few dots. */
class EditorSettingsIconsTest {

    @Test
    void everyTabIconIsAFilled16By16Bitmap() {
        assertEquals(EditorSettingsNavigation.TAB_COUNT, EditorSettingsIcons.TABS.length);
        for (String[] bmp : EditorSettingsIcons.TABS) {
            assertEquals(EditorSettingsIcons.SIZE, bmp.length);
            int ink = 0;
            for (String row : bmp) {
                assertEquals(EditorSettingsIcons.SIZE, row.length(), "'" + row + "'");
                for (char c : row.toCharArray()) assertTrue(c == '#' || c == '.', "'" + row + "'");
                ink += row.length() - row.replace("#", "").length();
            }
            assertTrue(ink >= 40, "icon too sparse: " + ink);
        }
    }
}
