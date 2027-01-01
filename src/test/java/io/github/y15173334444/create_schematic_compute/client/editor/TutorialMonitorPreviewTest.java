package io.github.y15173334444.create_schematic_compute.client.editor;

import com.google.gson.JsonParser;
import io.github.y15173334444.create_schematic_compute.client.editor.TutorialUi.Box;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static io.github.y15173334444.create_schematic_compute.client.editor.TutorialMonitorPreview.*;
import static io.github.y15173334444.create_schematic_compute.graph.NodeType.*;
import static org.junit.jupiter.api.Assertions.*;

/** 无需玩家、世界或渲染上下文的示例屏幕测试。
 *  Exercise the miniature display without a player, world or rendering context. */
class TutorialMonitorPreviewTest {
    private static final float EPS = 1e-5f;

    private static GraphNode sample(NodeType type) {
        var node = new GraphNode(1, type, 0, 0);
        seedPixels(node);
        return node;
    }

    @Test
    void previewAndStatusFitBelowTheGraphOnSmallAndOffsetCanvases() {
        var preview = new TutorialMonitorPreview();
        for (Box area : List.of(new TutorialUi.Layout(320, 240).canvas(), new TutorialUi.Layout(854, 480).canvas(),
                new Box(9, 28, 160, 108), new Box(13, 27, 167, 580), new Box(140, 33, 960, 540))) {
            int height = preview.layout(area);
            var strip = preview.bounds();
            var screen = preview.screen();
            var labels = preview.labels();
            assertTrue(height >= area.h() / 2);
            assertEquals(area.y() + height, strip.y());
            assertEquals(area.bottom(), strip.bottom());
            assertEquals(area.x(), strip.x());
            assertEquals(area.w(), strip.w());
            assertTrue(strip.has(labels.x(), labels.y()));
            assertTrue(labels.w() >= 66 && labels.h() >= 36);
            assertTrue(labels.right() < screen.x());
            assertTrue(screen.w() >= 76 && screen.h() >= 44);
            assertTrue(strip.has(screen.right(), screen.bottom()));
            assertEquals(height, preview.layout(area));
            assertEquals(screen, preview.screen());
        }
        for (var tiny : List.of(new Box(0, 21, 120, 195), new Box(0, 21, 184, 90))) {
            assertEquals(tiny.h(), preview.layout(tiny));
            assertEquals(0, preview.bounds().h());
            assertEquals(0, preview.screen().h());
        }
    }

    @Test
    void onlyDataAndTheLadderNeedARunningGraph() {
        for (var type : List.of(TEXT, DATA, IMAGE, IMAGE_SEQUENCE, HUD_PITCH_LADDER)) {
            assertTrue(visible(type, true));
            assertEquals(type != DATA && type != HUD_PITCH_LADDER, visible(type, false));
        }
        var label = sample(TEXT);
        label.displayText = "RPM";
        assertEquals("RPM", content(label, null));
        var data = sample(DATA);
        assertEquals("12.3", content(data, new float[]{12.34f}));
        assertEquals("-4.6", content(data, new float[]{-4.56f}));
        assertEquals("0.0", content(data, new float[0]));
    }

    @Test
    void arrowAndBatteryFramesBelongOnlyToTheirOwnExample() {
        var arrow = sample(IMAGE);
        assertEquals(16, arrow.imageWidth);
        assertEquals(16, arrow.imageHeight);
        assertNotEquals(0, arrow.imagePixels[7 * 16 + 14]);
        assertEquals(0, arrow.imagePixels[2 * 16 + 14]);
        assertNotSame(arrow.imagePixels, sample(IMAGE).imagePixels);
        var first = sample(IMAGE_SEQUENCE);
        var next = sample(IMAGE_SEQUENCE);
        assertEquals(3, first.imageSequenceFrames.size());
        assertArrayEquals(first.imagePixels, first.imageSequenceFrames.getFirst());
        assertNotSame(first.imagePixels, first.imageSequenceFrames.getFirst());
        for (int i = 0; i < 3; i++) {
            int[] frame = first.imageSequenceFrames.get(i);
            assertNotSame(frame, next.imageSequenceFrames.get(i));
            assertEquals(256, frame.length);
            // 从左到右检查三格电量。 / Inspect the three battery cells from left to right.
            for (int j = 0; j < 3; j++) assertEquals(j <= i, frame[7 * 16 + 3 + 4 * j] != 0);
        }
        first.imageSequenceFrames.getFirst()[0] = -1;
        assertEquals(0, first.imageSequenceFrames.get(1)[0]);
        assertEquals(0, next.imageSequenceFrames.getFirst()[0]);
        assertEquals(0, first.imagePixels[0]);
    }

