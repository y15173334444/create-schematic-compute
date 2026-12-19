package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.client.colorpicker.ColorPickerButton;

/** 注释交互面 — 注释点击 / 拖动（含框内跟随与撞开）/ 调尺寸 / 滚动条 / 取色入口的
 *  完整语义面（功能面拆分刀 8，行为逐字搬迁）+ 注释专属态。通用拖拽会话集合
 *  （contained/pushed/sortB 会话与 resizingComment）留守 GraphEditor——节点拖放管线
 *  与拖动临场流同样消费它们。**新注释行为落这里。**
 *  Comment interaction face — the full comment click / drag (contained follow and
 *  push-aside) / resize / scrollbar / colour-entry semantics (feature-face split
 *  cut 8, verbatim move) plus the comment-private state. The shared drag-session
 *  collections (contained/pushed/sortB session and resizingComment) stay in
 *  GraphEditor — the node-drag pipeline and the drag presence stream consume them
 *  too. **New comment behaviour lands here.**
 */
final class GraphCommentOps {

    final GraphEditor ed;

    GraphCommentOps(GraphEditor ed) {
        this.ed = ed;
    }

    GraphNode scrollingComment = null;
    private float resizeStartW, resizeStartH;
    private final java.util.Map<Integer, float[]> resizeStartNodePositions = new java.util.HashMap<>();
    private long lastClickTimeMs = 0;
    private int lastClickNodeId = -1;

