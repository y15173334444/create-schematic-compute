package io.github.y15173334444.create_schematic_compute.client.renderer;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * AR 图面板显示位姿跟踪器：预测位姿与原版实体位置分开，权威位置始终保留，释放 / 被拒时滑回。
 * The AR panel's display-pose tracker: the prediction stays apart from the vanilla entity
 * position, the authoritative position is always kept, and the display glides back on release
 * or refusal.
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
}
