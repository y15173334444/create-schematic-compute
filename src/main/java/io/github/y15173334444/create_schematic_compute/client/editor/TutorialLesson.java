package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.PinId;
import io.github.y15173334444.create_schematic_compute.graph.PinType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Source.*;
import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialMotion.*;

/** 加法示例的独立脚本，不持有玩家工程。 / Self-contained Add lesson with no reference to the player's graph. */
final class TutorialLesson {
    enum Phase { INTRO, PREDICT, DEMO, RESULT, INVITE, PRACTICE, PASSED }

    enum Source {
        NONE(0), FIVE(5), THREE(3);

        private static final String OUTPUT = PinId.format(PinType.FLOAT, "0");
        private final int value;

        Source(int value) { this.value = value; }

        String pinId() { return this == NONE ? "" : OUTPUT; }
        int value() { return value; }
    }

    enum Pin {
        A("0"), B("1");

        private final String pinId;

        Pin(String param) { pinId = PinId.format(PinType.FLOAT, param); }

        String pinId() { return pinId; }
    }

    // 固定示例的九幅画面。数值随脚本预排，通关条件只看接线。
    // Nine scripted frames. Each has a preset readout, but only wiring determines success.
    private enum Scene {
        EMPTY(NONE, NONE, 0, "empty", LISTEN),
        START(NONE, THREE, 3, "wire_a", LISTEN),
        THREE_ONLY(THREE, NONE, 3, "wire_b", LISTEN),
        FIVE_ON_A(FIVE, NONE, 5, "finish_b", LISTEN),
        FIVE_ON_B(NONE, FIVE, 5, "finish_a", LISTEN),
        TWO_THREES(THREE, THREE, 6, "need_five", RETRY),
        EXAMPLE(FIVE, THREE, 8, "correct", CORRECT),
        SWAPPED(THREE, FIVE, 8, "swapped", CURIOUS),
        DOUBLED(FIVE, FIVE, 10, "doubled", CURIOUS);

        final Map<String, Source> inputs;
        final int readout;
        final String line;
        final TutorialMotion motion;

        Scene(Source a, Source b, int readout, String line, TutorialMotion motion) {
            inputs = Map.of(Pin.A.pinId(), a, Pin.B.pinId(), b);
            this.readout = readout;
            this.line = line;
            this.motion = motion;
        }

        Scene with(Pin pin, Source source) {
            Pin other = pin == Pin.A ? Pin.B : Pin.A;
            for (Scene next : values()) {
                if (next.inputs.get(pin.pinId()) == source
                        && next.inputs.get(other.pinId()) == inputs.get(other.pinId())) return next;
            }
            throw new IllegalStateException("Missing tutorial scene");
        }

        boolean meetsGoal() {
            return inputs.containsValue(FIVE) && !inputs.containsValue(NONE);
        }
    }

    private static final String LINE_PREFIX = "gui.create_schematic_compute.tutorial.line.";
    static final long DEMO_MS = 2400;

    private final List<String> lines = new ArrayList<>();
    private Scene scene = Scene.START;
    private Phase phase;
    private TutorialMotion motion;
    private long demoMs;
    private int cue;

    TutorialLesson() {
        show(Phase.INTRO, "intro", EXPLAIN);
    }

    Phase phase() { return phase; }
    Source source(Pin pin) { return scene.inputs.get(pin.pinId()); }
    int displayedValue() { return scene.readout; }
    String lineKey() { return lines.getLast(); }
    List<String> history() { return Collections.unmodifiableList(lines); }
    TutorialMotion motion() { return motion; }
    int cue() { return cue; }
    double demoProgress() { return (double) demoMs / DEMO_MS; }

    private void show(Phase next, String line, TutorialMotion motion) {
        // 同样的接线也能唤醒待机，但不会在记录里重复台词。
        // A repeated attempt wakes the portrait without duplicating a transcript line.
        cue++;
        phase = next;
        this.motion = motion;
        String key = LINE_PREFIX + line;
        if (lines.isEmpty() || !lineKey().equals(key)) lines.add(key);
    }

    /** 只推进已显示完整的句子。 / Advance one fully revealed line. */
    void advance() {
        switch (phase) {
            case INTRO -> show(Phase.PREDICT, "predict", EXPLAIN);
            case PREDICT -> startDemo();
            case RESULT -> show(Phase.INVITE, "invite", LISTEN);
            default -> {}
        }
    }

    private void startDemo() {
        scene = Scene.START;
        demoMs = 0;
        show(Phase.DEMO, "demo", EXPLAIN);
    }

    void tick(long deltaMs) {
        if (phase != Phase.DEMO || deltaMs <= 0) return;
        if (deltaMs >= DEMO_MS - demoMs) skipDemo();
        else demoMs += deltaMs;
    }

    void skipDemo() {
        if (phase != Phase.DEMO) return;
        demoMs = DEMO_MS;
        scene = Scene.EXAMPLE;
        show(Phase.RESULT, "result", EXPLAIN);
    }

    void replay() {
        if (phase == Phase.RESULT) startDemo();
    }

    void practice() {
        if (phase != Phase.INVITE) return;
        scene = Scene.START;
        demoMs = 0;
        show(Phase.PRACTICE, "practice", LISTEN);
    }

    void invalidWire() {
        if (phase == Phase.PRACTICE) show(phase, "invalid", RETRY);
    }

    void connect(Source source, Pin pin) {
        if (phase != Phase.PRACTICE || source == NONE) return;
        if (source(pin) != NONE) {
            String hint = !scene.inputs.containsValue(NONE) ? "occupied_both"
                    : pin == Pin.A ? "occupied_a" : "occupied_b";
            show(phase, hint, RETRY);
            return;
        }
        changeWire(pin, source);
    }

    void disconnect(Pin pin) {
        if (phase == Phase.PRACTICE && source(pin) != NONE) changeWire(pin, NONE);
    }

    private void changeWire(Pin pin, Source source) {
        scene = scene.with(pin, source);
        show(scene.meetsGoal() ? Phase.PASSED : Phase.PRACTICE, scene.line, scene.motion);
    }
}
