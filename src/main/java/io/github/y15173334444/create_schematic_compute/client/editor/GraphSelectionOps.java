package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.CustomNodeRegistry;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.GraphOp;
import io.github.y15173334444.create_schematic_compute.graph.NodeConnection;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import java.util.List;

/** 选择/删除管线 — 删除（悬停/选中/连线）与 Ctrl+D 复制的完整语义面（功能面拆分刀 3，
 *  行为逐字搬迁）。复制走两相协议：ADD_NODE_REQUEST 换服务端真实 ID 后批量补发数据 op
 *  （PendingCopyGroup）；通用 temp-id 漏斗留在 GraphEditor（sendOp/remapNodeId）。
 *  Selection / delete pipelines — the full delete (hovered / selected / wire) and Ctrl+D
 *  duplicate semantics (feature-face split cut 3, verbatim move). Duplication runs a
 *  two-phase protocol: ADD_NODE_REQUEST trades temp IDs for real ones, then data ops
 *  flush as a batch (PendingCopyGroup); the generic temp-id funnel stays in GraphEditor
 *  (sendOp/remapNodeId).
 */
final class GraphSelectionOps {

    private final GraphEditor ed;

    GraphSelectionOps(GraphEditor ed) {
        this.ed = ed;
    }

    /** Save a node to NBT string for undo snapshot (REMOVE_NODE restore).
     *  将节点保存为 NBT 字符串，用于撤销快照（REMOVE_NODE 恢复）。 */
    private String saveNodeNbt(io.github.y15173334444.create_schematic_compute.graph.GraphNode node) {
        try {
            var lvl = net.minecraft.client.Minecraft.getInstance().level;
            if (lvl != null) return node.save(lvl.registryAccess()).toString();
        } catch (Exception e) {
            GraphEditor.LOGGER.debug("saveNodeNbt failed", e);
        }
        return "";
    }

    /**
     * Groups all nodes, connections, and data ops for a single Ctrl+D copy operation.
     * 将单次 Ctrl+D 复制操作的所有节点、连线和数据 op 分组。
     * <p>
     * Copy operations use a two-phase protocol: (1) send ADD_NODE_REQUEST for each cloned node,
     * (2) after server ACK assigns real IDs to all nodes, flush deferred data ops (params, formula,
     * connections, etc.) in a batch. This avoids data loss from stale local IDs.
     * 复制操作使用两阶段协议：(1) 为每个克隆节点发送 ADD_NODE_REQUEST，
     * (2) 在服务器 ACK 为所有节点分配真实 ID 后，批量发送延迟的数据 op（参数、公式、连线等）。
     * 这避免了因本地 ID 过期导致的数据丢失。
     */
    static class PendingCopyGroup {
        /** 待发送连线：tempIds + 稳定 pinId / pending wire: tempIds + stable pinIds */
        record PendingConn(int fromId, String fromPinId, int fromPin,
                           int toId, String toPinId, int toPin) {}
        // ACK 原地改写节点 id，复制组要保留原始临时键和复制顺序。
        // ACKs mutate node ids in place. Keep the original keys and copy order.
        final java.util.Map<Integer, GraphNode> nodes = new java.util.LinkedHashMap<>();
        final java.util.Map<Integer, Integer> tempToReal = new java.util.HashMap<>(); // -1 待定 / pending
        final java.util.List<PendingConn> conns = new java.util.ArrayList<>(); // tempIds + pinIds
        int oid;
        final net.minecraft.core.BlockPos gpos; final java.util.UUID uid;
        PendingCopyGroup(int oid, net.minecraft.core.BlockPos gpos, java.util.UUID uid) {
            this.oid = oid; this.gpos = gpos; this.uid = uid;
        }
        boolean allRemapped() { return !tempToReal.containsValue(-1); }
    }

    final java.util.Map<Integer, PendingCopyGroup> pendingCopyGroups = new java.util.HashMap<>();

    int nextCopyGroupId = 1;

