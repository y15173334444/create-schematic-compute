package io.github.y15173334444.create_schematic_compute.blocks;

import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import io.github.y15173334444.create_schematic_compute.client.GeometryConstants;
import io.github.y15173334444.create_schematic_compute.client.MonitorScreenGeometry;
import io.github.y15173334444.create_schematic_compute.client.editor.DisplayToolsSource;
import io.github.y15173334444.create_schematic_compute.graph.*;
import io.github.y15173334444.create_schematic_compute.network.BlueprintTogglePacket;
import io.github.y15173334444.create_schematic_compute.network.MonitorSettingsPacket;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.github.y15173334444.create_schematic_compute.client.GeometryConstants.*;
import io.github.y15173334444.create_schematic_compute.client.editor.AbstractGraphScreen;
import io.github.y15173334444.create_schematic_compute.client.editor.GraphEditor;
import io.github.y15173334444.create_schematic_compute.client.editor.MonitorDisplayEditor;
import io.github.y15173334444.create_schematic_compute.client.editor.NodeRenderer;

public class MonitorScreen extends AbstractGraphScreen implements MonitorDisplayEditor.Host {

    // ── 显示编辑 GUI（已拆分，docs/gui-decomposition-plan.md 步骤 2）──
    // Display-layout editor GUI (split out, roadmap step 2): MonitorScreen owns only the
    // node-graph mode and delegates here while display mode is active. Display-mode state,
    // layer panel, settings panel, presence reporting and input routing live in the editor.
    private final MonitorDisplayEditor displayEditor = new MonitorDisplayEditor(this);

    /** 侧栏「屏幕设置」页与「方块」页 HUD 直控的数据缝：只读方块实体，提交一律走
     *  MonitorSettingsPacket（服务端权威，本端不做乐观改写——与原设置弹窗同一契约）。
     *  The data seam for the sidebar's Screen Settings page and the Block page's HUD toggle:
     *  it only reads the block entity and always submits through MonitorSettingsPacket
     *  (server-authoritative, no optimistic local write — the old settings panel's contract). */
    private final DisplayToolsSource displaySource = new DisplayToolsSource() {
        @Override public MonitorScreenGeometry screenGeometry() {
            MonitorBlockEntity be = getBE();
            return be != null ? MonitorScreenGeometry.of(be) : MonitorScreenGeometry.DEFAULT;
        }

        @Override public void applyScreenGeometry(MonitorScreenGeometry g) {
            if (getBE() == null) return;
            PacketDistributor.sendToServer(new MonitorSettingsPacket(blockPos,
                g.width(), g.length(), g.x(), g.y(), g.z(), g.roll(), g.pitch(), g.yaw(),
                getBE().isHudMode(), g.virtualImageScale()));
        }

        @Override public boolean hudMode() {
            MonitorBlockEntity be = getBE();
            return be != null && be.isHudMode();
        }

        @Override public void toggleHudMode() {
            // 模式开关立即生效：带上服务端当前已应用的其余值（不做隐式提交）。
            // The mode switch ships at once, carrying the server's other applied values
            // (no implicit commit of anything else).
            MonitorBlockEntity be = getBE();
            if (be == null) return;
            PacketDistributor.sendToServer(new MonitorSettingsPacket(blockPos,
                be.getScreenWidth(), be.getScreenLength(), be.getScreenX(), be.getScreenY(), be.getScreenZ(),
                be.getScreenRoll(), be.getScreenPitch(), be.getScreenYaw(),
                !be.isHudMode(), be.getVirtualImageScale()));
        }

        @Override public void previewScreenSize(float width, float length) {
            displayEditor.setScreenPreview(width, length);
        }

        @Override public net.minecraft.world.level.block.state.BlockState previewState() {
            MonitorBlockEntity be = getBE();
            return be != null ? be.getBlockState() : null;
        }

        // ── 模式与图层：状态与拖拽都归显示编辑器，这里只转发。
        // Mode and layers: the display editor owns the state and the drags; these only forward.

        @Override public boolean displayModeActive() { return displayEditor.active(); }

        @Override public void enterDisplayMode() { displayEditor.enterDisplayMode(); }

        @Override public void leaveDisplayMode() { displayEditor.leaveDisplayMode(); }

        @Override public int layerCount() { return displayEditor.layerCount(); }

        @Override public void renderLayers(GuiGraphics g, int x, int y, int width, int height,
                                           double mx, double my) {
            displayEditor.renderLayers(g, x, y, width, height, mx, my);
        }

        @Override public boolean layersClick(double mx, double my, int button) {
            return displayEditor.layersClick(mx, my, button);
        }

        @Override public boolean layersDrag(double my) { return displayEditor.layersDrag(my); }

        @Override public boolean layersRelease() { return displayEditor.layersRelease(); }

        @Override public void layersScroll(double dy) { displayEditor.layersScroll(dy); }

        @Override public boolean cancelLayerDrag() { return displayEditor.cancelLayerDrag(); }

        @Override public int selectedLayerId() { return displayEditor.selectedLayerId(); }

        @Override public boolean layerLocked(int nodeId) { return displayEditor.layerLocked(nodeId); }

        @Override public float layerScale(int nodeId) { return displayEditor.layerScale(nodeId); }

        @Override public float layerRotation(int nodeId) { return displayEditor.layerRotation(nodeId); }

        @Override public void setLayerScaleRotation(int nodeId, Float scale, Float rotation, boolean ship) {
            displayEditor.setLayerScaleRotation(nodeId, scale, rotation, ship);
        }
    };

