package io.github.y15173334444.create_schematic_compute.client;

import io.github.y15173334444.create_schematic_compute.client.editor.AmplifierMonitorSource;
import io.github.y15173334444.create_schematic_compute.client.editor.GraphEditor;
import io.github.y15173334444.create_schematic_compute.client.editor.MonitorDisplayEditor;
import io.github.y15173334444.create_schematic_compute.client.editor.MonitorDisplayTools;
import io.github.y15173334444.create_schematic_compute.client.editor.RadarSettingsSource;
import io.github.y15173334444.create_schematic_compute.graph.EvalSnapshot;
import io.github.y15173334444.create_schematic_compute.graph.GraphOp;
import io.github.y15173334444.create_schematic_compute.graph.MonitorBeView;
import io.github.y15173334444.create_schematic_compute.graph.MusicMonitorTargets;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.network.AmplifierSettingsPacket;
import io.github.y15173334444.create_schematic_compute.network.MonitorSettingsPacket;
import io.github.y15173334444.create_schematic_compute.network.RadarSettingsPacket;
import io.github.y15173334444.create_schematic_compute.network.RadarVisualSettingsPacket;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * 每次打开 AR 面板各有一份设备设置，图和运行数据仍读会话视图。设置同步不会替换图或未提交的页面草稿。
 * Each AR opening owns its device settings. Updates leave the session graph, live data and page drafts intact.
 */
final class ArPanelDevices {
    private final GraphEditor.Host host;
    private final Consumer<CustomPacketPayload> send;
    private final Radar radar = new Radar();
    private final Amplifier amplifier = new Amplifier();
    private Monitor monitor;
    private Direction facing;

    ArPanelDevices(GraphEditor.Host host, Consumer<CustomPacketPayload> send) {
        this.host = host;
        this.send = send;
    }

    void receive(CustomPacketPayload settings, Direction facing) {
        this.facing = facing;
        switch (settings) {
            case RadarSettingsPacket scan -> radar.scan = scan;
            case RadarVisualSettingsPacket visual -> radar.visual = visual;
            case AmplifierSettingsPacket audio -> amplifier.audio = audio;
            case MonitorSettingsPacket geometry -> {
                if (monitor == null) monitor = new Monitor();
                monitor.geometry = geometry;
            }
            default -> throw new IllegalArgumentException("Unsupported AR device settings");
        }
    }

    // 仅快照控件实际显示的值。坐标从已绑定的图获得，旁观端没有向设备写入的通道。
    // Snapshot only the controls. Resolve the position from the binding, with no device write channel.
    CompoundTag capture() {
        var tag = new CompoundTag();
        if (facing != null) tag.putInt("face", facing.get2DDataValue());
        if (radar() != null) {
            tag.putInt("range", radar.scanRange());
            tag.putFloat("distance", radar.lockDistance());
            tag.putInt("mode", radar.scanMode());
            tag.putInt("lock", radar.lockMode());
            tag.putBoolean("players", radar.showPlayers());
            tag.putBoolean("mobs", radar.showMobs());
            tag.putBoolean("sable", radar.showSable());
            tag.putInt("style", radar.displayStyle());
            tag.putInt("scale", radar.displayScale());
            tag.putFloat("x", radar.displayX());
            tag.putFloat("y", radar.displayY());
            tag.putFloat("z", radar.displayZ());
        } else if (monitor != null) {
            tag.putFloat("width", monitor.getScreenWidth());
            tag.putFloat("length", monitor.getScreenLength());
            tag.putFloat("x", monitor.getScreenX());
            tag.putFloat("y", monitor.getScreenY());
            tag.putFloat("z", monitor.getScreenZ());
            tag.putFloat("roll", monitor.getScreenRoll());
            tag.putFloat("pitch", monitor.getScreenPitch());
            tag.putFloat("yaw", monitor.getScreenYaw());
            tag.putBoolean("hud", monitor.isHudMode());
            tag.putFloat("virtual", monitor.getVirtualImageScale());
        } else if (amplifier() != null) {
            tag.putInt("audio", amplifier.monitoredNode());
        }
        return tag;
    }

    private static float number(CompoundTag tag, String key) {
        float value = tag.getFloat(key);
        return Math.abs(value) <= 65536 ? value : 0;
    }

