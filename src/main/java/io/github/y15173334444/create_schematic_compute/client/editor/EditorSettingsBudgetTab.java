package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.Config;
import io.github.y15173334444.create_schematic_compute.client.BudgetClientState;
import io.github.y15173334444.create_schematic_compute.network.BudgetSetPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.FormattedText;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * 设置面板「公式预算」选项卡（K6 交互面）：显示服务端权威的 formulaBudgetMs，OP 可
 * **直接输入**（EditBox，Enter 即应用）或步进调整后应用（C2S {@link BudgetSetPacket}，
 * 服务端裁定权限、钳制区间、写当前世界 SERVER 配置并落盘广播）；非 OP 只读。
 * 布局全部按内容区宽度自适应（描述折行、按钮两行排布），同步落点高亮反馈消除
 * 「点了没反应」的往返延迟观感。
 * The settings panel's "formula budget" tab (the K6 interaction surface): shows the
 * server-authoritative formulaBudgetMs; an OP can **type a value directly** (EditBox,
 * Enter applies) or step-adjust then apply (C2S {@link BudgetSetPacket} — the server rules
 * on permission, clamps the range, writes this world's SERVER config and saves it to disk
 * before broadcasting); non-OP is read-only. The layout adapts to the content width
 * (wrapped description, a two-row button layout), and a highlight on the sync landing
 * closes the apply-roundtrip feedback loop.
 */
final class EditorSettingsBudgetTab {

    private static final double STEP = 0.5;
    private static final double DEFAULT_MS = 3.0;
    private static final double MIN_MS = 0.5;
    private static final double MAX_MS = 20.0;
    private static final int BTN_H = 18;
    private static final int GAP = 8;
    private static final int BOX_W = 64;

    private final EditorSettingsHost h;

    /** 数值输入框（懒创建——font 在屏幕 init 后才可用）。 / the value box (lazy — the font exists only after screen init). */
    private EditBox valueBox;
    /** 框几何（每帧渲染时刷新，命中/焦点用）。 / box geometry (refreshed per render; used by hit-testing/focus). */
    private int boxX, boxY, boxW;
    /** 解析后的待应用值（NaN = 输入无效）。 / the parsed pending value (NaN = invalid input). */
    private double pending = Double.NaN;
    /** 已见过的同步时间戳（判定「同步落点」以闪烁反馈）。 / the last-seen sync stamp (detects a sync landing for the flash). */
    private long seenSyncStamp = 0L;
    private long flashUntil = 0L;

    // ── 按钮几何（渲染时记录 → 命中测试同源）/ button geometry (recorded at render → single source for hit-testing) ──
    private int stepY = 0, row2Y = 0;
    private int minusX = 0, plusX = 0, resetX = 0, applyX = 0;
    private int minusW = 0, plusW = 0, resetW = 0, applyW = 0;
    private int scroll, maxScroll, viewportLeft, viewportRight, viewportTop, viewportBottom;

    EditorSettingsBudgetTab(EditorSettingsHost h) { this.h = h; }

    // ── 权威值 / authoritative value ──

    /** 权威现值:优先 BudgetSyncPacket 广播值,未收到过包时回落登录同步的 SERVER 配置副本。
     *  The authoritative current value: prefers the BudgetSyncPacket broadcast, falling back
     *  to the login-synced SERVER config copy until the first packet arrives. */
    private static double currentMs() {
        double s = BudgetClientState.serverMs();
        if (s >= 0) return s;
        try { return Config.FORMULA_BUDGET_MS.get(); }
        catch (IllegalStateException e) { return DEFAULT_MS; } // 配置未装载窗口 / pre-load window
    }

    /** 调整权限以服务端裁定为准（BudgetSyncPacket 携带）。 / adjustability follows the server's ruling (carried by BudgetSyncPacket). */
    private static boolean canAdjust() { return BudgetClientState.canAdjust(); }

    // ── 输入框 / the value box ──

    private void ensureBox() {
        if (valueBox != null) return;
        valueBox = new EditBox(h.font(), boxX, boxY, BOX_W, BTN_H,
            net.minecraft.network.chat.Component.literal("budget"));
        valueBox.setMaxLength(6);
        valueBox.setBordered(false);
        valueBox.setResponder(text -> pending = parse(text));
        valueBox.setValue(fmt(currentMs()));
    }

