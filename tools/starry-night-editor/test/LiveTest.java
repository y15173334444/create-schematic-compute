package io.github.y15173334444.create_schematic_compute.client.editor;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.awt.Component;
import java.awt.Container;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Comparator;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.*;

import static io.github.y15173334444.create_schematic_compute.client.editor.CameraFeed.State.*;
import static io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Channel.*;

/** 使用合成消息，任何测试路径都不会启动相机。 / Synthetic events only. No test starts a camera. */
public final class LiveTest {
    private static final String REST = " 1 0 0 0 0 0 .30 .30 .42 .42 .02";
    private static final String ACTIVE = " .9 5 8 3 - - .04 .30 .60 .42 .47";

    private static final class Fixture implements LiveSession.Input {
        CameraFeed.Event pending;
        final FollowCheck check = new FollowCheck();
        boolean closed;

        @Override public FollowCheck check() { return check; }
        void send(String line, long now) { pending = CameraFeed.parse(line,now); }
        @Override public CameraFeed.Event poll() {
            assert !closed;
            var result = pending;
            pending = null;
            return result;
        }
        @Override public void close() { closed = true; }
    }

    public static void main(String[] args) throws Exception {
        try (var in = StarryNightEditor.resource("starry_night.bin")) {
            tracking(new StarryNightSampler(in));
        }
        if (java.util.Arrays.asList(args).contains("--window")) window();
        System.out.println("PASS LiveTest (synthetic input)");
    }

    private static void tracking(StarryNightSampler sampler) {
        var input = new Fixture();
        var c = sampler.controls();
        var live = new LiveSession(c,() -> input);
        live.enter(0);
        live.tick(15_000);
        assert live.state() == OFF && !live.running();
        assert live.presets.current() == LivePresets.Mode.GREET;
        live.camera();
        input.send("STATUS requesting",15_005);
        live.tick(15_005);
        assert live.state() == REQUESTING;
        input.send("FACE 1" + REST,15_020);
        live.tick(15_020);
        assert live.calibrate(15_020);
        // 失去跟踪后，重获的第一帧保持待机，120 ms 后才完全交给真人。
        // Reacquisition starts at idle and fades to full tracking over 120 ms.
        input.send("FACE 3481" + ACTIVE,18_500);
        live.tick(18_500);
        assert c.weight(HEAD_YAW) == 0;
        input.send("FACE 3601" + ACTIVE,18_620);
        live.tick(18_620);
        assert c.weight(HEAD_YAW) == 1;
        assert live.state() == TRACKING && !live.hasGaze();
        assert c.value(HEAD_YAW) == -8 && c.value(BLINK_LEFT) == 1 && c.value(BLINK_RIGHT) == 0;
        assert c.value(JAW_OPEN) > .99f && c.value(WING_LEFT) == 1 && c.value(WING_RIGHT) == 1;

        // 正面相机旋转 180°，核对模型在画面中的左右，防止单眼镜像反转。
        // Check actual projected sides at front view so a wink cannot silently swap eyes.
        var stage = new TimedPose(sampler);
        stage.sampleLive(live.seconds());
        assert screenX(stage,sampler,"Iris_L") < screenX(stage,sampler,"Iris_R");
        var head = transform(stage,sampler,"Head");
        var jaw = head.invert(new Matrix4f()).mul(transform(stage,sampler,"Mandible"));
        assert Math.abs(Math.toDegrees(Math.atan2(jaw.m12(),jaw.m22()))+21) < .01;
        live.presets.select(LivePresets.Mode.SWAY);
        live.tick(18_620);
        stage.sampleLive(live.seconds());
        assert transform(stage,sampler,"Head").equals(head,0);
        input.send("STATUS multiple",18_800);
        live.tick(18_800);
        assert live.state() == MULTIPLE && c.weight(HEAD_PITCH) == 1;
        assert !live.calibrate(18_800);
        live.tick(18_960);
        assert Math.abs(c.weight(HEAD_PITCH)-.5f) < .0001;
        input.send("FACE 3610" + ACTIVE,18_700);
        live.tick(19_120);
        assert c.weight(HEAD_YAW) == 0 && c.weight(TAIL_YAW) == 1;
        live.mirror(false);
        input.send("FACE 4401" + ACTIVE,19_200);
        live.tick(19_200);
        live.tick(19_320);
        assert live.state() == TRACKING && c.weight(HEAD_YAW) == 1 && c.value(HEAD_YAW) == 8;
        assert c.value(BLINK_RIGHT) == 1;
        live.tick(19_385);
        assert live.state() == NOFACE;
        input.send("STATUS disconnected",19_400);
        live.tick(19_400);
        assert input.closed && !live.running() && live.state() == DISCONNECTED;
        live.tick(19_900);
        assert c.weight(HEAD_YAW) == 0;
        live.demo();
        for (int time=20_000; time<=21_000; time+=40) live.tick(time);
        assert live.state() == DEMO && c.weight(HEAD_YAW) == 1;
        live.leave();
        assert c.weight(HEAD_YAW) == 0 && c.weight(WING_LEFT) == 0;
        guidedCheck(live);
        for (String code : new String[]{"denied","restricted","missing","failed"}) {
            var stub = new Fixture();
            var retry = new LiveSession(c,() -> stub);
            retry.enter(0);
            retry.camera();
            stub.send("STATUS "+code,0);
            retry.tick(10);
            assert retry.state().terminal() && stub.closed && !retry.running();
            retry.leave();
        }
        assert CameraFeed.parse("FACE 1 NaN",0) == null && CameraFeed.parse("STATUS future",0) == null;
    }

