package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.CustomNodeType;
import io.github.y15173334444.create_schematic_compute.api.CustomWidget;
import io.github.y15173334444.create_schematic_compute.client.EditorTheme;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.PinType;
import io.github.y15173334444.create_schematic_compute.graph.SpatialIndex;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.resources.language.I18n;
import java.util.Map;

/**
 * 编辑控件工具类 — 提供编辑区高度计算和内联渲染（静态方法）
 */
public class EditPanel {

    /** 手柄按键名 (i18n keys) */
    private static final String[] GPAD_BTN_KEYS = {"a","b","x","y","lb","rb","back","start","guide","l3","r3","up","down","left","right"};
    public static String gamepadButtonLabel(int idx) {
        if (idx >= 0 && idx < GPAD_BTN_KEYS.length)
            return I18n.get("gamepad.create_schematic_compute." + GPAD_BTN_KEYS[idx]);
        return "Btn" + idx;
    }

    /** 计算编辑区高度（几何数学在 {@link SpatialIndex}——节点几何单一真相源）。
     *  Edit-panel height; the geometry maths lives in {@link SpatialIndex} (single source). */
    public static int calcRenderHeight(GraphNode n, float zoom) {
        return calcRenderHeight(n, zoom, null);
    }
    /** 计算编辑区高度（可传入 EditState：动态字段数与脚本框实测高交几何真相源）。
     *  Edit-panel height (with an EditState: the dynamic field count and the measured
     *  script-box height feed the geometry source). */
    public static int calcRenderHeight(GraphNode n, float zoom, io.github.y15173334444.create_schematic_compute.client.editor.GraphEditor.EditState st) {
        if (n == null) return 0;
        if (st == null) return SpatialIndex.editHeight(n);
        // 刀5 起 fields[0] 是 warm 参数框，MLE 须按类型查找 / since knife 5 fields[0] is
        // the warm param box - the multi-line editor is located by type
        int mleH = -1;
        for (var f : st.fields)
            if (f instanceof io.github.y15173334444.create_schematic_compute.client.MultiLineEditBox m) { mleH = m.getContentHeight(); break; }
        return SpatialIndex.editHeight(n, st.fields.size(), mleH);
    }

    /**
     * 展开编辑区的保守高度（图空间）：取「无 EditState」与「有 EditState」的较大值。
     * 裁剪 / 命中 / 遮挡 AABB 必须用它——否则 FORMULA 的 MLE 实际行高、ACCUMULATOR 的
     * 动态字段数会大于估算，编辑区仍在画面内却被整节点剔除。
     * Conservative expanded edit height (graph space): max of the with/without-EditState
     * estimates. Viewport culls, hit-tests and occlusion AABBs must use this — otherwise a
     * FORMULA MLE's real line count or an ACCUMULATOR's dynamic field count exceeds the
     * estimate and the still-visible edit panel gets culled with the off-screen body.
     */
    public static int expandedEditHeight(GraphNode n,
                                         io.github.y15173334444.create_schematic_compute.client.editor.GraphEditor.EditState st) {
        if (n == null) return 0;
        int without = calcRenderHeight(n, 1f);
        if (st == null) return without;
        return Math.max(without, calcRenderHeight(n, 1f, st));
    }

    /**
     * 节点是否与视口相交：节点体或展开编辑区任一进入画面即返回 true。
     * 节点体滚出屏幕、编辑区仍可见时不得剔除（docs：编辑区在画面中仍被剔除的修复）。
     * Whether a node intersects the viewport: true if the body OR the expanded edit panel
     * is on-screen. A body scrolled off-screen with a still-visible edit panel must NOT
     * be culled.
     *
     * @param sx/sy   节点左上角（屏幕像素）/ node top-left in screen pixels
     * @param sw      节点宽（屏幕像素）/ node width in screen pixels
     * @param bodyH   节点体高（含 4px 缝，屏幕像素）/ body height incl. the 4px gap, screen px
     * @param editH   编辑区高（屏幕像素，未展开传 0）/ edit panel height in screen px (0 if collapsed)
     * @param screenW/H 视口尺寸 / viewport size
     * @param margin  额外容差 / extra slack
     */
    public static boolean isOnScreen(float sx, float sy, float sw, float bodyH, float editH,
                                     float screenW, float screenH, float margin) {
        boolean bodyIn = sx + sw >= -margin && sx <= screenW + margin
            && sy + bodyH >= -margin && sy <= screenH + margin;
        if (bodyIn) return true;
        if (editH <= 0) return false;
        float editY = sy + bodyH;
        return sx + sw >= -margin && sx <= screenW + margin
            && editY + editH >= -margin && editY <= screenH + margin;
    }

    /** 在局部坐标中渲染编辑控件（由 drawNode 在 pose 内调用，自动随缩放）。
     *  {@code mx/my} 必须是**节点局部**坐标——调用方先做 {@code (mx-sx)/zoom}（与点击侧
     *  同口径）；屏幕坐标直传会让全部悬停高亮按「屏幕数值 = 局部矩形」错位点亮。
     *  Renders the edit controls in local coordinates (called by drawNode inside the pose,
     *  scaling rides the pose). {@code mx/my} must be **node-local** — callers transform
     *  with {@code (mx-sx)/zoom} first (same convention as the click side); raw screen
     *  coords make every hover outline light up wherever the screen position numerically
     *  matches the local rect. */
    public static void renderAt(GuiGraphics g, int px, int py, int pw, GraphNode node,
                                 io.github.y15173334444.create_schematic_compute.client.editor.GraphEditor.EditState st,
                                 float zoom, int mx, int my, Map<Integer, Boolean> flipflopStates) {
        renderAt(g, px, py, pw, node, st, zoom, mx, my, flipflopStates,
            io.github.y15173334444.create_schematic_compute.graph.EvalSnapshot.EMPTY);
    }

