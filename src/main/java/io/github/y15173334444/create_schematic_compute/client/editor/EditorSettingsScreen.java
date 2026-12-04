package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import static io.github.y15173334444.create_schematic_compute.client.editor.EditorSettingsChrome.*;

/**
 * 全屏设置控制台；关闭后返回原编辑器，保留既有编辑会话和各页的设置权威。
 * Full-screen settings console; closing returns to the original editor without changing
 * the edit-session lifecycle or the authority of any setting.
 */
public class EditorSettingsScreen extends Screen implements EditorSettingsHost {

    /** 关闭后返回的编辑器屏幕（复用同一实例，setScreen 会重新 init）。 / the editor screen returned to on close (reused; setScreen re-inits it). */
    private final Screen parent;

    /** 上次打开时的选项卡（跨多次打开记住位置，与旧弹窗行为一致）。 / last open tab (remembered across opens, matching the old dialog). */
    private static int lastTab = 0;
    /** 当前选项卡；初始值取 lastTab。 / active tab; initialized from lastTab. */
    private int tab = lastTab;

    /** 指南 tab 视图（自本类拆分，docs/gui-decomposition-plan.md 步骤 3）；指南状态随实现搬入该类。 */
    private final EditorSettingsGuideTab guideTab = new EditorSettingsGuideTab(this);
    /** 切页仍保留同一份配色草稿。 / One palette draft survives tab switches. */
    private final EditorSettingsColorDraft colorDraft = new EditorSettingsColorDraft(
        NodeRenderer.currentColors(), NodeRenderer.DEFAULT_COLORS, NodeRenderer::setColors, NodeRenderer::saveColorConfig);
    private final EditorSettingsColorsTab colorsTab = new EditorSettingsColorsTab(this, colorDraft);
    /** 键位 tab 视图（同批拆分，最后一刀）；键位状态随实现搬入该类。 */
    private final EditorSettingsKeysTab keysTab = new EditorSettingsKeysTab(this);
    /** 公式预算 tab 视图（K6 交互面：服务端权威值显示 + OP 步进调整）。 / the formula-budget tab (the K6 interaction surface: server-authoritative value + OP-adjustable). */
    private final EditorSettingsBudgetTab budgetTab = new EditorSettingsBudgetTab(this);
    /** 性能 tab 视图（三项性能开关：文字 LOD / 剔除世界 / 剔除第一人称）。 / the performance tab (three switches: text LOD / cull world / cull first-person). */
    private final EditorSettingsPerfTab perfTab = new EditorSettingsPerfTab(this);

    /** 选项卡索引:预算 tab(K6)。 / tab index: the budget tab (K6). */
    public static final int TAB_BUDGET = 3;
    /** 选项卡索引:性能 tab。 / tab index: the performance tab. */
    public static final int TAB_PERF = 4;

    // 键位和指南共用滑动状态，节点调色由布局独立判断是否隐藏导航。 / Keys and guide share slide state; node color layout hides navigation independently.
    private boolean expanded;
    private float slide;
    private boolean confirmColorExit;
    private int exitChoice;
    private static final String SETTINGS = "gui.create_schematic_compute.settings.";
    private static final String[] TABS = {"colors", "keys", "guide", "budget", "perf"};
    private static final String COLORS = "gui.create_schematic_compute.settings.colors.";

    public EditorSettingsScreen(Screen parent) {
        this(parent, -1);
    }

    /** 带初始选项卡的形态（/cscsettings 传 0，落在首个「界面颜色」tab;-1 = 沿用上次位置）。
     *  The with-initial-tab form (/cscsettings passes 0 and lands on the first tab, Colors;
     *  -1 = last position). */
    public EditorSettingsScreen(Screen parent, int openTab) {
        super(Component.translatable("gui.create_schematic_compute.settings.title"));
        this.parent = parent;
        if (openTab >= 0 && openTab < TABS.length) { tab = openTab; lastTab = openTab; }
    }

