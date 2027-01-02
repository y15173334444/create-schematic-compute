package io.github.y15173334444.create_schematic_compute.client;

import io.github.y15173334444.create_schematic_compute.client.editor.GraphEditor;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.ScopedNode;
import io.github.y15173334444.create_schematic_compute.network.AmplifierSettingsPacket;
import io.github.y15173334444.create_schematic_compute.network.MonitorSettingsPacket;
import io.github.y15173334444.create_schematic_compute.network.RadarSettingsPacket;
import io.github.y15173334444.create_schematic_compute.network.RadarVisualSettingsPacket;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 无客户端设备、世界或注册表，仅使用服务端下发的设置和会话图。
 *  No client device, level or registry. Exercise the sidebar with session data alone. */
class ArPanelDevicesTest {
    private static final BlockPos POS = new BlockPos(1411, 69, -540);
    private final NodeGraph graph = new NodeGraph();
    private final List<CustomPacketPayload> sent = new ArrayList<>();
    private final GraphEditor.Host host = new GraphEditor.Host() {
        final GraphEditor editor = new GraphEditor(this, null);
        @Override public GraphEditor getEditor() { return editor; }
        @Override public BlockPos getBlockPos() { return POS; }
        @Override public NodeGraph getGraph() { return graph; }
        @Override public void saveGraph() {}
        @Override public void toggleRunning(boolean start) {}
        @Override public boolean isRunning() { return false; }
        @Override public Screen asScreen() { return null; }
    };
    private final ArPanelDevices devices = new ArPanelDevices(host, sent::add);

    @Test
    void panelPreviewRoundTripsVisibleControlsWithoutApplyingSettings() {
        var preview = new ArPanelDevices(host, p -> fail("a spectator must never send settings"));
        devices.receive(new RadarSettingsPacket(POS, 72, 1, true, false, true, 0, true, 17f), Direction.EAST);
        devices.receive(new RadarVisualSettingsPacket(POS, 1, 8, 2f, 1f, -5f), Direction.EAST);
        var tag = devices.capture();
        assertFalse(tag.contains("excludeHost"));
        preview.restorePreview(tag);
        assertEquals(72, preview.radar().scanRange());
        assertEquals(-5f, preview.radar().displayZ());
        assertEquals(tag, preview.capture());

        var monitor = new ArPanelDevices(host, sent::add);
        monitor.receive(new MonitorSettingsPacket(POS, 3, 2, 1, 2, 3, 4, 5, 6, true, 1.5f), Direction.WEST);
        preview.restorePreview(monitor.capture());
        assertNull(preview.radar());
        assertEquals(monitor.capture(), preview.capture());
        preview.display().enterDisplayMode();
        preview.restorePreview(monitor.capture());
        assertTrue(preview.display().active());

        var amp = new ArPanelDevices(host, sent::add);
        amp.receive(new AmplifierSettingsPacket(POS, 25), Direction.NORTH);
        preview.restorePreview(amp.capture());
        assertNull(preview.display());
        assertEquals(25, preview.amplifier().monitoredKey());
        assertTrue(sent.isEmpty());
    }

    @Test
    void radarWaitsForBothGroupsAndPreservesUnexposedFieldsAndVisualDeltas() {
        devices.receive(new RadarSettingsPacket(POS, 90, 1, true, false, true, 0, true, 5f), Direction.SOUTH);
        assertNull(devices.radar());
        devices.receive(new RadarVisualSettingsPacket(POS, 0, 4, 1f, 2f, 3f), Direction.SOUTH);
        var radar = devices.radar();
        assertNotNull(radar);
        assertNull(devices.amplifier());
        assertNull(devices.tools());
        radar.toggleScanMode();
        radar.toggleLockMode();
        radar.toggleShowPlayers();
        radar.toggleShowMobs();
        radar.toggleShowSable();
        radar.applyScan(88, 8f);
        assertEquals(new RadarSettingsPacket(POS, 88, 0, false, true, false, 1, true, 8f), sent.getLast());
        radar.applyVisual(null, 8, null, 2.5f, null);
        assertEquals(new RadarVisualSettingsPacket(POS, null, 8, null, 2.5f, null), sent.getLast());
        assertEquals(4, radar.displayScale());
        devices.receive(new RadarVisualSettingsPacket(POS, 1, 8, -1f, 2.5f, 3f), Direction.SOUTH);
        assertSame(radar, devices.radar());
        assertEquals(8, radar.displayScale());
        assertEquals(-1f, radar.displayX());
        assertEquals(88, radar.scanRange());
        assertEquals(7, sent.size());
    }

