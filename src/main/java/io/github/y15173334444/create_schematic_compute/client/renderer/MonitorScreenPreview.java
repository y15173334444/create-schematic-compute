package io.github.y15173334444.create_schematic_compute.client.renderer;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.y15173334444.create_schematic_compute.client.GeometryConstants;
import io.github.y15173334444.create_schematic_compute.client.MonitorScreenGeometry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4f;

import static io.github.y15173334444.create_schematic_compute.client.renderer.WireframePrimitives.line;
import static io.github.y15173334444.create_schematic_compute.client.renderer.WireframePrimitives.referenceGrid;

/**
 * 全息显示器屏幕设置的 3D 线框预览：方块底座、按草稿姿态摆放的屏幕线框（含内容内缩框）、
 * 方块中心到屏幕中心的引导线、方块底面参考网格。屏幕的位姿与
 * {@link MonitorBlockEntityRenderer} 的世界渲染同一套规则（偏移按方块朝向旋转、偏航减朝向角、
 * 俯仰、滚转依次施加），由 {@link #screenFrame} 单源给出。HUD 模式下屏幕框换成玻璃配色，并多画
 * 一圈按虚像缩放放大的虚像框。
 * <p>The wireframe 3D preview of the monitor's screen settings: the block base, the screen
 * outline in the draft pose (with its content inset), the guide line from the block centre to
 * the screen centre and the ground reference grid. The screen's pose follows the same rules
 * as {@link MonitorBlockEntityRenderer}'s world rendering (offsets rotated by the block's
 * facing, then yaw minus facing, pitch, roll in order), given by {@link #screenFrame} alone.
 * In HUD mode the screen outline takes the glass colour and a virtual-image frame scaled by
 * the virtual-image scale is added.</p>
 *
 * <p>取景只随尺寸与偏移的台阶跳档：拖滑块不整幅连续缩放，视角由页面拖动给定。线宽按像素
 * 归一，不随取景变细。预览不读图、不求值、不修改客户端方块实体。
 * Framing follows the size and offset in fixed steps, so dragging a slider never rescales the
 * view continuously; the page supplies the orbit. Stroke widths are normalised to pixels and
 * do not thin out with the framing. The preview never reads the graph, evaluates anything or
 * mutates the client block entity.</p>
 */
public final class MonitorScreenPreview {

    /** 取景半径的最小值与台阶（方块）/ the minimum extent and its step, in blocks. */
    static final float EXTENT_MIN = 2f;
    static final float EXTENT_STEP = 2f;
    /** 场景包围半径之外的取景余量 / headroom added around the scene's bounding radius. */
    private static final float EXTENT_PAD = 1.15f;

    // 内容色（不是界面框架色，不随主题）：屏幕线框 / HUD 玻璃 / 虚像框 / 引导线。
    // Content colours (not chrome, they do not follow the theme): screen / HUD glass / virtual image / guide.
    private static final float[] SCREEN_RGB = {0.40f, 0.88f, 1.00f};
    private static final float[] GLASS_RGB = {0.62f, 0.78f, 1.00f};
    private static final float[] VIRTUAL_RGB = {0.55f, 0.95f, 0.66f};
    private static final float[] GUIDE_RGB = {1.00f, 0.67f, 0.10f};

    private MonitorScreenPreview() {}

    /**
     * 取景半径（方块）：从方块中心量到最远的屏幕角，再留余量、按台阶上取整。台阶之内拖滑块
     * 不改变比例。
     * <p>The framing radius in blocks: from the block centre to the farthest screen corner,
     * plus headroom, rounded up to a step. Dragging a slider inside one step keeps the scale.</p>
     * @param geometry 屏幕几何 / the screen geometry
     * @return 取景半径 / the framing radius
     */
    public static float extent(MonitorScreenGeometry geometry) {
        MonitorScreenGeometry g = finite(geometry);
        float dx = g.x(), dy = g.y() - 0.5f, dz = g.z();
        float offset = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        float halfW = Math.max(0f, g.width()) * 0.5f, halfH = Math.max(0f, g.length()) * 0.5f;
        float corner = (float) Math.sqrt(halfW * halfW + halfH * halfH);
        float raw = Math.max(EXTENT_MIN, (offset + corner) * EXTENT_PAD);
        return (float) (Math.ceil(raw / EXTENT_STEP - 1e-6) * EXTENT_STEP);
    }

