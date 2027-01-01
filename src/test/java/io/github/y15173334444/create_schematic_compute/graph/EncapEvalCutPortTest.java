package io.github.y15173334444.create_schematic_compute.graph;

import io.github.y15173334444.create_schematic_compute.graph.TopoStats.ChannelCensus;
import io.github.y15173334444.create_schematic_compute.graph.TopoStats.HostId;
import io.github.y15173334444.create_schematic_compute.network.SignalBus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 登记册条目 33 的同源缺口：{@code EncapEval} 缓存的子求值器只在<b>初建</b>那一刻继承
 * {@code signalBus}，而父求值器每 tick 按<b>本 tick</b> 的切边计划重新接线
 * （{@code GraphHost.evalSegment} ⑨：先 {@code ChannelCuts.beginPass} 后 {@code wrap}——无切边
 * = 原端口、有切边 = 快照感知包装）。子图不变、无环 → 切边 → 撤环时，用实时值与快照值
 * <b>不同</b>的数据证明子图读口每 tick 跟随父求值器：同一子求值器实例（运行状态保留）、
 * 端口与父侧同一引用（不重复包装）。
 * <hr>
 * Register entry 33's same-family gap: {@code EncapEval}'s cached sub-evaluator inherits
 * {@code signalBus} only <b>at creation</b>, while the parent re-wires its port per tick from
 * <b>this tick's</b> cut plan ({@code GraphHost.evalSegment} ⑨: {@code ChannelCuts.beginPass}
 * before {@code wrap} — no cuts = the bare port, cuts = the snapshot-aware wrapper). With one
 * unchanged sub-graph going acyclic → cut → uncut, live and snapshot values deliberately
 * <b>differ</b> to prove the sub-graph's read port follows the parent every tick: the same
 * sub-evaluator instance (running state kept), the port the very same reference as the parent's
 * (no double wrapping).
 */
@DisplayName("EncapEval：缓存子求值器的信号端口每 tick 跟随父求值器 / EncapEval: the cached sub-evaluator's signal port follows the parent every tick")
class EncapEvalCutPortTest {

    private static final HostId HA = new HostId("csc_test:dim_a", 1, 2, 3);
    private static final HostId HB = new HostId("csc_test:dim_a", 10, 2, 3);
    private static final String CH_A = "chA";
    private static final String CH_B = "chB";

    @BeforeEach @AfterEach
    void resetFaces() {
        ChannelCuts.resetForTest();
        TopoStats.configureCollection(false);
        TopoStats.clearRegistry();
        TopoStats.clearCollection();
        SignalBus.clear();
    }

    private static void evaluate(GraphEvaluator ev, HostId host) {
        TopoStats.HostId prev = TopoStats.beginEvalContext(host);
        try {
            ev.evaluate(List.of(), Map.of(), 0.05f, new GraphEvaluator.SeatInputState(0, 0, 0, 0, 0));
        } finally {
            TopoStats.endEvalContext(prev);
        }
    }

    /** 父求值器按 GraphHost.evalSegment ⑨ 的生产次序接线并求值：先 beginPass（求值遍起点）
     *  后 wrap（求值段内）。
     *  Wire and evaluate the parent in GraphHost.evalSegment ⑨'s production order: beginPass
     *  (the pass head) before wrap (inside the segment). */
    private static void productionTick(CutEdgePlanner.CutPlan plan, GraphEvaluator ev, HostId host) {
        ChannelCuts.beginPass(plan);
        ev.setSignalBus(ChannelCuts.wrap(SignalBus.PORT));
        evaluate(ev, host);
    }

