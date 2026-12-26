package io.github.y15173334444.create_schematic_compute.client.renderer;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexSorting;
import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import io.github.y15173334444.create_schematic_compute.client.ArPanelSpectatorView;
import io.github.y15173334444.create_schematic_compute.entity.ArPanelEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.joml.Matrix4f;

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
 * <p><b>一板一面（批 2）</b>：每个面板实体一张独立离屏面（FBO + 复制纹理 + 纹理注册位），互不串图；
 * 面板不再被追踪即整面释放。有交互屏的面板画编辑器，其余面板画 {@link ArPanelSpectatorView}
 * （绑定宿主的真实图）——批 0 的测试图案已退役。</p>
 * <p><b>One surface per panel (batch 2)</b>: every panel entity owns its own offscreen surface
 * (FBO + copy texture + texture registration slot), so panels never share content; a panel that
 * is no longer tracked releases its whole surface. A panel with an interaction screen paints
 * the editor; every other panel paints the {@link ArPanelSpectatorView} (the bound host's real
 * graph) — the batch-0 test pattern is retired.</p>
 */
public final class ArPanelContentSurface {

    private ArPanelContentSurface() {}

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

    /** 每面板一个采样位（TextureManager 注册口；{@code FboTexture} 包复制纹理的 GL id）。
     *  One sampling slot per panel (registered with the TextureManager; the {@code FboTexture}
     *  wraps the copy texture's GL id). */
    public static ResourceLocation textureLocation(int entityId) {
        return ResourceLocation.fromNamespaceAndPath(SchematicCompute.MOD_ID, TEXTURE_PATH + "/" + entityId);
    }

    /** 内容画笔：入参为已绑好的 FBO 上下文与逻辑画布尺寸（画笔只管画，不管绑定/投影）。
     *  Content painter: receives a GuiGraphics already targeting the FBO plus the logical canvas
     *  size (it only paints; binding and projection are not its business). */
    @FunctionalInterface
    public interface ContentPainter {
        void paint(GuiGraphics g, Minecraft mc, int width, int height);
    }

    /** 一面板一张离屏面。 / One offscreen surface per panel. */
    private static final class Surface {
        final int entityId;
        final ResourceLocation location;
        TextureTarget target;
        final FboTexture texture = new FboTexture(0);
        int copyTextureId;
        int physW, physH;

        Surface(int entityId) {
            this.entityId = entityId;
            this.location = textureLocation(entityId);
        }
    }

    private static final Map<Integer, Surface> surfaces = new HashMap<>();
    /** 有交互屏的面板 → 编辑器画笔（ArGraphScreen 注册）。 / panels with an interaction screen →
     *  the editor painter (registered by ArGraphScreen). */
    private static final Map<Integer, ContentPainter> editorPainters = new HashMap<>();
    /** 其余面板 → 旁观画笔（逐面板缓存）。 / every other panel → the spectator painter (cached per panel). */
    private static final Map<Integer, ContentPainter> spectators = new HashMap<>();

