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

    /** 虚拟画布尺寸（1280×768 = 5:3，与面板 2.0×1.2 同比）。
     *  Virtual canvas size (1280×768 = 5:3, matching the 2.0×1.2 panel). */
    public static final int CANVAS_W = 1280;
    public static final int CANVAS_H = 768;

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
        // 画前先清空共享批次里可能滞留的顶点：它们归属主目标，绑 FBO 后再 flush 会画进离屏
        // Drain any vertices still parked in the shared batch first: they belong to the main
        // target — flushing after the FBO is bound would paint them offscreen.
        mc.renderBuffers().bufferSource().endBatch();
        Matrix4f prevProj = RenderSystem.getProjectionMatrix();
        var mv = RenderSystem.getModelViewStack();
        mv.pushMatrix();
        try {
            target.bindWrite(true);
            target.setClearColor(0.06f, 0.08f, 0.14f, 0.92f);
            target.clear(Minecraft.ON_OSX);
            RenderSystem.setProjectionMatrix(
                new Matrix4f().setOrtho(0, CANVAS_W, CANVAS_H, 0, 1000,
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
            painter.paint(g, mc, CANVAS_W, CANVAS_H);
            g.flush();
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
        if (target == null) {
            target = new TextureTarget(CANVAS_W, CANVAS_H, true, Minecraft.ON_OSX);
            texture = new FboTexture(target.getColorTextureId());
            mc.getTextureManager().register(TEXTURE_LOCATION, texture);
        } else {
            // FBO 重建/resize 后 color 纹理 id 可能变：包装体跟随
            // After an FBO rebuild/resize the color texture id may change: the wrapper follows.
            texture.pointTo(target.getColorTextureId());
        }
    }

    /** 批 0 测试图案：诊断采样路径的五件套（镜像判据/色阶/棋盘/边角/标题）。
     *  Batch-0 test pattern: five diagnostics for the sampling path (mirror check, colour
     *  bars, checkerboard, corner marks, title). */
    private static void paintSpike(GuiGraphics g, Minecraft mc, int w, int h) {
        // ── DIAG 暂时替换图案（读数矩阵，定案后还原）────────────────────────────
        // ① 品红全屏 z=0（GuiGraphics 默认 z）② 黄下半 z=-15000（6 参 fill）
        // ③ 绿上半：绕开 GuiGraphics、直接 bufferSource 原始顶点 z=-15000
        // ④ 白字 ⑤ 每秒一条矩阵日志。
        // 读数：全亮=全通；只品红=z0 可见 z 负不可见；只黄绿=z0 被裁；只绿=GuiGraphics
        // 路径坏；全黑且主屏出现品红=FBO 解绑失败画进主帧；全黑主屏干净=落点在别处。
        // DIAG — readout matrix (restore the pattern once pinned):
        // (1) magenta full-canvas z=0; (2) yellow bottom half z=-15000 (6-arg fill);
        // (3) green top half raw vertices at z=-15000 bypassing GuiGraphics;
        // (4) white text; (5) one matrix log line per second.
        if (System.nanoTime() - lastDiagLogNs > 1_000_000_000L) {
            lastDiagLogNs = System.nanoTime();
            var proj = RenderSystem.getProjectionMatrix();
            var mv = RenderSystem.getModelViewStack();
            float far = net.neoforged.neoforge.client.ClientHooks.getGuiFarPlane();
            SchematicCompute.LOGGER.info(
                "[ardiag] paint ran w={} h={} proj.m22={} proj.m32={} mv.m32={} far={} fbo={}",
                w, h, proj.m22(), proj.m32(), mv.m32(), far,
                target != null ? target.frameBufferId : -1);
        }
        g.fill(0, 0, w, h, 0xFFFF00FF);                       // ① magenta z=0
        g.fill(0, h / 2, w, h, -15000, 0xFFFFFF00);           // ② yellow z=-15000
        // ③ green raw quad z=-15000, bypassing GuiGraphics entirely
        var buf = mc.renderBuffers().bufferSource()
            .getBuffer(net.minecraft.client.renderer.RenderType.gui());
        com.mojang.blaze3d.vertex.PoseStack pose = new com.mojang.blaze3d.vertex.PoseStack();
        var m = pose.last().pose();
        buf.addVertex(m, 0, 0, -15000).setColor(0, 255, 0, 255);
        buf.addVertex(m, w, 0, -15000).setColor(0, 255, 0, 255);
        buf.addVertex(m, w, h / 2, -15000).setColor(0, 255, 0, 255);
        buf.addVertex(m, 0, h / 2, -15000).setColor(0, 255, 0, 255);
        mc.renderBuffers().bufferSource().endBatch();
        g.drawString(mc.font, "DIAG", 20, 20, 0xFFFFFFFF, false); // ④ text
        // ⑥ 终极判据：画完直接读 FBO 像素（FBO 仍绑定）——「画进 FBO 了吗」与「显示链路」
        //    分离定案。左上 (2,2) 应品红、下方 (2, h-2) 应黄。
        // The decisive readback: sample the FBO right after painting (still bound) —
        // separates "did the draws land in the FBO" from "does the display show it".
        // (2,2) should be magenta, (2, h-2) yellow.
        if (System.nanoTime() - lastDiagLogNs < 100_000_000L) {
            java.nio.ByteBuffer px = org.lwjgl.BufferUtils.createByteBuffer(4);
            com.mojang.blaze3d.platform.GlStateManager._readPixels(
                2, 2, 1, 1, org.lwjgl.opengl.GL11.GL_RGBA, org.lwjgl.opengl.GL11.GL_UNSIGNED_BYTE, px);
            int tl = px.get(0) & 0xFF | (px.get(1) & 0xFF) << 8 | (px.get(2) & 0xFF) << 16;
            px.clear();
            com.mojang.blaze3d.platform.GlStateManager._readPixels(
                2, h - 2, 1, 1, org.lwjgl.opengl.GL11.GL_RGBA, org.lwjgl.opengl.GL11.GL_UNSIGNED_BYTE, px);
            int bl = px.get(0) & 0xFF | (px.get(1) & 0xFF) << 8 | (px.get(2) & 0xFF) << 16;
            SchematicCompute.LOGGER.info(
                "[ardiag] fbo readback topLeft=0x{}{} bottomLeft=0x{}{} (magenta=FF00FF yellow=00FFFF)",
                Integer.toHexString(tl | 0x1000000).substring(1),
                "", Integer.toHexString(bl | 0x1000000).substring(1), "");
        }
    }

    private static long lastDiagLogNs = 0L;

    /** 原批 0 测试图案（DIAG 收案后还原）/ the original batch-0 pattern (restore after DIAG). */
    private static void paintSpikeReal(GuiGraphics g, Minecraft mc, int w, int h) {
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
