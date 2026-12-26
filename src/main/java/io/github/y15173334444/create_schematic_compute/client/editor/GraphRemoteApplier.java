package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.GraphOp;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.OpType;

/**
 * 远端编辑 op 应用器（自 {@link GraphEditor} 拆分，docs/gui-decomposition-plan.md 步骤 6c）：
 * 处理从服务器收到的协作编辑 op——展开/折叠 op 拆数据半边（n.expanded 恒应用，跨作用域也要落
 * 到子图副本）与 UI 半边（展开集合/编辑状态仅同作用域）、REJECT 回滚本地被拒连线并
 * 归还待 ACK 计数（整图同步守卫）、按 ownerNodeId 定位子图后交 {@code OpExecutor.apply}
 * （带移动动画）、远程 REMOVE_NODE 的 UI 清理、数据类 op 的编辑面板刷新（SET_PARAM 回显
 * 抑制、DEBUG_SIGNAL_GEN 模式切换重建编辑区）、BUS_OUT 频段/改名后的冲突重评估。
 * The remote edit-op applier (split out of {@link GraphEditor}, roadmap step 6c): handles
 * collaborative ops received from the server — expand/collapse ops split into a data half
 * (n.expanded always applies, even cross-scope) and a UI half (expanded set/edit states are
 * same-scope only), REJECT rolls
 * back the locally-applied refused connection and returns the pending-ACK count (full-sync
 * guard), locates the sub-graph by ownerNodeId and applies via {@code OpExecutor.apply} (with
 * move animation), UI cleanup for remote REMOVE_NODE, edit-panel refresh for data ops (SET_PARAM
 * echo suppression, DEBUG_SIGNAL_GEN mode-toggle edit-state rebuild), and bus-conflict
 * re-evaluation after BUS_OUT renames/band edits.
 *
 * <p><b>行为零变更</b>：方法体逐字搬迁，编辑器状态经传入的 {@code ed} 引用访问（同包；
 * {@code ff3} 为编辑器包级静态工具）。外部契约不变：{@code GraphEditor.onRemoteOp}
 * （GraphEditOpSyncPacket 调用）保留为公共委托。
 * <b>Behaviour-preserving</b>: the body moved verbatim; editor state is reached through the
 * passed-in {@code ed} reference (same package; {@code ff3} is the editor's package-level
 * static helper). External contracts unchanged: {@code GraphEditor.onRemoteOp} (called by
 * GraphEditOpSyncPacket) remains as a public delegate.</p>
 */
final class GraphRemoteApplier {

    private final GraphEditor ed;

    GraphRemoteApplier(GraphEditor ed) {
        this.ed = ed;
    }

    /**
     * 按参数下标反查字段位次。{@code fieldParamIndices[i]} = {@code fields[i]} 对应的参数下标
     * （-1 = 非参数框）。找不到返回 -1。
     * Reverse-lookup a field slot by param index. {@code fieldParamIndices[i]} is the param
     * index of {@code fields[i]} (-1 = non-param box). Returns -1 when absent.
     */
    static int fieldIndexOf(java.util.List<Integer> fieldParamIndices, int paramIndex) {
        return fieldParamIndices.indexOf(paramIndex);
    }

    /** 父封装在上一层；同层同号的删除只影响子节点。
     *  The parent lives one scope up. A same-scope ID collision only removes a child. */
    void afterNodeRemoval(boolean sameScope, int rid) {
        if (!sameScope) {
            ed.rebindSubGraphPath();
            return;
        }
        if (ed.selectedNode != null && ed.selectedNode.id == rid) ed.selectedNode = null;
        ed.selectedNodes.removeIf(n -> n.id == rid);
        ed.expandedNodeIds.remove(rid);
        ed.nodeEditStatesById.remove(rid);
        if (ed.draggingNode != null && ed.draggingNode.id == rid) ed.draggingNode = null;
        if (ed.resizingComment != null && ed.resizingComment.id == rid) ed.resizingComment = null;
        if (ed.wireFromNode == rid) {
            ed.draggingWire = false;
            ed.wireFromNode = ed.wireFromPin = -1;
        }
    }

