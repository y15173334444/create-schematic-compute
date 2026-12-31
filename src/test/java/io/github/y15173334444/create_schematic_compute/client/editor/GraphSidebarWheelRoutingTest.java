package io.github.y15173334444.create_schematic_compute.client.editor;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 图编辑器侧栏滚轮分发边界的回归：面板命中时纯横向事件（sy=0——触控板横滑、Windows 斜滑的
 * 横向分轴）照旧被吞（return true）但不得调用任何纵滚子函数（此前 {@code sy > 0 ? -1 : 1}
 * 把它当成「向下」一步，斜滑会在侧栏上多滚一帧）；面板未命中则原样放行，画布上的纯横向交给
 * GraphEditor 的双指平移。不用全局早退，也不靠 overFlyout（flyoutLeft 不含雷达面板）。
 * sy≠0 的既有行为与各面板优先级不变。Screen 层无法无头实例化，以源码锚钉住。
 * <p>Regressions for the sidebar's wheel routing boundary in the graph editor: a pure-X event
 * inside a hit panel (sy=0 — a horizontal trackpad slide or the x half of a Windows split
 * diagonal) is still swallowed (return true) but must call no vertical scroller (it used to read
 * as "down one" via {@code sy > 0 ? -1 : 1}, so a diagonal slide scrolled the sidebar once
 * more); outside the panels it passes through untouched so a pure-X on the canvas reaches
 * GraphEditor's two-finger pan. No global early return and no reliance on overFlyout
 * (flyoutLeft omits the radar panels). The sy≠0 behaviour and every panel's priority are
 * unchanged. Screens cannot be built headless, so the routing is pinned by source anchors.</p>
 */
class GraphSidebarWheelRoutingTest {

    private static final String SIDEBAR = "src/main/java/io/github/y15173334444/create_schematic_compute/client/editor/GraphSidebar.java";
    private static final String EDITOR = "src/main/java/io/github/y15173334444/create_schematic_compute/client/editor/GraphEditor.java";
    private static final String SCROLL = "boolean mouseScrolled(double mx, double my, double sy)";
    /** mouseScrolled 体内全部纵滚子调用（MONITOR 的 perfReportScroll 原有守卫，不在其中）。
     *  Every vertical scroller call inside mouseScrolled (the MONITOR report already guarded). */
    private static final String[] VERTICAL_CALLS = {
        "radarVisual.scrollWheel(mx, my, sy)", "radarScan.scrollWheel(mx, my, sy)",
        "blockSettingsPage.scrollWheel(mx, my, sy)", "monitorSettings.scrollWheel(mx, my, sy)",
        "amplifierMonitor.scrollWheel(mx, my, sy)", "displayTools.scrollWheel(mx, my, sy)",
        "ed.renderer.scrollMenu((float) (-sy * 14))", "ed.console.core.scrollOutput(sy)",
    };

    private static String read(String file) throws Exception {
        return Files.readString(Path.of(file));
    }

    /** 取方法体（花括号配平）。 / Extract a method body by brace matching. */
    private static String body(String file, String signature) throws Exception {
        String src = read(file);
        int s = src.indexOf(signature);
        assertTrue(s >= 0, "签名缺失 / signature missing in " + file);
        int open = src.indexOf('{', s);
        int depth = 0;
        for (int i = open; i < src.length(); i++) {
            char c = src.charAt(i);
            if (c == '{') depth++;
            else if (c == '}' && --depth == 0) return src.substring(open + 1, i);
        }
        throw new AssertionError("方法体未闭合 / unclosed body in " + file);
    }

    private static int count(String hay, String needle) {
        return hay.split(needle, -1).length - 1;
    }

    /** 语句 / 块条件文本：从 open 处的 `{` 或语句起点往前到上一个 `;` `{` `}` 之间。
     *  The condition text before a `{` at open: back to the previous `;` / `{` / `}`. */
    private static String conditionBefore(String s, int open) {
        int k = Math.max(s.lastIndexOf(';', open), Math.max(s.lastIndexOf('{', open - 1), s.lastIndexOf('}', open - 1)));
        return s.substring(k + 1, open);
    }

    /** call 必须被 {@code sy != 0} 守卫——单语句 {@code if (… sy != 0 …) call;} 或所在的最近
     *  `{` 块以 sy != 0 为条件。 / The call must be guarded by {@code sy != 0}, either as a
     *  single-line {@code if (… sy != 0 …) call;} or inside a nearest `{` block conditioned on it. */
    private static void assertGuardedByVertical(String b, String call) {
        int i = b.indexOf(call);
        assertTrue(i >= 0, "缺少纵滚子调用 / missing scroller call: " + call);
        String prefix = conditionBefore(b, i).trim();
        if (prefix.startsWith("if (") && prefix.contains("sy != 0")) return;   // 单语句守卫 / single-statement guard
        int depth = 0;
        for (int j = i - 1; j >= 0; j--) {
            char c = b.charAt(j);
            if (c == '}') depth++;
            else if (c == '{') {
                if (depth == 0) {
                    String cond = conditionBefore(b, j);
                    assertTrue(cond.contains("sy != 0"),
                        call + " 未被 sy != 0 守卫 / not guarded by sy != 0: [" + cond.trim() + "]");
                    return;
                }
                depth--;
            }
        }
        fail(call + " 既无单语句守卫也不在守卫块内 / neither a guarded statement nor inside a guarded block");
    }

