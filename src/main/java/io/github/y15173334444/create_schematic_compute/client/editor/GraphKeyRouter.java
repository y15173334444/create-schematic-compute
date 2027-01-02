package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;

/** 键盘/手柄路由 — keyPressed/keyReleased/charTyped 与键序、键位捕获、手柄轮询的
 *  完整路由面（功能面拆分刀 5，行为逐字搬迁）。动作语义在 {@link GraphActionExecutor}；
 *  弹窗键（exportDialogKey 等）暂经 ed.* 转发，随刀 6 迁 GraphPopups。
 *  Key / gamepad routing — the full routing face of keyPressed/keyReleased/charTyped,
 *  key sequences, key-binding capture and the gamepad poll (feature-face split cut 5,
 *  verbatim move). Action semantics live in {@link GraphActionExecutor}; dialog keys
 *  (exportDialogKey etc.) forward through ed.* for now and move with cut 6 to GraphPopups.
 */
final class GraphKeyRouter {

    private final GraphEditor ed;

    GraphKeyRouter(GraphEditor ed) {
        this.ed = ed;
    }

    /** KEYBOARD / GAMEPAD_BUTTON 绑定提交（键盘捕获与手柄轮询共用）：写本地 params[0] 并发
     *  SET_KEY_BINDING。手柄捕获路径此前只写本地值、从不发 op —— 绑定上传失败（问题：
     *  节点编辑区输入数据时上传失败）。itemStack 传 null：SET_KEY_BINDING 不读它。
     *  Key-binding commit shared by the keyboard capture and the gamepad poll: writes local
     *  params[0] and emits SET_KEY_BINDING. The gamepad path used to write the local value
     *  only, never emitting an op — the binding never uploaded (issue: edit-panel input
     *  upload fails). itemStack is null: SET_KEY_BINDING never reads it. */
    void commitKeyBinding(io.github.y15173334444.create_schematic_compute.graph.GraphNode en, int idx) {
        if (en == null || en.params.length == 0) return;
        var oldIdx = (int) en.params[0]; // save for undo
        en.params[0] = idx;
        var kbOp = new io.github.y15173334444.create_schematic_compute.graph.GraphOp(
            io.github.y15173334444.create_schematic_compute.graph.OpType.SET_KEY_BINDING,
            ed.host.getBlockPos(), ed.ownerNodeId(), en.id, 0, null, 0f, 0f,
            0, 0, 0, 0, 0, 0f, null, 0, 0, 0, 0, null, idx, 0, 0,
            null, 0L, ed.host.getPlayerUUID());
        ed.sendOp(kbOp); ed.recordOp(kbOp, 0, 0, oldIdx, null);
    }

    /** 6f 后半拆出：原 renderBg 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f 后半）。
     *  6f second-half extraction: a verbatim inline block of the former renderBg. */
void pollGamepadBindings() {
        if (ed.nodeEditStatesById.isEmpty()) return;
        var gamepadNodes = new java.util.ArrayList<io.github.y15173334444.create_schematic_compute.graph.GraphNode>();
        for (var en : ed.getGraph().nodes) {
            var es = ed.nodeEditStatesById.get(en.id);
            if (es != null && es.listeningForKey && en.type == NodeType.GAMEPAD_BUTTON)
                gamepadNodes.add(en);
        }
        if (!gamepadNodes.isEmpty()) {
            long curBtns = 0;
            var gState = org.lwjgl.glfw.GLFWGamepadState.malloc();
            try {
                if (org.lwjgl.glfw.GLFW.glfwGetGamepadState(org.lwjgl.glfw.GLFW.GLFW_JOYSTICK_1, gState)) {
                    var btns = gState.buttons();
                    for (int bi = 0; bi < 15 && bi < btns.capacity(); bi++)
                        if (btns.get(bi) == 1) curBtns |= (1L << bi);
                }
            } finally { gState.free(); }
            long rising = curBtns & ~ed.prevGpadButtons; // edge detect: 0→1
            if (rising != 0) {
                int bi = Long.numberOfTrailingZeros(rising);
                // 经 commitKeyBinding 走 SET_KEY_BINDING 上传（此前只写本地值，绑定不上服务器）
                // Upload via commitKeyBinding / SET_KEY_BINDING (used to be local-only)
                for (var en : gamepadNodes) { commitKeyBinding(en, bi); }
                for (var en : gamepadNodes) {
                    var es = ed.nodeEditStatesById.get(en.id);
                    if (es != null) es.listeningForKey = false;
                }
            }
            ed.prevGpadButtons = curBtns;
        } else {
            ed.prevGpadButtons = 0; // reset when not listening
        }
    }

