package io.github.y15173334444.create_schematic_compute.client;

import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import io.github.y15173334444.create_schematic_compute.blocks.GraphBlockEntity;
import io.github.y15173334444.create_schematic_compute.blocks.GraphBlockEntities;
import io.github.y15173334444.create_schematic_compute.client.editor.GraphEditor;
import io.github.y15173334444.create_schematic_compute.client.editor.HostGraphView;
import io.github.y15173334444.create_schematic_compute.client.renderer.ArPanelContentSurface;
import io.github.y15173334444.create_schematic_compute.graph.EditSessionTargets;
import io.github.y15173334444.create_schematic_compute.graph.EvalSnapshot;
import io.github.y15173334444.create_schematic_compute.graph.GraphOp;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

import java.util.Map;
import java.util.UUID;

/**
 * AR 图面板的旁观画笔（批 2）：没开交互屏的玩家看到的也是该面板绑定宿主的<b>真实图</b>。
 * The spectator painter for AR panels (batch 2): players without the interaction screen open
 * see the <b>real graph</b> of the panel's bound host too.
 *
 * <p>走只读路径：自有宿主 / 三方宿主的解析与 {@link ArGraphScreen} 同源，直接读客户端 BE 的图
 * （远端编辑经 op 只读中继落到 BE，见 {@code ArPanelOpRelay}）；编辑器标为
 * {@link GraphEditor#setSpectatorView} 只读视图——不发 presence 心跳、不消费手势 / 手柄输入，
 * Host 的 {@code sendOp / saveGraph / toggleRunning} 全是空实现。从不 JOIN、从不 tick、从不接收
 * 鼠标键盘（它不是当前 Screen）。</p>
 * <p>Read-only by construction: own / third-party host resolution matches {@link ArGraphScreen}
 * and reads the client BE's graph directly (remote edits land on the BE through the read-only op
 * relay, see {@code ArPanelOpRelay}); the editor is flagged
 * {@link GraphEditor#setSpectatorView} read-only — no presence heartbeat, no gesture / gamepad
 * input consumed — and the Host's {@code sendOp / saveGraph / toggleRunning} are no-ops. It never
 * JOINs, never ticks and never receives mouse or keyboard input (it is not the current Screen).</p>
 */
public final class ArPanelSpectatorView implements ArPanelContentSurface.ContentPainter {

    private final BlockPos graphPos;
    /** 只读宿主的尺寸载体（从不上屏）/ the read-only host's size carrier (never displayed). */
    private final SpectatorScreen screen = new SpectatorScreen();
    private final SpectatorHost host = new SpectatorHost();
    private final GraphEditor editor;

    public ArPanelSpectatorView(BlockPos graphPos) {
        this.graphPos = graphPos;
        this.editor = new GraphEditor(host, screen);
        this.editor.setSpectatorView(true);
        this.host.editor = this.editor;
    }

    @Override
    public void paint(GuiGraphics g, Minecraft mc, int width, int height) {
        screen.width = width;
        screen.height = height;
        if (!host.resolvable()) {
            // 图宿主的区块没加载：只给一行提示（内容面已清屏）
            // The graph host's chunk is not loaded: a one-line hint (the surface is cleared).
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

        private GraphBlockEntity own() {
            var level = Minecraft.getInstance().level;
            return level == null ? null : GraphBlockEntities.resolve(level.getBlockEntity(graphPos));
        }

        private HostGraphView third() {
            var level = Minecraft.getInstance().level;
            return level != null
                && EditSessionTargets.resolve(level.getBlockEntity(graphPos)) instanceof HostGraphView v
                ? v : null;
        }

        boolean resolvable() { return own() != null || third() != null; }

        @Override public NodeGraph getGraph() {
            var own = own();
            if (own != null) return own.getNodeGraph();
            var third = third();
            return third != null ? third.getNodeGraph() : new NodeGraph();
        }

        @Override public void saveGraph() { /* 旁观不落盘 / spectators never save */ }
        @Override public void toggleRunning(boolean start) { /* 旁观不切运行态 / spectators never toggle */ }
        @Override public void sendOp(GraphOp op) { /* 旁观不发 op / spectators emit no ops */ }
        @Override public void onRemoteOp(GraphOp op) { /* op 由 BE 分支直接应用 / ops apply on the BE branch */ }

        @Override public boolean isRunning() {
            var own = own();
            if (own != null) return own.isRunning();
            var third = third();
            return third != null && third.isRunning();
        }

        @Override public Map<Integer, Boolean> getFlipflopStates() {
            var own = own();
            if (own != null) return own.getFlipflopStates();
            var third = third();
            return third != null ? third.getFlipflopStates() : null;
        }

        @Override public EvalSnapshot getCachedEvalSnapshot() {
            var own = own();
            if (own != null) return own.getCachedEvalSnapshot();
            var third = third();
            return third != null ? third.getCachedEvalSnapshot() : null;
        }

        @Override public Map<Integer, Boolean> peekSubStateFlipflops(int encapNodeId) {
            var own = own();
            if (own != null) return own.peekSubStateFlipflops(encapNodeId);
            var third = third();
            return third != null ? third.peekSubStateFlipflops(encapNodeId) : null;
        }

        @Override public Screen asScreen() { return screen; }
        @Override public BlockPos getBlockPos() { return graphPos; }
        @Override public GraphEditor getEditor() { return editor; }
        @Override public UUID getPlayerUUID() { return new UUID(0L, 0L); }
        @Override public String getPlayerName() { return ""; }

        @Override public String blockId() {
            var level = Minecraft.getInstance().level;
            return level == null ? null
                : net.minecraft.core.registries.BuiltInRegistries.BLOCK
                    .getKey(level.getBlockState(graphPos).getBlock()).toString();
        }
    }
}
