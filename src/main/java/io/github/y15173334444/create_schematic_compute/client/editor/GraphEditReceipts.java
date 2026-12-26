package io.github.y15173334444.create_schematic_compute.client.editor;

import io.github.y15173334444.create_schematic_compute.graph.GraphEditCorrection;
import io.github.y15173334444.create_schematic_compute.graph.GraphOp;
import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.OpExecutor;
import io.github.y15173334444.create_schematic_compute.graph.OpType;

import java.util.HashMap;
import java.util.Map;

/** 仅客户端主线程使用。跨开屏分配请求号，避免迟到的拒绝改写新会话。
 *  Client thread only. Request IDs span editor sessions so late refusals cannot target a reopened editor. */
final class GraphEditReceipts {
    private static long nextId;
    private final Map<GraphEditCorrection.Field, Long> latest = new HashMap<>();
    private static final long NOTICE_NS = 2_000_000_000L;
    private boolean notified;
    private long lastNotice;
    private long lastRejection;
    private long sessionStart = nextId;

    GraphOp track(GraphOp op) {
        var field = GraphEditCorrection.fieldOf(op);
        if (field == null) return op;
        long id = ++nextId;
        latest.put(field, id);
        return GraphEditCorrection.tag(op, id);
    }

    // 重开同一张图后，旧回执不能扣减新会话的待确认数。
    // A late correction from a closed session must not drain the new session's ledger.
    boolean fromEarlierSession(GraphOp receipt) {
        return receipt.editVersion() > 0 && receipt.editVersion() <= sessionStart;
    }

    GraphOp take(GraphOp receipt, long now) {
        // 连续拒绝只提示一次。两次拒绝之间安静两秒后才重新提示。
        // Show one notice per burst. Rearm after two quiet seconds.
        if (!notified || now - lastRejection >= NOTICE_NS) {
            notified = true;
            lastNotice = now;
        }
        lastRejection = now;
        var value = GraphEditCorrection.unpack(receipt);
        return value != null && latest.remove(GraphEditCorrection.fieldOf(value), receipt.editVersion())
            ? value : null;
    }

    boolean showNotice(long now) {
        return notified && now - lastNotice < NOTICE_NS;
    }

    void clear() {
        latest.clear();
        notified = false;
        sessionStart = nextId;
    }

    void drained() {
        latest.clear();
    }

    // 旧档可能已超上限。恢复被拒的缩短操作时，不能把恢复原值误判为新的增长。
    // A legacy graph can already be over budget. Restoring a refused shortening is not a new write.
    static boolean restore(NodeGraph graph, GraphOp value) {
        if (value.type() != OpType.SET_CUSTOM_TEXT) return OpExecutor.apply(graph, value, false) != null;
        var node = graph.findNode(value.targetNodeId());
        String key = OpExecutor.customTextKey(node, value.paramIndex());
        if (key == null) return false;
        if (node.customTextParams == null) node.customTextParams = new HashMap<>();
        node.customTextParams.put(key, value.stringValue() == null ? "" : value.stringValue());
        graph.bumpGeneration();
        return true;
    }
}
