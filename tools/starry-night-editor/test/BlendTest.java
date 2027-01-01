package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.editor.MotionSequence.Ease;
import io.github.y15173334444.create_schematic_compute.client.editor.MotionSequence.Sample;
import io.github.y15173334444.create_schematic_compute.client.editor.PartTiming.Part;
import io.github.y15173334444.create_schematic_compute.client.editor.PoseSession.Frame;
import io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Pose;
import org.joml.Matrix4f;

import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;
import java.awt.image.BufferedImage;
import java.util.Arrays;

import static io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Channel.*;

/** 用真实 SN1 对照单片与跨片段采样。 / Compare offline blends against the original SN1 player. */
public final class BlendTest {
    private static StarryNightSampler sampler;

    public static void main(String[] args) throws Exception {
        try (var stream = StarryNightEditor.resource("starry_night.bin")) {
            sampler = new StarryNightSampler(stream);
        }
        var a = new Frame("reaction.correct", 12, Pose.builder().set(JAW_OPEN, 1).set(HEAD_YAW, 22).build());
        var b = new Frame("dialogue.listen", 24, Pose.builder().set(JAW_OPEN, 0).set(BLINK_LEFT, 0).build());
        var start = single(a);
        var end = single(b);
        equal(start, between(a, a, .4f), 0);
        equal(start, between(a, b, 0), 0);
        equal(end, between(a, b, 1), 0);
        var mid = between(a, b, .5f);
        for (int i = 0; i < mid.length; i++)
            assert Math.abs(mid[i].determinant3x3() - 1) < .0001f : sampler.name(i);
        sampler.sample(b.clip(), b.index() / 24.0);
        equal(end, matrices(), 0);

        // 左端沿用底片的闭眼，右端显式睁眼。下颌也要在父骨坐标中比对。
        // Inherit closed eyes at the first key and open explicitly at the second. Compare in parent space.
        var half = single(new Frame("dialogue.listen", 0, Pose.builder().set(JAW_OPEN, .5f).set(BLINK_LEFT, .5f).build()));
        for (String name : new String[]{"Mandible", "Lower_lid_L"}) {
            int i = bone(name);
            assert local(mid, i).equals(local(half, i), .0002f) : name;
            assert !local(mid, i).equals(local(start, i), .0002f) : name;
            assert !local(mid, i).equals(local(end, i), .0002f) : name;
        }

        var open = new Frame("entrance.full", 84, Pose.EMPTY);
        var shut = new Frame("entrance.full", 156, Pose.EMPTY);
        wings(between(new Frame("entrance.full", 0, Pose.EMPTY), open, .5f), 42, 42, true);
        wings(between(open, shut, .5f), 120, 120, true);
        var split = new Frame("idle.daily", 3, Pose.builder().set(WING_LEFT, 1).set(WING_RIGHT, .5f).build());
        wings(between(b, split, .5f), 42, 21, false);
        var fold = new Frame("reaction.retry", 4, Pose.builder().folding(true).wings(.5f).build());
        wings(between(b, fold, .5f), 138, 138, false);
        var span = between(split, fold, .25f);
        equal(span, between(fold, split, .75f), .0003f);
        between(a, b, .91f);
        equal(span, between(split, fold, .25f), 0);
        equal(start, between(a, split, .000001f), .001f);
        equal(single(split), between(a, split, .999999f), .001f);
        partTiming();

        try (var stream = StarryNightEditor.resource("starry_night.png")) {
            var texture = ImageIO.read(stream);
            SwingUtilities.invokeAndWait(() -> {
                var view = new DragonViewport(sampler, texture);
                view.setSize(500, 360);
                sampler.controls().setPose(split.pose());
                view.showBlend(split, fold, .25f);
                view.fit();
                equal(span, matrices(), 0);
                view.thumbnail(b.clip(), b.index(), b.pose(), 80, 60);
                equal(span, matrices(), 0);
                assert sampler.controls().value(WING_LEFT) == 1;
                view.showPose(a.clip(), a.index(), a.pose());
                view.fit();
                equal(start, matrices(), 0);
                splitPreview(view);
            });
        }
        System.out.println("PASS BlendTest " + sampler.boneCount() + " bones");
    }

