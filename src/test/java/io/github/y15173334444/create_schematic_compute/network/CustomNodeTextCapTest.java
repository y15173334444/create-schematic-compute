package io.github.y15173334444.create_schematic_compute.network;

import io.github.y15173334444.create_schematic_compute.api.CustomNodeType;
import io.github.y15173334444.create_schematic_compute.graph.CustomNodeRegistry;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.GraphOp;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.OpExecutor;
import io.github.y15173334444.create_schematic_compute.graph.OpType;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * SET_CUSTOM_TEXT 服务端文本帽的行为锚（批 D，登记册条目 17②）：包层 per-control 帽
 * 走 K15 预检（REJECT 语义），执行器 per-node 聚合帽比照批 B 状态 blob「32KB/节点」
 * 纪律（替换记账、fail-closed 不写入不 bump）。headless 可测——TEXT schema 无 ITEM
 * （ItemStack 禁区不触）。
 * Behaviour anchors for the SET_CUSTOM_TEXT server-side text cap (batch D, registry
 * entry 17②): the packet layer's per-control cap rides the K15 pre-check (REJECT
 * semantics), the executor's per-node aggregate cap mirrors the batch-B state-blob
 * "32KB per node" discipline (replace-accounting, fail-closed — no write, no bump).
 * Headless-safe — the TEXT schema carries no ITEM (the ItemStack forbidden zone stays
 * untouched).
 */
class CustomNodeTextCapTest {

    private static final BlockPos POS = BlockPos.ZERO;
    private static final UUID ACTOR = UUID.nameUUIDFromBytes("text-cap".getBytes());
    private static final String MODID = "capmod";

    private static CustomNodeType twoTextSpec() { return twoTextSpec("notes"); }

    private static CustomNodeType twoTextSpec(String name) {
        return new CustomNodeType(MODID + ":" + name, "N " + name,
            List.of(), List.of(),
            List.of(
                new CustomNodeType.CustomParam("a", CustomNodeType.CustomParam.ParamKind.TEXT),
                new CustomNodeType.CustomParam("b", CustomNodeType.CustomParam.ParamKind.TEXT)));
    }

    private static GraphOp textOp(int nodeId, int paramIndex, String text) {
        return new GraphOp(OpType.SET_CUSTOM_TEXT, POS, -1, nodeId,
            0, null, 0f, 0f, 0, 0, 0, 0, paramIndex, 0f, text,
            0, 0, 0, 0, null, 0, 0, 0, null, 0L, ACTOR);
    }

    /** 包层预检：per-control 帽边界（32768 过 / 32769 拒）；常量图钉。
     *  Packet pre-check: the per-control cap boundary (32768 passes / 32769 refuses);
     *  the constants are pinned. */
    @Test
    @DisplayName("包层：per-control 帽 32768 过 / 32769 拒；常量钉 32768")
    void packetPerControlCap() throws Exception {
        assertEquals(32768, CustomNodeType.MAX_TEXT_PARAM_LENGTH);
        assertEquals(32768, OpExecutor.MAX_TEXT_TOTAL_PER_NODE);

        var legal = textOp(1, 0, "x".repeat(32768));
        assertNull(GraphEditOpPacket.opBoundsViolation(legal), "at the cap = legal");
        assertNotNull(GraphEditOpPacket.opBoundsViolation(GraphOp.reject(legal, ACTOR)),
            "clients must not submit private server receipts as edits");
        var over = textOp(1, 0, "x".repeat(32769));
        assertEquals("textParamLength=32769", GraphEditOpPacket.opBoundsViolation(over),
            "one past the cap = refused with REJECT semantics (no silent wire truncation)");
        assertNull(GraphEditOpPacket.opBoundsViolation(textOp(1, 0, null)), "absent text = not this cap's business");
    }

