package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.PinId;
import io.github.y15173334444.create_schematic_compute.graph.PinType;
import net.minecraft.client.Minecraft;

/** 编辑区点击路由 — 展开编辑面板的开关 / 音频面板 / 总线频段按钮 / 字段点击 /
 *  引脚类型声明的完整点击语义面（功能面拆分刀 9，行为逐字搬迁）。
 *  **新节点编辑面落这里**——这是拆分线的头号生长面（音频面板、类型芯片、频段
 *  管理都曾长在此处）。绘制在 EditPanel，账本在 EditAreaGeometry。
 *  Edit-area click router — the full click semantics of the expanded edit panel:
 *  toggles / audio panel / bus band buttons / field clicks / pin-type declaration
 *  (feature-face split cut 9, verbatim move). **New node edit faces land here** —
 *  the line's hottest growth face (audio panel, type chips and band management all
 *  grew here). Drawing lives in EditPanel, the ledger in EditAreaGeometry.
 */
final class GraphEditAreaClicks {

    final GraphEditor ed;

    GraphEditAreaClicks(GraphEditor ed) {
        this.ed = ed;
    }

    /** 6f 拆出：原 mouseClicked 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f）。
     *  6f extraction: a verbatim inline block of the former mouseClicked. */
    boolean tryExpandedEditAreaClicks(double mx, double my, boolean panOnlyClick, java.util.List<GraphNode> clickCandidates, NodeGraph graph) {
    // 内联编辑区交互（局部坐标，与 pose 内渲染一致） (Inline edit-area interaction, local coords matching pose rendering)
    for (var en : ed.getGraph().nodes) {
        if (panOnlyClick) break; // 重绑平移键不进编辑区交互 / the rebound pan button never enters edit areas
        if (!ed.expandedNodeIds.contains(en.id)) continue;
        if (ed.presence.isNodeLockedByOther(en.id, ed.ownerNodeId())) continue; // soft lock (same scope only)
        // 逐个检查：是否有更高 z-order 的非 Comment 节点实际遮挡了点击位置 (Check: does a higher-z non-Comment node actually occlude the click?)
        boolean occluded = false;
        for (var n : clickCandidates) {
            // z 序门控按比较判定，不依赖「排序候选里能遇到 en 就 break」：候选表由索引估算
            // 构建，估算短于渲染面板时 en 缺席，break 式门控会把身后的节点误判成遮挡者。
            // The z gate compares hit order directly instead of "break on meeting en in the
            // sorted candidates": the list comes from the index estimate, and when that falls
            // short of the rendered panel en is absent, which made the break form misjudge
            // behind-nodes as occluders.
            if (!GraphEditor.isOccluderInHitOrder(n, en)) continue;
            if (n.type == NodeType.COMMENT) continue;
            // 遮挡盒与 drawNode 的涂盖框同口径（JIT-1）：吸附原点 + 一次取整的宽。
            // The occluder box matches drawNode's painted frame (JIT-1): snapped origin plus
            // one rounded width.
            float sx = ScreenTransform.nodeX(ed::c2sX, n), sy = ScreenTransform.nodeY(ed::c2sY, n);
            float sw = NodeRenderer.nw(n) * ed.zoom;
            float nh = NodeRenderer.nh(n) * ed.zoom + 4; // nh() 含图表区域 / includes chart area
            if (ed.expandedNodeIds.contains(n.id))
                nh += EditPanel.expandedEditHeight(n, ed.nodeEditStatesById.get(n.id)) * ed.zoom;
            if (mx >= sx && mx <= sx + ScreenTransform.px(sw) && my >= sy && my <= sy + ScreenTransform.px(nh)) {
                occluded = true;
                break;
            }
        }
        if (occluded) {
            var st0 = ed.nodeEditStatesById.get(en.id);
            if (st0 != null) for (var b : st0.fields) b.setFocused(false);
            continue;
        }
        var st = ed.nodeEditStatesById.get(en.id);
        if (st == null) continue;
        // 局部鼠标换算与 drawNode 同源（JIT-1）：吸附原点 + 同一截断口径——悬停高亮与点击
        // 落点逐像素一致。 / Local mouse conversion shares drawNode's source (JIT-1): the
        // snapped origin plus the same truncation rule — hover highlight and click resolve
        // to the same pixel.
        float nsx = ScreenTransform.nodeX(ed::c2sX, en), nsy = ScreenTransform.nodeY(ed::c2sY, en);
        int lmx = (int)((mx - nsx) / ed.zoom), lmy = (int)((my - nsy) / ed.zoom);
        int editLocalY = EditAreaGeometry.editAreaTopWithChart(en, ed.zoom); // 使用 nh() 含图表区域 / use nh() to include chart area
        int numRows = st.fields.size();
        if (tryEditAreaToggleButtons(en, st, lmx, lmy, editLocalY, numRows)) return true;
        if (tryAudioPanelClicks(en, lmx, lmy, editLocalY, numRows)) return true;
        if (tryBusBandButtons(en, st, lmx, lmy, graph)) return true;
        if (tryEditAreaFieldClicks(en, st, mx, my, lmx, lmy, nsx, nsy, editLocalY, numRows)) return true;
    }
        return false;
    }