    private static void assertBefore(String body, String first, String second) {
        int a = body.indexOf(first), b = body.indexOf(second);
        assertTrue(a >= 0, "缺少 " + first);
        assertTrue(b >= 0, "缺少 " + second);
        assertTrue(a < b, "顺序错：" + first + " 应在 " + second + " 之前 / wrong order");
    }

    @Test
    @DisplayName("面板命中时纯横向事件吞掉但不调用任何纵滚子函数 / a pure-X inside a hit panel is swallowed and calls no vertical scroller")
    void pureXInsidePanelsIsSwallowedWithoutScrolling() throws Exception {
        String b = body(SIDEBAR, SCROLL);
        for (String call : VERTICAL_CALLS) assertGuardedByVertical(b, call);
        // MONITOR 报告滚动原有守卫保留 / the MONITOR report scroll keeps its own guard
        assertGuardedByVertical(b, "perfReportScroll = (int) Math.clamp(");
    }

    @Test
    @DisplayName("画布上的纯横向穿过侧栏：未命中照旧 return false，无全局早退 / a pure-X on the canvas passes through: misses still return false, no global early return")
    void canvasPureXPassesThrough() throws Exception {
        String b = body(SIDEBAR, SCROLL);
        assertTrue(b.stripTrailing().endsWith("return false;"), "方法末尾仍放行 / the method still ends by passing through");
        assertTrue(b.contains("if (!inRect(p, mx, my)) return false;"), "监视面板未命中放行 / a MONITOR miss passes through");
        assertFalse(b.contains("sy == 0"), "不得有 sy == 0 的全局早退 / no global sy == 0 early return");
        assertFalse(b.stripLeading().startsWith("if (sy"), "首条语句不得是按 sy 的早退 / the first statement must not early-return on sy");
        // 文件导入列表：命中前两处早退保留，命中后仍 return true / files list: both early-outs kept, a hit still returns true
        String f = body(SIDEBAR, "boolean filesScrollWheel(double mx, double my, double sy)");
        assertEquals(2, count(f, "return false;"));
        assertTrue(f.stripTrailing().endsWith("return true;"));
        assertTrue(f.contains("filesScroll += ScrollPan.rowStep(sy);"), "纯横向 = 0 行 / pure-X is 0 rows");
        assertFalse(f.contains("sy > 0 ? -1 : 1"), "符号化翻行已除 / the sign-only paging is gone");
    }

    @Test
    @DisplayName("不靠 overFlyout（flyoutLeft 不含雷达） / no reliance on overFlyout (flyoutLeft omits the radar panels)")
    void noFlyoutShortcut() throws Exception {
        assertFalse(body(SIDEBAR, SCROLL).contains("overFlyout"));
    }

    @Test
    @DisplayName("sy≠0 的消费与优先级原样：9 处 return true、各面板顺序不变 / sy≠0 consumption and priority kept: nine return-true sites, panel order unchanged")
    void existingConsumptionAndOrderKept() throws Exception {
        String b = body(SIDEBAR, SCROLL);
        assertEquals(9, count(b, "return true;"), "每个命中分支仍消费 / every hit branch still consumes");
        assertBefore(b, "if (open == Section.RADAR_VISUAL || open == Section.RADAR_SCAN)", "if (open == Section.BLOCK_PANEL)");
        assertBefore(b, "if (open == Section.BLOCK_PANEL)", "if (open == Section.MONITOR_SETTINGS)");
        assertBefore(b, "if (open == Section.MONITOR_SETTINGS)", "if (open == Section.AMPLIFIER_MONITOR)");
        assertBefore(b, "if (open == Section.AMPLIFIER_MONITOR)", "if (open == Section.GRAPH && inlineTools() != null)");
        assertBefore(b, "if (open == Section.GRAPH && inlineTools() != null)", "if (open == Section.NODES && ed.renderer.isMenuHit(mx, my))");
        assertBefore(b, "if (open == Section.NODES && ed.renderer.isMenuHit(mx, my))", "if (filesScrollWheel(mx, my, sy)) return true;");
        assertBefore(b, "if (filesScrollWheel(mx, my, sy)) return true;", "if (open == Section.MONITOR)");
        assertBefore(b, "if (open == Section.MONITOR)", "if (open == Section.TERMINAL)");
        // 终端分支在**末尾**的放行之前（MONITOR 内部的未命中早退是另一处，不算）/ the TERMINAL branch
        // precedes the final pass-through (the MONITOR miss early-out is a separate one)
        assertTrue(b.indexOf("if (open == Section.TERMINAL)") < b.lastIndexOf("return false;"),
            "终端分支应先于末尾的放行 / the TERMINAL branch must precede the final pass-through");
        // 每个子调用仍在：sy≠0 时照旧滚 / every scroller is still called when sy≠0
        for (String call : VERTICAL_CALLS) assertTrue(b.contains(call), "子调用丢失 / scroller lost: " + call);
    }

    @Test
    @DisplayName("GraphEditor 只在侧栏返回 true 时截流，false 则继续到双指平移 / GraphEditor stops only on true and otherwise reaches the pan")
    void graphEditorOnlyStopsOnTrue() throws Exception {
        String b = body(EDITOR, "public boolean mouseScrolled(double mx, double my, double sx, double sy)");
        assertBefore(b, "if (sidebar.mouseScrolled(mx, my, sy)) return true;", "scrollPan.isTrackpad(sx, sy)");
        assertFalse(b.contains("sidebar.mouseScrolled(mx, my, sy);"), "不得无条件吞掉 / must not swallow unconditionally");
    }
}
