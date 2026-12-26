package io.github.y15173334444.create_schematic_compute.client;

import io.github.y15173334444.create_schematic_compute.client.editor.HostGraphView;
import io.github.y15173334444.create_schematic_compute.graph.EvalSnapshot;
import io.github.y15173334444.create_schematic_compute.graph.NodeAllowance;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.network.ArPanelGraphPacket;
import io.github.y15173334444.create_schematic_compute.network.ArPanelGraphSnapshot;
import net.minecraft.core.BlockPos;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 当前客户端世界中，同坐标的所有面板共用一份图。图的寿命由实体追踪决定，和设备区块无关。
 * All panels for a position share a graph in this client world. Panel tracking, independent
 * of the device chunk, determines its lifetime.
 */
final class ArPanelGraph implements HostGraphView {
    private final BlockPos pos;
    private final Map<Integer, Watch> watchers = new HashMap<>();
    private NodeGraph graph;
    private String blockId;
    private NodeAllowance allowance;
    private boolean running;
    private int pending;
    private Map<Integer, Boolean> flipflops;
    private Map<Integer, Map<Integer, Boolean>> subFlipflops;
    private EvalSnapshot eval = EvalSnapshot.EMPTY;

    ArPanelGraph(BlockPos pos) { this.pos = pos; }

    /** 编辑权只接受本次打开的特定面板，位置相同不足以识别会话。
     *  Edit access requires this exact opening and panel, even at the same graph position. */
    static boolean matchesOpening(ArPanelGraphPacket reply, int session, int id, UUID uuid, BlockPos pos) {
        return session > 0 && session == reply.sessionId() && id == reply.panelId()
            && uuid.equals(reply.panelUuid()) && pos.equals(reply.pos());
    }

    // 首包可以早于实体，见过实体后则在停止追踪时立即回收。
    // The initial packet can beat the entity. After first sighting, reclaim immediately on untrack.
    private record Watch(UUID uuid, long deadline) {}

    void track(int id, UUID uuid, boolean present, long deadline) {
        watchers.put(id, new Watch(uuid, present ? 0 : deadline));
    }

    boolean tracks(int id, UUID uuid) {
        var watcher = watchers.get(id);
        return watcher != null && watcher.uuid().equals(uuid);
    }

    boolean prune(long now, java.util.function.IntFunction<UUID> liveUuid) {
        var it = watchers.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            var watch = entry.getValue();
            UUID live = liveUuid.apply(entry.getKey());
            if (watch.uuid().equals(live)) {
                if (watch.deadline() != 0) entry.setValue(new Watch(live, 0));
            } else if (live != null || now >= watch.deadline()) {
                it.remove();
            }
        }
        return watchers.isEmpty();
    }

    /** 只接受显式的服务端快照。若被阻止，待编辑结束后须索取新快照，旧快照不能延迟回放。
     *  Accept explicit snapshots only. If blocked, request fresh data after editing, never replay stale data. */
    boolean install(ArPanelGraphSnapshot snapshot, boolean dragging) {
        if (pending != 0 || dragging) return false;
        graph = snapshot.graph();
        blockId = snapshot.blockId();
        allowance = snapshot.allowance();
        running = snapshot.running();
        syncFlipflops(snapshot.flipflops(), snapshot.subFlipflops());
        eval = EvalSnapshot.EMPTY;
        return true;
    }

    String blockId() { return blockId; }

    /** 同图全屏编辑或设备重新整图同步时共享其引用，避免漏掉服务器不回播给发送者的修改。
     *  Share a fullscreen editor or freshly synced BE graph. Senders receive no op echo. */
    void followEditor(NodeGraph live) { graph = live; }

    void syncEval(EvalSnapshot snapshot) { eval = snapshot; }

    void syncFlipflops(Map<Integer, Boolean> states, Map<Integer, Map<Integer, Boolean>> subStates) {
        if (states != null) flipflops = states;
        if (subStates != null) subFlipflops = subStates;
    }

    @Override public BlockPos getBlockPos() { return pos; }
    @Override public NodeGraph getNodeGraph() { return graph; }
    @Override public NodeAllowance nodeAllowance() { return allowance; }
    @Override public int getPendingLocalOps() { return pending; }
    @Override public void setPendingLocalOps(int value) { pending = Math.max(0, value); }
    @Override public boolean isRunning() { return running; }
    @Override public void setRunning(boolean value) {
        running = value;
        if (!value) eval = EvalSnapshot.EMPTY;
    }
    @Override public EvalSnapshot getCachedEvalSnapshot() { return eval; }
    @Override public Map<Integer, Boolean> getFlipflopStates() { return flipflops; }
    @Override public Map<Integer, Boolean> peekSubStateFlipflops(int id) {
        return subFlipflops.getOrDefault(id, Map.of());
    }
}