    /** 6f 拆出：原 mouseClicked 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f）。
     *  6f extraction: a verbatim inline block of the former mouseClicked. */
    boolean tryCommentClick(double mx, double my, int btn, boolean panOnlyClick, GraphNode nonCommentHit) {
    // ── Comment node interaction / 注释节点交互 ──
    // Only handle clicks on COMMENT chrome (resize, color dot) or
    // body clicks — spatial-index candidates sorted by compareHitOrder
    // (A=3 nodes first, then A=1 comments by B descending = innermost first)
    boolean hitIsNonComment = nonCommentHit != null && nonCommentHit.type != NodeType.COMMENT;
    var commentCandidates = collectCommentCandidates(mx, my);
    for (var n2 : commentCandidates) {
        float sx2 = ed.c2sX(n2.x), sy2 = ed.c2sY(n2.y);
        float sw2 = n2.commentWidth * ed.zoom, sh2 = n2.commentHeight * ed.zoom;
        if (mx < sx2 || mx > sx2 + sw2 || my < sy2 || my > sy2 + sh2) continue;
        float locX = (float)(mx - sx2) / ed.zoom;
        float locY = (float)(my - sy2) / ed.zoom;
        boolean onResize = locX > n2.commentWidth - 22 && locY > n2.commentHeight - 22;
        boolean onColorDot = locX < 18 && locY < 18;
        // Scrollbar thumb drag — check before resize for better UX
        if (tryCommentScrollbarThumbPress(n2, mx, my, panOnlyClick, sx2, sy2, sw2, sh2)) return true;
        // Resize handle (bottom-right) — checked after scrollbar
        if (beginCommentResize(n2, onResize, panOnlyClick)) return true;
        // Edit button (top-right 14x14) — open 3-color edit panel
        if (openCommentColorEditor(n2, onColorDot, panOnlyClick)) return true;
        // Body double-click → toggle expand (works regardless of expand state)
        long now2 = System.currentTimeMillis();
        if (!panOnlyClick && n2.id == lastClickNodeId && (now2 - lastClickTimeMs) < 400) {
            ed.toggleExpand(n2);
            lastClickNodeId = -1;
            return true;
        }
        lastClickTimeMs = now2; lastClickNodeId = n2.id;
        // Only drag by header bar; expanded comments stay expanded — absorb click
        if (hitIsNonComment) continue;
        if (ed.presence.isNodeLockedByOther(n2.id, ed.ownerNodeId())) continue; // soft lock (same scope only)
        if (ed.expandedNodeIds.contains(n2.id)) {
            // 展开注释的正文就是编辑区 —— 平移键既不平移也不选中。
            // An expanded comment's body IS its edit area — the pan button neither pans nor selects.
            if (panOnlyClick) continue;
            // Keep this comment focused, don't let click fall through to nodes behind
            if (ed.selectedNode != n2) {
                ed.selectedNode = n2; ed.selectedNodes.clear(); ed.selectedNodes.add(n2);
            }
            return true;
        }
        // Header bar in local coords: headerH/zoom pixels from the top edge
        float commentHeaderLocal = Math.max(6f / ed.zoom, 12f);
        boolean inCommentHeader = locY >= 0 && locY < commentHeaderLocal;
        if (!inCommentHeader) {
            // 非平移键（重绑后的左键）点正文：只选中，不平移。
            // 绑了按住组合键后左键同样只选中（组合键是唯一触发）。
            // Non-pan button (left click after a rebind): select only, no panning.
            // With a hold-combo key bound, left-click selects only as well (the combo is
            // the only trigger).
            if (btn != EditorKeys.panMouseButton() || EditorKeys.panKeyBound()) {
                if (ed.selectedNode != n2) {
                    ed.selectedNode = n2; ed.selectedNodes.clear(); ed.selectedNodes.add(n2);
                }
                return true;
            }
            // 平移键（默认左键）点正文：选中并允许平移穿过；
            // 重绑后（panOnlyClick）只平移不选中。
            // Pan button (left by default): a body click selects and lets panning
            // through; when rebound (panOnlyClick) it pans without selecting.
            if (!panOnlyClick && ed.selectedNode != n2) {
                ed.selectedNode = n2; ed.selectedNodes.clear(); ed.selectedNodes.add(n2);
            }
            ed.panning = true; ed.panLastX = (float) mx; ed.panLastY = (float) my;
            return true;
        }
        // 标题栏等 chrome 只认左键 —— 平移键不拖动注释。
        // Header chrome is left-button only — the pan button never drags a comment.
        if (panOnlyClick) continue;
        // Header click → drag / select
        if (!ed.tabHeld) {
            if (ed.selectedNode != n2) { ed.selectedNode = n2; ed.selectedNodes.clear(); ed.selectedNodes.add(n2); }
        } else {
            if (ed.selectedNodes.contains(n2)) ed.selectedNodes.remove(n2);
            else ed.selectedNodes.add(n2);
            ed.selectedNode = ed.selectedNodes.isEmpty() ? null : ed.selectedNodes.iterator().next();
            if (ed.selectedNodes.isEmpty()) {
                // 平移只在平移键上启动 —— 重绑后左键清空多选不再引发粘滞平移；
                // 绑了按住组合键后按钮拖动整体停用。
                // Panning starts on the pan button only — after a rebind, emptying the
                // multi-selection with left-click no longer causes sticky panning; with
                // a hold-combo key bound the button drag is disabled entirely.
                if (btn == EditorKeys.panMouseButton() && !EditorKeys.panKeyBound()) {
                    ed.panning = true; ed.panLastX = (float)mx; ed.panLastY = (float)my;
                }
                return true;
            }
        }
        // Start drag with parent-move snapshot + z-order top
        beginCommentDrag(n2, mx, my);
        return true;
    }
        return false;
    }

    /** 6f 后半拆出：原 tryCommentClick 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f 后半）。
     *  6f second-half extraction: a verbatim inline block of the former tryCommentClick. */
    java.util.List<GraphNode> collectCommentCandidates(double mx, double my) {
        return ed.spatialIndex.queryPoint(ed.s2cX(mx), ed.s2cY(my)).stream()
            .filter(n -> n.type == NodeType.COMMENT)
            .sorted(GraphHitTester::compareHitOrder)
            .collect(java.util.stream.Collectors.toList());
    }

