package example.tutorial.client;

import example.tutorial.AverageAddon;
import io.github.y15173334444.create_schematic_compute.api.client.CustomNodeTutorials;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

import java.util.List;

/** 课程只在客户端加载。 / Only the client loads this lesson. */
@EventBusSubscriber(modid = AverageAddon.MOD_ID, value = Dist.CLIENT)
public final class AverageTutorial {
    private static final String KEY = "tutorial.csc_tutorial_example.average.";

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(AverageTutorial::register);
    }

    public static void register() {
        // 传入原先登记的同一个对象。 / Pass the exact object registered during mod construction.
        CustomNodeTutorials.register(AverageAddon.AVERAGE, lesson());
    }

    private static Line line(String step) {
        return new Line(KEY + step, KEY + step + ".caption");
    }

    public static NodeTutorial lesson() {
        // 左列两个常量，右列一个平均值节点。 / Two constants on the left, Average on the right.
        var nodes = List.of(Node.constant("four", 0, 4), Node.constant("eight", 0, 8),
            new Node("mean", AverageAddon.AVERAGE.id(), 1));
        var fourA = new Wire("four", "float:0", "mean", "float:0");
        var fourB = new Wire("four", "float:0", "mean", "float:1");
        var eightA = new Wire("eight", "float:0", "mean", "float:0");
        var eightB = new Wire("eight", "float:0", "mean", "float:1");

        // 每一幕列出全部接线，读数由作者给定。 / Each scene lists all wires and a scripted readout.
        var scenes = List.of(
            new Scene(List.of(), "0", Feedback.HINT, KEY + "task"),
            new Scene(List.of(fourA), "2", Feedback.HINT, KEY + "need_eight"),
            new Scene(List.of(fourB), "2", Feedback.HINT, KEY + "need_eight"),
            new Scene(List.of(eightA), "4", Feedback.HINT, KEY + "need_four"),
            new Scene(List.of(eightB), "4", Feedback.HINT, KEY + "need_four"),
            new Scene(List.of(fourA, fourB), "4", Feedback.RETRY, KEY + "two_fours"),
            new Scene(List.of(eightA, eightB), "8", Feedback.RETRY, KEY + "two_eights"),
            new Scene(List.of(fourA, eightB), "6", Feedback.CORRECT, KEY + "correct"),
            new Scene(List.of(eightA, fourB), "6", Feedback.ALTERNATE, KEY + "swapped"));

        return new NodeTutorial("mean", nodes, List.of(), List.of(line("intro")),
            List.of(new Demo(fourA, line("first")), new Demo(eightB, line("second"))),
            line("result"),
            new Practice(line("invite"), line("task"), KEY + "invalid", KEY + "occupied"),
            scenes);
    }
}
