package io.github.y15173334444.create_schematic_compute.network;

import io.github.y15173334444.create_schematic_compute.entity.ArPanelEntity;
import io.github.y15173334444.create_schematic_compute.network.ArPanelFeedPacket.Mode;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 仅向订阅具体面板的追踪者转发当前操作者的界面数据。服务端不解析草稿，不将它写回图。
 * Relay UI data only to trackers subscribed to this panel. The server never interprets drafts
 * or applies them to the graph.
 */
final class ArPanelBroadcast {
    private ArPanelBroadcast() {}

    private static final Map<UUID, Feed> feeds = new HashMap<>();
    private static final Map<UUID, Interest> interests = new HashMap<>();
    private static long nextEpoch;
    private static final int VIEWER_BYTES_PER_SECOND = 1024 * 1024;

    // 同一服务端 tick 可能收到多次采样。按实际时间回填，最多积攒 1/4 秒，避免卡顿后集中转发。
    // Several samples can arrive in one server tick. Refill continuously, banking at most 250 ms of updates.
    static final class UpdateBudget {
        // 一个令牌按十亿份计，逐纳秒回填以保留不足一帧的余量。
        // Scale each token by a billion so nanosecond refills retain fractional updates.
        private static final long UNIT = 1_000_000_000L;
        private static final long CAPACITY = ArPanelViewPacket.UPDATES_PER_SECOND * UNIT / 4;
        private long credit = CAPACITY;
        private long last;

        boolean allow(long now) {
            long elapsed = Math.clamp(now - last, 0L, UNIT);
            last = now;
            credit = Math.min(CAPACITY, credit + elapsed * ArPanelViewPacket.UPDATES_PER_SECOND);
            if (credit < UNIT) return false;
            credit -= UNIT;
            return true;
        }
    }

    // 观众总字节数和面板补发请求仍按独立的整秒窗口限流。
    // Keep independent one-second windows for aggregate viewer bytes and per-panel resync requests.
    static final class Budget {
        private long since;
        private int used;

        // 预留包头，空详情心跳同样计入下行预算。
        // Include a header allowance so even heartbeats count against the downlink budget.
        boolean allowView(long now, ArPanelViewPacket packet) {
            return allow(now, 80 + packet.view().details().length, VIEWER_BYTES_PER_SECOND);
        }

        boolean allow(long now, int amount, int limit) {
            if (used == 0 || now - since >= 1_000_000_000L) {
                since = now;
                used = 0;
            }
            if (amount <= 0 || amount > limit - used) return false;
            used += amount;
            return true;
        }
    }

    // 每个会话只留一个不可变版本。退订清除草稿，仍记住最高版本以挡住迟到的旧包。
    // One immutable revision per epoch. Forget drafts on unsubscribe, retaining only the high-water mark.
    static final class Latest {
        private static final byte[] EMPTY = new byte[0];
        private ArPanelViewPacket full;
        private int revision;
        private int stoppedAt;
        private long received;

        enum Result { ACCEPT, IGNORE, NEED_DETAILS }

        Result update(ArPanelViewPacket packet, long now) {
            var view = packet.view();
            if (view == null || view.revision() <= stoppedAt || view.revision() < revision) return Result.IGNORE;
            boolean reuse = view.details().length == 0;
            if (full != null && view.revision() == revision) {
                if (!view.sameContent(full.view())
                        || !reuse && !Arrays.equals(view.details(), full.view().details())) return Result.IGNORE;
            } else if (reuse) {
                // 已经得知内容变更，不能再给新观众补发旧版。
                // A newer revision is known. Never backfill its predecessor to a new viewer.
                full = null;
                revision = view.revision();
                return Result.NEED_DETAILS;
            }
            full = reuse ? packet.withDetails(full.view().details()) : packet;
            revision = view.revision();
            received = now;
            return Result.ACCEPT;
        }

        boolean fresh(long now) {
            return full != null && now - received < ArPanelViewPacket.STALE_NS;
        }

