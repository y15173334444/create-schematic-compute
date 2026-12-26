package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.api.CustomNodeType;
import io.github.y15173334444.create_schematic_compute.api.CustomNodeUi;
import io.github.y15173334444.create_schematic_compute.api.CustomWidget;
import io.github.y15173334444.create_schematic_compute.api.NodeBodySpec;
import io.github.y15173334444.create_schematic_compute.graph.CustomNodeRegistry;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.GraphOp;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.OpExecutor;
import io.github.y15173334444.create_schematic_compute.graph.OpType;
import io.github.y15173334444.create_schematic_compute.network.BusBandUploadPacket;
import io.github.y15173334444.create_schematic_compute.network.GraphEditAckPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** 走真实关屏、回执和输入入口。只替换网络、时钟和原版关屏。
 *  Exercise close, receipts and input through the screen. Stub transport, time and vanilla dismissal. */
class GraphCloseWaitTest {
    private static final UUID ACTOR = UUID.randomUUID();

    private static final class EditorScreen extends AbstractGraphScreen {
        final NodeGraph graph = new NodeGraph();
        final List<GraphOp> sent = new ArrayList<>();
        final List<BusBandUploadPacket> uploads = new ArrayList<>();
        GraphOp layoutDraft;
        boolean valid = true;
        long now;
        int commits, closes, typed;

        EditorScreen() { super(Component.empty(), BlockPos.ZERO); }
        @Override public NodeGraph getGraph() { return graph; }
        @Override public void toggleRunning(boolean start) {}
        @Override public boolean isRunning() { return false; }
        @Override public UUID getPlayerUUID() { return ACTOR; }
        @Override public boolean usesTempView() { return false; }
        @Override public void sendOp(GraphOp op) { sent.add(op); }
        @Override public void uploadBusBands(BusBandUploadPacket packet) { uploads.add(packet); }
        @Override protected boolean isBlockEntityValid() { return valid; }
        @Override protected EditStateView getBE() { return null; }
        @Override long closeTimeNs() { return now; }
        @Override protected boolean handleCharTyped(char ch, int mod) { typed++; return true; }
        @Override protected void preClose() {
            commits++;
            if (layoutDraft != null) editor.sendOp(layoutDraft);
        }
        @Override protected void finishClose() { closes++; editor.onClose(); }

        GraphNode add(NodeType type) {
            var node = editor.getGraph().addNode(type, 0, 0);
            editor.sendOp(GraphOp.addNodeRequest(blockPos, editor.ownerNodeId(), node.id, type, 0, 0, ACTOR));
            return node;
        }
        void ack(int index, int id) {
            handleAck(new GraphEditAckPacket(blockPos, sent.get(index).tempId(), id, 1));
        }
        void setValue(GraphNode node) {
            editor.sendOp(GraphOp.setParam(blockPos, editor.ownerNodeId(), node.id, 0, 32, ACTOR));
        }
    }

    @Test
    void alreadySentEditsAndBareAddsCloseImmediately() {
        var s = new EditorScreen();
        s.setValue(s.graph.addNode(NodeType.CONST, 0, 0));
        s.add(NodeType.CONST);
        s.onClose();
        assertEquals(2, s.sent.size());
        assertEquals(1, s.closes);
    }

    @Test
    void closeCommitsADraftOnceThenWaitsForParentAndChildInOrder() {
        var s = new EditorScreen();
        var owner = s.add(NodeType.ENCAPSULATION);
        s.editor.enterSubGraph(owner);
        var child = s.add(NodeType.CONST);
        s.editor.registerEnter(null, () -> s.setValue(child));
        s.onClose();
        s.onClose();
        assertTrue(s.waitingToClose());
        assertEquals(1, s.sent.size());
        s.ack(0, 7);
        s.tick();
        assertEquals(0, s.closes);
        assertEquals(7, s.sent.get(1).ownerNodeId());
        s.ack(1, 11);
        s.tick();
        assertEquals(1, s.closes);
        assertEquals(1, s.commits);
        assertEquals(3, s.sent.size());
        var edit = s.sent.getLast();
        assertEquals(7, edit.ownerNodeId());
        assertEquals(11, edit.targetNodeId());
        assertEquals(32f, edit.paramValue());
    }

    @Test
    void aLayoutCommitCanBeTheFirstOperationThatRequiresWaiting() {
        var s = new EditorScreen();
        var image = s.add(NodeType.IMAGE);
        s.layoutDraft = GraphOp.setDisplayLayout(BlockPos.ZERO, -1, image.id, 40, 36, 2, 0, 1, ACTOR);
        s.onClose();
        assertTrue(s.waitingToClose());
        assertEquals(1, s.sent.size());
        s.ack(0, 17);
        s.tick();
        assertEquals(1, s.commits);
        assertEquals(1, s.closes);
        assertEquals(GraphOp.setDisplayLayout(BlockPos.ZERO, -1, 17, 40, 36, 2, 0, 1, ACTOR), s.sent.getLast());
    }

