package io.github.y15173334444.create_schematic_compute.graph;

/** 雷达节点按所在图的键读取宿主分配。 / Read the host assignment by the scoped radar node key. */
public final class RadarEval {
    private RadarEval() {}

    static void eval(EvalContext ctx) {
        var t = ctx.radarPos == null ? null
            : ctx.targetLookup.get(ctx.radarPos, ScopedNode.key(ctx.ownerNodeId, ctx.node.id));
        // 复用的输出数组会保留上一轮数据。 / Reused output arrays retain last tick's values.
        if (t == null) {
            java.util.Arrays.fill(ctx.o, 0f);
            return;
        }
        ctx.o[0] = (float) t.x();
        ctx.o[1] = (float) t.y();
        ctx.o[2] = (float) t.z();
        ctx.o[3] = t.entityId();
        ctx.o[4] = t.distance();
    }
}
