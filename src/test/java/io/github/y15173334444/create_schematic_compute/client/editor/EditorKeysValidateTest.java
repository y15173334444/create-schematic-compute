package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.editor.EditorKeys.Action;
import io.github.y15173334444.create_schematic_compute.client.editor.EditorKeys.Step;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 绑定校验的契约：{@code validate} 与 {@code setSequence} 处处同判，被挡下时点名占位的动作，
 * 且出厂默认值可以公开读取（设置页据此标出「已改默认」）。
 * The binding-validation contract: {@code validate} and {@code setSequence} agree everywhere, a
 * refusal names the action in the way, and the factory defaults are readable (the settings page
 * marks bindings that differ from them).
 */
class EditorKeysValidateTest {

    @TempDir
    Path tempDir;

    @BeforeEach
    void resetToDefaults() {
        EditorKeys.setConfigPathForTest(tempDir.resolve("config.properties").toString());
        EditorKeys.reloadForTest();
    }

    private static List<Step> letters(int count) {
        var out = new java.util.ArrayList<Step>();
        for (int i = 0; i < count; i++) out.add(new Step(65 + i, 0));
        return out;
    }

    @Test
    void factoryStateMatchesThePublicDefaults() {
        for (var a : Action.values()) assertEquals(EditorKeys.defaultSequence(a), EditorKeys.sequence(a), a.name());
    }

    @Test
    void prefixClashNamesTheBindingInTheWay() {
        var ctrlZ = List.of(new Step(90, EditorKeys.MOD_CTRL)); // 已被「撤销」占用 / already taken by Undo
        var verdict = EditorKeys.validate(Action.REDO, ctrlZ);
        assertEquals(EditorKeys.Status.PREFIX_CLASH, verdict.status());
        assertEquals(Action.UNDO, verdict.clash());
        // setSequence 同判，且拒绝时数据不动 / setSequence agrees and leaves the data untouched
        assertFalse(EditorKeys.setSequence(Action.REDO, ctrlZ));
        assertEquals(EditorKeys.defaultSequence(Action.REDO), EditorKeys.sequence(Action.REDO));
    }

    @Test
    void panKeyExclusivityNamesTheActionInTheWay() {
        assertTrue(EditorKeys.setSequence(Action.PAN, List.of(new Step(32, 0)))); // Space becomes the pan hold key
        var verdict = EditorKeys.validate(Action.UNDO, List.of(new Step(32, 0)));
        assertEquals(EditorKeys.Status.PAN_KEY_TAKEN, verdict.status());
        assertEquals(Action.PAN, verdict.clash());
        // 反向：给 PAN 换一个已被占用的键，点名占用者 / the other way round: a taken key refuses PAN and names its user
        var reverse = EditorKeys.validate(Action.PAN, List.of(new Step(90, 0)));
        assertEquals(EditorKeys.Status.PAN_KEY_TAKEN, reverse.status());
        assertEquals(Action.UNDO, reverse.clash());
    }

    @Test
    void eachRuleReportsItsOwnCategory() {
        assertEquals(EditorKeys.Status.EMPTY, EditorKeys.validate(Action.UNDO, List.of()).status());
        assertEquals(EditorKeys.Status.TOO_MANY, EditorKeys.validate(Action.UNDO, letters(5)).status());
        assertEquals(EditorKeys.Status.PAN_SINGLE, EditorKeys.validate(Action.PAN, letters(2)).status());
        assertEquals(EditorKeys.Status.MOUSE_NOT_ALLOWED,
            EditorKeys.validate(Action.BOX_SELECT, List.of(new Step(EditorKeys.mouseStepKey(0), 0))).status());
        assertEquals(EditorKeys.Status.OK, EditorKeys.validate(Action.UNDO, List.of(new Step(75, EditorKeys.MOD_CTRL))).status());
        assertEquals(EditorKeys.Status.OK, EditorKeys.validate(Action.UNDO, letters(4)).status());
        assertEquals(EditorKeys.Status.EMPTY, EditorKeys.validate(Action.UNDO, null).status());
    }

    @Test
    void validateAndSetSequenceAgreeForEveryActionAndCandidate() {
        List<List<Step>> candidates = List.of(
            List.<Step>of(),
            List.of(new Step(65, 0)),
            List.of(new Step(65, EditorKeys.MOD_CTRL)),
            List.of(new Step(90, EditorKeys.MOD_CTRL)),
            List.of(new Step(258, 0), new Step(EditorKeys.mouseStepKey(0), 0)),
            List.of(new Step(EditorKeys.mouseStepKey(1), 0)),
            List.of(new Step(65, 0), new Step(66, 0)),
            letters(5),
            List.of(new Step(261, 0)),
            List.of(new Step(32, 0)));
        int accepted = 0, refused = 0;
        for (var a : Action.values()) {
            for (var seq : candidates) {
                boolean expected = EditorKeys.validate(a, seq).ok();
                EditorKeys.reloadForTest();
                boolean actual = EditorKeys.setSequence(a, seq);
                assertEquals(expected, actual, a + " " + seq);
                if (actual) {
                    assertEquals(seq, EditorKeys.sequence(a));
                    accepted++;
                } else {
                    refused++;
                }
            }
        }
        assertTrue(accepted > 0 && refused > 0, accepted + " accepted, " + refused + " refused");
    }
}
