package io.github.y15173334444.create_schematic_compute.client.editor;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PerfMonitorLayoutTest {
    @Test
    void monitorUsesAtMostSixtyPercentOfAvailableCanvas() {
        assertEquals(243, PerfMonitorLayout.width(405));
        assertEquals(120, PerfMonitorLayout.width(200));
        assertEquals(280, PerfMonitorLayout.width(960));
        assertEquals(0, PerfMonitorLayout.width(-12));
    }

    @Test
    void footerStaysPutWhenWarningsChangeAndReportScrolls() {
        var clean = new PerfMonitorLayout.Vertical(240, 0);
        var warned = new PerfMonitorLayout.Vertical(240, 3);
        assertEquals(214, clean.buttonY());
        assertEquals(clean.buttonY(), warned.buttonY());
        assertEquals(34, clean.bodyBottom() - warned.bodyBottom());
        assertEquals(181, warned.maxScroll(310));
        assertEquals(310, warned.bodyBottom() - PerfMonitorLayout.BODY_TOP + warned.maxScroll(310));
    }

    @Test
    void tallWindowNeedsNoScrollingAndTinyWindowProtectsHeader() {
        assertEquals(0, new PerfMonitorLayout.Vertical(540, 2).maxScroll(330));
        var tiny = new PerfMonitorLayout.Vertical(60, 3);
        assertFalse(tiny.actionsFit());
        assertTrue(tiny.bodyBottom() >= PerfMonitorLayout.BODY_TOP);
    }
}
