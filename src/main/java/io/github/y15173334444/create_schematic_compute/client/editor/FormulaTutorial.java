package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Line;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Node;
import io.github.y15173334444.create_schematic_compute.graph.FormulaAst;
import io.github.y15173334444.create_schematic_compute.graph.FormulaParser;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;

import java.util.List;

import static io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Feedback.*;

/** 公式课只检查脚本结构与命名引脚。客户端不运行玩家草稿。
 *  Check script structure and named pins without executing the learner's code. */
final class FormulaTutorial {
    private static final String LINE = TutorialUi.PREFIX + "line.formula.";
    private static final String ASSIGN = "gap = goal - now";
    static final String SCRIPT = ASSIGN + "\n@output gap";
    static final Node TARGET = new Node(NodeType.FORMULA.id, NodeType.FORMULA.id, 0);
    static final List<Line> SETUP = List.of(line("open"), line("default"), line("assign"), line("declare"), line("ready"));
    static final Line INVITE = line("write_invite"), TASK = line("write"), SUCCESS = line("written");
    static final NodeTutorial COURSE = course();

    private FormulaTutorial() {}

    private static Line line(String key) {
        return new Line(LINE + key, TutorialUi.PREFIX + "formula." + key);
    }

    // 每次只显示完整的语句，避免输入半个名字时引脚与诊断反复跳动。
    // Reveal whole statements so partial identifiers never cause pin or diagnostic flicker.
    static String demo(int step, double progress, String original) {
        int completed = step + (progress >= .35 ? 1 : 0);
        return completed < 2 ? original : completed == 2 ? ASSIGN : SCRIPT;
    }

    static void update(GraphNode node, String source) {
        // 与正式编辑相同，空稿和删名也要缩回引脚，不继承旧脚本的占位。
        // Match the native editor when names are removed, including clearing the entire draft.
        node.formula = source;
        var parsed = FormulaParser.parseScript(source);
        node.cachedScript = parsed;
        node.invalidateConvergence();
        node.dynamicInputCount = parsed.inputVars.size();
        node.dynamicOutputCount = Math.max(1, parsed.outputLabels.size());
        node.outputLabels = parsed.outputLabels;
        node.formulaIssues = FormulaParser.validate(source, parsed);
    }

    static String problem(GraphNode node) {
        if (node.formula.isBlank()) return LINE + "blank";
        if (NodeEditStateFactory.hasErrors(node.formulaIssues)) return LINE + "syntax";
        var parsed = node.cachedScript;
        if (parsed.ast == null || parsed.ast.size() != 1
                || !(parsed.ast.getFirst() instanceof FormulaAst.AssignStmt assignment)
                || !assignment.var().equals("gap")) return LINE + "assignment";
        // @output 在语句树外，解析器会合并重复声明。要求恰好一次具名输出。
        // Output declarations are hoisted and deduplicated outside the AST. Require one named output.
        if (!parsed.outputLabels.equals(List.of("gap"))
                || FormulaParser.tokenize(node.formula).stream()
                    .filter(t -> t.type() == FormulaParser.TokType.AT_OUTPUT).count() != 1)
            return LINE + "output_name";
        if (!parsed.inputVars.contains("goal") || !parsed.inputVars.contains("now")
                || parsed.inputVars.size() != 2) return LINE + "input_names";
        if (!assignment.rpn().equals(List.of("goal", "now", '-'))) return LINE + "subtract";
        return null;
    }

    private static NodeTutorial course() {
        var eight = Node.constant("eight", 0, 8);
        var three = Node.constant("three", 0, 3);
        var s = new MathTutorialScript(NodeType.FORMULA, eight, three);
        return s.twoSteps(eight, three,
            s.empty("gap = 0"),
            s.onlyA(eight, "gap = 8", "goal_only"),
            s.onlyA(three, "gap = 3", "goal_low"),
            s.onlyB(three, "gap = -3", "now_only"),
            s.onlyB(eight, "gap = -8", "now_high"),
            s.pair(eight, three, "gap = 5", CORRECT, "correct"),
            s.pair(three, eight, "gap = -5", RETRY, "swapped"),
            s.pair(eight, eight, "gap = 0", RETRY, "both_eight"),
            s.pair(three, three, "gap = 0", RETRY, "both_three"));
    }
}
