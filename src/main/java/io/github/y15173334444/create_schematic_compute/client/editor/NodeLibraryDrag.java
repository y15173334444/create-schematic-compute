package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 节点库的「拖动建点」状态机 + 落点动画：从侧栏（或浮动菜单）的预览磁贴按下 → 阈值后拖出
 * 与磁贴**同尺寸**的节点虚影 → 松手在画布上落点，节点从预览尺寸缩放到画布尺寸
 * （ease-out-back 轻微过冲），同时一圈放大淡出的虚影（Apple 式「图标放大」余韵）。
 * The node library's drag-to-create state machine + drop animation: press a preview tile in
 * the sidebar (or the floating menu) → past the threshold a ghost at **exactly the tile's
 * size** follows the cursor → releasing on the canvas drops the node there, and the node
 * scales from the preview size to the canvas size (ease-out-back, a slight overshoot) while
 * a puff expands and fades behind it (the Apple-style "icon grows" afterimage).
 *
 * <p><b>为什么虚影是屏幕空间、缩放是图空间</b>：拖动期间要求「保持节点库节点预览的大小」，
 * 与相机的 zoom 无关，所以虚影直接按磁贴的预览缩放绘制；落点后动画作用在**真实节点**上
 * （Canvas 里已按 zoom 画好），起始倍率 = 预览缩放 / 当前相机缩放——首帧屏幕尺寸与虚影
 * 严丝合缝，之后收敛到 1。虚影 puff 只活在屏幕空间，锚点每帧经相机重映射。
 * <b>Why the ghost is screen-space and the scale is graph-space</b>: during the drag the
 * ghost must keep the tile's preview size regardless of camera zoom, so it is drawn at that
 * zoom directly; after the drop the animation rides the **real node** (already drawn at the
 * camera zoom), starting at previewZoom / cameraZoom — frame 0 is pixel-identical to the
 * ghost, then it converges to 1. The puff is a pure screen-space effect whose anchor is
 * re-mapped through the camera every frame.</p>
 */
final class NodeLibraryDrag {

    private final GraphEditor ed;

    /** 起拖阈值（屏幕像素）：小于它算一次点击，走旧的「落可见画布中心」路径。
     *  Drag threshold in screen px: below it the gesture is a click (the old
     *  "drop at the visible canvas centre" path). */
    private static final double DRAG_THRESHOLD = 3.0;
    /** 节点落点缩放动画时长 / drop scale-in duration */
    static final long SPAWN_MS = 230;
    /** 虚影放大淡出时长 / puff expand-fade duration */
    static final long PUFF_MS = 320;

    // ── 拖动状态 / drag state ──
    private boolean pressed;
    private boolean dragging;
    private NodeType type;
    private String customId;
    private GraphNode preview;
    private float previewZoom;
    private float grabDx, grabDy;
    private double pressX, pressY;
    private double curX, curY;

    // ── 落点动画 / drop animations ──
    /** 每个新节点的缩放动画起点（倍率在落点时刻定格，之后向 1 收敛）。
     *  Per-node scale-in start (the ratio is frozen at the drop instant, then converges to 1). */
    private final Map<Integer, Spawn> spawns = new HashMap<>();
    /** 放大淡出的虚影（屏幕空间效果，锚点是图坐标）。 / Expanding fading puffs (screen-space; graph anchors). */
    private final List<Puff> puffs = new ArrayList<>();

    /** 落点缩放：起始倍率 + 抓取点在**节点局部系**的位置（缩放轴心，随相机平移）。
     *  A drop scale-in: the start ratio plus the grabbed point in the **node-local frame**
     *  (the scaling pivot, which travels with the camera).
     *  @param startMs   动画起点 / animation start
     *  @param startScale 起始倍率 / start ratio
     *  @param localX    抓取点局部 X / grabbed point local X
     *  @param localY    抓取点局部 Y / grabbed point local Y */
    private record Spawn(long startMs, float startScale, float localX, float localY) {}

    /** 本帧交给渲染器的落点姿态（倍率 + 缩放轴心的局部位置）。
     *  This frame's drop pose for the renderer (scale + the pivot in node-local coords). */
    record SpawnPose(float scale, float localX, float localY) {}

    /** 虚影锚点是**磁贴预览盒的中心**（图坐标），放大时从预览盒中心向外扩。
     *  The puff anchor is the **tile-preview box's centre** (graph coords); it expands
     *  outward from there. */
    private record Puff(long startMs, float graphCX, float graphCY,
                        float w, float h, float headerH) {}

    NodeLibraryDrag(GraphEditor ed) { this.ed = ed; }

    // ══════════════ 拖动 / drag ══════════════

