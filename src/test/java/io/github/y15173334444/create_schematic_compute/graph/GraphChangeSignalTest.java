package io.github.y15173334444.create_schematic_compute.graph;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 连线直改族的版本信号锚（登记册条目 44 的回归口，治本批拆分项 1 = 最小形态）：
 * 直改连线表（域外 {@code connections.removeIf} / ACK 改号原地改端点）后必须显式补
 * {@code invalidateTopo() + bumpGeneration()}——否则 topoOrder 持死 id、求值遍跳拍
 * （改号后整拍不求值、下次编辑才恢复）。
 *
 * <p>Regression anchors for the direct-write families' version signal (registry entry 44;
 * the 治本批 redo's split item 1 = the minimal form): after a direct mutation of the
 * connection table (out-of-class {@code connections.removeIf} / the ACK renumber's in-place
 * endpoint rewrite) the site must explicitly emit {@code invalidateTopo() + bumpGeneration()}
 * — otherwise the topo order holds dead ids and the evaluation walk skips beats (a renumbered
 * node computes nothing until the next edit).</p>
 */
class GraphChangeSignalTest {

    /** 全局静态态用完即清（CONTRIBUTING 硬要求；FormulaBatchTest 同款）。
     *  Global static state is cleaned up after use (CONTRIBUTING's hard rule; same as FormulaBatchTest). */
    @AfterEach
    void resetTickState() {
        FormulaCompute.beginTick();
    }

    /** CONST(值) → FORMULA(y = a * k)：最小可观察链路。 / CONST(value) → FORMULA: minimal observable chain. */
    private static GraphNode[] chain(NodeGraph g, float value, float k) {
        var c = g.addNode(NodeType.CONST, 0, 0);
        c.params[0] = value;
        var f = g.addNode(NodeType.FORMULA, 200, 0);
        f.formula = "y = a * " + k + "\n@output y";
        f.ensureScriptParsed();
        assertTrue(g.addConnection(c.id, 0, f.id, 0));
        return new GraphNode[]{c, f};
    }

    /** ACK 改号的图面手术同型（GraphOpHistory.remapNodeId 三步）：nodeMap 换键 +
     *  node.id 改写 + 连接端点原地改写。
     *  Mirror of the ACK renumber's graph surgery (GraphOpHistory.remapNodeId's three
     *  steps): nodeMap rekey + node.id rewrite + in-place connection endpoint rewrite. */
    private static void renumberInPlace(NodeGraph g, GraphNode node, int tid, int rid) {
        g.nodeMap().remove(tid);
        node.id = rid;
        g.nodeMap().put(rid, node);
        for (var c : g.connections) {
            if (c.fromId == tid) c.fromId = rid;
            if (c.toId == tid) c.toId = rid;
        }
    }

    @Test
    @DisplayName("in-place renumber without the version signal skips the evaluation beat")
    void renumberWithoutTheSignalSkipsTheBeat() {
        // 条目 44 的取证形态：只补 rebuildInputCache 收尾（改号路径的旧现状）——topoOrder
        // 持死 id，整拍不求值。负对照钉住病灶机制（有信号对照见下例）。
        // Entry 44's evidence shape: the old tail (rebuildInputCache only) — the topo order
        // holds dead ids and the whole beat produces nothing. The negative control pins the
        // mechanism (the with-signal counterpart is the next test).
        var g = new NodeGraph();
        var nodes = chain(g, 2f, 10f);
        GraphNode c = nodes[0], f = nodes[1];
        int tid = f.id;
        var ev = new GraphEvaluator(g);
        var seat = new GraphEvaluator.SeatInputState(0, 0, 0, 0, 0);

        FormulaCompute.beginTick();
        ev.evaluate(List.of(), Map.of(), 0.05f, seat);
        assertEquals(20f, ev.getNodeOutput(tid, 0), 1e-6, "baseline: a=2 → 20");

        renumberInPlace(g, f, tid, 9999);
        g.rebuildInputCache();
        c.params[0] = 3f;
        FormulaCompute.beginTick();
        ev.evaluate(List.of(), Map.of(), 0.05f, seat);
        assertEquals(0f, ev.getNodeOutput(9999, 0), 1e-6,
            "without the version signal the walk holds the dead id and the beat is lost");
    }