    @Test
    void closingDuringANodeDragCommitsTheLastPositionExactlyOnce() {
        var s = new EditorScreen();
        var node = s.add(NodeType.CONST);
        s.editor.draggingNode = node;
        node.x = 48;
        node.y = 72;
        s.onClose();
        assertTrue(s.waitingToClose());
        assertNull(s.editor.draggingNode);
        assertTrue(s.mouseReleased(48, 72, 0));
        s.ack(0, 9);
        s.tick();
        assertEquals(1, s.closes);
        assertEquals(List.of(OpType.ADD_NODE_REQUEST, OpType.SET_ZORDER, OpType.MOVE_NODE),
            s.sent.stream().map(GraphOp::type).toList());
        assertEquals(GraphOp.moveNode(BlockPos.ZERO, -1, 9, 48, 72, ACTOR), s.sent.getLast());
    }

    @Test
    void multiDragAndCommentResizeCommitWithoutARelease() {
        var s = new EditorScreen();
        s.editor.multiDragging = true;
        for (int x : new int[]{0, 100}) {
            var node = s.graph.addNode(NodeType.CONST, x, 0);
            s.editor.selectedNodes.add(node);
            s.editor.multiDragOrigins.put(node, new float[]{x, 0});
            node.y = 30;
        }
        s.onClose();
        assertEquals(2, s.sent.size());
        assertTrue(s.sent.stream().allMatch(op -> op.type() == OpType.MOVE_NODE && op.y() == 30));
        assertFalse(s.editor.multiDragging);
        assertEquals(1, s.closes);

        var c = new EditorScreen();
        var comment = c.add(NodeType.COMMENT);
        assertTrue(c.editor.commentOps.beginCommentResize(comment, true, false));
        comment.commentWidth += 45;
        c.onClose();
        assertTrue(c.waitingToClose());
        c.ack(0, 8);
        c.tick();
        assertEquals(GraphOp.setCommentSize(BlockPos.ZERO, -1, 8,
            comment.commentWidth, comment.commentHeight, ACTOR), c.sent.getLast());
        assertEquals(1, c.closes);
    }

    @Test
    void chartDragsSurviveAcknowledgmentOnEitherSideOfClose() {
        var s = new EditorScreen();
        var curve = s.add(NodeType.DEBUG_SIGNAL_GEN);
        curve.curveX = new float[]{0, 1};
        curve.curveY = new float[]{1, 0};
        s.editor.chart.draggingCtrlNode = curve.id;
        s.editor.chart.ctrlPointsChanged = true;
        s.ack(0, 8);
        s.onClose();
        assertEquals(GraphOp.setCtrlPoints(BlockPos.ZERO, -1, 8, curve.curveX, curve.curveY, ACTOR), s.sent.getLast());
        assertEquals(1, s.closes);

        var m = new EditorScreen();
        var marker = m.add(NodeType.DEBUG_SIGNAL_GEN);
        m.editor.chart.draggingXMarkerNode = marker.id;
        marker.params[4] = 0.75f;
        m.onClose();
        assertTrue(m.waitingToClose());
        m.ack(0, 10);
        m.tick();
        assertEquals(GraphOp.setParam(BlockPos.ZERO, -1, 10, 4, 0.75f, ACTOR), m.sent.getLast());
        assertEquals(1, m.closes);
    }

