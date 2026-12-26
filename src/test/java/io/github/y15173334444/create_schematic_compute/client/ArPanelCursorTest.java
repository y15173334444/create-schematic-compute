package io.github.y15173334444.create_schematic_compute.client;

import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

/** 共享箭头的资源及热点。 / Shared arrow asset and hotspot. */
class ArPanelCursorTest {
    @Test
    void peerKeepsFractionalTipAndFullSizeWithNameClearOfTheSprite() {
        var pose = new PoseStack();
        ArPanelCursor.placeTip(pose, 237.25f, 106.75f);
        var matrix = pose.last().pose();
        var tip = matrix.transformPosition(new Vector3f());
        assertEquals(new Vector3f(237.25f, 106.75f, 0), tip);
        int height = ArPanelCursor.HEIGHT - 2 * ArPanelCursor.HOTSPOT;
        assertEquals(14f, matrix.transformDirection(new Vector3f(0, height, 0)).y);
        assertTrue(ArPanelCursor.PEER_NAME_X > ArPanelCursor.WIDTH - ArPanelCursor.HOTSPOT);
    }

    @Test
    void operatorScaleKeepsTheTipFixedAndLeavesDepthUnchanged() {
        var pose = new PoseStack();
        ArPanelCursor.placeLocal(pose, 237, 106);
        var matrix = pose.last().pose();
        var tip = matrix.transformPosition(new Vector3f(0, 0, 900));
        assertEquals(new Vector3f(237, 106, 900), tip);
        int height = ArPanelCursor.HEIGHT - 2 * ArPanelCursor.HOTSPOT;
        var extent = matrix.transformDirection(new Vector3f(height, height, 0));
        assertEquals(12f, extent.x, 0.001f);
        assertEquals(12f, extent.y, 0.001f);
    }

    @Test
    void sharedSpriteKeepsTheTipAtTheClickAndLeavesTheCornersClear() throws IOException {
        var id = ArPanelCursor.SPRITE;
        String path = "/assets/" + id.getNamespace() + "/textures/gui/sprites/" + id.getPath() + ".png";
        try (var in = getClass().getResourceAsStream(path)) {
            assertNotNull(in, path);
            var image = ImageIO.read(in);
            assertNotNull(image);
            int scale = image.getHeight() / ArPanelCursor.HEIGHT;
            assertTrue(scale >= 2);
            assertEquals(ArPanelCursor.WIDTH * scale, image.getWidth());
            assertEquals(ArPanelCursor.HEIGHT * scale, image.getHeight());
            assertEquals(14, ArPanelCursor.HEIGHT - 2 * ArPanelCursor.HOTSPOT);
            int tip = ArPanelCursor.HOTSPOT * scale + scale / 2;
            assertTrue((image.getRGB(tip, tip) >>> 24) > 128, "hotspot must land on the rounded tip");
            assertEquals(0, image.getRGB(image.getWidth() - 1, 0) >>> 24);
            assertEquals(0, image.getRGB(0, image.getHeight() - 1) >>> 24);
            // 底边两端保留圆角，原短柄所在位置应留空。
            // Both rounded corners remain visible, with an open notch where the stem used to be.
            assertTrue((image.getRGB(2 * scale, 12 * scale) >>> 24) > 128);
            assertTrue((image.getRGB(9 * scale, 9 * scale) >>> 24) > 128);
            assertTrue((image.getRGB(7 * scale, 12 * scale) >>> 24) < 32);
        }
    }
}
