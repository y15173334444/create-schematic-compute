package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Node;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;

import static io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Feedback.*;

/** 双输入运算课。接线和反馈沿用附属课程的声明。 / Two-input math lessons share the addon lesson format. */
final class ArithmeticTutorials {
    private static final Node FIVE = Node.constant("five", 0, 5);
    private static final Node THREE = Node.constant("three", 0, 3);
    private static final Node EIGHT = Node.constant("eight", 0, 8);
    private static final Node FOUR = Node.constant("four", 0, 4);
    private static final Node TWO = Node.constant("two", 0, 2);
    private static final Node NEGATIVE_FIVE = Node.constant("negative_five", 0, -5);
    private static final Node NEGATIVE_TWO = Node.constant("negative_two", 0, -2);

    static final NodeTutorial ADD = add();
    static final NodeTutorial SUB = subtract();
    static final NodeTutorial MUL = multiply();
    static final NodeTutorial DIV = divide();
    static final NodeTutorial MOD = modulo();
    static final NodeTutorial POW = power();
    static final NodeTutorial ROOT = root();
    static final NodeTutorial INTERP = comparisonRouter();

    private ArithmeticTutorials() {}

    // 两个输入各有三种接法。逐项预写读数和反馈，不在客户端执行节点。
    // Each input has three states. Script each readout and response without running nodes on the client.
    private static NodeTutorial add() {
        var s = new MathTutorialScript(NodeType.ADD, FIVE, THREE);
        return s.prewired(s.toB(THREE), s.toA(FIVE),
            s.empty("0 + 0 = 0"),
            s.onlyB(THREE, "0 + 3 = 3", "wire_a"),
            s.onlyA(THREE, "3 + 0 = 3", "wire_b"),
            s.onlyA(FIVE, "5 + 0 = 5", "finish_b"),
            s.onlyB(FIVE, "0 + 5 = 5", "finish_a"),
            s.pair(THREE, THREE, "3 + 3 = 6", RETRY, "need_five"),
            s.pair(FIVE, THREE, "5 + 3 = 8", CORRECT, "correct"),
            s.pair(THREE, FIVE, "3 + 5 = 8", ALTERNATE, "swapped"),
            s.pair(FIVE, FIVE, "5 + 5 = 10", ALTERNATE, "doubled"));
    }

    private static NodeTutorial subtract() {
        var s = new MathTutorialScript(NodeType.SUB, EIGHT, THREE);
        return s.prewired(s.toA(EIGHT), s.toB(THREE),
            s.empty("0 - 0 = 0"),
            s.onlyA(EIGHT, "8 - 0 = 8", "eight_a"),
            s.onlyB(EIGHT, "0 - 8 = -8", "eight_b"),
            s.onlyA(THREE, "3 - 0 = 3", "three_a"),
            s.onlyB(THREE, "0 - 3 = -3", "three_b"),
            s.pair(EIGHT, THREE, "8 - 3 = 5", CORRECT, "correct"),
            s.pair(THREE, EIGHT, "3 - 8 = -5", RETRY, "swapped"),
            s.pair(EIGHT, EIGHT, "8 - 8 = 0", RETRY, "both_eight"),
            s.pair(THREE, THREE, "3 - 3 = 0", RETRY, "both_three"));
    }

    private static NodeTutorial multiply() {
        var s = new MathTutorialScript(NodeType.MUL, FOUR, THREE);
        return s.twoSteps(FOUR, THREE,
            s.empty("0 × 0 = 0"),
            s.onlyA(FOUR, "4 × 0 = 0", "four_a"),
            s.onlyB(FOUR, "0 × 4 = 0", "four_b"),
            s.onlyA(THREE, "3 × 0 = 0", "three_a"),
            s.onlyB(THREE, "0 × 3 = 0", "three_b"),
            s.pair(FOUR, THREE, "4 × 3 = 12", CORRECT, "correct"),
            s.pair(THREE, FOUR, "3 × 4 = 12", ALTERNATE, "swapped"),
            s.pair(FOUR, FOUR, "4 × 4 = 16", RETRY, "both_four"),
            s.pair(THREE, THREE, "3 × 3 = 9", RETRY, "both_three"));
    }

    private static NodeTutorial divide() {
        var s = new MathTutorialScript(NodeType.DIV, EIGHT, TWO);
        // B 为零时展示节点的保护输出，避免写成除以零的等式。
        // Show the node's fallback for a zero divisor, never a division-by-zero equation.
        String guarded = "B = 0 → 0";
        return s.prewired(s.toA(EIGHT), s.toB(TWO),
            s.empty(guarded),
            s.onlyA(EIGHT, guarded, "eight_a"),
            s.onlyB(EIGHT, "0 ÷ 8 = 0", "eight_b"),
            s.onlyA(TWO, guarded, "two_a"),
            s.onlyB(TWO, "0 ÷ 2 = 0", "two_b"),
            s.pair(EIGHT, TWO, "8 ÷ 2 = 4", CORRECT, "correct"),
            s.pair(TWO, EIGHT, "2 ÷ 8 = 0.25", RETRY, "swapped"),
            s.pair(EIGHT, EIGHT, "8 ÷ 8 = 1", RETRY, "both_eight"),
            s.pair(TWO, TWO, "2 ÷ 2 = 1", RETRY, "both_two"));
    }

