package io.github.y15173334444.create_schematic_compute.client.renderer;

import io.github.y15173334444.create_schematic_compute.compat.ArPanelSableMath.WorldPose;
import org.joml.Quaternionf;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * AR 图面板显示位姿跟踪器：预测位姿与原版实体位置分开，放置等确认，被拒后滑回。
 * The AR panel's display-pose tracker: the prediction stays apart from the vanilla entity
 * position, holds until confirmed and glides back on refusal.
 */
class ArPanelPoseTrackerTest {

    private static final double EPS = 1e-9;

    @Test
    void displayFollowsAuthorityWithoutTouchingIt() {
        ArPanelPoseTracker t = new ArPanelPoseTracker();
        double ax = 0, ay = 64, az = 0;            // 实体位置（权威）/ the entity position (authority)
        assertEquals(ax, t.x(ax), EPS, "no packet yet: display = entity");

        // 权威位到达（相对位移包以实体位置为基准）：显示从原位平滑追上，实体位置本身不被改写
        // An authoritative position arrived (relative packets stack on the entity position):
        // the display glides from where it was; the entity position itself is never rewritten.
        double ox = t.x(ax);
        ax = 4;                                    // 原版 lerpTo 已落到实体上 / vanilla lerpTo landed it
        t.onAuthority(ox, ay, az, ax, ay, az);
        assertEquals(ox, t.x(ax), EPS, "continuity: the display does not snap");
        t.advance();
        assertTrue(t.x(ax) < ax && t.x(ax) > ox, "and moves toward the authority");
        int frames = 0;
        while (t.x(ax) != ax && frames < 20) {
            t.advance();
            frames++;
        }
        assertEquals(ax, t.x(ax), EPS, "converges on the authority");
        assertTrue(frames <= 9, "within nine frames, took " + frames);
    }

    @Test
    void predictionKeepsTheDisplayWhileAuthorityKeepsLanding() {
        ArPanelPoseTracker t = new ArPanelPoseTracker();
        double ax = 0, ay = 64, az = 0;
        t.predict(10, 64, -2);
        assertTrue(t.predicting());
        assertEquals(10, t.x(ax), EPS, "display = prediction");

        // 拖动中服务端接受了两包流：实体位置照常前进，显示位不受牵动
        // Mid-drag the server accepted two stream packets: the entity position moves on as
        // usual; the display is untouched.
        ax = 3;
        t.onAuthority(10, 64, -2, ax, ay, az);
        ax = 7;
        t.onAuthority(10, 64, -2, ax, ay, az);
        assertEquals(7, ax, EPS, "latest authority kept on the entity");
        t.advance();
        assertEquals(10, t.x(ax), EPS, "display still the prediction");
        t.predict(11, 64.5, -2.5);
        assertEquals(11, t.x(ax), EPS);
    }

    @Test
    void endingThePredictionGlidesBackToTheLatestAuthority() {
        // 最终落点被拒：实体位置停在最后一个合法位（权威），显示从预测位滑回它
        // The final target was refused: the entity position stays at the last legal position
        // (the authority) and the display glides back to it from the prediction.
        ArPanelPoseTracker t = new ArPanelPoseTracker();
        double ax = 0, ay = 64, az = 0;
        t.predict(0, 64, 0);
        ax = 6;
        t.onAuthority(0, 64, 0, ax, ay, az);
        t.predict(9, 64, 0);                        // 被拒的预测位 / the refused prediction
        t.endPrediction(ax, ay, az);
        assertFalse(t.predicting());
        assertEquals(9, t.x(ax), EPS, "continuity at release");
        t.advance();
        assertTrue(t.x(ax) < 9 && t.x(ax) > ax, "glides back toward the authority");
        for (int i = 0; i < 12; i++) t.advance();
        assertEquals(ax, t.x(ax), EPS, "and keeps following the vanilla sync");
        // 之后的权威位照常 / later authority applies as usual
        ax = 6.5;
        t.onAuthority(6, 64, 0, ax, ay, az);
        t.advance();
        assertTrue(t.x(ax) > 6 && t.x(ax) < ax);
    }

    @Test
    void endingWithoutAPredictionIsInert() {
        ArPanelPoseTracker t = new ArPanelPoseTracker();
        t.endPrediction(1, 2, 3);
        assertFalse(t.predicting());
        assertEquals(1, t.x(1), EPS);
    }

