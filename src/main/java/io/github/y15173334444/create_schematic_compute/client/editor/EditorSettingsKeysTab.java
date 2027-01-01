package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.editor.EditorKeys.Action;
import io.github.y15173334444.create_schematic_compute.client.editor.EditorKeys.Scope;
import io.github.y15173334444.create_schematic_compute.client.editor.EditorKeys.Step;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Set;
import java.util.function.IntFunction;

import static io.github.y15173334444.create_schematic_compute.client.editor.EditorSettingsChrome.*;

/**
 * 键位绑定页。收起态 = 当前作用域的动作列表（名称 + 说明 + 键帽样式的现值），一次只看一个作用域。
 * 点击一行即展开屏幕键盘并<b>开始监听物理按键</b>：按下的键追加为一步（等同点它的键帽），修饰键先挂起，
 * 鼠标步仍点右侧的鼠标键。整条序列经「确定绑定」才提交，冲突提示点名占用者。
 * The key-bindings page. Collapsed, it lists the current scope's actions (name, description and
 * the binding as keycaps), one scope at a time. Clicking a row opens the on-screen keyboard and
 * <b>starts listening to the physical keyboard</b>: pressed keys append steps exactly as clicking
 * their caps would, modifiers latch first, and mouse steps still come from the chips on the right.
 * Nothing commits until Bind, and a clash message names the action in the way.
 *
 * <p>规则与语义都在 {@link EditorKeys}；本类只做录入状态机（不依赖 I18n，可无头测）和绘制。
 * The rules and semantics live in {@link EditorKeys}; this class is only the recording state
 * machine (I18n-free, headless-testable) plus the drawing.</p>
 */
final class EditorSettingsKeysTab {

    private static final String P = "gui.create_schematic_compute.";
    private static final String S = P + "settings.";
    /** 行高、作用域开关下方留白、收起按钮高度、滚动条与列表右缘的间距。
     *  Row height, the gap under the scope switch, the collapse button height, the scrollbar strip. */
    static final int ROW_H = 22, SCOPE_GAP = 8, COLLAPSE_H = 16, SCROLL_STRIP = 10;
    /** 鼠标键列宽（渲染与命中共用）。 / Mouse-chip column width (shared by rendering and hit-testing). */
    static final int CHIPS_W = 72;
    /** 展开态（键盘 + 鼠标键）并排、导航仍可见时需要的最小内容宽（键帽单位约 8、窄列列表约 140）。
     *  窗口去掉导航与左右边距后不到这个宽度，才收起导航。
     *  Minimum content width for the expanded keyboard layout with the navigation still visible
     *  (keycap unit about 8, list column about 140); below it the navigation hides. */
    static final int MIN_EXPANDED_W = 410;
    private static final String ARROW = "→";
    private static final Scope[] SCOPES = Scope.values();
    private static final IntFunction<String> MOUSE_NAMES = b -> I18n.get(P + "editorkeys.mouse." + b);

    /** 录入问题的类别；渲染时才翻译成文字。 / The kind of recording problem; translated to text at render time. */
    enum Problem { MAX_STEPS, PAN_SINGLE, KEY_ONLY, RESERVED_KEY, CLASH }

    private final EditorSettingsHost h;

    private Scope scope = Scope.GRAPH;
    /** 当前作用域下的动作（枚举序）。 / The current scope's actions, in enum order. */
    private final ArrayList<Action> actions = new ArrayList<>();
    /** 录入目标（actions 里的下标），-1 = 未选中 / 已收起。 / The action being rebound (an index into actions), -1 = none. */
    private int target = -1;
    /** 录入中的队列（打开时预填当前绑定）。 / The sequence being recorded (pre-filled with the current binding). */
    private final ArrayList<Step> pending = new ArrayList<>();
    /** 挂起的修饰开关（随下一步入列后复位）。 / Latched modifiers (cleared when the next step is recorded). */
    private int latchedMods;
    private Problem problem;
    /** 冲突的对方动作（problem == CLASH 时）。 / The other action in a clash (when problem == CLASH). */
    private Action clash;
    private int scroll;
    private boolean dragging;
    private float dragY;
    private int dragOffset;
    /** 物理录入：仍按着的键——按住不放只算一步。 / Physical recording: keys still held — a held key counts once. */
    private final Set<Integer> held = new java.util.HashSet<>();
    /** 这一帧的悬停提示。 / This frame's hover tooltip. */
    private String tooltip;

    // 旁观只使用可见键帽和录入预览。未显示的绑定、物理按键事件和按住集合留在本机。
    // Mirror visible keycaps and the preview only. Keep hidden bindings, key events and held keys local.
    private record Binding(List<String> labels, boolean modified) {}
    private record Recorder(String preview, int mouseMask, BitSet lit) {}
    private List<Binding> panelBindings;
    private Recorder panelRecorder;

