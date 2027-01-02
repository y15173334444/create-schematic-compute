package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.client.EditorTheme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import org.joml.Vector2i;
import org.lwjgl.glfw.GLFW;

import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialLesson.Phase.*;
import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialUi.*;

/** 一次教程拥有自己的画布、对白与播放时钟。渲染器只从屏幕读取视口尺寸。
 *  Each lesson owns its canvas, dialogue and clock. The renderer uses the screen for viewport bounds only. */
final class TutorialOverlay {
    TutorialLesson lesson;
    private TutorialCanvas canvas;
    private final Screen screen;
    private final TutorialPortrait portrait = new TutorialPortrait();
    private final TutorialSpeech dialogue = new TutorialSpeech();
    private TutorialEntrance entrance;
    private Layout layout;
    private long previous = Long.MIN_VALUE, remainder, typingMs;
    private String current;
    private boolean history;
    private int historyOffset, maxHistory;
    private int step;
    private long lastKey;
    private double mouseX, mouseY;

    TutorialOverlay(Screen screen, boolean first, NodeTutorial course) {
        this.screen = screen;
        lesson = new TutorialLesson(course);
        current = lesson.lineKey();
        canvas = new TutorialCanvas(screen, course);
        if (first) entrance = new TutorialEntrance();
    }

    void layout(int width, int height) {
        if (layout != null && layout.width() == width && layout.height() == height) return;
        layout = new Layout(width, height);
        Box view = layout.canvas();
        canvas.layout(view.x(), view.y(), view.w(), view.h());
    }

    private void syncLine() {
        if (current.equals(lesson.lineKey())) return;
        current = lesson.lineKey();
        typingMs = 0;
        dialogue.reset();
    }

    private void enterLesson() {
        entrance = null;
        previous = Long.MIN_VALUE;
        TutorialPreferences.markIntroSeen();
    }

    // 保留不足一毫秒的余数，避免高帧率下动作和打字一起变慢。回看期间停止整个课堂时钟。
    // Carry fractional milliseconds at high frame rates. History pauses the whole lesson clock.
    long frameDelta(long now) {
        if (history || entrance != null) return 0;
        long nanos = previous == Long.MIN_VALUE ? 0 : Math.clamp(now - previous, 0L, 200_000_000L);
        previous = now;
        nanos += remainder;
        remainder = nanos % 1_000_000L;
        return nanos / 1_000_000L;
    }

