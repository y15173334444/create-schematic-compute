package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.*;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeCategory;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.Vec3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Feedback.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.*;

/** 指南第 102–111 项。向量拆分复用五拍探针，其余课程按接线查示例读数。
 *  Guide entries 102–111. Split uses the five-tick probe. Other lessons look up readings by wiring. */
final class VectorTutorials {
    private static final Node TWELVE = Node.constant("twelve", 0, 12);
    static final Node FULL = new Node("full", VEC3_CONST.id, 0);
    private static final Node U = new Node("u", VEC3_CONST.id, 0);
    private static final Node V = new Node("v", VEC3_CONST.id, 0);
    private static final Node X = new Node("axisX", VEC3_CONST.id, 0);
    private static final Node Y = new Node("axisY", VEC3_CONST.id, 0);
    private static final Node ZERO = new Node("zero", VEC3_CONST.id, 0);
    private static final Map<Node, Vec3f> SAMPLES = Map.of(
        FULL, new Vec3f(3, 4, 12), U, new Vec3f(3, 4, 0), V, new Vec3f(1, 2, 3),
        X, new Vec3f(1, 0, 0), Y, new Vec3f(0, 1, 0), ZERO, Vec3f.ZERO);

    static final NodeTutorial CONSTANT = constant();
    static final NodeTutorial JOIN = join();
    // 行为 A，列为 B。两轴均依次取空线、上方源、下方源。不在客户端计算向量运算。
    // Rows are A and columns are B. Each axis lists unwired, upper and lower. No client-side vector math.
    static final NodeTutorial ADD = pair(VEC3_ADD, U, V, new String[][]{
        {"(0, 0, 0)", "(3, 4, 0)", "(1, 2, 3)"},
        {"(3, 4, 0)", "(6, 8, 0)", "(4, 6, 3)"},
        {"(1, 2, 3)", "(4, 6, 3)", "(2, 4, 6)"}});
    static final NodeTutorial SUB = pair(VEC3_SUB, U, V, new String[][]{
        {"(0, 0, 0)", "(-3, -4, 0)", "(-1, -2, -3)"},
        {"(3, 4, 0)", "(0, 0, 0)", "(2, 2, -3)"},
        {"(1, 2, 3)", "(-2, -2, 3)", "(0, 0, 0)"}});
    static final NodeTutorial SCALE = scale();
    static final NodeTutorial DOT = pair(VEC3_DOT, X, Y, new String[][]{
        {"0", "0", "0"}, {"0", "1", "0"}, {"0", "0", "1"}});
    static final NodeTutorial CROSS = pair(VEC3_CROSS, X, Y, new String[][]{
        {"(0, 0, 0)", "(0, 0, 0)", "(0, 0, 0)"},
        {"(0, 0, 0)", "(0, 0, 0)", "(0, 0, 1)"},
        {"(0, 0, 0)", "(0, 0, -1)", "(0, 0, 0)"}});
    static final NodeTutorial LENGTH = unary(VEC3_LENGTH, "0", "5");
    static final NodeTutorial NORMALIZE = unary(VEC3_NORMALIZE, "(0, 0, 0)", "(0.6, 0.8, 0)");

    private VectorTutorials() {}

    static boolean contains(NodeTutorial course) {
        if (course == null) return false;
        var type = NodeType.BY_ID.get(course.target());
        return type != null && NodeCategory.of(type) == NodeCategory.VECTOR && TutorialRegistry.builtIn(type) == course;
    }

    static void configure(GraphNode node, Node spec) {
        var sample = SAMPLES.get(spec);
        if (sample == null) return; // 主讲节点由手调面板设值。 / The panel sets the target's own values.
        node.params[0] = sample.x();
        node.params[1] = sample.y();
        node.params[2] = sample.z();
    }

