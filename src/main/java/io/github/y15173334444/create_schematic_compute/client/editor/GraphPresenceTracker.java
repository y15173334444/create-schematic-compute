package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.ArPanelCadence;
import io.github.y15173334444.create_schematic_compute.client.ArPanelCursor;
import io.github.y15173334444.create_schematic_compute.network.GraphPresencePacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongSupplier;

/**
 * 普通图和显示布局共用临场状态。软锁直接读最新包，只有绘制位置做插值。
 * Both editors share presence. Locks read the latest packet directly. Only drawing interpolates.
 */
final class GraphPresenceTracker {
    private static final long SAMPLE_NS = 1_000_000_000L / GraphPresencePacket.UPDATES_PER_SECOND;
    private static final long HEARTBEAT_NS = 1_000_000_000L;
    private static final long TIMEOUT_NS = 30 * HEARTBEAT_NS;
    private final GraphEditor ed;
    private final LongSupplier clock;
    private final Map<UUID, GraphPresencePacket> remotePresences = new HashMap<>();
    private final Map<UUID, Motion> motions = new HashMap<>();
    private final ArPanelCadence cadence = new ArPanelCadence();
    private GraphPresencePacket lastSent;
    private long lastSentNs;

    GraphPresenceTracker(GraphEditor ed) {
        this(ed, System::nanoTime);
    }

    GraphPresenceTracker(GraphEditor ed, LongSupplier clock) {
        this.ed = ed;
        this.clock = clock;
    }

    // 图坐标留到绘制时再投影，接收方平移、缩放或改变窗口大小时无需等下一包。
    // Project graph coordinates at draw time so local pan, zoom and resize work between packets.
    record Point(float x, float y) {
        Point toward(Point target, float t) {
            if (t <= 0) return this;
            if (t >= 1) return target;
            return new Point(x + (target.x - x) * t, y + (target.y - y) * t);
        }
    }

    // 独立移动操作和指针都在一个采样周期内追上。 / An isolated move and a pointer catch up in one period.
    static float progress(long start, long now) {
        return Math.clamp((now - start) / (float) SAMPLE_NS, 0f, 1f);
    }

    private static final class Motion {
        Point from, target;
        long start, heard;

        void update(GraphPresencePacket previous, GraphPresencePacket next, long now) {
            var point = new Point(next.cursorX(), next.cursorY());
            // 不能在不同画布之间连线，也不从显示布局的隐藏哨兵滑入。
            // Never blend across canvases or from the hidden display cursor sentinel.
            if (previous == null || previous.mode() != next.mode()
                    || previous.ownerNodeId() != next.ownerNodeId() || now - heard >= TIMEOUT_NS
                    || next.mode() == 1 && (hidden(previous) || hidden(next))) {
                from = target = point;
            } else if (!point.equals(target)) {
                from = at(now);
                target = point;
                start = now;
            }
            heard = now;
        }

        private static boolean hidden(GraphPresencePacket p) {
            return p.cursorX() < 0 || p.cursorY() < 0;
        }

        Point at(long now) {
            return from == target ? target : from.toward(target, progress(start, now));
        }
    }

    /** True if any remote player is currently editing the given node (pixel editor etc).
     *  owner = 当前作用域（-1=主图，>0=封装节点 ID）/ current scope (-1=main graph, >0=encap node ID). */
    public boolean isNodeLocked(int nodeId, int owner) {
        for (var p : remotePresences.values()) {
            if (p.mode() != 0 || p.ownerNodeId() != owner) continue;
            if (p.editingNodeId() == nodeId) return true;
            if (p.selectedNodeIds() != null) {
                for (int id : p.selectedNodeIds())
                    if (id == nodeId) return true;
            }
        }
        return false;
    }

    /** 空名字表示离开，立即释放锁和插值状态。 / An empty name releases locks and motion immediately. */
    public void storeRemotePresence(GraphPresencePacket pkt) {
        UUID id = pkt.player();
        if (pkt.playerName() == null || pkt.playerName().isEmpty()) {
            remotePresences.remove(id);
            motions.remove(id);
            ed.dragStream.removePlayer(id);
            return;
        }
        var previous = remotePresences.put(id, pkt);
        motions.computeIfAbsent(id, ignored -> new Motion()).update(previous, pkt, clock.getAsLong());
    }

