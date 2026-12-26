package io.github.y15173334444.create_schematic_compute.client.renderer;

import io.github.y15173334444.create_schematic_compute.client.editor.EditorPerfSettings;
import io.github.y15173334444.create_schematic_compute.client.renderer.ArPanelContentSurface.Refresh;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * AR 图面板多图资源隔离（批 2）：一板一面、互不串图、离场即释放、按引用撤销登记。
 * Multi-panel resource isolation for AR panels (batch 2): one surface per panel, no content
 * mixing, release on departure, unregistration by reference.
 *
 * <p>批 1 的单一静态画笔让全部面板共用一张纹理：近距两块不同图的面板显示同一份内容，关屏后
 * 还会退回批 0 测试图案。本测试钉住逐面板的画笔解析与对账逻辑（GL 面本身只能在实机验证）。</p>
 * <p>Batch 1's single static painter made every panel share one texture: two nearby panels of
 * different graphs showed the same content, and closing the screen fell back to the batch-0 test
 * pattern. This pins the per-panel painter resolution and reconciliation (the GL surfaces
 * themselves can only be verified in-game).</p>
 */
class ArPanelContentSurfaceIsolationTest {

    private static final ArPanelContentSurface.ContentPainter NOP = (g, mc, w, h) -> { };

    /** 每次调用都产出**不同实例**的旁观画笔工厂（捕获 id 的匿名类，不会被 JVM 缓存成同一实例）。
     *  A spectator factory yielding a <b>distinct instance per call</b> (an anonymous class
     *  capturing the id — the JVM never caches those into one instance). */
    private static ArPanelContentSurface.ContentPainter newPainter(int id) {
        return new ArPanelContentSurface.ContentPainter() {
            @Override
            public void paint(net.minecraft.client.gui.GuiGraphics g, net.minecraft.client.Minecraft mc,
                              int width, int height) {
                }
            @Override public String toString() { return "spectator-" + id; }
        };
    }

    private static java.util.function.Function<Integer, ArPanelContentSurface.ContentPainter> distinctFactory() {
        return ArPanelContentSurfaceIsolationTest::newPainter;
    }
    private static final Path SURFACE_SRC = Path.of("src", "main", "java", "io", "github",
        "y15173334444", "create_schematic_compute", "client", "renderer", "ArPanelContentSurface.java");

    @BeforeEach
    @AfterEach
    void cleanState() {
        ArPanelContentSurface.releaseAll(null);
    }

    @Test
    void samplingSlotsAreExclusiveAndBoundedAcrossEntityChurn() {
        // 故意选择取模相同的 id，槽号不能直接取余。 / Deliberately collide entity ids modulo the cap.
        int limit = EditorPerfSettings.MAX_AR_PANEL_CONTENT;
        Set<Integer> selected = new HashSet<>();
        var first = ArPanelContentSurface.surfaceFor(7);
        for (int i = 0; i < limit; i++) {
            int id = 7 + i * limit;
            selected.add(id);
            ArPanelContentSurface.surfaceFor(id);
        }
        var slots = selected.stream().map(ArPanelContentSurface::textureLocation).distinct().toList();
        assertEquals(limit, slots.size());
        assertThrows(IllegalStateException.class, () -> ArPanelContentSurface.surfaceFor(6));
        assertEquals(limit, ArPanelContentSurface.surfaceCount());
        int replaced = 7;
        var stable = ArPanelContentSurface.textureLocation(7 + limit);
        var recycled = ArPanelContentSurface.textureLocation(7);
        assertNotEquals(stable, recycled);
        int start = 7 + limit * limit;
        for (int next = start; next < start + 100; next++) {
            selected.remove(replaced);
            selected.add(next);
            assertEquals(List.of(recycled), ArPanelContentSurface.reconcile(selected));
            assertNull(ArPanelContentSurface.textureLocation(replaced));
            assertEquals(limit - 1, ArPanelContentSurface.surfaceCount());
            assertNotSame(first, ArPanelContentSurface.surfaceFor(next));
            assertEquals(recycled, ArPanelContentSurface.textureLocation(next));
            assertEquals(stable, ArPanelContentSurface.textureLocation(7 + limit));
            replaced = next;
        }
        assertEquals(Set.copyOf(slots), Set.copyOf(ArPanelContentSurface.reconcile(Set.of())));
        assertEquals(0, ArPanelContentSurface.surfaceCount());
    }

