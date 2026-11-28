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
 * confirmNewGraph = 当前作用域全选 → 既有删除管线（图清空 + 连线剪除 + 一个批量撤销组）；
 * 撤销/重做空栈安全。子视图导航（主视图/导入/导出/新建确认）住 GraphSidebar（渲染期才碰
 * Minecraft），本面不覆盖——面板点击/键盘的矩形单源由编译与实机回归兜底。
 * 撤销恢复本身（REMOVE_NODE 快照重建）由 UndoRestoreNodeDataTest 面覆盖——无头环境下
 * {@code saveNodeNbt} 拿不到 level，快照为空，恢复断言不在本面重复。
 *
 * <p>Behavioral anchors for the Files-panel action face (headless, the
 * GraphActionExecutorTest stub shape): confirmNewGraph = select all in scope → the
 * existing delete pipeline (graph emptied + wires pruned + one undo batch); undo/redo are
 * safe on empty stacks. The sub-view navigation (main/import/export/new-graph confirm)
 * lives in GraphSidebar (which touches Minecraft at render time) and is not covered here —
 * the panel's click/key single-source rects are backed by compilation and the in-game
 * regression pass. Undo restoration itself is covered by UndoRestoreNodeDataTest —
 * headless {@code saveNodeNbt} has no level and empty snapshots, so it is not re-asserted.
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
    @DisplayName("confirmNewGraph：当前作用域清空入一个撤销批 / confirmNewGraph wipes the scope into one undo batch")
    void confirmWipesScopeIntoOneBatch() {
        var ed = editor();
        seed(ed.getGraph());
        ed.selectedNodes.addAll(ed.getGraph().nodes);
        ed.files.confirmNewGraph();
        assertTrue(ed.getGraph().nodes.isEmpty(), "all nodes removed via the delete pipeline");
        assertTrue(ed.getGraph().connections.isEmpty(), "wires pruned with their nodes");
        assertTrue(ed.selectedNodes.isEmpty());
        assertEquals(1, ed.history.undoDepth(), "the wipe is one undo batch");
    }

    @Test
    @DisplayName("空作用域确认不炸、不产撤销批 / confirming an empty scope is a no-op with no batch")
    void confirmEmptyScopeNoop() {
        var ed = editor();
        ed.selectedNodes.addAll(ed.getGraph().nodes);
        ed.files.confirmNewGraph();
        assertTrue(ed.getGraph().nodes.isEmpty());
        assertEquals(0, ed.history.undoDepth(), "nothing to delete, nothing recorded");
    }

    @Test
    @DisplayName("撤销/重做：空栈安全、与执行器同口径提交焦点草稿 / undo/redo: safe on empty stacks")
    void undoRedoSafeOnEmptyStacks() {
        var ed = editor();
        assertDoesNotThrow(() -> ed.files.undo());
        assertDoesNotThrow(() -> ed.files.redo());
    }
}
