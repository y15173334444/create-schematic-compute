package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import org.junit.jupiter.api.Test;

import java.util.List;

import static io.github.y15173334444.create_schematic_compute.client.editor.AddFixture.ADD;
import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialMotion.*;
import static org.junit.jupiter.api.Assertions.*;

/** 入口计时、转场和栏位边界。 / Hold timing, animation cues and layout boundaries. */
class TutorialFlowTest {
    private static final long DELAY = TutorialHold.DURATION_NS;

    @Test void holdIsBoundToOneTargetUntilRelease() {
        var h = new TutorialHold();
        var card = new TutorialHold.Target(true, 0, ADD);
        h.hover(card);
        assertTrue(h.press(0));
        assertEquals(0.5, h.progress(DELAY / 2), 0.0001);
        h.hover(new TutorialHold.Target(false, 0, ADD));
        h.hover(card);
        h.press(DELAY);
        assertFalse(h.consume(DELAY * 3));
        assertTrue(h.release());
        assertFalse(h.release());
        assertTrue(h.press(DELAY * 4));
        assertTrue(h.release());
        assertFalse(h.consume(DELAY * 6));
        h.hover(null);
        assertFalse(h.press(DELAY * 7));
    }

    @Test void switchingBetweenAddonTilesCancelsTheHoldEvenWithTheSameLibraryId() {
        var h = new TutorialHold();
        var first = new TutorialHold.Target(true, 0, explanation("demo:first"));
        var second = new TutorialHold.Target(true, 0, explanation("demo:second"));
        h.hover(first);
        assertTrue(h.press(0));
        h.hover(second);
        assertEquals(0, h.progress(DELAY));
        assertFalse(h.consume(DELAY));
        assertTrue(h.release());
        assertTrue(h.press(DELAY));
        assertTrue(h.consume(2 * DELAY));
    }

    private static NodeTutorial explanation(String typeId) {
        var line = new NodeTutorial.Line("demo.intro", "demo.caption");
        return new NodeTutorial("subject", List.of(new NodeTutorial.Node("subject", typeId, 0)),
            List.of(), List.of(line), List.of(), new NodeTutorial.Line("demo.end", "demo.caption"),
            null, List.of());
    }

    @Test void keyRepeatDoesNotRestartOrReopenTheLesson() {
        var h = new TutorialHold();
        h.hover(new TutorialHold.Target(false, 7, ADD));
        h.press(1);
        h.hover(new TutorialHold.Target(false, 7, ADD));
        h.press(DELAY - 1);
        assertFalse(h.consume(DELAY));
        assertTrue(h.consume(DELAY + 1));
        assertFalse(h.consume(DELAY * 2));
        assertTrue(h.release());
        h.press(DELAY * 3);
        h.hover(new TutorialHold.Target(false, 8, ADD));
        assertFalse(h.consume(DELAY * 5));
    }

    @Test void authoredTransitionsFinishInBothDirectionsAndKeepFractionalTime() {
        for (var first : new TutorialMotion[]{EXPLAIN, CURIOUS}) {
            var second = first == EXPLAIN ? CURIOUS : EXPLAIN;
            var portrait = new TutorialPortrait();
            var previous = LISTEN;
            int cue = 0;
            for (var next : new TutorialMotion[]{first, second, LISTEN}) {
                portrait.tick(next, ++cue, false, false, 10);
                assertEquals(previous.transitionTo(next), portrait.clip());
                int duration = TutorialPortrait.durationMs(portrait.clip());
                portrait.tick(next, cue, false, false, duration + 41);
                assertEquals(next.clip, portrait.clip());
                assertEquals(0.041, portrait.seconds(), 0.0001);
                previous = next;
            }
        }
    }

    @Test void rapidCuesInterruptTheActiveTransitionWithoutAQueue() {
        var p = new TutorialPortrait();
        p.tick(EXPLAIN, 1, false, false, 0);
        p.tick(EXPLAIN, 1, false, false, 400);
        assertEquals("transition.listen_to_explain", p.clip());
        p.tick(CURIOUS, 2, false, false, 12);
        assertEquals(CURIOUS.clip, p.clip());
        assertEquals(0, p.seconds());
        p.tick(LISTEN, 3, false, true, 16);
        assertEquals(FOLLOW.clip, p.clip());
        p.tick(LISTEN, 3, true, false, 16);
        assertEquals(LISTEN.clip, p.clip());
        p.tick(LISTEN, 3, true, false, 1200);
        assertEquals(LISTEN.clip, p.clip());
    }