    /** 画布输入接管：显示布局模式激活时交给显示编辑器；其余时候宿主答 null（图画布照常）。
     *  The canvas-input takeover: the display editor takes it while display-layout mode is
     *  active; otherwise the host answers null and the graph canvas behaves as usual. */
    private final GraphEditor.CanvasInput displayCanvas = new GraphEditor.CanvasInput() {
        @Override public boolean click(double mx, double my, int button) {
            return displayEditor.handleClick(mx, my, button);
        }

        @Override public boolean key(int key, int scanCode, int modifiers) {
            return displayEditor.handleCanvasKey(key, scanCode, modifiers);
        }

        @Override public boolean charTyped(char ch, int modifiers) {
            return displayEditor.handleCanvasChar(ch, modifiers);
        }
    };

    /** 像素编辑器转移时跳过离开协作会话（委托显示编辑器，消费一次即复位）。
     *  Skip leaving the collab session during pixel-editor transfer (delegated). */
    @Override protected boolean skipLeaveOnClose() { return displayEditor.consumeSkipLeave(); }

    // ── Double-click tracking ──
    private long lastClickTime = 0;
    private int lastClickNodeId = -1;

    public MonitorScreen(BlockPos pos) {
        super(Component.translatable("container." + SchematicCompute.MOD_ID + ".monitor"), pos);
        // 设置面板的 EditBox 由 MonitorDisplayEditor 持有（打开面板时装载数值，settingsInited 标志）
        // Settings EditBoxes live in MonitorDisplayEditor (values load when the panel opens).

        // values + display + debug（见 BlockNodeAllowances.MONITOR）
        // values + display + debug (see BlockNodeAllowances.MONITOR)
        setNodeAllowance(BlockNodeAllowances.MONITOR);
    }

    // ══════ MonitorDisplayEditor.Host 实现（屏幕侧最小接口）══════
    // Host implementation exposing the screen surface to the display editor.

    @Override public int screenWidth() { return width; }
    @Override public int screenHeight() { return height; }
    @Override public MonitorBlockEntity be() { return getBE(); }
    @Override public GraphEditor editor() { return editor; }
    @Override public BlockPos blockPos() { return blockPos; }
    @Override public void sendOp(GraphOp op) { MonitorScreen.super.sendOp(op); }
    @Override public UUID playerUUID() { return getPlayerUUID(); }

    @Override public void openPixelEditor(GraphNode node) { openPixelEditorImpl(node); }

    /** 像素编辑器的实际打开逻辑（与 Host 接口方法解耦）/ the real pixel-editor opener. */
    private void openPixelEditorImpl(GraphNode node) { openPixelEditorImplBody(node); }

