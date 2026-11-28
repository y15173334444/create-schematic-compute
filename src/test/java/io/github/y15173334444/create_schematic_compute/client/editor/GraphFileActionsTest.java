package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 「文件」面板动作面的行为锚（无头，沿 GraphActionExecutorTest 的 Stub 范式）：
 * 新建图 = 确认弹窗 → 当前作用域全选 → 既有删除管线（图清空 + 连线剪除 + 一个批量撤销组）；
 * 确认弹窗键盘 Enter=确认 / Esc=取消、点击确认钮 / 点外取消的矩形单源命中。
 * 撤销恢复本身（REMOVE_NODE 快照重建）由 UndoRestoreNodeDataTest 面覆盖——无头环境下
 * {@code saveNodeNbt} 拿不到 level，快照为空，恢复断言不在本面重复。
 *
 * <p>Behavioral anchors for the Files-panel action face (headless, the GraphActionExecutorTest
 * stub shape): new graph = confirm popup → select all in scope → the existing delete
 * pipeline (graph emptied + wires pruned + one undo batch); confirm-popup keys (Enter =
 * confirm / Esc = cancel) and the single-source rect hits (confirm button / outside
 * cancel). Undo restoration itself (REMOVE_NODE snapshot rebuild) is covered by
 * UndoRestoreNodeDataTest — headless {@code saveNodeNbt} has no level and empty snapshots,
 * so restoration is not re-asserted here.
 */
@DisplayName("GraphFileActions：文件面板动作面 / GraphFileActions: the Files-panel action face")
class GraphFileActionsTest {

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

    private static void seed(NodeGraph g) {
        GraphNode a = g.addNode(NodeType.CONST, 0, 0);
        GraphNode b = g.addNode(NodeType.MUSIC, 100, 0);
        g.addNode(NodeType.AMP, 200, 0);
        assertTrue(g.addConnection(a.id, 0, b.id, 0));
    }

    @Test
    @DisplayName("newGraph 只开确认弹窗；confirmNewGraph 清空当前作用域并入一个撤销批 / newGraph opens the popup; confirmNewGraph wipes the scope into one undo batch")
    void newGraphOpensConfirmAndConfirmWipes() {
        var ed = editor();
        seed(ed.getGraph());
        ed.files.newGraph();
        assertTrue(ed.popups.showNewGraphConfirm, "newGraph opens the confirm popup");

        ed.selectedNodes.addAll(ed.getGraph().nodes);
        ed.files.confirmNewGraph();
        assertFalse(ed.popups.showNewGraphConfirm, "confirm closes the popup");
        assertTrue(ed.getGraph().nodes.isEmpty(), "all nodes removed via the delete pipeline");
        assertTrue(ed.getGraph().connections.isEmpty(), "wires pruned with their nodes");
        assertTrue(ed.selectedNodes.isEmpty());
        assertEquals(1, ed.history.undoDepth(), "the wipe is one undo batch");
    }

    @Test
    @DisplayName("确认弹窗键盘：Enter 确认执行、Esc 仅关闭 / popup keys: Enter executes, Esc closes only")
    void confirmPopupKeys() {
        var ed = editor();
        seed(ed.getGraph());
        ed.files.newGraph();
        assertTrue(ed.popups.newGraphConfirmKey(256), "Esc consumed");
        assertFalse(ed.popups.showNewGraphConfirm);
        assertFalse(ed.getGraph().nodes.isEmpty(), "Esc does not wipe");

        ed.popups.showNewGraphConfirm = true;
        assertTrue(ed.popups.newGraphConfirmKey(257), "Enter consumed");
        assertTrue(ed.getGraph().nodes.isEmpty(), "Enter wipes via confirmNewGraph");
    }

    @Test
    @DisplayName("确认弹窗点击：确认钮执行、点外取消（矩形单源命中）/ popup clicks: confirm button executes, outside cancels (single-source rect)")
    void confirmPopupClicks() {
        var ed = editor();
        seed(ed.getGraph());
        ed.files.newGraph();
        // 800×600 弹窗 w=240 h=92 → cx=280 cy=254；确认钮 cx+8..cx+68 × cy+66..cy+84。
        // 800×600 popup w=240 h=92 → cx=280 cy=254; confirm button cx+8..cx+68 × cy+66..cy+84.
        assertTrue(ed.popups.tryNewGraphConfirmClick(300, 254 + 92 - 26 + 8, 0), "confirm hit consumed");
        assertTrue(ed.getGraph().nodes.isEmpty(), "confirm button wipes");
        assertFalse(ed.popups.showNewGraphConfirm);

        seed(ed.getGraph());
        ed.files.newGraph();
        assertTrue(ed.popups.tryNewGraphConfirmClick(100, 100, 0), "outside click consumed");
        assertFalse(ed.popups.showNewGraphConfirm, "outside click cancels");
        assertFalse(ed.getGraph().nodes.isEmpty(), "outside click does not wipe");
    }

    @Test
    @DisplayName("撤销/重做按钮：空栈安全、与执行器同口径提交焦点草稿 / undo/redo buttons: safe on empty stacks")
    void undoRedoSafeOnEmptyStacks() {
        var ed = editor();
        assertDoesNotThrow(() -> ed.files.undo());
        assertDoesNotThrow(() -> ed.files.redo());
    }
}