    @Test void listeningStartsAfterSpeechAndAQuietBeatRatherThanAtTheStartOfTheLine() {
        var p = new TutorialPortrait();
        p.tick(EXPLAIN, 1, false, false, 0);
        p.tick(EXPLAIN, 1, false, false, 8000);
        p.tick(EXPLAIN, 1, true, false, 499);
        assertEquals(EXPLAIN.clip, p.clip());
        p.tick(EXPLAIN, 1, true, false, 1);
        assertEquals("transition.explain_to_listen", p.clip());
        p.tick(EXPLAIN, 1, true, false, 4999);
        assertEquals(LISTEN.clip, p.clip());
        p.tick(EXPLAIN, 1, true, false, 1);
        assertEquals(IDLE.clip, p.clip());
        p.tick(EXPLAIN, 1, true, false, 20000);
        assertEquals(20, p.seconds());
        p.tick(EXPLAIN, 2, false, false, 8);
        assertEquals("transition.listen_to_explain", p.clip());
    }

    @Test void draggingAndFreshListeningLinesBothWakeIdle() {
        var p = new TutorialPortrait();
        p.tick(LISTEN, 1, false, false, 0);
        p.tick(LISTEN, 1, true, false, 6000);
        assertEquals(IDLE.clip, p.clip());
        p.tick(LISTEN, 2, false, false, 20);
        assertEquals(LISTEN.clip, p.clip());
        p.tick(LISTEN, 2, true, false, 6500);
        assertEquals(IDLE.clip, p.clip());
        p.tick(LISTEN, 2, true, true, 16);
        assertEquals(FOLLOW.clip, p.clip());
        p.tick(LISTEN, 2, true, true, 18000);
        assertEquals(FOLLOW.clip, p.clip());
        p.tick(LISTEN, 2, true, false, 16);
        assertEquals(LISTEN.clip, p.clip());
    }

    @Test void retriesAreRateLimitedButACorrectAnswerAlwaysRespondsOnce() {
        var p = new TutorialPortrait();
        p.tick(RETRY, 1, false, false, 0);
        p.tick(RETRY, 2, false, false, 410);
        assertEquals(RETRY.clip, p.clip());
        assertEquals(0.410, p.seconds(), 1e-6);
        p.tick(RETRY, 2, false, true, 12);
        p.tick(RETRY, 3, false, false, 300);
        assertEquals(LISTEN.clip, p.clip());
        p.tick(RETRY, 4, true, false, 1000);
        assertEquals(LISTEN.clip, p.clip());
        p.tick(RETRY, 5, true, false, 1600);
        assertEquals(RETRY.clip, p.clip());
        p.tick(CORRECT, 6, false, false, 80);
        assertEquals(CORRECT.clip, p.clip());
        p.tick(CORRECT, 6, true, false, 1249);
        assertEquals(CORRECT.clip, p.clip());
        p.tick(CORRECT, 6, true, false, 1);
        assertEquals(LISTEN.clip, p.clip());
        p.tick(CORRECT, 6, true, false, 2000);
        assertEquals(LISTEN.clip, p.clip());
    }

    @Test void clockAccumulatesSubmillisecondFramesAndPausesAcrossHistory() {
        for (int fps : new int[]{24, 60, 144, 240}) {
            var overlay = new TutorialOverlay(null, false, ADD);
            overlay.layout(640, 360);
            long total = 0;
            for (int i = 0; i <= fps; i++) total += overlay.frameDelta(i * 1_000_000_000L / fps);
            assertEquals(1000, total);
            var log = new TutorialUi.Layout(640, 360).log();
            overlay.click(log.x(), log.y(), 0);
            assertEquals(0, overlay.frameDelta(2_000_000_000L));
            overlay.click(log.x(), log.y(), 0);
            assertEquals(0, overlay.frameDelta(5_000_000_000L));
            assertEquals(200, overlay.frameDelta(6_000_000_000L));
        }
    }

    @Test void controlsNeverCoverTheCanvasOrEachOther() {
        for (int w : new int[]{320, 427, 640, 960, 1920}) {
            for (int h : new int[]{240, 300, 480, 1080}) {
                var l = new TutorialUi.Layout(w, h);
                assertTrue(l.left() >= 170);
                assertEquals(l.canvas().right() + 1, l.portrait().x());
                assertEquals(l.canvas().bottom(), l.caption().y());
                assertEquals(l.caption().bottom(), h);
                assertTrue(l.caption().right() < l.first().x());
                assertTrue(l.caption().h() >= 22);
                assertTrue(l.log().x() > l.left() + 40);
                assertTrue(l.log().right() < l.close().x());
                assertEquals(l.speech().y(), l.portrait().bottom());
                assertTrue(l.speech().w() / l.speechScale() >= 135);
                assertTrue(l.speech().h() / l.speechScale() >= 93);
                assertTrue(l.speech().bottom() <= l.last().y());
                assertTrue(l.first().right() < l.last().x());
                assertTrue(l.last().bottom() < h);
            }
        }
    }

    @Test void dialogueScalesOnlyWithRoomForTheTextAndThePortrait() {
        assertEquals(1, new TutorialUi.Layout(320, 240).speechScale());
        assertEquals(1, new TutorialUi.Layout(960, 320).speechScale());
        var large = new TutorialUi.Layout(1280, 960);
        assertEquals(2, large.speechScale());
        assertTrue(large.portrait().w() >= large.portrait().h() * 0.9);
    }
}