    /** 只接收本图的回执。主图封装改号时，子图复制组跟随改号。
     *  Match replies within their graph. A renumbered main-graph owner carries its copy groups along. */
    void onNodeAssigned(int scope, int tid, int rid) {
        resolveCopyNode(scope, tid, rid);
    }

    /** 封装被拒则丢弃子图组；组内单点被拒时保留其余节点，跳过缺端点的连线。
     *  Drop groups under a rejected owner. For one rejected node, keep its peers and skip dangling wires. */
    void onNodeRejected(int scope, int tid) {
        resolveCopyNode(scope, tid, 0);
    }

    private void resolveCopyNode(int scope, int tid, int rid) {
        for (var it = pendingCopyGroups.values().iterator(); it.hasNext(); ) {
            var g = it.next();
            if (scope == -1 && g.oid == tid) {
                if (rid > 0) g.oid = rid;
                else it.remove();
                continue;
            }
            if (g.oid != scope || !g.tempToReal.replace(tid, -1, rid)) continue;
            if (rid == 0) {
                g.nodes.remove(tid);
                g.tempToReal.remove(tid);
            }
            if (g.allRemapped()) {
                it.remove();
                if (!g.nodes.isEmpty()) flushCopyGroup(g);
            }
        }
    }

    // 自定义参数相对新建初值补发，明确写入的零也可能是一次修改。
    // A copied custom value can differ from its creation default even when the value is zero.
    static void copyParams(GraphNode source, net.minecraft.core.BlockPos pos, int owner, int target,
                           java.util.UUID actor, java.util.function.Consumer<GraphOp> emit) {
        if (source.params == null) return;
        var spec = source.type == NodeType.CUSTOM ? CustomNodeRegistry.get(source.customId) : null;
        for (int i = 0; i < source.params.length; i++) {
            float initial = spec != null && i < spec.paramCount() ? spec.params().get(i).defaultNumber() : 0;
            if (source.params[i] != initial)
                emit.accept(GraphOp.setParam(pos, owner, target, i, source.params[i], actor));
        }
    }

