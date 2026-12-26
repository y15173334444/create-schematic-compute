package io.github.y15173334444.create_schematic_compute.client.renderer;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * AR 图面板位姿平滑器：0.12/帧 smoothstep 收敛，目标变化时从当前显示位接续，无跳变。
 * The AR panel pose smoother: 0.12-per-frame smoothstep convergence; a changed target
 * continues from the displayed position without a jump.
 */
class ArPanelSmootherTest {

    @Test
    void convergesWithinNineFrames() {
        // 收敛时长（≈140ms@60fps）> 100ms 同步间隔：每个同步窗内不会先滑完再驻停
        // Convergence (≈140 ms at 60 fps) outlasts the 100 ms sync interval: the glide never
        // finishes and holds inside a window.
        ArPanelSmoother s = new ArPanelSmoother();
        s.retarget(0, 64, 0, 10, 64, -5);
        assertTrue(s.active());
        int frames = 0;
        while (s.advance()) frames++;
        assertEquals(9, frames, "1 / 0.12 = 8.33 → 9 frames");
        assertEquals(10, s.curX(), 0.0);
        assertEquals(64, s.curY(), 0.0);
        assertEquals(-5, s.curZ(), 0.0);
        assertFalse(s.active());
        assertFalse(s.advance(), "no movement once converged");
    }

    @Test
    void approachesMonotonically() {
        ArPanelSmoother s = new ArPanelSmoother();
        s.retarget(0, 0, 0, 8, 0, 0);
        double prev = 0;
        for (int i = 0; i < 9; i++) {
            s.advance();
            assertTrue(s.curX() > prev, "frame " + i);
            assertTrue(s.curX() <= 8, "never overshoots");
            prev = s.curX();
        }
    }

    @Test
    void retargetRestartsFromTheDisplayedPosition() {
        ArPanelSmoother s = new ArPanelSmoother();
        s.retarget(0, 0, 0, 10, 0, 0);
        s.advance();
        s.advance();
        s.advance();
        double shown = s.curX();
        assertTrue(shown > 0 && shown < 10);
        // 新目标到达：显示位不变（无跳变），随后朝新目标走
        // A new target arrives: the displayed position is unchanged (no jump), then glides on.
        s.retarget(shown, 0, 0, -4, 0, 0);
        assertEquals(shown, s.curX(), 0.0, "continuity at retarget");
        s.advance();
        assertTrue(s.curX() < shown, "moves toward the new target");
        assertTrue(s.curX() > shown - Math.abs(-4 - shown) * 0.05, "first step is small");
    }

    @Test
    void clearStopsTheGlide() {
        ArPanelSmoother s = new ArPanelSmoother();
        s.retarget(0, 0, 0, 10, 0, 0);
        s.advance();
        double x = s.curX();
        s.clear();
        assertFalse(s.active());
        assertFalse(s.advance());
        assertEquals(x, s.curX(), 0.0);
    }
}
