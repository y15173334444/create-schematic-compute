package io.github.y15173334444.create_schematic_compute.client;

import io.github.y15173334444.create_schematic_compute.client.ArPanelViewState.Active;
import io.github.y15173334444.create_schematic_compute.network.ArPanelCamera;
import io.github.y15173334444.create_schematic_compute.network.ArPanelViewPacket;
import io.github.y15173334444.create_schematic_compute.network.ArPanelViewPacket.Kind;
import io.github.y15173334444.create_schematic_compute.network.ArPanelViewPacket.View;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import static java.lang.Float.floatToIntBits;
import static org.junit.jupiter.api.Assertions.*;

/** 由测试控制收包和绘制时间，独立于游戏 tick。 / Packet and draw times are independent of game ticks. */
class ArPanelMotionTest {
    private static final long FRAME = 1_000_000_000L / 24;
    private static final long HALF = FRAME / 2;
    private static final ArPanelCamera CAMERA = ArPanelCamera.DEFAULT;
    private final ArPanelMotion motion = new ArPanelMotion();

    private static Active active(Kind kind, float u, CompoundTag state) {
        return new Active(1, new View(640, 360, u, u < 0 ? -1 : 1 - u, kind, 2, new byte[0]), state, 0);
    }

    private static Active graph(CompoundTag graph) {
        var root = new CompoundTag();
        root.put("graph", graph);
        return active(Kind.GRAPH, .25f, root);
    }

    @Test void cursorSmoothsWithinSettingsButSnapsOnEntryPageSwitchAndReturn() {
        var state = new CompoundTag();
        var page = new CompoundTag();
        page.putInt("tab", 0);
        state.put("settings", page);
        var next = state.copy();
        next.getCompound("settings").putInt("tab", 2);
        var graph = graph(new CompoundTag());
        motion.accept(graph, CAMERA, 0);
        motion.accept(active(Kind.GRAPH, 0, state), CAMERA, FRAME);
        assertEquals(0f, motion.sample(FRAME).active().view().u());
        motion.accept(active(Kind.GRAPH, 1, state.copy()), CAMERA, 2 * FRAME);
        assertEquals(.5f, motion.sample(2 * FRAME + HALF).active().view().u(), .0001f);
        motion.accept(active(Kind.GRAPH, 0, next), CAMERA, 3 * FRAME);
        assertEquals(0f, motion.sample(3 * FRAME).active().view().u());
        motion.accept(graph, CAMERA, 4 * FRAME);
        assertSame(graph, motion.sample(4 * FRAME).active());
    }

    @Test void idleKeepsTheCursorAndClockButNeverInterpolatesAcrossTheGraphBoundary() {
        var state = new CompoundTag();
        state.putInt("idle", 1500);
        var editor = graph(new CompoundTag());
        motion.accept(editor, CAMERA, 0);
        var start = new Active(1, active(Kind.GRAPH, 0, state).view(), state, FRAME);
        motion.accept(start, CAMERA, FRAME);
        assertSame(start, motion.sample(FRAME).active());
        var move = new Active(1, active(Kind.GRAPH, 1, state).view(), state, FRAME);
        motion.accept(move, CAMERA, FRAME * 2);
        var middle = motion.sample(FRAME * 2 + HALF).active();
        assertEquals(.5f, middle.view().u(), .0001f);
        assertEquals(FRAME, middle.detailsAt());
        motion.accept(editor, CAMERA, 3 * FRAME);
        assertSame(editor, motion.sample(3 * FRAME).active());
        motion.clear();
        assertNull(motion.sample(4 * FRAME));
    }

    @Test void a120FpsSpectatorSeesFourIntermediateFramesBetweenNetworkUpdates() {
        var state = new CompoundTag();
        motion.accept(active(Kind.GRAPH, 0, state), CAMERA, 0);
        motion.accept(active(Kind.GRAPH, 1, state), new ArPanelCamera(-1, 100, 0, 1), FRAME);
        for (int i = 1; i <= 5; i++) {
            var sample = motion.sample(FRAME + i * 1_000_000_000L / 120);
            assertEquals(i / 5f, sample.active().view().u(), .0001f);
            assertEquals(i * 20f, sample.camera().camX(), .001f);
        }
    }

    @Test void retargetsAtPacketTimeWithoutAnIntermediateRenderOrExtraNbt() {
        var state = new CompoundTag();
        var first = active(Kind.GRAPH, 0, state);
        assertNull(motion.sample(0));
        motion.accept(first, CAMERA, 0);
        assertSame(first, motion.sample(0).active());
        motion.accept(active(Kind.GRAPH, 1, state), new ArPanelCamera(-1, 20, 40, 1), FRAME);
        var last = active(Kind.GRAPH, .75f, state);
        motion.accept(last, new ArPanelCamera(-1, 30, 50, 1), FRAME + HALF);
        var atArrival = motion.sample(FRAME + HALF);
        assertEquals(.5f, atArrival.active().view().u());
        assertEquals(new ArPanelCamera(-1, 10, 20, 1), atArrival.camera());
        var halfway = motion.sample(2 * FRAME);
        assertEquals(.625f, halfway.active().view().u());
        assertEquals(.375f, halfway.active().view().v());
        assertSame(last.view().details(), halfway.active().view().details());
        assertSame(state, halfway.active().state());
        assertEquals(new ArPanelCamera(-1, 20, 35, 1), halfway.camera());
        assertSame(last, motion.sample(2 * FRAME + HALF).active());
    }

