package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.Config;
import io.github.y15173334444.create_schematic_compute.client.BudgetClientState;
import io.github.y15173334444.create_schematic_compute.network.BudgetSetPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.FormattedText;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.Locale;

import static io.github.y15173334444.create_schematic_compute.client.editor.EditorSettingsChrome.*;

/**
 * 设置面板「公式预算」页：显示服务端权威的 formulaBudgetMs；OP 可以<b>直接输入</b>（Enter 即应用）、拖滑杆，
 * 或按步进按钮（按住连发）调整后应用（C2S {@link BudgetSetPacket}，服务端裁定权限、钳制区间、写当前世界
 * SERVER 配置并落盘广播）；非 OP 只读。所有调整手段（输入框 / 滑杆 / 步进 / 方向键 / 恢复默认）只改「待应用值」，
 * 按「应用」或 Enter 才提交；同步落点的高亮反馈消除「点了没反应」的往返延迟观感。
 * The settings panel's Formula Budget page: shows the server-authoritative formulaBudgetMs. An OP
 * can <b>type a value</b> (Enter applies), drag the slider, or step with buttons that repeat while
 * held, then apply (C2S {@link BudgetSetPacket} — the server rules on permission, clamps the range,
 * writes this world's SERVER config and saves before broadcasting); everyone else sees it read-only.
 * Every control (box / slider / steppers / arrow keys / default) only stages the pending value, and
 * Apply or Enter submits; a highlight on the sync landing closes the round-trip feedback loop.
 */
final class EditorSettingsBudgetTab {

    private static final double STEP = 0.5, DEFAULT_MS = 3.0;
    private static final String BUDGET = "gui.create_schematic_compute.budget.";
    private static final int BOX_W = 64, BOX_H = 18, BOX_LENGTH = 6, GAP = 8;
    /** 大字读数的高度、滑杆轨道两端内缩、滑钮尺寸、轨道粗细。 */
    private static final int HERO_H = 20, SLIDER_INSET = 4, KNOB_W = 8, KNOB_H = 16, TRACK_H = 8;
    /** 长按连发：首次延迟与之后的间隔。 / Hold-to-repeat: the initial delay, then the period. */
    private static final long REPEAT_DELAY_MS = 350, REPEAT_PERIOD_MS = 90;

    private final EditorSettingsHost h;

    /** 数值输入框（懒创建——font 在屏幕 init 后才可用）。 / the value box (lazy — the font exists only after screen init). */
    private EditBox valueBox;
    private int boxX, boxY;
    /** 解析后的待应用值（NaN = 输入无效）。 / the parsed pending value (NaN = invalid input). */
    private double pending = Double.NaN;
    /** 已见过的同步时间戳（判定「同步落点」以闪烁反馈）。 / the last-seen sync stamp (a change starts the flash). */
    private long seenSyncStamp = 0L, flashUntil = 0L;

    // ── 几何（每帧渲染时刷新，命中用）/ geometry (refreshed per render; used by hit-testing) ──
    private int heroY, stepY, row2Y, sliderX, sliderY, sliderW;
    private int minusX, plusX, resetX, applyX, minusW, plusW, resetW, applyW;
    private int scroll, maxScroll, viewportLeft, viewportRight, viewportTop, viewportBottom;
    /** 长按连发：按住的步进按钮（0 = 减，1 = 加，-1 = 无）与下一次触发的时刻。 */
    private int heldStep = -1;
    private long repeatAt;
    private boolean sliderDrag;

    EditorSettingsBudgetTab(EditorSettingsHost h) { this.h = h; }

    // 操作者的权限只决定旁观画面上有哪些控件，不授予修改权限。
    // The operator's permission controls which widgets appear, never the viewer's right to edit.
    private record Panel(double serverMs, boolean adjustable, boolean flash) {}
    private Panel panel;

    private boolean showControls() { return panel == null ? canAdjust() : panel.adjustable(); }
    private boolean flashing() { return panel == null ? System.currentTimeMillis() < flashUntil : panel.flash(); }