    /** 同上，带求值快照：CUSTOM 组件的「接入只读」反馈值由「上游输出 + 当前图连线」解析
     *  （与求值侧同源，不重算）。/ As above with the evaluation snapshot: the custom
     *  widgets' read-only feedback resolves from the upstream output plus the live graph's
     *  wire (the same source as evaluation — never recomputed locally).
     *  @param g 绘制上下文 / the draw context
     *  @param px 节点局部 x / node-local x
     *  @param py 节点局部 y / node-local y
     *  @param pw 节点宽 / the node width
     *  @param node 节点 / the node
     *  @param st 编辑状态 / the edit state
     *  @param zoom 缩放 / the zoom
     *  @param mx 鼠标局部 x / the node-local mouse x
     *  @param my 鼠标局部 y / the node-local mouse y
     *  @param flipflopStates 触发器状态 / trigger states
     *  @param snapshot 求值快照 / the evaluation snapshot */
    public static void renderAt(GuiGraphics g, int px, int py, int pw, GraphNode node,
                                 io.github.y15173334444.create_schematic_compute.client.editor.GraphEditor.EditState st,
                                 float zoom, int mx, int my, Map<Integer, Boolean> flipflopStates,
                                 io.github.y15173334444.create_schematic_compute.graph.EvalSnapshot snapshot) {
        if (node == null || st == null) return;
        var font = Minecraft.getInstance().font;
        int row = 0;
        // CUSTOM 编辑区组件：内容超视口时行内容整体上移 scroll（行账本 base 为负偏移），
        // 内容右缘让出滚动条；非 CUSTOM 节点这两项恒为 0，行为零变化。
        // Custom edit-area components: once the content overflows the viewport the rows move
        // up by the scroll offset (a negatively shifted row base) and the content's right
        // edge yields to the scrollbar; both stay 0 for non-custom nodes (zero change).
        int editTopBeforeScroll = py;
        var customSpec = node.type == NodeType.CUSTOM
            ? io.github.y15173334444.create_schematic_compute.graph.CustomNodeRegistry.get(node.customId)
            : null;
        int customOverflowPad = EditWidgetGeometry.overflowRightPad(customSpec);
        if (customOverflowPad > 0) {
            st.customScroll = EditWidgetGeometry.clampScroll(customSpec, st.customScroll);
            py = EditWidgetGeometry.rowBase(py, st.customScroll);
        }
        int contentW = pw - customOverflowPad;
        int widgetWidth = EditWidgetGeometry.rowWidth(EditWidgetGeometry.contentRight(customSpec, pw));

        // KEYBOARD / GAMEPAD_BUTTON 节点：绑定UI
        if (node.type == NodeType.KEYBOARD || node.type == NodeType.GAMEPAD_BUTTON) {
            int idx = node.params.length > 0 ? (int)node.params[0] : 0;
            String label = node.type == NodeType.KEYBOARD ? keyIndexToLabel(idx) : gamepadButtonLabel(idx);
            int bx = px + 4, by = py + 4, bw = pw - 8, bh = 18;
            String hint = st.listeningForKey
                ? "§e" + I18n.get(node.type == NodeType.GAMEPAD_BUTTON ? "gui.create_schematic_compute.edit.press_gamepad" : "gui.create_schematic_compute.edit.press_key")
                : "§7" + java.text.MessageFormat.format(I18n.get("gui.create_schematic_compute.edit.click_bind"), label);
            boolean hovering = mx >= bx && mx <= bx + bw && my >= by && my <= by + bh;
            g.fill(bx, by, bx + bw, by + bh, st.listeningForKey ? 0xFF5A3A2A : (hovering ? 0xFF3A4A3A : NodeRenderer.PINS()));
            g.renderOutline(bx, by, bw, bh, st.listeningForKey ? 0xFFFF8844 : NodeRenderer.CSB());
            g.drawString(Minecraft.getInstance().font, hint, bx + 6, by + 3,
                st.listeningForKey ? 0xFFFFEE88 : EditorTheme.get().textMuted(), false);
            row++;
        } else if (node.type == NodeType.BUS_IN || node.type == NodeType.BUS_OUT) {
        // ── 总线编辑区 ──
        // 总线名行
        String busLabel = I18n.get("gui.create_schematic_compute.edit.bus_name") + ":";
        int busLabelW = Minecraft.getInstance().font.width(busLabel);
        g.drawString(Minecraft.getInstance().font, busLabel, px + 4, py + 4, NodeRenderer.CMN(), false);
        if (!st.fields.isEmpty()) {
            var busBox = st.fields.get(0);
            int bx = px + 8 + busLabelW, by = py + 4, bw = Math.max(40, pw - busLabelW - 18);
            busBox.setX(bx); busBox.setY(by); busBox.setWidth(bw);
            manualEditBox(g, busBox, bx, by, bw, 16);
        }
        row++;
        // 频段行
        int pinR = NodeRenderer.PR;
        boolean isBusIn = node.type == NodeType.BUS_IN;
        int bandCount = st.fields.size() - 1;
        for (int bi = 1; bi < st.fields.size(); bi++) {            // 引脚圆点（BUS_IN 输出在右，BUS_OUT 输入在左）
            int pinIdx = st.fieldParamIndices.size() > bi ? st.fieldParamIndices.get(bi) : (bi - 1);
            boolean pinConnected;
            int pinX;
            if (isBusIn) {
                pinX = px + pw - 12;
                pinConnected = st.graph != null && hasOutputConnection(st.graph, node.id, pinIdx);
            } else {
                pinX = px + 6 + pinR;
                pinConnected = st.graph != null && st.graph.hasInputConnection(node.id, pinIdx);
            }
            int pinY = EditAreaGeometry.rowY(py, row) + 8;
            // 频段引脚着色 = **生效类型**（定义同步值 ∨ 本地声明，AUDIO > VEC3 > 本地），
            // 与 NodeRenderer 引脚循环/拖线预览同源（PinType.effective 单一源）——三态
            // （金=浮点 / 青=音频 / 品红=向量），不再是音频二态。发布侧（BUS_OUT）的
            // 定义同步值缺席，生效类型即本地声明。
            // Band pin tint = the **effective type** (definition-synced ∨ local declaration,
            // AUDIO > VEC3 > local), one source with the NodeRenderer pin loop and the drag
            // preview (PinType.effective) — ternary (gold=float / teal=audio / magenta=vector),
            // no longer an audio-only binary. The publish side (BUS_OUT) has no synced value,
            // so the effective type is the local declaration.
            PinType local = isBusIn ? node.outputType(pinIdx) : node.inputType(pinIdx);
            PinType synced = null;
            if (isBusIn && node.signalBands != null && pinIdx < node.signalBands.size())
                synced = io.github.y15173334444.create_schematic_compute.network.SignalBus
                    .bandType(node.signalName, node.signalBands.get(pinIdx));
            PinType pinT = PinType.effective(local, synced);
            g.fill(pinX - pinR - 1, pinY - pinR - 1, pinX + pinR + 1, pinY + pinR + 1,
                pinT == PinType.AUDIO ? NodeRenderer.CAPB()
                    : pinT == PinType.VEC3 ? NodeRenderer.CVPB()
                    : pinT == PinType.EMPTY ? NodeRenderer.CPEB() : NodeRenderer.CPIB());
            // 填充基色 = 配置色（input/output/pin_audio），连接态做明暗变换（含音频引脚）——
            // 「占用暗化」与「音频着色」正交；旧硬编码暗橄榄退役（脱离自定义配色）。
            // Fill base = the configured colour (input/output/pin_audio); the connected state
            // darkens it (audio pins included) — occupancy dim and audio tint are orthogonal;
            // the old hardcoded khaki is retired (it ignored custom palettes).
            int baseFill = pinT == PinType.AUDIO ? NodeRenderer.CAP()
                : pinT == PinType.VEC3 ? NodeRenderer.CVP()
                : pinT == PinType.EMPTY ? NodeRenderer.CPE()
                : isBusIn ? NodeRenderer.CPO() : NodeRenderer.CPI();
            g.fill(pinX - pinR, pinY - pinR, pinX + pinR, pinY + pinR,
                pinConnected ? NodeRenderer.dimColor(baseFill) : baseFill);
            // 频段名（BUS_IN 只读文本，BUS_OUT EditBox 可编辑）
            if (isBusIn) {
                String bandName = st.fields.get(bi).getValue();
                int tx = px + pw - 12 - Minecraft.getInstance().font.width(bandName) - 6;
                g.drawString(Minecraft.getInstance().font, bandName, tx, EditAreaGeometry.rowY(py, row) + 2, EditorTheme.get().textMuted(), false);
            } else {
                var bandBox = st.fields.get(bi);
                int bx = px + 22, by = EditAreaGeometry.rowY(py, row), bw = 80;
                bandBox.setX(bx); bandBox.setY(by); bandBox.setWidth(bw);
                manualEditBox(g, bandBox, bx, by, bw, 16);
            }
            // 类型指示芯片（只读，2026-11-08 拍板）：显示当前声明/生效类型——类型定义由
            // 连线驱动（落线即声明、摘线即回灰），芯片不再切换类型。
            // The type chip is a read-only indicator (2026-11-08 decision): it shows the
            // current declared/effective type — types are wire-driven (landing a wire
            // declares, removing it greys), so the chip no longer switches anything.
            {
                PinType bt = node.bandType(pinIdx);
                int chipW = 30, chipH = 12;
                int chipX = isBusIn ? px + 4 : (px + pw - chipW - 4);
                int chipY = pinY - chipH / 2;
                drawTypeChip(g, chipX, chipY, chipW, chipH, bt, mx, my, true);
            }
            row++;
        }

        // +/- 按钮（仅 BUS_OUT 可管理频段，BUS_IN 被动同步）
        if (!isBusIn) {
            int btnY = EditAreaGeometry.rowY(py, row);
            int addBW = 20, rmBW = 20;
            g.fill(px + 4, btnY, px + 4 + addBW, btnY + 14, 0xFF2A4A2A);
            g.renderOutline(px + 4, btnY, addBW, 14, NodeRenderer.CSB());
            g.drawString(Minecraft.getInstance().font, "+", px + 11, btnY + 2, 0xFF88FF88, false);
            g.fill(px + 4 + addBW + 4, btnY, px + 4 + addBW + 4 + rmBW, btnY + 14, 0xFF4A2A2A);
            g.renderOutline(px + 4 + addBW + 4, btnY, rmBW, 14, NodeRenderer.CSB());
            g.drawString(Minecraft.getInstance().font, "-", px + 4 + addBW + 11, btnY + 2, 0xFFFF8888, false);
            st.bandAddBtnX = px + 4; st.bandAddBtnY = btnY;
            st.bandAddBtnW = addBW; st.bandAddBtnH = 14;
            st.bandRemoveBtnX = px + 4 + addBW + 4; st.bandRemoveBtnY = btnY;
            st.bandRemoveBtnW = rmBW; st.bandRemoveBtnH = 14;
        } else {
            st.bandAddBtnW = 0; // 隐藏 +/-
        }
        } else if (node.type == NodeType.COMMENT) {
            if (!st.fields.isEmpty() && st.fields.get(0) instanceof io.github.y15173334444.create_schematic_compute.client.MultiLineEditBox mle) {
                mle.setX(px + 6); mle.setY(py + 4);
                mle.setWidth(Math.max(40, pw - 16)); // 6px left + 10px scrollbar right
                mle.setHeight(Math.max(18, Math.round(node.commentHeight) - 12));
                mle.render(g, mx, my, 0);
            }
        } else if (node.type == NodeType.FORMULA) {
        // ── FORMULA 多行脚本编辑区（MultiLineEditBox） ──
        // 摘要信息行
        String summary = java.text.MessageFormat.format(
            I18n.get("gui.create_schematic_compute.formula_summary"),
            node.dynamicInputCount, node.dynamicOutputCount);
        g.drawString(Minecraft.getInstance().font, "§7" + summary, px + 4, py + 4, NodeRenderer.CMN(), false);
        row++; // row 0 = summary
        // warm 参数（刀5）：两段式切换按钮（信号发生器模式切换同款）——求值策略设置，无引脚、
        // 不用 EditBox（不抢脚本编辑区的键盘焦点）。值存 node.params[0]，点击走 SET_PARAM op。
        // warm param (knife 5): segmented toggle (signal-generator mode-switch style) — an evaluation
        // -policy setting with no pin and no EditBox (keeps keyboard focus in the script editor).
        // Value lives in node.params[0]; clicks go through the SET_PARAM op.
        for (int pi = 0; pi < node.type.editableParamCount(); pi++) {
            int rowY = EditAreaGeometry.rowY(py, row);
            int gap = 4, btnW = (pw - 12 - gap) / 2;
            boolean on = node.params.length > pi && node.params[pi] > 0.5f;
            String[] labels = {
                I18n.get("gui.create_schematic_compute.edit.warm_off"),
                I18n.get("gui.create_schematic_compute.edit.warm_on")
            };
            for (int i = 0; i < 2; i++) {
                int bx = px + 4 + i * (btnW + gap);
                boolean isActive = on == (i == 1);
                g.fill(bx, rowY, bx + btnW, rowY + 16, isActive ? 0xFF2A4A2A : 0xFF2A2A2A);
                g.renderOutline(bx, rowY, btnW, 16, isActive ? 0xFF88FF88 : 0xFF666666);
                String label = labels[i];
                int tw = Minecraft.getInstance().font.width(label);
                g.drawString(Minecraft.getInstance().font, label, bx + (btnW - tw) / 2, rowY + 3,
                    isActive ? 0xFFAAFFAA : NodeRenderer.CMN(), false);
            }
            row++;
        }
        // MultiLineEditBox — single field with word-wrap support
        // 刀5 起 fields[0] 是 warm 参数框,MLE 按类型查找 / since knife 5 fields[0] is the warm box — find the MLE by type
        io.github.y15173334444.create_schematic_compute.client.MultiLineEditBox mle = null;
        for (var f : st.fields)
            if (f instanceof io.github.y15173334444.create_schematic_compute.client.MultiLineEditBox m) { mle = m; break; }
        if (mle != null) {
            int editBoxY = EditAreaGeometry.rowY(py, row);
            int contentH = mle.getContentHeight();
            mle.setX(px + 28);
            mle.setY(editBoxY);
            mle.setWidth(pw - 36);
            mle.setHeight(Math.max(contentH, 18));
            mle.render(g, mx, my, 0);
            // Render line prefixes aligned with MLE visual lines
            String hintComment = I18n.get("gui.create_schematic_compute.formula_comment_hint");
            String hintOutput = I18n.get("gui.create_schematic_compute.formula_output_hint");
            String hintAssign = I18n.get("gui.create_schematic_compute.formula_assign_hint");
            String hintExpr   = I18n.get("gui.create_schematic_compute.formula_expr_hint");
            String[] logLines = mle.getValue().split("\n", -1);
            if (logLines.length == 0) logLines = new String[]{""};
            int vi = 0;
            for (int li = 0; li < logLines.length; li++) {
                String lineText = logLines[li].trim();
                String prefix;
                if (lineText.startsWith("--")) prefix = "§8--";
                else if (lineText.startsWith("@output")) prefix = "§b@";
                else if (lineText.contains("=") && lineText.indexOf('=') > 0) prefix = "§e=";
                else if (!lineText.isEmpty()) prefix = "§7>";
                else prefix = "§7·";
                int visualCount = mle.visualLinesForLogicalLine(li);
                for (int v = 0; v < visualCount; v++) {
                    int lineY = editBoxY + 3 + vi * 12;
                    if (lineY + 12 > editBoxY + mle.getHeight()) break;
                    if (v == 0) {
                        boolean hovering = mx >= px + 4 && mx <= px + 26 && my >= lineY && my <= lineY + 12;
                        if (hovering) {
                            String tip = switch (prefix) {
                                case "§8--" -> hintComment;
                                case "§b@" -> hintOutput;
                                case "§e=" -> hintAssign;
                                default -> hintExpr;
                            };
                            g.drawString(font, "§7" + tip, px + 28, lineY - 9, 0xFFAAAAAA, false);
                        }
                        String lineLabel = prefix + (li + 1) + ":";
                        g.drawString(font, lineLabel, px + 4, lineY, 0xFFAAAAAA, false);
                    }
                    vi++;
                }
            }

            // Popup is rendered by NodeRenderer at C=5.5 in screen space.
            // anchorX/Y (MLE-relative caret position) are maintained by
            // renderWidget and triggerCompletion.
        }
        } else if (node.type == NodeType.DEBUG_SIGNAL_GEN) {
        // ── 信号发生器编辑区：模式切换 + 条件参数 EditBox ──
        int dsgRow = 0;
        // 模式切换行
        renderModeToggles(g, px, py, pw, node, st, mx, my);
        dsgRow += 2;
        int setMode = node.params.length > 0 ? (int) node.params[0] : 0;
        int outMode = node.params.length > 1 ? (int) node.params[1] : 0;
        int fieldIdx = 0;
        // 公式 EditBox（仅 SET_FORMULA）
        if (setMode == io.github.y15173334444.create_schematic_compute.graph.DebugSignals.SET_FORMULA) {
            int ey = EditAreaGeometry.rowY(py, dsgRow);
            if (fieldIdx < st.fields.size()) {
                var fe = st.fields.get(fieldIdx);
                fe.setX(px + 4); fe.setY(ey); fe.setWidth(pw - 12);
                manualEditBox(g, fe, px + 4, ey, pw - 12, 16);
                fieldIdx++;
            }
            dsgRow++;
        }
        // 参数 EditBoxes（按条件：speed, amplitude）
        String[] condKeys = {"speed", "amplitude"};
        for (int ci = 0; ci < 2; ci++) {
            boolean visible = switch (ci) {
                case 0 -> setMode == io.github.y15173334444.create_schematic_compute.graph.DebugSignals.SET_MANUAL
                    && outMode == io.github.y15173334444.create_schematic_compute.graph.DebugSignals.OUT_FREQ;
                case 1 -> setMode == io.github.y15173334444.create_schematic_compute.graph.DebugSignals.SET_MANUAL;
                default -> false;
            };
            if (!visible) continue;
            int ey = EditAreaGeometry.rowY(py, dsgRow);
            String label = I18n.get("param.create_schematic_compute." + condKeys[ci]) + ":";
            int labelW = font.width(label);
            g.drawString(font, label, px + 4, ey, NodeRenderer.CMN(), false);
            if (fieldIdx < st.fields.size()) {
                var eb = st.fields.get(fieldIdx);
                int ex = px + 8 + labelW;
                int ew = pw - labelW - 14;
                eb.setX(ex); eb.setY(ey); eb.setWidth(ew);
                manualEditBox(g, eb, ex, ey, ew, 16);
                fieldIdx++;
            }
            dsgRow++;
        }
        } else {
        int r = NodeRenderer.PR;
        for (int i = 0; i < st.fields.size(); i++) {
            var b = st.fields.get(i);
            boolean hasParamPin = i < st.fieldParamIndices.size();
            boolean pinConnected = false;
            // 渲染参数输入引脚（始终可见；颜色不随连接状态变——与主体引脚同口径，连线
            // 与否由输入框隐藏表达）/ Always visible; the colour never follows the
            // connection state (same rule as body pins — the hidden EditBox shows the wiring).
            if (hasParamPin) {
                int paramIdx = st.fieldParamIndices.get(i);
                int pinIdx = node.type.inputs + paramIdx;
                pinConnected = st.graph != null && st.graph.hasInputConnection(node.id, pinIdx);
                int pinX = px + 6 + r, pinY = EditAreaGeometry.rowY(py, row) + 8;
                g.fill(pinX - r - 1, pinY - r - 1, pinX + r + 1, pinY + r + 1, NodeRenderer.CPIB());
                g.fill(pinX - r, pinY - r, pinX + r, pinY + r, NodeRenderer.CPI());
            }

            // 只在绘制时翻译字段序的键。paramKeys 还含 BOOL、ITEM 等不生成输入框的参数。
            // Translate field-order keys only at draw time. paramKeys also includes non-field controls.
            String customKey = node.type == NodeType.CUSTOM ? st.fieldLabels.get(i) : null;
            String label = customKey != null ? CustomNodeText.param(node.customId, customKey)
                    + CustomNodeText.unit(node.customId, customKey) + ":" :
                (i < st.paramKeys.length ? I18n.get("param.create_schematic_compute." + st.paramKeys[i]) + ":" :
                (node.type == NodeType.PRIVATE_IN || node.type == NodeType.PRIVATE_OUT ? I18n.get("gui.create_schematic_compute.edit.channel") : ""));
            int labelX = px + (hasParamPin ? 18 : 4);
            int labelW = font.width(label);
            if (customKey != null) {
                labelW = Math.min(labelW, widgetWidth / 2);
                drawCustomText(g, label, labelX, EditAreaGeometry.rowY(py, row) + 4, labelW, EditorTheme.get().text());
            } else {
                g.drawString(font, label, labelX, EditAreaGeometry.rowY(py, row), NodeRenderer.CMN(), false);
            }
            // 已连线时隐藏输入框，但保留标签和引脚
            if (!pinConnected) {
                int lw = labelW + 6;
                int ex = px + (hasParamPin ? 16 : 4) + lw;
                int ey = EditAreaGeometry.rowY(py, row);
                int ew = contentW - lw - (hasParamPin ? 22 : 8);
                b.setX(ex); b.setY(ey); b.setWidth(ew);
                manualEditBox(g, b, ex, ey, ew, 16);
                // 手绘占位文字，不写入输入框，避免触发参数同步。
                // Paint hints separately so they never enter the field or trigger a parameter write.
                if (customKey != null && !b.isFocused() && b.getValue().isEmpty())
                    drawCustomText(g, CustomNodeText.placeholder(node.customId, customKey),
                        ex + 4, ey + 5, ew - 8, EditorTheme.get().textMuted());
            }
            row++;
        }
        // PRIVATE_* 类型芯片（单引脚，float→audio→vec3 循环）：显示值 = **生效类型**
        // （频道声明 ∨ 本端声明，与引脚着色/引脚文本同源 PinType.effective）。点击改的是
        // **本端**声明（SET_PIN_TYPE：类型段换段、对端不匹配的剪除）——属性跟频道走：
        // 频道已声明 AUDIO/VEC3 时芯片随频道显示，点击仍只改本端声明。PRIVATE_OUT 的
        // 本端声明**就是**频道声明类型（发布方定义，经 setPrivateType 随版本戳同步订阅方）。
        // PRIVATE_* type chip (single pin, float→audio→vec3 cycle): the displayed value is
        // the **effective type** (channel declaration ∨ local declaration — one source with
        // the pin tint/text, PinType.effective). Clicking edits the **local** declaration
        // (SET_PIN_TYPE: type-segment rebind, mismatched peers pruned) — the property rides
        // the channel: once the channel declares AUDIO/VEC3 the chip follows it even while
        // the click only moves the local declaration. On PRIVATE_OUT the local declaration
        // **is** the channel's declared type (the publisher's definition, synced to
        // subscribers via setPrivateType).
        if (node.type == NodeType.PRIVATE_IN || node.type == NodeType.PRIVATE_OUT) {
            PinType local = node.bandType(0);
            PinType pt = node.type == NodeType.PRIVATE_IN
                ? PinType.effective(local,
                    io.github.y15173334444.create_schematic_compute.network.SignalBus
                        .privateType(node.signalName))
                : local;
            int chipW = 30, chipH = 12;
            String tlabel = I18n.get("gui.create_schematic_compute.edit.channel_type") + ":";
            g.drawString(Minecraft.getInstance().font, tlabel, px + 4, EditAreaGeometry.rowY(py, row) + 1, NodeRenderer.CMN(), false);
            int chipX = px + 8 + Minecraft.getInstance().font.width(tlabel);
            int chipY = EditAreaGeometry.rowY(py, row) + 1;
            drawTypeChip(g, chipX, chipY, chipW, chipH, pt, mx, my, true);
            row++;
        }
        } // else 块结束
        // Color swatch for TEXT/DATA nodes (replaces old hex EditBox)
        if (node.type == NodeType.TEXT || node.type == NodeType.DATA) {
            String label = node.type == NodeType.TEXT
                ? I18n.get("param.create_schematic_compute.color") + ":"
                : I18n.get("param.create_schematic_compute.color") + ":";
            int labelX = px + 4;
            g.drawString(Minecraft.getInstance().font, label, labelX, EditAreaGeometry.rowY(py, row), NodeRenderer.CMN(), false);
            int lw = Minecraft.getInstance().font.width(label) + 6;
            int swatchX = px + 4 + lw;
            int swatchY = EditAreaGeometry.rowY(py, row);
            int color = node.textColor != 0 ? node.textColor
                : (node.type == NodeType.DATA ? 0xFF88FF88 : EditorTheme.get().textMuted());
            g.fill(swatchX, swatchY, swatchX + 16, swatchY + 16, color);
            boolean hover = mx >= swatchX && mx <= swatchX + 16 && my >= swatchY && my <= swatchY + 16;
            g.renderOutline(swatchX, swatchY, 16, 16, hover ? NodeRenderer.ACC() : NodeRenderer.CMN());
            // 只读预览只画色块，没有点击控件。 / Read-only previews have a swatch but no click target.
            if (st.colorButton != null) st.colorButton.setPosition(swatchX, swatchY);
            row++;
        }
        if (node.type == NodeType.BOOL && node.params.length > 0) {
            boolean inverted = node.params[0] > 0.5f;
            int bx = px + 4, by = EditAreaGeometry.rowY(py, row);
            int bw = pw - 8, bh = 16;
            g.fill(bx, by, bx + bw, by + bh, inverted ? 0xFF3A5A2A : NodeRenderer.HOV());
            g.renderOutline(bx, by, bw, bh, NodeRenderer.CSB());
            g.renderOutline(bx+1, by+1, bw-2, bh-2, NodeRenderer.PINS());
            g.drawString(Minecraft.getInstance().font, inverted ? "§a✔ " + I18n.get("gui.create_schematic_compute.edit.inverted") : "§7" + I18n.get("gui.create_schematic_compute.edit.not_inverted"), bx+4, by+2, EditorTheme.get().textBright(), false);
            row++;
        }
        // CUSTOM BOOL 控件行（公开 API 波 1 批 C）：每个 schema BOOL 控件一行开关，
        // 几何 = 字段行之后的连续 16px 行（与 GraphEditor 点击段、SpatialIndex.editHeight
        // 三方同一账本——e26bf73 教训：动行数必须全链清点）。
        // CUSTOM BOOL control rows (wave 1 batch C): one toggle row per schema BOOL
        // control, geometry = consecutive 16px rows after the field rows (the same ledger
        // across the GraphEditor click segment and SpatialIndex.editHeight — the e26bf73
        // lesson: touch the row count, sweep the whole chain).
        if (node.type == NodeType.CUSTOM) {
            var spec = io.github.y15173334444.create_schematic_compute.graph.CustomNodeRegistry.get(node.customId);
            if (spec != null) {
                var params = spec.params();
                for (int bi = 0; bi < params.size(); bi++) {
                    if (params.get(bi).kind() != CustomNodeType.CustomParam.ParamKind.BOOL) continue;
                    boolean on = bi < node.params.length && node.params[bi] > 0.5f;
                    int bx = px + 4, by = EditAreaGeometry.rowY(py, row);
                    int bw = widgetWidth, bh = 16;
                    g.fill(bx, by, bx + bw, by + bh, on ? 0xFF3A5A2A : NodeRenderer.HOV());
                    g.renderOutline(bx, by, bw, bh, NodeRenderer.CSB());
                    g.renderOutline(bx+1, by+1, bw-2, bh-2, NodeRenderer.PINS());
                    String key = params.get(bi).key();
                    String option = CustomNodeText.option(node.customId, key, on ? 1 : 0);
                    String text = option.isEmpty()
                        ? (on ? "§a✔ " : "§7") + CustomNodeText.param(node.customId, key) : option;
                    drawCustomText(g, text, bx + 4, by + 4, bw - 8, EditorTheme.get().textBright());
                    row++;
                }
                // CUSTOM ITEM 控件行（批 D，条目 17①）：每控件一行槽位（标签 + 18px 槽框，
                // REDSTONE 频率槽同款选中高亮/物品渲染深度纪律）。几何 = BOOL 行之后的
                // 连续 18px 行，与 GraphEditor 点击段、SpatialIndex.editHeight 三方同一账本
                // （e26bf73 教训：动行数必须全链清点）。
                // CUSTOM ITEM control rows (batch D, entry 17①): one slot row per control
                // (label + an 18px slot frame, the REDSTONE frequency-slot selection
                // highlight and item-render depth discipline). Geometry = consecutive 18px
                // rows after the BOOL rows, one ledger across the GraphEditor click segment
                // and SpatialIndex.editHeight (the e26bf73 lesson: touch the row count,
                // sweep the whole chain).
                int itemIdx = 0;
                for (int ii = 0; ii < params.size(); ii++) {
                    if (params.get(ii).kind() != CustomNodeType.CustomParam.ParamKind.ITEM) continue;
                    String ilabel = customItemLabel(node.customId, params.get(ii).key(), widgetWidth);
                    g.drawString(font, ilabel, px + 4, EditAreaGeometry.rowY(py, row), EditorTheme.get().text(), false);
                    int ibx = px + 4 + font.width(ilabel) + 6;
                    int iby = EditAreaGeometry.rowY(py, row);
                    boolean isel = st.freqSlotSelected >= 0 && st.freqSlotSelected == itemIdx;
                    g.fill(ibx, iby, ibx + 18, iby + 18, NodeRenderer.PINS());
                    g.renderOutline(ibx, iby, 18, 18, isel ? NodeRenderer.ACC() : NodeRenderer.CSB());
                    if (node.itemParams != null && itemIdx < node.itemParams.length && !node.itemParams[itemIdx].isEmpty()) {
                        // 与 REDSTONE 槽同款：ItemRenderer 在 Z≈250 写深度，先禁写。
                        // Same as the REDSTONE slots: ItemRenderer writes depth at Z≈250 —
                        // mask depth writes first.
                        com.mojang.blaze3d.systems.RenderSystem.depthMask(false);
                        g.renderItem(node.itemParams[itemIdx], ibx + 1, iby + 1);
                        com.mojang.blaze3d.systems.RenderSystem.depthMask(true);
                    }
                    itemIdx++;
                    row++;
                }
                // CUSTOM 二维面板（公开 API 自绘套件）：字段/BOOL/ITEM 行之后、widget 行之前，
                // 每个面板占 PAD_ROWS 行；已接入的轴只读并显示连线来的反馈值。
                // Custom 2-D pads (the public-API kit): after the field/BOOL/ITEM rows and
                // before the widget rows, each pad occupying PAD_ROWS rows; a connected axis
                // is read-only and shows the wire value.
                for (int pi = 0; pi < spec.ui().pads().size(); pi++) {
                    var pad = spec.ui().pads().get(pi);
                    int xIdx = EditWidgetGeometry.paramIndex(spec, pad.xParamKey());
                    int yIdx = EditWidgetGeometry.paramIndex(spec, pad.yParamKey());
                    boolean xAuto = widgetReadOnly(node, st, pad.xPin());
                    boolean yAuto = widgetReadOnly(node, st, pad.yPin());
                    float vx = xAuto ? widgetFeedback(node, st, pad.xPin(), snapshot)
                        : (xIdx >= 0 && xIdx < node.params.length ? node.params[xIdx] : 0f);
                    float vy = yAuto ? widgetFeedback(node, st, pad.yPin(), snapshot)
                        : (yIdx >= 0 && yIdx < node.params.length ? node.params[yIdx] : 0f);
                    int bx = px + 4, by = EditAreaGeometry.rowY(py, row);
                    int bw = widgetWidth, bh = EditWidgetGeometry.padBlockH();
                    g.fill(bx, by, bx + bw, by + bh, NodeRenderer.PINS());
                    g.renderOutline(bx, by, bw, bh, NodeRenderer.CSB());
                    int cx0 = bx + 4, cx1 = bx + bw - 4, cy0 = by + 4, cy1 = by + bh - 4;
                    int midX = (cx0 + cx1) / 2, midY = (cy0 + cy1) / 2;
                    g.fill(cx0, midY, cx1, midY + 1, NodeRenderer.CSB());
                    g.fill(midX, cy0, midX + 1, cy1, NodeRenderer.CSB());
                    drawCustomText(g, CustomNodeText.pad(node.customId, pad.xParamKey(), pad.yParamKey()),
                        cx0, cy0, cx1 - cx0, EditorTheme.get().text());
                    // 两轴可以分别接线，逐轴显示接线标记和读数。
                    // Each axis can be wired independently, so mark its readout separately.
                    drawPadAxis(g, node.customId, pad.xParamKey(), "x", vx, xAuto, cx0, cy1 - 8, midX - cx0 - 2);
                    drawPadAxis(g, node.customId, pad.yParamKey(), "y", vy, yAuto, midX + 2, cy1 - 8, cx1 - midX - 2);
                    int dotX = EditWidgetGeometry.padAxisCoord(pad.minX(), pad.maxX(), vx, cx0, cx1, false);
                    int dotY = EditWidgetGeometry.padAxisCoord(pad.minY(), pad.maxY(), vy, cy0, cy1, true);
                    g.fill(dotX - 2, dotY - 2, dotX + 3, dotY + 3,
                        xAuto && yAuto ? NodeRenderer.CD : NodeRenderer.ACC());
                    row += io.github.y15173334444.create_schematic_compute.api.CustomPad.PAD_ROWS;
                }
                // CUSTOM 编辑区组件（步进/循环/滑块，公开 API 自绘套件）：参数绑定，点击/拖动
                // 走既有 SET_PARAM；行在 pad 块之后，几何与命中同取
                // EditWidgetGeometry.widgetRowWithPads。已接入（绑定的引脚有连线）时只读：
                // 显示连线来的值、不吃点击。
                // Custom edit-area widgets (stepper/cycler/slider, the public-API kit):
                // param-bound, clicks/drags ride the existing SET_PARAM; rows follow the pad
                // blocks and share EditWidgetGeometry.widgetRowWithPads with hit-testing. A
                // connected widget (its bound pin has a wire) is read-only: it shows the wire
                // value and ignores clicks.
                for (int wi = 0; wi < spec.ui().widgets().size(); wi++) {
                    var widget = spec.ui().widgets().get(wi);
                    int pIdx = EditWidgetGeometry.paramIndex(spec, widget.paramKey());
                    boolean auto = widgetReadOnly(node, st, widget.pin());
                    float value = auto ? widgetFeedback(node, st, widget.pin(), snapshot)
                        : (pIdx >= 0 && pIdx < node.params.length ? node.params[pIdx] : 0f);
                    int bx = px + 4, by = EditAreaGeometry.rowY(py, row);
                    int bw = widgetWidth, bh = 16;
                    g.fill(bx, by, bx + bw, by + bh, auto ? NodeRenderer.PINS() : NodeRenderer.HOV());
                    g.renderOutline(bx, by, bw, bh, NodeRenderer.CSB());
                    g.renderOutline(bx + 1, by + 1, bw - 2, bh - 2, NodeRenderer.PINS());
                    int textColor = auto ? EditorTheme.get().textMuted() : EditorTheme.get().textBright();
                    String key = widget.paramKey();
                    String label = CustomNodeText.param(node.customId, key);
                    String reading = EditWidgetGeometry.formatValue(value) + widgetUnit(spec, widget, auto);
                    int labelX = bx + 4;
                    if (auto) labelX += drawWireMark(g, labelX, by + 4);
                    if (widget.kind() == CustomWidget.Kind.STEPPER) {
                        if (!auto) {
                            g.drawString(font, "§7−", bx + 5, by + 4, NodeRenderer.CD, false);
                            g.drawString(font, "§e+", bx + bw - 11, by + 4, NodeRenderer.CD, false);
                        }
                        drawCustomText(g, label + ": " + reading, bx + 18, by + 4, bw - 36, textColor);
                    } else if (widget.kind() == CustomWidget.Kind.CYCLER) {
                        int state = customOptionIndex(value, widget.states());
                        String option = state < 0 ? "" : CustomNodeText.option(node.customId, key, state);
                        String text = option.isEmpty() ? label + ": " + reading : option;
                        drawCustomText(g, text + (auto ? "" : "  §8▸"),
                            labelX + 2, by + 4, bx + bw - labelX - 6, textColor);
                    } else {
                        int tx0 = EditWidgetGeometry.sliderTrackX0(bx, bw);
                        int tx1 = EditWidgetGeometry.sliderTrackX1(bx, bw);
                        int midY = by + bh / 2;
                        g.fill(tx0, midY - 1, tx1, midY + 1, NodeRenderer.CSB());
                        int knob = EditWidgetGeometry.sliderKnobX(widget, value, tx0, tx1);
                        g.fill(knob - 2, midY - 4, knob + 3, midY + 5,
                            auto ? NodeRenderer.CD : NodeRenderer.ACC());
                        drawCustomText(g, label, labelX, by + 4, tx0 - labelX - 4, EditorTheme.get().text());
                        int right = bx + bw - 4;
                        int valueX = Math.max(tx1 + 4, right - font.width(reading));
                        drawCustomText(g, reading, valueX, by + 4, right - valueX, textColor);
                    }
                    row++;
                }
            }
            // 滚动条（内容超视口）：轨道 + 拇指；只在 CUSTOM 溢出的编辑区出现，纯视口状态。
            // Scrollbar (content overflows the viewport): rail + thumb; custom overflowing
            // edit areas only, pure viewport state.
            if (customOverflowPad > 0) {
                int viewH = io.github.y15173334444.create_schematic_compute.graph.SpatialIndex.customEditViewHeight(spec);
                int contentH = io.github.y15173334444.create_schematic_compute.graph.SpatialIndex.customEditContentHeight(spec);
                int rx0 = EditWidgetGeometry.railX0(pw), rx1 = EditWidgetGeometry.railX1(pw);
                int ry0 = EditWidgetGeometry.railY0(editTopBeforeScroll);
                int ry1 = EditWidgetGeometry.railY1(editTopBeforeScroll, viewH);
                int thumbH = EditWidgetGeometry.thumbHeight(ry0, ry1, viewH, contentH);
                int thumbY = EditWidgetGeometry.thumbY0(ry0, ry1, thumbH, viewH, contentH, st.customScroll);
                g.fill(rx0, ry0, rx1, ry1, NodeRenderer.PINS());
                g.fill(rx0, thumbY, rx1, thumbY + thumbH, NodeRenderer.ACC());
            }
        }
        // 正/反转：独立 rev 开关（不改数值 EditBox——数值可被引脚覆盖）。
        // MOVE/ROTATE 在入栈时对快照值取反；TX_OUT/SPEED_CTRL 在求值结果上取反。
        // Forward/reverse: an independent rev toggle (does NOT touch the value
        // EditBox — the value can be wire-overridden). MOVE/ROTATE negate the
        // snapshotted value at enqueue; TX_OUT/SPEED_CTRL negate the eval result.
        if (node.type == NodeType.MOVE || node.type == NodeType.ROTATE
            || node.type == NodeType.TX_OUT || node.type == NodeType.SPEED_CTRL) {
            // rev 槽位：MOVE/ROTATE 在 params[1]，TX_OUT/SPEED_CTRL 在 params[0]
            // rev slot: params[1] for MOVE/ROTATE, params[0] for TX_OUT/SPEED_CTRL
            int revIdx = (node.type == NodeType.MOVE || node.type == NodeType.ROTATE) ? 1 : 0;
            boolean reverse = node.params.length > revIdx && node.params[revIdx] > 0.5f;
            int bx = px + 4, by = EditAreaGeometry.rowY(py, row);
            int bw = pw - 8, bh = 16;
            g.fill(bx, by, bx + bw, by + bh, reverse ? 0xFF3A5A2A : NodeRenderer.HOV());
            g.renderOutline(bx, by, bw, bh, NodeRenderer.CSB());
            g.renderOutline(bx+1, by+1, bw-2, bh-2, NodeRenderer.PINS());
            g.drawString(Minecraft.getInstance().font,
                reverse ? "§a◀ " + I18n.get("gui.create_schematic_compute.edit.reverse")
                        : "§7▶ " + I18n.get("gui.create_schematic_compute.edit.forward"),
                bx+4, by+2, EditorTheme.get().textBright(), false);
            row++;
        }
        // 折返区间两段式切换（FORMULA warm 同款几何）：左 = 双向最短步进 (-180,180]，
        // 右 = 单向前进一步 [0,360)。值存 node.params[0]，点击走 SET_PARAM op。
        // Fold-range segmented toggle (FORMULA warm geometry): left = shortest-step
        // (-180,180], right = always-forward [0,360). Value lives in node.params[0];
        // clicks go through the SET_PARAM op.
        if (node.type == NodeType.ANGLE_UNWRAP && node.params.length > 0) {
            int rowY = EditAreaGeometry.rowY(py, row);
            int gap = 4, btnW = (pw - 12 - gap) / 2;
            boolean fwd = node.params[0] > 0.5f;
            String[] labels = {
                I18n.get("gui.create_schematic_compute.edit.mode_180"),
                I18n.get("gui.create_schematic_compute.edit.mode_360")
            };
            for (int i = 0; i < 2; i++) {
                int bx = px + 4 + i * (btnW + gap);
                boolean isActive = fwd == (i == 1);
                g.fill(bx, rowY, bx + btnW, rowY + 16, isActive ? 0xFF2A4A2A : 0xFF2A2A2A);
                g.renderOutline(bx, rowY, btnW, 16, isActive ? 0xFF88FF88 : 0xFF666666);
                String label = labels[i];
                int tw = Minecraft.getInstance().font.width(label);
                g.drawString(Minecraft.getInstance().font, label, bx + (btnW - tw) / 2, rowY + 3,
                    isActive ? 0xFFAAFFAA : NodeRenderer.CMN(), false);
            }
            row++;
        }
        if (node.type == NodeType.MOUSE_JOYSTICK && node.params.length > 0) {
            // 绝对值 / 增量 模式切换开关 (abs / incremental mode toggle)
            boolean abs = node.params[0] > 0.5f;
            int bx = px + 4, by = EditAreaGeometry.rowY(py, row);
            int bw = pw - 8, bh = 16;
            g.fill(bx, by, bx + bw, by + bh, abs ? 0xFF3A5A2A : NodeRenderer.HOV());
            g.renderOutline(bx, by, bw, bh, NodeRenderer.CSB());
            g.renderOutline(bx + 1, by + 1, bw - 2, bh - 2, NodeRenderer.PINS());
            g.drawString(Minecraft.getInstance().font,
                abs ? "§a✔ " + I18n.get("gui.create_schematic_compute.edit.abs_mode")
                    : "§7"   + I18n.get("gui.create_schematic_compute.edit.inc_mode"),
                bx + 4, by + 2, EditorTheme.get().textBright(), false);
            row++;
        }
        if (node.type == NodeType.GATE && node.params.length > 1) {
            // 当前状态行 = 可点击按钮（点击手动切换当前态）；几何与 GraphEditor 编辑区
            // 点击段一致（行高 16px、行距 18px）。悬停描边提示可点——这行原本是只读文本。
            // The current-state row is a clickable button (click to toggle the current state);
            // geometry matches the GraphEditor edit-area click segment (16px rows, 18px pitch).
            // The hover outline advertises clickability — this row used to be read-only text.
            boolean curOpen = flipflopStates != null && flipflopStates.containsKey(node.id)
                ? flipflopStates.get(node.id) : node.params[1] > 0.5f;
            int bx = px + 4, by = EditAreaGeometry.rowY(py, row);
            int bw = pw - 8, bh = 16;
            boolean hover = mx >= bx && mx <= bx + bw && my >= by && my <= by + bh;
            g.fill(bx, by, bx + bw, by + bh, curOpen ? 0xFF3A5A2A : NodeRenderer.HOV());
            g.renderOutline(bx, by, bw, bh, hover ? NodeRenderer.ACC() : NodeRenderer.CSB());
            g.renderOutline(bx+1, by+1, bw-2, bh-2, NodeRenderer.PINS());
            g.drawString(Minecraft.getInstance().font, curOpen ? "§a✔ " + I18n.get("gui.create_schematic_compute.edit.gate_cur_open") : "§7" + I18n.get("gui.create_schematic_compute.edit.gate_cur_closed"), bx+4, by+2, EditorTheme.get().textBright(), false);
            row++;
        }
        if (node.type == NodeType.T_FLIPFLOP && node.params.length > 1) {
            // 当前状态行 = 可点击按钮（GATE 同款，见上）/ The current-state row is a
            // clickable button (same as GATE above).
            boolean curOn = flipflopStates != null && flipflopStates.containsKey(node.id)
                ? flipflopStates.get(node.id) : node.params[1] > 0.5f;
            int bx = px + 4, by = EditAreaGeometry.rowY(py, row);
            int bw = pw - 8, bh = 16;
            boolean hover = mx >= bx && mx <= bx + bw && my >= by && my <= by + bh;
            g.fill(bx, by, bx + bw, by + bh, curOn ? 0xFF3A5A2A : NodeRenderer.HOV());
            g.renderOutline(bx, by, bw, bh, hover ? NodeRenderer.ACC() : NodeRenderer.CSB());
            g.renderOutline(bx+1, by+1, bw-2, bh-2, NodeRenderer.PINS());
            g.drawString(Minecraft.getInstance().font, curOn ? "§a✔ " + I18n.get("gui.create_schematic_compute.edit.flipflop_cur_on") : "§7" + I18n.get("gui.create_schematic_compute.edit.flipflop_cur_off"), bx+4, by+2, EditorTheme.get().textBright(), false);
            row++;
        }
        if (node.type == NodeType.LATCH && node.params.length > 1) {
            // 当前状态行 = 可点击按钮（GATE 同款，见上）：点击在置位/复位间手动切换。
            // The current-state row is a clickable button (same as GATE above): clicking
            // manually flips between set and reset.
            boolean curSet = flipflopStates != null && flipflopStates.containsKey(node.id)
                ? flipflopStates.get(node.id) : node.params[1] > 0.5f;
            int bx = px + 4, by = EditAreaGeometry.rowY(py, row);
            int bw = pw - 8, bh = 16;
            boolean hover = mx >= bx && mx <= bx + bw && my >= by && my <= by + bh;
            g.fill(bx, by, bx + bw, by + bh, curSet ? 0xFF3A5A2A : NodeRenderer.HOV());
            g.renderOutline(bx, by, bw, bh, hover ? NodeRenderer.ACC() : NodeRenderer.CSB());
            g.renderOutline(bx+1, by+1, bw-2, bh-2, NodeRenderer.PINS());
            g.drawString(Minecraft.getInstance().font, curSet ? "§a✔ " + I18n.get("gui.create_schematic_compute.edit.latch_cur_set") : "§7" + I18n.get("gui.create_schematic_compute.edit.latch_cur_reset"), bx+4, by+2, EditorTheme.get().textBright(), false);
            row++;
        }
        if ((node.type == NodeType.IMAGE || node.type == NodeType.IMAGE_SEQUENCE) && node.params.length > 3) {
            for (int ti = 0; ti < 2; ti++) {
                boolean on = node.params[3 + ti] > 0.5f;
                String key = ti == 0 ? "gui.create_schematic_compute.edit.invert_x" : "gui.create_schematic_compute.edit.invert_y";
                int bx = px + 4, by = EditAreaGeometry.rowY(py, row);
                int bw = pw - 8, bh = 14;
                g.fill(bx, by, bx + bw, by + bh, on ? 0xFF3A5A2A : NodeRenderer.HOV());
                g.renderOutline(bx, by, bw, bh, NodeRenderer.CSB());
                g.renderOutline(bx+1, by+1, bw-2, bh-2, NodeRenderer.PINS());
                g.drawString(Minecraft.getInstance().font, (on ? "§a✔ " : "§7") + I18n.get(key), bx+4, by+1, EditorTheme.get().textBright(), false);
                row++;
            }
        }
        // ── v1.2.6 音频节点编辑区 / audio-node edit panels ──
        // 几何必须与 GraphEditor 编辑区点击段一致（editLocalY + 4 + numRows*18 起，每行 16px + 2px 间隔）。
        if (node.type == NodeType.MUSIC && node.params.length > 0) {
            // 播放编辑区三行（几何与 GraphEditor 点击段一致）：
            // 行0 输入激活 [高电平持续播放](level=1) [上升沿开始播放](level=0)
            // 行1 播放     [从头播放](fromHead=1)     [继续播放](fromHead=0)
            // 行2 循环     loop 开关（全宽按钮）
            // Playback edit panel, three rows (geometry matches the GraphEditor click
            // segments): row 0 input activation [high keeps playing](level=1)
            // [rising edge starts](level=0); row 1 playback [from head](fromHead=1)
            // [continue](fromHead=0); row 2 the loop toggle (full-width button).
            boolean level = node.params.length > 1 && node.params[1] > 0.5f;
            boolean fromHead = node.params.length > 2 && node.params[2] > 0.5f;
            int segGap = 4, segW = (pw - 12 - segGap) / 2;
            String[][] segLabels = {
                {I18n.get("gui.create_schematic_compute.edit.play_level"),
                 I18n.get("gui.create_schematic_compute.edit.play_edge")},
                {I18n.get("gui.create_schematic_compute.edit.play_from_head"),
                 I18n.get("gui.create_schematic_compute.edit.play_continue")}
            };
            boolean[] segOn = {level, fromHead};
            for (int r = 0; r < 2; r++) {
                int by = EditAreaGeometry.rowY(py, (row + r));
                for (int i = 0; i < 2; i++) {
                    int bx = px + 4 + i * (segW + segGap);
                    boolean active = segOn[r] == (i == 0); // 左按钮 = 该设置开 / left = on
                    g.fill(bx, by, bx + segW, by + 16, active ? 0xFF2A4A2A : 0xFF2A2A2A);
                    g.renderOutline(bx, by, segW, 16, active ? 0xFF88FF88 : 0xFF666666);
                    String lbl = segLabels[r][i];
                    g.drawString(font, lbl, bx + (segW - font.width(lbl)) / 2, by + 3,
                        active ? 0xFFAAFFAA : NodeRenderer.CMN(), false);
                }
            }
            row += 2;
            boolean loop = node.params[0] > 0.5f;
            int bx = px + 4, by = EditAreaGeometry.rowY(py, row), bw = pw - 8, bh = 16;
            g.fill(bx, by, bx + bw, by + bh, loop ? 0xFF3A5A2A : NodeRenderer.HOV());
            g.renderOutline(bx, by, bw, bh, NodeRenderer.CSB());
            g.renderOutline(bx+1, by+1, bw-2, bh-2, NodeRenderer.PINS());
            g.drawString(font, loop ? "§a✔ " + I18n.get("gui.create_schematic_compute.edit.loop_on")
                                    : "§7" + I18n.get("gui.create_schematic_compute.edit.loop_off"), bx+4, by+2, EditorTheme.get().textBright(), false);
            row++;
        }
        if (node.type == NodeType.CHANNEL && node.params.length > 0) {
            // 布局预设两行（3+2）：mix/stereo/quad + 5.1/7.1（R3，几何与 GraphEditor 点击段一致）
            int layout = (int) node.params[0];
            int gap = 4;
            int btnW = (pw - 12 - 2 * gap) / 3;
            String[] keys = {"layout_mix", "layout_stereo", "layout_quad", "layout_5_1", "layout_7_1"};
            for (int idx = 0; idx < keys.length; idx++) {
                int r = idx / 3, col = idx % 3;
                int bx = px + 4 + col * (btnW + gap);
                int by = EditAreaGeometry.rowY(py, (row + r));
                boolean active = layout == idx;
                g.fill(bx, by, bx + btnW, by + 16, active ? 0xFF2A4A2A : 0xFF2A2A2A);
                g.renderOutline(bx, by, btnW, 16, active ? 0xFF88FF88 : 0xFF666666);
                String lbl = I18n.get("gui.create_schematic_compute." + keys[idx]);
                g.drawString(font, lbl, bx + (btnW - font.width(lbl)) / 2, by + 3, active ? 0xFFAAFFAA : NodeRenderer.CMN(), false);
            }
            row += 2;
        }
        if (node.type == NodeType.HUD_PITCH_LADDER && node.params.length > 1) {
            // 范围/间隔 两行步进（左减右加）/ range & interval steppers (minus left, plus right)
            String[] labels = {I18n.get("gui.create_schematic_compute.edit.range"),
                               I18n.get("gui.create_schematic_compute.edit.interval")};
            for (int r = 0; r < 2; r++) {
                int v = (int) node.params[r];
                String lbl = labels[r] + (r == 0 ? " ±" + v + "°" : " " + v + "°");
                int bx = px + 4, by = EditAreaGeometry.rowY(py, (row + r)), bw = pw - 8, bh = 16;
                g.fill(bx, by, bx + bw, by + bh, NodeRenderer.HOV());
                g.renderOutline(bx, by, bw, bh, NodeRenderer.CSB());
                g.fill(bx + 1, by + 1, bx + 17, by + bh - 1, 0xFF2A2620);
                g.fill(bx + bw - 17, by + 1, bx + bw - 1, by + bh - 1, 0xFF2A2620);
                g.drawString(font, "◀", bx + 5, by + 3, EditorTheme.get().textMuted(), false);
                g.drawString(font, "▶", bx + bw - 11, by + 3, EditorTheme.get().textMuted(), false);
                g.drawString(font, lbl, bx + (bw - font.width(lbl)) / 2, by + 3, EditorTheme.get().textBright(), false);
            }
            row += 2;
        }
        if (node.type == NodeType.REDSTONE_IN || node.type == NodeType.REDSTONE_OUT) {
            int freqSlotX = px + 4; int freqSlotY = EditAreaGeometry.freqRowY(py, row);
            for (int i = 0; i < 2; i++) {
                int bx = freqSlotX + i * 24;
                g.fill(bx, freqSlotY, bx + 20, freqSlotY + 20, NodeRenderer.PINS());
                g.renderOutline(bx, freqSlotY, 20, 20, st.freqSlotSelected >= 0 && i == st.freqSlotSelected ? NodeRenderer.ACC() : NodeRenderer.CSB());
                if (node.itemParams != null && i < node.itemParams.length && !node.itemParams[i].isEmpty()) {
                    // ItemRenderer writes to depth buffer at Z≈250 (hardcoded in GuiGraphics).
                    // Disable depth writes so the 3D model doesn't block later 2D UI draws at Z=0.
                    // ItemRenderer 在 Z≈250 写入深度缓冲（GuiGraphics 中硬编码）。
                    // 禁用深度写入，防止 3D 模型阻止后续 Z=0 处 2D UI 的绘制。
                    com.mojang.blaze3d.systems.RenderSystem.depthMask(false);
                    g.renderItem(node.itemParams[i], bx + 2, freqSlotY + 2);
                    com.mojang.blaze3d.systems.RenderSystem.depthMask(true);
                }
            }
        }
    }

