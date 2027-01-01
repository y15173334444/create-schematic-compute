package io.github.y15173334444.create_schematic_compute.graph;

import net.minecraft.world.item.ItemStack;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;


/**
 * 将 {@link NodeGraph} 编译为可执行形式，并在每个 tick 进行评估。
 * Compiles a {@link NodeGraph} into an executable form and evaluates it each tick.
 *
 * <p><b>仅服务端使用。</b>客户端通过 {@code ClientboundGraphEvalPacket} 接收评估结果
 * 并缓存为 {@link EvalSnapshot}。客户端代码绝对不应实例化此类 —— 请使用
 * {@code be.cachedEvalSnapshot} 读取评估输出以进行渲染。
 * <b>Server-side only.</b> The client receives evaluation results via
 * {@code ClientboundGraphEvalPacket} and caches them as {@link EvalSnapshot}.
 * Client code must never instantiate this class — use {@code be.cachedEvalSnapshot}
 * to read evaluation outputs for rendering.</p>
 */
public class GraphEvaluator implements EvaluatorObservationView {

    /** 求值状态（图与输出表、子图机械、运行时、各端口、每调用/每节点槽）住在
     *  {@link EvalContext}（决策文档 §四）——本类保留 setter/getter 门面，写穿 ctx。
     *  Eval state (graph &amp; output tables, sub-graph machinery, runtime, ports,
     *  per-call / per-node slots) lives in {@link EvalContext} (decision doc §四) —
     *  this class keeps the setter/getter facade and writes through ctx. */
    /** 求值上下文。包内可见（EncapEval 需要跨实例读写子求值器的 ctx——注入收敛
     *  inheritPortsFrom、子图输出/相位镜像、restoreSubState 挂接）；final 不变。
     *  Evaluation context. Package-visible (EncapEval needs cross-instance access to a
     *  sub-evaluator's ctx — the inheritPortsFrom injection convergence, sub-graph
     *  output/phase mirroring, restoreSubState attach); still final. */
    final EvalContext ctx;

    public void setRadarPos(net.minecraft.core.BlockPos pos) { this.ctx.radarPos = pos; }
    /** 雷达目标查询（接口下沉，宿主雷达注入 radar.TargetAssignment::getTarget）；
     *  未接线 = 恒无目标。 / radar target lookup (interface sinking; the hosting radar
     *  wires radar.TargetAssignment::getTarget); unwired = never a target. */
    public void setTargetLookup(TargetLookup lookup) { this.ctx.targetLookup = lookup != null ? lookup : (pos, id) -> null; }
    /** 信号总线端口（接口下沉，宿主接 network.SignalBus.PORT）；未接线 = 频道恒缺席。
     *  Signal bus port (interface sinking; the host wires network.SignalBus.PORT);
     *  unwired = every channel reads as absent. */
    public void setSignalBus(SignalBusPort port) { if (port != null) this.ctx.signalBus = port; }
    /** 音频频段端口（接口下沉，宿主接 network.AudioBands.PORT）；未接线 = 恒空音源。
     *  Audio band port (interface sinking; the host wires network.AudioBands.PORT);
     *  unwired = permanently the empty source. */
    public void setAudioBands(AudioBandsPort port) { if (port != null) this.ctx.audioBands = port; }
    /** ENCODER 节点的宿主视图（由托管齿轮箱 BE 在重建求值器后注入；null 时输出 0）。
     *  Host view for ENCODER nodes (injected by the hosting gearbox BE after evaluator
     *  rebuilds; outputs 0 when null). */
    public void setEncoderView(KineticEncoderView view) { this.ctx.encoderView = view; }
    /** STRESS / RPM 节点的宿主视图（动力仪表等动力宿主 BE 在重建求值器后注入；null 时输出 0）。
     *  Host view for STRESS / RPM nodes (injected by the kinetic gauge's host BE after
     *  evaluator rebuilds; outputs 0 when null). */
    public void setKineticNetworkView(KineticNetworkView view) { this.ctx.kineticNetworkView = view; }
    /** 指令下沉引用（宿主齿轮箱在重建求值器后注入；MOVE/ROTATE/WAIT 上升沿入队）。
     *  Command sink (host gearbox injects after evaluator rebuilds). */
    public void setCommandSink(GearboxCommandSink sink) { this.ctx.commandSink = sink; }
    /** 完成脉冲载体：指令完成时由宿主置为该指令的入队节点 ID，下一 tick 对应节点
     *  o[0] 输出一帧 1，随后宿主清空。瞬态、不持久化。
     *  Done-pulse carrier: set by the host when a command finishes; next tick the
     *  matching node outputs a one-frame 1, then the host clears it. Transient. */
    public void setCompletedNodeId(Integer nodeId) { this.ctx.completedNodeId = nodeId; }
    public void clearCompletedNodeId() { this.ctx.completedNodeId = null; }