    boolean isPressed() { return pressed; }
    boolean isDragging() { return dragging; }

    /** 在预览磁贴上按下：记下磁贴的预览缩放与抓取偏移（虚影原点 = 按下点 − 抓取偏移）。
     *  Press on a preview tile: capture the tile's preview zoom and the grab offset (the
     *  ghost origin = press point − grab offset). */
    void press(NodeAddMenu.LibraryHit hit, double mx, double my) {
        pressed = true;
        dragging = false;
        type = hit.type();
        customId = hit.customId();
        previewZoom = hit.previewZoom();
        preview = new GraphNode(0, type, customId, 0f, 0f);
        grabDx = (float) mx - hit.previewX();
        grabDy = (float) my - hit.previewY();
        pressX = mx; pressY = my;
        curX = mx; curY = my;
    }

    /** 鼠标移动：越过阈值才进拖动（阈值前保持按下态，松手 = 点击）。返回 true = 本事件被消费。
     *  Mouse move: entering drag past the threshold (before it the press stays a click).
     *  Returns true while the gesture owns the event. */
    boolean drag(double mx, double my) {
        if (!pressed) return false;
        curX = mx; curY = my;
        if (!dragging) {
            double dx = mx - pressX, dy = my - pressY;
            if (dx * dx + dy * dy >= DRAG_THRESHOLD * DRAG_THRESHOLD) dragging = true;
        }
        return true;
    }

    /** 松手：未过阈值 = 点击建点（旧落位）；拖出后在画布上落点（落在侧栏浮窗/图标条上 = 取消）。
     *  Release: below the threshold it is a click-add (the old placement); after a drag it
     *  drops on the canvas (releasing over a sidebar flyout / the rail cancels). */
    boolean release(double mx, double my, int btn) {
        if (!pressed) return false;
        boolean wasDragging = dragging;
        NodeType t = type;
        String cid = customId;
        float zoom = previewZoom;
        float gdx = grabDx, gdy = grabDy;
        clearGesture();
        if (btn != 0) return true;
        if (!wasDragging) {
            ed.addNodeFromLibraryClick(t, cid, zoom, mx, my);
            return true;
        }
        // 落回侧栏 / 浮动菜单 = 取消（与拖拽手势的「放开回原处」直觉一致）。
        // Released back over the sidebar / the floating menu = cancel (matching the
        // "drop it back" gesture).
        if (ed.sidebar.overFlyout(mx, my) || (ed.showMenu && ed.renderer.isMenuHit(mx, my))) return true;
        // 抓取点（预览像素 → 节点局部像素），落点 = 画布尺寸下的左上角——缩放轴心
        // 就落在光标上，节点绕抓取点长大，不会相对光标往右下跑。
        // The grabbed point (preview px → node-local px); the origin is the canvas-size
        // top-left, so the scaling pivot sits on the cursor and the node grows around it
        // instead of drifting down-right of the cursor.
        float localX = gdx / Math.max(0.01f, zoom);
        float localY = gdy / Math.max(0.01f, zoom);
        ed.addNodeFromLibraryAt(t, cid,
            dropScreenOrigin(mx, localX, ed.zoom), dropScreenOrigin(my, localY, ed.zoom),
            zoom, localX, localY);
        return true;
    }

    void cancel() { clearGesture(); }

    // 旁观虚影只复用绘制，不模拟按下或松手，不轮询本机鼠标。
    // Reuse ghost painting without generating presses, releases or polling the viewer's mouse.
    void capturePanel(net.minecraft.nbt.CompoundTag tag) {
        if (!dragging || preview == null) return;
        tag.putString("ghost", type.id);
        if (customId != null) tag.putString("custom", ArGraphPresentation.limit(customId, 128));
        tag.putFloat("gx", (float) curX - grabDx);
        tag.putFloat("gy", (float) curY - grabDy);
        tag.putFloat("gz", previewZoom);
    }

    void applyPanel(net.minecraft.nbt.CompoundTag tag) {
        clearGesture();
        var nodeType = NodeType.BY_ID.get(tag.getString("ghost"));
        if (nodeType == null) return;
        String id = nodeType == NodeType.CUSTOM ? ArGraphPresentation.limit(tag.getString("custom"), 128) : null;
        preview = new GraphNode(0, nodeType, id, 0, 0);
        curX = ArGraphPresentation.coord(tag.getFloat("gx"));
        curY = ArGraphPresentation.coord(tag.getFloat("gy"));
        previewZoom = Math.clamp(ArGraphPresentation.coord(tag.getFloat("gz")), 0.1f, 2f);
    }

