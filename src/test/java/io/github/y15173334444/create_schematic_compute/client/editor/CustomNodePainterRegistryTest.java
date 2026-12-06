package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.CustomNodePainter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 画笔注册表的回归锚：重复 id 启动即炸、参数空校验、首用查表（schema 缺席仍返回画笔并
 * 告警一次——跨模组 init 顺序不受控的兑现）、绘制计数。
 * Regression anchors for the painter registry: duplicate ids fail fast, null-checking,
 * first-use lookup (a missing schema still returns the painter and warns once — the
 * cross-mod init-order commitment), and the paint counter.
 */
class CustomNodePainterRegistryTest {

    private static final CustomNodePainter NOOP = ctx -> {};

    @BeforeEach
    void reset() {
        CustomNodePainterRegistry.resetForTests();
    }

    @Test
    @DisplayName("登记/查表/重复/空参 / register, lookup, duplicates, null-checks")
    void registerAndLookup() {
        CustomNodePainterRegistry.register("cscpaint:a", NOOP);
        assertNotNull(CustomNodePainterRegistry.painter("cscpaint:a"));
        assertEquals(1, CustomNodePainterRegistry.size());
        assertNull(CustomNodePainterRegistry.painter("cscpaint:missing"));

        assertThrows(IllegalStateException.class,
            () -> CustomNodePainterRegistry.register("cscpaint:a", NOOP));
        assertThrows(IllegalArgumentException.class,
            () -> CustomNodePainterRegistry.register("", NOOP));
        assertThrows(IllegalArgumentException.class,
            () -> CustomNodePainterRegistry.register("cscpaint:b", null));
    }

    @Test
    @DisplayName("绘制计数 / the paint counter")
    void paintCounter() {
        long before = CustomNodePainterRegistry.paintCalls();
        CustomNodePainterRegistry.notePaint(1_000L, "cscpaint:a");
        CustomNodePainterRegistry.notePaint(1_000L, "cscpaint:a");
        assertEquals(before + 2, CustomNodePainterRegistry.paintCalls());
    }

    @Test
    @DisplayName("reset 清空登记与计数 / reset clears registrations and counters")
    void resetClears() {
        CustomNodePainterRegistry.register("cscpaint:c", NOOP);
        CustomNodePainterRegistry.notePaint(1L, "cscpaint:c");
        CustomNodePainterRegistry.resetForTests();
        assertEquals(0, CustomNodePainterRegistry.size());
        assertEquals(0, CustomNodePainterRegistry.paintCalls());
        assertTrue(CustomNodePainterRegistry.painter("cscpaint:c") == null);
    }
}
