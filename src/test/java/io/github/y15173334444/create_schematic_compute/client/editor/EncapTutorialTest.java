package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Wire;
import io.github.y15173334444.create_schematic_compute.graph.*;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.*;
import static io.github.y15173334444.create_schematic_compute.graph.PinType.*;
import static org.junit.jupiter.api.Assertions.*;

/** 指南第 79–81 项。操作画布后检查真实图，只有测试在外层挂接求值器。
 *  Guide entries 79–81. Inspect actual wires after gestures. Only tests evaluate the enclosing graph. */
class EncapTutorialTest {
    private static final List<NodeType> TYPES = List.of(ENCAPSULATION, ENCAP_INPUT, ENCAP_OUTPUT);
    private static final TutorialUi.Box SMALL = new TutorialUi.Layout(320, 240).canvas();

    @Test
    void canvasAndLibraryRespectTheActiveGraphScope() {
        for (var type : TYPES) {
            var course = TutorialRegistry.builtIn(type);
            assertNotNull(course);
            TutorialGraphs.validate(course, type.id);
            var host = type == ENCAP_OUTPUT ? BlockNodeAllowances.AMPLIFIER : BlockNodeAllowances.BLUEPRINT;
            for (var spec : course.nodes()) {
                var node = BY_ID.get(spec.typeId());
                if (type == ENCAPSULATION) assertTrue(host.allows(node), node.id);
                else assertTrue(NodeAdmission.isEncapsulationPort(node)
                    || NodeAdmission.allowedInSubGraph(node) && host.allows(node), node.id);
            }
            for (boolean tile : List.of(false, true)) {
                assertNull(TutorialController.resolve(tile, 2, type, null, null));
                assertNull(TutorialController.resolve(tile, 2, type, null, n -> false));
                var main = TutorialController.resolve(tile, 2, type, null, host::allows);
                var sub = TutorialController.resolve(tile, 2, type, null, NodeAdmission::isEncapsulationPort);
                assertNull(type == ENCAPSULATION ? sub : main);
                assertSame(course, (type == ENCAPSULATION ? main : sub).course());
            }
        }
    }

    private static final class Exercise {
        final NodeTutorial course;
        final TutorialUi.Box area;
        final TutorialCanvas canvas;
        final TutorialLesson lesson;
        final NodeGraph graph;

        Exercise(NodeType type, TutorialUi.Box area) {
            this.area = area;
            course = TutorialRegistry.builtIn(type);
            canvas = new TutorialCanvas(null, course);
            canvas.layout(area.x(), area.y(), area.w(), area.h());
            lesson = new TutorialLesson(course);
            lesson.skipPanel();
            graph = canvas.preview(lesson);
            assertTrue(graph.isIsolatedPreview());
            assertEquals(INTRO, lesson.phase());
            for (var ignored : course.intro()) lesson.advance();
            assertEquals(DEMO, lesson.phase());
            check();
        }

        void practice() {
            lesson.skipDemo();
            assertEquals(RESULT, lesson.phase());
            check();
            lesson.advance();
            assertEquals(INVITE, lesson.phase());
            lesson.practice();
            assertEquals(PRACTICE, lesson.phase());
            assertEquals(TutorialGraphs.wiring(course.initial()), lesson.connections());
            check();
        }

        void check() {
            assertSame(graph, canvas.preview(lesson));
            assertEquals(lesson.connections().size(), graph.connections.size());
            for (var c : graph.connections) {
                assertEquals(graph.findNode(c.fromId).outputPinId(c.fromPin), c.fromPinId);
                assertEquals(graph.findNode(c.toId).inputPinId(c.toPin), c.toPinId);
                assertEquals(PinId.typeOf(c.fromPinId), PinId.typeOf(c.toPinId));
                assertNotEquals(EMPTY, PinId.typeOf(c.toPinId));
            }
        }

        GraphNode node(NodeType type) {
            return graph.nodes.stream().filter(n -> n.type == type).findFirst().orElseThrow();
        }

        Wire wire(int step) { return course.demo().get(step).wire(); }

