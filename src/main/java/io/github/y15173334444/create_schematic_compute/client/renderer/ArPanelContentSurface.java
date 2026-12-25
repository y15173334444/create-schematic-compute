package io.github.y15173334444.create_schematic_compute.client.renderer;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexSorting;
import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.joml.Matrix4f;

/**
 * AR 图面板内容面：GUI 阶段把内容画进离屏 {@link TextureTarget}，供世界 quad 采样。
 * The AR panel content surface: paints content into an offscreen {@link TextureTarget}
 * at the GUI stage, for the world quad to sample.
 *
 * <p><b>与 {@code monitor-hud-mode-design.md} §八 FBO 弃用案的区分</b>（方案 D7）：
 * 该案两坑是「世界渲染阶段写 FBO → Sodium/Veil 重置视口」与「批处理 BER 采样渲染目标
 * 纹理无输出」。本类把 FBO <b>写入</b>放在 GUI 阶段（世界管线已收工，避开坑 1）；
 * 采样坑 2 由 {@code ArPanelRenderer} 实机验证——失败时走方案 §4.2 降级链。
 * 内容画笔经 {@link #setContentPainter} 可换（批 0 为测试图案，批 1 换 GraphEditor）。</p>
 * <p><b>Distinction from the FBO rejection in {@code monitor-hud-mode-design.md} §8</b>
 * (plan D7): those two failures were "writing the FBO during the world stage → Sodium/Veil
 * reset the viewport" and "sampling a render-target texture in the batched BER shows
 * nothing". This class writes the FBO at the <b>GUI stage</b> (the world pipeline has
 * finished, dodging failure 1); failure 2 is what {@code ArPanelRenderer} proves
 * in-game — if it fails we fall through the plan §4.2 chain. The content painter is
 * swappable via {@link #setContentPainter} (batch 0: test pattern; batch 1: GraphEditor).</p>
 */
public final class ArPanelContentSurface {

    /** 画布尺寸 = 窗口物理像素。Sable 内嵌的 Veil 4.0 会重编原版 shader（含 GUI），
     *  实测其变换以**窗口尺寸**为界：画布大于窗口的部分被裁掉（2026-12-25 FBO 网格实证
     *  = 只画进左下窗口大小的一块，scissor/投影均无辜）。画布与窗口同框即零损耗；
     *  代价 = 面板宽高比随窗口（面板 quad 跟随，见 ArPanelRenderer）。
     *  Canvas size = the window's physical pixels. Veil 4.0 (nested in Sable) recompiles
     *  the vanilla shaders (GUI included) and its transform is bounded by the window size:
     *  anything drawn beyond the window dims gets clipped (2026-12-25 FBO grid: content
     *  landed only in the bottom-left window-sized block, scissor and projection both
     *  innocent). Matching the canvas to the window loses nothing; the cost is that the
     *  panel aspect follows the window (the quad follows, see ArPanelRenderer). */
    public static int canvasW() {
        return Math.max(2, Minecraft.getInstance().getWindow().getWidth());
    }

    public static int canvasH() {
        return Math.max(2, Minecraft.getInstance().getWindow().getHeight());
    }

    /** 世界 quad 采样的纹理位置（TextureManager 注册口；{@code FboTexture} 包 FBO 的 GL id）。
     *  Texture location sampled by the world quad (registered with the TextureManager;
     *  {@code FboTexture} wraps the FBO's GL id). */
    public static final ResourceLocation TEXTURE_LOCATION =
        ResourceLocation.fromNamespaceAndPath(SchematicCompute.MOD_ID, "ar_panel_content");

    /** 内容画笔：入参为已绑好的 FBO 上下文（画笔只管画，不管绑定/投影）。
     *  Content painter: receives a GuiGraphics already targeting the FBO. */
    @FunctionalInterface
    public interface ContentPainter {
        void paint(GuiGraphics g, Minecraft mc, int width, int height);
    }

    private static TextureTarget target;
    private static FboTexture texture;
    private static ContentPainter painter = ArPanelContentSurface::paintSpike;
    private static int copyTextureId;
    private static int copyW, copyH;
    private static boolean readback2Logged;
    private static boolean projProbeLogged;

    private ArPanelContentSurface() {}

    /** 换内容画笔（批 1 起画 GraphEditor）/ swap the content painter (GraphEditor from batch 1). */
    public static void setContentPainter(ContentPainter p) {
        painter = p;
    }

