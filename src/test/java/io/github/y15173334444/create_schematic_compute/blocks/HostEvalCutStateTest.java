package io.github.y15173334444.create_schematic_compute.blocks;

import io.github.y15173334444.create_schematic_compute.graph.ChannelCuts;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.TopoStats;
import io.github.y15173334444.create_schematic_compute.network.SignalBus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 登记册条目 32/33 的同源缺口（被切读快照的生命周期），沿<b>真实</b> {@code runPostPass}：
 * 被切读只能取「上一 tick 求值遍末监视的快照」；没有可用快照时 PRIVATE 缺省 0、BUS 缺席。
 * <ul>
 *   <li><b>连续有切边</b>（对照）：第 n 遍读第 n−1 遍末快照——被切读者 B 先于 A 求值，遍前把实时值
 *       拨成负哨兵，才能把快照路由与裸端口区分开。</li>
 *   <li><b>无环遍后同名环恢复</b>：中间那一遍不监视任何通道，环恢复的第一遍没有「上一 tick
 *       末提交值」可读 → 缺省 0，不得读到隔拍的旧快照。</li>
 *   <li><b>空 ARMED 遍</b>：没有求值遍在施 → 计划面与序号面都不残留上一遍。</li>
 *   <li><b>同 JVM 停服再进入世界</b>：停服清理入口必须把切边两面与序号面一并撤掉，新世界的
 *       首个有切边的遍不得读到上一世界的旧快照（监听器接线以源码锚钉住——模组入口类无头不可
 *       实例化）。</li>
 * </ul>
 * <hr>
 * The same-family gaps of register entries 32/33 (the life cycle of the cut-read snapshot), along
 * the <b>real</b> {@code runPostPass}: a cut read may only take "the snapshot the previous tick's
 * pass tail watched"; with no usable snapshot PRIVATE defaults to 0 and BUS is absent.
 * <ul>
 *   <li><b>Consecutive cut passes</b> (the control): pass n reads pass n−1's snapshot — the cut
 *       reader B evaluates ahead of A, so the live value is dialed to the negative sentinel
 *       before the pass to tell snapshot routing from the bare port.</li>
 *   <li><b>A same-named ring restored after an acyclic pass</b>: the pass in between watches no
 *       channel, so the first pass after the ring returns has no "last-tick committed value" to
 *       read → default 0, never the stale snapshot of a separated tick.</li>
 *   <li><b>An empty-ARMED pass</b>: no evaluation pass is in force → neither the plan face nor the
 *       ordinal face keeps the previous pass.</li>
 *   <li><b>Server stop, then another world in the same JVM</b>: the server-stop cleanup entry must
 *       withdraw both cut faces and the ordinal face; the new world's first cut pass must not read
 *       the previous world's snapshot (the listener wiring is pinned by a source anchor — the mod
 *       entry class cannot be instantiated headless).</li>
 * </ul>
 */
@DisplayName("HostEvalPass 切边快照生命周期：不读隔拍/上一世界的旧快照 / HostEvalPass cut-snapshot life cycle: no separated-tick or previous-world snapshot")
class HostEvalCutStateTest {

    private static final String CH_A = "chA";
    private static final String CH_B = "chB";

    /** A ↔ B 环装置：A 写 chA（读 chB），B 写 chB（读 chA）。切掉 (chA, A, B) → B 是 chA 的被切读者，
     *  只剩 (chB, B, A)：A 依赖 B → 拓扑序 <b>B 先于 A</b>（HostEvalOrdinalTest 锁定）。于是 B 读取时
     *  chA 的实时值恰等于上一遍末提交值——被切读走快照还是走实时值在数值上分不开；凡断言被切读的
     *  遍，遍前都用 {@link HostEvalPassRig#poisonLive} 把实时值拨成负哨兵让两者分叉。
     *  The A ↔ B ring rig: A writes chA (reads chB), B writes chB (reads chA). With (chA, A, B)
     *  cut, B is chA's cut reader and only (chB, B, A) remains: A depends on B → the topological
     *  order runs <b>B ahead of A</b> (pinned by HostEvalOrdinalTest). So when B reads, chA's live
     *  value equals the previous pass's committed value — a snapshot read and a live read are
     *  numerically indistinguishable; every pass asserting a cut read first dials the live value
     *  to the negative sentinel via {@link HostEvalPassRig#poisonLive} to split them. */
    private record Ring(HostEvalPassRig.FakeHost a, HostEvalPassRig.FakeHost b,
                        GraphNode aConst, GraphNode bReadsA, NodeGraph ringGraphA) { }

    private static Ring ring(float aWrites) {
        var a = HostEvalPassRig.host(1, true);
        var b = HostEvalPassRig.host(10, true);
        var ga = HostEvalPassRig.privateGraph(CH_A, aWrites, CH_B);
        var gb = HostEvalPassRig.privateGraph(CH_B, 7f, CH_A);
        HostEvalPassRig.install(a, ga.g());
        HostEvalPassRig.install(b, gb.g());
        return new Ring(a, b, ga.k(), gb.ins().get(CH_A), ga.g());
    }

