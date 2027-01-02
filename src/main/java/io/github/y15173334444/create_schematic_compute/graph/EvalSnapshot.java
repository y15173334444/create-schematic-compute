package io.github.y15173334444.create_schematic_compute.graph;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * 图评估结果的不可变快照。
 * Immutable snapshot of a graph evaluation result.
 *
 * <p>在服务端每次调用 {@link GraphEvaluator#evaluate} 后创建。快照通过
 * {@code ClientboundGraphEvalPacket} 广播给追踪客户端，因此客户端永远不需要
 * 运行自己的 {@link GraphEvaluator}。
 * Created on the server after each call to {@link GraphEvaluator#evaluate}.
 * The snapshot is broadcast to tracking clients via {@code ClientboundGraphEvalPacket}
 * so the client never needs to run its own {@link GraphEvaluator}.</p>
 *
 * <p>此方案替代了之前的架构 — 在该架构中客户端每帧创建本地 GraphEvaluator 并调用
 * evaluate()，而该方法从静态 {@code SignalBus} 读取数据，但 SignalBus 在客户端
 * 始终为空，导致 PRIVATE_IN 和 BUS_IN 始终返回 0。
 * This replaces the previous architecture where the client created a local
 * GraphEvaluator and called evaluate() every frame — which read from the
 * static {@code SignalBus} that is always empty on the client,
 * causing PRIVATE_IN and BUS_IN to always return 0.</p>
 */
public record EvalSnapshot(Map<Integer, float[]> outputs, Map<Integer, Float> debugTimes,
                           Map<Integer, Map<Integer, float[]>> subOutputs,
                           Map<Integer, Map<Integer, Float>> subDebugTimes,
                           Map<Integer, Float> formulaSpreads,
                           Map<Integer, Map<Integer, Float>> subFormulaSpreads) {

    /** 兼容未提供子图公式进度的调用方。 / Retain callers without child formula progress. */
    public EvalSnapshot(Map<Integer, float[]> outputs, Map<Integer, Float> debugTimes,
                        Map<Integer, Map<Integer, float[]>> subOutputs,
                        Map<Integer, Map<Integer, Float>> subDebugTimes,
                        Map<Integer, Float> formulaSpreads) {
        this(outputs, debugTimes, subOutputs, subDebugTimes, formulaSpreads, Map.of());
    }

    public static final EvalSnapshot EMPTY = new EvalSnapshot(
        Collections.emptyMap(), Collections.emptyMap(), Collections.emptyMap(), Collections.emptyMap(),
        Collections.emptyMap());

    /** 从此快照中读取单个输出值（不存在时返回 0）。
     *  Read a single output value from this snapshot (0 if not present). */
    public float get(int nodeId, int pinIndex) {
        float[] out = outputs.get(nodeId);
        if (out == null || pinIndex < 0 || pinIndex >= out.length) return 0;
        return out[pinIndex];
    }

    /** 将服务端快照投影为当前画布的本地节点编号。任何缺失项都不借用主图数据。
     *  Expose server readings by local canvas ID. Missing entries never fall back to the root. */
    public EvalSnapshot forOwner(int owner) {
        if (owner == -1) return this;
        var values = subOutputs.getOrDefault(owner, Map.of());
        var times = subDebugTimes.getOrDefault(owner, Map.of());
        var spreads = subFormulaSpreads.getOrDefault(owner, Map.of());
        if (values.isEmpty() && times.isEmpty() && spreads.isEmpty()) return EMPTY;
        return new EvalSnapshot(values, times, Map.of(), Map.of(), spreads);
    }

    /** 按节点所属图同时选择接线与快照。缺少子图数据时返回零，不能借用主图同号输出。
     *  Read wiring and outputs in the same scope. Missing child data never falls back to a root ID. */
    public float input(NodeGraph root, ScopedNode target, int pinIndex) {
        int owner = target.ownerNodeId();
        NodeGraph graph = ScopedNode.graph(root, owner);
        if (graph == null) return 0;
        var values = owner == -1 ? outputs : subOutputs.get(owner);
        return values == null ? 0 : graph.getInputValue(target.node().id, pinIndex, values);
    }

    /** 从子图快照中读取单个输出值（不存在时返回 0）。
     *  encapId = 拥有该子图的 ENCAPSULATION 节点 ID。
     *  Read a single output value from a sub-graph snapshot (0 if not present).
     *  encapId = the ENCAPSULATION node ID that owns the sub-graph. */
    public float getSub(int encapId, int nodeId, int pinIndex) {
        Map<Integer, float[]> sub = subOutputs.get(encapId);
        if (sub == null) return 0;
        float[] out = sub.get(nodeId);
        if (out == null || pinIndex < 0 || pinIndex >= out.length) return 0;
        return out[pinIndex];
    }

    /** 从此快照中读取 DEBUG_SIGNAL_GEN 的当前 debugTime（不存在时返回 0）。
     *  Read the current debugTime for a DEBUG_SIGNAL_GEN node (0 if not present). */
    public float getDebugTime(int nodeId) {
        return debugTimes.getOrDefault(nodeId, 0f);
    }

    /** 从子图快照中读取 DEBUG_SIGNAL_GEN 的当前 debugTime（不存在时返回 0）。
     *  Read the current debugTime for a DEBUG_SIGNAL_GEN node in a sub-graph (0 if not present). */
    public float getSubDebugTime(int encapId, int nodeId) {
        Map<Integer, Float> sub = subDebugTimes.get(encapId);
        if (sub == null) return 0f;
        return sub.getOrDefault(nodeId, 0f);
    }

    /** 读取 FORMULA 节点的 spread 进度(0 = 无 spread;>0 = 进度;-1 = 不定)。刀5 渲染态。
     *  Read a FORMULA node's spread progress (0 = idle; >0 = progress; -1 = indeterminate). Knife 5 render state. */
    public float getFormulaSpread(int nodeId) {
        return formulaSpreads.getOrDefault(nodeId, 0f);
    }

    /** 语义内容深度比较（「变化才发」门控用）：逐条比较六个映射，float[] 按元素。
     *  <b>不是</b> record 的 equals——Map.equals 对 float[] 是引用相等，拿它当门控每刻都会
     *  判「变了」。null 对端 = 未发过（判变化）。
     *  Deep semantic comparison (for send-on-change gates): entry-by-entry over the six maps,
     *  element-by-element for float[]. NOT the record's equals — Map.equals compares float[]s by
     *  reference, which would read as "changed" on every tick. A null peer means "nothing sent
     *  yet" and counts as changed. */
    public boolean sameContent(EvalSnapshot o) {
        if (o == this) return true;
        if (o == null) return false;
        return mapsEqual(outputs, o.outputs)
            && debugTimes.equals(o.debugTimes)
            && subMapsEqual(subOutputs, o.subOutputs)
            && subDebugTimes.equals(o.subDebugTimes)
            && formulaSpreads.equals(o.formulaSpreads)
            && subFormulaSpreads.equals(o.subFormulaSpreads);
    }

    private static boolean mapsEqual(Map<Integer, float[]> a, Map<Integer, float[]> b) {
        if (a.size() != b.size()) return false;
        for (var e : a.entrySet()) {
            float[] bv = b.get(e.getKey());
            if (bv == null || !java.util.Arrays.equals(e.getValue(), bv)) return false;
        }
        return true;
    }

    private static boolean subMapsEqual(Map<Integer, Map<Integer, float[]>> a,
                                        Map<Integer, Map<Integer, float[]>> b) {
        if (a.size() != b.size()) return false;
        for (var e : a.entrySet()) {
            Map<Integer, float[]> inner = b.get(e.getKey());
            if (inner == null || !mapsEqual(e.getValue(), inner)) return false;
        }
        return true;
    }

    /** 输出映射的不可修改视图。 / Unmodifiable view of the output map. */
    @Override
    public Map<Integer, float[]> outputs() {
        return Collections.unmodifiableMap(outputs);
    }

    /** 子图输出映射的不可修改视图。 / Unmodifiable view of the sub-output map. */
    public Map<Integer, Map<Integer, float[]>> subOutputs() {
        return Collections.unmodifiableMap(subOutputs);
    }

    /** 子图 debugTime 映射的不可修改视图。 / Unmodifiable view of the sub-debugTime map. */
    public Map<Integer, Map<Integer, Float>> subDebugTimes() {
        return Collections.unmodifiableMap(subDebugTimes);
    }

    /** 从可变输出映射创建快照（防御性拷贝）。
     *  Create a snapshot from a mutable outputs map (defensive copy). */
    public static EvalSnapshot capture(Map<Integer, float[]> outputs, Map<Integer, Float> debugTimes,
                                        Map<Integer, Map<Integer, float[]>> subOutputs,
                                        Map<Integer, Map<Integer, Float>> subDebugTimes,
                                        Map<Integer, Float> formulaSpreads) {
        return capture(outputs, debugTimes, subOutputs, subDebugTimes, formulaSpreads, Map.of());
    }

    public static EvalSnapshot capture(Map<Integer, float[]> outputs, Map<Integer, Float> debugTimes,
                                        Map<Integer, Map<Integer, float[]>> subOutputs,
                                        Map<Integer, Map<Integer, Float>> subDebugTimes,
                                        Map<Integer, Float> formulaSpreads,
                                        Map<Integer, Map<Integer, Float>> subFormulaSpreads) {
        if (outputs.isEmpty() && (debugTimes == null || debugTimes.isEmpty())
            && (subOutputs == null || subOutputs.isEmpty())
            && (subDebugTimes == null || subDebugTimes.isEmpty())
            && (formulaSpreads == null || formulaSpreads.isEmpty())
            && (subFormulaSpreads == null || subFormulaSpreads.isEmpty())) return EMPTY;
        var copy = new HashMap<Integer, float[]>(outputs.size());
        for (var e : outputs.entrySet()) {
            copy.put(e.getKey(), e.getValue().clone());
        }
        var dtCopy = (debugTimes != null && !debugTimes.isEmpty())
            ? new HashMap<>(debugTimes) : Collections.<Integer, Float>emptyMap();
        Map<Integer, Map<Integer, float[]>> subCopy;
        if (subOutputs == null || subOutputs.isEmpty()) {
            subCopy = Collections.emptyMap();
        } else {
            subCopy = new HashMap<>(subOutputs.size());
            for (var entry : subOutputs.entrySet()) {
                Map<Integer, float[]> inner = new HashMap<>(entry.getValue().size());
                for (var ie : entry.getValue().entrySet()) {
                    inner.put(ie.getKey(), ie.getValue().clone());
                }
                subCopy.put(entry.getKey(), Collections.unmodifiableMap(inner));
            }
            subCopy = Collections.unmodifiableMap(subCopy);
        }
        Map<Integer, Float> spreadCopy = (formulaSpreads == null || formulaSpreads.isEmpty())
            ? Collections.<Integer, Float>emptyMap()
            : Collections.unmodifiableMap(new HashMap<>(formulaSpreads));
        return new EvalSnapshot(Collections.unmodifiableMap(copy), Collections.unmodifiableMap(dtCopy),
            subCopy, copySubFloats(subDebugTimes), spreadCopy, copySubFloats(subFormulaSpreads));
    }

    private static Map<Integer, Map<Integer, Float>> copySubFloats(Map<Integer, Map<Integer, Float>> source) {
        if (source == null || source.isEmpty()) return Map.of();
        var copy = new HashMap<Integer, Map<Integer, Float>>(source.size());
        source.forEach((owner, values) -> copy.put(owner, Map.copyOf(values)));
        return Collections.unmodifiableMap(copy);
    }
}
