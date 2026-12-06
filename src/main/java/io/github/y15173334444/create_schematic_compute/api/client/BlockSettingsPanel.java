package io.github.y15173334444.create_schematic_compute.api.client;

/**
 * 侧栏「方块」设置页的声明（本模组公开 API 的客户端组成部分）：一个附属面板 = 一个
 * 侧栏入口行 + 一个可滚动的参数调整页。页面只对**当前打开编辑器所处方块**的注册面板
 * 可见（按方块 id 匹配），行显示 {@link #title()}，点击打开。
 *
 * <p><b>客户端专用</b>：本包引用客户端类型，只能在客户端初始化期注册（见
 * {@link BlockSettingsPanels#register}）；服务端不得加载。控件值归附属所有，引擎不做
 * 持久化与同步（见 {@link BlockSettingsUi}）。</p>
 *
 * <p>A sidebar Block settings page declaration (the client-side face of this mod's public
 * API): one addon panel = one entry row in the Block section + one scrollable parameter
 * adjustment page. Panels show only for the block the open editor sits on (matched by block
 * id); the row shows {@link #title()} and opens the page. Client-only: this package
 * references client types and registers at client setup only (see
 * {@link BlockSettingsPanels#register}); a dedicated server must never load it. Values
 * belong to the addon — the engine neither persists nor syncs them (see
 * {@link BlockSettingsUi}).</p>
 */
public interface BlockSettingsPanel {

    /** 入口行与页标题（同一方块 id 下唯一）。/ The entry-row and page title (unique per block id).
     *  @return 标题 / the title */
    String title();

    /** 构建控件树；页面打开、尺寸变化与滚动时都会重调（闭包应捕获附属状态）。
     *  Builds the control tree; re-invoked on open, size change and scroll (closures should
     *  capture the addon's state).
     *  @param context 宿主方块上下文（坐标 + 客户端方块实体）/ the host block context
     *                 (position + client block entity)
     *  @param ui 控件声明面 / the control declaration face */
    void build(BlockSettingsContext context, BlockSettingsUi ui);
}
