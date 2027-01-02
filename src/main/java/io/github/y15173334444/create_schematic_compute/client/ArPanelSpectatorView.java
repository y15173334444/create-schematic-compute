package io.github.y15173334444.create_schematic_compute.client;

import io.github.y15173334444.create_schematic_compute.SchematicCompute;
import io.github.y15173334444.create_schematic_compute.client.editor.AmplifierMonitorSource;
import io.github.y15173334444.create_schematic_compute.client.editor.ArGraphPresentation;
import io.github.y15173334444.create_schematic_compute.client.editor.ArPanelBenchmarkView;
import io.github.y15173334444.create_schematic_compute.client.editor.ArPanelIdleView;
import io.github.y15173334444.create_schematic_compute.client.editor.ArTutorialPresentation;
import io.github.y15173334444.create_schematic_compute.client.editor.DisplayToolsSource;
import io.github.y15173334444.create_schematic_compute.client.editor.EditorSettingsScreen;
import io.github.y15173334444.create_schematic_compute.client.editor.GraphEditor;
import io.github.y15173334444.create_schematic_compute.client.editor.RadarSettingsSource;
import io.github.y15173334444.create_schematic_compute.client.renderer.ArPanelContentSurface;
import io.github.y15173334444.create_schematic_compute.entity.ArPanelEntity;
import io.github.y15173334444.create_schematic_compute.graph.EvalSnapshot;
import io.github.y15173334444.create_schematic_compute.graph.GraphOp;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.network.ArPanelCamera;
import io.github.y15173334444.create_schematic_compute.network.ArPanelViewPacket.Kind;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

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
    private GraphEditor editor;
    private ArGraphPresentation graph;
    private ArPanelMediaView media;
    private ArPanelBenchmarkView benchmark;
    private ArPanelIdleView idle;
    private EditorSettingsScreen.Preview settings;
    private ArPanelDevices devices;
    private ArTutorialPresentation tutorial;
    private Kind kind;
    private long epoch;
    private int owner = -1;

    public ArPanelSpectatorView(ArPanelEntity panel) {
        this.panel = panel;
        reset(null, 0, -1);
    }

    // 换人、换作用域或退出编辑时整体丢弃临时控件，不运行交互式关闭回调。
    // Drop transient widgets on handoff, scope change or exit without interactive close callbacks.
    private void reset(Kind next, long epoch, int owner) {
        this.kind = next;
        this.epoch = epoch;
        this.owner = owner;
        graph = new ArGraphPresentation();
        media = new ArPanelMediaView();
        benchmark = new ArPanelBenchmarkView();
        idle = null;
        settings = null;
        tutorial = new ArTutorialPresentation();
        devices = new ArPanelDevices(host, ignored -> {});
        this.editor = new GraphEditor(host, screen, true);
        this.editor.setSpectatorView(true);
        this.host.editor = this.editor;
    }

    /** 防止实体 id 复用后仍指向旧世界。 / Discard a painter on entity-id reuse. */
    public boolean shows(ArPanelEntity entity) { return panel == entity; }

    /** 交接中，新视角指向的子图可能还不在旧副本里，不能提前回退到主图。
     * During handoff the old copy may lack the incoming child. Do not flash the root in its place. */
    static @Nullable String waitingMessage(@Nullable ArPanelGraph graph, @Nullable ArPanelCamera camera, boolean opening) {
        if (camera == null) return "joining";
        if (graph == null) return opening ? "joining" : "graph_unloaded";
        if (opening && camera.ownerNodeId() >= 0) {
            var child = graph.getNodeGraph().findNode(camera.ownerNodeId());
            if (child == null || child.type != NodeType.ENCAPSULATION) return "joining";
        }
        return null;
    }

    @Override
    public void paint(GuiGraphics g, Minecraft mc, int width, int height) {
        screen.width = width;
        screen.height = height;
        host.view = ArPanelClientState.view(panel);
        boolean opening = mc.screen instanceof ArGraphScreen ar && ar.targets(panel);
        var lastCamera = ArPanelStreams.camera(panel);
        String status = waitingMessage(host.view, lastCamera, opening);
        if (status != null) {
            if (kind != null) reset(null, 0, -1);
            g.drawCenteredString(mc.font, Component.translatable("gui." + SchematicCompute.MOD_ID + ".ar_panel." + status),
                width / 2, height / 2 - 4, 0xFF9AA7B8);
            return;
        }
        // 等待交接时只画图，不延续前一位操作者的临时输入。
        // During handoff show just the graph, never the previous operator's drafts.
        var sample = opening ? null : ArPanelStreams.presentation(panel);
        if (sample != null && sample.active().view().width() >= 64 && sample.active().view().height() >= 48) {
            var active = sample.active();
            var camera = sample.camera();
            var view = active.view();
            boolean inSettings = view.kind() == Kind.GRAPH && active.state().contains("settings");
            boolean inIdle = !inSettings && (view.kind() == Kind.GRAPH || view.kind() == Kind.DISPLAY)
                && (active.state().contains("idle") || active.state().contains("wake"));
            if (kind != view.kind() || epoch != active.epoch() || owner != camera.ownerNodeId()
                    || inSettings != (settings != null) || inIdle != (idle != null)) {
                reset(view.kind(), active.epoch(), camera.ownerNodeId());
                if (inSettings) settings = new EditorSettingsScreen.Preview();
                if (inIdle) idle = new ArPanelIdleView();
            }
            screen.width = view.width();
            screen.height = view.height();
            restore(camera);
            if (drawActive(g, mc, width, height, active)) return;
        }
        // 只保留视角，每帧仍从共享图取最新值。 / Keep just the camera and follow live graph updates.
        if (kind != null) reset(null, 0, -1);
        screen.width = width;
        screen.height = height;
        restore(lastCamera);
        editor.renderBg(g, -1000, -1000);
    }

    private void restore(ArPanelCamera camera) {
        if (!editor.isInSubGraph()) {
            var allowance = host.view.nodeAllowance();
            editor.setNodeFilter(allowance::allows);
            editor.setCustomRosterHost(allowance.hostKey());
        }
        editor.restorePanelCamera(camera);
    }

    private boolean drawActive(GuiGraphics target, Minecraft mc, int width, int height, ArPanelViewState.Active active) {
        var view = active.view();
        var state = active.state();
        int mx = view.u() < 0 ? -1000 : Math.min(screen.width - 1, (int) (view.u() * screen.width));
        int my = view.v() < 0 ? -1000 : Math.min(screen.height - 1, (int) (view.v() * screen.height));
        GuiGraphics g = screen.width == width && screen.height == height ? target
            : new FittedGraphics(mc, target, width, height, screen.width, screen.height);
        g.enableScissor(0, 0, screen.width, screen.height);
        try {
            boolean drawn = idle == null ? drawContent(g, mc, state, mx, my)
                : idle.render(state, System.nanoTime() - active.detailsAt(), screen, mc.font, g,
                    () -> drawContent(g, mc, state, mx, my));
            if (drawn && mx >= 0 && my >= 0) ArPanelCursor.draw(g, mx, my);
            return drawn;
        } catch (RuntimeException invalid) {
            SchematicCompute.LOGGER.debug("Invalid AR presentation for panel {}", panel.getId(), invalid);
            return false;
        } finally {
            g.disableScissor();
        }
    }

    private boolean drawContent(GuiGraphics g, Minecraft mc, CompoundTag state, int mx, int my) {
        // 揭黑详情还在路上时先露出当前视角的只读图，不恢复待机前的草稿。
        // If the reveal packet is still in flight, show the current graph without pre-idle drafts.
        if (idle != null && state.contains("idle")) {
            editor.renderBg(g, -1000, -1000);
            return true;
        }
        if (settings == null && (kind == Kind.GRAPH || kind == Kind.DISPLAY))
            devices.restorePreview(state.getCompound("devices"));
        return switch (kind) {
            case GRAPH -> {
                // 教程详情 = 操作者画面的全部；教程消失即整只丢弃，回落实时图。
                // The tutorial detail IS the operator's frame. Drop it wholesale when gone — the live graph resumes.
                var tut = state.getCompound("tutorial");
                if (!tut.isEmpty()) yield tutorial.render(tut, screen, g, mc.font, screen.width, screen.height, mx, my);
                tutorial.reset();
                yield settings == null ? graph.render(state.getCompound("graph"), editor, g, mx, my)
                    : settings.render(state.getCompound("settings"), mc, g, screen.width, screen.height, mx, my);
            }
            case DISPLAY -> {
                var display = devices.display();
                var sidebar = state.getCompound("graph");
                if (display == null || !state.contains("display")
                        || sidebar.getInt("owner") != editor.ownerNodeId()) yield false;
                display.enterDisplayMode();
                graph.applyDisplay(sidebar, editor);
                display.renderPresentation(state.getCompound("display"), g, mx, my);
                yield true;
            }
            case NBS, PIXEL -> media.render(state, host.getGraph(), owner, g, screen.width, screen.height, mx, my);
            case BENCHMARK -> benchmark.render(state, editor, g, screen.width, screen.height);
        };
    }

    // 1.21.1 的 GUI 裁剪不读取 PoseStack。内容、控件裁剪和指针必须共用同一个等比变换。
    // GUI clipping in 1.21.1 ignores PoseStack. Fit content, widget clips and pointer together.
    record Fit(float scale, float left, float top) {
        static Fit of(int w, int h, int sourceWidth, int sourceHeight) {
            float scale = Math.min((float) w / sourceWidth, (float) h / sourceHeight);
            return new Fit(scale, (w - sourceWidth * scale) / 2, (h - sourceHeight * scale) / 2);
        }
        int x(int source) { return Math.round(left + scale * source); }
        int y(int source) { return Math.round(top + scale * source); }
    }

    private static final class FittedGraphics extends GuiGraphics {
        private final Fit fit;
        private final int width, height;

        FittedGraphics(Minecraft mc, GuiGraphics target, int w, int h, int width, int height) {
            super(mc, target.bufferSource());
            this.width = width;
            this.height = height;
            fit = Fit.of(w, h, width, height);
            pose().translate(fit.left, fit.top, 0);
            pose().scale(fit.scale, fit.scale, 1);
        }

        @Override public int guiWidth() { return width; }
        @Override public int guiHeight() { return height; }
        @Override public void enableScissor(int x1, int y1, int x2, int y2) {
            super.enableScissor(fit.x(x1), fit.y(y1), fit.x(x2), fit.y(y2));
        }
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

        @Override public String blockId() { return view == null ? null : view.blockId(); }
        @Override public boolean supportsRadarSettings() { return radarSettingsSource() != null; }
        @Override public RadarSettingsSource radarSettingsSource() { return devices.radar(); }
        @Override public boolean supportsAmplifierMonitor() { return amplifierMonitorSource() != null; }
        @Override public AmplifierMonitorSource amplifierMonitorSource() { return devices.amplifier(); }
        @Override public boolean supportsDisplayTools() { return displayToolsSource() != null; }
        @Override public DisplayToolsSource displayToolsSource() { return devices.tools(); }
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
        @Override public boolean usesTempView() { return false; }
        @Override public GraphEditor getEditor() { return editor; }
        @Override public UUID getPlayerUUID() { return new UUID(0L, 0L); }
        @Override public String getPlayerName() { return ""; }
    }
}
