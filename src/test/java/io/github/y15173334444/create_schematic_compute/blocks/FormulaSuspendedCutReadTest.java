package io.github.y15173334444.create_schematic_compute.blocks;

import io.github.y15173334444.create_schematic_compute.graph.FormulaCompute;
import io.github.y15173334444.create_schematic_compute.graph.FormulaNative;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.PinType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 登记册条目 33.1 的专项锚（S5）：<b>FORMULA 挂起中（emit-on-done）的切边读</b>沿真实
 * {@code runPostPass} 走同一条快照路由分支。既定语义逐一按现状断言，不改语义：
 * <ul>
 *   <li>被切读者的 PRIVATE_IN 每 tick 经 {@code ChannelCuts.wrap} 的端口读「上一遍末快照」——挂起
 *       期间每一拍都如此（包装读时无状态，不随 carrier 冻结）。B 在拓扑序上<b>先于</b> A 求值，它读时
 *       的实时值本就等于上一遍末值，所以凡 B 参与的遍，遍前都把实时值拨成负哨兵：走快照得正的上遍
 *       值，走实时得 -99。</li>
 *   <li>FORMULA 挂起中 carrier 续存、<b>输出冻结</b>；输入变了走既定「严格冻结」（默认档）继续
 *       算挂起那一刻的输入快照，done 后才落新值。</li>
 *   <li>主图与 ENCAP 子图两种放置都压到，且每拍都断言 PRIVATE_IN 的实际读取（主图直读节点输出，
 *       子图经 {@code evaluator.captureSnapshot().getSub} 读子图输出表）。</li>
 * </ul>
 * <hr>
 * Register entry 33.1's dedicated anchor (S5): <b>a suspended FORMULA's (emit-on-done) cut
 * reads</b> ride the same snapshot-routing branch along the real {@code runPostPass}. Every
 * established semantic is asserted as-is, nothing changed:
 * <ul>
 *   <li>The cut reader's PRIVATE_IN reads "the previous pass's tail snapshot" through the
 *       {@code ChannelCuts.wrap} port every tick — on every tick of the suspension too (the
 *       wrapper is stateless per read, never frozen with the carrier). B evaluates <b>ahead of</b>
 *       A in the topological order, so the live value at its read equals the previous pass's value
 *       anyway; every pass B takes part in therefore dials the live value to the negative sentinel
 *       first: the snapshot read yields the positive previous value, a live read yields -99.</li>
 *   <li>A suspended FORMULA keeps its carrier and <b>freezes its outputs</b>; a changed input takes
 *       the established strict freeze (the default mode) and keeps computing the input snapshot of
 *       the suspending tick; the fresh value lands only once done.</li>
 *   <li>Both placements are covered, each asserting the PRIVATE_IN's actual read on every tick
 *       (the node output directly in the main graph; the sub-graph output table through
 *       {@code evaluator.captureSnapshot().getSub} inside ENCAP).</li>
 * </ul>
 */
@DisplayName("S5：FORMULA 挂起中（emit-on-done）的切边读走快照路由 / S5: a suspended FORMULA's cut reads ride the snapshot routing")
class FormulaSuspendedCutReadTest {

    private static final String CH_A = "chA";
    private static final String CH_B = "chB";

    /** 收敛型脚本（FormulaBudgetSpreadTest 同款）：v 指数趋近 target。
     *  The converging script (the FormulaBudgetSpreadTest one): v approaches target exponentially. */
    private static final String CONVERGE = "v = 0\nrepeat 100000 { v = v * 0.9 + target * 0.1 }\n@output v";

    /** A ↔ B 环：A 写 chA（读 chB），B 读 chA（写 chB）；切掉 (chA, A, B) → B 是 chA 的被切读者，只剩
     *  (chB, B, A) → 拓扑序 B 先于 A（HostEvalOrdinalTest 锁定）。B 读时 chA 的实时值恰等于上一遍末值，
     *  故凡 B 参与的遍，遍前都拨负哨兵（{@link HostEvalPassRig#poisonLive}）。
     *  The A ↔ B ring: A writes chA (reads chB), B reads chA (writes chB); with (chA, A, B) cut, B
     *  is chA's cut reader and only (chB, B, A) remains → the topological order runs B ahead of A
     *  (pinned by HostEvalOrdinalTest). When B reads, chA's live value equals the previous pass's,
     *  so every pass B takes part in dials the negative sentinel first
     *  ({@link HostEvalPassRig#poisonLive}). */
    private record Rig(HostEvalPassRig.FakeHost a, HostEvalPassRig.FakeHost b,
                       GraphNode aConst, GraphNode bReadsA, GraphNode formula, GraphNode emit) { }

    @BeforeEach @AfterEach
    void reset() { HostEvalPassRig.reset(); }

