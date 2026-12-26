package io.github.y15173334444.create_schematic_compute.client;

import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.GraphOp;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.OpType;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** 媒体双击和协作冲突均按作用域与节点身份判定。
 *  Double-clicks and collaborative conflicts respect node identity and scope. */
class ArPanelMediaTest {
    private final ArPanelMedia media = new ArPanelMedia();

    private boolean press(GraphNode node, long ms) {
        media.beginPress();
        return media.hit(node, ms * 1_000_000);
    }

    @Test
    void onlyConsecutiveBodyPressesOnMediaOpenAnEditor() {
        var graph = new NodeGraph();
        for (var type : new NodeType[]{NodeType.MUSIC, NodeType.IMAGE, NodeType.IMAGE_SEQUENCE}) {
            var node = graph.addNode(type, 0, 0);
            assertFalse(press(node, 0));
            assertFalse(press(node, 400));
            media.beginPress(); // 如展开按钮或引脚 / e.g. expand arrow or pin
            assertFalse(press(node, 500));
            assertTrue(press(node, 899));
            assertFalse(press(node, 900));
        }
        var other = graph.addNode(NodeType.CONST, 0, 0);
        assertFalse(press(other, 1000));
        assertFalse(press(other, 1020));
    }

    @Test
    void equalIdsDoNotCrossSubgraphsOrSurviveGraphReplacement() {
        var graph = new NodeGraph();
        var root = graph.addNode(NodeType.IMAGE, 0, 0);
        var owner = graph.addNode(NodeType.ENCAPSULATION, 0, 0);
        owner.subGraph = new NodeGraph();
        var child = owner.subGraph.addNode(NodeType.IMAGE, 0, 0);
        assertEquals(root.id, child.id);
        assertFalse(press(root, 0));
        assertFalse(press(child, 50));
        assertTrue(ArPanelMedia.stillPresent(graph, owner.id, child));
        assertFalse(ArPanelMedia.stillPresent(graph, -1, child));
        owner.subGraph = new NodeGraph();
        var replacement = owner.subGraph.addNode(NodeType.IMAGE, 0, 0);
        assertFalse(press(replacement, 100));
        assertFalse(ArPanelMedia.stillPresent(graph, owner.id, child));
        assertTrue(ArPanelMedia.stillPresent(graph, -1, root));
    }

    @Test
    void onlyConflictingRemoteChangesAndRejectionsDiscardTheActiveDraft() {
        var actor = UUID.randomUUID();
        var node = new NodeGraph().addNode(NodeType.IMAGE_SEQUENCE, 0, 0);
        var pos = BlockPos.ZERO;
        int owner = 32;
        var move = GraphOp.moveNode(pos, owner, node.id, 10, 20, actor);
        assertFalse(ArPanelMedia.invalidates(move, owner, node));
        var resize = GraphOp.setImageSize(pos, owner, node.id, 24, 24, actor);
        assertTrue(ArPanelMedia.invalidates(resize, owner, node));
        assertFalse(ArPanelMedia.invalidates(resize, -1, node));
        assertTrue(ArPanelMedia.invalidates(GraphOp.reject(resize, actor), owner, node));
        assertFalse(ArPanelMedia.invalidates(GraphOp.reject(resize, actor), -1, node));
        var add = GraphOp.addNodeRequest(pos, owner, node.id, node.type, 0, 0, actor);
        assertTrue(ArPanelMedia.invalidates(GraphOp.reject(add, actor), owner, node));
        assertTrue(ArPanelMedia.invalidates(new GraphOp(OpType.REMOVE_NODE, pos, -1, owner, actor), owner, node));
    }
}
