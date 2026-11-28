package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.client.EditorTheme;
import io.github.y15173334444.create_schematic_compute.client.colorpicker.ColorPickerWidget;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.item.ItemStack;
import java.nio.file.Files;
import java.util.function.Consumer;
import io.github.y15173334444.create_schematic_compute.client.colorpicker.ColorPickerButton;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import java.nio.file.Path;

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
    /** 导出对话框是否可见 / whether the export dialog is visible */
    public boolean showExportDialog = false;
    /** 导入对话框是否可见 / whether the import dialog is visible */
    public boolean showImportDialog = false;
    /** 「新建图」确认弹窗是否可见（Files 面板动作面，防误触清空整图）。
     *  Whether the new-graph confirm popup is visible (Files action face; guards against
     *  accidentally wiping the graph). */
    public boolean showNewGraphConfirm = false;
    /** 导出名称编辑框 / export name EditBox */
    public EditBox exportNameEdit = null;
    /** 可导入的文件列表 / list of importable files */
    public java.util.List<java.nio.file.Path> importFiles = null;
    /** 导入列表滚动偏移 / import list scroll offset */
    public int importScrollOff = 0;
    /** 当前显示热栏弹窗的节点（点击频率槽时弹出）/ node currently showing hotbar popup (shown when clicking frequency slot) */
    public GraphNode hotbarNode = null;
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
        int fy = NodeRenderer.isToolbarBottom() ? ed.host.asScreen().height - 60 : 26;
        g.fill(ed.host.asScreen().width / 2 - tw / 2, fy, ed.host.asScreen().width / 2 + tw / 2, fy + 18, 0xCC2A3A2A);
        g.renderOutline(ed.host.asScreen().width / 2 - tw / 2, fy, tw, 18, 0xFF6A8A4A);
        g.drawString(mc.font, ed.saveFeedbackText, ed.host.asScreen().width / 2 - tw / 2 + 10, fy + 4, 0xFFFFFFFF, false);
    }

    /** 6f 后半拆出：原 renderBg 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f 后半）。
     *  6f second-half extraction: a verbatim inline block of the former renderBg. */
    void renderExportDialog(GuiGraphics g) {
        // 文件系统语义：导出不再要求选中节点（默认整图、有选中存所选）。
        // File-system semantics: export no longer requires a selection (whole graph by
        // default, the selection only when one exists).
        if (!(showExportDialog && exportNameEdit != null)) return;
        var mc = Minecraft.getInstance();
        int w = 280, h = 80;
        int cx = (ed.host.asScreen().width - w) / 2, cy = (ed.host.asScreen().height - h) / 2;
        g.fill(cx, cy, cx + w, cy + h, NodeRenderer.withAlpha(EditorTheme.get().panelBg(), 0xEE));
        g.renderOutline(cx, cy, w, h, EditorTheme.get().sysBorder());
        g.drawString(mc.font, I18n.get("gui.create_schematic_compute.files_export"), cx + 8, cy + 6, 0xFFFFCC88, false);
        exportNameEdit.setX(cx + 8);
        exportNameEdit.setY(cy + 26);
        exportNameEdit.setWidth(w - 70);
        exportNameEdit.render(g, 0, 0, 0);
        // 保存按钮 (Save button)
        int sx = cx + w - 60, sy = cy + 24;
        g.fill(sx, sy, sx + 50, sy + 20, 0xFF3A5A2A);
        g.renderOutline(sx, sy, 50, 20, 0xFF6A8A4A);
        g.drawString(mc.font, "§a" + I18n.get("gui.create_schematic_compute.save"), sx + 8, sy + 5, 0xFFFFFFFF, false);
        // 取消按钮 (Cancel button)
        g.fill(cx + 8, cy + 50, cx + 58, cy + 68, 0xFF4A3030);
        g.renderOutline(cx + 8, cy + 50, 50, 18, 0xFF8B5333);
        g.drawString(mc.font, "§c" + I18n.get("gui.create_schematic_compute.cancel"), cx + 12, cy + 53, 0xFFFFFFFF, false);
    }

    /** 6f 后半拆出：原 renderBg 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f 后半）。
     *  6f second-half extraction: a verbatim inline block of the former renderBg. */
    void renderImportDialog(GuiGraphics g, int mx, int my) {
        if (!showImportDialog) return;
        var mc = Minecraft.getInstance();
        int w = 280, visRows = 8;
        int fileCount = importFiles != null ? importFiles.size() : 0;
        int listH = Math.min(fileCount, visRows) * 18;
        int h = 56 + listH + 30; // 标题 + 列表 + 按钮区 (Title + list + button area)
        int cx = (ed.host.asScreen().width - w) / 2, cy = (ed.host.asScreen().height - h) / 2;
        g.fill(cx, cy, cx + w, cy + h, NodeRenderer.withAlpha(EditorTheme.get().panelBg(), 0xEE));
        g.renderOutline(cx, cy, w, h, EditorTheme.get().sysBorder());
        g.drawString(mc.font, I18n.get("gui.create_schematic_compute.files_import"), cx + 8, cy + 6, EditorTheme.get().accent(), false);
        if (fileCount == 0) {
            g.drawString(mc.font, "§7" + I18n.get("gui.create_schematic_compute.files_import_empty"), cx + 8, cy + 30, 0xFFFFFFFF, false);
        } else {
            int maxScroll = Math.max(0, fileCount - visRows);
            if (importScrollOff < 0) importScrollOff = 0;
            if (importScrollOff > maxScroll) importScrollOff = maxScroll;
            int listY = cy + 28;
            int endIdx = Math.min(fileCount, importScrollOff + visRows);
            for (int i = importScrollOff; i < endIdx; i++) {
                var p = importFiles.get(i);
                String name = p.getFileName().toString();
                if (name.endsWith(".nbt")) name = name.substring(0, name.length() - 4);
                int ry = listY + (i - importScrollOff) * 18;
                boolean hover = mx >= cx + 4 && mx <= cx + w - 20 && my >= ry && my <= ry + 16;
                if (hover) g.fill(cx + 4, ry, cx + w - 20, ry + 16, EditorTheme.get().hover());
                g.drawString(mc.font, (hover ? "§e" : "§7") + name, cx + 8, ry + 3, 0xFFFFFFFF, false);
            }
            // 右侧滚动条 (Right-side scrollbar)
            if (maxScroll > 0) {
                int sbX = cx + w - 14, sbY = listY, sbH = visRows * 18;
                g.fill(sbX, sbY, sbX + 8, sbY + sbH, 0xFF2A2822);
                float thumbTop = sbY + (float) importScrollOff / maxScroll * (sbH - 12);
                g.fill(sbX + 1, (int) thumbTop, sbX + 7, (int) thumbTop + 12, EditorTheme.get().sysBorder());
            }
        }
        // 取消按钮 (Cancel)
        int cby = cy + h - 22;
        g.fill(cx + 8, cby, cx + 58, cby + 16, 0xFF4A3030);
        g.renderOutline(cx + 8, cby, 50, 16, 0xFF8B5333);
        g.drawString(mc.font, "§c" + I18n.get("gui.create_schematic_compute.cancel"), cx + 12, cby + 2, 0xFFFFFFFF, false);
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
            g.fill(0, 0, 196, 36, 0xFF2A2822);
            g.renderOutline(0, 0, 196, 36, EditorTheme.get().sysBorder());
            g.drawString(mc.font, "§6§l" + net.minecraft.client.resources.language.I18n.get("gui.create_schematic_compute.hotbar.select"), 4, 2, 0xFFFFFFFF, false);
            for (int i = 0; i < 9; i++) {
                int hx = 4 + i * 20;
                g.fill(hx, 16, hx + 18, 34, 0xFF1A1814);
                g.renderOutline(hx, 16, 18, 18, EditorTheme.get().border());
                var item = mc.player.getInventory().items.get(i);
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
        int py = Math.max(4, (ed.host.asScreen().height - ph) / 2);
        g.fill(px, py, px + pw, py + ph, 0xFF2A2822);
        g.renderOutline(px, py, pw, ph, EditorTheme.get().sysBorder());
        String[] labels = {
            I18n.get("gui.create_schematic_compute.comment.bg_color"),
            I18n.get("gui.create_schematic_compute.comment.border_color"),
            I18n.get("gui.create_schematic_compute.comment.text_color")
        };
        for (int row = 0; row < 3; row++) {
            int ry = py + 4 + row * 22;
            g.drawString(Minecraft.getInstance().font, labels[row], px + 6, ry + 2, 0xFFCCCCCC, false);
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
    boolean tryImportDialogClick(double mx, double my, int btn) {
    // ── 导入对话框处理 ──
    if (showImportDialog && btn == 0) {
        int w = 280, visRows = 8;
        int fileCount = importFiles != null ? importFiles.size() : 0;
        int listH = Math.min(fileCount, visRows) * 18;
        int h = 56 + listH + 30;
        int cx = (ed.host.asScreen().width - w) / 2, cy = (ed.host.asScreen().height - h) / 2;
        // Cancel 按钮
        int cby = cy + h - 22;
        if (mx >= cx + 8 && mx <= cx + 58 && my >= cby && my <= cby + 16) {
            showImportDialog = false; importFiles = null; return true;
        }
        // 点击对话框外部 (Click outside dialog)
        if (mx < cx || mx > cx + w || my < cy || my > cy + h) {
            showImportDialog = false; importFiles = null; return true;
        }
        // 滚动条拖动 (Scrollbar drag)
        if (fileCount > 0) {
            int listY2 = cy + 28, sbX2 = cx + w - 14;
            int maxScroll2 = Math.max(0, fileCount - visRows);
            if (maxScroll2 > 0) {
                int sbH2 = visRows * 18;
                float thumbY2 = listY2 + (float) importScrollOff / maxScroll2 * (sbH2 - 12);
                if (mx >= sbX2 && mx <= sbX2 + 8 && my >= (int) thumbY2 && my <= (int) thumbY2 + 12) {
                    ed.scrollingImport = true;
                    ed.scrollDragStartY = (float) my;
                    ed.scrollDragStartOff = importScrollOff;
                    return true;
                }
            }
        }
        // 文件列表点击（留出滚动条区域） (File list click, leaving room for scrollbar)
        if (fileCount > 0) {
            int endIdx = Math.min(fileCount, importScrollOff + visRows);
            for (int i = importScrollOff; i < endIdx; i++) {
                int ry = cy + 28 + (i - importScrollOff) * 18;
                if (mx >= cx + 4 && mx <= cx + w - 20 && my >= ry && my <= ry + 16) {
                    // 文件系统语义：新增节点加入（服务端权威落地）；反馈走动作栏，
                    // 对话框统一关闭（失败提示仍显示 3s）。
                    // File-system semantics: additive nodes (server-authoritative landing);
                    // feedback rides the action bar and the dialog closes uniformly (failure
                    // hints still show for 3 s).
                    ed.files.importFile(importFiles.get(i));
                    showImportDialog = false; importFiles = null; return true;
                }
            }
        }
        return true;
    }
        return false;
    }

    /** 6f 拆出：原 mouseClicked 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f）。
     *  6f extraction: a verbatim inline block of the former mouseClicked. */
    boolean tryExportDialogClick(double mx, double my, int btn) {
    // ── 导出对话框处理 (Export dialog handling) ──
    if (showExportDialog && btn == 0) {
        int w = 280, h = 80;
        int cx = (ed.host.asScreen().width - w) / 2, cy = (ed.host.asScreen().height - h) / 2;
        // Save 按钮 (Save button)
        if (mx >= cx + w - 60 && mx <= cx + w - 10 && my >= cy + 24 && my <= cy + 44) {
            if (exportNameEdit != null) {
                String name = exportNameEdit.getValue().trim();
                if (!name.isEmpty()) ed.files.performExport(name);
            }
            showExportDialog = false; exportNameEdit = null; return true;
        }
        // Cancel 按钮
        if (mx >= cx + 8 && mx <= cx + 58 && my >= cy + 50 && my <= cy + 68) {
            showExportDialog = false; exportNameEdit = null; return true;
        }
        // 点击对话框外部 → 关闭 (Click outside dialog → close)
        if (mx < cx || mx > cx + w || my < cy || my > cy + h) {
            showExportDialog = false; exportNameEdit = null; return true;
        }
        if (exportNameEdit != null) { exportNameEdit.mouseClicked(mx, my, btn); }
        return true;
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
        int py = Math.max(4, (ed.host.asScreen().height - ph) / 2);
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

    /** 6f 后半拆出：原 mouseMoved 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f 后半）。
     *  6f second-half extraction: a verbatim inline block of the former mouseMoved. */
    boolean handleImportScrollbarDrag(double my) {
        if (!ed.scrollingImport) return false;
        int fileCount = importFiles != null ? importFiles.size() : 0;
        int visRows = 8;
        int maxScroll = Math.max(0, fileCount - visRows);
        float sbH = visRows * 18;
        float thumbH = 12;
        float delta = (float) (my - ed.scrollDragStartY) / (sbH - thumbH);
        int newOff = ed.scrollDragStartOff + Math.round(delta * maxScroll);
        if (newOff < 0) newOff = 0;
        if (newOff > maxScroll) newOff = maxScroll;
        importScrollOff = newOff;
        return true;
    }

    /** 6f 后半拆出：原 keyPressed 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f 后半）。
     *  调用点保留 showExportDialog 守卫并**直返本方法结果**——EditBox 委托的 false 不得
     *  继续下探到后续键处理器（原语义）。
     *  6f second-half extraction: a verbatim inline block of the former keyPressed.
     *  The caller keeps the showExportDialog guard and returns this method's result
     *  directly — a false from the EditBox delegation must NOT fall through to the
     *  later handlers (original semantics). */
    boolean exportDialogKey(int key, int sc, int mod) {
        if (key == 256) { showExportDialog = false; exportNameEdit = null; return true; } // Esc (退出)
        if (key == 257 && exportNameEdit != null) { // Enter (确认)
            String name = exportNameEdit.getValue().trim();
            if (!name.isEmpty()) ed.files.performExport(name);
            showExportDialog = false; exportNameEdit = null; return true;
        }
        if (exportNameEdit != null) return exportNameEdit.keyPressed(key, sc, mod);
        return true;
    }

    /** 「新建图」确认弹窗矩形单源（渲染与命中同用）：{cx, cy, w, h}。
     *  The new-graph confirm popup rect single source (render + hit): {cx, cy, w, h}. */
    private int[] newGraphConfirmRect() {
        int w = 240, h = 92;
        return new int[]{(ed.host.asScreen().width - w) / 2, (ed.host.asScreen().height - h) / 2, w, h};
    }

    /** 「新建图」确认弹窗：防误触清空整图；确认走 {@link GraphFileActions#confirmNewGraph}
     *  （全选删除、批量撤销组可整批恢复）。
     *  The "New Graph" confirm popup; confirm goes through
     *  {@link GraphFileActions#confirmNewGraph} (select-all delete in one undo batch,
     *  restorable). */
    void renderNewGraphConfirm(GuiGraphics g) {
        if (!showNewGraphConfirm) return;
        var mc = Minecraft.getInstance();
        int[] r = newGraphConfirmRect();
        int cx = r[0], cy = r[1], w = r[2], h = r[3];
        g.fill(cx, cy, cx + w, cy + h, NodeRenderer.withAlpha(EditorTheme.get().panelBg(), 0xEE));
        g.renderOutline(cx, cy, w, h, EditorTheme.get().sysBorder());
        g.drawString(mc.font, "§l" + I18n.get("gui.create_schematic_compute.sidebar.new_graph"), cx + 8, cy + 8, 0xFFFFCC88, false);
        g.drawString(mc.font, I18n.get("gui.create_schematic_compute.files_new_graph_confirm"), cx + 8, cy + 26, 0xFFCCCCCC, false);
        // 确认 / confirm（矩形与命中同源推导 / rect derived from the same source as hit-testing）
        int by = cy + h - 26;
        g.fill(cx + 8, by, cx + 68, by + 18, 0xFF3A5A2A);
        g.renderOutline(cx + 8, by, 60, 18, 0xFF6A8A4A);
        g.drawString(mc.font, "§a" + I18n.get("gui.create_schematic_compute.confirm"), cx + 18, by + 4, 0xFFFFFFFF, false);
        // 取消 / cancel
        g.fill(cx + w - 68, by, cx + w - 8, by + 18, 0xFF4A3030);
        g.renderOutline(cx + w - 68, by, 60, 18, 0xFF8B5333);
        g.drawString(mc.font, "§c" + I18n.get("gui.create_schematic_compute.cancel"), cx + w - 58, by + 4, 0xFFFFFFFF, false);
    }

    /** 「新建图」确认弹窗点击：确认 / 取消 / 点外取消（模态：面板内其余点击也吞）。
     *  New-graph confirm clicks: confirm / cancel / outside-cancel (modal: in-popup clicks
     *  are consumed too). */
    boolean tryNewGraphConfirmClick(double mx, double my, int btn) {
        if (!showNewGraphConfirm || btn != 0) return false;
        int[] r = newGraphConfirmRect();
        int cx = r[0], cy = r[1], w = r[2], h = r[3];
        int by = cy + h - 26;
        if (mx >= cx + 8 && mx <= cx + 68 && my >= by && my <= by + 18) { ed.files.confirmNewGraph(); return true; }
        if (mx >= cx + w - 68 && mx <= cx + w - 8 && my >= by && my <= by + 18) { showNewGraphConfirm = false; return true; }
        if (mx < cx || mx > cx + w || my < cy || my > cy + h) { showNewGraphConfirm = false; return true; }
        return true;
    }

    /** 「新建图」确认弹窗键盘：Enter 确认、Esc 取消、其余键模态吞掉。
     *  New-graph confirm keys: Enter confirms, Esc cancels, the rest swallowed (modal). */
    boolean newGraphConfirmKey(int key) {
        if (!showNewGraphConfirm) return false;
        if (key == 257) { ed.files.confirmNewGraph(); return true; } // Enter 确认 / Enter confirms
        if (key == 256) { showNewGraphConfirm = false; return true; } // Esc 取消 / Esc cancels
        return true;
    }

    /** 6f 后半拆出：原 keyPressed 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f 后半）。
     *  6f second-half extraction: a verbatim inline block of the former keyPressed. */
    boolean tryImportDialogKey(int key) {
        if (!showImportDialog) return false;
        if (key == 256) { showImportDialog = false; importFiles = null; return true; } // Esc (退出)
        return true;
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

    /** 获取封装节点导出目录的默认路径。 / Get the default export directory path for encapsulation nodes.
     *  @return 导出路径（create_schematic_compute/exports/ 目录） */
    static Path getExportPath() {
        return Minecraft.getInstance().gameDirectory.toPath()
            .resolve("create_schematic_compute").resolve("exports").resolve("encap_export.nbt");
    }

    /** 将封装节点导出为 NBT 文件。自动跳过重名文件（追加序号），导出时移除调试节点。
     *  Export an encapsulation node as an NBT file. Auto-renames to avoid overwrites, strips debug nodes.
     *  @param node 待导出的封装节点 / the encapsulation node to export
     *  @param name 导出文件名（不含 .nbt 后缀）/ export filename (without .nbt extension) */
    private void exportEncapNode(GraphNode node, String name) {
        if (node.type != NodeType.ENCAPSULATION) return;
        name = GraphEditor.sanitizeFileName(name);
        if (name.isEmpty()) {
            importFeedbackUntil = System.currentTimeMillis() + 3000;
            ed.saveFeedbackText = "§c" + I18n.get("gui.create_schematic_compute.encap_export_failed");
            return;
        }
        try {
            var level = Minecraft.getInstance().level;
            if (level == null) return;
            Path dir = getExportPath().getParent();
            Files.createDirectories(dir);
            // 同名文件自动追加序号，避免覆盖 (Auto-append sequence number to same-name files to avoid overwrites)
            Path file = dir.resolve(name + ".nbt");
            String finalName = name;
            if (Files.exists(file)) {
                for (int n = 2; n < 1000; n++) {
                    Path alt = dir.resolve(name + "_" + n + ".nbt");
                    if (!Files.exists(alt)) { file = alt; finalName = name + "_" + n; break; }
                }
            }
            // 克隆节点并从子图移除调试节点（导出时跳过调试节点）
            // Clone node and remove debug nodes from sub-graph (skip debug nodes on export)
            GraphNode exportCopy = node.shallowCopyWithNewId(node.id);
            if (exportCopy.subGraph != null) {
                exportCopy.subGraph.nodes.removeIf(n -> n.type.isDebug());
                exportCopy.subGraph.connections.removeIf(c ->
                    exportCopy.subGraph.findNode(c.fromId) == null
                    || exportCopy.subGraph.findNode(c.toId) == null);
                exportCopy.subGraph.rebuildNodeMap();
            }
            CompoundTag tag = exportCopy.save(level.registryAccess());
            NbtIo.writeCompressed(tag, file);
            importFeedbackUntil = System.currentTimeMillis() + 3000;
            ed.saveFeedbackText = "§a" + I18n.get("gui.create_schematic_compute.encap_exported") + ": " + finalName;
        } catch (Exception e) {
            // 含 InvalidPathException（文件名非法字符）——一律反馈，不崩游戏
            importFeedbackUntil = System.currentTimeMillis() + 3000;
            ed.saveFeedbackText = "§c" + e.getMessage();
        }
    }

    /** 从 NBT 文件导入封装节点，分配新 ID 并加入当前图。
     *  Import an encapsulation node from an NBT file, assign new ID and add to the current graph.
     *  @param file 包含封装节点的 .nbt 文件路径 / path to the .nbt file containing the encapsulation node */
    private void importEncapNode(Path file) {
        try {
            var level = Minecraft.getInstance().level;
            if (level == null) return;
            CompoundTag tag = NbtIo.readCompressed(file, NbtAccounter.create(2 * 1024 * 1024));
            GraphNode imported = GraphNode.load(tag, level.registryAccess());
            // 分配到当前图中，分配新 ID (Assign to current graph with a new ID)
            var g = ed.getGraph();
            imported.id = g.nextNodeId++;
            imported.x = 100; imported.y = 100; // 默认位置 (Default position)
            imported.expanded = false;
            g.nodes.add(imported);
            ed.selectedNode = imported;
            ed.selectedNodes.clear();
            ed.selectedNodes.add(imported);
            importFeedbackUntil = System.currentTimeMillis() + 3000;
            ed.saveFeedbackText = I18n.get("gui.create_schematic_compute.encap_imported");
        } catch (Exception e) {
            importFeedbackUntil = System.currentTimeMillis() + 3000;
            ed.saveFeedbackText = "§c" + I18n.get("gui.create_schematic_compute.encap_import_failed");
        }
    }

}
