package io.github.y15173334444.create_schematic_compute.client;

import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import io.github.y15173334444.create_schematic_compute.client.editor.AbstractGraphScreen;
import io.github.y15173334444.create_schematic_compute.client.editor.EditStateView;
import io.github.y15173334444.create_schematic_compute.client.editor.HostGraphView;
import io.github.y15173334444.create_schematic_compute.graph.EvalSnapshot;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.network.BlueprintTogglePacket;
import io.github.y15173334444.create_schematic_compute.network.ArPanelMovePacket;
import io.github.y15173334444.create_schematic_compute.client.renderer.ArPanelBasis;
import io.github.y15173334444.create_schematic_compute.client.renderer.ArPanelContentSurface;
import io.github.y15173334444.create_schematic_compute.client.renderer.ArPanelViewMath;
import io.github.y15173334444.create_schematic_compute.entity.ArPanelEntity;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Vector3f;

import java.util.Map;

/**
 * AR 图面板的交互屏（自由光标）：透明全屏 Screen，内容画在世界面板的离屏面上；
 * 鼠标事件按「指针射线 ∩ 面板 quad → UV × 逻辑画布」换算成编辑器画布坐标。
 * The AR panel's interaction screen (free cursor): a transparent full-screen Screen whose
 * content lives on the world panel's offscreen surface; mouse events convert through
 * "pointer ray ∩ panel quad → UV × logical canvas" into editor canvas coordinates.
 *
 * <p>生命周期与全屏编辑器同源（{@code HostGraphScreen}：JOIN/LEAVE、op 链路、BE 失效
 * 自动关闭、名单）；差别只在渲染落点（离屏画布 = {@code canvasWidth/Height} 小缝）与
 * 输入映射。转视角 = 按住 Alt 拖动（RMB/滚轮在编辑器里另有用途）。</p>
 * <p>The lifecycle shares the full-screen editor's ({@code HostGraphScreen}: JOIN/LEAVE,
 * the op pipeline, auto-close on BE loss, the allowance); only the render target (the
 * offscreen canvas via the {@code canvasWidth/Height} seam) and input mapping differ.
 * Look-around = hold Alt and drag (RMB/wheel already belong to the editor).</p>
 *
 * <p><b>输入分流（批 2）</b>：内容 quad 上的事件交给编辑器（画布控件 / 节点 / 连线 / 缩放）；
 * 内容 quad 正上方的头栏带左键拖动 = 移动面板（相机平面内，抓取偏移不变），拖动中滚轮调深度；
 * Alt 拖动转视角。三条路径互斥：面板拖动期间吞掉其余事件、Alt 不起作用。</p>
 * <p><b>Input routing (batch 2)</b>: events on the content quad go to the editor (canvas
 * widgets / nodes / wires / zoom); a left-drag on the header band directly above the content
 * quad moves the panel (in the camera plane, grab offset preserved) and the wheel during that
 * drag changes the depth; Alt-drag turns the camera. The three are mutually exclusive: a panel
 * drag swallows everything else and Alt stays inert.</p>
 */
public class ArGraphScreen extends AbstractGraphScreen {

    /** 面板实体 id（跨帧取实体用，随世界实体表解析）/ the panel entity id (resolved via the world). */
    private final int panelId;

    /** 编辑器悬停点（画布坐标；-1000 = 指针不在面板上）。
     *  Editor hover point (canvas coords; -1000 = the pointer is off the panel). */
    private double hoverX = -1000, hoverY = -1000;

    /** Alt 转视角进行中 / look-around while Alt is held. */
    private boolean looking;
    private double lastMx, lastMy;
    private boolean hasLastMouse;

    /** 转视角灵敏度（度/像素，实机可调）/ look sensitivity (degrees per pixel, tune in-game). */
    private static final double LOOK_SENS = 0.15;

    // ── 头栏拖动（批 2）/ header drag (batch 2) ──
    private final ArPanelDrag panelDrag = new ArPanelDrag();
    /** 最近一次投影到内容画布的坐标：拖动增量 = 相邻投影差。
     *  The latest projection onto the content canvas: a drag delta = consecutive projected positions. */
    private double lastCanvasX, lastCanvasY;
    private boolean hasLastCanvas;
    /** 最近一次指针射线与相机视线（拖动中滚轮调深后沿它重算落点）。
     *  The latest pointer ray and camera look (the wheel re-seats the target along it mid-drag). */
    private final Vector3f lastEye = new Vector3f();
    private final Vector3f lastDir = new Vector3f();
    private final Vector3f camLook = new Vector3f();
    private boolean hasLastRay;
    /** 本屏在内容面登记的编辑器画笔（关屏 / 撤屏时按引用撤销）。 / the editor painter this screen
     *  registers with the content surface (unregistered by reference on close / removal). */
    private final ArPanelContentSurface.ContentPainter editorPainter = this::paintEditorToSurface;