    /** 处理键盘按键——ESC 关闭面板、Enter 提交编辑、Ctrl+Z/Y 撤销重做、
     *  Ctrl+D 复制、X 键删除、Delete 删除、C 键创建注释、TAB 框选模式等。
     *  Handle keyboard input — ESC closes panels, Enter commits edits, Ctrl+Z/Y undo/redo,
     *  Ctrl+D duplicate, X/Delete remove nodes, C create comment, TAB box-select mode, etc.
     *  @param key GLFW 键码 / GLFW key code
     *  @param sc 扫描码 / scan code
     *  @param mod 修饰键位掩码 / modifier bitmask
     *  @return true 如果事件被消费 / true if consumed */
    public boolean keyPressed(int key, int sc, int mod) {
        // 键序开菜单的吞字符标志只对紧随其后的 charTyped 有效：任何后续按键事件
        // （含路由进搜索框 / 编辑框的）先作废旧标志——开菜单键不产生字符（如 Home）
        // 时标志不会滞留、不会误吞下一个输入。开菜单分支随后重新置位。
        // The menu-opened-by-key swallow flag is only valid for the charTyped that
        // immediately follows: any later key event (including ones routed into the
        // search box / edit boxes) voids a stale flag first — a char-less opener
        // (e.g. Home) can't linger and eat the next input. The menu-open branch sets
        // it again right after.
        ed.menuOpenedByKey = false;
        // 侧栏终端输入行聚焦时：键全归控制台核心（Esc 失焦、Enter 提交、编辑/历史）；
        // 聚焦输入框优先于其它守卫（含 Screen 的 ESC 关屏）。失焦时一律放行。
        // While the sidebar terminal input row has focus, every key belongs to the console
        // core (Esc blurs, Enter submits, editing/history); a focused input beats the rest of
        // the guard chain (Screen's ESC close included). Blurred keys pass straight through.
        if (ed.console.core.isFocused()) {
            if (net.minecraft.client.gui.screens.Screen.isPaste(key)) {
                ed.console.core.paste(net.minecraft.client.Minecraft.getInstance().keyboardHandler.getClipboard());
                return true;
            }
            return ed.console.core.keyPressed(key, sc, mod);
        }
        // 「文件」面板分视图键盘（子视图 Esc 回主视图；EXPORT 改名框聚焦时按键全归框——
        // 沿终端输入行先例：聚焦输入优先于守卫链）。
        // The Files-panel sub-view keyboard (Esc in a sub-view returns to MAIN; with the
        // EXPORT box focused every key belongs to the box — the terminal-row precedent:
        // a focused input beats the guard chain).
        if (ed.sidebar.filesKey(key, sc, mod)) return true;
        // 侧栏设置页键盘（Esc/Enter 由页层处理，其余归聚焦控件）。
        // Sidebar settings-page keyboard (Esc/Enter handled by the page; the rest belongs to the focus).
        if (ed.sidebar.pageKey(key, sc, mod)) return true;
        var graph = ed.getGraph();
        // D: 搜索框菜单键盘 / search box menu keyboard
        if (tryMenuKey(key)) return true;
        // 书签命名对话框 / bookmark name dialog（已拆至 GraphViewBookmarks / split into GraphViewBookmarks）
        if (ed.viewBookmarks.handleKey(key)) return true;
        // Color picker keyboard delegation (close callback handles panel cleanup)
        if (ed.colorPicker.isVisible()) return ed.popups.colorPickerKey(key, sc, mod);
        // ESC closes open panels first, then falls through to close UI
        if (tryEscClosePanels(key)) return true;
        // Enter: 提交当前聚焦的编辑框 (Enter: commit current focused edit box)
        if (tryCommitFocusedOnEnter(key)) return true;
        // 框选键（BOX_SELECT 绑定，默认 Tab）按下时补全弹层优先 —— 弹层可见则由弹层消费，
        // 不进入框选（原 258 硬编码行为；改绑后跟随绑定键）。
        // While the box-select key (BOX_SELECT binding, Tab by default) is pressed, the
        // suggestion popup takes priority — a visible popup consumes the key and no
        // box-select starts (the old hardcoded-258 behavior; follows rebinds).
        if (trySuggestPopupKey(key)) return true;
        // KEYBOARD 按键绑定捕获（GAMEPAD_BUTTON 由 renderBg 每帧轮询处理） (KEYBOARD key binding capture; GAMEPAD_BUTTON polled by renderBg each frame)
        if (tryKeyBindingCapture(key)) return true;
        // 顶栏名称框键盘（Esc/Enter 提交并失焦，其余交给 EditBox）
        // Top-bar name box keyboard (Esc/Enter commit + unfocus, the rest to the EditBox).
        if (ed.topBarNameEdit != null && ed.topBarNameEdit.isFocused()) return topBarNameKey(key, sc, mod);
        // 宿主接管画布段（显示器显示布局模式）：侧栏列与图名框的按键已处理完，其余交给宿主；
        // 节点字段与画布序列引擎不接收。
        // A host takes over the canvas stage (the monitor's display-layout mode): the sidebar
        // column and the graph-name box have had their keys, the rest goes to the host, and
        // node fields and the canvas sequence engine get nothing.
        GraphEditor.CanvasInput canvas = ed.host.canvasInput();
        if (canvas != null) return canvas.key(key, sc, mod);
        if (key == 256 && ed.isInSubGraph()) {
            escapeSubGraph(sc, mod);
            return true;
        }
        for (var st : ed.nodeEditStatesById.values()) for (var f : st.fields) if (f.isFocused()) return f.keyPressed(key, sc, mod);
        // 键盘动作序列引擎（画布交互态 —— 输入框聚焦已在前转发 return）：
        // 完整命中 → 分发执行；前缀推进 → 消费等待；无关键 → 落到后续硬编码键处理。
        // Keyboard-action sequence engine (canvas state — focused inputs returned
        // above): full match → dispatch, prefix advance → consumed while waiting,
        // irrelevant keys fall through to the hardcoded handlers below.
        if (key == 256) { EditorKeys.clearGraphSequences(); return false; }
        // 键位绑定查表用的修饰键快照 / modifier snapshot for the binding lookups
        boolean modC = net.minecraft.client.gui.screens.Screen.hasControlDown();
        boolean modS = net.minecraft.client.gui.screens.Screen.hasShiftDown();
        boolean modA = net.minecraft.client.gui.screens.Screen.hasAltDown();
        int seqMods = (modC ? EditorKeys.MOD_CTRL : 0) | (modS ? EditorKeys.MOD_SHIFT : 0) | (modA ? EditorKeys.MOD_ALT : 0);
        // 输入框优先，教程只响应已悬停的节点。 / Text fields take priority over a tutorial hold.
        if (ed.host instanceof AbstractGraphScreen screen && screen.tutorial.beginHold(ed, key, seqMods)) return true;
        // PAN 按住组合键（键盘绑定路）：按住绑定键移动鼠标即拖动图（出厂未绑，默认仍
        // 是左键拖动）。按下时锚定当前光标、由 mouseMoved 持续平移，keyReleased 松键
        // 结束（panByKey 区分两条启动路，防鼠标释放误停）。菜单打开时不启动；键重复
        // 事件重锚定增量为 0 无害；缓冲顺手清空（该键被手势消费，半截连招作废）。
        // PAN hold-combo (keyboard route): hold the bound key (unbound by factory — the
        // default pan stays left-drag) and move the mouse to drag the canvas. Press
        // anchors at the cursor, mouseMoved pans while held, keyReleased ends it
        // (panByKey tells the two start routes apart so a mouse release can't stop a
        // key pan). Not started while the menu is open; key repeats re-anchor with a
        // zero delta; the sequence buffer is cleared (the key is consumed by the
        // gesture, voiding any partial combo).
        if (tryStartKeyPan(key, seqMods)) return true;
        // 菜单打开时引擎不喂键（模态菜单持有键盘）：搜索框打字不得误触动作（打
        // "x" 删悬停节点、打 "c" 建注释节点）或重开菜单。
        // While the menu is open the engine is not fed (the modal menu owns the
        // keyboard): typing in the search box must not mis-fire actions ("x"
        // deleting the hovered node, "c" creating a comment node) or reopen the menu.
        var seqHit = ed.showMenu ? null : EditorKeys.feedKey(key, seqMods, System.currentTimeMillis(), EditorKeys.Scope.GRAPH);
        if (tryKeySequenceActions(seqHit)) return true;
        // C key: Create comment node around selection（菜单打开时不建——模态 / not while the menu is open — the menu is modal）
        if (tryCreateCommentWrapper(key, graph)) return true;
        return false;
    }

