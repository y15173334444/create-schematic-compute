package io.github.y15173334444.create_schematic_compute.client.editor;

import static io.github.y15173334444.create_schematic_compute.client.editor.CameraFeed.State.*;

/** 完全模拟命令，不启动 ADB 或接触设备。 / In-memory commands only. No ADB or device access. */
public final class UsbBridgeTest {
    private static final String MAPPING = "(reverse) tcp:17351 tcp:50301\n";

    private static final class Mock implements UsbBridge.Adb {
        String id = "* daemon started successfully\n17\n";
        String list = MAPPING;
        String bindError;
        boolean removed, bound, offline;
        int calls;

        @Override public String run(String... args) throws UsbBridge.Failure {
            calls++;
            if (offline) throw UsbBridge.error("error: device offline");
            return switch (String.join(" ",args)) {
                case "-d transport-id" -> id;
                case "-d reverse --no-rebind tcp:17351 tcp:50301" -> {
                    assert !bound;
                    if (bindError != null) throw UsbBridge.error(bindError);
                    bound = true;
                    yield "";
                }
                case "-d reverse --list" -> list;
                case "-d reverse --remove tcp:17351" -> {
                    assert bound && !removed;
                    removed = true;
                    yield "";
                }
                default -> throw new AssertionError("Unexpected ADB command");
            };
        }
    }

    public static void main(String[] args) throws Exception {
        assert UsbBridge.PHONE_PORT == 17351;
        var mock = new Mock();
        var bridge = UsbBridge.open(50301,mock);
        assert mock.bound;
        mock.id = "17\n";
        mock.list = "UsbFfs tcp:88 tcp:9\r\nUsbFfs\ttcp:17351  tcp:50301\r\n";
        assert bridge.connected();
        mock.list = "tcp:17351 tcp:50301\n";
        assert bridge.connected();
        mock.list = MAPPING;
        bridge.close();
        assert mock.removed;
        int calls = mock.calls;
        bridge.close();
        assert !bridge.connected() && calls == mock.calls;

        for (String list : new String[] {"", "tcp:17351 tcp:5030", "(reverse) tcp:17351 tcp:503010",
                "UsbFfs tcp:50301 tcp:17351", "tcp:1735 tcp:50301", MAPPING + "tcp:17351 tcp:9999"}) {
            mock = new Mock();
            bridge = UsbBridge.open(50301,mock);
            mock.list = list;
            assert !bridge.connected();
            mock.list = MAPPING;
            bridge.close();
            assert !mock.removed;
        }

        // 上次检查通过后，关闭前映射仍可能被替换。 / Another app may rebind after the last successful check.
        mock = new Mock();
        bridge = UsbBridge.open(50301,mock);
        assert bridge.connected();
        mock.list = "UsbFfs tcp:17351 tcp:60000";
        bridge.close();
        assert !mock.removed;

        mock = new Mock();
        bridge = UsbBridge.open(50301,mock);
        mock.id = "18\n";
        bridge.close();
        assert !mock.removed;

        mock = new Mock();
        bridge = UsbBridge.open(50301,mock);
        mock.offline = true;
        assert !bridge.connected();
        bridge.close();
        assert !mock.removed;

        mock = new Mock();
        mock.id = "0";
        expectFailure(mock,USB_FAILED);
        mock = new Mock();
        mock.bindError = "adb: error: cannot rebind existing socket";
        expectFailure(mock,USB_BUSY);

        assert UsbBridge.error("adb: device unauthorized. Private data").state == USB_PERMISSION;
        assert UsbBridge.error("device still authorizing").state == USB_PERMISSION;
        assert UsbBridge.error("no devices/emulators found").state == USB_MISSING;
        assert UsbBridge.error("device offline").state == USB_MISSING;
        assert UsbBridge.error("more than one USB device").state == USB_BUSY;
        assert UsbBridge.error("cannot bind listener: Address already in use").state == USB_BUSY;
        assert UsbBridge.error("adb: unknown command transport-id").state == USB_TOOLS;
        var error = UsbBridge.error("Private data");
        assert error.state == USB_FAILED && !error.getMessage().contains("Private data");
        System.out.println("PASS UsbBridgeTest (simulated ADB)");
    }

    private static void expectFailure(Mock mock, CameraFeed.State expected) {
        try {
            UsbBridge.open(50301,mock);
            throw new AssertionError("Expected failure");
        } catch (UsbBridge.Failure e) {
            assert e.state == expected;
            assert !mock.bound && !mock.removed;
        }
    }
}
