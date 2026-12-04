package io.github.y15173334444.create_schematic_compute.client.editor;

/**
 * 公式预算滑杆的纯几何：值 ↔ 滑块在轨道上的位置。范围 0.5–20 ms、步长 0.5（40 档），位置线性映射，
 * 松手一侧取最近的档。渲染与命中共用这一份换算。
 * Pure geometry of the formula-budget slider: value ↔ knob position on the track. The range is
 * 0.5–20 ms in 0.5 ms steps (40 stops), the position maps linearly, and the value side snaps to
 * the nearest stop. Rendering and hit-testing share this one mapping.
 */
final class EditorSettingsSlider {

    static final double MIN = 0.5, MAX = 20.0, STEP = 0.5;
    /** 档数（含两端）。 / Number of stops, both ends included. */
    static final int STEPS = (int) Math.round((MAX - MIN) / STEP) + 1;

    private EditorSettingsSlider() {}

    /** 值 → 滑块中心离轨道左端的像素（先钳到范围内）。 / Value → the knob centre's distance from the
     *  track's left end, in pixels (the value is clamped to the range first). */
    static int valueToPos(double value, int trackW) {
        if (trackW <= 0) return 0;
        double inRange = Math.max(MIN, Math.min(MAX, value));
        return (int) Math.round((inRange - MIN) / (MAX - MIN) * trackW);
    }

    /** 位置 → 离得最近的档（范围外钳到两端）。 / Position → the nearest stop (outside the track clamps to its ends). */
    static double posToValue(double pos, int trackW) {
        if (trackW <= 0) return MIN;
        double share = Math.max(0, Math.min(1, pos / trackW));
        return Math.round((MIN + share * (MAX - MIN)) / STEP) * STEP;
    }

    /** 钳到范围内并对齐步长。 / Clamped to the range and snapped to the step. */
    static double snap(double value) {
        return Math.round(Math.max(MIN, Math.min(MAX, value)) / STEP) * STEP;
    }
}
