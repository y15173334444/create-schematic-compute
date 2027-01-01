package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.MultiLineEditBox;
import io.github.y15173334444.create_schematic_compute.client.colorpicker.ColorPickerButton;
import io.github.y15173334444.create_schematic_compute.graph.FormulaParser;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.GraphOp;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.OpType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 节点编辑状态工厂（自 {@link GraphEditor} 拆分，docs/gui-decomposition-plan.md 步骤 6a）：
 * 按节点类型构建展开面板的 {@link GraphEditor.EditState}（参数框 / 信号名 / 频段 / 文本 /
 * 取色按钮 / 公式编辑器 / 调试信号发生器条件面板），以及调试信号发生器的模式切换状态机。
 * The node edit-state factory (split out of {@link GraphEditor}, roadmap step 6a): builds the
 * expanded panel's {@link GraphEditor.EditState} per node type — param boxes, signal name,
 * bands, text, colour buttons, the formula editor and the debug signal generator's conditional
 * panel — plus the debug generator's mode-toggle state machine.
 *
 * <p><b>行为零变更</b>：实现逐字搬迁。 lambdas 捕获的 op 记录 / 发送（recordOp / host.sendOp）、
 * enterActions 注册、回显抑制标志等编辑器内部成员经传入的 {@code ed} 引用访问（同包，成员已放宽
 * 到包级）；视图/画笔参数（zoom / colorPicker）同样经 ed 取用。返回的 EditState 仍由编辑器
 * 持有（nodeEditStatesById）。
 * <b>Behaviour-preserving</b>: bodies moved verbatim. The op recording/sending (recordOp /
 * host.sendOp), enterActions registration and the echo-suppression flag captured by the lambdas
 * are reached through the passed-in {@code ed} reference (same package; members widened to
 * package level), as are the view/brush parameters (zoom / colorPicker). The returned EditState
 * is still owned by the editor (nodeEditStatesById).</p>
 */
final class NodeEditStateFactory {
    /** 独立 logger：不引用 (root) 包的 @Mod 类——其静态初始化依赖 MC 注册表，
     *  而 LoggerFactory 不依赖注册表，headless/JUnit 下也能安全完成类初始化。日志名为本类 FQCN。
     *  Same-name standalone logger: never references the @Mod class — its static init needs
     *  the Minecraft registries, while LoggerFactory does not, so class init stays safe in
     *  plain JUnit too. The log name is this class's FQCN. */
    private static final Logger LOGGER = LoggerFactory.getLogger(NodeEditStateFactory.class);

    private NodeEditStateFactory() { }

    /**
     * 解析参数框文本：成功返回新数值，空/半截返回上次已提交数（issue：输入框同步）。
     * Parse param-box text: a valid number wins; empty/partial keeps the last committed value.
     */
    static float resolveParamDraftValue(String text, float lastCommitted) {
        try {
            return Float.parseFloat(text.trim());
        } catch (Exception e) {
            // 空/未完成输入：权威值保持上次已提交数 / empty or partial: keep the last committed number
            return lastCommitted;
        }
    }

    // 整图同步会复用输入框，回调须按原作用域与当前 ID 重新定位节点。
    // A full sync reuses boxes. Resolve the live node in the original scope using its current ID.
    private static GraphNode liveParameter(GraphEditor ed, GraphNode owner, GraphNode original, int index) {
        if (ed.ownerNodeId() != (owner == null ? -1 : owner.id)) return null;
        var graph = ed.getGraph();
        var live = graph == null ? null : graph.findNode(original.id);
        if (live == null || live.type != original.type || index < 0 || index >= live.params.length) return null;
        if (live.type == NodeType.CUSTOM && !java.util.Objects.equals(live.customId, original.customId)) return null;
        return live;
    }

    // 远端改参、校正和撤销共用基线。对方的草稿仅供显示，失焦时不能替对方提交。
    // Remote edits, corrections and undo share a baseline. Peer drafts are display-only on blur.
    private static void bindParamCorrection(GraphEditor.EditState state, int index, EditBox box,
                                            float[] lastSent, float[] preEdit, String[] draft) {
        state.fieldCorrections.put(index, correction -> {
            if (correction.type() != OpType.SET_PARAM) return;
            lastSent[0] = correction.paramValue();
            if (preEdit != null) preEdit[0] = lastSent[0];
            String text = GraphEditor.ff3Faithful(lastSent[0]);
            if (draft != null) draft[0] = text;
            box.setValue(correction.stringValue() != null ? correction.stringValue() : text);
        });
    }

