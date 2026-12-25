package io.github.y15173334444.create_schematic_compute.graph;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 去重骑行同 tick 收敛回归(决策 §十一):同脚本同输入的重公式兄弟节点共享 spread——
 * leader 算完的 tick,骑手(命中 done 条目)同 tick 装 done,不再冷启动重跑整段
 * (旧形态 N 兄弟 = N 次全量 spread:136 tick 收敛的脚本两兄弟 352 tick、三兄弟跑不完;
 * 重 spread 期间照常 reportYield,虚增 N_heavy 摊薄真在跑的重节点)。
 * Dedup riding converges in the same tick (decision §十一): same-script same-input
 * heavy formula siblings share the spread — in the tick the leader finishes, riders
 * (hitting its done entry) install done state instead of cold-restarting a full
 * re-spread (the old shape was N siblings = N full spreads: a 136-tick script took
 * 352 ticks for two siblings and never finished three; each re-spread reported
 * yields, inflating N_heavy and diluting the slices of real workers).
 */
class FormulaDedupRideTest {

    /** 无输入的同键重脚本，首个 tick 的小份额不足以跑完。
     *  Same-key heavy script without inputs, too long for the first tick's tiny slice. */
    private static final String HEAVY =
        "v = 0.0\nrepeat 100000 { v = v * 0.9 + 0.1 }\n@output v";

    @AfterEach
    void tearDown() {
        FormulaCompute.clearAll();
    }

    private static boolean isDone(GraphNode f) {
        return FormulaNative.AVAILABLE
            ? f.formulaNativeDone
            : (f.formulaCarrier != null && f.formulaCarrier.done);
    }

    /** 构造同脚本节点，触发跨 tick 求值并记录各自的完成时刻。
     *  Force a spread across ticks and record when each same-script node finishes. */
    private static int[] doneTicks(int dup) {
        var graph = new NodeGraph();
        var nodes = new GraphNode[dup];
        for (int i = 0; i < dup; i++) {
            var f = graph.addNode(NodeType.FORMULA, i * 300, 0);
            f.formula = HEAVY;
            f.ensureScriptParsed();
            nodes[i] = f;
        }
        var ev = new GraphEvaluator(graph);
        int[] doneTick = new int[dup];
        // 只在首个 tick 模拟重负载。持续注入会把每轮份额压到约 15µs，
        // 使 400 tick 的上限变成对机器吞吐量的断言。后续轮次使用真实挂起数。
        // Force a tiny first slice only. Repeated injection turns the 400-tick bound
        // into a throughput test. Subsequent slices use the actual yield count.
        for (int i = 0; i < 200; i++) FormulaCompute.reportYield();
        for (int t = 1; t <= 400; t++) {
            FormulaCompute.beginTick();
            if (t > 1) {
                assertEquals(1, FormulaCompute.heavyYieldCountPrev(), "only the leader should yield");
            }
            ev.evaluate(List.of(), Map.of(), 0.05f, new GraphEvaluator.SeatInputState(0, 0, 0, 0, 0));
            assertEquals(dup - 1, FormulaCompute.dedupHits(), "every sibling should reuse the leader's entry");
            boolean allDone = true;
            for (int i = 0; i < dup; i++) {
                if (t == 1) assertFalse(isDone(nodes[i]), "the first slice must leave work to resume");
                if (doneTick[i] == 0 && isDone(nodes[i])) doneTick[i] = t;
                if (doneTick[i] == 0) allDone = false;
                // 收敛后输出必须一致(纯函数同键同解;不动点 v = 0.9v + 0.1 → 1)。
                if (doneTick[i] != 0) {
                    assertEquals(1f, ev.getNodeOutput(nodes[i].id, 0), 0.01f,
                        "converged siblings agree on the pure-function result");
                }
            }
            if (allDone) return doneTick;
        }
        fail("siblings did not converge within 400 ticks: " + java.util.Arrays.toString(doneTick));
        return null;
    }

    @Test
    @DisplayName("two same-key heavy siblings converge in the leader's done tick (no re-spread)")
    void twoSiblingsConvergeSameTick() {
        int[] t = doneTicks(2);
        assertEquals(t[0], t[1], "rider must install done in the leader's done tick, not re-spread");
    }

    @Test
    @DisplayName("three same-key heavy siblings all converge together")
    void threeSiblingsConvergeSameTick() {
        int[] t = doneTicks(3);
        assertEquals(t[0], t[1], "rider 1 converges with the leader");
        assertEquals(t[0], t[2], "rider 2 converges with the leader");
    }
}
