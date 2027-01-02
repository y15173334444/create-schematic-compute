package io.github.y15173334444.create_schematic_compute.client.audio;

import io.github.y15173334444.create_schematic_compute.graph.AudioCurve;

import java.util.ArrayList;
import java.util.Arrays;

/**
 * CSC 音频引擎混音核心：把音符事件调度成声音（样本重采样 + 声像/增益烘焙），渲染立体声 PCM。
 * **纯逻辑，无 Minecraft 依赖**（可单测，{@code AudioMixerTest}）。
 * <p>CSC audio-engine mixing core: schedules note events into voices (sample resampling with
 * baked panning/gain) and renders stereo PCM. Pure logic, no Minecraft dependencies
 * (unit-testable, see {@code AudioMixerTest}).</p>
 *
 * <p><b>为什么自管混音</b>（eval §三 B 路线「自管混音层」）：原版播放是「一音符一声部」，
 * 打满 OpenAL 声部池（247）后**静默丢音**——高密度曲目普遍复现（plan 风险 1 / F6）。本混音器把
 * 任意多音符合成进**一条 PCM 流**（一个声部输出），并发上限只受本类 {@code MAX_VOICES} 约束，
 * 与原版声部池无关。
 * <b>Why self-mixing</b> (eval §三 route B, the mixing tier): vanilla playback is
 * one-voice-per-note and silently drops notes once the 247-channel pool saturates (plan risk 1
 * / F6, reproduced on dense songs). This mixer folds any number of notes into <b>one PCM
 * stream</b> (a single output voice), bounded only by {@code MAX_VOICES}.</p>
 *
 * <p><b>时序口径</b>：调度以「渲染游标 + 延迟帧」定位；输出通路（{@code CscAudioStream}）以
 * 50 ms 小缓冲回填，预填队列 ≈ 200 ms——相对时序（同 tick 子 tick 偏移）精确保持，绝对延迟
 * ≈ 预填队列长（文档口径 ±1 游戏刻 + 子 tick 尽力）。
 * <b>Timing</b>: notes are placed at "render cursor + delay frames"; the output path refills
 * 50 ms chunks (≈200 ms pre-queue). Relative timing (sub-tick offsets within a tick) is exact;
 * absolute latency ≈ the pre-queue length (documented as ±1 game tick + best-effort sub-tick).</p>
 */
public final class AudioMixer {

    /** 输出采样率（立体声 16-bit LE 由 {@code CscAudioStream} 落字节）。 */
    public static final int SAMPLE_RATE = 44100;
    /** 并发声部上限（远高于原版 247 声部池；超出时优先剥夺最轻声部）。 */
    public static final int MAX_VOICES = 1024;
    /** 默认衰减半径（格）：无 radius 覆盖时的线性衰减距离（plan D13 口径 48）。 */
    public static final double DEFAULT_RADIUS = 48.0;
    /** 限幅阈值（峰值上限，留 5% 余量）。 */
    public static final float LIMIT = 0.95f;
    /** 密度增益分级参考声部数：活跃声部 ≤ 此值不缩放（独奏/小编制保持原响度），
     *  超出后每声部按 √(REF/N) 缩放——N 个非相干声部叠加和值 ~√N 增长，收拢后限幅器
     *  只做安全网（此前密集段被压 −7~−11 dB，听感「挤/压扁」）。
     *  Density gain-staging reference: no scaling at or below this voice count (solos keep
     *  full level); beyond it each voice scales by √(REF/N) — N incoherent voices sum to ~√N,
     *  so scaling keeps the mix near unity and the limiter stays a safety net (dense sections
     *  were being crushed −7~−11 dB, the "squashed" listening complaint). */
    public static final int DENSITY_REF = 24;

    private static final class Voice {
        float[] sample;         // 单声道样本（-1..1）；带整形时 = 起音预烘的整形副本
        double pos;             // 样本内浮点游标
        double step;            // 每输出帧前进量（变调）
        float gainL, gainR;
        long startFrame;        // 起音的全局输出帧
        long onsetTick;         // 按服务端时间计算的起音刻 / onset on the server timeline
        long tag;               // 来源标签（世界播放 = 音响坐标 asLong）/ source tag (world = speaker pos.asLong)
        boolean listener;       // 试听声部（编辑器，无坐标）/ audition voice (editor, position-less)
    }

