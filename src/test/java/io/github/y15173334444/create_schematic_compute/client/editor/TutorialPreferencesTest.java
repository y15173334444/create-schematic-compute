package io.github.y15173334444.create_schematic_compute.client.editor;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.*;

class TutorialPreferencesTest {
    @TempDir Path dir;

    @Test
    void hintAndEntranceSurviveRestartIndependently() {
        Path path = dir.resolve("config/client.properties");
        var first = new TutorialPreferences.Store(path);
        assertFalse(first.introSeen);
        assertFalse(first.hintSeen);
        assertFalse(Files.exists(path));
        first.markHintSeen();

        var second = new TutorialPreferences.Store(path);
        assertTrue(second.hintSeen);
        assertFalse(second.introSeen);
        second.markIntroSeen();

        var third = new TutorialPreferences.Store(path);
        assertTrue(third.introSeen);
        assertTrue(third.hintSeen);
    }

    @Test
    void markingOneFlagMergesTheLatestSettingsWithoutRewritingTheOther() throws IOException {
        Path path = dir.resolve("client.properties");
        Files.writeString(path, "grid_snap=false\ntutorial.hint_seen=invalid\n");
        var prefs = new TutorialPreferences.Store(path);
        assertFalse(prefs.hintSeen);
        Files.writeString(path, "editorKeys.format=2\nperf.text_lod=false\n", StandardOpenOption.APPEND);
        prefs.markIntroSeen();
        var current = new Properties();
        try (var in = Files.newInputStream(path)) { current.load(in); }
        assertEquals("true", current.getProperty("tutorial.intro_seen"));
        assertEquals("invalid", current.getProperty("tutorial.hint_seen"));
        assertEquals("false", current.getProperty("grid_snap"));
        assertEquals("2", current.getProperty("editorKeys.format"));
        assertEquals("false", current.getProperty("perf.text_lod"));
        assertFalse(new TutorialPreferences.Store(path).hintSeen);
    }

    @Test
    void badPropertiesStayUntouchedButTheSessionStillRemembers() throws IOException {
        Path path = dir.resolve("broken.properties");
        String broken = "grid_snap=true\nmalformed=\\uZZZZ\n";
        Files.writeString(path, broken);
        var prefs = new TutorialPreferences.Store(path);
        prefs.markIntroSeen();
        prefs.markHintSeen();
        assertTrue(prefs.introSeen);
        assertTrue(prefs.hintSeen);
        assertEquals(broken, Files.readString(path));
    }

    @Test
    void guideReplayButtonStaysClearOfSearchAndDetails() {
        for (int width : new int[]{84, 122, 172, 320, 600}) {
            var row = EditorSettingsGuideTab.searchRow(24, 24 + width, 32, 96);
            assertTrue(row.boxW() > 10);
            assertTrue(row.boxW() <= EditorSettingsGuideTab.SEARCH_W);
            assertTrue(row.replayX() > 24 + row.boxW());
            int right = row.replayX() + row.replayW();
            assertTrue(right <= 24 + width);
            assertTrue(row.replayHit(row.replayX(), 32));
            assertTrue(row.replayHit(right - 1, 32 + EditorSettingsGuideTab.SEARCH_H - 1));
            assertFalse(row.replayHit(right, 32));
            assertFalse(row.replayHit(row.replayX(), 32 + EditorSettingsGuideTab.SEARCH_H));
            assertFalse(row.replayHit(24 + row.boxW() - 1, 32));
        }
    }
}
