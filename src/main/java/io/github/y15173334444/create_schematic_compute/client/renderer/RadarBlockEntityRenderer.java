package io.github.y15173334444.create_schematic_compute.client.renderer;

import io.github.y15173334444.create_schematic_compute.blocks.RadarBlockEntity;
import io.github.y15173334444.create_schematic_compute.client.ClientSetup;
import io.github.y15173334444.create_schematic_compute.graph.TargetRecord;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;

public class RadarBlockEntityRenderer implements BlockEntityRenderer<RadarBlockEntity> {

    // Reusable objects to avoid per-frame allocations (Phase 1 optimization)
    private final org.joml.Vector3f reusableVec = new org.joml.Vector3f();
    private org.joml.Quaternionf reusableQuat = null;

    private static final float PREVIEW_PITCH = 35.26439f;
    private static final float PREVIEW_YAW = 45f;

    // 与扫描面板图例共用颜色。 / Colors shared with the scan panel legend.
    public static final int SCAN_VOLUME_COLOR = 0xFF50D6FF;
    public static final int LOCK_RADIUS_COLOR = 0xFFFFD46B;
    public static final int SCAN_OUTSIDE_COLOR = 0xFFA7AFBD;
    public static final int SCAN_TOO_NEAR_COLOR = 0xFFFF985C;
    public static final int SCAN_ELIGIBLE_COLOR = 0xFF64EDAD;

    private static final int SPHERE_STEPS = 32;
    private static final float[] RING_SIN = new float[SPHERE_STEPS];
    private static final float[] RING_COS = new float[SPHERE_STEPS];
    static {
        for (int i = 0; i < SPHERE_STEPS; i++) {
            double angle = Math.TAU * i / SPHERE_STEPS;
            RING_SIN[i] = (float) Math.sin(angle);
            RING_COS[i] = (float) Math.cos(angle);
        }
    }

    // 方块单位的固定示例点：调整滑块时只改变包围线和点的资格，不挪动示例。
    // Fixed samples in block units: dragging sliders changes the boundaries and eligibility, not the points.
    private static final float[][] SCAN_SAMPLES = {
        {0.25f, 0.6f, -0.75f}, {-2, 3, -4}, {-8, 5, 4}, {12, -5, 11}, {-21, -4, 5}, {29, 15, -12}, {-39, 0, 20},
        {71, -50, -61}, {119, -66, -93}, {145, 30, 15}
    };

    public RadarBlockEntityRenderer(BlockEntityRendererProvider.Context ctx) {}

