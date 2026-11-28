package io.github.y15173334444.create_schematic_compute.client.editor;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GraphIdleSessionTest {
    private static final long SECOND = 1_000_000_000L;

    @Test
    void startsAfterTwoMinutesWithoutInputAndRestartsTheCountdownOnWake() {
        var idle = new GraphIdleSession(0);
        assertEquals(-1, idle.frame(119 * SECOND, true));
        assertFalse(idle.activity(119 * SECOND));
        assertEquals(-1, idle.frame(238 * SECOND, true));
        assertEquals(0, idle.frame(239 * SECOND, true));
        assertEquals(1, idle.frame(240 * SECOND, true));
        assertTrue(idle.activity(240 * SECOND));
        assertEquals(-1, idle.frame(359 * SECOND, true));
        assertEquals(0, idle.frame(360 * SECOND, true));
    }

    @Test
    void wakingByKeyConsumesRepeatCharacterAndReleaseButNotTheNextPress() {
        var idle = new GraphIdleSession(0);
        assertEquals(0, idle.frame(120 * SECOND, true));
        assertTrue(idle.keyPressed(65, 121 * SECOND));
        assertTrue(idle.charTyped(121 * SECOND));
        assertTrue(idle.keyPressed(65, 122 * SECOND));
        assertTrue(idle.charTyped(122 * SECOND));
        assertTrue(idle.keyReleased(65, 123 * SECOND));
        assertFalse(idle.keyPressed(65, 124 * SECOND));
        assertFalse(idle.charTyped(124 * SECOND));
    }

    @Test
    void boundKeyTogglesImmediatelyWithoutLeakingRepeatCharacterOrRelease() {
        var idle = new GraphIdleSession(0);
        assertTrue(idle.keyPressed(65, SECOND, true));
        assertTrue(idle.charTyped(SECOND));
        assertEquals(0, idle.frame(SECOND, true));
        assertTrue(idle.keyPressed(65, 2 * SECOND, true));
        assertTrue(idle.charTyped(2 * SECOND));
        assertTrue(idle.keyReleased(65, 2 * SECOND));
        assertEquals(1, idle.frame(2 * SECOND, true));

        assertTrue(idle.keyPressed(65, 3 * SECOND, true));
        assertTrue(idle.charTyped(3 * SECOND));
        assertEquals(-1, idle.frame(3 * SECOND, true));
        assertTrue(idle.keyPressed(65, 4 * SECOND, true));
        assertEquals(-1, idle.frame(4 * SECOND, true));
        assertTrue(idle.keyReleased(65, 4 * SECOND));
        assertEquals(-1, idle.frame(123 * SECOND, true));
        assertEquals(0, idle.frame(124 * SECOND, true));
    }

    @Test
    void boundMouseButtonDoesNotReleaseOrDragIntoTheEditor() {
        var idle = new GraphIdleSession(0);
        assertTrue(idle.mousePressed(3, SECOND, true));
        assertTrue(idle.mouseDragged(3, SECOND));
        assertTrue(idle.mouseReleased(3, SECOND));
        assertEquals(0, idle.frame(SECOND, true));
        assertTrue(idle.mousePressed(3, 2 * SECOND, true));
        assertTrue(idle.mouseReleased(3, 2 * SECOND));
        assertEquals(-1, idle.frame(2 * SECOND, true));
    }

    @Test
    void shortcutDoesNotInterruptAHeldEditorDrag() {
        var idle = new GraphIdleSession(0);
        assertFalse(idle.mousePressed(0, SECOND));
        assertTrue(idle.keyPressed(65, 2 * SECOND, true));
        assertTrue(idle.keyReleased(65, 2 * SECOND));
        assertEquals(-1, idle.frame(2 * SECOND, true));
        assertFalse(idle.mouseReleased(0, 3 * SECOND));
        assertEquals(-1, idle.frame(3 * SECOND, true));
    }

    @Test
    void wakingByClickCannotDragOrReleaseIntoTheEditor() {
        var idle = new GraphIdleSession(0);
        assertEquals(0, idle.frame(120 * SECOND, true));
        assertTrue(idle.mousePressed(0, 121 * SECOND));
        assertEquals(-1, idle.frame(121 * SECOND, true));
        assertTrue(idle.mouseMoved(122 * SECOND));
        assertTrue(idle.mouseDragged(0, 122 * SECOND));
        assertTrue(idle.mouseReleased(0, 123 * SECOND));
        assertFalse(idle.mousePressed(0, 124 * SECOND));
        assertFalse(idle.mouseDragged(0, 125 * SECOND));
        assertEquals(-1, idle.frame(300 * SECOND, true), "do not interrupt a held mouse gesture");
        assertFalse(idle.mouseReleased(0, 301 * SECOND));
        assertEquals(0, idle.frame(421 * SECOND, true));
    }

    @Test
    void mouseMotionWakesWithoutSwallowingTheNextClick() {
        var idle = new GraphIdleSession(0);
        assertEquals(0, idle.frame(120 * SECOND, true));
        assertTrue(idle.mouseMoved(121 * SECOND));
        assertFalse(idle.mousePressed(0, 121 * SECOND));
    }

    @Test
    void displayLayoutAndReopeningStartAFreshCountdown() {
        var idle = new GraphIdleSession(0);
        assertEquals(-1, idle.frame(160 * SECOND, false));
        assertEquals(-1, idle.frame(161 * SECOND, true));
        assertEquals(0, idle.frame(280 * SECOND, true));
        idle.reset(281 * SECOND);
        assertEquals(-1, idle.frame(400 * SECOND, true));
        assertEquals(0, idle.frame(401 * SECOND, true));
    }
}
