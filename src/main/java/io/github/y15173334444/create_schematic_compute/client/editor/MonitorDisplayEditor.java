package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.ArPanelCursor;
import io.github.y15173334444.create_schematic_compute.client.GeometryConstants;
import io.github.y15173334444.create_schematic_compute.client.MonitorLayers;
import io.github.y15173334444.create_schematic_compute.graph.EvalSnapshot;
import io.github.y15173334444.create_schematic_compute.graph.ScopedNode;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.GraphOp;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

import java.util.List;
import java.util.UUID;

import static io.github.y15173334444.create_schematic_compute.client.GeometryConstants.*;
import io.github.y15173334444.create_schematic_compute.graph.MonitorBeView;

/**
 * 全息显示器的「显示编辑」GUI / The holographic monitor display-layout editor.
 *
 * <p>自 {@link io.github.y15173334444.create_schematic_compute.blocks.MonitorScreen MonitorScreen} 拆出（docs/gui-decomposition-plan.md 步骤 2）：显示布局模式下的
 * 显示区渲染、元素拖拽、图层状态、协作存在包上报集中在本类；{@code MonitorScreen} 只保留
 * 节点图模式，并在显示模式激活时把画布段的输入转发到本类。界面的其余部分住在图编辑器的
 * 右缘侧栏（docs/monitor-sidebar-tools-plan.md）：显示布局工具段与屏幕设置页都住「方块」
 * 页，图层面板在工具段里，进入/退出显示模式走「方块」页的入口行；本类不再自绘任何 chrome。</p>
 * <p>Split out of {@link io.github.y15173334444.create_schematic_compute.blocks.MonitorScreen MonitorScreen} (roadmap step 2): the display-layout
 * mode's canvas rendering, element dragging, layer state and presence reporting live here;
 * {@code MonitorScreen} keeps the node-graph mode and forwards the canvas-stage input to
 * this class while display mode is active. The rest of the interface lives in the graph
 * editor's right-edge sidebar (docs/monitor-sidebar-tools-plan.md): the tool page and the
 * Screen Settings page are sidebar sections, the layer list sits in the tool page, and the
 * rail item enters and leaves the mode; this class draws no chrome of its own.</p>
 *
 * <p>输入经 {@link GraphEditor.Host#canvasInput()} 的接管进来：图编辑器的守卫链先跑完侧栏列
 * 各守卫，轮到画布时才交给 {@link #handleClick} 与 {@link #handleCanvasKey}。</p>
 * <p>Input arrives through the {@link GraphEditor.Host#canvasInput()} takeover: the graph
 * editor's guard chain runs the sidebar column's guards first and hands over only at the
 * canvas turn ({@link #handleClick} and {@link #handleCanvasKey}).</p>
 */
public final class MonitorDisplayEditor {
    /** 宿主：屏幕侧提供的最小接口 / Host: the minimal screen-side surface. */
    public interface Host {
        int screenWidth();
        int screenHeight();
        MonitorBeView be();
        GraphEditor editor();
        BlockPos blockPos();
        void sendOp(GraphOp op);
        UUID playerUUID();
    }

    private final Host host;
    private final MonitorLayers order = new MonitorLayers();

    NodeGraph root() { return host.be() == null ? null : host.be().getNodeGraph(); }
    List<ScopedNode> drawOrder() { return order.backToFront(root()); }
    /** 图层面板协作对象（拓扑 P7 三分；构造器内装配——依赖已赋值的 host）。 */
    private final MonitorLayerPanel layers;
    /** 显示区画布协作对象（拓扑 P7 三分；构造器内装配——依赖已赋值的 host）。 */
    private final MonitorDisplayCanvas canvas;

    MonitorLayerPanel layers() { return layers; }
    MonitorDisplayCanvas canvas() { return canvas; }

    /** true = 屏幕处于显示布局模式 / the screen is in display-layout mode. */
    private boolean active = false;

    /** 统一 op 出口：经 GraphEditor 的 temp-id 漏斗（host.sendOp 直连传输层会绕过挂起守卫）。
     *  回退分支仅在无编辑器时可达 —— 无编辑器即无编辑会话、也没有临时 id 在途，无挂起可守；
     *  生产宿主（MonitorScreen）始终提供编辑器。
     *  Unified op outlet: through the GraphEditor temp-id funnel (host.sendOp hits the transport
     *  directly and would bypass the pending-id guard). The fallback is reachable only without
     *  an editor — and without an editor there is no editing session and no temp id in flight,
     *  so there is no pending state to guard; the production host (MonitorScreen) always
     *  provides the editor. */
    void sendOp(GraphOp op) {
        var ed = host.editor();
        if (ed != null) ed.sendOp(op);
        else host.sendOp(op);
    }

