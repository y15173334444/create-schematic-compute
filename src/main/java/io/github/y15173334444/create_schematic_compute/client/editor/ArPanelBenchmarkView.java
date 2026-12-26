package io.github.y15173334444.create_schematic_compute.client.editor;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.nbt.CompoundTag;

import java.util.List;
import java.util.Locale;

/**
 * 旁观者按章复用确定性场景和操作者的相机，不启动本地采样或生成测试报告。
 * Replay deterministic chapters with the operator's camera without sampling or reporting locally.
 */
public final class ArPanelBenchmarkView {
    private static final List<PerfBenchmark.Chapter> CHAPTERS = PerfBenchmark.protocolChapters();
    private static final String KEY = "gui.create_schematic_compute.perfbench.";
    private int built;

    public static CompoundTag capture(GraphEditor editor) {
        var tag = new CompoundTag();
        var bench = editor.perfBench;
        tag.putInt("chapter", bench.chapterNumber());
        tag.putFloat("progress", bench.overallProgress(System.nanoTime()));
        tag.putDouble("fps", bench.liveFps());
        tag.putFloat("x", editor.camX);
        tag.putFloat("y", editor.camY);
        tag.putFloat("zoom", editor.zoom);
        return tag;
    }

    public boolean render(CompoundTag tag, GraphEditor editor, GuiGraphics g, int width, int height) {
        int i = tag.getInt("chapter");
        float x = tag.getFloat("x"), y = tag.getFloat("y"), zoom = tag.getFloat("zoom");
        float progress = tag.getFloat("progress");
        double fps = tag.getDouble("fps");
        if (!editor.spectatorView() || i < 1 || i > CHAPTERS.size()
                || !(zoom >= 0.125f && zoom <= 2 && Math.abs(x) < 1e6 && Math.abs(y) < 1e6
                && progress >= 0 && progress <= 1)) return false;
        int count = CHAPTERS.get(i - 1).nodes();
        if (built != count) {
            editor.setPerfTestGraph(GraphPerfScene.build(count));
            built = count;
        }
        editor.camX = x;
        editor.camY = y;
        editor.zoom = zoom;
        editor.renderBg(g, -1000, -1000);
        String label = I18n.get(KEY + "hud_title") + "  ·  " + I18n.get(KEY + "hud_chapter", i, CHAPTERS.size())
            + "  ·  " + I18n.get(KEY + "hud_fps", String.format(Locale.ROOT, "%.1f",
                fps >= 0 && fps <= 1e6 ? fps : 0));
        int half = Math.min(width / 2 - 8, 176);
        g.fill(width / 2 - half, height - 36, width / 2 + half, height - 8, 0xEE161D25);
        g.drawCenteredString(Minecraft.getInstance().font, label, width / 2, height - 30, 0xFFFFFFFF);
        int left = width / 2 - half + 5;
        g.fill(left, height - 16, left + Math.round((2 * half - 10) * progress), height - 13, 0xFF4FA3FF);
        return true;
    }
}
