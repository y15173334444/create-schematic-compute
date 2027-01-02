package io.github.y15173334444.create_schematic_compute.client;

import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import io.github.y15173334444.create_schematic_compute.graph.GraphOp;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.OpType;

/**
 * 只配对连续两次命中同一媒体节点本体的按下。图替换、跨子图同号或间隔一次控件点击均不算双击。
 * Pair consecutive presses on the same media node object. A replacement, an equal ID in
 * another scope or an intervening control press breaks the pair.
 */
public final class ArPanelMedia {
    private GraphNode previous;
    private GraphNode pressed;
    private long pressedAt;

    public void beginPress() {
        previous = pressed;
        pressed = null;
    }

    public boolean hit(GraphNode node, long nowNs) {
        if (node.type != NodeType.MUSIC && node.type != NodeType.IMAGE && node.type != NodeType.IMAGE_SEQUENCE)
            return false;
        if (previous == node && nowNs - pressedAt < 400_000_000L) {
            previous = null;
            return true;
        }
        pressed = node;
        pressedAt = nowNs;
        return false;
    }

    // 无关操作的迟到拒绝不能丢弃当前草稿。新增节点被拒时，目标仍是临时 ID。
    // Unrelated late rejections must not discard this draft. Rejected adds still use the temp ID.
    static boolean invalidates(GraphOp op, int owner, GraphNode node) {
        boolean rejectedAdd = op.type() == OpType.REJECT && op.paramIndex() == OpType.ADD_NODE_REQUEST.ordinal();
        int target = rejectedAdd ? op.tempId() : op.targetNodeId();
        if (owner >= 0 && op.ownerNodeId() == -1 && target == owner)
            return op.type() == OpType.REMOVE_NODE || rejectedAdd;
        if (op.ownerNodeId() != owner || target != node.id) return false;
        return switch (op.type()) {
            case REJECT, REMOVE_NODE, SET_SONG, SET_IMAGE_PIXELS, SET_IMAGE_SIZE, REMOVE_IMAGE_FRAME, MOVE_IMAGE_FRAME -> true;
            default -> false;
        };
    }

    // 每次写回重查原作用域，不能沿用已被替换的子图。
    // Re-resolve the scope on each write so a detached subgraph cannot be used.
    static boolean stillPresent(NodeGraph root, int owner, GraphNode node) {
        if (root == null) return false;
        if (owner == -1) return root.findNode(node.id) == node;
        var parent = root.findNode(owner);
        return parent != null && parent.subGraph != null && parent.subGraph.findNode(node.id) == node;
    }
}
