package io.github.y15173334444.create_schematic_compute.client;

import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * AR 图面板头栏拖动控制器的输入契约：抓取偏移不变、斜视首帧不跳、相机平面内移动、滚轮调深度、
 * ~100ms 流包节流、按住不动时低频续租。
 * Input contract of the AR panel's header-drag controller: the grab offset is preserved, an
 * oblique grab does not jump on the first frame, movement stays in the camera plane, the wheel
 * changes the depth, the stream paces at ~100 ms, and holding still renews the lease.
 */
class ArPanelDragTest {

    private static final double EPS = 1e-6;
    private static final Vector3f EYE = new Vector3f(0, 0, 0);
    private static final Vector3f LOOK = new Vector3f(0, 0, -1);
    private static final Vector3f CENTER = new Vector3f(0, 0, -3);

    private static Vector3f toward(double x, double y, double z) {
        return new Vector3f((float) x, (float) y, (float) z).normalize();
    }

    @Test
    void grabKeepsTheOffsetSoTheFirstMoveDoesNotJump() {
        ArPanelDrag d = new ArPanelDrag();
        // 抓取点在面板中心右 0.5、上 0.2：偏移 = 中心 − 抓取点
        // Grab 0.5 right / 0.2 up of the centre: offset = centre − grab point.
        assertTrue(d.begin(EYE, LOOK, CENTER, new Vector3f(0.5f, 0.2f, -3f), 0));
        assertTrue(d.active());
        assertEquals(3.0, d.depth(), EPS);

        // 指针没动：面板中心不动 / pointer unchanged: the centre stays put
        d.update(EYE, toward(0.5, 0.2, -3));
        assertEquals(0, d.x(), EPS);
        assertEquals(0, d.y(), EPS);
        assertEquals(-3, d.z(), EPS);

        // 指针右移 0.5：中心跟着右移 0.5，深度不变
        // Pointer moves 0.5 right: the centre follows by 0.5, depth unchanged.
        d.update(EYE, toward(1.0, 0.2, -3));
        assertEquals(0.5, d.x(), EPS);
        assertEquals(0, d.y(), EPS);
        assertEquals(-3, d.z(), EPS, "movement stays in the camera plane");
        assertEquals(3.0, d.depth(), EPS);
    }

    @Test
    void obliqueGrabDoesNotJumpOnTheFirstFrame() {
        // 斜视：抓点深度 2.8，面板中心深度 3（中心在抓点的右下方）。拖动平面必须取抓点的深度，
        // 首帧指针未动时中心才能原样不动。
        // Oblique view: the grab point's depth is 2.8, the centre's 3 (the centre sits right /
        // below the grab point). The drag plane must take the grab point's depth so an unmoved
        // pointer leaves the centre exactly where it was on the first frame.
        Vector3f center = new Vector3f(2, 0, -3);
        Vector3f grab = new Vector3f(2.3f, 0.1f, -2.8f);
        ArPanelDrag d = new ArPanelDrag();
        assertTrue(d.begin(EYE, LOOK, center, grab, 0));
        assertEquals(2.8, d.depth(), EPS, "the plane sits at the grab point's depth");
        d.update(EYE, toward(2.3, 0.1, -2.8));
        assertEquals(2, d.x(), EPS, "no jump on the first frame");
        assertEquals(0, d.y(), EPS);
        assertEquals(-3, d.z(), EPS);

        // 对照：若平面取中心深度 3，同一条射线落在 (2.464, 0.107, −3)，加上偏移后首帧跳 0.164
        // Contrast: with the plane at the centre's depth 3 the same ray lands at
        // (2.464, 0.107, −3); plus the offset the first frame would jump by 0.164.
        Vector3f wrongHit = new Vector3f(toward(2.3, 0.1, -2.8)).mul(3f / toward(2.3, 0.1, -2.8).z * -1f);
        double jump = wrongHit.x + (center.x - grab.x) - center.x;
        assertEquals(0.164, jump, 0.01, "the centre-depth form would jump");
    }

    @Test
    void wheelChangesDepthPerNotchAlongTheCameraAxis() {
        ArPanelDrag d = new ArPanelDrag();
        d.begin(EYE, LOOK, CENTER, CENTER, 0);
        // 上滚一格：拉近 0.5 / one notch up: 0.5 closer
        d.wheel(1);
        assertEquals(2.5, d.depth(), EPS);
        d.update(EYE, LOOK);
        assertEquals(-2.5, d.z(), EPS, "target re-seats on the new plane");
        // 下滚三格：推远 1.5 / three notches down: 1.5 farther
        d.wheel(-3);
        assertEquals(4.0, d.depth(), EPS);
        d.update(EYE, LOOK);
        assertEquals(-4.0, d.z(), EPS);
    }

