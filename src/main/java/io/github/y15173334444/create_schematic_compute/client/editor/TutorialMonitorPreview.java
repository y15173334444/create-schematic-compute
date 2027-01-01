package io.github.y15173334444.create_schematic_compute.client.editor;

import com.mojang.math.Axis;
import io.github.y15173334444.create_schematic_compute.client.EditorTheme;
import io.github.y15173334444.create_schematic_compute.client.renderer.MonitorClipMath;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

import java.util.ArrayList;
import java.util.Locale;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialUi.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.*;

/** 显示器教程的小屏，只画临时节点和脚本预设的输入。
 *  A miniature display driven exclusively by the lesson node and scripted inputs. */
final class TutorialMonitorPreview {
    private static final int SIDE = 16;
    private Box bounds = new Box(0, 0, 0, 0);
    private Box labels = bounds, screen = bounds;

    Box bounds() { return bounds; }
    Box labels() { return labels; }
    Box screen() { return screen; }

    // 状态与屏幕左右并列。接线前后占用相同高度，字幕保留在画布下方。
    // Keep status beside the screen and reserve the same height before and after wiring.
    int layout(Box area) {
        int h = area.w() < 160 || area.h() < 108 ? 0 : Math.clamp(area.h() / 3, 54, 120);
        bounds = new Box(area.x(), area.bottom() - h, area.w(), h);
        if (h == 0) {
            labels = screen = bounds;
            return area.h();
        }
        int gutter = Math.clamp(area.w() / 4, 68, 92);
        int width = Math.min(area.w() - gutter - 16, (h - 10) * 5 / 2);
        int x = area.x() + (area.w() - gutter - 6 - width) / 2;
        labels = new Box(x, bounds.y() + 5, gutter, h - 10);
        screen = new Box(labels.right() + 6, labels.y(), width, labels.h());
        return area.h() - h;
    }

    // 每次开课重新画向右的箭头或三帧电池。各帧、各节点均独享自己的像素。
    // Draw a right arrow or three battery levels afresh. No arrays are shared between frames or nodes.
    static void seedPixels(GraphNode node) {
        if (node.type != IMAGE && node.type != IMAGE_SEQUENCE) return;
        node.imageWidth = node.imageHeight = SIDE;
        node.imagePixels = new int[SIDE * SIDE];
        if (node.type == IMAGE) {
            for (int y = 2; y < 14; y++) {
                int dy = Math.min(y - 2, 13 - y);
                for (int x = dy >= 4 ? 1 : 9; x <= 9 + dy; x++)
                    node.imagePixels[y * SIDE + x] = y < 8 ? 0xFF88F5FF : 0xFF27BEE8;
            }
            return;
        }
        int[] colors = {0xFFFF7665, 0xFFFFCF57, 0xFF55F59B};
        node.imageSequenceFrames = new ArrayList<>();
        for (int level = 0; level < colors.length; level++) {
            int[] frame = new int[SIDE * SIDE];
            for (int y = 3; y <= 12; y++) {
                for (int x = 0; x <= 13; x++) {
                    if (x == 0 || x == 13 || y == 3 || y == 12) frame[y * SIDE + x] = 0xFFE3F5FF;
                    else if (y >= 5 && y <= 10 && x >= 2 && x <= 4 + 4 * level && x % 4 != 1)
                        frame[y * SIDE + x] = colors[level];
                }
                if (y >= 6 && y <= 9) frame[y * SIDE + 14] = frame[y * SIDE + 15] = 0xFFE3F5FF;
            }
            node.imageSequenceFrames.add(frame);
        }
        node.imagePixels = node.imageSequenceFrames.getFirst().clone();
    }

    static boolean visible(NodeType type, boolean running) {
        return running || type == TEXT || type == IMAGE || type == IMAGE_SEQUENCE;
    }

    static String content(GraphNode node, float[] inputs) {
        return node.type == TEXT ? node.displayText : String.format(Locale.ROOT, "%.1f", input(inputs, 0));
    }

    private static float input(float[] inputs, int pin) {
        return inputs != null && pin < inputs.length ? inputs[pin] : 0;
    }

    // 接线只改变归一化偏移、转角和帧号。停机时保留图层自身的旋转。
    // Signals supply normalized offsets, rotation and frame. The layer's own rotation survives a stop.
    record Image(float dx, float dy, float rotation, int frame) {
        String effect() {
            if (rotation != 0) return Math.round(rotation) + "°";
            return dy != 0 ? "Y " + Math.round(dy * 100) + "%" : "X " + Math.round(dx * 100) + "%";
        }
    }