    /** 6f 后半拆出：原 tryExpandedEditAreaClicks 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f 后半）。
     *  开关钮族：REDSTONE_IN/OUT 频段槽、BOOL/MOUSE_JOYSTICK/GATE/T_FLIPFLOP/LATCH 翻转、
     *  「当前状态」行（TOGGLE_CUR_STATE 乐观镜像）与 MOVE/ROTATE/TX_OUT/SPEED_CTRL 正反转钮。
     *  6f second-half extraction: a verbatim inline block of the former tryExpandedEditAreaClicks.
     *  The toggle-button family: REDSTONE_IN/OUT frequency slots, the BOOL/MOUSE_JOYSTICK/
     *  GATE/T_FLIPFLOP/LATCH flips, the "current state" row (optimistic TOGGLE_CUR_STATE
     *  mirror) and the MOVE/ROTATE/TX_OUT/SPEED_CTRL forward/reverse buttons. */
    boolean tryEditAreaToggleButtons(GraphNode en, GraphEditor.EditState st, int lmx, int lmy, int editLocalY, int numRows) {
        // Frequency slots only exist for REDSTONE_IN/OUT nodes
        if (en.type == NodeType.REDSTONE_IN || en.type == NodeType.REDSTONE_OUT) {
            int freqLocalY = EditAreaGeometry.freqRowY(editLocalY, numRows);
            for (int fi = 0; fi < 2; fi++) {
                int bx = 4 + fi * 24;
                if (lmx >= bx && lmx <= bx + 20 && lmy >= freqLocalY && lmy <= freqLocalY + 20)
                {
                    // 切换热栏弹窗时，先复位旧节点的高亮态 (Reset old node's highlight when switching hotbar)
                    if (ed.popups.hotbarNode != null && ed.popups.hotbarNode != en) {
                        var old = ed.nodeEditStatesById.get(ed.popups.hotbarNode.id);
                        if (old != null) old.freqSlotSelected = -1;
                    }
                    st.freqSlotSelected = fi;
                    ed.popups.hotbarNode = (ed.popups.hotbarNode == en) ? null : en;
                    return true;
                }
            }
        }
        if (en.type == NodeType.BOOL && en.params.length > 0) {
            int boolLocalY = EditAreaGeometry.rowY(editLocalY, numRows);
            if (lmx >= 4 && lmx <= NodeRenderer.NW - 4 && lmy >= boolLocalY && lmy <= boolLocalY + 16)
            { en.params[0] = en.params[0] > 0.5f ? 0 : 1;
            var tOp = new io.github.y15173334444.create_schematic_compute.graph.GraphOp(
                io.github.y15173334444.create_schematic_compute.graph.OpType.TOGGLE_BOOL,
                ed.host.getBlockPos(), ed.ownerNodeId(), en.id, ed.host.getPlayerUUID());
            ed.sendOp(tOp); ed.recordOp(tOp, 0, 0, 0, null);
            return true; }}
        // CUSTOM 控件行点击（公开 API 波 1 批 C/批 D + 自绘套件）：几何与 EditPanel 绘制、
        // SpatialIndex.editHeight 同一账本（字段行 → BOOL 行 → ITEM 行 → widget 行）；
        // 内容超视口时行基线上移 scroll（纯客户端瞬态），滚动条优先于内容命中。
        // CUSTOM control-row clicks (wave 1 batches C/D + the drawing kit): the same ledger as
        // the EditPanel draw and SpatialIndex.editHeight (field → BOOL → ITEM → widget rows);
        // once the content overflows, the row base shifts up by the client-transient scroll,
        // and the scrollbar's hit-test wins over the content.
        if (en.type == NodeType.CUSTOM) {
            var spec = io.github.y15173334444.create_schematic_compute.graph.CustomNodeRegistry.get(en.customId);
            if (spec != null) {
                var cst = ed.nodeEditStatesById.get(en.id);
                int fieldRows = cst != null ? cst.fields.size() : 0;
                int nodeW = Math.round(NodeRenderer.nw(en));
                int contentRight = EditWidgetGeometry.contentRight(spec, nodeW);
                int scroll = EditWidgetGeometry.clampScroll(spec, cst != null ? cst.customScroll : 0);
                if (cst != null) cst.customScroll = scroll;
                int rowBase = EditWidgetGeometry.rowBase(editLocalY, scroll);

                // 滚动条先命中：拇指起拖，轨道点击翻一页（不发 op、不写 NBT）。
                // The scrollbar hits first: a thumb press starts a drag, a rail click pages
                // (no op, no NBT write).
                if (EditWidgetGeometry.overflowRightPad(spec) > 0) {
                    int viewH = io.github.y15173334444.create_schematic_compute.graph.SpatialIndex.customEditViewHeight(spec);
                    int contentH = io.github.y15173334444.create_schematic_compute.graph.SpatialIndex.customEditContentHeight(spec);
                    int rx0 = EditWidgetGeometry.railX0(nodeW), rx1 = EditWidgetGeometry.railX1(nodeW);
                    int ry0 = EditWidgetGeometry.railY0(editLocalY), ry1 = EditWidgetGeometry.railY1(editLocalY, viewH);
                    if (lmx >= rx0 && lmx <= rx1 && lmy >= ry0 && lmy <= ry1) {
                        int thumbH = EditWidgetGeometry.thumbHeight(ry0, ry1, viewH, contentH);
                        int thumbY = EditWidgetGeometry.thumbY0(ry0, ry1, thumbH, viewH, contentH, scroll);
                        if (lmy >= thumbY && lmy < thumbY + thumbH) {
                            ed.beginCustomScrollDrag(en.id, lmy);
                        } else if (cst != null) {
                            cst.customScroll = EditWidgetGeometry.clampScroll(spec,
                                scroll + (lmy < thumbY ? -viewH : viewH));
                        }
                        return true;
                    }
                }

                int boolRow = 0;
                var params = spec.params();
                for (int bi = 0; bi < params.size(); bi++) {
                    if (params.get(bi).kind() != io.github.y15173334444.create_schematic_compute.api.CustomNodeType.CustomParam.ParamKind.BOOL) continue;
                    int rowLocalY = EditAreaGeometry.rowY(rowBase, (fieldRows + boolRow));
                    if (lmx >= 4 && lmx <= contentRight && lmy >= rowLocalY && lmy <= rowLocalY + 16) {
                        if (bi < en.params.length) en.params[bi] = en.params[bi] > 0.5f ? 0 : 1;
                        var tOp = new io.github.y15173334444.create_schematic_compute.graph.GraphOp(
                            io.github.y15173334444.create_schematic_compute.graph.OpType.TOGGLE_BOOL,
                            ed.host.getBlockPos(), ed.ownerNodeId(), en.id,
                            0, null, 0f, 0f, 0, 0, 0, 0, bi, 0f, null,
                            0, 0, 0, 0, null, 0, 0, 0, null, 0L, ed.host.getPlayerUUID());
                        ed.sendOp(tOp); ed.recordOp(tOp, 0, 0, 0, null);
                        return true;
                    }
                    boolRow++;
                }
                // CUSTOM ITEM 槽位点击（批 D，条目 17①）：REDSTONE 频率槽同款交互——
                // 点击选中（freqSlotSelected = itemParams 序位）→ 热栏弹窗点击赋值
                // （SET_HOTBAR_ITEM，服务端按 CUSTOM itemParams 界校验）。
                // CUSTOM ITEM slot clicks (batch D, entry 17①): the REDSTONE frequency-slot
                // interaction — click to select, then the hotbar popup assigns.
                int itemRow = 0, itemIdx = 0;
                var mcI = Minecraft.getInstance();
                for (int ii = 0; ii < params.size(); ii++) {
                    if (params.get(ii).kind() != io.github.y15173334444.create_schematic_compute.api.CustomNodeType.CustomParam.ParamKind.ITEM) continue;
                    int slotLocalY = EditAreaGeometry.rowY(rowBase, (fieldRows + boolRow + itemRow));
                    int labelW = mcI.font.width(params.get(ii).key() + ":");
                    int ibx = 4 + labelW + 6;
                    if (lmx >= ibx && lmx <= ibx + 18 && lmy >= slotLocalY && lmy <= slotLocalY + 18) {
                        // 切换热栏弹窗时，先复位旧节点的高亮态（与 REDSTONE 槽同款）。
                        // Reset the old node's highlight when switching hotbar popups
                        // (same as the REDSTONE slots).
                        if (ed.popups.hotbarNode != null && ed.popups.hotbarNode != en) {
                            var old2 = ed.nodeEditStatesById.get(ed.popups.hotbarNode.id);
                            if (old2 != null) old2.freqSlotSelected = -1;
                        }
                        if (st != null) st.freqSlotSelected = itemIdx;
                        ed.popups.hotbarNode = (ed.popups.hotbarNode == en) ? null : en;
                        return true;
                    }
                    itemRow++; itemIdx++;
                }
                // CUSTOM 二维面板：字段/BOOL/ITEM 行之后、widget 行之前；点击/拖动改两轴
                // （接入轴只读，不发 op）。几何与 EditPanel 绘制同取 EditWidgetGeometry。
                // Custom 2-D pads: after the field/BOOL/ITEM rows and before the widget rows;
                // a press/drag moves both axes (a connected axis is read-only and sends no
                // op). The geometry matches the EditPanel draw via EditWidgetGeometry.
                int padRowIndex = fieldRows + boolRow + itemRow;
                for (int pi = 0; pi < spec.ui().pads().size(); pi++) {
                    var pad = spec.ui().pads().get(pi);
                    int rowLocalY = EditAreaGeometry.rowY(rowBase, padRowIndex);
                    int padBottom = rowLocalY + EditWidgetGeometry.padBlockH();
                    if (lmx >= 4 && lmx <= contentRight && lmy >= rowLocalY && lmy <= padBottom) {
                        int xIdx = EditWidgetGeometry.paramIndex(spec, pad.xParamKey());
                        int yIdx = EditWidgetGeometry.paramIndex(spec, pad.yParamKey());
                        if (xIdx < 0 || yIdx < 0 || xIdx >= en.params.length || yIdx >= en.params.length)
                            return true;
                        boolean xAuto = padPinConnected(ed, en, pad.xPin());
                        boolean yAuto = padPinConnected(ed, en, pad.yPin());
                        int cx0 = 8, cx1 = contentRight - 4;
                        int cy0 = rowLocalY + 4, cy1 = padBottom - 4;
                        if (!xAuto) {
                            float vx = EditWidgetGeometry.padAxisValue(
                                pad.minX(), pad.maxX(), lmx, cx0, cx1, false);
                            en.params[xIdx] = vx;
                            var op = io.github.y15173334444.create_schematic_compute.graph.GraphOp.setParam(
                                ed.host.getBlockPos(), ed.ownerNodeId(), en.id, xIdx, vx, ed.host.getPlayerUUID());
                            ed.sendOp(op); ed.recordOp(op, 0, 0, 0, null);
                        }
                        if (!yAuto) {
                            float vy = EditWidgetGeometry.padAxisValue(
                                pad.minY(), pad.maxY(), lmy, cy0, cy1, true);
                            en.params[yIdx] = vy;
                            var op = io.github.y15173334444.create_schematic_compute.graph.GraphOp.setParam(
                                ed.host.getBlockPos(), ed.ownerNodeId(), en.id, yIdx, vy, ed.host.getPlayerUUID());
                            ed.sendOp(op); ed.recordOp(op, 0, 0, 0, null);
                        }
                        if (!xAuto || !yAuto) ed.beginCustomWidgetDrag(en.id, pi, true);
                        return true;
                    }
                    padRowIndex += io.github.y15173334444.create_schematic_compute.api.CustomPad.PAD_ROWS;
                }
                // CUSTOM 编辑区组件（步进/循环/滑块）：参数绑定，写入走既有 SET_PARAM op；
                // 行在 pad 块之后，几何与绘制同取 EditWidgetGeometry.widgetRowWithPads。
                // 已接入（绑定的引脚有连线）时只读：吃掉点击、不发 op。
                // Custom edit-area widgets (stepper/cycler/slider): param-bound, writes ride
                // the existing SET_PARAM op; rows follow the pad blocks and share
                // EditWidgetGeometry.widgetRowWithPads with drawing. A connected widget (its
                // bound pin has a wire) is read-only: the click is consumed with no op.
                for (int wi = 0; wi < spec.ui().widgets().size(); wi++) {
                    var widget = spec.ui().widgets().get(wi);
                    int rowLocalY = EditAreaGeometry.rowY(rowBase, EditWidgetGeometry.widgetRowWithPads(spec, wi));
                    if (lmx < 4 || lmx > contentRight || lmy < rowLocalY || lmy > rowLocalY + 16) continue;
                    int pIdx = EditWidgetGeometry.paramIndex(spec, widget.paramKey());
                    if (pIdx < 0 || pIdx >= en.params.length) return true;
                    if (padPinConnected(ed, en, widget.pin())) return true; // 接入只读 / read-only
                    float cur = en.params[pIdx];
                    float next;
                    if (widget.kind() == io.github.y15173334444.create_schematic_compute.api.CustomWidget.Kind.STEPPER) {
                        int mid = (4 + contentRight) / 2;
                        next = EditWidgetGeometry.stepNext(cur, lmx < mid ? -widget.step() : widget.step());
                    } else if (widget.kind() == io.github.y15173334444.create_schematic_compute.api.CustomWidget.Kind.CYCLER) {
                        next = EditWidgetGeometry.cycleNext(cur, widget.states());
                    } else {
                        int bw = contentRight - 8;
                        next = EditWidgetGeometry.sliderValueAt(widget, lmx,
                            EditWidgetGeometry.sliderTrackX0(4, bw),
                            EditWidgetGeometry.sliderTrackX1(4, bw));
                        ed.beginCustomWidgetDrag(en.id, wi, false);
                    }
                    en.params[pIdx] = next;
                    var wOp = io.github.y15173334444.create_schematic_compute.graph.GraphOp.setParam(
                        ed.host.getBlockPos(), ed.ownerNodeId(), en.id, pIdx, next, ed.host.getPlayerUUID());
                    ed.sendOp(wOp); ed.recordOp(wOp, 0, 0, 0, null);
                    return true;
                }
            }
        }
        if (en.type == NodeType.MOUSE_JOYSTICK && en.params.length > 0) {
            // Toggle absolute/incremental mode via TOGGLE_BOOL op (same pipeline as BOOL)
            int mjLocalY = EditAreaGeometry.rowY(editLocalY, numRows);
            if (lmx >= 4 && lmx <= NodeRenderer.NW - 4 && lmy >= mjLocalY && lmy <= mjLocalY + 16)
            { en.params[0] = en.params[0] > 0.5f ? 0 : 1;
            var tOp = new io.github.y15173334444.create_schematic_compute.graph.GraphOp(
                io.github.y15173334444.create_schematic_compute.graph.OpType.TOGGLE_BOOL,
                ed.host.getBlockPos(), ed.ownerNodeId(), en.id, ed.host.getPlayerUUID());
            ed.sendOp(tOp); ed.recordOp(tOp, 0, 0, 0, null);
            return true; }
        }
        // 「当前状态」行 = 手动切换按钮（GATE / T_FLIPFLOP / LATCH，首个开关行，行高 16px）。
        // （旧「初始状态」行已随 1.3.0 退役：服务端权威下编译不重置时序态，该参数无存活
        // 语义——求值缺席播种改读 params[1] 状态镜像，本行随之成为首个开关行。）
        // 本地乐观翻 params[1] 与本地运行时显示镜像（按下即亮，不必等差分包）；权威落地走
        // TOGGLE_CUR_STATE op —— 服务端 OpExecutor 翻 params[1] 镜像、applyCurrentState 写
        // 运行时触发器映射并立即差分广播；op 自反，撤销/重做无需旧值。
        // The "Current state" row is a manual toggle button (GATE / T_FLIPFLOP / LATCH, the
        // first toggle row, 16px tall). (The old "initial state" row is retired in 1.3.0:
        // under server authority compiles no longer reset sequential state, so that
        // parameter had no living semantics — the absent-state seed now reads the params[1]
        // mirror and this row became the first toggle row.) Flips params[1] and the local
        // runtime display mirror optimistically (lights up on press, no diff-packet wait);
        // the authoritative landing rides the TOGGLE_CUR_STATE op — server-side OpExecutor
        // flips the params[1] mirror, applyCurrentState writes the runtime trigger map and
        // broadcasts the diff at once. The op is self-inverse, so undo/redo needs no
        // recorded old value.
        if ((en.type == NodeType.GATE || en.type == NodeType.T_FLIPFLOP || en.type == NodeType.LATCH)
            && en.params.length > 1) {
            int curLocalY = EditAreaGeometry.rowY(editLocalY, numRows);
            if (lmx >= 4 && lmx <= NodeRenderer.NW - 4 && lmy >= curLocalY && lmy <= curLocalY + 16) {
                en.params[1] = en.params[1] > 0.5f ? 0 : 1;
                var ff = ed.isInSubGraph() ? ed.getSubFlipflopStates() : ed.host.getFlipflopStates();
                if (ff != null && ff.containsKey(en.id)) ff.put(en.id, en.params[1] > 0.5f);
                var tOp = io.github.y15173334444.create_schematic_compute.graph.GraphOp.toggleCurState(
                    ed.host.getBlockPos(), ed.ownerNodeId(), en.id, ed.host.getPlayerUUID());
                ed.sendOp(tOp); ed.recordOp(tOp, 0, 0, 0, null);
                return true;
            }
        }
        // 正/反转按钮：只翻 rev 槽（SET_PARAM 精确写 0/1），不改数值 EditBox——数值可被
        // 引脚覆盖，翻符号会改到一个运行时被忽略的陈旧值。MOVE/ROTATE 的 rev 在 params[1]
        // （params[0] 是可接线的行程数）。
        // Forward/reverse: SET_PARAM only on the rev slot (exact 0/1) — never touches
        // the value EditBox (wire-overridable; flipping its sign would edit a value
        // the runtime ignores). MOVE/ROTATE keep rev at params[1] (params[0] is the
        // wireable travel amount).
        if (en.type == NodeType.MOVE || en.type == NodeType.ROTATE
            || en.type == NodeType.TX_OUT || en.type == NodeType.SPEED_CTRL) {
            int revLocalY = EditAreaGeometry.rowY(editLocalY, numRows);
            if (lmx >= 4 && lmx <= NodeRenderer.NW - 4 && lmy >= revLocalY && lmy <= revLocalY + 16) {
                int revIdx = (en.type == NodeType.MOVE || en.type == NodeType.ROTATE) ? 1 : 0;
                if (en.params.length > revIdx) {
                    float oldR = en.params[revIdx];
                    float newR = oldR > 0.5f ? 0f : 1f;
                    en.params[revIdx] = newR;
                    var sOp = io.github.y15173334444.create_schematic_compute.graph.GraphOp.setParam(
                        ed.host.getBlockPos(), ed.ownerNodeId(), en.id, revIdx, newR, ed.host.getPlayerUUID());
                    ed.sendOp(sOp);
                    ed.recordOp(sOp, 0, 0, oldR, null);
                }
                return true;
            }
        }
        return false;
    }

