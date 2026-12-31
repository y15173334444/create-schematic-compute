package io.github.y15173334444.create_schematic_compute.client.editor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import io.github.y15173334444.create_schematic_compute.client.editor.MotionSequence.Ease;
import io.github.y15173334444.create_schematic_compute.client.editor.MotionSequence.Key;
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

        Path parent = Files.createDirectories(Path.of(".tmp-verify/v33-io"));
        Path work = Files.createTempDirectory(parent, "library-");
        try {
            roundTrip(work, sampler);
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
        poses.delete(poses.save(pose, "已修改", ONCE, 0, Pose.EMPTY));
        var opened = library.load().getFirst();
        check(opened.name().equals("回应") && opened.sequence().same(sequence), "Lost a snapshot or timing");
        var stable = library.save(opened, opened.name(), opened.sequence());
        check(Files.readString(stable.file()).equals(source), "Unstable serialization");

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
            Files.writeString(file, invalid);
            check(library.load().isEmpty() && library.warnings().size() == 1, "Invalid motion accepted: " + invalid);
            check(Files.readString(file).equals(invalid), "Rewrote invalid motion");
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
            keys.add(new Key(at, "展翼", frame, Ease.SMOOTH));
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
