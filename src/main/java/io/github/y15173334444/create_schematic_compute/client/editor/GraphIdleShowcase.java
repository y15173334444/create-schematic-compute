package io.github.y15173334444.create_schematic_compute.client.editor;

import com.mojang.blaze3d.systems.RenderSystem;
import io.github.y15173334444.create_schematic_compute.client.colorpicker.ColorPickerWidget;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import org.joml.Matrix4f;

/** 待机镜头与字幕；节点本身仍由编辑器绘制。 / Idle camera and captions; the editor still draws the nodes. */
final class GraphIdleShowcase {
    private static final String KEY = "gui.create_schematic_compute.idle.";
    private static final double GRAPH_SECONDS = 22;
    private static final double LOOP_SECONDS = GRAPH_SECONDS + GraphIdlePalette.SECONDS;
    private static final double TRANSITION_SECONDS = 1.35;
    private static final Caption PALETTE_CAPTION = new Caption(0, GraphIdlePalette.SECONDS, "intro.palette", null);
    private static final Shot[] SHOTS = {
            new Shot(0, -0.24f, 0.17f, 0.82f, 0),
            new Shot(6.2, -0.35f, 0.16f, 1.01f, -100),
            new Shot(10.5, -0.08f, 0.11f, 1.12f, 0),
            new Shot(14.8, 0.30f, 0.19f, 1.01f, 100),
            new Shot(18.5, 0.32f, 0.22f, 0.88f, 44),
            new Shot(GRAPH_SECONDS, -0.24f, 0.17f, 0.82f, 0)
    };
    private static final Caption[] CAPTIONS = {
            new Caption(0, 4.1, "intro", null),
            new Caption(4.5, 8.2, "intro.input", NodeType.CONST),
            new Caption(8.7, 12.4, "intro.formula", NodeType.FORMULA),
            new Caption(12.9, 16.6, "intro.output", NodeType.DEBUG_PROBE)
    };

    private final GraphIdleDemo demo;
    private final ColorPickerWidget picker = new ColorPickerWidget();

    GraphIdleShowcase(Screen screen) {
        demo = new GraphIdleDemo(screen);
    }

    void render(GuiGraphics g, Font font, int width, int height, double seconds) {
        if (width <= 0 || height <= 0) return;
        Scene scene = Scene.at(seconds);
        boolean palette = scene.palette;
        double sceneTime = scene.time;
        int color = palette ? GraphIdlePalette.color(sceneTime) : 0;
        g.fillGradient(0, 0, width, height,
                GraphIdlePalette.backdrop(color, 0xFF080D18, scene.visibility, 0.24),
                GraphIdlePalette.backdrop(color, 0xFF101828, scene.visibility, 0.42));
        drawGrid(g, width, height, seconds);

        if (scene.visibility > 0) {
            renderScene(g, width, height, seconds, scene, color);
        }

        // 屏保亮度独立于玩家主题；字幕单独绘制，避免倾斜影响可读性。
        // Dim even bright user themes; keep captions in screen space for legibility.
        int dim = (int) Math.round(255 - 153 * scene.visibility);
        g.fill(RenderType.guiOverlay(), 0, 0, width, height, dim << 24 | 0x050910);
        if (palette) PALETTE_CAPTION.draw(g, font, width, height, scene);
        else for (Caption caption : CAPTIONS) caption.draw(g, font, width, height, scene);
    }

