package io.github.y15173334444.create_schematic_compute.api.client;

/**
 * 侧栏「方块」设置页的注册门面（本模组公开 API 的客户端组成部分）。<b>只在客户端</b>
 * 调用（如 NeoForge {@code FMLClientSetupEvent}）：本包引用客户端类型，服务端加载会失败。
 *
 * <p>面板按方块 id 归属：玩家打开某方块的图编辑器时，「方块」板块列出该 id 的已注册
 * 面板行，点击打开参数调整页。同一方块 id 下标题重复抛 {@link IllegalStateException}
 * （提供方 bug，启动即炸）——多面板请让标题可区分。</p>
 *
 * <p>The registration facade for sidebar Block settings pages (the client-side face of this
 * mod's public API). <b>Client only</b> (e.g. NeoForge {@code FMLClientSetupEvent}): this
 * package references client types and cannot load on a dedicated server. Panels belong to a
 * block id: when a player opens a block's graph editor, the Block section lists the
 * registered panel rows for that id and a click opens the parameter page. A duplicate title
 * under one block id throws {@link IllegalStateException} (a provider bug, fail-fast) —
 * make multi-panel titles distinguishable.</p>
 */
public final class BlockSettingsPanels {

    private BlockSettingsPanels() {}

    /**
     * 为方块 id 登记一个设置页。/ Registers a settings page for a block id.
     *
     * @param blockId 方块注册名（{@code "modid:block"}，小写）/ the block's registry name ("modid:block", lowercase)
     * @param panel   面板声明 / the panel declaration
     */
    public static void register(String blockId, BlockSettingsPanel panel) {
        io.github.y15173334444.create_schematic_compute.client.editor.BlockSettingsPanelRegistry
            .register(blockId, panel);
    }
}
