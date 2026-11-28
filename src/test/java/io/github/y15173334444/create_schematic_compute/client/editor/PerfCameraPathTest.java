package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.editor.PerfBenchmark.Chapter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link PerfCameraPath} 的纯函数单测：zoom 的端点精确 / smoothstep 中点 / 夹取 / 单调性 /
 * 与线性不同；pan 的 [-1,1] 包络 / 每章 2 个完整横向往返（周期 0.5）/ 纵向 0.72 幅度 /
 * 恒定速度（每 1% 进度位移有界且非零，极值点除外）/ 章节 index 相位差异 / p=0 与 p=1 连续 /
 * 进度夹取。
 *
 * <p>Pure-function tests for {@link PerfCameraPath}: exact zoom endpoints, smoothstep midpoint,
 * clamping, monotonicity and "not linear"; pan within [-1,1], two full horizontal round trips per
 * chapter (period 0.5), 0.72 vertical amplitude, constant speed (bounded non-zero displacement per
 * 1% progress except at the fold points), per-chapter phase differences, p=0/p=1 continuity and
 * progress clamping.</p>
 */
class PerfCameraPathTest {

    private static final List<Chapter> PROTOCOL = PerfBenchmark.protocolChapters();

    /** 1% 进度的基准位移：横向斜率 8 / p × 0.01 = 0.08（纵向乘 0.72）。
     *  The reference displacement for 1% progress: horizontal slope 8 / p × 0.01 = 0.08
     *  (vertical scaled by 0.72). */
    private static final float STEP = 0.01f;
    private static final float HORIZONTAL_STEP = 0.08f;
    private static final float VERTICAL_STEP = 0.72f * HORIZONTAL_STEP;

    // ── zoom ───────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("zoomAt：端点精确命中 + 越界夹取")
    void zoomEndpointsExactAndClamped() {
        for (Chapter c : PROTOCOL) {
            assertEquals(c.zoomStart(), PerfCameraPath.zoomAt(c, 0f), 0f,
                "p=0 hits the chapter's zoom start exactly");
            assertEquals(c.zoomEnd(), PerfCameraPath.zoomAt(c, 1f), 0f,
                "p=1 hits the chapter's zoom end exactly");
            assertEquals(c.zoomStart(), PerfCameraPath.zoomAt(c, -0.5f), 0f,
                "negative progress clamps to the start");
            assertEquals(c.zoomEnd(), PerfCameraPath.zoomAt(c, 3f), 0f,
                "progress above one clamps to the end");
        }
        assertThrows(NullPointerException.class, () -> PerfCameraPath.zoomAt(null, 0.5f));
    }

    @Test
    @DisplayName("zoomAt：中点 = 区间中点（smoothstep 0.5），与线性不同")
    void zoomSmoothstepMidpointAndCurve() {
        for (Chapter c : PROTOCOL) {
            float midpoint = (c.zoomStart() + c.zoomEnd()) / 2f;
            assertEquals(midpoint, PerfCameraPath.zoomAt(c, 0.5f), 1e-7f,
                "smoothstep(0.5) = 0.5 → the range midpoint");
            // smoothstep 与线性在 1/4、3/4 处明显分离（s(0.25)=0.15625、s(0.75)=0.84375）。
            // Smoothstep departs from linear at 1/4 and 3/4.
            float span = c.zoomEnd() - c.zoomStart();
            float atQuarter = PerfCameraPath.zoomAt(c, 0.25f);
            float linearQuarter = c.zoomStart() + span * 0.25f;
            assertTrue(Math.abs(atQuarter - linearQuarter) > 0.01f,
                "the curve must differ from a linear interpolation at p=0.25");
            // 对称：4/4 处的进展 = 1/4 处的镜像。 / Symmetric: the 3/4 point mirrors the 1/4 one.
            float atThreeQuarters = PerfCameraPath.zoomAt(c, 0.75f);
            assertEquals(atQuarter - c.zoomStart(), c.zoomEnd() - atThreeQuarters, 1e-6f,
                "smoothstep is symmetric around the midpoint");
        }
    }

