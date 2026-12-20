package io.github.y15173334444.create_schematic_compute.client.renderer;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;

/**
 * AR 图面板的世界绘制 RenderType。
 * World-draw RenderTypes for the AR panel.
 *
 * <p>采样路径走 TextureManager 注册口（{@code ArPanelContentSurface.TEXTURE_LOCATION}
 * 包着 FBO 的 GL id），shader 用 vanilla {@code POSITION_TEX_COLOR}——Veil 4.0 拦截一切
 * 自定义 ShaderInstance（见 {@code MonitorRenderTypes} 注），此处不自研 shader。</p>
 * <p>The sampling path goes through the TextureManager registration
 * ({@code ArPanelContentSurface.TEXTURE_LOCATION} wraps the FBO's GL id) with the vanilla
 * {@code POSITION_TEX_COLOR} shader — Veil 4.0 intercepts every custom ShaderInstance (see
 * the {@code MonitorRenderTypes} notes), so no home-grown shader here.</p>
 */
public final class ArPanelRenderTypes {

    private ArPanelRenderTypes() {}

    /** 面板内容（自发光：uv2 全亮 + LIGHTMAP，同全息显示器口味）。
     *  Panel content (self-lit: fullbright uv2 + LIGHTMAP, holographic-monitor taste). */
    public static final RenderType CONTENT = RenderType.create(
        "ar_panel_content",
        DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP,
        VertexFormat.Mode.QUADS,
        65536,
        RenderType.CompositeState.builder()
            .setShaderState(RenderStateShard.POSITION_COLOR_TEX_LIGHTMAP_SHADER)
            .setTextureState(new RenderStateShard.TextureStateShard(
                ArPanelContentSurface.TEXTURE_LOCATION, false, false))
            .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
            .setLightmapState(RenderStateShard.LIGHTMAP)
            .setCullState(RenderStateShard.NO_CULL)
            .createCompositeState(false)
    );

    /** 全亮光照 UV 分量（0xF0，原版全亮惯例）/ fullbright light UV component (0xF0, vanilla). */
    public static final int FULLBRIGHT_UV = 240;
}
