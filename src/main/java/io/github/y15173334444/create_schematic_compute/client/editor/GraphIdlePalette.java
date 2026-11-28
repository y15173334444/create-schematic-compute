package io.github.y15173334444.create_schematic_compute.client.editor;

import net.minecraft.util.Mth;

/** 调色板与背景共用一份示例色。 / One demo color drives both the picker and its backdrop. */
final class GraphIdlePalette {
    static final double SECONDS = 14;
    /** 参数巡览窗宽：五等分（总起 + 色相/饱和/明度/透明）。 / Tour window width: fifths (intro + hue/saturation/brightness/alpha). */
    static final double TOUR_SECONDS = SECONDS / 5;
    private GraphIdlePalette() {}

    /** 巡览窗编号：0=总起 1=色相 2=饱和 3=明度 4=透明。 / Tour window: 0=intro 1=hue 2=saturation 3=brightness 4=alpha. */
    static int tourWindow(double seconds) {
        // +1e-9 吞掉 w·TOUR_SECONDS 这类边界在双精度除法里的向下误舍（与脉冲相位的
        // 周期吸附同病）。 / +1e-9 eats the double-division floor mis-round at boundaries
        // like w·TOUR_SECONDS (same disease as the pulse's period-boundary snap).
        return (int) Math.min(4, Math.max(0, seconds / TOUR_SECONDS + 1e-9));
    }

    static int color(double seconds) {
        double t = seconds / SECONDS;
        double angle = t * Math.PI * 2;
        float hue = (float) (0.49 + 0.43 * Math.sin(angle - 1.1));
        float saturation = (float) (0.63 + 0.19 * Math.sin(angle * 2 + 0.7));
        float brightness = (float) (0.68 + 0.13 * Math.cos(angle - 0.8));
        int alpha = (int) Math.round(184 + 54 * Math.sin(angle - 0.5));
        return alpha << 24 | (Mth.hsvToRgb(hue, saturation, brightness) & 0xFFFFFF);
    }

    static int backdrop(int color, int base, double visibility, double strength) {
        // 透明度控制染色量，保留暗底，不把高亮色全屏铺开。 / Alpha controls tint strength, never a full-screen bright fill.
        double amount = visibility * strength * (color >>> 24) / 255;
        int r = channel(color >> 16, base >> 16, amount);
        int g = channel(color >> 8, base >> 8, amount);
        int b = channel(color, base, amount);
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    private static int channel(int color, int base, double amount) {
        return (int) Math.round((base & 255) + amount * ((color & 255) - (base & 255)));
    }
}