    /** 右侧栏带全息显示器的方块机制行与「屏幕设置」页。
     *  The right rail carries the monitor's block-mechanic rows and the Screen Settings page. */
    @Override public boolean supportsDisplayTools() { return true; }
    @Override public DisplayToolsSource displayToolsSource() { return displaySource; }
    /** 画布接管只在显示布局模式下生效。 / The canvas takeover is live in display-layout mode only.
     *  @return 接管对象或 null / the takeover, or null */
    @Override public GraphEditor.CanvasInput canvasInput() {
        return displayEditor.active() ? displayCanvas : null;
    }
    /** 显示布局模式下没有节点画布可测，性能测试的「开始」置灰。
     *  Display-layout mode has no node canvas to measure, so the perf test's Start greys out.
     *  @return 是否可开始 / whether a test may start */
    @Override public boolean canStartPerfTest() { return !displayEditor.active(); }

    @Override protected MonitorBlockEntity getBE() {
        if (minecraft != null && minecraft.level != null) {
            if (minecraft.level.getBlockEntity(blockPos) instanceof MonitorBlockEntity be) return be;
        }
        return null;
    }
    @Override protected boolean isBlockEntityValid() {
        return minecraft != null && minecraft.level != null
            && minecraft.level.getBlockEntity(blockPos) instanceof MonitorBlockEntity;
    }
    // ── GraphEditor.Host ──
    @Override public NodeGraph getGraph() { MonitorBlockEntity be = getBE(); return be != null ? be.getNodeGraph() : new NodeGraph(); }
    @Override public boolean isRunning() { MonitorBlockEntity be = getBE(); return be != null && be.isRunning(); }
    @Override public Map<Integer, Boolean> getFlipflopStates() { MonitorBlockEntity be = getBE(); return be != null ? be.getFlipflopStates() : null; }
    @Override public io.github.y15173334444.create_schematic_compute.graph.EvalSnapshot getCachedEvalSnapshot() {
        MonitorBlockEntity be = getBE();
        return be != null ? be.getCachedEvalSnapshot() : null;
    }
    @Override public Screen asScreen() { return this; }

    @Override
    public void toggleRunning(boolean start) {
        MonitorBlockEntity be = getBE();
        if (be != null) { be.setRunning(start); PacketDistributor.sendToServer(new BlueprintTogglePacket(be.getBlockPos(), start)); }
    }

    // ── Display toggle button (graph editor mode) ──
    @Override
    protected void renderGraphCanvas(GuiGraphics g, int mx, int my, float pt) {
        // 运镜版性能测试运行中：只画图编辑器本体——显示模式切换键 / 设置面板 / 取色器一律
        // 不画（录屏只留顶部 HUD；宿主 UI 不进 canvas 样本）。
        // While the cinematic perf test runs only the graph editor itself is drawn — the
        // display-mode toggle / settings panel / colour picker are skipped (the recording keeps
        // only the top HUD; host UI must not enter the canvas samples).
        if (isPerfTestRunning()) {
            editor.renderBg(g, mx, my);
            return;
        }
        if (displayEditor.active()) {
            displayEditor.render(g, mx, my);
        } else {
            editor.renderBg(g, mx, my);
            renderDisplayToggleButton(g);
        }
        // Settings panel overlay（显示模式与节点图模式都要画）/ settings overlay
        displayEditor.renderSettingsOverlay(g, mx, my);
        // Color picker — always on top of everything
        if (editor.colorPicker.isVisible()) {
            editor.colorPicker.render(g, mx, my);
        }
    }

    private void renderDisplayToggleButton(GuiGraphics g) {
        var mc = Minecraft.getInstance();
        int btnX = width - 76, btnY = GraphEditor.TOP_BAR_H + 2, btnW = 60, btnH = 18;
        g.fill(btnX, btnY, btnX + btnW, btnY + btnH, 0xFF3A3832);
        g.renderOutline(btnX, btnY, btnW, btnH, NodeRenderer.CSB());
        g.renderOutline(btnX + 1, btnY + 1, btnW - 2, btnH - 2, NodeRenderer.PBG());
        g.drawString(Minecraft.getInstance().font, I18n.get("gui.create_schematic_compute.monitor.display"), btnX + 6, btnY + 4, 0xFFFFFFFF, false);
    }

