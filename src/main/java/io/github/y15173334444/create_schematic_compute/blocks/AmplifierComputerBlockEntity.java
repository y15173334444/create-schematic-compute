package io.github.y15173334444.create_schematic_compute.blocks;

import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import io.github.y15173334444.create_schematic_compute.graph.AudioRef;
import io.github.y15173334444.create_schematic_compute.graph.NodeAllowance;
import io.github.y15173334444.create_schematic_compute.graph.BlockNodeAllowances;
import io.github.y15173334444.create_schematic_compute.graph.AudioSpectrum;
import io.github.y15173334444.create_schematic_compute.graph.ScopedNode;
import io.github.y15173334444.create_schematic_compute.graph.MusicMonitorTargets;
import io.github.y15173334444.create_schematic_compute.graph.MusicTransport;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.network.AmplifierSettingsPacket;
import io.github.y15173334444.create_schematic_compute.graph.NoteEvent;
import io.github.y15173334444.create_schematic_compute.network.SpectrumSyncPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.Map;

/**
 * 功放电脑 BE：图宿主薄壳（ProgramComputer 同款 tick）+ MUSIC 传输状态注入与持久化 +
 * 屏幕频谱取数下发。
 * <p>传输状态（playing/head/nextFire）住 BE 类型段 NBT（plan §3.7），每 tick 注入求值器。</p>
 * <p>Amplifier computer BE: a graph-host shell (ProgramComputer-style tick) plus MUSIC
 * transport injection + persistence (type-specific NBT, plan §3.7) and the on-screen
 * spectrum tap.</p>
 */
public class AmplifierComputerBlockEntity extends SyncedGraphBlockEntity implements GraphHost.TickHooks {

    /** 监听编号 = 自动：跟随图最上方的 MUSIC 节点。 / monitor id = auto: the graph's topmost MUSIC node. */
    public static final int AUTO_MONITOR = -1;

    /** 传输和监听共用作用域键，主图键沿用旧编号。 / Transports and pins share scoped keys, retaining root IDs. */
    private final Map<Long, MusicTransport> audioTransports = new HashMap<>();

    /** 监听目标编号（类型段 NBT）：{@link #AUTO_MONITOR} = 自动·图最上方，否则为指定的
     *  MUSIC 节点。盖子频谱只反映这个源。悬空编号显示回落最上方，编号保留——撤销重建后自动重挂。
     *  Monitor target id (type-specific NBT): {@link #AUTO_MONITOR} = auto (topmost MUSIC
     *  node), otherwise a pinned MUSIC node. The lid spectrum reflects only this source. A
     *  dangling id falls back to the topmost for display while the id is kept, so undoing the
     *  delete re-attaches the pin automatically. */
    public long monitoredNode = AUTO_MONITOR;
    private long spectrumSource = AUTO_MONITOR;

    // ── 屏幕频谱 / on-screen spectrum ──
    /** 服务端取数：排程环 + 柱电平（按预播目标刻点亮）。 / server-side accumulator. */
    private final AudioSpectrum spectrum = new AudioSpectrum();
    /** 上一包字节（变化检测：静默后自然停发）。 / last packed bytes, for change detection. */
    private final byte[] spectrumBytes = new byte[AudioSpectrum.BARS];
    /** 客户端：上一包 / 本包电平（0..1），渲染时按 partialTick 插值（20 Hz → 逐帧）。
     *  Client: previous / current levels (0..1) — interpolated by partialTick between frames. */
    private final float[] prevSpectrum = new float[AudioSpectrum.BARS];
    private final float[] curSpectrum = new float[AudioSpectrum.BARS];
    /** 客户端：最后一包到达的墙钟（纳秒）。断流判定必须用暂停时仍在走的时钟——世界时刻不走。
     *  Client: wall-clock of the last packet (ns). The stale-stream check needs a clock that keeps
     *  running while the game is paused; world time does not. */
    private long lastSpectrumPacketNanos;
    /** 断流阈值（纳秒，3 个发包周期）：超时即视为断流，渲染收敛到本包值。
     *  Stale threshold (ns, three packet periods): past it the stream counts as dead and
     *  rendering settles on the current frame. */
    private static final long SPECTRUM_STALE_NANOS = 150_000_000L;
    /** 客户端：峰顶指示器高度（0..1）——被柱子顶起（即时）、松开后慢落（重力感），纯显示动画。
     *  Client: peak indicator heights (0..1) — pushed up by the bar instantly, sinking slowly
     *  after it lets go; display animation only. */
    private final float[] peakSpectrum = new float[AudioSpectrum.BARS];
    /** 峰顶回落速度（满量程/秒）与上一帧时刻（墙钟；游戏暂停时也在走）。
     *  Peak fall rate (full scale/s) and the last frame's wall time (runs while paused). */
    private static final float PEAK_FALL_PER_SEC = 0.5f;
    private long lastPeakNanos;

