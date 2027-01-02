package io.github.y15173334444.create_schematic_compute.blocks;

import io.github.y15173334444.create_schematic_compute.graph.GraphEvaluator;
import io.github.y15173334444.create_schematic_compute.graph.MotionCommand;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 指令完成帧的输出方向、编码器和动力网切换。 / Shaft direction, encoder and network changes on completion. */
class GearboxOutputTest {

    // 仅替换世界读写与动力网传播，保留真实指令栈和求值钩子。
    // Replace only world I/O and kinetic propagation, keeping the actual queue and evaluation hooks.
    private static final class Gearbox extends CncGearboxBlockEntity {
        Output output;
        List<String> changes;

        Gearbox() { super(BlockPos.ZERO, null); }

        @Override Output appliedOutput() { return output; }
        @Override void writeState(Output next) {
            if (output != next) changes.add(next.name());
            output = next;
        }
        @Override public void detachKinetics() { changes.add("detach"); }
        @Override public void attachKinetics() { changes.add("attach"); }

        void step(float degrees, float meters, float rpm, String... expectedChanges) {
            changes.clear();
            beforeGraphCheck();
            host.evaluator.evaluate(List.of(), host.runtimeState.pidState, .05f);
            afterEvalBroadcast();
            beforeSetChanged();
            assertEquals(degrees, encoderPosition(), .0001f, "degrees");
            assertEquals(meters, encoderPositionMeters(), .00001f, "meters");
            assertEquals(rpm, encoderVelocity(), .0001f, "output RPM");
            assertEquals(List.of(expectedChanges), changes);
        }
    }

    // 与 HostEvalPassRig 一样跳过依赖注册表的构造器。 / Bypass registry lookup as in HostEvalPassRig.
    private static Gearbox gearbox(float rpm, NodeGraph graph) throws ReflectiveOperationException {
        var field = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        var be = (Gearbox) ((sun.misc.Unsafe) field.get(null)).allocateInstance(Gearbox.class);
        var host = new GraphHost(be);
        var hostField = CncGearboxBlockEntity.class.getDeclaredField("host");
        hostField.setAccessible(true);
        hostField.set(be, host);
        var queue = CncGearboxBlockEntity.class.getDeclaredField("commandStack");
        queue.setAccessible(true);
        queue.set(be, new ArrayDeque<MotionCommand>());
        host.graph = graph;
        host.running = true;
        host.evaluator = new GraphEvaluator(graph);
        host.evaluator.restoreSubState(host.runtimeState);
        host.evaluator.setCommandSink(be);
        host.evaluator.setEncoderView(be);
        be.output = CncGearboxBlockEntity.Output.OPEN;
        be.changes = new ArrayList<>();
        be.setSpeed(rpm);
        return be;
    }

    @Test
    void reverseRotationCompletesAt270DegreesAndPulsesOnTheNextEvaluation() throws ReflectiveOperationException {
        var graph = new NodeGraph();
        var trigger = graph.addNode(NodeType.CONST, 0, 0);
        trigger.params[0] = 1;
        var rotate = graph.addNode(NodeType.ROTATE, 100, 0);
        rotate.params[0] = 90;
        rotate.params[1] = 1;
        assertTrue(graph.addConnectionWithPinIds(trigger.id, "float:0", rotate.id, "float:0"));
        var encoder = graph.addNode(NodeType.ENCODER, 200, 0);
        var be = gearbox(100, graph);
        be.step(330, -100f / 512, -100, "REVERSE", "attach");
        be.step(300, -200f / 512, -100);
        be.step(270, -300f / 512, -100);
        assertEquals(0f, be.host.evaluator.getNodeOutput(rotate.id, 0));

        // 下一次求值读到完成脉冲和末帧反馈，随后才分离。 / The next evaluation sees the pulse and final feedback before opening.
        be.step(270, -300f / 512, 0, "detach", "OPEN");
        assertEquals(1f, be.host.evaluator.getNodeOutput(rotate.id, 0));
        assertEquals(270f, be.host.evaluator.getNodeOutput(encoder.id, 0), .0001f);
        assertEquals(-300f / 512, be.host.evaluator.getNodeOutput(encoder.id, 1));
        assertEquals(-100f, be.host.evaluator.getNodeOutput(encoder.id, 2));
        be.step(270, -300f / 512, 0);
        assertEquals(0f, be.host.evaluator.getNodeOutput(rotate.id, 0));
    }

