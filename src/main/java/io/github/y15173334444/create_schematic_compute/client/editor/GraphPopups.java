package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.client.EditorTheme;
import io.github.y15173334444.create_schematic_compute.client.colorpicker.ColorPickerWidget;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.world.item.ItemStack;
import java.nio.file.Files;
import java.util.function.Consumer;
import io.github.y15173334444.create_schematic_compute.client.colorpicker.ColorPickerButton;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;

/** 弹窗/对话框面 — 导入导出对话框、快捷栏弹窗、注释取色弹窗与取色器胶水的
 *  render/click/key 三口同居（功能面拆分刀 6，行为逐字搬迁）+ 弹窗私有态。
 *  共享件留在 GraphEditor：colorPicker 部件、saveFeedback 横幅、滚动拖拽会话字段。
 *  **新弹窗落这里**，三口不再在 GraphEditor 三处各长一段。
 *  Popups & dialogs — the export/import dialogs, hotbar popup, comment-color popup and
 *  color-picker glue with their render/click/key entries in one place (feature-face split
 *  cut 6, verbatim move) plus the popup-private state. Shared pieces stay in GraphEditor:
 *  the colorPicker widget, the saveFeedback banner, the scroll-drag session fields.
 *  **New popups land here** — no more three-way scatter across GraphEditor.
 */
final class GraphPopups {

    final GraphEditor ed;

    GraphPopups(GraphEditor ed) {
        this.ed = ed;
    }

    /** 导入反馈文字显示的截止时间戳 / expiration timestamp for import feedback text */
    public long importFeedbackUntil=0;
    /** 当前显示热栏弹窗的节点（点击频率槽时弹出）/ node currently showing hotbar popup (shown when clicking frequency slot) */
    public GraphNode hotbarNode = null;
    // 只读弹窗只持有九个物品类型，绝不访问观众的物品栏。
    // A shared popup holds nine item types and never consults the viewer's inventory.
    ItemStack[] panelHotbar;
    /** 正在编辑颜色弹窗的注释节点（包级：GraphViewBookmarks 书签面板点击门禁读取 /
     * package level: read by GraphViewBookmarks' bookmark-panel click gate) */
    GraphNode editingCommentColorNode = null;
    ColorPickerButton[] commentButtons = null; // created when popup opens

    /** 6f 后半拆出：原 renderBg 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f 后半）。
     *  6f second-half extraction: a verbatim inline block of the former renderBg. */
    void renderImportFeedback(GuiGraphics g) {
        if (System.currentTimeMillis() >= importFeedbackUntil || ed.saveFeedbackText.isEmpty()) return;
        var mc = Minecraft.getInstance();
        int tw = mc.font.width(ed.saveFeedbackText) + 20;
        int fy = ed.renderer.toolbarAtBottom() ? ed.host.canvasHeight() - 60 : 26;
        g.fill(ed.host.canvasWidth() / 2 - tw / 2, fy, ed.host.canvasWidth() / 2 + tw / 2, fy + 18, 0xCC2A3A2A);
        g.renderOutline(ed.host.canvasWidth() / 2 - tw / 2, fy, tw, 18, 0xFF6A8A4A);
        g.drawString(mc.font, ed.saveFeedbackText, ed.host.canvasWidth() / 2 - tw / 2 + 10, fy + 4, EditorTheme.get().textBright(), false);
    }

