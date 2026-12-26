package io.github.y15173334444.create_schematic_compute.client;

import io.github.y15173334444.create_schematic_compute.network.ArPanelViewPacket;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** 测试帧间调度，使用模拟时间，不依赖显示器或实际等待。
 *  Exercise the frame clock with simulated timestamps, independent of display or wall time. */
class ArPanelCadenceTest {
    private static final long SECOND = 1_000_000_000L;

    @Test
    void sustainedMotionTracksTheRequestedRateInsteadOfTheTickRate() {
        int rate = ArPanelViewPacket.UPDATES_PER_SECOND;
        assertEquals(24, rate);
        for (int fps : new int[]{12, 20, 24, 30, 50, 60, 75, 90, 120, 144, 165, 240}) {
            var clock = new ArPanelCadence();
            int count = 0;
            long start = Long.MAX_VALUE - 5 * SECOND;
            for (int frame = 0; frame < 60 * fps; frame++) {
                long now = start + frame * SECOND / fps;
                if (clock.due(now, rate)) count++;
                assertFalse(clock.due(now, rate), "duplicate render at " + frame);
            }
            assertEquals(60 * Math.min(rate, fps), count, "render rate " + fps);
        }
    }

    @Test
    void aStallSkipsMissedFramesAndRateChangesRefreshImmediately() {
        var clock = new ArPanelCadence();
        assertTrue(clock.due(0, 24));
        assertFalse(clock.due(40_000_000, 24));
        assertTrue(clock.due(300_000_000, 24));
        assertFalse(clock.due(300_000_001, 24));
        assertFalse(clock.due(341_000_000, 24));
        assertTrue(clock.due(342_000_000, 24));
        assertTrue(clock.due(343_000_000, 10));
        assertFalse(clock.due(442_999_999, 10));
        assertTrue(clock.due(443_000_000, 10));
        assertTrue(clock.due(444_000_000, 24));
        clock.reset();
        assertTrue(clock.due(444_000_000, 24));
        assertTrue(clock.due(60 * SECOND, 24));
        assertFalse(clock.due(60 * SECOND + 1, 24));
    }

    @Test
    void rendererAndTickFallbackCannotBothSpendAnUpdate() {
        var clock = new ArPanelCadence();
        int samples = 0;
        for (int i = 0; i < 60; i++) {
            long time = i * SECOND / 60;
            if (clock.due(time, 24)) samples++;
            if (i % 3 == 0 && clock.due(time, 24)) samples++;
        }
        assertEquals(24, samples);
        assertThrows(IllegalArgumentException.class, () -> clock.due(0, 0));
    }
}
