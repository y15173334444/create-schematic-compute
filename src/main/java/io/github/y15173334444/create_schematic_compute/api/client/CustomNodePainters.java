package io.github.y15173334444.create_schematic_compute.api.client;

/**
 * 体部带画笔的注册门面（本模组公开 API 的客户端组成部分）。<b>只在客户端</b>使用：
 * 在客户端初始化期（如 NeoForge {@code FMLClientSetupEvent}）从 client-only 入口调用，
 * 不要在 common 构造期调用——本包引用了客户端类型，服务端加载会失败。
 *
 * <p><b>注册 ≠ 节点存在</b>：画笔按节点 id 登记；id 对应的 schema 由
 * {@code CustomNodes.register} 在 common 侧注册。跨模组初始化顺序不受控，因此注册时不校验
 * id 是否存在——首次真正使用时若 schema 仍缺席，本模组告警一次（带 modid + id），画笔不生效。</p>
 *
 * <p>The registration facade for body-band painters (the client-side face of this mod's
 * public API). <b>Client only</b>: call it from a client-only entry (e.g. NeoForge
 * {@code FMLClientSetupEvent}) at client setup, never from common construction — this
 * package references client types and cannot load on a dedicated server.</p>
 *
 * <p>Registration is not the node's existence: painters register by node id, while the
 * schema registers on the common side via {@code CustomNodes.register}. Cross-mod init
 * order is not controlled, so registration does not validate the id — if the schema is
 * still absent on first real use, this mod warns once (with modid + id) and the painter
 * stays inert.</p>
 */
public final class CustomNodePainters {

    private CustomNodePainters() {}

    /**
     * 为已注册（或将要注册）的自定义节点 id 登记体部带画笔。重复 id 抛
     * {@link IllegalStateException}（提供方 bug，启动即炸——与 {@code CustomNodes.register}
     * 同款纪律）。
     * <p>Register a body-band painter for a custom node id (registered already or later).
     * A duplicate id throws {@link IllegalStateException} (a provider bug, fail-fast — the
     * same discipline as {@code CustomNodes.register}).</p>
     *
     * @param nodeId  {@code "modid:node_id"} 形态的稳定 id / the stable "modid:node_id" id
     * @param painter 画笔实现 / the painter implementation
     */
    public static void register(String nodeId, CustomNodePainter painter) {
        io.github.y15173334444.create_schematic_compute.client.editor.CustomNodePainterRegistry
            .register(nodeId, painter);
    }
}
