package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.EditorTheme;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import static io.github.y15173334444.create_schematic_compute.client.editor.EditorSettingsChrome.*;

/**
 * 全屏和 AR 画布共用的设置控制台，关闭后返回原编辑器。
 * 外壳跟随系统主题，并承载五页共用的动效：导航收起 / 展开是同一段滑动，切页时内容轻移淡入，
 * 导航选中条滑到新页；节奏 170ms ease-out，关窗与收起不动画。
 * Settings console shared by full-screen and AR editors. Closing returns without changing the
 * edit-session lifecycle or the authority of any setting. The shell follows the system theme and
 * carries the motion shared by all five pages: one slide for hiding / showing the navigation, a
 * short slide-and-fade on tab switches and a selection bar that glides to the new tab — 170 ms
 * ease-out, with no animation on close or collapse.
 */
public class EditorSettingsScreen extends Screen implements EditorSettingsHost {

    private final Runnable leave;

    /** 上次打开时的选项卡（跨多次打开记住位置，与旧弹窗行为一致）。 / last open tab (remembered across opens, matching the old dialog). */
    private static int lastTab = 0;
    /** 当前选项卡；初始值取 lastTab。 / active tab; initialized from lastTab. */
    private int tab = lastTab;

    /** 原位重播，避免换屏触发 removed() 丢弃配色草稿。 / Replay in place to keep removed() from discarding the palette draft. */
    private TutorialEntrance replay;
    private boolean replayEscapeHeld;
    /** 指南 tab 视图（自本类拆分，docs/gui-decomposition-plan.md 步骤 3）；指南状态随实现搬入该类。 */
    private final EditorSettingsGuideTab guideTab = new EditorSettingsGuideTab(this, () -> replay = new TutorialEntrance());
    /** 切页仍保留同一份配色草稿。 / One palette draft survives tab switches. */
    private final EditorSettingsColorDraft colorDraft;
    private final EditorSettingsColorsTab colorsTab;
    /** 键位 tab 视图（同批拆分，最后一刀）；键位状态随实现搬入该类。 */
    private final EditorSettingsKeysTab keysTab = new EditorSettingsKeysTab(this);
    /** 公式预算 tab 视图（K6 交互面：服务端权威值显示 + OP 步进调整）。 / the formula-budget tab (the K6 interaction surface: server-authoritative value + OP-adjustable). */
    private final EditorSettingsBudgetTab budgetTab = new EditorSettingsBudgetTab(this);
    /** 性能页包含图编辑器和 AR 面板的本机显示选项。 / Local rendering options for graph editors and AR panels. */
    private final EditorSettingsPerfTab perfTab = new EditorSettingsPerfTab(this);

    /** 选项卡索引:预算 tab(K6)。 / tab index: the budget tab (K6). */
    public static final int TAB_BUDGET = 3;
    /** 选项卡索引:性能 tab。 / tab index: the performance tab. */
    public static final int TAB_PERF = 4;

    private static final String SETTINGS = "gui.create_schematic_compute.settings.";
    private static final String[] TABS = {"colors", "keys", "guide", "budget", "perf"};
    private static final String COLORS = "gui.create_schematic_compute.settings.colors.";
    /** 切页时内容从右侧滑入的距离（像素）。 / how far the page content slides in from the right, in pixels. */
    private static final int PAGE_SLIDE_PX = 12;

    // 键位和指南共用展开状态；颜色页由布局独立判断是否隐藏导航。
    // Keys and guide share the expanded state; the colors layout decides navigation hiding on its own.
    private boolean expanded;

    /** 退出确认（配色有未保存改动时三选）与当前高亮的选项。 / The exit triage (offered when the
     *  palette draft is dirty) and the highlighted choice. */
    private boolean confirmColorExit;
    private boolean exitSaveFailed;
    private int exitChoice;

    // ── 动效时钟（-1 = 没有进行中的过渡）/ motion clocks (-1 = no transition running) ──

