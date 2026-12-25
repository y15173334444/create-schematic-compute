package io.github.y15173334444.create_schematic_compute.client.editor;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** 动效时钟的契约：170ms ease-out cubic，前一半走完大半，未开始为 0、结束后恒为 1。
 *  The motion clock's contract: 170 ms ease-out cubic, most of the distance covered in the first
 *  half, 0 before the start and a flat 1 once over. */
class EditorSettingsMotionTest {

    @Test
    void progressEasesOutOver170ms() {
        assertEquals(0f, EditorSettingsMotion.progress(1000, 900), 0f);   // 未开始 / before the start
        assertEquals(0f, EditorSettingsMotion.progress(1000, 1000), 0f);
        assertEquals(0.875f, EditorSettingsMotion.progress(1000, 1085), 1e-4f); // 一半时间 = 87.5% / half the time, 87.5%
        assertEquals(1f, EditorSettingsMotion.progress(1000, 1170), 0f);
        assertEquals(1f, EditorSettingsMotion.progress(1000, 9999), 0f);
    }

    @Test
    void sidebarUsesTheSameCurveButSettlesOnClockRollback() {
        assertEquals(0, EditorSettingsMotion.flyoutOffset(1000, 999, 100));
        assertEquals(100, EditorSettingsMotion.flyoutOffset(1000, 1000, 100));
        assertEquals(13, EditorSettingsMotion.flyoutOffset(1000, 1085, 100)); // 12.5px 四舍五入 / round 12.5 px
        assertEquals(0, EditorSettingsMotion.flyoutOffset(1000, 1170, 100));
    }

    @Test
    void runningOnlyInsideTheWindow() {
        assertFalse(EditorSettingsMotion.running(-1, 0));
        assertTrue(EditorSettingsMotion.running(0, 0));
        assertTrue(EditorSettingsMotion.running(0, 169));
        assertFalse(EditorSettingsMotion.running(0, 170));
    }

    @Test
    void easingIsMonotonicAndFastEarly() {
        float previous = 0f;
        for (long t = 0; t <= EditorSettingsMotion.DURATION_MS; t += 10) {
            float p = EditorSettingsMotion.progress(0, t);
            assertTrue(p >= previous, "t=" + t);
            previous = p;
        }
        assertTrue(EditorSettingsMotion.progress(0, 85) > 0.8f);
    }

    @Test
    void lerpReachesBothEndpoints() {
        assertEquals(3, EditorSettingsMotion.lerp(3, 9, 0f));
        assertEquals(9, EditorSettingsMotion.lerp(3, 9, 1f));
        assertEquals(6, EditorSettingsMotion.lerp(3, 9, 0.5f));
        assertEquals(6f, EditorSettingsMotion.lerp(3f, 9f, 0.5f), 0f);
    }
}