    EditorSettingsKeysTab(EditorSettingsHost h) {
        this.h = h;
        loadScope();
    }

    // ── 不依赖实例的规则 / rules that need no instance ──

    /** 某作用域下的动作（枚举序）。 / The actions of one scope, in enum order. */
    static List<Action> actionsFor(Scope scope) {
        var out = new ArrayList<Action>();
        for (var a : Action.values()) if (a.scope == scope) out.add(a);
        return out;
    }

    /** 物理修饰键对应的修饰位（左右不分、共用一位）；不是修饰键则为 0。
     *  The modifier bit of a physical modifier key (left and right share one bit); 0 for other keys. */
    static int modifierBit(int key) {
        return switch (key) {
            case GLFW.GLFW_KEY_LEFT_CONTROL, GLFW.GLFW_KEY_RIGHT_CONTROL -> EditorKeys.MOD_CTRL;
            case GLFW.GLFW_KEY_LEFT_SHIFT, GLFW.GLFW_KEY_RIGHT_SHIFT -> EditorKeys.MOD_SHIFT;
            case GLFW.GLFW_KEY_LEFT_ALT, GLFW.GLFW_KEY_RIGHT_ALT -> EditorKeys.MOD_ALT;
            default -> 0;
        };
    }

    /** 不可绑定的物理键：Esc（取消）与 F 行。 / Physical keys that cannot be bound: Esc (cancel) and the F row. */
    static boolean reservedKey(int key) {
        return key == GLFW.GLFW_KEY_ESCAPE || key >= GLFW.GLFW_KEY_F1 && key <= GLFW.GLFW_KEY_F25;
    }

    static Problem problemOf(EditorKeys.Verdict verdict) {
        return switch (verdict.status()) {
            case TOO_MANY -> Problem.MAX_STEPS;
            case PAN_SINGLE -> Problem.PAN_SINGLE;
            case MOUSE_NOT_ALLOWED -> Problem.KEY_ONLY;
            case PAN_KEY_TAKEN, PREFIX_CLASH -> Problem.CLASH;
            case EMPTY, OK -> null;
        };
    }

    /** 一条序列逐步的键帽文字（Ctrl+Z、左键……）。 / The keycap label of every step in a sequence. */
    static List<String> stepLabels(List<Step> seq) {
        var out = new ArrayList<String>(seq.size());
        for (var st : seq) {
            out.add(st.key() < 0 ? MOUSE_NAMES.apply(EditorKeys.stepMouseButton(st))
                : EditorKeys.modsText(st.mods()) + EditorKeys.keyName(st.key()));
        }
        return out;
    }

    private Binding binding(int index) {
        if (panelBindings != null) {
            int row = index - scroll;
            return row >= 0 && row < panelBindings.size() ? panelBindings.get(row) : new Binding(List.of(), false);
        }
        Action action = actions.get(index);
        var seq = EditorKeys.sequence(action);
        return new Binding(stepLabels(seq), !seq.equals(EditorKeys.defaultSequence(action)));
    }

    // 展开时只显示动作名称和右侧录入器，此时不发送列表中的绑定。
    // While recording, the list shows names only, so omit all of its bindings.
    CompoundTag capturePanel() {
        var state = new CompoundTag();
        state.putInt("scope", scope.ordinal());
        int first = EditorSettingsScroll.clamp(scroll, maxScroll());
        state.putInt("scroll", first);
        if (recording()) {
            state.putInt("target", target);
            var recorder = recorder();
            state.putString("preview", ArGraphPresentation.limit(recorder.preview(), 256));
            state.putInt("mouse", recorder.mouseMask());
            state.putLongArray("lit", recorder.lit().toLongArray());
            if (problem != null) state.putInt("problem", problem.ordinal());
            if (problem == Problem.CLASH && clash != null) state.putInt("clash", actions.indexOf(clash));
        } else {
            var rows = new ListTag();
            int end = Math.min(actions.size(), first + (listBottom() - listTop()) / ROW_H);
            for (int i = first; i < end; i++) {
                var binding = binding(i);
                var row = new CompoundTag();
                row.putBoolean("modified", binding.modified());
                var labels = new ListTag();
                for (var label : binding.labels()) labels.add(StringTag.valueOf(ArGraphPresentation.limit(label, 64)));
                row.put("labels", labels);
                rows.add(row);
            }
            state.put("rows", rows);
        }
        return state;
    }

