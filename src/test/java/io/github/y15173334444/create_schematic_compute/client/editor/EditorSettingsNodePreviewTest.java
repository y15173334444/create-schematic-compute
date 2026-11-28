package io.github.y15173334444.create_schematic_compute.client.editor;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EditorSettingsNodePreviewTest {
    private static final int X = 100, Y = 70, WIDTH = 342, HEIGHT = 520;

    @Test
    void hitsUseViewportClippingAndTheRenderedGrid() {
        assertEquals(-1, hit(X - 0.01, Y));
        assertEquals(-1, hit(X + WIDTH, Y));
        assertEquals(-1, hit(X, Y + HEIGHT));
        assertEquals(0, hit(X, Y));
        assertEquals(1, hit(X + 8, Y));
        assertEquals(0, EditorSettingsNodePreview.hit(0, 0, 16, 20, 5, 5, node -> 24, 9));
    }

    @Test
    void nodesAndPinsTakePrecedenceOverWiresAndGrid() {
        int sx = X + 8;
        int sy = firstYWithSlot(sx + 5, 14) - NodeRenderer.TITLE_Y;
        assertEquals(4, hit(sx + 0.5, sy + 30));
        assertEquals(-1, hit(sx + 1.5, sy + 30));
        assertEquals(3, hit(sx + 40, sy + 5));
        assertEquals(14, hit(sx + 5, sy + 5));
        assertEquals(2, hit(sx + 50, sy + 26));

        int sourcePinX = sx + NodeRenderer.NW;
        int sourcePinY = sy + NodeRenderer.pinRowY(0);
        assertEquals(6, hit(sourcePinX, sourcePinY));
        assertEquals(18, hit(sourcePinX + 4.5, sourcePinY));
        assertEquals(7, hit(sourcePinX + 23, sourcePinY + 7));
        assertEquals(5, hit(sourcePinX + 46, sourcePinY + 14));
        assertEquals(17, hit(sourcePinX + 46 - 4.5, sourcePinY + 14));
        assertEquals(23, hit(sourcePinX + 46 + 0.5, sy + 16));
    }

    @Test
    void typedSamplesExposeTheirOwnWireAndPinSlots() {
        int sourcePinX = X + 8 + NodeRenderer.NW;
        int targetPinX = sourcePinX + 46;
        assertTrue(firstYWithSlot(sourcePinX + 23, 26) < firstYWithSlot(sourcePinX + 23, 8));
        assertTrue(firstYWithSlot(targetPinX, 27) < firstYWithSlot(targetPinX, 9));
        assertTrue(firstYWithSlot(targetPinX - 4.5, 28) < firstYWithSlot(targetPinX - 4.5, 10));
        assertTrue(firstYWithSlot(targetPinX, 29) <= firstYWithSlot(targetPinX - 4.5, 30) + 1);
    }

    @Test
    void shortViewportCanScrollToAudioWireAndPin() {
        int height = 95;
        int max = EditorSettingsNodePreview.maxScroll(WIDTH, height);
        assertTrue(max > 0);
        int wireX = X + 8 + NodeRenderer.NW + 23;
        int inputX = X + 8 + NodeRenderer.NW + 46;
        assertEquals(-1, firstScrollHit(wireX, height, 0, 0, 8));
        int audioScroll = firstScrollHit(wireX, height, 1, max, 8);
        assertTrue(audioScroll > 0);
        assertTrue(firstScrollHit(inputX, height, 1, max, 9) > 0);
        assertTrue(firstScrollHit(inputX - 4.5, height, 1, max, 10) > 0);
        assertEquals(-1, EditorSettingsNodePreview.hit(X, Y, WIDTH, height, audioScroll,
            wireX, Y + height, node -> 24, 9));
    }

    private static int firstScrollHit(double x, int height, int from, int to, int slot) {
        for (int scroll = from; scroll <= to; scroll += 5) {
            for (int y = Y; y < Y + height; y++) {
                if (EditorSettingsNodePreview.hit(X, Y, WIDTH, height, scroll, x, y, node -> 24, 9) == slot) return scroll;
            }
        }
        return -1;
    }

    private static int hit(double x, double y) {
        return EditorSettingsNodePreview.hit(X, Y, WIDTH, HEIGHT, x, y, node -> 24, 9);
    }

    private static int firstYWithSlot(double x, int slot) {
        for (int y = Y; y < Y + HEIGHT; y++) if (hit(x, y) == slot) return y;
        throw new AssertionError("No hit for slot " + slot + " at x=" + x);
    }
}
