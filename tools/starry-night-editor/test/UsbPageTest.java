package io.github.y15173334444.create_schematic_compute.client.editor;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Pattern;

import static io.github.y15173334444.create_schematic_compute.client.editor.CameraFeed.State.*;
import static java.nio.charset.StandardCharsets.UTF_8;

/** 用纯色图和临时回环服务测试手机协议。无需 ADB、手机、相机或网络。
 *  A blank image and a loopback endpoint require no ADB, phone, camera or external network. */
public final class UsbPageTest {
    private static final String HOST = "127.0.0.1:" + UsbBridge.PHONE_PORT;
    private static final String ORIGIN = "Origin: " + UsbPage.ORIGIN + "\r\n";
    private static final byte[] EMPTY = new byte[0];

    public static void main(String[] args) throws Exception {
        var buffer = new ByteArrayOutputStream();
        assert ImageIO.write(new BufferedImage(360,640,BufferedImage.TYPE_INT_RGB),"jpeg",buffer);
        byte[] jpeg = buffer.toByteArray();
        var result = new AtomicReference<CameraFeed.Event>();
        String key;
        try (var page = new UsbPage((bytes,t) -> {
            assert Arrays.equals(bytes,jpeg);
            return CameraFeed.parse("FACE 123 1 2 3 4 - - .3 .3 .4 .4 .1",t);
        },result::set)) {
            key = key(page);
            assert send(page,"GET","/","example.org","",EMPTY).startsWith("HTTP/1.1 403");
            assert send(page,"POST","/frame",HOST,key,jpeg).startsWith("HTTP/1.1 403");
            assert send(page,"POST","/frame",HOST,ORIGIN,jpeg).startsWith("HTTP/1.1 410");
            assert post(page,key,"/frame",EMPTY).startsWith("HTTP/1.1 400");
            assert post(page,key,"/frame",new byte[524289]).startsWith("HTTP/1.1 413");
            assert result.get() == null;
            assert post(page,key,"/ready",EMPTY).startsWith("HTTP/1.1 204");
            assert result.get().state() == USB_PAGE;
            assert status(post(page,key,"/frame",jpeg),"tracking");
            assert result.get().frame().yaw() == 3 && result.get().received() == page.lastPost();
            assert post(page,key,"/finish",EMPTY).contains("没有测试数据");
            var step = key + "X-Test-Stage: 0\r\nX-Test-Ms: 1100\r\nX-Phone-Ms: 32\r\nX-Encode-Ms: 4\r\n";
            assert status(post(page,step,"/frame",jpeg),"tracking");
            assert post(page,key,"/cancel",EMPTY).startsWith("HTTP/1.1 204");
            assert result.get().state() == TRACKING && page.check.result() == null;
            assert post(page,key,"/finish",EMPTY).contains("没有测试数据");
            assert status(post(page,step,"/frame",jpeg),"tracking");
            var report = post(page,key,"/finish",EMPTY);
            assert report.startsWith("HTTP/1.1 200") && report.contains("正脸校准不足");
            assert page.check.result().details().contains("4 / 4 ms");
            assert post(page,key,"/stop",EMPTY).startsWith("HTTP/1.1 204");
            assert result.get().state() == USB_READY;
        }

        // 晚到的上一帧不能使已停止的通道复活。 / A pending frame must not undo Stop.
        var active = new CountDownLatch(1);
        var resume = new CountDownLatch(1);
        try (var page = new UsbPage((data,t) -> {
            active.countDown();
            try { assert resume.await(4,TimeUnit.SECONDS); }
            catch (InterruptedException ex) { throw new AssertionError(ex); }
            return CameraFeed.parse("STATUS noface",t);
        },result::set)) {
            assert post(page,key,"/frame",jpeg).startsWith("HTTP/1.1 410");
            var current = key(page);
            var delayed = new FutureTask<>(() -> post(page,current,"/frame",jpeg));
            Thread.startVirtualThread(delayed);
            assert active.await(4,TimeUnit.SECONDS);
            assert post(page,current,"/frame",jpeg).startsWith("HTTP/1.1 409");
            assert post(page,current,"/stop",EMPTY).startsWith("HTTP/1.1 204");
            resume.countDown();
            assert delayed.get(4,TimeUnit.SECONDS).startsWith("HTTP/1.1 410");
            assert result.get().state() == USB_READY;
        }
        if (Files.isExecutable(CameraFeed.helper())) {
            try (var vision = new AndroidFeed.Analyzer(); var page = new UsbPage(vision,result::set)) {
                assert status(post(page,key(page),"/frame",jpeg),"noface");
                assert result.get().state() == NOFACE;
            }
        }
        System.out.println("PASS UsbPageTest (loopback, synthetic JPEG)");
    }

    private static boolean status(String response, String state) {
        return response.startsWith("HTTP/1.1 204") && response.endsWith("\r\n\r\n") &&
                response.toLowerCase(java.util.Locale.ROOT).contains("x-starry-status: " + state + "\r\n");
    }

    private static String key(UsbPage page) throws Exception {
        String response = send(page,"GET","/",HOST,"",EMPTY);
        assert response.contains("no-store") && response.contains("开启前摄") && !response.contains("__STARRY_SESSION__");
        var match = Pattern.compile("const session = '([0-9a-f-]+)'").matcher(response);
        assert match.find();
        return "X-Starry-Session: " + match.group(1) + "\r\n";
    }

    private static String post(UsbPage page,String key,String path,byte[] reply) throws Exception {
        return send(page,"POST",path,HOST,ORIGIN + key,reply);
    }

    private static String send(UsbPage page,String method,String path,String host,String headers,byte[] body)
            throws Exception {
        try (var socket = new Socket(InetAddress.getByName("127.0.0.1"),page.port())) {
            socket.setSoTimeout(6000);
            var out = socket.getOutputStream();
            out.write((method + " " + path + " HTTP/1.1\r\nHost: " + host + "\r\n" + headers
                    + "Content-Type: image/jpeg\r\nConnection: close\r\nContent-Length: " + body.length
                    + "\r\n\r\n").getBytes(UTF_8));
            if (body.length <= 524288) out.write(body);
            out.flush();
            socket.shutdownOutput();
            return new String(socket.getInputStream().readAllBytes(),UTF_8);
        }
    }
}
