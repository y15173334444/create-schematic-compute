package io.github.y15173334444.create_schematic_compute.client;

import io.github.y15173334444.create_schematic_compute.client.renderer.ArPanelBasis;
import io.github.y15173334444.create_schematic_compute.client.renderer.ArPanelFrame.Ray;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** 局部遮挡与头栏抓点的行为回归。 / Partial occlusion and header-grab regressions. */
class ArPanelHitTest {
    private static final Vec3 EYE = new Vec3(20_480_000.125, 64.25, -20_480_000.375);
    private static final Vec3 CENTER = EYE.add(0, 0, -3);
    private static final ArPanelBasis.Basis BASIS = ArPanelBasis.fromQuaternion(new Quaternionf());

    private static Ray toward(float x, float y) {
        return new Ray(EYE, new Vector3f(x, y, -3).normalize());
    }

    private static ArPanelHit behindHalfWall(float x, float y) {
        Ray ray = toward(x, y);
        // 墙只挡左半边，包含面板中心。 / The wall covers the left half, centre included.
        return ArPanelHit.intersect(ray, CENTER, BASIS, 1f, .6f, 500, 300,
            t -> ArPanelHit.point(ray, t / 2).x > EYE.x);
    }

    @Test
    void exposedCanvasAndHeaderRemainUsableWhenTheCentreIsBlocked() {
        assertNull(behindHalfWall(-.5f, 0));
        assertNull(behindHalfWall(0, 0));
        assertNull(behindHalfWall(-.5f, .68f));
        var hit = behindHalfWall(.5f, .3f);
        assertNotNull(hit);
        assertTrue(hit.onContent());
        assertEquals(375, hit.cx(), 1e-4);
        assertEquals(75, hit.cy(), 1e-4);
        assertEquals(CENTER.x + .5, ArPanelHit.point(hit.ray(), hit.distance()).x, 1e-6);
        var grab = behindHalfWall(.5f, .68f);
        assertNotNull(grab);
        assertTrue(grab.onHeader());
        assertFalse(grab.onContent());
    }

    @Test
    void rollingThePanelAlsoRollsTheHeaderAndUsesTheRealIntersectionDistance() {
        var rolled = ArPanelBasis.fromQuaternion(new Quaternionf().rotateZ((float) Math.PI / 2));
        var ray = toward(-.68f, 0);
        var hit = ArPanelHit.intersect(ray, CENTER, rolled, 1f, .6f, 500, 300, t -> t < 3.1);
        assertNotNull(hit);
        assertTrue(hit.onHeader());
        assertEquals(Math.hypot(3, .68), hit.distance(), 1e-6);
        assertNull(ArPanelHit.intersect(ray, CENTER, rolled, 1f, .6f, 500, 300, t -> t < 3.01));
    }

    @Test
    void missedRaysNeverQueryWorldVisibility() {
        for (Ray ray : new Ray[] {toward(1.1f, 0), toward(0, .61f), toward(0, .8f),
                new Ray(EYE, new Vector3f(0, 0, 1)), new Ray(EYE, new Vector3f(1, 0, 0))}) {
            assertNull(ArPanelHit.intersect(ray, CENTER, BASIS, 1f, .6f, 500, 300,
                t -> fail("off-panel ray should not clip the level")));
        }
    }

    @Test
    void blockedWheelAndTranslationLeaveDepthAndReleaseAtLastVisibleGrab() {
        var drag = new ArPanelDrag();
        var eye = new Vector3d(EYE.x, EYE.y, EYE.z);
        var center = new Vector3d(CENTER.x, CENTER.y, CENTER.z);
        var grab = new Vector3d(center).add(.25, .68, 0);
        assertTrue(drag.begin(eye, new Vector3f(0, 0, -1), center, grab, 0));
        assertTrue(drag.update(eye, toward(.5f, .68f).direction(), 0, t -> t < 3.2));
        assertEquals(center.x + .25, drag.x(), 1e-6);
        assertFalse(drag.update(eye, toward(-.5f, .68f).direction(), 0, t -> false));
        assertFalse(drag.update(eye, toward(.5f, .68f).direction(), -1, t -> t < 3.2));
        assertEquals(3, drag.depth(), 1e-6);
        assertTrue(drag.leaseDue(500));
        assertEquals(center.x + .25, drag.x(), 1e-6);
        assertEquals(center.y, drag.y(), 1e-6);
        assertEquals(center.z, drag.z(), 1e-6);
        assertTrue(drag.update(eye, toward(.5f, .68f).direction(), 1, t -> t < 3.2));
        assertEquals(2.5, drag.depth(), 1e-6);
        assertEquals(center.z + .5, drag.z(), 1e-6);
    }
}