    static Image image(GraphNode node, boolean running, float[] inputs) {
        boolean sequence = node.type == IMAGE_SEQUENCE;
        if (!running) return new Image(0, 0, node.displayRotation, 0);
        float[] p = node.params;
        float dx = input(inputs, 0) * (p[3] > .5f ? -p[0] : p[0]);
        float dy = input(inputs, 1) * (p[4] > .5f ? -p[1] : p[1]);
        int frame = sequence && node.imageSequenceFrames != null && !node.imageSequenceFrames.isEmpty()
            ? Math.clamp(Math.round(input(inputs, 2)), 0, node.imageSequenceFrames.size() - 1) : 0;
        return new Image(dx, dy, node.displayRotation + input(inputs, sequence ? 3 : 2) * p[2], frame);
    }

    // HUD 局部坐标向上为正，GUI 向下为正，纵坐标与滚转角一起反号。
    // HUD local Y points up and GUI Y points down. Mirror both the ordinate and the roll angle.
    record Ladder(float pitch, float roll, float range, float interval) {
        double y(float mark, int halfHeight) { return -MonitorClipMath.ladderCanvasY(pitch, mark, halfHeight); }
        float rotation() { return -roll; }
    }

    static Ladder ladder(GraphNode node, float[] inputs) {
        return new Ladder(input(inputs, 0), input(inputs, 1),
            Math.clamp(node.params[0], 1f, 180f), Math.max(1f, node.params[1]));
    }

    void render(GuiGraphics g, Font font, GraphNode node, boolean running, float[] inputs) {
        if (bounds.h() == 0) return;
        var t = EditorTheme.get();
        g.fill(bounds.x(), bounds.y(), bounds.right(), bounds.bottom(), opaque(t.panelBg()));
        g.fill(bounds.x(), bounds.y(), bounds.right(), bounds.y() + 1, t.panelBorder());
        g.fillGradient(screen.x(), screen.y(), screen.right(), screen.bottom(), 0xFF08121B, 0xFF102834);
        g.renderOutline(screen.x() - 1, screen.y() - 1, screen.w() + 2, screen.h() + 2, t.panelBorder());
        int mid = labels.y() + (labels.h() - font.lineHeight) / 2;
        label(g, font, mid - 12, text(node.type == HUD_PITCH_LADDER ? "monitor.hud" : "monitor.preview"), t.textBright());
        label(g, font, mid, text(running ? "monitor.running" : "monitor.off"), running ? t.success() : t.textMuted());

        g.enableScissor(screen.x(), screen.y(), screen.right(), screen.bottom());
        var pose = g.pose();
        pose.pushPose();
        String detail = "";
        try {
            pose.translate(screen.x() + screen.w() / 2, screen.y() + screen.h() / 2, 0);
            if (!visible(node.type, running)) {
                g.drawCenteredString(font, text("monitor.empty"), 0, -font.lineHeight / 2, 0xFFB3C7D4);
            } else switch (node.type) {
                case TEXT, DATA -> {
                    String value = fitText(font, content(node, inputs), screen.w() - 6);
                    int color = node.textColor != 0 ? node.textColor : node.type == DATA ? 0xFF88FF88 : 0xFFCCCCCC;
                    float scale = Math.min(Math.min(3, screen.h() / 22) * node.displayScale,
                        (screen.w() - 6f) / Math.max(1, font.width(value)));
                    pose.mulPose(Axis.ZP.rotationDegrees(node.displayRotation));
                    pose.scale(scale, scale, 1);
                    g.drawString(font, value, -font.width(value) / 2, -font.lineHeight / 2, color, false);
                }
                case IMAGE, IMAGE_SEQUENCE -> {
                    var image = image(node, running, inputs);
                    drawImage(g, node, image);
                    detail = node.type == IMAGE_SEQUENCE ? text("monitor.frame", image.frame) : image.effect();
                }
                case HUD_PITCH_LADDER -> {
                    var ladder = ladder(node, inputs);
                    drawLadder(g, font, ladder);
                    detail = Math.round(ladder.pitch) + "° / " + Math.round(ladder.roll) + "°";
                }
                default -> { }
            }
        } finally {
            pose.popPose();
            g.disableScissor();
        }
        if (!detail.isEmpty()) label(g, font, mid + 12, detail, t.accentBright());
    }

