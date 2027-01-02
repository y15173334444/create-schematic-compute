package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Port;
import io.github.y15173334444.create_schematic_compute.client.EditorTheme;
import io.github.y15173334444.create_schematic_compute.client.editor.InputTutorials.Comparison;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

import java.util.Map;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialUi.*;

/** 同一组五拍采样的只读对照。实际接线决定显示哪组读数和高亮哪一行。
 *  Compare five scripted ticks. The actual wire selects the readings and highlighted row. */
final class TutorialProbeTable {
    private static final int TICKS = 5;
    private final Map<Port, Comparison> comparisons;
    private final int rows;
    private Box bounds = new Box(0, 0, 0, 0);
    private int rowHeight;

    TutorialProbeTable(Map<Port, Comparison> comparisons) {
        this.comparisons = Map.copyOf(comparisons);
        rows = comparisons.values().iterator().next().rows().size();
    }

    Comparison current(TutorialLesson lesson) {
        Port from = lesson.source(InputTutorials.probeInput(lesson.course()));
        return from == null ? null : comparisons.get(from);
    }

    Box bounds() { return bounds; }

    // 落线和重试时不移动节点。过小的视口保留原生探针与读数，避免裁掉数字的负号。
    // Keep pins still on landing and retry. Leave only the native probe in tiny views rather than clipping signs.
    int layout(Box canvas) {
        rowHeight = Math.clamp(canvas.h() / 18, 12, 17);
        int h = canvas.w() < 180 || canvas.h() < 130 ? 0 : (rows + 1) * rowHeight + 6;
        bounds = new Box(canvas.x(), canvas.bottom() - h, canvas.w(), h);
        return canvas.h() - h;
    }

    // 首列为行名，其后每列一拍。 / The first column labels the rows, followed by one column per tick.
    Box column(int i) {
        int width = Math.min(400, bounds.w() - 4);
        int left = bounds.x() + (bounds.w() - width) / 2;
        int labels = Math.clamp(width / 5, 40, 68);
        int span = width - labels;
        int start = i == 0 ? 0 : labels + (i - 1) * span / TICKS;
        int end = labels + i * span / TICKS;
        return new Box(left + start, bounds.y() + 3, end - start, bounds.h() - 6);
    }

    void render(GuiGraphics g, Font font, TutorialLesson lesson) {
        if (bounds.h() == 0) return;
        var theme = EditorTheme.get();
        g.fill(bounds.x(), bounds.y(), bounds.right(), bounds.bottom(), opaque(theme.panelBg()));
        g.fill(bounds.x(), bounds.y(), bounds.right(), bounds.y() + 1, theme.panelBorder());
        var data = current(lesson);
        if (data == null) {
            g.drawCenteredString(font, font.plainSubstrByWidth(text("compare.waiting"), bounds.w() - 6),
                bounds.x() + bounds.w() / 2,
                bounds.y() + (bounds.h() - font.lineHeight) / 2, theme.textMuted());
            return;
        }
        var first = column(0);
        int right = column(TICKS).right();
        g.fill(first.x(), first.y(), right, first.bottom(), opaque(theme.insetBg()));
        g.fill(first.x(), first.y(), right, first.y() + rowHeight, opaque(theme.panelHeader()));
        int start = first.y() + (data.selected() + 1) * rowHeight;
        g.fill(first.x(), start, right, start + rowHeight, opaque(theme.hover()));
        String heading = switch (data.heading()) {
            case "X", "Y", "Z" -> data.heading();
            case "pitch", "yaw", "sensor" -> text("compare." + data.heading()) + " °";
            default -> text("compare." + data.heading());
        };
        for (int i = 0; i <= TICKS; i++) {
            Box col = column(i);
            if (i > 0) g.fill(col.x(), col.y(), col.x() + 1, col.bottom(), theme.panelBorder());
            cell(g, font, col, 0, i == 0 ? heading : Integer.toString(i), theme.textMuted());
            for (int j = 0; j < rows; j++) {
                var row = data.rows().get(j);
                String label = i == 0 ? text("compare." + row.name()) : row.cells().get(i - 1);
                cell(g, font, col, j + 1, label, j == data.selected() ? theme.accentBright() : theme.text());
            }
        }
    }

    private void cell(GuiGraphics g, Font font, Box column, int row, String value, int color) {
        int x = column.x() + (column.w() - font.width(value)) / 2;
        int y = column.y() + row * rowHeight + (rowHeight - font.lineHeight) / 2 + 1;
        g.drawString(font, value, x, y, color, false);
    }
}
