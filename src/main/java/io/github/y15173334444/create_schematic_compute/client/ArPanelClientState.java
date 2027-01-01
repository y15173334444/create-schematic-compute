package io.github.y15173334444.create_schematic_compute.client;

import io.github.y15173334444.create_schematic_compute.blocks.GraphBlockEntities;
import io.github.y15173334444.create_schematic_compute.blocks.GraphBlockEntity;
import io.github.y15173334444.create_schematic_compute.client.editor.GraphEditor;
import io.github.y15173334444.create_schematic_compute.client.renderer.ArPanelFrame;
import io.github.y15173334444.create_schematic_compute.entity.ArPanelEntity;
import io.github.y15173334444.create_schematic_compute.graph.EvalSnapshot;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.network.ArPanelFeedPacket;
import io.github.y15173334444.create_schematic_compute.network.ArPanelGraphPacket;
import io.github.y15173334444.create_schematic_compute.network.ArPanelGraphSnapshot;
import io.github.y15173334444.create_schematic_compute.network.ArPanelJoinPacket;
import io.github.y15173334444.create_schematic_compute.network.ArPanelLeavePacket;
import io.github.y15173334444.create_schematic_compute.network.ArPanelMoveRules;
import io.github.y15173334444.create_schematic_compute.network.BlobRegistry;
import io.github.y15173334444.create_schematic_compute.network.BusChannelHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 客户端主线程持有的面板视图。开屏包和首次图快照都可能比实体先到。
 * Panel views owned by the client thread. Both an open request and the initial snapshot
 * may arrive before their entity.
 */
public final class ArPanelClientState {
    static final long OPEN_RETRY_MS = 3000;
    private static final Map<BlockPos, ArPanelGraph> graphs = new HashMap<>();
    private static ClientLevel world;
    private static int pendingOpenId = -1;
    private static long pendingOpenDeadline;
    // 右键申请和召唤后的实体重试互斥。未获批的右键不切屏、不替换旁观画笔。
    // A click and a summon retry are mutually exclusive. A pending click keeps the spectator painter.
    private static @Nullable ArPanelJoinPacket pendingJoin;
    private static int lastSessionId;

    private ArPanelClientState() {}

    /** 0 只用于旁观，切维度、重连不复用旧开屏号。 / Zero means spectator. Never reset on travel or reconnect. */
    static int nextSessionId() {
        lastSessionId = lastSessionId == Integer.MAX_VALUE ? 1 : lastSessionId + 1;
        return lastSessionId;
    }

    static void useWorld(ClientLevel level) {
        if (world == level) return;
        reset();
        world = level;
    }

    /** 仅在世界和实体身份都匹配时显示。 / Match world and entity identity before displaying. */
    static ArPanelGraph view(ArPanelEntity panel) {
        if (panel.level() != world) return null;
        var graph = graphs.get(panel.getGraphPos());
        return graph != null && graph.tracks(panel.getId(), panel.getUUID()) ? graph : null;
    }

    private static ArPanelGraph current(BlockPos pos) {
        return world != null && world == Minecraft.getInstance().level ? graphs.get(pos) : null;
    }

    static NodeGraph graphAt(BlockPos pos) {
        var view = current(pos);
        return view == null ? null : view.getNodeGraph();
    }

    /** 只和已追踪、身份一致的设备共享引用，套件设备也经同一个适配器解析。
     *  Only share a matching tracked device. Suite hosts use the same adapter. */
    static GraphBlockEntity localHost(ArPanelGraph view) {
        if (world == null || !world.hasChunkAt(view.getBlockPos())) return null;
        var be = world.getBlockEntity(view.getBlockPos());
        if (be == null || be.isRemoved() || !view.blockId().equals(
                BuiltInRegistries.BLOCK.getKey(be.getBlockState().getBlock()).toString())) return null;
        return GraphBlockEntities.resolve(be);
    }

    private static void followFullscreen(ArPanelGraph view) {
        var be = localHost(view);
        if (be != null && be.isGraphReady() && be.getNodeGraph() != null)
            view.followEditor(be.getNodeGraph());
    }

