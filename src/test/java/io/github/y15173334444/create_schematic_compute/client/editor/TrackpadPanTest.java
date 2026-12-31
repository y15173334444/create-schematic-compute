package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.NbsLaneGrid;
import io.github.y15173334444.create_schematic_compute.client.NbsPianoRoll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 触控板双指 X/Y 平移回归（NBS 卷帘 + 分层视图的行为，与三个编辑器的滚轮分发锚）：
 * 两轴小数增量按值同时消费、不锁轴、不改作品、边界正确；纯横向事件在 Alt / Alt+Ctrl 悬停时
 * 不触发微调、在像素画布不缩小；菜单 / 侧栏 / 弹窗 / 修饰键的既有优先级保留在平移之前；
 * (0,0) 与非有限增量在入口整条吞掉。Screen 层无法无头实例化，分发以源码锚钉住。
 * <p>Two-finger X/Y pan regressions (NBS roll + lane-view behaviour, plus the scroll routing
 * anchors of all three editors): both axes consume their fractional deltas by value at once,
 * never axis-locked, never touching the work, clamped correctly; a pure-X event triggers no
 * nudge under Alt / Alt+Ctrl and never zooms the pixel canvas; the existing menu / sidebar /
 * dialog / modifier priorities stay ahead of the pan; (0,0) and non-finite deltas are swallowed
 * at the entry. Screens cannot be built headless, so the routing is pinned by source anchors.</p>
 */
class TrackpadPanTest {

    private static final String BASE = "src/main/java/io/github/y15173334444/create_schematic_compute/";
    private static final String SIGNATURE = "public boolean mouseScrolled(double mx, double my, double sx, double sy)";
    /** Windows 精密触摸板一帧 / one Windows precision-touchpad frame (1/120 notch). */
    private static final double FRAME = 1.0 / 120.0;
    /** 分层视图行高（LANE_ROW_H）/ the lane-view row height (LANE_ROW_H). */
    private static final int LANE_ROW_H = 20;

