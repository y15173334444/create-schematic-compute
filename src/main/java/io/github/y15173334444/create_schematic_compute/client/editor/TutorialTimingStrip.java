package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.EditorTheme;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialUi.*;

/** 在画布底部预留固定位置，接线后节点不会跳动。
 *  Reserve the strip before wiring so the nodes stay put when playback starts. */
final class TutorialTimingStrip {
    private final Box chart, table, labels;
    private final NodeType type;
    private final int rows, rowHeight;

    TutorialTimingStrip(Box canvas, NodeType type) {
        this.type = type;
        rows = type.inputs + 1;
        rowHeight = Math.clamp(canvas.h() / 21, 12, 16);
        int gridHeight = (rows + 1) * rowHeight;
        int height = 3 + gridHeight + 2 + (rowHeight + 4) + 3;
        chart = new Box(canvas.x(), canvas.bottom() - height, canvas.w(), height);
        int width = Math.min(chart.w() - 8, 424);
        table = new Box(chart.x() + (chart.w() - width) / 2, chart.y() + 3, width, gridHeight);
        labels = new Box(table.x(), table.y(), 40, gridHeight);
    }

    Box chart() { return chart; }

    // 绘制与点击共用列边界，余下的像素均摊到各列。
    // Share rounded boundaries between drawing and clicks, distributing spare pixels across ticks.
    Box column(int i, int count) {
        int span = table.right() - labels.right();
        int left = labels.right() + span * i / count;
        int right = labels.right() + span * (i + 1) / count;
        return new Box(left, table.y(), right - left, table.h());
    }

    Box control(int i) {
        int width = Math.min(72, (table.w() - 6) / 4);
        int left = table.x() + (table.w() - 4 * width - 6) / 2;
        return new Box(left + i * (width + 2), table.bottom() + 2, width, rowHeight + 4);
    }

    void render(GuiGraphics g, Font font, TutorialTiming playback, int mx, int my) {
        var t = EditorTheme.get();
        g.fill(chart.x(), chart.y(), chart.right(), chart.bottom(), opaque(t.panelBg()));
        g.fill(chart.x(), chart.y(), chart.right(), chart.y() + 1, t.panelBorder());
        // 还没接线时先对照两个真实来源。接线后列位置不动，换成主节点的实接输入和输出。
        // Compare both sources before wiring. Reuse the same columns for the target's input and output.
        boolean active = playback.active();
        var pulses = TimingTutorials.pulses(type);
        int count = active ? playback.size() : pulses.size();
        int lastRow = active ? rows : 2;
        int bottom = table.y() + (lastRow + 1) * rowHeight;
        g.fill(table.x(), table.y(), table.right(), bottom, opaque(t.insetBg()));
        g.fill(table.x(), table.y(), table.right(), table.y() + rowHeight, opaque(t.panelHeader()));
        cell(g, font, labels, 0, text("timing.tick"), t.textMuted());
        if (active) {
            boolean command = type == NodeType.MOVE || type == NodeType.ROTATE || type == NodeType.WAIT;
            for (int i = 0; i < type.inputs; i++) {
                // 清零引脚的双语全名比行标题宽。 / Use a short reset label in the narrow gutter.
                String label = type.inputs == 1 && !command ? text("timing.input")
                    : i == 2 ? text("timing.clear") : I18n.get(type.inputLabel(i));
                cell(g, font, labels, i + 1, label, t.text());
            }
            String output = command ? I18n.get(type.outputLabel(0)) : text("timing.output");
            cell(g, font, labels, rows, output, t.accentBright());
        } else {
            cell(g, font, labels, 1, text("timing.constant"), t.text());
            cell(g, font, labels, 2, "clk", t.accentBright());
        }
        for (int i = 0; i < count; i++) {
            Box col = column(i, count);
            boolean current = active && i == playback.index();
            g.fill(col.x(), col.y(), col.x() + 1, bottom, t.panelBorder());
            if (active && (current || col.has(mx, my))) {
                g.fill(col.x(), col.y(), col.right(), bottom, opaque(current ? t.panelHeader() : t.hover()));
                g.renderOutline(col.x(), col.y(), col.w(), col.h(), current ? t.accentBright() : t.hoverOutline());
            }
            cell(g, font, col, 0, Integer.toString(i + 1), current ? t.textBright() : t.textMuted());
            if (!active) {
                cell(g, font, col, 1, TimingTutorials.STEADY.get(i).toString(), t.text());
                cell(g, font, col, 2, pulses.get(i).toString(), t.accentBright());
                continue;
            }
            for (int row = 0; row < rows; row++) {
                int color = row == rows - 1 ? t.accentBright() : current ? t.textBright() : t.text();
                cell(g, font, col, row + 1, Integer.toString(playback.value(row, i)), color);
            }
        }
        if (!active) {
            String hint = font.plainSubstrByWidth(text("timing.waiting"), table.w());
            g.drawString(font, hint, chart.x() + (chart.w() - font.width(hint)) / 2,
                bottom + (chart.bottom() - bottom - font.lineHeight) / 2, t.textMuted(), false);
            return;
        }
        control(0).button(g, font, text("timing.previous"), mx, my, false);
        control(1).button(g, font, text(playback.playing() ? "timing.pause" : "timing.play"), mx, my, true);
        control(2).button(g, font, text("timing.next"), mx, my, false);
        control(3).button(g, font, text("timing.replay"), mx, my, false);
    }

    private void cell(GuiGraphics g, Font font, Box col, int row, String value, int color) {
        int x = col.x() + (col.w() - font.width(value)) / 2;
        int y = col.y() + row * rowHeight + (rowHeight - font.lineHeight) / 2 + 1;
        g.drawString(font, value, x, y, color, false);
    }

    boolean click(double x, double y, int button, TutorialTiming playback) {
        if (!chart.has(x, y)) return false;
        if (button != 0 || !playback.active()) return true;
        if (control(0).has(x, y)) playback.seek(playback.index() - 1);
        else if (control(1).has(x, y)) playback.toggle();
        else if (control(2).has(x, y)) playback.seek(playback.index() + 1);
        else if (control(3).has(x, y)) playback.replay();
        else if (table.has(x, y)) {
            for (int i = 0; i < playback.size(); i++) {
                if (column(i, playback.size()).has(x, y)) {
                    playback.seek(i);
                    break;
                }
            }
        }
        return true;
    }
}
