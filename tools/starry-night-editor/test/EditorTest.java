package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Channel;
import io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Pose;

import java.awt.*;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Comparator;
import javax.swing.*;

import static io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Channel.*;

/** 独立回归检查。可选 --window 在临时库运行真实桌面窗口。 / Optional --window drives the app on a temporary library. */
public final class EditorTest {
    public static void main(String[] args) throws Exception {
        StarryNightSampler sampler;
        try (var stream = StarryNightEditor.resource("starry_night.bin")) {
            sampler = new StarryNightSampler(stream);
        }
        var s = new PoseSession(sampler);
        for (String clip : sampler.clips()) {
            s.clip(clip);
            check(!PlaybackPanel.title(clip).equals(clip),"Missing translation " + clip);
            s.begin();
            s.seek(-1);
            check(s.current().index() == 0,"Negative seek");
            check(s.advance(sampler.frames(clip)) == sampler.loop(clip),"Loop mode " + clip);
            check(s.current().index() == (sampler.loop(clip) ? 0 : sampler.frames(clip)),"Last frame");
            s.finish();
        }
        s.open(null);
        for (Channel c : Channel.values()) {
            s.begin();
            s.edit(c,c.min,null);
            s.edit(c,0f,null);
            s.edit(c,c.max,null);
            s.finish();
            check(s.dirty() && s.current().pose().channels().size() == 1,"Sparse gesture " + c);
            s.undo();
            check(!s.dirty() && !s.canUndo(),"Gesture undo " + c);
            s.redo();
            check(s.current().pose().value(c) == c.max,"Gesture redo " + c);
            s.undo();
        }
        s.edit(BLINK_RIGHT,.8f,BLINK_LEFT);
        check(s.current().pose().value(BLINK_LEFT) == .8f && !s.canRedo(),"Symmetry");
        s.edit(BLINK_RIGHT,null,BLINK_LEFT);
        check(!s.dirty(),"Release pair");
        s.edit(JAW_OPEN,0f,null);
        check(s.dirty(),"Explicit zero");
        s.folding(true);
        s.undo();
        check(!s.current().pose().folding() && s.current().pose().has(JAW_OPEN),"Undo fold");
        if (Arrays.asList(args).contains("--window")) {
            Path work = Files.createTempDirectory("starry-night-editor-test-");
            try {
                var library = new PoseLibrary(work,sampler);
                library.save(null,"试摆","dialogue.listen",22,Pose.builder().set(JAW_OPEN,0).build());
                SwingUtilities.invokeAndWait(() -> {
                    try {
                        StarryNightEditor.theme();
                        exercise(work);
                    } catch (IOException ex) { throw new RuntimeException(ex); }
                });
                var entry = library.load().getFirst();
                check(entry.clip().equals("dialogue.listen") && entry.frame() == 119,"Saved frame");
                check(entry.pose().channels().size() == 2 && entry.pose().value(HEAD_ROLL) == 22
                        && entry.pose().has(JAW_OPEN),"Saved overrides");
            } finally {
                try (var paths = Files.walk(work)) {
                    for (var path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
                }
            }
        }
        System.out.println("PASS EditorTest " + sampler.clips().size() + " clips, " + Channel.values().length
                + " channels " + Arrays.toString(args));
    }

    private static void exercise(Path library) throws IOException {
        var window = new StarryNightEditor(library);
        try {
            window.setSize(1080,670);
            window.setVisible(true);
            for (var key : Channel.values()) check(find(window,key.name()).getWidth() > 50,"Slider " + key);
            button(window,"view.FACE").doClick(0);
            var view = find(window,"viewport");
            var head = render(view);
            drag(find(window,"HEAD_ROLL"));
            check(!Arrays.equals(head,render(view)),"Slider changed no pixels");
            button(window,"undo").doClick(0);
            check(Arrays.equals(head,render(view)),"Undo preview mismatch");
            button(window,"redo").doClick(0);
            drag(find(window,"ruler"));
            button(window,"save").doClick(0);
        } finally {
            window.dispose();
        }
        var again = new StarryNightEditor(library);
        try {
            again.setVisible(true);
            check(button(again,"value.HEAD_ROLL").getText().equals("22.0°"),"Reopen edit");
            check(button(again,"value.BLINK_LEFT").getText().equals("跟随"),"Inherited channel");
            check(button(again,"value.JAW_OPEN").getText().equals("0%"),"Zero channel");
            check(button(again,"frame").getText().equals("119 / 119 帧"),"Restored cursor");
            button(again,"compare").doClick(0);
            check(button(again,"compare").isSelected(),"Compare mode");
            button(again,"reset.HEAD_ROLL").doClick(0);
            check(!button(again,"compare").isSelected(),"Return to preview on edit");
            button(again,"undo").doClick(0);
            button(again,"new").doClick(0);
            check(button(again,"clips").getText().equals("日常待机"),"New pose");
        } finally {
            again.dispose();
        }
    }

    private static void drag(Component c) {
        for (int id : new int[]{MouseEvent.MOUSE_PRESSED,MouseEvent.MOUSE_DRAGGED,MouseEvent.MOUSE_RELEASED}) {
            int x = id == MouseEvent.MOUSE_PRESSED ? 20 : c.getWidth()-1;
            c.dispatchEvent(new MouseEvent(c,id,System.currentTimeMillis(),MouseEvent.BUTTON1_DOWN_MASK,
                    x,10,1,false,MouseEvent.BUTTON1));
        }
    }

    private static int[] render(Component component) {
        int width = component.getWidth(), height = component.getHeight();
        var image = new BufferedImage(width,height,BufferedImage.TYPE_INT_RGB);
        var g = image.createGraphics();
        component.printAll(g);
        g.dispose();
        return image.getRGB(0,0,width,height,null,0,width);
    }

    private static AbstractButton button(Component parent, String name) {
        return (AbstractButton)find(parent,name);
    }

    private static Component find(Component parent, String name) {
        if (name.equals(parent.getName())) return parent;
        if (parent instanceof Container c) {
            for (Component child : c.getComponents()) {
                var result = find(child,name);
                if (result != null) return result;
            }
        }
        return null;
    }

    private static void check(boolean ok, String message) { if (!ok) throw new AssertionError(message); }
}