    /** 6f 后半拆出：原 tryExpandedEditAreaClicks 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f 后半）。
     *  音频与分段面板族：MUSIC 播放三行段、CHANNEL 布局预设（含幽灵线本地镜像）、
     *  HUD_PITCH_LADDER 行、FORMULA warm 与 ANGLE_UNWRAP 折返两段式。
     *  6f second-half extraction: a verbatim inline block of the former tryExpandedEditAreaClicks.
     *  The audio & segmented-panel family: the MUSIC playback rows, CHANNEL layout presets
     *  (with the ghost-wire local mirror), HUD_PITCH_LADDER rows, and the FORMULA warm /
     *  ANGLE_UNWRAP segmented toggles. */
    boolean tryAudioPanelClicks(GraphNode en, int lmx, int lmy, int editLocalY, int numRows) {
        // ── v1.2.6 音频节点编辑区按钮 / audio-node edit-panel buttons ──
        // 几何与 EditPanel.renderAt 对应段落逐行对齐（editLocalY + 4 + numRows*18 起）。
        if (en.type == NodeType.MUSIC && en.params.length > 0) {
            // 播放编辑区三行点击段（与 EditPanel.renderAt 几何一致）：
            // 行0 输入激活 [高电平](p1=1)/[上升沿](p1=0)、行1 播放 [从头](p2=1)/[继续](p2=0)、
            // 行2 循环开关（p0 翻转）。
            // Playback edit-panel click segments (geometry matches EditPanel.renderAt):
            // row 0 activation [high](p1=1)/[edge](p1=0), row 1 playback
            // [from head](p2=1)/[continue](p2=0), row 2 the loop toggle (flips p0).
            int segGap = 4, segW = (NodeRenderer.NW - 12 - segGap) / 2;
            for (int r = 0; r < 2; r++) {
                int segY = EditAreaGeometry.rowY(editLocalY, (numRows + r));
                if (lmy < segY || lmy > segY + 16) continue;
                for (int i = 0; i < 2; i++) {
                    int bx = 4 + i * (segW + segGap);
                    if (lmx < bx || lmx > bx + segW) continue;
                    int pIdx = r == 0 ? 1 : 2;
                    float target = i == 0 ? 1f : 0f; // 左 = 高电平/从头 / left = high/from head
                    if (en.params.length > pIdx && en.params[pIdx] != target) {
                        float oldV = en.params[pIdx];
                        en.params[pIdx] = target;
                        var sOp = io.github.y15173334444.create_schematic_compute.graph.GraphOp.setParam(
                            ed.host.getBlockPos(), ed.ownerNodeId(), en.id, pIdx, target, ed.host.getPlayerUUID());
                        ed.sendOp(sOp); ed.recordOp(sOp, 0, 0, oldV, null);
                    }
                    return true;
                }
            }
            int rowY = EditAreaGeometry.rowY(editLocalY, (numRows + 2));
            if (lmx >= 4 && lmx <= NodeRenderer.NW - 4 && lmy >= rowY && lmy <= rowY + 16) {
                float oldV = en.params[0];
                float newV = oldV > 0.5f ? 0f : 1f;
                en.params[0] = newV;
                var sOp = io.github.y15173334444.create_schematic_compute.graph.GraphOp.setParam(
                    ed.host.getBlockPos(), ed.ownerNodeId(), en.id, 0, newV, ed.host.getPlayerUUID());
                ed.sendOp(sOp); ed.recordOp(sOp, 0, 0, oldV, null);
                return true;
            }
        }
        if (en.type == NodeType.CHANNEL && en.params.length > 0) {
            // 布局预设两行（3+2）点击段，几何与 EditPanel 一致 / layout presets, two rows
            int gap = 4;
            int btnW = (NodeRenderer.NW - 12 - 2 * gap) / 3;
            for (int idx = 0; idx < io.github.y15173334444.create_schematic_compute.graph.ChannelLayout.layoutCount(); idx++) {
                int bx = 4 + (idx % 3) * (btnW + gap);
                int rowY = EditAreaGeometry.rowY(editLocalY, (numRows + idx / 3));
                if (lmy >= rowY && lmy <= rowY + 16 && lmx >= bx && lmx <= bx + btnW) {
                    if ((int) en.params[0] != idx) {
                        float oldV = en.params[0];
                        en.params[0] = idx;
                        var sOp = io.github.y15173334444.create_schematic_compute.graph.GraphOp.setParam(
                            ed.host.getBlockPos(), ed.ownerNodeId(), en.id, 0, idx, ed.host.getPlayerUUID());
                        ed.sendOp(sOp); ed.recordOp(sOp, 0, 0, oldV, null);
                        // 服务端 apply 会随 SET_PARAM 做引脚集合整体替换（ensureChannelBands）
                        // + stale 连线剪枝（rebuildInputCache），但这条 op 的回显要么不达发起者、
                        // 要么被未变守卫跳过（params 已手写）——本地不补这两步，旧声道 pinId 上的
                        // 连线就成了幽灵线：服务端已剪、本地还画着，下一次权威同步一到整批消失
                        //（「连线回退」），且此后画的新线可能携旧声道名被服务端静默跳过。
                        // The server apply rebuilds the pin set wholesale (ensureChannelBands)
                        // and prunes stale wires (rebuildInputCache) with SET_PARAM, but this
                        // op's echo either never reaches the originator or is skipped by the
                        // unchanged guard (params written by hand) - without mirroring both
                        // steps locally, wires on old channel pinIds become ghosts (pruned
                        // server-side, still drawn locally) that the next authoritative sync
                        // wipes ("wires revert"), and wires drawn afterwards can carry stale
                        // channel names the server silently skips.
                        en.ensureChannelBands();
                        ed.getGraph().invalidateTopo();
                    }
                    return true;
                }
            }
        }
        if (en.type == NodeType.HUD_PITCH_LADDER && en.params.length > 1) {
            for (int r = 0; r < 2; r++) {
                int rowY = EditAreaGeometry.rowY(editLocalY, (numRows + r));
                if (lmx >= 4 && lmx <= NodeRenderer.NW - 4 && lmy >= rowY && lmy <= rowY + 16) {
                    int dir = lmx <= 20 ? -1 : (lmx >= NodeRenderer.NW - 20 ? 1 : 0);
                    if (dir != 0) {
                        int cur = (int) en.params[r];
                        int lo = r == 0 ? 5 : 1, hi = r == 0 ? 90 : 30;
                        int newV = Math.max(lo, Math.min(hi, cur + dir * (r == 0 ? 5 : 1)));
                        if (newV != cur) {
                            en.params[r] = newV;
                            var sOp = io.github.y15173334444.create_schematic_compute.graph.GraphOp.setParam(
                                ed.host.getBlockPos(), ed.ownerNodeId(), en.id, r, newV, ed.host.getPlayerUUID());
                            ed.sendOp(sOp); ed.recordOp(sOp, 0, 0, cur, null);
                        }
                    }
                    return true;
                }
            }
        }
        // FORMULA warm 两段式切换（刀5）：摘要行后第一行；求值策略设置、无引脚。
        // 左半=严格冻结(0)、右半=温启动(1)，SET_PARAM 精确设值（信号发生器模式切换同款 op）。
        // FORMULA warm segmented toggle (knife 5): first row after the summary; pinless eval-policy
        // setting. Left = strict freeze (0), right = warm (1) — exact-value SET_PARAM (same op as the
        // signal generator's mode switch).
        if (en.type == NodeType.FORMULA && en.params.length > 0) {
            int warmLocalY = EditAreaGeometry.rowY(editLocalY, 1); // 摘要行(row 0)之后 / after the summary row
            int warmW = NodeRenderer.nw(en); // FORMULA = WIDE_NW / wide node panel width
            int gap = 4, btnW = (warmW - 12 - gap) / 2;
            for (int i = 0; i < 2; i++) {
                int bx = 4 + i * (btnW + gap);
                if (lmy >= warmLocalY && lmy <= warmLocalY + 16 && lmx >= bx && lmx <= bx + btnW) {
                    int target = i; // 0=严格冻结 1=温启动 / 0 = strict freeze, 1 = warm
                    if ((en.params[0] > 0.5f ? 1 : 0) != target) {
                        float oldWarm = en.params[0];
                        en.params[0] = target;
                        var wOp = io.github.y15173334444.create_schematic_compute.graph.GraphOp.setParam(
                            ed.host.getBlockPos(), ed.ownerNodeId(), en.id, 0, (float) target, ed.host.getPlayerUUID());
                        ed.sendOp(wOp); ed.recordOp(wOp, 0, 0, oldWarm, null);
                    }
                    return true;
                }
            }
        }
        // ANGLE_UNWRAP 折返区间两段式切换（FORMULA warm 同款几何，节点行 0）：
        // 左 = 双向最短步进 (-180,180]，右 = 单向前进一步 [0,360)。
        // SET_PARAM 精确设值（信号发生器模式切换同款 op）。
        // ANGLE_UNWRAP fold-range segmented toggle (FORMULA warm geometry, node row 0):
        // left = shortest-step (-180,180], right = always-forward [0,360).
        // Exact-value SET_PARAM (same op as the signal generator's mode switch).
        if (en.type == NodeType.ANGLE_UNWRAP && en.params.length > 0) {
            int modeLocalY = EditAreaGeometry.rowY(editLocalY, 0);
            int modeW = NodeRenderer.nw(en);
            int gap = 4, btnW = (modeW - 12 - gap) / 2;
            for (int i = 0; i < 2; i++) {
                int bx = 4 + i * (btnW + gap);
                if (lmy >= modeLocalY && lmy <= modeLocalY + 16 && lmx >= bx && lmx <= bx + btnW) {
                    int target = i; // 0 = -180~+180 折返，1 = 0~360 折返 / fold range pick
                    if ((en.params[0] > 0.5f ? 1 : 0) != target) {
                        float oldV = en.params[0];
                        en.params[0] = target;
                        var mOp = io.github.y15173334444.create_schematic_compute.graph.GraphOp.setParam(
                            ed.host.getBlockPos(), ed.ownerNodeId(), en.id, 0, (float) target, ed.host.getPlayerUUID());
                        ed.sendOp(mOp); ed.recordOp(mOp, 0, 0, oldV, null);
                    }
                    return true;
                }
            }
        }
        return false;
    }

