package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.editor.PoseSession.Frame;
import io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Pose;
import org.joml.Matrix4f;

import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;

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
            });
        }
        System.out.println("PASS BlendTest " + sampler.boneCount() + " bones");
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