    private static String read(String file) throws Exception {
        return Files.readString(Path.of(BASE + file));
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

    private static void assertBefore(String body, String first, String second) {
        int a = body.indexOf(first), b = body.indexOf(second);
        assertTrue(a >= 0, "缺少 " + first);
        assertTrue(b >= 0, "缺少 " + second);
        assertTrue(a < b, "顺序错：" + first + " 应在 " + second + " 之前 / wrong order");
    }

    // ══════════════ 卷帘 / NbsPianoRoll ══════════════

    @Test
    @DisplayName("卷帘 pan：横 = 时间轴、纵 = 键轴，一条合并事件两轴同时动 / roll pan: x = time, y = key, both move on one merged event")
    void rollPanMovesTimeAndPitchTogether() {
        NbsPianoRoll roll = new NbsPianoRoll();
        roll.setScrollTick(100f);                       // pxPerTick=10 → 4.8 tick/刻度；pxPerKey=9 → 48/9 键/刻度
        assertTrue(roll.pan(0.5, 0.5));
        assertEquals(100f + 2.4f, roll.scrollTick(), 1e-4f, "横 +0.5 刻度 → 时间轴前进 / x +0.5 notch advances time");
        assertEquals(60f + 0.5f * 48f / 9f, roll.viewTopKey(), 1e-4f, "纵 +0.5 刻度 → 视口上移到更高音 / y +0.5 notch moves up in pitch");
    }

    @Test
    @DisplayName("卷帘 pan 保留小数：24 帧 1/120 的纯竖滑只推 1.067 键，时间轴不动 / roll pan keeps fractions: 24 frames of 1/120 shift pitch by 1.067 keys, time untouched")
    void rollPanKeepsFractionalDeltas() {
        NbsPianoRoll roll = new NbsPianoRoll();
        roll.setScrollTick(100f);
        for (int i = 0; i < 24; i++) assertTrue(roll.pan(0, FRAME));
        assertEquals(100f, roll.scrollTick(), 0f, "纯竖滑不动时间轴 / a pure vertical slide leaves time alone");
        assertEquals(60f + 24 * (48.0 / 120.0) / 9.0, roll.viewTopKey(), 1e-4f, "小数增量逐帧累积 / fractional deltas accumulate frame by frame");
    }

    @Test
    @DisplayName("卷帘 pan 反向：负向增量向后退、向低音 / roll pan reversed: negative deltas go back in time and down in pitch")
    void rollPanReverse() {
        NbsPianoRoll roll = new NbsPianoRoll();
        roll.setScrollTick(100f);
        roll.setViewTopKey(70f);
        roll.pan(-0.3, -0.3);
        assertEquals(100f - 1.44f, roll.scrollTick(), 1e-4f);
        assertEquals(70f - 1.6f, roll.viewTopKey(), 1e-4f);
    }

    @Test
    @DisplayName("卷帘 pan 边界：键轴钳 2..92，时间轴下界 0 / roll pan clamps: key axis 2..92, time floor 0")
    void rollPanClampsPitchAndTime() {
        NbsPianoRoll roll = new NbsPianoRoll();
        roll.pan(0, 100);
        assertEquals(92f, roll.viewTopKey(), 0f);
        roll.pan(0, -100);
        assertEquals(2f, roll.viewTopKey(), 0f);
        roll.setScrollTick(0.1f);
        roll.pan(-1, 0);
        assertEquals(0f, roll.scrollTick(), 0f, "时间轴不越 0 / time never goes below 0");
    }

    @Test
    @DisplayName("卷帘 pan 只动视口：签名不带 kernel / 歌曲 / roll pan is viewport-only: no kernel or song in its signature")
    void rollPanNeverTouchesSong() throws Exception {
        var m = NbsPianoRoll.class.getMethod("pan", double.class, double.class);
        assertEquals(2, m.getParameterCount());
        for (Class<?> t : m.getParameterTypes()) assertEquals(double.class, t);
        String b = body("client/NbsPianoRoll.java", "public boolean pan(double sx, double sy)");
        assertFalse(b.contains("kernel"), "pan 不得触碰 kernel / pan must not touch the kernel");
        assertFalse(b.contains("toggleNote") || b.contains("setNoteField") || b.contains("changeNoteKey"));
    }

    @Test
    @DisplayName("卷帘鼠标滚轮保留：整格竖滚仍只滚时间轴、不动音高 / the wheel keeps its roll semantics: a whole notch scrolls time only")
    void rollWheelStillScrollsTimeOnly() {
        NbsPianoRoll roll = new NbsPianoRoll();
        roll.setScrollTick(100f);
        assertTrue(roll.mouseScroll(false, false, 1.0));
        assertEquals(100f - 4.8f, roll.scrollTick(), 1e-4f);
        assertEquals(60f, roll.viewTopKey(), 0f, "音高轴不动 / the pitch axis stays put");
    }

    @Test
    @DisplayName("卷帘纯横向事件走缩放路径不缩小：Ctrl / Shift + sy=0 不变焦 / a pure-X event in the roll's zoom paths never zooms out")
    void rollWheelZeroDeltaDoesNotZoomOut() {
        NbsPianoRoll roll = new NbsPianoRoll();
        float tick = roll.pxPerTick(), key = roll.pxPerKey();
        assertTrue(roll.mouseScroll(true, false, 0));
        assertTrue(roll.mouseScroll(false, true, 0));
        assertEquals(tick, roll.pxPerTick(), 0f, "Ctrl 时间缩放不缩 / Ctrl time zoom unchanged");
        assertEquals(key, roll.pxPerKey(), 0f, "Shift 键轴缩放不缩 / Shift key zoom unchanged");
    }

    // ══════════════ 分层视图 / NbsLaneGrid ══════════════

    @Test
    @DisplayName("分层 panTime 按值消费横向增量（pxPerTick=16 → 3 tick/刻度）/ lane panTime consumes x by value")
    void lanePanTimeFollowsValue() {
        NbsLaneGrid grid = new NbsLaneGrid();
        grid.setScrollTick(50f);
        grid.panTime(0.5);
        assertEquals(51.5f, grid.scrollTick(), 1e-5f);
        grid.panTime(-0.25);
        assertEquals(50.75f, grid.scrollTick(), 1e-5f, "反向 / reversed");
        grid.panTime(-30);
        assertEquals(0f, grid.scrollTick(), 0f, "下界 0 / floor at 0");
    }

    @Test
    @DisplayName("分层 panLayers 残差守恒：120 帧 1/120 共 2.4 行 = 整数行之和 + 残差 / lane panLayers conserves rows: Σrows + carry = Σdelta")
    void lanePanLayersConservesFraction() {
        NbsLaneGrid grid = new NbsLaneGrid();
        assertEquals(0f, grid.panCarry(), 0f, "新实例无残差 / a fresh grid carries nothing");
        int rows = 0;
        for (int i = 0; i < 120; i++) rows += grid.panLayers(FRAME, LANE_ROW_H);
        assertEquals(2.4, rows + grid.panCarry(), 1e-3, "小数行不丢 / no fraction lost");
        assertTrue(Math.abs(rows - 2) <= 1, "整数行只可能差浮点边界一整行 / at most one row of float-boundary slack: " + rows);
    }

    @Test
    @DisplayName("分层 panLayers 反向与残差不丢 / lane panLayers reversed, fractions kept")
    void lanePanLayersReverse() {
        NbsLaneGrid grid = new NbsLaneGrid();
        int rows = 0;
        for (int i = 0; i < 60; i++) rows += grid.panLayers(-FRAME, LANE_ROW_H);
        // 60 × 0.02 = 1.2 行 → 向零截断给 −1，剩 −0.2 / 1.2 rows → −1 whole, −0.2 carried
        assertEquals(-1, rows);
        assertEquals(-0.2, grid.panCarry(), 1e-4, "残差 −0.2 留待后续 / −0.2 carried for later");
        int more = 0;
        for (int i = 0; i < 12; i++) more += grid.panLayers(-FRAME, LANE_ROW_H);   // 再 0.24 行 → 累计 −1.44 → 无新整行
        assertEquals(0, more);
        int tail = 0;
        for (int i = 0; i < 30; i++) tail += grid.panLayers(-FRAME, LANE_ROW_H);   // 再 0.6 行 → 累计 −2.04 → 又一整行
        assertEquals(-1, tail, "残差跨多次调用守恒 / the carry survives across calls");
        assertEquals(-2.04, rows + more + tail + grid.panCarry(), 1e-3);
    }

    @Test
    @DisplayName("层滚动钳位与纵向滚动条同口径 [0, 总层数 − 可见行] / layer scroll clamps like the vertical scrollbar")
    void clampLayerScrollBounds() {
        assertEquals(1, NbsLaneGrid.clampLayerScroll(0, -1, 10, 4), "顶部向下退一层 / one layer down at the top");
        assertEquals(6, NbsLaneGrid.clampLayerScroll(6, -1, 10, 4), "到底不再进 / no further past the end");
        assertEquals(0, NbsLaneGrid.clampLayerScroll(0, 1, 10, 4), "0 之上不越 / never below 0");
        assertEquals(4, NbsLaneGrid.clampLayerScroll(5, 1, 10, 4), "向上回退 / back up");
        assertEquals(0, NbsLaneGrid.clampLayerScroll(0, -1, 3, 5), "层数少于可见行 → 恒 0 / fewer layers than rows");
        assertEquals(0, NbsLaneGrid.clampLayerScroll(0, -1, 0, 5), "空曲 → 0 / empty song");
        assertEquals(6, NbsLaneGrid.clampLayerScroll(99, 0, 10, 4), "已越界的旧值被钳回 / an out-of-range value is clamped");
    }

    @Test
    @DisplayName("分层鼠标滚轮保留：整格只滚时间轴，Ctrl + sy=0 不缩 / the wheel keeps its lane semantics; Ctrl + sy=0 never zooms out")
    void laneWheelStillScrollsTimeOnly() {
        NbsLaneGrid grid = new NbsLaneGrid();
        grid.setScrollTick(50f);
        assertTrue(grid.mouseScroll(false, 1.0));
        assertEquals(47f, grid.scrollTick(), 1e-5f);
        float tick = grid.pxPerTick();
        assertTrue(grid.mouseScroll(true, 0));
        assertEquals(tick, grid.pxPerTick(), 0f);
    }

    // ══════════════ 分发锚：图编辑器 / routing anchor: graph editor ══════════════

    @Test
    @DisplayName("图：退化增量第一条吞掉；平移在菜单 / 侧栏 / 书签 / Ctrl 之后、缩放之前，Ctrl 下让位 / graph: degenerate first; pan after menu/sidebar/bookmarks/Ctrl and before zoom, yielding under Ctrl")
    void graphRoutesPanAfterGuardsBeforeZoom() throws Exception {
        String b = body("client/editor/GraphEditor.java", SIGNATURE);
        assertTrue(b.stripLeading().startsWith("if (ScrollPan.degenerate(sx, sy)) return true;"),
            "退化增量是第一条语句 / degenerate is the first statement");
        int pan = b.indexOf("scrollPan.isTrackpad(sx, sy)");
        assertTrue(pan > 0, "缺平移判定 / no pan check");
        assertTrue(b.contains("!ctrlHeld && scrollPan.isTrackpad(sx, sy)"), "Ctrl 下让位给注释滚动 / 缩放 / yields under Ctrl");
        for (String guard : new String[]{"colorPicker.mouseScrolled(mx, my, sy)", "if (showMenu)", "sidebar.mouseScrolled(mx, my, sy)",
                                         "viewBookmarks.handleScroll(mx, sy)", "if (ctrlHeld) {"}) {
            assertBefore(b, guard, "scrollPan.isTrackpad(sx, sy)");
        }
        assertBefore(b, "scrollPan.isTrackpad(sx, sy)", "zoomStep(oz, sy)");
        // 平移分支自己 return true：整刻度滚轮才落到缩放 / the pan branch returns by itself; only whole notches reach the zoom
        String between = b.substring(pan, b.indexOf("zoomStep(oz, sy)"));
        assertTrue(between.contains("return true;"));
        assertTrue(b.contains("camX -= ScrollPan.px(sx) / zoom;"), "横：屏幕像素 ÷ zoom 入图坐标，推视口 / x: screen px ÷ zoom, viewport pushed");
        assertTrue(b.contains("camY += ScrollPan.px(sy) / zoom;"), "纵：同款换算 / y: same conversion");
        assertTrue(b.contains("n.commentScrollOff += ScrollPan.rowStep(sy);"), "注释文本滚动零增量安全 / comment scroll is zero-safe");
    }

    // ══════════════ 分发锚：像素编辑器 / routing anchor: pixel editor ══════════════

    @Test
    @DisplayName("像素：纯 X 在画布上走平移并 return，绝不落到缩放；指南 / 取色器 / 帧条优先 / pixel: a pure-X on the canvas pans and returns, never zooming; guide/picker/strip first")
    void pixelPureXNeverZooms() throws Exception {
        String b = body("client/PixelEditorScreen.java", SIGNATURE);
        int pan = b.indexOf("scrollPan.isTrackpad(sx, sy)");
        assertTrue(pan > 0, "缺平移判定 / no pan check");
        assertBefore(b, "if (ScrollPan.degenerate(sx, sy)) return true;", "scrollPan.isTrackpad(sx, sy)");
        for (String guard : new String[]{"if (spectator) return false;", "if (showGuide) return true;",
                                         "colorPicker.mouseScrolled(mx, my, sy)", "frameStrip.handleScrolled(sy)", "canvasRect()"}) {
            assertBefore(b, guard, "scrollPan.isTrackpad(sx, sy)");
        }
        assertBefore(b, "scrollPan.isTrackpad(sx, sy)", "float newZoom");
        String between = b.substring(pan, b.indexOf("float newZoom"));
        assertTrue(between.contains("return true;"), "平移分支自己 return，缩放只留给整刻度 / the pan branch returns; zoom is left to whole notches");
        assertTrue(b.contains("panX -= ScrollPan.px(sx);"), "横：像素直加 panX（与手型拖拽同屏幕像素语义）/ x: pixels straight onto panX");
        assertTrue(b.contains("panY += ScrollPan.px(sy);"));
        assertTrue(read("client/PixelEditorFrameStrip.java").contains("frameScroll + ScrollPan.rowStep(sy)"),
            "帧条翻帧零增量安全 / the frame strip step is zero-safe");
    }

    // ══════════════ 分发锚：NBS / routing anchor: NBS ══════════════

    @Test
    @DisplayName("NBS：弹窗 / 面板 / Alt 微调 / Shift 都在平移之前，Ctrl 与 Shift 下让位，滚轮转交在后 / NBS: dialogs, panels, Alt nudges and Shift precede the pan; Ctrl/Shift yield; wheel forwarding follows")
    void nbsRoutesPanAfterModifiers() throws Exception {
        String b = body("client/NbsEditorScreen.java", SIGNATURE);
        assertTrue(b.stripLeading().startsWith("if (spectator()) return false;\n        if (ScrollPan.degenerate(sx, sy)) return true;"),
            "旁观放行、退化增量第二条吞掉 / spectator passes through, degenerate swallowed next");
        int lane = b.indexOf("panLane(sx, sy)"), roll = b.indexOf("roll.pan(sx, sy)");
        assertTrue(lane > 0 && roll > lane, "缺平移分支 / no pan branch");
        assertTrue(b.contains("!hasControlDown() && scrollPan.isTrackpad(sx, sy)"), "分层：Ctrl 让位给时间缩放 / lane: Ctrl yields to time zoom");
        assertTrue(b.contains("!hasControlDown() && !hasShiftDown() && scrollPan.isTrackpad(sx, sy)"), "卷帘：Ctrl / Shift 让位 / roll: Ctrl and Shift yield");
        for (String guard : new String[]{"if (layerSettingsOpen) return true;", "if (fileMenuOpen) return true;", "if (layerOverviewOpen)",
                                         "if (mx < PANEL_W && my > TOP_H", "if (importOpen)", "if (showGuide || exportOpen || setOpen) return true;",
                                         "if (hasAltDown() && hasControlDown())", "pianoStrip.shift(strip)", "if (hasShiftDown())"}) {
            assertBefore(b, guard, "panLane(sx, sy)");
        }
        assertBefore(b, "laneGrid.hit(rollX(), rollY(), gridW(), gridH(), mx, my) != NbsLaneGrid.Zone.OUTSIDE", "panLane(sx, sy)");
        assertBefore(b, "panLane(sx, sy)", "laneGrid.mouseScroll(hasControlDown(), sy)");
        assertBefore(b, "roll.hit(rollX(), rollY(), gridW(), gridH(), mx, my) != NbsPianoRoll.Zone.OUTSIDE", "roll.pan(sx, sy)");
        assertBefore(b, "roll.pan(sx, sy)", "roll.mouseScroll(hasControlDown(), hasShiftDown(), sy)");
        for (String bare : new String[]{"sy > 0 ? -1 : 1", "sy > 0 ? -12 : 12", "sy > 0 ? 5 : -5", "sy > 0 ? 1 : -1"}) {
            assertFalse(b.contains(bare), "符号化站点必须零增量安全 / sign sites must be zero-safe: " + bare);
        }
    }

    @Test
    @DisplayName("NBS 纯 X 在 Alt / Alt+Ctrl 悬停时不改音符：0 步不调 kernel，落空后交给平移 / NBS: a pure-X under Alt / Alt+Ctrl hovers never edits a note — 0 steps skip the kernel and fall through")
    void nbsAltNudgesIgnorePureX() throws Exception {
        String b = body("client/NbsEditorScreen.java", SIGNATURE);
        assertEquals(0, ScrollPan.rowStep(0), "纯 X → 0 步 / pure-X is 0 steps");
        assertBefore(b, "int step = -ScrollPan.rowStep(sy) * 5 * (hasShiftDown() ? 3 : 1);", "if (step != 0) {");
        assertBefore(b, "if (step != 0) {", "kernel.setNoteField(");
        assertBefore(b, "int dk = -ScrollPan.rowStep(sy) * (hasShiftDown() ? 12 : 1);", "if (dk != 0) {");
        assertBefore(b, "if (dk != 0) {", "kernel.changeNoteKey(");
        // 0 步落空后不 return：块闭合处到 LANE 分支之间没有 return，事件继续向下交给平移 / 滚动
        // No return once a 0-step nudge falls through: nothing between the block's close and the
        // LANE branch, so the event keeps flowing to the pan / wheel below.
        int block = b.indexOf("if (step != 0) {");
        int close = matchingBrace(b, b.indexOf('{', block));
        assertFalse(b.substring(close + 1, b.indexOf("if (view == View.LANE)")).contains("return"));
        assertEquals(2, count(b.substring(block, close + 1), "return true;"), "块内只有锁定与正常两处 return / only the locked and the normal return sit inside");
        // 竖向整格的旧行为保留 / the whole-notch behaviour is kept
        assertEquals(5, -ScrollPan.rowStep(1.0) * 5, "滚轮向上 = 力度 +5 / wheel up = velocity +5");
        assertEquals(-5, -ScrollPan.rowStep(-1.0) * 5, "滚轮向下 = 力度 −5 / wheel down = velocity −5");
        assertEquals(1, -ScrollPan.rowStep(1.0) * 1, "滚轮向上 = 声调 +1 半音 / wheel up = key +1");
    }

    /** 从 open 处的 `{` 配平到闭合 `}` 的下标。 / Index of the `}` closing the `{` at open. */
    private static int matchingBrace(String s, int open) {
        int depth = 0;
        for (int i = open; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '{') depth++;
            else if (c == '}' && --depth == 0) return i;
        }
        throw new AssertionError("花括号未配平 / unbalanced braces");
    }

