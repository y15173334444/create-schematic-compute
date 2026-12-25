package io.github.y15173334444.create_schematic_compute.client;

import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import io.github.y15173334444.create_schematic_compute.client.editor.AbstractGraphScreen;
import io.github.y15173334444.create_schematic_compute.client.editor.EditStateView;
import io.github.y15173334444.create_schematic_compute.client.editor.HostGraphView;
import io.github.y15173334444.create_schematic_compute.graph.EvalSnapshot;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.network.BlueprintTogglePacket;
import io.github.y15173334444.create_schematic_compute.client.renderer.ArPanelBasis;
import io.github.y15173334444.create_schematic_compute.client.renderer.ArPanelContentSurface;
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
 * 鼠标事件按「指针射线 ∩ 面板 quad → UV × 虚拟画布」换算成编辑器画布坐标。
 * The AR panel's interaction screen (free cursor): a transparent full-screen Screen whose
 * content lives on the world panel's offscreen surface; mouse events convert through
 * "pointer ray ∩ panel quad → UV × virtual canvas" into editor canvas coordinates.
 *
 * <p>生命周期与全屏编辑器同源（{@link HostGraphScreen}：JOIN/LEAVE、op 链路、BE 失效
 * 自动关闭、名单）；差别只在渲染落点（离屏画布 = {@code canvasWidth/Height} 小缝）与
 * 输入映射。转视角 = 按住 Alt 拖动（RMB/滚轮在编辑器里另有用途）。</p>
 * <p>The lifecycle shares the full-screen editor's ({@link HostGraphScreen}: JOIN/LEAVE,
 * the op pipeline, auto-close on BE loss, the allowance); only the render target (the
 * offscreen canvas via the {@code canvasWidth/Height} seam) and input mapping differ.
 * Look-around = hold Alt and drag (RMB/wheel already belong to the editor).</p>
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

    // ── 画布缝：离屏画布尺寸（= 窗口物理像素，见 ArPanelContentSurface.canvasW）
    //    The canvas seam: the offscreen size (= window pixels, see canvasW). ──
    @Override public int canvasWidth() { return ArPanelContentSurface.canvasW(); }
    @Override public int canvasHeight() { return ArPanelContentSurface.canvasH(); }

    @Override
    public void added() {
        super.added(); // JOIN 协作会话 / join the collab session
        ArPanelContentSurface.setContentPainter(this::paintEditorToSurface);
    }

    @Override
    public void onClose() {
        ArPanelContentSurface.resetContentPainter();
        super.onClose(); // LEAVE + 保存临时视角书签 / leave + temp-view bookmark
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
        if (looking) {
            applyLook(mx, my);
            return;
        }
        float[] uv = hitCanvas(mx, my);
        if (uv == null) {
            hoverX = -1000;
            hoverY = -1000;
            super.handleMouseMoved(-1000, -1000);
        } else {
            hoverX = uv[0];
            hoverY = uv[1];
            super.handleMouseMoved(hoverX, hoverY);
        }
    }

    @Override
    public boolean handleMouseClicked(double mx, double my, int btn) {
        if (isPerfTestRunning()) return true;
        if (looking) return true; // 转视角期间吞点击 / swallow clicks while looking
        float[] uv = hitCanvas(mx, my);
        if (uv == null) return false;
        return super.handleMouseClicked(uv[0], uv[1], btn);
    }

    @Override
    public boolean handleMouseReleased(double mx, double my, int btn) {
        if (isPerfTestRunning()) return true;
        if (looking) return true;
        float[] uv = hitCanvas(mx, my);
        if (uv == null) {
            super.handleMouseReleased(-1000, -1000, btn);
            return false;
        }
        return super.handleMouseReleased(uv[0], uv[1], btn);
    }

    @Override
    public boolean handleMouseDragged(double mx, double my, int btn, double dx, double dy) {
        if (isPerfTestRunning()) return true;
        if (looking) {
            applyLook(mx, my);
            return true;
        }
        float[] uv = hitCanvas(mx, my);
        if (uv == null) return false;
        hoverX = uv[0];
        hoverY = uv[1];
        // 增量按画布/窗口比例折算（绝对坐标已换算，增量还停留在窗口像素）
        // Deltas scale by the canvas/window ratio (absolute coords are converted; deltas
        // still live in window pixels).
        double s = canvasWidth() / (double) Math.max(1, minecraft.getWindow().getGuiScaledWidth());
        return super.handleMouseDragged(uv[0], uv[1], btn, dx * s, dy * s);
    }

    @Override
    public boolean handleMouseScrolled(double mx, double my, double sx, double sy) {
        if (isPerfTestRunning()) return true;
        if (looking) return true;
        float[] uv = hitCanvas(mx, my);
        if (uv == null) return false;
        return super.handleMouseScrolled(uv[0], uv[1], sx, sy);
    }

    @Override
    public boolean handleKeyPressed(int key, int sc, int mod) {
        if (isPerfTestRunning()) return true;
        // Alt 按下 = 转视角开始；其余键盘（含字符进 EditBox）走默认路由
        // Alt down = start look-around; other keys (chars into EditBoxes included) route
        // as usual.
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_ALT || key == org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT_ALT) {
            looking = true;
            hasLastMouse = false;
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

    /**
     * 指针射线与面板 quad 求交 → 画布坐标；不在面板上返回 null。
     * Intersect the pointer ray with the panel quad → canvas coords; null when off-panel.
     *
     * <p>射线从主相机出发：dir = look + right·(ndcX·tan(fov/2)·aspect) + up·(ndcY·tan(fov/2))，
     * {@code right = -left}（{@code Camera.getLeftVector} 给的是左）。面板基取实体
     * yRot/xRot（{@link ArPanelBasis#fromYawPitchDeg}，与实体视线同约定）。</p>
     * <p>The ray starts at the main camera: dir = look + right·(ndcX·tan(fov/2)·aspect) +
     * up·(ndcY·tan(fov/2)), with {@code right = -left} ({@code Camera.getLeftVector} is the
     * left). The basis comes from the entity's yRot/xRot (same convention as its look).</p>
     */
    private float[] hitCanvas(double mx, double my) {
        ArPanelEntity p = panel();
        if (p == null || minecraft == null) return null;
        Camera cam = minecraft.gameRenderer.getMainCamera();
        var eye = cam.getPosition();
        var pos = p.getPosition(0f);
        Vector3f look = cam.getLookVector();
        Vector3f up = cam.getUpVector();
        Vector3f left = cam.getLeftVector();

        int gw = minecraft.getWindow().getGuiScaledWidth();
        int gh = minecraft.getWindow().getGuiScaledHeight();
        if (gw <= 0 || gh <= 0) return null;
        double ndcX = mx / gw * 2.0 - 1.0;
        double ndcY = 1.0 - my / gh * 2.0;
        double tanHalf = Math.tan(Math.toRadians(minecraft.options.fov().get()) / 2.0);
        double aspect = (double) minecraft.getWindow().getScreenWidth()
            / Math.max(1, minecraft.getWindow().getScreenHeight());

        Vector3f dir = new Vector3f(look);
        dir.add(new Vector3f(left).mul((float) (-ndcX * tanHalf * aspect)));
        dir.add(new Vector3f(up).mul((float) (ndcY * tanHalf)));
        if (dir.lengthSquared() < 1e-12f) return null;
        dir.normalize();

        ArPanelBasis.Basis basis = ArPanelBasis.fromYawPitchDeg(p.getYRot(), p.getXRot());
        Vector3f localOrigin = new Vector3f(
            (float) (eye.x - pos.x), (float) (eye.y - pos.y), (float) (eye.z - pos.z));
        float halfW = ArPanelEntity.PANEL_WIDTH / 2f;
        float halfH = halfW * canvasHeight() / (float) canvasWidth();
        float[] uv = ArPanelBasis.rayUv(localOrigin, dir, basis, halfW, halfH);
        if (uv == null) return null;
        return new float[] {uv[0] * canvasWidth(), uv[1] * canvasHeight()};
    }
}
