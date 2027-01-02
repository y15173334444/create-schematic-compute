package io.github.y15173334444.create_schematic_compute.graph;

import java.util.HashMap;
import java.util.Map;

/** 结构域只在封装位置进入子图。输入先注入，输出在同一轮收集。
 *  Enter a child at its encapsulation's place in the topology. Inject, evaluate and collect in one pass. */
public final class EncapEval {

    private EncapEval() {}

    static void eval(EvalContext ctx) {
        GraphNode node = ctx.node;
        if (node.type != NodeType.ENCAPSULATION) return;
        NodeGraph graph = node.subGraph;
        var outputs = node.getSubNodes(NodeType.ENCAP_OUTPUT);
        ctx.o = node.outputValues = new float[outputs.size()];
        if (graph == null || graph.nodes.size() > NodeAdmission.MAX_NODES) {
            ctx.subEvaluators.remove(node.id);
            ctx.subGraphGenerations.remove(node.id);
            return;
        }

        var state = ctx.runtimeState != null ? ctx.runtimeState.getOrCreateSubState(node.id) : null;
        var subEval = childEvaluator(ctx, node, state);
        var child = subEval.ctx;
        // 主子图与兄弟图可同号。每轮仅在注入前清子表，快照和宿主保留整轮读取权。
        // Local ids can collide across graphs. Clear only before injection, never during host or snapshot reads.
        child.outputs.clear();
        child.payloadRefs.clear();
        var inputs = node.getSubNodes(NodeType.ENCAP_INPUT);
        for (int i = 0; i < inputs.size(); i++) {
            GraphNode input = inputs.get(i);
            // 父图输入缓存由完整 pinId 解析，i 与对应子节点 id 使用相同排序。
            // The parent cache resolves full pinIds. Index i and its child id use the same order.
            float value = transfer(input.encapType, ctx, node.id, i, child, input.id, 0);
            child.outputs.put(input.id, new float[]{value});
        }

        // 直接使用子图的权威时序表，避免旧副本覆盖手动设置的触发器。
        // Share child timing tables so stale copies cannot overwrite a manual trigger change.
        Map<Integer, Float> pid = state != null ? state.pidState : new HashMap<>();
        var delays = state != null ? state.delayQueues
            : ctx.subDelayQueues.computeIfAbsent(node.id, k -> new HashMap<>());
        var flips = state != null ? state.flipflopStates
            : ctx.subFlipflopStates.computeIfAbsent(node.id, k -> new HashMap<>());
        var pulses = state != null ? state.pulseTimers
            : ctx.subPulseTimers.computeIfAbsent(node.id, k -> new HashMap<>());
        for (int id : graph.getTopoOrder()) {
            var n = graph.findNode(id);
            if (n == null || n.type == NodeType.ENCAP_INPUT || n.type == NodeType.ENCAP_OUTPUT) continue;
            subEval.evalExt(n, ctx.inputs, pid, ctx.dt, ctx.seat, delays, flips, pulses);
        }
        for (int i = 0; i < outputs.size(); i++) {
            GraphNode output = outputs.get(i);
            ctx.o[i] = transfer(output.encapType, child, output.id, 0, ctx, node.id, i);
            child.outputs.put(output.id, new float[]{ctx.o[i]});
        }
    }

    private static GraphEvaluator childEvaluator(EvalContext ctx, GraphNode node, RuntimeState.SubState state) {
        var subEval = ctx.subEvaluators.get(node.id);
        var previous = ctx.subGraphGenerations.get(node.id);
        if (subEval == null || subEval.ctx.graph != node.subGraph
                || previous == null || previous != node.subGraph.graphGeneration) {
            if (subEval != null && state != null && subEval.ctx.runtimeState == state)
                subEval.saveDebugTimes(state);
            subEval = new GraphEvaluator(node.subGraph);
            subEval.ctx.ownerNodeId = node.id;
            ctx.subEvaluators.put(node.id, subEval);
            ctx.subGraphGenerations.put(node.id, node.subGraph.graphGeneration);
        }
        if (state != null && subEval.ctx.runtimeState != state) {
            state.pruneGraph(node.subGraph);
            subEval.ctx.debugTime.clear();
            subEval.restoreSubState(RuntimeState.subView(state));
        }
        // 父求值器的总线切边、音频时间戳及其它宿主端口均可逐 tick 变化。
        // The parent's bus cuts, audio timestamp and other host ports can all change between ticks.
        subEval.ctx.inheritPortsFrom(ctx);
        subEval.setCompletedNode(ctx.completedOwnerNodeId, ctx.completedNodeId);
        return subEval;
    }

    /** 从源图的输入脚传到另一图的输出脚。不可变音频引用原样传递，包括无事件的停止标记。
     *  Copy an input to the other graph's output. Pass immutable audio through intact, including empty STOPs. */
    private static float transfer(PinType type, EvalContext source, int nodeId, int pin,
                                  EvalContext target, int outputId, int outputPin) {
        if (type == PinType.FLOAT) return source.graph.getInputValue(nodeId, pin, source.outputs);
        PinPayload payload = switch (type) {
            case VEC3 -> source.graph.getInputVec3(nodeId, pin, source.payloadRefs);
            case AUDIO -> source.graph.getInputAudio(nodeId, pin, source.payloadRefs);
            default -> null;
        };
        if (payload != null) target.payloadRefs.put(EvalContext.payloadKey(outputId, outputPin), payload);
        return 0;
    }
}