    public AmplifierComputerBlockEntity(BlockPos pos, BlockState s) {
        super(SchematicCompute.AMPLIFIER_COMPUTER_BE.get(), pos, s);
    }

    /** tick 体已收敛进 GraphHost.tickBody（K23）；功放电脑的偏差化为声明与钩子（② 跳过
     *  口径、⑥A 档、⑦ 遗留挂点在位、⑨ 全状态档、⑬ 在位、停机分支频谱清零、缝 4 传输表
     *  剪枝 + 注入、缝 8 频谱推进）。/ The tick body converged into GraphHost.tickBody (K23);
     *  every amplifier deviation is a declaration or hook below. */
    public void tick() {
        tickBody(this);
    }

    // ── tick 编排偏差声明（K23 骨架钩子）/ tick-orchestration deviations (K23 hooks) ──

    /** ② LIT 指示属性。缺席时**跳过不中止**（功放/雷达口径——原 if 包裹无早退）。
     *  Step ② LIT property. Absent = skip without aborting (the amplifier/radar shape —
     *  the original if-wrapped, no early return). */
    @Override public BooleanProperty litProperty() { return AmplifierComputerBlock.LIT; }

    /** ② 属性缺席不中止本 tick。 / Step ② absence does not abort the tick. */
    @Override public boolean litAbsentAbortsTick() { return false; }

    /** ⑥ A 档：refreshInputsActive。 / Step ⑥ A variant. */
    @Override public boolean activeInputRefresh() { return true; }

    /** ⑦ 冲突自愈遗留第二挂点在位（主挂点已在骨架 ① 内先行）。 / Step ⑦ legacy
     *  second heal hook present (the primary already ran in the skeleton's ①). */
    @Override public boolean wantsStep7Recover() { return true; }

    /** ⑬ 触发器差分在位（矩阵 ⑬ 列 ✓）。 / Step ⑬ present (matrix ✓). */
    @Override public boolean wantsFlipflopDiff() { return true; }

    /** ⑨ 全状态档（6 参）。 / Step ⑨ full-state (6-arg) form. */
    @Override public GraphHost.EvalVariant evalVariant() { return GraphHost.EvalVariant.FULL_STATE; }

    /** P2-7 服务端准入门：本宿主答自己的名单（与 AmplifierComputerScreen 的客户端过滤同源）。
     *  P2-7 server admission gate: this host answers its own allowlist (same source
     *  as AmplifierComputerScreen's client-side filtering). */
    @Override public NodeAllowance nodeAllowance() { return BlockNodeAllowances.AMPLIFIER; }

    /** ⑤ 停机路径本体：排程与电平一起清（音乐停了柱子不该继续抖），清零沿下发一次。
     *  Step ⑤ stop-path body: drop the schedule and the levels together and ship the
     *  clear once. */
    @Override public void stopBody(GraphHost engine) {
        // 停机：排程与电平一起清（音乐停了柱子不该继续抖），清零沿下发一次——
        // 「合盖不画」只在 LIT 由 isRunning 派生的今天才成立，显示路径不该依赖它；
        // flushSpectrumPacket 的变化检测保证只在沿上发一包，之后自然停发。
        // Stopped: drop the schedule and the levels together and ship the clear once. "A
        // closed lid draws nothing" only holds while LIT derives from isRunning — the
        // display path must not lean on that; the change gate sends one packet on the edge
        // and silence takes over from there.
        spectrum.clear();
        flushSpectrumPacket();
        engine.onStopRunning();
    }