    /** 服务端 ACK 到达后，发送复制节点的所有数据 op 和连接。
     *  Called after server ACK assigns real IDs to all nodes in a copy batch.
     *  Sends all data ops (params, formula, displayText, comment, image, debug) + connections. */
    void flushCopyGroup(PendingCopyGroup g) {
        for (var entry : g.nodes.entrySet()) {
            var dup = entry.getValue();
            int realId = g.tempToReal.get(entry.getKey());
            if (realId < 0) continue;
            copyParams(dup, g.gpos, g.oid, realId, g.uid, ed::sendOp);
            // 公式 / formula
            if (dup.type == io.github.y15173334444.create_schematic_compute.graph.NodeType.FORMULA && dup.formula != null && !dup.formula.isEmpty())
                ed.sendOp(io.github.y15173334444.create_schematic_compute.graph.GraphOp.setFormula(g.gpos, g.oid, realId, dup.formula, g.uid));
            // 频道名与引脚已随建点发送，补发旧文本会触发改名并覆盖订阅。
            // The add already carried the channel and pins. Stale text would rename the subscription.
            if (!dup.isChannelNode() && dup.displayText != null && !dup.displayText.isEmpty()) ed.sendOp(
                new io.github.y15173334444.create_schematic_compute.graph.GraphOp(
                    io.github.y15173334444.create_schematic_compute.graph.OpType.SET_DISPLAY_TEXT, g.gpos, g.oid, realId,
                    0, null, 0f, 0f, 0, 0, 0, 0, 0, 0f, dup.displayText, 0, 0, 0, 0, null, 0, 0, 0,
                    net.minecraft.world.item.ItemStack.EMPTY, 0L, g.uid));
            // 文字颜色 / text color
            if (dup.textColor != 0) ed.sendOp(
                io.github.y15173334444.create_schematic_compute.graph.GraphOp.setTextColor(g.gpos, g.oid, realId, dup.textColor, g.uid));
            // 物品栏 / hotbar items
            if (dup.itemParams != null) {
                for (int si = 0; si < dup.itemParams.length; si++) {
                    if (!dup.itemParams[si].isEmpty())
                        ed.sendOp(io.github.y15173334444.create_schematic_compute.graph.GraphOp.setHotbarItem(g.gpos, g.oid, realId, si, dup.itemParams[si], g.uid));
                }
            }
            // 信号频段 / signal bands
            if (!dup.isChannelNode() && dup.signalBands != null && !dup.signalBands.isEmpty())
                ed.sendOp(io.github.y15173334444.create_schematic_compute.graph.GraphOp.setBands(g.gpos, g.oid, realId, dup.signalBands, g.uid));
            if (dup.type == io.github.y15173334444.create_schematic_compute.graph.NodeType.COMMENT) {
                ed.sendOp(io.github.y15173334444.create_schematic_compute.graph.GraphOp.setCommentSize(g.gpos, g.oid, realId, dup.commentWidth, dup.commentHeight, g.uid));
                ed.sendOp(io.github.y15173334444.create_schematic_compute.graph.GraphOp.setCommentColors(g.gpos, g.oid, realId, dup.commentBgColor, dup.commentBorderColor, dup.commentTextColor, g.uid));
            }
            // 图像像素 / image pixels
            if ((dup.type == io.github.y15173334444.create_schematic_compute.graph.NodeType.IMAGE || dup.type == io.github.y15173334444.create_schematic_compute.graph.NodeType.IMAGE_SEQUENCE) && dup.imagePixels != null)
                ed.sendOp(io.github.y15173334444.create_schematic_compute.graph.GraphOp.setImagePixels(g.gpos, g.oid, realId, 0, dup.imagePixels, g.uid));
            // 图像序列剩余帧 / remaining image sequence frames
            if (dup.type == io.github.y15173334444.create_schematic_compute.graph.NodeType.IMAGE_SEQUENCE
                && dup.imageSequenceFrames != null && dup.imageSequenceFrames.size() > 1) {
                for (int fi = 1; fi < dup.imageSequenceFrames.size(); fi++) {
                    int[] frame = dup.imageSequenceFrames.get(fi);
                    if (frame != null)
                        ed.sendOp(io.github.y15173334444.create_schematic_compute.graph.GraphOp.setImagePixels(g.gpos, g.oid, realId, fi, frame, g.uid));
                }
            }
            // 曲目数据 / song data (MUSIC 节点数据面；SET_SONG 走 blob 分片 + 引用 op)
            if (dup.type == io.github.y15173334444.create_schematic_compute.graph.NodeType.MUSIC && dup.song != null)
                io.github.y15173334444.create_schematic_compute.network.SongSync.upload(
                    g.gpos, g.oid, realId, dup.song, g.uid, ed::sendOp);
            // DEBUG 控制点 / DEBUG control points
            if (dup.type == io.github.y15173334444.create_schematic_compute.graph.NodeType.DEBUG_SIGNAL_GEN && dup.curveX != null && dup.curveY != null
                && dup.curveX.length > 0)
                ed.sendOp(io.github.y15173334444.create_schematic_compute.graph.GraphOp.setCtrlPoints(g.gpos, g.oid, realId, dup.curveX, dup.curveY, g.uid));
            // 显示布局 / display layout (layoutX, layoutY, displayScale, displayRotation, moveScale)
            ed.sendOp(io.github.y15173334444.create_schematic_compute.graph.GraphOp.setDisplayLayout(
                g.gpos, g.oid, realId,
                dup.layoutX, dup.layoutY,
                dup.displayScale, dup.displayRotation,
                dup.moveScale, g.uid));
            // Z 序 / z-order (sortB)
            if (dup.sortB != 0) ed.sendOp(
                io.github.y15173334444.create_schematic_compute.graph.GraphOp.setZOrder(g.gpos, g.oid, realId, dup.sortB, g.uid));
            // 展开状态 / expand state
            if (dup.expanded) ed.sendOp(new io.github.y15173334444.create_schematic_compute.graph.GraphOp(
                io.github.y15173334444.create_schematic_compute.graph.OpType.EXPAND_NODE, g.gpos, g.oid, realId, g.uid));
        }
        // 发送内部连接（重映射 ID + 稳定 pinId）/ send internal connections (remapped IDs + stable pinIds)
        for (var c : g.conns) {
            int fromReal = g.tempToReal.getOrDefault(c.fromId(), -1);
            int toReal = g.tempToReal.getOrDefault(c.toId(), -1);
            if (fromReal >= 0 && toReal >= 0) {
                ed.sendOp(io.github.y15173334444.create_schematic_compute.graph.GraphOp.addConn(
                    g.gpos, g.oid, fromReal, c.fromPin(), toReal, c.toPin(),
                    c.fromPinId(), c.toPinId(), g.uid));
            }
        }
    }

