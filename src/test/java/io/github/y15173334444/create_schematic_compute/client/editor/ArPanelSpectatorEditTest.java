package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.DebugSignals;
import io.github.y15173334444.create_schematic_compute.graph.GraphOp;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.OpExecutor;
import io.github.y15173334444.create_schematic_compute.graph.OpType;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** 真实编辑框和图操作，旁观方不接输入、不上传。 / Real fields and graph ops with no spectator input or uploads. */
class ArPanelSpectatorEditTest {
    @BeforeAll
    static void bootstrap() throws Exception {
        EditPanelUploadRoundTripTest.bootstrapHeadlessGui();
    }

    private static final class Host implements GraphEditor.Host {
        NodeGraph graph = new NodeGraph();
        int sent;
        @Override public NodeGraph getGraph() { return graph; }
        @Override public void saveGraph() { fail("spectator save"); }
        @Override public void toggleRunning(boolean start) { fail("spectator toggle"); }
        @Override public boolean isRunning() { return false; }
        @Override public Screen asScreen() { return null; }
        @Override public void sendOp(GraphOp op) { sent++; }

        GraphEditor spectator() {
            var editor = new GraphEditor(this, null);
            editor.setSpectatorView(true);
            return editor;
        }
    }

    @Test
    void spectatorFieldLayoutMatchesInteractivePanels() {
        var host = new Host();
        var editor = new GraphEditor(host, null);
        for (var type : NodeType.values()) {
            // 红石频率槽需要物品注册表，且没有文本框。 / Redstone slots need item registries and have no text fields.
            if (type == NodeType.REDSTONE_IN || type == NodeType.REDSTONE_OUT) continue;
            var node = host.graph.addNode(type, 0, 0);
            if (!editor.shouldOpenPanel(node) || type == NodeType.ENCAPSULATION) continue;
            if (type == NodeType.DEBUG_SIGNAL_GEN) {
                node.params[0] = DebugSignals.SET_MANUAL;
                node.params[1] = DebugSignals.OUT_FREQ;
            }
            var preview = new SpectatorEditState(host.graph, node);
            var interactive = NodeEditStateFactory.create(editor, node);
            assertArrayEquals(interactive.paramKeys, preview.paramKeys, type.name());
            assertEquals(interactive.fieldParamIndices, preview.fieldParamIndices, type.name());
            assertEquals(interactive.fieldLabels, preview.fieldLabels, type.name());
            assertEquals(interactive.fields.stream().map(EditBox::getValue).toList(),
                preview.fields.stream().map(EditBox::getValue).toList(), type.name());
            assertTrue(preview.fields.stream().noneMatch(EditBox::isFocused), type.name());
        }
    }

    @Test
    void remoteExpansionAndCollapseNeedNoGenerationChange() {
        var host = new Host();
        var graph = host.graph;
        var node = graph.addNode(NodeType.CONST, 0, 0);
        node.expanded = false;
        var spectator = host.spectator();
        spectator.syncSpectatorEditStates(graph);
        assertTrue(spectator.expandedNodeIds.isEmpty());
        int generation = graph.graphGeneration;
        OpExecutor.apply(graph, new GraphOp(OpType.EXPAND_NODE, host.getBlockPos(), -1, node.id, host.getPlayerUUID()));
        assertEquals(generation, graph.graphGeneration);
        spectator.syncSpectatorEditStates(graph);
        assertEquals(Set.of(node.id), spectator.expandedNodeIds);
        var initial = spectator.nodeEditStatesById.get(node.id);
        spectator.syncSpectatorEditStates(graph);
        assertSame(initial, spectator.nodeEditStatesById.get(node.id));

        node.params[0] = 2.5f;
        spectator.syncSpectatorEditStates(graph);
        var updated = spectator.nodeEditStatesById.get(node.id);
        assertEquals("2.5", updated.fields.getFirst().getValue());
        updated.fields.getFirst().setValue("10");
        assertEquals(2.5f, node.params[0]);
        OpExecutor.apply(graph, new GraphOp(OpType.COLLAPSE_NODE, host.getBlockPos(), -1, node.id, host.getPlayerUUID()));
        assertEquals(generation, graph.graphGeneration);
        spectator.syncSpectatorEditStates(graph);
        assertTrue(spectator.expandedNodeIds.isEmpty());
        assertTrue(spectator.nodeEditStatesById.isEmpty());
        assertTrue(spectator.enterActions.isEmpty());
        assertEquals(0, host.sent);
    }