    /** 缝 4（⑦ 后 ⑧ 前）：传输表按存活 MUSIC 节点剪枝（矩阵「独有缺口」列）+ 音频宿主注入。
     *  Seam 4 (after ⑦, before ⑧): prune the transport table to surviving MUSIC nodes
     *  (the matrix's unique-gap column) + audio-host injection. */
    @Override public void afterRecover() {
        // 传输表只保留仍存活的 MUSIC 节点（删节点后条目随剪，防类型段 NBT 慢性膨胀）
        audioTransports.keySet().removeIf(key -> MusicMonitorTargets.find(graph(), key) == null);
        // 注入音频宿主状态（传输表 + 方块坐标 + 本 tick 时刻戳），仿雷达位置注入范式；
        // 时刻戳供 AudioBands 新鲜度门控（发布方停机/卸载后陈旧音源自愈失效）。
        evaluator().setAudioTransports(this.audioTransports);
        evaluator().setAudioHostPos(this.worldPosition);
        evaluator().setAudioTickStamp(level.getGameTime());
    }

    /** 缝 8（⑫⑬ 后、共用尾段前）：频谱推进（按预播目标刻点亮柱电平）。
     *  Seam 8 (after ⑫⑬, before the shared tail): spectrum advance. */
    @Override public void afterEvalBroadcast() {
        updateSpectrum(level.getGameTime());
    }

    // ── 屏幕频谱（服务端取数 → 追踪玩家 → 客户端插值显示）/ on-screen spectrum ──

    /** 监听目标解析（纯函数，UI 高亮与频谱取数共用）：指定编号有效且为 MUSIC → 该节点；
     *  否则图最上方的 MUSIC 节点——排序与封装 IO 同口径（y 升序、id 决胜，
     *  {@code GraphNode.getSubNodes} 同款）。悬空指定回落最上方；图里没有 MUSIC 节点 → null。
     *  Monitor resolution (pure, shared by UI highlight and the spectrum tap): a valid pinned
     *  MUSIC node wins; otherwise the graph's topmost MUSIC node — the same ordering as the
     *  encapsulation IO ({@code GraphNode.getSubNodes}: y ascending, id tie-break). A dangling
     *  pin falls back to the topmost; no MUSIC node → null. */
    static ScopedNode resolveMonitoredNode(NodeGraph g, long pinned) {
        return MusicMonitorTargets.resolve(g, pinned, AUTO_MONITOR);
    }

    /** 监听设置的纯校验核：只接受 AUTO 或「存在且为 MUSIC」的编号，否则维持原值。
     *  Pure validation core for the monitor setting: only AUTO or an existing MUSIC node id is
     *  accepted; anything else keeps the current value. */
    static long sanitizedMonitor(long current, long requested, NodeGraph g) {
        return requested == AUTO_MONITOR || MusicMonitorTargets.find(g, requested) != null ? requested : current;
    }

    /** 仅同步选中的曲目键，不让设置变更冲掉协作者的图。
     *  Sync only the selected key so a settings change cannot replace a collaborator's graph. */
    public void applySettings(long nodeKey) {
        long v = sanitizedMonitor(this.monitoredNode, nodeKey, graph());
        if (v == this.monitoredNode) return;
        this.monitoredNode = v;
        setChanged();
        if (level instanceof ServerLevel sl) {
            PacketDistributor.sendToPlayersTrackingChunk(sl, new ChunkPos(worldPosition),
                new AmplifierSettingsPacket.Sync(new AmplifierSettingsPacket(worldPosition, v)));
        }
    }

