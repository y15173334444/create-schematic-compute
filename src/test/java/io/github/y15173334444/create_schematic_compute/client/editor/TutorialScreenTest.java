package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.graph.BlockNodeAllowances;
import io.github.y15173334444.create_schematic_compute.graph.ChannelLayout;
import io.github.y15173334444.create_schematic_compute.graph.GraphOp;
import io.github.y15173334444.create_schematic_compute.graph.NodeAllowance;
import io.github.y15173334444.create_schematic_compute.graph.NodeCategory;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.OpType;
import io.github.y15173334444.create_schematic_compute.graph.PinType;
import io.github.y15173334444.create_schematic_compute.network.GraphEditAckPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import static io.github.y15173334444.create_schematic_compute.client.editor.AddFixture.*;
import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

/** 经过屏幕的真实输入和协作入口。宿主只记录漏出的输入和发包。
 *  Drive the screen's public input and collaboration paths. The host records leaked input and outgoing ops. */
class TutorialScreenTest {
    private static final UUID LOCAL = UUID.randomUUID(), PEER = UUID.randomUUID();

    private static final class EditorScreen extends AbstractGraphScreen {
        final NodeGraph graph = new NodeGraph();
        final List<GraphOp> sent = new ArrayList<>();
        int inputs, closes;

        EditorScreen() {
            super(Component.empty(), BlockPos.ZERO);
            width = 640;
            height = 360;
        }

        @Override public NodeGraph getGraph() { return graph; }
        @Override public void toggleRunning(boolean start) { fail("unexpected run toggle"); }
        @Override public boolean isRunning() { return true; }
        @Override public UUID getPlayerUUID() { return LOCAL; }
        @Override public boolean usesTempView() { return false; }
        @Override public void sendOp(GraphOp op) { sent.add(op); }
        @Override protected boolean isBlockEntityValid() { return true; }
        @Override protected EditStateView getBE() { return null; }
        @Override protected boolean allowsIdleMode() { return false; }
        @Override protected void finishClose() { closes++; }

        @Override protected boolean handleKeyPressed(int key, int sc, int mod) {
            inputs++;
            if (key == GLFW_KEY_ESCAPE) return super.handleKeyPressed(key, sc, mod);
            return true;
        }
        @Override protected boolean handleKeyReleased(int key, int sc, int mod) { inputs++; return true; }
        @Override protected boolean handleCharTyped(char ch, int mod) { inputs++; return true; }
        @Override protected void handleMouseMoved(double x, double y) { inputs++; }
        @Override protected boolean handleMouseClicked(double x, double y, int btn) { inputs++; return true; }
        @Override protected boolean handleMouseReleased(double x, double y, int btn) { inputs++; return true; }
        @Override protected boolean handleMouseDragged(double x, double y, int btn, double dx, double dy) {
            inputs++;
            return true;
        }
        @Override protected boolean handleMouseScrolled(double x, double y, double dx, double dy) {
            inputs++;
            return true;
        }
    }

    @Test
    void tutorialInterceptsInputAndHoldingEscapeCannotCloseEditor() {
        var s = new EditorScreen();
        s.tutorial.open(false, ADD);
        assertTrue(s.tutorial.active());
        var lesson = s.tutorial.lesson();
        s.keyReleased(GLFW_KEY_W, 0, 0);
        s.mouseMoved(80, 130);
        s.mouseClicked(80, 130, 0);
        s.mouseDragged(96, 140, 0, 16, 10);
        s.mouseReleased(96, 140, 0);
        s.mouseScrolled(96, 140, 0, 1);
        s.keyPressed(GLFW_KEY_Z, 0, GLFW_MOD_CONTROL);
        s.keyReleased(GLFW_KEY_Z, 0, 0);
        s.charTyped('w', 0);
        assertEquals(INTRO, lesson.phase());
        assertEquals(0, s.inputs);

        // 第一次空格补齐当前句，第二次按下才推进。 / Reveal first, advance on the next press.
        s.keyPressed(GLFW_KEY_SPACE, 0, 0);
        s.keyPressed(GLFW_KEY_SPACE, 0, 0);
        s.keyReleased(GLFW_KEY_SPACE, 0, 0);
        assertEquals(INTRO, lesson.phase());
        s.keyPressed(GLFW_KEY_SPACE, 0, 0);
        s.keyReleased(GLFW_KEY_SPACE, 0, 0);
        assertEquals(PREDICT, lesson.phase());
        assertTrue(s.keyPressed(GLFW_KEY_ESCAPE, 0, 0));
        assertFalse(s.tutorial.active());
        assertTrue(s.keyPressed(GLFW_KEY_ESCAPE, 0, 0));
        assertEquals(0, s.inputs);
        assertEquals(0, s.closes);
        s.keyReleased(GLFW_KEY_ESCAPE, 0, 0);
        s.keyPressed(GLFW_KEY_ESCAPE, 0, 0);
        assertEquals(1, s.closes);
    }

