package io.github.y15173334444.create_schematic_compute.client.editor;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 雷达扫描页两处文字实时取色的回潮锁（docs/known-open-issues.md §49 系统主题收编残余面）：
 * 预览下方的扫描说明与叠在预览框内的图例文字原写死 {@code NodeRenderer.CT}（纯白），月光主题下不跟种子；
 * 现改为每帧读 {@code EditorTheme.get().textBright()}。图例色块属数据可视化内容色，仍取 {@code LEGEND_COLORS}，不随种子。
 * Regression lock for the radar scan page's two text spots fetching the live theme
 * (docs/known-open-issues.md §49): the scan caption under the preview and the legend labels overlaid
 * on the preview box used to hard-code {@code NodeRenderer.CT} (plain white) and ignored the seed under
 * the moonlight theme; they now read {@code EditorTheme.get().textBright()} every frame. The legend
 * swatches are data-visualisation content colours and stay on {@code LEGEND_COLORS}, seed-independent.
 */
class RadarScanPanelThemeTest {

    private static final String PANEL =
        "src/main/java/io/github/y15173334444/create_schematic_compute/client/editor/RadarScanPanel.java";

    private static String panelSource() throws Exception {
        return Files.readString(Path.of(PANEL));
    }

    @Test
    @DisplayName("预览说明每帧实时取亮文字色 / the preview caption fetches the live bright text colour")
    void previewCaptionReadsTheLiveTheme() throws Exception {
        // 调用点在 render 内逐帧求值；锚住整条绘制语句的尾部参数。
        // The call sits inside render and is evaluated every frame; anchor the tail of the whole draw statement.
        assertTrue(panelSource().contains("previewBaseY + PREVIEW_H + 3, EditorTheme.get().textBright());"),
            "the preview caption must draw with EditorTheme.get().textBright() / 预览说明必须实时取亮文字色");
    }

    @Test
    @DisplayName("图例文字每帧实时取亮文字色 / the legend labels fetch the live bright text colour")
    void legendLabelsReadTheLiveTheme() throws Exception {
        assertTrue(panelSource().contains("bx + 12, ly, EditorTheme.get().textBright(), false);"),
            "the legend labels must draw with EditorTheme.get().textBright() / 图例文字必须实时取亮文字色");
    }

    @Test
    @DisplayName("写死的 NodeRenderer.CT 不得回潮 / the hard-coded NodeRenderer.CT must not reappear")
    void retiredConstantStaysRetired() throws Exception {
        String src = panelSource();
        assertFalse(src.contains("NodeRenderer.CT"),
            "RadarScanPanel must not hard-code NodeRenderer.CT / 雷达扫描页不得再写死 NodeRenderer.CT");
        assertTrue(src.contains("import io.github.y15173334444.create_schematic_compute.client.EditorTheme;"),
            "RadarScanPanel must import client.EditorTheme / 雷达扫描页必须导入 client.EditorTheme");
    }

    @Test
    @DisplayName("图例色块仍取 LEGEND_COLORS 内容色 / legend swatches stay on the LEGEND_COLORS content colours")
    void legendSwatchesKeepTheirContentColours() throws Exception {
        String src = panelSource();
        // 色块是数据可视化内容色，不随种子：保留按 LEGEND_COLORS 逐行填充，与预览同源。
        // The swatches are data-visualisation content colours and ignore the seed: keep filling each
        // row from LEGEND_COLORS, the same source as the preview.
        assertTrue(src.contains("g.fill(bx + 4, ly + 1, bx + 9, ly + 6, LEGEND_COLORS[i]);"),
            "the legend swatch must still be filled from LEGEND_COLORS / 图例色块必须仍取 LEGEND_COLORS");
        for (String constant : new String[] {
            "SCAN_VOLUME_COLOR", "LOCK_RADIUS_COLOR", "SCAN_OUTSIDE_COLOR", "SCAN_TOO_NEAR_COLOR", "SCAN_ELIGIBLE_COLOR"}) {
            assertTrue(src.contains("RadarBlockEntityRenderer." + constant + ","),
                "LEGEND_COLORS must keep " + constant + " / 图例色必须保留 " + constant);
        }
    }
}
