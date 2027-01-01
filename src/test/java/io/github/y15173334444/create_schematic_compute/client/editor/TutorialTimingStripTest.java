package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.editor.TutorialUi.Box;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import org.junit.jupiter.api.Test;

import static io.github.y15173334444.create_schematic_compute.graph.NodeType.*;
import static org.junit.jupiter.api.Assertions.*;

class TutorialTimingStripTest {
    @Test
    void smallestCanvasLeavesRoomForTheGraphAndFourReadableControls() {
        var canvas = new TutorialUi.Layout(320, 240).canvas();
        for (var type : new NodeType[]{DELAY, LATCH, ACCUMULATOR, INTEGRATOR}) {
            var strip = new TutorialTimingStrip(canvas, type);
            Box chart = strip.chart();
            assertEquals(canvas.bottom(), chart.bottom());
            assertEquals(canvas.w(), chart.w());
            assertTrue(chart.h() <= (type == INTEGRATOR ? 84 : 72));
            Box first = strip.column(0, 8);
            assertTrue(first.x() - chart.x() >= 40);
            assertTrue(first.h() >= 12 * (type.inputs + 2));
            for (int i = 0; i < 4; i++) {
                Box button = strip.control(i);
                assertTrue(chart.has(button.x(), button.y()));
                assertTrue(chart.has(button.right() - 1, button.bottom() - 1));
                assertTrue(button.y() > first.bottom());
                // “Replay”最多占 6 × 6 像素，按钮两侧各留 2 像素。
                // Allow six 6-pixel glyphs for Replay plus two pixels on either side.
                assertTrue(button.w() >= 40);
                if (i > 0) assertTrue(button.x() > strip.control(i - 1).right());
            }
        }
    }

    @Test
    void adjacentTicksShareBoundariesAcrossSizesAndCanvasOffsets() {
        for (int width : new int[]{184, 263, 427, 960}) {
            var canvas = new Box(13, 27, width, 495);
            var strip = new TutorialTimingStrip(canvas, INTEGRATOR);
            for (int count = 6; count <= 8; count++) {
                Box first = strip.column(0, count);
                for (int i = 0; i < count; i++) {
                    Box tick = strip.column(i, count);
                    assertTrue(tick.w() >= 16);
                    assertTrue(Math.abs(first.w() - tick.w()) <= 1);
                    assertEquals(first.y(), tick.y());
                    assertEquals(first.bottom(), tick.bottom());
                    assertTrue(strip.chart().has(tick.x(), tick.y()));
                    assertTrue(strip.chart().has(tick.right() - 1, tick.bottom() - 1));
                    if (i > 0) assertEquals(strip.column(i - 1, count).right(), tick.x());
                }
            }
        }
    }
}
