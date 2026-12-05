package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.editor.EditorKeys.Action;
import io.github.y15173334444.create_schematic_compute.client.editor.EditorKeys.Scope;
import io.github.y15173334444.create_schematic_compute.client.editor.EditorKeys.Step;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 键位页录入状态机的契约（无头：桩宿主、真实 {@link EditorKeys}）。覆盖物理按键录入的边界：
 * 修饰键挂起且左右共用一位、按住只算一步、Esc 与 F 行不可绑、物理步与鼠标步交错、
 * 冲突点名、确定 / 解绑 / 恢复默认、收起清空。
 * The key page's recording state machine (headless: a stub host over the real
 * {@link EditorKeys}). Covers the physical-recording rules: modifiers latch and share one bit for
 * left and right, a held key counts once, Esc and the F row cannot be bound, physical and mouse
 * steps interleave, clashes name the other action, and bind / unbind / default / collapse.
 */
class EditorSettingsKeysTabTest {

    @TempDir
    Path tempDir;

    private Stub host;
    private EditorSettingsKeysTab tab;

    @BeforeEach
    void setUp() {
        EditorKeys.setConfigPathForTest(tempDir.resolve("config.properties").toString());
        EditorKeys.reloadForTest();
        host = new Stub();
        tab = new EditorSettingsKeysTab(host);
    }

    @AfterEach
    void tearDown() {
        EditorKeys.reloadForTest();
    }

    @Test
    void scopesPartitionTheActionsLikeTheEngine() {
        assertEquals(12, EditorSettingsKeysTab.actionsFor(Scope.GRAPH).size());
        assertEquals(10, EditorSettingsKeysTab.actionsFor(Scope.PIXEL).size());
        assertEquals(21, EditorSettingsKeysTab.actionsFor(Scope.NBS).size());
        var all = new ArrayList<Action>();
        for (var scope : Scope.values()) all.addAll(EditorSettingsKeysTab.actionsFor(scope));
        assertEquals(Action.values().length, all.size());
        assertTrue(all.containsAll(List.of(Action.values())));
    }

    @Test
    void modifierKeysLatchAndLeftAndRightShareOneBit() {
        tab.selectRow(row(Action.UNDO));
        assertTrue(tab.recording());
        assertTrue(host.expanded);
        tab.pressBar(2); // 清掉预填的现绑定 / drop the pre-filled binding
        tab.recordKey(GLFW.GLFW_KEY_LEFT_CONTROL, 0);
        assertEquals(List.of(), tab.pending()); // 修饰键只挂起，不入列 / a modifier only latches
        tab.recordKey(GLFW.GLFW_KEY_Z, 0);
        assertEquals(List.of(new Step(90, EditorKeys.MOD_CTRL)), tab.pending());
        tab.recordKey(GLFW.GLFW_KEY_RIGHT_CONTROL, 0); // 右 Ctrl 与左 Ctrl 是同一个开关 / right Ctrl is the same toggle
        tab.recordKey(GLFW.GLFW_KEY_Y, 0);
        assertEquals(List.of(new Step(90, EditorKeys.MOD_CTRL), new Step(89, EditorKeys.MOD_CTRL)), tab.pending());
    }

    @Test
    void modifiersHeldOnTheKeyboardAlsoRideWithTheStep() {
        tab.selectRow(row(Action.IDLE_TOGGLE)); // 出厂未绑，队列为空 / unbound by default, so the queue starts empty
        tab.recordKey(GLFW.GLFW_KEY_K, EditorKeys.MOD_CTRL);
        assertEquals(List.of(new Step(75, EditorKeys.MOD_CTRL)), tab.pending());
        tab.recordKey(GLFW.GLFW_KEY_K, EditorKeys.MOD_CTRL); // 挂起修饰随步入列后复位 / latched mods clear with the step
        tab.releaseKey(GLFW.GLFW_KEY_K);
        tab.recordKey(GLFW.GLFW_KEY_K, 0);
        assertEquals(new Step(75, 0), tab.pending().get(1));
    }

    @Test
    void aHeldKeyCountsOnce() {
        tab.selectRow(row(Action.IDLE_TOGGLE));
        tab.recordKey(GLFW.GLFW_KEY_A, 0);
        tab.recordKey(GLFW.GLFW_KEY_A, 0); // 系统的重复触发 / the OS repeat
        assertEquals(1, tab.pending().size());
        tab.releaseKey(GLFW.GLFW_KEY_A);
        tab.recordKey(GLFW.GLFW_KEY_A, 0); // 松开再按才算新的一步 / a new press after release is a new step
        assertEquals(2, tab.pending().size());
    }

