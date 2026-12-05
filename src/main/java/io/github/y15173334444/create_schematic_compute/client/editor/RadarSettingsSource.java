package io.github.y15173334444.create_schematic_compute.client.editor;

import net.minecraft.world.level.block.state.BlockState;

/**
 * 雷达侧栏页的数据缝：页只持有本地草稿，读取与提交都经宿主；预览用的方块状态由宿主给。
 * The radar sidebar pages' data seam: the pages keep local drafts only, read and submit
 * through the host, and the preview's block state also comes from the host.
 */
public interface RadarSettingsSource {
    int displayStyle();

    int displayScale();

    float displayX();

    float displayY();

    float displayZ();

    /** 只提交改动过的字段；null = 不发。 / Submit only changed fields; null leaves the field alone. */
    void applyVisual(Integer style, Integer scale, Float x, Float y, Float z);

    int scanRange();

    float lockDistance();

    void applyScan(int range, float lockDistance);

    int scanMode();

    int lockMode();

    boolean showPlayers();

    boolean showMobs();

    boolean showSable();

    /** 「方块」页顶部的五个直控：改本地值并立即发包（无草稿）。 / The five direct toggles at
     *  the top of the Block page: flip the local value and ship immediately (no draft). */
    void toggleScanMode();

    void toggleLockMode();

    void toggleShowPlayers();

    void toggleShowMobs();

    void toggleShowSable();

    BlockState previewState();
}