    /** 起音整形缓存的键：源样本按引用（乐器样本池共享），LUT 按内容（每批新烘的 LUT 数组
     *  内容相同即命中）。 / cache key: source sample by identity (the instrument pool shares
     *  arrays), LUT by content (freshly baked per batch but content-stable). */
    private static final class ShapeKey {
        final float[] sample, lut;
        final int hash;
        ShapeKey(float[] sample, float[] lut) {
            this.sample = sample;
            this.lut = lut;
            this.hash = System.identityHashCode(sample) * 31 + Arrays.hashCode(lut);
        }
        @Override public int hashCode() { return hash; }
        @Override public boolean equals(Object o) {
            return o instanceof ShapeKey k && k.sample == sample && Arrays.equals(k.lut, lut);
        }
    }

    /** 起音整形缓存：(源样本, LUT) → 整形样本副本。每对只整形一次（乐器×曲线组合数有限），
     *  上限 32 项逐出最久未用——每项 = 一个样本长的 float 副本。
     *  Voice-start shaping cache: one bake per (sample, LUT) pair; 32 entries LRU, each a
     *  sample-length float copy. */
    private final java.util.LinkedHashMap<ShapeKey, float[]> shapedCache =
        new java.util.LinkedHashMap<>(32, 0.75f, true) {
            @Override protected boolean removeEldestEntry(java.util.Map.Entry<ShapeKey, float[]> e) {
                return size() > 32;
            }
        };

    /** 取（或烘）整形样本：保号整形在**起音时**固化进源样本副本——整形先于重采样插值，
     *  同乐器+曲线在全键盘音色统一（作者口径 2026-10-05，换取渲染内环零附加成本）。
     *  数学同 {@link AudioCurve#evalLut}。 / fetch or bake the shaped sample: the
     *  sign-preserving shape is baked into a source copy at voice start — shaping precedes
     *  resampling interpolation (uniform timbre across the keyboard for one instrument+curve;
     *  author call 2026-10-05, buying a render inner loop with zero shaping overhead). */
    private float[] shapedSample(float[] sample, float[] lut) {
        ShapeKey key = new ShapeKey(sample, lut);
        float[] hit = shapedCache.get(key);
        if (hit != null) return hit;
        float[] copy = new float[sample.length];
        for (int i = 0; i < sample.length; i++) {
            float s = sample[i];
            float mag = Math.abs(s);
            if (mag > 1f) mag = 1f;
            copy[i] = Math.copySign(AudioCurve.evalLut(lut, mag), s);
        }
        shapedCache.put(key, copy);
        return copy;
    }

    private final ArrayList<Voice> voices = new ArrayList<>();
    private long renderedFrames = 0;
    /** 限幅器增益状态（块级 attack/release，见 render）。 */
    private float limitGain = 1f;

    // ══════════════ 调度 / scheduling ══════════════

    /**
     * 调度一条音符：延迟 delayFrames 后以 pitchRatio 变调播放样本，增益按左右声像烘焙。
     * Schedule one note: play {@code sample} after {@code delayFrames} frames at
     * {@code pitchRatio} speed, with baked stereo gains.
     *
     * @param sample     单声道浮点样本（-1..1） / mono float samples
     * @param srcRate    样本原始采样率 / the sample's native rate
     * @param pitchRatio 频率倍率（1 = 原速） / frequency multiplier
     */
    public synchronized void schedule(long delayFrames, float[] sample, int srcRate,
                                      double pitchRatio, float gainL, float gainR) {
        schedule(delayFrames, sample, srcRate, pitchRatio, gainL, gainR, 0L, false, null);
    }

    /** 带来源标签的调度变体：标签供 {@link #cancelFuture} 按来源清除未播声部。 */
    public synchronized void schedule(long delayFrames, float[] sample, int srcRate,
                                      double pitchRatio, float gainL, float gainR,
                                      long sourceTag, boolean listener) {
        schedule(delayFrames, sample, srcRate, pitchRatio, gainL, gainR, sourceTag, listener, null);
    }

    /** 带波形整形 LUT 的调度变体。 / scheduling variant carrying a waveshaper LUT. */
    public synchronized void schedule(long delayFrames, float[] sample, int srcRate,
                                      double pitchRatio, float gainL, float gainR,
                                      long sourceTag, boolean listener, float[] waveLut) {
        scheduleAtFrame(renderedFrames + Math.max(0, delayFrames), sample, srcRate,
            pitchRatio, gainL, gainR, sourceTag, listener, waveLut);
    }

