package io.github.y15173334444.create_schematic_compute.client.renderer;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexSorting;
import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import io.github.y15173334444.create_schematic_compute.client.ArGraphScreen;
import io.github.y15173334444.create_schematic_compute.client.ArPanelCadence;
import io.github.y15173334444.create_schematic_compute.client.ArPanelSpectatorView;
import io.github.y15173334444.create_schematic_compute.client.ArPanelStreams;
import io.github.y15173334444.create_schematic_compute.client.editor.EditorPerfSettings;
import io.github.y15173334444.create_schematic_compute.entity.ArPanelEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.neoforged.neoforge.client.GlStateBackup;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * AR 图面板内容面：GUI 阶段把内容画进离屏 {@link TextureTarget}，供世界 quad 采样。
 * The AR panel content surface: paints content into an offscreen {@link TextureTarget} at the
 * GUI stage, for the world quad to sample.
 *
 * <p><b>与 {@code monitor-hud-mode-design.md} §八 FBO 弃用案的区分</b>（方案 D7）：该案两坑是
 * 「世界渲染阶段写 FBO → Sodium/Veil 重置视口」与「批处理 BER 采样渲染目标纹理无输出」。本类把
 * FBO <b>写入</b>放在 GUI 阶段（世界管线已收工，避开坑 1）；坑 2 的采样经
 * {@code glCopyTexSubImage2D} 复制到普通纹理再采样（批 0 实机定案的降级链 ②）。</p>
 * <p><b>Distinction from the FBO rejection in {@code monitor-hud-mode-design.md} §8</b> (plan
 * D7): those two failures were "writing the FBO during the world stage → Sodium/Veil reset the
 * viewport" and "sampling a render-target texture in the batched BER shows nothing". This class
 * writes the FBO at the <b>GUI stage</b> (the world pipeline has finished, dodging failure 1);
 * failure 2 is dodged by copying into a plain texture via {@code glCopyTexSubImage2D} (fallback
 * chain step 2, the batch-0 in-game verdict).</p>
 *
 * <p><b>两个尺寸（批 2 定案）</b>：物理画布 = 离屏 FBO / 复制纹理 = <b>窗口物理像素</b>（Veil 4.0
 * 重编原版 shader、绘制变换以窗口尺寸为界，画布大于窗口的部分被裁掉——2026-12-25 FBO 网格实证）；
 * 逻辑画布 = 编辑正交投影 / 控件布局 / scissor / UV 换算 = <b>窗口像素 ÷ GUI scale</b>（与原版 GUI
 * pass 及 {@code GuiGraphics.applyScissor} 的预期一致，见 {@link ArPanelViewMath}）。两者只在本类的
 * AR 边界相接。</p>
 * <p><b>Two sizes (batch 2)</b>: the physical canvas = the offscreen FBO / copy texture = <b>window
 * pixels</b> (Veil 4.0, nested in Sable, recompiles the vanilla shaders and bounds the draw
 * transform by the window size — anything beyond is clipped; proven by the 2026-12-25 FBO grid);
 * the logical canvas = the editor ortho projection / widget layout / scissor / UV conversion =
 * <b>window pixels ÷ GUI scale</b> (matching the vanilla GUI pass and what
 * {@code GuiGraphics.applyScissor} expects, see {@link ArPanelViewMath}). The two meet only at
 * this class — the AR boundary.</p>
 *
 * <p>入选的面板依次写入同一张 FBO，每块板保留独立复制纹理供 HUD 逐帧采样。
 * 编辑器每帧更新，{@link ArPanelSpectatorView} 在交互期间逐帧采样插值，空闲时降至 10 FPS。
 * 落选即释放该板的纹理。</p>
 * <p>Selected panels paint into one FBO in turn. Each owns a separate copy for the HUD to
 * sample every frame. Editors and active spectators redraw every local frame, interpolating
 * remote motion between packets. Idle panels refresh at 10 FPS. Deselection releases the copy immediately.</p>
 */
public final class ArPanelContentSurface {

    private ArPanelContentSurface() {}

    // 空屏与离屏画布共用底色。 / Blank panels use the same background as the offscreen canvas.
    static final float BG_R = 0.06f, BG_G = 0.08f, BG_B = 0.14f, BG_A = 0.92f;

    /** 物理画布尺寸 = 窗口物理像素。
     *  Physical canvas size = the window's physical pixels. */
    public static int canvasW() {
        return Math.max(2, Minecraft.getInstance().getWindow().getWidth());
    }

    public static int canvasH() {
        return Math.max(2, Minecraft.getInstance().getWindow().getHeight());
    }