    void restorePreview(CompoundTag tag) {
        var pos = host.getBlockPos();
        facing = Direction.from2DDataValue(tag.getInt("face") & 3);
        radar.scan = null;
        radar.visual = null;
        amplifier.audio = null;
        if (!tag.contains("width")) monitor = null;
        if (tag.contains("width")) {
            receive(new MonitorSettingsPacket(pos,
                Math.clamp(number(tag, "width"), 0.1f, 256f), Math.clamp(number(tag, "length"), 0.1f, 256f),
                number(tag, "x"), number(tag, "y"), number(tag, "z"), number(tag, "roll"),
                number(tag, "pitch"), number(tag, "yaw"), tag.getBoolean("hud"),
                Math.clamp(number(tag, "virtual"), 0.01f, 256f)), facing);
        } else if (tag.contains("range")) {
            radar.scan = new RadarSettingsPacket(pos, Math.clamp(tag.getInt("range"), 1, 128),
                tag.getInt("mode") & 1, tag.getBoolean("players"), tag.getBoolean("mobs"),
                tag.getBoolean("sable"), tag.getInt("lock") & 1, false, number(tag, "distance"));
            radar.visual = new RadarVisualSettingsPacket(pos, Math.clamp(tag.getInt("style"), 0, 1),
                Math.clamp(tag.getInt("scale"), 1, 32), number(tag, "x"), number(tag, "y"), number(tag, "z"));
        } else if (tag.contains("audio")) {
            amplifier.audio = new AmplifierSettingsPacket(pos, tag.getInt("audio"));
        }
    }

    // 扫描和外观分别同步，收到两组真值才开放雷达控件。
    // Expose radar controls only after both the scan and visual settings have arrived.
    RadarSettingsSource radar() { return radar.scan != null && radar.visual != null ? radar : null; }
    AmplifierMonitorSource amplifier() { return amplifier.audio != null ? amplifier : null; }
    MonitorDisplayTools tools() { return monitor == null ? null : monitor.tools; }
    MonitorDisplayEditor display() { return monitor == null ? null : monitor.display; }

    // 远端预览只需方块模型，不能为了画预览查询或加载设备区块。
    // Resolve the preview model by registry id without looking up or loading the device chunk.
    private BlockState model() {
        var id = host.blockId();
        var key = id == null ? null : ResourceLocation.tryParse(id);
        if (key == null) return null;
        var block = BuiltInRegistries.BLOCK.getOptional(key).orElse(null);
        if (block == null) return null;
        var state = block.defaultBlockState();
        return state.hasProperty(HorizontalDirectionalBlock.FACING)
            ? state.setValue(HorizontalDirectionalBlock.FACING, facing) : state;
    }

    private final class Radar implements RadarSettingsSource {
        private RadarSettingsPacket scan;
        private RadarVisualSettingsPacket visual;

        @Override public BlockState previewState() { return model(); }
        @Override public int displayStyle() { return visual.displayStyle(); }
        @Override public int displayScale() { return visual.displayScale(); }
        @Override public float displayX() { return visual.displayX(); }
        @Override public float displayY() { return visual.displayY(); }
        @Override public float displayZ() { return visual.displayZ(); }

        @Override public void applyVisual(Integer style, Integer scale, Float x, Float y, Float z) {
            if (style == null && scale == null && x == null && y == null && z == null) return;
            send.accept(new RadarVisualSettingsPacket(host.getBlockPos(), style, scale, x, y, z));
        }

        @Override public int scanRange() { return scan.scanRange(); }
        @Override public float lockDistance() { return scan.lockDistance(); }
        @Override public int scanMode() { return scan.scanMode(); }
        @Override public int lockMode() { return scan.lockMode(); }
        @Override public boolean showPlayers() { return scan.showPlayers(); }
        @Override public boolean showMobs() { return scan.showMobs(); }
        @Override public boolean showSable() { return scan.showSable(); }

        // 连续点击从上一笔选择继续，保留界面未显示的 excludeHost，服务端回包校正。
        // Chain rapid toggles, keep the hidden excludeHost value, and reconcile with server replies.
        private void update(int range, float distance, int mode, int lock, boolean players, boolean mobs, boolean sable) {
            scan = new RadarSettingsPacket(host.getBlockPos(), range, mode, players, mobs, sable,
                lock, scan.excludeHost(), distance);
            send.accept(scan);
        }

        @Override public void applyScan(int range, float distance) {
            update(range, distance, scanMode(), lockMode(), showPlayers(), showMobs(), showSable());
        }

        @Override public void toggleScanMode() {
            update(scanRange(), lockDistance(), scanMode() ^ 1, lockMode(), showPlayers(), showMobs(), showSable());
        }