        // 续租仅补缺失的内容。普通心跳沿用该观众已收到的版本。
        // Renewals fill gaps only. A normal heartbeat can reuse details already sent to this viewer.
        @Nullable ArPanelViewPacket forViewer(int delivered, boolean renewal, long now) {
            if (!fresh(now)) return null;
            if (delivered != revision) return full;
            return renewal ? null : full.withDetails(EMPTY);
        }

        void clear() {
            stoppedAt = revision;
            full = null;
        }
    }

    private static final class Interest {
        final Set<UUID> panels = new HashSet<>();
        final Budget bytes = new Budget();
        int renewed;
    }

    private static final class Feed {
        final ArPanelEntity panel;
        final UUID operator;
        final String name;
        final ArPanelSessions.Binding binding;
        final long epoch = ++nextEpoch;
        // 0 表示尚未发送任何详情。按观众单独记录，某人受限不影响其他人。
        // Zero means no details yet. One viewer hitting their budget cannot affect another.
        final Map<UUID, Integer> viewers = new HashMap<>();
        final Latest latest = new Latest();
        final UpdateBudget updates = new UpdateBudget();
        final Budget requests = new Budget();

        Feed(ArPanelEntity panel, ServerPlayer player, ArPanelSessions.Binding binding) {
            this.panel = panel;
            this.operator = player.getUUID();
            this.name = player.getGameProfile().getName();
            this.binding = binding;
        }

        void announce(ServerPlayer player) {
            boolean self = player.getUUID().equals(operator);
            PacketDistributor.sendToPlayer(player, new ArPanelFeedPacket(panel.getId(), panel.getUUID(), epoch,
                self ? binding.sessionId() : 0, self && !viewers.isEmpty() ? Mode.SEND : Mode.LIVE, name, panel.arLastCamera));
        }

        void subscribe(UUID id, boolean watch) {
            boolean wasEmpty = viewers.isEmpty();
            if (watch) viewers.putIfAbsent(id, 0);
            else viewers.remove(id);
            if (wasEmpty == viewers.isEmpty()) return;
            if (viewers.isEmpty()) latest.clear();
            var player = ((ServerLevel) panel.level()).getServer().getPlayerList().getPlayer(operator);
            if (player != null && ArPanelSessions.isLive(player, binding)) announce(player);
        }

        void deliver(ServerPlayer player, Interest interest, boolean renewal, long now) {
            var id = player.getUUID();
            var packet = latest.forViewer(viewers.get(id), renewal, now);
            if (packet == null) return;
            if (renewal) {
                // 订阅补发也要检查操作者，不能在撤权 tick 前泄露过期草稿。
                // Revalidate the operator for catch-up as well, even before the next revocation tick.
                var owner = player.server.getPlayerList().getPlayer(operator);
                if (owner == null || !ArPanelSessions.isLive(owner, binding)) return;
            }
            if (!interest.bytes.allowView(now, packet)) return;
            PacketDistributor.sendToPlayer(player, packet);
            if (packet.view().details().length > 0) viewers.put(id, packet.view().revision());
        }
    }

    private static void idle(ServerPlayer player, ArPanelEntity panel, long epoch) {
        PacketDistributor.sendToPlayer(player, new ArPanelFeedPacket(panel.getId(), panel.getUUID(), epoch,
            0, Mode.IDLE, "", panel.arLastCamera));
    }

    static void open(ServerPlayer player, ArPanelEntity panel, ArPanelSessions.Binding binding) {
        var feed = new Feed(panel, player, binding);
        feeds.put(panel.getUUID(), feed);
        ArPanelSessions.forEachViewer(player.serverLevel(), panel.getGraphPos(), (viewer, tracked) -> {
            if (tracked != panel || viewer.getUUID().equals(feed.operator)) return;
            var interest = interests.get(viewer.getUUID());
            if (interest != null && interest.panels.contains(panel.getUUID())) feed.viewers.put(viewer.getUUID(), 0);
            feed.announce(viewer);
        });
        feed.announce(player);
    }

    static void track(ServerPlayer player, ArPanelEntity panel) {
        var feed = feeds.get(panel.getUUID());
        if (feed == null || feed.panel != panel) idle(player, panel, 0);
        else feed.announce(player);
    }

