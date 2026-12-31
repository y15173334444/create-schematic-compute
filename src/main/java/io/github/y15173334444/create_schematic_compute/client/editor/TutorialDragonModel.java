package io.github.y15173334444.create_schematic_compute.client.editor;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** 洛星遥的刚性骨骼和线性轨道。 / StarryNight's rigid bones and linear animation tracks. */
final class TutorialDragonModel {
    private static final float RAD = (float) (Math.PI / 180);
    private static final int[][] NORMALS = {
            {0, 0, -1}, {1, 0, 0}, {0, 0, 1}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}
    };

    record Bone(int parent, String name, Vector3f origin) {}
    record Cube(int bone, Vector3f[] corners, Vector3f[] normals, float[] uv) {}
    record Motion(Track position, Track rotation) {}
    record Clip(int frames, boolean loop, Motion[] bones) {}

    final Bone[] bones;
    final Cube[] cubes;
    final Matrix4f[] pose;
    private final int mandible;
    private final Quaternionf jawRotation = new Quaternionf();
    private final Map<String, Clip> clips = new HashMap<>();
    private final Vector3f angles = new Vector3f();
    private final LocalPose[] scratch;
    final StarryNightRig rig;

    /** SN1 文件由 gradle/tutorial-dragon.gradle 从唯一的工程生成。 / SN1 is built from the sole art source. */
    TutorialDragonModel(InputStream stream) throws IOException {
        var in = new DataInputStream(new BufferedInputStream(stream));
        if (in.readInt() != 0x534E3100) throw new IOException("Unknown StarryNight model");
        bones = new Bone[in.readUnsignedShort()];
        scratch = locals(bones.length);
        pose = new Matrix4f[bones.length];
        int jaw = -1;
        for (int i = 0; i < bones.length; i++) {
            int parent = in.readShort();
            if (parent < -1 || parent >= i) throw new IOException("Invalid parent bone");
            bones[i] = new Bone(parent, in.readUTF(), vector(in));
            if (bones[i].name.equals("Mandible")) jaw = i;
            pose[i] = new Matrix4f();
        }
        mandible = jaw;
        cubes = new Cube[in.readUnsignedShort()];
        for (int i = 0; i < cubes.length; i++) cubes[i] = cube(in);
        int count = in.readUnsignedShort();
        for (int i = 0; i < count; i++) {
            String name = in.readUTF();
            int frames = in.readUnsignedShort();
            boolean loop = in.readBoolean();
            var motions = new Motion[bones.length];
            for (int j = in.readUnsignedShort(); j > 0; j--) {
                int bone = in.readUnsignedShort();
                motions[bone] = new Motion(Track.read(in), Track.read(in));
            }
            clips.put(name, new Clip(frames, loop, motions));
        }
        rig = new StarryNightRig(bones, clips);
    }

    private static Vector3f vector(DataInputStream in) throws IOException {
        return new Vector3f(in.readFloat(), in.readFloat(), in.readFloat());
    }

    // 方块本身的静态旋转仅烘焙一次。角点下标的三个比特依次选择 x、y、z 的上界。
    // Bake cube rotations once. Bits 0, 1, 2 of a corner index select its high x, y, z bounds.
    private static Cube cube(DataInputStream in) throws IOException {
        int bone = in.readUnsignedShort();
        var lo = vector(in);
        var hi = vector(in);
        var pivot = vector(in);
        var rotation = vector(in).mul(RAD);
        var matrix = new Matrix4f().translate(pivot).rotateZYX(rotation.z, rotation.y, rotation.x)
                .translate(-pivot.x, -pivot.y, -pivot.z);
        var corners = new Vector3f[8];
        for (int i = 0; i < 8; i++) {
            corners[i] = matrix.transformPosition((i & 1) == 0 ? lo.x : hi.x,
                    (i & 2) == 0 ? lo.y : hi.y, (i & 4) == 0 ? lo.z : hi.z, new Vector3f());
        }
        var normals = new Vector3f[6];
        for (int i = 0; i < 6; i++) {
            int[] n = NORMALS[i];
            normals[i] = matrix.transformDirection(n[0], n[1], n[2], new Vector3f());
        }
        var uv = new float[24];
        for (int i = 0; i < uv.length; i++) uv[i] = in.readUnsignedShort() / 512f;
        return new Cube(bone, corners, normals, uv);
    }

    record Track(float[] frames, float[] xyz) {
        static Track read(DataInputStream in) throws IOException {
            int count = in.readUnsignedShort();
            var track = new Track(new float[count], new float[3 * count]);
            for (int i = 0; i < count; i++) {
                track.frames[i] = in.readUnsignedShort();
                for (int j = 0; j < 3; j++) track.xyz[i * 3 + j] = in.readFloat();
            }
            return track;
        }

        void sample(float frame, Vector3f result) {
            if (frames.length == 0) {
                result.zero();
                return;
            }
            int lo = 0, hi = frames.length - 1;
            while (lo + 1 < hi) {
                int mid = (lo + hi) >>> 1;
                if (frames[mid] <= frame) lo = mid;
                else hi = mid;
            }
            float t = hi == lo ? 0 : Math.clamp((frame - frames[lo]) / (frames[hi] - frames[lo]), 0, 1);
            lo *= 3;
            hi *= 3;
            result.set(xyz[lo] + t * (xyz[hi] - xyz[lo]),
                    xyz[lo + 1] + t * (xyz[hi + 1] - xyz[lo + 1]),
                    xyz[lo + 2] + t * (xyz[hi + 2] - xyz[lo + 2]));
        }
    }

    static LocalPose[] locals(int count) {
        LocalPose[] poses = new LocalPose[count];
        for (int i = 0; i < count; i++) poses[i] = new LocalPose();
        return poses;
    }

    static final class LocalPose {
        final Vector3f offset = new Vector3f();
        final Quaternionf rotation = new Quaternionf();

        void sample(Motion motion, float frame, Vector3f angles) {
            if (motion == null) {
                offset.zero();
                rotation.identity();
                return;
            }
            motion.position.sample(frame, offset);
            motion.rotation.sample(frame, angles);
            // Blockbench 动画位移翻转 X，欧拉角翻转 X、Y。 / Negate X offsets and X/Y Euler angles.
            offset.x = -offset.x;
            rotation.rotationZYX(angles.z * RAD, -angles.y * RAD, -angles.x * RAD);
        }

        LocalPose set(LocalPose pose) {
            offset.set(pose.offset);
            rotation.set(pose.rotation);
            return this;
        }

        void mix(LocalPose target, float weight) {
            if (weight >= 1) set(target);
            else if (weight > 0) {
                offset.lerp(target.offset, weight);
                rotation.slerp(target.rotation, weight).normalize();
            }
        }
    }

    /** 每个近景单独保存最后画出的局部姿态。共享模型、登场和指南重播都不持有这份状态。
     *  Each portrait keeps its last displayed local pose, independent of shared assets and entrance replays. */
    static final class Blend {
        final TutorialGaze gaze = new TutorialGaze();
        final StarryNightControls controls = new StarryNightControls();
        private static final float BLEND_FRAMES = 6;
        private final boolean blendCuts;
        private LocalPose[] current, from;
        private String clip;
        private boolean blending;

        Blend() { this(true); }
        Blend(boolean blendCuts) { this.blendCuts = blendCuts; }

        // 换段时交换缓冲区，即使上一帧仍在混合，也能从真实画面起步。循环回绕不重启混合。
        // Swap buffers on a clip change, capturing even an unfinished blend. Loop wraps never restart it.
        private float begin(String name, int count, double elapsedFrames) {
            if (current == null || current.length != count) {
                current = locals(count);
                from = locals(count);
                blending = false;
            } else if (blendCuts && !name.equals(clip)) {
                var swap = from;
                from = current;
                current = swap;
                blending = true;
            }
            clip = name;
            if (elapsedFrames >= BLEND_FRAMES) blending = false;
            if (!blending) return 1;
            float t = (float) (elapsedFrames / BLEND_FRAMES);
            return t * t * (3 - 2 * t);
        }
    }

    int frames(String name) { return clips.get(name).frames; }
    boolean loop(String name) { return clips.get(name).loop; }
    Set<String> clipNames() { return Set.copyOf(clips.keySet()); }

    boolean sample(String name, double seconds, Matrix4f view) {
        return sample(name, seconds, view, null);
    }

    boolean sample(String name, double seconds, Matrix4f view, Blend blend) {
        return sample(name, seconds, view, blend, null);
    }

    /** 复用矩阵，加载后只由渲染线程调用。 / Reuse matrices on the render thread after loading. */
    boolean sample(String name, double seconds, Matrix4f view, Blend blend, TutorialSpeech speech) {
        Clip clip = clips.get(name);
        if (clip == null) return false;
        double tick = Math.max(0, seconds * 24);
        float frame = (float) (clip.loop ? tick % clip.frames : Math.min(tick, clip.frames));
        float weight = blend == null ? 1 : blend.begin(name, bones.length, tick);
        LocalPose[] base = blend == null ? scratch : blend.current;
        for (int i = 0; i < bones.length; i++) {
            base[i].sample(clip.bones[i], frame, angles);
            if (weight < 1) base[i].mix(blend.from[i], 1 - weight);
        }
        // 控制层只改本帧的副本。空轨道也能被控制，切换时不会把追视或手调叠加两次。
        // Controls edit scratch poses, including bones with no clip track. Never feed overrides back into a cut.
        StarryNightControls controls = blend != null && blend.controls.active() ? blend.controls : null;
        LocalPose[] result = controls == null ? base : rig.solve(base, controls);
        compose(view, result, blend, speech, controls);
        return true;
    }

    // 离线关键帧自带底片和手调值。复制求解器的临时结果，把下颌也烘入局部姿势。
    // Bake each offline key, including its jaw, before the next solve reuses the rig buffers.
    void snapshot(String name, int frame, StarryNightControls controls, LocalPose[] out) {
        Clip clip = clips.get(name);
        if (clip == null || frame < 0 || frame > clip.frames || clip.loop && frame == clip.frames)
            throw new IllegalArgumentException("Invalid StarryNight key: " + name + " @ " + frame);
        for (int i = 0; i < bones.length; i++) out[i].sample(clip.bones[i], frame, angles);
        if (!controls.active()) return;
        LocalPose[] solved = rig.solve(out, controls);
        for (int i = 0; i < bones.length; i++) if (out[i] != solved[i]) out[i].set(solved[i]);
        var jaw = out[mandible].rotation;
        jaw.set(rig.jaw(jaw, controls));
    }

    void compose(Matrix4f view, LocalPose[] result, Blend blend, TutorialSpeech speech, StarryNightControls controls) {
        for (int i = 0; i < bones.length; i++) {
            Bone bone = bones[i];
            Matrix4f transform = pose[i].set(bone.parent == -1 ? view : pose[bone.parent]);
            LocalPose local = result[i];
            Quaternionf rotation = local.rotation;
            if (i == mandible) {
                if (speech != null) rotation = jawRotation.rotationX(-speech.jawDegrees() * RAD);
                if (controls != null) rotation = rig.jaw(rotation, controls);
            }
            var p = bone.origin;
            if (blend != null) blend.gaze.apply(transform, p, bone.name, blend.current[i].offset, controls);
            // 静止骨直接继承父矩阵。避免空转一圈枢轴平移带来的舍入误差。
            // Rest bones inherit the exact parent matrix, avoiding a round trip through the pivot.
            if (local.offset.lengthSquared() == 0 && rotation.x == 0 && rotation.y == 0 && rotation.z == 0) continue;
            transform.translate(p.x + local.offset.x, p.y + local.offset.y, p.z + local.offset.z)
                    .rotate(rotation)
                    .translate(-p.x, -p.y, -p.z);
        }
    }
}