    /** 6f 后半拆出：原 tryCommentClick 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f 后半）。
     *  6f second-half extraction: a verbatim inline block of the former tryCommentClick. */
    boolean tryCommentScrollbarThumbPress(GraphNode n2, double mx, double my, boolean panOnlyClick,
                                                  float sx2, float sy2, float sw2, float sh2) {
        if (panOnlyClick || n2.displayText.isEmpty()) return false;
        float headerH2 = Math.max(6f, 12f * ed.zoom);
        int sbXc = (int) (sx2 + sw2 - 10 * ed.zoom);
        int sbYc = (int) (sy2 + headerH2 + 4 * ed.zoom);
        int sbHc = (int) (sh2 - headerH2 - 8 * ed.zoom);
        int maxTextW2 = Math.max(1, (int) ((sw2 - 26 * ed.zoom) / ed.zoom));
        int visibleH2 = Math.max(1, (int) ((sh2 - 16 * ed.zoom) / ed.zoom));
        int maxVis2b = Math.max(1, visibleH2 / 12);
        int totalWraps2b = GraphEditor.countWrappedLines(n2.displayText, maxTextW2);
        int scrollMax2b = Math.max(0, totalWraps2b - maxVis2b);
        if (scrollMax2b > 0 && mx >= sbXc && mx <= sbXc + Math.max(2, (int)(6 * ed.zoom))
            && my >= sbYc && my <= sbYc + sbHc) {
            float thumbH2b = Math.max(12 * ed.zoom, (float) maxVis2b / totalWraps2b * sbHc);
            float thumbYc = sbYc + (float) n2.commentScrollOff / scrollMax2b * (sbHc - thumbH2b);
            if (my >= thumbYc && my <= thumbYc + thumbH2b) {
                scrollingComment = n2;
                ed.scrollDragStartY = (float) my;
                ed.scrollDragStartOff = n2.commentScrollOff;
                return true;
            }
        }
        return false;
    }

    /** 6f 后半拆出：原 tryCommentClick 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f 后半）。
     *  6f second-half extraction: a verbatim inline block of the former tryCommentClick. */
    boolean beginCommentResize(GraphNode n2, boolean onResize, boolean panOnlyClick) {
        if (!onResize || panOnlyClick) return false;
        ed.resizingComment = n2; resizeStartW = n2.commentWidth; resizeStartH = n2.commentHeight;
        // Capture contained node positions before resize for undo
        resizeStartNodePositions.clear();
        var depthMap2 = new java.util.HashMap<GraphNode, Integer>();
        collectContainedNodesDepth(n2, depthMap2, 0);
        for (var cn2 : depthMap2.keySet())
            resizeStartNodePositions.put(cn2.id, new float[]{cn2.x, cn2.y});
        return true;
    }

    /** 6f 后半拆出：原 tryCommentClick 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f 后半）。
     *  6f second-half extraction: a verbatim inline block of the former tryCommentClick. */
    boolean openCommentColorEditor(GraphNode n2, boolean onColorDot, boolean panOnlyClick) {
        if (!onColorDot || panOnlyClick) return false;
        ed.popups.editingCommentColorNode = n2;
        // Capture old colors for undo (saved per-change in recordOp)
        // 捕获旧颜色用于撤销（每次变更时在 recordOp 中保存）
        final int[] oldColors = {
            n2.commentBgColor, n2.commentBorderColor, n2.commentTextColor
        };
        ed.popups.commentButtons = new ColorPickerButton[3];
        for (int ci = 0; ci < 3; ci++) {
            final int idx = ci;
            ed.popups.commentButtons[ci] = new ColorPickerButton(
                () -> {
                    if (ed.popups.editingCommentColorNode == null) return 0xFF000000;
                    return switch (idx) {
                        case 0 -> ed.popups.editingCommentColorNode.commentBgColor;
                        case 1 -> ed.popups.editingCommentColorNode.commentBorderColor;
                        case 2 -> ed.popups.editingCommentColorNode.commentTextColor;
                        default -> 0xFF000000;
                    };
                },
                c -> {
                    if (ed.popups.editingCommentColorNode == null) return;
                    // Save pre-change color for undo / 保存变更前颜色用于撤销
                    int oldC = switch (idx) {
                        case 0 -> ed.popups.editingCommentColorNode.commentBgColor;
                        case 1 -> ed.popups.editingCommentColorNode.commentBorderColor;
                        case 2 -> ed.popups.editingCommentColorNode.commentTextColor;
                        default -> 0;
                    };
                    switch (idx) {
                        case 0 -> ed.popups.editingCommentColorNode.commentBgColor = c;
                        case 1 -> ed.popups.editingCommentColorNode.commentBorderColor = c;
                        case 2 -> ed.popups.editingCommentColorNode.commentTextColor = c;
                    }
                    ed.markDirty();
                    var ccOp = io.github.y15173334444.create_schematic_compute.graph.GraphOp.setCommentColors(
                        ed.host.getBlockPos(), ed.ownerNodeId(), ed.popups.editingCommentColorNode.id,
                        ed.popups.editingCommentColorNode.commentBgColor,
                        ed.popups.editingCommentColorNode.commentBorderColor,
                        ed.popups.editingCommentColorNode.commentTextColor,
                        ed.host.getPlayerUUID());
                    ed.sendOp(ccOp); ed.recordOp(ccOp,
                        oldColors[0], oldColors[1], oldColors[2], null);
                },
                ed.colorPicker
            );
        }
        // Auto-open picker alongside comment popup
        ed.popups.openColorPickerForComment(0);
        lastClickNodeId = -1;
        return true;
    }

