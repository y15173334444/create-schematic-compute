package io.github.y15173334444.create_schematic_compute.client.editor;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.Nullable;

import java.util.function.BooleanSupplier;

/** 待机旁观只同步相对时间，样例图、字幕和取色器都在本机绘制。
 *  Share only elapsed time. Render the sample graph, captions and picker locally. */
public final class ArPanelIdleView {
    private static final int LOOP_MS = (int) (GraphIdleShowcase.LOOP_SECONDS * 1000);
    private static final long MS = 1_000_000L;
    private GraphIdleShowcase showcase;

    static boolean capture(GraphIdleSession session, CompoundTag state, long now) {
        long wake = session.wakeNanos(now);
        if (wake >= 0) state.putInt("wake", (int) (wake / MS));
        long elapsed = session.showcaseNanos(now);
        if (elapsed < 0) return false;
        state.putInt("idle", (int) (elapsed / MS % LOOP_MS));
        return true;
    }

    record Frame(double seconds, @Nullable GraphIdleSession.WakeFade fade) {}

    // 详情到达时才对时。后续光标包只更新位置，不重置演示或唤醒进度。
    // Anchor on receipt of the details. Cursor-only updates never restart playback or the fade.
    static @Nullable Frame frame(CompoundTag state, long ageNs) {
        if (ageNs < 0) return null;
        int elapsed = state.getInt("idle");
        if (state.contains("idle") && (!state.contains("idle", Tag.TAG_INT) || elapsed < 0 || elapsed >= LOOP_MS))
            return null;
        double seconds = state.contains("idle") ? elapsed / 1000.0 + ageNs / 1e9 : -1;
        if (!state.contains("wake")) return new Frame(seconds, null);
        if (!state.contains("wake", Tag.TAG_INT)) return null;
        long wake = state.getInt("wake") * MS;
        var start = GraphIdleSession.fadeAt(wake, seconds);
        if (start == null || start.overShowcase() != (seconds >= 0)) return null;
        var fade = GraphIdleSession.fadeAt(wake + ageNs, seconds);
        return new Frame(fade != null && fade.overShowcase() ? seconds : -1, fade);
    }

    /** 压黑时保留演示，揭黑时回到真实图。画笔没有输入时钟，也不显示本机帧率。
     *  Dip over the demo and reveal the real graph. No local input timer or FPS badge. */
    public boolean render(CompoundTag state, long ageNs, Screen screen, Font font, GuiGraphics g,
                          BooleanSupplier drawGraph) {
        var frame = frame(state, ageNs);
        if (frame == null) return false;
        if (frame.seconds() >= 0) {
            if (showcase == null) showcase = new GraphIdleShowcase(screen);
            showcase.render(g, font, screen.width, screen.height, frame.seconds(), false);
        } else if (!drawGraph.getAsBoolean()) return false;
        AbstractGraphScreen.drawWakeOverlay(g, screen.width, screen.height, frame.fade());
        return true;
    }
}
