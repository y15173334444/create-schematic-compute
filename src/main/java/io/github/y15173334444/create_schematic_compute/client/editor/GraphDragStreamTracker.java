package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.ArPanelCadence;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.ScopedNode;
import io.github.y15173334444.create_schematic_compute.graph.GraphOp;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.network.GraphDragStreamPacket;
import io.github.y15173334444.create_schematic_compute.network.GraphDragStreamPacket.Entry;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * 渲染帧与 tick 共用拖动采样节拍。小选区按 24 Hz 发送，大选区按单包条目数降频、轮转。
 * 接收端只在渲染期间借用节点字段，帧末还原。松手时由编辑 op 提交最终几何。
 * Rendering and ticks share one drag clock. Small selections stream at 24 Hz, larger ones
 * slow down and rotate within the packet budget. Remote previews borrow node fields only
 * during rendering. Release ops commit the final geometry.
 */
final class GraphDragStreamTracker {
    private static final long SECOND_NS = 1_000_000_000L;
    private static final long KEEP_ALIVE_NS = 150_000_000L;
    static final long OVERLAY_TIMEOUT_NS = 500_000_000L;

    private final LongSupplier clockNs;
    private final Function<List<Entry>, GraphDragStreamPacket> packetFactory;
    private final Consumer<GraphDragStreamPacket> outbound;

    private final ArPanelCadence cadence = new ArPanelCadence();
    private int rate;
    private int rotateOffset;
    private GraphDragStreamPacket lastSent;
    private long lastSendNs;

    // 同号主图/子图及不同几何各自插值。同一字段只显示最后一个发送者的预览。
    // Scope and geometry separate colliding IDs. Only the latest sender owns each field.
    private record Slot(int owner, int nodeId, byte kind) { }
    private final Map<Slot, Live> overlays = new HashMap<>();
    private final List<Live> stash = new ArrayList<>();

    GraphDragStreamTracker(GraphEditor ed) {
        this(System::nanoTime,
            slice -> new GraphDragStreamPacket(ed.host.getBlockPos(), ed.host.getPlayerUUID(), ed.presence.currentOwner(), slice),
            pkt -> PacketDistributor.sendToServer(pkt));
    }

    /** 无头测试注入纳秒时钟和收发接缝。 / Inject a nanosecond clock and packet hooks for headless tests. */
    GraphDragStreamTracker(LongSupplier clockNs, Function<List<Entry>, GraphDragStreamPacket> packetFactory,
            Consumer<GraphDragStreamPacket> outbound) {
        this.clockNs = clockNs;
        this.packetFactory = packetFactory;
        this.outbound = outbound;
    }

    /** 到点才读取最新几何，避免每个渲染帧都复制整个选区。松手后没有待发的旧样本。
     *  Read geometry only when due, avoiding a full selection copy per frame. Nothing queues past release. */
    void sample(int count, Supplier<List<Entry>> latest) {
        if (count <= 0) {
            resetSender();
            return;
        }
        long now = clockNs.getAsLong();
        int hz = GraphDragStreamPacket.updatesPerSecond(count);
        // 被推开的节点数会变化。等当前窗口结束再换频，避免反复切换频率绕过节流。
        // The pushed set can grow or shrink. Finish the current window before changing rates.
        if (!cadence.due(now, rate == 0 ? hz : rate)) return;
        if (rate != 0 && rate != hz) cadence.due(now, hz);
        rate = hz;

        var entries = latest.get();
        if (entries == null || entries.isEmpty()) {
            resetSender();
            return;
        }
        int size = entries.size();
        int limit = GraphDragStreamPacket.MAX_ENTRIES_PER_PACKET;
        boolean rotating = size > limit;
        List<Entry> slice;
        if (rotating) {
            // 轮转不中断，静止时也让全选的 1024 个节点每 200 ms 都能续期。
            // Keep rotating even at rest, refreshing every node in a 1024-node graph within 200 ms.
            slice = new ArrayList<>(limit);
            for (int i = 0; i < limit; i++) slice.add(entries.get((rotateOffset + i) % size));
            rotateOffset = (rotateOffset + limit) % size;
        } else {
            rotateOffset = 0;
            slice = List.copyOf(entries);
        }
        var packet = packetFactory.apply(slice);
        if (!rotating && now - lastSendNs < KEEP_ALIVE_NS && packet.equals(lastSent)) return;
        outbound.accept(packet);
        lastSent = packet;
        lastSendNs = now;
    }