    /** 6f 后半拆出：原 tryCommentClick 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f 后半）。
     *  6f second-half extraction: a verbatim inline block of the former tryCommentClick. */
    void beginCommentDrag(GraphNode n2, double mx, double my) {
        ed.beginUndoBatch(); // batch all contained-node moves + comment move as one undo unit
        ed.preDragSortB = n2.sortB;
        // Pin contained nodes with depth-based B: outermost=lowest B
        // (rendered first=behind), innermost=highest B (rendered last=on top)
        ed.preDragSortBs.clear();
        ed.containedDragNodes.clear();
        ed.containedOrigins.clear();
        var depthMap = new java.util.HashMap<GraphNode, Integer>();
        collectContainedNodesDepth(n2, depthMap, 1);
        ed.containedDragNodes.addAll(depthMap.keySet());
        for (var cn : depthMap.keySet())
            ed.containedOrigins.put(cn.id, new float[]{cn.x, cn.y});
        int maxDepth = depthMap.values().stream().mapToInt(Integer::intValue).max().orElse(0);
        for (var e : depthMap.entrySet()) {
            GraphNode cn = e.getKey();
            int depth = e.getValue();
            ed.preDragSortBs.put(cn, cn.sortB);  // save original
            cn.sortB = Integer.MAX_VALUE - (maxDepth - depth + 1);
        }
        // Outermost comment = lowest B (MAX_VALUE - maxDepth - 1)
        n2.sortB = Integer.MAX_VALUE - maxDepth - 2;
        ed.draggingNode = n2; ed.dragOffX = n2.x - ed.s2cX(mx); ed.dragOffY = n2.y - ed.s2cY(my);
        ed.preDragX = n2.x; ed.preDragY = n2.y; // for undo
    }

    /** 6f 后半拆出：原 mouseReleased 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f 后半）。
     *  6f second-half extraction: a verbatim inline block of the former mouseReleased. */
    boolean finishCommentResize() {
        if (ed.resizingComment == null) return false;
        if (Math.abs(ed.resizingComment.commentWidth - resizeStartW) > 1
            || Math.abs(ed.resizingComment.commentHeight - resizeStartH) > 1) {
            ed.beginUndoBatch();
            var csOp = io.github.y15173334444.create_schematic_compute.graph.GraphOp.setCommentSize(
                ed.host.getBlockPos(), ed.ownerNodeId(), ed.resizingComment.id,
                ed.resizingComment.commentWidth, ed.resizingComment.commentHeight, ed.host.getPlayerUUID());
            ed.sendOp(csOp); ed.recordOp(csOp, resizeStartW, resizeStartH, 0, null);
            // Sync positions of nodes that were pushed/contained by the resize
            var pushed = new java.util.HashMap<GraphNode, Integer>();
            collectContainedNodesDepth(ed.resizingComment, pushed, 0);
            for (var cn : pushed.keySet()) {
                var mnOp = io.github.y15173334444.create_schematic_compute.graph.GraphOp.moveNode(
                    ed.host.getBlockPos(), ed.ownerNodeId(), cn.id, cn.x, cn.y, ed.host.getPlayerUUID());
                ed.sendOp(mnOp);
                float[] old = resizeStartNodePositions.get(cn.id);
                if (old != null) ed.recordOp(mnOp, old[0], old[1], 0, null);
            }
            resizeStartNodePositions.clear();
            ed.endUndoBatch();
        }
        ed.resizingComment = null;
        return true;
    }