    // 小屏和结束页只截短显示内容，原生输入框保存完整的标签。
    // Shorten long labels only for display. Keep the entire draft in the native field.
    static String fitText(Font font, String value, int width) {
        if (font.width(value) <= width) return value;
        return font.plainSubstrByWidth(value, Math.max(0, width - font.width("…"))) + "…";
    }

    private void label(GuiGraphics g, Font font, int y, String value, int color) {
        g.drawString(font, font.plainSubstrByWidth(value, labels.w()), labels.x(), y, color, false);
    }

    record Placement(float x, float y, float cell) {}

    // 示例居中，用旋转后的包围盒限制平移。窗口变窄时按短边缩放。
    // Center the sample and constrain its rotated bounds. Fit the shorter side even in portrait views.
    Placement place(Image image, float scale) {
        int hw = screen.w() / 2, hh = screen.h() / 2, limit = Math.min(hw, hh);
        double radians = Math.toRadians(image.rotation);
        double extent = Math.abs(Math.cos(radians)) + Math.abs(Math.sin(radians));
        float radius = (float) Math.min(limit, limit * .75 * scale * extent);
        return new Placement(Math.clamp(image.dx * screen.w(), radius - hw, hw - radius),
            Math.clamp(image.dy * screen.h(), radius - hh, hh - radius), (float) (2 * radius / extent / SIDE));
    }

    private void drawImage(GuiGraphics g, GraphNode node, Image image) {
        int[] pixels = node.type == IMAGE_SEQUENCE && node.imageSequenceFrames != null && !node.imageSequenceFrames.isEmpty()
            ? node.imageSequenceFrames.get(image.frame) : node.imagePixels;
        if (pixels == null) return;
        int hh = screen.h() / 2;
        g.fill(0, -hh, 1, 4 - hh, 0xFF688999);
        g.fill(0, hh - 4, 1, hh, 0xFF688999);
        var at = place(image, node.displayScale);
        var pose = g.pose();
        pose.translate(at.x, at.y, 0);
        pose.mulPose(Axis.ZP.rotationDegrees(image.rotation));
        pose.scale(at.cell, at.cell, 1);
        for (int i = 0; i < pixels.length; i++) {
            if ((pixels[i] >>> 24) == 0) continue;
            int x = i % SIDE - SIDE / 2, y = i / SIDE - SIDE / 2;
            g.fill(x, y, x + 1, y + 1, pixels[i]);
        }
    }

    private void drawLadder(GuiGraphics g, Font font, Ladder ladder) {
        int hw = screen.w() / 2, hh = screen.h() / 2, gap = Math.max(6, Math.round(hw * .12f));
        var pose = g.pose();
        pose.pushPose();
        pose.mulPose(Axis.ZP.rotationDegrees(ladder.rotation()));
        double limit = Math.hypot(hw, hh);
        int previous = -1000;
        for (float theta = -ladder.range; theta <= ladder.range + .0001f; theta += ladder.interval) {
            double offset = ladder.y(theta, hh);
            if (Math.abs(offset) > limit) continue;
            boolean horizon = Math.abs(theta) < ladder.interval / 2;
            int color = horizon ? 0xFFFFFFFF : 0xFF33FF66;
            int length = Math.round(hw * (horizon ? .9f : .4f));
            int y = (int) Math.round(offset);
            g.fill(-length, y, -gap, y + 1, color);
            g.fill(gap, y, length, y + 1, color);
            // 小屏挤不下所有标数时，档线照画，跳过挨得太近的数字。
            // Keep every bar on a small screen, omitting numbers that would run together.
            if (!horizon && theta % 10 == 0 && Math.abs(y - previous) > font.lineHeight
                    && Math.abs(y - ladder.y(0, hh)) > font.lineHeight / 2 + 1 && Math.abs(y) < hh - 5) {
                String value = Integer.toString(Math.round(theta));
                g.drawString(font, value, length + 4, y - font.lineHeight / 2, 0xFFFFFFFF, false);
                previous = y;
            }
        }
        pose.popPose();
        // 固定准星独立于姿态。 / Keep the boresight fixed as the ladder rolls.
        g.fill(-4, 0, -1, 1, 0xFFFFFFFF);
        g.fill(2, 0, 5, 1, 0xFFFFFFFF);
        g.fill(0, -4, 1, -1, 0xFFFFFFFF);
        g.fill(0, 2, 1, 5, 0xFFFFFFFF);
    }
}
