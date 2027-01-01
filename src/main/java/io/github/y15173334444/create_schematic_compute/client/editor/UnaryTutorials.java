package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Node;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;

import static io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Feedback.*;

/** 单输入练习。近似读数保留四位小数，定义域外的 0 是节点的保护输出。
 *  Single-input exercises. Round approximations to four decimals. Out-of-domain zeros are node fallbacks. */
final class UnaryTutorials {
    static final NodeTutorial ABS = course(NodeType.ABS, "|0| = 0",
        new Choice(-5, "|-5| = 5"), new Choice(3, "|3| = 3"));
    static final NodeTutorial CEIL = course(NodeType.CEIL, "ceil(0) = 0",
        new Choice(-1.2f, "ceil(-1.2) = -1"), new Choice(1.2f, "ceil(1.2) = 2"));
    static final NodeTutorial FLOOR = course(NodeType.FLOOR, "floor(0) = 0",
        new Choice(-1.2f, "floor(-1.2) = -2"), new Choice(1.2f, "floor(1.2) = 1"));

    static final NodeTutorial ROUND = course(NodeType.ROUND, "round(0, 1) = 0",
        new Choice(-1.25f, "round(-1.25, 1) = -1.2"), new Choice(1.25f, "round(1.25, 1) = 1.3"));
    static final NodeTutorial SIN = course(NodeType.SIN, "sin(0°) = 0",
        new Choice(30, "sin(30°) = 0.5"), new Choice(-30, "sin(-30°) = -0.5"), new Choice(150, "sin(150°) = 0.5"));
    static final NodeTutorial COS = course(NodeType.COS, "cos(0°) = 1",
        new Choice(60, "cos(60°) = 0.5"), new Choice(120, "cos(120°) = -0.5"));
    static final NodeTutorial TAN = course(NodeType.TAN, "tan(0°) = 0",
        new Choice(45, "tan(45°) = 1"), new Choice(-45, "tan(-45°) = -1"));
    static final NodeTutorial ASIN = course(NodeType.ASIN, "asin(0) = 0°",
        new Choice(.5f, "asin(0.5) = 30°"), new Choice(2, fallback("asin(2)")));
    static final NodeTutorial ACOS = course(NodeType.ACOS, "acos(0) = 90°",
        new Choice(-.5f, "acos(-0.5) = 120°"), new Choice(2, fallback("acos(2)")));
    static final NodeTutorial SINH = course(NodeType.SINH, "sinh(0) = 0",
        new Choice(1, "sinh(1) ≈ 1.1752"), new Choice(-1, "sinh(-1) ≈ -1.1752"));
    static final NodeTutorial COSH = course(NodeType.COSH, "cosh(0) = 1",
        new Choice(-1, "cosh(-1) ≈ 1.5431"), new Choice(0, "cosh(0) = 1"), new Choice(1, "cosh(1) ≈ 1.5431"));
    static final NodeTutorial SQRT = course(NodeType.SQRT, "√0 = 0",
        new Choice(9, "√9 = 3"), new Choice(-9, fallback("√(-9)")));
    static final NodeTutorial LN = course(NodeType.LN, fallback("ln(0)"),
        new Choice(2, "ln(2) ≈ 0.6931"), new Choice(-2, fallback("ln(-2)")));
    static final NodeTutorial LOG = course(NodeType.LOG, fallback("log10(0)"),
        new Choice(100, "log10(100) = 2"), new Choice(.1f, "log10(0.1) = -1"));
    static final NodeTutorial EXP = course(NodeType.EXP, "exp(0) = 1",
        new Choice(1, "exp(1) ≈ 2.7183"), new Choice(-1, "exp(-1) ≈ 0.3679"));
    static final NodeTutorial SEC = course(NodeType.SEC, "sec(0°) = 1",
        new Choice(60, "sec(60°) = 2"), new Choice(90, fallback("sec(90°)")));
    static final NodeTutorial CSC = course(NodeType.CSC, fallback("csc(0°)"),
        new Choice(30, "csc(30°) = 2"), new Choice(180, fallback("csc(180°)")));
    static final NodeTutorial COT = course(NodeType.COT, fallback("cot(0°)"),
        new Choice(45, "cot(45°) = 1"), new Choice(0, fallback("cot(0°)")));

    private UnaryTutorials() {}

    // 箭头表示节点的回退行为，避免把未定义的算式写成数学等式。
    // An arrow identifies the fallback without asserting a mathematical equality.
    private static String fallback(String expression) { return expression + " → 0"; }

    private record Choice(float value, String readout) {}

    private static NodeTutorial course(NodeType type, String empty, Choice example, Choice other) {
        return course(type, empty, example, other, null);
    }

    private static NodeTutorial course(NodeType type, String empty, Choice example, Choice other, Choice alternate) {
        var first = Node.constant("example", 0, example.value());
        var second = Node.constant("other", 0, other.value());
        var third = alternate == null ? null : Node.constant("alternate", 0, alternate.value());
        Node[] sources = third == null ? new Node[]{first, second} : new Node[]{first, second, third};
        var controls = new ControlTutorialScript(type);
        var panel = type == NodeType.ROUND ? controls.panel(controls.adjust("decimals", 1)) : null;
        var script = new MathTutorialScript(type, panel, sources);
        var solved = script.singleChoice(first, example.readout(), CORRECT, "correct");
        var retry = script.singleChoice(second, other.readout(), RETRY, "retry");
        if (third == null) return script.single(first, script.empty(empty), solved, retry);
        return script.single(first, script.empty(empty), solved, retry,
            script.singleChoice(third, alternate.readout(), ALTERNATE, "alternate"));
    }
}
