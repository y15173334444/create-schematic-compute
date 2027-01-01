package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Port;
import org.junit.jupiter.api.Test;

import java.util.List;

import static io.github.y15173334444.create_schematic_compute.client.editor.AddFixture.*;
import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static org.junit.jupiter.api.Assertions.*;

class TutorialLessonTest {
    private static final String LINE = "gui.create_schematic_compute.tutorial.line.";

    private static void assertScene(TutorialLesson lesson, Port a, Port b, String equation) {
        assertEquals(a, lesson.source(A));
        assertEquals(b, lesson.source(B));
        assertEquals(equation, lesson.readout());
    }

    private static TutorialLesson atDemo() {
        var lesson = new TutorialLesson(ADD);
        lesson.advance();
        lesson.advance();
        return lesson;
    }

    private static TutorialLesson atPractice() {
        var lesson = atDemo();
        lesson.skipDemo();
        lesson.advance();
        lesson.practice();
        assertEquals(PRACTICE, lesson.phase());
        assertScene(lesson, NONE, THREE, "0 + 3 = 3");
        return lesson;
    }

    @Test
    void onlyExplicitStepsAdvanceTheDialogueAndEnablePractice() {
        var lesson = new TutorialLesson(ADD);
        assertEquals(INTRO, lesson.phase());
        assertScene(lesson, NONE, THREE, "0 + 3 = 3");
        lesson.practice();
        lesson.replay();
        lesson.skipDemo();
        lesson.connect(FIVE, A);
        lesson.disconnect(B);
        lesson.invalidWire();
        lesson.tick(Long.MAX_VALUE);
        assertEquals(List.of(LINE + "intro"), lesson.history());
        assertScene(lesson, NONE, THREE, "0 + 3 = 3");
        lesson.advance();
        assertEquals(PREDICT, lesson.phase());
        lesson.advance();
        lesson.advance();
        assertEquals(DEMO, lesson.phase());
        lesson.skipDemo();
        lesson.practice();
        assertEquals(RESULT, lesson.phase());
        lesson.advance();
        lesson.advance();
        lesson.connect(FIVE, B);
        assertEquals(INVITE, lesson.phase());
        assertScene(lesson, FIVE, THREE, "5 + 3 = 8");
        assertEquals(List.of(LINE + "intro", LINE + "predict", LINE + "demo", LINE + "result", LINE + "invite"),
                lesson.history());
        assertThrows(UnsupportedOperationException.class, () -> lesson.history().clear());
        assertEquals(List.of(LINE + "intro"), new TutorialLesson(ADD).history());
    }

    @Test
    void playbackSkipAndReplayReachTheSameWaitingState() {
        var played = atDemo();
        played.tick(TutorialLesson.DEMO_MS / 2);
        played.tick(-1);
        assertEquals(0.5, played.demoProgress());
        assertScene(played, NONE, THREE, "0 + 3 = 3");
        played.tick(TutorialLesson.DEMO_MS / 2);
        played.tick(Long.MAX_VALUE);
        var skipped = atDemo();
        skipped.skipDemo();
        skipped.skipDemo();
        assertEquals(played.history(), skipped.history());
        for (var lesson : List.of(played, skipped)) {
            assertEquals(RESULT, lesson.phase());
            assertEquals(1.0, lesson.demoProgress());
            assertScene(lesson, FIVE, THREE, "5 + 3 = 8");
            lesson.replay();
            assertEquals(DEMO, lesson.phase());
            assertEquals(0.0, lesson.demoProgress());
            assertScene(lesson, NONE, THREE, "0 + 3 = 3");
            lesson.tick(1);
            lesson.tick(Long.MAX_VALUE);
            assertEquals(RESULT, lesson.phase());
            assertEquals(LINE + "result", lesson.lineKey());
            assertScene(lesson, FIVE, THREE, "5 + 3 = 8");
        }
    }

