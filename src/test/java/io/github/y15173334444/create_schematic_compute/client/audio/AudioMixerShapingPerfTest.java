package io.github.y15173334444.create_schematic_compute.client.audio;

import io.github.y15173334444.create_schematic_compute.graph.AudioCurve;
import org.junit.jupiter.api.DisplayName;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 整形混音性能基准（性能回归钉）：800 声部（实测 STALL 高峰规模）、3528 帧/块（
 * {@code CscAudioStream.BUFFER_FRAMES} = 80 ms 量子）下，无整形 vs 带 LUT 整形的
 * 每块渲染耗时。补泵架构要求混音器跟得上实时（80 ms 音频的渲染必须远小于 80 ms），
 * 且整形增量要小——实机症状是「后处理播放 FPS 118→70」，成本必须在混音内环里收掉。
 * <p>Shaped-mixing perf pin (regression): render cost per 80 ms block at 800 voices
 * (the observed STALL peak) without and with a waveshaper LUT. The queue-pump
 * architecture assumes the mixer keeps up with real time, and the shaping increment must
 * stay marginal — the in-game symptom (118 → 70 FPS while playing shaped) means the cost
 * has to come out of the mix inner loop.</p>
 * <p>计时余量按共享 CI runner 校准：窗口级抢占是「某侧整窗变慢」，交错采样 + 三轮
 * 中位把它当离群轮丢掉，断言牙口仍咬住 3× 回归信号（2026-11-14 实证：1.25× 断言在
 * 劣化 runner 窗口连挂两次、失败组合漂移，重跑全绿）。
 * <p>Timing headroom is calibrated for shared CI runners: window-scale steal
 * slows one side's whole measurement window, so rounds are interleaved and the
 * median of three rounds drops a stolen window as an outlier — while the
 * assertions keep biting the 3x regression signal (2026-11-14: the 1.25x pin
 * failed twice on a degraded runner window with a drifting failure set, green
 * on rerun).</p>
 */
class AudioMixerShapingPerfTest {

    private static final int VOICES = 800;
    private static final int BLOCK = CscAudioStream.BUFFER_FRAMES;   // 3528 = 80 ms
    private static final int WARMUP = 3, MEASURE = 10, ROUNDS = 3;
    /**
     * 满载样本长度 = 一轮 WARMUP+MEASURE 块 + 2：{@code render} 插值要读 idx+1，
     * {@code idx >= len-1} 即断音、块末 {@code pos >= len-1} 即移除。
     * <p>Full-load sample length = one round of WARMUP+MEASURE blocks + 2: {@code render}
     * interpolates against idx+1, goes silent at {@code idx >= len-1}, and removes the voice
     * at block end once {@code pos >= len-1}.</p>
     */
    private static final int FULL_LOAD_FRAMES = (WARMUP + MEASURE) * BLOCK + 2;

    /** 正弦样本，幅度 0.5；长度由调用方定（1 s 或满载）。 / Sine sample at amplitude 0.5; the caller picks the length (1 s or full-load). */
    private static float[] sample(int frames) {
        float[] s = new float[frames];
        for (int i = 0; i < s.length; i++)
            s[i] = 0.5f * (float) Math.sin(2 * Math.PI * 220 * i / AudioMixer.SAMPLE_RATE);
        return s;
    }

    private static AudioMixer build(float[] lut, int frames) {
        AudioMixer m = new AudioMixer();
        float[] s = sample(frames);
        for (int i = 0; i < VOICES; i++)
            m.scheduleAtFrame(0, s, AudioMixer.SAMPLE_RATE, 1.0, 0.3f, 0.3f, i, false, lut);
        return m;
    }

    /**
     * 渲染 MEASURE 块，返回每块平均毫秒（单轮）；停表后断言声部全程满载。
     * <p>Renders MEASURE blocks and returns the per-block mean in ms (one round);
     * asserts the voices stayed at full load after the clock has stopped.</p>
     */
    private static double msPerBlockOnce(AudioMixer m) {
        float[] out = new float[BLOCK * 2];
        for (int i = 0; i < WARMUP; i++) m.render(out, BLOCK);
        long t0 = System.nanoTime();
        for (int i = 0; i < MEASURE; i++) m.render(out, BLOCK);
        long ns = System.nanoTime() - t0;
        // 满载守卫：计时窗内声部耗尽 = 测的是静音成本。断言在停表之后，不进计时。
        // Full-load guard: voices exhausted inside the timed window would time silence.
        // Asserted after the clock stops — kept out of the timing.
        assertEquals(VOICES, m.activeVoices());
        return ns / 1e6 / MEASURE;
    }

    /** 轮中位（拷贝后排序——不污染原数组，打印保持轮次原序）。 / Round median (sorts a copy — the printed rounds keep their true order). */
    private static double medianOf(double[] v) {
        double[] c = v.clone();
        Arrays.sort(c);
        return c[c.length / 2];
    }

