package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.SystemTheme;
import org.junit.jupiter.api.Test;

import static io.github.y15173334444.create_schematic_compute.client.editor.EditorSettingsColorsLayout.Rect;
import static io.github.y15173334444.create_schematic_compute.client.editor.EditorSettingsThemePreviews.*;
import static org.junit.jupiter.api.Assertions.*;

/** 三块小窗预览的契约：排布、缩放，以及「部位 → 所属种子」的命中。
 *  The three preview windows' contract: layout, scaling, and the part-to-seed hit test. */
class EditorSettingsThemePreviewsTest {

    @Test
    void windowsSitSideBySideWhenTheyFitAndWrapOtherwise() {
        var wide = layout(new Rect(10, 20, 340, 120));
        assertEquals(COUNT, wide.length);
        for (var t : wide) {
            assertEquals(1f, t.scale());
            assertTrue(t.canvas().x() >= 10 && t.canvas().right() <= 350, "inside the area horizontally");
            assertTrue(t.canvas().y() >= 20 && t.canvas().bottom() <= 140, "inside the area vertically");
            assertEquals(VIRTUAL_W, t.canvas().w());
            assertEquals(VIRTUAL_H, t.canvas().h());
            assertTrue(t.canvas().y() >= t.caption().bottom(), "the canvas sits under its caption");
        }
        assertTrue(wide[0].canvas().right() < wide[1].canvas().x());
        assertTrue(wide[1].canvas().right() < wide[2].canvas().x());

        // 放不下三块就换行：两块在上、一块在下 / when three do not fit they wrap: two above, one below
        var wrapped = layout(new Rect(0, 0, 224, 200));
        assertEquals(wrapped[0].caption().y(), wrapped[1].caption().y());
        assertTrue(wrapped[2].caption().y() > wrapped[0].caption().y());
        assertEquals(wrapped[0].caption().x(), wrapped[2].caption().x());

        // 再窄就竖着排 / narrower still: a single column
        var stacked = layout(new Rect(0, 0, 104, 300));
        assertTrue(stacked[0].caption().y() < stacked[1].caption().y());
        assertTrue(stacked[1].caption().y() < stacked[2].caption().y());
        assertEquals(stacked[0].canvas().x(), stacked[1].canvas().x());
    }

    @Test
    void anEmptyAreaLaysOutNothing() {
        assertEquals(0, layout(new Rect(0, 0, 0, 80)).length);
        assertEquals(0, layout(new Rect(0, 0, 80, 0)).length);
    }

    @Test
    void eachPartReportsTheSeedThatDrivesIt() {
        var t = layout(new Rect(0, 0, 340, 120))[0];
        int x = t.canvas().x(), y = t.canvas().y();
        // 面板标题带 → 主色；高亮行 → 次色；点亮的开关 → 强调色；面板底 → 底色
        assertEquals(SystemTheme.PRIMARY, hit(t, x + 40, y + 4));
        assertEquals(SystemTheme.SECONDARY, hit(t, x + 50, y + 22));
        assertEquals(SystemTheme.ACCENT, hit(t, x + 80, y + 40));
        assertEquals(SystemTheme.BASE, hit(t, x + 60, y + 50));
        // 画布之外不算 / outside the canvas nothing counts
        assertEquals(-1, hit(t, x - 1, y + 4));
        assertEquals(-1, hit(t, x + 40, y - 1));
        assertEquals(-1, hit(t, x + VIRTUAL_W, y + VIRTUAL_H));
    }

    @Test
    void hitTestingSurvivesScaling() {
        var small = layout(new Rect(0, 0, 104, 200))[0];
        assertTrue(small.scale() < 1f);
        // 标题带里的同一点，缩小后仍然报主色 / the same spot in the header band still reports the primary seed
        int cx = small.canvas().x() + Math.round(43 * small.scale()), cy = small.canvas().y() + Math.round(4 * small.scale());
        assertEquals(SystemTheme.PRIMARY, hit(small, cx, cy));
        int px = small.canvas().x() + Math.round(80 * small.scale()), py = small.canvas().y() + Math.round(40 * small.scale());
        assertEquals(SystemTheme.ACCENT, hit(small, px, py));
    }

    @Test
    void everyVirtualPixelOfEveryWindowBelongsToASeed() {
        var tiles = layout(new Rect(0, 0, 340, 120));
        for (var t : tiles) {
            assertEquals(1f, t.scale());
            var seen = new java.util.HashSet<Integer>();
            for (int vy = 0; vy < VIRTUAL_H; vy++) {
                for (int vx = 0; vx < VIRTUAL_W; vx++) {
                    int seed = hit(t, t.canvas().x() + vx + 0.5, t.canvas().y() + vy + 0.5);
                    assertTrue(seed >= 0 && seed < SystemTheme.NUM_SEEDS, "window " + t.index() + " at " + vx + "," + vy);
                    seen.add(seed);
                }
            }
            // 每块小窗四个种子都露脸 / every window shows all four seeds
            assertEquals(SystemTheme.NUM_SEEDS, seen.size(), "window " + t.index());
        }
    }
}
