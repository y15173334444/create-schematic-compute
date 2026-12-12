package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.GeometryConstants;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.GraphOp;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.github.y15173334444.create_schematic_compute.client.GeometryConstants.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import io.github.y15173334444.create_schematic_compute.client.EditorTheme;
import io.github.y15173334444.create_schematic_compute.graph.MonitorBeView;

/**
 * 全息显示器的「显示编辑」GUI / The holographic monitor display-layout editor.
 *
 * <p>自 {@link io.github.y15173334444.create_schematic_compute.blocks.MonitorScreen MonitorScreen} 拆出（docs/gui-decomposition-plan.md 步骤 2）：显示布局模式下的
 * 显示区渲染、图层面板、设置面板、拖拽与键鼠路由、协作存在包上报全部集中在本类；
 * {@code MonitorScreen} 只保留节点图模式，并在显示模式激活时把事件转发到本类。</p>
 * <p>Split out of {@link io.github.y15173334444.create_schematic_compute.blocks.MonitorScreen MonitorScreen} (roadmap step 2): everything the display-layout mode
 * draws or handles now lives here; {@code MonitorScreen} keeps the node-graph mode and
 * delegates to this class while display mode is active.</p>
 *
 * <p><b>行为零变更</b>：本次拆分是纯搬迁 + 机械引用重写——原来经由内部类隐式访问的屏幕状态
 * （{@code width}/{@code height}/{@code blockPos}/{@code editor}）改为经 {@link Host} 接缝获取。
 * 显示模式的工具栏条（&lt; Graph / Settings / S,R）仍由 {@code renderDisplayArea} 内部绘制，
 * 与原实现逐字一致；切换按钮依旧只在节点图模式绘制。</p>
 * <p><b>Behaviour-preserving</b>: a pure move with mechanical rewrites of the implicit
 * outer-class accesses into the {@link Host} seam. The display-mode toolbar strip (&lt; Graph /
 * Settings / S,R) is still drawn inside {@code renderDisplayArea}, verbatim from the original;
 * the display toggle button remains graph-mode-only, as before.</p>
 */
public final class MonitorDisplayEditor {
    /** 独立 logger：不引用 (root) 包的 @Mod 类——其静态初始化依赖 MC 注册表，
     *  而 LoggerFactory 不依赖注册表，headless/JUnit 下也能安全完成类初始化。日志名为本类 FQCN。
     *  Same-name standalone logger: never references the @Mod class — its static init needs
     *  the Minecraft registries, while LoggerFactory does not, so class init stays safe in
     *  plain JUnit too. The log name is this class's FQCN. */
    private static final Logger LOGGER = LoggerFactory.getLogger(MonitorDisplayEditor.class);

    /** 宿主：屏幕侧提供的最小接口 / Host: the minimal screen-side surface. */
    public interface Host {
        int screenWidth();
        int screenHeight();
        MonitorBeView be();
        GraphEditor editor();
        BlockPos blockPos();
        void sendOp(GraphOp op);
        UUID playerUUID();
        /** 打开独立像素编辑器（v1.2.6+）/ open the standalone pixel editor. */
        void openPixelEditor(GraphNode node);
    }

    private final Host host;
    /** 图层面板协作对象（拓扑 P7 三分；构造器内装配——依赖已赋值的 host）。 */
    private final MonitorLayerPanel layers;
    /** 设置面板协作对象（拓扑 P7 三分；构造器内装配——依赖已赋值的 host）。 */
    private final MonitorSettingsPanel settings;
    /** 显示区画布协作对象（拓扑 P7 三分；构造器内装配——依赖已赋值的 host）。 */
    private final MonitorDisplayCanvas canvas;

    MonitorLayerPanel layers() { return layers; }
    MonitorDisplayCanvas canvas() { return canvas; }

