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
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * 服务端主线程专用。追踪只给读权限，编辑还须绑定本人打开的面板、宿主实例和协作会话。
 * Server thread only. Tracking grants a view. Edits also require an opening bound to the
 * player's exact panel, host instance and collaborative session.
 */
public final class ArPanelSessions {
    private ArPanelSessions() {}

    private static final Map<UUID, Opening> OPEN = new HashMap<>();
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

    private record Opening(Binding binding, BlockEntity host, ArPanelDeviceSyncPacket.Sent sent) {}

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
            var owner = GraphBlockEntities.resolve(next);
            var nextGraph = owner == null ? null : owner.getNodeGraph();
            if (host == next && graph == nextGraph) return false;
            host = next;
            graph = nextGraph;
            return true;
        }
    }

    /** 只读已加载区块。Sable 也接管 getChunkNow，可直接查绘图网格坐标。
     * Read only loaded chunks. Sable also supplies plot chunks via getChunkNow. */
    public static @Nullable BlockEntity loadedHost(ServerLevel level, BlockPos pos) {
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) return null;
        var be = chunk.getBlockEntity(pos);
        if (be == null || be.isRemoved()) return null;
        var owner = GraphBlockEntities.resolve(be);
        return owner != null && owner.getNodeGraph() != null ? be : null;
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
    }

    /** 只撤销对应面板的观察与编辑。 / Remove only the matching panel subscription and opening. */
    public static void stopTracking(ServerPlayer sp, ArPanelEntity panel) {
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
        var watch = WATCHED.get(binding.graph);
        return watch != null && watch.tracks(sp.getUUID(), binding.panelId) ? panel : null;
    }

    private static boolean nearby(ServerPlayer sp, @Nullable ArPanelEntity panel) {
        if (panel == null || !sp.isAlive()) return false;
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

    static void join(ServerPlayer sp, ArPanelJoinPacket pkt) {
        var level = sp.serverLevel();
        var graph = GlobalPos.of(level.dimension(), pkt.pos());
        var binding = new Binding(graph, pkt.panelId(), pkt.panelUuid(), pkt.sessionId());
        var panel = trackedPanel(sp, binding);
        var host = panel == null ? null : loadedHost(level, pkt.pos());
        if (host == null || !nearby(sp, panel)) {
            ArPanelGraphPacket.unavailable(sp, pkt.pos(), pkt.panelId(), pkt.panelUuid(), pkt.sessionId());
            if (host != null) ArPanelGraphPacket.send(sp, panel, 0);
            return;
        }
        // 快照发送失败时不授权。原地重同步保留协作版本与拖动锁。
        // Authorize only after sending a snapshot. In-place resync keeps versions and drag ownership.
        var previous = OPEN.get(sp.getUUID());
        if (!ArPanelGraphPacket.send(sp, panel, pkt.sessionId())) {
            // 同一屏请求重同步失败时也撤销旧授权，客户端只会退出新的开屏号。
            // On failed resync the client can only leave its new opening id. Revoke the old one here.
            if (previous != null && previous.binding.matches(graph, pkt.panelId(), pkt.panelUuid())) {
                close(sp.server, sp.getUUID(), previous, false);
            }
            return;
        }
        if (previous != null && (previous.host != host ||
            !previous.binding.matches(graph, pkt.panelId(), pkt.panelUuid()))) {
            close(sp.server, sp.getUUID(), previous, false);
        }
        EditSessionRegistry.join(level, pkt.pos(), sp.getUUID());
        var current = new Opening(binding, host, new ArPanelDeviceSyncPacket.Sent());
        OPEN.put(sp.getUUID(), current);
        current.sent.sync(sp, binding, host, null);
    }

    static void leave(ServerPlayer sp, ArPanelLeavePacket pkt) {
        var current = OPEN.get(sp.getUUID());
        var graph = GlobalPos.of(sp.serverLevel().dimension(), pkt.pos());
        if (current == null || !current.binding.matchesOpening(
            graph, pkt.panelId(), pkt.panelUuid(), pkt.sessionId())) return;
        close(sp.server, sp.getUUID(), current, false);
        if (pkt.refresh()) restoreView(sp, current.binding);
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
            && loadedHost(sp.serverLevel(), binding.graph.pos()) == current.host;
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
        if (OPEN.isEmpty() && WATCHED.isEmpty()) return;
        for (var id : Set.copyOf(OPEN.keySet())) {
            var sp = server.getPlayerList().getPlayer(id);
            var active = OPEN.get(id);
            if (sp == null || !valid(sp, active)) close(server, id, active, true);
            else active.sent.sync(sp, active.binding, active.host, null);
        }
        if (server.getTickCount() % 10 != 0) return;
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
        var current = OPEN.get(id);
        if (current != null && (from == null || current.binding.graph.dimension().equals(from))) {
            close(sp.server, id, current, false);
        }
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
        WATCHED.clear();
    }
}
