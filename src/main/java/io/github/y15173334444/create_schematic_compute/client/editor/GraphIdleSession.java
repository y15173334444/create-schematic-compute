package io.github.y15173334444.create_schematic_compute.client.editor;

import java.util.HashSet;
import java.util.Set;

/** 图编辑器本地待机时钟；不持有图或视角 / Local editor idle clock; owns neither graph nor camera. */
final class GraphIdleSession {
    private static final long DELAY_NS = 120_000_000_000L;
    /** 唤醒淡出：先压黑（罩下仍是演示）再揭黑（罩下已是编辑器）。 / Wake fade: dip to
     *  black (showcase beneath) then reveal (editor beneath). */
    private static final long DIP_NS = 250_000_000L, REVEAL_NS = 300_000_000L;
    private long lastActivity;
    private long startedAt;
    private boolean showing;
    private boolean fading;
    private long wokeAt;
    private final Set<Integer> consumedKeys = new HashSet<>();
    private final Set<Integer> heldButtons = new HashSet<>();
    private final Set<Integer> consumedButtons = new HashSet<>();
    private boolean swallowCharacter;

    GraphIdleSession(long now) {
        lastActivity = now;
    }

    /** 编辑画面返回 -1，否则返回动画秒数 / -1 for the editor, otherwise animation seconds. */
    double frame(long now, boolean eligible) {
        if (!eligible || !heldButtons.isEmpty() || (!showing && !consumedKeys.isEmpty())) {
            activity(now);
            return -1;
        }
        if (!showing && now - lastActivity >= DELAY_NS) {
            startedAt = now;
            showing = true;
        }
        return showing ? (now - startedAt) / 1e9 : -1;
    }

    /** 返回是否应吞掉唤醒输入 / Whether to consume the input that woke the editor. */
    boolean activity(long now) {
        lastActivity = now;
        boolean woke = showing;
        showing = false;
        // 唤醒进入黑罩淡出（纯视觉层，不改输入语义；淡出跑完为止，输入期间照常直通编辑器）。
        // Waking starts the dip-to-black fade (a purely visual layer; it runs to completion
        // while inputs pass straight through to the editor as usual).
        if (woke) {
            fading = true;
            wokeAt = now;
        }
        return woke;
    }

    /** 唤醒淡出的当前状态：null=无；否则黑罩 alpha（0..1）与罩下内容——
     *  phase A 演示仍在走（showcaseSeconds 继续计时），phase B 编辑器已接管。
     *  The wake fade's state: null when none; otherwise the overlay alpha (0..1) and what
     *  sits beneath it — phase A still plays the showcase (showcaseSeconds keeps counting),
     *  phase B hands over to the editor. */
    record WakeFade(double alpha, boolean overShowcase, double showcaseSeconds) {}

    WakeFade wakeFade(long now) {
        var fade = fadeAt(wakeNanos(now), (now - startedAt) / 1e9);
        if (fade == null) fading = false;
        return fade;
    }

    // 旁观采样只读时钟，不能再次执行 frame() 触发待机或改写活动时间。
    // Sampling must not run frame() again, trigger idle or update the last input time.
    long wakeNanos(long now) { return fadeActive(now) ? now - wokeAt : -1; }

    long showcaseNanos(long now) {
        boolean visible = showing || (fadeActive(now) && now - wokeAt < DIP_NS);
        return visible ? now - startedAt : -1;
    }

    /** 操作者与旁观画笔使用同一条唤醒曲线。 / Both painters use the same wake curve. */
    static WakeFade fadeAt(long elapsedNs, double seconds) {
        if (elapsedNs < 0 || elapsedNs >= DIP_NS + REVEAL_NS) return null;
        if (elapsedNs < DIP_NS) return new WakeFade((double) elapsedNs / DIP_NS, true, seconds);
        return new WakeFade(1 - (double) (elapsedNs - DIP_NS) / REVEAL_NS, false, -1);
    }

    /** 淡出是否仍在进行（按时刻判断，不依赖渲染帧来清过期——否则两帧之间的 toggle
     *  会读到陈旧状态）。 / Whether the fade is still running, judged from the clock (not
     *  from render-frame expiry — a toggle between frames would otherwise read stale state). */
    private boolean fadeActive(long now) {
        return fading && now - wokeAt < DIP_NS + REVEAL_NS;
    }

    boolean keyPressed(int key, long now) {
        return keyPressed(key, now, false);
    }

    boolean keyPressed(int key, long now, boolean toggle) {
        if (!consumedKeys.contains(key)) {
            if (toggle && heldButtons.isEmpty()) {
                toggle(now);
                consumedKeys.add(key);
            } else if (activity(now) || toggle) {
                consumedKeys.add(key);
            }
        }
        // GLFW 的字符回调紧随按键回调，重复键也如此。 / GLFW delivers chars after key callbacks, including repeats.
        return swallowCharacter = consumedKeys.contains(key);
    }

    boolean keyReleased(int key, long now) {
        if (!consumedKeys.remove(key)) return activity(now);
        if (!showing) lastActivity = now;
        swallowCharacter = false;
        return true;
    }

    boolean charTyped(long now) {
        return swallowCharacter || activity(now);
    }

    private void toggle(long now) {
        if (!activity(now)) {
            // 淡出期间再按切换键不得重进演示（否则黑罩与演示画面互相缠绕）。
            // Re-toggling during the fade must not re-enter the showcase (the overlay and
            // the showcase would otherwise wind around each other).
            if (!fadeActive(now)) {
                startedAt = now;
                showing = true;
            }
        }
    }

    boolean mousePressed(int button, long now) {
        return mousePressed(button, now, false);
    }

    boolean mousePressed(int button, long now, boolean toggle) {
        if (toggle) {
            if (heldButtons.isEmpty()) toggle(now);
            else activity(now);
            consumedButtons.add(button);
            return true;
        }
        heldButtons.add(button);
        if (activity(now)) consumedButtons.add(button);
        return consumedButtons.contains(button);
    }

    boolean mouseReleased(int button, long now) {
        heldButtons.remove(button);
        if (!consumedButtons.remove(button)) return activity(now);
        if (!showing) lastActivity = now;
        return true;
    }

    boolean mouseDragged(int button, long now) {
        return consumedButtons.contains(button) || activity(now);
    }

    boolean mouseMoved(long now) {
        return activity(now) || !consumedButtons.isEmpty();
    }

    void reset(long now) {
        activity(now);
        consumedKeys.clear();
        heldButtons.clear();
        consumedButtons.clear();
        swallowCharacter = false;
        fading = false;
    }
}
