package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.GraphOp;
import io.github.y15173334444.create_schematic_compute.graph.NbsSong;
import io.github.y15173334444.create_schematic_compute.graph.NodeConnection;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.OpExecutor;
import io.github.y15173334444.create_schematic_compute.graph.OpType;
import io.github.y15173334444.create_schematic_compute.network.SongSync;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 图 op 撤销/重做历史（自 {@link GraphEditor} 拆分，docs/gui-decomposition-plan.md 步骤 6c）：
 * per-player op 撤销栈 / 重做栈（{@code undoStack2} / {@code redoStack2}，上限 100）、
 * 批量撤销组（{@code beginUndoBatch} / {@code endUndoBatch} / {@code resetBatch}——信号发生器
 * 模式切换等多步操作记为一个原子单元）、反向 op 生成（{@code reverseOp}——按 OpType 逐个求逆）、
 * 撤销/重做执行（{@code opUndo} / {@code opRedo}——OpExecutor.apply + sendOp 同步协作者）、
 * 服务端 ID 重映射（{@code remapNodeId}——ADD_NODE_REQUEST 的 ACK 把临时 ID 重映射为真实 ID，
 * 同步更新栈内 op、选中集、展开集、编辑态与拖拽状态）。
 * The graph op undo/redo history (split out of {@link GraphEditor}, roadmap step 6c): the
 * per-player op undo/redo stacks (cap 100), batch undo groups (multi-step actions such as the
 * debug generator's mode switch record as one atomic unit), reverse-op generation per OpType,
 * undo/redo execution (OpExecutor.apply + sendOp to collaborators), and the server ID remap
 * (ADD_NODE_REQUEST ACK rewires temp IDs across the stacks, selection, expansion, edit states
 * and drag state).
 *
 * <p>操作的宿主决定撤销、重做与回执的目标图。历史条目保存的 ID 随服务端回执更新。
 * The recorded owner determines where to undo, redo and apply an ACK. History follows server IDs.</p>
 */
final class GraphOpHistory {
    /** 独立 logger：不引用 (root) 包的 @Mod 类——其静态初始化依赖 MC 注册表，
     *  而 LoggerFactory 不依赖注册表，headless/JUnit 下也能安全完成类初始化。日志名为本类 FQCN。
     *  Same-name standalone logger: never references the @Mod class — its static init needs
     *  the Minecraft registries, while LoggerFactory does not, so class init stays safe in
     *  plain JUnit too. The log name is this class's FQCN. */
    private static final Logger LOGGER = LoggerFactory.getLogger(GraphOpHistory.class);

    private final GraphEditor ed;

    GraphOpHistory(GraphEditor ed) {
        this.ed = ed;
    }

    /**
     * <p>
     * Op references are mutable (for server-assigned ID remapping). Old values (x, y, val, str)
     * are captured at record time so the reverse op can restore prior state without re-reading the graph.
     * Op 引用是可变的（用于服务端分配的 ID 重映射）。旧值（x, y, val, str）在记录时捕获，
     * 使反向 op 无需重新读取图即可恢复先前状态。
     */
    private static final class UndoEntry {
        io.github.y15173334444.create_schematic_compute.graph.GraphOp op; // mutable for ID remapping
        final float oldX, oldY, oldVal;
        final String oldStr;
        boolean copiedChild;
        NbsSong copiedSong;
        boolean placeholderChange;
        GraphOp previousSource;
        java.util.List<GraphOp> cutOuter;
        final java.util.List<UndoEntry> batch; // null = single op; non-null = batch marker
        UndoEntry(io.github.y15173334444.create_schematic_compute.graph.GraphOp op,
                  float oldX, float oldY, float oldVal, String oldStr) {
            this.op = op; this.oldX = oldX; this.oldY = oldY; this.oldVal = oldVal; this.oldStr = oldStr;
            this.batch = null;
        }
        UndoEntry(java.util.List<UndoEntry> batch) { this.op = null; this.oldX = this.oldY = this.oldVal = 0; this.oldStr = null; this.batch = batch; }
        boolean isBatch() { return batch != null; }
    }
    private final java.util.ArrayDeque<UndoEntry> undoStack2 = new java.util.ArrayDeque<>();
    private final java.util.ArrayDeque<UndoEntry> redoStack2 = new java.util.ArrayDeque<>();

    /** 撤销栈深度（包级只读探针，测试与「文件」面板动作面用）。
     *  Undo stack depth (package-private read-only probe for tests and the Files action face). */
    int undoDepth() { return undoStack2.size(); }
    private static final int MAX_UNDO2 = 100;
    private int batchDepth = 0;
    private final java.util.List<UndoEntry> currentBatch = new java.util.ArrayList<>();

    /** Start a batch undo group. All recordOp calls between begin/end are
     *  treated as one atomic undo unit (one Ctrl+Z undoes the whole group).
     *  开始批量撤销组。begin/end 之间的所有 recordOp 调用被视为一个原子撤销单元。 */
    void beginUndoBatch() {
        if (batchDepth > 0) { batchDepth = 0; currentBatch.clear(); } // safety: discard stale batch
        batchDepth++;
    }
    /** End a batch undo group. / 结束批量撤销组。 */
    void endUndoBatch() {
        if (batchDepth <= 0) return;
        batchDepth--;
        if (batchDepth == 0 && !currentBatch.isEmpty()) {
            undoStack2.add(new UndoEntry(new java.util.ArrayList<>(currentBatch)));
            while (undoStack2.size() > MAX_UNDO2) undoStack2.removeFirst();
            currentBatch.clear();
            redoStack2.clear();
        }
    }
    /** 撤销父节点时子图整体消失。重做须按原次序重建子图，并沿用回执改号。
     *  Undo removes the whole subgraph with its parent. Redo replays the child ops in order with remapped IDs. */
    void recordCopiedChild(GraphOp op) {
        var entry = new UndoEntry(op, 0, 0, 0, null);
        entry.copiedChild = true;
        if (op.type() == OpType.SET_SONG) {
            // 上传引用只能消费一次。保留复制当时的曲目，避开后续编辑。
            // Upload references are single-use. Isolate the copied song from subsequent edits.
            var graph = ed.graphForOwner(op.ownerNodeId());
            var node = graph == null ? null : graph.findNode(op.targetNodeId());
            if (node == null || node.type != NodeType.MUSIC || node.song == null) return;
            entry.copiedSong = node.song.copy();
        }
        currentBatch.add(entry);
    }

    /** Abandon any incomplete batch (called at start of new actions to prevent stack freeze).
     *  丢弃任何未完成的批量组（在新操作开始时调用，防止栈冻结）。 */
    void resetBatch() {
        if (batchDepth > 0) { batchDepth = 0; currentBatch.clear(); }
    }

    /** Record an emitted op for per-player undo. Call AFTER sendOp.
     *  If inside a batch, the op is deferred until endUndoBatch(). */
    void recordOp(io.github.y15173334444.create_schematic_compute.graph.GraphOp op,
                          float oldX, float oldY, float oldVal, String oldStr) {
        // 重做恢复原节点，不能重新申请一个 ID。回执到达前先保存本地号，随后与连线一起改号。
        // Redo restores the original node. Store the local ID until the ACK rekeys it and its wires.
        if (op.type() == OpType.ADD_NODE_REQUEST) {
            op = new GraphOp(OpType.ADD_NODE, op.graphPos(), op.ownerNodeId(), op.tempId(),
                0, op.nodeType(), op.x(), op.y(), 0, 0, 0, 0, 0, 0f,
                op.stringValue(), 0, 0, 0, 0, null, 0, 0, 0, null, 0L, op.actor(), 0, null, op.customNodeId());
        }
        push(new UndoEntry(op, oldX, oldY, oldVal, oldStr));
    }

    // 仅保留受影响封装的外线。旧源和被剪的外线随原手势撤销。
    // Capture only this box's wires. Restore its old driver and pruned outer wires with the gesture.
    record BeforeWire(java.util.List<NodeConnection> outer, GraphOp previousSource) {}

    BeforeWire beforeWireChange(int targetId) {
        int owner = ed.ownerNodeId();
        if (owner < 0) return null;
        var outer = new java.util.ArrayList<NodeConnection>();
        for (var c : ed.host.getGraph().storedConnections())
            if (c.fromId == owner || c.toId == owner) outer.add(c);
        var child = ed.getGraph();
        var target = child.findNode(targetId);
        GraphOp previous = null;
        if (target != null && target.type == NodeType.ENCAP_OUTPUT) {
            for (var c : child.connections) if (c.toId == targetId) {
                previous = restoreWire(c, owner);
                break;
            }
        }
        return new BeforeWire(outer, previous);
    }

    private GraphOp restoreWire(NodeConnection c, int owner) {
        return GraphOp.addConn(ed.host.getBlockPos(), owner, c.fromId, c.fromPin,
            c.toId, c.toPin, c.fromPinId, c.toPinId, ed.host.getPlayerUUID());
    }

    void recordWireChange(BeforeWire before, GraphOp op, boolean inactive) {
        var entry = new UndoEntry(op, 0, 0, 0, null);
        entry.placeholderChange = inactive;
        if (before != null) {
            ed.rebuildParentCacheIfInSubGraph();
            entry.previousSource = before.previousSource();
            var root = ed.host.getGraph();
            var retained = new java.util.HashSet<>(root.storedConnections());
            for (var wire : before.outer()) {
                if (retained.contains(wire)) continue;
                if (root.isInactiveConnection(wire)) entry.placeholderChange = true;
                if (entry.cutOuter == null) entry.cutOuter = new java.util.ArrayList<>();
                entry.cutOuter.add(restoreWire(wire, -1));
            }
        }
        push(entry);
    }

    /** 拒绝回执只撤回仍在图上的那条预览。换源时先尝试原子恢复，以免同型外线短暂回灰。
     *  Revert only the rejected preview. Restore a prior driver atomically to keep same-type outer wires. */
    void rejectWire(NodeGraph graph, GraphOp receipt) {
        UndoEntry preview = null;
        var pins = GraphOp.parseConnPinIds(receipt.stringValue());
        for (var it = undoStack2.descendingIterator(); it.hasNext();) {
            var entry = it.next();
            if (entry.isBatch()) continue;
            var op = entry.op;
            if (op.type() != OpType.ADD_CONN || op.ownerNodeId() != receipt.ownerNodeId()
                    || op.fromId() != receipt.fromId() || op.toId() != receipt.toId()) continue;
            if (pins != null ? !receipt.stringValue().equals(op.stringValue())
                    : op.fromPin() != receipt.fromPin() || op.toPin() != receipt.toPin()) continue;
            preview = entry;
            it.remove();
            break;
        }
        boolean present = graph.connections.stream().anyMatch(c -> c.fromId == receipt.fromId()
            && c.toId == receipt.toId()
            && (pins != null && pins[0] != null ? pins[0].equals(c.fromPinId) : c.fromPin == receipt.fromPin())
            && (pins != null && pins[1] != null ? pins[1].equals(c.toPinId) : c.toPin == receipt.toPin()));
        if (!present) return;
        if (preview != null && preview.previousSource != null
                && OpExecutor.encapWireAllowed(graph, preview.previousSource)) {
            OpExecutor.apply(graph, preview.previousSource);
        } else if (pins != null && pins[0] != null && pins[1] != null) {
            graph.removeConnectionByPinIds(receipt.fromId(), pins[0], receipt.toId(), pins[1]);
        } else {
            graph.removeConnection(receipt.fromId(), receipt.fromPin(), receipt.toId(), receipt.toPin());
        }
        if (receipt.ownerNodeId() >= 0) ed.host.getGraph().invalidateTopo();
        if (preview != null && preview.cutOuter != null)
            for (var outer : preview.cutOuter) OpExecutor.apply(ed.host.getGraph(), outer);
    }

    // 普通 ADD_NODE/ADD_CONN 无法恢复占位数据。保留这一步，避免 Ctrl+Z 误撤上一个操作。
    // Normal add ops cannot restore missing data. Keep a step so Ctrl+Z never undoes an unrelated edit.
    void recordPlaceholderChange(GraphOp op) {
        var entry = new UndoEntry(op, 0, 0, 0, null);
        entry.placeholderChange = true;
        push(entry);
    }

    private void push(UndoEntry entry) {
        if (batchDepth > 0) {
            currentBatch.add(entry);
        } else {
            undoStack2.add(entry);
            while (undoStack2.size() > MAX_UNDO2) undoStack2.removeFirst();
            redoStack2.clear();
        }
    }

    /** Generate the reverse op for an undo entry, or null if not reversible. */
    private io.github.y15173334444.create_schematic_compute.graph.GraphOp reverseOp(UndoEntry e) {
        if (e.previousSource != null) return e.previousSource;
        var op = e.op;
        var bp = op.graphPos();
        int oid = op.ownerNodeId();
        var uid = op.actor();
        return switch (op.type()) {
            case ADD_NODE -> new io.github.y15173334444.create_schematic_compute.graph.GraphOp(
                io.github.y15173334444.create_schematic_compute.graph.OpType.REMOVE_NODE, bp, oid, op.targetNodeId(), uid);
            case REMOVE_NODE -> {
                // CUSTOM（公开 API 波 1 批 C）：撤销恢复的 ADD_NODE 必须携带快照里的 cid
                //（快照类型门要求一致；内置类型该位 null）。cid 从撤销快照字符串里解析
                //（快照 = GraphNode.save 产物，CUSTOM 必写 cid）。
                // CUSTOM (wave 1 batch C): the undo-restore ADD_NODE must carry the
                // snapshot's cid (the snapshot type gate demands a match; built-ins keep
                // null). The cid parses out of the undo snapshot string (a GraphNode.save
                // product; CUSTOM always writes cid).
                var restoredType = io.github.y15173334444.create_schematic_compute.graph.NodeType.values()[(int)e.oldVal];
                String cid = null;
                if (restoredType == io.github.y15173334444.create_schematic_compute.graph.NodeType.CUSTOM
                    && e.oldStr != null && e.oldStr.charAt(0) == '{') {
                    try {
                        var tag = net.minecraft.nbt.TagParser.parseTag(e.oldStr);
                        if (tag.contains("cid", net.minecraft.nbt.Tag.TAG_STRING)) cid = tag.getString("cid");
                    } catch (Exception ignored) { /* 解析失败 = 空壳恢复（既有口径） */ }
                }
                yield new io.github.y15173334444.create_schematic_compute.graph.GraphOp(
                    io.github.y15173334444.create_schematic_compute.graph.OpType.ADD_NODE, bp, oid, op.targetNodeId(),
                    op.tempId(), restoredType, e.oldX, e.oldY, 0, 0, 0, 0, 0, 0f,
                    e.oldStr, 0, 0, 0, 0, null, 0, 0, 0,
                    net.minecraft.world.item.ItemStack.EMPTY, 0L, uid, 0, null, cid);
            }
            case MOVE_NODE -> io.github.y15173334444.create_schematic_compute.graph.GraphOp.moveNode(bp, oid, op.targetNodeId(), e.oldX, e.oldY, uid);
            case ADD_CONN -> {
                var pids = io.github.y15173334444.create_schematic_compute.graph.GraphOp.parseConnPinIds(op.stringValue());
                yield io.github.y15173334444.create_schematic_compute.graph.GraphOp.removeConn(bp, oid,
                    op.fromId(), op.fromPin(), op.toId(), op.toPin(),
                    pids != null ? pids[0] : null, pids != null ? pids[1] : null, uid);
            }
            case REMOVE_CONN -> {
                // 使用回执更新后的端点。/ Use the endpoints updated by the ACK.
                var pids = io.github.y15173334444.create_schematic_compute.graph.GraphOp.parseConnPinIds(op.stringValue());
                yield io.github.y15173334444.create_schematic_compute.graph.GraphOp.addConn(bp, oid,
                    op.fromId(), op.fromPin(), op.toId(), op.toPin(),
                    pids != null ? pids[0] : null, pids != null ? pids[1] : null, uid);
            }
            case SET_PARAM -> io.github.y15173334444.create_schematic_compute.graph.GraphOp.setParam(bp, oid, op.targetNodeId(), op.paramIndex(), e.oldVal, uid);
            case SET_FORMULA -> io.github.y15173334444.create_schematic_compute.graph.GraphOp.setFormula(bp, oid, op.targetNodeId(), e.oldStr, uid);
            case SET_DISPLAY_TEXT -> new io.github.y15173334444.create_schematic_compute.graph.GraphOp(
                io.github.y15173334444.create_schematic_compute.graph.OpType.SET_DISPLAY_TEXT, bp, oid, op.targetNodeId(),
                0, null, 0f, 0f, 0, 0, 0, 0, 0, 0f,
                e.oldStr, 0, 0, 0, 0, null, 0, 0, 0,
                net.minecraft.world.item.ItemStack.EMPTY, 0L, uid);
            // SET_CUSTOM_TEXT 逆 op：oldStr = 覆盖前的文本（recordOp 在响应器里捕获）。
            // SET_CUSTOM_TEXT's reverse: oldStr = the text before the overwrite (captured
            // by recordOp in the responder).
            case SET_CUSTOM_TEXT -> new io.github.y15173334444.create_schematic_compute.graph.GraphOp(
                io.github.y15173334444.create_schematic_compute.graph.OpType.SET_CUSTOM_TEXT, bp, oid, op.targetNodeId(),
                0, null, 0f, 0f, 0, 0, 0, 0, op.paramIndex(), 0f,
                e.oldStr, 0, 0, 0, 0, null, 0, 0, 0,
                net.minecraft.world.item.ItemStack.EMPTY, 0L, uid);
            case SET_COMMENT_SIZE -> io.github.y15173334444.create_schematic_compute.graph.GraphOp.setCommentSize(
                bp, oid, op.targetNodeId(), e.oldX, e.oldY, uid);
            case SET_COMMENT_TEXT -> new io.github.y15173334444.create_schematic_compute.graph.GraphOp(
                io.github.y15173334444.create_schematic_compute.graph.OpType.SET_COMMENT_TEXT, bp, oid, op.targetNodeId(), 0, null, 0f, 0f,
                0, 0, 0, 0, 0, 0f, e.oldStr, 0, 0, 0, 0, null, 0, 0, 0,
                net.minecraft.world.item.ItemStack.EMPTY, 0L, uid);
            case SET_COMMENT_COLORS -> new io.github.y15173334444.create_schematic_compute.graph.GraphOp(
                io.github.y15173334444.create_schematic_compute.graph.OpType.SET_COMMENT_COLORS, bp, oid, op.targetNodeId(),
                0, null, 0f, 0f, 0, 0, 0, 0, 0, 0f,
                null, (int)e.oldX, (int)e.oldY, (int)e.oldVal, 0, null, 0, 0, 0,
                net.minecraft.world.item.ItemStack.EMPTY, 0L, uid);
            case SET_HOTBAR_ITEM -> io.github.y15173334444.create_schematic_compute.graph.GraphOp.setHotbarItem(
                bp, oid, op.targetNodeId(), op.hotbarSlot(),
                restoreItemFromNbt(e.oldStr), uid);
            case SET_IMAGE_FRAME_TOGGLE -> new io.github.y15173334444.create_schematic_compute.graph.GraphOp(
                io.github.y15173334444.create_schematic_compute.graph.OpType.SET_IMAGE_FRAME_TOGGLE, bp, oid, op.targetNodeId(),
                0, null, 0f, 0f, 0, 0, 0, 0, 0, 0f,
                null, 0, 0, 0, 0, null, 0, op.imageFrameIndex(), 0,
                net.minecraft.world.item.ItemStack.EMPTY, 0L, uid);
            case SET_IMAGE_SIZE -> io.github.y15173334444.create_schematic_compute.graph.GraphOp.setImageSize(
                bp, oid, op.targetNodeId(), (int)e.oldX, (int)e.oldY, uid);
            case SET_KEY_BINDING -> new io.github.y15173334444.create_schematic_compute.graph.GraphOp(
                io.github.y15173334444.create_schematic_compute.graph.OpType.SET_KEY_BINDING, bp, oid, op.targetNodeId(),
                0, null, 0f, 0f, 0, 0, 0, 0, 0, 0f,
                null, 0, 0, 0, 0, null, (int)e.oldVal, 0, 0,
                net.minecraft.world.item.ItemStack.EMPTY, 0L, uid);
            case SET_TEXT_COLOR -> io.github.y15173334444.create_schematic_compute.graph.GraphOp.setTextColor(
                bp, oid, op.targetNodeId(), (int)e.oldVal, uid);
            case SET_CTRL_POINTS -> {
                float[][] parsed = io.github.y15173334444.create_schematic_compute.graph.GraphOp.parseCtrlPoints(e.oldStr);
                yield parsed != null
                    ? io.github.y15173334444.create_schematic_compute.graph.GraphOp.setCtrlPoints(
                        bp, oid, op.targetNodeId(), parsed[0], parsed[1], uid)
                    : null;
            }
            case TOGGLE_BOOL -> new io.github.y15173334444.create_schematic_compute.graph.GraphOp(
                io.github.y15173334444.create_schematic_compute.graph.OpType.TOGGLE_BOOL, bp, oid, op.targetNodeId(), uid);
            // 当前态切换自反：逆 op = 再发一次切换（与 TOGGLE_BOOL 同款，无需旧值）
            // Current-state toggle is self-inverse: the reverse is another toggle (same as
            // TOGGLE_BOOL — no recorded old value needed).
            case TOGGLE_CUR_STATE -> new io.github.y15173334444.create_schematic_compute.graph.GraphOp(
                io.github.y15173334444.create_schematic_compute.graph.OpType.TOGGLE_CUR_STATE, bp, oid, op.targetNodeId(), uid);
            default -> null;
        };
    }

    /** Parse an ItemStack from its NBT string representation (saved via saveOptional).
     *  从 NBT 字符串表示中解析 ItemStack（通过 saveOptional 保存的）。
     *  @param nbtStr NBT 字符串 / NBT string
     *  @return 解析出的 ItemStack，失败时返回 EMPTY / parsed ItemStack, or EMPTY on failure */
    private static net.minecraft.world.item.ItemStack restoreItemFromNbt(String nbtStr) {
        if (nbtStr == null || nbtStr.isEmpty()) return net.minecraft.world.item.ItemStack.EMPTY;
        try {
            var tag = net.minecraft.nbt.TagParser.parseTag(nbtStr);
            if (tag instanceof net.minecraft.nbt.CompoundTag ct)
                return net.minecraft.world.item.ItemStack.parseOptional(
                    net.minecraft.client.Minecraft.getInstance().level.registryAccess(), ct);
        } catch (Exception e) {
            LOGGER.debug("restoreItemFromNbt failed", e);
        }
        return net.minecraft.world.item.ItemStack.EMPTY;
    }

    /** 撤销和重做按记录的宿主定位，切换画布不改变目标图。
     *  Undo and redo target the recorded owner even after a canvas switch. */
    private void applyAndSend(GraphOp op) {
        var graph = ed.graphForOwner(op.ownerNodeId(), op.type() == OpType.ADD_NODE);
        if (graph == null || (op.type() == OpType.ADD_NODE && graph.findNode(op.targetNodeId()) != null)) return;
        OpExecutor.apply(graph, op);
        if (op.ownerNodeId() >= 0) ed.host.getGraph().invalidateTopo();
        if (op.type() == OpType.REMOVE_NODE)
            ed.remoteApplier.afterNodeRemoval(op.ownerNodeId() == ed.ownerNodeId(), op.targetNodeId());
        if (op.type() == OpType.SET_PARAM && op.ownerNodeId() == ed.ownerNodeId())
            ed.remoteApplier.refreshField(op);
        ed.sendOp(op);
    }

    /** 被拒的临时号可被其他节点复用，不能再被旧历史引用。
     *  A rejected placeholder ID can be reused. Remove stale references from history. */
    void discardRejectedAdd(java.util.function.Predicate<GraphOp> rejected) {
        java.util.function.Predicate<UndoEntry> discard = e -> {
            if (!e.isBatch()) return rejected.test(e.op);
            e.batch.removeIf(child -> rejected.test(child.op));
            return e.batch.isEmpty();
        };
        undoStack2.removeIf(discard);
        redoStack2.removeIf(discard);
        currentBatch.removeIf(discard);
    }

    /** Undo last entry (single op or batch). One Ctrl+Z = one call.
     *  撤销最后一个条目（单条 op 或批量组）。一次 Ctrl+Z = 一次调用。 */
    void opUndo() {
        var entry = undoStack2.pollLast();
        if (entry == null) return;
        if (entry.placeholderChange || (entry.isBatch() && entry.batch.stream().anyMatch(child -> child.placeholderChange))) {
            ed.showActionBarError("gui.create_schematic_compute.missing_node.undo");
            return;
        }
        if (entry.isBatch()) {
            // Undo batch in reverse order (newest op first so positions cascade correctly)
            // 逆序撤销批量组中的 op（最新 op 先撤销，使位置级联正确）
            var batch = entry.batch;
            var redone = new java.util.ArrayList<UndoEntry>();
            for (int i = batch.size() - 1; i >= 0; i--) {
                var e = batch.get(i);
                if (e.copiedChild) {
                    redone.add(e);
                    continue;
                }
                var rev = reverseOp(e);
                if (rev != null) {
                    redone.add(e);
                    applyAndSend(rev);
                }
            }
            // 节点和内线都已恢复，才按稳定身份恢复外线。 / All inner wires must precede outer wires.
            for (var e : redone) if (e.cutOuter != null) e.cutOuter.forEach(this::applyAndSend);
            // Push entire batch as one redo entry
            java.util.Collections.reverse(redone);
            redoStack2.add(new UndoEntry(redone));
        } else {
            var rev = reverseOp(entry);
            if (rev != null) {
                redoStack2.add(entry);
                applyAndSend(rev);
                if (entry.cutOuter != null) entry.cutOuter.forEach(this::applyAndSend);
            }
        }
    }

    /** 每次重做按回执更新后的封装 ID 恢复曲目，并为服务端重新分片。
     *  Restore the song under its acknowledged owner and upload fresh chunks on every redo. */
    private void redoCopiedSong(UndoEntry entry) {
        var op = entry.op;
        var graph = ed.graphForOwner(op.ownerNodeId());
        var node = graph == null ? null : graph.findNode(op.targetNodeId());
        if (node == null || node.type != NodeType.MUSIC) return;
        node.song = entry.copiedSong.copy();
        graph.bumpGeneration();
        if (op.ownerNodeId() >= 0) ed.host.getGraph().invalidateTopo();
        SongSync.uploadBytes(op.graphPos(), op.ownerNodeId(), node.id, node.song.write(),
            op.actor(), ed.host::uploadSongChunk, ed::sendOp);
    }

    /** Redo last undone entry (single op or batch).
     *  重做上一个被撤销的条目（单条 op 或批量组）。
     *  Re-applies the most recent entry from the redo stack to the graph, and syncs via sendOp. */
    void opRedo() {
        var entry = redoStack2.pollLast();
        if (entry == null) return;
        if (entry.isBatch()) {
            var batch = entry.batch;
            var redone = new java.util.ArrayList<UndoEntry>();
            for (var e : batch) {
                redone.add(e);
                if (e.copiedSong != null) redoCopiedSong(e);
                else applyAndSend(e.op);
            }
            undoStack2.add(new UndoEntry(redone));
        } else {
            undoStack2.add(entry);
            applyAndSend(entry.op);
        }
    }

    /** 以建点请求的归属图为准。封装父节点属于主图，不得替换成同号的子节点。
     *  Resolve the graph from the add request. A same-ID child must never replace its parent. */
    void remapNodeId(int scope, int tid, int rid) {
        var graph = ed.graphForOwner(scope);
        if (graph == null) return;
        graph.nextNodeId = Math.max(graph.nextNodeId, rid + 1);
        if (graph.findNode(tid) != null) {
            graph.remapNodeId(tid, rid);
            if (graph == ed.userGraph()) ed.remapUiNodeId(tid, rid);
        }
        // 本地节点可能已被撤销，重做栈仍需要服务端 ID。
        // An optimistic undo can already have removed the node. Redo still needs the server ID.
        for (var entry : undoStack2) remapEntryOp(entry, scope, tid, rid);
        for (var entry : redoStack2) remapEntryOp(entry, scope, tid, rid);
        for (var entry : currentBatch) remapEntryOp(entry, scope, tid, rid);
    }

    private static void remapEntryOp(UndoEntry entry, int scope, int tid, int rid) {
        if (entry.isBatch()) {
            for (var child : entry.batch) remapEntryOp(child, scope, tid, rid);
        } else {
            entry.op = GraphEditor.remapOpIds(entry.op, tid, rid, scope);
            if (entry.previousSource != null)
                entry.previousSource = GraphEditor.remapOpIds(entry.previousSource, tid, rid, scope);
            if (entry.cutOuter != null)
                entry.cutOuter.replaceAll(op -> GraphEditor.remapOpIds(op, tid, rid, scope));
        }
    }
}