    /** 面板协作对象取用的宿主接缝 / the host seam, reached by the panel collaborators. */
    Host host() { return host; }

    public MonitorDisplayEditor(Host host) {
        this.host = host;
        this.layers = new MonitorLayerPanel(this);
        this.canvas = new MonitorDisplayCanvas(this);
    }

    // ── 屏幕侧接缝 / screen-side seam ──

    public boolean active() { return active; }
    /** 进入显示布局模式（「方块」页随即换装成工具段）。 / Enters display-layout mode (the
     *  Block page turns into the tools section right away). */
    public void enterDisplayMode() { active = true; }

    /** 退出显示布局模式：落定进行中的元素拖拽、取消图层排序、清空选中，并关掉当前板块；调用方
     *  {@code GraphSidebar.exitDisplayMode()} 随即落回「方块」页，侧栏保持展开。
     *  <p>Leaves display-layout mode: lands an in-progress element drag, cancels a layer
     *  reorder, clears the selection and closes the open section; the caller
     *  {@code GraphSidebar.exitDisplayMode()} then lands back on the Block page with the
     *  sidebar still open.</p> */
    public void leaveDisplayMode() {
        if (draggedDisplayNode != null) {
            shipLayout(draggedDisplayNode);
            draggedDisplayNode = null;
        }
        layers.resetLayerDragState();
        active = false;
        selectedDisplayNode = null;
        host.editor().sidebar.close();
    }

    // ── 图层与选中（工具页经数据缝调用）/ layers and selection (the tool page calls in through the seam) ──

    /** 图里的显示元素个数 / how many display elements the graph holds. */
    public int layerCount() { return layers.count(); }

    /** 在给定矩形内画图层列表 / draws the layer list inside the rect. */
    public void renderLayers(GuiGraphics g, int x, int y, int width, int height, double mx, double my) {
        layers.render(g, mx, my, x, y, width, height);
    }

    /** 图层列表内的点击 / a click inside the layer list. */
    public boolean layersClick(double mx, double my, int button) { return layers.click(mx, my, button); }

    /** 图层列表内的拖动推进 / drag progress inside the layer list. */
    public boolean layersDrag(double my) { return layers.drag(my); }

    /** 图层列表内的拖动收尾。 / Drag end inside the layer list. */
    public boolean layersRelease() {
        boolean consumed = layers.release();
        // 排序收尾时不存在元素拖拽；置空是原松手路径的同款防御。
        // No element drag can coexist with a reorder; clearing it mirrors the old release path.
        if (consumed) draggedDisplayNode = null;
        return consumed;
    }

    /** 图层列表内滚轮 / wheel over the layer list. */
    public void layersScroll(double dy) { layers.scrollBy(dy); }

    /** Esc 取消进行中的图层排序；返回 true = 有拖拽被取消。
     *  Esc cancels an in-progress layer reorder; true when a drag was cancelled. */
    public boolean cancelLayerDrag() { return layers.cancelDrag(); }

    /** 选中组件的图内编号和所属封装，主图或无选中时 owner 为 -1。
     *  The selection is identified by its node ID and owner. Root or no selection uses owner -1. */
    public int selectedLayerId() {
        var layer = liveSelected();
        return layer == null ? -1 : layer.node().id;
    }

    public int selectedLayerOwner() {
        var layer = liveSelected();
        return layer == null ? -1 : layer.ownerNodeId();
    }

    public boolean layerLocked(int owner, int nodeId) {
        return host.editor().presence.isDisplayNodeLocked(nodeId, owner);
    }

    boolean layerLocked(ScopedNode layer) {
        return layerLocked(layer.ownerNodeId(), layer.node().id);
    }

    public float layerScale(int owner, int nodeId) {
        var layer = findLayer(owner, nodeId);
        return layer == null ? 1f : layer.node().displayScale;
    }

    public float layerRotation(int owner, int nodeId) {
        var layer = findLayer(owner, nodeId);
        return layer == null ? 0f : layer.node().displayRotation;
    }

