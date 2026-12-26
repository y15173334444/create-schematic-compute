package io.github.y15173334444.create_schematic_compute.client;

import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.Input;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.ai.attributes.Attributes;
import org.lwjgl.glfw.GLFW;

import java.util.Locale;

/**
 * 抓取期间独占鼠标和方向键。状态只属于当前屏幕，不写全局按键，也不关闭编辑会话。
 * Captures look and movement for this screen alone, without changing global key states
 * or closing the editing session.
 */
final class ArPanelCarry {
    private static final String LABEL = "gui." + SchematicCompute.MOD_ID + ".ar_panel.";
    private static final double DRAG_THRESHOLD = 3;
    private boolean forward, back, left, right;
    private boolean adjusting, turned;
    private double lastX, lastY, startX, startY;
    private int previousMode;

    void capture(Minecraft mc) {
        var window = mc.getWindow().getWindow();
        previousMode = GLFW.glfwGetInputMode(window, GLFW.GLFW_CURSOR);
        lastX = mc.mouseHandler.xpos();
        lastY = mc.mouseHandler.ypos();
        // MouseHandler.grabMouse() 会关屏。这里只切换 GLFW 相对移动模式。
        // MouseHandler.grabMouse() closes the screen. Only switch GLFW to relative motion.
        GLFW.glfwSetInputMode(window, GLFW.GLFW_CURSOR, GLFW.GLFW_CURSOR_DISABLED);
    }

    void release(Minecraft mc) {
        forward = back = left = right = adjusting = turned = false;
        var window = mc.getWindow();
        mc.mouseHandler.setIgnoreFirstMove();
        GLFW.glfwSetInputMode(window.getWindow(), GLFW.GLFW_CURSOR, previousMode);
        if (previousMode == GLFW.GLFW_CURSOR_NORMAL && mc.isWindowActive()) {
            GLFW.glfwSetCursorPos(window.getWindow(), window.getScreenWidth() * .5, window.getScreenHeight() * .5);
        }
    }

    void key(Options options, int key, int scan, boolean down) {
        if (options.keyUp.matches(key, scan)) forward = down;
        if (options.keyDown.matches(key, scan)) back = down;
        if (options.keyLeft.matches(key, scan)) left = down;
        if (options.keyRight.matches(key, scan)) right = down;
    }

    // 只借用本次输入采样，松手后由原版 KeyboardInput 接管。Shift 留给距离微调。
    // Override just this input sample. Vanilla takes over on drop. Reserve Shift for fine distance.
    void movement(Minecraft mc, Input input) {
        var player = mc.player;
        if (player == null || !mc.isWindowActive() || mc.getOverlay() != null || player.isPassenger()) return;
        float speed = player.isMovingSlowly() ? (float) player.getAttributeValue(Attributes.SNEAKING_SPEED) : 1f;
        input.up = forward;
        input.down = back;
        input.left = left;
        input.right = right;
        input.forwardImpulse = Boolean.compare(forward, back) * speed;
        input.leftImpulse = Boolean.compare(left, right) * speed;
    }

    void rightDown() {
        adjusting = true;
        turned = false;
        startX = lastX;
        startY = lastY;
    }

    void rightUp(ArPanelDrag drag) {
        if (adjusting && !turned) drag.resetRotation();
        adjusting = false;
    }

    // 使用窗口的原始鼠标增量，避免 GUI 缩放改变转身速度。
    // Use window-space deltas to keep turning speed independent of GUI scale.
    void move(Minecraft mc, ArPanelDrag drag) {
        double x = mc.mouseHandler.xpos(), y = mc.mouseHandler.ypos();
        double dx = x - lastX, dy = y - lastY;
        lastX = x;
        lastY = y;
        if (mc.player == null || !mc.isWindowActive() || (dx == 0 && dy == 0)) return;
        double sensitivity = mc.options.sensitivity().get() * .6 + .2;
        double gain = 8 * sensitivity * sensitivity * sensitivity;
        if (!adjusting) {
            mc.player.turn(dx * gain, dy * gain * (mc.options.invertYMouse().get() ? -1 : 1));
            return;
        }
        if (!turned) {
            dx = x - startX;
            dy = y - startY;
            if (Math.hypot(dx, dy) < DRAG_THRESHOLD) return;
            turned = true;
        }
        drag.rotate(-dx * gain * .25, dy * gain * .25);
    }

    /** 操作者的准星与提示仅绘制到本地 HUD。 / The reticle and hints only appear on the operator's HUD. */
    static void draw(GuiGraphics g, Minecraft mc, ArPanelDrag drag, boolean valid) {
        int x = g.guiWidth() / 2, y = g.guiHeight() / 2;
        int accent = valid ? 0xFF75EADA : 0xFFFFB364;
        g.fill(x - 4, y - 1, x + 5, y + 2, 0xC010161D);
        g.fill(x - 1, y - 4, x + 2, y + 5, 0xC010161D);
        g.fill(x - 3, y, x + 4, y + 1, accent);
        g.fill(x, y - 3, x + 1, y + 4, accent);
        var distance = Component.translatable(LABEL + (valid ? "placing" : "blocked"),
            String.format(Locale.ROOT, "%.1f", drag.depth()));
        var hints = Component.translatable(LABEL + "controls");
        int w = Math.max(mc.font.width(distance), mc.font.width(hints));
        float scale = Math.min(1f, (g.guiWidth() - 12f) / Math.max(1, w + 12));
        if (scale <= 0) return;
        g.pose().pushPose();
        try {
            g.pose().translate(x, 7, 0);
            g.pose().scale(scale, scale, 1);
            g.fill(-w / 2 - 6, 0, w / 2 + 6, 26, 0xDC111B25);
            g.fill(-w / 2 - 6, 0, -w / 2 - 4, 26, accent);
            g.drawCenteredString(mc.font, distance, 0, 3, accent);
            g.drawCenteredString(mc.font, hints, 0, 15, 0xFFE7EDF2);
        } finally {
            g.pose().popPose();
        }
    }
}
