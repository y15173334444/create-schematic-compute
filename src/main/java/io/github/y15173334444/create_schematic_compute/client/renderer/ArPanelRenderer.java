package io.github.y15173334444.create_schematic_compute.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.y15173334444.create_schematic_compute.entity.ArPanelEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * AR 图面板世界渲染器：内容 quad 采样离屏纹理 + 细边框。
 * World renderer for the AR panel: a content quad sampling the offscreen texture plus
 * a thin border.
 *
 * <p>几何走 {@link ArPanelBasis}（右手系；det = −1 内容镜像——单测钉死）。内容自发光
 * （{@code POSITION_TEX_COLOR} 无光照贴图），与全息显示器同一口味。</p>
 * <p>Geometry via {@link ArPanelBasis} (right-handed; det = −1 mirrors the content — pinned
 * by unit tests). Content is self-illuminated ({@code POSITION_TEX_COLOR}, no lightmap),
 * matching the holographic monitor's taste.</p>
 */
public class ArPanelRenderer extends EntityRenderer<ArPanelEntity> {

    /** 边框半宽（方块）/ border half-thickness in blocks. */
    private static final float BORDER = 0.015f;
    private static final float BR = 0.55f, BG = 0.75f, BB = 0.95f;

    public ArPanelRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    @Override
    public ResourceLocation getTextureLocation(ArPanelEntity entity) {
        // 自定义顶点路径不走图集；接口仍要求一个位置（内容面注册口）。
        // The custom vertex path does not use an atlas; the interface still wants a
        // location (the content-surface registration).
        return ArPanelContentSurface.TEXTURE_LOCATION;
    }

    @Override
    public void render(ArPanelEntity entity, float entityYaw, float partialTick,
                       PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        ArPanelBasis.Basis basis = ArPanelBasis.fromYawPitchDeg(entityYaw, entity.getXRot());
        ArPanelBasis.assertRightHanded(basis);

        // 面板宽固定、高随画布宽高比（画布=窗口尺寸，见 ArPanelContentSurface.canvasW）
        // Fixed panel width; height follows the canvas aspect (canvas = window size).
        float hw = ArPanelEntity.PANEL_WIDTH / 2f;
        float hh = hw * ArPanelContentSurface.canvasH() / (float) ArPanelContentSurface.canvasW();
        Matrix4f m = poseStack.last().pose();

        if (System.nanoTime() - lastTexDiagNs > 2_000_000_000L) {
            lastTexDiagNs = System.nanoTime();
            var mc = net.minecraft.client.Minecraft.getInstance();
            var tex = mc.getTextureManager().getTexture(ArPanelContentSurface.TEXTURE_LOCATION);
            int fboTex = ArPanelContentSurface.target() != null
                ? ArPanelContentSurface.target().getColorTextureId() : -1;
            io.github.y15173334444.create_schematic_compute.SchematicCompute.LOGGER.info(
                "[ardiag] quad texId={} fboTexId={} texClass={} (match={})",
                tex.getId(), fboTex, tex.getClass().getSimpleName(), tex.getId() == fboTex);
        }

        // 内容 quad（TL→TR→BR→BL，UV v=0 在上）——NeoForge unlit 通道：
        // 自发光面板不能乘光照贴图（uv1/uv2 归属填错 = 采到暗光 = 暗红/黑，2026-12-20
        // 实证）；getUnlitTranslucent 明示「fullbright quads look correct」。
        // Content quad (TL→TR→BR→BL, UV v=0 at the top) on the NeoForge unlit path:
        // a self-lit panel must not multiply the lightmap (wrong uv1/uv2 slot = dark
        // sample = maroon/black, proven 2026-12-20); getUnlitTranslucent is documented
        // for exactly "fullbright quads look correct".
        Vector3f[] c = ArPanelBasis.corners(basis, hw, hh);
        VertexConsumer content = buffer.getBuffer(
            net.neoforged.neoforge.client.NeoForgeRenderTypes.getUnlitTranslucent(
                ArPanelContentSurface.TEXTURE_LOCATION));
        emitQuad(content, m, c, basis.normal());

        // 细边框：四条加厚线（SCREEN_PIXEL 同款 POSITION_COLOR，自发光）
        // Thin border: four thick lines (SCREEN_PIXEL-style POSITION_COLOR, self-lit).
        VertexConsumer border = buffer.getBuffer(MonitorRenderTypes.SCREEN_PIXEL);
        Vector3f[] o = ArPanelBasis.corners(basis, hw + BORDER, hh + BORDER);
        for (int i = 0; i < 4; i++) {
            Vector3f a = o[i], b = o[(i + 1) % 4];
            emitThickLine(border, m, a, b, basis.normal(), BORDER);
        }
    }

    private static long lastTexDiagNs = 0L;

    private static void emitQuad(VertexConsumer buf, Matrix4f m, Vector3f[] c, Vector3f normal) {
        // V 翻转：纹理行 0 = FBO 底 = 画布底（flip V: texture row 0 is the canvas bottom）
        float[][] uv = {{0, 1}, {1, 1}, {1, 0}, {0, 0}};
        for (int i = 0; i < 4; i++) {
            buf.addVertex(m, c[i].x, c[i].y, c[i].z)
                .setUv(uv[i][0], uv[i][1])
                .setColor(255, 255, 255, 255)
                .setUv1(0, 0) // overlay = NO_OVERLAY
                .setUv2(ArPanelRenderTypes.FULLBRIGHT_UV, ArPanelRenderTypes.FULLBRIGHT_UV)
                // NEW_ENTITY 格式含 Normal 元素——漏设会 Missing elements in vertex: Normal（2026-12-20 崩溃实证）
                // The NEW_ENTITY format carries a Normal element — missing it throws
                // "Missing elements in vertex: Normal" (crash-proven 2026-12-20).
                .setNormal(normal.x, normal.y, normal.z);
        }
    }

    /** 以面板法线为厚线朝向画加厚线段（两三角近似的四边形）。
     *  Draw a thick segment facing along the panel normal (a quad). */
    private static void emitThickLine(VertexConsumer buf, Matrix4f m,
                                      Vector3f a, Vector3f b, Vector3f normal, float half) {
        // 线方向 × 法线 = 侧向（保证厚度朝面板平面内）
        // segment × normal = side (thickness lies in the panel plane).
        Vector3f dir = new Vector3f(b).sub(a);
        if (dir.lengthSquared() < 1e-12f) return;
        dir.normalize();
        Vector3f side = dir.cross(new Vector3f(normal)).normalize().mul(half);
        buf.addVertex(m, a.x + side.x, a.y + side.y, a.z + side.z).setColor(BR, BG, BB, 1f);
        buf.addVertex(m, b.x + side.x, b.y + side.y, b.z + side.z).setColor(BR, BG, BB, 1f);
        buf.addVertex(m, b.x - side.x, b.y - side.y, b.z - side.z).setColor(BR, BG, BB, 1f);
        buf.addVertex(m, a.x - side.x, a.y - side.y, a.z - side.z).setColor(BR, BG, BB, 1f);
    }
}
