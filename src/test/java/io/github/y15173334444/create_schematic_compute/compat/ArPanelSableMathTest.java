package io.github.y15173334444.create_schematic_compute.compat;

import dev.ryanhcode.sable.companion.math.Pose3d;
import io.github.y15173334444.create_schematic_compute.client.renderer.ArPanelBasis;
import io.github.y15173334444.create_schematic_compute.client.renderer.ArPanelPoseTracker;
import io.github.y15173334444.create_schematic_compute.client.renderer.ArPanelViewMath;
import io.github.y15173334444.create_schematic_compute.compat.ArPanelSableMath.CandidateHit;
import io.github.y15173334444.create_schematic_compute.compat.ArPanelSableMath.LocalAnchor;
import io.github.y15173334444.create_schematic_compute.compat.ArPanelSableMath.PlotBounds;
import io.github.y15173334444.create_schematic_compute.compat.ArPanelSableMath.PoseSpec;
import io.github.y15173334444.create_schematic_compute.compat.ArPanelSableMath.WorldPose;
import org.joml.Quaterniond;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * AR 图面板批 3 纯数学行为断言：落点识别、旋转误判排除、表面浮点容差、重叠确定性、含旋转中心与
 * scale 的正逆变换、含滚转完整朝向与右手系同源，以及 {@code lastPose → logicalPose} 帧间插值在
 * 20/60/240fps 下的零漂移。
 * Batch-3 pure-math behavioural assertions for AR panels: world drop-point anchoring, rotated-AABB
 * false-hit rejection, scaled-surface floating-point tolerance, deterministic overlap resolution,
 * pivot &amp; scale transforms, roll-bearing right-handed basis unity, and zero-drift
 * {@code lastPose → logicalPose} interpolation at 20/60/240 fps.
 */
class ArPanelSableMathTest {

    private static final double EPS = 1e-6;

    @Test
    void forwardAndInverseTransformsMatchSablePose3dIncludingPivotAndScale() {
        Pose3d sablePose = new Pose3d(
            new Vector3d(123.5, 78.25, -456.75),
            new Quaterniond().rotateYXZ(Math.toRadians(63.0), Math.toRadians(-27.5), Math.toRadians(141.0)),
            new Vector3d(20_480_004.5, 64.0, -20_480_011.25),
            new Vector3d(1.25, 0.8, 1.5));
        PoseSpec spec = new PoseSpec(
            sablePose.position().x, sablePose.position().y, sablePose.position().z,
            sablePose.orientation().x, sablePose.orientation().y, sablePose.orientation().z, sablePose.orientation().w,
            sablePose.rotationPoint().x, sablePose.rotationPoint().y, sablePose.rotationPoint().z,
            sablePose.scale().x, sablePose.scale().y, sablePose.scale().z);

        double lx = 20_480_008.375, ly = 67.125, lz = -20_480_009.875;
        Vector3d libWorld = sablePose.transformPosition(new Vector3d(lx, ly, lz));
        Vector3d mathWorld = ArPanelSableMath.transformPosition(spec, lx, ly, lz, new Vector3d());
        assertEquals(libWorld.x, mathWorld.x, 1e-9, "world X matches Sable Pose3dc");
        assertEquals(libWorld.y, mathWorld.y, 1e-9, "world Y matches Sable Pose3dc");
        assertEquals(libWorld.z, mathWorld.z, 1e-9, "world Z matches Sable Pose3dc");

        Vector3d libLocal = sablePose.transformPositionInverse(new Vector3d(libWorld));
        Vector3d mathLocal = ArPanelSableMath.transformPositionInverse(spec, libWorld.x, libWorld.y, libWorld.z, new Vector3d());
        assertEquals(lx, libLocal.x, 1e-8);
        assertEquals(ly, libLocal.y, 1e-8);
        assertEquals(lz, libLocal.z, 1e-8);
        assertEquals(libLocal.x, mathLocal.x, 1e-9, "local X matches Sable Pose3dc inverse");
        assertEquals(libLocal.y, mathLocal.y, 1e-9, "local Y matches Sable Pose3dc inverse");
        assertEquals(libLocal.z, mathLocal.z, 1e-9, "local Z matches Sable Pose3dc inverse");

        UUID uid = UUID.randomUUID();
        Quaternionf worldOrient = ArPanelSableMath.fromYawPitchDeg(35f, -18f);
        WorldPose wp = new WorldPose(libWorld.x, libWorld.y, libWorld.z, worldOrient);
        LocalAnchor anchor = ArPanelSableMath.computeAnchor(uid, spec, wp);
        assertEquals(lx, anchor.lx(), 1e-8);
        assertEquals(ly, anchor.ly(), 1e-8);
        assertEquals(lz, anchor.lz(), 1e-8);
        WorldPose back = ArPanelSableMath.evalAnchor(anchor, spec);
        assertEquals(wp.x(), back.x(), 1e-8);
        assertEquals(wp.y(), back.y(), 1e-8);
        assertEquals(wp.z(), back.z(), 1e-8);
        assertTrue(Math.abs(wp.orientation().dot(back.orientation())) > 0.999999f,
            "full orientation (with roll) must survive anchor round-trip");
    }

