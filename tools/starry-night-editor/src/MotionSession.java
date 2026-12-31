package io.github.y15173334444.create_schematic_compute.client.editor;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

import io.github.y15173334444.create_schematic_compute.client.editor.MotionSequence.Ease;
import io.github.y15173334444.create_schematic_compute.client.editor.MotionSequence.Key;
import io.github.y15173334444.create_schematic_compute.client.editor.PoseSession.Frame;
import io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Pose;

import static io.github.y15173334444.create_schematic_compute.client.editor.MotionSequence.*;

/** 播放头与内容分开，预览和定位都不进入编辑历史。 / Playback and navigation never enter the document history. */
final class MotionSession extends PoseTarget {
    static final int STEP = PoseSession.FPS / 2;
    private record Edit(MotionSequence sequence, int cursor) {}

    private final ArrayDeque<Edit> past = new ArrayDeque<>(), future = new ArrayDeque<>();
    private Edit gesture;
    private MotionSequence sequence = EMPTY, saved = EMPTY;
    private MotionLibrary.Entry source;
    private int cursor;
    private boolean dirty;

    MotionSequence sequence() { return sequence; }
    MotionLibrary.Entry source() { return source; }
    List<Key> keys() { return sequence.keys(); }
    int cursor() { return cursor; }
    boolean dirty() { return dirty; }
    boolean canUndo() { return !past.isEmpty(); }
    boolean canRedo() { return !future.isEmpty(); }
    boolean empty() { return keys().isEmpty(); }
    boolean full() { return keys().size() >= MAX_KEYS; }

    void open(MotionLibrary.Entry entry) {
        past.clear();
        future.clear();
        gesture = null;
        source = entry;
        sequence = saved = entry == null ? EMPTY : entry.sequence();
        cursor = 0;
        dirty = false;
    }

    void saved(MotionLibrary.Entry entry) {
        source = entry;
        saved = sequence;
        dirty = false;
    }

    void renamed(MotionLibrary.Entry entry) { source = entry; }

    int selected() {
        int i = sequence.floor(cursor);
        return i >= 0 && keys().get(i).at() == cursor ? i : -1;
    }

    int segment() {
        if (cursor >= sequence.last()) return -1;
        return sequence.floor(cursor);
    }

    Key key() { return keys().get(selected()); }
    @Override Frame current() { return key().frame(); }

    void seek(int at) { cursor = Math.clamp(at,0,MAX_FRAME); }

    void adjacent(int direction) {
        if (empty()) return;
        int i = sequence.floor(cursor);
        if (direction > 0) i++; else if (keys().get(i).at() == cursor) i--;
        seek(keys().get(Math.clamp(i,0,keys().size()-1)).at());
    }

    boolean advance(long time) {
        int end = sequence.last();
        if (end == 0) { seek(0); return false; }
        if (sequence.loop()) {
            // 首尾相同时不在循环处多停一帧。 / A closing copy of the first pose is not held twice.
            boolean closed = keys().getFirst().frame().same(keys().getLast().frame());
            seek((int)(time % (closed ? end : end+1)));
            return true;
        }
        seek(Math.clamp(time,0,end));
        return time < end;
    }

    private Edit snapshot() { return new Edit(sequence,cursor); }

    @Override void begin() { finish(); gesture = snapshot(); }

    @Override void finish() {
        if (gesture != null && !sequence.same(gesture.sequence)) remember(gesture);
        gesture = null;
    }

    private void remember(Edit before) {
        future.clear();
        if (past.size() >= 100) past.removeFirst();
        past.addLast(before);
    }

    private void restore(Edit edit) {
        sequence = edit.sequence;
        cursor = edit.cursor;
        dirty = !sequence.same(saved);
    }

    private void change(MotionSequence next, int at) {
        if (sequence.same(next)) return;
        if (gesture == null) remember(snapshot());
        restore(new Edit(next,at));
    }

    void undo() {
        finish();
        if (!canUndo()) return;
        future.addLast(snapshot());
        restore(past.removeLast());
    }

    void redo() {
        finish();
        if (!canRedo()) return;
        past.addLast(snapshot());
        restore(future.removeLast());
    }

    void toggleLoop() { change(new MotionSequence(keys(),!sequence.loop()),cursor); }

    private void replace(int i, Key key, int at) {
        var next = new ArrayList<>(keys());
        next.set(i,key);
        change(new MotionSequence(next,sequence.loop()),at);
    }

    void add(PoseLibrary.Entry pose, boolean insert) {
        int at = empty() ? 0 : insert ? cursor : sequence.last()+STEP;
        var frame = new Frame(pose.clip(),pose.frame(),pose.pose());
        int left = sequence.floor(at);
        if (left >= 0 && keys().get(left).at() == at)
            throw new IllegalArgumentException("此处已有关键帧，请选择空白位置或使用替换。");
        if (full() || at > MAX_FRAME) throw new IllegalArgumentException("已达到动作长度或关键帧数量上限。");
        // 插入的两段继承同一节奏，追加的新段使用默认时序。
        // Splitting a segment preserves its rhythm on both halves. Appending starts fresh.
        var split = left < 0 || at > sequence.last() ? null : keys().get(left);
        var next = new ArrayList<>(keys());
        next.add(left+1,new Key(at,pose.name(),frame,split == null ? Ease.SMOOTH : split.ease(),
                split == null ? PartTiming.NONE : split.timing()));
        change(new MotionSequence(next,sequence.loop()),at);
    }

    void substitute(PoseLibrary.Entry pose) {
        var frame = new Frame(pose.clip(),pose.frame(),pose.pose());
        replace(selected(),new Key(cursor,pose.name(),frame,key().ease(),key().timing()),cursor);
    }

    void remove() {
        int i = selected();
        if (i < 0) return;
        var next = new ArrayList<>(keys());
        next.remove(i);
        if (i == next.size() && i > 0) next.set(i-1,next.getLast().timed(PartTiming.NONE));
        if (i == 0 && !next.isEmpty()) {
            int shift = next.getFirst().at();
            next.replaceAll(k -> k.move(k.at()-shift));
        }
        int at = next.isEmpty() ? 0 : next.get(Math.min(i,next.size()-1)).at();
        change(new MotionSequence(next,sequence.loop()),at);
    }

    int earliest(int index) { return index == 0 ? 0 : keys().get(index-1).at()+1; }
    int latest(int index) {
        if (index == 0) return 0;
        return index == keys().size()-1 ? MAX_FRAME : keys().get(index+1).at()-1;
    }

    void move(int index, int target) {
        int at = Math.clamp(target,earliest(index),latest(index));
        replace(index,keys().get(index).move(at),at);
    }

    void ease(Ease ease) {
        int i = segment();
        if (i < 0) return;
        var old = keys().get(i);
        replace(i,new Key(old.at(),old.name(),old.frame(),ease,old.timing()),cursor);
    }

    void timing(PartTiming timing) {
        int i = segment();
        if (i < 0) return;
        var key = keys().get(i);
        replace(i,key.timed(timing),cursor);
    }

    @Override void pose(Pose pose) {
        var old = current();
        replace(selected(),new Key(cursor,key().name(),new Frame(old.clip(),old.index(),pose),
                key().ease(),key().timing()),cursor);
    }
}
