package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.editor.DragonViewport.View;
import io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Pose;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** 用合成输入和实际模型核对双眼在画面上的方向。 / Check screen directions with synthetic input and the real model. */
public final class LiveProjectionTest {
    private final StarryNightSampler sampler;
    private final TimedPose stage;
    private final FaceMapper mapper = new FaceMapper();
    private long time;

    private LiveProjectionTest(StarryNightSampler sampler) {
        this.sampler = sampler;
        stage = new TimedPose(sampler);
    }

    public static void main(String[] args) throws Exception {
        try (var in = StarryNightEditor.resource("starry_night.bin")) {
            var test = new LiveProjectionTest(new StarryNightSampler(in));
            test.directions();
            test.releaseAndOffline();
        }
        System.out.println("PASS LiveProjectionTest");
    }

    private void capture(String measurements, boolean mirror) {
        time += 500;
        var frame = FaceMapper.parse("FACE " + time + " 1 " + measurements + " .30 .30 .42 .42 .02");
        var pose = mapper.map(frame, mirror, 1);
        assert sampler.controls().capture(pose, time, 1);
        stage.sampleLive(0);
    }

    // 与视口相同的相机旋转，省略不影响方向的正比例缩放和画面平移。
    // Use the viewport's rotations. Positive scale and screen translation cannot change directions.
    private Vector3f project(String name, View view) {
        var camera = new Matrix4f().rotateX((float) Math.toRadians(view.pitch)).rotateY((float) Math.toRadians(view.yaw));
        for (var cube : stage.cubes()) {
            if (!sampler.name(cube.bone()).equals(name)) continue;
            var center = new Vector3f();
            for (var corner : cube.corners()) center.add(corner);
            return camera.mul(stage.transform(cube.bone(), new Matrix4f()))
                    .transformPosition(center.div(8)).mul(1, -1, 1);
        }
        throw new AssertionError(name);
    }

    private void directions() {
        capture("0 0 0 0 0", false);
        var left = project("Iris_L", View.FRONT);
        var right = project("Iris_R", View.FRONT);
        var portrait = project("Iris_R", View.FACE);
        assert left.x < right.x;
        for (boolean mirror : new boolean[]{false, true}) {
            for (int sign : new int[]{1, -1}) {
                capture("0 0 0 " + .16f * sign + " 0", mirror);
                int direction = mirror ? -sign : sign;
                assert (project("Iris_L", View.FRONT).x - left.x) * direction > 0;
                assert (project("Iris_R", View.FRONT).x - right.x) * direction > 0;
                assert (project("Iris_R", View.FACE).x - portrait.x) * direction > 0;
                capture("0 0 0 0 " + .10f * sign, mirror);
                assert (project("Iris_L", View.FRONT).y - left.y) * sign > 0;
                assert (project("Iris_R", View.FRONT).y - right.y) * sign > 0;
            }
        }
    }

    private void releaseAndOffline() {
        capture("12 20 -15 .16 0", false);
        var key = new PoseSession.Frame("dialogue.listen", 0, Pose.builder().look(1, 0).build());
        stage.sample(key, key, 0);
        for (int i = 0; i < sampler.boneCount(); i++)
            assert stage.transform(i, new Matrix4f()).equals(sampler.transform(i, new Matrix4f()), 0);

        // 转头后在父骨空间度量修正量，确保失跟只淡出一次，其他骨骼保持原样。
        // Measure in the rotated parent's space. Fade exactly once and leave all other bones alone.
        for (float weight : new float[]{1, .5f, 0}) {
            stage.sampleLive(0);
            for (int i = 0; i < sampler.boneCount(); i++) {
                var raw = sampler.transform(i, new Matrix4f());
                var live = stage.transform(i, new Matrix4f());
                if (!sampler.name(i).equals("Iris_L")) {
                    assert live.equals(raw, 0) : sampler.name(i);
                    continue;
                }
                var shift = live.getTranslation(new Vector3f()).sub(raw.getTranslation(new Vector3f()));
                sampler.transform(sampler.parent(i), new Matrix4f()).invert().transformDirection(shift);
                float dz = (TutorialGaze.irisZ(-1) - TutorialGaze.irisZ(1)) * weight;
                assert shift.equals(new Vector3f(TutorialGaze.irisX(true, dz), 0, dz), .0001f) : shift;
            }
            sampler.controls().tick(weight == 1 ? 340 : 160);
        }
    }
}