    @Test
    void queuedCommandsReconnectOnlyWhenDirectionChanges() throws ReflectiveOperationException {
        var be = gearbox(64, new NodeGraph());
        be.enqueue(new MotionCommand(NodeType.MOVE, -.25f, 0, 1));
        be.enqueue(new MotionCommand(NodeType.ROTATE, -1, 0, 2));
        be.enqueue(new MotionCommand(NodeType.MOVE, .125f, 0, 3));
        be.enqueue(new MotionCommand(NodeType.MOVE, -.01f, 0, 4));
        be.step(340.8f, -.125f, -64, "REVERSE", "attach");
        be.step(321.6f, -.25f, -64);
        be.step(302.4f, -.375f, -64);
        be.step(321.6f, -.25f, 64, "detach", "FORWARD", "attach");
        be.step(302.4f, -.375f, -64, "detach", "REVERSE", "attach");
        be.step(302.4f, -.375f, 0, "detach", "OPEN");
    }

    @Test
    void waitAndStandingClutchDoNotInheritReverse() throws ReflectiveOperationException {
        var graph = new NodeGraph();
        var clutch = graph.addNode(NodeType.CLUTCH, 0, 0);
        clutch.params[0] = 0;
        var be = gearbox(100, graph);
        be.enqueue(new MotionCommand(NodeType.ROTATE, -1, 0, 1));
        be.enqueue(new MotionCommand(NodeType.WAIT, 1, 0, 2));
        be.step(330, -100f / 512, -100, "REVERSE", "attach");
        be.step(0, 0, 100, "detach", "FORWARD", "attach");
        clutch.params[0] = 1;
        be.step(30, 100f / 512, 100);
        clutch.params[0] = 0;
        be.step(30, 100f / 512, 0, "detach", "OPEN");
    }

    @Test
    void stoppingMidTurnReleasesTheShaftWithoutBookingAnotherTick() throws ReflectiveOperationException {
        for (boolean emergency : List.of(false, true)) {
            var be = gearbox(100, new NodeGraph());
            be.enqueue(new MotionCommand(NodeType.ROTATE, -90, 0, 1));
            be.enqueue(new MotionCommand(NodeType.MOVE, 1, 0, 2));
            be.step(330, -100f / 512, -100, "REVERSE", "attach");
            be.changes.clear();
            be.beforeGraphCheck();
            if (emergency) be.emergencyStop();
            else {
                be.host.running = false;
                be.stopBody(be.host);
            }
            be.beforeSetChanged();
            assertEquals(List.of("detach", "OPEN"), be.changes);
            assertTrue(be.commandStack.isEmpty());
            assertEquals(0f, be.encoderVelocity());
            be.host.running = true;
            be.step(330, -100f / 512, 0);
        }
    }

    @Test
    void noPowerPausesTheQuotaAndReverseFlipsNegativeInput() throws ReflectiveOperationException {
        var be = gearbox(-64, new NodeGraph());
        be.enqueue(new MotionCommand(NodeType.MOVE, -.25f, 0, 1));
        be.step(19.2f, .125f, 64, "REVERSE", "attach");
        be.setSpeed(0);
        be.step(19.2f, .125f, 0);
        be.setSpeed(-64);
        be.step(38.4f, .25f, 64);
        be.step(38.4f, .25f, 0, "detach", "OPEN");
    }
}