    /** 复位到批 0 测试图案（交互屏关闭时回调）/ reset to the batch-0 test pattern (on screen close). */
    public static void resetContentPainter() {
        painter = ArPanelContentSurface::paintSpike;
    }

    /** 当前离屏目标（诊断用，可能为 null）/ current offscreen target (diagnostics; may be null). */
    public static RenderTarget target() {
        return target;
    }

    /**
     * GUI 阶段入口：绑 FBO → 设 GUI 正交投影 → 跑内容画笔 → 解绑回主目标、还原投影。
     * GUI-stage entry: bind the FBO → set the GUI ortho projection → run the painter →
     * unbind back to the main target and restore the projection.
     *
     * <p>每帧一次（{@code RenderGuiEvent.Pre}）。投影与目标的保存/恢复是硬要求——
     * 半路丢失主目标绑定会把后续 GUI/HUD 画进 FBO。</p>
     * <p>Once per frame ({@code RenderGuiEvent.Pre}). Saving/restoring projection and
     * target is a hard requirement — losing the main-target binding mid-frame would
     * paint the rest of the GUI/HUD into the FBO.</p>
     */
    public static void renderOffscreen(Minecraft mc) {
        ensureReady(mc);
        final int cw = canvasW(), ch = canvasH();
        // 画前先清空共享批次里可能滞留的顶点：它们归属主目标，绑 FBO 后再 flush 会画进离屏
        // Drain any vertices still parked in the shared batch first: they belong to the main
        // target — flushing after the FBO is bound would paint them offscreen.
        mc.renderBuffers().bufferSource().endBatch();
        Matrix4f prevProj = RenderSystem.getProjectionMatrix();
        var mv = RenderSystem.getModelViewStack();
        mv.pushMatrix();
        try {
            target.bindWrite(true);
            // scissor 必须关：GUI/世界侧遗留的裁剪框（本环境实测=窗口尺寸）会把清屏与
            // 画笔一起裁掉——2026-12-25 FBO 网格实证：内容只进了左 854×下 480，其余
            // 连 clear 都没落（全 000000）。任何消费方都不得依赖进入本 pass 时的 scissor 态。
            // The scissor must be off: a leftover clip rect from the GUI/world side (in
            // this environment: the window size) clips both the clear and the painter —
            // proven by the 2026-12-25 FBO grid: content landed only in the bottom-left
            // 854x480 and everything else never even saw the clear (all 000000).
            RenderSystem.disableScissor();
            target.setClearColor(0.06f, 0.08f, 0.14f, 0.92f);
            target.clear(Minecraft.ON_OSX);
            RenderSystem.setProjectionMatrix(
                new Matrix4f().setOrtho(0, cw, ch, 0, 1000,
                    net.neoforged.neoforge.client.ClientHooks.getGuiFarPlane()),
                VertexSorting.ORTHOGRAPHIC_Z);
            // modelview 必须与原版 GUI 轮一致：translation(0, 0, 10000 − guiFarPlane)
            //（GameRenderer.render 反汇编实证）——把画布 z=0 挪进正交可见窗的负 z 区。
            // 置单位阵是错的：z=0 落在近平面之外被整批裁掉（2026-12-20 实机第二轮：只剩
            // 清屏色）；挂相机变换则坐标甩飞（第一轮：错位填充盖半张 FBO）。
            // The modelview must match the vanilla GUI pass: translation(0, 0,
            // 10000 − guiFarPlane) (proven from the GameRenderer.render bytecode) — it
            // moves the canvas z=0 into the ortho window's negative-z band. Identity is
            // wrong: z=0 falls outside the near plane and the whole batch is clipped
            // (2026-12-20 round two: only the clear colour); the camera transform flings
            // the coordinates away (round one: a mis-placed fill over half the FBO).
            mv.translation(0, 0, 10000.0f
                - net.neoforged.neoforge.client.ClientHooks.getGuiFarPlane());
            RenderSystem.applyModelViewMatrix();
            GuiGraphics g = new GuiGraphics(mc, mc.renderBuffers().bufferSource());
            painter.paint(g, mc, cw, ch);
            if (!projProbeLogged) {
                var p1 = RenderSystem.getProjectionMatrix();
                SchematicCompute.LOGGER.info(
                    "[ardiag] proj after set: m00={} m11={} m32={} scissor={}",
                    p1.m00(), p1.m11(), p1.m32(),
                    com.mojang.blaze3d.platform.GlStateManager._getInteger(0x0C11));
            }
            g.flush();
            if (!projProbeLogged) {
                projProbeLogged = true;
                var p2 = RenderSystem.getProjectionMatrix();
                SchematicCompute.LOGGER.info(
                    "[ardiag] proj after flush: m00={} m11={} m32={} scissor={} (m00=2/1280->0.0015625 mine; 2/854->0.002342 window)",
                    p2.m00(), p2.m11(), p2.m32(),
                    com.mojang.blaze3d.platform.GlStateManager._getInteger(0x0C11));
            }
            // 降级链 ②（monitor-hud-mode-design §8.1 同款裁定）：本环境采样「当过渲染目标
            // 的纹理」不出正确内容（2026-12-20 实证：FBO 读回品红、同 id 采样恒酒红；而
            // 原版泥土纹理同路径正常）——画完把 FBO 复制进普通纹理，世界 quad 采样副本。
            // Fallback chain step 2 (the §8.1-blessed workaround): in this environment,
            // sampling a texture that has served as a render target yields wrong content
            // (2026-12-20: the FBO reads back magenta while the same id samples as constant
            // wine; the vanilla dirt texture through the identical path renders fine). Copy
            // the FBO into a plain texture after painting; the world quad samples the copy.
            // 裸 GL 仅此一处（glTexImage2D 初始化 + glCopyTexSubImage2D），例外理由与文档一致。
            if (copyTextureId == 0 || copyW != cw || copyH != ch) {
                if (copyTextureId == 0) {
                    copyTextureId = com.mojang.blaze3d.platform.GlStateManager._genTexture();
                }
                copyW = cw;
                copyH = ch;
                com.mojang.blaze3d.platform.GlStateManager._bindTexture(copyTextureId);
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
                texture.pointTo(copyTextureId);
            }
            // FBO 仍绑在 READ 面（bindWrite 绑 GL_FRAMEBUFFER = 读写两面）——此刻复制
            // The FBO is still bound on the read side (bindWrite binds GL_FRAMEBUFFER =
            // both) — copy now.
            com.mojang.blaze3d.platform.GlStateManager._bindTexture(copyTextureId);
            org.lwjgl.opengl.GL11.glCopyTexSubImage2D(org.lwjgl.opengl.GL11.GL_TEXTURE_2D, 0,
                0, 0, 0, 0, cw, ch);
            // 三点一次性 readback（GL 原点在左下）：(640,384) 应底色、(100,28) 应红色阶、
            // (200,618) 应棋盘亮格——定「酒红底」之谜是画侧还是显示侧。
            // One-shot three-point readback (GL origin bottom-left): (640,384) should be
            // the background, (100,28) the red bar, (200,618) the light checker square —
            // to pin whether the wine background is painted or displayed wrong.
            if (!readback2Logged) {
                readback2Logged = true;
                // 整幅 FBO 16×9 降采样网格：每点 rrggbb 十六进制，行内空格分隔
                // Full 16x9 downsampled grid of the FBO: rrggbb hex per cell
                StringBuilder sb = new StringBuilder("\n[ardiag] fbo grid 16x9 (GL origin bottom-left):\n");
                for (int gy = 8; gy >= 0; gy--) {
                    for (int gx = 0; gx < 16; gx++) {
                        java.nio.ByteBuffer px = org.lwjgl.BufferUtils.createByteBuffer(4);
                        com.mojang.blaze3d.platform.GlStateManager._readPixels(
                            gx * cw / 16 + 2, gy * ch / 9 + 2, 1, 1,
                            org.lwjgl.opengl.GL11.GL_RGBA,
                            org.lwjgl.opengl.GL11.GL_UNSIGNED_BYTE, px);
                        sb.append(String.format("%02x%02x%02x ",
                            px.get(0) & 0xFF, px.get(1) & 0xFF, px.get(2) & 0xFF));
                    }
                    sb.append('\n');
                }
                SchematicCompute.LOGGER.info(sb.toString());
            }
        } finally {
            mv.popMatrix();
            RenderSystem.applyModelViewMatrix();
            target.unbindWrite();
            RenderSystem.setProjectionMatrix(prevProj, VertexSorting.ORTHOGRAPHIC_Z);
            // 主目标重绑（防御：任何中途异常都不能把 FBO 留成当前写入目标）
            // Rebind the main target defensively: no mid-frame exception may leave the
            // FBO as the current write target.
            mc.getMainRenderTarget().bindWrite(true);
        }
    }