    /** `/cscsettings` 客户端入口（S2C OpenSettingsPacket 主线程回调）:无编辑器上下文直开
     *  设置面板、落在**第一选项卡**（指令全员可用，预算 tab 点一下即到，用户实测口径）;
     *  关闭后 parent=null → 回游戏。
     *  The /cscsettings client entry (the OpenSettingsPacket main-thread callback): opens the
     *  settings screen with no editor context, landing on the **first tab** (the command is
     *  for everyone; the budget tab is one click away — the user's in-game call); parent=null
     *  closes back to the game. */
    public static void openFromCommand() {
        var mc = net.minecraft.client.Minecraft.getInstance();
        mc.setScreen(new EditorSettingsScreen(null, 0));
    }

    @Override protected void init() { }

    /** 编辑器不暂停单机游戏，设置界面亦然。 / the editor never pauses the game; neither do its settings. */
    @Override public boolean isPauseScreen() { return false; }

    // ══════ Host 实现（tab 视图的宿主接口）/ Host implementation for the tab views ══════

    @Override public int w() { return width; }
    @Override public int h() { return height; }
    @Override public net.minecraft.client.gui.Font font() { return font; }
    @Override public boolean expanded() { return expanded; }
    @Override public void setExpanded(boolean v) { expanded = v; }
    @Override public int slide() { return Math.round(sidebarWidth() * slide); }

    private int sidebarWidth() { return EditorSettingsNavigation.sidebarWidth(width); }
    private int navigationShift() {
        return tab == 0 ? EditorSettingsColorsLayout.navigationShift(width, colorsTab.editingNodeColor()) : slide();
    }
    private int colorsLeft() { return sidebarWidth() + EditorSettingsColorsLayout.LEFT_MARGIN - navigationShift(); }
    private int colorsRight() { return width - EditorSettingsColorsLayout.RIGHT_MARGIN; }
    private int navStep() { return EditorSettingsNavigation.rowStep(height); }
    private int navRowY(int idx) { return EditorSettingsNavigation.rowY(height, idx); }

    private String tabLabel(int idx) {
        return I18n.get(idx == TABS.length ? "gui.create_schematic_compute.back" : SETTINGS + "tab." + TABS[idx]);
    }

