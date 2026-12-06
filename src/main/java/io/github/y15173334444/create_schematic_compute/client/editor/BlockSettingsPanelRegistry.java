package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.client.BlockSettingsPanel;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 侧栏「方块」设置页的客户端注册表（公开门面是 {@code api.client.BlockSettingsPanels}）。
 * 只在客户端初始化期写、渲染期读；同一方块 id 下标题唯一（重复 = 提供方 bug，启动即炸）。
 *
 * <p>Renderer-side registry for sidebar Block settings pages (the public facade is
 * {@code api.client.BlockSettingsPanels}). Written at client setup, read while rendering;
 * titles are unique per block id (a duplicate is a provider bug, fail-fast).</p>
 */
public final class BlockSettingsPanelRegistry {

    private static final Map<String, List<BlockSettingsPanel>> BY_BLOCK = new ConcurrentHashMap<>();

    private BlockSettingsPanelRegistry() {}

    /** 登记面板（公开门面的实现边）。/ Registers a panel (the public facade's implementation edge).
     *  @param blockId 方块注册名 / the block registry name
     *  @param panel 面板 / the panel */
    public static void register(String blockId, BlockSettingsPanel panel) {
        if (blockId == null || !blockId.matches("[a-z0-9_.-]+:[a-z0-9_/.-]+"))
            throw new IllegalArgumentException("BlockSettingsPanels blockId must be 'modid:block' (lowercase): " + blockId);
        if (panel == null)
            throw new IllegalArgumentException("BlockSettingsPanels panel must not be null for " + blockId);
        String title = panel.title();
        if (title == null || title.isEmpty())
            throw new IllegalArgumentException("BlockSettingsPanels panel title must not be empty: " + blockId);
        BY_BLOCK.compute(blockId, (k, list) -> {
            List<BlockSettingsPanel> next = list == null ? new ArrayList<>() : new ArrayList<>(list);
            for (BlockSettingsPanel p : next)
                if (p.title().equals(title))
                    throw new IllegalStateException("Duplicate block settings panel title '" + title
                        + "' for block id " + blockId);
            next.add(panel);
            return List.copyOf(next);
        });
    }

    /** 某方块已登记的面板（快照；无登记 = 空表）。/ The panels registered for a block (a
     *  snapshot; empty when none).
     *  @param blockId 方块注册名（可空）/ the block registry name (nullable)
     *  @return 面板列表 / the panel list */
    public static List<BlockSettingsPanel> panelsFor(String blockId) {
        if (blockId == null) return List.of();
        List<BlockSettingsPanel> list = BY_BLOCK.get(blockId);
        return list == null ? List.of() : list;
    }

    /** 测试专用：清空登记。/ Tests only: clears the registrations. */
    static void resetForTests() {
        BY_BLOCK.clear();
    }
}
