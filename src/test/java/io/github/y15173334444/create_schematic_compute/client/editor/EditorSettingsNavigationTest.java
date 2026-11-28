package io.github.y15173334444.create_schematic_compute.client.editor;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EditorSettingsNavigationTest {
    @Test void compactSidebarKeepsAllFiveTabsAndBackReachable() {
        int height = 120;
        for (int i = 0; i <= EditorSettingsNavigation.TAB_COUNT; i++) {
            int y = EditorSettingsNavigation.rowY(height, i);
            assertEquals(i, EditorSettingsNavigation.hit(240, height, 0, 15, y));
            assertEquals(-1, EditorSettingsNavigation.hit(240, height, 0, 15,
                y + EditorSettingsNavigation.rowStep(height) - EditorSettingsNavigation.ROW_GAP));
        }
    }

    @Test void focusModeOnlyAcceptsClicksOnStillVisibleRows() {
        int width = 480, height = 240, y = EditorSettingsNavigation.rowY(height, 2);
        int sidebar = EditorSettingsNavigation.sidebarWidth(width);
        assertEquals(2, EditorSettingsNavigation.hit(width, height, 60, 10, y));
        assertEquals(-1, EditorSettingsNavigation.hit(width, height, 60, 59, y));
        assertEquals(-1, EditorSettingsNavigation.hit(width, height, sidebar, 10, y));
    }

    @Test void shortcutsWrapWithoutVisitingBack() {
        assertEquals(4, EditorSettingsNavigation.cycle(0, -1));
        assertEquals(0, EditorSettingsNavigation.cycle(4, 1));
        assertEquals(3, EditorSettingsNavigation.cycle(2, 1));
    }
}
