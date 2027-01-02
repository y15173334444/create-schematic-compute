package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.*;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;

import static io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Feedback.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.*;

/** 指南第 1–3 项。配频操作只修改示例槽位，接收读数由探针课的五拍脚本提供。
 *  Guide entries 1–3. Tune only the sample slots. Input uses the probe's five scripted samples. */
final class BasicTutorials {
    static final NodeTutorial CONSTANT = constant();
    static final NodeTutorial REDSTONE_OUTPUT = output();
    static final TutorialLesson.Setup FREQUENCY = new TutorialLesson.Setup(
        List.of(line("open"), line("iron"), line("gold"), line("result")),
        line("invite"), line("task"), line("success"));
    static final Line NEED_IRON = line("need_iron"), NEED_GOLD = line("need_gold"), REVERSED = line("reversed");

    private BasicTutorials() {}

    private static NodeTutorial constant() {
        var twelve = Node.constant("twelve", 0, 12);
        var negative = Node.constant("negative", 0, -3);
        var s = new ControlTutorialScript(CONST);
        String prefix = TutorialUi.PREFIX + "line.const.";
        return new NodeTutorial(CONST.id, List.of(twelve, negative, Node.constant(CONST.id, 1, 1)),
            List.of(), List.of(s.line("intro"), s.line("predict")), List.of(s.demo(twelve, 0)), s.line("result"),
            new Practice(s.line("invite"), s.line("task"), prefix + "invalid", prefix + "occupied"),
            List.of(s.scene("7.5", HINT, "empty"), s.scene(-3, RETRY, "negative", negative),
                s.scene(12, CORRECT, "correct", twelve)), s.panel(s.adjust("value", 7.5f)));
    }

    private static NodeTutorial output() {
        var level = Node.constant("level", 0, 7.5f);
        var negative = Node.constant("negative", 0, -3);
        var high = Node.constant("high", 0, 18);
        var s = new ControlTutorialScript(REDSTONE_OUT, level, negative, high);
        return s.course(null, List.of(s.demo(level, 0)),
            s.scene(0, HINT, "empty"), s.scene(0, RETRY, "negative", negative),
            s.scene(15, RETRY, "high", high), s.scene(8, CORRECT, "correct", level));
    }

    private static Line line(String key) {
        return new Line(TutorialUi.PREFIX + "line.frequency." + key, TutorialUi.PREFIX + "frequency." + key);
    }

    static boolean frequency(NodeTutorial course) {
        return course != null && (course == REDSTONE_OUTPUT || course == InputTutorials.course(REDSTONE_IN));
    }

    // 跳过手调也从完整配对开始。每个图各自持有两份物品。
    // Start wiring with the complete pair even after skipping setup. Each graph owns its stacks.
    static ItemStack[] frequencyPair() {
        return new ItemStack[]{new ItemStack(Items.IRON_INGOT), new ItemStack(Items.GOLD_INGOT)};
    }

    static void setFrequency(GraphNode node) {
        node.itemParams = frequencyPair();
    }
}
