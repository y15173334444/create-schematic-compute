package io.github.y15173334444.create_schematic_compute.client.editor;

import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

import static org.junit.jupiter.api.Assertions.*;

/** 导航的几何与规则：页签行排在返回按钮上方、命中、键盘光标、Ctrl+数字直达、窄侧栏只留图标。
 *  Navigation geometry and rules: tab rows above the Back button, hit-testing, the keyboard cursor,
 *  Ctrl+digit jumps and the icon-only narrow sidebar. */
class EditorSettingsNavigationTest {

    private static final int TABS = EditorSettingsNavigation.TAB_COUNT;

    @Test
    void everyWindowSizeKeepsTheTabsAboveTheBackButton() {
        for (int height : new int[]{120, 150, 240, 540}) {
            for (int width : new int[]{240, 480, 960}) {
                int lastBottom = EditorSettingsNavigation.rowY(height, TABS - 1) + EditorSettingsNavigation.rowStep(height);
                assertTrue(lastBottom <= EditorSettingsNavigation.backY(height), width + "x" + height);
                assertTrue(EditorSettingsNavigation.rowStep(height) >= 8, width + "x" + height);
            }
        }
    }

    @Test
    void rowsHitTheirOwnTabAndNothingBelowTheLastRow() {
        int height = 240;
        for (int i = 0; i < TABS; i++) {
            int y = EditorSettingsNavigation.rowY(height, i);
            assertEquals(i, EditorSettingsNavigation.hit(480, height, 0, 15, y));
            assertEquals(-1, EditorSettingsNavigation.hit(480, height, 0, 15,
                y + EditorSettingsNavigation.rowStep(height) - EditorSettingsNavigation.ROW_GAP));
        }
        // 最后一行与返回按钮之间是空的 / the gap between the last row and Back hits nothing
        int lastBottom = EditorSettingsNavigation.rowY(height, TABS - 1) + EditorSettingsNavigation.rowStep(height);
        if (lastBottom < EditorSettingsNavigation.backY(height)) {
            assertEquals(-1, EditorSettingsNavigation.hit(480, height, 0, 15, lastBottom));
        }
    }

    @Test
    void backButtonIsDockedAtTheBottomAndHitsAsTheBackEntry() {
        int width = 480, height = 240;
        int backY = EditorSettingsNavigation.backY(height), backH = EditorSettingsNavigation.backHeight(height);
        assertEquals(height - EditorSettingsNavigation.MARGIN_BOTTOM - backH, backY);
        assertEquals(TABS, EditorSettingsNavigation.hit(width, height, 0, 15, backY));
        assertEquals(TABS, EditorSettingsNavigation.hit(width, height, 0, 15, backY + backH - 1));
        assertEquals(-1, EditorSettingsNavigation.hit(width, height, 0, 15, backY - 1));
        assertEquals(-1, EditorSettingsNavigation.hit(width, height, 0, 15, backY + backH)); // 底边距 / bottom margin
        // 紧凑窗口用矮一档的按钮 / compact windows get the shorter button
        assertEquals(EditorSettingsNavigation.BACK_H_COMPACT, EditorSettingsNavigation.backHeight(120));
        assertEquals(EditorSettingsNavigation.BACK_H, EditorSettingsNavigation.backHeight(240));
    }

    @Test
    void compactSidebarKeepsTheBackEntryReachable() {
        assertEquals(TABS, EditorSettingsNavigation.hit(240, 120, 0, 15, EditorSettingsNavigation.backY(120)));
    }

    @Test
    void focusModeOnlyAcceptsClicksOnStillVisibleRows() {
        int width = 480, height = 240, y = EditorSettingsNavigation.rowY(height, 2);
        int sidebar = EditorSettingsNavigation.sidebarWidth(width);
        assertEquals(2, EditorSettingsNavigation.hit(width, height, 60, 10, y));
        assertEquals(-1, EditorSettingsNavigation.hit(width, height, 60, 59, y));
        assertEquals(-1, EditorSettingsNavigation.hit(width, height, sidebar, 10, y));
    }

    @Test
    void keyboardCursorStartsFromEitherEndAndWraps() {
        assertEquals(0, EditorSettingsNavigation.moveCursor(-1, 1));
        assertEquals(TABS - 1, EditorSettingsNavigation.moveCursor(-1, -1));
        assertEquals(0, EditorSettingsNavigation.moveCursor(TABS - 1, 1));
        assertEquals(TABS - 1, EditorSettingsNavigation.moveCursor(0, -1));
        assertEquals(3, EditorSettingsNavigation.moveCursor(2, 1));
        assertEquals(0, EditorSettingsNavigation.moveCursor(99, 1)); // 越界视同未聚焦 / out of range counts as unfocused
    }

    @Test
    void ctrlDigitsMapOntoTabsAndNothingElse() {
        assertEquals(0, EditorSettingsNavigation.digitTab(GLFW.GLFW_KEY_1));
        assertEquals(TABS - 1, EditorSettingsNavigation.digitTab(GLFW.GLFW_KEY_1 + TABS - 1));
        assertEquals(-1, EditorSettingsNavigation.digitTab(GLFW.GLFW_KEY_1 + TABS));
        assertEquals(-1, EditorSettingsNavigation.digitTab(GLFW.GLFW_KEY_A));
    }

    @Test
    void narrowSidebarsDropTheLabels() {
        assertFalse(EditorSettingsNavigation.iconOnly(480));
        assertFalse(EditorSettingsNavigation.iconOnly(384));
        assertTrue(EditorSettingsNavigation.iconOnly(383));
        assertTrue(EditorSettingsNavigation.iconOnly(240));
    }

    @Test
    void shortcutsWrapWithoutVisitingBack() {
        assertEquals(4, EditorSettingsNavigation.cycle(0, -1));
        assertEquals(0, EditorSettingsNavigation.cycle(4, 1));
        assertEquals(3, EditorSettingsNavigation.cycle(2, 1));
    }
}