    /** 终端或侧栏输入行接管键盘前把全部 EditBox 失焦——顶栏名称框、节点编辑框（含总线
     *  名框）与 enterActions 登记框（防双焦点）。焦点释放后，未聚焦跟随权威值的既有逻辑
     *  照常把文本拉回服务端真值。
     *  Before the terminal or a sidebar field takes the keyboard, unfocus every EditBox —
     *  the top-bar name box, the node edit boxes (incl. bus-name boxes) and every
     *  enterActions box (no double focus). After release, the existing
     *  unfocused-follow-authoritative-value logic keeps pulling the text back to the server's
     *  truth as usual. */
    void clearCanvasFieldFocus() {
        if (ed.topBarNameEdit != null) ed.topBarNameEdit.setFocused(false);
        for (var st : ed.nodeEditStatesById.values()) {
            if (st.busBox != null) st.busBox.setFocused(false);
            for (var f : st.fields) f.setFocused(false);
        }
        for (var box : ed.enterActions.keySet()) box.setFocused(false);
    }

    /** 6f 后半拆出：原 keyPressed 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f 后半）。
     *  6f second-half extraction: a verbatim inline block of the former keyPressed. */
    private boolean tryMenuKey(int key) {
        boolean pinned = ed.sidebar.isNodesOpen();
        if (!ed.showMenu && !pinned) return false;
        if (ed.renderer.isMenuSearchFocused()) {
            if (key == 256) { ed.renderer.setMenuSearchFocused(false); return true; } // Esc unfocus
            if (key == 259) { ed.renderer.menuSearchBackspace(); return true; }       // Backspace
        } else {
            if (key == 256) { // Esc close menu
                // 先中断进行中的节点库拖动（虚影不随菜单一起消失会变孤儿）。
                // Abort an in-flight library drag first (a ghost outliving the menu is an orphan).
                ed.cancelNodeLibraryDrag();
                if (ed.showMenu) ed.showMenu = false; else ed.sidebar.close();
                return true;
            }
        }
        return false;
    }

