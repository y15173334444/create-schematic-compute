package io.github.y15173334444.create_schematic_compute.client;

import io.github.y15173334444.create_schematic_compute.graph.EvalSnapshot;
import io.github.y15173334444.create_schematic_compute.graph.MonitorBeView;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 全息显示器屏幕几何值类型的回归测试：下标读写往返、改一个字段不动其它字段、从方块实体
 * 窄视图读值。
 * <p>Regression tests for the monitor screen geometry value type: indexed reads and writes
 * round-trip, replacing one field leaves the others alone, and values read off the block
 * entity's narrow view.</p>
 */
class MonitorScreenGeometryTest {

    @Test
    @DisplayName("按下标改一个字段，其余不动 / replacing one indexed field leaves the others alone")
    void withFieldReplacesOneField() {
        MonitorScreenGeometry base = MonitorScreenGeometry.DEFAULT;
        MonitorScreenGeometry changed = base.withField(2, 3.5f);
        assertEquals(3.5f, changed.x(), 0f, "第 2 个字段是左右偏移");
        for (int i = 0; i < MonitorScreenGeometry.FIELD_COUNT; i++) {
            if (i != 2) assertEquals(base.field(i), changed.field(i), 0f, "field " + i);
        }
        assertEquals(0f, base.x(), 0f, "原值不被改动");
    }

    @Test
    @DisplayName("九个下标依次是宽长、XYZ、三轴姿态、虚像缩放 / the nine indices are size, XYZ, attitude, virtual scale")
    void fieldOrderIsStable() {
        MonitorScreenGeometry g = new MonitorScreenGeometry(1f, 2f, 3f, 4f, 5f, 6f, 7f, 8f, 9f);
        for (int i = 0; i < 9; i++) assertEquals(i + 1f, g.field(i), 0f, "field " + i);
        assertThrows(IndexOutOfBoundsException.class, () -> g.field(9));
        assertThrows(IndexOutOfBoundsException.class, () -> g.field(-1));
    }

    @Test
    @DisplayName("出厂值与方块实体的字段初值一致 / the factory values match the block entity's field defaults")
    void defaultsMatchTheBlockEntity() {
        MonitorScreenGeometry d = MonitorScreenGeometry.DEFAULT;
        assertEquals(1.5f, d.width(), 0f);
        assertEquals(1.2f, d.length(), 0f);
        assertEquals(0f, d.x(), 0f);
        assertEquals(2f, d.y(), 0f);
        assertEquals(0f, d.z(), 0f);
        assertEquals(0f, d.roll(), 0f);
        assertEquals(0f, d.pitch(), 0f);
        assertEquals(0f, d.yaw(), 0f);
        assertEquals(1f, d.virtualImageScale(), 0f);
    }

    @Test
    @DisplayName("从窄视图读出整组几何 / reads the whole geometry off the narrow view")
    void readsTheNarrowView() {
        MonitorBeView view = new MonitorBeView() {
            @Override public BlockPos getBlockPos() { return BlockPos.ZERO; }
            @Override public NodeGraph getNodeGraph() { return null; }
            @Override public EvalSnapshot getCachedEvalSnapshot() { return null; }
            @Override public boolean isHudMode() { return false; }
            @Override public boolean isRunning() { return false; }
            @Override public float getScreenWidth() { return 4f; }
            @Override public float getScreenLength() { return 3f; }
            @Override public float getScreenX() { return -1.5f; }
            @Override public float getScreenY() { return 2.25f; }
            @Override public float getScreenZ() { return 6f; }
            @Override public float getScreenRoll() { return 10f; }
            @Override public float getScreenPitch() { return 20f; }
            @Override public float getScreenYaw() { return 30f; }
            @Override public float getVirtualImageScale() { return 2.5f; }
        };
        MonitorScreenGeometry g = MonitorScreenGeometry.of(view);
        assertEquals(new MonitorScreenGeometry(4f, 3f, -1.5f, 2.25f, 6f, 10f, 20f, 30f, 2.5f), g);
    }
}