    static GraphEditor.EditState create(GraphEditor ed, GraphNode node) {
        // 保存旧状态引用（供 busBox 保留输入值） (Save old state ref for busBox value preservation)
        final var oldStRef = ed.nodeEditStatesById.get(node.id);
        // ── 焦点保留（1/2）：重建 EditState 会把所有输入框换成新实例，新实例默认未聚焦。
        // 打字时本地 op 的服务器回声会走重建路径，焦点就被悄悄夺走。这里先记下聚焦字段的
        // 下标与光标位置，重建后按下标还原（字段顺序确定：参数 → 总线名/频段 → 该类型文本框）。
        // Focus preservation (1/2): a rebuild replaces every box and fresh boxes start
        // unfocused, so the echo of the user own op steals focus mid-typing. Record the
        // focused field index + caret and restore them on the rebuilt field of the same index.
        int prevFocusIdx = -1;
        int prevFocusCursor = -1;
        int prevFocusAnchor = -1;
        if (oldStRef != null) {
            for (int fi = 0; fi < oldStRef.fields.size(); fi++) {
                if (oldStRef.fields.get(fi).isFocused()) {
                    prevFocusIdx = fi;
                    prevFocusCursor = oldStRef.fields.get(fi).getCursorPosition();
                    // 选区锚点与光标**成对**记录（2/2 成对还原）/ the selection anchor is recorded **as a pair** with the caret (restored as a pair in 2/2)
                    if (oldStRef.fields.get(fi) instanceof io.github.y15173334444.create_schematic_compute.client.MultiLineEditBox oldMle)
                        prevFocusAnchor = oldMle.getSelectionAnchor();
                    break;
                }
            }
        }
        // 先移除本节点的旧 EditState（避免旧 EditBox 仍在旧 state 中被保留） (Remove old EditState first to avoid stale EditBox references)
        ed.nodeEditStatesById.remove(node.id);
        // 清除不再被任何 EditState 引用的旧 EditBox 的 enterActions (Clean up enterActions for old EditBoxes no longer referenced)
        ed.enterActions.keySet().removeIf(eb -> {
            for (var st : ed.nodeEditStatesById.values())
                if (st.fields.contains(eb)) return false;
            return true;
        });
        var s = new GraphEditor.EditState();
        var owner = ed.getEncapsulationParent();
        s.graph = ed.getGraph(); // 用于检查参数引脚连线状态 (Used to check param pin connection state)
        // CUSTOM（公开 API 波 1 批 C）：paramKeys = schema 控件 key（非内置 paramNames——
        // 哨兵恒空），控件集 = NUMBER/TEXT 走 EditBox，BOOL 走按钮行（EditPanel/点击段），
        // ITEM 编辑面随批 D（存储面已批 C 落地）。
        // CUSTOM (wave 1 batch C): paramKeys = the schema's control keys (not the built-in
        // paramNames — the sentinel's is always empty); the control set = NUMBER/TEXT as
        // EditBoxes, BOOL as button rows (EditPanel + the click segment), ITEM's editor
        // face with batch D (its storage face landed in batch C).
        if (node.type == io.github.y15173334444.create_schematic_compute.graph.NodeType.CUSTOM) {
            var mc = Minecraft.getInstance(); // 通用段在其后声明，本分支提前 return 需自带
            var spec = io.github.y15173334444.create_schematic_compute.graph.CustomNodeRegistry.get(node.customId);
            s.paramKeys = spec != null
                ? spec.params().stream().map(io.github.y15173334444.create_schematic_compute.api.CustomNodeType.CustomParam::key).toArray(String[]::new)
                : new String[0];
            if (spec != null) {
                var params = spec.params();
                for (int i = 0; i < params.size(); i++) {
                    var cp = params.get(i);
                    int idx = i;
                    if (cp.kind() == io.github.y15173334444.create_schematic_compute.api.CustomNodeType.CustomParam.ParamKind.NUMBER) {
                        // fieldRow=false：参数由 widget/pad 完整呈现，不再建原始输入框行
                        // （否则滑块旁边又多一条 EditBox）。
                        // fieldRow=false: a widget/pad fully presents the param — no raw
                        // EditBox row (otherwise a slider would sit beside a duplicate field).
                        if (!cp.fieldRow()) continue;
                        var b = new EditBox(mc.font, 0, 0, 60, 16, Component.literal(""));
                        b.setMaxLength(12);
                        b.setValue(GraphEditor.ff3Faithful(idx < node.params.length ? node.params[idx] : 0f));
                        final float[] lastSent = {idx < node.params.length ? node.params[idx] : 0f};
                        bindParamCorrection(s, idx, b, lastSent, null, null);
                        b.setResponder(text -> {
                            if (ed.suppressEditBoxResponder) return;
                            float newV = resolveParamDraftValue(text, lastSent[0]);
                            var live = liveParameter(ed, owner, node, idx);
                            if (live == null) return;
                            live.params[idx] = newV;
                            if (Float.compare(newV, lastSent[0]) != 0) {
                                var op = io.github.y15173334444.create_schematic_compute.graph.GraphOp.setParam(
                                    ed.host.getBlockPos(), ed.ownerNodeId(), node.id, idx, newV, text, ed.host.getPlayerUUID());
                                ed.sendOp(op);
                                lastSent[0] = newV;
                            }
                        });
                        s.fields.add(b);
                        s.fieldLabels.add(cp.key()); // 平行标签（字段序），防 BOOL/ITEM 混排错位
                        // CUSTOM 参数是控件不产引脚（batch A 语义）——不入 fieldParamIndices。
                        // CUSTOM params are controls without pins (the batch-A semantic) —
                        // they never enter fieldParamIndices.
                    } else if (cp.kind() == io.github.y15173334444.create_schematic_compute.api.CustomNodeType.CustomParam.ParamKind.TEXT) {
                        var b = new EditBox(mc.font, 0, 0, 60, 16, Component.literal(""));
                        b.setMaxLength(64);
                        String cur = node.customTextParams != null ? node.customTextParams.getOrDefault(cp.key(), "") : "";
                        b.setValue(cur);
                        final String[] lastSent = {cur};
                        s.fieldCorrections.put(idx, correction -> {
                            if (correction.type() != OpType.SET_CUSTOM_TEXT) return;
                            lastSent[0] = correction.stringValue() != null ? correction.stringValue() : "";
                            b.setValue(lastSent[0]);
                        });
                        b.setResponder(text -> {
                            if (ed.suppressEditBoxResponder) return;
                            if (text.equals(lastSent[0])) return;
                            if (node.customTextParams == null) node.customTextParams = new java.util.HashMap<>();
                            node.customTextParams.put(cp.key(), text);
                            var op = GraphOp.setCustomText(ed.host.getBlockPos(), ed.ownerNodeId(), node.id,
                                idx, text, ed.host.getPlayerUUID());
                            ed.sendOp(op);
                            ed.history.recordOp(op, 0, 0, 0, lastSent[0]); // oldStr = 撤销恢复用 / oldStr for undo restore
                            lastSent[0] = text;
                        });
                        s.fields.add(b);
                        s.fieldLabels.add(cp.key());
                    }
                    // BOOL → 按钮行（EditPanel 绘制 + GraphEditor 点击段）；ITEM → 批 D。
                    // BOOL → a button row (EditPanel draws, the GraphEditor segment clicks);
                    // ITEM → batch D.
                }
            }
            return s;
        }
        var mc = Minecraft.getInstance();
        addParameterFields(s, node, mc);
        for (int i = 0; i < s.fieldParamIndices.size(); i++) {
            int idx = s.fieldParamIndices.get(i);
            var b = s.fields.get(i);
            final float[] preEditParam = {node.params[idx]}; // captured before edit session / 编辑会话开始前捕获
            final float[] lastSentParam = {node.params[idx]};
            final String[] lastSentDraft = {GraphEditor.ff3Faithful(node.params[idx])};
            bindParamCorrection(s, idx, b, lastSentParam, preEditParam, lastSentDraft);
            b.setResponder(text -> {
                if (ed.suppressEditBoxResponder) return; // remote SET_PARAM setValue → don't echo back
                // 空 / 未完成输入：权威值保持上次已提交数，只同步草稿文本——对端必须看到
                // 与本地完全相同的字符串（含清空），而不是默认值或 ff3 回退（issue：输入框同步）。
                // Empty / partial input: keep the last committed number and sync the draft
                // string only — peers must see the exact same text (including clear).
                // 空/未完成输入：resolveParamDraftValue 回落 lastSentParam，权威值不变
                // Empty / partial: resolveParamDraftValue falls back to lastSentParam.
                float newV = resolveParamDraftValue(text, lastSentParam[0]);
                var live = liveParameter(ed, owner, node, idx);
                if (live == null) return;
                live.params[idx] = newV;
                // 变化判定用精确比较，且**只要发了 op 就更新账本**：旧的 0.0001 阈值会让
                // 小数值变化（ki/kd=0.0001 这类）不更新 lastSentParam，失焦归位随即用旧值
                // 把服务端覆盖回去——逐字输入 0.0001 被回滚成 0 的根因（问题：输入框丢）。
                // Exact compare for change detection, and the ledger updates whenever an op
                // goes out: the old 0.0001 epsilon left lastSentParam stale on small changes
                // (ki/kd = 0.0001 and the like), and the blur normalization then overwrote the
                // server with the old value — the root cause of typing 0.0001 and getting 0 back.
                boolean valueChanged = Float.compare(newV, lastSentParam[0]) != 0;
                boolean draftChanged = !text.equals(lastSentDraft[0]);
                if (valueChanged || draftChanged) {
                    var op = io.github.y15173334444.create_schematic_compute.graph.GraphOp.setParam(
                        ed.host.getBlockPos(), ed.ownerNodeId(), node.id, idx, newV, text, ed.host.getPlayerUUID());
                    ed.sendOp(op); // sync to server, undo recorded on commit / 同步到服务器，撤销在提交时记录
                    lastSentParam[0] = newV;
                    lastSentDraft[0] = text;
                }
            });
            ed.enterActions.put(b, () -> {
                if (liveParameter(ed, owner, node, idx) == null) return;
                if (Float.compare(lastSentParam[0], preEditParam[0]) != 0) {
                    var op = io.github.y15173334444.create_schematic_compute.graph.GraphOp.setParam(
                        ed.host.getBlockPos(), ed.ownerNodeId(), node.id, idx, lastSentParam[0], lastSentDraft[0], ed.host.getPlayerUUID());
                    ed.recordOp(op, 0, 0, preEditParam[0], null);
                    preEditParam[0] = lastSentParam[0];
                }
                // 失焦归位：显示改回规范格式（ff3，失真时保真展开——值编辑器不得显示与
                // 权威值不符的文本），**不改权威值**；同步规范文本给对端，使双方在提交后
                // 看到同一字符串。空/半截草稿在这里被归位成上次已提交数。
                // Blur normalization: reformat the display to canonical ff3 (falling back to
                // the faithful expansion when ff3 would lie — a value editor must never show
                // text that disagrees with the authoritative value) without touching the value;
                // sync that text so peers match after commit. Empty / partial drafts snap back
                // to the last committed number here.
                String canonical = GraphEditor.ff3Faithful(lastSentParam[0]);
                if (!canonical.equals(lastSentDraft[0])) {
                    ed.sendOp(io.github.y15173334444.create_schematic_compute.graph.GraphOp.setParam(
                        ed.host.getBlockPos(), ed.ownerNodeId(), node.id, idx, lastSentParam[0], canonical, ed.host.getPlayerUUID()));
                    lastSentDraft[0] = canonical;
                }
                ed.suppressEditBoxResponder = true;
                b.setValue(canonical);
                ed.suppressEditBoxResponder = false;
            });
        }
        if ((node.type == NodeType.REDSTONE_IN || node.type == NodeType.REDSTONE_OUT) && node.itemParams.length < 2)
            node.itemParams = new net.minecraft.world.item.ItemStack[]{net.minecraft.world.item.ItemStack.EMPTY, net.minecraft.world.item.ItemStack.EMPTY};
        if (node.type == NodeType.PRIVATE_IN || node.type == NodeType.PRIVATE_OUT) {
            var sb = new EditBox(mc.font, 0, 0, 120, 16, Component.literal(""));
            sb.setMaxLength(32); sb.setValue(node.signalName);
            final String[] preEditSig = {node.signalName}; // initial value for undo
            final String[] lastSig = {node.signalName};
            sb.setResponder(text -> {
                if (!text.equals(lastSig[0])) {
                    node.signalName = text;
                    // PRIVATE 信号没有频段定义（BAND_REGISTRY 是 BUS 频道的表），这里过去还会
                    // 逐键按客户端本地 BAND_REGISTRY 重写 signalBands —— 正是 #11/#15 铲掉的
                    // 「各端各自查表推导」模式的最后一处残留。PRIVATE 节点不暴露频段引脚，
                    // 服务端副本从来不做这种推导；客户端不得本端重算权威值，删。
                    // PRIVATE signals carry no band definition (BAND_REGISTRY belongs to BUS
                    // channels); this used to also rewrite signalBands from the client's local
                    // registry on every keystroke — the last leftover of the per-side derivation
                    // pattern #11/#15 removed. PRIVATE nodes expose no band pins and the server's
                    // copy never derived them; the client must not re-derive authoritative values.
                    var op = new io.github.y15173334444.create_schematic_compute.graph.GraphOp(
                        io.github.y15173334444.create_schematic_compute.graph.OpType.SET_DISPLAY_TEXT,
                        ed.host.getBlockPos(), ed.ownerNodeId(), node.id, 0, null, 0f, 0f,
                        0, 0, 0, 0, 0, 0f, text, 0, 0, 0, 0, null, 0, 0, 0,
                        net.minecraft.world.item.ItemStack.EMPTY, 0L, ed.host.getPlayerUUID());
                    ed.sendOp(op); // sync, undo recorded on commit / 同步，撤销在提交时记录
                    lastSig[0] = text;
                }
            });
            ed.enterActions.put(sb, () -> {
                if (!lastSig[0].equals(preEditSig[0])) {
                    var op = new io.github.y15173334444.create_schematic_compute.graph.GraphOp(
                        io.github.y15173334444.create_schematic_compute.graph.OpType.SET_DISPLAY_TEXT,
                        ed.host.getBlockPos(), ed.ownerNodeId(), node.id, 0, null, 0f, 0f,
                        0, 0, 0, 0, 0, 0f, lastSig[0], 0, 0, 0, 0, null, 0, 0, 0,
                        net.minecraft.world.item.ItemStack.EMPTY, 0L, ed.host.getPlayerUUID());
                    ed.recordOp(op, 0, 0, 0, preEditSig[0]);
                    preEditSig[0] = lastSig[0];
                }
            });
            s.fields.add(sb);
        }
        if (node.type == NodeType.BUS_IN || node.type == NodeType.BUS_OUT) {
            int bandCnt = node.bandCount();
            if (bandCnt > 0) {
                for (int i = 0; i < bandCnt; i++) {
                    // 检查频段引脚是否有连线，有则阻止折叠 (Check if band pin has a connection, block collapse if so)
                    if (node.type == NodeType.BUS_OUT && ed.getGraph().hasInputConnection(node.id, i))
                        s.blockCollapse = true;
                    else if (node.type == NodeType.BUS_IN) {
                        final int bi = i;
                        if (ed.getGraph().connections.stream().anyMatch(c -> c.fromId == node.id && c.fromPin == bi))
                            s.blockCollapse = true;
                    }
                }
            }
            // BUS_IN 展开时**不再**本地解析频段（issue #11）：频段列表是服务端权威数据，
            // 随图一起下发（打开编辑器会向服务端拉取权威图），展开时无需再从本地频段注册表
            // 或同图 BUS_OUT 推算 —— 那正是各端得出不同结果的来源。
            // No local band resolution when a BUS_IN expands (issue #11): the band list is
            // authoritative server data delivered with the graph (opening the editor pulls the
            // authoritative graph). Resolving it locally from the band registry or a same-graph
            // BUS_OUT was exactly what let different sides disagree.
            var busBox = new EditBox(mc.font, 0, 0, 120, 16, Component.literal(""));
            busBox.setMaxLength(32);
            // 装入文本（初值 / 保留草稿）不得标 dirty —— 只有用户敲键才允许提交（issue #10）
            // Programmatic loads (initial value / preserved draft) must not mark dirty —
            // only real keystrokes may commit (issue #10).
            ed.suppressEditBoxResponder = true;
            busBox.setValue(node.signalName);
            ed.suppressEditBoxResponder = false;
            busBox.setResponder(text -> {
                s.busNameUserDirty = GraphBusEditor.dirtyAfterResponder(
                    ed.suppressEditBoxResponder, s.busNameUserDirty);
            });
            // busBox 不通过 enterActions 提交；保留旧聚焦 busBox 的输入值 (busBox not committed via enterActions; preserve old focused busBox input)
            var oldSt = oldStRef;
            s.busNode = node;
            if (oldSt != null && oldSt.busBox != null && oldSt.busBox.isFocused()) {
                // 保留草稿本身没问题（不打断打字），但绝不能继承 dirty —— 否则防抖会把
                // 改名前的旧文本写回服务端（#10 已确证路径）。
                // Keeping the draft is fine (don't interrupt typing), but dirty must NOT
                // be inherited — otherwise the debounce writes the pre-rename text back
                // (the confirmed #10 path).
                ed.suppressEditBoxResponder = true;
                busBox.setValue(oldSt.busBox.getValue()); // 保留用户正在输入的内容 (Preserve user's in-progress input)
                ed.suppressEditBoxResponder = false;
                busBox.setFocused(true);
            }
            s.busNameUserDirty = GraphBusEditor.dirtyAfterProgrammaticLoad();
            // 草稿基线 = 本次装载的权威名（known-open-issues 条目「全量同步后 stale EditState
            // 绑定」回弹闭环的提交门，见 GraphBusEditor.draftBaseMoved）。
            // The draft baseline = the authoritative name at this load (the commit gate of
            // the bounce loop, see GraphBusEditor.draftBaseMoved).
            s.busNameDraftBase = node.signalName;
            s.busBox = busBox;
            s.fields.add(busBox);
            s.fieldParamIndices.add(-1);
            if (node.signalBands == null) node.signalBands = new java.util.ArrayList<>();
            // 同步旧频段 EditBox 的值到 signalBands（仅同步未聚焦的，防止干扰正在编辑的框） (Sync old band EditBox values to signalBands; only unfocused ones to avoid disrupting active edits)
            if (oldSt != null && oldSt.fields.size() > 1 && node.type == NodeType.BUS_OUT) {
                for (int bi = 1; bi < oldSt.fields.size(); bi++) {
                    int sigIdx = bi - 1;
                    var oldBox = oldSt.fields.get(bi);
                    if (sigIdx < node.signalBands.size() && !oldBox.isFocused()) {
                        String val = oldBox.getValue();
                        if (!val.isEmpty()) node.signalBands.set(sigIdx, val);
                        node.bandsDirty = true;
                    }
                }
            }
            for (int bi = 0; bi < node.signalBands.size(); bi++) {
                final int idx = bi;
                var bandBox = new EditBox(mc.font, 0, 0, 80, 16, Component.literal(""));
                bandBox.setMaxLength(16); bandBox.setValue(node.signalBands.get(bi));
                if (node.type == NodeType.BUS_IN) bandBox.setEditable(false);
                // BUS_OUT 频段可编辑但不在 enterActions 中（由 recompile 批量同步） (BUS_OUT bands editable but not in enterActions; synced in batch by recompile)
                s.fields.add(bandBox);
                s.fieldParamIndices.add(bi);
            }
        }
        if (node.type == NodeType.TEXT) {
            var tb = new EditBox(mc.font, 0, 0, 120, 16, Component.literal(""));
            tb.setMaxLength(256); tb.setValue(node.displayText);
            final String[] preEditText = {node.displayText}; // initial value for undo
            final String[] lastText = {node.displayText};
            tb.setResponder(text -> {
                if (!text.equals(lastText[0])) {
                    node.displayText = text;
                    var op = new io.github.y15173334444.create_schematic_compute.graph.GraphOp(
                        io.github.y15173334444.create_schematic_compute.graph.OpType.SET_DISPLAY_TEXT,
                        ed.host.getBlockPos(), ed.ownerNodeId(), node.id, 0, null, 0f, 0f,
                        0, 0, 0, 0, 0, 0f, text, 0, 0, 0, 0, null, 0, 0, 0,
                        net.minecraft.world.item.ItemStack.EMPTY, 0L, ed.host.getPlayerUUID());
                    ed.sendOp(op); // sync, undo recorded on commit / 同步，撤销在提交时记录
                    lastText[0] = text;
                }
            });
            ed.enterActions.put(tb, () -> {
                if (!lastText[0].equals(preEditText[0])) {
                    var op = new io.github.y15173334444.create_schematic_compute.graph.GraphOp(
                        io.github.y15173334444.create_schematic_compute.graph.OpType.SET_DISPLAY_TEXT,
                        ed.host.getBlockPos(), ed.ownerNodeId(), node.id, 0, null, 0f, 0f,
                        0, 0, 0, 0, 0, 0f, lastText[0], 0, 0, 0, 0, null, 0, 0, 0,
                        net.minecraft.world.item.ItemStack.EMPTY, 0L, ed.host.getPlayerUUID());
                    ed.recordOp(op, 0, 0, 0, preEditText[0]);
                    preEditText[0] = lastText[0];
                }
            });
            s.fields.add(tb);
            // Color swatch button replaces old hex EditBox
            s.colorButton = new ColorPickerButton(
                () -> node.textColor != 0 ? node.textColor : 0xFFCCCCCC,
                c -> { int oldC = node.textColor; node.textColor = c; ed.markDirty();
                    var tcOp = new io.github.y15173334444.create_schematic_compute.graph.GraphOp(
                        io.github.y15173334444.create_schematic_compute.graph.OpType.SET_TEXT_COLOR,
                        ed.host.getBlockPos(), ed.ownerNodeId(), node.id, 0, null, 0f, 0f,
                        0, 0, 0, 0, 0, 0f, null, 0, 0, c, 0, null, 0, 0, 0,
                        net.minecraft.world.item.ItemStack.EMPTY, 0L, ed.host.getPlayerUUID());
                    ed.sendOp(tcOp); ed.recordOp(tcOp, 0, 0, oldC, null); },
                ed.colorPicker
            );
            s.paramKeys = new String[]{"text", "color"};
        }
        if (node.type == NodeType.DATA) {
            // Color swatch button replaces old hex EditBox
            s.colorButton = new ColorPickerButton(
                () -> node.textColor != 0 ? node.textColor : 0xFF88FF88,
                c -> { int oldC = node.textColor; node.textColor = c; ed.markDirty();
                    var tcOp = new io.github.y15173334444.create_schematic_compute.graph.GraphOp(
                        io.github.y15173334444.create_schematic_compute.graph.OpType.SET_TEXT_COLOR,
                        ed.host.getBlockPos(), ed.ownerNodeId(), node.id, 0, null, 0f, 0f,
                        0, 0, 0, 0, 0, 0f, null, 0, 0, c, 0, null, 0, 0, 0,
                        net.minecraft.world.item.ItemStack.EMPTY, 0L, ed.host.getPlayerUUID());
                    ed.sendOp(tcOp); ed.recordOp(tcOp, 0, 0, oldC, null); },
                ed.colorPicker
            );
            s.paramKeys = new String[]{"color"};
        }
        if (node.type == NodeType.IMAGE || node.type == NodeType.IMAGE_SEQUENCE) {
            float[] defaults = {0.01f, 0.01f, 1f};
            for (int pi = 0; pi < 3; pi++) {
                int idx = pi;
                var b = new EditBox(mc.font, 0, 0, 50, 16, Component.literal(""));
                b.setMaxLength(8);
                float initial = node.params.length > idx ? node.params[idx] : defaults[idx];
                b.setValue(GraphEditor.ff3Faithful(initial));
                // 与通用参数框同口径（问题：编辑区输入上传失败）：此前只在 enterAction 里写
                // 本地 node.params，从不发 op —— 编辑 → 重开图编辑器 → 全量同步把值冲回原参数。
                // 现走 SET_PARAM 草稿 + 失焦归位：逐键同步（responder）+ 提交记录撤销（enterAction）。
                // Same pattern as the generic param boxes (issue: edit-panel input upload fails):
                // this used to write local node.params in the enterAction only, never emitting an
                // op — so edit → reopen the graph editor → the full sync reverted the values.
                // Now rides SET_PARAM draft + blur normalization: per-keystroke sync (responder)
                // + undo recording on commit (enterAction).
                final float[] preEditParam = {initial};
                final float[] lastSentParam = {initial};
                final String[] lastSentDraft = {GraphEditor.ff3Faithful(initial)};
                bindParamCorrection(s, idx, b, lastSentParam, preEditParam, lastSentDraft);
                b.setResponder(text -> {
                    if (ed.suppressEditBoxResponder) return;
                    var live = liveParameter(ed, owner, node, idx);
                    if (live == null) return;
                    float newV = resolveParamDraftValue(text, lastSentParam[0]);
                    live.params[idx] = newV;
                    // 精确比较 + 发出即记账（同通用参数框：0.0001 阈值会吞掉小数值变化）
                    // Exact compare + ledger updates on send (same as the generic boxes)
                    boolean valueChanged = Float.compare(newV, lastSentParam[0]) != 0;
                    boolean draftChanged = !text.equals(lastSentDraft[0]);
                    if (valueChanged || draftChanged) {
                        var op = io.github.y15173334444.create_schematic_compute.graph.GraphOp.setParam(
                            ed.host.getBlockPos(), ed.ownerNodeId(), node.id, idx, newV, text, ed.host.getPlayerUUID());
                        ed.sendOp(op); // sync to server, undo recorded on commit
                        lastSentParam[0] = newV;
                        lastSentDraft[0] = text;
                    }
                });
                ed.enterActions.put(b, () -> {
                    if (liveParameter(ed, owner, node, idx) == null) return;
                    if (Float.compare(lastSentParam[0], preEditParam[0]) != 0) {
                        var op = io.github.y15173334444.create_schematic_compute.graph.GraphOp.setParam(
                            ed.host.getBlockPos(), ed.ownerNodeId(), node.id, idx, lastSentParam[0], lastSentDraft[0], ed.host.getPlayerUUID());
                        ed.recordOp(op, 0, 0, preEditParam[0], null);
                        preEditParam[0] = lastSentParam[0];
                    }
                    // 失焦归位：显示改回规范格式（不改权威值），同步规范文本给对端。
                    // Blur normalization: canonical display without touching the value.
                    String canonical = GraphEditor.ff3Faithful(lastSentParam[0]);
                    if (!canonical.equals(lastSentDraft[0])) {
                        ed.sendOp(io.github.y15173334444.create_schematic_compute.graph.GraphOp.setParam(
                            ed.host.getBlockPos(), ed.ownerNodeId(), node.id, idx, lastSentParam[0], canonical, ed.host.getPlayerUUID()));
                        lastSentDraft[0] = canonical;
                    }
                    ed.suppressEditBoxResponder = true;
                    b.setValue(canonical);
                    ed.suppressEditBoxResponder = false;
                });
                s.fields.add(b);
            }
            // 画布尺寸 W/H 已移入像素编辑器（双击 IMAGE/IMAGE_SEQUENCE 打开，顶部 Canvas W/H 输入框），
            // 此处不再显示尺寸字段。s.paramKeys 与字段数保持一致（3 个：moveX/moveY/rotScl）。
            // Canvas W/H moved into the pixel editor (double-click an IMAGE/IMAGE_SEQUENCE node;
            // Canvas W/H fields sit at the top of that overlay). No size fields here anymore —
            // paramKeys stays aligned with the 3 remaining fields (moveX/moveY/rotScl).
            s.paramKeys = new String[]{"moveX", "moveY", "rotScl"};
        }
        if (node.type == NodeType.COMMENT) {
            var mle = createCommentField(mc, node);
            mle.setResponder(t -> { node.displayText = t;
                ed.sendOp(new io.github.y15173334444.create_schematic_compute.graph.GraphOp(
                    io.github.y15173334444.create_schematic_compute.graph.OpType.SET_COMMENT_TEXT,
                    ed.host.getBlockPos(), ed.ownerNodeId(), node.id, 0, null, 0f, 0f,
                    0, 0, 0, 0, 0, 0f, t, 0, 0, 0, 0, null, 0, 0, 0,
                    net.minecraft.world.item.ItemStack.EMPTY, 0L, ed.host.getPlayerUUID())); });
            // 自动聚焦只用于「新建面板」；重建（oldStRef != null）不得抢焦点：
            // 否则输入中的注释框会被 op 回声重建并夺走焦点，与 syncEditStateToSelection 的
            // 「非选中节点不得持焦点」规则相争。
            // Auto-focus only on a fresh panel; a rebuild must not steal focus (see 焦点保留).
            if (oldStRef == null) mle.setFocused(true); // auto-focus so user can type immediately
            s.fields.add(mle);
        }
        if (node.type == NodeType.FORMULA) {
            var mle = createFormulaField(mc, node);
            node.cachedScript = null;

            // ── Autocomplete / 自动补全 ──
            mle.setCompletionProvider(
                io.github.y15173334444.create_schematic_compute.client.FormulaCompletion::candidates, node);

            // Initial parse and validation from the actual formula text
            if (!node.formula.isEmpty()) {
                var initScript = io.github.y15173334444.create_schematic_compute.graph.FormulaParser.parseScript(node.formula);
                node.dynamicInputCount = initScript.inputVars.size();
                node.dynamicOutputCount = Math.max(1, initScript.outputLabels.size());
                node.outputLabels = initScript.outputLabels;
                // §13 去重：校验复用刚拿到的解析产物，同文本不再第二次完整解析。
                // §13 dedup: validation reuses the just-produced parse artifact — no second
                // full parse of the same text.
                node.formulaIssues = io.github.y15173334444.create_schematic_compute.graph.FormulaParser.validate(node.formula, initScript);
                mle.setHasError(hasErrors(node.formulaIssues));
            }

            final int formulaNodeId = node.id; // capture id, re-fetch node each call
            mle.setResponder(t -> {
                // 远端 SET_FORMULA 定点刷新的 setValue 会经过这里——抑制即跳过（与参数框
                // 187 行同款守卫），否则回声重发 op 成环。程序装入路径（面板重建）的
                // setValue 在本Responder 挂上**之前**执行，天然不经过此守卫。
                // The remote SET_FORMULA targeted refresh's setValue passes through here —
                // the suppression flag skips it (the same guard as the param box at line 187),
                // otherwise the echo re-sends the op in a loop. Programmatic loads (panel
                // rebuild) setValue BEFORE this responder is attached and never hit the guard.
                if (ed.suppressEditBoxResponder) return;
                // 全角/中文符号兜底转换(insertText 已实时转换,此处覆盖 setValue/撤销等路径)
                // Full-width fallback conversion (insertText already converts live; this covers setValue/undo paths)
                String sanitized = io.github.y15173334444.create_schematic_compute.graph.FormulaParser.sanitizeFullwidth(t);
                // Re-fetch from the graph this node actually lives in (sub-graph aware).
                // host.getGraph() is always the top-level graph — using it dropped formula
                // edits inside encapsulation sub-graphs (or wrote them onto a colliding
                // main-graph id) and skipped the SET_FORMULA op entirely (issue: subgraph sync).
                // 从节点所在的图重新取引用（子图感知）。host.getGraph() 永远是主图 ——
                // 封装子图里的公式编辑会被静默丢掉（或写到撞号的主图节点上），且不发 SET_FORMULA。
                var liveGraph = ed.getGraph();
                var cur = liveGraph.findNode(formulaNodeId);
                if (cur == null || cur.type != NodeType.FORMULA) return;
                cur.formula = sanitized;
                var res = io.github.y15173334444.create_schematic_compute.graph.FormulaParser.parseScript(sanitized);
                cur.cachedScript = res; // cache for ensureScriptParsed() — avoids double-parse
                // 预置 cachedScript 绕过 ensureScriptParsed 陈旧检测——显式作废收敛态,
                // 否则 done-skip 拿旧公式的解挡住新公式(与 OpExecutor SET_FORMULA 同款)。
                // Pre-populating cachedScript bypasses ensureScriptParsed's staleness
                // detection — explicitly invalidate the convergence state, else done-skip
                // hides the new formula behind the old one's answer (same as OpExecutor
                // SET_FORMULA).
                cur.invalidateConvergence();
                int newIn = res.inputVars.size();
                int newOut = Math.max(1, res.outputLabels.size());
                cur.dynamicInputCount = newIn;
                cur.dynamicOutputCount = newOut;
                cur.outputLabels = res.outputLabels;

                // Clean up connections to now-removed pins using stable pinId (v1.2.4).
                // Uses pinIndex resolution, not list.contains, to correctly handle
                // default output labels ("out0" vs "") and cachedScript-based resolution.
                // 使用 pinIndex 解析判断（而非 list.contains），正确处理默认输出标签
                // （"out0" vs ""）以及基于 cachedScript 的解析。
                liveGraph.removeConnectionsIf(c -> {
                    if (c.toId == cur.id) {
                        if (c.toPinId != null) return cur.inputPinIndex(c.toPinId) < 0;
                        else return c.toPin >= cur.inputs(); // legacy fallback
                    }
                    if (c.fromId == cur.id) {
                        if (c.fromPinId != null) return cur.outputPinIndex(c.fromPinId) < 0;
                        else return c.fromPin >= cur.outputs(); // legacy fallback
                    }
                    return false;
                });

                // ── Real-time validation (client-side only) ──
                // §13 去重：校验复用第 478 行刚产出的解析产物——每次击键由两次完整解析降为一次。
                // §13 dedup: validation reuses the artifact parsed at line 478 — each keystroke
                // drops from two full parses to one.
                cur.formulaIssues = io.github.y15173334444.create_schematic_compute.graph.FormulaParser.validate(sanitized, res);
                mle.setHasError(hasErrors(cur.formulaIssues));

                ed.sendOp(io.github.y15173334444.create_schematic_compute.graph.GraphOp.setFormula(
                    ed.host.getBlockPos(), ed.ownerNodeId(), formulaNodeId, sanitized, ed.host.getPlayerUUID()));
            });
            s.fields.add(mle);
        }
        if (node.type == NodeType.DEBUG_SIGNAL_GEN) {
            createDebugSignalGenEditState(ed, node, s, mc);
        }
        if (node.type == NodeType.ENCAP_INPUT || node.type == NodeType.ENCAP_OUTPUT) {
            var nb = new EditBox(mc.font, 0, 0, 100, 16, Component.literal(""));
            nb.setMaxLength(32); nb.setValue(node.displayText);
            final String[] preEditName = {node.displayText}; // initial value for undo
            final String[] lastName = {node.displayText};
            nb.setResponder(text -> {
                if (!text.equals(lastName[0])) {
                    node.displayText = text;
                    var op = new io.github.y15173334444.create_schematic_compute.graph.GraphOp(
                        io.github.y15173334444.create_schematic_compute.graph.OpType.SET_DISPLAY_TEXT,
                        ed.host.getBlockPos(), ed.ownerNodeId(), node.id, 0, null, 0f, 0f,
                        0, 0, 0, 0, 0, 0f, text, 0, 0, 0, 0, null, 0, 0, 0,
                        net.minecraft.world.item.ItemStack.EMPTY, 0L, ed.host.getPlayerUUID());
                    ed.sendOp(op); // sync, undo recorded on commit / 同步，撤销在提交时记录
                    lastName[0] = text;
                }
            });
            ed.enterActions.put(nb, () -> {
                if (!lastName[0].equals(preEditName[0])) {
                    var op = new io.github.y15173334444.create_schematic_compute.graph.GraphOp(
                        io.github.y15173334444.create_schematic_compute.graph.OpType.SET_DISPLAY_TEXT,
                        ed.host.getBlockPos(), ed.ownerNodeId(), node.id, 0, null, 0f, 0f,
                        0, 0, 0, 0, 0, 0f, lastName[0], 0, 0, 0, 0, null, 0, 0, 0,
                        net.minecraft.world.item.ItemStack.EMPTY, 0L, ed.host.getPlayerUUID());
                    ed.recordOp(op, 0, 0, 0, preEditName[0]);
                    preEditName[0] = lastName[0];
                }
            });
            s.fields.add(nb);
            s.paramKeys = new String[]{"name"};
        }
        // ── 焦点保留（2/2）：按下标还原聚焦与光标。光标只对多行编辑器还原，且仅当文本仍够长
        // —— 单行 EditBox 的光标是内部状态，图刷新后文本可能整体变值，越界光标会让插入抛异常。
        // Restore focus (2/2). Caret is restored only on multi-line editors and only when the
        // text is still long enough (an out-of-range caret makes TextFieldHelper.insert throw).
        if (prevFocusIdx >= 0 && prevFocusIdx < s.fields.size()) {
            var fb = s.fields.get(prevFocusIdx);
            fb.setFocused(true);
            if (fb instanceof io.github.y15173334444.create_schematic_compute.client.MultiLineEditBox
                && prevFocusCursor >= 0 && prevFocusCursor <= fb.getValue().length()) {
                fb.setCursorPosition(prevFocusCursor);
                // 光标与选区锚点必须**成对**还原：只还原光标会把锚点留在 setValue 归位的文末，
                // 渲染出「光标→文末」的幽灵选区——下一个 Backspace/Delete 把这段整段删掉，
                // 打字则让高亮闪进闪出（每次重建复现）。锚点同样 clamp（对端缩短文本防越界）。
                // Caret and selection anchor must be restored **as a pair**: restoring only the
                // caret leaves the anchor at the end where setValue parked it, rendering a
                // phantom caret→end selection — the next Backspace/Delete wipes that span, and
                // typing makes the highlight strobe (recreated on every rebuild). The anchor is
                // clamped too (peers may shorten the text).
                int anchor = prevFocusAnchor >= 0 ? Math.min(prevFocusAnchor, fb.getValue().length()) : prevFocusCursor;
                ((io.github.y15173334444.create_schematic_compute.client.MultiLineEditBox) fb).setHighlightPos(anchor);
            }
        }
        return s;
    }