    @Test
    void escAndTheFRowAreRefusedWithAHint() {
        tab.selectRow(row(Action.IDLE_TOGGLE));
        tab.recordKey(GLFW.GLFW_KEY_F5, 0);
        tab.recordKey(GLFW.GLFW_KEY_F12, 0);
        tab.recordKey(GLFW.GLFW_KEY_ESCAPE, 0);
        assertEquals(List.of(), tab.pending());
        assertEquals(EditorSettingsKeysTab.Problem.RESERVED_KEY, tab.problem());
        tab.recordKey(GLFW.GLFW_KEY_A, 0); // 提示随下一次成功录入清除 / the hint clears on the next good step
        assertNull(tab.problem());
        assertTrue(EditorSettingsKeysTab.reservedKey(GLFW.GLFW_KEY_F25));
        assertFalse(EditorSettingsKeysTab.reservedKey(GLFW.GLFW_KEY_F25 + 1));
        assertFalse(EditorSettingsKeysTab.reservedKey(GLFW.GLFW_KEY_TAB));
    }

    @Test
    void physicalStepsInterleaveAfterMouseSteps() {
        tab.selectRow(row(Action.DELETE_WIRE)); // Tab → 左键 / Tab → left-click
        tab.recordKey(GLFW.GLFW_KEY_A, 0);
        assertEquals(List.of(new Step(258, 0), new Step(-1, 0), new Step(65, 0)), tab.pending());
    }

    @Test
    void confirmBindsAndNamesTheActionInTheWay() {
        tab.selectRow(row(Action.REDO));
        tab.pressBar(2);
        tab.recordKey(GLFW.GLFW_KEY_LEFT_CONTROL, 0);
        tab.recordKey(GLFW.GLFW_KEY_Z, 0);
        tab.confirm();
        assertEquals(EditorSettingsKeysTab.Problem.CLASH, tab.problem());
        assertEquals(Action.UNDO, tab.clash());
        // 被拒时现有绑定不动 / a refusal leaves the live binding alone
        assertEquals(EditorKeys.defaultSequence(Action.REDO), EditorKeys.sequence(Action.REDO));

        tab.pressBar(2);
        tab.recordKey(GLFW.GLFW_KEY_LEFT_CONTROL, 0);
        tab.recordKey(GLFW.GLFW_KEY_K, 0);
        tab.confirm();
        assertNull(tab.problem());
        assertEquals(List.of(new Step(75, EditorKeys.MOD_CTRL)), EditorKeys.sequence(Action.REDO));
        // 成功后预填当前生效触发（所见即所改） / on success the live trigger pre-fills the recording
        assertEquals(EditorKeys.sequence(Action.REDO), tab.pending());
    }

    @Test
    void anEmptyQueueConfirmsAsUnbindAndDefaultRestoresIt() {
        tab.selectRow(row(Action.UNDO));
        tab.pressBar(2);
        tab.confirm();
        assertTrue(EditorKeys.sequence(Action.UNDO).isEmpty());
        assertTrue(tab.recording()); // 确定后仍留在录入里，方便接着绑下一个 / recording stays open for the next action
        tab.pressBar(1);
        assertEquals(EditorKeys.defaultSequence(Action.UNDO), EditorKeys.sequence(Action.UNDO));
    }

    @Test
    void collapseClearsTheRecording() {
        tab.selectRow(row(Action.IDLE_TOGGLE));
        tab.recordKey(GLFW.GLFW_KEY_F5, 0);
        tab.recordKey(GLFW.GLFW_KEY_A, 0);
        tab.collapse();
        assertFalse(tab.recording());
        assertEquals(List.of(), tab.pending());
        assertNull(tab.problem());
        // 收起后物理按键不再被录入 / after collapsing, physical keys are no longer recorded
        tab.recordKey(GLFW.GLFW_KEY_B, 0);
        assertEquals(List.of(), tab.pending());
    }

    @Test
    void theStepCapAndThePanRuleReportTheirOwnHints() {
        tab.selectRow(row(Action.IDLE_TOGGLE));
        for (int key = GLFW.GLFW_KEY_A; key < GLFW.GLFW_KEY_A + EditorKeys.MAX_STEPS; key++) {
            tab.recordKey(key, 0);
            tab.releaseKey(key);
        }
        tab.recordKey(GLFW.GLFW_KEY_B + 10, 0);
        assertEquals(EditorSettingsKeysTab.Problem.MAX_STEPS, tab.problem());
        assertEquals(EditorKeys.MAX_STEPS, tab.pending().size());

        tab.selectRow(row(Action.PAN));
        assertEquals(List.of(new Step(-1, 0)), tab.pending()); // 出厂 = 左键拖动 / factory: left-drag
        tab.recordKey(GLFW.GLFW_KEY_A, 0);
        assertEquals(EditorSettingsKeysTab.Problem.PAN_SINGLE, tab.problem());
    }

    private static int row(Action action) {
        return EditorSettingsKeysTab.actionsFor(action.scope).indexOf(action);
    }

    /** 最小宿主：只提供尺寸与展开标志，不需要字体或 Minecraft 环境。
     *  A minimal host: sizes and the expanded flag only; no font, no Minecraft environment. */
    private static final class Stub implements EditorSettingsHost {
        boolean expanded;

        @Override public int w() { return 854; }
        @Override public int h() { return 480; }
        @Override public net.minecraft.client.gui.Font font() { return null; }
        @Override public boolean expanded() { return expanded; }
        @Override public void setExpanded(boolean v) { expanded = v; }
        @Override public int slide() { return 0; }
        @Override public void collapseExpanded() { }
        @Override public int cy() { return 32; }
    }
}
