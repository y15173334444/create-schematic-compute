package io.github.y15173334444.create_schematic_compute.client;

import io.github.y15173334444.create_schematic_compute.client.renderer.ArPanelContentSurface;
import io.github.y15173334444.create_schematic_compute.graph.NodeAllowance;
import io.github.y15173334444.create_schematic_compute.graph.NodeCategory;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.network.ArPanelCamera;
import io.github.y15173334444.create_schematic_compute.network.ArPanelGraphSnapshot;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

/** 按包到达顺序驱动画笔，期间不推进游戏刻。 / Paint in packet arrival order, without a game tick. */
class ArPanelOpeningTest {
    private static final int ID = 107;
    private static final ArPanelCamera SAVED = new ArPanelCamera(-1, 203, -81, 0.625f);
    private static final ArPanelContentSurface.ContentPainter PREVIEW = (g, mc, w, h) -> {};

    @BeforeAll static void bootstrap() throws Exception { NbsEditorOutletFunnelTest.bootstrapHeadlessGui(); }
    @AfterEach void cleanup() { ArPanelContentSurface.releaseAll(null); }

    // 只替代实体查表和最终的 GPU 绘制，记录真正送到画布的视角。
    // Substitute the entity lookup and final GPU draw. Capture the actual camera reaching the canvas.
    private static final class Panel extends ArGraphScreen {
        ArPanelCamera received, drawn;
        Panel() { super(BlockPos.ZERO, ID, UUID.randomUUID(), null); }
        @Override ArPanelCamera openingCamera() { return received; }
        @Override protected void renderGraphCanvas(GuiGraphics g, int x, int y, float pt) {
            drawn = new ArPanelCamera(editor.ownerNodeId(), editor.camX, editor.camY, editor.zoom);
        }

        void receive(ArPanelCamera camera) {
            received = camera;
            restoreCamera();
        }

        void paint() throws ReflectiveOperationException {
            var select = ArPanelContentSurface.class.getDeclaredMethod("painterFor", int.class, boolean.class, Function.class);
            select.setAccessible(true);
            var painter = (ArPanelContentSurface.ContentPainter) select.invoke(null, ID, true,
                (Function<Integer, ArPanelContentSurface.ContentPainter>) ignored -> PREVIEW);
            drawn = null;
            // Alt 让真实离屏画笔跳过无头环境没有的窗口与鼠标射线。
            // Holding Alt bypasses the absent window and mouse ray in this headless test.
            handleKeyPressed(GLFW.GLFW_KEY_LEFT_ALT, 0, 0);
            var mc = Minecraft.getInstance();
            painter.paint(null, mc, 640, 384);
        }
    }

    private static ArPanelGraph graph() {
        var view = new ArPanelGraph(BlockPos.ZERO);
        var root = new NodeGraph();
        root.addNode(NodeType.ENCAPSULATION, 0, 0);
        assertTrue(view.install(new ArPanelGraphSnapshot(root, false, "csc:blueprint",
            NodeAllowance.of("csc:blueprint", Set.of(NodeCategory.VALUES)), Map.of(), Map.of()), false));
        return view;
    }

    @Test
    void graphFirstKeepsPreviewThenRestoresBeforeTheNextTick() throws Exception {
        var panel = new Panel();
        panel.confirm(graph());
        assertTrue(panel.hasConfirmedGraph());
        assertFalse(panel.readyForEditing());
        assertNull(panel.currentCamera());
        for (int frame = 0; frame < 3; frame++) {
            panel.paint();
            assertNull(panel.drawn);
        }
        panel.receive(SAVED);
        assertTrue(panel.readyForEditing());
        panel.paint();
        assertEquals(SAVED, panel.drawn);
    }

    @Test
    void cameraFirstWaitsForTheGraphAndOpensInItsChildImmediately() throws Exception {
        var panel = new Panel();
        var graph = graph();
        var child = new ArPanelCamera(graph.getNodeGraph().nodes.getFirst().id, -100, 256, 1.375f);
        panel.receive(child);
        assertFalse(panel.readyForEditing());
        panel.paint();
        assertNull(panel.drawn);
        panel.confirm(graph);
        panel.paint();
        assertEquals(child, panel.drawn);
    }

    @Test
    void spectatorWaitsForAnActualCameraAndHandoffNeverFallsBackToTheWrongScope() {
        var graph = graph();
        assertEquals("joining", ArPanelSpectatorView.waitingMessage(graph, null, false));
        assertNull(ArPanelSpectatorView.waitingMessage(graph, ArPanelCamera.DEFAULT, false));
        assertNull(ArPanelSpectatorView.waitingMessage(graph, SAVED, true));
        assertEquals("joining", ArPanelSpectatorView.waitingMessage(null, SAVED, true));
        assertEquals("graph_unloaded", ArPanelSpectatorView.waitingMessage(null, SAVED, false));
        var child = new ArPanelCamera(graph.getNodeGraph().nextNodeId, 123, 45, .5f);
        assertEquals("joining", ArPanelSpectatorView.waitingMessage(graph, child, true));
        graph.getNodeGraph().addNode(NodeType.ENCAPSULATION, 0, 0);
        assertNull(ArPanelSpectatorView.waitingMessage(graph, child, true));
    }

    @Test
    void anExplicitDefaultIsValidAndLaterUpdatesDoNotUndoLocalPanning() throws Exception {
        var panel = new Panel();
        panel.confirm(graph());
        panel.receive(ArPanelCamera.DEFAULT);
        panel.paint();
        assertEquals(ArPanelCamera.DEFAULT, panel.drawn);
        panel.getEditor().restorePanelCamera(SAVED);
        panel.receive(ArPanelCamera.DEFAULT);
        panel.confirm(graph());
        panel.paint();
        assertEquals(SAVED, panel.drawn);
    }
}
