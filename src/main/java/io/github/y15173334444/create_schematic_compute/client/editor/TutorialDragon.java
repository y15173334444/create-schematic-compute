package io.github.y15173334444.create_schematic_compute.client.editor;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.concurrent.CompletableFuture;

/** 教程视口，共享一份模型和贴图。 / Tutorial viewport sharing one model and texture. */
final class TutorialDragon {
    private static final ResourceLocation MODEL = ResourceLocation.fromNamespaceAndPath(
            SchematicCompute.MOD_ID, "tutorial/starry_night.bin");
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(
            SchematicCompute.MOD_ID, "textures/gui/starry_night.png");
    // 每个面的左上、右上、右下、左下角，依次为北、东、南、西、上、下。
    // Top-left clockwise, in north/east/south/west/up/down order.
    private static final int[][] FACES = {
            {3, 2, 0, 1}, {7, 3, 1, 5}, {6, 7, 5, 4}, {2, 6, 4, 0}, {2, 3, 7, 6}, {4, 5, 1, 0}
    };
    private static CompletableFuture<TutorialDragonModel> loading;
    private static RenderType material;
    private static boolean unavailable;

    private TutorialDragon() {}

    /** 按住快捷键时即可预热，IO 和解码不占渲染线程。 / Preload off-thread during the key hold. */
    static void prepare() {
        if (loading != null || unavailable) return;
        try {
            var resources = Minecraft.getInstance().getResourceManager();
            loading = CompletableFuture.supplyAsync(() -> {
                try (var stream = resources.open(MODEL)) {
                    if (resources.getResource(TEXTURE).isEmpty()) throw new IOException("Missing " + TEXTURE);
                    return new TutorialDragonModel(stream);
                } catch (IOException | RuntimeException error) {
                    warn(error);
                    return null;
                }
            }, Util.backgroundExecutor());
        } catch (RuntimeException error) {
            unavailable = true;
            warn(error);
        }
    }

    private static void warn(Throwable error) {
        LoggerFactory.getLogger(TutorialDragon.class).warn("StarryNight unavailable, continuing tutorial without the model", error);
    }

    static boolean render(GuiGraphics g, int x, int y, int w, int h, String clip, double timeSeconds,
                          boolean closeUp, TutorialDragonModel.Blend blend, TutorialSpeech speech) {
        if (w < 1 || h < 1 || unavailable) return false;
        prepare();
        if (loading == null) return false;
        try {
            var model = loading.getNow(null);
            if (model == null) return false;
            Camera camera = closeUp && blend != null && blend.controls.hasSource()
                    ? Camera.controlledPortrait(w, h) : Camera.at(clip, timeSeconds, closeUp, w, h);
            if (!model.sample(clip, timeSeconds, camera.view, blend, speech)) return false;
            if (material == null) material = RenderType.create("tutorial_dragon", DefaultVertexFormat.POSITION_TEX_COLOR,
                    VertexFormat.Mode.QUADS, 393216, RenderType.CompositeState.builder()
                            .setShaderState(new RenderStateShard.ShaderStateShard(GameRenderer::getPositionTexColorShader))
                            .setTextureState(new RenderStateShard.TextureStateShard(TEXTURE, false, false))
                            .setCullState(RenderStateShard.NO_CULL).createCompositeState(false));

            // 深度只在角色视口内隔离，保留画布和后续对白的绘制顺序。
            // Clear depth only inside the viewport, preserving the canvas and subsequent dialogue.
            g.flush();
            g.enableScissor(x, y, x + w, y + h);
            try {
                RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
                var screen = new Matrix4f(g.pose().last().pose())
                        .translate(x + w * 0.5f, y + h * 0.5f, 0)
                        .scale(camera.scale, -camera.scale, 1)
                        .translate(-camera.centerX, -camera.centerY, 0);
                draw(model, g.bufferSource().getBuffer(material), screen);
                // RenderType 收尾会关闭深度测试，GuiGraphics.flush 会重新开启。
                // GuiGraphics.flush restores depth testing after RenderType clears its state.
                g.flush();
            } finally {
                RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
                g.disableScissor();
            }
            return true;
        } catch (RuntimeException error) {
            unavailable = true;
            warn(error);
            return false;
        }
    }

    // 固定构图避免跟随呼吸抖动。第 84 帧展翼到位，第 156 帧衔接倾听近景。
    // Fixed framing avoids following every breath. Push in from full span (84) to listening (156).
    record Camera(Matrix4f view, float centerX, float centerY, float scale) {
        // 手动转头、展冠、抬高重心可同时到达极限。固定留白，避免随动捕信号强弱变焦。
        // Leave room for simultaneous head, crest and stance extremes. Do not zoom as confidence changes.
        static Camera controlledPortrait(int w, int h) {
            var view = new Matrix4f().rotateX((float) Math.toRadians(5)).rotateY((float) Math.toRadians(108));
            return new Camera(view, -35, 73, Math.min(w / 61f, h / 60f));
        }

        static Camera at(String clip, double seconds, boolean closeUp, int w, int h) {
            float t = "entrance.full".equals(clip) ? (float) Math.clamp((seconds - 3.5) / 3, 0, 1)
                    : closeUp ? 1 : 0;
            t = t * t * (3 - 2 * t);
            var view = new Matrix4f().rotateX((float) Math.toRadians(9 - 4 * t))
                    .rotateY((float) Math.toRadians(155 - 28 * t));
            float scale = Math.min(w / (352 - 294 * t), h / (124 - 64 * t));
            return new Camera(view, -11 - 16 * t, 50 + 20 * t, scale);
        }
    }

    // 正交视图仅提交朝向玩家的面；整条龙一次绘制，沿用原版着色器。
    // Submit only front faces in this orthographic view, in one batch using the vanilla shader.
    private static void draw(TutorialDragonModel model, VertexConsumer buffer, Matrix4f screen) {
        var normal = new Vector3f();
        var transform = new Matrix4f();
        for (var cube : model.cubes) {
            Matrix4f bone = model.pose[cube.bone()];
            screen.mul(bone, transform);
            for (int i = 0; i < FACES.length; i++) {
                bone.transformDirection(cube.normals()[i], normal);
                if (normal.z <= 0) continue;
                // 左上方主光，背光处保留淡蓝。 / Upper-left key with a cool fill on shadowed feathers.
                float light = Math.max(0, -0.48f * normal.x + 0.68f * normal.y + 0.55f * normal.z);
                int red = (int) (172 + 83 * light);
                int green = (int) (184 + 71 * light);
                int blue = (int) (204 + 51 * light);
                int uv = i * 4;
                for (int j = 0; j < 4; j++) {
                    Vector3f p = cube.corners()[FACES[i][j]];
                    float u = cube.uv()[uv + (j == 1 || j == 2 ? 2 : 0)];
                    float v = cube.uv()[uv + (j >= 2 ? 3 : 1)];
                    buffer.addVertex(transform, p.x, p.y, p.z).setUv(u, v).setColor(red, green, blue, 255);
                }
            }
        }
    }
}
