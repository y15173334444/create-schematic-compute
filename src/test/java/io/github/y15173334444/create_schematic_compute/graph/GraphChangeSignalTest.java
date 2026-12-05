package io.github.y15173334444.create_schematic_compute.graph;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 连线表变更纪律锚（登记册条目 44 的回归口；治本批拆分项 1 = 最小形态补信号、拆分项 2 =
 * 只读视图 + 变更口、拆分项 3 = final + 换对象、拆分项 4 = 信号统一）：结构增删只走变更口
 * （{@code addConnection*} / {@code removeConnectionsIf} / {@code adoptConnection}），口内发
 * 图变更信号（{@code signalGraphChange()} = 拓扑失效 + 版本递增 + 输入缓存重建 + 渲染代际，
 * 唯一致效出口）；只读视图拒结构直改；ACK 改号换新连接对象；「只刷一半」的裸
 * {@code rebuildInputCache} 半补不得在 NodeGraph 外复活。
 *
 * <p>Regression anchors for the connection-table change discipline (registry entry 44; the
 * 治本批 redo's split items 1–4): structural changes go through the change methods
 * ({@code addConnection*} / {@code removeConnectionsIf} / {@code adoptConnection}), which
 * carry the one graph-change signal ({@code signalGraphChange()} = topology invalidation +
 * version bump + input-cache rebuild + render generation — the single effective exit); the
 * read-only view refuses structural direct writes; the ACK renumber swaps in fresh
 * connection objects; and the "refresh only half" bare {@code rebuildInputCache} half-patch
 * must not reappear outside NodeGraph.</p>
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

    /** ACK 改号的图面手术（拆分项 3 = `remapNodeId` 变更口：改号**换新连接对象**）。
     *  The ACK renumber's graph surgery (split item 3 = the remapNodeId change method:
     *  a renumber **swaps in new connection objects**). */
    private static void renumberInPlace(NodeGraph g, int tid, int rid) {
        g.remapNodeId(tid, rid);
    }

    @Test
    @DisplayName("remapNodeId swaps in new connection objects (the old one is orphaned)")
    void remapNodeIdSwapsConnectionObjects() {
        var g = new NodeGraph();
        var nodes = chain(g, 1f, 1f);
        GraphNode c = nodes[0], f = nodes[1];
        NodeConnection before = g.connections.get(0);
        g.remapNodeId(f.id, 9999);
        NodeConnection after = g.connections.get(0);
        assertTrue(before != after, "the renumber must swap the connection object, not rewrite it");
        assertEquals(9999, after.toId, "the fresh object carries the live id");
        assertEquals(c.id, after.fromId);
    }

    @Test
    @DisplayName("connection endpoints are final (in-place renumber is compile-time dead)")
    void connectionEndpointsAreFinal() throws Exception {
        assertTrue(java.lang.reflect.Modifier.isFinal(
                NodeConnection.class.getDeclaredField("fromId").getModifiers()),
            "fromId must be final — the renumber swaps objects, never rewrites endpoints");
        assertTrue(java.lang.reflect.Modifier.isFinal(
                NodeConnection.class.getDeclaredField("toId").getModifiers()),
            "toId must be final — the renumber swaps objects, never rewrites endpoints");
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

        renumberInPlace(g, tid, 9999);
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
    @DisplayName("the ACK renumber goes through the change method (source lock)")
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
        assertTrue(window.contains("graph.remapNodeId("),
            "the ACK renumber's graph surgery must go through the NodeGraph change method (split item 3)");
        assertFalse(window.contains("c.fromId =") || window.contains("c.toId ="),
            "in-place endpoint rewrites must not reappear (fromId/toId are final — object swaps only)");
    }

    // ── 信号统一（拆分项 4）：图变更信号收成单一出口，「只刷一半」不得复活 ──
    // Signal unification (split item 4): the graph-change signal converges into one exit;
    // the "refresh only half" shape must not come back.

    @Test
    @DisplayName("signalGraphChange emits the full signal (topology half + redraw half)")
    void signalGraphChangeEmitsTheFullSignal() throws Exception {
        var g = new NodeGraph();
        chain(g, 1f, 1f);
        g.getTopoOrder(); // 先把拓扑序缓存建起来 / force the topo-order cache to build
        var topoOrderField = NodeGraph.class.getDeclaredField("topoOrder");
        topoOrderField.setAccessible(true);

        int v0 = g.topoVersion();
        int gen0 = g.graphGeneration;
        g.signalGraphChange();

        assertTrue(g.topoVersion() > v0, "the exit bumps topoVersion (the transferWiredPins invalidation key)");
        assertTrue(g.graphGeneration > gen0, "the exit bumps the graph generation (the redraw half)");
        assertNull(topoOrderField.get(g), "the exit clears the topo-order cache");
    }

    @Test
    @DisplayName("signalGraphChange is the only graph-change exit (source lock)")
    void graphChangeSignalIsTheSingleExit() throws Exception {
        var root = java.nio.file.Path.of("src", "main", "java");
        var offenders = new java.util.ArrayList<String>();
        try (var walk = java.nio.file.Files.walk(root)) {
            for (var p : walk.filter(f -> f.toString().endsWith(".java")).toList()) {
                String text = java.nio.file.Files.readString(p);
                boolean inNodeGraph = p.getFileName().toString().equals("NodeGraph.java");
                if (!inNodeGraph && text.contains(".rebuildInputCache()")) {
                    offenders.add(p + " -> bare rebuildInputCache (the half-patch must converge into the exit)");
                }
                // 手搓「对」= 代码行 invalidateTopo(); 之后（只许夹空行/注释行）紧跟
                // bumpGeneration();——收口后只许存在于 signalGraphChange 的方法体里
                //（NodeGraph 内恰好一处）。注释行不算半边：夹注释的对同样照抓（审查补强）。
                // A hand-rolled pair = a code-line invalidateTopo(); followed by
                // bumpGeneration(); with only blank/comment lines in between — after the
                // convergence it may only live inside signalGraphChange's body (exactly one
                // spot in NodeGraph). Comment lines are not signal halves: a pair with a
                // comment wedged between is still caught (review follow-up).
                String[] lines = text.split("\\R");
                int pairs = 0;
                for (int i = 0; i < lines.length; i++) {
                    String a = lines[i].trim();
                    if (a.isEmpty() || a.startsWith("//") || a.startsWith("*") || a.startsWith("/*")) continue;
                    if (!a.endsWith("invalidateTopo();")) continue;
                    int j = i + 1;
                    while (j < lines.length) {
                        String t = lines[j].trim();
                        if (t.isEmpty() || t.startsWith("//") || t.startsWith("*") || t.startsWith("/*")) { j++; continue; }
                        break;
                    }
                    if (j < lines.length && lines[j].trim().endsWith("bumpGeneration();")) {
                        pairs++;
                        if (!inNodeGraph) offenders.add(p + " -> hand-rolled pair near line " + (i + 1));
                    }
                }
                if (inNodeGraph && pairs != 1) {
                    offenders.add(p + " -> expected exactly one pair (inside signalGraphChange), found " + pairs);
                }
            }
        }
        assertTrue(offenders.isEmpty(),
            "the graph-change signal must leave through signalGraphChange alone (split item 4): " + offenders);
    }
}