    /** 导航收起 / 展开的滑动，在 slideFrom 与 slideTo（0..1）之间。 / The hide / show slide of the
     *  navigation, between slideFrom and slideTo (0..1). */
    private float slideFrom, slideTo;
    private long slideStartMs = -1;
    /** 导航选中条的起点（动画开始那一刻的 y）；终点始终是当前页签的行。 / Where the selection bar
     *  started (its y when the glide began); the target is always the active tab's row. */
    private int highlightFromY;
    private long highlightStartMs = -1;
    /** 切页过渡的起点时刻。 / When the current page transition began. */
    private long pageStartMs = -1;
    /** 键盘导航光标（-1 = 未聚焦）。 / The keyboard cursor over the tabs (-1 = none). */
    private int cursor = -1;

    public EditorSettingsScreen(Screen parent) {
        this(parent, -1);
    }

    /** 带初始选项卡的形态（/cscsettings 传 0，落在首个「界面颜色」tab;-1 = 沿用上次位置）。
     *  The with-initial-tab form (/cscsettings passes 0 and lands on the first tab, Colors;
     *  -1 = last position). */
    public EditorSettingsScreen(Screen parent, int openTab) {
        this(openTab, () -> Minecraft.getInstance().setScreen(parent), false);
    }

    /** 返回时只撤下子屏，保留面板会话和图视角。 / Return to the same panel session and graph camera. */
    public static EditorSettingsScreen forPanel(Runnable back) {
        return new EditorSettingsScreen(-1, () -> {
            // 设置期间累积的触控板捏合不能移动图。 / Discard native pinch events queued over settings.
            MacGestureZoom.discardPending();
            Win32GestureZoom.discardPending();
            back.run();
        }, false);
    }

    private EditorSettingsScreen(int openTab, Runnable leave, boolean readOnly) {
        super(Component.translatable("gui.create_schematic_compute.settings.title"));
        this.leave = leave;
        colorDraft = readOnly
            ? new EditorSettingsColorDraft(NodeRenderer.DEFAULT_COLORS, NodeRenderer.DEFAULT_COLORS, ignored -> {}, () -> false)
            : new EditorSettingsColorDraft(NodeRenderer.currentColors(), NodeRenderer.DEFAULT_COLORS,
                NodeRenderer::setColors, NodeRenderer::saveColorConfig);
        colorsTab = new EditorSettingsColorsTab(this, colorDraft);
        if (openTab >= 0 && openTab < TABS.length) { tab = openTab; lastTab = openTab; }
    }

    /** 只采集当前可见页。重播覆盖整个设置画面，隐藏搜索和其余草稿。
     *  Sample only the visible page. A replay covers the console, including search and drafts. */
    public CompoundTag capturePanel() {
        var state = new CompoundTag();
        state.putInt("tab", tab);
        if (replay != null) {
            state.putInt("replay", replay.elapsedMillis());
            return state;
        }
        state.putInt("cursor", cursor);
        state.putBoolean("expanded", expanded);
        if (confirmColorExit) {
            state.putInt("exit", exitChoice);
            state.putBoolean("failed", exitSaveFailed);
        }
        state.put("page", switch (tab) {
            case 0 -> colorsTab.capturePanel();
            case 1 -> keysTab.capturePanel();
            case 2 -> guideTab.capturePanel();
            case TAB_BUDGET -> budgetTab.capturePanel();
            case TAB_PERF -> perfTab.capturePanel();
            default -> throw new IllegalStateException("Unknown settings tab");
        });
        return state;
    }

    /** 每个旁观画笔独享一套只读控件。不上屏、不接收输入、不触发切页和关闭回调。
     *  Each viewer has detached widgets. Never install the screen, dispatch input or run tab/close callbacks. */
    public static final class Preview {
        private final EditorSettingsScreen screen = new EditorSettingsScreen(-1, () -> {}, true);
        private CompoundTag displayed;
        private EditorTheme palette;

