package io.github.y15173334444.create_schematic_compute.client.editor;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class TutorialSpeechTest {
    private static final String PREFIX = "gui.create_schematic_compute.tutorial.";
    private final TutorialSpeech speech = new TutorialSpeech();

    @Test
    void punctuationPausesTheTextAndTheBeakTogether() {
        for (String mark : new String[]{"，", ",", "。", ".", "？！", "……", "!"}) {
            String line = "接线" + mark + "试试";
            int pause = switch (mark) {
                case "，", "," -> 145;
                case "……" -> 380;
                default -> 280;
            };
            int before = 36 + 2 * 92;
            speech.sample(line, 105);
            assertTrue(speech.jawDegrees() > 15);
            for (int time = before; time < before + pause; time++) {
                speech.sample(line, time);
                assertEquals(2 + mark.length(), speech.visibleEnd(), line);
                assertEquals(0, speech.jawDegrees(), line);
                assertFalse(speech.finished(), line);
            }
            speech.sample(line, before + pause + 60);
            assertEquals(3 + mark.length(), speech.visibleEnd());
            assertTrue(speech.jawDegrees() > 12);
        }
    }

    @Test
    void theLastGlyphAndRevealBothWaitForTheBeakToFinish() {
        speech.sample("5", 36);
        assertTrue(speech.revealed());
        assertFalse(speech.finished());
        speech.sample("5", 128);
        assertTrue(speech.finished());
        speech.reset();
        speech.sample("接上了。", 100);
        speech.reveal();
        speech.sample("接上了。", 189);
        assertFalse(speech.finished());
        speech.sample("接上了。", 190);
        assertTrue(speech.finished());
    }

    @Test
    void revealSettlesTheJawAndNextLineCanInterruptTheRelease() {
        speech.sample("试试把两根线接起来。", 110);
        float peak = speech.jawDegrees();
        assertTrue(peak > 15);
        speech.reveal();
        assertTrue(speech.revealed());
        speech.sample("试试把两根线接起来。", 155);
        assertEquals(peak / 2, speech.jawDegrees(), 0.001);
        speech.reset();
        assertFalse(speech.revealed());
        speech.sample("咦，接上了！", 0);
        assertEquals(peak / 2, speech.jawDegrees(), 0.001);
        assertEquals(0, speech.visibleEnd());
        speech.reveal();
        for (int t : new int[]{90, 200, 460, 4000}) {
            speech.sample("咦，接上了！", t);
            assertEquals(6, speech.visibleEnd());
            assertEquals(0, speech.jawDegrees());
        }
        speech.reset();
        speech.reveal();
        speech.sample("A", 0);
        assertTrue(speech.revealed());
        assertEquals(0, speech.jawDegrees());
    }

    @Test
    void glyphsStayIntactAndSilentCharactersDoNotStartNewBeats() {
        for (int ms = 0; ms < 800; ms += 8) {
            speech.sample("𠀀a\u0301…", ms);
            assertNotEquals(1, speech.visibleEnd());
            assertNotEquals(3, speech.visibleEnd());
            speech.sample(" …？！", ms);
            assertEquals(0, speech.jawDegrees());
        }
        speech.sample("I’m 3.5", 360);
        assertTrue(speech.revealed());
        speech.sample("I’m 3.5", 550);
        assertEquals(0, speech.jawDegrees());
    }

    @Test
    void bothLanguagesFinishBeforeDemoAndEntranceDeadlines() throws IOException {
        for (String language : new String[]{"en_us", "zh_cn"}) {
            String path = "/assets/create_schematic_compute/lang/" + language + ".json";
            try (var stream = getClass().getResourceAsStream(path)) {
                assertNotNull(stream);
                var strings = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
                for (var entry : strings.entrySet()) {
                    String key = entry.getKey();
                    boolean hello = key.equals(PREFIX + "hello");
                    if (!hello && !key.startsWith(PREFIX + "line.")) continue;
                    String line = entry.getValue().getAsString();
                    long limit = key.equals(PREFIX + "line.demo") ? TutorialLesson.DEMO_MS : hello ? 4550 : 5000;
                    int end = 0;
                    float peak = 0;
                    for (int ms = 0; ms <= limit; ms += 10) {
                        speech.sample(line, ms);
                        assertTrue(speech.visibleEnd() >= end, key);
                        end = speech.visibleEnd();
                        peak = Math.max(peak, speech.jawDegrees());
                        assertTrue(speech.jawDegrees() >= 0 && speech.jawDegrees() < 23, key);
                    }
                    assertEquals(line.length(), end, key);
                    assertTrue(peak > 10, key);
                    assertEquals(0, speech.jawDegrees(), key);
                }
            }
        }
    }
}
