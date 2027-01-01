package io.github.y15173334444.create_schematic_compute.client.editor;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** 操作者和旁观者使用独立时钟。 / The operator and viewer use independent clocks. */
class ArPanelIdleViewTest {
    private static final long MS = 1_000_000L;

    @Test void joiningDuringThePaletteContinuesThroughTheLoopWithoutStartingAnIdleSession() {
        var idle = new GraphIdleSession(0);
        long start = 120_000 * MS;
        var state = new CompoundTag();
        assertFalse(ArPanelIdleView.capture(idle, state, start + 800 * MS));
        assertTrue(state.isEmpty());
        assertEquals(0, idle.frame(start + 800 * MS, true));
        long now = start + (800 + 36_000 + 35_900) * MS;
        assertTrue(ArPanelIdleView.capture(idle, state, now));
        assertEquals(Set.of("idle"), state.getAllKeys());
        assertEquals(35_900, state.getInt("idle"));
        var before = ArPanelIdleView.frame(state, 50 * MS);
        var after = ArPanelIdleView.frame(state, 150 * MS);
        assertTrue(GraphIdleShowcase.Scene.at(before.seconds()).palette());
        assertFalse(GraphIdleShowcase.Scene.at(after.seconds()).palette());
        assertEquals(.05, GraphIdleShowcase.Scene.at(after.seconds()).time(), 1e-6);
        assertNull(after.fade());
        assertEquals(71.9, idle.frame(now, true), 1e-6);
    }

    @Test void aSingleWakeSamplePlaysBothHalvesEvenIfTheGraphArrivesLate() {
        var idle = new GraphIdleSession(0);
        assertTrue(idle.keyPressed(65, 0, true));
        assertTrue(idle.keyReleased(65, MS));
        long wake = 11_000 * MS;
        assertTrue(idle.mouseMoved(wake));
        var dip = new CompoundTag();
        assertTrue(ArPanelIdleView.capture(idle, dip, wake + 25 * MS));
        assertEquals(Set.of("idle", "wake"), dip.getAllKeys());
        for (int ms : new int[]{25, 125, 249, 250, 325, 549, 550, 850}) {
            var frame = ArPanelIdleView.frame(dip, (ms - 25) * MS);
            var original = idle.wakeFade(wake + ms * MS);
            if (ms < 250) assertEquals(11 + ms / 1000.0, frame.seconds(), 1e-6);
            else assertEquals(-1, frame.seconds());
            if (original == null) assertNull(frame.fade());
            else {
                assertEquals(original.overShowcase(), frame.fade().overShowcase());
                assertEquals(original.alpha(), frame.fade().alpha(), 1e-6);
            }
        }
    }

    @Test void aViewerJoiningDuringRevealGetsTheRemainingFadeOnly() {
        var idle = new GraphIdleSession(0);
        idle.frame(120_000 * MS, true);
        long wake = 121_000 * MS;
        assertTrue(idle.activity(wake));
        var reveal = new CompoundTag();
        assertFalse(ArPanelIdleView.capture(idle, reveal, wake + 350 * MS));
        assertEquals(Set.of("wake"), reveal.getAllKeys());
        var frame = ArPanelIdleView.frame(reveal, 50 * MS);
        assertEquals(-1, frame.seconds());
        assertEquals(.5, frame.fade().alpha(), 1e-6);
        assertNull(ArPanelIdleView.frame(reveal, 200 * MS).fade());
        var done = new CompoundTag();
        assertFalse(ArPanelIdleView.capture(idle, done, wake + 550 * MS));
        assertTrue(done.isEmpty());
    }

    @Test void malformedOrContradictoryPhasesCannotDriveTheRenderer() {
        var state = new CompoundTag();
        state.putString("idle", "0");
        assertNull(ArPanelIdleView.frame(state, 0));
        for (int elapsed : new int[]{-1, 36_000, Integer.MAX_VALUE}) {
            state.putInt("idle", elapsed);
            assertNull(ArPanelIdleView.frame(state, 0));
        }
        state.putInt("idle", 5500);
        for (int wake : new int[]{-1, 250, 550, Integer.MAX_VALUE}) {
            state.putInt("wake", wake);
            assertNull(ArPanelIdleView.frame(state, 0));
        }
        state.remove("idle");
        state.putInt("wake", 200);
        assertNull(ArPanelIdleView.frame(state, 0));
    }
}