    // ── DEBUG_SIGNAL_GEN 模式切换按钮 ──
    // Mode toggle buttons for DEBUG_SIGNAL_GEN

    /** 渲染两行模式切换按钮。返回占用的行数 (2)。
     *  Render two rows of mode toggle buttons. Returns rows consumed (2).
     *  @return number of rows rendered (always 2) */
    public static int renderModeToggles(GuiGraphics g, int px, int py, int pw, GraphNode node,
                                         GraphEditor.EditState st, int mx, int my) {
        var font = Minecraft.getInstance().font;
        int setMode = node.params.length > 0 ? (int) node.params[0] : 0;
        int outMode = node.params.length > 1 ? (int) node.params[1] : 0;
        int rowH = 16, gap = 4;
        int btnW = (pw - 12 - gap) / 2;
        long now = System.currentTimeMillis();

        // Helper to check pending state
        boolean setPending = st != null && st.pendingSetMode >= 0 && now < st.pendingSetModeExpireMs;
        int setPendingTarget = st != null ? st.pendingSetMode : -1;
        boolean outPending = st != null && st.pendingOutMode >= 0 && now < st.pendingOutModeExpireMs;
        int outPendingTarget = st != null ? st.pendingOutMode : -1;

        // Row 1: setMode — [手动曲线] [f(x)]
        String[] setLabels = {
            I18n.get("gui.create_schematic_compute.edit.setmode_manual"),
            I18n.get("gui.create_schematic_compute.edit.setmode_formula")
        };
        for (int i = 0; i < 2; i++) {
            int bx = px + 4 + i * (btnW + gap);
            boolean isActive = setMode == i;
            boolean isPendingTarget = setPending && setPendingTarget == i;
            int bg = isPendingTarget ? 0xFF5A3A1A // orange warning
                : (isActive ? 0xFF2A4A2A : 0xFF2A2A2A);
            g.fill(bx, py, bx + btnW, py + rowH, bg);
            g.renderOutline(bx, py, btnW, rowH, isActive ? 0xFF88FF88 : 0xFF666666);
            String label = isPendingTarget ? "? " + setLabels[i] : setLabels[i];
            int labelColor = isPendingTarget ? 0xFFFFAA44 : (isActive ? 0xFFAAFFAA : NodeRenderer.CMN());
            int tw = font.width(label);
            g.drawString(font, label, bx + (btnW - tw) / 2, py + 3, labelColor, false);
        }

        // Row 2: outMode — [频率发生] [指定模式]
        int row2y = py + rowH + 4;
        String[] outLabels = {
            I18n.get("gui.create_schematic_compute.edit.outmode_freq"),
            I18n.get("gui.create_schematic_compute.edit.outmode_input")
        };
        for (int i = 0; i < 2; i++) {
            int bx = px + 4 + i * (btnW + gap);
            boolean isActive = outMode == i;
            boolean isPendingTarget = outPending && outPendingTarget == i;
            int bg = isPendingTarget ? 0xFF5A3A1A
                : (isActive ? 0xFF2A4A2A : 0xFF2A2A2A);
            g.fill(bx, row2y, bx + btnW, row2y + rowH, bg);
            g.renderOutline(bx, row2y, btnW, rowH, isActive ? 0xFF88FF88 : 0xFF666666);
            String label = isPendingTarget ? "? " + outLabels[i] : outLabels[i];
            int labelColor = isPendingTarget ? 0xFFFFAA44 : (isActive ? 0xFFAAFFAA : NodeRenderer.CMN());
            int tw = font.width(label);
            g.drawString(font, label, bx + (btnW - tw) / 2, row2y + 3, labelColor, false);
        }

        return 2;
    }