        void drag(Wire wire) {
            var from = canvas.pinCenter(wire.from(), false);
            var to = canvas.pinCenter(wire.to(), true);
            assertTrue(area.has(from.x(), from.y()), wire::toString);
            assertTrue(area.has(to.x(), to.y()), wire::toString);
            assertTrue(canvas.click(from.x(), from.y(), 0, lesson));
            assertTrue(canvas.dragging());
            canvas.release(to.x(), to.y(), 0, lesson);
            assertFalse(canvas.dragging());
            check();
        }

        void remove(Wire wire) {
            var end = canvas.pinCenter(wire.to(), true);
            assertTrue(canvas.deleteHovered(end.x(), end.y(), lesson));
            assertNull(lesson.source(wire.to()));
            check();
        }

        GraphNode attach(NodeGraph root) {
            var box = root.addNode(ENCAPSULATION, 0, 0);
            box.subGraph = graph;
            root.signalGraphChange();
            return box;
        }
    }

    @TestFactory
    List<DynamicTest> demonstrationsReplaySkipAndAcceptRealDrags() {
        var tests = new ArrayList<DynamicTest>();
        for (var area : List.of(SMALL, new TutorialUi.Layout(854, 480).canvas(), new TutorialUi.Layout(1280, 720).canvas()))
            for (var type : TYPES) tests.add(DynamicTest.dynamicTest(type.id + " / " + area.w(), () -> {
                var ex = new Exercise(type, area);
                for (var demo : ex.course.demo()) {
                    assertEquals(demo.wire(), ex.lesson.demoWire());
                    ex.lesson.tick(TutorialLesson.DEMO_MS);
                    ex.check();
                }
                assertEquals(RESULT, ex.lesson.phase());
                var expected = Map.copyOf(ex.lesson.connections());
                ex.lesson.replay();
                ex.check();
                assertEquals(TutorialGraphs.wiring(ex.course.initial()), ex.lesson.connections());
                ex.practice();
                for (var demo : ex.course.demo()) ex.drag(demo.wire());
                assertEquals(PASSED, ex.lesson.phase());
                assertEquals(expected, ex.lesson.connections());
            }));
        return tests;
    }

    @TestFactory
    List<DynamicTest> allScriptedScenesAreReachableInReverseOrderAtMinimumSize() {
        var tests = new ArrayList<DynamicTest>();
        for (var type : TYPES) {
            for (var scene : TutorialRegistry.builtIn(type).scenes()) {
                tests.add(DynamicTest.dynamicTest(type.id + " / " + scene.wires(), () -> {
                    var ex = new Exercise(type, SMALL);
                    ex.practice();
                    for (var wire : ex.course.initial()) ex.remove(wire);
                    for (var wire : scene.wires().reversed()) ex.drag(wire);
                    assertEquals(TutorialGraphs.wiring(scene.wires()), ex.lesson.connections());
                    assertEquals(scene.readout(), ex.lesson.readout());
                    assertEquals(scene.feedback() == NodeTutorial.Feedback.CORRECT ? PASSED : PRACTICE, ex.lesson.phase());
                    if (type == ENCAPSULATION) checkProbe(ex);
                }));
            }
        }
        return tests;
    }

    private static void checkProbe(Exercise ex) {
        var box = ex.node(ENCAPSULATION);
        var probe = ex.node(DEBUG_PROBE);
        var eval = new GraphEvaluator(ex.graph);
        boolean sent = ex.lesson.source(ex.wire(0).to()) != null;
        boolean received = ex.lesson.source(ex.wire(1).to()) != null;
        assertEquals(received ? 5 : 0, probe.probeCount);
        for (int tick = 0; tick < 5; tick++) {
            eval.evaluate(List.of(), Map.of(), .05f);
            assertEquals(sent ? 5f : 0f, eval.getNodeOutput(box.id, 0));
            if (received) assertEquals(probe.probeHistory[tick], eval.getNodeInput(probe.id, 0));
        }
    }