    @Test
    void escapeDuringPortPracticeKeepsTheLiveChildUntilTheNextPress() {
        for (var type : List.of(NodeType.ENCAP_INPUT, NodeType.ENCAP_OUTPUT)) {
            var s = new EditorScreen();
            var ed = s.editor;
            ed.setNodeFilter(BlockNodeAllowances.BLUEPRINT::allows);
            ed.camX = 35;
            ed.zoom = 1.25f;
            var box = s.graph.addNode(NodeType.ENCAPSULATION, 0, 0);
            ed.enterSubGraph(box);
            var child = box.subGraph;
            var in = child.addNode(NodeType.ENCAP_INPUT, 20, 40);
            var out = child.addNode(NodeType.ENCAP_OUTPUT, 220, 40);
            assertTrue(child.addConnectionWithPinIds(in.id, "empty:0", out.id, "empty:0"));
            var number = s.graph.addNode(NodeType.CONST, -180, 0);
            assertTrue(s.graph.addConnectionWithPinIds(number.id, "float:0", box.id, box.inputPinId(0)));
            var port = type == NodeType.ENCAP_INPUT ? in : out;
            port.displayText = "Existing";
            ed.selectedNode = port;
            ed.selectedNodes.add(port);
            ed.camX = -71;
            ed.camY = 45;
            ed.zoom = 0.75f;
            var before = s.graph.save(null);

            var target = TutorialController.resolve(false, port.id, type, null, ed.nodeFilter);
            assertNotNull(target, type.id);
            var course = target.course();
            assertSame(TutorialRegistry.builtIn(type), course);
            s.tutorial.open(false, course);
            var lesson = s.tutorial.lesson();
            assertEquals(INTRO, lesson.phase());
            for (var line : course.intro()) lesson.advance();
            lesson.skipDemo();
            lesson.advance();
            lesson.practice();
            assertEquals(PRACTICE, lesson.phase());

            // 拖线中退出，按键连发和迟到的鼠标松开都不能交给原子图。
            // Close mid-drag. Neither key repeat nor a late mouse release may reach the live child.
            var canvas = new TutorialCanvas(s, course);
            var area = new TutorialUi.Layout(s.width, s.height).canvas();
            canvas.layout(area.x(), area.y(), area.w(), area.h());
            assertTrue(canvas.preview(lesson).isIsolatedPreview());
            var wire = course.demo().getFirst().wire();
            var from = canvas.pinCenter(wire.from(), false);
            var to = canvas.pinCenter(wire.to(), true);
            assertTrue(s.mouseClicked(from.x(), from.y(), 0));
            assertTrue(s.mouseDragged(to.x(), to.y(), 0, to.x() - from.x(), to.y() - from.y()));
            assertTrue(s.keyPressed(GLFW_KEY_ESCAPE, 0, 0));
            assertFalse(s.tutorial.active());
            assertTrue(s.keyPressed(GLFW_KEY_ESCAPE, 0, 0));
            assertTrue(s.mouseReleased(to.x(), to.y(), 0));
            assertTrue(s.keyReleased(GLFW_KEY_ESCAPE, 0, 0));
            assertEquals(0, s.inputs);
            assertEquals(0, s.closes);
            assertSame(box, ed.getEncapsulationParent());
            assertSame(child, ed.getGraph());
            assertSame(port, ed.selectedNode);
            assertEquals(Set.of(port), ed.selectedNodes);
            assertEquals(-71, ed.camX);
            assertEquals(45, ed.camY);
            assertEquals(0.75f, ed.zoom);
            assertFalse(ed.draggingWire);
            assertEquals(before, s.graph.save(null));

            assertTrue(s.keyPressed(GLFW_KEY_ESCAPE, 0, 0));
            assertFalse(ed.isInSubGraph());
            assertSame(s.graph, ed.getGraph());
            assertEquals(35, ed.camX);
            assertEquals(1.25f, ed.zoom);
            assertEquals(0, s.closes);
            assertTrue(s.sent.isEmpty());
            assertEquals(0, ed.history.undoDepth());
            assertFalse(ed.hasUnsentEdits());
            assertEquals(before, s.graph.save(null));
        }
    }

    @Test
    void simulatedBindingsAndModeChangesStayInsideTheTutorial() {
        for (var type : List.of(NodeType.KEYBOARD, NodeType.GAMEPAD_BUTTON, NodeType.MOUSE_JOYSTICK,
                NodeType.TX_OUT, NodeType.MUSIC)) {
            var s = new EditorScreen();
            var original = s.graph.addNode(type, 20, 40);
            var params = original.params.clone();
            s.editor.selectedNode = original;
            var course = TutorialRegistry.builtIn(type);
            s.tutorial.open(false, course);
            var lesson = s.tutorial.lesson();
            lesson.advance();
            lesson.skipDemo();
            lesson.advance();
            lesson.practice();
            var layout = new TutorialUi.Layout(s.width, s.height);
            TutorialPanelStage view = InputTutorials.binding(type)
                ? new TutorialBindingPanel(null, course) : new TutorialPanelView(null, course);
            view.layout(layout.canvas());
            view.sync(lesson);
            click(s, view.arrow());
            assertEquals(PANEL_PRACTICE, lesson.phase());
            view.sync(lesson);
            if (view instanceof TutorialBindingPanel binding) {
                click(s, binding.binding());
                // 真实键不能填入模拟绑定，回看会取消未完成的选择。
                // Physical keys cannot commit a simulated binding. History cancels pending choices.
                assertTrue(s.keyPressed(GLFW_KEY_F, 0, 0));
                assertTrue(s.charTyped('f', 0));
                assertTrue(s.keyReleased(GLFW_KEY_F, 0, 0));
                assertEquals(PANEL_PRACTICE, lesson.phase());
                click(s, layout.log());
                click(s, binding.choice(2));
                click(s, layout.log());
                click(s, binding.choice(2));
                assertEquals(PANEL_PRACTICE, lesson.phase());
                click(s, binding.binding());
                click(s, binding.choice(2));
            } else {
                var button = view.attention();
                assertTrue(s.mouseClicked(button.x(), button.y(), 0));
                assertTrue(s.mouseReleased(button.x(), button.y(), 0));
            }
            assertEquals(PANEL_PASSED, lesson.phase(), type.id);
            lesson.advance();
            assertEquals(INTRO, lesson.phase());
            assertTrue(s.keyPressed(GLFW_KEY_ESCAPE, 0, 0));
            assertFalse(s.tutorial.active());
            assertEquals(0, s.inputs);
            assertTrue(s.sent.isEmpty());
            assertEquals(0, s.editor.history.undoDepth());
            assertFalse(s.editor.hasUnsentEdits());
            assertEquals(List.of(original), s.graph.nodes);
            assertArrayEquals(params, original.params);
            assertSame(original, s.editor.selectedNode);
        }
    }