    @Test void burstsDoNotQueueOldTargetsOrDependOnRenderCount() {
        var still = active(Kind.GRAPH, .5f, new CompoundTag());
        long interval = FRAME / 4;
        for (int i = 0; i <= 100; ++i) {
            long now = interval * i;
            motion.accept(still, new ArPanelCamera(-1, i, 0, 1), now);
            float x = motion.sample(now).camera().camX();
            assertTrue(x <= i && i - x <= 4.001f);
            assertEquals(x, motion.sample(now).camera().camX());
        }
        assertEquals(100, motion.sample(100 * interval + FRAME).camera().camX());
    }

    @Test void zoomKeepsThePointUnderThePointerAnchored() {
        var active = active(Kind.GRAPH, .75f, new CompoundTag());
        motion.accept(active, CAMERA, 0);
        motion.accept(active, new ArPanelCamera(-1, -80, 45, 2), FRAME);
        var camera = motion.sample(FRAME + HALF).camera();
        assertEquals(1.5f, camera.zoom());
        assertEquals(160f, (160 + camera.camX()) * camera.zoom(), .001f);
        assertEquals(-90f, (-90 + camera.camY()) * camera.zoom(), .001f);
    }

    @Test void pointerVisibilityMediaAndRevisionsChangeImmediately() {
        for (Kind kind : new Kind[] {Kind.PIXEL, Kind.NBS}) {
            var hidden = active(kind, -1, new CompoundTag());
            var shown = active(kind, 0, new CompoundTag());
            motion.accept(shown, CAMERA, 0);
            motion.accept(hidden, CAMERA, FRAME);
            assertSame(hidden, motion.sample(FRAME).active());
            motion.accept(shown, CAMERA, FRAME + HALF);
            assertSame(shown, motion.sample(FRAME + HALF).active());
            var draft = new CompoundTag();
            draft.putByteArray("draft", new byte[]{1, 2, 3});
            var next = new View(640, 360, 1, 1, kind, 3, new byte[]{4});
            motion.accept(new Active(1, next, draft, 2 * FRAME), CAMERA, 2 * FRAME);
            var mid = motion.sample(2 * FRAME + HALF).active();
            assertSame(draft, mid.state());
            assertEquals(.5f, mid.view().u());
            assertEquals(3, mid.view().revision());
            assertSame(next.details(), mid.view().details());
            motion.clear();
        }
    }

    @Test void newEpochOwnerKindCanvasAndTimeoutDoNotBridgeOldSamples() {
        var state = new CompoundTag();
        var first = active(Kind.GRAPH, 0, state);
        var next = active(Kind.GRAPH, 1, state);
        var resized = new View(800, 360, 1, 0, Kind.GRAPH, 3, new byte[0]);
        for (var changed : new Active[]{new Active(2, next.view(), state, 0), new Active(1, resized, state, 0),
                active(Kind.DISPLAY, 1, state)}) {
            motion.clear();
            motion.accept(first, CAMERA, 0);
            motion.accept(changed, CAMERA, FRAME);
            assertSame(changed, motion.sample(FRAME).active());
        }
        motion.clear();
        assertNull(motion.sample(0));
        motion.accept(first, CAMERA, 0);
        var sub = new ArPanelCamera(17, 15, 30, 2);
        motion.accept(next, sub, FRAME);
        assertSame(sub, motion.sample(FRAME).camera());
        assertSame(next, motion.sample(FRAME).active());
        long stale = FRAME + ArPanelViewPacket.STALE_NS;
        motion.accept(first, sub, stale);
        assertSame(first, motion.sample(stale).active());
        assertNull(motion.sample(stale + ArPanelViewPacket.STALE_NS));
    }

