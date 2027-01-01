package io.github.y15173334444.create_schematic_compute.network;

import io.github.y15173334444.create_schematic_compute.blocks.GraphBlockEntities;
import io.github.y15173334444.create_schematic_compute.entity.ArPanelEntity;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * 服务端主线程专用。每块面板只接受一位操作者，追踪者只读。同图的其他面板与全屏编辑器仍可协作。
 * Server thread only. One operator per panel, any number of viewers. Other panels and
 * ordinary editors can still collaborate on the same graph.
 */
public final class ArPanelSessions {
    private ArPanelSessions() {}

    private static final Map<UUID, Opening> OPEN = new HashMap<>();
    private static final Map<UUID, Reservation> SUMMONS = new HashMap<>();
    private static final Map<GlobalPos, Watch> WATCHED = new HashMap<>();

    /** 维度和坐标共同标识图，实体 id 复用时再核对 UUID。 / Include dimension and guard against recycled ids. */
    record Binding(GlobalPos graph, int panelId, UUID panelUuid, int sessionId) {
        boolean matches(GlobalPos target, int id, UUID uuid) {
            return sessionId > 0 && graph.equals(target) && panelId == id && panelUuid.equals(uuid);
        }

        boolean matchesOpening(GlobalPos target, int id, UUID uuid, int opening) {
            return sessionId == opening && matches(target, id, uuid);
        }
    }

    record Opening(Binding binding, BlockEntity host, NodeGraph graph, ArPanelDeviceSyncPacket.Sent sent) {}

    // 从召唤到 JOIN 可能跨多帧，保留 3 秒等客户端追踪到实体。预约绝不授予编辑资格。
    // Allow three seconds for the summoner to start tracking and join. A reservation never grants edits.
    static final int SUMMON_TICKS = 60;
    record Reservation(ArPanelEntity panel, BlockEntity host, NodeGraph graph, int startTick) {
        boolean expired(int tick) { return tick - startTick >= SUMMON_TICKS; }

        boolean valid(MinecraftServer server, @Nullable ServerPlayer sp) {
            return !expired(server.getTickCount()) && sp != null && sp.serverLevel() == panel.level()
                && panel.isAlive() && nearby(sp, panel)
                && loadedHost(sp.serverLevel(), panel.getGraphPos()) == host && graphOf(host) == graph;
        }
    }

    private static @Nullable NodeGraph graphOf(@Nullable BlockEntity host) {
        var owner = GraphBlockEntities.resolve(host);
        return owner == null ? null : owner.getNodeGraph();
    }

    /** 同图多板仍只收一份增量。 / Multiple panels of one graph still get a single delta per player. */
    static final class Watch {
        private final Map<UUID, Set<Integer>> panels = new HashMap<>();
        private BlockEntity host;
        private NodeGraph graph;

        void track(UUID player, int panelId) {
            panels.computeIfAbsent(player, k -> new HashSet<>()).add(panelId);
        }

        void untrack(UUID player, int panelId) {
            var ids = panels.get(player);
            if (ids != null && ids.remove(panelId) && ids.isEmpty()) panels.remove(player);
        }

        boolean tracks(UUID player, int panelId) {
            var ids = panels.get(player);
            return ids != null && ids.contains(panelId);
        }

        Set<UUID> viewers() { return Collections.unmodifiableSet(panels.keySet()); }

        // 只关注宿主或整图替换。普通编辑的代际变化已有 op 通道。
        // Observe host/graph replacements only. Ordinary edits already travel as ops.
        boolean update(@Nullable BlockEntity next) {
            var nextGraph = graphOf(next);
            if (host == next && graph == nextGraph) return false;
            host = next;
            graph = nextGraph;
            return true;
        }
    }

    /** 只读已加载区块。Sable 也接管 getChunkNow，可直接查绘图网格坐标。
     * Read only loaded chunks. Sable also supplies plot chunks via getChunkNow. */
    private static @Nullable LevelChunk loadedChunk(ServerLevel level, BlockPos pos) {
        return level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
    }

    private static @Nullable BlockEntity graphHost(LevelChunk chunk, BlockPos pos) {
        var be = chunk.getBlockEntity(pos);
        if (be == null || be.isRemoved()) return null;
        return graphOf(be) != null ? be : null;
    }

    public static @Nullable BlockEntity loadedHost(ServerLevel level, BlockPos pos) {
        if (!level.isInWorldBounds(pos)) return null;
        var chunk = loadedChunk(level, pos);
        return chunk == null ? null : graphHost(chunk, pos);
    }