    /** 换选中时仍须把未提交的改动发给原图层。
     *  A pending edit must reach the original layer even after selection changes. */
    public void setLayerScaleRotation(ScopedNode target, Float scale, Float rotation, boolean ship) {
        var layer = liveLayer(target);
        if (layer == null) return;
        GraphNode n = layer.node();
        boolean changed = false;
        if (scale != null && scale != n.displayScale) { n.displayScale = scale; changed = true; }
        if (rotation != null && rotation != n.displayRotation) { n.displayRotation = rotation; changed = true; }
        if (changed) ScopedNode.graph(root(), layer.ownerNodeId()).bumpGeneration();
        if (ship) shipLayout(layer);
    }

    ScopedNode findLayer(int owner, int nodeId) {
        var graph = root();
        if (graph == null || nodeId < 0) return null;
        var node = ScopedNode.find(graph, owner, nodeId);
        return MonitorLayers.isLayer(node) ? new ScopedNode(owner, node) : null;
    }

    /** 回执原地改号，优先跟随原节点；换图后再按作用域重新绑定。
     *  Follow the original object across ID remaps, then rebind by scope after graph replacement. */
    ScopedNode liveLayer(ScopedNode layer) {
        if (layer == null) return null;
        int owner = layer.ownerNodeId(), id = layer.node().id;
        var current = ScopedNode.find(root(), owner, id);
        if (current == layer.node()) return layer;
        if (owner >= 0) {
            for (var candidate : drawOrder()) if (candidate.node() == layer.node()) return candidate;
        }
        return MonitorLayers.isLayer(current) ? new ScopedNode(owner, current) : null;
    }

    ScopedNode liveSelected() {
        selectedDisplayNode = liveLayer(selectedDisplayNode);
        if (draggedDisplayNode != null) {
            var live = liveLayer(draggedDisplayNode);
            draggedDisplayNode = live != null && live.node() == draggedDisplayNode.node() ? live : null;
        }
        return selectedDisplayNode;
    }

    private void shipLayout(ScopedNode layer) {
        var n = layer.node();
        layer = liveLayer(layer);
        if (layer == null || layer.node() != n) return;
        sendOp(GraphOp.setDisplayLayout(
            host.blockPos(), layer.ownerNodeId(), n.id,
            n.layoutX, n.layoutY,
            n.displayScale, n.displayRotation,
            n.moveScale, host.playerUUID()));
    }
    public boolean displayDragInProgress() { return draggedDisplayNode != null || layers.isDragActive(); }
    public int presenceMode() { return active ? 1 : 0; }
    public float presenceCursorX() { return active ? lastDisplayMouseX : -1f; }
    public float presenceCursorY() { return active ? lastDisplayMouseY : -1f; }
    public int presenceDraggedNodeId() { return draggedDisplayNode != null ? draggedDisplayNode.node().id : -1; }
    /** 当前选中元素的节点 id（-1 = 无）—— 经 presence 上报，锁跟随选择而非仅拖动。
     *  The selected element's node id (-1 = none) — reported via presence so the lock
     *  follows the selection, not just the drag. */
    public int presenceSelectedNodeId() { return selectedLayerId(); }

    /** 显示区整帧渲染入口（屏幕 renderGraphCanvas 调用）/ display-area render entry. */
    public void render(GuiGraphics g, int mx, int my) {
        // 显示模式也持续发送存在包（节点图模式的 renderBg 不会在此运行）
        // Keep presence flowing in display mode (the graph-mode renderBg does not run here)
        lastDisplayMouseX = mx;
        lastDisplayMouseY = my;
        var editor = host.editor();
        editor.sendPresenceIfNeeded();
        editor.sampleDragFrame();
        // 先推进独立布局操作，再让组件与软锁框读取同一帧的拖动预览。帧末还原图真值。
        // Advance isolated layout ops first. Components and lock frames share one drag preview.
        var graph = root();
        boolean moving = graph != null && advanceLayoutLerp(graph, System.nanoTime());
        boolean shadowActive = graph != null && editor.dragStream.beginDisplayFrame(graph);
        try {
            canvas.renderDisplayArea(g, mx, my, null, moving || shadowActive);
            renderDisplayPresence(g);
        } finally {
            if (shadowActive) editor.dragStream.endFrame(graph);
        }
        // 显示模式带完整侧栏，画在显示画布之上（图模式里这一步在 editor.renderBg 内）。
        // Display mode carries the full sidebar, drawn above the display canvas (in graph mode
        // this step lives inside editor.renderBg).
        host.editor().sidebar.render(g, mx, my);
    }