    /** 惰性建 FBO 并把纹理包装注册进 TextureManager（resize 只换 GL id，不重注册）。
     *  Lazily create the FBO and register its wrapper with the TextureManager (a resize
     *  only re-points the GL id; no re-registration). */
    private static void ensureReady(Minecraft mc) {
        int w = canvasW(), h = canvasH();
        if (target == null) {
            target = new TextureTarget(w, h, true, Minecraft.ON_OSX);
            texture = new FboTexture(target.getColorTextureId());
            mc.getTextureManager().register(TEXTURE_LOCATION, texture);
        } else if (target.width != w || target.height != h) {
            // 窗口尺寸变了 → FBO 随窗重建（resize 换 GL 纹理 id，包装体跟随；复制品
            // 在 renderOffscreen 里按尺寸差重建）
            // The window resized: rebuild the FBO at the new size (resize swaps the GL
            // texture id and the wrapper follows; the copy re-allocates in renderOffscreen).
            target.resize(w, h, Minecraft.ON_OSX);
            texture.pointTo(target.getColorTextureId());
        }
        // 注意：此处**不能**在后续帧把包装体 re-point 回 FBO 纹理——复制纹理接管后
        // （renderOffscreen 的 pointTo(copyTextureId)）那样做会把采样源每帧踢回坏路径
        // （2026-12-20 实证：texId 恒等于 fboTexId、面板恒酒红）。
        // Note: never re-point the wrapper back at the FBO texture on later frames —
        // once the copy texture takes over (pointTo(copyTextureId) in renderOffscreen),
        // doing so stomps the sampling source back onto the bad path every frame
        // (2026-12-20: texId stayed equal to fboTexId and the panel stayed wine).
    }