    private static void click(EditorScreen screen, TutorialUi.Box box) {
        double x = box.x() + box.w() / 2.0, y = box.y() + box.h() / 2.0;
        assertTrue(screen.mouseClicked(x, y, 0));
        assertTrue(screen.mouseReleased(x, y, 0));
    }

    @Test
    void monitorEditsAndTextKeystrokesStayInTheLesson() throws Exception {
        EditPanelUploadRoundTripTest.bootstrapHeadlessGui();
        for (var type : List.of(NodeType.TEXT, NodeType.DATA)) {
            var s = new EditorScreen();
            s.width = 320;
            s.height = 240;
            var original = s.graph.addNode(type, 11, 22);
            original.displayText = "Existing";
            original.textColor = 0xFF003366;
            s.editor.selectedNode = original;
            s.tutorial.open(false, TutorialRegistry.builtIn(type));
            var lesson = s.tutorial.lesson();
            var layout = new TutorialUi.Layout(s.width, s.height);
            var area = layout.canvas();
            var panel = new TutorialDisplayPanel(null, type);
            panel.layout(new TutorialUi.Box(area.x(), area.y(), area.w(), new TutorialMonitorPreview().layout(area)));
            panel.sync(lesson);
            click(s, panel.arrow());
            assertEquals(PANEL_DEMO, lesson.phase());
            click(s, layout.last());
            assertEquals(PANEL_RESULT, lesson.phase());
            lesson.advance();
            click(s, layout.last());
            assertEquals(PANEL_START, lesson.phase());
            panel.sync(lesson);
            click(s, panel.arrow());
            panel.sync(lesson);
            assertEquals(PANEL_PRACTICE, lesson.phase());
            if (type == NodeType.TEXT) {
                // W 和空格是标签正文，回看时不接收输入。
                // W and Space belong to the label. The transcript blocks further typing.
                for (int key : List.of(GLFW_KEY_W, GLFW_KEY_SPACE, GLFW_KEY_2)) {
                    assertTrue(s.keyPressed(key, 0, 0));
                    assertTrue(s.charTyped((char) key, 0));
                    assertTrue(s.keyReleased(key, 0, 0));
                }
                click(s, layout.log());
                assertTrue(s.charTyped('X', 0));
                click(s, layout.log());
                assertTrue(s.keyPressed(GLFW_KEY_ENTER, 0, 0));
                assertTrue(s.keyReleased(GLFW_KEY_ENTER, 0, 0));
                assertEquals("W 2", lesson.label());
            } else {
                click(s, panel.control());
                click(s, panel.choice(1));
            }
            assertEquals(PANEL_PASSED, lesson.phase());
            lesson.advance();
            assertEquals(INTRO, lesson.phase());
            assertTrue(s.keyPressed(GLFW_KEY_ESCAPE, 0, 0));
            assertTrue(s.keyReleased(GLFW_KEY_ESCAPE, 0, 0));
            assertFalse(s.tutorial.active());
            assertTrue(s.sent.isEmpty());
            assertEquals(0, s.inputs);
            assertEquals(0, s.editor.history.undoDepth());
            assertFalse(s.editor.hasUnsentEdits());
            assertEquals(List.of(original), s.graph.nodes);
            assertSame(original, s.editor.selectedNode);
            assertEquals("Existing", original.displayText);
            assertEquals(0xFF003366, original.textColor);
        }
    }

    @Test
    void editingAndResizingThePracticeCommentLeavesBothGraphLevelsIntact() throws Exception {
        EditPanelUploadRoundTripTest.bootstrapHeadlessGui();
        for (boolean child : List.of(false, true)) {
            var s = new EditorScreen();
            var ed = s.editor;
            ed.setNodeFilter(BlockNodeAllowances.BLUEPRINT::allows);
            if (child) ed.enterSubGraph(s.graph.addNode(NodeType.ENCAPSULATION, 0, 0));
            var graph = ed.getGraph();
            var note = graph.addNode(NodeType.COMMENT, 15, 40);
            note.displayText = "Existing\nnotes\non\nthe\nlive\ngraph";
            note.commentWidth = 184;
            note.commentHeight = 56;
            note.commentScrollOff = 2;
            note.commentBgColor = 0xFF132637;
            note.commentBorderColor = 0xFF6091AB;
            note.commentTextColor = 0xFFF1EABA;
            ed.selectedNode = note;
            ed.selectedNodes.add(note);
            ed.camX = -47;
            ed.camY = 32;
            ed.zoom = 1.25f;
            var before = s.graph.save(null);

            var target = TutorialController.resolve(false, note.id, note.type, null, ed.nodeFilter);
            assertNotNull(target);
            s.tutorial.open(false, target.course());
            var lesson = s.tutorial.lesson();
            lesson.advance();
            lesson.skipDemo();
            lesson.advance();
            lesson.practice();
            assertEquals(PANEL_START, lesson.phase());

            // 辅助面板只提供坐标，所有输入都从实际屏幕进入。
            // Use a second panel only for geometry. Send every input through the screen.
            var panel = new TutorialCommentPanel(s);
            panel.layout(new TutorialUi.Layout(s.width, s.height).canvas());
            panel.sync(lesson);
            doubleClick(s, panel.attention());
            assertEquals(PANEL_PRACTICE, lesson.phase());
            assertEquals(0, lesson.panelStep());
            for (int key : List.of(GLFW_KEY_W, GLFW_KEY_SPACE, GLFW_KEY_1, GLFW_KEY_ENTER, GLFW_KEY_2)) {
                assertTrue(s.keyPressed(key, 0, 0));
                if (key != GLFW_KEY_ENTER) assertTrue(s.charTyped((char) key, 0));
                assertTrue(s.keyReleased(key, 0, 0));
            }
            assertEquals(0, lesson.panelStep());
            doubleClick(s, panel.attention());
            assertEquals(PANEL_PRACTICE, lesson.phase());
            assertEquals(1, lesson.panelStep());
            panel.sync(lesson);
            var handle = panel.attention();
            var goal = panel.target();
            int x = goal.right() + 2, y = goal.bottom() + 2;
            assertTrue(s.mouseClicked(handle.x(), handle.y(), 0));
            assertTrue(s.mouseDragged(x, y, 0, x - handle.x(), y - handle.y()));
            assertTrue(s.mouseReleased(x, y, 0));
            assertEquals(PANEL_PASSED, lesson.phase());

            assertTrue(s.keyPressed(GLFW_KEY_ESCAPE, 0, 0));
            assertTrue(s.keyReleased(GLFW_KEY_ESCAPE, 0, 0));
            assertFalse(s.tutorial.active());
            assertSame(graph, ed.getGraph());
            assertEquals(child, ed.isInSubGraph());
            assertSame(note, ed.selectedNode);
            assertEquals(Set.of(note), ed.selectedNodes);
            assertEquals(-47, ed.camX);
            assertEquals(32, ed.camY);
            assertEquals(1.25f, ed.zoom);
            assertEquals(before, s.graph.save(null));
            assertEquals(2, note.commentScrollOff);
            assertEquals(0, s.inputs);
            assertEquals(0, s.closes);
            assertTrue(s.sent.isEmpty());
            assertEquals(0, ed.history.undoDepth());
            assertFalse(ed.hasUnsentEdits());
        }
    }

