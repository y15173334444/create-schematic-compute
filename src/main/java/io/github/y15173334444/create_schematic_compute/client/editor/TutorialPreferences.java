package io.github.y15173334444.create_schematic_compute.client.editor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** 本机跨存档的一次性提示和登场记录。 / One-time hint and entrance flags shared across local saves. */
final class TutorialPreferences {
    private TutorialPreferences() {}

    private static final Store LOCAL = new Store(Path.of("config", "create_schematic_compute-client.properties"));

    static boolean introSeen() { return LOCAL.introSeen; }
    static boolean hintSeen() { return LOCAL.hintSeen; }
    static void markIntroSeen() { LOCAL.markIntroSeen(); }
    static void markHintSeen() { LOCAL.markHintSeen(); }

    static final class Store {
        private static final Logger LOGGER = LoggerFactory.getLogger(TutorialPreferences.class);
        private static final String INTRO = "tutorial.intro_seen", HINT = "tutorial.hint_seen";
        private final Path path;
        boolean introSeen, hintSeen;

        Store(Path path) {
            this.path = path.toAbsolutePath();
            try {
                Properties props = read();
                introSeen = Boolean.parseBoolean(props.getProperty(INTRO));
                hintSeen = Boolean.parseBoolean(props.getProperty(HINT));
            } catch (IOException | IllegalArgumentException e) {
                LOGGER.warn("Failed to read tutorial preferences from {}", path, e);
            }
        }

        void markIntroSeen() {
            if (introSeen) return;
            introSeen = true;
            save(INTRO);
        }

        void markHintSeen() {
            if (hintSeen) return;
            hintSeen = true;
            save(HINT);
        }

        private Properties read() throws IOException {
            var props = new Properties();
            if (Files.notExists(path)) return props;
            try (var in = Files.newInputStream(path)) { props.load(in); }
            return props;
        }

        // 写入前重读其他设置。读写失败仍保留本次会话的标记。
        // Merge with current settings on disk. Keep session flags even if the file is unavailable.
        private void save(String key) {
            try {
                Properties props = read();
                props.setProperty(key, "true");
                Files.createDirectories(path.getParent());
                try (var out = Files.newOutputStream(path)) { props.store(out, null); }
            } catch (IOException | IllegalArgumentException e) {
                LOGGER.warn("Failed to save tutorial preference {} to {}", key, path, e);
            }
        }
    }
}
