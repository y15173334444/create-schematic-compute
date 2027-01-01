package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Pose;

import java.util.Objects;

import static io.github.y15173334444.create_schematic_compute.client.editor.LivePresets.Mode.*;
import static io.github.y15173334444.create_schematic_compute.client.editor.MotionSequence.Ease.SMOOTH;
import static io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Channel.*;

/** 直播只覆盖待机底片的翼尾，面捕与其余骨骼照常采样。
 *  Override only wings and tail over idle.daily, leaving capture and all other bones alone. */
final class LivePresets {
    enum Mode {
        AUTO("自动轮换", 0, 0, 0, 0),
        QUIET("安静陪伴", 15_000, 2, 5, 2),
        GREET("展翼致意", 8_000, 1, 9, 4),
        SWAY("轻快摆尾", 7_000, 3, 17, 6);

        final String label;
        private final int millis, swings, yaw, pitch;

        Mode(String label, int millis, int swings, int yaw, int pitch) {
            this.label = label;
            this.millis = millis;
            this.swings = swings;
            this.yaw = yaw;
            this.pitch = pitch;
        }
    }

    private static final int AUTO_MS = QUIET.millis + GREET.millis + SWAY.millis;
    private static final int SETTLE_MS = 2500;
    private static final int TAIL_FADE_MS = 650;
    private Mode mode = AUTO, current = QUIET;
    private int elapsed;
    private Pose entry = Pose.EMPTY;

    Mode mode() { return mode; }
    Mode current() { return current; }
    float progress() { return elapsed / (float) current.millis; }

    void reset() {
        mode = AUTO;
        current = QUIET;
        elapsed = 0;
        entry = Pose.EMPTY;
    }

    void select(Mode selected) {
        if (mode == selected) return;
        mode = Objects.requireNonNull(selected);
        Mode next = mode == AUTO ? QUIET : mode;
        // 锁定正在轮播的动作时保留当前进度。 / Pin an active loop without restarting it.
        if (next == current) return;
        entry = pose();
        current = next;
        elapsed = 0;
    }

    void tick(long deltaMillis) {
        if (deltaMillis <= 0) return;
        if (deltaMillis >= current.millis - elapsed) entry = Pose.EMPTY;
        // 先跳过完整周期，窗口休眠后也只需处理至多三个分段。
        // Skip whole cycles so even a suspended window crosses at most three remaining segments.
        elapsed += (int) (deltaMillis % (mode == AUTO ? AUTO_MS : current.millis));
        while (elapsed >= current.millis) {
            elapsed -= current.millis;
            if (mode == AUTO) current = current == QUIET ? GREET : current == GREET ? SWAY : QUIET;
        }
    }

    Pose pose() {
        float wing = entry.value(WING_LEFT);
        boolean folding = entry.folding();
        if (current == GREET) {
            // 登场原速展开 0–84 帧，停半秒，再沿 84–156 帧收回。中途反向仍沿原轨迹。
            // Play the entrance at native speed, hold for half a second, then fold. Reverse on the same path.
            if (elapsed < 3500) wing += (1 - wing) * (elapsed / 3500f);
            else {
                wing = Math.clamp((7000 - elapsed) / 3000f, 0, 1);
                folding = wing > 0;
            }
        } else if (elapsed < SETTLE_MS) {
            wing *= 1 - SMOOTH.weight(elapsed / (float) SETTLE_MS);
        } else {
            // 两次轻抬，始末均为收拢。 / Two small lifts, starting and ending tucked.
            double lift = Math.sin(Math.TAU * (elapsed - SETTLE_MS) / (current.millis - SETTLE_MS));
            wing = (float) (lift * lift) * (current == QUIET ? .11f : .16f);
            folding = false;
        }

        // 尾尖摆到两侧时稍抬，自动换段时回中，手动打断时从屏幕上的姿势接续。
        // Lift at each side, center at loop boundaries and ease out of the visible pose on interruption.
        float side = (float) Math.sin(Math.TAU * current.swings * progress());
        float fade = SMOOTH.weight(Math.min(1, elapsed / (float) TAIL_FADE_MS));
        float gain = fade * SMOOTH.weight(Math.min(1, (current.millis - elapsed) / (float) TAIL_FADE_MS));
        return Pose.builder().wings(wing).folding(folding)
                .tail(entry.value(TAIL_YAW) * (1 - fade) + current.yaw * side * gain,
                        entry.value(TAIL_PITCH) * (1 - fade) + current.pitch * side * side * gain).build();
    }
}