    private void renderNavigation(GuiGraphics g, int mx, int my, int shift) {
        int right = sidebarWidth() - shift;
        if (right <= 0) return;
        int x = -shift, w = sidebarWidth();
        g.fillGradient(x, 0, right, height, 0xFF4A3F28, BASE);
        g.fill(right - 1, 0, right, height, LINE);
        g.fill(x, 0, right, 2, BRASS);
        // 黄铜铭牌和接线轨：只作静态装饰，不混入命中区域。 / Static nameplate and wiring, outside hit targets.
        g.fill(x + 8, 10, x + 16, 12, GOLD);
        g.fill(x + 11, 12, x + 13, 16, GOLD);
        label(g, font, "CSC / CTRL", x + 20, 8, w - 27, GOLD);
        label(g, font, getTitle().getString(), x + 8, 22, w - 16, TEXT);
        if (navRowY(0) >= 37) g.fill(x + 8, 35, right - 8, 36, LINE);
        int hoveredTab = confirmColorExit ? -1 : EditorSettingsNavigation.hit(width, height, shift, mx, my);
        for (int i = 0; i <= TABS.length; i++) {
            int y = navRowY(i), rowH = navStep() - EditorSettingsNavigation.ROW_GAP;
            boolean hover = hoveredTab == i;
            boolean active = i == tab;
            panel(g, x + EditorSettingsNavigation.ROW_INSET, y, w - 2 * EditorSettingsNavigation.ROW_INSET, rowH, active, hover);
            int ty = y + (rowH - font.lineHeight + 1) / 2;
            if (w >= 96) {
                label(g, font, i == TABS.length ? "<" : "0" + (i + 1), x + 13, ty, 15, active ? BRASS : GOLD);
                label(g, font, tabLabel(i), x + 32, ty, w - 42, active || hover ? TEXT : MUTED);
            } else label(g, font, tabLabel(i), x + 13, ty, w - 23, active || hover ? TEXT : MUTED);
        }
        int footer = navRowY(TABS.length) + navStep() + 4;
        if (height >= footer + 23) {
            g.fill(x + 8, footer, right - 8, footer + 1, LINE);
            label(g, font, "Ctrl + PgUp / PgDn", x + 8, footer + 6, w - 16, MUTED);
        }
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        int w = this.width, h = this.height, pointerX = mx, pointerY = my;

        // 键位和指南展开时保留原有左滑动画。 / Retain the existing slide animation for expanded keys and guide.
        float slideTarget = expanded ? 1f : 0f;
        slide += (slideTarget - slide) * 0.25f;
        if (Math.abs(slideTarget - slide) < 0.01f) slide = slideTarget;
        int shift = navigationShift();

        blueprint(g, 0, 0, w, h);
        int cx = sidebarWidth() + 12 - shift, cy = cy();
        int contentRight = w - 14 - shift, contentBottom = h - 8;
        if (tab != 0) {
            int headingRight = w - 14;
            panel(g, cx, 7, headingRight - cx, cy - 12, true, false);
            label(g, font, "0" + (tab + 1) + "  /  " + tabLabel(tab), cx + 9, 12, headingRight - cx - 18, TEXT);
        }
        if (confirmColorExit || mx < sidebarWidth() - shift) { mx = -1; my = -1; }
        if (tab == 0) {
            colorsTab.render(g, mx, my, colorsLeft(), colorsRight());
        } else if (tab == 1) {
            keysTab.renderKeysTab(g, mx, my, cx, cy, contentRight, contentBottom);
        } else if (tab == 2) {
            // 节点指南：从 NodeType 元数据自动生成 —— 名称走既有 lang 键，引脚与参数
            // 来自枚举字段；详细说明走 guide.* lang 键（悬停/详情面板共用）。
            // Node guide: generated from NodeType metadata — names from the existing
            // lang keys, pins/params from the enum fields; long copy from guide.* keys.
            guideTab.renderGuideTab(g, mx, my, cx, contentBottom);
        } else if (tab == 3) {
            // 公式预算 tab（K6）:服务端权威值 + OP 输入框/步进调整,无滚动/展开区。
            // The formula-budget tab (K6): server-authoritative value + the OP value box/steppers, no scroll or expansion.
            budgetTab.renderBudgetTab(g, mx, my, cx, cy, contentRight, pt);
        } else {
            // 性能 tab：三项开关行（文字 LOD / 剔除世界 / 剔除第一人称），点击即切换落盘。
            // The performance tab: three switch rows (text LOD / cull world / cull first-person);
            // a click toggles and persists instantly.
            perfTab.renderPerfTab(g, mx, my, cx, cy, contentRight, contentBottom);
        }
        renderNavigation(g, pointerX, pointerY, shift);
        if (confirmColorExit) renderColorExit(g, pointerX, pointerY);
    }

    // ── 输入（全屏界面消费一切；重绑监听与 ESC 优先）──
    //    Input (the full-screen GUI consumes everything; rebind listening and ESC
    //    take priority).

