package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.editor.StarryNightControls.Pose;
import io.github.y15173334444.create_schematic_compute.client.editor.PoseSession.Frame;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.geom.Line2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;

/** 独立视口和缩略图均在 Swing 事件线程采样。 / The viewport and its thumbnails sample on Swing's EDT. */
final class DragonViewport extends JComponent {
    // 相机绕模型空间目标旋转，播放期间不跟随呼吸变焦。 / Orbit a fixed model target to avoid breathing-induced zoom.
    enum View {
        BODY(132, 7, 46, 22, 155, 104),
        FACE(123, 5, 74, -34, 68, 58),
        SIDE(90, 2, 49, 21, 191, 109),
        FRONT(180, 3, 48, 0, 85, 108),
        WIDE(155, 9, 54, -26, 352, 124);

        final float yaw, pitch, y, z, width, height;
        View(float yaw, float pitch, float y, float z, float width, float height) {
            this.yaw = yaw;
            this.pitch = pitch;
            this.y = y;
            this.z = z;
            this.width = width;
            this.height = height;
        }
    }

    private final TimedPose sampled;
    private final DragonRaster scene, miniature;
    private View current;
    private float yaw, pitch, zoom, panX, panY;
    private MotionSequence.Sample blend;
    private double liveSeconds = -1;
    private BufferedImage studio, image;
    private boolean dirty = true, moved = true;