    private static NodeTutorial constant() {
        var s = new ControlTutorialScript(VEC3_CONST, TWELVE);
        var panel = s.panel(s.adjust("x", 3), s.adjust("y", 4));
        return s.course(panel, List.of(s.demo(TWELVE, 2)), VEC3_CONST.id,
            s.scene("(3, 4, 0)", HINT, "empty"),
            s.scene("(12, 4, 0)", RETRY, "wrong_x", TWELVE),
            s.scene("(3, 12, 0)", RETRY, "wrong_y", null, TWELVE),
            s.scene("(12, 12, 0)", RETRY, "wrong_xy", TWELVE, TWELVE),
            s.scene("(12, 4, 12)", RETRY, "wrong_x", TWELVE, null, TWELVE),
            s.scene("(3, 12, 12)", RETRY, "wrong_y", null, TWELVE, TWELVE),
            s.scene("(12, 12, 12)", RETRY, "wrong_xy", TWELVE, TWELVE, TWELVE),
            s.scene("(3, 4, 12)", CORRECT, "correct", null, null, TWELVE));
    }

    private static NodeTutorial join() {
        var three = Node.constant("three", 0, 3);
        var four = Node.constant("four", 0, 4);
        var s = new ControlTutorialScript(VEC3_JOIN, three, four, TWELVE);
        var scenes = new ArrayList<Scene>();
        // 预列每个分量的四种来源，先提示接错的轴，再补空轴。通关不依赖接线先后。
        // Enumerate four choices per component. Fix misplaced wires before filling gaps, in any order.
        Node[] options = {null, three, four, TWELVE};
        for (Node x : options) for (Node y : options) for (Node z : options) {
            String readout = "(" + component(x) + ", " + component(y) + ", " + component(z) + ")";
            String wrong = x != null && x != three ? "wrong_x" : y != null && y != four ? "wrong_y"
                : z != null && z != TWELVE ? "wrong_z" : null;
            String missing = x == null ? "need_x" : y == null ? "need_y" : z == null ? "need_z" : null;
            scenes.add(s.scene(readout, wrong != null ? RETRY : missing != null ? HINT : CORRECT,
                wrong != null ? wrong : missing != null ? missing : "correct", x, y, z));
        }
        return s.course(null, List.of(s.demo(three, 0), s.demo(four, 1), s.demo(TWELVE, 2)), scenes.toArray(Scene[]::new));
    }

    private static int component(Node source) { return source == null ? 0 : (int) source.value(); }

    private static NodeTutorial pair(NodeType type, Node first, Node second, String[][] readings) {
        var s = new ControlTutorialScript(type, first, second);
        boolean commutative = type == VEC3_ADD || type == VEC3_DOT;
        return s.course(null, List.of(s.demo(first, 0), s.demo(second, 1)), "vector",
            s.scene(readings[0][0], HINT, "empty"),
            s.scene(readings[1][0], HINT, "only_a", first),
            s.scene(readings[2][0], HINT, "only_a", second),
            s.scene(readings[0][1], HINT, "only_b", null, first),
            s.scene(readings[0][2], HINT, "only_b", null, second),
            s.scene(readings[1][1], RETRY, "same", first, first),
            s.scene(readings[2][2], RETRY, "same", second, second),
            s.scene(readings[2][1], commutative ? ALTERNATE : RETRY, "swapped", second, first),
            s.scene(readings[1][2], CORRECT, "correct", first, second));
    }

    private static NodeTutorial scale() {
        var negative = Node.constant("negative", 0, -2);
        var half = Node.constant("half", 0, .5f);
        var s = new ControlTutorialScript(VEC3_SCALE, U, negative, half);
        return s.course(null, List.of(s.demo(U, 0), s.demo(negative, 1)), VEC3_SCALE.id,
            s.scene("(0, 0, 0)", HINT, "empty"),
            s.scene("(0, 0, 0)", HINT, "need_k", U),
            s.scene("(0, 0, 0)", HINT, "need_vector", null, negative),
            s.scene("(0, 0, 0)", HINT, "need_vector", null, half),
            s.scene("(1.5, 2, 0)", RETRY, "half", U, half),
            s.scene("(-6, -8, 0)", CORRECT, "correct", U, negative));
    }

    private static NodeTutorial unary(NodeType type, String zero, String result) {
        var s = new ControlTutorialScript(type, U, ZERO);
        return s.course(null, List.of(s.demo(U, 0)), "vector",
            s.scene(zero, HINT, "empty"), s.scene(zero, RETRY, "zero", ZERO),
            s.scene(result, CORRECT, "correct", U));
    }
}