    @Test
    void loweringTheLimitDropsOldImagesAndRetainsTheHighSlotAcrossGrowth() {
        int max = EditorPerfSettings.MAX_AR_PANEL_CONTENT;
        for (int id = 1; id <= max; id++) ArPanelContentSurface.surfaceFor(id);
        var kept = ArPanelContentSurface.surfaceFor(max);
        assertEquals(max - 1, ArPanelContentSurface.reconcile(Set.of(max)).size());
        for (int id = 1; id < max; id++) assertNull(ArPanelContentSurface.textureLocation(id));
        assertEquals(1, ArPanelContentSurface.surfaceCount(), "blank screens allocate nothing");
        for (int id = 1; id < max; id++) ArPanelContentSurface.surfaceFor(max + id);
        assertSame(kept, ArPanelContentSurface.surfaceFor(max));
        assertEquals(max, ArPanelContentSurface.surfaceCount());
    }

    @Test
    void activeSpectatorsRedrawEveryLocalFrameAndIdlePanelsStayAtTenFps() {
        for (int fps : new int[] {30, 60, 75, 120, 144, 240}) {
            var active = ArPanelContentSurface.surfaceFor(1);
            var idle = ArPanelContentSurface.surfaceFor(2);
            int idleCopies = 0;
            for (int frame = 0; frame < fps; frame++) {
                long nowNs = frame * 1_000_000_000L / fps;
                assertTrue(active.needsPaint(NOP, Refresh.ACTIVE, nowNs, 1441, 813, 3));
                active.painted(NOP, Refresh.ACTIVE, nowNs, 1441, 813, 3);
                if (idle.needsPaint(NOP, Refresh.IDLE, nowNs, 1441, 813, 3)) {
                    idle.painted(NOP, Refresh.IDLE, nowNs, 1441, 813, 3);
                    idleCopies++;
                }
            }
            assertEquals(10, idleCopies, "local FPS " + fps);
            ArPanelContentSurface.reconcile(Set.of());
        }
    }

    @Test
    void editorsRefreshEveryFrameAndClosingClearsWidgetsImmediately() {
        var s = ArPanelContentSurface.surfaceFor(1);
        var viewer = newPainter(1);
        var editor = newPainter(1);
        assertTrue(s.needsPaint(viewer, Refresh.IDLE, 0, 1441, 813, 3));
        s.painted(viewer, Refresh.IDLE, 0, 1441, 813, 3);
        assertTrue(s.needsPaint(editor, Refresh.EDITOR, 1, 1441, 813, 3));
        s.painted(editor, Refresh.EDITOR, 1, 1441, 813, 3);
        assertTrue(s.needsPaint(editor, Refresh.EDITOR, 1, 1441, 813, 3));
        assertTrue(s.needsPaint(viewer, Refresh.IDLE, 2, 1441, 813, 3));
    }

