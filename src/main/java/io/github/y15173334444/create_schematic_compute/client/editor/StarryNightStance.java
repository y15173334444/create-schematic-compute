package io.github.y15173334444.create_schematic_compute.client.editor;

import org.joml.Vector3f;

import java.io.IOException;
import java.util.Map;

import static io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Channel.*;
import static io.github.y15173334444.create_schematic_compute.client.editor.StarryNightRig.*;
import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialDragonModel.Bone;

/** 胸腹围绕髋部呼吸，重心变化由两条错步的后腿各自吸收。
 *  Breathe around the hip. Solve the staggered hind legs independently when shifting weight. */
final class StarryNightStance {
    private final int chest, hips;
    private final Vector3f pivot, before = new Vector3f(), after = new Vector3f();
    private final Leg left, right;

    StarryNightStance(Map<String, Integer> ids, Bone[] bones, int chest, int hips) throws IOException {
        this.chest = chest;
        this.hips = hips;
        pivot = bones[hips].origin().sub(bones[chest].origin(), new Vector3f());
        left = new Leg(ids, bones, hips, "_L");
        right = new Leg(ids, bones, hips, "_R");
    }

    void apply(StarryNightRig rig, StarryNightControls controls) {
        boolean shift = controls.weight(WEIGHT_SHIFT) > 0;
        if (!shift && controls.weight(BREATH) == 0) return;
        var torso = rig.edit(chest);
        var pelvis = rig.edit(hips);
        float breath = controls.value(BREATH) * 0.6f * RAD;
        if (!shift) {
            // 让胸骨转动前后的髋部枢轴重合，骨盆逆转同样的角度，原有落脚姿势不变。
            // Preserve the hip pivot and counter-rotate the pelvis so the original feet stay planted.
            torso.rotation.transform(pivot, before);
            torso.rotation.rotateX(breath).transform(pivot, after);
            torso.offset.add(before.sub(after));
            pelvis.rotation.rotateLocalX(-breath);
            return;
        }

        // 站姿控制采用模型空间的绝对髋部目标，不把登场时的屈膝量重复加上去。
        // Use an absolute hip target in model space to avoid doubling a crouch from the entrance clip.
        float amount = controls.value(WEIGHT_SHIFT);
        float y = amount * (amount < 0 ? 1.6f : 1.1f), z = amount * .7f;
        float tilt = 1.65f * RAD * amount + breath;
        torso.rotation.rotationX(tilt).transform(pivot, after);
        torso.offset.set(pivot).sub(after).add(0, y, z);
        pelvis.rotation.rotationX(-tilt);
        left.plant(rig, amount, y, z);
        right.plant(rig, amount, y, z);
    }

    private static final class Leg {
        private final int thigh, shin, tarsus, foot;
        private final Vector3f upper, target;
        private final double lengthA, lengthB, angleA, angleB;

        Leg(Map<String, Integer> ids, Bone[] bones, int hips, String side) throws IOException {
            thigh = bind(ids, bones, "Thigh" + side, hips);
            shin = bind(ids, bones, "Shin" + side, thigh);
            tarsus = bind(ids, bones, "Tarsus" + side, shin);
            foot = bind(ids, bones, "Foot" + side, tarsus);
            Vector3f hip = bones[thigh].origin(), knee = bones[shin].origin();
            Vector3f ankle = bones[tarsus].origin(), toe = bones[foot].origin();
            upper = knee.sub(hip, new Vector3f());
            target = toe.sub(hip, new Vector3f());
            var a = ankle.sub(knee, new Vector3f());
            var b = toe.sub(ankle, new Vector3f());
            lengthA = Math.hypot(a.y, a.z);
            lengthB = Math.hypot(b.y, b.z);
            if (!(lengthA > 0 && lengthB > 0)) throw new IOException("Invalid hind leg: " + side);
            angleA = Math.atan2(a.z, a.y);
            angleB = Math.atan2(b.z, b.y);
        }

        // X 轴铰链只在 YZ 平面内转动。余弦定理解小腿和跗部，最后抵消累计旋转让脚掌放平。
        // Solve the YZ hinges by the law of cosines. Cancel the accumulated rotation at the planted foot.
        void plant(StarryNightRig rig, float amount, float dy, float dz) {
            float thighAngle = -Math.max(0, amount) * 2 * RAD;
            double cos = Math.cos(thighAngle), sin = Math.sin(thighAngle);
            double y = target.y - dy - upper.y * cos + upper.z * sin;
            double z = target.z - dz - upper.y * sin - upper.z * cos;
            double bend = Math.acos(Math.clamp((y * y + z * z - lengthA * lengthA - lengthB * lengthB)
                    / (2 * lengthA * lengthB), -1, 1));
            double axis = Math.atan2(z, y) - Math.atan2(lengthB * Math.sin(bend), lengthA + lengthB * Math.cos(bend));
            float shinAngle = (float) Math.IEEEremainder(axis - angleA, 2 * Math.PI);
            float ankleAngle = (float) Math.IEEEremainder(axis + bend - angleB, 2 * Math.PI);
            rig.edit(thigh).rotation.rotationX(thighAngle);
            rig.edit(shin).rotation.rotationX(shinAngle - thighAngle);
            rig.edit(tarsus).rotation.rotationX(ankleAngle - shinAngle);
            rig.edit(foot).rotation.rotationX(-ankleAngle);
        }
    }
}