    private static void click(EditorScreen s, WireGeometry.Pt point) {
        assertTrue(s.mouseClicked(point.x(), point.y(), 0));
        assertTrue(s.mouseReleased(point.x(), point.y(), 0));
    }

    private static void doubleClick(EditorScreen s, WireGeometry.Pt point) {
        click(s, point);
        click(s, point);
    }

    @Test
    void splitPracticeNeverTouchesTheExistingGeneratorOrProbe() {
        var s = new EditorScreen();
        var source = s.graph.addNode(NodeType.DEBUG_SIGNAL_GEN, 15, 40);
        source.params[3] = 7;
        var probe = s.graph.addNode(NodeType.DEBUG_PROBE, 250, 40);
        probe.probeHistory[0] = 42;
        probe.probeCount = 1;
        s.editor.selectedNode = probe;
        completeWiringPractice(s, TutorialRegistry.builtIn(NodeType.SPLIT));
        assertEquals(List.of(source, probe), s.graph.nodes);
        assertEquals(7, source.params[3]);
        assertEquals(1, probe.probeCount);
        assertEquals(42, probe.probeHistory[0]);
        assertSame(probe, s.editor.selectedNode);
    }

    @Test
    void debugLessonsKeepTheOriginalCurveAndFrozenProbeInBothGraphs() {
        for (boolean child : List.of(false, true)) {
            var s = new EditorScreen();
            var ed = s.editor;
            ed.setNodeFilter(BlockNodeAllowances.BLUEPRINT::allows);
            if (child) ed.enterSubGraph(s.graph.addNode(NodeType.ENCAPSULATION, 0, 0));
            var graph = ed.getGraph();
            var generator = graph.addNode(NodeType.DEBUG_SIGNAL_GEN, 15, 40);
            generator.params[2] = .125f;
            generator.curveY = new float[]{.25f, -.75f};
            var probe = graph.addNode(NodeType.DEBUG_PROBE, 300, 40);
            assertTrue(graph.addConnectionWithPinIds(generator.id, "float:0", probe.id, "float:0"));
            probe.params[0] = 80;
            probe.probeHistory[0] = 7;
            probe.probeHead = probe.probeCount = 1;
            probe.probeFrozen = true;
            ed.camX = 17;
            ed.camY = -32;
            ed.zoom = .75f;
            var before = s.graph.save(null);
            for (var subject : List.of(generator, probe)) {
                ed.selectedNode = subject;
                var target = TutorialController.resolve(false, subject.id, subject.type, null, ed.nodeFilter);
                assertNotNull(target);
                completeWiringPractice(s, target.course());
                assertSame(graph, ed.getGraph());
                assertEquals(child, ed.isInSubGraph());
                assertSame(subject, ed.selectedNode);
                assertEquals(17, ed.camX);
                assertEquals(-32, ed.camY);
                assertEquals(.75f, ed.zoom);
                assertEquals(before, s.graph.save(null));
                // 探针历史和冻结状态不写入 NBT，需单独核对。
                // History and freeze state are transient and need independent checks.
                assertTrue(probe.probeFrozen);
                assertEquals(1, probe.probeCount);
                assertEquals(1, probe.probeHead);
                assertEquals(7f, probe.probeHistory[0]);
            }
        }
    }

    @Test
    void radarPracticeLeavesTheLiveIdWireProbeAndCameraAlone() {
        assertProbeIsolated(BlockNodeAllowances.RADAR, NodeType.TARGET_OUT, "float:3");
    }

    @Test
    void kineticPracticeLeavesTheLiveProbeAndBothGraphLevelsAlone() {
        for (var host : List.of(BlockNodeAllowances.KINETIC_GAUGE, BlockNodeAllowances.TRANSMISSION)) {
            assertProbeIsolated(host, NodeType.STRESS, "float:1");
            assertProbeIsolated(host, NodeType.RPM, "float:0");
        }
    }