    private void resetSender() {
        cadence.reset();
        rate = rotateOffset = 0;
        lastSent = null;
    }

    /** 每个字段的两个分量共用一条时间线，保活只续期。帧影备份复用本对象，避免逐帧分配。
     *  Both components share a time line. Heartbeats renew only the timeout. Reuse the two
     *  saved fields for frame restoration without per-frame allocations. */
    private static final class Live {
        final Slot slot;
        final UUID player;
        long heardNs, startNs, durationNs;
        float fromA, fromB, targetA, targetB;
        float savedA, savedB;
        boolean initialized, released;
        GraphNode borrowed;

        Live(Slot slot, UUID player) {
            this.slot = slot;
            this.player = player;
        }

        boolean stale(long now) {
            // 收到松手操作后，插值一结束就归还显示权，避免挡住下一位玩家的拖动。
            // Retire a committed preview as soon as it lands so a new drag can take over.
            return now - heardNs >= OVERLAY_TIMEOUT_NS || (released && now - startNs >= durationNs);
        }

        void update(float a, float b, long now, long duration) {
            heardNs = now;
            if (durationNs != 0 && a == targetA && b == targetB) return;
            if (initialized) {
                // 用收包时的显示值接续，不依赖上一帧何时绘制。
                // Continue from the arrival-time sample, independent of the last render.
                float t = progress(now);
                fromA = lerp(fromA, targetA, t);
                fromB = lerp(fromB, targetB, t);
            }
            targetA = a;
            targetB = b;
            startNs = now;
            durationNs = duration;
        }

        private float progress(long now) {
            return (now - startNs) / (float) durationNs;
        }

        private static float lerp(float from, float to, float t) {
            return t >= 1f ? to : from + (to - from) * t;
        }

        void apply(GraphNode node, long now) {
            borrowed = node;
            switch (slot.kind()) {
                case GraphDragStreamPacket.KIND_COMMENT_SIZE -> { savedA = node.commentWidth; savedB = node.commentHeight; }
                case GraphDragStreamPacket.KIND_DISPLAY_LAYOUT -> { savedA = node.layoutX; savedB = node.layoutY; }
                default -> { savedA = node.x; savedB = node.y; }
            }
            if (!initialized) {
                fromA = savedA;
                fromB = savedB;
                initialized = true;
            }
            float t = progress(now);
            write(node, lerp(fromA, targetA, t), lerp(fromB, targetB, t));
        }

        void write(GraphNode node, float a, float b) {
            switch (slot.kind()) {
                case GraphDragStreamPacket.KIND_COMMENT_SIZE -> { node.commentWidth = a; node.commentHeight = b; }
                case GraphDragStreamPacket.KIND_DISPLAY_LAYOUT -> { node.layoutX = a; node.layoutY = b; }
                default -> { node.x = a; node.y = b; }
            }
        }
    }

    /** 每段插值持续一个发包周期。换人或超时后重新从图真值起步。
     *  Interpolate for one packet period. A new actor or a timeout restarts from graph truth. */
    void storeRemoteDrag(GraphDragStreamPacket pkt) {
        if (pkt.entries() == null || pkt.entries().isEmpty()) return;
        long now = clockNs.getAsLong();
        long duration = SECOND_NS / GraphDragStreamPacket.updatesPerSecond(pkt.entries().size());
        for (var e : pkt.entries()) {
            if (e.kind() != GraphDragStreamPacket.KIND_NODE_POS && e.kind() != GraphDragStreamPacket.KIND_COMMENT_SIZE
                    && e.kind() != GraphDragStreamPacket.KIND_DISPLAY_LAYOUT) continue;
            var slot = new Slot(pkt.ownerNodeId(), e.nodeId(), e.kind());
            var live = overlays.get(slot);
            if (live == null || !live.player.equals(pkt.player()) || live.stale(now)) {
                live = new Live(slot, pkt.player());
                overlays.put(slot, live);
            }
            live.released = false;
            if (e.kind() == GraphDragStreamPacket.KIND_COMMENT_SIZE) live.update(e.w(), e.h(), now, duration);
            else live.update(e.x(), e.y(), now, duration);
        }
    }

