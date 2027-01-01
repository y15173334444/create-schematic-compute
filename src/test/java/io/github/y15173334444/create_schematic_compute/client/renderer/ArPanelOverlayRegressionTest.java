package io.github.y15173334444.create_schematic_compute.client.renderer;

import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.y15173334444.create_schematic_compute.client.ArPanelStreams;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * AR 面板内容 quad 的顶点属性回归：overlay（UV1）必须是 {@link OverlayTexture#NO_OVERLAY}。
 * {@code setUv1(0, 0)} 会选中 overlay 纹理的受伤红层，unlit shader 把约 30% 红混进整块面板
 * （2026-12-26 红屏根因）；用捕获型 {@link VertexConsumer} 记录 {@code emitQuad} 四顶点的实际写入值。
 * Vertex-attribute regression for the AR panel's content quad: the overlay (UV1) must be
 * {@link OverlayTexture#NO_OVERLAY}. {@code setUv1(0, 0)} selects the hurt red layer of the
 * overlay texture and the unlit shader blends ~30% red into the whole panel (the 2026-12-26
 * red screen); a capturing {@link VertexConsumer} records what {@code emitQuad} writes per vertex.
 */
class ArPanelOverlayRegressionTest {

    private static final int UNWRITTEN = Integer.MIN_VALUE;

    /** 私有静态画笔走反射缝（仓内 WireDeleteHitRegressionTest / CompileResetAndBusNameGateTest 同款）。
     *  The private static emitter via a reflection seam (the repo's WireDeleteHitRegressionTest /
     *  CompileResetAndBusNameGateTest playbook). */
    private static final Method EMIT_QUAD = emitQuadSeam();

    private static Method emitQuadSeam() {
        try {
            Method m = ArPanelRenderer.class.getDeclaredMethod(
                "emitQuad", VertexConsumer.class, Matrix4f.class, Vector3f[].class, Vector3f.class);
            m.setAccessible(true);
            return m;
        } catch (NoSuchMethodException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    @Test
    void contentQuadWritesNoOverlayOnEveryVertex() throws Throwable {
        List<CapturedVertex> vertices = emitContentQuad();
        assertEquals(4, vertices.size(), "quad = 4 vertices");
        for (int i = 0; i < vertices.size(); i++) {
            CapturedVertex v = vertices.get(i);
            assertNotEquals(UNWRITTEN, v.overlayU, "vertex " + i + " overlay U not written");
            assertNotEquals(UNWRITTEN, v.overlayV, "vertex " + i + " overlay V not written");
            int packed = OverlayTexture.pack(v.overlayU, v.overlayV);
            assertEquals(OverlayTexture.NO_OVERLAY, packed,
                "vertex " + i + " overlay UV1=(" + v.overlayU + "," + v.overlayV + ") packs to " + packed
                    + ", expected NO_OVERLAY=" + OverlayTexture.NO_OVERLAY
                    + " = pack(0, 10); rows v < 8 are the hurt red layer");
        }
    }

    @Test
    void contentQuadReachesTheScreenUntinted() throws Throwable {
        // 画布样本取自 2026-12-26 00:20 实机 FBO 网格读回（底色/绿条/棋盘亮格）+ 白与标题色
        // Canvas samples from the 2026-12-26 00:20 in-game FBO grid readback (background, green
        // bar, light checker) plus white and the title colour.
        int[] canvas = {0x090E18, 0x00FF00, 0xE0E0E0, 0xFFFFFF, 0xE8F0FF};
        for (CapturedVertex v : emitContentQuad()) {
            float[] overlay = overlayTexel(v.overlayU, v.overlayV);
            for (int rgb : canvas) {
                float[] c = {(rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f};
                for (int ch = 0; ch < 3; ch++) {
                    // fsh: color.rgb = mix(overlayColor.rgb, color.rgb, overlayColor.a)
                    float blended = overlay[ch] * (1f - overlay[3]) + c[ch] * overlay[3];
                    String name = String.format("canvas #%06X channel %d", rgb, ch);
                    assertEquals(c[ch], blended, 1f / 255f, name);
                }
            }
        }
    }

    @Test
    void contentQuadKeepsWhiteTintAndFullbrightLight() throws Throwable {
        // 原色的另两个前提：顶点色不染色、光照贴图取全亮（否则夜里文字被压暗）
        // The other two preconditions for true colour: an untinted vertex colour and a fullbright
        // lightmap sample (otherwise text dims at night).
        for (CapturedVertex v : emitContentQuad()) {
            assertArrayEquals(new int[] {255, 255, 255, 255}, v.color, "vertex colour must stay white");
            assertNotEquals(UNWRITTEN, v.lightU, "light U not written");
            assertNotEquals(UNWRITTEN, v.lightV, "light V not written");
            assertEquals(LightTexture.FULL_BRIGHT, v.lightU | v.lightV << 16, "light must be fullbright");
        }
    }

    @Test
    void noticeFadesOnlyAtTheEndOfThreeSeconds() {
        var notice = new ArPanelStreams.Notice(UUID.randomUUID(), 0, Component.literal("Alice"), 100);
        assertEquals(255, notice.alpha(100));
        assertEquals(255, notice.alpha(2_600_000_100L));
        assertEquals(127, notice.alpha(2_800_000_100L));
        assertEquals(0, notice.alpha(3_000_000_100L));
        assertEquals(0, notice.alpha(4_000_000_100L));
    }

    @Test
    void dismissLabelAndHoverFillStayInsideTheOperatorsHitAreaOnARolledPanel() {
        var basis = ArPanelBasis.fromQuaternion(new Quaternionf().rotateXYZ(.3f, -.6f, .9f));
        var capture = new CapturingVertexConsumer();
        float[] header = ArPanelViewMath.headerRect(1, .6f);
        float edge = ArPanelViewMath.dismissLeft(1);
        var centers = new ArrayList<Vector3f>();
        var font = new Font(id -> null, false) {
            @Override public int width(FormattedCharSequence text) { return 80; }
            @Override public int drawInBatch(FormattedCharSequence text, float x, float y, int color,
                    boolean shadow, Matrix4f pose, MultiBufferSource buffer, DisplayMode mode, int bg, int light) {
                assertEquals(DisplayMode.NORMAL, mode);
                assertEquals(LightTexture.FULL_BRIGHT, light);
                assertTrue(pose.transformPosition(new Vector3f(x, y, 0)).dot(basis.right()) > edge);
                assertTrue(pose.transformPosition(new Vector3f(x + width(text), y, 0)).dot(basis.right()) < header[2]);
                centers.add(pose.transformPosition(new Vector3f(x + width(text) / 2f, y + lineHeight / 2f, 0)));
                return 0;
            }
        };
        ArPanelRenderer.drawHeader(font, null, capture, new Matrix4f(), basis, 1, .6f, false, false);
        assertEquals(4, capture.vertices.size());
        assertTrue(centers.isEmpty(), "spectators see a plain header");
        assertEquals(header[2], capture.vertices.get(1).position.dot(basis.right()), 1e-5f);
        int[] normal = null;
        for (boolean hovered : new boolean[]{false, true}) {
            capture.vertices.clear();
            centers.clear();
            ArPanelRenderer.drawHeader(font, null, capture, new Matrix4f(), basis, 1, .6f, true, hovered);
            assertEquals(8, capture.vertices.size());
            assertEquals(edge, capture.vertices.get(1).position.dot(basis.right()), 1e-5f);
            var button = capture.vertices.get(4);
            assertEquals(edge, button.position.dot(basis.right()), 1e-5f);
            assertEquals(header[2], capture.vertices.get(5).position.dot(basis.right()), 1e-5f);
            if (hovered) assertFalse(java.util.Arrays.equals(normal, button.color));
            else normal = button.color;
            assertEquals(1, centers.size());
            var center = centers.getFirst();
            assertEquals((edge + header[2]) / 2, center.dot(basis.right()), 1e-5f);
            assertEquals((header[1] + header[3]) / 2, center.dot(basis.up()), 1e-5f);
            assertTrue(center.dot(basis.normal()) > button.position.dot(basis.normal()));
        }
    }

    @Test
    void wrappedNoticeStaysCenteredAndUprightOnARolledPanel() {
        var basis = ArPanelBasis.fromQuaternion(new Quaternionf().rotateXYZ(.3f, -.6f, .9f));
        var capture = new CapturingVertexConsumer();
        var lines = new ArrayList<Vector3f>();
        // 模拟长翻译的两行排版，记录实际字形矩阵和背景顶点。
        // Simulate a long translation and capture the actual glyph transforms and background vertices.
        var font = new Font(id -> null, false) {
            @Override public List<FormattedCharSequence> split(FormattedText text, int maxWidth) {
                return List.of(FormattedCharSequence.EMPTY, FormattedCharSequence.EMPTY);
            }
            @Override public int width(FormattedCharSequence line) { return 264; }
            @Override public int drawInBatch(FormattedCharSequence line, float x, float y, int color,
                    boolean shadow, Matrix4f pose, MultiBufferSource buffer, DisplayMode mode, int bg, int light) {
                assertEquals(DisplayMode.NORMAL, mode);
                assertEquals(LightTexture.FULL_BRIGHT, light);
                assertEquals(255, color >>> 24);
                assertTrue(pose.transformDirection(new Vector3f(1, 0, 0)).dot(basis.right()) > 0);
                lines.add(pose.transformPosition(new Vector3f(x + width(line) / 2f, y, 0)));
                return 0;
            }
        };
        for (float hh : new float[]{0.5625f, 0.19f}) {
            capture.vertices.clear();
            lines.clear();
            var notice = new ArPanelStreams.Notice(UUID.randomUUID(), 12, Component.literal("Watching"), System.nanoTime());
            ArPanelRenderer.drawNotice(font, null, capture, new Matrix4f(), basis, 1, hh, notice);
            assertEquals(2, lines.size());
            assertTrue(lines.getFirst().dot(basis.up()) > lines.getLast().dot(basis.up()));
            for (var center : lines) assertEquals(0, center.dot(basis.right()), 1e-5f);
            assertFalse(capture.vertices.isEmpty());
            for (var v : capture.vertices) {
                assertTrue(Math.abs(v.position.dot(basis.right())) < 1);
                assertTrue(v.position.dot(basis.up()) > 0 && v.position.dot(basis.up()) < hh);
                assertTrue(v.position.dot(basis.normal()) < lines.getFirst().dot(basis.normal()));
            }
        }
    }

    private static List<CapturedVertex> emitContentQuad() throws Throwable {
        var basis = ArPanelBasis.fromYawPitchDeg(0, 0);
        Vector3f[] corners = ArPanelBasis.corners(basis, 1f, 0.6f);
        CapturingVertexConsumer capture = new CapturingVertexConsumer();
        try {
            EMIT_QUAD.invoke(null, capture, new Matrix4f().translation(0.5f, 64f, -3f), corners, basis.normal());
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
        return capture.vertices;
    }

    /**
     * overlay 纹理纹素模型，照抄 {@code OverlayTexture} 构造的行规则（MC 1.21.1 / NeoForge 21.1.233）：
     * 行 &lt; 8 = 受伤红 {@code (255,0,0)}、alpha {@code 0xB2/255}；行 ≥ 8 = 白、alpha
     * {@code floor((1 − u/15·0.75)·255)/255}（u = 0 时为 1）。真纹理在构造里上传 GL，测试不实例化它，故用模型。
     * Overlay texel model mirroring the row rule of the {@code OverlayTexture} constructor
     * (MC 1.21.1 / NeoForge 21.1.233): rows &lt; 8 = hurt red {@code (255,0,0)} with alpha
     * {@code 0xB2/255}; rows ≥ 8 = white with alpha {@code floor((1 − u/15·0.75)·255)/255}
     * (1 at u = 0). The real texture uploads to GL in its constructor, so the test uses this
     * model instead of instantiating it.
     */
    private static float[] overlayTexel(int u, int v) {
        if (v < 8) {
            return new float[] {1f, 0f, 0f, 0xB2 / 255f};
        }
        int alpha = (int) ((1.0f - u / 15.0f * 0.75f) * 255.0f);
        return new float[] {1f, 1f, 1f, alpha / 255f};
    }

    /** 单顶点捕获；未写的属性保留哨兵，缺写不会伪装成 0。
     *  One vertex's capture; unwritten attributes keep the sentinel so a missing write can't
     *  pose as 0. */
    private static final class CapturedVertex {
        int overlayU = UNWRITTEN, overlayV = UNWRITTEN;
        int lightU = UNWRITTEN, lightV = UNWRITTEN;
        int[] color;
        float u = Float.NaN, v = Float.NaN;
        final Vector3f position = new Vector3f();
        final Vector3f normal = new Vector3f();
    }

    /** 捕获型 VertexConsumer：只记录属性值，不碰 GL / a VertexConsumer that records attributes only. */
    private static final class CapturingVertexConsumer implements VertexConsumer {
        final List<CapturedVertex> vertices = new ArrayList<>();
        private CapturedVertex current;

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            current = new CapturedVertex();
            current.position.set(x, y, z);
            vertices.add(current);
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            current.color = new int[] {r, g, b, a};
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            current.u = u;
            current.v = v;
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            current.overlayU = u;
            current.overlayV = v;
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            current.lightU = u;
            current.lightV = v;
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            current.normal.set(x, y, z);
            return this;
        }
    }
}
