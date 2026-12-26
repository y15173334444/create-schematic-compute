package io.github.y15173334444.create_schematic_compute.network;

import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 服务端首次处理 help 时从模组自身的语言文件构表。专服无需客户端资源管理器。
 * Build the help tables on the first help request from the mod's own language files.
 * Dedicated servers need no client resource manager.
 */
final class ConsoleHelp {
    private static final Logger LOGGER = LoggerFactory.getLogger(ConsoleHelp.class);
    private static final String PREFIX = "gui.create_schematic_compute.console.help.";
    private static final List<String> COMMANDS = List.of("help", "stale", "topo", "ring", "bus", "perf", "hosts");
    private static final Map<String, String> ENGLISH_TEXT = read("en_us");
    private static final List<String> ENGLISH = render(ENGLISH_TEXT);
    private static final List<String> CHINESE = render(read("zh_cn"));

    private ConsoleHelp() { }

    // 玩家上报的语言只用于选表，绝不拼进资源路径或用作缓存键。
    // The player's locale only selects a table. Never use it as a resource path or cache key.
    static List<String> lines(String language) {
        return "zh_cn".equalsIgnoreCase(language) ? CHINESE : ENGLISH;
    }

    private static Map<String, String> read(String language) {
        String path = "/assets/create_schematic_compute/lang/" + language + ".json";
        try (var stream = ConsoleHelp.class.getResourceAsStream(path)) {
            if (stream == null) throw new IOException("Missing " + path);
            var json = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
            Map<String, String> text = new HashMap<>();
            for (var entry : json.entrySet()) {
                var value = entry.getValue();
                if (entry.getKey().startsWith(PREFIX) && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()
                        && !value.getAsString().isBlank()) {
                    text.put(entry.getKey().substring(PREFIX.length()), value.getAsString());
                }
            }
            return Map.copyOf(text);
        } catch (IOException | JsonParseException | IllegalStateException e) {
            LOGGER.warn("Unable to load console help from {}", path, e);
            return Map.of();
        }
    }

    // 说明缺失时逐项回退英文。即便英文资源受损，也保留可输入的命令名和 perf 的替代指令。
    // Fall back to English per row. Even a broken English file leaves the command names and /cscperf usable.
    static List<String> render(Map<String, String> localized) {
        Map<String, String> text = new HashMap<>(ENGLISH_TEXT);
        text.putAll(localized);
        List<String> lines = new ArrayList<>();
        lines.add(text.getOrDefault("title", "Console commands"));
        for (String command : COMMANDS) {
            String fallback = command.equals("perf") ? "Not wired yet. Use /cscperf." : "";
            lines.add(String.format(Locale.ROOT, "  %-5s  %s", command, text.getOrDefault(command, fallback)));
        }
        lines.add(text.getOrDefault("footer", "All commands are read-only."));
        return List.copyOf(lines);
    }
}
