package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.network.ArPanelCamera;
import io.netty.buffer.Unpooled;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** 同一张图上的多个面板各自保留视角。 / Multiple panels keep independent cameras on one graph. */
class ArPanelCameraTest {
    private static final class Host implements GraphEditor.Host {
        NodeGraph graph = new NodeGraph();
        boolean fullscreen;
        @Override public boolean usesTempView() { return fullscreen; }
        @Override public BlockPos getBlockPos() { return new BlockPos(319, 58, -70203); }
        @Override public NodeGraph getGraph() { return graph; }
        @Override public void saveGraph() { fail("camera changes must not save the graph"); }
        @Override public void toggleRunning(boolean start) { fail("camera changes must not toggle evaluation"); }
        @Override public boolean isRunning() { return false; }
        @Override public Screen asScreen() { return null; }
    }

    private static ArPanelCamera camera(GraphEditor editor) {
        return new ArPanelCamera(editor.ownerNodeId(), editor.camX, editor.camY, editor.zoom);
    }

    @Test
    void wireRangeMatchesEditorAndRoundTripsWithoutQuantization() {
        var buffer = Unpooled.buffer();
        try {
            var child = new ArPanelCamera(4021, -303.25f, 578.75f, 0.7654f);
            ArPanelCamera.DEFAULT.write(buffer);
            child.write(buffer);
            assertEquals(ArPanelCamera.DEFAULT, ArPanelCamera.read(buffer));
            assertEquals(child, ArPanelCamera.read(buffer));
            assertFalse(buffer.isReadable());
        } finally {
            buffer.release();
        }
        assertTrue(ArPanelCamera.DEFAULT.valid());
        assertTrue(new ArPanelCamera(1, 0, 0, ScreenTransform.MIN_ZOOM).valid());
        assertTrue(new ArPanelCamera(1, 0, 0, ScreenTransform.MAX_ZOOM).valid());
        assertFalse(new ArPanelCamera(1, 0, 0, Math.nextDown(ScreenTransform.MIN_ZOOM)).valid());
        assertFalse(new ArPanelCamera(1, 0, 0, Math.nextUp(ScreenTransform.MAX_ZOOM)).valid());
        assertFalse(new ArPanelCamera(-2, 0, 0, 1).valid());
        for (float value : new float[]{Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.MAX_VALUE}) {
            assertFalse(new ArPanelCamera(-1, value, 0, 1).valid());
            assertFalse(new ArPanelCamera(-1, 0, value, 1).valid());
            assertFalse(new ArPanelCamera(-1, 0, 0, value).valid());
        }
    }

    @Test
    void panelDoesNotReadOrReplaceTheFullscreenBookmark() {
        var host = new Host();
        var local = new ArPanelCamera(-1, 35, -12, 1.75f);
        try {
            host.fullscreen = true;
            var fullscreen = new GraphEditor(host, null);
            fullscreen.restorePanelCamera(local);
            fullscreen.onClose();

            host.fullscreen = false;
            var panel = new GraphEditor(host, null);
            assertEquals(ArPanelCamera.DEFAULT, camera(panel));
            panel.restorePanelCamera(new ArPanelCamera(-1, -120, 411, 0.4f));
            panel.onClose();

            host.fullscreen = true;
            assertEquals(local, camera(new GraphEditor(host, null)));
        } finally {
            GraphEditor.clearTempView();
        }
    }

    @Test
    void spectatorFollowsLiveChildWithoutWritingAnEmptySubgraphOrMovingAnotherPanel() {
        var host = new Host();
        var owner = host.graph.addNode(NodeType.ENCAPSULATION, 0, 0);
        var spectator = new GraphEditor(host, null);
        spectator.setSpectatorView(true);
        var otherPanel = new GraphEditor(host, null);
        var root = new ArPanelCamera(-1, 24, -17, 1.5f);
        var child = new ArPanelCamera(owner.id, -42, 103, 0.5f);
        otherPanel.restorePanelCamera(root);
        spectator.restorePanelCamera(child);
        assertEquals(child, camera(spectator));
        assertTrue(spectator.getGraph().nodes.isEmpty());
        assertNull(owner.subGraph);
        assertSame(host.graph, otherPanel.getGraph());
        assertEquals(root, camera(otherPanel));

        owner.subGraph = new NodeGraph();
        var node = owner.subGraph.addNode(NodeType.CONST, 1, 2);
        spectator.restorePanelCamera(child);
        assertSame(node, spectator.getGraph().findNode(node.id));
        node.params[0] = 23;
        assertEquals(23f, spectator.getGraph().findNode(node.id).params[0]);

        // 整图替换复用 id，随后新图又删除封装。 / Same id on a replaced graph, followed by deletion.
        host.graph = new NodeGraph();
        var replacement = host.graph.addNode(NodeType.ENCAPSULATION, 0, 0);
        replacement.subGraph = new NodeGraph();
        spectator.restorePanelCamera(child);
        assertSame(replacement.subGraph, spectator.getGraph());
        assertEquals(child, camera(spectator));
        host.graph.removeNode(replacement.id);
        spectator.restorePanelCamera(child);
        assertSame(host.graph, spectator.getGraph());
        assertEquals(ArPanelCamera.DEFAULT, camera(spectator));
    }

    @Test
    void takeoverRestoresOncePerScopeAndCancelsAnOlderTransition() {
        var host = new Host();
        var owner = host.graph.addNode(NodeType.ENCAPSULATION, 0, 0);
        var editor = new GraphEditor(host, null);
        var root = new ArPanelCamera(-1, 75, -18, 1.25f);
        var child = new ArPanelCamera(owner.id, 420, 130, 0.375f);
        editor.restorePanelCamera(root);
        editor.viewBookmarks.startTransition(80, 60, 2);
        editor.restorePanelCamera(child);
        editor.viewBookmarks.advanceCameraTransition();
        assertEquals(child, camera(editor));
        assertNotNull(owner.subGraph, "the new editor can add nodes to an empty child");
        editor.restorePanelCamera(child);
        editor.exitSubGraph();
        assertEquals(root, camera(editor), "a repeated camera must not push a second scope");

        var plain = host.graph.addNode(NodeType.CONST, 5, 5);
        editor.restorePanelCamera(new ArPanelCamera(plain.id, 99, -99, 1));
        assertEquals(ArPanelCamera.DEFAULT, camera(editor));
        assertNull(plain.subGraph);
    }
}