    // ── 音频（功放/音响宿主）/ Audio (amplifier & speaker hosts) ──
    /** 取本刻某节点音频输出的引用（{@link #evaluate} 返回后有效，只在当刻有意义）。
     *  观察者用途：宿主 BE 读自己 MUSIC 节点展开的音符（如功放电脑的频谱取数）——拉取式，
     *  不像 sink 那样介入音频通路，读不读都不影响求值结果。
     *  This tick's audio-out reference of a node (valid right after {@link #evaluate}, for that
     *  tick only). Observer use: a host BE reads its own MUSIC node's expanded notes (e.g. the
     *  amplifier computer's spectrum tap) — pull-based, never in the audio path, so reading (or
     *  not) cannot change the evaluation result. */
    public AudioRef audioOut(int nodeId, int pin) {
        PinPayload p = ctx.payloadRefs.get(EvalContext.payloadKey(nodeId, pin));
        return p instanceof AudioRef r ? r : AudioRef.EMPTY;
    }

    /** 取本刻某节点向量输出的载荷（{@link #evaluate} 返回后有效；缺席 = 零向量）。
     *  观察者用途，与 {@link #audioOut} 同款拉取式。/ This tick's vector-out payload of a
     *  node (valid right after {@link #evaluate}; absent = zero). Observer use, the same
     *  pull-based shape as {@link #audioOut}. */
    public Vec3f vec3Out(int nodeId, int pin) {
        PinPayload p = ctx.payloadRefs.get(EvalContext.payloadKey(nodeId, pin));
        return p instanceof Vec3f v ? v : Vec3f.ZERO;
    }
    /** MUSIC 传输状态表（nodeId → 传输），由宿主 BE 注入并经类型段 NBT 持久化。
     *  Per-MUSIC-node transport, injected + persisted by the host BE. */
    public void setAudioTransports(java.util.Map<Integer, MusicTransport> map) { this.ctx.audioTransports = map; }
    /** 音频宿主方块坐标（AUDIO_OUT 频道 owner = 坐标 + 节点 id）。
     *  Host block position for AUDIO_OUT channel ownership. */
    public void setAudioHostPos(net.minecraft.core.BlockPos pos) { this.ctx.audioHostPos = pos; }

    /** 自定义节点宿主注入（公开 API 波 1）：宿主世界与坐标经 api.CustomNodeContext 交付
     *  给第三方求值回调（未注入 = null，提供方自行降级）。
     *  Custom-node host injection (public-API wave 1): the host level and position reach
     *  third-party callbacks through api.CustomNodeContext (null when unwired; providers
     *  degrade themselves). */
    public void setCustomLevel(net.minecraft.server.level.ServerLevel level) { this.ctx.customLevel = level; }
    public void setCustomHostPos(net.minecraft.core.BlockPos pos) { this.ctx.customHostPos = pos; }
    /** 播放下沉（SPEAKER_PLAY）：宿主音响 BE 注入；SPEAKER_PLAY 把音源交给宿主发声。
     *  Speaker playback sink injected by the hosting speaker BE. */
    public void setSpeakerSink(SpeakerSink sink) { this.ctx.speakerSink = sink; }
    /** 本 tick 的 game time（宿主 BE 每 tick 注入）——音频频段读取的新鲜度门控基准：
     *  AudioBands 只认本刻/上一刻发布的引用，发布方停机/卸载后陈旧事件自愈失效。
     *  Current game time injected by the host BE each tick; freshness gate for AudioBands reads. */
    public void setAudioTickStamp(long tick) { this.ctx.audioTickStamp = tick; }
    // FORMULA script parsing is now unified through GraphNode.cachedScript.
    // The eval branch calls node.ensureScriptParsed() which checks sourceFormula
    // freshness (方案 A) — this guarantees the same ScriptParseResult is used for
    // both pin-index resolution (inputPinIndex/outputPinIndex) and evaluation,
    // eliminating the dual-cache inconsistency that caused ~20° angle errors.
    // FORMULA 脚本解析现已通过 GraphNode.cachedScript 统一。
    // eval 分支调用 node.ensureScriptParsed()，由 sourceFormula 检查新鲜度（方案 A）
    // — 保证引脚索引解析与求值使用同一 ScriptParseResult，消除双缓存不一致。

    // 子图机械（subEvaluators/subGraphGenerations/时序三表）、debugTime 与 runtimeState
    // 已迁入 EvalContext（决策文档 §四）；ENCAP 处的注入清单收敛点 inheritPortsFrom 同在。
    // Sub-graph machinery (subEvaluators / subGraphGenerations / timing tables), debugTime
    // and runtimeState moved into EvalContext (decision doc §四); ENCAP's injection-list
    // convergence point inheritPortsFrom lives there too.

