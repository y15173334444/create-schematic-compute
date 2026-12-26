package io.github.y15173334444.create_schematic_compute.client;

import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** 准星抓取、相对朝向与位姿流。 / Crosshair placement, local rotation and pose streaming. */
class ArPanelDragTest {
    private static final double EPS = 1e-6;
    private static final Vector3d EYE = new Vector3d();
    private static final Vector3f LOOK = new Vector3f(0, 0, -1);
    private static final Vector3d CENTER = new Vector3d(0, 0, -3);

    private static ArPanelDrag held() {
        var drag = new ArPanelDrag();
        assertTrue(drag.begin(EYE, LOOK, CENTER, new Quaternionf(), 0));
        return drag;
    }

    private static void aim(ArPanelDrag drag, double scroll, boolean fine, double limit) {
        assertTrue(drag.update(EYE, LOOK, scroll, fine, limit, point -> true));
    }

    private static void assertDirection(Vector3f expected, Vector3f actual) {
        assertEquals(expected.x, actual.x, EPS);
        assertEquals(expected.y, actual.y, EPS);
        assertEquals(expected.z, actual.z, EPS);
    }

    private static Vector3f normal(ArPanelDrag drag) {
        return drag.orientation().transform(new Vector3f(0, 0, 1));
    }

    @Test
    void preserveOriginalPoseUntilFirstValidTargetThenCentreAtOriginalDistance() {
        var drag = new ArPanelDrag();
        var initial = new Quaternionf().rotateZ(0.6f);
        assertTrue(drag.begin(EYE, LOOK, new Vector3d(4, 0, -3), initial, 0));
        assertTrue(drag.active());
        assertEquals(5, drag.depth(), EPS);
        assertFalse(drag.update(EYE, LOOK, 1, false, 16, point -> false));
        assertEquals(4, drag.x(), EPS);
        assertEquals(-3, drag.z(), EPS);
        assertEquals(1, Math.abs(initial.dot(drag.orientation())), EPS);
        assertFalse(drag.pollStream(0));
        aim(drag, 0, false, 16);
        assertEquals(0, drag.x(), EPS);
        assertEquals(-5, drag.z(), EPS);
        assertDirection(new Vector3f(0, 1, 0), drag.orientation().transform(new Vector3f(0, 1, 0)));
        assertTrue(drag.pollStream(1));
    }

    @Test
    void followsTheMovingEyeThroughTurnsAndFacesTheCamera() {
        var drag = held();
        var eye = new Vector3d(1, 2, 3);
        for (var look : new Vector3f[]{new Vector3f(1, 0, 0), new Vector3f(0, 1, 0),
                new Vector3f(-3, -4, 1), new Vector3f(0, 0, 1)}) {
            assertTrue(drag.update(eye, look, 0, false, 16, point -> true));
            var offset = new Vector3d(drag.x(), drag.y(), drag.z()).sub(eye);
            assertEquals(3, offset.length(), EPS);
            assertEquals(0, offset.normalize().distance(new Vector3d(look).normalize()), EPS);
            assertDirection(new Vector3f(look).normalize().negate(), normal(drag));
        }
    }

    @Test
    void wheelStepsAreFractionalAndClamped() {
        var drag = held();
        aim(drag, 1, false, 16);
        assertEquals(2.5, drag.depth(), EPS);
        aim(drag, -3, true, 16);
        assertEquals(2.8, drag.depth(), EPS);
        aim(drag, .5, true, 16);
        assertEquals(2.75, drag.depth(), EPS);
        aim(drag, 100, false, 16);
        assertEquals(1, drag.depth(), EPS);
        aim(drag, -14, false, 16);
        assertTrue(drag.pollStream(0));
        aim(drag, -100, false, 30);
        assertEquals(16, drag.depth(), EPS);
        assertEquals(-16, drag.z(), EPS);
    }

    @Test
    void occlusionIsTemporaryUntilTheWheelAdjustsFromTheDisplayedDistance() {
        var drag = held();
        aim(drag, 0, false, 1.75);
        assertEquals(1.75, drag.depth(), EPS);
        aim(drag, 0, false, 16);
        assertEquals(3, drag.depth(), EPS);
        aim(drag, 0, false, 1.75);
        aim(drag, 1, true, 1.75);
        assertEquals(1.65, drag.depth(), EPS);
        aim(drag, 0, false, 16);
        assertEquals(1.65, drag.depth(), EPS);
    }