    /** 仅供独立的只读实例。恢复预览时不访问、校验或改写本机绑定。
     *  For a dedicated spectator only. Never read, validate or change the viewer's bindings. */
    void applyPanel(CompoundTag state) {
        resetRecording();
        int scopeId = state.getInt("scope");
        scope = scopeId >= 0 && scopeId < SCOPES.length ? SCOPES[scopeId] : Scope.GRAPH;
        loadScope();
        scroll = EditorSettingsScroll.clamp(state.getInt("scroll"), maxScroll());
        panelBindings = new ArrayList<>();
        panelRecorder = null;
        int index = state.contains("target", Tag.TAG_INT) ? state.getInt("target") : -1;
        if (index >= 0 && index < actions.size()) {
            target = index;
            long[] lit = state.getLongArray("lit");
            panelRecorder = new Recorder(ArGraphPresentation.limit(state.getString("preview"), 256),
                Math.clamp(state.getInt("mouse"), -1, 7), lit.length <= 2 ? BitSet.valueOf(lit) : new BitSet());
            int error = state.contains("problem", Tag.TAG_INT) ? state.getInt("problem") : -1;
            if (error >= 0 && error < Problem.values().length) problem = Problem.values()[error];
            if (problem == Problem.CLASH) {
                int other = state.contains("clash", Tag.TAG_INT) ? state.getInt("clash") : -1;
                if (other >= 0 && other < actions.size()) clash = actions.get(other);
                else problem = null;
            }
            return;
        }
        var rows = state.getList("rows", Tag.TAG_COMPOUND);
        int count = Math.min(visibleRows(), actions.size() - scroll);
        for (int i = 0; i < rows.size() && i < count; i++) {
            var row = rows.getCompound(i);
            var labels = row.getList("labels", Tag.TAG_STRING);
            var caps = new ArrayList<String>();
            for (int j = 0; j < labels.size() && j < EditorKeys.MAX_STEPS; j++)
                caps.add(ArGraphPresentation.limit(labels.getString(j), 64));
            panelBindings.add(new Binding(caps, row.getBoolean("modified")));
        }
    }

    // ── 录入状态机 / the recording state machine ──

    /** 是否正在录入（屏幕键盘展开）。 / Whether a recording is open (the on-screen keyboard is showing). */
    boolean recording() { return target >= 0; }

    /** 物理按键录入：修饰键挂起；其余键追加为一步，等同点它的键帽。按住不放只算一步；Esc 与 F 行不可绑。
     *  Physical key recording: modifiers latch; every other key appends a step exactly as clicking
     *  its cap would. A held key counts once; Esc and the F row cannot be bound. */
    void recordKey(int key, int mods) {
        if (panelBindings != null || target < 0) return;
        int bit = modifierBit(key);
        if (bit != 0) { latchedMods |= bit; return; }
        if (!held.add(key)) return;
        if (reservedKey(key)) { problem = Problem.RESERVED_KEY; clash = null; return; }
        append(new Step(key, latchedMods | mods));
    }

    /** 物理键松开：之后再次按下才算新的一步。 / A physical key was released: the next press is a new step. */
    void releaseKey(int key) { held.remove(key); }

    private void append(Step step) {
        Action action = actions.get(target);
        if (action == Action.PAN && !pending.isEmpty()) { problem = Problem.PAN_SINGLE; clash = null; return; }
        if (pending.size() >= EditorKeys.MAX_STEPS) { problem = Problem.MAX_STEPS; clash = null; return; }
        pending.add(step);
        latchedMods = 0; // 修饰随步骤入列复位 / mods clear with the recorded step
        problem = null;
        clash = null;
    }

    /** 确定绑定：把录入队列整条提交；空队列 + 确定 = 解除绑定。成功后预填当前生效触发。
     *  Bind: commit the recording wholesale; an empty queue + Bind unbinds. On success the live
     *  trigger pre-fills the recording. */
    void confirm() {
        if (panelBindings != null || target < 0) return;
        Action action = actions.get(target);
        if (pending.isEmpty()) {
            EditorKeys.clearSequence(action);
            problem = null;
            clash = null;
            return;
        }
        var verdict = EditorKeys.validate(action, pending);
        if (!verdict.ok()) { problem = problemOf(verdict); clash = verdict.clash(); return; }
        EditorKeys.setSequence(action, List.copyOf(pending));
        pending.clear();
        pending.addAll(EditorKeys.sequence(action));
        problem = null;
        clash = null;
    }

    private void capClicked(Keycap c) {
        if (c.modBit() != 0) { latchedMods ^= c.modBit(); return; }
        if (c.code() == GLFW.GLFW_KEY_ESCAPE) {
            pending.clear();
            latchedMods = 0;
            problem = null;
            clash = null;
            return;
        }
        append(new Step(c.code(), latchedMods));
    }

