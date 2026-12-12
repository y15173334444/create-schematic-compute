package io.github.y15173334444.create_schematic_compute.client;

import io.github.y15173334444.create_schematic_compute.graph.MonitorBeView;

/**
 * 全息显示器的一整组屏幕几何：尺寸、位置、三轴姿态与虚像缩放。侧栏「屏幕设置」页的草稿、
 * 数据缝的读写与 3D 预览共用这一个值类型；纯数据，无头可构造。单位与方块实体字段一致
 * （长度为方块、角度为度）。
 * <p>The holographic monitor's whole screen geometry: size, position, three-axis attitude
 * and the virtual-image scale. One value type shared by the sidebar Screen Settings page's
 * draft, the data seam and the 3D preview; plain data, constructible headless. Units match
 * the block entity's fields (lengths in blocks, angles in degrees).</p>
 *
 * @param width 屏幕宽（方块）/ screen width in blocks
 * @param length 屏幕长（竖向边，方块）/ screen length (the vertical edge, blocks)
 * @param x 左右偏移 / left-right offset
 * @param y 高度（自方块底面起）/ height above the block's base
 * @param z 前后偏移 / front-back offset
 * @param roll 滚转角 / roll in degrees
 * @param pitch 俯仰角 / pitch in degrees
 * @param yaw 偏航角 / yaw in degrees
 * @param virtualImageScale 虚像缩放（仅 HUD 模式生效）/ virtual-image scale (HUD mode only)
 */
public record MonitorScreenGeometry(float width, float length, float x, float y, float z,
                                    float roll, float pitch, float yaw, float virtualImageScale) {

    /** 字段数（按下标访问的取值范围）/ field count (the index range of {@link #field}）。 */
    public static final int FIELD_COUNT = 9;

    /** 方块实体的出厂值 / the block entity's factory values. */
    public static final MonitorScreenGeometry DEFAULT =
        new MonitorScreenGeometry(1.5f, 1.2f, 0f, 2f, 0f, 0f, 0f, 0f, 1f);

    /** 按下标取字段：0 宽、1 长、2 X、3 Y、4 Z、5 滚转、6 俯仰、7 偏航、8 虚像缩放。
     *  @param i 下标 / index
     *  @return 字段值 / value */
    public float field(int i) {
        return switch (i) {
            case 0 -> width;
            case 1 -> length;
            case 2 -> x;
            case 3 -> y;
            case 4 -> z;
            case 5 -> roll;
            case 6 -> pitch;
            case 7 -> yaw;
            case 8 -> virtualImageScale;
            default -> throw new IndexOutOfBoundsException(i);
        };
    }

    /** 返回改了一个字段的新值（本值不变）/ a copy with one field replaced (this value is untouched).
     *  @param i 下标 / index
     *  @param value 新值 / new value
     *  @return 新值 / the copy */
    public MonitorScreenGeometry withField(int i, float value) {
        float[] f = new float[FIELD_COUNT];
        for (int k = 0; k < FIELD_COUNT; k++) f[k] = field(k);
        f[i] = value;
        return new MonitorScreenGeometry(f[0], f[1], f[2], f[3], f[4], f[5], f[6], f[7], f[8]);
    }

    /** 从方块实体的窄视图读出当前几何 / reads the current geometry off the block entity's narrow view.
     *  @param view 窄视图 / the narrow view
     *  @return 当前几何 / current geometry */
    public static MonitorScreenGeometry of(MonitorBeView view) {
        return new MonitorScreenGeometry(view.getScreenWidth(), view.getScreenLength(),
            view.getScreenX(), view.getScreenY(), view.getScreenZ(),
            view.getScreenRoll(), view.getScreenPitch(), view.getScreenYaw(),
            view.getVirtualImageScale());
    }
}
