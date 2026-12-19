package io.github.y15173334444.create_schematic_compute.client.editor;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 全息显示器设置滑块刻度映射的回归测试：拍板的值域与步进、值与刻度的往返与钳制、角度归一、
 * 显示格式与分组。
 * <p>Regression tests for the monitor's settings-slider tick mapping: the ruled ranges and
 * steps, value/tick round trips and clamping, angle normalisation, display formatting and
 * grouping.</p>
 */
class MonitorSettingsMathTest {

    @Test
    @DisplayName("九行规格与几何字段一一对应 / the nine row specs line up with the geometry fields")
    void rowsMatchGeometryFields() {
        assertEquals(io.github.y15173334444.create_schematic_compute.client.MonitorScreenGeometry.FIELD_COUNT,
            MonitorSettingsMath.ROWS.length);
        String[] keys = {"scr_w", "scr_l", "scr_x", "scr_y", "scr_z", "scr_roll", "scr_pitch", "scr_yaw", "vis_scale"};
        for (int i = 0; i < keys.length; i++) assertEquals(keys[i], MonitorSettingsMath.ROWS[i].key(), "row " + i);
    }

    @Test
    @DisplayName("值域与步进按拍板钉死 / ranges and steps are pinned to the ruling")
    void rangesMatchTheRuling() {
        assertRow(MonitorSettingsMath.WIDTH, 0.1f, 10f, 0.1f);
        assertRow(MonitorSettingsMath.LENGTH, 0.1f, 10f, 0.1f);
        assertRow(MonitorSettingsMath.X, -10f, 10f, 0.1f);
        assertRow(MonitorSettingsMath.Y, -10f, 10f, 0.1f);
        assertRow(MonitorSettingsMath.Z, -10f, 10f, 0.1f);
        assertRow(MonitorSettingsMath.ROLL, -180f, 180f, 1f);
        assertRow(MonitorSettingsMath.PITCH, -180f, 180f, 1f);
        assertRow(MonitorSettingsMath.YAW, -180f, 180f, 1f);
        assertRow(MonitorSettingsMath.VIRTUAL, 0.25f, 4f, 0.05f);
    }

    @Test
    @DisplayName("刻度值往返不漂移，去掉累加误差 / tick values round-trip without drift or accumulation error")
    void tickValuesRoundTrip() {
        for (var row : MonitorSettingsMath.ROWS) {
            for (int tick = 0; tick <= row.ticks(); tick++) {
                float value = row.valueOf(tick);
                assertEquals(tick, row.tickOf(value), row.key() + " tick " + tick);
                assertTrue(row.accepts(value), row.key() + " tick " + tick + " must be in range");
            }
            // 刻度值的显示不应带出 0.30000001 一类的浮点尾巴。
            // A tick value's display must not expose float tails like 0.30000001.
            assertEquals("0.3", MonitorSettingsMath.format(MonitorSettingsMath.X.valueOf(103)), "position X tick 103");
            assertEquals("0.4", MonitorSettingsMath.format(MonitorSettingsMath.VIRTUAL.valueOf(3)), "virtual scale tick 3");
        }
        assertEquals(99, MonitorSettingsMath.WIDTH.ticks(), "0.1..10 step 0.1 is 99 ticks");
        assertEquals(200, MonitorSettingsMath.X.ticks(), "-10..10 step 0.1 is 200 ticks");
        assertEquals(360, MonitorSettingsMath.ROLL.ticks(), "-180..180 step 1 is 360 ticks");
        assertEquals(75, MonitorSettingsMath.VIRTUAL.ticks(), "0.25..4 step 0.05 is 75 ticks");
    }

    @Test
    @DisplayName("越界值钳到两端，非有限值落到下界 / out-of-range values clamp to the ends and non-finite ones land on the lower end")
    void tickOfClamps() {
        var row = MonitorSettingsMath.WIDTH;
        assertEquals(0, row.tickOf(-5f), "低于下界落到第 0 刻度");
        assertEquals(row.ticks(), row.tickOf(99f), "高于上界落到末刻度");
        assertEquals(0, row.tickOf(Float.NaN), "NaN 落到下界");
        assertEquals(0, row.tickOf(Float.POSITIVE_INFINITY), "无穷落到下界");
        assertFalse(row.accepts(Float.NaN), "NaN 不在范围内");
        assertFalse(row.accepts(10.1f), "10.1 越界");
        assertTrue(row.accepts(10f), "10 在上界上");
    }

    @Test
    @DisplayName("输入框可填非整步值，滑块吸附到最近刻度 / the field takes off-step values and the slider snaps to the nearest tick")
    void offStepValuesSnapToTheNearestTick() {
        var row = MonitorSettingsMath.WIDTH;
        assertTrue(row.accepts(1.26f), "1.26 在范围内");
        // 不取恰在两刻度正中间的值：浮点误差会让它随机落到任一侧。
        // Not a value exactly halfway between ticks: float noise would land it on either side.
        assertEquals(12, row.tickOf(1.26f), "1.26 吸附到 1.3 的刻度");
        assertEquals(1.3f, row.valueOf(row.tickOf(1.26f)), 1e-6f);
        assertEquals(11, row.tickOf(1.24f), "1.24 吸附到 1.2 的刻度");
    }