    @Test
    void musicPracticePreservesTheAmplifierSongAndFrozenProbeInBothGraphs() {
        assertProbeIsolated(BlockNodeAllowances.AMPLIFIER, NodeType.MUSIC, "float:1");
    }

    private static void assertProbeIsolated(NodeAllowance host, NodeType type, String livePin) {
        for (boolean child : List.of(false, true)) {
            var s = new EditorScreen();
            var ed = s.editor;
            ed.setNodeFilter(host::allows);
            if (child) ed.enterSubGraph(s.graph.addNode(NodeType.ENCAPSULATION, 0, 0));
            var graph = ed.getGraph();
            var source = graph.addNode(type, 15, 40);
            if (type == NodeType.MUSIC) {
                source.song.songName = "Live";
                source.song.tempo = 875;
                source.params[2] = 1;
            }
            var probe = graph.addNode(NodeType.DEBUG_PROBE, 250, 40);
            assertTrue(graph.addConnectionWithPinIds(source.id, livePin, probe.id, "float:0"));
            probe.probeFrozen = true;
            probe.probeHistory[0] = 91;
            probe.probeCount = probe.probeHead = 1;
            ed.selectedNode = source;
            ed.camX = -47;
            ed.camY = 32;
            ed.zoom = 1.25f;
            var before = s.graph.save(null);

            // 原图可接同一引脚，也可接不同引脚。练习不能覆盖原图的线或采样。
            // Whether the pin matches the exercise or not, keep the original wire and samples intact.
            var target = TutorialController.resolve(false, source.id, source.type, null, ed.nodeFilter);
            assertNotNull(target);
            completeWiringPractice(s, target.course());
            assertSame(graph, ed.getGraph());
            assertEquals(child, ed.isInSubGraph());
            assertSame(source, ed.selectedNode);
            assertEquals(-47, ed.camX);
            assertEquals(32, ed.camY);
            assertEquals(1.25f, ed.zoom);
            assertEquals(before, s.graph.save(null));
            assertEquals(1, probe.probeCount);
            assertEquals(1, probe.probeHead);
            assertEquals(91, probe.probeHistory[0]);
            assertTrue(probe.probeFrozen);
        }
    }

    @Test
    void targetSpeedPracticeLeavesTheLiveTransmissionAndItsSubgraphsAlone() {
        assertWiringIsolated(NodeType.TX_OUT, BlockNodeAllowances.TRANSMISSION);
    }

    @Test
    void gearboxPracticeLeavesTheMainGraphAndItsSubgraphsAlone() {
        for (var type : List.of(NodeType.MOVE, NodeType.ROTATE, NodeType.WAIT, NodeType.CLUTCH, NodeType.ENCODER))
            assertWiringIsolated(type, BlockNodeAllowances.CNC_GEARBOX);
    }

    @Test
    void relayPracticeLeavesTheMainGraphAndItsSubgraphsAlone() {
        for (var type : List.of(NodeType.RELAY_A, NodeType.RELAY_B))
            assertWiringIsolated(type, BlockNodeAllowances.BLUEPRINT);
    }

    @Test
    void amplifierPracticePreservesLiveGainAndCurveOnBothHostsAndGraphLevels() {
        for (var host : List.of(BlockNodeAllowances.AMPLIFIER, BlockNodeAllowances.SPEAKER))
            assertWiringIsolated(NodeType.AMP, host);
    }

    @Test
    void waveShaperPracticePreservesTheOriginalCurveAndAudioWire() {
        for (var host : List.of(BlockNodeAllowances.AMPLIFIER, BlockNodeAllowances.SPEAKER))
            assertWiringIsolated(NodeType.WSHAPE, host);
    }

    @Test
    void channelPracticePreservesTheLiveLayoutAndSideWireOnBothHostsAndGraphLevels() {
        for (var host : List.of(BlockNodeAllowances.AMPLIFIER, BlockNodeAllowances.SPEAKER))
            assertWiringIsolated(NodeType.CHANNEL, host);
    }

    @Test
    void speakerPlayPracticePreservesTheLiveAudioWireInMainAndNestedGraphs() {
        assertWiringIsolated(NodeType.SPEAKER_PLAY, BlockNodeAllowances.SPEAKER);
    }

    @Test
    void andGatePracticePreservesTheLiveWireOnAllFiveHostsAndBothGraphLevels() {
        for (var host : List.of(BlockNodeAllowances.BLUEPRINT, BlockNodeAllowances.PROGRAM_COMPUTER,
                BlockNodeAllowances.CNC_GEARBOX, BlockNodeAllowances.KINETIC_GAUGE, BlockNodeAllowances.AMPLIFIER))
            assertWiringIsolated(NodeType.AND, host);
    }

    @Test
    void constantPracticeKeepsTheOriginalValueAndOverrideInBothScopes() {
        assertWiringIsolated(NodeType.CONST, BlockNodeAllowances.BLUEPRINT);
    }

    @Test
    void aSecondClickOnTryDoesNotSkipTheNewExercise() {
        RedstoneTutorialTest.bootstrap();
        for (var type : List.of(NodeType.CONST, NodeType.REDSTONE_IN, NodeType.REDSTONE_OUT)) {
            var s = new EditorScreen();
            s.tutorial.open(false, TutorialRegistry.builtIn(type));
            var lesson = s.tutorial.lesson();
            var layout = new TutorialUi.Layout(s.width, s.height);
            lesson.advance();
            lesson.skipDemo();
            lesson.advance();
            assertEquals(PANEL_INVITE, lesson.phase());
            click(s, layout.last());
            click(s, layout.last());
            assertEquals(PANEL_START, lesson.phase());
            click(s, layout.first());
            assertEquals(INTRO, lesson.phase());
            assertTrue(s.sent.isEmpty());
        }
    }

