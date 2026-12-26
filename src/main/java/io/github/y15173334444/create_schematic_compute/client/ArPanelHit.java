package io.github.y15173334444.create_schematic_compute.client;

import io.github.y15173334444.create_schematic_compute.client.renderer.ArPanelBasis;
import io.github.y15173334444.create_schematic_compute.client.renderer.ArPanelFrame.Ray;
import io.github.y15173334444.create_schematic_compute.client.renderer.ArPanelViewMath;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.function.DoublePredicate;

/**
 * 右键、画布和头栏共用的逐点命中。世界坐标先减再转 float，保留远处的亚方块精度。
 * Point picking shared by opening, editing and grabbing. Subtract in world doubles before
 * switching to local floats to preserve sub-block precision far from the origin.
 */
record ArPanelHit(Ray ray, float distance, boolean onHeader, double cx, double cy) {
    boolean onContent() { return !onHeader; }

    static @Nullable ArPanelHit intersect(Ray ray, Vec3 center, ArPanelBasis.Basis basis,
                                         float hw, float hh, double width, double height,
                                         DoublePredicate visibleAt) {
        var origin = ray.origin().subtract(center);
        var local = new Vector3f((float) origin.x, (float) origin.y, (float) origin.z);
        var hit = ArPanelBasis.rayPlaneLocal(local, ray.direction(), basis);
        if (hit == null || !Float.isFinite(hit[2])) return null;
        boolean content = ArPanelViewMath.onContent(hit[0], hit[1], hw, hh);
        if (!content && !ArPanelViewMath.onHeader(hit[0], hit[1], hw, hh)) return null;
        // 先剔除平面外的点，再对有限的眼到命中点线段检测遮挡。
        // Reject points outside the two rectangles before casting a bounded visibility ray.
        if (!visibleAt.test(hit[2])) return null;
        if (!content) return new ArPanelHit(ray, hit[2], true,
            ArPanelViewMath.OFF_PANEL, ArPanelViewMath.OFF_PANEL);
        var uv = ArPanelViewMath.uvFromLocal(hit[0], hit[1], hw, hh);
        var canvas = ArPanelViewMath.canvasFromUv(uv[0], uv[1], width, height);
        return new ArPanelHit(ray, hit[2], false, canvas[0], canvas[1]);
    }

    static Vec3 point(Ray ray, double distance) {
        var d = ray.direction();
        return ray.origin().add(d.x * distance, d.y * distance, d.z * distance);
    }

    /**
     * 视觉形状允许透过玻璃和玻璃板。线段在面板前略微收短，避免贴墙自遮挡。
     * Sable 的命中坐标可能在绘图网格中，只判断这一段有没有命中。
     * Visual shapes pass through glass and panes. Stop just short of the panel to tolerate
     * a flush wall. A Sable hit may use plot coordinates, so only inspect its type.
     */
    static boolean clear(Minecraft mc, Ray ray, double distance) {
        if (mc.level == null || mc.player == null || !(distance > 0) || !Double.isFinite(distance)) return false;
        var end = point(ray, Math.max(0, distance - 1e-4));
        var hit = mc.level.clip(new ClipContext(ray.origin(), end,
            ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player));
        return hit.getType() == HitResult.Type.MISS;
    }
}