    /** Helper: true if the issue list contains at least one ERROR-level item.
     *  包内可见 = applier 的 SET_FORMULA 定点刷新复用同一校验单源（可见性放宽先例 =
     *  SignalBus.key：消费面全住本包，公开面零扩大）。
     *  辅助方法：如果问题列表中至少有一个 ERROR 级别的问题则返回 true。 */
    static boolean hasErrors(java.util.List<io.github.y15173334444.create_schematic_compute.graph.FormulaParser.FormulaIssue> issues) {
        if (issues == null) return false;
        for (var iss : issues)
            if (iss.severity() == io.github.y15173334444.create_schematic_compute.graph.FormulaParser.Severity.ERROR)
                return true;
        return false;
    }

    /** 为 DEBUG_SIGNAL_GEN 创建条件编辑状态（公式/参数按 setMode/outMode 动态可见）。
     *  Create conditional edit state for DEBUG_SIGNAL_GEN (formula/params visible per setMode/outMode). */
    static void createDebugSignalGenEditState(GraphEditor ed, GraphNode node, GraphEditor.EditState s, Minecraft mc) {
        var owner = ed.getEncapsulationParent();
        int setMode = node.params.length > 0 ? (int) node.params[0] : 0;
        int outMode = node.params.length > 1 ? (int) node.params[1] : 0;
        int editW = NodeRenderer.WIDE_NW - 36;

        // 公式 EditBox（仅 SET_FORMULA 模式）
        if (setMode == io.github.y15173334444.create_schematic_compute.graph.DebugSignals.SET_FORMULA) {
            var fe = new EditBox(mc.font, 0, 0, editW, 16, Component.literal(""));
            fe.setMaxLength(256);
            fe.setValue(node.formula);
            fe.setHint(Component.literal("f(x)=... (sin/cos 为度, x∈[0,1])"));
            fe.setResponder(t -> {
                // 全角/中文符号实时转半角(与 FORMULA 编辑器同款);转换时写回输入框显示,响应器以干净文本重入
                // Convert full-width/CJK symbols live (same as the FORMULA editor); write back to the box
                // on conversion — the responder re-enters with clean text
                String sanitized = io.github.y15173334444.create_schematic_compute.graph.FormulaParser.sanitizeFullwidth(t);
                if (!sanitized.equals(t)) { fe.setValue(sanitized); return; }
                node.formula = sanitized;
                node.debugFormulaRpn = null;
                ed.sendOp(io.github.y15173334444.create_schematic_compute.graph.GraphOp.setFormula(
                    ed.host.getBlockPos(), ed.ownerNodeId(), node.id, sanitized, ed.host.getPlayerUUID()));
            });
            s.fields.add(fe);
        }

        // speed EditBox（仅 SET_MANUAL + OUT_FREQ 模式）
        if (setMode == io.github.y15173334444.create_schematic_compute.graph.DebugSignals.SET_MANUAL
            && outMode == io.github.y15173334444.create_schematic_compute.graph.DebugSignals.OUT_FREQ) {
            int idx = 2;
            var b = new EditBox(mc.font, 0, 0, 60, 16, Component.literal(""));
            b.setMaxLength(12);
            b.setValue(GraphEditor.ff3Faithful(node.params.length > idx ? node.params[idx] : (1f / 20f)));
            final float[] preEditSpd = {node.params.length > idx ? node.params[idx] : (1f / 20f)};
            final float[] lastSentSpd = {preEditSpd[0]};
            bindParamCorrection(s, idx, b, lastSentSpd, preEditSpd, null);
            b.setResponder(text -> { try {
                if (ed.suppressEditBoxResponder) return;
                float newV = Float.parseFloat(text.trim());
                // 精确比较：0.0001 阈值会把小数值变化整条链路吞掉（不发 op、不写本地值）
                // Exact compare: the 0.0001 epsilon swallowed small changes entirely (no op, no local write)
                if (Float.compare(newV, lastSentSpd[0]) != 0) {
                    var live = liveParameter(ed, owner, node, idx);
                    if (live == null) return;
                    live.params[idx] = newV;
                    ed.sendOp(io.github.y15173334444.create_schematic_compute.graph.GraphOp.setParam(
                        ed.host.getBlockPos(), ed.ownerNodeId(), node.id, idx, newV, ed.host.getPlayerUUID()));
                    lastSentSpd[0] = newV;
                }
            } catch (Exception e) { LOGGER.debug("Invalid float in EditBox: {}", b.getValue().trim()); } });
            ed.enterActions.put(b, () -> {
                if (liveParameter(ed, owner, node, idx) == null) return;
                if (Float.compare(lastSentSpd[0], preEditSpd[0]) != 0) {
                    var op = io.github.y15173334444.create_schematic_compute.graph.GraphOp.setParam(ed.host.getBlockPos(), ed.ownerNodeId(), node.id, idx, lastSentSpd[0], ed.host.getPlayerUUID());
                    ed.recordOp(op, 0, 0, preEditSpd[0], null);
                    preEditSpd[0] = lastSentSpd[0];
                }
            });
            s.fields.add(b);
        }

        // amplitude EditBox（仅 SET_MANUAL 模式）
        if (setMode == io.github.y15173334444.create_schematic_compute.graph.DebugSignals.SET_MANUAL) {
            int idx = 3;
            var b = new EditBox(mc.font, 0, 0, 60, 16, Component.literal(""));
            b.setMaxLength(12);
            b.setValue(GraphEditor.ff3Faithful(node.params.length > idx ? node.params[idx] : 1f));
            final float[] preEditAmp = {node.params.length > idx ? node.params[idx] : 1f};
            final float[] lastSentAmp = {preEditAmp[0]};
            bindParamCorrection(s, idx, b, lastSentAmp, preEditAmp, null);
            b.setResponder(text -> { try {
                if (ed.suppressEditBoxResponder) return;
                float newV = Float.parseFloat(text.trim());
                // 精确比较（同 speed）/ exact compare (same as speed)
                if (Float.compare(newV, lastSentAmp[0]) != 0) {
                    var live = liveParameter(ed, owner, node, idx);
                    if (live == null) return;
                    live.params[idx] = newV;
                    ed.sendOp(io.github.y15173334444.create_schematic_compute.graph.GraphOp.setParam(
                        ed.host.getBlockPos(), ed.ownerNodeId(), node.id, idx, newV, ed.host.getPlayerUUID()));
                    lastSentAmp[0] = newV;
                }
            } catch (Exception e) { LOGGER.debug("Invalid float in EditBox: {}", b.getValue().trim()); } });
            ed.enterActions.put(b, () -> {
                if (liveParameter(ed, owner, node, idx) == null) return;
                if (Float.compare(lastSentAmp[0], preEditAmp[0]) != 0) {
                    var op = io.github.y15173334444.create_schematic_compute.graph.GraphOp.setParam(ed.host.getBlockPos(), ed.ownerNodeId(), node.id, idx, lastSentAmp[0], ed.host.getPlayerUUID());
                    ed.recordOp(op, 0, 0, preEditAmp[0], null);
                    preEditAmp[0] = lastSentAmp[0];
                }
            });
            s.fields.add(b);
        }

        // inputX 不显示 EditBox — 用户直接拖拽 XY 图上的天蓝色扫描线设置 x 值
        // inputX has no EditBox — set x by dragging the sky-blue marker on the chart
    }