    // ── 阶段 0 桥（audioKey/consumerKey/inputsUnchanged 的实现已迁 EvalContext；
    //    case 体仍以裸调用形态引用，桥保持接收者零改动，随抽取批次退役）──
    // Stage-0 bridges (audioKey/consumerKey/inputsUnchanged implementations moved to
    // EvalContext; the case bodies still call them bare — the bridges keep the
    // receivers untouched and retire with the extraction batches).

    public GraphEvaluator(NodeGraph graph) { this.ctx = new EvalContext(graph); }

    /** 从之前保存的 RuntimeState 恢复子图状态。
     *  必须在构造后、首次 {@link #evaluate} 前调用一次。
     *  Restore sub-graph state from a previously-saved RuntimeState.
     *  Must be called once after construction and before the first {@link #evaluate}. */
    public void restoreSubState(RuntimeState rs) {
        ctx.runtimeState = rs;
        // 恢复主图 DEBUG_SIGNAL_GEN 相位 / restore main-graph DEBUG_SIGNAL_GEN phase
        if (!rs.debugTime.isEmpty()) ctx.debugTime.putAll(rs.debugTime);
        for (var entry : rs.subStates.entrySet()) {
            int encapId = entry.getKey();
            RuntimeState.SubState ss = entry.getValue();
            if (!ss.delayQueues.isEmpty()) {
                ctx.subDelayQueues.put(encapId, new HashMap<>(ss.delayQueues));
            }
            if (!ss.flipflopStates.isEmpty()) {
                ctx.subFlipflopStates.put(encapId, new HashMap<>(ss.flipflopStates));
            }
            if (!ss.pulseTimers.isEmpty()) {
                ctx.subPulseTimers.put(encapId, new HashMap<>(ss.pulseTimers));
            }
        }
    }

    /** 从保存的映射恢复 debugTime 相位（在运行时状态清除后使用）。
     *  Restore debugTime phase from a saved map (used after runtime state clear). */
    public void restoreDebugTimes(Map<Integer, Float> saved) {
        ctx.debugTime.putAll(saved);
    }

    /** 将当前 debugTime 相位写回 RuntimeState 以便 NBT 持久化。
     *  Write accumulated debugTime phase state back to RuntimeState for NBT persistence. */
    public void saveDebugTimes(RuntimeState rs) {
        rs.debugTime.clear();
        rs.debugTime.putAll(ctx.debugTime);
        for (var entry : ctx.subEvaluators.entrySet()) {
            int encapId = entry.getKey();
            var subEval = entry.getValue();
            var ss = rs.getOrCreateSubState(encapId);
            ss.debugTime.clear();
            ss.debugTime.putAll(subEval.ctx.debugTime);
        }
    }

    /** 控制座椅输入状态 / Control seat input state */
    public record SeatInputState(long keyBits, float mouseX, float mouseY, float yaw, float pitch,
        float worldYaw, float worldPitch,
        int mouseButtons, float gpadLX, float gpadLY, float gpadRX, float gpadRY, float gpadLT, float gpadRT, long gpadButtons,
        float blockYaw, float attitudeYaw, float attitudePitch, float attitudeRoll, float forwardYaw, float forwardPitch,
        float accelX, float accelY, float accelZ,
        float velX, float velY, float velZ,
        float worldX, float worldY, float worldZ) {

        /** 原始摇杆量 → 归一摇杆（-1..1）的缩放契约：备制方与消费方共用此值。
         *  满偏约 3°/tick (60°/s)，匹配旧版 dx*0.05 手感。
         *  Scaling contract from raw stick deltas to normalised stick (-1..1): the preparer
         *  (input handler) and the consumer (evaluator) share these; ~3°/tick at full
         *  deflection (~60°/s), matching the legacy dx*0.05 feel. */
        public static final float JOYSTICK_SCALE = 1.0f / 3.0f;
        /** 绝对位移模式的每 tick 累积系数（比增量缓和，避免过冲）。 / absolute-mode
         *  per-tick accumulation scale, gentler than incremental to avoid overshoot. */
        public static final float ABS_SCALE = 1.0f / 6.0f;

        public SeatInputState(long keyBits, float mouseX, float mouseY, float yaw, float pitch) {
            this(keyBits, mouseX, mouseY, yaw, pitch, yaw, pitch, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);
        }
    }

    public List<OutputResult> evaluate(List<InputSource> inputs, Map<Integer, Float> pidState, float dt) {
        return evaluate(inputs, pidState, dt, new SeatInputState(0, 0, 0, 0, 0),
            new HashMap<>(), new HashMap<>(), new HashMap<>());
    }