    // 只改收到回执的字段，不重建整张图或触发输入框重新发包。
    // Restore one field without replacing the graph or sending another edit from the widget.
    private void correct(NodeGraph graph, GraphOp value, boolean sameScope) {
        if (graph == null || value == null) return;
        if (sameScope) {
            var node = graph.findNode(value.targetNodeId());
            // 上次松手的回执不能打断新一轮尚未发包的拖动。
            // An earlier release cannot interrupt a new, still unsent drag.
            if (value.type() == OpType.MOVE_NODE && ed.draggingNode != null
                    && (node == ed.draggingNode || ed.selectedNodes.contains(node))) return;
            if (value.type() == OpType.SET_COMMENT_SIZE && ed.resizingComment != null && ed.resizingComment == node) return;
        }
        if (!GraphEditReceipts.restore(graph, value)) return;
        if (value.ownerNodeId() >= 0) ed.host.getGraph().invalidateTopo();
        if (!sameScope) return;
        var st = ed.nodeEditStatesById.get(value.targetNodeId());
        if (st == null) return;
        boolean previous = ed.suppressEditBoxResponder;
        ed.suppressEditBoxResponder = true;
        try {
            st.refreshCorrectedField(value);
        } finally {
            ed.suppressEditBoxResponder = previous;
        }
    }

