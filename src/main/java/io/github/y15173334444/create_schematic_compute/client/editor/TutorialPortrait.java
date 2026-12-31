package io.github.y15173334444.create_schematic_compute.client.editor;

import net.minecraft.client.gui.GuiGraphics;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialMotion.*;

/** 近景只跟随当前操作。换段从屏幕上最后一次采样的骨骼姿态开始。
 *  Follow the latest action, blending from the last pose actually drawn. */
final class TutorialPortrait {
    private static final int PAUSE_MS = 500, LISTEN_MS = 5000, RETRY_INTERVAL_MS = 1600;
    private final TutorialDragonModel.Blend blend = new TutorialDragonModel.Blend();
    private TutorialMotion motion = LISTEN;
    private String clip = LISTEN.clip;
    private long age, quietMs, retryCooldown;
    private int lastCue, transitionMs;

    String clip() { return clip; }
    double seconds() { return age / 1000.0; }
    StarryNightControls controls() { return blend.controls; }

    // 角色动作与口型各自计时。说完后才开始等，拖线期间永远不会进入待机。
    // Silence starts after the beak closes. A held wire keeps the portrait attentive indefinitely.
    void tick(TutorialMotion request, int cue, boolean finished, boolean dragging, long delta) {
        blend.controls.tick(delta);
        boolean changed = cue != lastCue;
        lastCue = cue;
        retryCooldown = Math.max(0, retryCooldown - delta);
        age += delta;
        if (transitionMs > 0 && age >= transitionMs) {
            age -= transitionMs;
            transitionMs = 0;
            clip = motion.clip;
        }
        if (dragging || !finished || changed || motion == FOLLOW) quietMs = 0;
        else quietMs += delta;

        if (dragging) {
            play(FOLLOW);
        } else if (changed) {
            if (request == RETRY) {
                // 连试只改变注视点。停一下之后，下一次错误才重新抬眉。
                // Repeated tries update the target. Raise the brows again only after a gap.
                if (retryCooldown == 0) play(RETRY);
                else if (motion != RETRY || age >= durationMs(clip)) play(LISTEN);
                retryCooldown = RETRY_INTERVAL_MS;
            } else {
                play(request);
            }
        } else if (motion == FOLLOW || motion == CORRECT || motion == RETRY) {
            if (motion == FOLLOW || age >= durationMs(clip)) play(LISTEN);
        } else if (quietMs >= PAUSE_MS + LISTEN_MS) {
            play(IDLE);
        } else if (quietMs >= PAUSE_MS) {
            play(LISTEN);
        }
    }

    private void play(TutorialMotion target) {
        if (target == motion) return;
        // 练习和待机都从倾听姿势出发。打断转场时直接混向新目标，避免先摆到已过时的姿势。
        // Practice and idle share the listening pose. Interruptions blend straight to the new destination.
        TutorialMotion source = motion.dialogue() ? motion : LISTEN;
        boolean transition = transitionMs == 0 && target != source && target.dialogue();
        motion = target;
        age = 0;
        if (transition) {
            clip = source.transitionTo(target);
            transitionMs = durationMs(clip);
        } else {
            clip = target.clip;
            transitionMs = 0;
        }
    }

    // 在模型异步加载期间也能计时。测试会对照导出的 24 fps 帧数。
    // Keep timing available during async loading. Tests check it against the exported frame counts.
    static int durationMs(String clip) {
        int frames = switch (clip) {
            case "transition.listen_to_explain" -> 18;
            case "transition.explain_to_listen" -> 20;
            case "transition.listen_to_curious", "transition.curious_to_explain" -> 22;
            case "transition.curious_to_listen", "transition.explain_to_curious", "reaction.retry" -> 24;
            case "reaction.correct" -> 30;
            default -> throw new IllegalArgumentException(clip);
        };
        return Math.round(frames * 1000f / 24);
    }

    void follow(TutorialCanvas canvas, TutorialLesson lesson, TutorialUi.Box area, int mx, int my, long delta) {
        var point = canvas.attention(lesson, mx, my, motion == RETRY || quietMs < PAUSE_MS);
        blend.gaze.tick(point, area, age == 0 ? 0 : delta);
    }

    void draw(GuiGraphics g, TutorialUi.Box box, TutorialSpeech speech) {
        TutorialDragon.render(g, box.x(), box.y(), box.w(), box.h(), clip, seconds(), true, blend, speech);
    }
}
