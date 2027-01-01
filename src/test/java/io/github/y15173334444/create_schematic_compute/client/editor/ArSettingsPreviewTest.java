package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.BudgetClientState;
import io.github.y15173334444.create_schematic_compute.client.EditorTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** 通过真实设置导航切页并绘制独立的旁观界面。 / Navigate the real console and draw a detached preview. */
class ArSettingsPreviewTest {
    @BeforeAll static void bootstrap() throws Exception {
        EditPanelUploadRoundTripTest.bootstrapHeadlessGui();
    }

    private static final class Console extends EditorSettingsScreen {
        Console() {
            super(null);
            width = 800;
            height = 480;
            font = Minecraft.getInstance().font;
        }

        void select(int tab) {
            assertTrue(mouseClicked(20, EditorSettingsNavigation.rowY(height, tab) + 4, 0));
        }
    }

    @Test void allFivePagesDrawWithoutChangingTheViewersLastTabOrTheme() throws Exception {
        var operator = new Console();
        var viewer = new EditorSettingsScreen.Preview();
        int original = operator.capturePanel().getInt("tab");
        var theme = EditorTheme.get();
        int[] before = theme.snapshot();
        double budget = BudgetClientState.serverMs();
        boolean adjustable = BudgetClientState.canAdjust();
        try {
            BudgetClientState.onSync(3, true);
            for (int tab = 0; tab < EditorSettingsNavigation.TAB_COUNT; tab++) {
                operator.select(tab);
                operator.render(ArSettingsGraphics.create(), -1, -1, 0f);
                var snapshot = operator.capturePanel();
                assertEquals(tab, snapshot.getInt("tab"));
                var page = snapshot.getCompound("page");
                assertFalse(page.isEmpty());
                assertEquals(tab == 0, page.contains("colors"));
                assertEquals(tab == 1, page.contains("scope"));
                assertEquals(tab == 2, page.contains("query"));
                assertEquals(tab == 3, page.contains("server"));
                assertEquals(tab == 4, page.contains("limit"));
                if (tab == 0) page.getIntArray("colors")[0] ^= 0xffffff;
                int remembered = (tab + 1) % EditorSettingsNavigation.TAB_COUNT;
                operator.select(remembered);
                var graphics = ArSettingsGraphics.create();
                assertTrue(viewer.render(snapshot, Minecraft.getInstance(), graphics, 800, 480, -1, -1));
                assertFalse(graphics.labels.isEmpty());
                assertTrue(graphics.pose().clear());
                assertEquals(remembered, new Console().capturePanel().getInt("tab"));
                assertSame(theme, EditorTheme.get());
                assertArrayEquals(before, theme.snapshot());
            }
        } finally {
            operator.select(original);
            BudgetClientState.onSync(budget, adjustable);
        }
    }

    @Test void exitingFromAnotherPageShowsTheConfirmationButKeepsThePalettePrivate() throws Exception {
        var operator = new Console();
        int original = operator.capturePanel().getInt("tab");
        var local = EditorTheme.get().snapshot();
        try {
            operator.select(0);
            // 选另一套预设，切至性能页再请求返回。 / Change a preset, switch to Performance and request Back.
            var presets = EditorSettingsColorsLayout.compute(156, 32, 786, 472, true, EditorTheme.NUM_SEEDS,
                false, false, false, 80, 80, 80, 80, 80).presets();
            for (int i = 0; i < 2; i++) {
                int x = EditorSettingsSegments.x(presets.x(), presets.w(), EditorSettingsColorsLayout.PRESET_COUNT, i);
                operator.mouseClicked(x + 5, presets.y() + 4, 0);
                if (operator.capturePanel().getCompound("page").getBoolean("dirty")) break;
            }
            assertTrue(operator.capturePanel().getCompound("page").getBoolean("dirty"));
            operator.select(EditorSettingsScreen.TAB_PERF);
            operator.mouseClicked(20, EditorSettingsNavigation.backY(operator.height) + 3, 0);
            var snapshot = operator.capturePanel();
            assertEquals(2, snapshot.getInt("exit"));
            assertFalse(snapshot.getCompound("page").contains("colors"));
            assertTrue(new EditorSettingsScreen.Preview().render(snapshot, Minecraft.getInstance(),
                ArSettingsGraphics.create(), 800, 480, -1, -1));
        } finally {
            // 模拟失去面板追踪。 / Simulate losing panel tracking.
            operator.removed();
            new Console().select(original);
        }
        assertArrayEquals(local, EditorTheme.get().snapshot());
    }

    @Test void malformedPagesDoNotRenderAndFailingDrawsRestoreTheLocalPalette() throws Exception {
        var viewer = new EditorSettingsScreen.Preview();
        var graphics = ArSettingsGraphics.create();
        var state = new CompoundTag();
        assertFalse(viewer.render(state, Minecraft.getInstance(), graphics, 800, 480, -1, -1));
        state.putInt("tab", 5);
        assertFalse(viewer.render(state, Minecraft.getInstance(), graphics, 800, 480, -1, -1));
        state.putInt("tab", 0);
        assertFalse(viewer.render(state, Minecraft.getInstance(), graphics, 800, 480, -1, -1));
        assertTrue(graphics.labels.isEmpty());
        var local = EditorTheme.get();
        var colors = local.snapshot();
        colors[EditorTheme.SEED_BASE] ^= 0xffffff;
        var remote = EditorTheme.preview(colors);
        assertThrows(IllegalStateException.class, () -> remote.drawPreview(() -> {
            assertSame(remote, EditorTheme.get());
            assertNotEquals(local.seed(0), EditorTheme.get().seed(0));
            throw new IllegalStateException();
        }));
        assertSame(local, EditorTheme.get());
    }
}
