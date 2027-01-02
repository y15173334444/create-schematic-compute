package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.GraphOp;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.OpExecutor;
import io.github.y15173334444.create_schematic_compute.graph.OpType;
import io.github.y15173334444.create_schematic_compute.graph.PinType;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 缺失节点两侧的绘制、命中、剪线和改接。 / Rendering, picking, cutting and replacing placeholder wires. */
class PlaceholderWireEditorTest {
    private static final class Host implements GraphEditor.Host {
        final Screen screen = new Screen(Component.literal("test")) {};
        final List<GraphOp> sent = new ArrayList<>();
        final NodeGraph graph;
        final GraphEditor editor;

        Host(String type) {
            this(type, NodeType.ADD);
        }

        Host(String type, NodeType target) {
            this(type, target, false, false);
        }

        Host(String type, NodeType target, boolean parallel, boolean missingSource) {
            var seed = new NodeGraph();
            var src = seed.addNode(NodeType.CONST, 0, 0);
            var middle = seed.addNode(NodeType.ADD, 300, 0);
            var dst = seed.addNode(target, 600, 0);
            if (target == NodeType.BUS_OUT) {
                dst.signalBands.add("ratio");
                dst.bandTypes.add(PinType.EMPTY);
            }
            assertTrue(seed.addConnection(src.id, 0, middle.id, 0));
            assertTrue(seed.addConnection(middle.id, 0, dst.id, 0));
            var tag = seed.save(null);
            var node = tag.getList("nodes", Tag.TAG_COMPOUND).getCompound(1);
            node.putString("type", type);
            if ("custom".equals(type)) node.putString("cid", "editor_missing:controller");
            node.putBoolean("expanded", true);
            // 旧引脚位于很远的行，误用缓存序号会错过线段中点。
            // Both missing pins used to be far down the node. Stale row geometry would miss the midpoint.
            var wires = tag.getList("conns", Tag.TAG_COMPOUND);
            wires.getCompound(0).putString("tPinId", "float:8");
            wires.getCompound(0).putInt("tPin", 8);
            wires.getCompound(1).putString("fPinId", "float:9");
            wires.getCompound(1).putInt("fPin", 9);
            if (parallel) {
                var second = wires.getCompound(0).copy();
                second.putString("tPinId", "float:7");
                second.putInt("tPin", 7);
                wires.add(second);
            }
            if (missingSource) tag.getList("nodes", Tag.TAG_COMPOUND).getCompound(0)
                .putString("type", "future_source");
            graph = NodeGraph.load(tag, null);
            editor = new GraphEditor(this, screen) {
                // 只跳过无头环境中的频道输入框构造。 / Skip channel text boxes that require a live font.
                @Override EditState createEditState(GraphNode node) {
                    return node.isChannelNode() ? new EditState() : super.createEditState(node);
                }
            };
            editor.camX = editor.camY = 0;
            editor.zoom = 1f;
        }

        @Override public NodeGraph getGraph() { return graph; }
        @Override public void saveGraph() {}
        @Override public void toggleRunning(boolean start) {}
        @Override public boolean isRunning() { return false; }
        @Override public Screen asScreen() { return screen; }
        @Override public void sendOp(GraphOp op) { sent.add(op); }
    }

    @Test
    void missingProviderAndUnknownTypeUseReadOnlyHeadersAndHittableWires() {
        for (String type : List.of("custom", "future_node")) {
            var host = new Host(type);
            var ed = host.editor;
            var middle = host.graph.findNode(2);
            assertTrue(middle.isPlaceholder());
            assertFalse(NodeRenderer.hasExpandIndicator(middle));
            ed.restoreOrRebuildEditStates();
            ed.toggleExpand(middle);
            ed.onRemoteOp(new GraphOp(OpType.EXPAND_NODE, host.getBlockPos(), -1, middle.id, host.getPlayerUUID()));
            assertTrue(ed.expandedNodeIds.isEmpty());
            assertTrue(ed.nodeEditStatesById.isEmpty());
            assertTrue(host.sent.isEmpty());
            assertTrue(host.graph.connections.isEmpty());
            var wires = host.graph.storedConnections();
            assertEquals(2, wires.size());
            for (float zoom : new float[]{0.5f, 1f, 2f}) {
                ed.zoom = zoom;
                assertEquals(new WireGeometry.Pt(300, 9), WireGeometry.toAnchor(middle, wires.getFirst(), true, zoom));
                assertEquals(new WireGeometry.Pt(440, 9), WireGeometry.fromAnchor(middle, wires.getLast(), true, zoom));
                assertSame(wires.getFirst(), ed.hits.hitConn(ed.c2sX(220), ed.c2sY(17.5f)));
                assertSame(wires.getLast(), ed.hits.hitConn(ed.c2sX(520), ed.c2sY(17.5f)));
            }
        }
    }

