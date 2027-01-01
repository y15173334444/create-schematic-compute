package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Node;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;

import static io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Feedback.*;

/** 比较课只按接线查表，读数和练习反馈均由脚本指定。
 *  Comparison lessons look up scripted readouts and feedback by wiring alone. */
final class ComparisonTutorials {
    private static final Node SEVEN = Node.constant("seven", 0, 7);
    private static final Node FIVE = Node.constant("five", 0, 5);
    private static final Node ZERO = Node.constant("zero", 0, 0);
    private static final Node HALF = Node.constant("half", 0, 0.005f);
    private static final Node EDGE = Node.constant("edge", 0, 0.01f);

    static final NodeTutorial GT = greaterThan();
    static final NodeTutorial LT = lessThan();
    static final NodeTutorial GE = greaterOrEqual();
    static final NodeTutorial LE = lessOrEqual();
    static final NodeTutorial EQ = equal();

    private ComparisonTutorials() {}

    private static NodeTutorial greaterThan() {
        var s = new MathTutorialScript(NodeType.GT, SEVEN, FIVE);
        return s.twoSteps(SEVEN, FIVE,
            s.empty("0 > 0 → 0"),
            s.onlyA(SEVEN, "7 > 0 → 1", "seven_a"),
            s.onlyB(SEVEN, "0 > 7 → 0", "seven_b"),
            s.onlyA(FIVE, "5 > 0 → 1", "five_a"),
            s.onlyB(FIVE, "0 > 5 → 0", "five_b"),
            s.pair(SEVEN, SEVEN, "7 > 7 → 0", RETRY, "seven_seven"),
            s.pair(SEVEN, FIVE, "7 > 5 → 1", CORRECT, "seven_five"),
            s.pair(FIVE, SEVEN, "5 > 7 → 0", RETRY, "five_seven"),
            s.pair(FIVE, FIVE, "5 > 5 → 0", RETRY, "five_five"));
    }

    private static NodeTutorial lessThan() {
        var s = new MathTutorialScript(NodeType.LT, SEVEN, FIVE);
        return s.twoSteps(FIVE, SEVEN,
            s.empty("0 < 0 → 0"),
            s.onlyA(SEVEN, "7 < 0 → 0", "seven_a"),
            s.onlyB(SEVEN, "0 < 7 → 1", "seven_b"),
            s.onlyA(FIVE, "5 < 0 → 0", "five_a"),
            s.onlyB(FIVE, "0 < 5 → 1", "five_b"),
            s.pair(SEVEN, SEVEN, "7 < 7 → 0", RETRY, "seven_seven"),
            s.pair(SEVEN, FIVE, "7 < 5 → 0", RETRY, "seven_five"),
            s.pair(FIVE, SEVEN, "5 < 7 → 1", CORRECT, "five_seven"),
            s.pair(FIVE, FIVE, "5 < 5 → 0", RETRY, "five_five"));
    }

    private static NodeTutorial greaterOrEqual() {
        var s = new MathTutorialScript(NodeType.GE, SEVEN, FIVE);
        return s.twoSteps(FIVE, FIVE,
            s.empty("0 >= 0 → 1"),
            s.onlyA(SEVEN, "7 >= 0 → 1", "seven_a"),
            s.onlyB(SEVEN, "0 >= 7 → 0", "seven_b"),
            s.onlyA(FIVE, "5 >= 0 → 1", "five_a"),
            s.onlyB(FIVE, "0 >= 5 → 0", "five_b"),
            s.pair(SEVEN, SEVEN, "7 >= 7 → 1", ALTERNATE, "seven_seven"),
            s.pair(SEVEN, FIVE, "7 >= 5 → 1", ALTERNATE, "seven_five"),
            s.pair(FIVE, SEVEN, "5 >= 7 → 0", RETRY, "five_seven"),
            s.pair(FIVE, FIVE, "5 >= 5 → 1", CORRECT, "five_five"));
    }

    private static NodeTutorial lessOrEqual() {
        var s = new MathTutorialScript(NodeType.LE, SEVEN, FIVE);
        return s.twoSteps(FIVE, FIVE,
            s.empty("0 <= 0 → 1"),
            s.onlyA(SEVEN, "7 <= 0 → 0", "seven_a"),
            s.onlyB(SEVEN, "0 <= 7 → 1", "seven_b"),
            s.onlyA(FIVE, "5 <= 0 → 0", "five_a"),
            s.onlyB(FIVE, "0 <= 5 → 1", "five_b"),
            s.pair(SEVEN, SEVEN, "7 <= 7 → 1", ALTERNATE, "seven_seven"),
            s.pair(SEVEN, FIVE, "7 <= 5 → 0", RETRY, "seven_five"),
            s.pair(FIVE, SEVEN, "5 <= 7 → 1", ALTERNATE, "five_seven"),
            s.pair(FIVE, FIVE, "5 <= 5 → 1", CORRECT, "five_five"));
    }

    // 接上常量 0 和留空时的读数相同，但只有接满两端才能通过。
    // A wired zero reads the same as an empty input, but passing requires both wires.
    private static NodeTutorial equal() {
        var s = new MathTutorialScript(NodeType.EQ, ZERO, HALF, EDGE);
        return s.twoSteps(ZERO, HALF,
            s.empty("0 ≈ 0 → 1"),
            s.onlyA(ZERO, "0 ≈ 0 → 1", "zero_a"),
            s.onlyB(ZERO, "0 ≈ 0 → 1", "zero_b"),
            s.onlyA(HALF, "0.005 ≈ 0 → 1", "half_a"),
            s.onlyB(HALF, "0 ≈ 0.005 → 1", "half_b"),
            s.onlyA(EDGE, "0.01 ≈ 0 → 0", "edge_a"),
            s.onlyB(EDGE, "0 ≈ 0.01 → 0", "edge_b"),
            s.pair(ZERO, ZERO, "0 ≈ 0 → 1", ALTERNATE, "zero_zero"),
            s.pair(ZERO, HALF, "0 ≈ 0.005 → 1", CORRECT, "zero_half"),
            s.pair(ZERO, EDGE, "0 ≈ 0.01 → 0", RETRY, "zero_edge"),
            s.pair(HALF, ZERO, "0.005 ≈ 0 → 1", ALTERNATE, "half_zero"),
            s.pair(HALF, HALF, "0.005 ≈ 0.005 → 1", ALTERNATE, "half_half"),
            s.pair(HALF, EDGE, "0.005 ≈ 0.01 → 1", ALTERNATE, "half_edge"),
            s.pair(EDGE, ZERO, "0.01 ≈ 0 → 0", RETRY, "edge_zero"),
            s.pair(EDGE, HALF, "0.01 ≈ 0.005 → 1", ALTERNATE, "edge_half"),
            s.pair(EDGE, EDGE, "0.01 ≈ 0.01 → 1", ALTERNATE, "edge_edge"));
    }
}
