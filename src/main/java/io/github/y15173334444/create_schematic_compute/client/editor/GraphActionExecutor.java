package io.github.y15173334444.create_schematic_compute.client.editor;

/** 动作执行器 — {@link EditorKeys.Action} 到行为的唯一映射（功能面拆分刀 4）。
 *  鼠标步（原 dispatchActionByMouse 链）与键序步（原 tryKeySequenceActions 链）共用
 *  动作体；两路语义差异收在 {@code keyStep} 标志与坐标来源里，不再复制动作实现：
 *  键序步触发即消费（悬空 / 前置不满足也吞键），鼠标步按「是否真干了事」返回，
 *  让后续点击管线自行续走。**新动作只加这里。**
 *  Action executor — the one mapping from {@link EditorKeys.Action} to behavior
 *  (feature-face split cut 4). The mouse step (former dispatchActionByMouse chain) and
 *  the key-sequence step (former tryKeySequenceActions chain) share one action body;
 *  their semantic differences live in the {@code keyStep} flag and the coordinate source:
 *  key steps consume on trigger (even with failed preconditions), mouse steps report
 *  whether anything actually happened so the click pipeline may continue.
 *  **New actions get added here only.**
 */
final class GraphActionExecutor {

    private final GraphEditor ed;

    GraphActionExecutor(GraphEditor ed) {
        this.ed = ed;
    }

    /** 执行一个动作。 / Execute one action.
     *  @param a       动作 / the action
     *  @param mx      鼠标步 = 点击坐标；键序步 = 光标最后位置 / mouse step: click coords; key step: last cursor pos
     *  @param my      同上 / as above
     *  @param keyStep true = 键序步（触发即消费）；false = 鼠标步（按实际效果返回）
     *                / true = key-sequence step (consumes on trigger); false = mouse step
     *                (reports the actual outcome)
     *  @return 是否消费或处理 / consumed or handled */
    boolean execute(EditorKeys.Action a, double mx, double my, boolean keyStep) {
        boolean handled = switch (a) {
            case CONTEXT_MENU -> {
                ed.menuX = (float) mx; ed.menuY = (float) my;
                ed.showMenu = true;
                ed.renderer.resetMenuSearch();
                // 键序步吞掉开菜单键的字符输入，防搜索框吃到首字符（如 D 开菜单 → "d"）。
                // Key steps swallow the opening key's character so the search box never
                // sees it (D opens the menu without landing "d" in the search field).
                if (keyStep) ed.menuOpenedByKey = true;
                yield true;
            }
            case DELETE_NODE -> ed.sel.deleteHoveredNode(mx, my);
            case DELETE_WIRE -> ed.sel.deleteHoveredWire(mx, my);
            case DELETE_SELECTED -> {
                if (ed.selectedNodes.isEmpty()) yield false;
                ed.sel.deleteSelectedNodes();
                yield true;
            }
            case DUPLICATE -> ed.sel.duplicateSelection();
            case UNDO -> { ed.commitFocusedEditBox(); ed.history.opUndo(); yield true; }
            case REDO -> { ed.commitFocusedEditBox(); ed.history.opRedo(); yield true; }
            case RESET_VIEW -> { ed.viewBookmarks.startTransition(0, 0, 1f); yield true; }
            case SAVE_BOOKMARK -> { ed.viewBookmarks.beginKeybindDraft(); yield true; }
            case BOX_SELECT -> {
                // 框选只属于键序步（按住键 = tabHeld）；鼠标步不认此动作。
                // BOX_SELECT belongs to the key step only (holding the key arms tabHeld);
                // the mouse step never handles it.
                if (keyStep) { ed.tabHeld = true; yield true; }
                yield false;
            }
            default -> false;
        };
        // 键序步：触发即消费（悬空 / 前置不满足也归引擎）。
        // Key step: consumed on trigger (a failed precondition still belongs to the engine).
        return keyStep || handled;
    }
}