    /** 逻辑画布宽 = 窗口像素 ÷ GUI scale（GameRenderer 的 GUI 正交投影同式）。
     *  Logical canvas width = window pixels ÷ GUI scale (the GameRenderer GUI ortho expression). */
    public static double viewW() {
        return canvasW() / Minecraft.getInstance().getWindow().getGuiScale();
    }

    public static double viewH() {
        return canvasH() / Minecraft.getInstance().getWindow().getGuiScale();
    }

    /**
     * 整数逻辑尺寸 = {@code Window.getGuiScaledWidth/Height}（1.21.1 向上取整）：与鼠标事件坐标、
     * {@code Screen.width/height} 同一套，是控件布局与指针射线 NDC 分母的尺寸。奇数窗口下与
     * {@link #viewW()} 的向下取整不等（1441×813 @3：481 对 480），不得混用。
     * Integer logical size = {@code Window.getGuiScaledWidth/Height} (rounded up in 1.21.1): the
     * same set as mouse-event coordinates and {@code Screen.width/height}, used for widget layout
     * and as the pointer ray's NDC denominators. On odd windows it differs from truncating
     * {@link #viewW()} (1441×813 at scale 3: 481 vs 480) — never mix them.
     */
    public static int layoutW() {
        return Minecraft.getInstance().getWindow().getGuiScaledWidth();
    }

    public static int layoutH() {
        return Minecraft.getInstance().getWindow().getGuiScaledHeight();
    }

    /** 面板纵横比（高/宽）：物理与逻辑同比，渲染 quad 与命中换算共用。
     *  Panel aspect (height/width): identical for the physical and logical sizes; the quad and
     *  the hit conversion share it. */
    public static float aspect() {
        return canvasH() / (float) canvasW();
    }

    /** 纹理路径前缀 / the texture path prefix. */
    private static final String TEXTURE_PATH = "ar_panel_content";

    /** 旧单位置（仅 {@code EntityRenderer.getTextureLocation} 接口占位）。
     *  The legacy single location (only a placeholder for {@code EntityRenderer.getTextureLocation}). */
    public static final ResourceLocation TEXTURE_LOCATION =
        ResourceLocation.fromNamespaceAndPath(SchematicCompute.MOD_ID, TEXTURE_PATH);

    /** HUD 只采样本帧入选面板。未入选的查询不分配资源。
     *  The HUD only samples selected panels. Looking up an absent panel allocates nothing. */
    public static @Nullable ResourceLocation textureLocation(int entityId) {
        Surface surface = surfaces.get(entityId);
        return surface == null ? null : surface.location;
    }

    /** 内容画笔：入参为已绑好的 FBO 上下文与逻辑画布尺寸（画笔只管画，不管绑定/投影）。
     *  Content painter: receives a GuiGraphics already targeting the FBO plus the logical canvas
     *  size (it only paints; binding and projection are not its business). */
    @FunctionalInterface
    public interface ContentPainter {
        void paint(GuiGraphics g, Minecraft mc, int width, int height);
    }

    enum Refresh { EDITOR, ACTIVE, IDLE }
    private static final int IDLE_HZ = 10;

    private static final GlStateBackup HUD_STATE = new GlStateBackup();
    private static TextureTarget target;

    /** 独立复制纹理的 GL id 由 TextureManager.release 经 AbstractTexture.releaseId 释放。
     *  TextureManager.release calls AbstractTexture.releaseId to free this panel's copy. */
    static final class Surface extends AbstractTexture {
        final int slot;
        final ResourceLocation location;
        private int physW, physH;
        private double guiScale;
        private ContentPainter lastPainter;
        private Refresh lastRefresh;
        private final ArPanelCadence idleCadence = new ArPanelCadence();
        private boolean repaintDue;

        private Surface(int slot) {
            this.slot = slot;
            this.location = TEXTURE_LOCATION.withSuffix("/" + slot);
        }

        @Override public void load(ResourceManager manager) {
            // 内容来自离屏复制，无资源文件。 / Content comes from the FBO, with no file to load.
        }

        private void bindForWrite(int w, int h) {
            bind();
            if (physW == w && physH == h) return;
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, w, h, 0,
                GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        }

        private boolean matches(ContentPainter painter, Refresh refresh, int w, int h, double scale) {
            return painter == lastPainter && refresh == lastRefresh && w == physW && h == physH && scale == guiScale;
        }

