package io.github.y15173334444.create_schematic_compute.client.editor;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class TutorialDragonTest {
    private static final Path ART = Path.of("assets-src/starry_night");
    private static final String ASSETS = "/assets/create_schematic_compute/";
    private static final Matrix4f IDENTITY = new Matrix4f();
    private static TutorialDragonModel model;

    @BeforeAll
    static void load() throws IOException {
        // 归档源码没有美术源文件。 / Source archives omit the art files.
        assumeTrue(Files.exists(ART.resolve("starry_night.bbmodel")));
        try (var stream = TutorialDragonTest.class.getResourceAsStream(ASSETS + "tutorial/starry_night.bin")) {
            assertNotNull(stream);
            model = new TutorialDragonModel(stream);
        }
    }

    @Test
    void runtimeIncludesArtNoticeAndOnlyPlayableClips() throws IOException {
        try (var license = getClass().getResourceAsStream("/META-INF/LICENSE-StarryNight.txt");
             var texture = getClass().getResourceAsStream(ASSETS + "textures/gui/starry_night.png")) {
            assertNotNull(license);
            assertNotNull(texture);
            assertArrayEquals(Files.readAllBytes(ART.resolve("LICENSE")), license.readAllBytes());
            assertArrayEquals(Files.readAllBytes(ART.resolve("starry_night.png")), texture.readAllBytes());
        }
        assertEquals(246, model.bones.length);
        assertEquals(1231, model.cubes.length);
        assertFalse(model.sample("pose.measure", 0, IDENTITY));
        assertFalse(model.sample("showcase.dialogue", 0, IDENTITY));
        assertThrows(IOException.class, () -> new TutorialDragonModel(new ByteArrayInputStream(new byte[4])));
    }

    @Test
    void entranceHasFullWingspanAndPlantedFeet() {
        var point = new Vector3f();
        for (int frame : new int[]{0, 36, 84, 127, 156}) {
            assertTrue(model.sample("entrance.full", frame / 24.0, IDENTITY));
            float left = Float.MAX_VALUE, right = -Float.MAX_VALUE, floor = Float.MAX_VALUE;
            for (var cube : model.cubes) {
                for (var vertex : cube.corners()) {
                    model.pose[cube.bone()].transformPosition(vertex, point);
                    left = Math.min(left, point.x);
                    right = Math.max(right, point.x);
                    floor = Math.min(floor, point.y);
                }
            }
            assertEquals(0, floor, 0.002, "feet in frame " + frame);
            if (frame == 84) assertEquals(22 * 16, right - left, 0.002);
            if (frame == 0 || frame == 156) assertTrue(right - left < 40);
        }
    }

    @Test
    void transitionsJoinActualPosesAndHoldAtTheEnd() {
        samePose("entrance.full", 6.5, "dialogue.listen", 0);
        samePose("entrance.full", 9, "dialogue.listen", 0);
        samePose("idle.daily", 0.75, "idle.daily", 15.75);
        var moods = new String[]{"listen", "explain", "curious"};
        for (String from : moods) {
            for (String to : moods) {
                if (from.equals(to)) continue;
                String transition = "transition." + from + "_to_" + to;
                samePose("dialogue." + from, 0, transition, 0);
                samePose("dialogue." + to, 0, transition, 2);
            }
        }
    }

    private static void samePose(String a, double start, String b, double end) {
        assertTrue(model.sample(a, start, IDENTITY), a);
        var expected = snapshot();
        assertTrue(model.sample(b, end, IDENTITY), b);
        assertPose(expected, a + " / " + b);
    }

    private static Matrix4f[] snapshot() {
        var expected = new Matrix4f[model.pose.length];
        for (int i = 0; i < model.pose.length; i++) expected[i] = new Matrix4f(model.pose[i]);
        return expected;
    }

    private static void assertPose(Matrix4f[] expected, String label) {
        for (int i = 0; i < model.pose.length; i++) {
            assertTrue(expected[i].equals(model.pose[i], 0.0001f), label + " " + model.bones[i].name());
        }
    }

    private static Matrix4f local(String bone) {
        for (int i = 0; i < model.bones.length; i++) {
            if (model.bones[i].name().equals(bone))
                return new Matrix4f(model.pose[model.bones[i].parent()]).invert().mul(model.pose[i]);
        }
        throw new AssertionError(bone);
    }

    @Test
    void revisedClipsMatchInteriorKeysFromTheMaster() {
        // 新旧转场的端点相同，取头骨的中间关键帧确认打包版本。
        // The endpoints were unchanged. Check interior head keys in the actual runtime resource.
        assertHeadYaw("dialogue.listen", 60, -9.6544914);
        assertHeadYaw("transition.listen_to_explain", 5, -4.2595896);
        assertHeadYaw("transition.explain_to_listen", 5, -3.9881963);
        assertHeadYaw("transition.listen_to_curious", 5, -3.6572044);
        assertHeadYaw("transition.curious_to_listen", 5, -7.6646353);
        assertHeadYaw("transition.explain_to_curious", 5, -3.9099678);
        assertHeadYaw("transition.curious_to_explain", 5, -7.5322103);
    }

    private static void assertHeadYaw(String clip, int frame, double yaw) {
        assertTrue(model.sample(clip, frame / 24.0, IDENTITY));
        assertEquals(yaw, Math.toDegrees(Math.asin(local("Head").m02())), 0.0001, clip);
    }

    @Test
    void allSixMidActionCutsAndIdleWakeKeepTheDisplayedPoseThenRejoinTheMovingTarget() {
        for (String start : new String[]{"dialogue.listen", "dialogue.explain", "dialogue.curious", "idle.daily"}) {
            String from = start.equals("idle.daily") ? "listen" : start.substring("dialogue.".length());
            for (String to : new String[]{"listen", "explain", "curious"}) {
                if (from.equals(to)) continue;
                String transition = "transition." + from + "_to_" + to;
                var blend = new TutorialDragonModel.Blend();
                assertTrue(model.sample(start, start.equals("dialogue.explain") ? 4 : 2.5, IDENTITY, blend));
                var initial = snapshot();
                assertTrue(model.sample(transition, 0, IDENTITY, blend));
                // 切换瞬间连静止子骨也不应产生枢轴舍入偏移。
                // At the cut even resting children must retain their exact transforms.
                assertArrayEquals(initial, model.pose, start + " -> " + transition);
                for (int f = 1; f <= 6; f++) {
                    assertTrue(model.sample(transition, f / 24.0, IDENTITY, blend));
                    for (var bone : model.pose) assertEquals(1, bone.determinant3x3(), 0.0001);
                }
                var end = snapshot();
                assertTrue(model.sample(transition, 0.25, IDENTITY));
                assertPose(end, transition);
            }
        }
    }

    @Test
    void missingJawTrackClosesSmoothlyAndASecondCutCapturesTheBlendedPose() {
        var blend = new TutorialDragonModel.Blend();
        assertTrue(model.sample("dialogue.explain", 4, IDENTITY, blend));
        var jaw = local("Mandible");
        double open = Math.abs(Math.toDegrees(Math.atan2(jaw.m12(), jaw.m22())));
        assertTrue(open > 22 && open < 24);
        for (int step = 0; step <= 15; step++) {
            assertTrue(model.sample("transition.explain_to_listen", step / 60.0, IDENTITY, blend));
            jaw = local("Mandible");
            double t = step / 15.0;
            assertEquals(open * (1 - t*t*(3 - 2*t)), Math.abs(Math.toDegrees(Math.atan2(jaw.m12(), jaw.m22()))), 0.01);
            if (step == 7) {
                var midway = snapshot();
                // 另一幅头像或指南重播不能覆盖本段混合。 / Another portrait or a replay cannot overwrite this blend.
                model.sample("entrance.full", 3.5, IDENTITY);
                model.sample("idle.daily", 3, IDENTITY, new TutorialDragonModel.Blend());
                model.sample("transition.explain_to_listen", step / 60.0, IDENTITY, blend);
                assertPose(midway, "pause");
            }
        }
        assertTrue(model.sample("dialogue.curious", 0.1, IDENTITY, blend));
        var mixed = snapshot();
        assertTrue(model.sample("transition.curious_to_listen", 0, IDENTITY, blend));
        assertPose(mixed, "cut during blend");
    }

    @Test
    void loopAndCameraChangesCannotBringBackAStalePose() {
        var blend = new TutorialDragonModel.Blend();
        var camera = new Matrix4f().rotateY(0.35f);
        model.sample("dialogue.explain", 4, IDENTITY, blend);
        model.sample("dialogue.listen", 0.1, IDENTITY, blend);
        model.sample("dialogue.listen", 0.5, IDENTITY, blend);
        model.sample("dialogue.listen", 5.1, camera, blend);
        var actual = snapshot();
        model.sample("dialogue.listen", 0.1, camera);
        assertPose(actual, "listen loop");
        model.sample("transition.listen_to_curious", 0, IDENTITY, blend);
        var fresh = snapshot();
        model.sample("dialogue.listen", 0.1, IDENTITY);
        assertPose(fresh, "local pose, new camera");
    }

    @Test
    void speechOnlyOverridesTheJawIncludingClipsWithoutAJawTrack() {
        var voice = new TutorialSpeech();
        var base = new TutorialDragonModel.Blend();
        var layered = new TutorialDragonModel.Blend();
        String words = "接线，试试。";
        for (String clip : new String[]{"entrance.full", "dialogue.listen", "transition.listen_to_explain",
                "dialogue.explain", "transition.explain_to_curious", "dialogue.curious", "transition.curious_to_listen",
                "idle.daily"}) {
            for (int frame : new int[]{0, 1, 3, 7, 15, 25, 45, 60, 96}) {
                double time = frame / 24.0;
                // 在原片段下喙张开最大的时刻采样逗号停顿，其他时刻采样首拍峰值。
                // Align the comma pause with the original jaw maximum, and the other samples with the first peak.
                voice.sample(words, frame == 96 ? 280 : 109);
                assertTrue(model.sample(clip, time, IDENTITY, base));
                var original = snapshot();
                assertTrue(model.sample(clip, time, IDENTITY, layered, voice));
                for (int i = 0; i < model.bones.length; i++) {
                    String name = model.bones[i].name();
                    if (!name.equals("Mandible")) assertEquals(original[i], model.pose[i], name);
                }
                var jaw = local("Mandible");
                double opening = -Math.toDegrees(Math.atan2(jaw.m12(), jaw.m22()));
                assertEquals(frame == 96 ? 0 : 18, opening, 0.01, clip);
                assertEquals(1, jaw.determinant3x3(), 0.0001);
            }
        }
    }

    private static final TutorialUi.Layout[] LAYOUTS = {
            new TutorialUi.Layout(320, 240), new TutorialUi.Layout(427, 240), new TutorialUi.Layout(640, 360),
            new TutorialUi.Layout(960, 320), new TutorialUi.Layout(1280, 960), new TutorialUi.Layout(1920, 1080)
    };

    @Test
    void wholeDragonFitsAboveTheCaptionThroughoutTheWingSpread() {
        // 翼尖最高和最靠右的时刻都早于完全展翼。 / The highest and rightmost points precede full span.
        for (var layout : LAYOUTS) {
            var stage = layout.stage();
            for (int frame = 0; frame <= 84; frame++) fits("entrance.full", frame, false, stage, null);
        }
    }

    @Test
    void portraitFitsTheWholeHeadEvenWithTheBeakOpenDuringTransitions() {
        var voice = new TutorialSpeech();
        voice.sample("5", 72); // 数字发音的最大开度。 / Peak opening for a spoken digit.
        for (var layout : LAYOUTS) {
            var portrait = layout.portrait();
            for (String clip : new String[]{"dialogue.listen", "dialogue.explain", "dialogue.curious", "idle.daily",
                    "transition.listen_to_explain", "transition.explain_to_listen", "transition.listen_to_curious",
                    "transition.curious_to_listen", "transition.explain_to_curious", "transition.curious_to_explain"}) {
                int frames = clip.equals("idle.daily") ? 360 : clip.startsWith("transition.") ? 24 : 120;
                for (int frame = 0; frame <= frames; frame += 3) {
                    fits(clip, frame, true, portrait, null);
                    fits(clip, frame, true, portrait, voice);
                }
            }
        }
    }

    private static void fits(String clip, int frame, boolean portrait, TutorialUi.Box viewport, TutorialSpeech voice) {
        int w = viewport.w(), h = viewport.h();
        var camera = TutorialDragon.Camera.at(clip, frame / 24.0, portrait, w, h);
        assertTrue(model.sample(clip, frame / 24.0, camera.view(), null, voice));
        var point = new Vector3f();
        float left = Float.MAX_VALUE, right = -Float.MAX_VALUE;
        for (var cube : model.cubes) {
            if (portrait) {
                int bone = cube.bone();
                while (bone >= 0 && !model.bones[bone].name().equals("Head")) bone = model.bones[bone].parent();
                if (bone < 0) continue;
            }
            for (var vertex : cube.corners()) {
                model.pose[cube.bone()].transformPosition(vertex, point);
                left = Math.min(left, point.x);
                right = Math.max(right, point.x);
                if (Math.abs(point.x - camera.centerX()) * camera.scale() >= w / 2f
                        || Math.abs(point.y - camera.centerY()) * camera.scale() >= h / 2f) {
                    fail(clip + " frame " + frame + " cropped " + model.bones[cube.bone()].name() + " in " + viewport);
                }
            }
        }
        // 近景下头部至少占短边的一半，防止误用全景镜头也能通过边界检查。
        // Require a readable head size so a wide shot cannot pass the portrait check.
        if (portrait) assertTrue((right - left) * camera.scale() >= Math.min(w, h) * 0.5f,
                () -> clip + " frame " + frame + " too small in " + viewport);
    }
}
