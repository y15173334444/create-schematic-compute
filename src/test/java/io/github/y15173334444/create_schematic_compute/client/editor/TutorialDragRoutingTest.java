package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.GraphOp;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static io.github.y15173334444.create_schematic_compute.client.editor.AddFixture.ADD;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

/** 教程拖拽的转发语义：折算值生效、出界冻结不转发但吞手势、普通编辑器保持原样。 /
 *  Tutorial drag routing: folded values take effect, a frozen fold forwards nothing but stays
 *  consumed, and the normal editor keeps its raw behavior. */
class TutorialDragRoutingTest {

    private static final class DragScreen extends AbstractGraphScreen {
        final NodeGraph graph = new NodeGraph();
        final List<GraphOp> sent = new ArrayList<>();
        final List<double[]> handled = new ArrayList<>();
        double[] foldResult;
        double[] foldSeen;

        DragScreen() {
            super(Component.empty(), BlockPos.ZERO);
            width = 640;
            height = 360;
        }

        @Override public NodeGraph getGraph() { return graph; }
        @Override public void saveGraph() { fail("unexpected save"); }
        @Override public void toggleRunning(boolean start) { fail("unexpected run toggle"); }
        @Override public boolean isRunning() { return false; }
        @Override public void sendOp(GraphOp op) { sent.add(op); }
        @Override protected boolean isBlockEntityValid() { return true; }
        @Override protected EditStateView getBE() { return null; }
        @Override protected boolean allowsIdleMode() { return false; }
        @Override protected void finishClose() {}

        @Override protected double[] tutorialDrag(double mx, double my, double dx, double dy) {
            foldSeen = new double[] {mx, my, dx, dy};
            return foldResult;
        }

        @Override protected boolean handleMouseDragged(double mx, double my, int btn, double dx, double dy) {
            handled.add(new double[] {mx, my, dx, dy});
            return true;
        }
    }

    private static CompoundTag canvasState(DragScreen s) {
        var tag = new CompoundTag();
        s.tutorial.overlay().captureRemote(tag);
        return tag.getCompound("canvas");
    }

    private static float canvasCamX(DragScreen s) {
        return canvasState(s).getFloat("camX");
    }

    /** 画布内一个必然命中的点。 / A point guaranteed to land inside the lesson canvas. */
    private static double[] canvasPoint(DragScreen s) {
        var box = new TutorialUi.Layout(s.width, s.height).canvas();
        return new double[] {box.x() + 8, box.y() + 8};
    }

    @Test
    void foldedPositionAndDeltaReachTheLessonCanvas() {
        var s = new DragScreen();
        s.tutorial.open(false, ADD);
        var overlay = s.tutorial.overlay();
        overlay.layout(640, 360);
        double[] at = canvasPoint(s);
        overlay.click(at[0], at[1], GLFW_MOUSE_BUTTON_LEFT);   // 画布内按下起平移 / press on canvas starts a pan
        float before = canvasCamX(s);

        s.foldResult = new double[] {at[0], at[1], 7, 0};
        assertTrue(s.mouseDragged(9, 9, GLFW_MOUSE_BUTTON_LEFT, 999, 999));
        // 折算增量进画布（camX += dx/zoom），窗口增量不进；手势被吞，编辑器不见事件。
        // The folded delta reaches the canvas (camX += dx/zoom) — window deltas never do; the
        // gesture is consumed and the editor sees nothing.
        assertArrayEquals(new double[] {9, 9, 999, 999}, s.foldSeen, 1e-9);
        float zoom = canvasState(s).getFloat("zoom");
        assertEquals(before + 7f / zoom, canvasCamX(s), 1e-4);
        assertTrue(s.handled.isEmpty());
        assertTrue(s.sent.isEmpty());
    }

    @Test
    void frozenFoldForwardsNothingButStillConsumesTheGesture() {
        var s = new DragScreen();
        s.tutorial.open(false, ADD);
        var overlay = s.tutorial.overlay();
        overlay.layout(640, 360);
        double[] at = canvasPoint(s);
        overlay.click(at[0], at[1], GLFW_MOUSE_BUTTON_LEFT);
        float before = canvasCamX(s);

        s.foldResult = null;   // 出界冻结 / frozen off canvas
        assertTrue(s.mouseDragged(9, 9, GLFW_MOUSE_BUTTON_LEFT, 30, 40));
        assertEquals(before, canvasCamX(s), 1e-6);   // 零位移 / zero movement
        assertTrue(s.handled.isEmpty());
    }

    @Test
    void normalEditorKeepsRawDeltasWhenNoTutorialRuns() {
        var s = new DragScreen();
        s.foldResult = new double[] {1, 2, 3, 4};
        // 教程未开：不折算、不吞手势，窗口增量原样进编辑器（普通编辑器行为）。
        // Without a tutorial: nothing folds, nothing is swallowed — raw window deltas reach the
        // editor unchanged (the normal editor's behavior).
        assertTrue(s.mouseDragged(50, 60, GLFW_MOUSE_BUTTON_LEFT, 3, 4));
        assertNull(s.foldSeen);
        assertEquals(1, s.handled.size());
        assertArrayEquals(new double[] {50, 60, 3, 4}, s.handled.getFirst(), 1e-9);
    }
}