    /** 4 参 SeatInput 档已与全状态档合一（2026-10-31 拍板）：一律走 evalExt 全状态路径，
     *  七类时序/状态节点（DELAY/LATCH/GATE/T_FLIPFLOP/PULSE_EXTEND/LOOP/FUSE）随
     *  {@code TimingEval.evalState} 真正工作，§三-4 的静默空转怪癖随之熄灭。本重载随调用
     *  提供弃置三表（与 3 参重载同形）——跨 tick 的时序状态请传表（宿主经 runtimeState
     *  三表）或用带表重载。
     *  The 4-arg SeatInput form is unified with the full-state tier (2026-10-31 ruling):
     *  every call runs the evalExt full-state path, so the seven timing/state types
     *  (DELAY/LATCH/GATE/T_FLIPFLOP/PULSE_EXTEND/LOOP/FUSE) actually run via
     *  {@code TimingEval.evalState} and the §三-4 silently-idling quirk is gone. This
     *  overload supplies throwaway tables (same shape as the 3-arg form) — for cross-tick
     *  timing state, pass the maps (hosts ride runtimeState's tables) or use a
     *  table-taking overload. */
    public List<OutputResult> evaluate(List<InputSource> inputs, Map<Integer, Float> pidState, float dt, SeatInputState seat) {
        return evaluate(inputs, pidState, dt, seat, new HashMap<>(), new HashMap<>(), new HashMap<>());
    }

    /** 获取当前输出映射表（供显示区域等外部查询输入值）。
     *  Get the current output map (for external queries of input values, e.g. display area). */
    public Map<Integer, float[]> getCurrentOutputs() { return ctx.outputs; }

    /** 创建当前评估输出的不可变快照（服务端→客户端同步）。
     *  合并主图输出 + 所有子图（ENCAPSULATION）输出和 debugTime，使客户端中的 DEBUG_PROBE /
     *  DEBUG_SIGNAL_GEN 能够在封装内部正常工作。
     *  Create an immutable snapshot of the current evaluation outputs (server → client sync).
     *  Merges main graph outputs + all sub-graph (ENCAPSULATION) outputs and debugTimes so that
     *  DEBUG_PROBE / DEBUG_SIGNAL_GEN works inside encapsulation on the client. */
    public EvalSnapshot captureSnapshot() {
        Map<Integer, Map<Integer, float[]>> subOutputs;
        Map<Integer, Map<Integer, Float>> subDebugTimes;
        if (ctx.subEvaluators.isEmpty()) {
            subOutputs = java.util.Collections.emptyMap();
            subDebugTimes = java.util.Collections.emptyMap();
        } else {
            subOutputs = new HashMap<>(ctx.subEvaluators.size());
            subDebugTimes = new HashMap<>(ctx.subEvaluators.size());
            for (var entry : ctx.subEvaluators.entrySet()) {
                int encapId = entry.getKey();
                GraphEvaluator subEval = entry.getValue();
                if (!subEval.ctx.outputs.isEmpty()) {
                    Map<Integer, float[]> copy = new HashMap<>(subEval.ctx.outputs.size());
                    for (var oe : subEval.ctx.outputs.entrySet()) {
                        copy.put(oe.getKey(), oe.getValue().clone());
                    }
                    subOutputs.put(encapId, copy);
                    subEval.ctx.outputs.clear(); // 清除以避免删除节点的残留 id 堆积 / clear to prevent stale deleted-node IDs
                }
                if (!subEval.ctx.debugTime.isEmpty()) {
                    subDebugTimes.put(encapId, new HashMap<>(subEval.ctx.debugTime));
                    // 注意：不清除 subEval.debugTime — 它是跨 tick 累积的相位状态，
                    // DEBUG_SIGNAL_GEN 依赖它推进频率。残留条目仅在被删除节点上泄漏一个 float。
                    // Note: do NOT clear subEval.debugTime — it is phase state that
                    // accumulates across ticks; DEBUG_SIGNAL_GEN depends on it to advance.
                }
            }
        }
        // 刀5:FORMULA spread 渲染态(无数值,进度条用)/ knife 5: spread render state (bar only, no value)
        Map<Integer, Float> spreads = null;
        for (GraphNode n : ctx.graph.nodes) {
            if (n.formulaSpreadProgress != 0f) {
                if (spreads == null) spreads = new HashMap<>();
                spreads.put(n.id, n.formulaSpreadProgress);
            }
        }
        return EvalSnapshot.capture(ctx.outputs, ctx.debugTime, subOutputs, subDebugTimes, spreads);
    }

    /** 读取任意节点某引脚的计算结果（供外部查询）。
     *  Read the computed result of any node's pin (for external queries). */
    public float getNodeOutput(int nodeId, int pinIndex) {
        float[] out = ctx.outputs.get(nodeId);
        return out != null && pinIndex < out.length ? out[pinIndex] : 0;
    }