    // 九个不同进度。身体与双腿逐位匹配，子部位在父骨空间对照原采样。
    // Nine different weights. Match the body and legs exactly, then compare children in parent space.
    private static void partTiming() {
        var a = new Frame("entrance.full", 0, Pose.builder().head(-12, -18, 0).look(-1, 1).blink(1)
                .set(JAW_OPEN, 0).set(CREST, 0).set(WEIGHT_SHIFT, -1).tail(-24, -10).build());
        var b = new Frame("entrance.full", 84, Pose.builder().head(13, 20, 16).look(1, -1).blink(0).brows(1)
                .set(JAW_OPEN, 1).set(CREST, 1).set(WEIGHT_SHIFT, 1).tail(24, 12).build());
        var timing = PartTiming.NONE.with(Part.GAZE, 0, 40).with(Part.BLINK, 55, 95)
                .with(Part.HEAD, 30, 80).with(Part.CREST, 5, 80).with(Part.BODY, 15, 65)
                .with(Part.WING_LEFT, 40, 80).with(Part.WING_RIGHT, 20, 60).with(Part.TAIL, 45, 95);
        var pose = new TimedPose(sampler);
        var split = new Sample(a, b, .5f, Ease.LINEAR, timing);
        var actual = timed(pose, split);
        var body = between(a, b, .7f);
        for (String name : new String[]{"StarryNight", "Thorax", "Pelvis", "Thigh_L", "Shin_L", "Tarsus_L", "Foot_L",
                "Thigh_R", "Shin_R", "Tarsus_R", "Foot_R"}) {
            int i = bone(name);
            assert actual[i].equals(body[i], 0) : name;
        }
        locals(actual, between(a, b, 1), "Iris_L", "Iris_R");
        locals(actual, between(a, b, 0), "Brow_L", "Brow_R", "Lower_lid_L", "Lower_lid_R");
        locals(actual, between(a, b, .5f), "Mandible");
        locals(actual, between(a, b, .4f), "Neck_base", "Neck_arch", "Head");
        locals(actual, between(a, b, .6f), "Crest_C", "Crest_L", "Crest_R");
        locals(actual, between(a, b, .1f), "Tail_01", "Tail_02", "Tail_03", "Tail_04", "Caudal_blade",
                "Blade_01", "Blade_02", "Blade_03");
        wings(actual, 21, 63, true);

        // 保持、端点和未设时序的片段直接复现原矩阵，来回定位不累积误差。
        // Holds, endpoints and untimed segments reproduce the original matrices. Seeking cannot accumulate error.
        for (var ease : Ease.values()) {
            for (float t : new float[]{0, .33f, 1}) {
                var original = between(a, b, ease.weight(t));
                equal(original, timed(pose, new Sample(a, b, t, ease, PartTiming.NONE)), 0);
                if (t == 0 || t == 1 || ease == Ease.HOLD)
                    equal(original, timed(pose, new Sample(a, b, t, ease, timing)), 0);
            }
        }
        equal(actual, timed(pose, split), 0);
    }

    private static Matrix4f[] timed(TimedPose pose, Sample sample) {
        pose.sample(sample);
        var result = new Matrix4f[sampler.boneCount()];
        Arrays.setAll(result, i -> pose.transform(i, new Matrix4f()));
        return result;
    }

    private static void locals(Matrix4f[] actual, Matrix4f[] expected, String... names) {
        for (String name : names) {
            int i = bone(name);
            assert local(actual, i).equals(local(expected, i), .0003f) : name;
        }
    }

    // 只让左翼到位。适配镜头和缩略图前后均应与手摆单翼逐像素一致。
    // Only the left wing has arrived. Fitting and generating thumbnails must match a manually posed wing.
    private static void splitPreview(DragonViewport view) {
        var key = new Frame("dialogue.listen", 24, Pose.EMPTY);
        var open = new Frame(key.clip(), key.index(), Pose.builder().wings(1).build());
        var timing = PartTiming.NONE;
        for (var part : Part.values())
            timing = part == Part.WING_LEFT ? timing.with(part, 0, 40) : timing.with(part, 60, 100);
        view.showPose(key.clip(), key.index(), Pose.builder().set(WING_LEFT, 1).build());
        view.fit();
        var expected = render(view);
        var thumbnail = view.thumbnail(open.clip(), open.index(), open.pose(), 80, 60);
        view.showBlend(new Sample(key, open, .5f, Ease.LINEAR, timing));
        view.fit();
        assert Arrays.equals(expected, render(view));
        var after = view.thumbnail(open.clip(), open.index(), open.pose(), 80, 60);
        assert Arrays.equals(thumbnail.getRGB(0, 0, 80, 60, null, 0, 80), after.getRGB(0, 0, 80, 60, null, 0, 80));
        view.fit();
        assert Arrays.equals(expected, render(view));
    }

    private static int[] render(DragonViewport view) {
        int w = view.getWidth(), h = view.getHeight();
        var image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        var g = image.createGraphics();
        view.printAll(g);
        g.dispose();
        return image.getRGB(0, 0, w, h, null, 0, w);
    }

    // 排除胸部运动，逐骨检查翼腕及每根飞羽。 / Exclude chest motion and check every wrist and feather.
    private static void wings(Matrix4f[] actual, int left, int right, boolean includeRoot) {
        int[] frames = {left, right};
        for (int side = 0; side < 2; side++) {
            var expected = single(new Frame("entrance.full", frames[side], Pose.EMPTY));
            int root = bone(side == 0 ? "Wing_L" : "Wing_R");
            for (int i = root; i < actual.length; i++) {
                int parent = i;
                while (parent != root && parent >= 0) parent = sampler.parent(parent);
                if (parent == root && (i != root || includeRoot))
                    assert local(actual, i).equals(local(expected, i), .0003f) : sampler.name(i);
            }
        }
    }

    private static int bone(String name) {
        for (int i = 0; i < sampler.boneCount(); i++) if (name.equals(sampler.name(i))) return i;
        throw new AssertionError(name);
    }

    private static Matrix4f local(Matrix4f[] pose, int i) {
        return new Matrix4f(pose[sampler.parent(i)]).invert().mul(pose[i]);
    }

    private static Matrix4f[] single(Frame key) {
        sampler.controls().setPose(key.pose());
        sampler.sample(key.clip(), key.index() / 24.0);
        return matrices();
    }

    private static Matrix4f[] between(Frame a, Frame b, float weight) {
        sampler.sampleBetween(a.clip(), a.index(), a.pose(), b.clip(), b.index(), b.pose(), weight);
        return matrices();
    }

    private static Matrix4f[] matrices() {
        var pose = new Matrix4f[sampler.boneCount()];
        for (int i = 0; i < pose.length; i++) pose[i] = sampler.transform(i, new Matrix4f());
        return pose;
    }

    private static void equal(Matrix4f[] expected, Matrix4f[] actual, float delta) {
        for (int i = 0; i < expected.length; i++) assert expected[i].equals(actual[i], delta) : sampler.name(i);
    }
}
