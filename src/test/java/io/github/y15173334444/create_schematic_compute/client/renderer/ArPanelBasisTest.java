package io.github.y15173334444.create_schematic_compute.client.renderer;

import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * AR 图面板基的右手系与 UV 映射契约。
 * Right-handed basis and UV mapping contract for the AR panel.
 *
 * <p>与 {@code AmplifierComputerStatesTest}「面板基必须右手系」同族：det = −1 时内容镜像，
 * 只有数值断言钉得住。镜像判据取「观者沿 −normal 看去左 = 小 u」的具体例
 * （法线 +Z 的观者右手朝 +X，故 +X 侧应是大 u）。</p>
 * <p>Same family as {@code AmplifierComputerStatesTest}'s "panel basis must be
 * right-handed": det = −1 mirrors the content and only numeric assertions can pin it.
 * The mirror criterion uses a concrete case — a viewer along −normal has left = small u
 * (for normal +Z the viewer's right is +X, so +X must be the large-u side).</p>
 */
class ArPanelBasisTest {

    private static final float EPS = 1e-4f;

    @Test
    void basisFromYawPitchIsRightHanded() {
        for (float yaw = -180; yaw <= 180; yaw += 30) {
            for (float pitch = -80; pitch <= 80; pitch += 20) {
                var b = ArPanelBasis.fromYawPitchDeg(yaw, pitch);
                ArPanelBasis.assertRightHanded(b);
                assertEquals(1f, b.right().length(), EPS, "right unit yaw=" + yaw + " pitch=" + pitch);
                assertEquals(1f, b.up().length(), EPS, "up unit yaw=" + yaw + " pitch=" + pitch);
                assertEquals(1f, b.normal().length(), EPS, "normal unit yaw=" + yaw + " pitch=" + pitch);
                assertEquals(0f, b.right().dot(b.up()), EPS);
                assertEquals(0f, b.right().dot(b.normal()), EPS);
                assertEquals(0f, b.up().dot(b.normal()), EPS);
            }
        }
    }

    @Test
    void southFacingMatchesDocumentedExample() {
        // yRot=0 → normal +Z（南）；right 必须 +X、up +Y。
        // yRot=0 → normal +Z (south); right must be +X and up +Y.
        var b = ArPanelBasis.fromYawPitchDeg(0, 0);
        assertVec(new Vector3f(0, 0, 1), b.normal());
        assertVec(new Vector3f(1, 0, 0), b.right());
        assertVec(new Vector3f(0, 1, 0), b.up());
    }

    @Test
    void northFacingMatchesMirrorIncidentExample() {
        // 历史镜像事故示例：法线 (0,0,−1) 时 right 必须 (−1,0,0)（up (0,1,0)）。
        // The historical mirror incident: for normal (0,0,−1) right must be (−1,0,0)
        // (up (0,1,0)).
        var b = ArPanelBasis.basisFromNormal(new Vector3f(0, 0, -1));
        assertVec(new Vector3f(-1, 0, 0), b.right());
        assertVec(new Vector3f(0, 1, 0), b.up());
        ArPanelBasis.assertRightHanded(b);
    }

    @Test
    void assertRightHandedRejectsMirroredBasis() {
        // 人为翻转 right（det = −1）必须被拒。
        // A flipped right (det = −1) must be rejected.
        var b = ArPanelBasis.fromYawPitchDeg(0, 0);
        var mirrored = new ArPanelBasis.Basis(new Vector3f(b.right()).negate(), b.up(), b.normal());
        assertThrows(IllegalStateException.class, () -> ArPanelBasis.assertRightHanded(mirrored));
    }

    @Test
    void nearVerticalNormalStillBuildsBasis() {
        // 俯视（xRot=90）法线接近 −Y：基必须可恢复且仍右手系。
        // Looking straight down (xRot=90) the normal is near −Y: the basis must still
        // recover and stay right-handed.
        var b = ArPanelBasis.fromYawPitchDeg(0, 90);
        ArPanelBasis.assertRightHanded(b);
        assertVec(new Vector3f(0, -1, 0), b.normal());
    }

    @Test
    void cornersMapToScreenUvWithoutMirroring() {
        var b = ArPanelBasis.fromYawPitchDeg(0, 0); // normal +Z, right +X, up +Y
        Vector3f[] c = ArPanelBasis.corners(b, 1.0f, 0.6f);
        // TL = 左上 = −right + up；观者沿 −Z 看去（朝北）左手是 −X 侧
        // TL = top-left = −right + up; a viewer along −Z (facing north) has left at −X.
        assertVec(new Vector3f(-1, 0.6f, 0), c[0]);
        assertVec(new Vector3f(1, 0.6f, 0), c[1]);
        assertVec(new Vector3f(1, -0.6f, 0), c[2]);
        assertVec(new Vector3f(-1, -0.6f, 0), c[3]);
    }

    @Test
    void rayUvHitsCentreAndCorners() {
        var b = ArPanelBasis.fromYawPitchDeg(0, 0);
        // 观者在 +Z 外沿 −Z 看向原点
        // Viewer outside at +Z looking −Z toward the origin.
        float[] centre = ArPanelBasis.rayUv(new Vector3f(0, 0, 5), new Vector3f(0, 0, -1), b, 1f, 0.6f);
        assertNotNull(centre);
        assertArrayEquals(new float[] {0.5f, 0.5f}, centre, EPS);

        // 左上角内侧：−X、+Y 侧应是 u 小、v 小
        // Just inside the top-left corner: the −X/+Y side must be small u, small v.
        float[] tl = ArPanelBasis.rayUv(new Vector3f(-0.95f, 0.55f, 5), new Vector3f(0, 0, -1), b, 1f, 0.6f);
        assertNotNull(tl);
        assertEquals(0.025f, tl[0], EPS);
        assertEquals(0.0416667f, tl[1], 1e-3f);

        // 面板外与背面
        // Outside the panel, and from behind.
        assertNull(ArPanelBasis.rayUv(new Vector3f(2, 0, 5), new Vector3f(0, 0, -1), b, 1f, 0.6f));
        assertNull(ArPanelBasis.rayUv(new Vector3f(0, 0, -5), new Vector3f(0, 0, -1), b, 1f, 0.6f));
    }

    private static void assertVec(Vector3f expected, Vector3f actual) {
        assertEquals(expected.x, actual.x, EPS, "x");
        assertEquals(expected.y, actual.y, EPS, "y");
        assertEquals(expected.z, actual.z, EPS, "z");
    }
}