    /**
     * 在 GUI 矩形内渲染视觉草稿；偏移量与世界渲染一样使用雷达朝向的局部方块单位。
     * 取景只随缩放和 8 格台阶的偏移量跳档，拖动滑块不再整幅连续缩放；视角由页面拖动。
     * Render a visual draft inside the GUI rectangle; offsets use the same facing-relative
     * block units as the world renderer. Framing follows the scale and offset in 8-block
     * buckets only (no continuous zoom while dragging), and the page supplies the orbit.
     */
    public static void renderPreview(GuiGraphics graphics, int x, int y, int width, int height,
                                     BlockState state, boolean holographic, float scale,
                                     float offsetX, float offsetY, float offsetZ,
                                     float yawDegrees, float pitchDegrees,
                                     int clipTop, int clipBottom) {
        if (width <= 0 || height <= 0) return;
        int clipHi = Math.max(y, clipTop);
        int clipLo = Math.min(y + height, clipBottom);
        if (clipLo <= clipHi) return;
        float axisLen = (Float.isFinite(scale) ? Math.max(1f, Math.min(32f, scale)) : 4f) * 0.5f;
        offsetX = finiteOffset(offsetX);
        offsetY = finiteOffset(offsetY);
        offsetZ = finiteOffset(offsetZ);
        float facing = facingYDegrees(state);
        float pitch = Math.clamp(pitchDegrees, 5f, 85f);

        // 参考网格（方块底面）+ 8 格台阶的偏移取景：小幅拖动不改变比例。
        // Reference grid at the block's bottom face; offset framing steps in 8-block buckets
        // so small drags never rescale the view.
        float maxOffset = Math.max(Math.abs(offsetX), Math.max(Math.abs(offsetY), Math.abs(offsetZ)));
        float offsetExtent = (float) (Math.ceil(maxOffset / 8f) * 8f * 1.1f);
        float extent = Math.max(4f, Math.max(axisLen * 1.6f, offsetExtent));
        float pixelsPerBlock = Math.max(1f, Math.min(width * 0.5f - 8f, height * 0.5f - 8f) / extent);
        float depthPerBlock = Math.min(pixelsPerBlock, 32f / extent);
        // 小视口下只补偿线宽/标记大小，不改变几何坐标或标记位置。
        // Add a small visibility floor to strokes and markers, without moving any geometry.
        float detail = Math.max(1f, 16f / Math.max(pixelsPerBlock, 1f));

        graphics.flush();
        graphics.enableScissor(x, clipHi, x + width, clipLo);
        PoseStack ps = graphics.pose();
        ps.pushPose();
        try (ByteBufferBuilder storage = new ByteBufferBuilder(8192)) {
            // 专用缓冲在裁剪范围内绘制完毕，不把预览顶点留在 GUI 或世界批次。
            // Flush a private buffer inside the scissor; don't leave preview vertices in GUI/world batches.
            var buffer = MultiBufferSource.immediate(storage);
            ps.translate(x + width * 0.5f, y + height * 0.5f, 36);
            ps.scale(pixelsPerBlock, -pixelsPerBlock, depthPerBlock);
            ps.mulPose(Axis.XP.rotationDegrees(pitch));
            ps.mulPose(Axis.YP.rotationDegrees(yawDegrees));

            renderPreviewModel(state, ps, buffer, facing, 1f);
            ps.mulPose(Axis.YP.rotationDegrees(-facing));

            Matrix4f center = ps.last().pose();
            var vc = buffer.getBuffer(MonitorRenderTypes.SCREEN_PIXEL);
            renderReferenceGrid(center, vc, extent, detail);
            // 原点 → 全息中心的引导线：偏移方向一眼可读。
            // Guide line from the block to the hologram centre: the offset direction reads at a glance.
            if (offsetX != 0 || offsetY != 0 || offsetZ != 0) {
                line(center, vc, 0, 0, 0, offsetX, offsetY, offsetZ, 0.02f * detail,
                    1f, 0.667f, 0.1f, 0.6f);
            }

            ps.pushPose();
            try {
                ps.translate(offsetX, offsetY, offsetZ);
                Matrix4f m = ps.last().pose();
                renderDisplay(m, vc, axisLen, holographic ? 1 : 0, detail);
                // 示例目标不访问实体、扫描结果或锁定状态。 / Sample markers never access live scan or lock state.
                renderTarget(m, vc, -0.55f * axisLen, 0.45f * axisLen, 0.20f * axisLen, TargetRecord.TYPE_MOB, false, detail);
                renderTarget(m, vc, 0.65f * axisLen, 0.2f * axisLen, -0.50f * axisLen, TargetRecord.TYPE_PLAYER, true, detail);
                renderTarget(m, vc, 0.18f * axisLen, -0.60f * axisLen, 0.65f * axisLen, TargetRecord.TYPE_SABLE, false, detail);
            } finally {
                ps.popPose();
            }
            buffer.endBatch();
        } finally {
            ps.popPose();
            graphics.disableScissor();
        }
    }

    /** 方块底面参考网格，原点两轴线略亮。 / Reference grid on the block's bottom face;
     *  the two origin lines are slightly brighter. */
    private static void renderReferenceGrid(Matrix4f m, VertexConsumer vc, float extent, float detail) {
        int steps = (int) Math.ceil(extent);
        float y = -0.52f;
        for (int i = -steps; i <= steps; i++) {
            float v = i;
            float alpha = i == 0 ? 0.30f : 0.13f;
            line(m, vc, -extent, y, v, extent, y, v, 0.01f * detail, 0.85f, 0.82f, 0.72f, alpha);
            line(m, vc, v, y, -extent, v, y, extent, 0.01f * detail, 0.85f, 0.82f, 0.72f, alpha);
        }
    }