    /** 鼠标键点击 = 把该按钮作为鼠标步加入队列；队列里已有它则移除最后一处（再次点击取消）。
     *  A mouse-chip click adds that button as a mouse step, or removes its last occurrence when it
     *  is already queued (a second click cancels). */
    private void chipClicked(int button) {
        if (!EditorKeys.mouseStepAllowed(actions.get(target))) { problem = Problem.KEY_ONLY; clash = null; return; }
        for (int i = pending.size() - 1; i >= 0; i--) {
            if (pending.get(i).key() < 0 && -1 - pending.get(i).key() == button) {
                pending.remove(i);
                problem = null;
                clash = null;
                return;
            }
        }
        pending.add(new Step(EditorKeys.mouseStepKey(button), latchedMods));
        latchedMods = 0;
        problem = null;
        clash = null;
    }

    /** 操作条：删一步 / 默认 / 清除 / 确定绑定。 / The action bar: step back / default / clear / bind. */
    private void barClicked(int index) {
        if (panelBindings != null) return;
        switch (index) {
            case 0 -> { if (!pending.isEmpty()) pending.removeLast(); problem = null; clash = null; }
            case 1 -> EditorKeys.resetToDefault(actions.get(target));
            case 2 -> { pending.clear(); latchedMods = 0; problem = null; clash = null; }
            case 3 -> confirm();
            default -> { }
        }
    }

    /** 选中动作行并展开屏幕键盘：预填该动作当前触发序列，所见即所改。
     *  Select an action row and open the keyboard, pre-filled with its current trigger. */
    void selectRow(int index) {
        if (panelBindings != null || index < 0 || index >= actions.size()) return;
        target = index;
        pending.clear();
        pending.addAll(EditorKeys.sequence(actions.get(index)));
        latchedMods = 0;
        problem = null;
        clash = null;
        held.clear();
        h.setExpanded(true);
    }

    /** 收起录入：清空目标 / 队列 / 挂起修饰 / 按住的键。 / Collapse the recording: clear the target, the queue, the latched modifiers and the held keys. */
    void collapse() {
        if (panelBindings == null) resetRecording();
    }

    private void resetRecording() {
        target = -1;
        pending.clear();
        latchedMods = 0;
        problem = null;
        clash = null;
        held.clear();
        dragging = false;
    }

    int minExpandedWidth() { return MIN_EXPANDED_W; }

    // 录入状态的只读视图与操作条入口（包内：测试驱动状态机用）。
    // Read-only views of the recording state and the bar entry point (package-private: tests drive the state machine).
    List<Step> pending() { return List.copyOf(pending); }
    Problem problem() { return problem; }
    Action clash() { return clash; }
    void pressBar(int index) { if (target >= 0) barClicked(index); }

    // ── 列表滚动 / list scrolling ──

    private int listTop() { return h.cy() + EditorSettingsSegments.HEIGHT + SCOPE_GAP; }
    private int listBottom() { return h.h() - 8 - 24; }
    int visibleRows() { return Math.max(1, (listBottom() - listTop()) / ROW_H); }
    int maxScroll() { return Math.max(0, actions.size() - visibleRows()); }

    void wheel(double dy) {
        if (panelBindings == null) scroll = EditorSettingsScroll.clamp(scroll - (int) Math.signum(dy), maxScroll());
    }
    boolean dragging() { return dragging; }
    void stopDrag() { dragging = false; }

    void dragTo(double my) {
        int max = maxScroll();
        int travel = (listBottom() - listTop()) - thumbHeight();
        if (!dragging || max <= 0 || travel <= 0) return;
        scroll = EditorSettingsScroll.clamp(dragOffset + Math.round((float) (my - dragY) * max / travel), max);
    }

    private int thumbHeight() { return Math.max(12, (listBottom() - listTop()) * visibleRows() / actions.size()); }

    /** 滚动条滑块 {x, y, w, h}；渲染、命中、拖拽共用。 / Scrollbar thumb {x, y, w, h}; shared by rendering, hit-testing and dragging. */
    private int[] thumb(int listRight) {
        int track = listBottom() - listTop(), thumbH = thumbHeight(), max = maxScroll();
        int y = listTop() + (max > 0 ? (track - thumbH) * scroll / max : 0);
        return new int[]{listRight - SCROLL_STRIP + 2, y, EditorSettingsScroll.WIDTH, thumbH};
    }

    // ── 几何 / geometry ──

    private int listWidth(int left, int right) {
        return Math.max(76, Math.min(260, (right - left) / 3));
    }

    private int chipsX(int right) { return right - CHIPS_W; }