    private static void arm(Ring r) {
        HostEvalPassRig.arm(r.a());
        HostEvalPassRig.arm(r.b());
    }

    @BeforeEach @AfterEach
    void reset() { HostEvalPassRig.reset(); }

    // ══════════ 对照：连续有切边 ══════════ / the control: consecutive cut passes ══════════

    @Test
    @DisplayName("连续有切边：第 2 遍读第 1 遍末快照（正 5），不读遍前拨负的实时值")
    void consecutiveCutPassesReadThePreviousPassTail() {
        var r = ring(5f);
        arm(r);
        HostEvalPassRig.postPass();
        assertEquals(0f, HostEvalPassRig.out(r.b(), r.bReadsA()), 1e-4f,
            "第 1 遍：无快照 → 缺省 0 / pass 1: no snapshot → default 0");
        assertEquals(5f, HostEvalPassRig.live(CH_A), 1e-4f, "第 1 遍 A 写入 5 / pass 1: A writes 5");

        r.aConst().params[0] = 9f;
        // 遍前拨负：B 先于 A 求值，不拨负的话它读到的实时值恰等于快照 5，快照路由与裸端口分不开。
        // Dial the live value negative before the pass: B evaluates ahead of A, so otherwise the
        // live value it reads equals the snapshot 5 and snapshot routing is indistinguishable
        // from the bare port.
        HostEvalPassRig.poisonLive(CH_A);
        assertEquals(HostEvalPassRig.POISON, HostEvalPassRig.live(CH_A), 1e-4f,
            "遍前实时值 = 负哨兵 / the live value before the pass = the negative sentinel");
        arm(r);
        HostEvalPassRig.postPass();
        assertEquals(5f, HostEvalPassRig.out(r.b(), r.bReadsA()), 1e-4f,
            "第 2 遍被切读 = 第 1 遍末快照 5（正），不是实时哨兵 -99 / pass 2's cut read = pass 1's snapshot "
                + "5 (positive), not the live sentinel -99");
        assertEquals(9f, HostEvalPassRig.live(CH_A), 1e-4f,
            "A 在 B 之后照常写入 / A still writes as usual after B");
    }

    // ══════════ 无环遍后同名环恢复 ══════════ / a same-named ring restored after an acyclic pass ══════════

    @Test
    @DisplayName("无环遍后同名环恢复：环恢复的第一遍无可用快照 → 缺省 0，不读隔拍旧快照")
    void acyclicPassLeavesNoUsableSnapshotForTheRestoredRing() {
        var r = ring(5f);
        arm(r);
        HostEvalPassRig.postPass();                       // 第 1 遍：环 → 切边
        assertEquals(0f, HostEvalPassRig.out(r.b(), r.bReadsA()), 1e-4f);
        assertFalse(ChannelCuts.currentPlan().isEmpty(), "第 1 遍有切边 / pass 1 has a cut");

        HostEvalPassRig.install(r.a(), HostEvalPassRig.privateGraph(CH_A, 9f).g());   // A 不再读 chB → 无环
        arm(r);
        HostEvalPassRig.postPass();                       // 第 2 遍：无环，不监视任何通道
        assertTrue(ChannelCuts.currentPlan().isEmpty(), "第 2 遍无环 / pass 2 is acyclic");
        assertEquals(9f, HostEvalPassRig.out(r.b(), r.bReadsA()), 1e-4f,
            "无环遍读实时 9 / the acyclic pass reads the live 9");

        HostEvalPassRig.install(r.a(), r.ringGraphA());   // A 恢复读 chB → 同名环恢复
        arm(r);
        HostEvalPassRig.postPass();                       // 第 3 遍：环恢复
        assertFalse(ChannelCuts.currentPlan().isEmpty(), "第 3 遍环恢复 / pass 3: the ring is back");
        assertEquals(0f, HostEvalPassRig.out(r.b(), r.bReadsA()), 1e-4f,
            "上一遍（无环）没有监视任何通道 → 无可用快照 → 缺省 0；不得读第 1 遍的隔拍旧值 5 / the "
                + "previous (acyclic) pass watched nothing → no usable snapshot → default 0; never pass "
                + "1's separated-tick stale 5");
    }

    // ══════════ 空 ARMED 遍 ══════════ / the empty-ARMED pass ══════════

