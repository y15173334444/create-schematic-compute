package io.github.y15173334444.create_schematic_compute.client.editor;

/**
 * 设置界面 tab 视图的宿主接口：几何、控件与少量跨 tab 状态（自 {@link EditorSettingsScreen} 抽出）。
 * Host surface for the settings-screen tab views: geometry, widgets and the few cross-tab bits
 * of state. Extracted from {@link EditorSettingsScreen} (docs/gui-decomposition-plan.md step 3).
 *
 * <p>之所以是**独立顶层接口**而不是嵌套接口：实现方正是 {@link EditorSettingsScreen} 自己，
 * 嵌套写法会构成循环继承（javac: cyclic inheritance）。
 * It is a top-level interface rather than a nested one because the implementor IS
 * {@link EditorSettingsScreen}; a nested declaration is a cyclic inheritance error.</p>
 */
interface EditorSettingsHost {
        int w();
        int h();
        net.minecraft.client.gui.Font font();
        boolean expanded();
        void setExpanded(boolean v);
        int slide();
        void collapseExpanded();
        /** 内容区起始 y（渲染与命中共用）。 */
        int cy();
}