    /** 距离过大时不把球形边界假画成更小的球。 / Omit an overly distant boundary rather than drawing a falsely small sphere. */
    public static boolean isScanLockRadiusOffscreen(int scanRange, float lockDistance) {
        return Float.isFinite(lockDistance) && lockDistance > 2f * Math.max(32, Math.clamp(scanRange, 1, 128));
    }

    /**
     * 预览世界轴向扫描立方体和锁定最小距离球；示例不读取实际实体或扫描状态。
     * Preview the world-aligned scan cube and minimum lock-distance sphere without reading live targets or scan state.
     */
    public static void renderScanPreview(GuiGraphics g, int x, int y, int width, int height, BlockState state,
                                         int scanRange, float lockDistance, int clipTop, int clipBottom) {
        if (width <= 0 || height <= 0) return;
        int clipHi = Math.max(y, clipTop);
        int clipLo = Math.min(y + height, clipBottom);
        if (clipLo <= clipHi) return;
        float range = Math.clamp(scanRange, 1, 128);
        float radius = Float.isFinite(lockDistance) ? Math.max(0, lockDistance) : 0;
        boolean drawSphere = radius > 0 && !isScanLockRadiusOffscreen(scanRange, radius);
        // 给立方体外的固定点留余量；缩放外观，但不缩放两种体积或各点之间的相对距离。
        // Leave room for fixed targets outside the cube; zoom the view, not the relative geometry.
        float extent = Math.max(7f, Math.max(2.06f * range, drawSphere ? 1.10f * radius : 0));
        float pixelsPerBlock = Math.max(1f, Math.min(width, height) * 0.5f - 5f) / extent;
        float depthPerBlock = Math.min(pixelsPerBlock, 28f / extent);
        float stroke = 0.55f / pixelsPerBlock;
        float marker = 1.55f / pixelsPerBlock;

        g.flush();
        g.enableScissor(x, clipHi, x + width, clipLo);
        PoseStack ps = g.pose();
        ps.pushPose();
        try (ByteBufferBuilder storage = new ByteBufferBuilder(16384)) {
            var buffer = MultiBufferSource.immediate(storage);
            ps.translate(x + width * 0.5f, y + height * 0.5f, 36);
            ps.scale(pixelsPerBlock, -pixelsPerBlock, depthPerBlock);
            ps.mulPose(Axis.XP.rotationDegrees(PREVIEW_PITCH));
            ps.mulPose(Axis.YP.rotationDegrees(PREVIEW_YAW));
            // 只放大方块图标以保持可辨识；它始终锚在扫描中心。
            // Enlarge only the block symbol for readability, keeping it anchored at the scan center.
            renderPreviewModel(state, ps, buffer, facingYDegrees(state), Math.max(1f, 6f / pixelsPerBlock));
            Matrix4f m = ps.last().pose();
            var vc = buffer.getBuffer(MonitorRenderTypes.SCREEN_PIXEL);
            wireframeBox(m, vc, 0, 0, 0, range, red(SCAN_VOLUME_COLOR), green(SCAN_VOLUME_COLOR), blue(SCAN_VOLUME_COLOR),
                0.72f, stroke);
            if (drawSphere) {
                sphereRing(m, vc, radius, 0, 0, stroke);
                sphereRing(m, vc, radius, 0, 1, stroke);
                sphereRing(m, vc, radius, 0, 2, stroke);
                sphereRing(m, vc, radius * 0.8660254f, radius * 0.5f, 1, stroke);
                sphereRing(m, vc, radius * 0.8660254f, -radius * 0.5f, 1, stroke);
            }
            for (float[] point : SCAN_SAMPLES) {
                float px = point[0], py = point[1], pz = point[2];
                // 太远的示例从视体积裁掉，否则沿观察轴远离的点可能仍压在画布中央。
                // Cull distant samples beyond the scene, even when they project near the center along the viewing axis.
                float distance = sampleDistance(px, py, pz);
                if (distance > 1.2f * extent) continue;
                int rgb = scanSampleColor(px, py, pz, range, radius);
                cube(m, vc, px, py, pz, marker, red(rgb), green(rgb), blue(rgb), 0.92f);
            }
            buffer.endBatch();
        } finally {
            ps.popPose();
            g.disableScissor();
        }
    }