    /** 键帽单位尺寸：可用宽度 ÷ 最宽行（≈15.5 单位），钳制 6..24。
     *  Keycap unit: usable width ÷ the widest row (~15.5 units), clamped to 6..24. */
    private float unit(int left, int right) {
        int avail = (right - left) - 14 - listWidth(left, right) - 12 - CHIPS_W - 12 - 24;
        return Math.max(6f, Math.min(24f, (avail - 14) / 15.75f));
    }

    /** 键帽间距：小键帽缩到 1px 省宽。 / Cap gap: 1px for small caps. */
    static float gap(float unit) { return unit < 13f ? 1f : 2f; }

    /** 键盘网格总宽（像素，含键帽间距）。 / Keyboard grid width in pixels, gaps included. */
    static float gridWidth(float unit) {
        float gap = gap(unit), max = 0;
        for (var row : KEY_ROWS) {
            float w = 0;
            for (var c : row) w += c.w() * unit + gap;
            max = Math.max(max, w - gap);
        }
        return max;
    }

    private float keyboardLeft(int left, int right) { return chipsX(right) - 12 - gridWidth(unit(left, right)); }

    /** 操作栏：键盘下方一行；左缘不足或太靠下时停靠在列表下方并缩短按钮。
     *  The action bar: one row under the keyboard; when its left edge would not fit or it would fall
     *  off the bottom, it docks under the list with shorter buttons. */
    private KeyBar barGeometry(float keyboardBottom, int left, int listRight, int right) {
        int y = (int) keyboardBottom + 20;
        if (right - 254 < listRight + 6 || y + 16 > h.h() - 8) {
            int width = Math.min(59, Math.max(1, (right - left - 70 - 12) / 4));
            return new KeyBar(right - 4 * width - 12, listBottom() + 4, width, 4);
        }
        return new KeyBar(right - 254, y, 59, 6);
    }

    private record KeyBar(int left, int y, int width, int gap) {
        int x(int i) { return left + i * (width + gap); }
        boolean hit(int i, double mx, double my) {
            return mx >= x(i) && mx < x(i) + width && my >= y && my < y + 16;
        }
    }

    /** 虚拟键帽：显示文本、GLFW 键码（0 = 纯修饰开关）、宽度（键帽单位）、修饰位（非零 = 修饰开关）。
     *  A virtual keycap: label, GLFW code (0 = pure modifier toggle), width in keycap units, and the
     *  modifier bit (nonzero = a modifier toggle). */
    record Keycap(String label, int code, float w, int modBit) { }

    private static Keycap cap(String label, int code, float w, int modBit) { return new Keycap(label, code, w, modBit); }

    /** 无 F 行紧凑配列：Esc + 数字行 + 三行字母 + 底部修饰行，右缘塞下 Home 与方向键。Esc 键帽 = 清空当前选择
     *  （Esc 是编辑器保留键，不可绑）；左右修饰键帽共用同一开关位。
     *  No-F-row compact layout. The Esc cap clears the selection (Esc is a reserved editor key, not
     *  bindable); the left/right modifier caps share one toggle bit. */
    static final Keycap[][] KEY_ROWS = {
        { cap("Esc", 256, 1, 0), cap("`", 96, 1, 0), cap("1", 49, 1, 0), cap("2", 50, 1, 0), cap("3", 51, 1, 0),
          cap("4", 52, 1, 0), cap("5", 53, 1, 0), cap("6", 54, 1, 0), cap("7", 55, 1, 0), cap("8", 56, 1, 0),
          cap("9", 57, 1, 0), cap("0", 48, 1, 0), cap("-", 45, 1, 0), cap("=", 61, 1, 0), cap("Bksp", 259, 2, 0) },
        { cap("Tab", 258, 1.5f, 0), cap("Q", 81, 1, 0), cap("W", 87, 1, 0), cap("E", 69, 1, 0), cap("R", 82, 1, 0),
          cap("T", 84, 1, 0), cap("Y", 89, 1, 0), cap("U", 85, 1, 0), cap("I", 73, 1, 0), cap("O", 79, 1, 0),
          cap("P", 80, 1, 0), cap("[", 91, 1, 0), cap("]", 93, 1, 0), cap("\\", 92, 1.5f, 0) },
        { cap("Caps", 280, 1.75f, 0), cap("A", 65, 1, 0), cap("S", 83, 1, 0), cap("D", 68, 1, 0), cap("F", 70, 1, 0),
          cap("G", 71, 1, 0), cap("H", 72, 1, 0), cap("J", 74, 1, 0), cap("K", 75, 1, 0), cap("L", 76, 1, 0),
          cap(";", 59, 1, 0), cap("'", 39, 1, 0), cap("Enter", 257, 2.25f, 0) },
        { cap("Shift", 0, 2.25f, EditorKeys.MOD_SHIFT), cap("Z", 90, 1, 0), cap("X", 88, 1, 0), cap("C", 67, 1, 0),
          cap("V", 86, 1, 0), cap("B", 66, 1, 0), cap("N", 78, 1, 0), cap("M", 77, 1, 0), cap(",", 44, 1, 0),
          cap(".", 46, 1, 0), cap("/", 47, 1, 0), cap("Home", 268, 1.5f, 0), cap("Del", 261, 1, 0), cap("▲", 265, 1, 0) },
        { cap("Ctrl", 0, 1.5f, EditorKeys.MOD_CTRL), cap("Alt", 0, 1.25f, EditorKeys.MOD_ALT), cap("Space", 32, 6, 0),
          cap("Alt", 0, 1.25f, EditorKeys.MOD_ALT), cap("Ctrl", 0, 1.5f, EditorKeys.MOD_CTRL),
          cap("◀", 263, 1, 0), cap("▼", 264, 1, 0), cap("▶", 262, 1, 0) },
    };