    /** 检测模式切换按钮命中。返回按钮标识符或 null。
     *  Hit-test mode toggle buttons. Returns button identifier or null.
     *  @return "setMode:0", "setMode:1", "outMode:0", "outMode:1", or null */
    public static String hitModeToggle(int px, int py, int pw, GraphNode node, int lmx, int lmy) {
        if (node == null || node.type != NodeType.DEBUG_SIGNAL_GEN) return null;
        int rowH = 16, gap = 4;
        int btnW = (pw - 12 - gap) / 2;
        // Row 1 (setMode)
        for (int i = 0; i < 2; i++) {
            int bx = px + 4 + i * (btnW + gap);
            if (lmx >= bx && lmx <= bx + btnW && lmy >= py && lmy <= py + rowH)
                return "setMode:" + i;
        }
        // Row 2 (outMode)
        int row2y = py + rowH + 4;
        for (int i = 0; i < 2; i++) {
            int bx = px + 4 + i * (btnW + gap);
            if (lmx >= bx && lmx <= bx + btnW && lmy >= row2y && lmy <= row2y + rowH)
                return "outMode:" + i;
        }
        return null;
    }

    // 按键索引定义
    public static final int
        K_A=0, K_B=1, K_C=2, K_D=3, K_E=4, K_F=5, K_G=6, K_H=7, K_I=8, K_J=9,
        K_K=10, K_L=11, K_M=12, K_N=13, K_O=14, K_P=15, K_Q=16, K_R=17, K_S=18,
        K_T=19, K_U=20, K_V=21, K_W=22, K_X=23, K_Y=24, K_Z=25,
        K_0=26, K_1=27, K_2=28, K_3=29, K_4=30, K_5=31, K_6=32, K_7=33, K_8=34, K_9=35,
        K_SPACE=36, K_LSHIFT=37, K_RSHIFT=38, K_LCTRL=39, K_RCTRL=40,
        K_LALT=41, K_RALT=42, K_ENTER=43, K_TAB=44, K_BACKSPACE=45,
        K_CAPS=46, K_MINUS=47, K_EQUALS=48, K_LBRACKET=49, K_RBRACKET=50,
        K_SEMICOLON=51, K_QUOTE=52, K_COMMA=53, K_PERIOD=54, K_SLASH=55,
        K_BACKSLASH=56, K_GRAVE=57, K_MAX=58;

