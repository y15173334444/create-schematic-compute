package io.github.y15173334444.create_schematic_compute.client.editor;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.stream.JsonReader;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;

import io.github.y15173334444.create_schematic_compute.client.editor.MotionSequence.Ease;
import io.github.y15173334444.create_schematic_compute.client.editor.MotionSequence.Key;
import io.github.y15173334444.create_schematic_compute.client.editor.PartTiming.Part;
import io.github.y15173334444.create_schematic_compute.client.editor.PartTiming.Span;
import io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Pose;

/** 关键帧自带姿势副本，加载时不查姿势库。 / Keys are self-contained snapshots, independent of the pose library. */
final class MotionLibrary extends ProjectLibrary<MotionLibrary.Entry> {
    record Entry(Path file, String name, MotionSequence sequence) implements Document {}

    MotionLibrary(Path directory, StarryNightSampler sampler) throws IOException {
        super(directory, sampler, "动作", "motion", 8 * 1024 * 1024);
    }

    Entry save(Entry previous, String name, MotionSequence sequence) throws IOException {
        if (sequence.keys().isEmpty()) throw new IOException("保存动作前，请先加入一个姿势");
        // 清除最后一个自定义窗口后，恢复原始 v1 格式。 / Removing the last custom span restores the v1 format.
        var root = header(sequence.hasTiming() ? 2 : 1, name);
        root.addProperty("fps", PoseSession.FPS);
        root.addProperty("loop", sequence.loop());
        var keys = new JsonArray();
        for (Key key : sequence.keys()) {
            var item = new JsonObject();
            item.addProperty("at", key.at());
            item.addProperty("name", key.name());
            item.addProperty("ease", key.ease().name());
            if (!key.timing().isDefault()) item.add("timing", writeTiming(key.timing()));
            var frame = key.frame();
            writeFrame(item, frame.clip(), frame.index(), frame.pose());
            keys.add(item);
        }
        root.add("keys", keys);
        return store(previous, root);
    }

    private static JsonObject writeTiming(PartTiming timing) {
        var result = new JsonObject();
        for (Part part : Part.values()) {
            var span = timing.span(part);
            if (span.equals(Span.FULL)) continue;
            var pair = new JsonArray();
            pair.add(span.start());
            pair.add(span.end());
            result.add(part.name(), pair);
        }
        return result;
    }

    @Override Entry decode(Path file, JsonReader in) throws IOException {
        var fields = new HashSet<String>();
        String name = null;
        int version = 0, fps = 0;
        Boolean loop = null;
        var keys = new ArrayList<Key>();
        in.beginObject();
        while (in.hasNext()) {
            String field = in.nextName();
            if (!fields.add(field)) throw new IOException("重复字段 " + field);
            switch (field) {
                case "version" -> version = integer(in);
                case "name" -> name = title(string(in), "动作");
                case "fps" -> fps = integer(in);
                case "loop" -> loop = in.nextBoolean();
                case "keys" -> {
                    in.beginArray();
                    while (in.hasNext()) {
                        if (keys.size() >= MotionSequence.MAX_KEYS)
                            throw new IOException("动作最多包含 " + MotionSequence.MAX_KEYS + " 个关键帧");
                        keys.add(readKey(in));
                    }
                    in.endArray();
                }
                default -> throw new IOException("未知字段 " + field);
            }
        }
        in.endObject();
        // version 可排在 keys 之后，读完再核对。 / The version field may follow the keys.
        if (version != 1 && version != 2) throw new IOException("不支持的动作版本");
        // 顺序与时间边界由动作本身校验，不自动排序或覆盖冲突。 / Reject unsorted or colliding times.
        var sequence = new MotionSequence(keys,loop);
        if ((version == 2) != sequence.hasTiming())
            throw new IOException(version == 1 ? "版本 1 不支持部位时序" : "版本 2 至少需要一个自定义时序窗口");
        if (fps != PoseSession.FPS) throw new IOException("仅支持 " + PoseSession.FPS + " fps 的动作");
        if (name == null || loop == null || keys.isEmpty()) throw new IOException("动作名称、循环设置或关键帧缺失");
        return new Entry(file, name, sequence);
    }

    private Key readKey(JsonReader in) throws IOException {
        var fields = new HashSet<String>();
        String name = null, clip = null;
        int at = -1, frame = -1;
        Boolean folding = null;
        Ease ease = null;
        PartTiming timing = PartTiming.NONE;
        Pose.Builder pose = null;
        in.beginObject();
        while (in.hasNext()) {
            String field = in.nextName();
            if (!fields.add(field)) throw new IOException("关键帧重复字段 " + field);
            switch (field) {
                case "at" -> at = integer(in);
                case "name" -> name = title(string(in), "姿势");
                case "ease" -> ease = Ease.valueOf(string(in));
                case "timing" -> timing = readTiming(in);
                case "clip" -> clip = string(in);
                case "frame" -> frame = integer(in);
                case "folding" -> folding = in.nextBoolean();
                case "channels" -> pose = channels(in);
                default -> throw new IOException("关键帧未知字段 " + field);
            }
        }
        in.endObject();
        if (name == null || ease == null || folding == null || pose == null)
            throw new IOException("关键帧格式不完整");
        checkFrame(clip, frame);
        var snapshot = new PoseSession.Frame(clip, frame, pose.folding(folding).build());
        return new Key(at, name, snapshot, ease, timing);
    }

    private static PartTiming readTiming(JsonReader in) throws IOException {
        var windows = new EnumMap<Part, Span>(Part.class);
        in.beginObject();
        while (in.hasNext()) {
            String key = in.nextName();
            Part part;
            try {
                part = Part.valueOf(key);
            } catch (IllegalArgumentException e) {
                throw new IOException("未知时序部位 " + key);
            }
            in.beginArray();
            var span = new Span(integer(in), integer(in));
            in.endArray();
            if (windows.put(part, span) != null) throw new IOException("重复时序部位 " + key);
        }
        in.endObject();
        var timing = new PartTiming(windows);
        if (timing.isDefault()) throw new IOException("部位时序不能为空或全部为默认窗口");
        return timing;
    }
}