    // 连接内的正脸均值只应用一次。手机停采后仍可查看汇总，切页后清除。
    // Consume a baseline once. Preserve a completed report through phone stop, clearing it on tab exit.
    private static void guidedCheck(LiveSession live) {
        var usb = new Fixture();
        live.enter(0);
        live.phone(() -> usb);
        for (int i=0; i<7; i++) {
            int t = i*50;
            usb.send("FACE " + t + " 1 0 6 0 0 0 .30 .30 .42 .42 .02",t);
            usb.check.sample(i<6 ? 0 : 1,1100+t,usb.pending,42,6,9);
            live.tick(t);
        }
        assert live.state() == TRACKING && live.value(HEAD_YAW) == 0;
        assert usb.check.takeNeutral() == null && live.result() == null;
        usb.check.finish();
        usb.pending = new CameraFeed.Event(USB_READY,null,320);
        live.tick(320);
        assert live.result() != null && live.state() == USB_READY;
        live.leave();
        assert usb.closed && live.result() == null;
    }

    private static Matrix4f transform(TimedPose stage, StarryNightSampler sampler, String name) {
        for (int i=0; i<sampler.boneCount(); i++)
            if (sampler.name(i).equals(name)) return stage.transform(i,new Matrix4f());
        throw new AssertionError(name);
    }

    private static float screenX(TimedPose stage, StarryNightSampler sampler, String name) {
        for (var cube : stage.cubes()) {
            if (!sampler.name(cube.bone()).equals(name)) continue;
            var p = new Vector3f();
            for (var corner : cube.corners()) p.add(corner);
            return -transform(stage,sampler,name).transformPosition(p.div(8)).x;
        }
        throw new AssertionError(name);
    }

    private static void window() throws Exception {
        var root = Files.createTempDirectory("live-test-");
        var count = new AtomicInteger();
        var feed = new Fixture();
        var phone = new Fixture();
        var attempts = new AtomicInteger();
        try {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    var w = new StarryNightEditor(root.resolve("poses"),root.resolve("motions"),true,() -> {
                        count.incrementAndGet();
                        feed.send("STATUS ready",System.nanoTime()/1_000_000);
                        return feed;
                    },() -> {
                        attempts.incrementAndGet();
                        phone.pending = new CameraFeed.Event(USB_READY,null,0);
                        return phone;
                    });
                    try {
                        w.setSize(1080,670);
                        w.setVisible(true);
                        click(w,"tab.live");
                        w.validate();
                        var state = (JLabel)find(w,"live.status");
                        assert state.isShowing() && state.getHeight() > 10 && state.getText().equals(OFF.label);
                        click(w,"live.demo");
                        click(w,"live.mode.GREET");
                        click(w,"live.view.WIDE");
                        assert state.getText().equals(DEMO.label);
                        var view = (DragonViewport)find(w,"live.viewport");
                        var target = new BufferedImage(view.getWidth(),view.getHeight(),BufferedImage.TYPE_INT_RGB);
                        var g = target.createGraphics();
                        view.paintComponent(g);
                        g.dispose();
                        assert count.get() == 0 && attempts.get() == 0;
                        click(w,"live.usb");
                        w.validate();
                        assert attempts.get() == 1 && count.get() == 0;
                        assert state.getText().equals(USB_READY.label);
                        var address = (JLabel)find(w,"live.detail");
                        assert address.isShowing() && address.getText().contains(UsbPage.ORIGIN);
                        assert address.getPreferredSize().width <= address.getWidth();
                        var report = find(w,"live.report");
                        assert !report.isShowing();
                        phone.check.sample(0,1000,new CameraFeed.Event(NOFACE,null,0),42,6,9);
                        phone.check.finish();
                        click(w,"live.mode.AUTO");
                        w.validate();
                        assert report.isShowing() && report.getWidth() > 60;
                        click(w,"tab.poses");
                        assert phone.closed;
                        click(w,"tab.live");
                        assert !report.isShowing() && state.getText().equals(OFF.label) && attempts.get() == 1;
                        click(w,"live.camera");
                        assert count.get() == 1 && state.getText().equals(READY.label);
                        click(w,"tab.motion");
                        assert feed.closed && find(w,"timeline").isShowing();
                        click(w,"tab.live");
                        assert count.get() == 1 && state.getText().equals(OFF.label);
                        click(w,"tab.poses");
                        assert find(w,"viewport").isShowing();
                    } finally { w.dispose(); }
                } catch (IOException ex) { throw new AssertionError(ex); }
            });
        } finally {
            try (var files = Files.walk(root)) {
                for (var file : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(file);
            }
        }
    }

    private static Component find(Component c, String id) {
        if (id.equals(c.getName())) return c;
        if (c instanceof Container parent) for (var child : parent.getComponents()) {
            var result = find(child,id);
            if (result != null) return result;
        }
        return null;
    }

    private static void click(Component w, String id) {
        var button = (AbstractButton)find(w,id);
        assert button.isShowing() && button.isEnabled() : id;
        button.doClick(0);
    }
}