    @Test
    @DisplayName("角度载入时折回 −180..180，其余原样 / angles fold into -180..180 on load, everything else passes through")
    void anglesNormaliseOnLoad() {
        var roll = MonitorSettingsMath.ROLL;
        assertEquals(-90f, roll.normalize(270f), 1e-6f, "270 与 -90 等价");
        assertEquals(170f, roll.normalize(-190f), 1e-6f, "-190 与 170 等价");
        assertEquals(-180f, roll.normalize(180f), 1e-6f, "180 折到 -180");
        assertEquals(-180f, roll.normalize(-180f), 1e-6f, "-180 保持");
        assertEquals(45.5f, roll.normalize(45.5f), 1e-6f, "范围内的角度原样");
        assertEquals(roll.min(), roll.normalize(Float.NaN), 0f, "非有限值落到下界");

        var width = MonitorSettingsMath.WIDTH;
        assertEquals(2.75f, width.normalize(2.75f), 0f, "非角度行不改动数值");
        assertEquals(width.min(), width.normalize(Float.NaN), 0f);
    }

    @Test
    @DisplayName("显示串最多三位小数、去尾零、不出现 -0 / display strings cap at three decimals, drop trailing zeros and never show -0")
    void formatStripsNoise() {
        assertEquals("1.5", MonitorSettingsMath.format(1.5f));
        assertEquals("2", MonitorSettingsMath.format(2.0f));
        assertEquals("0", MonitorSettingsMath.format(0.0f));
        assertEquals("0", MonitorSettingsMath.format(-0.0f));
        assertEquals("1.25", MonitorSettingsMath.format(1.25f));
        assertEquals("-0.3", MonitorSettingsMath.format(-0.3f));
        assertEquals("180", MonitorSettingsMath.format(180f));
        assertEquals("", MonitorSettingsMath.format(Float.NaN), "非有限值显示为空");
    }

    @Test
    @DisplayName("解析：去首尾空白，空白或非数字返回 null / parsing trims and rejects blanks and non-numbers")
    void parseTrimsAndRejects() {
        assertEquals(1.5f, MonitorSettingsMath.parse(" 1.5 "), 0f);
        assertEquals(-0.25f, MonitorSettingsMath.parse("-0.25"), 0f);
        assertNull(MonitorSettingsMath.parse(""));
        assertNull(MonitorSettingsMath.parse("   "));
        assertNull(MonitorSettingsMath.parse("abc"));
        assertNull(MonitorSettingsMath.parse(null));
    }

    @Test
    @DisplayName("三段小标题分别起于尺寸、位置、姿态的首行 / the three headers start the size, position and attitude rows")
    void groupsStartAtTheirFirstRows() {
        assertEquals(0, MonitorSettingsMath.groupAt(0), "尺寸");
        assertEquals(1, MonitorSettingsMath.groupAt(2), "位置");
        assertEquals(2, MonitorSettingsMath.groupAt(5), "姿态");
        assertEquals(-1, MonitorSettingsMath.groupAt(1), "长度行没有小标题");
        assertEquals(-1, MonitorSettingsMath.groupAt(8), "虚像缩放单独一行，没有小标题");

        // 小标题行必须严格递增且落在行表内，页的排版靠它。
        // Header rows must strictly increase and stay inside the row table; the page lays out by them.
        int previous = -1;
        for (var group : MonitorSettingsMath.GROUPS) {
            assertTrue(group.firstRow() > previous, "小标题行 " + group.key() + " 应严格递增");
            assertTrue(group.firstRow() < MonitorSettingsMath.ROWS.length);
            previous = group.firstRow();
        }
        assertEquals("group_size", MonitorSettingsMath.GROUPS[0].key());
        assertEquals("group_pos", MonitorSettingsMath.GROUPS[1].key());
        assertEquals("group_rot", MonitorSettingsMath.GROUPS[2].key());
    }

    @Test
    @DisplayName("元素缩放/旋转行的值域按拍板钉死 / the element scale and rotation rows are pinned to the ruling")
    void elementRowsMatchTheRuling() {
        assertRow(MonitorSettingsMath.SCALE, 0.1f, 10f, 0.1f);
        assertRow(MonitorSettingsMath.ROTATION, 0f, 360f, 1f);
    }

    @Test
    @DisplayName("角度折回 0..360：360 归 0、负角取补角、多圈只留余圈 / angles fold into 0..360")
    void inTurnsFoldsIntoOneTurn() {
        assertEquals(0f, MonitorSettingsMath.inTurns(360f), 1e-6f, "一圈归零");
        assertEquals(0f, MonitorSettingsMath.inTurns(0f), 0f);
        assertEquals(270f, MonitorSettingsMath.inTurns(-90f), 1e-6f, "负角取补角");
        assertEquals(45f, MonitorSettingsMath.inTurns(405f), 1e-6f, "多圈只留余圈");
        assertEquals(170f, MonitorSettingsMath.inTurns(-190f), 1e-6f);
        assertEquals(0f, MonitorSettingsMath.inTurns(Float.NaN), 0f, "非有限值归零");
        assertTrue(MonitorSettingsMath.ROTATION.accepts(MonitorSettingsMath.inTurns(725f)), "折回后落在旋转行的值域内");
    }

    private static void assertRow(MonitorSettingsMath.Row row, float min, float max, float step) {
        assertEquals(min, row.min(), 0f, row.key());
        assertEquals(max, row.max(), 0f, row.key());
        assertEquals(step, row.step(), 0f, row.key());
    }
}
