package io.github.y15173334444.create_schematic_compute.client.editor;

import net.minecraft.client.gui.GuiGraphics;

/**
 * 设置面板导航的像素图标：16×16 字符串位图（{@code '#'} = 着色，{@code '.'} = 透明），与侧栏图标
 * 同一族做法——逐像素填充，不用字形或符号。独立成文件而不从 {@code GraphSidebar} 抽公共方法：
 * 那条线有并行会话的未提交改动。
 * The settings navigation's pixel icons: 16×16 string bitmaps ({@code '#'} = tinted, {@code '.'} =
 * transparent), the same technique as the sidebar icons — pixel fills, no glyphs or symbols. Kept in
 * its own file rather than sharing {@code GraphSidebar}'s private blit: that line has uncommitted
 * changes in a parallel session.
 */
final class EditorSettingsIcons {

    /** 图标边长（像素）/ icon edge in pixels. */
    static final int SIZE = 16;

    /** 水滴：界面颜色 / a droplet — Colors. */
    static final String[] COLORS = {
        ".......##.......",
        "......#..#......",
        "......#..#......",
        ".....#....#.....",
        "....#......#....",
        "...#........#...",
        "..#..........#..",
        "..#..........#..",
        "..#....##....#..",
        "..#...#..#...#..",
        "..#..#....#..#..",
        "...#.#....#.#...",
        "....#..##..#....",
        ".....#....#.....",
        "......####......",
        "................"};

    /** 键盘：键位绑定 / a keyboard — Key Bindings. */
    static final String[] KEYS = {
        "................",
        "................",
        ".##############.",
        ".#............#.",
        ".#.##.##.##.##.#",
        ".#.##.##.##.##.#",
        ".#............#.",
        ".#.##.##.##.##.#",
        ".#.##.##.##.##.#",
        ".#............#.",
        ".#....######..#.",
        ".#....######..#.",
        ".##############.",
        "................",
        "................",
        "................"};

    /** 笔记本：节点指南 / a notebook — Node Guide. */
    static final String[] GUIDE = {
        "................",
        "..##########....",
        ".#........##....",
        ".#..######.##...",
        ".#........#.##..",
        ".#..#####..#.##.",
        ".#........#..##.",
        ".#..######.#....",
        ".#........#.....",
        ".#..#####..#....",
        ".#........#.....",
        ".#..######.#....",
        ".#........#.....",
        ".##########.....",
        "................",
        "................"};

    /** 秒表：公式预算 / a stopwatch — Formula Budget. */
    static final String[] BUDGET = {
        "................",
        "......####......",
        ".......##.......",
        ".....######.....",
        "#...#......#...#",
        "...#........#...",
        "..#..........#..",
        "..#..........#..",
        ".#......##....#.",
        ".#......##....#.",
        ".#......#####.#.",
        "..#..........#..",
        "...#........#...",
        "....#......#....",
        ".....######.....",
        "................"};

    /** 闪电：性能 / a bolt — Performance. */
    static final String[] PERF = {
        "................",
        "......#####.....",
        ".....#######....",
        "....########....",
        "...#####........",
        "..##########....",
        ".....######.....",
        "....######......",
        "...######.......",
        "..#######.......",
        "..#####.........",
        "..###...........",
        "................",
        "................",
        "................",
        "................"};

    /** 页签顺序的图标 / the icons in tab order. */
    static final String[][] TABS = {COLORS, KEYS, GUIDE, BUDGET, PERF};

    private EditorSettingsIcons() {}

    /** 逐行按连续段填充位图。 / Blit the bitmap row by row in runs of tinted pixels. */
    static void draw(GuiGraphics g, int x, int y, String[] bmp, int color) {
        for (int r = 0; r < bmp.length; r++) {
            String row = bmp[r];
            int c = 0;
            while (c < row.length()) {
                if (row.charAt(c) != '#') { c++; continue; }
                int start = c;
                while (c < row.length() && row.charAt(c) == '#') c++;
                g.fill(x + start, y + r, x + c, y + r + 1, color);
            }
        }
    }
}