    @Test
    void expiryAndRecoveryImmediatelyReplaceTheCopyAndRestartItsInterval() {
        var s = ArPanelContentSurface.surfaceFor(1);
        assertTrue(s.needsPaint(NOP, Refresh.ACTIVE, 0, 1441, 813, 3));
        s.painted(NOP, Refresh.ACTIVE, 0, 1441, 813, 3);
        assertTrue(s.needsPaint(NOP, Refresh.ACTIVE, 1, 1441, 813, 3));
        assertTrue(s.needsPaint(NOP, Refresh.IDLE, 41_000_000, 1441, 813, 3));
        s.painted(NOP, Refresh.IDLE, 41_000_000, 1441, 813, 3);
        assertFalse(s.needsPaint(NOP, Refresh.IDLE, 140_999_999, 1441, 813, 3));
        assertTrue(s.needsPaint(NOP, Refresh.IDLE, 141_000_000, 1441, 813, 3));
        assertTrue(s.needsPaint(NOP, Refresh.IDLE, 141_500_000, 1441, 813, 3), "retry a failed copy");
        s.painted(NOP, Refresh.IDLE, 141_500_000, 1441, 813, 3);
        assertFalse(s.needsPaint(NOP, Refresh.IDLE, 142_000_000, 1441, 813, 3));
        assertTrue(s.needsPaint(NOP, Refresh.ACTIVE, 142_000_000, 1441, 813, 3));
        s.painted(NOP, Refresh.ACTIVE, 142_000_000, 1441, 813, 3);
        assertTrue(s.needsPaint(NOP, Refresh.ACTIVE, 143_000_000, 1441, 813, 3));
    }

    @Test
    void resizingChangingGuiScaleAndReplacingAnEntityBypassTheInterval() {
        var s = ArPanelContentSurface.surfaceFor(1);
        var viewer = newPainter(1);
        s.painted(viewer, Refresh.IDLE, 0, 1441, 813, 3);
        assertTrue(s.needsPaint(viewer, Refresh.IDLE, 1, 1442, 813, 3));
        assertTrue(s.needsPaint(viewer, Refresh.IDLE, 1, 1441, 812, 3));
        assertTrue(s.needsPaint(viewer, Refresh.IDLE, 1, 1441, 813, 2));
        assertTrue(s.needsPaint(newPainter(1), Refresh.IDLE, 1, 1441, 813, 3));
        assertFalse(s.needsPaint(viewer, Refresh.IDLE, 1, 1441, 813, 3));
        assertTrue(s.needsPaint(viewer, Refresh.IDLE, 40_000_000, 1442, 813, 3));
        s.painted(viewer, Refresh.IDLE, 40_000_000, 1442, 813, 3);
        assertFalse(s.needsPaint(viewer, Refresh.IDLE, 42_000_000, 1442, 813, 3));
    }

    @Test
    void focusedEditorPaintsOnlyItsOwnPanelAndSpectatorsStayDistinct() {
        ArPanelContentSurface.ContentPainter editor = NOP;
        ArPanelContentSurface.setEditorPainter(1, editor);
        Map<Integer, AtomicInteger> built = new HashMap<>();
        java.util.function.Function<Integer, ArPanelContentSurface.ContentPainter> factory = id -> {
            built.computeIfAbsent(id, k -> new AtomicInteger()).incrementAndGet();
            return newPainter(id);
        };

        // 面板 1：有交互屏 → 编辑器画笔 / panel 1: interaction screen → the editor painter
        assertSame(editor, ArPanelContentSurface.painterFor(1, true, factory));
        assertTrue(built.isEmpty(), "the focused panel never builds a spectator");

        // 面板 2 / 3：各自的旁观画笔，互不为同一实例、也不借用编辑器
        // Panels 2 / 3: one spectator each — distinct instances, never the editor's.
        var s2 = ArPanelContentSurface.painterFor(2, false, factory);
        var s3 = ArPanelContentSurface.painterFor(3, false, factory);
        assertNotSame(editor, s2);
        assertNotSame(s2, s3, "two graphs never resolve to one painter");
        assertEquals(1, built.get(2).get());
        assertEquals(1, built.get(3).get());

        // 同一面板逐帧复用同一个旁观画笔（缓存）/ the same panel reuses its spectator frame to frame
        assertSame(s2, ArPanelContentSurface.painterFor(2, false, factory));
        assertEquals(1, built.get(2).get());
        assertEquals(2, ArPanelContentSurface.spectatorCount());
    }