    /** 区块卸载只能撤销编辑权限，不能证明设备已拆除。空图仍有宿主。
     * An unloaded chunk revokes edits but cannot prove removal. An empty graph still has a host. */
    public static boolean isHostMissing(ServerLevel level, BlockPos pos) {
        return !level.isInWorldBounds(pos) || missingInLoadedChunk(loadedChunk(level, pos), pos);
    }

    static boolean missingInLoadedChunk(@Nullable LevelChunk chunk, BlockPos pos) {
        return chunk != null && !chunk.isEmpty() && graphHost(chunk, pos) == null;
    }

    /** 同图追踪者（去重只读视图）。 / Unique trackers of this graph's panels (read-only). */
    public static Set<UUID> viewers(ServerLevel level, BlockPos pos) {
        if (WATCHED.isEmpty()) return Set.of();
        var watch = WATCHED.get(GlobalPos.of(level.dimension(), pos));
        return watch == null ? Set.of() : watch.viewers();
    }

    /** 全量同步按面板寻址。 / Snapshots are addressed to individual tracked panels. */
    public static void forEachViewer(ServerLevel level, BlockPos pos, BiConsumer<ServerPlayer, ArPanelEntity> action) {
        var watch = WATCHED.get(GlobalPos.of(level.dimension(), pos));
        if (watch == null) return;
        watch.panels.forEach((id, panels) -> {
            var sp = level.getServer().getPlayerList().getPlayer(id);
            if (sp == null || sp.serverLevel() != level) return;
            for (int panelId : panels) {
                if (level.getEntity(panelId) instanceof ArPanelEntity panel && panel.isAlive()
                    && pos.equals(panel.getGraphPos())) action.accept(sp, panel);
            }
        });
    }

    /** 开始旁观不进协作会话。 / Start as a spectator without joining the edit session. */
    public static void startTracking(ServerPlayer sp, ArPanelEntity panel) {
        var level = sp.serverLevel();
        if (panel.level() != level) return;
        var graph = GlobalPos.of(level.dimension(), panel.getGraphPos());
        var watch = WATCHED.computeIfAbsent(graph, key -> {
            var initial = new Watch();
            initial.update(loadedHost(level, key.pos()));
            return initial;
        });
        watch.track(sp.getUUID(), panel.getId());
        ArPanelGraphPacket.send(sp, panel, sessionId(sp, panel));
        ArPanelBroadcast.track(sp, panel);
    }

    /** 只撤销对应面板的观察与编辑。 / Remove only the matching panel subscription and opening. */
    public static void stopTracking(ServerPlayer sp, ArPanelEntity panel) {
        ArPanelBroadcast.untrack(sp, panel);
        var pending = SUMMONS.get(sp.getUUID());
        if (pending != null && pending.panel == panel) SUMMONS.remove(sp.getUUID());
        var graph = GlobalPos.of(panel.level().dimension(), panel.getGraphPos());
        var watch = WATCHED.get(graph);
        if (watch != null) {
            watch.untrack(sp.getUUID(), panel.getId());
            if (watch.panels.isEmpty()) WATCHED.remove(graph);
        }
        var active = OPEN.get(sp.getUUID());
        if (active != null && active.binding.matches(graph, panel.getId(), panel.getUUID())) {
            close(sp.server, sp.getUUID(), active, true);
        }
    }

    /** 本次开屏号，0 表示只读旁观。 / Current opening id, or zero for a read-only spectator. */
    public static int sessionId(ServerPlayer sp, ArPanelEntity panel) {
        var active = OPEN.get(sp.getUUID());
        if (active == null || sp.serverLevel() != panel.level()) return 0;
        var graph = GlobalPos.of(panel.level().dimension(), panel.getGraphPos());
        return active.binding.matches(graph, panel.getId(), panel.getUUID()) ? active.binding.sessionId : 0;
    }

    private static @Nullable ArPanelEntity trackedPanel(ServerPlayer sp, Binding binding) {
        var level = sp.serverLevel();
        if (!(level.getEntity(binding.panelId) instanceof ArPanelEntity panel)
            || !panel.isAlive() || panel.level() != level
            || !binding.matches(GlobalPos.of(level.dimension(), panel.getGraphPos()), panel.getId(), panel.getUUID()))
            return null;
        return tracks(sp, panel) ? panel : null;
    }

    static boolean tracks(ServerPlayer sp, ArPanelEntity panel) {
        var level = sp.serverLevel();
        if (panel.level() != level || !panel.isAlive() || level.getEntity(panel.getId()) != panel) return false;
        var watch = WATCHED.get(GlobalPos.of(level.dimension(), panel.getGraphPos()));
        return watch != null && watch.tracks(sp.getUUID(), panel.getId());
    }

