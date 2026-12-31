package io.github.y15173334444.create_schematic_compute.client.editor;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** 摄像头只交付最新一组数值，不把图像带进编辑器。
 *  The editor receives just the latest measurements. Images stay in the capture process. */
final class CameraFeed implements LiveSession.Input {
    enum State {
        OFF("摄像头已关闭","可选 Mac 默认相机或安卓 USB 直连"),
        USB_STARTING("正在连接安卓手机","请解锁手机并确认这台 Mac 的 USB 调试授权"),
        USB_READY("等待手机开启前摄","手机浏览器打开 " + UsbPage.ORIGIN),
        USB_PAGE("手机页面已就绪","请在手机点「开启前摄」，按提示允许相机访问"),
        USB_TOOLS("ADB 不可用","请安装或更新 Android SDK 平台工具"),
        USB_PERMISSION("等待 USB 调试授权","请在手机上允许这台 Mac，再点「重连 USB」"),
        USB_MISSING("未找到安卓手机","请连接数据线，确认 USB 调试已开启"),
        USB_BUSY("USB 连接冲突","仅连接一台手机，检查手机端口 " + UsbBridge.PHONE_PORT + " 是否占用"),
        USB_FAILED("安卓 USB 连接失败","请重新连接手机，检查 ADB 与识别程序"),
        STARTING("正在连接","等待摄像头就绪…"),
        REQUESTING("需要摄像头权限","请在系统弹窗中允许相机访问"),
        READY("等待正脸","请面对摄像头，保持光线充足"),
        MISSING("未找到摄像头","连接摄像头后重试"),
        DENIED("摄像头未获授权","在「隐私与安全性 → 相机」中允许访问"),
        RESTRICTED("摄像头受限","请检查系统的相机使用限制"),
        DISCONNECTED("摄像头已断开","检查连接后重新开启"),
        FAILED("摄像头不可用","检查设备是否忙碌或重新打包应用"),
        NOFACE("未检测到人脸","已暂停跟踪，正脸入镜后自动继续"),
        MULTIPLE("检测到多张人脸","只保留一人入镜即可继续"),
        TRACKING("正在跟踪","看向镜头，放松表情后点击正脸校准"),
        DEMO("模拟试演","使用模拟输入，摄像头已关闭");

        final String label, tip;
        State(String label, String tip) { this.label = label; this.tip = tip; }

        boolean terminal() {
            return switch (this) {
                case MISSING, DENIED, RESTRICTED, DISCONNECTED, FAILED,
                        USB_TOOLS, USB_PERMISSION, USB_MISSING, USB_BUSY, USB_FAILED -> true;
                default -> false;
            };
        }
    }

    record Event(State state, FaceMapper.Frame frame, long received) {}

    private final AtomicReference<Event> latest = new AtomicReference<>();
    private volatile boolean closed;
    private final AtomicReference<Process> child = new AtomicReference<>();

    static Path helper() {
        String app = System.getProperty("jpackage.app-path");
        return app == null ? Path.of("build/starry-night-editor/FaceCapture").toAbsolutePath()
                : Path.of(app).resolveSibling("FaceCapture");
    }

    static CameraFeed start() {
        return new CameraFeed(new ProcessBuilder(helper().toString(),"--capture"));
    }

    // 测试可以替换为无设备的事件源。每次打开都有独立邮箱，旧会话无法写入新会话。
    // A test producer needs no camera. Each new session has its own mailbox.
    CameraFeed(ProcessBuilder command) {
        Thread.ofPlatform().name("StarryNight face input").daemon(true).start(() -> read(command));
    }

    @Override public Event poll() { return closed ? null : latest.getAndSet(null); }

    private void read(ProcessBuilder command) {
        if (closed) return;
        State last = State.STARTING;
        try {
            var process = command.redirectError(ProcessBuilder.Redirect.DISCARD).start();
            child.set(process);
            if (closed) return;
            try (var stream = process.inputReader(StandardCharsets.UTF_8)) {
                String line;
                while (!closed && (line = stream.readLine()) != null) {
                    var event = parse(line,System.nanoTime()/1_000_000);
                    if (event == null) continue;
                    last = event.state();
                    latest.set(event);
                    if (last.terminal()) return;
                }
            }
        } catch (IOException | SecurityException ignored) {
            // 不显示原始进程输出。 / Keep raw process output out of the UI and logs.
        } finally {
            if (!closed && !last.terminal())
                latest.set(new Event(last == State.STARTING ? State.FAILED : State.DISCONNECTED,null,System.nanoTime()/1_000_000));
            shutdown(child.getAndSet(null));
        }
    }

    static Event parse(String line, long received) {
        if (line.startsWith("FACE ")) {
            var frame = FaceMapper.parse(line);
            return frame == null ? null : new Event(State.TRACKING,frame,received);
        }
        var state = switch (line) {
            case "STATUS starting" -> State.STARTING;
            case "STATUS requesting" -> State.REQUESTING;
            case "STATUS ready" -> State.READY;
            case "STATUS noface" -> State.NOFACE;
            case "STATUS multiple" -> State.MULTIPLE;
            case "STATUS missing" -> State.MISSING;
            case "STATUS denied" -> State.DENIED;
            case "STATUS restricted" -> State.RESTRICTED;
            case "STATUS disconnected" -> State.DISCONNECTED;
            case "STATUS failed" -> State.FAILED;
            default -> null;
        };
        return state == null ? null : new Event(state,null,received);
    }

    @Override public void close() {
        closed = true;
        latest.set(null);
        var process = child.getAndSet(null);
        if (process != null) {
            // EOF 通知助手停止采集。绝不在界面线程等待设备。
            // EOF releases capture. Never wait for the device on the UI thread.
            Thread.ofPlatform().name("StarryNight stop camera").daemon(true).start(() -> shutdown(process));
        }
    }

    private static void shutdown(Process process) {
        if (process == null || !process.isAlive()) return;
        try {
            process.getOutputStream().close();
            if (!process.waitFor(1,TimeUnit.SECONDS)) process.destroy();
        } catch (IOException ignored) {
            process.destroy();
        } catch (InterruptedException e) {
            process.destroy();
            Thread.currentThread().interrupt();
        }
    }
}
