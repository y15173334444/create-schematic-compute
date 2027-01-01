package io.github.y15173334444.create_schematic_compute.client.editor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import io.github.y15173334444.create_schematic_compute.client.editor.MotionSequence.Ease;
import io.github.y15173334444.create_schematic_compute.client.editor.MotionSequence.Key;
import io.github.y15173334444.create_schematic_compute.client.editor.PartTiming.Part;
import io.github.y15173334444.create_schematic_compute.client.editor.PoseSession.Frame;
import io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Channel;
import io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Pose;

import static io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Channel.*;

/** 项目文件只读，所有写入都在临时库。 / Read project examples, write only to scratch libraries. */
public final class MotionLibraryTest {
    private static final String LOOP = "dialogue.listen", ONCE = "reaction.correct";

    public static void main(String[] args) throws IOException {
        Path binary = Path.of(args.length > 0 ? args[0] : "build/generated/tutorial/starry_night.bin");
        Path examples = Path.of(args.length > 1 ? args[1] : "assets-src/starry_night/motions");
        StarryNightSampler sampler;
        try (var input = Files.newInputStream(binary)) {
            sampler = new StarryNightSampler(input);
        }
        check(Files.isDirectory(examples), "Missing project motion directory");
        var library = new MotionLibrary(examples, sampler);
        var samples = library.load();
        check(library.warnings().isEmpty(), library.warnings().toString());
        for (var sample : samples) {
            for (var key : sample.sequence().keys()) {
                sampler.controls().setPose(key.frame().pose());
                sampler.sample(key.frame().clip(), key.frame().index() / (double) PoseSession.FPS);
            }
        }

        Path parent = Files.createDirectories(Path.of(".tmp-verify/v34-io"));
        Path work = Files.createTempDirectory(parent, "library-");
        try {
            roundTrip(work, sampler);
            timingFiles(work.resolve("timing"), sampler);
            invalidFiles(work.resolve("invalid"), sampler);
            limits(work.resolve("limits"), sampler);
        } finally {
            try (var paths = Files.walk(work)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
        System.out.println("PASS MotionLibraryTest, " + samples.size() + " project motions sampled");
    }

    private static void roundTrip(Path work, StarryNightSampler sampler) throws IOException {
        var poses = new PoseLibrary(work.resolve("poses"), sampler);
        var library = new MotionLibrary(work.resolve("motions"), sampler);
        var manual = Pose.builder().set(JAW_OPEN, 0).set(LOOK_X, -0.0f).set(WING_LEFT, .43f).folding(true).build();
        var pose = poses.save(null, "倾听", LOOP, sampler.frames(LOOP) - 1, manual);
        var first = new Frame(pose.clip(), pose.frame(), pose.pose());
        var last = new Frame(ONCE, sampler.frames(ONCE), Pose.EMPTY);
        var sequence = new MotionSequence(List.of(new Key(0, pose.name(), first, Ease.SMOOTH),
                new Key(7, "点头", last, Ease.HOLD), new Key(19, pose.name(), first, Ease.LINEAR)), true);
        var saved = library.save(null, "  回应  ", sequence);
        String source = Files.readString(saved.file());
        check(source.contains("\"version\": 1") && !source.contains("\"timing\""), "Untimed motion changed format");
        poses.delete(poses.save(pose, "已修改", ONCE, 0, Pose.EMPTY));
        var opened = library.load().getFirst();
        check(opened.name().equals("回应") && opened.sequence().same(sequence), "Lost a snapshot or timing");
        var v1 = library.save(opened, opened.name(), opened.sequence());
        check(Files.readString(v1.file()).equals(source), "Unstable serialization");

        // 只给第二段设置窗口，再清除，必须逐字节恢复原文件。 / Time only the second segment, then restore v1 exactly.
        var keys = new ArrayList<>(sequence.keys());
        keys.set(1, keys.get(1).timed(PartTiming.LEAD));
        var timed = new MotionSequence(keys, sequence.loop());
        var upgraded = library.save(v1, v1.name(), timed);
        String v2 = Files.readString(upgraded.file());
        check(v2.contains("\"version\": 2") && v2.contains("\"timing\"") && !v2.contains("\"TAIL\""),
                "Missing timing or default windows serialized");
        var reopened = library.load().getFirst();
        check(reopened.sequence().same(timed), "Lost timing on a hold segment");
        var resaved = library.save(reopened, reopened.name(), reopened.sequence());
        check(Files.readString(resaved.file()).equals(v2), "Unstable v2 serialization");
        var stable = library.save(resaved, resaved.name(), sequence);
        check(Files.readString(stable.file()).equals(source), "Clearing timing did not restore v1");

        reject(() -> library.save(stable, "回应", MotionSequence.EMPTY));
        reject(() -> library.save(null, "回应", sequence));
        reject(() -> library.save(null, "../outside", sequence));
        reject(() -> library.save(stable, "回应", new MotionSequence(List.of(
                new Key(0, "越界", new Frame(LOOP, sampler.frames(LOOP), manual), Ease.SMOOTH)), false)));
        check(Files.readString(stable.file()).equals(source), "Rejected save touched the file");

        var renamed = library.save(stable, "应答", sequence);
        var copy = library.save(null, "回应", sequence);
        check(renamed.file().equals(stable.file()) && !copy.file().equals(stable.file()), "Rename or copy overwrote a file");
        library.delete(copy);

        // 外部只改了排版，刷新列表也不能重置已打开动作的版本。 / Even a formatting edit must survive a shelf refresh.
        String external = Files.readString(renamed.file()) + "\n";
        Files.writeString(renamed.file(), external);
        var fresh = library.load().getFirst();
        reject(() -> library.save(renamed, "覆盖", sequence));
        reject(() -> library.delete(renamed));
        check(Files.readString(fresh.file()).equals(external), "External change lost");
        library.delete(fresh);
        check(library.load().isEmpty(), "Delete left a motion behind");
    }

    private static void timingFiles(Path dir, StarryNightSampler sampler) throws IOException {
        var library = new MotionLibrary(dir, sampler);
        // 根字段和部位顺序均可变化。 / Neither root field order nor part order is significant.
        String field = "\"timing\":{\"HEAD\":[12,90],\"GAZE\":[0,55]},";
        String valid = """
                {"keys":[
                  {%s"at":0,"name":"倾听","ease":"LINEAR",
                   "clip":"dialogue.listen","frame":2,"folding":false,"channels":{}},
                  {"at":8,"name":"点头","ease":"SMOOTH",
                   "clip":"reaction.correct","frame":3,"folding":false,"channels":{}}
                ],"name":"示例","fps":24,"loop":true,"version":2}
                """.formatted(field);
        Path file = Files.writeString(dir.resolve("timing.json"), valid);
        var keys = library.load().getFirst().sequence().keys();
        check(keys.getFirst().timing().equals(PartTiming.NONE.with(Part.GAZE, 0, 55).with(Part.HEAD, 12, 90))
                && keys.getLast().timing().isDefault(), "Timed key order or defaults changed");
        for (String invalid : List.of(valid.replace("\"version\":2", "\"version\":1"),
                valid.replace("\"version\":2", "\"version\":3"), valid.replace(field, ""),
                valid.replace(field, field + field), valid.replace(field, "\"timing\":{},"),
                valid.replace(field, "\"timing\":null,"), valid.replace(field, "\"timing\":[],"),
                valid.replace(field, "\"timing\":{\"GAZE\":[0,100]},"),
                valid.replace("\"at\":8", field + "\"at\":8"),
                valid.replace("HEAD", "UNKNOWN"), valid.replace("HEAD", "GAZE"))) {
            rejectFile(library, file, invalid);
        }
        for (String pair : List.of("null", "{}", "[]", "[12]", "[12,90,99]", "[\"12\",90]", "[12,false]",
                "[12,90.000000000001]", "[-1,90]", "[12,101]", "[90,90]", "[90,12]")) {
            rejectFile(library, file, valid.replace("[12,90]", pair));
        }
    }

    private static void rejectFile(MotionLibrary library, Path file, String invalid) throws IOException {
        Files.writeString(file, invalid);
        check(library.load().isEmpty() && library.warnings().size() == 1, "Invalid motion accepted: " + invalid);
        check(Files.readString(file).equals(invalid), "Rewrote invalid motion");
    }

    private static void invalidFiles(Path dir, StarryNightSampler sampler) throws IOException {
        var library = new MotionLibrary(dir, sampler);
        String key = """
                {"at":0,"name":"倾听","ease":"LINEAR","clip":"dialogue.listen","frame":2,
                 "folding":false,"channels":{"JAW_OPEN":0.5}}
                """;
        String root = """
                {"version":1,"name":"示例","fps":24,"loop":true,"keys":[%s]}
                """;
        String valid = root.formatted(key);
        var file = Files.writeString(dir.resolve("bad.json"), valid);
        check(library.load().size() == 1, "A single key must be valid");
        for (String invalid : List.of("{", valid + "{}", root.formatted(""), root.formatted(key + "," + key),
                root.formatted(key + "," + key.replace("at\":0", "at\":8") + "," + key.replace("at\":0", "at\":7")),
                valid.replace("version\":1", "version\":2"), valid.replace("fps\":24", "fps\":25"),
                valid.replace("true", "\"true\""), valid.replace("true", "true,\"loop\":true"),
                valid.replace("true", "true,\"future\":1"), valid.replace("at\":0", "at\":1"),
                valid.replace("at\":0", "at\":0.1"), valid.replace("at\":0", "at\":0,\"at\":0"),
                root.formatted(key + "," + key.replace("at\":0", "at\":" + (MotionSequence.MAX_FRAME + 1))),
                valid.replace("LINEAR", "RANDOM"), valid.replace("dialogue.listen", "unknown"),
                valid.replace("frame\":2", "frame\":-1"), valid.replace("folding", "other"),
                valid.replace("0.5", "\"0.5\""), valid.replace("0.5", "1.000000000001"),
                valid.replace("0.5", "0,\"JAW_OPEN\":0"), valid.replace("JAW_OPEN", "UNKNOWN"))) {
            rejectFile(library, file, invalid);
        }
        Files.write(file, new byte[]{(byte) 0xff});
        check(library.load().isEmpty() && library.warnings().getFirst().contains("UTF-8"), "Invalid UTF-8 accepted");
        Files.writeString(file, valid);
        check(library.load().size() == 1 && library.warnings().isEmpty(), "Warnings survived a successful refresh");
    }

    private static void limits(Path dir, StarryNightSampler sampler) throws IOException {
        var library = new MotionLibrary(dir, sampler);
        var all = Pose.builder();
        for (Channel channel : Channel.values()) all.set(channel, channel.max);
        var frame = new Frame(LOOP, 0, all.build());
        var keys = new ArrayList<Key>();
        for (int i = 0; i < MotionSequence.MAX_KEYS; i++) {
            int at = i + 1 == MotionSequence.MAX_KEYS ? MotionSequence.MAX_FRAME : i;
            var timing = at == MotionSequence.MAX_FRAME ? PartTiming.NONE : PartTiming.FOLLOW;
            keys.add(new Key(at, "展翼", frame, Ease.SMOOTH, timing));
        }
        var longest = new MotionSequence(keys, false);
        var saved = library.save(null, "长动作", longest);
        check(library.load().getFirst().sequence().same(longest), "Could not reopen a full timeline");
        String full = Files.readString(saved.file());
        int end = full.lastIndexOf(']');
        Files.writeString(saved.file(), full.substring(0, end) + ",{}" + full.substring(end));
        check(library.load().isEmpty() && library.warnings().getFirst().contains(String.valueOf(MotionSequence.MAX_KEYS)),
                "Parser continued past the key limit");
    }

    @FunctionalInterface
    private interface Action { void run() throws IOException; }

    private static void reject(Action action) {
        try {
            action.run();
            throw new AssertionError("Expected rejection");
        } catch (IOException e) {
            check(e.getMessage() != null && !e.getMessage().isBlank(), "Missing error message");
        }
    }

    private static void check(boolean ok, String message) { if (!ok) throw new AssertionError(message); }
}
