package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.CustomNodeType;
import io.github.y15173334444.create_schematic_compute.api.CustomNodeUi;
import io.github.y15173334444.create_schematic_compute.api.CustomNodes;
import io.github.y15173334444.create_schematic_compute.api.NodeBodySpec;
import io.github.y15173334444.create_schematic_compute.api.client.CustomNodeTutorials;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.*;
import io.github.y15173334444.create_schematic_compute.graph.CustomNodeRegistry;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeAdmission;
import io.github.y15173334444.create_schematic_compute.graph.NodeAllowance;
import io.github.y15173334444.create_schematic_compute.graph.NodeCategory;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Feedback.*;
import static io.github.y15173334444.create_schematic_compute.graph.BlockNodeAllowances.*;
import static org.junit.jupiter.api.Assertions.*;

class TutorialRegistryTest {
    private static final CustomNodeType ROUTER = new CustomNodeType("lesson:router", "Router",
        List.of("Level", "Enable"), List.of("Left", "Right"));
    private static final Node TARGET = new Node("router", ROUTER.id(), 1);
    private static final List<Node> NODES = List.of(Node.constant("level", 0, 7), Node.constant("enable", 0, 1), TARGET);
    private static final Wire LEVEL = new Wire("level", "float:0", "router", "float:0");
    private static final Wire ENABLE = new Wire("enable", "float:0", "router", "float:1");
    private static final Line LINE = new Line("lesson.dialogue", "lesson.caption");
    private static final Scene SOLVED = new Scene(List.of(LEVEL, ENABLE), "", CORRECT, "lesson.done");

    @BeforeEach
    void setup() {
        TutorialModContext.activate("lesson");
        CustomNodes.register(ROUTER, null);
    }

    @AfterEach
    void clear() {
        TutorialModContext.clear();
        TutorialRegistry.clearForTests();
        CustomNodeRegistry.clearForTests();
    }

    private static NodeTutorial narration(List<Node> nodes, List<Wire> initial) {
        return new NodeTutorial("router", nodes, initial, List.of(LINE), List.of(), LINE, null, List.of());
    }

    private static NodeTutorial exercise(Scene... scenes) {
        return new NodeTutorial("router", NODES, List.of(LEVEL), List.of(LINE), List.of(new Demo(ENABLE, LINE)),
            LINE, new Practice(LINE, LINE, "lesson.invalid", "lesson.occupied"), List.of(scenes));
    }

    private static void reject(NodeTutorial course) {
        assertThrows(IllegalArgumentException.class, () -> CustomNodeTutorials.register(ROUTER, course), course::toString);
        assertNull(TutorialRegistry.find(NodeType.CUSTOM, ROUTER.id()));
    }

    @Test
    void validatesBeforePublishingAndPreservesTheFirstRegistration() {
        reject(exercise(SOLVED, new Scene(List.of(ENABLE, LEVEL), "", HINT, "lesson.duplicate")));
        reject(exercise(SOLVED, new Scene(List.of(LEVEL), "", ALTERNATE, "lesson.already_done")));
        reject(exercise(new Scene(SOLVED.wires(), "", ALTERNATE, "lesson.alternative")));
        reject(exercise(new Scene(List.of(ENABLE), "", CORRECT, "lesson.other")));
        reject(new NodeTutorial("router", NODES, List.of(LEVEL), List.of(LINE),
            List.of(new Demo(new Wire(ENABLE.from(), LEVEL.to()), LINE)), LINE, null, List.of()));

        var valid = exercise(SOLVED);
        CustomNodeTutorials.register(ROUTER, valid);
        assertThrows(IllegalStateException.class, () -> CustomNodeTutorials.register(ROUTER, narration(NODES, List.of())));
        assertSame(valid, TutorialRegistry.find(NodeType.CUSTOM, ROUTER.id()));
    }

    @Test
    void knowingTheOriginalPublicSchemaDoesNotGrantOwnership() {
        var course = narration(NODES, List.of());
        TutorialModContext.activate("lesson_extra");
        reject(course);
        TutorialModContext.activate("lesson");
        CustomNodeTutorials.register(ROUTER, course);
        assertSame(course, TutorialRegistry.find(NodeType.CUSTOM, ROUTER.id()));
    }