    /**
     * 按**绝对输出帧**调度（落点与调用时的游标位置解耦）。调度端做墙钟锚定时若混音渲染正在
     * 进行，{@link #schedule} 的「游标 + 延迟」会在拿到锁后吃进已完成渲染的步进（每批音符
     * 整体后移一块，块数随撞锁次数漂移 = 「推迟/挤堆」）；绝对帧落点不受此影响。
     * 已越过的帧钳到游标（尽早点亮）。返回**实际起音帧**（诊断漂移 = 返回值 − 目标）。
     * <p>Schedule at an <b>absolute output frame</b>, decoupled from the cursor at call time.
     * With wall-clock anchoring, {@link #schedule}'s "cursor + delay" placement absorbs any
     * render that completes while waiting on the lock (shifting whole batches late by a
     * buffer — the "delay/bunch" symptom). Absolute-frame placement is immune. Frames already
     * rendered clamp to the cursor (fire ASAP). Returns the <b>actual start frame</b>
     * (diagnostic drift = return − target).</p>
     */
    public synchronized long scheduleAtFrame(long absoluteFrame, float[] sample, int srcRate,
                                             double pitchRatio, float gainL, float gainR) {
        return scheduleAtFrame(absoluteFrame, sample, srcRate, pitchRatio, gainL, gainR, 0L, false, null);
    }

    public synchronized long scheduleAtFrame(long absoluteFrame, float[] sample, int srcRate,
                                             double pitchRatio, float gainL, float gainR,
                                             long sourceTag, boolean listener, float[] waveLut) {
        return scheduleAtFrame(absoluteFrame, sample, srcRate, pitchRatio, gainL, gainR,
            sourceTag, listener, waveLut, Long.MIN_VALUE);
    }

    // 按原始延迟换算采样帧，再取所在游戏刻。客户端迟到校正只调整本机落点。
    // Quantize the original delay to samples, then take its tick. Lateness affects local placement only.
    static long onsetTick(long dispatchGameTick, float delaySeconds) {
        long delayFrames = Math.round(Math.max(0f, delaySeconds) * SAMPLE_RATE);
        return dispatchGameTick + delayFrames / (SAMPLE_RATE / 20);
    }

    synchronized long scheduleAtFrame(long absoluteFrame, float[] sample, int srcRate,
                                     double pitchRatio, float gainL, float gainR,
                                     long sourceTag, boolean listener, float[] waveLut, long onsetTick) {
        if (sample == null || sample.length < 2) return renderedFrames;
        if (gainL == 0f && gainR == 0f) return renderedFrames;
        if (voices.size() >= MAX_VOICES) {
            // 优先剥夺最轻声部（同轻重取更旧）——比盲删最旧少砍听感 / steal the quietest first
            int worst = 0;
            for (int i = 1; i < voices.size(); i++) {
                Voice a = voices.get(i), b = voices.get(worst);
                if (a.gainL + a.gainR < b.gainL + b.gainR) worst = i;
            }
            voices.remove(worst);
        }
        Voice v = new Voice();
        v.sample = (waveLut == null || waveLut.length == 0) ? sample : shapedSample(sample, waveLut);
        v.pos = 0;
        v.step = pitchRatio <= 0 ? 1.0 : pitchRatio * srcRate / (double) SAMPLE_RATE;
        float density = densityGain(voices.size() + 1);
        v.gainL = gainL * density;
        v.gainR = gainR * density;
        v.startFrame = Math.max(renderedFrames, absoluteFrame);
        v.onsetTick = onsetTick;
        v.tag = sourceTag;
        v.listener = listener;
        voices.add(v);
        return v.startFrame;
    }

    /**
     * 按本地游标清除某来源<b>尚未起音</b>的声部（无服务端时钟的调度）：已起音的声部自然衰减不受影响——
     * 停止要安静的是「还没响的」，而不是掐断正在响的尾巴。
     * Use the local cursor for <b>not-yet-started</b> voices without a server clock: voices already
     * sounding keep their natural release — a stop silences the future, not the ringing present.
     *
     * @param sourceTag 来源标签（世界播放 = 音响坐标 {@code BlockPos.asLong()}） / the source tag
     * @return 被清除的声部数 / the number of voices removed
     */
    public synchronized int cancelFuture(long sourceTag) {
        int before = voices.size();
        voices.removeIf(v -> !v.listener && v.tag == sourceTag && v.startFrame > renderedFrames);
        return before - voices.size();
    }