        private boolean apply(CompoundTag state, Minecraft mc, int width, int height) {
            if (displayed == state && screen.width == width && screen.height == height) return true;
            int tab = state.getInt("tab");
            if (!state.contains("tab", Tag.TAG_INT) || tab < 0 || tab >= TABS.length) return false;
            screen.font = mc.font;
            screen.width = width;
            screen.height = height;
            if (displayed != null && screen.tab != tab) {
                long time = now();
                screen.highlightFromY = screen.highlightY(time);
                screen.highlightStartMs = screen.pageStartMs = time;
            }
            screen.tab = tab;
            palette = null;
            if (state.contains("replay", Tag.TAG_INT)) {
                if (tab != 2) return false;
                if (screen.replay == null) screen.replay = new TutorialEntrance();
                screen.replay.seek(state.getInt("replay"));
            } else {
                screen.replay = null;
                if (!state.contains("page", Tag.TAG_COMPOUND)) return false;
                screen.expanded = (tab == 1 || tab == 2) && state.getBoolean("expanded");
                screen.cursor = Math.clamp(state.getInt("cursor"), -1, TABS.length - 1);
                screen.confirmColorExit = state.contains("exit", Tag.TAG_INT);
                screen.exitChoice = Math.clamp(state.getInt("exit"), 0, 2);
                screen.exitSaveFailed = state.getBoolean("failed");
                var page = state.getCompound("page");
                switch (tab) {
                    case 0 -> {
                        screen.colorsTab.applyPanel(page);
                        palette = EditorTheme.preview(screen.colorDraft.snapshot());
                    }
                    case 1 -> screen.keysTab.applyPanel(page);
                    case 2 -> screen.guideTab.applyPanel(page);
                    case TAB_BUDGET -> screen.budgetTab.applyPanel(page);
                    case TAB_PERF -> screen.perfTab.applyPanel(page);
                }
            }
            if (displayed == null) screen.slideTo = screen.navHidden() ? 1f : 0f;
            displayed = state;
            return true;
        }

        public boolean render(CompoundTag state, Minecraft mc, GuiGraphics g, int width, int height, int mx, int my) {
            if (!apply(state, mc, width, height)) return false;
            if (palette == null) screen.render(g, mx, my, 0f);
            else palette.drawPreview(() -> screen.render(g, mx, my, 0f));
            return true;
        }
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

    /** 导航当前左滑出去的像素；渲染与命中共用这一个动画值。 / How far the navigation has slid
     *  out to the left right now, in pixels; rendering and hit-testing share this animated value. */
    @Override public int slide() { return Math.round(sidebarWidth() * slideValue(now())); }

    private static long now() { return Util.getMillis(); }

    /** 当前按着的修饰位（物理状态）。 / The modifier bits currently held (physical state). */
    private int modifiers() {
        return (hasControlDown() ? EditorKeys.MOD_CTRL : 0)
            | (hasShiftDown() ? EditorKeys.MOD_SHIFT : 0)
            | (hasAltDown() ? EditorKeys.MOD_ALT : 0);
    }

    private int sidebarWidth() { return EditorSettingsNavigation.sidebarWidth(width); }
    private int navigationShift() { return slide(); }
    private int colorsLeft() { return sidebarWidth() + EditorSettingsColorsLayout.LEFT_MARGIN - navigationShift(); }
    private int colorsRight() { return width - EditorSettingsColorsLayout.RIGHT_MARGIN; }
    private int navStep() { return EditorSettingsNavigation.rowStep(height); }
    private int navRowY(int idx) { return EditorSettingsNavigation.rowY(height, idx); }