    @Test
    void registrationFollowsTheOriginalSchemaInstanceEvenAfterReload() {
        var copy = new CustomNodeType(ROUTER.id(), ROUTER.title(), ROUTER.inputLabels(), ROUTER.outputLabels());
        assertEquals(ROUTER, copy);
        var course = narration(NODES, List.of());
        assertThrows(IllegalArgumentException.class, () -> CustomNodeTutorials.register(copy, course));
        CustomNodeTutorials.register(ROUTER, course);
        CustomNodeRegistry.clearForTests();
        assertNull(TutorialRegistry.find(NodeType.CUSTOM, ROUTER.id()));
        CustomNodes.register(copy, null);
        assertNull(TutorialRegistry.find(NodeType.CUSTOM, ROUTER.id()));
        CustomNodeTutorials.register(copy, course);
        assertSame(course, TutorialRegistry.find(NodeType.CUSTOM, ROUTER.id()));
    }

    @Test
    void onlyTheRegisteredOwnerCanBeTheTargetAndItsHelpersMustShareItsNamespace() {
        var foreign = new CustomNodeType("lesson_extra:meter", "Meter", List.of(), List.of());
        CustomNodes.register(foreign, null);
        reject(narration(List.of(new Node("router", "add", 0)), List.of()));
        reject(narration(List.of(TARGET, new Node("meter", foreign.id(), 2)), List.of()));
        reject(narration(List.of(TARGET, new Node("meter", "lesson:missing", 2)), List.of()));
        reject(narration(List.of(TARGET, TARGET), List.of()));
        reject(narration(List.of(new Node("other", ROUTER.id(), 0)), List.of()));
    }

    @Test
    void vectorLessonsFollowTheHostInBothGraphsWithoutAddingAddonHelpers() {
        for (var type : NodeCategory.VECTOR.types) {
            var course = TutorialRegistry.builtIn(type);
            assertEquals(type.id, course.target());
            assertTrue(NodeAdmission.allowedInSubGraph(type));
            reject(narration(List.of(new Node("op", type.id, 0), TARGET), List.of()));
            for (boolean library : List.of(false, true)) {
                int id = library ? 0 : 7;
                assertNull(TutorialController.resolve(library, id, type, null, null));
                for (var host : List.of(BLUEPRINT, PROGRAM_COMPUTER, CNC_GEARBOX, KINETIC_GAUGE, CONTROL_SEAT,
                        SENSOR, MONITOR, RADAR, SPEED_PROXY, TRANSMISSION, AMPLIFIER, SPEAKER)) {
                    boolean allowed = host == BLUEPRINT || host == PROGRAM_COMPUTER || host == CNC_GEARBOX;
                    var expected = allowed ? new TutorialHold.Target(library, id, course) : null;
                    assertEquals(expected, TutorialController.resolve(library, id, type, null, host::allows), host.hostKey());
                    assertEquals(expected, TutorialController.resolve(library, id, type, null,
                        t -> NodeAdmission.allowedInSubGraph(t) && host.allows(t)), host.hostKey());
                }
            }
        }
    }