    @Test
    void handoffDropsTheDraftPainterWithoutAffectingAnotherPanel() {
        var first = ArPanelContentSurface.painterFor(1, false, distinctFactory());
        var other = ArPanelContentSurface.painterFor(2, false, distinctFactory());
        ArPanelContentSurface.discardSpectator(1);
        assertNotSame(first, ArPanelContentSurface.painterFor(1, false, distinctFactory()));
        assertSame(other, ArPanelContentSurface.painterFor(2, false, distinctFactory()));
        ArPanelContentSurface.setEditorPainter(1, NOP);
        assertEquals(1, ArPanelContentSurface.spectatorCount());
        assertSame(NOP, ArPanelContentSurface.painterFor(1, true, distinctFactory()));
    }

    @Test
    void unselectedPanelsReleaseSpectatorsAndLeaveScreenRegistrationsAlone() {
        ArPanelContentSurface.setEditorPainter(1, NOP);
        var s2 = ArPanelContentSurface.painterFor(2, false, distinctFactory());
        ArPanelContentSurface.painterFor(3, false, distinctFactory());

        // 同一帧换屏时，旧名单不得丢弃新屏登记。 / A stale selection cannot undo a new screen's registration.
        assertTrue(ArPanelContentSurface.reconcile(Set.of()).isEmpty());
        assertEquals(1, ArPanelContentSurface.editorPainterCount());
        assertEquals(0, ArPanelContentSurface.spectatorCount());
        assertNotSame(NOP, ArPanelContentSurface.painterFor(1, false, distinctFactory()),
            "a recycled entity id alone does not identify the focused editor");
        assertSame(NOP, ArPanelContentSurface.painterFor(1, true, distinctFactory()));

        // 面板 2 回来：是新画笔，不是离场前那个实例 / panel 2 returns: a fresh painter, not the old one
        var again = ArPanelContentSurface.painterFor(2, false, distinctFactory());
        assertNotSame(s2, again);
    }

    @Test
    void clearingByReferenceNeverDropsANewerRegistration() {
        var old = newPainter(1);
        var newer = newPainter(1);
        ArPanelContentSurface.setEditorPainter(4, old);
        ArPanelContentSurface.setEditorPainter(4, newer);
        // 旧屏晚到的清理不得清掉新屏的登记 / a late close of the old screen must not clear the new one
        ArPanelContentSurface.clearEditorPainter(4, old);
        assertEquals(1, ArPanelContentSurface.editorPainterCount());
        assertSame(newer, ArPanelContentSurface.painterFor(4, true, id -> NOP));
        // 自己清自己 / clearing itself works
        ArPanelContentSurface.clearEditorPainter(4, newer);
        assertEquals(0, ArPanelContentSurface.editorPainterCount());
    }

    @Test
    void leavingTheWorldDropsEveryRegistration() {
        ArPanelContentSurface.setEditorPainter(1, NOP);
        ArPanelContentSurface.painterFor(2, false, id -> NOP);
        ArPanelContentSurface.surfaceFor(1);
        ArPanelContentSurface.surfaceFor(2);
        ArPanelContentSurface.releaseAll(null);
        assertEquals(0, ArPanelContentSurface.editorPainterCount());
        assertEquals(0, ArPanelContentSurface.spectatorCount());
        assertEquals(0, ArPanelContentSurface.surfaceCount());
    }

    @Test
    void testPatternPainterIsRetired() throws Exception {
        // 批 0 测试图案（L/R、色阶、棋盘）不得再是任何面板的回落内容
        // The batch-0 test pattern (L/R, colour bars, checkerboard) must no longer be any
        // panel's fallback content.
        String src = Files.readString(SURFACE_SRC, StandardCharsets.UTF_8);
        assertFalse(src.contains("paintSpike"), "the spike painter is gone");
        assertFalse(src.contains("AR PANEL SPIKE"), "the spike pattern is gone");
        assertFalse(src.contains("setContentPainter("), "no process-wide single painter");
        assertTrue(src.contains("spectatorFactory"), "untracked panels resolve to the spectator");
    }
}
