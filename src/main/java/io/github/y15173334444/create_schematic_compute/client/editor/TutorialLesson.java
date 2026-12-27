package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.PinId;
import io.github.y15173334444.create_schematic_compute.graph.PinType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Source.*;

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
        EMPTY(NONE, NONE, 0, "empty", "listen"),
        START(NONE, THREE, 3, "wire_a", "listen"),
        THREE_ONLY(THREE, NONE, 3, "wire_b", "listen"),
        FIVE_ON_A(FIVE, NONE, 5, "finish_b", "listen"),
        FIVE_ON_B(NONE, FIVE, 5, "finish_a", "listen"),
        TWO_THREES(THREE, THREE, 6, "need_five", "curious"),
        EXAMPLE(FIVE, THREE, 8, "correct", "explain"),
        SWAPPED(THREE, FIVE, 8, "swapped", "curious"),
        DOUBLED(FIVE, FIVE, 10, "doubled", "curious");

        final Map<String, Source> inputs;
        final int readout;
        final String line;
        final String pose;

        Scene(Source a, Source b, int readout, String line, String pose) {
            inputs = Map.of(Pin.A.pinId(), a, Pin.B.pinId(), b);
            this.readout = readout;
            this.line = line;
            this.pose = pose;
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
    private String pose;
    private long demoMs;

    TutorialLesson() {
        show(Phase.INTRO, "intro", "explain");
    }

    Phase phase() { return phase; }
    Source source(Pin pin) { return scene.inputs.get(pin.pinId()); }
    int displayedValue() { return scene.readout; }
    String lineKey() { return lines.getLast(); }
    List<String> history() { return Collections.unmodifiableList(lines); }
    String pose() { return pose; }
    double demoProgress() { return (double) demoMs / DEMO_MS; }

    private void show(Phase next, String line, String pose) {
        phase = next;
        this.pose = pose;
        String key = LINE_PREFIX + line;
        if (lines.isEmpty() || !lineKey().equals(key)) lines.add(key);
    }

    /** 只推进已显示完整的句子。 / Advance one fully revealed line. */
    void advance() {
        switch (phase) {
            case INTRO -> show(Phase.PREDICT, "predict", "explain");
            case PREDICT -> startDemo();
            case RESULT -> show(Phase.INVITE, "invite", "listen");
            default -> {}
        }
    }

    private void startDemo() {
        scene = Scene.START;
        demoMs = 0;
        show(Phase.DEMO, "demo", "explain");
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
        show(Phase.RESULT, "result", "explain");
    }

    void replay() {
        if (phase == Phase.RESULT) startDemo();
    }

    void practice() {
        if (phase != Phase.INVITE) return;
        scene = Scene.START;
        demoMs = 0;
        show(Phase.PRACTICE, "practice", "listen");
    }

    void invalidWire() {
        if (phase == Phase.PRACTICE) show(phase, "invalid", "listen");
    }

    void connect(Source source, Pin pin) {
        if (phase != Phase.PRACTICE || source == NONE) return;
        if (source(pin) != NONE) {
            String hint = !scene.inputs.containsValue(NONE) ? "occupied_both"
                    : pin == Pin.A ? "occupied_a" : "occupied_b";
            show(phase, hint, "listen");
            return;
        }
        changeWire(pin, source);
    }

    void disconnect(Pin pin) {
        if (phase == Phase.PRACTICE && source(pin) != NONE) changeWire(pin, NONE);
    }

    private void changeWire(Pin pin, Source source) {
        scene = scene.with(pin, source);
        show(scene.meetsGoal() ? Phase.PASSED : Phase.PRACTICE, scene.line, scene.pose);
    }
}