    /** 把触及给定节点集的连线逐条摘下，并以 REMOVE_CONN（携带稳定 pinId）入同一撤销批 +
     *  同步协作者。必须在 removeNode **之前**调用——removeNode 会静默剪线、丢掉 pinId。
     *  多选删除时先收集成一条去重列表再摘，避免两节点互连被记两次。
     *  撤销时 batch 逆序 = 先 ADD_NODE 恢复节点、再 ADD_CONN 按 pinId 接线；
     *  pinId 解析不到或输入脚已被占用则静默跳过该条（见 OpExecutor.ADD_CONN）。
     *  Drop every connection touching the given node ids, recording each as a pinId-carrying
     *  REMOVE_CONN in the current undo batch and syncing collaborators. MUST run before
     *  {@code removeNode} — which silently prunes wires and loses their pinIds. Multi-delete
     *  collects a de-duplicated list first so an A↔B wire is recorded once. Undo's reverse
     *  batch order restores nodes first, then rewires by pinId; unresolvable / occupied
     *  input pins are skipped silently (see OpExecutor.ADD_CONN). */
    private void removeAndRecordDoomedConnections(java.util.Collection<Integer> doomedIds) {
        if (doomedIds.isEmpty()) return;
        var graph = ed.getGraph();
        // 去重键：List 作 key（equals/hashCode 天然按字段比较），pinId 为 null 时以索引参与，
        // 不用字符串拼接——pinId 可能含任意字符（如 '>'），拼接会碰撞漏捕获。
        // Dedupe key: a field-wise List key (null-safe equals/hashCode). Avoid string
        // concatenation — pinIds may contain arbitrary chars (e.g. '>') and would collide.
        var seen = new java.util.HashSet<java.util.List<Object>>();
        var doomed = new java.util.ArrayList<io.github.y15173334444.create_schematic_compute.graph.NodeConnection>();
        for (var c : graph.storedConnections()) {
            if (!doomedIds.contains(c.fromId) && !doomedIds.contains(c.toId)) continue;
            java.util.List<Object> key = java.util.Arrays.asList(c.fromId, c.fromPinId, c.fromPin, c.toId, c.toPinId, c.toPin);
            if (!seen.add(key)) continue;
            doomed.add(c);
        }
        for (var c : doomed) removeAndRecordWire(c);
    }

    // 本地删除与远端操作使用同一对原始 pinId，缺失端不能从缓存序号反推。
    // Use the same original IDs locally and on the wire. Missing pins cannot be reconstructed from indices.
    private void removeAndRecordWire(NodeConnection c) {
        var graph = ed.getGraph();
        boolean inactive = graph.isInactiveConnection(c);
        if (c.fromPinId != null && c.toPinId != null) {
            if (!graph.removeConnectionByPinIds(c.fromId, c.fromPinId, c.toId, c.toPinId)) return;
        } else {
            graph.removeConnection(c.fromId, c.fromPin, c.toId, c.toPin);
        }
        var op = GraphOp.removeConn(ed.host.getBlockPos(), ed.ownerNodeId(),
            c.fromId, c.fromPin, c.toId, c.toPin, c.fromPinId, c.toPinId, ed.host.getPlayerUUID());
        ed.sendOp(op);
        if (inactive) ed.history.recordPlaceholderChange(op);
        else ed.recordOp(op, c.fromId, c.fromPin, c.toId, null);
    }

