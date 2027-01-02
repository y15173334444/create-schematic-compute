package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.editor.EditorKeys.Action;
import io.github.y15173334444.create_schematic_compute.client.editor.EditorKeys.Scope;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** 指南跟随操作者筛选，键位旁观不接触本机绑定。 / Follow the operator's filter without touching local bindings. */
class ArSettingsGuideKeysTest {
    @BeforeAll
    static void bootstrap() throws Exception {
        EditPanelUploadRoundTripTest.bootstrapHeadlessGui();
    }

    private static final class Host implements EditorSettingsHost {
        @Override public int w() { return 854; }
        @Override public int h() { return 160; }
        @Override public Font font() { return Minecraft.getInstance().font; }
        @Override public boolean expanded() { return false; }
        @Override public void setExpanded(boolean v) {}
        @Override public int slide() { return 0; }
        @Override public void collapseExpanded() {}
        @Override public int cy() { return 32; }
    }

    @Test
    void guideUsesOnlyTheVisibleRowsEvenWhenTheSpectatorsLanguageWouldMatchNothing() throws Exception {
        var host = new Host();
        var guide = new EditorSettingsGuideTab(host, () -> fail("unexpected replay"));
        var viewer = new EditorSettingsGuideTab(host, () -> fail("unexpected replay"));
        guide.click(25, 60, 10, 840, 152);
        var folded = guide.capturePanel();
        assertTrue(folded.getList("rows", Tag.TAG_COMPOUND).getCompound(0).getBoolean("folded"));
        viewer.applyPanel(folded);
        assertEquals(folded, viewer.capturePanel());

        guide.click(25, 60, 10, 840, 152);
        guide.wheel(25, 70, -1, 10, 840);
        var page = guide.capturePanel();
        assertEquals(1, page.getInt("scroll"));
        assertEquals(4, page.getList("rows", Tag.TAG_COMPOUND).size());
        assertTrue(page.getInt("total") > 4);
        // 仅更换操作者的搜索文字，验证旁观端不按本机语言二次筛选。
        // Change just the query to prove the mirror does not filter again in the viewer's locale.
        var query = page.getCompound("query");
        query.putString("text", "foreign-term-123");
        query.putInt("caret", 16);
        query.putInt("anchor", 16);
        viewer.applyPanel(page);
        var draw = ArSettingsGraphics.create();
        viewer.render(draw, -1, -1, 10, 840, 152);
        assertTrue(draw.labels.contains("foreign-term-123"));
        assertEquals(page, viewer.capturePanel());

        guide.click(25, 60, 10, 840, 152);
        guide.wheel(830, 80, -1, 10, 840);
        var detail = guide.capturePanel();
        assertEquals(NodeType.CONST.legacyOrdinal(), detail.getInt("target"));
        assertEquals(12, detail.getInt("detail"));
        detail.putBoolean("sample", true);
        viewer.applyPanel(detail);
        viewer.wheel(830, 80, -1, 10, 840);
        assertEquals(detail, viewer.capturePanel());
    }

    @Test
    void guideKeepsExistingNumbersAndIgnoresTheRetiredRowAndDetail() {
        assertEquals(98, NodeType.WSHAPE.legacyOrdinal());
        assertNull(NodeType.byOrdinalSafe(99));
        assertEquals(NodeType.CHANNEL, NodeType.byOrdinalSafe(100));
        assertEquals(NodeType.SPEAKER_PLAY, NodeType.byOrdinalSafe(101));
        assertEquals(NodeType.VEC3_NORMALIZE, NodeType.byOrdinalSafe(112));
        for (var type : NodeType.values()) assertSame(type, NodeType.byOrdinalSafe(type.legacyOrdinal()));

        var viewer = new EditorSettingsGuideTab(new Host(), () -> fail("unexpected replay"));
        var page = new CompoundTag();
        var rows = new ListTag();
        for (int id : new int[]{99, 100, 112}) {
            var row = new CompoundTag();
            row.putInt("item", id);
            rows.add(row);
        }
        page.put("rows", rows);
        page.putInt("total", rows.size());
        page.putInt("target", 101);
        viewer.applyPanel(page);
        var visible = viewer.capturePanel();
        assertEquals(101, visible.getInt("target"));
        var items = visible.getList("rows", Tag.TAG_COMPOUND);
        assertEquals(2, items.size());
        assertEquals(100, items.getCompound(0).getInt("item"));
        assertEquals(112, items.getCompound(1).getInt("item"));
        page.putInt("target", 99);
        viewer.applyPanel(page);
        assertFalse(viewer.capturePanel().contains("target"));
    }