    /** 按键索引 → 显示标签 */
    public static String keyIndexToLabel(int idx) {
        if (idx >= 0 && idx < 26) return "" + (char)('A' + idx);
        if (idx >= 26 && idx < 36) return "" + (char)('0' + idx - 26);
        return switch (idx) {
            case K_SPACE -> I18n.get("key.create_schematic_compute.space");
            case K_LSHIFT -> I18n.get("key.create_schematic_compute.lshift");
            case K_RSHIFT -> I18n.get("key.create_schematic_compute.rshift");
            case K_LCTRL -> I18n.get("key.create_schematic_compute.lctrl");
            case K_RCTRL -> I18n.get("key.create_schematic_compute.rctrl");
            case K_LALT -> I18n.get("key.create_schematic_compute.lalt");
            case K_RALT -> I18n.get("key.create_schematic_compute.ralt");
            case K_ENTER -> I18n.get("key.create_schematic_compute.enter");
            case K_TAB -> I18n.get("key.create_schematic_compute.tab");
            case K_BACKSPACE -> I18n.get("key.create_schematic_compute.backspace");
            case K_CAPS -> I18n.get("key.create_schematic_compute.caps");
            case K_MINUS -> "-"; case K_EQUALS -> "=";
            case K_LBRACKET -> "["; case K_RBRACKET -> "]"; case K_SEMICOLON -> ";";
            case K_QUOTE -> "'"; case K_COMMA -> ","; case K_PERIOD -> "."; case K_SLASH -> "/";
            case K_BACKSLASH -> "\\"; case K_GRAVE -> "`";
            default -> "?";
        };
    }

