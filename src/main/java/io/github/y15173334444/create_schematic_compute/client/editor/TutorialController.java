package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.client.EditorTheme;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeAdmission;
import io.github.y15173334444.create_schematic_compute.graph.NodeCategory;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import org.lwjgl.glfw.GLFW;

import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialUi.*;

/** 原编辑器留在屏幕上并继续处理回执。教程只接管画面和输入。
 *  Keep the editor and its receipt handling alive. Only drawing and input are redirected. */
final class TutorialController {
    private final Screen screen;
    private final TutorialHold hold = new TutorialHold();
    private final Set<Integer> keys = new HashSet<>();
    private final Set<Integer> buttons = new HashSet<>();
    private TutorialOverlay overlay;
    private long hintUntil;
    private boolean wDown;

    TutorialController(Screen screen) { this.screen = screen; }

    boolean active() { return overlay != null; }
    TutorialLesson lesson() { return overlay.lesson; }
    TutorialOverlay overlay() { return overlay; }

    /** 教程手势进行中（有按下的按钮被教程捕获）：AR 折算层用它锁住悬停，出界不写哨兵。
     *  A tutorial gesture has a captured button down: the AR folding layer latches hover for
     *  its duration so the sentinel never lands mid-drag. */
    boolean pressing() { return active() && !buttons.isEmpty(); }

    /** 旁观快照的教程详情；未开教程时 null。 / Tutorial details for the spectator snapshot; null when idle. */
    net.minecraft.nbt.CompoundTag captureRemote() {
        if (overlay == null) return null;
        var tag = new net.minecraft.nbt.CompoundTag();
        overlay.captureRemote(tag);
        return tag;
    }

    void open(boolean firstVisit, NodeTutorial course) {
        overlay = new TutorialOverlay(screen, firstVisit, course);
        hintUntil = 0;
        hold.hover(null);
    }

    private void close() {
        if (!active()) return;
        // 最后一帧和退出之间仍可收到原生捏合，不能留给原工程。
        // A native pinch can arrive between the last frame and exit. Never replay it on the user's graph.
        Win32GestureZoom.discardPending();
        MacGestureZoom.discardPending();
        overlay = null;
    }

    void reset() {
        close();
        keys.clear();
        buttons.clear();
        hold.hover(null);
        hold.release();
        wDown = false;
    }

    void render(GuiGraphics g, Font f, int w, int h, int mx, int my, long now) {
        overlay.render(g, f, w, h, mx, my, now);
    }

    private static boolean reserved() {
        for (var action : EditorKeys.Action.values()) {
            if (action.scope != EditorKeys.Scope.GRAPH) continue;
            var seq = EditorKeys.sequence(action);
            if (!seq.isEmpty() && seq.getFirst().key() == GLFW.GLFW_KEY_W && seq.getFirst().mods() == 0)
                return true;
        }
        return false;
    }

    // 浮动添加菜单会将字母转入搜索。仅常驻库和正常画布可触发。
    // The floating menu treats letters as search input. Only pinned tiles and canvas nodes qualify.
    static boolean eligible(GraphEditor ed) {
        if (ed.showMenu || ed.host.canvasInput() != null || ed.host.isPixelEditorOpen()
                || ed.host.getPresenceMode() != 0 || ed.host.isDisplayDragInProgress()
                || ed.host.tutorialBlocked()
                || ed.draggingWire || ed.isNodeDragInProgress() || ed.resizingComment != null
                || ed.chart.draggingCtrlNode >= 0 || ed.chart.draggingXMarkerNode >= 0
                || ed.panning || ed.boxSelecting || ed.nodeLibDrag.isPressed()
                || ed.popups.hotbarNode != null || ed.popups.editingCommentColorNode != null
                || ed.colorPicker.isVisible() || ed.viewBookmarks.panelVisible() || ed.isGraphNameEditing()
                || ed.sidebar.terminalFocused() || ed.sidebar.isNodesOpen() && ed.renderer.isMenuSearchFocused()
                || EditorKeys.bufferActive() || EditorKeys.mixedBufferActive()) return false;
        for (var state : ed.nodeEditStatesById.values())
            for (var field : state.fields) if (field.isFocused()) return false;
        return !reserved();
    }

    private static TutorialHold.Target target(GraphEditor ed, int mx, int my) {
        if (ed.sidebar.overFlyout(mx, my)) {
            if (!ed.sidebar.isNodesOpen()) return null;
            // 复用本帧绘制时的悬停命中，避免逐帧重算整个节点库布局。
            // Reuse the drawing pass instead of laying out the library twice per frame.
            return ed.renderer.isMenuHit(mx, my)
                ? resolve(true, 0, ed.selectedMenuType, ed.renderer.lastCustomMenuId(), ed.nodeFilter) : null;
        }
        return resolve(ed.hits.hitNode(mx, my), ed.nodeFilter);
    }

    // 未知类型会保留为占位，类型字段缺失时会回退为常量。这两种情况都不提供教程。
    // Unknown IDs produce placeholders. A missing ID falls back to CONST. Neither has a lesson.
    static TutorialHold.Target resolve(GraphNode node, Predicate<NodeType> filter) {
        return node == null || node.isPlaceholder() || node.unknownTypeFallback ? null
            : resolve(false, node.id, node.type, node.customId, filter);
    }

