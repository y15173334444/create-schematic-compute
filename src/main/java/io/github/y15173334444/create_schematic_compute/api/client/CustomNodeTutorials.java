package io.github.y15173334444.create_schematic_compute.api.client;

import io.github.y15173334444.create_schematic_compute.api.CustomNodeType;

/**
 * 附属节点教程的客户端入口。仅从客户端初始化事件（例如 {@code FMLClientSetupEvent}）
 * 调用，当前模组 ID 必须与节点命名空间一致。先在公共侧注册节点。注册教程不会改变任何宿主的准入名单。
 * <p>Client-only entry point for addon lessons. Register the common schema first, then call
 * at client setup (e.g. {@code FMLClientSetupEvent}). The active mod ID must match the node
 * namespace. Lessons never grant host admission.</p>
 */
public final class CustomNodeTutorials {
    private CustomNodeTutorials() {}

    /**
     * 为自己的一个自定义节点注册一课。有接线练习时，演示结束的完整接线必须有
     * {@link NodeTutorial.Feedback#CORRECT} 反馈。失败不会占用注册位置。
     * <p>Register one tutorial for your custom node. With wiring practice enabled the demonstrated
     * wiring must be a CORRECT scene. Failed validation leaves the slot available.</p>
     * @param owner 传给 {@code CustomNodes.register} 的同一实例 / the same instance supplied to common registration
     * @param tutorial 教程脚本 / lesson script
     * @throws IllegalArgumentException 节点归属、示例或目标无效 / invalid owner, example or goal
     * @throws IllegalStateException 节点已有教程 / the node already has a tutorial
     */
    public static void register(CustomNodeType owner, NodeTutorial tutorial) {
        io.github.y15173334444.create_schematic_compute.client.editor.TutorialRegistry.register(owner, tutorial);
    }
}
