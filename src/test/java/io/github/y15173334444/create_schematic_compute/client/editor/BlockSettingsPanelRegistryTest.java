package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.BlockSettingsContext;
import io.github.y15173334444.create_schematic_compute.api.client.BlockSettingsPanel;
import io.github.y15173334444.create_schematic_compute.api.client.BlockSettingsUi;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 侧栏第三方设置页注册表的回归锚：按方块 id 归属、同 id 标题唯一、id/标题校验、
 * 未知方块返回空表。
 * Regression anchors for the sidebar third-party settings registry: ownership by block id,
 * title uniqueness per id, id/title validation, and an empty list for unknown blocks.
 */
class BlockSettingsPanelRegistryTest {

    private static final BlockSettingsPanel PANEL = new BlockSettingsPanel() {
        @Override public String title() { return "Adjust"; }
        @Override public void build(io.github.y15173334444.create_schematic_compute.api.client.BlockSettingsContext ctx, BlockSettingsUi ui) { }
    };

    @BeforeEach
    void reset() {
        BlockSettingsPanelRegistry.resetForTests();
    }

    @Test
    void pageRefreshesAfterDraggingAndClampsScrollOnlyWhenNeeded() {
        assertEquals(0L, PANEL.revision(null));
        class LivePanel implements BlockSettingsPanel {
            int builds, rows = 8;
            long revision;
            @Override public String title() { return "Live"; }
            @Override public long revision(BlockSettingsContext ctx) { return revision; }
            @Override public void build(BlockSettingsContext ctx, BlockSettingsUi ui) {
                builds++;
                for (int i = 0; i < rows; i++) ui.button("Row " + i, () -> {});
            }
        }
        var live = new LivePanel();
        var page = new BlockSettingsPage(live, null, () -> {});
        page.ensureLayout(null, 0, 0, 100, 100);
        int initial = live.builds;
        assertTrue(initial > 0);
        assertTrue(page.mouseClicked(99, 5, 0));
        live.revision++;
        assertTrue(page.mouseDragged(99, 20, 0, 0, 15));
        int scroll = page.scrollOffset();
        assertTrue(scroll > 0);
        page.ensureLayout(null, 0, 0, 100, 100);
        assertEquals(initial, live.builds);
        assertTrue(page.mouseReleased(99, 20, 0));
        page.ensureLayout(null, 0, 0, 100, 100);
        assertEquals(scroll, page.scrollOffset());
        int refreshed = live.builds;
        assertTrue(refreshed > initial);
        page.ensureLayout(null, 0, 0, 100, 100);
        assertEquals(refreshed, live.builds);
        live.rows = 1;
        live.revision++;
        page.ensureLayout(null, 0, 0, 100, 100);
        assertEquals(0, page.scrollOffset());
    }

    @Test
    @DisplayName("归属与查表 / ownership and lookup")
    void ownershipAndLookup() {
        BlockSettingsPanelRegistry.register("minecraft:stone", PANEL);
        assertEquals(1, BlockSettingsPanelRegistry.panelsFor("minecraft:stone").size());
        assertSame(PANEL, BlockSettingsPanelRegistry.panelsFor("minecraft:stone").get(0));
        assertTrue(BlockSettingsPanelRegistry.panelsFor("minecraft:dirt").isEmpty());
        assertTrue(BlockSettingsPanelRegistry.panelsFor(null).isEmpty());
    }

    @Test
    @DisplayName("同 id 标题唯一 / titles are unique per block id")
    void duplicateTitleRefused() {
        BlockSettingsPanelRegistry.register("minecraft:stone", PANEL);
        var sameTitle = new BlockSettingsPanel() {
            @Override public String title() { return "Adjust"; }
            @Override public void build(io.github.y15173334444.create_schematic_compute.api.client.BlockSettingsContext ctx, BlockSettingsUi ui) { }
        };
        assertThrows(IllegalStateException.class,
            () -> BlockSettingsPanelRegistry.register("minecraft:stone", sameTitle));
        // 不同方块 id 下同名允许 / the same title under a different block id is fine
        BlockSettingsPanelRegistry.register("minecraft:dirt", sameTitle);
        assertEquals(1, BlockSettingsPanelRegistry.panelsFor("minecraft:dirt").size());
    }

    @Test
    @DisplayName("id/面板/标题校验 / id, panel and title validation")
    void validation() {
        assertThrows(IllegalArgumentException.class,
            () -> BlockSettingsPanelRegistry.register("NoNamespace", PANEL));
        assertThrows(IllegalArgumentException.class,
            () -> BlockSettingsPanelRegistry.register("Minecraft:Stone", PANEL));
        assertThrows(IllegalArgumentException.class,
            () -> BlockSettingsPanelRegistry.register("minecraft:stone", null));
        var emptyTitle = new BlockSettingsPanel() {
            @Override public String title() { return ""; }
            @Override public void build(io.github.y15173334444.create_schematic_compute.api.client.BlockSettingsContext ctx, BlockSettingsUi ui) { }
        };
        assertThrows(IllegalArgumentException.class,
            () -> BlockSettingsPanelRegistry.register("minecraft:stone", emptyTitle));
    }

    @Test
    @DisplayName("多个面板按登记序 / multiple panels keep registration order")
    void multiplePanels() {
        var second = new BlockSettingsPanel() {
            @Override public String title() { return "Second"; }
            @Override public void build(io.github.y15173334444.create_schematic_compute.api.client.BlockSettingsContext ctx, BlockSettingsUi ui) { }
        };
        BlockSettingsPanelRegistry.register("minecraft:stone", PANEL);
        BlockSettingsPanelRegistry.register("minecraft:stone", second);
        var panels = BlockSettingsPanelRegistry.panelsFor("minecraft:stone");
        assertEquals(2, panels.size());
        assertEquals("Adjust", panels.get(0).title());
        assertEquals("Second", panels.get(1).title());
    }
}