    // ── Pixel editor (独立 Screen / standalone PixelEditorScreen, v1.2.6+) ──

    /** 双击 IMAGE/IMAGE_SEQUENCE 节点 → 打开独立像素编辑器 Screen（绘画软件式 UI）。
     *  转移前置位 pixelEditorTransfer：本屏 onClose 跳过离开协作会话（像素编辑器屏
     *  不 join/leave，会话保持不断开）；关闭像素编辑器后重建本屏时再正常 join（幂等）。
     *  Double-click an IMAGE/IMAGE_SEQUENCE node → open the standalone pixel editor.
     *  Sets pixelEditorTransfer so this screen's onClose skips leaving the collab
     *  session (the pixel-editor screen never joins/leaves; membership must survive);
     *  the rebuilt MonitorScreen re-joins idempotently. */
    @net.neoforged.api.distmarker.OnlyIn(net.neoforged.api.distmarker.Dist.CLIENT)
    private void openPixelEditorImplBody(GraphNode node) {
        if (node.type != NodeType.IMAGE && node.type != NodeType.IMAGE_SEQUENCE) return;
        // 入口软锁：被他人选中/编辑（占用框在显示）即拒绝打开——双击检测不经 GraphEditor
        // 的命中拒绝路径，必须在入口自拦。
        // Entry soft lock: refuse when another player has the node selected/edited (the lock
        // frame is showing) — the double-click detection bypasses GraphEditor's hit-rejection
        // path, so the entry must gate itself.
        if (editor.isNodeLockedByOther(node.id, editor.ownerNodeId())) return;
        displayEditor.markPixelEditorTransfer();
        Minecraft.getInstance().setScreen(new io.github.y15173334444.create_schematic_compute.client.PixelEditorScreen(
            blockPos, node, computePixelEditorReturn(), editor.ownerNodeId()));
    }

    /** 像素编辑器关闭后要恢复的界面：便携终端包装内 → 重建包装（内部换成新 MonitorScreen，
     *  关闭后仍回到终端）；否则直接回到新 MonitorScreen（重新 join 会话，幂等）。
     *  The screen to restore after the pixel editor closes: inside the portable-terminal
     *  wrapper → rebuild the wrapper around a fresh MonitorScreen (still returns to the
     *  terminal); otherwise a fresh MonitorScreen (re-joins the session, idempotent). */
    private Screen computePixelEditorReturn() {
        var mc = Minecraft.getInstance();
        if (mc.screen instanceof io.github.y15173334444.create_schematic_compute.client.PortableTerminalScreen.HostWrapper w
            && w.getInnerScreen() == this
            && w.getTerminalScreen() instanceof io.github.y15173334444.create_schematic_compute.client.PortableTerminalScreen pts) {
            return pts.wrapForEditing(new MonitorScreen(blockPos));
        }
        return new MonitorScreen(blockPos);
    }

    /** 显示区拖拽是否进行中（整图同步守卫用）。 */
    @Override public boolean isDisplayDragInProgress() { return displayEditor.displayDragInProgress(); }

    /** 存在包编辑模式：显示布局模式下为 1。 */
    @Override public int getPresenceMode() { return displayEditor.presenceMode(); }
    /** 显示布局模式下的光标屏幕 X；节点图模式返回 -1 走图光标。 */
    @Override public float getPresenceCursorX() { return displayEditor.presenceCursorX(); }
    /** 显示布局模式下的光标屏幕 Y；节点图模式返回 -1 走图光标。 */
    @Override public float getPresenceCursorY() { return displayEditor.presenceCursorY(); }
    /** 显示布局编辑器中正在拖拽的节点 id。 */
    @Override public int getPresenceDraggedNodeId() { return displayEditor.presenceDraggedNodeId(); }
    /** 显示布局编辑器中当前选中的元素节点 id（锁跟随选择）。 */
    @Override public int getPresenceSelectedNodeId() { return displayEditor.presenceSelectedNodeId(); }