    static boolean isLive(ServerPlayer sp, Binding binding) {
        var current = OPEN.get(sp.getUUID());
        return current != null && current.binding.equals(binding) && valid(sp, current);
    }

    private static boolean nearby(ServerPlayer sp, @Nullable ArPanelEntity panel) {
        if (panel == null || !sp.isAlive() || sp.isSpectator()) return false;
        var eye = sp.getEyePosition();
        return ArPanelMoveRules.MoveRules.withinPlayerReach(eye.x, eye.y, eye.z,
            panel.getX(), panel.getY(), panel.getZ());
    }

    // 走出编辑范围仍可旁观。撤销开屏后按需用只读快照恢复画面。
    // Leaving edit range may still permit viewing. Restore a read-only copy after revocation.
    private static void restoreView(ServerPlayer sp, Binding binding) {
        var panel = trackedPanel(sp, binding);
        if (panel != null && loadedHost(sp.serverLevel(), binding.graph.pos()) != null) {
            ArPanelGraphPacket.send(sp, panel, 0);
        }
    }

    // 只在召唤和 JOIN 时查占用，直接读授权表，避免另一份按面板索引的所有权与退会状态分叉。
    // Look up occupancy only on summon and JOIN. Using the grants directly avoids a second ownership index.
    static @Nullable UUID operator(Map<UUID, Opening> openings, GlobalPos graph, int panelId, UUID panelUuid) {
        for (var entry : openings.entrySet()) {
            if (entry.getValue().binding.matches(graph, panelId, panelUuid)) return entry.getKey();
        }
        return null;
    }

    static @Nullable String busyOperator(ServerPlayer sp, ArPanelEntity panel) {
        var server = sp.server;
        var graph = GlobalPos.of(panel.level().dimension(), panel.getGraphPos());
        var id = operator(OPEN, graph, panel.getId(), panel.getUUID());
        if (id != null) {
            var opening = OPEN.get(id);
            var owner = server.getPlayerList().getPlayer(id);
            if (owner != null && valid(owner, opening)) {
                return owner == sp ? null : owner.getGameProfile().getName();
            }
            // 不必等下个 tick：在同一 tick 内也可接手已失效的面板。
            // A stale operator can be replaced within this tick.
            close(server, id, opening, true);
        }
        for (var it = SUMMONS.entrySet().iterator(); it.hasNext();) {
            var entry = it.next();
            var pending = entry.getValue();
            if (pending.panel != panel) continue;
            var owner = server.getPlayerList().getPlayer(entry.getKey());
            if (pending.valid(server, owner)) return owner == sp ? null : owner.getGameProfile().getName();
            it.remove();
            break;
        }
        return null;
    }

    static void reserve(ServerPlayer sp, ArPanelEntity panel, BlockEntity host) {
        if (sessionId(sp, panel) > 0) return;
        SUMMONS.put(sp.getUUID(), new Reservation(panel, host, graphOf(host), sp.server.getTickCount()));
    }

    private static void cancelSummon(ServerPlayer sp, ArPanelJoinPacket pkt) {
        var pending = SUMMONS.get(sp.getUUID());
        if (pending != null && pending.panel.level() == sp.serverLevel()
            && pending.panel.getId() == pkt.panelId() && pending.panel.getUUID().equals(pkt.panelUuid()))
            SUMMONS.remove(sp.getUUID());
    }

    /** 重同步被拒后客户端只能退出新开屏号，须一并释放同一面板上的旧授权。
     * After a refused resync the client can only leave its new id. Withdraw its previous grant here. */
    static void rejectJoin(ServerPlayer sp, ArPanelJoinPacket pkt) {
        cancelSummon(sp, pkt);
        var current = OPEN.get(sp.getUUID());
        var graph = GlobalPos.of(sp.serverLevel().dimension(), pkt.pos());
        if (current != null && current.binding.matches(graph, pkt.panelId(), pkt.panelUuid()))
            close(sp.server, sp.getUUID(), current, false);
    }