    /** 展开态的统一规则：页面需要侧面板，且留着导航时并排放不下，才收起导航。颜色页沿用取色器
     *  停靠判定；键位页与指南页各自给出并排所需的最小内容宽。
     *  One rule for the expanded state: the navigation hides only when the page needs its side panel
     *  and the two cannot sit side by side beside it. The colors page keeps the picker's docking
     *  test; the keys and guide pages each report the minimum content width they need. */
    private boolean navHidden() {
        if (tab == 0) return EditorSettingsColorsLayout.navigationShift(width, colorsTab.editingNodeColor()) != 0;
        if (!expanded) return false;
        int withNav = width - sidebarWidth() - EditorSettingsColorsLayout.LEFT_MARGIN - EditorSettingsColorsLayout.RIGHT_MARGIN;
        int needed = tab == 1 ? keysTab.minExpandedWidth() : guideTab.minExpandedWidth();
        return withNav < needed;
    }

    private float slideValue(long timeMs) {
        if (slideStartMs < 0) return slideTo;
        return EditorSettingsMotion.lerp(slideFrom, slideTo, EditorSettingsMotion.progress(slideStartMs, timeMs));
    }

    private int highlightY(long timeMs) {
        int toY = navRowY(tab);
        return highlightStartMs < 0 ? toY
            : EditorSettingsMotion.lerp(highlightFromY, toY, EditorSettingsMotion.progress(highlightStartMs, timeMs));
    }

    private String tabLabel(int idx) {
        return I18n.get(idx == TABS.length ? "gui.create_schematic_compute.back" : SETTINGS + "tab." + TABS[idx]);
    }