    @Test
    void constantAndRedstoneLessonsRespectTheHostAndActiveGraph() {
        var values = List.of(BLUEPRINT, PROGRAM_COMPUTER, CNC_GEARBOX, KINETIC_GAUGE, MONITOR,
            SPEED_PROXY, TRANSMISSION, AMPLIFIER, SPEAKER);
        var outputs = List.of(BLUEPRINT, PROGRAM_COMPUTER, CNC_GEARBOX, KINETIC_GAUGE,
            CONTROL_SEAT, SENSOR, RADAR, AMPLIFIER);
        for (var type : List.of(NodeType.CONST, NodeType.REDSTONE_IN, NodeType.REDSTONE_OUT)) {
            var course = TutorialRegistry.builtIn(type);
            assertEquals(type.id, course.target());
            var allowed = type == NodeType.REDSTONE_OUT ? outputs : values;
            for (boolean library : List.of(false, true)) {
                int id = library ? 0 : 7;
                assertNull(TutorialController.resolve(library, id, type, null, null));
                for (var host : List.of(BLUEPRINT, PROGRAM_COMPUTER, CNC_GEARBOX, KINETIC_GAUGE, CONTROL_SEAT,
                        SENSOR, MONITOR, RADAR, SPEED_PROXY, TRANSMISSION, AMPLIFIER, SPEAKER)) {
                    var target = allowed.contains(host) ? new TutorialHold.Target(library, id, course) : null;
                    assertEquals(target, TutorialController.resolve(library, id, type, null, host::allows), host.hostKey());
                    assertEquals(type == NodeType.CONST ? target : null, TutorialController.resolve(library, id,
                        type, null, t -> NodeAdmission.allowedInSubGraph(t) && host.allows(t)), host.hostKey());
                }
            }
        }
    }

    @Test
    void oldPlaceholderAndMissingTypeCannotOpenTheConstantLesson() {
        var tag = new CompoundTag();
        tag.putInt("id", 7);
        var fallback = GraphNode.load(tag, null);
        assertEquals(NodeType.CONST, fallback.type);
        assertTrue(fallback.unknownTypeFallback);
        assertNull(TutorialController.resolve(fallback, BLUEPRINT::allows));

        tag.putString("type", "audio_out");
        var retired = GraphNode.load(tag, null);
        assertTrue(retired.isPlaceholder());
        assertNull(TutorialController.resolve(retired, BLUEPRINT::allows));

        tag.putString("type", NodeType.CONST.id);
        var genuine = GraphNode.load(tag, null);
        assertEquals(new TutorialHold.Target(false, 7, BasicTutorials.CONSTANT),
            TutorialController.resolve(genuine, BLUEPRINT::allows));
    }

    @Test
    void redstoneLessonsKeepFrequencyNodesOutOfAddonHelpers() {
        RedstoneTutorialTest.bootstrap();
        for (var type : List.of(NodeType.REDSTONE_IN, NodeType.REDSTONE_OUT))
            reject(narration(List.of(new Node("op", type.id, 0), TARGET), List.of()));
    }

    @Test
    void andGateAndRelayLessonsFollowTheCurrentHostOnBothCanvasAndLibrary() {
        assertSame(SwitchTutorials.AND, TutorialRegistry.builtIn(NodeType.AND));
        for (var type : List.of(NodeType.RELAY_A, NodeType.RELAY_B, NodeType.AND)) {
            var course = TutorialRegistry.builtIn(type);
            assertNotNull(course);
            assertEquals(type.id, course.target());
            for (boolean library : List.of(false, true)) {
                int id = library ? 0 : 7;
                assertNull(TutorialController.resolve(library, id, type, null, null));
                for (var host : List.of(BLUEPRINT, PROGRAM_COMPUTER, CNC_GEARBOX, KINETIC_GAUGE, AMPLIFIER)) {
                    var target = TutorialController.resolve(library, id, type, null, host::allows);
                    assertNotNull(target, host.hostKey());
                    assertSame(course, target.course());
                    assertEquals(library, target.library());
                    assertEquals(id, target.nodeId());
                }
                for (var host : List.of(CONTROL_SEAT, SENSOR, MONITOR, RADAR, SPEED_PROXY, TRANSMISSION, SPEAKER))
                    assertNull(TutorialController.resolve(library, id, type, null, host::allows), host.hostKey());
            }
        }
    }

    @Test
    void commentLessonRespectsTheCanvasAndLibraryFiltersOnAllTwelveHosts() {
        var type = NodeType.COMMENT;
        assertSame(CommentTutorial.COURSE, TutorialRegistry.builtIn(type));
        TutorialGraphs.validate(CommentTutorial.COURSE, type.id);
        for (boolean library : List.of(false, true)) {
            int id = library ? 0 : 7;
            assertNull(TutorialController.resolve(library, id, type, null, null));
            assertNull(TutorialController.resolve(library, id, type, null, t -> t != type));
            var expected = new TutorialHold.Target(library, id, CommentTutorial.COURSE);
            for (var host : List.of(BLUEPRINT, PROGRAM_COMPUTER, CNC_GEARBOX, KINETIC_GAUGE, CONTROL_SEAT,
                    SENSOR, MONITOR, RADAR, SPEED_PROXY, TRANSMISSION, AMPLIFIER, SPEAKER)) {
                assertEquals(expected, TutorialController.resolve(library, id, type, null, host::allows), host.hostKey());
            }
        }
    }