    /** 关屏时清除远端状态，下次打开首帧重新上报。 / Forget peers and send immediately on reopening. */
    public void clearRemotePresences() {
        remotePresences.clear();
        motions.clear();
        lastSent = null;
        cadence.reset();
    }

    Point position(UUID id, long now) {
        return motions.get(id).at(now);
    }

    /** 远端临场数据访问器（显示器布局界面的协作叠加层用）。
     *  Accessor for remote presences (used by the monitor screen's display-mode overlay). */
    public Map<UUID, GraphPresencePacket> getRemotePresences() {
        return remotePresences;
    }

    /** 封装占用判定：是否有其他玩家（节点编辑模式）正以 {@code encapId} 为所在作用域
     *  —— 删除封装节点前的守卫依据（与节点软锁同为建议性 presence 数据，服务端是纯中继）。
     *  Encapsulation occupancy: is any other player (node-editor mode) rooted inside
     *  {@code encapId} — the guard input for deleting an encapsulation node (same advisory
     *  presence trust level as the node soft lock; the server is a pure relay). */
    static boolean encapOccupied(Map<UUID, GraphPresencePacket> presences, int encapId) {
        if (encapId <= 0) return false;
        for (var p : presences.values()) {
            // 只认节点编辑模式（mode 0）；显示布局模式的 ownerNodeId 语义不同。
            // Node-editor mode only (mode 0); ownerNodeId means something else in display mode.
            if (p.mode() == 0 && p.ownerNodeId() == encapId) return true;
        }
        return false;
    }

    /** 实例便捷入口：按当前远端临场表判定。 / Instance convenience over the current table. */
    boolean encapOccupied(int encapId) { return encapOccupied(remotePresences, encapId); }

    /** 显示布局组件的软锁：其他玩家正在拖拽**或选中**该元素。
     *  选中即持锁（与节点模式「选中 = 软锁」语义一致）——此前只有拖动才锁、松手即解锁，
     *  但本端选择框还在，队友看到的是「无锁可抢」。
     *  Display-layout component soft lock: another player is dragging OR has selected the
     *  element. Selection holds the lock (matching the node editor's selection-lock
     *  semantics) — previously only a drag locked, release unlocked, while the local
     *  selection box was still up, so teammates saw a grabbable element. */
    public boolean isDisplayNodeLocked(int nodeId) { return isDisplayNodeLocked(nodeId, -1); }

    boolean isDisplayNodeLocked(int nodeId, int owner) {
        return displayNodeLocked(remotePresences, nodeId, owner);
    }

    /** 静态判定（无头可测）：mode 1 的拖拽 id 或选中 id 命中即锁；非法 id 恒不锁。
     *  Static policy (headless-testable): a mode-1 presence's dragged or selected id
     *  matching locks; invalid ids never lock. */
    static boolean displayNodeLocked(Map<UUID, GraphPresencePacket> presences, int nodeId) {
        return displayNodeLocked(presences, nodeId, -1);
    }

    static boolean displayNodeLocked(Map<UUID, GraphPresencePacket> presences, int nodeId, int owner) {
        if (nodeId <= 0) return false;
        for (var p : presences.values()) {
            if (p.mode() != 1 || p.ownerNodeId() != owner) continue;
            if (p.displayDraggedNodeId() == nodeId || p.selectedNodeId() == nodeId) return true;
        }
        return false;
    }

    /** 方块名软锁：是否有其他玩家正在编辑顶栏的方块名框。
     *  Graph-name soft lock: is another player editing the top-bar block-name box right now? */
    public boolean isGraphNameLocked() {
        for (var p : remotePresences.values())
            if (p.editingGraphName()) return true;
        return false;
    }

    /** 正在编辑方块名的那位玩家（无人编辑时为 null）—— 供锁定提示显示。
     *  The player editing the block name (null when nobody is) — for the lock hint. */
    public String graphNameEditingBy() {
        for (var p : remotePresences.values())
            if (p.editingGraphName()) return p.playerName();
        return null;
    }