    @Test
    void resizingBeforeReleaseCancelsThePendingHotbarPickEvenBeforeRendering() {
        RedstoneTutorialTest.bootstrap();
        var s = new EditorScreen();
        var course = BasicTutorials.REDSTONE_OUTPUT;
        s.tutorial.open(false, course);
        var lesson = s.tutorial.lesson();
        var panel = new TutorialFrequencyPanel(s, course);
        panel.layout(new TutorialUi.Layout(s.width, s.height).canvas());
        lesson.advance();
        lesson.skipDemo();
        lesson.advance();
        lesson.practice();
        panel.sync(lesson);
        click(s, panel.arrow());
        panel.sync(lesson);
        click(s, panel.slot(0));
        var iron = panel.choice(0);
        assertTrue(s.mouseClicked(iron.x() + 9, iron.y() + 9, 0));
        int cue = lesson.cue();
        s.width = 320;
        s.height = 240;
        assertTrue(s.mouseReleased(iron.x() + 9, iron.y() + 9, 0));
        assertEquals(cue, lesson.cue());
        assertEquals(0, lesson.panelStep());
        panel.layout(new TutorialUi.Layout(s.width, s.height).canvas());
        click(s, panel.slot(0));
        click(s, panel.choice(0));
        assertEquals(1, lesson.panelStep());
        click(s, new TutorialUi.Layout(s.width, s.height).first());
        assertEquals(INTRO, lesson.phase());
        assertTrue(s.sent.isEmpty());
    }

    @Test
    void frequencyClicksAndWiringStayLocalOnBothRedstoneLessons() {
        RedstoneTutorialTest.bootstrap();
        for (var type : List.of(NodeType.REDSTONE_IN, NodeType.REDSTONE_OUT)) {
            var s = new EditorScreen();
            s.width = 320;
            s.height = 240;
            s.editor.setNodeFilter(BlockNodeAllowances.BLUEPRINT::allows);
            var live = s.graph.addNode(type, 50, 50);
            var pair = BasicTutorials.frequencyPair();
            live.itemParams[0] = pair[1];
            live.itemParams[1] = pair[0];
            s.editor.selectedNode = live;
            var target = TutorialController.resolve(false, live.id, type, null, s.editor.nodeFilter);
            assertNotNull(target);
            completeWiringPractice(s, target.course());
            assertSame(live, s.editor.selectedNode);
            assertSame(pair[1], live.itemParams[0]);
            assertSame(pair[0], live.itemParams[1]);
            assertNull(s.editor.popups.hotbarNode);
            assertTrue(s.graph.connections.isEmpty());
        }
    }

    @Test
    void theTutorialCannotCaptureReleaseDuringAnEditorChartDrag() {
        var s = new EditorScreen();
        var chart = s.editor.chart;
        var wave = s.graph.addNode(NodeType.WSHAPE, 0, 0);
        assertTrue(TutorialController.eligible(s.editor));
        chart.draggingCtrlNode = wave.id;
        chart.draggingCtrlIdx = 1;
        assertFalse(TutorialController.eligible(s.editor));
        chart.draggingCtrlNode = chart.draggingCtrlIdx = -1;
        chart.draggingXMarkerNode = s.graph.addNode(NodeType.DEBUG_SIGNAL_GEN, 300, 0).id;
        assertFalse(TutorialController.eligible(s.editor));
        chart.draggingXMarkerNode = -1;
        assertTrue(TutorialController.eligible(s.editor));
    }

    @Test
    void allVectorLessonsLeaveTheOriginalGraphAndSubgraphIntact() {
        for (var type : NodeCategory.VECTOR.types) {
            for (var host : List.of(BlockNodeAllowances.BLUEPRINT, BlockNodeAllowances.PROGRAM_COMPUTER,
                    BlockNodeAllowances.CNC_GEARBOX)) assertWiringIsolated(type, host);
        }
    }

    private static void assertWiringIsolated(NodeType type, NodeAllowance host) {
        for (boolean child : List.of(false, true)) {
            var s = new EditorScreen();
            var ed = s.editor;
            ed.setNodeFilter(host::allows);
            if (child) ed.enterSubGraph(s.graph.addNode(NodeType.ENCAPSULATION, 0, 0));
            var graph = ed.getGraph();
            boolean audio = type == NodeType.WSHAPE || type == NodeType.CHANNEL || type == NodeType.SPEAKER_PLAY;
            var source = graph.addNode(audio ? NodeType.AMP :
                type.inputType(0) == PinType.VEC3 ? NodeType.VEC3_CONST : NodeType.CONST, 0, 0);
            source.params[0] = 25;
            var subject = graph.addNode(type, 160, 0);
            if (type == NodeType.AMP) subject.params[0] = 1.5f;
            if (type == NodeType.CHANNEL) {
                // 练习的 5.1 没有右侧环绕口，误改原图会剪掉这条线。
                // The lesson's 5.1 layout lacks this side output. Changing the live layout would prune the wire.
                subject.params[0] = ChannelLayout.SURROUND_7_1;
                var sink = graph.addNode(NodeType.WSHAPE, 360, 0);
                assertTrue(graph.addConnectionWithPinIds(subject.id, "audio:sr", sink.id, "audio:0"));
            }
            if (subject.isCurveNode()) {
                subject.curveX = new float[]{0, .25f, 1};
                subject.curveY = new float[]{0, .75f, 1};
            }
            var params = subject.params.clone();
            String livePin = subject.inputPinId(type == NodeType.AMP ? 1 : 0);
            assertTrue(graph.addConnectionWithPinIds(source.id, source.outputPinId(0), subject.id, livePin));
            ed.selectedNode = subject;
            ed.camX = -47;
            ed.camY = 32;
            ed.zoom = 1.25f;
            var before = s.graph.save(null);
            var target = TutorialController.resolve(false, subject.id, type, null, ed.nodeFilter);
            assertNotNull(target, type.id);
            completeWiringPractice(s, target.course());
            assertSame(graph, ed.getGraph());
            assertEquals(child, ed.isInSubGraph());
            assertSame(subject, ed.selectedNode);
            assertEquals(-47, ed.camX);
            assertEquals(32, ed.camY);
            assertEquals(1.25f, ed.zoom);
            assertArrayEquals(params, subject.params);
            if (type == NodeType.CHANNEL) assertEquals(2, graph.connections.size());
            assertEquals(before, s.graph.save(null));
        }
    }