    @Test
    @DisplayName("zoomAt：每章单调（推拉方向恒定）且全程连续")
    void zoomMonotonicPerChapter() {
        for (Chapter c : PROTOCOL) {
            boolean zoomIn = c.zoomEnd() < c.zoomStart();
            float previous = PerfCameraPath.zoomAt(c, 0f);
            for (int i = 1; i <= 1000; i++) {
                float current = PerfCameraPath.zoomAt(c, i / 1000f);
                if (zoomIn) {
                    assertTrue(current <= previous + 1e-6f, "zoom-in must never go back up");
                } else {
                    assertTrue(current >= previous - 1e-6f, "zoom-out must never go back down");
                }
                previous = current;
            }
            assertEquals(c.zoomEnd(), previous, 1e-6f, "the sweep ends at the chapter's zoom end");
        }
    }

    // ── pan：包络 / 往返次数 / 幅度 / 恒定速度 / 连续性 / 章节差异 ───────────────────────

    @Test
    @DisplayName("panAt：两分量都在 [-1,1]，横向覆盖 ±1、纵向幅度 0.72")
    void panEnvelopeAndAmplitude() {
        for (Chapter c : PROTOCOL) {
            float minX = Float.POSITIVE_INFINITY;
            float maxX = Float.NEGATIVE_INFINITY;
            float minY = Float.POSITIVE_INFINITY;
            float maxY = Float.NEGATIVE_INFINITY;
            for (int i = 0; i <= 10_000; i++) {
                float p = i / 10_000f;
                float[] pan = PerfCameraPath.panAt(c, p);
                assertTrue(Float.isFinite(pan[0]) && Float.isFinite(pan[1]), "finite offsets");
                assertTrue(pan[0] >= -1f && pan[0] <= 1f, "horizontal offset stays in [-1,1]");
                assertTrue(pan[1] >= -1f && pan[1] <= 1f, "vertical offset stays in [-1,1]");
                assertTrue(Math.abs(pan[1]) <= 0.72f + 1e-4f, "vertical amplitude is 0.72");
                minX = Math.min(minX, pan[0]);
                maxX = Math.max(maxX, pan[0]);
                minY = Math.min(minY, pan[1]);
                maxY = Math.max(maxY, pan[1]);
            }
            assertEquals(-1f, minX, 1e-3f, "the horizontal sweep covers -1");
            assertEquals(1f, maxX, 1e-3f, "the horizontal sweep covers +1");
            assertTrue(minY <= -0.71f && maxY >= 0.71f,
                "the vertical sweep covers most of its ±0.72 envelope");
        }
    }

    @Test
    @DisplayName("panAt：横向每章 2 个完整往返（p 周期 0.5、总变差 ≈ 8）")
    void panHorizontalTwoRoundTrips() {
        for (Chapter c : PROTOCOL) {
            for (int i = 0; i <= 500; i++) {
                float p = i / 1000f;
                assertEquals(PerfCameraPath.panAt(c, p)[0], PerfCameraPath.panAt(c, p + 0.5f)[0],
                    1e-5f, "horizontal period is 0.5 progress = 2 round trips per chapter");
            }
            // 2 个周期 × 每周期 4 的总变差 = 8（恒定速度 4/周期单位 → 8/p）。
            // 2 cycles × 4 variation per cycle = 8 total variation.
            double totalVariation = 0;
            float previous = PerfCameraPath.panAt(c, 0f)[0];
            for (int i = 1; i <= 1000; i++) {
                float current = PerfCameraPath.panAt(c, i / 1000f)[0];
                totalVariation += Math.abs(current - previous);
                previous = current;
            }
            assertEquals(8.0, totalVariation, 0.02,
                "two full triangle trips give the expected total variation");
        }
    }