    @Test
    void localBoundsAllowInteriorAirMatchInclusiveMaxPlusOneAndFixScaledSurfaceRounding() {
        PlotBounds box = new PlotBounds(20_480_000, 60, -20_480_000, 20_480_004, 63, -20_479_998);
        assertFalse(box.isEmpty());
        assertTrue(box.contains(20_480_002.5, 61.5, -20_479_999.0));
        assertTrue(box.contains(20_480_000.0, 60.0, -20_480_000.0));
        assertTrue(box.contains(20_480_005.0, 64.0, -20_479_997.0));
        assertFalse(box.contains(20_480_005.001, 62.0, -20_479_999.0));
        assertFalse(box.contains(20_479_999.999, 62.0, -20_479_999.0));
        assertFalse(box.contains(20_480_002.0, 64.001, -20_479_999.0));
        assertFalse(box.contains(20_480_002.0, 59.999, -20_479_999.0));
        assertFalse(box.contains(20_480_002.0, 62.0, -20_479_996.999));

        // 专项回归 ④：positionY=rotationPointY=64, scaleY=0.2, maxY=64 → 顶面 y=64.2 逆变换为
        // 65.00000000000001，共用极小容差 BOUND_EPS 必须接受表面点并拒绝明显越界点。
        // Regression ④: scaled top surface y=64.2 inverse-transforms to 65.00000000000001 > 65.0.
        PoseSpec scaledFlat = new PoseSpec(
            10.0, 64.0, 20.0,
            0, 0, 0, 1,
            10.0, 64.0, 20.0,
            1.0, 0.2, 1.0);
        PlotBounds flatBox = new PlotBounds(9, 64, 19, 11, 64, 21);
        UUID uid = UUID.randomUUID();
        WorldPose topSurface = new WorldPose(10.5, 64.2, 20.5, new Quaternionf());
        Vector3d invTop = ArPanelSableMath.transformPositionInverse(scaledFlat, 10.5, 64.2, 20.5, new Vector3d());
        assertTrue(invTop.y > 65.0, "confirm IEEE 754 rounding produces > 65.0: " + invTop.y);
        assertNotNull(ArPanelSableMath.evaluateCandidate(uid, scaledFlat, flatBox, topSurface),
            "scaled top surface point must be accepted despite IEEE 754 rounding");
        // 共用 containsInclusiveBounds（SableImpl 同一入口）同样接受表面点并拒绝明显越界点
        assertTrue(ArPanelSableMath.containsInclusiveBounds(9, 64, 19, 11, 64, 21, invTop.x, invTop.y, invTop.z));
        WorldPose clearlyOutside = new WorldPose(10.5, 64.201, 20.5, new Quaternionf());
        assertNull(ArPanelSableMath.evaluateCandidate(uid, scaledFlat, flatBox, clearlyOutside),
            "point clearly above top face must still be rejected");
        assertFalse(ArPanelSableMath.containsInclusiveBounds(9, 64, 19, 11, 64, 21, 10.5, 65.005, 20.5));

        PlotBounds empty = new PlotBounds(10, 10, 10, 5, 12, 12);
        assertTrue(empty.isEmpty());
        assertFalse(empty.contains(7, 11, 11), "empty box never contains any point");
    }

