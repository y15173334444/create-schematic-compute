package io.github.y15173334444.create_schematic_compute.compat;

import io.github.y15173334444.create_schematic_compute.compat.ArPanelSableMath.LocalAnchor;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;

import java.util.UUID;

/**
 * AR 图面板 Sable 锚定与完整朝向的纯 NBT 编解码器（零 MC {@code Entity} 依赖，可无头测试）。
 * Pure NBT codec for AR panel Sable anchors and full orientations (zero MC {@code Entity}
 * dependency; headless-testable).
 *
 * <p>局部位置以双精度写入 {@link CompoundTag}，避免 Sable ±20M plotyard 坐标受 float32 量化漂移。</p>
 * <p>Local positions are encoded in double precision inside {@link CompoundTag} to prevent
 * float32 quantization drift at Sable's ±20M plotyard coordinates.</p>
 */
public final class ArPanelAnchorCodec {

    public static final String TAG_ANCHOR_SUBLEVEL = "AnchorSubLevel";
    public static final String TAG_ANCHOR_LOCAL_POS = "AnchorLocalPos";
    public static final String TAG_ANCHOR_LOCAL_ORIENT = "AnchorLocalOrient";
    public static final String TAG_WORLD_ORIENT = "WorldOrient";

    private ArPanelAnchorCodec() {}

    /** 将局部锚点编码为双精度 CompoundTag（SynchedEntityData 用，避免 float32 漂移）。
     *  Encode a local anchor into a double-precision CompoundTag (for SynchedEntityData). */
    public static CompoundTag writeLocalAnchorPoseTag(LocalAnchor anchor) {
        CompoundTag t = new CompoundTag();
        if (anchor == null || !anchor.isValid()) return t;
        LocalAnchor c = anchor.canonical();
        t.putDouble("lx", c.lx());
        t.putDouble("ly", c.ly());
        t.putDouble("lz", c.lz());
        Quaternionf q = c.localOrient();
        t.putDouble("qx", q.x);
        t.putDouble("qy", q.y);
        t.putDouble("qz", q.z);
        t.putDouble("qw", q.w);
        return t;
    }

    /** 从双精度 CompoundTag 解码局部锚点（坏数据返回 null）/ decode a local anchor (null if malformed). */
    public static @Nullable LocalAnchor readLocalAnchorPoseTag(UUID uuid, CompoundTag t) {
        if (uuid == null || t == null) return null;
        if (!t.contains("lx", CompoundTag.TAG_ANY_NUMERIC)
            || !t.contains("ly", CompoundTag.TAG_ANY_NUMERIC)
            || !t.contains("lz", CompoundTag.TAG_ANY_NUMERIC)
            || !t.contains("qx", CompoundTag.TAG_ANY_NUMERIC)
            || !t.contains("qy", CompoundTag.TAG_ANY_NUMERIC)
            || !t.contains("qz", CompoundTag.TAG_ANY_NUMERIC)
            || !t.contains("qw", CompoundTag.TAG_ANY_NUMERIC)) {
            return null;
        }
        Quaternionf q = new Quaternionf(
            (float) t.getDouble("qx"), (float) t.getDouble("qy"),
            (float) t.getDouble("qz"), (float) t.getDouble("qw"));
        LocalAnchor a = new LocalAnchor(uuid, t.getDouble("lx"), t.getDouble("ly"), t.getDouble("lz"), q);
        return a.isValid() ? a.canonical() : null;
    }

    /** 写入存档 NBT（UUID + 双精度局部位置 + 含滚转局部朝向）/ write anchor fields to save tag. */
    public static void writeAnchorToSaveTag(LocalAnchor anchor, CompoundTag tag) {
        LocalAnchor c = anchor.canonical();
        tag.putUUID(TAG_ANCHOR_SUBLEVEL, c.subLevelUuid());
        CompoundTag pos = new CompoundTag();
        pos.putDouble("x", c.lx());
        pos.putDouble("y", c.ly());
        pos.putDouble("z", c.lz());
        tag.put(TAG_ANCHOR_LOCAL_POS, pos);

        CompoundTag ori = new CompoundTag();
        Quaternionf q = c.localOrient();
        ori.putDouble("x", q.x);
        ori.putDouble("y", q.y);
        ori.putDouble("z", q.z);
        ori.putDouble("w", q.w);
        tag.put(TAG_ANCHOR_LOCAL_ORIENT, ori);
    }

    /** 从存档 NBT 读取局部锚点（旧存档无键或坏数据返回 null）/ read anchor from save tag (null if absent/malformed). */
    public static @Nullable LocalAnchor readAnchorFromSaveTag(CompoundTag tag) {
        if (tag == null || !tag.hasUUID(TAG_ANCHOR_SUBLEVEL)
            || !tag.contains(TAG_ANCHOR_LOCAL_POS, CompoundTag.TAG_COMPOUND)
            || !tag.contains(TAG_ANCHOR_LOCAL_ORIENT, CompoundTag.TAG_COMPOUND)) {
            return null;
        }
        CompoundTag pos = tag.getCompound(TAG_ANCHOR_LOCAL_POS);
        if (!pos.contains("x", CompoundTag.TAG_ANY_NUMERIC)
            || !pos.contains("y", CompoundTag.TAG_ANY_NUMERIC)
            || !pos.contains("z", CompoundTag.TAG_ANY_NUMERIC)) {
            return null;
        }
        Quaternionf q = readQuaternionTag(tag, TAG_ANCHOR_LOCAL_ORIENT);
        if (q == null) return null;
        LocalAnchor a = new LocalAnchor(
            tag.getUUID(TAG_ANCHOR_SUBLEVEL),
            pos.getDouble("x"), pos.getDouble("y"), pos.getDouble("z"), q);
        return a.isValid() ? a.canonical() : null;
    }

    /** 写入双精度四元数子标签 / write a double-precision quaternion sub-tag. */
    public static void writeQuaternionTag(CompoundTag parent, String key, Quaternionf q) {
        Quaternionf c = ArPanelSableMath.isFiniteUnitQuaternion(q)
            ? ArPanelSableMath.canonicalize(q) : new Quaternionf();
        CompoundTag t = new CompoundTag();
        t.putDouble("x", c.x);
        t.putDouble("y", c.y);
        t.putDouble("z", c.z);
        t.putDouble("w", c.w);
        parent.put(key, t);
    }

    /** 读取双精度四元数子标签（缺失或退化返回 null）/ read a double-precision quaternion sub-tag. */
    public static @Nullable Quaternionf readQuaternionTag(CompoundTag parent, String key) {
        if (parent == null || !parent.contains(key, CompoundTag.TAG_COMPOUND)) return null;
        CompoundTag t = parent.getCompound(key);
        if (!t.contains("x", CompoundTag.TAG_ANY_NUMERIC)
            || !t.contains("y", CompoundTag.TAG_ANY_NUMERIC)
            || !t.contains("z", CompoundTag.TAG_ANY_NUMERIC)
            || !t.contains("w", CompoundTag.TAG_ANY_NUMERIC)) {
            return null;
        }
        Quaternionf q = new Quaternionf(
            (float) t.getDouble("x"), (float) t.getDouble("y"),
            (float) t.getDouble("z"), (float) t.getDouble("w"));
        return ArPanelSableMath.isFiniteUnitQuaternion(q) ? ArPanelSableMath.canonicalize(q) : null;
    }
}