    /** 只采集图层交互，图像和求值仍从该板同步的图读取。
     *  Capture layer interaction only. Images and evaluation still come from the replicated graph. */
    public CompoundTag capturePresentation() {
        var tag = new CompoundTag();
        tag.putInt("owner", selectedLayerOwner());
        tag.putInt("selected", presenceSelectedNodeId());
        tag.putInt("drag", presenceDraggedNodeId());
        tag.putFloat("w", pagePreviewW);
        tag.putFloat("h", pagePreviewL);
        var layer = liveSelected();
        if (layer != null) {
            var n = layer.node();
            tag.putFloat("x", n.layoutX);
            tag.putFloat("y", n.layoutY);
            tag.putFloat("scale", n.displayScale);
            tag.putFloat("rotation", n.displayRotation);
        }
        layers.capturePresentation(tag);
        return tag;
    }

    /** 临时位置只应用于绘制数据，不改动旁观者的图节点。
     *  Apply the preview to drawing data without mutating the spectator's graph nodes. */
    public void renderPresentation(CompoundTag tag, GuiGraphics g, int mx, int my) {
        if (!host.editor().spectatorView()) return;
        active = true;
        int owner = tag.contains("owner") ? tag.getInt("owner") : -1;
        selectedDisplayNode = findLayer(owner, tag.getInt("selected"));
        draggedDisplayNode = findLayer(owner, tag.getInt("drag"));
        pagePreviewW = previewSize(tag.getFloat("w"));
        pagePreviewL = previewSize(tag.getFloat("h"));
        layers.restorePresentation(tag);
        canvas.renderDisplayArea(g, mx, my, tag, false);
        host.editor().sidebar.render(g, mx, my);
    }

    private static float previewSize(float v) { return v >= 0.1f && v <= 256 ? v : -1; }

    void previewLayer(CompoundTag tag, java.util.List<DisplayElement> elements) {
        if (selectedDisplayNode == null) return;
        var n = selectedDisplayNode.node();
        float x = tag.getFloat("x"), y = tag.getFloat("y");
        float scale = tag.getFloat("scale"), rotation = tag.getFloat("rotation");
        if (!(x >= 0 && x <= 1 && y >= 0 && y <= 1 && scale > 0 && scale <= 256
                && Math.abs(rotation) <= 36000)) return;
        for (int i = 0; i < elements.size(); i++) {
            var el = elements.get(i);
            if (el.layer().key() != selectedDisplayNode.key()) continue;
            elements.set(i, new DisplayElement(el.layer(), el.type(), el.text(), el.value(), el.pixels(), el.label(),
                x + el.x() - n.layoutX, y + el.y() - n.layoutY,
                scale, rotation + el.rotation() - n.displayRotation, el.color(), el.imgW(), el.imgH()));
            return;
        }
    }

    // ── 输入路由 / input routing ──

    /** 显示模式鼠标点击。返回 true = 已消费。/ display-mode click. */
    public boolean handleClick(double mx, double my, int btn) {
        return canvas.handleDisplayAreaClick(mx, my, btn);
    }

    public void handleMouseMoved(double mx, double my) {
        // 记录最近鼠标屏幕坐标（存在包用）/ track the last mouse position for the presence packet
        lastDisplayMouseX = (float) mx;
        lastDisplayMouseY = (float) my;
        if (draggedDisplayNode != null) canvas.updateDisplayDrag(mx, my);
    }

    public boolean handleMouseDragged(double mx, double my) {
        // 元素拖拽在 mouseDragged 与 mouseMoved 里都要更新：触屏拖动期间只产生 mouseDragged
        // 事件，只挂 mouseMoved 会让触屏的本地渲染冻结、松手才同步。
        // The element drag updates from BOTH mouseDragged and mouseMoved: touchscreens only emit
        // mouseDragged during drags, so a mouseMoved-only path would freeze the local render on
        // touch until release.
        if (draggedDisplayNode != null) { canvas.updateDisplayDrag(mx, my); return true; }
        return false;
    }

    public boolean handleMouseReleased(double mx, double my) {
        if (draggedDisplayNode != null) {
            shipLayout(draggedDisplayNode);
            draggedDisplayNode = null;
        }
        return true;
    }

    /** 显示模式的滚轮只喂侧栏（页内滚动、节点库菜单、文件列表、终端历史），不落到图画的缩放。
     *  Display-mode wheel feeds the sidebar only (page scrolling, node-library menu, file list,
     *  console history) and never reaches the graph canvas's zoom. */
    public boolean handleMouseScrolled(double mx, double my, double sy) {
        host.editor().sidebar.mouseScrolled(mx, my, sy);
        return true;
    }

