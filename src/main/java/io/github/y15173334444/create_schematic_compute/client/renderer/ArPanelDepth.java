package io.github.y15173334444.create_schematic_compute.client.renderer;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.neoforged.neoforge.client.GlStateBackup;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/**
 * 世界绘制期间保存一张深度图，HUD 阶段所有面板共用。组合 FBO 只借主目标的颜色，面板的深度
 * 测试与写入均留在副本中，既不覆盖 GUI 深度，也不用回读像素或自定义着色器。
 * Save one depth image during world rendering for all panels in the HUD pass. The
 * temporary FBO borrows only the main colour attachment. Depth tests and writes use the
 * copy, leaving GUI depth intact without pixel readback or a custom shader.
 */
public final class ArPanelDepth {
    private ArPanelDepth() {}

    private static int framebuffer, depthTexture;
    private static int width, height, sourceDepth;
    private static boolean sourceStencil;
    private static RenderTarget readyFor;
    private static final float[] NEAREST_DEPTH = {0f, 0f, 0f, 0f};
    private static final GlStateBackup HUD_STATE = new GlStateBackup();

    /**
     * 在清除世界深度前调用。极佳画质的透明合成会改写主目标，调用方可传入保有世界深度的
     * 半透明目标作为 source。仅同尺寸、同帧的一次 HUD 绘制可消费快照。
     * Call before world depth is cleared. Fabulous compositing overwrites the main target,
     * so the source may be the translucent target that retained world depth. The snapshot
     * is for one HUD draw at the same size in this frame.
     */
    public static boolean capture(RenderTarget main, RenderTarget source) {
        readyFor = null;
        if (main == null || source == null || !source.useDepth || source.frameBufferId <= 0
            || source.width <= 0 || source.height <= 0
            || source.width != main.width || source.height != main.height
            || source.viewWidth != main.viewWidth || source.viewHeight != main.viewHeight) return false;
        int depth = source.getDepthTextureId();
        if (depth <= 0) return false;

        // blit 也受裁剪影响。临时原样恢复实际 GL 状态，兼容绕过状态缓存的模组。
        // A blit is scissored too. Restore the actual GL state even for mods bypassing the cache.
        boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        boolean depthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        try {
            if (scissor) GL11.glDisable(GL11.GL_SCISSOR_TEST);
            if (!depthMask) GL11.glDepthMask(true);
            if (depth != sourceDepth || width != source.width || height != source.height
                || sourceStencil != source.isStencilEnabled()) {
                if (!allocate(source.width, source.height, depth)) {
                    release();
                    return false;
                }
                sourceStencil = source.isStencilEnabled();
            }
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, source.frameBufferId);
            if (!attached(GL30.GL_READ_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, depth)) return false;
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, framebuffer);
            // glGetError 会消费其它模组遗留的错误。只检查本次使用的附件，并将私有深度预清到
            // 最近值：即使驱动拒绝复制，LEQUAL 也会挡住面板，不会沿用上帧或穿墙。
            // Avoid consuming unrelated GL errors. Validate our attachments and clear only the
            // private depth to the nearest value so LEQUAL rejects panels if a blit fails.
            GL30.glClearBufferfv(GL11.GL_DEPTH, 0, NEAREST_DEPTH);
            GlStateManager._glBlitFrameBuffer(0, 0, width, height, 0, 0, width, height,
                GL11.GL_DEPTH_BUFFER_BIT, GL11.GL_NEAREST);
            readyFor = main;
            return true;
        } finally {
            if (!depthMask) GL11.glDepthMask(false);
            if (scissor) GL11.glEnable(GL11.GL_SCISSOR_TEST);
            main.bindWrite(true);
        }
    }

    private static boolean attached(int target, int attachment, int texture) {
        return GlStateManager.glCheckFramebufferStatus(target) == GL30.GL_FRAMEBUFFER_COMPLETE
            && GL30.glGetFramebufferAttachmentParameteri(target, attachment,
                GL30.GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME) == texture;
    }

    /**
     * 只在尺寸或源深度附件变化时查询实际格式。深度 blit 要求格式匹配，包括 NeoForge 的
     * 深度模板组合格式。这里只挂深度面，不复制或修改模板。
     * Query the actual format only on resize or source attachment changes. A depth blit
     * requires identical formats, including NeoForge's packed depth/stencil formats.
     * Attach only the depth aspect, leaving stencil alone.
     */
    private static boolean allocate(int w, int h, int depth) {
        release();
        int previous = GlStateManager._getInteger(GL11.GL_TEXTURE_BINDING_2D);
        try {
            GlStateManager._bindTexture(depth);
            if (GlStateManager._getInteger(GL11.GL_TEXTURE_BINDING_2D) != depth) return false;
            int format = GlStateManager._getTexLevelParameter(GL11.GL_TEXTURE_2D, 0,
                GL11.GL_TEXTURE_INTERNAL_FORMAT);
            if (format == 0) return false;
            boolean packed = format == GL30.GL_DEPTH32F_STENCIL8
                || format == GL30.GL_DEPTH24_STENCIL8 || format == GL30.GL_DEPTH_STENCIL;
            int type = format == GL30.GL_DEPTH32F_STENCIL8 ? GL30.GL_FLOAT_32_UNSIGNED_INT_24_8_REV
                : packed ? GL30.GL_UNSIGNED_INT_24_8 : GL11.GL_FLOAT;
            depthTexture = GlStateManager._genTexture();
            if (depthTexture == 0) return false;
            GlStateManager._bindTexture(depthTexture);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            GlStateManager._texImage2D(GL11.GL_TEXTURE_2D, 0, format, w, h, 0,
                packed ? GL30.GL_DEPTH_STENCIL : GL11.GL_DEPTH_COMPONENT, type, null);
        } finally {
            GlStateManager._bindTexture(previous);
        }
        framebuffer = GlStateManager.glGenFramebuffers();
        if (framebuffer == 0) return false;
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
        GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT,
            GL11.GL_TEXTURE_2D, depthTexture, 0);
        GL11.glReadBuffer(GL11.GL_NONE);
        GL11.glDrawBuffer(GL11.GL_NONE);
        if (!attached(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, depthTexture)) return false;
        sourceDepth = depth;
        width = w;
        height = h;
        return true;
    }

    /**
     * 回调须在返回前提交全部面板批次。无有效深度时跳过，绘制异常在恢复主目标后继续抛出。
     * The callback must flush all panel batches before returning. Skip if no valid depth is
     * available. A drawing exception propagates after the main target has been restored.
     */
    public static boolean draw(RenderTarget main, Runnable drawQuads) {
        RenderTarget captured = readyFor;
        readyFor = null;
        if (main == null || main != captured || main.width != width || main.height != height) return false;
        // Veil 可在世界与 HUD 之间切换主目标包装，借用此刻的颜色附件。
        // Veil may switch wrappers between world and HUD passes. Borrow the current colour.
        int color = main.getColorTextureId();
        if (color <= 0) return false;
        RenderSystem.backupGlState(HUD_STATE);
        try {
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
            GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                GL11.GL_TEXTURE_2D, color, 0);
            GL11.glReadBuffer(GL30.GL_COLOR_ATTACHMENT0);
            GL11.glDrawBuffer(GL30.GL_COLOR_ATTACHMENT0);
            if (!attached(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, color)) return false;
            RenderSystem.viewport(0, 0, main.viewWidth, main.viewHeight);
            // COLOR_DEPTH_WRITE 依赖入场时已开深度写入。用 NeoForge 缓存还原 HUD 状态。
            // COLOR_DEPTH_WRITE assumes writes are enabled on entry. Restore via NeoForge's cache.
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.depthMask(true);
            drawQuads.run();
            return true;
        } finally {
            // 回调可能已换绑，先重绑私有 FBO 再摘颜色，绝不能摘掉主目标的附件。
            // Rebind our FBO even if the callback switched targets. Never detach main's colour.
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
            GL11.glReadBuffer(GL11.GL_NONE);
            GL11.glDrawBuffer(GL11.GL_NONE);
            GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                GL11.GL_TEXTURE_2D, 0, 0);
            main.bindWrite(true);
            RenderSystem.restoreGlState(HUD_STATE);
        }
    }

    /** 渲染线程释放私有资源。 / Release the owned resources on the render thread. */
    public static void release() {
        readyFor = null;
        if (framebuffer != 0) GlStateManager._glDeleteFramebuffers(framebuffer);
        if (depthTexture != 0) GlStateManager._deleteTexture(depthTexture);
        framebuffer = depthTexture = sourceDepth = width = height = 0;
    }
}