    /** 执行器聚合帽：替换记账（现有总量 − 旧文本 + 新文本），超帽拒收不写入。
     *  The executor aggregate cap: replace-accounting (existing total − old + new);
     *  over the cap the write never lands. */
    @Test
    @DisplayName("执行器：聚合帽 32KB/节点，替换记账，超帽不写入不 bump")
    void executorAggregateCap() {
        CustomNodeRegistry.register(twoTextSpec());
        NodeGraph g = new NodeGraph();
        // findNode 走 nodeMap（addNode 填充）——手工 nodes.add 会让执行器找不到节点
        // （首跑实证）。经 addNode 建点并取实际 id。
        // findNode rides nodeMap (populated by addNode) — a raw nodes.add leaves the
        // executor unable to see the node (first-run lesson). Build via addNode and take
        // the real id.
        GraphNode n = g.addNode(NodeType.CUSTOM, MODID + ":notes", 0f, 0f);
        int nid = n.id;
        int gen0 = g.graphGeneration;

        // ctrl a ← 20000 字符：落（20000 ≤ 32768）
        assertSame(n, OpExecutor.apply(g, textOp(nid, 0, "a".repeat(20000))));
        assertEquals(20000, n.customTextParams.get("a").length(), "first write lands");
        assertTrue(g.graphGeneration != gen0, "a landed write bumps the generation");

        // ctrl b ← 15000：20000 + 15000 = 35000 > 32768 → 拒（b 不存在，a 原样）
        var refused = textOp(nid, 1, "b".repeat(15000));
        assertNull(GraphEditOpPacket.opBoundsViolation(refused), "the packet alone is legal");
        int beforeRefusal = g.graphGeneration;
        assertNull(OpExecutor.apply(g, refused), "the session must receive a refusal for the aggregate overflow");
        assertEquals(beforeRefusal, g.graphGeneration);
        assertFalse(n.customTextParams.containsKey("b"), "aggregate over the cap never lands");
        assertEquals(20000, n.customTextParams.get("a").length(), "the refused op leaves the other control untouched");

        // ctrl a ← 10000（替换）：20000−20000+10000 = 10000 → 落（单字符 × 10000）
        OpExecutor.apply(g, textOp(nid, 0, "a".repeat(10000)));
        assertEquals(10000, n.customTextParams.get("a").length(), "replace-accounting frees room");

        // ctrl b ← 22000：10000 + 22000 = 32000 ≤ 32768 → 落（恰在帽内）
        OpExecutor.apply(g, textOp(nid, 1, "b".repeat(22000)));
        assertEquals(22000, n.customTextParams.get("b").length(), "exactly at the aggregate cap lands");

        // ctrl a ← 10768：32000−10000+10768 = 32768 → 恰在帽上，落；再 +1 → 拒。
        // ctrl a ← 10768: 32000−10000+10768 = 32768 — exactly at the cap, lands; +1 refuses.
        assertSame(n, OpExecutor.apply(g, textOp(nid, 0, "a".repeat(10768))));
        assertEquals(10768, n.customTextParams.get("a").length(), "exactly at the aggregate cap lands");
        assertNull(OpExecutor.apply(g, textOp(nid, 0, "a".repeat(10769))));
        assertEquals(10768, n.customTextParams.get("a").length(), "one past the aggregate cap is refused");
    }

    @Test
    @DisplayName("TEXT 无效目标、错误槽位和超长文本都返回拒绝，清空文本成功")
    void textResultMatchesSchemaAndControlLimit() {
        var spec = new CustomNodeType(MODID + ":mixed", "Mixed", List.of(), List.of(), List.of(
            new CustomNodeType.CustomParam("enabled", CustomNodeType.CustomParam.ParamKind.BOOL),
            new CustomNodeType.CustomParam("note", CustomNodeType.CustomParam.ParamKind.TEXT)));
        CustomNodeRegistry.register(spec);
        var g = new NodeGraph();
        var n = g.addNode(NodeType.CUSTOM, spec.id(), 0f, 0f);
        var missing = g.addNode(NodeType.CUSTOM, MODID + ":absent", 0f, 0f);
        var builtin = g.addNode(NodeType.CONST, 0f, 0f);
        int before = g.graphGeneration;

        assertEquals("note", OpExecutor.customTextKey(n, 1));
        for (var op : List.of(textOp(n.id, -1, "x"), textOp(n.id, 0, "x"), textOp(n.id, 2, "x"),
                textOp(missing.id, 1, "x"), textOp(builtin.id, 1, "x"), textOp(Integer.MAX_VALUE, 1, "x"))) {
            assertNull(OpExecutor.customTextKey(g.findNode(op.targetNodeId()), op.paramIndex()));
            assertNull(OpExecutor.apply(g, op));
        }
        assertNull(OpExecutor.apply(g, textOp(n.id, 1, "x".repeat(CustomNodeType.MAX_TEXT_PARAM_LENGTH + 1))));
        assertNull(n.customTextParams);
        assertEquals(before, g.graphGeneration);

        assertSame(n, OpExecutor.apply(g, textOp(n.id, 1, "value")));
        assertSame(n, OpExecutor.apply(g, textOp(n.id, 1, null)));
        assertEquals("", n.customTextParams.get("note"));
    }

    /** 直接构造 legacy 超帽形态（执行器帽会拦增长写入，超帽总量只能来自旧档/装载面）：
     *  a=30000 + b=15000 = 45000 > 32768。/ Build the legacy over-cap shape directly
     *  (the cap blocks growth via ops; an over-cap total can only come from an old save
     *  / the load path): a=30000 + b=15000 = 45000 > 32768. */
    private static GraphNode overCapNode(NodeGraph g) {
        GraphNode n = g.addNode(NodeType.CUSTOM, MODID + ":legacy", 0f, 0f);
        n.customTextParams = new java.util.HashMap<>();
        n.customTextParams.put("a", "x".repeat(30000));
        n.customTextParams.put("b", "y".repeat(15000)); // 45000 > 32768
        return n;
    }