    @Override
    protected boolean handleMouseClicked(double mx, double my, int btn) {
        // 性能测试运行中：输入锁统一走基类（Esc=取消、其余吞掉），子类浮层/面板不得绕锁
        // ——否则测中还能切显示模式/开面板，测量几何被换掉。
        // While a perf test runs the base class owns the input lock (Esc cancels, everything
        // else is swallowed); subclass overlays/panels must not bypass it — otherwise a click
        // could still switch display mode / open a panel and swap the measured geometry.
        if (isPerfTestRunning()) return super.mouseClicked(mx, my, btn);
        // Color picker: only handle if click is inside picker; otherwise let the graph editor use it
        if (editor.colorPicker.isVisible()) {
            if (editor.colorPicker.contains((int)mx, (int)my)) {
                return editor.colorPicker.mouseClicked(mx, my, btn);
            }
            // Delegate to GraphEditor first — comment color popup / theme panel may need the picker
            if (editor.mouseClicked(mx, my, btn)) return true;
            // If GraphEditor didn't handle it, close picker on outside click
            editor.colorPicker.close();
            return true;
        }
        // 设置面板优先（与拆分前一致，与模式无关）：面板在离开显示模式后并不关闭，
        // 节点图模式下它仍然渲染，点击必须先归它，否则关闭/保存按钮与输入框不可点。
        // Settings panel takes priority (as before the split, regardless of mode): the panel
        // stays open after leaving display mode and still renders in graph mode, so its
        // clicks must come first or the close/save buttons and EditBoxes are unreachable.
        if (displayEditor.settingsOpen()) {
            return displayEditor.handleSettingsClick(mx, my, btn);
        }
        if (displayEditor.active()) {
            // 显示布局模式走图编辑器同一条守卫链：侧栏、图名框失焦、命名对话框、书签面板
            // 先过，轮到画布时经宿主接管（canvasInput）交给显示编辑器。
            // Display-layout mode rides GraphEditor's own guard chain: the sidebar, the
            // graph-name blur, the name dialog and the bookmarks panel run first, and the
            // canvas turn reaches the display editor through the canvas-input takeover.
            return editor.mouseClicked(mx, my, btn);
        }
        // Graph editor mode: check display toggle button first
        if (btn == 0 && mx >= width - 76 && mx <= width - 16
            && my >= GraphEditor.TOP_BAR_H + 2 && my <= GraphEditor.TOP_BAR_H + 20) {
            displayEditor.setActive(true);
            return true;
        }
        // Double-click IMAGE/IMAGE_SEQUENCE node → open pixel editor
        // (exclude expand-indicator area to avoid conflict with expand toggle)
        if (btn == 0 && getBE() != null) {
            long now = System.currentTimeMillis();
            GraphNode clicked = null;
            float hitSx = 0, hitSy = 0;
            for (var n : getBE().getNodeGraph().nodes) {
                if (n.type != NodeType.IMAGE && n.type != NodeType.IMAGE_SEQUENCE) continue;
                float sx = editor.c2sX(n.x), sy = editor.c2sY(n.y);
                float sw = GraphEditor.NW * editor.zoom, nh = (GraphEditor.HH + GraphEditor.PH * (n.inputs() + n.outputs())) * editor.zoom + 4;
                if (mx >= sx && mx <= sx + sw && my >= sy && my <= sy + nh) { clicked = n; hitSx = sx; hitSy = sy; break; }
            }
            if (clicked != null) {
                // Check if click is on expand indicator (top-right corner of node)
                float ix = hitSx + (GraphEditor.NW - 22) * editor.zoom;
                float iy = hitSy + 2 * editor.zoom;
                float is = 12 * editor.zoom;
                boolean onExpand = mx >= ix && mx <= ix + is && my >= iy && my <= iy + is;
                if (!onExpand && clicked.id == lastClickNodeId && now - lastClickTime < 400) {
                    openPixelEditor(clicked); lastClickNodeId = -1; return true;
                }
                if (!onExpand) { lastClickTime = now; lastClickNodeId = clicked.id; }
                else { lastClickNodeId = -1; }
            } else {
                lastClickNodeId = -1;
            }
        }
        return editor.mouseClicked(mx, my, btn) || super.handleMouseClicked(mx, my, btn);
    }

