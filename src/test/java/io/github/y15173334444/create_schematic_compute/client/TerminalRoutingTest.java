package io.github.y15173334444.create_schematic_compute.client;

import io.github.y15173334444.create_schematic_compute.network.C2SPacketRateGuard;
import io.github.y15173334444.create_schematic_compute.network.SablePacketHelper.SableDeviceEntry;
import io.github.y15173334444.create_schematic_compute.client.editor.HostGraphView;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 便携终端「编辑」按钮路由表的回归测试（用户症状：变速器/齿轮箱在主世界点击编辑
 * 无反应 —— 变速器被 "Program" 子串抢先命中而错路由到程序计算机界面，其 tick 首帧
 * {@code isBlockEntityValid()} 即 false 而闪退；齿轮箱无任何命中而静默不打开）。
 * <p>
 * 锁定两件事：① 每个已知图设备 BE（含 Sable 变体）必须命中正确的路由键；
 * ② 歧义防护 —— 路由键数组必须「先专后泛」排序（Transmission 先于 Program），
 * 否则 {@code ProgrammableTransmissionBlockEntity} 会再次被错误捕获。新增设备
 * 类型时必须同步扩展 {@code ROUTE_KEYS} 与本表的期望映射。
 * <p>
 * Regression test for the terminal edit-button routing table (user symptom: clicking
 * edit on a transmission/CNC gearbox did nothing in the overworld — the transmission
 * was captured by the "Program" substring and mis-routed to the program-computer
 * screen whose first tick immediately closed it; the gearbox matched nothing and
 * silently failed to open). Locks: ① every known graph-device BE (incl. Sable
 * variants) routes to the right key; ② ambiguity guard — ROUTE_KEYS must stay
 * specific-before-generic (Transmission before Program). New device types must
 * extend ROUTE_KEYS and the expected mapping here together.
 */
class TerminalRoutingTest {

    /** 已知设备 BE 简单类名 → 期望路由键。 / known device BE simple name → expected route key. */
    private static final String[][] EXPECTED = {
        {"MonitorBlockEntity", "Monitor"},
        {"MonitorBlockEntitySable", "Monitor"},
        {"RadarBlockEntity", "Radar"},
        {"RadarBlockEntitySable", "Radar"},
        {"ControlSeatBlockEntity", "ControlSeat"},
        {"ControlSeatBlockEntitySable", "ControlSeat"},
        {"SensorBlockEntity", "Sensor"},
        {"SensorBlockEntitySable", "Sensor"},
        {"BlueprintBlockEntity", "Blueprint"},
        {"ProgramComputerBlockEntity", "Program"},
        {"ProgrammableTransmissionBlockEntity", "Transmission"},
        {"CncGearboxBlockEntity", "CncGearbox"},
        {"SpeedProxyBlockEntity", "SpeedProxy"},
        // 2026-09-13：动力仪表实现了 GraphBlockEntity 因而会出现在终端列表里，
        // 但当时没进路由表 —— routeKey 返回 null，openBlockUI 对 null 做 String switch 直接 NPE 崩溃。
        // 2026-09-13: the kinetic gauge implements GraphBlockEntity so it is listed, but had no route
        // key — routeKey returned null and openBlockUI's String switch on null crashed the game.
        {"KineticGaugeBlockEntity", "KineticGauge"},
        {"KineticGaugeBlockEntitySable", "KineticGauge"},
    };

    @Test
    @DisplayName("每个已知设备 BE 都命中正确的路由键")
    void everyKnownDeviceRoutesCorrectly() {
        for (String[] e : EXPECTED) {
            assertEquals(e[1], PortableTerminalScreen.routeKey(e[0]),
                "BE " + e[0] + " must route to " + e[1]);
        }
    }

    @Test
    @DisplayName("变速器不得被 Program 抢先命中（先专后泛的顺序约束）")
    void transmissionMustNotBeCapturedByProgram() {
        // 回归锚点：历史 bug 是 "Program" 先于 "Transmission" 命中
        // Regression anchor: "Program" used to match before "Transmission"
        assertEquals("Transmission", PortableTerminalScreen.routeKey("ProgrammableTransmissionBlockEntity"));
        assertNotEquals("Program", PortableTerminalScreen.routeKey("ProgrammableTransmissionBlockEntity"));
    }

    @Test
    @DisplayName("非设备类名返回 null（不打开任何界面）")
    void nonDeviceNamesYieldNull() {
        // 崩溃锚点（2026-09-13）：openBlockUI 曾直接 switch(routeKey(...))，未知名返回 null →
        // String switch 遇 null 直接 NPE 崩溃（动力仪表当时不在路由表里）。本断言钉住"返回 null"
        // 这个契约，让"先判 null 再 switch"成为调用方的义务。
        // Crash anchor: openBlockUI used to switch directly on routeKey(...), which returns null for
        // unknown devices → a String switch on null NPEs. This pins the contract so callers must
        // null-check first.
        assertNull(PortableTerminalScreen.routeKey("ChestBlockEntity"));
        assertNull(PortableTerminalScreen.routeKey("BannerBlockEntity"));
        assertNull(PortableTerminalScreen.routeKey(""));
        assertNull(PortableTerminalScreen.routeKey("UnknownGadgetBlockEntity"));
    }

    // ── Sable 设备类名解析（resolveBeClass）────────────────────────────
    //    历史回归：可编程变速器/数控齿轮箱上线后未补进这张表，Sable 结构列表把它们
    //    静默丢弃了很久（服务端扫描正常、客户端合并时 cls==null 被跳过）。

