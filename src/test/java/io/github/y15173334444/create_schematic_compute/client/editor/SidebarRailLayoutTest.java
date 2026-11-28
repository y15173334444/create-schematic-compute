package io.github.y15173334444.create_schematic_compute.client.editor;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SidebarRailLayoutTest {
    @Test
    void allItemsFitExactlyWithoutReservingPagerSpace() {
        var rail = new SidebarRailLayout(300, 22, 268, 48, 8, 3);
        assertEquals(1, rail.pageCount());
        assertEquals(0, rail.page());
        assertEquals(8, rail.endItem());
        assertEquals(rail.settings().y(), rail.item(7).y() + rail.item(7).height());
        assertFalse(rail.canTurn(false));
        assertFalse(rail.canTurn(true));
    }

    @Test
    void eachItemIsReachableAndThePagerNeverOverlapsRows() {
        for (int height = 90; height <= 300; height++) {
            for (int expandHeight : new int[]{24, 48, 84}) {
                var first = new SidebarRailLayout(300, 22, height, expandHeight, 8, 0);
                int nextItem = 0;
                for (int page = 0; page < first.pageCount(); page++) {
                    var rail = new SidebarRailLayout(300, 22, height, expandHeight, 8, page);
                    assertEquals(nextItem, rail.firstItem());
                    assertEquals(page > 0, rail.canTurn(false));
                    assertEquals(page < first.pageCount() - 1, rail.canTurn(true));
                    int bottom = first.pageCount() > 1 ? rail.pageButton(false).y() : rail.settings().y();
                    for (int item = rail.firstItem(); item < rail.endItem(); item++) {
                        var row = rail.item(item);
                        assertTrue(row.y() >= rail.expand().y() + rail.expand().height());
                        assertTrue(row.y() + row.height() <= bottom);
                        nextItem++;
                    }
                }
                assertEquals(8, nextItem, "All icons reachable at height " + height);
            }
        }
    }

    @Test
    void compactRailSplitsArrowsAndKeepsSettingsSeparate() {
        var rail = new SidebarRailLayout(300, 22, 90, 84, 8, 99);
        assertEquals(24, rail.expand().height());
        assertEquals(1, rail.pageSize());
        assertEquals(7, rail.page());
        var previous = rail.pageButton(false);
        var next = rail.pageButton(true);
        assertTrue(previous.contains(310, previous.y()));
        assertFalse(previous.contains(311, previous.y()));
        assertTrue(next.contains(311, next.y()));
        assertFalse(next.contains(311, rail.settings().y()));
        assertTrue(rail.settings().contains(311, rail.settings().y()));
    }
}