    @Override
    protected void handleMouseMoved(double mx, double my) {
        if (isPerfTestRunning()) { super.mouseMoved(mx, my); return; }
        if (displayEditor.active()) {
            // 前置段（书签拖排、菜单滚动条、文件页拖动）归图编辑器，再记显示光标与元素拖拽。
            // The leading stages (bookmark reorder, menu scrollbar, Files-page drags) belong
            // to the graph editor; then the display cursor and element drag follow.
            editor.mouseMoved(mx, my);
            displayEditor.handleMouseMoved(mx, my);
            return;
        }
        editor.mouseMoved(mx, my);
    }

    @Override
    protected boolean handleMouseDragged(double mx, double my, int btn, double dx, double dy) {
        if (isPerfTestRunning()) return super.mouseDragged(mx, my, btn, dx, dy);
        if (editor.colorPicker.isVisible() && editor.colorPicker.contains((int)mx, (int)my))
            return editor.colorPicker.mouseDragged(mx, my, btn, dx, dy);
        if (displayEditor.active()) {
            // 侧栏页的滑块与滚动条先消费，没被消费的拖动才是画布上的元素拖拽。
            // The sidebar pages' sliders and scrollbars consume first; an unconsumed drag
            // is an element drag on the canvas.
            return editor.mouseDragged(mx, my, btn, dx, dy) || displayEditor.handleMouseDragged(mx, my);
        }
        return editor.mouseDragged(mx, my, btn, dx, dy) || super.handleMouseDragged(mx, my, btn, dx, dy);
    }

    @Override
    protected boolean handleMouseReleased(double mx, double my, int btn) {
        if (isPerfTestRunning()) return super.mouseReleased(mx, my, btn);
        if (editor.colorPicker.isVisible() && editor.colorPicker.contains((int)mx, (int)my)) {
            editor.colorPicker.mouseReleased(mx, my, btn); return true;
        }
        if (displayEditor.active()) {
            // 先收侧栏页的拖动（滑块松手即提交），再收元素拖拽。
            // The sidebar pages' drags end first (a released slider commits), then the element drag.
            editor.mouseReleased(mx, my, btn);
            return displayEditor.handleMouseReleased(mx, my);
        }
        editor.mouseReleased(mx, my, btn);
        return super.handleMouseReleased(mx, my, btn);
    }

    @Override
    protected boolean handleMouseScrolled(double mx, double my, double sx, double sy) {
        if (isPerfTestRunning()) return super.mouseScrolled(mx, my, sx, sy);
        if (editor.colorPicker.isVisible() && editor.colorPicker.mouseScrolled(mx, my, sy)) return true;
        if (displayEditor.active()) {
            return displayEditor.handleMouseScrolled(mx, my, sy);
        }
        return editor.mouseScrolled(mx, my, sx, sy);
    }

    /** 关界面前钩子：只提交尚未同步的局部编辑（EditBox/busBox/频段改名/
     *  进行中的显示区拖拽），全部走定向 op——不再全量上传整图。全量上传会用本客户端
     *  旧快照覆盖服务端图，冲掉其他玩家期间并发的编辑；图数据本身早已由各定向 op
     *  实时同步，服务端才是最新真相。设置面板保持显式 Apply 提交契约（ESC/× 为放弃）。
     *  Pre-close hook: commit only unsynced in-progress edits (EditBox / busBox /
     *  band renames / active display drag) via targeted ops — no whole-graph upload,
     *  which would overwrite the server graph with this client's stale snapshot and
     *  clobber other players' concurrent edits; the graph is already kept in sync live
     *  by targeted ops, so the server holds the truth. The settings panel keeps its
     *  explicit-Apply contract (ESC/× discards). */
    @Override protected void preClose() {
        if (getBE() == null) return;
        // 图编辑区的未提交输入（聚焦 EditBox、TAB 切焦点遗留文本、busBox、频段改名）
        // Pending graph-editor inputs (focused EditBox, text left by TAB focus move, busBox, band renames)
        editor.commitPendingEditsForClose();
        // 显示模式：进行中的拖拽等不到 mouseReleased → 补发最终 op
        // Display mode: an in-progress drag never gets mouseReleased → flush the final op
        if (displayEditor.active()) displayEditor.preClose();
    }
}
