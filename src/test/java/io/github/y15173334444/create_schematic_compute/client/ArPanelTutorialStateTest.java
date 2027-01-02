package io.github.y15173334444.create_schematic_compute.client;

import io.github.y15173334444.create_schematic_compute.network.ArPanelViewPacket;
import io.github.y15173334444.create_schematic_compute.network.ArPanelViewPacket.Kind;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** 教程详情在旁观通道上的编码、去重与状态清理。 / Encoding, change dedup and state cleanup of tutorial details on the watch channel. */
class ArPanelTutorialStateTest {

    private static CompoundTag lessonTag(String course, String phase) {
        var tag = new CompoundTag();
        tag.putString("course", course);
        tag.putString("phase", phase);
        return tag;
    }

    @Test
    void tutorialDetailsRoundTripThroughThePresentationCodec() {
        var state = new CompoundTag();
        state.put("tutorial", lessonTag("add", "PRACTICE"));
        var presentation = new ArPanelPresentation(Kind.GRAPH, state);
        byte[] bytes = presentation.encode();
        assertNotNull(bytes);
        var decoded = ArPanelPresentation.decode(bytes);
        assertEquals(state, decoded);
        assertTrue(decoded.contains("tutorial"));
    }

    @Test
    void detailsOnlyRideStateChangesWhileCursorHeartbeatsReuseThem() {
        var state = new ArPanelViewState();
        var first = new CompoundTag();
        first.put("tutorial", lessonTag("add", "DEMO"));
        long t = 0;
        var view = state.publish(640, 360, -1, -1, new ArPanelPresentation(Kind.GRAPH, first), false, t);
        assertNotNull(view);
        assertTrue(view.details().length > 0, "首版必须带详情 / the first revision must carry details");
        int revision = view.revision();

        // 状态不变：一秒内的心跳被吞，之后只发复用序号（最小数据面）。
        // Unchanged state: heartbeats within a second are dropped; later ones carry a revision only.
        assertNull(state.publish(640, 360, -1, -1, new ArPanelPresentation(Kind.GRAPH, first.copy()), false, t + 500_000_000L));
        var heartbeat = state.publish(640, 360, -1, -1, new ArPanelPresentation(Kind.GRAPH, first.copy()), false, t + 1_500_000_000L);
        assertNotNull(heartbeat);
        assertEquals(0, heartbeat.details().length);
        assertEquals(revision, heartbeat.revision());

        // 教程状态变化（步骤切换）才升版带详情。 / Only a tutorial change (step switch) bumps the revision.
        var next = new CompoundTag();
        next.put("tutorial", lessonTag("add", "PRACTICE"));
        var changed = state.publish(640, 360, -1, -1, new ArPanelPresentation(Kind.GRAPH, next), false, t + 1_600_000_000L);
        assertNotNull(changed);
        assertTrue(changed.details().length > 0);
        assertEquals(revision + 1, changed.revision());

        // 中途加入者凭详情即可看到当前进度。 / A late joiner sees the current progress from details alone.
        var late = new ArPanelViewState();
        assertTrue(late.receive(changed, t + 2_000_000_000L));
        var active = late.active(7L, t + 2_000_000_000L);
        assertNotNull(active);
        assertEquals("PRACTICE", active.state().getCompound("tutorial").getString("phase"));
    }

    @Test
    void reuseRulesTreatTutorialTransitionsAsFreshFrames() {
        var withTutorial = new CompoundTag();
        withTutorial.put("tutorial", lessonTag("add", "DEMO"));
        var plainGraph = new CompoundTag();
        plainGraph.put("graph", new CompoundTag());
        // 进出教程是整帧切换，绝不复用旧详情。 / Entering or leaving a tutorial is a frame switch — never reuse.
        assertFalse(new ArPanelPresentation(Kind.GRAPH, withTutorial).reuses(plainGraph, 0));
        assertFalse(new ArPanelPresentation(Kind.GRAPH, plainGraph).reuses(withTutorial, 0));
        assertTrue(new ArPanelPresentation(Kind.GRAPH, withTutorial.copy()).reuses(withTutorial, 0));
        var moved = lessonTag("add", "PRACTICE");
        var changed = new CompoundTag();
        changed.put("tutorial", moved);
        assertFalse(new ArPanelPresentation(Kind.GRAPH, changed).reuses(withTutorial, 0));
    }

    @Test
    void staleOrMissingDetailsNeverSpawnAReplica() {
        // 空详情（复用心跳）对全新接收者无效，触发补订而不是凭空长出副本。
        // An empty-details reuse is meaningless to a fresh receiver — it triggers a resubscribe, never a phantom replica.
        var late = new ArPanelViewState();
        var empty = new ArPanelViewPacket.View(640, 360, -1, -1, Kind.GRAPH, 3, new byte[0]);
        assertFalse(late.receive(empty, 0));
        assertFalse(late.fresh(0));
        assertNull(late.active(1L, 0));
    }
}