    // 与 AABB.contains 及 TargetAssignment 一致：扫描上界不含，锁定最小距离含边界。
    // Match AABB.contains and TargetAssignment: exclusive upper cube edges, inclusive lock minimum.
    static int scanSampleColor(float x, float y, float z, float range, float radius) {
        if (x < -range || x >= range || y < -range || y >= range || z < -range || z >= range) {
            return SCAN_OUTSIDE_COLOR;
        }
        return radius > 0 && sampleDistance(x, y, z) < radius ? SCAN_TOO_NEAR_COLOR : SCAN_ELIGIBLE_COLOR;
    }

    private static float sampleDistance(float x, float y, float z) {
        return (float) Math.sqrt(x * x + y * y + z * z);
    }

    private static void sphereRing(Matrix4f m, VertexConsumer vc, float radius, float height, int axis, float width) {
        for (int i = 0; i < SPHERE_STEPS; i++) {
            int next = (i + 1) % SPHERE_STEPS;
            float u1 = radius * RING_COS[i], v1 = radius * RING_SIN[i];
            float u2 = radius * RING_COS[next], v2 = radius * RING_SIN[next];
            float x1 = axis == 0 ? height : u1, y1 = axis == 1 ? height : axis == 0 ? u1 : v1;
            float x2 = axis == 0 ? height : u2, y2 = axis == 1 ? height : axis == 0 ? u2 : v2;
            line(m, vc, x1, y1, axis == 2 ? height : v1, x2, y2, axis == 2 ? height : v2,
                width, red(LOCK_RADIUS_COLOR), green(LOCK_RADIUS_COLOR), blue(LOCK_RADIUS_COLOR), 0.56f);
        }
    }

    private static float red(int color) { return ((color >>> 16) & 255) / 255f; }
    private static float green(int color) { return ((color >>> 8) & 255) / 255f; }
    private static float blue(int color) { return (color & 255) / 255f; }

