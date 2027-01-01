package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.EditorTheme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialUi.*;

/** 第 84 帧展翼，第 156 帧转入对白。指南重播共用此镜头，不记录偏好。
 *  Wings spread at frame 84, dialogue starts at 156. Guide replays do not touch preferences. */
final class TutorialEntrance {
    private final TutorialSpeech greeting = new TutorialSpeech();
    private final long requested = System.nanoTime();
    private long started;
    private boolean preview;
    private Box close, skip;
    private boolean dismissed;

    TutorialEntrance() { TutorialDragon.prepare(); }

    // 中途加入旁观也能从相同位置重播。只传相对时间，不共享本机时钟。
    // Late viewers join the same point in the replay. Only relative time crosses the wire.
    int elapsedMillis() {
        return started == 0 ? 0 : Math.clamp((System.nanoTime() - started) / 1_000_000L, 0, 6499);
    }

    void seek(int millis) {
        preview = true;
        started = System.nanoTime() - Math.clamp(millis, 0, 6499) * 1_000_000L;
    }

    boolean render(GuiGraphics g, Font font, int width, int height, int mx, int my) {
        return render(g, font, width, height, mx, my, false);
    }

    boolean render(GuiGraphics g, Font font, int width, int height, int mx, int my, boolean intoLesson) {
        long now = System.nanoTime();
        double elapsed = started == 0 ? 0 : (now - started) * 1e-9;
        // 等操作者发回指南页，不能在网络延迟时露出旧的搜索结果。
        // Hold the last frame until the operator sends the guide, keeping stale searches hidden.
        if (preview) elapsed = Math.min(elapsed, 6.499);
        else if (elapsed >= 6.5) return true;
        Layout l = new Layout(width, height);
        close = l.close();
        skip = new Box(width - 82, height - 29, 75, 20);
        Box wide = l.stage();
        Box target = l.portrait();
        double a = intoLesson ? Math.clamp((elapsed - 4.55) / 1.95, 0, 1) : 0;
        a = a * a * (3 - 2 * a);
        int x = (int) Math.round(a * target.x()), y = (int) Math.round(a * target.y());
        Box stage = new Box(x, y, width - x, (int) Math.round(wide.h() * (1 - a) + target.h() * a));
        backdrop(g, stage);
        String hello = text("hello");
        greeting.sample(hello, (long) (elapsed * 1000));
        boolean ready = TutorialDragon.render(g, x, y, stage.w(), stage.h(), "entrance.full", elapsed, false, null, greeting);
        if (started == 0 && ready) started = now;
        var t = EditorTheme.get();
        if (!preview && !ready && now - requested > 5_000_000_000L) return true;
        if (a < .9) {
            g.fill(0, wide.bottom(), width, height, opaque(t.panelBg()));
            g.fill(0, wide.bottom(), width, wide.bottom() + 1, t.accent());
            g.drawString(font, text("name"), 10, height - 35, t.accentBright(), false);
            String line = ready ? hello.substring(0, greeting.visibleEnd()) : text("loading");
            g.drawString(font, font.plainSubstrByWidth(line, width - 105),
                10, height - 20, t.textBright(), false);
        }
        skip.button(g, font, text("skip_intro"), mx, my, true);
        close.button(g, font, "×", mx, my, false);
        return false;
    }

    boolean click(double x, double y, int button) {
        if (button != 0 || close == null) return false;
        dismissed = close.has(x, y);
        return dismissed || skip.has(x, y);
    }

    boolean dismissed() { return dismissed; }
}
