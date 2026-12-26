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

    private static final long RENDER_TIMEOUT_NS = 100_000_000L;
    private static final Map<Integer, Link> links = new HashMap<>();
    private static final Set<UUID> watching = new HashSet<>();
    private static long lastWatch;

    private static final class Link {
        final ArPanelFeedPacket feed;
        final long born = System.nanoTime();
        boolean tracked;
        ArPanelCamera camera;
        ArPanelCamera sent;
        long lastCamera, lastRender = born;
        final ArPanelCadence cadence = new ArPanelCadence();
        final ArPanelMotion motion = new ArPanelMotion();
        boolean resubscribe;
        boolean sampleFailed;
        ArPanelViewState state = new ArPanelViewState();

        Link(ArPanelFeedPacket feed) {
            this.feed = feed;
            camera = sent = feed.camera();
        }

        void send(@Nullable View view, long now) {
            var packet = new ArPanelViewPacket(feed.panelId(), feed.panelUuid(), feed.epoch(), camera, view);
            PacketDistributor.sendToServer(new ArPanelPublishPacket(feed.sessionId(), packet));
            sent = camera;
            lastCamera = now;
        }

        void sample(Minecraft mc, ArPanelEntity panel, long now) {
            if (feed.mode() != Mode.SEND || feed.sessionId() <= 0
                    || !(mc.screen instanceof ArGraphScreen ar) || !ar.readyForEditing()
                    || !ar.targets(panel) || ar.openingId() != feed.sessionId()
                    || !cadence.due(now, ArPanelViewPacket.UPDATES_PER_SECOND)) return;
            var current = ar.currentCamera();
            if (current != null) camera = current;
            // 控件在切页时可能失效，采集失败不应打断游戏。
            // A widget may disappear on a page change. A bad sample must not interrupt gameplay.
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
            if (ArPanelClientState.refused(feed)) {
                showBusy(mc, feed.operator());
            } else if (mc.screen instanceof ArGraphScreen ar && ar.matchesOpening(feed.panelId(), feed.panelUuid(), feed.sessionId())) {
                ar.onClose();
                showBusy(mc, feed.operator());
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
            if (old.feed.occupiedByOther() && next.feed.occupiedByOther()) return;
            if (feed.sessionId() > 0) {
                next.camera = old.camera;
                next.state = old.state;
                next.state.clear();
            }
        }
        if (old != null && old.feed.occupiedByOther()) ArPanelContentSurface.discardSpectator(feed.panelId());
        links.put(feed.panelId(), next);
        if (feed.mode() == Mode.SEND && (old == null || old.feed.mode() != Mode.SEND)
                && mc.player != null && mc.screen instanceof ArGraphScreen ar
                && ar.matchesOpening(feed.panelId(), feed.panelUuid(), feed.sessionId())) {
            mc.player.displayClientMessage(Component.translatable("gui.create_schematic_compute.ar_panel.sharing"), true);
        }
    }

    static void receive(ArPanelViewPacket packet) {
        var link = links.get(packet.panelId());
        if (link == null || !link.feed.occupiedByOther() || link.feed.epoch() != packet.epoch()
                || !link.feed.panelUuid().equals(packet.panelUuid()) || !watching.contains(packet.panelUuid())
                || packet.view() == null || !packet.camera().valid()) return;
        long now = System.nanoTime();
        if (link.state.receive(packet.view(), now)) {
            link.camera = packet.camera();
            link.motion.accept(link.state.active(packet.epoch(), now), link.camera, now);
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

    /** 操作权由服务端通知。即使画面过期或未入选渲染，仍然有人操作。
     *  Occupancy is server-announced and independent of subscriptions or presentation freshness. */
    static boolean showOccupant(ArPanelEntity panel) {
        var link = lookup(panel);
        if (link == null || !link.feed.occupiedByOther()) return false;
        showBusy(Minecraft.getInstance(), link.feed.operator());
        return true;
    }

    private static void showBusy(Minecraft mc, String operator) {
        if (mc.player != null) mc.player.displayClientMessage(
            Component.translatable("gui.create_schematic_compute.ar_panel.busy", operator), true);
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

    private static @Nullable Link observer(ArPanelEntity panel, long now) {
        var link = lookup(panel);
        return link != null && link.feed.occupiedByOther() && watching.contains(panel.getUUID()) && link.state.fresh(now)
            ? link : null;
    }

    /** 仅有效订阅且已收到可用状态的面板需要高频重画。
     *  Only a subscribed panel with fresh state needs the higher spectator rate. */
    public static boolean active(ArPanelEntity panel) {
        return observer(panel, System.nanoTime()) != null;
    }

    static @Nullable ArPanelMotion.Sample presentation(ArPanelEntity panel) {
        long now = System.nanoTime();
        var link = observer(panel, now);
        return link == null ? null : link.motion.sample(now);
    }

    // 界面状态随渲染采样，避免受每秒 20 次的逻辑更新限制。采样不读取渲染纹理。
    // Sample UI fields after rendering, independently of the 20 Hz game tick. No texture readback.
    static void afterRender(Minecraft mc) {
        if (links.isEmpty() || !(mc.screen instanceof ArGraphScreen ar)) return;
        var panel = ar.panel();
        if (panel == null) return;
        var link = lookup(panel);
        if (link == null || link.feed.mode() != Mode.SEND) return;
        link.lastRender = System.nanoTime();
        link.sample(mc, panel, link.lastRender);
    }

    static void tick(Minecraft mc) {
        if (links.isEmpty() && watching.isEmpty()) return;
        long now = System.nanoTime();
        var visible = new HashSet<UUID>();
        for (var panel : ArPanelFrame.contentPanels()) {
            var link = lookup(panel);
            if (link != null && link.feed.occupiedByOther()) visible.add(panel.getUUID());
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
            // 隐藏 HUD 时仍维持共享。两条路径共用节拍，恢复绘制时不会补发积压更新。
            // Keep sharing if the HUD is hidden. Both paths use one clock, with no backlog on resume.
            if (now - link.lastRender >= RENDER_TIMEOUT_NS) link.sample(mc, panel, now);
            if (link.resubscribe) visible.remove(panel.getUUID());
        }
        long elapsed = now - lastWatch;
        if ((elapsed >= 200_000_000L && !visible.equals(watching))
                || (!visible.isEmpty() && elapsed >= 1_000_000_000L)) {
            for (var link : links.values()) {
                if (link.feed.occupiedByOther() && !visible.contains(link.feed.panelUuid())) {
                    ArPanelContentSurface.discardSpectator(link.feed.panelId());
                    link.state.clear();
                    link.motion.clear();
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