    /** 处理 DEBUG_SIGNAL_GEN 模式切换按钮点击（含二次确认状态机）。
     *  Handle DEBUG_SIGNAL_GEN mode toggle button click (with confirm-on-second-click state machine).
     *  @param hit format: "setMode:0", "setMode:1", "outMode:0", "outMode:1" */
    static void handleModeToggleClick(GraphEditor ed, GraphNode node, GraphEditor.EditState st, String hit) {
        long now = System.currentTimeMillis();
        String[] parts = hit.split(":");
        boolean isSetMode = parts[0].equals("setMode");
        int targetVal = Integer.parseInt(parts[1]);
        int paramIdx = isSetMode ? 0 : 1;
        int currentVal = node.params.length > paramIdx ? (int) node.params[paramIdx] : 0;

        // 点击当前已激活的模式 → 忽略
        if (targetVal == currentVal) {
            // clear any pending state
            if (isSetMode) { st.pendingSetMode = -1; st.pendingSetModeExpireMs = 0; }
            else { st.pendingOutMode = -1; st.pendingOutModeExpireMs = 0; }
            return;
        }

        // 检查是否匹配待确认的目标
        int pendingTarget = isSetMode ? st.pendingSetMode : st.pendingOutMode;
        long pendingExpire = isSetMode ? st.pendingSetModeExpireMs : st.pendingOutModeExpireMs;
        boolean hasPending = pendingTarget >= 0 && now < pendingExpire;

        if (hasPending && pendingTarget == targetVal) {
            // 二次点击确认 → 执行切换并清空原模式数据
            // Second click confirmed → execute switch and clear old mode data
            ed.beginUndoBatch();
            float oldMode = node.params.length > paramIdx ? node.params[paramIdx] : 0;
            float oldSpeed = node.params.length > 2 ? node.params[2] : 1f / 20f;
            float oldAmp = node.params.length > 3 ? node.params[3] : 1f;
            String oldFormula = node.formula != null ? node.formula : "";
            float[] oldCtrlX = node.curveX;
            float[] oldCtrlY = node.curveY;
            node.params[paramIdx] = targetVal;
            if (isSetMode) {
                // 切换设置模式 → 清空原模式数据 + 重置参数为默认，同步
                // Switching set mode → clear old data + reset params to default, sync
                if (targetVal == io.github.y15173334444.create_schematic_compute.graph.DebugSignals.SET_MANUAL) {
                    // 切换到手动曲线 → 清空公式，重置 speed/amp 为默认
                    node.formula = "";
                    node.debugFormulaRpn = null;
                    var opF = io.github.y15173334444.create_schematic_compute.graph.GraphOp.setFormula(
                        ed.host.getBlockPos(), ed.ownerNodeId(), node.id, "", ed.host.getPlayerUUID());
                    ed.sendOp(opF); ed.recordOp(opF, 0, 0, 0, oldFormula);
                    node.params[2] = 1f / 20f; // speed 默认
                    node.params[3] = 1f;       // amplitude 默认
                    var opSp = io.github.y15173334444.create_schematic_compute.graph.GraphOp.setParam(
                        ed.host.getBlockPos(), ed.ownerNodeId(), node.id, 2, 1f / 20f, ed.host.getPlayerUUID());
                    ed.sendOp(opSp); ed.recordOp(opSp, 0, 0, oldSpeed, null);
                    var opAmp = io.github.y15173334444.create_schematic_compute.graph.GraphOp.setParam(
                        ed.host.getBlockPos(), ed.ownerNodeId(), node.id, 3, 1f, ed.host.getPlayerUUID());
                    ed.sendOp(opAmp); ed.recordOp(opAmp, 0, 0, oldAmp, null);
                } else {
                    // 切换到 f(x) → 重置控制点为默认，speed/amp 恢复默认
                    node.curveX = new float[]{0f, 1f};
                    node.curveY = new float[]{0f, 0f};
                    String oldCtrlStr = oldCtrlX != null ? GraphEditor.encodeCtrlPoints(oldCtrlX, oldCtrlY) : "";
                    var opCp = io.github.y15173334444.create_schematic_compute.graph.GraphOp.setCtrlPoints(
                        ed.host.getBlockPos(), ed.ownerNodeId(), node.id, node.curveX, node.curveY, ed.host.getPlayerUUID());
                    ed.sendOp(opCp); ed.recordOp(opCp, 0, 0, 0, oldCtrlStr);
                    node.params[2] = 1f / 20f;
                    node.params[3] = 1f;
                    var opSp = io.github.y15173334444.create_schematic_compute.graph.GraphOp.setParam(
                        ed.host.getBlockPos(), ed.ownerNodeId(), node.id, 2, 1f / 20f, ed.host.getPlayerUUID());
                    ed.sendOp(opSp); ed.recordOp(opSp, 0, 0, oldSpeed, null);
                    var opAmp = io.github.y15173334444.create_schematic_compute.graph.GraphOp.setParam(
                        ed.host.getBlockPos(), ed.ownerNodeId(), node.id, 3, 1f, ed.host.getPlayerUUID());
                    ed.sendOp(opAmp); ed.recordOp(opAmp, 0, 0, oldAmp, null);
                }
            }
            // 发送 SET_PARAM op
            var modeOp = io.github.y15173334444.create_schematic_compute.graph.GraphOp.setParam(
                ed.host.getBlockPos(), ed.ownerNodeId(), node.id, paramIdx, (float) targetVal, ed.host.getPlayerUUID());
            ed.sendOp(modeOp); ed.recordOp(modeOp, 0, 0, oldMode, null);
            ed.endUndoBatch();
            // 清除待确认状态
            if (isSetMode) { st.pendingSetMode = -1; st.pendingSetModeExpireMs = 0; }
            else { st.pendingOutMode = -1; st.pendingOutModeExpireMs = 0; }
            // 重建编辑状态以更新可见的 EditBox
            ed.nodeEditStatesById.put(node.id, create(ed, node));
            ed.markDirty();
        } else {
            // 首次点击 → 设置待确认状态（3 秒超时）
            // First click → set pending confirmation (3 second timeout)
            if (isSetMode) { st.pendingSetMode = targetVal; st.pendingSetModeExpireMs = now + 3000; }
            else { st.pendingOutMode = targetVal; st.pendingOutModeExpireMs = now + 3000; }
        }
    }