    private static void renderPreviewModel(BlockState state, PoseStack ps, MultiBufferSource.BufferSource buffer,
                                           float facing, float size) {
        Minecraft minecraft = Minecraft.getInstance();
        ps.pushPose();
        try {
            ps.scale(size, size, size);
            ps.pushPose();
            try {
                ps.translate(-0.5, -0.5, -0.5);
                minecraft.getBlockRenderer().renderSingleBlock(state, ps, buffer, LightTexture.FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY);
            } finally {
                ps.popPose();
            }
            ps.mulPose(Axis.YP.rotationDegrees(-facing));
            renderDish(minecraft, state, ps, buffer.getBuffer(Sheets.solidBlockSheet()), 0.6f,
                LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            buffer.endBatch();
        } finally {
            ps.popPose();
        }
    }

    private static float finiteOffset(float offset) {
        return Float.isFinite(offset) ? offset : 0f;
    }

    private static float facingYDegrees(BlockState state) {
        return state.hasProperty(HorizontalDirectionalBlock.FACING)
            ? state.getValue(HorizontalDirectionalBlock.FACING).toYRot() : 0f;
    }

    @Override
    public void render(RadarBlockEntity be, float partialTick, PoseStack ps, MultiBufferSource buffer, int light, int overlay) {
        var level = be.getLevel();
        if (level == null) return;

        int scanRange = be.scanRange;
        int displayScale = be.displayScale;
        boolean running = be.isRunning();

        ps.pushPose();
        var state = be.getBlockState();
        float facingYDeg = facingYDegrees(state);

        boolean onSable = !Float.isNaN(be.cachedSubYaw);

        ps.translate(0.5, 0.5, 0.5);
        ps.mulPose(Axis.YP.rotationDegrees(-facingYDeg));
        renderDish(Minecraft.getInstance(), state, ps, buffer.getBuffer(RenderType.solid()),
            (level.getGameTime() + partialTick) * 0.06f, light, overlay);

        ps.translate(be.displayX, be.displayY, be.displayZ);
        Matrix4f m = ps.last().pose();

        float axisLen = displayScale * 0.5f;
        var vc = buffer.getBuffer(MonitorRenderTypes.SCREEN_PIXEL);
        if (running) renderDisplay(m, vc, axisLen, be.displayStyle, 1f);

        double cx = onSable ? be.cachedSubWorldX : be.getBlockPos().getX() + 0.5;
        double cy = onSable ? be.cachedSubWorldY : be.getBlockPos().getY() + 0.5;
        double cz = onSable ? be.cachedSubWorldZ : be.getBlockPos().getZ() + 0.5;

        synchronized (be.targets) {
        if (running) {
        // 提升到循环外：四元数只创建一次
        org.joml.Quaternionf invQ = null;
        if (onSable && !Float.isNaN(be.cachedSubQw)) {
            if (reusableQuat == null) reusableQuat = new org.joml.Quaternionf();
            invQ = reusableQuat.set(be.cachedSubQx, be.cachedSubQy, be.cachedSubQz, be.cachedSubQw).conjugate();
        }
        float facingRad = (float) Math.toRadians(facingYDeg);
        for (var t : be.targets) {
            float dx = (float)(t.x() - cx);
            float dy = (float)(t.y() - cy);
            float dz = (float)(t.z() - cz);
            var v = reusableVec.set(dx, dy, dz);
            if (invQ != null) v.rotate(invQ);
            v.rotateY(facingRad);

            float rx = v.x / scanRange * axisLen;
            float ry = v.y / scanRange * axisLen;
            float rz = v.z / scanRange * axisLen;

            if (Math.abs(rx) > axisLen || Math.abs(ry) > axisLen || Math.abs(rz) > axisLen) continue;

            boolean highlight = be.lockMode == 1
                ? be.lockedTargets.contains(t.entityId())
                : be.activeTargets.contains(t.entityId());
            renderTarget(m, vc, rx, ry, rz, t.entityType(), highlight, 1f);
        }
        } // if (running)
        } // synchronized
        ps.popPose();
    }

    // 扫描碟使用实际烘焙模型，绕 (8, 2, 8) 像素处的几何中心旋转。
    // Use the actual baked dish and rotate it about its geometry center at (8, 2, 8) pixels.
    private static void renderDish(Minecraft minecraft, BlockState state, PoseStack ps, VertexConsumer vc,
                                   float rotation, int light, int overlay) {
        ps.pushPose();
        try {
            ps.translate(-0.5, -0.5, -0.5);
            ps.translate(0.5, 0.125, 0.5);
            ps.mulPose(Axis.YP.rotation(rotation));
            ps.translate(-0.5, -0.125, -0.5);
            ps.translate(0, 0.059375f, 0);
            var model = minecraft.getModelManager().getModel(ClientSetup.SCANNER_MODEL);
            minecraft.getBlockRenderer().getModelRenderer()
                .renderModel(ps.last(), vc, state, model, 1f, 1f, 1f, light, overlay);
        } finally {
            ps.popPose();
        }
    }

    // 世界与面板共享轴线、全息底面和标记；世界保持原始线宽与尺寸。
    // World and panel share axes, holo plane, and markers; world keeps original widths and sizes.
    private static void renderDisplay(Matrix4f m, VertexConsumer vc, float axisLen, int style, float detail) {
        if (style == 0) {
            float w = 0.02f * detail;
            float a = 0.25f;
            line(m, vc, 0, 0, 0,  axisLen, 0, 0, w, 0, 1, 1, a);
            line(m, vc, 0, 0, 0, -axisLen, 0, 0, w, 0, 1, 1, a);
            line(m, vc, 0, 0, 0, 0,  axisLen, 0, w, 0, 1, 0, a);
            line(m, vc, 0, 0, 0, 0, -axisLen, 0, w, 0, 1, 0, a);
            line(m, vc, 0, 0, 0, 0, 0,  axisLen, w, 1, 0, 1, a);
            line(m, vc, 0, 0, 0, 0, 0, -axisLen, w, 1, 0, 1, a);
        } else if (style == 1) {
            cube(m, vc, 0, 0, 0, 0.05f * detail, 1f, 1f, 1f);
            float by = -axisLen;
            q(m, vc, -axisLen, by, -axisLen, axisLen, by, -axisLen, axisLen, by, axisLen, -axisLen, by, axisLen, 0.2f, 0.4f, 0.9f, 0.3f);
        }
    }

    private static void renderTarget(Matrix4f m, VertexConsumer vc, float x, float y, float z,
                                     String type, boolean highlight, float detail) {
        float cr = 0f, cg = 0.667f, cb = 1f;
        if (TargetRecord.TYPE_MOB.equals(type)) { cr = 1f; cg = 0.667f; cb = 0f; }
        else if (TargetRecord.TYPE_SABLE.equals(type)) { cr = 0.667f; cg = 0f; cb = 1f; }
        cube(m, vc, x, y, z, 0.03f * detail, cr, cg, cb);
        if (highlight) wireframeBox(m, vc, x, y, z, 0.06f * detail, cr, cg, cb, 0.8f, 0.005f * detail);
    }

    private static void wireframeBox(Matrix4f m, VertexConsumer vc, float cx, float cy, float cz, float s,
                                     float r, float g, float b, float a, float hw) {
        float[][] edges = {
            {cx-s,cy-s,cz-s, cx+s,cy-s,cz-s}, {cx+s,cy-s,cz-s, cx+s,cy-s,cz+s},
            {cx+s,cy-s,cz+s, cx-s,cy-s,cz+s}, {cx-s,cy-s,cz+s, cx-s,cy-s,cz-s},
            {cx-s,cy+s,cz-s, cx+s,cy+s,cz-s}, {cx+s,cy+s,cz-s, cx+s,cy+s,cz+s},
            {cx+s,cy+s,cz+s, cx-s,cy+s,cz+s}, {cx-s,cy+s,cz+s, cx-s,cy+s,cz-s},
            {cx-s,cy-s,cz-s, cx-s,cy+s,cz-s}, {cx+s,cy-s,cz-s, cx+s,cy+s,cz-s},
            {cx+s,cy-s,cz+s, cx+s,cy+s,cz+s}, {cx-s,cy-s,cz+s, cx-s,cy+s,cz+s},
        };
        for (float[] e : edges) {
            float dx = e[3]-e[0], dy = e[4]-e[1], dz = e[5]-e[2];
            float len = (float)Math.sqrt(dx*dx+dy*dy+dz*dz);
            if (len < 0.001f) continue;
            float ux, uy, uz;
            if (Math.abs(dy/len) < 0.9f) { ux=0; uy=1; uz=0; } else { ux=1; uy=0; uz=0; }
            float vx=uy*dz-uz*dy, vy=uz*dx-ux*dz, vz=ux*dy-uy*dx;
            float vl=(float)Math.sqrt(vx*vx+vy*vy+vz*vz);
            vx=vx/vl*hw; vy=vy/vl*hw; vz=vz/vl*hw;
            float wx=dy*vz-dz*vy, wy=dz*vx-dx*vz, wz=dx*vy-dy*vx;
            float wl=(float)Math.sqrt(wx*wx+wy*wy+wz*wz);
            wx=wx/wl*hw; wy=wy/wl*hw; wz=wz/wl*hw;
            q(m, vc, e[0]+vx,e[1]+vy,e[2]+vz, e[3]+vx,e[4]+vy,e[5]+vz, e[3]+wx,e[4]+wy,e[5]+wz, e[0]+wx,e[1]+wy,e[2]+wz, r,g,b,a);
            q(m, vc, e[0]+wx,e[1]+wy,e[2]+wz, e[3]+wx,e[4]+wy,e[5]+wz, e[3]-vx,e[4]-vy,e[5]-vz, e[0]-vx,e[1]-vy,e[2]-vz, r,g,b,a);
            q(m, vc, e[0]-vx,e[1]-vy,e[2]-vz, e[3]-vx,e[4]-vy,e[5]-vz, e[3]-wx,e[4]-wy,e[5]-wz, e[0]-wx,e[1]-wy,e[2]-wz, r,g,b,a);
            q(m, vc, e[0]-wx,e[1]-wy,e[2]-wz, e[3]-wx,e[4]-wy,e[5]-wz, e[3]+vx,e[4]+vy,e[5]+vz, e[0]+vx,e[1]+vy,e[2]+vz, r,g,b,a);
        }
    }

    private static void line(Matrix4f m, VertexConsumer vc, float x1, float y1, float z1, float x2, float y2, float z2,
                      float w, float r, float g, float b, float a) {
        float dx = x2 - x1, dy = y2 - y1, dz = z2 - z1;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 0.001f) return;
        float ux, uy, uz;
        if (Math.abs(dy / len) < 0.9f) { ux = 0; uy = 1; uz = 0; } else { ux = 1; uy = 0; uz = 0; }
        float vx = uy * dz - uz * dy, vy = uz * dx - ux * dz, vz = ux * dy - uy * dx;
        float vl = (float) Math.sqrt(vx * vx + vy * vy + vz * vz);
        vx = vx / vl * w; vy = vy / vl * w; vz = vz / vl * w;
        float wx = dy * vz - dz * vy, wy = dz * vx - dx * vz, wz = dx * vy - dy * vx;
        float wl = (float) Math.sqrt(wx * wx + wy * wy + wz * wz);
        wx = wx / wl * w; wy = wy / wl * w; wz = wz / wl * w;
        q(m, vc, x1+vx, y1+vy, z1+vz, x2+vx, y2+vy, z2+vz, x2+wx, y2+wy, z2+wz, x1+wx, y1+wy, z1+wz, r, g, b, a);
        q(m, vc, x1+wx, y1+wy, z1+wz, x2+wx, y2+wy, z2+wz, x2-vx, y2-vy, z2-vz, x1-vx, y1-vy, z1-vz, r, g, b, a);
        q(m, vc, x1-vx, y1-vy, z1-vz, x2-vx, y2-vy, z2-vz, x2-wx, y2-wy, z2-wz, x1-wx, y1-wy, z1-wz, r, g, b, a);
        q(m, vc, x1-wx, y1-wy, z1-wz, x2-wx, y2-wy, z2-wz, x2+vx, y2+vy, z2+vz, x1+vx, y1+vy, z1+vz, r, g, b, a);
    }

