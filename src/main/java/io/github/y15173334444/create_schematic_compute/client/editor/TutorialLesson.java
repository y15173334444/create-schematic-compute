package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.*;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialMotion.*;

/** 一次播放只维护示例接线与对白，绝不访问玩家工程或调用节点行为。
 *  A playback owns its wiring and dialogue. It never touches the player's graph or runs node behavior. */
final class TutorialLesson {
    enum Phase {
        PANEL_OPEN, PANEL_DEMO, PANEL_RESULT, PANEL_INVITE, PANEL_START, PANEL_PRACTICE, PANEL_PASSED,
        INTRO, PREDICT, DEMO, RESULT, INVITE, PRACTICE, PASSED
    }
    static final long DEMO_MS = 2400;

    private final NodeTutorial course;
    // 这些手调练习不依赖浮点参数。 / These exercises need no float slots.
    record Setup(List<Line> lines, Line invite, Line task, Line success) {}
    private final Setup exercise;
    private final List<Line> setup;
    private String label = DisplayTutorials.TEXT_SAMPLE;
    private final String fixedWireHint;
    private final boolean scriptedPaths;
    private final TutorialTiming timing;
    private final List<Wire> example = new ArrayList<>();
    private final Map<Map<Port, Port>, Scene> scenes = new HashMap<>();
    private final Map<Port, Port> wires = new LinkedHashMap<>();
    private final Map<Port, Port> connections = Collections.unmodifiableMap(wires);
    private final List<String> lines = new ArrayList<>();
    private Phase phase;
    private TutorialMotion motion;
    private String caption;
    private int narration, step, cue, wiringRound;
    private long demoMs, durationMs = DEMO_MS;
    private Scene scene;
    /** 旁观副本：时钟只平滑推进、不自动落线或换幕（步骤以快照为准）。
     *  Watch replica: the clock only smooths forward — wires land and phases flip on the snapshot. */
    private boolean remote;

    TutorialLesson(NodeTutorial course) {
        this(course, null);
    }

    private TutorialLesson(NodeTutorial course, TutorialLesson previous) {
        this.course = course;
        timing = TimingTutorials.playback(course);
        var part = SignalTutorials.example(course);
        fixedWireHint = part != null ? "line.signal.fixed" : timing != null ? "line.timing.fixed"
            : course == InputTutorials.course(NodeType.SPLIT) ? "line.split.fixed"
            : course == InputTutorials.course(NodeType.VEC3_SPLIT) ? "line.vec3_split.fixed"
            : course == ChannelSplitTutorial.COURSE ? "line.channel.fixed"
            : course == SpatialTutorials.POSE_CONVERT ? "line.pose_convert.fixed"
            : course == SwitchTutorials.RELAY_A || course == SwitchTutorials.RELAY_B ? "line.relay.fixed" : null;
        scriptedPaths = fixedWireHint != null || course == AngleTutorials.DIRECTION
            || course == SpatialTutorials.POSITION || InputTutorials.contains(course) || DisplayTutorials.contains(course)
            || EncapTutorials.contains(course) || TutorialGraphs.usesAudioBus(course) || VectorTutorials.contains(course);
        exercise = course == FormulaTutorial.COURSE
            ? new Setup(FormulaTutorial.SETUP, FormulaTutorial.INVITE, FormulaTutorial.TASK, FormulaTutorial.SUCCESS)
            : BasicTutorials.frequency(course) ? BasicTutorials.FREQUENCY
            : course == CommentTutorial.COURSE ? CommentTutorial.SETUP
            : course == WaveShaperTutorial.COURSE ? WaveShaperTutorial.SETUP : DisplayTutorials.setup(course);
        setup = course == EncapTutorials.BOX ? TutorialEncapSetup.lines()
            : exercise != null ? exercise.lines()
            : part != null && part.hasSetup() ? TutorialSignalSetup.lines(part.type()) : List.of();
        if (previous != null) {
            lines.addAll(previous.history());
            cue = previous.cue;
        }
        example.addAll(course.initial());
        for (var demo : course.demo()) example.add(demo.wire());
        for (Scene item : course.scenes()) scenes.put(TutorialGraphs.wiring(item.wires()), item);
        if (!setup.isEmpty()) show(Phase.PANEL_OPEN, setup.getFirst(), EXPLAIN);
        else if (course.panel() == null) startGraph();
        else show(Phase.PANEL_OPEN, course.panel().open(), EXPLAIN);
    }