    /** 世界音响按服务端起音刻清理旧队列。同刻旧音也取消，已混出的声音自然衰减。
     *  A world stop drops pending notes due at or after its tick. Already mixed voices ring out. */
    public synchronized int cancelFuture(long sourceTag, long stopTick) {
        int before = voices.size();
        voices.removeIf(v -> !v.listener && v.tag == sourceTag && v.onsetTick >= stopTick && v.pos == 0);
        return before - voices.size();
    }

    /** 清除试听（听者）尚未起音的声部（编辑器传输停止）。 / cancel the audition's not-yet-started voices (editor transport stop). */
    public synchronized int cancelListenerFuture() {
        int before = voices.size();
        voices.removeIf(v -> v.listener && v.startFrame > renderedFrames);
        return before - voices.size();
    }

    /** 密度增益：活跃声部 ≤ {@link #DENSITY_REF} 时 1，超出按 √(REF/N) 收拢（纯函数，可单测）。 */
    public static float densityGain(int activeVoices) {
        if (activeVoices <= DENSITY_REF) return 1f;
        return (float) Math.sqrt((double) DENSITY_REF / activeVoices);
    }

    /** 当前在响/待响声部数（诊断用）。 */
    public synchronized int activeVoices() {
        return voices.size();
    }

    /** 已渲染的总输出帧数（渲染游标；调度端做墙钟锚定用）。 */
    public synchronized long renderedFrames() {
        return renderedFrames;
    }

    /** 当前限幅增益（&lt;1 = 抽吸中；诊断采样用）。 */
    public synchronized float limitGain() {
        return limitGain;
    }

    // ══════════════ 渲染 / rendering ══════════════

    /**
     * 渲染 frames 帧立体声（out 长度 ≥ frames×2，交错 L/R），推进渲染游标。
     * 无声部时输出静音（保持流不断）。块级包络限幅防密集和弦破音：
     * 每块先求峰值，目标增益 = LIMIT/峰值（超限才压）；压低瞬间生效（attack）、
     * 回升每块 15%（≈250 ms release）——比逐样本软限幅更少「压扁」失真。
     * <p>Render {@code frames} stereo frames (interleaved L/R) and advance the cursor.
     * Silence fills the block when idle (keeps the stream alive). Block-level envelope
     * limiting protects dense chords from clipping: the block peak sets a target gain
     * ({@code LIMIT/peak}, only when over), applied instantly (attack) and released 15% per
     * block (~250 ms) — far less "squashed" distortion than per-sample soft clipping.</p>
     */
    public synchronized void render(float[] out, int frames) {
        Arrays.fill(out, 0, frames * 2, 0f);
        long base = renderedFrames;
        for (int i = voices.size() - 1; i >= 0; i--) {
            Voice v = voices.get(i);
            int startF = (int) Math.max(0, v.startFrame - base);
            final float[] sample = v.sample;
            int len = sample.length;
            // 循环不变量提局部：pos/step/增益走寄存器，不让字段回写把内环串行化。
            // Hoist invariants to locals: the pos chain and gains live in registers, so a
            // field round-trip cannot serialise the inner loop. 波形整形不在此环——
            // 起音时已烘进样本（shapedSample），内环永远是纯插值。
            double pos = v.pos;
            final double step = v.step;
            final float gainL = v.gainL, gainR = v.gainR;
            for (int f = startF; f < frames; f++) {
                int idx = (int) pos;
                if (idx >= len - 1) break;                   // 播完 / sample exhausted
                float frac = (float) (pos - idx);
                float s = sample[idx] * (1f - frac) + sample[idx + 1] * frac;
                out[f * 2] += s * gainL;
                out[f * 2 + 1] += s * gainR;
                pos += step;
            }
            v.pos = pos;
            if (pos >= len - 1 && v.startFrame < base + frames) voices.remove(i);
        }
        renderedFrames = base + frames;

        // ── 块级包络限幅 / block-level envelope limiter ──
        float peak = 0f;
        for (int i = 0; i < frames * 2; i++) peak = Math.max(peak, Math.abs(out[i]));
        float target = peak > LIMIT ? LIMIT / peak : 1f;
        float gain = target < limitGain ? target : limitGain + (target - limitGain) * 0.15f;
        limitGain = gain;
        if (gain < 0.9999f) {
            for (int i = 0; i < frames * 2; i++) out[i] *= gain;
        }
        // 终段软限幅兜底（限幅器块内瞬态越界时的安全网）
        for (int i = 0; i < frames * 2; i++) out[i] = softClip(out[i]);
    }

