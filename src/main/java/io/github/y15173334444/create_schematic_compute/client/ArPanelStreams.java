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
    private static final Map<Integer, Notice> notices = new HashMap<>();
    private static long lastWatch;

    /** 仅本机绘制。开屏号为零表示点击占用面板的提示，正数只供当前操作者查看。
     *  Local only. Zero marks a busy click, positive openings scope the privacy notice to the operator. */
    public record Notice(UUID panelUuid, int opening, Component message, long shownAtNs) {
        private static final long LIFETIME_NS = 3_000_000_000L;
        private static final long FADE_NS = 400_000_000L;

        /** 最后 400 毫秒淡出。 / Fade out over the last 400 ms. */
        public int alpha(long nowNs) {
            long remaining = LIFETIME_NS - (nowNs - shownAtNs);
            return remaining <= 0 ? 0 : remaining >= FADE_NS ? 255 : (int) (remaining * 255 / FADE_NS);
        }
    }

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
                captured = ar.capturePresentation(now);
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
                showBusy(feed);
            } else if (mc.screen instanceof ArGraphScreen ar && ar.matchesOpening(feed.panelId(), feed.panelUuid(), feed.sessionId())) {
                ar.onClose();
                showBusy(feed);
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
        boolean sameOpening = old != null && old.feed.epoch() == feed.epoch()
            && old.feed.sessionId() == feed.sessionId() && old.feed.panelUuid().equals(feed.panelUuid());
        if (sameOpening) {
            if (old.feed.occupiedByOther() && next.feed.occupiedByOther()) return;
            if (feed.sessionId() > 0) {
                next.camera = old.camera;
                next.state = old.state;
                next.state.clear();
            }
        }
        // 首次拿到视角时立即换掉同步提示，不等空闲旁观的下次刷新。
        // Replace the initial sync message on the next frame without waiting for the idle interval.
        if (old == null || !old.feed.panelUuid().equals(feed.panelUuid()) || old.feed.occupiedByOther())
            ArPanelContentSurface.discardSpectator(feed.panelId());
        links.put(feed.panelId(), next);
        if (mc.screen instanceof ArGraphScreen ar && ar.matchesOpening(feed.panelId(), feed.panelUuid(), feed.sessionId())) {
            ar.restoreCamera();
        }
        // 同一会话补发 SEND 只请求新的旁观数据，不重复打扰操作者。
        // A repeated SEND requests a fresh presentation, not another privacy notice.
        if (sameOpening && old.feed.mode() == Mode.SEND && feed.mode() == Mode.SEND) return;
        // 预约被拒后，首个 LIVE 可能稍晚才到。仍是同一个人时让刚弹出的姓名正常淡出。
        // A reservation can refuse a click just before LIVE arrives. Keep the same operator's notice.
        var prior = notices.get(feed.panelId());
        if (feed.occupiedByOther() && prior != null && prior.panelUuid().equals(feed.panelUuid())
                && prior.message().equals(busyMessage(feed))) return;
        notices.remove(feed.panelId());
        if (feed.mode() == Mode.SEND && mc.screen instanceof ArGraphScreen ar
                && ar.matchesOpening(feed.panelId(), feed.panelUuid(), feed.sessionId())) {
            notices.put(feed.panelId(), new Notice(feed.panelUuid(), feed.sessionId(),
                Component.translatable("gui.create_schematic_compute.ar_panel.sharing"), System.nanoTime()));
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
        showBusy(link.feed);
        return true;
    }

    private static Component busyMessage(ArPanelFeedPacket feed) {
        return Component.translatable("gui.create_schematic_compute.ar_panel.busy", feed.operator());
    }

    private static void showBusy(ArPanelFeedPacket feed) {
        // BUSY 可能先于首个 LIVE 到达。每块面板只保留一条消息，连点刷新计时。
        // BUSY may precede the first LIVE feed. Repeated clicks refresh a single notice per panel.
        notices.put(feed.panelId(), new Notice(feed.panelUuid(), 0, busyMessage(feed), System.nanoTime()));
    }

    /** 消息不进入图、媒体草稿或旁观同步。 / Notices stay out of graph, media and spectator data. */
    public static @Nullable Notice notice(ArPanelEntity panel) {
        var notice = notices.get(panel.getId());
        if (notice == null || !panel.getUUID().equals(notice.panelUuid()) || notice.alpha(System.nanoTime()) == 0)
            return null;
        var mc = Minecraft.getInstance();
        if (panel.level() != mc.level) return null;
        if (notice.opening() > 0 && !(mc.screen instanceof ArGraphScreen ar
                && ar.matchesOpening(panel.getId(), panel.getUUID(), notice.opening()))) return null;
        return notice;
    }

    /** 只有本次开屏能恢复编辑视角。 / Only this opening may supply the editor's initial camera. */
    static @Nullable ArPanelCamera openingCamera(ArPanelEntity panel, int opening) {
        var link = lookup(panel);
        return link != null && opening > 0 && link.feed.sessionId() == opening ? link.camera : null;
    }

    /** 只读图可沿用同一面板的最后视角，不授予编辑权限。
     * A read-only preview can retain this panel's last camera without granting edits. */
    public static @Nullable ArPanelCamera camera(ArPanelEntity panel) {
        var link = lookup(panel);
        if (link == null) return null;
        if (link.feed.sessionId() > 0 && Minecraft.getInstance().screen instanceof ArGraphScreen ar
                && ar.targets(panel) && ar.openingId() != link.feed.sessionId()) return null;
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
        if (!notices.isEmpty()) notices.keySet().removeIf(id ->
            !(mc.level.getEntity(id) instanceof ArPanelEntity panel) || notice(panel) == null);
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
        notices.clear();
        watching.clear();
        lastWatch = 0;
    }
}