    @Test
    void rejectBypassAndDuplicateThenRecoverTheProbe() {
        var ex = new Exercise(ENCAPSULATION, SMALL);
        ex.practice();
        ex.drag(new Wire(ex.wire(0).from(), ex.wire(1).to()));
        assertEquals(ex.course.practice().invalid(), ex.lesson.lineKey());
        assertTrue(ex.graph.connections.isEmpty());
        ex.drag(ex.wire(1));
        ex.drag(ex.wire(1));
        assertEquals(ex.course.practice().occupied(), ex.lesson.lineKey());
        assertEquals("L = 0", ex.lesson.readout());
        ex.remove(ex.wire(1));
        assertEquals(0, ex.node(DEBUG_PROBE).probeCount);
        ex.drag(ex.wire(0));
        ex.remove(ex.wire(0));
        ex.drag(ex.wire(1));
        ex.drag(ex.wire(0));
        assertEquals("|(3, 4, 0)| = 5", ex.lesson.readout());
        checkProbe(ex);
    }

    @Test
    void typedBranchRebindsBothEndsOfThePassThroughAndCanBeRemovedTwice() {
        var ex = new Exercise(ENCAP_INPUT, SMALL);
        ex.practice();
        var root = NodeGraph.isolatedPreview();
        var box = ex.attach(root);
        var in = ex.node(ENCAP_INPUT);
        var pass = box.getSubNodes(ENCAP_OUTPUT).getFirst();
        var length = box.getSubNodes(ENCAP_OUTPUT).getLast();
        assertEquals("V", pass.displayText);
        assertEquals("L", length.displayText);
        var src = root.addNode(VEC3_CONST, 0, 0);
        src.params[0] = 3;
        src.params[1] = 4;
        src.params[2] = 0;
        assertFalse(root.addConnectionWithPinIds(src.id, "vec3:0", box.id, box.inputPinId(0)));
        ex.drag(ex.wire(0));
        assertEquals("float:" + pass.id, box.outputPinId(0));
        assertEquals("float:" + in.id, box.inputPinId(0));
        ex.drag(ex.wire(1));
        assertEquals("vec3:" + pass.id, box.outputPinId(0));
        assertTrue(root.addConnectionWithPinIds(src.id, "vec3:0", box.id, box.inputPinId(0)));
        ex.remove(ex.wire(1));
        assertTrue(root.connections.isEmpty());
        assertEquals("float:0", ex.graph.connections.getFirst().fromPinId);
        assertEquals("float:0", ex.graph.connections.getFirst().toPinId);
        ex.remove(ex.wire(0));
        assertEquals(EMPTY, box.inputType(0));
        assertEquals(EMPTY, box.outputType(0));
        ex.drag(ex.wire(1));
        ex.drag(ex.wire(0));
        ex.remove(ex.wire(0));
        assertEquals(VEC3, in.outputType(0));
        assertEquals(EMPTY, box.outputType(0));
        ex.drag(ex.wire(0));
        ex.drag(ex.wire(2));
        assertEquals(PASSED, ex.lesson.phase());
        assertTrue(root.connections.isEmpty());
        assertTrue(root.addConnectionWithPinIds(src.id, "vec3:0", box.id, box.inputPinId(0)));
        var probe = root.addNode(DEBUG_PROBE, 0, 0);
        assertTrue(root.addConnectionWithPinIds(box.id, "float:" + length.id, probe.id, "float:0"));
        // 改名并重排两个出口，验证父线跟随子节点身份。 / Rename and reorder the outputs under a live wire.
        length.y = pass.y - 1;
        length.displayText = "size";
        ex.graph.signalGraphChange();
        assertEquals("size", box.outputLabel(0));
        assertEquals("float:" + length.id, box.outputPinId(0));
        var ev = new GraphEvaluator(root);
        ev.evaluate(List.of(), Map.of(), .05f);
        assertEquals(5f, ev.getNodeInput(probe.id, 0));
        assertEquals(new Vec3f(3, 4, 0), ev.vec3Out(box.id, 1));
    }