    static void untrack(ServerPlayer player, ArPanelEntity panel) {
        var id = player.getUUID();
        var interest = interests.get(id);
        if (interest != null) interest.panels.remove(panel.getUUID());
        var feed = feeds.get(panel.getUUID());
        if (feed != null && feed.panel == panel) feed.subscribe(id, false);
    }

    static void close(MinecraftServer server, UUID player, ArPanelSessions.Binding binding) {
        var feed = feeds.get(binding.panelUuid());
        if (feed == null || !feed.operator.equals(player) || !feed.binding.equals(binding)) return;
        feeds.remove(binding.panelUuid());
        var level = server.getLevel(binding.graph().dimension());
        if (level == null) return;
        ArPanelSessions.forEachViewer(level, binding.graph().pos(), (viewer, tracked) -> {
            if (tracked == feed.panel) idle(viewer, tracked, feed.epoch);
        });
    }

    static void watch(ServerPlayer player, List<UUID> requested) {
        if (requested.size() > ArPanelWatchPacket.LIMIT) return;
        var id = player.getUUID();
        var interest = interests.computeIfAbsent(id, key -> new Interest());
        interest.renewed = player.server.getTickCount();
        var accepted = new HashSet<UUID>();
        for (UUID uuid : requested) {
            var feed = feeds.get(uuid);
            if (feed == null || id.equals(feed.operator) || !ArPanelSessions.tracks(player, feed.panel)) continue;
            if (!accepted.add(uuid)) continue;
            feed.subscribe(id, true);
            feed.deliver(player, interest, true, System.nanoTime());
        }
        for (var uuid : interest.panels) {
            var feed = feeds.get(uuid);
            if (feed != null && !accepted.contains(uuid)) feed.subscribe(id, false);
        }
        interest.panels.clear();
        interest.panels.addAll(accepted);
    }

    static void publish(ServerPlayer player, ArPanelPublishPacket upload) {
        var packet = upload.view();
        var feed = feeds.get(packet.panelUuid());
        if (feed == null || feed.epoch != packet.epoch() || feed.panel.getId() != packet.panelId()
                || !player.getUUID().equals(feed.operator) || upload.sessionId() != feed.binding.sessionId()
                || !packet.camera().valid() || !ArPanelSessions.isLive(player, feed.binding)) return;
        if (packet.view() == null) {
            feed.panel.arLastCamera = packet.camera();
            return;
        }
        if (feed.viewers.isEmpty()) return;
        long now = System.nanoTime();
        if (!feed.updates.allow(now)) return;
        boolean stale = !feed.latest.fresh(now);
        var result = feed.latest.update(packet, now);
        if (result != Latest.Result.ACCEPT) {
            // 上行更新被限流后，下一次心跳要求重发当前详情。每秒最多请求一次。
            // A heartbeat after a dropped upload asks for the current details, at most once per second.
            if (result == Latest.Result.NEED_DETAILS && feed.requests.allow(now, 1, 1)) feed.announce(player);
            return;
        }
        feed.panel.arLastCamera = packet.camera();
        if (stale) feed.viewers.replaceAll((id, revision) -> 0);
        for (var viewerId : feed.viewers.keySet()) {
            var viewer = player.server.getPlayerList().getPlayer(viewerId);
            var interest = interests.get(viewerId);
            if (viewer != null && interest != null && ArPanelSessions.tracks(viewer, feed.panel))
                feed.deliver(viewer, interest, false, now);
        }
    }

    static void disconnect(UUID id) {
        var interest = interests.remove(id);
        if (interest == null) return;
        for (var uuid : interest.panels) {
            var feed = feeds.get(uuid);
            if (feed != null) feed.subscribe(id, false);
        }
    }

    static void tick(MinecraftServer server) {
        if (interests.isEmpty() || server.getTickCount() % 10 != 0) return;
        for (var id : Set.copyOf(interests.keySet())) {
            if (server.getTickCount() - interests.get(id).renewed >= 60) disconnect(id);
        }
    }

    static void reset() {
        interests.clear();
        feeds.clear();
    }
}
