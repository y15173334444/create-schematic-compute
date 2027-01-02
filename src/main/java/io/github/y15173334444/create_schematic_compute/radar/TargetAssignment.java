package io.github.y15173334444.create_schematic_compute.radar;

import io.github.y15173334444.create_schematic_compute.graph.NodeGraph;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.create_schematic_compute.graph.ScopedNode;
import io.github.y15173334444.create_schematic_compute.graph.TargetRecord;
import net.minecraft.core.BlockPos;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** 服务端扫描结果按宿主和图内节点分配，供 TARGET_OUT 读取。
 *  Server-side assignments keyed by host and scoped TARGET_OUT node. */
public final class TargetAssignment {

    private TargetAssignment() {}

    private static final ConcurrentHashMap<BlockPos, Map<Long, TargetRecord>> ASSIGNMENTS = new ConcurrentHashMap<>();

    public static void clear(BlockPos radarPos) {
        ASSIGNMENTS.remove(radarPos);
    }

    public static void clearAll() {
        ASSIGNMENTS.clear();
    }

    /** 主图优先，封装按存储序。每张图内保持原有的局部 ID 升序。
     *  Visit root first, then children in storage order. Keep ascending local IDs in each graph. */
    public static List<ScopedNode> outputs(NodeGraph root) {
        var slots = ScopedNode.all(root, NodeType.TARGET_OUT);
        int start = 0;
        while (start < slots.size()) {
            int owner = slots.get(start).ownerNodeId();
            int end = start + 1;
            while (end < slots.size() && slots.get(end).ownerNodeId() == owner) end++;
            if (end > start + 1) slots.subList(start, end).sort(Comparator.comparingInt(s -> s.node().id));
            start = end;
        }
        return slots;
    }

    /** 空图也保留一个手动锁定名额。 / An empty graph still supports a single manual lock. */
    public static int maxLocks(List<ScopedNode> slots, int scanMode) {
        return scanMode == 1 ? 1 : Math.max(1, slots.size());
    }

    /** 目标已按距离排序。手动模式只分配已锁定的目标，自动模式传 null。
     *  Targets arrive nearest first. Pass a lock set in manual mode, null in auto mode. */
    public static void assign(BlockPos radarPos, List<ScopedNode> slots, List<TargetRecord> targets,
                              Set<Integer> lockedIds, int scanMode, float lockDistance) {
        Map<Long, TargetRecord> map = new HashMap<>();
        int next = 0;
        for (var target : targets) {
            if (next == slots.size()) break;
            if (target.distance() < lockDistance || (lockedIds != null && !lockedIds.contains(target.entityId())))
                continue;
            if (scanMode == 1) {
                for (var slot : slots) map.put(slot.key(), target);
                break;
            }
            map.put(slots.get(next++).key(), target);
        }
        // 整表替换让被移除的节点和消失的目标一起失效。
        // Replacing the table drops removed nodes and vanished targets together.
        ASSIGNMENTS.put(radarPos, map);
    }

    /** 求值和高亮读取同一份分配。 / Evaluation and highlighting read the same assignments. */
    public static TargetRecord getTarget(BlockPos radarPos, long nodeKey) {
        var map = ASSIGNMENTS.get(radarPos);
        return map != null ? map.get(nodeKey) : null;
    }
}