    // 切换示例保留对白和动作序号，接线与相机重新开始。
    // Carry history and animation cues across examples, leaving wiring and camera behind.
    TutorialLesson nextExample() {
        if (phase != Phase.INVITE && phase != Phase.PASSED) return null;
        var next = SignalTutorials.next(course);
        return next == null ? null : new TutorialLesson(next, this);
    }

    private void startGraph() {
        resetGraph();
        show(Phase.INTRO, course.intro().getFirst(), EXPLAIN);
    }

    NodeTutorial course() { return course; }
    Phase phase() { return phase; }
    Map<Port, Port> connections() { return connections; }
    Port source(Port input) { return wires.get(input); }
    TutorialTiming timing() { return timing; }
    String readout() {
        if (timing != null && timing.active()) return Integer.toString(timing.output());
        return scene == null ? "" : scene.readout();
    }
    String captionKey() { return caption; }
    String lineKey() { return lines.getLast(); }
    List<String> history() { return Collections.unmodifiableList(lines); }
    TutorialMotion motion() { return motion; }
    int cue() { return cue; }
    double demoProgress() { return (double) demoMs / durationMs; }
    boolean showingPanel() {
        return switch (phase) {
            case PANEL_OPEN, PANEL_DEMO, PANEL_RESULT, PANEL_INVITE, PANEL_START, PANEL_PRACTICE, PANEL_PASSED -> true;
            default -> false;
        };
    }
    int panelStep() { return step; }
    boolean writingFormula() { return course == FormulaTutorial.COURSE && phase == Phase.PANEL_PRACTICE; }

    int panelSteps() {
        if (exercise != null && phase == Phase.PANEL_PRACTICE)
            return course == CommentTutorial.COURSE || course == WaveShaperTutorial.COURSE
                || exercise == BasicTutorials.FREQUENCY ? 2 : 1;
        if (!setup.isEmpty()) return setup.size() - 2;
        return phase == Phase.PANEL_PRACTICE ? course.panel().goals().size() : course.panel().demo().size();
    }
    boolean demonstrating() { return phase == Phase.DEMO || phase == Phase.PANEL_DEMO; }
    void fitNarration(long speechMs) {
        // 旁观端不按本地台词时长改演示节奏——durationMs 由快照拨准（各客户端语言不同）。
        // The watch replica never re-times the demo from local speech — the snapshot owns durationMs.
        if (remote) return;
        if (demonstrating()) durationMs = Math.max(DEMO_MS, speechMs + 120);
    }
    boolean canReplay() { return phase == Phase.PANEL_RESULT || phase == Phase.RESULT && !course.demo().isEmpty(); }
    boolean atEnd() { return phase == Phase.RESULT && course.practice() == null; }
    Wire demoWire() { return phase == Phase.DEMO ? course.demo().get(step).wire() : null; }

    Port focusInput() {
        if (phase == Phase.INTRO && !course.initial().isEmpty()) return course.initial().getFirst().to();
        if (phase == Phase.DEMO) return demoWire().to();
        if ((phase == Phase.INTRO || phase == Phase.PREDICT) && !course.demo().isEmpty())
            return course.demo().getFirst().wire().to();
        if (phase != Phase.PRACTICE) return null;
        if (course == EncapTutorials.OUTPUT) return course.demo().getLast().wire().to();
        if (course == AmplifierTutorial.COURSE && source(AmplifierTutorial.AUDIO) == null)
            return AmplifierTutorial.AUDIO;
        // 多个示例输入仍未连接时，让玩家自行选择顺序。 / Leave the order open when several inputs are free.
        Port free = null;
        for (Wire wire : example) {
            if (wires.containsKey(wire.to())) continue;
            if (free != null) return null;
            free = wire.to();
        }
        return free;
    }

    int wiringRound() { return wiringRound; }

    private void resetGraph() {
        wiringRound++;
        if (timing != null) timing.select(null);
        wires.clear();
        for (Wire wire : course.initial()) wires.put(wire.to(), wire.from());
        scene = scenes.get(wires);
        demoMs = step = 0;
        durationMs = DEMO_MS;
    }

