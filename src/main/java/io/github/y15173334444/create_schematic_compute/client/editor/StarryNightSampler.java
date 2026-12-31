package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Channel;
import io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Pose;
import io.github.y15173334444.create_schematic_compute.client.editor.TutorialDragonModel.LocalPose;
import org.joml.Matrix4f;

import java.io.IOException;
import java.io.InputStream;
import java.util.Set;

import static io.github.y15173334444.create_schematic_compute.client.editor.StarryNightRig.OPEN_FRAME;

/**
 * 独立编辑器的离线采样入口。调用方拥有 SN1 输入流和输出矩阵，无须启动游戏。
 * Headless SN1 sampler for an editor. The caller owns the input stream and output matrices.
 */
public final class StarryNightSampler {
    private final TutorialDragonModel model;
    private final TutorialDragonModel.Blend player = new TutorialDragonModel.Blend(false);
    private final Matrix4f identity = new Matrix4f();
    private final StarryNightControls keyControls = new StarryNightControls();
    private final LocalPose[] left, right;

    public StarryNightSampler(InputStream sn1) throws IOException {
        model = new TutorialDragonModel(sn1);
        left = TutorialDragonModel.locals(boneCount());
        right = TutorialDragonModel.locals(boneCount());
    }

    public StarryNightControls controls() { return player.controls; }
    public Set<String> clips() { return model.clipNames(); }
    /** 以 24 fps 计的片段时长。 / Clip duration in 24 fps frames. */
    public int frames(String clip) { return model.frames(clip); }
    /** 循环片段的末端与第 0 帧相同。 / The end of a loop coincides with frame zero. */
    public boolean loop(String clip) { return model.loop(clip); }

    // 同包视口只读共享烘焙后的几何数据。 / Share baked geometry read-only with the in-package viewport.
    TutorialDragonModel.Cube[] cubes() { return model.cubes; }

    public int boneCount() { return model.bones.length; }
    public String name(int index) { return model.bones[index].name(); }
    public int parent(int index) { return model.bones[index].parent(); }

    /** 绝对时间定位，换段不混入上一次拖动的姿势。 / Seek directly, independent of previous clip selections. */
    public void sample(String clip, double seconds) {
        if (!Double.isFinite(seconds) || seconds < 0 || !Double.isFinite(seconds * 24))
            throw new IllegalArgumentException("Invalid animation time");
        if (!model.sample(clip, seconds, identity, player))
            throw new IllegalArgumentException("Unknown StarryNight clip: " + clip);
    }

    /**
     * 两个完整姿势各自按 24 fps 定位。权重已缓动，缺省通道从各自的底片继承，不改变单片播放器。
     * Blend two independent 24 fps keys by an eased weight. Each inherits its own source, leaving the player intact.
     */
    public void sampleBetween(String leftClip, int leftFrame, Pose leftPose,
                              String rightClip, int rightFrame, Pose rightPose, float weight) {
        if (!Float.isFinite(weight) || weight < 0 || weight > 1)
            throw new IllegalArgumentException("Invalid blend weight");
        if (leftPose == rightPose && leftFrame == rightFrame && leftClip.equals(rightClip)) weight = 0;
        if (weight < 1) {
            keyControls.setPose(leftPose);
            model.snapshot(leftClip, leftFrame, keyControls, left);
        }
        if (weight > 0) {
            keyControls.setPose(rightPose);
            model.snapshot(rightClip, rightFrame, keyControls, right);
        }
        if (weight > 0 && weight < 1) {
            blendWing(Channel.WING_LEFT, leftClip, leftFrame, leftPose, rightClip, rightFrame, rightPose, weight);
            blendWing(Channel.WING_RIGHT, leftClip, leftFrame, leftPose, rightClip, rightFrame, rightPose, weight);
            for (int i = 0; i < left.length; i++) left[i].mix(right[i], weight);
        }
        model.compose(identity, weight == 1 ? right : left, null, null, null);
    }

    private record Wing(float amount, boolean folding, boolean inheritRoot) {
        // 完全展开处两条路径重合，沿相邻姿势的路径出发。 / Both paths meet at full span.
        boolean path(Wing other) {
            return inheritRoot || amount == 1 && !other.inheritRoot ? other.folding : folding;
        }
    }

    private Wing wing(Channel side, String clip, int frame, Pose pose) {
        if (pose.has(side)) return new Wing(pose.value(side), pose.folding(), false);
        if (!clip.equals("entrance.full")) return new Wing(0, false, true);
        int end = frames(clip);
        return frame <= OPEN_FRAME ? new Wing(frame / (float) OPEN_FRAME, false, false)
                : new Wing((end - frame) / (float) (end - OPEN_FRAME), true, false);
    }

    // 先插值每侧的展收进度，再沿两端各自的轨迹取样，避免把飞羽直接拉过翼腕。
    // Retime each wing along the authored paths before blending so feathers follow the wrist.
    private void blendWing(Channel side, String aClip, int aFrame, Pose aPose,
                           String bClip, int bFrame, Pose bPose, float weight) {
        Wing a = wing(side, aClip, aFrame, aPose), b = wing(side, bClip, bFrame, bPose);
        if (a.inheritRoot && b.inheritRoot) return;
        float amount = a.amount + (b.amount - a.amount) * weight;
        model.rig.resampleWing(left, side, amount, a.path(b), a.inheritRoot);
        model.rig.resampleWing(right, side, amount, b.path(a), b.inheritRoot);
    }

    /** 拷贝最近一次采样的模型空间矩阵。 / Copy the last model-space transform without exposing mutable buffers. */
    public Matrix4f transform(int index, Matrix4f destination) {
        return destination.set(model.pose[index]);
    }
}