    static boolean containsPlaceholder(GraphNode node) {
        return node.isPlaceholder() || (node.subGraph != null
            && node.subGraph.nodes.stream().anyMatch(GraphSelectionOps::containsPlaceholder));
    }

    /** 删除悬停节点——「删除节点」键（默认 X）触发。
     *  返回是否真的删除（悬空 / 软锁 / 占用封装 = false，调用方按键路径照常消费）。
     *  Deletes the hovered node — fired by the Delete-Node key (default X). Returns
     *  whether a node was actually deleted (null hover / soft lock / occupied
     *  encapsulation = false; the key path consumes regardless). */
    boolean deleteHoveredNode(double mx, double my) {
        var g2 = ed.getGraph();
        var hit = ed.hits.hitNode(mx, my);
        if (hit == null || ed.isNodeLocked(hit.id, ed.ownerNodeId())) return false;
        // 有玩家在该封装子图内编辑 → 禁删并提示（防把正在编辑的对端连人带图拽出来）。
        // Players editing inside this encapsulation → refuse the delete with a hint
        // (don't yank their editor out from under them).
        if (ed.encapOccupiedByOthers(hit)) { ed.hintEncapOccupied(); return false; }
        ed.beginUndoBatch();
        // 先记连线再删节点：撤销逆序 = 先恢复节点、再按 pinId 接回连线。
        // Record wires before the node: undo's reverse order restores the node first, then rewires by pinId.
        removeAndRecordDoomedConnections(java.util.Set.of(hit.id));
        var savedX = hit.x; var savedY = hit.y; var savedType = hit.type.ordinal();
        boolean missing = containsPlaceholder(hit);
        var savedNbt = missing ? null : saveNodeNbt(hit);
        g2.removeNode(hit.id);
        ed.rebuildParentCacheIfInSubGraph(); // rebuild parent ENCAP pin mapping
        var removeOp = new io.github.y15173334444.create_schematic_compute.graph.GraphOp(
            io.github.y15173334444.create_schematic_compute.graph.OpType.REMOVE_NODE,
            ed.host.getBlockPos(), ed.ownerNodeId(), hit.id, ed.host.getPlayerUUID());
        ed.sendOp(removeOp);
        if (missing) ed.history.recordPlaceholderChange(removeOp);
        else ed.recordOp(removeOp, savedX, savedY, savedType, savedNbt);
        ed.endUndoBatch();
        ed.expandedNodeIds.remove(hit.id);
        ed.nodeEditStatesById.remove(hit.id);
        ed.selectedNodes.remove(hit);
        if (ed.selectedNode == hit) ed.selectedNode = null;
        return true;
    }