    static MultiLineEditBox createCommentField(Minecraft mc, GraphNode node) {
        int editW = Math.max(40, Math.round(node.commentWidth) - 28);
        var mle = new MultiLineEditBox(mc.font, 0, 0, editW, 18);
        mle.setMaxLength(4096);
        mle.setValue(node.displayText);
        mle.setBackgroundColor(0x00000000); // 透出注释底色。 / Show the comment background.
        mle.setTextColor(node.commentTextColor);
        mle.setCursorColor(node.commentTextColor);
        mle.setDrawBorder(false);
        return mle;
    }

    /** 待机演示与节点指南样例。 / Idle showcase and node-guide samples. */
    static GraphEditor.EditState createIdlePreview(NodeGraph graph, GraphNode node) {
        var s = new GraphEditor.EditState();
        s.graph = graph;
        // 仅示例节点需要在此初始化动态引脚。 / Initialize dynamic pins here for sample nodes only.
        if (node.type == NodeType.FORMULA) node.ensureScriptParsed();
        addPreviewFields(s, node, Minecraft.getInstance());
        return s;
    }

    /** 共用的只读字段，无输入、提交或网络操作。 / Shared preview fields without input, commits or network ops. */
    static void addPreviewFields(GraphEditor.EditState s, GraphNode node, Minecraft mc) {
        addParameterFields(s, node, mc);
        if (node.type == NodeType.FORMULA) {
            var mle = createFormulaField(mc, node);
            if (!node.formula.isEmpty()) {
                // 缓存缺失时由校验器局部解析，不改共享节点的动态引脚或收敛态。
                // Let validation parse cache misses locally, leaving the shared pins and convergence state alone.
                mle.setHasError(hasErrors(FormulaParser.validate(node.formula, node.cachedScript)));
            }
            s.fields.add(mle);
        }
        for (var field : s.fields) field.setEditable(false);
    }