    @Test
    void networkReadingsAreAvailableOnlyOnTheGaugeAndTransmission() {
        for (var type : List.of(NodeType.STRESS, NodeType.RPM)) {
            var course = TutorialRegistry.builtIn(type);
            assertNotNull(course);
            assertSame(InputTutorials.course(type), course);
            TutorialGraphs.validate(course, type.id);
            for (boolean library : List.of(false, true)) {
                int id = library ? 0 : 7;
                assertNull(TutorialController.resolve(library, id, type, null, null));
                var expected = new TutorialHold.Target(library, id, course);
                for (var host : List.of(KINETIC_GAUGE, TRANSMISSION))
                    assertEquals(expected, TutorialController.resolve(library, id, type, null, host::allows), host.hostKey());
                // 旧齿轮箱能给已有节点提供读数，新建菜单和课程仍遵守当前名单。
                // Legacy gearboxes can supply readings. New nodes and lessons follow the current filter.
                for (var host : List.of(BLUEPRINT, PROGRAM_COMPUTER, CNC_GEARBOX, CONTROL_SEAT, SENSOR, MONITOR,
                        RADAR, SPEED_PROXY, AMPLIFIER, SPEAKER))
                    assertNull(TutorialController.resolve(library, id, type, null, host::allows), host.hostKey());
            }
        }
    }

    @Test
    void musicRequiresAnAmplifierEvenForExistingCanvasNodes() {
        assertAudioHosts(NodeType.MUSIC, InputTutorials.course(NodeType.MUSIC), AMPLIFIER);
    }

    @Test
    void amplifierLessonRequiresAnAmplifierComputerOrSpeakerOnBothEntryPaths() {
        assertAudioHosts(NodeType.AMP, AmplifierTutorial.COURSE, AMPLIFIER, SPEAKER);
    }

    @Test
    void waveShaperUsesTheSameHostsWithoutOpeningTheBusToAddons() {
        assertAudioHosts(NodeType.WSHAPE, WaveShaperTutorial.COURSE, AMPLIFIER, SPEAKER);
        reject(narration(List.of(TutorialGraphs.AUDIO_BUS, TARGET), List.of()));
    }

    @Test
    void channelSplitUsesAudioHostsAndKeepsItsShaperPrivateToTheLesson() {
        assertAudioHosts(NodeType.CHANNEL, ChannelSplitTutorial.COURSE, AMPLIFIER, SPEAKER);
        reject(narration(List.of(ChannelSplitTutorial.SHAPER, TARGET), List.of()));
    }

    @Test
    void speakerPlayRequiresASpeakerEvenForExistingCanvasNodes() {
        assertAudioHosts(NodeType.SPEAKER_PLAY, SpeakerPlayTutorial.COURSE, SPEAKER);
    }

    private static void assertAudioHosts(NodeType type, NodeTutorial course, NodeAllowance... allowed) {
        assertSame(course, TutorialRegistry.builtIn(type));
        TutorialGraphs.validate(course, type.id);
        var hosts = List.of(allowed);
        for (boolean library : List.of(false, true)) {
            int id = library ? 0 : 7;
            assertNull(TutorialController.resolve(library, id, type, null, null));
            for (var host : List.of(BLUEPRINT, PROGRAM_COMPUTER, CNC_GEARBOX, KINETIC_GAUGE, CONTROL_SEAT,
                    SENSOR, MONITOR, RADAR, SPEED_PROXY, TRANSMISSION, AMPLIFIER, SPEAKER)) {
                var expected = hosts.contains(host) ? new TutorialHold.Target(library, id, course) : null;
                assertEquals(expected, TutorialController.resolve(library, id, type, null, host::allows), host.hostKey());
            }
        }
    }