    /** 删除选中节点——「删除选中」键（默认 Delete）触发
     *  （软锁 / 占用封装跳过，跳过时动作栏提示）。
     *  Deletes the selected nodes — fired by the Delete-Selected key (default Delete)
     *  (soft-locked / occupied encapsulations skipped with an action-bar hint when any
     *  were skipped). */
    void deleteSelectedNodes() {
        var graph = ed.getGraph();
        boolean skippedOccupiedEncap = false; // 有玩家在子图内编辑的封装被跳过 / an occupied encapsulation was skipped
        ed.beginUndoBatch();
        // 先筛出真正要删的节点，再统一摘连线（互连只记一次），最后删节点。
        // 撤销逆序 = 先恢复全部节点、再按 pinId 接回连线（含多选节点间互连）。
        // Filter the doomed set first, drop wires once (A↔B recorded once), then remove nodes.
        // Undo's reverse order restores all nodes first, then rewires by pinId (incl. inter-node wires).
        var doomed = new java.util.ArrayList<io.github.y15173334444.create_schematic_compute.graph.GraphNode>();
        for (var n : List.copyOf(ed.selectedNodes)) {
            if (ed.isNodeLocked(n.id, ed.ownerNodeId())) continue;
            if (ed.encapOccupiedByOthers(n)) { skippedOccupiedEncap = true; continue; }
            doomed.add(n);
        }
        var doomedIds = new java.util.ArrayList<Integer>(doomed.size());
        for (var n : doomed) doomedIds.add(n.id);
        removeAndRecordDoomedConnections(doomedIds);
        for (var n : doomed) {
            if (n.type == NodeType.BUS_OUT && !n.signalName.isEmpty()) {
                // 删除 = 确证离开：统一释放（owner 门控 + 候选感知退役）。旧实现的
                // SignalBus.clearBus 不带 owner 门、只扫同图同名，会把跨图 owner 的
                // 频段定义与值连带清掉（用户症状：A 的频段被一起清理，BUS_IN 搜索不到）。
                // Delete = provable departure: the unified release (owner-gated +
                // claimant-aware retire). The old owner-less clearBus scanned only the
                // same graph and wiped a cross-graph owner's definition and values along
                // with the deleted node.
                io.github.y15173334444.create_schematic_compute.network.SignalBus.releaseChannel(
                    n.signalName, new io.github.y15173334444.create_schematic_compute.network.ChannelOwner(
                        // ownerNodeId = 编辑器当前图域——子图内删除时 owner 键带 ENC 域，
                        // 不误匹配主图同号节点（known-open-issues 条目『频道清理残余豁口』①）。
                        // ownerNodeId = the editor's current graph domain — a deletion inside a
                        // sub-graph keys the owner to the ENC domain, never false-matching a
                        // same-numbered main-graph node.
                        ed.host.getBlockPos(), ed.ownerNodeId(), n.id));
            }
            var savedX = n.x; var savedY = n.y; var savedType = n.type.ordinal();
            boolean missing = containsPlaceholder(n);
            var savedNbt = missing ? null : saveNodeNbt(n);
            graph.removeNode(n.id);
            var removeOp = new io.github.y15173334444.create_schematic_compute.graph.GraphOp(
                io.github.y15173334444.create_schematic_compute.graph.OpType.REMOVE_NODE,
                ed.host.getBlockPos(), ed.ownerNodeId(), n.id, ed.host.getPlayerUUID());
            ed.sendOp(removeOp);
            if (missing) ed.history.recordPlaceholderChange(removeOp);
            else ed.recordOp(removeOp, savedX, savedY, savedType, savedNbt);
        }
        ed.endUndoBatch();
        if (skippedOccupiedEncap) ed.hintEncapOccupied();
        if (ed.selectedNode != null) {
            ed.expandedNodeIds.remove(ed.selectedNode.id);
            ed.nodeEditStatesById.remove(ed.selectedNode.id);
        }
        ed.selectedNodes.clear();
        ed.selectedNode = null;
    }

    // 只处理复制出来的节点，普通图克隆、撤销删除仍保留原频道。
    // Apply duplicate rules to the private copy only, never to graph clones or undo-delete.
    private static void prepareCopiedChannels(GraphNode copy) {
        if (copy.isChannelNode()) {
            if (copy.isChannelPublisher()) copy.signalName = "";
            copy.displayText = copy.signalName;
            copy.busConflict = false;
            copy.busConflictTicks = 0;
            copy.busInternalMap = null;
            copy.bandsDirty = true;
        }
        if (copy.subGraph != null) copy.subGraph.nodes.forEach(GraphSelectionOps::prepareCopiedChannels);
    }

    // 异常旧档不能让半个选区落地，或把超限频道悄悄变成空节点。
    // Check legacy data before touching the selection so an oversized channel never becomes a blank node.
    private static boolean fitsCopyPacket(GraphNode source) {
        if (source.isChannelNode() && source.channelCopySnapshot() == null) return false;
        return source.subGraph == null || source.subGraph.nodes.stream().allMatch(GraphSelectionOps::fitsCopyPacket);
    }