    @Override
    public boolean mouseClicked(double mx, double my, int btn) {
        int shift = navigationShift();
        if (confirmColorExit) {
            if (btn == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
                for (int i = 0; i < 3; i++) if (exitButtonContains(i, mx, my)) { chooseColorExit(i); break; }
            }
            return true;
        }
        if (mx < sidebarWidth() - shift) {
            if (btn == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
                int idx = EditorSettingsNavigation.hit(width, height, shift, mx, my);
                if (idx == TABS.length) onClose();
                else if (idx >= 0) selectTab(idx);
            }
            return true;
        }
        if (tab == 0) {
            colorsTab.click(mx, my, btn, colorsLeft(), colorsRight());
            return true;
        }
        if (btn != GLFW.GLFW_MOUSE_BUTTON_LEFT) return true;
        // ── 键位 tab：选项卡列 / 动作行 / 键帽 / 鼠标键 / 清除·确定 ──
        //    Keys tab: tab column / action rows / keycaps / mouse buttons / clear·bind.
        if (tab == 1) {
            var actions = EditorKeys.Action.values();
            int cx = sidebarWidth() + 12 - shift;
            int listRight = expanded ? cx + keysTab.keysListW() : width - 14 - shift;
            int listTop = keysTab.keysListTop(), listBot = keysTab.keysListBot();
            if (expanded && keysTab.keybindTarget() >= 0) {
                // 展开态：先键盘区（键帽 / 鼠标键 / 清除·确定），后动作行。
                // Expanded: keyboard region first (caps / mouse buttons / clear·bind), then rows.
                float u = keysTab.keysUnit();
                int chipsX = width - 14 - EditorSettingsKeysTab.KEYS_CHIPS_W;
                for (int m = 0; m < 3; m++) {
                    int chy = cy() + 2 + m * 24;
                    if (mx >= chipsX && mx <= chipsX + EditorSettingsKeysTab.KEYS_CHIPS_W && my >= chy && my <= chy + 20) {
                        keysTab.handleChipClick(actions[keysTab.keybindTarget()], m); return true;
                    }
                }
                float kx0 = chipsX - 12 - keysTab.keysGridW(u);
                float ky = cy() + 2;
                float gap = keysTab.keysGap(u);
                for (var row : EditorSettingsKeysTab.KEY_ROWS) {
                    float kx = kx0;
                    for (var c : row) {
                        float w = c.w() * u;
                        if (mx >= kx && mx <= kx + w && my >= ky && my <= ky + u) { keysTab.handleKeycapClick(c); return true; }
                        kx += w + gap;
                    }
                    ky += u + 3;
                }
                var bar = keysTab.keysBarGeometry(ky, cx, listRight);
                if (bar.hit(0, mx, my)) {
                    if (!keysTab.pendingSeq().isEmpty()) keysTab.pendingSeq().removeLast();
                    keysTab.setRebindConflict(null); return true;
                }
                if (bar.hit(1, mx, my)) {
                    EditorKeys.resetToDefault(actions[keysTab.keybindTarget()]);
                    keysTab.selectKeybindRow(keysTab.keybindTarget()); return true;
                }
                if (bar.hit(2, mx, my)) {
                    keysTab.pendingSeq().clear(); keysTab.setLatchedMods(0); keysTab.setRebindConflict(null); return true;
                }
                if (bar.hit(3, mx, my)) { keysTab.confirmKeybind(); return true; }
            }
            // 滚动条：thumb 上按下 = 拖拽；thumb 上下轨道 = 翻 3 行（颜色列表同款）。
            // Scrollbar: press on the thumb = drag; track above/below = page by 3 rows.
            if (keysTab.keysMaxScroll() > 0) {
                int[] sb = keysTab.keysScrollbarThumb(listRight);
                if (mx >= sb[0] && mx <= sb[0] + sb[2] && my >= listTop && my <= listBot) {
                    if (my < sb[1]) { keysTab.setKeysScroll(Math.max(0, keysTab.keysScroll() - 3)); }
                    else if (my > sb[1] + sb[3]) { keysTab.setKeysScroll(Math.min(keysTab.keysMaxScroll(), keysTab.keysScroll() + 3)); }
                    else { keysTab.setKeysScrollbarDrag(true); keysTab.setKeysScrollbarDragStart((float) my, keysTab.keysScroll()); }
                    return true;
                }
            }
            // 动作行（滚动窗口内）：行 = 选中并展开键盘（渲染与命中共用同一行几何与滚动偏移）。
            for (int i = keysTab.keysScroll(); i < actions.length; i++) {
                int ry = listTop + (i - keysTab.keysScroll()) * EditorSettingsKeysTab.KEY_ROW_H;
                if (ry + EditorSettingsKeysTab.KEY_ROW_H > listBot) break;
                if (mx >= cx && mx <= listRight - 10 && my >= ry && my <= ry + EditorSettingsKeysTab.KEY_ROW_H - 2) {
                    keysTab.selectKeybindRow(i); return true;
                }
            }
            // 收起按钮（列表下方固定位）/ collapse button (fixed below the list)
            int clY = listBot + 4;
            if (expanded && mx >= cx && mx <= cx + 64 && my >= clY && my <= clY + 16) { collapseExpanded(); return true; }
            return true;
        }
        // ── 指南 tab：详情面板吞掉 / 收起按钮 / 滚动条 / 行选中（收起态点行即展开）──
        //    Guide tab: pane swallows clicks / collapse button / scrollbar / row select
        //    (a click expands the detail from the collapsed state).
        if (tab == 2) {
            int cx = sidebarWidth() + 12 - shift;
            int rowRight = guideTab.guideRowRight();
            int listTop = guideTab.guideListTop(), listBot = guideTab.guideListBot();
            if (expanded && mx >= guideTab.paneX()) return true; // 详情面板吞掉所有点击 / the detail pane swallows clicks
            if (expanded) {
                int clY = guideTab.guideListBot() + 2;
                if (mx >= cx && mx <= cx + 64 && my >= clY && my <= clY + 16) { guideTab.guideCollapse(); return true; }
            }
            if (guideTab.guideMaxScroll() > 0) {
                int[] sb = guideTab.guideScrollbarThumb(rowRight);
                if (mx >= sb[0] && mx <= sb[0] + sb[2] && my >= listTop && my <= listBot) {
                    if (my < sb[1]) { guideTab.setScroll(Math.max(0, guideTab.scroll() - 3)); }
                    else if (my > sb[1] + sb[3]) { guideTab.setScroll(Math.min(guideTab.guideMaxScroll(), guideTab.scroll() + 3)); }
                    else { guideTab.setScrollbarDrag(true); guideTab.setScrollbarDragStart((float) my, guideTab.scroll()); }
                    return true;
                }
            }
            if (my >= listTop && my < listBot && mx >= cx && mx <= rowRight) {
                int idx = guideTab.scroll() + (int) ((my - listTop) / EditorSettingsGuideTab.GUIDE_ROW_H);
                if (idx >= 0 && idx < NodeType.values().length) {
                    guideTab.setTarget(idx);
                    guideTab.setDetailScroll(0);
                    expanded = true; // 点击行 = 选中并展开详情 / a row click selects and expands the detail
                    return true;
                }
            }
            return true;
        }
        // ── 公式预算 tab（K6）:选项卡列 / 输入框与按钮区 ──
        //    Budget tab (K6): tab column / the value box and button region.
        if (tab == 3) {
            budgetTab.handleClick(mx, my);
            return true;
        }
        // ── 性能 tab：选项卡列 / 开关行 ──
        //    Performance tab: tab column / the switch rows.
        if (tab == TAB_PERF) {
            perfTab.handleClick(mx, my);
            return true;
        }
        return true;
    }

