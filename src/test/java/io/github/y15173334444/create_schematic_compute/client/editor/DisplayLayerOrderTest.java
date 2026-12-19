package io.github.y15173334444.create_schematic_compute.client.editor;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 图层 Z 序的方向锚：画布按 layerIndex 升序从后往前画（最后画的最前，与世界 / HUD 渲染同序），
 * 图层列表按同一语义降序排（上方 = 更高 = 最前）。此前画布用了降序、与列表反向，导致
 * 「列表上方的元素在画布里反而被盖住」。
 * <p>Direction anchors for the layer Z-order: the canvas draws in ascending layerIndex
 * (back to front, the last drawn being the front-most — the same order as the world and HUD
 * renderers), and the layer list sorts descending on the same semantics (top row = higher =
 * front-most). The canvas used to sort descending, opposite to the list, so the top row was
 * covered by lower rows on the display.</p>
 */
class DisplayLayerOrderTest {

    private static final String BASE = "src/main/java/io/github/y15173334444/create_schematic_compute/";

    @Test
    @DisplayName("画布绘制序：layerIndex 升序，最后画的最前 / ascending draw order, the last drawn is front-most")
    void drawOrderIsBackToFront() {
        List<Integer> sorted = Stream.of(5, -2, 0, 3).sorted(MonitorDisplayEditor::compareDrawOrder).toList();
        assertEquals(List.of(-2, 0, 3, 5), sorted, "绘制序必须从后往前（升序）");
    }

    @Test
    @DisplayName("图层列表上方 = layerIndex 更高 = 最前且与画布同向 / the top row is the higher layerIndex and matches the canvas")
    void layerListPutsTheFrontOnTop() throws Exception {
        String layers = Files.readString(
            Path.of(BASE + "client/editor/MonitorLayerPanel.java"));
        assertTrue(layers.contains("layers.sort((a, b) -> Integer.compare(b.layerIndex, a.layerIndex));"),
            "列表必须降序：上方的 layerIndex 更高（画布最前）");
        String editor = Files.readString(
            Path.of(BASE + "client/editor/MonitorDisplayEditor.java"));
        assertTrue(editor.contains("return compareDrawOrder(la, lb);"),
            "画布绘制序必须走单源比较器，与世界/HUD 渲染同向");
        assertTrue(editor.contains("static int compareDrawOrder(int a, int b)"),
            "升序比较器必须存在（降序的旧比较器不得回潮）");
    }

    @Test
    @DisplayName("画布的点击命中与悬停提示都从尾（最前）往头找 / both the click and the hover hint walk from the tail (front-most)")
    void canvasHitsWalkFromTheFront() throws Exception {
        String canvas = Files.readString(Path.of(BASE + "client/editor/MonitorDisplayCanvas.java"));
        String walk = "for (int i = elements.size() - 1; i >= 0; i--) {";
        int first = canvas.indexOf(walk);
        assertTrue(first >= 0, "点击命中必须从尾遍历（最后画的最前）");
        int hover = canvas.indexOf("// Hover hints");
        int click = canvas.indexOf("boolean handleDisplayAreaClick");
        assertTrue(hover >= 0 && click > hover, "悬停提示段在点击入口之前");
        String hoverBlock = canvas.substring(hover, click);
        assertTrue(hoverBlock.contains(walk),
            "悬停提示也必须从尾遍历：从头找会圈住最靠后的元素，与点下去选中的那个不一致");
        assertTrue(hoverBlock.contains("if (host.editor().isDisplayNodeLocked(elem.nodeId())) continue;"),
            "队友占用的元素点不中，提示框也不该圈它");
    }
}