    /**
     * 频谱取数：只拉取<b>监听目标</b>（默认图最上方 MUSIC 节点，或设置面板指定的那个）的
     * 音频引用，按<b>目标刻</b>排程、推进电平，变化才下发给追踪玩家。
     * <p>取数是纯观察（{@code evaluator().audioOut} 只读引用表），不介入音频通路；事件带
     * {@code delaySeconds}（最多 2 s 预播），所以点亮时刻用「本刻 + delaySeconds/0.05」换算，
     * 直接按本刻累加会让柱子比声音早最多 2 秒。监听目标的停止/跳转沿（{@code stopSignal}）
     * 清空——非监听节点的停止沿不进显示（单源后不再有「map 迭代序决定谁被清」的顺序缺口，
     * 旧的全清语义随多源聚合一并退役）。</p>
     * <p>Spectrum tap: pull the note events out of the <b>monitored</b> source's audio refs
     * only (the graph's topmost MUSIC node by default, or the one pinned in the settings
     * panel), schedule them at their <b>target tick</b>, advance the levels and ship them to
     * tracking players only when they change. The read is pure observation (it never touches
     * the audio path); events carry {@code delaySeconds} (up to 2 s of pre-roll), so the
     * light-up tick is {@code now + delaySeconds/0.05} — accumulating at the current tick
     * would run the bars up to 2 s ahead of the sound. The monitored source's stop/seek edge
     * ({@code stopSignal}) clears everything — other nodes' stop edges never reach the display
     * (single-source, so the old "map iteration order decides who gets wiped" gap is gone with
     * the multi-source aggregation).</p>
     */
    private void updateSpectrum(long nowTick) {
        ScopedNode src = resolveMonitoredNode(graph(), monitoredNode);
        long key = src == null ? AUTO_MONITOR : src.key();
        // 自动回落或切换时丢弃上一首的预播排程。 / Discard the previous song's pre-roll on a switch or fallback.
        if (spectrumSource != key) {
            spectrum.clear();
            spectrumSource = key;
        }
        AudioRef ref = src == null ? null : evaluator().audioOut(src.ownerNodeId(), src.node().id, 0);
        if (ref != null && ref.stopSignal()) spectrum.clear();
        if (ref != null) {
            for (NoteEvent e : ref.events()) {
                long at = nowTick + Math.round(e.delaySeconds() / 0.05f);
                spectrum.schedule(at, e.key(), e.pitch(), e.velocity(), e.gain());
            }
        }
        spectrum.advance(nowTick);
        flushSpectrumPacket();
    }

    /** 频谱下发收口（服务端）：变化才发，静默后自然停发。
     *  Server-side spectrum send: on change only — a silent stream stops the traffic on its own. */
    private void flushSpectrumPacket() {
        if (spectrum.writeBytes(spectrumBytes)) {
            PacketDistributor.sendToPlayersTrackingChunk((ServerLevel) level,
                new ChunkPos(worldPosition), new SpectrumSyncPacket(worldPosition, spectrumBytes.clone()));
        }
    }

    /** 收到服务端频谱包（客户端显示数据）：本包转上一包、新值入本包。全零包 = 停止/跳转沿的
     *  清空包——两帧同值直接落定（干净切断），不让「末刻电平 ↔ 0」的插值锯齿拖到下次播放。
     *  Client-side packet intake: the current frame becomes the previous one and the new values
     *  enter the current frame. An all-zero packet is the stop/seek clear — snap both frames to
     *  it (a clean cut) so the last-level ↔ 0 interpolation sawtooth never runs on into the
     *  pause. */
    public void acceptSpectrum(byte[] levels) {
        if (levels == null) return;
        lastSpectrumPacketNanos = System.nanoTime();
        int n = Math.min(levels.length, AudioSpectrum.BARS);
        System.arraycopy(curSpectrum, 0, prevSpectrum, 0, AudioSpectrum.BARS);
        for (int i = 0; i < n; i++) curSpectrum[i] = (levels[i] & 0xFF) / 255f;
        for (int i = n; i < AudioSpectrum.BARS; i++) curSpectrum[i] = 0f;
        boolean allZero = true;
        for (float v : curSpectrum) if (v > 0f) { allZero = false; break; }
        if (allZero) System.arraycopy(curSpectrum, 0, prevSpectrum, 0, AudioSpectrum.BARS);
    }