    /** 条目 18① 逃生门：legacy 超帽节点（总量 > 帽，如旧档产物）不被编辑锁死——
     *  降总/等总替换放行，增长仍拒。三段各自独立构造超帽节点（互不借状态）；后两段
     *  落在逃生门带（超帽、不增总），对「超帽即拒」旧规则必红，等总段另钉拒收分支
     *  「> 总量」严格不等的边界（改 ≥ 则红）。/ Entry 18① escape hatch: a legacy
     *  over-cap node (total above the cap, e.g. an old-save product) is not edit-locked
     *  — a reducing or equal-total replace lands, a growing one still refuses. Each of
     *  the three segments builds its own over-cap node (no shared state); the last two
     *  sit in the hatch band (over the cap, not growing the total) and go red against
     *  the old "over the cap refuses" rule, the equal-total one also pinning the
     *  refusal branch's strict "> total" boundary. */
    @Test
    @DisplayName("逃生门：legacy 超帽节点降总/等总放行、增长仍拒（不锁死）")
    void escapeHatchForLegacyOverCapNode() {
        CustomNodeRegistry.register(twoTextSpec("legacy"));
        NodeGraph g = new NodeGraph();
        GraphNode grow = overCapNode(g);
        GraphNode reduce = overCapNode(g);
        GraphNode equal = overCapNode(g);

        // ① 增长替换：拒（帽不被逃生门绕过）——newTotal = 45000−30000+31000 = 46000 > 45000。
        // A growing replace: refused (the hatch never bypasses the cap).
        assertNull(OpExecutor.apply(g, textOp(grow.id, 0, "x".repeat(31000))));
        assertEquals(30000, grow.customTextParams.get("a").length(), "a growing write on an over-cap node refuses");

        // ② 降总替换：落（锁死解除）——a←25000 → newTotal = 45000−30000+25000 = 40000，
        // 仍超帽（40000 > 32768）但 ≤ 旧总量 45000：逃生门带核心样本（旧规则在此拒收，
        // 删门必红）。
        // A reducing replace still over the cap: lands — the hatch-band sample (the old
        // rule refuses here, so removing the hatch turns this segment red).
        assertSame(reduce, OpExecutor.apply(g, textOp(reduce.id, 0, "x".repeat(25000))));
        assertEquals(25000, reduce.customTextParams.get("a").length(), "a reducing write lands on an over-cap node");

        // ③ 等总替换（等长换内容）：落——a←'z'×30000 → newTotal = 45000 == 旧总量 45000，
        // 仍超帽：拒收分支的「> 总量」是严格不等，等总写正落放行侧（改 ≥ 则此段红）。
        // An equal-total replace (same length, new content): lands — the refusal branch's
        // "> total" is strict, so an equal-total write falls on the landing side (this
        // segment goes red if it tightens to ">=").
        assertSame(equal, OpExecutor.apply(g, textOp(equal.id, 0, "z".repeat(30000))));
        assertEquals(30000, equal.customTextParams.get("a").length(), "the equal-total replace keeps the length");
        assertTrue(equal.customTextParams.get("a").startsWith("z"), "an equal-total replace lands (content swaps)");
    }

    /** 包层 REJECT 语义与节流 WARN 的接线源锚（行为在服务端线程，headless 造不出
     *  完整 handler；预检纯函数已直接行为锚）。/ Source anchor for the REJECT wiring
     *  and the throttled WARN (the behaviour runs on the server thread; headless cannot
     *  build the full handler — the pure pre-check function is anchored directly). */
    @Test
    @DisplayName("接线源锚：预检进 opBoundsViolation，节流 WARN 与 REJECT 通路在")
    void wiringThrottledWarnAndReject() throws Exception {
        String src = Files.readString(Path.of(
            "src/main/java/io/github/y15173334444/create_schematic_compute/network/GraphEditOpPacket.java"));
        assertTrue(src.contains("case SET_CUSTOM_TEXT -> {"), "the pre-check carries the TEXT cap case");
        assertTrue(src.contains("textParamLength="), "the violation description is machine-greppable");
        assertTrue(src.contains("lastTextCapWarnMs") && src.contains("TEXT_CAP_WARN_INTERVAL_MS"),
            "the throttled WARN state exists (logging-only, no behavioural reset owed)");
        assertTrue(src.contains("EditSessionRegistry.rejectUnapplied(sp, pkt.op())"),
            "over-cap ops ride the existing REJECT path (client rolls back)");
        String registry = Files.readString(Path.of(
            "src/main/java/io/github/y15173334444/create_schematic_compute/network/EditSessionRegistry.java"));
        int apply = registry.indexOf("var affected = OpExecutor.apply(targetGraph, op);");
        int reject = registry.indexOf("GraphEditCorrection.reject(targetGraph, op,", apply);
        int stop = registry.indexOf("return;", reject);
        int accept = registry.indexOf("nextVersion(gk)", apply);
        assertTrue(apply >= 0 && reject > apply && stop > reject && accept > stop,
            "a refused TEXT must exit before assigning a version, broadcasting or acknowledging");
    }
}