    @Test
    void rotatedStructureRejectsWorldAabbCornerFalseHitAndAcceptsInteriorPoint() {
        Quaterniond shipQ = new Quaterniond().rotateY(Math.toRadians(45.0));
        PoseSpec ship = new PoseSpec(
            0, 64, 0,
            shipQ.x, shipQ.y, shipQ.z, shipQ.w,
            100, 64, 200,
            1, 1, 1);
        PlotBounds localBox = new PlotBounds(95, 64, 199, 104, 65, 200);
        UUID uid = UUID.randomUUID();

        WorldPose inside = new WorldPose(0.2, 64.8, 0.0, new Quaternionf());
        CandidateHit hit = ArPanelSableMath.evaluateCandidate(uid, ship, localBox, inside);
        assertNotNull(hit, "point inside rotated ship (interior air) must be anchored");

        WorldPose aabbCorner = new WorldPose(4.2, 64.5, -4.2, new Quaternionf());
        assertNull(ArPanelSableMath.evaluateCandidate(uid, ship, localBox, aabbCorner),
            "world-AABB corner outside the rotated local OBB must NOT be falsely anchored");

        WorldPose outside = new WorldPose(40.0, 64.5, 40.0, new Quaternionf());
        assertNull(ArPanelSableMath.evaluateCandidate(uid, ship, localBox, outside));
    }

    @Test
    void overlappingSubLevelsResolveDeterministicallyRegardlessOfIterationOrder() {
        UUID uA = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID uB = UUID.fromString("00000000-0000-0000-0000-000000000002");
        UUID uC = UUID.fromString("00000000-0000-0000-0000-000000000003");
        Quaternionf q = new Quaternionf();

        CandidateHit hitA = new CandidateHit(uA, 100.5, 64.5, 200.5, q, 2.0);
        CandidateHit hitB = new CandidateHit(uB, 300.2, 64.5, 200.5, q, 0.5);
        CandidateHit hitC = new CandidateHit(uC, 500.1, 64.5, 200.5, q, 0.5);

        LocalAnchor p1 = ArPanelSableMath.pickDeterministicHit(List.of(hitA, hitB, hitC));
        LocalAnchor p2 = ArPanelSableMath.pickDeterministicHit(List.of(hitC, hitB, hitA));
        LocalAnchor p3 = ArPanelSableMath.pickDeterministicHit(List.of(hitC, hitA, hitB));
        assertNotNull(p1);
        assertEquals(uB, p1.subLevelUuid(), "closer centre wins regardless of list order");
        assertEquals(p1.subLevelUuid(), p2.subLevelUuid());
        assertEquals(p1.subLevelUuid(), p3.subLevelUuid());

        CandidateHit tieA = new CandidateHit(uA, 100.5, 64.5, 200.5, q, 0.5);
        LocalAnchor t1 = ArPanelSableMath.pickDeterministicHit(List.of(hitC, tieA));
        LocalAnchor t2 = ArPanelSableMath.pickDeterministicHit(List.of(tieA, hitC));
        assertEquals(uA, t1.subLevelUuid());
        assertEquals(uA, t2.subLevelUuid());

        assertNull(ArPanelSableMath.pickDeterministicHit(List.of()));
    }

