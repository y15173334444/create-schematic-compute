package io.github.y15173334444.create_schematic_compute.client.editor;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** 入口计时、转场和栏位边界。 / Hold timing, animation cues and layout boundaries. */
class TutorialFlowTest {
    private static final long DELAY = TutorialHold.DURATION_NS;

    @Test void holdIsBoundToOneTargetUntilRelease() {
        var h = new TutorialHold();
        var card = new TutorialHold.Target(true, 0);
        h.hover(card);
        assertTrue(h.press(0));
        assertEquals(0.5, h.progress(DELAY / 2), 0.0001);
        h.hover(new TutorialHold.Target(false, 0));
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

    @Test void keyRepeatDoesNotRestartOrReopenTheLesson() {
        var h = new TutorialHold();
        h.hover(new TutorialHold.Target(false, 7));
        h.press(1);
        h.hover(new TutorialHold.Target(false, 7));
        h.press(DELAY - 1);
        assertFalse(h.consume(DELAY));
        assertTrue(h.consume(DELAY + 1));
        assertFalse(h.consume(DELAY * 2));
        assertTrue(h.release());
        h.press(DELAY * 3);
        h.hover(new TutorialHold.Target(false, 8));
        assertFalse(h.consume(DELAY * 5));
    }

    @Test void authoredTransitionsFinishInBothDirectionsAndIdleCanWake() {
        for (String first : new String[]{"explain", "curious"}) {
            String second = first.equals("explain") ? "curious" : "explain";
            var portrait = new TutorialPortrait();
            String previous = "listen";
            for (String next : new String[]{first, second, "listen"}) {
                portrait.tick(next, 1);
                assertEquals("transition." + previous + "_to_" + next, portrait.clip());
                portrait.tick(next, 1000);
                assertEquals("dialogue." + next, portrait.clip());
                previous = next;
            }
            portrait.tick("listen", 5000);
            assertEquals("idle.daily", portrait.clip());
            portrait.tick(first, 1);
            assertEquals("transition.listen_to_" + first, portrait.clip());
        }
    }

    @Test void rapidCueChangesKeepTheLastRequestAndIdleTimeDoesNotWrap() {
        var portrait = new TutorialPortrait();
        portrait.tick("explain", 0);
        portrait.tick("curious", 400);
        portrait.tick("listen", 349);
        assertEquals("transition.listen_to_explain", portrait.clip());
        assertEquals(0.749, portrait.seconds(), 0.0001);
        portrait.tick("listen", 1);
        assertEquals("transition.explain_to_listen", portrait.clip());
        assertEquals(0, portrait.seconds());
        portrait.tick("listen", 874);
        assertEquals("dialogue.listen", portrait.clip());
        assertEquals(0.041, portrait.seconds(), 0.0001);
        portrait.tick("listen", 20000);
        assertEquals("idle.daily", portrait.clip());
        assertEquals(15.041, portrait.seconds(), 0.0001);
        portrait.tick("curious", 1);
        assertEquals("transition.listen_to_curious", portrait.clip());
        assertEquals(0, portrait.seconds());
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