    /** GLFW key → 按键索引 (-1=不支持) */
    public static int glfwKeyToIndex(int glfwKey) {
        if (glfwKey >= org.lwjgl.glfw.GLFW.GLFW_KEY_A && glfwKey <= org.lwjgl.glfw.GLFW.GLFW_KEY_Z)
            return glfwKey - org.lwjgl.glfw.GLFW.GLFW_KEY_A;
        if (glfwKey >= org.lwjgl.glfw.GLFW.GLFW_KEY_0 && glfwKey <= org.lwjgl.glfw.GLFW.GLFW_KEY_9)
            return 26 + (glfwKey - org.lwjgl.glfw.GLFW.GLFW_KEY_0);
        return switch (glfwKey) {
            case org.lwjgl.glfw.GLFW.GLFW_KEY_SPACE -> K_SPACE;
            case org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_SHIFT -> K_LSHIFT;
            case org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT_SHIFT -> K_RSHIFT;
            case org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_CONTROL -> K_LCTRL;
            case org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT_CONTROL -> K_RCTRL;
            case org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_ALT -> K_LALT;
            case org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT_ALT -> K_RALT;
            case org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER -> K_ENTER;
            case org.lwjgl.glfw.GLFW.GLFW_KEY_TAB -> K_TAB;
            case org.lwjgl.glfw.GLFW.GLFW_KEY_BACKSPACE -> K_BACKSPACE;
            case org.lwjgl.glfw.GLFW.GLFW_KEY_CAPS_LOCK -> K_CAPS;
            case org.lwjgl.glfw.GLFW.GLFW_KEY_MINUS -> K_MINUS;
            case org.lwjgl.glfw.GLFW.GLFW_KEY_EQUAL -> K_EQUALS;
            case org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_BRACKET -> K_LBRACKET;
            case org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT_BRACKET -> K_RBRACKET;
            case org.lwjgl.glfw.GLFW.GLFW_KEY_SEMICOLON -> K_SEMICOLON;
            case org.lwjgl.glfw.GLFW.GLFW_KEY_APOSTROPHE -> K_QUOTE;
            case org.lwjgl.glfw.GLFW.GLFW_KEY_COMMA -> K_COMMA;
            case org.lwjgl.glfw.GLFW.GLFW_KEY_PERIOD -> K_PERIOD;
            case org.lwjgl.glfw.GLFW.GLFW_KEY_SLASH -> K_SLASH;
            case org.lwjgl.glfw.GLFW.GLFW_KEY_BACKSLASH -> K_BACKSLASH;
            case org.lwjgl.glfw.GLFW.GLFW_KEY_GRAVE_ACCENT -> K_GRAVE;
            default -> -1;
        };
    }