    /** 热栏弹窗矩形（单源）：渲染（renderHotbarPopup）与点击判定共用同一计算——两处各
     *  算一份就是几何漂移陷阱（559202d 悬停错位同族）。REDSTONE：槽位行之下；CUSTOM
     *  （批 D，ITEM 槽行随 schema 数量）：整个编辑区之下，走 expandedEditHeight 实测口径。
     *  The hotbar popup rect (single source): the render (renderHotbarPopup) and the click
     *  test share one computation — two copies would be the geometry-drift trap family
     *  (559202d's hover misalignment). REDSTONE: under the slot row; CUSTOM (batch D —
     *  the ITEM slot row count follows the schema): under the whole edit panel, via the
     *  measured expandedEditHeight. */
    private int[] hotbarPopupRect() {
        // 弹窗随节点吸附（JIT-1）：渲染/点击共用本矩形，吸附后弹窗与节点框锁死同步。
        // The popup snaps with the node (JIT-1): render and click share this rect, so the
        // popup stays locked to the node frame.
        float nsx = ScreenTransform.nodeX(ed::c2sX, hotbarNode), nsy = ScreenTransform.nodeY(ed::c2sY, hotbarNode);
        float nch = (NodeRenderer.HH + NodeRenderer.PH*(hotbarNode.functionalInputs() + hotbarNode.outputs()))*ed.zoom+4;
        var st = hotbarNode != null ? ed.nodeEditStatesById.get(hotbarNode.id) : null;
        // 弹窗与节点同缩放：尺寸随 zoom（screen 尺寸 = 本地 196×36 × zoom）
        // The popup scales with the node: the size tracks zoom (screen size = local
        // 196x36 x zoom).
        int pw = (int)(196 * ed.zoom), ph = (int)(36 * ed.zoom);
        int px = (int)(nsx + NodeRenderer.NW*ed.zoom/2 - pw/2);
        int py;
        if (hotbarNode.type == NodeType.CUSTOM) {
            py = (int)(nsy + nch + EditPanel.expandedEditHeight(hotbarNode, st) * ed.zoom + 4);
        } else {
            int numRows = st != null ? st.fields.size() : 0;
            int editLocalY = EditAreaGeometry.editAreaTop(hotbarNode, ed.zoom);
            int freqLocalY = EditAreaGeometry.rowY(editLocalY, numRows);
            py = (int)(nsy + nch + (freqLocalY - editLocalY + 20 + 4) * ed.zoom);
        }
        return new int[]{px, py, pw, ph};
    }

    /** 6f 后半拆出：原 renderBg 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f 后半）。
     *  6f second-half extraction: a verbatim inline block of the former renderBg. */
    void renderHotbarPopup(GuiGraphics g) {
        if (hotbarNode == null) return;
        var mc = Minecraft.getInstance();
        if (mc.player != null) {
            int[] r = hotbarPopupRect();
            // 与节点同缩放的画法（NodeRenderer popPose 同款）：本地单位 196×36 画进
            // pose(zoom)，文字与槽位随缩放一起走。
            // Drawn at the node's scale (the NodeRenderer popPose idiom): local units
            // 196x36 inside pose(zoom), text and slots scaling along.
            var pose = g.pose();
            pose.pushPose();
            pose.translate(r[0], r[1], 0);
            pose.scale(ed.zoom, ed.zoom, 1);
            g.fill(0, 0, 196, 36, NodeRenderer.PBG());
            g.renderOutline(0, 0, 196, 36, EditorTheme.get().sysBorder());
            g.drawString(mc.font, "§6§l" + net.minecraft.client.resources.language.I18n.get("gui.create_schematic_compute.hotbar.select"), 4, 2, EditorTheme.get().textBright(), false);
            for (int i = 0; i < 9; i++) {
                int hx = 4 + i * 20;
                g.fill(hx, 16, hx + 18, 34, NodeRenderer.PINS());
                g.renderOutline(hx, 16, 18, 18, EditorTheme.get().border());
                var item = panelHotbar == null ? mc.player.getInventory().items.get(i) : panelHotbar[i];
                if (!item.isEmpty()) { com.mojang.blaze3d.systems.RenderSystem.depthMask(false); g.renderItem(item, hx + 1, 17); com.mojang.blaze3d.systems.RenderSystem.depthMask(true); }
            }
            pose.popPose();
        }
    }

    /** 6f 后半拆出：原 renderBg 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f 后半）。
     *  6f second-half extraction: a verbatim inline block of the former renderBg. */
    void renderCommentColorPopup(GuiGraphics g, int mx, int my) {
        if (editingCommentColorNode == null || commentButtons == null) return;
        int pw = 200, ph = 74;
        int px = 8;
        int py = Math.max(4, (ed.host.canvasHeight() - ph) / 2);
        g.fill(px, py, px + pw, py + ph, NodeRenderer.PBG());
        g.renderOutline(px, py, pw, ph, EditorTheme.get().sysBorder());
        String[] labels = {
            I18n.get("gui.create_schematic_compute.comment.bg_color"),
            I18n.get("gui.create_schematic_compute.comment.border_color"),
            I18n.get("gui.create_schematic_compute.comment.text_color")
        };
        for (int row = 0; row < 3; row++) {
            int ry = py + 4 + row * 22;
            g.drawString(Minecraft.getInstance().font, labels[row], px + 6, ry + 2, EditorTheme.get().textMuted(), false);
            // Color swatch button
            commentButtons[row].setPosition(px + pw - 100, ry);
            commentButtons[row].render(g, mx, my);
        }
    }