    private void clearGesture() {
        pressed = false;
        dragging = false;
        type = null;
        customId = null;
        preview = null;
        previewZoom = 0f;
        grabDx = grabDy = 0f;
    }

    // ══════════════ 渲染 / render ══════════════

    /** 拖动中的虚影（最后绘制，盖在侧栏与菜单之上；磁贴预览同尺寸）。
     *  The dragged ghost (drawn last, above the sidebar and menu; the tile's preview size). */
    void renderGhost(GuiGraphics g) {
        if (ed.spectatorView()) {
            if (preview != null) paintGhost(g);
            return;
        }
        if (!pressed) return;
        // 松手丢失自愈：窗口失焦 / 切屏时 GLFW 可能不派发 mouseReleased——每帧轮询物理
        // 左键态，抬起即取消（与平移的自愈同口径）。虚影不得跨帧残留在画布上。
        // Lost-release self-heal: a window blur / screen switch can swallow the release —
        // poll the physical left button every frame and cancel once it is up (the same
        // discipline as the pan self-heal). A ghost must never outlive its frame.
        long win = Minecraft.getInstance().getWindow().getWindow();
        if (GLFW.glfwGetMouseButton(win, GLFW.GLFW_MOUSE_BUTTON_LEFT) != GLFW.GLFW_PRESS) {
            clearGesture();
            return;
        }
        if (!dragging || preview == null) return;
        paintGhost(g);
    }

    private void paintGhost(GuiGraphics g) {
        float x = (float) curX - grabDx, y = (float) curY - grabDy;
        float w = NodeRenderer.nw(preview) * previewZoom;
        float h = NodeRenderer.nh(preview) * previewZoom;
        // 轻微投影（2px 偏移的暗色底），让虚影从画布上「浮起来」。
        // A light drop shadow (2px offset) lifts the ghost off the canvas.
        g.fill((int) x + 1, (int) y + 2, (int) (x + w) + 3, (int) (y + h) + 4, 0x33000000);
        NodeRenderer.renderPreviewNodes(g,
            v -> x + v * previewZoom, v -> y + v * previewZoom, previewZoom,
            List.of(preview), null, Map.of(), ed.spectatorView());
    }

    /** 落点虚影：从节点位置向外放大、渐隐（在节点之前绘制，节点缩放时正好从它里面长出来）。
     *  Drop puffs: expand outward from the node and fade (drawn before the nodes so the
     *  scaling node grows out of them). */
    void renderDropPuffs(GuiGraphics g) {
        if (puffs.isEmpty()) return;
        long now = System.currentTimeMillis();
        for (Iterator<Puff> it = puffs.iterator(); it.hasNext(); ) {
            Puff p = it.next();
            float t = (now - p.startMs()) / (float) PUFF_MS;
            if (t >= 1f) { it.remove(); continue; }
            if (t < 0f) continue;
            float s = 1f + 0.5f * easeOutCubic(t);
            float w = p.w() * s, h = p.h() * s;
            // 以预览盒中心为轴放大（Apple 式图标放大以中心扩散）。
            // Expand about the preview-box centre (the Apple icon-grow reads from the centre).
            float cx = ed.c2sX(p.graphCX());
            float cy = ed.c2sY(p.graphCY());
            int alpha = (int) (0x55 * (1f - t));
            if (alpha <= 0) continue;
            int x0 = Math.round(cx - w / 2f), y0 = Math.round(cy - h / 2f);
            int x1 = Math.round(cx + w / 2f), y1 = Math.round(cy + h / 2f);
            g.fill(x0, y0, x1, y1, NodeRenderer.withAlpha(NodeRenderer.CN(), alpha));
            int headerH = Math.max(1, Math.round(p.headerH() * s));
            g.fill(x0, y0, x1, y0 + headerH, NodeRenderer.withAlpha(NodeRenderer.CH(), alpha));
            g.renderOutline(x0, y0, x1 - x0, y1 - y0, NodeRenderer.withAlpha(NodeRenderer.CB(), alpha));
        }
    }

    // ══════════════ 落点缩放 / drop scale ══════════════