    public ArGraphScreen(ArPanelEntity panel) {
        super(Component.translatable("container." + SchematicCompute.MOD_ID + ".host_graph"),
            panel.getGraphPos());
        this.panelId = panel.getId();
    }

    // ── 图解析：自有宿主走 GraphBlockEntities.resolve（全设备类），三方宿主回落
    //    HostGraphView 适配器。HostGraphScreen 的 EditSessionTargets 路径对自有宿主
    //    解析不中（2026-12-25 实证：BE 失效自动关屏 → 打开一瞬即关）。
    //    Graph resolution: own hosts via GraphBlockEntities.resolve (all device
    //    classes); third-party hosts fall back to the HostGraphView adapter. The
    //    HostGraphScreen path misses own hosts (2026-12-25: the BE-invalid auto-close
    //    flashed the screen shut). ──

    /** 双路解析：自有宿主（GraphBlockEntity，全设备类）优先，三方宿主回落 HostGraphView。
     *  Dual resolution: own hosts (GraphBlockEntity, every device class) first,
     *  third-party hosts fall back to HostGraphView. */
    private io.github.y15173334444.create_schematic_compute.blocks.GraphBlockEntity ownHost() {
        if (minecraft == null || minecraft.level == null) return null;
        return io.github.y15173334444.create_schematic_compute.blocks.GraphBlockEntities
            .resolve(minecraft.level.getBlockEntity(blockPos));
    }

    private HostGraphView thirdHost() {
        if (minecraft == null || minecraft.level == null) return null;
        return io.github.y15173334444.create_schematic_compute.graph.EditSessionTargets
            .resolve(minecraft.level.getBlockEntity(blockPos)) instanceof HostGraphView v ? v : null;
    }

    @Override protected boolean isBlockEntityValid() {
        return ownHost() != null || thirdHost() != null;
    }

    @Override protected EditStateView getBE() {
        var own = ownHost();
        return own != null ? own : thirdHost();
    }

    @Override public NodeGraph getGraph() {
        var own = ownHost();
        if (own != null) return own.getNodeGraph();
        var third = thirdHost();
        return third != null ? third.getNodeGraph() : new NodeGraph();
    }

    @Override public boolean isRunning() {
        var own = ownHost();
        if (own != null) return own.isRunning();
        var third = thirdHost();
        return third != null && third.isRunning();
    }

    @Override public Map<Integer, Boolean> getFlipflopStates() {
        var own = ownHost();
        if (own != null) return own.getFlipflopStates();
        var third = thirdHost();
        return third != null ? third.getFlipflopStates() : null;
    }

    @Override public EvalSnapshot getCachedEvalSnapshot() {
        var own = ownHost();
        if (own != null) return own.getCachedEvalSnapshot();
        var third = thirdHost();
        return third != null ? third.getCachedEvalSnapshot() : null;
    }

    @Override
    public void toggleRunning(boolean start) {
        var own = ownHost();
        if (own != null) {
            own.setRunning(start);
            PacketDistributor.sendToServer(new BlueprintTogglePacket(own.getBlockPos(), start));
            return;
        }
        var third = thirdHost();
        if (third != null) {
            third.setRunning(start);
            PacketDistributor.sendToServer(new BlueprintTogglePacket(third.getBlockPos(), start));
        }
    }

    /** 面板实体（可能已不在世界）/ the panel entity (may be gone from the world). */
    private ArPanelEntity panel() {
        if (minecraft == null || minecraft.level == null) return null;
        return minecraft.level.getEntity(panelId) instanceof ArPanelEntity p ? p : null;
    }