    @Test
    void manualAnglesAreLocalBoundedAndResettable() {
        var drag = held();
        drag.rotate(30, 0);
        aim(drag, 0, false, 16);
        assertDirection(new Vector3f(-.5f, 0, (float) Math.sqrt(.75)), normal(drag));
        // 转身后仍相对镜头偏转 30°。 / Keep the same relative 30° tilt after turning.
        var side = new Vector3f(1, 0, 0);
        assertTrue(drag.update(EYE, side, 0, false, 16, point -> true));
        assertEquals(-Math.sqrt(.75), normal(drag).dot(side), EPS);
        drag.rotate(500, -500);
        assertTrue(drag.update(EYE, side, 0, false, 16, point -> true));
        assertTrue(normal(drag).dot(side) < 0);
        drag.resetRotation();
        assertTrue(drag.update(EYE, side, 0, false, 16, point -> true));
        assertDirection(new Vector3f(-1, 0, 0), normal(drag));
        drag.rotate(0, 30);
        aim(drag, 0, false, 16);
        assertDirection(new Vector3f(0, -.5f, (float) Math.sqrt(.75)), normal(drag));
    }

    @Test
    void invalidInputsNeverPoisonTheLastAcceptedPose() {
        var drag = new ArPanelDrag();
        var invalidEye = new Vector3d(Double.NaN, 0, 0);
        assertFalse(drag.begin(invalidEye, LOOK, CENTER, new Quaternionf(), 0));
        assertFalse(drag.begin(EYE, new Vector3f(), CENTER, new Quaternionf(), 0));
        assertFalse(drag.begin(EYE, LOOK, new Vector3d(0, 0, 3), new Quaternionf(), 0));
        assertFalse(drag.begin(EYE, LOOK, CENTER, new Quaternionf(0, 0, 0, 0), 0));
        assertFalse(drag.active());

        assertTrue(drag.begin(EYE, LOOK, CENTER, new Quaternionf(), 0));
        assertFalse(drag.update(invalidEye, LOOK, 1, false, 16, point -> true));
        assertFalse(drag.update(EYE, new Vector3f(), -1, false, 16, point -> true));
        assertFalse(drag.update(EYE, LOOK, -1, false, Double.NaN, point -> true));
        drag.rotate(Double.POSITIVE_INFINITY, 0);
        aim(drag, Double.NaN, false, 16);
        assertEquals(3, drag.depth(), EPS);
        assertDirection(new Vector3f(0, 0, 1), normal(drag));
    }

    @Test
    void quickTurnsAreBoundedByTheLastPacketEvenBetweenFrames() {
        var drag = new ArPanelDrag();
        var side = new Vector3f(1, 0, 0);
        assertTrue(drag.begin(EYE, LOOK, new Vector3d(0, 0, -10), new Quaternionf(), 0));
        assertFalse(drag.update(EYE, side, 0, false, 16, point -> true));
        assertFalse(drag.pollStream(0));
        aim(drag, 0, false, 16);
        assertTrue(drag.pollStream(0));

        // 中间帧已预测但还没发出。直接转满 90° 会从上包跨过 12 格。
        // The intermediate frame is still local. A full 90° turn would jump over 12 blocks from the last packet.
        assertTrue(drag.update(EYE, new Vector3f(3, 0, -4), 0, false, 16, point -> true));
        assertFalse(drag.pollStream(99));
        assertFalse(drag.update(EYE, side, 0, false, 16, point -> true));
        assertEquals(6, drag.x(), EPS);
        assertEquals(-8, drag.z(), EPS);
        assertTrue(drag.pollStream(100));
        assertTrue(drag.update(EYE, side, 0, false, 16, point -> true));
        assertEquals(10, drag.x(), EPS);
    }

    @Test
    void onlyChangedPosesStreamIncludingPureRotationAndPendingMoves() {
        var drag = held();
        aim(drag, 0, false, 16);
        assertTrue(drag.pollStream(0));
        aim(drag, 0, false, 16);
        assertFalse(drag.pollStream(100));
        drag.rotate(0, 10);
        aim(drag, 0, false, 16);
        assertTrue(drag.pollStream(101));
        aim(drag, 1, false, 16);
        assertFalse(drag.pollStream(200));
        aim(drag, 0, false, 16);
        assertTrue(drag.pollStream(201));
        assertFalse(drag.pollStream(700));
        assertFalse(drag.leaseDue(700));
        assertTrue(drag.leaseDue(701));
        assertFalse(drag.leaseDue(1200));
        assertTrue(drag.leaseDue(1201));
    }

    @Test
    void droppingStopsUpdatesAndASecondGrabStartsFresh() {
        var drag = held();
        drag.rotate(25, 0);
        aim(drag, 1, false, 16);
        assertTrue(drag.pollStream(0));
        drag.end();
        assertFalse(drag.active());
        assertFalse(drag.update(EYE, LOOK, 1, false, 16, point -> true));
        assertEquals(2.5, drag.depth(), EPS);
        assertFalse(drag.pollStream(500));
        assertFalse(drag.leaseDue(500));
        assertTrue(drag.begin(EYE, LOOK, CENTER, new Quaternionf(), 501));
        aim(drag, 0, false, 16);
        assertEquals(3, drag.depth(), EPS);
        assertDirection(new Vector3f(0, 0, 1), normal(drag));
        assertTrue(drag.pollStream(501));
    }
}
