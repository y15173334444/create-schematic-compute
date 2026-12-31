package io.github.y15173334444.create_schematic_compute.client.editor;

import java.util.List;
import java.util.Objects;

import io.github.y15173334444.create_schematic_compute.client.editor.PoseSession.Frame;

/** 每个键独立保存一个底片时刻和稀疏的控制值。 / Each key owns a source frame and sparse pose snapshot. */
record MotionSequence(List<Key> keys, boolean loop) {
    static final int MAX_FRAME = 86_400, MAX_KEYS = 4096;
    static final MotionSequence EMPTY = new MotionSequence(List.of(),false);

    enum Ease {
        SMOOTH("平滑"), LINEAR("线性"), HOLD("保持");

        final String label;
        Ease(String label) { this.label = label; }

        float weight(float t) {
            return switch (this) {
                case SMOOTH -> t * t * (3 - 2 * t);
                case LINEAR -> t;
                case HOLD -> t < 1 ? 0 : 1;
            };
        }
    }

    record Key(int at, String name, Frame frame, Ease ease) {
        Key {
            if (at < 0 || at > MAX_FRAME || name.isBlank()) throw new IllegalArgumentException("无效的姿势关键帧");
            Objects.requireNonNull(frame);
            Objects.requireNonNull(ease);
        }

        Key move(int time) { return new Key(time,name,frame,ease); }

        boolean same(Key other) {
            return this == other || at == other.at && name.equals(other.name) && ease == other.ease && frame.same(other.frame);
        }
    }

    record Sample(Frame left, Frame right, float weight) {}

    MotionSequence {
        keys = List.copyOf(keys);
        if (keys.size() > MAX_KEYS || !keys.isEmpty() && keys.getFirst().at != 0)
            throw new IllegalArgumentException("动作应从第 0 帧开始，最多 " + MAX_KEYS + " 个关键帧");
        int previous = -1;
        for (var key : keys) {
            if (key.at <= previous) throw new IllegalArgumentException("关键帧时间必须严格递增");
            previous = key.at;
        }
    }

    boolean same(MotionSequence other) {
        if (this == other) return true;
        if (loop != other.loop || keys.size() != other.keys.size()) return false;
        for (int i=0; i<keys.size(); i++) if (!keys.get(i).same(other.keys.get(i))) return false;
        return true;
    }

    int last() { return keys.isEmpty() ? 0 : keys.getLast().at; }

    // 播放头可停在末键之后，便于直接在空白区插入。 / Allow the playhead to extend beyond the last key.
    int floor(int time) {
        int lo = -1, hi = keys.size();
        while (hi-lo > 1) {
            int mid = (hi+lo) >>> 1;
            if (keys.get(mid).at <= time) lo = mid; else hi = mid;
        }
        return lo;
    }

    Sample sample(int time) {
        int i = floor(time);
        if (i < 0) throw new IllegalStateException("没有可预览的关键帧");
        var left = keys.get(i);
        if (time == left.at || i+1 == keys.size() || left.ease == Ease.HOLD)
            return new Sample(left.frame,left.frame,0);
        var right = keys.get(i+1);
        float t = (time-left.at)/(float)(right.at-left.at);
        return new Sample(left.frame,right.frame,left.ease.weight(t));
    }
}