    // ── 画布缝：逻辑画布尺寸（窗口像素 ÷ GUI scale，见 ArPanelViewMath 类注）。
    //    整数布局 = Window.getGuiScaledWidth/Height（向上取整，= Screen.width/height），与鼠标
    //    事件坐标同一套；正交投影与 UV 乘法用未取整的那份（ArPanelContentSurface.viewW/H）。
    //    物理 FBO 只在 AR 边界保留。
    //    The canvas seam: the logical canvas size (window pixels ÷ GUI scale, see the
    //    ArPanelViewMath class note). Integer layout = Window.getGuiScaledWidth/Height
    //    (rounded up, = Screen.width/height), the same set as mouse-event coordinates; the ortho
    //    projection and the UV product use the unrounded one (ArPanelContentSurface.viewW/H).
    //    The physical FBO survives only at the AR boundary. ──
    @Override public int canvasWidth() { return ArPanelContentSurface.layoutW(); }
    @Override public int canvasHeight() { return ArPanelContentSurface.layoutH(); }

    @Override
    public void added() {
        super.added(); // JOIN 协作会话 / join the collab session
        ArPanelContentSurface.setEditorPainter(panelId, editorPainter);
    }

    @Override
    public void tick() {
        // 面板实体离场（被清 / 追踪丢失）：收口并关屏——没有面板就没有内容面。
        // The panel entity left (cleared / untracked): wrap up and close — no panel, no surface.
        if (panel() == null) {
            onClose();
            return;
        }
        // 续租：按住不动也每 500ms 报一次当前目标（服务端拖动所有权 1.5s 失效）
        // Lease renewal: report the current target every 500 ms even when held still (the
        // server-side drag claim expires after 1.5 s).
        if (panelDrag.active() && panelDrag.leaseDue(System.currentTimeMillis())) {
            PacketDistributor.sendToServer(
                ArPanelMovePacket.move(panelId, panelDrag.x(), panelDrag.y(), panelDrag.z()));
        }
        super.tick();
    }

    @Override
    public void onClose() {
        finishPanelDrag();
        ArPanelContentSurface.clearEditorPainter(panelId, editorPainter);
        super.onClose(); // LEAVE + 保存临时视角书签 / leave + temp-view bookmark
    }

    /** 未经 onClose 的撤屏（外部 setScreen / 断开 / 切世界）：同样收口、撤销画笔登记。
     *  Removal without onClose (external setScreen / disconnect / world switch): wrap up the
     *  drag and unregister the painter all the same. */
    @Override
    public void removed() {
        finishPanelDrag();
        ArPanelContentSurface.clearEditorPainter(panelId, editorPainter);
        super.removed();
    }

    /**
     * 离屏画笔：与全屏渲染同层（画布本体 + 控件层），坐标全部在画布空间。
     * Offscreen painter: the same layers as the full-screen render (canvas body plus the
     * widget layer), all in canvas space.
     */
    private void paintEditorToSurface(GuiGraphics g, Minecraft mc, int w, int h) {
        int hx = (int) hoverX, hy = (int) hoverY;
        renderGraphCanvas(g, hx, hy, 0f);
        for (var r : renderables) r.render(g, hx, hy, 0f);
    }

