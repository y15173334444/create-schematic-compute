package io.github.y15173334444.create_schematic_compute.client.editor;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;

// 复用真实页面绘制，只替换依赖注册表和 GPU 的原语。 / Exercise real pages without a registry or GPU.
final class ArSettingsGraphics extends GuiGraphics {
    List<String> labels;
    private PoseStack pose;
    private ArSettingsGraphics() { super(null, null); }
    static ArSettingsGraphics create() throws Exception {
        var field = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        var g = (ArSettingsGraphics) ((sun.misc.Unsafe) field.get(null)).allocateInstance(ArSettingsGraphics.class);
        g.labels = new ArrayList<>();
        g.pose = new PoseStack();
        return g;
    }
    @Override public PoseStack pose() { return pose; }
    @Override public void enableScissor(int x, int y, int r, int b) {}
    @Override public void disableScissor() {}
    @Override public boolean containsPointInScissor(int x, int y) { return true; }
    @Override public void fill(int x, int y, int r, int b, int color) {}
    @Override public void fillGradient(int x, int y, int r, int b, int top, int bottom) {}
    @Override public void renderOutline(int x, int y, int w, int h, int color) {}
    @Override public int drawString(Font font, String text, int x, int y, int color, boolean shadow) {
        labels.add(text);
        return x + font.width(text);
    }
    @Override public int drawString(Font font, FormattedCharSequence text, int x, int y, int color, boolean shadow) {
        var s = new StringBuilder();
        text.accept((index, style, cp) -> { s.appendCodePoint(cp); return true; });
        return drawString(font, s.toString(), x, y, color, shadow);
    }
}
