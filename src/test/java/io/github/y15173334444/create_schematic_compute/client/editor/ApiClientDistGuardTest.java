package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.CustomNodeType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * dist 守卫：`api.client` 是客户端专用包（引用 MC 客户端类型），任何 common/服务端路径
 * （client/ 与 api/client/ 之外的源码）都不得 import 或全限定引用它——否则专用服务器
 * 类加载即崩。
 *
 * <p>Dist guard: {@code api.client} is a client-only package (it references MC client
 * types); no common/server path (sources outside client/ and api/client/) may import or
 * fully qualify it — a dedicated server would fail at class load.</p>
 */
class ApiClientDistGuardTest {

    private static final Path SRC = Path.of("src", "main", "java",
        "io", "github", "y15173334444", "create_schematic_compute");
    private static final String API_CLIENT = "create_schematic_compute.api.client.";

    @Test
    @DisplayName("common 路径零 api.client 引用 / zero api.client references from common paths")
    void commonSourcesNeverTouchApiClient() throws IOException {
        assertTrue(Files.isDirectory(SRC), "source root missing: " + SRC);
        List<String> violations = new ArrayList<>();
        try (Stream<Path> files = Files.walk(SRC)) {
            for (Path f : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                String rel = SRC.relativize(f).toString().replace('\\', '/');
                if (rel.startsWith("client/") || rel.startsWith("api/client/")) continue;
                List<String> lines = Files.readAllLines(f, StandardCharsets.UTF_8);
                for (int i = 0; i < lines.size(); i++) {
                    String line = lines.get(i);
                    int comment = line.indexOf("//");
                    String code = comment >= 0 ? line.substring(0, comment) : line;
                    if (code.contains(API_CLIENT)) violations.add(rel + ":" + (i + 1));
                }
            }
        }
        assertTrue(violations.isEmpty(),
            "common/server sources must not reference api.client: " + violations);
    }
}
