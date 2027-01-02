package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Scene;
import net.minecraft.nbt.CompoundTag;

import java.util.List;
import java.util.Map;

/** 逐拍回放一组预先核对过的读数。仅由课堂时钟驱动，回看记录时跟随对白一起暂停。
 *  Play verified samples on the lesson clock. History freezes playback along with the dialogue. */
final class TutorialTiming {
    static final int STEP_MS = 650;

    // 按引脚顺序列出所有输入，最后一行是输出。每列是一拍，允许负数。
    // Inputs follow pin order, then the output. Each scripted tick may include signed values.
    record Trace(List<List<Integer>> rows) {
        Trace {
            rows = rows.stream().map(List::copyOf).toList();
            int ticks = rows.getLast().size();
            if (ticks < 2 || rows.stream().anyMatch(row -> row.size() != ticks))
                throw new IllegalArgumentException("Inconsistent timing samples");
        }
    }

    private final Map<Scene, Trace> traces;
    private Trace current;
    private int index;
    private long elapsed;
    private boolean playing;

    TutorialTiming(Map<Scene, Trace> traces) { this.traces = Map.copyOf(traces); }

    void select(Scene scene) {
        current = scene == null ? null : traces.get(scene);
        replay();
    }

    /** 旁观同步：拍位与播放态随快照拨准。 / Spectator sync: seek and playback state ride the snapshot. */
    void captureRemote(CompoundTag tag) {
        if (current == null) return;
        var t = new CompoundTag();
        t.putInt("index", index);
        t.putInt("elapsed", (int) elapsed);
        t.putBoolean("playing", playing);
        tag.put("timing", t);
    }

    /** 不经 replay()：快照的拍位就是权威，重拨回起点会在旁观端闪一帧。
     *  Skip replay(): the snapshot's tick is authoritative — re-seeking to zero would flicker. */
    void applyRemote(CompoundTag tag, Scene scene) {
        current = scene == null ? null : traces.get(scene);
        var t = tag.getCompound("timing");
        if (current == null || t.isEmpty()) {
            index = 0;
            elapsed = 0;
            playing = active();
            return;
        }
        index = Math.clamp(t.getInt("index"), 0, size() - 1);
        elapsed = Math.clamp(t.getInt("elapsed"), 0, STEP_MS - 1);
        playing = t.getBoolean("playing");
    }

    boolean active() { return current != null; }
    boolean playing() { return playing; }
    int index() { return index; }
    int size() { return active() ? current.rows().getLast().size() : 0; }
    int value(int row, int tick) { return current.rows().get(row).get(tick); }
    int output() { return current.rows().getLast().get(index); }

    void seek(int target) {
        if (!active()) return;
        index = Math.clamp(target, 0, size() - 1);
        elapsed = 0;
        playing = false;
    }

    void replay() {
        index = 0;
        elapsed = 0;
        playing = active();
    }

    void toggle() {
        if (!active()) return;
        if (index == size() - 1) replay();
        else playing = !playing;
    }

    void tick(long deltaMs) {
        if (!playing || deltaMs <= 0) return;
        if (deltaMs >= (size() - 1L - index) * STEP_MS - elapsed) {
            seek(size() - 1);
            return;
        }
        elapsed += deltaMs;
        index += (int) (elapsed / STEP_MS);
        elapsed %= STEP_MS;
    }
}