        boolean needsPaint(ContentPainter painter, Refresh refresh, long nowNs, int w, int h, double scale) {
            if (refresh != Refresh.IDLE || !matches(painter, refresh, w, h, scale)) return true;
            // due 会推进时间。复制失败时下一帧仍需重试。 / due advances the clock. Retry until the copy succeeds.
            if (!repaintDue) repaintDue = idleCadence.due(nowNs, IDLE_HZ);
            return repaintDue;
        }

        // 进入空闲、更换画笔或调整窗口时重置空闲计时，常规刷新保持原节拍。
        // Start a new idle interval on entry, painter change or resize. Regular paints retain their phase.
        void painted(ContentPainter painter, Refresh refresh, long nowNs, int w, int h, double scale) {
            if (refresh == Refresh.IDLE && !matches(painter, refresh, w, h, scale)) {
                idleCadence.reset();
                idleCadence.due(nowNs, IDLE_HZ);
            }
            repaintDue = false;
            lastPainter = painter;
            lastRefresh = refresh;
            physW = w;
            physH = h;
            guiScale = scale;
        }
    }

    private static final Map<Integer, Surface> surfaces = new HashMap<>();

    /** NeoForge 按纹理路径永久缓存 RenderType，复用空闲槽位可限制路径总数。
     *  NeoForge memoizes RenderTypes by texture path. Reuse free slots to bound that cache. */
    static Surface surfaceFor(int panelId) {
        return surfaces.computeIfAbsent(panelId, ignored -> {
            // 调低上限时保留的纹理可能仍在高编号槽。 / Surviving textures may keep high slots after a limit decrease.
            boolean[] used = new boolean[EditorPerfSettings.MAX_AR_PANEL_CONTENT];
            for (Surface s : surfaces.values()) used[s.slot] = true;
            for (int slot = 0; slot < used.length; slot++) {
                if (!used[slot]) return new Surface(slot);
            }
            throw new IllegalStateException("AR panel selection exceeds the available texture slots");
        });
    }

    /** 有交互屏的面板 → 编辑器画笔（ArGraphScreen 注册）。 / panels with an interaction screen →
     *  the editor painter (registered by ArGraphScreen). */
    private static final Map<Integer, ContentPainter> editorPainters = new HashMap<>();
    /** 其余面板 → 旁观画笔（逐面板缓存）。 / every other panel → the spectator painter (cached per panel). */
    private static final Map<Integer, ContentPainter> spectators = new HashMap<>();

    /** 交接或退订后弃用旧画笔，下一帧立即重绘，避免在刷新间隔内显示前任的草稿。
     *  Drop the previous painter on handoff or unsubscribe so the next frame cannot reuse its drafts. */
    public static void discardSpectator(int panelId) {
        spectators.remove(panelId);
    }

    /** 注册交互屏画笔（屏 added() 调用）。 / Register the interaction-screen painter (from the
     *  screen's added()). */
    public static void setEditorPainter(int panelId, ContentPainter painter) {
        discardSpectator(panelId);
        editorPainters.put(panelId, painter);
    }

    /** 撤销注册：只清自己登记的那一个（新旧屏竞态下不误清后来者）。
     *  Unregister: only clears the very painter registered (a newer screen's registration is
     *  never cleared by mistake). */
    public static void clearEditorPainter(int panelId, ContentPainter painter) {
        editorPainters.remove(panelId, painter);
    }

    /** 离屏面数量（测试观测面）。 / Surface count (test observation). */
    public static int surfaceCount() { return surfaces.size(); }

    /** 编辑器画笔登记数（测试观测面）。 / Editor-painter registration count (test observation). */
    static int editorPainterCount() { return editorPainters.size(); }

    /** 旁观画笔缓存数（测试观测面）。 / Cached spectator count (test observation). */
    static int spectatorCount() { return spectators.size(); }

    /**
     * 释放落选板的旁观画笔和纹理槽位。编辑器由屏幕按引用撤销，不能由渲染名单决定寿命。
     * Drop unselected spectators and texture slots. The screen unregisters its editor by
     * reference, independently of the rendering selection.
     */
    static List<ResourceLocation> reconcile(Set<Integer> selected) {
        List<ResourceLocation> stale = new ArrayList<>();
        surfaces.entrySet().removeIf(entry -> {
            if (selected.contains(entry.getKey())) return false;
            stale.add(entry.getValue().location);
            return true;
        });
        spectators.keySet().retainAll(selected);
        return stale;
    }