    @Test
    void guideBoundsRemoteFieldsAndClearsStaleDetails() {
        var viewer = new EditorSettingsGuideTab(new Host(), () -> fail("unexpected replay"));
        var page = new CompoundTag();
        var field = new CompoundTag();
        field.putString("text", "x".repeat(80));
        field.putInt("caret", Integer.MAX_VALUE);
        field.putInt("anchor", Integer.MIN_VALUE);
        field.putBoolean("focus", true);
        page.put("query", field);
        page.putInt("target", -1);
        page.putInt("total", Integer.MAX_VALUE);
        page.putInt("scroll", Integer.MIN_VALUE);
        var rows = new ListTag();
        var bad = new CompoundTag();
        bad.putInt("item", Integer.MAX_VALUE);
        rows.add(bad);
        page.put("rows", rows);
        viewer.applyPanel(page);
        assertTrue(viewer.boxFocused());
        assertFalse(viewer.boxCharTyped('z', 0));
        var safe = viewer.capturePanel();
        assertEquals(64, safe.getCompound("query").getString("text").length());
        assertEquals(64, safe.getCompound("query").getInt("caret"));
        assertEquals(0, safe.getCompound("query").getInt("anchor"));
        assertEquals(0, safe.getInt("scroll"));
        assertFalse(safe.contains("target"));
        assertTrue(safe.getList("rows", Tag.TAG_COMPOUND).isEmpty());
        viewer.applyPanel(new CompoundTag());
        assertFalse(viewer.boxFocused());
        assertFalse(viewer.capturePanel().contains("query"));
    }

    @Test
    void keyListShowsRemoteLabelsAndOnlyTheVisibleScopeRows() throws Exception {
        var editor = new EditorSettingsKeysTab(new Host());
        var viewer = new EditorSettingsKeysTab(new Host());
        editor.click(750, 40, 10, 840);
        editor.wheel(-1);
        var page = editor.capturePanel();
        assertEquals(Scope.NBS.ordinal(), page.getInt("scope"));
        assertEquals(1, page.getInt("scroll"));
        var rows = page.getList("rows", Tag.TAG_COMPOUND);
        assertEquals(3, rows.size());
        var labels = new ListTag();
        labels.add(StringTag.valueOf("Alt+K"));
        rows.getCompound(0).put("labels", labels);
        viewer.applyPanel(page);
        viewer.wheel(-1);
        var draw = ArSettingsGraphics.create();
        viewer.render(draw, -1, -1, 10, 840, 152);
        assertTrue(draw.labels.contains("Alt+K"));
        assertEquals(page, viewer.capturePanel());
    }

    @Test
    void recorderMirrorsCapsAndConflictsWithoutWritingLocalBindings(@TempDir Path temp) throws Exception {
        var path = EditorKeys.class.getDeclaredField("CONFIG_PATH");
        path.setAccessible(true);
        String original = (String) path.get(null);
        var config = temp.resolve("keys.properties");
        try {
            EditorKeys.setConfigPathForTest(config.toString());
            EditorKeys.reloadForTest();
            var editor = new EditorSettingsKeysTab(new Host());
            var viewer = new EditorSettingsKeysTab(new Host());
            editor.selectRow(EditorSettingsKeysTab.actionsFor(Scope.GRAPH).indexOf(Action.REDO));
            editor.pressBar(2);
            editor.recordKey(GLFW.GLFW_KEY_Z, EditorKeys.MOD_CTRL);
            editor.confirm();
            editor.recordKey(GLFW.GLFW_KEY_LEFT_SHIFT, 0);
            var page = editor.capturePanel();
            assertFalse(page.contains("rows"));
            assertEquals("Ctrl+Z → Shift+…", page.getString("preview"));
            assertTrue(page.getLongArray("lit").length > 0);
            viewer.applyPanel(page);
            assertTrue(viewer.recording());
            assertEquals(EditorSettingsKeysTab.Problem.CLASH, viewer.problem());
            assertEquals(Action.UNDO, viewer.clash());
            viewer.recordKey(GLFW.GLFW_KEY_K, 0);
            viewer.pressBar(1);
            viewer.confirm();
            assertEquals(page, viewer.capturePanel());
            assertEquals(EditorKeys.defaultSequence(Action.REDO), EditorKeys.sequence(Action.REDO));
            assertFalse(Files.exists(config));
            page.putInt("clash", Integer.MAX_VALUE);
            page.putLongArray("lit", new long[128]);
            viewer.applyPanel(page);
            assertNull(viewer.problem());
            assertEquals(0, viewer.capturePanel().getLongArray("lit").length);
            page.putInt("target", -99);
            viewer.applyPanel(page);
            assertFalse(viewer.recording());
            assertFalse(viewer.capturePanel().contains("preview"));
        } finally {
            EditorKeys.setConfigPathForTest(original);
            EditorKeys.reloadForTest();
        }
    }
}
