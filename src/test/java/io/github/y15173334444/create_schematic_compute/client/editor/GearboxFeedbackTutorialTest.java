package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Port;
import io.github.y15173334444.create_schematic_compute.graph.GraphEvaluator;
import io.github.y15173334444.create_schematic_compute.graph.KineticEncoderView;
import io.github.y15173334444.create_schematic_compute.graph.MotionQuota;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.CLUTCH;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.ENCODER;
import static org.junit.jupiter.api.Assertions.*;

/** 第 87、88 项。用同一对常量区分离合的参数覆盖和编码器的电平复位。
 *  Entries 87 and 88. The same constants exercise a clutch override and a level-triggered reset. */
class GearboxFeedbackTutorialTest {
    private static final Port HALF = new Port("half", "float:0");
    private static final Port ONE = new Port("one", "float:0");

    @Test
    void halfOverridesManualEngagementAndDisconnectRestoresIt() {
        exercise(CLUTCH, HALF, ONE);
    }

    @Test
    void onlyHighResetClearsBothPositionsAndLeavesSpeedAlone() {
        exercise(ENCODER, ONE, HALF);
    }

    private static void exercise(NodeType type, Port correct, Port retry) {
        var course = TutorialRegistry.builtIn(type);
        assertNotNull(course);
        TutorialGraphs.validate(course, type.id);
        var input = new Port(type.id, "float:0");
        for (var layout : List.of(new TutorialUi.Layout(320, 240), new TutorialUi.Layout(854, 480))) {
            var lesson = new TutorialLesson(course);
            var canvas = new TutorialCanvas(null, course);
            var area = layout.canvas();
            canvas.layout(area.x(), area.y(), area.w(), area.h());
            if (type == CLUTCH) {
                assertEquals("engaged", course.panel().goals().getFirst().key());
                lesson.skipPanel();
            } else assertNull(course.panel());
            assertEquals(INTRO, lesson.phase());
            checkReading(canvas, lesson, input, null);
            assertTrue(canvas.output(HALF).y() < canvas.output(ONE).y());
            var pin = canvas.pinCenter(input, true);
            if (type == CLUTCH) assertTrue(pin.x() > canvas.input(input).x());
            else assertEquals(canvas.input(input), pin);

            for (var line : course.intro()) lesson.advance();
            assertEquals(correct, lesson.demoWire().from());
            assertEquals(input, lesson.demoWire().to());
            lesson.tick(TutorialLesson.DEMO_MS);
            assertEquals(RESULT, lesson.phase());
            checkReading(canvas, lesson, input, correct);
            lesson.replay();
            checkReading(canvas, lesson, input, null);
            lesson.skipDemo();
            checkReading(canvas, lesson, input, correct);
            lesson.advance();
            lesson.practice();
            checkReading(canvas, lesson, input, null);

            drag(canvas, lesson, retry, input);
            assertEquals(PRACTICE, lesson.phase());
            assertEquals(TutorialMotion.RETRY, lesson.motion());
            checkReading(canvas, lesson, input, retry);
            drag(canvas, lesson, correct, input);
            assertEquals(course.practice().occupied(), lesson.lineKey());
            checkReading(canvas, lesson, input, retry);
            assertTrue(canvas.deleteHovered(pin.x(), pin.y(), lesson));
            checkReading(canvas, lesson, input, null);
            drag(canvas, lesson, correct, input);
            assertEquals(PASSED, lesson.phase());
            assertEquals(TutorialMotion.CORRECT, lesson.motion());
            checkReading(canvas, lesson, input, correct);
        }
    }

    private static void drag(TutorialCanvas canvas, TutorialLesson lesson, Port source, Port input) {
        var start = canvas.pinCenter(source, false);
        var end = canvas.pinCenter(input, true);
        assertTrue(canvas.click(start.x(), start.y(), 0, lesson));
        assertTrue(canvas.dragging());
        canvas.release(end.x(), end.y(), 0, lesson);
        assertFalse(canvas.dragging());
    }

    private static void checkReading(TutorialCanvas canvas, TutorialLesson lesson, Port input, Port source) {
        var graph = canvas.preview(lesson);
        var node = graph.nodes.stream().filter(n -> n.type.id.equals(input.node())).findFirst().orElseThrow();
        assertEquals(1, TutorialGraphs.visibleInputs(node));
        assertEquals(node.type == CLUTCH ? 1 : 3, TutorialGraphs.visibleOutputs(node));
        for (int i = 0; i < TutorialGraphs.visibleOutputs(node); i++) assertEquals("float:" + i, node.outputPinId(i));
        assertEquals(source, lesson.source(input));
        assertEquals(source == null ? 0 : 1, graph.connections.size());
        if (source != null) {
            var wire = graph.connections.getFirst();
            assertEquals(source.pinId(), wire.fromPinId);
            assertEquals(node.id, wire.toId);
            assertEquals(input.pinId(), wire.toPinId);
        }
        // 每种接法从同一拍开始，仅在测试副本上运行求值器。
        // Start every wiring at the same tick and evaluate only a test copy.
        var eval = new GraphEvaluator(graph.copy());
        var shaft = new Shaft();
        if (node.type == ENCODER) eval.setEncoderView(shaft);
        eval.evaluate(List.of(), Map.of(), .05f);
        assertEquals(source == null ? 0f : HALF.equals(source) ? .5f : 1f, eval.getNodeInput(node.id, 0));
        if (node.type == CLUTCH) {
            assertEquals(1f, node.params[0]);
            assertEquals(HALF.equals(source) ? "0" : "1", lesson.readout());
            assertEquals(Float.parseFloat(lesson.readout()), eval.getNodeOutput(node.id, 0));
        } else {
            boolean reset = ONE.equals(source);
            assertEquals(reset ? "0° · 0 m · 64 RPM" : "76.8° · 0.5 m · 64 RPM", lesson.readout());
            assertEquals(reset ? 0f : 76.8f, eval.getNodeOutput(node.id, 0), .0001f);
            assertEquals(reset ? 0f : .5f, eval.getNodeOutput(node.id, 1));
            assertEquals(64f, eval.getNodeOutput(node.id, 2));
            // 接合时每拍末尾仍会积分。下一拍持续高电平必须再次清零。
            // The engaged shaft advances after sampling. A held reset must clear the next increment too.
            shaft.ticks++;
            eval.evaluate(List.of(), Map.of(), .05f);
            assertEquals(reset ? 0f : 96f, eval.getNodeOutput(node.id, 0), .0001f);
            assertEquals(reset ? 0f : .625f, eval.getNodeOutput(node.id, 1));
            assertEquals(64f, eval.getNodeOutput(node.id, 2));
        }
    }

    private static final class Shaft implements KineticEncoderView {
        int ticks = 4;

        @Override public float encoderPosition() { return ticks * MotionQuota.degreesPerTick(encoderVelocity()); }
        @Override public float encoderPositionMeters() { return ticks * MotionQuota.metersPerTick(encoderVelocity()); }
        @Override public float encoderVelocity() { return 64f; }
        @Override public void resetEncoder() { ticks = 0; }
    }
}