    /** 读取某节点某输入引脚的值（用于延时节点入队）。
     *  Read the value at a node's input pin (used for delay node enqueue). */
    public float getNodeInput(int nodeId, int pinIndex) {
        return ctx.graph.getInputValue(nodeId, pinIndex, ctx.outputs);
    }

    /** 带扩展状态的评估（时序节点用）。
     *  Evaluate with extended state (for sequential/timing nodes). */
    public List<OutputResult> evaluate(List<InputSource> inputs, Map<Integer, Float> pidState, float dt,
                                        Map<Integer, java.util.ArrayDeque<Float>> delayQueues,
                                        Map<Integer, Boolean> flipflopStates,
                                        Map<Integer, Integer> pulseTimers) {
        return evaluate(inputs, pidState, dt, new SeatInputState(0, 0, 0, 0, 0), delayQueues, flipflopStates, pulseTimers);
    }

    public List<OutputResult> evaluate(List<InputSource> inputs, Map<Integer, Float> pidState, float dt,
                                        SeatInputState seat,
                                        Map<Integer, java.util.ArrayDeque<Float>> delayQueues,
                                        Map<Integer, Boolean> flipflopStates,
                                        Map<Integer, Integer> pulseTimers) {
        ctx.outputs.clear();
        ctx.payloadRefs.clear();
        // R3b 批量段协调器（§4.7-6）：每次 evaluate 调用一个实例；拓扑遍内逐步冲刷闸
        // （不可入段节点求值前冲刷）+ 遍终点冲刷。被段节点的 outputs 落表统一在段首
        // 时刻（冲刷内），eval() 尾部落表对被段节点跳过——精确等价证明的写侧。
        // R3b batch-segment coordinator (§4.7-6): one instance per evaluate() call; a
        // per-step flush gate (flush before a non-joinable node evaluates) + the
        // trailing flush. Staged nodes' outputs land at the segment-head flush.
        var batch = new FormulaBatchCoordinator(ctx);
        ctx.formulaBatch = batch;
        List<Integer> sorted = ctx.graph.getTopoOrder();
        for (int id : sorted) {
            GraphNode n = ctx.graph.findNode(id);
            if (n != null) {
                batch.flushBefore(n);
                evalExt(n, inputs, pidState, dt, seat, delayQueues, flipflopStates, pulseTimers);
            }
        }
        batch.flushAll();
        ctx.formulaBatch = null;
        ctx.batchStaged = null;
        List<OutputResult> res = new ArrayList<>();
        for (GraphNode n : ctx.graph.nodes) {
            if (n.type == NodeType.REDSTONE_OUT) {
                float v = ctx.graph.getInputValue(n.id, 0, ctx.outputs);
                res.add(new OutputResult(
                    n.itemParams.length > 0 ? n.itemParams[0] : ItemStack.EMPTY,
                    n.itemParams.length > 1 ? n.itemParams[1] : ItemStack.EMPTY,
                    Math.max(0, Math.min(15, Math.round(v)))));

            }
        }
        return res;
    }

    /** 通用参数引脚：连线值临时覆盖 node.params（evalExt 入口统一应用，eval 档随行消费）。
     *  Generic parameter pins: wired values temporarily override node.params
     *  (applied uniformly at the evalExt entry; the eval tier consumes them along).
     *  <p>参数引脚排在功能引脚之后；FORMULA 的 warm 参数无引脚（编辑区按钮，刀5 决策），
     *  不参与连线覆盖。注意：覆盖通过替换 node.params 实现，断开连线后原默认值需
     *  重新编辑才会恢复（与旧 eval() 行为一致）。</p>
     *  <p>Param pins come after the functional inputs; FORMULA's warm param has no pin
     *  (edit-panel button, knife-5 decision) and never participates. Note: the override
     *  replaces node.params, so after un-wiring the original default returns only when
     *  re-edited — same behavior as the old eval() path.</p>
     *
     * @param node 目标节点 / the target node
     * @return 是否发生了覆盖 / whether any wired override occurred
     */
    private boolean applyParamPinOverrides(GraphNode node) {
        int extraBase = node.functionalInputs();
        int extraCnt = node.type.editableParamCount();
        if (extraCnt > 0 && node.type != NodeType.FORMULA) {
            boolean hasOverride = false;
            float[] effParams = node.params;
            for (int pi = 0; pi < extraCnt; pi++) {
                if (ctx.graph.hasInputConnection(node.id, extraBase + pi)) {
                    if (!hasOverride) { effParams = node.params.clone(); hasOverride = true; }
                    if (pi < effParams.length) effParams[pi] = ctx.graph.getInputValue(node.id, extraBase + pi, ctx.outputs);
                }
            }
            if (hasOverride) node.params = effParams;
            return hasOverride;
        }
        return false;
    }