    void render(GuiGraphics g, Font font, int width, int height, int mx, int my, long now) {
        layout(width, height);
        mouseX = mx;
        mouseY = my;
        long delta = frameDelta(now);
        if (!history && entrance == null) {
            // 自动演示落线时这帧的时间仍归上一句，新对白从零开始。
            // The last demo frame belongs to the old line. Start the result from zero.
            typingMs += delta;
            lesson.tick(delta);
            syncLine();
        }
        var t = EditorTheme.get();
        int left = layout.left();
        g.fill(0, 0, width, height, opaque(t.windowBg()));
        canvas.render(g, font, lesson, mx, my);
        g.fill(0, 0, left, layout.canvas().y(), opaque(t.panelHeader()));
        String top = text(switch (lesson.phase()) {
            case PANEL_START, PANEL_PRACTICE, PANEL_PASSED -> "panel.practice";
            case PRACTICE, PASSED -> "exercise";
            case PANEL_DEMO, PANEL_RESULT -> lesson.course() == EncapTutorials.BOX ? "encapsulation.child" : "panel.demo";
            case PANEL_OPEN -> lesson.course() == EncapTutorials.BOX ? "example" : "panel.demo";
            default -> lesson.showingPanel() ? "panel.demo" : "example";
        });
        g.drawString(font, top, 7, 7, t.textBright(), false);
        String note = text("temporary");
        g.drawString(font, note, left - font.width(note) - 7, 7, t.textMuted(), false);
        caption(g, font, mx, my);
        g.fill(left, 0, width, height, opaque(t.panelBg()));
        g.fill(left, 0, left + 1, height, t.panelBorder());
        g.fill(left + 1, 0, width, 21, opaque(t.panelHeader()));
        String title = canvas.title();
        String shownTitle = fit(font, title, layout.log().x() - left - 10);
        g.drawString(font, shownTitle, left + 6, 7, t.textBright(), false);
        layout.close().button(g, font, "×", mx, my, false);
        layout.log().button(g, font, text(history ? "return" : "history"), mx, my, history);

        Box face = layout.portrait();
        if (entrance != null) {
            // 有阴影的算式文字有额外深度，登场背景须覆盖尚未露出的整张示例图。
            // Shadowed equation text writes depth. Keep the entrance above the unrevealed canvas.
            g.pose().pushPose();
            try {
                g.pose().translate(0, 0, 1);
                if (!entrance.render(g, font, width, height, mx, my, true)) return;
            } finally {
                g.pose().popPose();
            }
            enterLesson();
        }
        backdrop(g, face);
        String full = I18n.get(current);
        if (!history) {
            dialogue.sample(full, typingMs);
            lesson.fitNarration(dialogue.durationMs());
            // 台词可能早于演示结束，落线前继续看着线头讲解。
            // The line can finish before the demo. Stay with the wire until it lands.
            boolean finished = dialogue.finished() && !lesson.demonstrating();
            portrait.tick(lesson.motion(), lesson.cue(), finished, canvas.dragging(), delta);
            portrait.follow(canvas, lesson, layout.canvas(), mx, my, delta);
        }
        portrait.draw(g, face, dialogue);
        if (!title.equals(shownTitle) && mx >= left && mx < layout.log().x() && my < 21)
            g.renderTooltip(font, Component.literal(title), mx, my);
        Box speech = layout.speech();
        g.fill(left + 1, speech.y(), width, speech.y() + 1, t.panelBorder());
        int scale = layout.speechScale();
        g.pose().pushPose();
        try {
            g.pose().translate(speech.x(), speech.y(), 0);
            g.pose().scale(scale, scale, 1);
            var area = new Box(6, 21, speech.w() / scale - 14, speech.h() / scale - 22);
            g.drawString(font, text("name"), 6, 6, t.accentBright(), false);
            if (history) transcript(g, font, area);
            else drawLines(g, font, full, dialogue.visibleEnd(), area, t.textBright());
        } finally {
            g.pose().popPose();
        }
        if (history) {
            if (maxHistory > 0)
                g.drawString(font, text("read_log"), speech.x() + 6, layout.actions() + 5, t.textMuted(), false);
            return;
        }
        String primary = switch (lesson.phase()) {
            case PANEL_DEMO, DEMO -> "skip_demo";
            case PANEL_START, PANEL_PRACTICE -> null;
            case RESULT -> !dialogue.revealed() ? "reveal" : lesson.atEnd() ? "finish" : "next";
            case PANEL_INVITE, INVITE -> "try";
            case PASSED -> continueLabel();
            case PRACTICE -> null;
            default -> dialogue.revealed() ? "next" : "reveal";
        };
        if (lesson.phase() == PANEL_OPEN || lesson.phase() == PANEL_INVITE)
            layout.first().button(g, font, text(lesson.course().demo().isEmpty() ? "panel.preview" : "panel.wiring"),
                mx, my, false);
        if (lesson.writingFormula()) layout.first().button(g, font, text("formula.check"), mx, my, true);
        var skip = panelSkipButton();
        if (skip != null) skip.button(g, font, text("panel.skip"), mx, my, false);
        if (lesson.canReplay()) layout.first().button(g, font, text("again"), mx, my, false);
        if (lesson.phase() == INVITE) layout.first().button(g, font, text(continueLabel()), mx, my, false);
        if (primary != null) layout.last().button(g, font, text(primary), mx, my, true);
    }

    // 跳过练习沿用邀请画面的左侧位置，避免双击「我来试试」时误跳过。公式编辑时左侧用于检查。
    // Keep Skip on the left so a double-click on Try cannot skip the exercise. Formula editing needs that spot for Check.
    private Box panelSkipButton() {
        if (lesson.phase() != PANEL_START && lesson.phase() != PANEL_PRACTICE) return null;
        return lesson.writingFormula() ? layout.last() : layout.first();
    }