    /** 子图里的 Esc 先收起临时交互，再退出封装。活动输入框先处理自己的补全弹窗。
     *  Dismiss transient UI before leaving the subgraph. A focused field gets first refusal for autocomplete. */
    private void escapeSubGraph(int sc, int mod) {
        if (ed.popups.hotbarNode != null) { ed.popups.hotbarNode = null; return; }
        if (ed.viewBookmarks.panelVisible()) { ed.viewBookmarks.closePanel(); return; }
        for (var st : ed.nodeEditStatesById.values()) {
            for (var field : st.fields) {
                if (!field.isFocused()) continue;
                if (!field.keyPressed(256, sc, mod)) {
                    ed.commitFocusedEditBox();
                    field.setFocused(false);
                }
                return;
            }
        }
        if (ed.draggingWire || ed.boxSelecting || ed.isNodeDragInProgress()) {
            ed.commitPendingDragsForClose();
            return;
        }
        ed.returnToMainGraph();
    }

    /** 6f 后半拆出：原 keyPressed 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f 后半）。
     *  6f second-half extraction: a verbatim inline block of the former keyPressed. */
    private boolean tryEscClosePanels(int key) {
        if (key != 256) return false;
        if (ed.viewBookmarks.handleEscClose()) return true;
        if (ed.popups.editingCommentColorNode != null && ed.popups.commentButtons != null) { ed.popups.closeCommentColorPopup(); return true; }
        return false;
    }