    @Test
    void fullOrientationWithRollKeepsRightHandedBasisAndMatchesRayHitAndHeader() {
        ArPanelBasis.Basis expected = ArPanelBasis.fromYawPitchDeg(42f, -20f);
        Quaternionf q0 = ArPanelSableMath.fromYawPitchDeg(42f, -20f);
        ArPanelBasis.Basis fromQ = ArPanelBasis.fromQuaternion(q0);
        ArPanelBasis.assertRightHanded(fromQ);
        assertEquals(expected.right().x, fromQ.right().x, 1e-5f);
        assertEquals(expected.right().y, fromQ.right().y, 1e-5f);
        assertEquals(expected.right().z, fromQ.right().z, 1e-5f);
        assertEquals(expected.up().x, fromQ.up().x, 1e-5f);
        assertEquals(expected.up().y, fromQ.up().y, 1e-5f);
        assertEquals(expected.up().z, fromQ.up().z, 1e-5f);
        assertEquals(expected.normal().x, fromQ.normal().x, 1e-5f);
        assertEquals(expected.normal().y, fromQ.normal().y, 1e-5f);
        assertEquals(expected.normal().z, fromQ.normal().z, 1e-5f);

        Quaterniond shipOrient = new Quaterniond().rotateYXZ(
            Math.toRadians(30.0), Math.toRadians(-25.0), Math.toRadians(90.0));
        Quaternionf localOrient = ArPanelSableMath.fromYawPitchDeg(0f, 0f);
        Quaternionf rolledWorld = ArPanelSableMath.worldOrientationFromLocal(shipOrient, localOrient);
        ArPanelBasis.Basis rolledBasis = ArPanelBasis.fromQuaternion(rolledWorld);
        ArPanelBasis.assertRightHanded(rolledBasis);
        assertTrue(Math.abs(rolledBasis.up().y) < 0.7f, "panel must inherit sub-level roll, not snap upright");

        Quaternionf roll90 = new Quaternionf().rotateZ((float) Math.toRadians(90.0));
        ArPanelBasis.Basis b90 = ArPanelBasis.fromQuaternion(roll90);
        ArPanelBasis.assertRightHanded(b90);
        float hw = 1.0f, hh = 0.6f;
        float[] hdr = ArPanelViewMath.headerRect(hw, hh);
        float hx = 0f, hy = (hdr[1] + hdr[3]) * 0.5f;
        Vector3f headerWorldOffset = new Vector3f(b90.right()).mul(hx)
            .add(new Vector3f(b90.up()).mul(hy));
        // 射线原点 = 4 * normal + headerWorldOffset，沿 -normal 射向面板正面，必交于 headerWorldOffset
        // Ray origin = 4 * normal + headerWorldOffset along -normal hits headerWorldOffset exactly.
        Vector3f rayOrigin = new Vector3f(b90.normal()).mul(4f).add(headerWorldOffset);
        Vector3f rayDir = new Vector3f(b90.normal()).negate();
        float[] hit = ArPanelBasis.rayPlaneLocal(rayOrigin, rayDir, b90);
        assertNotNull(hit);
        assertEquals(hx, hit[0], EPS);
        assertEquals(hy, hit[1], EPS);
        assertTrue(ArPanelViewMath.onHeader(hit[0], hit[1], hw, hh),
            "ray aimed at rolled header centre must hit header band");
        assertFalse(ArPanelViewMath.onContent(hit[0], hit[1], hw, hh));
    }