    @Test
    void invalidAndOccupiedWiresLeaveGoodWorkIntactAndAllowRetry() {
        var lesson = atPractice();
        lesson.invalidWire();
        assertEquals(LINE + "invalid", lesson.lineKey());
        lesson.connect(FIVE, B);
        assertEquals(LINE + "occupied_b", lesson.lineKey());
        assertEquals(TutorialMotion.RETRY, lesson.motion());
        int cue = lesson.cue();
        assertEquals(PRACTICE, lesson.phase());
        int size = lesson.history().size();
        lesson.connect(FIVE, B);
        lesson.disconnect(A);
        lesson.connect(NONE, A);
        assertEquals(size, lesson.history().size());
        assertEquals(cue + 1, lesson.cue());
        assertScene(lesson, NONE, THREE, "0 + 3 = 3");
        lesson.connect(FIVE, A);
        assertEquals(PASSED, lesson.phase());
        assertEquals(LINE + "correct", lesson.lineKey());
        assertEquals(TutorialMotion.CORRECT, lesson.motion());
        assertScene(lesson, FIVE, THREE, "5 + 3 = 8");
        lesson.disconnect(B);
        lesson.practice();
        lesson.replay();
        lesson.invalidWire();
        lesson.advance();
        assertEquals(PASSED, lesson.phase());
        assertScene(lesson, FIVE, THREE, "5 + 3 = 8");
        assertEquals(size + 1, lesson.history().size());
    }

    @Test
    void fiveCanFeedBothInputsInEitherOrder() {
        for (var first : List.of(A, B)) {
            var lesson = atPractice();
            lesson.disconnect(B);
            assertScene(lesson, NONE, NONE, "0 + 0 = 0");
            assertEquals(LINE + "empty", lesson.lineKey());
            lesson.connect(FIVE, first);
            assertEquals(PRACTICE, lesson.phase());
            assertEquals(first.equals(A) ? "5 + 0 = 5" : "0 + 5 = 5", lesson.readout());
            assertEquals(FIVE, lesson.source(first));
            assertEquals(LINE + (first.equals(A) ? "finish_b" : "finish_a"), lesson.lineKey());
            lesson.connect(THREE, first);
            assertEquals(LINE + (first.equals(A) ? "occupied_a" : "occupied_b"), lesson.lineKey());
            assertEquals(FIVE, lesson.source(first));
            lesson.connect(FIVE, first.equals(A) ? B : A);
            assertEquals(PASSED, lesson.phase());
            assertScene(lesson, FIVE, FIVE, "5 + 5 = 10");
            assertEquals(TutorialMotion.CURIOUS, lesson.motion());
            assertEquals(LINE + "doubled", lesson.lineKey());
        }
    }

    @Test
    void twoThreesNeedFiveButSwappingTheExamplePasses() {
        var lesson = atPractice();
        lesson.connect(THREE, A);
        assertEquals(PRACTICE, lesson.phase());
        assertScene(lesson, THREE, THREE, "3 + 3 = 6");
        assertEquals(LINE + "need_five", lesson.lineKey());
        assertEquals(TutorialMotion.RETRY, lesson.motion());
        lesson.connect(FIVE, A);
        assertEquals(LINE + "occupied_both", lesson.lineKey());
        assertScene(lesson, THREE, THREE, "3 + 3 = 6");
        lesson.disconnect(B);
        assertScene(lesson, THREE, NONE, "3 + 0 = 3");
        assertEquals(LINE + "wire_b", lesson.lineKey());
        lesson.connect(FIVE, A);
        assertEquals(LINE + "occupied_a", lesson.lineKey());
        lesson.connect(FIVE, B);
        assertEquals(PASSED, lesson.phase());
        assertScene(lesson, THREE, FIVE, "3 + 5 = 8");
        assertEquals(TutorialMotion.CURIOUS, lesson.motion());
        assertEquals(LINE + "swapped", lesson.lineKey());
    }
}