    /** 6f 后半拆出：原 keyPressed 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f 后半）。
     *  6f second-half extraction: a verbatim inline block of the former keyPressed. */
    private boolean tryCommitFocusedOnEnter(int key) {
        if (key != 257) return false;
        for (var e : ed.enterActions.entrySet()) {
            if (e.getKey().isFocused()) { e.getValue().run(); return true; }
        }
        for (var st : ed.nodeEditStatesById.values()) {
            if (st.busBox != null && st.busBox.isFocused()) { ed.bus.commitBusBox(st); return true; }
        }
        return false;
    }

    /** 6f 后半拆出：原 keyPressed 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f 后半）。
     *  6f second-half extraction: a verbatim inline block of the former keyPressed. */
    private boolean trySuggestPopupKey(int key) {
        if (key != boxSelectKey()) return false;
        for (var st : ed.nodeEditStatesById.values()) {
            for (var f : st.fields) {
                if (f.isFocused() && f instanceof io.github.y15173334444.create_schematic_compute.client.MultiLineEditBox mleBox) {
                    var popup = mleBox.getSuggestPopup();
                    if (popup.isVisible()) {
                        String insert = popup.acceptSelected();
                        if (insert != null) mleBox.replaceCurrentWordForPopup(insert);
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** 6f 后半拆出：原 keyPressed 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f 后半）。
     *  6f second-half extraction: a verbatim inline block of the former keyPressed. */
    private boolean tryKeyBindingCapture(int key) {
        if (ed.nodeEditStatesById.isEmpty()) return false;
        for (var st : ed.nodeEditStatesById.values()) {
            if (st.listeningForKey) {
                // GAMEPAD_BUTTON handled by renderBg() — only ESC cancels, other keys ignored (GAMEPAD_BUTTON由renderBg处理，仅ESC取消)
                boolean isGpad = false;
                for (var en : ed.getGraph().nodes) {
                    var es = ed.nodeEditStatesById.get(en.id);
                    if (es == st && en.type == NodeType.GAMEPAD_BUTTON) { isGpad = true; break; }
                }
                if (isGpad) {
                    if (key == 256) { st.listeningForKey = false; return true; }
                    return true; // consume event, let renderBg() handle capture
                }
                // 键盘绑定 (Keyboard binding)
                if (key == 256) { st.listeningForKey = false; return true; }
                int idx = io.github.y15173334444.create_schematic_compute.client.editor.EditPanel.glfwKeyToIndex(key);
                if (idx >= 0) {
                    for (var en : ed.getGraph().nodes) {
                        var es = ed.nodeEditStatesById.get(en.id);
                        if (es == st && en.params.length > 0) {
                            commitKeyBinding(en, idx);
                            break; }
                    }
                    st.listeningForKey = false;
                }
                return true;
            }
        }
        return false;
    }

    /** 6f 后半拆出：原 keyPressed 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f 后半）。
     *  调用点保留聚焦守卫并**直返本方法结果**——EditBox 委托的 false 不下探（原语义）。
     *  6f second-half extraction: a verbatim inline block of the former keyPressed.
     *  The caller keeps the focus guard and returns this method's result directly —
     *  a false from the EditBox delegation must NOT fall through (original semantics). */
    private boolean topBarNameKey(int key, int sc, int mod) {
        if (key == 256 || key == 257) { ed.topBarNameEdit.setFocused(false); return true; }
        return ed.topBarNameEdit.keyPressed(key, sc, mod);
    }

    /** 6f 后半拆出：原 keyPressed 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f 后半）。
     *  6f second-half extraction: a verbatim inline block of the former keyPressed. */
    private boolean tryStartKeyPan(int key, int seqMods) {
        if (ed.showMenu || !EditorKeys.matchesPanHold(key, seqMods)) return false;
        ed.panning = true; ed.panByKey = true;
        ed.panLastX = (float) ed.lastMouseX; ed.panLastY = (float) ed.lastMouseY;
        EditorKeys.clearBuffer();
        return true;
    }

    private boolean tryKeySequenceActions(EditorKeys.Action seqHit) {
        if (seqHit != null) return ed.actions.execute(seqHit, ed.lastMouseX, ed.lastMouseY, true); // 触发即消费 / key steps consume on trigger
        if (EditorKeys.bufferActive() || EditorKeys.mixedBufferActive()) return true; // 前缀等待：按键已被引擎消费 / prefix waiting: key consumed
        return false;
    }

    /** 6f 后半拆出：原 keyPressed 内联块，逐字搬迁（docs/gui-decomposition-plan.md 步骤 6f 后半）。
     *  6f second-half extraction: a verbatim inline block of the former keyPressed. */
    private boolean tryCreateCommentWrapper(int key, NodeGraph graph) {
        if (ed.showMenu || key != 67 || net.minecraft.client.gui.screens.Screen.hasControlDown()
            || ed.selectedNodes.isEmpty()) return false;
        boolean anyFocused = false;
        for (var st : ed.nodeEditStatesById.values())
            for (var f : st.fields) if (f.isFocused()) { anyFocused = true; break; }
        if (anyFocused) return false;
        ed.beginUndoBatch();
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (var n : ed.selectedNodes) {
            float nw = NodeRenderer.nw(n);
            float nh = NodeRenderer.nh(n);
            if (ed.expandedNodeIds.contains(n.id)) {
                var es = ed.nodeEditStatesById.get(n.id);
                nh += EditPanel.expandedEditHeight(n, es) + 4;
            }
            if (n.x < minX) minX = n.x;
            if (n.y < minY) minY = n.y;
            if (n.x + nw > maxX) maxX = n.x + nw;
            if (n.y + nh > maxY) maxY = n.y + nh;
        }
        float padding = 30;
        float cw = maxX - minX + padding * 2;
        float ch = maxY - minY + padding * 2;
        cw = Math.max(80, Math.min(8000, cw));
        ch = Math.max(40, Math.min(6000, ch));
        var comment = graph.addNode(NodeType.COMMENT, minX - padding, minY - padding);
        comment.commentWidth = cw;
        comment.commentHeight = ch;
        // Ensure wrapper comment renders behind all contained nodes
        int minSelSortB = Integer.MAX_VALUE;
        for (var n : ed.selectedNodes) {
            if (n.sortB < minSelSortB) minSelSortB = n.sortB;
        }
        if (minSelSortB != Integer.MAX_VALUE) {
            comment.sortB = minSelSortB - 1;
            if (comment.sortB < 0) ed.renormalizeSortB(graph);
        }
        var addOp = new io.github.y15173334444.create_schematic_compute.graph.GraphOp(
            io.github.y15173334444.create_schematic_compute.graph.OpType.ADD_NODE,
            ed.host.getBlockPos(), ed.ownerNodeId(), comment.id,
            comment.id, NodeType.COMMENT, minX - padding, minY - padding, 0, 0, 0, 0, 0, 0f,
            null, 0, 0, 0, 0, null, 0, 0, 0,
            net.minecraft.world.item.ItemStack.EMPTY, 0L, ed.host.getPlayerUUID());
        ed.sendOp(addOp); ed.recordOp(addOp, 0, 0, 0, null);
        var szOp = io.github.y15173334444.create_schematic_compute.graph.GraphOp.setCommentSize(
            ed.host.getBlockPos(), ed.ownerNodeId(), comment.id, cw, ch, ed.host.getPlayerUUID());
        ed.sendOp(szOp); ed.recordOp(szOp, 0, 0, 0, null);
        ed.endUndoBatch();
        return true;
    }

    /** 处理按键释放——框选键释放时退出框选模式（跟随 BOX_SELECT 绑定键）；PAN 按住
     *  组合键释放时结束按键平移（仅结束由按键启动的平移，panByKey 区分）。
     *  Handle key release — exits box-select mode when the bound BOX_SELECT key
     *  (follows rebinds) is released, and ends a key-pan when PAN's hold-combo key is
     *  released (only ends a key-started pan, per panByKey).
     *  @return true 如果事件被消费 / true if consumed */
    public boolean keyReleased(int key, int sc, int mod) {
        if (EditorKeys.isPanHoldKey(key)) {
            // 只结束按键平移：鼠标拖动平移期间松开该键不应打断（键可被随意敲击）。
            // Only ends a key-pan: tapping the key during a button-drag pan must not
            // interrupt it.
            if (ed.panByKey) { ed.panning = false; ed.panByKey = false; }
            return true;
        }
        if (key == boxSelectKey()) { ed.tabHeld = false; return true; }
        return false;
    }

    /** 处理字符输入——菜单搜索、书签命名、EditBox 文本输入。
     *  Handle character input — menu search, bookmark naming, EditBox text input.
     *  @param ch 输入的字符 / the typed character
     *  @param mod 修饰键位掩码 / modifier bitmask
     *  @return true 如果事件被消费 / true if consumed */
    public boolean charTyped(char ch, int mod) {
        // 侧栏终端输入行聚焦时字符全归控制台核心；失焦放行。
        // While the sidebar terminal input row has focus every character belongs to the
        // console core; blurred characters pass through.
        if (ed.console.core.isFocused()) return ed.console.core.charTyped(ch, mod);
        // 「文件」面板 EXPORT 改名框聚焦时字符全归框。/ The focused EXPORT name box takes
        // every character.
        if (ed.sidebar.filesChar(ch, mod)) return true;
        // 侧栏设置页输入框聚焦时字符全归框。/ The focused sidebar-page field takes every character.
        if (ed.sidebar.pageChar(ch, mod)) return true;
        // 键序刚打开的菜单吞掉开菜单键的字符（防搜索框吃到一部分输入）。标志只在
        // 紧随其后的本次 charTyped 有效——keyPressed 入口已先行作废旧标志，开菜单
        // 键不产生字符（如 Home）也不会滞留误吞下一个输入。
        // A menu just opened by a key sequence swallows the opening key's character
        // (the search box never eats part of the input). The flag is valid only for
        // the charTyped immediately following - the keyPressed entry already voided
        // any stale flag, so a char-less opener (e.g. Home) can't linger and eat the
        // next input.
        if (ed.showMenu && ed.menuOpenedByKey) { ed.menuOpenedByKey = false; return true; }
        // D: 菜单搜索输入 / menu search input
        if (ed.showMenu) {
            if (ed.renderer.isMenuSearchFocused() || java.lang.Character.isLetterOrDigit(ch)
                    || ch == ' ' || ch == '_' || ch == '-' || ch == '/') {
                ed.renderer.appendMenuSearch(ch);
                ed.renderer.setMenuSearchFocused(true);
                return true;
            }
        }
        // 钉住菜单非模态：仅搜索框已聚焦时收字（点击搜索框聚焦）。
        // The pinned menu is non-modal: it only takes text while its search box is focused.
        if (ed.sidebar.isNodesOpen() && ed.renderer.isMenuSearchFocused()) {
            ed.renderer.appendMenuSearch(ch);
            return true;
        }
        if (ed.viewBookmarks.handleChar(ch)) return true;
        if (ed.colorPicker.isVisible()) return ed.colorPicker.charTyped(ch, mod);
        if (ed.topBarNameEdit != null && ed.topBarNameEdit.isFocused()) return ed.topBarNameEdit.charTyped(ch, mod);
        // 宿主接管画布段的字符（接线位置同 keyPressed）。
        // A host takes over canvas-stage characters (wired where keyPressed hands over).
        GraphEditor.CanvasInput canvas = ed.host.canvasInput();
        if (canvas != null) return canvas.charTyped(ch, mod);
        for (var st : ed.nodeEditStatesById.values()) for (var f : st.fields) if (f.isFocused()) return f.charTyped(ch, mod);
        return false;
    }

    /** 框选键（BOX_SELECT 绑定序列末步的键，默认 Tab）——单一来源在
     *  {@link EditorKeys#boxSelectHoldKey}（设置界面展示「框选键+左键」组合同用）。
     *  The box-select key (last step of the BOX_SELECT binding, Tab by default) — the
     *  single source is {@link EditorKeys#boxSelectHoldKey} (the settings tab's
     *  "box-select key + left-click" chord display shares it). */
    private static int boxSelectKey() {
        return EditorKeys.boxSelectHoldKey();
    }

}