    /** 6f 后半拆出：原 mouseMoved 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f 后半）。
     *  6f second-half extraction: a verbatim inline block of the former mouseMoved. */
    boolean handleCommentResize(double mx, double my) {
        if (ed.resizingComment == null) return false;
        float newW = resizeStartW + (float)(mx / ed.zoom - (ed.c2sX(ed.resizingComment.x) + resizeStartW * ed.zoom) / ed.zoom);
        float newH = resizeStartH + (float)(my / ed.zoom - (ed.c2sY(ed.resizingComment.y) + resizeStartH * ed.zoom) / ed.zoom);
        newW = Math.max(80, Math.min(8000, newW));
        newH = Math.max(40, Math.min(6000, newH));
        if (ed.gridSnapEnabled) {
            newW = Math.round(newW / NodeRenderer.GS) * NodeRenderer.GS;
            newH = Math.round(newH / NodeRenderer.GS) * NodeRenderer.GS;
        }
        ed.resizingComment.commentWidth = newW;
        ed.resizingComment.commentHeight = newH;
        // 实时尺寸协作改走拖动临场流（批 1）：拖动中不再逐窗口发 SET_COMMENT_SIZE op，
        // 松手时 finishCommentResize 仍发持久 op（松手即提交）。
        // Live size collaboration now rides the drag presence stream (batch 1): no
        // per-window SET_COMMENT_SIZE op while resizing — finishCommentResize still sends
        // the durable op on release (commit on release).
        long nowRs = System.currentTimeMillis();
        if (nowRs - ed.lastDragSendTime >= GraphEditor.DRAG_SEND_INTERVAL_MS) {
            ed.lastDragSendTime = nowRs;
            ed.dragStream.submit(java.util.List.of(io.github.y15173334444.create_schematic_compute.network.GraphDragStreamPacket.Entry.commentSize(
                ed.resizingComment.id, newW, newH)));
        }
        ed.markDirty();
        return true;
    }

    /** 6f 后半拆出：原 mouseMoved 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f 后半）。
     *  6f second-half extraction: a verbatim inline block of the former mouseMoved. */
    boolean handleCommentScrollbarDrag(double my) {
        if (scrollingComment == null) return false;
        int maxTextW = Math.max(1, Math.round(scrollingComment.commentWidth) - 26);
        int visibleH = Math.max(1, Math.round(scrollingComment.commentHeight) - 16);
        int maxVis = Math.max(1, visibleH / 12);
        int totalWraps = GraphEditor.countWrappedLines(scrollingComment.displayText, maxTextW);
        int scrollMax = Math.max(0, totalWraps - maxVis);
        float sbH = Math.round(scrollingComment.commentHeight * ed.zoom) - Math.max(6f, 12f * ed.zoom) - 8 * ed.zoom;
        float thumbH = Math.max(12 * ed.zoom, (float) maxVis / totalWraps * sbH);
        float delta = (float) (my - ed.scrollDragStartY) / (sbH - thumbH);
        int newOff = ed.scrollDragStartOff + Math.round(delta * scrollMax);
        if (newOff < 0) newOff = 0;
        if (newOff > scrollMax) newOff = scrollMax;
        scrollingComment.commentScrollOff = newOff;
        return true;
    }