    /** 清理断线玩家。 / Expire peers that disconnected without sending a leave. */
    public void cleanupStalePresences() {
        long now = clock.getAsLong();
        var it = motions.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            if (now - entry.getValue().heard >= TIMEOUT_NS) {
                remotePresences.remove(entry.getKey());
                ed.dragStream.removePlayer(entry.getKey());
                it.remove();
            }
        }
    }

    /** Check if a node is selected/edited by another player in the same scope (soft lock).
     *  owner = 当前作用域（-1=主图，>0=封装节点 ID）/ current scope (-1=main graph, >0=encap node ID). */
    boolean isNodeLockedByOther(int nodeId, int owner) {
        for (var rp : remotePresences.values()) {
            if (rp.mode() != 0 || rp.ownerNodeId() != owner) continue;
            if (rp.selectedNodeId() == nodeId || rp.editingNodeId() == nodeId) return true;
            if (rp.selectedNodeIds() != null) {
                for (int id : rp.selectedNodeIds())
                    if (id == nodeId) return true;
            }
        }
        return false;
    }

    /** 在本帧输入完成后采样，静止时低频保活。 / Sample after input and send only heartbeats at rest. */
    public void sendPresenceIfNeeded() {
        var packet = sample();
        if (packet != null) PacketDistributor.sendToServer(packet);
    }

    // 选区变化即上报。未变时复用上一份只读 ID 列表，避免每帧复制大选区。
    // Send selection changes promptly and reuse the last immutable ID array between changes.
    private boolean sameSelection(int[] ids) {
        if (ids == null || ids.length != ed.selectedNodes.size()) return false;
        int i = 0;
        for (var node : ed.selectedNodes) if (ids[i++] != node.id) return false;
        return true;
    }

    /** 共用显示画布上的选中组件可能不在当前节点图。拖动流和存在包必须使用同一归属。
     *  A selected layer can belong to another graph. Drag and presence packets share its owner. */
    int currentOwner() {
        if (ed.host.getPresenceMode() != 1) return ed.ownerNodeId();
        var source = ed.host.displayToolsSource();
        return source == null ? -1 : source.selectedLayerOwner();
    }

    GraphPresencePacket sample() {
        long now = clock.getAsLong();
        int owner = currentOwner();
        byte mode = (byte) ed.host.getPresenceMode();
        boolean display = mode == 1;
        boolean nameEdit = ed.isGraphNameEditing();
        int selected = display ? ed.host.getPresenceSelectedNodeId()
            : ed.selectedNode == null ? -1 : ed.selectedNode.id;
        int editing = !display && selected >= 0 && ed.expandedNodeIds.contains(selected) ? selected : -1;
        int drag = display ? ed.host.getPresenceDraggedNodeId() : -1;
        boolean wiring = !display && ed.draggingWire;
        int source = wiring ? ed.wireFromNode : -1;
        int pin = wiring ? ed.wireFromPin : -1;
        var last = lastSent;
        boolean selectionChanged = !display && (last == null || !sameSelection(last.selectedNodeIds()));
        boolean discrete = last == null || mode != last.mode() || owner != last.ownerNodeId()
            || selected != last.selectedNodeId() || editing != last.editingNodeId() || selectionChanged
            || drag != last.displayDraggedNodeId() || nameEdit != last.editingGraphName()
            || source != last.wireFromNode() || pin != last.wireFromPin();
        if (discrete) cadence.reset();
        if (!cadence.due(now, GraphPresencePacket.UPDATES_PER_SECOND)) return null;

        float x = display ? ed.host.getPresenceCursorX() : ed.s2cX(ed.lastMouseX);
        float y = display ? ed.host.getPresenceCursorY() : ed.s2cY(ed.lastMouseY);
        if (!discrete && x == last.cursorX() && y == last.cursorY() && now - lastSentNs < HEARTBEAT_NS)
            return null;

        int[] ids = display ? null : selectionChanged
            ? ed.selectedNodes.stream().mapToInt(n -> n.id).toArray() : last.selectedNodeIds();
        // 拖线自由端和光标来自同一坐标，避免事件顺序造成一帧偏差。
        // Use one sample for the free wire end and the pointer regardless of mouse event order.
        lastSentNs = now;
        lastSent = new GraphPresencePacket(ed.host.getBlockPos(), ed.host.getPlayerUUID(), ed.host.getPlayerName(),
            owner, x, y, selected, editing, source, pin, wiring ? x : 0, wiring ? y : 0, ids, mode, drag, nameEdit);
        return lastSent;
    }

    static int playerColor(UUID player) {
        return 0xFF000000 | player.hashCode();
    }

    /** 先画拖线，再画圆角指针与姓名，最后画在线列表。
     *  Draw wire previews first, then named pointers and the online list. */
    public void renderPresenceOverlay(GuiGraphics g) {
        cleanupStalePresences();
        if (remotePresences.isEmpty()) return;
        var mc = Minecraft.getInstance();
        int sw = ed.host.canvasWidth();
        long now = clock.getAsLong();
        // Render remote dragging wires (same scope only)
        for (var e : remotePresences.entrySet()) {
            var p = e.getValue();
            if (p.mode() != 0 || p.wireFromNode() < 0) continue;
            if (p.ownerNodeId() != ed.ownerNodeId()) continue; // 不同作用域不画 / skip different scopes
            var graph = ed.getGraph();
            var fn = graph.findNode(p.wireFromNode());
            if (fn == null) continue;
            int color = playerColor(p.player());
            // 锚点与曲线取点走 WireGeometry（与本地渲染/命中同源）/ anchors and curve
            // sampling via WireGeometry (shared with local render and hit-testing)
            var from = WireGeometry.fromAnchor(fn, p.wireFromPin(), ed.zoom);
            // 源端同样由吸附节点原点派生（与本地拖拽预览同口径，抖动治理 JIT-1）
            // The source end derives from the snapped node origin too (same rule as the local
            // drag preview, jitter fix JIT-1)
            float fromX = ScreenTransform.anchorX(ed::c2sX, fn, from, ed.zoom);
            float fromY = ScreenTransform.anchorY(ed::c2sY, fn, from, ed.zoom);
            var end = position(p.player(), now);
            float toX = ed.c2sX(end.x()), toY = ed.c2sY(end.y());
            float dist = (float)Math.sqrt((toX-fromX)*(toX-fromX)+(toY-fromY)*(toY-fromY));
            int steps = Math.max(10, (int)(dist * 0.15f));
            // 画线走共享的连线发射（旋转四边形 + pose 局部宽，与本地拖拽预览同观感；
            // NodeWireRenderer.drawWire 一批一收）。
            // The preview rides the shared wire emission (rotated quads + pose-local width,
            // same look as the local drag preview; NodeWireRenderer.drawWire = one batch).
            NodeWireRenderer.drawWire(g, fromX, fromY, toX, toY, ed.zoom, steps, color);
        }
        // Render remote cursors (same scope only; skip display-layout presences — the monitor
        // screen renders those on its own display-area overlay)
        // 渲染远端光标（仅同作用域；跳过显示布局的临场数据——由显示器界面自行渲染）
        for (var e : remotePresences.entrySet()) {
            var p = e.getValue();
            if (p.ownerNodeId() != ed.ownerNodeId()) continue; // 不同作用域不显示光标 / skip different scopes
            if (p.mode() == 1) continue; // 显示布局模式的光标由 MonitorScreen 渲染 / display-mode cursors render on MonitorScreen
            var cursor = position(p.player(), now);
            float sx = ed.c2sX(cursor.x()), sy = ed.c2sY(cursor.y());
            if (sx < -20 || sx > sw + 20 || sy < -20 || sy > ed.host.canvasHeight() + 20) continue;
            ArPanelCursor.drawPeer(g, sx, sy, p.playerName(), playerColor(p.player()));
        }
        // Online player list — right side, below toolbar, vertical
        var players = new java.util.ArrayList<String>();
        players.add("● " + ed.host.getPlayerName());
        for (var p : remotePresences.values()) players.add(p.playerName());
        int maxW = 0;
        for (var name : players) maxW = Math.max(maxW, mc.font.width(name));
        // 右缘让开侧边栏图标条；顶栏退役后贴 24 起 / clears the sidebar rail; starts at 24 now
        int right = sw - ed.sidebar.width() - 4;
        int lx = right - maxW - 8, ly = 24;
        g.fill(lx, ly, right, ly + 2 + players.size() * 12, 0xAA222222);
        for (int i = 0; i < players.size(); i++) {
            int color = i == 0 ? 0xFFFFFF88 : 0xFFCCCCCC;
            g.drawString(mc.font, players.get(i), lx + 4, ly + 2 + i * 12, color);
        }
    }
}
