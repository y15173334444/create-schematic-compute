package io.github.y15173334444.create_schematic_compute.client.editor;

/**
 * 设置面板与侧栏浮窗共用的 170ms 三次缓出曲线。调用方传入时间，便于无界面测试。
 * The settings panel and sidebar flyouts share a 170 ms cubic ease-out curve.
 * Callers supply the clock for headless tests.
 */
final class EditorSettingsMotion {

    /** 一段过渡的时长 / duration of one transition. */
    static final long DURATION_MS = 170;

    private EditorSettingsMotion() {}

    /** 过渡进度 0..1：未开始 = 0，已结束 = 1，中间按 ease-out cubic。 / Transition progress 0..1 —
     *  0 before the start, 1 once over, ease-out cubic in between. */
    static float progress(long startMs, long nowMs) {
        long dt = nowMs - startMs;
        if (dt <= 0) return 0f;
        if (dt >= DURATION_MS) return 1f;
        float t = dt / (float) DURATION_MS;
        return 1f - (1f - t) * (1f - t) * (1f - t);
    }

    /** 浮窗距就位还差的像素数；系统时钟回拨时直接就位。
     *  Remaining travel in pixels for a sidebar flyout. Settle immediately if the clock rolls back. */
    static int flyoutOffset(long openedAt, long nowMs, int distance) {
        if (nowMs < openedAt) return 0;
        return Math.round((1f - progress(openedAt, nowMs)) * distance);
    }

    /** 是否仍在过渡中（startMs < 0 表示没有进行中的过渡）。 / Whether a transition is still
     *  running (startMs < 0 = no transition). */
    static boolean running(long startMs, long nowMs) {
        return startMs >= 0 && nowMs - startMs < DURATION_MS;
    }

    static float lerp(float from, float to, float t) { return from + (to - from) * t; }

    static int lerp(int from, int to, float t) { return Math.round(from + (to - from) * t); }
}
