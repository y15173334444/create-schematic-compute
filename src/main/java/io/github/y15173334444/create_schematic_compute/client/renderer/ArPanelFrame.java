package io.github.y15173334444.create_schematic_compute.client.renderer;

import io.github.y15173334444.create_schematic_compute.client.ArGraphScreen;
import io.github.y15173334444.create_schematic_compute.client.editor.EditorPerfSettings;
import io.github.y15173334444.create_schematic_compute.entity.ArPanelEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 从世界绘制到 HUD 的同帧数据。面板位置、裁剪、深度和鼠标射线共用实际相机矩阵。
 * Carry the world camera to the HUD. Culling, depth and picking all use the same frame.
 */
public final class ArPanelFrame {
    private static @Nullable ArPanelFrame current;
    private Selection<ArPanelEntity> selection = new Selection<>(List.of(), List.of());

    final Vec3 eye;
    final Matrix4f projection;
    final Matrix4f view;
    private final Matrix4f inverse;
    private final Vector4f[] planes = new Vector4f[6];

    ArPanelFrame(Vec3 eye, Matrix4f projection, Matrix4f view) {
        this.eye = eye;
        this.projection = new Matrix4f(projection);
        this.view = new Matrix4f(view);
        var clip = new Matrix4f(projection).mul(view);
        for (int i = 0; i < planes.length; i++) planes[i] = clip.frustumPlane(i, new Vector4f());
        inverse = clip.invert();
    }

    /** 全部入镜面板共用一套绘制和拾取顺序。 / Draw and pick from all visible panels, including blank ones. */
    public static List<ArPanelEntity> panels() {
        return current == null ? List.of() : current.selection.panels();
    }

    /** 只有这些面板分配图纹理。 / Only these panels receive graph textures. */
    public static List<ArPanelEntity> contentPanels() {
        return current == null ? List.of() : current.selection.contents();
    }

    public static boolean visible(ArPanelEntity panel) {
        for (var p : panels()) if (p == panel) return true;
        return false;
    }

    /** 有面板入镜时只复制一次场景深度。手持物与 GUI 随后都会清主深度。
     * Capture scene depth once when needed, before the hand and GUI clear the main depth. */
    public static void capture(Minecraft mc, RenderLevelStageEvent event, Iterable<ArPanelEntity> tracked) {
        current = null;
        var frame = new ArPanelFrame(event.getCamera().getPosition(),
            event.getProjectionMatrix(), event.getModelViewMatrix());
        float hw = ArPanelEntity.PANEL_WIDTH * 0.5f;
        float hh = hw * ArPanelContentSurface.aspect();
        var candidates = new ArrayList<Choice<ArPanelEntity>>();
        for (var panel : tracked) {
            if (panel.level() != mc.level || !panel.isAlive()) continue;
            boolean editing = mc.screen instanceof ArGraphScreen screen && screen.targets(panel);
            double x = panel.arDisplayX() - frame.eye.x;
            double y = panel.arDisplayY() - frame.eye.y;
            double z = panel.arDisplayZ() - frame.eye.z;
            if (!editing && !frame.intersects(x, y, z, panel.arDisplayBasis(), hw, hh)) continue;
            double distanceSq = x * x + y * y + z * z;
            if (Double.isFinite(distanceSq)) candidates.add(new Choice<>(panel, panel.getId(), editing, distanceSq));
        }
        if (candidates.isEmpty()) {
            ArPanelDepth.release();
            return;
        }
        var main = mc.getMainRenderTarget();
        // 极佳画质合成透明层时会清空主目标深度。 / Fabulous composites transparency over a cleared main target.
        var translucent = event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL
            ? event.getLevelRenderer().getTranslucentTarget() : null;
        if (!ArPanelDepth.capture(main, translucent == null ? main : translucent)) return;
        frame.selection = select(candidates, EditorPerfSettings.arPanelContentLimit());
        current = frame;
    }

    public static void reset() {
        current = null;
        ArPanelDepth.release();
    }

    static void draw(Minecraft mc, java.util.function.Consumer<ArPanelFrame> drawPanels) {
        var frame = current;
        if (frame != null && !ArPanelDepth.draw(mc.getMainRenderTarget(), () -> drawPanels.accept(frame))) {
            current = null;
        }
    }

    // 用每个裁剪面的最远角测试整个矩形，保留仅头栏或一角入镜的板。
    // Test the rectangle's furthest point per clip plane, including a lone visible header or corner.
    boolean intersects(double x, double y, double z, ArPanelBasis.Basis basis, float hw, float hh) {
        var r = basis.right();
        var u = basis.up();
        float border = 2 * ArPanelViewMath.BORDER;
        for (var p : planes) {
            float right = p.x * r.x + p.y * r.y + p.z * r.z;
            float up = p.x * u.x + p.y * u.y + p.z * u.z;
            double span = Math.abs(right) * (hw + border) + Math.abs(up) * (hh + border)
                + Math.max(0, up) * ArPanelViewMath.HEADER_HEIGHT;
            if (p.x * x + p.y * y + p.z * z + p.w + span < 0) return false;
        }
        return true;
    }

    record Choice<T>(T panel, int id, boolean editing, double distanceSq) {}
    record Selection<T>(List<T> panels, List<T> contents) {}

    // 编辑器优先占用内容名额，空屏仍参与拾取。几何始终按真实距离排序，避免切换编辑时前后颠倒。
    // Pin the editor for content only. Blank panels remain pickable and depth order stays stable across focus changes.
    static <T> Selection<T> select(List<Choice<T>> candidates, int limit) {
        candidates.sort(Comparator.comparingDouble(Choice<T>::distanceSq).thenComparingInt(Choice::id));
        var panels = new ArrayList<T>(candidates.size());
        var contents = new ArrayList<T>(Math.min(limit, candidates.size()));
        for (var choice : candidates) {
            panels.add(choice.panel());
            if (choice.editing()) {
                if (contents.size() == limit) contents.removeLast();
                contents.addFirst(choice.panel());
            } else if (contents.size() < limit) {
                contents.add(choice.panel());
            }
        }
        return new Selection<>(List.copyOf(panels), List.copyOf(contents));
    }

    /** 世界坐标射线，包含视角摇晃引入的相机偏移。 / World ray including the view bob offset. */
    public record Ray(Vec3 origin, Vector3f direction) {}

    public static @Nullable Ray pointer(double mx, double my) {
        return current == null ? null : current.unproject(mx, my,
            ArPanelContentSurface.layoutW(), ArPanelContentSurface.layoutH());
    }

    @Nullable Ray unproject(double mx, double my, int width, int height) {
        if (width <= 0 || height <= 0) return null;
        // 齐次裁剪空间的 (0,0,1,0) 反变换后是透视中心。先算相机相对位移，再用双精度加回世界坐标。
        // The inverse of homogeneous (0,0,1,0) gives the perspective centre. Add the world eye in double precision.
        Vector4f centre = inverse.transform(new Vector4f(0, 0, 1, 0));
        if (centre.w == 0 || !centre.isFinite()) return null;
        centre.div(centre.w);
        Vector3f dir = inverse.transformProject(new Vector3f(
            (float) (2 * mx / width - 1), (float) (1 - 2 * my / height), 0))
            .sub(centre.x, centre.y, centre.z).normalize();
        if (!dir.isFinite()) return null;
        return new Ray(eye.add(centre.x, centre.y, centre.z), dir);
    }
}
