package io.github.y15173334444.create_schematic_compute.client;

import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import io.github.y15173334444.create_schematic_compute.client.renderer.ArPanelContentSurface;
import io.github.y15173334444.create_schematic_compute.client.renderer.ArPanelFrame;
import io.github.y15173334444.create_schematic_compute.entity.ArPanelEntity;
import io.github.y15173334444.create_schematic_compute.network.ArPanelCamera;
import io.github.y15173334444.create_schematic_compute.network.ArPanelFeedPacket.Mode;
import io.github.y15173334444.create_schematic_compute.network.ArPanelFeedPacket;
import io.github.y15173334444.create_schematic_compute.network.ArPanelPublishPacket;
import io.github.y15173334444.create_schematic_compute.network.ArPanelViewPacket.View;
import io.github.y15173334444.create_schematic_compute.network.ArPanelViewPacket;
import io.github.y15173334444.create_schematic_compute.network.ArPanelWatchPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 跟踪本地可见面板和操作者。订阅、状态采集和展示都在客户端主线程进行。
 * Tracks visible panels and operators. Subscription, sampling and presentation all use the client thread.
 */
public final class ArPanelStreams {
    private ArPanelStreams() {}

    private static final long UPDATE_NS = 1_000_000_000L / ArPanelViewPacket.UPDATES_PER_SECOND;
    private static final Map<Integer, Link> links = new HashMap<>();
    private static final Set<UUID> watching = new HashSet<>();
    private static long lastWatch;

    private static final class Link {
        final ArPanelFeedPacket feed;
        final long born = System.nanoTime();
        boolean tracked;
        ArPanelCamera camera;
        ArPanelCamera sent;
        long lastCamera, lastSample;
        boolean resubscribe;
        boolean sampleFailed;
        ArPanelViewState state = new ArPanelViewState();

        Link(ArPanelFeedPacket feed) {
            this.feed = feed;
            camera = sent = feed.camera();
        }

        boolean watching() { return feed.mode() == Mode.LIVE && feed.sessionId() == 0; }

        void send(@Nullable View view, long now) {
            var packet = new ArPanelViewPacket(feed.panelId(), feed.panelUuid(), feed.epoch(), camera, view);
            PacketDistributor.sendToServer(new ArPanelPublishPacket(feed.sessionId(), packet));
            sent = camera;
            lastCamera = now;
        }

        void sample(Minecraft mc, ArPanelEntity panel, long now) {
            if (feed.mode() != Mode.SEND || feed.sessionId() <= 0 || now - lastSample < UPDATE_NS
                    || !(mc.screen instanceof ArGraphScreen ar) || !ar.readyForEditing()
                    || !ar.targets(panel) || ar.openingId() != feed.sessionId()) return;
            lastSample = now;
            // 采集在两次绘制之间执行。瞬时失效的控件不能打断操作者的游戏 tick。
            // A widget may disappear between paints. Never abort the operator's tick on a bad sample.
            ArPanelPresentation captured;
            try {
                captured = ar.capturePresentation();
                sampleFailed = false;
            } catch (RuntimeException invalid) {
                if (!sampleFailed) SchematicCompute.LOGGER.warn("Cannot sample AR panel {}", feed.panelId(), invalid);
                sampleFailed = true;
                captured = new ArPanelPresentation(ArPanelViewPacket.Kind.GRAPH, new CompoundTag());
            }
            var next = state.publish(ar.canvasWidth(), ar.canvasHeight(), ar.pointerU(), ar.pointerV(),
                captured, !camera.equals(sent), now);
            if (next != null) send(next, now);
        }
    }

    static void receive(ArPanelFeedPacket feed) {
        var mc = Minecraft.getInstance();
        ArPanelClientState.useWorld(mc.level);
        if (mc.level == null || !feed.camera().valid()) return;
        if (feed.mode() == Mode.BUSY) {
            if (mc.screen instanceof ArGraphScreen ar && ar.matchesOpening(feed.panelId(), feed.panelUuid(), feed.sessionId())) {
                ar.onClose();
                if (mc.player != null) mc.player.displayClientMessage(
                    Component.translatable("gui.create_schematic_compute.ar_panel.busy", feed.operator()), true);
            }
            return;
        }
        var entity = mc.level.getEntity(feed.panelId());
        if (entity != null && (!(entity instanceof ArPanelEntity) || !feed.panelUuid().equals(entity.getUUID()))) return;
        var old = links.get(feed.panelId());
        if (old != null && old.feed.panelUuid().equals(feed.panelUuid()) && feed.epoch() > 0
                && old.feed.epoch() > feed.epoch()) return;
        var next = new Link(feed);
        next.tracked = entity != null;
        if (old != null && old.feed.epoch() == feed.epoch() && old.feed.sessionId() == feed.sessionId()
                && old.feed.panelUuid().equals(feed.panelUuid())) {
            if (old.watching() && next.watching()) return;
            if (feed.sessionId() > 0) {
                next.camera = old.camera;
                next.state = old.state;
                next.state.clear();
            }
        }
        if (old != null && old.watching()) ArPanelContentSurface.discardSpectator(feed.panelId());
        links.put(feed.panelId(), next);
        if (feed.mode() == Mode.SEND && (old == null || old.feed.mode() != Mode.SEND)
                && mc.player != null && mc.screen instanceof ArGraphScreen ar
                && ar.matchesOpening(feed.panelId(), feed.panelUuid(), feed.sessionId())) {
            mc.player.displayClientMessage(Component.translatable("gui.create_schematic_compute.ar_panel.sharing"), true);
        }
    }