    /** 全屏透明：内容全在世界面板上 / the full screen stays transparent; content lives on the world panel. */
    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        // 有意留空（不画背景/不画控件）：指针即系统光标，位置语义由面板命中换算承担。
        // Deliberately empty (no background, no widgets): the pointer is the OS cursor;
        // the panel hit conversion carries the position semantics.
    }

    // ── 输入映射 / input mapping ──

    @Override
    public void handleMouseMoved(double mx, double my) {
        if (isPerfTestRunning()) return;
        if (panelDrag.active()) {
            // 面板拖动期间画布输入隔离：只清 hover / canvas input stays isolated during a panel
            // drag: only the hover is cleared.
            clearHover();
            return;
        }
        if (looking) {
            applyLook(mx, my);
            return;
        }
        PanelHit hit = panelHit(mx, my);
        if (hit == null || !hit.onContent()) {
            // 出界只清 hover：哨兵不交给编辑器——mouseMoved 收到 -1000 会让拖动中的节点飞走。
            // 编辑器的拖动冻结在最后有效点，松手时按最后有效点收尾。
            // Off-panel only clears the hover: the sentinel never reaches the editor — a
            // mouseMoved fed -1000 sends a dragged node flying. The editor's drag freezes at the
            // last valid point and the release settles there.
            clearHover();
            return;
        }
        hoverX = hit.cx;
        hoverY = hit.cy;
        super.handleMouseMoved(hoverX, hoverY);
    }

    private void clearHover() {
        hoverX = ArPanelViewMath.OFF_PANEL;
        hoverY = ArPanelViewMath.OFF_PANEL;
    }

    @Override
    public boolean handleMouseClicked(double mx, double my, int btn) {
        if (isPerfTestRunning()) return true;
        if (panelDrag.active()) return true; // 面板拖动期间的点击一律吞掉 / clicks stay swallowed during a panel drag
        if (looking) return true; // 转视角期间吞点击 / swallow clicks while looking
        PanelHit hit = panelHit(mx, my);
        if (hit == null) return false;
        if (hit.onContent()) {
            rememberCanvas(hit);
            return super.handleMouseClicked(hit.cx, hit.cy, btn);
        }
        // 头栏带左键 = 抓面板（不进编辑器）/ left button on the header band = grab the panel
        // (never reaches the editor)
        if (btn == 0 && hit.onHeader()) {
            beginPanelDrag(hit);
            return true;
        }
        return false;
    }

    @Override
    public boolean handleMouseReleased(double mx, double my, int btn) {
        if (isPerfTestRunning()) return true;
        if (panelDrag.active()) {
            // 出界释放同样收口 / a release outside the panel wraps the drag up all the same
            if (btn == 0) finishPanelDrag();
            return true;
        }
        // 释放不被 Alt 转视角吞掉：进行中的编辑拖动必须收到松手（否则闩死在拖动态）。
        // A release is never swallowed by Alt look-around: an in-flight editor drag must receive
        // it (or it latches in the dragging state).
        PanelHit hit = panelHit(mx, my);
        boolean onContent = hit != null && hit.onContent();
        // 出界松手：用最后在面板上的画布点收尾——哨兵坐标不进编辑器的拖拽收尾
        //（连线落点 / 滚动条 / 多选提交都读松手坐标）。
        // Released off-panel: finish at the last on-panel canvas point — a sentinel never
        // reaches the editor's drag finishers (wire drop / scrollbars / multi-select commit
        // all read the release position).
        double[] r = ArPanelViewMath.releasePoint(hasLastCanvas, lastCanvasX, lastCanvasY,
            onContent, onContent ? hit.cx : 0, onContent ? hit.cy : 0);
        if (onContent) rememberCanvas(hit);
        return super.handleMouseReleased(r[0], r[1], btn);
    }

    @Override
    public boolean handleMouseDragged(double mx, double my, int btn, double dx, double dy) {
        if (isPerfTestRunning()) return true;
        if (panelDrag.active()) {
            if (btn == 0) dragPanel(mx, my);
            return true; // 面板拖动期间吞掉其余按键的拖动 / other buttons stay swallowed
        }
        if (looking) {
            applyLook(mx, my);
            return true;
        }
        PanelHit hit = panelHit(mx, my);
        // 出界：不转发（拖动冻结在最后在面板上的位置，哨兵不进节点拖拽）
        // Off-panel: not forwarded (the drag freezes at the last on-panel position; no
        // sentinel enters a node drag).
        if (hit == null || !hit.onContent()) return false;
        double[] d = hasLastCanvas
            ? ArPanelViewMath.projectedDelta(lastCanvasX, lastCanvasY, hit.cx, hit.cy)
            : new double[] {dx, dy};
        rememberCanvas(hit);
        hoverX = hit.cx;
        hoverY = hit.cy;
        return super.handleMouseDragged(hit.cx, hit.cy, btn, d[0], d[1]);
    }

    @Override
    public boolean handleMouseScrolled(double mx, double my, double sx, double sy) {
        if (isPerfTestRunning()) return true;
        if (panelDrag.active()) {
            // 拖动中滚轮 = 调深度（上滚拉近），沿本次滚轮的指针射线重算落点
            // Wheel during the drag = depth (scroll up pulls closer), re-seated along the ray
            // under this scroll event.
            if (pointerRay(mx, my) != null) {
                panelDrag.wheel(sy);
                panelDrag.update(lastEye, lastDir);
                applyDragTarget();
            }
            return true;
        }
        if (looking) return true;
        PanelHit hit = panelHit(mx, my);
        if (hit == null) return false;
        if (!hit.onContent()) return hit.onHeader(); // 头栏上滚轮不缩放 / no zoom on the header
        return super.handleMouseScrolled(hit.cx, hit.cy, sx, sy);
    }

    @Override
    public boolean handleKeyPressed(int key, int sc, int mod) {
        if (isPerfTestRunning()) return true;
        // Alt 按下 = 转视角开始；其余键盘（含字符进 EditBox）走默认路由。面板拖动中 Alt 不起作用。
        // Alt down = start look-around; other keys (chars into EditBoxes included) route
        // as usual. Alt stays inert while a panel drag is in progress.
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_ALT || key == org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT_ALT) {
            if (!panelDrag.active()) {
                looking = true;
                hasLastMouse = false;
            }
            return true;
        }
        return super.handleKeyPressed(key, sc, mod);
    }

    @Override
    public boolean handleKeyReleased(int key, int sc, int mod) {
        if (isPerfTestRunning()) return true;
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_ALT || key == org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT_ALT) {
            looking = false;
            return true;
        }
        return super.handleKeyReleased(key, sc, mod);
    }

    /** Alt 拖动转视角（照原版 turn 语义：dx 右为正、dy 下为正）。
     *  Alt-drag look-around (vanilla turn semantics: dx positive right, dy positive down). */
    private void applyLook(double mx, double my) {
        if (hasLastMouse && minecraft != null && minecraft.player != null) {
            minecraft.player.turn((mx - lastMx) * LOOK_SENS, (my - lastMy) * LOOK_SENS);
        }
        lastMx = mx;
        lastMy = my;
        hasLastMouse = true;
    }

    // ── 头栏拖动 / header drag ──

    /** 抓取：冻结相机平面（抓点深度）、记抓取偏移并锁定按下时的面板完整朝向，申请服务端所有权。
     *  Grab: freeze the camera plane (at grab depth), record grab offset and lock the panel's
     *  current full orientation on press, and claim server-side ownership. */
    private void beginPanelDrag(PanelHit hit) {
        ArPanelEntity p = panel();
        if (p == null || !hasLastRay) return;
        Vector3f center = displayCenter(p);
        Vector3f hitWorld = new Vector3f(lastDir).mul(hit.t).add(lastEye);
        if (!panelDrag.begin(lastEye, camLook, center, hitWorld, System.currentTimeMillis())) return;
        p.arPredict(center.x, center.y, center.z, p.arDisplayOrientation());
        PacketDistributor.sendToServer(ArPanelMovePacket.begin(panelId));
    }

    /** 拖动 / drag step. */
    private void dragPanel(double mx, double my) {
        if (pointerRay(mx, my) == null) return;
        panelDrag.update(lastEye, lastDir);
        applyDragTarget();
    }

    /** 把当前目标写进显示位（本地预测，保留按下时的完整朝向；实体位置不动），到节流点才发包。
     *  Write the current target into the display (local prediction, preserving the orientation
     *  captured on press; entity pos untouched); packet only at the pacing point. */
    private void applyDragTarget() {
        ArPanelEntity p = panel();
        if (p == null) return;
        p.arPredict(panelDrag.x(), panelDrag.y(), panelDrag.z(), p.arDisplayOrientation());
        if (panelDrag.pollStream(System.currentTimeMillis())) sendMove();
    }

    private void sendMove() {
        PacketDistributor.sendToServer(
            ArPanelMovePacket.move(panelId, panelDrag.x(), panelDrag.y(), panelDrag.z()));
    }

    /** 收口：最终落点必发（不经节流），结束本地预测——显示位滑回最新权威位、继续跟随同步。
     *  Wrap up: the final target always goes (never throttled) and the local prediction ends —
     *  the display glides back to the latest authoritative pose and keeps following sync. */
    private void finishPanelDrag() {
        if (!panelDrag.active()) return;
        ArPanelEntity p = panel();
        if (p != null) {
            var orient = p.arDisplayOrientation();
            PacketDistributor.sendToServer(
                ArPanelMovePacket.end(panelId, panelDrag.x(), panelDrag.y(), panelDrag.z()));
            p.arEndPrediction(orient);
        }
        panelDrag.end();
    }

    // ── 指针射线与面板命中 / pointer ray and panel hit ──

    /** 一次指针射线与面板平面求交的结果。 / One pointer-ray ∩ panel-plane result. */
    private static final class PanelHit {
        final double cx, cy;     // 内容画布坐标 / content canvas coords
        final float lx, ly;      // 面板局部坐标 / panel-local coords
        final float halfW, halfH;
        final float t;           // 射线参数 / ray parameter

        PanelHit(double cx, double cy, float lx, float ly, float halfW, float halfH, float t) {
            this.cx = cx; this.cy = cy; this.lx = lx; this.ly = ly;
            this.halfW = halfW; this.halfH = halfH; this.t = t;
        }

        boolean onContent() { return ArPanelViewMath.onContent(lx, ly, halfW, halfH); }

        boolean onHeader() { return ArPanelViewMath.onHeader(lx, ly, halfW, halfH); }
    }

    /**
     * 指针 → 相机射线。NDC 分母取整数逻辑尺寸（鼠标事件坐标同源，向上取整），射线纵横比取窗口
     * 物理宽高——与 {@code GameRenderer} 同构。顺带记下最近一次射线，供拖动中滚轮调深重算落点。
     * Pointer → camera ray. The NDC denominators are the integer logical size (the event space,
     * rounded up), the ray aspect the window's physical size — isomorphic to
     * {@code GameRenderer}. Also records the latest ray for the mid-drag wheel re-seat.
     *
     * @return 单位方向；窗口无效时 null / the unit direction; null for an invalid window
     */
    private Vector3f pointerRay(double mx, double my) {
        if (minecraft == null) return null;
        Camera cam = minecraft.gameRenderer.getMainCamera();
        var eye = cam.getPosition();
        double fov = minecraft.options.fov().get();
        Vector3f dir = ArPanelViewMath.pointerRay(mx, my,
            ArPanelContentSurface.layoutW(), ArPanelContentSurface.layoutH(),
            ArPanelContentSurface.canvasW(), ArPanelContentSurface.canvasH(), fov,
            cam.getLookVector(), cam.getUpVector(), cam.getLeftVector());
        if (dir == null) return null;
        lastEye.set((float) eye.x, (float) eye.y, (float) eye.z);
        lastDir.set(dir);
        camLook.set(cam.getLookVector());
        hasLastRay = true;
        return dir;
    }

    private void rememberCanvas(PanelHit hit) {
        lastCanvasX = hit.cx;
        lastCanvasY = hit.cy;
        hasLastCanvas = true;
    }

    /** 显示位中心（与 ArPanelRenderer 画的四边形同源）/ the displayed centre (the same source
     *  ArPanelRenderer draws). */
    private static Vector3f displayCenter(ArPanelEntity p) {
        return new Vector3f((float) p.arDisplayX(), (float) p.arDisplayY(), (float) p.arDisplayZ());
    }

    /**
     * 指针射线与面板平面求交 → 画布坐标 / 头栏带判定；射线不与平面相交返回 null。
     * 面板位置取显示位（与 ArPanelRenderer 画的四边形同源）。画布坐标 = UV × 未取整逻辑尺寸
     * （正交投影同式）。
     * Intersect the pointer ray with the panel plane → canvas coords / header-band test; null
     * when the ray misses the plane. The panel position is the display pose (the same source
     * ArPanelRenderer draws). Canvas coords = UV × unrounded logical size (the ortho expression).
     */
    private PanelHit panelHit(double mx, double my) {
        ArPanelEntity p = panel();
        if (p == null) return null;
        Vector3f dir = pointerRay(mx, my);
        if (dir == null) return null;

        // 完整显示基（含滚转，与 ArPanelRenderer 同源）
        // Full display basis (roll included; the same source ArPanelRenderer draws).
        ArPanelBasis.Basis basis = p.arDisplayBasis();
        Vector3f c = displayCenter(p);
        Vector3f localOrigin = new Vector3f(
            (float) (lastEye.x - c.x), (float) (lastEye.y - c.y), (float) (lastEye.z - c.z));
        float halfW = ArPanelEntity.PANEL_WIDTH / 2f;
        float halfH = halfW * ArPanelContentSurface.aspect();
        float[] loc = ArPanelBasis.rayPlaneLocal(localOrigin, dir, basis);
        if (loc == null) return null;
        if (ArPanelViewMath.onContent(loc[0], loc[1], halfW, halfH)) {
            double[] uv = ArPanelViewMath.uvFromLocal(loc[0], loc[1], halfW, halfH);
            double[] cv = ArPanelViewMath.canvasFromUv(uv[0], uv[1],
                ArPanelContentSurface.viewW(), ArPanelContentSurface.viewH());
            return new PanelHit(cv[0], cv[1], loc[0], loc[1], halfW, halfH, loc[2]);
        }
        return new PanelHit(ArPanelViewMath.OFF_PANEL, ArPanelViewMath.OFF_PANEL,
            loc[0], loc[1], halfW, halfH, loc[2]);
    }
}
