package io.github.y15173334444.create_schematic_compute.client;

import io.github.y15173334444.create_schematic_compute.client.renderer.ArPanelBasis;
import io.github.y15173334444.create_schematic_compute.client.renderer.ArPanelFrame.Ray;
import io.github.y15173334444.create_schematic_compute.client.renderer.ArPanelViewMath;
import io.github.y15173334444.create_schematic_compute.network.ArPanelMoveRules.MoveRules;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3f;

import java.util.function.DoublePredicate;
import java.util.function.Function;

/**
 * 右键、画布和头栏共用的逐点命中。世界坐标先减再转 float，保留远处的亚方块精度。
 * Point picking shared by opening, editing and grabbing. Subtract in world doubles before
 * switching to local floats to preserve sub-block precision far from the origin.
 */
record ArPanelHit(Ray ray, float distance, Area area, double cx, double cy) {
    enum Area { CONTENT, GRAB, DISMISS }

    boolean onContent() { return area == Area.CONTENT; }
    boolean onHeader() { return !onContent(); }

    record Pick<T>(T panel, float distance) {}

    /** 斜板的中心、实体盒与画面交点可能前后颠倒。交点等距时保留本帧顺序。
     *  A tilted screen can reverse the order of centres, boxes and surface hits. Keep frame order on ties. */
    static <T> @Nullable Pick<T> nearest(Iterable<T> panels, Function<T, @Nullable ArPanelHit> hitTest) {
        Pick<T> best = null;
        for (T panel : panels) {
            var hit = hitTest.apply(panel);
            if (hit != null && (best == null || hit.distance() < best.distance()))
                best = new Pick<>(panel, hit.distance());
        }
        return best;
    }

    private static float @Nullable [] localHit(Ray ray, Vec3 center, ArPanelBasis.Basis basis) {
        var origin = ray.origin().subtract(center);
        var local = new Vector3f((float) origin.x, (float) origin.y, (float) origin.z);
        return ArPanelBasis.rayPlaneLocal(local, ray.direction(), basis);
    }

    /** 前方面板连同不可点的边框也能遮住按钮。 / A nearer panel's noninteractive border also blocks the button. */
    boolean coveredBy(Vec3 center, ArPanelBasis.Basis basis, float hw, float hh) {
        var hit = localHit(ray, center, basis);
        if (hit == null || !(hit[2] < distance)) return false;
        float border = 2 * ArPanelViewMath.BORDER;
        return ArPanelViewMath.onContent(hit[0], hit[1], hw + border, hh + border)
            || ArPanelViewMath.onHeader(hit[0], hit[1], hw, hh);
    }

    static @Nullable ArPanelHit intersect(Ray ray, Vec3 center, ArPanelBasis.Basis basis,
                                         float hw, float hh, double width, double height,
                                         DoublePredicate visibleAt) {
        var hit = localHit(ray, center, basis);
        if (hit == null || !Float.isFinite(hit[2])) return null;
        boolean content = ArPanelViewMath.onContent(hit[0], hit[1], hw, hh);
        if (!content && !ArPanelViewMath.onHeader(hit[0], hit[1], hw, hh)) return null;
        // 先剔除平面外的点，再对有限的眼到命中点线段检测遮挡。
        // Reject points outside the two rectangles before casting a bounded visibility ray.
        if (!visibleAt.test(hit[2])) return null;
        if (!content) {
            var area = hit[0] >= ArPanelViewMath.dismissLeft(hw) ? Area.DISMISS : Area.GRAB;
            return new ArPanelHit(ray, hit[2], area, ArPanelViewMath.OFF_PANEL, ArPanelViewMath.OFF_PANEL);
        }
        var uv = ArPanelViewMath.uvFromLocal(hit[0], hit[1], hw, hh);
        var canvas = ArPanelViewMath.canvasFromUv(uv[0], uv[1], width, height);
        return new ArPanelHit(ray, hit[2], Area.CONTENT, canvas[0], canvas[1]);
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

    /** 准星射线与玩家可达球的远交点。第三人称和视角摇晃时相机不在眼位。
     *  Far intersection with the player's reach sphere. The camera may be offset by third person or bobbing. */
    static double reach(Ray ray, Vec3 eyes) {
        Vec3 offset = ray.origin().subtract(eyes);
        Vector3f d = ray.direction();
        double b = offset.x * d.x + offset.y * d.y + offset.z * d.z;
        double a = (double) d.x * d.x + (double) d.y * d.y + (double) d.z * d.z;
        double disc = b * b + a * (MoveRules.MAX_REACH * MoveRules.MAX_REACH - offset.lengthSqr());
        if (!(disc >= 0 && a > 0)) return 0;
        return Math.max(0, (Math.sqrt(disc) - b) / a - 1e-6);
    }

    /** 推拉时在第一道墙前留少许余量，避免面板中心落在实体方块内。
     *  Keep the centre just in front of the first wall, outside solid blocks. */
    static double placementLimit(Minecraft mc, Ray ray) {
        if (mc.player == null || mc.level == null) return 0;
        double limit = Math.min(ArPanelDrag.MAX_DEPTH, reach(ray, mc.player.getEyePosition()));
        if (!(limit >= ArPanelDrag.MIN_DEPTH)) return 0;
        var hit = mc.level.clip(new ClipContext(ray.origin(), point(ray, limit),
            ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player));
        if (hit.getType() == HitResult.Type.MISS) return limit;
        double at = ray.origin().distanceTo(hit.getLocation());
        // Sable 可能返回局部命中点。此时只用遮挡结果，在世界射线上二分。
        // Sable can return a local hit. In that case bisect the world ray using visibility alone.
        if (!(at <= limit && point(ray, at).distanceToSqr(hit.getLocation()) < 1e-6)) {
            double near = 0;
            for (int i = 0; i < 10; i++) {
                double mid = (near + limit) * .5;
                if (clear(mc, ray, mid)) near = mid;
                else limit = mid;
            }
            at = near;
        }
        return Math.max(0, at - .025);
    }

    /** 与服务端一致，中心不能在未加载区块或有碰撞体的方块内。
     *  Match the server's loaded-chunk and centre-block collision checks. */
    static boolean canPlace(Minecraft mc, Vector3d target) {
        if (mc.player == null || mc.level == null || !MoveRules.inWorld(target.x, target.y, target.z)) return false;
        Vec3 eye = mc.player.getEyePosition();
        if (!MoveRules.withinPlayerReach(eye.x, eye.y, eye.z, target.x, target.y, target.z)) return false;
        BlockPos pos = BlockPos.containing(target.x, target.y, target.z);
        return mc.level.hasChunkAt(pos) && mc.level.getWorldBorder().isWithinBounds(pos)
            && mc.level.getBlockState(pos).getCollisionShape(mc.level, pos).isEmpty();
    }
}