    /** 画布段按键：图编辑器的守卫链跑完侧栏列各守卫（终端、文件页、侧栏页、节点库搜索框、
     *  书签、取色器、图名框）之后交到这里。Esc 退出显示模式，其余吞掉——节点字段与画布
     *  序列引擎不接收显示模式的键。
     *  <p>Canvas-stage keys: the graph editor's guard chain hands over here once the sidebar
     *  column's guards (console, Files page, sidebar pages, node-library search, bookmarks,
     *  colour picker, graph-name box) have run. Esc leaves display mode and everything else is
     *  swallowed — node fields and the canvas sequence engine never see display-mode keys.</p> */
    public boolean handleCanvasKey(int key, int sc, int mod) {
        if (key == 256) { leaveDisplayMode(); return true; } // ESC -> back to the graph editor
        return true;
    }
    /** 画布段字符（接线位置同 {@link #handleCanvasKey}）：显示模式的字符一律吞掉——它们不该
     *  落进看不见的节点字段；侧栏页的输入框在守卫链更靠前的位置已经收过字。
     *  <p>Canvas-stage characters (wired where {@link #handleCanvasKey} is): every
     *  display-mode character is swallowed — none may land in an invisible node field; the
     *  sidebar pages' fields already took theirs earlier in the guard chain.</p> */
    public boolean handleCanvasChar(char ch, int mod) {
        return true;
    }

    /** 关界面前补发未落定的拖拽/图层排序（等不到 mouseReleased）。
     *  Flush in-progress display drags / layer reorders on close. */
    public void preClose() {
        // 工具段里未落定的缩放/旋转先提交。
        // The tools section's pending scale/rotation commits first.
        host.editor().sidebar.flushPending();
        if (host.be() == null) return;
        if (layers.isDragActive()) {
            layers.applyLayerReorder();
        }
        if (draggedDisplayNode != null) {
            shipLayout(draggedDisplayNode);
            draggedDisplayNode = null;
        }
    }

    // ════ 以下为自 MonitorScreen 原样搬迁的实现 / verbatim-moved implementation ══════
    // （图层面板一族已按拓扑 P7 三分迁出至 MonitorLayerPanel / the layer-panel family
    //   now lives in MonitorLayerPanel per the P7 three-way split）

    // ── Dragging state (display mode) ──
    /** 拖拽中的元素（包级：MonitorDisplayCanvas 读写；路由/接缝也在编辑器侧读写）。 */
    ScopedNode draggedDisplayNode = null;
    /** 选中元素（包级：MonitorLayerPanel 行命中写、面板渲染读 / package: written by the
     *  layer panel's row hit, read by its render）。 */
    ScopedNode selectedDisplayNode = null;
    // （dragOffX/Y 与拖拽节流状态已随拓扑 P7 迁至 MonitorDisplayCanvas /
    //  dragOffX/Y and the drag throttle moved to MonitorDisplayCanvas）
    // 显示模式下最近一次鼠标屏幕坐标（存在包用）
    // Last mouse screen position in display mode (for the presence packet)
    private float lastDisplayMouseX = -1, lastDisplayMouseY = -1;

    // ── Layer panel state ──（已按拓扑 P7 迁出至 MonitorLayerPanel / moved to MonitorLayerPanel）

    // ── Phase 2: Display area render cache ──（已随拓扑 P7 迁至 MonitorDisplayCanvas /
    //  moved to MonitorDisplayCanvas）

    public static String ff0(float v) { return Integer.toString(Math.round(v)); }
    public static String ff1(float v) { return Float.toString((float)Math.round(v * 10) / 10); }
    public static String ff3(float v) { return Float.toString((float)Math.round(v * 1000) / 1000); }

    /** 无拖动预览的布局操作按实际时间平滑，最后一帧也需重建显示缓存。
     *  Time isolated layout ops independently of frame rate, refreshing the cache through the final frame. */
    static boolean advanceLayoutLerp(NodeGraph graph, long now) {
        boolean active = advanceScope(graph, now);
        for (var owner : graph.nodes) {
            if (owner.type == NodeType.ENCAPSULATION && owner.subGraph != null)
                active |= advanceScope(owner.subGraph, now);
        }
        return active;
    }