    /** 6f 拆出：原 mouseClicked 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f）。
     *  6f extraction: a verbatim inline block of the former mouseClicked. */
    boolean tryHotbarPopupClick(double mx, double my, int btn) {
    // 热栏弹出交互 (Hotbar popup interaction)
    if (hotbarNode != null && btn == 0) {
        var mc2 = Minecraft.getInstance();
        var st = hotbarNode != null ? ed.nodeEditStatesById.get(hotbarNode.id) : null;
        // 弹窗矩形走单源 helper（与渲染同一计算，批 D）——原处各算一份即几何漂移陷阱。
        // The popup rect rides the single-source helper (one computation with the render,
        // batch D) — a second copy here was the geometry-drift trap.
        int[] r2 = hotbarPopupRect();
        int px2 = r2[0], py2 = r2[1], pw2 = r2[2], ph2 = r2[3];
        // 点击热栏面板内部 (Click inside hotbar panel)
        if (mx >= px2 && mx <= px2 + pw2 && my >= py2 && my <= py2 + ph2) {
            int si = (int)(((mx - px2) / ed.zoom - 4) / 20); // 槽位命中走本地单位 / slot hits in local units
            if (si >= 0 && si < 9 && mc2.player != null && hotbarNode.itemParams != null && st != null
                && st.freqSlotSelected >= 0 && st.freqSlotSelected < hotbarNode.itemParams.length) {
                var inv = mc2.player.getInventory().items.get(si);
                var is = inv.isEmpty() ? ItemStack.EMPTY : inv.copy();
                if (!inv.isEmpty()) is.setCount(1);
                // Save old item for undo / 保存旧物品用于撤销
                var oldItem = hotbarNode.itemParams[st.freqSlotSelected];
                String oldItemNbt = oldItem.isEmpty() ? "" :
                    oldItem.saveOptional(mc2.level.registryAccess()).toString();
                hotbarNode.itemParams[st.freqSlotSelected] = is;
                var hoOp = io.github.y15173334444.create_schematic_compute.graph.GraphOp.setHotbarItem(
                    ed.host.getBlockPos(), ed.ownerNodeId(), hotbarNode.id, st.freqSlotSelected, is, ed.host.getPlayerUUID());
                ed.sendOp(hoOp); ed.recordOp(hoOp, 0, 0, 0, oldItemNbt);
            }
            hotbarNode = null; // 点击面板内始终关闭 (Always close on click inside panel)
            return true;
        }
        hotbarNode = null; // 点击面板外部 → 关闭 (Click outside panel → close)
    }
        return false;
    }

    /** 6f 拆出：原 mouseClicked 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f）。
     *  6f extraction: a verbatim inline block of the former mouseClicked. */
    boolean tryCommentColorPopupClick(double mx, double my, int btn) {
    // ── Comment color edit popup (handled BEFORE picker so buttons can rebind) ──
    // Comment popup: skip if picker is open and click is on it
    if (editingCommentColorNode != null && commentButtons != null && btn == 0
        && !(ed.colorPicker.isVisible() && ed.colorPicker.contains((int)mx, (int)my))) {
        int pw = 200, ph = 74;
        int px = 8;
        int py = Math.max(4, (ed.host.canvasHeight() - ph) / 2);
        if (mx < px || mx > px + pw || my < py || my > py + ph) {
            closeCommentColorPopup();
            return true;
        }
        // Click inside → delegate to comment buttons, keep picker persistent
        ed.colorPicker.setPersistent(true);
        for (int ci = 0; ci < 3; ci++) {
            if (commentButtons[ci].mouseClicked(mx, my, btn)) return true;
        }
        return true;
    }
        return false;
    }

