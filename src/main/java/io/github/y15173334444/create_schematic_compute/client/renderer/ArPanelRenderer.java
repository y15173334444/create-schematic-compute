package io.github.y15173334444.create_schematic_compute.client.renderer;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexSorting;
import io.github.y15173334444.create_schematic_compute.entity.ArPanelEntity;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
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
        // 世界 pass 不出几何：内容与边框都在 HUD 阶段画——ClientSetup.onRenderGuiPre 先写
        // 离屏内容面，再调 drawAllAtHudStage 画面板四边形。
        // Nothing is drawn in the world pass: content and border draw at the HUD stage —
        // ClientSetup.onRenderGuiPre paints the offscreen content surface first, then calls
        // drawAllAtHudStage for the panel quads.
    }

    /**
     * HUD 阶段统一出全部可见面板的四边形（世界矩阵手搭：视图 = 相机旋转共轭 × 平移 −eye，
     * 投影 = getProjectionMatrix(fov)——与 GameRenderer 世界 pass 同构）。
     * Draw every visible panel's quad at the HUD stage (hand-built world matrices:
     * view = camera-rotation conjugate × translate −eye, projection =
     * getProjectionMatrix(fov) — the same construction as the world pass).
     *
     * <p>已知取舍：HUD 阶段的场景深度缓冲已被 GUI 清除，面板**不被世界几何遮挡**
     * （全息显示器虚像同款穿透先例）；批 5 如需遮挡再上深度预通道。</p>
     * <p>Known trade-off: the scene depth is cleared before the HUD stage, so the panel
     * is <b>not occluded by world geometry</b> (the monitor's virtual-image precedent);
     * batch 5 can add a depth pre-pass if occlusion matters.</p>
     */
    public static void drawAllAtHudStage(Minecraft mc) {
        if (mc.level == null) return;
        var panels = new java.util.ArrayList<ArPanelEntity>();
        for (var e : mc.level.entitiesForRendering()) {
            if (e instanceof ArPanelEntity p) panels.add(p);
        }
        if (panels.isEmpty()) return;

        Camera cam = mc.gameRenderer.getMainCamera();
        Vec3 eye = cam.getPosition();
        Matrix4f view = new Matrix4f()
            .rotation(cam.rotation().conjugate(new Quaternionf()))
            .translate((float) -eye.x, (float) -eye.y, (float) -eye.z);
        Matrix4f proj = mc.gameRenderer.getProjectionMatrix(mc.options.fov().get());

        Matrix4f prevProj = RenderSystem.getProjectionMatrix();
        var mv = RenderSystem.getModelViewStack();
        mv.pushMatrix();
        try {
            RenderSystem.setProjectionMatrix(proj, VertexSorting.DISTANCE_TO_ORIGIN);
            mv.set(view);
            RenderSystem.applyModelViewMatrix();
            var buffer = mc.renderBuffers().bufferSource();
            for (ArPanelEntity p : panels) {
                ArPanelBasis.Basis basis = ArPanelBasis.fromYawPitchDeg(p.getYRot(), p.getXRot());
                ArPanelBasis.assertRightHanded(basis);
                float hw = ArPanelEntity.PANEL_WIDTH / 2f;
                float hh = hw * ArPanelContentSurface.canvasH() / (float) ArPanelContentSurface.canvasW();
                Matrix4f m = new Matrix4f().translation(
                    (float) p.getX(), (float) p.getY(), (float) p.getZ());
                Vector3f[] c = ArPanelBasis.corners(basis, hw, hh);
                VertexConsumer content = buffer.getBuffer(
                    net.neoforged.neoforge.client.NeoForgeRenderTypes.getUnlitTranslucent(
                        ArPanelContentSurface.TEXTURE_LOCATION));
                emitQuad(content, m, c, basis.normal());
                VertexConsumer border = buffer.getBuffer(MonitorRenderTypes.SCREEN_PIXEL);
                Vector3f[] o = ArPanelBasis.corners(basis, hw + BORDER, hh + BORDER);
                for (int i = 0; i < 4; i++) {
                    emitThickLine(border, m, o[i], o[(i + 1) % 4], basis.normal(), BORDER);
                }
            }
            buffer.endBatch();
        } finally {
            mv.popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(prevProj, VertexSorting.ORTHOGRAPHIC_Z);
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
                // overlay 用原版常量：setUv1(0, 0) 会选中 overlay 纹理的受伤红层（整块面板泛红）。
                // Overlay via the vanilla constant: setUv1(0, 0) would select the hurt red layer
                // of the overlay texture (the whole panel turns red).
                .setOverlay(OverlayTexture.NO_OVERLAY)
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
