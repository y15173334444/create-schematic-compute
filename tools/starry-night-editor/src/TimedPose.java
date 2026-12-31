package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.editor.MotionSequence.Sample;
import io.github.y15173334444.create_schematic_compute.client.editor.PartTiming.Part;
import io.github.y15173334444.create_schematic_compute.client.editor.PoseSession.Frame;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import static io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Channel.LOOK_X;

/** 每个不同进度只采样一次，按骨骼层级拼合各部位。 / Sample each distinct weight once and reattach parts in rig order. */
final class TimedPose {
    private static final Part[] PARTS = Part.values();
    private final StarryNightSampler sampler;
    private final Part[] parts;
    private final float[] weights = new float[PARTS.length], distinct = new float[PARTS.length];
    private final Matrix4f[] bones, sourceParent, correction;
    private final Vector3f irisShift = new Vector3f();
    private int leftIris = -1;
    private boolean combined, liveGaze;

    TimedPose(StarryNightSampler sampler) {
        this.sampler = sampler;
        int count = sampler.boneCount();
        parts = new Part[count];
        bones = new Matrix4f[count];
        sourceParent = new Matrix4f[count];
        correction = new Matrix4f[count];
        // SN1 父骨在前。整翼、尾刃和双腿都随各自的根骨。 / SN1 lists parents first. Inherit wings, tail blades and legs.
        for (int i = 0; i < count; i++) {
            int parent = sampler.parent(i);
            if (sampler.name(i).equals("Iris_L")) leftIris = i;
            parts[i] = switch (sampler.name(i)) {
                case "Iris_L", "Iris_R" -> Part.GAZE;
                case "Brow_L", "Brow_R", "Lower_lid_L", "Lower_lid_R" -> Part.BLINK;
                case "Mandible" -> Part.BEAK;
                case "Neck_base" -> Part.HEAD;
                case "Crest_C", "Crest_L", "Crest_R" -> Part.CREST;
                case "Wing_L" -> Part.WING_LEFT;
                case "Wing_R" -> Part.WING_RIGHT;
                case "Tail_01" -> Part.TAIL;
                default -> parent < 0 ? Part.BODY : parts[parent];
            };
            bones[i] = new Matrix4f();
            if (parent >= 0 && parts[i] != parts[parent]) sourceParent[i] = new Matrix4f();
        }
    }

    TutorialDragonModel.Cube[] cubes() { return sampler.cubes(); }

    // 直播走连续时钟，由 v31 控制层混合真人和预设，绕过离线关键帧。
    // The v31 player blends live tracking with presets on a continuous idle clock.
    void sampleLive(double seconds) {
        sampler.sample("idle.daily", seconds);
        combined = false;
        var controls = sampler.controls();
        float x = controls.value(LOOK_X), weight = controls.weight(LOOK_X);
        liveGaze = x != 0 && weight > 0;
        if (!liveGaze) return;

        // 两眼斜面相反。同向注视时只反转左眼相对中点的行程，随采集权重淡出。
        // The eyes slope opposite ways. Reverse only the left iris travel about neutral, fading with tracking.
        float z = TutorialGaze.irisZ(x), target = TutorialGaze.irisZ(-x);
        float dx = TutorialGaze.irisX(true, target) - TutorialGaze.irisX(true, z);
        var eye = bones[leftIris];
        sampler.transform(sampler.parent(leftIris), eye).transformDirection(dx * weight, 0, (target - z) * weight, irisShift);
        sampler.transform(leftIris, eye).translateLocal(irisShift);
    }

    Matrix4f transform(int i, Matrix4f out) {
        return combined || liveGaze && i == leftIris ? out.set(bones[i]) : sampler.transform(i, out);
    }

    void sample(Frame a, Frame b, float weight) {
        sampler.sampleBetween(a.clip(), a.index(), a.pose(), b.clip(), b.index(), b.pose(), weight);
        combined = false;
        liveGaze = false;
    }

    void sample(Sample sample) {
        if (sample.timing().isDefault()) {
            sample(sample.left(), sample.right(), sample.weight());
            return;
        }
        int count = 0;
        for (var part : PARTS) {
            float weight = sample.weight(part);
            weights[part.ordinal()] = weight;
            int j = 0;
            while (j < count && distinct[j] != weight) j++;
            if (j == count) distinct[count++] = weight;
        }
        for (int j = 0; j < count; j++) {
            float weight = distinct[j];
            sample(sample.left(), sample.right(), weight);
            if (count == 1) return;
            for (int i = 0; i < bones.length; i++) {
                if (weight(i) != weight) continue;
                sampler.transform(i, bones[i]);
                if (sourceParent[i] != null) sampler.transform(sampler.parent(i), sourceParent[i]);
            }
        }

        // 仅在进度不同处换父坐标系。同速子树共用一次补偿，避免沿飞羽或尾链累积舍入误差。
        // Change basis only at weight boundaries. Reuse the same correction down each subtree to avoid drift.
        for (int i = 0; i < bones.length; i++) {
            int parent = sampler.parent(i);
            if (parent < 0) continue;
            if (weight(i) == weight(parent)) correction[i] = correction[parent];
            else {
                var source = sourceParent[i];
                correction[i] = source.equals(bones[parent]) ? null : source.invert().mulLocal(bones[parent]);
            }
            if (correction[i] != null) bones[i].mulLocal(correction[i]);
        }
        combined = true;
    }

    private float weight(int i) { return weights[parts[i].ordinal()]; }
}
