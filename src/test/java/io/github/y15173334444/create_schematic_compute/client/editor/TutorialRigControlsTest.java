package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Channel;
import io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Pose;
import org.junit.jupiter.api.Test;

import static io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Channel.*;
import static org.junit.jupiter.api.Assertions.*;

class TutorialRigControlsTest {
    @Test
    void snapshotsAreImmutableSparseAndBounded() {
        for (var key : Channel.values()) {
            var builder = Pose.builder().set(key, -Float.MAX_VALUE);
            var lo = builder.build();
            var hi = builder.set(key, Float.MAX_VALUE).build();
            assertEquals(key.min, lo.value(key));
            assertEquals(key.max, hi.value(key));
            assertEquals(1, hi.channels().size());
            assertTrue(lo.has(key));
            assertFalse(Pose.EMPTY.has(key));
            assertThrows(IllegalArgumentException.class, () -> builder.set(key, Float.NaN));
            assertThrows(IllegalArgumentException.class, () -> builder.set(key, Float.POSITIVE_INFINITY));
        }
        var pair = Pose.builder().blink(.4f).set(BLINK_RIGHT, 0).wings(.7f).folding(true).build();
        assertEquals(.4f, pair.value(BLINK_LEFT));
        assertEquals(0, pair.value(BLINK_RIGHT));
        assertTrue(pair.folding());
        assertEquals(.7f, pair.value(WING_RIGHT));
        assertThrows(UnsupportedOperationException.class, () -> pair.channels().clear());
    }

    @Test
    void humanInputOwnsTheFaceButCannotMoveTheWingsOrCrest() {
        var c = new StarryNightControls();
        c.setPose(Pose.builder().head(9, 8, 7).blink(1).set(JAW_OPEN, 1).set(CREST, .8f).wings(.3f).build());
        var live = Pose.builder().set(HEAD_YAW, -6).set(JAW_OPEN, 0).set(CREST, 0).wings(1).build();
        assertFalse(c.capture(Pose.EMPTY, 0, 1));
        assertFalse(c.capture(Pose.builder().wings(1).build(), 0, 1));
        assertTrue(c.capture(live, 5, 1));
        assertEquals(1, c.weight(JAW_OPEN));
        assertEquals(0, c.value(JAW_OPEN));
        assertEquals(0, c.value(BLINK_LEFT));
        assertEquals(0, c.value(HEAD_PITCH));
        assertEquals(-6, c.value(HEAD_YAW));
        assertEquals(.8f, c.value(CREST));
        assertEquals(.3f, c.value(WING_LEFT));
        c.stopCapture();
        assertEquals(9, c.value(HEAD_PITCH));
        assertTrue(c.capture(live, 0, 1));
        c.reset();
        for (var key : Channel.values()) assertEquals(0, c.weight(key));
    }

    @Test
    void staleOrUncertainPacketsNeverProlongCaptureAndPausedTimeDoesNotExpireIt() {
        var c = new StarryNightControls();
        var pose = Pose.builder().look(1, 1).build();
        assertTrue(c.capture(pose, 42, 1));
        c.tick(180);
        assertEquals(1, c.weight(LOOK_X));
        for (float confidence : new float[]{0, .49f, Float.NaN, Float.POSITIVE_INFINITY})
            assertFalse(c.capture(pose, 43, confidence));
        c.tick(160);
        assertFalse(c.capture(pose, 41, 1));
        assertFalse(c.capture(pose, 42, 1));
        c.tick(0);
        assertEquals(.5f, c.weight(LOOK_X));
        c.tick(Long.MAX_VALUE);
        assertEquals(0, c.weight(LOOK_X));
        assertTrue(c.capture(pose, 43, 1));
        assertEquals(0, c.weight(LOOK_X));
        c.tick(60);
        assertEquals(.5f, c.weight(LOOK_X));
        assertTrue(c.capture(pose, 44, 1));
        c.tick(60);
        assertEquals(1, c.weight(LOOK_X));
    }
}