    private void selectTab(int idx) {
        if (expanded) collapseExpanded();
        if (tab == 0) colorsTab.leaveTab();
        if (tab == TAB_BUDGET && idx != tab) budgetTab.unfocusBox();
        keysTab.setKeysScrollbarDrag(false);
        guideTab.setScrollbarDrag(false);
        if (idx != tab) slide = 0f;
        tab = idx;
        lastTab = idx;
    }

    @Override
    public boolean keyPressed(int key, int sc, int mod) {
        if (confirmColorExit) {
            switch (key) {
                case GLFW.GLFW_KEY_ESCAPE -> confirmColorExit = false;
                case GLFW.GLFW_KEY_UP -> exitChoice = (exitChoice + 2) % 3;
                case GLFW.GLFW_KEY_DOWN -> exitChoice = (exitChoice + 1) % 3;
                case GLFW.GLFW_KEY_TAB -> exitChoice = (exitChoice + (hasShiftDown() ? 2 : 1)) % 3;
                case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER, GLFW.GLFW_KEY_SPACE -> chooseColorExit(exitChoice);
                default -> { }
            }
            return true;
        }
        if (hasControlDown() && (key == GLFW.GLFW_KEY_PAGE_UP || key == GLFW.GLFW_KEY_PAGE_DOWN)) {
            selectTab(EditorSettingsNavigation.cycle(tab, key == GLFW.GLFW_KEY_PAGE_UP ? -1 : 1));
            return true;
        }
        if (tab == 0 && colorsTab.keyPressed(key, sc, mod)) return true;
        // K6:预算 tab 的数值输入框聚焦时转发按键——Enter 应用、ESC 先失焦(不关界面)。
        // K6: while the budget tab's value box is focused, forward keys — Enter applies,
        // ESC unfocuses first (never closes the screen).
        if (tab == 3 && budgetTab.boxFocused()) {
            if (key == 256) { budgetTab.unfocusBox(); return true; }
            return budgetTab.boxKeyPressed(key, sc, mod);
        }
        if (key == 256) {
            if (expanded) { collapseExpanded(); return true; } // ESC 先收起展开区（调色板/键盘） / ESC collapses the open palette or keyboard first
            onClose(); return true;
        }
        // 物理键盘一律忽略 —— 键位绑定是纯屏幕操作（点键帽选择 + 确定落绑定）；
        // 无其他文本输入，其余按键全部消费（不落到背后世界）。
        // Physical keys are ignored — rebinding is a pure on-screen flow (pick caps,
        // then Bind). No other text inputs: consume everything else (nothing leaks).
        return true;
    }

