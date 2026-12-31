package io.github.y15173334444.create_schematic_compute.client.editor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;

import io.github.y15173334444.create_schematic_compute.client.editor.PoseLibrary.Entry;
import io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Channel;
import io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Pose;

import static io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Channel.*;

/** 直接运行 main，示例只读，所有写入均在临时目录。 / Standalone test. Never edit the project examples. */
public final class PoseLibraryTest {
    private static final String LOOP = "dialogue.listen", ONCE = "reaction.correct";

    public static void main(String[] args) throws IOException {
        Path binary = Path.of(args.length > 0 ? args[0] : "build/generated/tutorial/starry_night.bin");
        Path examples = Path.of(args.length > 1 ? args[1] : "assets-src/starry_night/poses");
        StarryNightSampler sampler;
        try (var input = Files.newInputStream(binary)) {
            sampler = new StarryNightSampler(input);
        }
        check(Files.isDirectory(examples), "Missing project pose directory");
        var library = new PoseLibrary(examples, sampler);
        List<Entry> samples = library.load();
        check(library.warnings().isEmpty(), library.warnings().toString());
        for (var entry : samples) {
            sampler.controls().setPose(entry.pose());
            sampler.sample(entry.clip(), entry.frame() / 24.0);
        }

        Path work = Files.createDirectories(Path.of(".tmp-verify/v32-library"));
        Path temp = Files.createTempDirectory(work, "library-");
        try {
            roundTrip(new PoseLibrary(temp.resolve("poses"), sampler), sampler);
            invalidFiles(temp.resolve("invalid"), sampler);
            externalChanges(temp, sampler);
        } finally {
            try (var files = Files.walk(temp)) {
                for (Path path : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
        System.out.println("PASS PoseLibraryTest, " + samples.size() + " project poses sampled");
    }

    private static void roundTrip(PoseLibrary library, StarryNightSampler sampler) throws IOException {
        int loopEnd = sampler.frames(LOOP), end = sampler.frames(ONCE);
        Pose pose = Pose.builder().set(WING_RIGHT, .62f).set(JAW_OPEN, 0).set(LOOK_X, -0.0f).folding(true).build();
        Entry first = library.save(null, "  点头  ", LOOP, loopEnd - 1, pose);
        Entry opened = library.load().getFirst();
        check(opened.name().equals("点头") && opened.clip().equals(LOOP) && opened.frame() == loopEnd - 1,
                "Clip position changed");
        check(opened.pose().folding() && opened.pose().has(JAW_OPEN) && !opened.pose().has(WING_LEFT)
                && opened.pose().channels().equals(pose.channels()), "Lost explicit zero, folding or inheritance");
        String source = Files.readString(first.file());
        Entry saved = library.save(opened, opened.name(), opened.clip(), opened.frame(), opened.pose());
        check(source.equals(Files.readString(saved.file())), "Unstable serialization");
        reject(() -> library.save(saved, "点头", LOOP, loopEnd, pose));
        reject(() -> library.save(saved, "点头", ONCE, end + 1, pose));
        reject(() -> library.save(saved, "点头", ONCE, -1, pose));
        reject(() -> library.save(saved, "点头", "unknown", 0, pose));
        for (var invalid : List.of("", "   ", "../outside", "..\\outside", "点头"))
            reject(() -> library.save(null, invalid, ONCE, 0, pose));
        check(source.equals(Files.readString(saved.file())), "Rejected save changed the original");

        var all = Pose.builder();
        for (Channel channel : Channel.values()) all.set(channel, channel.ordinal() % 2 == 0 ? channel.max : channel.min);
        Pose bounds = all.build();
        Entry renamed = library.save(saved, "眨眼", ONCE, end, bounds);
        check(renamed.file().equals(saved.file()) && library.load().getFirst().pose().channels().equals(bounds.channels()),
                "Rename moved the file or changed a channel bound");
        Entry copy = library.save(null, "点头", ONCE, end, Pose.EMPTY);
        check(!copy.file().equals(renamed.file()) && library.load().size() == 2, "Save as overwrote a file");
        reject(() -> library.save(renamed, "点头", ONCE, end, pose));
        library.delete(renamed);
        library.delete(copy);
        check(library.load().isEmpty(), "Delete left a pose behind");
    }

    private static void invalidFiles(Path dir, StarryNightSampler sampler) throws IOException {
        var library = new PoseLibrary(dir, sampler);
        Entry original = library.save(null, "原稿", ONCE, 0, Pose.EMPTY);
        String valid = """
                {"version":1,"name":"其他","clip":"dialogue.listen","frame":0,"folding":false,
                 "channels":{"LOOK_X":0.5}}
                """;
        Path bad = dir.resolve("z-broken.json");
        for (String source : List.of("{", valid + "{}", valid.replace("\"version\":1", "\"version\":2"),
                valid.replace("\"frame\":0", "\"frame\":0.1"), valid.replace("false", "\"false\""),
                valid.replace("0.5", "1.000000000001"), valid.replace("0.5", "-1.2"), valid.replace("0.5", "1e-80"),
                valid.replace("0.5", "\"0.5\""), valid.replace("0.5", "NaN"),
                valid.replace("LOOK_X", "UNKNOWN"), valid.replace("0.5", "0,\"LOOK_X\":1"),
                valid.replace("\"frame\":0", "\"frame\":0,\"frame\":1"), valid.replace("其他", "原稿"))) {
            Files.writeString(bad, source);
            check(library.load().size() == 1 && library.warnings().size() == 1, "Expected one warning for " + source);
            check(Files.readString(bad).equals(source), "Invalid file rewritten");
        }
        reject(() -> library.save(original, original.name(), LOOP, 0, Pose.EMPTY));
        Files.write(bad, new byte[]{(byte) 0xff});
        check(library.load().size() == 1 && library.warnings().getFirst().contains("UTF-8"), "Invalid text accepted");
        Files.delete(bad);
        check(library.load().getFirst().file().equals(original.file()) && library.warnings().isEmpty(),
                "A stale warning survived refresh");
    }

    private static void externalChanges(Path temp, StarryNightSampler sampler) throws IOException {
        Path dir = temp.resolve("shared");
        var library = new PoseLibrary(dir, sampler);
        Entry entry = library.save(null, "共享", ONCE, 0, Pose.EMPTY);
        String original = Files.readString(entry.file());
        String external = original.replace("共享", "他人修改");
        Files.writeString(entry.file(), external);
        Entry fresh = library.load().getFirst();
        reject(() -> library.save(entry, "覆盖", LOOP, 0, Pose.EMPTY));
        reject(() -> library.delete(entry));
        check(external.equals(Files.readString(entry.file())), "External edit lost");

        Path outside = Files.writeString(temp.resolve("outside.json"), external);
        Entry forged = new Entry(outside, fresh.name(), fresh.clip(), fresh.frame(), fresh.pose());
        reject(() -> library.delete(forged));
        reject(() -> library.save(forged, "伪造", LOOP, 0, Pose.EMPTY));
        Files.delete(fresh.file());
        reject(() -> library.save(fresh, "已移走", LOOP, 0, Pose.EMPTY));
        try {
            Files.createSymbolicLink(fresh.file(), outside.toAbsolutePath());
        } catch (UnsupportedOperationException | IOException e) {
            // Windows 可能没有符号链接权限。 / Windows may require additional symlink privileges.
            System.out.println("Symlink check unavailable: " + e.getMessage());
            return;
        }
        check(library.load().isEmpty() && !library.warnings().isEmpty(), "Symlink followed");
        reject(() -> library.save(fresh, "链接", LOOP, 0, Pose.EMPTY));
        reject(() -> library.delete(fresh));
        check(Files.isSymbolicLink(fresh.file()) && Files.readString(outside).equals(external), "Link target changed");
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

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
