package io.github.y15173334444.create_schematic_compute.client.editor;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class EncapNavigationTest {
    private static EncapNavigation bar(int available, boolean bottom) {
        return EncapNavigation.layout(NodeRenderer.toolbarBtnY(360, bottom), available, "主图", "封装",
            12, 8, text -> text.length() * 6);
    }

    @Test
    void onlyTheFirstCrumbIsClickableAtEitherToolbarPosition() {
        for (boolean bottom : new boolean[]{false, true}) {
            var nav = bar(320, bottom);
            int y = bottom ? 338 : 2;
            int x = EncapNavigation.X;
            assertTrue(nav.overBack(x, y));
            assertTrue(nav.overBack(x + nav.buttonWidth() - 1, y + 17));
            assertFalse(nav.contains(x, y + 18));
            assertFalse(nav.contains(x, y - 1));
            assertFalse(nav.overBack(x + nav.buttonWidth(), y));
            assertTrue(nav.contains(x + nav.buttonWidth(), y));
            assertFalse(nav.contains(x + nav.width(), y));
            assertEquals("← 主图", nav.back());
            assertTrue(nav.owner().contains("封装 #12"));
            assertEquals("8/" + GraphEditor.MAX_NODES, nav.count());
        }
    }

    @Test
    void narrowCanvasKeepsReturnAndIdAheadOfTheCount() {
        var full = bar(320, false);
        assertTrue(full.keyWidth() > 0);
        assertEquals(0, bar(full.width() - 1, false).keyWidth());
        assertEquals("", bar(full.width() - full.keyWidth() - 5, false).count());
        assertTrue(bar(80, false).owner().contains("#12"));
        assertEquals("←", bar(24, false).back());
        for (int width = 18; width <= 320; ++width) {
            var nav = bar(width, false);
            assertTrue(nav.width() <= width);
            assertTrue(nav.overBack(8, 8));
        }
    }
}