    @Test
    void movementInversionRotationAndStaticLayerSurviveReplay() {
        var arrow = sample(IMAGE);
        float[] inputs = {10, 4, 15};
        var initial = image(arrow, true, inputs);
        assertEquals(.1f, initial.dx(), EPS);
        assertEquals(.04f, initial.dy(), EPS);
        assertEquals(15f, initial.rotation());
        arrow.params[0] = .02f;
        arrow.params[3] = 1;
        assertEquals("X -20%", image(arrow, true, new float[]{10}).effect());
        assertEquals("Y 10%", image(arrow, true, new float[]{0, 10}).effect());
        arrow.params[2] = 2;
        arrow.params[4] = 1;
        arrow.displayRotation = 5;
        var active = image(arrow, true, inputs);
        assertEquals(-.2f, active.dx(), EPS);
        assertEquals(-.04f, active.dy(), EPS);
        assertEquals(35f, active.rotation());
        assertEquals("35°", active.effect());
        assertEquals(new Image(0, 0, 5, 0), image(arrow, false, inputs));
        assertEquals(active, image(arrow, true, inputs));
    }

    @Test
    void normalizedMovementUsesTheScreenAndRotatedCornersStayInside() {
        var preview = new TutorialMonitorPreview();
        preview.layout(new TutorialUi.Layout(320, 240).canvas());
        var shifted = preview.place(new Image(-.2f, .1f, 0, 0), 1);
        assertEquals(-.2f * preview.screen().w(), shifted.x(), EPS);
        assertEquals(.1f * preview.screen().h(), shifted.y(), EPS);
        for (var area : List.of(new Box(11, 21, 160, 500), new Box(83, 31, 650, 190))) {
            preview.layout(area);
            var box = preview.screen();
            for (int angle : new int[]{0, 10, -25, 45, 90, 180}) {
                var at = preview.place(new Image(-2, 3, angle, 0), 1);
                double radians = Math.toRadians(angle);
                double radius = 8 * at.cell() * (Math.abs(Math.cos(radians)) + Math.abs(Math.sin(radians)));
                assertTrue(at.cell() > 0);
                assertTrue(Math.abs(at.x()) + radius <= box.w() / 2 + EPS);
                assertTrue(Math.abs(at.y()) + radius <= box.h() / 2 + EPS);
            }
        }
    }

    @Test
    void frameRoundsAndClampsIndependentlyOfTheFourthRotationPin() {
        var battery = sample(IMAGE_SEQUENCE);
        for (float value : new float[]{-9, .4f, .5f, 1.49f, 1.6f, 9}) {
            float[] inputs = {3, -2, value, 17};
            var step = image(battery, true, inputs);
            assertEquals(value < .5f ? 0 : value < 1.5f ? 1 : 2, step.frame());
            assertEquals(17f, step.rotation());
            assertEquals(.03f, step.dx(), EPS);
            assertEquals(-.02f, step.dy(), EPS);
            assertEquals(new Image(0, 0, 0, 0), image(battery, false, inputs));
        }
    }

    @Test
    void noseUpLowersTheHorizonAndRollUsesGuiCoordinates() {
        var node = sample(HUD_PITCH_LADDER);
        assertEquals(new Ladder(0, 0, 90, 5), ladder(node, null));
        node.params[0] = 80;
        node.params[1] = 10;
        var ladder = ladder(node, new float[]{10, 25});
        assertEquals(new Ladder(10, 25, 80, 10), ladder);
        assertEquals(-25f, ladder.rotation());
        assertEquals(0, ladder.y(10, 50), EPS);
        assertEquals(45 * Math.tan(Math.toRadians(10)), ladder.y(0, 50), EPS);
        assertTrue(ladder.y(20, 50) < 0);
        node.params[0] = 200;
        node.params[1] = 0;
        assertEquals(new Ladder(0, 0, 180, 1), ladder(node, null));
    }

    @Test
    void bothLanguagesCoverTheStatusAndFrameNumber() throws IOException {
        for (var language : List.of("zh_cn", "en_us")) {
            String path = "/assets/create_schematic_compute/lang/" + language + ".json";
            try (var stream = getClass().getResourceAsStream(path)) {
                assertNotNull(stream, path);
                var json = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
                for (var name : List.of("preview", "hud", "running", "off", "empty", "frame")) {
                    String key = TutorialUi.PREFIX + "monitor." + name;
                    assertTrue(json.has(key) && !json.get(key).getAsString().isBlank(), language + " " + key);
                    if (name.equals("frame")) assertTrue(json.get(key).getAsString().formatted(2).contains("2"));
                }
            }
        }
    }
}