    /** 预览矩形内每方块占的像素数（两侧各留 8 像素，下限 1）。
     *  @param width 矩形宽 / rect width
     *  @param height 矩形高 / rect height
     *  @param extent 取景半径 / framing radius
     *  @return 像素每方块 / pixels per block */
    public static float pixelsPerBlock(int width, int height, float extent) {
        return Math.max(1f, Math.min(width * 0.5f - 8f, height * 0.5f - 8f) / Math.max(EXTENT_MIN, extent));
    }

    /** 屏幕在「方块相对坐标架」里的位姿。该坐标架原点在方块中心、已绕 Y 轴转过负朝向角；
     *  这里再平移 (x, y − ½, z)（高度自方块底面量起），然后依次偏航、俯仰、滚转。
     * <p>The screen's pose in the block-relative frame: that frame sits at the block centre
     * and is already rotated about Y by the negative facing angle; this translates by
     * (x, y − ½, z) (height is measured from the block's base), then applies yaw, pitch and
     * roll in that order.</p>
     * @param geometry 屏幕几何 / the screen geometry
     * @return 位姿矩阵 / the pose matrix */
    static Matrix4f screenFrame(MonitorScreenGeometry geometry) {
        MonitorScreenGeometry g = finite(geometry);
        return new Matrix4f()
            .translate(g.x(), g.y() - 0.5f, g.z())
            .rotateY((float) Math.toRadians(g.yaw()))
            .rotateX((float) Math.toRadians(g.pitch()))
            .rotateZ((float) Math.toRadians(g.roll()));
    }

    /** 方块朝向角（度）：与世界渲染器同一取法 / the block's facing angle in degrees, as the world renderer takes it. */
    static float facingYDegrees(BlockState state) {
        return state != null && state.hasProperty(HorizontalDirectionalBlock.FACING)
            ? state.getValue(HorizontalDirectionalBlock.FACING).toYRot() : 0f;
    }

    /**
     * 在 GUI 矩形内画预览。
     * <p>Draws the preview inside a GUI rect.</p>
     * @param g 画布 / the canvas
     * @param x 矩形左缘 / rect left
     * @param y 矩形上缘 / rect top
     * @param width 矩形宽 / rect width
     * @param height 矩形高 / rect height
     * @param state 方块状态（空则不画底座）/ block state (null skips the base)
     * @param geometry 草稿几何 / the draft geometry
     * @param hud 是否按 HUD 玻璃配色 / whether to draw in HUD glass colours
     * @param yawDegrees 视角偏航 / orbit yaw
     * @param pitchDegrees 视角俯仰 / orbit pitch
     * @param clipTop 裁剪上缘 / clip top
     * @param clipBottom 裁剪下缘 / clip bottom
     */
    public static void render(GuiGraphics g, int x, int y, int width, int height, BlockState state,
                              MonitorScreenGeometry geometry, boolean hud, float yawDegrees, float pitchDegrees,
                              int clipTop, int clipBottom) {
        if (width <= 0 || height <= 0) return;
        int clipHi = Math.max(y, clipTop);
        int clipLo = Math.min(y + height, clipBottom);
        if (clipLo <= clipHi) return;
        MonitorScreenGeometry geo = finite(geometry);
        float extent = extent(geo);
        float ppb = pixelsPerBlock(width, height, extent);
        float depthPerBlock = Math.min(ppb, 32f / extent);
        float pitch = Math.clamp(pitchDegrees, 5f, 85f);

        g.flush();
        g.enableScissor(x, clipHi, x + width, clipLo);
        PoseStack ps = g.pose();
        ps.pushPose();
        try (ByteBufferBuilder storage = new ByteBufferBuilder(8192)) {
            // 专用缓冲在裁剪范围内绘制完毕，不把预览顶点留在 GUI 或世界批次。
            // A private buffer drawn inside the scissor; no preview vertices stay in GUI or world batches.
            var buffer = MultiBufferSource.immediate(storage);
            ps.translate(x + width * 0.5f, y + height * 0.5f, 36);
            ps.scale(ppb, -ppb, depthPerBlock);
            ps.mulPose(Axis.XP.rotationDegrees(pitch));
            ps.mulPose(Axis.YP.rotationDegrees(yawDegrees));
            // 方块图标过小时放大以保持可辨识，始终锚在预览中心。
            // Enlarge a tiny block symbol for readability; it stays anchored at the preview centre.
            if (state != null) renderBlock(state, ps, buffer, Math.max(1f, 5f / ppb));

            Matrix4f base = new Matrix4f(ps.last().pose())
                .rotateY((float) Math.toRadians(-facingYDegrees(state)));
            VertexConsumer vc = buffer.getBuffer(MonitorRenderTypes.SCREEN_PIXEL);
            referenceGrid(base, vc, extent, 0.35f / ppb);
            if (geo.x() != 0f || geo.y() != 0.5f || geo.z() != 0f) {
                line(base, vc, 0f, 0f, 0f, geo.x(), geo.y() - 0.5f, geo.z(), 0.6f / ppb,
                    GUIDE_RGB[0], GUIDE_RGB[1], GUIDE_RGB[2], 0.65f);
            }

            Matrix4f screen = new Matrix4f(base).mul(screenFrame(geo));
            float[] colour = hud ? GLASS_RGB : SCREEN_RGB;
            float halfW = Math.max(0f, geo.width()) * 0.5f, halfH = Math.max(0f, geo.length()) * 0.5f;
            frame(screen, vc, halfW, halfH, 0.7f / ppb, colour, 0.95f);
            float inset = GeometryConstants.BEZEL_MARGIN;
            if (halfW - inset > 1e-3f && halfH - inset > 1e-3f) {
                frame(screen, vc, halfW - inset, halfH - inset, 0.45f / ppb, colour, 0.55f);
            }
            float virtual = Math.clamp(geo.virtualImageScale(), 0.25f, 4f);
            if (hud && virtual != 1f) {
                frame(screen, vc, halfW * virtual, halfH * virtual, 0.45f / ppb, VIRTUAL_RGB, 0.7f);
            }
            buffer.endBatch();
        } finally {
            ps.popPose();
            g.disableScissor();
        }
    }