    @Test
    void monitorUsesAcknowledgedGeometryForHudAndKeepsTheCurrentLayoutOnSync() {
        var initial = new MonitorSettingsPacket(POS, 3, 2, 1, 2, 3, 4, 5, 6, true, 1.5f);
        devices.receive(initial, Direction.SOUTH);
        assertNull(devices.radar());
        assertNull(devices.amplifier());
        var tools = devices.tools();
        assertNotNull(tools);
        assertTrue(tools.hudMode());
        assertEquals(new MonitorScreenGeometry(3, 2, 1, 2, 3, 4, 5, 6, 1.5f), tools.screenGeometry());
        tools.enterDisplayMode();
        var display = devices.display();
        assertTrue(display.active());
        tools.applyScreenGeometry(tools.screenGeometry().withField(0, 8));
        assertEquals(new MonitorSettingsPacket(POS, 8, 2, 1, 2, 3, 4, 5, 6, true, 1.5f), sent.getFirst());
        tools.toggleHudMode();
        assertEquals(new MonitorSettingsPacket(POS, 3, 2, 1, 2, 3, 4, 5, 6, false, 1.5f), sent.getLast());
        devices.receive(sent.getLast(), Direction.SOUTH);
        assertFalse(tools.hudMode());
        assertSame(display, devices.display());
        assertTrue(tools.displayModeActive());
        assertTrue(tools.key(256, 0, 0));
        assertFalse(display.active());
        assertEquals(2, sent.size());
    }

    @Test
    void amplifierFollowsTheLiveGraphAndNewOpeningsHaveNoStaleTargets() {
        var one = graph.addNode(NodeType.MUSIC, 2, 90);
        var two = graph.addNode(NodeType.MUSIC, 3, 50);
        devices.receive(new AmplifierSettingsPacket(POS, -1), Direction.SOUTH);
        var amp = devices.amplifier();
        assertNotNull(amp);
        assertEquals(two.id, amp.effectiveKey());
        amp.pick(one.id);
        assertEquals(new AmplifierSettingsPacket(POS, one.id), sent.getFirst());
        devices.receive(sent.getFirst(), Direction.SOUTH);
        assertEquals(one.id, amp.effectiveKey());
        graph.removeNode(one.id);
        assertEquals(two.id, amp.effectiveKey());
        amp.pickAuto();
        assertEquals(new AmplifierSettingsPacket(POS, -1), sent.getLast());
        assertNull(new ArPanelDevices(host, sent::add).amplifier());
    }

    @Test
    void scopedMusicChoiceSurvivesThePanelAndSpectatorRoundTrip() {
        var rootSong = graph.addNode(NodeType.MUSIC, 0, 0);
        var owner = graph.addNode(NodeType.ENCAPSULATION, 0, 0);
        owner.subGraph = new NodeGraph();
        var child = owner.subGraph.addNode(NodeType.MUSIC, 0, 0);
        rootSong.song.songName = child.song.songName = "Study";
        devices.receive(new AmplifierSettingsPacket(POS, -1), Direction.SOUTH);
        var rows = devices.amplifier().candidates();
        assertEquals(rootSong.id, rows.getFirst().key());
        assertEquals(ScopedNode.key(owner.id, child.id), rows.getLast().key());
        assertTrue(rows.getLast().label().contains("#" + owner.id));
        devices.amplifier().pick(rows.getLast().key());
        devices.receive(sent.getFirst(), Direction.SOUTH);
        var viewer = new ArPanelDevices(host, p -> fail("spectator sent a setting"));
        viewer.restorePreview(devices.capture());
        assertEquals(rows.getLast().key(), viewer.amplifier().effectiveKey());
        graph.removeNode(owner.id);
        assertEquals(rows.getLast().key(), viewer.amplifier().monitoredKey());
        assertEquals(rootSong.id, viewer.amplifier().effectiveKey());
    }
}