    // ── 输入 / input ──

    void click(double mx, double my, int left, int right) {
        if (panelBindings != null) return;
        boolean open = target >= 0;
        int listRight = open ? left + listWidth(left, right) : right;
        int scopeHit = EditorSettingsSegments.hit(left, h.cy(), listRight - left, SCOPES.length, mx, my);
        if (scopeHit >= 0) {
            if (scope != SCOPES[scopeHit]) {
                collapse();
                h.setExpanded(false);
                scope = SCOPES[scopeHit];
                loadScope();
                scroll = 0;
            }
            return;
        }
        int top = listTop(), listBot = listBottom();
        if (open) {
            // 键盘区先于动作行：鼠标键 / 键帽 / 操作条。 / The keyboard area comes before the rows: chips / caps / bar.
            if (EditorKeys.mouseStepAllowed(actions.get(target))) {
                for (int m = 0; m < 3; m++) {
                    int chy = h.cy() + 2 + m * 24;
                    if (mx >= chipsX(right) && mx < chipsX(right) + CHIPS_W && my >= chy && my < chy + 20) { chipClicked(m); return; }
                }
            }
            float unit = unit(left, right), kx0 = keyboardLeft(left, right), ky = h.cy() + 2, gap = gap(unit);
            for (var row : KEY_ROWS) {
                float kx = kx0;
                for (var c : row) {
                    float w = c.w() * unit;
                    if (mx >= kx && mx < kx + w && my >= ky && my < ky + unit) { capClicked(c); return; }
                    kx += w + gap;
                }
                ky += unit + 3;
            }
            var bar = barGeometry(ky, left, listRight, right);
            for (int i = 0; i < 4; i++) if (bar.hit(i, mx, my)) { barClicked(i); return; }
        }
        if (maxScroll() > 0) {
            int[] sb = thumb(listRight);
            if (mx >= sb[0] && mx < sb[0] + sb[2] && my >= top && my < listBot) {
                if (my < sb[1]) scroll = Math.max(0, scroll - 3);
                else if (my >= sb[1] + sb[3]) scroll = Math.min(maxScroll(), scroll + 3);
                else { dragging = true; dragY = (float) my; dragOffset = scroll; }
                return;
            }
        }
        if (mx >= left && mx < listRight - SCROLL_STRIP && my >= top && my < Math.min(listBot, top + visibleRows() * ROW_H)) {
            selectRow(scroll + (int) ((my - top) / ROW_H));
            return;
        }
        if (open && mx >= left && mx < left + 64 && my >= listBot + 4 && my < listBot + 4 + COLLAPSE_H) {
            collapse();
            h.setExpanded(false);
        }
    }

    // ── 渲染 / rendering ──