    /** 检测 KEYBOARD / GAMEPAD_BUTTON 绑定按钮点击 */
    public static boolean handleKeyboardClick(GraphNode node, GraphEditor.EditState st, int lmx, int lmy, int pw) {
        if (node.type != NodeType.KEYBOARD && node.type != NodeType.GAMEPAD_BUTTON) return false;
        int bx = 4, by = 4, bw = pw - 8, bh = 18;
        if (lmx >= bx && lmx <= bx + bw && lmy >= by && lmy <= by + bh) {
            st.listeningForKey = !st.listeningForKey;
            return true;
        }
        return false;
    }

    /** 检查指定输出引脚是否有连线（BUS_IN 编辑区输出引脚用） */
    private static boolean hasOutputConnection(io.github.y15173334444.create_schematic_compute.graph.NodeGraph g, int nodeId, int pinIdx) {
        for (var c : g.connections)
            if (c.fromId == nodeId && c.fromPin == pinIdx) return true;
        return false;
    }

    /** 绘制和命中共用同一条标签，保留 6px 间距和 18px 物品槽。
     *  Drawing and hit-testing share the label, leaving a 6px gap and an 18px slot. */
    static String customItemLabel(String id, String key, int rowWidth) {
        String label = CustomNodeText.param(id, key) + ":";
        return Minecraft.getInstance().font.plainSubstrByWidth(label, rowWidth - 24);
    }