    // 设备专用课遵守当前图的过滤器，包括旧图中残留的节点。
    // Enforce host-specific admission even for nodes left in legacy graphs.
    static TutorialHold.Target resolve(boolean library, int id, NodeType type, String customId, Predicate<NodeType> filter) {
        if ((type == NodeType.CONST || type == NodeType.REDSTONE_OUT
                || type == NodeType.SPEED_CTRL || type == NodeType.TX_OUT || type == NodeType.POSITION
                || NodeCategory.of(type) == NodeCategory.AUDIO
                || NodeCategory.of(type) == NodeCategory.VECTOR
                || InputTutorials.course(type) != null || DisplayTutorials.course(type) != null
                || type == NodeType.ENCAPSULATION || NodeAdmission.isEncapsulationPort(type)
                || type == NodeType.AND || type == NodeType.RELAY_A || type == NodeType.RELAY_B || type == NodeType.COMMENT
                || NodeCategory.of(type) == NodeCategory.GEARBOX)
                && (filter == null || !filter.test(type))) return null;
        return resolve(library, id, type, customId);
    }

    static TutorialHold.Target resolve(boolean library, int id, NodeType type, String customId) {
        var course = TutorialRegistry.find(type, customId);
        return course == null ? null : new TutorialHold.Target(library, id, course);
    }

    void cancelHold() { hold.hover(null); }

    /** 提示条状态：null = 本帧不画（教程已开 / 不合格 / 无目标且首见提示期已过）。
     *  Hint bar state; null = nothing to draw this frame. */
    record HintState(boolean hovering) {}

    /** 悬停与长按推进（不绘制、不写偏好）——hint() 的可测内核，也是无头测试的入口。
     *  Hover and hold advance without drawing or preference writes — the testable core of hint(). */
    HintState advanceHold(GraphEditor ed, int mx, int my, long now) {
        if (!eligible(ed)) { cancelHold(); return null; }
        var hit = target(ed, mx, my);
        hold.hover(hit);
        if (hold.consume(now)) {
            open(!TutorialPreferences.introSeen(), hit.course());
            return null;
        }
        // 首见提示窗口只武装一次（hint() 首帧即标记已见）；无头路径不写偏好，靠此自限。
        // The first-hint window arms once (hint() marks it seen on the first drawn frame);
        // headless paths never write prefs, so this guard keeps the window finite there too.
        if (!TutorialPreferences.hintSeen() && hintUntil == 0) hintUntil = now + 5_500_000_000L;
        if (hit == null && now >= hintUntil) return null;
        return new HintState(hit != null);
    }

    void hint(GuiGraphics g, Font f, GraphEditor ed, int w, int h, int mx, int my, long now) {
        var state = advanceHold(ed, mx, my, now);
        // 首见提示标记只在真绘制的入口写，无头路径不碰本机偏好文件。
        // The first-hint flag is written only from the drawing entry — headless paths never touch the local prefs file.
        if (state != null && !TutorialPreferences.hintSeen()) TutorialPreferences.markHintSeen();
        if (state == null) return;
        String label = text(state.hovering() ? "hold" : "hint");
        int bar = Math.min(w - 12, f.width(label) + 16);
        int x = (w - bar) / 2, y = h - 29;
        var t = EditorTheme.get();
        g.fill(x, y, x + bar, y + 18, opaque(t.tooltipBg()));
        g.renderOutline(x, y, bar, 18, t.panelBorder());
        g.drawString(f, f.plainSubstrByWidth(label, bar - 10), x + 6, y + 5, t.textBright(), false);
        int fill = (int) ((bar - 2) * hold.progress(now));
        if (fill > 0) g.fill(x + 1, y + 15, x + 1 + fill, y + 17, t.accentBright());
    }

    // 由 GraphKeyRouter 在各输入框与弹层处理之后调用。
    // Called by GraphKeyRouter only after text boxes and modals have had priority.
    boolean beginHold(GraphEditor ed, int key, int mods) {
        if (key != GLFW.GLFW_KEY_W || wDown) return false;
        wDown = true;
        if (mods != 0 || !eligible(ed) || !hold.press(System.nanoTime())) return false;
        TutorialDragon.prepare();
        return true;
    }

    boolean key(int key, int mods) {
        if (keys.contains(key) || key == GLFW.GLFW_KEY_W && hold.held()) return true;
        if (!active()) return false;
        keys.add(key);
        if (overlay.key(key, mods)) close();
        return true;
    }

    boolean keyUp(int key) {
        if (key == GLFW.GLFW_KEY_W) {
            wDown = false;
            if (hold.release()) return true;
        }
        return keys.remove(key) || active();
    }

    boolean typed(char ch) {
        if (!active()) return hold.held() && (ch == 'w' || ch == 'W');
        // 未聚焦或输入无效也由教程吞掉字符。 / Capture even unfocused or invalid input here.
        overlay.typed(ch);
        return true;
    }

    boolean click(double mx, double my, int button, int width, int height) {
        cancelHold();
        if (!active()) return false;
        buttons.add(button);
        overlay.layout(width, height);
        if (overlay.click(mx, my, button)) close();
        return true;
    }

    boolean release(double mx, double my, int button) {
        boolean captured = buttons.remove(button);
        if (active()) {
            // 改变窗口后，松手可能早于下一帧。先重排，取消旧坐标上的操作。
            // Release can precede the first frame after a resize. Relayout to cancel stale gestures.
            if (screen != null) overlay.layout(screen.width, screen.height);
            overlay.release(mx, my, button);
        }
        return active() || captured;
    }

    boolean drag(double mx, double my, int button, double dx, double dy) {
        if (active()) overlay.drag(mx, my, button, dx, dy);
        return active() || buttons.contains(button);
    }

    boolean scroll(double mx, double my, double delta) {
        cancelHold();
        if (!active()) return false;
        overlay.layout(screen.width, screen.height);
        overlay.scroll(mx, my, delta);
        return true;
    }

    boolean pinch(double scale, double x, double y) {
        if (!active()) return false;
        overlay.layout(screen.width, screen.height);
        overlay.pinch(scale, x, y);
        return true;
    }
}