    private void renderScene(GuiGraphics g, int width, int height, double seconds, Scene scene, int color) {
        // 把原生 GUI 几何作为同一张透视画布，不做仿制贴图。
        // Perspective-project the native GUI plane without copying the widget visuals.
        boolean palette = scene.palette;
        Shot camera = palette ? Shot.palette(scene.time) : Shot.at(scene.time);
        float fit = Math.min(1.35f, Math.min(width / (palette ? 300f : 620f), height / 290f));
        var original = RenderSystem.getProjectionMatrix();
        var sorting = RenderSystem.getVertexSorting();
        var modelView = RenderSystem.getModelViewMatrix();
        // Shader order is P × M × vertex; cancel the existing M on the right so it runs once, after the orbit.
        // 着色器按 P × M × 顶点 运算；右侧消去已有的 M，确保它只在运镜后作用一次。
        var projection = new Matrix4f(original).mul(modelView)
                .mul(cameraTransform(width, height, fit, camera, scene.visibility))
                .mul(new Matrix4f(modelView).invert());
        g.flush();
        // 深度隔离：透视的 w 分量（m23 = w 行 z 系数）让倾斜面板的深度随运镜扫过背景
        // 层写下的深度（面板 ≈0.46..0.56 横跨背景 0.52），越过交界线的碎片在 LEQUAL
        // 中输给背景/网格点而整片沉底——表现为棋盘/渐变被蚀出交替斑块。场景前后各清
        // 一次深度：场景对已清空的缓冲恒通过（内部同像素同平面点深度恒等、按提交顺序
        // 绘制），后续压暗罩（无深度测试）与字幕也不受场景深度残留影响。与
        // GameRenderer 进入 GUI 前的清屏同款手法。
        // Depth isolation: the perspective's w component (m23 = the w-row's z term)
        // sweeps the tilted panel's depth across the depths the backdrop wrote (panel
        // ≈0.46..0.56 straddles the backdrop's 0.52); fragments past the crossing lose
        // LEQUAL against the backdrop/grid dots and sink behind them in patches - the
        // "alternating texture". Clearing depth around the scene makes it always pass
        // against the cleared buffer (internally every pixel of the scene maps to one
        // plane point with one depth, so submission order governs), and the following
        // dim overlay (no depth test) and captions are unaffected by scene leftovers.
        // Same playbook as GameRenderer's clear before the GUI.
        RenderSystem.clear(256, Minecraft.ON_OSX);
        RenderSystem.setProjectionMatrix(projection, sorting);
        try {
            if (palette) {
                int x = Math.round((width - ColorPickerWidget.WIDTH * fit) / 2);
                int y = Math.round((height - ColorPickerWidget.PREVIEW_HEIGHT * fit) / 2);
                picker.renderPreview(g, x, y, fit, color);
            } else {
                demo.render(g, width, height, fit, seconds, featuredNode(scene.time));
            }
        } finally {
            try {
                g.flush();
            } finally {
                RenderSystem.setProjectionMatrix(original, sorting);
                RenderSystem.clear(256, Minecraft.ON_OSX);
            }
        }
    }

    private static Matrix4f cameraTransform(int width, int height, float fit, Shot camera, double visibility) {
        float centerX = width * 0.5f;
        var perspective = new Matrix4f().m23(-1f / Math.max(1f, 620 * fit));
        // 交接时轻轻退远，淡入后恢复原有取景。 / Ease back for the handoff without changing the established framing.
        float scale = camera.scale * lerp(0.90f, 1f, (float) visibility);
        return new Matrix4f().translate(centerX, height * 0.47f, 300)
                .mul(perspective)
                .rotateX(camera.pitch).rotateY(camera.yaw)
                .scale(scale, scale, 1)
                .translate(-centerX - camera.targetX * fit, -height * 0.5f, 0);
    }

    record Scene(boolean palette, double time, double visibility) {
        static Scene at(double seconds) {
            double loopTime = seconds % LOOP_SECONDS;
            boolean palette = loopTime >= GRAPH_SECONDS;
            double time = palette ? loopTime - GRAPH_SECONDS : loopTime;
            double duration = palette ? GraphIdlePalette.SECONDS : GRAPH_SECONDS;
            double visibility = smooth(Math.min(time, duration - time) / TRANSITION_SECONDS);
            return new Scene(palette, time, visibility);
        }

        double captionOpacity(double start, double end) {
            // 字幕与场景一起淡入淡出，帧切换时不会孤零零地留在屏幕上。
            // Fade captions with the scene so no text hangs over the handoff.
            return Math.min(visibility, smooth((time - start) / 0.6) * smooth((end - time) / 0.8));
        }
    }

