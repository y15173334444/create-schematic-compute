package io.github.y15173334444.create_schematic_compute.client.editor;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/** 按枚举名校对指南，避免依赖文档顺序。 / Match guide entries by type, independent of document order. */
class NodeGuideConsistencyTest {
    private static final Pattern ENTRY = Pattern.compile(
        "(?ms)^## \\d+\\. (?<title>[^\\r\\n]+)\\R+"
            + "^- \\*\\*枚举名 / Type\\*\\*: `(?<type>[A-Z0-9_]+)`.*?"
            + "^\\*\\*说明（中文）\\*\\*(?<zh>.*?)"
            + "^\\*\\*Description \\(English\\)\\*\\*(?<en>.*?)^---$");

    @Test
    void everyBuiltInTitleAndDescriptionMatchesBothGameLocales() throws IOException {
        var zh = language("zh_cn");
        var en = language("en_us");
        var seen = EnumSet.noneOf(NodeType.class);
        var differences = new ArrayList<String>();
        var entries = ENTRY.matcher(Files.readString(Path.of("docs/node-guide.md")));
        while (entries.find()) {
            var type = NodeType.valueOf(entries.group("type"));
            assertTrue(seen.add(type), "Duplicate entry for " + type);
            var title = zh.get(type.displayName).getAsString() + " / " + en.get(type.displayName).getAsString();
            assertEquals(title, entries.group("title"), type.name());
            String key = "gui.create_schematic_compute.guide." + type.name();
            if (!matches(zh, key, entries.group("zh"))) differences.add(type + " (zh_cn)");
            if (!matches(en, key, entries.group("en"))) differences.add(type + " (en_us)");
        }
        assertEquals(EnumSet.complementOf(EnumSet.of(NodeType.CUSTOM)), seen);
        assertTrue(differences.isEmpty(), () -> "Missing or different guide text: " + differences);
    }

    private static boolean matches(JsonObject lang, String key, String text) {
        return !text.isBlank() && lang.has(key) && text.strip().equals(lang.get(key).getAsString());
    }

    private static JsonObject language(String locale) throws IOException {
        String path = "/assets/create_schematic_compute/lang/" + locale + ".json";
        try (var stream = NodeGuideConsistencyTest.class.getResourceAsStream(path)) {
            assertNotNull(stream, path);
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
}