    /** 6f 后半拆出：原 tryExpandedEditAreaClicks 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f 后半）。
     *  BUS_IN/OUT 频段 +/-：先提交未保存 busBox，再按 pinId（频段名）清连线（旧索引回退保留）。
     *  6f second-half extraction: a verbatim inline block of the former tryExpandedEditAreaClicks.
     *  The BUS_IN/OUT band +/- buttons: commit any unsaved busBox first, then prune
     *  connections by pinId (band name), keeping the legacy index fallback. */
    boolean tryBusBandButtons(GraphNode en, GraphEditor.EditState st, int lmx, int lmy, NodeGraph graph) {
        // 类型片为只读指示器（2026-11-08 拍板）：类型定义由连线驱动（落线即声明、摘线即
        // 回灰），芯片只显示当前类型、不再切换——点击处理退役。
        // The type chip is a read-only indicator (2026-11-08 decision): types are wire-driven
        // (landing a wire declares, removing it greys), so the chip only shows the current
        // type and no longer switches it — the click handling is retired.
        // BUS_IN/OUT 频段 +/- 按钮（先提交未保存的 busBox，防止名称丢失） (BUS_IN/OUT band +/- buttons; commit unsaved busBox first to avoid name loss)
        if ((en.type == NodeType.BUS_IN || en.type == NodeType.BUS_OUT) && st.bandAddBtnW > 0) {
            // 提交当前节点的 busBox（如有未保存的频道名编辑） (Commit current node's busBox if unsaved channel name edits exist)
            if (st.busBox != null && st.busNode != null
                && !st.busBox.getValue().equals(st.busNode.signalName))
                ed.bus.commitBusBox(st);
        }
        if ((en.type == NodeType.BUS_IN || en.type == NodeType.BUS_OUT) && st.bandAddBtnW > 0) {
            if (lmx >= st.bandAddBtnX && lmx <= st.bandAddBtnX + st.bandAddBtnW
                && lmy >= st.bandAddBtnY && lmy <= st.bandAddBtnY + st.bandAddBtnH) {
                // + 按钮：添加新频段（初始 EMPTY，灰态；类型由连线驱动声明），同步同总线名节点
                // (+ button: add a new band starting EMPTY — grey; the type is declared by
                // the wire that lands on it)
                if (en.signalBands == null) en.signalBands = new java.util.ArrayList<>();
                String name = "band_" + en.signalBands.size();
                en.signalBands.add(name);
                en.bandTypes.add(PinType.EMPTY);
                en.bandsDirty = true;
                ed.bus.syncBusBands(en);
                // 结构上传不因冲突跳过（服务端按结构/定义两层仲裁）/ server arbitrates
                net.neoforged.neoforge.network.PacketDistributor.sendToServer(
                    new io.github.y15173334444.create_schematic_compute.network.BusBandUploadPacket(
                        ed.host.getBlockPos(), en.signalName, en.signalBands, en.id));
                ed.nodeEditStatesById.put(en.id, ed.createEditState(en));
                return true;
            }
            if (lmx >= st.bandRemoveBtnX && lmx <= st.bandRemoveBtnX + st.bandRemoveBtnW
                && lmy >= st.bandRemoveBtnY && lmy <= st.bandRemoveBtnY + st.bandRemoveBtnH) {
                if (en.signalBands != null && !en.signalBands.isEmpty()) {
                    int removedPin = en.signalBands.size() - 1;
                    String removedBand = en.signalBands.get(removedPin);
                    // Remove connections by pinId param (band name), not by index.
                    // 按 pinId 参段（频段名）而非索引清理连线。
                    graph.removeConnectionsIf(c ->
                        (c.fromId == en.id && removedBand.equals(PinId.paramOf(c.fromPinId)))
                        || (c.toId == en.id && removedBand.equals(PinId.paramOf(c.toPinId))));
                    // Legacy fallback: also remove by index for unmigrated connections
                    graph.removeConnectionsIf(c ->
                        (c.fromId == en.id && c.fromPin == removedPin && c.fromPinId == null)
                        || (c.toId == en.id && c.toPin == removedPin && c.toPinId == null));
                    en.signalBands.remove(removedPin);
                    if (removedPin < en.bandTypes.size()) en.bandTypes.remove(removedPin);
                    en.bandsDirty = true;
                    // 频段形状变更（引脚增删）的图变更信号——收尾在形状改完后发（原先只有
                    // 重绘半边：换段剪线/索引回落不重推，条目 44 同族）；连线摘除的信号由
                    // 变更口收口。 / The band-shape change's graph-change signal — the tail
                    // fires once the shape is rewritten (it used to carry the redraw half only:
                    // the segment prune / index fall-back never re-derived, entry 44's family);
                    // the wire removals carry their signal in the change method.
                    graph.signalGraphChange();
                    ed.bus.syncBusBands(en);
                    // 结构上传不因冲突跳过（服务端按结构/定义两层仲裁）/ server arbitrates
                    net.neoforged.neoforge.network.PacketDistributor.sendToServer(
                        new io.github.y15173334444.create_schematic_compute.network.BusBandUploadPacket(
                            ed.host.getBlockPos(), en.signalName, en.signalBands, en.id));
                    ed.nodeEditStatesById.put(en.id, ed.createEditState(en));
                }
                return true;
            }
        }
        return false;
    }

