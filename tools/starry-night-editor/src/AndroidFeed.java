package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.editor.CameraFeed.Event;
import io.github.y15173334444.create_schematic_compute.client.editor.CameraFeed.State;

import java.io.BufferedReader;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static io.github.y15173334444.create_schematic_compute.client.editor.CameraFeed.State.*;

/** 仅用于安卓 USB 模式。连接、识别、释放映射都在界面线程外进行。
 *  Android USB mode only. Never run ADB or Vision on the UI thread. */
final class AndroidFeed implements LiveSession.Input {
    private final AtomicReference<Event> latest = new AtomicReference<>();
    private final CountDownLatch stop = new CountDownLatch(1);
    private final CountDownLatch released = new CountDownLatch(1);
    private volatile FollowCheck check;
    @Override public FollowCheck check() { return check; }

    AndroidFeed() {
        var hook = new Thread(this::onQuit,"StarryNight release USB");
        Runtime.getRuntime().addShutdownHook(hook);
        Thread.ofPlatform().daemon(true).name("StarryNight USB").start(() -> {
            try { run(); }
            catch (UsbBridge.Failure e) { signal(e.state); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            catch (IOException | RuntimeException e) { signal(USB_FAILED); }
            finally {
                released.countDown();
                try { Runtime.getRuntime().removeShutdownHook(hook); }
                catch (IllegalStateException ignored) { /* 退出中 / JVM shutdown */ }
            }
        });
    }

    private void onQuit() {
        close();
        try { released.await(5,TimeUnit.SECONDS); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    private void signal(State state) { receive(new Event(state,null,now())); }

    private synchronized void receive(Event event) {
        if (stop.getCount() == 0) return;
        latest.set(event);
        if (event.state().terminal()) stop.countDown();
    }

    @Override public Event poll() { return latest.getAndSet(null); }
    @Override public void close() { stop.countDown(); }
    private static long now() { return System.nanoTime()/1_000_000; }

    private void run() throws IOException, InterruptedException {
        UsbBridge bridge = null;
        try (var vision = new Analyzer(); var page = new UsbPage(vision,this::receive)) {
            if (stop.getCount() == 0) return;
            check = page.check;
            bridge = UsbBridge.open(page.port());
            signal(USB_READY);
            long checked = now(), lastFrame = 0;
            while (!stop.await(500,TimeUnit.MILLISECONDS)) {
                long time = now();
                if (!vision.healthy(time)) { signal(USB_FAILED); return; }
                // 连续帧本身可证明通道存活。只有空闲时才检查数据线与映射。
                // Incoming frames prove liveness. Check the cable and mapping only while idle.
                long post = page.lastPost();
                if (time - Math.max(post,checked) >= 2000) {
                    checked = time;
                    if (!bridge.connected()) { signal(DISCONNECTED); return; }
                    if (post > lastFrame && post == page.lastPost()) {
                        signal(USB_READY);
                        lastFrame = post;
                    }
                }
            }
        } finally {
            if (bridge != null) bridge.close();
        }
    }

    // 只开 JPEG 管道，不走 Mac 的摄像头或授权流程。每次写入只取一个结果。
    // JPEG input never starts a Mac camera session. Pair each write with exactly one result.
    static final class Analyzer implements UsbPage.Vision, AutoCloseable {
        private final Process process;
        private final DataOutputStream writer;
        private final BufferedReader reader;
        private volatile long pending;
        private boolean ready;

        Analyzer() throws IOException {
            process = new ProcessBuilder(CameraFeed.helper().toString(),"--jpeg")
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start();
            writer = new DataOutputStream(process.getOutputStream());
            reader = process.inputReader(StandardCharsets.UTF_8);
        }

        boolean healthy(long time) {
            long start = pending;
            return process.isAlive() && (start == 0 || time-start < 3500);
        }

        @Override public Event analyze(byte[] jpeg, long received) throws IOException {
            pending = now();
            try {
                if (!ready) {
                    if (!"STATUS ready".equals(reader.readLine())) throw new IOException();
                    ready = true;
                }
                writer.writeInt(jpeg.length);
                writer.write(jpeg);
                writer.flush();
                String line = reader.readLine();
                Event result = line == null ? null : CameraFeed.parse(line,received);
                if (result == null || result.state().terminal()) throw new IOException();
                return result;
            } finally { pending = 0; }
        }

        @Override public void close() {
            if (pending != 0) process.destroy();
            try {
                writer.close();
                if (!process.waitFor(1,TimeUnit.SECONDS)) process.destroy();
                reader.close();
            } catch (IOException e) {
                process.destroy();
            } catch (InterruptedException e) {
                process.destroy();
                Thread.currentThread().interrupt();
            }
        }
    }
}
