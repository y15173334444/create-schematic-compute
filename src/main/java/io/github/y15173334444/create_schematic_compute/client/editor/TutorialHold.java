package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;

/** 按住期间必须始终命中同一目标。 / A hold is bound to one node or one library tile. */
final class TutorialHold {
    static final long DURATION_NS = 650_000_000L;
    record Target(boolean library, int nodeId, NodeTutorial course) {}

    private Target hovered, pending;
    private long since;
    private boolean down;

    void hover(Target next) {
        hovered = next;
        if (pending != null && !pending.equals(next)) pending = null;
    }

    boolean press(long now) {
        if (down || hovered == null) return down;
        pending = hovered;
        down = true;
        since = now;
        return true;
    }

    boolean held() { return down; }

    double progress(long now) {
        return pending == null ? 0 : Math.clamp((now - since) / (double) DURATION_NS, 0, 1);
    }

    boolean consume(long now) {
        if (progress(now) < 1) return false;
        pending = null;
        return true;
    }

    boolean release() {
        boolean result = down;
        down = false;
        pending = null;
        return result;
    }
}
