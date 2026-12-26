package io.github.y15173334444.create_schematic_compute.client;

/**
 * AR 面板的实时刷新节拍。保留上一帧晚到的余量，60 帧的窗口能交替等两帧和三帧。
 * Real-time AR update cadence. Keep fractional progress so a 60 Hz window can alternate
 * two and three frames between updates at 24 Hz.
 */
public final class ArPanelCadence {
    private static final long SECOND = 1_000_000_000L;
    private long previousNs;
    private long phase;
    private int rate;

    /** 首帧或切换频率立即刷新，卡顿后只取最新状态。
     *  Refresh immediately on first use or a rate change. Never replay missed samples. */
    public boolean due(long nowNs, int hz) {
        if (hz <= 0) throw new IllegalArgumentException("Expected a positive refresh rate");
        long elapsed = nowNs - previousNs;
        previousNs = nowNs;
        if (rate != hz || elapsed < 0 || elapsed >= SECOND || elapsed * hz >= 2 * SECOND) {
            rate = hz;
            // 容纳时间戳向下取整的一纳秒误差。 / Allow for nanosecond truncation in frame timestamps.
            phase = hz - 1;
            return true;
        }
        phase += elapsed * hz;
        if (phase < SECOND) return false;
        phase = Math.min(phase - SECOND, SECOND - 1);
        return true;
    }

    /** 下次调用立即刷新。 / Force a refresh on the next call. */
    public void reset() {
        rate = 0;
    }
}
