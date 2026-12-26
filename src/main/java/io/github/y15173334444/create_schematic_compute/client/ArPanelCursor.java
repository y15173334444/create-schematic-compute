package io.github.y15173334444.create_schematic_compute.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.GlStateBackup;
import org.lwjgl.glfw.GLFW;

/**
 * AR 编辑和旁观共用同一支箭头。只有当前编辑屏可以暂时隐藏系统指针。
 * Both views draw the same arrow. Only the active editor may temporarily hide the system cursor.
 */
final class ArPanelCursor {
    static final ResourceLocation SPRITE = ResourceLocation.fromNamespaceAndPath(SchematicCompute.MOD_ID, "ar_cursor");
    // 14 像素高的箭头，上下各留 1 像素给抗锯齿和阴影。热点在箭头尖端。
    // A 14-pixel arrow with one pixel above and below for smoothing and shadow. The tip is the hotspot.
    static final int WIDTH = 13, HEIGHT = 16, HOTSPOT = 1;
    private static final float LOCAL_SCALE = 12f / (HEIGHT - 2 * HOTSPOT);
    private static final GlStateBackup STATE = new GlStateBackup();
    private long hiddenWindow;

    // 首帧才接管，added() 后原版还会释放鼠标。HIDDEN 保留自由移动和绝对坐标。
    // Wait until the first render, since vanilla releases the mouse after added(). HIDDEN keeps absolute input.
    void drawLocal(GuiGraphics g, long window, int x, int y) {
        int mode = GLFW.glfwGetInputMode(window, GLFW.GLFW_CURSOR);
        if (mode == GLFW.GLFW_CURSOR_NORMAL) {
            GLFW.glfwSetInputMode(window, GLFW.GLFW_CURSOR, GLFW.GLFW_CURSOR_HIDDEN);
            hiddenWindow = window;
        } else if (mode != GLFW.GLFW_CURSOR_HIDDEN || hiddenWindow != window) {
            return;
        }
        var pose = g.pose();
        pose.pushPose();
        try {
            placeLocal(pose, x, y);
            draw(g, 0, 0);
        } finally {
            pose.popPose();
        }
    }

    // 以点击位置为原点，只缩放操作者的箭头，旁观画布沿用原尺寸。
    // Scale the operator's arrow around the click point. Spectators keep the original size.
    static void placeLocal(PoseStack pose, int x, int y) {
        pose.translate(x, y, 0);
        pose.scale(LOCAL_SCALE, LOCAL_SCALE, 1f);
    }

    /** 只还原本屏隐藏的鼠标，避免干扰准星抓取和其他界面。
     *  Restore only our own hidden cursor, leaving relative look and other screens alone. */
    void release() {
        if (hiddenWindow == 0) return;
        if (GLFW.glfwGetInputMode(hiddenWindow, GLFW.GLFW_CURSOR) == GLFW.GLFW_CURSOR_HIDDEN)
            GLFW.glfwSetInputMode(hiddenWindow, GLFW.GLFW_CURSOR, GLFW.GLFW_CURSOR_NORMAL);
        hiddenWindow = 0;
    }

    static void draw(GuiGraphics g, int x, int y) {
        g.flush();
        RenderSystem.backupGlState(STATE);
        try {
            // 保留离屏画布的底色透明度，避免圆角边缘透出面板后的世界。
            // Preserve the offscreen background alpha so the world cannot bleed through rounded edges.
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA,
                GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA, GlStateManager.SourceFactor.ONE,
                GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            g.blitSprite(SPRITE, x - HOTSPOT, y - HOTSPOT, 900, WIDTH, HEIGHT);
        } finally {
            RenderSystem.restoreGlState(STATE);
        }
    }
}