    private static void drawGrid(GuiGraphics g, int width, int height, double time) {
        int spacing = Math.max(10, Math.min(width, height) / 13);
        double angle = (time % LOOP_SECONDS) / LOOP_SECONDS * Math.PI * 2;
        int dx = (int) (spacing * (0.5 + 0.45 * Math.sin(angle)));
        int dy = (int) (spacing * (0.5 + 0.45 * Math.cos(angle)));
        var vertices = g.bufferSource().getBuffer(RenderType.gui());
        var pose = g.pose().last().pose();
        for (int y = dy; y < height; y += spacing) {
            for (int x = dx; x < width; x += spacing) {
                float edge = Math.min(1f, (float) Math.min(x, width - x) / (spacing * 3));
                int color = ((int) (edge * 48) << 24) | 0x4A7791;
                vertices.addVertex(pose, x, y, 1).setColor(color);
                vertices.addVertex(pose, x, y + 1, 1).setColor(color);
                vertices.addVertex(pose, x + 1, y + 1, 1).setColor(color);
                vertices.addVertex(pose, x + 1, y, 1).setColor(color);
            }
        }
        g.bufferSource().endBatch(RenderType.gui());
    }

    static NodeType featuredNode(double time) {
        for (Caption caption : CAPTIONS) {
            if (caption.active(time)) return caption.node;
        }
        return null;
    }

    private record Caption(double start, double end, String key, NodeType node) {
        boolean active(double time) { return time >= start && time < end; }

        void draw(GuiGraphics g, Font font, int width, int height, Scene scene) {
            if (!active(scene.time)) return;
            boolean top = node == null;
            double opacity = scene.captionOpacity(start, end);
            // 原版字体将极低 alpha 视为不透明。 / Vanilla font treats very low alpha as opaque.
            if (opacity < 0.025) return;
            float scale = Math.min(top ? 1.45f : 1.12f, height / 90f);
            Component text = Component.translatable(KEY + key);
            // 窄窗口优先换行；给横向漂移和文字阴影留出空间。
            // Wrap on narrow windows, leaving room for drift and the text shadow.
            var lines = font.split(text, Math.max(1, (int) (width * 0.78 / scale)));
            int lineStep = font.lineHeight + 2;
            int textHeight = lines.size() * lineStep - 2;
            if (textHeight <= 0) return;
            scale = Math.min(scale, height * 0.30f / textHeight);
            double drift = (scene.time - start) / (end - start) - 0.5;
            double x = width * 0.5 + Math.min(26, width * 0.08) * drift;
            // 顶部字幕锚在 0.07h：0.19h 会撞上调色板面板顶边（fit 取高度上限时其顶边
            // 恰落 ~0.19h）与演示图最高节点。 / Top captions anchor at 0.07h: 0.19h
            // collides with the palette panel's top edge and the demo graph's tallest node.
            double y = height * (top ? 0.07 : 0.81) - Math.min(6, height * 0.04) * drift;
            int color = ((int) Math.round(255 * opacity) << 24) | 0xBECBD8;
            g.pose().pushPose();
            try {
                g.pose().translate(x, y, 650);
                g.pose().scale(scale, scale, 1);
                int lineY = -textHeight / 2;
                for (var line : lines) {
                    g.drawString(font, line, -font.width(line) / 2, lineY, color, true);
                    lineY += lineStep;
                }
            } finally {
                g.pose().popPose();
            }
        }
    }

    private record Shot(double time, float yaw, float pitch, float scale, float targetX) {
        static Shot palette(double time) {
            double angle = time / GraphIdlePalette.SECONDS * Math.PI * 2;
            return new Shot(time, (float) (0.41 * Math.sin(angle - 0.65)),
                    (float) (0.20 + 0.09 * Math.cos(angle)), (float) (1.03 + 0.11 * Math.sin(angle)),
                    (float) (30 * Math.sin(angle + 0.4)));
        }

        static Shot at(double time) {
            int i = 1;
            while (time >= SHOTS[i].time) i++;
            Shot a = SHOTS[i - 1], b = SHOTS[i];
            float p = (float) smooth((time - a.time) / (b.time - a.time));
            return new Shot(time, lerp(a.yaw, b.yaw, p), lerp(a.pitch, b.pitch, p),
                    lerp(a.scale, b.scale, p), lerp(a.targetX, b.targetX, p));
        }
    }

    private static float lerp(float a, float b, float t) { return a + (b - a) * t; }

    private static double smooth(double value) {
        double t = Math.clamp(value, 0, 1);
        return t * t * (3 - 2 * t);
    }
}