    @Test
    void wheelDepthIsClamped() {
        ArPanelDrag d = new ArPanelDrag();
        d.begin(EYE, LOOK, CENTER, CENTER, 0);
        for (int i = 0; i < 100; i++) d.wheel(1);
        assertEquals(ArPanelDrag.MIN_DEPTH, d.depth(), EPS, "cannot pull into the eye");
        for (int i = 0; i < 100; i++) d.wheel(-1);
        assertEquals(ArPanelDrag.MAX_DEPTH, d.depth(), EPS, "cannot push away unbounded");
        d.wheel(Double.NaN);
        d.wheel(0);
        assertEquals(ArPanelDrag.MAX_DEPTH, d.depth(), EPS, "NaN / zero are inert");
    }

    @Test
    void planeFollowsTheEyeSoDepthStaysEyeRelative() {
        // 乘具 / 重力移动眼位：平面随眼位走，深度仍相对眼睛
        // Riding or falling moves the eye: the plane follows it, depth stays eye-relative.
        ArPanelDrag d = new ArPanelDrag();
        d.begin(EYE, LOOK, CENTER, CENTER, 0);
        d.update(new Vector3f(1, 2, 0), LOOK);
        assertEquals(1, d.x(), EPS);
        assertEquals(2, d.y(), EPS);
        assertEquals(-3, d.z(), EPS);
    }

    @Test
    void panelBehindTheEyeCannotBeGrabbed() {
        ArPanelDrag d = new ArPanelDrag();
        assertFalse(d.begin(EYE, LOOK, new Vector3f(0, 0, 3), new Vector3f(0, 0, 3), 0));
        assertFalse(d.active());
        assertFalse(d.begin(EYE, new Vector3f(0, 0, 0), CENTER, CENTER, 0), "degenerate look");
        // 射线平行于平面 / 朝后：目标不动 / ray parallel to / facing away from the plane: no move
        d.begin(EYE, LOOK, CENTER, CENTER, 0);
        d.update(EYE, new Vector3f(1, 0, 0));
        d.update(EYE, new Vector3f(0, 0, 1));
        assertEquals(0, d.x(), EPS);
        assertEquals(-3, d.z(), EPS);
    }

    @Test
    void streamPacesAtHundredMilliseconds() {
        ArPanelDrag d = new ArPanelDrag();
        d.begin(EYE, LOOK, CENTER, CENTER, 1000);
        assertTrue(d.pollStream(1000), "first packet at once");
        assertFalse(d.pollStream(1050));
        assertFalse(d.pollStream(1099));
        assertTrue(d.pollStream(1100), "100 ms later");
        assertFalse(d.pollStream(1150));
        assertTrue(d.pollStream(1200));
    }

    @Test
    void leaseRenewsWhileHeldStill() {
        // 按住不动：没有流包，但每 500ms 续租一次，服务端所有权（1.5s 失效）不掉
        // Held still: no stream packets, yet the lease renews every 500 ms so the server-side
        // claim (1.5 s) never lapses.
        ArPanelDrag d = new ArPanelDrag();
        d.begin(EYE, LOOK, CENTER, CENTER, 0);
        assertFalse(d.leaseDue(0));
        assertFalse(d.leaseDue(499));
        assertTrue(d.leaseDue(500), "renew at 500 ms");
        assertFalse(d.leaseDue(999));
        assertTrue(d.leaseDue(1000), "and every 500 ms after");
    }

    @Test
    void aStreamPacketPostponesTheLease() {
        ArPanelDrag d = new ArPanelDrag();
        d.begin(EYE, LOOK, CENTER, CENTER, 0);
        assertTrue(d.pollStream(400));
        assertFalse(d.leaseDue(899), "the lease counts from the latest packet of any kind");
        assertTrue(d.leaseDue(900));
    }

    @Test
    void endingTheDragStopsUpdatesStreamingAndLease() {
        ArPanelDrag d = new ArPanelDrag();
        d.begin(EYE, LOOK, CENTER, CENTER, 0);
        d.update(EYE, toward(1, 0, -3));
        double x = d.x();
        d.end();
        assertFalse(d.active());
        d.update(EYE, toward(2, 0, -3));
        d.wheel(5);
        assertEquals(x, d.x(), EPS, "no movement after release");
        assertEquals(3.0, d.depth(), EPS, "no depth change after release");
        assertFalse(d.pollStream(5000), "no packets after release");
        assertFalse(d.leaseDue(5000), "no lease after release");
    }
}