    /** 声明引脚载荷类型（SET_PIN_TYPE 本地镜像 + 上行；BUS_OUT 改声明后同步频段定义）。
     *  Declare a pin's payload type (SET_PIN_TYPE local mirror + upload; a BUS_OUT
     *  redeclaration then re-syncs the band definition). */
    void applyPinType(GraphNode n, int pin,
                              io.github.y15173334444.create_schematic_compute.graph.PinType t) {
        var op = io.github.y15173334444.create_schematic_compute.graph.GraphOp.setPinType(
            ed.host.getBlockPos(), ed.ownerNodeId(), n.id, pin, t.code, ed.host.getPlayerUUID());
        io.github.y15173334444.create_schematic_compute.graph.OpExecutor.apply(ed.getGraph(), op);
        ed.sendOp(op);
        if (n.type == NodeType.BUS_OUT) ed.bus.syncBusBands(n);
        ed.nodeEditStatesById.put(n.id, ed.createEditState(n));
    }

    /** 连接时声明（全切换）：拖线连上 BUS_OUT 频段脚时，声明切成对端引脚类型——空槽补声明、
     *  显式声明随连接改写（判定单源见 {@link PinType#autoDeclareFrom}；对端为空/
     *  同型不动）。改声明走 reconcile 类型换段重绑，对端不匹配的线剪除（本路径下即被替换
     *  的旧线）——「类型合法性优先于保线」契约按声明语义生效。
     *  Declare at connect (full switch): when a drag-connect lands on a BUS_OUT band pin,
     *  the declaration switches to the peer pin's type — empty slots fill, explicit
     *  declarations rewrite (the decision lives in {@link PinType#autoDeclareFrom};
     *  an empty/matching peer is inert). A redeclaration runs reconcile's type-segment
     *  rebind, pruning peer-mismatched wires (here: the wire being replaced). */
    void maybeAutoDeclareBandType(int fromId, int fromPin, int toId, int toPin) {
        var toN = ed.getGraph().findNode(toId);
        var fromN = ed.getGraph().findNode(fromId);
        if (toN == null || fromN == null
            || (toN.type != NodeType.BUS_OUT && toN.type != NodeType.PRIVATE_OUT)) return;
        if (toN.type == NodeType.BUS_OUT) {
            if (toN.signalBands == null || toPin < 0 || toPin >= toN.signalBands.size()) return;
        } else if (toPin != 0) return;
        var peer = fromN.outputType(fromPin);
        var declared = PinType.autoDeclareFrom(toN.bandType(toPin), peer);
        if (declared != null) applyPinType(toN, toPin, declared);
    }

