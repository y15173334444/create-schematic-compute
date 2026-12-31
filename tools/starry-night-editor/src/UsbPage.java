package io.github.y15173334444.create_schematic_compute.client.editor;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.github.y15173334444.create_schematic_compute.client.editor.CameraFeed.Event;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import static io.github.y15173334444.create_schematic_compute.client.editor.CameraFeed.State.*;
import static java.nio.charset.StandardCharsets.UTF_8;

/** 手机只访问固定回环地址。Mac 使用临时端口，每次连接重新发放会话标记。
 *  The phone uses one loopback address. Issue a fresh session on an ephemeral Mac port. */
final class UsbPage implements AutoCloseable {
    private static final String HOST = "127.0.0.1:" + UsbBridge.PHONE_PORT;
    static final String ORIGIN = "http://" + HOST;
    private static final int MAX_BYTES = 524288;
    interface Vision { Event analyze(byte[] jpeg, long received) throws IOException; }

    private final String session = UUID.randomUUID().toString();
    private final byte[] page;
    private final HttpServer server;
    private final ExecutorService workers;
    private final Vision vision;
    private final Consumer<Event> publish;
    final FollowCheck check = new FollowCheck();
    private final AtomicBoolean busy = new AtomicBoolean();
    private long generation;
    private volatile boolean closed;
    private volatile long lastPost;

    UsbPage(Vision vision, Consumer<Event> publish) throws IOException {
        this.vision = vision;
        this.publish = publish;
        try (var stream = StarryNightEditor.resource("phone.html")) {
            page = new String(stream.readAllBytes(),UTF_8).replace("__STARRY_SESSION__",session).getBytes(UTF_8);
        }
        server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),4);
        workers = new ThreadPoolExecutor(2,2,0,TimeUnit.MILLISECONDS,new ArrayBlockingQueue<>(4),
                Thread.ofPlatform().daemon().name("StarryNight USB request ",0).factory(),
                new ThreadPoolExecutor.CallerRunsPolicy());
        server.setExecutor(workers);
        server.createContext("/",this::request);
        server.start();
    }

    int port() { return server.getAddress().getPort(); }
    long lastPost() { return lastPost; }

    private void request(HttpExchange http) throws IOException {
        try (http) {
            var headers = http.getRequestHeaders();
            var response = http.getResponseHeaders();
            response.set("Cache-Control","no-store");
            response.set("X-Content-Type-Options","nosniff");
            response.set("Permissions-Policy","camera=(self), microphone=()");
            response.set("Referrer-Policy","same-origin");
            response.set("Content-Security-Policy","default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; "
                    + "connect-src 'self'; media-src blob:; img-src data:; frame-ancestors 'none'; base-uri 'none'; form-action 'none'");
            if (!HOST.equals(headers.getFirst("Host")) || http.getRequestURI().isAbsolute()) {
                http.sendResponseHeaders(403,-1);
                return;
            }
            String path = http.getRequestURI().getRawPath();
            if ("/".equals(path) && "GET".equals(http.getRequestMethod())) {
                response.set("Content-Type","text/html; charset=UTF-8");
                http.sendResponseHeaders(200,page.length);
                http.getResponseBody().write(page);
                return;
            }
            if (!"POST".equals(http.getRequestMethod()) || !ORIGIN.equals(headers.getFirst("Origin"))) {
                http.sendResponseHeaders(403,-1);
                return;
            }
            if (closed || !session.equals(headers.getFirst("X-Starry-Session"))) {
                http.sendResponseHeaders(410,-1);
                return;
            }
            if ("/ready".equals(path)) {
                // 只确认脚本已加载。刷新第二个页面不能打断正在进行的面捕。
                // Confirm script load only. Another idle tab must not interrupt live tracking.
                if (!busy.get() && now()-lastPost > 2000) publish.accept(new Event(USB_PAGE,null,now()));
                http.sendResponseHeaders(204,-1);
                return;
            }
            if ("/finish".equals(path)) {
                byte[] reply;
                synchronized (this) { reply = check.finish().getBytes(UTF_8); }
                response.set("Content-Type","text/plain; charset=UTF-8");
                http.sendResponseHeaders(200,reply.length);
                http.getResponseBody().write(reply);
                return;
            }
            if ("/stop".equals(path) || "/cancel".equals(path)) {
                synchronized (this) {
                    generation++;
                    check.cancel();
                    if ("/stop".equals(path)) publish.accept(new Event(USB_READY,null,now()));
                }
                http.sendResponseHeaders(204,-1);
                return;
            }
            if (!"/frame".equals(path) || !"image/jpeg".equalsIgnoreCase(headers.getFirst("Content-Type"))) {
                http.sendResponseHeaders(415,-1);
                return;
            }
            // 限制一帧在途。停止之前尚未算完的表情不能覆盖停止状态。
            // Allow only one in-flight frame. A stop invalidates any pending recognition result.
            if (!busy.compareAndSet(false,true)) {
                http.sendResponseHeaders(409,-1);
                return;
            }
            try { frame(http); }
            finally { busy.set(false); }
        }
    }

    private static long now() { return System.nanoTime()/1_000_000; }

    private static int number(HttpExchange http, String key) {
        String value = http.getRequestHeaders().getFirst(key);
        if (value == null || value.length()>5) return -1;
        try { return Integer.parseInt(value); }
        catch (NumberFormatException invalid) { return -1; }
    }

    private void frame(HttpExchange http) throws IOException {
        long ticket;
        synchronized (this) { ticket = generation; }
        long received = now();
        var length = http.getRequestHeaders().getFirst("Content-Length");
        if (length != null && Long.parseLong(length) > MAX_BYTES) {
            http.sendResponseHeaders(413,-1);
            return;
        }
        var data = http.getRequestBody().readNBytes(MAX_BYTES+1);
        if (data.length < 4 || data.length > MAX_BYTES || data[0] != (byte)0xff || data[1] != (byte)0xd8) {
            http.sendResponseHeaders(400,-1);
            return;
        }
        lastPost = received;
        Event event;
        try { event = vision.analyze(data,received); }
        catch (IOException failure) { event = new Event(USB_FAILED,null,now()); }
        synchronized (this) {
            if (closed || ticket != generation) {
                http.sendResponseHeaders(410,-1);
                return;
            }
            if (http.getRequestHeaders().containsKey("X-Test-Stage"))
                check.sample(number(http,"X-Test-Stage"),number(http,"X-Test-Ms"),event,
                        number(http,"X-Phone-Ms"),number(http,"X-Encode-Ms"),now()-received);
            publish.accept(event);
        }
        if (event.state().terminal()) {
            http.sendResponseHeaders(503,-1);
            return;
        }
        // 状态放在响应头，避免为几个字节的正文再等一次 USB 转发。
        // Return the state in the headers, avoiding a second USB write for a tiny body.
        String status = switch (event.state()) {
            case TRACKING -> event.frame() != null && event.frame().confidence() >= .5f ? "tracking" : "noface";
            case MULTIPLE -> "multiple";
            default -> "noface";
        };
        http.getResponseHeaders().set("X-Starry-Status",status);
        http.sendResponseHeaders(204,-1);
    }

    @Override public void close() {
        closed = true;
        server.stop(0);
        workers.shutdownNow();
    }
}
