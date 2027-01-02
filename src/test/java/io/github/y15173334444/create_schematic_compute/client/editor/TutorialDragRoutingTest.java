package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.GraphOp;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static io.github.y15173334444.create_schematic_compute.client.editor.AddFixture.*;
import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.PRACTICE;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

/** 教程拖拽的转发语义与真实入口链：折算值生效、出界冻结不转发但吞手势、普通编辑器保持原样；
 *  按下/拖动/松手必须走生产入口（mouseClicked → tutorialPress 锚定）并能在实际目标上落线。
 *  Tutorial drag routing and the real entry chain: folded values take effect, a frozen fold
 *  forwards nothing but stays consumed, and the normal editor keeps its raw behavior. Presses,
 *  drags and releases must run through the production entries (mouseClicked → tutorialPress
 *  anchoring) and land wires on actual targets. */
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

    /** 真实折算器 + 确定性画布矩形的无头替身（AR 的面板投影走源码接线断言）。
     *  A headless double wiring the real fold to a deterministic canvas rect (the AR panel
     *  projection is covered by the source-wiring assertions). */
    private static final class FoldedScreen extends AbstractGraphScreen {
        final NodeGraph graph = new NodeGraph();
        final List<GraphOp> sent = new ArrayList<>();
        final TutorialDragFold fold = new TutorialDragFold();
        double[] lastDrag;

        FoldedScreen() {
            super(Component.empty(), BlockPos.ZERO);
            width = 640;
            height = 360;
        }

        private boolean onCanvas(double x, double y) {
            var box = new TutorialUi.Layout(width, height).canvas();
            return x >= box.x() && x < box.x() + box.w() && y >= box.y() && y < box.y() + box.h();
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

        // 与 ArGraphScreen.tutorialPress/tutorialDrag/tutorialReleasePoint 同构。
        // Same shape as ArGraphScreen's press/drag/release folds.
        @Override protected double[] tutorialPress(double mx, double my) {
            if (onCanvas(mx, my)) {
                fold.anchor(mx, my);
                return new double[] {mx, my};
            }
            fold.reset();
            return new double[] {-1000, -1000};
        }

        @Override protected double[] tutorialDrag(double mx, double my, double dx, double dy) {
            lastDrag = fold.drag(onCanvas(mx, my), mx, my);
            return lastDrag;
        }

        @Override protected double[] tutorialReleasePoint(double mx, double my) {
            double[] point = fold.release(onCanvas(mx, my), mx, my);
            return point != null ? point : new double[] {-1000, -1000};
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

    private static TutorialCanvas geometry(FoldedScreen s) {
        var canvas = new TutorialCanvas(s, ADD);
        var area = new TutorialUi.Layout(s.width, s.height).canvas();
        canvas.layout(area.x(), area.y(), area.w(), area.h());
        return canvas;
    }

    private static void reachPractice(FoldedScreen s) {
        s.tutorial.open(false, ADD);
        var lesson = s.tutorial.lesson();
        for (var line : ADD.intro()) lesson.advance();
        lesson.skipDemo();
        lesson.advance();
        lesson.practice();
        assertEquals(PRACTICE, lesson.phase());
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

    @Test
    void pressDragReleaseChainConnectsFromANonZeroOrigin() {
        var s = new FoldedScreen();
        reachPractice(s);
        var lesson = s.tutorial.lesson();
        var geo = geometry(s);
        var from = geo.pinCenter(FIVE, false);
        var to = geo.pinCenter(A, true);
        assertNotEquals(0, (double) from.x(), 1e-9);   // 非零起点 / the gesture starts away from the origin

        // 真实入口链：mouseClicked 锚定 → mouseDragged 折算 → mouseReleased 落线。
        // The real entry chain: mouseClicked anchors, mouseDragged folds, mouseReleased lands the wire.
        assertTrue(s.mouseClicked(from.x(), from.y(), GLFW_MOUSE_BUTTON_LEFT));
        assertTrue(s.mouseDragged(to.x(), to.y(), GLFW_MOUSE_BUTTON_LEFT, to.x() - from.x(), to.y() - from.y()));
        // 位置 = 当次投影（零偏移）；增量 = 相邻投影差。 / Position = the projection (zero offset); delta = consecutive difference.
        assertArrayEquals(new double[] {to.x(), to.y(), to.x() - from.x(), to.y() - from.y()}, s.lastDrag, 1e-9);
        assertTrue(s.mouseReleased(to.x(), to.y(), GLFW_MOUSE_BUTTON_LEFT));
        assertEquals(FIVE, lesson.source(A));   // 在实际目标上释放成功 / released on the actual target
        assertTrue(s.sent.isEmpty());
    }

    @Test
    void twoConsecutiveGesturesDoNotDrift() {
        var s = new FoldedScreen();
        reachPractice(s);
        var lesson = s.tutorial.lesson();
        var geo = geometry(s);

        // 课程预接了 B→THREE：先拆干净，两段手势才都真实落线。 / The course pre-wires B→THREE;
        // clear it first so both gestures really land their wires.
        lesson.disconnect(B);
        assertNull(lesson.source(B));
        assertEquals(PRACTICE, lesson.phase());

        // 第一段：FIVE → A（单线保持练习阶段）。 / First gesture: FIVE onto A (a single wire keeps practice).
        var from1 = geo.pinCenter(FIVE, false);
        var to1 = geo.pinCenter(A, true);
        s.mouseClicked(from1.x(), from1.y(), GLFW_MOUSE_BUTTON_LEFT);
        s.mouseDragged(to1.x(), to1.y(), GLFW_MOUSE_BUTTON_LEFT, 0, 0);
        s.mouseReleased(to1.x(), to1.y(), GLFW_MOUSE_BUTTON_LEFT);
        assertEquals(FIVE, lesson.source(A));
        assertEquals(PRACTICE, lesson.phase());

        // 第二段：THREE → B——松手复位 + 新按下锚定，位置与增量都不带第一段的偏移。
        // Second gesture: the release reset the fold and the press re-anchored — neither the
        // position nor the delta carries any offset from the first gesture.
        var from2 = geo.pinCenter(THREE, false);
        var to2 = geo.pinCenter(B, true);
        s.mouseClicked(from2.x(), from2.y(), GLFW_MOUSE_BUTTON_LEFT);
        s.mouseDragged(to2.x(), to2.y(), GLFW_MOUSE_BUTTON_LEFT, 0, 0);
        assertArrayEquals(new double[] {to2.x(), to2.y(), to2.x() - from2.x(), to2.y() - from2.y()}, s.lastDrag, 1e-9);
        s.mouseReleased(to2.x(), to2.y(), GLFW_MOUSE_BUTTON_LEFT);
        assertEquals(THREE, lesson.source(B));
    }

    @Test
    void reEntryAfterAnExcursionStillLandsOnTheTarget() {
        var s = new FoldedScreen();
        reachPractice(s);
        var lesson = s.tutorial.lesson();
        var geo = geometry(s);
        var from = geo.pinCenter(FIVE, false);
        var to = geo.pinCenter(A, true);

        // 出界冻结、回画布重对齐、增量归零——松手仍落在实际目标，不积累偏移。
        // Freeze off canvas, re-align on return with a zero delta — the release still lands on
        // the actual target; offsets never accumulate.
        s.mouseClicked(from.x(), from.y(), GLFW_MOUSE_BUTTON_LEFT);
        s.mouseDragged(-500, to.y(), GLFW_MOUSE_BUTTON_LEFT, 0, 0);     // 出界 / off canvas
        assertArrayEquals(new double[] {from.x(), from.y(), 0, 0}, s.lastDrag, 1e-9);
        s.mouseDragged(to.x(), to.y(), GLFW_MOUSE_BUTTON_LEFT, 0, 0);   // 重入 / re-entry
        assertArrayEquals(new double[] {to.x(), to.y(), 0, 0}, s.lastDrag, 1e-9);
        s.mouseReleased(to.x(), to.y(), GLFW_MOUSE_BUTTON_LEFT);
        assertEquals(FIVE, lesson.source(A));
    }

    @Test
    void scrollNeverReAnchorsAndOffPressVoidsStalePoints() {
        var s = new FoldedScreen();
        s.tutorial.open(false, ADD);
        s.tutorial.overlay().layout(640, 360);

        assertTrue(s.mouseClicked(100, 120, GLFW_MOUSE_BUTTON_LEFT));      // 锚定 (100,120) / anchor
        assertTrue(s.mouseScrolled(300, 300, 0, 1));                       // 滚轮不得重新锚定 / the wheel must not re-anchor
        assertTrue(s.mouseDragged(120, 150, GLFW_MOUSE_BUTTON_LEFT, 20, 30));
        // 增量仍相对按下点（滚轮若重新锚定会变成 -180/-150）。 / The delta still runs from the press
        // (a scroll re-anchor would have produced -180/-150).
        assertArrayEquals(new double[] {120, 150, 20, 30}, s.lastDrag, 1e-9);

        // 屏外按下作废锚点：残点不转发，新手势从自身投影起。 / An off-canvas press voids the anchor:
        // the stale point forwards nothing and a new gesture starts from its own projection.
        assertTrue(s.mouseClicked(-500, -500, GLFW_MOUSE_BUTTON_LEFT));
        assertTrue(s.mouseDragged(-600, -600, GLFW_MOUSE_BUTTON_LEFT, 0, 0));
        assertNull(s.lastDrag);
        assertTrue(s.mouseDragged(315, 200, GLFW_MOUSE_BUTTON_LEFT, 0, 0));
        assertArrayEquals(new double[] {315, 200, 0, 0}, s.lastDrag, 1e-9);
        assertTrue(s.sent.isEmpty());
    }
}
