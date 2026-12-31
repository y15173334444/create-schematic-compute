package io.github.y15173334444.create_schematic_compute.client.editor;

import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

import static io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Channel.*;

/**
 * 洛星遥的姿势输入。每个角色独立持有，采集线程只交付不可变的 Pose，消费端在播放线程更新。
 * One controller per character. Hand off immutable poses from capture to the playback thread.
 */
public final class StarryNightControls {
    /** 稳定的轨道名和编辑器范围。角度用度，其余值为比例。
     *  Stable track names and editor bounds. Angles are degrees, other values are ratios. */
    public enum Channel {
        HEAD_PITCH(-16, 18, true), HEAD_YAW(-28, 28, true), HEAD_ROLL(-22, 22, true),
        LOOK_X(-1, 1, true), LOOK_Y(-1, 1, true),
        BLINK_LEFT(0, 1, true), BLINK_RIGHT(0, 1, true),
        BROW_LEFT(0, 1, true), BROW_RIGHT(0, 1, true), JAW_OPEN(0, 1, true),
        CREST(0, 1, false), WING_LEFT(0, 1, false), WING_RIGHT(0, 1, false),
        TAIL_YAW(-24, 24, false), TAIL_PITCH(-10, 12, false),
        BREATH(-1, 1, false), WEIGHT_SHIFT(-1, 1, false);

        public final float min, max;
        public final boolean tracked;

        Channel(float min, float max, boolean tracked) {
            this.min = min;
            this.max = max;
            this.tracked = tracked;
        }
    }

    /** 缺省轨道保留底片，显式零表示闭嘴、睁眼或回中。 / Missing means inherit. Zero is a real command. */
    public static final class Pose {
        public static final Pose EMPTY = builder().build();
        private final EnumMap<Channel, Float> values;
        private final boolean folding;

        private Pose(Builder builder) {
            values = new EnumMap<>(builder.values);
            folding = builder.folding;
        }

        public static Builder builder() { return new Builder(); }
        public boolean has(Channel channel) { return values.containsKey(channel); }
        public float value(Channel channel) {
            Float value = values.get(channel);
            return value == null ? 0 : value;
        }
        public boolean folding() { return folding; }
        public Map<Channel, Float> channels() { return Map.copyOf(values); }

        public static final class Builder {
            private final EnumMap<Channel, Float> values = new EnumMap<>(Channel.class);
            private boolean folding;

            private Builder() {}

            public Builder set(Channel channel, float value) {
                if (!Float.isFinite(value)) throw new IllegalArgumentException("Non-finite " + channel);
                values.put(channel, Math.clamp(value, channel.min, channel.max));
                return this;
            }

            public Builder head(float pitch, float yaw, float roll) {
                return set(HEAD_PITCH, pitch).set(HEAD_YAW, yaw).set(HEAD_ROLL, roll);
            }
            public Builder look(float x, float y) { return set(LOOK_X, x).set(LOOK_Y, y); }
            public Builder blink(float amount) { return set(BLINK_LEFT, amount).set(BLINK_RIGHT, amount); }
            public Builder brows(float amount) { return set(BROW_LEFT, amount).set(BROW_RIGHT, amount); }
            public Builder wings(float amount) { return set(WING_LEFT, amount).set(WING_RIGHT, amount); }
            public Builder tail(float yaw, float pitch) { return set(TAIL_YAW, yaw).set(TAIL_PITCH, pitch); }

            // 两条路径均为 0 收拢、1 展开。 / Both paths use zero for closed and one for open.
            public Builder folding(boolean fold) { folding = fold; return this; }
            public Pose build() { return new Pose(this); }
        }
    }

    private static final int HOLD_MS = 180, RELEASE_MS = 320, RECOVER_MS = 120;
    private Pose manual = Pose.EMPTY, live;
    private long lastTimestamp = Long.MIN_VALUE;
    private int elapsed;
    private float influence, recovery;

    public void setPose(Pose pose) { manual = Objects.requireNonNull(pose); }

    /**
     * 时间戳来自同一个单调时钟。直播使用完整面部快照，缺失的面部通道回中，龙特征仍读手调轨。
     * Use one monotonic source clock. Live snapshots own the whole face, defaulting missing axes
     * to neutral. Dragon features stay under manual control.
     */
    public boolean capture(Pose pose, long sourceMillis, float confidence) {
        if (sourceMillis <= lastTimestamp || !Float.isFinite(confidence) || confidence < 0.5f || confidence > 1)
            return false;
        if (pose.values.keySet().stream().noneMatch(channel -> channel.tracked)) return false;
        // 首次接管即时生效。失跟后从当前权重恢复，连续新样本不会重置恢复进度。
        // Take ownership immediately on entry, but ramp back from a dropout across successive samples.
        recovery = live == null ? 1 : influence;
        live = pose;
        lastTimestamp = sourceMillis;
        elapsed = 0;
        influence = recovery;
        return true;
    }

    /** 由播放时钟推进，拖动时间轴或暂停时采样本身不改变状态。
     *  Advance on playback time only. Sampling and scrubbing have no side effects. */
    public void tick(long deltaMillis) {
        if (live == null || elapsed >= HOLD_MS + RELEASE_MS || deltaMillis <= 0) return;
        elapsed = Math.min(HOLD_MS + RELEASE_MS, elapsed + (int) Math.min(deltaMillis, HOLD_MS + RELEASE_MS));
        float t = Math.max(0, elapsed - HOLD_MS) / (float) RELEASE_MS;
        float gain = Math.min(1, recovery + (float) elapsed / RECOVER_MS);
        influence = gain * (1 - t * t * (3 - 2 * t));
    }

    /** 退出直播，恢复手调轨，允许新设备从零开始计时。 / End live ownership and accept a fresh device clock. */
    public void stopCapture() {
        live = null;
        influence = 0;
        lastTimestamp = Long.MIN_VALUE;
    }

    public void reset() {
        stopCapture();
        manual = Pose.EMPTY;
    }

    public float weight(Channel channel) {
        if (channel.tracked && live != null) return influence;
        return manual.has(channel) ? 1 : 0;
    }

    public float value(Channel channel) {
        return (channel.tracked && live != null ? live : manual).value(channel);
    }

    boolean active() { return influence > 0 || !manual.values.isEmpty(); }
    boolean hasSource() { return live != null || !manual.values.isEmpty(); }
    boolean folding() { return manual.folding; }
}
