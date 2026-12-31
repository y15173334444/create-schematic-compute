package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Pin;
import io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Source;
import io.github.y15173334444.create_schematic_compute.client.editor.WireGeometry.Pt;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import org.junit.jupiter.api.Test;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Pin.*;
import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Source.*;
import static org.junit.jupiter.api.Assertions.*;

class TutorialCanvasTest {
    private final TutorialCanvas canvas = new TutorialCanvas(null);
    private final TutorialLesson lesson = new TutorialLesson();

    TutorialCanvasTest() {
        canvas.layout(10, 20, 170, 115);
    }

    private void practice() {
        lesson.advance();
        lesson.advance();
        lesson.skipDemo();
        lesson.advance();
        lesson.practice();
    }

    private void connect(Source source, Pin pin) {
        Pt from = canvas.output(source), to = canvas.input(pin);
        assertTrue(canvas.click(from.x(), from.y(), 0, lesson));
        assertTrue(canvas.dragging());
        canvas.drag(to.x(), to.y(), 0, to.x() - from.x(), to.y() - from.y());
        canvas.scroll(to.x(), to.y(), 4);
        assertEquals(from, canvas.output(source));
        assertEquals(to, canvas.input(pin));
        canvas.release(to.x(), to.y(), 0, lesson);
        assertFalse(canvas.dragging());
    }

    private boolean deleteWire(Source source, Pin pin) {
        Pt from = canvas.output(source), to = canvas.input(pin);
        float x = WireGeometry.bezierX(from.x(), to.x(), 0.75f);
        float y = WireGeometry.bezierY(from.y(), to.y(), 0.75f);
        return canvas.deleteHovered(x, y, lesson);
    }

    @Test
    void attentionUsesTheRenderedTipAndKeepsTheRejectedPinInViewAfterZoom() {
        assertEquals(canvas.input(B), canvas.attention(lesson, 11, 25, true));
        assertNull(canvas.attention(lesson, 11, 25, false));
        lesson.advance();
        Pt start = canvas.output(FIVE), end = canvas.input(A);
        assertEquals(end, canvas.attention(lesson, 0, 0, true));
        lesson.advance();
        assertEquals(start, canvas.attention(lesson, 0, 0, false));
        lesson.tick(TutorialLesson.DEMO_MS * 59 / 100);
        Pt tip = canvas.attention(lesson, 0, 0, false);
        assertEquals(WireGeometry.bezierX(start.x(), end.x(), 0.5f), tip.x(), 0.001);
        assertEquals(WireGeometry.bezierY(start.y(), end.y(), 0.5f), tip.y(), 0.001);
        lesson.skipDemo();
        lesson.advance();
        lesson.practice();
        assertNull(canvas.attention(lesson, 33, 77, true));
        canvas.click(start.x(), start.y(), 0, lesson);
        assertEquals(new Pt(33, 77), canvas.attention(lesson, 33, 77, false));
        Pt rejected = canvas.input(B);
        assertEquals(rejected, canvas.attention(lesson, Math.round(rejected.x()) + 2, Math.round(rejected.y()), false));
        canvas.release(rejected.x(), rejected.y(), 0, lesson);
        canvas.scroll(95, 77, 3);
        assertNotEquals(rejected, canvas.input(B));
        assertEquals(canvas.input(B), canvas.attention(lesson, 11, 25, true));
        assertNull(canvas.attention(lesson, 11, 25, false));
        connect(FIVE, A);
        assertNull(canvas.attention(lesson, 11, 25, true));
    }

