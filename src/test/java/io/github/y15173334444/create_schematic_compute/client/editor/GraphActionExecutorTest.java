package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 动作执行器的双路语义锚：键序步触发即消费，鼠标步按实际效果放行；
 * BOX_SELECT 只归键序步；CONTEXT_MENU 的字符吞掉只在键序步。
 * Two-path semantics anchor for the action executor: key steps consume on trigger,
 * mouse steps report the actual outcome; BOX_SELECT is key-step only; the
 * CONTEXT_MENU character swallow happens on key steps only.
 */
class GraphActionExecutorTest {

    private static final class StubScreen extends Screen {
        StubScreen() { super(Component.literal("t")); }
        void size(int w, int h) { this.width = w; this.height = h; }
        @Override public void render(GuiGraphics g, int mx, int my, float pt) {}
    }

    private static final class StubHost implements GraphEditor.Host {
        final NodeGraph graph;
        final Screen screen;
        StubHost(NodeGraph g, Screen s) { graph = g; screen = s; }
        @Override public NodeGraph getGraph() { return graph; }
        @Override public void saveGraph() {}
        @Override public void toggleRunning(boolean start) {}
        @Override public boolean isRunning() { return false; }
        @Override public Screen asScreen() { return screen; }
    }

    private static GraphEditor editor() {
        var screen = new StubScreen();
        screen.size(800, 600);
        return new GraphEditor(new StubHost(new NodeGraph(), screen), screen);
    }

    @Test
    void keyStepConsumesEvenWhenNothingHappened() {
        var ed = editor();
        assertTrue(ed.actions.execute(EditorKeys.Action.DELETE_SELECTED, 0, 0, true),
            "empty selection, key step: still consumed");
        assertFalse(ed.actions.execute(EditorKeys.Action.DELETE_SELECTED, 0, 0, false),
            "empty selection, mouse step: pipeline continues");
    }

    @Test
    void boxSelectIsKeyStepOnly() {
        var ed = editor();
        assertTrue(ed.actions.execute(EditorKeys.Action.BOX_SELECT, 0, 0, true));
        assertTrue(ed.tabHeld, "holding the box-select key arms tabHeld");
        ed.tabHeld = false;
        assertFalse(ed.actions.execute(EditorKeys.Action.BOX_SELECT, 0, 0, false));
        assertFalse(ed.tabHeld, "mouse step never arms tabHeld");
    }

    @Test
    void contextMenuOpensAtCoordsAndSwallowsOnlyForKeySteps() {
        var ed = editor();
        assertTrue(ed.actions.execute(EditorKeys.Action.CONTEXT_MENU, 12, 34, false));
        assertTrue(ed.showMenu);
        assertEquals(12f, ed.menuX);
        assertEquals(34f, ed.menuY);
        assertFalse(ed.menuOpenedByKey, "mouse step does not swallow characters");

        ed.showMenu = false; ed.menuOpenedByKey = false;
        assertTrue(ed.actions.execute(EditorKeys.Action.CONTEXT_MENU, 1, 2, true));
        assertTrue(ed.menuOpenedByKey, "key step swallows the opening key's character");
    }
}
