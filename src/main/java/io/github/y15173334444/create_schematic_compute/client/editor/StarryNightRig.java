package io.github.y15173334444.create_schematic_compute.client.editor;

import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

import static io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Channel.*;
import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialDragonModel.*;

/**
 * v31 控制骨架。一次绑定名称和父子关系，每帧只复制受控的局部姿态。
 * Bind the v31 rig once. Copy only edited local poses, leaving the v30 animation buffers untouched.
 */
final class StarryNightRig {
    static final float RAD = (float) (Math.PI / 180);
    static final int OPEN_FRAME = 84;
    private final LocalPose[] result, edits, neutral, closed, curious;
    private final Vector3f angles = new Vector3f(), rest = new Vector3f();
    private final Matrix3f axes = new Matrix3f();
    private final Quaternionf jaw = new Quaternionf(), target = new Quaternionf();
    private final Clip entrance;
    private final int neckBase, neckArch, head;
    private final int[] crests, tail, leftWing, rightWing;
    private final Eye left, right;
    private final StarryNightStance stance;

    private record Eye(int iris, int brow, int lid) {}

    StarryNightRig(Bone[] bones, Map<String, Clip> clips) throws IOException {
        var ids = new HashMap<String, Integer>();
        for (int i = 0; i < bones.length; i++) {
            if (ids.put(bones[i].name(), i) != null) throw new IOException("Duplicate bone: " + bones[i].name());
        }
        int thorax = bind(ids, bones, "Thorax", -1);
        int pelvis = bind(ids, bones, "Pelvis", thorax);
        neckBase = bind(ids, bones, "Neck_base", thorax);
        neckArch = bind(ids, bones, "Neck_arch", neckBase);
        head = bind(ids, bones, "Head", neckArch);
        bind(ids, bones, "Mandible", head);
        left = eye(ids, bones, "_L");
        right = eye(ids, bones, "_R");
        crests = new int[]{bind(ids, bones, "Crest_C", head), bind(ids, bones, "Crest_L", head),
                bind(ids, bones, "Crest_R", head)};
        tail = new int[4];
        for (int i = 0; i < tail.length; i++)
            tail[i] = bind(ids, bones, "Tail_0" + (i + 1), i == 0 ? pelvis : tail[i - 1]);
        bind(ids, bones, "Caudal_blade", tail[3]);
        leftWing = subtree(bones, bind(ids, bones, "Wing_L", thorax));
        rightWing = subtree(bones, bind(ids, bones, "Wing_R", thorax));
        stance = new StarryNightStance(ids, bones, thorax, pelvis);
        result = new LocalPose[bones.length];
        edits = locals(bones.length);
        entrance = require(clips, "entrance.full", 156);
        // 复用实际开眼、闭眼和展冠姿态，保留左右不对称及眼睑位移。
        // Sample the master for open eyes, closed eyes and a raised crest, preserving asymmetry and translations.
        neutral = reference(require(clips, "dialogue.listen", 0), 0);
        closed = reference(require(clips, "reaction.correct", 12), 12);
        curious = reference(require(clips, "dialogue.curious", 21), 21);
    }

    static int bind(Map<String, Integer> ids, Bone[] bones, String name, int parent) throws IOException {
        Integer i = ids.get(name);
        if (i == null || parent >= 0 && bones[i].parent() != parent)
            throw new IOException("Missing or misplaced StarryNight bone: " + name);
        return i;
    }

    private Eye eye(Map<String, Integer> ids, Bone[] bones, String side) throws IOException {
        return new Eye(bind(ids, bones, "Iris" + side, head), bind(ids, bones, "Brow" + side, head),
                bind(ids, bones, "Lower_lid" + side, head));
    }

    private static int[] subtree(Bone[] bones, int root) {
        var included = new boolean[bones.length];
        var indices = java.util.stream.IntStream.builder();
        for (int i = root; i < bones.length; i++) {
            int parent = bones[i].parent();
            if (i == root || parent >= 0 && included[parent]) {
                included[i] = true;
                indices.add(i);
            }
        }
        return indices.build().toArray();
    }

    private static Clip require(Map<String, Clip> clips, String name, int frame) throws IOException {
        var clip = clips.get(name);
        if (clip == null || clip.frames() < frame) throw new IOException("Missing rig pose: " + name);
        return clip;
    }

    private LocalPose[] reference(Clip clip, int frame) {
        var pose = locals(result.length);
        for (int i = 0; i < pose.length; i++) pose[i].sample(clip.bones()[i], frame, angles);
        return pose;
    }

    LocalPose edit(int i) {
        if (result[i] != edits[i]) result[i] = edits[i].set(result[i]);
        return result[i];
    }

