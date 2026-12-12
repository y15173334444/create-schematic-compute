package io.github.y15173334444.create_schematic_compute.client.renderer;

import io.github.y15173334444.create_schematic_compute.client.MonitorScreenGeometry;
import net.minecraft.core.Direction;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 全息显示器屏幕设置 3D 预览的回归测试：取景按台阶跳档（拖滑块不整幅缩放）、非法输入不污染
 * 取景，以及屏幕位姿与世界渲染器同几何。
 * <p>Regression tests for the monitor's screen-settings 3D preview: the framing steps in fixed
 * buckets (dragging a slider never rescales continuously), malformed input cannot poison the
 * framing, and the screen pose matches the world renderer's geometry.</p>
 */
class MonitorScreenPreviewTest {

    private static MonitorScreenGeometry geo(float width, float length, float x, float y, float z,
                                             float roll, float pitch, float yaw) {
        return MonitorScreenGeometry.DEFAULT.withField(0, width).withField(1, length)
            .withField(2, x).withField(3, y).withField(4, z)
            .withField(5, roll).withField(6, pitch).withField(7, yaw);
    }

    @Test
    @DisplayName("取景半径按 2 格台阶上取整，台阶内改尺寸不改变比例 / framing steps in 2-block buckets and holds inside one")
    void extentStepsInBuckets() {
        float base = MonitorScreenPreview.extent(MonitorScreenGeometry.DEFAULT);
        assertEquals(4f, base, 1e-6f, "出厂几何的取景是 4 格");

        // 台阶之内：宽度从 1.5 加到 1.7，取景不动。
        // Inside the bucket: widening 1.5 -> 1.7 keeps the framing.
        assertEquals(base, MonitorScreenPreview.extent(
            MonitorScreenGeometry.DEFAULT.withField(0, 1.7f)), 0f, "台阶内不改取景");

        // 越过台阶才跳档，且落点始终是台阶的整数倍。
        // Crossing a bucket jumps, and every landing is a whole multiple of the step.
        float far = MonitorScreenPreview.extent(MonitorScreenGeometry.DEFAULT.withField(2, 8f));
        assertTrue(far > base, "偏移 8 格应当跳出最小台阶");
        assertEquals(0f, far % MonitorScreenPreview.EXTENT_STEP, 1e-6f, "取景落在台阶上");
    }

    @Test
    @DisplayName("贴着方块的屏幕取景有 2 格下限 / a screen on the block still frames at the 2-block floor")
    void extentHasAFloor() {
        assertEquals(MonitorScreenPreview.EXTENT_MIN,
            MonitorScreenPreview.extent(geo(0.2f, 0.2f, 0f, 0.5f, 0f, 0f, 0f, 0f)), 0f);
    }

    @Test
    @DisplayName("取景罩得住最远的屏幕角 / the framing covers the farthest screen corner")
    void extentCoversTheFarthestCorner() {
        MonitorScreenGeometry g = geo(6f, 4f, 5f, 6f, -3f, 30f, 20f, 10f);
        float dx = g.x(), dy = g.y() - 0.5f, dz = g.z();
        float offset = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        float corner = (float) Math.sqrt(3f * 3f + 2f * 2f);
        assertTrue(MonitorScreenPreview.extent(g) >= offset + corner, "取景半径不小于中心到最远角的距离");
    }

    @Test
    @DisplayName("非有限字段回落到出厂值，不污染取景 / non-finite fields fall back and never poison the framing")
    void nonFiniteFieldsFallBack() {
        float expected = MonitorScreenPreview.extent(MonitorScreenGeometry.DEFAULT);
        assertEquals(expected, MonitorScreenPreview.extent(
            MonitorScreenGeometry.DEFAULT.withField(2, Float.NaN).withField(0, Float.POSITIVE_INFINITY)), 0f);
        assertEquals(expected, MonitorScreenPreview.extent(null), 0f);
    }

    @Test
    @DisplayName("每方块像素不低于 1 / pixels-per-block never drops below one")
    void pixelsPerBlockHasAFloor() {
        assertEquals(1f, MonitorScreenPreview.pixelsPerBlock(20, 20, 40f), 0f);
        assertTrue(MonitorScreenPreview.pixelsPerBlock(180, 108, 4f) > 1f);
    }

    @Test
    @DisplayName("屏幕位姿与世界渲染器同几何 / the screen pose matches the world renderer")
    void screenFrameMatchesTheWorldRenderer() {
        List<MonitorScreenGeometry> samples = List.of(
            MonitorScreenGeometry.DEFAULT,
            geo(3f, 2f, 2f, 4f, -1.5f, 0f, 0f, 0f),
            geo(1.5f, 1.2f, -4f, 1f, 3f, 30f, -45f, 120f),
            geo(10f, 0.5f, 0.25f, 10f, -10f, 170f, 89f, -175f));
        for (Direction facing : List.of(Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST)) {
            for (MonitorScreenGeometry g : samples) {
                // 世界：方块坐标（原点在方块最小角）。左乘一次平移把坐标系原点挪到方块中心
                // （右乘会变成挪动物体本身），之后应与预览的「方块相对坐标架 × 屏幕位姿」逐元素相等。
                // World: block coordinates (origin at the block's min corner). Pre-multiplying a
                // translation moves the coordinate origin to the block centre (post-multiplying
                // would move the object instead); the result must equal the preview's
                // block-relative frame times the screen pose, element for element.
                Matrix4f world = new Matrix4f().translation(-0.5f, -0.5f, -0.5f).mul(worldFrame(facing, g));
                Matrix4f preview = new Matrix4f()
                    .rotationY((float) Math.toRadians(-facing.toYRot()))
                    .mul(MonitorScreenPreview.screenFrame(g));
                for (int column = 0; column < 4; column++) {
                    for (int row = 0; row < 4; row++) {
                        assertEquals(world.get(column, row), preview.get(column, row), 1e-5f,
                            "facing " + facing + " column " + column + " row " + row);
                    }
                }
            }
        }
    }

    @Test
    @DisplayName("没有方块状态时朝向角为 0 / a missing block state reads as facing 0")
    void missingStateHasNoFacing() {
        assertEquals(0f, MonitorScreenPreview.facingYDegrees(null), 0f);
    }

    /**
     * 世界渲染器（{@code MonitorBlockEntityRenderer.render}）屏幕位姿的手工转写：偏移按
     * 朝向角旋转后平移到方块中心上方，再依次偏航（减朝向角）、俯仰、滚转。世界渲染器若改了
     * 规则，这里要跟着改。
     * <p>A by-hand transcription of the world renderer's ({@code MonitorBlockEntityRenderer.render})
     * screen pose: the offset is rotated by the facing angle and applied above the block centre,
     * then yaw (minus the facing angle), pitch and roll follow in order. If the world renderer's
     * rules change, this follows.</p>
     */
    private static Matrix4f worldFrame(Direction facing, MonitorScreenGeometry g) {
        float degrees = facing.toYRot();
        float rad = (float) Math.toRadians(degrees);
        float c = (float) Math.cos(rad), s = (float) Math.sin(rad);
        float tx = g.x() * c - g.z() * s;
        float tz = g.x() * s + g.z() * c;
        return new Matrix4f().translation(0.5f + tx, g.y(), 0.5f + tz)
            .rotate(new Quaternionf().rotationY((float) Math.toRadians(g.yaw() - degrees)))
            .rotate(new Quaternionf().rotationX((float) Math.toRadians(g.pitch())))
            .rotate(new Quaternionf().rotationZ((float) Math.toRadians(g.roll())));
    }
}
