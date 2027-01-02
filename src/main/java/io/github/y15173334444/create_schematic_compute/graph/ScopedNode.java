package io.github.y15173334444.create_schematic_compute.graph;

import java.util.ArrayList;
import java.util.List;

/** 宿主内的节点身份。主图和每个封装独立编号。
 *  A node in its host scope. Each graph owns a separate local ID space. */
public record ScopedNode(int ownerNodeId, GraphNode node) {
    /** 保留主图 ID 的数值，子图使用高 32 位。 / Keep root IDs unchanged, encode child scopes in the high word. */
    public static long key(int owner, int id) {
        return ((owner + 1L) << 32) | Integer.toUnsignedLong(id);
    }
    public static int owner(long key) { return (int) (key >>> 32) - 1; }
    public static int nodeId(long key) { return (int) key; }
    public long key() { return key(ownerNodeId, node.id); }

    public static NodeGraph graph(NodeGraph root, int owner) {
        if (root == null || owner == -1) return root;
        GraphNode parent = root.findNode(owner);
        return parent != null && parent.type == NodeType.ENCAPSULATION ? parent.subGraph : null;
    }

    public static GraphNode find(NodeGraph root, int owner, int id) {
        NodeGraph scope = graph(root, owner);
        return scope == null ? null : scope.findNode(id);
    }

    /** 主图优先，同层按存储顺序。仅遍历一层封装。
     *  Root first, then each immediate child, always in storage order. */
    public static List<ScopedNode> all(NodeGraph root) { return all(root, null); }

    /** 逐 tick 扫描只收集需要的节点。 / Only collect matching nodes for per-tick queries. */
    public static List<ScopedNode> all(NodeGraph root, NodeType filter) {
        if (root == null) return List.of();
        var result = new ArrayList<ScopedNode>(filter == null ? root.nodes.size() : 0);
        for (var n : root.nodes) if (filter == null || n.type == filter) result.add(new ScopedNode(-1, n));
        for (var p : root.nodes) if (p.type == NodeType.ENCAPSULATION && p.subGraph != null) {
            for (var n : p.subGraph.nodes)
                if (filter == null || n.type == filter) result.add(new ScopedNode(p.id, n));
        }
        return result;
    }

    /** 控制输出只取第一个，逐 tick 扫描不构建整张表。
     *  Single-controller lookup avoids collecting the whole tree every tick. */
    public static ScopedNode first(NodeGraph root, NodeType type) {
        for (var n : root.nodes) if (n.type == type) return new ScopedNode(-1, n);
        for (var p : root.nodes) if (p.type == NodeType.ENCAPSULATION && p.subGraph != null) {
            for (var n : p.subGraph.nodes) if (n.type == type) return new ScopedNode(p.id, n);
        }
        return null;
    }
}