    /** 6f 后半拆出：原 mouseMoved 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f 后半）。
     *  6f second-half extraction: a verbatim inline block of the former mouseMoved. */
    boolean handleCommentParentMove(double mx, double my) {
        if (ed.draggingNode == null || ed.draggingNode.type != NodeType.COMMENT) return false;
        float oldX = ed.draggingNode.x, oldY = ed.draggingNode.y;
        float nx = ed.s2cX(mx) + ed.dragOffX, ny = ed.s2cY(my) + ed.dragOffY;
        if (ed.gridSnapEnabled) {
            nx = Math.round(nx / NodeRenderer.GS) * NodeRenderer.GS;
            ny = Math.round(ny / NodeRenderer.GS) * NodeRenderer.GS;
        }
        float dx = nx - oldX, dy = ny - oldY;
        // 先搬框内节点、后搬注释：包含判定必须用**移动前**的注释矩形去对**移动前**的节点
        // 位置。先移注释会把贴边节点判成不再完全包含——它们原地不动，随后撞开流程（MTV）
        // 再把它们直接推出框外，这就是「拖注释框时内部节点有时掉出来」的根因。嵌套层在
        // moveContainedNodes 内同序（先判定后平移）。
        // Move contained nodes first, the comment second: the containment test must use the
        // pre-move comment rectangle against the pre-move node positions. Moving the comment
        // first judged edge-hugging nodes as no longer fully contained — they stayed put and
        // the push-aside pass (MTV) then ejected them outright: the root cause of "internal
        // nodes sometimes fall out while dragging a comment". Nested levels keep the same
        // order inside moveContainedNodes (test before translate).
        var carried = new java.util.HashSet<Integer>();
        moveContainedNodes(ed.draggingNode, dx, dy, carried);
        ed.draggingNode.x = nx; ed.draggingNode.y = ny;
        // 第二遍按**新**矩形补收本步刚被框进来的节点（同一 carried 集：已随框移动的不再
        // 重复平移）——否则新入园的节点会永远落后一步的位移。
        // Second pass against the **new** rectangle picks up nodes enclosed by this very step
        // (same carried set: already-translated nodes are never moved twice) — otherwise the
        // newly enclosed node would lag one step's displacement behind for the rest of the drag.
        moveContainedNodes(ed.draggingNode, dx, dy, carried);
        // Push aside overlapping out-of-bounds nodes (MTV on shortest axis)
        // 撞开重叠的框外节点（最短轴 MTV）
        ed.pushedDragNodes.clear();
        pushAsideNodes(ed.draggingNode, ed.pushedDragNodes);
        if (ed.gridSnapEnabled) {
            for (var pn : ed.pushedDragNodes) {
                pn.x = Math.round(pn.x / NodeRenderer.GS) * NodeRenderer.GS;
                pn.y = Math.round(pn.y / NodeRenderer.GS) * NodeRenderer.GS;
            }
        }
        // 实时拖动协作改走拖动临场流（批 1）：注释框 + 框内 + 被撞开节点整批一包，拖动中
        // 不再逐节点发 MOVE op；松手时 finishNodeDrop 仍发持久 op（松手即提交）。
        // Live drag collaboration now rides the drag presence stream (batch 1): the comment
        // box + contained + pushed-aside nodes go as one packet; no per-node MOVE ops while
        // dragging — finishNodeDrop still sends the durable ops on release (commit on release).
        long now3 = System.currentTimeMillis();
        if (now3 - ed.lastDragSendTime >= GraphEditor.DRAG_SEND_INTERVAL_MS) {
            ed.lastDragSendTime = now3;
            var es = new java.util.ArrayList<io.github.y15173334444.create_schematic_compute.network.GraphDragStreamPacket.Entry>(
                1 + ed.containedDragNodes.size() + ed.pushedDragNodes.size());
            es.add(io.github.y15173334444.create_schematic_compute.network.GraphDragStreamPacket.Entry.pos(ed.draggingNode.id, nx, ny));
            for (var cn : ed.containedDragNodes)
                es.add(io.github.y15173334444.create_schematic_compute.network.GraphDragStreamPacket.Entry.pos(cn.id, cn.x, cn.y));
            for (var pn : ed.pushedDragNodes)
                es.add(io.github.y15173334444.create_schematic_compute.network.GraphDragStreamPacket.Entry.pos(pn.id, pn.x, pn.y));
            ed.dragStream.submit(es);
        }
        // 不在此处 markDirty()：拖拽中每帧 bump 代际会触发 renderBg 重建全部展开节点的
        // 编辑区（20Hz 全量刷新）。注释移动是纯视觉操作——松手时的 op 已负责持久化与协作同步。
        // No per-move markDirty() here: bumping the generation every frame makes renderBg
        // rebuild every expanded EditState (full refresh at drag rate). Comment moves are
        // purely visual — the drop ops already handle persistence and collaboration sync.
        return true;
    }