    static void receive(ArPanelGraphPacket packet, ArPanelGraphSnapshot snapshot) {
        Minecraft mc = Minecraft.getInstance();
        useWorld(mc.level);
        if (world == null) return;
        var entity = world.getEntity(packet.panelId());
        var request = pendingJoin;
        boolean requested = request != null && ArPanelGraph.matchesOpening(packet, request.sessionId(),
            request.panelId(), request.panelUuid(), request.pos());
        if (requested && (snapshot == null || !stillWaiting(mc, request))) {
            // 申请失败只结束本次等待，不清除同图其他面板的旁观缓存。
            // A failed click has no authority to invalidate the graph shared by other panels.
            abandonJoin(mc);
            if (mc.screen == null && mc.player != null) unavailable(mc);
            return;
        }
        if (entity != null && (!(entity instanceof ArPanelEntity panel)
                || !panel.getUUID().equals(packet.panelUuid()) || !panel.getGraphPos().equals(packet.pos()))) return;

        var screen = mc.screen instanceof ArGraphScreen ar && packet.pos().equals(ar.getBlockPos()) ? ar : null;
        // 旧 JOIN 迟到时既不能重开旧图，也不能关掉刚刚重开的屏幕。
        // A stale join reply must neither restore an old graph nor close a newly reopened screen.
        if (!requested && packet.sessionId() != 0 && (screen == null || !screen.matches(packet))) return;
        if (snapshot == null) {
            if (packet.sessionId() == 0 && screen != null && screen.hasConfirmedGraph()) return;
            graphs.remove(packet.pos());
            if (packet.sessionId() > 0) screen.unavailable();
            return;
        }
        var graph = graphs.computeIfAbsent(packet.pos(), ArPanelGraph::new);
        graph.track(packet.panelId(), packet.panelUuid(), entity != null, System.currentTimeMillis() + OPEN_RETRY_MS);
        // 等待视角时也要保护已获批的图，不能被旁观补包覆盖。
        // Protect the confirmed graph from spectator backfills even while waiting for the camera.
        if (packet.sessionId() == 0 && screen != null && screen.hasConfirmedGraph()) return;
        if (!graph.install(snapshot, screen != null && screen.readyForEditing() && screen.holdsGraphReference())) {
            if (requested) abandonJoin(mc);
            if (screen != null) screen.requestRefresh();
            return;
        }

        // 仅初始或显式全量同步时共享引用。普通全屏编辑器可能仍有本地草稿，不动它。
        // Share references on initial or explicit snapshots only. Leave fullscreen drafts alone.
        var active = GraphEditor.getActiveHost();
        if (active != null && active != screen && packet.pos().equals(active.getBlockPos())) {
            followFullscreen(graph);
        } else {
            var host = localHost(graph);
            if (host != null) host.adoptPanelGraph(graph.getNodeGraph());
        }
        if (requested) {
            // 在同一客户端任务中开屏并交付图。added() 复用获批的会话号，不再发 JOIN。
            // Open and install the graph in one client task. added() reuses this grant without a second JOIN.
            screen = new ArGraphScreen((ArPanelEntity) entity, request.sessionId());
            mc.setScreen(screen);
            if (mc.screen != screen) {
                abandonJoin(mc);
                return;
            }
            pendingJoin = null;
        }
        if (packet.sessionId() > 0) screen.confirm(graph);
    }

    public static void syncRunning(BlockPos pos, boolean running) {
        var view = current(pos);
        if (view != null) view.setRunning(running);
    }

    public static void syncEval(BlockPos pos, EvalSnapshot snapshot) {
        var view = current(pos);
        if (view != null) view.syncEval(snapshot);
    }

    public static void syncFlipflops(BlockPos pos, Map<Integer, Boolean> states,
                                      Map<Integer, Map<Integer, Boolean>> subStates) {
        var view = current(pos);
        if (view != null) view.syncFlipflops(states, subStates);
    }

    public static void syncBusBands(BlockPos pos, String busName, List<String> bands) {
        var graph = graphAt(pos);
        if (graph == null) return;
        // 设备同步包已应用到追踪中的 BE，同一张图不再执行第二次。
        // The device packet already updated a tracked BE. Never apply twice to the same graph.
        var be = GraphBlockEntities.resolve(world.getBlockEntity(pos));
        if (be == null || be.getNodeGraph() != graph)
            BusChannelHelper.syncBandsFromServer(busName, bands, graph);
    }