    void evalExt(GraphNode node, List<InputSource> inputs, Map<Integer, Float> pidState, float dt,
                         SeatInputState seat,
                         Map<Integer, java.util.ArrayDeque<Float>> delayQueues,
                         Map<Integer, Boolean> flipflopStates,
                         Map<Integer, Integer> pulseTimers) {
        // 主图与封装共用入口，缺席节点不进分派、计时或状态更新。
        // Shared by root and nested graphs. Skip dispatch, timing and state updates for placeholders.
        if (node.isPlaceholder()) return;
        // 通用参数引脚：连线值临时覆盖 node.params（时序节点同享；此前只应用于 eval()，
        // 导致 DELAY/PULSE_EXTEND/LOOP/FUSE 等时序节点的参数引脚连线无效）
        // Generic parameter pins: wired values temporarily override node.params (shared with
        // eval(); previously only applied in eval(), so wiring the param pins of sequential
        // nodes like DELAY/PULSE_EXTEND/LOOP/FUSE had no effect)
        float[] origParams = node.params;
        applyParamPinOverrides(node);
        // 每调用/每节点槽落位（阶段 0：只填充 context，case 体零改动）/ land the per-call /
        // per-node slots (stage 0: fill the context only — case bodies untouched)
        ctx.node = node;
        ctx.o = node.outputValues;
        ctx.inputs = inputs;
        ctx.pidState = pidState;
        ctx.dt = dt;
        ctx.seat = seat;
        ctx.delayQueues = delayQueues;
        ctx.flipflopStates = flipflopStates;
        ctx.pulseTimers = pulseTimers;
        float[] o = ctx.o;
        // 观测埋点（批 E /cscperf；审查修复）：分派外圈全节点墙钟。原版住 eval() 内——
        // 七类时序/状态节点在本方法入口直转 TimingEval.evalState、永不落 eval()，对 EMA
        // 与 /cscperf 静默失明。上移到外圈后两条路径（default 落 eval 档 / 七类直转）
        // 都记账；参数恢复计入墙钟（两次赋值，ns 级），求值语义零改动。
        // Observation probe (batch E /cscperf; review fix): the dispatch outer ring's
        // per-node wall clock. It used to live inside eval() — the seven timing/state
        // types turn to TimingEval.evalState at this method's entry and never land there,
        // invisible to the EMA and /cscperf. From the outer ring both paths account
        // (default falls to eval / the seven turn directly); the param restore rides the
        // wall clock (two assignments, ns-grade), evaluation semantics untouched.
        long perfT0 = System.nanoTime();
        switch (node.type) {
            // 时序状态档（evalExt 七类，含 GATE）→ TimingEval.evalState（决策文档 §四）；
            // 其余类型落 eval() 档（SEQUENTIAL_ACC 的 ACCUMULATOR/INTEGRATOR 随行）。
            case DELAY, LATCH, GATE, T_FLIPFLOP, PULSE_EXTEND, LOOP, FUSE -> TimingEval.evalState(ctx);
            default -> { eval(node, inputs, pidState, dt, seat); node.params = origParams;
                recordNodeCost(node.id, System.nanoTime() - perfT0); return; }
        }
        node.params = origParams; // 恢复参数（可能被连线值临时覆盖）  /  Restore params (may have been temporarily overwritten by wired values)
        recordNodeCost(node.id, System.nanoTime() - perfT0);
        o = ctx.o;
        ctx.outputs.put(node.id, o.clone());
    }

