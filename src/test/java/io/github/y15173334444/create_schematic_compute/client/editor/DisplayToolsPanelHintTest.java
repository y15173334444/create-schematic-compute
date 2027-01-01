package io.github.y15173334444.create_schematic_compute.client.editor;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Set;
import java.util.function.IntPredicate;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 显示器工具面板「选中元素」标题行回归：提示每帧只画一条、留在小标题行里。
 * 旧实现把「无选中 / 队友占用」画在 selectedY + HEADER_H + 6，被后画的缩放行与置灰罩盖住。
 * 纯 JUnit、无头：只测文案键、可用性与落点几何，不构造 GuiGraphics。
 * Regression for the monitor tools panel's Selected-element heading: it paints one line per
 * frame and keeps it in the title row. The old code drew none/locked at
 * selectedY + HEADER_H + 6, under the scale row and the grey wash painted afterwards.
 * Pure headless JUnit: text key, enabled state and landing geometry only — no GuiGraphics.
 */
class DisplayToolsPanelHintTest {
    /** 原版字体行高（Font.FONT_HEIGHT）。 / The vanilla font line height (Font.FONT_HEIGHT). */
    private static final int FONT_LINE_H = 9;
    /** 「尚未回显」哨兵：shownId 的初值与旁观缺省都是负数。
     *  The nothing-echoed-yet sentinels: shownId starts negative and spectators default to -1. */
    private static final int[] NO_SELECTION = {Integer.MIN_VALUE, -1};

    /** 会记数的查锁探针。 / A lock probe that counts how many times it is asked. */
    private static final class Probe implements IntPredicate {
        final boolean locked;
        int queries;

        Probe(boolean locked) {
            this.locked = locked;
        }

        @Override
        public boolean test(int id) {
            queries++;
            return locked;
        }
    }

    @Test
    @DisplayName("no selection shows selected_none / 无选中显示 selected_none")
    void noSelectionShowsNone() {
        for (int id : NO_SELECTION) {
            Probe probe = new Probe(true);
            DisplayToolsPanel.SelectionHint hint = DisplayToolsPanel.SelectionHint.of(id, probe);
            assertEquals(DisplayToolsPanel.SelectionHint.NONE, hint, "id " + id + " → none");
            assertEquals("selected_none", hint.key, "reuses the existing translation / 沿用翻译");
            assertFalse(hint.enabled, "rows stay disabled / 两行保持置灰");
            assertEquals(0, probe.queries, "a negative id never asks the lock / 负 id 不查锁");
        }
    }

    @Test
    @DisplayName("teammate holding shows selected_locked / 队友占用显示 selected_locked")
    void lockedSelectionShowsLocked() {
        Probe probe = new Probe(true);
        DisplayToolsPanel.SelectionHint hint = DisplayToolsPanel.SelectionHint.of(7, probe);
        assertEquals(DisplayToolsPanel.SelectionHint.LOCKED, hint);
        assertEquals("selected_locked", hint.key, "reuses the existing translation / 沿用翻译");
        assertFalse(hint.enabled, "rows stay disabled / 两行保持置灰");
        assertEquals(1, probe.queries, "a real id asks the lock exactly once / 正 id 恰查一次锁");
    }

    @Test
    @DisplayName("free selection shows selected_element / 正常显示 selected_element")
    void freeSelectionShowsElement() {
        Probe probe = new Probe(false);
        DisplayToolsPanel.SelectionHint hint = DisplayToolsPanel.SelectionHint.of(0, probe);
        assertEquals(DisplayToolsPanel.SelectionHint.ELEMENT, hint);
        assertEquals("selected_element", hint.key, "reuses the existing translation / 沿用翻译");
        assertTrue(hint.enabled, "rows are usable / 两行可用");
    }

    @Test
    @DisplayName("disabled state matches the heading / 禁用与标题一致")
    void enabledFollowsTheHeading() {
        // 只有「正常」一态可用：置灰跟着标题走，不再另算一遍锁。
        // Only the element state is usable: the grey wash follows the heading instead of
        // asking the lock a second time.
        for (DisplayToolsPanel.SelectionHint hint : DisplayToolsPanel.SelectionHint.values()) {
            assertEquals(hint == DisplayToolsPanel.SelectionHint.ELEMENT, hint.enabled, hint.name());
        }
        assertEquals(Set.of("selected_none", "selected_locked", "selected_element"),
            Arrays.stream(DisplayToolsPanel.SelectionHint.values())
                .map(h -> h.key).collect(Collectors.toSet()),
            "the three existing lang keys, nothing new / 只有现有三个翻译键，不新造");
    }

    @Test
    @DisplayName("hint stays in the title row, above the control area / 提示留在标题行、不进控件区域")
    void hintStaysAboveControls() {
        // 控件区从 selectedY + HEADER_H 起（缩放行与置灰罩的起点）；提示行底必须在其之上。
        // The control area starts at selectedY + HEADER_H (scale row and grey wash); the
        // hint's bottom must stay above it.
        for (int selectedY : new int[]{-40, 0, 37, 100_000}) {
            int top = DisplayToolsPanel.selectionHintY(selectedY);
            assertEquals(selectedY + 4, top, "reuses the title row / 复用原标题行");
            assertTrue(top + FONT_LINE_H <= selectedY + DisplayToolsPanel.HEADER_H,
                "hint bottom " + (top + FONT_LINE_H) + " must not reach the control area at "
                    + (selectedY + DisplayToolsPanel.HEADER_H) + " / 提示行底不得进控件区");
        }
    }
}
