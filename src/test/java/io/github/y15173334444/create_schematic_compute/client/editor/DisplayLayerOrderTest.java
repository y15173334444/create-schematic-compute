package io.github.y15173334444.create_schematic_compute.client.editor;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.ArrayList;
import java.util.UUID;
import java.util.Map;
import io.github.y15173334444.create_schematic_compute.graph.*;
import net.minecraft.core.BlockPos;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 图层 Z 序的方向锚：画布按 layerIndex 升序从后往前画（最后画的最前，与世界 / HUD 渲染同序），
 * 图层列表按同一语义降序排（上方 = 更高 = 最前）。此前画布用了降序、与列表反向，导致
 * 「列表上方的元素在画布里反而被盖住」。
 * <p>Direction anchors for the layer Z-order: the canvas draws in ascending layerIndex
 * (back to front, the last drawn being the front-most — the same order as the world and HUD
 * renderers), and the layer list sorts descending on the same semantics (top row = higher =
 * front-most). The canvas used to sort descending, opposite to the list, so the top row was
 * covered by lower rows on the display.</p>
 */
class DisplayLayerOrderTest {

    private static final String BASE = "src/main/java/io/github/y15173334444/create_schematic_compute/";

    private static final class Monitor implements MonitorDisplayEditor.Host, MonitorBeView {
        final NodeGraph graph = new NodeGraph();
        final List<GraphOp> ops = new ArrayList<>();
        final MonitorDisplayEditor editor = new MonitorDisplayEditor(this);
        EvalSnapshot snapshot = EvalSnapshot.EMPTY;

        @Override public MonitorBeView be() { return this; }
        @Override public GraphEditor editor() { return null; }
        @Override public void sendOp(GraphOp op) { ops.add(op); }
        @Override public UUID playerUUID() { return new UUID(0, 1); }
        @Override public int screenWidth() { return 320; }
        @Override public int screenHeight() { return 240; }
        @Override public BlockPos blockPos() { return BlockPos.ZERO; }
        @Override public BlockPos getBlockPos() { return blockPos(); }
        @Override public NodeGraph getNodeGraph() { return graph; }
        @Override public EvalSnapshot getCachedEvalSnapshot() { return snapshot; }
        @Override public boolean isHudMode() { return true; }
        @Override public boolean isRunning() { return true; }
        @Override public float getScreenWidth() { return 2; }
        @Override public float getScreenLength() { return 2; }
        @Override public float getScreenX() { return 0; }
        @Override public float getScreenY() { return 0; }
        @Override public float getScreenZ() { return 0; }
        @Override public float getScreenRoll() { return 0; }
        @Override public float getScreenPitch() { return 0; }
        @Override public float getScreenYaw() { return 0; }
        @Override public float getVirtualImageScale() { return 1; }

        GraphNode owner() {
            var parent = graph.addNode(NodeType.ENCAPSULATION, 0, 0);
            parent.subGraph = new NodeGraph();
            return parent;
        }
    }

    @Test
    @DisplayName("画布按层号升序，同层保留主图与封装存储顺序，面板精确反序")
    void layerListPutsTheFrontOnTop() {
        var host = new Monitor();
        var root = host.graph.addNode(NodeType.IMAGE, 0, 0);
        var a = host.owner();
        var b = host.owner();
        var first = a.subGraph.addNode(NodeType.HUD_PITCH_LADDER, 0, 0);
        var second = b.subGraph.addNode(NodeType.TEXT, 0, 0);
        assertEquals(root.id, first.id);
        assertEquals(first.id, second.id);
        var ed = host.editor;
        var order = ed.drawOrder();
        assertEquals(List.of(new ScopedNode(-1, root), new ScopedNode(a.id, first), new ScopedNode(b.id, second)), order);
        assertEquals(order.reversed(), ed.layers().getDisplayLayers());
        assertSame(order, ed.drawOrder());
        int originalGen = host.graph.graphGeneration;
        first.layerIndex = -2;
        a.subGraph.bumpGeneration();
        assertEquals(originalGen, host.graph.graphGeneration);
        assertSame(first, ed.drawOrder().getFirst().node());
        assertSame(first, ed.layers().getDisplayLayers().getLast().node());
        assertEquals(3, ed.layerCount());
    }

    @Test
    void reorderTargetsOnlyChangedLayersInTheirOwnScopes() {
        var host = new Monitor();
        var root = host.graph.addNode(NodeType.IMAGE, 0, 0);
        var a = host.owner();
        var b = host.owner();
        var first = a.subGraph.addNode(NodeType.DATA, 0, 0);
        var second = b.subGraph.addNode(NodeType.TEXT, 0, 0);
        host.editor.layers().reorder(new ScopedNode(a.id, first), 0);
        assertEquals(1, root.layerIndex);
        assertEquals(3, first.layerIndex);
        assertEquals(2, second.layerIndex);
        assertEquals(List.of(a.id, b.id), host.ops.stream().map(GraphOp::ownerNodeId).toList());
        assertTrue(host.ops.stream().allMatch(op -> op.type() == OpType.SET_LAYER_INDEX && op.targetNodeId() == root.id));
        assertSame(first, host.editor.drawOrder().getLast().node());
    }