    static void receive(ArPanelViewPacket packet) {
        var link = links.get(packet.panelId());
        if (link == null || !link.watching() || link.feed.epoch() != packet.epoch()
                || !link.feed.panelUuid().equals(packet.panelUuid()) || !watching.contains(packet.panelUuid())
                || packet.view() == null || !packet.camera().valid()) return;
        if (link.state.receive(packet.view(), System.nanoTime())) {
            link.camera = packet.camera();
            link.resubscribe = false;
        } else if (packet.view().details().length == 0) {
            // 退订被限流后可能只收到序号。重建一次订阅以补全详情。
            // A throttled unsubscribe can leave us without the referenced revision. Request a full copy.
            link.resubscribe = true;
        }
    }

    private static @Nullable Link lookup(ArPanelEntity panel) {
        var link = links.get(panel.getId());
        return link != null && panel.getUUID().equals(link.feed.panelUuid())
            && panel.level() == Minecraft.getInstance().level ? link : null;
    }

    public static @Nullable ArPanelCamera camera(ArPanelEntity panel) {
        var link = lookup(panel);
        if (link == null) return null;
        if (Minecraft.getInstance().screen instanceof ArGraphScreen ar && ar.targets(panel)
                && ar.openingId() != link.feed.sessionId()) return null;
        return link.camera;
    }

    static void publishCamera(ArPanelEntity panel, int session, ArPanelCamera camera, boolean closing) {
        var link = lookup(panel);
        if (link == null || session <= 0 || link.feed.sessionId() != session || !camera.valid()) return;
        link.camera = camera;
        long now = System.nanoTime();
        if (closing || link.feed.mode() != Mode.SEND && !camera.equals(link.sent)
                && now - link.lastCamera >= 300_000_000L) link.send(null, now);
    }

    static @Nullable ArPanelViewState.Active presentation(ArPanelEntity panel) {
        var link = lookup(panel);
        return link != null && link.watching() && watching.contains(panel.getUUID())
            ? link.state.active(link.feed.epoch(), System.nanoTime()) : null;
    }

    static void tick(Minecraft mc) {
        if (links.isEmpty() && watching.isEmpty()) return;
        long now = System.nanoTime();
        var visible = new HashSet<UUID>();
        for (var panel : ArPanelFrame.contentPanels()) {
            var link = lookup(panel);
            if (link != null && link.watching()) visible.add(panel.getUUID());
        }
        var it = links.values().iterator();
        while (it.hasNext()) {
            var link = it.next();
            var entity = mc.level.getEntity(link.feed.panelId());
            if (!(entity instanceof ArPanelEntity panel) || !link.feed.panelUuid().equals(panel.getUUID())) {
                if (link.tracked || entity != null || now - link.born > 3_000_000_000L) it.remove();
                continue;
            }
            link.tracked = true;
            link.sample(mc, panel, now);
            if (link.resubscribe) visible.remove(panel.getUUID());
        }
        long elapsed = now - lastWatch;
        if ((elapsed >= 200_000_000L && !visible.equals(watching))
                || (!visible.isEmpty() && elapsed >= 1_000_000_000L)) {
            for (var link : links.values()) {
                if (link.watching() && !visible.contains(link.feed.panelUuid())) {
                    ArPanelContentSurface.discardSpectator(link.feed.panelId());
                    link.state.clear();
                    link.resubscribe = false;
                }
            }
            watching.clear();
            watching.addAll(visible);
            lastWatch = now;
            PacketDistributor.sendToServer(new ArPanelWatchPacket(List.copyOf(visible)));
        }
    }

    static void reset() {
        links.clear();
        watching.clear();
        lastWatch = 0;
    }
}