    /** true = 屏幕处于显示布局模式 / the screen is in display-layout mode. */
    private boolean active = false;
    /** 打开像素编辑器时置位：本次 onClose 跳过离开协作会话 / set while transferring to the pixel editor. */
    private boolean transferToPixelEditor = false;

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
        this.settings = new MonitorSettingsPanel(this);
        this.canvas = new MonitorDisplayCanvas(this);
    }

    // ── 屏幕侧接缝 / screen-side seam ──

    public boolean active() { return active; }
    public void setActive(boolean v) { active = v; }

    /** 进入显示布局模式（工具页由侧栏打开）。 / Enters display-layout mode (the sidebar opens
     *  the tool page). */
    public void enterDisplayMode() { active = true; }

    /** 退出显示布局模式：落定进行中的元素拖拽、取消图层排序、清空选中，并收起工具页。
     *  <p>Leaves display-layout mode: lands an in-progress element drag, cancels a layer
     *  reorder, clears the selection and closes the tool page.</p> */
    public void leaveDisplayMode() {
        if (draggedDisplayNode != null) {
            shipLayout(draggedDisplayNode);
            draggedDisplayNode = null;
        }
        layers.resetLayerDragState();
        active = false;
        selectedDisplayNode = null;
        editingS = false;
        editingR = false;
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

    /** 当前选中的元素节点 id；-1 = 无。 / The selected element's node id; -1 = none. */
    public int selectedLayerId() {
        GraphNode n = liveSelected();
        return n != null ? n.id : -1;
    }

    /** 元素是否被队友占用（软锁）。 / Whether a teammate holds the element (soft lock). */
    public boolean layerLocked(int nodeId) { return host.editor().isDisplayNodeLocked(nodeId); }

    /** 元素的显示缩放；节点不在时为 1。 / The element's display scale; 1 when the node is gone. */
    public float layerScale(int nodeId) {
        GraphNode n = findNode(nodeId);
        return n != null ? n.displayScale : 1f;
    }

    /** 元素的显示旋转（度）；节点不在时为 0。 / The element's display rotation in degrees; 0
     *  when the node is gone. */
    public float layerRotation(int nodeId) {
        GraphNode n = findNode(nodeId);
        return n != null ? n.displayRotation : 0f;
    }

    /** 改元素的缩放/旋转：null = 不改该字段；{@code ship} 为 true 时同时发布局 op。
     *  <p>Sets an element's scale/rotation; null leaves that field alone, and {@code ship}
     *  also ships the layout op.</p> */
    public void setLayerScaleRotation(int nodeId, Float scale, Float rotation, boolean ship) {
        GraphNode n = findNode(nodeId);
        if (n == null) return;
        boolean changed = false;
        if (scale != null && scale != n.displayScale) { n.displayScale = scale; changed = true; }
        if (rotation != null && rotation != n.displayRotation) { n.displayRotation = rotation; changed = true; }
        if (changed) {
            // 画布与世界渲染都直接读节点字段；bump 代际让画布的元素缓存重建。
            // The canvas and the world renderer read the node's fields directly; bumping the
            // generation rebuilds the canvas's element cache.
            host.be().getNodeGraph().bumpGeneration();
        }
        if (ship) shipLayout(n);
    }

    private GraphNode findNode(int nodeId) {
        return host.be() != null ? host.be().getNodeGraph().findNode(nodeId) : null;
    }

    /** 按 id 重取活着的选中节点。整图同步替换后 selectedDisplayNode 可能指向旧图的孤儿——
     *  按 id 映射到当前图，映射不到（已删）则视为无选中。
     *  <p>Re-fetches the live selected node by id. After a whole-graph sync the selection
     *  can point at an orphan of the old graph — it maps onto the current graph by id, and a
     *  missing id (deleted) reads as no selection.</p> */
    private GraphNode liveSelected() {
        if (selectedDisplayNode == null) return null;
        GraphNode cur = findNode(selectedDisplayNode.id);
        if (cur != null) selectedDisplayNode = cur;
        return cur;
    }

    /** 发布一个元素的布局（松手 / 应用时的最终 op）。 / Ships one element's layout (the final
     *  op on release or apply). */
    private void shipLayout(GraphNode n) {
        sendOp(GraphOp.setDisplayLayout(
            host.blockPos(), -1, n.id,
            n.layoutX, n.layoutY,
            n.displayScale, n.displayRotation,
            n.moveScale, host.playerUUID()));
    }
    public boolean settingsOpen() { return settings.isOpen(); }
    public void openSettings() { settings.open(); }
    public void closeSettings() { settings.close(); }
    /** 转移标记消费一次即复位 / consume the transfer flag once. */
    public boolean consumeSkipLeave() { boolean t = transferToPixelEditor; transferToPixelEditor = false; return t; }
    public void markPixelEditorTransfer() { transferToPixelEditor = true; }
    public boolean displayDragInProgress() { return draggedDisplayNode != null; }
    public int presenceMode() { return active ? 1 : 0; }
    public float presenceCursorX() { return active ? lastDisplayMouseX : -1f; }
    public float presenceCursorY() { return active ? lastDisplayMouseY : -1f; }
    public int presenceDraggedNodeId() { return draggedDisplayNode != null ? draggedDisplayNode.id : -1; }
    /** 当前选中元素的节点 id（-1 = 无）—— 经 presence 上报，锁跟随选择而非仅拖动。
     *  The selected element's node id (-1 = none) — reported via presence so the lock
     *  follows the selection, not just the drag. */
    public int presenceSelectedNodeId() { return selectedDisplayNode != null ? selectedDisplayNode.id : -1; }

    /** 显示区整帧渲染入口（屏幕 renderGraphCanvas 调用）/ display-area render entry. */
    public void render(GuiGraphics g, int mx, int my) {
        // 显示模式也持续发送存在包（节点图模式的 renderBg 不会在此运行）
        // Keep presence flowing in display mode (the graph-mode renderBg does not run here)
        host.editor().sendPresenceIfNeeded();
        // 拖动临场帧影窗口上移到整帧（批 3 后续）：缓存重建与协作叠加层（软锁框按 layoutX
        // 现值定位）都要在窗口内读影子位置——窗口只罩画布时，软锁框会钉在图真值上、直到松手
        // op 才同步位置（实机报告）。帧末还原，帧间输入路径恒见图真值。
        // The drag-shadow window moves up to cover the whole frame (batch 3 follow-up): both
        // the cache rebuild AND the collaboration overlay (the soft-lock frame positions
        // itself from the live layoutX) must read shadowed positions inside the window —
        // with the window around the canvas only, the frame pinned at graph truth until the
        // release op synced it (live report). Restored at frame end; input paths between
        // frames always see graph truth.
        int owner = host.editor().ownerNodeId();
        boolean shadowActive = host.editor().dragStream.hasFreshOverlay(owner);
        if (shadowActive) host.editor().dragStream.beginFrame(host.editor().getGraph(), owner);
        canvas.renderDisplayArea(g, mx, my);
        // 显示模式绘制显示区协作叠加层（队友光标 + 拖拽描边），不再绘制节点图光标
        // Display mode draws the display-area collaboration overlay instead of the graph overlay
        renderDisplayPresence(g);
        if (shadowActive) host.editor().dragStream.endFrame(host.editor().getGraph());
        // 显示模式带完整侧栏，画在显示画布之上（图模式里这一步在 editor.renderBg 内）。
        // Display mode carries the full sidebar, drawn above the display canvas (in graph mode
        // this step lives inside editor.renderBg).
        host.editor().sidebar.render(g, mx, my);
    }

    /** 设置面板浮层（显示模式与节点图模式都要画）/ settings overlay. */
    public void renderSettingsOverlay(GuiGraphics g, int mx, int my) {
        if (settings.isOpen()) settings.renderSettingsPanel(g, mx, my);
    }

    // ── 输入路由 / input routing ──

    /** 显示模式鼠标点击。返回 true = 已消费。/ display-mode click. */
    public boolean handleClick(double mx, double my, int btn) {
        if (settings.isOpen()) return settings.handleSettingsClick(mx, my, btn);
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
     *  Display-mode wheel feeds the sidebar only (page scrolling, node library menu, file list,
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
        var sr = settings.tryKeyPressed(key, sc, mod);
        if (sr != null) return sr;
        if (editingS) {
            if (key == 256) { editingS = false; return true; }
            if (key == 257 || key == 335) {
                try { selectedDisplayNode.displayScale = Math.max(0.01f, Float.parseFloat(editSBuf)); }
                catch (Exception e) { LOGGER.debug("Hex input parse", e); }
                shipLayout(selectedDisplayNode);
                editingS = false; return true;
            }
            if (key == 259 && editSBuf.length() > 0) { editSBuf = editSBuf.substring(0, editSBuf.length() - 1); return true; }
            return true;
        }
        if (editingR) {
            if (key == 256) { editingR = false; return true; }
            if (key == 257 || key == 335) {
                try { selectedDisplayNode.displayRotation = Float.parseFloat(editRBuf) % 360f; }
                catch (Exception e) { LOGGER.debug("Hex input parse", e); }
                shipLayout(selectedDisplayNode);
                editingR = false; return true;
            }
            if (key == 259 && editRBuf.length() > 0) { editRBuf = editRBuf.substring(0, editRBuf.length() - 1); return true; }
            return true;
        }
        if (key == 256) { leaveDisplayMode(); return true; } // ESC → back to the graph editor
        return true;
    }

    /** 画布段字符（接线位置同 {@link #handleCanvasKey}）：只有内联编辑中的 S/R 缓冲收数字，
     *  其余吞掉。
     *  <p>Canvas-stage characters (wired where {@link #handleCanvasKey} is): only the inline
     *  S/R buffers take digits; everything else is swallowed.</p> */
    public boolean handleCanvasChar(char ch, int mod) {
        var cr = settings.tryCharTyped(ch, mod);
        if (cr != null) return cr;
        if (editingS && (Character.isDigit(ch) || ch == '.' || ch == '-')) {
            if (editSBuf.length() < 8) editSBuf += ch; return true;
        }
        if (editingR && (Character.isDigit(ch) || ch == '.' || ch == '-')) {
            if (editRBuf.length() < 8) editRBuf += ch; return true;
        }
        return true;
    }

    /** 关界面前补发未落定的拖拽/图层排序（等不到 mouseReleased）。
     *  Flush in-progress display drags / layer reorders on close. */
    public void preClose() {
        // 工具页里未落定的缩放/旋转先提交。
        // The tool page's pending scale/rotation commits first.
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



    // ── Double-click tracking ──
    private long lastClickTime = 0;
    private int lastClickNodeId = -1;

    // ── Dragging state (display mode) ──
    /** 拖拽中的元素（包级：MonitorDisplayCanvas 读写；路由/接缝也在编辑器侧读写）。 */
    GraphNode draggedDisplayNode = null;
    /** 选中元素（包级：MonitorLayerPanel 行命中写、面板渲染读 / package: written by the
     *  layer panel's row hit, read by its render）。 */
    GraphNode selectedDisplayNode = null;
    // （dragOffX/Y 与拖拽节流状态已随拓扑 P7 迁至 MonitorDisplayCanvas /
    //  dragOffX/Y and the drag throttle moved to MonitorDisplayCanvas）
    // 显示模式下最近一次鼠标屏幕坐标（存在包用）
    // Last mouse screen position in display mode (for the presence packet)
    private float lastDisplayMouseX = -1, lastDisplayMouseY = -1;

    // ── Layer panel state ──（已按拓扑 P7 迁出至 MonitorLayerPanel / moved to MonitorLayerPanel）

    // ── Display mode inline editing ──（共享状态：画布点击写、键盘路由读写 → 包级 / shared:
    // written by the canvas click, read/written by the key router → package level）
    boolean editingS = false, editingR = false;
    String editSBuf = "", editRBuf = "";

    // ── Phase 2: Display area render cache ──（已随拓扑 P7 迁至 MonitorDisplayCanvas /
    //  moved to MonitorDisplayCanvas）

    // ── Settings panel state ──（已按拓扑 P7 迁出至 MonitorSettingsPanel / moved to MonitorSettingsPanel）

    // ── Fast number formatting to avoid String.format allocation in hot paths (Phase 1) ──
    public static String ff0(float v) { return Integer.toString(Math.round(v)); }
    public static String ff1(float v) { return Float.toString((float)Math.round(v * 10) / 10); }
    public static String ff2(float v) { return Float.toString((float)Math.round(v * 100) / 100); }
    public static String ff3(float v) { return Float.toString((float)Math.round(v * 1000) / 1000); }

    /** 每帧推进显示布局的远端插值（与节点模式 renderBg 的 remote* 同款 smoothstep，步进 0.12）。
     *  @return 是否仍有元素在插值中（调用方据此在本帧强制重建元素缓存——插值不 bump 代际，
     *  缓存若不强制重建会把插值吞掉）。
     *  Advances the display-layout remote interpolation per frame (the same smoothstep as
     *  the node mode's remote* pass, 0.12 per frame).
     *  @return true while any element is still interpolating (the caller force-rebuilds the
     *  element cache this frame — a lerp doesn't bump the generation, so without the forced
     *  rebuild the cache would swallow the interpolation). */
    static boolean advanceLayoutLerp(NodeGraph graph) {
        boolean active = false;
        for (var n : graph.nodes) {
            if (n.layoutLerpT < 1f) {
                n.layoutLerpT = Math.min(1f, n.layoutLerpT + 0.12f);
                float t = n.layoutLerpT * n.layoutLerpT * (3f - 2f * n.layoutLerpT);
                n.layoutX = n.layoutStartX + (n.layoutTargetX - n.layoutStartX) * t;
                n.layoutY = n.layoutStartY + (n.layoutTargetY - n.layoutStartY) * t;
                active = true;
            }
        }
        return active;
    }

    /** 远端光标平滑状态（显示模式，按玩家 UUID）：{curX, fromX, tgtX, curY, fromY, tgtY, t}。
     *  节点模式的 cursorLerp 存的是图空间换算值（对显示画布坐标是错的），故显示模式独立一份。
     *  Display-mode remote cursor smoothing (per player UUID). The node mode's cursorLerp
     *  stores graph-transformed coords (wrong space for the display canvas), so display keeps
     *  its own. */
    private final java.util.Map<java.util.UUID, float[]> displayCursorLerp = new java.util.HashMap<>();

    /** 显示光标 smoothstep 每帧推进量（与 advanceLayoutLerp 同节奏）。 / The display cursor
     *  smoothstep advance per frame (the advanceLayoutLerp cadence). */
    static final float CURSOR_LERP_STEP = 0.12f;

    /** 远端光标平滑一步（纯函数，headless 可测）：目标变了就从当前显示位起新段，否则继续
     *  逼近。{@code cl = {curX, fromX, tgtX, curY, fromY, tgtY, t}}。
     *  One cursor-smoothing step (pure, headless-testable): a changed target restarts the
     *  segment from the current display position, otherwise keeps approaching. */
    static void advanceCursorLerp(float[] cl, float sx, float sy) {
        if (cl[2] != sx || cl[5] != sy) {
            cl[1] = cl[0]; cl[2] = sx;
            cl[4] = cl[3]; cl[5] = sy;
            cl[6] = 0f;
        }
        if (cl[6] < 1f) {
            cl[6] = Math.min(1f, cl[6] + CURSOR_LERP_STEP);
            float t2 = cl[6] * cl[6] * (3f - 2f * cl[6]);
            cl[0] = cl[1] + (cl[2] - cl[1]) * t2;
            cl[3] = cl[4] + (cl[5] - cl[4]) * t2;
        }
    }

    private void renderDisplayPresence(GuiGraphics g) {
        host.editor().cleanupStalePresences();
        var presences = host.editor().getRemotePresences();
        if (presences.isEmpty()) { displayCursorLerp.clear(); return; }
        displayCursorLerp.keySet().retainAll(presences.keySet());
        var mc = Minecraft.getInstance();
        var graph = host.be() != null ? host.be().getNodeGraph() : null;
        if (graph == null) return;
        var elements = collectDisplayElements(graph, getEvalOutputs());
        for (var p : presences.values()) {
            if (p.mode() != 1) continue; // 仅显示布局模式的临场数据 / display-layout presences only
            if (p.cursorX() < 0 || p.cursorY() < 0) continue; // 离开哨兵 / left sentinel
            int h = p.player().hashCode();
            int color = 0xFF000000 | (((h >> 16) & 0xFF) << 16) | (((h >> 8) & 0xFF) << 8) | (h & 0xFF);
            float sx = p.cursorX(), sy = p.cursorY();
            // 远端光标平滑（批 3 后续）：presence 8.3Hz 直画是阶跃，经画布空间的 smoothstep
            // 连续化——此前显示模式直接画原始坐标（节点模式的 lerp 未移植且空间不同）。
            // Remote cursor smoothing (batch 3 follow-up): presence at ~8.3 Hz drawn raw is
            // stepped; smooth it in canvas space — display mode used to draw raw coords (the
            // node mode's lerp was never ported and lives in a different space anyway).
            var cl = displayCursorLerp.computeIfAbsent(p.player(),
                k -> new float[]{sx, sx, sx, sy, sy, sy, 0f});
            advanceCursorLerp(cl, sx, sy);
            float lx = cl[0], ly = cl[3];
            g.fill((int)lx - 6, (int)ly - 1, (int)lx + 7, (int)ly, color);
            g.fill((int)lx - 1, (int)ly - 6, (int)lx, (int)ly + 7, color);
            g.drawString(mc.font, p.playerName(), (int)lx + 8, (int)ly - 4, color);
            // 队友正在拖拽**或选中**的元素：彩色描边（软锁视觉）+ 名字标注。
            // 可视化与 isDisplayNodeLocked 的判定保持一致（锁跟随选择）——只画拖拽会让
            // 「选中占锁」在队友屏幕上不可见，看起来像无锁可抢。
            // Element a teammate is dragging OR has selected: colored outline (soft-lock
            // visual) + name tag. The visual must match isDisplayNodeLocked (the lock
            // follows the selection) — drawing only the drag would make a selection-held
            // lock invisible, looking grabbable.
            int lockedId = p.displayDraggedNodeId() >= 0 ? p.displayDraggedNodeId() : p.selectedNodeId();
            if (lockedId >= 0) {
                var elem = findInElements(elements, lockedId);
                if (elem != null) {
                    var da = computeDisplayArea();
                    var ci = getContentArea(da);
                    float guiScale = da.w * FONT_BLOCK_SCALE / Math.max(getContentWorldW(), 0.01f);
                    float s = guiScale * elem.scale;
                    float ew = (elem.type == NodeType.IMAGE || elem.type == NodeType.IMAGE_SEQUENCE)
                        ? elem.imgW * IMAGE_CELL_FONT
                        : Minecraft.getInstance().font.width(elem.text.isEmpty() ? " " : elem.text);
                    float eh = (elem.type == NodeType.IMAGE || elem.type == NodeType.IMAGE_SEQUENCE)
                        ? elem.imgH * IMAGE_CELL_FONT : 10;
                    float ex = ci[0] + elem.x * ci[2];
                    float ey = ci[1] + elem.y * ci[3];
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
        // 画布在浮窗左缘以内的剩余区域里取最大的屏幕比例矩形（纯函数，headless 可测）；
        // 顶部让出仍然画着的合并顶栏。宽长比取生效值：设置页的草稿预览也会改画幅。
        // The canvas takes the largest screen-aspect rect inside the room left of the open
        // flyout (a pure, headless-testable function); the top yields to the merged bar that
        // is still drawn. The aspect reads the effective values, so the settings page's draft
        // preview changes the canvas's shape too.
        float sw = getEffectiveScreenW(), sl = getEffectiveScreenL();
        float aspect = sw > 0.001f && sl > 0.001f ? sw / sl : 16f / 9f;
        GraphEditor ed = host.editor();
        int rightEdge = ed != null ? ed.sidebar.flyoutLeftEdge() : host.screenWidth();
        int[] r = DisplayLayoutGeometry.area(host.screenWidth(), host.screenHeight(), rightEdge,
            GraphEditor.TOP_BAR_H + 4, aspect, MONITOR_MARGIN);
        return new DisplayArea(r[0], r[1], r[2], r[3]);
    }

    /** 侧栏「屏幕设置」页草稿对 2D 画布的宽/长预览覆写（负 = 未覆写）。 / The sidebar Screen
     *  Settings page's draft width/length override for the 2D canvas (negative = no override). */
    private float pagePreviewW = -1, pagePreviewL = -1;

    /** 草稿宽/长覆写 2D 显示画布的比例；负值撤销覆写（设置页经数据缝调用）。
     *  The draft width/length overrides the 2D display canvas's aspect; a negative value
     *  clears it (the settings page calls in through the data seam). */
    public void setScreenPreview(float width, float length) { pagePreviewW = width; pagePreviewL = length; }

    /** 取生效的屏幕尺寸：设置弹窗的预览 → 侧栏设置页草稿的预览 → 方块实体的值。
     *  Effective screen size: the settings panel's preview, then the sidebar page's draft
     *  preview, then the block entity's values. */
    float getEffectiveScreenW() {
        if (settings.previewW() >= 0) return settings.previewW();
        if (pagePreviewW >= 0) return pagePreviewW;
        return host.be() != null ? host.be().getScreenWidth() : 1.5f;
    }
    float getEffectiveScreenL() {
        if (settings.previewL() >= 0) return settings.previewL();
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

    /** Read evaluation outputs from the server-authoritative snapshot (synced via ClientboundGraphEvalPacket).
     *  包级：MonitorLayerPanel 缩略图取值 / package: also read by MonitorLayerPanel's thumbnails. */
    Map<Integer, float[]> getEvalOutputs() {
        var be = host.be();
        if (be == null) return java.util.Collections.emptyMap();
        return be.getCachedEvalSnapshot().outputs();
    }

    // renderDisplayArea 已随拓扑 P7 迁至 MonitorDisplayCanvas（体逐字）/ moved verbatim to MonitorDisplayCanvas

    // ── Layer panel ──（渲染/命中/拖拽排序一族已按拓扑 P7 迁出至 MonitorLayerPanel /
    //                   the render / hit / drag-reorder family lives in MonitorLayerPanel）

    /** Returns clicked layer index in full sorted list, or -1 if no hit */
    // （行命中与拖拽排序助手已按拓扑 P7 迁出至 MonitorLayerPanel /
    //   the row-hit and drag-reorder helpers live in MonitorLayerPanel）

    /** 设置面板点击（显示模式由 handleClick 转发；节点图模式下面板打开时由屏幕直接路由——
     *  本公开签名是 MonitorScreen 的既有接缝，冻结为门面）。
     *  Settings-panel click: forwarded by handleClick in display mode, routed directly by
     *  the screen when only the panel is open — this public signature is MonitorScreen's
     *  existing seam, frozen as a facade. */
    public boolean handleSettingsClick(double mx, double my, int btn) {
        return settings.handleSettingsClick(mx, my, btn);
    }

    // ── Settings panel ──（渲染/保存/复选框/点击一族已按拓扑 P7 迁出至 MonitorSettingsPanel /
    //                      the render / save / checkbox / click family lives in MonitorSettingsPanel）

    record DisplayElement(int nodeId, NodeType type, String text, float value, int[] pixels,
        String label, float x, float y, float scale, float rotation, int color, int imgW, int imgH) {}

    static DisplayElement findInElements(java.util.List<DisplayElement> elements, int nodeId) {
        for (var e : elements) if (e.nodeId == nodeId) return e;
        return null;
    }

    java.util.List<DisplayElement> collectDisplayElements(NodeGraph graph, Map<Integer, float[]> outputs) {
        var list = new java.util.ArrayList<DisplayElement>();
        for (var n : graph.nodes) {
            switch (n.type) {
                case TEXT -> {
                    int tc = n.textColor != 0 ? n.textColor : 0xFFCCCCCC;
                    list.add(new DisplayElement(n.id, n.type, n.displayText, 0, null, "", n.layoutX, n.layoutY, n.displayScale, n.displayRotation, tc, 0, 0));
                }
                case DATA -> {
                    float val = graph.getInputValue(n.id, 0, outputs);
                    String lbl = n.params.length > 0 ? ff3(n.params[0]) : "val";
                    int dc = n.textColor != 0 ? n.textColor : 0xFF88FF88;
                    list.add(new DisplayElement(n.id, n.type, "", val, null, lbl, n.layoutX, n.layoutY, n.displayScale, n.displayRotation, dc, 0, 0));
                }
                case IMAGE -> {
                    float ox = graph.getInputValue(n.id, 0, outputs);
                    float oy = graph.getInputValue(n.id, 1, outputs);
                    float rotIn = graph.getInputValue(n.id, 2, outputs);
                    float msX = n.params.length > 0 ? n.params[0] : 0.01f;
                    float msY = n.params.length > 1 ? n.params[1] : 0.01f;
                    float rotScale = n.params.length > 2 ? n.params[2] : 1f;
                    boolean invX = n.params.length > 3 && n.params[3] > 0.5f;
                    boolean invY = n.params.length > 4 && n.params[4] > 0.5f;
                    float dx = ox * (invX ? -msX : msX);
                    float dy = oy * (invY ? -msY : msY);
                    float effRot = n.displayRotation + rotIn * rotScale;
                    float[] cp = clampImageNorm(n, n.layoutX + dx, n.layoutY + dy, effRot);
                    list.add(new DisplayElement(n.id, n.type, "", 0, n.imagePixels, "", cp[0], cp[1], n.displayScale, effRot, 0, n.imageWidth, n.imageHeight));
                }
                case IMAGE_SEQUENCE -> {
                    float ox = graph.getInputValue(n.id, 0, outputs);
                    float oy = graph.getInputValue(n.id, 1, outputs);
                    int frameIdx = Math.round(graph.getInputValue(n.id, 2, outputs));
                    float rotIn = graph.getInputValue(n.id, 3, outputs);
                    float msX = n.params.length > 0 ? n.params[0] : 0.01f;
                    float msY = n.params.length > 1 ? n.params[1] : 0.01f;
                    float rotScale = n.params.length > 2 ? n.params[2] : 1f;
                    boolean invX = n.params.length > 3 && n.params[3] > 0.5f;
                    boolean invY = n.params.length > 4 && n.params[4] > 0.5f;
                    float dx = ox * (invX ? -msX : msX);
                    float dy = oy * (invY ? -msY : msY);
                    float effRot = n.displayRotation + rotIn * rotScale;
                    int[] pixels = null;
                    if (n.imageSequenceFrames != null && !n.imageSequenceFrames.isEmpty()) {
                        frameIdx = Math.max(0, Math.min(frameIdx, n.imageSequenceFrames.size() - 1));
                        pixels = n.imageSequenceFrames.get(frameIdx);
                    }
                    float[] cp = clampImageNorm(n, n.layoutX + dx, n.layoutY + dy, effRot);
                    list.add(new DisplayElement(n.id, n.type, "", 0, pixels, "", cp[0], cp[1], n.displayScale, effRot, 0, n.imageWidth, n.imageHeight));
                }
                case HUD_PITCH_LADDER -> {
                    // 共形俯仰梯：编辑器里用固定相机模拟预览（layout 作符号组偏移，默认居中）
                    // Conformal pitch ladder: fixed-camera mock preview in the editor (layout = group offset)
                    list.add(new DisplayElement(n.id, n.type, "", 0, null, "", n.layoutX, n.layoutY, n.displayScale, 0, 0, 0, 0));
                }
            }
        }
        list.sort((a, b) -> {
            GraphNode na = graph.findNode(a.nodeId()), nb = graph.findNode(b.nodeId());
            int la = na != null ? na.layerIndex : 0;
            int lb = nb != null ? nb.layerIndex : 0;
            return Integer.compare(lb, la); // descending: higher layerIndex = front = rendered last
        });
        return list;
    }

    /** Clamp IMAGE normalized position using rotated-AABB-aware bounds,
     *  matching MonitorBlockEntityRenderer's clamping (lines 124-133).
     *  使用旋转 AABB 感知边界裁剪 IMAGE 归一化位置，
     *  与 MonitorBlockEntityRenderer 的裁剪逻辑一致（第 124-133 行）。 */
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

    /** 显示区拖拽是否进行中（整图同步守卫用）。 */
public boolean isDisplayDragInProgress() { return draggedDisplayNode != null; }

    /** 存在包编辑模式：显示布局模式下为 1。 */
public int getPresenceMode() { return active ? 1 : 0; }
    /** 显示布局模式下的光标屏幕 X；节点图模式返回 -1 走图光标。 */
public float getPresenceCursorX() { return active ? lastDisplayMouseX : -1f; }
    /** 显示布局模式下的光标屏幕 Y；节点图模式返回 -1 走图光标。 */
public float getPresenceCursorY() { return active ? lastDisplayMouseY : -1f; }
    /** 显示布局编辑器中正在拖拽的节点 id。 */
public int getPresenceDraggedNodeId() { return draggedDisplayNode != null ? draggedDisplayNode.id : -1; }

    // handleDisplayAreaClick 已随拓扑 P7 迁至 MonitorDisplayCanvas（体逐字）/ moved verbatim to MonitorDisplayCanvas

    // updateDisplayDrag 已随拓扑 P7 迁至 MonitorDisplayCanvas（体逐字）/ moved verbatim to MonitorDisplayCanvas
}