    /** 注册交互屏画笔（屏 added() 调用）。 / Register the interaction-screen painter (from the
     *  screen's added()). */
    public static void setEditorPainter(int panelId, ContentPainter painter) {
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
     * 按在场面板对账：离场面板的旁观画笔 / 编辑器画笔登记一并撤销，返回待释放 GL 资源的离屏面 id。
     * Reconcile against the live panels: spectators and editor-painter registrations of departed
     * panels are dropped; returns the ids of surfaces whose GL resources are to be released.
     */
    static List<Integer> reconcile(Set<Integer> live) {
        List<Integer> stale = new ArrayList<>();
        for (int id : surfaces.keySet()) if (!live.contains(id)) stale.add(id);
        spectators.keySet().retainAll(live);
        editorPainters.keySet().retainAll(live);
        return stale;
    }

    /**
     * 面板的画笔：有交互屏走编辑器登记，否则取旁观画笔（逐面板缓存，经工厂惰性建）。
     * The panel's painter: the editor registration when an interaction screen is open, else the
     * spectator painter (cached per panel, built lazily through the factory).
     */
    static ContentPainter painterFor(int panelId, java.util.function.Function<Integer, ContentPainter> spectatorFactory) {
        ContentPainter ed = editorPainters.get(panelId);
        if (ed != null) return ed;
        return spectators.computeIfAbsent(panelId, spectatorFactory);
    }

    /**
     * 每帧入口（{@code RenderGuiEvent.Pre}）：逐面板写离屏面。
     * Per-frame entry ({@code RenderGuiEvent.Pre}): paints every tracked panel's surface.
     */
    public static void renderAll(Minecraft mc, List<ArPanelEntity> panels) {
        Set<Integer> live = new HashSet<>();
        for (var p : panels) live.add(p.getId());
        for (int id : reconcile(live)) release(mc, surfaces.remove(id));
        if (panels.isEmpty()) return;

        // 与 GameRenderer 的 GUI pass 同式的正交投影（未取整逻辑尺寸）
        // The same ortho projection as GameRenderer's GUI pass (the unrounded logical size).
        final float vw = (float) viewW(), vh = (float) viewH();
        // 画笔的整数布局尺寸 = Screen.width/height（向上取整的那一套）
        // The painter's integer layout size = Screen.width/height (the rounded-up set).
        final int iw = layoutW(), ih = layoutH();
        // 画前先清空共享批次里可能滞留的顶点：它们归属主目标，绑 FBO 后再 flush 会画进离屏
        // Drain any vertices still parked in the shared batch first: they belong to the main
        // target — flushing after the FBO is bound would paint them offscreen.
        mc.renderBuffers().bufferSource().endBatch();
        for (var p : panels) {
            Surface s = surfaces.computeIfAbsent(p.getId(), Surface::new);
            ensureReady(mc, s);
            if (spectators.get(p.getId()) instanceof ArPanelSpectatorView old && !old.shows(p))
                spectators.remove(p.getId());
            paint(mc, s, painterFor(p.getId(), id -> new ArPanelSpectatorView(p)),
                vw, vh, iw, ih);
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
        var mv = RenderSystem.getModelViewStack();
        mv.pushMatrix();
        try {
            // scissor 必须先关：clear 本身受 scissor 态影响，遗留的裁剪框会把清屏一起裁掉。
            // The scissor must be off first: clear itself is scissored, so a leftover clip rect
            // would cut the clear too.
            RenderSystem.disableScissor();
            s.target.setClearColor(0.06f, 0.08f, 0.14f, 0.92f);
            s.target.clear(Minecraft.ON_OSX);
            // 原版 RenderTarget.clear 末尾 unbindWrite() 回默认帧缓冲——清完必须重绑本面板的 FBO，
            // 否则画笔画进主目标、复制读的是默认帧缓冲（多板时串到别板/主画面）。
            // Vanilla RenderTarget.clear ends with unbindWrite() back to the default framebuffer —
            // re-bind this panel's FBO after clearing, or the painter draws into the main target
            // and the copy reads the default framebuffer (with several panels: the wrong board /
            // the main picture).
            s.target.bindWrite(false);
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
            // 世界 quad 采样副本。裸 GL 仅此一处。
            // Fallback chain step 2: in this environment sampling a texture that has served as a
            // render target yields wrong content — copy the FBO into a plain texture after
            // painting; the world quad samples the copy. The only raw GL in this class.
            if (s.copyTextureId == 0 || s.physW != cw || s.physH != ch) {
                if (s.copyTextureId != 0) {
                    com.mojang.blaze3d.platform.GlStateManager._deleteTexture(s.copyTextureId);
                }
                s.copyTextureId = com.mojang.blaze3d.platform.GlStateManager._genTexture();
                s.physW = cw;
                s.physH = ch;
                com.mojang.blaze3d.platform.GlStateManager._bindTexture(s.copyTextureId);
                org.lwjgl.opengl.GL11.glTexImage2D(org.lwjgl.opengl.GL11.GL_TEXTURE_2D, 0,
                    org.lwjgl.opengl.GL11.GL_RGBA8, cw, ch, 0,
                    org.lwjgl.opengl.GL11.GL_RGBA, org.lwjgl.opengl.GL11.GL_UNSIGNED_BYTE,
                    (java.nio.ByteBuffer) null);
                org.lwjgl.opengl.GL11.glTexParameteri(org.lwjgl.opengl.GL11.GL_TEXTURE_2D,
                    org.lwjgl.opengl.GL11.GL_TEXTURE_MIN_FILTER, org.lwjgl.opengl.GL11.GL_LINEAR);
                org.lwjgl.opengl.GL11.glTexParameteri(org.lwjgl.opengl.GL11.GL_TEXTURE_2D,
                    org.lwjgl.opengl.GL11.GL_TEXTURE_MAG_FILTER, org.lwjgl.opengl.GL11.GL_LINEAR);
                org.lwjgl.opengl.GL11.glTexParameteri(org.lwjgl.opengl.GL11.GL_TEXTURE_2D,
                    org.lwjgl.opengl.GL11.GL_TEXTURE_WRAP_S, org.lwjgl.opengl.GL12.GL_CLAMP_TO_EDGE);
                org.lwjgl.opengl.GL11.glTexParameteri(org.lwjgl.opengl.GL11.GL_TEXTURE_2D,
                    org.lwjgl.opengl.GL11.GL_TEXTURE_WRAP_T, org.lwjgl.opengl.GL12.GL_CLAMP_TO_EDGE);
                s.texture.pointTo(s.copyTextureId);
            }
            // FBO 仍绑在 READ 面（bindWrite 绑 GL_FRAMEBUFFER = 读写两面）——此刻复制
            // The FBO is still bound on the read side (bindWrite binds GL_FRAMEBUFFER = both) —
            // copy now.
            com.mojang.blaze3d.platform.GlStateManager._bindTexture(s.copyTextureId);
            org.lwjgl.opengl.GL11.glCopyTexSubImage2D(org.lwjgl.opengl.GL11.GL_TEXTURE_2D, 0,
                0, 0, 0, 0, cw, ch);
        } finally {
            mv.popMatrix();
            RenderSystem.applyModelViewMatrix();
            s.target.unbindWrite();
            RenderSystem.setProjectionMatrix(prevProj, VertexSorting.ORTHOGRAPHIC_Z);
            // 主目标重绑（防御：任何中途异常都不能把 FBO 留成当前写入目标）
            // Rebind the main target defensively: no mid-frame exception may leave the FBO as
            // the current write target.
            mc.getMainRenderTarget().bindWrite(true);
        }
    }

    /** 惰性建 FBO 并把纹理包装注册进 TextureManager（resize 只换 GL id，不重注册）。
     *  Lazily create the FBO and register its wrapper with the TextureManager (a resize only
     *  re-points the GL id; no re-registration). */
    private static void ensureReady(Minecraft mc, Surface s) {
        int w = canvasW(), h = canvasH();
        if (s.target == null) {
            s.target = new TextureTarget(w, h, true, Minecraft.ON_OSX);
            s.texture.pointTo(s.target.getColorTextureId());
            mc.getTextureManager().register(s.location, s.texture);
        } else if (s.target.width != w || s.target.height != h) {
            // 窗口尺寸变了 → FBO 随窗重建（复制纹理在 paint 里按尺寸差重建并接管采样）
            // The window resized: rebuild the FBO at the new size (the copy texture re-allocates
            // in paint and takes over sampling).
            s.target.resize(w, h, Minecraft.ON_OSX);
            s.texture.pointTo(s.target.getColorTextureId());
        }
        // 注意：复制纹理接管后（paint 的 pointTo(copyTextureId)）绝不能在后续帧把包装体
        // re-point 回 FBO 纹理——那样会把采样源每帧踢回坏路径（2026-12-20 实证）。
        // Note: once the copy texture takes over (pointTo(copyTextureId) in paint), never
        // re-point the wrapper back at the FBO texture on later frames — that stomps the
        // sampling source back onto the bad path every frame (proven 2026-12-20).
    }

    /** 释放一张离屏面（渲染线程）。 / Release one surface (render thread). */
    private static void release(Minecraft mc, Surface s) {
        if (s == null) return;
        if (s.copyTextureId != 0) {
            com.mojang.blaze3d.platform.GlStateManager._deleteTexture(s.copyTextureId);
            s.copyTextureId = 0;
        }
        if (s.target != null) {
            s.target.destroyBuffers();
            s.target = null;
        }
        mc.getTextureManager().release(s.location);
    }

    /** 离开世界：释放全部离屏面与登记（防跨世界残留）。 / Leaving the world: release every
     *  surface and registration (nothing survives into the next world). */
    public static void releaseAll(Minecraft mc) {
        if (mc != null) {
            for (Surface s : surfaces.values()) release(mc, s);
        }
        surfaces.clear();
        spectators.clear();
        editorPainters.clear();
    }

    /**
     * 包 FBO color 纹理 id 的 {@link AbstractTexture}：让 {@code TextureStateShard} 走
     * TextureManager 注册口采样到离屏纹理，不裸绑 GL。不拥有 GL id——释放归 {@link TextureTarget}。
     * An {@link AbstractTexture} wrapping the FBO colour texture id, so the
     * {@code TextureStateShard} samples the offscreen texture through the TextureManager
     * registration path with no raw GL binding. Does not own the GL id — release stays with
     * the {@link TextureTarget}.
     */
    private static final class FboTexture extends AbstractTexture {
        FboTexture(int glId) {
            this.id = glId;
        }

        void pointTo(int glId) {
            this.id = glId;
        }

        @Override
        public void load(ResourceManager manager) {
            // 外部拥有纹理，无加载动作 / owned externally; nothing to load
        }

        @Override
        public void releaseId() {
            // no-op：id 归 RenderTarget，绝不能 glDelete
            // no-op: the id belongs to the RenderTarget — never glDelete it.
        }

        @Override
        public void close() {
            // no-op，同 releaseId / no-op, same reason as releaseId
        }
    }
}