    @Test
    void addonsCanUseMathHelpersButCannotReplaceTheirLessons() {
        var helper = new Node("diff", "interp", 0);
        var nodes = List.of(helper, TARGET);
        var wire = new Wire("diff", "float:1", "router", "float:0");
        reject(narration(List.of(new Node("router", "interp", 0)), List.of()));
        for (var type : List.of(NodeType.PID, NodeType.PID_POWER, NodeType.CLAMP, NodeType.MAP,
                NodeType.SPEED_CTRL, NodeType.BOOL, NodeType.GATE, NodeType.AND, NodeType.OR,
                NodeType.PRIVATE_IN, NodeType.PRIVATE_OUT, NodeType.BUS_IN, NodeType.BUS_OUT,
                NodeType.DELAY, NodeType.LATCH, NodeType.T_FLIPFLOP, NodeType.PULSE_EXTEND, NodeType.LOOP, NodeType.FUSE,
                NodeType.ROUND, NodeType.SIN, NodeType.COS, NodeType.TAN, NodeType.ASIN, NodeType.ACOS, NodeType.ATAN2,
                NodeType.SINH, NodeType.COSH, NodeType.SQRT, NodeType.LN, NodeType.LOG, NodeType.EXP, NodeType.SEC,
                NodeType.CSC, NodeType.COT, NodeType.ANGLE_UNWRAP, NodeType.DIRECTION,
                NodeType.POSITION, NodeType.ACCUMULATOR, NodeType.INTEGRATOR, NodeType.FORMULA, NodeType.POSE_CONVERT,
                NodeType.KEYBOARD, NodeType.MOUSE_JOYSTICK, NodeType.VIEW_ANGLE, NodeType.MOUSE_BUTTON,
                NodeType.GAMEPAD_JOYSTICK, NodeType.GAMEPAD_BUTTON, NodeType.GAMEPAD_TRIGGER, NodeType.DEBUG_PROBE,
                NodeType.WORLD_VIEW, NodeType.ATTITUDE, NodeType.FORWARD, NodeType.ACCELERATION, NodeType.VELOCITY,
                NodeType.SPLIT, NodeType.DEBUG_SIGNAL_GEN, NodeType.RELAY_A, NodeType.RELAY_B, NodeType.COMMENT,
                NodeType.STRESS, NodeType.RPM,
                NodeType.TEXT, NodeType.DATA, NodeType.IMAGE, NodeType.IMAGE_SEQUENCE, NodeType.HUD_PITCH_LADDER,
                NodeType.ENCAPSULATION, NodeType.ENCAP_INPUT, NodeType.ENCAP_OUTPUT, NodeType.TARGET_OUT, NodeType.TX_OUT,
                NodeType.MOVE, NodeType.ROTATE, NodeType.WAIT, NodeType.CLUTCH, NodeType.ENCODER,
                NodeType.MUSIC, NodeType.AMP, NodeType.WSHAPE,
                NodeType.CHANNEL, NodeType.SPEAKER_PLAY)) {
            reject(narration(List.of(new Node("op", type.id, 0), TARGET), List.of()));
        }
        reject(narration(List.of(InputTutorials.PROBE, TARGET), List.of()));
        reject(narration(List.of(new Node("op", "unknown", 0), TARGET), List.of()));
        var valid = narration(nodes, List.of(wire));
        CustomNodeTutorials.register(ROUTER, valid);
        assertSame(valid, TutorialRegistry.find(NodeType.CUSTOM, ROUTER.id()));
        assertEquals("interp", TutorialRegistry.find(NodeType.INTERP, null).target());
    }

    @Test
    void stableIdsMustMatchDirectionAndTypeAndCannotAddressReadOnlyFields() {
        for (var invalid : List.of(
                new Wire("level", "vec3:0", "router", "float:0"),
                new Wire("level", "float:0", "router", "audio:0"),
                new Wire("level", "float:0", "router", "float:2"),
                new Wire("level", "float:0", "enable", "float:0"),
                new Wire("router", "float:1", "router", "float:0"))) {
            reject(narration(NODES, List.of(invalid)));
            reject(exercise(SOLVED, new Scene(List.of(invalid), "", RETRY, "lesson.retry")));
        }
    }