    @Test
    void coincidentWiresCanBePickedAndCutIndividuallyEvenBetweenTwoMissingNodes() {
        for (boolean missingSource : List.of(false, true)) {
            var host = new Host("custom", NodeType.ADD, true, missingSource);
            var ed = host.editor;
            var wires = host.graph.storedConnections();
            assertEquals(3, wires.size());
            // 逆序写入的 8、7 号脚始终按稳定标识排序。 / Pins saved as 8, 7 sort by stable ID.
            float y = missingSource ? 9 : 17.5f;
            for (float zoom : new float[]{0.5f, 1f, 2f}) {
                ed.zoom = zoom;
                float sx = ed.c2sX(220), sy = ed.c2sY(y);
                assertEquals("float:7", ed.hits.hitConn(sx, sy - 8).toPinId);
                assertEquals("float:8", ed.hits.hitConn(sx, sy + 8).toPinId);
            }
            assertTrue(ed.sel.deleteHoveredWire(ed.c2sX(220), ed.c2sY(y) - 8));
            assertEquals(2, wires.size());
            assertEquals("float:7", GraphOp.parseConnPinIds(host.sent.getFirst().stringValue())[1]);
            assertEquals("float:8", ed.hits.hitConn(ed.c2sX(220), ed.c2sY(y)).toPinId);
        }
    }

    @Test
    void cutUsesOriginalPinIdsAndDoesNotUndoAnEarlierEdit() {
        var host = new Host("custom");
        var ed = host.editor;
        var peer = NodeGraph.load(host.graph.save(null), null);
        ed.recordOp(GraphOp.moveNode(host.getBlockPos(), -1, 1, 0, 0, host.getPlayerUUID()), 2, 3, 0, null);
        assertTrue(ed.sel.deleteHoveredWire(ed.c2sX(520), ed.c2sY(17.5f)));
        assertEquals(1, host.sent.size());
        var op = host.sent.getFirst();
        assertEquals(OpType.REMOVE_CONN, op.type());
        assertArrayEquals(new String[]{"float:9", "float:0"}, GraphOp.parseConnPinIds(op.stringValue()));
        OpExecutor.apply(peer, op);
        assertEquals(1, host.graph.storedConnections().size());
        assertEquals(host.graph.save(null), peer.save(null));
        ed.history.opUndo();
        ed.history.opRedo();
        assertEquals(1, host.sent.size());
        ed.history.opUndo();
        assertEquals(2f, host.graph.findNode(1).x);
    }

    @Test
    void replacingInactiveInputSendsOnlyOneAdd() {
        var host = new Host("future_node");
        var ed = host.editor;
        var peer = NodeGraph.load(host.graph.save(null), null);
        ed.draggingWire = true;
        ed.wireFromNode = 1;
        ed.wireFromPin = 0;
        ed.mouseReleased(ed.c2sX(600), ed.c2sY(26), 0);
        assertEquals(1, host.sent.size());
        assertEquals(OpType.ADD_CONN, host.sent.getFirst().type());
        OpExecutor.apply(peer, host.sent.getFirst());
        assertEquals(2, host.graph.storedConnections().size());
        assertEquals(1, host.graph.connections.size());
        assertEquals(1, host.graph.connections.getFirst().fromId);
        assertEquals(host.graph.save(null), peer.save(null));
        ed.history.opUndo();
        assertEquals(1, host.sent.size());
    }

