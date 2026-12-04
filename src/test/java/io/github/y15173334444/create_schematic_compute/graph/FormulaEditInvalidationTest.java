package io.github.y15173334444.create_schematic_compute.graph;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 公式编辑作废收敛态回归(决策 §十一连带):done 节点改公式(输入未变)后新公式必须重算。
 * done-skip 只看输入是否变——若编辑不清 done 态(Java carrier + native 镜像),新公式被
 * 旧公式的解挡住、永不重算(直到某输入变化)。两条编辑路径:
 * ensureScriptParsed 重解析分支(直改 formula)与 SET_FORMULA op(OpExecutor 预置
 * cachedScript 绕过陈旧检测,须显式失效)。
 * Formula-edit invalidates convergence state (decision §十一 companion): a done node
 * whose formula is edited (inputs unchanged) must recompute the new formula. done-skip
 * only looks at input drift — unless the edit clears done state (Java carrier + native
 * mirror alike), the new formula hides behind the old one's answer and never recomputes
 * until some input changes. Two edit paths: the ensureScriptParsed re-parse branch
 * (direct formula write) and the SET_FORMULA op (OpExecutor pre-populates cachedScript,
 * bypassing staleness detection — explicit invalidation required).
 */
class FormulaEditInvalidationTest {

    @AfterEach
    void tearDown() {
        FormulaCompute.clearAll();
    }

    private static boolean isDone(GraphNode f) {
        return FormulaNative.AVAILABLE
            ? f.formulaNativeDone
            : (f.formulaCarrier != null && f.formulaCarrier.done);
    }

    private static GraphNode driveToDone(GraphEvaluator ev, GraphNode f, int maxTicks) {
        for (int t = 0; t < maxTicks; t++) {
            FormulaCompute.beginTick();
            ev.evaluate(List.of(), Map.of(), 0.05f, new GraphEvaluator.SeatInputState(0, 0, 0, 0, 0));
            if (isDone(f)) return f;
        }
        fail("did not converge");
        return null;
    }

    private static void assertRecomputes(GraphEvaluator ev, GraphNode f, float expected, String why) {
        FormulaCompute.beginTick();
        ev.evaluate(List.of(), Map.of(), 0.05f, new GraphEvaluator.SeatInputState(0, 0, 0, 0, 0));
        assertEquals(expected, ev.getNodeOutput(f.id, 0), 0.0001f, why);
    }

    @Test
    @DisplayName("edit via direct formula write (ensureScriptParsed re-parse) recomputes after done")
    void editViaReparsedBranchRecomputes() {
        var graph = new NodeGraph();
        var f = graph.addNode(NodeType.FORMULA, 0, 0);
        f.formula = "y = 1\n@output y";
        f.ensureScriptParsed();
        var ev = new GraphEvaluator(graph);
        driveToDone(ev, f, 20);
        assertEquals(1f, ev.getNodeOutput(f.id, 0), 0.0001f);
        assertTrue(isDone(f), "precondition: node done");

        // 编辑公式(同引脚形状):期望新公式重算出 2。
        // Edit the formula (same pin shape): the new formula must compute 2.
        f.formula = "y = 2\n@output y";
        f.ensureScriptParsed(); // 编辑器直改后的失效路径 / editor-style direct write
        assertRecomputes(ev, f, 2f, "edited formula must recompute (re-parse branch)");
    }

    @Test
    @DisplayName("edit via SET_FORMULA op recomputes after done")
    void editViaSetFormulaOpRecomputes() {
        var graph = new NodeGraph();
        var f = graph.addNode(NodeType.FORMULA, 0, 0);
        f.formula = "y = 1\n@output y";
        f.ensureScriptParsed();
        var ev = new GraphEvaluator(graph);
        driveToDone(ev, f, 20);
        assertEquals(1f, ev.getNodeOutput(f.id, 0), 0.0001f);
        assertTrue(isDone(f), "precondition: node done");

        // SET_FORMULA op(OpExecutor 预置 cachedScript,绕过 ensureScriptParsed 陈旧检测)。
        // The SET_FORMULA op (OpExecutor pre-populates cachedScript, bypassing
        // ensureScriptParsed's staleness detection).
        OpExecutor.apply(graph, GraphOp.setFormula(null, 0, f.id, "y = 2\n@output y",
            UUID.randomUUID()), false);
        assertRecomputes(ev, f, 2f, "edited formula must recompute (SET_FORMULA op)");
    }

