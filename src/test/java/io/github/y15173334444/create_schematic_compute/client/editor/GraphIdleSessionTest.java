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

    @Test
    void wakingStartsADipToBlackFadeThatRevealsTheEditor() {
        var idle = new GraphIdleSession(0);
        assertNull(idle.wakeFade(120 * SECOND));
        assertEquals(0, idle.frame(120 * SECOND, true));
        assertTrue(idle.mousePressed(0, 121 * SECOND));               // 唤醒
        var midDip = idle.wakeFade(121 * SECOND + 125_000_000L);      // phase A 中段
        assertNotNull(midDip);
        assertTrue(midDip.overShowcase());
        assertEquals(0.5, midDip.alpha(), 0.02);
        assertEquals(1.125, midDip.showcaseSeconds(), 0.01);          // 演示秒数继续走
        var reveal = idle.wakeFade(121 * SECOND + 250_000_000L);      // phase B 起点，全黑
        assertNotNull(reveal);
        assertFalse(reveal.overShowcase());
        assertEquals(1, reveal.alpha(), 0.02);
        assertEquals(-1, reveal.showcaseSeconds());
        assertEquals(1 - 25_000_000L / 300_000_000.0, idle.wakeFade(121 * SECOND + 275_000_000L).alpha(), 0.02);
        assertNull(idle.wakeFade(121 * SECOND + 551_000_000L));       // 0.55s 淡出结束
        assertNull(idle.wakeFade(400 * SECOND));
    }

    @Test
    void inputsDuringTheFadeFollowTheOriginalSchedule() {
        var idle = new GraphIdleSession(0);
        assertEquals(0, idle.frame(120 * SECOND, true));
        assertTrue(idle.mouseMoved(121 * SECOND));                    // 唤醒（鼠标移动）
        idle.mousePressed(0, 121 * SECOND + 100_000_000L);            // 淡出期输入照常直通
        idle.mouseReleased(0, 121 * SECOND + 150_000_000L);
        var fade = idle.wakeFade(121 * SECOND + 350_000_000L);
        assertNotNull(fade);
        assertFalse(fade.overShowcase());
        assertEquals(1 - 100_000_000L / 300_000_000.0, fade.alpha(), 0.02);  // 淡出未被重启
    }

    @Test
    void togglingDuringTheFadeDoesNotReEnterTheShowcase() {
        var idle = new GraphIdleSession(0);
        assertEquals(0, idle.frame(120 * SECOND, true));
        assertTrue(idle.keyPressed(65, 121 * SECOND, true));          // toggle 唤醒
        assertTrue(idle.keyPressed(66, 121 * SECOND + 150_000_000L, true));  // 淡出内再 toggle
        assertEquals(-1, idle.frame(121 * SECOND + 200_000_000L, true));     // 不重进演示
        var fade = idle.wakeFade(121 * SECOND + 200_000_000L);
        assertNotNull(fade);
        // +0.2s 仍在压黑段（dip=0.25s）且按原时刻表走 alpha=0.8——若 +0.15s 的 toggle
        // 重启了淡出，此处会是 0.2。 / At +0.2s we are still dipping (dip=0.25s) on the
        // ORIGINAL schedule, alpha=0.8 — a fade restarted by the +0.15s toggle would read 0.2.
        assertTrue(fade.overShowcase());
        assertEquals(0.8, fade.alpha(), 0.02);
        assertEquals(1 - 50_000_000L / 300_000_000.0, idle.wakeFade(121 * SECOND + 300_000_000L).alpha(), 0.02);
        // 淡出结束后松键再 toggle 仍可再次进入（未释放的消费键会抑制进入，既有语义）。
        // After the fade, releasing and re-toggling re-enters (unreleased consumed keys
        // suppress entry, pre-existing semantics).
        assertTrue(idle.keyReleased(65, 121 * SECOND + 600_000_000L));
        assertTrue(idle.keyReleased(66, 121 * SECOND + 600_000_000L));
        assertTrue(idle.keyPressed(66, 121 * SECOND + 600_000_000L, true));
        assertTrue(idle.keyReleased(66, 121 * SECOND + 600_000_000L));
        assertEquals(0, idle.frame(121 * SECOND + 600_000_000L, true));
    }
}