    private static boolean advanceScope(NodeGraph graph, long now) {
        boolean active = false;
        for (var n : graph.nodes) {
            if (n.layoutLerpT < 1f) {
                n.layoutLerpT = GraphPresenceTracker.progress(n.layoutMoveStartNs, now);
                float t = n.layoutLerpT * n.layoutLerpT * (3f - 2f * n.layoutLerpT);
                n.layoutX = t >= 1f ? n.layoutTargetX : n.layoutStartX + (n.layoutTargetX - n.layoutStartX) * t;
                n.layoutY = t >= 1f ? n.layoutTargetY : n.layoutStartY + (n.layoutTargetY - n.layoutStartY) * t;
                active = true;
            }
        }
        return active;
    }

    private void renderDisplayPresence(GuiGraphics g) {
        host.editor().cleanupStalePresences();
        var presences = host.editor().getRemotePresences();
        if (presences.isEmpty()) return;
        long now = System.nanoTime();
        var mc = Minecraft.getInstance();
        var graph = host.be() != null ? host.be().getNodeGraph() : null;
        if (graph == null) return;
        var elements = collectDisplayElements(graph, drawOrder(), snapshot());
        for (var p : presences.values()) {
            if (p.mode() != 1) continue; // 仅显示布局模式的临场数据 / display-layout presences only
            int color = GraphPresenceTracker.playerColor(p.player());
            // 隐藏的光标不影响选中组件的软锁。 / Hiding a pointer leaves its selection lock visible.
            if (p.cursorX() >= 0 && p.cursorY() >= 0) {
                var cursor = host.editor().presence.position(p.player(), now);
                ArPanelCursor.drawPeer(g, cursor.x(), cursor.y(), p.playerName(), color);
            }
            // 队友正在拖拽**或选中**的元素：彩色描边（软锁视觉）+ 名字标注。
            // 可视化与 isDisplayNodeLocked 的判定保持一致（锁跟随选择）——只画拖拽会让
            // 「选中占锁」在队友屏幕上不可见，看起来像无锁可抢。
            // Element a teammate is dragging OR has selected: colored outline (soft-lock
            // visual) + name tag. The visual must match isDisplayNodeLocked (the lock
            // follows the selection) — drawing only the drag would make a selection-held
            // lock invisible, looking grabbable.
            int lockedId = p.displayDraggedNodeId() >= 0 ? p.displayDraggedNodeId() : p.selectedNodeId();
            if (lockedId >= 0) {
                var elem = findInElements(elements, ScopedNode.key(p.ownerNodeId(), lockedId));
                if (elem != null) {
                    var da = computeDisplayArea();
                    var ci = getContentArea(da);
                    float guiScale = da.w * FONT_BLOCK_SCALE / Math.max(getContentWorldW(), 0.01f);
                    float s = guiScale * elem.scale;
                    float ew = elem.width(), eh = elem.height();
                    float ex = elem.left(ci, s);
                    float ey = elem.top(ci, s);
                    float[] bb = elemRotAABB(ex, ey, ew * s, eh * s, elem.rotation);
                    int dr = ci[0] + ci[2], db = ci[1] + ci[3];
                    if (bb[2] > dr) ex -= (bb[2] - dr);
                    if (bb[3] > db) ey -= (bb[3] - db);
                    if (bb[0] < ci[0]) ex += (ci[0] - bb[0]);
                    if (bb[1] < ci[1]) ey += (ci[1] - bb[1]);
                    var aabb = elemRotAABB(ex, ey, ew * s, eh * s, elem.rotation);
                    g.renderOutline((int)aabb[0] - 1, (int)aabb[1] - 1,
                        (int)(aabb[2] - aabb[0]) + 2, (int)(aabb[3] - aabb[1]) + 2, color);
                    g.drawString(mc.font, "§o" + p.playerName(), (int)aabb[0], (int)aabb[1] - 10, color);
                }
            }
        }
    }

    // ── Display area rendering ──（渲染/点击/拖拽三大方法已随拓扑 P7 迁至 MonitorDisplayCanvas；
    //  几何与元素收集留守本类，presence 叠加层共用 / the three big methods live in
    //  MonitorDisplayCanvas; the geometry and element collection stay here, shared with
    //  the presence overlay）
    record DisplayArea(int x, int y, int w, int h) {}
    DisplayArea computeDisplayArea() {
        // 画布在浮窗左缘以内的剩余区域里取最大的屏幕比例矩形（纯函数，headless 可测）。
        // 宽长比取生效值：设置页的草稿预览也会改画幅。
        // The canvas takes the largest screen-aspect rect inside the room left of the open
        // flyout (a pure, headless-testable function). The aspect reads the effective values,
        // so the settings page's draft preview changes the canvas's shape too.
        float sw = getEffectiveScreenW(), sl = getEffectiveScreenL();
        float aspect = sw > 0.001f && sl > 0.001f ? sw / sl : 16f / 9f;
        GraphEditor ed = host.editor();
        int rightEdge = ed != null ? ed.sidebar.flyoutLeftEdge() : host.screenWidth();
        int[] r = DisplayLayoutGeometry.area(host.screenWidth(), host.screenHeight(), rightEdge,
            0, aspect, MONITOR_MARGIN);
        return new DisplayArea(r[0], r[1], r[2], r[3]);
    }