    // 目标与操作各自成行或并排，切换步骤不改变画布，也不拆散按键序列。
    // Keep the shortcut together and the canvas fixed, with room for a second row on narrow screens.
    private void caption(GuiGraphics g, Font font, int mx, int my) {
        var t = EditorTheme.get();
        Box box = layout.caption();
        String fullGoal = I18n.get(lesson.captionKey());
        if (lesson.phase() == PANEL_DEMO || lesson.phase() == PANEL_PRACTICE && !lesson.writingFormula()) {
            int count = lesson.panelSteps();
            fullGoal = (lesson.panelStep() + 1) + "/" + count + "  " + fullGoal;
        }
        String goal = fit(font, fullGoal, box.w());
        String hint = lesson.writingFormula() ? text("formula.shortcut") : "";
        if (lesson.phase() == INTRO || lesson.phase() == PREDICT || lesson.phase() == PANEL_OPEN)
            hint = text("observe");
        if (lesson.phase() == PRACTICE) {
            var binding = EditorKeys.sequence(EditorKeys.Action.DELETE_WIRE);
            if (!binding.isEmpty()) hint = text("remove", EditorKeys.seqText(binding,
                    button -> I18n.get("gui.create_schematic_compute.editorkeys.mouse." + button)));
        }
        String shown = fit(font, hint, box.w());
        int gap = shown.isEmpty() ? 0 : 14;
        int total = font.width(goal) + gap + font.width(shown);
        boolean stack = total > box.w();
        int x = box.x() + (box.w() - (stack ? font.width(goal) : total)) / 2;
        int y = box.y() + (box.h() - font.lineHeight) / 2 - (stack ? 5 : 0);
        g.drawString(font, goal, x, y, t.textBright(), false);
        if (!shown.isEmpty()) {
            int hx = stack ? box.x() + (box.w() - font.width(shown)) / 2 : x + font.width(goal) + gap;
            g.drawString(font, shown, hx, stack ? y + 11 : y, t.textMuted(), false);
        }
        if ((!fullGoal.equals(goal) || !hint.equals(shown)) && box.has(mx, my)) {
            var lines = font.split(Component.literal(hint.isEmpty() ? fullGoal : fullGoal + "\n" + hint), box.w() - 8);
            g.renderTooltip(font, lines, (sw, sh, px, py, w, h) ->
                    new Vector2i(box.x() + (box.w() - w) / 2, box.y() - h - 7), mx, my);
        }
    }

    private static String fit(Font font, String text, int width) {
        if (font.width(text) <= width) return text;
        return font.plainSubstrByWidth(text, Math.max(0, width - font.width("…"))) + "…";
    }

    // 按整句确定中英混排的换行位置，逐字显示时已经出现的字不跳行。
    // Wrap the complete bilingual line before revealing it, so words never jump between rows.
    private static List<String> wrap(Font font, String line, int width) {
        var lines = new ArrayList<String>();
        var breaks = BreakIterator.getLineInstance(Locale.ROOT);
        breaks.setText(line);
        for (int start = 0; start < line.length(); ) {
            int end = start + font.plainSubstrByWidth(line.substring(start), width).length();
            if (end == start) end = line.offsetByCodePoints(start, 1);
            if (end < line.length()) {
                int boundary = breaks.preceding(end + 1);
                if (boundary > start) end = boundary;
            }
            lines.add(line.substring(start, end));
            start = end;
        }
        return lines;
    }

    private static void drawLines(GuiGraphics g, Font font, String text, int remaining, Box area, int color) {
        var lines = wrap(font, text, area.w());
        int height = font.lineHeight + 2;
        int capacity = Math.max(1, (area.h() + 2) / height);
        // 长对白向上滚动，当前正在显示的字始终可见。 / Follow the latest glyph in long dialogue.
        int end = 0, count = 0;
        while (end < lines.size() && count < remaining) count += lines.get(end++).length();
        int start = Math.max(0, end - capacity);
        for (int i = start; i < end; i++) {
            String part = lines.get(i);
            if (i == end - 1) part = part.substring(0, part.length() - (count - remaining));
            g.drawString(font, part, area.x(), area.y() + (i - start) * height, color, false);
        }
    }