    LocalPose[] solve(LocalPose[] base, StarryNightControls c) {
        System.arraycopy(base, 0, result, 0, base.length);
        if (c.weight(HEAD_PITCH) + c.weight(HEAD_YAW) + c.weight(HEAD_ROLL) > 0) {
            // 各轴的份额分别合计为一，避免在父骨上再转一次完整的头部角度。
            // Per-axis shares sum to one so a parent never duplicates the entire head movement.
            orient(neckBase, c, .10f, .15f, .25f);
            orient(neckArch, c, .16f, .20f, .10f);
            orient(head, c, .74f, .65f, .65f);
        }
        eyes(left, true, c);
        eyes(right, false, c);
        if (c.weight(CREST) > 0) {
            for (int i : crests) edit(i).set(neutral[i]).mix(curious[i], c.value(CREST));
        }
        if (c.weight(WING_LEFT) > 0) wing(leftWing, c.value(WING_LEFT), c.folding());
        if (c.weight(WING_RIGHT) > 0) wing(rightWing, c.value(WING_RIGHT), c.folding());
        if (c.weight(TAIL_YAW) + c.weight(TAIL_PITCH) > 0) {
            for (int k = 0; k < tail.length; k++) {
                var rotation = edit(tail[k]).rotation;
                axes.set(rotation).getEulerAnglesZYX(angles);
                float part = (k + 1) * 0.1f * RAD;
                if (c.weight(TAIL_YAW) > 0) angles.y = part * c.value(TAIL_YAW);
                if (c.weight(TAIL_PITCH) > 0) angles.x = -part * c.value(TAIL_PITCH);
                rotation.rotationZYX(angles.z, angles.y, angles.x);
            }
        }
        stance.apply(this, c);
        return result;
    }

    private void orient(int i, StarryNightControls c, float pitch, float yaw, float roll) {
        var rotation = edit(i).rotation;
        // 从正交基提取 ZYX 角，避免侧转影响未接管的俯仰轴。
        // Read ZYX from the rotation basis to keep yaw from shifting an untouched pitch axis.
        axes.set(rotation).getEulerAnglesZYX(angles);
        axes.set(neutral[i].rotation).getEulerAnglesZYX(rest);
        float x = rest.x - c.value(HEAD_PITCH) * RAD * pitch;
        float y = rest.y + c.value(HEAD_YAW) * RAD * yaw;
        float z = rest.z + c.value(HEAD_ROLL) * RAD * roll;
        angles.x += (x - angles.x) * c.weight(HEAD_PITCH);
        angles.y += (y - angles.y) * c.weight(HEAD_YAW);
        angles.z += (z - angles.z) * c.weight(HEAD_ROLL);
        rotation.rotationZYX(angles.z, angles.y, angles.x);
    }

    private void eyes(Eye eye, boolean isLeft, StarryNightControls c) {
        float wx = c.weight(LOOK_X), wy = c.weight(LOOK_Y);
        if (wx + wy > 0) {
            var p = edit(eye.iris).offset;
            float z = TutorialGaze.irisZ(c.value(LOOK_X));
            p.x += (TutorialGaze.irisX(isLeft, z) - p.x) * wx;
            p.z += (z - p.z) * wx;
            p.y += (TutorialGaze.irisY(c.value(LOOK_Y)) - p.y) * wy;
        }
        var blink = isLeft ? BLINK_LEFT : BLINK_RIGHT;
        var brow = isLeft ? BROW_LEFT : BROW_RIGHT;
        float weight = Math.max(c.weight(blink), c.weight(brow));
        if (weight == 0) return;
        // 只调眉时从下眼睑恢复原片的闭眼量。闭眼在最后合成，抬眉不会撑开闭合的眼睛。
        // A brow-only edit inherits the clip's blink. Apply closure last so raised brows cannot reopen the eye.
        float openY = neutral[eye.lid].offset.y;
        float closure = c.weight(blink) > 0 ? c.value(blink)
                : Math.clamp((result[eye.lid].offset.y - openY) / (closed[eye.lid].offset.y - openY), 0, 1);
        eyelid(eye.brow, c.value(brow), closure, weight);
        eyelid(eye.lid, c.value(brow), closure, weight);
    }

    private void eyelid(int i, float raise, float closure, float weight) {
        var original = result[i];
        var pose = edit(i).set(neutral[i]);
        pose.mix(curious[i], raise);
        pose.mix(closed[i], closure);
        pose.mix(original, 1 - weight);
    }

    Quaternionf jaw(Quaternionf base, StarryNightControls c) {
        float weight = c.weight(JAW_OPEN);
        if (weight == 0) return base;
        target.rotationX(-21 * RAD * c.value(JAW_OPEN));
        return weight == 1 ? target : jaw.set(base).slerp(target, weight).normalize();
    }

    private void wing(int[] wing, float amount, boolean folding) {
        // 同步采样整棵翼子树。翼腕和飞羽分属不同分支，根骨角度也并非单调变化。
        // Sample all branches together. Wrist and feathers are siblings and root rotation is non-monotonic.
        float frame = wingFrame(amount, folding);
        for (int i : wing) edit(i).sample(entrance.bones()[i], frame, angles);
    }

    private float wingFrame(float amount, boolean folding) {
        return folding ? entrance.frames() - (entrance.frames() - OPEN_FRAME) * amount : OPEN_FRAME * amount;
    }

    // 普通底片的收拢姿态只有翼根微动。保留相对路径起点的差值，让它随关键帧权重淡出。
    // Other clips animate only the closed wing root. Carry its rotation relative to this path's rest pose.
    void resampleWing(LocalPose[] poses, StarryNightControls.Channel side, float amount, boolean folding,
                      boolean inheritRoot) {
        int[] wing = side == WING_LEFT ? leftWing : rightWing;
        var root = poses[wing[0]];
        if (inheritRoot) {
            target.set(root.rotation);
            root.sample(entrance.bones()[wing[0]], wingFrame(0, folding), angles);
            target.div(root.rotation);
        }
        float frame = wingFrame(amount, folding);
        for (int i : wing) poses[i].sample(entrance.bones()[i], frame, angles);
        if (inheritRoot) root.rotation.premul(target).normalize();
    }
}