    private void show(Phase next, Line line, TutorialMotion reaction) {
        caption = line.caption();
        speak(next, line.dialogue(), reaction);
    }

    private void speak(Phase next, String key, TutorialMotion reaction) {
        // 重复尝试唤醒角色，但不重复写入同一句。 / React to repeat attempts without duplicating history.
        cue++;
        phase = next;
        motion = reaction;
        if (lines.isEmpty() || !lineKey().equals(key)) lines.add(key);
    }

    void advance() {
        switch (phase) {
            case PANEL_OPEN -> startPanelDemo();
            case PANEL_RESULT -> {
                if (exercise != null) show(Phase.PANEL_INVITE, exercise.invite(), LISTEN);
                else if (!setup.isEmpty() || course.panel().goals().isEmpty()) startGraph();
                else show(Phase.PANEL_INVITE, course.panel().invite(), LISTEN);
            }
            case PANEL_PASSED -> startGraph();
            case INTRO, PREDICT -> {
                if (++narration < course.intro().size())
                    show(Phase.PREDICT, course.intro().get(narration), EXPLAIN);
                else if (course.demo().isEmpty()) show(Phase.RESULT, course.result(), EXPLAIN);
                else startDemo();
            }
            case RESULT -> {
                if (course.practice() != null) show(Phase.INVITE, course.practice().invite(), LISTEN);
            }
            default -> {}
        }
    }

    // 编辑区演示和接线各有自己的图，只有对白、动作和播放时钟贯穿两段。
    // The two diagrams share dialogue, motion and a clock, never node state or connections.
    private void startPanelDemo() {
        step = 0;
        panelAdjustment();
    }

    private void panelAdjustment() {
        demoMs = 0;
        durationMs = DEMO_MS;
        show(Phase.PANEL_DEMO, setup.isEmpty() ? course.panel().demo().get(step).line() : setup.get(step + 1), EXPLAIN);
    }

    private void finishPanelDemo() {
        step = panelSteps();
        demoMs = durationMs;
        show(Phase.PANEL_RESULT, setup.isEmpty() ? course.panel().result() : setup.getLast(), EXPLAIN);
    }

    void skipPanel() {
        if (showingPanel()) startGraph();
    }

    void expandPanel() {
        if (phase == Phase.PANEL_OPEN) startPanelDemo();
        else if (phase == Phase.PANEL_START)
            show(Phase.PANEL_PRACTICE, exercise != null
                ? exercise.task() : course.panel().goals().getFirst().task(), LISTEN);
    }

    // 每次换物品都复核两槽。允许先放右槽，也允许清空或改回已完成的槽。
    // Recheck both slots on every pick. Either order is fine, and a previously filled slot can change.
    void checkFrequency(GraphNode draft) {
        if (phase != Phase.PANEL_PRACTICE || exercise != BasicTutorials.FREQUENCY) return;
        var left = draft.itemParams[0];
        var right = draft.itemParams[1];
        boolean iron = left.is(Items.IRON_INGOT), gold = right.is(Items.GOLD_INGOT);
        step = iron ? 1 : 0;
        if (iron && gold) show(Phase.PANEL_PASSED, exercise.success(), CORRECT);
        else if (left.is(Items.GOLD_INGOT) && right.is(Items.IRON_INGOT))
            show(phase, BasicTutorials.REVERSED, RETRY);
        else if (!iron) show(phase, BasicTutorials.NEED_IRON, left.isEmpty() ? LISTEN : RETRY);
        else show(phase, BasicTutorials.NEED_GOLD, right.isEmpty() ? LISTEN : RETRY);
    }

    // 双击收起时只数实际换行，松开手柄时才核对宽高。
    // Count logical lines on double-click. Check both dimensions only on handle release.
    void checkComment(GraphNode note) {
        if (course != CommentTutorial.COURSE || phase != Phase.PANEL_PRACTICE) return;
        if (step == 0) {
            if (note.displayText.lines().filter(s -> !s.isBlank()).limit(2).count() < 2) {
                show(Phase.PANEL_START, CommentTutorial.SHORT, RETRY);
            } else {
                step++;
                show(phase, CommentTutorial.RESIZE, CORRECT);
            }
        } else if (note.commentWidth >= CommentTutorial.WIDTH && note.commentHeight >= CommentTutorial.HEIGHT) {
            show(Phase.PANEL_PASSED, exercise.success(), CORRECT);
        } else show(phase, CommentTutorial.RETRY_SIZE, RETRY);
    }