    /** 复制选中——「复制」键（默认 Ctrl+D）触发（服务端权威 ID 分配的两阶段协议）。
     *  返回是否执行（无选中 = false，调用方回落常规点击处理）。
     *  Duplicates the selection — fired by the Duplicate key (default Ctrl+D; the
     *  server-authoritative two-phase ID protocol). Returns whether it ran (empty
     *  selection = false; the caller falls back to normal clicks). */
    boolean duplicateSelection() {
        if (ed.selectedNodes.isEmpty()) return false;
        if (ed.selectedNodes.stream().anyMatch(GraphSelectionOps::containsPlaceholder)) {
            ed.showActionBarError("gui.create_schematic_compute.missing_node.copy");
            return true;
        }
        if (!ed.selectedNodes.stream().allMatch(GraphSelectionOps::fitsCopyPacket)) {
            if (ed.host.asScreen() != null) ed.showActionBarError("gui.create_schematic_compute.copy_channel_too_large");
            return true;
        }
        var graph = ed.getGraph();
        ed.beginUndoBatch();
        var idMap = new java.util.HashMap<Integer, Integer>();
        var newNodes = new java.util.ArrayList<GraphNode>();
        float ofs = 30;
        var uid = ed.host.getPlayerUUID();
        var gpos = ed.host.getBlockPos();
        int oid = ed.ownerNodeId();
        var group = new PendingCopyGroup(oid, gpos, uid);
        // 克隆所有选中节点（含子图等所有字段） / Clone all selected nodes (incl. sub-graphs, all fields)
        for (var n : ed.selectedNodes) {
            int tempId = graph.nextNodeId++;
            var dup = n.shallowCopyWithNewId(tempId);
            dup.x += ofs; dup.y += ofs;
            prepareCopiedChannels(dup);
            graph.adoptNode(dup);
            idMap.put(n.id, dup.id);
            newNodes.add(dup);
            group.nodes.put(tempId, dup);
            group.tempToReal.put(tempId, -1); // pending
            // 复制展开状态（本地） / Copy expand state (local only)
            if (n.expanded) {
                ed.expandedNodeIds.add(dup.id);
                ed.nodeEditStatesById.put(dup.id, ed.createEditState(dup));
            }
            // 发送 ADD_NODE_REQUEST（服务端分配真实 ID）/ Send ADD_NODE_REQUEST (server assigns real ID)
            var anOp = io.github.y15173334444.create_schematic_compute.graph.GraphOp.addNodeRequest(gpos, oid, tempId, dup.type,
                dup.customId, dup.x, dup.y, uid, dup.channelCopySnapshot());
            ed.sendOp(anOp); ed.recordOp(anOp, 0, 0, 0, null);
            // 重做不会再触发回执，参数与建点一起重放。 / Redo receives no new ACK. Replay the custom overrides.
            if (dup.type == NodeType.CUSTOM)
                copyParams(dup, gpos, oid, tempId, uid, ed.history::recordCopiedChild);
            // 子图操作跟随父节点等回执，先建端口再连接外部连线。重做也按这个顺序回放。
            // Child ops wait for their parent's ACK and create the ports before outer wires, also on redo.
            if (dup.type == NodeType.ENCAPSULATION && dup.subGraph != null) {
                ed.sendSubGraphOps(dup.subGraph, tempId, gpos, uid);
            }
        }
        // 复制选中节点之间的连接（本地 + 待发送，带稳定 pinId）。pinId 解析失败回落索引
        // ——与 buildFragment「导出不丢线」同纪律；落线结果不得静默丢弃。
        // Copy connections between selected nodes (local + pending, with stable pinIds).
        // A pinId miss falls back to the index form — the same "exports never drop wires"
        // discipline as buildFragment; a landing must never be dropped silently.
        for (var c : List.copyOf(graph.connections)) {
            if (idMap.containsKey(c.fromId) && idMap.containsKey(c.toId)) {
                int fromNew = idMap.get(c.fromId);
                int toNew = idMap.get(c.toId);
                boolean ok = (c.fromPinId != null && c.toPinId != null)
                    && graph.addConnectionWithPinIds(fromNew, c.fromPinId, toNew, c.toPinId);
                String fPid = c.fromPinId, tPid = c.toPinId;
                if (!ok) {
                    ok = graph.addConnection(fromNew, c.fromPin, toNew, c.toPin);
                    if (ok) {
                        // 回落落线后按活节点真相源重取 pinId——本地连线存储与发给服务端的
                        // ADD_CONN 同形，免得两端 pinId 分叉。
                        // Re-derive the pinIds from the live nodes after the index fallback so
                        // the local wire and the outgoing ADD_CONN carry the same identity.
                        var fn = graph.findNode(fromNew);
                        var tn = graph.findNode(toNew);
                        fPid = fn != null ? fn.outputPinId(c.fromPin) : null;
                        tPid = tn != null ? tn.inputPinId(c.toPin) : null;
                    }
                }
                if (!ok) continue; // 双路都不收（占用/自环）——与导出侧同口径放弃该条 / both paths refuse it
                group.conns.add(new PendingCopyGroup.PendingConn(
                    fromNew, fPid, c.fromPin, toNew, tPid, c.toPin));
                ed.recordOp(io.github.y15173334444.create_schematic_compute.graph.GraphOp.addConn(
                    gpos, oid, fromNew, c.fromPin, toNew, c.toPin, fPid, tPid, uid), 0, 0, 0, null);
            }
        }
        ed.endUndoBatch();
        // 更新选中为新节点 / Update selection to new nodes
        ed.selectedNodes.clear();
        ed.selectedNodes.addAll(newNodes);
        ed.selectedNode = newNodes.isEmpty() ? null : newNodes.get(0);
        // 注册待发送组 — handleAck 在所有节点获得服务端真实 ID 后批量发送数据 op
        // Register pending group — handleAck flushes data ops once all nodes have real IDs
        int groupId = nextCopyGroupId++;
        pendingCopyGroups.put(groupId, group);
        return true;
    }

