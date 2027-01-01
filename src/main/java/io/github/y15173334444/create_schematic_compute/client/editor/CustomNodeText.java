package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.CustomNodeType;
import net.minecraft.locale.Language;

/**
 * 附属节点只在显示时查当前语言，原始键始终用于接线、参数读写与存档。
 * Resolve against the current language at display time. Wiring, params and saves keep their raw keys.
 */
final class CustomNodeText {
    private CustomNodeText() {}

    static String base(String id) {
        return "node." + id.replace(':', '.');
    }

    static String title(CustomNodeType spec) {
        return Language.getInstance().getOrDefault(base(spec.id()), spec.title());
    }

    static String pin(String id, boolean input, String raw) {
        // 旧附属可能直接用全局翻译键作为标签。 / A legacy label may itself be a translation key.
        var lang = Language.getInstance();
        String original = lang.getOrDefault(raw, raw);
        if (id == null) return original;
        return lang.getOrDefault(pinKey(id, input, raw), original);
    }

    static String pinKey(String id, boolean input, String raw) {
        return base(id) + (input ? ".input." : ".output.") + raw;
    }

    static String paramKey(String id, String key) {
        return base(id) + ".param." + key;
    }

    static String param(String id, String key) {
        return Language.getInstance().getOrDefault(paramKey(id, key), key);
    }

    static String option(String id, String key, int index) {
        return Language.getInstance().getOrDefault(paramKey(id, key) + ".value." + index, "");
    }

    static String unit(String id, String key) {
        return Language.getInstance().getOrDefault(paramKey(id, key) + ".unit", "");
    }

    static String placeholder(String id, String key) {
        return Language.getInstance().getOrDefault(paramKey(id, key) + ".placeholder", "");
    }

    static String padKey(String id, String x, String y) {
        return base(id) + ".pad." + x + "." + y;
    }

    static String pad(String id, String x, String y) {
        return Language.getInstance().getOrDefault(padKey(id, x, y), "");
    }
}