    @Test
    void sliderSendsTheValueHeldBackByThrottling() {
        var s = new EditorScreen();
        String id = "closewait:slider";
        CustomNodeRegistry.register(new CustomNodeType(id, "Slider", List.of(), List.of(),
            List.of(new CustomNodeType.CustomParam("s", CustomNodeType.CustomParam.ParamKind.NUMBER, false)),
            new CustomNodeUi(NodeBodySpec.NONE, List.of(CustomWidget.slider("s", 0, 10, 1)))));
        var node = s.graph.addNode(NodeType.CUSTOM, id, 0, 0);
        var spec = CustomNodeRegistry.get(id);
        var state = new GraphEditor.EditState();
        state.graph = s.graph;
        s.editor.nodeEditStatesById.put(node.id, state);
        int top = EditAreaGeometry.editAreaTopWithChart(node, 1f);
        int y = EditAreaGeometry.rowY(top, EditWidgetGeometry.widgetRowWithPads(spec, 0)) + 8;
        int width = EditWidgetGeometry.rowWidth(EditWidgetGeometry.contentRight(spec, NodeRenderer.nw(node)));
        int x0 = EditWidgetGeometry.sliderTrackX0(4, width);
        int span = EditWidgetGeometry.sliderTrackX1(4, width) - x0;
        int pressX = x0 + Math.round(0.2f * span);
        int dragX = x0 + Math.round(0.8f * span);
        assertTrue(s.editor.editArea.tryEditAreaToggleButtons(node, state, pressX, y, top, 0));
        // 保持节流，关屏时才补发拖动值。 / Keep the drag throttled until the screen closes.
        s.editor.customWidgetLastSendMs = Long.MAX_VALUE;
        assertTrue(s.editor.mouseDragged(dragX, y, 0, dragX - pressX, 0));
        var press = GraphOp.setParam(BlockPos.ZERO, -1, node.id, 0, 2, ACTOR);
        assertEquals(List.of(press), s.sent);
        assertEquals(8f, node.params[0]);
        s.onClose();
        assertEquals(List.of(press, GraphOp.setParam(BlockPos.ZERO, -1, node.id, 0, 8, ACTOR)), s.sent);
        assertEquals(-1, s.editor.customWidgetDragNodeId);
    }

    @Test
    void closingDoesNotDropAnUnfinishedWireOrCreateAPreviewNode() {
        var s = new EditorScreen();
        var source = s.graph.addNode(NodeType.CONST, 0, 0);
        s.editor.draggingWire = true;
        s.editor.wireFromNode = source.id;
        s.editor.wireFromPin = 0;
        s.onClose();
        assertFalse(s.editor.draggingWire);
        assertTrue(s.sent.isEmpty());

        var library = new EditorScreen();
        library.editor.nodeLibDrag.press(new NodeAddMenu.LibraryHit(NodeType.CONST, null, 1, 0, 0), 1, 1);
        library.editor.nodeLibDrag.drag(50, 50);
        library.onClose();
        assertTrue(library.graph.nodes.isEmpty());
        assertTrue(library.sent.isEmpty());
    }

    @Test
    void aCopyAloneNeedsTimeToSendItsPayloadBeforeLeaving() {
        var s = new EditorScreen();
        var original = s.graph.addNode(NodeType.CONST, 0, 0);
        original.params[0] = 23;
        s.editor.selectedNodes.add(original);
        assertTrue(s.editor.sel.duplicateSelection());
        s.onClose();
        assertTrue(s.waitingToClose());
        var server = new NodeGraph();
        server.nextNodeId = 14;
        var copy = OpExecutor.apply(server, s.sent.getFirst());
        s.ack(0, copy.id);
        s.tick();
        assertEquals(1, s.closes);
        for (var op : s.sent.subList(1, s.sent.size())) OpExecutor.apply(server, op);
        assertEquals(23f, NodeGraph.load(server.save(null), null).findNode(copy.id).params[0]);
    }

    @Test
    void bandUploadKeepsItsOwnNameAndWaitsForTheAssignedId() {
        var s = new EditorScreen();
        var node = s.add(NodeType.BUS_OUT);
        node.signalName = "channel";
        node.signalBands.clear();
        node.signalBands.add("one");
        s.editor.uploadBusBands(node);
        node.signalName = "later";
        node.signalBands.set(0, "two");
        s.onClose();
        assertTrue(s.waitingToClose());
        assertTrue(s.uploads.isEmpty());
        s.ack(0, 20);
        s.tick();
        assertEquals(List.of(new BusBandUploadPacket(BlockPos.ZERO, "channel", List.of("one"), 20)), s.uploads);
        assertEquals(1, s.closes);
    }

    @Test
    void childBandsNeverAddressTheSameIdInTheRootGraph() {
        var s = new EditorScreen();
        s.graph.addNode(NodeType.BUS_OUT, 0, 0);
        var parent = s.graph.addNode(NodeType.ENCAPSULATION, 0, 0);
        s.editor.enterSubGraph(parent);
        var node = s.add(NodeType.BUS_OUT);
        node.signalBands.clear();
        node.signalBands.add("child");
        s.editor.uploadBusBands(node);
        s.onClose();
        assertTrue(s.waitingToClose());
        s.ack(0, 7);
        s.tick();
        assertTrue(s.uploads.isEmpty());
        assertEquals(GraphOp.setBands(BlockPos.ZERO, parent.id, 7, List.of("child"), ACTOR), s.sent.getLast());
        assertEquals(1, s.closes);
    }