    @Test
    void callerMutationsCannotRewriteRegisteredNodesOrNestedWires() {
        var nodes = new ArrayList<>(NODES);
        var wires = new ArrayList<>(List.of(LEVEL));
        var course = new NodeTutorial("router", nodes, wires, List.of(LINE), List.of(), LINE, null,
            List.of(new Scene(wires, "", HINT, "lesson.hint")));
        CustomNodeTutorials.register(ROUTER, course);
        nodes.clear();
        wires.clear();
        assertEquals(NODES, course.nodes());
        assertEquals(List.of(LEVEL), course.initial());
        assertEquals(List.of(LEVEL), course.scenes().getFirst().wires());
        assertThrows(UnsupportedOperationException.class, () -> course.scenes().getFirst().wires().clear());
    }

    @Test
    void narrationWithoutPinsFocusesTheNodeAndNeedsNoReplayOrPractice() {
        var label = new CustomNodeType("lesson:label", "Label", List.of(), List.of());
        CustomNodes.register(label, null);
        var course = new NodeTutorial("label", List.of(new Node("label", label.id(), 0)),
            List.of(), List.of(LINE), List.of(), LINE, null, List.of());
        CustomNodeTutorials.register(label, course);
        var lesson = new TutorialLesson(course);
        var canvas = new TutorialCanvas(null, course);
        canvas.layout(0, 0, 184, 115);
        assertEquals("Label", canvas.title());
        assertTrue(canvas.preview(lesson).connections.isEmpty());
        assertNull(lesson.focusInput());
        lesson.advance();
        assertTrue(lesson.atEnd());
        assertFalse(lesson.canReplay());
        var focus = canvas.attention(lesson, 0, 0, true);
        assertEquals(92, focus.x(), 1);
        assertTrue(focus.y() > 0 && focus.y() < 115);
    }

    @Test
    void sameNamespacePreviewFitsWideStackedNodesAndSeparatesBothOutputs() {
        var meter = new CustomNodeType("lesson:meter", "Meter", List.of("Signal"), List.of(), List.of(),
            new CustomNodeUi(new NodeBodySpec(96, 172), List.of()));
        CustomNodes.register(meter, null);
        var top = new Wire("router", "float:1", "top", "float:0");
        var bottom = new Wire("router", "float:0", "bottom", "float:0");
        var course = narration(List.of(new Node("top", meter.id(), 3), TARGET, new Node("bottom", meter.id(), 3),
            Node.constant("level", 0, 7)), List.of(LEVEL, top, bottom));
        CustomNodeTutorials.register(ROUTER, course);
        var canvas = new TutorialCanvas(null, course);
        var view = new TutorialUi.Box(10, 20, 184, 115);
        canvas.layout(view.x(), view.y(), view.w(), view.h());
        var graph = canvas.preview(new TutorialLesson(course));
        assertEquals(3, graph.connections.size());
        var first = graph.nodes.getFirst();
        var last = graph.nodes.get(2);
        assertTrue(first.y + NodeRenderer.nh(first) < last.y);
        assertTrue(graph.connections.stream().anyMatch(c -> c.toId == first.id && top.from().pinId().equals(c.fromPinId)));
        assertTrue(graph.connections.stream().anyMatch(c -> c.toId == last.id && bottom.from().pinId().equals(c.fromPinId)));
        for (var wire : course.initial()) {
            var from = canvas.output(wire.from());
            var to = canvas.input(wire.to());
            assertTrue(view.has(from.x(), from.y()) && view.has(to.x(), to.y()));
            assertTrue(from.x() < to.x());
        }
        assertTrue(canvas.output(bottom.from()).y() < canvas.output(top.from()).y());
        assertTrue(canvas.input(top.to()).y() < canvas.input(bottom.to()).y());
    }
}
