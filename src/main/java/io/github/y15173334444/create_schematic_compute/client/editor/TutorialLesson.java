package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.*;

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
    private final List<Wire> example = new ArrayList<>();
    private final Map<Map<Port, Port>, Scene> scenes = new HashMap<>();
    private final Map<Port, Port> wires = new LinkedHashMap<>();
    private final Map<Port, Port> connections = Collections.unmodifiableMap(wires);
    private final List<String> lines = new ArrayList<>();
    private Phase phase;
    private TutorialMotion motion;
    private String caption;
    private int narration, step, cue;
    private long demoMs, durationMs = DEMO_MS;
    private Scene scene;

    TutorialLesson(NodeTutorial course) {
        this.course = course;
        example.addAll(course.initial());
        for (var demo : course.demo()) example.add(demo.wire());
        for (Scene item : course.scenes()) scenes.put(TutorialGraphs.wiring(item.wires()), item);
        if (course.panel() == null) startGraph();
        else show(Phase.PANEL_OPEN, course.panel().open(), EXPLAIN);
    }

    private void startGraph() {
        resetGraph();
        show(Phase.INTRO, course.intro().getFirst(), EXPLAIN);
    }

    NodeTutorial course() { return course; }
    Phase phase() { return phase; }
    Map<Port, Port> connections() { return connections; }
    Port source(Port input) { return wires.get(input); }
    String readout() { return scene == null ? "" : scene.readout(); }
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
    boolean demonstrating() { return phase == Phase.DEMO || phase == Phase.PANEL_DEMO; }
    void fitNarration(long speechMs) {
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
        // 多个示例输入仍未连接时，让玩家自行选择顺序。 / Leave the order open when several inputs are free.
        Port free = null;
        for (Wire wire : example) {
            if (wires.containsKey(wire.to())) continue;
            if (free != null) return null;
            free = wire.to();
        }
        return free;
    }

    private void resetGraph() {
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
                if (course.panel().goals().isEmpty()) startGraph();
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
        show(Phase.PANEL_DEMO, course.panel().demo().get(step).line(), EXPLAIN);
    }

    private void finishPanelDemo() {
        step = course.panel().demo().size();
        demoMs = durationMs;
        show(Phase.PANEL_RESULT, course.panel().result(), EXPLAIN);
    }

    void skipPanel() {
        if (showingPanel()) startGraph();
    }

    void expandPanel() {
        if (phase == Phase.PANEL_OPEN) startPanelDemo();
        else if (phase == Phase.PANEL_START)
            show(Phase.PANEL_PRACTICE, course.panel().goals().getFirst().task(), LISTEN);
    }

    // 松手时才判定。拖过目标刻度不算完成，允许作者按滑轨精度设置容差。
    // Check on release, not while crossing a target. Each goal can allow for track precision.
    void checkPanel(float value) {
        if (phase != Phase.PANEL_PRACTICE) return;
        var goals = course.panel().goals();
        Goal goal = goals.get(step);
        if (!goal.accepts(value)) {
            speak(phase, goal.retry(), RETRY);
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
        if (!demonstrating() || deltaMs <= 0) return;
        while (deltaMs >= durationMs - demoMs) {
            deltaMs -= durationMs - demoMs;
            if (phase == Phase.DEMO) landWire();
            else if (++step < course.panel().demo().size()) panelAdjustment();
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
            show(Phase.PANEL_START, new Line(TutorialUi.PREFIX + "panel.expand",
                TutorialUi.PREFIX + "panel.expand.caption"), LISTEN);
            return;
        }
        if (phase != Phase.INVITE) return;
        resetGraph();
        show(Phase.PRACTICE, course.practice().task(), LISTEN);
    }

    void invalidWire() {
        if (phase == Phase.PRACTICE) speak(phase, course.practice().invalid(), RETRY);
    }

    void connect(Port from, Port to) {
        if (phase != Phase.PRACTICE || from == null || to == null) return;
        if (from.node().equals(to.node())) {
            invalidWire();
        } else if (wires.containsKey(to)) {
            String key = scene != null && !scene.occupied().isEmpty() ? scene.occupied() : course.practice().occupied();
            speak(phase, key, RETRY);
        } else {
            wires.put(to, from);
            react();
        }
    }

    void disconnect(Port input) {
        if (phase == Phase.PRACTICE && wires.remove(input) != null) react();
    }

    private void react() {
        scene = scenes.get(wires);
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
}
