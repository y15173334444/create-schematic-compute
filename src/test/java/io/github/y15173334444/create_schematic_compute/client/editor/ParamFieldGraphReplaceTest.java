package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.GraphOp;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.OpType;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** 用真实输入框检查同步后的本地写入和撤销。
 *  Exercise local writes and undo through real edit boxes after synchronization. */
class ParamFieldGraphReplaceTest implements GraphEditor.Host {
    private static final UUID PEER = new UUID(0, 2);
    private NodeGraph root = new NodeGraph();
    private final List<GraphOp> sent = new ArrayList<>();
    private final GraphEditor editor = new GraphEditor(this, null);

    @BeforeAll
    static void bootstrap() throws Exception {
        EditPanelUploadRoundTripTest.bootstrapHeadlessGui();
    }

    @Override public NodeGraph getGraph() { return root; }
    @Override public GraphEditor getEditor() { return editor; }
    @Override public Screen asScreen() { return null; }
    @Override public void sendOp(GraphOp op) { sent.add(op); }
    @Override public void saveGraph() {}
    @Override public void toggleRunning(boolean start) {}
    @Override public boolean isRunning() { return false; }

    private GraphNode addConstant(float value) {
        var node = editor.getGraph().addNode(NodeType.CONST, 0, 0);
        node.params[0] = value;
        return node;
    }

    private EditBox openField(GraphNode node) {
        node.expanded = true;
        editor.restoreOrRebuildEditStates();
        return editor.nodeEditStatesById.get(node.id).fields.getFirst();
    }

    @Test
    void escapeBlursTheChildFieldBeforeReturningToTheMainGraph() {
        editor.enterSubGraph(root.addNode(NodeType.ENCAPSULATION, 0, 0));
        var child = addConstant(3);
        var field = openField(child);
        field.setFocused(true);
        field.setValue("42");
        assertTrue(editor.keyPressed(256, 0, 0));
        assertFalse(field.isFocused());
        assertTrue(editor.isInSubGraph());
        assertEquals(42, child.params[0]);
        assertEquals(1, editor.history.undoDepth());
        assertEquals("42", sent.getFirst().stringValue());
        assertEquals(GraphEditor.ff3Faithful(42), sent.getLast().stringValue());
        assertTrue(sent.stream().allMatch(op -> op.ownerNodeId() == editor.ownerNodeId()));
        sent.clear();
        assertTrue(editor.keyPressed(256, 0, 0));
        assertFalse(editor.isInSubGraph());
        assertTrue(sent.isEmpty(), "leaving after blur must not send the edit again");
    }

    @Test
    void reusedFieldWritesOnlyToTheLiveChildAfterFullSync() {
        var main = addConstant(17);
        var owner = root.addNode(NodeType.ENCAPSULATION, 0, 0);
        editor.enterSubGraph(owner);
        var old = addConstant(3);
        assertEquals(main.id, old.id);
        var field = openField(old);

        root = NodeGraph.load(root.save(null), null);
        onGraphReplaced();
        var live = root.findNode(owner.id).subGraph.findNode(old.id);
        assertNotSame(old, live);
        assertSame(field, editor.nodeEditStatesById.get(old.id).fields.getFirst());

        // 本端写入必须立即可见，不能等服务端回包修补。
        // The local graph must reflect the edit before any server reply.
        field.setValue("30.0");
        assertEquals(30f, live.params[0]);
        assertEquals(3f, old.params[0]);
        assertEquals(17f, root.findNode(main.id).params[0]);
        assertEquals(1, sent.size());
        var op = sent.getFirst();
        assertEquals(OpType.SET_PARAM, op.type());
        assertEquals(owner.id, op.ownerNodeId());
        assertEquals(live.id, op.targetNodeId());
        assertEquals(0, op.paramIndex());
        assertEquals(30f, op.paramValue());
        assertEquals("30.0", op.stringValue());
    }

    @Test
    void discardedChildFieldCannotWriteToEitherScopeAfterExit() {
        var main = addConstant(17);
        editor.enterSubGraph(root.addNode(NodeType.ENCAPSULATION, 0, 0));
        var child = addConstant(3);
        assertEquals(main.id, child.id);
        var field = openField(child);

        editor.exitSubGraph();
        field.setValue("30.0");
        assertEquals(17f, main.params[0]);
        assertEquals(3f, child.params[0]);
        assertTrue(sent.isEmpty());
    }