    private void renderNavigation(GuiGraphics g, int mx, int my, int shift) {
        int right = sidebarWidth() - shift;
        if (right <= 0) return;
        int x = -shift, w = sidebarWidth();
        long time = now();
        g.fillGradient(x, 0, right, height, panelHeader(), windowBg());
        g.fill(right - 1, 0, right, height, sysBorder());
        g.fill(x, 0, right, 2, accent());
        // 铭牌和接线轨：只作静态装饰，不混入命中区域。 / Nameplate and wiring: static decoration, outside hit targets.
        g.fill(x + 8, 10, x + 16, 12, iconLit());
        g.fill(x + 11, 12, x + 13, 16, iconLit());
        label(g, font, "CSC / CTRL", x + 20, 8, w - 27, iconLit());
        label(g, font, getTitle().getString(), x + 8, 22, w - 16, textBright());
        if (navRowY(0) >= 37) rule(g, x + 8, 35, right - 8);

        int inset = EditorSettingsNavigation.ROW_INSET, rowW = w - 2 * inset;
        int rowH = navStep() - EditorSettingsNavigation.ROW_GAP;
        // 行太矮（极小的窗口）放不下图标时退回纯文字行。 / Rows too short for an icon (tiny windows) fall back to text only.
        boolean icons = rowH >= EditorSettingsIcons.SIZE;
        boolean iconsOnly = icons && EditorSettingsNavigation.iconOnly(width);
        int hovered = confirmColorExit ? -1 : EditorSettingsNavigation.hit(width, height, shift, mx, my);
        boolean pointerOnTab = hovered >= 0 && hovered < TABS.length;

        // 先画普通行，再把选中条盖在上面滑动（画在下面会被行底色遮住），最后画图标与文字。
        // Plain rows first, then the selection bar gliding on top (under them it would be hidden by
        // the row fills), and the icons and text last.
        for (int i = 0; i < TABS.length; i++) {
            boolean hover = hovered == i;
            boolean focus = !pointerOnTab && cursor == i && i != tab;
            if (i != tab) panel(g, x + inset, navRowY(i), rowW, rowH, false, hover || focus);
        }
        panel(g, x + inset, highlightY(time), rowW, rowH, true, false);
        for (int i = 0; i < TABS.length; i++) {
            int y = navRowY(i);
            boolean hover = hovered == i;
            boolean focus = !pointerOnTab && cursor == i && i != tab;
            if (icons) {
                EditorSettingsIcons.draw(g, iconsOnly ? x + (w - EditorSettingsIcons.SIZE) / 2 : x + 13,
                    y + (rowH - EditorSettingsIcons.SIZE) / 2, EditorSettingsIcons.TABS[i],
                    i == tab ? iconLit() : hover || focus ? textBright() : iconIdle());
            }
            if (!iconsOnly) {
                int textX = icons ? x + 35 : x + 13;
                label(g, font, tabLabel(i), textX, y + (rowH - font.lineHeight + 1) / 2, x + w - 8 - textX,
                    i == tab ? textBright() : hover || focus ? text() : textMuted());
            }
        }
        if (pointerOnTab && iconsOnly) g.renderTooltip(font, Component.literal(tabLabel(hovered)), mx, my);

        // 返回：侧栏底部固定的真按钮。 / Back: a real button docked at the sidebar bottom.
        boolean backHover = hovered == TABS.length;
        button(g, font, x + inset, EditorSettingsNavigation.backY(height), rowW, EditorSettingsNavigation.backHeight(height),
            tabLabel(TABS.length), ButtonState.NORMAL, backHover);
        // 底栏提示：放得下才画。 / Footer hint: only when it fits.
        int hintY = navRowY(TABS.length) + 4;
        if (EditorSettingsNavigation.backY(height) - hintY >= 12) {
            label(g, font, I18n.get(SETTINGS + "nav_hint"), x + 8, hintY, w - 16, textMuted());
        }
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        if (replay != null) {
            blueprint(g, 0, 0, width, height);
            if (replay.render(g, font, width, height, mx, my)) replay = null;
            return;
        }
        int w = this.width, h = this.height, pointerX = mx, pointerY = my;
        long time = now();

        // 导航收起 / 展开：一律走同一段滑动（颜色页不再瞬间跳变）。 / Hide / show: always the same slide (no more instant jump on the colors page).
        float target = navHidden() ? 1f : 0f;
        if (target != slideTo) { slideFrom = slideValue(time); slideTo = target; slideStartMs = time; }
        int shift = Math.round(sidebarWidth() * slideValue(time));

        blueprint(g, 0, 0, w, h);
        // 切页过渡：内容右移 PAGE_SLIDE_PX → 0，并从窗口底色淡入。淡入靠收尾时盖一层窗口底色实现，
        // 各页的画法不用改。 / Tab transition: the content slides in from PAGE_SLIDE_PX and fades up
        // from the window colour — the fade is a window-colour overlay at the end, so no page had to change.
        float page = pageStartMs < 0 ? 1f : EditorSettingsMotion.progress(pageStartMs, time);
        int cx = sidebarWidth() + 12 - shift, cy = cy();
        int contentRight = w - 14 - shift, contentBottom = h - 8;
        g.pose().pushPose();
        g.pose().translate(PAGE_SLIDE_PX * (1f - page), 0f, 0f);
        // 页头：标题 + 一行说明，五页统一。 / Page header: title plus one line of description, the same on all five pages.
        label(g, font, tabLabel(tab), cx, 8, w - 14 - cx, textBright());
        label(g, font, I18n.get(SETTINGS + "page." + TABS[tab] + ".desc"), cx, 20, w - 14 - cx, textMuted());
        int pageMx = confirmColorExit || mx < sidebarWidth() - shift ? -1 : mx, pageMy = pageMx < 0 ? -1 : my;
        if (tab == 0) {
            colorsTab.render(g, pageMx, pageMy, colorsLeft(), colorsRight());
        } else if (tab == 1) {
            keysTab.render(g, pageMx, pageMy, cx, w - 14, contentBottom);
        } else if (tab == 2) {
            // 节点指南：从 NodeType 元数据自动生成 —— 名称走既有 lang 键，引脚与参数来自枚举字段；
            // 详细说明走 guide.* lang 键（悬停/详情面板共用）。
            // Node guide: generated from NodeType metadata — names from the existing lang keys, pins
            // and params from the enum fields; long copy from guide.* keys.
            guideTab.render(g, pageMx, pageMy, cx, w - 14, contentBottom);
        } else if (tab == 3) {
            // 公式预算 tab（K6）:服务端权威值 + OP 输入框/步进调整,无滚动/展开区。
            // The formula-budget tab (K6): server-authoritative value + the OP value box/steppers, no scroll or expansion.
            budgetTab.renderBudgetTab(g, pageMx, pageMy, cx, cy, contentRight, pt);
        } else {
            // 点击即生效并保存。 / Performance settings apply and save on click.
            perfTab.renderPerfTab(g, pageMx, pageMy, cx, cy, contentRight, contentBottom);
        }
        g.pose().popPose();
        if (page < 1f) g.fill(sidebarWidth() - shift, 0, w, h, EditorTheme.withAlpha(windowBg(), Math.round(255 * (1f - page))));
        renderNavigation(g, pointerX, pointerY, shift);
        if (confirmColorExit) renderColorExit(g, pointerX, pointerY);
    }

