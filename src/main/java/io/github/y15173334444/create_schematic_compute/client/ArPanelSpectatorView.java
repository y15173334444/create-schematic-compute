package io.github.y15173334444.create_schematic_compute.client;

import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import io.github.y15173334444.create_schematic_compute.client.editor.GraphEditor;
import io.github.y15173334444.create_schematic_compute.client.renderer.ArPanelContentSurface;
import io.github.y15173334444.create_schematic_compute.entity.ArPanelEntity;
import io.github.y15173334444.create_schematic_compute.graph.EvalSnapshot;
import io.github.y15173334444.create_schematic_compute.graph.GraphOp;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.Map;
import java.util.UUID;

/**
 * AR 图面板的旁观画笔（批 2）：没开交互屏的玩家看到的也是该面板绑定宿主的<b>真实图</b>。
 * The spectator painter for AR panels (batch 2): players without the interaction screen open
 * see the <b>real graph</b> of the panel's bound host too.
 *
 * <p>只读画笔使用面板追踪得到的同图副本，无需宿主区块。它不加入、不上报、不收手势或
 * 手柄输入。展开节点按图中当前值绘制只读预览，不提交草稿。</p>
 * <p>The read-only painter uses the tracked panel graph even outside host chunk range.
 * It never joins, sends presence or takes gestures or gamepad input. Expanded nodes preview
 * the current graph values without committing drafts.</p>
 */
public final class ArPanelSpectatorView implements ArPanelContentSurface.ContentPainter {

    private final ArPanelEntity panel;
    /** 只读宿主的尺寸载体（从不上屏）/ the read-only host's size carrier (never displayed). */
    private final SpectatorScreen screen = new SpectatorScreen();
    private final SpectatorHost host = new SpectatorHost();
    private final GraphEditor editor;

    public ArPanelSpectatorView(ArPanelEntity panel) {
        this.panel = panel;
        this.editor = new GraphEditor(host, screen);
        this.editor.setSpectatorView(true);
        this.host.editor = this.editor;
    }

    /** 防止实体 id 复用后仍指向旧世界。 / Discard a painter on entity-id reuse. */
    public boolean shows(ArPanelEntity entity) { return panel == entity; }

    @Override
    public void paint(GuiGraphics g, Minecraft mc, int width, int height) {
        screen.width = width;
        screen.height = height;
        host.view = ArPanelClientState.view(panel);
        if (host.view == null) {
            g.drawCenteredString(mc.font, Component.translatable(
                    "gui." + SchematicCompute.MOD_ID + ".ar_panel.graph_unloaded"),
                width / 2, height / 2 - 4, 0xFF9AA7B8);
            return;
        }
        editor.renderBg(g, -1000, -1000);
    }

    /** 尺寸载体：width/height 即逻辑画布，从不上屏、不收输入。
     *  The size carrier: width/height = the logical canvas; never displayed, never fed input. */
    private static final class SpectatorScreen extends Screen {
        SpectatorScreen() { super(Component.empty()); }
    }

    /** 旁观 Host：全部出口为空实现。 / The spectator Host: every outlet is a no-op. */
    private final class SpectatorHost implements GraphEditor.Host {
        GraphEditor editor;

        ArPanelGraph view;

        @Override public NodeGraph getGraph() { return view.getNodeGraph(); }

        @Override public void saveGraph() { /* 旁观不落盘 / spectators never save */ }
        @Override public void toggleRunning(boolean start) { /* 旁观不切运行态 / spectators never toggle */ }
        @Override public void sendOp(GraphOp op) { /* 旁观不发 op / spectators emit no ops */ }
        @Override public boolean isRunning() { return view.isRunning(); }
        @Override public Map<Integer, Boolean> getFlipflopStates() { return view.getFlipflopStates(); }
        @Override public EvalSnapshot getCachedEvalSnapshot() { return view.getCachedEvalSnapshot(); }
        @Override public Map<Integer, Boolean> peekSubStateFlipflops(int id) { return view.peekSubStateFlipflops(id); }
        @Override public Screen asScreen() { return screen; }
        @Override public net.minecraft.core.BlockPos getBlockPos() { return panel.getGraphPos(); }
        @Override public GraphEditor getEditor() { return editor; }
        @Override public UUID getPlayerUUID() { return new UUID(0L, 0L); }
        @Override public String getPlayerName() { return ""; }
    }
}