    /**
     * 原版准星会先命中玻璃，也可能错过实体包围盒外的面板下沿。只为空手补拾取，
     * 保留潜行、用物品、其他实体和普通方块的交互。
     * Vanilla picking stops at glass and can miss the lower edge outside the entity box.
     * Supplement only empty-hand picks. Leave sneaking, items, other entities and normal blocks alone.
     */
    public static void onUseItem(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isUseItem() || event.getHand() != InteractionHand.MAIN_HAND || ArPanelFrame.panels().isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        var player = mc.player;
        if (mc.level == null || player == null || mc.screen != null || player.isSpectator()
                || player.isShiftKeyDown() || !player.getMainHandItem().isEmpty() || !player.getOffhandItem().isEmpty()
                || !(mc.hitResult instanceof BlockHitResult block)) return;
        if (block.getType() == HitResult.Type.BLOCK) {
            var state = mc.level.getBlockState(block.getBlockPos());
            if (!state.is(Tags.Blocks.GLASS_BLOCKS) && !state.is(Tags.Blocks.GLASS_PANES)) return;
        }
        if (!tryOpenAtCrosshair(mc)) return;
        event.setCanceled(true);
        event.setSwingHand(false);
    }

    /** 身后面板的实体盒也可能包含眼位。原版命中只触发拾取，实际目标由准星决定。
     *  Even a rear panel's box can contain the eye. A vanilla hit only triggers a fresh surface pick. */
    static void interact(ArPanelEntity boxHit) {
        var mc = Minecraft.getInstance();
        if (boxHit.level() == mc.level) tryOpenAtCrosshair(mc);
    }

    private static boolean tryOpenAtCrosshair(Minecraft mc) {
        var player = mc.player;
        if (player == null || mc.level == null || mc.screen != null) return false;
        var ray = ArGraphScreen.crosshair();
        if (ray == null) return false;
        var pick = ArPanelHit.nearest(ArPanelFrame.panels(), panel -> {
            if (panel.level() != mc.level || !panel.isAlive() || !player.canInteractWithEntity(panel, 0)
                    || !mc.level.getWorldBorder().isWithinBounds(panel.blockPosition())) return null;
            return ArGraphScreen.hitVisiblePanel(mc, panel, ray);
        });
        if (pick == null) return false;
        // 其他面板已按画面求交。只让更近的非面板实体挡住右键。
        // Panel surfaces have already competed for the click. Only nearer non-panel entities can block it.
        double distance = pick.distance();
        var end = ArPanelHit.point(ray, distance);
        if (ProjectileUtil.getEntityHitResult(player, ray.origin(), end, new AABB(ray.origin(), end).inflate(1),
                e -> !(e instanceof ArPanelEntity) && !e.isSpectator() && e.isPickable(), distance * distance) != null)
            return false;
        openPickedPanel(mc, pick.panel());
        return true;
    }

    /** 右键可以命中没有本地 BE 的设备。已加载且没有任何图来源才提示未绑定。
     *  A right-click may target a remote device. Only a loaded chunk with no source proves it unbound. */
    private static void openPickedPanel(Minecraft mc, ArPanelEntity panel) {
        useWorld(mc.level);
        if (mc.screen != null || pendingJoin != null) return;
        pendingOpenId = -1;
        if (ArPanelStreams.showOccupant(panel)) return;
        if (view(panel) == null && world.hasChunkAt(panel.getGraphPos()) && !panel.hasBoundGraph()) {
            mc.player.displayClientMessage(Component.translatable("gui.create_schematic_compute.ar_panel.unbound"), true);
        } else if (!inReach(mc, panel)) {
            unavailable(mc);
        } else {
            pendingJoin = new ArPanelJoinPacket(panel.getGraphPos(), panel.getId(), panel.getUUID(), nextSessionId());
            pendingOpenDeadline = System.currentTimeMillis() + ArGraphScreen.JOIN_TIMEOUT_MS;
            PacketDistributor.sendToServer(pendingJoin);
        }
    }

    private static void unavailable(Minecraft mc) {
        mc.player.displayClientMessage(Component.translatable("gui.create_schematic_compute.ar_panel.unavailable"), true);
    }

    private static boolean inReach(Minecraft mc, ArPanelEntity panel) {
        var eye = mc.player.getEyePosition();
        return ArPanelMoveRules.MoveRules.withinPlayerReach(eye.x, eye.y, eye.z,
            panel.getX(), panel.getY(), panel.getZ());
    }

