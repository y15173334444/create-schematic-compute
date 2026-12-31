package io.github.y15173334444.create_schematic_compute.client.editor;

import java.util.ArrayDeque;
import java.util.Objects;

import io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Pose;

/** 单个打开的姿势。撤销以一次拖动或播放为单位。 / Undo whole gestures in the open document. */
final class PoseSession extends PoseTarget {
    static final int FPS = 24;
    private static final int HISTORY = 100;
    record Frame(String clip, int index, Pose pose) {
        boolean same(Frame other) {
            return clip.equals(other.clip) && index == other.index && (pose == other.pose ||
                    pose.folding() == other.pose.folding() && pose.channels().equals(other.pose.channels()));
        }
    }

    private final StarryNightSampler sampler;
    private final ArrayDeque<Frame> past = new ArrayDeque<>(), future = new ArrayDeque<>();
    private Frame current, start, saved;
    private PoseLibrary.Entry source;

    PoseSession(StarryNightSampler sampler) {
        this.sampler = sampler;
        open(null);
    }

    Frame current() { return current; }
    PoseLibrary.Entry source() { return source; }
    boolean dirty() { return !current.same(saved); }
    boolean canUndo() { return !past.isEmpty(); }
    boolean canRedo() { return !future.isEmpty(); }
    int last(String clip) { return sampler.frames(clip) - (sampler.loop(clip) ? 1 : 0); }

    void open(PoseLibrary.Entry entry) {
        start = null;
        past.clear();
        future.clear();
        source = entry;
        current = saved = entry == null ? new Frame("idle.daily", 0, Pose.EMPTY)
                : new Frame(entry.clip(), entry.frame(), entry.pose());
    }

    void saved(PoseLibrary.Entry entry) {
        source = Objects.requireNonNull(entry);
        saved = current;
    }

    void renamed(PoseLibrary.Entry entry) { source = Objects.requireNonNull(entry); }

    void begin() {
        finish();
        start = current;
    }

    void finish() {
        if (start != null && !start.same(current)) remember(start);
        start = null;
    }

    private void remember(Frame frame) {
        future.clear();
        if (past.size() == HISTORY) past.removeFirst();
        past.addLast(frame);
    }

    private void change(Frame frame) {
        if (current.same(frame)) return;
        if (start == null) remember(current);
        current = frame;
    }

    void undo() {
        finish();
        if (!canUndo()) return;
        future.addLast(current);
        current = past.removeLast();
    }

    void redo() {
        finish();
        if (!canRedo()) return;
        past.addLast(current);
        current = future.removeLast();
    }

    void clip(String clip) {
        if (!sampler.clips().contains(clip)) throw new IllegalArgumentException(clip);
        change(new Frame(clip, 0, current.pose));
    }

    void seek(int index) {
        change(new Frame(current.clip, Math.clamp(index, 0, last(current.clip)), current.pose));
    }

    // 播放按经过的时间定位，繁忙时跳过屏幕帧，不累积时差。
    // Seek by elapsed time so missed paints never slow the animation clock.
    boolean advance(long index) {
        boolean loop = sampler.loop(current.clip);
        int last = last(current.clip);
        seek(loop ? (int) (index % (last + 1)) : Math.clamp(index, 0, last));
        return loop || index < last;
    }

    void pose(Pose pose) { change(new Frame(current.clip, current.index, pose)); }
}