    /** 登记一个新节点的落点动画：起始倍率 = 预览缩放 / 相机缩放（首帧与虚影同屏尺寸）。
     *  Register a freshly dropped node's scale-in: start = previewZoom / cameraZoom
     *  (frame 0 is the ghost's on-screen size). */
    void beginSpawn(GraphNode node, float previewZoom, float canvasZoom, float localX, float localY) {
        if (node == null) return;
        float start = spawnStartScale(previewZoom, canvasZoom);
        float previewW = NodeRenderer.nw(node) * previewZoom;
        float previewH = NodeRenderer.nh(node) * previewZoom;
        // 预览盒中心 → 图坐标（c2s/ s2c 都是「图 × zoom + 平移」，所以除以相机缩放）。
        // Preview-box centre → graph coords (c2s / s2c are both graph × zoom + translate,
        // hence the division by the camera zoom).
        float inv = 1f / Math.max(0.01f, canvasZoom);
        spawns.put(node.id, new Spawn(System.currentTimeMillis(), start, localX, localY));
        puffs.add(new Puff(System.currentTimeMillis(),
            node.x + previewW * 0.5f * inv, node.y + previewH * 0.5f * inv,
            previewW, previewH, NodeRenderer.HH * previewZoom));
    }

    /** 服务端改号后继续原落点动画。 / Keep the drop animation across server ID assignment. */
    void remapSpawn(int oldId, int newId) {
        var spawn = spawns.remove(oldId);
        if (spawn != null) spawns.put(newId, spawn);
    }

    /** 本帧各在建节点的落点姿态（倍率 + 轴心）；顺带清理过期登记。
     *  This frame's drop pose per spawning node (scale + pivot); expired entries are pruned. */
    Map<Integer, SpawnPose> spawnPoses() {
        if (spawns.isEmpty()) return Map.of();
        long now = System.currentTimeMillis();
        spawns.entrySet().removeIf(e -> now - e.getValue().startMs() >= SPAWN_MS);
        if (spawns.isEmpty()) return Map.of();
        Map<Integer, SpawnPose> out = new HashMap<>(spawns.size());
        for (var e : spawns.entrySet()) {
            Spawn s = e.getValue();
            float t = Math.max(0f, Math.min(1f, (now - s.startMs()) / (float) SPAWN_MS));
            float scale = s.startScale() + (1f - s.startScale()) * easeOutBack(t);
            out.put(e.getKey(), new SpawnPose(scale, s.localX(), s.localY()));
        }
        return out;
    }

    /** 清理所有动画（关屏 / 换图 / 清场）。 / Drop every animation (screen close / graph swap / teardown). */
    void clear() {
        clearGesture();
        spawns.clear();
        puffs.clear();
    }

    /** 供测试/诊断：当前是否还有落点动画在跑。 / Test/diagnostic: whether a drop animation is running. */
    boolean hasDropAnimation() { return !spawns.isEmpty() || !puffs.isEmpty(); }

    /** 本帧仍有效的动画节点集（GraphEditor 切图清理用）。 / Live animated node ids (GraphEditor prunes on graph swaps). */
    Set<Integer> animatedNodeIds() { return spawns.keySet(); }

    /** 落点动画起始倍率（纯函数，headless 可测）：相机缩放下限 0.125、预览上限 0.9 →
     *  最极端倍率 7.2；上限放到 8 让首帧仍等于虚影。这是「松手瞬间节点屏幕尺寸 =
     *  拖动虚影尺寸」的契约式表达。
     *  Drop-animation start ratio (pure, headless-testable): the camera floor is 0.125 and
     *  the preview ceiling 0.9 → an extreme ratio of 7.2; the cap of 8 keeps frame 0
     *  exactly equal to the ghost. This is the "on release the node's screen size = the
     *  drag ghost's size" contract in one place. */
    static float spawnStartScale(float previewZoom, float canvasZoom) {
        float start = previewZoom / Math.max(0.01f, canvasZoom);
        return Math.max(0.1f, Math.min(start, 8f));
    }

    /** 落点屏幕原点（纯函数）：画布尺寸下的左上角 = 光标 − 抓取点 × 相机缩放。
     *  配合「以光标为轴缩放」，首帧节点框恰好回到虚影位置（拖动虚影原点 =
     *  光标 − 抓取点 × 预览缩放）。
     *  Drop screen origin (pure): the canvas-size top-left = cursor − grabbed point ×
     *  camera zoom. Together with "scale about the cursor" frame 0 lands exactly on the
     *  ghost (ghost origin = cursor − grabbed point × preview zoom). */
    static float dropScreenOrigin(double cursor, float grabLocal, float canvasZoom) {
        return (float) (cursor - grabLocal * canvasZoom);
    }

    // ══════════════ 曲线 / easing ══════════════

    static float easeOutCubic(float t) {
        float u = 1f - t;
        return 1f - u * u * u;
    }

    /** 轻微过冲的 ease-out-back（t=1 回到 1；峰值约 1.10）。 / Mild ease-out-back (returns to 1; peak ≈ 1.10). */
    static float easeOutBack(float t) {
        final float c1 = 1.70158f, c3 = c1 + 1f;
        float u = t - 1f;
        return 1f + c3 * u * u * u + c1 * u * u;
    }
}
