package io.github.y15173334444.create_schematic_compute.graph;

import io.github.y15173334444.create_schematic_compute.api.CustomNodeType;

import java.util.UUID;

/**
 * 被拒赋值的定点回执。请求号仅用于匹配本地操作，不参与服务端版本计算。
 * Field-level receipts for rejected assignments. Request IDs never determine server revisions.
 */
public final class GraphEditCorrection {
    private GraphEditCorrection() {}

    /** 可独立校正的字段。 / A field that can be restored independently. */
    public record Field(int owner, int node, OpType type, int slot) {}

    /** 结构编辑沿用原来的专用回滚。 / Structural edits keep their own rollback paths. */
    public static Field fieldOf(GraphOp op) {
        int slot = switch (op.type()) {
            case SET_PARAM, SET_CUSTOM_TEXT -> op.paramIndex();
            case MOVE_NODE, SET_COMMENT_SIZE, SET_COMMENT_COLORS, SET_TEXT_COLOR,
                 SET_DISPLAY_LAYOUT, SET_ZORDER, SET_LAYER_INDEX -> 0;
            default -> -1;
        };
        return slot < 0 ? null : new Field(op.ownerNodeId(), op.targetNodeId(), op.type(), slot);
    }

    /** 只在发包时标记，历史记录不含请求号。 / Tag only the outgoing copy, never the undo history. */
    public static GraphOp tag(GraphOp op, long requestId) {
        return repack(op, op.type(), op.tempId(), op.paramIndex(), requestId, op.actor());
    }

    /** 从已获准读取的目标图取值，绝不回显提交的草稿。 / Read the authorized graph, never echo the submitted draft. */
    public static GraphOp reject(NodeGraph graph, GraphOp refused, UUID actor) {
        if (graph == null || refused.editVersion() <= 0 || fieldOf(refused) == null)
            return GraphOp.reject(refused, actor);
        int id = refused.targetNodeId(), owner = refused.ownerNodeId(), slot = refused.paramIndex();
        GraphNode node = graph.findNode(id);
        if (node == null) return GraphOp.reject(refused, actor);
        var pos = refused.graphPos();
        GraphOp value = switch (refused.type()) {
            case SET_PARAM -> slot < node.params.length
                ? GraphOp.setParam(pos, owner, id, slot, node.params[slot], actor) : null;
            case SET_CUSTOM_TEXT -> {
                String key = OpExecutor.customTextKey(node, slot);
                if (key == null) yield null;
                String text = node.customTextParams == null ? "" : node.customTextParams.getOrDefault(key, "");
                yield text.length() <= CustomNodeType.MAX_TEXT_PARAM_LENGTH ? GraphOp.setCustomText(pos, owner, id, slot, text, actor) : null;
            }
            case MOVE_NODE -> GraphOp.moveNode(pos, owner, id, node.x, node.y, actor);
            case SET_COMMENT_SIZE -> GraphOp.setCommentSize(pos, owner, id, node.commentWidth, node.commentHeight, actor);
            case SET_COMMENT_COLORS -> GraphOp.setCommentColors(pos, owner, id,
                node.commentBgColor, node.commentBorderColor, node.commentTextColor, actor);
            case SET_TEXT_COLOR -> GraphOp.setTextColor(pos, owner, id, node.textColor, actor);
            case SET_DISPLAY_LAYOUT -> GraphOp.setDisplayLayout(pos, owner, id, node.layoutX, node.layoutY,
                node.displayScale, node.displayRotation, node.moveScale, actor);
            case SET_ZORDER -> GraphOp.setZOrder(pos, owner, id, node.sortB, actor);
            case SET_LAYER_INDEX -> GraphOp.setLayerIndex(pos, owner, id, node.layerIndex, actor);
            default -> null;
        };
        // REJECT 的 paramIndex 仍表示原类型。赋值不用 tempId，借它携带原参数下标。
        // REJECT keeps the original type in paramIndex. Assignments can carry the slot in their unused tempId.
        return value == null ? GraphOp.reject(refused, actor)
            : repack(value, OpType.REJECT, value.paramIndex(), value.type().ordinal(), refused.editVersion(), actor);
    }

    /** 有值回执在 tempId 携带原参数下标；无值回执以负值显式区分。 / A valued receipt carries the slot in tempId; a valueless one is marked negative. */
    public static boolean hasValue(GraphOp receipt) {
        return receipt.tempId() >= 0;
    }

    /** 旧回执没有请求号，无值回执没有可校正的字段 —— 不回显草稿，也不拿零覆盖。
     *  Legacy receipts carry no request ID and valueless ones carry no field — never echo the draft or overwrite with zeros. */
    public static GraphOp unpack(GraphOp receipt) {
        if (receipt.type() != OpType.REJECT || receipt.editVersion() <= 0 || !hasValue(receipt)
            || receipt.paramIndex() < 0 || receipt.paramIndex() >= OpType.values().length) return null;
        var value = repack(receipt, OpType.values()[receipt.paramIndex()], 0, receipt.tempId(), 0, receipt.actor());
        return fieldOf(value) != null ? value : null;
    }

    private static GraphOp repack(GraphOp op, OpType type, int temp, int slot, long version, UUID actor) {
        return new GraphOp(type, op.graphPos(), op.ownerNodeId(), op.targetNodeId(),
            temp, op.nodeType(), op.x(), op.y(), op.fromId(), op.fromPin(), op.toId(), op.toPin(),
            slot, op.paramValue(), op.stringValue(), op.colorBg(), op.colorBorder(), op.colorText(),
            op.sortB(), op.bands(), op.keyIndex(), op.imageFrameIndex(), op.hotbarSlot(), op.itemStack(),
            version, actor, op.blobRefId(), op.imageData(), op.customNodeId());
    }
}
