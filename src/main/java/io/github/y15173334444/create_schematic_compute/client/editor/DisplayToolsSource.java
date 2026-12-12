package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.client.MonitorScreenGeometry;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 全息显示器侧栏页的数据缝：页只持有本地草稿，读取与提交都经宿主，自己不碰方块实体、不发
 * 网络包；预览用的方块状态也由宿主给。与 {@link RadarSettingsSource} 同构。
 * <p>The holographic monitor's sidebar pages' data seam: the pages keep local drafts only and
 * read and submit through the host — they never touch the block entity or ship packets
 * themselves; the preview's block state also comes from the host. Same shape as
 * {@link RadarSettingsSource}.</p>
 */
public interface DisplayToolsSource {

    /** 当前的整组屏幕几何 / the monitor's current screen geometry.
     *  @return 屏幕几何 / the geometry */
    MonitorScreenGeometry screenGeometry();

    /** 整组应用屏幕几何（宿主发设置包）/ applies a whole screen geometry (the host ships the settings packet).
     *  @param geometry 要应用的几何 / the geometry to apply */
    void applyScreenGeometry(MonitorScreenGeometry geometry);

    /** 是否 HUD 模式 / whether HUD mode is on.
     *  @return 是否 HUD / HUD or not */
    boolean hudMode();

    /** 切换 HUD 模式并立即发包（「方块」页的直控行）/ toggles HUD mode and ships at once
     *  (the Block page's direct-toggle row). */
    void toggleHudMode();

    /**
     * 2D 显示画布的宽/长预览覆写，由设置页的草稿驱动；负值 = 撤销覆写、回到方块实体的值。
     * <p>Width/length preview override for the 2D display canvas, driven by the settings
     * page's draft; a negative value clears the override and returns to the block entity's.</p>
     * @param width 草稿宽（负 = 撤销）/ draft width (negative clears)
     * @param length 草稿长（负 = 撤销）/ draft length (negative clears)
     */
    void previewScreenSize(float width, float length);

    /** 预览用的方块状态（方块不在时为空）/ the preview's block state (null when the block is absent).
     *  @return 方块状态 / the block state */
    BlockState previewState();
}