    /** 侧栏「屏幕设置」页草稿对 2D 画布的宽/长预览覆写（负 = 未覆写）。 / The sidebar Screen
     *  Settings page's draft width/length override for the 2D canvas (negative = no override). */
    private float pagePreviewW = -1, pagePreviewL = -1;

    /** 草稿宽/长覆写 2D 显示画布的比例；负值撤销覆写（设置页经数据缝调用）。
     *  The draft width/length overrides the 2D display canvas's aspect; a negative value
     *  clears it (the settings page calls in through the data seam). */
    public void setScreenPreview(float width, float length) { pagePreviewW = width; pagePreviewL = length; }

    /** 取生效的屏幕尺寸：侧栏「屏幕设置」页草稿的预览覆写，其次是方块实体的值。
     *  Effective screen size: the sidebar Screen Settings page's draft preview override, then
     *  the block entity's values. */
    float getEffectiveScreenW() {
        if (pagePreviewW >= 0) return pagePreviewW;
        return host.be() != null ? host.be().getScreenWidth() : 1.5f;
    }
    float getEffectiveScreenL() {
        if (pagePreviewL >= 0) return pagePreviewL;
        return host.be() != null ? host.be().getScreenLength() : 1.2f;
    }

    /** Compute content area insets matching the 3D renderer's 0.04-block bezel margin.
     *  Returns {contentX, contentY, contentW, contentH} within the given DisplayArea. */
    int[] getContentArea(DisplayArea da) {
        float sw = getEffectiveScreenW();
        float sl = getEffectiveScreenL();
        float mfX = BEZEL_MARGIN / Math.max(sw, 0.01f);
        float mfY = BEZEL_MARGIN / Math.max(sl, 0.01f);
        int ix = Math.round(da.w * mfX);
        int iy = Math.round(da.h * mfY);
        return new int[]{da.x + ix, da.y + iy, da.w - 2 * ix, da.h - 2 * iy};
    }

    /** Get the world-space content width (screenWidth - 2*margin) for guiScale computation */
    float getContentWorldW() { return Math.max(getEffectiveScreenW() - (2 * BEZEL_MARGIN), 0.01f); }

    /** 所有图层共用本帧的服务端快照。 / All layers read the same server snapshot. */
    EvalSnapshot snapshot() {
        var be = host.be();
        var result = be == null || !be.isRunning() ? null : be.getCachedEvalSnapshot();
        return result == null ? EvalSnapshot.EMPTY : result;
    }

    record DisplayElement(ScopedNode layer, NodeType type, String text, float value, int[] pixels,
        String label, float x, float y, float scale, float rotation, int color, int imgW, int imgH) {
        // 姿态仪为中心锚点，文字和像素图为左上角。 / Ladders use a center anchor, other layers top left.
        float left(int[] ci, float s) {
            return ci[0] + x * ci[2] - (type == NodeType.HUD_PITCH_LADDER ? width() * s / 2 : 0);
        }
        float top(int[] ci, float s) {
            return ci[1] + y * ci[3] - (type == NodeType.HUD_PITCH_LADDER ? height() * s / 2 : 0);
        }
        float width() {
            return switch (type) {
                case IMAGE, IMAGE_SEQUENCE -> imgW * IMAGE_CELL_FONT;
                case HUD_PITCH_LADDER -> 72;
                default -> Minecraft.getInstance().font.width(type == NodeType.DATA ? ff1(value) : text.isEmpty() ? " " : text);
            };
        }
        float height() {
            return switch (type) {
                case IMAGE, IMAGE_SEQUENCE -> imgH * IMAGE_CELL_FONT;
                case HUD_PITCH_LADDER -> 48;
                default -> 10;
            };
        }
    }

    static DisplayElement findInElements(List<DisplayElement> elements, long key) {
        for (var e : elements) if (e.layer().key() == key) return e;
        return null;
    }