    /** 删除悬停连线——「删除连线」键（出厂 = Tab → 左键，键位可改）与旧的 Tab+左键 组合共用这一条路径
     *  （语义 / 撤销 / op 流完全一致）。
     *  Deletes the hovered connection — one path shared by the Delete-Wire key (factory =
     *  the Tab → left-click chord, rebindable)
     *  and the legacy Tab+click chord (identical semantics, undo and op flow). */
    boolean deleteHoveredWire(double mx, double my) {
        var graph = ed.getGraph();
        var hc = ed.hits.hitConn(mx, my);
        if (hc == null) return false;
        removeAndRecordWire(hc);
        var tn = graph.findNode(hc.toId);
        // 上游断开回灰的同步编排（+ 按钮同口径）：BUS_OUT 频段脚被摘线后槽位已随
        // removeConnection 回空；同频道对齐 + 定义上传让订阅侧经收敛剪下游线。
        // The sync orchestration for the upstream grey-out (the + button's discipline): a
        // BUS_OUT band slot already reverted to empty with removeConnection; the same-channel
        // align plus the definition upload let subscribers prune downstream wires via the
        // convergence.
        if (tn != null && tn.type == NodeType.BUS_OUT
            && hc.toPin >= 0 && tn.signalBands != null && hc.toPin < tn.signalBands.size()) {
            ed.bus.syncBusBands(tn);
            ed.uploadBusBands(tn);
        }
        // 删除参数引脚连线后刷新编辑区（恢复输入框） (Refresh edit area after removing param pin connection, restoring input box)
        if (tn != null && hc.toPin >= tn.functionalInputs() && ed.expandedNodeIds.contains(hc.toId)) {
            ed.nodeEditStatesById.remove(hc.toId);
            ed.nodeEditStatesById.put(hc.toId, ed.createEditState(tn));
        }
        return true;
    }

}
