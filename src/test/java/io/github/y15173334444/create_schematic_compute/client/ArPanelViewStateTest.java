package io.github.y15173334444.create_schematic_compute.client;

import io.github.y15173334444.create_schematic_compute.network.ArPanelViewPacket;
import io.github.y15173334444.create_schematic_compute.network.ArPanelViewPacket.Kind;
import io.github.y15173334444.create_schematic_compute.network.ArPanelViewPacket.View;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

/** 旁观快照的发送、复用和失效边界。 / Publishing, reusing and invalidating spectator snapshots. */
class ArPanelViewStateTest {
    private static final long SECOND = 1_000_000_000L;

    private static ArPanelPresentation draft(String text) {
        var tag = new CompoundTag();
        tag.putString("input", text);
        return new ArPanelPresentation(Kind.GRAPH, tag);
    }

    @Test void movementReusesDetailsAndQuietPanelsOnlySendHeartbeats() {
        var out = new ArPanelViewState();
        var in = new ArPanelViewState();
        var first = out.publish(600, 400, 0, 0, draft("蓝图"), false, 0);
        assertTrue(first.details().length > 0);
        assertTrue(in.receive(first, 0));
        assertNull(out.publish(600, 400, 0, 0, draft("蓝图"), false, SECOND - 1));
        var beat = out.publish(600, 400, 0, 0, draft("蓝图"), false, SECOND);
        assertEquals(0, beat.details().length);
        assertTrue(in.receive(beat, SECOND));
        var moved = out.publish(600, 400, .75f, .125f, draft("蓝图"), false, SECOND + 1);
        assertEquals(0, moved.details().length);
        assertTrue(moved.sameContent(first));
        assertTrue(in.receive(moved, SECOND + 1));
        var pan = out.publish(600, 400, .75f, .125f, draft("蓝图"), true, SECOND + 2);
        assertTrue(pan.sameContent(first));
        assertTrue(in.receive(pan, SECOND + 2));
        var active = in.active(27, SECOND + 2);
        assertEquals(27, active.epoch());
        assertEquals(.75f, active.view().u());
        assertEquals("蓝图", active.state().getString("input"));
        assertNull(in.active(27, SECOND + 2 + ArPanelViewPacket.STALE_NS));
    }

    @Test void lateViewersGetProgressWhilePointerUpdatesKeepTheOriginalClock() {
        var out = new ArPanelViewState();
        var in = new ArPanelViewState();
        var first = new CompoundTag();
        first.putInt("idle", 23_125);
        var initial = out.publish(640, 480, 0, 0, new ArPanelPresentation(Kind.GRAPH, first), false, 0);
        assertTrue(initial.details().length < 32);
        assertTrue(in.receive(initial, 5 * SECOND));
        var next = first.copy();
        next.putInt("idle", 23_225);
        var progress = new ArPanelPresentation(Kind.GRAPH, next);
        assertNull(out.publish(640, 480, 0, 0, progress, false, SECOND / 10));
        var pointer = out.publish(640, 480, .5f, .2f, progress, false, SECOND / 10);
        assertEquals(0, pointer.details().length);
        assertTrue(in.receive(pointer, 5 * SECOND + SECOND / 10));
        assertEquals(5 * SECOND, in.active(1, 5 * SECOND + SECOND / 10).detailsAt());
        next.putInt("idle", 23_325);
        var refreshed = out.publish(640, 480, .5f, .2f, progress, false, SECOND / 5);
        var joining = new ArPanelViewState();
        assertTrue(joining.receive(refreshed, 9 * SECOND));
        assertEquals(23_325, joining.active(1, 9 * SECOND).state().getInt("idle"));
        assertEquals(9 * SECOND, joining.active(1, 9 * SECOND).detailsAt());
        assertNull(joining.active(1, 9 * SECOND + ArPanelViewPacket.STALE_NS));
        var dip = next.copy();
        dip.putInt("wake", 0);
        var wake = out.publish(640, 480, .5f, .2f, new ArPanelPresentation(Kind.GRAPH, dip), false, SECOND / 5 + 1);
        assertTrue(wake.revision() > refreshed.revision());
    }