    @Test
    void previewUsesNativeGeometryForHitTargetsAndExpandedConstants() {
        var graph = canvas.preview(lesson);
        assertEquals(3, graph.nodes.size());
        var five = graph.nodes.get(0);
        var three = graph.nodes.get(1);
        var add = graph.nodes.get(2);
        assertEquals(NodeType.CONST, five.type);
        assertEquals(NodeType.CONST, three.type);
        assertEquals(NodeType.ADD, add.type);
        assertEquals(5f, five.params[0]);
        assertEquals(3f, three.params[0]);
        assertTrue(five.y + NodeRenderer.nh(five) + EditPanel.expandedEditHeight(five, null) + 4 < three.y);
        assertTrue(five.x + NodeRenderer.nw(five) < add.x);

        // 用两行输入的间距推回实际倍率，独立核对编辑器的锚点。
        // Infer the effective zoom from the two input rows, then check native anchors independently.
        for (int width : new int[]{170, 285, 640}) {
            canvas.layout(10, 20, width, 235);
            float zoom = (canvas.input(B).y() - canvas.input(A).y()) / NodeRenderer.PH;
            NodeRenderer.CoordMapper mapX = x -> x * zoom + Math.round(10 + width / 2f);
            NodeRenderer.CoordMapper mapY = y -> y * zoom + Math.round(20 + 235 / 2f);
            for (var source : new Source[]{FIVE, THREE}) {
                var node = source == FIVE ? five : three;
                var point = WireGeometry.fromAnchor(node, node.outputPinIndex(source.pinId()), zoom);
                assertEquals(ScreenTransform.anchorX(mapX, node, point, zoom), canvas.output(source).x(), 0.001);
                assertEquals(ScreenTransform.anchorY(mapY, node, point, zoom), canvas.output(source).y(), 0.001);
            }
            for (var pin : Pin.values()) {
                var point = WireGeometry.toAnchor(add, add.inputPinIndex(pin.pinId()), zoom);
                assertEquals(ScreenTransform.anchorX(mapX, add, point, zoom), canvas.input(pin).x(), 0.001);
                assertEquals(ScreenTransform.anchorY(mapY, add, point, zoom), canvas.input(pin).y(), 0.001);
            }
        }
    }

    @Test
    void previewMirrorsStableConnectionsThroughReplayAndPracticeWithoutRebuildingEveryFrame() {
        var graph = canvas.preview(lesson);
        var initial = graph.connections.getFirst();
        assertEquals(B.pinId(), initial.toPinId);
        assertEquals(THREE.pinId(), initial.fromPinId);
        assertEquals(3f, graph.findNode(initial.fromId).params[0]);
        int generation = graph.graphGeneration;
        assertSame(graph, canvas.preview(lesson));
        assertEquals(generation, graph.graphGeneration);
        lesson.advance();
        lesson.advance();
        lesson.skipDemo();
        assertEquals(2, canvas.preview(lesson).connections.size());
        assertSame(initial, graph.connections.getFirst());
        lesson.replay();
        assertEquals(1, canvas.preview(lesson).connections.size());
        lesson.skipDemo();
        lesson.advance();
        lesson.practice();
        assertTrue(deleteWire(THREE, B));
        connect(FIVE, B);
        connect(FIVE, A);
        assertEquals(2, canvas.preview(lesson).connections.size());
        for (var wire : graph.connections) {
            assertEquals(5f, graph.findNode(wire.fromId).params[0]);
            assertEquals(FIVE.pinId(), wire.fromPinId);
            assertEquals(wire.toPinId, graph.findNode(wire.toId).inputPinId(wire.toPin));
        }
    }

    @Test
    void cameraSurvivesDemoAndPracticeButGesturesCannotChangeTheDemo() {
        Pt start = canvas.output(FIVE);
        assertFalse(canvas.click(9, 50, 0, lesson));
        canvas.scroll(9, 50, 3);
        assertEquals(start, canvas.output(FIVE));
        canvas.click(start.x(), start.y(), 0, lesson);
        assertFalse(canvas.dragging());
        canvas.release(start.x(), start.y(), 0, lesson);
        assertFalse(deleteWire(THREE, B));
        canvas.scroll(start.x(), start.y(), 2);
        assertEquals(start.x(), canvas.output(FIVE).x(), 1);
        assertEquals(start.y(), canvas.output(FIVE).y(), 1);
        assertTrue(canvas.click(11, 21, 0, lesson));
        canvas.drag(16, 27, 0, 5, 6);
        canvas.release(16, 27, 0, lesson);
        Pt moved = canvas.output(FIVE);
        assertEquals(start.x() + 5, moved.x(), 1);
        assertEquals(start.y() + 6, moved.y(), 1);
        assertEquals(INTRO, lesson.phase());
        practice();
        canvas.layout(10, 20, 170, 115);
        assertEquals(moved, canvas.output(FIVE));
        connect(FIVE, B);
        assertEquals(THREE, lesson.source(B));
        assertTrue(lesson.lineKey().endsWith(".occupied_b"));
        connect(FIVE, A);
        assertEquals(PASSED, lesson.phase());
        assertEquals(8, lesson.displayedValue());
        assertFalse(deleteWire(FIVE, A));
    }