    // 双击只能完成加点。删点回到第一步，拖动只在松手时核对目标。
    // Double-click only adds the point. Deletion restarts the task. Check the drag only on release.
    void checkWavePoint(GraphNode draft) {
        if (course != WaveShaperTutorial.COURSE || phase != Phase.PANEL_PRACTICE) return;
        if (draft.curveX.length == 2) {
            if (step == 0) speak(phase, WaveShaperTutorial.LINE + "retry_add", RETRY);
            else {
                step = 0;
                show(phase, WaveShaperTutorial.RESET, LISTEN);
            }
        } else if (step == 0) {
            step = 1;
            show(phase, WaveShaperTutorial.DRAG, CORRECT);
        } else if (draft.curveX[1] == WaveShaperTutorial.MID && draft.curveY[1] == WaveShaperTutorial.GOAL) {
            show(Phase.PANEL_PASSED, exercise.success(), CORRECT);
        } else speak(phase, WaveShaperTutorial.LINE + "retry_drag", RETRY);
    }

    void checkFormula(GraphNode draft) {
        if (!writingFormula()) return;
        String error = FormulaTutorial.problem(draft);
        if (error == null) show(Phase.PANEL_PASSED, exercise.success(), CORRECT);
        else speak(phase, error, RETRY);
    }

    String label() { return label; }

    void checkDisplay(GraphNode draft) {
        if (phase != Phase.PANEL_PRACTICE || exercise == null || !DisplayTutorials.contains(course)
                || !draft.type.id.equals(course.target())) return;
        if (draft.type == NodeType.TEXT ? draft.displayText.isBlank() : draft.textColor != DisplayTutorials.GOLD) {
            speak(phase, TutorialUi.PREFIX + "line." + course.target() + ".retry", RETRY);
            return;
        }
        if (draft.type == NodeType.TEXT) label = draft.displayText;
        show(Phase.PANEL_PASSED, exercise.success(), CORRECT);
    }

    // 数字框按回车确认，其他控件松手后判定。拖过目标刻度不算完成。
    // Check numbers on Enter and other controls on release. Crossing a tick alone does not count.
    void checkPanel(float value) {
        if (phase != Phase.PANEL_PRACTICE) return;
        var goals = course.panel().goals();
        Goal goal = goals.get(step);
        if (!goal.accepts(value)) {
            speak(phase, course == ChannelSplitTutorial.COURSE
                ? ChannelSplitTutorial.retry((int) value) : goal.retry(), RETRY);
        } else if (++step < goals.size()) {
            show(phase, goals.get(step).task(), CORRECT);
        } else {
            show(Phase.PANEL_PASSED, course.panel().success(), CORRECT);
        }
    }

    private void startDemo() {
        resetGraph();
        show(Phase.DEMO, course.demo().getFirst().line(), EXPLAIN);
    }

    void tick(long deltaMs) {
        if (timing != null) timing.tick(deltaMs);
        if (!demonstrating() || deltaMs <= 0) return;
        // 旁观副本只把演示时钟推到幕尾并停住，落线与换幕等操作者的快照。
        // The watch replica only eases the demo clock to the end of the step — wires land on the operator's snapshot.
        if (remote) {
            demoMs = Math.min(durationMs, demoMs + deltaMs);
            return;
        }
        while (deltaMs >= durationMs - demoMs) {
            deltaMs -= durationMs - demoMs;
            if (phase == Phase.DEMO) landWire();
            else if (++step < panelSteps()) panelAdjustment();
            else finishPanelDemo();
            if (!demonstrating()) return;
        }
        demoMs += deltaMs;
    }

    private void landWire() {
        Wire wire = demoWire();
        wires.put(wire.to(), wire.from());
        scene = scenes.get(wires);
        if (++step == course.demo().size()) {
            demoMs = durationMs;
            if (timing != null) timing.select(scene);
            show(Phase.RESULT, course.result(), EXPLAIN);
        } else {
            demoMs = 0;
            durationMs = DEMO_MS;
            show(Phase.DEMO, course.demo().get(step).line(), EXPLAIN);
        }
    }