    @Test
    @DisplayName("edit mid-spread: the new formula starts fresh, old carrier does not resume it")
    void editMidSpreadStartsFresh() {
        var graph = new NodeGraph();
        var f = graph.addNode(NodeType.FORMULA, 0, 0);
        f.formula = "v = 0.0\nrepeat 100000 { v = v * 0.9 + 0.1 }\n@output v";
        f.ensureScriptParsed();
        var ev = new GraphEvaluator(graph);

        // 压低 slice → 挂起 / tiny slice → suspend
        FormulaCompute.beginTick();
        for (int i = 0; i < 200; i++) FormulaCompute.reportYield();
        FormulaCompute.beginTick();
        ev.evaluate(List.of(), Map.of(), 0.05f, new GraphEvaluator.SeatInputState(0, 0, 0, 0, 0));
        boolean spread = FormulaNative.AVAILABLE
            ? (f.formulaNativeStatus == 1 || f.formulaNativeStatus == 4)
            : (f.formulaCarrier != null && !f.formulaCarrier.done);
        assertTrue(spread, "precondition: mid-spread");

        // 编辑成轻公式:新公式应在数 tick 内出 7,旧 carrier 不得续算旧脚本。
        // Edit into a light formula: it must produce 7 within a few ticks; the old
        // carrier must not resume the old script.
        OpExecutor.apply(graph, GraphOp.setFormula(null, 0, f.id, "y = 7\n@output y",
            UUID.randomUUID()), false);
        for (int t = 0; t < 5; t++) {
            FormulaCompute.beginTick();
            ev.evaluate(List.of(), Map.of(), 0.05f, new GraphEvaluator.SeatInputState(0, 0, 0, 0, 0));
            if (Math.abs(ev.getNodeOutput(f.id, 0) - 7f) < 0.0001f) break;
        }
        assertEquals(7f, ev.getNodeOutput(f.id, 0), 0.0001f,
            "edited formula must take over immediately, old carrier must not resume");
    }

    @Test
    @DisplayName("源码锚：三条编辑路径全部接线 invalidateConvergence（防复发封口）")
    void allThreeEditPathsWireInvalidation() throws Exception {
        // 编辑器直改路径在 GUI responder 里,无头不可执行——用源码锚穷举三条接线点
        // (与 GraphBusNameDraftGuardTest 布线源码锚同款纪律)。
        // The editor direct-write path lives in a GUI responder (not headlessly
        // executable) — enumerate the three wiring points by source anchor (same
        // discipline as GraphBusNameDraftGuardTest's wiring anchors).
        var opSrc = java.nio.file.Files.readString(java.nio.file.Path.of(
            "src/main/java/io/github/y15173334444/create_schematic_compute/graph/OpExecutor.java"));
        int opStore = opSrc.indexOf("n.cachedScript = res;");
        int opInval = opSrc.indexOf("n.invalidateConvergence();");
        assertTrue(opStore > 0 && opInval > opStore,
            "SET_FORMULA: invalidation must follow the cachedScript pre-population (the staleness bypass)");

        var edSrc = java.nio.file.Files.readString(java.nio.file.Path.of(
            "src/main/java/io/github/y15173334444/create_schematic_compute/client/editor/NodeEditStateFactory.java"));
        int edStore = edSrc.indexOf("cur.cachedScript = res;");
        int edInval = edSrc.indexOf("cur.invalidateConvergence();");
        assertTrue(edStore > 0 && edInval > edStore,
            "editor direct write: invalidation must follow the cachedScript pre-population");

        var nodeSrc = java.nio.file.Files.readString(java.nio.file.Path.of(
            "src/main/java/io/github/y15173334444/create_schematic_compute/graph/GraphNode.java"));
        int reparse = nodeSrc.indexOf("cachedScript = FormulaParser.parseScript(formula);");
        int nodeInval = nodeSrc.indexOf("invalidateConvergence();", reparse);
        assertTrue(reparse > 0 && nodeInval > reparse,
            "ensureScriptParsed re-parse branch: invalidation must follow the re-parse");
    }
}