    private static void completeWiringPractice(EditorScreen s, NodeTutorial course) {
        s.tutorial.open(false, course);
        var lesson = s.tutorial.lesson();
        var layout = new TutorialUi.Layout(s.width, s.height);
        var canvas = new TutorialCanvas(s, course);
        var area = layout.canvas();
        canvas.layout(area.x(), area.y(), area.w(), area.h());
        if (BasicTutorials.frequency(course)) {
            var panel = new TutorialFrequencyPanel(s, course);
            panel.layout(area);
            lesson.advance();
            lesson.skipDemo();
            lesson.advance();
            lesson.practice();
            panel.sync(lesson);
            click(s, panel.arrow());
            panel.sync(lesson);
            for (int index : List.of(1, 0)) {
                click(s, panel.slot(index));
                click(s, panel.choice(index));
            }
            assertEquals(PANEL_PASSED, lesson.phase());
            lesson.advance();
        } else if (course == WaveShaperTutorial.COURSE || course == ChannelSplitTutorial.COURSE) {
            lesson.advance();
            lesson.skipDemo();
            lesson.advance();
            lesson.practice();
            canvas.preview(lesson);
            var start = canvas.attention(lesson, 0, 0, true);
            if (course == ChannelSplitTutorial.COURSE) {
                click(s, start);
                assertEquals(PANEL_PRACTICE, lesson.phase());
                canvas.preview(lesson);
                click(s, canvas.attention(lesson, 0, 0, true));
            } else {
                doubleClick(s, start);
                assertEquals(1, lesson.panelStep());
                canvas.preview(lesson);
                var end = canvas.attention(lesson, 0, 0, true);
                assertTrue(s.mouseClicked(start.x(), start.y(), 0));
                assertTrue(s.mouseDragged(end.x(), end.y(), 0, end.x() - start.x(), end.y() - start.y()));
                assertTrue(s.mouseReleased(end.x(), end.y(), 0));
            }
            assertEquals(PANEL_PASSED, lesson.phase());
            lesson.advance();
        } else lesson.skipPanel();
        for (var line : course.intro()) lesson.advance();
        lesson.skipDemo();
        lesson.advance();
        lesson.practice();

        canvas.preview(lesson);
        for (var step : course.demo()) {
            var wire = step.wire();
            var start = canvas.pinCenter(wire.from(), false);
            var end = canvas.pinCenter(wire.to(), true);
            assertTrue(s.mouseClicked(start.x(), start.y(), 0));
            assertTrue(s.mouseDragged(end.x(), end.y(), 0, end.x() - start.x(), end.y() - start.y()));
            assertTrue(s.mouseReleased(end.x(), end.y(), 0));
        }
        assertEquals(PASSED, lesson.phase());
        click(s, layout.close());
        assertFalse(s.tutorial.active());
        assertEquals(0, s.inputs);
        assertTrue(s.sent.isEmpty());
        assertEquals(0, s.editor.history.undoDepth());
        assertFalse(s.editor.hasUnsentEdits());
    }

    @Test
    void pinchBeforeFirstFrameMovesOnlyTheTutorialPinTargets() {
        var s = new EditorScreen();
        s.editor.zoom = 0.75f;
        s.tutorial.open(false, ADD);
        s.editor.applyGestureZoom(0.5, 150, 140);
        var lesson = s.tutorial.lesson();
        lesson.advance();
        lesson.advance();
        lesson.skipDemo();
        lesson.advance();
        lesson.practice();

        // 按捏合后的位置接线，验证手势确实传给了教程画布。
        // Wire at the zoomed positions to verify the pinch reached the lesson canvas.
        var expected = new TutorialCanvas(s, ADD);
        var view = new TutorialUi.Layout(s.width, s.height).canvas();
        expected.layout(view.x(), view.y(), view.w(), view.h());
        expected.pinch(0.5, 150, 140);
        var from = expected.output(FIVE);
        var to = expected.input(A);
        s.mouseClicked(from.x(), from.y(), 0);
        s.mouseReleased(to.x(), to.y(), 0);
        assertEquals(PASSED, lesson.phase());
        assertEquals(0.75f, s.editor.zoom);
        s.keyPressed(GLFW_KEY_ESCAPE, 0, 0);
        s.editor.applyGestureZoom(2, 150, 140);
        assertEquals(1.5f, s.editor.zoom);
    }

    @Test
    void closingBetweenFramesDiscardsBothPendingNativePinches() throws ReflectiveOperationException {
        assertPinchesDiscarded(s -> s.keyPressed(GLFW_KEY_ESCAPE, 0, 0));
        assertPinchesDiscarded(s -> {
            var close = new TutorialUi.Layout(s.width, s.height).close();
            s.mouseClicked(close.x() + 1, close.y() + 1, 0);
        });
        assertPinchesDiscarded(EditorScreen::removed);
    }

