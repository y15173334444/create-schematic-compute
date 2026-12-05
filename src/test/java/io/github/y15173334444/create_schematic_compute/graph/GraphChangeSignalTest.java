package io.github.y15173334444.create_schematic_compute.graph;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 连线表变更纪律锚（登记册条目 44 的回归口；治本批拆分项 1 = 最小形态补信号、拆分项 2 =
 * 只读视图 + 变更口）：结构增删只走变更口（{@code addConnection*} / {@code removeConnectionsIf}
 * / {@code adoptConnection}），口内发版本信号（{@code invalidateTopo() + bumpGeneration()}
 * 一半拓扑一半重绘）；只读视图拒结构直改；ACK 改号的原地端点改写在拆分项 3（final）前仍
 * 经视图可达，其收尾必须显式补信号——否则 topoOrder 持死 id、求值遍跳拍。
 *
 * <p>Regression anchors for the connection-table change discipline (registry entry 44; the
 * 治本批 redo's split item 1 = the minimal-form signals, split item 2 = the read-only view +
 * change methods): structural changes go through the change methods ({@code addConnection*} /
 * {@code removeConnectionsIf} / {@code adoptConnection}), which carry the version signal
 * (the {@code invalidateTopo() + bumpGeneration()} pair — topology half + redraw half); the
 * read-only view refuses structural direct writes; and the ACK renumber's in-place endpoint
 * rewrite (still reachable through the view until split item 3's final) must explicitly
 * follow with the signal — otherwise the topo order holds dead ids and the evaluation walk
 * skips beats.</p>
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

    // ── 只读视图 + 变更口（拆分项 2）：结构直改收口，视图拒直改，口内发信号 ──
    // The read-only view + change methods (split item 2): structural direct writes are
    // converged into the ports, the view refuses them, the ports carry the signal.

    @Test
    @DisplayName("the connection view refuses structural mutation (change methods only)")
    void connectionViewRefusesStructuralMutation() {
        var g = new NodeGraph();
        chain(g, 1f, 1f);
        assertEquals(1, g.connections.size(), "the fixture wire is in place");
        assertThrows(UnsupportedOperationException.class,
            () -> g.connections.removeIf(x -> true), "structural removal must be refused");
        assertThrows(UnsupportedOperationException.class,
            () -> g.connections.add(new NodeConnection(1, 0, 2, 0)), "structural addition must be refused");
        assertEquals(1, g.connections.size(), "the table is untouched by the refused calls");
    }

    @Test
    @DisplayName("the change methods carry the version signal (and no-op removals do not)")
    void changeMethodsEmitTheSignal() {
        var g = new NodeGraph();
        var nodes = chain(g, 1f, 1f);
        GraphNode c = nodes[0], f = nodes[1];

        int v0 = g.topoVersion();
        g.adoptConnection(new NodeConnection(f.id, 0, c.id, 0));
        assertTrue(g.topoVersion() > v0, "adoptConnection must emit the signal");

        int v1 = g.topoVersion();
        assertTrue(g.removeConnectionsIf(conn -> conn.fromId == f.id), "the predicate removal hits");
        assertTrue(g.topoVersion() > v1, "removeConnectionsIf must emit the signal when it removes");

        int v2 = g.topoVersion();
        assertFalse(g.removeConnectionsIf(conn -> false), "the no-op removal misses");
        assertEquals(v2, g.topoVersion(), "a no-op removal changes nothing, so it sends no signal");
    }

    @Test
    @DisplayName("no structural write to the connection view outside NodeGraph (source lock)")
    void structuralWritesStayInsideNodeGraph() throws Exception {
        var root = java.nio.file.Path.of("src", "main", "java");
        var offenders = new java.util.ArrayList<String>();
        String[] writes = {"connections.add(", "connections.removeIf(", "connections.removeAll(",
            "connections.set(", "connections.remove(", "connections.clear(", "connections.sort("};
        try (var walk = java.nio.file.Files.walk(root)) {
            for (var p : walk.filter(f -> f.toString().endsWith(".java")).toList()) {
                if (p.getFileName().toString().equals("NodeGraph.java")) continue;
                String text = java.nio.file.Files.readString(p);
                for (String w : writes) {
                    if (text.contains(w)) offenders.add(p + " -> " + w);
                }
            }
        }
        assertTrue(offenders.isEmpty(),
            "structural connection writes must go through the change methods (entry 44, split item 2): " + offenders);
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
