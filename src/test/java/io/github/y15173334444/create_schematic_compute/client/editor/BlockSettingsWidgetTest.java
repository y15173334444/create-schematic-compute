package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.BlockSettingsContext;
import io.github.y15173334444.create_schematic_compute.api.client.BlockSettingsPanel;
import io.github.y15173334444.create_schematic_compute.api.client.BlockSettingsUi;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** 自绘设置行的布局和鼠标路由。/ Layout and mouse routing for custom settings rows. */
class BlockSettingsWidgetTest {
    private static final class Probe extends AbstractWidget {
        int clicks, drags, releases;

        Probe(int x, int y, int width, int height) {
            super(x, y, width, height, Component.empty());
        }

        // 只记录页面转交的点击，绕开客户端音效。/ Count forwarded clicks without client audio.
        @Override public boolean mouseClicked(double mx, double my, int button) {
            clicks++;
            return true;
        }

        @Override protected void onDrag(double mx, double my, double dx, double dy) { drags++; }
        @Override public void onRelease(double mx, double my) { releases++; }
        @Override protected void renderWidget(GuiGraphics g, int mx, int my, float pt) {}
        @Override protected void updateWidgetNarration(NarrationElementOutput output) {}
    }

    private static final class Panel implements BlockSettingsPanel {
        Probe first, second;
        long revision;

        @Override public String title() { return "Custom"; }
        @Override public long revision(BlockSettingsContext context) { return revision; }
        @Override public void build(BlockSettingsContext context, BlockSettingsUi ui) {
            ui.widget(0, (x, y, w, h) -> fail("Zero-height rows must be skipped"));
            ui.widget(60, (x, y, w, h) -> first = new Probe(x, y, w, h));
            ui.widget(40, (x, y, w, h) -> second = new Probe(x, y, w, h));
        }
    }

    @Test
    void widgetIsOptionalAndReservesScrollbarSpaceOnlyWhenNeeded() throws NoSuchMethodException {
        assertTrue(BlockSettingsUi.class.getMethod("widget", int.class,
            BlockSettingsUi.WidgetFactory.class).isDefault());
        var panel = new Panel();
        var page = new BlockSettingsPage(panel, null, () -> {});
        page.ensureLayout(null, 10, 20, 100, 150);
        assertEquals(10, panel.first.getX());
        assertEquals(24, panel.first.getY());
        assertEquals(60, panel.first.getHeight());
        assertEquals(100, panel.first.getWidth());
        assertEquals(86, panel.second.getY());
        page.ensureLayout(null, 10, 20, 100, 100);
        assertEquals(92, panel.first.getWidth());
        assertEquals(92, panel.second.getWidth());
    }

    @Test
    void graphicalPageLeavesCanvasEditingAndShortcutsAvailable() {
        var page = new BlockSettingsPage(new Panel(), null, () -> {});
        page.ensureLayout(null, 10, 20, 100, 150);
        assertTrue(page.mouseClicked(43, 51, 0));
        page.mouseReleased(43, 51, 0);
        for (int key : new int[] {257, 335, 259, 261, 88}) assertFalse(page.keyPressed(key, 0, 0));
        assertFalse(page.charTyped('0', 0));
    }

    @Test
    void scrolledRowsCaptureOnlyVisibleHitsAndKeepDragsUntilRelease() {
        var panel = new Panel();
        var page = new BlockSettingsPage(panel, null, () -> {});
        page.ensureLayout(null, 10, 20, 100, 100);
        Probe target = panel.second;
        assertTrue(page.scrollWheel(40, 30, -1));
        assertSame(target, panel.second);
        assertEquals(68, target.getY());
        assertFalse(page.mouseClicked(40, 15, 0)); // 视口外 / outside viewport
        assertFalse(page.mouseClicked(40, 66, 0)); // 行间距 / row gap
        assertFalse(page.mouseClicked(102, 68, 0)); // 行右缘 / right edge
        assertTrue(page.mouseClicked(40, 68, 0));
        assertEquals(0, panel.first.clicks);
        assertEquals(1, target.clicks);
        panel.revision++;
        page.ensureLayout(null, 10, 20, 100, 100);
        assertSame(target, panel.second);
        assertTrue(page.mouseDragged(40, 40, 0, 0, -28));
        assertEquals(1, target.drags);
        assertEquals(0, panel.first.drags);
        assertTrue(page.mouseReleased(0, 0, 0));
        assertEquals(1, target.releases);
        page.ensureLayout(null, 10, 20, 100, 100);
        assertNotSame(target, panel.second);
        assertEquals(68, panel.second.getY());
    }
}
