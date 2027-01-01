package io.github.y15173334444.create_schematic_compute.client.editor;

import com.mojang.blaze3d.systems.RenderSystem;
import io.github.y15173334444.create_schematic_compute.client.colorpicker.ColorPickerWidget;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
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
    static final double LOOP_SECONDS = GRAPH_SECONDS + GraphIdlePalette.SECONDS;
    private static final double TRANSITION_SECONDS = 1.35;
    // ── 跟拍窗（第 6 拍：镜头贴住信号脉冲穿过两段连线）──
    // Follow window (beat 6: the camera hugs the signal pulse across both wires).
    private static final NodeGraph PULSE_GRAPH = GraphIdleDemo.createGraph();
    private static final double PULSE_LAUNCH = 5 * GraphIdleDemo.PULSE_PERIOD;
    private static final double FOLLOW_START = PULSE_LAUNCH - 0.15;
    private static final double WIRE1_END = PULSE_LAUNCH + GraphIdleDemo.WIRE_SECONDS;
    private static final double WIRE2_START = PULSE_LAUNCH + GraphIdleDemo.WIRE_GAP;
    private static final double WIRE2_END = WIRE2_START + GraphIdleDemo.WIRE_SECONDS;
    private static final double FOLLOW_END = WIRE2_END + 0.27;
    private static final float FOLLOW_SCALE = 1.45f, FOLLOW_PITCH = 0.13f;
    private static final Caption[] PALETTE_CAPTIONS = paletteCaptions();
    private static final Shot[] SHOTS = {
            new Shot(0, -0.24f, 0.17f, 0.82f, 0),
            new Shot(6.2, -0.35f, 0.16f, 1.01f, -100),
            // 特写巡礼：字幕介绍的节点，镜头随之俯身。 / Close-up tour: the camera leans into each captioned node.
            new Shot(7.4, -0.22f, 0.14f, 1.72f, -218),
            new Shot(9.4, -0.06f, 0.12f, 1.55f, 0),
            new Shot(11.6, -0.02f, 0.12f, 1.55f, 0),
            new Shot(14.0, 0.24f, 0.15f, 1.72f, 268),
            new Shot(16.2, 0.10f, 0.14f, 1.10f, 130),
            // 跟拍窗两端锚在脉冲起止上，窗内由 follow() 逐帧跟踪。 / The window's ends anchor to the pulse's ends; follow() tracks frame by frame inside.
            followPark(),
            followLand(),
            new Shot(GRAPH_SECONDS, -0.24f, 0.17f, 0.82f, 0)
    };
    private static final Caption[] CAPTIONS = {
            new Caption(0, 4.1, "intro", null),
            new Caption(4.5, 8.2, "intro.input", NodeType.CONST),
            new Caption(8.7, 12.4, "intro.formula", NodeType.FORMULA),
            new Caption(12.9, 16.6, "intro.output", NodeType.DEBUG_PROBE),
            new Caption(17.9, 20.3, "intro.journey", null)
    };

    /** 调色板幕字幕：与巡览窗（GraphIdlePalette.TOUR_SECONDS 五等分）一一对应。
     *  Palette captions: one per tour window (the fifths of GraphIdlePalette.TOUR_SECONDS). */
    private static Caption[] paletteCaptions() {
        String[] keys = {"intro.palette", "palette.hue", "palette.sat", "palette.bri", "palette.alpha"};
        var out = new Caption[keys.length];
        for (int i = 0; i < keys.length; i++)
            out[i] = new Caption(i * GraphIdlePalette.TOUR_SECONDS, (i + 1) * GraphIdlePalette.TOUR_SECONDS, keys[i], null);
        return out;
    }

    /** 巡览窗 → 高亮控件（0=总起，无高亮）。 / Tour window → highlighted control (0=intro, none). */
    static ColorPickerWidget.PreviewControl paletteControl(int window) {
        return switch (window) {
            case 1 -> ColorPickerWidget.PreviewControl.HUE_BAR;
            case 2, 3 -> ColorPickerWidget.PreviewControl.SV_PLANE;
            case 4 -> ColorPickerWidget.PreviewControl.ALPHA_BAR;
            default -> null;
        };
    }

    private static Shot followPark() {
        return new Shot(FOLLOW_START, 0f, FOLLOW_PITCH, FOLLOW_SCALE, (float) GraphIdleDemo.launchX(PULSE_GRAPH));
    }

    private static Shot followLand() {
        return new Shot(FOLLOW_END, 0f, FOLLOW_PITCH, FOLLOW_SCALE, (float) GraphIdleDemo.landX(PULSE_GRAPH));
    }

    private final GraphIdleDemo demo;
    private final ColorPickerWidget picker = new ColorPickerWidget();

    GraphIdleShowcase(Screen screen) {
        demo = new GraphIdleDemo(screen);
    }

    void render(GuiGraphics g, Font font, int width, int height, double seconds, boolean showFps) {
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
        if (palette) for (Caption caption : PALETTE_CAPTIONS) caption.draw(g, font, width, height, scene);
        else for (Caption caption : CAPTIONS) caption.draw(g, font, width, height, scene);
        if (showFps) drawFpsBadge(g, font, width, height, scene.visibility);
    }

    private void renderScene(GuiGraphics g, int width, int height, double seconds, Scene scene, int color) {
        // 把原生 GUI 几何作为同一张透视画布，不做仿制贴图。
        // Perspective-project the native GUI plane without copying the widget visuals.
        boolean palette = scene.palette;
        Shot camera = palette ? Shot.palette(scene.time) : Shot.at(scene.time);
        float fit = Math.min(1.35f, Math.min(width / (palette ? 300f : 620f), height / 290f));
        var original = RenderSystem.getProjectionMatrix();
        var sorting = RenderSystem.getVertexSorting();
        var projection = cameraProjection(original, RenderSystem.getModelViewMatrix(), g.pose().last().pose(),
                cameraTransform(width, height, fit, camera, scene.visibility));
        // 场景深度钉在裁剪体正中央（z 行清零 ⇒ clip_z=0，NDC z=0/w=0，窗口深度恒 0.5）：
        // 光栅器对深度做屏幕空间仿射插值，同一平面点上不同剖分的重叠四边形算出的深度
        // 有微小差异——节点体与内部面板字段互相蚀斑、随运镜闪烁。钉到中央后所有比较恒
        // 平局（纯提交顺序）；0.5 仍小于背景层写下的 0.52+，场景恒通过。**不能钉到
        // NDC ±1**：那把整块几何压在近/远裁剪面上，边界精度让三角形被随机裁切（闪+
        // 显示不完整的教训）。
        // Pin the scene to the CENTER of the clip volume (zero the z row ⇒ clip_z=0,
        // NDC z=0/w=0, window depth always 0.5): the rasterizer interpolates depth
        // affinely in screen space, so differently-subdivided overlapping quads on the
        // same plane point get slightly different depths - node bodies and interior
        // panel fields eat into each other, flickering with the camera. Pinned to the
        // center, every comparison ties (pure submission order) and 0.5 still beats the
        // backdrop's 0.52+. **Never pin to NDC ±1**: that lays the geometry exactly on
        // the near/far clip planes, where boundary precision clips triangles randomly
        // (the flicker + cut-off lesson).
        projection.m02(0f).m12(0f).m22(0f).m32(0f);
        g.flush();
        // 深度隔离：背景层写下的深度（0.52+）与场景的深度域本会互相蚀斑（场景前后
        // 各清一次，GameRenderer 进 GUI 同款）；配合上方把场景钉在最近深度，场景对
        // 背景恒通过、后续压暗罩（无深度测试）与字幕不受场景残留影响。
        // Depth isolation: the backdrop's written depths (0.52+) would otherwise fight
        // the scene's domain - clear around the pass (GameRenderer's playbook before
        // the GUI); together with pinning the scene to the nearest depth below, the
        // scene always wins over the backdrop and the following dim overlay (no depth
        // test) and captions are unaffected by scene leftovers.
        RenderSystem.clear(256, Minecraft.ON_OSX);
        RenderSystem.setProjectionMatrix(projection, sorting);
        try {
            if (palette) {
                int x = Math.round((width - ColorPickerWidget.WIDTH * fit) / 2);
                int y = Math.round((height - ColorPickerWidget.PREVIEW_HEIGHT * fit) / 2);
                picker.renderPreview(g, x, y, fit, color);
                drawControlHighlight(g, x, y, fit, scene);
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

    /** 巡览窗高亮：控件矩形外扩 1px 的金色描边，0.9s 呼吸明暗并随场景淡入淡出；
     *  画在同一张透视画布里，随取色器面板一起倾斜。 / Tour highlight: a gold outline 1px
     *  outside the control rect, breathing on a 0.9s cycle while fading with the scene; drawn
     *  on the same perspective canvas so it tilts with the picker panel. */
    private void drawControlHighlight(GuiGraphics g, int x, int y, float fit, Scene scene) {
        var control = paletteControl(GraphIdlePalette.tourWindow(scene.time));
        if (control == null) return;
        var rect = ColorPickerWidget.previewControlRect(control);
        int alpha = (int) Math.round(255 * (0.62 + 0.30 * Math.sin(scene.time * (Math.PI * 2 / 0.9))) * scene.visibility);
        if (alpha <= 0) return;
        var pose = g.pose();
        pose.pushPose();
        try {
            pose.translate(x, y, 0);
            pose.scale(fit, fit, 1);
            g.renderOutline(rect.x() - 1, rect.y() - 1, rect.width() + 2, rect.height() + 2, (alpha << 24) | 0xD4A017);
        } finally {
            pose.popPose();
        }
    }

    // 旁观画布的等比缩放与居中已写入顶点。抵消 M × F，再按原画布运镜、最后适配旁观尺寸。
    // Spectator vertices already include the canvas fit F. Cancel M × F so the shader applies P × M × F × camera.
    static Matrix4f cameraProjection(Matrix4f projection, Matrix4f modelView, Matrix4f pose, Matrix4f camera) {
        var canvas = new Matrix4f(modelView).mul(pose);
        return new Matrix4f(projection).mul(canvas).mul(camera).mul(canvas.invert());
    }

    private static Matrix4f cameraTransform(int width, int height, float fit, Shot camera, double visibility) {
        float centerX = width * 0.5f;
        var perspective = new Matrix4f().m23(-1f / Math.max(1f, 620 * fit));
        // 交接时轻轻退远，淡入后恢复原有取景。 / Ease back for the handoff without changing the established framing.
        float scale = camera.scale * lerp(0.90f, 1f, (float) visibility);
        // 幕间转场：淡出/淡入期间整幅画布同向滑移（两幕一致），交接读作"同一个世界的
        // 横移"而非原地淡切；常态帧（visibility=1）零偏移，跟拍窗不受影响。
        // Scene handoff: during the cross-fade the whole canvas slides one way (both scenes
        // alike), so the handoff reads as a lateral move of one world instead of a cut in
        // place; steady frames (visibility 1) get zero offset, leaving the follow window untouched.
        float drift = (float) ((1 - visibility) * 46);
        return new Matrix4f().translate(centerX, height * 0.47f, 300)
                .mul(perspective)
                .rotateX(camera.pitch).rotateY(camera.yaw)
                .scale(scale, scale, 1)
                .translate(-centerX - (camera.targetX + drift) * fit, -height * 0.5f, 0);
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

    /** 待机帧率角标：perf 统计开启时在右下角读出 mc.getFps()，用于验证屏保不烧帧；
     *  随场景 visibility 淡入，极低 alpha 直接不画（原版字体把低 alpha 当不透明）。
     *  Idle FPS badge: with perf stats on, reads mc.getFps() bottom-right to verify the
     *  screensaver burns no frames; fades with scene visibility, skipping very low alpha
     *  (vanilla font treats it as opaque). */
    private void drawFpsBadge(GuiGraphics g, Font font, int width, int height, double visibility) {
        if (visibility < 0.025) return;
        String text = "FPS " + Minecraft.getInstance().getFps();
        int color = ((int) Math.round(200 * visibility) << 24) | 0x9FB4C4;
        g.drawString(font, text, width - 4 - font.width(text), height - 4 - font.lineHeight, color, true);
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

    record Shot(double time, float yaw, float pitch, float scale, float targetX) {
        static Shot palette(double time) {
            double angle = time / GraphIdlePalette.SECONDS * Math.PI * 2;
            // 巡览窗内镜头向当前控件俯身：窗缘归零（跨窗连续），中段 +0.26 缩放并平移
            // 取景中心。 / Inside a tour window the camera leans toward the control: zero at
            // window edges (continuous across windows), +0.26 zoom and a framing shift at mid-window.
            int window = GraphIdlePalette.tourWindow(time);
            double u = (time - window * GraphIdlePalette.TOUR_SECONDS) / GraphIdlePalette.TOUR_SECONDS;
            var control = paletteControl(window);
            // 总起窗没有可俯身的控件，保持纯环绕。 / The intro window has no control to lean into; keep the plain orbit.
            double lean = control == null ? 0 : smooth(Math.min(u, 1 - u) * 2.4);
            float nudge = control == null ? 0f
                    : (float) ((ColorPickerWidget.previewControlRect(control).centerX() - ColorPickerWidget.WIDTH / 2.0) * 0.8);
            return new Shot(time, (float) (0.41 * Math.sin(angle - 0.65)),
                    (float) (0.20 + 0.09 * Math.cos(angle)),
                    (float) (1.03 + 0.11 * Math.sin(angle) + 0.26 * lean),
                    (float) (30 * Math.sin(angle + 0.4) + nudge * lean));
        }

        static Shot at(double time) {
            if (time >= FOLLOW_START && time <= FOLLOW_END) return follow(time);
            int i = 1;
            while (time >= SHOTS[i].time) i++;
            Shot a = SHOTS[i - 1], b = SHOTS[i];
            float p = (float) smooth((time - a.time) / (b.time - a.time));
            return new Shot(time, lerp(a.yaw, b.yaw, p), lerp(a.pitch, b.pitch, p),
                    lerp(a.scale, b.scale, p), lerp(a.targetX, b.targetX, p));
        }
    }

    /** 跟拍窗内镜头：预备 → 贴住 wire1 脉冲 → 甩镜穿过公式体 → 贴住 wire2 脉冲 → 落地驻留。
     *  Inside the follow window: park, hug the wire-1 pulse, flick through the formula body,
     *  hug the wire-2 pulse, hold at the landing. */
    static Shot follow(double time) {
        return new Shot(time, 0f, FOLLOW_PITCH, FOLLOW_SCALE, (float) followTargetX(time));
    }

    static double followTargetX(double time) {
        if (time < PULSE_LAUNCH) return GraphIdleDemo.launchX(PULSE_GRAPH);
        if (time < WIRE1_END || (time >= WIRE2_START && time < WIRE2_END)) {
            return GraphIdleDemo.pulseAt(PULSE_GRAPH, time).x();
        }
        if (time < WIRE2_START) {
            // 间隙里脉冲藏进公式体，镜头沿同一水平线甩过节点，与脉冲出点无缝衔接。
            // In the gap the pulse hides inside the formula; the camera flicks across the
            // node on the same line, seamless with the pulse's exit point.
            var fm = PULSE_GRAPH.nodes.get(1);
            float left = WireGeometry.toAnchor(fm, 0, 1f).x(), right = WireGeometry.fromAnchor(fm, 0, 1f).x();
            return lerp(left, right, (float) smooth((time - WIRE1_END) / (WIRE2_START - WIRE1_END)));
        }
        return GraphIdleDemo.landX(PULSE_GRAPH);
    }

    static double followStart() { return FOLLOW_START; }

    static double followEnd() { return FOLLOW_END; }

    private static float lerp(float a, float b, float t) { return a + (b - a) * t; }

    private static double smooth(double value) {
        double t = Math.clamp(value, 0, 1);
        return t * t * (3 - 2 * t);
    }
}