    private static NodeTutorial modulo() {
        var s = new MathTutorialScript(NodeType.MOD, NEGATIVE_FIVE, THREE);
        String guarded = "B = 0 → 0";
        return s.prewired(s.toA(NEGATIVE_FIVE), s.toB(THREE),
            s.empty(guarded),
            s.onlyA(NEGATIVE_FIVE, guarded, "negative_a"),
            s.onlyB(NEGATIVE_FIVE, "0 % -5 = 0", "negative_b"),
            s.onlyA(THREE, guarded, "three_a"),
            s.onlyB(THREE, "0 % 3 = 0", "three_b"),
            s.pair(NEGATIVE_FIVE, THREE, "-5 % 3 = -2", CORRECT, "correct"),
            s.pair(THREE, NEGATIVE_FIVE, "3 % -5 = 3", RETRY, "swapped"),
            s.pair(NEGATIVE_FIVE, NEGATIVE_FIVE, "-5 % -5 = 0", RETRY, "both_negative"),
            s.pair(THREE, THREE, "3 % 3 = 0", RETRY, "both_three"));
    }

    private static NodeTutorial power() {
        var s = new MathTutorialScript(NodeType.POW, NEGATIVE_TWO, THREE);
        // 按节点规则显示底数的绝对值和零指数结果。 / Show the absolute base and the zero exponent explicitly.
        return s.prewired(s.toA(NEGATIVE_TWO), s.toB(THREE),
            s.empty("0 ^ 0 → 1"),
            s.onlyA(NEGATIVE_TWO, "|-2| ^ 0 = 1", "negative_a"),
            s.onlyB(NEGATIVE_TWO, "0 ^ -2 → 0", "negative_b"),
            s.onlyA(THREE, "3 ^ 0 = 1", "three_a"),
            s.onlyB(THREE, "0 ^ 3 = 0", "three_b"),
            s.pair(NEGATIVE_TWO, THREE, "|-2| ^ 3 = 8", CORRECT, "correct"),
            s.pair(THREE, NEGATIVE_TWO, "3 ^ -2 ≈ 0.1111", RETRY, "swapped"),
            s.pair(NEGATIVE_TWO, NEGATIVE_TWO, "|-2| ^ -2 = 0.25", RETRY, "both_negative"),
            s.pair(THREE, THREE, "3 ^ 3 = 27", RETRY, "both_three"));
    }

    private static NodeTutorial root() {
        var s = new MathTutorialScript(NodeType.ROOT, EIGHT, THREE);
        String guarded = "B = 0 → 0";
        return s.prewired(s.toA(EIGHT), s.toB(THREE),
            s.empty(guarded),
            s.onlyA(EIGHT, guarded, "eight_a"),
            s.onlyB(EIGHT, "0 ^ (1/8) = 0", "eight_b"),
            s.onlyA(THREE, guarded, "three_a"),
            s.onlyB(THREE, "0 ^ (1/3) = 0", "three_b"),
            s.pair(EIGHT, THREE, "8 ^ (1/3) = 2", CORRECT, "correct"),
            s.pair(THREE, EIGHT, "3 ^ (1/8) ≈ 1.1472", RETRY, "swapped"),
            s.pair(EIGHT, EIGHT, "8 ^ (1/8) ≈ 1.2968", RETRY, "both_eight"),
            s.pair(THREE, THREE, "3 ^ (1/3) ≈ 1.4422", RETRY, "both_three"));
    }

    private static NodeTutorial comparisonRouter() {
        var s = new MathTutorialScript(NodeType.INTERP, EIGHT, THREE);
        // 两个输入的标签都是“输入”。仅用 A 和 B 指代对应的输出。
        // Both inputs are labeled "in". Reserve A and B for the two outputs.
        return s.twoSteps(THREE, EIGHT,
            s.empty("A = 0  B = 0"),
            s.onlyA(EIGHT, "A = 8  B = 0", "eight_top"),
            s.onlyB(EIGHT, "A = 0  B = 8", "eight_bottom"),
            s.onlyA(THREE, "A = 3  B = 0", "three_top"),
            s.onlyB(THREE, "A = 0  B = 3", "three_bottom"),
            s.pair(THREE, EIGHT, "A = 0  B = 5", CORRECT, "correct"),
            s.pair(EIGHT, THREE, "A = 5  B = 0", RETRY, "swapped"),
            s.pair(EIGHT, EIGHT, "A = 0  B = 0", RETRY, "both_eight"),
            s.pair(THREE, THREE, "A = 0  B = 0", RETRY, "both_three"));
    }
}