    private static void addParameterFields(GraphEditor.EditState s, GraphNode node, Minecraft mc) {
        s.paramKeys = node.type.paramNames.clone();
        for (int i = 0; i < node.params.length; i++) {
            // 仅 editableParamCount 以内的参数走 EditBox；rev 等按钮参数不在此列。
            // Only params within editableParamCount get an EditBox; button params like rev are excluded.
            if (i >= node.type.editableParamCount()
                && node.type != NodeType.ACCUMULATOR && node.type != NodeType.INTEGRATOR) continue;
            if (node.type == NodeType.BOOL || node.type == NodeType.GATE || node.type == NodeType.T_FLIPFLOP || node.type == NodeType.LATCH || node.type == NodeType.KEYBOARD || node.type == NodeType.GAMEPAD_BUTTON
                || node.type == NodeType.ENCAP_INPUT || node.type == NodeType.ENCAP_OUTPUT
                || node.type == NodeType.IMAGE || node.type == NodeType.IMAGE_SEQUENCE
                || node.type == NodeType.DEBUG_SIGNAL_GEN || node.type == NodeType.MOUSE_JOYSTICK
                // FORMULA 的 warm 参数是切换按钮，不能让通用 EditBox 抢焦点。
                // FORMULA's warm param is a toggle; a generic EditBox would steal keyboard focus.
                || node.type == NodeType.FORMULA) continue;
            // 接线驱动参数时保留引脚并阻止折叠。 / A wired parameter keeps its pin visible and blocks collapse.
            int pinIdx = node.paramPinIndex(i);
            if (node.type.editableParamCount() > 0 && s.graph != null && s.graph.hasInputConnection(node.id, pinIdx)) {
                s.blockCollapse = true;
            }
            var b = new EditBox(mc.font, 0, 0, 60, 16, Component.literal(""));
            b.setMaxLength(12);
            b.setValue(GraphEditor.ff3Faithful(node.params[i]));
            s.fields.add(b);
            s.fieldParamIndices.add(i);
        }
    }

    private static MultiLineEditBox createFormulaField(Minecraft mc, GraphNode node) {
        var mle = new MultiLineEditBox(mc.font, 0, 0, EditAreaGeometry.scriptWidth(NodeRenderer.WIDE_NW), 18);
        // 16KB 上限支持粘贴大脚本。 / The 16KB cap allows pasting large scripts.
        mle.setMaxLength(MultiLineEditBox.MAX_LENGTH);
        mle.setValue(node.formula);
        mle.setHighlighter(FormulaParser::tokenize);
        mle.setTokenPalette(MultiLineEditBox.DEFAULT_PALETTE);
        return mle;
    }

}
