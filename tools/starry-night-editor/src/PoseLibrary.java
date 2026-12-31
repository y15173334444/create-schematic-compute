package io.github.y15173334444.create_schematic_compute.client.editor;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.google.gson.stream.MalformedJsonException;

import java.io.EOFException;
import java.io.IOException;
import java.io.StringReader;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.WeakHashMap;

import io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Channel;
import io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Pose;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;

/** 一个文件保存一个底片定位和手调层。 / One clip position and its manual overrides per file. */
final class PoseLibrary extends ProjectLibrary<PoseLibrary.Entry> {
    record Entry(Path file, String name, String clip, int frame, Pose pose) implements Document {}

    private static final int VERSION = 1;

    PoseLibrary(Path directory, StarryNightSampler sampler) throws IOException {
        super(directory, sampler, "姿势", "pose", 64 * 1024);
    }

    Entry save(Entry previous, String name, String clip, int frame, Pose pose) throws IOException {
        var root = header(VERSION, name);
        writeFrame(root, clip, frame, pose);
        return store(previous, root);
    }

    @Override Entry decode(Path file, JsonReader in) throws IOException {
        var fields = new HashSet<String>();
        String name = null, clip = null;
        int version = 0, frame = -1;
        Boolean folding = null;
        Pose.Builder pose = null;
        in.beginObject();
        while (in.hasNext()) {
            String field = in.nextName();
            if (!fields.add(field)) throw new IOException("重复字段 " + field);
            switch (field) {
                case "version" -> version = integer(in);
                case "name" -> name = title(string(in), "姿势");
                case "clip" -> clip = string(in);
                case "frame" -> frame = integer(in);
                case "folding" -> folding = in.nextBoolean();
                case "channels" -> pose = channels(in);
                default -> throw new IOException("未知字段 " + field);
            }
        }
        in.endObject();
        if (name == null || pose == null || folding == null)
            throw new IOException("姿势格式不完整");
        if (version != VERSION) throw new IOException("不支持的姿势版本");
        checkFrame(clip, frame);
        return new Entry(file, name, clip, frame, pose.folding(folding).build());
    }
}

/** 姿势与动作共用同一套文件保护和通道格式。 / Shared file safeguards and channel format for both libraries. */
abstract class ProjectLibrary<E extends ProjectLibrary.Document> {
    interface Document {
        Path file();
        String name();
    }

    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private final Path directory;
    private final String label, prefix;
    private final int maxBytes;
    private final StarryNightSampler sampler;
    private final List<String> warnings = new ArrayList<>();
    // 刷新列表不应改变已打开文档的原始版本。 / Refreshing the list must not rebase an open document.
    private final Map<E, String> originals = new WeakHashMap<>();

    ProjectLibrary(Path directory, StarryNightSampler sampler, String label, String prefix, int maxBytes) throws IOException {
        this.label = label;
        this.prefix = prefix;
        this.maxBytes = maxBytes;
        if (!Files.isDirectory(Files.createDirectories(directory), NOFOLLOW_LINKS))
            throw new IOException(label + "库必须是普通目录");
        this.directory = directory.toRealPath();
        this.sampler = sampler;
    }

    List<String> warnings() { return List.copyOf(warnings); }

    List<E> load() throws IOException {
        warnings.clear();
        return scan(null, warnings);
    }

    private List<E> scan(Path exclude, List<String> issues) throws IOException {
        checkDirectory();
        var entries = new ArrayList<E>();
        var names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        try (var files = Files.list(directory)) {
            for (var file : files.filter(p -> p.getFileName().toString().endsWith(".json")).sorted().toList()) {
                if (file.equals(exclude)) continue;
                try {
                    String source = read(file);
                    E entry = parse(file, source);
                    if (!names.add(entry.name())) throw new IOException(label + "重名「" + entry.name() + "」");
                    if (issues != null) originals.put(entry, source);
                    entries.add(entry);
                } catch (IOException ex) {
                    if (issues != null) issues.add(file.getFileName() + "：" + ex.getMessage());
                }
            }
        }
        entries.sort(Comparator.comparing(Document::name, String.CASE_INSENSITIVE_ORDER));
        return List.copyOf(entries);
    }

    JsonObject header(int version, String name) throws IOException {
        var root = new JsonObject();
        root.addProperty("version", version);
        root.addProperty("name", title(name, label));
        return root;
    }

    E store(E previous, JsonObject root) throws IOException {
        String title = root.get("name").getAsString();
        // 排除自身后再查重，避免同名副本被扫描顺序藏起来。 / Exclude this file before detecting duplicates.
        for (E other : scan(previous == null ? null : previous.file(), null)) {
            if (title.equalsIgnoreCase(other.name()))
                throw new IOException("已有同名" + label + "「" + title + "」");
        }
        Path file = previous == null ? newFile(title) : previous.file();
        String source = JSON.toJson(root) + "\n";
        if (source.getBytes(StandardCharsets.UTF_8).length > maxBytes) throw new IOException(label + "文件过大");
        E result = parse(file, source);
        Path temp = Files.createTempFile(directory, "." + prefix + "-", ".tmp");
        try {
            Files.writeString(temp, source, NOFOLLOW_LINKS);
            if (previous == null) {
                // 原子发布完整文件，目标已存在时绝不覆盖。 / Publish atomically without replacing a racing writer.
                Files.createLink(file, temp);
            } else {
                checkOriginal(previous);
                Files.move(temp, file, ATOMIC_MOVE, REPLACE_EXISTING);
            }
        } catch (UnsupportedOperationException | AtomicMoveNotSupportedException e) {
            throw new IOException("当前文件系统不支持原子保存", e);
        } finally {
            Files.deleteIfExists(temp);
        }
        originals.remove(previous);
        originals.put(result, source);
        return result;
    }