    /** 松手 op 接管同一玩家仍新鲜的预览。返回 true 表示由预览完成插值，避免重复启动 op 动画。
     *  A release op retargets its actor's fresh preview. True means the overlay handles the
     *  final interpolation so the editor can skip a second animation. */
    boolean adoptAuthoritative(GraphOp op) {
        byte kind = switch (op.type()) {
            case MOVE_NODE -> GraphDragStreamPacket.KIND_NODE_POS;
            case SET_COMMENT_SIZE -> GraphDragStreamPacket.KIND_COMMENT_SIZE;
            case SET_DISPLAY_LAYOUT -> GraphDragStreamPacket.KIND_DISPLAY_LAYOUT;
            default -> (byte) -1;
        };
        if (kind < 0) return false;
        var live = overlays.get(new Slot(op.ownerNodeId(), op.targetNodeId(), kind));
        if (live == null || !live.player.equals(op.actor())) return false;
        long now = clockNs.getAsLong();
        if (live.stale(now)) return false;
        live.update(op.x(), op.y(), now, live.durationNs);
        live.released = true;
        return true;
    }

    /** 显示布局据此重建绘制缓存。 / The display editor uses this to rebuild its render cache. */
    boolean hasFreshOverlay(int owner) {
        long now = clockNs.getAsLong();
        var it = overlays.values().iterator();
        while (it.hasNext()) {
            var live = it.next();
            if (live.stale(now)) it.remove();
            else if (live.slot.owner() == owner) return true;
        }
        return false;
    }

    /** 离开时只撤销该玩家的预览。 / On leave, discard only this player's previews. */
    void removePlayer(UUID player) {
        overlays.values().removeIf(live -> live.player.equals(player));
    }

    void clear() {
        overlays.clear();
        resetSender();
    }

    /** 只在渲染期间覆盖同作用域的字段，须在 finally 中调用 endFrame。
     *  Shadow same-scope fields only during rendering. Always call endFrame in a finally block. */
    void beginFrame(NodeGraph graph, int owner) {
        beginFrame(graph, owner, false);
    }

    /** 显示画布同时借用各图的布局坐标，不改节点图的几何。
     *  Preview layouts across the entire monitor, leaving wiring geometry alone. */
    boolean beginDisplayFrame(NodeGraph root) {
        beginFrame(root, -1, true);
        return !stash.isEmpty();
    }

    private void beginFrame(NodeGraph graph, int owner, boolean display) {
        long now = clockNs.getAsLong();
        var it = overlays.values().iterator();
        while (it.hasNext()) {
            var live = it.next();
            if (live.stale(now)) {
                it.remove();
                continue;
            }
            if (display ? live.slot.kind() != GraphDragStreamPacket.KIND_DISPLAY_LAYOUT
                    : live.slot.owner() != owner) continue;
            var node = display ? ScopedNode.find(graph, live.slot.owner(), live.slot.nodeId())
                : graph.findNode(live.slot.nodeId());
            if (node == null) continue;
            live.apply(node, now);
            stash.add(live);
        }
    }

    /** 即使预览在帧内被清理，也须归还图真值。 / Restore truth even if a preview was cleared mid-frame. */
    void endFrame(NodeGraph graph) {
        for (var live : stash) {
            live.write(live.borrowed, live.savedA, live.savedB);
            live.borrowed = null;
        }
        stash.clear();
    }

    // 测试观测面 / Test observations
    int overlayCount() { return overlays.size(); }
    boolean hasStash() { return !stash.isEmpty(); }
}