    private void eval(GraphNode node, List<InputSource> inputs, Map<Integer, Float> pidState, float dt, SeatInputState seat) {
        // 每调用/每节点槽落位（阶段 0：只填充 context，case 体零改动）/ land the per-call /
        // per-node slots (stage 0: fill the context only — case bodies untouched)
        ctx.node = node;
        ctx.o = node.outputValues;
        ctx.inputs = inputs;
        ctx.pidState = pidState;
        ctx.dt = dt;
        ctx.seat = seat;

        // 参数引脚覆盖由调用方（evalExt）负责，本方法只消费
        // node.params（连线覆盖已在进入前应用，返回后由调用方恢复）。
        // Param-pin overrides are applied by the caller (evalExt); this method only
        // consumes node.params — wired overrides are active on entry and restored by
        // the caller on return.
        // 分派骨架（决策文档 §四）：按 NodeCategory 分派到分类处理器；覆盖校验启动即炸
        //（NodeCategory 静态块），分派必然穷尽；刻意无 default（形态不变）。
        // 档位合一（2026-10-31 拍板，§三-4 怪癖随之熄灭）：本方法只作为 evalExt 的
        // 落档分派被调用——GATE 等七类时序/状态节点在 evalExt 入口即转
        // TimingEval.evalState，不再落到这里。FormulaEval 仍无 GATE case（GATE 不再
        // 走 FormulaEval）；TimingEval.eval 仍只有 ACCUMULATOR/INTEGRATOR。
        // Dispatch skeleton (decision doc §四): dispatch on NodeCategory to the
        // category handlers; the coverage check explodes at class-init
        // (NodeCategory's static block) so the dispatch is necessarily exhaustive;
        // deliberately no default (shape unchanged). Tier unification (2026-10-31
        // ruling, the §三-4 quirk extinguished with it): this method is only called
        // as evalExt's fall-through dispatch — the seven timing/state types are
        // routed to TimingEval.evalState at the evalExt entry and never land here.
        // FormulaEval still lacks GATE (GATE no longer routes to FormulaEval);
        // TimingEval.eval still implements only ACCUMULATOR/INTEGRATOR.
        switch (NodeCategory.of(node.type)) {
            case MATH_BASIC, MATH_ADVANCED, TRIG, LOGIC, CONTROL -> FormulaEval.eval(ctx);
            case SEQUENTIAL_ACC, SEQUENTIAL_STATE -> TimingEval.eval(ctx);
            case GEARBOX, TRANSMISSION, SPEED, KINETIC -> MotionEval.eval(ctx);
            case VALUES, OUTPUT -> BusEval.eval(ctx);
            case AUDIO -> AudioEval.eval(ctx);
            case VECTOR -> Vec3Eval.eval(ctx);
            case INPUT_CTRL, INPUT_VIEW, INPUT_MOTION, INPUT_POSE -> InputEval.eval(ctx);
            case RADAR -> RadarEval.eval(ctx);
            case DISPLAY -> DisplayEval.eval(ctx);
            case DEBUG -> DebugEval.eval(ctx);
            case STRUCTURE -> EncapEval.eval(ctx);
            // CUSTOM（公开 API 波 1）：动态注册表分派 —— 处理器内自查 schema/行为，
            // 缺席即降级空转（fail-closed）。
            // CUSTOM (public-API wave 1): dispatched into the dynamic registry — the
            // handler resolves schema/behavior itself and idles when absent (fail-closed).
            case CUSTOM -> CustomNodeEval.eval(ctx);
        }
        // 尾部记账直读 ctx.o（处理器结尾以 ctx.o = o 回写重建数组随行——FORMULA /
        // BUS_IN / ENCAPSULATION 的 o = new float[...]; node.outputValues = o; 均在
        // 处理器内成对完成并回写）。与旧口径 outputs.put(node.id, o.clone()) 逐位一致。
        // Tail bookkeeping reads ctx.o (handlers end with ctx.o = o so rebuilt arrays
        // ride along — FORMULA / BUS_IN / ENCAPSULATION's paired
        // o = new float[...]; node.outputValues = o; all complete inside their handlers).
        // Bit-identical to the old outputs.put(node.id, o.clone()).
        // R3b:被段节点的落表由批量冲刷统一执行（段首一次写）——eval() 尾部落表跳过。
        // R3b: a staged node's put rides the batch flush (one segment-head write).
        if (ctx.batchStaged == node) {
            ctx.batchStaged = null;
        } else {
            ctx.outputs.put(node.id, ctx.o.clone());
        }
    }

    /** 每节点求值耗时 EMA（观测面，批 E）：节点 id → 指数滑动平均 ns（首样播种，
     *  之后 7/8 旧 + 1/8 新）。随求值器生命周期存亡——图编辑触发重建时整表换血（含已删
     *  节点的陈旧键），无持久化无跨 tick 泄漏面。封装子求值器各持己表（/cscperf v1 只读
     *  顶层图）。存储 = 节点 id → long 的原始类型开放寻址表（条目『观测面 evaluatorView
     *  交出活求值器 + 探针每 tick 装箱』②：原 HashMap&lt;Integer,Long&gt; 每节点每 tick 装箱
     *  一个新 Long——EMA 纳秒值远超 Long 缓存区间、id 超 127 时键同样装箱；原始表消掉
     *  每 tick 分配，装箱只在只读快照物化时发生、频率是指令/UI 面）。
     *  / Per-node evaluation-cost EMA (the observability face, batch E): keyed by node
     *  id, an exponential moving average in ns (first sample seeds; afterwards 7/8 old
     *  + 1/8 new). Lives and dies with the evaluator — a graph edit rebuilds it
     *  wholesale (stale keys of deleted nodes go with it), nothing persists and nothing
     *  leaks across ticks. Encapsulation sub-evaluators keep their own tables (/cscperf
     *  v1 reads the top-level graph only). Storage = a primitive open-addressed
     *  id → long table (register entry "evaluatorView hands out the live evaluator +
     *  per-tick probe boxing", part 2: the old HashMap&lt;Integer,Long&gt; boxed a fresh Long
     *  per node per tick — EMA ns values far exceed the Long cache range, and ids above
     *  127 box the key too; the primitive table removes the per-tick allocation, boxing
     *  happens only when the read-only snapshot materializes at command/UI frequency). */
    private final NodeCostTable nodeCostNs = new NodeCostTable();