    // ── 输入（全屏界面消费一切；重绑监听与 ESC 优先）──
    //    Input (the full-screen GUI consumes everything; rebind listening and ESC take priority).

    @Override
    public boolean mouseClicked(double mx, double my, int btn) {
        if (replay != null) {
            if (replay.click(mx, my, btn)) replay = null;
            return true;
        }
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
        // ── 键位 tab：点击与录入都在页内处理（物理按键见 keyPressed）──
        //    Keys tab: clicks and recording live inside the page (physical keys in keyPressed).
        if (tab == 1) {
            int cx = sidebarWidth() + 12 - shift;
            keysTab.click(mx, my, cx, width - 14);
            return true;
        }
        // ── 指南 tab：搜索框、分组列表与详情面板都在页内处理 ──
        //    Guide tab: the search box, the grouped list and the detail pane live inside the page.
        if (tab == 2) {
            int cx = sidebarWidth() + 12 - shift;
            guideTab.click(mx, my, cx, width - 14, height - 8);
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
        if (idx < 0 || idx >= TABS.length) return;
        long time = now();
        // 换页时选中条从当前位置滑向新页的行，切页过渡重新计时；点的是当前页则不动。
        // On a real change the bar glides to the new tab's row and the page transition restarts;
        // re-selecting the active tab animates nothing.
        if (idx != tab) {
            highlightFromY = highlightY(time);
            highlightStartMs = time;
            pageStartMs = time;
        }
        cursor = idx;
        if (expanded) collapseExpanded();
        if (tab == 0) colorsTab.leaveTab();
        if (tab == TAB_BUDGET && idx != tab) budgetTab.unfocusBox();
        keysTab.stopDrag();
        guideTab.stopDrag();
        slideFrom = 0f;
        slideTo = 0f;
        slideStartMs = -1;
        tab = idx;
        lastTab = idx;
    }

    @Override
    public boolean keyPressed(int key, int sc, int mod) {
        if (key == GLFW.GLFW_KEY_ESCAPE && replayEscapeHeld) return true;
        if (replay != null) {
            if (key == GLFW.GLFW_KEY_ESCAPE) {
                replay = null;
                replayEscapeHeld = true;
            }
            return true;
        }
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
        // 指南搜索框聚焦时不触发页面快捷键；Esc 清空并失焦。
        // With the guide's search box focused no page shortcut fires; Esc clears it and drops focus.
        if (tab == 2 && guideTab.boxFocused()) {
            if (key == GLFW.GLFW_KEY_ESCAPE) { guideTab.clearSearch(); return true; }
            return guideTab.boxKeyPressed(key, sc, mod);
        }
        // 键位录入期间页面快捷键全部暂停：Esc 取消并收起，Enter 确定绑定，其余按键都归录入。
        // While a key recording is open every page shortcut is suspended: Esc cancels and collapses,
        // Enter binds, and every other key goes to the recording.
        if (tab == 1 && keysTab.recording()) {
            if (key == GLFW.GLFW_KEY_ESCAPE) { collapseExpanded(); return true; }
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) { keysTab.confirm(); return true; }
            keysTab.recordKey(key, modifiers());
            return true;
        }
        if (key != GLFW.GLFW_KEY_ESCAPE && hasControlDown()) {
            // Ctrl+1..5 直达；Ctrl+PgUp/PgDn 循环切页。 / Ctrl+1..5 jump straight to a tab; Ctrl+PgUp/PgDn cycle.
            int digit = EditorSettingsNavigation.digitTab(key);
            if (digit >= 0) { selectTab(digit); return true; }
            if (key == GLFW.GLFW_KEY_PAGE_UP || key == GLFW.GLFW_KEY_PAGE_DOWN) {
                selectTab(EditorSettingsNavigation.cycle(tab, key == GLFW.GLFW_KEY_PAGE_UP ? -1 : 1));
                return true;
            }
        }
        if (tab == 0 && colorsTab.keyPressed(key, sc, mod)) return true;
        // K6:预算 tab 的数值输入框聚焦时转发按键——Enter 应用、ESC 先失焦(不关界面)。
        // K6: while the budget tab's value box is focused, forward keys — Enter applies,
        // ESC unfocuses first (never closes the screen).
        if (tab == TAB_BUDGET && budgetTab.boxFocused()) {
            if (key == GLFW.GLFW_KEY_ESCAPE) { budgetTab.unfocusBox(); return true; }
            return budgetTab.boxKeyPressed(key, sc, mod);
        }
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            if (expanded) { collapseExpanded(); return true; } // ESC 先收起展开区（调色板/键盘） / ESC collapses the open palette or keyboard first
            onClose(); return true;
        }
        // 键盘导航：没有展开区、没有输入框聚焦时，↑/↓ 移动光标、Enter 选中。
        // Keyboard navigation: with nothing expanded and no text field focused, Up/Down move the cursor and Enter selects.
        if (!expanded && (tab != TAB_BUDGET || !budgetTab.boxFocused())) {
            if (key == GLFW.GLFW_KEY_UP || key == GLFW.GLFW_KEY_DOWN) {
                cursor = EditorSettingsNavigation.moveCursor(cursor, key == GLFW.GLFW_KEY_UP ? -1 : 1);
                return true;
            }
            if ((key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) && cursor >= 0 && cursor != tab) {
                selectTab(cursor);
                return true;
            }
        }
        // 没有其他文本输入：其余按键全部消费，不落到背后的世界。
        // No other text inputs: everything else is consumed and never reaches the world behind.
        return true;
    }