    @Test void nodeMovesFollowIdsAndKeepLatestSelectionOrderAndSortWithoutMutatingInputs() {
        var a = new CompoundTag();
        a.putIntArray("moves", new int[]{4, floatToIntBits(10), 0, 7, 5, 0, floatToIntBits(-10), 8});
        var b = new CompoundTag();
        b.putIntArray("moves", new int[]{5, 0, floatToIntBits(30), 1, 9, floatToIntBits(40), 0, 2,
            4, floatToIntBits(50), 0, 3});
        b.putIntArray("selection", new int[]{9, 4});
        b.put("draft", new CompoundTag());
        b.getCompound("draft").putString("text", "新内容");
        b.putInt("colors", 9);
        var old = graph(a);
        var latest = graph(b);
        var oldCopy = old.state().copy();
        var latestCopy = latest.state().copy();
        motion.accept(old, CAMERA, 0);
        motion.accept(latest, CAMERA, FRAME);
        var mid = motion.sample(FRAME + HALF).active().state().getCompound("graph");
        assertArrayEquals(new int[]{5, 0, floatToIntBits(10), 1, 9, floatToIntBits(40), 0, 2,
            4, floatToIntBits(30), 0, 3}, mid.getIntArray("moves"));
        assertSame(b.get("selection"), mid.get("selection"));
        assertSame(b.get("draft"), mid.get("draft"));
        assertEquals(9, mid.getInt("colors"));
        assertEquals(oldCopy, old.state());
        assertEquals(latestCopy, latest.state());
        motion.accept(graph(new CompoundTag()), CAMERA, FRAME + HALF);
        assertFalse(motion.sample(FRAME + HALF).active().state().getCompound("graph").contains("moves"));
    }

    @Test void wireBoxAndResizeRequireMatchingGestureOrigins() {
        var a = new CompoundTag();
        a.putInt("wire", 1);
        a.putInt("pin", 2);
        a.putInt("resize", 7);
        a.putFloat("left", 10);
        a.putFloat("top", 12);
        String[] keys = {"endX", "endY", "right", "bottomY", "width", "height"};
        for (String key : keys) a.putFloat(key, 100);
        var b = a.copy();
        for (String key : keys) b.putFloat(key, 200);
        motion.accept(graph(a), CAMERA, 0);
        motion.accept(graph(b), CAMERA, FRAME);
        var mid = motion.sample(FRAME + HALF).active().state().getCompound("graph");
        for (String key : keys) assertEquals(150, mid.getFloat(key), key);
        var other = a.copy();
        other.putInt("pin", 0);
        other.putInt("resize", 8);
        other.putFloat("left", 11);
        var changed = graph(other);
        motion.accept(changed, CAMERA, FRAME + HALF);
        assertSame(changed, motion.sample(FRAME + HALF).active());
    }

    @Test void benchmarkCameraDoesNotInterpolateAcrossChaptersOrDelayStatistics() {
        var a = new CompoundTag();
        a.putInt("chapter", 1);
        a.putFloat("x", 0);
        a.putFloat("y", 0);
        a.putFloat("zoom", 1);
        var b = a.copy();
        b.putFloat("x", 30);
        b.putFloat("y", 15);
        b.putFloat("zoom", 2);
        b.putDouble("fps", 87);
        motion.accept(active(Kind.BENCHMARK, 0, a), CAMERA, 0);
        motion.accept(active(Kind.BENCHMARK, 0, b), CAMERA, FRAME);
        var mid = motion.sample(FRAME + HALF).active().state();
        assertEquals(1.5f, mid.getFloat("zoom"));
        assertEquals(20f, mid.getFloat("x"), .001f);
        assertEquals(10f, mid.getFloat("y"), .001f);
        assertEquals(87, mid.getDouble("fps"));
        var c = a.copy();
        c.putInt("chapter", 2);
        motion.accept(active(Kind.BENCHMARK, 0, c), CAMERA, 2 * FRAME);
        assertSame(c, motion.sample(2 * FRAME).active().state());
    }

    @Test void onlyTheSameDraggedMonitorLayerMovesSmoothly() {
        var state = new CompoundTag();
        var layer = new CompoundTag();
        state.put("display", layer);
        layer.putInt("selected", 8);
        layer.putInt("drag", 8);
        layer.putFloat("x", 0);
        layer.putFloat("y", 1);
        var next = state.copy();
        var moved = next.getCompound("display");
        moved.putFloat("x", 1);
        moved.putFloat("y", .5f);
        moved.putInt("drop", 3);
        motion.accept(active(Kind.DISPLAY, .5f, state), CAMERA, 0);
        motion.accept(active(Kind.DISPLAY, .5f, next), CAMERA, FRAME);
        var mid = motion.sample(FRAME + HALF).active().state().getCompound("display");
        assertEquals(.5f, mid.getFloat("x"));
        assertEquals(.75f, mid.getFloat("y"));
        assertEquals(3, mid.getInt("drop"));
        var sibling = state.copy();
        sibling.getCompound("display").putInt("owner", 12);
        motion.accept(active(Kind.DISPLAY, .5f, sibling), CAMERA, 2 * FRAME);
        assertSame(sibling, motion.sample(2 * FRAME).active().state());
        var released = state.copy();
        released.getCompound("display").putInt("drag", -1);
        motion.accept(active(Kind.DISPLAY, .5f, released), CAMERA, 3 * FRAME);
        assertSame(released, motion.sample(3 * FRAME).active().state());
    }
}