    @Test
    void deletedNodeIgnoresLateFieldInput() {
        var node = addConstant(3);
        var field = openField(node);
        editor.onRemoteOp(new GraphOp(OpType.REMOVE_NODE, getBlockPos(), -1, node.id, PEER));
        assertNull(root.findNode(node.id));

        field.setValue("30.0");
        assertEquals(3f, node.params[0]);
        assertTrue(sent.isEmpty());
    }

    @Test
    void aRemoteDraftDoesNotTurnIntoALocalEditOnBlur() {
        var node = addConstant(3);
        var field = openField(node);
        editor.onRemoteOp(GraphOp.setParam(getBlockPos(), -1, node.id, 0, 30f, "30.", PEER));
        assertEquals("30.", field.getValue());
        field.setFocused(true);
        editor.commitFocusedEditBox();
        assertEquals(30f, node.params[0]);
        assertEquals(0, editor.history.undoDepth());
        assertTrue(sent.isEmpty());
    }

    @Test
    void focusedDraftSurvivesAnIncomingValue() {
        var node = addConstant(3);
        var field = openField(node);
        field.setFocused(true);
        field.setValue("4.");
        sent.clear();
        editor.onRemoteOp(GraphOp.setParam(getBlockPos(), -1, node.id, 0, 30f, "30.0", PEER));
        assertEquals("4.", field.getValue());
        assertTrue(field.isFocused());
        assertTrue(sent.isEmpty());
    }

    @Test
    void parameterBoxesSurviveParentIdRemap() {
        var owner = root.addNode(NodeType.ENCAPSULATION, 0, 0);
        editor.enterSubGraph(owner);
        var child = addConstant(3);
        var field = openField(child);
        root.remapNodeId(owner.id, 42);
        field.setValue("30.0");
        assertEquals(30f, child.params[0]);
        assertEquals(42, sent.getFirst().ownerNodeId());
    }

    @Test
    void imageAndSignalFieldsUseTheNewGraphAfterReplacement() {
        for (var type : List.of(NodeType.IMAGE, NodeType.DEBUG_SIGNAL_GEN)) {
            var old = root.addNode(type, 0, 0);
            old.expanded = true;
            var fields = NodeEditStateFactory.create(editor, old).fields;
            var previous = old.params.clone();
            root = NodeGraph.load(root.save(null), null);
            onGraphReplaced();
            var live = root.findNode(old.id);
            int first = type == NodeType.IMAGE ? 0 : 2;
            int count = type == NodeType.IMAGE ? 3 : 2;
            for (int i = 0; i < count; i++) {
                fields.get(i).setValue(Integer.toString(7 + i));
                assertEquals(7f + i, live.params[first + i]);
            }
            assertArrayEquals(previous, old.params);
        }
    }

    @Test
    void remoteDraftIsPreservedWithoutEchoAndSetsTheNextUndoBaseline() {
        var node = addConstant(3);
        var field = openField(node);
        editor.onRemoteOp(GraphOp.setParam(getBlockPos(), -1, node.id, 0, 30f, "030.00", PEER));
        assertEquals(30f, node.params[0]);
        assertEquals("030.00", field.getValue());
        assertTrue(sent.isEmpty());
        assertEquals(0, editor.history.undoDepth());

        field.setFocused(true);
        field.setValue("40.0");
        editor.commitFocusedEditBox();
        assertEquals(40f, node.params[0]);
        assertEquals(1, sent.size());
        assertEquals(1, editor.history.undoDepth());

        editor.history.opUndo();
        assertEquals(30f, node.params[0]);
        assertEquals("30.0", field.getValue());
        assertEquals(2, sent.size());
        assertEquals(OpType.SET_PARAM, sent.getLast().type());
        assertEquals(30f, sent.getLast().paramValue());
        editor.history.opRedo();
        assertEquals("40.0", field.getValue());
        assertEquals(40f, node.params[0]);
        assertEquals(3, sent.size());
    }
}