    @Test
    @DisplayName("panAt：恒定速度——每 1% 进度位移 = 0.08（纵向 0.72×），极值点除外")
    void panConstantSpeedPerPercent() {
        Chapter chapter = PROTOCOL.get(0); // index 0 → 横向相位 0，极值恰好落在 1% 网格上
        for (int i = 0; i < 100; i++) {
            float p = i / 100f;
            float delta = PerfCameraPath.panAt(chapter, p + STEP)[0]
                - PerfCameraPath.panAt(chapter, p)[0];
            assertTrue(Math.abs(delta) > 0f, "the camera never freezes horizontally");
            assertEquals(HORIZONTAL_STEP, Math.abs(delta), 1e-4f,
                "horizontal displacement per 1% is constant (triangle wave, not a sine)");
        }
        // 纵向相位错开 0.37，极值不在 1% 网格上：跳过含极值的区间后同样恒速。
        // The vertical phase is 0.37, so its folds are off the 1% grid; skip the intervals that
        // contain a fold and the speed is constant there too.
        for (int i = 0; i < 100; i++) {
            float p = i / 100f;
            float next = p + STEP;
            boolean straddlesFold = false;
            for (int k = 1; k <= 4; k++) {
                float fold = (0.5f * k - 0.37f) / 2f;
                if (fold > p && fold < next) straddlesFold = true;
            }
            float delta = PerfCameraPath.panAt(chapter, next)[1]
                - PerfCameraPath.panAt(chapter, p)[1];
            assertTrue(Math.abs(delta) <= VERTICAL_STEP + 1e-3f,
                "vertical displacement per 1% never exceeds the constant-speed bound");
            if (!straddlesFold) {
                assertTrue(Math.abs(delta) > 0f, "the camera never freezes vertically");
                assertEquals(VERTICAL_STEP, Math.abs(delta), 1e-3f,
                    "vertical displacement per 1% is constant away from the folds");
            }
        }
    }

    @Test
    @DisplayName("panAt：p=0 与 p=1 连续（整周期数）+ 越界夹取")
    void panContinuityAndClamping() {
        for (Chapter c : PROTOCOL) {
            float[] first = PerfCameraPath.panAt(c, 0f);
            float[] last = PerfCameraPath.panAt(c, 1f);
            assertEquals(first[0], last[0], 1e-6f, "p=0 and p=1 are continuous (x)");
            assertEquals(first[1], last[1], 1e-6f, "p=0 and p=1 are continuous (y)");

            float[] clampedLow = PerfCameraPath.panAt(c, -2f);
            float[] clampedHigh = PerfCameraPath.panAt(c, 2f);
            assertEquals(first[0], clampedLow[0], 0f, "negative progress clamps to p=0");
            assertEquals(first[1], clampedLow[1], 0f);
            assertEquals(last[0], clampedHigh[0], 0f, "progress above one clamps to p=1");
            assertEquals(last[1], clampedHigh[1], 0f);
        }
        assertThrows(NullPointerException.class, () -> PerfCameraPath.panAt(null, 0.5f));
    }

    @Test
    @DisplayName("panAt：每章 index 相位不同（4 段运镜彼此不同）")
    void panChapterPhaseDiffers() {
        float p = 0.3f;
        float[] previous = null;
        for (Chapter c : PROTOCOL) {
            float[] pan = PerfCameraPath.panAt(c, p);
            if (previous != null) {
                assertTrue(Math.abs(pan[0] - previous[0]) > 0.1f,
                    "each chapter's phase offset makes the horizontal position different");
            }
            previous = pan;
        }
        // 纵向同样带 index 相位：同一进度下各章 fy 不同。
        // The vertical offset carries the same chapter phase, so fy differs across chapters too.
        assertTrue(Math.abs(PerfCameraPath.panAt(PROTOCOL.get(0), p)[1]
            - PerfCameraPath.panAt(PROTOCOL.get(2), p)[1]) > 0.1f);
        // 纵向确实与横向错开 0.37（不是把横向乘 0.72）。
        // The vertical axis is genuinely phase-shifted by 0.37 (not just 0.72 × the horizontal).
        Chapter c = PROTOCOL.get(0);
        float[] pan = PerfCameraPath.panAt(c, p);
        assertTrue(Math.abs(pan[1] - 0.72f * pan[0]) > 0.05f,
            "vertical must be phase-shifted, not a scaled copy of the horizontal");
    }
}
