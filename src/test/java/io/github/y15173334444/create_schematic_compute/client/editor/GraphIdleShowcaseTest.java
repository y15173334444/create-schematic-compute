package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.colorpicker.ColorPickerWidget;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GraphIdleShowcaseTest {
    private static Matrix4f orbit() {
        return new Matrix4f().translate(400, 188, 300).mul(new Matrix4f().m23(-1f / 620))
                .rotateX(0.14f).rotateY(-0.22f).translate(-182, -200, 0);
    }

    @Test
    void identityPosePreservesTheOriginalEditorProjection() {
        var projection = new Matrix4f().setOrtho(0, 800, 400, 0, 1000, 21000);
        var modelView = new Matrix4f().translation(0, 0, -11000);
        var camera = orbit();
        var original = new Matrix4f(projection).mul(modelView).mul(camera).mul(new Matrix4f(modelView).invert());
        assertEquals(original, GraphIdleShowcase.cameraProjection(projection, modelView, new Matrix4f(), camera));
    }

    @Test
    void spectatorFitsTheCanvasAfterTheCameraMovesInSourceCoordinates() {
        // 800 × 400 的原画布缩至 400 × 200，上下各留 100 像素。
        // Fit the 800 × 400 source into a square, leaving 100 pixels above and below.
        var projection = new Matrix4f().setOrtho(0, 400, 400, 0, 1000, 21000);
        var modelView = new Matrix4f().translation(0, 0, -11000);
        var fit = new Matrix4f().translate(0, 100, 0).scale(0.5f, 0.5f, 1);
        var camera = orbit();
        var expected = new Matrix4f(projection).mul(modelView).mul(fit).mul(camera);
        var actual = GraphIdleShowcase.cameraProjection(projection, modelView, fit, camera).mul(modelView).mul(fit);
        assertArrayEquals(expected.get(new float[16]), actual.get(new float[16]), 1e-5f);
    }

    @Test
    void bothSceneHandoffsReachTheSameDarkFrame() {
        for (double boundary : new double[] {22, 36}) {
            var outgoing = GraphIdleShowcase.Scene.at(boundary - 0.01);
            var handoff = GraphIdleShowcase.Scene.at(boundary);
            var incoming = GraphIdleShowcase.Scene.at(boundary + 0.01);

            assertNotEquals(outgoing.palette(), handoff.palette());
            assertEquals(handoff.palette(), incoming.palette());
            assertEquals(0, handoff.time());
            assertEquals(0, handoff.visibility());
            assertTrue(outgoing.visibility() > 0 && outgoing.visibility() < 0.001);
            assertEquals(outgoing.visibility(), incoming.visibility(), 1e-9);
        }
        assertEquals(1, GraphIdleShowcase.Scene.at(10).visibility());
        assertEquals(1, GraphIdleShowcase.Scene.at(29).visibility());
    }

    @Test
    void captionsFollowTheSceneFadeAndRespectTheirOwnTiming() {
        var arriving = GraphIdleShowcase.Scene.at(22.7);
        assertEquals(arriving.visibility(), arriving.captionOpacity(0, 14), 1e-9);
        var leaving = GraphIdleShowcase.Scene.at(35.3);
        assertEquals(leaving.visibility(), leaving.captionOpacity(0, 14), 1e-9);
        assertEquals(0, GraphIdleShowcase.Scene.at(22).captionOpacity(0, 14));

        assertEquals(1, GraphIdleShowcase.Scene.at(6).captionOpacity(4.5, 8.2));
        assertEquals(0, GraphIdleShowcase.Scene.at(8.5).captionOpacity(4.5, 8.2));
        double fadingText = GraphIdleShowcase.Scene.at(8.1).captionOpacity(4.5, 8.2);
        assertTrue(fadingText > 0 && fadingText < 1);
    }

    @Test
    void theJourneyCaptionRidesTheFollowWindowAndNeverOverlapsTheTour() {
        assertTrue(GraphIdleShowcase.followStart() <= 17.9, "follow window must cover the journey caption");
        assertTrue(GraphIdleShowcase.followEnd() >= 20.3);
        double[][] windows = {{0, 4.1}, {4.5, 8.2}, {8.7, 12.4}, {12.9, 16.6}, {17.9, 20.3}};
        for (int i = 0; i < windows.length; i++) {
            double mid = (windows[i][0] + windows[i][1]) / 2;
            for (int j = 0; j < windows.length; j++) {
                double opacity = GraphIdleShowcase.Scene.at(mid).captionOpacity(windows[j][0], windows[j][1]);
                if (i == j) assertTrue(opacity > 0.9, "caption " + j + " must show at its own midpoint");
                else assertEquals(0, opacity, 1e-9, "caption " + j + " must stay dark during caption " + i);
            }
        }
    }

    @Test
    void theFollowCameraTracksThePulseAndSeamlesslyJoinsTheKeyframes() {
        var graph = GraphIdleDemo.createGraph();
        double launch = GraphIdleDemo.launchX(graph), land = GraphIdleDemo.landX(graph);
        assertEquals(launch, GraphIdleShowcase.followTargetX(17.85), 1e-6);
        assertEquals(land, GraphIdleShowcase.followTargetX(20.4), 1e-6);
        // 两段飞行逐帧与画面上的脉冲同位。 / In flight the camera sits exactly on the drawn pulse.
        assertEquals(GraphIdleDemo.pulseAt(graph, 18.4).x(), GraphIdleShowcase.followTargetX(18.4), 1e-9);
        assertEquals(GraphIdleDemo.pulseAt(graph, 19.6).x(), GraphIdleShowcase.followTargetX(19.6), 1e-9);
        // 甩镜段：从公式左缘单调扫到右缘，两端即脉冲出入点。 / The flick sweeps monotonically from the formula's left edge to its right.
        var fmLeft = WireGeometry.toAnchor(graph.nodes.get(1), 0, 1f);
        var fmRight = WireGeometry.fromAnchor(graph.nodes.get(1), 0, 1f);
        assertEquals(fmLeft.x(), GraphIdleShowcase.followTargetX(18.95), 1e-6);
        assertEquals(fmRight.x(), GraphIdleShowcase.followTargetX(19.18), 1e-6);
        assertTrue(GraphIdleShowcase.followTargetX(18.96) < GraphIdleShowcase.followTargetX(19.17));

        // 关键帧 ↔ 跟拍窗交接无跳变（targetX 在窗界两侧几乎重合，包络一致）。
        // No jumps at the window boundaries: targetX nearly coincides, the envelope matches.
        var before = GraphIdleShowcase.Shot.at(17.84);
        var entry = GraphIdleShowcase.Shot.at(17.85);
        assertEquals(entry.targetX(), before.targetX(), 0.05);
        assertEquals(entry.scale(), before.scale(), 0.02);
        assertEquals(entry.pitch(), before.pitch(), 0.01);
        var exit = GraphIdleShowcase.Shot.at(20.4);
        var after = GraphIdleShowcase.Shot.at(20.41);
        assertEquals(exit.targetX(), after.targetX(), 0.05);
        assertEquals(exit.scale(), after.scale(), 0.02);
        assertEquals(exit.pitch(), after.pitch(), 0.01);
    }

    @Test
    void theCloseUpTourStillStartsAndEndsWideForTheLoopHandoff() {
        var first = GraphIdleShowcase.Shot.at(0.01);
        var last = GraphIdleShowcase.Shot.at(21.99);
        assertEquals(first.scale(), last.scale(), 0.02);
        assertEquals(first.targetX(), last.targetX(), 0.05);
        assertEquals(first.yaw(), last.yaw(), 0.02);
        // 特写关键帧确实落在被介绍的节点上。 / Close-up keyframes sit on the captioned nodes.
        assertEquals(-218, GraphIdleShowcase.Shot.at(7.4).targetX(), 1e-6);
        assertEquals(0, GraphIdleShowcase.Shot.at(11.6).targetX(), 1e-6);
        assertEquals(268, GraphIdleShowcase.Shot.at(14.0).targetX(), 1e-6);
    }

    @Test
    void thePaletteTourCaptionsTileTheirSceneAndEachWindowHighlightsItsControl() {
        double step = GraphIdlePalette.TOUR_SECONDS;
        for (int w = 0; w <= 4; w++) {
            double mid = (w + 0.5) * step;
            for (int other = 0; other <= 4; other++) {
                double opacity = GraphIdleShowcase.Scene.at(mid).captionOpacity(other * step, (other + 1) * step);
                if (other == w) assertTrue(opacity > 0.9, "tour caption " + w + " must show at its own midpoint");
                else assertEquals(0, opacity, 1e-9, "tour caption " + other + " must stay dark during " + w);
            }
        }
        assertNull(GraphIdleShowcase.paletteControl(0));
        assertEquals(ColorPickerWidget.PreviewControl.HUE_BAR, GraphIdleShowcase.paletteControl(1));
        assertEquals(ColorPickerWidget.PreviewControl.SV_PLANE, GraphIdleShowcase.paletteControl(2));
        assertEquals(ColorPickerWidget.PreviewControl.SV_PLANE, GraphIdleShowcase.paletteControl(3));
        assertEquals(ColorPickerWidget.PreviewControl.ALPHA_BAR, GraphIdleShowcase.paletteControl(4));
    }

    @Test
    void thePaletteCameraLeansIntoTheHighlightedControlAndSettlesAtWindowEdges() {
        double step = GraphIdlePalette.TOUR_SECONDS;
        // 窗界两侧连续。 / Continuous across window edges.
        for (int w = 1; w <= 4; w++) {
            double edge = w * step;
            var before = GraphIdleShowcase.Shot.palette(edge - 0.01);
            var after = GraphIdleShowcase.Shot.palette(edge);
            assertEquals(before.scale(), after.scale(), 0.01);
            assertEquals(before.targetX(), after.targetX(), 0.5);
        }
        // 中段俯身量：相对基础环绕曲线恰为 +0.26 缩放与控件取景平移。
        // Mid-window lean: exactly +0.26 zoom plus the control's framing shift over the base orbit.
        for (int w = 1; w <= 4; w++) {
            double mid = (w + 0.5) * step;
            double angle = mid / GraphIdlePalette.SECONDS * Math.PI * 2;
            float baseScale = (float) (1.03 + 0.11 * Math.sin(angle));
            double baseX = 30 * Math.sin(angle + 0.4);
            var lean = GraphIdleShowcase.Shot.palette(mid);
            assertEquals(baseScale + 0.26, lean.scale(), 1e-4);
            int centerX = ColorPickerWidget.previewControlRect(GraphIdleShowcase.paletteControl(w)).centerX();
            assertEquals(baseX + (centerX - ColorPickerWidget.WIDTH / 2.0) * 0.8, lean.targetX(), 1e-3);
        }
        // 总起窗保持纯环绕。 / The intro window keeps the plain orbit.
        double introMid = 0.5 * step;
        double introAngle = introMid / GraphIdlePalette.SECONDS * Math.PI * 2;
        assertEquals(1.03 + 0.11 * Math.sin(introAngle), GraphIdleShowcase.Shot.palette(introMid).scale(), 1e-4);
    }
}
