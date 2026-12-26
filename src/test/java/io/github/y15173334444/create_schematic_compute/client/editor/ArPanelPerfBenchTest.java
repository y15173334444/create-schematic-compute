package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.GraphOp;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.network.GraphEditAckPacket;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** 离屏帧接线与真实编辑器的临时图隔离。 / Offscreen frame wiring and scratch-graph isolation in the real editor. */
class ArPanelPerfBenchTest {
    private static final Path CLIENT = Path.of("src/main/java/io/github/y15173334444/create_schematic_compute/client");

    // 和 PerfBenchmarkWiringTest 一样，GUI 帧入口用源码检查，图操作直接执行。
    // As in PerfBenchmarkWiringTest, inspect GUI entry points in source and exercise graph operations directly.
    private static String screen() throws IOException {
        return Files.readString(CLIENT.resolve("ArGraphScreen.java"))
            .replaceAll("(?s)/\\*.*?\\*/|//[^\\n]*", "");
    }

    private static String body(String source, String signature) {
        int start = source.indexOf(signature);
        assertTrue(start >= 0, signature);
        int brace = source.indexOf('{', start);
        return source.substring(brace + 1, source.indexOf("\n    }", brace)).strip();
    }

    private static void before(String method, String first, String second) {
        int a = method.indexOf(first);
        assertTrue(a >= 0 && method.indexOf(second) > a, first + " must precede " + second);
    }

    @Test
    void onlyConfirmedSurfacePaintsDriveTheFullFrame() throws IOException {
        String ar = screen();
        String paint = body(ar, "void paintEditorToSurface(");
        before(paint, "if (!readyForEditing())", "super.render(");
        assertEquals(paint.indexOf("super.render("), paint.lastIndexOf("super.render("));
        assertFalse(paint.contains("renderGraphCanvas("), "no extra unmeasured pass");
        assertTrue(body(ar, "void renderBackground(").isEmpty(), "world blur would rebind the main target");
        // 透明屏只画本机光标，编辑和跑分仍由离屏画笔独占。
        // Only the local cursor draws on the transparent screen. The surface owns all editor and benchmark frames.
        String foreground = body(ar, "void render(");
        assertTrue(foreground.contains("cursor.drawLocal("));
        assertFalse(foreground.contains(".render(") || foreground.contains("paintEditorToSurface(")
            || foreground.contains("renderGraphCanvas(") || foreground.contains("editorPainter"),
            "the transparent screen must not advance another frame");
        assertFalse(paint.contains("cursor.drawLocal("), "the local arrow must not be projected a second time");
    }

    @Test
    void keepTheSessionUntilRestoreAndReleaseTheStartClick() throws IOException {
        String ar = screen();
        before(body(ar, "void tick("), "!isPerfTestRunning()", "joinSession();");
        String base = Files.readString(CLIENT.resolve("editor/AbstractGraphScreen.java"));
        before(body(base, "void requestClose("), "cancelPerfTestIfRunning();", "preClose();");
        before(body(base, "void requestClose("), "preClose();", "finishClose();");
        before(body(ar, "void finishClose("), "view.getPendingLocalOps()", "super.finishClose();");
        before(body(ar, "void removed("), "cancelPerfTestIfRunning();", "view.getPendingLocalOps()");
        String click = body(ar, "boolean handleMouseClicked(");
        before(click, "super.handleMouseClicked(", "canvasButtons.clear();");
        before(click, "canvasButtons.clear();", "canvasButtons.isEmpty()");
    }

    @Test
    void lateAckRemoteEditAndFullSyncStayOnTheSessionGraph() {
        class Host implements GraphEditor.Host {
            NodeGraph graph = new NodeGraph();
            final GraphEditor editor = new GraphEditor(this, null);
            @Override public NodeGraph getGraph() { return graph; }
            @Override public GraphEditor getEditor() { return editor; }
            @Override public Screen asScreen() { return null; }
            @Override public void saveGraph() {}
            @Override public boolean isRunning() { return false; }
            @Override public void toggleRunning(boolean start) {}
        }
        var host = new Host();
        var node = host.graph.addNode(NodeType.T_FLIPFLOP, 0, 0);
        var actor = UUID.randomUUID();
        host.editor.sendOp(GraphOp.addNodeRequest(BlockPos.ZERO, -1, node.id, node.type, 0, 0, actor));
        var scratch = GraphPerfScene.build(2);
        var first = scratch.findNode(node.id);
        assertNotNull(first, "the scene deliberately reuses the session node id");
        host.editor.setPerfTestGraph(scratch);
        host.handleAck(new GraphEditAckPacket(BlockPos.ZERO, node.id, 9, 1L));
        assertSame(node, host.graph.findNode(9));
        assertSame(first, scratch.findNode(1));
        host.editor.onRemoteOp(GraphOp.toggleCurState(BlockPos.ZERO, -1, 9, actor));
        assertEquals(1f, node.params[1]);

        // 测试中同步整图，结束时必须露出最新版。 / A full sync during a run must be visible after restore.
        host.graph = new NodeGraph();
        host.onGraphReplaced();
        assertSame(scratch, host.editor.getGraph());
        host.editor.setPerfTestGraph(null);
        assertSame(host.graph, host.editor.getGraph());
    }
}
