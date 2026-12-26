package io.github.y15173334444.create_schematic_compute.graph;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * validate 双份 parseScript 去重批（known-open-issues 条目「validate 双份 parseScript」，
 * 2026-10-31 拍板）的等价锚：{@code validate(src, pre)} 复用同文本预解析产物时，徽章面
 * 必须与单参形**逐条相同**（parseScript 确定性）；产物不匹配时回退内部解析、同样等价。
 * Equivalence anchors for the validate double-parse dedup batch: reusing a matching
 * pre-parsed artifact must yield the exact same issue list as the one-arg form
 * (parseScript is deterministic); a mismatched artifact falls back and stays identical.
 */
class FormulaValidateDedupTest {

    private static final String CLEAN = "x + 1";
    private static final String BROKEN = "sin( PI +";
    private static final String CONTROL_FLOW = "if (x > 0) { @out a = x } else { @out a = 0 - x }";

    @Test
    @DisplayName("复用同文本产物：三种脚本的徽章面与单参形逐条相同 / reuse = identical issues")
    void reuseYieldsIdenticalIssues() {
        for (String src : new String[]{CLEAN, BROKEN, CONTROL_FLOW}) {
            var pre = FormulaParser.parseScript(src);
            List<FormulaParser.FormulaIssue> with = FormulaParser.validate(src, pre);
            List<FormulaParser.FormulaIssue> plain = FormulaParser.validate(src);
            assertEquals(plain, with, "reusing a matching artifact must not change the badge surface: " + src);
        }
    }

    @Test
    @DisplayName("产物不匹配：回退内部解析、徽章面不变 / mismatch falls back, identical issues")
    void mismatchFallsBack() {
        var pre = FormulaParser.parseScript(CLEAN); // 产物来自另一段文本 / artifact of another text
        for (String src : new String[]{BROKEN, CONTROL_FLOW}) {
            assertEquals(FormulaParser.validate(src),
                FormulaParser.validate(src, pre),
                "a stale artifact must fall back to the internal parse: " + src);
        }
    }

    @Test
    @DisplayName("每处括号错误只提示一次 / each unmatched parenthesis is reported once")
    void reportEachParenIssueOnce() {
        for (String src : List.of("1 + (2", BROKEN, "1)")) {
            var parsed = FormulaParser.parseScript(src);
            assertEquals(1, parsed.issues.size(), src);
            assertEquals(FormulaParser.Severity.ERROR, parsed.issues.getFirst().severity());
            assertAll(src,
                () -> assertEquals(parsed.issues, FormulaParser.validate(src)),
                () -> assertEquals(parsed.issues, FormulaParser.validate(src, parsed)));
        }
    }

    @Test
    @DisplayName("保留不同位置的同类错误和其他语法问题 / keep distinct locations and unrelated syntax issues")
    void keepSeparatePositionsAndOtherIssues() {
        String src = "1))\n}";
        var parsed = FormulaParser.parseScript(src);
        for (var issues : List.of(FormulaParser.validate(src), FormulaParser.validate(src, parsed))) {
            assertEquals(3, issues.size(), issues::toString);
            assertEquals(List.of(1, 2), issues.stream().filter(i -> i.line() == 0)
                .map(FormulaParser.FormulaIssue::col).toList());
            assertTrue(issues.stream().anyMatch(i -> i.line() == 1 && i.message().contains("右大括号")));
        }
    }

    @Test
    @DisplayName("接线源锚：编辑器解析+校验共享一份产物 / wiring: editor shares one artifact")
    void wiringSharesArtifact() throws Exception {
        String factory = Files.readString(Path.of(
            "src/main/java/io/github/y15173334444/create_schematic_compute/client/editor/NodeEditStateFactory.java"));
        assertTrue(factory.contains("validate(node.formula, initScript)"),
            "the init path must pass the fresh parse to the validator");
        assertTrue(factory.contains("validate(sanitized, res)"),
            "the per-keystroke responder must pass the fresh parse to the validator");
        assertFalse(factory.contains("validate(sanitized)"),
            "the bare double-parse call must be gone");
        String renderer = Files.readString(Path.of(
            "src/main/java/io/github/y15173334444/create_schematic_compute/client/editor/NodeRenderer.java"));
        assertTrue(renderer.contains("validate(n.formula, cached)"),
            "the badge path must reuse the node's cached parse when fresh");
    }
}
