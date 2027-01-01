package io.github.y15173334444.create_schematic_compute.blocks;

import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.TopoStats.HostId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 登记册条目 31.1 的行为回归：{@code hosts} 求值序号只记<b>真正走 ⑧–⑬ 求值</b>的宿主。
 * CncGearbox / ProgrammableTransmission 停机时 ⑤ 走 if/else 形态（{@code stopEndsTick=false}）
 * 落穿到登记，Post 遍里只跑尾段（缝 9 / ⑭ / 缝 10）——它们照跑尾段，但求值序号应为空
 * （控制台渲染成「—」），真正求值者按求值顺序连续编号；判定不得按「普查是否为空」过滤
 * （运行中但图里没有通道节点的宿主照常求值、照常占号）。
 * <hr>
 * The behaviour regression of register entry 31.1: the {@code hosts} eval ordinals record only
 * the hosts that <b>genuinely run ⑧–⑬</b>. A stopped CncGearbox / ProgrammableTransmission takes
 * the ⑤ if/else shape ({@code stopEndsTick=false}), falls through to arming and runs only the
 * tail (seam 9 / ⑭ / seam 10) in the Post pass — the tail still runs, but its eval ordinal stays
 * absent (the console renders "—"), and the real evaluators are numbered consecutively in
 * evaluation order; the criterion must not filter on "census empty" (a running host whose graph
 * has no channel node still evaluates and still takes a number).
 */
@DisplayName("HostEvalPass 求值序号：停机宿主照跑尾段、不占号 / HostEvalPass ordinals: a stopped host keeps the tail, takes no number")
class HostEvalOrdinalTest {

    @BeforeEach @AfterEach
    void reset() { HostEvalPassRig.reset(); }

    @Test
    @DisplayName("混排：停机的齿轮箱类宿主尾段照跑、序号为空；运行者（含空普查者）按求值顺序连续编号")
    void stoppedHostKeepsTheTailWithoutAnOrdinal() {
        var a = HostEvalPassRig.host(1, true);     // 写 chA、读 chB（环内写者）
        var b = HostEvalPassRig.host(10, true);    // 写 chB、读 chA（被切读者）
        var r = HostEvalPassRig.host(20, true);    // 运行中、普查为空（图里没有通道节点）
        var s = HostEvalPassRig.host(30, false);   // 停机（CncGearbox / PT 形态）
        // A ↔ B 环 → 全序最小兜底切 (chA, A, B)；余边 (chB, B, A) 使 A 依赖 B → 求值序 B、A。
        // The A ↔ B ring → the total-order-minimum fallback cuts (chA, A, B); the remaining edge
        // (chB, B, A) makes A depend on B → evaluation order B, A.
        HostEvalPassRig.install(a, HostEvalPassRig.privateGraph("chA", 5f, "chB").g());
        HostEvalPassRig.install(b, HostEvalPassRig.privateGraph("chB", 7f, "chA").g());
        var onlyConst = new NodeGraph();
        onlyConst.addNode(NodeType.CONST, 0, 0);
        HostEvalPassRig.install(r, onlyConst);
        HostEvalPassRig.install(s, HostEvalPassRig.privateGraph("chS", 1f).g());

        // 登记形态 = tickBody 前段末尾：停机宿主同样登记（⑤ if/else 落穿）。
        // The arm shape = the tickBody prologue tail: the stopped host arms as well (the ⑤
        // if/else fall-through).
        for (var h : List.of(a, b, r, s)) HostEvalPassRig.arm(h);
        HostEvalPassRig.postPass();

        // 求值段四个都跑：环内拓扑序 B、A，图外按 HostId 全序追加 R、S；停机者只跑尾段。
        // All four segments run: the in-ring topological order B, A, then the out-of-graph hosts
        // appended in HostId order R, S; the stopped one runs the tail only.
        assertEquals(List.of("10:eval", "1:eval", "20:eval", "30:tail"), HostEvalPassRig.CALLS,
            "求值段次序 = 环内拓扑序 + 图外 HostId 全序；停机者尾段照跑 / segment order = in-ring "
                + "topological order + out-of-graph HostId order; the stopped host's tail still runs");
        assertEquals(List.of("tail"), s.segments, "停机宿主跑了尾段 / the stopped host ran the tail");

        // 序号：B=1、A=2、R=3（运行中的空普查者照常占号）；S 无序号 → hosts 列显示「—」。
        // Ordinals: B=1, A=2, R=3 (the running empty-census host takes a number as usual); S has
        // none → the hosts column shows "—".
        var expected = new TreeMap<HostId, Integer>();
        expected.put(b.id, 1);
        expected.put(a.id, 2);
        expected.put(r.id, 3);
        assertEquals(expected, HostEvalPass.evalOrdinals(),
            "停机宿主不占求值序号，真正求值者连续编号 / the stopped host takes no ordinal, the real "
                + "evaluators are numbered consecutively");
    }
}
