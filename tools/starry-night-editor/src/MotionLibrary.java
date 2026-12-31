package io.github.y15173334444.create_schematic_compute.client.editor;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.stream.JsonReader;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;

import io.github.y15173334444.create_schematic_compute.client.editor.MotionSequence.Ease;
import io.github.y15173334444.create_schematic_compute.client.editor.MotionSequence.Key;
import io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Pose;

/** 关键帧自带姿势副本，加载时不查姿势库。 / Keys are self-contained snapshots, independent of the pose library. */
final class MotionLibrary extends ProjectLibrary<MotionLibrary.Entry> {
    record Entry(Path file, String name, MotionSequence sequence) implements Document {}

    private static final int VERSION = 1;

    MotionLibrary(Path directory, StarryNightSampler sampler) throws IOException {
        super(directory, sampler, "动作", "motion", 8 * 1024 * 1024);
    }

    Entry save(Entry previous, String name, MotionSequence sequence) throws IOException {
        if (sequence.keys().isEmpty()) throw new IOException("保存动作前，请先加入一个姿势");
        var root = header(VERSION, name);
        root.addProperty("fps", PoseSession.FPS);
        root.addProperty("loop", sequence.loop());
        var keys = new JsonArray();
        for (Key key : sequence.keys()) {
            var item = new JsonObject();
            item.addProperty("at", key.at());
            item.addProperty("name", key.name());
            item.addProperty("ease", key.ease().name());
            var frame = key.frame();
            writeFrame(item, frame.clip(), frame.index(), frame.pose());
            keys.add(item);
        }
        root.add("keys", keys);
        return store(previous, root);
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
        if (version != VERSION) throw new IOException("不支持的动作版本");
        if (fps != PoseSession.FPS) throw new IOException("仅支持 " + PoseSession.FPS + " fps 的动作");
        if (name == null || loop == null || keys.isEmpty()) throw new IOException("动作名称、循环设置或关键帧缺失");
        // 顺序与时间边界由动作本身校验，不自动排序或覆盖冲突。 / Let the sequence reject unsorted or colliding times.
        return new Entry(file, name, new MotionSequence(keys, loop));
    }

    private Key readKey(JsonReader in) throws IOException {
        var fields = new HashSet<String>();
        String name = null, clip = null;
        int at = -1, frame = -1;
        Boolean folding = null;
        Ease ease = null;
        Pose.Builder pose = null;
        in.beginObject();
        while (in.hasNext()) {
            String field = in.nextName();
            if (!fields.add(field)) throw new IOException("关键帧重复字段 " + field);
            switch (field) {
                case "at" -> at = integer(in);
                case "name" -> name = title(string(in), "姿势");
                case "ease" -> ease = Ease.valueOf(string(in));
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
        return new Key(at, name, snapshot, ease);
    }
}