    @Test
    @DisplayName("NBS panLane：时间轴给网格、层轴残差 + 与滚动条同口径钳位 / NBS panLane: time to the grid, carry + scrollbar-style clamp for layers")
    void nbsPanLaneWiresGridAndClamp() throws Exception {
        String b = body("client/NbsEditorScreen.java", "private void panLane(double sx, double sy)");
        assertTrue(b.contains("laneGrid.panTime(sx);"));
        assertTrue(b.contains("laneGrid.panLayers(sy, layerRowH())"));
        assertTrue(b.contains("NbsLaneGrid.clampLayerScroll(layerScroll, rows,"));
        assertTrue(b.contains("vScrollState()[1]"), "可见行取滚动条同一口径 / visible rows from the scrollbar's own measure");
        assertTrue(b.contains("layerScroll = "), "落到屏幕的 layerScroll——层面板与网格共用 / lands on the screen's shared layerScroll");
        // kernel 只用来只读取层数算钳位；任何修改类调用都不得出现 / the kernel is read only for
        // the layer count; no mutating call may appear
        for (String mutate : new String[]{"setNoteField", "changeNoteKey", "toggleNote", "eraseNote", "placeNote", "setNoteVelocity"}) {
            assertFalse(b.contains(mutate), "平移不得触碰作品 / the pan never touches the work: " + mutate);
        }
        assertTrue(b.contains("kernel.song().layers.size()"), "层数只读 / the layer count is read, not written");
    }