    /**
     * 面板的画笔：有交互屏走编辑器登记，否则取旁观画笔（逐面板缓存，经工厂惰性建）。
     * The panel's painter: the editor registration when an interaction screen is open, else the
     * spectator painter (cached per panel, built lazily through the factory).
     */
    static ContentPainter painterFor(int panelId, boolean focused,
                                     java.util.function.Function<Integer, ContentPainter> spectatorFactory) {
        ContentPainter ed = focused ? editorPainters.get(panelId) : null;
        if (ed != null) return ed;
        return spectators.computeIfAbsent(panelId, spectatorFactory);
    }

    /**
     * 每帧入口（{@code RenderGuiEvent.Pre}）：只更新到期的内容面，几何仍每帧绘制。
     * Per-frame entry ({@code RenderGuiEvent.Pre}): refresh only due textures. Geometry draws every frame.
     */
    public static void renderAll(Minecraft mc, List<ArPanelEntity> panels) {
        if (panels.isEmpty() && surfaces.isEmpty() && target == null) return;
        Set<Integer> selected = new HashSet<>();
        for (var p : panels) selected.add(p.getId());
        for (var location : reconcile(selected)) mc.getTextureManager().release(location);
        if (panels.isEmpty()) {
            releaseTarget(mc);
            return;
        }

        final long nowNs = System.nanoTime();
        final int cw = canvasW(), ch = canvasH();
        final double scale = mc.getWindow().getGuiScale();
        // 与 GameRenderer 的 GUI pass 同式的正交投影（未取整逻辑尺寸）
        // The same ortho projection as GameRenderer's GUI pass (the unrounded logical size).
        final float vw = (float) viewW(), vh = (float) viewH();
        // 画笔的整数布局尺寸 = Screen.width/height（向上取整的那一套）
        // The painter's integer layout size = Screen.width/height (the rounded-up set).
        final int iw = layoutW(), ih = layoutH();
        // 即使复用全部旁观纹理，接下来的四边形也会切换深度目标，先提交主目标的顶点。
        // Even if every copy is reused, the quad pass switches depth targets. Drain the main batch first.
        mc.renderBuffers().bufferSource().endBatch();
        for (var p : panels) {
            int id = p.getId();
            Surface s = surfaceFor(id);
            // 实体 id 可能已被新实体复用，切勿画出旧实体的交互屏或旁观图。
            // Entity ids can be reused. Never paint the prior entity's editor or spectator.
            if (spectators.get(id) instanceof ArPanelSpectatorView old && !old.shows(p))
                spectators.remove(id);
            boolean editing = mc.screen instanceof ArGraphScreen ar && ar.targets(p);
            ContentPainter painter = painterFor(id, editing, ignored -> new ArPanelSpectatorView(p));
            Refresh refresh = editing ? Refresh.EDITOR : ArPanelStreams.active(p) ? Refresh.ACTIVE : Refresh.IDLE;
            if (!s.needsPaint(painter, refresh, nowNs, cw, ch, scale)) continue;
            if (s.lastPainter == null) mc.getTextureManager().register(s.location, s);
            paint(mc, s, painter, vw, vh, iw, ih);
            s.painted(painter, refresh, nowNs, cw, ch, scale);
        }
    }