    /** 落线前替换：目标是 BUS_OUT 频段脚且已有入线时先摘旧线（REMOVE_CONN 同款镜像 + 撤销
     *  记录），腾出输入位——「落到已占用频段脚 = 替换旧线」的全切换语义（同一条线重放不动）。
     *  Replace before landing: when a BUS_OUT band-pin target already carries a wire,
     *  remove it first (the REMOVE_CONN mirror + undo record) to free the input slot —
     *  the full-switch "drop on an occupied band pin replaces the old wire" semantics
     *  (redropping the very same wire is left alone). */
    void replaceOccupiedBandTarget(int fromId, int fromPin, int toId, int toPin) {
        var toN = ed.getGraph().findNode(toId);
        if (toN == null || toN.type != NodeType.BUS_OUT
            || toN.signalBands == null || toPin < 0 || toPin >= toN.signalBands.size()) return;
        // 暗源落不上新线（对端未声明），不动旧线——避免「替换吞了旧线、新线又被拒」。
        // A dark source cannot land the new wire (peer undeclared) — never touch the old wire,
        // so a replace cannot swallow it and leave nothing.
        var fromN = ed.getGraph().findNode(fromId);
        if (fromN == null || fromN.outputType(fromPin) == PinType.EMPTY) return;
        var old = ed.getGraph().connections.stream()
            .filter(c -> c.toId == toId && c.toPin == toPin).findFirst().orElse(null);
        if (old == null || (old.fromId == fromId && old.fromPin == fromPin)) return;
        ed.getGraph().removeConnection(old.fromId, old.fromPin, old.toId, old.toPin);
        var rcOp = io.github.y15173334444.create_schematic_compute.graph.GraphOp.removeConn(
            ed.host.getBlockPos(), ed.ownerNodeId(), old.fromId, old.fromPin, old.toId, old.toPin,
            old.fromPinId, old.toPinId, ed.host.getPlayerUUID());
        ed.sendOp(rcOp);
        ed.recordOp(rcOp, old.fromId, old.fromPin, old.toId, null);
    }