    /** 6f 后半拆出：原 keyPressed 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f 后半）。
     *  调用点保留 isVisible 守卫并**直返本方法结果**——委托的 false 不下探（原语义）。
     *  6f second-half extraction: a verbatim inline block of the former keyPressed.
     *  The caller keeps the isVisible guard and returns this method's result
     *  directly — a false from the delegation must NOT fall through (original semantics). */
    boolean colorPickerKey(int key, int sc, int mod) {
        // ESC: close color picker AND comment color panel together
        // ESC：同时关闭调色板与注释颜色面板
        if (key == 256) {
            ed.colorPicker.close();
            if (editingCommentColorNode != null && commentButtons != null) { closeCommentColorPopup(); return true; }
            return true;
        }
        return ed.colorPicker.keyPressed(key, sc, mod);
    }

    /** 关闭注释颜色编辑弹窗，重置所有相关状态。
     *  Close the comment color edit popup and reset all related state. */
    void closeCommentColorPopup() {
        editingCommentColorNode = null;
        commentButtons = null;
        ed.colorPicker.close();
    }

    /** Open/rebind the color picker to a comment color field (0=bg, 1=border, 2=text). */
    void openColorPickerForComment(int field) {
        if (editingCommentColorNode == null) return;
        int color = switch (field) {
            case 0 -> editingCommentColorNode.commentBgColor;
            case 1 -> editingCommentColorNode.commentBorderColor;
            case 2 -> editingCommentColorNode.commentTextColor;
            default -> 0xFF000000;
        };
        Consumer<Integer> setter = switch (field) {
            case 0 -> c -> { int oldBg = editingCommentColorNode.commentBgColor, oldBr = editingCommentColorNode.commentBorderColor, oldTx = editingCommentColorNode.commentTextColor; editingCommentColorNode.commentBgColor = c; ed.markDirty(); var op = io.github.y15173334444.create_schematic_compute.graph.GraphOp.setCommentColors(ed.host.getBlockPos(), ed.ownerNodeId(), editingCommentColorNode.id, editingCommentColorNode.commentBgColor, editingCommentColorNode.commentBorderColor, editingCommentColorNode.commentTextColor, ed.host.getPlayerUUID()); ed.sendOp(op); ed.recordOp(op, oldBg, oldBr, oldTx, null); };
            case 1 -> c -> { int oldBg = editingCommentColorNode.commentBgColor, oldBr = editingCommentColorNode.commentBorderColor, oldTx = editingCommentColorNode.commentTextColor; editingCommentColorNode.commentBorderColor = c; ed.markDirty(); var op = io.github.y15173334444.create_schematic_compute.graph.GraphOp.setCommentColors(ed.host.getBlockPos(), ed.ownerNodeId(), editingCommentColorNode.id, editingCommentColorNode.commentBgColor, editingCommentColorNode.commentBorderColor, editingCommentColorNode.commentTextColor, ed.host.getPlayerUUID()); ed.sendOp(op); ed.recordOp(op, oldBg, oldBr, oldTx, null); };
            case 2 -> c -> { int oldBg = editingCommentColorNode.commentBgColor, oldBr = editingCommentColorNode.commentBorderColor, oldTx = editingCommentColorNode.commentTextColor; editingCommentColorNode.commentTextColor = c; ed.markDirty(); var op = io.github.y15173334444.create_schematic_compute.graph.GraphOp.setCommentColors(ed.host.getBlockPos(), ed.ownerNodeId(), editingCommentColorNode.id, editingCommentColorNode.commentBgColor, editingCommentColorNode.commentBorderColor, editingCommentColorNode.commentTextColor, ed.host.getPlayerUUID()); ed.sendOp(op); ed.recordOp(op, oldBg, oldBr, oldTx, null); };
            default -> c -> {};
        };
        ed.colorPicker.setOnClose(() -> { if (editingCommentColorNode != null) closeCommentColorPopup(); });
        if (ed.colorPicker.isVisible()) {
            ed.colorPicker.rebind(color, setter);
        } else {
            int sw = Minecraft.getInstance().getWindow().getGuiScaledWidth();
            ed.colorPicker.open(sw - ColorPickerWidget.WIDTH / 2, Minecraft.getInstance().getWindow().getGuiScaledHeight() / 2,
                color, setter);
        }
    }

}