    // ══════════════ macOS 设备确证 / macOS device evidence ══════════════

    @Test
    @DisplayName("macOS 钩子：scrollWheel 只打确证时间戳后返回；selector 不计入 available；ScrollPan 接上 / macOS hook: scrollWheel timestamps and returns; selector stays out of available; ScrollPan wires it")
    void macHookFeedsDeviceEvidence() throws Exception {
        String mac = read("client/editor/MacGestureZoom.java");
        assertTrue(mac.contains("selHasPrecise = registerSelector(selRegister, \"hasPreciseScrollingDeltas\");"));
        int w = mac.indexOf("if (type == NS_EVENT_TYPE_SCROLL_WHEEL) {");
        assertTrue(w > 0, "缺 scrollWheel 分支 / no scrollWheel branch");
        String tail = mac.substring(w, Math.min(mac.length(), w + 1000));
        assertTrue(tail.contains("lastPreciseScrollNanos = System.nanoTime();"));
        assertBefore(tail, "lastPreciseScrollNanos = System.nanoTime();", "if (type != NS_EVENT_TYPE_MAGNIFY) return;");
        assertBefore(tail, "if (type == NS_EVENT_TYPE_SCROLL_WHEEL) {", "return;");   // 分支自己 return，不流入捏合 / the branch returns before the pinch path
        int avail = mac.indexOf("available = objcMsgSend != null");
        String availExpr = mac.substring(avail, mac.indexOf(';', avail));
        assertFalse(availExpr.contains("selHasPrecise"), "确证 selector 注册失败不得禁用捏合 / a failed evidence selector must not disable the pinch");
        assertTrue(read("client/editor/ScrollPan.java").contains("MacGestureZoom::lastPreciseScrollNanos"));
    }

    private static int count(String hay, String needle) {
        return hay.split(needle, -1).length - 1;
    }
}