    private static void assertPinchesDiscarded(Consumer<EditorScreen> exit) throws ReflectiveOperationException {
        var s = new EditorScreen();
        var ed = s.editor;
        ed.zoom = 0.75f;
        ed.camX = -71;
        ed.camY = 45;
        s.tutorial.open(false, ADD);
        // 事件在最后一帧之后到达，下一次消费已经回到原编辑器。
        // Events arrive after the last tutorial frame. The next drain belongs to the editor.
        var win = Win32GestureZoom.class.getDeclaredField("pendingScale");
        var mac = MacGestureZoom.class.getDeclaredField("pendingScale");
        win.setAccessible(true);
        mac.setAccessible(true);
        try {
            win.setDouble(null, 1.25);
            mac.setDouble(null, 1.2);
            exit.accept(s);
            assertFalse(s.tutorial.active());
            Win32GestureZoom.drain(ed, 100, 110);
            MacGestureZoom.drain(ed, 100, 110);
            assertEquals(0.75f, ed.zoom);
            assertEquals(-71, ed.camX);
            assertEquals(45, ed.camY);
        } finally {
            win.setDouble(null, 1.0);
            mac.setDouble(null, 1.0);
        }
    }

    @Test
    void closingFromTranscriptLeavesMenuStateAndEditorIntact() {
        var s = new EditorScreen();
        var state = new CompoundTag();
        state.putString("query", "add");
        state.putInt("scroll", 37);
        s.editor.renderer.addMenu.applyPanel(state);
        var layout = new TutorialUi.Layout(s.width, s.height);
        s.tutorial.open(false, ADD);
        var lesson = s.tutorial.lesson();
        var log = layout.log();
        s.mouseClicked(log.x() + 1, log.y() + 1, 0);
        s.mouseReleased(log.x() + 1, log.y() + 1, 0);
        s.mouseScrolled(log.x(), 120, 0, -1);
        assertTrue(s.tutorial.active());
        assertEquals(INTRO, lesson.phase());
        var close = layout.close();
        s.mouseClicked(close.x() + 1, close.y() + 1, 0);
        assertFalse(s.tutorial.active());
        s.mouseReleased(close.x() + 1, close.y() + 1, 0);
        assertEquals(0, s.inputs);
        assertEquals(0, s.closes);
        assertEquals(GraphSidebar.Section.NONE, s.editor.sidebar.openSection());
        var after = new CompoundTag();
        s.editor.renderer.addMenu.capturePanel(after);
        assertEquals("add", after.getString("query"));
        assertEquals(37, after.getInt("scroll"));
    }

    @Test
    void practiceDoesNotRollBackCollaborationOrConsumeTheUsersUndo() {
        var s = new EditorScreen();
        var ed = s.editor;
        var owner = s.graph.addNode(NodeType.ENCAPSULATION, 0, 0);
        ed.enterSubGraph(owner);
        var graph = owner.subGraph;
        var mine = graph.addNode(NodeType.CONST, 30, 50);
        var peer = graph.addNode(NodeType.CONST, 30, 120);
        var removed = graph.addNode(NodeType.ADD, 210, 80);
        ed.camX = -71;
        ed.camY = 45;
        ed.zoom = 0.75f;
        ed.selectedNode = mine;
        ed.selectedNodes.addAll(Set.of(mine, removed));

        // 本地改动等待建点回执，回执在练习期间到达。 / An edit awaits the server ID, assigned during practice.
        ed.sendOp(GraphOp.addNodeRequest(BlockPos.ZERO, owner.id, mine.id, mine.type, mine.x, mine.y, LOCAL));
        var edit = GraphOp.setParam(BlockPos.ZERO, owner.id, mine.id, 0, 7, LOCAL);
        ed.sendOp(edit);
        ed.recordOp(edit, 0, 0, mine.params[0], null);
        mine.params[0] = 7;
        assertTrue(ed.hasUnsentEdits());
        assertEquals(1, s.sent.size());

        s.tutorial.open(false, ADD);
        var lesson = s.tutorial.lesson();
        lesson.advance();
        lesson.advance();
        lesson.skipDemo();
        lesson.advance();
        lesson.practice();
        assertEquals(PRACTICE, lesson.phase());
        s.onRemoteOp(GraphOp.setParam(BlockPos.ZERO, owner.id, peer.id, 0, 37, PEER));
        s.onRemoteOp(new GraphOp(OpType.REMOVE_NODE, BlockPos.ZERO, owner.id, removed.id, PEER));
        s.handleAck(new GraphEditAckPacket(BlockPos.ZERO, s.sent.getFirst().tempId(), 42, 1));
        assertFalse(ed.hasUnsentEdits());
        assertEquals(2, s.sent.size());
        assertEquals(42, s.sent.getLast().targetNodeId());
        lesson.connect(FIVE, A);
        assertEquals(PASSED, lesson.phase());
        s.keyPressed(GLFW_KEY_ESCAPE, 0, 0);

        assertFalse(s.tutorial.active());
        assertEquals(0, s.closes);
        assertSame(owner, ed.getEncapsulationParent());
        assertSame(graph, ed.getGraph());
        assertSame(mine, graph.findNode(42));
        assertSame(mine, ed.selectedNode);
        assertEquals(Set.of(mine), ed.selectedNodes);
        assertNull(graph.findNode(removed.id));
        assertEquals(37, peer.params[0]);
        assertEquals(-71, ed.camX);
        assertEquals(45, ed.camY);
        assertEquals(0.75f, ed.zoom);
        assertEquals(2, s.sent.size());
        assertEquals(1, ed.history.undoDepth());
        ed.history.opUndo();
        assertEquals(3, s.sent.size());
        assertEquals(1, mine.params[0]);
        assertEquals(37, peer.params[0]);
        assertEquals(owner.id, s.sent.getLast().ownerNodeId());
        assertEquals(42, s.sent.getLast().targetNodeId());
    }
}