    @Test
    @DisplayName("无环 → 切边 → 撤环：子图读口逐 tick 跟随父端口（切边拍读快照 5 而非实时 9），同一子求值器实例")
    void cachedSubEvaluatorFollowsTheParentCutPortAcrossPlanChanges() {
        // 写者 A：CONST → PRIVATE_OUT(chA)。/ Writer A: CONST → PRIVATE_OUT(chA).
        var wg = new NodeGraph();
        var k = wg.addNode(NodeType.CONST, 0, 0);
        var po = wg.addNode(NodeType.PRIVATE_OUT, 100, 0);
        po.signalName = CH_A;
        wg.addConnection(k.id, 0, po.id, 0);
        var writer = new GraphEvaluator(wg);
        writer.setSignalBus(SignalBus.PORT);

        // 读者 B：ENCAPSULATION，子图 = PRIVATE_IN(chA) → ENCAP_OUTPUT。
        // Reader B: ENCAPSULATION, sub-graph = PRIVATE_IN(chA) → ENCAP_OUTPUT.
        var outer = new NodeGraph();
        var encap = outer.addNode(NodeType.ENCAPSULATION, 0, 0);
        var sub = new NodeGraph();
        var pin = sub.addNode(NodeType.PRIVATE_IN, 0, 0);
        pin.signalName = CH_A;
        // 本地声明频段类型：无头环境下频道定义读口未接线，灰引脚会被连线闸（pinDomainsMatch）
        // 静默拒接（PrivateReaderConnectTest 同款手法）。
        // Declare the band type locally: headless, the channel-definition read face is unwired and
        // a grey pin is silently refused by the wire gate (pinDomainsMatch) — the
        // PrivateReaderConnectTest idiom.
        pin.bandTypes = new java.util.ArrayList<>(List.of(PinType.FLOAT));
        var so = sub.addNode(NodeType.ENCAP_OUTPUT, 200, 0);
        assertTrue(sub.addConnection(pin.id, 0, so.id, 0), "PRIVATE_IN → ENCAP_OUTPUT 必须接上 / the wire must land");
        encap.subGraph = sub;
        var ev = new GraphEvaluator(outer);

        // A ↔ B 环 → 全序最小兜底切 (chA, A, B)：B 是 chA 的被切读者。
        // The A ↔ B ring → the total-order-minimum fallback cuts (chA, A, B): B is chA's cut reader.
        var m = new HashMap<HostId, ChannelCensus>();
        m.put(HA, new ChannelCensus(Set.of(CH_B), Set.of(CH_A)));
        m.put(HB, new ChannelCensus(Set.of(CH_A), Set.of(CH_B)));
        var cut = CutEdgePlanner.plan(TopoStats.buildHostGraph(m));
        assertEquals(1, cut.cutEdges().size());
        assertEquals(HB, cut.cutEdges().iterator().next().reader());

        // tick 1：无环（无切边）——wrap 原样返回裸端口，子求值器初建并继承裸端口；实时 5。
        // Tick 1: acyclic (no cuts) — wrap returns the bare port as-is, the sub-evaluator is
        // created and inherits the bare port; live 5.
        k.params[0] = 5f;
        evaluate(writer, HA);
        productionTick(CutEdgePlanner.CutPlan.EMPTY, ev, HB);
        assertEquals(5f, ev.getNodeOutput(encap.id, 0), 1e-4f, "tick1 子图读实时 5 / tick 1: the sub-graph reads live 5");
        var subEval = ev.ctx.subEvaluators.get(encap.id);
        assertNotNull(subEval, "子求值器已缓存 / the sub-evaluator is cached");

        // tick 2：切边出现——实时 9、上一 tick 末快照 5 → 子图读口必须读快照 5（而非实时 9）。
        // Tick 2: the cut appears — live 9, last tick's snapshot 5 → the sub-graph's read port must
        // read the snapshot 5 (not the live 9).
        k.params[0] = 9f;
        evaluate(writer, HA);
        ChannelCuts.installSnapshot(Map.of(CH_A, new ChannelCuts.CutSample(5f, null)));
        productionTick(cut, ev, HB);
        assertEquals(5f, ev.getNodeOutput(encap.id, 0), 1e-4f,
            "切边拍子图读 = 快照 5，而非实时 9 / on the cut tick the sub-graph reads the snapshot 5, not the live 9");
        assertSame(ev.ctx.signalBus, subEval.ctx.signalBus,
            "子求值器端口 = 父端口同一引用（父侧已按需包装，子侧不重复包装）/ the sub-evaluator's port is "
                + "the very reference of the parent's (the parent already wraps as needed, no double wrap)");

        // tick 3：撤环（无切边）——实时 13 → 子图读口回到实时 13；仍是同一子求值器实例。
        // Tick 3: the ring is gone (no cuts) — live 13 → the sub-graph's read port returns to the
        // live 13; still the same sub-evaluator instance.
        k.params[0] = 13f;
        evaluate(writer, HA);
        productionTick(CutEdgePlanner.CutPlan.EMPTY, ev, HB);
        assertEquals(13f, ev.getNodeOutput(encap.id, 0), 1e-4f, "撤环后子图读实时 13 / after uncutting the sub-graph reads live 13");
        assertSame(subEval, ev.ctx.subEvaluators.get(encap.id), "子图运行状态保留：子求值器未被重建 / sub-graph running state kept: not rebuilt");
        assertSame(ev.ctx.signalBus, subEval.ctx.signalBus, "跟随父端口回到原端口 / follows the parent back to the bare port");
        assertSame(SignalBus.PORT, subEval.ctx.signalBus, "无切边 = 原端口（零包装）/ no cuts = the bare port (zero wrapping)");
    }
}