    /** Apply a remote edit op received from the server (multiplayer collaboration). */
    void applyRemote(io.github.y15173334444.create_schematic_compute.graph.GraphOp op) {
        // UI 刷新只作用于当前正在编辑的同一作用域，避免子图/主图同 id 互相污染。
        // UI refresh only for the scope currently on screen — main/sub ids can collide.
        boolean sameScope = op.ownerNodeId() == ed.ownerNodeId();

        // 子图可能已经关闭或父节点已删除，仍需释放请求号并归还待确认计数。
        // Release the request ID and pending count even if the parent has already gone away.
        if (op.type() == OpType.REJECT) {
            if (ed.corrections.fromEarlierSession(op)) return;
            var graph = ed.graphForOwner(op.ownerNodeId());
            // 只有最新的同字段请求可以回写。结构类操作仍按原类型单独撤销。
            // Only the latest request for a field may restore it. Structural edits retain their own rollback.
            correct(graph, ed.corrections.take(op, System.nanoTime()), sameScope);
            var refusedType = op.paramIndex() >= 0
                    && op.paramIndex() < io.github.y15173334444.create_schematic_compute.graph.OpType.values().length
                ? io.github.y15173334444.create_schematic_compute.graph.OpType.values()[op.paramIndex()]
                : io.github.y15173334444.create_schematic_compute.graph.OpType.ADD_CONN; // 旧回执无类型：按连线处理 / legacy receipts carry no type
            if (graph != null && refusedType == io.github.y15173334444.create_schematic_compute.graph.OpType.ADD_CONN) {
                // The op carries the rejected ADD_CONN details — remove the local connection.
                // For non-originator editors this is a no-op (they never applied it).
                graph.removeConnection(op.fromId(), op.fromPin(), op.toId(), op.toPin());
            } else if (refusedType == io.github.y15173334444.create_schematic_compute.graph.OpType.ADD_NODE_REQUEST
                && op.tempId() > 0) {
                ed.onAddNodeRejected(op.tempId());
            } else if (graph != null && refusedType == io.github.y15173334444.create_schematic_compute.graph.OpType.ADD_NODE
                && op.targetNodeId() > 0) {
                // 被拒的直发 ADD_NODE（P2-7 准入门 / K10 满额的新拒绝源；直发形态 =
                // 撤销恢复与子图复制，都是本地已乐观落地）：移除本地乐观节点并清 UI 态，
                // 否则客户端与服务端各说各话到下一次全量同步。回执只发给发起者，
                // 非发起编辑者不会走到这里（同 ADD_CONN 分支的注释口径）。
                // A rejected direct ADD_NODE (a new refusal source of the P2-7 admission
                // gate / the K10 cap; the direct forms are undo-restore and sub-graph
                // copy, both applied locally-optimistically): drop the local optimistic
                // node and its UI state, otherwise the client and server disagree until
                // the next full sync. Receipts go to the originator only — non-originator
                // editors never reach here (same reasoning as the ADD_CONN branch).
                int rid = op.targetNodeId();
                graph.removeNode(rid);
                afterNodeRemoval(sameScope, rid);
            }
            // A rejected op never receives an ACK — decrement the pending-op counter so the
            // bounce-back guard doesn't stay latched. / 被拒 op 不会收到 ACK —— 递减待 ACK 计数。
            var state = ed.host.editState();
            if (state != null) {
                state.setPendingLocalOps(Math.max(0, state.getPendingLocalOps() - 1));
                if (state.getPendingLocalOps() == 0) ed.corrections.drained();
            }
            return;
        }
        // 先按 ownerNodeId 定位目标图（子图 / 主图），EXPAND/COLLAPSE 也要走同一张图——
        // 否则子图节点会落到主图撞号节点上（封装子图同步异常）。
        // Resolve the target graph first (sub-graph / top-level); EXPAND/COLLAPSE must
        // use it too, or sub-graph ops land on a colliding main-graph id.
        var graph = ed.graphForOwner(op.ownerNodeId(), true);
        if (graph == null) return;
        // Handle UI-state ops before graph-level apply
        if (op.type() == io.github.y15173334444.create_schematic_compute.graph.OpType.EXPAND_NODE) {
            var n = graph.findNode(op.targetNodeId());
            // 数据半边恒应用：n.expanded 是图数据（随 NBT 持久化，也是进入子图时 init 恢复的
            // 唯一依据），不属于作用域 UI —— 门在 sameScope 里，停在主图的玩家进子图时就会
            // 恢复出过期的展开状态（其他玩家看到的展开/折叠与实际不符）。
            // Data half always applies: n.expanded is graph data (NBT-persisted and the sole
            // input of the init-restore when entering the sub-graph) — gating it on sameScope
            // leaves players outside the sub-graph with a stale flag on entry.
            if (n != null) n.expanded = true;
            // UI 半边（展开集合 + 编辑状态）只作用于当前正在编辑的同一作用域。
            // UI half (expanded set + edit states) only for the scope currently on screen.
            if (sameScope && n != null && !ed.expandedNodeIds.contains(n.id)) {
                ed.expandedNodeIds.add(n.id);
                ed.nodeEditStatesById.put(n.id, NodeEditStateFactory.create(ed, n));
            }
            return;
        }
        if (op.type() == io.github.y15173334444.create_schematic_compute.graph.OpType.COLLAPSE_NODE) {
            var n = graph.findNode(op.targetNodeId());
            // 同 EXPAND：数据半边恒应用，UI 半边按作用域（见上注）。
            // Same as EXPAND: data half always applies, UI half is scope-gated (see above).
            if (n != null) n.expanded = false;
            if (sameScope && n != null) {
                ed.expandedNodeIds.remove(n.id);
                ed.nodeEditStatesById.remove(n.id);
            }
            return;
        }
        // 由同一玩家的拖动预览接续到松手坐标，避免再从旧图位置启动第二段动画。
        // Let a matching preview glide to the release coordinates without restarting from the old graph.
        boolean preview = ed.dragStream.adoptAuthoritative(op);
        io.github.y15173334444.create_schematic_compute.graph.OpExecutor.apply(graph, op, !preview);
        // After a sub-graph edit, refresh the parent graph's topology half (input cache
        // included) so that external connections on the ENCAPSULATION node follow the
        // correct pin positions (ENCAP_INPUT/OUTPUT ordering may have changed due to
        // MOVE/ADD/REMOVE).
        // 子图编辑后补父图的拓扑半边（内含输入缓存重建），使封装节点上的外部连线跟随
        // 正确的引脚位置（ENCAP_INPUT/OUTPUT 的顺序可能因 MOVE/ADD/REMOVE 而改变）。
        if (op.ownerNodeId() >= 0 && ed.host.getGraph() != null) {
            ed.host.getGraph().invalidateTopo();
        }
        // Clean up UI state for remote REMOVE_NODE (local delete path does this manually) (M5)
        if (op.type() == io.github.y15173334444.create_schematic_compute.graph.OpType.REMOVE_NODE) {
            afterNodeRemoval(sameScope, op.targetNodeId());
        }
        // Refresh edit panel UI for data changes
        if (sameScope && (op.type() == io.github.y15173334444.create_schematic_compute.graph.OpType.SET_PARAM
            || op.type() == io.github.y15173334444.create_schematic_compute.graph.OpType.SET_DISPLAY_TEXT
            || op.type() == io.github.y15173334444.create_schematic_compute.graph.OpType.SET_FORMULA
            || op.type() == io.github.y15173334444.create_schematic_compute.graph.OpType.SET_COMMENT_TEXT
            || op.type() == io.github.y15173334444.create_schematic_compute.graph.OpType.SET_TEXT_COLOR
            || op.type() == io.github.y15173334444.create_schematic_compute.graph.OpType.SET_COMMENT_COLORS
            || op.type() == io.github.y15173334444.create_schematic_compute.graph.OpType.SET_COMMENT_SIZE
            || op.type() == io.github.y15173334444.create_schematic_compute.graph.OpType.SET_IMAGE_SIZE
            || op.type() == io.github.y15173334444.create_schematic_compute.graph.OpType.TOGGLE_BOOL
            || op.type() == io.github.y15173334444.create_schematic_compute.graph.OpType.TOGGLE_CUR_STATE
            || op.type() == io.github.y15173334444.create_schematic_compute.graph.OpType.SET_CTRL_POINTS)) {
            var st = ed.nodeEditStatesById.get(op.targetNodeId());
            if (st != null && op.type() == io.github.y15173334444.create_schematic_compute.graph.OpType.SET_PARAM
                && op.paramIndex() < st.fieldParamIndices.size()) {
                // fieldParamIndices[i] = fields[i] 对应的参数下标（-1 = 非参数框，如 busBox）。
                // 反查必须 indexOf；get(paramIndex) 会把位次当下标，fi==-1 时 fields.get(-1) 越界。
                // fieldParamIndices[i] is the param index of fields[i] (-1 = non-param, e.g. busBox).
                // Reverse lookup must be indexOf; get(paramIndex) treats a slot as a param id.
                int fi = fieldIndexOf(st.fieldParamIndices, op.paramIndex());
                if (fi >= 0 && fi < st.fields.size() && st.fields.get(fi) instanceof net.minecraft.client.gui.components.EditBox eb) {
                    // 本端正聚焦输入时不覆盖（与 busBox 同策略），避免冲掉正在打的草稿
                    // Skip while the local box is focused (same policy as busBox) so an
                    // in-progress keystroke sequence is not overwritten.
                    if (!eb.isFocused()) {
                        ed.suppressEditBoxResponder = true;
                        // 优先显示草稿原文（与正在输入的字符串一致，含清空）；无草稿才 ff3
                        // Prefer the raw draft string (matches in-progress text, incl. clear);
                        // fall back to ff3 only when the op carries no draft.
                        String draft = op.stringValue();
                        if (draft != null) eb.setValue(draft);
                        else eb.setValue(GraphEditor.ff3(op.paramValue()));
                        ed.suppressEditBoxResponder = false;
                    }
                }
            } else if (st != null && op.type() == io.github.y15173334444.create_schematic_compute.graph.OpType.SET_PARAM) {
                // DEBUG_SIGNAL_GEN: setMode/outMode changes → recreate EditState to update visible fields
                var n = graph.findNode(op.targetNodeId());
                if (n != null && n.type == io.github.y15173334444.create_schematic_compute.graph.NodeType.DEBUG_SIGNAL_GEN && (op.paramIndex() == 0 || op.paramIndex() == 1)) {
                    ed.suppressEditBoxResponder = true;
                    ed.nodeEditStatesById.put(n.id, NodeEditStateFactory.create(ed, n));
                    ed.suppressEditBoxResponder = false;
                }
            } else if (st != null && op.type() == io.github.y15173334444.create_schematic_compute.graph.OpType.SET_FORMULA) {
                // 定点刷新（known-open-issues 条目『打字途中面板重建』三处一批之二）：远端
                // 回声不再落「整 EditState 重建」分支（每击键换实例 → 补全弹窗被吞、视觉行
                // 缓存清零）。草稿策略（2026-11-21 拍板）= **跳过保草稿**：本端正聚焦输入时
                // 不覆盖（与 SET_PARAM/busBox 同口径）；非聚焦且文本确实变化时收敛远端文本
                // + 一次校验刷徽章。本地自己的回声与框内文本一致 → setValue 跳过、零额外
                // 解析（§13 去重纪律不回潮）。
                // Targeted refresh (register entry "mid-typing panel rebuild", part 2 of the
                // three-part batch): the remote echo no longer falls into the whole-EditState
                // rebuild branch (a fresh instance per keystroke swallowed the completion
                // popup and reset the visual-line cache). Draft policy (ruled 2026-11-21) =
                // skip and keep the draft: a focused local box is never overwritten (the same
                // discipline as SET_PARAM/busBox); an unfocused box converges to the remote
                // text plus one validation for the badge. The local player's own echo already
                // matches the box text → setValue skipped, zero extra parses (no §13
                // dedup regression).
                var fn = graph.findNode(op.targetNodeId());
                if (fn != null) {
                    for (var f : st.fields) {
                        if (!(f instanceof io.github.y15173334444.create_schematic_compute.client.MultiLineEditBox mle)) continue;
                        String txt = op.stringValue() != null ? op.stringValue()
                            : (fn.formula != null ? fn.formula : "");
                        if (!mle.isFocused() && !mle.getValue().equals(txt)) {
                            ed.suppressEditBoxResponder = true;
                            mle.setValue(txt);
                            ed.suppressEditBoxResponder = false;
                            // 徽章独立刷新（op 应用路径已更新 n.formula/cachedScript，此处
                            // 按 op 文本补一次校验；与响应器同一 validate 单源）。
                            // The badge refreshes separately (the op apply already updated
                            // n.formula/cachedScript; validate the op text once here — the
                            // same validate source as the responder).
                            mle.setHasError(NodeEditStateFactory.hasErrors(
                                io.github.y15173334444.create_schematic_compute.graph.FormulaParser.validate(
                                    txt, io.github.y15173334444.create_schematic_compute.graph.FormulaParser.parseScript(txt))));
                        }
                        break;
                    }
                }
            } else if (st == null || op.type() != io.github.y15173334444.create_schematic_compute.graph.OpType.SET_PARAM) {
                // Recreate entire EditState for non-param ops or if expanded.
                var n = graph.findNode(op.targetNodeId());
                if (n != null && ed.expandedNodeIds.contains(n.id))
                    ed.nodeEditStatesById.put(n.id, NodeEditStateFactory.create(ed, n));
            }
        }
        // When a remote player edits a BUS_OUT signalName (SET_DISPLAY_TEXT) or band list
        // (SET_BANDS), re-evaluate busConflict so all editors see the conflict warning in
        // real time — not just the player who made the edit.
        // 当远程玩家编辑 BUS_OUT 的 signalName（SET_DISPLAY_TEXT）或频段列表（SET_BANDS）时，
        // 重新评估 busConflict 使所有编辑者实时看到冲突警告 —— 而不仅是进行编辑的玩家。
        if (sameScope && (op.type() == io.github.y15173334444.create_schematic_compute.graph.OpType.SET_DISPLAY_TEXT
            || op.type() == io.github.y15173334444.create_schematic_compute.graph.OpType.SET_BANDS)) {
            var affected = graph.findNode(op.targetNodeId());
            if (affected != null) {
                if (affected.type == io.github.y15173334444.create_schematic_compute.graph.NodeType.BUS_OUT) {
                    ed.bus.reevaluateBusConflicts(graph);
                }
                // 频段**不再**在此按频段注册表同步（issue #11）：BUS_IN 改名后的权威频段列表由
                // 服务端唯一解析，并作为一条权威 SET_BANDS 下发到本端 —— 本端只应用那个值。
                // Bands are no longer synced from the band registry here (issue #11): a renamed
                // BUS_IN's authoritative list is resolved once on the server and delivered to this
                // side as an authoritative SET_BANDS op; this side only applies that value.
                // Refresh edit state (conflict warning may change appearance for BUS_OUT)
                // 刷新编辑状态（BUS_OUT 冲突警告可能改变外观）
                if (ed.expandedNodeIds.contains(affected.id))
                    ed.nodeEditStatesById.put(affected.id, NodeEditStateFactory.create(ed, affected));
            }
        }
    }
}