    CompoundTag capturePanel() {
        var tag = new CompoundTag();
        tag.putInt("scroll", scroll);
        tag.putDouble("server", currentMs());
        tag.putBoolean("flash", flashing());
        if (showControls()) {
            tag.putBoolean("adjustable", true);
            tag.putBoolean("drag", sliderDrag);
            tag.putInt("step", heldStep);
            // 输入框滚出视口时，滑杆和读数仍可能可见。只传解析后的值，不传原文。
            // The slider and readout may still be visible when the field scrolls out. Omit raw text then.
            if (valueBox != null && visible(boxY, BOX_H))
                tag.put("field", ArGraphPresentation.field(valueBox, BOX_LENGTH));
            else if (Double.isFinite(pending) && (visible(sliderY, KNOB_H) || visible(heroY, HERO_H) && !flashing()))
                tag.putDouble("pending", pending);
        }
        return tag;
    }

    private boolean visible(int y, int height) {
        return viewportLeft < viewportRight && viewportTop < viewportBottom
            && y < viewportBottom && y + height > viewportTop;
    }

    void applyPanel(CompoundTag tag) {
        double server = tag.getDouble("server");
        if (!(server >= EditorSettingsSlider.MIN && server <= EditorSettingsSlider.MAX))
            throw new IllegalArgumentException("Invalid AR formula budget");
        panel = new Panel(server, tag.getBoolean("adjustable"), tag.getBoolean("flash"));
        scroll = Math.clamp(tag.getInt("scroll"), 0, 1_000_000);
        heldStep = panel.adjustable() && tag.contains("step") ? Math.clamp(tag.getInt("step"), -1, 1) : -1;
        sliderDrag = panel.adjustable() && tag.getBoolean("drag");
        var field = tag.getCompound("field");
        if (panel.adjustable() && field.contains("text", Tag.TAG_STRING)) {
            ensureBox();
            ArGraphPresentation.reflect(valueBox, field, BOX_LENGTH);
            pending = parse(valueBox.getValue());
        } else {
            valueBox = null;
            double value = tag.getDouble("pending");
            pending = panel.adjustable() && value >= EditorSettingsSlider.MIN && value <= EditorSettingsSlider.MAX
                ? value : Double.NaN;
        }
    }

    // ── 纯函数（测试直接调）/ pure helpers (called directly by tests) ──