    @Test
    @DisplayName("resolveBeClass: 每个已知设备类名（含 Sable 变体去后缀）都解析成功")
    void resolveBeClassCoversAllDevices() {
        String[] known = {
            "BlueprintBlockEntity", "ProgramComputerBlockEntity", "SpeedProxyBlockEntity",
            "SensorBlockEntity", "ControlSeatBlockEntity", "MonitorBlockEntity",
            "RadarBlockEntity", "ProgrammableTransmissionBlockEntity", "CncGearboxBlockEntity",
            "KineticGaugeBlockEntity",
            // Sable 变体：去后缀后必须映射到同一 BE 类
            "MonitorBlockEntitySable", "ControlSeatBlockEntitySable",
            "RadarBlockEntitySable", "SensorBlockEntitySable",
            "ProgrammableTransmissionBlockEntitySable", "CncGearboxBlockEntitySable",
            "KineticGaugeBlockEntitySable",
        };
        for (String n : known)
            assertNotNull(PortableTerminalScreen.resolveBeClass(n),
                "Sable 结构设备 '" + n + "' 必须可解析，否则会从结构列表里静默消失");
    }

    @Test
    @DisplayName("resolveBeClass: Sable 变体映射到去后缀的同一 BE 类")
    void sableVariantMapsToSameClass() {
        assertSame(PortableTerminalScreen.resolveBeClass("MonitorBlockEntity"),
            PortableTerminalScreen.resolveBeClass("MonitorBlockEntitySable"));
        assertSame(PortableTerminalScreen.resolveBeClass("CncGearboxBlockEntity"),
            PortableTerminalScreen.resolveBeClass("CncGearboxBlockEntitySable"));
    }

    @Test
    @DisplayName("resolveBeClass: 未知名返回 null")
    void resolveBeClassUnknownYieldsNull() {
        assertNull(PortableTerminalScreen.resolveBeClass("ChestBlockEntity"));
        assertNull(PortableTerminalScreen.resolveBeClass("NotADeviceSable"));
    }

    @Test
    @DisplayName("Sable 结构上的附属宿主可按名称和世界坐标搜索，编辑保留结构地址")
    void sableAddonIsSearchableAtWorldPositionButEditsThePlot() {
        var plot = new BlockPos(25_000_003, 64, -21_000_007);
        var world = new BlockPos(7, 83, -5);
        for (String type : new String[]{"CyclicRotorBlockEntity", "PhysicsBearingBlockEntity", "AddonSensorBlockEntity"}) {
            var packet = new SableDeviceEntry(plot, "轴承 · 左翼", type, 4.5f, 12L, world);
            var device = PortableTerminalScreen.fromSable(packet, plot::equals);
            assertNotNull(device, type + " disappeared from the terminal");
            assertTrue(device.sable());
            assertTrue(device.matches("轴承"));
            assertTrue(device.matches("左翼"));
            assertTrue(device.matches("7 83 -5"));
            assertFalse(device.matches("25000003"));
            assertEquals(plot, device.pos());
            assertEquals(12L, device.subLevelId());
            assertEquals(4.5f, device.sableDistance());
            assertNull(PortableTerminalScreen.routeKey(device.beClass().getSimpleName()));
            assertNull(PortableTerminalScreen.fromSable(packet, pos -> false));
        }
    }

    @Test
    @DisplayName("附属宿主在客户端区块加载前即可按本地化类型及服务端自定义名搜索")
    void taggedHostIsSearchableBeforeItsPlotLoads() {
        var type = "block.minecraft.stone";
        var packet = new SableDeviceEntry(new BlockPos(25_000_002, 65, 0), "左翼 · A", "host:" + type,
            3.0f, 0L, new BlockPos(3, 65, 0));
        var device = PortableTerminalScreen.fromSable(packet, pos -> fail("must not require a loaded plot"));
        assertNotNull(device);
        assertTrue(device.sable());
        assertSame(HostGraphView.class, device.beClass());
        assertEquals(I18n.get(type) + " · 左翼 · A", device.name());
        assertTrue(device.matches("左翼 · a"));
        assertTrue(device.matches("3, 65, 0"));
    }

    @Test
    @DisplayName("内置设备仍按专用界面打开，不依赖客户端结构区块")
    void builtInRouteSurvivesMissingPlot() {
        var packet = new SableDeviceEntry(BlockPos.ZERO, "蓝图计算机", "BlueprintBlockEntity",
            5.0f, 42L, new BlockPos(5, 0, 0));
        var device = PortableTerminalScreen.fromSable(packet, pos -> fail("must not require a loaded plot"));
        assertEquals("Blueprint", PortableTerminalScreen.routeKey(device.beClass().getSimpleName()));
        assertEquals(packet.name(), device.name());
    }

    @Test
    @DisplayName("连续返回终端和飞行时的重扫遵守服务端额度，耗尽后能恢复")
    void repeatedScansStayWithinServerBudget() {
        var client = new PortableTerminalScreen.ScanBudget();
        var time = new java.util.concurrent.atomic.AtomicLong();
        var server = new C2SPacketRateGuard(time::get);
        int sent = 0;
        for (int tick = 0; tick < 400; tick++) {
            time.set(tick * 50_000_000L);
            if (!client.tryAcquire(time.get())) continue;
            sent++;
            assertEquals(C2SPacketRateGuard.Verdict.ALLOWED,
                server.check("pilot", "scan_sable", C2SPacketRateGuard.SCAN_SABLE));
        }
        assertTrue(sent >= 10, "pending scans must resume after refill");
        assertTrue(sent <= 12, "rapid movement must not flood the server");
    }
}