    @Test
    @DisplayName("整形内环成本受控：渲染与无整形同价 / shaped rendering costs plain-level time")
    void shapedRenderStaysCheap() {
        float[] lut = AudioCurve.buildLut(new float[]{0f, 0.5f, 1f}, new float[]{0f, 0.6f, 1.2f});
        double[] plainRounds = new double[ROUNDS], shapedRounds = new double[ROUNDS];
        for (int r = 0; r < ROUNDS; r++) {
            // 每轮重建：满载样本只够一轮（WARMUP+MEASURE 块），复用混音器的下一轮从首块起
            // 就是静音，中位会挑中它 = 钉子变空气。（旧版 1 s 样本短于一轮：13 块 ≈ 1.04 s，
            // 每轮末块断音 1765 帧、声部归零。）
            // Rebuild per round: the full-load sample covers exactly one round (WARMUP+MEASURE
            // blocks), so the next round on a reused mixer times silence from its first block —
            // and the median would pick exactly that (the pin turns to air). (The old 1 s sample
            // was shorter than a round: 13 blocks ≈ 1.04 s, so each round's last block went
            // silent for 1765 frames and the voices dropped to zero.)
            AudioMixer plainMixer = build(null, FULL_LOAD_FRAMES);
            AudioMixer shapedMixer = build(lut, FULL_LOAD_FRAMES);
            plainRounds[r] = msPerBlockOnce(plainMixer);   // 交错 = plain/shaped 同窗采样 / interleaved = same-window sampling
            shapedRounds[r] = msPerBlockOnce(shapedMixer);
        }
        double plain = medianOf(plainRounds), shaped = medianOf(shapedRounds);
        System.out.printf("[perf] voices=%d block=%d frames | plain=%.2f ms/block %s, shaped=%.2f ms/block %s (%.2fx)%n",
            VOICES, BLOCK, plain, Arrays.toString(plainRounds), shaped, Arrays.toString(shapedRounds),
            shaped / Math.max(plain, 1e-9));

        // 整形在起音时烘进样本（shapedSample），渲染内环永远是纯插值——带整形与无整形
        // 应当同价。回归信号 = 3×（56 ms/块 = 实机 FPS 118→70 的根因），牙口必须咬得住它；
        // 余量按共享 runner 的窗口级抢占放宽：绝对帽在慢机上由 plain 自校准（35% 实时锚
        // 只约束快机），比值钉 1.75×+2ms 仍远离 3× 回归线。
        // Shaping bakes into the sample at voice start (shapedSample), so the render inner
        // loop is always plain interp — shaped and plain must cost the same. The regression
        // signal is 3x (56 ms/block, the 118→70 FPS root cause) and the teeth must keep
        // biting it; headroom is widened for window-scale runner steal: the absolute cap
        // self-calibrates to the host via plain (the 35%-of-real-time anchor only binds on
        // fast hosts), and the ratio pin at 1.75x + 2 ms stays far from the 3x line.
        assertTrue(shaped <= Math.max(80.0 * 0.35, plain * 2.0),
            () -> String.format("shaped render must stay under 35%% of real time (or 2x plain on a slow host), took %.1f ms per 80 ms block", shaped));
        assertTrue(shaped <= plain * 1.75 + 2.0,
            () -> String.format("shaping must cost plain-level time (%.2f ms vs %.2f ms)", shaped, plain));
    }

    @Test
    @DisplayName("整形缓存命中：调度不做逐音符重烘 / the shape cache keeps scheduling off per-note rebakes")
    void scheduleCacheHits() {
        float[] lut = AudioCurve.buildLut(new float[]{0f, 0.5f, 1f}, new float[]{0f, 0.6f, 1.2f});
        long t0 = System.nanoTime();
        // 1 s 样本（音符盒采样的现实长度），800 声部共享同一 (样本, LUT) → 一次烘焙。
        // 1 s sample (a realistic note-block length); 800 voices share one (sample, LUT) pair,
        // so a single bake must serve them all.
        build(lut, AudioMixer.SAMPLE_RATE);
        double ms = (System.nanoTime() - t0) / 1e6;
        System.out.printf("[perf] schedule %d shaped voices = %.2f ms%n", VOICES, ms);
        // 60 ms = 慢机 2× 余量；逐音符重烘信号（~100+ ms 且随主机同比例缩放）仍在牙下。
        // 60 ms = 2x headroom for slow hosts; the per-note-rebake signal (~100+ ms,
        // scaling with the host) stays under the teeth.
        assertTrue(ms < 60.0,
            () -> String.format("shared (sample, LUT) must bake once; scheduling took %.1f ms (per-note rebake would be ~100+ ms)", ms));
    }
}
