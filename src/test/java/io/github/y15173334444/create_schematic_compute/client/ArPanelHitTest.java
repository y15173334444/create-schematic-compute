package io.github.y15173334444.create_schematic_compute.client;

import io.github.y15173334444.create_schematic_compute.client.renderer.ArPanelBasis;
import io.github.y15173334444.create_schematic_compute.client.renderer.ArPanelFrame.Ray;
import io.github.y15173334444.create_schematic_compute.client.renderer.ArPanelViewMath;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 局部遮挡与头栏抓点的行为回归。 / Partial occlusion and header-grab regressions. */
class ArPanelHitTest {
    private static final Vec3 EYE = new Vec3(20_480_000.125, 64.25, -20_480_000.375);
    private static final Vec3 CENTER = EYE.add(0, 0, -3);
    private static final ArPanelBasis.Basis BASIS = ArPanelBasis.fromQuaternion(new Quaternionf());

    private static Ray toward(float x, float y) {
        return new Ray(EYE, new Vector3f(x, y, -3).normalize());
    }

    // 原版实体盒从实体位置向上延伸，画面以该位置为中心，且可独立旋转。
    // The vanilla box extends upward from the entity position. The screen rotates around that position.
    private record Panel(Vec3 center, ArPanelBasis.Basis basis) {
        AABB box() {
            return new AABB(center.add(-1, 0, -1), center.add(1, 1.2, 1));
        }

        ArPanelHit hit() {
            return ArPanelHit.intersect(toward(0, 0), center, basis, 1, .6f, 500, 300, t -> true);
        }
    }

    @Test
    void nearbyOrRearBoxesCannotStealTheFrontScreensClick() {
        var rear = new Panel(EYE.add(0, -.3, .45), BASIS);
        var low = new Panel(EYE.add(0, -1, -1.4), BASIS);
        var target = new Panel(EYE.add(0, -.1, -2.5), BASIS);
        assertTrue(rear.box().contains(EYE));
        assertTrue(low.box().clip(EYE, CENTER).isPresent());
        assertNull(ArPanelHit.nearest(List.of(rear, low), Panel::hit));
        assertSame(target, ArPanelHit.nearest(List.of(rear, low, target), Panel::hit).panel());
    }

    @Test
    void tiltedScreensArePickedBySurfaceDistanceInEitherOrder() {
        var tilted = new Panel(EYE.add(.6, -.2, -2.1),
            ArPanelBasis.fromQuaternion(new Quaternionf().rotateY(-.8f)));
        var target = new Panel(EYE.add(0, -.1, -2.5), BASIS);
        assertTrue(tilted.box().clip(EYE, CENTER).orElseThrow().distanceTo(EYE)
            < target.box().clip(EYE, CENTER).orElseThrow().distanceTo(EYE));
        assertTrue(tilted.hit().distance() > target.hit().distance());
        for (var order : List.of(List.of(tilted, target), List.of(target, tilted))) {
            var picked = ArPanelHit.nearest(order, Panel::hit);
            assertSame(target, picked.panel());
            assertEquals(2.5, picked.distance(), 1e-6);
        }
    }

