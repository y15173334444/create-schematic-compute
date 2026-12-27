package io.github.y15173334444.create_schematic_compute.client.editor;

import net.minecraft.client.gui.GuiGraphics;

/** 按对白切换骨骼动作，切换期间只保留最新意图。 / Finish each authored transition before taking the latest cue. */
final class TutorialPortrait {
    private final TutorialDragonModel.Blend blend = new TutorialDragonModel.Blend();
    private String pose = "listen";
    private String next;
    private long age;
    private int duration;

    String clip() {
        if (next != null) return "transition." + pose + "_to_" + next;
        return pose.equals("listen") && age >= 5000 ? "idle.daily" : "dialogue." + pose;
    }

    void tick(String target, long elapsedMs) {
        age += elapsedMs;
        if (next != null && age >= duration) {
            age -= duration;
            pose = next;
            next = null;
        }
        if (next == null && !target.equals(pose)) {
            next = target;
            duration = switch (clip()) {
                case "transition.listen_to_explain" -> 750;
                case "transition.explain_to_listen" -> 833;
                case "transition.curious_to_listen", "transition.explain_to_curious" -> 1000;
                default -> 917;
            };
            age = 0;
        }
    }

    // 只有采样器按片段长度循环，姿态混合使用进入该片段后的连续时间。
    // Only the sampler wraps loops. Blending uses continuous time since clip entry.
    double seconds() {
        return (next == null && pose.equals("listen") && age >= 5000 ? age - 5000 : age) / 1000.0;
    }

    void draw(GuiGraphics g, TutorialUi.Box box, TutorialSpeech speech) {
        TutorialDragon.render(g, box.x(), box.y(), box.w(), box.h(), clip(), seconds(), true, blend, speech);
    }
}