    void render(GuiGraphics g, int mx, int my, int left, int right, int bottom) {
        Font font = h.font();
        boolean open = target >= 0;
        int listRight = open ? left + listWidth(left, right) : right;
        int top = listTop(), listBot = Math.min(listBottom(), bottom);
        tooltip = null;
        if (scroll > maxScroll()) scroll = maxScroll();

        // 作用域分段开关。 / The scope switch.
        segments(g, font, left, h.cy(), listRight - left, scopeLabels(), scope.ordinal(),
            EditorSettingsSegments.hit(left, h.cy(), listRight - left, SCOPES.length, mx, my));

        // 动作行：收起态带说明与键帽，展开态只留名称（其余在右侧录入）。
        // Action rows: name + description + keycaps when collapsed, names only while recording.
        int rowsRight = listRight - SCROLL_STRIP;
        g.enableScissor(left, top, listRight, listBot);
        for (int i = scroll; i < actions.size(); i++) {
            int ry = top + (i - scroll) * ROW_H;
            if (ry + ROW_H > listBot) break;
            Action action = actions.get(i);
            boolean selected = open && i == target;
            boolean hover = mx >= left && mx < rowsRight && my >= ry && my < ry + ROW_H - 2;
            panel(g, left, ry, rowsRight - left, ROW_H - 2, selected, hover);
            String name = name(action);
            if (open) {
                label(g, font, name, left + 8, ry + 7, rowsRight - left - 16, selected ? textBright() : hover ? text() : textMuted());
                continue;
            }
            var binding = binding(i);
            drawBinding(g, font, action, left, ry, rowsRight, binding);
            if (hover) {
                tooltip = name + " — " + description(action) + (binding.modified() ? "  ·  " + I18n.get(S + "keys.modified") : "");
            }
        }
        g.disableScissor();

        if (maxScroll() > 0) {
            int[] sb = thumb(listRight);
            scrollbar(g, sb[0], top, listBot - top, sb[1], sb[3], mx >= sb[0] && mx < sb[0] + sb[2] && my >= sb[1] && my < sb[1] + sb[3]);
        }

        String problemText = problemText();
        if (!open) {
            if (problemText != null) label(g, font, problemText, left, Math.min(bottom - 12, listBottom() + 6), right - left, error());
        } else {
            drawRecorder(g, font, mx, my, left, listRight, right);
            boolean collapseHover = mx >= left && mx < left + 64 && my >= listBottom() + 4 && my < listBottom() + 4 + COLLAPSE_H;
            button(g, font, left, listBottom() + 4, 64, COLLAPSE_H, I18n.get(S + "collapse"), ButtonState.NORMAL, collapseHover);
            if (problemText != null) {
                label(g, font, problemText, (int) keyboardLeft(left, right), hintY(left, listRight, right), right - (int) keyboardLeft(left, right), error());
            }
        }
        if (tooltip != null) g.renderTooltip(font, Component.literal(tooltip), mx, my);
    }

    /** 收起态的一行：名称、说明，右侧键帽样式的现值（放不下时退回单行文字），以及「已改默认」小点。
     *  A collapsed row: the name, the description, the binding as keycaps on the right (plain text
     *  when they do not fit) and a dot when the binding differs from the factory one. */
    private void drawBinding(GuiGraphics g, Font font, Action action, int left, int ry, int right, Binding binding) {
        boolean modified = binding.modified();
        List<String> labels = binding.labels();
        int group = 0;
        for (int i = 0; i < labels.size(); i++) group += (i > 0 ? font.width(ARROW) + 2 : 0) + keycapWidth(font, labels.get(i));
        int capRight = right - (modified ? 12 : 5);
        String name = name(action), desc = description(action);
        int textX = left + 8, descX = textX + font.width(name) + 8, descRight = labels.isEmpty() || group == 0 ? capRight : capRight - group - 8;
        if (labels.isEmpty()) {
            label(g, font, I18n.get(S + "keys.unbound"), descX, ry + 7, Math.max(0, capRight - descX), textFaint());
        } else if (group + 8 <= (right - left) / 2 && descRight - descX >= font.width("…")) {
            int x = capRight - group;
            for (int i = 0; i < labels.size(); i++) {
                if (i > 0) {
                    g.drawString(font, ARROW, x, ry + 8, textMuted(), false);
                    x += font.width(ARROW) + 2;
                }
                x += keycap(g, font, x, ry + 3, labels.get(i), false, false);
            }
            label(g, font, desc, descX, ry + 7, Math.max(0, descRight - descX), textMuted());
        } else {
            // 太窄：键帽组放不下，退回单行文字。 / Too narrow for the keycaps: fall back to one text line.
            label(g, font, String.join(" → ", labels), descX, ry + 7, Math.max(0, capRight - descX), text());
        }
        g.drawString(font, name, textX, ry + 7, textBright(), false);
        if (modified) g.fill(right - 8, ry + 8, right - 5, ry + 12, accent());
    }

    /** 键帽按绘制顺序编号，鼠标掩码 -1 表示整列隐藏。 / Caps use draw order. A mouse mask of -1 hides the column. */
    private Recorder recorder() {
        if (panelRecorder != null) return panelRecorder;
        int mouse = -1;
        if (EditorKeys.mouseStepAllowed(actions.get(target))) {
            mouse = 0;
            for (int m = 0; m < 3; m++) if (mouseQueued(m)) mouse |= 1 << m;
        }
        int shownMods = latchedMods;
        if (!pending.isEmpty()) shownMods |= pending.getLast().mods();
        var lit = new BitSet();
        int index = 0;
        for (var row : KEY_ROWS) {
            for (var c : row) {
                boolean pressed = c.modBit() != 0 ? (shownMods & c.modBit()) != 0
                    : c.code() != GLFW.GLFW_KEY_ESCAPE && pending.stream().anyMatch(st -> st.key() == c.code());
                lit.set(index++, pressed);
            }
        }
        String preview = EditorKeys.seqText(pending, MOUSE_NAMES)
            + (latchedMods != 0 ? (pending.isEmpty() ? "" : " → ") + EditorKeys.modsText(latchedMods) + "…" : "");
        return new Recorder(preview, mouse, lit);
    }