        @Override public void toggleLockMode() {
            update(scanRange(), lockDistance(), scanMode(), lockMode() ^ 1, showPlayers(), showMobs(), showSable());
        }

        @Override public void toggleShowPlayers() {
            update(scanRange(), lockDistance(), scanMode(), lockMode(), !showPlayers(), showMobs(), showSable());
        }

        @Override public void toggleShowMobs() {
            update(scanRange(), lockDistance(), scanMode(), lockMode(), showPlayers(), !showMobs(), showSable());
        }

        @Override public void toggleShowSable() {
            update(scanRange(), lockDistance(), scanMode(), lockMode(), showPlayers(), showMobs(), !showSable());
        }
    }

    private final class Amplifier implements AmplifierMonitorSource {
        private static final int AUTO = -1;
        private AmplifierSettingsPacket audio;

        @Override public List<Candidate> candidates() {
            return MusicMonitorTargets.musicCandidates(host.getGraph()).stream().map(n -> {
                String name = n.song == null ? "" : n.song.songName;
                return new Candidate(n.id, name.isBlank()
                    ? I18n.get("gui.create_schematic_compute.amplifier.monitor_untitled") : name);
            }).toList();
        }

        @Override public int monitoredNode() { return audio.nodeId(); }
        @Override public int effectiveNodeId() {
            var node = MusicMonitorTargets.resolve(host.getGraph(), monitoredNode(), AUTO);
            return node == null ? AUTO : node.id;
        }
        @Override public void pickAuto() { pick(AUTO); }
        @Override public void pick(int id) {
            send.accept(new AmplifierSettingsPacket(host.getBlockPos(), id));
        }
    }

    // 显示布局直接复用普通编辑器，所有图层操作仍经过本次面板的图编辑会话。
    // Share the regular layout editor. Layer edits still go through the current panel's graph session.
    private final class Monitor implements MonitorDisplayEditor.Host, MonitorBeView {
        private MonitorSettingsPacket geometry;
        private final MonitorDisplayEditor display = new MonitorDisplayEditor(this);
        private final MonitorDisplayTools tools = new MonitorDisplayTools(display) {
            @Override public BlockState previewState() { return model(); }
            @Override public MonitorScreenGeometry screenGeometry() { return MonitorScreenGeometry.of(Monitor.this); }
            @Override public boolean hudMode() { return geometry.hudMode(); }
            @Override public void applyScreenGeometry(MonitorScreenGeometry value) { submit(value, hudMode()); }
            @Override public void toggleHudMode() { submit(screenGeometry(), !hudMode()); }
            private void submit(MonitorScreenGeometry g, boolean hud) {
                send.accept(new MonitorSettingsPacket(host.getBlockPos(), g.width(), g.length(),
                    g.x(), g.y(), g.z(), g.roll(), g.pitch(), g.yaw(), hud, g.virtualImageScale()));
            }
        };

        @Override public int screenWidth() { return host.canvasWidth(); }
        @Override public int screenHeight() { return host.canvasHeight(); }
        @Override public MonitorBeView be() { return this; }
        @Override public GraphEditor editor() { return host.getEditor(); }
        @Override public BlockPos blockPos() { return host.getBlockPos(); }
        @Override public void sendOp(GraphOp op) { host.sendOp(op); }
        @Override public UUID playerUUID() { return host.getPlayerUUID(); }

        @Override public BlockPos getBlockPos() { return host.getBlockPos(); }
        @Override public NodeGraph getNodeGraph() { return host.getGraph(); }
        @Override public EvalSnapshot getCachedEvalSnapshot() { return host.getCachedEvalSnapshot(); }
        @Override public boolean isRunning() { return host.isRunning(); }
        @Override public boolean isHudMode() { return geometry.hudMode(); }
        @Override public float getScreenWidth() { return geometry.screenWidth(); }
        @Override public float getScreenLength() { return geometry.screenLength(); }
        @Override public float getScreenX() { return geometry.screenX(); }
        @Override public float getScreenY() { return geometry.screenY(); }
        @Override public float getScreenZ() { return geometry.screenZ(); }
        @Override public float getScreenRoll() { return geometry.screenRoll(); }
        @Override public float getScreenPitch() { return geometry.screenPitch(); }
        @Override public float getScreenYaw() { return geometry.screenYaw(); }
        @Override public float getVirtualImageScale() { return geometry.virtualImageScale(); }
    }
}