    @Override
    public boolean charTyped(char ch, int mod) {
        if (confirmColorExit) return true;
        if (tab == 0) { colorsTab.charTyped(ch, mod); return true; }
        // K6:预算 tab 数值框聚焦时转发字符。 / K6: forward chars while the budget value box is focused.
        if (tab == 3 && budgetTab.boxFocused()) return budgetTab.boxCharTyped(ch, mod);
        return true; // 无其他文本输入，消费全部字符 / no other text inputs, consume all chars
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (confirmColorExit) return true;
        if (tab == 0) { colorsTab.scroll(mx, my, sy, colorsLeft(), colorsRight()); return true; }
        if (mx < sidebarWidth() - slide()) return true;
        if (tab == TAB_PERF) { perfTab.scroll(my, sy); return true; }
        if (tab == TAB_BUDGET) { budgetTab.scroll(my, sy); return true; }
        // 键位列表滚轮 / key-list wheel
        if (tab == 1) {
            keysTab.setKeysScroll(keysTab.keysScroll() - (int) Math.signum(sy));
            if (keysTab.keysScroll() < 0) keysTab.setKeysScroll(0);
            if (keysTab.keysScroll() > keysTab.keysMaxScroll()) keysTab.setKeysScroll(keysTab.keysMaxScroll());
            return true;
        }
        // 指南滚轮：展开态光标在右侧详情面板内 = 滚动说明行；其余一律滚动左侧节点列表
        // （含展开态左移后的整条列表——旧的 mx >= TAB_W 门槛是收起态列宽留下的判断，
        // 展开后列表已贴到屏幕左缘，光标停在列表左侧时会被门槛吞掉导致无法滚动）。
        // Guide wheel: over the right detail pane (expanded) it scrolls the description;
        // everywhere else it scrolls the node list. The old `mx >= TAB_W` gate is gone —
        // after the slide the list hugs the screen's left edge, so that gate used to
        // swallow the wheel over the list's left half.
        if (tab == 2) {
            if (expanded && mx >= guideTab.paneX()) {
                guideTab.setDetailScroll(guideTab.detailScroll() - (int) Math.signum(sy));
                return true;
            }
            guideTab.setScroll(guideTab.scroll() - (int) Math.signum(sy));
            if (guideTab.scroll() < 0) guideTab.setScroll(0);
            if (guideTab.scroll() > guideTab.guideMaxScroll()) guideTab.setScroll(guideTab.guideMaxScroll());
            return true; // 全屏界面消费一切滚轮 / the full-screen GUI consumes all wheels
        }
        return true;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int btn, double dx, double dy) {
        if (confirmColorExit) return true;
        if (tab == 0) { colorsTab.drag(mx, my, btn, dx, dy, colorsLeft(), colorsRight()); return true; }
        if (keysTab.keysScrollbarDrag()) { keysTab.applyKeysScrollbarDrag(my); return true; }
        if (guideTab.scrollbarDrag()) { guideTab.applyGuideScrollbarDrag(my); return true; }
        return true;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int btn) {
        if (tab == 0) colorsTab.release(mx, my, btn);
        keysTab.setKeysScrollbarDrag(false);
        guideTab.setScrollbarDrag(false);
        return true;
    }