    static void join(ServerPlayer sp, ArPanelJoinPacket pkt) {
        var level = sp.serverLevel();
        var graph = GlobalPos.of(level.dimension(), pkt.pos());
        var binding = new Binding(graph, pkt.panelId(), pkt.panelUuid(), pkt.sessionId());
        var panel = trackedPanel(sp, binding);
        var host = panel == null ? null : loadedHost(level, pkt.pos());
        if (host == null || !nearby(sp, panel)) {
            rejectJoin(sp, pkt);
            ArPanelGraphPacket.unavailable(sp, pkt.pos(), pkt.panelId(), pkt.panelUuid(), pkt.sessionId());
            if (host != null) ArPanelGraphPacket.send(sp, panel, 0);
            return;
        }
        var operator = busyOperator(sp, panel);
        if (operator != null) {
            ArPanelFeedPacket.busy(sp, pkt, operator);
            return;
        }
        // 快照发送失败时不授权。原地重同步保留协作版本与拖动锁。
        // Authorize only after sending a snapshot. In-place resync keeps versions and drag ownership.
        var previous = OPEN.get(sp.getUUID());
        if (!ArPanelGraphPacket.send(sp, panel, pkt.sessionId())) {
            rejectJoin(sp, pkt);
            return;
        }
        if (previous != null && (previous.host != host ||
            !previous.binding.matches(graph, pkt.panelId(), pkt.panelUuid()))) {
            close(sp.server, sp.getUUID(), previous, false);
        }
        SUMMONS.remove(sp.getUUID());
        EditSessionRegistry.join(level, pkt.pos(), sp.getUUID());
        var current = new Opening(binding, host, graphOf(host), new ArPanelDeviceSyncPacket.Sent());
        OPEN.put(sp.getUUID(), current);
        ArPanelBroadcast.open(sp, panel, binding);
        current.sent.sync(sp, binding, host, null);
    }

    static void leave(ServerPlayer sp, ArPanelLeavePacket pkt) {
        leave(sp, pkt, true);
    }

    /** 被限流的退会仍释放本人本次开屏，禁止请求快照或收回面板。
     * Rate-limited leaves release the exact opening without a snapshot or dismissal. */
    static void rejectLeave(ServerPlayer sp, ArPanelLeavePacket pkt) {
        leave(sp, pkt, false);
    }

    private static void leave(ServerPlayer sp, ArPanelLeavePacket pkt, boolean allowed) {
        var current = OPEN.get(sp.getUUID());
        var graph = GlobalPos.of(sp.serverLevel().dimension(), pkt.pos());
        if (current == null || !current.binding.matchesOpening(
            graph, pkt.panelId(), pkt.panelUuid(), pkt.sessionId())) return;
        // 退会会撤权，先复核本次操作并锁定具体实体。同图其他面板不受影响。
        // Validate and resolve the exact panel before closing revokes the operator's grant.
        var panel = allowed && pkt.dismiss() && valid(sp, current)
            ? trackedPanel(sp, current.binding) : null;
        boolean refresh = allowed && pkt.refresh();
        close(sp.server, sp.getUUID(), current, false);
        // 同图其他面板或本地设备可能仍共用此图，必要时先纠正副本再停止追踪。
        // Other panels or the local device may share this graph. Correct it before untracking.
        if (refresh) restoreView(sp, current.binding);
        if (panel != null) panel.discard();
    }

    private static @Nullable Opening deviceOpening(ServerPlayer sp, ArPanelDevicePacket pkt) {
        var current = OPEN.get(sp.getUUID());
        if (current == null) return null;
        var graph = GlobalPos.of(sp.serverLevel().dimension(), pkt.pos());
        return current.binding.matchesOpening(graph, pkt.panelId(), pkt.panelUuid(), pkt.sessionId()) ? current : null;
    }

    /** 限流丢弃只清发送记录。下次 tick 鉴权通过才会合并校正，不访问设备。
     *  A rate drop only invalidates the last send. The next authorized tick coalesces corrections. */
    static void rejectRadarScan(ServerPlayer sp, ArPanelDevicePacket pkt) {
        var current = deviceOpening(sp, pkt);
        if (current != null) current.sent.invalidateScan();
    }

    /** 设备设置逐包绑定到本次开屏，禁止回退到普通近距权限。
     *  Device settings require this exact opening, with no fallback to ordinary reach. */
    static void applyDeviceSettings(ServerPlayer sp, ArPanelDevicePacket pkt) {
        var current = deviceOpening(sp, pkt);
        if (current == null || !valid(sp, current)) return;
        // 连续点击同一开关可能在一个 tick 内回到原值，立即确认本人每次改动。
        // Confirm the sender immediately, even when two toggles undo each other within one tick.
        if (pkt.applyTo(current.host, sp)) current.sent.sync(sp, current.binding, current.host, pkt.settings());
    }

    /** 切到全屏时先撤 AR 权限，防止旧会话稍后失效时误删新的全屏成员。
     * Withdraw panel access before a normal join so late invalidation cannot remove that editor. */
    static void beforeNormalJoin(ServerPlayer sp) {
        SUMMONS.remove(sp.getUUID());
        var current = OPEN.get(sp.getUUID());
        if (current != null) close(sp.server, sp.getUUID(), current, false);
    }