    @Test
    void scopedSelectionSurvivesChildReplacementAndNeverFallsBackToRoot() {
        var host = new Monitor();
        var root = host.graph.addNode(NodeType.IMAGE, 0, 0);
        var owner = host.owner();
        var child = owner.subGraph.addNode(NodeType.IMAGE, 0, 0);
        var ed = host.editor;
        ed.selectedDisplayNode = new ScopedNode(owner.id, child);
        var before = ed.drawOrder();
        owner.subGraph = new NodeGraph();
        var live = owner.subGraph.addNode(NodeType.IMAGE, 0, 0);
        assertNotSame(before, ed.drawOrder());
        assertSame(live, ed.liveSelected().node());
        assertEquals(owner.id, ed.capturePresentation().getInt("owner"));
        ed.setLayerScaleRotation(new ScopedNode(owner.id, live), 2f, 45f, true);
        assertEquals(1f, root.displayScale);
        assertEquals(1f, child.displayScale);
        assertEquals(2f, live.displayScale);
        assertEquals(45f, live.displayRotation);
        assertEquals(owner.id, host.ops.getFirst().ownerNodeId());
        assertEquals(OpType.SET_DISPLAY_LAYOUT, host.ops.getFirst().type());
        host.graph.removeNode(owner.id);
        assertEquals(-1, ed.selectedLayerId());
        ed.setLayerScaleRotation(new ScopedNode(owner.id, live), 4f, 90f, true);
        assertEquals(1, host.ops.size());
        assertEquals(1f, root.displayScale);
    }

    @Test
    void ownerAndLayerReceiptsFollowTheOriginalObject() {
        var host = new Monitor();
        var owner = host.owner();
        var child = owner.subGraph.addNode(NodeType.IMAGE, 0, 0);
        var ed = host.editor;
        var original = new ScopedNode(owner.id, child);
        ed.selectedDisplayNode = ed.draggedDisplayNode = original;
        host.graph.remapNodeId(owner.id, 17);
        owner.subGraph.remapNodeId(child.id, 29);
        assertEquals(17, ed.selectedLayerOwner());
        assertEquals(29, ed.selectedLayerId());
        assertEquals(17, ed.draggedDisplayNode.ownerNodeId());
        ed.setLayerScaleRotation(original, 2f, 45f, true);
        assertEquals(17, host.ops.getFirst().ownerNodeId());
        assertEquals(29, host.ops.getFirst().targetNodeId());
    }

    @Test
    void inputWiringAndSnapshotAlwaysComeFromTheSameGraph() {
        var host = new Monitor();
        var root = host.graph.addNode(NodeType.DATA, 0, 0);
        var src = host.graph.addNode(NodeType.CONST, 0, 0);
        assertTrue(host.graph.addConnection(src.id, 0, root.id, 0));
        var a = host.owner();
        var b = host.owner();
        for (var owner : List.of(a,b)) {
            var data = owner.subGraph.addNode(NodeType.DATA, 0, 0);
            owner.subGraph.addNode(NodeType.CONST, 0, 0);
            var source = owner.subGraph.addNode(NodeType.CONST, 0, 0);
            assertTrue(owner.subGraph.addConnection(source.id, 0, data.id, 0));
        }
        host.snapshot = EvalSnapshot.capture(Map.of(src.id, new float[]{1}), null,
            Map.of(a.id, Map.of(src.id, new float[]{-1}, 3, new float[]{2}), b.id, Map.of(3, new float[]{3})),
            null, null);
        var ed = host.editor;
        var elements = ed.collectDisplayElements(host.graph, ed.drawOrder(), ed.snapshot());
        assertEquals(List.of(1f, 2f, 3f), elements.stream().map(MonitorDisplayEditor.DisplayElement::value).toList());
        var child = MonitorDisplayEditor.findInElements(elements, ScopedNode.key(b.id, root.id));
        assertEquals(3f, child.value());
        assertEquals(0f, EvalSnapshot.EMPTY.input(host.graph, child.layer(), 0));
        host.graph.removeNode(b.id);
        assertEquals(0f, host.snapshot.input(host.graph, child.layer(), 0));
    }

    @Test
    @DisplayName("画布的点击命中与悬停提示都从尾（最前）往头找 / both the click and the hover hint walk from the tail (front-most)")
    void canvasHitsWalkFromTheFront() throws Exception {
        String canvas = Files.readString(Path.of(BASE + "client/editor/MonitorDisplayCanvas.java"));
        String walk = "for (int i = elements.size() - 1; i >= 0; i--) {";
        int first = canvas.indexOf(walk);
        assertTrue(first >= 0, "点击命中必须从尾遍历（最后画的最前）");
        int hover = canvas.indexOf("// Hover hints");
        int click = canvas.indexOf("boolean handleDisplayAreaClick");
        assertTrue(hover >= 0 && click > hover, "悬停提示段在点击入口之前");
        String hoverBlock = canvas.substring(hover, click);
        assertTrue(hoverBlock.contains(walk),
            "悬停提示也必须从尾遍历：从头找会圈住最靠后的元素，与点下去选中的那个不一致");
        assertTrue(hoverBlock.contains("if (ed.layerLocked(elem.layer())) continue;"),
            "队友占用的元素点不中，提示框也不该圈它");
    }
}