    @Test
    void aNearerHeaderWinsAndEqualHitsKeepFrameOrder() {
        var canvas = new Panel(CENTER, BASIS);
        var header = new Panel(EYE.add(0, -.68, -2), BASIS);
        var other = new Panel(EYE.add(0, 0, -2), BASIS);
        assertTrue(header.hit().onHeader());
        assertSame(header, ArPanelHit.nearest(List.of(canvas, header, other), Panel::hit).panel());
        assertSame(other, ArPanelHit.nearest(List.of(other, header, canvas), Panel::hit).panel());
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
    void rightEndOfHeaderHasItsOwnTarget() {
        // 同一条射线在窄面板上命中收回，在较宽面板上仍应抓起。
        // The same ray hits Dismiss on a narrow panel but grabs a wider one.
        var ray = toward(.9f, .68f);
        var button = ArPanelHit.intersect(ray, CENTER, BASIS, 1f, .6f, 500, 300, t -> true);
        var grip = ArPanelHit.intersect(ray, CENTER, BASIS, 1.5f, .6f, 500, 300, t -> true);
        assertTrue(button.onHeader() && grip.onHeader());
        assertEquals(ArPanelHit.Area.DISMISS, button.area());
        assertEquals(ArPanelHit.Area.GRAB, grip.area());
        float edge = ArPanelViewMath.dismissLeft(1f);
        assertEquals(ArPanelHit.Area.GRAB, behindHalfWall(edge - .001f, .68f).area());
        assertEquals(ArPanelHit.Area.DISMISS, behindHalfWall(edge + .001f, .68f).area());
        assertTrue(behindHalfWall(.9f, .59f).onContent());
        assertNull(behindHalfWall(.9f, .61f), "border gap");
        assertNull(ArPanelHit.intersect(ray, CENTER, BASIS, 1f, .6f, 500, 300, t -> false), "occluded");

        var rolled = ArPanelBasis.fromQuaternion(new Quaternionf().rotateZ((float) Math.PI / 2));
        var rotated = ArPanelHit.intersect(toward(-.68f, .9f), CENTER, rolled, 1f, .6f, 500, 300, t -> true);
        assertEquals(ArPanelHit.Area.DISMISS, rotated.area());
    }

    @Test
    void aCloserPanelCanCoverDismissWithItsCanvasBorderOrHeader() {
        var button = behindHalfWall(.9f, .68f);
        var front = EYE.add(0, 0, -1.5);
        assertTrue(button.coveredBy(front, BASIS, 1, .6f));
        assertTrue(button.coveredBy(front.add(0, -.27, 0), BASIS, 1, .6f));
        assertTrue(button.coveredBy(front.add(0, -.34, 0), BASIS, 1, .6f));
        assertFalse(button.coveredBy(front.add(2, 0, 0), BASIS, 1, .6f));
        assertFalse(button.coveredBy(CENTER.add(0, 0, -.2), BASIS, 1, .6f));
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
    void placementLimitUsesPlayerReachEvenWhenTheCameraIsOffset() {
        var dir = new Vector3f(0, 0, -1);
        assertEquals(16, ArPanelHit.reach(new Ray(EYE, dir), EYE), 1e-5);
        assertEquals(12, ArPanelHit.reach(new Ray(EYE.add(0, 0, -4), dir), EYE), 1e-5);
        var offset = new Ray(EYE.add(4, 0, 0), dir);
        double limit = ArPanelHit.reach(offset, EYE);
        assertEquals(Math.sqrt(16 * 16 - 4 * 4), limit, 1e-5);
        assertTrue(ArPanelHit.point(offset, limit).distanceTo(EYE) <= 16);
        assertEquals(0, ArPanelHit.reach(new Ray(EYE.add(17, 0, 0), dir), EYE));
        assertEquals(0, ArPanelHit.reach(new Ray(EYE, new Vector3f()), EYE));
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
    void distantHeaderGrabFollowsTheCrosshairAndKeepsTheLastSafePose() {
        var drag = new ArPanelDrag();
        var eye = new Vector3d(EYE.x, EYE.y, EYE.z);
        var center = new Vector3d(CENTER.x, CENTER.y, CENTER.z);
        var forward = new Vector3f(0, 0, -1);
        assertTrue(behindHalfWall(.5f, .68f).onHeader());
        assertTrue(drag.begin(eye, forward, center, new Quaternionf(), 0));

        // 准星遇墙时中心停在墙前，远坐标仍保留小数部分。 / Stop short of the wall without losing sub-block precision.
        assertTrue(drag.update(eye, forward, 0, false, 1.875, point -> point.z > center.z));
        assertEquals(eye.x, drag.x(), 1e-8);
        assertEquals(eye.y, drag.y(), 1e-8);
        assertEquals(eye.z - 1.875, drag.z(), 1e-8);
        var accepted = drag.orientation();

        // 不足一格或落点被拒时，续租和放下都沿用最后合法位姿。 / Keep the last safe pose for renewal and drop.
        var side = new Vector3f(1, 0, 0);
        drag.rotate(10, 5);
        assertFalse(drag.update(eye, side, 1, false, .99, point -> fail("no room to place")));
        assertFalse(drag.update(eye, side, -1, false, 16, point -> false));
        assertTrue(drag.leaseDue(500));
        assertEquals(1.875, drag.depth(), 1e-8);
        assertEquals(eye.x, drag.x(), 1e-8);
        assertEquals(eye.z - 1.875, drag.z(), 1e-8);
        assertEquals(accepted, drag.orientation());

        // 被拒的滚轮没有改掉原距离。 / Rejected wheel adjustments leave the requested distance intact.
        assertTrue(drag.update(eye, side, 0, false, 16, point -> true));
        assertEquals(3, drag.depth(), 1e-8);
        assertEquals(eye.x + 3, drag.x(), 1e-8);
        assertEquals(eye.z, drag.z(), 1e-8);
    }
}