    void delete(E entry) throws IOException {
        checkOriginal(entry);
        Files.delete(entry.file());
        originals.remove(entry);
    }

    private Path newFile(String name) {
        String stem = prefix + "-" + name;
        if (stem.getBytes(StandardCharsets.UTF_8).length > 230) stem = prefix;
        Path file = directory.resolve(stem + ".json");
        // 改名保留原路径，旧名称可再次使用。 / A rename keeps its path but frees its previous title.
        for (int i = 2; Files.exists(file, NOFOLLOW_LINKS); i++) file = directory.resolve(stem + "-" + i + ".json");
        return file;
    }

    static String title(String name, String label) throws IOException {
        if (name == null) throw new IOException("请输入" + label + "名");
        String s = Normalizer.normalize(name.strip(), Normalizer.Form.NFC);
        if (s.isEmpty() || s.equals(".") || s.equals("..") || s.codePointCount(0, s.length()) > 64
                || s.codePoints().anyMatch(c -> Character.isISOControl(c) || "/\\:*?\"<>|".indexOf(c) >= 0
                    || Character.getType(c) == Character.SURROGATE))
            throw new IOException("请输入 1–64 个字符的" + label + "名，避开文件名禁用字符");
        return s;
    }

    private void checkDirectory() throws IOException {
        if (!directory.equals(directory.toRealPath())) throw new IOException(label + "目录已改变，请重新打开编辑器");
    }

    private void checkOriginal(E entry) throws IOException {
        checkDirectory();
        String original = originals.get(entry);
        if (original == null || !original.equals(read(entry.file())))
            throw new IOException(label + "已被修改，请刷新后重试或另存");
    }

    private String read(Path file) throws IOException {
        if (!Files.isRegularFile(file, NOFOLLOW_LINKS)) throw new IOException("文件已移走或不是普通文件");
        try (var in = Files.newInputStream(file, NOFOLLOW_LINKS)) {
            byte[] bytes = in.readNBytes(maxBytes + 1);
            if (bytes.length > maxBytes) throw new IOException(label + "文件过大");
            return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            throw new IOException("请用 UTF-8 保存" + label + "文件", e);
        }
    }

    static void writeFrame(JsonObject root, String clip, int frame, Pose pose) {
        root.addProperty("clip", clip);
        root.addProperty("frame", frame);
        root.addProperty("folding", pose.folding());
        var channels = new JsonObject();
        for (Channel channel : Channel.values()) {
            if (pose.has(channel)) channels.addProperty(channel.name(), pose.value(channel));
        }
        root.add("channels", channels);
    }

    void checkFrame(String clip, int frame) throws IOException {
        if (clip == null || !sampler.clips().contains(clip)) throw new IOException("未知动作 " + clip);
        int last = sampler.frames(clip) - (sampler.loop(clip) ? 1 : 0);
        if (frame < 0 || frame > last) throw new IOException("帧号应在 0–" + last + " 之间");
    }

    abstract E decode(Path file, JsonReader in) throws IOException;

    // 流式读取保留重复键，拒绝会在下次保存时静默丢失的字段。 / Reject duplicate or unknown keys before any rewrite.
    private E parse(Path file, String source) throws IOException {
        try (var in = new JsonReader(new StringReader(source))) {
            E result = decode(file, in);
            if (in.peek() != JsonToken.END_DOCUMENT) throw new IOException(label + "文件有多余内容");
            return result;
        } catch (EOFException | MalformedJsonException | IllegalStateException | IllegalArgumentException | ArithmeticException e) {
            throw new IOException(label + " JSON 格式或数值错误", e);
        }
    }

    static int integer(JsonReader in) throws IOException {
        return new BigDecimal(number(in)).intValueExact();
    }

    static String string(JsonReader in) throws IOException {
        if (in.peek() != JsonToken.STRING) throw new IOException("应为文本 " + in.getPath());
        return in.nextString();
    }

    private static String number(JsonReader in) throws IOException {
        if (in.peek() != JsonToken.NUMBER) throw new IOException("应为数字 " + in.getPath());
        return in.nextString();
    }

    static Pose.Builder channels(JsonReader in) throws IOException {
        var pose = Pose.builder();
        var seen = EnumSet.noneOf(Channel.class);
        in.beginObject();
        while (in.hasNext()) {
            String key = in.nextName();
            Channel channel;
            try {
                channel = Channel.valueOf(key);
            } catch (IllegalArgumentException e) {
                throw new IOException("未知通道 " + key);
            }
            if (!seen.add(channel)) throw new IOException("重复通道 " + key);
            // 在转成 float 和控制器限幅之前检查原值。 / Check before float rounding and controller clamping.
            String raw = number(in);
            BigDecimal value = new BigDecimal(raw);
            if (value.compareTo(BigDecimal.valueOf(channel.min)) < 0
                    || value.compareTo(BigDecimal.valueOf(channel.max)) > 0)
                throw new IOException(key + " 超出范围 " + channel.min + "–" + channel.max);
            float rounded = Float.parseFloat(raw);
            if (rounded == 0 && value.signum() != 0) throw new IOException(key + " 数值太小，无法保存");
            pose.set(channel, rounded);
        }
        in.endObject();
        return pose;
    }
}