    /** Collect all nodes whose center is inside the comment, saving their sortB
     *  and nesting depth. Recursive for nested comments.
     *  收集中心在注释框内的所有节点，保存其 sortB 和嵌套深度。递归处理嵌套注释。
     *  @param comment 父注释节点 / the parent comment node
     *  @param out 输出 map（节点 → sortB）/ output map (node → sortB) */
    void collectContainedNodes(GraphNode comment, java.util.Map<GraphNode, Integer> out) {
        collectContainedNodesDepth(comment, out, 0);
    }

    /** Recursive depth-aware collection of contained nodes. Depth 0 = directly contained,
     *  higher depths = nested inside inner comments. 递归收集包含节点，带深度感知。*/
    void collectContainedNodesDepth(GraphNode comment, java.util.Map<GraphNode, Integer> out, int depth) {
        float commentH = ed.fullNodeHeight(comment);
        // 直接遍历活节点表，不用 spatialIndex.queryRect：索引是**帧首**快照，远端插值 / 在途
        // op 在帧间改过位置时会漏候选（与 pushAsideNodes 同一取舍；漏一个就是框内节点漏收）。
        // Iterate the live node list instead of spatialIndex.queryRect: the index is a
        // frame-start snapshot and misses candidates when remote lerp / in-flight ops move nodes
        // between frames (the pushAsideNodes trade-off; a miss here loses a contained node).
        for (var n : ed.getGraph().nodes) {
            if (n == comment || out.containsKey(n)) continue;
            float nw = NodeRenderer.nw(n);
            float nh = ed.fullNodeHeight(n);
            // Only collect nodes fully inside the comment
            if (n.x >= comment.x && n.x + nw <= comment.x + comment.commentWidth
                && n.y >= comment.y && n.y + nh <= comment.y + commentH) {
                out.put(n, n.sortB);          // save original
                if (n.type == NodeType.COMMENT) {
                    collectContainedNodesDepth(n, out, depth + 1);
                }
            }
        }
    }

    /** 内部递归实现，使用 visited set 避免重复移动。 / Internal recursive impl, uses visited set to avoid double-move. */
    void moveContainedNodes(GraphNode comment, float dx, float dy, java.util.Set<Integer> moved) {
        float commentH = ed.fullNodeHeight(comment);
        // 直接遍历活节点表（理由同 collectContainedNodesDepth：索引是帧首快照，拖动中与
        // 实时位置有漂移，漏候选 = 节点跟不掉队、从框里掉出去）。
        // Iterate the live node list (same reason as collectContainedNodesDepth: the index is a
        // frame-start snapshot that lags the live positions during a drag; a missed candidate
        // falls behind and drops out of the comment).
        for (var n : ed.getGraph().nodes) {
            if (n == comment || moved.contains(n.id)) continue;
            float nw = NodeRenderer.nw(n);
            float nh = ed.fullNodeHeight(n);
            // Only move nodes fully inside the comment (not parent comments that contain it)
            if (n.x >= comment.x && n.x + nw <= comment.x + comment.commentWidth
                && n.y >= comment.y && n.y + nh <= comment.y + commentH) {
                moved.add(n.id);
                // 先递归子注释（此时它仍在旧矩形、子节点也在旧位置），再整体平移——与上层
                // 「先判定后平移」同序；先平移会让嵌套层的贴边子节点同样被判成不在框内。
                // Recurse into a nested comment first (it is still on the old rectangle and its
                // children still at their old positions), then translate — the same
                // "test before translate" order as the outer level; translating first would
                // misjudge edge-hugging children of the nested level as outside.
                if (n.type == NodeType.COMMENT) {
                    moveContainedNodes(n, dx, dy, moved);
                }
                n.x += dx; n.y += dy;
            }
        }
    }