    private void transcript(GuiGraphics g, Font f, Box area) {
        var t = EditorTheme.get();
        int y = area.y();
        int height = f.lineHeight + 2;
        int capacity = Math.max(1, (area.h() + 2) / height);
        var lines = new ArrayList<String>();
        for (String key : lesson.history()) {
            lines.addAll(wrap(f, "› " + I18n.get(key), area.w() - 4));
        }
        maxHistory = Math.max(0, lines.size() - capacity);
        historyOffset = Math.min(maxHistory, historyOffset);
        int start = maxHistory - historyOffset;
        for (int i = start; i < Math.min(lines.size(), start + capacity); i++) {
            g.drawString(f, lines.get(i), area.x(), y, t.text(), false);
            y += height;
        }
        if (maxHistory > 0) {
            int y0 = area.y() + start * (area.h() - 12) / maxHistory;
            g.fill(area.right() + 3, y0, area.right() + 5, y0 + 12, t.accentBright());
        }
    }

    private String continueLabel() {
        return SignalTutorials.next(lesson.course()) == null ? "finish" : "signal.next";
    }

    private boolean nextOrFinish() {
        var next = lesson.nextExample();
        if (next == null) return true;
        lesson = next;
        canvas = new TutorialCanvas(screen, lesson.course());
        var area = layout.canvas();
        canvas.layout(area.x(), area.y(), area.w(), area.h());
        previous = Long.MIN_VALUE;
        remainder = step = historyOffset = 0;
        syncLine();
        return false;
    }

    private void advance() {
        if (!dialogue.revealed()) dialogue.reveal();
        else lesson.advance();
        syncLine();
    }

    boolean key(int key, int mods) {
        // 公式练习优先收起候选框。其他阶段仍由 Esc 直接退出。
        // Give formula suggestions first refusal on Escape. Elsewhere it exits immediately.
        if (key == GLFW.GLFW_KEY_ESCAPE)
            return entrance != null || history || !lesson.writingFormula() || !canvas.panelKey(key, mods, lesson);
        if (entrance != null || history) return false;
        if (lesson.phase() == PANEL_PRACTICE && canvas.panelKey(key, mods, lesson)) {
            syncLine();
            return false;
        }
        if (key == GLFW.GLFW_KEY_SPACE && !canvas.dragging()) {
            advance();
            return false;
        }
        if (lesson.phase() == PRACTICE) {
            int mask = ((mods & GLFW.GLFW_MOD_CONTROL) != 0 ? EditorKeys.MOD_CTRL : 0)
                | ((mods & GLFW.GLFW_MOD_SHIFT) != 0 ? EditorKeys.MOD_SHIFT : 0)
                | ((mods & GLFW.GLFW_MOD_ALT) != 0 ? EditorKeys.MOD_ALT : 0);
            deleteStep(key, mask, mouseX, mouseY);
        }
        return false;
    }

    void typed(char ch) {
        if (entrance == null && !history && lesson.phase() == PANEL_PRACTICE)
            canvas.panelTyped(ch, lesson);
    }

    // 仅匹配本课的删线操作，不能向真实编辑器的快捷键缓冲写入按键。
    // Match only delete-wire locally without feeding the editor's shortcut sequence.
    private boolean deleteStep(int key, int mods, double mx, double my) {
        var binding = EditorKeys.sequence(EditorKeys.Action.DELETE_WIRE);
        if (binding.isEmpty()) return false;
        long now = System.nanoTime();
        if (step >= binding.size() || now - lastKey > EditorKeys.SEQUENCE_TIMEOUT_MS * 1_000_000L) step = 0;
        lastKey = now;
        var next = binding.get(step);
        if (key != next.key() || (mods & next.mods()) != next.mods()) { step = 0; return false; }
        if (++step >= binding.size()) {
            step = 0;
            canvas.deleteHovered(mx, my, lesson);
            syncLine();
        }
        return true;
    }