    // ══════════════ 纯映射函数 / pure mapping helpers ══════════════

    /** 软限幅（±1.5 输入域三次近似，输出 ±1；小信号线性）。 */
    public static float softClip(float x) {
        if (x > 1.5f) return 1f;
        if (x < -1.5f) return -1f;
        return x - (x * x * x) / 6.75f;
    }

    /** 线性距离衰减：0 格全响，radius 格静音（radius ≤ 0 取默认 48）。 */
    public static float distanceGain(double distance, double radius) {
        double r = radius > 0 ? radius : DEFAULT_RADIUS;
        if (distance <= 0) return 1f;
        return (float) Math.max(0.0, 1.0 - distance / r);
    }

    /** 等功率声像：pan ∈ [−1,1]（−1 全左）→ out[0]=左增益、out[1]=右增益。 */
    public static void panGains(float pan, float[] out2) {
        float p = Math.max(-1f, Math.min(1f, pan));
        double angle = (p + 1) * (Math.PI / 4);
        out2[0] = (float) Math.cos(angle);
        out2[1] = (float) Math.sin(angle);
    }

    /**
     * 落点帧（纯函数）：{@code base + 墙钟增量 + delaySeconds − 迟到}——<b>一条时间轴，不分分支</b>。
     * {@code delaySeconds} 自下发时刻到音符目标（乐理秒），落点就是目标时刻本身；预播提前量是
     * <b>服务端的下发提前量</b>（客户端拿到手等着到点），不能从落点里再扣——扣了全员抢跑一个
     * 预播窗。到达迟到（lateSeconds）必须扣除，否则迟到 1:1 转成播出推迟，积压段与后续段重叠
     * （「积压音频挤在一起」）。
     * <p>历史（别再走回去）：曾按 {@code delaySeconds ≷ 预播} 分两支——稳态减预播、起播/跳转后
     * 第一批不减。两支在边界相差整整一个预播窗（所谓「无缝衔接」的旧钉测只断言了稳态一侧），
     * 起播第一批恰横跨边界：后一个窗的音乐提前压在开头上同拍双响（「起播头两秒重音」）。首批
     * 不减那支本身是「开头被吃」（减预播后落点为负、混音器钳成一瞬）的修复，断轴是它的副作用；
     * 单式同时满足两者——首批 delay ∈ [0, 预播] 落在未来保排程错位，稳态自然衔接。
     * <p>Placement frame (pure): {@code base + wall advance + delaySeconds − lateness} — <b>one
     * time axis, no branches</b>. {@code delaySeconds} is the musical time from dispatch to the
     * note's target, so the placement is the target itself; the pre-roll is <b>server-side
     * dispatch lead</b> (the client holds the notes and waits) and must not be subtracted again —
     * subtracting it plays everything one window early. Arrival lateness is subtracted so a late
     * packet plays at its musical position instead of dragging the backlog 1:1. History (do not
     * regress): a two-branch formula (steady subtracted, first batch after a start/seek did not)
     * split the axis by a full pre-roll at the boundary — the first batch straddles that boundary,
     * so the next window of music piled onto the opening two hits per beat. The unbranched form
     * keeps both properties the branches were reaching for: the first batch lands in the future
     * with its stagger intact, and the steady stream meets it seamlessly.
     */
    public static long placementFrames(long baseFrames, long wallAdvanceFrames,
                                       float delaySeconds, float lateSeconds) {
        long lateFrames = Math.round(Math.max(0f, lateSeconds) * SAMPLE_RATE);
        return baseFrames + wallAdvanceFrames
            + Math.round(delaySeconds * SAMPLE_RATE)
            - lateFrames;
    }
}