    /** Recursively move all nodes whose center is inside the given comment's rectangle.
     *  递归移动中心在给定注释框内的所有节点。
     *  @param comment 父注释节点 / the parent comment node
     *  @param dx X 方向位移（图空间）/ X translation (graph space)
     *  @param dy Y 方向位移（图空间）/ Y translation (graph space) */
    void moveContainedNodes(GraphNode comment, float dx, float dy) {
        moveContainedNodes(comment, dx, dy, new java.util.HashSet<>());
    }

    /** Push aside nodes that the comment rectangle overlaps but does NOT fully contain.
     *  Uses MTV (Minimum Translation Vector) to push nodes out along the shortest axis.
     *  Skips nodes locked by other players. Records original positions for undo.
     *  将被注释矩形覆盖但不完全包含的节点推开。使用 MTV（最小平移向量）沿最短轴推出。
     *  跳过被其他玩家锁定的节点。记录原始位置用于撤销。 */
    void pushAsideNodes(GraphNode comment, java.util.Set<GraphNode> out) {
        float commentH = ed.fullNodeHeight(comment);
        float x0 = comment.x, y0 = comment.y;
        float x1 = comment.x + comment.commentWidth, y1 = comment.y + commentH;
        // Iterate all nodes directly instead of using spatialIndex.queryRect.
        // The spatial index was built at frame start with old positions and its own
        // nwStatic/nhStatic sizing, which disagrees with NodeRenderer.nw/fullNodeHeight
        // used by moveContainedNodes — causing inconsistent collision detection.
        // 直接遍历所有节点而非使用 spatialIndex.queryRect。
        // spatialIndex 在帧开始时用旧位置和自身的 nwStatic/nhStatic 构建，
        // 与 moveContainedNodes 使用的 NodeRenderer.nw/fullNodeHeight 不一致，
        // 导致碰撞检测不一致。
        for (var n : ed.getGraph().nodes) {
            if (n == comment || out.contains(n)) continue;
            // Comments can nest — don't push aside other comments (they move with their own parent)
            // 注释可以嵌套 — 不推开其他注释（它们随自己的父级移动）
            if (n.type == NodeType.COMMENT) continue;
            if (ed.presence.isNodeLockedByOther(n.id, ed.ownerNodeId())) continue;
            float nw = NodeRenderer.nw(n);
            float nh = ed.fullNodeHeight(n);
            // Skip nodes that were already pushed aside by this drag session
            // 跳过已在本次拖拽中被推开的节点
            float nx0 = n.x, ny0 = n.y, nx1 = n.x + nw, ny1 = n.y + nh;
            // Fully inside → handled by moveContainedNodes, skip
            // 完全在内部 → 由 moveContainedNodes 处理，跳过
            if (nx0 >= x0 && nx1 <= x1 && ny0 >= y0 && ny1 <= y1) continue;
            // No overlap → skip
            // 无重叠 → 跳过
            if (nx0 >= x1 || nx1 <= x0 || ny0 >= y1 || ny1 <= y0) continue;
            // Compute penetration on each axis
            // 计算各轴穿透量
            float penLeft = nx1 - x0, penRight = x1 - nx0;
            float penUp = ny1 - y0, penDown = y1 - ny0;
            float minX = Math.min(penLeft, penRight);
            float minY = Math.min(penUp, penDown);
            float dx, dy;
            if (minX < minY) {
                dx = (penLeft <= penRight ? -penLeft : penRight);
                dy = 0;
            } else {
                dx = 0;
                dy = (penUp <= penDown ? -penUp : penDown);
            }
            // Add margin to prevent re-collision next frame
            // 加间距防止下一帧又相交抖动
            if (dx < -0.01f) dx -= GraphEditor.PUSH_MARGIN;
            else if (dx > 0.01f) dx += GraphEditor.PUSH_MARGIN;
            if (dy < -0.01f) dy -= GraphEditor.PUSH_MARGIN;
            else if (dy > 0.01f) dy += GraphEditor.PUSH_MARGIN;
            n.x += dx; n.y += dy;
            // Record original position for undo (only on first push)
            // 记录原始位置用于撤销（仅首次撞开时）
            if (!ed.pushOrigins.containsKey(n.id))
                ed.pushOrigins.put(n.id, new float[]{nx0, ny0});
            out.add(n);
        }
    }

}