    /** 屏幕平面内以原点为中心的矩形框（四条粗线）/ a centred rectangle in the screen plane (four thick lines). */
    private static void frame(Matrix4f m, VertexConsumer vc, float halfW, float halfH, float halfWidth,
                              float[] rgb, float alpha) {
        float r = rgb[0], g = rgb[1], b = rgb[2];
        line(m, vc, -halfW, -halfH, 0f, halfW, -halfH, 0f, halfWidth, r, g, b, alpha);
        line(m, vc, halfW, -halfH, 0f, halfW, halfH, 0f, halfWidth, r, g, b, alpha);
        line(m, vc, halfW, halfH, 0f, -halfW, halfH, 0f, halfWidth, r, g, b, alpha);
        line(m, vc, -halfW, halfH, 0f, -halfW, -halfH, 0f, halfWidth, r, g, b, alpha);
    }

    /** 方块底座：按方块状态渲染模型，中心锚在预览原点。
     *  The block base: the state's model rendered about the preview origin. */
    private static void renderBlock(BlockState state, PoseStack ps, MultiBufferSource.BufferSource buffer, float size) {
        ps.pushPose();
        try {
            ps.scale(size, size, size);
            ps.translate(-0.5, -0.5, -0.5);
            Minecraft.getInstance().getBlockRenderer().renderSingleBlock(state, ps, buffer,
                LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        } finally {
            ps.popPose();
        }
        buffer.endBatch();
    }

    /** 非有限字段回落到出厂值，草稿半输入也不会画出非法几何。
     *  Non-finite fields fall back to the factory values, so a half-typed draft never yields invalid geometry. */
    private static MonitorScreenGeometry finite(MonitorScreenGeometry geometry) {
        if (geometry == null) return MonitorScreenGeometry.DEFAULT;
        MonitorScreenGeometry out = geometry;
        for (int i = 0; i < MonitorScreenGeometry.FIELD_COUNT; i++) {
            if (!Float.isFinite(geometry.field(i))) out = out.withField(i, MonitorScreenGeometry.DEFAULT.field(i));
        }
        return out;
    }
}