    /** 路径感知的挂起态视图（Java carrier / native 镜像两路同口径）。
     *  The path-aware suspension view (the Java carrier / native mirror, one view for both). */
    private static boolean suspended(GraphNode f) {
        return FormulaNative.AVAILABLE
            ? (f.formulaNativeStatus == 1 || f.formulaNativeStatus == 4)
            : (f.formulaCarrier != null && !f.formulaCarrier.done);
    }

    private static boolean done(GraphNode f) {
        return FormulaNative.AVAILABLE ? f.formulaNativeDone
            : (f.formulaCarrier != null && f.formulaCarrier.done);
    }

    private static Rig rig(boolean insideEncap) {
        var a = HostEvalPassRig.host(1, true);
        var ga = HostEvalPassRig.privateGraph(CH_A, 10f, CH_B);
        HostEvalPassRig.install(a, ga.g());

        var b = HostEvalPassRig.host(10, true);
        var gb = new NodeGraph();
        var k = gb.addNode(NodeType.CONST, 0, 100);
        k.params[0] = 7f;
        var o = gb.addNode(NodeType.PRIVATE_OUT, 100, 100);
        o.signalName = CH_B;
        gb.addConnection(k.id, 0, o.id, 0);

        GraphNode pin, f, emit;
        if (insideEncap) {
            var encap = gb.addNode(NodeType.ENCAPSULATION, 0, 0);
            var sub = new NodeGraph();
            pin = sub.addNode(NodeType.PRIVATE_IN, 0, 0);
            pin.signalName = CH_A;
            pin.bandTypes = new java.util.ArrayList<>(List.of(PinType.FLOAT));   // 本地声明，连线闸放行 / declared locally, the wire gate admits
            f = sub.addNode(NodeType.FORMULA, 200, 0);
            f.formula = CONVERGE;
            assertTrue(sub.addConnection(pin.id, 0, f.id, 0), "子图 PRIVATE_IN → FORMULA 必须接上 / the sub-graph wire must land");
            var so = sub.addNode(NodeType.ENCAP_OUTPUT, 400, 0);
            assertTrue(sub.addConnection(f.id, 0, so.id, 0), "子图 FORMULA → ENCAP_OUTPUT 必须接上 / the sub-graph wire must land");
            encap.subGraph = sub;
            emit = encap;
        } else {
            pin = gb.addNode(NodeType.PRIVATE_IN, 200, 0);
            pin.signalName = CH_A;
            pin.bandTypes = new java.util.ArrayList<>(List.of(PinType.FLOAT));   // 本地声明，连线闸放行 / declared locally, the wire gate admits
            f = gb.addNode(NodeType.FORMULA, 300, 0);
            f.formula = CONVERGE;
            assertTrue(gb.addConnection(pin.id, 0, f.id, 0), "PRIVATE_IN → FORMULA 必须接上 / the wire must land");
            emit = f;
        }
        HostEvalPassRig.install(b, gb);
        return new Rig(a, b, ga.k(), pin, f, emit);
    }

    /** 一个服务端 tick：A 写 aWrites、两宿主登记、真实 Post 求值遍。
     *  One server tick: A writes aWrites, both hosts arm, the real Post pass runs. */
    private static void tick(Rig r, float aWrites) {
        r.aConst().params[0] = aWrites;
        HostEvalPassRig.arm(r.a());
        HostEvalPassRig.arm(r.b());
        HostEvalPassRig.postPass();
    }

    /** B 的 PRIVATE_IN(chA) 本遍实际读到的值：主图直读节点输出；ENCAP 子图经求值快照的子图输出表
     *  （{@code captureSnapshot} 只清子求值器的 outputs，主图 outputs 是防御性拷贝）。
     *  What B's PRIVATE_IN(chA) actually read this pass: the node output directly in the main
     *  graph; inside ENCAP, the sub-graph output table of the evaluation snapshot
     *  ({@code captureSnapshot} only clears the sub-evaluator's outputs; the main outputs are a
     *  defensive copy). */
    private static float readPort(Rig r) {
        if (r.emit().type == NodeType.ENCAPSULATION)
            return r.b().evaluator.captureSnapshot().getSub(r.emit().id, r.bReadsA().id, 0);
        return HostEvalPassRig.out(r.b(), r.bReadsA());
    }