    @Override
    public void onClose() {
        if (colorDraft.dirty()) {
            confirmColorExit = true;
            exitChoice = 2;
        } else leaveSettings();
    }

    @Override
    public void removed() {
        // 被游戏或其他界面直接替换时也不能留下未保存的全局预览。 / Forced screen changes must also roll back unsaved global preview.
        colorDraft.discard();
        colorsTab.closePicker();
        super.removed();
    }

    private void leaveSettings() {
        minecraft.setScreen(parent);
    }

    private void chooseColorExit(int choice) {
        if (choice == 0 && !colorDraft.save()) return;
        if (choice == 1) colorDraft.discard();
        if (choice == 2) confirmColorExit = false;
        else leaveSettings();
    }

    private int exitWidth() { return Math.min(270, width - 24); }
    private int exitX() { return (width - exitWidth()) / 2; }
    private int exitHeight() { return Math.min(130, Math.max(1, height - 8)); }
    private int exitY() { return (height - exitHeight()) / 2; }
    private int exitButtonHeight() { return exitHeight() < 120 ? 16 : 20; }
    private int exitButtonY(int index) { return exitY() + (exitHeight() < 120 ? 37 : 46) + (exitButtonHeight() + 4) * index; }

    private boolean exitButtonContains(int index, double mx, double my) {
        return mx >= exitX() + 12 && mx < exitX() + exitWidth() - 12
            && my >= exitButtonY(index) && my < exitButtonY(index) + exitButtonHeight();
    }

    private void renderColorExit(GuiGraphics g, int mx, int my) {
        int x = exitX(), y = exitY(), w = exitWidth();
        // 固定深底保证确认弹窗不会因正在预览的透明度/颜色而不可读。 / Opaque contrast keeps this dialog readable under any preview.
        g.fill(0, 0, width, height, 0x99000000);
        panel(g, x, y, w, exitHeight(), true, false);
        label(g, font, I18n.get(COLORS + "exit_title"), x + 12, y + 10, w - 24, BRASS);
        label(g, font, I18n.get(COLORS + (colorDraft.saveFailed() ? "save_failed" : "exit_hint")),
            x + 12, y + 25, w - 24, colorDraft.saveFailed() ? 0xFFFFB4A9 : MUTED);
        String[] actions = {"save_exit", "discard_exit", "keep_editing"};
        for (int i = 0; i < actions.length; i++) {
            int by = exitButtonY(i);
            boolean highlighted = exitChoice == i || exitButtonContains(i, mx, my);
            panel(g, x + 12, by, w - 24, exitButtonHeight(), exitChoice == i, highlighted);
            String action = font.plainSubstrByWidth(I18n.get(COLORS + actions[i]), Math.max(0, w - 36));
            g.drawCenteredString(font, action, width / 2, by + (exitButtonHeight() - 8) / 2, TEXT);
        }
    }

    /** 收起当前 tab 的展开区（颜色调色板 / 键位键盘 / 指南详情）并清空各自的暂选状态。
     *  Collapse whichever expansion is open (palette / keyboard / guide detail) and clear its pending state. */
    @Override public void collapseExpanded() {
        if (tab == 0) { colorsTab.closePicker(); return; }
        expanded = false;
        keysTab.collapseRebind();
        guideTab.setTarget(-1);
        guideTab.setDetailScroll(0);
        guideTab.setScrollbarDrag(false);
    }
    /** 内容区起始 y（渲染与命中共用）。 / Content top shared by rendering and hit-testing. */
    @Override public int cy() { return 32; }
}