    @Test
    void replacingInactiveChannelRetypesBothPeersWithOneAdd() {
        for (var type : List.of(NodeType.PRIVATE_OUT, NodeType.BUS_OUT)) {
            var host = new Host("custom", type);
            var ed = host.editor;
            var target = host.graph.findNode(3);
            var source = host.graph.addNode(NodeType.VEC3_CONST, 0, 200);
            boolean bus = type == NodeType.BUS_OUT;
            if (bus) {
                assertEquals(new WireGeometry.Pt(600, 9),
                    WireGeometry.toAnchor(target, host.graph.storedConnections().getLast(), true, ed.zoom));
                target.expanded = true;
                ed.expandedNodeIds.add(target.id);
            }
            assertEquals(PinType.FLOAT, target.bandType(0));
            var peer = NodeGraph.load(host.graph.save(null), null);
            ed.draggingWire = true;
            ed.wireFromNode = source.id;
            ed.wireFromPin = 0;
            ed.mouseReleased(ed.c2sX(bus ? 610 : 600),
                ed.c2sY(bus ? EditAreaGeometry.bandPinY(target, 0, ed.zoom) : 26), 0);
            assertEquals(1, host.sent.size());
            var op = host.sent.getFirst();
            assertEquals(OpType.ADD_CONN, op.type());
            // 远端仍为浮点声明，换型后的 pinId 可按参段找回同一脚。
            // The peer still declares FLOAT. The retyped ID must resolve by its parameter.
            var pins = GraphOp.parseConnPinIds(op.stringValue());
            assertEquals(0, peer.findNode(3).inputPinIndex(pins[1]));
            OpExecutor.apply(peer, op);
            assertEquals(PinType.VEC3, target.bandType(0));
            assertEquals(PinType.VEC3, peer.findNode(3).bandType(0));
            assertEquals(1, peer.connections.size());
            assertFalse(peer.hasInactiveInput(3, 0));
            assertEquals(host.graph.save(null), peer.save(null));
        }
    }

    @Test
    void invalidReplacementLeavesDashedWireIntact() {
        var host = new Host("custom");
        var ed = host.editor;
        var cycle = host.graph.addNode(NodeType.ADD, 800, 0);
        var incompatible = host.graph.addNode(NodeType.VEC3_CONST, 800, 100);
        assertTrue(host.graph.addConnection(3, 0, cycle.id, 0));
        var before = host.graph.save(null);
        for (var source : List.of(cycle, incompatible)) {
            ed.draggingWire = true;
            ed.wireFromNode = source.id;
            ed.wireFromPin = 0;
            ed.mouseReleased(ed.c2sX(600), ed.c2sY(26), 0);
            assertEquals(before, host.graph.save(null));
            assertTrue(host.sent.isEmpty());
        }
    }

    @Test
    void clearingGraphWarnsForDirectAndNestedPlaceholders() {
        var host = new Host("custom");
        assertTrue(host.editor.files.clearsMissingNodes());
        host.graph.removeNode(2);
        assertFalse(host.editor.files.clearsMissingNodes());
        host.graph.addNode(NodeType.ENCAPSULATION, 0, 200).subGraph = new Host("future_node").graph;
        assertTrue(host.editor.files.clearsMissingNodes());
    }

    @Test
    void duplicateCannotPartiallyCopyAnEncapsulatedPlaceholder() {
        var host = new Host("custom");
        var owner = host.graph.addNode(NodeType.ENCAPSULATION, 0, 200);
        owner.subGraph = new Host("future_node").graph;
        host.editor.selectedNodes.add(host.graph.findNode(1));
        host.editor.selectedNodes.add(owner);
        assertTrue(host.editor.sel.duplicateSelection());
        assertTrue(host.sent.isEmpty());
        assertEquals(4, host.graph.nodes.size());
        host.editor.sel.deleteSelectedNodes();
        int count = host.sent.size();
        host.editor.history.opUndo();
        assertEquals(count, host.sent.size());
        assertNull(host.graph.findNode(owner.id));
    }
}
