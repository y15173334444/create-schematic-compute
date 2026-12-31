package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Pose;
import io.github.y15173334444.create_schematic_compute.client.editor.WireGeometry.Pt;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Channel.*;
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
                assertDuration(transition);
                samePose("dialogue." + from, 0, transition, 0);
                samePose("dialogue." + to, 0, transition, 2);
            }
        }
    }

    private static void assertDuration(String clip) {
        assertEquals(Math.round(model.frames(clip) * 1000f / 24), TutorialPortrait.durationMs(clip), clip);
    }

    @Test
    void practiceClipsJoinListeningAndReserveTheFullNodForSuccess() {
        for (String clip : new String[]{"reaction.follow", "reaction.correct", "reaction.retry"}) {
            samePose("dialogue.listen", 0, clip, 0);
            samePose("dialogue.listen", 0, clip, model.frames(clip) / 24.0);
            if (!clip.equals("reaction.follow")) assertDuration(clip);
        }
        assertEquals(8.77, pitch("reaction.correct", 13), 0.01);
        assertEquals(3.57, pitch("reaction.retry", 10), 0.01);
        assertEquals(3.91, pitch("dialogue.listen", 66), 0.02);
        assertTrue(model.sample("dialogue.curious", 21 / 24.0, IDENTITY));
        var head = local("Head");
        assertEquals(-14.85, Math.toDegrees(Math.atan2(head.m01(), head.m00())), 0.01);
    }

    private static double pitch(String clip, int frame) {
        assertTrue(model.sample(clip, frame / 24.0, IDENTITY));
        var head = local("Head");
        return -Math.toDegrees(Math.atan2(head.m12(), head.m22()));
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
                "idle.daily", "reaction.follow", "reaction.correct", "reaction.retry"}) {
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

    @Test
    void gazeLeadsTheHeadAndNeckAndNeverAccumulatesAcrossCuts() {
        var voice = new TutorialSpeech();
        voice.sample("5", 72);
        var blend = new TutorialDragonModel.Blend();
        var area = new TutorialUi.Box(10, 20, 200, 100);
        var target = new Pt(210, 120);
        assertTrue(model.sample("reaction.follow", 1, IDENTITY, blend, voice));
        var neutral = snapshot();
        var iris = local("Iris_R");
        var head = local("Head");
        var neck = local("Neck_arch");
        blend.gaze.tick(target, area, 55);
        model.sample("reaction.follow", 1, IDENTITY, blend, voice);
        var eyeStep = local("Iris_R");
        var headStep = local("Head");
        var neckStep = local("Neck_arch");
        blend.gaze.tick(target, area, 3000);
        model.sample("reaction.follow", 1, IDENTITY, blend, voice);
        var down = local("Iris_R");
        assertEquals(0.14, down.m32(), 0.001);
        assertEquals(-0.38, down.m31(), 0.001);
        assertEquals(-0.81 * down.m32(), down.m30(), 0.001);
        float headPart = (headStep.m02() - head.m02()) / (local("Head").m02() - head.m02());
        float neckPart = (neckStep.m02() - neck.m02()) / (local("Neck_arch").m02() - neck.m02());
        assertTrue((eyeStep.m32() - iris.m32()) / (down.m32() - iris.m32()) > headPart);
        assertTrue(headPart > neckPart && neckPart > 0);
        var hold = snapshot();
        assertTrue(model.sample("reaction.retry", 0, IDENTITY, blend, voice));
        assertArrayEquals(hold, model.pose);
        blend.gaze.tick(new Pt(-500, -500), area, 3000);
        model.sample("reaction.retry", 0.5, IDENTITY, blend, voice);
        assertEquals(-0.34, local("Iris_R").m32(), 0.001);
        assertEquals(0.22, local("Iris_R").m31(), 0.001);
        var jaw = local("Mandible");
        assertEquals(21, -Math.toDegrees(Math.atan2(jaw.m12(), jaw.m22())), 0.01);
        blend.gaze.tick(null, area, 4000);
        model.sample("reaction.follow", 1, IDENTITY, blend, voice);
        assertPose(neutral, "return from gaze");
    }

    private static final TutorialUi.Layout[] LAYOUTS = {
            new TutorialUi.Layout(320, 240), new TutorialUi.Layout(427, 240), new TutorialUi.Layout(640, 360),
            new TutorialUi.Layout(960, 320), new TutorialUi.Layout(1280, 960), new TutorialUi.Layout(1920, 1080)
    };

    @Test
    void manualHeadAnglesAreDistributedOnceAndReleaseRestoresTheUneditedCut() {
        var controlled = new TutorialDragonModel.Blend();
        var reference = new TutorialDragonModel.Blend();
        var head = Pose.builder().head(18, -28, 22).build();
        controlled.controls.setPose(head);
        String[] chain = {"Neck_base", "Neck_arch", "Head"};
        model.sample("dialogue.listen", 0, IDENTITY);
        Vector3f[] rest = new Vector3f[chain.length];
        for (int i = 0; i < chain.length; i++) rest[i] = local(chain[i]).getEulerAnglesZYX(new Vector3f());
        for (String clip : new String[]{"dialogue.curious", "transition.curious_to_listen", "reaction.correct"}) {
            for (double time : new double[]{0, 0.075, 0.15}) {
                model.sample(clip, time, IDENTITY, reference);
                model.sample(clip, time, IDENTITY, controlled);
                var total = new Vector3f();
                for (int i = 0; i < chain.length; i++) {
                    var delta = local(chain[i]).getEulerAnglesZYX(new Vector3f()).sub(rest[i]);
                    assertTrue(delta.x < 0 && delta.y < 0 && delta.z > 0);
                    total.add(delta);
                }
                assertEquals(-18, Math.toDegrees(total.x), .002);
                assertEquals(-28, Math.toDegrees(total.y), .002);
                assertEquals(22, Math.toDegrees(total.z), .002);
            }
        }
        controlled.controls.reset();
        model.sample("dialogue.explain", 0, IDENTITY, reference);
        var expected = snapshot();
        model.sample("dialogue.explain", 0, IDENTITY, controlled);
        assertArrayEquals(expected, model.pose);
    }

    @Test
    void winkingClosesBothLidsOnOneSideAndCrestUsesAuthoredRotations() {
        model.sample("reaction.correct", 12 / 24.0, IDENTITY);
        var closedBrow = local("Brow_R");
        var closedLid = local("Lower_lid_R");
        model.sample("dialogue.curious", 21 / 24.0, IDENTITY);
        var names = new String[]{"Brow_L", "Lower_lid_L", "Crest_C", "Crest_L", "Crest_R"};
        Matrix4f[] raised = new Matrix4f[names.length];
        for (int i = 0; i < names.length; i++) raised[i] = local(names[i]);
        var blend = new TutorialDragonModel.Blend();
        blend.controls.setPose(Pose.builder().brows(1).set(BLINK_RIGHT, 1).set(CREST, 1).build());
        model.sample("dialogue.listen", 0, IDENTITY, blend);
        assertTrue(local("Brow_R").equals(closedBrow, .0001f));
        assertTrue(local("Lower_lid_R").equals(closedLid, .0001f));
        for (int i = 0; i < names.length; i++) assertTrue(local(names[i]).equals(raised[i], .0001f), names[i]);
    }

    @Test
    void capturedOpenEyesAndSilentBeakBeatTheAuthoredBlinkSpeechAndGaze() {
        var blend = new TutorialDragonModel.Blend();
        var speech = new TutorialSpeech();
        speech.sample("5", 72);
        blend.gaze.tick(new Pt(0, 0), new TutorialUi.Box(0, 0, 200, 150), 2000);
        model.sample("dialogue.listen", 0, IDENTITY);
        var head = local("Head");
        var brow = local("Brow_L");
        var eye = local("Lower_lid_L");
        assertTrue(blend.controls.capture(Pose.builder().blink(0).look(1, 1).set(JAW_OPEN, 0).build(), 0, 1));
        model.sample("reaction.correct", .5, IDENTITY, blend, speech);
        assertTrue(local("Head").equals(head, .0001f));
        assertTrue(local("Brow_L").equals(brow, .0001f));
        assertTrue(local("Lower_lid_L").equals(eye, .0001f));
        assertEquals(.14, local("Iris_R").m32(), .0001);
        assertEquals(-.38, local("Iris_R").m31(), .0001);
        assertEquals(.81 * .14, local("Iris_L").m30(), .0001);
        assertTrue(local("Mandible").equals(IDENTITY, .0001f));
        blend.controls.tick(340);
        model.sample("reaction.correct", .5, IDENTITY, blend, speech);
        var jaw = local("Mandible");
        assertEquals(10.5, -Math.toDegrees(Math.atan2(jaw.m12(), jaw.m22())), .001);
        blend.controls.tick(160);
        model.sample("reaction.correct", .5, IDENTITY, blend, speech);
        var released = snapshot();
        blend.controls.reset();
        model.sample("reaction.correct", .5, IDENTITY, blend, speech);
        assertArrayEquals(released, model.pose);
    }

    @Test
    void standaloneSeeksAreIndependentOfPreviousClipsAndDriveAnUnkeyedJaw() throws IOException {
        try (var stream = getClass().getResourceAsStream(ASSETS + "tutorial/starry_night.bin")) {
            var sampler = new StarryNightSampler(stream);
            assertEquals(14, sampler.clips().size());
            assertEquals(model.bones.length, sampler.boneCount());
            sampler.sample("entrance.full", 3.5);
            sampler.controls().setPose(Pose.builder().set(JAW_OPEN, 1).build());
            sampler.sample("dialogue.listen", 0);
            model.sample("dialogue.listen", 0, IDENTITY);
            var tmp = new Matrix4f();
            for (int i = 0; i < sampler.boneCount(); i++) {
                assertEquals(model.bones[i].parent(), sampler.parent(i));
                if (sampler.name(i).equals("Mandible")) {
                    var jaw = new Matrix4f(model.pose[sampler.parent(i)]).invert().mul(sampler.transform(i, tmp));
                    assertEquals(21, -Math.toDegrees(Math.atan2(jaw.m12(), jaw.m22())), .001);
                } else assertEquals(model.pose[i], sampler.transform(i, tmp));
            }
            assertThrows(IllegalArgumentException.class, () -> sampler.sample("missing", 0));
            assertThrows(IllegalArgumentException.class, () -> sampler.sample("idle.daily", Double.NaN));
        }
    }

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
                    "reaction.follow", "reaction.correct", "reaction.retry",
                    "transition.listen_to_explain", "transition.explain_to_listen", "transition.listen_to_curious",
                    "transition.curious_to_listen", "transition.explain_to_curious", "transition.curious_to_explain"}) {
                int frames = model.frames(clip);
                for (int frame = 0; frame <= frames; frame += 3) {
                    fits(clip, frame, true, portrait, null);
                    fits(clip, frame, true, portrait, voice);
                }
            }
        }
    }

    @Test
    void trackingTheCanvasCornersKeepsTheCrestAndOpenBeakInsideThePortrait() {
        var voice = new TutorialSpeech();
        voice.sample("5", 72);
        for (var layout : new TutorialUi.Layout[]{LAYOUTS[0], LAYOUTS[LAYOUTS.length - 1]}) {
            var area = layout.canvas();
            for (int x : new int[]{area.x(), area.right()}) for (int y : new int[]{area.y(), area.bottom()}) {
                for (String clip : new String[]{"reaction.follow", "reaction.retry", "dialogue.listen",
                        "dialogue.explain", "transition.listen_to_explain"}) {
                    var blend = new TutorialDragonModel.Blend();
                    blend.gaze.tick(new Pt(x, y), area, 3000);
                    for (int f = 0; f <= model.frames(clip); f += 2) {
                        fits(clip, f, true, layout.portrait(), voice, blend);
                    }
                }
            }
        }
    }

    @Test
    void controlledPortraitContainsTheCrestAndJawAtCombinedLimits() {
        var blend = new TutorialDragonModel.Blend();
        for (float pitch : new float[]{HEAD_PITCH.min, 0, 9, HEAD_PITCH.max}) {
            for (float yaw : new float[]{HEAD_YAW.min, 0, HEAD_YAW.max}) {
                for (float roll : new float[]{HEAD_ROLL.min, 0, HEAD_ROLL.max}) {
                    checkExtremes(blend, Pose.builder().head(pitch, yaw, roll).set(JAW_OPEN, 1));
                }
            }
        }
    }

    private static void checkExtremes(TutorialDragonModel.Blend blend, Pose.Builder pose) {
        for (float crest : new float[]{0, .5f, 1}) {
            for (int shift : new int[]{-1, 1}) {
                blend.controls.setPose(pose.set(CREST, crest).set(WEIGHT_SHIFT, shift).set(BREATH, shift).build());
                fits("dialogue.listen", 0, true, LAYOUTS[0].portrait(), null, blend);
                fits("dialogue.listen", 0, true, LAYOUTS[LAYOUTS.length - 1].portrait(), null, blend);
            }
        }
    }

    private static void fits(String clip, int frame, boolean portrait, TutorialUi.Box viewport, TutorialSpeech voice) {
        fits(clip, frame, portrait, viewport, voice, null);
    }

    private static void fits(String clip, int frame, boolean portrait, TutorialUi.Box viewport, TutorialSpeech voice,
                             TutorialDragonModel.Blend blend) {
        int w = viewport.w(), h = viewport.h();
        boolean controlled = portrait && blend != null && blend.controls.hasSource();
        var camera = controlled ? TutorialDragon.Camera.controlledPortrait(w, h)
                : TutorialDragon.Camera.at(clip, frame / 24.0, portrait, w, h);
        assertTrue(model.sample(clip, frame / 24.0, camera.view(), blend, voice));
        var point = new Vector3f();
        float left = Float.MAX_VALUE, right = -Float.MAX_VALUE, low = Float.MAX_VALUE, high = -Float.MAX_VALUE;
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
                low = Math.min(low, point.y);
                high = Math.max(high, point.y);
                if (Math.abs(point.x - camera.centerX()) * camera.scale() >= w / 2f
                        || Math.abs(point.y - camera.centerY()) * camera.scale() >= h / 2f) {
                    fail(clip + " frame " + frame + " cropped " + model.bones[cube.bone()].name() + " in " + viewport);
                }
            }
        }
        // 近景下头部至少占短边的一半，防止误用全景镜头也能通过边界检查。
        // Require a readable head size so a wide shot cannot pass the portrait check.
        // 大角度转向镜头时，喙和冠羽的投影会缩短。 / Turning towards the lens foreshortens the beak and crest.
        float span = controlled ? Math.max(right - left, high - low) : right - left;
        if (portrait) assertTrue(span * camera.scale() >= Math.min(w, h) * .5f,
                () -> clip + " frame " + frame + " too small in " + viewport);
    }
}