    private static void cube(Matrix4f m, VertexConsumer vc, float cx, float cy, float cz, float s, float r, float g, float b) {
        cube(m, vc, cx, cy, cz, s, r, g, b, 0.5f);
    }

    private static void cube(Matrix4f m, VertexConsumer vc, float cx, float cy, float cz, float s,
                             float r, float g, float b, float alpha) {
        q(m, vc, cx+s, cy-s, cz-s, cx+s, cy+s, cz-s, cx+s, cy+s, cz+s, cx+s, cy-s, cz+s, r, g, b, alpha);
        q(m, vc, cx-s, cy-s, cz+s, cx-s, cy+s, cz+s, cx-s, cy+s, cz-s, cx-s, cy-s, cz-s, r, g, b, alpha);
        q(m, vc, cx-s, cy+s, cz-s, cx+s, cy+s, cz-s, cx+s, cy+s, cz+s, cx-s, cy+s, cz+s, r, g, b, alpha);
        q(m, vc, cx-s, cy-s, cz+s, cx+s, cy-s, cz+s, cx+s, cy-s, cz-s, cx-s, cy-s, cz-s, r, g, b, alpha);
        q(m, vc, cx+s, cy-s, cz+s, cx+s, cy+s, cz+s, cx-s, cy+s, cz+s, cx-s, cy-s, cz+s, r, g, b, alpha);
        q(m, vc, cx-s, cy-s, cz-s, cx-s, cy+s, cz-s, cx+s, cy+s, cz-s, cx+s, cy-s, cz-s, r, g, b, alpha);
    }

    private static void q(Matrix4f m, VertexConsumer vc, float x1, float y1, float z1, float x2, float y2, float z2,
                   float x3, float y3, float z3, float x4, float y4, float z4, float r, float g, float b, float a) {
        vc.addVertex(m, x1, y1, z1).setColor(r, g, b, a);
        vc.addVertex(m, x2, y2, z2).setColor(r, g, b, a);
        vc.addVertex(m, x3, y3, z3).setColor(r, g, b, a);
        vc.addVertex(m, x4, y4, z4).setColor(r, g, b, a);
    }

    // NOTE: AABB.INFINITE is used because radar must render even when the block is far away
    // (especially on moving Sable structures where the render extent is unpredictable).
    // The performance cost is negligible for radars — there are typically only 1-2 per world.
    @Override public AABB getRenderBoundingBox(RadarBlockEntity be) { return AABB.INFINITE; }
    @Override public boolean shouldRenderOffScreen(RadarBlockEntity be) { return true; }
    @Override public int getViewDistance() { return 256; }
}