    /** 渲染用柱电平（0..1）：20 Hz 数据 → 帧间插值（partialTick）；断流后收敛到本包值——
     *  partialTick 每刻循环 0→1，两帧冻结后插值会永远锯齿（暂停时屏幕「反复刷新」的根因）。
     *  Render-side bar level (0..1): frame interpolation (partialTick) across the 20 Hz stream;
     *  once the stream goes stale it settles on the current frame — partialTick cycles 0→1 every
     *  tick, so interpolating between two frozen frames sawtooths forever (the paused-screen
     *  "keeps refreshing" symptom). */
    public float spectrumLevel(int bar, float partialTick) {
        if (System.nanoTime() - lastSpectrumPacketNanos > SPECTRUM_STALE_NANOS)
            return curSpectrum[bar];
        return net.minecraft.util.Mth.lerp(partialTick, prevSpectrum[bar], curSpectrum[bar]);
    }

    /** 峰顶指示器推进（渲染器每帧一次）：柱子顶起（即时）、否则按墙钟慢落。
     *  Advance the peak indicators (once per frame, from the renderer): pushed up by the bar
     *  instantly, otherwise sinking on the wall clock. */
    public void tickSpectrumPeaks(long nowNanos, float partialTick) {
        long dtNanos = nowNanos - lastPeakNanos;
        lastPeakNanos = nowNanos;
        float dt = Math.min(0.25f, dtNanos / 1_000_000_000f);
        for (int i = 0; i < AudioSpectrum.BARS; i++) {
            float lvl = spectrumLevel(i, partialTick);
            float falling = Math.max(0f, peakSpectrum[i] - PEAK_FALL_PER_SEC * dt);
            peakSpectrum[i] = Math.max(lvl, falling);
        }
    }

    /** 峰顶指示器高度（0..1）。 / peak indicator height (0..1). */
    public float spectrumPeak(int bar) {
        return peakSpectrum[bar];
    }

    // ── 类型段 NBT：传输状态持久化 / type-specific NBT: transport persistence ──

    @Override
    protected void saveTypeSpecific(CompoundTag t, HolderLookup.Provider r) {
        saveMusic(t, audioTransports, monitoredNode);
    }

    // 主图键仍为原编号，NBT 的数值读取兼容旧 IntTag。
    // Root keys keep their original value. Numeric NBT reads accept legacy IntTags.
    static void saveMusic(CompoundTag t, Map<Long, MusicTransport> transports, long pinned) {
        ListTag list = new ListTag();
        for (var e : transports.entrySet()) {
            CompoundTag c = new CompoundTag();
            c.putLong("id", e.getKey());
            MusicTransport tr = e.getValue();
            c.putBoolean("playing", tr.playing);
            c.putFloat("head", tr.head);
            c.putInt("nextFire", tr.nextFire);
            list.add(c);
        }
        t.put("audioTransports", list);
        if (pinned != AUTO_MONITOR) t.putLong("monitoredNode", pinned);
        else t.remove("monitoredNode");
    }

    @Override
    protected void loadTypeSpecific(CompoundTag t, HolderLookup.Provider r) {
        monitoredNode = loadMusic(t, audioTransports);
    }

    static long loadMusic(CompoundTag t, Map<Long, MusicTransport> transports) {
        transports.clear();
        ListTag list = t.getList("audioTransports", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag c = list.getCompound(i);
            MusicTransport tr = new MusicTransport();
            tr.playing = c.getBoolean("playing");
            tr.head = c.getFloat("head");
            tr.nextFire = c.getInt("nextFire");
            transports.put(c.getLong("id"), tr);
        }
        return t.contains("monitoredNode") ? t.getLong("monitoredNode") : AUTO_MONITOR;
    }

    @Override
    protected void acceptTypeSpecific(SyncedGraphBlockEntity src) {
        if (!(src instanceof AmplifierComputerBlockEntity a)) return;
        this.audioTransports.clear();
        this.audioTransports.putAll(a.audioTransports);
        this.monitoredNode = a.monitoredNode;
    }
}