    private void recordNodeCost(int nodeId, long ns) {
        long prev = nodeCostNs.get(nodeId);
        nodeCostNs.put(nodeId, prev == 0 ? ns : (prev * 7 + ns) / 8);
    }

    /** 耗时表只读快照（观测面消费口；标签解析走 {@link #nodeLabel(int)}）。按需物化
     *  ——装箱成本落在指令/UI 调用频率上，不在每 tick 热路径。
     *  <p>A read-only snapshot of the cost table (the observation consumer; label
     *  resolution goes through {@link #nodeLabel(int)}). Materialized on demand — the
     *  boxing cost lands on command/UI frequency, not the per-tick hot path.</p> */
    @Override
    public Map<Integer, Long> nodeCostNsView() {
        var snapshot = new HashMap<Integer, Long>(Math.max(4, nodeCostNs.size() * 2));
        nodeCostNs.collect(snapshot);
        return java.util.Collections.unmodifiableMap(snapshot);
    }

    /** 节点标识解析（观测面窄口）：CUSTOM 节点 = customId（modid:节点 id），内建节点 =
     *  类型 id；解析不到（图里已删的陈旧键）= "?"。与旧 formatPerfSummary 的
     *  graph.findNode 标签口径逐字一致。
     *  <p>Node identity resolution (the narrow observation port): CUSTOM nodes carry
     *  their customId (modid:node id), built-ins the type id; unresolvable ids (stale
     *  keys of deleted nodes) resolve to "?". Verbatim the old formatPerfSummary's
     *  graph.findNode label contract.</p> */
    @Override
    public String nodeLabel(int nodeId) {
        GraphNode node = ctx.graph.findNode(nodeId);
        if (node == null) return "?";
        if (node.isPlaceholder()) return node.placeholderTypeId();
        return node.type == NodeType.CUSTOM ? node.customId : node.type.id;
    }

    /** 节点 id → EMA ns 的原始类型开放寻址表：线性探查、装载因子 ≤ 1/2、无删除
     *  （陈旧键随求值器整表换血一并丢弃，与旧 HashMap 语义一致）。节点 id 自 1 起
     *  （{@code NodeGraph.nextNodeId = 1}），0 即空槽哨兵，无需占用位图。
     *  <p>The primitive open-addressed id → EMA-ns table: linear probing, load factor
     *  ≤ 1/2, no removal (stale keys ride until the evaluator's wholesale rebuild —
     *  the old HashMap's semantics verbatim). Node ids start at 1
     *  ({@code NodeGraph.nextNodeId = 1}), so 0 is the empty-slot sentinel and no
     *  occupancy bitmap is needed.</p> */
    static final class NodeCostTable {
        private int[] keys = new int[16];
        private long[] vals = new long[16];
        private int size;

        int size() { return size; }

        long get(int id) {
            int mask = keys.length - 1;
            int i = index(id, mask);
            while (keys[i] != 0) {
                if (keys[i] == id) return vals[i];
                i = (i + 1) & mask;
            }
            return 0L;
        }

        void put(int id, long v) {
            if ((size + 1) * 2 > keys.length) grow();
            int mask = keys.length - 1;
            int i = index(id, mask);
            while (keys[i] != 0 && keys[i] != id) i = (i + 1) & mask;
            if (keys[i] == 0) { keys[i] = id; size++; }
            vals[i] = v;
        }

        /** 物化装箱快照（观测面调用频率）。/ Materialize the boxed snapshot (observation-face frequency). */
        void collect(Map<Integer, Long> out) {
            for (int i = 0; i < keys.length; i++)
                if (keys[i] != 0) out.put(keys[i], vals[i]);
        }

        private void grow() {
            int[] ok = keys;
            long[] ov = vals;
            keys = new int[ok.length * 2];
            vals = new long[ov.length * 2];
            size = 0;
            for (int i = 0; i < ok.length; i++)
                if (ok[i] != 0) put(ok[i], ov[i]);
        }

        /** 乘法混合散布（顺序 id 直接取模会在表内连成长簇、拉长探查跑）。
         *  <p>Multiplicative mixing (sequential ids modulo the capacity form one long
         *  cluster and stretch the probe runs).</p> */
        private static int index(int id, int mask) {
            int h = id * 0x9E3779B9;
            return (h ^ (h >>> 15)) & mask;
        }
    }

    public record InputSource(long freqKey, int signal) {}
    public record OutputResult(ItemStack freq1, ItemStack freq2, int signal) {}
}