    boolean click(double x, double y, int button) {
        if (entrance != null) {
            if (entrance.click(x, y, button)) {
                if (entrance.dismissed()) return true;
                enterLesson();
            }
            return false;
        }
        if (button == 0 && layout.close().has(x, y)) return true;
        if (button == 0 && layout.log().has(x, y)) {
            history = !history;
            previous = Long.MIN_VALUE;
            historyOffset = step = 0;
            canvas.cancelDrag();
            return false;
        }
        if (history) return false;
        if (x < layout.left()) {
            if (lesson.phase() == PRACTICE && !canvas.overSampleTable(x, y, lesson)
                    && deleteStep(EditorKeys.mouseStepKey(button), 0, x, y)) return false;
            canvas.click(x, y, button, lesson);
            syncLine();
        } else if (button == 0 && !canvas.dragging()) {
            var skip = panelSkipButton();
            if (layout.speech().has(x, y)) advance();
            else if (skip != null && skip.has(x, y)) lesson.skipPanel();
            else if (layout.first().has(x, y)) {
                if (lesson.phase() == INVITE) return nextOrFinish();
                if (lesson.writingFormula()) canvas.submitFormula(lesson);
                else if (lesson.phase() == PANEL_OPEN || lesson.phase() == PANEL_INVITE) lesson.skipPanel();
                else lesson.replay();
            } else if (skip == null && lesson.phase() != PRACTICE && layout.last().has(x, y)) {
                switch (lesson.phase()) {
                    case PANEL_DEMO, DEMO -> lesson.skipDemo();
                    case PANEL_INVITE, INVITE -> lesson.practice();
                    case RESULT -> {
                        if (lesson.atEnd() && dialogue.revealed()) return true;
                        advance();
                    }
                    case PASSED -> { return nextOrFinish(); }
                    default -> advance();
                }
            }
            syncLine();
        }
        return false;
    }

    void release(double x, double y, int button) {
        if (history || entrance != null) return;
        canvas.release(x, y, button, lesson);
        syncLine();
    }

    void drag(double x, double y, int button, double dx, double dy) {
        if (!history && entrance == null) canvas.drag(x, y, button, dx, dy);
    }

    void scroll(double x, double y, double delta) {
        if (history) historyOffset = Math.clamp(historyOffset + (int) Math.signum(delta) * 3, 0, maxHistory);
        else if (entrance == null) canvas.scroll(x, y, delta);
    }

    void pinch(double scale, double x, double y) {
        if (!history && entrance == null) canvas.pinch(scale, x, y);
    }

    // ── 旁观同步 / spectator sync ──
    // 副本只从快照取状态，不接任何输入方法；对白打字按各客户端语言本地走。
    // The replica only reads snapshots — no input method is ever called; dialogue typing stays per-client.

    void captureRemote(net.minecraft.nbt.CompoundTag tag) {
        var lessonTag = new net.minecraft.nbt.CompoundTag();
        lesson.captureRemote(lessonTag);
        tag.put("lesson", lessonTag);
        var canvasTag = new net.minecraft.nbt.CompoundTag();
        canvas.captureRemote(canvasTag);
        tag.put("canvas", canvasTag);
        tag.putBoolean("history", history);
        if (history) tag.putInt("historyOffset", historyOffset);
        // 首次登场只传相对时钟（seek 语义）；旁观端绝不落本人偏好。 / The entrance crosses as a
        // relative clock only (seek semantics) — the watcher's own preferences are never written.
        if (entrance != null) tag.putInt("entranceMs", entrance.elapsedMillis());
    }

    void applyRemote(net.minecraft.nbt.CompoundTag tag) {
        lesson.applyRemote(tag.getCompound("lesson"));
        canvas.applyRemote(tag.getCompound("canvas"));
        history = tag.getBoolean("history");
        historyOffset = Math.max(0, tag.getInt("historyOffset"));
        if (tag.contains("entranceMs")) {
            if (entrance == null) entrance = new TutorialEntrance();
            // seek 进 preview：副本钉在操作者的时钟上，动画停在末帧也绝不自动揭幕（不越过操作者）。
            // seek() switches on preview mode: the replica pins to the operator's clock and, even
            // holding the last frame, never reveals the lesson on its own (never ahead of the operator).
            entrance.seek(Math.clamp(tag.getInt("entranceMs"), 0, 6499));
        } else if (entrance != null) {
            // 操作者揭幕（跳过或演完）：只换画面。enterLesson 会写登场偏好，副本必须绕开。
            // The operator revealed the lesson (skipped or finished): switch frames only.
            // enterLesson writes the intro flag — the replica must bypass it.
            entrance = null;
            previous = Long.MIN_VALUE;
        }
        // 对白行与课堂对齐后打字计时从零走本地语言文本。 / Align the line; typing restarts on the local translation.
        syncLine();
    }
}