    @Test
    void interpolatedSubLevelFollowHasZeroDriftAcross20_60_240Fps() {
        // 专项回归 ③：0.5 格/tick 平移 + 旋转 + 缩放，按 20/60/240fps 对 lastPose → logicalPose
        // 做线性/slerp 插值并直出到 ArPanelPoseTracker（无二次低通），每帧误差必须为 0。
        // Regression ③: 0.5 block/tick translation + rotation + scale at 20/60/240 fps must
        // match exact lastPose → logicalPose (lerp + slerp) with zero drift.
        Quaterniond qLast = new Quaterniond().rotateYXZ(0.2, -0.1, 0.3);
        PoseSpec last = new PoseSpec(
            10.0, 64.0, -5.0,
            qLast.x, qLast.y, qLast.z, qLast.w,
            100.0, 64.0, 200.0,
            1.0, 1.0, 1.0);
        Quaterniond qNext = new Quaterniond().rotateYXZ(0.3, -0.05, 0.45);
        PoseSpec next = new PoseSpec(
            10.5, 64.1, -5.0,
            qNext.x, qNext.y, qNext.z, qNext.w,
            100.25, 64.0, 200.0,
            1.05, 1.02, 0.98);
        LocalAnchor anchor = new LocalAnchor(UUID.randomUUID(),
            102.5, 65.5, 198.5, ArPanelSableMath.fromYawPitchDeg(30f, -10f));

        int[] fpsList = {20, 60, 240};
        for (int fps : fpsList) {
            ArPanelPoseTracker tracker = new ArPanelPoseTracker();
            double maxErr = 0.0;
            for (int f = 0; f < fps; f++) {
                float pt = (float) f / fps;
                WorldPose expected = ArPanelSableMath.evalInterpolatedAnchor(anchor, last, next, pt);
                tracker.followSubLevel(expected);
                tracker.advance();
                double dx = tracker.x(0) - expected.x();
                double dy = tracker.y(0) - expected.y();
                double dz = tracker.z(0) - expected.z();
                double err = Math.sqrt(dx * dx + dy * dy + dz * dz);
                maxErr = Math.max(maxErr, err);
                assertEquals(0.0, err, 1e-12, "zero secondary low-pass drift at " + fps + " fps");
                assertTrue(Math.abs(tracker.orientation(new Quaternionf()).dot(expected.orientation())) > 0.999999f,
                    "orientation matches slerp directly at " + fps + " fps");
            }
            assertEquals(0.0, maxErr, 1e-12);
        }
        // 校验 partialTick=0 对应 lastPose，partialTick=1 对应 nextPose，且朝向走 slerp（恒定角速度）
        WorldPose at0 = ArPanelSableMath.evalInterpolatedAnchor(anchor, last, next, 0f);
        WorldPose at1 = ArPanelSableMath.evalInterpolatedAnchor(anchor, last, next, 1f);
        // 端点应当落在变换后的锚点，而非结构原点。 / Compare the transformed anchor at both endpoints.
        WorldPose[] endpoints = {at0, at1};
        PoseSpec[] poses = {last, next};
        for (int i = 0; i < endpoints.length; i++) {
            WorldPose ref = ArPanelSableMath.evalAnchor(anchor, poses[i]);
            assertEquals(ref.x(), endpoints[i].x(), 1e-9);
            assertEquals(ref.y(), endpoints[i].y(), 1e-9);
            assertEquals(ref.z(), endpoints[i].z(), 1e-9);
            assertEquals(1f, Math.abs(ref.orientation().dot(endpoints[i].orientation())), 1e-6f);
        }
    }

    @Test
    void shortestArcNlerpNeverSpinsTheLongWayAcrossDoubleCover() {
        Quaternionf q = new Quaternionf().rotateYXZ(0.7f, -0.4f, 1.1f).normalize();
        Quaternionf negQ = new Quaternionf(-q.x, -q.y, -q.z, -q.w);
        Quaternionf mid = ArPanelSableMath.nlerpShortestArc(q, negQ, 0.5f, new Quaternionf());
        assertTrue(Math.abs(q.dot(mid)) > 0.99999f, "q to -q must stay stationary on shortest arc");

        Quaternionf a = new Quaternionf().rotateY((float) Math.toRadians(179.0));
        Quaternionf b = new Quaternionf().rotateY((float) Math.toRadians(-179.0));
        Quaternionf m = ArPanelSableMath.nlerpShortestArc(a, b, 0.5f, new Quaternionf());
        float[] yp = ArPanelSableMath.toYawPitchDeg(m);
        assertTrue(Math.abs(Math.abs(yp[0]) - 180f) < 0.5f, "expected ±180° shortest arc, got yaw=" + yp[0]);
    }

    @Test
    void invalidZeroScaleOrNonFinitePoseIsRejectedSafely() {
        PoseSpec zeroScale = new PoseSpec(0, 64, 0, 0, 0, 0, 1, 0, 0, 0, 1, 0, 1);
        assertFalse(zeroScale.isValid());
        assertNull(ArPanelSableMath.evaluateCandidate(UUID.randomUUID(), zeroScale,
            new PlotBounds(0, 64, 0, 2, 66, 2), new WorldPose(0.5, 64.5, 0.5, new Quaternionf())));

        PoseSpec nanPose = new PoseSpec(Double.NaN, 64, 0, 0, 0, 0, 1, 0, 0, 0, 1, 1, 1);
        assertFalse(nanPose.isValid());
    }
}