    void skipDemo() {
        if (phase == Phase.PANEL_DEMO) {
            finishPanelDemo();
            return;
        }
        if (phase != Phase.DEMO) return;
        // 跳到结果时只补线，不把尚未显示的对白写入记录。
        // Fill the remaining wires without logging lines the player never saw.
        while (step < course.demo().size() - 1) {
            Wire wire = course.demo().get(step++).wire();
            wires.put(wire.to(), wire.from());
        }
        landWire();
    }

    void replay() {
        if (phase == Phase.PANEL_RESULT) startPanelDemo();
        else if (canReplay()) startDemo();
    }

    void practice() {
        if (phase == Phase.PANEL_INVITE) {
            step = 0;
            if (course == WaveShaperTutorial.COURSE) {
                show(Phase.PANEL_PRACTICE, exercise.task(), LISTEN);
                return;
            }
            var start = course == CommentTutorial.COURSE ? CommentTutorial.START
                : new Line(TutorialUi.PREFIX + "panel.expand", TutorialUi.PREFIX + "panel.expand.caption");
            show(Phase.PANEL_START, start, LISTEN);
            return;
        }
        if (phase != Phase.INVITE) return;
        resetGraph();
        show(Phase.PRACTICE, course.practice().task(), LISTEN);
    }

    void invalidWire() {
        if (phase == Phase.PRACTICE) speak(phase, course.practice().invalid(), RETRY);
    }

    private boolean scriptedWire(Port from, Port to) {
        return scenes.keySet().stream().anyMatch(s -> from.equals(s.get(to)));
    }

    // 只有封装输出允许在已占用的端口上直接换源。 / Only an encapsulation output accepts a live replacement.
    boolean canReplace(Port from, Port to) {
        return course == EncapTutorials.OUTPUT && !from.equals(source(to)) && scriptedWire(from, to);
    }

    void connect(Port from, Port to) {
        if (phase != Phase.PRACTICE || from == null || to == null) return;
        // 保护上游，坐标课只接受指定的行。附属课程仍可声明稀疏的部分解。
        // Protect upstream routes and limit coordinate exercises to the named rows. Addons can use sparse scenes.
        if (course == InputTutorials.course(NodeType.MUSIC) && InputTutorials.MUSIC_AUDIO.equals(from)
                && InputTutorials.IN.equals(to)) {
            speak(phase, TutorialUi.PREFIX + "line.music.audio", RETRY);
        } else if (from.node().equals(to.node()) || scriptedPaths && !scriptedWire(from, to)) {
            invalidWire();
        } else if (course == AmplifierTutorial.COURSE && AmplifierTutorial.GAIN.equals(to)
                && source(AmplifierTutorial.AUDIO) == null) {
            speak(phase, TutorialUi.PREFIX + "line.amp.first", RETRY);
        } else if (fixedInput(to)) {
            speak(phase, TutorialUi.PREFIX + fixedWireHint, RETRY);
        } else if (wires.containsKey(to) && !canReplace(from, to)) {
            String key = scene != null && !scene.occupied().isEmpty() ? scene.occupied() : course.practice().occupied();
            speak(phase, key, RETRY);
        } else if (!wires.isEmpty() && DisplayTutorials.singleWire(course)) {
            speak(phase, TutorialUi.PREFIX + "line.display.single", RETRY);
        } else {
            wires.put(to, from);
            react();
        }
    }

    private boolean fixedInput(Port input) {
        return fixedWireHint != null && course.initial().stream().anyMatch(w -> w.to().equals(input));
    }

    void disconnect(Port input) {
        if (phase != Phase.PRACTICE) return;
        if (fixedInput(input)) {
            speak(phase, TutorialUi.PREFIX + fixedWireHint, RETRY);
        } else if (wires.remove(input) != null) react();
    }