    private static boolean stillWaiting(Minecraft mc, ArPanelJoinPacket request) {
        return mc.screen == null && mc.player != null && mc.player.isAlive()
            && System.currentTimeMillis() <= pendingOpenDeadline
            && world.getEntity(request.panelId()) instanceof ArPanelEntity panel && panel.isAlive()
            && panel.getUUID().equals(request.panelUuid()) && panel.getGraphPos().equals(request.pos())
            && inReach(mc, panel);
    }

    /** 只消费对应本次右键的占用回复。 / Consume only a busy reply for this specific click. */
    static boolean refused(ArPanelFeedPacket reply) {
        var request = pendingJoin;
        if (request == null || request.panelId() != reply.panelId() || request.sessionId() != reply.sessionId()
                || !request.panelUuid().equals(reply.panelUuid())) return false;
        pendingJoin = null;
        return true;
    }

    // 已获批的回执可能还在路上。只退出对应的申请，不影响后来打开的面板。
    // A grant may be in flight. Withdraw precisely this request, never a subsequent opening.
    private static void abandonJoin(Minecraft mc) {
        var request = pendingJoin;
        pendingJoin = null;
        if (request != null && mc.getConnection() != null && mc.level == world)
            PacketDistributor.sendToServer(new ArPanelLeavePacket(request.pos(), request.panelId(),
                request.panelUuid(), request.sessionId(), false));
    }

    /** 召唤回包可能先于生成或重定位。重试只查本地位置，不反复请求 JOIN。
     *  The summon reply can beat spawn or repositioning. Retry only local lookups, never the JOIN. */
    public static void requestOpen(int entityId) {
        Minecraft mc = Minecraft.getInstance();
        useWorld(mc.level);
        pendingOpenId = -1;
        abandonJoin(mc);
        if (world == null || tryOpen(mc, entityId)) return;
        pendingOpenId = entityId;
        pendingOpenDeadline = System.currentTimeMillis() + OPEN_RETRY_MS;
    }

    /** 停止追踪即释放，维度切换也清空同坐标的副本。 / Release on untrack, including same-position dimension changes. */
    public static void clientTick() {
        Minecraft mc = Minecraft.getInstance();
        useWorld(mc.level);
        if (world == null) return;
        ArPanelStreams.tick(mc);
        long now = System.currentTimeMillis();
        if (!graphs.isEmpty()) {
            graphs.entrySet().removeIf(entry -> entry.getValue().prune(now, id ->
                world.getEntity(id) instanceof ArPanelEntity p && p.getGraphPos().equals(entry.getKey())
                    ? p.getUUID() : null));
            var active = GraphEditor.getActiveHost();
            if (active != null && !(active instanceof ArGraphScreen)) {
                var graph = graphs.get(active.getBlockPos());
                if (graph != null) followFullscreen(graph);
            }
        }
        if (pendingJoin != null && !stillWaiting(mc, pendingJoin)) {
            abandonJoin(mc);
            if (now > pendingOpenDeadline && mc.player != null && mc.screen == null) unavailable(mc);
        }
        if (pendingOpenId < 0) return;
        if (now > pendingOpenDeadline) {
            pendingOpenId = -1;
            if (mc.player != null) unavailable(mc);
        } else if (tryOpen(mc, pendingOpenId)) pendingOpenId = -1;
    }

    static boolean hasPendingOpen() { return pendingOpenId >= 0 || pendingJoin != null; }

    /** 离开世界，连同未到达实体的图一并清空。 / Drop all views on exit, including pending spawns. */
    public static void reset() {
        ArPanelStreams.reset();
        BlobRegistry.clearPanelTransfers();
        world = null;
        graphs.clear();
        pendingOpenId = -1;
        pendingJoin = null;
    }

    private static boolean tryOpen(Minecraft mc, int entityId) {
        if (mc.player != null && mc.level.getEntity(entityId) instanceof ArPanelEntity panel) {
            if (mc.screen instanceof ArGraphScreen screen && screen.targets(panel)) return true;
            if (!inReach(mc, panel)) return false;
            mc.setScreen(new ArGraphScreen(panel));
            return true;
        }
        return false;
    }
}