    @Test
    void placementWaitsForBothPositionAndRotationAndSurvivesLateVanillaSync() {
        var t = new ArPanelPoseTracker();
        var original = new Quaternionf();
        var rolled = new Quaternionf().rotateZ(0.65f);
        t.predict(8, 70, -2, rolled);
        t.awaitPlacement(0);

        // 松手后到达的 MOVE 和旧解锚包都不能把面板拉回。 / Ignore delayed MOVE and detach updates.
        t.onAuthority(8, 70, -2, 6, 69, -1);
        t.onAuthorityPose(6, 69, -1, rolled, original, false);
        t.onAuthorityPose(8, 70, -2, original, original, false);
        assertTrue(t.predicting());
        for (int i = 0; i < 100; i++) t.advance();
        assertEquals(8, t.x(6), EPS);
        assertEquals(70, t.y(69), EPS);
        assertEquals(-2, t.z(-1), EPS);
        assertTrue(Math.abs(t.orientation(original).dot(rolled)) > .999999f);

        // 完整确认先到，原版坐标可能要到下一次实体同步才更新。 / Confirmation can beat vanilla tracking.
        var opposite = new Quaternionf(-rolled.x, -rolled.y, -rolled.z, -rolled.w);
        t.onAuthorityPose(8, 70, -2, opposite, original, false);
        assertFalse(t.predicting());
        assertFalse(t.holdPlacement(ArPanelPoseTracker.PLACEMENT_WAIT_NS, 6, 69, -1, original));
        for (int i = 0; i < 100; i++) t.advance();
        assertEquals(8, t.x(6), EPS);
        assertEquals(70, t.y(69), EPS);
        assertEquals(-2, t.z(-1), EPS);
        assertTrue(Math.abs(t.orientation(original).dot(rolled)) > .999999f);
        t.onAuthority(8, 70, -2, 8, 70, -2);
        t.advance();
        assertEquals(8, t.x(8), EPS);
    }

    @Test
    void laggingVanillaMovementCannotDisplaceAConfirmedPoseDuringHandoff() {
        var t = new ArPanelPoseTracker();
        var q = new Quaternionf();
        t.predict(8, 70, -2, q);
        t.awaitPlacement(0);
        t.onAuthorityPose(8, 70, -2, q, q, false);
        t.onAuthority(8, 70, -2, 6, 69, -1);
        for (int i = 0; i < 20; i++) t.advance();
        assertEquals(8, t.x(6), EPS);
        t.onAuthority(8, 70, -2, 8, 70, -2);
        for (int i = 0; i < 20; i++) t.advance();
        assertEquals(8, t.x(8), EPS);
        t.onAuthority(8, 70, -2, 9, 70, -2);
        t.advance();
        assertTrue(t.x(9) > 8);
    }

    @Test
    void unconfirmedPlacementTimesOutOnceAndGlidesToLatestPose() {
        var t = new ArPanelPoseTracker();
        var original = new Quaternionf();
        var rolled = new Quaternionf().rotateZ(1.2f);
        t.predict(9, 64, 0, rolled);
        t.awaitPlacement(100);
        long deadline = 100 + ArPanelPoseTracker.PLACEMENT_WAIT_NS;
        assertTrue(t.holdPlacement(deadline - 1, 5, 64, 0, original));
        assertEquals(9, t.x(5), EPS);
        assertFalse(t.holdPlacement(deadline, 6, 64, 0, original));
        assertFalse(t.predicting());
        t.advance();
        assertTrue(t.x(6) < 9 && t.x(6) > 6);
        float angle = t.orientation(original).angle();
        assertTrue(angle > 0 && angle < rolled.angle());
        for (int i = 0; i < 10; i++) t.advance();
        assertEquals(6, t.x(6), EPS);
        assertEquals(0, t.orientation(original).angle(), EPS);
    }

    @Test
    void regrabCancelAndResummonOverrideThePendingPlacement() {
        var t = new ArPanelPoseTracker();
        var q = new Quaternionf().rotateZ(.7f);
        t.predict(8, 64, 0, q);
        t.awaitPlacement(0);
        t.predict(9, 64, 0, q);
        t.onAuthorityPose(8, 64, 0, q, q, false);
        assertFalse(t.holdPlacement(ArPanelPoseTracker.PLACEMENT_WAIT_NS, 8, 64, 0, q));
        assertTrue(t.predicting());
        assertEquals(9, t.x(8), EPS);
        t.awaitPlacement(200);
        t.endPrediction(8, 64, 0, q);
        assertFalse(t.awaitingPlacement());
        assertFalse(t.predicting());

        t.predict(10, 64, 0, q);
        t.awaitPlacement(300);
        t.onAuthorityPose(-50, 67, 0, new Quaternionf(), q, true);
        assertFalse(t.awaitingPlacement());
        assertFalse(t.predicting());
        assertEquals(-50, t.x(8), EPS);
        // 原地转动不会触发 lerpTo，朝向更新仍须接手。 / A turn in place need not trigger lerpTo.
        t.onAuthorityOrientation(q);
        t.advance();
        assertEquals(-50, t.x(8), EPS);
        assertTrue(Math.abs(t.orientation(new Quaternionf()).dot(q)) > .999999f);
    }

    @Test
    void freshAnchorTakesOverFromConfirmedPlacementWithoutFollowingTheOldOne() {
        var t = new ArPanelPoseTracker();
        var q = new Quaternionf().rotateZ(1.2f);
        t.followSubLevel(new WorldPose(2, 64, 0, q));
        t.advance();
        t.predict(8, 64, 0, q);
        t.awaitPlacement(0);
        t.onAuthorityPose(8, 64, 0, q, q, false);
        assertFalse(t.followingSubLevel());
        assertEquals(8, t.x(2), EPS);
        t.followSubLevel(new WorldPose(8.25, 64, 0, q));
        t.advance();
        assertFalse(t.awaitingPlacement());
        assertEquals(8.25, t.x(2), EPS);
    }
}