    @Test
    void rejectionDrainsOnlyTheAffectedEdits() {
        var s = new EditorScreen();
        s.setValue(s.add(NodeType.CONST));
        s.setValue(s.add(NodeType.CONST));
        s.onClose();
        s.onRemoteOp(GraphOp.reject(s.sent.getFirst(), ACTOR));
        s.tick();
        assertTrue(s.waitingToClose());
        s.ack(1, 9);
        s.tick();
        assertEquals(1, s.closes);
        assertEquals(3, s.sent.size());
        assertEquals(OpType.SET_PARAM, s.sent.getLast().type());
        assertEquals(9, s.sent.getLast().targetNodeId());
    }

    @Test
    void repeatedEscapeDoesNotResetTheDeadlineOrConfirmDiscard() {
        var s = new EditorScreen();
        s.setValue(s.add(NodeType.CONST));
        s.onClose();
        s.now = 4_999_999_999L;
        s.tick();
        assertTrue(s.waitingToClose());
        s.onClose();
        assertTrue(s.keyPressed(256, 0, 0));
        assertTrue(s.charTyped('x', 0));
        assertEquals(0, s.typed);
        s.now++;
        s.tick();
        assertFalse(s.waitingToClose());
        assertTrue(s.keyPressed(256, 0, 0));
        assertEquals(0, s.closes);
        assertTrue(s.charTyped('x', 0));
        assertEquals(1, s.typed);
        s.onClose();
        assertEquals(1, s.closes);
        s.ack(0, 5);
        assertEquals(1, s.sent.size(), "discarded work must not replay");
    }

    @Test
    void lateAckFlushesOnceAndDoesNotInterruptResumedEditing() {
        var s = new EditorScreen();
        s.setValue(s.add(NodeType.CONST));
        s.onClose();
        s.now = 5_000_000_000L;
        s.tick();
        s.ack(0, 5);
        s.tick();
        assertEquals(0, s.closes);
        assertEquals(2, s.sent.size());
        s.setValue(s.add(NodeType.CONST));
        s.onClose();
        assertTrue(s.waitingToClose(), "a new edit needs a fresh wait");
    }

    @Test
    void invalidationNeverWaitsAndDropsTheOldCopyGroup() {
        var s = new EditorScreen();
        s.editor.selectedNodes.add(s.graph.addNode(NodeType.CONST, 0, 0));
        assertTrue(s.editor.sel.duplicateSelection());
        s.onClose();
        s.valid = false;
        s.tick();
        assertEquals(1, s.closes);
        assertEquals(1, s.commits);
        assertFalse(s.editor.hasUnsentEdits());
        s.ack(0, 5);
        assertEquals(1, s.sent.size());
    }

    @Test
    void settingsCannotDetachTheQueueBeforeAnIdIsAssigned() {
        var s = new EditorScreen();
        s.setValue(s.add(NodeType.CONST));
        s.editor.openSettingsFromChrome();
        assertTrue(s.editor.showSettingsWait());
        assertEquals(1, s.sent.size());
        s.ack(0, 7);
        assertFalse(s.editor.showSettingsWait());
        assertEquals(7, s.sent.get(1).targetNodeId());
    }

    @Test
    void wrapperAndPanelKeepTheOriginalReceiptRoute() throws IOException {
        var client = Path.of("src/main/java/io/github/y15173334444/create_schematic_compute/client");
        String wrapper = Files.readString(client.resolve("PortableTerminalScreen.java"));
        wrapper = wrapper.substring(wrapper.indexOf("class TerminalWrapper"));
        int added = wrapper.indexOf("void added()");
        int join = wrapper.indexOf("inner.added();");
        assertTrue(added >= 0 && join > added && join < wrapper.indexOf("void init()"));
        assertEquals(wrapper.indexOf("inner.added();"), wrapper.lastIndexOf("inner.added();"));
        int close = wrapper.indexOf("inner.onClose();");
        int guard = wrapper.indexOf("if (mc.screen == this) return;", close);
        assertTrue(close >= 0 && guard > close && wrapper.indexOf("mc.setScreen(terminal);") > guard);
        String ar = Files.readString(client.resolve("ArGraphScreen.java"));
        int wait = ar.indexOf("if (waitingToClose())");
        int tick = ar.indexOf("super.tick();", wait);
        assertTrue(wait >= 0 && tick > wait && ar.indexOf("joinSession();", wait) > tick);
        int prepare = ar.indexOf("void preClose()");
        int layout = ar.indexOf("finishLayoutEdits();", prepare);
        assertTrue(prepare >= 0 && layout > prepare && layout < ar.indexOf("void finishClose()"));
    }
}
