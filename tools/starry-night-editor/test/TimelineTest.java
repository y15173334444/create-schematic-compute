package io.github.y15173334444.create_schematic_compute.client.editor;

import java.awt.Component;
import java.awt.Container;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import javax.swing.AbstractButton;
import javax.swing.SwingUtilities;

import io.github.y15173334444.create_schematic_compute.client.editor.MotionSequence.Ease;
import io.github.y15173334444.create_schematic_compute.client.editor.PartTiming.Part;
import io.github.y15173334444.create_schematic_compute.client.editor.PoseSession.Frame;
import io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Pose;

import static io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Channel.*;

/** 文档编辑与独立窗口回归。写入只发生在临时库。 / Verify edits and rendered playback using scratch libraries. */
public final class TimelineTest {
    private static final PoseLibrary.Entry A = new PoseLibrary.Entry(null,"倾听","dialogue.listen",24,
            Pose.builder().set(JAW_OPEN,0).build());
    private static final PoseLibrary.Entry B = new PoseLibrary.Entry(null,"点头","reaction.correct",13,
            Pose.builder().set(HEAD_PITCH,8.8f).blink(.78f).build());

    public static void main(String[] args) throws Exception {
        editing();
        timing();
        if (Arrays.asList(args).contains("--window")) {
            Path root = Files.createTempDirectory("editor-motion-");
            try {
                prepare(root);
                SwingUtilities.invokeAndWait(() -> {
                    try { window(root); }
                    catch (IOException ex) { throw new AssertionError(ex); }
                });
            } finally {
                try (var files = Files.walk(root)) {
                    for (var path : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
                }
            }
        }
        System.out.println("PASS TimelineTest " + Arrays.toString(args));
    }

    private static void editing() {
        var m = new MotionSession();
        m.add(A,false);
        m.add(B,false);
        m.add(A,false);
        assert m.sequence().last() == 24 && m.keys().size() == 3;
        m.seek(12);
        m.begin();
        m.move(1,0);
        assert m.cursor() == 1;
        m.move(1,99);
        assert m.cursor() == 23;
        m.move(1,15);
        m.finish();
        m.undo();
        assert m.cursor() == 12 && m.key().name().equals("点头");
        m.seek(3);
        m.redo();
        assert m.cursor() == 15;
        m.undo();
        m.seek(3);
        assert m.sequence().sample(3).weight() == .15625f;
        m.ease(Ease.LINEAR);
        assert m.sequence().sample(3).weight() == .25f;
        m.ease(Ease.HOLD);
        assert m.sequence().sample(11).left().pose() == A.pose();
        assert m.sequence().sample(11).weight() == 0;
        assert m.sequence().sample(12).left().pose() == B.pose();
        m.add(B,true);
        assert m.cursor() == 3 && m.key().ease() == Ease.HOLD;
        try { m.add(A,true); throw new AssertionError("Occupied key overwritten"); }
        catch (IllegalArgumentException expected) { assert m.key().frame().pose() == B.pose(); }
        m.substitute(A);
        m.edit(CREST,.4f,null);
        assert !A.pose().has(CREST) && !m.keys().getFirst().frame().pose().has(CREST);
        m.seek(0);
        m.remove();
        assert m.sequence().last() == 21 && m.key().at() == 0 && m.current().pose().has(CREST);
        m.undo();
        assert m.sequence().last() == 24 && !m.current().pose().has(CREST);
        assert !m.advance(25) && m.cursor() == 24;
        m.toggleLoop();
        m.saved(new MotionLibrary.Entry(null,"测试",m.sequence()));
        assert m.advance(24) && m.cursor() == 0 && !m.dirty();
        m.adjacent(1);
        assert m.cursor() == 3 && !m.dirty();
        m.seek(22);
        m.adjacent(-1);
        assert m.cursor() == 12;
        m.seek(24);
        m.substitute(B);
        assert m.advance(24) && m.cursor() == 24 && m.dirty();
        assert m.advance(25) && m.cursor() == 0;
        m.undo();
        assert !m.dirty();
        m.seek(37);
        m.add(B,true);
        assert m.sequence().last() == 37;
        m.move(0,10);
        assert m.keys().getFirst().at() == 0;
    }

    // 时间窗口随间隔缩放。插入、替换、修改姿势及撤销均不应抹掉原有节奏。
    // Retime windows with the segment. Editing poses and undoing changes must preserve their rhythm.
    private static void timing() {
        var m = new MotionSession();
        m.add(A,false);
        m.add(B,false);
        m.seek(0);
        var spans = PartTiming.NONE.with(Part.GAZE,0,50).with(Part.HEAD,25,75).with(Part.CREST,50,100);
        m.timing(spans);
        var s = m.sequence();
        assert s.sample(0).left().pose() == A.pose() && s.sample(12).left().pose() == B.pose();
        assert s.sample(3).weight(Part.GAZE) == .5f && s.sample(3).weight(Part.HEAD) == 0;
        assert s.sample(6).weight(Part.HEAD) == .5f && s.sample(6).weight(Part.CREST) == 0;
        assert s.sample(9).weight(Part.HEAD) == 1 && s.sample(9).weight(Part.CREST) == .5f;
        assert s.sample(3).original().weight(Part.GAZE) == .15625f;
        m.move(1,24);
        for (int i = 0; i <= 12; i++) for (var part : Part.values())
            assert s.sample(i).weight(part) == m.sequence().sample(i*2).weight(part);
        m.seek(4);
        m.ease(Ease.HOLD);
        for (var part : Part.values()) assert m.sequence().sample(23).weight(part) == 0;
        m.ease(Ease.LINEAR);
        assert m.sequence().sample(3).weight(Part.GAZE) == .25f;
        m.add(B,true);
        assert m.key().timing().equals(spans) && m.keys().getFirst().timing().equals(spans);
        m.substitute(A);
        m.edit(CREST,.4f,null);
        assert m.key().timing().equals(spans);
        m.remove();
        m.seek(24);
        m.remove();
        assert !m.sequence().hasTiming();
        m.undo();
        assert m.keys().getFirst().timing().equals(spans);
        assert !spans.with(Part.HEAD,0,100).windows().containsKey(Part.HEAD);
        for (int i = 1; i < 100; i++) {
            assert new PartTiming.Span(0,i).progress(i/100f) == 1;
            assert new PartTiming.Span(i,100).progress(i/100f) == 0;
        }
    }

    private static void prepare(Path root) throws IOException {
        try (var in = StarryNightEditor.resource("starry_night.bin")) {
            var sampler = new StarryNightSampler(in);
            var poses = new PoseLibrary(root.resolve("poses"),sampler);
            for (var p : List.of(A,B)) poses.save(null,p.name(),p.clip(),p.frame(),p.pose());
            var library = new MotionLibrary(root.resolve("motions"),sampler);
            library.save(null,"回应",new MotionSequence(List.of(new MotionSequence.Key(0,A.name(),
                    new Frame(A.clip(),A.frame(),A.pose()),Ease.SMOOTH)),false));
        }
    }

    private static StarryNightEditor open(Path root) throws IOException {
        var w = new StarryNightEditor(root.resolve("poses"),root.resolve("motions"));
        w.setSize(1080,670);
        w.setVisible(true);
        return w;
    }

    private static void window(Path root) throws IOException {
        StarryNightEditor.theme();
        int[] snapshots;
        var w = open(root);
        try {
            button(w,"pose.点头").doClick(0);
            button(w,"pose.倾听").doClick(0);
            w.validate();
            var track = (KeyframeTrack)find(w,"timeline");
            drag(track,track.xAt(12),track.xAt(16),track.keyY());
            assert button(w,"interval").getText().equals("间隔 16 帧");
            button(w,"undo").doClick(0);
            assert button(w,"interval").getText().equals("间隔 12 帧");
            button(w,"redo").doClick(0);
            assert button(w,"interval").getText().equals("间隔 16 帧");
            button(w,"ease.LINEAR").doClick(0);
            button(w,"loop").doClick(0);
            drag(track,track.xAt(8),track.xAt(8),10);
            button(w,"insert").doClick(0);
            button(w,"pose.倾听").doClick(0);
            w.validate();
            var slider = find(w,"HEAD_ROLL");
            drag(slider,10,slider.getWidth()-1,10);
            assert button(w,"value.HEAD_ROLL").getText().equals("22.0°");
            button(w,"tab.poses").doClick(0);
            assert button(w,"value.HEAD_ROLL").getText().equals("跟随");
            button(w,"tab.motion").doClick(0);
            assert button(w,"value.HEAD_ROLL").getText().equals("22.0°");
            button(w,"remove.key").doClick(0);
            button(w,"undo").doClick(0);
            checkTimingPanel(w,track);
            button(w,"save").doClick(0);
            snapshots = frames(w);
        } finally { w.dispose(); }

        // 删除临时的来源姿势，重开后比较 0–24 帧全部视口像素。
        // Remove the scratch pose sources and compare every viewport frame after reopening.
        try (var files = Files.list(root.resolve("poses"))) {
            for (var file : files.toList()) Files.delete(file);
        }
        var reopened = open(root);
        try {
            assert button(reopened,"loop").isSelected();
            assert button(reopened,"inspector.timing").isSelected();
            assert button(reopened,"compare").isEnabled();
            assert Arrays.equals(snapshots,frames(reopened)) : "Frame mismatch after reopening";
            var track = (KeyframeTrack)find(reopened,"timeline");
            drag(track,track.xAt(16),track.xAt(16),10);
            assert button(reopened,"ease.LINEAR").isSelected();
            assert button(reopened,"interval").getText().equals("间隔 8 帧");
            assert !button(reopened,"undo").isEnabled() : "Scrubbing should not edit the motion";
        } finally { reopened.dispose(); }
    }

    private static void checkTimingPanel(StarryNightEditor w, KeyframeTrack track) {
        drag(track,track.xAt(0),track.xAt(0),10);
        button(w,"inspector.timing").doClick(0);
        button(w,"timing.follow").doClick(0);
        w.validate();
        assert button(w,"motion.frame").getText().equals("4 / 24 帧");
        var lane = find(w,"timing.HEAD");
        assert lane.isShowing() && lane.isEnabled() && lane.getHeight() >= 20;
        assert find(w,"timing.TAIL").isShowing();
        var original = frames(w);
        button(w,"compare").doClick(0);
        var uniform = frames(w);
        assert original[0] == uniform[0] && original[8] == uniform[8];
        assert original[3] != uniform[3] && original[12] == uniform[12];
        button(w,"compare").doClick(0);
        button(w,"timing.prev").doClick(0);
        button(w,"timing.prev").doClick(0);
        assert button(w,"motion.frame").getText().equals("8 / 24 帧");
        button(w,"timing.prev").doClick(0);
        assert button(w,"timing.follow").isSelected();
        drag(lane,80,130,lane.getHeight()/2);
        assert !button(w,"timing.follow").isSelected();
        button(w,"undo").doClick(0);
        assert button(w,"timing.follow").isSelected();
        button(w,"redo").doClick(0);
        assert !button(w,"timing.follow").isSelected();
        button(w,"timing.next").doClick(0);
        button(w,"timing.lead").doClick(0);
        assert button(w,"timing.lead").isSelected();
        button(w,"ease.HOLD").doClick(0);
        assert !lane.isEnabled();
        button(w,"ease.SMOOTH").doClick(0);
        assert lane.isEnabled() && button(w,"timing.lead").isSelected();
        button(w,"timing.reset").doClick(0);
        assert !button(w,"timing.lead").isSelected();
        button(w,"undo").doClick(0);
        assert button(w,"timing.lead").isSelected();
    }

    private static int[] frames(StarryNightEditor w) {
        w.validate();
        var track = (KeyframeTrack)find(w,"timeline");
        var viewport = (DragonViewport)find(w,"viewport");
        var image = new BufferedImage(viewport.getWidth(),viewport.getHeight(),BufferedImage.TYPE_INT_RGB);
        var hashes = new int[25];
        for (int i=0; i<hashes.length; i++) {
            drag(track,track.xAt(i),track.xAt(i),10);
            w.validate();
            var g = image.createGraphics();
            // 仅对照真实画面，排除视口上方会变字的对比按钮。
            // Exclude the overlay button whose caption changes in comparison mode.
            viewport.paintComponent(g);
            g.dispose();
            hashes[i] = Arrays.hashCode(((DataBufferInt)image.getRaster().getDataBuffer()).getData());
        }
        assert hashes[0] == hashes[24] && hashes[0] != hashes[4] && hashes[4] != hashes[8];
        return hashes;
    }

    private static void drag(Component c, int start, int end, int y) {
        for (int id : new int[]{MouseEvent.MOUSE_PRESSED,MouseEvent.MOUSE_DRAGGED,MouseEvent.MOUSE_RELEASED}) {
            int x = id == MouseEvent.MOUSE_PRESSED ? start : end;
            c.dispatchEvent(new MouseEvent(c,id,System.currentTimeMillis(),MouseEvent.BUTTON1_DOWN_MASK,
                    x,y,1,false,MouseEvent.BUTTON1));
        }
    }

    private static AbstractButton button(Component c,String name) { return (AbstractButton)find(c,name); }

    private static Component find(Component c,String name) {
        if (name.equals(c.getName())) return c;
        if (c instanceof Container parent) for (var child : parent.getComponents()) {
            var match = find(child,name);
            if (match != null) return match;
        }
        return null;
    }
}