    /**
     * 绑 FBO → 清屏 → GUI 正交投影 → 画笔 → 复制到采样纹理 → 解绑回主目标。投影与目标的
     * 保存 / 恢复是硬要求——半路丢失主目标绑定会把后续 GUI/HUD 画进 FBO。
     * Bind the FBO → clear → GUI ortho projection → painter → copy into the sampling texture →
     * unbind back to the main target. Saving / restoring the projection and target is a hard
     * requirement — losing the main-target binding mid-frame would paint the rest of the
     * GUI/HUD into the FBO.
     */
    private static void paint(Minecraft mc, Surface s, ContentPainter painter,
                              float vw, float vh, int iw, int ih) {
        final int cw = canvasW(), ch = canvasH();
        Matrix4f prevProj = RenderSystem.getProjectionMatrix();
        var prevSort = RenderSystem.getVertexSorting();
        int previousUnit = GlStateManager._getActiveTexture();
        int previousTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        int unpack = GL11.glGetInteger(GL21.GL_PIXEL_UNPACK_BUFFER_BINDING);
        RenderSystem.backupGlState(HUD_STATE);
        int[] scissor = HUD_STATE.scissorEnabled ? new int[4] : null;
        if (scissor != null) GL11.glGetIntegerv(GL11.GL_SCISSOR_BOX, scissor);
        var mv = RenderSystem.getModelViewStack();
        mv.pushMatrix();
        try {
            // 原版建纹理传空指针。若残留 PBO，这个参数会变成缓冲区偏移。
            // Vanilla allocates texture storage with a null pointer. A bound PBO would turn it into an offset.
            if (unpack != 0) GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, 0);
            // scissor 必须先关：clear 本身受 scissor 态影响，遗留的裁剪框会把清屏一起裁掉。
            // The scissor must be off first: clear itself is scissored, so a leftover clip rect
            // would cut the clear too.
            RenderSystem.disableScissor();
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.depthMask(true);
            if (target == null) target = new TextureTarget(cw, ch, true, Minecraft.ON_OSX);
            else if (target.width != cw || target.height != ch) target.resize(cw, ch, Minecraft.ON_OSX);
            target.setClearColor(BG_R, BG_G, BG_B, BG_A);
            target.clear(Minecraft.ON_OSX);
            // 原版 RenderTarget.clear 末尾 unbindWrite() 回默认帧缓冲——清完必须重绑共享 FBO，
            // 否则画笔画进主目标、复制读的是默认帧缓冲（多板时串到别板/主画面）。
            // Vanilla RenderTarget.clear ends with unbindWrite() back to the default framebuffer —
            // re-bind the shared FBO after clearing, or the painter draws into the main target
            // and the copy reads the default framebuffer (with several panels: the wrong board /
            // the main picture).
            target.bindWrite(false);
            // modelview 必须与原版 GUI 轮一致：translation(0, 0, 10000 − guiFarPlane)——把画布
            // z=0 挪进正交可见窗的负 z 区（置单位阵会被近平面整批裁掉；挂相机变换则坐标甩飞）。
            // The modelview must match the vanilla GUI pass: translation(0, 0,
            // 10000 − guiFarPlane) — it moves the canvas z=0 into the ortho window's negative-z
            // band (identity gets near-plane clipped; a camera transform flings coordinates away).
            RenderSystem.setProjectionMatrix(
                new Matrix4f().setOrtho(0, vw, vh, 0, 1000,
                    net.neoforged.neoforge.client.ClientHooks.getGuiFarPlane()),
                VertexSorting.ORTHOGRAPHIC_Z);
            mv.translation(0, 0, 10000.0f
                - net.neoforged.neoforge.client.ClientHooks.getGuiFarPlane());
            RenderSystem.applyModelViewMatrix();
            GuiGraphics g = new GuiGraphics(mc, mc.renderBuffers().bufferSource());
            painter.paint(g, mc, iw, ih);
            g.flush();
            // 降级链 ②：本环境采样「当过渲染目标的纹理」不出正确内容——画完把 FBO 复制进普通纹理，
            // 世界 quad 采样副本。防止画笔切换了读目标，复制前再次重绑。
            // Fallback chain step 2: in this environment sampling a texture that has served as a
            // render target yields wrong content — copy the FBO into a plain texture after
            // painting. Rebind in case the painter switched the read target.
            target.bindWrite(false);
            s.bindForWrite(cw, ch);
            GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, cw, ch);
        } finally {
            mv.popMatrix();
            RenderSystem.applyModelViewMatrix();
            if (target != null) target.unbindWrite();
            RenderSystem.setProjectionMatrix(prevProj, prevSort);
            // 主目标重绑（防御：任何中途异常都不能把 FBO 留成当前写入目标）
            // Rebind the main target defensively: no mid-frame exception may leave the FBO as
            // the current write target.
            mc.getMainRenderTarget().bindWrite(true);
            if (unpack != 0) GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, unpack);
            GlStateManager._activeTexture(previousUnit);
            GlStateManager._bindTexture(previousTexture);
            RenderSystem.restoreGlState(HUD_STATE);
            if (scissor != null) RenderSystem.enableScissor(scissor[0], scissor[1], scissor[2], scissor[3]);
        }
    }

    /** 销毁 FBO 会解绑写目标。空名单帧也要把后续 HUD 送回主目标。
     *  Destroying the FBO unbinds the write target. Restore the main target even on an empty frame. */
    private static void releaseTarget(Minecraft mc) {
        if (target == null) return;
        target.destroyBuffers();
        target = null;
        mc.getMainRenderTarget().bindWrite(true);
    }

    /** 离开世界：释放共享写目标、各板采样纹理与画笔。
     *  On world exit, release the shared target, per-panel sampling textures and painters. */
    public static void releaseAll(Minecraft mc) {
        if (mc != null) {
            for (Surface s : surfaces.values()) mc.getTextureManager().release(s.location);
            releaseTarget(mc);
        }
        surfaces.clear();
        spectators.clear();
        editorPainters.clear();
    }
}