    /** 批 0 测试图案：诊断采样路径的五件套（镜像判据/色阶/棋盘/边角/标题）。
     *  Batch-0 test pattern: five diagnostics for the sampling path (mirror check, colour
     *  bars, checkerboard, corner marks, title). */
    /** 批 0 测试图案：诊断采样路径的五件套（镜像判据/色阶/棋盘/边角/标题）。
     *  Batch-0 test pattern: five diagnostics for the sampling path (mirror check, colour
     *  bars, checkerboard, corner marks, title). */
    private static void paintSpike(GuiGraphics g, Minecraft mc, int w, int h) {
        // L/R 镜像判据：观者沿 -normal 看去，屏幕左应是小 u（左缘画 L、右缘画 R）
        // Mirror check: for a viewer along -normal the screen-left must be small u
        // (paint L at the left edge, R at the right edge).
        g.fill(0, 0, w, h, 0x96101828);
        g.drawString(mc.font, "AR PANEL SPIKE", w / 2 - 48, 12, 0xFFE8F0FF, false);
        g.drawString(mc.font, "L", 16, h / 2 - 4, 0xFF80FF80, false);
        g.drawString(mc.font, "R", w - 24, h / 2 - 4, 0xFFFF8080, false);
        // 色阶（8 条）/ eight colour bars
        int[] bar = {0xFFFF0000, 0xFFFFFF00, 0xFF00FF00, 0xFF00FFFF, 0xFF0000FF, 0xFFFF00FF, 0xFFFFFFFF, 0xFF808080};
        int barW = w / bar.length;
        for (int i = 0; i < bar.length; i++) {
            g.fill(i * barW, h - 48, (i + 1) * barW, h, bar[i]);
        }
        // 棋盘（半程插值诊断）/ checkerboard (halving diagnostic)
        int cell = 32;
        for (int cy = 0; cy < 4; cy++) {
            for (int cx = 0; cx < 8; cx++) {
                int col = ((cx + cy) & 1) == 0 ? 0xFFE0E0E0 : 0xFF404040;
                g.fill(64 + cx * cell, 96 + cy * cell, 64 + (cx + 1) * cell, 96 + (cy + 1) * cell, col);
            }
        }
        // 边角标记（四角）/ corner marks
        for (int[] c : new int[][] {{8, 8}, {w - 24, 8}, {8, h - 72}, {w - 24, h - 72}}) {
            g.fill(c[0], c[1], c[0] + 16, c[1] + 16, 0xFFFFFFFF);
        }
    }

    /**
     * 包 FBO color 纹理 id 的 {@link AbstractTexture}：让 {@code TextureStateShard} 走
     * TextureManager 注册口采样到离屏纹理，不裸绑 GL。不拥有 GL id——释放归 {@link TextureTarget}。
     * An {@link AbstractTexture} wrapping the FBO colour texture id, so the
     * {@code TextureStateShard} samples the offscreen texture through the TextureManager
     * registration path with no raw GL binding. Does not own the GL id — release stays
     * with the {@link TextureTarget}.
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
