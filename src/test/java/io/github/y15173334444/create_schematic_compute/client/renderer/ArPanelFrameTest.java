package io.github.y15173334444.create_schematic_compute.client.renderer;

import io.github.y15173334444.create_schematic_compute.client.editor.EditorPerfSettings;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** 同屏名额、画面裁剪和输入反投影。 / Local slots, frustum visibility and inverse projection. */
class ArPanelFrameTest {
    private static final ArPanelBasis.Basis FRONT = new ArPanelBasis.Basis(
        new Vector3f(1, 0, 0), new Vector3f(0, 1, 0), new Vector3f(0, 0, 1));

    @Test
    void defaultLimitPinsTheEditorButKeepsAllScreensInDistanceOrder() {
        var ids = new ArrayList<>(List.of(1, 2, 3, 4, 5, 6, 7, 8));
        var rng = new Random(76);
        for (int round = 0; round < 50; round++) {
            java.util.Collections.shuffle(ids, rng);
            var candidates = new ArrayList<ArPanelFrame.Choice<Integer>>();
            for (int id : ids) candidates.add(new ArPanelFrame.Choice<>(id, id, id == 8, id * id));
            var selection = ArPanelFrame.select(candidates, EditorPerfSettings.DEFAULT_AR_PANEL_CONTENT);
            assertEquals(List.of(8, 1, 2, 3), selection.contents());
            assertEquals(List.of(1, 2, 3, 4, 5, 6, 7, 8), selection.panels());
        }
    }

    @Test
    void changingContentLimitPreservesEveryScreenAndBreaksTiesByEntityId() {
        var candidates = new ArrayList<ArPanelFrame.Choice<Integer>>();
        for (int id = 18; id > 0; id--) candidates.add(new ArPanelFrame.Choice<>(id, id, false, 4));
        var ids = java.util.stream.IntStream.rangeClosed(1, 18).boxed().toList();
        for (int limit : List.of(16, 1, 4, 16)) {
            var selection = ArPanelFrame.select(candidates, limit);
            assertEquals(ids, selection.panels());
            assertEquals(ids.subList(0, limit), selection.contents());
        }
    }

    @Test
    void openingABlankPanelAtLimitOneTransfersContentWithoutDisplacingAPanel() {
        var choices = new ArrayList<>(List.of(new ArPanelFrame.Choice<>(1, 1, false, 2),
            new ArPanelFrame.Choice<>(2, 2, false, 5)));
        var before = ArPanelFrame.select(choices, 1);
        assertEquals(List.of(1), before.contents());
        assertTrue(before.panels().contains(2));
        choices.set(1, new ArPanelFrame.Choice<>(2, 2, true, 5));
        var editing = ArPanelFrame.select(choices, 1);
        assertEquals(List.of(2), editing.contents());
        assertEquals(before.panels(), editing.panels());
        assertEquals(List.of(2, 1), ArPanelFrame.select(choices, 16).contents());
    }

    @Test
    void rejectsOutOfViewButKeepsVisibleSliversAndTheHeader() {
        var projection = new Matrix4f().perspective((float) Math.PI / 2, 1, 0.05f, 32);
        var frame = new ArPanelFrame(Vec3.ZERO, projection, new Matrix4f());
        assertTrue(frame.intersects(0, 0, -4, FRONT, 1, 0.5f));
        assertTrue(frame.intersects(4.95, 0, -4, FRONT, 1, 0.5f));
        assertTrue(frame.intersects(0, -4.6, -4, FRONT, 1, 0.5f), "only the top handle remains");
        assertFalse(frame.intersects(0, 4.6, -4, FRONT, 1, 0.5f));
        assertFalse(frame.intersects(5.2, 0, -4, FRONT, 1, 0.5f));
        assertFalse(frame.intersects(0, 0, 2, FRONT, 1, 0.5f));
        assertFalse(frame.intersects(0, 0, -33, FRONT, 1, 0.5f));
    }

    @Test
    void cameraTranslationRotationAndDynamicFovRoundTripToTheSameHudPixel() {
        var eye = new Vec3(20_123_456.75, 90, -20_789_321.125);
        var projection = new Matrix4f().perspective(1.08f, 1919f / 1079, 0.05f, 1024)
            .rotateZ(0.12f).translate(0.05f, -0.13f, 0.1f);
        var view = new Matrix4f().rotateX(0.2f).rotateY(-0.8f);
        var frame = new ArPanelFrame(eye, projection, view);
        var clip = new Matrix4f(projection).mul(view);
        projection.identity();
        view.identity();
        assertEquals(clip, new Matrix4f(frame.projection).mul(frame.view));
        for (double x : new double[]{0, 177.5, 320, 639}) {
            for (double y : new double[]{0, 180, 359}) {
                var ray = frame.unproject(x, y, 640, 360);
                assertNotNull(ray);
                assertEquals(1, ray.direction().length(), 1e-5);
                Vec3 offset = ray.origin().subtract(eye);
                for (float t : new float[]{0.3f, 4, 16}) {
                    var point = new Vector3f(ray.direction()).mul(t)
                        .add((float) offset.x, (float) offset.y, (float) offset.z);
                    var ndc = clip.transformProject(point);
                    assertEquals(x, (ndc.x + 1) * 320, 0.002);
                    assertEquals(y, (1 - ndc.y) * 180, 0.002);
                }
            }
        }
    }

    @Test
    void pointerIsUnavailableWithoutAUsableWorldFrame() {
        var frame = new ArPanelFrame(Vec3.ZERO, new Matrix4f().zero(), new Matrix4f());
        assertNull(frame.unproject(2, 3, 0, 10));
        assertNull(frame.unproject(2, 3, 10, 0));
        assertNull(frame.unproject(2, 3, 10, 10));
    }
}
