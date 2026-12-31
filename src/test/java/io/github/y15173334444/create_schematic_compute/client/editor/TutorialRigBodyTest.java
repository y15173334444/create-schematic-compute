package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Pose;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Channel.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class TutorialRigBodyTest {
    private static final Matrix4f IDENTITY = new Matrix4f();
    private static TutorialDragonModel model;

    @BeforeAll
    static void load() throws IOException {
        assumeTrue(Files.exists(Path.of("assets-src/starry_night/starry_night.bbmodel")));
        String path = "/assets/create_schematic_compute/tutorial/starry_night.bin";
        try (var stream = TutorialRigBodyTest.class.getResourceAsStream(path)) {
            assertNotNull(stream);
            model = new TutorialDragonModel(stream);
        }
    }

    private static int bone(String name) {
        for (int i = 0; i < model.bones.length; i++) if (model.bones[i].name().equals(name)) return i;
        throw new AssertionError(name);
    }

    private static Matrix4f local(int i) {
        return new Matrix4f(model.pose[model.bones[i].parent()]).invert().mul(model.pose[i]);
    }

    private static void apply(Pose pose) {
        var blend = new TutorialDragonModel.Blend();
        blend.controls.setPose(pose);
        assertTrue(model.sample("dialogue.listen", 0, IDENTITY, blend));
    }

    @Test
    void bothWingPathsReplayEveryFeatherAndLeaveUncontrolledWingsAlone() {
        for (boolean fold : new boolean[]{false, true}) {
            for (float amount : new float[]{0, 0.3f, 0.5f, 1}) {
                var pose = Pose.builder().wings(amount).folding(fold).build();
                float frame = fold ? 84 + 72 * (1 - amount) : 84 * amount;
                assertWing(pose, "Wing_L", "entrance.full", frame);
                assertWing(pose, "Wing_R", "entrance.full", frame);
            }
        }
        var left = Pose.builder().set(WING_LEFT, 1).build();
        assertWing(left, "Wing_L", "entrance.full", 84);
        assertWing(left, "Wing_R", "dialogue.listen", 0);
        var split = Pose.builder().set(WING_LEFT, 0.25f).set(WING_RIGHT, 0.75f).build();
        assertWing(split, "Wing_L", "entrance.full", 21);
        assertWing(split, "Wing_R", "entrance.full", 63);
    }

    private static void assertWing(Pose pose, String name, String clip, float frame) {
        assertTrue(model.sample(clip, frame / 24.0, IDENTITY));
        // 父骨排在子骨之前。比较局部矩阵可排除胸部起伏，同时覆盖飞羽位移。
        // Parents come first. Local matrices exclude chest motion and retain feather translations.
        int root = bone(name);
        var expected = new Matrix4f[model.bones.length];
        expected[root] = local(root);
        for (int i = root + 1; i < expected.length; i++) {
            if (expected[model.bones[i].parent()] != null) expected[i] = local(i);
        }
        apply(pose);
        for (int i = root; i < expected.length; i++) {
            if (expected[i] != null)
                assertTrue(expected[i].equals(local(i), 0.0002f), model.bones[i].name() + " at " + frame);
        }
    }

    @Test
    void weightShiftBendsBothLegsWithoutSlidingOrTiltingTheClaws() {
        for (int shift : new int[]{-1, 1}) {
            var builder = Pose.builder().set(WEIGHT_SHIFT, shift);
            assertPlanted(builder.build());
            for (int breath : new int[]{-1, 1}) assertPlanted(builder.set(BREATH, breath).build());
        }
    }

    private static void assertPlanted(Pose pose) {
        apply(pose);
        var point = new Vector3f();
        for (String side : new String[]{"_L", "_R"}) {
            assertFalse(local(bone("Shin" + side)).equals(IDENTITY, 0.0001f));
            // 关节只绕枢轴屈伸，足爪每个角点都应留在原位。
            // Joints rotate around their pivots. Every claw corner stays planted in model space.
            for (String part : new String[]{"Thigh", "Shin", "Tarsus", "Foot"}) {
                int i = bone(part + side);
                var pivot = model.bones[i].origin();
                assertTrue(local(i).transformPosition(pivot, point).distance(pivot) < 0.002f, part + side);
            }
            int foot = bone("Foot" + side);
            for (var cube : model.cubes) {
                if (cube.bone() != foot) continue;
                for (var corner : cube.corners())
                    assertTrue(model.pose[foot].transformPosition(corner, point).distance(corner) < 0.002f, "Foot" + side);
            }
        }
    }

    @Test
    void breathingAlonePreservesThePlantedFeetDuringAnEntranceCrouch() {
        double time = 16.5 / 24;
        assertTrue(model.sample("entrance.full", time, IDENTITY));
        var left = new Matrix4f(model.pose[bone("Foot_L")]);
        var right = new Matrix4f(model.pose[bone("Foot_R")]);
        var chest = new Matrix4f(model.pose[bone("Thorax")]);
        var blend = new TutorialDragonModel.Blend();
        for (int breath : new int[]{-1, 1}) {
            blend.controls.setPose(Pose.builder().set(BREATH, breath).build());
            assertTrue(model.sample("entrance.full", time, IDENTITY, blend));
            assertFalse(chest.equals(model.pose[bone("Thorax")], 0.0001f));
            assertTrue(left.equals(model.pose[bone("Foot_L")], 0.002f));
            assertTrue(right.equals(model.pose[bone("Foot_R")], 0.002f));
            chest.set(model.pose[bone("Thorax")]);
        }
    }

    @Test
    void tailAnglesAreSharedByFourJointsAndTheBladeFollowsRigidly() {
        for (int sign : new int[]{-1, 1}) {
            int yaw = 24 * sign, pitch = sign < 0 ? -10 : 12;
            apply(Pose.builder().tail(yaw, pitch).build());
            double totalYaw = 0, totalPitch = 0;
            for (int i = 1; i <= 4; i++) {
                var joint = local(bone("Tail_0" + i));
                double y = -Math.toDegrees(Math.asin(joint.m02()));
                double x = -Math.toDegrees(Math.atan2(joint.m12(), joint.m22()));
                assertTrue(y * sign > 0 && x * sign > 0, "Tail_0" + i);
                totalYaw += y;
                totalPitch += x;
            }
            assertEquals(yaw, totalYaw, 0.01);
            assertEquals(pitch, totalPitch, 0.01);
            for (String part : new String[]{"Caudal_blade", "Blade_01", "Blade_02", "Blade_03"})
                assertTrue(model.pose[bone("Tail_04")].equals(model.pose[bone(part)], 0.0001f), part);
        }
    }
}