    @Override
    public boolean keyReleased(int key, int sc, int mod) {
        if (key == GLFW.GLFW_KEY_ESCAPE && replayEscapeHeld) {
            replayEscapeHeld = false;
            return true;
        }
        if (replay != null) return true;
        // 键位录入：松开的键之后再次按下才算新的一步。 / Key recording: the next press of a released key is a new step.
        keysTab.releaseKey(key);
        return super.keyReleased(key, sc, mod);
    }

    @Override
    public boolean charTyped(char ch, int mod) {
        if (replay != null || confirmColorExit) return true;
        if (tab == 0) { colorsTab.charTyped(ch, mod); return true; }
        if (tab == 2 && guideTab.boxFocused()) return guideTab.boxCharTyped(ch, mod); // 指南搜索框 / the guide search box
        // K6:预算 tab 数值框聚焦时转发字符。 / K6: forward chars while the budget value box is focused.
        if (tab == TAB_BUDGET && budgetTab.boxFocused()) return budgetTab.boxCharTyped(ch, mod);
        return true; // 无其他文本输入，消费全部字符 / no other text inputs, consume all chars
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (replay != null || confirmColorExit) return true;
        if (tab == 0) { colorsTab.scroll(mx, my, sy, colorsLeft(), colorsRight()); return true; }
        if (mx < sidebarWidth() - slide()) return true;
        if (tab == TAB_PERF) { perfTab.scroll(my, sy); return true; }
        if (tab == TAB_BUDGET) { budgetTab.scroll(my, sy); return true; }
        // 键位列表滚轮 / key-list wheel
        if (tab == 1) { keysTab.wheel(sy); return true; }
        // 指南滚轮：光标在详情面板内滚动说明，其余滚动列表。
        // Guide wheel: over the detail pane it scrolls the description, elsewhere the list.
        if (tab == 2) { guideTab.wheel(mx, my, sy, sidebarWidth() + 12 - slide(), width - 14); return true; }
        return true;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int btn, double dx, double dy) {
        if (replay != null || confirmColorExit) return true;
        if (tab == 0) { colorsTab.drag(mx, my, btn, dx, dy, colorsLeft(), colorsRight()); return true; }
        if (tab == TAB_BUDGET) { budgetTab.dragTo(mx); return true; } // 滑杆拖动只暂存 / dragging the slider only stages
        if (keysTab.dragging()) { keysTab.dragTo(my); return true; }
        if (guideTab.dragging()) { guideTab.dragTo(my); return true; }
        return true;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int btn) {
        if (replay != null) return true;
        if (tab == 0) colorsTab.release(mx, my, btn);
        if (tab == TAB_BUDGET) budgetTab.release();
        keysTab.stopDrag();
        guideTab.stopDrag();
        return true;
    }

