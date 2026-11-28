package io.github.y15173334444.create_schematic_compute.client.editor;

import net.minecraft.client.Minecraft;

import java.nio.file.Path;

/**
 * 「文件」面板的动作面（功能面拆分落点守则：GraphEditor 不再长功能面，新动作进卫星件）——
 * 新建图 / 导入 / 导出 / 撤销 / 重做五按钮的真正行为都住这里。撤销/重做与
 * {@link GraphActionExecutor} 的 UNDO/REDO case 同口径（先提交焦点 EditBox 草稿）；
 * 新建图 = 确认弹窗 → 当前作用域全选 → 既有删除管线（逐 REMOVE_NODE op + 批量撤销组，
 * Ctrl+Z 可整批恢复，占用封装/软锁守卫照常生效）。
 *
 * <p>The "Files" panel's action face (feature-face split landing rule: GraphEditor grows no
 * new feature faces — new actions live in satellites) — the real behavior of the five
 * buttons (new graph / import / export / undo / redo). Undo/redo mirror the
 * {@link GraphActionExecutor} UNDO/REDO cases (commit the focused EditBox draft first);
 * new-graph = confirm popup → select all in the current scope → the existing delete
 * pipeline (per-node REMOVE_NODE ops inside one undo batch, so Ctrl+Z restores the batch;
 * occupied-encapsulation / soft-lock guards apply as usual).
 *
 * <p>plan：docs/sidebar-file-system-plan.md（§5 导入、§6 面板五按钮）。
 */
final class GraphFileActions {

    private final GraphEditor ed;

    GraphFileActions(GraphEditor ed) {
        this.ed = ed;
    }

    /** 撤销（与 UNDO 动作同口径：先提交焦点 EditBox 草稿，再走撤销栈）。
     *  Undo (the UNDO-action discipline: commit the focused EditBox draft, then the undo stack). */
    void undo() {
        ed.commitFocusedEditBox();
        ed.history.opUndo();
    }

    /** 重做（同上口径）。/ Redo (same discipline). */
    void redo() {
        ed.commitFocusedEditBox();
        ed.history.opRedo();
    }

    /** 新建图：弹确认窗（防误触清空整图）。/ New graph: open the confirm popup (guarding
     *  against accidentally wiping the graph). */
    void newGraph() {
        ed.popups.showNewGraphConfirm = true;
    }

    /** 新建图确认：当前作用域全选 → 既有删除管线。撤销栈记一个批量组，整批可恢复。
     *  New-graph confirm: select all in the current scope → the existing delete pipeline.
     *  The undo stack records one batch — the whole wipe is restorable. */
    void confirmNewGraph() {
        ed.popups.showNewGraphConfirm = false;
        var g = ed.getGraph();
        ed.selectedNodes.clear();
        ed.selectedNodes.addAll(g.nodes);
        ed.selectedNode = ed.selectedNodes.isEmpty() ? null : ed.selectedNodes.iterator().next();
        ed.sel.deleteSelectedNodes();        ed.saveFeedbackText = net.minecraft.client.resources.language.I18n
            .get("gui.create_schematic_compute.files_new_graph_done");
        ed.popups.importFeedbackUntil = System.currentTimeMillis() + 3000;
    }

    // ── 文件系统目录（graph 文件，plan §3）/ file-system directories (graph files, plan §3) ──

    /** 新格式图文件目录：{@code <gameDir>/create_schematic_compute/graphs}。
     *  The new-format graph file directory. */
    static Path graphsDir() {
        return Minecraft.getInstance().gameDirectory.toPath()
            .resolve("create_schematic_compute").resolve("graphs");
    }

    /** 旧版封装导出目录（已发布 1.2.x 形态，导入兼容扫描用）。
     *  The legacy encapsulation-export directory (released 1.2.x shape; scanned for
     *  import compatibility). */
    static Path legacyExportsDir() {
        return Minecraft.getInstance().gameDirectory.toPath()
            .resolve("create_schematic_compute").resolve("exports");
    }
}