    @Test
    void outsideProbeResetsOnReplayAndPracticeOnly() {
        var ex = new Exercise(ENCAP_OUTPUT, SMALL);
        var link = ex.canvas.outputLink;
        assertTrue(link.contains(30, SMALL.bottom() - 2));
        assertTrue(ex.canvas.overSampleTable(30, SMALL.bottom() - 2, ex.lesson));
        assertEquals(1, link.parent.connections.size());
        ex.lesson.tick(TutorialLesson.DEMO_MS);
        ex.check();
        assertEquals(1, link.parent.connections.size());
        assertEquals("S = 5", ex.lesson.readout());
        ex.lesson.skipDemo();
        ex.check();
        assertTrue(link.parent.connections.isEmpty());
        ex.lesson.replay();
        ex.check();
        assertEquals(1, link.parent.connections.size());
        ex.practice();
        assertEquals(1, link.parent.connections.size());
        var original = ex.course.initial().getFirst();
        var end = ex.canvas.input(original.to());
        assertTrue(ex.canvas.deleteHovered(end.x(), end.y(), ex.lesson));
        ex.drag(original);
        assertTrue(link.parent.connections.isEmpty());
        ex.drag(ex.wire(0));
        assertTrue(link.parent.connections.isEmpty());
        ex.drag(ex.wire(1));
        assertEquals(PASSED, ex.lesson.phase());
        assertTrue(link.parent.connections.isEmpty());
    }

    @Test
    void sameTypeSwapKeepsTheOutsideWireButDisconnectAndRetypeEachCutIt() {
        var ex = new Exercise(ENCAP_OUTPUT, SMALL);
        ex.practice();
        var link = ex.canvas.outputLink;
        var root = link.parent;
        var box = link.box;
        var probe = link.probe;
        var number = box.outputPinId(0);
        assertTrue(root.isIsolatedPreview());
        assertSame(ex.graph, box.subGraph);
        var outside = root.connections.getFirst();
        var ev = new GraphEvaluator(root);
        ev.evaluate(List.of(), Map.of(), .05f);
        assertEquals(3f, ev.getNodeInput(probe.id, 0));
        var numericPin = new Wire("music", "float:1", ENCAP_OUTPUT.id, "empty:0");
        ex.drag(numericPin);
        assertEquals(ex.course.practice().invalid(), ex.lesson.lineKey());
        ex.drag(ex.course.initial().getFirst());
        assertEquals(ex.course.practice().occupied(), ex.lesson.lineKey());
        ex.drag(ex.wire(0));
        assertSame(outside, root.connections.getFirst());
        ev.evaluate(List.of(), Map.of(), .05f);
        assertEquals(5f, ev.getNodeInput(probe.id, 0));
        ex.remove(ex.wire(0));
        assertEquals(EMPTY, box.outputType(0));
        assertTrue(root.connections.isEmpty());
        ex.drag(ex.wire(0));
        assertEquals(number, box.outputPinId(0));
        assertTrue(root.connections.isEmpty());
        assertTrue(root.addConnectionWithPinIds(box.id, number, probe.id, "float:0"));
        ex.drag(ex.wire(1));
        assertEquals(PASSED, ex.lesson.phase());
        assertEquals(AUDIO, box.outputType(0));
        assertTrue(root.connections.isEmpty());
        assertFalse(root.addConnectionWithPinIds(box.id, number, probe.id, "float:0"));
        var amp = root.addNode(AMP, 0, 0);
        assertTrue(root.addConnectionWithPinIds(box.id, box.outputPinId(0), amp.id, "audio:0"));
        ev.evaluate(List.of(), Map.of(), .05f);
        assertTrue(ev.audioOut(box.id, 0).events().isEmpty());
        // 只在测试副本内注入单个事件，验证载荷真正跨过边界。 / Inject one test event to verify transport.
        var music = ex.node(MUSIC);
        music.song.putNote(0, 0, 0, 44, 100, 0, 0);
        var play = ex.graph.addNode(CONST, 0, 0);
        play.params[0] = 1;
        assertTrue(ex.graph.addConnectionWithPinIds(play.id, "float:0", music.id, "float:0"));
        ev.setAudioTransports(new HashMap<>());
        ev.evaluate(List.of(), Map.of(), .05f);
        assertEquals(44, ev.audioOut(amp.id, 0).events().getFirst().key());
    }
}