    @Override
    public void onClose() {
        if (replay != null) {
            replay = null;
            return;
        }
        if (colorDraft.dirty()) {
            confirmColorExit = true;
            exitSaveFailed = colorDraft.saveFailed();
            exitChoice = 2;
        } else leave.run();
    }

    @Override
    public void removed() {
        // 被游戏或其他界面直接替换时也不能留下未保存的全局预览。 / Forced screen changes must also roll back unsaved global preview.
        colorDraft.discard();
        colorsTab.closePicker();
        super.removed();
    }

    private void chooseColorExit(int choice) {
        if (choice == 0 && !colorDraft.save()) {
            exitSaveFailed = true;
            return;
        }
        if (choice == 1) colorDraft.discard();
        if (choice == 2) confirmColorExit = false;
        else leave.run();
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
        // 固定深色遮罩：确认弹窗在任何主题下都可读。 / A fixed dark scrim keeps this dialog readable under any theme.
        g.fill(0, 0, width, height, scrim());
        panel(g, x, y, w, exitHeight(), true, false);
        label(g, font, I18n.get(COLORS + "exit_title"), x + 12, y + 10, w - 24, accentBright());
        boolean failed = exitSaveFailed;
        label(g, font, I18n.get(COLORS + (failed ? "save_failed" : "exit_hint")), x + 12, y + 25, w - 24,
            failed ? warning() : textMuted());
        String[] actions = {"save_exit", "discard_exit", "keep_editing"};
        for (int i = 0; i < actions.length; i++) {
            boolean chosen = exitChoice == i;
            button(g, font, x + 12, exitButtonY(i), w - 24, exitButtonHeight(), I18n.get(COLORS + actions[i]),
                chosen ? ButtonState.PRIMARY : ButtonState.NORMAL, chosen || exitButtonContains(i, mx, my));
        }
    }

    /** 收起当前 tab 的展开区（颜色调色板 / 键位键盘 / 指南详情）并清空各自的暂选状态。
     *  Collapse whichever expansion is open (palette / keyboard / guide detail) and clear its pending state. */
    @Override public void collapseExpanded() {
        if (tab == 0) { colorsTab.closePicker(); return; }
        expanded = false;
        keysTab.collapse();
        guideTab.collapse();
    }
    /** 内容区起始 y（渲染与命中共用）。 / Content top shared by rendering and hit-testing. */
    @Override public int cy() { return 32; }
}