    @Test
    void multiplePanelsFollowTheEditorAndItsReplacementSnapshot() {
        var host = new Host();
        var node = host.graph.addNode(NodeType.IMAGE, 0, 0);
        node.expanded = false;
        var first = host.spectator();
        var second = host.spectator();
        first.syncSpectatorEditStates(host.graph);
        var active = new GraphEditor(host, null);
        active.toggleExpand(node);
        active.nodeEditStatesById.get(node.id).fields.getFirst().setValue("0.5");
        int sent = host.sent;
        first.syncSpectatorEditStates(host.graph);
        second.syncSpectatorEditStates(host.graph);
        var fields = first.nodeEditStatesById.get(node.id).fields;
        assertEquals(3, fields.size());
        assertEquals("0.5", fields.getFirst().getValue());
        assertNotSame(fields.getFirst(), second.nodeEditStatesById.get(node.id).fields.getFirst());
        assertNotSame(fields.getFirst(), active.nodeEditStatesById.get(node.id).fields.getFirst());

        // 退出编辑后的首次快照，节点 ID 不变。 / First snapshot after closing, with the same node IDs.
        host.graph = NodeGraph.load(host.graph.save(null), null);
        first.syncSpectatorEditStates(host.graph);
        var restored = first.nodeEditStatesById.get(node.id);
        assertSame(host.graph, restored.graph);
        assertEquals("0.5", restored.fields.getFirst().getValue());
        host.graph.removeNode(node.id);
        first.syncSpectatorEditStates(host.graph);
        assertTrue(first.nodeEditStatesById.isEmpty());
        assertEquals(sent, host.sent);
    }

    @Test
    void staleBandFieldsCannotWriteBackWhenNamesChangeInPlace() {
        var host = new Host();
        var node = host.graph.addNode(NodeType.BUS_OUT, 0, 0);
        node.expanded = true;
        node.signalName = "bus";
        node.signalBands.clear();
        node.signalBands.add("Aa");
        node.bandsDirty = false;
        var spectator = host.spectator();
        spectator.syncSpectatorEditStates(host.graph);
        var state = spectator.nodeEditStatesById.get(node.id);
        assertNull(state.busBox);
        assertEquals("bus", state.fields.getFirst().getValue());
        assertEquals("Aa", state.fields.get(1).getValue());

        // 相同长度、相同字符串哈希。 / Equal length and hash.
        node.signalBands.set(0, "BB");
        spectator.syncSpectatorEditStates(host.graph);
        assertEquals("BB", spectator.nodeEditStatesById.get(node.id).fields.get(1).getValue());
        assertEquals(List.of("BB"), node.signalBands);
        assertFalse(node.bandsDirty);
        assertTrue(spectator.enterActions.isEmpty());
        assertEquals(0, host.sent);
    }

    @Test
    void reusedIdsAcrossScopesDoNotLeakFieldsOrStealFocus() {
        var host = new Host();
        var root = host.graph.addNode(NodeType.COMMENT, 0, 0);
        root.displayText = "root";
        root.expanded = true;
        var capsule = host.graph.addNode(NodeType.ENCAPSULATION, 0, 0);
        capsule.expanded = true;
        capsule.subGraph = new NodeGraph();
        var nested = capsule.subGraph.addNode(NodeType.FORMULA, 0, 0);
        assertEquals(root.id, nested.id);
        nested.formula = "A + B";
        nested.expanded = true;
        var spectator = host.spectator();
        spectator.syncSpectatorEditStates(host.graph);
        assertEquals(Set.of(root.id), spectator.expandedNodeIds);
        var comment = spectator.nodeEditStatesById.get(root.id).fields.getFirst();
        assertFalse(comment.isFocused());
        assertEquals("root", comment.getValue());
        spectator.syncSpectatorEditStates(capsule.subGraph);
        var formula = spectator.nodeEditStatesById.get(nested.id).fields.getFirst();
        assertEquals("A + B", formula.getValue());
        assertFalse(formula.isFocused());
        assertNull(nested.cachedScript);
        assertTrue(spectator.enterActions.isEmpty());
        assertEquals(0, host.sent);
    }
}
