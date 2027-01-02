package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.ScopedNode;
import net.minecraft.client.gui.GuiGraphics;

/**
 * 普通显示器与 AR 面板共用布局操作和输入路由。几何、HUD 设置由各自的宿主提供。
 * Regular monitors and AR panels share layout controls and input. Each host supplies geometry and HUD settings.
 */
public abstract class MonitorDisplayTools implements DisplayToolsSource, GraphEditor.CanvasInput {
    private final MonitorDisplayEditor displayEditor;

    protected MonitorDisplayTools(MonitorDisplayEditor displayEditor) {
        this.displayEditor = displayEditor;
    }

    @Override public void previewScreenSize(float width, float length) {
        displayEditor.setScreenPreview(width, length);
    }

    // ── 模式与图层：状态与拖拽都归显示编辑器，这里只转发。
    // Mode and layers: the display editor owns the state and the drags; these only forward.

    @Override public boolean displayModeActive() { return displayEditor.active(); }

    @Override public void enterDisplayMode() { displayEditor.enterDisplayMode(); }

    @Override public void leaveDisplayMode() { displayEditor.leaveDisplayMode(); }

    @Override public int layerCount() { return displayEditor.layerCount(); }

    @Override public void renderLayers(GuiGraphics g, int x, int y, int width, int height,
                                       double mx, double my) {
        displayEditor.renderLayers(g, x, y, width, height, mx, my);
    }

    @Override public boolean layersClick(double mx, double my, int button) {
        return displayEditor.layersClick(mx, my, button);
    }

    @Override public boolean layersDrag(double my) { return displayEditor.layersDrag(my); }

    @Override public boolean layersRelease() { return displayEditor.layersRelease(); }

    @Override public void layersScroll(double dy) { displayEditor.layersScroll(dy); }

    @Override public boolean cancelLayerDrag() { return displayEditor.cancelLayerDrag(); }

    @Override public ScopedNode selectedLayer() { return displayEditor.liveSelected(); }

    @Override public int selectedLayerOwner() { return displayEditor.selectedLayerOwner(); }

    @Override public boolean layerLocked(int owner, int nodeId) { return displayEditor.layerLocked(owner, nodeId); }

    @Override public float layerScale(int owner, int nodeId) { return displayEditor.layerScale(owner, nodeId); }

    @Override public float layerRotation(int owner, int nodeId) { return displayEditor.layerRotation(owner, nodeId); }

    @Override public void setLayerScaleRotation(ScopedNode target, Float scale, Float rotation, boolean ship) {
        displayEditor.setLayerScaleRotation(target, scale, rotation, ship);
    }

    @Override public boolean click(double mx, double my, int button) {
        return displayEditor.handleClick(mx, my, button);
    }

    @Override public boolean key(int key, int scanCode, int modifiers) {
        return displayEditor.handleCanvasKey(key, scanCode, modifiers);
    }

    @Override public boolean charTyped(char ch, int modifiers) {
        return displayEditor.handleCanvasChar(ch, modifiers);
    }
}