    /** S5 情景本体（两种放置共用）：凡 B 参与的遍，遍前都把 chA 的实时值拨成负哨兵——B 先于 A 求值，
     *  不拨负的话它读到的实时值恰等于上一遍末快照，快照路由与裸端口分不开。
     *  The S5 scenario body (shared by both placements): every pass B takes part in first dials
     *  chA's live value to the negative sentinel — B evaluates ahead of A, so otherwise the live
     *  value it reads equals the previous pass's snapshot and snapshot routing is indistinguishable
     *  from the bare port. */
    private static void runScenario(Rig r) {
        // 第 1 遍：B 尚未登记（只 A 求值）→ A 写 chA=10，遍末快照 chA=10（正）。
        // Pass 1: B not armed yet (A alone evaluates) → A writes chA=10, the pass-tail snapshot
        // chA=10 (positive).
        r.aConst().params[0] = 10f;
        HostEvalPassRig.arm(r.a());
        HostEvalPassRig.postPass();
        assertEquals(10f, HostEvalPassRig.live(CH_A), 1e-4f);

        // 第 2 遍：压低 slice（FormulaBudgetSpreadTest 同款手法）；遍前拨负 → A 写 20；B 的被切读取
        // 上一遍末快照 10（实时哨兵 -99 不可见）→ FORMULA 以 target=10 冷启动并挂起，输出冻结。
        // Pass 2: tiny slice (the FormulaBudgetSpreadTest idiom); the live value is dialed negative
        // before the pass → A writes 20; B's cut read takes the previous pass-tail snapshot 10 (the
        // live sentinel -99 is invisible) → the FORMULA cold-starts with target=10 and suspends,
        // outputs frozen.
        FormulaCompute.beginTick();
        for (int i = 0; i < 200; i++) FormulaCompute.reportYield();
        poisonBeforePass(r);
        tick(r, 20f);
        assertEquals(20f, HostEvalPassRig.live(CH_A), 1e-4f,
            "A 在 B 之后照常写入 20 / A still writes 20 after B");
        assertEquals(10f, readPort(r), 1e-4f,
            "被切读 = 上一遍末快照 10（正），不是实时哨兵 -99 / the cut read = the previous pass-tail snapshot "
                + "10 (positive), not the live sentinel -99");
        assertTrue(suspended(r.formula()), "挂起中 / suspended");
        assertEquals(0f, HostEvalPassRig.out(r.b(), r.emit()), 1e-4f,
            "emit-on-done：挂起中输出冻结 / emit-on-done: outputs frozen while suspended");

        // 挂起期间每 tick：遍前拨负；被切读 = 上一遍末快照（正），实时哨兵不可见；A 在 B 之后照常写入；
        // 输出持续冻结。
        // Every tick of the suspension: dial negative before the pass; the cut read = the previous
        // pass's snapshot (positive), the live sentinel invisible; A still writes after B; the
        // output stays frozen.
        boolean reached = false;
        for (int t = 3; t < 120; t++) {
            float aWrites = 10f * t;                  // 30, 40, 50 …
            poisonBeforePass(r);
            tick(r, aWrites);
            assertEquals(aWrites, HostEvalPassRig.live(CH_A), 1e-4f,
                "tick " + t + "：A 在 B 之后照常写入 / A still writes after B");
            assertEquals(aWrites - 10f, readPort(r), 1e-4f,
                "tick " + t + "：挂起中被切读仍是上一遍末快照（正），不是实时哨兵 / the suspended cut read still "
                    + "equals the previous pass's snapshot (positive), not the live sentinel");
            if (done(r.formula())) { reached = true; break; }
            assertTrue(suspended(r.formula()), "tick " + t + "：仍在挂起推进 / still spreading");
            assertEquals(0f, HostEvalPassRig.out(r.b(), r.emit()), 1e-4f,
                "tick " + t + "：emit-on-done，done 前输出冻结 / outputs frozen before done");
        }
        assertTrue(reached, "挂起的 FORMULA 应在正常 slice 下推进到 done / the suspended FORMULA should reach done under the normal slice");
        // 严格冻结（默认档）：算完的是挂起那一刻的输入快照——被切读给的 10，而非任何后续实时值。
        // Strict freeze (the default mode): the completed solution is for the input snapshot of the
        // suspending tick — the 10 the cut read gave, never any later live value.
        assertEquals(10f, HostEvalPassRig.out(r.b(), r.emit()), 0.01f,
            "done 后落的是快照输入 10 的解 / once done, the emitted solution is for the snapshot input 10");
    }

    /** 遍前拨负并核实：chA 的实时值 = 负哨兵（上一遍末快照仍是 A 写的正值，不受影响）。
     *  Dial negative before the pass and check it: chA's live value = the negative sentinel (the
     *  previous pass-tail snapshot still holds A's positive value, untouched). */
    private static void poisonBeforePass(Rig r) {
        HostEvalPassRig.poisonLive(CH_A);
        assertEquals(HostEvalPassRig.POISON, HostEvalPassRig.live(CH_A), 1e-4f,
            "遍前实时值 = 负哨兵 / the live value before the pass = the negative sentinel");
    }

    @Test
    @DisplayName("主图：挂起中每 tick 的被切读取上一遍末快照（正），不读遍前拨负的实时值；输出冻结到 done，done 落快照输入的解")
    void mainGraphSuspendedFormulaRidesTheSnapshotRouting() {
        runScenario(rig(false));
    }

    @Test
    @DisplayName("ENCAP 子图：子求值器续同一读口，挂起中每 tick 的切边读走快照（正），不读负哨兵；done 落快照输入的解")
    void encapSuspendedFormulaRidesTheSnapshotRouting() {
        runScenario(rig(true));
    }
}