    /** 解析输入：逗号容差 → 钳制 → 一位小数；无效返回 NaN。 / Parse the input: comma-tolerant → clamp → one decimal; NaN when invalid. */
    static double parse(String text) {
        try {
            double v = Double.parseDouble(text.trim().replace(',', '.'));
            if (!Double.isFinite(v)) return Double.NaN;
            return Math.round(Math.max(EditorSettingsSlider.MIN, Math.min(EditorSettingsSlider.MAX, v)) * 10.0) / 10.0;
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    /** 一位小数；整数也带「.0」。 / One decimal; whole numbers keep their ".0". */
    static String fmt(double v) {
        double r = Math.round(v * 10.0) / 10.0;
        return r == Math.floor(r) && !Double.isInfinite(r) ? String.format(Locale.ROOT, "%.1f", r) : String.valueOf(r);
    }

    // ── 权威值 / the authoritative value ──

    /** 权威现值：优先 BudgetSyncPacket 广播值，未收到过包时回落登录同步的 SERVER 配置副本。
     *  The authoritative value: the BudgetSyncPacket broadcast when one has arrived, else the
     *  login-synced SERVER config copy. */
    private double currentMs() {
        if (panel != null) return panel.serverMs();
        double s = BudgetClientState.serverMs();
        if (s >= 0) return s;
        try { return Config.FORMULA_BUDGET_MS.get(); }
        catch (IllegalStateException e) { return DEFAULT_MS; } // 配置未装载窗口 / pre-load window
    }

    /** 调整权限以服务端裁定为准。 / Adjustability follows the server's ruling. */
    private boolean canAdjust() { return panel == null && BudgetClientState.canAdjust(); }

    // ── 输入框 / the value box ──

    private void ensureBox() {
        if (valueBox != null) return;
        valueBox = new EditBox(h.font(), boxX, boxY, BOX_W, BOX_H, net.minecraft.network.chat.Component.literal("budget"));
        valueBox.setMaxLength(BOX_LENGTH);
        valueBox.setBordered(false);
        if (panel != null) {
            valueBox.setEditable(false);
            return;
        }
        valueBox.setResponder(text -> pending = parse(text));
        valueBox.setValue(fmt(currentMs()));
    }

    /** 应用：输入有效才发包；输入框文本吸附到钳制后的值（输 50 回车 → 框里变 20.0，所见即所得）。
     *  Apply: sends only a valid value; the box text snaps to the clamped value (typing 50 + Enter
     *  shows 20.0 — WYSIWYG). */
    private void apply() {
        double v = valueBox != null ? parse(valueBox.getValue()) : Double.NaN;
        if (!canAdjust() || Double.isNaN(v)) return;
        setPending(v);
        PacketDistributor.sendToServer(new BudgetSetPacket(v));
    }

    private void setPending(double v) {
        pending = v;
        if (valueBox != null) valueBox.setValue(fmt(v));
    }

    /** 待应用值；没有则取权威现值。 / The pending value, or the authoritative one when nothing is staged. */
    private double cur() { return Double.isNaN(pending) ? currentMs() : pending; }

    /** 步进一档并暂存（方向：+1 加、-1 减）。 / Step one stop and stage it (+1 up, -1 down). */
    private void step(int direction) {
        setPending(EditorSettingsSlider.snap(cur() + direction * STEP));
    }

    // ── 焦点路由（屏幕 keyPressed / charTyped 转发）/ focus routing ──

    boolean boxFocused() { return valueBox != null && valueBox.isFocused() && canAdjust(); }

    void unfocusBox() { if (valueBox != null) valueBox.setFocused(false); }

    /** Enter = 应用，方向键 = 步进，其余按键转发输入框。 / Enter applies, the arrow keys step, everything else goes to the box. */
    boolean boxKeyPressed(int key, int sc, int mod) {
        if (panel != null) return false;
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) { apply(); return true; }
        if (key == GLFW.GLFW_KEY_UP || key == GLFW.GLFW_KEY_DOWN) { step(key == GLFW.GLFW_KEY_UP ? 1 : -1); return true; }
        return valueBox.keyPressed(key, sc, mod);
    }

    boolean boxCharTyped(char ch, int mod) { return panel == null && valueBox.charTyped(ch, mod); }

    // ── 渲染 / rendering ──

    void renderBudgetTab(GuiGraphics g, int mx, int my, int cx, int cy, int contentRight, float pt) {
        int contentW = Math.max(1, contentRight - cx);
        Font font = h.font();
        viewportLeft = cx;
        viewportRight = contentRight;
        viewportTop = cy;
        viewportBottom = h.h() - 8;
        if (viewportRight <= viewportLeft || viewportBottom <= viewportTop) return;
        if (panel == null) repeat();

        var description = font.split(FormattedText.of(I18n.get(BUDGET + "desc1") + "\n" + I18n.get(BUDGET + "desc2")), contentW);
        boolean adjustable = showControls();
        int total = 15 + description.size() * 12 + 6 + HERO_H + 10 + KNOB_H + 12
            + (adjustable ? BOX_H + 6 + BOX_H : 12) + 8;
        maxScroll = Math.max(0, total - (viewportBottom - viewportTop));
        scroll = Math.min(scroll, maxScroll);
        g.enableScissor(viewportLeft, viewportTop, viewportRight, viewportBottom);
        int top = cy - scroll;
        label(g, font, I18n.get(BUDGET + "title"), cx, top + 2, contentW, accentBright());
        int ly = top + 15;
        for (var line : description) {
            g.drawString(font, line, cx, ly, textMuted(), false);
            ly += 12;
        }
        ly += 6;

        // 同步落点闪烁：时间戳一变就高亮 800ms。 / Sync-landing flash: a stamp change highlights for 800 ms.
        if (panel == null) {
            long stamp = BudgetClientState.syncStamp();
            if (stamp != seenSyncStamp) { seenSyncStamp = stamp; flashUntil = stamp + 800; }
        }
        boolean flash = flashing();
        double server = currentMs();
        boolean editing = adjustable && !Double.isNaN(pending) && Math.abs(pending - server) > 1e-9;
        if (!adjustable) unfocusBox();

        // 读数：当前值两倍大字，旁边是待应用的值。 / Readout: the current value at double size, the pending one beside it.
        heroY = ly;
        String hero = fmt(server);
        g.pose().pushPose();
        g.pose().translate(cx, ly, 0f);
        g.pose().scale(2f, 2f, 1f);
        g.drawString(font, hero, 0, 0, flash ? success() : textBright(), false);
        g.pose().popPose();
        int beside = cx + font.width(hero) * 2 + 6;
        g.drawString(font, I18n.get(BUDGET + "now"), beside, ly + 1, textMuted(), false);
        String note = flash ? I18n.get(BUDGET + "applied") : editing ? I18n.get(BUDGET + "pending", fmt(pending)) : "";
        if (!note.isEmpty()) g.drawString(font, note, beside, ly + 11, flash ? success() : accentBright(), false);
        ly += HERO_H + 10;

        // 滑杆：与输入框双向同步，拖动只暂存。 / Slider: two-way with the box; dragging only stages.
        if (adjustable) {
            sliderX = cx + SLIDER_INSET;
            sliderW = Math.max(0, contentW - 2 * SLIDER_INSET - KNOB_W);
            sliderY = ly + (KNOB_H - TRACK_H) / 2;
            drawSlider(g, mx, my, cur());
            ensureBox();
            // 行 1：数值框 + 两个步进钮，框与按钮同高对齐。 / Row 1: the value box + two steppers, one row height.
            ly += KNOB_H + 12;
            stepY = ly;
            boxX = cx;
            boxY = ly;
            valueBox.setX(boxX);
            valueBox.setWidth(BOX_W);
            valueBox.setHeight(BOX_H);
            // EditBox 无边框时文字画在恰好 getY()，控件整体下移让 8px 文字落在框内居中。
            // With bordered=false EditBox draws the text at exactly getY(), so the widget shifts down to centre it.
            valueBox.setY(boxY + (BOX_H - 8) / 2);
            int color = Double.isNaN(pending) ? error() : textBright();
            if (panel == null) valueBox.setTextColor(color);
            else valueBox.setTextColorUneditable(color);
            g.fill(boxX, boxY, boxX + BOX_W, boxY + BOX_H, valueBox.isFocused() ? panelHeader() : insetBg());
            g.renderOutline(boxX, boxY, BOX_W, BOX_H, valueBox.isFocused() ? accentBright() : sysBorder());
            valueBox.render(g, mx, my, pt);
            String minus = "- " + fmt(STEP), plus = "+ " + fmt(STEP);
            minusW = buttonWidth(font, minus);
            plusW = buttonWidth(font, plus);
            minusX = cx + BOX_W + 6 + GAP;
            plusX = minusX + minusW + GAP;
            button(g, font, minusX, stepY, minusW, BOX_H, minus, ButtonState.NORMAL, heldStep == 0 || in(minusX, stepY, minusW, mx, my));
            button(g, font, plusX, stepY, plusW, BOX_H, plus, ButtonState.NORMAL, heldStep == 1 || in(plusX, stepY, plusW, mx, my));
            // 行 2：恢复默认 + 应用。 / Row 2: default + apply.
            row2Y = stepY + BOX_H + 6;
            resetX = cx;
            resetW = buttonWidth(font, I18n.get(BUDGET + "reset"));
            applyX = resetX + resetW + GAP;
            applyW = buttonWidth(font, I18n.get(BUDGET + "apply"));
            button(g, font, resetX, row2Y, resetW, BOX_H, I18n.get(BUDGET + "reset"), ButtonState.NORMAL, in(resetX, row2Y, resetW, mx, my));
            button(g, font, applyX, row2Y, applyW, BOX_H, I18n.get(BUDGET + "apply"), editing ? ButtonState.PRIMARY : ButtonState.NORMAL,
                in(applyX, row2Y, applyW, mx, my));
        } else {
            label(g, font, I18n.get(BUDGET + "no_perm"), cx, ly, contentW, textMuted());
        }
        g.disableScissor();
    }

    private void drawSlider(GuiGraphics g, int mx, int my, double value) {
        if (sliderW <= 0) return;
        int trackY = sliderY, mid = trackY + TRACK_H / 2, right = sliderX + sliderW;
        g.fill(sliderX, trackY, right, trackY + TRACK_H, insetBg());
        int pos = EditorSettingsSlider.valueToPos(value, sliderW);
        int knobX = sliderX + pos;
        g.fill(sliderX, mid, knobX, mid + 1, accent());
        // 默认值刻度。 / The default-value notch.
        int notch = sliderX + EditorSettingsSlider.valueToPos(DEFAULT_MS, sliderW);
        g.fill(notch, trackY - 3, notch + 1, trackY + TRACK_H + 3, textMuted());
        boolean hover = my >= sliderY - 4 && my < sliderY + KNOB_H + 4 && mx >= sliderX - 6 && mx < right + 6;
        g.fill(knobX, sliderY, knobX + KNOB_W, sliderY + KNOB_H, hover || sliderDrag ? panelHeader() : panelBg());
        g.renderOutline(knobX, sliderY, KNOB_W, KNOB_H, hover || sliderDrag ? accentBright() : sysBorder());
    }

    private static boolean in(int x, int y, int w, double mx, double my) {
        return mx >= x && mx < x + w && my >= y && my < y + BOX_H;
    }

    // ── 输入 / input ──

    void scroll(double my, double sy) {
        if (panel != null) return;
        if (my >= viewportTop && my < viewportBottom) scroll = Math.clamp(scroll - (int) Math.signum(sy) * 24, 0, maxScroll);
    }

    /** 点击：框内聚焦、框外失焦；滑杆与按钮按下即暂存（应用才发包）。 / Click: focus inside the box, unfocus outside;
     *  the slider and the buttons stage at once (only Apply sends). */
    void handleClick(double mx, double my) {
        if (panel != null) return;
        if (!canAdjust() || mx < viewportLeft || mx >= viewportRight || my < viewportTop || my >= viewportBottom) {
            unfocusBox();
            return;
        }
        ensureBox();
        if (mx >= boxX && mx < boxX + BOX_W && my >= boxY && my < boxY + BOX_H) {
            valueBox.setFocused(true);
            valueBox.mouseClicked(mx, my, GLFW.GLFW_MOUSE_BUTTON_LEFT);
            return;
        }
        unfocusBox();
        if (sliderW > 0 && my >= sliderY - 4 && my < sliderY + KNOB_H + 4 && mx >= sliderX - 6 && mx < sliderX + sliderW + 6) {
            sliderDrag = true;
            setPending(EditorSettingsSlider.posToValue(mx - sliderX, sliderW));
            return;
        }
        if (my >= stepY && my < stepY + BOX_H) {
            if (mx >= minusX && mx < minusX + minusW) { press(0); return; }
            if (mx >= plusX && mx < plusX + plusW) { press(1); return; }
        }
        if (my >= row2Y && my < row2Y + BOX_H) {
            if (mx >= resetX && mx < resetX + resetW) setPending(DEFAULT_MS);
            else if (mx >= applyX && mx < applyX + applyW) apply();
        }
    }

    /** 拖动滑杆：只暂存。 / Dragging the slider only stages. */
    void dragTo(double mx) {
        if (panel == null && sliderDrag) setPending(EditorSettingsSlider.posToValue(mx - sliderX, sliderW));
    }

    /** 松开鼠标：结束滑杆拖动与长按连发。 / The button went up: end the slider drag and the hold-to-repeat. */
    void release() {
        if (panel != null) return;
        sliderDrag = false;
        heldStep = -1;
    }

    private void press(int direction) {
        step(direction == 0 ? -1 : 1);
        heldStep = direction;
        repeatAt = System.currentTimeMillis() + REPEAT_DELAY_MS;
    }

    /** 长按连发：左键仍按着就按周期继续步进，松开即停。 / Hold-to-repeat: while the button stays down, keep stepping at the period. */
    private void repeat() {
        if (heldStep < 0) return;
        if (!leftButtonDown()) { heldStep = -1; return; }
        long now = System.currentTimeMillis();
        if (now >= repeatAt) {
            step(heldStep == 0 ? -1 : 1);
            repeatAt = now + REPEAT_PERIOD_MS;
        }
    }

    private static boolean leftButtonDown() {
        var window = Minecraft.getInstance().getWindow();
        return window != null
            && GLFW.glfwGetMouseButton(window.getWindow(), GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
    }
}
