package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.editor.LivePresets.Mode;
import io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Pose;

import java.util.Set;

import static io.github.y15173334444.create_schematic_compute.client.editor.LivePresets.Mode.*;
import static io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Channel.*;

/** 直播循环不依赖绘制频率或摄像头帧。 / Check playback without a display clock or camera frames. */
public final class LivePresetsTest {
    public static void main(String[] args) {
        rotation();
        interrupt();
        clock();
        System.out.println("PASS LivePresetsTest");
    }

    private static void rotation() {
        var live = new LivePresets();
        var controls = new StarryNightControls();
        assert controls.capture(Pose.builder().head(5, -15, 8).blink(.5f).build(), 1, 1);
        var channels = Set.of(WING_LEFT, WING_RIGHT, TAIL_YAW, TAIL_PITCH);
        var previous = live.pose();
        for (int ms = 0; ms <= 30_000; ms += 25) {
            assert live.mode() == AUTO;
            assert live.current() == (ms < 15_000 || ms == 30_000 ? QUIET : ms < 23_000 ? GREET : SWAY);
            assert live.progress() >= 0 && live.progress() < 1;
            var pose = live.pose();
            assert pose.channels().keySet().equals(channels);
            assert pose.value(WING_LEFT) == pose.value(WING_RIGHT);
            controls.setPose(pose);
            assert controls.value(HEAD_YAW) == -15 && controls.value(BLINK_LEFT) == .5f;
            assert controls.value(TAIL_YAW) == pose.value(TAIL_YAW);
            assert Math.abs(pose.value(WING_LEFT) - previous.value(WING_LEFT)) < .01f : ms;
            assert Math.abs(pose.value(TAIL_YAW) - previous.value(TAIL_YAW)) < 1.3f : ms;
            assert Math.abs(pose.value(TAIL_PITCH) - previous.value(TAIL_PITCH)) < .6f : ms;
            switch (ms) {
                case 0, 15_000, 23_000, 30_000 -> {
                    assert live.progress() == 0 && pose.value(WING_LEFT) == 0 && pose.value(TAIL_YAW) == 0;
                }
                case 16_750 -> { assert !pose.folding() && pose.value(WING_LEFT) == .5f; }
                case 18_500, 19_000 -> { assert pose.value(WING_LEFT) == 1; }
                case 20_500 -> { assert pose.folding() && pose.value(WING_LEFT) == .5f; }
                case 22_000 -> { assert pose.value(WING_LEFT) == 0; }
                case 24_750 -> { assert pose.value(TAIL_YAW) < -16; }
            }
            previous = pose;
            live.tick(25);
        }
    }

    // 展开、收回途中各打断一次，再连续切换。双翼只能在收拢或全展时换路径。
    // Interrupt both paths and switch again mid-transition. A path change requires a closed or open wing.
    private static void interrupt() {
        for (int time : new int[]{1750, 5500}) {
            var live = new LivePresets();
            live.tick(15_000 + time);
            live.select(GREET);
            assert live.current() == GREET && live.progress() == time / 8000f;
            var pose = live.pose();
            for (Mode next : new Mode[]{SWAY, QUIET, GREET, AUTO}) {
                live.select(next);
                same(pose, live.pose());
                live.tick(225);
                pose = live.pose();
                assert pose.folding() == (time == 5500);
                assert pose.value(WING_LEFT) > 0 && pose.value(WING_LEFT) < 1;
            }
            live.tick(3000);
            assert live.current() == QUIET && !live.pose().folding();
            live.reset();
            assert live.mode() == AUTO && live.current() == QUIET && live.progress() == 0;
            same(new LivePresets().pose(), live.pose());
        }
    }

    private static void clock() {
        for (var mode : Mode.values()) {
            var direct = new LivePresets();
            var stepped = new LivePresets();
            for (var live : new LivePresets[]{direct, stepped}) {
                live.select(GREET);
                live.tick(4900);
                live.select(mode);
            }
            direct.tick(128_901);
            stepped.tick(-1);
            stepped.tick(0);
            for (int i = 0; i < 128_901; i += 17) stepped.tick(Math.min(17, 128_901 - i));
            assert direct.mode() == mode && (mode == AUTO || direct.current() == mode);
            assert stepped.current() == direct.current() && stepped.progress() == direct.progress();
            same(direct.pose(), stepped.pose());
            direct.tick(Long.MAX_VALUE);
            stepped.tick(Long.MAX_VALUE - 1000);
            stepped.tick(1000);
            same(direct.pose(), stepped.pose());
        }
    }

    private static void same(Pose expected, Pose actual) {
        assert expected.folding() == actual.folding() && expected.channels().equals(actual.channels());
    }
}