    @Test
    @DisplayName("空 ARMED 遍：计划面与序号面都不残留上一遍；下一遍不读隔拍旧快照")
    void emptyPassLeavesNoResidualPlanOrOrdinals() {
        var r = ring(5f);
        arm(r);
        HostEvalPassRig.postPass();                       // 第 1 遍：环 → 切边 + 序号
        assertFalse(ChannelCuts.currentPlan().isEmpty(), "第 1 遍有切边 / pass 1 has a cut");
        assertEquals(2, HostEvalPass.evalOrdinals().size(), "第 1 遍两个求值序号 / pass 1: two ordinals");

        HostEvalPassRig.postPass();                       // 第 2 遍：无人登记（空 ARMED）
        assertTrue(ChannelCuts.currentPlan().isEmpty(),
            "空遍不残留计划面 / an empty pass leaves no residual plan");
        assertTrue(HostEvalPass.evalOrdinals().isEmpty(),
            "空遍不残留序号面 / an empty pass leaves no residual ordinals");

        arm(r);
        HostEvalPassRig.postPass();                       // 第 3 遍：环重新求值
        assertEquals(0f, HostEvalPassRig.out(r.b(), r.bReadsA()), 1e-4f,
            "上一遍是空遍、没有遍末快照 → 缺省 0，不读第 1 遍的隔拍旧值 / the previous pass was empty "
                + "with no pass-tail snapshot → default 0, not pass 1's separated-tick stale value");
    }

    // ══════════ 同 JVM 停服再进入世界 ══════════ / server stop, then another world in the same JVM ══════════

    @Test
    @DisplayName("同 JVM 停服再进入世界：停服清理后新世界首个有切边的遍不读上一世界的旧快照")
    void serverStopClearsTheCutFacesSoANewWorldStartsFresh() {
        // 世界 1：环 → 遍末快照 chA=5。/ World 1: the ring → the pass-tail snapshot chA=5.
        var r = ring(5f);
        arm(r);
        HostEvalPassRig.postPass();
        assertFalse(ChannelCuts.currentPlan().isEmpty());
        assertEquals(2, HostEvalPass.evalOrdinals().size());

        // 停服（= ServerStoppingEvent 监听器的清理面；两处接线的在位由下方源码锚钉住）。
        // Server stop (= the ServerStoppingEvent listener's cleanup face; the presence of the two
        // wirings is pinned by the source anchor below).
        HostEvalPass.clearServerState();
        ChannelCuts.clearServerState();
        TopoStats.clearRegistry();
        TopoStats.clearCollection();
        SignalBus.clear();
        assertTrue(ChannelCuts.currentPlan().isEmpty(), "停服后计划面为空 / the plan face is empty after stop");
        assertTrue(HostEvalPass.evalOrdinals().isEmpty(), "停服后序号面为空 / the ordinal face is empty after stop");

        // 世界 2：同一存档重进——同坐标宿主、同名环，A 写 100。
        // World 2: the same save re-entered — hosts at the same positions, the same-named ring,
        // A writes 100.
        var r2 = ring(100f);
        arm(r2);
        HostEvalPassRig.postPass();
        assertEquals(100f, HostEvalPassRig.live(CH_A), 1e-4f);
        assertEquals(0f, HostEvalPassRig.out(r2.b(), r2.bReadsA()), 1e-4f,
            "新世界第一遍没有「上一 tick 末提交值」→ 缺省 0，不得读上一世界的旧快照 5 / the new world's "
                + "first pass has no last-tick committed value → default 0, never the previous world's stale 5");
    }

    @Test
    @DisplayName("停服监听器接线：ServerStoppingEvent 清理体撤掉切边两面与求值序号面（源码锚）")
    void serverStopListenerWithdrawsThePassTickState() throws IOException {
        Path src = Path.of("src", "main", "java", "io", "github", "y15173334444",
            "create_schematic_compute", "SchematicCompute.java");
        String mod = stripComments(Files.readString(src, StandardCharsets.UTF_8));
        int start = mod.indexOf("ServerStoppingEvent.class");
        assertTrue(start >= 0, "ServerStoppingEvent 监听器在位 / the ServerStoppingEvent listener exists");
        int end = mod.indexOf("cleared static state for server shutdown", start);
        assertTrue(end > start, "监听器清理体边界 / the listener cleanup body boundary");
        String body = mod.substring(start, end);
        assertTrue(body.contains("SignalBus.clear()"), "既有清理面（对照）/ the existing cleanup face (control)");
        assertTrue(body.contains("ChannelCuts.clearServerState()"),
            "停服必须撤掉切边计划面 + 上一 tick 末快照面 / server stop must withdraw the cut plan face and "
                + "the last-tick snapshot face");
        assertTrue(body.contains("HostEvalPass.clearServerState()"),
            "停服必须撤掉 hosts 求值序号面 / server stop must withdraw the hosts eval-ordinal face");
    }

    /** 去掉行注释与块注释（ArPanelBatch3WiringTest 同款：注释里的字样不算接线）。
     *  Strip line and block comments (the ArPanelBatch3WiringTest shape: words inside comments do
     *  not count as wiring). */
    private static String stripComments(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0, n = s.length(); i < n; ) {
            char c = s.charAt(i);
            if (c == '/' && i + 1 < n && s.charAt(i + 1) == '/') {
                while (i < n && s.charAt(i) != '\n') i++;
            } else if (c == '/' && i + 1 < n && s.charAt(i + 1) == '*') {
                int close = s.indexOf("*/", i + 2);
                i = close < 0 ? n : close + 2;
            } else {
                sb.append(c);
                i++;
            }
        }
        return sb.toString();
    }
}