    /** 二态按开关阈值显示。多态只给确切的状态编号取名，其他反馈保留原值。
     *  Binary controls use the switch threshold. Only exact state numbers get multi-state labels. */
    static int customOptionIndex(float value, int states) {
        if (states == 2) return Float.isFinite(value) && value > 0.5f ? 1 : 0;
        return value >= 0 && value < states && value == (int) value ? (int) value : -1;
    }

    /** 不同单位共用一个引脚时，接线后只显示原始读数，避免把油门等信号误标成转速。
     *  When controls sharing a pin disagree on units, show raw feedback to avoid labelling throttle as RPM. */
    private static String widgetUnit(CustomNodeType spec, CustomWidget widget, boolean wired) {
        String unit = CustomNodeText.unit(spec.id(), widget.paramKey());
        if (!wired || unit.isEmpty()) return unit;
        for (var other : spec.ui().widgets())
            if (other.pin() == widget.pin() && other != widget
                && !unit.equals(CustomNodeText.unit(spec.id(), other.paramKey()))) return "";
        return unit;
    }

    /** 复用输入引脚颜色，短线接方针。返回标记连同间距的宽度。
     *  A wire and square in the input pin colour. Returns the mark width including its gap. */
    private static int drawWireMark(GuiGraphics g, int x, int y) {
        g.fill(x, y + 3, x + 5, y + 4, NodeRenderer.CPI());
        g.fill(x + 4, y + 1, x + 9, y + 6, NodeRenderer.CPI());
        return 11;
    }

    private static void drawPadAxis(GuiGraphics g, String id, String key, String fallback, float value,
                                    boolean wired, int x, int y, int width) {
        String label = CustomNodeText.param(id, key);
        if (label.equals(key)) label = fallback;
        String text = label + " " + EditWidgetGeometry.formatValue(value) + CustomNodeText.unit(id, key);
        int inset = wired ? drawWireMark(g, x, y) : 0;
        drawCustomText(g, text, x + inset, y, width - inset, wired ? EditorTheme.get().textMuted() : EditorTheme.get().textBright());
    }

    /** 长标签和带单位的读数在原有位置缩放，保留滑轨跨度及其可选值。
     *  Fit longer labels and readings with units in place, preserving the track span and selectable values. */
    private static void drawCustomText(GuiGraphics g, String text, int x, int y, int maxWidth, int color) {
        if (text.isEmpty() || maxWidth <= 0) return;
        var font = Minecraft.getInstance().font;
        int width = font.width(text);
        if (width <= maxWidth) {
            g.drawString(font, text, x, y, color, false);
            return;
        }
        float scaleX = (float) maxWidth / width;
        // 带单位的负转速可能只有 28px 可用，保留数字高度。
        // A negative RPM reading can have just 28px of space. Keep digits tall enough to read.
        float scaleY = Math.max(0.8f, scaleX);
        var pose = g.pose();
        pose.pushPose();
        try {
            pose.translate(x, y + 4f * (1f - scaleY), 0);
            pose.scale(scaleX, scaleY, 1f);
            g.drawString(font, text, 0, 0, color, false);
        } finally {
            pose.popPose();
        }
    }

    /** Manual EditBox rendering — draws bg, text, and cursor inline without
     *  relying on {@link EditBox#render} which separates fills and text into
     *  different vertex buffers (causing text to bleed through later draw calls).
     *  光标定位走 TextRuler 浮点坐标模型（与绘制同缝，字体模组下不错位）。
     *  The caret rides TextRuler's float coordinate model (the same seam as drawing —
     *  no drift under font mods). */
    private static void manualEditBox(GuiGraphics g, EditBox box, int x, int y, int w, int h) {
        boolean focused = box.isFocused();
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, focused ? EditorTheme.get().textBright() : 0xFFA0A0A0);
        g.fill(x, y, x + w, y + h, 0xFF000000);
        String val = box.getValue();
        g.drawString(Minecraft.getInstance().font, val, x + 4, y + (h - 8) / 2 + 1, EditorTheme.get().textBright(), false);
        if (focused && (System.currentTimeMillis() / 500L % 2L == 0L)) {
            int cp = Math.min(box.getCursorPosition(), val.length());
            int cx = Math.round(x + 4 + io.github.y15173334444.create_schematic_compute.client.TextRuler
                .prefixWidth(Minecraft.getInstance().font, val, cp));
            g.fill(cx, y + 2, cx + 1, y + h - 4, EditorTheme.get().textBright());
        }
    }

    /** 声明载荷类型芯片：类型码短文本 + 主题类型底色（金=浮点 / 青=音频 / 品红=向量 /
     *  灰=空；悬停高亮，{@code readOnly} 时无悬停高亮）。/ Declared payload-type chip: the
     *  type code's short text on the theme's per-type tint (gold=float / teal=audio /
     *  magenta=vector / grey=empty; hover highlights unless {@code readOnly}). */
    private static void drawTypeChip(GuiGraphics g, int x, int y, int w, int h, PinType t,
                                     int mx, int my, boolean readOnly) {
        int bg = switch (t) {
            case FLOAT -> NodeRenderer.CPI();
            case AUDIO -> NodeRenderer.CAP();
            case VEC3 -> NodeRenderer.CVP();
            case EMPTY -> NodeRenderer.CPE();
        };
        boolean hover = !readOnly && mx >= x && mx <= x + w && my >= y && my <= y + h;
        g.fill(x, y, x + w, y + h, hover ? 0xFF3A3A3A : bg);
        g.renderOutline(x, y, w, h, hover ? EditorTheme.get().textBright() : NodeRenderer.CSB());
        String txt = switch (t) {
            case FLOAT -> "f32";
            case AUDIO -> "aud";
            case VEC3 -> "v3";
            case EMPTY -> "空";
        };
        int tw = Minecraft.getInstance().font.width(txt);
        g.drawString(Minecraft.getInstance().font, txt, x + (w - tw) / 2, y + (h - 8) / 2 + 1, 0xFFEAEAEA, false);
    }

    /** 组件是否处于只读反馈（绑定的输入引脚有连线）。/ Whether a widget is read-only
     *  feedback (its bound input pin has a wire).
     *  @param node 节点 / the node
     *  @param st 编辑状态（携带当前图）/ the edit state (carries the live graph)
     *  @param pin 绑定的输入引脚序号（-1 = 不绑定）/ the bound input-pin index (-1 = unbound)
     *  @return 只读时为 true / true when read-only */
    private static boolean widgetReadOnly(GraphNode node,
                                          io.github.y15173334444.create_schematic_compute.client.editor.GraphEditor.EditState st,
                                          int pin) {
        return GraphEditor.customPinConnected(st.graph, node, pin);
    }

    /** 只读反馈值：上游输出 + 当前图连线（与求值侧同源）。/ The read-only feedback value:
     *  the upstream output plus the live graph's wire (the same source as evaluation).
     *  @param node 节点 / the node
     *  @param st 编辑状态 / the edit state
     *  @param pin 输入引脚序号 / the input-pin index
     *  @param snapshot 求值快照 / the evaluation snapshot
     *  @return 连线来的值；无图/无快照为 0 / the wire value; 0 without a graph/snapshot */
    private static float widgetFeedback(GraphNode node,
                                        io.github.y15173334444.create_schematic_compute.client.editor.GraphEditor.EditState st,
                                        int pin,
                                        io.github.y15173334444.create_schematic_compute.graph.EvalSnapshot snapshot) {
        if (pin < 0 || st.graph == null || snapshot == null) return 0f;
        return st.graph.getInputValue(node.id, pin, snapshot.outputs());
    }

}