    DragonViewport(StarryNightSampler sampler, BufferedImage texture) {
        sampled = new TimedPose(sampler);
        scene = new DragonRaster(sampler, texture);
        miniature = new DragonRaster(sampler, texture);
        setOpaque(true);
        setBackground(new Color(0x1b2330));
        showPose("dialogue.listen", 0, Pose.EMPTY);
        view(View.BODY);
        var mouse = new MouseAdapter() {
            private int x, y;
            private boolean pan;

            @Override public void mousePressed(MouseEvent e) {
                x = e.getX();
                y = e.getY();
                pan = !SwingUtilities.isLeftMouseButton(e) || e.isShiftDown();
                setCursor(Cursor.getPredefinedCursor(pan ? Cursor.MOVE_CURSOR : Cursor.HAND_CURSOR));
            }
            @Override public void mouseReleased(MouseEvent e) { setCursor(null); }
            @Override public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e)) fit();
            }
            @Override public void mouseDragged(MouseEvent e) {
                int dx = e.getX() - x, dy = e.getY() - y;
                x += dx;
                y += dy;
                if (pan) {
                    panX += dx;
                    panY += dy;
                } else {
                    yaw = (yaw + dx * .45f) % 360;
                    pitch = Math.clamp(pitch + dy * .38f, -85, 85);
                }
                moveCamera();
            }
            @Override public void mouseWheelMoved(MouseWheelEvent e) {
                float next = Math.clamp((float) (zoom * Math.pow(1.13, -e.getPreciseWheelRotation())), .18f, 8);
                float ratio = next / zoom;
                panX += (1 - ratio) * (e.getX() - getWidth() * .5f - panX);
                panY += (1 - ratio) * (e.getY() - getHeight() * .5f - panY);
                zoom = next;
                moveCamera();
            }
        };
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
        addMouseWheelListener(mouse);
    }

    void view(View preset) {
        current = preset;
        yaw = current.yaw;
        pitch = current.pitch;
        zoom = 1;
        panX = panY = 0;
        moveCamera();
    }

    // 双击恢复预设。全身镜头若遇到展翼姿势，再按本帧投影缩小一次。
    // Reset the preset on double-click. Fit an extended pose once, without chasing later frames.
    void fit() {
        view(current);
        if (current == View.FACE || current == View.WIDE) return;
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        float padding = Math.min(80, h * .23f);
        var camera = new Camera(current, yaw, pitch, 1, 0, 0, w, h, padding);
        sampleCurrent();
        var matrix = new Matrix4f();
        var point = new Vector3f();
        float left = w, right = 0, top = h, bottom = 0;
        for (var cube : sampled.cubes()) {
            sampled.transform(cube.bone(), matrix).mulLocal(camera.matrix);
            for (var corner : cube.corners()) {
                matrix.transformPosition(corner, point);
                float x = camera.x + point.x * camera.scale, y = camera.y - point.y * camera.scale;
                left = Math.min(left, x);
                right = Math.max(right, x);
                top = Math.min(top, y);
                bottom = Math.max(bottom, y);
            }
        }
        if (left >= .03f * w && right <= .97f * w && top >= padding / 2 && bottom <= h - padding / 2) return;
        zoom = Math.min(1, Math.min(w * .91f / (right - left), (h - padding) * .96f / (bottom - top)));
        panX = (w - left - right) * .5f * zoom;
        panY = (h - top - bottom) * .5f * zoom;
    }

    private void moveCamera() {
        moved = dirty = true;
        repaint();
    }

    void showPose(String clip, int frame, Pose pose) {
        var key = new Frame(clip, frame, pose);
        showBlend(key, key, 0);
    }

    void showBlend(Frame left, Frame right, float weight) {
        showBlend(new MotionSequence.Sample(left, right, weight, MotionSequence.Ease.LINEAR, PartTiming.NONE));
    }

    void showBlend(MotionSequence.Sample sample) {
        liveSeconds = -1;
        blend = sample;
        dirty = true;
        repaint();
    }

    void showLive(double seconds) {
        liveSeconds = seconds;
        dirty = true;
        repaint();
    }

    private void sampleCurrent() {
        if (liveSeconds >= 0) sampled.sampleLive(liveSeconds);
        else sampled.sample(blend);
    }

    // 每张缩略图独立采样并复原播放矩阵，不动主画面、相机或深度缓冲。
    // Sample independently, then restore playback without touching the main image, camera or depth buffer.
    BufferedImage thumbnail(String clip, int frame, Pose pose, int width, int height) {
        var high = new BufferedImage(width * 2, height * 2, BufferedImage.TYPE_INT_RGB);
        var camera = new Camera(View.FACE, View.FACE.yaw, View.FACE.pitch, 1.08f,
                0, 0, high.getWidth(), high.getHeight(), 0);
        backdrop(high, camera, false);
        try {
            var key = new Frame(clip, frame, pose);
            sampled.sample(key, key, 0);
            miniature.render(high, sampled, camera.matrix, camera.x, camera.y, camera.scale);
        } finally {
            sampleCurrent();
        }
        var result = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        drawScaled(result.createGraphics(), high, width, height);
        return result;
    }

    // 双倍采样。限制超大窗口的缓冲区开销，窗口揭开时直接复用上一帧。
    // Supersample at 2x with a pixel budget for large displays. Exposure repaints reuse the last frame.
    @Override protected void paintComponent(Graphics g) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        // 直播为采集留出帧预算，常用窗口仍保留超采样，编辑姿势使用原精度。
        // Leave room for tracking while retaining supersampling in ordinary live windows.
        double budget = liveSeconds >= 0 ? 1_600_000 : 3_000_000;
        float factor = (float) Math.min(2, Math.sqrt(budget / w / h));
        int pw = Math.max(1, Math.round(w * factor)), ph = Math.max(1, Math.round(h * factor));
        if (image == null || image.getWidth() != pw || image.getHeight() != ph) {
            image = new BufferedImage(pw, ph, BufferedImage.TYPE_INT_RGB);
            studio = new BufferedImage(pw, ph, BufferedImage.TYPE_INT_RGB);
            dirty = moved = true;
        }
        if (dirty) {
            var camera = new Camera(current, yaw, pitch, zoom, panX * factor, panY * factor, pw, ph,
                    Math.min(80 * factor, ph * .23f));
            if (moved) backdrop(studio, camera, true);
            int[] src = ((DataBufferInt) studio.getRaster().getDataBuffer()).getData();
            int[] dst = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
            System.arraycopy(src, 0, dst, 0, src.length);
            sampleCurrent();
            scene.render(image, sampled, camera.matrix, camera.x, camera.y, camera.scale);
            moved = dirty = false;
        }
        drawScaled((Graphics2D) g.create(), image, w, h);
    }

    private static void drawScaled(Graphics2D g, BufferedImage image, int w, int h) {
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(image, 0, 0, w, h, null);
        g.dispose();
    }

    private static final class Camera {
        final Matrix4f matrix;
        final float scale, x, y;

        Camera(View preset, float yaw, float pitch, float zoom, float panX, float panY, int w, int h, float inset) {
            matrix = new Matrix4f().rotateX((float) Math.toRadians(pitch)).rotateY((float) Math.toRadians(yaw));
            var center = matrix.transformPosition(0, preset.y, preset.z, new Vector3f());
            scale = zoom * Math.min(w / preset.width, (h - inset) / preset.height);
            x = w * .5f + panX - center.x * scale;
            y = h * .5f + panY + center.y * scale;
        }
    }

    // 背景只在相机或尺寸变化时重建。 / Regenerate the studio only when the camera or window changes.
    private static void backdrop(BufferedImage target, Camera c, boolean floor) {
        int w = target.getWidth(), h = target.getHeight();
        var g = target.createGraphics();
        g.setPaint(new RadialGradientPaint(w * .47f, h * .43f, Math.max(w, h) * .72f,
                new float[]{0, .63f, 1}, new Color[]{new Color(0x3d526c), new Color(0x29384c), new Color(0x1c2838)}));
        g.fillRect(0, 0, w, h);
        if (floor && c.matrix.m11() >= 0 && c.matrix.m12() > 0) {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            float horizon = c.y - h * .32f;
            if (horizon < h) {
                float step = Math.max(45, Math.min(w * .28f, 15 * c.scale));
                g.setPaint(new GradientPaint(0, horizon, new Color(0x008faecf, true),
                        0, c.y, new Color(0x248faecf, true)));
                g.setStroke(new BasicStroke(1.2f));
                float center = w * .5f, lead = (h - horizon) / (c.y - horizon);
                float offset = (c.x - center) % step;
                for (int i = -24; i <= 24; i++)
                    g.draw(new Line2D.Float(center, horizon, center + lead * (i * step + offset), h));
                for (float dy = 0; dy < h - horizon; dy += Math.max(6, dy * .24f))
                    g.draw(new Line2D.Float(0, horizon + dy, w, horizon + dy));
                shadow(g, c.x, c.y, 40 * c.scale, 6 * c.scale, 75);
                // 双脚错步着地，绕行时阴影按固定脚掌的位置投影。 / Project both planted, staggered feet while orbiting.
                foot(g, c, 9, -16);
                foot(g, c, -9, 7);
            }
        }
        g.dispose();
    }

    private static void foot(Graphics2D g, Camera c, float x, float z) {
        var p = c.matrix.transformPosition(x, 0, z, new Vector3f());
        float py = c.y - p.y * c.scale, px = c.x + p.x * c.scale;
        shadow(g, px, py, 16 * c.scale, (2.2f + 9 * c.matrix.m12()) * c.scale, 145);
    }

    private static void shadow(Graphics2D g, float x, float y, float rx, float ry, int alpha) {
        var old = g.getTransform();
        g.translate(x, y);
        g.scale(rx, ry);
        g.setPaint(new RadialGradientPaint(0, 0, 1, new float[]{0, 1},
                new Color[]{new Color(4, 10, 21, alpha), new Color(4, 10, 21, 0)}));
        g.fillRect(-1, -1, 2, 2);
        g.setTransform(old);
    }
}
