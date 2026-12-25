package io.github.y15173334444.create_schematic_compute.client;

import com.google.gson.stream.JsonReader;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertTrue;

class LangKeyUniquenessTest {

    @Test
    @DisplayName("每个语言文件内的键唯一 / translation keys are unique within each language file")
    void translationKeysAreUnique() throws Exception {
        Path dir = Path.of("src/main/resources/assets/create_schematic_compute/lang");
        for (String lang : new String[]{"en_us", "zh_cn"}) {
            Set<String> keys = new HashSet<>();
            // 逐键读取，JsonObject 会覆盖同名键。 / Stream the names before JsonObject can overwrite duplicates.
            try (JsonReader json = new JsonReader(Files.newBufferedReader(dir.resolve(lang + ".json")))) {
                json.beginObject();
                while (json.hasNext()) {
                    String key = json.nextName();
                    assertTrue(keys.add(key), () -> lang + " duplicate key: " + key);
                    json.skipValue();
                }
                json.endObject();
            }
        }
    }
}
