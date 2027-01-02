package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.editor.TutorialUi.Box;
import io.github.y15173334444.create_schematic_compute.client.editor.WireGeometry.Pt;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.*;
import static org.junit.jupiter.api.Assertions.*;

/** 按绘制坐标操作频率槽和示例快捷栏。两课都不需要玩家、世界或渲染窗口。
 *  Use the rendered hit boxes for both lessons without a player, world or game window. */
class TutorialFrequencyPanelTest {
    private static final List<NodeType> TYPES = List.of(REDSTONE_IN, REDSTONE_OUT);
    private static final Box SMALL = new TutorialUi.Layout(320, 240).canvas();
    private static final Box LARGE = new TutorialUi.Layout(854, 480).canvas();

    @BeforeAll
    static void bootstrap() {
        RedstoneTutorialTest.bootstrap();
    }

    private static Pt center(Box b) {
        return new Pt(b.x() + b.w() / 2f, b.y() + b.h() / 2f);
    }

    private static void inside(Box view, Box b) {
        assertTrue(view.has(b.x(), b.y()));
        assertTrue(view.has(b.right() - 1, b.bottom() - 1));
    }

    private static void click(TutorialFrequencyPanel panel, TutorialLesson lesson, Box b) {
        inside(panel.view, b);
        var p = center(b);
        panel.click(p.x(), p.y(), 0, lesson);
        panel.release(p.x(), p.y(), 0, lesson);
    }

    private static void empty(GraphNode node) {
        assertTrue(node.itemParams[0].isEmpty());
        assertTrue(node.itemParams[1].isEmpty());
    }

    private static void tuned(GraphNode node) {
        assertTrue(node.itemParams[0].is(Items.IRON_INGOT));
        assertTrue(node.itemParams[1].is(Items.GOLD_INGOT));
        for (var stack : node.itemParams) assertEquals(1, stack.getCount());
    }

    private static TutorialFrequencyPanel practice(TutorialLesson lesson, Box view) {
        var panel = new TutorialFrequencyPanel(null, lesson.course());
        panel.layout(view);
        lesson.advance();
        lesson.skipDemo();
        panel.sync(lesson);
        tuned(panel.node);
        lesson.advance();
        lesson.practice();
        panel.sync(lesson);
        assertEquals(PANEL_START, lesson.phase());
        assertFalse(panel.expanded);
        click(panel, lesson, panel.arrow());
        assertEquals(PANEL_PRACTICE, lesson.phase());
        empty(panel.node);
        return panel;
    }

    private static void put(TutorialFrequencyPanel panel, TutorialLesson lesson, int slot, int item) {
        click(panel, lesson, panel.slot(slot));
        assertEquals(slot, panel.editState().freqSlotSelected);
        assertEquals(center(panel.choice(slot)), panel.attention());
        click(panel, lesson, panel.choice(item));
        assertEquals(-1, panel.editState().freqSlotSelected);
    }

    @Test
    void demoOpensEachSlotThenShowsTheItemAndReplaysEvenWithoutAnInterveningFrame() {
        for (var type : TYPES) {
            var lesson = new TutorialLesson(TutorialRegistry.builtIn(type));
            var panel = new TutorialFrequencyPanel(null, lesson.course());
            panel.layout(SMALL);
            assertTrue(panel.sync(lesson).isIsolatedPreview());
            assertEquals(type, panel.node.type);
            click(panel, lesson, panel.arrow());
            long quarter = TutorialLesson.DEMO_MS / 4;
            for (int i = 0; i < 2; i++) {
                assertEquals(PANEL_DEMO, lesson.phase());
                assertEquals(center(panel.slot(i)), panel.attention());
                lesson.tick(quarter * 2);
                panel.sync(lesson);
                assertEquals(i, panel.editState().freqSlotSelected);
                assertEquals(center(panel.choice(i)), panel.attention());
                click(panel, lesson, panel.choice(1 - i));
                assertTrue(panel.node.itemParams[i].isEmpty());
                lesson.tick(quarter);
                panel.sync(lesson);
                assertEquals(-1, panel.editState().freqSlotSelected);
                assertTrue(panel.node.itemParams[i].is(i == 0 ? Items.IRON_INGOT : Items.GOLD_INGOT));
                lesson.tick(quarter);
                panel.sync(lesson);
            }
            assertEquals(PANEL_RESULT, lesson.phase());
            tuned(panel.node);
            lesson.replay();
            lesson.tick(quarter * 6);
            panel.sync(lesson);
            assertTrue(panel.node.itemParams[0].is(Items.IRON_INGOT));
            assertEquals(1, panel.editState().freqSlotSelected);
            lesson.skipDemo();
            lesson.replay();
            panel.sync(lesson);
            empty(panel.node);
            assertEquals(-1, panel.editState().freqSlotSelected);
            lesson.skipDemo();
            panel.sync(lesson);
            tuned(panel.node);
        }
    }

    @Test
    void eitherSlotMayBeFirstAndEmptyCellsUndoAPreviousChoice() {
        for (var type : TYPES) for (var view : List.of(SMALL, LARGE)) for (int first : List.of(0, 1)) {
            var lesson = new TutorialLesson(TutorialRegistry.builtIn(type));
            var panel = practice(lesson, view);
            put(panel, lesson, first, first);
            assertEquals(PANEL_PRACTICE, lesson.phase());
            assertEquals(1 - first, lesson.panelStep());
            put(panel, lesson, first, 8);
            empty(panel.node);
            assertEquals(0, lesson.panelStep());
            put(panel, lesson, first, first);
            put(panel, lesson, 1 - first, 1 - first);
            assertEquals(PANEL_PASSED, lesson.phase());
            tuned(panel.node);
        }
    }

