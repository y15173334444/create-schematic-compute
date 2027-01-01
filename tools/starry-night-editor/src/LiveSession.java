package io.github.y15173334444.create_schematic_compute.client.editor;

import java.util.function.Supplier;

import io.github.y15173334444.create_schematic_compute.client.editor.CameraFeed.State;
import io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Channel;
import static io.github.y15173334444.create_schematic_compute.client.editor.CameraFeed.State.*;

/** 只在预览线程推进一份直播时钟。离开本页后不保留采集数值。
 *  One preview clock owns the rig. Leaving the page discards all measurements. */
final class LiveSession {
    // 合成测试事件和系统进程共用消费端，测试不需要相机或权限。
    // The same consumer accepts a local process or a camera-free test stream.
    interface Input extends AutoCloseable {
        CameraFeed.Event poll();
        default FollowCheck check() { return null; }
        @Override void close();
    }

    static final int FRESH_MS = 180;
    private final StarryNightControls controls;
    private final FaceMapper mapper = new FaceMapper();
    private final Supplier<Input> start;
    final LivePresets presets = new LivePresets();
    private Input feed;
    private State state = OFF;
    private FaceMapper.Frame recent;
    private FollowCheck.Result result;
    FollowCheck.Result result() { return result; }
    private long previous, age, demoStart, received;
    private boolean mirror = true, usb;
    private float sensitivity = 1;

    LiveSession(StarryNightControls controls, Supplier<Input> start) {
        this.controls = controls;
        this.start = start;
    }

    void enter(long now) {
        previous = now;
        age = 0;
        controls.setPose(presets.pose());
    }

    void leave() {
        off();
        result = null;
        presets.reset();
        controls.reset();
    }

    void off() {
        if (feed != null) feed.close();
        feed = null;
        recent = null;
        usb = false;
        state = OFF;
        mapper.reset();
        controls.stopCapture();
    }

    void camera() {
        off();
        state = STARTING;
        feed = start.get();
    }

    void phone(Supplier<Input> connect) {
        off();
        usb = true;
        state = USB_STARTING;
        feed = connect.get();
    }

    boolean usb() { return usb; }

    void demo() {
        off();
        demoStart = age;
        state = DEMO;
    }

    State state() { return state; }
    boolean running() { return feed != null; }
    boolean hasGaze() { return recent != null && recent.hasGaze(); }
    double seconds() { return age/1000.0; }
    void mirror(boolean value) { mirror = value; }
    void sensitivity(float value) { sensitivity = Math.clamp(value,.5f,2f); }
    float value(Channel channel) { return controls.value(channel)*controls.weight(channel); }

    boolean calibrate(long now) {
        return state == TRACKING && recent != null && now-received <= FRESH_MS && mapper.calibrate(recent);
    }

    void tick(long now) {
        long delta = Math.max(0,now-previous);
        previous = now;
        age += delta;
        presets.tick(delta);
        controls.tick(delta);
        controls.setPose(presets.pose());
        if (state == DEMO) {
            apply(example(age-demoStart),now);
            return;
        }
        if (feed == null) return;
        var event = feed.poll();
        var check = feed.check();
        if (check != null) {
            var center = check.takeNeutral();
            if (center != null) mapper.useNeutral(center);
            if (check.result() != null) result = check.result();
        }
        if (event != null) {
            if (event.frame() != null) {
                if (now-event.received() <= FRESH_MS && apply(event.frame(),event.received())) state = TRACKING;
                else if (state != TRACKING) state = NOFACE;
            } else {
                state = event.state();
                recent = null;
                if (state.terminal()) {
                    feed.close();
                    feed = null;
                    mapper.reset();
                }
            }
        }
        // 缺帧时只推进控制器，不重放旧数据。180 ms 后开始向待机过渡。
        // Do not replay old values. The rig starts releasing to idle after 180 ms of silence.
        if (state == TRACKING && now-received > FRESH_MS) {
            recent = null;
            state = NOFACE;
        }
    }

    private boolean apply(FaceMapper.Frame frame, long when) {
        var pose = mapper.map(frame,mirror,sensitivity);
        if (pose == null || !controls.capture(pose,frame.millis(),frame.confidence())) return false;
        recent = frame;
        received = when;
        return true;
    }

    // 独立的合成数据源复用校准后的映射和控制链，无需启动原生助手。
    // Synthetic measurements run through the same mapping and rig without starting the helper.
    private static FaceMapper.Frame example(long ms) {
        double t = ms/1000.0;
        float blink = pulse(t%3.4,1.3,.14), wink = pulse(t%6.8,4.1,.24);
        float brow = pulse(t%4,2,.6);
        float speech = (.5f+.5f*(float)Math.cos(t*16))*pulse(t%4,2.1,1.25);
        return new FaceMapper.Frame(ms,1,
                (float)(7*Math.sin(t*2.1)+5*pulse(t%4,2.45,.4)),(float)(18*Math.sin(t*1.35)),
                (float)(10*Math.sin(t*.82)),(float)(.11*Math.sin(t*1.6)),(float)(.05*Math.sin(t*2)),
                .30f-.26f*Math.max(blink,wink),.30f-.26f*blink,.42f+.2f*brow,.42f+.18f*brow,.02f+.49f*speech);
    }

    private static float pulse(double time, double center, double width) {
        return (float)(.5+.5*Math.cos(Math.PI*Math.min(1,Math.abs(time-center)/width)));
    }
}
