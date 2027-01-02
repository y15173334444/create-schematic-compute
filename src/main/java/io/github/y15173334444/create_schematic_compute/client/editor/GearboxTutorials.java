package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Node;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;

import java.util.List;

import static io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Feedback.*;

/** 数控齿轮箱的接合请求与输出轴反馈。三种运动指令共用时序课的回放。
 *  CNC gearbox engagement and output feedback. The three command lessons use timing playback. */
final class GearboxTutorials {
    private static final Node HALF = Node.constant("half", 0, .5f);
    private static final Node ONE = Node.constant("one", 0, 1);

    static final NodeTutorial CLUTCH = clutch();
    static final NodeTutorial ENCODER = encoder();

    private GearboxTutorials() {}

    private static NodeTutorial clutch() {
        var s = new ControlTutorialScript(NodeType.CLUTCH, HALF, ONE);
        return s.course(s.panel(s.adjust("engaged", 1)), List.of(s.demo(HALF, 0)),
            s.scene(1, HINT, "empty"),
            s.scene(1, RETRY, "high", ONE),
            s.scene(0, CORRECT, "correct", HALF));
    }

    private static NodeTutorial encoder() {
        // 每种接法从同一时刻取样：接合后以 64 RPM 正转四刻。复位仅清两种位置。
        // Sample each route after four engaged ticks at +64 RPM. Reset clears only the positions.
        var s = new ControlTutorialScript(NodeType.ENCODER, HALF, ONE);
        String moving = "76.8° · 0.5 m · 64 RPM";
        return s.course(null, List.of(s.demo(ONE, 0)),
            s.scene(moving, HINT, "empty"),
            s.scene(moving, RETRY, "threshold", HALF),
            s.scene("0° · 0 m · 64 RPM", CORRECT, "correct", ONE));
    }
}
