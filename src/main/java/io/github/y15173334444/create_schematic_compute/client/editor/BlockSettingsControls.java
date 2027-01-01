package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.EditorTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;

/** 方块设置沿用编辑器实时配色，原版控件仅负责输入。 / Block settings use the live editor theme; vanilla widgets only handle input. */
public final class BlockSettingsControls {
    private BlockSettingsControls() {}

    /** 整数像素矩形，命中与几何单源。 / Integer-pixel rect shared by geometry and hits. */
    public record Rect(int x, int y, int w, int h) {
        public boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    public static void panel(GuiGraphics g, int x, int y, int width, int height) {
        g.fill(x, y, x + width, y + height, NodeRenderer.PBG());
        g.fill(x + 1, y + 1, x + width - 1, y + 19, NodeRenderer.PHT());
        g.renderOutline(x, y, width, height, NodeRenderer.PBR());
    }

    public static void button(GuiGraphics g, Font font, Component label, int x, int y, int width, int height,
                              boolean active, boolean hover, boolean focused, boolean primary) {
        g.fill(x, y, x + width, y + height, hover && active ? NodeRenderer.HOV() : NodeRenderer.PHT());
        g.renderOutline(x, y, width, height, (focused || primary && active) ? NodeRenderer.ACC() : NodeRenderer.PBR());
        g.drawCenteredString(font, label, x + width / 2, y + (height - 8) / 2,
            !active ? NodeRenderer.CD : primary ? NodeRenderer.ACC() : NodeRenderer.CT);
    }

    public static final class Action extends AbstractButton {
        private final Consumer<Action> action;
        private final boolean primary;

        public Action(int x, int y, int width, int height, Component label, boolean primary, Consumer<Action> action) {
            super(x, y, width, height, label);
            this.primary = primary;
            this.action = action;
        }

        @Override public void onPress() { action.accept(this); }

        @Override protected void renderWidget(GuiGraphics g, int mx, int my, float pt) {
            button(g, Minecraft.getInstance().font, getMessage(), getX(), getY(), getWidth(), getHeight(),
                active, isHovered(), isFocused(), primary);
        }

        @Override protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }

    public static final class NumberField extends EditBox {
        private boolean valid = true;

        public NumberField(Font font, int x, int y, int width, int height, Component label) {
            super(font, x, y, width, height, label);
        }

        public void setValid(boolean valid) { this.valid = valid; }

        @Override public void renderWidget(GuiGraphics g, int mx, int my, float pt) {
            int x = getX(), y = getY(), w = getWidth(), h = getHeight();
            g.fill(x, y, x + w, y + h, NodeRenderer.PINS());
            g.renderOutline(x, y, w, h, !valid ? NodeRenderer.ERR() : isFocused() ? NodeRenderer.ACC() : NodeRenderer.PBR());
            setTextColor(valid ? EditorTheme.get().textBright() : NodeRenderer.ERR());
            // 暂用无边框绘制文本，保留原版输入和点击的内边距。 / Draw text without vanilla chrome, retaining input padding.
            g.pose().pushPose();
            try {
                g.pose().translate(4, (h - 8) / 2, 0);
                setBordered(false);
                super.renderWidget(g, mx - 4, my - (h - 8) / 2, pt);
            } finally {
                setBordered(true);
                g.pose().popPose();
            }
        }

        @Override public int getInnerWidth() { return getWidth() - 8; }
    }

    /** 整数刻度滑块：值域 [min,max]，刻度 = 整数值；文字消息由 updateMessage 决定。
     *  Integer-tick slider over [min, max]; the label text comes from updateMessage. */
    public static class Slider extends net.minecraft.client.gui.components.AbstractSliderButton {
        private final int min, max;
        private final java.util.function.IntConsumer consumer;

        public Slider(int x, int y, int width, Component label, int min, int max, int initial,
                      java.util.function.IntConsumer consumer) {
            this(x, y, width, 20, label, min, max, initial, consumer);
        }

        public Slider(int x, int y, int width, int height, Component label, int min, int max, int initial,
                      java.util.function.IntConsumer consumer) {
            super(x, y, width, height, label, (initial - (double) min) / (max - min));
            this.min = min;
            this.max = max;
            this.consumer = consumer;
        }

        public int selected() { return min + (int) Math.round(value * (max - min)); }
        float fraction() { return (float) value; }

        /** 外部同步（输入框打字 / 预览刷新）不回发 consumer。 / External sync never fires the consumer. */
        public void reflect(int tick) {
            value = (tick - (double) min) / (max - min);
            updateMessage();
        }

        @Override public void renderWidget(GuiGraphics g, int mx, int my, float pt) {
            int x = getX(), y = getY(), w = getWidth(), h = getHeight();
            g.fill(x, y, x + w, y + h, isHovered() ? NodeRenderer.HOV() : NodeRenderer.PINS());
            g.renderOutline(x, y, w, h, isFocused() ? NodeRenderer.ACC() : NodeRenderer.PBR());
            int thumb = x + 4 + (int) Math.round(value * (w - 8));
            g.fill(x + 4, y + h - 5, x + w - 4, y + h - 4, NodeRenderer.PBR());
            g.fill(x + 4, y + h - 5, thumb, y + h - 4, NodeRenderer.ACC());
            g.fill(thumb - 2, y + h - 7, thumb + 2, y + h - 2, NodeRenderer.ACC());
            g.drawCenteredString(Minecraft.getInstance().font, getMessage(), x + w / 2, y + 3, EditorTheme.get().textBright());
        }

        @Override protected void applyValue() { consumer.accept(selected()); }

        @Override protected void updateMessage() {}

        @Override public boolean keyPressed(int key, int scanCode, int modifiers) {
            int step = key == org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT ? -1
                : key == org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT ? 1 : 0;
            if (step == 0) return super.keyPressed(key, scanCode, modifiers);
            reflect(Math.clamp(selected() + step, min, max));
            applyValue();
            return true;
        }
    }
}