    /** 解析输入:逗号容差→clamp→一位小数;无效返回 NaN。 / parse the input: comma-tolerant → clamp → one decimal; NaN when invalid. */
    private static double parse(String text) {
        try {
            double v = Double.parseDouble(text.trim().replace(',', '.'));
            if (!Double.isFinite(v)) return Double.NaN;
            return Math.round(Math.max(MIN_MS, Math.min(MAX_MS, v)) * 10.0) / 10.0;
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    private static String fmt(double v) {
        double r = Math.round(v * 10.0) / 10.0;
        return (r == Math.floor(r) && !Double.isInfinite(r)) ? String.format("%.1f", r) : String.valueOf(r);
    }

    private void setPending(double v) {
        pending = v;
        if (valueBox != null) valueBox.setValue(fmt(v));
    }

    /** 应用:输入有效才发包（服务端裁定权限/钳制/落盘/广播）；回车后框内文本**吸附到钳制值**
     *  （用户实测口径：输 50 回车 → 框变 20.0，所见即所得）。
     *  apply: sends only a valid value (the server rules on permission, clamps, saves,
     *  broadcasts); on Enter the box text **snaps to the clamped value** (the user's in-game
     *  call: typing 50 + Enter shows 20.0 in the box — WYSIWYG). */
    private void apply() {
        double v = valueBox != null ? parse(valueBox.getValue()) : Double.NaN;
        if (!canAdjust() || Double.isNaN(v)) return;
        setPending(v);
        PacketDistributor.sendToServer(new BudgetSetPacket(v));
    }

    // ── 焦点路由（屏幕 keyPressed/charTyped 转发）/ focus routing (forwarded by the screen) ──

    boolean boxFocused() { return valueBox != null && valueBox.isFocused() && canAdjust(); }

    void unfocusBox() { if (valueBox != null) valueBox.setFocused(false); }

    /** Enter = 应用，其余按键转发输入框。 / Enter applies; everything else goes to the box. */
    boolean boxKeyPressed(int key, int sc, int mod) {
        if (key == 257 || key == 335) { apply(); return true; }
        return valueBox.keyPressed(key, sc, mod);
    }

    boolean boxCharTyped(char ch, int mod) { return valueBox.charTyped(ch, mod); }

    // ── 渲染 / rendering ──

    void renderBudgetTab(GuiGraphics g, int mx, int my, int cx, int cy, int contentRight, float pt) {
        int contentW = Math.max(1, contentRight - cx);
        var font = h.font();
        viewportLeft = cx;
        viewportRight = contentRight;
        viewportTop = cy;
        viewportBottom = h.h() - 8;
        if (viewportRight <= viewportLeft || viewportBottom <= viewportTop) return;
        var description = font.split(FormattedText.of(I18n.get("gui.create_schematic_compute.budget.desc1")
            + "\n" + I18n.get("gui.create_schematic_compute.budget.desc2")), contentW);
        boolean adjustable = canAdjust();
        int total = 15 + description.size() * 12 + 6 + 16 + (adjustable ? BTN_H * 2 + 8 : 12);
        maxScroll = Math.max(0, total - (viewportBottom - viewportTop));
        scroll = Math.min(scroll, maxScroll);
        g.enableScissor(viewportLeft, viewportTop, viewportRight, viewportBottom);
        int top = cy - scroll;
        EditorSettingsChrome.label(g, font, I18n.get("gui.create_schematic_compute.budget.title"), cx, top + 2, contentW, EditorSettingsChrome.accentBright());
        int ly = top + 15;
        for (var line : description) {
            g.drawString(font, line, cx, ly, EditorSettingsChrome.textMuted(), false);
            ly += 12;
        }
        ly += 6;

        // 同步落点闪烁: stamp 变化即起一次 800ms 高亮——apply 往返有可见终点。
        // Sync-landing flash: a stamp change starts an 800 ms highlight — the apply roundtrip gets a visible end.
        long stamp = BudgetClientState.syncStamp();
        if (stamp != seenSyncStamp) { seenSyncStamp = stamp; flashUntil = stamp + 800; }
        boolean flash = System.currentTimeMillis() < flashUntil;

        double server = currentMs();
        boolean editing = !Double.isNaN(pending) && Math.abs(pending - server) > 1e-9;
        String valueLine = I18n.get("gui.create_schematic_compute.budget.current", fmt(server));
        if (flash) valueLine += "  §a" + I18n.get("gui.create_schematic_compute.budget.applied");
        if (editing) valueLine += "  §e" + I18n.get("gui.create_schematic_compute.budget.pending", fmt(pending));
        g.drawString(font, valueLine, cx, ly, flash ? 0xFF8FE89F : 0xFFEEEEEE, false);
        ly += 16;

        if (!adjustable) {
            unfocusBox();
            EditorSettingsChrome.label(g, font, I18n.get("gui.create_schematic_compute.budget.no_perm"),
                cx, ly, contentW, EditorSettingsChrome.textMuted());
            g.disableScissor();
            return;
        }

        ensureBox();
        // 行 1:数值框 + 两个步进钮——框与按钮**同高对齐**（用户实测口径:填充不加内边距,
        // 与按钮同一行高同一基线）。 / row 1: the value box + the two steppers — the box is
        // **height-aligned with the buttons** (the user's in-game call: no fill padding, one
        // row height, one baseline).
        boxX = cx; boxY = ly; boxW = BOX_W;
        valueBox.setX(boxX); valueBox.setWidth(boxW);
        valueBox.setHeight(BTN_H);
        // EditBox 源码口径:bordered=false 时文字画在恰好 getY()(垂直居中只在 bordered 模式
        // 有,1.21.1 EditBox#renderWidget L382)——控件下移 (BTN_H-8)/2 让 8px 文字正落框内居中
        //(用户实测:文字顶在框沿)。
        // EditBox's own rule: with bordered=false the text draws at exactly getY() — vertical
        // centering only exists in bordered mode (1.21.1 EditBox#renderWidget L382) — so the
        // widget shifts down (BTN_H-8)/2 to center the 8px glyphs in the frame (the user's
        // screenshot: text hugging the top edge).
        valueBox.setY(boxY + (BTN_H - 8) / 2);
        valueBox.setTextColor(Double.isNaN(pending) ? 0xFFFF6666 : 0xFFEEEEEE);
        g.fill(boxX, boxY, boxX + boxW, boxY + BTN_H,
            valueBox.isFocused() ? EditorSettingsChrome.panelHeader() : EditorSettingsChrome.panelBg());
        g.renderOutline(boxX, boxY, boxW, BTN_H, EditorSettingsChrome.sysBorder());
        valueBox.render(g, mx, my, pt);
        this.stepY = ly;
        int bx = cx + BOX_W + 6 + GAP;
        minusX = bx; minusW = drawButton(g, bx, stepY, "§7- " + fmt(STEP), mx, my); bx += minusW + GAP;
        plusX = bx; plusW = drawButton(g, bx, stepY, "§7+ " + fmt(STEP), mx, my);
        // 行 2:恢复默认 + 应用。 / row 2: reset + apply.
        this.row2Y = ly + BTN_H + 6;
        resetX = cx; resetW = drawButton(g, cx, row2Y, "§7" + I18n.get("gui.create_schematic_compute.budget.reset"), mx, my);
        applyX = resetX + resetW + GAP;
        applyW = drawButton(g, applyX, row2Y, "§a" + I18n.get("gui.create_schematic_compute.budget.apply"), mx, my);
        g.disableScissor();
    }

    void scroll(double my, double sy) {
        if (my >= viewportTop && my < viewportBottom) {
            scroll = Math.clamp(scroll - (int) Math.signum(sy) * 24, 0, maxScroll);
        }
    }

    /** 画一枚按钮(悬停高亮),返回宽度。 / draw one button (hover highlight); returns its width. */
    private int drawButton(GuiGraphics g, int x, int y, String label, double mx, double my) {
        int w = h.font().width(label) + 16;
        boolean hov = mx >= x && mx < x + w && my >= y && my < y + BTN_H;
        EditorSettingsChrome.panel(g, x, y, w, BTN_H, false, hov);
        g.drawString(h.font(), label, x + 8, y + 5, 0xFFFFFFFF, false);
        return w;
    }

    // ── 点击(与渲染同一几何源) / click handling (same geometry source as rendering) ──

    /** 点击:框内聚焦、框外失焦;按钮按下即生效(步进本地即时,应用发包)。 / click: focus in-box, unfocus out; buttons act on press (steppers local, apply sends). */
    void handleClick(double mx, double my) {
        if (!canAdjust() || mx < viewportLeft || mx >= viewportRight || my < viewportTop || my >= viewportBottom) {
            unfocusBox();
            return;
        }
        if (valueBox != null) {
            boolean inBox = mx >= boxX && mx <= boxX + boxW && my >= boxY && my <= boxY + BTN_H;
            if (inBox) { valueBox.setFocused(true); return; }
            if (valueBox.isFocused()) valueBox.setFocused(false);
        }
        if (!canAdjust()) return;
        boolean r1 = my >= stepY && my <= stepY + BTN_H;
        boolean r2 = my >= row2Y && my <= row2Y + BTN_H;
        if (r1 && mx >= minusX && mx <= minusX + minusW) setPending(Math.round(clamp(cur() - STEP) * 10.0) / 10.0);
        else if (r1 && mx >= plusX && mx <= plusX + plusW) setPending(Math.round(clamp(cur() + STEP) * 10.0) / 10.0);
        else if (r2 && mx >= resetX && mx <= resetX + resetW) setPending(DEFAULT_MS);
        else if (r2 && mx >= applyX && mx <= applyX + applyW) apply();
    }

    private double cur() { return Double.isNaN(pending) ? currentMs() : pending; }
    private double clamp(double v) { return Math.max(MIN_MS, Math.min(MAX_MS, v)); }
}
