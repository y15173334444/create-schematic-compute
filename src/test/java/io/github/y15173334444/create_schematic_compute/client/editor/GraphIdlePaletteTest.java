package io.github.y15173334444.create_schematic_compute.client.editor;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GraphIdlePaletteTest {
    @Test
    void loopsAndVariesAllFourPickerParameters() {
        int start = GraphIdlePalette.color(0);
        assertEquals(start, GraphIdlePalette.color(GraphIdlePalette.SECONDS));
        float[] first = java.awt.Color.RGBtoHSB(start >> 16 & 255, start >> 8 & 255, start & 255, null);
        int sample = GraphIdlePalette.color(3);
        float[] next = java.awt.Color.RGBtoHSB(sample >> 16 & 255, sample >> 8 & 255, sample & 255, null);
        for (int i = 0; i < first.length; i++) assertNotEquals(first[i], next[i]);
        assertNotEquals(start >>> 24, sample >>> 24);
    }

    @Test
    void theTourWindowsTileThePaletteSceneInFifths() {
        assertEquals(5 * GraphIdlePalette.TOUR_SECONDS, GraphIdlePalette.SECONDS, 1e-9);
        assertEquals(0, GraphIdlePalette.tourWindow(0));
        assertEquals(0, GraphIdlePalette.tourWindow(GraphIdlePalette.TOUR_SECONDS - 0.01));
        for (int w = 1; w <= 4; w++) {
            assertEquals(w, GraphIdlePalette.tourWindow(w * GraphIdlePalette.TOUR_SECONDS));
            assertEquals(w, GraphIdlePalette.tourWindow((w + 1) * GraphIdlePalette.TOUR_SECONDS - 0.01));
        }
        assertEquals(4, GraphIdlePalette.tourWindow(GraphIdlePalette.SECONDS));
    }

    @Test
    void backdropFollowsTheSelectedColorAndStaysDark() {
        int base = 0xFF101828;
        assertEquals(base, GraphIdlePalette.backdrop(0xFFFF0000, base, 0, 0.42));
        assertEquals(base, GraphIdlePalette.backdrop(0x00FF0000, base, 1, 0.42));
        int red = GraphIdlePalette.backdrop(0xFFFF0000, base, 1, 0.42);
        int blue = GraphIdlePalette.backdrop(0xFF0000FF, base, 1, 0.42);
        assertTrue((red >> 16 & 255) > (blue >> 16 & 255));
        assertTrue((blue & 255) > (red & 255));
        for (int t = 0; t <= 140; t++) {
            int bg = GraphIdlePalette.backdrop(GraphIdlePalette.color(t / 10.0), base, 1, 0.42);
            assertEquals(255, bg >>> 24);
            for (int shift = 0; shift <= 16; shift += 8) assertTrue((bg >> shift & 255) < 120);
        }
    }
}