    @Test void revealingTheGraphSendsEditsButDoesNotRepeatDraftsForEveryFadeFrame() {
        var sender = new ArPanelViewState();
        var state = new CompoundTag();
        state.putInt("wake", 250);
        state.put("graph", draft("hello").state());
        var reveal = new ArPanelPresentation(Kind.GRAPH, state);
        var first = sender.publish(640, 480, -1, -1, reveal, false, 0);
        var later = new ArPanelPresentation(Kind.GRAPH, state.copy());
        later.state().putInt("wake", 350);
        assertNull(sender.publish(640, 480, -1, -1, later, false, SECOND / 10));
        later.state().put("graph", draft("edit").state());
        var changed = sender.publish(640, 480, -1, -1, later, false, SECOND / 10 + 1);
        assertTrue(changed.revision() > first.revision());
        var normal = new ArPanelPresentation(Kind.GRAPH, later.state().copy());
        normal.state().remove("wake");
        assertTrue(sender.publish(640, 480, -1, -1, normal, false, SECOND).revision() > changed.revision());
    }

    @Test void draftsResizesAndResubscriptionsRequireNewFullDetails() {
        var out = new ArPanelViewState();
        var in = new ArPanelViewState();
        var first = out.publish(640, 480, 0, 0, draft("ABC"), false, 1);
        var edit = out.publish(640, 480, 0, 0, draft("ABC1"), false, 2);
        var resized = out.publish(320, 240, Float.NaN, .4f, draft("ABC1"), false, 3);
        var media = out.publish(320, 240, -1, -1, new ArPanelPresentation(Kind.PIXEL, draft("ABC1").state()), false, 4);
        assertTrue(first.revision() < edit.revision() && edit.revision() < resized.revision()
            && resized.revision() < media.revision());
        assertEquals(-1, resized.u());
        assertEquals(-1, resized.v());
        assertTrue(in.receive(resized, 3));
        assertFalse(in.receive(edit, 4));
        assertTrue(in.receive(media, 5));
        in.clear();
        assertNull(in.active(5, 6));
        assertFalse(in.receive(new View(320, 240, 0, 0, Kind.PIXEL, media.revision(), new byte[0]), 6));
        out.clear();
        var again = out.publish(320, 240, -1, -1, new ArPanelPresentation(Kind.PIXEL, draft("ABC1").state()), false, 7);
        assertTrue(again.revision() > media.revision());
        assertTrue(in.receive(again, 7));
    }

    @Test void rejectWrongShapeConflictingContentAndMissingBase() {
        var in = new ArPanelViewState();
        assertFalse(in.receive(new View(400, 200, 0, 0, Kind.GRAPH, 3, new byte[0]), 10));
        assertTrue(in.receive(new View(400, 200, 0, 0, Kind.GRAPH, 3, draft("ok").encode()), 11));
        assertFalse(in.receive(new View(400, 201, 0, 0, Kind.GRAPH, 3, new byte[0]), 12));
        assertFalse(in.receive(new View(400, 200, 0, 0, Kind.DISPLAY, 3, new byte[0]), 13));
        assertFalse(in.receive(new View(400, 200, 0, 0, Kind.GRAPH, 3, draft("changed").encode()), 14));
        assertFalse(in.receive(new View(400, 200, 0, 0, Kind.GRAPH, 4, new byte[] {10}), 15));
        assertEquals("ok", in.active(1, 16).state().getString("input"));
        assertNull(in.active(1, 11 + ArPanelViewPacket.STALE_NS));
    }

    @Test void boundedNbtRejectsTruncationTrailingBytesOversizeAndDeepNesting() {
        var body = draft("input").encode();
        assertNull(ArPanelPresentation.decode(Arrays.copyOf(body, body.length - 1)));
        assertNull(ArPanelPresentation.decode(Arrays.copyOf(body, body.length + 1)));
        assertNull(ArPanelPresentation.decode(new byte[ArPanelViewPacket.MAX_BYTES + 1]));
        var root = new CompoundTag();
        root.putByteArray("oversize", new byte[ArPanelViewPacket.MAX_BYTES]);
        assertNull(new ArPanelPresentation(Kind.NBS, root).encode());
        root.remove("oversize");
        var leaf = root;
        for (int i = 0; i < 24; i++) {
            var child = new CompoundTag();
            leaf.put("nested", child);
            leaf = child;
        }
        assertNull(ArPanelPresentation.decode(new ArPanelPresentation(Kind.DISPLAY, root).encode()));
    }

    @Test void fitTransformsTheCursorAndClipInTheSameCoordinates() {
        var narrow = ArPanelSpectatorView.Fit.of(400, 400, 800, 400);
        assertEquals(100, narrow.y(0));
        assertEquals(300, narrow.y(400));
        assertEquals(200, narrow.x(400));
        var wide = ArPanelSpectatorView.Fit.of(1000, 300, 600, 400);
        assertEquals(275, wide.x(0));
        assertEquals(725, wide.x(600));
        assertEquals(150, wide.y(200));
    }
}
