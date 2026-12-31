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
            assert Arrays.equals(snapshots,frames(reopened)) : "Frame mismatch after reopening";
            var track = (KeyframeTrack)find(reopened,"timeline");
            drag(track,track.xAt(16),track.xAt(16),10);
            assert button(reopened,"ease.LINEAR").isSelected();
            assert button(reopened,"interval").getText().equals("间隔 8 帧");
            assert !button(reopened,"undo").isEnabled() : "Scrubbing should not edit the motion";
        } finally { reopened.dispose(); }
    }

    private static int[] frames(StarryNightEditor w) {
        w.validate();
        var track = (KeyframeTrack)find(w,"timeline");
        var viewport = find(w,"viewport");
        var image = new BufferedImage(viewport.getWidth(),viewport.getHeight(),BufferedImage.TYPE_INT_RGB);
        var hashes = new int[25];
        for (int i=0; i<hashes.length; i++) {
            drag(track,track.xAt(i),track.xAt(i),10);
            w.validate();
            var g = image.createGraphics();
            viewport.printAll(g);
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
