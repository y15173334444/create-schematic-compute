package io.github.y15173334444.create_schematic_compute.client.editor;

import java.util.Locale;

/**
 * 全息显示器设置滑块的刻度映射：每行一个规格（范围与步进），值与整数刻度互转、范围判定、
 * 角度归一与显示格式。纯函数，无头可测。
 * <p>Tick mapping for the monitor's settings sliders: one spec per row (range and step),
 * converting between values and integer ticks, range checks, angle normalisation and display
 * formatting. Pure functions, headless-testable.</p>
 */
final class MonitorSettingsMath {

    private MonitorSettingsMath() {}

    /** 范围判定与刻度取整的容差（抵消浮点误差）/ tolerance for range checks and tick rounding (float noise). */
    private static final float EPS = 1e-4f;

    /**
     * 一行滑块的规格：语言键后缀、范围与步进。
     * <p>One slider row's spec: lang key suffix, range and step.</p>
     * @param key 语言键后缀 / lang key suffix
     * @param min 下界（含）/ inclusive lower bound
     * @param max 上界（含）/ inclusive upper bound
     * @param step 步进 / step
     * @param angle 是否角度行（载入时归一到 −180..180）/ whether this is an angle row
     *             (normalised into −180..180 on load)
     */
    record Row(String key, float min, float max, float step, boolean angle) {

        /** 刻度数（含两端）/ number of ticks including both ends. */
        int ticks() { return Math.round((max - min) / step); }

        /** 值 → 最近刻度（越界钳到两端；非有限值落到下界）。
         *  Value → nearest tick (clamped to the ends; non-finite lands on the lower end). */
        int tickOf(float value) {
            return Float.isFinite(value) ? Math.clamp(Math.round((value - min) / step), 0, ticks()) : 0;
        }

        /** 刻度 → 值（按步进的小数位取整，去掉累加误差）。
         *  Tick → value (rounded at the step's precision to shed accumulation error). */
        float valueOf(int tick) {
            float raw = min + Math.clamp(tick, 0, ticks()) * step;
            return Math.round(raw * 10000f) / 10000f;
        }

        /** 值是否在范围内且有限 / whether the value is finite and inside the range. */
        boolean accepts(float value) {
            return Float.isFinite(value) && value >= min - EPS && value <= max + EPS;
        }

        /** 载入时归一：角度折回 −180..180，其余原样；非有限值回落到下界。
         *  Normalisation on load: angles fold into −180..180, anything else passes through;
         *  non-finite values land on the lower bound. */
        float normalize(float value) {
            if (!Float.isFinite(value)) return min;
            if (!angle) return value;
            float wrapped = ((value + 180f) % 360f + 360f) % 360f - 180f;
            return Math.round(wrapped * 10000f) / 10000f;
        }
    }

    // 九行规格，下标与 MonitorScreenGeometry.field 一致。
    // The nine row specs; indices match MonitorScreenGeometry.field.
    static final Row WIDTH = new Row("scr_w", 0.1f, 10f, 0.1f, false);
    static final Row LENGTH = new Row("scr_l", 0.1f, 10f, 0.1f, false);
    static final Row X = new Row("scr_x", -10f, 10f, 0.1f, false);
    static final Row Y = new Row("scr_y", -10f, 10f, 0.1f, false);
    static final Row Z = new Row("scr_z", -10f, 10f, 0.1f, false);
    static final Row ROLL = new Row("scr_roll", -180f, 180f, 1f, true);
    static final Row PITCH = new Row("scr_pitch", -180f, 180f, 1f, true);
    static final Row YAW = new Row("scr_yaw", -180f, 180f, 1f, true);
    static final Row VIRTUAL = new Row("vis_scale", 0.25f, 4f, 0.05f, false);
    static final Row[] ROWS = {WIDTH, LENGTH, X, Y, Z, ROLL, PITCH, YAW, VIRTUAL};

    /** 选中元素的缩放行（显示布局工具段）/ the selected element's scale row (display-layout tools section). */
    static final Row SCALE = new Row("scale", 0.1f, 10f, 0.1f, false);
    /** 选中元素的旋转行（显示布局工具段）/ the selected element's rotation row (display-layout tools section). */
    static final Row ROTATION = new Row("rotation", 0f, 360f, 1f, false);

    /** 把角度折回 0..360（360 归 0）：元素旋转滑块的值域是一整圈，旧值或别人发来的值可能在圈外。
     *  非有限值回落到 0。
     *  <p>Folds an angle into 0..360 (360 becomes 0): the element-rotation slider spans one
     *  full turn, while a stored or remote value may sit outside it. Non-finite values land
     *  on 0.</p>
     * @param degrees 角度 / angle in degrees
     * @return 0..360 内的等价角 / the equivalent angle in 0..360 */
    static float inTurns(float degrees) {
        if (!Float.isFinite(degrees)) return 0f;
        float wrapped = ((degrees % 360f) + 360f) % 360f;
        return Math.round(wrapped * 10000f) / 10000f;
    }

    /** 一段小标题：语言键后缀与段内首行的下标。
     *  A group header: lang key suffix and the index of its first row. */
    record Group(String key, int firstRow) {}

    static final Group[] GROUPS = {
        new Group("group_size", 0),
        new Group("group_pos", 2),
        new Group("group_rot", 5),
    };

    /** 某行上方是否有小标题；没有返回 -1。
     *  @param row 行下标 / row index
     *  @return {@link #GROUPS} 的下标或 -1 / index into {@link #GROUPS}, or -1 */
    static int groupAt(int row) {
        for (int i = 0; i < GROUPS.length; i++) if (GROUPS[i].firstRow() == row) return i;
        return -1;
    }

    /** 值的显示串：最多三位小数，去掉尾零，不出现「-0」。
     *  Display string: at most three decimals, trailing zeros stripped, never "-0". */
    static String format(float value) {
        if (!Float.isFinite(value)) return "";
        String s = String.format(Locale.ROOT, "%.3f", value);
        if (s.contains(".")) while (s.endsWith("0")) s = s.substring(0, s.length() - 1);
        if (s.endsWith(".")) s = s.substring(0, s.length() - 1);
        return s.equals("-0") ? "0" : s;
    }

    /** 文本 → 值；空白或不是数字返回 null。
     *  @param text 输入框文本 / field text
     *  @return 值，或 null / the value, or null */
    static Float parse(String text) {
        if (text == null || text.isBlank()) return null;
        try { return Float.parseFloat(text.trim()); }
        catch (NumberFormatException e) { return null; }
    }
}