    /** 展开态右侧：鼠标三键、屏幕键盘、预览行、操作条。 / The right side while recording: mouse chips, the on-screen keyboard, the preview line and the bar. */
    private void drawRecorder(GuiGraphics g, Font font, int mx, int my, int left, int listRight, int right) {
        var recorder = recorder();
        float unit = unit(left, right), kx0 = keyboardLeft(left, right), gap = gap(unit);
        // 鼠标三键（竖排；仅支持鼠标步的动作显示）。 / Mouse chips (vertical; only for actions that take mouse steps).
        if (recorder.mouseMask() >= 0) {
            for (int m = 0; m < 3; m++) {
                int chy = h.cy() + 2 + m * 24;
                boolean hover = mx >= chipsX(right) && mx < chipsX(right) + CHIPS_W && my >= chy && my < chy + 20;
                boolean bound = (recorder.mouseMask() & (1 << m)) != 0;
                keycap(g, font, chipsX(right), chy, CHIPS_W, 20, MOUSE_NAMES.apply(m), bound, hover);
            }
        }
        int index = 0;
        float ky = h.cy() + 2;
        for (var row : KEY_ROWS) {
            float kx = kx0;
            for (var c : row) {
                float w = c.w() * unit;
                boolean hover = mx >= kx && mx < kx + w && my >= ky && my < ky + unit;
                boolean pressed = recorder.lit().get(index++);
                keycap(g, font, (int) kx, (int) ky, (int) w, (int) unit, c.label(), pressed, hover);
                kx += w + gap;
            }
            ky += unit + 3;
        }
        // 预览行：录入中的队列；挂起修饰以 … 收尾提示「下一步将带上」。
        // Preview line: the recording queue; latched modifiers trail with an ellipsis.
        String preview = I18n.get(S + "bind_label") + ": " + recorder.preview();
        label(g, font, preview, (int) kx0, (int) ky + 6, right - (int) kx0, accentBright());
        var bar = barGeometry(ky, left, listRight, right);
        String[] barLabels = {"bind_step_back", "reset_default", "bind_clear", "bind_confirm"};
        for (int i = 0; i < barLabels.length; i++) {
            button(g, font, bar.x(i), bar.y(), bar.width(), 16, I18n.get(S + barLabels[i]),
                i == 3 ? ButtonState.PRIMARY : ButtonState.NORMAL, bar.hit(i, mx, my));
        }
    }

    /** 冲突提示的 y：操作条下方，不与收起按钮同域。 / Where the clash message goes: right under the bar, clear of the collapse button. */
    private int hintY(int left, int listRight, int right) {
        float unit = unit(left, right);
        return (int) (h.cy() + 2 + KEY_ROWS.length * (unit + 3)) + 20 + 18;
    }

    private boolean mouseQueued(int button) {
        var live = EditorKeys.sequence(actions.get(target));
        for (var st : live) if (st.key() < 0 && -1 - st.key() == button) return true;
        for (var st : pending) if (st.key() < 0 && -1 - st.key() == button) return true;
        return false;
    }

    private String problemText() {
        if (problem == null) return null;
        return switch (problem) {
            case MAX_STEPS -> I18n.get(S + "bind_max_steps");
            case PAN_SINGLE -> I18n.get(P + "editorkeys.pan_hold_single");
            case KEY_ONLY -> I18n.get(P + "editorkeys.rebind_key_only");
            case RESERVED_KEY -> I18n.get(S + "bind_reserved_key");
            case CLASH -> I18n.get(S + "bind_conflict_with", I18n.get(P + clash.langKey));
        };
    }

    private void loadScope() {
        actions.clear();
        actions.addAll(actionsFor(scope));
    }

    private static String[] scopeLabels() {
        String[] out = new String[SCOPES.length];
        for (int i = 0; i < SCOPES.length; i++) out[i] = I18n.get(S + "keys.scope." + SCOPES[i].name().toLowerCase(java.util.Locale.ROOT));
        return out;
    }

    private static String name(Action action) { return I18n.get(P + action.langKey); }
    private static String description(Action action) { return I18n.get(P + action.langKey + ".desc"); }
}
