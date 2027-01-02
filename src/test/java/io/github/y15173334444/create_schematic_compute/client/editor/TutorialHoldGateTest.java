package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.GraphOp;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

/** 长按 W 的资格门：悬停、tutorialBlocked、修饰键与字符吞没。 /
 *  The hold-W gate: hover, tutorialBlocked, modifiers and swallowed characters. */
class TutorialHoldGateTest {

    private static final class GateScreen extends AbstractGraphScreen {
        final NodeGraph graph = new NodeGraph();
        final List<GraphOp> sent = new ArrayList<>();
        boolean blocked;

        GateScreen() {
            super(Component.empty(), BlockPos.ZERO);
            width = 640;
            height = 360;
        }

        @Override public NodeGraph getGraph() { return graph; }
        @Override public void saveGraph() { fail("unexpected save"); }
        @Override public void toggleRunning(boolean start) { fail("unexpected run toggle"); }
        @Override public boolean isRunning() { return false; }
        @Override public void sendOp(GraphOp op) { sent.add(op); }
        @Override public boolean tutorialBlocked() { return blocked; }
        @Override protected boolean isBlockEntityValid() { return true; }
        @Override protected EditStateView getBE() { return null; }
        @Override protected boolean allowsIdleMode() { return false; }
        @Override protected void finishClose() {}
    }

    private static int[] hoverPoint(GateScreen s, GraphNode node) {
        return new int[] {(int) s.editor.c2sX(node.x) + 30, (int) s.editor.c2sY(node.y) + 10};
    }

    @Test
    void holdStartsOnHoveredCourseNodeAndSwallowsWUntilRelease() {
        var s = new GateScreen();
        var node = s.graph.addNode(io.github.y15173334444.create_schematic_compute.graph.NodeType.ADD, 20, 40);
        s.editor.spatialIndex.build(s.graph.nodes, s.editor.expandedNodeIds);
        int[] at = hoverPoint(s, node);
        long now = System.nanoTime();

        var state = s.tutorial.advanceHold(s.editor, at[0], at[1], now);
        assertNotNull(state);
        assertTrue(state.hovering());
        assertTrue(s.tutorial.beginHold(s.editor, GLFW_KEY_W, 0));
        // 按住期间的重复键与 w 字符都不外泄（编辑器与 W 移动看不见它们）。
        // While held, key repeats and the w character never leak to the editor.
        assertTrue(s.tutorial.key(GLFW_KEY_W, 0));
        assertTrue(s.tutorial.typed('w'));
        assertFalse(s.tutorial.typed('a'));

        s.tutorial.advanceHold(s.editor, at[0], at[1], System.nanoTime() + TutorialHold.DURATION_NS);
        assertTrue(s.tutorial.active());
        s.tutorial.reset();
        assertFalse(s.tutorial.active());
        assertTrue(s.sent.isEmpty());
    }

    @Test
    void blockedHostSuspendsHintAndHold() {
        var s = new GateScreen();
        var node = s.graph.addNode(io.github.y15173334444.create_schematic_compute.graph.NodeType.ADD, 20, 40);
        s.editor.spatialIndex.build(s.graph.nodes, s.editor.expandedNodeIds);
        int[] at = hoverPoint(s, node);

        // 模态手势（AR 搬面板 / 转视角 / 子界面）期间：无提示、无长按。
        // During a modal host gesture: no hint, no hold.
        s.blocked = true;
        assertNull(s.tutorial.advanceHold(s.editor, at[0], at[1], System.nanoTime()));
        assertFalse(s.tutorial.beginHold(s.editor, GLFW_KEY_W, 0));
        s.tutorial.keyUp(GLFW_KEY_W);
        s.blocked = false;

        // 长按中途进入模态手势：进度清零，绝不开课。
        // A gesture mid-hold resets the progress; no lesson opens.
        assertNotNull(s.tutorial.advanceHold(s.editor, at[0], at[1], System.nanoTime()));
        assertTrue(s.tutorial.beginHold(s.editor, GLFW_KEY_W, 0));
        s.blocked = true;
        assertNull(s.tutorial.advanceHold(s.editor, at[0], at[1], System.nanoTime()));
        s.tutorial.advanceHold(s.editor, at[0], at[1], System.nanoTime() + TutorialHold.DURATION_NS);
        assertFalse(s.tutorial.active());
        s.tutorial.keyUp(GLFW_KEY_W);
    }

    @Test
    void modifiersAndMissingHoverNeverStartTheHold() {
        var s = new GateScreen();
        var node = s.graph.addNode(io.github.y15173334444.create_schematic_compute.graph.NodeType.ADD, 20, 40);
        s.editor.spatialIndex.build(s.graph.nodes, s.editor.expandedNodeIds);
        int[] at = hoverPoint(s, node);

        // 带修饰键的 W 不是长按手势。 / A modified W is not the hold gesture.
        assertNotNull(s.tutorial.advanceHold(s.editor, at[0], at[1], System.nanoTime()));
        assertFalse(s.tutorial.beginHold(s.editor, GLFW_KEY_W, GLFW_MOD_CONTROL));
        s.tutorial.keyUp(GLFW_KEY_W);
        // 无悬停目标：按了也不起长按。 / No hovered target: pressing W starts nothing.
        s.tutorial.advanceHold(s.editor, 8, 8, System.nanoTime());
        assertFalse(s.tutorial.beginHold(s.editor, GLFW_KEY_W, 0));
        s.tutorial.keyUp(GLFW_KEY_W);
        // 首见提示期过后，空处既无提示也无长按。 / Past the first-hint window, empty canvas shows nothing.
        assertNull(s.tutorial.advanceHold(s.editor, 8, 8, System.nanoTime() + TutorialHold.DURATION_NS * 12L));
        assertFalse(s.tutorial.active());
    }
}