    static boolean isPanelEditor(ServerPlayer sp, BlockPos pos) {
        return isPanelEditor(sp.serverLevel(), pos, sp.getUUID());
    }

    static boolean isPanelEditor(ServerLevel level, BlockPos pos, UUID player) {
        var current = OPEN.get(player);
        return current != null && current.binding.graph.equals(GlobalPos.of(level.dimension(), pos));
    }

    private static boolean valid(ServerPlayer sp, Opening current) {
        var binding = current.binding;
        return EditSessionRegistry.getEditors(binding.graph).contains(sp.getUUID())
            && nearby(sp, trackedPanel(sp, binding))
            && loadedHost(sp.serverLevel(), binding.graph.pos()) == current.host
            && graphOf(current.host) == current.graph;
    }

    /** 图编辑专用距离门。AR 每包重核原面板和宿主，普通编辑沿用 Sable 感知的近距门。
     * Graph edits only. Recheck the exact panel and host for AR, retaining the usual Sable reach for ordinary edits. */
    static boolean canReach(ServerPlayer sp, BlockPos pos) {
        var current = OPEN.get(sp.getUUID());
        if (current != null) return current.binding.graph.pos().equals(pos) && valid(sp, current);
        return sp.serverLevel().hasChunkAt(pos)
            && SablePacketHelper.isWithinReachableRange(sp, pos, GraphEditOpPacket.MAX_EDIT_DIST_SQ);
    }

    private static void close(MinecraftServer server, UUID player, Opening expected, boolean notify) {
        if (OPEN.get(player) != expected) return;
        OPEN.remove(player);
        var binding = expected.binding;
        ArPanelBroadcast.close(server, player, binding);
        var level = server.getLevel(binding.graph.dimension());
        if (level != null) {
            ArPanelMovePacket.releaseDrag(level, binding.panelId, player);
            GraphLeavePacket.leave(level, binding.graph.pos(), player);
        } else {
            EditSessionRegistry.leave(binding.graph, player);
        }
        var sp = server.getPlayerList().getPlayer(player);
        if (notify && sp != null && sp.serverLevel() == level) {
            ArPanelGraphPacket.unavailable(sp, binding.graph.pos(), binding.panelId, binding.panelUuid, binding.sessionId);
            restoreView(sp, binding);
        }
    }

    /** 每 tick 校验编辑者并补发其他来源的设置改动。每半秒检查一次旁观图的宿主变更。
     * Validate active editors and relay external setting changes each tick. Probe watched hosts twice a second. */
    public static void tick(MinecraftServer server) {
        if (!SUMMONS.isEmpty()) SUMMONS.entrySet().removeIf(entry ->
            !entry.getValue().valid(server, server.getPlayerList().getPlayer(entry.getKey())));
        for (var id : Set.copyOf(OPEN.keySet())) {
            var sp = server.getPlayerList().getPlayer(id);
            var active = OPEN.get(id);
            if (sp == null || !valid(sp, active)) close(server, id, active, true);
            else active.sent.sync(sp, active.binding, active.host, null);
        }
        ArPanelBroadcast.tick(server);
        if (WATCHED.isEmpty() || server.getTickCount() % 10 != 0) return;
        WATCHED.entrySet().removeIf(entry -> {
            var key = entry.getKey();
            var level = server.getLevel(key.dimension());
            if (level == null) return true;
            if (entry.getValue().update(loadedHost(level, key.pos()))) {
                ArPanelGraphPacket.refresh(level, key.pos());
            }
            return false;
        });
    }

    /** 登出清空玩家状态。切维度只清旧维度，保留新维度可能已收到的追踪事件。
     * Clear player state on logout. Dimension changes remove only old views to preserve new tracking events. */
    public static void disconnect(ServerPlayer sp, @Nullable ResourceKey<Level> from) {
        var id = sp.getUUID();
        var pending = SUMMONS.get(id);
        if (pending != null && (from == null || pending.panel.level().dimension().equals(from))) SUMMONS.remove(id);
        var current = OPEN.get(id);
        if (current != null && (from == null || current.binding.graph.dimension().equals(from))) {
            close(sp.server, id, current, false);
        }
        ArPanelBroadcast.disconnect(id);
        WATCHED.entrySet().removeIf(entry -> {
            if (from != null && !entry.getKey().dimension().equals(from)) return false;
            var watch = entry.getValue();
            watch.panels.remove(id);
            return watch.panels.isEmpty();
        });
    }

    /** 停服清理。 / Server shutdown. */
    public static void clear() {
        OPEN.clear();
        SUMMONS.clear();
        WATCHED.clear();
        ArPanelBroadcast.reset();
    }
}