    /** 6f 后半拆出：原 tryExpandedEditAreaClicks 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f 后半）。
     *  字段聚焦族：IMAGE 帧开关、KEYBOARD/GAMEPAD 面板、DSG 模式切换、FORMULA/COMMENT 的
     *  MLE + 补全弹窗、DSG 条件字段与通用字段/取色钮。
     *  6f second-half extraction: a verbatim inline block of the former tryExpandedEditAreaClicks.
     *  The field-focus family: IMAGE frame toggles, the KEYBOARD/GAMEPAD panel, the DSG
     *  mode toggles, the FORMULA/COMMENT MLE with its suggestion popup, and the DSG
     *  conditional / generic fields + colour button. */
    boolean tryEditAreaFieldClicks(GraphNode en, GraphEditor.EditState st, double mx, double my, int lmx, int lmy,
                                           float nsx, float nsy, int editLocalY, int numRows) {
        if ((en.type == NodeType.IMAGE || en.type == NodeType.IMAGE_SEQUENCE) && en.params.length > 3) {
            for (int ti = 0; ti < 2; ti++) {
                int tgY = EditAreaGeometry.rowY(editLocalY, (numRows + ti));
                if (lmx >= 4 && lmx <= NodeRenderer.NW - 4 && lmy >= tgY && lmy <= tgY + 14) {
                    en.params[3 + ti] = en.params[3 + ti] > 0.5f ? 0 : 1;
                    var toggleOp = new io.github.y15173334444.create_schematic_compute.graph.GraphOp(
                        io.github.y15173334444.create_schematic_compute.graph.OpType.SET_IMAGE_FRAME_TOGGLE,
                        ed.host.getBlockPos(), ed.ownerNodeId(), en.id, 0, null, 0f, 0f,
                        0, 0, 0, 0, 0, 0f, null, 0, 0, 0, 0, null, 0, ti, 0,
                        net.minecraft.world.item.ItemStack.EMPTY, 0L, ed.host.getPlayerUUID());
                    ed.sendOp(toggleOp); ed.recordOp(toggleOp, 0, 0, 0, null);
                    return true; }
            }
        }
        if (en.type == NodeType.KEYBOARD || en.type == NodeType.GAMEPAD_BUTTON) {
            int kbLocalY = EditAreaGeometry.rowY(editLocalY, 0);
            if (EditPanel.handleKeyboardClick(en, st, lmx, lmy - kbLocalY, io.github.y15173334444.create_schematic_compute.client.editor.NodeRenderer.nw(en))) return true;
        }
        // DEBUG_SIGNAL_GEN mode toggle buttons
        if (en.type == NodeType.DEBUG_SIGNAL_GEN) {
            String hit = EditPanel.hitModeToggle(0, editLocalY, NodeRenderer.nw(en), en, lmx, lmy);
            if (hit != null) {
                handleModeToggleClick(en, st, hit);
                return true;
            }
        }
        // FORMULA multi-line editor: single MultiLineEditBox covers full edit panel height
        int enW = io.github.y15173334444.create_schematic_compute.client.editor.NodeRenderer.nw(en);
        // EditBox focus/click
        // FORMULA / COMMENT multi-line editor: MultiLineEditBox covers full edit panel height
        if (en.type == NodeType.FORMULA || en.type == NodeType.COMMENT) {
            // 刀5:FORMULA 的 MLE 在摘要行 + warm 参数行之后,偏移 = 4 + (1 + 参数行数) * 18
            // Knife 5: FORMULA's MLE sits below the summary + warm param rows; offset = 4 + (1 + paramRows) * 18
            int mleRowOff = en.type == NodeType.FORMULA ? 4 + (1 + en.type.editableParamCount()) * 18 : -1;
            for (int fi = 0; fi < st.fields.size(); fi++) {
                var b = st.fields.get(fi);
                // Check suggestion popup first (rendered on top of the MLE)
                if (b instanceof io.github.y15173334444.create_schematic_compute.client.MultiLineEditBox mleBox) {
                    var popup = mleBox.getSuggestPopup();
                    if (popup.isVisible()) {
                        // popup rendered at C=5.5 in screen space → use screen coords
                        // 候选框在 C=5.5 屏幕空间渲染 → 使用屏幕坐标
                        String accepted = popup.mouseClicked((int)mx, (int)my);
                        if (accepted != null) {
                            b.setFocused(true);
                            mleBox.replaceCurrentWordForPopup(accepted);
                            return true;
                        }
                        // Click outside popup but on MLE: close popup, don't steal focus
                        int mleY2, mleH2;
                        if (en.type == NodeType.COMMENT) {
                            mleY2 = 6;
                            mleH2 = Math.round(en.commentHeight) - 12;
                        } else {
                            mleY2 = editLocalY + mleRowOff;
                            mleH2 = Math.max(b.getHeight(), 18);
                        }
                        if (lmx >= 0 && lmx <= enW && lmy >= mleY2 && lmy <= mleY2 + mleH2) {
                            popup.close();
                            // fall through: let normal MLE handling below focus & position cursor
                        } else {
                            continue; // click outside both popup and MLE
                        }
                    }
                }
                int mleY, mleH;
                if (en.type == NodeType.COMMENT) {
                    // MLE fills body minus edit button: X=6..w-18, Y=6, H=body-12
                    mleY = 6;
                    mleH = Math.round(en.commentHeight) - 12;
                    enW = Math.round(en.commentWidth) - 28; // leave room for left button
                } else {
                    mleY = editLocalY + mleRowOff;
                    mleH = Math.max(b.getHeight(), 18);
                }
                if (lmx >= 0 && lmx <= enW && lmy >= mleY && lmy <= mleY + mleH) {
                    b.setFocused(true);
                    // MLE coordinates are graph-space; convert mouse to graph-space
                    // MLE 坐标为图空间，将鼠标转换为图空间坐标
                    float gx = (float)((mx - nsx) / ed.zoom), gy = (float)((my - nsy) / ed.zoom);
                    if (b.mouseClicked(gx, gy, 0)) ed.editBoxDragNodeId = en.id;
                    if (!ed.tabHeld && ed.selectedNode != en) {
                        ed.selectedNode = en; ed.selectedNodes.clear(); ed.selectedNodes.add(en);
                    }
                } else b.setFocused(false);
            }
        } else if (en.type == NodeType.DEBUG_SIGNAL_GEN) {
            // EditBox positions match EditPanel.renderAt layout: mode toggles (2 rows) + conditional fields
            int dsgFieldRow = 2; // mode toggle rows come first
            int setMode = en.params.length > 0 ? (int) en.params[0] : 0;
            int outMode = en.params.length > 1 ? (int) en.params[1] : 0;
            int fieldIdx = 0;
            // formula field (if SET_FORMULA)
            if (setMode == io.github.y15173334444.create_schematic_compute.graph.DebugSignals.SET_FORMULA) {
                if (fieldIdx < st.fields.size()) {
                    var b = st.fields.get(fieldIdx);
                    int fy = EditAreaGeometry.rowY(editLocalY, dsgFieldRow);
                    if (lmx >= 0 && lmx <= enW && lmy >= fy && lmy <= fy + 18) {
                        b.setFocused(true); b.mouseClicked(mx, my, 0);
                        if (!ed.tabHeld && ed.selectedNode != en) {
                            ed.selectedNode = en; ed.selectedNodes.clear(); ed.selectedNodes.add(en);
                        }
                    } else b.setFocused(false);
                    fieldIdx++;
                }
                dsgFieldRow++;
            }
            // speed (manual+OUT_FREQ), amplitude (manual only)
            for (int ci = 0; ci < 2; ci++) {
                boolean visible = switch (ci) {
                    case 0 -> setMode == io.github.y15173334444.create_schematic_compute.graph.DebugSignals.SET_MANUAL
                        && outMode == io.github.y15173334444.create_schematic_compute.graph.DebugSignals.OUT_FREQ;
                    case 1 -> setMode == io.github.y15173334444.create_schematic_compute.graph.DebugSignals.SET_MANUAL;
                    default -> false;
                };
                if (!visible) continue;
                if (fieldIdx < st.fields.size()) {
                    var b = st.fields.get(fieldIdx);
                    int fy = EditAreaGeometry.rowY(editLocalY, dsgFieldRow);
                    if (lmx >= 0 && lmx <= enW && lmy >= fy && lmy <= fy + 18) {
                        b.setFocused(true); b.mouseClicked(mx, my, 0);
                        if (!ed.tabHeld && ed.selectedNode != en) {
                            ed.selectedNode = en; ed.selectedNodes.clear(); ed.selectedNodes.add(en);
                        }
                    } else b.setFocused(false);
                    fieldIdx++;
                }
                dsgFieldRow++;
            }
            // Unfocus remaining fields
            while (fieldIdx < st.fields.size()) {
                st.fields.get(fieldIdx).setFocused(false);
                fieldIdx++;
            }
        } else if (en.type != NodeType.COMMENT) {
            // Color button click for TEXT/DATA nodes
            if ((en.type == NodeType.TEXT || en.type == NodeType.DATA) && st.colorButton != null) {
                // Color swatch is rendered after the generic fields, at row = st.fields.size()
                int colorFieldRow = st.fields.size();
                int swatchLabelW = Minecraft.getInstance().font.width(
                    net.minecraft.client.resources.language.I18n.get("param.create_schematic_compute.color") + ":") + 6;
                int swatchX = 4 + swatchLabelW;
                int swatchY = EditAreaGeometry.rowY(editLocalY, colorFieldRow);
                int swatchSize = 16;
                if (lmx >= swatchX && lmx <= swatchX + swatchSize
                    && lmy >= swatchY && lmy <= swatchY + swatchSize) {
                    st.colorButton.setPosition(swatchX, swatchY);
                    st.colorButton.mouseClicked(lmx, lmy, 0);
                    return true;
                }
            }
            for (int fi = 0; fi < st.fields.size(); fi++) {
                var b = st.fields.get(fi);
                int fy = EditAreaGeometry.rowY(editLocalY, fi);
                if (lmx >= 0 && lmx <= enW && lmy >= fy && lmy <= fy + 18) {
                    b.setFocused(true); b.mouseClicked(mx, my, 0);
                    // 点击编辑区时自动选中所属节点 (auto-select owning node on edit-area click)
                    if (!ed.tabHeld && ed.selectedNode != en) {
                        ed.selectedNode = en; ed.selectedNodes.clear(); ed.selectedNodes.add(en);
                    }
                }
                else b.setFocused(false);
            }
        }
        return false;
    }

    /** 处理 DEBUG_SIGNAL_GEN 模式切换点击（实现拆至 NodeEditStateFactory，步骤 6a）。
     *  Handle DEBUG_SIGNAL_GEN mode-toggle clicks (implementation extracted to NodeEditStateFactory). */
    void handleModeToggleClick(GraphNode node, GraphEditor.EditState st, String hit) {
        NodeEditStateFactory.handleModeToggleClick(ed, node, st, hit);
    }

    /** 组件绑定的输入引脚是否有连线（「接入 = 只读」的客户端判定）。/ Whether a widget's
     *  bound input pin has a wire (the client side of "connected = read-only").
     *  @param ed 编辑器 / the editor
     *  @param en 节点 / the node
     *  @param pin 输入引脚序号（-1 = 不绑定）/ the input-pin index (-1 = unbound)
     *  @return 有连线时为 true / true when the pin has a wire */
    private static boolean padPinConnected(GraphEditor ed, GraphNode en, int pin) {
        return pin >= 0 && ed.getGraph() != null && ed.getGraph().hasInputConnection(en.id, pin);
    }

}