    @Test
    @DisplayName("in-place renumber with the version signal evaluates on the next tick")
    void renumberedNodeStillEvaluates() {
        var g = new NodeGraph();
        var nodes = chain(g, 2f, 10f);
        GraphNode c = nodes[0], f = nodes[1];
        int tid = f.id;
        var ev = new GraphEvaluator(g);
        var seat = new GraphEvaluator.SeatInputState(0, 0, 0, 0, 0);

        FormulaCompute.beginTick();
        ev.evaluate(List.of(), Map.of(), 0.05f, seat);
        assertEquals(20f, ev.getNodeOutput(tid, 0), 1e-6, "baseline: a=2 → 20");

        renumberInPlace(g, f, tid, 9999);
        // 拆分项 1 的修法：改完端点就补版本信号（invalidateTopo + bumpGeneration）。
        // Split item 1's fix: the endpoints are rewritten, so the version signal follows.
        g.invalidateTopo();
        g.bumpGeneration();
        assertTrue(g.getTopoOrder().contains(9999), "the live id must be in the topo order");
        c.params[0] = 3f;
        FormulaCompute.beginTick();
        ev.evaluate(List.of(), Map.of(), 0.05f, seat);
        assertEquals(30f, ev.getNodeOutput(9999, 0), 1e-6,
            "the renumbered node must be reached and recompute (a=3 → 30), not skip a beat");
    }

    // ── 直改族源码锁（禁回潮）：域外 removeIf / 改号端点改写必须带版本信号 ──
    // Direct-write family source locks (anti-regression): out-of-class removeIf / the
    // renumber's endpoint rewrites must carry the version signal.

    @Test
    @DisplayName("every out-of-class connections.removeIf carries the version signal (source lock)")
    void directConnectionPrunesEmitTheVersionSignal() throws Exception {
        var root = java.nio.file.Path.of("src", "main", "java");
        var offenders = new java.util.ArrayList<String>();
        try (var walk = java.nio.file.Files.walk(root)) {
            for (var p : walk.filter(f -> f.toString().endsWith(".java")).toList()) {
                if (p.getFileName().toString().equals("NodeGraph.java")) continue;
                String text = java.nio.file.Files.readString(p);
                int from = 0;
                while (true) {
                    int at = text.indexOf("connections.removeIf", from);
                    if (at < 0) break;
                    String window = text.substring(at, Math.min(text.length(), at + 1200));
                    if (!window.contains(".invalidateTopo(")) offenders.add(p + " @ " + at);
                    from = at + 1;
                }
            }
        }
        assertTrue(offenders.isEmpty(),
            "connections.removeIf outside NodeGraph must follow with invalidateTopo (entry 44): " + offenders);
    }

    @Test
    @DisplayName("the ACK renumber carries the version signal (source lock)")
    void ackRenumberEmitsTheVersionSignal() throws Exception {
        var src = java.nio.file.Path.of(
            "src", "main", "java", "io", "github", "y15173334444", "create_schematic_compute",
            "client", "editor", "GraphOpHistory.java");
        String text = java.nio.file.Files.readString(src);
        int at = text.indexOf("void remapNodeId(");
        assertTrue(at >= 0, "GraphOpHistory.remapNodeId exists");
        // 方法体较长（含撤销栈/UI 重映射），窗口放宽到 6000 字符盖到收尾。
        // The method body is long (undo stacks + UI remapping) — a 6000-char window covers the tail.
        String window = text.substring(at, Math.min(text.length(), at + 6000));
        assertTrue(window.contains(".invalidateTopo("),
            "the ACK renumber must invalidate the topo cache after rewriting endpoints (entry 44)");
        assertTrue(window.contains(".bumpGeneration("),
            "the ACK renumber must bump the generation after rewriting endpoints");
    }
}
