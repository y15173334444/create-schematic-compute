package io.github.y15173334444.create_schematic_compute.client.editor;

import java.util.HashSet;
import java.util.Set;

/** 图编辑器本地待机时钟；不持有图或视角 / Local editor idle clock; owns neither graph nor camera. */
final class GraphIdleSession {
    private static final long DELAY_NS = 120_000_000_000L;
    private long lastActivity;
    private long startedAt;
    private boolean showing;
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
        return woke;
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
            startedAt = now;
            showing = true;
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
    }
}