    @Test
    void reversedPairAndChangesToAnAlreadyCorrectSlotAreCheckedAsAPair() {
        for (var type : TYPES) {
            var lesson = new TutorialLesson(TutorialRegistry.builtIn(type));
            var panel = practice(lesson, SMALL);
            put(panel, lesson, 0, 0);
            put(panel, lesson, 0, 1);
            put(panel, lesson, 1, 0);
            assertTrue(panel.node.itemParams[0].is(Items.GOLD_INGOT));
            assertTrue(panel.node.itemParams[1].is(Items.IRON_INGOT));
            assertEquals(TutorialUi.PREFIX + "line.frequency.reversed", lesson.lineKey());
            assertEquals(TutorialMotion.RETRY, lesson.motion());
            put(panel, lesson, 1, 1);
            assertEquals(PANEL_PRACTICE, lesson.phase());
            assertEquals(0, lesson.panelStep());
            put(panel, lesson, 0, 0);
            assertEquals(PANEL_PASSED, lesson.phase());
            tuned(panel.node);
        }
    }

    @Test
    void gapsDragOutAndCancelledPressesNeverPickAnItem() {
        for (var type : TYPES) {
            var lesson = new TutorialLesson(TutorialRegistry.builtIn(type));
            var panel = practice(lesson, SMALL);
            int cue = lesson.cue();
            click(panel, lesson, panel.choice(0));
            var left = panel.slot(0);
            click(panel, lesson, new Box(left.right(), left.y(), 1, left.h()));
            assertEquals(-1, panel.editState().freqSlotSelected);
            click(panel, lesson, left);
            var cell = panel.choice(0);
            click(panel, lesson, new Box(cell.right(), cell.y(), 1, cell.h()));
            click(panel, lesson, left);
            var iron = center(cell);
            var gold = center(panel.choice(1));
            panel.click(iron.x(), iron.y(), 0, lesson);
            assertTrue(panel.dragging());
            panel.drag(gold.x(), gold.y(), 0, gold.x() - iron.x(), 0);
            panel.release(gold.x(), gold.y(), 0, lesson);
            assertFalse(panel.dragging());
            panel.click(iron.x(), iron.y(), 0, lesson);
            panel.cancel();
            panel.release(iron.x(), iron.y(), 0, lesson);
            assertEquals(-1, panel.editState().freqSlotSelected);
            assertEquals(cue, lesson.cue());
            empty(panel.node);
        }
    }

    @Test
    void slotsAndAllNineChoicesStayReachableAfterZoomPanAndResize() {
        for (var type : TYPES) {
            var lesson = new TutorialLesson(TutorialRegistry.builtIn(type));
            var panel = practice(lesson, SMALL);
            for (int direction : List.of(1, -1)) {
                panel.zoom(90, 120, 20 * direction, false);
                panel.click(1, 22, 0, lesson);
                panel.drag(1, 22, 0, 500 * direction, 500 * direction);
                panel.release(1, 22, 0, lesson);
                for (int i = 0; i < 2; i++) {
                    assertEquals(panel.box(4 + 24 * i, panel.editTop() + 8, 20, 20), panel.slot(i));
                    inside(SMALL, panel.slot(i));
                }
                click(panel, lesson, panel.slot(1));
                assertTrue(panel.slot(0).bottom() < panel.choice(0).y());
                for (int i = 0; i < 9; i++) inside(SMALL, panel.choice(i));
                panel.cancel();
            }
            click(panel, lesson, panel.slot(0));
            var p = center(panel.choice(0));
            panel.click(p.x(), p.y(), 0, lesson);
            panel.layout(LARGE);
            panel.release(p.x(), p.y(), 0, lesson);
            empty(panel.node);
            put(panel, lesson, 0, 0);
            put(panel, lesson, 1, 1);
            assertEquals(PANEL_PASSED, lesson.phase());
        }
    }

    @Test
    void skippingAnUnfinishedSetupUsesIndependentTunedWiringSlots() {
        for (var type : TYPES) {
            var lesson = new TutorialLesson(TutorialRegistry.builtIn(type));
            var canvas = new TutorialCanvas(null, lesson.course());
            canvas.layout(SMALL.x(), SMALL.y(), SMALL.w(), SMALL.h());
            lesson.advance();
            lesson.skipDemo();
            lesson.advance();
            lesson.practice();
            lesson.expandPanel();
            var draft = canvas.preview(lesson).nodes.getFirst();
            empty(draft);
            for (int i = 0; i < 2; i++) {
                var p = canvas.attention(lesson, 0, 0, false);
                canvas.click(p.x(), p.y(), 0, lesson);
                canvas.release(p.x(), p.y(), 0, lesson);
            }
            assertEquals(PANEL_PRACTICE, lesson.phase());
            assertTrue(draft.itemParams[0].is(Items.IRON_INGOT));
            lesson.skipPanel();
            var wiring = canvas.preview(lesson);
            var target = wiring.findNode(wiring.firstNodeIdOfType(type));
            assertTrue(wiring.isIsolatedPreview());
            assertEquals(INTRO, lesson.phase());
            tuned(target);
            assertNotSame(draft.itemParams[0], target.itemParams[0]);
            assertTrue(draft.itemParams[1].isEmpty());
        }
    }
}
