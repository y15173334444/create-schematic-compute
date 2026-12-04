package io.github.y15173334444.create_schematic_compute.client.editor;

/**
 * 设置面板的动效时钟：170ms ease-out cubic，与侧栏浮窗同一条曲线（{@code GraphSidebar.slideProgress}
 * 是私有方法，两份合并留作后续）。纯函数，时间由调用方传入，headless 可测。
 * The settings panel's motion clock: 170 ms ease-out cubic — the same curve as the sidebar flyouts
 * ({@code GraphSidebar.slideProgress} is private; merging the two is a follow-up). Pure functions,
 * the caller supplies the clock, headless-testable.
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

    /** 是否仍在过渡中（startMs < 0 表示没有进行中的过渡）。 / Whether a transition is still
     *  running (startMs < 0 = no transition). */
    static boolean running(long startMs, long nowMs) {
        return startMs >= 0 && nowMs - startMs < DURATION_MS;
    }

    static float lerp(float from, float to, float t) { return from + (to - from) * t; }

    static int lerp(int from, int to, float t) { return Math.round(from + (to - from) * t); }
}