    @Test
    void fittedViewKeepsEveryPinInsideTheTemporaryCanvasAfterGuiScaleChanges() {
        practice();
        for (int scale : new int[]{1, 2, 3, 4, 1}) {
            var view = new TutorialUi.Layout(Math.ceilDiv(1280, scale), 960 / scale).canvas();
            canvas.layout(view.x(), view.y(), view.w(), view.h());
            for (var p : new Pt[]{canvas.output(FIVE), canvas.output(THREE), canvas.input(A), canvas.input(B)}) {
                assertTrue(view.has(p.x(), p.y()));
            }
            // 变更 GUI 缩放后，A 和 B 的实际点击位置仍能区分。
            // The snapped positions must still distinguish A from B after a GUI scale change.
            connect(FIVE, B);
            assertEquals(THREE, lesson.source(B));
            assertEquals(NONE, lesson.source(A));
        }
        connect(FIVE, A);
        assertEquals(PASSED, lesson.phase());
    }

    @Test
    void resizeAndPinchRespectTheSameLimitsAsWheelZoom() {
        canvas.layout(0, 21, 692, 495);
        canvas.scroll(346, 268, -100);
        var start = canvas.input(A);
        canvas.layout(0, 21, 184, 195);
        assertEquals(0.4f, (canvas.input(B).y() - canvas.input(A).y()) / NodeRenderer.PH, 0.001);
        var small = canvas.input(A);
        canvas.scroll(92, 118, -1);
        canvas.pinch(0.9, 92, 118);
        assertEquals(small, canvas.input(A));
        canvas.layout(0, 21, 692, 495);
        assertEquals(start, canvas.input(A));

        // 反向切换时也保留原来的相对倍率。 / Keep relative zoom across the upper limit too.
        canvas.layout(0, 21, 184, 195);
        canvas.pinch(2, 92, 118);
        Pt enlarged = canvas.input(A);
        assertNotEquals(small, enlarged);
        canvas.layout(0, 21, 692, 495);
        assertEquals(2, (canvas.input(B).y() - canvas.input(A).y()) / NodeRenderer.PH, 0.001);
        canvas.layout(0, 21, 184, 195);
        assertEquals(enlarged, canvas.input(A));
    }

    @Test
    void pinchUsesTheCanvasAnchorAndDoesNotFollowTheCursorOutToThePortrait() {
        Pt origin = canvas.output(FIVE);
        canvas.pinch(1.5, 183, 100);
        canvas.pinch(0, 95, 77);
        canvas.pinch(Double.NaN, 95, 77);
        assertEquals(origin, canvas.output(FIVE));
        canvas.pinch(1.5, origin.x(), origin.y());
        Pt anchored = canvas.output(FIVE);
        assertEquals(origin.x(), anchored.x(), 1);
        assertEquals(origin.y(), anchored.y(), 1);
        practice();
        canvas.click(anchored.x(), anchored.y(), 0, lesson);
        Pt a = canvas.input(A);
        canvas.pinch(0.75, a.x(), a.y());
        assertEquals(anchored, canvas.output(FIVE));
        canvas.release(a.x(), a.y(), 0, lesson);
        assertEquals(PASSED, lesson.phase());
    }

    @Test
    void deleteOnCurveAndReuseOutputAtSmallScale() {
        practice();
        canvas.scroll(95, 77, -100);
        assertFalse(canvas.deleteHovered(11, 21, lesson));
        assertTrue(deleteWire(THREE, B));
        assertEquals(NONE, lesson.source(B));
        connect(FIVE, B);
        assertEquals(NONE, lesson.source(A));
        assertEquals(FIVE, lesson.source(B));
        connect(FIVE, A);
        assertEquals(PASSED, lesson.phase());
        assertEquals(10, lesson.displayedValue());
    }

    @Test
    void invalidOrCancelledDropsCannotReplaceAnExistingWire() {
        practice();
        Pt from = canvas.output(FIVE), other = canvas.output(THREE);
        int before = lesson.history().size();
        for (Pt end : new Pt[]{from, new Pt(11, 21), new Pt(185, 80)}) {
            canvas.click(from.x(), from.y(), 0, lesson);
            assertFalse(deleteWire(THREE, B));
            canvas.release(end.x(), end.y(), 0, lesson);
            assertFalse(canvas.dragging());
        }
        canvas.click(from.x(), from.y(), 0, lesson);
        canvas.cancelDrag();
        canvas.release(canvas.input(A).x(), canvas.input(A).y(), 0, lesson);
        assertEquals(before, lesson.history().size());
        canvas.click(from.x(), from.y(), 0, lesson);
        canvas.release(other.x(), other.y(), 0, lesson);
        assertTrue(lesson.lineKey().endsWith(".invalid"));
        assertEquals(PRACTICE, lesson.phase());
        assertEquals(NONE, lesson.source(A));
        assertEquals(THREE, lesson.source(B));
    }
}