    private void react() {
        scene = scenes.get(wires);
        if (timing != null) timing.select(scene);
        if (scene == null) {
            // 作者不必枚举全部排列。未列出的部分解仍可继续，错误的线可随时删除。
            // Sparse scripts need not enumerate every permutation. Keep partial attempts editable.
            boolean partial = scenes.entrySet().stream().anyMatch(e ->
                (e.getValue().feedback() == Feedback.CORRECT || e.getValue().feedback() == Feedback.ALTERNATE)
                    && e.getKey().entrySet().containsAll(wires.entrySet()));
            if (partial) speak(phase, course.practice().task().dialogue(), LISTEN);
            else speak(phase, TutorialUi.PREFIX + "retry", RETRY);
            return;
        }
        switch (scene.feedback()) {
            case HINT -> speak(phase, scene.dialogue(), LISTEN);
            case RETRY -> speak(phase, scene.dialogue(), RETRY);
            case CORRECT -> speak(Phase.PASSED, scene.dialogue(), CORRECT);
            case ALTERNATE -> speak(Phase.PASSED, scene.dialogue(), CURIOUS);
        }
        if (phase == Phase.PASSED) caption = TutorialUi.PREFIX + "passed";
    }

    // ── 旁观同步 / spectator sync ──
    // 只序列化课堂推进态；接线表是练习图的最小数据面（一门课只有几个节点）。
    // Serialize the playback state only. The wiring table is the minimal data plane — a course has a few nodes.

    /** 对白历史只留最近 {@link #HISTORY_LIMIT} 行，回看更早的记录不进同步面。
     *  Only the latest {@link #HISTORY_LIMIT} lines sync; older transcript stays local. */
    static final int HISTORY_LIMIT = 48;

    void captureRemote(CompoundTag tag) {
        if (phase == null) return;
        tag.putString("phase", phase.name());
        tag.putInt("step", step);
        tag.putInt("narration", narration);
        tag.putInt("cue", cue);
        tag.putInt("round", wiringRound);
        tag.putInt("demoMs", (int) Math.clamp(demoMs, 0, Integer.MAX_VALUE));
        tag.putInt("durationMs", (int) Math.clamp(durationMs, 0, Integer.MAX_VALUE));
        tag.putString("caption", caption == null ? "" : caption);
        tag.putString("motion", motion == null ? "" : motion.name());
        tag.putString("label", label);
        var history = new ListTag();
        for (int i = Math.max(0, lines.size() - HISTORY_LIMIT); i < lines.size(); i++)
            history.add(StringTag.valueOf(lines.get(i)));
        tag.put("lines", history);
        var wireTag = new ListTag();
        for (var entry : wires.entrySet()) {
            var wire = new CompoundTag();
            wire.putString("tn", entry.getKey().node());
            wire.putString("tp", entry.getKey().pinId());
            wire.putString("fn", entry.getValue().node());
            wire.putString("fp", entry.getValue().pinId());
            wireTag.add(wire);
        }
        tag.put("wires", wireTag);
        if (timing != null) timing.captureRemote(tag);
    }

    /** 把快照拨成旁观副本的权威状态。场景与读数按接线表重推，不搬对象。
     *  Apply the snapshot as the watch replica's authority. Scenes and readouts re-derive from the wiring. */
    void applyRemote(CompoundTag tag) {
        remote = true;
        var name = tag.getString("phase");
        for (Phase candidate : Phase.values())
            if (candidate.name().equals(name)) { phase = candidate; break; }
        step = Math.max(0, tag.getInt("step"));
        narration = Math.max(0, tag.getInt("narration"));
        cue = Math.max(0, tag.getInt("cue"));
        wiringRound = Math.max(0, tag.getInt("round"));
        demoMs = Math.max(0, tag.getInt("demoMs"));
        durationMs = Math.max(DEMO_MS, tag.getInt("durationMs"));
        caption = tag.getString("caption");
        motion = EXPLAIN;
        var motionName = tag.getString("motion");
        for (TutorialMotion candidate : TutorialMotion.values())
            if (candidate.name().equals(motionName)) { motion = candidate; break; }
        label = tag.getString("label");
        lines.clear();
        for (var line : tag.getList("lines", Tag.TAG_STRING))
            if (lines.size() < HISTORY_LIMIT) lines.add(line.getAsString());
        if (lines.isEmpty()) lines.add(TutorialUi.PREFIX + "retry");
        wires.clear();
        var wireTag = tag.getList("wires", Tag.TAG_COMPOUND);
        for (int i = 0; i < wireTag.size(); i++) {
            var wire = wireTag.getCompound(i);
            var from = new Port(wire.getString("fn"), wire.getString("fp"));
            var to = new Port(wire.getString("tn"), wire.getString("tp"));
            wires.put(to, from);
        }
        scene = scenes.get(wires);
        if (timing != null) timing.applyRemote(tag, scene);
    }
}