    List<DisplayElement> collectDisplayElements(NodeGraph graph, List<ScopedNode> layers, EvalSnapshot snapshot) {
        var list = new java.util.ArrayList<DisplayElement>(layers.size());
        for (var layer : layers) {
            var n = layer.node();
            switch (n.type) {
                case TEXT -> {
                    int tc = n.textColor != 0 ? n.textColor : 0xFFCCCCCC;
                    list.add(new DisplayElement(layer, n.type, n.displayText, 0, null, "", n.layoutX, n.layoutY, n.displayScale, n.displayRotation, tc, 0, 0));
                }
                case DATA -> {
                    float val = snapshot.input(graph, layer, 0);
                    String lbl = n.params.length > 0 ? ff3(n.params[0]) : "val";
                    int dc = n.textColor != 0 ? n.textColor : 0xFF88FF88;
                    list.add(new DisplayElement(layer, n.type, "", val, null, lbl, n.layoutX, n.layoutY, n.displayScale, n.displayRotation, dc, 0, 0));
                }
                case IMAGE, IMAGE_SEQUENCE -> {
                    float ox = snapshot.input(graph, layer, 0);
                    float oy = snapshot.input(graph, layer, 1);
                    boolean sequence = n.type == NodeType.IMAGE_SEQUENCE;
                    float rotIn = snapshot.input(graph, layer, sequence ? 3 : 2);
                    float msX = n.params.length > 0 ? n.params[0] : 0.01f;
                    float msY = n.params.length > 1 ? n.params[1] : 0.01f;
                    float rotScale = n.params.length > 2 ? n.params[2] : 1f;
                    boolean invX = n.params.length > 3 && n.params[3] > 0.5f;
                    boolean invY = n.params.length > 4 && n.params[4] > 0.5f;
                    float dx = ox * (invX ? -msX : msX);
                    float dy = oy * (invY ? -msY : msY);
                    float effRot = n.displayRotation + rotIn * rotScale;
                    int[] pixels = n.imagePixels;
                    if (sequence && n.imageSequenceFrames != null && !n.imageSequenceFrames.isEmpty()) {
                        int frameIdx = Math.round(snapshot.input(graph, layer, 2));
                        frameIdx = Math.max(0, Math.min(frameIdx, n.imageSequenceFrames.size() - 1));
                        pixels = n.imageSequenceFrames.get(frameIdx);
                    }
                    float[] cp = clampImageNorm(n, n.layoutX + dx, n.layoutY + dy, effRot);
                    list.add(new DisplayElement(layer, n.type, "", 0, pixels, "", cp[0], cp[1], n.displayScale, effRot, 0, n.imageWidth, n.imageHeight));
                }
                case HUD_PITCH_LADDER -> {
                    // 共形俯仰梯：编辑器里用固定相机模拟预览（layout 作符号组偏移，默认居中）
                    // Conformal pitch ladder: fixed-camera mock preview in the editor (layout = group offset)
                    list.add(new DisplayElement(layer, n.type, "", 0, null, "", n.layoutX, n.layoutY, n.displayScale, n.displayRotation, 0, 0, 0));
                }
            }
        }
        return list;
    }

    /** Clamp IMAGE normalized position — delegates to shared GeometryConstants.
     *  裁剪 IMAGE 归一化位置 — 委托给共享的 GeometryConstants。 */
    private float[] clampImageNorm(GraphNode n, float rawX, float rawY, float rotation) {
        return GeometryConstants.clampImageNorm(n.displayScale, rawX, rawY, rotation,
            getEffectiveScreenW(), getEffectiveScreenL(), n.imageWidth, n.imageHeight);
    }

    /** Compute rotated AABB — delegates to shared GeometryConstants. */
    static float[] elemRotAABB(float ex, float ey, float w, float h, float rot) {
        return GeometryConstants.elemRotAABB(ex, ey, w, h, rot);
    }

    /** 包级：MonitorLayerPanel 缩略图共用 / package: shared with MonitorLayerPanel's thumbnails. */
    void renderPixels(GuiGraphics g, int[] pixels, int x, int y, int cellSize, int gridW, int gridH) {
        for (int py = 0; py < gridH; py++) {
            for (int px = 0; px < gridW; px++) {
                int idx = py * gridW + px;
                if (idx < pixels.length) {
                    int color = pixels[idx];
                    // Skip fully transparent pixels so background shows through
                    if ((color >>> 24) != 0) {
                        g.fill(x + px * cellSize, y + py * cellSize,
                            x + (px + 1) * cellSize, y + (py + 1) * cellSize,
                            color);
                    }
                }
            }
        }
    }

}
