package io.github.y15173334444.create_schematic_compute.client.renderer;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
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
    void panelsNeverShareASamplingSlot() {
        assertNotEquals(ArPanelContentSurface.textureLocation(7), ArPanelContentSurface.textureLocation(8));
        assertNotEquals(ArPanelContentSurface.textureLocation(7), ArPanelContentSurface.textureLocation(7 + 1));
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
        assertSame(editor, ArPanelContentSurface.painterFor(1, factory));
        assertTrue(built.isEmpty(), "the focused panel never builds a spectator");

        // 面板 2 / 3：各自的旁观画笔，互不为同一实例、也不借用编辑器
        // Panels 2 / 3: one spectator each — distinct instances, never the editor's.
        var s2 = ArPanelContentSurface.painterFor(2, factory);
        var s3 = ArPanelContentSurface.painterFor(3, factory);
        assertNotSame(editor, s2);
        assertNotSame(s2, s3, "two graphs never resolve to one painter");
        assertEquals(1, built.get(2).get());
        assertEquals(1, built.get(3).get());

        // 同一面板逐帧复用同一个旁观画笔（缓存）/ the same panel reuses its spectator frame to frame
        assertSame(s2, ArPanelContentSurface.painterFor(2, factory));
        assertEquals(1, built.get(2).get());
        assertEquals(2, ArPanelContentSurface.spectatorCount());
    }

    @Test
    void leavingPanelReleasesItsPaintersAndRegistration() {
        ArPanelContentSurface.setEditorPainter(1, NOP);
        var s2 = ArPanelContentSurface.painterFor(2, distinctFactory());
        ArPanelContentSurface.painterFor(3, distinctFactory());

        // 只剩面板 1 在场：2 / 3 的旁观画笔与编辑器登记一并撤销
        // Only panel 1 stays: the spectators and the registration of 2 / 3 are dropped.
        List<Integer> stale = ArPanelContentSurface.reconcile(Set.of(1));
        assertTrue(stale.isEmpty(), "no GL surfaces exist headless");
        assertEquals(1, ArPanelContentSurface.editorPainterCount());
        assertEquals(0, ArPanelContentSurface.spectatorCount());

        // 面板 2 回来：是新画笔，不是离场前那个实例 / panel 2 returns: a fresh painter, not the old one
        var again = ArPanelContentSurface.painterFor(2, distinctFactory());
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
        assertSame(newer, ArPanelContentSurface.painterFor(4, id -> NOP));
        // 自己清自己 / clearing itself works
        ArPanelContentSurface.clearEditorPainter(4, newer);
        assertEquals(0, ArPanelContentSurface.editorPainterCount());
    }

    @Test
    void leavingTheWorldDropsEveryRegistration() {
        ArPanelContentSurface.setEditorPainter(1, NOP);
        ArPanelContentSurface.painterFor(2, id -> NOP);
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
